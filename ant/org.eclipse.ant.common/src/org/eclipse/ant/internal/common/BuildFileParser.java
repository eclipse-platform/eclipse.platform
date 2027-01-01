/*******************************************************************************
 * Copyright (c) 2026 Jörn Guy Süß and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Jörn Guy Süß - initial API and implementation
 *******************************************************************************/
package org.eclipse.ant.internal.common;

import java.io.File;
import java.text.MessageFormat;

import org.apache.tools.ant.BuildException;
import org.apache.tools.ant.Project;
import org.apache.tools.ant.ProjectHelper;

/**
 * Parsing of build files, shared by the Ant runners that run in the Eclipse JVM and in a separate JVM.
 */
public final class BuildFileParser {

	private BuildFileParser() {
		// no instances
	}

	/**
	 * Parses the build file and adds the necessary information into the given project.
	 *
	 * @param project
	 *            the project to configure
	 * @param buildFileLocation
	 *            the file system location of the build file
	 * @throws BuildException
	 *             if the build file does not exist or is not a file, or if it cannot be parsed
	 */
	public static void parse(Project project, String buildFileLocation) {
		File buildFile = new File(buildFileLocation);
		if (!buildFile.exists()) {
			throw new BuildException(MessageFormat.format(CommonAntMessages.getString("BuildFileParser.Buildfile_does_not_exist"), buildFile.getAbsolutePath())); //$NON-NLS-1$
		}
		if (!buildFile.isFile()) {
			throw new BuildException(MessageFormat.format(CommonAntMessages.getString("BuildFileParser.Buildfile_is_not_a_file"), buildFile.getAbsolutePath())); //$NON-NLS-1$
		}

		ProjectHelper.configureProject(project, buildFile);
	}
}
