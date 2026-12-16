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
import static org.eclipse.ant.tests.ui.testplugin.AntUITestUtil.launch;

import java.util.List;

import org.eclipse.ant.tests.ui.testplugin.AntUIBuildTest;
import org.eclipse.ant.tests.ui.testplugin.ConsoleLineTracker;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.Platform;
import org.junit.jupiter.api.Test;
import org.osgi.framework.Version;

/**
 * Characterization tests for the help and version options of the remote
 * runner, which is the {@code InternalAntRunner} of {@code org.eclipse.ant.remote}
 * launched in a separate JRE. The test names match the headless
 * {@code OptionTests}.
 * <p>
 * Cases: testHelp, testMinusH, testVersion, testProjecthelp, testMinusP,
 * testProjecthelpQuiet.
 * </p>
 * <p>
 * Skipped cases: none.
 * </p>
 */
@AntUIBuildTest
public class RemoteHelpTests {

	private static final String START_OF_HELP = "ant [options] [target [target2 [target3] ...]]"; //$NON-NLS-1$
	private static final String VERSION;

	static {
		Version antVersion = Platform.getBundle("org.apache.ant").getVersion(); //$NON-NLS-1$
		VERSION = "Apache Ant(TM) version " + antVersion.getMajor() + '.' + antVersion.getMinor() + '.' //$NON-NLS-1$
				+ antVersion.getMicro();
	}

	/**
	 * Tests the "-help" option
	 */
	@Test
	public void testHelp() throws CoreException {
		launch("echoingSepVM", "-help"); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		// differs from headless OptionTests.testHelp: 27 console lines (25 of help, a "Total time:" line and an empty line) instead of 36 messages
		assertThat(lines).hasSize(27);
		assertThat(lines.get(0)).startsWith(START_OF_HELP);
		assertThat(lines.get(25)).startsWith("Total time:"); //$NON-NLS-1$
	}

	/**
	 * Tests the "-h" option (help)
	 */
	@Test
	public void testMinusH() throws CoreException {
		launch("echoingSepVM", "-h"); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		// differs from headless OptionTests.testMinusH: 27 console lines (25 of help, a "Total time:" line and an empty line) instead of 36 messages
		assertThat(lines).hasSize(27);
		assertThat(lines.get(0)).startsWith(START_OF_HELP);
		assertThat(lines.get(25)).startsWith("Total time:"); //$NON-NLS-1$
	}

	/**
	 * Tests the "-version" option
	 */
	@Test
	public void testVersion() throws CoreException {
		launch("echoingSepVM", "-version"); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		// differs from headless OptionTests.testVersion: 3 console lines (version, a "Total time:" line and an empty line) instead of 1 message
		assertThat(lines).hasSize(3);
		assertThat(lines.get(0)).startsWith(VERSION);
		assertThat(lines.get(1)).startsWith("Total time:"); //$NON-NLS-1$
	}

	/**
	 * Tests the "-projecthelp" option
	 */
	@Test
	public void testProjecthelp() throws CoreException {
		launch("echoingSepVM", "-projecthelp"); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		// differs from headless OptionTests.testProjecthelp: 14 lines that start with the "Buildfile:" line and list the targets, "Default target:" is not the last one
		assertProjectHelp(lines);
	}

	/**
	 * Tests the "-p" option (project help)
	 */
	@Test
	public void testMinusP() throws CoreException {
		launch("echoingSepVM", "-p"); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		// differs from headless OptionTests.testMinusP: 14 lines that start with the "Buildfile:" line and list the targets, "Default target:" is not the last one
		assertProjectHelp(lines);
	}

	private static void assertProjectHelp(List<String> lines) {
		assertThat(lines).hasSize(14);
		assertThat(lines.get(0)).startsWith("Buildfile:").endsWith("echoing.xml"); //$NON-NLS-1$ //$NON-NLS-2$
		assertThat(lines.get(1)).isEqualTo("Default target:"); //$NON-NLS-1$
		assertThat(lines).contains(" echo1", "Main targets:", " echo3  An echo3!", "Subtargets:", " Bug42984", " echo2"); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
	}

	/**
	 * Tests the "-projecthelp" option when it will not show as much (quiet mode)
	 */
	@Test
	public void testProjecthelpQuiet() throws CoreException {
		launch("echoingSepVM", "-projecthelp -q"); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		assertThat(ConsoleLineTracker.getAllMessages()).containsExactly(""); //$NON-NLS-1$
	}
}
