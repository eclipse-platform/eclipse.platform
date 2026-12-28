/*******************************************************************************
 * Copyright (c) 2026 SAP
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 * SAP - initial implementation
 *******************************************************************************/
package org.eclipse.compare.unifieddiff.internal;

import static org.eclipse.compare.unifieddiff.internal.UnifiedDiffManager.disposeUnifiedDiff;
import static org.eclipse.compare.unifieddiff.internal.UnifiedDiffManager.get;
import static org.eclipse.compare.unifieddiff.internal.UnifiedDiffManager.getAllAnnotationsForUnifiedDiff;
import static org.eclipse.compare.unifieddiff.internal.UnifiedDiffManager.removeAnnotationModelListener;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.compare.internal.CompareMessages;
import org.eclipse.compare.internal.CompareUIPlugin;
import org.eclipse.compare.unifieddiff.UnifiedDiff.ToolbarAction;
import org.eclipse.compare.unifieddiff.UnifiedDiffHunk.Resolution;
import org.eclipse.compare.unifieddiff.UnifiedDiffMode;
import org.eclipse.compare.unifieddiff.internal.UnifiedDiffManager.UnifiedDiff;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.jface.text.ITextViewer;
import org.eclipse.jface.text.source.Annotation;
import org.eclipse.jface.text.source.IAnnotationModel;
import org.eclipse.jface.text.source.ISourceViewerExtension5;
import org.eclipse.ui.texteditor.ITextEditor;

public class HideAllDiffsRunnable implements Runnable {

	static final String COMMAND_ID = "org.eclipse.compare.hideAllDiffs"; //$NON-NLS-1$

	private final IAnnotationModel model;
	private final ITextViewer tv;
	private final boolean notifyEvents;

	public HideAllDiffsRunnable(ITextViewer tv, IAnnotationModel model) {
		this(tv, model, true);
	}

	public HideAllDiffsRunnable(ITextViewer tv, IAnnotationModel model, boolean notifyEvents) {
		this.tv = tv;
		this.model = model;
		this.notifyEvents = notifyEvents;
	}

	public HideAllDiffsRunnable(ITextEditor textEditor) {
		this(textEditor, true);
	}

	public HideAllDiffsRunnable(ITextEditor textEditor, boolean notifyEvents) {
		this.tv = textEditor.getAdapter(ITextViewer.class);
		this.model = UnifiedDiffManager.annotationModelOf(textEditor);
		this.notifyEvents = notifyEvents;
	}

	public String getLabel() {
		return CompareMessages.UnifiedDiff_hideAllDiffs;
	}

	public static ImageDescriptor getHideDiffImageDescriptor() {
		return CompareUIPlugin.getImageDescriptor("elcl16/remove_highlighting.svg"); //$NON-NLS-1$
	}

	public ImageDescriptor getImageDescriptor() {
		return getHideDiffImageDescriptor();
	}

	@Override
	public void run() {
		UnifiedDiffCodeMiningProvider.closeOverlay(tv);
		if (tv != null) {
			removeAnnotationModelListener(model, tv.getTextWidget());
		}
		List<UnifiedDiff> diffs1 = get(tv);
		if (diffs1 == null) {
			return;
		}
		List<UnifiedDiffManager.ResolvedDiff> resolvedDiffs = new ArrayList<>();
		for (UnifiedDiff diff : diffs1) {
			List<Annotation> annos = getAllAnnotationsForUnifiedDiff(model, diff);
			for (var lanno : annos) {
				if (notifyEvents && lanno instanceof UnifiedDiffManager.UnifiedDiffAnnotation) {
					Resolution resolution = diff.mode.equals(UnifiedDiffMode.REPLACE_MODE)
							? Resolution.ACCEPTED : Resolution.REJECTED;
					resolvedDiffs.add(UnifiedDiffManager.prepareEvent(diff, resolution, model.getPosition(lanno)));
				}
				// markDeleted must be called before removing it from the model so that the vertical indent of line header mining is properly reset
				lanno.markDeleted(true);
				model.removeAnnotation(lanno);
			}
		}
		diffs1.clear();
		if (tv instanceof ISourceViewerExtension5 ext) {
			ext.updateCodeMinings();
		}
		disposeUnifiedDiff(tv, model, tv.getTextWidget());
		UnifiedDiffManager.fireAllEvents(resolvedDiffs, ToolbarAction.HIDE_ALL);
	}
}
