/*******************************************************************************
 * Copyright (c) 2026 jgsuess and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     jgsuess - initial API and implementation (Issue 205)
 *******************************************************************************/
package org.eclipse.ant.tests.ui.separateVM;

import static org.eclipse.ant.tests.ui.testplugin.AntUITestUtil.getLaunchConfiguration;
import static org.eclipse.ant.tests.ui.testplugin.AntUITestUtil.launch;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.eclipse.ant.tests.ui.testplugin.AntUIBuildTest;
import org.eclipse.ant.tests.ui.testplugin.ConsoleLineTracker;
import org.eclipse.ant.tests.ui.testplugin.ProjectHelper;
import org.eclipse.core.externaltools.internal.IExternalToolConstants;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.debug.core.ILaunchConfigurationWorkingCopy;
import org.eclipse.jdt.launching.IJavaLaunchConfigurationConstants;
import org.junit.jupiter.api.Test;

/**
 * Builds launched in a separate JRE must parse the build file with the Ant {@code ProjectHelper} that can parse it, not with the first one
 * registered (Issue 205). A helper that only claims {@code *.chf} files is registered ahead of Ant's XML helper through Ant's
 * {@code org.apache.tools.ant.ProjectHelper} system property. It is on the separate JRE's class path because this plug-in contributes
 * {@code lib/antUITestsSupport.jar} through the {@code org.eclipse.ant.core.antTasks} extension.
 */
@SuppressWarnings("restriction")
@AntUIBuildTest
public class ProjectHelperDispatchSepVMTests {

	/** Ant's {@code org.apache.tools.ant.ProjectHelper.HELPER_PROPERTY}. */
	private static final String HELPER_PROPERTY = "org.apache.tools.ant.ProjectHelper"; //$NON-NLS-1$
	private static final String CUSTOM_HELPER_CLASS = "org.eclipse.ant.tests.ui.support.projecthelpers.TestCustomFormatProjectHelper"; //$NON-NLS-1$
	/** Must match {@code TestCustomFormatProjectHelper.PARSED_MARKER_MESSAGE}. */
	private static final String CUSTOM_HELPER_MARKER = "TestCustomFormatProjectHelper parsed the build file"; //$NON-NLS-1$

	/**
	 * An XML build file must still be parsed by Ant's XML helper when a helper for another format is registered ahead of it. Before the fix the
	 * remote runner used the first registered helper, so the custom helper "parsed" echoing.xml and its default target never ran.
	 */
	@Test
	public void testXmlBuildFileUsesXmlHelper() throws CoreException {
		ILaunchConfigurationWorkingCopy config = withCustomHelper("echoingSepVM"); //$NON-NLS-1$
		launch(config);
		List<String> lines = consoleLines();
		assertTrue(lines.stream().anyMatch(line -> line.trim().equals("[echo] echo1")), //$NON-NLS-1$
				"the default target of echoing.xml should have run: " + lines); //$NON-NLS-1$
		assertFalse(lines.stream().anyMatch(line -> line.contains(CUSTOM_HELPER_MARKER)),
				"the custom helper must not have parsed an XML build file: " + lines); //$NON-NLS-1$
	}

	/**
	 * A build file in the custom format must be parsed by the helper that claims it.
	 */
	@Test
	public void testCustomFormatBuildFileUsesCustomHelper() throws CoreException {
		ILaunchConfigurationWorkingCopy config = withCustomHelper("echoingSepVM"); //$NON-NLS-1$
		config.setAttribute(IExternalToolConstants.ATTR_LOCATION,
				"${workspace_loc:/" + ProjectHelper.PROJECT_NAME + "/buildfiles/CustomFormat.chf}"); //$NON-NLS-1$ //$NON-NLS-2$
		launch(config);
		List<String> lines = consoleLines();
		assertTrue(lines.stream().anyMatch(line -> line.contains(CUSTOM_HELPER_MARKER)),
				"the custom helper should have parsed CustomFormat.chf: " + lines); //$NON-NLS-1$
	}

	private static ILaunchConfigurationWorkingCopy withCustomHelper(String launchConfigName) throws CoreException {
		ILaunchConfigurationWorkingCopy config = getLaunchConfiguration(launchConfigName).getWorkingCopy();
		String vmArgs = config.getAttribute(IJavaLaunchConfigurationConstants.ATTR_VM_ARGUMENTS, ""); //$NON-NLS-1$
		config.setAttribute(IJavaLaunchConfigurationConstants.ATTR_VM_ARGUMENTS,
				(vmArgs + " -D" + HELPER_PROPERTY + "=" + CUSTOM_HELPER_CLASS).trim()); //$NON-NLS-1$ //$NON-NLS-2$
		return config;
	}

	private static List<String> consoleLines() {
		ConsoleLineTracker.waitForConsole();
		return ConsoleLineTracker.getAllMessages();
	}
}
