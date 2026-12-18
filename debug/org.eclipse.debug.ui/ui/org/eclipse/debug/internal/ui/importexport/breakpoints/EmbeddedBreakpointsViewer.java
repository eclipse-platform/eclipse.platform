/*******************************************************************************
 * Copyright (c) 2005, 2026 IBM Corporation and others.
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

package org.eclipse.debug.internal.ui.importexport.breakpoints;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import org.eclipse.core.runtime.Assert;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.debug.core.DebugPlugin;
import org.eclipse.debug.core.model.IBreakpoint;
import org.eclipse.debug.internal.ui.DebugUIPlugin;
import org.eclipse.debug.internal.ui.DelegatingModelPresentation;
import org.eclipse.debug.internal.ui.SWTFactory;
import org.eclipse.debug.internal.ui.breakpoints.provisional.IBreakpointContainer;
import org.eclipse.debug.internal.ui.breakpoints.provisional.IBreakpointOrganizer;
import org.eclipse.debug.internal.ui.views.breakpoints.BreakpointsComparator;
import org.eclipse.debug.internal.ui.views.breakpoints.BreakpointsContentProvider;
import org.eclipse.debug.internal.ui.views.breakpoints.BreakpointsLabelProvider;
import org.eclipse.debug.internal.ui.views.breakpoints.BreakpointsView;
import org.eclipse.debug.internal.ui.views.breakpoints.BreakpointsViewer;
import org.eclipse.debug.ui.IDebugModelPresentation;
import org.eclipse.debug.ui.IDebugUIConstants;
import org.eclipse.jface.viewers.ICheckStateListener;
import org.eclipse.jface.viewers.ILabelProvider;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.ITreeViewerListener;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.jface.viewers.StructuredViewer;
import org.eclipse.jface.viewers.TreeExpansionEvent;
import org.eclipse.jface.viewers.Viewer;
import org.eclipse.jface.viewers.ViewerFilter;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Text;
import org.eclipse.swt.widgets.Tree;
import org.eclipse.swt.widgets.TreeItem;
import org.eclipse.ui.IViewPart;

/**
 * This class creates a simplified debug view that can be used in wizards etc., to emulate the current debug view
 *
 * @see WizardExportBreakpointsPage
 * @see WizardImportBreakpointsPage
 *
 * @since 3.2
 */
public class EmbeddedBreakpointsViewer {

	//widgets
	private IStructuredSelection fSelection = null;
	private BreakpointsContentProvider fProvider = null;
	private Tree fTree = null;
	private BreakpointsViewer fViewer = null;
	/**
	 * The checked breakpoints. This is the single source of truth for the check state: it is independent of the
	 * filter (which only decides what is shown) and the tree items are always derived from it.
	 */
	private final Set<IBreakpoint> fCheckedBreakpoints = new LinkedHashSet<>();
	private final ICheckStateListener fCheckListener = event -> updateCheckedState(event.getElement(),
			event.getChecked());
	private Text filterText;
	private BreakpointPatternFilter fFilter;

	/**
	 * This constructor allows a specific selection to be used in stead of the default
	 *
	 * @param parent the parent composite to add this one to
	 * @param input the input to the viewer
	 * @param selection the selection to set on the viewer
	 */
	public EmbeddedBreakpointsViewer(Composite parent, Object input, IStructuredSelection selection) {
		Assert.isNotNull(parent);
		Assert.isNotNull(input);
		createControl(parent, input, selection);
	}

	/**
	 * Creates the control initialized to the current view, selection, and organization of the breakpoints view
	 * @param parent the parent composite to add this one to.
	 *
	 * @param parent the parent composite to add this one to
	 * @param input the input for the viewer
	 * @param selection the selection for the viewer to be initialized to. If null the selection from the breakpoints view is used
	 */
	private void createControl(Composite parent, Object input, IStructuredSelection selection) {
		fSelection = selection;
		if(fSelection == null) {
			IViewPart fViewpart = DebugUIPlugin.getActiveWorkbenchWindow().getActivePage().findView(IDebugUIConstants.ID_BREAKPOINT_VIEW);
			if(fViewpart != null) {
				fSelection = (IStructuredSelection)fViewpart.getViewSite().getSelectionProvider().getSelection();
			}
			else {
				fSelection = new StructuredSelection();
			}
		}
		Composite composite = SWTFactory.createComposite(parent, parent.getFont(), 1, 1, GridData.FILL_BOTH, 0, 0);
		filterText = SWTFactory.createText(composite, SWT.SEARCH | SWT.ICON_SEARCH | SWT.CANCEL, 1,
				GridData.FILL_HORIZONTAL);
		// create the treeview
		fTree = new Tree(composite, SWT.BORDER | SWT.MULTI | SWT.H_SCROLL | SWT.V_SCROLL | SWT.CHECK);
		GridData gd = new GridData(GridData.FILL_BOTH);
		gd.heightHint = 150;
		fTree.setLayoutData(gd);
		fProvider = new BreakpointsContentProvider();
		BreakpointsView view = ((BreakpointsView)DebugUIPlugin.getActiveWorkbenchWindow().getActivePage().findView(IDebugUIConstants.ID_BREAKPOINT_VIEW));
		fViewer = new BreakpointsViewer(fTree);
		fFilter = new BreakpointPatternFilter();
		fViewer.addFilter(fFilter);
		filterText.addModifyListener(e -> {
			fFilter.setPattern(filterText.getText());
			fViewer.refresh();
			// refresh() resets the check boxes from the breakpoint enablement, repaint them
			refreshCheckedState();
		});
		BreakpointsLabelProvider labelprovider = new BreakpointsLabelProvider();
		if(view != null) {
			//if we have handle to the view try get the current attributes, that way the
			//presentation of the embedded viewer matches the current view
			Map<String, Object> map = null;
			IDebugModelPresentation current = view.getAdapter(IDebugModelPresentation.class);
			if (current instanceof DelegatingModelPresentation) {
				map = ((DelegatingModelPresentation) current).getAttributes();
			}
			if(map != null) {
				IDebugModelPresentation newpres = labelprovider.getPresentation();
				for (Map.Entry<String, Object> entry : map.entrySet()) {
					String key = entry.getKey();
					newpres.setAttribute(key, entry.getValue());
				}
			}
		}
		fViewer.setComparator(new BreakpointsComparator());
		fViewer.setLabelProvider(labelprovider);
		fViewer.addCheckStateListener(fCheckListener);
		fViewer.addTreeListener(new ITreeViewerListener() {
			@Override
			public void treeExpanded(TreeExpansionEvent event) {
				// items created by the expansion have to be painted from the tracked state
				refreshCheckedState();
			}

			@Override
			public void treeCollapsed(TreeExpansionEvent event) {
				// nothing to do
			}
		});
		IBreakpointOrganizer[] orgs = null;
		if(view != null) {
			 orgs = view.getBreakpointOrganizers();
		}
		fViewer.setContentProvider(fProvider);
		fViewer.setInput(input);
		fProvider.setOrganizers(orgs);
		initViewerState();
	}

	private static class BreakpointPatternFilter extends ViewerFilter {

		private String pattern = ""; //$NON-NLS-1$

		public void setPattern(String pattern) {
			this.pattern = pattern == null ? "" : pattern.toLowerCase(); //$NON-NLS-1$
		}

		@Override
		public boolean select(Viewer viewer, Object parentElement, Object element) {

			if (pattern.isEmpty()) {
				return true;
			}
			if (((StructuredViewer) viewer).getLabelProvider() instanceof ILabelProvider lp) {
				String text = lp.getText(element);
				return text != null && text.toLowerCase().contains(pattern);
			}
			return true;
		}
	}

	/**
	 * Performs the initialization of the viewer from a selection
	 */
	private void initViewerState() {
		fCheckedBreakpoints.clear();
		for (Object item : fSelection.toArray()) {
			IBreakpoint breakpoint = (IBreakpoint)DebugPlugin.getAdapter(item, IBreakpoint.class);
			if(breakpoint != null) {
				fCheckedBreakpoints.add(breakpoint);
			}
			else if (item instanceof IBreakpointContainer container) {
				Collections.addAll(fCheckedBreakpoints, container.getBreakpoints());
			}
		}
		refreshCheckedState();
	}

	/**
	 * Replaces the input of the viewer and re-initializes the checked state from it: all enabled breakpoints of
	 * the new input are checked, whether or not they are currently hidden by the filter.
	 *
	 * @param input the new input
	 */
	public void setInput(Object input) {
		Assert.isNotNull(input);
		fViewer.setInput(input);
		fCheckedBreakpoints.clear();
		for (IBreakpoint breakpoint : collectBreakpoints(input, false)) {
			try {
				if (breakpoint.isEnabled()) {
					fCheckedBreakpoints.add(breakpoint);
				}
			} catch (CoreException e) {
				DebugUIPlugin.log(e);
			}
		}
		refreshCheckedState();
	}

	/**
	 * Checks all breakpoints that are currently shown, i.e. not hidden by the filter.
	 */
	public void selectAll() {
		setChecked(collectBreakpoints(fViewer.getInput(), true), true);
	}

	/**
	 * Unchecks all breakpoints that are currently shown, i.e. not hidden by the filter.
	 */
	public void deselectAll() {
		setChecked(collectBreakpoints(fViewer.getInput(), true), false);
	}

	/**
	 * Returns the checked breakpoints, including those that are currently hidden by the filter.
	 *
	 * @return the checked breakpoints, no duplicates
	 */
	public IStructuredSelection getCheckedElements() {
		return new StructuredSelection(fCheckedBreakpoints.toArray());
	}

	/**
	 * Allows access to the viewer
	 * @return the viewer
	 */
	public BreakpointsViewer getViewer() {
		return fViewer;
	}

	/**
	 * Collects the breakpoints below the given parent.
	 *
	 * @param parent the input or a container of the viewer
	 * @param visibleOnly if <code>true</code> breakpoints (and containers) hidden by the filter are skipped
	 * @return the breakpoints, in tree order
	 */
	private Set<IBreakpoint> collectBreakpoints(Object parent, boolean visibleOnly) {
		Set<IBreakpoint> result = new LinkedHashSet<>();
		collectBreakpoints(parent, visibleOnly, result);
		return result;
	}

	private void collectBreakpoints(Object parent, boolean visibleOnly, Set<IBreakpoint> result) {
		for (Object child : fProvider.getChildren(parent)) {
			if (visibleOnly && !fFilter.select(fViewer, parent, child)) {
				continue;
			}
			IBreakpoint breakpoint = (IBreakpoint) DebugPlugin.getAdapter(child, IBreakpoint.class);
			if (breakpoint != null) {
				result.add(breakpoint);
			} else {
				collectBreakpoints(child, visibleOnly, result);
			}
		}
	}

	/**
	 * Update the checked state of the given element and, if it is a container, of all its shown breakpoints.
	 *
	 * @param obj the object that has been changed
	 * @param enable the checked status of the obj
	 */
	private void updateCheckedState(Object obj, boolean enable) {
		IBreakpoint breakpoint = (IBreakpoint) DebugPlugin.getAdapter(obj, IBreakpoint.class);
		setChecked(breakpoint != null ? Set.of(breakpoint) : collectBreakpoints(obj, true), enable);
	}

	private void setChecked(Set<IBreakpoint> breakpoints, boolean checked) {
		if (checked) {
			fCheckedBreakpoints.addAll(breakpoints);
		} else {
			fCheckedBreakpoints.removeAll(breakpoints);
		}
		refreshCheckedState();
	}

	/**
	 * Paints the checked/grayed state of all tree items from the tracked breakpoints.
	 */
	private void refreshCheckedState() {
		for (TreeItem item : fTree.getItems()) {
			applyCheckedState(item);
		}
	}

	private void applyCheckedState(TreeItem item) {
		Object data = item.getData();
		if (data != null) {
			IBreakpoint breakpoint = (IBreakpoint) DebugPlugin.getAdapter(data, IBreakpoint.class);
			if (breakpoint != null) {
				item.setChecked(fCheckedBreakpoints.contains(breakpoint));
				item.setGrayed(false);
			} else if (data instanceof IBreakpointContainer) {
				// derived from the model, as the children of a collapsed container have no items yet
				Set<IBreakpoint> shown = collectBreakpoints(data, true);
				long checked = shown.stream().filter(fCheckedBreakpoints::contains).count();
				item.setChecked(checked > 0);
				item.setGrayed(checked > 0 && checked < shown.size());
			}
		}
		for (TreeItem child : item.getItems()) {
			applyCheckedState(child);
		}
	}
}
