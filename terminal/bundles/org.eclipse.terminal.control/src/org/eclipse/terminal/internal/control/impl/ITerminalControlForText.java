/*******************************************************************************
 * Copyright (c) 2006, 2018 Wind River Systems, Inc. and others.
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * Contributors:
 * Michael Scharf (Wind River) - initial API and implementation
 * Martin Oberhuber (Wind River) - fixed copyright headers and beautified
 * Anton Leherbauer (Wind River) - [458398] Add support for normal/application cursor keys mode
 *******************************************************************************/
package org.eclipse.terminal.internal.control.impl;

import java.io.OutputStream;

import org.eclipse.swt.graphics.RGB;
import org.eclipse.terminal.connector.ITerminalConnector;
import org.eclipse.terminal.connector.TerminalState;
import org.eclipse.terminal.control.TerminalTitleRequestor;
import org.eclipse.terminal.model.TerminalColor;

/**
 * need a better name!
 * @author Michael Scharf
 *
 */
public interface ITerminalControlForText {

	TerminalState getState();

	void setState(TerminalState state);

	/**
	 * Set the title of the terminal.
	 *
	 * @param title Termianl title.
	 * @param requestor Item that requests terminal title update.
	 */
	void setTerminalTitle(String title, TerminalTitleRequestor requestor);

	ITerminalConnector getTerminalConnector();

	OutputStream getOutputStream();

	/**
	 * Enable/disable Application Cursor Keys mode (DECCKM)
	 * @param enable
	 */
	void enableApplicationCursorKeys(boolean enable);

	/**
	 * A program that asks for bracketed paste (CSI ?2004) wants pasted text marked
	 * as such, so that it can take it as text rather than as something typed.
	 */
	default void enableBracketedPaste(boolean enable) {
	}

	/**
	 * Says a program is drawing a screen and has not finished (DEC mode 2026), so
	 * that the view does not show it half drawn.
	 *
	 * @param redrawing whether a screen is being drawn
	 */
	default void enableSynchronizedOutput(boolean redrawing) {
	}

	/**
	 * Shows or hides the cursor at the program's request (DEC mode 25).
	 *
	 * @param show whether the cursor is to be drawn
	 */
	default void showCursor(boolean show) {
	}

	/**
	 * A program that asks for mouse events wants them instead of the terminal's own
	 * handling of the mouse, scrolling included.
	 *
	 * @param mode 1000 (buttons), 1002 (buttons and drags), 1003 (every move), or 0 for none
	 */
	default void enableMouseReporting(int mode) {
	}

	/**
	 * SGR encoding (CSI ?1006) reports coordinates as decimal numbers instead of
	 * single bytes, which is what lets them go past column 223.
	 *
	 * @param enable whether to use it
	 */
	default void enableSgrMouseEncoding(boolean enable) {
	}

	/**
	 * The colour a program is told when it asks for one (OSC 10 and 11), as it is
	 * on the screen now, inverted colours included. Called on the thread that reads
	 * from the program.
	 *
	 * @param color {@link TerminalColor#FOREGROUND} or {@link TerminalColor#BACKGROUND}
	 * @return the colour, or null when it is not known, which leaves the question unanswered
	 */
	default RGB getReportedColor(TerminalColor color) {
		return null;
	}

}
