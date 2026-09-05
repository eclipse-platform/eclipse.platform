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
 *     jgsuess - initial API and implementation (Bug 205)
 *******************************************************************************/
package org.eclipse.ant.tests.core.tests;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.eclipse.ant.tests.core.AbstractAntTest;
import org.eclipse.ant.tests.core.testplugin.AntTestChecker;
import org.eclipse.core.runtime.CoreException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests for Bug 205: antRunner must hand a build file to the {@code ProjectHelper} that declares it can parse that file (Ant's own
 * {@code ProjectHelper.configureProject(Project, File)} dispatch), not unconditionally to the first registered helper.
 * <p>
 * The tests run real builds through antRunner. They register a custom helper with Ant's {@code ProjectHelperRepository} through the
 * {@value #HELPER_PROPERTY} system property, which the repository reads when it is initialised. antRunner creates a fresh Ant class loader for
 * every build, so the repository is initialised again for each build and picks the property up. The repository registers the helper named by
 * that property first, ahead of Ant's default XML helper, so before the fix every build file, XML or not, went to the custom helper.
 * <p>
 * The custom helper lives in {@code lib/antTestsSupport.jar}, which this plugin contributes to antRunner's class path, so the Ant class loader
 * can load it by name.
 */
public class ProjectHelperDispatchTests extends AbstractAntTest {

	/** Ant's {@code org.apache.tools.ant.ProjectHelper.HELPER_PROPERTY}. */
	private static final String HELPER_PROPERTY = "org.apache.tools.ant.ProjectHelper"; //$NON-NLS-1$
	private static final String CUSTOM_HELPER_CLASS = "org.eclipse.ant.tests.core.support.projecthelpers.TestCustomFormatProjectHelper"; //$NON-NLS-1$
	/** Must match {@code TestCustomFormatProjectHelper.PARSED_MARKER_MESSAGE}. */
	private static final String CUSTOM_HELPER_MARKER = "TestCustomFormatProjectHelper parsed the build file"; //$NON-NLS-1$

	private String previousHelperProperty;

	@BeforeEach
	public void registerCustomHelper() {
		previousHelperProperty = System.getProperty(HELPER_PROPERTY);
		System.setProperty(HELPER_PROPERTY, CUSTOM_HELPER_CLASS);
	}

	@AfterEach
	public void unregisterCustomHelper() {
		if (previousHelperProperty == null) {
			System.clearProperty(HELPER_PROPERTY);
		} else {
			System.setProperty(HELPER_PROPERTY, previousHelperProperty);
		}
	}

	/**
	 * An XML build file must still be parsed by Ant's XML helper when a helper for another format is registered ahead of it. Before the fix
	 * antRunner used the first registered helper, so the custom helper "parsed" echoing.xml and its default target never ran.
	 */
	@Test
	public void testXmlBuildFileUsesXmlHelper() throws CoreException {
		run("echoing.xml"); //$NON-NLS-1$
		List<String> messages = AntTestChecker.getDefault().getMessages();
		assertTrue(messages.contains("echo1"), "the default target of echoing.xml should have run: " + messages); //$NON-NLS-1$ //$NON-NLS-2$
		assertFalse(messages.contains(CUSTOM_HELPER_MARKER), "the custom helper must not have parsed an XML build file: " + messages); //$NON-NLS-1$
		assertSuccessful();
	}

	/**
	 * A build file in the custom format must be parsed by the helper that claims it.
	 */
	@Test
	public void testCustomFormatBuildFileUsesCustomHelper() throws CoreException {
		run("CustomFormat.chf"); //$NON-NLS-1$
		List<String> messages = AntTestChecker.getDefault().getMessages();
		assertTrue(messages.contains(CUSTOM_HELPER_MARKER), "the custom helper should have parsed CustomFormat.chf: " + messages); //$NON-NLS-1$
		assertSuccessful();
	}
}
