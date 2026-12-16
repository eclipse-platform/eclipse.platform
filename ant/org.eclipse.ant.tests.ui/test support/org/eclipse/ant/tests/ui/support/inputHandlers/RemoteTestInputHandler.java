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
package org.eclipse.ant.tests.ui.support.inputHandlers;

import org.apache.tools.ant.BuildException;
import org.apache.tools.ant.input.DefaultInputHandler;
import org.apache.tools.ant.input.InputRequest;

/**
 * An input handler for tests that run Ant in a separate VM. It answers every
 * request with a fixed text, and fails when the -noinput option has been given.
 */
public class RemoteTestInputHandler extends DefaultInputHandler {

	@Override
	public void handleInput(InputRequest request) throws BuildException {
		if (System.getProperty("eclipse.ant.noInput") != null) { //$NON-NLS-1$
			throw new BuildException("Unable to respond to input request likely as a result of specifying the -noinput command"); //$NON-NLS-1$
		}
		request.setInput("testing handling input requests"); //$NON-NLS-1$
	}
}
