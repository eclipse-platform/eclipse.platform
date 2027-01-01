/*******************************************************************************
 * Copyright (c) 2000, 2013 IBM Corporation and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     IBM Corporation - initial API and implementation
 *******************************************************************************/

package org.eclipse.ant.internal.launching.launchConfigurations;

import java.util.Map;

import org.eclipse.ant.internal.launching.AntLaunch;
import org.eclipse.debug.core.DebugException;
import org.eclipse.debug.core.ILaunch;
import org.eclipse.debug.core.model.IStreamsProxy;
import org.eclipse.debug.core.model.RuntimeProcess;

public class RemoteAntRuntimeProcess extends RuntimeProcess {

	/**
	 * Whether waiting for the output is over. Must not have an initializer: the super constructor starts the thread that sets this field, and an
	 * initializer would run after it.
	 */
	private volatile boolean fOutputDone;

	/**
	 * Constructs a RuntimeProcess on the given system process with the given name, adding this process to the given launch. Sets the streams proxy to
	 * an AntStreamsProxy if output is captured.
	 */
	public RemoteAntRuntimeProcess(ILaunch launch, Process process, String name, Map<String, String> attributes) {
		super(launch, process, name, attributes);
	}

	@Override
	protected IStreamsProxy createStreamsProxy() {
		return new AntStreamsProxy();
	}

	@Override
	protected void terminated() {
		// The output arrives through a socket and can lag behind the exit of the process
		if (getLaunch() instanceof AntLaunch launch) {
			RemoteAntBuildListener listener = launch.getOutputListener();
			if (listener != null) {
				listener.awaitOutput(this);
			}
		}
		fOutputDone = true;
		super.terminated();
	}

	/**
	 * A process that exited before this object was created counts as running until its output is read, because reading stops once the launch is
	 * terminated.
	 */
	@Override
	public boolean isTerminated() {
		return fOutputDone && super.isTerminated();
	}

	@Override
	public boolean canTerminate() {
		return !isTerminated();
	}

	@Override
	public void terminate() throws DebugException {
		super.terminate();
		// The user does not want to wait for the remaining output
		fOutputDone = true;
	}
}
