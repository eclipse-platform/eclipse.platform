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

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.stream.Stream;

import org.eclipse.compare.ICompareFilter;
import org.eclipse.compare.contentmergeviewer.IIgnoreWhitespaceContributor;
import org.eclipse.compare.contentmergeviewer.ITokenComparator;
import org.eclipse.compare.contentmergeviewer.TokenComparator;
import org.eclipse.compare.internal.CompareMessages;
import org.eclipse.compare.internal.DocLineComparator;
import org.eclipse.compare.rangedifferencer.IRangeComparator;
import org.eclipse.compare.rangedifferencer.RangeDifference;
import org.eclipse.compare.rangedifferencer.RangeDifferencer;
import org.eclipse.compare.unifieddiff.UnifiedDiff.IgnoreWhitespaceContributorFactory;
import org.eclipse.compare.unifieddiff.UnifiedDiff.TokenComparatorFactory;
import org.eclipse.compare.unifieddiff.UnifiedDiff.ToolbarAction;
import org.eclipse.compare.unifieddiff.UnifiedDiffEvent;
import org.eclipse.compare.unifieddiff.UnifiedDiffEventListener;
import org.eclipse.compare.unifieddiff.UnifiedDiffHunk;
import org.eclipse.compare.unifieddiff.UnifiedDiffHunk.Resolution;
import org.eclipse.compare.unifieddiff.UnifiedDiffMode;
import org.eclipse.compare.unifieddiff.internal.UnifiedDiffCodeMiningProvider.UnifiedDiffLineHeaderCodeMining;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IWorkspaceRunnable;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.OperationCanceledException;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.SubMonitor;
import org.eclipse.jface.action.Action;
import org.eclipse.jface.action.ActionContributionItem;
import org.eclipse.jface.action.IAction;
import org.eclipse.jface.action.IContributionItem;
import org.eclipse.jface.action.Separator;
import org.eclipse.jface.action.ToolBarManager;
import org.eclipse.jface.commands.ActionHandler;
import org.eclipse.jface.layout.GridDataFactory;
import org.eclipse.jface.layout.GridLayoutFactory;
import org.eclipse.jface.preference.PreferenceConverter;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.Document;
import org.eclipse.jface.text.DocumentEvent;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IDocumentExtension4;
import org.eclipse.jface.text.IDocumentListener;
import org.eclipse.jface.text.ITextSelection;
import org.eclipse.jface.text.IRegion;
import org.eclipse.jface.text.ITextViewer;
import org.eclipse.jface.text.ITextViewerExtension5;
import org.eclipse.jface.text.Position;
import org.eclipse.jface.text.Region;
import org.eclipse.jface.text.codemining.ICodeMining;
import org.eclipse.jface.text.source.Annotation;
import org.eclipse.jface.text.source.AnnotationModel;
import org.eclipse.jface.text.source.AnnotationModelEvent;
import org.eclipse.jface.text.source.IAnnotationModel;
import org.eclipse.jface.text.source.IAnnotationModelExtension;
import org.eclipse.jface.text.source.IAnnotationModelExtension2;
import org.eclipse.jface.text.source.IAnnotationModelListener;
import org.eclipse.jface.text.source.IAnnotationModelListenerExtension;
import org.eclipse.jface.text.source.ISourceViewer;
import org.eclipse.jface.text.source.ISourceViewerExtension5;
import org.eclipse.jface.text.source.ISourceViewerExtension6;
import org.eclipse.jface.text.source.inlined.AbstractInlinedAnnotation;
import org.eclipse.jface.text.source.projection.ProjectionAnnotation;
import org.eclipse.jface.text.source.projection.ProjectionAnnotationModel;
import org.eclipse.jface.text.source.projection.ProjectionViewer;
import org.eclipse.osgi.util.NLS;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyleRange;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.events.ControlEvent;
import org.eclipse.swt.events.ControlListener;
import org.eclipse.swt.events.DisposeEvent;
import org.eclipse.swt.events.DisposeListener;
import org.eclipse.swt.events.MouseEvent;
import org.eclipse.swt.events.MouseMoveListener;
import org.eclipse.swt.events.PaintEvent;
import org.eclipse.swt.events.PaintListener;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.ScrollBar;
import org.eclipse.swt.widgets.ToolBar;
import org.eclipse.text.undo.DocumentUndoEvent;
import org.eclipse.text.undo.DocumentUndoManagerRegistry;
import org.eclipse.text.undo.IDocumentUndoListener;
import org.eclipse.text.undo.IDocumentUndoManager;
import org.eclipse.ui.IActionBars;
import org.eclipse.ui.IWorkbenchPart;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.actions.ActionFactory;
import org.eclipse.ui.contexts.IContextActivation;
import org.eclipse.ui.contexts.IContextService;
import org.eclipse.ui.handlers.IHandlerActivation;
import org.eclipse.ui.handlers.IHandlerService;
import org.eclipse.ui.editors.text.EditorsUI;
import org.eclipse.ui.texteditor.ITextEditor;
import org.eclipse.ui.texteditor.ITextEditorActionDefinitionIds;

public class UnifiedDiffManager {

	private static final Predicate<ICodeMining> UNIFIED_DIFF_MINING_FILTER = mining -> mining
			.getProvider() instanceof UnifiedDiffCodeMiningProvider;

	private static final String CURRENT_SELECTED_UNIFIED_DIFF_ANNO_KEY = "CURRENT_SELECTED_UNIFIED_DIFF_ANNO_KEY"; //$NON-NLS-1$
	private static final String UNDO_LISTENER_KEY = "UNIFIED_DIFF_UNDO_LISTENER_KEY"; //$NON-NLS-1$
	private static final String DOCUMENT_LISTENER_KEY = "UNIFIED_DIFF_DOCUMENT_LISTENER_KEY"; //$NON-NLS-1$
	private static final String UNIFIED_DIFF_ANNOTATION_MODEL_LISTENER_KEY = "UNIFIED_DIFF_ANNOTATION_MODEL_LISTENER_KEY"; //$NON-NLS-1$
	private static final String UNIFIED_DIFF_CONTEXT_ID = "org.eclipse.compare.unifiedDiffScope"; //$NON-NLS-1$
	private static final String UNIFIED_DIFF_COMMAND_HANDLERS_KEY = "UNIFIED_DIFF_COMMAND_HANDLERS_KEY"; //$NON-NLS-1$
	static final String ACCEPT_ALL_DIFFS_COMMAND_ID = "org.eclipse.compare.acceptAllDiffs"; //$NON-NLS-1$
	static final String ACCEPT_CURRENT_DIFF_COMMAND_ID = "org.eclipse.compare.acceptCurrentDiff"; //$NON-NLS-1$
	static final String HIDE_CURRENT_DIFF_COMMAND_ID = "org.eclipse.compare.hideCurrentDiff"; //$NON-NLS-1$
	private static final String UNIFIED_DIFF_FOLD_LISTENER_KEY = "UNIFIED_DIFF_FOLD_LISTENER_KEY"; //$NON-NLS-1$
	private static final String UNIFIED_DIFF_SHADOWED_FOLDS_KEY = "UNIFIED_DIFF_SHADOWED_FOLDS_KEY"; //$NON-NLS-1$
	private static final String ADDITION_ANNO_TYPE = "org.eclipse.compare.unifieddiff.internal.addition"; //$NON-NLS-1$
	private static final String DELETION_ANNO_TYPE = "org.eclipse.compare.unifieddiff.internal.deletion"; //$NON-NLS-1$
	private static final String ADDITION_RULER_ANNO_TYPE = "org.eclipse.compare.unifieddiff.internal.addition.ruler"; //$NON-NLS-1$
	private static final String DELETION_RULER_ANNO_TYPE = "org.eclipse.compare.unifieddiff.internal.deletion.ruler"; //$NON-NLS-1$
	private static final String DETAILED_ADDITION_ANNO_TYPE = "org.eclipse.compare.unifieddiff.internal.detailedAddition"; //$NON-NLS-1$
	private static final String DETAILED_DELETION_ANNO_TYPE = "org.eclipse.compare.unifieddiff.internal.detailedDeletion"; //$NON-NLS-1$
	private static final String TOOLBAR_COMPOSITE_FOR_ONE_DIFF_KEY = "TOOLBAR_COMPOSITE_FOR_ONE_DIFF_KEY"; //$NON-NLS-1$
	private static final String TOOLBAR_COMPOSITE_FOR_ALL_DIFFS_KEY = "TOOLBAR_COMPOSITE_FOR_ALL_DIFFS_KEY"; //$NON-NLS-1$
	private static final String TOOLBAR_ACTION_PRESENTATIONS_KEY = "TOOLBAR_ACTION_PRESENTATIONS_KEY"; //$NON-NLS-1$
	private static final String OPEN_REQUEST_KEY = "OPEN_REQUEST_KEY"; //$NON-NLS-1$
	private static final Map<ITextViewer, List<UnifiedDiff>> diffsByViewer = new HashMap<>();
	// The workspace file behind each viewer's document, so the accept/revert/undo
	// actions can run validateEdit lazily, right before they modify the document.
	private static final Map<ITextViewer, IFile> fileByViewer = new HashMap<>();

	/**

	 * The user canceled the computation. The text editor is already open, so the
	 * caller must not fall back to the classic compare editor. Compared by identity,
	 * because a status code would clash with {@link Status#CANCEL_STATUS}, which
	 * this class returns when it cannot show a unified diff at all.
	 */
	public static final IStatus CANCELED_BY_USER = new Status(IStatus.CANCEL, UnifiedDiffManager.class,
			"canceled by the user"); //$NON-NLS-1$

	public static void put(ITextViewer viewer, List<UnifiedDiff> diffs) {
		diffsByViewer.put(viewer, diffs);
	}

	public static List<UnifiedDiff> get(ITextViewer viewer) {
		return diffsByViewer.get(viewer);
	}

	private static Object beginOpenRequest(ITextViewer viewer) {
		Object request = new Object();
		viewer.getTextWidget().setData(OPEN_REQUEST_KEY, request);
		return request;
	}

	private static boolean isCurrentOpenRequest(ITextViewer viewer, Object request) {
		return viewer.getTextWidget().getData(OPEN_REQUEST_KEY) == request;
	}

	private static void setToolbarActionPresentations(ITextViewer viewer, ToolbarActionPresentations presentations) {
		viewer.getTextWidget().setData(TOOLBAR_ACTION_PRESENTATIONS_KEY, presentations);
	}

	private static ToolbarActionPresentations toolbarActionPresentations(ITextViewer viewer) {
		Object presentations = viewer.getTextWidget().getData(TOOLBAR_ACTION_PRESENTATIONS_KEY);
		return presentations instanceof ToolbarActionPresentations result ? result : ToolbarActionPresentations.NONE;
	}


	/**
	 * Returns the annotation model the diffs of the given editor live in, or
	 * <code>null</code> when it has none. The document provider of an editor on
	 * something other than a workspace file, a revision for example, supplies no
	 * model, so the one installed on the viewer is used.
	 */
	public static IAnnotationModel annotationModelOf(ITextEditor editor) {
		var provider = editor.getDocumentProvider();
		IAnnotationModel model = provider != null ? provider.getAnnotationModel(editor.getEditorInput()) : null;
		if (model != null) {
			return model;
		}
		return editor.getAdapter(ITextViewer.class) instanceof ISourceViewer sourceViewer
				? sourceViewer.getAnnotationModel()
				: null;
	}

	public static void dispose(ITextEditor editor) {
		ITextViewer viewer = editor.getAdapter(ITextViewer.class);
		if (viewer == null) {
			return;
		}
		StyledText textWidget = viewer.getTextWidget();
		if (textWidget == null || textWidget.isDisposed()) {
			return;
		}
		// Invalidate computations that yield to the UI event loop before installing
		// their result, even when no diff has been displayed yet.
		textWidget.setData(OPEN_REQUEST_KEY, null);
		IAnnotationModel model = annotationModelOf(editor);
		if (model != null) {
			clearAll(viewer, model);
		}
		disposeUnifiedDiff(viewer, model, textWidget);
		textWidget.setData(TOOLBAR_ACTION_PRESENTATIONS_KEY, null);
		viewer.invalidateTextPresentation();
		textWidget.redraw();
	}

	/**
	 * Installs an annotation model on the viewer of an editor whose document
	 * provider has none, so that the diffs have somewhere to be shown.
	 */
	private static IAnnotationModel installAnnotationModel(ITextViewer viewer, IDocument document) {
		if (document == null || !(viewer instanceof ISourceViewer sourceViewer)) {
			return null;
		}
		sourceViewer.setDocument(document, new AnnotationModel());
		return sourceViewer.getAnnotationModel();
	}

	public static IStatus open(ITextEditor editor, String source, UnifiedDiffMode mode, List<Action> additionalActions,
			TokenComparatorFactory tokenComparatorFactory,
			IgnoreWhitespaceContributorFactory ignoreWhitespaceContributorFactory, ICompareFilter[] compareFilters,
			char leftContributor, char rightContributor, boolean ignoreWhiteSpace, int foldContextLines) {
		return open(editor, source, mode, additionalActions, tokenComparatorFactory, ignoreWhitespaceContributorFactory,
				compareFilters, leftContributor, rightContributor, ignoreWhiteSpace, foldContextLines,
				ToolbarActionPresentations.NONE);
	}

	public static IStatus open(ITextEditor editor, String source, UnifiedDiffMode mode, List<Action> additionalActions,
			TokenComparatorFactory tokenComparatorFactory,
			IgnoreWhitespaceContributorFactory ignoreWhitespaceContributorFactory, ICompareFilter[] compareFilters,
			char leftContributor, char rightContributor, boolean ignoreWhiteSpace,
			int foldContextLines, ToolbarActionPresentations toolbarActionPresentations) {
		return open(editor, source, mode, additionalActions, tokenComparatorFactory, ignoreWhitespaceContributorFactory,
				compareFilters, leftContributor, rightContributor, ignoreWhiteSpace, foldContextLines,
				toolbarActionPresentations, null);
	}

	public static IStatus open(ITextEditor editor, String source, UnifiedDiffMode mode, List<Action> additionalActions,
			TokenComparatorFactory tokenComparatorFactory,
			IgnoreWhitespaceContributorFactory ignoreWhitespaceContributorFactory, ICompareFilter[] compareFilters,
			char leftContributor, char rightContributor, boolean ignoreWhiteSpace,
			int foldContextLines, ToolbarActionPresentations toolbarActionPresentations,
			UnifiedDiffEventListener eventListener) {
		ITextViewer viewer = editor.getAdapter(ITextViewer.class);
		IDocument leftDocument = editor.getDocumentProvider().getDocument(editor.getEditorInput());
		IAnnotationModel editorModel = annotationModelOf(editor);
		IAnnotationModel model = editorModel != null ? editorModel : installAnnotationModel(viewer, leftDocument);
		if (model == null) {
			return Status.CANCEL_STATUS;
		}
		IFile file = editor.getEditorInput().getAdapter(IFile.class);
		IStatus status = open(viewer, leftDocument, model, file, source, mode, additionalActions, tokenComparatorFactory,
				ignoreWhitespaceContributorFactory, compareFilters, leftContributor, rightContributor, ignoreWhiteSpace,
				foldContextLines, toolbarActionPresentations, eventListener);
		if (status.isOK() && get(viewer) != null) {
			registerCommandHandlers(editor, viewer, model);
		}
		return status;
	}

	private record UnifiedDiffCommandHandlers(IActionBars actionBars, IAction previousNext, IAction previousPrevious,
			IAction previousNextAnnotation, IAction previousPreviousAnnotation, IHandlerService handlerService,
			IHandlerActivation hideAllActivation, IHandlerActivation acceptAllActivation,
			IHandlerActivation acceptCurrentActivation, IHandlerActivation hideCurrentActivation,
			IContextService contextService, IContextActivation contextActivation) {
		void dispose() {
			actionBars.setGlobalActionHandler(ActionFactory.NEXT.getId(), previousNext);
			actionBars.setGlobalActionHandler(ActionFactory.PREVIOUS.getId(), previousPrevious);
			actionBars.setGlobalActionHandler(ITextEditorActionDefinitionIds.GOTO_NEXT_ANNOTATION,
					previousNextAnnotation);
			actionBars.setGlobalActionHandler(ITextEditorActionDefinitionIds.GOTO_PREVIOUS_ANNOTATION,
					previousPreviousAnnotation);
			if (handlerService != null) {
				if (hideAllActivation != null) {
					handlerService.deactivateHandler(hideAllActivation);
				}
				if (acceptAllActivation != null) {
					handlerService.deactivateHandler(acceptAllActivation);
				}
				if (acceptCurrentActivation != null) {
					handlerService.deactivateHandler(acceptCurrentActivation);
				}
				if (hideCurrentActivation != null) {
					handlerService.deactivateHandler(hideCurrentActivation);
				}
			}
			if (contextActivation != null && contextService != null) {
				contextService.deactivateContext(contextActivation);
			}
			actionBars.updateActionBars();
		}
	}

	private static void registerCommandHandlers(ITextEditor editor, ITextViewer viewer, IAnnotationModel model) {
		StyledText textWidget = viewer.getTextWidget();
		if (textWidget == null || textWidget.isDisposed()) {
			return;
		}
		unregisterCommandHandlers(textWidget);
		IActionBars actionBars = editor.getEditorSite().getActionBars();
		if (actionBars == null) {
			return;
		}
		IAction previousNext = actionBars.getGlobalActionHandler(ActionFactory.NEXT.getId());
		IAction previousPrevious = actionBars.getGlobalActionHandler(ActionFactory.PREVIOUS.getId());
		IAction previousNextAnnotation = actionBars
				.getGlobalActionHandler(ITextEditorActionDefinitionIds.GOTO_NEXT_ANNOTATION);
		IAction previousPreviousAnnotation = actionBars
				.getGlobalActionHandler(ITextEditorActionDefinitionIds.GOTO_PREVIOUS_ANNOTATION);
		IAction previousAction = createNavigationAction(ActionFactory.PREVIOUS.getCommandId(),
				new PreviousRunnable(viewer, model, null));
		IAction nextAction = createNavigationAction(ActionFactory.NEXT.getCommandId(), new NextRunnable(viewer, model, null));
		IAction hideAllAction = createNavigationAction(HideAllDiffsRunnable.COMMAND_ID,
				new HideAllDiffsRunnable(viewer, model));
		IAction acceptAllAction = createNavigationAction(ACCEPT_ALL_DIFFS_COMMAND_ID,
				new AcceptAllRunnable(viewer, model));
		IAction acceptCurrentAction = createNavigationAction(ACCEPT_CURRENT_DIFF_COMMAND_ID,
				() -> applyDiffRightStr(viewer, model));
		IAction hideCurrentAction = createNavigationAction(HIDE_CURRENT_DIFF_COMMAND_ID,
				() -> dismissCurrentDiff(viewer, model));
		IHandlerService handlerService = editor.getSite().getService(IHandlerService.class);
		IHandlerActivation hideAllActivation = handlerService == null ? null
				: handlerService.activateHandler(HideAllDiffsRunnable.COMMAND_ID, new ActionHandler(hideAllAction));
		IHandlerActivation acceptAllActivation = handlerService == null ? null
				: handlerService.activateHandler(ACCEPT_ALL_DIFFS_COMMAND_ID, new ActionHandler(acceptAllAction));
		IHandlerActivation acceptCurrentActivation = handlerService == null ? null
				: handlerService.activateHandler(ACCEPT_CURRENT_DIFF_COMMAND_ID, new ActionHandler(acceptCurrentAction));
		IHandlerActivation hideCurrentActivation = handlerService == null ? null
				: handlerService.activateHandler(HIDE_CURRENT_DIFF_COMMAND_ID, new ActionHandler(hideCurrentAction));
		IContextService contextService = editor.getSite().getService(IContextService.class);
		IContextActivation contextActivation = contextService == null ? null
				: contextService.activateContext(UNIFIED_DIFF_CONTEXT_ID);
		actionBars.setGlobalActionHandler(ActionFactory.PREVIOUS.getId(), previousAction);
		actionBars.setGlobalActionHandler(ActionFactory.NEXT.getId(), nextAction);
		actionBars.setGlobalActionHandler(ITextEditorActionDefinitionIds.GOTO_PREVIOUS_ANNOTATION, previousAction);
		actionBars.setGlobalActionHandler(ITextEditorActionDefinitionIds.GOTO_NEXT_ANNOTATION, nextAction);
		actionBars.updateActionBars();
		textWidget.setData(UNIFIED_DIFF_COMMAND_HANDLERS_KEY,
				new UnifiedDiffCommandHandlers(actionBars, previousNext, previousPrevious, previousNextAnnotation,
						previousPreviousAnnotation, handlerService, hideAllActivation, acceptAllActivation,
						acceptCurrentActivation, hideCurrentActivation, contextService, contextActivation));
	}

	private static Action createNavigationAction(String actionDefinitionId, Runnable runnable) {
		Action action = new Action() {
			@Override
			public void run() {
				runnable.run();
			}
		};
		action.setActionDefinitionId(actionDefinitionId);
		return action;
	}

	private static void unregisterCommandHandlers(StyledText textWidget) {
		if (textWidget == null) {
			return;
		}
		UnifiedDiffCommandHandlers handlers = (UnifiedDiffCommandHandlers) textWidget
				.getData(UNIFIED_DIFF_COMMAND_HANDLERS_KEY);
		if (handlers != null) {
			textWidget.setData(UNIFIED_DIFF_COMMAND_HANDLERS_KEY, null);
			handlers.dispose();
		}
	}

	/**
	 * Shows the diff between the document of the viewer and the source in the
	 * viewer, replacing a diff shown there before. The file is the one the document
	 * belongs to, if any; it is checked for being editable before it is modified.
	 */
	public static IStatus open(ITextViewer viewer, IDocument leftDocument, IAnnotationModel model, IFile file,
			String source, UnifiedDiffMode mode, List<Action> additionalActions,
			TokenComparatorFactory tokenComparatorFactory,
			IgnoreWhitespaceContributorFactory ignoreWhitespaceContributorFactory, ICompareFilter[] compareFilters,
			char leftContributor, char rightContributor, boolean ignoreWhiteSpace, int foldContextLines) {
		return open(viewer, leftDocument, model, file, source, mode, additionalActions, tokenComparatorFactory,
				ignoreWhitespaceContributorFactory, compareFilters, leftContributor, rightContributor, ignoreWhiteSpace,
				foldContextLines, ToolbarActionPresentations.NONE);
	}

	public static IStatus open(ITextViewer viewer, IDocument leftDocument, IAnnotationModel model, IFile file,
			String source, UnifiedDiffMode mode, List<Action> additionalActions,
			TokenComparatorFactory tokenComparatorFactory,
			IgnoreWhitespaceContributorFactory ignoreWhitespaceContributorFactory, ICompareFilter[] compareFilters,
			char leftContributor, char rightContributor, boolean ignoreWhiteSpace,
			int foldContextLines, ToolbarActionPresentations toolbarActionPresentations) {
		return open(viewer, leftDocument, model, file, source, mode, additionalActions, tokenComparatorFactory,
				ignoreWhitespaceContributorFactory, compareFilters, leftContributor, rightContributor, ignoreWhiteSpace,
				foldContextLines, toolbarActionPresentations, null);
	}

	private static IStatus open(ITextViewer viewer, IDocument leftDocument, IAnnotationModel model, IFile file,
			String source, UnifiedDiffMode mode, List<Action> additionalActions,
			TokenComparatorFactory tokenComparatorFactory,
			IgnoreWhitespaceContributorFactory ignoreWhitespaceContributorFactory, ICompareFilter[] compareFilters,
			char leftContributor, char rightContributor, boolean ignoreWhiteSpace,
			int foldContextLines, ToolbarActionPresentations toolbarActionPresentations,
			UnifiedDiffEventListener eventListener) {

		Object request = beginOpenRequest(viewer);
		if (viewer instanceof ProjectionViewer pv) {
			pv.doOperation(ProjectionViewer.EXPAND_ALL);
			removeFoldAnnotations(pv);
		}
		clearAll(viewer, model);
		IDocument rightDocument = new Document(source);

		List<UnifiedDiff> unifiedDiffs;
		try {
			unifiedDiffs = computeDiffsWithProgress(leftDocument, rightDocument, mode, tokenComparatorFactory,
					ignoreWhitespaceContributorFactory, compareFilters, leftContributor, rightContributor,
					ignoreWhiteSpace);
		} catch (OperationCanceledException | InterruptedException e) {
			return CANCELED_BY_USER;
		}
		// busyCursorWhile yields to the UI event loop while it computes. A later
		// open may therefore have already replaced this request; never let this
		// stale computation clear or overwrite that newer diff.
		if (!isCurrentOpenRequest(viewer, request)) {
			return Status.OK_STATUS;
		}
		// REPLACE_MODE modifies the document right here (see below), so it validates
		// the edit up front. The other modes only add annotations now; they modify the
		// document later, from their accept/revert/undo actions, and validate the edit
		// there (see validateEdit(ITextViewer)) so a read-only diff never prompts the
		// user to make the file writable unless an actual change is applied.
		if (UnifiedDiffMode.REPLACE_MODE.equals(mode)) {
			if (file != null && !validateEdit(file)) {
				return Status.CANCEL_STATUS;
			}
		}
		for (UnifiedDiff unifiedDiff : unifiedDiffs) {
			unifiedDiff.eventListener = eventListener;
		}
		Map<Annotation, UnifiedDiff> diffByAnno = new HashMap<>();
		// When the model supports batch updates, stage annotations into a map and flush
		// them with a single replaceAnnotations() call so listeners receive one event
		// instead of one per annotation. Otherwise fall back to per-annotation addAnnotation().
		Map<Annotation, Position> annotationsToAdd = (model instanceof IAnnotationModelExtension) ? new HashMap<>()
				: null;
		BiConsumer<Annotation, Position> addOrStage = (anno, pos) -> {
			if (annotationsToAdd != null) {
				annotationsToAdd.put(anno, pos);
			} else {
				model.addAnnotation(anno, pos);
			}
		};
		if (UnifiedDiffMode.REPLACE_MODE.equals(mode)) {
			// modify document
			int delta = 0;
			for (UnifiedDiff unifiedDiff : unifiedDiffs) {
				try {
					unifiedDiff.leftStart += delta;
					leftDocument.replace(unifiedDiff.leftStart, unifiedDiff.leftLength, unifiedDiff.rightStr);
					delta += (unifiedDiff.rightLength - unifiedDiff.leftLength);
					Annotation myAnnotation = new UnifiedDiffAnnotation(mode, unifiedDiff);
					Position position = new Position(unifiedDiff.leftStart, unifiedDiff.rightLength);
					addOrStage.accept(myAnnotation, position);
					AnnotationTypeAndText annoTypeAndText = createRulerAnnotationTypeAndText(mode, unifiedDiff);
					Annotation rulerAnnotation = new UnifiedDiffRulerAnnotation(unifiedDiff, annoTypeAndText);
					// A fresh Position is required: the annotation model registers each
					// Position in the document's position category and shifts it on every
					// document change. Sharing one instance would shift it twice and corrupt
					// the offsets.
					addOrStage.accept(rulerAnnotation, new Position(unifiedDiff.leftStart, unifiedDiff.rightLength));
					for (var detailedDiff : unifiedDiff.detailedDiffs) {
						if (detailedDiff.rightLength == 0) {
							continue;
						}
						Annotation detailedAnno = new DetailedDiffAnnotation(mode, unifiedDiff);
						Position detailedPos = new Position(unifiedDiff.leftStart + detailedDiff.rightStart,
								detailedDiff.rightLength);
						addOrStage.accept(detailedAnno, detailedPos);
					}
					diffByAnno.put(myAnnotation, unifiedDiff);
					diffByAnno.put(rulerAnnotation, unifiedDiff);
				} catch (BadLocationException e) {
					error(e);
				}
			}
		} else {
			for (UnifiedDiff unifiedDiff : unifiedDiffs) {
				Annotation myAnnotation = new UnifiedDiffAnnotation(mode, unifiedDiff);
				Position position = new Position(unifiedDiff.leftStart, unifiedDiff.leftLength);
				addOrStage.accept(myAnnotation, position);
				AnnotationTypeAndText annoTypeAndText = createRulerAnnotationTypeAndText(mode, unifiedDiff);
				Annotation rulerAnnotation = new UnifiedDiffRulerAnnotation(unifiedDiff, annoTypeAndText);
				// A fresh Position is required: see the comment in the REPLACE_MODE branch
				// above.
				addOrStage.accept(rulerAnnotation, new Position(unifiedDiff.leftStart, unifiedDiff.leftLength));
				for (var detailedDiff : unifiedDiff.detailedDiffs) {
					if (detailedDiff.leftLength == 0) {
						continue;
					}
					Annotation detailedAnno = new DetailedDiffAnnotation(mode, unifiedDiff);
					Position detailedPos = new Position(unifiedDiff.leftStart + detailedDiff.leftStart,
							detailedDiff.leftLength);
					addOrStage.accept(detailedAnno, detailedPos);
				}
				diffByAnno.put(myAnnotation, unifiedDiff);
				diffByAnno.put(rulerAnnotation, unifiedDiff);
			}
		}
		if (annotationsToAdd != null) {
			((IAnnotationModelExtension) model).replaceAnnotations(new Annotation[] {}, annotationsToAdd);
		}

		UnifiedDiffManager.put(viewer, unifiedDiffs);
		// Remember the file only now that the open succeeded, so a canceled open above
		// does not leave a stale viewer -> file entry behind.
		fileByViewer.put(viewer, file);
		setToolbarActionPresentations(viewer, toolbarActionPresentations);
		addPaintListener(viewer, model, mode);
		addMouseMoveListener(viewer, model);
		if (!unifiedDiffs.isEmpty() && viewer instanceof ISourceViewerExtension6 ext) {
			// Adding the filter indirectly updates code minings; no separate updateCodeMinings() call is needed.
			ext.addCodeMiningFilter(UNIFIED_DIFF_MINING_FILTER);
		} else if (viewer instanceof ISourceViewerExtension5 ext) {
			ext.updateCodeMinings();
		}
		drawToolBarForAllDiffs(viewer, model, additionalActions, mode, toolbarActionPresentations);

		addUndoListener(viewer, leftDocument, model);
		addDocumentListener(viewer, leftDocument, model);
		addAnnoModelChangeListener(viewer, model);

		if (foldContextLines >= 0 && viewer instanceof ProjectionViewer pv) {
			foldUnchangedRegions(pv, leftDocument, unifiedDiffs, mode, foldContextLines);
		}

		if (unifiedDiffs.size() > 0) {
			runAfterRepaintFinished(viewer.getTextWidget(), () -> {
				// The diff can be accepted or dismissed before its first paint. In
				// that case the deferred selection must not access the now-empty list.
				if (unifiedDiffs.isEmpty()) {
					return;
				}
				Annotation firstAnno = getFirstAnnotationForUnifiedDiff(model, unifiedDiffs.get(0));
				if (firstAnno == null) {
					return;
				}
				selectAndRevealAnno(viewer, model, firstAnno);
			});
		}
		return Status.OK_STATUS;
	}

	private static AnnotationTypeAndText createRulerAnnotationTypeAndText(UnifiedDiffMode mode,
			UnifiedDiff unifiedDiff) {
		DiffKind kind = diffKind(mode, unifiedDiff);
		String annoType = kind == DiffKind.DELETION ? DELETION_RULER_ANNO_TYPE : ADDITION_RULER_ANNO_TYPE;
		String text = createAnnotationText(mode, unifiedDiff, kind);
		return new AnnotationTypeAndText(annoType, text);
	}

	/**
	 * Marker for the projection annotations added to collapse unchanged regions so
	 * they can be told apart from the editor's own (e.g. structural) folds.
	 */
	private static final class UnifiedDiffFoldAnnotation extends ProjectionAnnotation {
		UnifiedDiffFoldAnnotation() {
			super(true); // initially collapsed
		}
	}

	/**
	 * Collapses the unchanged regions between the displayed diffs, keeping
	 * {@code contextLines} visible next to each change. Reuses the editor's
	 * projection (folding) model, so this is a no-op when folding is disabled for
	 * the editor. Folds of the editor that a collapsed region would swallow are
	 * taken out of the model until that region is expanded again.
	 */
	public static void foldUnchangedRegions(ProjectionViewer viewer, IDocument document,
			List<UnifiedDiff> unifiedDiffs, UnifiedDiffMode mode, int contextLines) {
		ProjectionAnnotationModel projectionModel = viewer.getProjectionAnnotationModel();
		if (projectionModel == null) {
			return;
		}
		Map<ProjectionAnnotation, Position> foldsToAdd = new HashMap<>();
		for (Position region : unchangedFoldRegions(document, unifiedDiffs, mode, contextLines)) {
			foldsToAdd.put(new UnifiedDiffFoldAnnotation(), region);
		}
		if (!foldsToAdd.isEmpty()) {
			addFoldChangeListener(viewer);
			projectionModel.replaceAnnotations(null, foldsToAdd);
			syncShadowedEditorFolds(viewer);
		}
	}

	/**
	 * Returns the regions to collapse: the unchanged gaps before, between and after
	 * the given diffs, each shortened by {@code contextLines} towards a neighboring
	 * change. A gap that would not hide a line below its caption is left out.
	 */
	public static List<Position> unchangedFoldRegions(IDocument document, List<UnifiedDiff> unifiedDiffs, UnifiedDiffMode mode,
			int contextLines) {
		if (unifiedDiffs.isEmpty()) {
			return List.of();
		}
		// At least one context line so that the expander code mining and the code
		// minings anchored to the first line after a change never share a line.
		int context = Math.max(1, contextLines);
		int lineCount = document.getNumberOfLines();
		// The gaps are walked front to back, so the diffs have to be in document order
		// rather than in whatever order the caller collected them.
		List<UnifiedDiff> diffs = new ArrayList<>(unifiedDiffs);
		diffs.sort(Comparator.comparingInt(diff -> diff.leftStart));
		List<Position> regions = new ArrayList<>();
		try {
			// The unchanged regions are the gaps in the document before, between and
			// after the displayed diffs.
			int gapStart = 0; // first line of the current unchanged gap
			for (int i = 0; i <= diffs.size(); i++) {
				boolean atStart = i == 0;
				boolean atEnd = i == diffs.size();
				int gapEnd = atEnd ? lineCount : document.getLineOfOffset(diffs.get(i).leftStart); // exclusive
				// Keep context lines next to an adjacent change; none is reserved at the
				// file start or end because there is no neighboring change there. The first
				// folded line stays visible as the fold's caption.
				int foldFirst = gapStart + (atStart ? 0 : context);
				// A region reaching the end of the document stops above the line that
				// carries its expander.
				int foldEnd = atEnd ? expanderLine(document) : gapEnd - context; // exclusive
				if (foldEnd - foldFirst >= 2) { // at least one line is hidden below the caption
					int offset = document.getLineOffset(foldFirst);
					int end = foldEnd < lineCount ? document.getLineOffset(foldEnd) : document.getLength();
					// A file ending in a line delimiter has an empty last line that the
					// region would reach without covering it, which leaves a fold that the
					// expander code mining does not count and therefore cannot expand.
					if (end > offset && document.getLineOfOffset(end - 1) > foldFirst) {
						regions.add(new Position(offset, end - offset));
					}
				}
				if (!atEnd) {
					UnifiedDiff diff = diffs.get(i);
					// The displayed range has the same length as the diff annotation: in
					// replace mode the document already contains the right content.
					int length = UnifiedDiffMode.REPLACE_MODE.equals(mode) ? diff.rightLength : diff.leftLength;
					int lastOffset = length > 0 ? diff.leftStart + length - 1 : diff.leftStart;
					gapStart = Math.max(gapStart,
							document.getLineOfOffset(Math.min(lastOffset, document.getLength())) + 1);
				}
			}
		} catch (BadLocationException e) {
			error(e);
			return List.of();
		}
		return regions;
	}

	/**
	 * The line that carries the expander of a fold reaching the end of the
	 * document. A line header code mining is drawn above its own line, so that line
	 * has to stay outside the fold. A document ending in a line delimiter has an
	 * empty last line, and an annotation there is never redrawn because it has
	 * neither a character nor a delimiter to repaint, so the line before it is used.
	 */
	private static int expanderLine(IDocument document) throws BadLocationException {
		int last = document.getNumberOfLines() - 1;
		if (last > 0 && document.getLineLength(last) == 0) {
			return last - 1;
		}
		return last;
	}

	/**
	 * Removes the unchanged-region folds previously added by
	 * {@link #foldUnchangedRegions}, leaving the editor's own folds untouched.
	 */
	private static void removeFoldAnnotations(ProjectionViewer viewer) {
		ProjectionAnnotationModel projectionModel = viewer.getProjectionAnnotationModel();
		if (projectionModel == null) {
			return;
		}
		StyledText tw = viewer.getTextWidget();
		if (tw != null && !tw.isDisposed()) {
			var listener = (IAnnotationModelListener) tw.getData(UNIFIED_DIFF_FOLD_LISTENER_KEY);
			if (listener != null) {
				tw.setData(UNIFIED_DIFF_FOLD_LISTENER_KEY, null);
				projectionModel.removeAnnotationModelListener(listener);
			}
		}
		List<Annotation> toRemove = new ArrayList<>();
		for (Iterator<Annotation> it = projectionModel.getAnnotationIterator(); it.hasNext();) {
			Annotation annotation = it.next();
			if (annotation instanceof UnifiedDiffFoldAnnotation) {
				toRemove.add(annotation);
			}
		}
		if (!toRemove.isEmpty()) {
			projectionModel.replaceAnnotations(toRemove.toArray(new Annotation[0]), null);
		}
		// nothing is collapsed any more, so every fold of the editor is usable again
		syncShadowedEditorFolds(viewer);
		if (!toRemove.isEmpty() && viewer instanceof ISourceViewerExtension5 ext) {
			// the listener is already gone, so nothing else drops the expander minings
			// of the regions just removed
			ext.updateCodeMinings();
		}
	}

	/**
	 * Whether a fold starting at the given position is swallowed by one of the
	 * collapsed regions. The folding ruler paints such a fold on the first line of
	 * it that is still visible but toggles it by its start line, so its indicator
	 * either sits on a foreign line where clicking it does nothing, or shares the
	 * caption line of the collapsed region and competes with it.
	 */
	public static boolean isShadowedByCollapsedRegion(Position fold, Collection<Position> collapsedRegions) {
		for (Position region : collapsedRegions) {
			if (region.getOffset() <= fold.getOffset() && fold.getOffset() < region.getOffset() + region.getLength()) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Takes the editor's own folds that a collapsed unchanged region swallowed out
	 * of the projection model and puts back those that became usable again, so that
	 * the folding ruler only ever offers indicators that do something.
	 */
	private static void syncShadowedEditorFolds(ProjectionViewer viewer) {
		ProjectionAnnotationModel projectionModel = viewer.getProjectionAnnotationModel();
		StyledText tw = viewer.getTextWidget();
		if (projectionModel == null || tw == null || tw.isDisposed()) {
			return;
		}
		IDocument document = viewer.getDocument();
		if (document == null) {
			return;
		}
		long stamp = modificationStamp(document);
		Collection<Position> collapsed = getCollapsedFoldRegions(viewer).values();
		Map<Annotation, ShadowedFold> shadowed = getShadowedEditorFolds(tw);
		Set<Integer> presentStarts = new HashSet<>();
		List<Annotation> toHide = new ArrayList<>();
		for (Iterator<Annotation> it = projectionModel.getAnnotationIterator(); it.hasNext();) {
			Annotation annotation = it.next();
			if (annotation instanceof UnifiedDiffFoldAnnotation || !(annotation instanceof ProjectionAnnotation fold)) {
				continue;
			}
			Position position = projectionModel.getPosition(annotation);
			if (position == null || position.isDeleted()) {
				continue;
			}
			presentStarts.add(Integer.valueOf(position.getOffset()));
			// a collapsed fold hides itself entirely, so it has no indicator that could
			// end up on a foreign line and taking it out would show its content again
			if (!fold.isCollapsed() && isShadowedByCollapsedRegion(position, collapsed)) {
				toHide.add(annotation);
				shadowed.put(annotation, new ShadowedFold(position, stamp));
			}
		}
		Map<Annotation, Position> toRestore = new HashMap<>();
		for (Iterator<Map.Entry<Annotation, ShadowedFold>> it = shadowed.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Annotation, ShadowedFold> entry = it.next();
			ShadowedFold fold = entry.getValue();
			if (isShadowedByCollapsedRegion(fold.position(), collapsed)) {
				continue;
			}
			it.remove();
			// out of the model the position no longer follows the document, so it only
			// still describes the fold as long as nothing was edited; a fold the editor
			// recreated in the meantime already occupies the indicator line
			if (fold.modificationStamp() != stamp || fold.position().isDeleted()
					|| presentStarts.contains(Integer.valueOf(fold.position().getOffset()))) {
				continue;
			}
			toRestore.put(entry.getKey(), fold.position());
		}
		if (!toHide.isEmpty() || !toRestore.isEmpty()) {
			projectionModel.replaceAnnotations(toHide.toArray(new Annotation[0]), toRestore);
		}
	}

	/** A fold of the editor taken out of the projection model, as it was then. */
	private record ShadowedFold(Position position, long modificationStamp) {
	}

	private static long modificationStamp(IDocument document) {
		return document instanceof IDocumentExtension4 ext ? ext.getModificationStamp()
				: IDocumentExtension4.UNKNOWN_MODIFICATION_STAMP;
	}

	@SuppressWarnings("unchecked")
	private static Map<Annotation, ShadowedFold> getShadowedEditorFolds(StyledText tw) {
		Map<Annotation, ShadowedFold> folds = (Map<Annotation, ShadowedFold>) tw
				.getData(UNIFIED_DIFF_SHADOWED_FOLDS_KEY);
		if (folds == null) {
			folds = new HashMap<>();
			tw.setData(UNIFIED_DIFF_SHADOWED_FOLDS_KEY, folds);
		}
		return folds;
	}

	/**
	 * Returns the currently collapsed unchanged-region folds of the given viewer
	 * with their positions.
	 */
	static Map<Annotation, Position> getCollapsedFoldRegions(ITextViewer viewer) {
		return foldRegions(viewer, true);
	}

	/**
	 * Returns the unchanged-region folds of the given viewer with their positions,
	 * whether they are collapsed or expanded. An expanded one is still a region the
	 * user can hide again.
	 */
	static Map<Annotation, Position> getFoldRegions(ITextViewer viewer) {
		return foldRegions(viewer, false);
	}

	private static Map<Annotation, Position> foldRegions(ITextViewer viewer, boolean collapsedOnly) {
		Map<Annotation, Position> result = new HashMap<>();
		if (viewer instanceof ProjectionViewer pv) {
			ProjectionAnnotationModel projectionModel = pv.getProjectionAnnotationModel();
			if (projectionModel != null) {
				for (Iterator<Annotation> it = projectionModel.getAnnotationIterator(); it.hasNext();) {
					Annotation annotation = it.next();
					if (annotation instanceof UnifiedDiffFoldAnnotation fold
							&& (fold.isCollapsed() || !collapsedOnly)) {
						Position position = projectionModel.getPosition(annotation);
						if (position != null && !position.isDeleted()) {
							result.put(annotation, position);
						}
					}
				}
			}
		}
		return result;
	}

	/**
	 * Expands the given unchanged-region fold in the given viewer.
	 */
	static void expandFoldRegion(ITextViewer viewer, Annotation annotation) {
		if (viewer instanceof ProjectionViewer pv) {
			ProjectionAnnotationModel projectionModel = pv.getProjectionAnnotationModel();
			if (projectionModel != null) {
				projectionModel.expand(annotation);
			}
		}
	}

	/**
	 * Collapses the given unchanged-region fold in the given viewer again.
	 */
	static void collapseFoldRegion(ITextViewer viewer, Annotation annotation) {
		if (viewer instanceof ProjectionViewer pv) {
			ProjectionAnnotationModel projectionModel = pv.getProjectionAnnotationModel();
			if (projectionModel != null) {
				projectionModel.collapse(annotation);
			}
		}
	}

	/**
	 * Refreshes the code minings when unchanged-region folds are expanded or
	 * collapsed, so their inline expanders appear and disappear accordingly.
	 */
	private static void addFoldChangeListener(ProjectionViewer viewer) {
		StyledText tw = viewer.getTextWidget();
		ProjectionAnnotationModel projectionModel = viewer.getProjectionAnnotationModel();
		if (tw == null || tw.isDisposed() || projectionModel == null
				|| tw.getData(UNIFIED_DIFF_FOLD_LISTENER_KEY) != null) {
			return;
		}
		IAnnotationModelListener listener = new FoldChangeListener(viewer);
		tw.setData(UNIFIED_DIFF_FOLD_LISTENER_KEY, listener);
		projectionModel.addAnnotationModelListener(listener);
	}

	private static final class FoldChangeListener
			implements IAnnotationModelListener, IAnnotationModelListenerExtension {

		private final ProjectionViewer viewer;

		FoldChangeListener(ProjectionViewer viewer) {
			this.viewer = viewer;
		}

		@Override
		public void modelChanged(AnnotationModelEvent event) {
			// folds the editor contributes later, such as after a reconcile, have to be
			// checked against the collapsed regions as well
			if (!event.isWorldChange() && !concernsFolds(event, ProjectionAnnotation.class)) {
				return;
			}
			StyledText tw = viewer.getTextWidget();
			if (tw == null || tw.isDisposed()) {
				return;
			}
			boolean ownFolds = event.isWorldChange() || concernsFolds(event, UnifiedDiffFoldAnnotation.class);
			// the model is in the middle of a change and may even notify from its own
			// thread, so do the rest once that change is through and on the UI thread
			tw.getDisplay().asyncExec(() -> {
				if (tw.isDisposed()) {
					return;
				}
				syncShadowedEditorFolds(viewer);
				if (ownFolds && viewer instanceof ISourceViewerExtension5 ext) {
					ext.updateCodeMinings();
				}
			});
		}

		private static boolean concernsFolds(AnnotationModelEvent event, Class<? extends Annotation> foldType) {
			return concernsFolds(event.getAddedAnnotations(), foldType)
					|| concernsFolds(event.getRemovedAnnotations(), foldType)
					|| concernsFolds(event.getChangedAnnotations(), foldType);
		}

		private static boolean concernsFolds(Annotation[] annotations, Class<? extends Annotation> foldType) {
			if (annotations != null) {
				for (Annotation annotation : annotations) {
					if (foldType.isInstance(annotation)) {
						return true;
					}
				}
			}
			return false;
		}

		@Override
		public void modelChanged(IAnnotationModel model) {
			// handled by the AnnotationModelEvent variant
		}
	}

	static boolean isViewerInPart(IWorkbenchPart part, ITextViewer viewer) {
		if (part == null) {
			return false;
		}
		Control partControl = part.getAdapter(Control.class);
		if (partControl == null) {
			return false;
		}
		StyledText textWidget = viewer.getTextWidget();
		if (textWidget == null || textWidget.isDisposed()) {
			return false;
		}
		// Check if the viewer's text widget is a descendant of the part's control
		Control current = textWidget;
		while (current != null) {
			if (current == partControl) {
				return true;
			}
			current = current.getParent();
		}
		return false;
	}

	static Composite getToolbarCompositeForOneDiff(StyledText tw) {
		if (tw == null) {
			return null;
		}
		var result = (Composite) tw.getData(TOOLBAR_COMPOSITE_FOR_ONE_DIFF_KEY);
		return result;
	}

	private static Composite getToolbarCompositeForAllDiffs(StyledText tw) {
		if (tw == null) {
			return null;
		}
		var result = (Composite) tw.getData(TOOLBAR_COMPOSITE_FOR_ALL_DIFFS_KEY);
		return result;
	}

	private static void addAnnoModelChangeListener(ITextViewer tv, IAnnotationModel model) {
		// ensure not registered multiple times
		var listener = (UnifiedDiffAnnotationmodelListener) tv.getTextWidget()
				.getData(UNIFIED_DIFF_ANNOTATION_MODEL_LISTENER_KEY);
		if (listener != null) {
			return;
		}
		// we need to remove the UnifiedDiffs in the range when the user deletes the
		// ranges manually via keyboard - listen to annotation model changes
		listener = new UnifiedDiffAnnotationmodelListener(tv);
		tv.getTextWidget().setData(UNIFIED_DIFF_ANNOTATION_MODEL_LISTENER_KEY, listener);
		model.addAnnotationModelListener(listener);
	}

	private static final class UnifiedDiffAnnotationmodelListener
			implements IAnnotationModelListener, IAnnotationModelListenerExtension {

		private final ITextViewer tv;

		public UnifiedDiffAnnotationmodelListener(ITextViewer tv) {
			this.tv = tv;
		}

		@Override
		public void modelChanged(AnnotationModelEvent event) {
			Annotation[] annotations = event.getRemovedAnnotations();
			if (annotations == null) {
				return;
			}
			List<ResolvedDiff> removedDiffs = new ArrayList<>();
			for (Annotation annotation : annotations) {
				// Line-header annotations belong to the code-mining framework and are
				// routinely removed and recreated when it reconciles. Only removal of
				// the primary diff annotation means that the user removed the hunk.
				if (annotation instanceof UnifiedDiffAnnotation unifiedDiffAnnotation) {
					Position position = event.getPositionOfRemovedAnnotation(annotation);
					removedDiffs.add(new ResolvedDiff(unifiedDiffAnnotation.getUnifiedDiff(),
							Resolution.MANUALLY_DELETED,
							position == null ? null : new Position(position.offset, position.length), -1));
				}
			}
			if (!removedDiffs.isEmpty()) {
				Display.getDefault().asyncExec(() -> {
					List<ResolvedDiff> resolvedDiffs = new ArrayList<>();
					for (ResolvedDiff removedDiff : removedDiffs) {
						UnifiedDiff diff = removedDiff.diff();
						resolvedDiffs.add(diff.eventPending || diff.eventNotified ? cleanupOnly(diff)
								: prepareEvent(diff, removedDiff.resolution(), removedDiff.position()));
					}
					resolveManually(tv, event.getAnnotationModel(), resolvedDiffs);
				});
			}
		}

		@Override
		public void modelChanged(IAnnotationModel model) {
		}
	}

	/**
	 * Computes the line differences and their token differences with a cancelable
	 * progress monitor, so that a large file does not block the editor silently.
	 */
	private static List<UnifiedDiff> computeDiffsWithProgress(IDocument leftDocument, IDocument rightDocument,
			UnifiedDiffMode mode, TokenComparatorFactory tokenComparatorFactory,
			IgnoreWhitespaceContributorFactory ignoreWhitespaceContributorFactory, ICompareFilter[] compareFilters,
			char leftContributor, char rightContributor, boolean ignoreWhiteSpace)
			throws InterruptedException {
		List<List<UnifiedDiff>> computed = new ArrayList<>(1);
		try {
			PlatformUI.getWorkbench().getProgressService()
					.busyCursorWhile(monitor -> computed.add(computeDiffs(leftDocument, rightDocument, mode,
							tokenComparatorFactory, ignoreWhitespaceContributorFactory, compareFilters, leftContributor,
							rightContributor, ignoreWhiteSpace, monitor)));
		} catch (InvocationTargetException e) {
			error(e);
			return List.of();
		}
		return computed.isEmpty() ? List.of() : computed.get(0);
	}

	private static List<UnifiedDiff> computeDiffs(IDocument leftDocument, IDocument rightDocument, UnifiedDiffMode mode,
			TokenComparatorFactory tokenComparatorFactory,
			IgnoreWhitespaceContributorFactory ignoreWhitespaceContributorFactory, ICompareFilter[] compareFilters,
			char leftContributor, char rightContributor, boolean ignoreWhiteSpace, IProgressMonitor monitor) {
		DocLineComparator left = null, right = null;
		Optional<IIgnoreWhitespaceContributor> lDocIgnonerWhitespaceContributor = Optional.empty();
		Optional<IIgnoreWhitespaceContributor> rDocIgnonreWhitespaceContributor = Optional.empty();
		if (ignoreWhitespaceContributorFactory != null) {
			lDocIgnonerWhitespaceContributor = ignoreWhitespaceContributorFactory.apply(leftDocument);
			left = new DocLineComparator(leftDocument, null, ignoreWhiteSpace, compareFilters, leftContributor,
					lDocIgnonerWhitespaceContributor);
			rDocIgnonreWhitespaceContributor = ignoreWhitespaceContributorFactory.apply(rightDocument);
			right = new DocLineComparator(rightDocument, null, ignoreWhiteSpace, compareFilters, rightContributor,
					rDocIgnonreWhitespaceContributor);
		} else {
			left = new DocLineComparator(leftDocument, null, ignoreWhiteSpace, compareFilters, leftContributor,
					Optional.empty());
			right = new DocLineComparator(rightDocument, null, ignoreWhiteSpace, compareFilters, rightContributor,
					Optional.empty());
		}
		List<UnifiedDiff> unifiedDiffs = new ArrayList<>();
		SubMonitor progress = SubMonitor.convert(monitor, CompareMessages.UnifiedDiff_computing, 100);
		RangeDifference[] rangeDiffs = RangeDifferencer.findDifferences(progress.split(70), left, right);
		// The token diff of every change is computed eagerly, so let the user out of it.
		SubMonitor tokenProgress = progress.split(30).setWorkRemaining(rangeDiffs.length);
		for (RangeDifference rangeDiff : rangeDiffs) {
			tokenProgress.split(1);
			try {
				int leftStart = left.getTokenStart(rangeDiff.leftStart());
				int leftEnd = getTokenEnd(left, rangeDiff.leftStart(), rangeDiff.leftLength());
				String leftDiffSource = leftDocument.get(leftStart, leftEnd - leftStart);

				int rightStart = right.getTokenStart(rangeDiff.rightStart());
				int rightEnd = getTokenEnd(right, rangeDiff.rightStart(), rangeDiff.rightLength());
				String rightDiffSource = rightDocument.get(rightStart, rightEnd - rightStart);

				if (leftDiffSource.length() == 0 && rightDiffSource.length() == 0) {
					continue;
				}
				boolean isWhitespace = false;
				// Indicate whether all contributors are whitespace
				if (ignoreWhiteSpace && leftDiffSource.trim().length() == 0 && rightDiffSource.trim().length() == 0) {
					isWhitespace = true;

					// Check if whitespace can be ignored by the contributor
					if (leftDiffSource.length() > 0 && !lDocIgnonerWhitespaceContributor.isEmpty()) {
						boolean isIgnored = lDocIgnonerWhitespaceContributor.get()
								.isIgnoredWhitespace(rangeDiff.leftStart(), rangeDiff.leftLength());
						isWhitespace = isIgnored;
					}
					if (isWhitespace && rightDiffSource.length() > 0 && !rDocIgnonreWhitespaceContributor.isEmpty()) {
						boolean isIgnored = rDocIgnonreWhitespaceContributor.get()
								.isIgnoredWhitespace(rangeDiff.rightStart(), rangeDiff.rightLength());
						isWhitespace = isIgnored;
					}
				}
				if (isWhitespace) {
					continue;
				}
				int kind = rangeDiff.kind();
				switch (kind) {
				case RangeDifference.NOCHANGE:
					break;
				case RangeDifference.CHANGE:
					// line based fine granular diff via DocumentMerger#simpleTokenDiff
					ITokenComparator l = createTokenComparator(leftDiffSource, tokenComparatorFactory);
					ITokenComparator r = createTokenComparator(rightDiffSource, tokenComparatorFactory);
					RangeDifference[] detailedDiffs = RangeDifferencer.findRanges((IRangeComparator) null, l, r);
					// The token comparator defines what counts as a real difference. When it
					// reports none, the region is treated as equal in every mode: no annotation
					// is shown, and REPLACE_MODE leaves the text as it is rather than rewriting
					// it to a form the comparator considers identical.
					if (!hasDetailedChanges(detailedDiffs)) {
						break;
					}
					var diff = new UnifiedDiff(leftDocument, leftStart, leftEnd, leftDiffSource, rightDocument,
							rightStart, rightEnd, rightDiffSource, unifiedDiffs, mode);
					unifiedDiffs.add(diff);

					for (RangeDifference detailedDiff : detailedDiffs) {
						if (detailedDiff.kind() == RangeDifference.NOCHANGE) {
							continue;
						}
						int detailedLeftStart = l.getTokenStart(detailedDiff.leftStart());
						int detailedLeftEnd = getTokenEnd(l, detailedDiff.leftStart(), detailedDiff.leftLength());
						String detailedLeftDiffSource = leftDiffSource.substring(detailedLeftStart, detailedLeftEnd);

						int detailedRightStart = r.getTokenStart(detailedDiff.rightStart());
						int detailedRightEnd = getTokenEnd(r, detailedDiff.rightStart(), detailedDiff.rightLength());
						String detailedDiffRightDiffSource = rightDiffSource.substring(detailedRightStart,
								detailedRightEnd);
						diff.detailedDiffs.add(new UnifiedDiff(leftDocument, detailedLeftStart, detailedLeftEnd,
								detailedLeftDiffSource, rightDocument, detailedRightStart, detailedRightEnd,
								detailedDiffRightDiffSource, unifiedDiffs, mode));
					}
					break;
				case RangeDifference.CONFLICT:
					break;
				case RangeDifference.LEFT:
					break;
				case RangeDifference.ERROR:
					break;
				case RangeDifference.ANCESTOR:
					break;
				default:
					break;
				}
			} catch (BadLocationException e) {
				error(e);
			}
		}
		return unifiedDiffs;
	}

	private static boolean hasDetailedChanges(RangeDifference[] detailedDiffs) {
		for (RangeDifference detailedDiff : detailedDiffs) {
			if (detailedDiff.kind() != RangeDifference.NOCHANGE) {
				return true;
			}
		}
		return false;
	}

	public static void error(Exception e) {
		Platform.getLog(UnifiedDiffManager.class).error(e.getMessage(), e);
	}

	static record ResolvedDiff(UnifiedDiff diff, Resolution resolution, Position position, int line) {
	}

	static ResolvedDiff prepareEvent(UnifiedDiff diff, Resolution resolution, Position position) {
		diff.eventPending = true;
		Position eventPosition = position == null ? null : new Position(position.offset, position.length);
		int offset = eventPosition != null ? eventPosition.offset : diff.leftStart;
		return new ResolvedDiff(diff, resolution, eventPosition, lineOf(diff.left, offset));
	}

	private static ResolvedDiff cleanupOnly(UnifiedDiff diff) {
		return new ResolvedDiff(diff, null, null, -1);
	}

	static void cancelEvent(ResolvedDiff resolved) {
		if (!resolved.diff().eventNotified) {
			resolved.diff().eventPending = false;
		}
	}

	static void fireEvents(List<ResolvedDiff> resolvedDiffs) {
		for (ResolvedDiff resolved : resolvedDiffs) {
			if (resolved.resolution() != null) {
				fireEvent(resolved.diff(), resolved.resolution(), resolved.position(), resolved.line());
			}
		}
	}

	static void fireAllEvents(List<ResolvedDiff> resolvedDiffs, ToolbarAction action) {
		List<ResolvedDiff> completed = resolvedDiffs.stream().filter(resolved -> resolved.resolution() != null).toList();
		if (completed.isEmpty()) {
			return;
		}
		for (ResolvedDiff resolved : completed) {
			resolved.diff().eventPending = false;
			resolved.diff().eventNotified = true;
		}
		UnifiedDiffEventListener listener = completed.get(0).diff().eventListener;
		if (listener == null) {
			return;
		}
		List<UnifiedDiffHunk> hunks = completed.stream().map(UnifiedDiffManager::hunkOf).toList();
		try {
			listener.unifiedDiffResolved(new UnifiedDiffEvent(action, hunks));
		} catch (RuntimeException e) {
			error(e);
		}
	}

	static void fireEvent(UnifiedDiff diff, Resolution resolution, Position position) {
		fireEvent(diff, resolution, position, -1);
	}

	private static void fireEvent(UnifiedDiff diff, Resolution resolution, Position position, int line) {
		if (diff.eventNotified) {
			return;
		}
		diff.eventPending = false;
		diff.eventNotified = true;
		UnifiedDiffEventListener listener = diff.eventListener;
		if (listener == null) {
			return;
		}
		try {
			listener.unifiedDiffResolved(new UnifiedDiffEvent(null, List.of(hunkOf(diff, resolution, position, line))));
		} catch (RuntimeException e) {
			error(e);
		}
	}

	private static UnifiedDiffHunk hunkOf(ResolvedDiff resolved) {
		return hunkOf(resolved.diff(), resolved.resolution(), resolved.position(), resolved.line());
	}

	private static UnifiedDiffHunk hunkOf(UnifiedDiff diff, Resolution resolution, Position position, int line) {
		int offset = position != null ? position.offset : diff.leftStart;
		int length = position != null ? position.length : diff.leftLength;
		if (line < 1) {
			line = lineOf(diff.left, offset);
		}
		return new UnifiedDiffHunk(resolution, line, offset, length, diff.leftStr, diff.rightStr);
	}

	private static void resolveManually(ITextViewer tv, IAnnotationModel model, List<ResolvedDiff> resolvedDiffs) {
		if (resolvedDiffs.isEmpty()) {
			return;
		}
		StyledText textWidget = tv.getTextWidget();
		Composite toolbarCompositeForOneDiff = getToolbarCompositeForOneDiff(textWidget);
		UnifiedDiff currentToolbarUnifiedDiff = null;
		if (toolbarCompositeForOneDiff != null) {
			Annotation annotation = (Annotation) toolbarCompositeForOneDiff
					.getData(CURRENT_SELECTED_UNIFIED_DIFF_ANNO_KEY);
			currentToolbarUnifiedDiff = getUnifiedDiffForAnno(annotation);
		}
		for (ResolvedDiff resolved : resolvedDiffs) {
			UnifiedDiff diff = resolved.diff();
			if (!diff.container.remove(diff)) {
				continue;
			}
			if (diff == currentToolbarUnifiedDiff) {
				disposeToolbarForOneDiff(toolbarCompositeForOneDiff, tv);
			}
			removeAnnotations(model, getAllAnnotationsForUnifiedDiff(model, diff));
		}
		if (tv instanceof ISourceViewerExtension5 ext) {
			ext.updateCodeMinings();
		}
		if (get(tv) != null && get(tv).isEmpty()) {
			disposeUnifiedDiff(tv, model, textWidget);
		}
		fireEvents(resolvedDiffs);
	}

	private static int lineOf(IDocument document, int offset) {
		try {
			return document.getLineOfOffset(Math.max(0, Math.min(offset, document.getLength()))) + 1;
		} catch (BadLocationException e) {
			error(e);
			return 1;
		}
	}

	static final class UnifiedDiffAnnotation extends Annotation {
		private final UnifiedDiff unifiedDiff;

		public UnifiedDiffAnnotation(UnifiedDiffMode mode, UnifiedDiff unifiedDiff) {
			super(UnifiedDiffMode.REPLACE_MODE.equals(mode) || UnifiedDiffMode.REVERT_MODE.equals(mode)
					? ADDITION_ANNO_TYPE
					: DELETION_ANNO_TYPE, false, null);
			this.unifiedDiff = unifiedDiff;
		}

		public UnifiedDiff getUnifiedDiff() {
			return this.unifiedDiff;
		}
	}

	private record AnnotationTypeAndText(String type, String text) {
	}

	private static final class UnifiedDiffRulerAnnotation extends Annotation {
		private final UnifiedDiff unifiedDiff;

		public UnifiedDiffRulerAnnotation(UnifiedDiff unifiedDiff, AnnotationTypeAndText annotationTypeAndText) {
			super(annotationTypeAndText.type, false, annotationTypeAndText.text);
			this.unifiedDiff = unifiedDiff;
		}

		public UnifiedDiff getUnifiedDiff() {
			return unifiedDiff;
		}
	}

	private static final class DetailedDiffAnnotation extends Annotation {
		private final UnifiedDiff unifiedDiff;

		public DetailedDiffAnnotation(UnifiedDiffMode mode, UnifiedDiff unifiedDiff) {
			super(UnifiedDiffMode.REPLACE_MODE.equals(mode) || UnifiedDiffMode.REVERT_MODE.equals(mode)
					? DETAILED_ADDITION_ANNO_TYPE
					: DETAILED_DELETION_ANNO_TYPE, false, null);
			this.unifiedDiff = unifiedDiff;
		}

		public UnifiedDiff getUnifiedDiff() {
			return this.unifiedDiff;
		}
	}

	private static String createAnnotationText(UnifiedDiffMode mode, UnifiedDiff unifiedDiff, DiffKind kind) {
		IDocument doc = unifiedDiff.left;
		if (doc == null) {
			return kind.text();
		}
		int offset = unifiedDiff.leftStart;
		int length = UnifiedDiffMode.REPLACE_MODE.equals(mode) ? unifiedDiff.rightLength : unifiedDiff.leftLength;
		try {
			int docLength = doc.getLength();
			int startOffset = Math.max(0, Math.min(offset, docLength));
			int startLine = doc.getLineOfOffset(startOffset) + 1;
			int endLine;
			if (length > 0) {
				int endOffset = Math.max(0, Math.min(offset + length - 1, docLength));
				endLine = doc.getLineOfOffset(endOffset) + 1;
			} else {
				endLine = startLine;
			}
			endLine = Math.max(startLine, endLine);
			if (startLine == endLine) {
				return NLS.bind(kind.atLineText(), Integer.valueOf(startLine));
			}
			return NLS.bind(kind.fromLineToLineText(), Integer.valueOf(startLine), Integer.valueOf(endLine));
		} catch (BadLocationException e) {
			error(e);
			return kind.text();
		}
	}

	/**
	 * Classifies a diff as an addition, deletion, or replacement so the ruler tick
	 * gets the matching type, color, and tooltip wording (see
	 * {@link #createRulerAnnotationTypeAndText}). The classification is relative to
	 * the current document and the direction of the mode, not to the color the tick
	 * ends up with: in REPLACE_MODE and REVERT_MODE the current document is on the
	 * left, so an empty right side means the left has extra content and the diff is
	 * an addition; in OVERLAY_MODE the perspective is reversed and the non-empty
	 * right side is the addition.
	 */
	private static DiffKind diffKind(UnifiedDiffMode mode, UnifiedDiff unifiedDiff) {
		boolean leftStringIsEmpty = unifiedDiff.leftStr == null || unifiedDiff.leftStr.trim().isEmpty();
		boolean rightStringIsEmpty = unifiedDiff.rightStr == null || unifiedDiff.rightStr.trim().isEmpty();
		if (!leftStringIsEmpty && !rightStringIsEmpty) {
			return DiffKind.REPLACEMENT;
		}
		boolean addition = UnifiedDiffMode.REPLACE_MODE.equals(mode) || UnifiedDiffMode.REVERT_MODE.equals(mode)
				? rightStringIsEmpty
				: !rightStringIsEmpty;
		return addition ? DiffKind.ADDITION : DiffKind.DELETION;
	}

	private enum DiffKind {
		ADDITION(CompareMessages.UnifiedDiff_addition, CompareMessages.UnifiedDiff_additionAtLine,
				CompareMessages.UnifiedDiff_additionFromLineToLine),
		DELETION(CompareMessages.UnifiedDiff_deletion, CompareMessages.UnifiedDiff_deletionAtLine,
				CompareMessages.UnifiedDiff_deletionFromLineToLine),
		REPLACEMENT(CompareMessages.UnifiedDiff_replacement, CompareMessages.UnifiedDiff_replacementAtLine,
				CompareMessages.UnifiedDiff_replacementFromLineToLine);

		private final String text;
		private final String atLineText;
		private final String fromLineToLineText;

		DiffKind(String text, String atLineText, String fromLineToLineText) {
			this.text = text;
			this.atLineText = atLineText;
			this.fromLineToLineText = fromLineToLineText;
		}

		String text() {
			return text;
		}

		String atLineText() {
			return atLineText;
		}

		String fromLineToLineText() {
			return fromLineToLineText;
		}
	}

	private static void drawToolBarForAllDiffs(ITextViewer tv, IAnnotationModel model, List<Action> additionalActions,
			UnifiedDiffMode mode, ToolbarActionPresentations presentations) {
		StyledText tw = tv.getTextWidget();
		var tm = new ToolBarManager(SWT.FLAT | SWT.HORIZONTAL | SWT.RIGHT);
		if (UnifiedDiffMode.OVERLAY_MODE.equals(mode) || UnifiedDiffMode.OVERLAY_READ_ONLY_MODE.equals(mode)) {
			List<UnifiedDiff> diffs = get(tv);
			if (!isReadOnly(diffs)) {
				var acceptAll = new AcceptAllRunnable(tv, model);
				addToolbarAction(tm, presentations.text(ToolbarAction.ACCEPT_ALL, acceptAll.getLabel()),
						presentations.image(ToolbarAction.ACCEPT_ALL, AcceptAllRunnable.getImageDescriptor()),
						ACCEPT_ALL_DIFFS_COMMAND_ID, acceptAll);
			}
			var hideAll = new HideAllDiffsRunnable(tv, model);
			addToolbarAction(tm, presentations.text(ToolbarAction.HIDE_ALL, hideAll.getLabel()),
					presentations.image(ToolbarAction.HIDE_ALL, hideAll.getImageDescriptor()),
					HideAllDiffsRunnable.COMMAND_ID, hideAll);
		} else if (UnifiedDiffMode.REVERT_MODE.equals(mode)) {
			var revertAll = new AcceptAllRunnable(tv, model, ToolbarAction.REVERT_ALL);
			addToolbarAction(tm, presentations.text(ToolbarAction.REVERT_ALL, CompareMessages.UnifiedDiff_revert),
					presentations.image(ToolbarAction.REVERT_ALL, AcceptAllRunnable.getUndoImageDescriptor()),
					ACCEPT_ALL_DIFFS_COMMAND_ID, revertAll);
			var hideAll = new HideAllDiffsRunnable(tv, model);
			addToolbarAction(tm, presentations.text(ToolbarAction.HIDE_ALL, hideAll.getLabel()),
					presentations.image(ToolbarAction.HIDE_ALL, hideAll.getImageDescriptor()),
					HideAllDiffsRunnable.COMMAND_ID, hideAll);
		} else {
			var keepAll = new KeepAllRunnable(tv, model);
			addToolbarAction(tm, presentations.text(ToolbarAction.KEEP_ALL, keepAll.getLabel()),
					presentations.image(ToolbarAction.KEEP_ALL, null), keepAll);
			var undoAll = new UndoAllRunnable(tv, model);
			addToolbarAction(tm, presentations.text(ToolbarAction.UNDO_ALL, undoAll.getLabel()),
					presentations.image(ToolbarAction.UNDO_ALL, null), undoAll);
		}

		var previous = new PreviousRunnable(tv, model, tm);
		addToolbarAction(tm, presentations.text(ToolbarAction.PREVIOUS, previous.getLabel()),
				presentations.image(ToolbarAction.PREVIOUS, previous.getImageDescriptor()),
				ActionFactory.PREVIOUS.getCommandId(), previous);
		var next = new NextRunnable(tv, model, tm);
		addToolbarAction(tm, presentations.text(ToolbarAction.NEXT, next.getLabel()),
				presentations.image(ToolbarAction.NEXT, next.getImageDescriptor()),
				ActionFactory.NEXT.getCommandId(), next);
		if (additionalActions != null) {
			for (var additionalAction : additionalActions) {
				addToolbarAction(tm, additionalAction);
			}
		}
		if (tm.isEmpty()) {
			return;
		}
		var toolbarCompositeForAllDiffs = getToolbarCompositeForAllDiffs(tv.getTextWidget());
		if (toolbarCompositeForAllDiffs != null && !toolbarCompositeForAllDiffs.isDisposed()) {
			disposeToolbarForAllDiffs(toolbarCompositeForAllDiffs, tv);
		}

		Composite composite = new Composite(tw.getParent(), SWT.NONE);
		GridDataFactory.fillDefaults().grab(true, true).align(GridData.FILL, GridData.FILL).applyTo(composite);
		GridLayoutFactory.fillDefaults().numColumns(2).equalWidth(false).margins(2, 2).spacing(2, 0).applyTo(composite);
		ToolBar fToolBar = tm.createControl(composite);
		composite.pack();

		var setLocationRunnable = (Runnable) () -> {
			Rectangle clientArea = tw.getClientArea();
			Point toolbarSize = fToolBar.getSize();
			// Center horizontally at the bottom of the text widget
			int x = clientArea.x + (clientArea.width - toolbarSize.x) / 2;
			int y = clientArea.y + clientArea.height - toolbarSize.y;
			composite.setLocation(x, y);
		};
		composite.moveAbove(null);
		setLocationRunnable.run();
		composite.setVisible(true);
		tw.setData(TOOLBAR_COMPOSITE_FOR_ALL_DIFFS_KEY, composite);

		tw.addControlListener(new ControlListener() {

			@Override
			public void controlResized(ControlEvent e) {
				if (fToolBar == null || fToolBar.isDisposed()) {
					tw.removeControlListener(this);
					return;
				}
				setLocationRunnable.run();
			}

			@Override
			public void controlMoved(ControlEvent e) {
			}
		});

		Stream<ToolbarDisposeListenerForOneAndAllDiffs> stream = tw.getTypedListeners(SWT.Dispose,
				ToolbarDisposeListenerForOneAndAllDiffs.class);
		if (stream == null || stream.count() == 0) {
			tw.addDisposeListener(new ToolbarDisposeListenerForOneAndAllDiffs(tv, model));
		}
	}

	private static void clearAll(ITextViewer tv, IAnnotationModel model) {
		List<UnifiedDiff> diffs1 = get(tv);
		if (diffs1 == null) {
			return;
		}
		StyledText tw = tv.getTextWidget();
		unregisterCommandHandlers(tw);
		removeAnnotationModelListener(model, tw);
		for (UnifiedDiff diff : diffs1) {
			for (Annotation annotation : getAllAnnotationsForUnifiedDiff(model, diff)) {
				// the code mining annotation belongs to the framework, which drops it
				// once the provider stops returning its mining; taken out here, the
				// framework keeps it as attached and never puts a mining back there
				if (!(annotation instanceof AbstractInlinedAnnotation)) {
					model.removeAnnotation(annotation);
				}
			}
		}
		diffs1.clear();
		if (tv instanceof ISourceViewerExtension6 ext) {
			// Removing the filter indirectly updates code minings; no separate updateCodeMinings() call is needed.
			ext.removeCodeMiningFilter(UNIFIED_DIFF_MINING_FILTER);
		} else if (tv instanceof ISourceViewerExtension5 ext) {
			ext.updateCodeMinings();
		}
	}

	static void uncheckToolbarActionItems(ToolBarManager tm) {
		if (tm == null) {
			return;
		}
		IContributionItem[] items = tm.getItems();
		if (items == null) {
			return;
		}
		for (IContributionItem item : items) {
			if (item instanceof ActionContributionItem actionItem) {
				IAction action = actionItem.getAction();
				if (action == null) {
					continue;
				}
				action.setChecked(false);
			}
		}
	}

	public static boolean isOverlay(List<UnifiedDiff> diffs) {
		if (diffs != null && diffs.size() > 0) {
			return diffs.get(0).mode.equals(UnifiedDiffMode.OVERLAY_MODE)
					|| diffs.get(0).mode.equals(UnifiedDiffMode.OVERLAY_READ_ONLY_MODE);
		}
		return false;
	}

	public static boolean isRevert(List<UnifiedDiff> diffs) {
		if (diffs != null && diffs.size() > 0) {
			return diffs.get(0).mode.equals(UnifiedDiffMode.REVERT_MODE);
		}
		return false;
	}

	public static boolean isReadOnly(List<UnifiedDiff> diffs) {
		if (diffs != null && diffs.size() > 0) {
			return diffs.get(0).mode.equals(UnifiedDiffMode.OVERLAY_READ_ONLY_MODE);
		}
		return false;
	}

	private static void applyDiffRightStr(ITextViewer tv, IAnnotationModel model) {
		UnifiedDiff diff = resolveCurrentDiff(tv, model);
		if (diff == null) {
			return;
		}
		if (!validateEdit(tv)) {
			return;
		}
		applyDiffRightStr(tv, model, diff);
	}

	/**
	 * Resolves the diff the per-diff actions ("Accept Current Diff") operate on.
	 * Prefers the diff whose toolbar is currently open (mouse hover), and falls
	 * back to the diff at the caret so the keyboard shortcut works without a
	 * toolbar being shown.
	 */
	private static UnifiedDiff resolveCurrentDiff(ITextViewer tv, IAnnotationModel model) {
		Composite toolbarCompositeForOneDiff = getToolbarCompositeForOneDiff(tv.getTextWidget());
		if (toolbarCompositeForOneDiff != null) {
			var anno = (Annotation) toolbarCompositeForOneDiff.getData(CURRENT_SELECTED_UNIFIED_DIFF_ANNO_KEY);
			UnifiedDiff diff = getUnifiedDiffForAnno(anno);
			if (diff != null) {
				return diff;
			}
		}
		return diffAtCaret(tv, model);
	}

	/**
	 * The diff enclosing the caret, or the next diff after it, so that keyboard
	 * acceptance targets the same diff the user navigated to with Next/Previous.
	 */
	private static UnifiedDiff diffAtCaret(ITextViewer tv, IAnnotationModel model) {
		List<UnifiedDiff> diffs = get(tv);
		if (diffs == null || diffs.isEmpty()) {
			return null;
		}
		if (!(tv.getSelectionProvider().getSelection() instanceof ITextSelection sel)) {
			return null;
		}
		int offset = sel.getOffset();
		UnifiedDiff following = null;
		for (UnifiedDiff diff : diffs) {
			List<Annotation> annos = getAllAnnotationsForUnifiedDiff(model, diff);
			Annotation min = getMinPositionAnno(model, annos);
			if (min == null) {
				continue;
			}
			Position pos = model.getPosition(min);
			if (pos == null) {
				continue;
			}
			if (offset >= pos.offset && offset <= pos.offset + pos.length) {
				return diff;
			}
			if (pos.offset > offset && following == null) {
				following = diff;
			}
		}
		return following != null ? following : diffs.get(0);
	}

	private static void applyDiffRightStr(ITextViewer tv, IAnnotationModel model, UnifiedDiff diff) {
		StyledText tw = tv.getTextWidget();
		List<Annotation> annos = getAllAnnotationsForUnifiedDiff(model, diff);
		List<Position> positions = new ArrayList<>();
		List<String> replaceStrings = new ArrayList<>();
		List<ResolvedDiff> resolvedDiffs = new ArrayList<>();
		for (var lanno : annos) {
			if (lanno instanceof UnifiedDiffAnnotation) {
				Position pos = model.getPosition(lanno);
				resolvedDiffs.add(prepareEvent(diff, Resolution.ACCEPTED, pos));
				positions.add(pos);
				replaceStrings.add(diff.rightStr);
			}
		}
		// The painter must see deleted headers when it clears their reserved height.
		removeAnnotations(model, annos);
		if (tv instanceof ISourceViewerExtension5 ext) {
			ext.updateCodeMinings();
		}
		// we have to insert with delay because otherwise the line header code minings
		// cannot be deleted
		runAfterRepaintFinished(tw, () -> {
			List<ResolvedDiff> completed = new ArrayList<>();
			boolean replaced = false;
			for (int i = positions.size() - 1; i >= 0; i--) {
				Position pos = positions.get(i);
				String replaceStr = replaceStrings.get(i);
				try {
					tv.getDocument().replace(pos.offset, pos.length, replaceStr);
					completed.add(resolvedDiffs.get(i));
					replaced = true;
				} catch (BadLocationException e) {
					cancelEvent(resolvedDiffs.get(i));
					error(e);
				}
			}
			if (replaced && tv instanceof ISourceViewerExtension5 ext) {
				ext.updateCodeMinings();
			}
			fireEvents(completed);
		});
	}

	/**
	 * Dismisses the current diff (navigates to the next one or disposes everything
	 * when it is the last one). Used by the "Hide Diff" (overlay/revert) and "Keep"
	 * (replace) toolbar actions.
	 */
	private static void dismissCurrentDiff(ITextViewer tv, IAnnotationModel model) {
		UnifiedDiffCodeMiningProvider.closeOverlay(tv);
		StyledText tw = tv.getTextWidget();
		UnifiedDiff diff = resolveCurrentDiff(tv, model);
		if (diff == null) {
			return;
		}
		Composite toolbarCompositeForOneDiff = getToolbarCompositeForOneDiff(tw);
		int idx = diff.container.indexOf(diff);
		if (idx < 0) {
			throw new IllegalStateException("UnifiedDiff not found in container"); //$NON-NLS-1$
		}
		idx++;
		if (idx >= diff.container.size()) {
			idx = 0;
		}
		UnifiedDiff next = diff.container.get(idx);
		if (next == diff) {
			disposeUnifiedDiff(tv, model, tw);
		} else {
			List<Annotation> nextAnnos = getAllAnnotationsForUnifiedDiff(model, next);
			if (nextAnnos.size() > 0) {
				disposeToolbarForOneDiff(toolbarCompositeForOneDiff, tv);
				Position pos = getMinPosition(model, nextAnnos);
				tv.revealRange(pos.offset, pos.length);
				tv.setSelectedRange(pos.offset, 0);
				// we can update the toolbar location after the line header code minings are
				// removed
				runAfterRepaintFinished(tw, () -> setToolbarLocationForOneDiff(tv, model, nextAnnos.get(0)));
			}
		}
		diff.container.remove(diff);
		List<Annotation> annotations = getAllAnnotationsForUnifiedDiff(model, diff);
		Position position = null;
		for (Annotation annotation : annotations) {
			if (annotation instanceof UnifiedDiffAnnotation) {
				position = model.getPosition(annotation);
				break;
			}
		}
		ResolvedDiff resolved = prepareEvent(diff,
				UnifiedDiffMode.REPLACE_MODE.equals(diff.mode) ? Resolution.ACCEPTED
						: Resolution.REJECTED,
				position);
		removeAnnotations(model, annotations);
		if (tv instanceof ISourceViewerExtension5 ext) {
			ext.updateCodeMinings();
		}
		fireEvents(List.of(resolved));
	}

	/**
	 * Removes temporary unified-diff annotations after marking them deleted so that
	 * line-header code minings reset their vertical indent.
	 */
	public static void removeAnnotations(IAnnotationModel model, List<? extends Annotation> annotations) {
		for (Annotation annotation : annotations) {
			annotation.markDeleted(true);
			model.removeAnnotation(annotation);
		}
	}

	private static void drawToolbarForOneDiff(ITextViewer tv, IAnnotationModel model) {
		List<UnifiedDiff> diffs = get(tv);
		StyledText tw = tv.getTextWidget();
		ToolbarActionPresentations presentations = toolbarActionPresentations(tv);
		var tm = new ToolBarManager(SWT.FLAT | SWT.HORIZONTAL | SWT.RIGHT);
		if (isOverlay(diffs)) {
			if (!isReadOnly(diffs)) {
				addToolbarAction(tm, presentations.text(ToolbarAction.ACCEPT, CompareMessages.UnifiedDiff_accept),
						presentations.image(ToolbarAction.ACCEPT, AcceptAllRunnable.getImageDescriptor()),
						ACCEPT_CURRENT_DIFF_COMMAND_ID, () -> applyDiffRightStr(tv, model));
			}
			addToolbarAction(tm, presentations.text(ToolbarAction.HIDE, CompareMessages.UnifiedDiff_hideDiff),
					presentations.image(ToolbarAction.HIDE, HideAllDiffsRunnable.getHideDiffImageDescriptor()),
					HIDE_CURRENT_DIFF_COMMAND_ID, () -> dismissCurrentDiff(tv, model));
		} else if (isRevert(diffs)) {
			addToolbarAction(tm, presentations.text(ToolbarAction.REVERT, CompareMessages.UnifiedDiff_revert),
					presentations.image(ToolbarAction.REVERT, AcceptAllRunnable.getUndoImageDescriptor()),
					ACCEPT_CURRENT_DIFF_COMMAND_ID, () -> applyDiffRightStr(tv, model));
			addToolbarAction(tm, presentations.text(ToolbarAction.HIDE, CompareMessages.UnifiedDiff_hideDiff),
					presentations.image(ToolbarAction.HIDE, HideAllDiffsRunnable.getHideDiffImageDescriptor()),
					HIDE_CURRENT_DIFF_COMMAND_ID, () -> dismissCurrentDiff(tv, model));
		} else {
			addToolbarAction(tm, presentations.text(ToolbarAction.KEEP, CompareMessages.UnifiedDiff_keep),
					presentations.image(ToolbarAction.KEEP, null), () -> dismissCurrentDiff(tv, model));
			addToolbarAction(tm, presentations.text(ToolbarAction.UNDO, CompareMessages.UnifiedDiff_undo),
					presentations.image(ToolbarAction.UNDO, null), () -> {
				var fToolbarShellForOneDiff = getToolbarCompositeForOneDiff(tv.getTextWidget());
				if (fToolbarShellForOneDiff == null) {
					return;
				}
				var anno = (Annotation) fToolbarShellForOneDiff.getData(CURRENT_SELECTED_UNIFIED_DIFF_ANNO_KEY);
				UnifiedDiff diff = getUnifiedDiffForAnno(anno);
				int idx = diff.container.indexOf(diff);
				if (idx < 0) {
					return;
				}
				if (!validateEdit(tv)) {
					return;
				}
				idx++;
				if (idx >= diff.container.size()) {
					idx = 0;
				}
				UnifiedDiff next = diff.container.get(idx);
				final Annotation[] nextAnno = new Annotation[] { null };
				if (next == diff) {
					disposeUnifiedDiff(tv, model, tv.getTextWidget());
				} else {
					nextAnno[0] = getFirstAnnotationForUnifiedDiff(model, next);
				}
				diff.container.remove(diff);
				List<Annotation> annos = getAllAnnotationsForUnifiedDiff(model, diff);
				int unifiedDiffAdditionCount = 0;
				for (var lanno : annos) {
					if (lanno instanceof UnifiedDiffAnnotation) {
						unifiedDiffAdditionCount++;
						if (unifiedDiffAdditionCount > 1) {
							throw new IllegalStateException(
									"Multiple UnifiedDiffAdditionAnnotation for one UnifiedDiff found"); //$NON-NLS-1$
						}
						Position pos = model.getPosition(lanno);
						ResolvedDiff resolved = prepareEvent(diff, Resolution.REJECTED, pos);
						// we have to insert with delay because otherwise the line header code minings
						// cannot be deleted
						runAfterRepaintFinished(tw, () -> {
							try {
								tv.getDocument().replace(pos.offset, pos.length, diff.leftStr);
								fireEvents(List.of(resolved));
								if (nextAnno[0] != null) {
									disposeToolbarForOneDiff(fToolbarShellForOneDiff, tv);
									Position pos1 = model.getPosition(nextAnno[0]);
									tv.revealRange(pos1.offset, pos1.length);
									tv.setSelectedRange(pos1.offset, 0);
									setToolbarLocationForOneDiff(tv, model, nextAnno[0]);
								}
							} catch (BadLocationException e) {
								cancelEvent(resolved);
								error(e);
							}
						});
					}
					model.removeAnnotation(lanno);
				}
				if (unifiedDiffAdditionCount == 0) {
					throw new IllegalStateException("No UnifiedDiffAdditionAnnotation for UnifiedDiff found"); //$NON-NLS-1$
				}
				if (tv instanceof ISourceViewerExtension5 ext) {
					ext.updateCodeMinings();
				}
			});
		}
		if (tm.isEmpty()) {
			return;
		}
		var fToolbarShellForOneDiff = getToolbarCompositeForOneDiff(tv.getTextWidget());
		if (fToolbarShellForOneDiff != null && !fToolbarShellForOneDiff.isDisposed()) {
			disposeToolbarForOneDiff(fToolbarShellForOneDiff, tv);
		}

		Composite composite = new Composite(tw.getParent(), SWT.NONE);
		GridDataFactory.fillDefaults().grab(true, true).align(GridData.FILL, GridData.FILL).applyTo(composite);
		GridLayoutFactory.fillDefaults().numColumns(2).equalWidth(false).margins(2, 2).spacing(2, 0).applyTo(composite);
		tm.createControl(composite);
		composite.pack();
		composite.moveAbove(null);
		tw.setData(TOOLBAR_COMPOSITE_FOR_ONE_DIFF_KEY, composite);

		ScrollBar verticalBar = tw.getVerticalBar();
		if (verticalBar != null) {
			Stream<VerticalBarSelectionAdapter> stream = verticalBar.getTypedListeners(SWT.Selection,
					VerticalBarSelectionAdapter.class);
			if (stream == null || stream.count() == 0) {
				verticalBar.addSelectionListener(new VerticalBarSelectionAdapter(tv, model));
			}
		}
		Stream<ToolbarDisposeListenerForOneAndAllDiffs> stream = tw.getTypedListeners(SWT.Dispose,
				ToolbarDisposeListenerForOneAndAllDiffs.class);
		if (stream == null || stream.count() == 0) {
			tw.addDisposeListener(new ToolbarDisposeListenerForOneAndAllDiffs(tv, model));
		}
	}

	private static final class VerticalBarSelectionAdapter extends SelectionAdapter {
		private final IAnnotationModel model;
		private final ITextViewer tv;

		public VerticalBarSelectionAdapter(ITextViewer tv, IAnnotationModel model) {
			this.tv = tv;
			this.model = model;
		}

		@Override
		public void widgetSelected(SelectionEvent e) {
			var fToolbarShellForOneDiff = getToolbarCompositeForOneDiff(tv.getTextWidget());
			if (fToolbarShellForOneDiff == null || fToolbarShellForOneDiff.isDisposed()) {
				return;
			}
			var anno = (Annotation) fToolbarShellForOneDiff.getData(CURRENT_SELECTED_UNIFIED_DIFF_ANNO_KEY);
			if (anno != null) {
				setToolbarLocationForOneDiff(this.tv, this.model, anno);
			}
		}
	}

	private static final class ToolbarDisposeListenerForOneAndAllDiffs implements DisposeListener {

		private final ITextViewer tv;
		private final IAnnotationModel model;

		public ToolbarDisposeListenerForOneAndAllDiffs(ITextViewer tv, IAnnotationModel model) {
			this.tv = tv;
			this.model = model;
		}

		@Override
		public void widgetDisposed(DisposeEvent e) {
			disposeUnifiedDiff(this.tv, this.model, (StyledText) e.getSource());
		}
	}

	private static UnifiedDiff getUnifiedDiffForAnno(Annotation anno) {
		if (anno instanceof DetailedDiffAnnotation da) {
			return da.getUnifiedDiff();
		} else if (anno instanceof UnifiedDiffAnnotation a) {
			return a.getUnifiedDiff();
		} else if (anno instanceof UnifiedDiffRulerAnnotation ra) {
			return ra.getUnifiedDiff();
		} else if (anno instanceof AbstractInlinedAnnotation inlineAnno) {
			List<ICodeMining> minings = inlineAnno.getMinings();
			if (minings.size() == 1 && minings.get(0) instanceof UnifiedDiffLineHeaderCodeMining idlhcm) {
				return idlhcm.getUnifiedDiff();
			}
		}
		return null;
	}

	private static void disposeToolbarForOneDiff(Composite fToolbarCompositeForOneDiff, ITextViewer tv) {
		if (fToolbarCompositeForOneDiff != null) {
			fToolbarCompositeForOneDiff.dispose();
		}
		if (tv == null) {
			return;
		}
		var tw = tv.getTextWidget();
		if (tw == null) {
			return;
		}
		tw.setData(TOOLBAR_COMPOSITE_FOR_ONE_DIFF_KEY, null);
		tw.getTypedListeners(SWT.MouseMove, UnifiedDiffMouseMoveListener.class)
				.forEach(UnifiedDiffMouseMoveListener::resetLastMouseLine);
	}

	private static void disposeToolbarForAllDiffs(Composite toolbarShellForAllDiffs, ITextViewer tv) {
		if (toolbarShellForAllDiffs != null) {
			toolbarShellForAllDiffs.dispose();
		}
		if (tv == null) {
			return;
		}
		var tw = tv.getTextWidget();
		if (tw == null) {
			return;
		}
		tw.setData(TOOLBAR_COMPOSITE_FOR_ALL_DIFFS_KEY, null);
	}

	private static void setToolbarLocationForOneDiff(ITextViewer tv, IAnnotationModel model, Annotation anno) {
		var fToolbarShellForOneDiff = getToolbarCompositeForOneDiff(tv.getTextWidget());
		if (fToolbarShellForOneDiff == null || fToolbarShellForOneDiff.isDisposed()) {
			drawToolbarForOneDiff(tv, model);
			fToolbarShellForOneDiff = getToolbarCompositeForOneDiff(tv.getTextWidget());
			if (fToolbarShellForOneDiff == null) {
				return;
			}
		}
		UnifiedDiff unifiedDiff = getUnifiedDiffForAnno(anno);
		if (unifiedDiff == null) {
			return;
		}
		List<Annotation> all = getAllAnnotationsForUnifiedDiff(model, unifiedDiff);
		if (all.size() == 0) {
			return;
		}
		Position pos = getMinPosition(model, all);
		fToolbarShellForOneDiff.setData(CURRENT_SELECTED_UNIFIED_DIFF_ANNO_KEY, anno);
		StyledText tw = tv.getTextWidget();
		Rectangle clientArea = tw.getClientArea();

		int startOffset = pos.offset;
		if (tv instanceof ProjectionViewer pv) {
			startOffset = pv.modelOffset2WidgetOffset(pos.offset);
			if (startOffset < 0) {
				return; // not visible
			}
		}
		if (startOffset >= tw.getCharCount()) {
			// ensure no out of bounds
			startOffset = tw.getCharCount() - 1;
		}
		Rectangle startBounds = tw.getTextBounds(startOffset, startOffset);
		if (!startBounds.intersects(clientArea)) {
			fToolbarShellForOneDiff.setVisible(false);
			return;
		}
		Rectangle twBounds = tw.getBounds();
		Point verticalBarSize = tw.getVerticalBar().getSize();
		fToolbarShellForOneDiff.setLocation(
				twBounds.x + twBounds.width - fToolbarShellForOneDiff.getBounds().width - verticalBarSize.x,
				startBounds.y);
		fToolbarShellForOneDiff.setVisible(true);
	}

	private static Position getMinPosition(IAnnotationModel model, List<Annotation> all) {
		Position min = null;
		for (Annotation ann : all) {
			Position position = model.getPosition(ann);
			if (min == null) {
				min = position;
			} else if (position.offset < min.offset) {
				min = position;
			}
		}
		return min;
	}

	static Annotation getMinPositionAnno(IAnnotationModel model, List<Annotation> all) {
		Position min = null;
		Annotation result = null;
		for (Annotation ann : all) {
			Position position = model.getPosition(ann);
			if (min == null) {
				min = position;
				result = ann;
			} else if (position.offset < min.offset) {
				min = position;
				result = ann;
			}
		}
		return result;
	}

	private static void addToolbarAction(ToolBarManager tm, String text, ImageDescriptor image, Runnable runnable) {
		addToolbarAction(tm, text, image, null, runnable);
	}

	private static void addToolbarAction(ToolBarManager tm, String text, ImageDescriptor image,
			String actionDefinitionId, Runnable runnable) {
		String tooltip = text;
		Action action = null;
		if (image != null) {
			action = new Action(null, image) { // $NON-NLS-1$
				@Override
				public void run() {
					setChecked(false);
					runnable.run();
				}
			};
		} else {
			action = new Action(text, SWT.PUSH) { // $NON-NLS-1$
				@Override
				public void run() {
					setChecked(false);
					runnable.run();
				}
			};
		}
		action.setToolTipText(tooltip);
		action.setActionDefinitionId(actionDefinitionId);
		var actionItem = new ActionContributionItem(action);
		actionItem.setMode(ActionContributionItem.MODE_FORCE_TEXT);
		tm.add(actionItem);
		tm.add(new Separator());
	}

	private static void addToolbarAction(ToolBarManager tm, Action action) {
		Action a = null;
		if (action.getImageDescriptor() != null) {
			a = new Action(null, action.getImageDescriptor()) {
				@Override
				public void run() {
					setChecked(false);
					action.run();
				}
			};
		} else {
			a = new Action(action.getText(), SWT.PUSH) { // $NON-NLS-1$
				@Override
				public void run() {
					setChecked(false);
					action.run();
				}
			};
		}
		a.setToolTipText(action.getToolTipText());
		a.setActionDefinitionId(action.getActionDefinitionId());
		var actionItem = new ActionContributionItem(a);
		actionItem.setMode(ActionContributionItem.MODE_FORCE_TEXT);
		tm.add(actionItem);
		tm.add(new Separator());
	}

	private static void addMouseMoveListener(ITextViewer tv, IAnnotationModel model) {
		StyledText textWidget = tv.getTextWidget();
		Stream<UnifiedDiffMouseMoveListener> stream = textWidget.getTypedListeners(SWT.MouseMove,
				UnifiedDiffMouseMoveListener.class);
		if (stream != null && stream.count() > 0) {
			return;
		}
		textWidget.addMouseMoveListener(new UnifiedDiffMouseMoveListener(model, tv));
	}

	private static final class UnifiedDiffMouseMoveListener implements MouseMoveListener {
		private final IAnnotationModel model;
		private final ITextViewer tv;
		private final StyledText textWidget;
		private int lastMouseLine = -1;

		public UnifiedDiffMouseMoveListener(IAnnotationModel model, ITextViewer tv) {
			this.model = model;
			this.tv = tv;
			this.textWidget = tv.getTextWidget();
		}

		private void resetLastMouseLine() {
			this.lastMouseLine = -1;
		}

		@Override
		public void mouseMove(MouseEvent e) {
			if (e.y > this.textWidget.getLinePixel(this.textWidget.getLineCount())) {
				return;
			}
			int mouseLine = this.textWidget.getLineIndex(e.y);
			if (mouseLine == this.lastMouseLine) {
				return;
			}
			this.lastMouseLine = mouseLine;
			Iterator<Annotation> it = annotationIteratorForLine(mouseLine);
			while (it.hasNext()) {
				Annotation anno = getUnifiedDiffAnnotationFromIterator(it);
				if (anno == null) {
					continue;
				}
				Position pos = this.model.getPosition(anno);
				if (pos == null) {
					continue;
				}
				int startOffset = pos.offset;
				if (tv instanceof ProjectionViewer pv) {
					startOffset = pv.modelOffset2WidgetOffset(pos.offset);
					if (startOffset < 0) {
						continue;
					}
				}
				int endOffset = startOffset + pos.length;
				try {
					int startLine = this.textWidget.getLineAtOffset(startOffset);
					int endLine = this.textWidget.getLineAtOffset(Math.max(startOffset, endOffset - 1));
					if (mouseLine >= startLine && mouseLine <= endLine) {
						setToolbarLocationForOneDiff(this.tv, this.model, anno);
						return;
					}
				} catch (IllegalArgumentException ex) { // NOPMD silently ignored
				}
			}
		}

		private Iterator<Annotation> annotationIteratorForLine(int widgetLine) {
			if (this.model instanceof IAnnotationModelExtension2 ext) {
				try {
					int widgetStart = this.textWidget.getOffsetAtLine(widgetLine);
					int widgetEnd = widgetLine + 1 < this.textWidget.getLineCount()
							? this.textWidget.getOffsetAtLine(widgetLine + 1)
							: this.textWidget.getCharCount();
					int modelStart = widgetStart;
					int modelEnd = widgetEnd;
					if (tv instanceof ProjectionViewer pv) {
						modelStart = pv.widgetOffset2ModelOffset(widgetStart);
						modelEnd = pv.widgetOffset2ModelOffset(widgetEnd);
					}
					if (modelStart >= 0 && modelEnd >= modelStart) {
						return ext.getAnnotationIterator(modelStart, modelEnd - modelStart, true, true);
					}
				} catch (IllegalArgumentException ex) { // NOPMD fall back to the full iterator
				}
			}
			return this.model.getAnnotationIterator();
		}
	}

	private static Iterator<Annotation> annotationIterator(IAnnotationModel model, int offset, int length) {
		if (model instanceof IAnnotationModelExtension2 ext) {
			try {
				return ext.getAnnotationIterator(offset, length, true, true);
			} catch (IllegalArgumentException e) {
				// fall back to the full iterator
			}
		}
		return model.getAnnotationIterator();
	}

	private static Annotation getFirstAnnotationForUnifiedDiff(IAnnotationModel model, UnifiedDiff unifiedDiff) {
		Iterator<Annotation> it = model.getAnnotationIterator();
		while (it.hasNext()) {
			Annotation anno = getUnifiedDiffAnnotationFromIterator(it);
			if (anno == null) {
				continue;
			}
			UnifiedDiff unifiedDiffForAnno = getUnifiedDiffForAnno(anno);
			if (unifiedDiffForAnno == unifiedDiff) {
				return anno;
			}
		}
		return null;
	}

	static List<Annotation> getAllAnnotationsForUnifiedDiff(IAnnotationModel model, UnifiedDiff unifiedDiff) {
		List<Annotation> result = new ArrayList<>();
		Iterator<Annotation> it = model.getAnnotationIterator();
		while (it.hasNext()) {
			Annotation anno = getUnifiedDiffAnnotationFromIterator(it);
			if (anno == null) {
				continue;
			}
			UnifiedDiff unifiedDiffForAnno = getUnifiedDiffForAnno(anno);
			if (unifiedDiffForAnno == unifiedDiff) {
				result.add(anno);
			}
		}
		return result;
	}

	private static Annotation getUnifiedDiffAnnotationFromIterator(Iterator<Annotation> it) {
		boolean doit = false;
		Annotation anno = it.next();
		if (anno instanceof AbstractInlinedAnnotation inlineAnno) {
			List<ICodeMining> minings = inlineAnno.getMinings();
			if (minings.size() == 1 && minings.get(0) instanceof UnifiedDiffLineHeaderCodeMining) {
				doit = true;
			}
		} else if (ADDITION_ANNO_TYPE.equals(anno.getType()) || DELETION_ANNO_TYPE.equals(anno.getType())
				|| ADDITION_RULER_ANNO_TYPE.equals(anno.getType())
				|| DELETION_RULER_ANNO_TYPE.equals(anno.getType())
				|| DETAILED_ADDITION_ANNO_TYPE.equals(anno.getType())
				|| DETAILED_DELETION_ANNO_TYPE.equals(anno.getType())) {
			doit = true;
		}
		if (!doit) {
			return null;
		}
		return anno;
	}

	private static void addDocumentListener(ITextViewer tv, IDocument document, IAnnotationModel model) {
		StyledText textWidget = tv.getTextWidget();
		DocumentChangeListener existing = (DocumentChangeListener) textWidget.getData(DOCUMENT_LISTENER_KEY);
		if (existing != null) {
			if (existing.document == document) {
				return;
			}
			existing.dispose();
		}
		DocumentChangeListener listener = new DocumentChangeListener(tv, model, document);
		textWidget.setData(DOCUMENT_LISTENER_KEY, listener);
		document.addDocumentListener(listener);
	}

	private static final class DocumentChangeListener implements IDocumentListener {
		private final ITextViewer viewer;
		private final IAnnotationModel model;
		private final IDocument document;
		private final List<ResolvedDiff> resolvedDiffs = new ArrayList<>();

		DocumentChangeListener(ITextViewer viewer, IAnnotationModel model, IDocument document) {
			this.viewer = viewer;
			this.model = model;
			this.document = document;
		}

		@Override
		public void documentAboutToBeChanged(DocumentEvent event) {
			if (event.getLength() == 0) {
				return;
			}
			Iterator<Annotation> annotations = annotationIterator(model, event.getOffset(), event.getLength());
			int changeEnd = event.getOffset() + event.getLength();
			while (annotations.hasNext()) {
				Annotation annotation = annotations.next();
				if (!(annotation instanceof UnifiedDiffAnnotation unifiedDiffAnnotation)) {
					continue;
				}
				Position position = model.getPosition(annotation);
				boolean coversPosition = position != null && (position.length == 0
						? event.getOffset() < position.offset && changeEnd > position.offset
						: event.getOffset() <= position.offset && changeEnd >= position.offset + position.length);
				if (coversPosition) {
					UnifiedDiff diff = unifiedDiffAnnotation.getUnifiedDiff();
					if (!diff.eventPending && !diff.eventNotified) {
						ResolvedDiff resolved = prepareEvent(diff, Resolution.MANUALLY_DELETED, position);
						resolvedDiffs.add(new ResolvedDiff(resolved.diff(), resolved.resolution(), resolved.position(),
								lineOf(document, position.offset)));
					}
				}
			}
		}

		@Override
		public void documentChanged(DocumentEvent event) {
			List<ResolvedDiff> changes = new ArrayList<>(resolvedDiffs);
			resolvedDiffs.clear();
			if (!changes.isEmpty()) {
				Display.getDefault().asyncExec(() -> resolveManually(viewer, model, changes));
			}
		}

		void dispose() {
			document.removeDocumentListener(this);
		}
	}

	private static void addUndoListener(ITextViewer tv, IDocument document, IAnnotationModel model) {
		IDocumentUndoManager documentUndoManager = DocumentUndoManagerRegistry.getDocumentUndoManager(document);
		var undoListener = (IDocumentUndoListener) event -> {
			if ((event.getEventType() & DocumentUndoEvent.ABOUT_TO_UNDO) == 0) {
				return;
			}
			UnifiedDiff toBeDeletedDiff = null;
			Position toBeDeletedPosition = null;
			Iterator<Annotation> it = model.getAnnotationIterator();
			while (it.hasNext()) {
				Annotation anno = getUnifiedDiffAnnotationFromIterator(it);
				if (anno == null) {
					continue;
				}
				Position pos = model.getPosition(anno);
				if (pos != null && pos.offset == event.getOffset()) {
					UnifiedDiff diff = getUnifiedDiffForAnno(anno);
					if (diff != null && diff.rightStr.equals(event.getPreservedText())) {
						toBeDeletedDiff = diff;
						toBeDeletedPosition = new Position(pos.offset, pos.length);
						break;
					}
				}
			}
			if (toBeDeletedDiff == null) {
				return;
			}
			// delete the uni diff
			List<Annotation> all = getAllAnnotationsForUnifiedDiff(model, toBeDeletedDiff);
			ResolvedDiff resolved = prepareEvent(toBeDeletedDiff, Resolution.REJECTED,
					toBeDeletedPosition);
			for (var lanno : all) {
				model.removeAnnotation(lanno);
			}
			toBeDeletedDiff.container.remove(toBeDeletedDiff);
			if (tv instanceof ISourceViewerExtension5 ext) {
				ext.updateCodeMinings();
			}
			if (toBeDeletedDiff.container.isEmpty()) {
				disposeUnifiedDiff(tv, model, tv.getTextWidget());
			}
			Display.getDefault().asyncExec(() -> fireEvents(List.of(resolved)));
		};
		tv.getTextWidget().setData(UNDO_LISTENER_KEY, undoListener);
		documentUndoManager.addDocumentUndoListener(undoListener);
	}

	static void disposeUnifiedDiff(ITextViewer tv, IAnnotationModel model, StyledText tw) {
		disposeToolbarForOneDiff(getToolbarCompositeForOneDiff(tw), tv);
		disposeToolbarForAllDiffs(getToolbarCompositeForAllDiffs(tw), tv);
		unregisterCommandHandlers(tw);
		var undoListener = (IDocumentUndoListener) tw.getData(UNDO_LISTENER_KEY);
		if (undoListener != null) {
			tw.setData(UNDO_LISTENER_KEY, null);
			IDocument document = tv.getDocument();
			if (document != null) {
				IDocumentUndoManager documentUndoManager = DocumentUndoManagerRegistry.getDocumentUndoManager(document);
				documentUndoManager.removeDocumentUndoListener(undoListener);
			}
		}
		var documentListener = (DocumentChangeListener) tw.getData(DOCUMENT_LISTENER_KEY);
		if (documentListener != null) {
			tw.setData(DOCUMENT_LISTENER_KEY, null);
			documentListener.dispose();
		}
		removeAnnotationModelListener(model, tw);

		diffsByViewer.remove(tv);
		fileByViewer.remove(tv);
		if (tw != null && !tw.isDisposed() && tv.getTextWidget() == tw
				&& tv instanceof ISourceViewerExtension6 ext) {
			// Removing the filter indirectly updates code minings; no separate updateCodeMinings() call is needed.
			ext.removeCodeMiningFilter(UNIFIED_DIFF_MINING_FILTER);
		}

		if (tw == null || tw.isDisposed()) {
			// SWT removes listeners automatically when the widget is disposed
			return;
		}
		if (tv instanceof ProjectionViewer pv) {
			removeFoldAnnotations(pv);
		}
		tw.getTypedListeners(SWT.MouseMove, UnifiedDiffMouseMoveListener.class)
				.forEach(tw::removeMouseMoveListener);
		tw.getTypedListeners(SWT.Paint, UnifiedDiffPaintListener.class)
				.forEach(listener -> {
					tw.removePaintListener(listener);
					listener.dispose();
				});
	}

	static void removeAnnotationModelListener(IAnnotationModel model, StyledText tw) {
		if (model == null || tw == null || tw.isDisposed()) {
			return;
		}
		var listener = (UnifiedDiffAnnotationmodelListener) tw.getData(UNIFIED_DIFF_ANNOTATION_MODEL_LISTENER_KEY);
		if (listener != null) {
			tw.setData(UNIFIED_DIFF_ANNOTATION_MODEL_LISTENER_KEY, null);
			model.removeAnnotationModelListener(listener);
		}
	}

	private static void addPaintListener(ITextViewer viewer, IAnnotationModel model, UnifiedDiffMode mode) {
		StyledText w = viewer.getTextWidget();
		Stream<UnifiedDiffPaintListener> stream = w.getTypedListeners(SWT.Paint, UnifiedDiffPaintListener.class);
		stream.forEach(e -> {
			w.removePaintListener(e);
			e.dispose();
		});
		w.addPaintListener(new UnifiedDiffPaintListener(viewer, model, mode));
	}

	private static class UnifiedDiffPaintListener implements PaintListener, DisposeListener {

		private final IAnnotationModel model;
		private final ITextViewer viewer;
		private final Color additionBackgroundColor;
		private final Color borderColor;
		private final Color detailedAdditionBackgroundColor;
		private final Color detailedDeletionBackgroundColor;
		private final StyledText w;

		public UnifiedDiffPaintListener(ITextViewer viewer, IAnnotationModel model, UnifiedDiffMode mode) {
			this.model = model;
			this.viewer = viewer;
			w = viewer.getTextWidget();
			RGB color;
			if (mode.equals(UnifiedDiffMode.OVERLAY_MODE) || mode.equals(UnifiedDiffMode.OVERLAY_READ_ONLY_MODE)) {
				color = JFaceResources.getColorRegistry().getRGB("DELETION_COLOR"); //$NON-NLS-1$
			} else {
				color = JFaceResources.getColorRegistry().getRGB("ADDITION_COLOR"); //$NON-NLS-1$
			}
			RGB background = UnifiedDiffCodeMiningProvider.getBackground();
			RGB interpolated = UnifiedDiffCodeMiningProvider.interpolate(color, background, 0.9);
			this.additionBackgroundColor = new Color(interpolated);
			this.borderColor = new Color(UnifiedDiffText.borderColor(color, background));
			this.detailedAdditionBackgroundColor = new Color(PreferenceConverter.getColor(EditorsUI.getPreferenceStore(),
					"detailedInlineDiffColor")); //$NON-NLS-1$
			this.detailedDeletionBackgroundColor = new Color(PreferenceConverter.getColor(EditorsUI.getPreferenceStore(),
					"detailedDeletionInlineDiffColor")); //$NON-NLS-1$
			w.addDisposeListener(this);
		}

		void dispose() {
			if (!w.isDisposed()) {
				w.removeDisposeListener(this);
			}
			detailedAdditionBackgroundColor.dispose();
			detailedDeletionBackgroundColor.dispose();
			if (additionBackgroundColor != null && !additionBackgroundColor.isDisposed()) {
				additionBackgroundColor.dispose();
			}
			if (borderColor != null && !borderColor.isDisposed()) {
				borderColor.dispose();
			}
		}

		@Override
		public void widgetDisposed(DisposeEvent e) {
			dispose();
		}

		private record PaintRange(int offset, int length, Color background) {
		}

		@Override
		public void paintControl(PaintEvent e) {
			// Reuse the provider's cached whitespace config instead of re-reading the
			// store on every repaint; tabWidth is irrelevant to the line delimiters, so
			// -1 returns the cached instance directly without allocating a stamped copy.
			UnifiedDiffCodeMiningProvider.WhitespaceConfig whitespace = UnifiedDiffCodeMiningProvider
					.readWhitespaceConfig(-1);
			boolean showCarriageReturn = whitespace != null && whitespace.showCarriageReturn();
			boolean showLineFeed = whitespace != null && whitespace.showLineFeed();
			int whitespaceAlpha = whitespace != null ? whitespace.alpha() : 0;
			Rectangle bounds = this.w.getBounds();
			// Only the damaged lines: getTextBounds lays out every line it is asked for,
			// so touching every hunk would make each repaint O(document).
			int firstDamagedLine = this.w.getLineIndex(e.y);
			int lastDamagedLine = this.w.getLineIndex(e.y + e.height);
			List<PaintRange> bands = new ArrayList<>();
			List<PaintRange> details = new ArrayList<>();
			Iterator<Annotation> it = this.model.getAnnotationIterator();
			while (it.hasNext()) {
				Annotation anno = it.next();
				String type = anno.getType();
				boolean main = ADDITION_ANNO_TYPE.equals(type) || DELETION_ANNO_TYPE.equals(type);
				Color detailedBackground = DETAILED_ADDITION_ANNO_TYPE.equals(type) ? detailedAdditionBackgroundColor
						: DETAILED_DELETION_ANNO_TYPE.equals(type) ? detailedDeletionBackgroundColor : null;
				if (!main && (detailedBackground == null || !showCarriageReturn && !showLineFeed)) {
					continue;
				}
				Position pos = this.model.getPosition(anno);
				if (pos == null || pos.isDeleted() || pos.length == 0) {
					continue;
				}
				IRegion region = new Region(pos.offset, pos.length);
				if (viewer instanceof ITextViewerExtension5 extension) {
					region = extension.modelRange2WidgetRange(region);
				}
				if (region == null || region.getLength() == 0) {
					continue;
				}
				int startLine = w.getLineAtOffset(region.getOffset());
				int endLine = w.getLineAtOffset(region.getOffset() + region.getLength() - 1);
				if (endLine < firstDamagedLine || startLine > lastDamagedLine) {
					continue;
				}
				(main ? bands : details).add(new PaintRange(region.getOffset(), region.getLength(), detailedBackground));
			}
			// Token ranges do not overlap. Sorting once avoids scanning every detailed
			// range again for each delimiter character on the damaged lines.
			details.sort(Comparator.comparingInt(PaintRange::offset));
			// All annotation lookups are complete before walking the damaged lines.
			for (PaintRange band : bands) {
				int posOffset = band.offset();
				int posLength = band.length();
				int hunkFirstLine = this.w.getLineAtOffset(posOffset);
				// a band ending on a line delimiter belongs to the line it is on, not to
				// the next one the delimiter starts; a zero-length band paints nothing
				int lastLine = posLength > 0 ? this.w.getLineAtOffset(posOffset + posLength - 1) : hunkFirstLine - 1;
				int fromLine = Math.max(hunkFirstLine, firstDamagedLine);
				int toLine = Math.min(lastLine + 1, lastDamagedLine + 1);
				if (fromLine >= toLine) {
					continue;
				}
				// The annotation owns both of its edges. A companion mining omits the edge
				// next to the annotation, so their shared boundary remains one pixel wide.
				e.gc.setBackground(this.additionBackgroundColor);
				for (int lineNr = fromLine; lineNr < toLine; lineNr++) {
					String line = this.w.getLine(lineNr);
					int endLineOffset = this.w.getOffsetAtLine(lineNr) + line.length();
					Rectangle endLineBounds;
					if (endLineOffset == this.w.getCharCount()) {
						// A final line without a delimiter ends at the caret offset after the
						// last character, which getTextBounds does not accept.
						Point location = this.w.getLocationAtOffset(endLineOffset);
						endLineBounds = new Rectangle(location.x, location.y, 0, this.w.getLineHeight(endLineOffset));
					} else {
						endLineBounds = this.w.getTextBounds(endLineOffset, endLineOffset);
					}
					int rowTop = this.w.getLinePixel(lineNr) + this.w.getLineVerticalIndent(lineNr);
					int rowBottom = this.w.getLinePixel(lineNr + 1);
					int rowHeight = Math.max(0, rowBottom - rowTop);
					e.gc.fillRectangle(endLineBounds.x + endLineBounds.width, rowTop,
							bounds.width - (endLineBounds.x + endLineBounds.width), rowHeight);
					Rectangle textBounds = line.isEmpty() ? endLineBounds
							: this.w.getTextBounds(this.w.getOffsetAtLine(lineNr), endLineOffset - 1);
					int textTop = Math.clamp(textBounds.y, rowTop, Math.max(rowTop, rowBottom));
					int textBottom = Math.clamp(textBounds.y + textBounds.height, rowTop, Math.max(rowTop, rowBottom));
					e.gc.fillRectangle(2, rowTop, endLineBounds.x + endLineBounds.width, Math.max(0, textTop - rowTop));
					e.gc.fillRectangle(2, textBottom, endLineBounds.x + endLineBounds.width,
							Math.max(0, rowBottom - textBottom));

					// The addition-area background fill above paints over the ¶/¤ markers the
					// editor's own whitespace painter drew at the line end, so redraw them here.
					drawLineDelimiter(e, endLineOffset, showCarriageReturn, showLineFeed, whitespaceAlpha, details);
					// The marker background must not overwrite the band's shared edge.
					drawBandBorder(e.gc, bounds.width, rowTop, rowHeight,
							lineNr == hunkFirstLine, lineNr == lastLine);
					e.gc.setBackground(this.additionBackgroundColor);
				}
			}
		}

		private void drawLineDelimiter(PaintEvent e, int endLineOffset, boolean showCarriageReturn,
				boolean showLineFeed, int alpha, List<PaintRange> details) {
			if ((!showCarriageReturn && !showLineFeed) || endLineOffset >= w.getCharCount()) {
				return;
			}
			if (isFoldedLine(w.getLineAtOffset(endLineOffset))) {
				// the editor's own painter suppresses the marker on a collapsed region
				return;
			}
			String delimiter = w.getTextRange(endLineOffset, Math.min(2, w.getCharCount() - endLineOffset));
			Point location = w.getLocationAtOffset(endLineOffset);
			if (delimiter.startsWith("\r") && showCarriageReturn) { //$NON-NLS-1$
				location.x += drawDelimiterCharacter(e.gc, UnifiedDiffCodeMiningProvider.WhitespaceConfig.CARRIAGE_RETURN_SIGN,
						endLineOffset, location, alpha, details);
			}
			if ((delimiter.startsWith("\n") || delimiter.startsWith("\r\n")) && showLineFeed) { //$NON-NLS-1$ //$NON-NLS-2$
				drawDelimiterCharacter(e.gc, UnifiedDiffCodeMiningProvider.WhitespaceConfig.LINE_FEED_SIGN,
						endLineOffset + (delimiter.startsWith("\r") ? 1 : 0), location, alpha, details); //$NON-NLS-1$
			}
		}

		private int drawDelimiterCharacter(GC gc, char sign, int offset, Point location, int alpha,
				List<PaintRange> details) {
			String marker = String.valueOf(sign);
			Point extent = gc.stringExtent(marker);
			int savedAlpha = gc.getAlpha();
			Color savedBackground = gc.getBackground();
			Color savedForeground = gc.getForeground();
			Color background = detailedBackgroundAtOffset(offset, details);
			if (background != null) {
				gc.setAlpha(255);
				gc.setBackground(background);
				gc.fillRectangle(location.x, location.y, extent.x, extent.y);
			}
			gc.setAlpha(alpha);
			gc.setForeground(foregroundAtOffset(offset));
			gc.drawString(marker, location.x, location.y, true);
			gc.setForeground(savedForeground);
			gc.setBackground(savedBackground);
			gc.setAlpha(savedAlpha);
			return extent.x;
		}

		private Color detailedBackgroundAtOffset(int offset, List<PaintRange> details) {
			int low = 0;
			int high = details.size() - 1;
			while (low <= high) {
				int middle = (low + high) >>> 1;
				PaintRange detail = details.get(middle);
				if (offset < detail.offset()) {
					high = middle - 1;
				} else if (offset >= detail.offset() + detail.length()) {
					low = middle + 1;
				} else {
					return detail.background();
				}
			}
			return null;
		}

		private Color foregroundAtOffset(int offset) {
			StyleRange styleRange = offset < w.getCharCount() ? w.getStyleRangeAtOffset(offset) : null;
			if (styleRange != null && styleRange.foreground != null) {
				return styleRange.foreground;
			}
			return w.getForeground();
		}

		private boolean isFoldedLine(int widgetLine) {
			if (viewer instanceof ITextViewerExtension5 extension) {
				int modelLine = extension.widgetLine2ModelLine(widgetLine);
				return extension.modelLine2WidgetLine(modelLine + 1) == -1;
			}
			return false;
		}

		/** Draws the thin top/bottom edge of the hunk band on its first/last line. */
		private void drawBandBorder(GC gc, int width, int y, int height, boolean top, boolean bottom) {
			if (this.borderColor == null || this.borderColor.isDisposed() || width <= 0 || height <= 0) {
				return;
			}
			gc.setBackground(this.borderColor);
			if (top) {
				gc.fillRectangle(0, y, width, 1);
			}
			if (bottom) {
				gc.fillRectangle(0, y + height - 1, width, 1);
			}
		}
	}

	/**
	 * Checks that the file behind the viewer's document may be modified, prompting
	 * the user to make it writable or check it out if a team provider requires it.
	 * Returns {@code true} when there is no file to guard, so overlays on documents
	 * without a workspace file keep working.
	 */
	static boolean validateEdit(ITextViewer viewer) {
		IFile file = fileByViewer.get(viewer);
		return file == null || validateEdit(file);
	}

	private static boolean validateEdit(IFile file) {
		final boolean result[] = new boolean[] { false };
		try {
			final IFile fFile = file;
			ResourcesPlugin.getWorkspace().run((IWorkspaceRunnable) _ -> {
				IStatus status = ResourcesPlugin.getWorkspace().validateEdit(new IFile[] { fFile }, null);
				if (status != null) {
					if (status.isOK()) {
						result[0] = true;
					}
				}
			}, new NullProgressMonitor());
		} catch (CoreException e) {
			error(e);
		}
		return result[0];
	}

	private static ITokenComparator createTokenComparator(String line, TokenComparatorFactory tokenComparatorFactory) {
		ITokenComparator result = null;
		if (tokenComparatorFactory != null) {
			result = tokenComparatorFactory.apply(line);
		}
		if (result == null) {
			result = new TokenComparator(line);
		}
		return result;
	}

	private static int getTokenEnd(ITokenComparator tc, int start, int length) {
		return tc.getTokenStart(start + length);
	}

	static void selectAndRevealAnno(ITextViewer tv, IAnnotationModel model, Annotation nextAnno) {
		disposeToolbarForOneDiff(getToolbarCompositeForOneDiff(tv.getTextWidget()), tv);
		Position pos = model.getPosition(nextAnno);
		tv.revealRange(pos.offset, pos.length);
		tv.setSelectedRange(pos.offset, 0);
		Display.getDefault().asyncExec(() -> setToolbarLocationForOneDiff(tv, model, nextAnno));
	}

	static void runAfterRepaintFinished(StyledText tw, Runnable runnable) {
		tw.addPaintListener(new PaintListener() {
			private final PaintListener me = this;
			private final Runnable r = () -> {
				if (tw.isDisposed()) {
					return;
				}
				tw.removePaintListener(me);
				runnable.run();
			};

			@Override
			public void paintControl(PaintEvent e) {
				Display.getDefault().timerExec(100, this.r);
			}
		});
	}

	public static class UnifiedDiff {
		public IDocument left;
		public int leftStart;
		int leftLength;
		public final String leftStr;

		IDocument right;
		int rightStart;
		int rightLength;
		String rightStr;
		public final List<UnifiedDiff> detailedDiffs = new ArrayList<>();
		final List<UnifiedDiff> container;
		public final UnifiedDiffMode mode;
		private UnifiedDiffEventListener eventListener;
		private boolean eventPending;
		private boolean eventNotified;

		public UnifiedDiff(IDocument left, int leftStart, int leftEnd, String leftDiffSource, IDocument right,
				int rightStart, int rightEnd, String rightDiffSource, List<UnifiedDiff> container,
				UnifiedDiffMode mode) {
			this.left = left;
			this.leftStart = leftStart;
			this.leftLength = leftEnd - leftStart;
			this.leftStr = leftDiffSource;
			this.right = right;
			this.rightStart = rightStart;
			this.rightLength = rightEnd - rightStart;
			this.rightStr = rightDiffSource;
			this.container = container;
			this.mode = mode;
		}
	}
}
