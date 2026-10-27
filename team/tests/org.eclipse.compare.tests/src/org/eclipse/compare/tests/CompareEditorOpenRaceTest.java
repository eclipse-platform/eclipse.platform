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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.lang.reflect.InvocationTargetException;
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
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PlatformUI;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Regression test for
 * https://github.com/eclipse-platform/eclipse.platform/issues/123: the contents
 * of a compare editor input must only be created once its initialization job
 * has finished, even if the "still initializing" timer fires while it runs.
 */
public class CompareEditorOpenRaceTest {

	private static final long TIMEOUT_MILLIS = 30_000;

	private HeldInput input;
	private boolean originalUnifiedDiff;

	@BeforeEach
	void setUp() {
		assertNotNull(Display.getCurrent(), "tests require a UI thread / Display"); //$NON-NLS-1$
		originalUnifiedDiff = store().getBoolean(ComparePreferencePage.UNIFIED_DIFF);
		store().setValue(ComparePreferencePage.UNIFIED_DIFF, false);
	}

	@AfterEach
	void tearDown() {
		if (input != null) {
			input.release.countDown();
		}
		store().setValue(ComparePreferencePage.UNIFIED_DIFF, originalUnifiedDiff);
		IWorkbenchPage page = activePage();
		if (page != null) {
			page.closeAllEditors(false);
		}
		DisplayUtils.processQueuedEvents();
	}

	@Test
	void testContentsCreatedOnlyAfterJobFinished() {
		input = new HeldInput();
		CompareUI.openCompareEditor(input);
		DisplayUtils.pumpUntil(() -> input.prepared, "the compare result was not set", TIMEOUT_MILLIS); //$NON-NLS-1$

		// past the 1s timer in CompareEditor.setPageLater()
		long end = System.currentTimeMillis() + 2_000;
		DisplayUtils.pumpUntil(() -> System.currentTimeMillis() >= end, "the event loop did not run", TIMEOUT_MILLIS); //$NON-NLS-1$
		assertEquals(0, input.created, "contents must not be created while the job is running"); //$NON-NLS-1$

		input.release.countDown();
		DisplayUtils.pumpUntil(() -> Job.getJobManager().find(input).length == 0, "the job did not finish", //$NON-NLS-1$
				TIMEOUT_MILLIS);
		assertEquals(1, input.created, "the contents of an input must be created once"); //$NON-NLS-1$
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
