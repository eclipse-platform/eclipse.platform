/*******************************************************************************
 * Copyright (c) 2000, 2026 IBM Corporation and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     IBM Corporation - initial API and implementation
 *     Hannes Wellmann - add ConsoleLog class working without OSGi
 *******************************************************************************/
package org.eclipse.core.internal.runtime;

import java.io.PrintStream;
import java.lang.reflect.Proxy;
import java.util.Collection;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.eclipse.core.runtime.ILog;
import org.eclipse.core.runtime.ILogListener;
import org.eclipse.core.runtime.ISafeRunnable;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.Plugin;
import org.eclipse.core.runtime.SafeRunner;
import org.eclipse.equinox.log.LogFilter;
import org.eclipse.equinox.log.Logger;
import org.eclipse.equinox.log.SynchronousLogListener;
import org.osgi.framework.Bundle;
import org.osgi.service.log.LogEntry;

public class Log implements ILog, SynchronousLogListener, LogFilter {
	final Bundle bundle;
	private final Logger logger;
	private final Set<ILogListener> logListeners = ConcurrentHashMap.newKeySet();

	public Log(Bundle plugin, Logger logger) {
		if (plugin == null) {
			throw new IllegalArgumentException("Logging bundle must not be null."); //$NON-NLS-1$
		}
		this.bundle = plugin;
		this.logger = logger;
	}

	/**
	 * Adds the given log listener to this log.  Subsequently the log listener will
	 * receive notification of all log events passing through this log.
	 *
	 * @see Platform#addLogListener(ILogListener)
	 */
	@Override
	public void addLogListener(ILogListener listener) {
		logListeners.add(listener);
	}

	/**
	 * Returns the plug-in with which this log is associated.
	 */
	@Override
	public Bundle getBundle() {
		return bundle;
	}

	/**
	 * Logs the given status.  The status is distributed to the log listeners
	 * installed on this log and then to the log listeners installed on the platform.
	 *
	 * @see Plugin#getLog()
	 */
	@Override
	public void log(final IStatus status) {
		if (logger == null) {
			// can happen on system shutdown...
			printToStream(status, System.out);
			return;
		}
		// Log to the logger
		logger.log(PlatformLogWriter.getLog(status), PlatformLogWriter.getLevel(status), status.getMessage(), status.getException());
	}

	private static void printToStream(IStatus status, PrintStream stream) {
		stream.println(status);
		Throwable exception = status.getException();
		if (exception != null) {
			exception.printStackTrace(stream);
		}
	}

	/**
	 * Removes the given log listener to this log.  Subsequently the log listener will
	 * no longer receive notification of log events passing through this log.
	 *
	 * @see Platform#removeLogListener(ILogListener)
	 */
	@Override
	public void removeLogListener(ILogListener listener) {
		logListeners.remove(listener);
	}

	@Override
	public void logged(LogEntry entry) {
		logToListeners(PlatformLogWriter.convertToStatus(entry), logListeners, bundle);
	}

	private static void logToListeners(IStatus status, Collection<ILogListener> listeners, Bundle bundle) {
		for (final ILogListener listener : listeners) {
			ISafeRunnable code = new ISafeRunnable() {
				@Override
				public void run() throws Exception {
					listener.logging(status, bundle.getSymbolicName());
				}

				@Override
				public void handleException(Throwable e) {
					//Ignore
				}
			};
			SafeRunner.run(code);
		}
	}

	@Override
	public boolean isLoggable(Bundle loggingBundle, String loggerName, int logLevel) {
		return PlatformLogWriter.EQUINOX_LOGGER_NAME.equals(loggerName) && bundle.getBundleId() == loggingBundle.getBundleId();
	}

	public static class ConsoleLog implements ILog {
		private final Set<ILogListener> logListeners = ConcurrentHashMap.newKeySet();
		private final Bundle bundleStub;

		public ConsoleLog(Class<?> context) {
			String name = context.getPackageName().isEmpty() ? "<empty package>" : context.getPackageName(); //$NON-NLS-1$
			this.bundleStub = (Bundle) Proxy.newProxyInstance(Log.class.getClassLoader(),
					new Class<?>[] { Bundle.class }, (proxy, method, args) -> (switch (method.getName()) {
					case "getSymbolicName" -> name; //$NON-NLS-1$
					case "toString" -> "Bundle dummy for package: " + name; //$NON-NLS-1$ //$NON-NLS-2$
					default -> throw new UnsupportedOperationException("Not running in an OSGi runtime"); //$NON-NLS-1$
					}));
		}

		@Override
		public void log(IStatus status) {
			PrintStream stream = status.getSeverity() == IStatus.ERROR ? System.err : System.out;
			printToStream(status, stream);
			logToListeners(status, logListeners, bundleStub);
		}

		@Override
		public Bundle getBundle() {
			return bundleStub;
		}

		@Override
		public void addLogListener(ILogListener listener) {
			logListeners.add(listener);
		}

		@Override
		public void removeLogListener(ILogListener listener) {
			logListeners.remove(listener);
		}
	}

}
