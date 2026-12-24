/*******************************************************************************
 * Copyright (c) 2000, 2018 IBM Corporation and others.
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
package org.eclipse.compare.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.compare.tests.DisplayUtils.processQueuedEvents;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import org.eclipse.compare.CompareConfiguration;
import org.eclipse.compare.IStreamContentAccessor;
import org.eclipse.compare.ITypedElement;
import org.eclipse.compare.internal.CompareUIPlugin;
import org.eclipse.compare.internal.core.patch.HunkResult;
import org.eclipse.compare.internal.patch.HunkDiffNode;
import org.eclipse.compare.internal.patch.PatchCompareEditorInput;
import org.eclipse.compare.internal.patch.PatchFileDiffNode;
import org.eclipse.compare.internal.patch.PatchMessages;
import org.eclipse.compare.internal.patch.PatchWizard;
import org.eclipse.compare.internal.patch.PatchWizardDialog;
import org.eclipse.compare.internal.patch.UnmatchedHunkTypedElement;
import org.eclipse.compare.structuremergeviewer.Differencer;
import org.eclipse.compare.structuremergeviewer.IDiffContainer;
import org.eclipse.compare.structuremergeviewer.IDiffElement;
import org.eclipse.core.internal.resources.WorkspaceRoot;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IStorage;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.jface.viewers.OpenEvent;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.jface.viewers.TreePath;
import org.eclipse.jface.viewers.TreeSelection;
import org.eclipse.jface.viewers.TreeViewer;
import org.eclipse.jface.wizard.IWizardPage;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.PlatformUI;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.osgi.service.prefs.BackingStoreException;
import org.osgi.service.prefs.Preferences;

public class PatchUITest {

	private static final String TEST_PROJECT = "ApplyPatchTest";

	private IWorkspaceRoot workspaceRoot = null;
	private IProject testProject = null;

	private PatchWizardDialog wizardDialog = null;
	private PatchWizard wizard = null;

	@BeforeEach
	public void setUp() throws Exception {
		workspaceRoot = ResourcesPlugin.getWorkspace().getRoot();
		testProject = workspaceRoot.getProject(TEST_PROJECT);
		testProject.create(null);
		testProject.open(null);
	}

	@AfterEach
	public void tearDown() throws Exception {
		testProject.delete(true, null);
	}

	@Test
	public void testApplyClipboardPatch() throws Exception {
		// Clipboard support on Mac OS is not reliable when tests are run
		// through an SSH session, see bug 272870 for details
		if (Platform.getOS().equals(Platform.OS_MACOSX)) {
			return;
		}

		copyIntoClipboard("patch_context0.txt");
		copyIntoWorkspace("context.txt");

		openPatchWizard();
		assertThat(wizard.getPageCount()).isEqualTo(3);
		IWizardPage patchWizardPage = wizard.getPages()[0];

		assertTrue(patchWizardPage.canFlipToNextPage());

		ReflectionUtils.callMethod(wizardDialog, "nextPressed");

		processQueuedEvents();
		assertTrue(wizard.canFinish());
		wizard.performFinish();
		wizardDialog.close();

		InputStream expected = PatchUtils.asInputStream("exp_context.txt");
		InputStream actual = testProject.getFile("context.txt").getContents();
		compareStreams(expected, actual);
	}

	@Test
	public void testApplyWorkspacePatch() throws Exception {
		copyIntoWorkspace("patch_addition.txt");

		openPatchWizard();
		assertThat(wizard.getPageCount()).isEqualTo(3);
		IWizardPage patchWizardPage = wizard.getPages()[0];

		getButton(patchWizardPage, "fUseClipboardButton").setSelection(false);
		getButton(patchWizardPage, "fUsePatchFileButton").setSelection(false);
		getButton(patchWizardPage, "fUseURLButton").setSelection(false);
		getButton(patchWizardPage, "fUseWorkspaceButton").setSelection(true);

		TreeViewer tree = getTreeViewer(patchWizardPage, "fTreeViewer");
		treeSelect(tree, TEST_PROJECT + "/patch_addition.txt");

		processQueuedEvents();
		assertTrue(patchWizardPage.canFlipToNextPage());
		ReflectionUtils.callMethod(wizardDialog, "nextPressed");

		assertTrue(wizard.canFinish());
		wizard.performFinish();
		wizardDialog.close();

		InputStream expected = PatchUtils.asInputStream("exp_addition.txt");
		InputStream actual = testProject.getFile("exp_addition.txt")
				.getContents();
		compareStreams(expected, actual);
	}
@Test
	public void testApplyClipboardPatch_AdditionWithWindowsLD() throws Exception {
		// Clipboard support on Mac OS is not reliable when tests are run
		// through an SSH session, see bug 272870 for details
		if (Platform.getOS().equals(Platform.OS_MACOSX)) {
			return;
		}

		Preferences workspacePreferences = Platform.getPreferencesService().getRootNode().node(InstanceScope.SCOPE);
		final String previous = getStoredValue(workspacePreferences);
		// set new text file line delimiter to "\r\n" (Windows)
		saveValue(workspacePreferences, "\r\n");

		copyIntoClipboard("patch_addition.txt");

		openPatchWizard();
		assertThat(wizard.getPageCount()).isEqualTo(3);
		IWizardPage patchWizardPage = wizard.getPages()[0];

		assertTrue(patchWizardPage.canFlipToNextPage());

		ReflectionUtils.callMethod(wizardDialog, "nextPressed");

		processQueuedEvents();
		assertTrue(wizard.canFinish());
		wizard.performFinish();
		wizardDialog.close();

		InputStream expectedIS = PatchUtils.asInputStream("exp_addition.txt");
		InputStream actualIS = testProject.getFile("exp_addition.txt").getContents();

		String expected = PatchUtils.asString(expectedIS).replaceAll("\r?\n", "\r\n");
		String actual = PatchUtils.asString(actualIS);
		assertThat(actual).isEqualTo(expected);

		// restore previously saved value for LD
		saveValue(workspacePreferences, previous);
	}

	/**
	 * With the default "natural" order the preview page displays the local
	 * (unpatched) content on the left and the patched content on the right. The
	 * viewers mirror the input in this order, so the input itself has the patch
	 * result on its left side and the local content on its right side.
	 */
	@Test
	public void testPreviewPageInputSides() throws Exception {
		copyIntoWorkspace("context.txt");
		String patchText = """
				### Eclipse Workspace Patch 1.0
				#P ApplyPatchTest
				Index: context.txt
				===================================================================
				--- context.txt
				+++ context.txt
				@@ -9 +9 @@
				-[i]
				+[i1]
				@@ -15 +15 @@
				-[unknown]
				+[o1]
				""";
		IFile patchFile = testProject.getFile("sides.patch");
		patchFile.create(new ByteArrayInputStream(patchText.getBytes(StandardCharsets.UTF_8)), true, null);

		openPatchWizard(patchFile);
		try {
			assertThat(wizard.getPageCount()).isEqualTo(1);
			processQueuedEvents();
			PatchCompareEditorInput input = (PatchCompareEditorInput) ReflectionUtils.getField(wizard.getPages()[0],
					"fInput");
			CompareConfiguration cc = input.getCompareConfiguration();

			// only the local (right) side can be edited
			assertFalse(cc.isLeftEditable());
			assertTrue(cc.isRightEditable());

			// file node: left is the patched file, right (and ancestor) is the local file
			PatchFileDiffNode fileNode = findFileNode(input.getRoot());
			assertThat(fileNode).isNotNull();
			assertThat(fileNode.getKind() & Differencer.DIRECTION_MASK).isEqualTo(Differencer.LEFT);
			assertThat(getContents(fileNode.getLeft())).contains("[i1]");
			assertThat(getContents(fileNode.getRight())).doesNotContain("[i1]").contains("[i]");
			assertThat(getContents(fileNode.getAncestor())).isEqualTo(getContents(fileNode.getRight()));

			fireOpen(input, fileNode);
			assertThat(cc.getLeftLabel(fileNode)).isEqualTo(PatchMessages.PatcherCompareEditorInput_AfterPatch);
			assertThat(cc.getRightLabel(fileNode)).isEqualTo(PatchMessages.PatcherCompareEditorInput_LocalCopy);

			// unmatched hunk: left is the orphaned hunk, right is the editable local file
			HunkDiffNode unmatchedNode = null;
			for (IDiffElement child : fileNode.getChildren()) {
				if (child instanceof HunkDiffNode hunkNode) {
					unmatchedNode = hunkNode;
				}
			}
			assertThat(unmatchedNode).isNotNull();
			assertFalse(unmatchedNode.getHunkResult().isOK());
			assertThat(unmatchedNode.getLeft()).isNotInstanceOf(UnmatchedHunkTypedElement.class);
			assertThat(unmatchedNode.getRight()).isInstanceOf(UnmatchedHunkTypedElement.class);

			fireOpen(input, unmatchedNode);
			assertThat(cc.getLeftLabel(unmatchedNode)).isEqualTo(PatchMessages.PreviewPatchPage2_OrphanedHunk);
			assertThat(cc.getRightLabel(unmatchedNode)).isEqualTo(PatchMessages.PreviewPatchPage2_PatchedLocalFile);

			// matched hunk (as created with "Show matched hunks"): left is the hunk
			// result, right is the local content
			HunkResult matched = null;
			for (HunkResult hunkResult : fileNode.getDiffResult().getHunkResults()) {
				if (hunkResult.isOK()) {
					matched = hunkResult;
				}
			}
			assertThat(matched).isNotNull();
			HunkDiffNode matchedNode = HunkDiffNode.createDiffNode(fileNode, matched, false, true, false);
			assertThat(getContents(matchedNode.getLeft())).contains("[i1]");
			assertThat(getContents(matchedNode.getRight())).doesNotContain("[i1]").contains("[i]");

			fireOpen(input, matchedNode);
			assertThat(cc.getLeftLabel(matchedNode)).isEqualTo(PatchMessages.PreviewPatchPage2_MatchedHunk);
			assertThat(cc.getRightLabel(matchedNode)).isEqualTo(PatchMessages.PatcherCompareEditorInput_LocalCopy);
		} finally {
			wizardDialog.close();
		}
	}

	private static PatchFileDiffNode findFileNode(IDiffElement element) {
		if (element instanceof PatchFileDiffNode fileNode) {
			return fileNode;
		}
		if (element instanceof IDiffContainer container) {
			for (IDiffElement child : container.getChildren()) {
				PatchFileDiffNode node = findFileNode(child);
				if (node != null) {
					return node;
				}
			}
		}
		return null;
	}

	private static String getContents(ITypedElement element) throws Exception {
		assertThat(element).isInstanceOf(IStreamContentAccessor.class);
		try (InputStream is = ((IStreamContentAccessor) element).getContents()) {
			return PatchUtils.asString(is);
		}
	}

	private static void fireOpen(PatchCompareEditorInput input, Object node) throws Exception {
		TreeViewer viewer = input.getViewer();
		ReflectionUtils.callMethod(viewer, "fireOpen", new OpenEvent(viewer, new StructuredSelection(node)));
	}

	/**
	 * Returns the value that is currently stored for the line delimiter.
	 *
	 * @param node
	 *            preferences node from which the value should be read
	 * @return the currently stored line delimiter
	 */
	private String getStoredValue(Preferences node) {
		try {
			// be careful looking up for our node so not to create any nodes as side effect
			if (node.nodeExists(Platform.PI_RUNTIME))
				return node.node(Platform.PI_RUNTIME).get(Platform.PREF_LINE_SEPARATOR, null);
		} catch (BackingStoreException e) {
			// ignore
		}
		return null;
	}

	private void saveValue(Preferences preferences, String val) throws BackingStoreException{
		Preferences node = preferences.node(Platform.PI_RUNTIME);
		if (val == null) {
			node.remove(Platform.PREF_LINE_SEPARATOR);
		} else {
			node.put(Platform.PREF_LINE_SEPARATOR, val);
		}
		node.flush();
	}

	private void openPatchWizard() {
		openPatchWizard(null);
	}

	private void openPatchWizard(IStorage patch) {
		ImageDescriptor patchWizardImage = CompareUIPlugin.getImageDescriptor("wizban/applypatch_wizban.svg");
		String patchWizardTitle = PatchMessages.PatchWizard_title;

		IResource target = null;
		CompareConfiguration configuration = new CompareConfiguration();

		wizard = new PatchWizard(patch, target, configuration);
		if (patchWizardImage != null)
			wizard.setDefaultPageImageDescriptor(patchWizardImage);
		if (patchWizardTitle != null)
			wizard.setWindowTitle(patchWizardTitle);
		wizard.setNeedsProgressMonitor(true);

		wizardDialog = new PatchWizardDialog(getShell(), wizard);
		wizardDialog.setBlockOnOpen(false);
		wizardDialog.open();
	}

	private void copyIntoClipboard(String name) throws IOException {
		Clipboard clipboard = new Clipboard(getShell().getDisplay());
		try (InputStream patchIS = PatchUtils.asInputStream(name)) {
			String patch = PatchUtils.asString(patchIS);
			TextTransfer textTransfer = TextTransfer.getInstance();
			Transfer[] transfers = new Transfer[] { textTransfer };
			Object[] data = new Object[] { patch };
			clipboard.setContents(data, transfers);
			clipboard.dispose();
		}
	}

	private void copyIntoWorkspace(String name) throws IOException, CoreException {
		IFile file = testProject.getFile(name);
		try (InputStream is = PatchUtils.asInputStream(name)) {
			file.create(is, true, null);
		}
	}

	private void compareStreams(InputStream expectedIS, InputStream actualIS) throws IOException {
		String expected = PatchUtils.asString(expectedIS);
		String actual = PatchUtils.asString(actualIS);
		assertThat(actual).isEqualTo(expected);
	}

	private void treeSelect(TreeViewer tree, String path) {
		WorkspaceRoot root = (WorkspaceRoot) tree.getInput();
		IFile file = root.getFile(path);
		TreePath treePath = new TreePath(new Object[] { file });
		TreeSelection sel = new TreeSelection(treePath);
		tree.setSelection(sel);
	}

	private Button getButton(Object object, String name)
			throws IllegalArgumentException, IllegalAccessException, SecurityException, NoSuchFieldException {
		return (Button) ReflectionUtils.getField(object, name);
	}

	private TreeViewer getTreeViewer(Object object, String name)
			throws IllegalArgumentException, IllegalAccessException, SecurityException, NoSuchFieldException {
		return (TreeViewer) ReflectionUtils.getField(object, name);
	}

	private Shell getShell() {
		return PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell();
	}
}
