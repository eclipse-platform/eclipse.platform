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

import java.util.ArrayList;
import java.util.List;

import org.eclipse.compare.internal.CompareMessages;
import org.eclipse.compare.unifieddiff.UnifiedDiff.ToolbarAction;
import org.eclipse.compare.unifieddiff.UnifiedDiffHunk.Resolution;
import org.eclipse.compare.unifieddiff.internal.UnifiedDiffManager.UnifiedDiff;
import org.eclipse.jface.text.ITextViewer;
import org.eclipse.jface.text.source.Annotation;
import org.eclipse.jface.text.source.IAnnotationModel;
import org.eclipse.jface.text.source.ISourceViewerExtension5;

public class KeepAllRunnable implements Runnable {
	private final ITextViewer tv;
	private final IAnnotationModel model;

	public KeepAllRunnable(ITextViewer tv, IAnnotationModel model) {
		this.tv = tv;
		this.model = model;
	}

	public String getLabel() {
		return CompareMessages.UnifiedDiff_keepAll;
	}

	@Override
	public void run() {
		List<UnifiedDiff> diffs1 = get(tv);
		if (diffs1 == null) {
			return;
		}
		List<UnifiedDiffManager.ResolvedDiff> resolvedDiffs = new ArrayList<>();
		for (UnifiedDiff diff : diffs1) {
			List<Annotation> annos = getAllAnnotationsForUnifiedDiff(model, diff);
			for (var lanno : annos) {
				if (lanno instanceof UnifiedDiffManager.UnifiedDiffAnnotation) {
					resolvedDiffs.add(UnifiedDiffManager.prepareEvent(diff, Resolution.ACCEPTED,
							model.getPosition(lanno)));
				}
				model.removeAnnotation(lanno);
			}
		}
		diffs1.clear();
		if (tv instanceof ISourceViewerExtension5 ext) {
			ext.updateCodeMinings();
		}
		disposeUnifiedDiff(tv, model, tv.getTextWidget());
		UnifiedDiffManager.fireAllEvents(resolvedDiffs, ToolbarAction.KEEP_ALL);
	}
}
