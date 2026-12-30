/*******************************************************************************
 * Copyright (c) 2000, 2026 IBM Corporation and others.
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
package org.eclipse.core.tests.internal.localstore;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.core.resources.ResourcesPlugin.getWorkspace;
import static org.eclipse.core.tests.resources.ResourceTestUtil.buildResources;
import static org.eclipse.core.tests.resources.ResourceTestUtil.createInFileSystem;
import static org.eclipse.core.tests.resources.ResourceTestUtil.createInWorkspace;
import static org.eclipse.core.tests.resources.ResourceTestUtil.createInputStream;
import static org.eclipse.core.tests.resources.ResourceTestUtil.createUniqueString;
import static org.eclipse.core.tests.resources.ResourceTestUtil.ensureOutOfSync;
import static org.eclipse.core.tests.resources.ResourceTestUtil.isLocal;
import static org.eclipse.core.tests.resources.ResourceTestUtil.removeFromFileSystem;
import static org.eclipse.core.tests.resources.ResourceTestUtil.removeFromWorkspace;
import static org.eclipse.core.tests.resources.ResourceTestUtil.waitForRefresh;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.lang.reflect.Proxy;
import java.net.URI;
import java.nio.file.Path;
import org.eclipse.core.filesystem.IFileInfo;
import org.eclipse.core.filesystem.IFileStore;
import org.eclipse.core.internal.localstore.FileSystemResourceManager;
import org.eclipse.core.internal.resources.File;
import org.eclipse.core.internal.resources.ICoreConstants;
import org.eclipse.core.internal.resources.Project;
import org.eclipse.core.internal.resources.Resource;
import org.eclipse.core.internal.resources.ResourceInfo;
import org.eclipse.core.internal.resources.Workspace;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IProjectDescription;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.IWorkspaceRunnable;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.core.tests.internal.filesystem.bug440110.Bug440110FileSystem;
import org.eclipse.core.tests.resources.util.WorkspaceResetExtension;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(WorkspaceResetExtension.class)
public class FileSystemResourceManagerTest implements ICoreConstants {

	private IProject project;

	@BeforeEach
	public void createTestProject() throws CoreException {
		project = getWorkspace().getRoot().getProject("Project");
		createInWorkspace(project);
	}

	@Test
	public void testBug440110() throws Exception {
		String projectName = createUniqueString();
		IWorkspace workspace = getWorkspace();
		project = workspace.getRoot().getProject(projectName);
		IProjectDescription projectDescription = workspace.newProjectDescription(projectName);
		projectDescription.setLocationURI(new URI(Bug440110FileSystem.SCHEME + "://" + projectName));
		project.create(projectDescription, null);
		project.open(null);
		assertEquals(Bug440110FileSystem.SCHEME, project.getLocationURI().getScheme());

		IFolder folder = project.getFolder("folder");
		folder.create(true, true, null);
		assertEquals(Bug440110FileSystem.SCHEME, folder.getLocationURI().getScheme());

		Bug440110FileSystem.clearFetchedFileTree();
		folder.refreshLocal(IResource.DEPTH_ZERO, null);
		assertFalse(Bug440110FileSystem.hasFetchedFileTree());

		Bug440110FileSystem.clearFetchedFileTree();
		folder.refreshLocal(IResource.DEPTH_ONE, null);
		assertTrue(Bug440110FileSystem.hasFetchedFileTree());

		Bug440110FileSystem.clearFetchedFileTree();
		folder.refreshLocal(IResource.DEPTH_INFINITE, null);
		assertTrue(Bug440110FileSystem.hasFetchedFileTree());
	}

	/**
	 * A custom location set by another thread while the inherited location is
	 * computed must not be overwritten by the inherited one.
	 */
	@Test
	public void testCustomLocationSetWhileInheritedLocationIsComputed(@TempDir Path tempDir) throws Exception {
		IPath customLocation = IPath.fromPath(tempDir.toRealPath());
		ResourceInfo info = ((Resource) project).getResourceInfo(false, false);
		getLocalManager().setLocation(project, info, null);
		// getParent() is called after the missing root was read and before the inherited
		// one is stored
		IProject reader = (IProject) Proxy.newProxyInstance(getClass().getClassLoader(),
				new Class<?>[] { IProject.class }, (_, method, args) -> {
					if (method.getName().equals("getParent")) {
						getLocalManager().setLocation(project, info, customLocation.toFile().toURI());
					}
					return method.invoke(project, args);
				});
		try {
			assertEquals(customLocation, getLocalManager().locationFor(reader));
			assertEquals(customLocation, project.getLocation());
		} finally {
			getLocalManager().setLocation(project, info, null);
		}
	}

	/**
	 * Setting the location of a link which had inherited the location of its
	 * project must not reset the project to the default location.
	 */
	@Test
	public void testCustomLocationKeptIfLinkInheritedIt(@TempDir Path tempDir) throws Exception {
		IPath tempPath = IPath.fromPath(tempDir.toRealPath());
		IPath customLocation = tempPath.append("custom");
		IPath linkLocation = tempPath.append("link");
		IProject customProject = getWorkspace().getRoot().getProject(createUniqueString());
		IProjectDescription description = getWorkspace().newProjectDescription(customProject.getName());
		description.setLocation(customLocation);
		customProject.create(description, null);
		customProject.open(null);
		IFolder folder = customProject.getFolder("folder");
		folder.create(true, true, null);

		// make the folder inherit the location of the project
		assertEquals(customLocation.append("folder"), folder.getLocation());
		getLocalManager().setLocation(folder, ((Resource) folder).getResourceInfo(false, false),
				linkLocation.toFile().toURI());

		assertEquals(linkLocation, folder.getLocation());
		assertEquals(customLocation, customProject.getLocation());
	}

	@Test
	public void testContainerFor() {
		/* test null parameter */
		assertThrows(RuntimeException.class, () -> getLocalManager().containerForLocation(null));

		/* test normal conditions under default mapping */

		// project/target
		IPath path = IPath.fromOSString("target");
		IFolder folder = project.getFolder(path);
		IPath location = project.getLocation().append(path);
		IFolder testFolder = (IFolder) getLocalManager().containerForLocation(location);
		assertEquals(folder, testFolder);

		// project/folder/target
		path = IPath.fromOSString("folder/target");
		folder = project.getFolder(path);
		location = project.getLocation().append(path);
		testFolder = (IFolder) getLocalManager().containerForLocation(location);
		assertEquals(folder, testFolder);

		// project/folder/folder/target
		path = IPath.fromOSString("folder/folder/target");
		folder = project.getFolder(path);
		location = project.getLocation().append(path);
		testFolder = (IFolder) getLocalManager().containerForLocation(location);
		assertEquals(folder, testFolder);

		/* non-existent location */
		testFolder = (IFolder) getLocalManager().containerForLocation(IPath.fromOSString("../this/path/must/not/exist"));
		assertNull(testFolder);
	}

	/**
	 * this test should move to FileTest
	 */
	@Test
	public void testCreateFile() throws Exception {
		File file = (File) project.getFile("testCreateFile");
		/* common contents */
		String originalContent = "this string should not be equal the other";

		/* create file with flag false */
		file.create(createInputStream(originalContent), false, null);
		assertTrue(file.exists());
		assertTrue(isLocal(file, IResource.DEPTH_ZERO));
		assertEquals(file.getStore().fetchInfo().getLastModified(), file.getResourceInfo(false, false).getLocalSyncInfo());
		try (InputStream readFile = getLocalManager().read(file, true, null)) {
			assertThat(readFile).hasContent(originalContent);
		}
	}

	@Test
	public void testFileFor() {
		/* test null parameter */
		assertThrows(RuntimeException.class, () -> getLocalManager().fileForLocation(null));

		/* test normal conditions under default mapping */

		// project/file
		IPath path = IPath.fromOSString("file");
		IFile file = project.getFile(path);
		IPath location = project.getLocation().append(path);
		IFile testFile = getLocalManager().fileForLocation(location);
		assertEquals(file, testFile);

		// project/folder/file
		path = IPath.fromOSString("folder/file");
		file = project.getFile(path);
		location = project.getLocation().append(path);
		testFile = getLocalManager().fileForLocation(location);
		assertEquals(file, testFile);

		// project/folder/folder/file
		path = IPath.fromOSString("folder/folder/file");
		file = project.getFile(path);
		location = project.getLocation().append(path);
		testFile = getLocalManager().fileForLocation(location);
		assertEquals(file, testFile);

		/* non-existent location */
		testFile = getLocalManager().fileForLocation(IPath.fromOSString("../this/path/must/not/exist"));
		assertNull(testFile);
	}

	@Test
	@Deprecated // Explicitly tests deprecated API
	public void testIsLocal() throws CoreException {
		// create resources
		IResource[] resources = buildResources(project, "/Folder1/", "/Folder1/File1", "/Folder1/Folder2/",
				"/Folder1/Folder2/File2", "/Folder1/Folder2/Folder3/");
		createInWorkspace(resources);
		for (IResource resource : resources) {
			removeFromFileSystem(resource);
		}

		// exists
		assertTrue(project.isLocal(IResource.DEPTH_INFINITE)); // test

		// test the depth parameter
		final IFolder folder = project.getFolder("Folder1");
		IWorkspaceRunnable operation = _ -> {
			IResource[] members = folder.members();
			for (IResource member : members) {
				((Resource) member).getResourceInfo(false, true).clear(M_LOCAL_EXISTS);
			}
		};
		getWorkspace().run(operation, null);
		assertTrue(project.isLocal(IResource.DEPTH_ONE));
		assertTrue(folder.isLocal(IResource.DEPTH_ZERO));
		assertFalse(folder.isLocal(IResource.DEPTH_INFINITE));

		// remove the trash
		removeFromWorkspace(project);
	}

	/**
	 * Scenario:
	 *		1 solution
	 * 		3 projects
	 */
	@Test
	public void testLocationFor() {
		/* test project */
		IPath location = project.getLocation();
		assertEquals(getLocalManager().locationFor(project), location);
		assertEquals(getWorkspace().getRoot().getLocation().append(project.getName()), location);
	}

	@Test
	public void testSynchronizeProject() throws Exception {
		/* test DEPTH parameter */
		/* DEPTH_ZERO */
		IFile file = project.getFile("file");
		createInFileSystem(file);
		project.refreshLocal(IResource.DEPTH_ZERO, null);
		assertFalse(file.exists());
		/* DEPTH_ONE */
		IFolder folder = project.getFolder("folder");
		IFolder subfolder = folder.getFolder("subfolder");
		IFile subfile = folder.getFile("subfile");
		createInFileSystem(folder);
		createInFileSystem(subfolder);
		createInFileSystem(subfile);
		project.refreshLocal(IResource.DEPTH_ONE, null);
		assertTrue(file.exists());
		assertTrue(folder.exists());
		assertFalse(subfolder.exists());
		assertFalse(subfile.exists());
		/* DEPTH_INFINITE */
		project.refreshLocal(IResource.DEPTH_INFINITE, null);
		assertTrue(file.exists());
		assertTrue(folder.exists());
		assertTrue(subfolder.exists());
		assertTrue(subfile.exists());

		/* closed project */
		file = project.getFile("closed");
		project.close(null);
		createInFileSystem(file);
		project.open(null);
		assertFalse(file.exists());
		project.refreshLocal(IResource.DEPTH_INFINITE, null);
		assertTrue(file.exists());

		/* refreshing an inexisting project should do nothing */
		getWorkspace().getRoot().getProject("inexistingProject").refreshLocal(IResource.DEPTH_INFINITE, null);
	}

	@Test
	public void testWriteFile() throws Exception {
		IFile file = project.getFile("testWriteFile");
		createInWorkspace(file);
		/* common contents */
		String originalContent = "this string should not be equal the other";
		String anotherContent = "and this string should not... well, you know...";

		/* write file for the first time */
		try (InputStream original = createInputStream(originalContent)) {
			write(file, original, true, null);
		}
		try (InputStream readFile = getLocalManager().read(file, true, null)) {
			assertThat(readFile).hasContent(originalContent);
		}

		/* test the overwrite parameter (false) */
		try (InputStream another = createInputStream(anotherContent)) {
			write(file, another, false, null);
		}
		try (InputStream readFile = getLocalManager().read(file, true, null)) {
			assertThat(readFile).hasContent(anotherContent);
		}

		/* test the overwrite parameter (true) */
		try (InputStream original = createInputStream(originalContent)) {
			write(file, original, true, null);
		}
		try (InputStream readFile = getLocalManager().read(file, true, null)) {
			assertThat(readFile).hasContent(originalContent);
		}

		/* test the overwrite parameter (false) */
		ensureOutOfSync(file);
		InputStream another2 = createInputStream(anotherContent);
		assertThrows(CoreException.class, () -> write(file, another2, false, null),
				"Should fail writing out of sync file #1");
		ensureOutOfSync(file);
		assertThrows(CoreException.class, () -> file.setContents(another2, false, false, null),
				"Should fail writing out of sync file #2");
		try (InputStream another = createInputStream(anotherContent)) {
			file.setContents(another, true, false, null);
		}

		/* test the overwrite parameter (false) */
		removeFromFileSystem(file); // FIXME Race Condition with asynchronous workplace refresh see Bug 571133
		InputStream another3 = createInputStream(anotherContent);
		waitForRefresh(); // wait for refresh to ensure that file is not present in workspace
		assertThrows(CoreException.class, () -> write(file, another3, false, null),
				"Should fail writing non existing file");

		/* remove trash */
		removeFromWorkspace(project);
	}

	// See https://github.com/eclipse-platform/eclipse.platform/issues/103
	@Test
	public void testWriteDeletedFile() throws CoreException {
		IFile file = project.getFile("testWriteFile");
		createInWorkspace(file);
		String content = "original";

		/* write file for the first time */
		write(file, createInputStream(content), true, null);

		file.delete(true, null);
		assertThrows(CoreException.class, () -> write(file, createInputStream(content), false, null),
				"Should fail writing file that is already deleted");
	}

	@Test
	public void testWriteFileNotInWorkspace() throws CoreException {
		// Bug 571133
		IFile file = project.getFile("testWriteFile2");

		// this file does NOT exist in workspace yet -> no ResourceInfo;

		/* common contents */
		String anotherContent = "and this string should not... well, you know...";
		InputStream another = createInputStream(anotherContent);
		assertThrows(CoreException.class, () -> write(file, another, false, null));

		/* remove trash */
		removeFromWorkspace(project);
	}

	@Test
	public void testWriteFolder() throws Exception {
		IFolder folder = project.getFolder("testWriteFolder");
		createInWorkspace(folder);

		/* existing file on destination */
		removeFromFileSystem(folder);
		IFile file = project.getFile("testWriteFolder");
		createInFileSystem(file);
		/* force = true */
		assertThrows(CoreException.class, () -> write(folder, true, null));
		/* force = false */
		assertThrows(CoreException.class, () -> write(folder, false, null));
		removeFromFileSystem(file);

		/* existing folder on destination */
		createInFileSystem(folder);
		/* force = true */
		write(folder, true, null);
		assertTrue(folder.getLocation().toFile().isDirectory());
		/* force = false */
		assertThrows(CoreException.class, () -> write(folder, false, null));
		removeFromFileSystem(folder);

		/* inexisting resource on destination */
		/* force = true */
		write(folder, true, null);
		assertTrue(folder.getLocation().toFile().isDirectory());
		removeFromFileSystem(folder);
		/* force = false */
		write(folder, false, null);
		assertTrue(folder.getLocation().toFile().isDirectory());
	}

	/**
	 * 1.2 - write a project with default local location
	 * 2.1 - delete project's local location
	 */
	@Test
	public void testWriteProject() throws CoreException {
		IFile dotProject = project.getFile(IProjectDescription.DESCRIPTION_FILE_NAME);
		final IFileStore fileStore = ((Resource) project).getStore();
		// create project and then delete from file system
		// wrap in runnable to prevent snapshot from occurring in the middle.
		getWorkspace().run((IWorkspaceRunnable) _ -> {
			removeFromFileSystem(project);
			assertFalse(fileStore.isDirectory());
			//write project in a runnable, otherwise tree will be locked
			((Project) project).writeDescription(IResource.FORCE);
		}, null);
		assertTrue(fileStore.isDirectory());
		long lastModified = ((Resource) dotProject).getStore().fetchInfo().getLastModified();
		assertEquals(lastModified, ((Resource) project).getResourceInfo(false, false).getLocalSyncInfo());
	}

	/**
	 * Test for bug 547691, exception when passing deleted project path to
	 * {@link FileSystemResourceManager#locationURIFor(IResource)}.
	 */
	@Test
	public void testBug547691() throws CoreException {
		String projectName = createUniqueString();
		IWorkspace workspace = getWorkspace();
		project = workspace.getRoot().getProject(projectName);
		IProjectDescription projectDescription = workspace.newProjectDescription(projectName);
		project.create(projectDescription, null);
		project.open(null);
		FileSystemResourceManager manager = ((Workspace) getWorkspace()).getFileSystemManager();
		URI location = manager.locationURIFor(project);
		assertNotNull(location, "Expected location for accessible project to not be null");
		project.delete(true, null);
		URI locationAfterDelete = manager.locationURIFor(project);
		assertEquals(location, locationAfterDelete, "Expected location of project to not change after delete");
	}

	@Test
	public void testLightweightAutoRefreshPrefChange() {
		FileSystemResourceManager manager = ((Workspace) getWorkspace()).getFileSystemManager();
		InstanceScope.INSTANCE.getNode(ResourcesPlugin.PI_RESOURCES)
				.putBoolean(ResourcesPlugin.PREF_LIGHTWEIGHT_AUTO_REFRESH, false);
		assertFalse(manager.isLightweightAutoRefreshEnabled());
		InstanceScope.INSTANCE.getNode(ResourcesPlugin.PI_RESOURCES)
				.putBoolean(ResourcesPlugin.PREF_LIGHTWEIGHT_AUTO_REFRESH, true);
		assertTrue(manager.isLightweightAutoRefreshEnabled());
	}

	protected void write(final IFile file, final InputStream contents, final boolean force, IProgressMonitor monitor)
			throws CoreException {
		try {
			IWorkspace workspace = getWorkspace();
			assertNotNull(workspace, "workspace cannot be null");
			workspace.run(new WriteFileContents(file, contents, force, getLocalManager()), monitor);
		} catch (Throwable t) {
			// Bug 541493: we see unlikely stack traces reported by JUnit here, log the
			// exceptions in case JUnit filters stack frames
			String errorMessage = "exception occurred during write of file: " + file;
			IStatus errorStatus = new Status(IStatus.ERROR, ResourcesPlugin.PI_RESOURCES, errorMessage, t);
			ResourcesPlugin.getPlugin().getLog().log(errorStatus);
			throw t;
		}
	}

	private void write(final IFolder folder, final boolean force, IProgressMonitor monitor) throws CoreException {
		IWorkspaceRunnable operation = _ -> getLocalManager().write(folder, force, monitor);
		getWorkspace().run(operation, monitor);
	}

	static class WriteFileContents implements IWorkspaceRunnable {
		private final IFile file;
		private final InputStream contents;
		private final boolean force;
		private final FileSystemResourceManager localManager;

		WriteFileContents(IFile file, InputStream contents, boolean force, FileSystemResourceManager localManager) {
			this.file = file;
			assertNotNull(file, "file cannot be null");
			this.contents = contents;
			assertNotNull(contents, "contents cannot be null");
			this.force = force;
			this.localManager = localManager;
			assertNotNull(localManager, "file system resource manager cannot be null");
		}

		@Override
		public void run(IProgressMonitor jobMonitor) throws CoreException {
			int flags = force ? IResource.FORCE : IResource.NONE;
			IFileStore store = ((Resource) file).getStore();
			assertNotNull(store, "file store cannot be null");
			IFileInfo info = store.fetchInfo();
			assertNotNull(info, "file info cannot be null for file " + file);
			localManager.write(file, contents, info, flags, false, jobMonitor);
		}
	}

	private FileSystemResourceManager getLocalManager() {
		return ((Workspace) getWorkspace()).getFileSystemManager();
	}

}
