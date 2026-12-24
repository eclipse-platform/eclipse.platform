/*******************************************************************************
 * Copyright (c) 2026 jgsuess and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *******************************************************************************/
package org.eclipse.ant.tests.core.tests;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

import org.eclipse.ant.tests.core.AbstractAntTest;
import org.eclipse.ant.tests.core.testplugin.AntTestChecker;
import org.eclipse.ant.tests.core.testplugin.ProjectHelper;
import org.eclipse.core.runtime.CoreException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

/**
 * Tests for the prelude of a build file: the tasks at the top level, outside any target. Command-line Ant runs the prelude once per build, with all
 * tasks, types and <code>-D</code> properties available. See https://github.com/eclipse-platform/eclipse.platform/issues/616.
 */
public class PreludeTests extends AbstractAntTest {

	private static final String TARGET = "main"; //$NON-NLS-1$
	private static final String HELP_TEXT = "Default target:"; //$NON-NLS-1$

	private File output;

	@BeforeEach
	public void deleteOutput() throws Exception {
		output = new File(getProject().getFolder(ProjectHelper.BUILDFILES_FOLDER).getLocation().toFile(), "prelude-out.txt"); //$NON-NLS-1$
		Files.deleteIfExists(output.toPath());
	}

	private List<String> outputLines() throws IOException {
		if (!output.exists()) {
			return List.of();
		}
		return Files.readAllLines(output.toPath()).stream().filter(line -> !line.isBlank()).toList();
	}

	@Test
	public void testPreludeContributedTask() throws CoreException {
		run("PreludeContributedTask.xml"); //$NON-NLS-1$
		assertSuccessful();
	}

	@Test
	public void testPreludeContributedTaskWithTargetArg() throws CoreException {
		run("PreludeContributedTask.xml", new String[] { TARGET }); //$NON-NLS-1$
		assertSuccessful();
	}

	@Test
	public void testPreludeContributedTaskGetTargets() throws CoreException {
		assertThat(getTargetNames("PreludeContributedTask.xml")).contains(TARGET); //$NON-NLS-1$
	}

	@Test
	@Disabled("Fails on master: the prelude runs twice when a target name is in the arguments; see #3115")
	public void testPreludeRunsOnceWithTargetArg() throws Exception {
		run("PreludeAppendLine.xml", new String[] { TARGET }); //$NON-NLS-1$
		assertThat(outputLines()).hasSize(1);
	}

	@Test
	@Disabled("Fails on master: the pre-parse does not substitute variables in properties; see #3115")
	public void testPreludeSeesSubstitutedPropertyWithTargetArg() throws Exception {
		run("PreludeAppendProperty.xml", new String[] { "-Dp=${eclipse_home}", TARGET }); //$NON-NLS-1$ //$NON-NLS-2$
		List<String> lines = outputLines();
		assertThat(lines).isNotEmpty();
		assertThat(lines).allSatisfy(line -> assertThat(line).doesNotContain("${")); //$NON-NLS-1$
	}

	@Test
	@Disabled("Fails on master: -projecthelp parses in a project without contributed tasks; see #3115")
	public void testProjecthelpPreludeContributedTask() throws CoreException {
		run("PreludeContributedTask.xml", new String[] { "-projecthelp" }); //$NON-NLS-1$ //$NON-NLS-2$
		assertThat(AntTestChecker.getDefault().getMessages()).anyMatch(message -> message.startsWith(HELP_TEXT));
	}

	@Test
	@Disabled("Fails on master: -projecthelp parses without the -D properties; see #3115")
	public void testProjecthelpPreludeSeesMinusD() throws Exception {
		run("PreludeAppendProperty.xml", new String[] { "-Dp=x", "-projecthelp" }); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
		assertThat(outputLines()).containsExactly("x"); //$NON-NLS-1$
	}

	@Test
	public void testProjecthelpRunsPreludeOnce() throws Exception {
		run("PreludeAppendLine.xml", new String[] { "-projecthelp" }); //$NON-NLS-1$ //$NON-NLS-2$
		assertThat(outputLines()).hasSize(1);
	}

	@Test
	@Disabled("Fails on master: -projecthelp parses in a project without contributed types; see #3115")
	public void testProjecthelpPreludeContributedType() throws CoreException {
		run("PreludeContributedType.xml", new String[] { "-projecthelp" }); //$NON-NLS-1$ //$NON-NLS-2$
		assertThat(AntTestChecker.getDefault().getMessages()).anyMatch(message -> message.startsWith(HELP_TEXT));
	}

	@Test
	@Disabled("Fails on master: the prelude runs twice with -projecthelp and a target name in the arguments; see #3115")
	public void testProjecthelpPreludeRunsOnceWithTargetArg() throws Exception {
		run("PreludeAppendLine.xml", new String[] { "-projecthelp", TARGET }); //$NON-NLS-1$ //$NON-NLS-2$
		assertThat(outputLines()).hasSize(1);
	}
}
