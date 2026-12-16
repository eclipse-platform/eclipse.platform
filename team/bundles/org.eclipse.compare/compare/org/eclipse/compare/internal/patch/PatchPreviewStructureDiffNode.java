/*******************************************************************************
 * Copyright (c) 2026 Andrey Loskutov and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Andrey Loskutov <loskutov@gmx.de> - initial API and implementation
 *******************************************************************************/
package org.eclipse.compare.internal.patch;

import org.eclipse.compare.ITypedElement;
import org.eclipse.compare.structuremergeviewer.DiffNode;
import org.eclipse.compare.structuremergeviewer.IDiffContainer;

/**
 * Structure difference node computed for a patch preview input (patch result
 * on the left side, local content on the right side).
 * <p>
 * The sides of such node contain only document ranges of the structure, so
 * this type preserves the patch preview identity of the original input for
 * viewers that show the selected structure member, see
 * {@link org.eclipse.compare.internal.Utilities#isPatchResultOnLeft(Object)}.
 */
public class PatchPreviewStructureDiffNode extends DiffNode {

	public PatchPreviewStructureDiffNode(IDiffContainer parent, int kind, ITypedElement ancestor, ITypedElement left,
			ITypedElement right) {
		super(parent, kind, ancestor, left, right);
	}
}
