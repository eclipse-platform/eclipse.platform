/*******************************************************************************
 * Copyright (c) 2026 Andrey Loskutov <loskutov@gmx.de> and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *******************************************************************************/
package org.eclipse.core.tests.internal.builders;

import static org.eclipse.core.resources.ResourcesPlugin.getWorkspace;
import static org.eclipse.core.tests.resources.ResourceTestUtil.createInWorkspace;
import static org.eclipse.core.tests.resources.ResourceTestUtil.createTestMonitor;
import static org.eclipse.core.tests.resources.ResourceTestUtil.setAutoBuilding;
import static org.eclipse.core.tests.resources.ResourceTestUtil.updateProjectDescription;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.eclipse.core.internal.resources.Workspace;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResourceDelta;
import org.eclipse.core.resources.IncrementalProjectBuilder;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.tests.internal.builders.TestBuilder.BuilderRuleCallback;
import org.eclipse.core.tests.resources.util.WorkspaceResetExtension;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * Tests that {@link IncrementalProjectBuilder#getDelta(IProject)} only works
 * for the builder that is currently being executed.
 * <p>
 * Builders that run their work in background jobs (e.g. API analysis) may call
 * <code>getDelta()</code> after their <code>build()</code> method has returned,
 * while another builder is running. That must neither return the delta of the
 * other builder, nor make the workspace tree that the running builder is
 * modifying immutable (which leads to "Illegal attempt to modify an immutable
 * tree" errors in the running builder).
 * </p>
 */
@ExtendWith(WorkspaceResetExtension.class)
public class GetDeltaFromInactiveBuilderTest {

	@AfterEach
	public void tearDown() {
		if (EmptyDeltaBuilder.getInstance() != null) {
			EmptyDeltaBuilder.getInstance().reset();
		}
		if (EmptyDeltaBuilder2.getInstance() != null) {
			EmptyDeltaBuilder2.getInstance().reset();
		}
	}

	@Test
	public void testGetDeltaFromBuilderNotRunning() throws CoreException {
		setAutoBuilding(false);
		IProject project = getWorkspace().getRoot().getProject("GetDeltaProject");
		createInWorkspace(project);
		updateProjectDescription(project) //
				.addingCommand(EmptyDeltaBuilder.BUILDER_NAME).withTestBuilderId("Build1") //
				.andCommand(EmptyDeltaBuilder2.BUILDER_NAME).withTestBuilderId("Build2").apply();

		// initial build to create builder instances and last built states
		project.build(IncrementalProjectBuilder.FULL_BUILD, createTestMonitor());
		EmptyDeltaBuilder finishedBuilder = EmptyDeltaBuilder.getInstance();
		EmptyDeltaBuilder2 runningBuilder = EmptyDeltaBuilder2.getInstance();
		assertNotNull(finishedBuilder);
		assertNotNull(runningBuilder);

		// change something so that there is a non empty delta for the next build
		IFile file = project.getFile("file.txt");
		createInWorkspace(file);

		AtomicReference<IResourceDelta> ownDelta = new AtomicReference<>();
		AtomicReference<IResourceDelta> foreignDelta = new AtomicReference<>();
		AtomicBoolean treeImmutableBefore = new AtomicBoolean(true);
		AtomicBoolean treeImmutableAfter = new AtomicBoolean(true);
		AtomicBoolean secondBuilderCalled = new AtomicBoolean();

		BuilderRuleCallback finishedCallback = new BuilderRuleCallback();
		finishedBuilder.setRuleCallback(finishedCallback);
		runningBuilder.setRuleCallback(new BuilderRuleCallback() {
			@Override
			public IProject[] build(int kind, Map<String, String> args, IProgressMonitor monitor) {
				secondBuilderCalled.set(true);
				Workspace workspace = (Workspace) getWorkspace();
				treeImmutableBefore.set(workspace.getElementTree().isImmutable());
				// simulates a background job of the first builder asking for a delta
				// after the first builder's build() method returned
				foreignDelta.set(finishedBuilder.getDelta(project));
				treeImmutableAfter.set(workspace.getElementTree().isImmutable());
				// the running builder itself must still get its delta
				ownDelta.set(getDelta(project));
				return new IProject[0];
			}
		});
		project.build(IncrementalProjectBuilder.INCREMENTAL_BUILD, createTestMonitor());

		assertNotNull(finishedCallback.builder, "first builder was not called");
		assertTrue(secondBuilderCalled.get(), "second builder was not called");
		assertFalse(treeImmutableBefore.get(), "workspace tree should be open during build");
		assertNotNull(ownDelta.get(), "running builder must get its delta");
		assertNotNull(ownDelta.get().findMember(file.getProjectRelativePath()),
				"delta of running builder must contain the change");
		assertFalse(treeImmutableAfter.get(),
				"workspace tree is immutable after getDelta() call of a builder which is not running");
		assertNull(foreignDelta.get(), "builder which is not running must not get a delta");
	}

	@Test
	public void testGetDeltaAfterBuildFinished() throws CoreException {
		setAutoBuilding(false);
		IProject project = getWorkspace().getRoot().getProject("GetDeltaProject2");
		createInWorkspace(project);
		updateProjectDescription(project).addingCommand(EmptyDeltaBuilder.BUILDER_NAME).withTestBuilderId("Build1")
				.apply();
		project.build(IncrementalProjectBuilder.FULL_BUILD, createTestMonitor());
		EmptyDeltaBuilder builder = EmptyDeltaBuilder.getInstance();
		assertNotNull(builder);

		createInWorkspace(project.getFile("file.txt"));
		project.build(IncrementalProjectBuilder.INCREMENTAL_BUILD, createTestMonitor());

		// no build is running anymore
		assertNull(builder.getDelta(project));
	}
}
