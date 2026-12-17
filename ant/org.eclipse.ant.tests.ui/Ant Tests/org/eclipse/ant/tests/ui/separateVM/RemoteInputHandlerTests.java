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
import org.junit.jupiter.api.Test;

/**
 * Characterization tests for the input handler options of the remote runner,
 * which is the {@code InternalAntRunner} of {@code org.eclipse.ant.remote}
 * launched in a separate JRE. The test names match the headless
 * {@code OptionTests}.
 * <p>
 * Cases: testInputHandlerWithNoArg, testInputHandlerMultiple,
 * testInputHandlerBad, testInputHandlerBad2, testInputHandlerWithMinusNoInput,
 * testMinusNoInput, testInputHandler.
 * </p>
 * <p>
 * Skipped cases: none. The headless tests use {@code AntTestInputHandler} of
 * the headless test plug-in. Here the handler is {@code RemoteTestInputHandler}
 * of the test support jar.
 * </p>
 */
@AntUIBuildTest
public class RemoteInputHandlerTests {

	private static final String HANDLER = "org.eclipse.ant.tests.ui.support.inputHandlers.RemoteTestInputHandler"; //$NON-NLS-1$
	private static final String NO_INPUT_HANDLER_MESSAGE = "Unable to respond to input request likely as a result of specifying the -noinput command"; //$NON-NLS-1$

	/**
	 * Tests specifying the -inputhandler with no arg
	 */
	@Test
	public void testInputHandlerWithNoArg() throws CoreException {
		launch("input", "-inputhandler"); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		// differs from headless OptionTests.testInputHandlerWithNoArg: no CoreException, the build does not run and the console only has an empty line
		assertThat(ConsoleLineTracker.getAllMessages()).containsExactly(""); //$NON-NLS-1$
	}

	/**
	 * Tests the "-inputhandler" option with two handlers specified...only one is
	 * allowed
	 */
	@Test
	public void testInputHandlerMultiple() throws CoreException {
		launch("input", //$NON-NLS-1$
				"-inputhandler org.apache.tools.ant.input.DefaultInputHandler -q -inputhandler org.apache.tools.ant.input.DefaultInputHandler"); //$NON-NLS-1$
		ConsoleLineTracker.waitForConsole();
		// differs from headless OptionTests.testInputHandlerMultiple: no CoreException, the build does not run and the console only has an empty line
		assertThat(ConsoleLineTracker.getAllMessages()).containsExactly(""); //$NON-NLS-1$
	}

	/**
	 * Tests the "-inputhandler" option with a input handler that is not an
	 * instance of InputHandler
	 */
	@Test
	public void testInputHandlerBad() throws CoreException {
		launch("input", "-inputhandler java.lang.StringBuffer"); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		// differs from headless OptionTests.testInputHandlerBad: no CoreException, the message is printed to the console after BUILD FAILED
		assertThat(lines).hasSize(6);
		assertThat(lines.get(1)).isEqualTo("BUILD FAILED"); //$NON-NLS-1$
		assertThat(lines.get(2)).isEqualTo(
				"The specified input handler class java.lang.StringBuffer does not implement the org.apache.tools.ant.input.InputHandler interface"); //$NON-NLS-1$
	}

	/**
	 * Tests the "-inputhandler" option with a input handler that is not a defined
	 * class
	 */
	@Test
	public void testInputHandlerBad2() throws CoreException {
		launch("input", "-inputhandler ja.lang.StringBuffer"); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		// differs from headless OptionTests.testInputHandlerBad2: no CoreException, the message is printed to the console after BUILD FAILED and ends with the cause
		assertThat(lines).hasSize(6);
		assertThat(lines.get(1)).isEqualTo("BUILD FAILED"); //$NON-NLS-1$
		assertThat(lines.get(2)).isEqualTo(
				"Unable to instantiate specified input handler class ja.lang.StringBuffer : java.lang.ClassNotFoundException"); //$NON-NLS-1$
	}

	/**
	 * Tests the "-inputhandler" option with a test input handler and the -noinput
	 * option
	 */
	@Test
	public void testInputHandlerWithMinusNoInput() throws CoreException {
		launch("input", "-inputhandler " + HANDLER + " -noinput"); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		// differs from headless OptionTests.testInputHandlerWithMinusNoInput: no CoreException, the failure is printed to the console after BUILD FAILED
		assertThat(lines).hasSize(8);
		assertThat(lines.get(3)).isEqualTo("BUILD FAILED"); //$NON-NLS-1$
		assertThat(lines.get(4)).contains("input.xml:3: ").endsWith(NO_INPUT_HANDLER_MESSAGE); //$NON-NLS-1$
	}

	/**
	 * Tests the -noinput option with the default input handler
	 */
	@Test
	public void testMinusNoInput() throws CoreException {
		launch("input", "-noinput"); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		// differs from headless OptionTests.testMinusNoInput: no CoreException, and the message is "...as a result of the user specified -noinput command" instead of "Failed to read input from Console."
		assertThat(lines).hasSize(8);
		assertThat(lines.get(3)).isEqualTo("BUILD FAILED"); //$NON-NLS-1$
		assertThat(lines.get(4)).contains("input.xml:3: ") //$NON-NLS-1$
				.endsWith("Unable to respond to input request as a result of the user specified -noinput command"); //$NON-NLS-1$
	}

	/**
	 * Tests the "-inputhandler" option with a test input handler
	 */
	@Test
	public void testInputHandler() throws CoreException {
		launch("input", "-inputhandler " + HANDLER); //$NON-NLS-1$ //$NON-NLS-2$
		ConsoleLineTracker.waitForConsole();
		List<String> lines = ConsoleLineTracker.getAllMessages();
		// differs from headless OptionTests.testInputHandler: the handled input is the third console line, after the "Buildfile:" line and the target name
		assertThat(lines).hasSize(6);
		assertThat(lines.get(0)).startsWith("Buildfile:"); //$NON-NLS-1$
		assertThat(lines.get(2).trim()).isEqualTo("[echo] testing handling input requests"); //$NON-NLS-1$
		assertThat(lines.get(3)).isEqualTo("BUILD SUCCESSFUL"); //$NON-NLS-1$
	}
}
