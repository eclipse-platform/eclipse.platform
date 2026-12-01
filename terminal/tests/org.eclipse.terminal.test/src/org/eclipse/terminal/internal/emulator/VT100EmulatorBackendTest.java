/*******************************************************************************
 * Copyright (c) 2007, 2018 Wind River Systems, Inc. and others.
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 * Michael Scharf (Wind River) - initial API and implementation
 * Martin Oberhuber (Wind River) - [168197] Fix Terminal for CDC-1.1/Foundation-1.1
 * Anton Leherbauer (Wind River) - [453393] Add support for copying wrapped lines without line break
 * Anton Leherbauer (Wind River) - [458218] Add support for ANSI insert mode
 * Anton Leherbauer (Wind River) - [458402] Add support for scroll up/down and scroll region
 *******************************************************************************/
package org.eclipse.terminal.internal.emulator;

import static org.eclipse.terminal.model.TerminalColor.BLACK;
import static org.eclipse.terminal.model.TerminalColor.GREEN;
import static org.eclipse.terminal.model.TerminalColor.RED;
import static org.eclipse.terminal.model.TerminalColor.WHITE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Set;

import org.eclipse.terminal.internal.model.Cells;
import org.eclipse.terminal.internal.model.TerminalTextData;
import org.eclipse.terminal.internal.model.TerminalTextDataStore;
import org.eclipse.terminal.internal.model.TerminalTextTestHelper;
import org.eclipse.terminal.model.ITerminalTextData;
import org.eclipse.terminal.model.ITerminalTextDataReadOnly;
import org.eclipse.terminal.model.ITerminalTextDataSnapshot;
import org.eclipse.terminal.model.TerminalStyle;
import org.junit.jupiter.api.Test;

public class VT100EmulatorBackendTest {

	protected IVT100EmulatorBackend makeBakend(ITerminalTextData term) {
		return new VT100EmulatorBackend(term);
	}

	protected ITerminalTextData makeITerminalTextData() {
		return new TerminalTextDataStore();
	}

	protected String toSimple(ITerminalTextData term) {
		return TerminalTextTestHelper.toSimple(term);
	}

	protected String toMultiLineText(ITerminalTextDataReadOnly term) {
		return TerminalTextTestHelper.toMultiLineText(term);
	}

	protected void fill(ITerminalTextData term, String s) {
		TerminalTextTestHelper.fill(term, s);
	}

	protected void fillSimple(ITerminalTextData term, String s) {
		TerminalTextTestHelper.fillSimple(term, s);
	}

	/**
	 * Used for multi line text
	 * @param expected
	 * @param actual
	 */
	protected void assertEqualsTerm(String expected, String actual) {
		assertEquals(expected.replace(' ', '.'), actual.replace('\000', '.'));
	}

	/**
	 * Used for simple text
	 * @param expected
	 * @param actual
	 */
	protected void assertEqualsSimple(String expected, String actual) {
		assertEquals(-1, actual.indexOf('\n'));
		assertEquals(expected, actual);
	}

	@Test
	public void testClearAll() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		vt100.setDimensions(3, 4);
		fill(term, "0000\n" + "1111\n" + "2222\n" + "3333\n" + "4444\n" + "5555");
		vt100.clearAll();
		assertEqualsTerm("    \n" + "    \n" + "    ", toMultiLineText(term));
	}

	@Test
	public void testSetDimensions() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		String s = "0000\n" + "1111\n" + "2222\n" + "3333\n" + "4444\n" + "5555";
		fill(term, s);
		vt100.setDimensions(3, 4);
		assertEquals(3, vt100.getLines());
		assertEquals(4, vt100.getColumns());
		assertEqualsTerm(s, toMultiLineText(term));

		vt100.setCursor(0, 2);
		vt100.setDimensions(2, 4);
		assertEquals(0, vt100.getCursorLine());
		assertEquals(2, vt100.getCursorColumn());

		vt100.setCursor(0, 2);
		vt100.setDimensions(5, 4);
		assertEquals(3, vt100.getCursorLine());
		assertEquals(2, vt100.getCursorColumn());

		assertEqualsTerm(s, toMultiLineText(term));

		vt100.setCursor(0, 3);
		vt100.setDimensions(5, 2);
		assertEquals(0, vt100.getCursorLine());
		assertEquals(1, vt100.getCursorColumn());
	}

	@Test
	public void testToAbsoluteLine() {
		ITerminalTextData term = makeITerminalTextData();
		VT100EmulatorBackend vt100 = new VT100EmulatorBackend(term);
		vt100.setDimensions(2, 3);
		assertEquals(vt100.toAbsoluteLine(0), 0);

		term = makeITerminalTextData();
		vt100 = new VT100EmulatorBackend(term);
		vt100.setDimensions(1, 10);
		assertEquals(vt100.toAbsoluteLine(0), 0);
	}

	@Test
	public void testInsertCharacters() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		vt100.setDimensions(3, 4);
		String s = "aaaa\n" + "bbbb\n" + "cccc\n" + "dddd\n" + "eeee\n" + "ffff\n" + "1234\n" + "4567\n" + "9012";
		fill(term, s);
		vt100.setCursor(0, 0);
		vt100.insertCharacters(1);
		assertEqualsTerm("aaaa\n" + "bbbb\n" + "cccc\n" + "dddd\n" + "eeee\n" + "ffff\n" + " 123\n" + "4567\n" + "9012",
				toMultiLineText(term));

		fill(term, s);
		vt100.setCursor(1, 1);
		vt100.insertCharacters(1);
		assertEqualsTerm("aaaa\n" + "bbbb\n" + "cccc\n" + "dddd\n" + "eeee\n" + "ffff\n" + "1234\n" + "4 56\n" + "9012",
				toMultiLineText(term));

		fill(term, s);
		vt100.setCursor(1, 1);
		vt100.insertCharacters(2);
		assertEqualsTerm("aaaa\n" + "bbbb\n" + "cccc\n" + "dddd\n" + "eeee\n" + "ffff\n" + "1234\n" + "4  5\n" + "9012",
				toMultiLineText(term));

		vt100.setDimensions(1, 10);
		fill(term, "0123456789");
		vt100.setCursor(0, 0);
		vt100.insertCharacters(10);
		assertEqualsTerm("          ", toMultiLineText(term));

		vt100.setDimensions(1, 10);
		fill(term, "0123456789");
		vt100.setCursor(0, 0);
		vt100.insertCharacters(14);
		assertEqualsTerm("          ", toMultiLineText(term));

		vt100.setDimensions(1, 10);
		fill(term, "0123456789");
		vt100.setCursor(0, 3);
		vt100.insertCharacters(14);
		assertEqualsTerm("012       ", toMultiLineText(term));

		vt100.setDimensions(1, 10);
		fill(term, "0123456789");
		vt100.setCursor(0, 3);
		vt100.insertCharacters(0);
		assertEqualsTerm("0123456789", toMultiLineText(term));

		vt100.setDimensions(1, 10);
		fill(term, "0123456789");
		vt100.setCursor(0, 3);
		vt100.insertCharacters(2);
		assertEqualsTerm("012  34567", toMultiLineText(term));
	}

	@Test
	public void testEraseToEndOfScreen() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		vt100.setDimensions(3, 4);
		String s = "aaaa\n" + "bbbb\n" + "cccc\n" + "dddd\n" + "eeee\n" + "ffff\n" + "0123\n" + "4567\n" + "8901";
		fill(term, s);
		vt100.setCursor(0, 0);
		vt100.eraseToEndOfScreen();
		assertEquals(0, vt100.getCursorLine());
		assertEquals(0, vt100.getCursorColumn());
		assertEqualsTerm("aaaa\n" + "bbbb\n" + "cccc\n" + "dddd\n" + "eeee\n" + "ffff\n" + "    \n" + "    \n" + "    ",
				toMultiLineText(term));

		fill(term, s);
		vt100.setCursor(1, 0);
		vt100.eraseToEndOfScreen();
		assertEquals(1, vt100.getCursorLine());
		assertEquals(0, vt100.getCursorColumn());
		assertEqualsTerm("aaaa\n" + "bbbb\n" + "cccc\n" + "dddd\n" + "eeee\n" + "ffff\n" + "0123\n" + "    \n" + "    ",
				toMultiLineText(term));

		fill(term, s);
		vt100.setCursor(1, 1);
		vt100.eraseToEndOfScreen();
		assertEquals(1, vt100.getCursorLine());
		assertEquals(1, vt100.getCursorColumn());
		assertEqualsTerm("aaaa\n" + "bbbb\n" + "cccc\n" + "dddd\n" + "eeee\n" + "ffff\n" + "0123\n" + "4   \n" + "    ",
				toMultiLineText(term));

		fill(term, s);
		vt100.setCursor(1, 4);
		assertEquals(1, vt100.getCursorLine());
		assertEquals(3, vt100.getCursorColumn());
		vt100.eraseToEndOfScreen();
		assertEquals(1, vt100.getCursorLine());
		assertEquals(3, vt100.getCursorColumn());
		assertEqualsTerm("aaaa\n" + "bbbb\n" + "cccc\n" + "dddd\n" + "eeee\n" + "ffff\n" + "0123\n" + "456.\n" + "    ",
				toMultiLineText(term));

		fill(term, s);
		vt100.setCursor(1, 5);
		vt100.eraseToEndOfScreen();
		assertEquals(1, vt100.getCursorLine());
		assertEquals(3, vt100.getCursorColumn());
		assertEqualsTerm("aaaa\n" + "bbbb\n" + "cccc\n" + "dddd\n" + "eeee\n" + "ffff\n" + "0123\n" + "456.\n" + "    ",
				toMultiLineText(term));

		fill(term, s);
		vt100.setCursor(2, 3);
		vt100.eraseToEndOfScreen();
		assertEquals(2, vt100.getCursorLine());
		assertEquals(3, vt100.getCursorColumn());
		assertEqualsTerm("aaaa\n" + "bbbb\n" + "cccc\n" + "dddd\n" + "eeee\n" + "ffff\n" + "0123\n" + "4567\n" + "890 ",
				toMultiLineText(term));

		fill(term, s);
		vt100.setCursor(2, 5);
		vt100.eraseToEndOfScreen();
		assertEquals(2, vt100.getCursorLine());
		assertEquals(3, vt100.getCursorColumn());
		assertEqualsTerm("aaaa\n" + "bbbb\n" + "cccc\n" + "dddd\n" + "eeee\n" + "ffff\n" + "0123\n" + "4567\n" + "890.",
				toMultiLineText(term));
	}

	@Test
	public void testEraseToCursor() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		vt100.setDimensions(3, 4);
		String s = "aaaa\n" + "bbbb\n" + "cccc\n" + "dddd\n" + "eeee\n" + "ffff\n" + "0123\n" + "4567\n" + "8901";
		fill(term, s);
		vt100.setCursor(0, 0);
		vt100.eraseToCursor();
		assertEquals(0, vt100.getCursorLine());
		assertEquals(0, vt100.getCursorColumn());
		assertEqualsTerm("aaaa\n" + "bbbb\n" + "cccc\n" + "dddd\n" + "eeee\n" + "ffff\n" + " 123\n" + "4567\n" + "8901",
				toMultiLineText(term));

		fill(term, s);
		vt100.setCursor(1, 0);
		vt100.eraseToCursor();
		assertEquals(1, vt100.getCursorLine());
		assertEquals(0, vt100.getCursorColumn());
		assertEqualsTerm("aaaa\n" + "bbbb\n" + "cccc\n" + "dddd\n" + "eeee\n" + "ffff\n" + "    \n" + " 567\n" + "8901",
				toMultiLineText(term));

		fill(term, s);
		vt100.setCursor(1, 1);
		vt100.eraseToCursor();
		assertEquals(1, vt100.getCursorLine());
		assertEquals(1, vt100.getCursorColumn());
		assertEqualsTerm("aaaa\n" + "bbbb\n" + "cccc\n" + "dddd\n" + "eeee\n" + "ffff\n" + "    \n" + "  67\n" + "8901",
				toMultiLineText(term));

		fill(term, s);
		vt100.setCursor(1, 4);
		vt100.eraseToCursor();
		assertEquals(1, vt100.getCursorLine());
		assertEquals(3, vt100.getCursorColumn());
		assertEqualsTerm("aaaa\n" + "bbbb\n" + "cccc\n" + "dddd\n" + "eeee\n" + "ffff\n" + "    \n" + "    \n" + "8901",
				toMultiLineText(term));

		fill(term, s);
		vt100.setCursor(1, 5);
		vt100.eraseToCursor();
		assertEquals(1, vt100.getCursorLine());
		assertEquals(3, vt100.getCursorColumn());
		assertEqualsTerm("aaaa\n" + "bbbb\n" + "cccc\n" + "dddd\n" + "eeee\n" + "ffff\n" + "    \n" + "    \n" + "8901",
				toMultiLineText(term));

		fill(term, s);
		vt100.setCursor(2, 3);
		vt100.eraseToCursor();
		assertEquals(2, vt100.getCursorLine());
		assertEquals(3, vt100.getCursorColumn());
		assertEqualsTerm("aaaa\n" + "bbbb\n" + "cccc\n" + "dddd\n" + "eeee\n" + "ffff\n" + "    \n" + "    \n" + "    ",
				toMultiLineText(term));

		fill(term, s);
		vt100.setCursor(2, 5);
		vt100.eraseToCursor();
		assertEquals(2, vt100.getCursorLine());
		assertEquals(3, vt100.getCursorColumn());
		assertEqualsTerm("aaaa\n" + "bbbb\n" + "cccc\n" + "dddd\n" + "eeee\n" + "ffff\n" + "    \n" + "    \n" + "    ",
				toMultiLineText(term));
	}

	@Test
	public void testEraseAll() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		vt100.setDimensions(3, 4);
		fill(term, "0000\n" + "1111\n" + "2222\n" + "3333\n" + "4444\n" + "5555");
		vt100.eraseAll();
		// the screen goes into the history; with no room to grow, the oldest lines make way
		assertEqualsTerm("3333\n" + "4444\n" + "5555\n" + "    \n" + "    \n" + "    ", toMultiLineText(term));
	}

	@Test
	public void testEraseAllKeepsTheScreenInHistory() {
		// also on the buffer the terminal actually uses
		for (ITerminalTextData term : new ITerminalTextData[] { makeITerminalTextData(), new TerminalTextData() }) {
			IVT100EmulatorBackend vt100 = makeBakend(term);
			term.setMaxHeight(100);
			vt100.setDimensions(4, 4);
			fill(term, "0000\n" + "1111\n" + "2222\n" + "3333\n" + "4444\n" + "    ");
			vt100.setCursor(2, 1);
			vt100.eraseAll();
			// the screen was 2222, 3333, 4444 and a blank line, which is not kept
			assertEqualsTerm("0000\n" + "1111\n" + "2222\n" + "3333\n" + "4444\n" + "    \n" + "    \n" + "    \n" + "    ",
					toMultiLineText(term));
			// erasing does not move the cursor
			assertEquals(2, vt100.getCursorLine());
			assertEquals(1, vt100.getCursorColumn());
			assertEquals(7, term.getCursorLine()); // the model's cursor too, on the screen's row 2
			// a blank screen adds nothing
			vt100.eraseAll();
			assertEquals(9, term.getHeight());
		}
	}

	@Test
	public void testEraseLine() {
		String s = "abcde\n" + "fghij\n" + "klmno\n" + "pqrst\n" + "uvwxy\n" + "zABCD\n" + "EFGHI";

		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);

		vt100.setDimensions(3, 5);
		fill(term, s);
		vt100.setCursor(0, 3);
		vt100.eraseLine();
		assertEquals(0, vt100.getCursorLine());
		assertEquals(3, vt100.getCursorColumn());
		assertEqualsTerm("abcde\n" + "fghij\n" + "klmno\n" + "pqrst\n" + "     \n" + "zABCD\n" + "EFGHI",
				toMultiLineText(term));

		vt100.setDimensions(3, 5);
		fill(term, s);
		vt100.setCursor(2, 3);
		vt100.eraseLine();
		assertEquals(2, vt100.getCursorLine());
		assertEquals(3, vt100.getCursorColumn());
		assertEqualsTerm("abcde\n" + "fghij\n" + "klmno\n" + "pqrst\n" + "uvwxy\n" + "zABCD\n" + "     ",
				toMultiLineText(term));
	}

	@Test
	public void testEraseLineToEnd() {
		String s = "abcde\n" + "fghij\n" + "klmno\n" + "pqrst\n" + "uvwxy\n" + "zABCD\n" + "EFGHI";

		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);

		vt100.setDimensions(3, 5);
		fill(term, s);
		vt100.setCursor(0, 3);
		vt100.eraseLineToEnd();
		assertEquals(0, vt100.getCursorLine());
		assertEquals(3, vt100.getCursorColumn());
		assertEqualsTerm("abcde\n" + "fghij\n" + "klmno\n" + "pqrst\n" + "uvw  \n" + "zABCD\n" + "EFGHI",
				toMultiLineText(term));

		vt100.setDimensions(3, 5);
		fill(term, s);
		vt100.setCursor(0, 0);
		vt100.eraseLineToEnd();
		assertEquals(0, vt100.getCursorLine());
		assertEquals(0, vt100.getCursorColumn());
		assertEqualsTerm("abcde\n" + "fghij\n" + "klmno\n" + "pqrst\n" + "     \n" + "zABCD\n" + "EFGHI",
				toMultiLineText(term));

		vt100.setDimensions(3, 5);
		fill(term, s);
		vt100.setCursor(2, 3);
		vt100.eraseLineToEnd();
		assertEquals(2, vt100.getCursorLine());
		assertEquals(3, vt100.getCursorColumn());
		assertEqualsTerm("abcde\n" + "fghij\n" + "klmno\n" + "pqrst\n" + "uvwxy\n" + "zABCD\n" + "EFG  ",
				toMultiLineText(term));
		vt100.setDimensions(3, 5);
		fill(term, s);

		vt100.setCursor(2, 4);
		vt100.eraseLineToEnd();
		assertEquals(2, vt100.getCursorLine());
		assertEquals(4, vt100.getCursorColumn());
		assertEqualsTerm("abcde\n" + "fghij\n" + "klmno\n" + "pqrst\n" + "uvwxy\n" + "zABCD\n" + "EFGH ",
				toMultiLineText(term));

		vt100.setCursor(2, 5);
		vt100.eraseLineToEnd();
		assertEquals(2, vt100.getCursorLine());
		assertEquals(4, vt100.getCursorColumn());
		assertEqualsTerm("abcde\n" + "fghij\n" + "klmno\n" + "pqrst\n" + "uvwxy\n" + "zABCD\n" + "EFGH ",
				toMultiLineText(term));

	}

	@Test
	public void testEraseLineToCursor() {
		String s = "abcde\n" + "fghij\n" + "klmno\n" + "pqrst\n" + "uvwxy\n" + "zABCD\n" + "EFGHI";

		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);

		vt100.setDimensions(3, 5);
		fill(term, s);
		vt100.setCursor(0, 3);
		vt100.eraseLineToCursor();
		assertEquals(0, vt100.getCursorLine());
		assertEquals(3, vt100.getCursorColumn());
		assertEqualsTerm("abcde\n" + "fghij\n" + "klmno\n" + "pqrst\n" + "    y\n" + "zABCD\n" + "EFGHI",
				toMultiLineText(term));

		vt100.setDimensions(3, 5);
		fill(term, s);
		vt100.setCursor(0, 0);
		vt100.eraseLineToCursor();
		assertEquals(0, vt100.getCursorLine());
		assertEquals(0, vt100.getCursorColumn());
		assertEqualsTerm("abcde\n" + "fghij\n" + "klmno\n" + "pqrst\n" + " vwxy\n" + "zABCD\n" + "EFGHI",
				toMultiLineText(term));

		vt100.setDimensions(3, 5);
		fill(term, s);
		vt100.setCursor(2, 3);
		vt100.eraseLineToCursor();
		assertEquals(2, vt100.getCursorLine());
		assertEquals(3, vt100.getCursorColumn());
		assertEqualsTerm("abcde\n" + "fghij\n" + "klmno\n" + "pqrst\n" + "uvwxy\n" + "zABCD\n" + "    I",
				toMultiLineText(term));
		vt100.setDimensions(3, 5);
		fill(term, s);

		vt100.setCursor(2, 4);
		vt100.eraseLineToCursor();
		assertEquals(2, vt100.getCursorLine());
		assertEquals(4, vt100.getCursorColumn());
		assertEqualsTerm("abcde\n" + "fghij\n" + "klmno\n" + "pqrst\n" + "uvwxy\n" + "zABCD\n" + "     ",
				toMultiLineText(term));

		vt100.setCursor(2, 5);
		vt100.eraseLineToCursor();
		assertEquals(2, vt100.getCursorLine());
		assertEquals(4, vt100.getCursorColumn());
		assertEqualsTerm("abcde\n" + "fghij\n" + "klmno\n" + "pqrst\n" + "uvwxy\n" + "zABCD\n" + "     ",
				toMultiLineText(term));

	}

	@Test
	public void testInsertLines() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		String s = "0000\n" + "1111\n" + "2222\n" + "3333\n" + "4444\n" + "5555";
		vt100.setDimensions(3, 4);
		fill(term, s);
		vt100.setCursor(0, 0);
		vt100.insertLines(1);
		assertEqualsTerm("0000\n" + "1111\n" + "2222\n" + "    \n" + "3333\n" + "4444", toMultiLineText(term));

		fill(term, s);
		vt100.setCursor(1, 0);
		vt100.insertLines(1);
		assertEqualsTerm("0000\n" + "1111\n" + "2222\n" + "3333\n" + "    \n" + "4444", toMultiLineText(term));

		fill(term, s);
		vt100.setCursor(1, 0);
		vt100.insertLines(2);
		assertEqualsTerm("0000\n" + "1111\n" + "2222\n" + "3333\n" + "    \n" + "    ", toMultiLineText(term));

		fill(term, s);
		vt100.setCursor(1, 3);
		vt100.insertLines(2);
		assertEqualsTerm("0000\n" + "1111\n" + "2222\n" + "3333\n" + "    \n" + "    ", toMultiLineText(term));

		vt100.setDimensions(6, 4);
		fill(term, s);
		vt100.setCursor(1, 3);
		vt100.insertLines(2);
		assertEqualsTerm("0000\n" + "    \n" + "    \n" + "1111\n" + "2222\n" + "3333", toMultiLineText(term));

		vt100.setDimensions(6, 4);
		fill(term, s);
		vt100.setCursor(1, 3);
		vt100.insertLines(7);
		assertEqualsTerm("0000\n" + "    \n" + "    \n" + "    \n" + "    \n" + "    ", toMultiLineText(term));

		vt100.setDimensions(6, 4);
		fill(term, s);
		vt100.setCursor(0, 0);
		vt100.insertLines(7);
		assertEqualsTerm("    \n" + "    \n" + "    \n" + "    \n" + "    \n" + "    ", toMultiLineText(term));

		vt100.setDimensions(6, 4);
		fill(term, s);
		vt100.setCursor(0, 0);
		vt100.insertLines(5);
		assertEqualsTerm("    \n" + "    \n" + "    \n" + "    \n" + "    \n" + "0000", toMultiLineText(term));
	}

	@Test
	public void testDeleteCharacters() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		vt100.setDimensions(3, 4);
		String s = "aaaa\n" + "bbbb\n" + "cccc\n" + "dddd\n" + "eeee\n" + "ffff\n" + "1234\n" + "4567\n" + "9012";
		fill(term, s);
		vt100.setCursor(0, 0);
		vt100.deleteCharacters(1);
		assertEqualsTerm("aaaa\n" + "bbbb\n" + "cccc\n" + "dddd\n" + "eeee\n" + "ffff\n" + "234 \n" + "4567\n" + "9012",
				toMultiLineText(term));

		fill(term, s);
		vt100.setCursor(1, 1);
		vt100.deleteCharacters(1);
		assertEqualsTerm("aaaa\n" + "bbbb\n" + "cccc\n" + "dddd\n" + "eeee\n" + "ffff\n" + "1234\n" + "467 \n" + "9012",
				toMultiLineText(term));

		fill(term, s);
		vt100.setCursor(1, 1);
		vt100.deleteCharacters(2);
		assertEqualsTerm("aaaa\n" + "bbbb\n" + "cccc\n" + "dddd\n" + "eeee\n" + "ffff\n" + "1234\n" + "47  \n" + "9012",
				toMultiLineText(term));

		vt100.setDimensions(1, 10);
		fill(term, "0123456789");
		vt100.setCursor(0, 0);
		vt100.deleteCharacters(10);
		assertEqualsTerm("          ", toMultiLineText(term));

		vt100.setDimensions(1, 10);
		fill(term, "0123456789");
		vt100.setCursor(0, 0);
		vt100.deleteCharacters(14);
		assertEqualsTerm("          ", toMultiLineText(term));

		vt100.setDimensions(1, 10);
		fill(term, "0123456789");
		vt100.setCursor(0, 3);
		vt100.deleteCharacters(0);
		assertEqualsTerm("0123456789", toMultiLineText(term));

		vt100.setDimensions(1, 10);
		fill(term, "0123456789");
		vt100.setCursor(0, 3);
		vt100.deleteCharacters(2);
		assertEqualsTerm("01256789  ", toMultiLineText(term));

		vt100.setDimensions(1, 10);
		fill(term, "0123456789");
		vt100.setCursor(0, 3);
		vt100.deleteCharacters(14);
		assertEqualsTerm("012       ", toMultiLineText(term));

	}

	@Test
	public void testDeleteLines() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		String s = "0000\n" + "1111\n" + "2222\n" + "3333\n" + "4444\n" + "5555";
		vt100.setDimensions(3, 4);
		fill(term, s);
		vt100.setCursor(0, 0);
		vt100.deleteLines(1);
		assertEqualsTerm("0000\n" + "1111\n" + "2222\n" + "4444\n" + "5555\n" + "    ", toMultiLineText(term));

		fill(term, s);
		vt100.setCursor(1, 0);
		vt100.deleteLines(1);
		assertEqualsTerm("0000\n" + "1111\n" + "2222\n" + "3333\n" + "5555\n" + "    ", toMultiLineText(term));

		fill(term, s);
		vt100.setCursor(1, 0);
		vt100.deleteLines(2);
		assertEqualsTerm("0000\n" + "1111\n" + "2222\n" + "3333\n" + "    \n" + "    ", toMultiLineText(term));

		fill(term, s);
		vt100.setCursor(1, 3);
		vt100.deleteLines(2);
		assertEqualsTerm("0000\n" + "1111\n" + "2222\n" + "3333\n" + "    \n" + "    ", toMultiLineText(term));

		vt100.setDimensions(6, 4);
		fill(term, s);
		vt100.setCursor(1, 3);
		vt100.deleteLines(2);
		assertEqualsTerm("0000\n" + "3333\n" + "4444\n" + "5555\n" + "    \n" + "    ", toMultiLineText(term));

		vt100.setDimensions(6, 4);
		fill(term, s);
		vt100.setCursor(1, 3);
		vt100.deleteLines(7);
		assertEqualsTerm("0000\n" + "    \n" + "    \n" + "    \n" + "    \n" + "    ", toMultiLineText(term));

		vt100.setDimensions(6, 4);
		fill(term, s);
		vt100.setCursor(0, 0);
		vt100.deleteLines(7);
		assertEqualsTerm("    \n" + "    \n" + "    \n" + "    \n" + "    \n" + "    ", toMultiLineText(term));

		vt100.setDimensions(6, 4);
		fill(term, s);
		vt100.setCursor(0, 0);
		vt100.deleteLines(5);
		assertEqualsTerm("5555\n" + "    \n" + "    \n" + "    \n" + "    \n" + "    ", toMultiLineText(term));
	}

	@Test
	public void testGetDefaultStyle() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		TerminalStyle style = TerminalStyle.getStyle(WHITE, BLACK);
		vt100.setDefaultStyle(style);
		assertSame(style, vt100.getDefaultStyle());
		TerminalStyle style2 = style.setBold(true);
		vt100.setDefaultStyle(style2);
		assertSame(style2, vt100.getDefaultStyle());
	}

	@Test
	public void testGetStyle() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		TerminalStyle style = TerminalStyle.getStyle(WHITE, BLACK);
		vt100.setStyle(style);
		assertSame(style, vt100.getStyle());
		TerminalStyle style2 = style.setBold(true);
		vt100.setStyle(style2);
		assertSame(style2, vt100.getStyle());
	}

	@Test
	public void testAppendString() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(6);
		vt100.setDimensions(3, 4);
		vt100.setCursor(0, 0);
		assertEqualsTerm("    \n" + "    \n" + "    ", toMultiLineText(term));
		vt100.appendString("012");
		assertEqualsTerm("012 \n" + "    \n" + "    ", toMultiLineText(term));
		assertEquals(0, vt100.getCursorLine());
		assertEquals(3, vt100.getCursorColumn());
		vt100.appendString("3");
		assertEqualsTerm("0123\n" + "    \n" + "    ", toMultiLineText(term));
		assertEquals(1, vt100.getCursorLine());
		assertEquals(0, vt100.getCursorColumn());

		vt100.appendString("567890");
		assertEqualsTerm("0123\n" + "5678\n" + "90  ", toMultiLineText(term));
		assertEquals(2, vt100.getCursorLine());
		assertEquals(2, vt100.getCursorColumn());

		vt100.appendString("a");
		assertEqualsTerm("0123\n" + "5678\n" + "90a ", toMultiLineText(term));
		assertEquals(2, vt100.getCursorLine());
		assertEquals(3, vt100.getCursorColumn());

		vt100.appendString("b");
		assertEqualsTerm("0123\n" + "5678\n" + "90ab\n" + "    ", toMultiLineText(term));
		assertEquals(2, vt100.getCursorLine());
		assertEquals(0, vt100.getCursorColumn());

		vt100.appendString("cd");
		assertEqualsTerm("0123\n" + "5678\n" + "90ab\n" + "cd  ", toMultiLineText(term));
		assertEquals(2, vt100.getCursorLine());
		assertEquals(2, vt100.getCursorColumn());

		vt100.appendString("efgh");
		assertEqualsTerm("0123\n" + "5678\n" + "90ab\n" + "cdef\n" + "gh  ", toMultiLineText(term));
		assertEquals(2, vt100.getCursorLine());
		assertEquals(2, vt100.getCursorColumn());

		vt100.appendString("ijklmnopqrstuvwx");
		assertEqualsTerm("cdef\n" + "ghij\n" + "klmn\n" + "opqr\n" + "stuv\n" + "wx  ", toMultiLineText(term));
		assertEquals(2, vt100.getCursorLine());
		assertEquals(2, vt100.getCursorColumn());

		vt100.setCursor(1, 1);
		vt100.appendString("123");
		assertEqualsTerm("cdef\n" + "ghij\n" + "klmn\n" + "opqr\n" + "s123\n" + "wx  ", toMultiLineText(term));
		assertEquals(2, vt100.getCursorLine());
		assertEquals(0, vt100.getCursorColumn());

		vt100.setCursor(1, 1);
		vt100.appendString("ABCDEFGHIJKL");
		assertEqualsTerm("klmn\n" + "opqr\n" + "sABC\n" + "DEFG\n" + "HIJK\n" + "L   ", toMultiLineText(term));
		assertEquals(2, vt100.getCursorLine());
		assertEquals(1, vt100.getCursorColumn());
	}

	@Test
	public void testProcessNewline() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		String s = "0000\n" + "1111\n" + "2222\n" + "3333\n" + "4444\n" + "5555";
		term.setMaxHeight(6);
		vt100.setDimensions(3, 4);
		vt100.setCursor(0, 0);
		fill(term, s);
		assertEquals(0, vt100.getCursorLine());
		assertEquals(0, vt100.getCursorColumn());
		vt100.processNewline();
		assertEqualsTerm(s, toMultiLineText(term));
		assertEquals(1, vt100.getCursorLine());
		assertEquals(0, vt100.getCursorColumn());
		vt100.setCursorColumn(3);
		vt100.processNewline();
		assertEqualsTerm(s, toMultiLineText(term));
		assertEquals(2, vt100.getCursorLine());
		assertEquals(3, vt100.getCursorColumn());

		vt100.processNewline();
		assertEqualsTerm("1111\n" + "2222\n" + "3333\n" + "4444\n" + "5555\n" + "    ", toMultiLineText(term));
		assertEquals(2, vt100.getCursorLine());
		assertEquals(3, vt100.getCursorColumn());

		vt100.processNewline();
		assertEqualsTerm("2222\n" + "3333\n" + "4444\n" + "5555\n" + "    \n" + "    ", toMultiLineText(term));
		assertEquals(2, vt100.getCursorLine());
		assertEquals(3, vt100.getCursorColumn());
	}

	@Test
	public void testSetCursorLine() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(6);
		vt100.setDimensions(3, 4);
		// the cursor still at the beginning....
		assertEquals(0, vt100.getCursorLine());
		assertEquals(0, vt100.getCursorColumn());
		vt100.setCursor(0, 2);
		vt100.setCursorLine(1);
		assertEquals(1, vt100.getCursorLine());
		assertEquals(2, vt100.getCursorColumn());
		vt100.setCursor(0, -2);
		vt100.setCursorLine(-1);
		assertEquals(0, vt100.getCursorLine());
		assertEquals(0, vt100.getCursorColumn());
		vt100.setCursor(0, 10);
		vt100.setCursorLine(10);
		assertEquals(2, vt100.getCursorLine());
		assertEquals(3, vt100.getCursorColumn());
	}

	@Test
	public void testSetCursorAndSetDimensions() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(10);
		vt100.setDimensions(3, 4);
		// the cursor still at the beginning....
		assertEquals(0, vt100.getCursorLine());
		assertEquals(0, vt100.getCursorColumn());
		vt100.setDimensions(6, 4);
		assertEquals(0, vt100.getCursorLine());
		assertEquals(0, vt100.getCursorColumn());
		vt100.setCursor(2, 3);
		vt100.setDimensions(8, 4);
		assertEquals(2, vt100.getCursorLine());
		assertEquals(3, vt100.getCursorColumn());
	}

	@Test
	public void testSetCursorColumn() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(6);
		vt100.setDimensions(3, 4);
		assertEquals(0, vt100.getCursorLine());
		assertEquals(0, vt100.getCursorColumn());
		vt100.setCursor(1, 0);
		vt100.setCursorColumn(2);
		assertEquals(1, vt100.getCursorLine());
		assertEquals(2, vt100.getCursorColumn());
		vt100.setCursor(-1, -2);
		vt100.setCursorColumn(-2);
		assertEquals(0, vt100.getCursorLine());
		assertEquals(0, vt100.getCursorColumn());
		vt100.setCursor(10, 0);
		vt100.setCursorColumn(10);
		assertEquals(2, vt100.getCursorLine());
		assertEquals(3, vt100.getCursorColumn());
	}

	@Test
	public void testSetCursor() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(6);
		vt100.setDimensions(3, 4);
		assertEquals(0, vt100.getCursorLine());
		assertEquals(0, vt100.getCursorColumn());
		vt100.setCursor(0, 0);
		assertEquals(0, vt100.getCursorLine());
		assertEquals(0, vt100.getCursorColumn());
		vt100.setCursor(1, 2);
		assertEquals(1, vt100.getCursorLine());
		assertEquals(2, vt100.getCursorColumn());
		vt100.setCursor(-1, -2);
		assertEquals(0, vt100.getCursorLine());
		assertEquals(0, vt100.getCursorColumn());
		vt100.setCursor(10, 10);
		assertEquals(2, vt100.getCursorLine());
		assertEquals(3, vt100.getCursorColumn());
	}

	@Test
	public void testVT100LineWrappingOn() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(10);
		vt100.setDimensions(6, 4);
		vt100.setVT100LineWrapping(true);
		vt100.appendString("abcd");
		vt100.setCursorColumn(0);
		vt100.processNewline();
		vt100.appendString("1234");
		vt100.setCursorColumn(0);
		vt100.processNewline();
		assertEquals(2, vt100.getCursorLine());
	}

	@Test
	public void testVT100LineWrappingOff() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(10);
		vt100.setDimensions(6, 4);
		vt100.setVT100LineWrapping(false);
		vt100.appendString("abcd");
		vt100.setCursorColumn(0);
		vt100.processNewline();
		vt100.appendString("1234");
		vt100.setCursorColumn(0);
		vt100.processNewline();
		assertEquals(4, vt100.getCursorLine());
	}

	@Test
	public void testWrappedLines() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(10);
		vt100.setDimensions(6, 4);
		vt100.setVT100LineWrapping(true);
		vt100.appendString("abcd123");
		vt100.setCursorColumn(0);
		vt100.processNewline();
		vt100.appendString("abc");
		vt100.setCursorColumn(0);
		vt100.processNewline();
		vt100.appendString("1234abcd");
		assertEquals(4, vt100.getCursorLine());
		assertTrue(term.isWrappedLine(0));
		assertFalse(term.isWrappedLine(1));
		assertFalse(term.isWrappedLine(2));
		assertTrue(term.isWrappedLine(3));
	}

	@Test
	public void testInsertMode() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(10);
		vt100.setDimensions(4, 6);
		// replace mode
		vt100.appendString("123");
		vt100.setCursorColumn(0);
		vt100.appendString("abc");
		assertEquals("abc", new String(term.getChars(0)));
		vt100.clearAll();
		// insert mode
		vt100.setCursorColumn(0);
		vt100.appendString("123");
		vt100.setCursorColumn(0);
		vt100.setInsertMode(true);
		vt100.appendString("abc");
		vt100.setInsertMode(false);
		assertEquals("abc123", new String(term.getChars(0)));
	}

	@Test
	public void testScrollRegion() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(10);
		vt100.setDimensions(8, 6);
		vt100.appendString("123");
		vt100.setCursorColumn(0);
		vt100.processNewline();
		vt100.appendString("456");
		vt100.setCursorColumn(0);
		vt100.processNewline();
		vt100.appendString("789");
		vt100.setCursorColumn(0);
		vt100.processNewline();
		vt100.appendString("abc");
		vt100.setCursorColumn(0);
		vt100.processNewline();
		vt100.appendString("def");
		vt100.setCursorColumn(0);
		vt100.processNewline();
		vt100.appendString("ghi");

		// test scroll within region
		vt100.setCursorLine(1);
		vt100.setScrollRegion(1, 4);
		vt100.scrollUp(1);
		assertEquals("123", new String(term.getChars(0)));
		assertEquals("789", new String(term.getChars(1)));
		assertEquals("abc", new String(term.getChars(2)));
		assertEquals("def", new String(term.getChars(3)));
		assertNull(term.getChars(4));
		assertEquals("ghi", new String(term.getChars(5)));
		vt100.scrollDown(1);
		assertEquals("123", new String(term.getChars(0)));
		assertNull(term.getChars(1));
		assertEquals("789", new String(term.getChars(2)));
		assertEquals("abc", new String(term.getChars(3)));
		assertEquals("def", new String(term.getChars(4)));
		assertEquals("ghi", new String(term.getChars(5)));

		// test scroll without region
		vt100.setScrollRegion(-1, -1);
		vt100.scrollDown(1);
		assertNull(term.getChars(0));
		assertEquals("123", new String(term.getChars(1)));
		assertNull(term.getChars(2));
		assertEquals("789", new String(term.getChars(3)));
		assertEquals("abc", new String(term.getChars(4)));
		assertEquals("def", new String(term.getChars(5)));
		assertEquals("ghi", new String(term.getChars(6)));
		vt100.scrollUp(1);
		assertEquals("123", new String(term.getChars(0)));
		assertNull(term.getChars(1));
		assertEquals("789", new String(term.getChars(2)));
		assertEquals("abc", new String(term.getChars(3)));
		assertEquals("def", new String(term.getChars(4)));
		assertEquals("ghi", new String(term.getChars(5)));

		// test scroll by newline
		vt100.setScrollRegion(1, 4);
		vt100.setCursorLine(4);
		vt100.processNewline();
		assertEquals("123", new String(term.getChars(0)));
		assertEquals("789", new String(term.getChars(1)));
		assertEquals("abc", new String(term.getChars(2)));
		assertEquals("def", new String(term.getChars(3)));
		assertNull(term.getChars(4));
		assertEquals("ghi", new String(term.getChars(5)));
	}

	@Test
	public void testEraseCharacters() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		vt100.setDimensions(4, 4);
		String s = "aaaa\n" + "bcde\n" + "1234\n" + "5678";
		fill(term, s);
		vt100.setCursor(0, 0);
		vt100.eraseCharacters(1);
		assertEqualsTerm(" aaa\n" + "bcde\n" + "1234\n" + "5678", toMultiLineText(term));

		fill(term, s);
		vt100.setCursor(1, 0);
		vt100.eraseCharacters(1);
		assertEqualsTerm("aaaa\n" + " cde\n" + "1234\n" + "5678", toMultiLineText(term));

		fill(term, s);
		vt100.setCursor(2, 1);
		vt100.eraseCharacters(2);
		assertEqualsTerm("aaaa\n" + "bcde\n" + "1  4\n" + "5678", toMultiLineText(term));
	}

	// ---------------------------------------------------------------------------------------------
	// Tests for how scrolling interacts with the scroll-back history.
	// ---------------------------------------------------------------------------------------------

	/**
	 * Regression guard: a newline at the bottom of the full window (no scroll region) grows the
	 * scroll-back history. This is what makes ordinary command output scrollable and must not change.
	 */
	@Test
	public void testNewlineWithoutScrollRegionGrowsHistory() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(6);
		vt100.setDimensions(3, 4);
		fill(term, "0000\n" + "1111\n" + "2222");
		assertEquals(3, term.getHeight());

		vt100.setCursor(2, 0);
		vt100.processNewline();

		// the model grew by one line: the former content is kept and a blank line was appended
		assertEquals(4, term.getHeight());
		assertEquals("0000", new String(term.getChars(0)));
		assertEquals("1111", new String(term.getChars(1)));
		assertEquals("2222", new String(term.getChars(2)));
		assertNull(term.getChars(3));
	}

	/**
	 * Regression guard: a newline at the bottom of a scroll region whose top margin is <em>not</em>
	 * the top of the screen scrolls in place and discards the top line of the region. The lines above
	 * and below the region are untouched and no history is created. This must not change.
	 */
	@Test
	public void testNewlineInScrollRegionWithTopMarginDiscardsTopLine() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(10);
		vt100.setDimensions(5, 4);
		fill(term, "0000\n" + "1111\n" + "2222\n" + "3333\n" + "4444");

		vt100.setScrollRegion(1, 3); // rows 1..3, top margin is row 1 (not the top of the screen)
		vt100.setCursorLine(3);
		vt100.processNewline();

		assertEquals(5, term.getHeight()); // no history created
		assertEquals("0000", new String(term.getChars(0))); // header above the region is untouched
		assertEquals("2222", new String(term.getChars(1))); // "1111" was discarded
		assertEquals("3333", new String(term.getChars(2)));
		assertNull(term.getChars(3)); // vacated line at the bottom of the region
		assertEquals("4444", new String(term.getChars(4))); // footer below the region is untouched
	}

	/**
	 * Regression guard: a reverse line feed at the top of a scroll region scrolls the region down in
	 * place (used heavily by full screen applications such as Codex). Must not change.
	 */
	@Test
	public void testReverseLineFeedAtTopOfRegionScrollsDown() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(10);
		vt100.setDimensions(5, 4);
		fill(term, "0000\n" + "1111\n" + "2222\n" + "3333\n" + "4444");

		vt100.setScrollRegion(1, 3);
		vt100.setCursorLine(1); // top of the region
		vt100.processReverseLineFeed();

		assertEquals(5, term.getHeight());
		assertEquals("0000", new String(term.getChars(0))); // header untouched
		assertNull(term.getChars(1)); // new blank line at the top of the region
		assertEquals("1111", new String(term.getChars(2)));
		assertEquals("2222", new String(term.getChars(3))); // "3333" was discarded
		assertEquals("4444", new String(term.getChars(4))); // footer untouched
	}

	/**
	 * A newline at the bottom of a top-anchored scroll region moves the displaced top line into
	 * the scroll-back history instead of discarding it.
	 */
	@Test
	public void testNewlineInTopAnchoredScrollRegionMovesTopLineToHistory() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(10);
		vt100.setDimensions(5, 4);
		fill(term, "0000\n" + "1111\n" + "2222\n" + "3333\n" + "4444");

		vt100.setScrollRegion(0, 3); // rows 0..3, top margin is the top of the screen; row 4 is fixed
		vt100.setCursorLine(3);
		vt100.processNewline();

		assertEquals(6, term.getHeight()); // one line of history was created
		assertEquals("0000", new String(term.getChars(0))); // ... holding the displaced top line
		// the screen is now lines 1..5 of the model
		assertEquals("1111", new String(term.getChars(1)));
		assertEquals("2222", new String(term.getChars(2)));
		assertEquals("3333", new String(term.getChars(3)));
		assertNull(term.getChars(4)); // vacated line at the bottom of the region
		assertEquals("4444", new String(term.getChars(5))); // footer below the region is untouched
		assertEquals(3, vt100.getCursorLine()); // cursor stays at the bottom of the region
	}

	/**
	 * The same, once the scroll-back is full: the model no longer grows, so the oldest history line
	 * is dropped instead. This is the steady state of a long running full screen application.
	 */
	@Test
	public void testNewlineInTopAnchoredScrollRegionWithFullHistoryDropsOldestLine() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(6);
		vt100.setDimensions(5, 4);
		fill(term, "hhhh\n" + "0000\n" + "1111\n" + "2222\n" + "3333\n" + "4444");
		assertEquals(6, term.getHeight()); // one line of history, five lines of screen

		vt100.setScrollRegion(0, 3);
		vt100.setCursorLine(3);
		vt100.processNewline();

		assertEquals(6, term.getHeight()); // capped, so "hhhh" fell out of the history
		assertEquals("0000", new String(term.getChars(0))); // the displaced top line took its place
		assertEquals("1111", new String(term.getChars(1)));
		assertEquals("2222", new String(term.getChars(2)));
		assertEquals("3333", new String(term.getChars(3)));
		assertNull(term.getChars(4)); // vacated line at the bottom of the region
		assertEquals("4444", new String(term.getChars(5))); // footer below the region is untouched
		assertEquals(3, vt100.getCursorLine());
	}

	/**
	 * With a full history the scroll must reach snapshots as one upward shift of history and region,
	 * otherwise selections in the region are not moved along with the text.
	 */
	@Test
	public void testNewlineInTopAnchoredScrollRegionWithFullHistoryNotifiesScrollToSnapshots() {
		ITerminalTextData term = new TerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(6);
		vt100.setDimensions(5, 4);
		fill(term, "hhhh\n" + "0000\n" + "1111\n" + "2222\n" + "3333\n" + "4444");
		ITerminalTextDataSnapshot snapshot = term.makeSnapshot();
		snapshot.updateSnapshot(true);

		vt100.setScrollRegion(0, 3);
		vt100.setCursorLine(3);
		vt100.processNewline();
		snapshot.updateSnapshot(true);

		assertEquals(0, snapshot.getScrollWindowStartLine());
		assertEquals(5, snapshot.getScrollWindowSize()); // history and region, not the footer
		assertEquals(-1, snapshot.getScrollWindowShift());
		assertEquals("0000", new String(snapshot.getChars(0)));
		assertEquals("1111", new String(snapshot.getChars(1)));
		assertEquals("2222", new String(snapshot.getChars(2)));
		assertEquals("3333", new String(snapshot.getChars(3)));
		assertNull(snapshot.getChars(4));
		assertEquals("4444", new String(snapshot.getChars(5)));
	}

	/**
	 * A footer of several lines stays in place, both while the history grows and once it is full.
	 */
	@Test
	public void testNewlineInTopAnchoredScrollRegionWithTallFooter() {
		ITerminalTextData term = new TerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(6);
		vt100.setDimensions(5, 4);
		fill(term, "0000\n" + "1111\n" + "2222\n" + "3333\n" + "4444");
		vt100.setScrollRegion(0, 2);
		vt100.setCursorLine(2);

		vt100.processNewline(); // the history grows
		assertEquals(6, term.getHeight());
		assertEquals("0000", new String(term.getChars(0)));
		assertEquals("1111", new String(term.getChars(1)));
		assertEquals("2222", new String(term.getChars(2)));
		assertNull(term.getChars(3));
		assertEquals("3333", new String(term.getChars(4)));
		assertEquals("4444", new String(term.getChars(5)));

		vt100.processNewline(); // the history is full
		assertEquals(6, term.getHeight());
		assertEquals("1111", new String(term.getChars(0)));
		assertEquals("2222", new String(term.getChars(1)));
		assertNull(term.getChars(2));
		assertNull(term.getChars(3));
		assertEquals("3333", new String(term.getChars(4)));
		assertEquals("4444", new String(term.getChars(5)));
		assertEquals(2, vt100.getCursorLine());
	}

	/**
	 * A top-anchored scroll region that covers the whole screen has no fixed lines below it, so the
	 * screen just moves up by one line.
	 */
	@Test
	public void testNewlineInTopAnchoredScrollRegionCoveringWholeScreen() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(10);
		vt100.setDimensions(5, 4);
		fill(term, "0000\n" + "1111\n" + "2222\n" + "3333\n" + "4444");

		vt100.setScrollRegion(0, 4); // the region is the whole screen
		vt100.setCursorLine(4);
		vt100.processNewline();

		assertEquals(6, term.getHeight());
		assertEquals("0000", new String(term.getChars(0))); // displaced top line
		assertEquals("1111", new String(term.getChars(1)));
		assertEquals("2222", new String(term.getChars(2)));
		assertEquals("3333", new String(term.getChars(3)));
		assertEquals("4444", new String(term.getChars(4)));
		assertNull(term.getChars(5)); // new blank line at the bottom of the screen
		assertEquals(4, vt100.getCursorLine());
	}

	@Test
	public void testAppendStringWide() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(4);
		vt100.setDimensions(4, 10);
		vt100.setCursor(0, 0);
		// a wide character takes two cells, the second holding a null filler
		vt100.appendString("한글");
		assertEqualsTerm("한 글       \n" + "          \n" + "          \n" + "          ", toMultiLineText(term));
		assertEquals(4, vt100.getCursorColumn());
		vt100.setCursor(1, 0);
		vt100.appendString("a한b");
		assertEqualsTerm("한 글       \n" + "a한 b      \n" + "          \n" + "          ", toMultiLineText(term));
		assertEquals(4, vt100.getCursorColumn());
		// a character beyond the BMP is two chars in two cells
		vt100.setCursor(2, 0);
		vt100.appendString("a😀b");
		assertEquals(4, vt100.getCursorColumn());
		assertEquals("a😀b", new String(term.getChars(2), 0, 4));
		// a combining mark takes no cell
		vt100.setCursor(3, 0);
		vt100.appendString("e\u0301x");
		assertEquals(2, vt100.getCursorColumn());
	}

	@Test
	public void testAppendStringWideAtMargin() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(4);
		vt100.setDimensions(4, 5);
		vt100.setCursor(0, 0);
		vt100.appendString("abc한");
		assertEqualsTerm("abc한 \n" + "     \n" + "     \n" + "     ", toMultiLineText(term));
		// a wide character is never split across the margin: it goes to the next line whole
		vt100.setCursor(1, 0);
		vt100.appendString("abcd한");
		assertEqualsTerm("abc한 \n" + "abcd \n" + "한    \n" + "     ", toMultiLineText(term));
		assertTrue(term.isWrappedLine(1));
		assertEquals(2, vt100.getCursorLine());
		assertEquals(2, vt100.getCursorColumn());
	}

	@Test
	public void testOverwriteHalfOfWide() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(4);
		vt100.setDimensions(4, 10);
		// writing over the glyph leaves its filler blank, and over the filler leaves the glyph blank
		vt100.setCursor(0, 0);
		vt100.appendString("한글");
		vt100.setCursor(0, 0);
		vt100.appendString("x");
		assertEquals("x 글\000", new String(term.getChars(0), 0, 4));
		vt100.setCursor(1, 0);
		vt100.appendString("한글");
		vt100.setCursor(1, 1);
		vt100.appendString("x");
		assertEquals(" x글\000", new String(term.getChars(1), 0, 4));
		vt100.setCursor(2, 0);
		vt100.appendString("한글");
		vt100.setCursor(2, 3);
		vt100.appendString("나");
		assertEquals("한\000 나\000", new String(term.getChars(2), 0, 5));
		// narrow over narrow is untouched by any of this
		vt100.setCursor(3, 0);
		vt100.appendString("abcd");
		vt100.setCursor(3, 1);
		vt100.appendString("XY");
		assertEquals("aXYd", new String(term.getChars(3), 0, 4));
	}

	@Test
	public void testInsertModeWide() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(1);
		vt100.setDimensions(1, 10);
		vt100.setCursor(0, 0);
		vt100.appendString("abcdef");
		vt100.setCursorColumn(1);
		vt100.setInsertMode(true);
		vt100.appendString("한");
		// pushes the rest along by two cells, not one
		assertEquals("a한\000bcdef", new String(term.getChars(0), 0, 8));
	}

	@Test
	public void testInsertModeBeyondBmp() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(4);
		vt100.setDimensions(4, 10);
		vt100.setCursor(0, 0);
		vt100.appendString("abc");
		vt100.setCursorColumn(0);
		vt100.setInsertMode(true);
		// U+1D400 is one column wide and takes one cell, its two chars kept beside the line
		vt100.appendString("\uD835\uDC00");
		vt100.setInsertMode(false);
		assertEquals("\uD835\uDC00", Cells.text(term, 0, 0));
		assertEquals(1, term.getCellWidth(0, 0));
		assertEquals("abc", new String(term.getChars(0), 1, 3));
	}

	@Test
	public void testOverwriteHalfOfBeyondBmp() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(4);
		vt100.setDimensions(4, 10);
		// writing over either cell of a surrogate pair blanks the other one
		vt100.setCursor(0, 0);
		vt100.appendString("a😀b");
		vt100.setCursor(0, 2);
		vt100.appendString("x");
		assertEquals("a xb", new String(term.getChars(0), 0, 4));
		vt100.setCursor(1, 0);
		vt100.appendString("a😀b");
		vt100.setCursor(1, 1);
		vt100.appendString("x");
		assertEquals("ax b", new String(term.getChars(1), 0, 4));
	}

	@Test
	public void testZeroCountEditsKeepWide() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(1);
		vt100.setDimensions(1, 5);
		vt100.setCursor(0, 0);
		vt100.appendString("a한b");
		// a count of zero changes nothing, also next to or inside a wide character
		for (int col : new int[] { 1, 2, 3 }) {
			vt100.setCursor(0, col);
			vt100.insertCharacters(0);
			vt100.deleteCharacters(0);
			vt100.eraseCharacters(0);
			assertEquals("a한\000b", new String(term.getChars(0), 0, 4));
		}
	}

	@Test
	public void testEraseCharactersWide() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(3);
		vt100.setDimensions(3, 5);
		// erasing either half of a wide character erases all of it
		vt100.setCursor(0, 0);
		vt100.appendString("한x");
		vt100.setCursor(0, 1);
		vt100.eraseCharacters(1);
		assertEquals("\000\000x", new String(term.getChars(0), 0, 3));
		vt100.setCursor(1, 0);
		vt100.appendString("한x");
		vt100.setCursor(1, 0);
		vt100.eraseCharacters(1);
		assertEquals("\000\000x", new String(term.getChars(1), 0, 3));
		vt100.setCursor(2, 0);
		vt100.appendString("a😀b");
		vt100.setCursor(2, 2);
		vt100.eraseCharacters(1);
		assertEquals("a\000\000b", new String(term.getChars(2), 0, 4));
	}

	@Test
	public void testEraseLineWide() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(3);
		vt100.setDimensions(3, 6);
		vt100.setCursor(0, 0);
		vt100.appendString("ab한cd");
		vt100.setCursor(0, 3);
		vt100.eraseLineToEnd();
		assertEquals("ab\000\000\000\000", new String(term.getChars(0)));
		vt100.setCursor(1, 0);
		vt100.appendString("ab한cd");
		vt100.setCursor(1, 2);
		vt100.eraseLineToCursor();
		assertEquals("\000\000\000\000cd", new String(term.getChars(1)));
	}

	@Test
	public void testInsertCharactersWide() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(4);
		vt100.setDimensions(4, 5);
		// a wide character pushed half past the margin is erased, as ECH erases
		vt100.setCursor(0, 0);
		vt100.appendString("abc한");
		vt100.setCursor(0, 0);
		vt100.insertCharacters(1);
		assertEquals("\000abc\000", new String(term.getChars(0)));
		// one split by the insertion is erased whole
		vt100.setCursor(1, 0);
		vt100.appendString("a한bc");
		vt100.setCursor(1, 2);
		vt100.insertCharacters(1);
		assertEquals("a\000\000\000b", new String(term.getChars(1)));
		// one at the cursor moves along whole
		vt100.setCursor(2, 0);
		vt100.appendString("a한bc");
		vt100.setCursor(2, 1);
		vt100.insertCharacters(1);
		assertEquals("a\000한\000b", new String(term.getChars(2)));
	}

	@Test
	public void testDeleteCharactersWide() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(4);
		vt100.setDimensions(4, 5);
		// deleting either half of a wide character leaves none of it
		vt100.setCursor(0, 0);
		vt100.appendString("a한bc");
		vt100.setCursor(0, 1);
		vt100.deleteCharacters(1);
		assertEquals("a\000bc\000", new String(term.getChars(0)));
		vt100.setCursor(1, 0);
		vt100.appendString("a한bc");
		vt100.setCursor(1, 2);
		vt100.deleteCharacters(1);
		assertEquals("a\000bc\000", new String(term.getChars(1)));
		vt100.setCursor(2, 0);
		vt100.appendString("ab😀c");
		vt100.setCursor(2, 0);
		vt100.deleteCharacters(3);
		assertEquals("\000c\000\000\000", new String(term.getChars(2)));
	}

	@Test
	public void testInsertModeWideWraps() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(2);
		vt100.setDimensions(2, 5);
		vt100.setCursor(0, 0);
		vt100.appendString("abcd");
		vt100.setCursor(1, 0);
		vt100.appendString("XYZ");
		vt100.setCursor(0, 4);
		vt100.setInsertMode(true);
		// the character does not fit and wraps: the room is made on the line it goes to
		vt100.appendString("한");
		assertEquals("abcd\000", new String(term.getChars(0)));
		assertEquals("한\000XYZ", new String(term.getChars(1)));
	}

	@Test
	public void testAppendStringWideBlanksMargin() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(4);
		vt100.setDimensions(4, 5);
		vt100.setCursor(0, 0);
		vt100.appendString("12345");
		// the cell a wrapping wide character leaves unused is erased, not left as it was
		vt100.setCursor(0, 0);
		vt100.appendString("abcd한");
		assertEquals("abcd\000", new String(term.getChars(0)));
		assertEquals("한\000", new String(term.getChars(1), 0, 2));
		// and a wide character half in that cell is blanked whole
		vt100.setCursor(2, 0);
		vt100.appendString("abc한");
		vt100.setCursor(2, 4);
		vt100.appendString("가");
		assertEquals("abc\000\000", new String(term.getChars(2)));
		assertEquals("가\000", new String(term.getChars(3), 0, 2));
	}

	@Test
	public void testAppendStringWideOneColumn() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(4);
		vt100.setDimensions(4, 1);
		vt100.setCursor(0, 0);
		// two chars do not fit in one cell: the pair is replaced, not stored half
		vt100.appendString("😀");
		assertEquals("\uFFFD", new String(term.getChars(0)));
		vt100.setCursor(1, 0);
		vt100.appendString("한");
		assertEquals("한", new String(term.getChars(1)));
	}

	@Test
	public void testAlternateScreenBuffer() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(100);
		vt100.setDimensions(3, 10);
		vt100.setCursor(0, 0);
		vt100.appendString("one\r\n");
		for (int i = 0; i < 5; i++) {
			vt100.appendString("more");
			vt100.processNewline();
			vt100.setCursorColumn(0);
		}
		vt100.appendString("last");
		int historyHeight = term.getHeight();
		assertTrue(historyHeight > 3);

		vt100.enableAlternateScreen(true);
		// no history to scroll back through, and none accumulates: scrolling drops the top line
		assertEquals(3, term.getHeight());
		assertEquals(3, term.getMaxHeight());
		vt100.appendString("alt");
		vt100.setCursor(2, 0);
		vt100.processNewline();
		vt100.processNewline();
		assertEquals(3, term.getHeight());
		assertNull(term.getChars(0));

		// resized while the program had the screen
		vt100.setDimensions(5, 7);
		vt100.enableAlternateScreen(false);
		// the buffer put back is as wide as the screen is now and at least as tall
		assertEquals(7, term.getWidth());
		assertTrue(term.getHeight() >= 5);
		assertEquals(100, term.getMaxHeight());
		assertEquals("last", new String(term.getChars(term.getHeight() - 1), 0, 4));
		vt100.appendString("x"); // a write past the old margin used to throw
		assertEquals(5, vt100.getCursorColumn());
		// the cursor is back on the line it left, now the bottom of a taller screen
		assertEquals(4, vt100.getCursorLine());
		assertEquals("lastx", new String(term.getChars(term.getHeight() - 1), 0, 5));
	}

	@Test
	public void testAlternateScreenShrunkKeepsNoHistory() {
		// also on the buffer the terminal actually uses, which rejects a cap below its height
		for (ITerminalTextData term : new ITerminalTextData[] { makeITerminalTextData(), new TerminalTextData() }) {
			IVT100EmulatorBackend vt100 = makeBakend(term);
			term.setMaxHeight(100);
			vt100.setDimensions(5, 10);
			vt100.enableAlternateScreen(true);
			vt100.setCursor(4, 0);
			vt100.appendString("bottom");
			vt100.setDimensions(3, 10);
			assertEquals(3, term.getHeight());
			assertEquals(3, term.getMaxHeight());
			// the lines above the cursor went, the cursor and its line stayed
			assertEquals(2, vt100.getCursorLine());
			assertEquals("bottom", new String(term.getChars(2), 0, 6));
			for (int i = 0; i < 6; i++) {
				vt100.processNewline();
				vt100.appendString("x");
			}
			// scrolling drops the top line instead of growing back to the old height
			assertEquals(3, term.getHeight());
			vt100.setDimensions(6, 10);
			assertEquals(6, term.getHeight());
			assertEquals(6, term.getMaxHeight());
			vt100.enableAlternateScreen(false);
			assertEquals(100, term.getMaxHeight());
		}
	}

	@Test
	public void testAlternateScreenKeepsALoweredLimit() {
		for (ITerminalTextData term : new ITerminalTextData[] { makeITerminalTextData(), new TerminalTextData() }) {
			IVT100EmulatorBackend vt100 = makeBakend(term);
			term.setMaxHeight(1000);
			vt100.setDimensions(3, 10);
			for (int i = 0; i < 750; i++) {
				vt100.appendString("l" + i);
				vt100.processNewline();
				vt100.setCursorColumn(0);
			}
			vt100.appendString("last");
			vt100.enableAlternateScreen(true);
			vt100.setBufferLineLimit(500); // the preference changes while the program has the screen
			vt100.enableAlternateScreen(false);
			// the oldest lines went, not the screen, and the limit holds from now on
			assertEquals(500, term.getHeight());
			assertEquals(500, term.getMaxHeight());
			assertEquals("last", new String(term.getChars(499), 0, 4));
			assertEquals(2, vt100.getCursorLine());
			assertEquals(4, vt100.getCursorColumn());
		}
	}

	@Test
	public void testAlternateScreenGrownLeavesNoTextBehind() {
		for (ITerminalTextData term : new ITerminalTextData[] { makeITerminalTextData(), new TerminalTextData() }) {
			IVT100EmulatorBackend vt100 = makeBakend(term);
			term.setMaxHeight(100);
			vt100.setDimensions(3, 10);
			vt100.setCursor(0, 0);
			vt100.appendString("shell");
			vt100.enableAlternateScreen(true);
			vt100.setDimensions(6, 10);
			for (int line = 0; line < 6; line++) {
				vt100.setCursor(line, 0);
				vt100.appendString("program");
			}
			vt100.enableAlternateScreen(false);
			// the rows the screen gained show nothing of the program
			assertEquals(6, term.getHeight());
			assertEquals("shell", new String(term.getChars(0), 0, 5));
			for (int line = 1; line < 6; line++) {
				char[] chars = term.getChars(line);
				assertTrue(chars == null || new String(chars).trim().replace("\000", "").isEmpty(), "row " + line);
			}
		}
	}

	@Test
	public void testAlternateScreenShrunkKeepsTheCursorOnItsLine() {
		for (ITerminalTextData term : new ITerminalTextData[] { makeITerminalTextData(), new TerminalTextData() }) {
			IVT100EmulatorBackend vt100 = makeBakend(term);
			term.setMaxHeight(100);
			vt100.setDimensions(24, 10);
			vt100.setCursor(0, 0);
			vt100.appendString("a");
			vt100.setCursor(1, 0);
			vt100.appendString("$ ");
			vt100.enableAlternateScreen(true);
			vt100.setDimensions(12, 10);
			vt100.enableAlternateScreen(false);
			// no history: the unused rows below the cursor go, and the prompt stays where it was
			assertEquals(12, term.getHeight());
			assertEquals(1, vt100.getCursorLine());
			assertEquals(2, vt100.getCursorColumn());
			vt100.appendString("ls");
			assertEquals("$ ls", new String(term.getChars(1), 0, 4));
		}
	}

	@Test
	public void testAlternateScreenKeepsAPendingWrap() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(10);
		vt100.setDimensions(2, 4);
		vt100.setVT100LineWrapping(true);
		vt100.setCursor(0, 0);
		vt100.appendString("abcd"); // the cursor waits on the last column to wrap
		vt100.enableAlternateScreen(true);
		vt100.enableAlternateScreen(false);
		vt100.appendString("e");
		assertEquals("abcd", new String(term.getChars(0), 0, 4));
		assertEquals('e', term.getChar(1, 0));
	}

	@Test
	public void testAlternateScreenKeepsTheStyle() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(10);
		vt100.setDimensions(2, 8);
		vt100.setDefaultStyle(TerminalStyle.getStyle(WHITE, BLACK));
		TerminalStyle red = TerminalStyle.getStyle(RED, BLACK);
		vt100.setStyle(red);
		vt100.enableAlternateScreen(true);
		// entering keeps what was selected: no SGR reset was sent
		assertEquals(red, vt100.getStyle());
		vt100.setStyle(TerminalStyle.getStyle(WHITE, BLACK).setBold(true)); // the program's own
		vt100.enableAlternateScreen(false);
		// the shell goes on in its red, and nothing of the program's bold leaks into it
		assertEquals(red, vt100.getStyle());
	}

	@Test
	public void testEraseAllEndsTheHistoryOnALineEnd() {
		// immediate wrapping: the line runs on to the empty row below, or over a row of spaces first
		for (String text : new String[] { "ABCD", "ABCD    " }) {
			for (ITerminalTextData term : new ITerminalTextData[] { makeITerminalTextData(), new TerminalTextData() }) {
				IVT100EmulatorBackend vt100 = makeBakend(term);
				term.setMaxHeight(100);
				vt100.setDimensions(4, 4);
				vt100.setCursor(0, 0);
				vt100.appendString(text);
				assertTrue(term.isWrappedLine(term.getHeight() - 4));
				vt100.eraseAll();
				// the rows it runs on to go into the history with it, so the history ends on a line end
				int top = term.getHeight() - 4;
				assertFalse(term.isWrappedLine(top - 1), text);
			}
		}
	}

	@Test
	public void testEraseAllOnTheAlternateScreenKeepsNothing() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(100);
		vt100.setDimensions(3, 6);
		vt100.setCursor(0, 0);
		vt100.appendString("shell");
		int height = term.getHeight();
		vt100.enableAlternateScreen(true);
		vt100.setCursor(0, 0);
		vt100.appendString("frame");
		vt100.eraseAll();
		// a program redrawing there pushes no frames into the history
		assertEquals(3, term.getHeight());
		vt100.enableAlternateScreen(false);
		assertEquals(height, term.getHeight());
		vt100.setCursor(0, 0);
		vt100.appendString("again");
		vt100.eraseAll();
		assertEquals(height + 1, term.getHeight());
	}

	@Test
	public void testEraseKeepsBackground() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(4);
		vt100.setDimensions(4, 8);
		vt100.setDefaultStyle(TerminalStyle.getStyle(WHITE, BLACK));
		TerminalStyle onGreen = TerminalStyle.getStyle(WHITE, GREEN).setBold(true);
		// a program paints a run wider than its text by setting a background and erasing
		vt100.setStyle(onGreen);
		vt100.setCursor(0, 0);
		vt100.appendString("ab");
		vt100.eraseLineToEnd();
		assertEquals(GREEN, term.getStyle(0, 5).getBackgroundTerminalColor());
		assertEquals(GREEN, term.getStyle(0, 7).getBackgroundTerminalColor());
		assertFalse(term.getStyle(0, 5).isBold()); // only the background carries over
		// the same for erase to cursor, whole line, ECH, and the cells ICH and DCH uncover
		vt100.setCursor(1, 3);
		vt100.eraseLineToCursor();
		assertEquals(GREEN, term.getStyle(1, 0).getBackgroundTerminalColor());
		vt100.setCursor(2, 0);
		vt100.eraseLine();
		assertEquals(GREEN, term.getStyle(2, 7).getBackgroundTerminalColor());
		vt100.setStyle(TerminalStyle.getStyle(WHITE, BLACK));
		vt100.setCursor(3, 0);
		vt100.appendString("0123456"); // one short of the margin, so as not to wrap
		vt100.setStyle(onGreen);
		vt100.setCursor(3, 1);
		vt100.eraseCharacters(2);
		assertEquals(GREEN, term.getStyle(3, 2).getBackgroundTerminalColor());
		assertEquals(BLACK, term.getStyle(3, 3).getBackgroundTerminalColor());
		vt100.setCursor(3, 4);
		vt100.insertCharacters(1);
		assertEquals(GREEN, term.getStyle(3, 4).getBackgroundTerminalColor());
		assertEquals('4', term.getChar(3, 5));
		vt100.deleteCharacters(1);
		assertEquals(GREEN, term.getStyle(3, 7).getBackgroundTerminalColor());
		// erasing in the default background leaves the cells unwritten, drawn in the default colours
		vt100.setStyle(TerminalStyle.getStyle(WHITE, BLACK).setBold(true));
		vt100.setCursor(0, 0);
		vt100.eraseToEndOfScreen();
		assertNull(term.getStyle(2, 7));
		assertNull(term.getStyle(0, 0));
	}

	@Test
	public void testPendingWrapForgottenByCursorMove() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(3);
		vt100.setDimensions(3, 5);
		vt100.setVT100LineWrapping(true); // xterm's deferred wrap, as the process connector sets it
		vt100.setCursor(0, 0);
		vt100.appendString("abcde"); // fills the row: the wrap is pending, not done
		// DEC STD 070: a line feed, a cursor move or an erase forgets the pending wrap
		vt100.processNewline();
		vt100.appendString("x");
		assertEquals('x', term.getChar(1, 4));
		assertFalse(term.isWrappedLine(0));
		assertFalse(term.isWrappedLine(1));
		vt100.setCursor(0, 4);
		vt100.appendString("e");
		vt100.setCursorLine(2);
		vt100.appendString("y");
		assertEquals('y', term.getChar(2, 4));
		vt100.setCursor(0, 4);
		vt100.appendString("e");
		vt100.eraseCharacters(1);
		vt100.appendString("z");
		assertEquals('z', term.getChar(0, 4));
		assertEquals(0, vt100.getCursorLine());
		// so does erasing the whole line, also in the default colours, which leave nothing to fill
		vt100.setCursor(0, 4);
		vt100.appendString("e");
		vt100.eraseLine();
		vt100.appendString("w");
		assertEquals('w', term.getChar(0, 4));
		assertEquals(0, vt100.getCursorLine());
		assertFalse(term.isWrappedLine(0));
		// only writing on is a wrap
		vt100.setCursor(0, 4);
		vt100.appendString("ef");
		assertTrue(term.isWrappedLine(0));
		assertEquals('f', term.getChar(1, 0));
	}

	@Test
	public void testEraseHalfOfWideKeepsBackground() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(3);
		vt100.setDimensions(3, 8);
		vt100.setDefaultStyle(TerminalStyle.getStyle(WHITE, BLACK));
		TerminalStyle onGreen = TerminalStyle.getStyle(WHITE, GREEN);
		for (int line = 0; line < 3; line++) {
			vt100.setStyle(TerminalStyle.getStyle(WHITE, BLACK));
			vt100.setCursor(line, 0);
			vt100.appendString("\uD55C\uAE00");
		}
		// erasing from or to half of a wide character erases both of its cells, in the current background
		vt100.setStyle(onGreen);
		vt100.setCursor(0, 1);
		vt100.eraseLineToEnd();
		vt100.setCursor(1, 2);
		vt100.eraseLineToCursor();
		vt100.setCursor(2, 1);
		vt100.eraseCharacters(2);
		for (int line = 0; line < 3; line++) {
			for (int col = 0; col < 4; col++) {
				assertEquals(GREEN, term.getStyle(line, col).getBackgroundTerminalColor(), line + "," + col);
			}
		}
		assertEquals('\000', term.getChar(0, 0));
		assertEquals('\000', term.getChar(1, 3));
	}

	@Test
	public void testInsertAndDeleteOnHalfOfWideKeepBackground() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(2);
		vt100.setDimensions(2, 8);
		vt100.setDefaultStyle(TerminalStyle.getStyle(WHITE, BLACK));
		for (int line = 0; line < 2; line++) {
			vt100.setStyle(TerminalStyle.getStyle(WHITE, BLACK));
			vt100.setCursor(line, 0);
			vt100.appendString("\uD55C\uAE00");
		}
		// what is left of a wide character ICH or DCH splits goes the way ECH erases it
		vt100.setStyle(TerminalStyle.getStyle(WHITE, GREEN));
		vt100.setCursor(0, 1);
		vt100.deleteCharacters(1);
		vt100.setCursor(1, 1);
		vt100.insertCharacters(1);
		for (int line = 0; line < 2; line++) {
			assertEquals('\000', term.getChar(line, 0), "line " + line);
			assertEquals(GREEN, term.getStyle(line, 0).getBackgroundTerminalColor(), "line " + line);
		}
	}

	@Test
	public void testWrappedLineMarkComesOff() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(3);
		vt100.setDimensions(3, 5);
		vt100.setCursor(0, 0);
		// a line the terminal folded is marked as running on to the next
		vt100.appendString("abcdefg");
		assertTrue(term.isWrappedLine(0));
		assertFalse(term.isWrappedLine(1));
		// writing over part of it leaves it running on: aXcde is still followed by fg
		vt100.setCursor(0, 1);
		vt100.appendString("X");
		assertTrue(term.isWrappedLine(0));
		// erasing to the end of the line ends it there, as in xterm and Ghostty
		vt100.setCursor(0, 3);
		vt100.eraseLineToEnd();
		assertFalse(term.isWrappedLine(0));
		// and so does erasing characters as far as the margin, but not short of it
		vt100.setCursor(0, 0);
		vt100.appendString("abcdefg");
		vt100.setCursor(0, 1);
		vt100.eraseCharacters(2);
		assertTrue(term.isWrappedLine(0));
		vt100.eraseCharacters(9);
		assertFalse(term.isWrappedLine(0));
		// however large the count
		vt100.setCursor(0, 0);
		vt100.appendString("abcdefg");
		vt100.setCursor(0, 1);
		vt100.eraseCharacters(Integer.MAX_VALUE);
		assertFalse(term.isWrappedLine(0));
		assertEquals('a', term.getChar(0, 0));
		assertEquals(0, term.getChar(0, 1));
		// deleting characters pulls blanks in at the margin, so it ends the line too (xterm)
		vt100.setCursor(0, 0);
		vt100.appendString("abcdefg");
		vt100.setCursor(0, 1);
		vt100.deleteCharacters(1);
		assertFalse(term.isWrappedLine(0));
		// erasing the first cell of a wide character at the margin erases it whole, to the margin
		vt100.setCursor(0, 0);
		vt100.appendString("abc\ud55cfg");
		assertTrue(term.isWrappedLine(0));
		vt100.setCursor(0, 3);
		vt100.eraseCharacters(1);
		assertFalse(term.isWrappedLine(0));
	}

	@Test
	public void testCombiningMarks() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(4);
		vt100.setDimensions(4, 10);
		vt100.setCursor(0, 0);
		// a mark composes with the character before it where the two have one form
		vt100.appendString("e\u0301x");
		assertEquals("\u00e9x", new String(term.getChars(0), 0, 2));
		assertEquals(2, vt100.getCursorColumn());
		// Hangul conjoining jamo make a syllable, in one wide cell
		vt100.setCursor(1, 0);
		vt100.appendString("\u1112\u1161\u11ab|");
		assertEquals("\ud55c\000|", new String(term.getChars(1), 0, 3));
		// a mark with no composed form is kept with the character as a cluster
		vt100.setCursor(2, 0);
		vt100.appendString("1\ufe0f\u20e3|"); // keycap one
		assertEquals("1\ufe0f\u20e3", term.getCluster(2, 0));
		assertEquals('|', term.getChar(2, 2));
	}

	@Test
	public void testGraphemeClusters() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(4);
		vt100.setDimensions(4, 20);
		String family = "\ud83d\udc68\u200d\ud83d\udc69\u200d\ud83d\udc67"; // man ZWJ woman ZWJ girl
		String heart = "\u2764\ufe0f"; // heavy black heart + emoji presentation
		String thumbs = "\ud83d\udc4d\ud83c\udffd"; // thumbs up + medium skin tone
		String flag = "\ud83c\uddf0\ud83c\uddf7"; // regional indicators K R
		// a cluster takes two cells however many characters it runs to
		vt100.setCursor(0, 0);
		vt100.appendString(family + "|");
		assertEquals(3, vt100.getCursorColumn());
		assertEquals("\ud83d\udc68", new String(term.getChars(0), 0, 2)); // the cells hold the first of them
		assertEquals(family, term.getCluster(0, 0)); // the whole is kept beside them
		// a narrow character shown as an emoji takes a second cell
		vt100.setCursor(1, 0);
		vt100.appendString(heart + "|" + thumbs + "|" + flag + "|");
		assertEquals(9, vt100.getCursorColumn());
		assertEquals(heart, term.getCluster(1, 0));
		assertEquals(thumbs, term.getCluster(1, 3));
		assertEquals(flag, term.getCluster(1, 6));
		// writing over a cell forgets the cluster that had it
		vt100.setCursor(1, 1);
		vt100.appendString("x");
		assertNull(term.getCluster(1, 0));
		assertEquals(' ', term.getChar(1, 0)); // and blanks its other cell, as for any wide character
		// a cluster on the last two cells, with the wrap pending, is still joined
		vt100.setVT100LineWrapping(true);
		vt100.setCursor(2, 18);
		vt100.appendString(family);
		assertEquals(family, term.getCluster(2, 18));
		vt100.appendString("y");
		assertEquals('y', term.getChar(3, 0));
	}

	@Test
	public void testClusterEdits() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(8);
		vt100.setDimensions(8, 10);
		String heart = "\u2764\ufe0f";
		String smile = "\ud83d\ude00";
		// a mark with no composed form stays on a narrow character, which keeps one cell
		vt100.setCursor(0, 0);
		vt100.appendString("q\u0301|1\u20e3|");
		assertEquals("q\u0301", term.getCluster(0, 0));
		assertEquals("1\u20e3", term.getCluster(0, 2)); // a keycap without VS16 is narrow, as in Windows Terminal
		assertEquals("q|1|", new String(term.getChars(0), 0, 4));
		// a later mark composes with the marks already there: KA, acute, dakuten is drawn as GA;
		// copied, it is what the program wrote
		vt100.setCursor(1, 0);
		vt100.appendString("\u30ab\u0301\u3099");
		assertEquals('\u30ac', term.getChar(1, 0));
		assertEquals("\u30ab\u0301\u3099", term.getCluster(1, 0));
		// a joiner joins only what is written right after it
		vt100.setCursor(2, 0);
		vt100.appendString(smile);
		vt100.setCursor(3, 0);
		vt100.appendString(smile + "\u200d");
		vt100.setCursor(2, 2);
		vt100.appendString("x");
		assertEquals('x', term.getChar(2, 2));
		assertNull(term.getCluster(2, 0));
		// in insert mode the second cell of a heart is made room for
		vt100.setCursor(4, 0);
		vt100.appendString("abc");
		vt100.setCursor(4, 0);
		vt100.setInsertMode(true);
		vt100.appendString(heart);
		vt100.setInsertMode(false);
		assertEquals("\u2764\000abc", new String(term.getChars(4), 0, 5));
		assertEquals(heart, term.getCluster(4, 0));
		// inserting and deleting cells moves clusters with them
		vt100.setCursor(4, 0);
		vt100.insertCharacters(1);
		assertEquals(heart, term.getCluster(4, 1));
		vt100.deleteCharacters(1);
		assertEquals(heart, term.getCluster(4, 0));
		// a heart made wide on the last two cells waits to wrap, as any wide character does
		vt100.setVT100LineWrapping(true);
		vt100.setCursor(5, 8);
		vt100.appendString(heart + "y");
		assertEquals(heart, term.getCluster(5, 8));
		assertEquals('y', term.getChar(6, 0));
	}

	@Test
	public void testClusterBoundaries() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(8);
		vt100.setDimensions(8, 20);
		String smile = "\ud83d\ude00";
		// UAX #29 GB11: after a joiner only a pictograph goes on, so x is a character of its own
		vt100.setCursor(0, 0);
		vt100.appendString(smile + "\u200dx");
		assertEquals(smile + "\u200d", term.getCluster(0, 0));
		assertEquals('x', term.getChar(0, 2));
		// a skin tone goes on with any character, which then takes two cells, as in Windows Terminal
		vt100.setCursor(1, 0);
		vt100.appendString("a\ud83c\udffd|");
		assertEquals("a\ud83c\udffd", term.getCluster(1, 0));
		assertEquals('|', term.getChar(1, 2));
		// a third regional indicator starts a flag of its own
		vt100.setCursor(2, 0);
		vt100.appendString("\ud83c\uddf0\ud83c\uddf7\ud83c\uddfa|");
		assertEquals("\ud83c\uddf0\ud83c\uddf7", term.getCluster(2, 0));
		assertEquals('|', term.getChar(2, 3)); // a regional indicator alone is narrow
		// an Indic vowel sign goes with its consonant: one cluster, drawn whole over two cells
		vt100.setCursor(3, 0);
		vt100.appendString("\u0915\u093f|");
		assertEquals("\u0915\u093f", term.getCluster(3, 0));
		assertEquals('|', term.getChar(3, 2));
		// a selector goes onto the character just written, not onto a cluster before it
		vt100.setCursor(4, 0);
		vt100.appendString("q\u0301x\ufe0f|");
		assertEquals("q\u0301", term.getCluster(4, 0));
		assertEquals("x\ufe0f", term.getCluster(4, 1));
		assertEquals('|', term.getChar(4, 3));
		// a sequence of narrow pictographs with a joiner and a selector is one cluster, two cells
		vt100.setCursor(5, 0);
		vt100.appendString("\u26f9\u200d\u2642\ufe0f|");
		assertEquals("\u26f9\u200d\u2642\ufe0f", term.getCluster(5, 0));
		assertEquals('|', term.getChar(5, 2));
		// a character on the last cell that a selector makes wide moves whole to the next line
		vt100.setVT100LineWrapping(true);
		vt100.setCursor(6, 19);
		vt100.appendString("x\ufe0f|");
		assertEquals('\000', term.getChar(6, 19));
		assertEquals("x\ufe0f", term.getCluster(7, 0));
		assertEquals('|', term.getChar(7, 2));
		// a prefix sign keeps the character after it, which is drawn and copied with it
		vt100.setCursor(3, 10);
		vt100.appendString("a\u0600\u4e2d|");
		assertEquals("\u0600\u4e2d", term.getCluster(3, 11));
		assertEquals('\u4e2d', term.getChar(3, 11));
		assertEquals('|', term.getChar(3, 13));
		// a terminal one column wide has no second cell for a heart to grow into: it keeps one
		vt100.setDimensions(8, 1);
		vt100.setCursor(0, 0);
		vt100.appendString("\u2764\ufe0f");
		assertEquals("\u2764\ufe0f", term.getCluster(0, 0));
		assertEquals(1, term.getCellWidth(0, 0));
		assertEquals('\u2764', term.getChar(0, 0));
		vt100.setDimensions(8, 20);
		// a cluster goes on in the next string written
		vt100.setCursor(6, 0);
		vt100.appendString(smile);
		vt100.appendString("\u200d" + smile);
		assertEquals(smile + "\u200d" + smile, term.getCluster(6, 0));
	}

	@Test
	public void testClustersAcrossWritesAndWraps() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(4);
		vt100.setDimensions(4, 4);
		// a prefix sign and the character after it, written apart, still make one cluster
		vt100.setCursor(0, 0);
		vt100.appendString("\u0600");
		vt100.appendString("\u4e2d");
		assertEquals("\u0600\u4e2d", term.getCluster(0, 0));
		// but not once the cursor has moved, even back to where it was
		vt100.setCursor(0, 2);
		vt100.appendString("\u0600");
		vt100.setCursor(0, 0);
		vt100.setCursor(0, 2);
		vt100.appendString("x");
		assertNull(term.getCluster(0, 2));
		// with an immediate wrap, a mark after the last cell still goes onto it
		vt100.setVT100LineWrapping(false);
		vt100.setCursor(1, 0);
		vt100.appendString("abce");
		vt100.appendString("\u0301");
		assertEquals('\u00e9', term.getChar(1, 3));
		assertEquals("e\u0301", term.getCluster(1, 3));
		assertEquals(0, vt100.getCursorColumn());
		// and a character there made wide moves whole to the line it wrapped to
		vt100.setCursor(2, 0);
		vt100.appendString("abc\u2764");
		vt100.appendString("\ufe0f|");
		assertEquals('\000', term.getChar(2, 3));
		assertEquals("\u2764\ufe0f", term.getCluster(3, 0));
		assertEquals('|', term.getChar(3, 2));
	}

	@Test
	public void testClusterGrowingWideScrollsWithIt() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(2);
		vt100.setDimensions(2, 4);
		vt100.setVT100LineWrapping(false);
		// a heart grown wide on the last two cells of the bottom row wraps, which scrolls:
		// the cluster is written before that, and goes up with its row
		vt100.setCursor(1, 2);
		vt100.appendString("\u2764\ufe0f");
		assertEquals("\u2764\ufe0f", term.getCluster(0, 2));
		assertNull(term.getCluster(1, 2));
	}

	@Test
	public void testClusterEdgeCases() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(4);
		// a screen one row high: the row a mark goes back to after an immediate wrap is in the history
		vt100.setDimensions(1, 4);
		vt100.setVT100LineWrapping(false);
		vt100.setCursor(0, 0);
		vt100.appendString("abce");
		vt100.appendString("\u0301");
		assertEquals('\u00e9', term.getChar(term.getHeight() - 2, 3));
		assertEquals("e\u0301", term.getCluster(term.getHeight() - 2, 3));
		// on a screen one column wide nothing takes two cells, a cluster neither
		vt100.setVT100LineWrapping(true);
		vt100.setDimensions(1, 1);
		vt100.setCursor(0, 0);
		vt100.appendString("\u4e2d\u0301");
		assertEquals("\u4e2d\u0301", term.getCluster(term.getHeight() - 1, 0));
		assertEquals(1, term.getCellWidth(term.getHeight() - 1, 0));
		// the cells show the character a prefix sign goes before, not the sign
		vt100.setDimensions(1, 8);
		vt100.setCursor(0, 0);
		vt100.appendString("\u0600\u4e2d\u0301");
		int row = term.getHeight() - 1;
		assertEquals('\u4e2d', term.getChar(row, 0));
		assertEquals("\u0600\u4e2d\u0301", term.getCluster(row, 0));
		// so does a prefix sign beyond the BMP
		vt100.setCursor(0, 6);
		vt100.appendString("\ud804\udcbda"); // U+110BD, a prefix that takes no cell
		assertEquals('a', term.getChar(row, 6));
		assertEquals("\ud804\udcbda", term.getCluster(row, 6));
		// a character beyond the BMP that composes into one inside it leaves a filler, not half a pair
		vt100.setCursor(0, 3);
		vt100.appendString("\ud87e\udc00\u0301"); // U+2F800, which NFC makes U+4E3D
		assertEquals('\u4e3d', term.getChar(row, 3));
		assertEquals('\000', term.getChar(row, 4));
		assertEquals("\ud87e\udc00\u0301", term.getCluster(row, 3));
	}

	@Test
	public void testInsertKeepsAClusterNextToTheMargin() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(2);
		vt100.setDimensions(2, 10);
		vt100.setVT100LineWrapping(true);
		vt100.setCursor(0, 0);
		vt100.appendString("abcdefx\u0301g\u4e2d");
		// the wide character is pushed off the end; the accented x moves two cells, its accent with it
		vt100.setCursor(0, 0);
		vt100.insertCharacters(2);
		assertEquals("x\u0301", term.getCluster(0, 8));
		assertEquals(1, term.getCellWidth(0, 8));
		assertEquals(1, term.getCellWidth(0, 9));
	}

	@Test
	public void testNothingHiddenAndNoEndlessCluster() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(2);
		vt100.setDimensions(2, 20);
		// control and format characters no cluster needs are kept out, so a copy shows what is drawn
		vt100.setCursor(0, 0);
		vt100.appendString("a\u0085\u202eb\u2066c\u2069\u200b\u200e\udb40\udc41d");
		assertEquals("abcd", new String(term.getChars(0), 0, 4));
		for (int col = 0; col < 4; col++) {
			assertNull(term.getCluster(0, col));
		}
		assertEquals(4, vt100.getCursorColumn());
		// the joiners and the tags of a flag stay
		String england = "\ud83c\udff4\udb40\udc67\udb40\udc62\udb40\udc65\udb40\udc6e\udb40\udc67\udb40\udc7f";
		vt100.appendString(england + "\u0628\u200c\u0628");
		assertEquals(england, term.getCluster(0, 4));
		assertEquals("\u0628\u200c", term.getCluster(0, 6));
		// what only hides text: tags past a flag's six, and variation selectors not right after a character
		vt100.setCursor(1, 0);
		String tags = "\udb40\udc61".repeat(10);
		vt100.appendString("\ud83c\udff4" + tags + "\udb40\udc7fx\ufe0f\ufe0f\u200d\ufe0f|");
		assertEquals("\ud83c\udff4" + "\udb40\udc61".repeat(6) + "\udb40\udc7f", term.getCluster(1, 0));
		assertEquals("x\ufe0f\u200d", term.getCluster(1, 2));
		assertEquals('|', term.getChar(1, 4));
		vt100.setCursor(1, 4);
		vt100.appendString("y\u180b\u180b\u180ez"); // selectors: one, after a character; U+180E is no selector
		assertEquals("y\u180b", term.getCluster(1, 4));
		assertEquals('z', term.getChar(1, 5));
		vt100.setCursor(1, 4);
		vt100.appendString("a\u0308\u034f\u0323"); // the joiner keeps marks apart, so it stays
		assertEquals("a\u0308\u034f\u0323", term.getCluster(1, 4));
		vt100.setCursor(1, 6);
		vt100.appendString("\u0600\u0600\u0600" + "1"); // one prefix sign is enough
		assertEquals("\u06001", term.getCluster(1, 6));
		// a flood of marks stops growing the cluster
		vt100.setCursor(1, 0);
		vt100.appendString("e" + "\u0301".repeat(10000) + "x");
		assertEquals(32, term.getCluster(1, 0).length());
		assertEquals('x', term.getChar(1, 1));
	}

	@Test
	public void testAMarkWithNothingToGoOntoIsDropped() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(3);
		vt100.setDimensions(3, 6);
		for (String mark : new String[] { "\u0301", "\u200b", "\u200d", "\u0301\u0302", "\u1161" }) {
			vt100.setCursor(0, 0);
			vt100.appendString("ab");
			vt100.setCursorColumn(0);
			vt100.appendString(mark);
			assertEquals(0, vt100.getCursorColumn());
			vt100.appendString("X");
			assertEquals("Xb", Cells.text(term, 0, 0, 6));
			assertEquals(1, vt100.getCursorColumn());
		}
		// in one write with what follows, and after a newline and a resize
		vt100.setCursorColumn(0);
		vt100.appendString("\u0301Y");
		assertEquals("Yb", Cells.text(term, 0, 0, 6));
		vt100.processNewline();
		vt100.appendString("\u0301");
		assertEquals(1, vt100.getCursorColumn());
		vt100.setDimensions(3, 5);
		vt100.appendString("\u0301");
		assertEquals(1, vt100.getCursorColumn());
		assertEquals("", Cells.text(term, 1, 0, 5));
	}

	@Test
	public void testClustersOnTheLastCellWithoutAutoWrap() {
		for (boolean deferred : new boolean[] { true, false }) {
			ITerminalTextData term = makeITerminalTextData();
			IVT100EmulatorBackend vt100 = makeBakend(term);
			term.setMaxHeight(2);
			vt100.setDimensions(2, 4);
			vt100.setVT100LineWrapping(deferred);
			vt100.setAutoWrap(false);
			vt100.setCursor(0, 0);
			// a mark goes onto the character on the last cell
			vt100.appendString("abce\u0301");
			assertEquals("e\u0301", term.getCluster(0, 3));
			// one that grows wide there takes the last two cells, the line does not wrap
			vt100.appendString("\u2764\ufe0f");
			assertEquals("\u2764\ufe0f", term.getCluster(0, 2));
			assertEquals(2, term.getCellWidth(0, 2));
			assertEquals("ab\u2764\ufe0f", Cells.text(term, 0, 0, 4));
			assertEquals("", Cells.text(term, 1, 0, 4));
			assertEquals(0, vt100.getCursorLine());
			assertEquals(3, vt100.getCursorColumn());
		}
	}

	@Test
	public void testEraseAllKeepsRowsWithTextPastTheMarginOrOtherSpaces() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(100);
		vt100.setDimensions(2, 6);
		vt100.setCursor(0, 0);
		vt100.appendString("    x");
		vt100.setDimensions(2, 3);
		vt100.setCursor(0, 0);
		int height = term.getHeight();
		vt100.eraseAll();
		assertEquals(height + 1, term.getHeight());
		vt100.setDimensions(2, 6);
		assertEquals("    x", Cells.text(term, term.getHeight() - 3, 0, 6));
		// an ideographic space is text, spaces are not
		vt100.setCursor(0, 0);
		vt100.appendString("\u3000");
		height = term.getHeight();
		vt100.eraseAll();
		assertEquals(height + 1, term.getHeight());
		vt100.appendString("   ");
		height = term.getHeight();
		vt100.eraseAll();
		assertEquals(height, term.getHeight());
	}

	@Test
	public void testClusterKeptPastTheMarginAndEndedByAMove() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(2);
		vt100.setDimensions(2, 4);
		// a line copied while narrowed keeps the layout of what it holds past the margin
		vt100.setCursor(0, 0);
		vt100.appendString("ab\u2764\ufe0f");
		vt100.setDimensions(2, 2);
		term.copyLine(term, 0, 0);
		vt100.setDimensions(2, 4);
		assertEquals("\u2764\ufe0f", term.getCluster(0, 2));
		assertEquals(2, term.getCellWidth(0, 2));
		// moved away and back, the cursor no longer goes on with what it wrote
		vt100.setCursor(1, 0);
		vt100.appendString("\u0600");
		vt100.setCursor(0, 0);
		vt100.setCursor(1, 1);
		vt100.appendString("x");
		assertEquals('x', term.getChar(1, 1));
		assertEquals(2, vt100.getCursorColumn());
	}

	/**
	 * Only text can go on with the cluster written last: every other public command,
	 * one added later as well, ends it, and what is written after it is not joined
	 * to it however it left the cursor.
	 */
	@Test
	public void testEveryCommandButWritingEndsTheCluster() throws Exception {
		// settings that change no cell and move no cursor; a resize that changes the
		// screen ends the cluster itself, one that changes nothing leaves it
		Set<String> text = Set.of("appendString", "setStyle", "setDefaultStyle", "setInsertMode",
				"setVT100LineWrapping", "setAutoWrap", "setWrapPending", "setScrollRegion", "setBufferLineLimit");
		int checked = 0;
		for (Method method : VT100EmulatorBackend.class.getDeclaredMethods()) {
			if (!Modifier.isPublic(method.getModifiers()) || method.getReturnType() != void.class
					|| text.contains(method.getName())) {
				continue;
			}
			Object[] args = new Object[method.getParameterCount()];
			for (int i = 0; i < args.length; i++) {
				Class<?> type = method.getParameterTypes()[i];
				// a count of one; a buffer, though, holds at least the screen
				int n = method.getName().equals("setBufferLineLimit") ? 100 : 1;
				args[i] = type == int.class ? (Object) n
						: type == boolean.class ? (Object) false : type == char.class ? (Object) 'E' : null;
			}
			ITerminalTextData term = makeITerminalTextData();
			VT100EmulatorBackend vt100 = new VT100EmulatorBackend(term);
			term.setMaxHeight(5);
			vt100.setDimensions(5, 10);
			vt100.setCursor(0, 0);
			vt100.appendString("\u0600"); // a prefix: x right after it would join it
			method.invoke(vt100, args);
			vt100.appendString("x");
			assertNotEquals("\u0600x", Cells.text(term, 0, 0), method.getName());
			checked++;
		}
		assertTrue(checked >= 19, "commands checked: " + checked);
	}

	@Test
	public void testAClusterMovedKeepsTheCellsItWasWrittenIn() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(2);
		vt100.setDimensions(2, 1);
		String heart = "\u2764\ufe0f";
		vt100.setCursor(0, 0);
		vt100.appendString(heart); // one column: written in one cell
		vt100.setDimensions(2, 3);
		vt100.setCursor(0, 0);
		vt100.insertCharacters(1);
		// moved, it keeps the one cell it was written in, and its selector
		assertEquals(heart, term.getCluster(0, 1));
		assertEquals(1, term.getCellWidth(0, 1));
		vt100.setCursor(0, 2);
		vt100.appendString("x");
		assertEquals(heart, term.getCluster(0, 1));
	}

	@Test
	public void testHangulJamoExtendedBCombine() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(1);
		vt100.setDimensions(1, 10);
		vt100.setCursor(0, 0);
		vt100.appendString("a\ud7b0x");
		assertEquals('x', term.getChar(0, 1));
	}

	@Test
	public void testHalfAPairCutOffIsDrawnAlikeEitherWay() {
		ITerminalTextData term = makeITerminalTextData();
		IVT100EmulatorBackend vt100 = makeBakend(term);
		term.setMaxHeight(2);
		vt100.setDimensions(2, 4);
		vt100.setCursor(0, 0);
		vt100.appendString("ab\ud83d\ude00");
		vt100.setDimensions(2, 3);
		String cells = "" + term.getChar(0, 0) + term.getChar(0, 1) + term.getChar(0, 2);
		// the run and the cell drawn alone show the same: no half pair
		assertEquals("ab\ufffd", org.eclipse.terminal.internal.model.Cells.drawn(term, 0, 0, cells));
		assertEquals("\ufffd", org.eclipse.terminal.internal.model.Cells.drawn(term, 0, 2));
	}
}
