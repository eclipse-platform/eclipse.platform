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
import static org.eclipse.compare.unifieddiff.internal.UnifiedDiffManager.error;
import static org.eclipse.compare.unifieddiff.internal.UnifiedDiffManager.get;
import static org.eclipse.compare.unifieddiff.internal.UnifiedDiffManager.getAllAnnotationsForUnifiedDiff;
import static org.eclipse.compare.unifieddiff.internal.UnifiedDiffManager.runAfterRepaintFinished;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.compare.internal.CompareMessages;
import org.eclipse.compare.unifieddiff.UnifiedDiff.ToolbarAction;
import org.eclipse.compare.unifieddiff.UnifiedDiffHunk.Resolution;
import org.eclipse.compare.unifieddiff.internal.UnifiedDiffManager.UnifiedDiff;
import org.eclipse.compare.unifieddiff.internal.UnifiedDiffManager.UnifiedDiffAnnotation;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.ITextViewer;
import org.eclipse.jface.text.Position;
import org.eclipse.jface.text.source.Annotation;
import org.eclipse.jface.text.source.IAnnotationModel;
import org.eclipse.jface.text.source.ISourceViewerExtension5;

public class UndoAllRunnable implements Runnable {
	private final ITextViewer tv;
	private final IAnnotationModel model;

	public UndoAllRunnable(ITextViewer tv, IAnnotationModel model) {
		this.tv = tv;
		this.model = model;
	}

	public String getLabel() {
		return CompareMessages.UnifiedDiff_undoAll;
	}

	@Override
	public void run() {
		var tw = tv.getTextWidget();
		List<UnifiedDiff> diffs1 = get(tv);
		if (diffs1 == null) {
			return;
		}
		if (!UnifiedDiffManager.validateEdit(tv)) {
			return;
		}
		List<Position> positions = new ArrayList<>();
		List<String> replaceStrings = new ArrayList<>();
		List<UnifiedDiffManager.ResolvedDiff> pendingEvents = new ArrayList<>();
		for (UnifiedDiff diff : diffs1) {
			List<Annotation> annos = getAllAnnotationsForUnifiedDiff(model, diff);
			int unifiedDiffAdditionCount = 0;
			for (var lanno : annos) {
				if (lanno instanceof UnifiedDiffAnnotation) {
					unifiedDiffAdditionCount++;
					if (unifiedDiffAdditionCount > 1) {
						throw new IllegalStateException("Multiple UnifiedDiffAnnotation for one UnifiedDiff found"); //$NON-NLS-1$
					}
					Position pos = model.getPosition(lanno);
					UnifiedDiffManager.ResolvedDiff pendingEvent = UnifiedDiffManager.prepareEvent(diff,
							Resolution.REJECTED, pos);
					pendingEvents.add(pendingEvent);
					positions.add(pos);
					replaceStrings.add(diff.leftStr);
				}
				model.removeAnnotation(lanno);
			}
		}
		diffs1.clear();
		if (tv instanceof ISourceViewerExtension5 ext) {
			ext.updateCodeMinings();
		}
		disposeUnifiedDiff(tv, model, tv.getTextWidget());
		if (positions.isEmpty()) {
			return;
		}
		List<UnifiedDiffManager.ResolvedDiff> completed = new ArrayList<>();
		runAfterRepaintFinished(tw, () -> {
			for (int i = positions.size() - 1; i >= 0; i--) {
				Position pos = positions.get(i);
				String replaceStr = replaceStrings.get(i);
				try {
					tv.getDocument().replace(pos.offset, pos.length, replaceStr);
					completed.add(0, pendingEvents.get(i));
				} catch (BadLocationException e) {
					error(e);
				}
			}
			if (!completed.isEmpty()) {
				UnifiedDiffManager.fireAllEvents(completed, ToolbarAction.UNDO_ALL);
			}
			for (UnifiedDiffManager.ResolvedDiff pendingEvent : pendingEvents) {
				UnifiedDiffManager.cancelEvent(pendingEvent);
			}
		});
	}
}
