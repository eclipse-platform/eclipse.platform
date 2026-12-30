/*******************************************************************************
 * Copyright (c) 2021 Kichwa Coders Canada Inc. and others.
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *******************************************************************************/
package org.eclipse.terminal.internal.emulator;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.eclipse.swt.graphics.RGB;
import org.eclipse.terminal.connector.ITerminalConnector;
import org.eclipse.terminal.connector.TerminalState;
import org.eclipse.terminal.control.TerminalTitleRequestor;
import org.eclipse.terminal.internal.control.impl.ITerminalControlForText;
import org.eclipse.terminal.model.TerminalColor;

public class MockTerminalControlForText implements ITerminalControlForText {
	private List<String> allTitles = new ArrayList<>();

	@Override
	public TerminalState getState() {
		throw new UnsupportedOperationException();
	}

	@Override
	public void setState(TerminalState state) {
		throw new UnsupportedOperationException();
	}

	@Override
	public void setTerminalTitle(String title, TerminalTitleRequestor requestor) {
		if (requestor == TerminalTitleRequestor.ANSI) {
			allTitles.add(title);
		}
	}

	public List<String> getAllTitles() {
		return Collections.unmodifiableList(allTitles);
	}

	@Override
	public ITerminalConnector getTerminalConnector() {
		return null;
	}

	@Override
	public OutputStream getOutputStream() {
		return output;
	}

	private final ByteArrayOutputStream output = new ByteArrayOutputStream();

	/** @return what the emulator sent back (reports), and forgets it */
	public String takeOutput() {
		String sent = output.toString(StandardCharsets.UTF_8);
		output.reset();
		return sent;
	}

	private boolean cursorShown = true;
	private boolean bracketedPaste;

	@Override
	public void showCursor(boolean show) {
		cursorShown = show;
	}

	public boolean isCursorShown() {
		return cursorShown;
	}

	private boolean synchronizedOutput;

	@Override
	public void enableSynchronizedOutput(boolean redrawing) {
		synchronizedOutput = redrawing;
	}

	public boolean isSynchronizedOutput() {
		return synchronizedOutput;
	}

	@Override
	public void enableBracketedPaste(boolean enable) {
		bracketedPaste = enable;
	}

	public boolean isBracketedPaste() {
		return bracketedPaste;
	}

	private int mouseMode;
	private boolean sgrMouse;

	@Override
	public void enableMouseReporting(int mode) {
		mouseMode = mode;
	}

	public int getMouseMode() {
		return mouseMode;
	}

	@Override
	public void enableSgrMouseEncoding(boolean enable) {
		sgrMouse = enable;
	}

	public boolean isSgrMouseEncoding() {
		return sgrMouse;
	}

	private final Map<TerminalColor, RGB> reportedColors = new EnumMap<>(TerminalColor.class);

	public void setReportedColor(TerminalColor color, RGB rgb) {
		reportedColors.put(color, rgb);
	}

	@Override
	public RGB getReportedColor(TerminalColor color) {
		return reportedColors.get(color);
	}

	private boolean applicationCursorKeys;

	@Override
	public void enableApplicationCursorKeys(boolean enable) {
		applicationCursorKeys = enable;
	}

	public boolean isApplicationCursorKeys() {
		return applicationCursorKeys;
	}

}
