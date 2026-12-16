/*******************************************************************************
 *  Copyright (c) 2026 jgsuess and others.
 *
 *  This program and the accompanying materials
 *  are made available under the terms of the Eclipse Public License 2.0
 *  which accompanies this distribution, and is available at
 *  https://www.eclipse.org/legal/epl-2.0/
 *
 *  SPDX-License-Identifier: EPL-2.0
 *
 *  Contributors:
 *     jgsuess - initial API and implementation
 *******************************************************************************/

package org.eclipse.ant.tests.ui.separateVM;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.ant.tests.ui.testplugin.AntUITestUtil.getIFile;
import static org.eclipse.ant.tests.ui.testplugin.AntUITestUtil.launch;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.eclipse.ant.tests.ui.testplugin.AntUIBuildTest;
import org.eclipse.ant.tests.ui.testplugin.ConsoleLineTracker;
import org.eclipse.core.runtime.CoreException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Characterization tests for the listener, logger and log file options of the
 * remote runner, which is the {@code InternalAntRunner} of
 * {@code org.eclipse.ant.remote} launched in a separate JRE. The test names
 * match the headless {@code OptionTests}.
 * <p>
 * Cases: testListenerBad, testListenerWithNoArg, testListenerClassNotFound,
 * testListener, testListenerMultiple, testListenerMultipleWithBad,
 * testLoggerWithNoArg, testLoggerBad, testTwoLoggers, testLogFileWithNoArg,
 * testLogFile.
 * </p>
 * <p>
 * Skipped cases: none. The headless tests use listener classes of the headless
 * test plug-in. Here the listener is {@code RemoteTestBuildListener} of the
 * test support jar, which prints a line on its {@code buildStarted} event.
 * </p>
 */
@AntUIBuildTest
public class RemoteListenerTests {

	private static final String LISTENER = "org.eclipse.ant.tests.ui.support.listeners.RemoteTestBuildListener"; //$NON-NLS-1$
	private static final String LISTENER_OUTPUT = "RemoteTestBuildListener buildStarted"; //$NON-NLS-1$
	private static final String LOG_FILE = "TestLogFile.txt"; //$NON-NLS-1$

	@AfterEach
	void deleteLogFile() throws IOException {
		Files.deleteIfExists(getIFile(LOG_FILE).getLocation().toFile().toPath());
	}

	/**
	 * Tests the "-listener" option with a listener that is not an instance of
	 * BuildListener
	 */
	@Test
	public void testListenerBad() throws CoreException {
		launch("echoingSepVM", "-listener java.lang.String"); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		// differs from headless OptionTests.testListenerBad: no CoreException, the message is printed to the console after BUILD FAILED
		assertThat(lines).hasSize(6);
		assertThat(lines.get(1)).isEqualTo("BUILD FAILED"); //$NON-NLS-1$
		assertThat(lines.get(2)).isEqualTo(
				"java.lang.String which was specified to be a build listener is not an instance of org.apache.tools.ant.BuildListener."); //$NON-NLS-1$
	}

	/**
	 * Tests specifying the -listener with no arg
	 */
	@Test
	public void testListenerWithNoArg() throws CoreException {
		launch("echoingSepVM", "-listener"); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		// differs from headless OptionTests.testListenerWithNoArg: no CoreException, the build does not run and the console only has an empty line
		assertThat(ConsoleLineTracker.getAllMessages()).containsExactly(""); //$NON-NLS-1$
	}

	/**
	 * Tests specifying the -listener with a class that will not be found
	 */
	@Test
	public void testListenerClassNotFound() throws CoreException {
		launch("echoingSepVM", "-listener TestBuildListener"); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		// differs from headless OptionTests.testListenerClassNotFound: no CoreException, the ClassNotFoundException message is printed to the console after BUILD FAILED
		assertThat(lines).hasSize(6);
		assertThat(lines.get(1)).isEqualTo("BUILD FAILED"); //$NON-NLS-1$
		assertThat(lines.get(2)).isEqualTo("java.lang.ClassNotFoundException: TestBuildListener"); //$NON-NLS-1$
	}

	/**
	 * Tests specifying the -listener option
	 */
	@Test
	public void testListener() throws CoreException {
		launch("echoingSepVM", "-listener " + LISTENER); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		// differs from headless OptionTests.testListener: the listener is observed through the line it prints, which comes before the "Buildfile:" line
		assertThat(lines).hasSize(7);
		assertThat(lines.get(0)).isEqualTo(LISTENER_OUTPUT);
		assertThat(lines.get(1)).startsWith("Buildfile:"); //$NON-NLS-1$
		assertThat(lines.get(4)).isEqualTo("BUILD SUCCESSFUL"); //$NON-NLS-1$
	}

	/**
	 * Tests specifying the -listener option multiple times...which is allowed
	 */
	@Test
	public void testListenerMultiple() throws CoreException {
		launch("echoingSepVM", "-listener " + LISTENER + " -listener " + LISTENER); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		// differs from headless OptionTests.testListenerMultiple: the two listeners are observed through the line each one prints
		assertThat(lines).hasSize(8);
		assertThat(lines.subList(0, 2)).containsExactly(LISTENER_OUTPUT, LISTENER_OUTPUT);
		assertThat(lines.get(5)).isEqualTo("BUILD SUCCESSFUL"); //$NON-NLS-1$
	}

	/**
	 * Tests specifying the -listener option multiple times, with one missing the
	 * arg
	 */
	@Test
	public void testListenerMultipleWithBad() throws CoreException {
		launch("echoingSepVM", "-listener " + LISTENER + " -q -listener -verbose"); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
		ConsoleLineTracker.waitForConsole();
		// differs from headless OptionTests.testListenerMultipleWithBad: no CoreException, the build does not run and the console only has an empty line
		assertThat(ConsoleLineTracker.getAllMessages()).containsExactly(""); //$NON-NLS-1$
	}

	/**
	 * Tests specifying the -logger with no arg
	 */
	@Test
	public void testLoggerWithNoArg() throws CoreException {
		launch("echoingSepVM", "-logger"); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		// differs from headless OptionTests.testLoggerWithNoArg: no CoreException, the build does not run and the console only has an empty line
		assertThat(ConsoleLineTracker.getAllMessages()).containsExactly(""); //$NON-NLS-1$
	}

	/**
	 * Tests the "-logger" option with a logger that is not an instance of
	 * BuildLogger
	 */
	@Test
	public void testLoggerBad() throws CoreException {
		launch("echoingSepVM", "-logger java.lang.String"); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		// differs from headless OptionTests.testLoggerBad: no CoreException, the build does not run and the console only has an empty line
		assertThat(ConsoleLineTracker.getAllMessages()).containsExactly(""); //$NON-NLS-1$
	}

	/**
	 * Tests the "-logger" option with two loggers specified...only one is allowed
	 */
	@Test
	public void testTwoLoggers() throws CoreException {
		launch("echoingSepVM", "-logger java.lang.String -q -logger java.lang.String"); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		// differs from headless OptionTests.testTwoLoggers: no CoreException, the build does not run and the console only has an empty line
		assertThat(ConsoleLineTracker.getAllMessages()).containsExactly(""); //$NON-NLS-1$
	}

	/**
	 * Tests specifying the -logfile with no arg
	 */
	@Test
	public void testLogFileWithNoArg() throws CoreException {
		launch("echoingSepVM", "-logfile"); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		// differs from headless OptionTests.testLogFileWithNoArg: no CoreException, the message and BUILD FAILED are printed to the console
		assertThat(lines).hasSize(7);
		assertThat(lines.get(0)).isEqualTo("You must specify a log file when using the -log argument"); //$NON-NLS-1$
		assertThat(lines.get(2)).isEqualTo("BUILD FAILED"); //$NON-NLS-1$
		assertThat(lines.get(3)).isEqualTo("You must specify a log file when using the -log argument"); //$NON-NLS-1$
	}

	/**
	 * Tests specifying the -logfile
	 */
	@Test
	public void testLogFile() throws CoreException, IOException {
		Path logFile = getIFile(LOG_FILE).getLocation().toFile().toPath();
		// the log file path contains a space, so it has to be quoted
		launch("echoingSepVM", "-logfile \"" + logFile + '"'); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		// differs from headless OptionTests.testLogFile: the log file is created but stays empty, the build output is on the console after a "Using ... as build log." line
		assertThat(lines).hasSize(7);
		assertThat(lines.get(0)).isEqualTo("Using " + logFile + " file as build log."); //$NON-NLS-1$ //$NON-NLS-2$
		assertThat(lines.get(1)).startsWith("Buildfile:"); //$NON-NLS-1$
		assertThat(logFile).exists();
		assertThat(Files.readString(logFile)).isEmpty();
	}
}
