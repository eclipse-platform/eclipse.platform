/*******************************************************************************
 * Copyright (c) 2022, 2026 Rolf Theunissen and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Rolf Theunissen <rolf.theunissen@gmail.com> - initial API and implementation
 *******************************************************************************/
package org.eclipse.core.net.internal.proxy.win32;

import java.lang.foreign.AddressLayout;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemoryLayout.PathElement;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.internal.net.AbstractProxyProvider;
import org.eclipse.core.internal.net.Activator;
import org.eclipse.core.internal.net.Policy;
import org.eclipse.core.internal.net.ProxyData;
import org.eclipse.core.internal.net.StringUtil;
import org.eclipse.core.net.proxy.IProxyData;

/**
 * The <code>ProxyProvivider</code> gets its settings from the "internet options
 * &gt;&gt; connection settings". For this it uses the Windows WinHttp API.
 *
 * @see "http://msdn2.microsoft.com/en-us/library/aa382925(VS.85).aspx"
 */
public class ProxyProviderWin32 extends AbstractProxyProvider {

	private static final String LIBRARY_NAME = "winhttp"; //$NON-NLS-1$
	private static final String USER_AGENT = "WinHttpProxyProvider"; //$NON-NLS-1$
	private static final ProxyData[] EMPTY_PROXIES = new ProxyData[0];

	private static WinHttp fWinHttp;

	private MemorySegment hHttpSession = MemorySegment.NULL;
	private boolean isWinHttpInitialized = false;

	/* Cache static configuration */
	private StaticProxyConfig fStaticProxyConfig;
	private String fProxiesString;
	private String fProxyBypassString;

	static {
		try {
			fWinHttp = new WinHttp();
			if (Policy.DEBUG_SYSTEM_PROVIDERS) {
				Policy.debug("Loaded library " + System.mapLibraryName(LIBRARY_NAME)); //$NON-NLS-1$
			}
		} catch (RuntimeException e) {
			// includes IllegalCallerException when native access is denied
			if (Policy.DEBUG_SYSTEM_PROVIDERS) {
				Policy.debug("Could not load library " + System.mapLibraryName(LIBRARY_NAME)); //$NON-NLS-1$
			}
			Activator.logError("Problem during initializing system proxy configuration.", e); //$NON-NLS-1$
		}
	}

	public ProxyProviderWin32() {
		if (fWinHttp != null) {
			initialize();
		}
	}

	@Override
	public IProxyData[] select(URI uri) {
		IProxyData[] proxies = getSystemProxyInfo(uri);
		if (Policy.DEBUG) {
			Policy.debug("WindowsProxyProvider#select result for [" + uri + "]"); //$NON-NLS-1$ //$NON-NLS-2$
			for (IProxyData proxy : proxies) {
				System.out.println("	" + proxy); //$NON-NLS-1$
			}
		}
		return proxies;
	}

	protected IProxyData[] getSystemProxyInfo(URI uri) {
		ProxyConfig proxyConfig = getProxyConfig();
		if (proxyConfig == null) {
			if (Policy.DEBUG_SYSTEM_PROVIDERS) {
				Policy.debug("Error getting proxy configuration"); //$NON-NLS-1$
			}
			return EMPTY_PROXIES;
		}

		// Dynamic configuration - WPAD and/or PAC
		// WinHTTP PAC only supports 'http[s]:', see ERROR_WINHTTP_UNRECOGNIZED_SCHEME
		if (isWinHttpInitialized && proxyConfig.isDynamic()
				&& (IProxyData.HTTP_PROXY_TYPE.equalsIgnoreCase(uri.getScheme())
						|| IProxyData.HTTPS_PROXY_TYPE.equalsIgnoreCase(uri.getScheme()))) {
			int flags = 0;
			int autoDetectFlags = 0;
			// WPAD: Web Proxy Auto-Discovery configuration
			if (proxyConfig.autoDetect()) {
				if (Policy.DEBUG_SYSTEM_PROVIDERS) {
					Policy.debug("Dynamic proxy configuration using WPAD"); //$NON-NLS-1$
				}
				flags = WinHttp.AUTOPROXY_AUTO_DETECT;
				autoDetectFlags = WinHttp.AUTO_DETECT_TYPE_DHCP | WinHttp.AUTO_DETECT_TYPE_DNS_A;
			}
			// PAC: Proxy-Auto Configuration
			// When both WPAD and PAC are set, WinHTTP tries PAC only after WPAD failed
			if (proxyConfig.autoConfigUrl() != null) {
				if (Policy.DEBUG_SYSTEM_PROVIDERS) {
					Policy.debug("Dynamic proxy configuration using PAC url"); //$NON-NLS-1$
				}
				flags |= WinHttp.AUTOPROXY_CONFIG_URL;
			}

			try {
				ProxyInfo proxyInfo = getProxyForUrl(hHttpSession, uri.toString(), flags, autoDetectFlags,
						proxyConfig.autoConfigUrl(), true);
				if (Policy.DEBUG_SYSTEM_PROVIDERS) {
					Policy.debug("Dynamic proxy configuration returned: Proxy '" + proxyInfo.proxy() //$NON-NLS-1$
							+ "'; ProxyByPass '" + proxyInfo.proxyBypass() + "';"); //$NON-NLS-1$ //$NON-NLS-2$
				}

				ProxyBypass proxyBypass = new ProxyBypass(proxyInfo.proxyBypass());
				if (proxyBypass.bypassProxyFor(uri)) {
					return EMPTY_PROXIES;
				}
				return toArray(ProxyProviderUtil.getProxies(proxyInfo.proxy()));
			} catch (WinHttpException e) {
				// WPAD/PAC errors are intermittent, they can disappear when network
				// configuration changes. Ignore errors, continue to static configuration.
				if (Policy.DEBUG_SYSTEM_PROVIDERS) {
					Policy.debug("Dynamic proxy configuration returned error: " + formatMessage(e.errorCode)); //$NON-NLS-1$
				}
			}
		}
		// Static configuration
		if (proxyConfig.proxy() != null) {
			if (Policy.DEBUG_SYSTEM_PROVIDERS) {
				Policy.debug("Static proxy configuration: Proxy '" + proxyConfig.proxy() + "'; ProxyByPass '" //$NON-NLS-1$//$NON-NLS-2$
						+ proxyConfig.proxyBypass() + "';"); //$NON-NLS-1$
			}
			StaticProxyConfig staticProxyConfig = getStaticConfig(proxyConfig.proxy(), proxyConfig.proxyBypass());

			List<IProxyData> proxies = new ArrayList<>();
			staticProxyConfig.select(uri, proxies);
			return toArray(proxies);
		}

		// Default configuration direct connection
		if (Policy.DEBUG_SYSTEM_PROVIDERS) {
			Policy.debug("No proxy configuration"); //$NON-NLS-1$
		}
		return EMPTY_PROXIES;
	}

	@Override
	protected IProxyData[] getProxyData() {
		ProxyConfig proxyConfig = getProxyConfig();
		if (proxyConfig == null) {
			if (Policy.DEBUG_SYSTEM_PROVIDERS) {
				Policy.debug("Error getting proxy configuration"); //$NON-NLS-1$
			}
			return EMPTY_PROXIES;
		}

		if (isWinHttpInitialized && proxyConfig.isDynamic()) {
			// Dynamic configuration
			if (Policy.DEBUG_SYSTEM_PROVIDERS) {
				Policy.debug("Dynamic proxy configuration"); //$NON-NLS-1$
			}
			ProxyData data = new ProxyData(IProxyData.HTTP_PROXY_TYPE, "", -1, false, "WINDOWS_IE"); //$NON-NLS-1$//$NON-NLS-2$
			data.setDynamic(true);
			return new IProxyData[] { data };
		}
		// Static Configuration
		if (Policy.DEBUG_SYSTEM_PROVIDERS) {
			Policy.debug("Static proxy configuration"); //$NON-NLS-1$
		}
		if (proxyConfig.proxy() != null) {
			StaticProxyConfig staticProxyConfig = getStaticConfig(proxyConfig.proxy(), proxyConfig.proxyBypass());
			return staticProxyConfig.getProxyData();
		}
		// Default configuration direct connection
		if (Policy.DEBUG_SYSTEM_PROVIDERS) {
			Policy.debug("No proxy configuration"); //$NON-NLS-1$
		}
		return EMPTY_PROXIES;
	}

	@Override
	protected String[] getNonProxiedHosts() {
		ProxyConfig proxyConfig = getProxyConfig();
		if (proxyConfig == null) {
			// No configuration
			return null;
		}

		if (isWinHttpInitialized && proxyConfig.isDynamic()) {
			// Dynamic configuration
			if (Policy.DEBUG_SYSTEM_PROVIDERS) {
				Policy.debug("Dynamic proxy configuration"); //$NON-NLS-1$
			}
			return null;
		} else if (proxyConfig.proxy() != null) {
			// Static configuration
			if (Policy.DEBUG_SYSTEM_PROVIDERS) {
				Policy.debug("Static proxy configuration"); //$NON-NLS-1$
			}
			StaticProxyConfig staticProxyConfig = getStaticConfig(proxyConfig.proxy(), proxyConfig.proxyBypass());
			return staticProxyConfig.getNonProxiedHosts();
		}
		if (Policy.DEBUG_SYSTEM_PROVIDERS) {
			Policy.debug("No proxy configuration"); //$NON-NLS-1$
		}
		return null;
	}

	private void initialize() {
		try {
			hHttpSession = fWinHttp.open(USER_AGENT, WinHttp.ACCESS_TYPE_NO_PROXY);
			isWinHttpInitialized = true;
		} catch (WinHttpException e) {
			isWinHttpInitialized = false;
			Activator.logError("Problem during initializing WinHTTP session:" + formatMessage(e.errorCode), null); //$NON-NLS-1$
		}
	}

	private ProxyConfig getProxyConfig() {
		if (fWinHttp != null) {
			try {
				return fWinHttp.getIEProxyConfigForCurrentUser();
			} catch (WinHttpException e) {
				Activator.logError("Problem during loading proxy configuration: " + formatMessage(e.errorCode), //$NON-NLS-1$
						null);
			}
		}
		return null;
	}

	private StaticProxyConfig getStaticConfig(String proxyString, String proxyBypassString) {
		if (fStaticProxyConfig == null || !StringUtil.equals(fProxiesString, proxyString)
				|| !StringUtil.equals(fProxyBypassString, proxyBypassString)) {
			fStaticProxyConfig = new StaticProxyConfig(proxyString, proxyBypassString);
			fProxiesString = proxyString;
			fProxyBypassString = proxyBypassString;
		}
		return fStaticProxyConfig;
	}

	/**
	 * https://docs.microsoft.com/en-us/windows/win32/winhttp/autoproxy-cache To
	 * improve performance when WinHTTP uses the out-of-process resolver, it is
	 * necessary to first try resolving with fAutoLogonIfChallenged set to false.
	 */
	private static ProxyInfo getProxyForUrl(MemorySegment hSession, String url, int flags, int autoDetectFlags,
			String autoConfigUrl, boolean autoLogonIfChallenged) throws WinHttpException {
		try {
			return fWinHttp.getProxyForUrl(hSession, url, flags, autoDetectFlags, autoConfigUrl,
					autoLogonIfChallenged);
		} catch (WinHttpException e) {
			if (e.errorCode == WinHttp.ERROR_LOGIN_FAILURE) {
				return fWinHttp.getProxyForUrl(hSession, url, flags, autoDetectFlags, autoConfigUrl, true);
			}
			throw e;
		}
	}

	private static IProxyData[] toArray(List<IProxyData> proxies) {
		return proxies.toArray(new IProxyData[proxies.size()]);
	}

	private static String formatMessage(int code) {
		try {
			if (code >= WinHttp.ERROR_BASE && code <= WinHttp.ERROR_LAST) {
				MemorySegment hmodule = fWinHttp.getModuleHandle(System.mapLibraryName(LIBRARY_NAME));
				if (MemorySegment.NULL.equals(hmodule)) {
					return "Error code " + code + "; No error message due to failure of 'GetModuleHandle(" //$NON-NLS-1$//$NON-NLS-2$
							+ System.mapLibraryName(LIBRARY_NAME) + ")'."; //$NON-NLS-1$
				}
				return fWinHttp.formatMessage(WinHttp.FORMAT_MESSAGE_FROM_HMODULE, hmodule, code);
			}
			return fWinHttp.formatMessage(WinHttp.FORMAT_MESSAGE_FROM_SYSTEM, MemorySegment.NULL, code);
		} catch (WinHttpException e) {
			return "Error code " + code + "; No error message due to error " + e.errorCode; //$NON-NLS-1$ //$NON-NLS-2$
		}
	}

	private record ProxyConfig(boolean autoDetect, String autoConfigUrl, String proxy, String proxyBypass) {
		boolean isDynamic() {
			return autoDetect || autoConfigUrl != null;
		}
	}

	private record ProxyInfo(String proxy, String proxyBypass) {
	}

	private static final class WinHttpException extends Exception {
		private static final long serialVersionUID = 1L;

		final int errorCode;

		WinHttpException(int errorCode) {
			super("Error code " + errorCode); //$NON-NLS-1$
			this.errorCode = errorCode;
		}
	}

	/**
	 * Downcalls into winhttp.dll and kernel32.dll through the FFM API.
	 */
	private static final class WinHttp {
		// WinHttp error codes
		static final int ERROR_BASE = 12000;
		static final int ERROR_LOGIN_FAILURE = ERROR_BASE + 15;
		static final int ERROR_LAST = ERROR_BASE + 186;

		// Values for WinHttpOpen dwAccessType
		static final int ACCESS_TYPE_NO_PROXY = 1;

		// Flags for WINHTTP_AUTOPROXY_OPTIONS::dwFlags
		static final int AUTOPROXY_AUTO_DETECT = 0x00000001;
		static final int AUTOPROXY_CONFIG_URL = 0x00000002;

		// Flags for WINHTTP_AUTOPROXY_OPTIONS::dwAutoDetectFlags
		static final int AUTO_DETECT_TYPE_DHCP = 0x00000001;
		static final int AUTO_DETECT_TYPE_DNS_A = 0x00000002;

		// Flags for FormatMessageW
		static final int FORMAT_MESSAGE_ALLOCATE_BUFFER = 0x00000100;
		static final int FORMAT_MESSAGE_IGNORE_INSERTS = 0x00000200;
		static final int FORMAT_MESSAGE_FROM_HMODULE = 0x00000800;
		static final int FORMAT_MESSAGE_FROM_SYSTEM = 0x00001000;
		static final int LANG_USER_DEFAULT = 0x0400;

		private static final AddressLayout POINTER = ValueLayout.ADDRESS;
		private static final ValueLayout.OfInt INT = ValueLayout.JAVA_INT;
		private static final MemoryLayout POINTER_PADDING = MemoryLayout
				.paddingLayout(POINTER.byteSize() - INT.byteSize());

		private static final StructLayout IE_PROXY_CONFIG = MemoryLayout.structLayout( //
				INT.withName("fAutoDetect"), //$NON-NLS-1$
				POINTER_PADDING, //
				POINTER.withName("lpszAutoConfigUrl"), //$NON-NLS-1$
				POINTER.withName("lpszProxy"), //$NON-NLS-1$
				POINTER.withName("lpszProxyBypass")); //$NON-NLS-1$

		private static final StructLayout AUTOPROXY_OPTIONS = MemoryLayout.structLayout( //
				INT.withName("dwFlags"), //$NON-NLS-1$
				INT.withName("dwAutoDetectFlags"), //$NON-NLS-1$
				POINTER.withName("lpszAutoConfigUrl"), //$NON-NLS-1$
				POINTER.withName("lpvReserved"), //$NON-NLS-1$
				INT.withName("dwReserved"), //$NON-NLS-1$
				INT.withName("fAutoLogonIfChallenged")); //$NON-NLS-1$

		private static final StructLayout PROXY_INFO = MemoryLayout.structLayout( //
				INT.withName("dwAccessType"), //$NON-NLS-1$
				POINTER_PADDING, //
				POINTER.withName("lpszProxy"), //$NON-NLS-1$
				POINTER.withName("lpszProxyBypass")); //$NON-NLS-1$

		private static final StructLayout CAPTURE_STATE = Linker.Option.captureStateLayout();
		private static final long LAST_ERROR_OFFSET = CAPTURE_STATE
				.byteOffset(PathElement.groupElement("GetLastError")); //$NON-NLS-1$

		private final MethodHandle winHttpOpen;
		private final MethodHandle winHttpGetIEProxyConfigForCurrentUser;
		private final MethodHandle winHttpGetProxyForUrl;
		private final MethodHandle globalFree;
		private final MethodHandle localFree;
		private final MethodHandle getModuleHandle;
		private final MethodHandle formatMessage;

		WinHttp() {
			SymbolLookup winhttp = SymbolLookup.libraryLookup(System.mapLibraryName(LIBRARY_NAME), Arena.global());
			SymbolLookup kernel32 = SymbolLookup.libraryLookup(System.mapLibraryName("kernel32"), Arena.global()); //$NON-NLS-1$
			winHttpOpen = bind(winhttp, "WinHttpOpen", //$NON-NLS-1$
					FunctionDescriptor.of(POINTER, POINTER, INT, POINTER, POINTER, INT), true);
			winHttpGetIEProxyConfigForCurrentUser = bind(winhttp, "WinHttpGetIEProxyConfigForCurrentUser", //$NON-NLS-1$
					FunctionDescriptor.of(INT, POINTER), true);
			winHttpGetProxyForUrl = bind(winhttp, "WinHttpGetProxyForUrl", //$NON-NLS-1$
					FunctionDescriptor.of(INT, POINTER, POINTER, POINTER, POINTER), true);
			// the returned handle only reports a failure, which nothing could handle
			globalFree = bind(kernel32, "GlobalFree", FunctionDescriptor.ofVoid(POINTER), false); //$NON-NLS-1$
			localFree = bind(kernel32, "LocalFree", FunctionDescriptor.ofVoid(POINTER), false); //$NON-NLS-1$
			getModuleHandle = bind(kernel32, "GetModuleHandleW", FunctionDescriptor.of(POINTER, POINTER), false); //$NON-NLS-1$
			formatMessage = bind(kernel32, "FormatMessageW", //$NON-NLS-1$
					FunctionDescriptor.of(INT, INT, POINTER, INT, INT, POINTER, INT, POINTER), true);
		}

		private static MethodHandle bind(SymbolLookup lookup, String name, FunctionDescriptor descriptor,
				boolean captureLastError) {
			Linker.Option[] options = captureLastError
					? new Linker.Option[] { Linker.Option.captureCallState("GetLastError") } //$NON-NLS-1$
					: new Linker.Option[0];
			return Linker.nativeLinker().downcallHandle(lookup.findOrThrow(name), descriptor, options);
		}

		MemorySegment open(String agent, int accessType) throws WinHttpException {
			try (Arena arena = Arena.ofConfined()) {
				MemorySegment state = arena.allocate(CAPTURE_STATE);
				MemorySegment session = (MemorySegment) winHttpOpen.invokeExact(state, wideString(arena, agent),
						accessType, MemorySegment.NULL, MemorySegment.NULL, 0);
				if (MemorySegment.NULL.equals(session)) {
					throw lastError(state);
				}
				return session;
			} catch (WinHttpException | RuntimeException | Error e) {
				throw e;
			} catch (Throwable e) {
				throw new IllegalStateException(e);
			}
		}

		ProxyConfig getIEProxyConfigForCurrentUser() throws WinHttpException {
			try (Arena arena = Arena.ofConfined()) {
				MemorySegment state = arena.allocate(CAPTURE_STATE);
				MemorySegment config = arena.allocate(IE_PROXY_CONFIG);
				int result = (int) winHttpGetIEProxyConfigForCurrentUser.invokeExact(state, config);
				// free the strings WinHTTP allocated, also on failure
				String autoConfigUrl = takeString(config, IE_PROXY_CONFIG, "lpszAutoConfigUrl"); //$NON-NLS-1$
				String proxy = takeString(config, IE_PROXY_CONFIG, "lpszProxy"); //$NON-NLS-1$
				String proxyBypass = takeString(config, IE_PROXY_CONFIG, "lpszProxyBypass"); //$NON-NLS-1$
				if (result == 0) {
					throw lastError(state);
				}
				boolean autoDetect = config.get(INT, offset(IE_PROXY_CONFIG, "fAutoDetect")) != 0; //$NON-NLS-1$
				return new ProxyConfig(autoDetect, autoConfigUrl, proxy, proxyBypass);
			} catch (WinHttpException | RuntimeException | Error e) {
				throw e;
			} catch (Throwable e) {
				throw new IllegalStateException(e);
			}
		}

		ProxyInfo getProxyForUrl(MemorySegment session, String url, int flags, int autoDetectFlags,
				String autoConfigUrl, boolean autoLogonIfChallenged) throws WinHttpException {
			try (Arena arena = Arena.ofConfined()) {
				MemorySegment state = arena.allocate(CAPTURE_STATE);
				MemorySegment options = arena.allocate(AUTOPROXY_OPTIONS);
				options.set(INT, offset(AUTOPROXY_OPTIONS, "dwFlags"), flags); //$NON-NLS-1$
				options.set(INT, offset(AUTOPROXY_OPTIONS, "dwAutoDetectFlags"), autoDetectFlags); //$NON-NLS-1$
				options.set(POINTER, offset(AUTOPROXY_OPTIONS, "lpszAutoConfigUrl"), //$NON-NLS-1$
						autoConfigUrl == null ? MemorySegment.NULL : wideString(arena, autoConfigUrl));
				options.set(INT, offset(AUTOPROXY_OPTIONS, "fAutoLogonIfChallenged"), autoLogonIfChallenged ? 1 : 0); //$NON-NLS-1$
				MemorySegment info = arena.allocate(PROXY_INFO);
				int result = (int) winHttpGetProxyForUrl.invokeExact(state, session, wideString(arena, url), options,
						info);
				String proxy = takeString(info, PROXY_INFO, "lpszProxy"); //$NON-NLS-1$
				String proxyBypass = takeString(info, PROXY_INFO, "lpszProxyBypass"); //$NON-NLS-1$
				if (result == 0) {
					throw lastError(state);
				}
				return new ProxyInfo(proxy, proxyBypass);
			} catch (WinHttpException | RuntimeException | Error e) {
				throw e;
			} catch (Throwable e) {
				throw new IllegalStateException(e);
			}
		}

		MemorySegment getModuleHandle(String moduleName) {
			try (Arena arena = Arena.ofConfined()) {
				return (MemorySegment) getModuleHandle.invokeExact(wideString(arena, moduleName));
			} catch (RuntimeException | Error e) {
				throw e;
			} catch (Throwable e) {
				throw new IllegalStateException(e);
			}
		}

		String formatMessage(int source, MemorySegment module, int code) throws WinHttpException {
			try (Arena arena = Arena.ofConfined()) {
				MemorySegment state = arena.allocate(CAPTURE_STATE);
				MemorySegment buffer = arena.allocate(POINTER);
				int size = (int) formatMessage.invokeExact(state,
						FORMAT_MESSAGE_ALLOCATE_BUFFER | source | FORMAT_MESSAGE_IGNORE_INSERTS, module, code,
						LANG_USER_DEFAULT, buffer, 0, MemorySegment.NULL);
				if (size == 0) {
					throw lastError(state);
				}
				MemorySegment message = buffer.get(POINTER, 0);
				try {
					return message.reinterpret(Long.MAX_VALUE).getString(0, StandardCharsets.UTF_16LE).trim();
				} finally {
					localFree.invokeExact(message);
				}
			} catch (WinHttpException | RuntimeException | Error e) {
				throw e;
			} catch (Throwable e) {
				throw new IllegalStateException(e);
			}
		}

		/**
		 * Reads the wide string a struct field points to and frees it with
		 * {@code GlobalFree}, as WinHTTP requires.
		 */
		private String takeString(MemorySegment struct, StructLayout layout, String field) throws Throwable {
			MemorySegment value = struct.get(POINTER, offset(layout, field));
			if (MemorySegment.NULL.equals(value)) {
				return null;
			}
			try {
				return value.reinterpret(Long.MAX_VALUE).getString(0, StandardCharsets.UTF_16LE);
			} finally {
				globalFree.invokeExact(value);
			}
		}

		private static long offset(StructLayout layout, String field) {
			return layout.byteOffset(PathElement.groupElement(field));
		}

		private static MemorySegment wideString(Arena arena, String value) {
			return arena.allocateFrom(value, StandardCharsets.UTF_16LE);
		}

		private static WinHttpException lastError(MemorySegment state) {
			return new WinHttpException(state.get(INT, LAST_ERROR_OFFSET));
		}
	}

}
