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
 *     jgsuess - initial API and implementation
 *******************************************************************************/
package org.eclipse.ant.tests.ui.support.listeners;

import org.apache.tools.ant.BuildEvent;
import org.apache.tools.ant.BuildListener;

/**
 * A build listener that reports on the standard output that it has been
 * instantiated and registered, for tests that run Ant in a separate VM.
 */
public class RemoteTestBuildListener implements BuildListener {

	@Override
	public void buildStarted(BuildEvent event) {
		System.out.println("RemoteTestBuildListener buildStarted"); //$NON-NLS-1$
	}

	@Override
	public void buildFinished(BuildEvent event) {
		// do nothing
	}

	@Override
	public void targetStarted(BuildEvent event) {
		// do nothing
	}

	@Override
	public void targetFinished(BuildEvent event) {
		// do nothing
	}

	@Override
	public void taskStarted(BuildEvent event) {
		// do nothing
	}

	@Override
	public void taskFinished(BuildEvent event) {
		// do nothing
	}

	@Override
	public void messageLogged(BuildEvent event) {
		// do nothing
	}
}
