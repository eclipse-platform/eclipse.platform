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
import static org.eclipse.ant.tests.ui.testplugin.AntUITestUtil.getBuildFile;
import static org.eclipse.ant.tests.ui.testplugin.AntUITestUtil.launch;

import java.io.File;
import java.util.List;

import org.eclipse.ant.tests.ui.testplugin.AntUIBuildTest;
import org.eclipse.ant.tests.ui.testplugin.ConsoleLineTracker;
import org.eclipse.core.runtime.CoreException;
import org.junit.jupiter.api.Test;

/**
 * Characterization tests for the general arguments and the output level of the
 * remote runner, which is the {@code InternalAntRunner} of
 * {@code org.eclipse.ant.remote} launched in a separate JRE. The test names
 * match the headless {@code OptionTests}.
 * <p>
 * Cases: testUnknownArg, testBuildFileWithNoArg, testBuildFileDoesNotExist,
 * testBuildFileIsNotAFile, testBuildFile, testMinusQuiet.
 * </p>
 * <p>
 * Skipped cases: none.
 * </p>
 */
@AntUIBuildTest
public class RemoteArgumentTests {

	/**
	 * Tests passing an unrecognized argument
	 */
	@Test
	public void testUnknownArg() throws CoreException {
		launch("echoingSepVM", "-listenr"); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		// differs from headless OptionTests.testUnknownArg: the message is the first console line, before the "Buildfile:" line, and "Total time:" follows BUILD SUCCESSFUL
		assertThat(lines).hasSize(7);
		assertThat(lines.get(0)).isEqualTo("Unknown argument: -listenr"); //$NON-NLS-1$
		assertThat(lines.get(1)).startsWith("Buildfile:"); //$NON-NLS-1$
		assertThat(lines.get(4)).isEqualTo("BUILD SUCCESSFUL"); //$NON-NLS-1$
		assertThat(lines.get(5)).startsWith("Total time:"); //$NON-NLS-1$
	}

	/**
	 * Tests specifying the -buildfile with no arg
	 */
	@Test
	public void testBuildFileWithNoArg() throws CoreException {
		launch("echoingSepVM", "-buildfile"); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		// differs from headless OptionTests.testBuildFileWithNoArg: no CoreException, the message and BUILD FAILED are printed to the console
		assertThat(lines).hasSize(7);
		assertThat(lines.get(0)).isEqualTo("You must specify a buildfile when using the -buildfile argument"); //$NON-NLS-1$
		assertThat(lines.get(2)).isEqualTo("BUILD FAILED"); //$NON-NLS-1$
		assertThat(lines.get(3)).isEqualTo("You must specify a buildfile when using the -buildfile argument"); //$NON-NLS-1$
		assertThat(lines.get(5)).startsWith("Total time:"); //$NON-NLS-1$
	}

	/**
	 * Tests specifying a -buildfile that does not exist
	 */
	@Test
	public void testBuildFileDoesNotExist() throws CoreException {
		String missing = new File(getBuildFile("echoing.xml").getParentFile(), "missing.xml").getAbsolutePath(); //$NON-NLS-1$ //$NON-NLS-2$
		launch("echoingSepVM", "-buildfile \"" + missing + '"'); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		assertThat(ConsoleLineTracker.getAllMessages()).containsSubsequence("BUILD FAILED", "Buildfile: " + missing + " does not exist"); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
	}

	/**
	 * Tests specifying a folder as the -buildfile
	 */
	@Test
	public void testBuildFileIsNotAFile() throws CoreException {
		String folder = getBuildFile("echoing.xml").getParentFile().getAbsolutePath(); //$NON-NLS-1$
		launch("echoingSepVM", "-buildfile \"" + folder + '"'); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		assertThat(ConsoleLineTracker.getAllMessages()).containsSubsequence("BUILD FAILED", "Buildfile: " + folder + " is not a file"); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
	}

	/**
	 * Tests specifying the -buildfile
	 */
	@Test
	public void testBuildFile() throws CoreException {
		String buildFileName = getBuildFile("echoing.xml").getAbsolutePath(); //$NON-NLS-1$
		// the build file path contains a space, so it has to be quoted
		launch("echoPropertiesSepVM", "-buildfile \"" + buildFileName + '"'); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		// differs from headless OptionTests.testBuildFile: echoing.xml is run, but the build file argument of the launch configuration is also passed and reported as unknown
		assertThat(lines).hasSize(7);
		assertThat(lines.get(0)).startsWith("Unknown argument: -buildfile ").endsWith("echoProperties.xml"); //$NON-NLS-1$ //$NON-NLS-2$
		assertThat(lines.get(1)).isEqualTo("Buildfile: " + buildFileName); //$NON-NLS-1$
		assertThat(lines.get(2)).isEqualTo("echo1:"); //$NON-NLS-1$
		assertThat(lines.get(3).trim()).isEqualTo("[echo] echo1"); //$NON-NLS-1$
		assertThat(lines.get(4)).isEqualTo("BUILD SUCCESSFUL"); //$NON-NLS-1$
	}

	/**
	 * Tests the "-quiet" still reports build successful bug 34488
	 */
	@Test
	public void testMinusQuiet() throws CoreException {
		launch("echoingSepVM", "-quiet"); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		// differs from headless OptionTests.testMinusQuiet: "Total time:" and an empty line follow BUILD SUCCESSFUL
		assertThat(lines).hasSize(4);
		assertThat(lines.get(0).trim()).isEqualTo("[echo] echo1"); //$NON-NLS-1$
		assertThat(lines.get(1)).isEqualTo("BUILD SUCCESSFUL"); //$NON-NLS-1$
		assertThat(lines.get(2)).startsWith("Total time:"); //$NON-NLS-1$
	}
}
