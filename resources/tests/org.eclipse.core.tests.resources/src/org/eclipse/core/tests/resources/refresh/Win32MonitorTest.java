/*******************************************************************************
 * Copyright (c) 2026 vogella GmbH and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Lars Vogel - initial API and implementation
 *******************************************************************************/
package org.eclipse.core.tests.resources.refresh;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.core.resources.ResourcesPlugin.getWorkspace;
import static org.eclipse.core.tests.resources.ResourceTestUtil.createInWorkspace;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.eclipse.core.internal.resources.refresh.win32.Win32Natives;
import org.eclipse.core.internal.resources.refresh.win32.Win32RefreshProvider;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.refresh.IRefreshMonitor;
import org.eclipse.core.resources.refresh.IRefreshResult;
import org.eclipse.core.runtime.Platform.OS;
import org.eclipse.core.tests.resources.util.WorkspaceResetExtension;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests the native Windows change notifications behind the Win32 refresh monitor.
 */
@ExtendWith(WorkspaceResetExtension.class)
public class Win32MonitorTest {

	private static final int ERROR_FILE_NOT_FOUND = 2;
	private static final int ERROR_PATH_NOT_FOUND = 3;

	@BeforeAll
	public static void requireWindows() {
		assumeTrue(OS.isWindows(), "Win32 change notifications are only available on Windows");
	}

	@Test
	public void testChangeNotificationIsSignaled(@TempDir Path directory) throws Exception {
		long handle = Win32Natives.FindFirstChangeNotification(directory.toString(), true,
				Win32Natives.FILE_NOTIFY_CHANGE_FILE_NAME | Win32Natives.FILE_NOTIFY_CHANGE_LAST_WRITE);
		assertThat(handle).isNotEqualTo(Win32Natives.INVALID_HANDLE_VALUE);
		try {
			long[] handles = { handle };
			assertThat(Win32Natives.WaitForMultipleObjects(1, handles, false, 100))
					.isEqualTo(Win32Natives.WAIT_TIMEOUT);

			Files.writeString(directory.resolve("created.txt"), "content");
			assertThat(Win32Natives.WaitForMultipleObjects(1, handles, false, 5000))
					.isEqualTo(Win32Natives.WAIT_OBJECT_0);

			assertThat(Win32Natives.FindNextChangeNotification(handle)).isTrue();
		} finally {
			assertThat(Win32Natives.FindCloseChangeNotification(handle)).isTrue();
		}
	}

	@Test
	public void testSecondHandleIndexIsReported(@TempDir Path first, @TempDir Path second) throws Exception {
		long firstHandle = Win32Natives.FindFirstChangeNotification(first.toString(), false,
				Win32Natives.FILE_NOTIFY_CHANGE_FILE_NAME);
		long secondHandle = Win32Natives.FindFirstChangeNotification(second.toString(), false,
				Win32Natives.FILE_NOTIFY_CHANGE_FILE_NAME);
		try {
			Files.writeString(second.resolve("created.txt"), "content");
			assertThat(Win32Natives.WaitForMultipleObjects(2, new long[] { firstHandle, secondHandle }, false, 5000))
					.isEqualTo(Win32Natives.WAIT_OBJECT_0 + 1);
		} finally {
			Win32Natives.FindCloseChangeNotification(firstHandle);
			Win32Natives.FindCloseChangeNotification(secondHandle);
		}
	}

	@Test
	public void testMissingDirectorySetsLastError(@TempDir Path directory) {
		String missing = directory.resolve("does-not-exist").toString();
		long handle = Win32Natives.FindFirstChangeNotification(missing, false,
				Win32Natives.FILE_NOTIFY_CHANGE_FILE_NAME);
		assertThat(handle).isEqualTo(Win32Natives.INVALID_HANDLE_VALUE);
		assertThat(Win32Natives.GetLastError()).isIn(ERROR_FILE_NOT_FOUND, ERROR_PATH_NOT_FOUND);
	}

	@Test
	public void testWaitOnClosedHandleFails(@TempDir Path directory) {
		long handle = Win32Natives.FindFirstChangeNotification(directory.toString(), false,
				Win32Natives.FILE_NOTIFY_CHANGE_FILE_NAME);
		assertThat(Win32Natives.FindCloseChangeNotification(handle)).isTrue();
		assertThat(Win32Natives.WaitForMultipleObjects(1, new long[] { handle }, false, 100))
				.isEqualTo(Win32Natives.WAIT_FAILED);
		assertThat(Win32Natives.GetLastError()).isEqualTo(Win32Natives.ERROR_INVALID_HANDLE);
	}

	@Test
	public void testMonitorRequestsRefreshOnExternalChange() throws Exception {
		IProject project = getWorkspace().getRoot().getProject("Win32MonitorTest");
		createInWorkspace(project);
		List<IResource> refreshed = new CopyOnWriteArrayList<>();
		IRefreshMonitor monitor = new Win32RefreshProvider().installMonitor(project, new IRefreshResult() {
			@Override
			public void refresh(IResource resource) {
				refreshed.add(resource);
			}

			@Override
			public void monitorFailed(IRefreshMonitor failedMonitor, IResource resource) {
				// recorded through refreshed staying empty
			}
		}, null);
		assertThat(monitor).isNotNull();
		try {
			Files.writeString(project.getLocation().append("external.txt").toPath(), "content");
			long deadline = System.currentTimeMillis() + 10_000;
			while (refreshed.isEmpty() && System.currentTimeMillis() < deadline) {
				Thread.sleep(50);
			}
			assertThat(refreshed).contains(project);
		} finally {
			monitor.unmonitor(null);
		}
	}
}
