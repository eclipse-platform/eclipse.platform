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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import org.eclipse.compare.CompareConfiguration;
import org.eclipse.compare.ISharedDocumentAdapter;
import org.eclipse.compare.IStreamContentAccessor;
import org.eclipse.compare.ITypedElement;
import org.eclipse.compare.contentmergeviewer.TextMergeViewer;
import org.eclipse.compare.internal.CompareContainer;
import org.eclipse.compare.internal.CompareMessages;
import org.eclipse.compare.internal.CompareUIPlugin;
import org.eclipse.compare.internal.MergeSourceViewer;
import org.eclipse.compare.internal.Utilities;
import org.eclipse.compare.internal.core.patch.HunkResult;
import org.eclipse.compare.internal.merge.DocumentMerger;
import org.eclipse.compare.internal.merge.DocumentMerger.Diff;
import org.eclipse.compare.internal.patch.HunkDiffNode;
import org.eclipse.compare.internal.patch.PatchCompareEditorInput;
import org.eclipse.compare.internal.patch.PatchFileDiffNode;
import org.eclipse.compare.internal.patch.PatchMessages;
import org.eclipse.compare.internal.patch.PatchPreviewStructureDiffNode;
import org.eclipse.compare.internal.patch.PatchWizard;
import org.eclipse.compare.internal.patch.PatchWizardDialog;
import org.eclipse.compare.internal.patch.UnmatchedHunkTypedElement;
import org.eclipse.compare.structuremergeviewer.DiffNode;
import org.eclipse.compare.structuremergeviewer.Differencer;
import org.eclipse.compare.structuremergeviewer.DocumentRangeNode;
import org.eclipse.compare.structuremergeviewer.IDiffContainer;
import org.eclipse.compare.structuremergeviewer.IDiffElement;
import org.eclipse.compare.structuremergeviewer.IStructureComparator;
import org.eclipse.compare.structuremergeviewer.StructureCreator;
import org.eclipse.compare.structuremergeviewer.StructureDiffViewer;
import org.eclipse.core.internal.resources.WorkspaceRoot;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IStorage;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.jface.operation.IRunnableWithProgress;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IRegion;
import org.eclipse.jface.text.Position;
import org.eclipse.jface.viewers.OpenEvent;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.jface.viewers.TreePath;
import org.eclipse.jface.viewers.TreeSelection;
import org.eclipse.jface.viewers.TreeViewer;
import org.eclipse.jface.wizard.IWizardPage;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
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
	 * The preview page shows the patch result on the left side and the local
	 * (unpatched) content on the right side, so with the default "natural" order
	 * (mirrored view) the patched content is displayed on the right.
	 */
	@Test
	public void testPreviewPageInputSides() throws Exception {
		PatchCompareEditorInput input = openPreviewPage();
		try {
			CompareConfiguration cc = input.getCompareConfiguration();

			// only the local (right) side can be edited
			assertFalse(cc.isLeftEditable());
			assertTrue(cc.isRightEditable());

			// file node: left is the patched file, right is the local file
			PatchFileDiffNode fileNode = findFileNode(input.getRoot());
			assertThat(fileNode).isNotNull();
			assertTrue(Utilities.isPatchResultOnLeft(fileNode));
			assertThat(fileNode.getKind() & Differencer.DIRECTION_MASK).isEqualTo(Differencer.RIGHT);
			String left = getContents(fileNode.getLeft());
			String right = getContents(fileNode.getRight());
			assertThat(left).contains("[i1]");
			assertThat(right).doesNotContain("[i1]").contains("[i]");

			fireOpen(input, fileNode);
			assertThat(cc.getLeftLabel(fileNode)).isEqualTo(PatchMessages.PatcherCompareEditorInput_AfterPatch);
			assertThat(cc.getRightLabel(fileNode)).isEqualTo(PatchMessages.PatcherCompareEditorInput_LocalCopy);

			// unmatched hunk: left is the orphaned hunk, right is the editable local file
			HunkResult[] hunkResults = fileNode.getDiffResult().getHunkResults();
			assertThat(hunkResults).hasSize(2);
			HunkDiffNode unmatchedNode = findHunkNode(fileNode);
			assertThat(unmatchedNode).isNotNull();
			assertFalse(unmatchedNode.getHunkResult().isOK());
			assertThat(unmatchedNode.getLeft()).isNotInstanceOf(UnmatchedHunkTypedElement.class);
			assertThat(unmatchedNode.getRight()).isInstanceOf(UnmatchedHunkTypedElement.class);
			assertTrue(Utilities.isPatchResultOnLeft(unmatchedNode));

			fireOpen(input, unmatchedNode);
			assertThat(cc.getLeftLabel(unmatchedNode)).isEqualTo(PatchMessages.PreviewPatchPage2_OrphanedHunk);
			assertThat(cc.getRightLabel(unmatchedNode)).isEqualTo(PatchMessages.PreviewPatchPage2_PatchedLocalFile);

			// matched hunk (as created with "Show matched hunks"): left is the hunk
			// result, right is the local content
			HunkResult matched = hunkResults[0].isOK() ? hunkResults[0] : hunkResults[1];
			assertTrue(matched.isOK());
			HunkDiffNode matchedNode = HunkDiffNode.createDiffNode(fileNode, matched, false, true, false);
			assertTrue(Utilities.isPatchResultOnLeft(matchedNode));
			assertThat(getContents(matchedNode.getLeft())).contains("[i1]");
			assertThat(getContents(matchedNode.getRight())).doesNotContain("[i1]").contains("[i]");

			fireOpen(input, matchedNode);
			assertThat(cc.getLeftLabel(matchedNode)).isEqualTo(PatchMessages.PreviewPatchPage2_MatchedHunk);
			assertThat(cc.getRightLabel(matchedNode)).isEqualTo(PatchMessages.PatcherCompareEditorInput_LocalCopy);
		} finally {
			wizardDialog.close();
		}
	}

	/**
	 * The local content is the ancestor of the patch preview inputs, so the
	 * changes computed by a three-way compare must be shown as incoming changes
	 * from the patch, as for the inputs with the local content on the left side
	 * (used by the Synchronize view). This must also work for the inputs derived
	 * from the structure compare of the patched file.
	 */
	@Test
	public void testPreviewPageChangeDirection() throws Exception {
		PatchCompareEditorInput input = openPreviewPage();
		try {
			PatchFileDiffNode fileNode = findFileNode(input.getRoot());
			assertThat(fileNode).isNotNull();
			assertTrue(Utilities.isPatchResultOnLeft(fileNode));
			// the direction bits make the text compare a three-way compare, see
			// ContentMergeViewer.internalRefresh()
			DiffNode localOnLeft = new DiffNode(Differencer.CHANGE | Differencer.RIGHT, fileNode.getAncestor(),
					fileNode.getRight(), fileNode.getLeft());
			assertFalse(Utilities.isPatchResultOnLeft(localOnLeft));

			// structure compare: the patch adds "[i1]" and removes "[i]"
			int[] expectedKinds = { Differencer.ADDITION | Differencer.RIGHT, Differencer.DELETION | Differencer.RIGHT };

			DiffNode structureRoot = computeStructureDiff(fileNode);
			assertThat(structureRoot).isInstanceOf(PatchPreviewStructureDiffNode.class);
			List<DiffNode> members = getLeaves(structureRoot);
			assertThat(members).allMatch(Utilities::isPatchResultOnLeft);
			assertThat(members).extracting(DiffNode::getKind).containsExactlyInAnyOrder(expectedKinds[0],
					expectedKinds[1]);

			DiffNode otherStructureRoot = computeStructureDiff(localOnLeft);
			List<DiffNode> otherMembers = getLeaves(otherStructureRoot);
			assertThat(otherMembers).noneMatch(Utilities::isPatchResultOnLeft);
			assertThat(otherMembers).extracting(DiffNode::getKind).containsExactlyInAnyOrder(expectedKinds[0],
					expectedKinds[1]);

			// text compare: status line and colors show incoming changes
			assertIncomingTextChanges(fileNode);
			assertIncomingTextChanges(structureRoot);
			assertIncomingTextChanges(localOnLeft);
		} finally {
			wizardDialog.close();
		}
	}

	/**
	 * Opening a hunk in the text compare must scroll the pane with the local
	 * (full context) content to the hunk position, with and without mirroring.
	 */
	@Test
	public void testPreviewPageHunkInitialScrolling() throws Exception {
		PatchCompareEditorInput input = openPreviewPage();
		try {
			PatchFileDiffNode fileNode = findFileNode(input.getRoot());
			assertThat(fileNode).isNotNull();
			HunkDiffNode unmatchedNode = findHunkNode(fileNode);
			assertThat(unmatchedNode).isNotNull();
			assertTrue(Utilities.isPatchHunkResult(unmatchedNode.getLeft()));
			assertFalse(Utilities.isPatchHunkResult(unmatchedNode.getRight()));
			assertThat(unmatchedNode.getHunkResult().getHunk().getStartPosition()).isPositive();

			assertLocalPaneScrolled(unmatchedNode, true);
			assertLocalPaneScrolled(unmatchedNode, false);
		} finally {
			wizardDialog.close();
		}
	}

	private void assertLocalPaneScrolled(HunkDiffNode hunkNode, boolean mirrored) throws Exception {
		CompareConfiguration cc = new CompareConfiguration();
		cc.setProperty(CompareConfiguration.MIRRORED, Boolean.valueOf(mirrored));
		Shell shell = new Shell(getShell());
		try {
			shell.setLayout(new FillLayout());
			shell.setSize(500, 200);
			TextMergeViewer viewer = new TextMergeViewer(shell, cc);
			shell.open();
			viewer.setInput(hunkNode);
			processQueuedEvents();

			// the local content is on the right side of the input, so it is shown on
			// the left side if the view is mirrored
			MergeSourceViewer localPane = (MergeSourceViewer) ReflectionUtils.getField(viewer,
					mirrored ? "fLeft" : "fRight", true);
			assertThat(localPane.getSourceViewer().getTopIndex()).as("top index, mirrored: " + mirrored)
					.isPositive();
		} finally {
			shell.dispose();
			cc.dispose();
		}
	}

	/**
	 * Opens the patch wizard with a patch for "context.txt" with one matching
	 * and one not matching hunk.
	 *
	 * @return the input of the preview page
	 */
	private PatchCompareEditorInput openPreviewPage() throws Exception {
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
		assertThat(wizard.getPageCount()).isEqualTo(1);
		IWizardPage previewPage = wizard.getPages()[0];
		processQueuedEvents();
		return (PatchCompareEditorInput) ReflectionUtils.getField(previewPage, "fInput");
	}

	/**
	 * Computes the structure differences of the given input with a structure
	 * creator using lines as structure elements.
	 */
	private DiffNode computeStructureDiff(DiffNode input) {
		CompareConfiguration cc = new CompareConfiguration();
		// compute the differences synchronously
		cc.setContainer(new CompareContainer() {
			@Override
			public void runAsynchronously(IRunnableWithProgress runnable) {
				try {
					runnable.run(new NullProgressMonitor());
				} catch (InvocationTargetException | InterruptedException e) {
					throw new AssertionError(e);
				}
			}
		});
		Shell shell = new Shell(getShell());
		try {
			TestStructureDiffViewer viewer = new TestStructureDiffViewer(shell, cc);
			viewer.setStructureCreator(new LineStructureCreator());
			viewer.setInput(input);
			processQueuedEvents();
			Object root = viewer.getDiffRoot();
			assertThat(root).isInstanceOf(DiffNode.class);
			return (DiffNode) root;
		} finally {
			shell.dispose();
			cc.dispose();
		}
	}

	private static List<DiffNode> getLeaves(IDiffElement element) {
		List<DiffNode> leaves = new ArrayList<>();
		collectLeaves(element, leaves);
		return leaves;
	}

	private static void collectLeaves(IDiffElement element, List<DiffNode> leaves) {
		if (element instanceof IDiffContainer container && container.hasChildren()) {
			for (IDiffElement child : container.getChildren()) {
				collectLeaves(child, leaves);
			}
		} else if (element instanceof DiffNode node) {
			leaves.add(node);
		}
	}

	/**
	 * Checks that the text compare of the given input shows all changes as
	 * incoming changes in the status line and in the colors.
	 */
	private void assertIncomingTextChanges(DiffNode input) throws Exception {
		CompareConfiguration cc = new CompareConfiguration();
		Shell shell = new Shell(getShell());
		try {
			shell.setLayout(new FillLayout());
			TextMergeViewer viewer = new TextMergeViewer(shell, cc);
			shell.open();
			viewer.setInput(input);
			processQueuedEvents();
			// incoming / outgoing changes are only shown in a three-way compare
			assertThat(ReflectionUtils.callMethod(viewer, "isThreeWay")).isEqualTo(Boolean.TRUE);

			DocumentMerger merger = (DocumentMerger) ReflectionUtils.getField(viewer, "fMerger", true);
			Object incomingPalette = ReflectionUtils.getField(viewer, "incomingPalette", true);
			Method getColorPalette = TextMergeViewer.class.getDeclaredMethod("getColorPalette", Diff.class,
					boolean.class);
			getColorPalette.setAccessible(true);

			int changes = 0;
			for (Iterator<Diff> iterator = merger.changesIterator(); iterator.hasNext();) {
				Diff diff = iterator.next();
				changes++;
				String diffType = (String) ReflectionUtils.callMethod(viewer, "getDiffType", diff);
				assertThat(diffType).startsWith(CompareMessages.TextMergeViewer_direction_incoming);
				assertThat(getColorPalette.invoke(viewer, diff, Boolean.FALSE)).isSameAs(incomingPalette);
			}
			assertThat(changes).isPositive();
		} finally {
			shell.dispose();
			cc.dispose();
		}
	}

	private static final class TestStructureDiffViewer extends StructureDiffViewer {
		TestStructureDiffViewer(Composite parent, CompareConfiguration configuration) {
			super(parent, configuration);
		}

		Object getDiffRoot() {
			return getRoot();
		}
	}

	/**
	 * A structure element for a line, implementing {@link ITypedElement} as
	 * required by the differencing engine (like the nodes of the real structure
	 * creators, e.g. JavaNode).
	 */
	private static final class LineNode extends DocumentRangeNode implements ITypedElement {
		LineNode(DocumentRangeNode parent, int typeCode, String id, IDocument document, int start, int length) {
			super(parent, typeCode, id, document, start, length);
		}

		@Override
		public String getName() {
			return getId();
		}

		@Override
		public Image getImage() {
			return null;
		}

		@Override
		public String getType() {
			return ITypedElement.TEXT_TYPE;
		}
	}

	/**
	 * Uses (unique) non empty lines of the document as structure elements.
	 */
	private static final class LineStructureCreator extends StructureCreator {
		@Override
		public String getName() {
			return "Lines";
		}

		@Override
		protected IStructureComparator createStructureComparator(Object element, IDocument document,
				ISharedDocumentAdapter sharedDocumentAdapter, IProgressMonitor monitor) throws CoreException {
			LineNode root = new LineNode(null, 0, "root", document, 0, document.getLength());
			try {
				for (int i = 0; i < document.getNumberOfLines(); i++) {
					IRegion line = document.getLineInformation(i);
					if (line.getLength() > 0) {
						String id = document.get(line.getOffset(), line.getLength());
						root.addChild(new LineNode(root, 1, id, document, line.getOffset(), line.getLength()));
					}
				}
			} catch (BadLocationException e) {
				throw new CoreException(Status.error(e.getMessage(), e));
			}
			return root;
		}

		@Override
		public String getContents(Object node, boolean ignoreWhitespace) {
			DocumentRangeNode rangeNode = (DocumentRangeNode) node;
			Position range = rangeNode.getRange();
			try {
				return rangeNode.getDocument().get(range.getOffset(), range.getLength());
			} catch (BadLocationException e) {
				throw new AssertionError(e);
			}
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

	private static HunkDiffNode findHunkNode(PatchFileDiffNode fileNode) {
		for (IDiffElement child : fileNode.getChildren()) {
			if (child instanceof HunkDiffNode hunkNode) {
				return hunkNode;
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

	private void processQueuedEvents() {
		while (Display.getCurrent().readAndDispatch()) {
			// Process all the events in the queue
		}
	}

}
