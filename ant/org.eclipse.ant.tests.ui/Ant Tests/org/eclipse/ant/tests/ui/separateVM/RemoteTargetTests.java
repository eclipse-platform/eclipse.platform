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
import java.util.List;

import org.eclipse.ant.tests.ui.testplugin.AntUIBuildTest;
import org.eclipse.ant.tests.ui.testplugin.ConsoleLineTracker;
import org.eclipse.core.runtime.CoreException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Characterization tests for the target arguments and the keep-going option of
 * the remote runner, which is the {@code InternalAntRunner} of
 * {@code org.eclipse.ant.remote} launched in a separate JRE. The test names
 * match the headless {@code OptionTests}.
 * <p>
 * Cases: testSpecifyBadTargetAsArg, testSpecifyBothBadAndGoodTargetsAsArg,
 * testSpecifyTargetAsArg, testSpecifyTargetAsArgWithOtherOptions,
 * testSpecifyTargetsAsArgWithOtherOptions, testSpecifyTargetAsArgAndQuiet,
 * testMinusKeepGoing, testMinusK.
 * </p>
 * <p>
 * Skipped cases: none.
 * </p>
 */
@AntUIBuildTest
public class RemoteTargetTests {

	private static final String LOG_FILE = "TestLogFile.txt"; //$NON-NLS-1$

	@AfterEach
	void deleteLogFile() throws IOException {
		Files.deleteIfExists(getIFile(LOG_FILE).getLocation().toFile().toPath());
	}

	/**
	 * Quotes the log file path, which contains a space
	 */
	private static String logFileArgument() {
		return "-logfile \"" + getIFile(LOG_FILE).getLocation().toOSString() + '"'; //$NON-NLS-1$
	}

	/**
	 * Tests specifying a target at the command line that does not exist.
	 */
	@Test
	public void testSpecifyBadTargetAsArg() throws CoreException {
		launch("echoingSepVM", "noSuchTarget"); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		// differs from headless OptionTests.testSpecifyBadTargetAsArg: no "No known target specified." message, the build fails with BUILD FAILED
		assertThat(lines).hasSize(7);
		assertThat(lines.get(0)).startsWith("Buildfile:"); //$NON-NLS-1$
		assertThat(lines.get(2)).isEqualTo("BUILD FAILED"); //$NON-NLS-1$
		assertThat(lines.get(3)).contains("Target \"noSuchTarget\" does not exist"); //$NON-NLS-1$
		assertThat(lines).noneMatch(line -> line.endsWith(":") && line.startsWith("echo")); //$NON-NLS-1$ //$NON-NLS-2$
	}

	/**
	 * Tests specifying both a non-existent target and an existent target in the
	 * command line
	 */
	@Test
	public void testSpecifyBothBadAndGoodTargetsAsArg() throws CoreException {
		launch("echoingSepVM", "noSuchTarget echo2"); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		// differs from headless OptionTests.testSpecifyBothBadAndGoodTargetsAsArg: the build fails and the existing target is not run
		assertThat(lines).hasSize(7);
		assertThat(lines.get(2)).isEqualTo("BUILD FAILED"); //$NON-NLS-1$
		assertThat(lines.get(3)).contains("Target \"noSuchTarget\" does not exist"); //$NON-NLS-1$
		assertThat(lines).doesNotContain("echo2:"); //$NON-NLS-1$
	}

	/**
	 * Tests specifying a target at the command line
	 */
	@Test
	public void testSpecifyTargetAsArg() throws CoreException {
		launch("echoingSepVM", "echo3"); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		// differs from headless OptionTests.testSpecifyTargetAsArg: 6 console lines, with the "Buildfile:" and "Total time:" lines, instead of 3 messages
		assertThat(lines).hasSize(6);
		assertThat(lines.get(0)).startsWith("Buildfile:"); //$NON-NLS-1$
		assertThat(lines.get(1)).isEqualTo("echo3:"); //$NON-NLS-1$
		assertThat(lines.get(2).trim()).isEqualTo("[echo] echo3"); //$NON-NLS-1$
		assertThat(lines.get(3)).isEqualTo("BUILD SUCCESSFUL"); //$NON-NLS-1$
		assertThat(lines.get(4)).startsWith("Total time:"); //$NON-NLS-1$
	}

	/**
	 * Tests specifying a target at the command line with other options
	 */
	@Test
	public void testSpecifyTargetAsArgWithOtherOptions() throws CoreException {
		launch("echoingSepVM", logFileArgument() + " echo3"); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		// differs from headless OptionTests.testSpecifyTargetAsArgWithOtherOptions: 7 console lines, starting with a "Using ... as build log." line, instead of 4 messages
		assertThat(lines).hasSize(7);
		assertThat(lines.get(0)).startsWith("Using ").endsWith(LOG_FILE + " file as build log."); //$NON-NLS-1$ //$NON-NLS-2$
		// ensure that echo3 target executed and only that target
		assertThat(lines.get(2)).isEqualTo("echo3:"); //$NON-NLS-1$
		assertThat(lines).doesNotContain("echo1:", "echo2:"); //$NON-NLS-1$ //$NON-NLS-2$
		assertThat(lines.get(4)).isEqualTo("BUILD SUCCESSFUL"); //$NON-NLS-1$
	}

	/**
	 * Tests specifying targets at the command line with other options
	 */
	@Test
	public void testSpecifyTargetsAsArgWithOtherOptions() throws CoreException {
		launch("echoingSepVM", logFileArgument() + " echo2 echo3"); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		// differs from headless OptionTests.testSpecifyTargetsAsArgWithOtherOptions: 9 console lines, starting with a "Using ... as build log." line, instead of 5 messages
		assertThat(lines).hasSize(9);
		assertThat(lines.get(0)).startsWith("Using ").endsWith(LOG_FILE + " file as build log."); //$NON-NLS-1$ //$NON-NLS-2$
		// ensure that echo2 target executed, followed by echo3
		assertThat(lines.get(2)).isEqualTo("echo2:"); //$NON-NLS-1$
		assertThat(lines.get(4)).isEqualTo("echo3:"); //$NON-NLS-1$
		assertThat(lines.get(6)).isEqualTo("BUILD SUCCESSFUL"); //$NON-NLS-1$
	}

	/**
	 * Tests specifying a target at the command line and quiet reporting
	 */
	@Test
	public void testSpecifyTargetAsArgAndQuiet() throws CoreException {
		launch("echoingSepVM", logFileArgument() + " echo3 -quiet"); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		// differs from headless OptionTests.testSpecifyTargetAsArgAndQuiet: 4 console lines, the echo output, BUILD SUCCESSFUL, "Total time:" and an empty line, instead of 2 messages
		assertThat(lines).hasSize(4);
		assertThat(lines.get(0).trim()).isEqualTo("[echo] echo3"); //$NON-NLS-1$
		assertThat(lines.get(1)).isEqualTo("BUILD SUCCESSFUL"); //$NON-NLS-1$
		assertThat(lines.get(2)).startsWith("Total time:"); //$NON-NLS-1$
	}

	/**
	 * Tests the "-keep-going" option
	 */
	@Test
	public void testMinusKeepGoing() throws CoreException {
		launch("failingTargetSepVM", "-keep-going"); //$NON-NLS-1$ //$NON-NLS-2$
		// differs from headless OptionTests.testMinusKeepGoing: no CoreException, the failure is reported on the console with BUILD FAILED and 12 console lines instead of 4 messages
		assertKeepGoing();
	}

	/**
	 * Tests the "-k" option
	 */
	@Test
	public void testMinusK() throws CoreException {
		launch("failingTargetSepVM", "-k"); //$NON-NLS-1$ //$NON-NLS-2$
		// differs from headless OptionTests.testMinusK: no CoreException, the failure is reported on the console with BUILD FAILED and 12 console lines instead of 4 messages
		assertKeepGoing();
	}

	private static void assertKeepGoing() {
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		assertThat(lines).hasSize(12);
		assertThat(lines.get(1)).isEqualTo("fails:"); //$NON-NLS-1$
		assertThat(lines.get(2)).startsWith("Target 'fails' failed with message"); //$NON-NLS-1$
		assertThat(lines.get(3)).isEqualTo("echos:"); //$NON-NLS-1$
		assertThat(lines.get(4).trim()).isEqualTo("[echo] Still echo on failure"); //$NON-NLS-1$
		assertThat(lines.get(5)).isEqualTo("Cannot execute 'all' - 'fails' failed or was not executed."); //$NON-NLS-1$
		assertThat(lines.get(7)).isEqualTo("BUILD FAILED"); //$NON-NLS-1$
	}
}
