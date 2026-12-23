/*******************************************************************************
 * Copyright (c) 2021, 2026 Red Hat Inc. and others
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Red Hat Inc. - initial API and implementation
 *******************************************************************************/
package org.eclipse.core.net.internal.proxy.linux;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Properties;

import org.eclipse.core.internal.net.AbstractProxyProvider;
import org.eclipse.core.internal.net.Activator;
import org.eclipse.core.internal.net.Policy;
import org.eclipse.core.internal.net.ProxyData;
import org.eclipse.core.internal.net.StringUtil;
import org.eclipse.core.net.proxy.IProxyData;

/**
 * Linux version of org.eclipse.core.internal.net.UnixProxyProvider
 *
 * @author jjohnstn
 *
 */
public class ProxyProviderLinux extends AbstractProxyProvider {

	private static LibGio fLibGio;

	private static MemorySegment proxySettings = MemorySegment.NULL;
	private static MemorySegment httpProxySettings = MemorySegment.NULL;
	private static MemorySegment httpsProxySettings = MemorySegment.NULL;
	private static MemorySegment socksProxySettings = MemorySegment.NULL;
	private static MemorySegment ftpProxySettings = MemorySegment.NULL;

	private static final String ENABLE_GNOME = Activator.ID + ".enableGnome"; //$NON-NLS-1$

	// the unversioned name only exists with the development packages installed
	private static final String LIBRARY_NAME = "libgio-2.0.so.0"; //$NON-NLS-1$

	// volatile: a thread seeing true also sees the settings assigned before it
	private static volatile boolean isGnomeLibLoaded = false;

	static {
		String value = System.getProperty(ENABLE_GNOME);
		if ("".equals(value) || "true".equals(value)) { //$NON-NLS-1$ //$NON-NLS-2$
			initializeSettings();
		}
	}

	public ProxyProviderLinux() {
		// no initialization required
	}

	@Override
	public IProxyData[] select(URI uri) {
		String[] nonProxyHosts = getNonProxiedHosts();
		if (nonProxyHosts != null) {
			String host = uri.getHost();
			for (String nonProxyHost : nonProxyHosts) {
				if (StringUtil.hostMatchesFilter(host, nonProxyHost)) {
					return new IProxyData[0];
				}
			}
		}
		IProxyData[] proxies = new IProxyData[0];
		if (uri.getScheme() != null) {
			ProxyData pd = getSystemProxyInfo(uri.getScheme());
			proxies = pd != null ? new IProxyData[] { pd } : new IProxyData[0];
		} else {
			proxies = getProxyData();
		}
		if (Policy.DEBUG) {
			Policy.debug("LinuxProxyProvider#select result for [" + uri + "]"); //$NON-NLS-1$ //$NON-NLS-2$
			for (IProxyData proxy : proxies) {
				System.out.println("	" + proxy); //$NON-NLS-1$
			}
		}
		return proxies;
	}

	@Override
	public IProxyData[] getProxyData() {
		String[] commonTypes = new String[] { IProxyData.HTTP_PROXY_TYPE,
				IProxyData.SOCKS_PROXY_TYPE, IProxyData.HTTPS_PROXY_TYPE };
		return getProxyForTypes(commonTypes);
	}

	private IProxyData[] getProxyForTypes(String[] types) {
		ArrayList<IProxyData> allData = new ArrayList<>();
		for (String type : types) {
			ProxyData pd = getSystemProxyInfo(type);
			if (pd != null && pd.getHost() != null) {
				allData.add(pd);
			}
		}
		return allData.toArray(new IProxyData[0]);
	}

	@Override
	public String[] getNonProxiedHosts() {
		String[] npHosts;

		if (Policy.DEBUG_SYSTEM_PROVIDERS) {
			Policy.debug("Getting no_proxy"); //$NON-NLS-1$
		}

		// First try the environment variable which is a URL
		String npEnv = getEnv("no_proxy"); //$NON-NLS-1$
		if (npEnv != null) {
			npHosts = StringUtil.split(npEnv, new String[] { "," }); //$NON-NLS-1$
			for (int i = 0; i < npHosts.length; i++) {
				npHosts[i] = npHosts[i].trim();
			}
			if (Policy.DEBUG_SYSTEM_PROVIDERS) {
				Policy.debug("Got Env no_proxy: " + npEnv); //$NON-NLS-1$
				debugPrint(npHosts);
			}
			return npHosts;
		}

		if (isGnomeLibLoaded) {
			npHosts = getGSettingsNonProxyHosts();
			if (npHosts != null && npHosts.length > 0) {
				if (Policy.DEBUG_SYSTEM_PROVIDERS) {
					Policy.debug("Got Gnome no_proxy"); //$NON-NLS-1$
					debugPrint(npHosts);
				}
				return npHosts;
			}
		}

		return new String[0];
	}

	// Returns null if something wrong or there is no proxy for the protocol
	protected ProxyData getSystemProxyInfo(String protocol) {
		ProxyData pd = null;
		String envName = null;

		if (Policy.DEBUG_SYSTEM_PROVIDERS) {
			Policy.debug("Getting proxies for: " + protocol); //$NON-NLS-1$
		}

		try {
			// protocol schemes are ISO 8859 (ASCII)
			protocol = protocol.toLowerCase(Locale.ENGLISH);

			// First try the environment variable which is a URL
			envName = protocol + "_proxy"; //$NON-NLS-1$
			String proxyEnv = getEnv(envName);
			if (Policy.DEBUG_SYSTEM_PROVIDERS) {
				// the value may contain credentials
				Policy.debug(envName + (proxyEnv != null ? " is set" : " is not set")); //$NON-NLS-1$ //$NON-NLS-2$
			}

			if (proxyEnv != null) {
				int colonInd = proxyEnv.indexOf(":"); //$NON-NLS-1$
				if (colonInd !=-1 && proxyEnv.length() > colonInd + 2 && !"//".equals(proxyEnv.substring(colonInd + 1, colonInd + 3))) { //$NON-NLS-1$
					proxyEnv = "http://" + proxyEnv; //$NON-NLS-1$
				}
				URI uri = new URI(proxyEnv);
				pd = new ProxyData(protocol);
				pd.setHost(Objects.requireNonNull(uri.getHost(), "no host in " + envName)); //$NON-NLS-1$
				int port = uri.getPort();
				if (port == -1) {
					throw new IllegalStateException("no port in " + envName); //$NON-NLS-1$
				}
				pd.setPort(port);
				String userInfo = uri.getUserInfo();
				if (userInfo != null) {
					String user = null;
					String password = null;
					int pwInd = userInfo.indexOf(':');
					if (pwInd >= 0) {
						user = userInfo.substring(0, pwInd);
						password = userInfo.substring(pwInd + 1);
					} else {
						user = userInfo;
					}
					pd.setUserid(user);
					pd.setPassword(password);
				}
				pd.setSource("LINUX_ENV"); //$NON-NLS-1$
				if (Policy.DEBUG_SYSTEM_PROVIDERS) {
					Policy.debug("Got Env proxy: " + pd); //$NON-NLS-1$
				}
				return pd;
			}
		} catch (URISyntaxException e) {
			// the exception contains the value, which may contain credentials
			Activator.logError("Problem during accessing system variable: " + envName + ": " + e.getReason() //$NON-NLS-1$ //$NON-NLS-2$
					+ " at index " + e.getIndex(), null); //$NON-NLS-1$
		} catch (Exception e) {
			Activator.logError(
					"Problem during accessing system variable: " + envName, e); //$NON-NLS-1$
		}

		if (isGnomeLibLoaded) {
			// Then ask Gnome
			pd = getGSettingsProxyInfo(protocol);
			if (pd != null) {
				if (Policy.DEBUG_SYSTEM_PROVIDERS) {
					Policy.debug("Got Gnome proxy: " + pd); //$NON-NLS-1$
				}
				pd.setSource("LINUX_GNOME"); //$NON-NLS-1$
				return pd;
			}
		}

		return null;
	}

	private static String getEnv(String env) {
		try {
			return System.getenv(env);
		} catch (Throwable t) {
			// Fall-back to running 'env' directly. Warning this is very slow...
			// up to 200ms
			String cmd[] = { "/bin/sh", //$NON-NLS-1$
					"-c", //$NON-NLS-1$
					"env | grep -i proxy" }; //$NON-NLS-1$
			Properties props = new Properties();
			Process proc = null;
			try {
				proc = Runtime.getRuntime().exec(cmd);
				props.load(proc.getInputStream());
			} catch (IOException e) {
				Activator.logError(
						"Problem during accessing system variable: " + env, e); //$NON-NLS-1$
			} catch (IllegalArgumentException e) {
				Activator.logError(
						"Problem during accessing system variable: " + env, e); //$NON-NLS-1$
			} finally {
				if (proc != null) {
					proc.destroy();
				}
			}
			return props.getProperty(env);
		}
	}

	private void debugPrint(String[] strs) {
		for (int i = 0; i < strs.length; i++) {
			System.out.println(i + ": " + strs[i]); //$NON-NLS-1$
		}
	}

	/** Bindings of the GLib and GIO functions used to read the GNOME settings. */
	private static final class LibGio {
		private final MethodHandle settingsNew;
		private final MethodHandle settingsGetBoolean;
		private final MethodHandle settingsGetString;
		private final MethodHandle settingsGetInt;
		private final MethodHandle settingsGetStrv;
		private final MethodHandle strfreev;
		private final MethodHandle free;

		LibGio() {
			SymbolLookup lookup = SymbolLookup.libraryLookup(LIBRARY_NAME, Arena.global());
			ValueLayout pointer = ValueLayout.ADDRESS;
			ValueLayout integer = ValueLayout.JAVA_INT;
			settingsNew = bind(lookup, "g_settings_new", FunctionDescriptor.of(pointer, pointer)); //$NON-NLS-1$
			settingsGetBoolean = bind(lookup, "g_settings_get_boolean", FunctionDescriptor.of(integer, pointer, pointer)); //$NON-NLS-1$
			settingsGetString = bind(lookup, "g_settings_get_string", FunctionDescriptor.of(pointer, pointer, pointer)); //$NON-NLS-1$
			settingsGetInt = bind(lookup, "g_settings_get_int", FunctionDescriptor.of(integer, pointer, pointer)); //$NON-NLS-1$
			settingsGetStrv = bind(lookup, "g_settings_get_strv", FunctionDescriptor.of(pointer, pointer, pointer)); //$NON-NLS-1$
			strfreev = bind(lookup, "g_strfreev", FunctionDescriptor.ofVoid(pointer)); //$NON-NLS-1$
			free = bind(lookup, "g_free", FunctionDescriptor.ofVoid(pointer)); //$NON-NLS-1$
		}

		private static MethodHandle bind(SymbolLookup lookup, String name, FunctionDescriptor descriptor) {
			return Linker.nativeLinker().downcallHandle(lookup.findOrThrow(name), descriptor);
		}

		MemorySegment newSettings(String schema) {
			try (Arena arena = Arena.ofConfined()) {
				return (MemorySegment) settingsNew.invokeExact(arena.allocateFrom(schema));
			} catch (Throwable e) {
				throw failure(e);
			}
		}

		boolean getBoolean(MemorySegment settings, String key) {
			try (Arena arena = Arena.ofConfined()) {
				return (int) settingsGetBoolean.invokeExact(settings, arena.allocateFrom(key)) != 0;
			} catch (Throwable e) {
				throw failure(e);
			}
		}

		int getInt(MemorySegment settings, String key) {
			try (Arena arena = Arena.ofConfined()) {
				return (int) settingsGetInt.invokeExact(settings, arena.allocateFrom(key));
			} catch (Throwable e) {
				throw failure(e);
			}
		}

		String getString(MemorySegment settings, String key) {
			try (Arena arena = Arena.ofConfined()) {
				MemorySegment value = (MemorySegment) settingsGetString.invokeExact(settings, arena.allocateFrom(key));
				try {
					return toString(value);
				} finally {
					free.invokeExact(value);
				}
			} catch (Throwable e) {
				throw failure(e);
			}
		}

		String[] getStringArray(MemorySegment settings, String key) {
			try (Arena arena = Arena.ofConfined()) {
				MemorySegment array = (MemorySegment) settingsGetStrv.invokeExact(settings, arena.allocateFrom(key));
				try {
					MemorySegment entries = array.reinterpret(Long.MAX_VALUE);
					List<String> values = new ArrayList<>();
					for (int i = 0;; i++) {
						MemorySegment entry = entries.getAtIndex(ValueLayout.ADDRESS, i);
						if (MemorySegment.NULL.equals(entry)) {
							return values.toArray(String[]::new);
						}
						values.add(toString(entry));
					}
				} finally {
					strfreev.invokeExact(array);
				}
			} catch (Throwable e) {
				throw failure(e);
			}
		}

		private static String toString(MemorySegment value) {
			return value.reinterpret(Long.MAX_VALUE).getString(0);
		}

		private static RuntimeException failure(Throwable e) {
			if (e instanceof Error error) {
				throw error;
			}
			return new IllegalStateException(e);
		}
	}

	private static synchronized void initializeSettings() {
		if (isGnomeLibLoaded) {
			return;
		}
		try {
			LibGio libGio = new LibGio();
			MemorySegment proxy = libGio.newSettings("org.gnome.system.proxy"); //$NON-NLS-1$
			MemorySegment http = libGio.newSettings("org.gnome.system.proxy.http"); //$NON-NLS-1$
			MemorySegment https = libGio.newSettings("org.gnome.system.proxy.https"); //$NON-NLS-1$
			MemorySegment socks = libGio.newSettings("org.gnome.system.proxy.socks"); //$NON-NLS-1$
			MemorySegment ftp = libGio.newSettings("org.gnome.system.proxy.ftp"); //$NON-NLS-1$
			fLibGio = libGio;
			proxySettings = proxy;
			httpProxySettings = http;
			httpsProxySettings = https;
			socksProxySettings = socks;
			ftpProxySettings = ftp;
			isGnomeLibLoaded = true;
			if (Policy.DEBUG_SYSTEM_PROVIDERS) {
				Policy.debug("Loaded " + LIBRARY_NAME + " library"); //$NON-NLS-1$ //$NON-NLS-2$
			}
		} catch (RuntimeException e) {
			// includes IllegalCallerException when native access is denied
			if (Policy.DEBUG_SYSTEM_PROVIDERS) {
				Policy.debug("Could not load library " + LIBRARY_NAME + ": " + e); //$NON-NLS-1$ //$NON-NLS-2$
			}
		}
	}

	protected static ProxyData getGSettingsProxyInfo(String protocol) {

		if (protocol == null) {
			return null;
		}

		if (!isGnomeLibLoaded) {
			initializeSettings();
			if (!isGnomeLibLoaded) {
				return null;
			}
		}

		// Everything else applies only if the system proxy mode is manual
		// Auto-configuration is not supported
		if (!fLibGio.getString(proxySettings, "mode").equalsIgnoreCase("manual")) { //$NON-NLS-1$ //$NON-NLS-2$
			return null;
		}

		String host;
		int port;

		switch (protocol.toLowerCase()) {
		case "http": //$NON-NLS-1$
			host = fLibGio.getString(httpProxySettings, "host"); //$NON-NLS-1$
			port = fLibGio.getInt(httpProxySettings, "port"); //$NON-NLS-1$
			break;
		case "https": //$NON-NLS-1$
			host = fLibGio.getString(httpsProxySettings, "host"); //$NON-NLS-1$
			port = fLibGio.getInt(httpsProxySettings, "port"); //$NON-NLS-1$
			break;
		case "ftp": //$NON-NLS-1$
			host = fLibGio.getString(ftpProxySettings, "host"); //$NON-NLS-1$
			port = fLibGio.getInt(ftpProxySettings, "port"); //$NON-NLS-1$
			break;
		case "socks": //$NON-NLS-1$
			host = fLibGio.getString(socksProxySettings, "host"); //$NON-NLS-1$
			port = fLibGio.getInt(socksProxySettings, "port"); //$NON-NLS-1$
			break;
		default:
			// Unknown/invalid proxy type
			return null;
		}

		ProxyData proxyData = new ProxyData(protocol);
		proxyData.setHost(host);
		proxyData.setPort(port);

		// Each proxy type is enabled only if the "host" key is non-empty and its "port" key is non-0
		if (proxyData.getHost() == null || proxyData.getPort() == 0) {
			return null;
		}

		if (protocol.equalsIgnoreCase("http")) { //$NON-NLS-1$
			// Authentication applies only to http proxies
			boolean reqAuth = fLibGio.getBoolean(httpProxySettings, "use-authentication"); //$NON-NLS-1$
			if (reqAuth) {
				proxyData.setUserid(fLibGio.getString(httpProxySettings, "authentication-user")); //$NON-NLS-1$
				proxyData.setPassword(fLibGio.getString(httpProxySettings, "authentication-password")); //$NON-NLS-1$
			}
		}

		return proxyData;
	}

	protected static String[] getGSettingsNonProxyHosts() {
		if (!isGnomeLibLoaded) {
			initializeSettings();
			if (!isGnomeLibLoaded) {
				return null;
			}
		}

		// Everything else applies only if the system proxy mode is manual
		// Auto-configuration is not supported
		if (!fLibGio.getString(proxySettings, "mode").equalsIgnoreCase("manual")) { //$NON-NLS-1$ //$NON-NLS-2$
			return null;
		}

		return fLibGio.getStringArray(proxySettings, "ignore-hosts"); //$NON-NLS-1$
	}

}
