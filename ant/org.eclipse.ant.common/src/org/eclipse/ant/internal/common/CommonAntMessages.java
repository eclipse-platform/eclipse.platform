/*******************************************************************************
 * Copyright (c) 2026 Jörn Guy Süß and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Jörn Guy Süß - initial API and implementation
 *******************************************************************************/
package org.eclipse.ant.internal.common;

import java.util.MissingResourceException;
import java.util.ResourceBundle;

/**
 * Message texts of this bundle. Does not depend on OSGi, as the code runs in a separate JVM too.
 */
class CommonAntMessages {

	private static final String BUNDLE_NAME = "org.eclipse.ant.internal.common.CommonAntMessages"; //$NON-NLS-1$

	private static final ResourceBundle RESOURCE_BUNDLE = ResourceBundle.getBundle(BUNDLE_NAME);

	private CommonAntMessages() {
	}

	static String getString(String key) {
		try {
			return RESOURCE_BUNDLE.getString(key);
		}
		catch (MissingResourceException e) {
			return '!' + key + '!';
		}
	}
}
