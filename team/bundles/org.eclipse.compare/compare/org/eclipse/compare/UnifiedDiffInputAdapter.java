/*******************************************************************************
 * Copyright (c) 2026 IBM Corporation and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 * IBM Corporation - initial API and implementation
 *******************************************************************************/
package org.eclipse.compare;

import java.text.DateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import org.eclipse.compare.structuremergeviewer.ICompareInput;
import org.eclipse.compare.structuremergeviewer.SharedDocumentAdapterWrapper;
import org.eclipse.core.runtime.IAdapterFactory;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.texteditor.ICompareDiff;
import org.eclipse.ui.texteditor.IComparedWithProvider;

public class UnifiedDiffInputAdapter implements IAdapterFactory {

	private static final Class<?>[] ADAPTERS = { IUnifiedDiffInputAdapter.class, IComparedWithProvider.class };

	private static final Map<IEditorInput, CompareEditorInput> compareInputMap = new HashMap<>();

	public static final class UnifiedDiffInputDataAdapter implements IUnifiedDiffInputAdapter, IComparedWithProvider {

		@Override
		public ICompareDiff consumeCompareDiff(IEditorInput inp, Object editorKey) {
			CompareEditorInput compareEditorInput = compareInputMap.remove(inp);
			if (compareEditorInput == null
					|| !(compareEditorInput.getCompareResult() instanceof ICompareInput compareInput)) {
				return null;
			}
			String label = comparedWithLabel(inp, compareInput);
			return label == null ? null : () -> label;
		}

		@Override
		public String getComparedWithLabel(IEditorInput inp, Object editorKey) {
			CompareEditorInput compareEditorInput = compareInputMap.get(inp);
			if (compareEditorInput == null
					|| !(compareEditorInput.getCompareResult() instanceof ICompareInput compareInput)) {
				return null;
			}
			return comparedWithLabel(inp, compareInput);
		}

		private static String comparedWithLabel(IEditorInput inp, ICompareInput compareInput) {
			ITypedElement left = compareInput.getLeft();
			ITypedElement right = compareInput.getRight();
			IEditorInput leftInput = documentKeyOf(compareInput.getLeft());
			IEditorInput rightInput = documentKeyOf(compareInput.getRight());
			if (inp.equals(leftInput)) {
				return comparedWithLabel(left, right);
			}
			if (inp.equals(rightInput)) {
				return comparedWithLabel(right, left);
			}
			return null;
		}

		private static IEditorInput documentKeyOf(ITypedElement element) {
			if (element == null) {
				return null;
			}
			ISharedDocumentAdapter adapter = SharedDocumentAdapterWrapper.getAdapter(element);
			return adapter == null ? null : adapter.getDocumentKey(element);
		}

		private static String labelOf(ITypedElement element) {
			if (element == null) {
				return null;
			}
			String name = element.getName();
			return name == null || name.isBlank() ? null : name;
		}

		private static String comparedWithLabel(ITypedElement current, ITypedElement opposite) {
			String oppositeName = labelOf(opposite);
			String oppositeDate = modificationDateOf(opposite);
			if (oppositeDate == null) {
				return oppositeName;
			}
			String currentName = labelOf(current);
			if (currentName != null && currentName.equals(oppositeName)) {
				// Same file name on both sides: the timestamp is the useful distinction.
				return oppositeDate;
			}
			return oppositeName == null ? oppositeDate : oppositeName + " (" + oppositeDate + ")"; //$NON-NLS-1$ //$NON-NLS-2$
		}

		private static String modificationDateOf(ITypedElement element) {

			if (!(element instanceof IModificationDate dateProvider)) {
				return null;
			}

			long timestamp = dateProvider.getModificationDate();
			if (timestamp <= 0) {
				return null;
			}
			return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(timestamp));
		}

		@Override
		public void setCompareInput(IEditorInput editorInput, CompareEditorInput input) {
			if (input == null) {
				compareInputMap.remove(editorInput);
				return;
			}
			compareInputMap.put(editorInput, input);
		}

		@Override
		public CompareEditorInput getCompareInput(IEditorInput inp) {
			return compareInputMap.get(inp);
		}

	}

	private static final IUnifiedDiffInputAdapter ADAPTER = new UnifiedDiffInputDataAdapter();

	@Override
	public <T> T getAdapter(Object adaptableObject, Class<T> adapterType) {
		if ((adapterType == IUnifiedDiffInputAdapter.class || adapterType == IComparedWithProvider.class)
				&& adaptableObject instanceof IEditorInput) {
			return adapterType.cast(ADAPTER);
		}
		return null;
	}

	@Override
	public Class<?>[] getAdapterList() {
		return ADAPTERS;
	}

}
