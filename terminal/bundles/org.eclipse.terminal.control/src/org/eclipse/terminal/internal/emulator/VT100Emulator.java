/*******************************************************************************
 * Copyright (c) 2003, 2021 Wind River Systems, Inc. and others.
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Initial Contributors:
 * The following Wind River employees contributed to the Terminal component
 * that contains this file: Chris Thew, Fran Litterio, Stephen Lamb,
 * Helmut Haigermoser and Ted Williams.
 *
 * Contributors:
 * Michael Scharf (Wind River) - split into core, view and connector plugins
 * Martin Oberhuber (Wind River) - fixed copyright headers and beautified
 * Michael Scharf (Wind River) - [209746] There are cases where some colors not displayed correctly
 * Martin Oberhuber (Wind River) - [168197] Fix Terminal for CDC-1.1/Foundation-1.1
 * Michael Scharf (Wind River) - [262996] get rid of TerminalState.OPENED
 * Martin Oberhuber (Wind River) - [334969] Fix multi-command SGR sequence
 * Kris De Volder (VMWare) - [392107] Switched interpretation for ESC[0K and ESC[1K sequences
 * Martin Oberhuber (Wind River) - [401386] Regression: No header on top due to incorrect ESC[K interpretation
 * Martin Oberhuber (Wind River) - [401480] Handle ESC[39;49m and ESC[G
 * Anton Leherbauer (Wind River) - [433751] Add option to enable VT100 line wrapping mode
 * Anton Leherbauer (Wind River) - [458218] Add support for ANSI insert mode
 * Anton Leherbauer (Wind River) - [458398] Add support for normal/application cursor keys mode
 * Anton Leherbauer (Wind River) - [458402] Add support for scroll up/down and scroll region
 *******************************************************************************/
package org.eclipse.terminal.internal.emulator;

import static org.eclipse.terminal.model.TerminalColor.BLACK;
import static org.eclipse.terminal.model.TerminalColor.BLUE;
import static org.eclipse.terminal.model.TerminalColor.CYAN;
import static org.eclipse.terminal.model.TerminalColor.GREEN;
import static org.eclipse.terminal.model.TerminalColor.MAGENTA;
import static org.eclipse.terminal.model.TerminalColor.RED;
import static org.eclipse.terminal.model.TerminalColor.WHITE;
import static org.eclipse.terminal.model.TerminalColor.YELLOW;

import java.io.IOException;
import java.io.OutputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Locale;
import java.util.function.IntConsumer;

import org.eclipse.core.runtime.Platform;
import org.eclipse.swt.events.ControlEvent;
import org.eclipse.swt.events.ControlListener;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.terminal.connector.ITerminalConnector;
import org.eclipse.terminal.connector.Logger;
import org.eclipse.terminal.control.TerminalTitleRequestor;
import org.eclipse.terminal.internal.control.impl.ITerminalControlForText;
import org.eclipse.terminal.model.ITerminalTextData;
import org.eclipse.terminal.model.TerminalColor;
import org.eclipse.terminal.model.TerminalStyle;

/**
 * This class processes character data received from the remote host and
 * displays it to the user using the Terminal view's StyledText widget. This
 * class processes ANSI control characters, including NUL, backspace, carriage
 * return, linefeed, and a subset of ANSI escape sequences sufficient to allow
 * use of screen-oriented applications, such as vi, Emacs, and any GNU
 * readline-enabled application (Bash, bc, ncftp, etc.).
 */
public class VT100Emulator implements ControlListener {
	/** This is a character processing state: Initial state. */
	/** the largest value a parameter of a control sequence takes, as in xterm (MAX_I_PARAM) */
	private static final int MAX_PARAMETER = 65535;

	private static final int ANSISTATE_INITIAL = 0;

	/** This is a character processing state: We've seen an escape character. */
	private static final int ANSISTATE_ESCAPE = 1;

	/**
	 * This is a character processing state: We've seen a '[' after an escape
	 * character. Expecting a parameter character or a command character next.
	 */
	private static final int ANSISTATE_EXPECTING_PARAMETER_OR_COMMAND = 2;

	/**
	 * This is a character processing state: We've seen a ']' after an escape
	 * character. We are now expecting an operating system command that
	 * reprograms an intelligent terminal.
	 */
	private static final int ANSISTATE_EXPECTING_OS_COMMAND = 3;

	/**
	 * This is a character processing state: We've seen a '[?' after an escape
	 * character. Expecting a parameter character or a command character next.
	 */
	private static final int ANSISTATE_EXPECTING_OS_COMMAND_END = 6;
	private static final int ANSISTATE_EXPECTING_DEC_PRIVATE_COMMAND = 4;

	/**
	 * This is a character processing state: We've seen one of ()*+-./ after an escape
	 * character. Expecting a character set designation character.
	 */
	private static final int ANSISTATE_EXPECTING_CHARSET_DESIGNATION = 5;

	/**
	 * For cases where the OSC (OS Command) ends with a multi-byte ST (i.e. ESC \)
	 * we use this extra state.
	 */

	/**
	 * This is a character processing state: a control sequence we do not support
	 * (one with an intermediate byte or a private marker other than '?'). Its
	 * characters are dropped up to its final character.
	 */
	private static final int ANSISTATE_IGNORING_COMMAND = 7;

	/**
	 * This is a character processing state: an escape with intermediate bytes
	 * (0x20-0x2F), such as "ESC # 8". Its characters are dropped up to its final
	 * character.
	 */
	private static final int ANSISTATE_IGNORING_ESCAPE = 8;

	/**
	 * This is a character processing state: a DCS, SOS, PM or APC string ("ESC P",
	 * "ESC X", "ESC ^", "ESC _"). None is supported, so the string is dropped up
	 * to the ESC of its terminating ST.
	 */
	private static final int ANSISTATE_IGNORING_STRING = 9;

	/**
	 * This field holds the current state of the Finite TerminalState Automaton (FSA)
	 * that recognizes ANSI escape sequences.
	 *
	 * @see #processNewText()
	 */
	private int ansiState = ANSISTATE_INITIAL;

	/**
	 * This field holds a reference to the {@link TerminalControl} object that
	 * instantiates this class.
	 */
	private final ITerminalControlForText terminal;

	/**
	 * This field holds a reference to the StyledText widget that is used to
	 * display text to the user.
	 */
	final private IVT100EmulatorBackend text;

	/** whether a program asked for the alternate screen (47, 1047 or 1049) */
	private boolean alternateScreen;

	/**
	 * Origin mode (DECOM, CSI ? 6 h): line numbers in cursor positions and reports
	 * count from the top of the scroll region, and the cursor stays in it.
	 */
	private boolean originMode;

	/**
	 * Character sets, as far as they are supported: whether G0 and G1 hold DEC's
	 * special graphics (line drawing, "ESC ( 0", "ESC ) 0") rather than ASCII, and
	 * which of the two SI and SO have invoked (GL).
	 */
	private final boolean[] lineDrawing = new boolean[2];
	private int invokedCharset;

	/** G0 or G1, while an "ESC (" or "ESC )" waits for its final character; -1 for the others */
	private int designatedCharset;
	/** whether the set being designated has an intermediate byte in its name */
	private boolean namedCharset;

	/**
	 * What DECSC (ESC 7) saves, all of it together: the cursor, a pending wrap, the
	 * rendition, the origin mode and the character sets. Saved whole and restored
	 * whole, so that nothing of it can be left behind by a reset.
	 */
	private record Saved(int line, int column, boolean wrapPending, TerminalStyle style, boolean originMode,
			boolean lineDrawing0, boolean lineDrawing1, int invokedCharset) {
	}

	/**
	 * The slots of ESC 7, one per screen as in xterm: [0] on the normal screen, [1] on
	 * the alternate one, so a full screen program saving its cursor does not overwrite
	 * the one the shell saved; and [2], what CSI ? 1049 h saved, the cursor of which
	 * the backend keeps: leaving the alternate screen puts the normal screen's modes
	 * back without touching what ESC 7 saved there. Null for nothing saved.
	 */
	private static final int SCREEN_SWITCH = 2;
	private final Saved[] saved = new Saved[3];

	/** the tab stops, one bit per column; one every 8 columns until a program sets its own */
	private final BitSet tabStops = new BitSet();
	private int tabStopsColumns;
	/** whether a program cleared every stop (TBC 3): the columns the terminal gains then get none */
	private boolean programTabStops;

	/** the last character written; null after anything else */
	private String lastGraphic;
	/** what REP (CSI Ps b) repeats: the last character written before the ESC of its sequence */
	private String repeatable;

	/** the private marker of the control sequence being read, '?' or '>' */
	private char ansiMarker;

	/**
	 * the intermediate byte of the control sequence being ignored, when it is its only
	 * byte besides the final one, as the '!' of DECSTR (CSI ! p); 0 otherwise
	 */
	private char csiIntermediate;

	/** the first intermediate byte of the escape being read, as the '#' of "ESC # 8" */
	private char escapeIntermediate;

	/**
	 * This field holds an array of StringBuffer objects, each of which is one
	 * parameter from the current ANSI escape sequence. For example, when
	 * parsing the escape sequence "\e[20;10H", this array holds the strings
	 * "20" and "10".
	 */
	private final StringBuffer[] ansiParameters = new StringBuffer[16];

	/**
	 * This field holds the OS-specific command found in an escape sequence of
	 * the form "\e]...\u0007".
	 */
	private final StringBuffer ansiOsCommand = new StringBuffer(128);

	/**
	 * This field holds the index of the next unused element of the array stored
	 * in field {@link #ansiParameters}.
	 */
	private int nextAnsiParameter = 0;

	Reader fReader;

	boolean fCrAfterNewLine;

	/**
	 * The constructor.
	 */
	public VT100Emulator(ITerminalTextData data, ITerminalControlForText terminal, Reader reader) {
		super();

		Logger.log("entered"); //$NON-NLS-1$

		this.terminal = terminal;

		for (int i = 0; i < ansiParameters.length; ++i) {
			ansiParameters[i] = new StringBuffer();
		}
		setInputStreamReader(reader);
		if (Platform.getDebugBoolean(Logger.TRACE_DEBUG_LOG_VT100BACKEND)) {
			text = new VT100BackendTraceDecorator(new VT100EmulatorBackend(data), System.out);
		} else {
			text = new VT100EmulatorBackend(data);
		}

		//		text.setDimensions(24, 80);
		TerminalStyle style = TerminalStyle.getDefaultStyle();
		text.setDefaultStyle(style);
		text.setStyle(style);
	}

	/**
	 * Set the reader that this Terminal gets its input from.
	 *
	 * The reader can be changed while the Terminal is running, but a change of
	 * the reader likely loses some characters which have not yet been fully
	 * read. Changing the reader can be done in order to change the selected
	 * Encoding, though. This is typically done when the Terminal is
	 * constructed, i.e. before it really starts operation; or, when the user
	 * manually selects a different encoding and thus doesn't care about losing
	 * old characters.
	 *
	 * @param reader the new Reader
	 */
	public void setInputStreamReader(Reader reader) {
		fReader = reader;
	}

	/**
	 * @see IVT100EmulatorBackend#setBufferLineLimit(int)
	 */
	public void setBufferLineLimit(int bufferLineLimit) {
		text.setBufferLineLimit(bufferLineLimit);
	}

	/** @return the lines of the screen, which are the last lines of the text */
	public int getLines() {
		return text.getLines();
	}

	/**
	 * @see IVT100EmulatorBackend#getBufferLineLimit()
	 */
	public int getBufferLineLimit() {
		return text.getBufferLineLimit();
	}

	/** @return the ESC 7 slot of the screen in use */
	private int cursorSlot() {
		return alternateScreen ? 1 : 0;
	}

	private void save(int slot) {
		saved[slot] = new Saved(relativeCursorLine(), getCursorColumn(), text.isWrapPending(), text.getStyle(),
				originMode, lineDrawing[0], lineDrawing[1], invokedCharset);
	}

	/**
	 * @return what the slot holds, or what ESC 8 brings back when nothing was saved
	 *         there: the home position and the defaults, the rendition too (xterm)
	 */
	private Saved saved(int slot) {
		return saved[slot] != null ? saved[slot]
				: new Saved(0, 0, false, text.getDefaultStyle(), false, false, false, 0);
	}

	/** what DECSC saves besides the cursor, put back: rendition, origin mode, character sets */
	private void restoreModes(int slot) {
		Saved s = saved(slot);
		text.setStyle(s.style());
		originMode = s.originMode();
		lineDrawing[0] = s.lineDrawing0();
		lineDrawing[1] = s.lineDrawing1();
		invokedCharset = s.invokedCharset();
	}

	private void saveCursor() {
		save(cursorSlot());
	}

	private void restoreCursor() {
		Saved s = saved(cursorSlot());
		restoreModes(cursorSlot());
		int line = s.line();
		if (originMode) { // in origin mode the cursor comes back inside the region, as in xterm
			line = Math.max(text.getScrollRegionTop(), Math.min(text.getScrollRegionBottom(), line));
		}
		moveCursor(line, s.column());
		text.setWrapPending(s.wrapPending());
	}

	public void setDimensions(int lines, int cols) {
		text.setDimensions(lines, cols);
		ITerminalConnector telnetConnection = getConnector();
		if (telnetConnection != null) {
			telnetConnection.setTerminalSize(text.getColumns(), text.getLines());
		}

	}

	/**
	 * This method performs clean up when this VT100Emulator object is no longer
	 * needed. After calling this method, no other method on this object should
	 * be called.
	 */
	public void dispose() {
	}

	/**
	 * This method is required by interface ControlListener. It allows us to
	 * know when the StyledText widget is moved.
	 */
	@Override
	public void controlMoved(ControlEvent event) {
		Logger.log("entered"); //$NON-NLS-1$
		// Empty.
	}

	/**
	 * This method is required by interface ControlListener. It allows us to
	 * know when the StyledText widget is resized.
	 */
	@Override
	public void controlResized(ControlEvent event) {
		Logger.log("entered"); //$NON-NLS-1$
		adjustTerminalDimensions();
	}

	/**
	 * This method erases all text from the Terminal view.
	 */
	public void clearTerminal() {
		Logger.log("entered"); //$NON-NLS-1$
		text.clearAll();
	}

	/**
	 * This method is called when the user changes the Terminal view's font. We
	 * attempt to recompute the pixel width of the new font's characters and fix
	 * the terminal's dimensions.
	 */
	public void fontChanged() {
		Logger.log("entered"); //$NON-NLS-1$

		if (text != null) {
			adjustTerminalDimensions();
		}
	}

	//	/**
	//	 * This method executes in the Display thread to process data received from
	//	 * the remote host by class {@link org.eclipse.internal.terminal.telnet.TelnetConnection} and
	//	 * other implementors of {@link ITerminalConnector}, like the
	//	 * SerialPortHandler.
	//	 * <p>
	//	 * These connectors write text to the terminal's buffer through
	//	 * {@link TerminalControl#writeToTerminal(String)} and then have
	//	 * this run method executed in the display thread. This method
	//	 * must not execute at the same time as methods
	//	 * {@link #setNewText(StringBuffer)} and {@link #clearTerminal()}.
	//	 * <p>
	//	 * IMPORTANT: This method must be called in strict alternation with method
	//	 * {@link #setNewText(StringBuffer)}.
	//	 * <p>
	//	 */
	public void processText() {
		try {
			// Find the width and height of the terminal, and resize it to display an
			// integral number of lines and columns.

			adjustTerminalDimensions();

			// Restore the caret offset, process and display the new text, then save
			// the caret offset. See the documentation for field caretOffset for
			// details.

			// ISSUE: Is this causing the scroll-to-bottom-on-output behavior?

			try {
				processNewText();
			} catch (IOException e) {
				Logger.logException(e);
			}

		} catch (Exception ex) {
			Logger.logException(ex);
		}
	}

	/**
	 * This method scans the newly received text, processing ANSI control
	 * characters and escape sequences and displaying normal text.
	 * @throws IOException
	 */
	private void processNewText() throws IOException {
		Logger.log("entered"); //$NON-NLS-1$

		// Scan the newly received text.

		while (hasNextChar()) {
			char character = getNextChar();

			// as in DEC's terminals: CAN and SUB cancel a sequence, and inside an escape
			// or control sequence ESC starts a new one and the other controls run in place
			if (character == '\u0018' || character == '\u001a') {
				ansiState = ANSISTATE_INITIAL;
				continue;
			}
			if (isControl(character) && isInSequence()) {
				if (character == '\u001b') {
					ansiState = ANSISTATE_ESCAPE;
				} else {
					processControlCharacter(character);
				}
				continue;
			}

			if (ansiState == ANSISTATE_INITIAL && isControl(character)) {
				// the one place a character stops being the last one written: a control, or
				// the ESC of a sequence, which may be the REP repeating it
				repeatable = lastGraphic;
				lastGraphic = null;
			}

			switch (ansiState) {
			case ANSISTATE_INITIAL:
				if (character == '\u001b') {
					ansiState = ANSISTATE_ESCAPE; // Escape.
				} else if (isControl(character)) {
					processControlCharacter(character);
				} else {
					processNonControlCharacters(character);
				}
				break;

			case ANSISTATE_ESCAPE:
				// We've seen an escape character. Here, we process the character
				// immediately following the escape.

				switch (character) {
				case '[':
					ansiState = ANSISTATE_EXPECTING_PARAMETER_OR_COMMAND;
					nextAnsiParameter = 0;
					ansiMarker = 0;
					csiIntermediate = 0;

					// Erase the parameter strings in preparation for optional
					// parameter characters.

					for (int i = 0; i < ansiParameters.length; ++i) {
						ansiParameters[i].delete(0, ansiParameters[i].length());
					}
					break;

				case ']':
					ansiState = ANSISTATE_EXPECTING_OS_COMMAND;
					ansiOsCommand.delete(0, ansiOsCommand.length());
					break;

				case ')':
				case '(':
				case '*':
				case '+':
				case '-':
				case '.':
				case '/':
					ansiState = ANSISTATE_EXPECTING_CHARSET_DESIGNATION;
					// ESC - designates a 96-character set into G1: it replaces G1, but none of
					// those sets is line drawing
					designatedCharset = character == '(' ? 0 : character == ')' || character == '-' ? 1 : -1;
					namedCharset = character == '-';
					break;

				case 'D':
					// Index (IND): down a line, scrolling at the bottom margin
					ansiState = ANSISTATE_INITIAL;
					processNewline();
					break;

				case 'E':
					// Next Line (NEL)
					ansiState = ANSISTATE_INITIAL;
					processNewline();
					processCarriageReturn();
					break;

				case 'H':
					// Horizontal Tab Set (HTS)
					ansiState = ANSISTATE_INITIAL;
					ensureTabStops();
					tabStops.set(getCursorColumn());
					break;

				case '7':
					// Save cursor position and character attributes

					ansiState = ANSISTATE_INITIAL;
					saveCursor();
					break;

				case '8':
					// Restore cursor and attributes to previously saved
					// position

					ansiState = ANSISTATE_INITIAL;
					restoreCursor();
					break;

				case 'c':
					// Reset the terminal
					ansiState = ANSISTATE_INITIAL;
					resetTerminal();
					break;

				case 'M':
					// Reverse line feed
					ansiState = ANSISTATE_INITIAL;
					text.processReverseLineFeed();
					break;

				case 'P': // DCS
				case 'X': // SOS
				case '^': // PM
				case '_': // APC
					ansiState = ANSISTATE_IGNORING_STRING;
					Logger.log("Ignoring unsupported string: escape '" + character + "'"); //$NON-NLS-1$ //$NON-NLS-2$
					break;

				case '\\':
					// ST, the end of a string we have dropped
					ansiState = ANSISTATE_INITIAL;
					break;

				default:
					if (isIntermediate(character)) {
						ansiState = ANSISTATE_IGNORING_ESCAPE;
						escapeIntermediate = character;
					} else {
						ansiState = ANSISTATE_INITIAL;
						Logger.log("Unsupported escape sequence: escape '" + character + "'"); //$NON-NLS-1$ //$NON-NLS-2$
					}
					break;
				}
				break;

			case ANSISTATE_EXPECTING_PARAMETER_OR_COMMAND:
				// characters `<=>?` mark private commands, before any parameter; DEC's
				// '?' ones and the '>' of the secondary device attributes are supported
				if (isPrivateMarker(character)) {
					boolean first = nextAnsiParameter == 0 && ansiParameters[0].length() == 0;
					if (first && (character == '?' || character == '>')) {
						ansiState = ANSISTATE_EXPECTING_DEC_PRIVATE_COMMAND;
						ansiMarker = character;
					} else {
						ansiState = ANSISTATE_IGNORING_COMMAND;
					}
					break;
				}

				// Parameters can appear after the '[' in an escape sequence, but they
				// are optional.

				if (isFinal(character)) {
					ansiState = ANSISTATE_INITIAL;
					processAnsiCommandCharacter(character);
				} else if (isIntermediate(character)) {
					// an intermediate byte: of the commands with one, only DECSTR is run
					ansiState = ANSISTATE_IGNORING_COMMAND;
					boolean noParameters = nextAnsiParameter == 0 && ansiParameters[0].length() == 0;
					csiIntermediate = noParameters ? character : 0;
				} else {
					processAnsiParameterCharacter(character);
				}
				break;

			case ANSISTATE_EXPECTING_OS_COMMAND:
				// BEL or ST (ESC \\) ends it; the other controls in it are dropped
				if (character == '\u0007') {
					ansiState = ANSISTATE_INITIAL;
					processAnsiOsCommand("\u0007"); //$NON-NLS-1$
				} else if (character == '\u001b') {
					ansiState = ANSISTATE_EXPECTING_OS_COMMAND_END;
				} else if (!isControl(character)) {
					ansiOsCommand.append(character);
				}
				break;

			case ANSISTATE_EXPECTING_OS_COMMAND_END:
				if (character == '\\') {
					ansiState = ANSISTATE_INITIAL;
					processAnsiOsCommand("\u001b\\"); //$NON-NLS-1$
				} else {
					// not an ST: the command is dropped, and the ESC starts a new sequence,
					// as in the strings that are ignored
					ansiState = ANSISTATE_ESCAPE;
					pushBackChar(character);
				}
				break;

			case ANSISTATE_EXPECTING_DEC_PRIVATE_COMMAND:
				// Parameters can appear after the '[?' in an escape sequence, but they
				// are optional.

				if (isFinal(character)) {
					ansiState = ANSISTATE_INITIAL;
					if (ansiMarker == '?') {
						processDecPrivateCommandCharacter(character);
					} else if (character == 'c' && isAnsiParameterDefault(0)) {
						// Secondary Device Attributes (DA2), CSI > c or CSI > 0 c
						sendReply("\u001b[>0;0;0c"); //$NON-NLS-1$
					} else {
						Logger.log("Ignoring unsupported control sequence: CSI >" + character); //$NON-NLS-1$
					}
				} else if (isIntermediate(character)
						|| isPrivateMarker(character)) {
					// an intermediate byte (as in DECRQM, "CSI ? Ps $ p") or a misplaced marker
					ansiState = ANSISTATE_IGNORING_COMMAND;
				} else {
					processAnsiParameterCharacter(character);
				}
				break;

			case ANSISTATE_EXPECTING_CHARSET_DESIGNATION:
				if (isIntermediate(character)) {
					// an intermediate byte: a set with a longer name (ESC ( % 5, ESC ( " 4),
					// none of them line drawing
					namedCharset = true;
				} else {
					ansiState = ANSISTATE_INITIAL;
					// only DEC's special graphics differ from ASCII here; the national
					// sets are taken as ASCII, and so is the slot a longer name designates
					if (designatedCharset >= 0) {
						lineDrawing[designatedCharset] = character == '0' && !namedCharset;
					}
				}
				break;

			case ANSISTATE_IGNORING_COMMAND:
				if (isFinal(character)) {
					ansiState = ANSISTATE_INITIAL;
					if (csiIntermediate == '!' && character == 'p') {
						softReset(); // DECSTR
					} else {
						Logger.log("Ignoring unsupported control sequence ending in '" + character + "'"); //$NON-NLS-1$ //$NON-NLS-2$
					}
				} else {
					csiIntermediate = 0; // more than CSI ! p
				}
				break;

			case ANSISTATE_IGNORING_ESCAPE:
				if (isIntermediate(character)) {
					escapeIntermediate = 0; // a second intermediate byte: no sequence we run
				} else if (character >= '\u0030' && character < '\u007f') {
					ansiState = ANSISTATE_INITIAL;
					if (escapeIntermediate == '#' && character == '8') {
						screenAlignmentTest();
					} else {
						Logger.log("Unsupported escape sequence: escape '" + escapeIntermediate + character + "'"); //$NON-NLS-1$ //$NON-NLS-2$
					}
				}
				break;

			case ANSISTATE_IGNORING_STRING:
				if (character == '\u001b') {
					// the ESC of the ST; a "\\" after it ends the string, anything else
					// starts a new sequence
					ansiState = ANSISTATE_ESCAPE;
				}
				break;

			default:
				// This should never happen! If it does happen, it means there is a
				// bug in the FSA. For robustness, we return to the initial
				// state.

				Logger.log("INVALID ANSI FSA STATE: " + ansiState); //$NON-NLS-1$
				ansiState = ANSISTATE_INITIAL;
				break;
			}
		}
	}

	/** @return whether it is a C0 control or DEL, which no sequence or text holds */
	private static boolean isControl(char c) {
		return c < '\u0020' || c == '\u007f';
	}

	/** @return whether it is an intermediate byte, between the start and the end of a sequence */
	private static boolean isIntermediate(char c) {
		return c >= '\u0020' && c <= '\u002f';
	}

	/** @return whether it is a final byte, which ends a control sequence */
	private static boolean isFinal(char c) {
		return c >= '\u0040' && c <= '\u007e';
	}

	/** @return whether it is a private marker, which can open a control sequence's parameters */
	private static boolean isPrivateMarker(char c) {
		return c >= '\u003c' && c <= '\u003f';
	}

	/**
	 * @return whether we are inside an escape or control sequence, where a control
	 *         character runs without ending it. Strings (OSC and the ignored ones)
	 *         are not sequences in this sense.
	 */
	private boolean isInSequence() {
		return ansiState == ANSISTATE_ESCAPE || ansiState == ANSISTATE_EXPECTING_PARAMETER_OR_COMMAND
				|| ansiState == ANSISTATE_EXPECTING_DEC_PRIVATE_COMMAND
				|| ansiState == ANSISTATE_EXPECTING_CHARSET_DESIGNATION || ansiState == ANSISTATE_IGNORING_COMMAND
				|| ansiState == ANSISTATE_IGNORING_ESCAPE;
	}

	/**
	 * Runs a C0 control character (or DEL). The ones without a meaning here, DEL
	 * among them, are dropped, as xterm does, rather than shown.
	 */
	private void processControlCharacter(char character) {
		switch (character) {
		case '\u0007':
			processBEL(); // BEL (Control-G)
			break;

		case '\b':
			processBackspace(); // Backspace
			break;

		case '\t':
			processTab(); // Tab.
			break;

		case '\n':
		case '\u000b': // VT and FF move down as LF does, as in xterm
		case '\u000c':
			processNewline(); // Newline (Control-J)
			if (fCrAfterNewLine) {
				processCarriageReturn(); // Carriage Return (Control-M)
			}
			break;

		case '\r':
			processCarriageReturn(); // Carriage Return (Control-M)
			break;

		case '\u000e':
			invokedCharset = 1; // SO: G1
			break;

		case '\u000f':
			invokedCharset = 0; // SI: G0
			break;

		default:
			break; // NUL and the others. Ignore them.
		}
	}

	/**
	 * DECALN (ESC # 8): the screen filled with E's, the margins reset and the
	 * cursor home.
	 */
	private void screenAlignmentTest() {
		text.setScrollRegion(-1, -1);
		originMode = false;
		text.fillScreen('E');
		moveCursor(0, 0);
	}

	private void resetTerminal() {
		// a full reset (ESC c) puts the normal screen back first, history and all, as a
		// reset before a connection does; else the history stays capped away and a
		// later CSI ? 1049 l would bring back the screen from before the reset
		text.enableAlternateScreen(false);
		alternateScreen = false;
		// the style first: the screen is erased in its background
		text.setStyle(text.getDefaultStyle());
		text.eraseAll();
		text.setCursor(0, 0);
		resetModes();
	}

	/**
	 * A soft reset (DECSTR, CSI ! p), as xterm does it: the modes a program changes
	 * go back to their defaults, the screen and the history stay. A full reset does
	 * all of this and more.
	 */
	private void softReset() {
		text.setAutoWrap(true);
		text.setInsertMode(false);
		text.setScrollRegion(-1, -1);
		text.setStyle(text.getDefaultStyle());
		originMode = false;
		lineDrawing[0] = false;
		lineDrawing[1] = false;
		invokedCharset = 0;
		saved[cursorSlot()] = null;
		terminal.showCursor(true);
		terminal.enableApplicationCursorKeys(false);
	}

	/** what a full reset and a new connection put back besides the screen */
	private void resetModes() {
		softReset();
		tabStops.clear();
		tabStopsColumns = 0;
		programTabStops = false;
		lastGraphic = null;
		repeatable = null;
		// a later ESC 8 must not bring back a cursor, a pending wrap, a rendition or a
		// character set from before: every slot is as if nothing had been saved
		Arrays.fill(saved, null);
		terminal.enableBracketedPaste(false);
		terminal.enableSynchronizedOutput(false); // or the screen would stay frozen
		terminal.enableMouseReporting(0);
		terminal.enableSgrMouseEncoding(false);
	}

	/**
	 * This method is called when we have parsed an OS Command escape sequence.
	 * We support "\e]0;...\u0007", which sets the terminal title, and
	 * "\e]10;?\u0007" and "\e]11;?\u0007", which ask for the text and the
	 * background colour.
	 *
	 * @param terminator what ended the sequence, which a reply ends with too
	 */
	private void processAnsiOsCommand(String terminator) {
		if (ansiOsCommand.indexOf("10;") == 0 || ansiOsCommand.indexOf("11;") == 0) { //$NON-NLS-1$ //$NON-NLS-2$
			reportColors(terminator);
			return;
		}
		if (ansiOsCommand.length() < 2 || ansiOsCommand.charAt(0) != '0' || ansiOsCommand.charAt(1) != ';') {
			Logger.log("Ignoring unsupported ANSI OSC sequence: '" + ansiOsCommand + "'"); //$NON-NLS-1$ //$NON-NLS-2$
			return;
		}
		terminal.setTerminalTitle(ansiOsCommand.substring(2), TerminalTitleRequestor.ANSI);
	}

	/**
	 * Answers a program that asks for the colour of the text (OSC 10) or of the
	 * background (OSC 11), by which it can tell a light terminal from a dark one.
	 * As in xterm, each further parameter is about the next colour, so
	 * "10;?;?" asks for both. Setting a colour is not supported.
	 */
	private void reportColors(String terminator) {
		String[] parameters = ansiOsCommand.toString().split(";", -1); //$NON-NLS-1$
		int number = Integer.parseInt(parameters[0]);
		for (int i = 1; i < parameters.length && number <= 11; i++, number++) {
			if (!"?".equals(parameters[i])) { //$NON-NLS-1$
				Logger.log("Ignoring unsupported ANSI OSC sequence: '" + ansiOsCommand + "'"); //$NON-NLS-1$ //$NON-NLS-2$
				continue;
			}
			RGB rgb = terminal.getReportedColor(number == 10 ? TerminalColor.FOREGROUND : TerminalColor.BACKGROUND);
			if (rgb != null) {
				// 16 bits a channel, as xterm: 0xff is 0xffff
				sendReply(String.format(Locale.ROOT, "\u001b]%d;rgb:%04x/%04x/%04x%s", number, rgb.red * 0x101, //$NON-NLS-1$
						rgb.green * 0x101, rgb.blue * 0x101, terminator));
			}
		}
	}

	/**
	 * This method dispatches control to various processing methods based on the
	 * command character found in the most recently received ANSI escape
	 * sequence. This method only handles command characters that follow the
	 * ANSI standard Control Sequence Introducer (CSI), which is "\e[...", where
	 * "..." is an optional ';'-separated sequence of numeric parameters.
	 * <p>
	 */
	private void processAnsiCommandCharacter(char ansiCommandCharacter) {
		// If the width or height of the terminal is ridiculously small (one line or
		// column or less), don't even try to process the escape sequence. This avoids
		// throwing an exception (SPR 107450). The display will be messed up, but what
		// did you user expect by making the terminal so small?

		switch (ansiCommandCharacter) {
		case '@':
			// Insert character(s).
			processAnsiCommand_atsign();
			break;

		case 'A':
			// Move cursor up N lines (default 1).
			processAnsiCommand_A();
			break;

		case 'B':
			// Move cursor down N lines (default 1).
			processAnsiCommand_B();
			break;

		case 'C':
			// Move cursor forward N columns (default 1).
			processAnsiCommand_C();
			break;

		case 'D':
			// Move cursor backward N columns (default 1).
			processAnsiCommand_D();
			break;

		case 'd':
			// Line Position Absolute [row] (default = [1,column]) (VPA).
			processAnsiCommand_d();
			break;

		case 'E':
			// Move cursor to first column of Nth next line (default 1).
			processAnsiCommand_E();
			break;

		case 'F':
			// Move cursor to first column of Nth previous line (default 1).
			processAnsiCommand_F();
			break;

		case 'G':
			// Move to column N of current line (default 1).
			processAnsiCommand_G();
			break;

		case 'H':
			// Set cursor Position.
			processAnsiCommand_H();
			break;

		case 'h':
			// Reset Mode.
			processAnsiCommand_h();
			break;

		case 'J':
			// Erase part or all of display. Cursor does not move.
			processAnsiCommand_J();
			break;

		case 'K':
			// Erase in line (cursor does not move).
			processAnsiCommand_K();
			break;

		case 'L':
			// Insert line(s) (current line moves down).
			processAnsiCommand_L();
			break;

		case 'l':
			// Set Mode.
			processAnsiCommand_l();
			break;

		case 'M':
			// Delete line(s).
			processAnsiCommand_M();
			break;

		case 'm':
			// Set Graphics Rendition (SGR).
			processAnsiCommand_m();
			break;

		case 'n':
			// Device Status Report (DSR).
			processAnsiCommand_n();
			break;

		case 'P':
			// Delete character(s).
			processAnsiCommand_P();
			break;

		case 'r':
			// Set Scrolling Region.
			processAnsiCommand_r();
			break;

		case 'S':
			// Scroll up.
			processAnsiCommand_S();
			break;

		case 'T':
			// Scroll down.
			processAnsiCommand_T();
			break;

		case 'X':
			// Erase character.
			processAnsiCommand_X();
			break;

		case 'Z':
			// Cursor Backward Tabulation (CBT)
			for (int i = Math.min(getAnsiCount(0), text.getColumns()); i > 0; i--) {
				moveCursor(relativeCursorLine(), previousTabStop(getCursorColumn()));
			}
			break;

		case 'I':
			// Cursor Forward Tabulation (CHT)
			for (int i = Math.min(getAnsiCount(0), text.getColumns()); i > 0; i--) {
				processTab();
			}
			break;

		case 'b':
			// Repeat the preceding graphic character (REP)
			if (repeatable != null) {
				String c = repeatable;
				// written as often as asked, as in xterm: what scrolls off goes into the
				// history. The count is MAX_PARAMETER at most
				displayNewText(c.repeat(getAnsiCount(0)));
				lastGraphic = c;
			}
			break;

		case 'c':
			// Primary Device Attributes (DA1): a VT100 with advanced video, as xterm in VT100 mode
			if (isAnsiParameterDefault(0)) {
				sendReply("\u001b[?1;2c"); //$NON-NLS-1$
			}
			break;

		case 'f':
			// Horizontal and Vertical Position (HVP), as CUP
			processAnsiCommand_H();
			break;

		case 'g':
			// Tab Clear (TBC): 0 the stop at the cursor, 3 all of them
			ensureTabStops();
			if (getAnsiParameter(0) == 3) {
				tabStops.clear();
				programTabStops = true;
			} else if (isAnsiParameterDefault(0)) {
				tabStops.clear(getCursorColumn());
			}
			break;

		case 's':
			// Save cursor (SCOSC), as ESC 7
			saveCursor();
			break;

		case 'u':
			// Restore cursor (SCORC), as ESC 8
			restoreCursor();
			break;

		default:
			Logger.log("Ignoring unsupported ANSI command character: '" + //$NON-NLS-1$
					ansiCommandCharacter + "'"); //$NON-NLS-1$
			break;
		}
	}

	/**
	 * This method dispatches control to various processing methods based on the
	 * command character found in the most recently received DEC private mode escape
	 * sequence. This method only handles command characters that follow the
	 * control sequence CSI ?
	 */
	private void processDecPrivateCommandCharacter(char commandCharacter) {
		switch (commandCharacter) {
		case 'h':
			// DEC Private Mode Set (DECSET)
			processDecPrivateCommand_h();
			break;

		case 'l':
			// DEC Private Mode Reset (DECRST)
			processDecPrivateCommand_l();
			break;

		default:
			Logger.log("Ignoring unsupported DEC private command character: '" + //$NON-NLS-1$
					commandCharacter + "'"); //$NON-NLS-1$
			break;
		}
	}

	/**
	 * This method makes room for N characters on the current line at the cursor
	 * position. Text under the cursor moves right without wrapping at the end
	 * of the line.
	 */
	private void processAnsiCommand_atsign() {
		int charactersToInsert = getAnsiCount(0);
		text.insertCharacters(charactersToInsert);
	}

	/**
	 * This method moves the cursor up by the number of lines specified by the
	 * escape sequence parameter (default 1).
	 */
	private void processAnsiCommand_A() {
		moveCursorUp(getAnsiCount(0));
	}

	/**
	 * This method moves the cursor down by the number of lines specified by the
	 * escape sequence parameter (default 1).
	 */
	private void processAnsiCommand_B() {
		moveCursorDown(getAnsiCount(0));
	}

	/**
	 * This method moves the cursor forward by the number of columns specified
	 * by the escape sequence parameter (default 1).
	 */
	private void processAnsiCommand_C() {
		moveCursorForward(getAnsiCount(0));
	}

	/**
	 * This method moves the cursor backward by the number of columns specified
	 * by the escape sequence parameter (default 1).
	 */
	private void processAnsiCommand_D() {
		moveCursorBackward(getAnsiCount(0));
	}

	/**
	 * This method moves the cursor to a specific row.
	 */
	private void processAnsiCommand_d() {
		// Line Position Absolute [row] (default = [1,column]) (VPA).
		moveCursor(originLine(getAnsiCount(0) - 1), getCursorColumn());
	}

	/**
	 * This method moves the cursor to the first column of the Nth next line,
	 * where N is specified by the ANSI parameter (default 1).
	 */
	private void processAnsiCommand_E() {
		int linesToMove = getAnsiCount(0);

		moveCursor(lineDown(linesToMove), 0);
	}

	/**
	 * This method moves the cursor to the first column of the Nth previous
	 * line, where N is specified by the ANSI parameter (default 1).
	 */
	private void processAnsiCommand_F() {
		int linesToMove = getAnsiCount(0);

		moveCursor(lineUp(linesToMove), 0);
	}

	/**
	 * This method moves the cursor within the current line to the column
	 * specified by the ANSI parameter (default is column 1).
	 */
	private void processAnsiCommand_G() {
		moveCursor(relativeCursorLine(), getAnsiCount(0) - 1);
	}

	/**
	 * This method sets the cursor to a position specified by the escape
	 * sequence parameters (default is the upper left corner of the screen).
	 */
	private void processAnsiCommand_H() {
		moveCursor(originLine(getAnsiCount(0) - 1), getAnsiCount(1) - 1);
	}

	/**
	 * This method sets terminal modes.
	 */
	private void processAnsiCommand_h() {
		if (getAnsiParameter(0) == 4) {
			// set insert mode
			text.setInsertMode(true);
		}
	}

	/**
	 * This method deletes some (or all) of the text on the screen without
	 * moving the cursor.
	 */
	private void processAnsiCommand_J() {
		int ansiParameter;

		if (ansiParameters[0].length() == 0) {
			ansiParameter = 0;
		} else {
			ansiParameter = getAnsiParameter(0);
		}

		switch (ansiParameter) {
		case 0:
			text.eraseToEndOfScreen();
			break;

		case 1:
			// Erase from beginning to current position (inclusive).
			text.eraseToCursor();
			break;

		case 2:
			// Erase entire display.

			text.eraseAll();
			break;

		case 3:
			// Erase display and clear scrollback (extended "E3" capability)
			text.clearAll();
			break;

		default:
			Logger.log("Unexpected J-command parameter: " + ansiParameter); //$NON-NLS-1$
			break;
		}
	}

	/**
	 * This method deletes some (or all) of the text in the current line without
	 * moving the cursor.
	 */
	private void processAnsiCommand_K() {
		//Bug 401386: missing parameter must be interpreted as 0, and not 1 like most other defaults.
		int ansiParameter = 0;
		if (ansiParameters[0].length() > 0) {
			ansiParameter = getAnsiParameter(0);
		}

		switch (ansiParameter) {
		case 0:
			// Erase from current position to end (inclusive).
			text.eraseLineToEnd();
			break;

		case 1:
			// Erase from beginning to current position (inclusive).
			text.eraseLineToCursor();
			break;

		case 2:
			// Erase entire line.
			text.eraseLine();
			break;

		default:
			Logger.log("Unexpected K-command parameter: " + ansiParameter); //$NON-NLS-1$
			break;
		}
	}

	/**
	 * Insert one or more blank lines. The current line of text moves down. Text
	 * that falls off the bottom of the screen is deleted.
	 */
	private void processAnsiCommand_L() {
		text.insertLines(getAnsiCount(0));
	}

	/**
	 * This method resets terminal modes.
	 */
	private void processAnsiCommand_l() {
		if (getAnsiParameter(0) == 4) {
			// reset insert mode
			text.setInsertMode(false);
		}
	}

	/**
	 * Delete one or more lines of text. Any lines below the deleted lines move
	 * up, which we implement by appending newlines to the end of the text.
	 */
	private void processAnsiCommand_M() {
		text.deleteLines(getAnsiCount(0));
	}

	/**
	 * This method sets a new graphics rendition mode, such as
	 * foreground/background color, bold/normal text, and reverse video.
	 */
	private void processAnsiCommand_m() {
		if (ansiParameters[0].length() == 0) {
			// This a special case: when no ANSI parameter is specified, act like a
			// single parameter equal to 0 was specified.

			ansiParameters[0].append('0');
		}
		TerminalStyle style = text.getStyle();
		// There are a non-zero number of ANSI parameters. Process each one in
		// order.

		int totalParameters = ansiParameters.length;
		int parameterIndex = 0;

		while (parameterIndex < totalParameters && ansiParameters[parameterIndex].length() > 0) {
			int ansiParameter = getAnsiParameter(parameterIndex);
			if (ansiParameter == 1) {
				String parameter = ansiParameters[parameterIndex].toString();
				// Special case for  ITU's T.416 foreground/background color specification
				// which uses : to separate parameters instead of ;
				if (parameter.startsWith("38:") || parameter.startsWith("48:")) { //$NON-NLS-1$ //$NON-NLS-2$
					String[] split = parameter.split(":"); //$NON-NLS-1$
					ProcessExtendedColorsReturn retval = processExtendedColors(split, style, true);
					style = retval.style();
					parameterIndex++;
					continue;
				}

			}

			switch (ansiParameter) {
			case 0:
				// Reset all graphics modes.
				style = text.getDefaultStyle();
				break;

			case 1:
				style = style.setBold(true);
				break;

			case 2:
				style = style.setDim(true);
				break;

			case 4:
				style = style.setUnderline(true);
				break;

			case 5:
				style = style.setBlink(true);
				break;

			case 7:
				style = style.setReverse(true);
				break;

			case 10: // Set primary font. Ignored.
				break;

			case 21:
				// Double underline in ECMA-48, which is not supported; bold off as before,
				// as the Linux console long took it. Faint stays.
				style = style.setBold(false);
				break;

			case 22:
				// Normal intensity: undoes both of the two that change it.
				style = style.setBold(false).setDim(false);
				break;

			case 24:
				style = style.setUnderline(false);
				break;

			case 25:
				style = style.setBlink(false);
				break;

			case 27:
				style = style.setReverse(false);
				break;

			case 90:
				style = style.setBold(true);
				//$FALL-THROUGH$
			case 30:
				style = style.setForeground(BLACK);
				break;

			case 91:
				style = style.setBold(true);
				//$FALL-THROUGH$
			case 31:
				style = style.setForeground(RED);
				break;

			case 92:
				style = style.setBold(true);
				//$FALL-THROUGH$
			case 32:
				style = style.setForeground(GREEN);
				break;

			case 93:
				style = style.setBold(true);
				//$FALL-THROUGH$
			case 33:
				style = style.setForeground(YELLOW);
				break;

			case 94:
				style = style.setBold(true);
				//$FALL-THROUGH$
			case 34:
				style = style.setForeground(BLUE);
				break;

			case 95:
				style = style.setBold(true);
				//$FALL-THROUGH$
			case 35:
				style = style.setForeground(MAGENTA);
				break;

			case 96:
				style = style.setBold(true);
				//$FALL-THROUGH$
			case 36:
				style = style.setForeground(CYAN);
				break;

			case 97:
				style = style.setBold(true);
				//$FALL-THROUGH$
			case 37:
				style = style.setForeground(WHITE);
				break;

			case 39: //Foreground: Default
				style = style.setForeground(text.getDefaultStyle());
				break;

			case 100:
				style = style.setBold(true);
				//$FALL-THROUGH$
			case 40:
				style = style.setBackground(BLACK);
				break;

			case 101:
				style = style.setBold(true);
				//$FALL-THROUGH$
			case 41:
				style = style.setBackground(RED);
				break;

			case 102:
				style = style.setBold(true);
				//$FALL-THROUGH$
			case 42:
				style = style.setBackground(GREEN);
				break;

			case 103:
				style = style.setBold(true);
				//$FALL-THROUGH$
			case 43:
				style = style.setBackground(YELLOW);
				break;

			case 104:
				style = style.setBold(true);
				//$FALL-THROUGH$
			case 44:
				style = style.setBackground(BLUE);
				break;

			case 105:
				style = style.setBold(true);
				//$FALL-THROUGH$
			case 45:
				style = style.setBackground(MAGENTA);
				break;

			case 106:
				style = style.setBold(true);
				//$FALL-THROUGH$
			case 46:
				style = style.setBackground(CYAN);
				break;

			case 107:
				style = style.setBold(true);
				//$FALL-THROUGH$
			case 47:
				style = style.setBackground(WHITE);
				break;

			case 49: //Background: Default
				style = style.setBackground(text.getDefaultStyle());
				break;

			case 38: // Foreground color defined by sequence
			case 48: // Background color defined by sequence
				CharSequence[] params = Arrays.copyOfRange(ansiParameters, parameterIndex, ansiParameters.length);
				ProcessExtendedColorsReturn retval = processExtendedColors(params, style, false);
				parameterIndex += retval.consumed() - 1;
				style = retval.style();
				break;

			default:
				Logger.log("Unsupported graphics rendition parameter: " + ansiParameter); //$NON-NLS-1$
				break;
			}

			++parameterIndex;
		}
		text.setStyle(style);
	}

	private interface ProcessExtendedColorsReturn {
		/**
		 * @return the new style
		 */
		TerminalStyle style();

		/**
		 * @return number of parameters consumed
		 */
		int consumed();
	}

	/**
	 *
	 * @param params array of parameters, starting with 38 or 48 being the command
	 * @param colorspace if a colorspace may be included (ITU T.416 mode)
	 */
	private ProcessExtendedColorsReturn processExtendedColors(CharSequence[] paramStrings, TerminalStyle style,
			boolean colorspace) {
		int params[] = new int[paramStrings.length];
		for (int i = 0; i < params.length; i++) {
			try {
				int parseInt = Integer.parseInt(paramStrings[i].toString());
				int inMagnitude = parseInt % 256;
				int inRange = inMagnitude < 0 ? inMagnitude + 256 : inMagnitude;
				params[i] = inRange;
			} catch (NumberFormatException ex) {
				params[i] = 0;
			}
		}

		boolean foreground = params[0] == 38;
		int consumed = 1;
		if (params.length > 1) {
			int colorDepth = params[1];
			switch (colorDepth) {
			case 2: // 24-bit RGB color
				int r = 0, g = 0, b = 0;
				if (colorspace) {
					if (params.length < 6) {
						Logger.log(
								"Not enough parameters for 24-bit color depth, expected 5, one for color space and one for each of RGB"); //$NON-NLS-1$
					}
				} else {
					if (params.length < 5) {
						Logger.log("Not enough parameters for 24-bit color depth, expected 3, one for each of RGB"); //$NON-NLS-1$
					}
				}
				int start = colorspace ? 3 : 2;
				if (params.length > start + 0) {
					r = params[start + 0];
				}
				if (params.length > start + 1) {
					g = params[start + 1];
				}
				if (params.length > start + 2) {
					b = params[start + 2];
				}

				RGB rgb = new RGB(r, g, b);
				if (foreground) {
					style = style.setForeground(rgb);
				} else {
					style = style.setBackground(rgb);
				}
				consumed = Math.min(6, params.length);
				break;
			case 5: // 8-bit color table lookup
				int index = 0;
				if (params.length < 3) {
					Logger.log("Missing parameter for 8-bit color depth"); //$NON-NLS-1$
				} else {
					index = params[2];
				}
				if (foreground) {
					style = style.setForeground(index);
				} else {
					style = style.setBackground(index);
				}
				consumed = Math.min(3, params.length);
				break;
			default:
				Logger.log("Unsupported color depth " + colorDepth + " for: " + params[0]); //$NON-NLS-1$ //$NON-NLS-2$
			}

		} else {
			Logger.log("Missing color depth for " + params[0]); //$NON-NLS-1$
		}

		TerminalStyle finalStyle = style;
		int finalConsumed = consumed;
		return new ProcessExtendedColorsReturn() {
			@Override
			public TerminalStyle style() {
				return finalStyle;
			}

			@Override
			public int consumed() {
				return finalConsumed;
			}
		};
	}

	/**
	 * This method responds to an ANSI Device Status Report (DSR) command from
	 * the remote endpoint requesting the ready status or the cursor position.
	 * Requests for other kinds of status are ignored.
	 */
	private void processAnsiCommand_n() {
		String reply;

		if (getAnsiParameter(0) == 5) {
			// Report that the terminal is ready and has no malfunctions.
			reply = "\u001b[0n"; //$NON-NLS-1$

		} else if (getAnsiParameter(0) == 6) {
			// Send the ANSI cursor position (which is 1-based) to the remote
			// endpoint.
			int line = relativeCursorLine() - (originMode ? text.getScrollRegionTop() : 0);
			reply = "\u001b[" + (line + 1) + ";" + //$NON-NLS-1$ //$NON-NLS-2$
					(getCursorColumn() + 1) + "R"; //$NON-NLS-1$

		} else {
			// Do nothing if the numeric parameter was not 5 or 6.
			return;
		}

		sendReply(reply);
	}

	/** Sends a report (DSR, DA) to the remote endpoint. */
	private void sendReply(String reply) {
		OutputStream out = terminal.getOutputStream();
		if (out == null) {
			return; // not connected
		}
		try {
			out.write(reply.getBytes(StandardCharsets.UTF_8));
			out.flush();
		} catch (IOException ex) {
			Logger.log("Caught IOException!"); //$NON-NLS-1$
		}
	}

	/**
	 * Deletes one or more characters starting at the current cursor position.
	 * Characters on the same line and to the right of the deleted characters
	 * move left. If there are no characters on the current line at or to the
	 * right of the cursor column, no text is deleted.
	 */
	private void processAnsiCommand_P() {
		text.deleteCharacters(getAnsiCount(0));
	}

	/**
	 *  Set Scrolling Region [top;bottom] (default = full size of window) (DECSTBM).
	 */
	private void processAnsiCommand_r() {
		// either may be left out (or 0) for the top or bottom of the screen, as in xterm
		int lines = text.getLines();
		int top = isAnsiParameterDefault(0) ? 1 : getAnsiParameter(0);
		int bottom = isAnsiParameterDefault(1) || getAnsiParameter(1) > lines ? lines : getAnsiParameter(1);
		if (bottom <= top) {
			return; // no region: ignored
		}
		text.setScrollRegion(top == 1 && bottom == lines ? -1 : top - 1, bottom - 1);
		// the cursor goes home, as on a VT100: the top of the region in origin mode
		moveCursor(originLine(0), 0);
	}

	/**
	 * Scroll up n lines (default = 1 line).
	 */
	private void processAnsiCommand_S() {
		text.scrollUp(getAnsiCount(0));
	}

	/**
	 * Scroll down n lines (default = 1 line).
	 */
	private void processAnsiCommand_T() {
		text.scrollDown(getAnsiCount(0));
	}

	/**
	 * Erases n characters from cursor (default = 1 character)
	 */
	private void processAnsiCommand_X() {
		text.eraseCharacters(getAnsiCount(0));
	}

	/**
	 * Runs the action on each mode of a set or reset. Only the first 16 parameters are
	 * stored, while every ';' is counted: the ones past them are dropped.
	 */
	private void forEachMode(IntConsumer action) {
		for (int i = 0; i <= nextAnsiParameter && i < ansiParameters.length; i++) {
			if (ansiParameters[i].length() > 0) { // an empty one names no mode
				action.accept(getAnsiParameter(i));
			}
		}
	}

	private void processDecPrivateCommand_h() {
		// A program may set several modes at once: ncurses turns the mouse on with CSI ? 1006 ; 1000 h.
		forEachMode(this::setDecPrivateMode);
	}

	private void setDecPrivateMode(int param) {
		switch (param) {
		case 1:
			// Enable Application Cursor Keys (DECCKM)
			terminal.enableApplicationCursorKeys(true);
			break;
		case 6:
			// Origin Mode (DECOM): the cursor goes to the top of the scroll region
			originMode = true;
			moveCursor(originLine(0), 0);
			break;
		case 7:
			// Auto Wrap Mode (DECAWM)
			text.setAutoWrap(true);
			break;
		case 25:
			// Show cursor (DECTCEM).
			terminal.showCursor(true);
			break;
		case 47:
		case 1047:
			// Use Alternate Screen Buffer, the cursor staying where it is.
			text.enableAlternateScreen(true, false);
			alternateScreen = true;
			break;
		case 1049:
			// Save the cursor as DECSC does, then use Alternate Screen Buffer: the
			// rendition, the origin mode and the character sets go with it, as with ESC 7,
			// but into a slot of their own, so that ESC 8 on the normal screen still
			// brings back what ESC 7 saved there.
			if (!alternateScreen) {
				save(SCREEN_SWITCH);
			}
			text.enableAlternateScreen(true, true);
			alternateScreen = true;
			break;
		case 1048:
			// Save cursor, as ESC 7 does.
			saveCursor();
			break;
		case 2026:
			// Synchronized output: the program begins a screen; show it once it is drawn.
			terminal.enableSynchronizedOutput(true);
			break;
		case 2004:
			// Bracketed paste: pasted text is wrapped so a program can tell it from typing.
			terminal.enableBracketedPaste(true);
			break;
		case 1000: // report button press and release
		case 1002: // also report drag
		case 1003: // also report every move
			terminal.enableMouseReporting(param);
			break;
		case 1006:
			terminal.enableSgrMouseEncoding(true);
			break;
		default:
			Logger.log("Unsupported command parameter: CSI ?" + param + 'h'); //$NON-NLS-1$
			break;
		}
	}

	private void processDecPrivateCommand_l() {
		forEachMode(this::resetDecPrivateMode);
	}

	private void resetDecPrivateMode(int param) {
		switch (param) {
		case 1:
			// Enable Normal Cursor Keys (DECCKM)
			terminal.enableApplicationCursorKeys(false);
			break;
		case 6:
			// Origin Mode (DECOM) off: the cursor goes to the top of the screen
			originMode = false;
			moveCursor(0, 0);
			break;
		case 7:
			// Auto Wrap Mode (DECAWM) off
			text.setAutoWrap(false);
			break;
		case 25:
			// Hide cursor (DECTCEM).
			terminal.showCursor(false);
			break;
		case 47:
		case 1047:
			// Use Normal Screen Buffer, putting back what was on it, the cursor
			// staying where the program left it. Leaving also resets the margins,
			// which a repeated request must not do to the normal screen.
			text.enableAlternateScreen(false, false);
			alternateScreen = false;
			break;
		case 1049:
			// Use Normal Screen Buffer and restore the cursor saved on the way in, as
			// DECRC does, with all that went with it.
			boolean wasAlternate = alternateScreen;
			text.enableAlternateScreen(false, true);
			alternateScreen = false;
			if (wasAlternate) {
				// the backend has put the cursor back, where a resize meanwhile left it
				restoreModes(SCREEN_SWITCH);
			}
			break;
		case 1048:
			// Restore cursor, as ESC 8 does.
			restoreCursor();
			break;
		case 2026:
			terminal.enableSynchronizedOutput(false);
			break;
		case 2004:
			terminal.enableBracketedPaste(false);
			break;
		case 1000:
		case 1002:
		case 1003:
			terminal.enableMouseReporting(0);
			break;
		case 1006:
			terminal.enableSgrMouseEncoding(false);
			break;
		default:
			Logger.log("Unsupported command parameter: CSI ?" + param + 'l'); //$NON-NLS-1$
			break;
		}
	}

	/**
	 * This method returns one of the numeric ANSI parameters received in the
	 * most recent escape sequence.
	 *
	 * @return The <i>parameterIndex</i>th numeric ANSI parameter, at most
	 *         MAX_PARAMETER, or -1 if the index is out of range or 1 if it is not a
	 *         number (1 is also a legitimate value)
	 */
	private int getAnsiParameter(int parameterIndex) {
		if (parameterIndex < 0 || parameterIndex >= ansiParameters.length) {
			// This should never happen.
			return -1;
		}

		CharSequence parameter = ansiParameters[parameterIndex];

		if (parameter.length() == 0) {
			return 1;
		}

		// Don't trust the remote endpoint to send well formed numeric parameters:
		// 1 for one that is not a number, and one past MAX_PARAMETER is
		// MAX_PARAMETER, as in xterm, so that no count or position runs over
		int parameterValue = 0;
		for (int i = 0; i < parameter.length(); i++) {
			char digit = parameter.charAt(i);
			if (digit < '0' || digit > '9') {
				return 1;
			}
			parameterValue = Math.min(parameterValue * 10 + digit - '0', MAX_PARAMETER);
		}
		return parameterValue;
	}

	/**
	 * @return the parameter as a count or a position, where 0 means the same as
	 *         leaving it out: 1 (ECMA-48)
	 */
	private int getAnsiCount(int parameterIndex) {
		return Math.max(1, getAnsiParameter(parameterIndex));
	}

	/**
	 * @return whether the parameter is left out or 0, the default of a selective
	 *         parameter such as the one of DA or TBC
	 */
	private boolean isAnsiParameterDefault(int parameterIndex) {
		return ansiParameters[parameterIndex].length() == 0 || getAnsiParameter(parameterIndex) == 0;
	}

	/**
	 * This method processes a single parameter character in an ANSI escape
	 * sequence. Parameters are the (optional) characters between the leading
	 * "\e[" and the command character in an escape sequence (e.g., in the
	 * escape sequence "\e[20;10H", the parameter characters are "20;10").
	 * Parameters are integers separated by one or more ';'s.
	 */
	private void processAnsiParameterCharacter(char ch) {
		if (ch == ';') {
			++nextAnsiParameter;
		} else {
			if (nextAnsiParameter < ansiParameters.length) {
				ansiParameters[nextAnsiParameter].append(ch);
			}
		}
	}

	/**
	 * This method processes a contiguous sequence of non-control characters.
	 * This is a performance optimization, so that we don't have to insert or
	 * append each non-control character individually to the StyledText widget.
	 * A non-control character is any character that passes the condition in the
	 * below while loop.
	 * @throws IOException
	 */
	private void processNonControlCharacters(char character) throws IOException {
		StringBuffer buffer = new StringBuffer();
		buffer.append(character);
		// Identify a contiguous sequence of non-control characters, starting at
		// firstNonControlCharacterIndex in newText.
		while (hasNextChar()) {
			character = getNextChar();
			if (isControl(character)) {
				pushBackChar(character);
				break;
			}
			buffer.append(character);
		}

		if (lineDrawing[invokedCharset]) {
			for (int i = 0; i < buffer.length(); i++) {
				char c = buffer.charAt(i);
				if (c >= '\u005f' && c <= '\u007e') {
					buffer.setCharAt(i, LINE_DRAWING.charAt(c - '\u005f'));
				}
			}
		}

		// Now insert the sequence of non-control characters in the StyledText widget
		// at the location of the cursor.

		String run = buffer.toString();
		displayNewText(run);
		lastGraphic = run.substring(run.offsetByCodePoints(run.length(), -1));
	}

	/**
	 * DEC's special graphics for 0x5F-0x7E, as xterm maps them to Unicode: blank,
	 * diamond, checkerboard, HT FF CR LF symbols, degree, plus-minus, NL VT
	 * symbols, the box corners and crossing, the scan lines, the tees, the
	 * lines, less and greater or equal, pi, not equal, pound and centered dot.
	 */
	private static final String LINE_DRAWING = "\u00a0\u25c6\u2592\u2409\u240c\u240d\u240a\u00b0\u00b1\u2424\u240b" //$NON-NLS-1$
			+ "\u2518\u2510\u250c\u2514\u253c\u23ba\u23bb\u2500\u23bc\u23bd\u251c\u2524\u2534\u252c\u2502" //$NON-NLS-1$
			+ "\u2264\u2265\u03c0\u2260\u00a3\u00b7"; //$NON-NLS-1$

	/**
	 * This method displays a subset of the newly-received text in the Terminal
	 * view, wrapping text at the right edge of the screen and overwriting text
	 * when the cursor is not at the very end of the screen's text.
	 * <p>
	 *
	 * There are never any ANSI control characters or escape sequences in the
	 * text being displayed by this method (this includes newlines, carriage
	 * returns, and tabs).
	 * <p>
	 */
	private void displayNewText(String buffer) {
		text.appendString(buffer);
	}

	/**
	 * Process a BEL (Control-G) character.
	 */
	private void processBEL() {
		// TODO
		//Display.getDefault().beep();
	}

	/**
	 * Process a backspace (Control-H) character.
	 */
	private void processBackspace() {
		moveCursorBackward(1);
	}

	/**
	 * Process a tab (Control-I) character. We don't insert a tab character into
	 * the StyledText widget. Instead, we move the cursor forward to the next
	 * tab stop, without altering any of the text. Tab stops are every 8
	 * columns until a program sets its own (HTS, TBC). Without a stop ahead the
	 * cursor goes to the rightmost column, never past it.
	 */
	private void processTab() {
		ensureTabStops();
		int next = tabStops.nextSetBit(getCursorColumn() + 1);
		// no stop ahead, or only ones a narrowed screen keeps past its margin: the margin
		int column = next < 0 || next >= text.getColumns() ? text.getColumns() - 1 : next;
		if (column != getCursorColumn()) { // staying put keeps a pending wrap, as in xterm
			moveCursor(relativeCursorLine(), column);
		}
	}

	private int previousTabStop(int column) {
		ensureTabStops();
		return Math.max(0, tabStops.previousSetBit(column - 1));
	}

	/** one stop every 8 columns on the columns the terminal has gained */
	private void ensureTabStops() {
		if (programTabStops) {
			return;
		}
		int columns = text.getColumns();
		for (int c = (tabStopsColumns + 7) / 8 * 8; c < columns; c += 8) {
			tabStops.set(c);
		}
		tabStopsColumns = Math.max(tabStopsColumns, columns);
	}

	/**
	 * @return the screen line of a line number counted in origin mode from the top
	 *         of the scroll region, and kept in it
	 */
	private int originLine(int line) {
		if (!originMode) {
			return line;
		}
		return Math.min(text.getScrollRegionTop() + line, text.getScrollRegionBottom());
	}

	/**
	 * Process a newline (Control-J) character. A newline (NL) character just
	 * moves the cursor to the same column on the next line, creating new lines
	 * when the cursor reaches the bottom edge of the terminal. This is
	 * counter-intuitive, especially to UNIX programmers who are taught that
	 * writing a single NL to a terminal is sufficient to move the cursor to the
	 * first column of the next line, as if a carriage return (CR) and a NL were
	 * written.
	 * <p>
	 *
	 * UNIX terminals typically display a NL character as a CR followed by a NL
	 * because the terminal device typically has the ONLCR attribute bit set
	 * (see the termios(4) man page for details), which causes the terminal
	 * device driver to translate NL to CR + NL on output. The terminal itself
	 * (i.e., a hardware terminal or a terminal emulator, like xterm or this
	 * code) _always_ interprets a CR to mean "move the cursor to the beginning
	 * of the current line" and a NL to mean "move the cursor to the same column
	 * on the next line".
	 * <p>
	 */
	private void processNewline() {
		text.processNewline();
	}

	/**
	 * Process a Carriage Return (Control-M).
	 */
	private void processCarriageReturn() {
		text.setCursorColumn(0);
	}

	/**
	 * This method computes the width of the terminal in columns and its height
	 * in lines, then adjusts the width and height of the view's StyledText
	 * widget so that it displays an integral number of lines and columns of
	 * text. The adjustment is always to shrink the widget vertically or
	 * horizontally, because if the control were to grow, it would be clipped by
	 * the edges of the view window (i.e., the view window does not become
	 * larger to accommodate its contents becoming larger).
	 * <p>
	 *
	 * This method must be called immediately before each time text is written
	 * to the terminal so that we can properly line wrap text. Because it is
	 * called so frequently, it must be fast when there is no resizing to be
	 * done.
	 * <p>
	 */
	void adjustTerminalDimensions() {
		// Compute how many pixels we need to shrink the StyledText control vertically
		// to make it display an integral number of lines of text.

		// TODO
		//		if(text.getColumns()!=80 && text.getLines()!=80)
		//			text.setDimensions(24, 80);
		// If we are in a TELNET connection and we know the dimensions of the terminal,
		// we give the size information to the TELNET connection object so it can
		// communicate it to the TELNET server. If we are in a serial connection,
		// there is nothing we can do to tell the remote host about the size of the
		// terminal.
		ITerminalConnector telnetConnection = getConnector();
		// TODO MSA: send only if dimensions have really changed!
		if (telnetConnection != null && text != null) {
			telnetConnection.setTerminalSize(text.getColumns(), text.getLines());
		}

	}

	private ITerminalConnector getConnector() {
		if (terminal.getTerminalConnector() != null) {
			return terminal.getTerminalConnector();
		}
		return null;
	}

	/**
	 * This method returns the relative line number of the line containing the
	 * cursor. The returned line number is relative to the topmost visible line,
	 * which has relative line number 0.
	 *
	 * @return The relative line number of the line containing the cursor.
	 */
	private int relativeCursorLine() {
		return text.getCursorLine();
	}

	/**
	 * This method moves the cursor to the specified line and column. Parameter
	 * <i>targetLine</i> is the line number of a screen line, so it has a
	 * minimum value of 0 (the topmost screen line) and a maximum value of
	 * heightInLines - 1 (the bottommost screen line). A line does not have to
	 * contain any text to move the cursor to any column in that line.
	 */
	private void moveCursor(int targetLine, int targetColumn) {
		text.setCursor(targetLine, targetColumn);
	}

	/**
	 * This method moves the cursor down <i>lines</i> lines, but won't move the
	 * cursor past the bottom of the screen, or past the bottom margin from inside
	 * the scroll region. This method does not cause any scrolling.
	 */
	private void moveCursorDown(int lines) {
		moveCursor(lineDown(lines), getCursorColumn());
	}

	/**
	 * @return the line a cursor movement down reaches: inside the scroll region it
	 *         stops at the bottom margin, as on a VT100
	 */
	private int lineDown(int lines) {
		int line = relativeCursorLine();
		int bottom = text.getScrollRegionBottom();
		int limit = line <= bottom ? bottom : text.getLines() - 1;
		return Math.min(line + Math.min(lines, text.getLines()), limit);
	}

	/**
	 * @return the line a cursor movement up reaches: inside the scroll region it
	 *         stops at the top margin, as on a VT100
	 */
	private int lineUp(int lines) {
		int line = relativeCursorLine();
		int top = text.getScrollRegionTop();
		int limit = line >= top ? top : 0;
		return Math.max(line - Math.min(lines, text.getLines()), limit);
	}

	/**
	 * This method moves the cursor up <i>lines</i> lines, but won't move the
	 * cursor past the top of the screen, or past the top margin from inside the
	 * scroll region. This method does not cause any scrolling.
	 */
	private void moveCursorUp(int lines) {
		moveCursor(lineUp(lines), getCursorColumn());
	}

	/**
	 * This method moves the cursor forward <i>columns</i> columns, but won't
	 * move the cursor past the right edge of the screen, nor will it move the
	 * cursor onto the next line. This method does not cause any scrolling.
	 */
	private void moveCursorForward(int columnsToMove) {
		moveCursor(relativeCursorLine(), getCursorColumn() + columnsToMove);
	}

	/**
	 * This method moves the cursor backward <i>columnsToMove</i> columns, but
	 * won't move the cursor past the left edge of the screen, nor will it move
	 * the cursor onto the previous line. This method does not cause any
	 * scrolling.
	 */
	private void moveCursorBackward(int columnsToMove) {
		moveCursor(relativeCursorLine(), getCursorColumn() - columnsToMove);
	}

	/**
	 * Resets the state of the terminal text (foreground color, background color,
	 * font style and other internal state). It essentially makes it ready for new input.
	 */
	public void resetState() {
		ansiState = ANSISTATE_INITIAL;
		// a new connection starts on the normal screen, even if the last one ended
		// while a full screen program had the alternate one; first, as leaving it puts
		// back the shell's rendition, which the reset then resets
		text.enableAlternateScreen(false);
		alternateScreen = false;
		resetModes();
	}

	//	public OutputStream getOutputStream() {
	//		return fTerminalInputStream.getOutputStream();
	//	}

	/**
	 * Buffer for {@link #pushBackChar(char)}.
	 */
	private int fNextChar = -1;

	private char getNextChar() throws IOException {
		int c = -1;
		if (fNextChar != -1) {
			c = fNextChar;
			fNextChar = -1;
		} else {
			c = fReader.read();
		}
		// TODO: better end of file handling
		if (c == -1) {
			c = 0;
		}
		return (char) c;
	}

	private boolean hasNextChar() throws IOException {
		if (fNextChar < 0 && fReader.ready()) {
			fNextChar = fReader.read();
		}
		return fNextChar >= 0;
	}

	/**
	 * Put back one character to the stream. This method can push
	 * back exactly one character. The character is the next character
	 * returned by {@link #getNextChar}
	 * @param c the character to be pushed back.
	 */
	void pushBackChar(char c) {
		//assert fNextChar!=-1: "Already a character waiting:"+fNextChar; //$NON-NLS-1$
		fNextChar = c;
	}

	private int getCursorColumn() {
		return text.getCursorColumn();
	}

	public boolean isCrAfterNewLine() {
		return fCrAfterNewLine;
	}

	public void setCrAfterNewLine(boolean crAfterNewLine) {
		fCrAfterNewLine = crAfterNewLine;
	}

	/**
	 * Public for the tests, which run in another bundle: deferred wrapping at the
	 * right margin, as the connectors set it.
	 */
	public void setVT100LineWrapping(boolean enable) {
		text.setVT100LineWrapping(enable);
	}

	boolean isVT100LineWrapping() {
		return text.isVT100LineWrapping();
	}
}
