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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.Socket;

import org.apache.tools.ant.Project;
import org.eclipse.ant.internal.launching.AntLaunch;
import org.eclipse.ant.internal.launching.launchConfigurations.RemoteAntBuildListener;
import org.eclipse.ant.internal.launching.launchConfigurations.RemoteAntRuntimeProcess;
import org.eclipse.debug.core.ILaunchManager;
import org.eclipse.debug.core.model.IProcess;
import org.eclipse.jdt.launching.SocketUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Tests that the output of a separate VM is not lost if the VM exits before its
 * {@link IProcess} is created.
 */
@Timeout(30)
public class RemoteAntRuntimeProcessTests {

	/** A system process that already exited. */
	private static class ExitedProcess extends Process {
		@Override
		public OutputStream getOutputStream() {
			return OutputStream.nullOutputStream();
		}

		@Override
		public InputStream getInputStream() {
			return InputStream.nullInputStream();
		}

		@Override
		public InputStream getErrorStream() {
			return InputStream.nullInputStream();
		}

		@Override
		public int waitFor() {
			return 0;
		}

		@Override
		public int exitValue() {
			return 0;
		}

		@Override
		public void destroy() {
			// already exited
		}
	}

	private AntLaunch launch;
	private int port;

	@BeforeEach
	void startListening() {
		launch = new AntLaunch(null, ILaunchManager.RUN_MODE, null);
		port = SocketUtil.findFreePort();
		new RemoteAntBuildListener(launch, UTF_8.name()).startListening(port);
	}

	@Test
	public void testOutputArrivesAfterProcessIsCreated() throws Exception {
		IProcess process;
		try (Socket socket = connect()) {
			process = createExitedProcess();
			assertFalse(process.isTerminated(), "Terminated before the output was read"); //$NON-NLS-1$
			assertFalse(launch.isTerminated(), "Launch terminated before the output was read"); //$NON-NLS-1$
			send(socket, Project.MSG_INFO, "one"); //$NON-NLS-1$
			send(socket, Project.MSG_ERR, "error"); //$NON-NLS-1$
			send(socket, Project.MSG_INFO, "two"); //$NON-NLS-1$
		}
		assertOutput(process);
	}

	@Test
	public void testOutputArrivesBeforeProcessIsCreated() throws Exception {
		try (Socket socket = connect()) {
			send(socket, Project.MSG_INFO, "one"); //$NON-NLS-1$
			send(socket, Project.MSG_ERR, "error"); //$NON-NLS-1$
			send(socket, Project.MSG_INFO, "two"); //$NON-NLS-1$
			socket.shutdownOutput();
			// The listener closes the connection after it read everything
			assertEquals(-1, socket.getInputStream().read());
		}
		assertOutput(createExitedProcess());
	}

	@Test
	public void testTerminateDoesNotWaitForOutput() throws Exception {
		try (Socket _ = connect()) {
			IProcess process = createExitedProcess();
			assertTrue(process.canTerminate());
			process.terminate();
			assertTrue(process.isTerminated());
			assertFalse(process.canTerminate());
		}
	}

	private IProcess createExitedProcess() {
		return new RemoteAntRuntimeProcess(launch, new ExitedProcess(), "exited", null); //$NON-NLS-1$
	}

	private static void assertOutput(IProcess process) throws Exception {
		while (!process.isTerminated()) {
			Thread.sleep(10);
		}
		String newLine = System.lineSeparator();
		assertEquals("one" + newLine + "two" + newLine, process.getStreamsProxy().getOutputStreamMonitor().getContents()); //$NON-NLS-1$ //$NON-NLS-2$
		assertEquals("error" + newLine, process.getStreamsProxy().getErrorStreamMonitor().getContents()); //$NON-NLS-1$
		assertEquals(0, process.getExitValue());
	}

	/** Connects as soon as the listener has opened its port. */
	private Socket connect() throws Exception {
		while (true) {
			try {
				return new Socket(InetAddress.getLoopbackAddress(), port);
			} catch (ConnectException e) {
				Thread.sleep(10);
			}
		}
	}

	private static void send(Socket socket, int priority, String message) throws IOException {
		socket.getOutputStream().write((priority + "," + message + "\n").getBytes(UTF_8)); //$NON-NLS-1$ //$NON-NLS-2$
	}
}
