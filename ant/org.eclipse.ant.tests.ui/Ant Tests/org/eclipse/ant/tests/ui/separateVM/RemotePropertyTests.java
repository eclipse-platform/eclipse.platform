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

import java.util.List;

import org.eclipse.ant.tests.ui.testplugin.AntUIBuildTest;
import org.eclipse.ant.tests.ui.testplugin.ConsoleLineTracker;
import org.eclipse.core.runtime.CoreException;
import org.junit.jupiter.api.Test;

/**
 * Characterization tests for the property options of the remote runner, which
 * is the {@code InternalAntRunner} of {@code org.eclipse.ant.remote} launched
 * in a separate JRE. The test names match the headless {@code OptionTests}.
 * The build file {@code echoProperties.xml} prints the properties of the
 * project with the {@code echoproperties} task, and the tests look for the
 * {@code [echoproperties]} lines of the properties they set.
 * <p>
 * Cases: testMinusD, testMinusDMinusd, testMinusDEmpty, testMinusDWithSpaces,
 * testMinusDebug, testPropertiesWithMinusDebug, testPropertyFileWithNoArg,
 * testPropertyFileFileNotFound, testPropertyFile,
 * testPropertyFileWithMinusDTakingPrecedence.
 * </p>
 * <p>
 * Skipped cases: none. The headless tests read the user properties of the
 * project from {@code AntTestChecker}, which is not available in a separate
 * JRE, so these tests read them from the {@code echoproperties} output.
 * </p>
 */
@AntUIBuildTest
public class RemotePropertyTests {

	private static final String CONFIG = "echoPropertiesSepVM"; //$NON-NLS-1$
	private static final String PREFIX = "[echoproperties] "; //$NON-NLS-1$

	private static void assertNoMyName(List<String> lines) {
		assertThat(lines).noneMatch(line -> line.startsWith(PREFIX + "my.name=")); //$NON-NLS-1$
	}

	private static String propertyFile() {
		return '"' + getBuildFile("buildtest1.properties").getAbsolutePath() + '"'; //$NON-NLS-1$
	}

	/**
	 * Tests properties using "-D"
	 */
	@Test
	public void testMinusD() throws CoreException {
		launch(CONFIG, "-DAntTests=testing -Declipse.is.cool=true"); //$NON-NLS-1$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		assertThat(lines).contains(PREFIX + "AntTests=testing", PREFIX + "eclipse.is.cool=true"); //$NON-NLS-1$ //$NON-NLS-2$
		assertThat(lines).anyMatch(line -> line.startsWith("BUILD SUCCESSFUL")); //$NON-NLS-1$
		assertNoMyName(lines);
	}

	/**
	 * Tests properties using "-D" and "-d" to specify debug
	 */
	@Test
	public void testMinusDMinusd() throws CoreException {
		launch(CONFIG, "-d -DAntTests=testing -Declipse.is.cool=true"); //$NON-NLS-1$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		// differs from headless OptionTests.testMinusDMinusd: the debug output is also on the console, starting with the Ant version line
		assertThat(lines.get(0)).startsWith("Apache Ant(TM) version"); //$NON-NLS-1$
		assertThat(lines).anyMatch(line -> line.startsWith("Build sequence for target(s)")); //$NON-NLS-1$
		assertThat(lines).contains(PREFIX + "AntTests=testing", PREFIX + "eclipse.is.cool=true"); //$NON-NLS-1$ //$NON-NLS-2$
		assertThat(lines).anyMatch(line -> line.startsWith("BUILD SUCCESSFUL")); //$NON-NLS-1$
		assertNoMyName(lines);
	}

	/**
	 * Tests specifying a property such as "-D=emptyStringIsMyName Bug 37007
	 */
	@Test
	public void testMinusDEmpty() throws CoreException {
		launch(CONFIG, "-D=emptyStringIsMyName -Declipse.is.cool=true"); //$NON-NLS-1$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		assertThat(lines).contains(PREFIX + "=emptyStringIsMyName", PREFIX + "eclipse.is.cool=true"); //$NON-NLS-1$ //$NON-NLS-2$
		assertThat(lines).anyMatch(line -> line.startsWith("BUILD SUCCESSFUL")); //$NON-NLS-1$
		assertNoMyName(lines);
	}

	/**
	 * Tests specifying properties that contain spaces Bug 37094
	 */
	@Test
	public void testMinusDWithSpaces() throws CoreException {
		// the arguments contain spaces, so they are quoted in the argument string of the launch configuration
		launch(CONFIG, "\"-DAntTests= testing\" \"-Declipse.is.cool=    true\""); //$NON-NLS-1$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		assertThat(lines).contains(PREFIX + "AntTests=testing", PREFIX + "eclipse.is.cool=true"); //$NON-NLS-1$ //$NON-NLS-2$
		assertThat(lines).anyMatch(line -> line.startsWith("BUILD SUCCESSFUL")); //$NON-NLS-1$
		assertNoMyName(lines);
	}

	/**
	 * Tests specifying properties when the user has incorrectly specified "-Debug"
	 * Bug 40935
	 */
	@Test
	public void testPropertiesWithMinusDebug() throws CoreException {
		launch(CONFIG, "-Debug \"-DAntTests= testing\" -Declipse.is.cool=true"); //$NON-NLS-1$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		assertThat(lines.get(0)).isEqualTo("Unknown argument: -Debug"); //$NON-NLS-1$
		assertThat(lines).contains(PREFIX + "AntTests=testing", PREFIX + "eclipse.is.cool=true"); //$NON-NLS-1$ //$NON-NLS-2$
		assertThat(lines).anyMatch(line -> line.startsWith("BUILD SUCCESSFUL")); //$NON-NLS-1$
		assertNoMyName(lines);
	}

	/**
	 * Tests when the user has incorrectly specified "-Debug" Bug 40935
	 */
	@Test
	public void testMinusDebug() throws CoreException {
		launch(CONFIG, "-Debug"); //$NON-NLS-1$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		assertThat(lines.get(0)).isEqualTo("Unknown argument: -Debug"); //$NON-NLS-1$
		assertThat(lines).anyMatch(line -> line.startsWith("BUILD SUCCESSFUL")); //$NON-NLS-1$
	}

	@Test
	public void testPropertyFileWithNoArg() throws CoreException {
		launch(CONFIG, "-propertyfile"); //$NON-NLS-1$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		// differs from headless OptionTests.testPropertyFileWithNoArg: no CoreException, the message is first printed on its own, then again after BUILD FAILED
		assertThat(lines).hasSize(7);
		assertThat(lines.get(0)).isEqualTo("You must specify a property filename when using the -propertyfile argument"); //$NON-NLS-1$
		assertThat(lines.get(2)).isEqualTo("BUILD FAILED"); //$NON-NLS-1$
		assertThat(lines.get(3)).isEqualTo("You must specify a property filename when using the -propertyfile argument"); //$NON-NLS-1$
	}

	/**
	 * A build should succeed when a property file is not found. The error is
	 * reported and the build continues.
	 */
	@Test
	public void testPropertyFileFileNotFound() throws CoreException {
		launch(CONFIG, "-propertyfile qq.txt"); //$NON-NLS-1$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		// differs from headless OptionTests.testPropertyFileFileNotFound: the message names the file ("Could not load property file qq.txt:") where headless prints "Could not load property file:"
		assertThat(lines.get(0)).startsWith("Could not load property file qq.txt: "); //$NON-NLS-1$
		assertThat(lines).anyMatch(line -> line.startsWith("BUILD SUCCESSFUL")); //$NON-NLS-1$
	}

	@Test
	public void testPropertyFile() throws CoreException {
		launch(CONFIG, "-propertyfile " + propertyFile()); //$NON-NLS-1$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		assertThat(lines).contains(PREFIX + "prop1=val1", PREFIX + "prop2=val2", PREFIX + "importFileName=toBeImported.xml"); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
		assertThat(lines).anyMatch(line -> line.startsWith("BUILD SUCCESSFUL")); //$NON-NLS-1$
		assertNoMyName(lines);
	}

	@Test
	public void testPropertyFileWithMinusDTakingPrecedence() throws CoreException {
		launch(CONFIG, "-propertyfile " + propertyFile() + " -Dprop1=fromD -Dprop3=x"); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		assertThat(lines).contains(PREFIX + "prop1=fromD", PREFIX + "prop2=val2", PREFIX + "prop3=x"); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
		assertThat(lines).doesNotContain(PREFIX + "prop1=val1"); //$NON-NLS-1$
		assertThat(lines).anyMatch(line -> line.startsWith("BUILD SUCCESSFUL")); //$NON-NLS-1$
		assertNoMyName(lines);
	}
}
