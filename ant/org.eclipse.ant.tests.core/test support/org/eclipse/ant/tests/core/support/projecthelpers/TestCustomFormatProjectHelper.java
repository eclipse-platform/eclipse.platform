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
package org.eclipse.ant.tests.core.support.projecthelpers;

import java.io.File;

import org.apache.tools.ant.BuildException;
import org.apache.tools.ant.Project;
import org.apache.tools.ant.ProjectHelper;
import org.apache.tools.ant.Target;
import org.apache.tools.ant.taskdefs.Echo;
import org.apache.tools.ant.types.Resource;

/**
 * A minimal {@link ProjectHelper} that only claims build files with the {@value #EXTENSION} extension, used to verify that antRunner dispatches to
 * the {@link ProjectHelper} that can actually parse the given build file (via {@link ProjectHelper#configureProject(Project, File)}) rather than
 * always using the first {@link ProjectHelper} found on the classpath (Bug 205).
 * <p>
 * This helper never parses XML: {@link #parse(Project, Object)} builds the project's single default target programmatically, logging
 * {@value #PARSED_MARKER_MESSAGE} so tests can confirm this helper - and not the default XML helper - handled the file.
 */
public class TestCustomFormatProjectHelper extends ProjectHelper {

	public static final String EXTENSION = ".chf"; //$NON-NLS-1$
	public static final String PARSED_MARKER_MESSAGE = "TestCustomFormatProjectHelper parsed the build file"; //$NON-NLS-1$
	private static final String DEFAULT_TARGET_NAME = "default"; //$NON-NLS-1$

	@Override
	public boolean canParseBuildFile(Resource buildFile) {
		return buildFile.getName() != null && buildFile.getName().endsWith(EXTENSION);
	}

	@Override
	public void parse(Project project, Object source) throws BuildException {
		if (!(source instanceof File)) {
			throw new BuildException("TestCustomFormatProjectHelper only supports File sources"); //$NON-NLS-1$
		}
		Target target = new Target();
		target.setName(DEFAULT_TARGET_NAME);
		target.setProject(project);

		Echo echo = new Echo();
		echo.setProject(project);
		echo.setOwningTarget(target);
		echo.setTaskName("echo"); //$NON-NLS-1$
		echo.setMessage(PARSED_MARKER_MESSAGE);
		target.addTask(echo);

		project.addTarget(target);
		project.setDefault(DEFAULT_TARGET_NAME);
	}
}
