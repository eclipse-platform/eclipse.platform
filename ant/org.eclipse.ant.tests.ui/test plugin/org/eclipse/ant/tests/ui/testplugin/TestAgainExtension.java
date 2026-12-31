/*******************************************************************************
 *  Copyright (c) 2026 Vector Informatik GmbH and others.
 *
 *  This program and the accompanying materials
 *  are made available under the terms of the Eclipse Public License 2.0
 *  which accompanies this distribution, and is available at
 *  https://www.eclipse.org/legal/epl-2.0/
 *
 *  SPDX-License-Identifier: EPL-2.0
 *******************************************************************************/
package org.eclipse.ant.tests.ui.testplugin;

import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.TestExecutionExceptionHandler;

/**
 * Executes the test again multiple times in case a {@link TestAgainException}
 * is thrown.
 */
class TestAgainExtension implements TestExecutionExceptionHandler {

	private static final int MAX_ATTEMPTS = 5;

	@Override
	public void handleTestExecutionException(ExtensionContext context, Throwable throwable) throws Throwable {
		Throwable failure = throwable;
		for (int attempt = 1; failure instanceof TestAgainException && attempt < MAX_ATTEMPTS; attempt++) {
			System.out.println(String.format("%s failed attempt %s. Re-testing.", context.getDisplayName(), attempt)); //$NON-NLS-1$
			failure.printStackTrace();
			try {
				// Builds need the UI thread for their console, so the test must not block it
				RunInSeparateThreadExtension.runInSeparateThread(() -> context.getExecutableInvoker()
						.invoke(context.getRequiredTestMethod(), context.getRequiredTestInstance()));
				return;
			} catch (Throwable e) {
				if (e != throwable) {
					e.addSuppressed(throwable);
				}
				failure = e;
			}
		}
		throw failure;
	}

}
