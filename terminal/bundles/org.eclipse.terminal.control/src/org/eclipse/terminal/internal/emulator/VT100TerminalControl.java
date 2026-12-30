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
 * Martin Oberhuber (Wind River) - [206892] State handling: Only allow connect when CLOSED
 * Martin Oberhuber (Wind River) - [206883] Serial Terminal leaks Jobs
 * Martin Oberhuber (Wind River) - [208145] Terminal prints garbage after quick disconnect/reconnect
 * Martin Oberhuber (Wind River) - [207785] NPE when trying to send char while no longer connected
 * Michael Scharf (Wind River) - [209665] Add ability to log byte streams from terminal
 * Ruslan Sychev (Xored Software) - [217675] NPE or SWTException when closing Terminal View while connection establishing
 * Michael Scharf (Wing River) - [196447] The optional terminal input line should be resizeable
 * Martin Oberhuber (Wind River) - [168197] Replace JFace MessagDialog by SWT MessageBox
 * Martin Oberhuber (Wind River) - [204796] Terminal should allow setting the encoding to use
 * Michael Scharf (Wind River) - [237398] Terminal get Invalid Thread Access when the title is set
 * Martin Oberhuber (Wind River) - [240745] Pressing Ctrl+F1 in the Terminal should bring up context help
 * Michael Scharf (Wind River) - [240098] The cursor should not blink when the terminal is disconnected
 * Anton Leherbauer (Wind River) - [335021] Middle mouse button copy/paste does not work with the terminal
 * Max Stepanov (Appcelerator) - [339768] Fix ANSI code for PgUp / PgDn
 * Pawel Piech (Wind River) - [333613] "Job found still running" after shutdown
 * Martin Oberhuber (Wind River) - [348700] Terminal unusable after disconnect
 * Simon Bernard (Sierra Wireless) - [351424] [terminal] Terminal does not support del and insert key
 * Martin Oberhuber (Wind River) - [265352][api] Allow setting fonts programmatically
 * Martin Oberhuber (Wind River) - [378691][api] push Preferences into the Widget
 * Anton Leherbauer (Wind River) - [433751] Add option to enable VT100 line wrapping mode
 * Anton Leherbauer (Wind River) - [434294] Incorrect handling of function keys with modifiers
 * Martin Oberhuber (Wind River) - [434294] Add Mac bindings with COMMAND
 * Anton Leherbauer (Wind River) - [434749] UnhandledEventLoopException when copying to clipboard while the selection is empty
 * Martin Oberhuber (Wind River) - [436612] Restore Eclipse 3.4 compatibility by using Reflection
 * Anton Leherbauer (Wind River) - [458398] Add support for normal/application cursor keys mode
 * Anton Leherbauer (Wind River) - [420928] Terminal widget leaks memory
 * Davy Landman (CWI) - [475267][api] Allow custom mouse listeners
 *******************************************************************************/
package org.eclipse.terminal.internal.emulator;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.SocketException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Map;

import org.eclipse.core.commands.ExecutionException;
import org.eclipse.core.commands.ParameterizedCommand;
import org.eclipse.core.runtime.Assert;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.bindings.Binding;
import org.eclipse.jface.bindings.keys.KeySequence;
import org.eclipse.jface.bindings.keys.KeyStroke;
import org.eclipse.jface.bindings.keys.SWTKeySupport;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.resource.DataFormatException;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.jface.resource.StringConverter;
import org.eclipse.jface.util.IPropertyChangeListener;
import org.eclipse.jface.util.PropertyChangeEvent;
import org.eclipse.osgi.util.NLS;
import org.eclipse.swt.SWT;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.DND;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.events.FocusEvent;
import org.eclipse.swt.events.FocusListener;
import org.eclipse.swt.events.KeyAdapter;
import org.eclipse.swt.events.KeyEvent;
import org.eclipse.swt.events.KeyListener;
import org.eclipse.swt.events.MouseAdapter;
import org.eclipse.swt.events.MouseEvent;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.MessageBox;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.terminal.connector.ITerminalConnector;
import org.eclipse.terminal.connector.ITerminalControl;
import org.eclipse.terminal.connector.Logger;
import org.eclipse.terminal.connector.TerminalState;
import org.eclipse.terminal.control.ICommandInputField;
import org.eclipse.terminal.control.ITerminalListener;
import org.eclipse.terminal.control.ITerminalMouseListener;
import org.eclipse.terminal.control.ITerminalViewControl;
import org.eclipse.terminal.control.TerminalTitleRequestor;
import org.eclipse.terminal.internal.control.impl.ITerminalControlForText;
import org.eclipse.terminal.internal.control.impl.TerminalMessages;
import org.eclipse.terminal.internal.control.impl.TerminalPlugin;
import org.eclipse.terminal.internal.preferences.ITerminalConstants;
import org.eclipse.terminal.internal.preferences.TerminalColorPresets;
import org.eclipse.terminal.internal.textcanvas.PipedInputStream;
import org.eclipse.terminal.internal.textcanvas.PollingTextCanvasModel;
import org.eclipse.terminal.internal.textcanvas.RedrawHold;
import org.eclipse.terminal.internal.textcanvas.TextCanvas;
import org.eclipse.terminal.internal.textcanvas.TextLineRenderer;
import org.eclipse.terminal.model.ITerminalTextData;
import org.eclipse.terminal.model.ITerminalTextDataReadOnly;
import org.eclipse.terminal.model.ITerminalTextDataSnapshot;
import org.eclipse.terminal.model.TerminalColor;
import org.eclipse.terminal.model.TerminalTextDataFactory;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.contexts.IContextActivation;
import org.eclipse.ui.contexts.IContextService;
import org.eclipse.ui.handlers.IHandlerService;
import org.eclipse.ui.keys.IBindingService;

/**
 *
 * This class was originally written to use nested classes, which unfortunately makes
 * this source file larger and more complex than it needs to be.  In particular, the
 * methods in the nested classes directly access the fields of the enclosing class.
 * One day we should pull the nested classes out into their own source files (but still
 * in this package).
 */
public class VT100TerminalControl implements ITerminalControlForText, ITerminalControl, ITerminalViewControl {
	protected final static String[] LINE_DELIMITERS = { "\n" }; //$NON-NLS-1$

	/**
	 * This field holds a reference to a TerminalText object that performs all ANSI
	 * text processing on data received from the remote host and controls how text is
	 * displayed using the view's StyledText widget.
	 */
	private final VT100Emulator fTerminalText;
	private Display fDisplay;
	private TextCanvas fCtlText;
	private Composite fWndParent;
	private Clipboard fClipboard;
	private KeyListener fKeyHandler;
	private final ITerminalListener fTerminalListener;
	private String fMsg = ""; //$NON-NLS-1$
	private TerminalFocusListener fFocusListener;
	private ITerminalConnector fConnector;
	private final ITerminalConnector[] fConnectors;
	private final IPreferenceStore fPreferenceStore;
	private boolean connectOnEnterIfClosed = true;

	PipedInputStream fInputStream;
	private Charset fCharset = Charset.defaultCharset();
	private InputStreamReader fInputStreamReader;

	private ICommandInputField fCommandInputField;

	private volatile TerminalState fState;

	private final ITerminalTextData fTerminalModel;

	private final EditActionAccelerators editActionAccelerators = new EditActionAccelerators();

	// set by the reader job, read by the display thread on a key press
	private volatile boolean fApplicationCursorKeys;
	// what a program that asked for the mouse is told of it
	private final MouseReporter fMouse = new MouseReporter();

	/**
	 * Listens to changes in the preferences
	 */
	private final IPropertyChangeListener fPreferenceListener = this::updatePreferences;
	private final IPropertyChangeListener fFontListener = this::updateFont;
	// set by the reader job, read by the display thread when pasting
	private volatile boolean fBracketedPaste;
	// set by the display thread, read by the reader job when a program asks for a colour
	private volatile Map<TerminalColor, Color> fColors = Map.of();
	private volatile boolean fInverted;
	// asked for by the program (DECTCEM); kept on the control, as the canvas is new after a move.
	// Written with the model it is copied to under fCursorLock, so a model made during a move
	// cannot miss a hide or show that the reader job makes meanwhile
	private boolean fCursorHidden;
	// synchronized output (mode 2026), shared by every model made for the canvas
	private final RedrawHold fRedrawHold = new RedrawHold();
	private final Object fCursorLock = new Object();
	private static final String PASTE_START = "\u001b[200~"; //$NON-NLS-1$
	private static final String PASTE_END = "\u001b[201~"; //$NON-NLS-1$

	/**
	 * Is protected by synchronize on this
	 */
	volatile private Job fJob;

	// replaced on the display thread when the tab moves, read by the reader job in showCursor
	private volatile PollingTextCanvasModel fPollingTextCanvasModel;

	/**
	 * In some circumstances (e.g PowerShell on Windows) the backspace
	 * character received from the keypress needs modifying. This
	 * system property allows disabling this new feature in case there
	 * are users who are negatively affected by this conversion.
	 *
	 * \b is ^H which is interpreted by the console as Ctrl + Backspace
	 * which deletes a word. \b on its own should just delete a character
	 * so we send 0x7f to do that.
	 */
	private final boolean convertBackspace = Boolean
			.parseBoolean(System.getProperty("org.eclipse.terminal.control.convertBackspace", "true")); //$NON-NLS-1$ //$NON-NLS-2$

	/**
	 * Instantiate a Terminal widget.
	 * @param target Callback for notifying the owner of Terminal state changes.
	 * @param wndParent The Window parent to embed the Terminal in.
	 * @param connectors Provided connectors.
	 * @since 3.2
	 */
	public VT100TerminalControl(ITerminalListener target, Composite wndParent, ITerminalConnector[] connectors) {
		this(target, wndParent, connectors, null);
	}

	/**
	 * Instantiate a Terminal widget using the <code>org.eclipse.terminal.TerminalPreferencePage</code> Preference page's
	 * default preference store.
	 * @param target Callback for notifying the owner of Terminal state changes.
	 * @param wndParent The Window parent to embed the Terminal in.
	 * @param connectors Provided connectors.
	 * @param useCommonPrefs If <code>true</code>, the Terminal widget will pick up settings
	 *    from the <code>org.eclipse.terminal.TerminalPreferencePage</code> Preference page.
	 *    Otherwise, clients need to maintain settings themselves.
	 * @since 3.2
	 */
	public VT100TerminalControl(ITerminalListener target, Composite wndParent, ITerminalConnector[] connectors,
			boolean useCommonPrefs) {
		this(target, wndParent, connectors, useCommonPrefs ? TerminalPlugin.getDefault().getPreferenceStore() : null);
	}

	/**
	 * Instantiate a Terminal widget.
	 * @param target Callback for notifying the owner of Terminal state changes.
	 * @param wndParent The Window parent to embed the Terminal in.
	 * @param connectors Provided connectors.
	 * @param preferenceStore If non-<code>null</code>, the Terminal widget will pick up settings
	 *    from the given store.
	 * @since 5.0
	 */
	public VT100TerminalControl(ITerminalListener target, Composite wndParent, ITerminalConnector[] connectors,
			IPreferenceStore preferenceStore) {
		fConnectors = connectors;
		fPreferenceStore = preferenceStore;
		fTerminalListener = target;
		fTerminalModel = TerminalTextDataFactory.makeTerminalTextData();
		fTerminalModel.setMaxHeight(1000);
		fInputStream = new PipedInputStream(8 * 1024);
		fTerminalText = new VT100Emulator(fTerminalModel, this, null);
		// Use Default Charset as start, until setCharset() is called
		setCharset(Charset.defaultCharset());
		setupTerminal(wndParent);
	}

	@Override
	public void setCharset(Charset charset) {
		if (charset == null) {
			charset = Charset.defaultCharset();
		}
		fInputStreamReader = new InputStreamReader(fInputStream, charset);
		fCharset = charset;
		fTerminalText.setInputStreamReader(fInputStreamReader);
	}

	@Override
	public Charset getCharset() {
		return fCharset;
	}

	@Override
	public ITerminalConnector[] getConnectors() {
		return fConnectors;
	}

	@Override
	public void copy() {
		copy(DND.CLIPBOARD);
	}

	private void copy(int clipboardType) {
		String selection = getSelection();
		if (selection.length() > 0) {
			Object[] data = new Object[] { selection };
			Transfer[] types = new Transfer[] { TextTransfer.getInstance() };
			fClipboard.setContents(data, types, clipboardType);
		}
	}

	@Override
	public void paste() {
		paste(DND.CLIPBOARD);
		// TODO paste in another thread.... to avoid blocking
		//		new Thread() {
		//			public void run() {
		//				for (int i = 0; i < strText.length(); i++) {
		//					sendChar(strText.charAt(i), false);
		//				}
		//
		//			}
		//		}.start();
	}

	private void paste(int clipboardType) {
		TextTransfer textTransfer = TextTransfer.getInstance();
		String strText = (String) fClipboard.getContents(textTransfer, clipboardType);
		paste(strText);
	}

	/**
	 * @param strText the text to paste
	 */
	@Override
	public boolean pasteString(String strText) {
		if (!isConnected()) {
			return false;
		}
		if (strText == null) {
			return false;
		}
		sendString(strText);
		return true;
	}

	@Override
	public boolean paste(String text) {
		if (!isConnected() || text == null || text.isEmpty()) {
			return false; // nothing to paste: no empty brackets either
		}
		// a connector that echoes locally (a stream, telnet without remote echo) gets the
		// text as it always did: InputStreamMonitor converts the line breaks of a stream
		ITerminalConnector connector = getTerminalConnector();
		sendString(connector != null && connector.isLocalEcho() ? text : pasteText(text, fBracketedPaste));
		return true;
	}

	@Override
	public void selectAll() {
		getCtlText().selectAll();
		fTerminalListener.setTerminalSelectionChanged();
	}

	@Override
	public void sendKey(char character) {
		Event event;
		KeyEvent keyEvent;

		event = new Event();
		event.widget = getCtlText();
		event.character = character;
		event.keyCode = 0;
		event.stateMask = 0;
		event.doit = true;
		keyEvent = new KeyEvent(event);

		fKeyHandler.keyPressed(keyEvent);
	}

	@Override
	public void clearTerminal() {
		// The TerminalText object does all text manipulation.
		getTerminalText().clearTerminal();
		getCtlText().clearSelection();
		fTerminalListener.setTerminalSelectionChanged();
	}

	@Override
	public Clipboard getClipboard() {
		return fClipboard;
	}

	/**
	 * @return non null selection
	 */
	@Override
	public String getSelection() {
		String txt = fCtlText.getSelectionText();
		if (txt == null) {
			txt = ""; //$NON-NLS-1$
		}
		return txt;
	}

	@Override
	public void setFocus() {
		getCtlText().setFocus();
	}

	@Override
	public boolean isEmpty() {
		return getCtlText().isEmpty();
	}

	@Override
	public boolean isDisposed() {
		return getCtlText().isDisposed();
	}

	@Override
	public boolean isConnected() {
		return fState == TerminalState.CONNECTED;
	}

	@Override
	public void disposeTerminal() {
		Logger.log("entered."); //$NON-NLS-1$
		if (fPreferenceStore != null) {
			fPreferenceStore.removePropertyChangeListener(fPreferenceListener);
		}
		JFaceResources.getFontRegistry().removeListener(fFontListener);
		disconnectTerminal();
		fClipboard.dispose();
		getTerminalText().dispose();
	}

	@Override
	public void connectTerminal() {
		Logger.log("entered."); //$NON-NLS-1$
		if (getTerminalConnector() == null) {
			return;
		}
		fTerminalText.resetState();
		fApplicationCursorKeys = false;
		if (fConnector.getInitializationErrorMessage() != null) {
			showErrorMessage(NLS.bind(TerminalMessages.CannotConnectTo, fConnector.getName(),
					fConnector.getInitializationErrorMessage()));
			// we cannot connect because the connector was not initialized
			return;
		}
		// clean the error message
		setMsg(""); //$NON-NLS-1$
		getTerminalConnector().connect(this);
		waitForConnect();
	}

	@Override
	public ITerminalConnector getTerminalConnector() {
		return fConnector;
	}

	@Override
	public void disconnectTerminal() {
		Logger.log("entered."); //$NON-NLS-1$

		//Disconnect the remote side first
		if (getState() != TerminalState.CLOSED) {
			if (getTerminalConnector() != null) {
				getTerminalConnector().disconnect();
			}
		}

		//Ensure that a new Job can be started; then clean up old Job.
		Job job;
		synchronized (this) {
			job = fJob;
			fJob = null;
		}
		if (job != null) {
			job.cancel();
			// Join job to avoid leaving job running after workbench shutdown (333613).
			// Interrupt to be fast enough; cannot close fInputStream since it is re-used (bug 348700).
			Thread t = job.getThread();
			if (t != null) {
				t.interrupt();
			}
			try {
				job.join();
			} catch (InterruptedException e) {
			}
		}
		// the screen a program was drawing when cut off is shown by the last poll
		enableSynchronizedOutput(false);
		fPollingTextCanvasModel.stopPolling();
	}

	private void waitForConnect() {
		Logger.log("entered."); //$NON-NLS-1$

		// TODO Eliminate the nested dispatch loop
		do {
			if (!fDisplay.readAndDispatch()) {
				fDisplay.sleep();
			}
		} while (getState() == TerminalState.CONNECTING);

		if (getCtlText().isDisposed()) {
			disconnectTerminal();
			return;
		}
		if (getMsg().length() > 0) {
			showErrorMessage(getMsg());
			disconnectTerminal();
			return;
		}
		if (getCtlText().isFocusControl()) {
			if (getState() == TerminalState.CONNECTED) {
				fFocusListener.captureKeyEvents(true);
			}
		}
		fPollingTextCanvasModel.startPolling();
		startReaderJob();
	}

	private synchronized void startReaderJob() {
		if (fJob == null) {
			fJob = new Job("Terminal data reader") { //$NON-NLS-1$
				@Override
				protected IStatus run(IProgressMonitor monitor) {
					IStatus status = Status.OK_STATUS;
					try {
						while (true) {
							while (fInputStream.available() == 0 && !monitor.isCanceled()) {
								try {
									fInputStream.waitForAvailable(500);
								} catch (InterruptedException e) {
									Thread.currentThread().interrupt();
								}
							}
							if (monitor.isCanceled()) {
								//Do not disconnect terminal here because another reader job may already be running
								status = Status.CANCEL_STATUS;
								break;
							}
							try {
								// TODO: should block when no text is available!
								fTerminalText.processText();
							} catch (Exception e) {
								disconnectTerminal();
								status = new Status(IStatus.ERROR, TerminalPlugin.PLUGIN_ID, e.getLocalizedMessage(),
										e);
								break;
							}
						}
					} finally {
						// clean the job: start a new one when the connection gets restarted
						// Bug 208145: make sure we do not clean an other job that's already started (since it would become a Zombie)
						synchronized (VT100TerminalControl.this) {
							if (fJob == this) {
								fJob = null;
							}
						}
					}
					return status;
				}

			};
			fJob.setSystem(true);
			fJob.schedule();
		}
	}

	private void showErrorMessage(String message) {
		String strTitle = TerminalMessages.TerminalError;
		// [168197] Replace JFace MessagDialog by SWT MessageBox
		//MessageDialog.openError( getShell(), strTitle, message);
		MessageBox mb = new MessageBox(getShell(), SWT.ICON_ERROR | SWT.OK);
		mb.setText(strTitle);
		mb.setMessage(message);
		mb.open();
	}

	protected void sendString(String string) {
		Logger.log(string);
		// Send the string after converting it to an array of bytes using the
		// platform's default character encoding.
		//
		// TODO: handle Encoding Errors in a better way
		sendBytes(string.getBytes(fCharset));
	}

	private void sendBytes(byte[] bytes) {
		try {
			getOutputStream().write(bytes);
			getOutputStream().flush();
		} catch (SocketException socketException) {
			displayTextInTerminal(socketException.getMessage());

			String strMsg = TerminalMessages.SocketError + "!\n" + socketException.getMessage(); //$NON-NLS-1$
			showErrorMessage(strMsg);

			Logger.logException(socketException);

			disconnectTerminal();
		} catch (IOException ioException) {
			showErrorMessage(TerminalMessages.IOError + "!\n" + ioException.getMessage());//$NON-NLS-1$

			Logger.logException(ioException);

			disconnectTerminal();
		}
	}

	@Override
	public Shell getShell() {
		return getCtlText().getShell();
	}

	private record XtermKey(int number, char last) {
	}

	/**
	 * xterm's number and final character for each key: the arrows, Home, End and
	 * F1-F4 spelled with a letter after 1, the others with a number before ~
	 * (xterm uses no 16 or 22)
	 */
	private static final Map<Integer, XtermKey> XTERM_KEYS = Map.ofEntries(
			Map.entry(SWT.ARROW_UP, new XtermKey(1, 'A')), Map.entry(SWT.ARROW_DOWN, new XtermKey(1, 'B')),
			Map.entry(SWT.ARROW_RIGHT, new XtermKey(1, 'C')), Map.entry(SWT.ARROW_LEFT, new XtermKey(1, 'D')),
			Map.entry(SWT.HOME, new XtermKey(1, 'H')), Map.entry(SWT.END, new XtermKey(1, 'F')),
			Map.entry(SWT.INSERT, new XtermKey(2, '~')), Map.entry((int) SWT.DEL, new XtermKey(3, '~')),
			Map.entry(SWT.PAGE_UP, new XtermKey(5, '~')), Map.entry(SWT.PAGE_DOWN, new XtermKey(6, '~')),
			Map.entry(SWT.F1, new XtermKey(1, 'P')), Map.entry(SWT.F2, new XtermKey(1, 'Q')),
			Map.entry(SWT.F3, new XtermKey(1, 'R')), Map.entry(SWT.F4, new XtermKey(1, 'S')),
			Map.entry(SWT.F5, new XtermKey(15, '~')), Map.entry(SWT.F6, new XtermKey(17, '~')),
			Map.entry(SWT.F7, new XtermKey(18, '~')), Map.entry(SWT.F8, new XtermKey(19, '~')),
			Map.entry(SWT.F9, new XtermKey(20, '~')), Map.entry(SWT.F10, new XtermKey(21, '~')),
			Map.entry(SWT.F11, new XtermKey(23, '~')), Map.entry(SWT.F12, new XtermKey(24, '~')));

	/**
	 * The special keys in keyPressed are sent only when no modifier is held, so a
	 * program was never told about Ctrl+End and the rest of them. xterm spells a modified
	 * special key as the plain one carrying the modifier as a parameter, which is
	 * what this builds. Keys keyPressed already answered never reach here, so what
	 * works today keeps working.
	 *
	 * @return the sequence, or null when the key is not one that is spelled this way
	 */
	public static String modifiedSpecialKey(int keyCode, int modifierKeys) {
		if ((modifierKeys & SWT.COMMAND) != 0) {
			// xterm has no spelling for the Mac's Cmd: a combination with it stays in Eclipse
			return null;
		}
		int modifier = 1 + ((modifierKeys & SWT.SHIFT) != 0 ? 1 : 0) + ((modifierKeys & SWT.ALT) != 0 ? 2 : 0)
				+ ((modifierKeys & SWT.CTRL) != 0 ? 4 : 0);
		XtermKey key = XTERM_KEYS.get(keyCode);
		return modifier == 1 || key == null ? null : "\u001b[" + key.number() + ';' + modifier + key.last(); //$NON-NLS-1$
	}

	/**
	 * Pasted text as it goes to the program: each line break as the Enter key sends
	 * it, a CR, as Windows Terminal (CR LF to CR) and tmux (LF to CR) paste. A
	 * Windows clipboard's CR LF would reach the shell as two breaks, and readline
	 * then draws two rows for every line: a paste taller than the screen pushes the
	 * prompt off it, and the redraw on the next key lands where the prompt no
	 * longer is. With bracketed paste on, the text is marked as pasted.
	 */
	public static String pasteText(String text, boolean bracketedPaste) {
		String lines = text.replace("\r\n", "\r").replace('\n', '\r'); //$NON-NLS-1$ //$NON-NLS-2$
		return bracketedPaste ? bracketed(lines) : lines;
	}

	/**
	 * Marks text as pasted, so that a program takes the newlines in it as part of
	 * the text rather than as the user pressing return on each line. The text cannot
	 * end the paste early: every ESC and C1 CSI goes, as xterm does, so no end marker
	 * can be left over or put together from the pieces around one taken out
	 * ("ESC[20ESC[201~1~").
	 */
	private static String bracketed(String text) {
		return PASTE_START + text.replace("\u001b", "").replace("\u009b", "") + PASTE_END; //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
	}

	/**
	 * What Ctrl alone with a key sends where SWT gives the key's own character: Space
	 * (NUL, the mark in Emacs), / (undo in Emacs) and the digits as xterm spells them,
	 * Ctrl+6 being vim's alternate file. Windows hands Ctrl+2 over as '2', so its NUL
	 * comes from here too.
	 *
	 * @param character the character SWT reports
	 * @return the control character, or the character itself
	 */
	public static char ctrlCharacter(char character) {
		return switch (character) {
		case ' ', '2' -> '\u0000';
		case '3' -> '\u001b';
		case '4' -> '\u001c';
		case '5' -> '\u001d';
		case '6' -> '\u001e';
		case '/', '7' -> '\u001f';
		case '8' -> '\u007f';
		default -> character;
		};
	}

	/**
	 * Whether Alt puts ESC before what a key sends, as xterm does. SWT reports AltGr as
	 * Ctrl+Alt, with the character AltGr types, which goes out as it is. A real Ctrl+Alt
	 * on a key that types gives a control character instead, which keeps its Alt: ESC
	 * before it, so Ctrl+Alt+V reaches Codex as itself. Backspace, Enter, Tab and Esc
	 * are no such keys: Windows gives their control character with AltGr still held
	 * too, and they keep sending only that. Nor is a dead key, which has no character.
	 *
	 * @param stateMask the modifiers of the key event
	 * @param keyCode   the key of the key event
	 * @param character the character SWT reports
	 * @return whether the character goes out with ESC before it
	 */
	public static boolean altSendsEscape(int stateMask, int keyCode, char character) {
		if ((stateMask & SWT.ALT) == 0) {
			return false;
		}
		// a layout's own letter too, Cyrillic or Greek, but not SWT's codes for special keys
		boolean typingKey = keyCode >= '\u0020' && keyCode != SWT.DEL && (keyCode & SWT.KEYCODE_BIT) == 0;
		boolean controlCharacter = character > 0 && character < '\u0020' || character == '\u007f';
		return (stateMask & SWT.CTRL) == 0 || typingKey && controlCharacter;
	}

	/**
	 * The modifiers a key goes out with. Delete pressed with AltGr still held, which SWT
	 * reports as Ctrl+Alt, is a Delete without them; a real Ctrl+Alt+Delete is the
	 * system's and does not get here.
	 *
	 * @param stateMask the modifiers of the key event
	 * @param keyCode   the key of the key event
	 * @return the modifiers that count
	 */
	public static int keyModifiers(int stateMask, int keyCode) {
		int modifiers = stateMask & SWT.MODIFIER_MASK;
		int altGr = SWT.CTRL | SWT.ALT;
		return keyCode == SWT.DEL && (modifiers & altGr) == altGr ? modifiers & ~altGr : modifiers;
	}

	protected void sendChar(char chKey, boolean altKeyPressed) {
		try {
			int byteToSend = chKey;
			OutputStream os = getOutputStream();
			if (os == null) {
				// Bug 207785: NPE when trying to send char while no longer connected
				Logger.log("NOT sending '" + byteToSend + "' because no longer connected"); //$NON-NLS-1$ //$NON-NLS-2$
			} else {
				if (altKeyPressed) {
					// When the ALT key is pressed at the same time that a character is
					// typed, translate it into an ESCAPE followed by the character.  The
					// alternative in this case is to set the high bit of the character
					// being transmitted, but that will cause input such as ALT-f to be
					// seen as the ISO Latin-1 character '�', which can be confusing to
					// European users running Emacs, for whom Alt-f should move forward a
					// word instead of inserting the '�' character.
					//
					// TODO: Make the ESCAPE-vs-highbit behavior user configurable.

					byte[] bytesToSend = String.valueOf(chKey).getBytes(fCharset);
					StringBuilder b = new StringBuilder("sending ESC"); //$NON-NLS-1$
					for (int i = 0; i < bytesToSend.length; i++) {
						if (i != 0) {
							b.append(" +"); //$NON-NLS-1$
						}
						b.append(" '" + bytesToSend[i] + "'"); //$NON-NLS-1$ //$NON-NLS-2$
					}
					Logger.log(b.toString());
					os.write('\u001b');
					os.write(bytesToSend);
				} else {
					byte[] bytesToSend = String.valueOf(chKey).getBytes(fCharset);
					StringBuilder b = new StringBuilder("sending"); //$NON-NLS-1$
					for (int i = 0; i < bytesToSend.length; i++) {
						if (i != 0) {
							b.append(" +"); //$NON-NLS-1$
						}
						b.append(" '" + bytesToSend[i] + "'"); //$NON-NLS-1$ //$NON-NLS-2$
					}
					Logger.log(b.toString());
					os.write(bytesToSend);
				}
				os.flush();
			}
		} catch (SocketException socketException) {
			Logger.logException(socketException);

			displayTextInTerminal(socketException.getMessage());

			String strMsg = TerminalMessages.SocketError + "!\n" + socketException.getMessage(); //$NON-NLS-1$

			showErrorMessage(strMsg);
			Logger.logException(socketException);

			disconnectTerminal();
		} catch (IOException ioException) {
			Logger.logException(ioException);

			displayTextInTerminal(ioException.getMessage());

			String strMsg = TerminalMessages.IOError + "!\n" + ioException.getMessage(); //$NON-NLS-1$

			showErrorMessage(strMsg);
			Logger.logException(ioException);

			disconnectTerminal();
		}
	}

	@Override
	public void setupTerminal(Composite parent) {
		Assert.isNotNull(parent);
		boolean wasDisposed = true;
		TerminalState oldState = fState;
		fState = TerminalState.CLOSED;
		if (fClipboard != null && !fClipboard.isDisposed()) {
			// terminal was not disposed (DnD)
			wasDisposed = false;
			fClipboard.dispose();
			fPollingTextCanvasModel.stopPolling();
		}
		// set on this terminal alone (Inverted colors and Scroll Lock in its menu): kept across a move
		boolean inverted = fCtlText != null && fCtlText.isInvertedColors();
		boolean scrollLock = fCtlText != null && fCtlText.isScrollLock();
		if (fWndParent != null && !fWndParent.isDisposed()) {
			// terminal widget gets a new parent (DnD)
			fWndParent.dispose();
		}
		// the old canvas, if any, went with its parent: the new one measures on the display
		// until it exists
		fCtlText = null;
		setupControls(parent);
		setCommandInputField(fCommandInputField);
		setupListeners();
		if (wasDisposed) {
			if (fPreferenceStore != null) {
				updatePreferences(null);
				fPreferenceStore.addPropertyChangeListener(fPreferenceListener);
			} else {
				onTerminalColorsChanged(); // the defaults, which a program can ask for
			}
		} else {
			// moved: the new canvas needs the colors and the font (the defaults without a
			// preference store), but what was set on this terminal stays, the buffer line
			// limit included
			onTerminalColorsChanged();
			onTerminalFontChanged();
			setInvertedColors(inverted);
			setScrollLock(scrollLock);
		}
		JFaceResources.getFontRegistry().addListener(fFontListener);
		setupHelp(fWndParent, TerminalPlugin.HELP_VIEW);

		if (!wasDisposed) {
			fState = oldState;
			// the new canvas starts with the cursor off: a connected terminal's cursor blinks
			fCtlText.setCursorEnabled(isConnected());
		}
	}

	private void updatePreferences(PropertyChangeEvent unused) {
		int bufferLineLimit = fPreferenceStore.getInt(ITerminalConstants.PREF_BUFFERLINES);
		boolean invert = fPreferenceStore.getBoolean(ITerminalConstants.PREF_INVERT_COLORS);
		setBufferLineLimit(bufferLineLimit);
		setInvertedColors(invert);
		onTerminalColorsChanged();
		onTerminalFontChanged();
	}

	private void onTerminalColorsChanged() {
		Map<TerminalColor, Color> map = new EnumMap<>(TerminalColor.class);
		TerminalColor[] values = TerminalColor.values();
		for (TerminalColor terminalColor : values) {
			RGB rgb = null;
			if (fPreferenceStore != null) {
				try {
					rgb = StringConverter.asRGB(
							fPreferenceStore.getString(ITerminalConstants.getPrefForTerminalColor(terminalColor)));
				} catch (DataFormatException dfe) {
					// bad color, use default preset value instead
				}
			}

			if (rgb == null) {
				rgb = TerminalColorPresets.INSTANCE.getDefaultPreset().getRGB(terminalColor);
			}
			map.put(terminalColor, new Color(rgb));
		}
		fColors = map;
		fCtlText.updateColors(map);
	}

	private String getFontDefinition() {
		String definition;
		if (fPreferenceStore != null) {
			definition = fPreferenceStore.getString(ITerminalConstants.PREF_FONT_DEFINITION);
		} else {
			definition = ITerminalConstants.DEFAULT_FONT_DEFINITION;
		}
		if (definition == null || definition.isEmpty()) {
			definition = "org.eclipse.jface.textfont"; //$NON-NLS-1$
		}
		return definition;
	}

	private void onTerminalFontChanged() {
		setFont(getFontDefinition());
	}

	private void updateFont(PropertyChangeEvent event) {
		if (event.getProperty().equals(getFontDefinition())) {
			onTerminalFontChanged();
		}
	}

	@Override
	public void setFont(String fontName) {
		Font font = JFaceResources.getFont(fontName);
		getCtlText().setFont(font);
		if (fCommandInputField != null) {
			fCommandInputField.setFont(font);
		}
		// Tell the TerminalControl singleton that the font has changed.
		fCtlText.updateFont(fontName);
		getTerminalText().fontChanged();
	}

	@Override
	public Font getFont() {
		return getCtlText().getFont();
	}

	@Override
	public Control getControl() {
		return fCtlText;
	}

	@Override
	public Control getRootControl() {
		return fWndParent;
	}

	protected void setupControls(Composite parent) {
		fWndParent = new Composite(parent, SWT.NONE);
		GridLayout layout = new GridLayout();
		layout.marginWidth = 0;
		layout.marginHeight = 0;
		layout.verticalSpacing = 0;
		fWndParent.setLayout(layout);

		ITerminalTextDataSnapshot snapshot = fTerminalModel.makeSnapshot();
		// TODO how to get the initial size correctly!
		snapshot.updateSnapshot(false);
		synchronized (fCursorLock) {
			PollingTextCanvasModel model = new PollingTextCanvasModel(snapshot);
			model.setCursorHidden(fCursorHidden);
			model.setRedrawHold(fRedrawHold);
			fPollingTextCanvasModel = model;
		}
		fCtlText = new TextCanvas(fWndParent, fPollingTextCanvasModel, SWT.NONE,
				new TextLineRenderer(() -> fCtlText, fPollingTextCanvasModel));

		fCtlText.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		fCtlText.setMouseHandler(fMouse);
		fCtlText.addResizeHandler((lines, columns) -> fTerminalText.setDimensions(lines, columns));
		fCtlText.addMouseListener(new MouseAdapter() {
			@Override
			public void mouseUp(MouseEvent e) {
				// update selection used by middle mouse button paste
				if (e.button == 1 && getSelection().length() > 0) {
					copy(DND.SELECTION_CLIPBOARD);
				}
			}
		});

		fDisplay = getCtlText().getDisplay();
		fClipboard = new Clipboard(fDisplay);
	}

	protected void setupListeners() {
		fKeyHandler = new TerminalKeyHandler();
		fFocusListener = new TerminalFocusListener();

		getCtlText().addKeyListener(fKeyHandler);
		// Shift+Tab is a key for the connected program (back tab, see keyPressed); Ctrl+Shift+Tab moves the focus out
		// of the terminal, and so does Shift+Tab when nothing is connected
		getCtlText().addTraverseListener(e -> {
			if (e.detail == SWT.TRAVERSE_TAB_PREVIOUS) {
				e.doit = (e.stateMask & SWT.MODIFIER_MASK) != SWT.SHIFT || !isConnected();
			}
		});
		getCtlText().addFocusListener(fFocusListener);

	}

	/**
	 * Setup all the help contexts for the controls.
	 */
	protected void setupHelp(Composite parent, String id) {
		Control[] children = parent.getChildren();

		for (int nIndex = 0; nIndex < children.length; nIndex++) {
			if (children[nIndex] instanceof Composite) {
				setupHelp((Composite) children[nIndex], id);
			}
		}

		PlatformUI.getWorkbench().getHelpSystem().setHelp(parent, id);
	}

	@Override
	public void displayTextInTerminal(String text) {
		writeToTerminal("\r\n" + text + "\r\n"); //$NON-NLS-1$ //$NON-NLS-2$
	}

	private void writeToTerminal(String text) {
		try {
			getRemoteToTerminalOutputStream().write(text.getBytes(fCharset));
		} catch (IOException e) {
			// should never happen!
			e.printStackTrace();
		}
	}

	@Override
	public OutputStream getRemoteToTerminalOutputStream() {
		if (Logger.isLogEnabled()) {
			return new LoggingOutputStream(fInputStream.getOutputStream());
		} else {
			return fInputStream.getOutputStream();
		}
	}

	protected boolean isLogCharEnabled() {
		return Platform.getDebugBoolean(Logger.TRACE_DEBUG_LOG_CHAR);
	}

	@Override
	public OutputStream getOutputStream() {
		if (getTerminalConnector() != null) {
			return getTerminalConnector().getTerminalToRemoteStream();
		}
		return null;
	}

	@Override
	public void setMsg(String msg) {
		fMsg = msg;
	}

	public String getMsg() {
		return fMsg;
	}

	protected TextCanvas getCtlText() {
		return fCtlText;
	}

	public VT100Emulator getTerminalText() {
		return fTerminalText;
	}

	protected class TerminalFocusListener implements FocusListener {
		private IContextActivation terminalContextActivation = null;
		private IContextActivation editContextActivation = null;

		protected TerminalFocusListener() {
			super();
		}

		@Override
		public void focusGained(FocusEvent event) {
			// Disable all keyboard accelerators (e.g., Control-B) so the Terminal view
			// can see every keystroke.  Without this, Emacs, vi, and Bash are unusable
			// in the Terminal view.
			if (getState() == TerminalState.CONNECTED) {
				captureKeyEvents(true);
			}

			IContextService contextService = PlatformUI.getWorkbench().getAdapter(IContextService.class);
			editContextActivation = contextService.activateContext("org.eclipse.terminal.EditContext"); //$NON-NLS-1$
		}

		@Override
		public void focusLost(FocusEvent event) {
			// Enable all keybindings.
			captureKeyEvents(false);

			// Restore the command context to its previous value.

			IContextService contextService = PlatformUI.getWorkbench().getAdapter(IContextService.class);
			contextService.deactivateContext(editContextActivation);
		}

		protected void captureKeyEvents(boolean capture) {
			IBindingService bindingService = PlatformUI.getWorkbench().getAdapter(IBindingService.class);
			IContextService contextService = PlatformUI.getWorkbench().getAdapter(IContextService.class);

			boolean enableKeyFilter = !capture;
			if (bindingService.isKeyFilterEnabled() != enableKeyFilter) {
				bindingService.setKeyFilterEnabled(enableKeyFilter);
			}

			if (capture && terminalContextActivation == null) {
				// The above code fails to cause Eclipse to disable menu-activation
				// accelerators (e.g., Alt-F for the File menu), so we set the command
				// context to be the Terminal view's command context.  This enables us to
				// override menu-activation accelerators with no-op commands in our
				// plugin.xml file, which enables the Terminal view to see absolutely _all_
				// key-presses.
				terminalContextActivation = contextService.activateContext("org.eclipse.terminal.TerminalContext"); //$NON-NLS-1$

			} else if (!capture && terminalContextActivation != null) {
				contextService.deactivateContext(terminalContextActivation);
				terminalContextActivation = null;
			}
		}
	}

	protected class TerminalKeyHandler extends KeyAdapter {
		@Override
		public void keyPressed(KeyEvent event) {
			//TODO next 2 lines are probably obsolete now
			if (getState() == TerminalState.CONNECTING) {
				return;
			}

			//TODO we should no longer handle copy & paste specially.
			//Instead, we should have Ctrl+Shift always go to local since there is no escape sequence for this.
			//On Mac, Command+Anything already goes always to local.
			//Note that this decision means that Command will NOT be Meta in Emacs on a Remote.
			int accelerator = SWTKeySupport.convertEventToUnmodifiedAccelerator(event);
			if (editActionAccelerators.isCopyAction(accelerator)) {
				copy();
				return;
			}
			if (editActionAccelerators.isPasteAction(accelerator)) {
				paste();
				return;
			}

			// We set the event.doit to false to prevent any further processing of this
			// key event.  The only reason this is here is because I was seeing the F10
			// key both send an escape sequence (due to this method) and switch focus
			// to the Workbench File menu (forcing the user to click in the Terminal
			// view again to continue entering text).  This fixes that.

			event.doit = false;

			char character = event.character;
			int modifierKeys = keyModifiers(event.stateMask, event.keyCode);
			boolean ctrlKeyPressed = (event.stateMask & SWT.CTRL) != 0;
			boolean onlyCtrlKeyPressed = modifierKeys == SWT.CTRL;
			boolean macCmdKeyPressed = (event.stateMask & SWT.COMMAND) != 0;

			// AltGr, which SWT reports as Ctrl+Alt (SPR 110341), types its character
			// without ESC; see altSendsEscape
			boolean altKeyPressed = altSendsEscape(event.stateMask, event.keyCode, character);

			//if (!isConnected()) {
			if (fState == TerminalState.CLOSED) {
				// Pressing ENTER while not connected causes us to connect.
				if (character == '\r' && isConnectOnEnterIfClosed()) {
					connectTerminal();
					return;
				}

				// Ignore all other keyboard input when not connected.
				// Allow other key handlers (such as Ctrl+F1) do their work
				event.doit = true;
				return;
			}

			// Shift+Tab sends back tab (CSI Z), as xterm and Windows Terminal do: Claude Code switches modes with it
			if (event.keyCode == SWT.TAB && modifierKeys == SWT.SHIFT) {
				sendString("\u001b[Z"); //$NON-NLS-1$
				return;
			}

			// TODO Linux tty is usually expecting a DEL (^?) character
			// but this causes issues with some telnet servers and
			// serial connections. Workaround: stty erase ^H
			//if (event.keyCode == SWT.BS) {
			//	sendChar(SWT.DEL, altKeyPressed);
			//	return;
			//}

			// If the event character is NUL ('\u0000'), then a special key was pressed
			// (e.g., PageUp, PageDown, an arrow key, a function key, Shift, Alt,
			// Control, etc.).  The one exception is when the user presses Control-@,
			// which sends a NUL character, in which case we must send the NUL to the
			// remote endpoint.  This is necessary so that Emacs will work correctly,
			// because Control-@ (i.e., NUL) invokes Emacs' set-mark-command when Emacs
			// is running on a terminal.  When the user presses Control-@, the keyCode
			// is 50.
			// On a Mac, the Cmd key is always used for local commands.

			if (macCmdKeyPressed || event.keyCode == SWT.DEL || (character == '\u0000' && event.keyCode != 50)) {
				// A special key was pressed.  Figure out which one it was and send the
				// appropriate ANSI escape sequence.
				//
				// IMPORTANT: Control will not enter this method for these special keys
				// unless certain <keybinding> tags are present in the plugin.xml file
				// for the Terminal view.  Do not delete those tags.

				String escSeq = null;
				boolean anyModifierPressed = modifierKeys != 0;
				boolean onlyMacCmdKeyPressed = modifierKeys == SWT.COMMAND;

				switch (event.keyCode) {
				case SWT.DEL:
					if (!anyModifierPressed) {
						escSeq = "\u001b[3~"; //$NON-NLS-1$
					}
					break;

				case 0x1000001: // Up arrow.
					if (!anyModifierPressed) {
						escSeq = fApplicationCursorKeys ? "\u001bOA" : "\u001b[A"; //$NON-NLS-1$ //$NON-NLS-2$
					}
					break;

				case 0x1000002: // Down arrow.
					if (!anyModifierPressed) {
						escSeq = fApplicationCursorKeys ? "\u001bOB" : "\u001b[B"; //$NON-NLS-1$ //$NON-NLS-2$
					}
					break;

				case 0x1000003: // Left arrow.
					if (onlyCtrlKeyPressed) {
						escSeq = "\u001b[1;5D"; //$NON-NLS-1$
					} else if (!anyModifierPressed) {
						escSeq = fApplicationCursorKeys ? "\u001bOD" : "\u001b[D"; //$NON-NLS-1$ //$NON-NLS-2$
					} else if (onlyMacCmdKeyPressed) {
						// Cmd-Left is "Home" on the Mac
						escSeq = fApplicationCursorKeys ? "\u001bOH" : "\u001b[H"; //$NON-NLS-1$ //$NON-NLS-2$
					}
					break;

				case 0x1000004: // Right arrow.
					if (onlyCtrlKeyPressed) {
						escSeq = "\u001b[1;5C"; //$NON-NLS-1$
					} else if (!anyModifierPressed) {
						escSeq = fApplicationCursorKeys ? "\u001bOC" : "\u001b[C"; //$NON-NLS-1$ //$NON-NLS-2$
					} else if (onlyMacCmdKeyPressed) {
						// Cmd-Right is "End" on the Mac
						escSeq = fApplicationCursorKeys ? "\u001bOF" : "\u001b[F"; //$NON-NLS-1$ //$NON-NLS-2$
					}
					break;

				case 0x1000005: // PgUp key.
					if (!anyModifierPressed) {
						escSeq = "\u001b[5~"; //$NON-NLS-1$
					}
					break;

				case 0x1000006: // PgDn key.
					if (!anyModifierPressed) {
						escSeq = "\u001b[6~"; //$NON-NLS-1$
					}
					break;

				case 0x1000007: // Home key.
					if (!anyModifierPressed) {
						escSeq = fApplicationCursorKeys ? "\u001bOH" : "\u001b[H"; //$NON-NLS-1$ //$NON-NLS-2$
					}
					break;

				case 0x1000008: // End key.
					if (!anyModifierPressed) {
						escSeq = fApplicationCursorKeys ? "\u001bOF" : "\u001b[F"; //$NON-NLS-1$ //$NON-NLS-2$
					}
					break;

				case 0x1000009: // Insert.
					if (!anyModifierPressed) {
						escSeq = "\u001b[2~"; //$NON-NLS-1$
					}
					break;

				case 0x100000a: // F1 key.
					if (!anyModifierPressed) {
						escSeq = "\u001bOP"; //$NON-NLS-1$
					}
					break;

				case 0x100000b: // F2 key.
					if (!anyModifierPressed) {
						escSeq = "\u001bOQ"; //$NON-NLS-1$
					}
					break;

				case 0x100000c: // F3 key.
					if (!anyModifierPressed) {
						escSeq = "\u001bOR"; //$NON-NLS-1$
					}
					break;

				case 0x100000d: // F4 key.
					if (!anyModifierPressed) {
						escSeq = "\u001bOS"; //$NON-NLS-1$
					}
					break;

				case 0x100000e: // F5 key.
					if (!anyModifierPressed) {
						escSeq = "\u001b[15~"; //$NON-NLS-1$
					}
					break;

				case 0x100000f: // F6 key.
					if (!anyModifierPressed) {
						escSeq = "\u001b[17~"; //$NON-NLS-1$
					}
					break;

				case 0x1000010: // F7 key.
					if (!anyModifierPressed) {
						escSeq = "\u001b[18~"; //$NON-NLS-1$
					}
					break;

				case 0x1000011: // F8 key.
					if (!anyModifierPressed) {
						escSeq = "\u001b[19~"; //$NON-NLS-1$
					}
					break;

				case 0x1000012: // F9 key.
					if (!anyModifierPressed) {
						escSeq = "\u001b[20~"; //$NON-NLS-1$
					}
					break;

				case 0x1000013: // F10 key.
					if (!anyModifierPressed) {
						escSeq = "\u001b[21~"; //$NON-NLS-1$
					}
					break;

				case 0x1000014: // F11 key.
					if (!anyModifierPressed) {
						escSeq = "\u001b[23~"; //$NON-NLS-1$
					}
					break;

				case 0x1000015: // F12 key.
					if (!anyModifierPressed) {
						escSeq = "\u001b[24~"; //$NON-NLS-1$
					}
					break;

				default:
					// Ignore other special keys.  Control flows through this case when
					// the user presses SHIFT, CONTROL, ALT, and any other key not
					// handled by the above cases.
					break;
				}

				// a key Eclipse has a binding for stays with it, as Alt+Right (Quick Access)
				// and Alt+Up (Maximize) do in this terminal
				if (escSeq == null && !hasKeyBinding(accelerator)) {
					escSeq = modifiedSpecialKey(event.keyCode, modifierKeys);
				}

				if (escSeq == null) {
					// Any unmapped key should be handled locally by Eclipse
					event.doit = true;
					processKeyBinding(event, accelerator);
				} else {
					sendString(escSeq);
				}

				// It's ok to return here, because we never locally echo special keys.

				return;
			}

			Logger.log("stateMask = " + event.stateMask); //$NON-NLS-1$

			if (onlyCtrlKeyPressed) {
				// a digit Eclipse has a binding for stays with it, as Ctrl+3 (Quick Access) does
				if (event.keyCode >= '2' && event.keyCode <= '8' && hasKeyBinding(accelerator)) {
					event.doit = true;
					processKeyBinding(event, accelerator);
					return;
				}
				character = ctrlCharacter(character);
			}

			// see javadoc on convertBackspace for details
			if (convertBackspace && !ctrlKeyPressed && character == '\b') {
				character = 0x7f;
			}

			//TODO: At this point, Ctrl+M sends the same as Ctrl+Shift+M .
			//This is undesired. Fixing this here might make the special Ctrl+Shift+C
			//handling unnecessary further up.
			sendChar(character, altKeyPressed);

			// Now decide if we should locally echo the character we just sent.  We do
			// _not_ locally echo the character if any of these conditions are true:
			//
			// o This is a serial connection.
			//
			// o This is a TCP connection (i.e., m_telnetConnection is not null) and
			//   the remote endpoint is not a TELNET server.
			//
			// o The ALT (or META) key is pressed.
			//
			// o The character is any of the first 32 ISO Latin-1 characters except
			//   Control-I or Control-M.
			//
			// o The character is the DELETE character.

			if (getTerminalConnector() == null || getTerminalConnector().isLocalEcho() == false || altKeyPressed
					|| (character >= '\u0001' && character < '\t') || (character > '\t' && character < '\r')
					|| (character > '\r' && character <= '\u001f') || character == '\u007f') {
				// No local echoing.
				return;
			}

			// Locally echo the character.

			StringBuffer charBuffer = new StringBuffer();
			charBuffer.append(character);

			// If the character is a carriage return, we locally echo it as a CR + LF
			// combination.

			if (character == '\r') {
				charBuffer.append('\n');
			}

			writeToTerminal(charBuffer.toString());
		}

		/**
		 * @return whether an Eclipse key binding active here takes the key; one whose command
		 *         has no handler here does not, as Cut on Shift+Delete
		 */
		private boolean hasKeyBinding(int accelerator) {
			if (!PlatformUI.isWorkbenchRunning()) {
				return false;
			}
			IBindingService bindingService = PlatformUI.getWorkbench().getAdapter(IBindingService.class);
			KeyStroke keyStroke = SWTKeySupport.convertAcceleratorToKeyStroke(accelerator);
			Binding binding = bindingService == null ? null
					: bindingService.getPerfectMatch(KeySequence.getInstance(keyStroke));
			ParameterizedCommand command = binding == null ? null : binding.getParameterizedCommand();
			return command != null && command.getCommand().isHandled();
		}

		/*
		 * Process given event as Eclipse key binding.
		 */
		private void processKeyBinding(KeyEvent event, int accelerator) {
			IBindingService bindingService = PlatformUI.getWorkbench().getAdapter(IBindingService.class);
			KeyStroke keyStroke = SWTKeySupport.convertAcceleratorToKeyStroke(accelerator);
			Binding binding = bindingService.getPerfectMatch(KeySequence.getInstance(keyStroke));
			if (binding != null) {
				ParameterizedCommand cmd = binding.getParameterizedCommand();
				if (cmd != null) {
					IHandlerService handlerService = PlatformUI.getWorkbench().getAdapter(IHandlerService.class);
					Event cmdEvent = new Event();
					cmdEvent.type = SWT.KeyDown;
					cmdEvent.display = event.display;
					cmdEvent.widget = event.widget;
					cmdEvent.character = event.character;
					cmdEvent.keyCode = event.keyCode;
					cmdEvent.keyLocation = event.keyLocation;
					cmdEvent.stateMask = event.stateMask;
					event.doit = false;
					try {
						handlerService.executeCommand(cmd, cmdEvent);
					} catch (ExecutionException e) {
						TerminalPlugin.getDefault().getLog()
								.log(new Status(IStatus.ERROR, TerminalPlugin.PLUGIN_ID, e.getLocalizedMessage(), e));
					} catch (Exception e) {
						// ignore other exceptions from cmd execution
					}
				}
			}
		}

	}

	@Override
	public void setTerminalTitle(String title, TerminalTitleRequestor requestor) {
		fTerminalListener.setTerminalTitle(title, requestor);
	}

	@Override
	public TerminalState getState() {
		return fState;
	}

	@Override
	public void setState(TerminalState state) {
		fState = state;
		fTerminalListener.setState(state);
		// enable the (blinking) cursor if the terminal is connected
		runAsyncInDisplayThread(() -> {
			if (fCtlText != null && !fCtlText.isDisposed()) {
				if (isConnected()) {
					fCtlText.setCursorEnabled(true);
				} else {
					fCtlText.setCursorEnabled(false);
					// Stop capturing all key events
					fFocusListener.captureKeyEvents(false);
				}
			}
		});
	}

	@Override
	public void enableBracketedPaste(boolean enable) {
		fBracketedPaste = enable;
	}

	/**
	 * @param runnable run in display thread
	 */
	private void runAsyncInDisplayThread(Runnable runnable) {
		if (Display.findDisplay(Thread.currentThread()) != null) {
			runnable.run();
		} else if (PlatformUI.isWorkbenchRunning() && PlatformUI.getWorkbench().getDisplay() != null
				&& !PlatformUI.getWorkbench().getDisplay().isDisposed()) {
			PlatformUI.getWorkbench().getDisplay().asyncExec(runnable);
			// else should not happen and we ignore it...
		}
	}

	@Override
	public String getSettingsSummary() {
		if (getTerminalConnector() != null) {
			return getTerminalConnector().getSettingsSummary();
		}
		return ""; //$NON-NLS-1$
	}

	@Override
	public void setConnector(ITerminalConnector connector) {
		fConnector = connector;

	}

	@Override
	public ICommandInputField getCommandInputField() {
		return fCommandInputField;
	}

	@Override
	public void setCommandInputField(ICommandInputField inputField) {
		if (fCommandInputField != null) {
			fCommandInputField.dispose();
		}
		fCommandInputField = inputField;
		if (fCommandInputField != null) {
			fCommandInputField.createControl(fWndParent, this);
		}
		if (fWndParent.isVisible()) {
			fWndParent.layout(true);
		}
	}

	@Override
	public int getBufferLineLimit() {
		// through the emulator as well: while the alternate screen shows, the model's
		// limit is that screen's height, and writing it back would cap the history there
		return fTerminalText.getBufferLineLimit();
	}

	@Override
	public void setBufferLineLimit(int bufferLineLimit) {
		// through the emulator, which knows whether the alternate screen is showing
		fTerminalText.setBufferLineLimit(bufferLineLimit);
	}

	@Override
	public boolean isScrollLock() {
		return fCtlText.isScrollLock();
	}

	@Override
	public void setScrollLock(boolean on) {
		fCtlText.setScrollLock(on);
	}

	@Override
	public void setInvertedColors(boolean invert) {
		fCtlText.setInvertedColors(invert);
		fInverted = invert;
	}

	@Override
	public RGB getReportedColor(TerminalColor color) {
		Color shown = fColors.get(color.convertColor(fInverted, false));
		return shown != null ? shown.getRGB() : null;
	}

	@Override
	public boolean isInvertedColors() {
		return fCtlText.isInvertedColors();
	}

	@Override
	public final void setConnectOnEnterIfClosed(boolean on) {
		connectOnEnterIfClosed = on;
	}

	@Override
	public final boolean isConnectOnEnterIfClosed() {
		return connectOnEnterIfClosed;
	}

	@Override
	public void setVT100LineWrapping(boolean enable) {
		getTerminalText().setVT100LineWrapping(enable);
	}

	@Override
	public boolean isVT100LineWrapping() {
		return getTerminalText().isVT100LineWrapping();
	}

	@Override
	public void enableApplicationCursorKeys(boolean enable) {
		fApplicationCursorKeys = enable;
	}

	@Override
	public void enableMouseReporting(int mode) {
		fMouse.setMode(mode);
	}

	@Override
	public void enableSgrMouseEncoding(boolean enable) {
		fMouse.fSgr = enable;
	}

	/**
	 * One mode a program asked for, and what it has been told in it. A new mode is a
	 * new session: nothing told to the program that asked before carries over.
	 */
	private static final class MouseSession {
		/** 1000 (buttons), 1002 (and drags), 1003 (and every move), 0 for none */
		final int mode;
		/** the cell the pointer was last reported in */
		int line = -1, column = -1;
		/** lines the wheel moved that make no whole notch yet, up positive */
		int wheelLines;

		MouseSession(int mode) {
			this.mode = mode;
		}
	}

	/**
	 * Presses, releases, moves and the wheel, told to a program that asked for them
	 * the way a terminal has always told it, so that a program drawing its own screen
	 * can be clicked on and scrolled. Whether a gesture is the program's at all is the
	 * canvas's to decide; this only tells it.
	 */
	private class MouseReporter implements TextCanvas.IMouseHandler {
		// set by the reader job, read by the display thread, which alone changes the session
		private volatile MouseSession fSession = new MouseSession(0);
		volatile boolean fSgr;

		void setMode(int mode) {
			fSession = new MouseSession(mode);
			// the last click told belongs to the program that asked then
			if (fCtlText != null) {
				fDisplay.asyncExec(() -> {
					if (!fCtlText.isDisposed()) {
						fCtlText.forgetProgramClick();
					}
				});
			}
		}

		@Override
		public boolean button(int button, int modifiers, Point cell, boolean pressed) {
			MouseSession session = fSession;
			if (session.mode == 0 || button < 1 || button > 3 || !isConnected()) {
				return false;
			}
			Point at = onScreen(cell);
			if (at == null) {
				if (pressed) {
					return false; // over the history, which the program knows nothing of
				}
				// a release is reported wherever it happens: its press was
				at = new Point(Math.max(1, Math.min(cell.x + 1, fPollingTextCanvasModel.getTerminalText().getWidth())), 1);
			}
			send(button - 1 + modifiers, at, pressed);
			// the program now knows the pointer is here: a drag after this press, or
			// after one that ended elsewhere, is reported from here on
			session.line = at.y;
			session.column = at.x;
			if (pressed) {
				// the press takes the terminal's selection away (the canvas clears it once
				// this returns): the view's copy must know, after that
				fDisplay.asyncExec(fTerminalListener::setTerminalSelectionChanged);
			}
			return true;
		}

		@Override
		public boolean moved(int button, int modifiers, Point cell) {
			MouseSession session = fSession;
			// 1002 is only interested while a button is held, 1003 in every move.
			if (session.mode < 1002 || (session.mode == 1002 && button == 0) || !isConnected()) {
				return false;
			}
			Point at = onScreen(cell);
			if (at == null) {
				return false;
			}
			if (at.y == session.line && at.x == session.column) {
				return true; // still the same cell, and a cell is all the program is told
			}
			session.line = at.y;
			session.column = at.x;
			send((button == 0 ? 3 : button - 1) + 32 + modifiers, at, true);
			return true;
		}

		/**
		 * A wheel notch is reported as a press of button 64 or 65, never released.
		 * SWT counts lines; a notch is three of them, however the events split them,
		 * and what is left over counts toward the next one in the same direction.
		 */
		@Override
		public boolean wheel(int lines, int modifiers, Point cell) {
			MouseSession session = fSession;
			if (session.mode == 0 || lines == 0 || !isConnected()) {
				return false;
			}
			Point at = onScreen(cell);
			if (at == null) {
				return false; // over the history: the view scrolls
			}
			if (Integer.signum(lines) != Integer.signum(session.wheelLines)) {
				session.wheelLines = 0;
			}
			session.wheelLines += lines;
			int notches = Math.abs(session.wheelLines) / 3;
			session.wheelLines %= 3;
			for (int i = 0; i < notches; i++) {
				send((lines > 0 ? 64 : 65) + modifiers, at, true);
			}
			return true; // the program's, told once the lines make a notch
		}

		private void send(int button, Point at, boolean pressed) {
			sendBytes(mouseReportBytes(mouseReport(fSgr, button, at.y, at.x, pressed)));
		}
	}

	/**
	 * @return where a cell of the text is on the screen a program sees, as column and
	 *         line counted from one; null for a line of the history above it, which the
	 *         user scrolled back to and the program knows nothing of. Below the last line
	 *         (the strip under it) is the last line.
	 */
	private Point onScreen(Point cell) {
		// the height of what the canvas shows, which the cell is from, not of the text the
		// reader is writing ahead of it
		ITerminalTextDataReadOnly shown = fPollingTextCanvasModel.getTerminalText();
		return onScreen(cell, shown.getHeight(), fTerminalText.getLines(), shown.getWidth());
	}

	/**
	 * Where a cell of the text is on the screen a program sees, as in {@link #onScreen(Point)}.
	 *
	 * @param height      the lines of the text, history included
	 * @param screenLines the lines of the screen, the last of the text
	 * @param width       the columns of the screen
	 */
	public static Point onScreen(Point cell, int height, int screenLines, int width) {
		int line = cell.y - (height - screenLines) + 1;
		if (line < 1) {
			return null;
		}
		return new Point(Math.max(1, Math.min(cell.x + 1, width)), Math.min(line, screenLines));
	}

	public static String mouseReport(boolean sgr, int button, int line, int column, boolean pressed) {
		if (sgr) {
			return "\u001b[<" + button + ';' + column + ';' + line + (pressed ? 'M' : 'm'); //$NON-NLS-1$
		}
		// The older spelling has no way to say which button came up, so a release is
		// reported as button 3, meaning "some button", with the keys held as in a press.
		return "\u001b[M" + (char) (32 + (pressed ? button : button | 3)) + legacyPosition(column) //$NON-NLS-1$
				+ legacyPosition(line);
	}

	/**
	 * A column or line in one byte, which has no room past 223: as xterm, anything
	 * further is sent as a zero byte, so that a drag past it still ends in a release.
	 */
	private static char legacyPosition(int value) {
		return value > 223 ? 0 : (char) (32 + value);
	}

	/**
	 * A report is bytes, not text: the older spelling puts a column or line past 95
	 * in one byte of 128 or more, which the terminal's encoding (UTF-8, say) would
	 * turn into two. The SGR spelling is ASCII, the same either way.
	 *
	 * @param report a report as {@link #mouseReport(boolean, int, int, int, boolean)} spells it
	 * @return the bytes the program is sent
	 */
	public static byte[] mouseReportBytes(String report) {
		return report.getBytes(StandardCharsets.ISO_8859_1);
	}

	@Override
	public void addMouseListener(ITerminalMouseListener listener) {
		getCtlText().addTerminalMouseListener(listener);
	}

	@Override
	public void removeMouseListener(ITerminalMouseListener listener) {
		getCtlText().removeTerminalMouseListener(listener);
	}

	@Override
	public String getHoverSelection() {
		return fCtlText.getHoverSelection();
	}

	/** @return whether the cursor is drawn when on, not hidden by the program (DECTCEM) */
	public boolean isCursorShown() {
		return !fPollingTextCanvasModel.isCursorHidden();
	}

	@Override
	public void showCursor(boolean show) {
		synchronized (fCursorLock) {
			fCursorHidden = !show;
			if (fPollingTextCanvasModel != null) {
				fPollingTextCanvasModel.setCursorHidden(!show);
			}
		}
	}

	@Override
	public void enableSynchronizedOutput(boolean redrawing) {
		fRedrawHold.setRedrawing(redrawing);
	}

	@Override
	public void updateTerminalDimensions() {
		getTerminalText().adjustTerminalDimensions();
	}

}
