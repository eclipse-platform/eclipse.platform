/*******************************************************************************
 * Copyright (c) 2006, 2011 IBM Corporation and others.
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
package org.eclipse.compare.internal.patch;

import org.eclipse.compare.IContentChangeListener;
import org.eclipse.compare.IContentChangeNotifier;
import org.eclipse.compare.ITypedElement;
import org.eclipse.compare.internal.core.patch.FileDiffResult;
import org.eclipse.compare.internal.core.patch.FilePatch2;
import org.eclipse.compare.patch.PatchConfiguration;
import org.eclipse.compare.structuremergeviewer.DiffNode;
import org.eclipse.compare.structuremergeviewer.Differencer;
import org.eclipse.compare.structuremergeviewer.IDiffContainer;
import org.eclipse.compare.structuremergeviewer.IDiffElement;
import org.eclipse.core.resources.IResource;

public class PatchFileDiffNode extends PatchDiffNode implements IContentChangeListener {

	private final FileDiffResult result;

	/**
	 * Creates a node with the patched file on the left side and the local
	 * (unpatched) file on the right side. The local file is the ancestor too, so
	 * the patch changes are made on the left side.
	 */
	public static PatchFileDiffNode createDiffNode(DiffNode parent, FileDiffResult result) {
		int kind = getKind(result);
		if (kind != Differencer.NO_CHANGE) {
			kind = (kind & ~Differencer.DIRECTION_MASK) | Differencer.LEFT;
		}
		return new PatchFileDiffNode(result, parent, kind, getAncestorElement(result),
				getRightElement(result), getLocalElement(result));
	}

	public static int getKind(FileDiffResult result) {
		if (!result.hasMatches()) {
			return Differencer.NO_CHANGE;
		}
		int fileDiffKind = result.getDiff().getDiffType(result.getConfiguration().isReversed());
		int kind = convertFileDiffTypeToDifferencerType(fileDiffKind);
		return kind | Differencer.RIGHT;
	}

	private static int convertFileDiffTypeToDifferencerType(int fileDiffKind) {
		int kind;
		switch (fileDiffKind) {
		case FilePatch2.ADDITION:
			kind = Differencer.ADDITION;
			break;
		case FilePatch2.DELETION:
			kind = Differencer.DELETION;
			break;
		case FilePatch2.CHANGE:
			kind = Differencer.CHANGE;
			break;
		default:
			kind = Differencer.CHANGE;
			break;
		}
		return kind;
	}

	public static ITypedElement getRightElement(FileDiffResult result) {
		return new PatchFileTypedElement(result, true);
	}

	private static ITypedElement getLocalElement(FileDiffResult result) {
		return new PatchFileTypedElement(result, false);
	}

	public static ITypedElement getAncestorElement(FileDiffResult result) {
		return new PatchFileTypedElement(result, false);
	}

	public PatchFileDiffNode(FileDiffResult result, IDiffContainer parent, int kind,
			ITypedElement ancestor, ITypedElement left, ITypedElement right) {
		super(result.getDiff(), parent, kind, ancestor, left, right);
		this.result = result;
	}

	public FileDiffResult getDiffResult() {
		return result;
	}

	@Override
	protected PatchConfiguration getConfiguration() {
		return result.getConfiguration();
	}

	@Override
	public void add(IDiffElement diff) {
		super.add(diff);
		// Listen for content changes in unmatched children so we can fire an input change.
		// The local content is on the right side in the patch preview and on the left
		// side in the Synchronize view, the patch hunk side is no content change notifier.
		if (diff instanceof HunkDiffNode node) {
			for (Object side : new Object[] { node.getLeft(), node.getRight() }) {
				if (side instanceof IContentChangeNotifier notifier) {
					notifier.addContentChangeListener(this);
				}
			}
		}
	}

	@Override
	public void contentChanged(IContentChangeNotifier source) {
		fireChange();
	}

	@Override
	public int getKind() {
		int kind = super.getKind();
		if (kind == Differencer.NO_CHANGE && getPatcher().hasCachedContents(getDiffResult().getDiff())) {
			// the patched file is on the left side in the patch preview, see createDiffNode()
			boolean patchOnLeft = getLeft() instanceof PatchFileTypedElement;
			return Differencer.CHANGE | (patchOnLeft ? Differencer.LEFT : Differencer.RIGHT);
		}
		return kind;
	}

	public boolean fileExists() {
		IResource file = getResource();
		return file != null && file.isAccessible();
	}

	@Override
	public IResource getResource() {
		return ((WorkspaceFileDiffResult)getDiffResult()).getTargetFile();
	}
}
