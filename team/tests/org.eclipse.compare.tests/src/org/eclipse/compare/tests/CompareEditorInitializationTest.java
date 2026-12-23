/*******************************************************************************
 * Copyright (c) 2026 Luise Ravnskjaer and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Eclipse contributors - initial API and implementation
 *******************************************************************************/
package org.eclipse.compare.tests;

import static org.eclipse.compare.tests.DisplayUtils.processQueuedEvents;
import static org.eclipse.compare.tests.DisplayUtils.pumpUntil;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.eclipse.compare.CompareConfiguration;
import org.eclipse.compare.CompareEditorInput;
import org.eclipse.compare.CompareUI;
import org.eclipse.compare.internal.ComparePreferencePage;
import org.eclipse.compare.internal.CompareUIPlugin;
import org.eclipse.compare.structuremergeviewer.DiffNode;
import org.eclipse.compare.structuremergeviewer.Differencer;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IReusableEditor;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PlatformUI;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests that the background initialization of a compare editor only creates the
 * contents of the current input, and only once its job has finished.
 */
public class CompareEditorInitializationTest {

	private static final long TIMEOUT_MILLIS = 30_000;

	private final List<HeldInput> inputs = new ArrayList<>();
	private boolean originalUnifiedDiff;

	@BeforeEach
	void setUp() {
		assertNotNull(Display.getCurrent(), "tests require a UI thread / Display"); //$NON-NLS-1$
		originalUnifiedDiff = store().getBoolean(ComparePreferencePage.UNIFIED_DIFF);
		store().setValue(ComparePreferencePage.UNIFIED_DIFF, false);
	}

	@AfterEach
	void tearDown() {
		inputs.forEach(input -> input.release.countDown());
		store().setValue(ComparePreferencePage.UNIFIED_DIFF, originalUnifiedDiff);
		IWorkbenchPage page = activePage();
		if (page != null) {
			page.closeAllEditors(false);
		}
		processQueuedEvents();
	}

	/**
	 * Regression test for
	 * https://github.com/eclipse-platform/eclipse.platform/issues/123
	 */
	@Test
	void testContentsCreatedOnlyAfterJobFinished() {
		HeldInput input = newHeldInput();
		CompareUI.openCompareEditor(input);
		pumpUntil(() -> input.prepared, "the compare result was not set", TIMEOUT_MILLIS); //$NON-NLS-1$

		// past the 1s timer in CompareEditor.setPageLater()
		long end = System.currentTimeMillis() + 2_000;
		pumpUntil(() -> System.currentTimeMillis() >= end, "the event loop did not run", TIMEOUT_MILLIS); //$NON-NLS-1$
		assertEquals(0, input.created, "contents must not be created while the job is running"); //$NON-NLS-1$

		input.release.countDown();
		pumpUntil(() -> !isJobRunning(input), "the job did not finish", TIMEOUT_MILLIS); //$NON-NLS-1$
		assertEquals(1, input.created, "the contents of an input must be created once"); //$NON-NLS-1$
	}

	/**
	 * Regression test for
	 * https://github.com/eclipse-platform/eclipse.platform/issues/3096
	 */
	@Test
	void testStaleJobIgnoredAfterInputSwitch() {
		HeldInput first = newHeldInput();
		CompareUI.openCompareEditor(first);
		pumpUntil(() -> first.prepared, "the first compare result was not set", TIMEOUT_MILLIS); //$NON-NLS-1$

		IReusableEditor editor = assertInstanceOf(IReusableEditor.class, activePage().findEditor(first));
		HeldInput second = newHeldInput();
		editor.setInput(second); // cancels the job of the first input
		pumpUntil(() -> second.prepared, "the second compare result was not set", TIMEOUT_MILLIS); //$NON-NLS-1$

		first.release.countDown();
		pumpUntil(() -> !isJobRunning(first), "the first job did not finish", TIMEOUT_MILLIS); //$NON-NLS-1$
		assertNotNull(activePage().findEditor(second), "the job of the previous input must not close the editor"); //$NON-NLS-1$

		second.release.countDown();
		pumpUntil(() -> !isJobRunning(second), "the second job did not finish", TIMEOUT_MILLIS); //$NON-NLS-1$
		assertEquals(0, first.created, "contents of the previous input must not be created"); //$NON-NLS-1$
		assertEquals(1, second.created, "the contents of the new input must be created once"); //$NON-NLS-1$
	}

	private HeldInput newHeldInput() {
		HeldInput input = new HeldInput();
		inputs.add(input);
		return input;
	}

	private static boolean isJobRunning(HeldInput input) {
		return Job.getJobManager().find(input).length > 0;
	}

	private static final class HeldInput extends CompareEditorInput {

		final CountDownLatch release = new CountDownLatch(1);
		volatile boolean prepared;
		int created;

		HeldInput() {
			super(new CompareConfiguration());
			setTitle("Held compare"); //$NON-NLS-1$
		}

		@Override
		public void run(IProgressMonitor monitor) throws InterruptedException, InvocationTargetException {
			super.run(monitor); // the compare result is set from here on
			prepared = true;
			// keeps the job running after the result is set, as prefetchContents() does
			release.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
		}

		@Override
		public Control createContents(Composite parent) {
			created++;
			return new Composite(parent, SWT.NONE);
		}

		@Override
		protected Object prepareInput(IProgressMonitor monitor) throws InvocationTargetException, InterruptedException {
			return new DiffNode(Differencer.CHANGE);
		}

		@Override
		public boolean canRunAsJob() {
			return true;
		}
	}

	private static IWorkbenchPage activePage() {
		return PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
	}

	private static IPreferenceStore store() {
		return CompareUIPlugin.getDefault().getPreferenceStore();
	}
}
