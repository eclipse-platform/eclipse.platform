/*******************************************************************************
 * Copyright (c) 2026 Lars Vogel and others.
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
package org.eclipse.team.tests.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import org.eclipse.compare.internal.MergeViewerContentProvider;
import org.eclipse.compare.unifieddiff.UnifiedDiffMode;
import org.eclipse.compare.unifieddiff.internal.HideAllDiffsRunnable;
import org.eclipse.compare.unifieddiff.internal.UnifiedDiffCodeMiningProvider;
import org.eclipse.compare.unifieddiff.internal.UnifiedDiffCodeMiningProvider.FoldedRegionCodeMining;
import org.eclipse.compare.unifieddiff.internal.UnifiedDiffCodeMiningProvider.UnifiedDiffFooterCodeMining;
import org.eclipse.compare.unifieddiff.internal.UnifiedDiffCodeMiningProvider.UnifiedDiffLineHeaderCodeMining;
import org.eclipse.compare.unifieddiff.internal.UnifiedDiffManager;
import org.eclipse.compare.unifieddiff.internal.UnifiedDiffManager.UnifiedDiff;
import org.eclipse.core.runtime.ILogListener;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.Platform;
import org.eclipse.jface.internal.text.codemining.CodeMiningLineHeaderAnnotation;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.Document;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IRegion;
import org.eclipse.jface.text.ITextPresentationListener;
import org.eclipse.jface.text.ITextViewer;
import org.eclipse.jface.text.Position;
import org.eclipse.jface.text.TextAttribute;
import org.eclipse.jface.text.TextPresentation;
import org.eclipse.jface.text.WhitespaceCharacterPainter;
import org.eclipse.jface.text.codemining.ICodeMining;
import org.eclipse.jface.text.codemining.ICodeMiningProvider;
import org.eclipse.jface.text.presentation.IPresentationReconciler;
import org.eclipse.jface.text.presentation.PresentationReconciler;
import org.eclipse.jface.text.rules.DefaultDamagerRepairer;
import org.eclipse.jface.text.rules.IRule;
import org.eclipse.jface.text.rules.IWordDetector;
import org.eclipse.jface.text.rules.RuleBasedScanner;
import org.eclipse.jface.text.rules.Token;
import org.eclipse.jface.text.rules.WordRule;
import org.eclipse.jface.text.source.Annotation;
import org.eclipse.jface.text.source.AnnotationModel;
import org.eclipse.jface.text.source.AnnotationPainter;
import org.eclipse.jface.text.source.IAnnotationModel;
import org.eclipse.jface.text.source.ISourceViewer;
import org.eclipse.jface.text.source.SourceViewerConfiguration;
import org.eclipse.jface.text.source.inlined.AbstractInlinedAnnotation;
import org.eclipse.jface.text.source.projection.ProjectionAnnotation;
import org.eclipse.jface.text.source.projection.ProjectionAnnotationModel;
import org.eclipse.jface.text.source.projection.ProjectionViewer;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyleRange;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.graphics.TextLayout;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.text.undo.DocumentUndoManagerRegistry;
import org.eclipse.ui.editors.text.EditorsUI;
import org.eclipse.ui.texteditor.AbstractTextEditor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests that the code minings of the unified diff describe the diffs and the
 * collapsed regions shown at the time they are computed, whatever the code
 * mining framework still has attached to the viewer from an earlier request.
 */
@SuppressWarnings("restriction")
public class UnifiedDiffCodeMiningProviderTest {

	private static final UnifiedDiffMode MODE = UnifiedDiffMode.OVERLAY_READ_ONLY_MODE;
	private static final int CONTEXT_LINES = 3;
	private static final int TIMEOUT_SECONDS = 10;
	private static final String SYNTAX_LEFT = "old replacement\ncommon a\ncommon b\nold deletion\ncommon c\ncommon d\nold final\n";
	private static final String SYNTAX_RIGHT = "new replacement extended\ncommon a\nnew addition\ncommon b\ncommon c\ncommon d\nnew final\n";

	private Display display;
	private Shell shell;
	private ProjectionViewer viewer;
	private IDocument document;
	private IAnnotationModel model;
	private UnifiedDiffCodeMiningProvider provider;
	private final List<CompletableFuture<List<? extends ICodeMining>>> pendingRequests = new ArrayList<>();

	@BeforeEach
	public void setUp() {
		display = Display.getDefault();
		assertNotNull(Display.getCurrent(), "the test drives the viewer from the UI thread");
		shell = new Shell(display);
		document = numberedLines(60);
		model = new AnnotationModel();
		viewer = new ProjectionViewer(shell, null, null, false, SWT.V_SCROLL);
		viewer.configure(syntaxColoringConfiguration());
		viewer.setDocument(document, model);
		viewer.enableProjection();
		DocumentUndoManagerRegistry.connect(document);
		provider = new UnifiedDiffCodeMiningProvider();
	}

	@AfterEach
	public void tearDown() {
		DocumentUndoManagerRegistry.disconnect(document);
		if (shell != null && !shell.isDisposed()) {
			shell.dispose();
		}
		waitForPendingWork();
	}

	/**
	 * Opening a diff on a viewer that already shows one clears the shown diffs in
	 * place and puts the new ones while the minings of the old ones are still
	 * attached. The framework's requests are asynchronous and each one cancels the
	 * one before it, so the provider can be asked at any point in between and must
	 * answer from the current diffs and folds, never from what it finds attached.
	 */
	@Test
	public void testMiningsFollowTheDiffsAndFoldsThroughAReopen() throws Exception {
		installCodeMinings(provider);
		assertTrue(open(withChangedLines(10, 45)).isOK());
		List<UnifiedDiff> first = UnifiedDiffManager.get(viewer);
		assertEquals(2, first.size(), "one diff per changed line");
		waitForAttachedMinings(first, allRegions().size());
		viewer.doOperation(ProjectionViewer.EXPAND_ALL);
		waitForPendingWork();
		assertThat(collapsedRegions()).as("everything is expanded again").isEmpty();
		assertThat(allRegions()).as("the regions are still there, ready to be hidden again").isNotEmpty();

		assertMinings(provide(), first);

		UnifiedDiffManager.foldUnchangedRegions(viewer, document, first, MODE, CONTEXT_LINES);
		waitForPendingWork();
		assertThat(collapsedRegions()).as("the unchanged regions are collapsed").hasSize(3);
		assertMinings(provide(), first);

		// what a reopen does before the framework caught up: the old list is cleared
		// in place and a new one with the same diffs is put
		List<UnifiedDiff> second = diffsOnLines(10, 45);
		first.clear();
		UnifiedDiffManager.put(viewer, second);
		assertMinings(provide(), second);

		// a reopen showing fewer diffs than there are minings attached
		List<UnifiedDiff> third = diffsOnLines(45);
		second.clear();
		UnifiedDiffManager.put(viewer, third);
		assertMinings(provide(), third);

		// the framework caught up, then lost the mining of one diff again
		viewer.updateCodeMinings();
		waitForAttachedMinings(third, allRegions().size());
		List<UnifiedDiff> fourth = diffsOnLines(10, 45);
		third.clear();
		UnifiedDiffManager.put(viewer, fourth);
		viewer.updateCodeMinings();
		waitForAttachedMinings(fourth, allRegions().size());
		model.removeAnnotation(attachedMiningAnnotationOf(fourth.get(0)));
		assertMinings(provide(), fourth);
	}

	/**
	 * The expander stands for the lines a region hides, and those lie below the
	 * region's own first line, which stays visible as the fold's caption. Drawn
	 * above the caption it would claim the gap is before a line that is still
	 * there, so it belongs to the first line after the region.
	 */
	@Test
	public void testTheExpanderSitsInTheGapAndNotAboveTheCaption() throws Exception {
		installCodeMinings(provider);
		assertTrue(open(withChangedLines(10, 45)).isOK());
		List<Position> collapsed = collapsedRegions();
		assertThat(collapsed).as("the unchanged regions are collapsed").isNotEmpty();

		for (ICodeMining mining : provide()) {
			if (!(mining instanceof FoldedRegionCodeMining expander)) {
				continue;
			}
			assertTrue(expander.isExpander(), "every band of a collapsed region shows it rather than hides it");
			int anchor = expander.getPosition().getOffset();
			Position region = regionEndingBefore(collapsed, anchor);
			assertNotNull(region, "every expander belongs to a collapsed region, but none ends before " + anchor);
			int captionLine = document.getLineOfOffset(region.getOffset());
			int anchorLine = document.getLineOfOffset(anchor);
			assertTrue(anchorLine > captionLine,
					"the expander must be drawn below the caption line " + captionLine + ", not above it at line "
							+ anchorLine);
			assertEquals(document.getLineOfOffset(region.getOffset() + region.getLength() - 1) + 1, anchorLine,
					"the expander belongs to the first line after the region");
		}
	}

	/**
	 * A region the user expanded can be hidden again: its band stays where it was
	 * and turns into a collapsing one.
	 */
	@Test
	public void testAnExpandedRegionOffersToHideItselfAgain() throws Exception {
		installCodeMinings(provider);
		assertTrue(open(withChangedLines(10, 45)).isOK());
		assertThat(collapsedRegions()).as("the regions start collapsed").isNotEmpty();
		int regions = allRegions().size();

		viewer.doOperation(ProjectionViewer.EXPAND_ALL);
		waitForPendingWork();
		assertThat(collapsedRegions()).as("nothing is collapsed any more").isEmpty();

		List<FoldedRegionCodeMining> bands = new ArrayList<>();
		for (ICodeMining mining : provide()) {
			if (mining instanceof FoldedRegionCodeMining band) {
				bands.add(band);
			}
		}
		assertEquals(regions, bands.size(), "every expanded region keeps a band to hide it again");
		for (FoldedRegionCodeMining band : bands) {
			assertFalse(band.isExpander(), "an expanded region's band hides it rather than showing it");
			assertThat(band.getLabel()).as("the label offers to hide the lines").contains("Hide");
			int anchorLine = document.getLineOfOffset(band.getPosition().getOffset());
			Position region = regionEndingBefore(allRegions().stream().map(FoldRegion::position).toList(),
					band.getPosition().getOffset());
			assertNotNull(region, "the band of an expanded region belongs to a region ending before it");
			assertThat(anchorLine).as("the band sits below the block it would hide")
					.isGreaterThan(document.getLineOfOffset(region.getOffset()));
		}
	}

	/**
	 * Expanding a region must not move its band. The band is what the user just
	 * clicked, and the only two lines of a region that are visible in both states
	 * are its caption and the line after it, so a band that changes ends jumps by
	 * the whole height of the region; for the region at the start of the file that
	 * lands on the first line of the document.
	 */
	@Test
	public void testTogglingARegionLeavesItsBandWhereItWas() throws Exception {
		installCodeMinings(provider);
		assertTrue(open(withChangedLines(45)).isOK());
		assertThat(collapsedRegions()).as("the regions start collapsed").isNotEmpty();
		Map<Integer, Integer> collapsedAnchors = bandAnchorsByRegion();
		assertThat(collapsedAnchors).as("there is a band to follow").isNotEmpty();

		viewer.doOperation(ProjectionViewer.EXPAND_ALL);
		waitForPendingWork();
		assertThat(collapsedRegions()).as("nothing is collapsed any more").isEmpty();

		assertEquals(collapsedAnchors, bandAnchorsByRegion(), "every band stays on the line it was clicked on");
	}

	/**
	 * The line each region's band currently sits on, keyed by the region's own first
	 * line. A band can only be on one of the two lines of its region that are
	 * visible while it is collapsed, so both are accepted here and it is the
	 * comparison across a toggle that decides whether the band moved.
	 */
	private Map<Integer, Integer> bandAnchorsByRegion() throws Exception {
		Map<Integer, Integer> anchors = new LinkedHashMap<>();
		for (ICodeMining mining : provide()) {
			if (!(mining instanceof FoldedRegionCodeMining band)) {
				continue;
			}
			int anchorLine = document.getLineOfOffset(band.getPosition().getOffset());
			Integer captionLine = null;
			for (FoldRegion region : allRegions()) {
				Position position = region.position();
				int first = document.getLineOfOffset(position.getOffset());
				int last = document.getLineOfOffset(position.getOffset() + position.getLength() - 1);
				if (anchorLine == first || anchorLine == last + 1) {
					captionLine = Integer.valueOf(first);
				}
			}
			assertNotNull(captionLine, "the band on line " + anchorLine + " belongs to no region");
			anchors.put(captionLine, Integer.valueOf(anchorLine));
		}
		return anchors;
	}

	/** Hiding a region again puts it back the way the first open had it. */
	@Test
	public void testHidingAnExpandedRegionCollapsesItAgain() throws Exception {
		installCodeMinings(provider);
		assertTrue(open(withChangedLines(10, 45)).isOK());
		int collapsedAtFirst = collapsedRegions().size();
		assertThat(collapsedAtFirst).isPositive();

		viewer.doOperation(ProjectionViewer.EXPAND_ALL);
		waitForPendingWork();
		assertThat(collapsedRegions()).isEmpty();

		for (ICodeMining mining : provide()) {
			if (mining instanceof FoldedRegionCodeMining band) {
				band.getAction().accept(null);
			}
		}
		waitForPendingWork();

		assertEquals(collapsedAtFirst, collapsedRegions().size(), "every region is collapsed again");
	}

	/**
	 * A document ending in a line delimiter has an empty last line. It has neither
	 * a character nor a line delimiter to repaint, so an annotation there never
	 * reaches the drawing strategy and its band stays invisible. The region running
	 * to the end of the document therefore has to stop above the last line that
	 * carries content.
	 */
	@Test
	public void testTheBandOfTheLastRegionSitsOnALineThatCanBePainted() throws Exception {
		assertEquals(0, document.getLineLength(document.getNumberOfLines() - 1),
				"the document under test ends in a line delimiter");
		installCodeMinings(provider);
		assertTrue(open(withChangedLines(10)).isOK());
		assertThat(collapsedRegions()).as("the unchanged regions are collapsed").isNotEmpty();

		List<FoldedRegionCodeMining> bands = new ArrayList<>();
		for (ICodeMining mining : provide()) {
			if (mining instanceof FoldedRegionCodeMining band) {
				bands.add(band);
			}
		}
		assertEquals(allRegions().size(), bands.size(), "every region keeps its band");
		for (FoldedRegionCodeMining band : bands) {
			int anchor = band.getPosition().getOffset();
			assertTrue(anchor < document.getLength(),
					"a band anchored at the end of the document is never painted, but one sits at " + anchor);
			assertThat(document.getLineLength(document.getLineOfOffset(anchor)))
					.as("the band's line has something to repaint").isPositive();
		}
	}

	/** The collapsed region whose last line is the one before the given offset. */
	private Position regionEndingBefore(List<Position> collapsed, int anchor) throws BadLocationException {
		for (Position region : collapsed) {
			int lastLine = document.getLineOfOffset(region.getOffset() + region.getLength() - 1);
			if (document.getLineOffset(lastLine + 1) == anchor) {
				return region;
			}
		}
		return null;
	}

	/**
	 * The case seen in the IDE: an editor with another code mining provider that
	 * answers asynchronously, such as the Java editor. Each request the reopen
	 * issues cancels the one before it, so the request that would have dropped the
	 * old minings never renders, and the framework keeps believing they are
	 * attached. The rebuilt minings must still all reach the editor.
	 */
	@Test
	public void testReopeningNextToAnAsynchronousProviderKeepsEveryMining() throws Exception {
		installCodeMinings(provider, new PendingProvider());
		String changed = withChangedLines(10, 45);

		assertTrue(open(changed).isOK());
		answerPendingRequests();
		List<UnifiedDiff> diffs = UnifiedDiffManager.get(viewer);
		assertEquals(2, diffs.size(), "one diff per changed line");
		assertThat(collapsedRegions()).as("the unchanged regions are collapsed").hasSize(3);
		waitForAttachedMinings(diffs, allRegions().size());

		assertTrue(open(changed).isOK());
		answerPendingRequests();
		diffs = UnifiedDiffManager.get(viewer);
		assertEquals(2, diffs.size(), "one diff per changed line");
		assertThat(collapsedRegions()).as("the unchanged regions are collapsed again").hasSize(3);
		waitForAttachedMinings(diffs, allRegions().size());
	}

	/**
	 * When the document does not end with a newline, the diff at the end cannot
	 * anchor a line-header mining (there is no following line to indent). A footer
	 * mining must be created instead.
	 */
	@Test
	public void testFooterMiningIsCreatedWhenDocumentHasNoTrailingNewline() throws Exception {
		switchToDocument(new Document("line 0\nline 1 changed"));

		IStatus status = UnifiedDiffManager.open(viewer, document, model, null, "line 0\nline 1\n", MODE, null, null,
				null, null, MergeViewerContentProvider.LEFT_CONTRIBUTOR,
				MergeViewerContentProvider.RIGHT_CONTRIBUTOR, true, CONTEXT_LINES);
		assertTrue(status.isOK(), "open() should succeed: " + status);

		List<ICodeMining> minings = provide();
		List<UnifiedDiffFooterCodeMining> footers = new ArrayList<>();
		for (ICodeMining mining : minings) {
			if (mining instanceof UnifiedDiffFooterCodeMining footer) {
				footers.add(footer);
			}
		}
		assertThat(footers).as("a footer mining is used for the diff at the end of a document without trailing newline")
				.isNotEmpty();
	}

	/** A mining omits only the edge directly adjoining its painted annotation. */
	@Test
	public void testMiningAndAnnotationShareSingleBorder() throws Exception {
		String label = "mining";
		IDocument rightDocument = new Document(label);
		List<UnifiedDiff> container = new ArrayList<>();
		UnifiedDiff overlayReplacement = new UnifiedDiff(document, 0, 1, "x", rightDocument, 0, label.length(), label,
				container, MODE);
		UnifiedDiff replaceReplacement = new UnifiedDiff(document, 0, 1, label, rightDocument, 0, 1, "x", container,
				UnifiedDiffMode.REPLACE_MODE);
		UnifiedDiff overlayInsertion = new UnifiedDiff(document, 0, 0, "", rightDocument, 0, label.length(), label,
				container, MODE);
		container.addAll(List.of(overlayReplacement, replaceReplacement, overlayInsertion));

		Color deletionColor = new Color(display, 11, 22, 33);
		Color detailedDiffColor = new Color(display, 44, 55, 66);
		Color borderColor = new Color(display, 77, 88, 99);
		UnifiedDiffLineHeaderCodeMining overlayHeader = new UnifiedDiffLineHeaderCodeMining(new Position(0, 1),
				provider, overlayReplacement, 4, deletionColor, detailedDiffColor, borderColor, viewer);
		UnifiedDiffLineHeaderCodeMining replaceHeader = new UnifiedDiffLineHeaderCodeMining(new Position(0, 1),
				provider, replaceReplacement, 4, deletionColor, detailedDiffColor, borderColor, viewer);
		UnifiedDiffLineHeaderCodeMining insertionHeader = new UnifiedDiffLineHeaderCodeMining(new Position(0, 1),
				provider, overlayInsertion, 4, deletionColor, detailedDiffColor, borderColor, viewer);
		viewer.getTextWidget().setSize(400, 300);
		Image image = new Image(display, 400, 300);
		GC gc = new GC(image);
		try {
			Point overlayExtent = overlayHeader.draw(gc, viewer.getTextWidget(), null, 0, 0);
			int replaceY = overlayExtent.y + 10;
			Point replaceExtent = replaceHeader.draw(gc, viewer.getTextWidget(), null, 0, replaceY);
			int insertionY = replaceY + replaceExtent.y + 10;
			Point insertionExtent = insertionHeader.draw(gc, viewer.getTextWidget(), null, 0, insertionY);
			int zoom = display.getPrimaryMonitor().getZoom();
			ImageData data = image.getImageData(zoom);
			int pixelX = 300 * zoom / 100;

			assertPixelColor(data, pixelX, 0, deletionColor.getRGB(), "overlay mining omits its top border");
			assertPixelColor(data, pixelX, (overlayExtent.y - 1) * zoom / 100, borderColor.getRGB(),
					"overlay outer bottom edge");
			assertPixelColor(data, pixelX, replaceY * zoom / 100, borderColor.getRGB(), "replace outer top edge");
			assertPixelColor(data, pixelX, (replaceY + replaceExtent.y - 1) * zoom / 100, deletionColor.getRGB(),
					"replace mining omits its bottom border");
			assertPixelColor(data, pixelX, insertionY * zoom / 100, borderColor.getRGB(),
					"standalone insertion top edge");
			assertPixelColor(data, pixelX, (insertionY + insertionExtent.y - 1) * zoom / 100, borderColor.getRGB(),
					"standalone insertion bottom edge");
		} finally {
			gc.dispose();
			image.dispose();
			overlayHeader.dispose();
			replaceHeader.dispose();
			insertionHeader.dispose();
			deletionColor.dispose();
			detailedDiffColor.dispose();
			borderColor.dispose();
		}
	}

	private static void assertPixelColor(ImageData data, int x, int y, RGB expected, String description) {
		String context = description + ": pixel=(" + x + ", " + y + "), image=" + data.width + "x" + data.height;
		assertTrue(x >= 0 && x < data.width && y >= 0 && y < data.height,
				context + ": sample must be inside the image");
		RGB actual = data.palette.getRGB(data.getPixel(x, y));
		assertTrue(Math.abs(actual.red - expected.red) <= 2 && Math.abs(actual.green - expected.green) <= 2
				&& Math.abs(actual.blue - expected.blue) <= 2,
				context + ": expected " + expected + " with RGB tolerance ±2 but was " + actual);
	}

	/**
	 * The temporary document handed to the editor's presentation reconciler must
	 * contain the replacements of earlier hunks. Parsers can otherwise reach a
	 * later mining in the wrong grammar state and mark valid identifiers as errors.
	 */
	@Test
	public void testSyntaxColoringAppliesPreviousDiffsInReplaceMode() throws Exception {
		assertSyntaxColoringAppliesPreviousDiffs(UnifiedDiffMode.REPLACE_MODE);
	}

	@Test
	public void testSyntaxColoringAppliesPreviousDiffsInOverlayMode() throws Exception {
		assertSyntaxColoringAppliesPreviousDiffs(UnifiedDiffMode.OVERLAY_MODE);
	}

	@Test
	public void testSyntaxColoringAppliesPreviousDiffsInReadOnlyOverlayMode() throws Exception {
		assertSyntaxColoringAppliesPreviousDiffs(UnifiedDiffMode.OVERLAY_READ_ONLY_MODE);
	}

	@Test
	public void testSyntaxColoringAppliesPreviousDiffsInRevertMode() throws Exception {
		assertSyntaxColoringAppliesPreviousDiffs(UnifiedDiffMode.REVERT_MODE);
	}

	private void assertSyntaxColoringAppliesPreviousDiffs(UnifiedDiffMode mode) throws Exception {
		List<String> scannedDocuments = new ArrayList<>();
		viewer.unconfigure();
		viewer.configure(syntaxColoringConfiguration(scannedDocuments));
		switchToDocument(new Document(SYNTAX_LEFT));

		assertTrue(open(SYNTAX_RIGHT, mode).isOK());
		List<UnifiedDiff> diffs = UnifiedDiffManager.get(viewer);
		assertThat(diffs).as("replacement, addition, deletion, and final replacement in " + mode).hasSize(4);
		List<String> leftSides = diffs.stream().map(diff -> diff.leftStr).toList();
		assertThat(leftSides)
				.containsExactly("old replacement\n", "", "old deletion\n", "old final\n");
		List<Boolean> miningSides = diffs.stream().map(UnifiedDiffCodeMiningProvider::needsCodeMining).toList();
		if (UnifiedDiffMode.REPLACE_MODE.equals(mode)) {
			assertThat(miningSides).as("left-side content displayed in replace mode")
					.containsExactly(true, false, true, true);
		} else {
			assertThat(miningSides).as("right-side content displayed in " + mode)
					.containsExactly(true, true, false, true);
		}

		UnifiedDiff finalDiff = diffs.get(3);
		UnifiedDiffLineHeaderCodeMining finalMining = lineHeaderMiningFor(finalDiff);
		draw(finalMining, scannedDocuments);

		String expectedDocument = UnifiedDiffMode.REPLACE_MODE.equals(mode) ? SYNTAX_LEFT : SYNTAX_RIGHT;
		assertThat(scannedDocuments).as("documents passed to syntax coloring in " + mode)
				.contains(expectedDocument.substring(0, expectedDocument.length() - 1));
	}

	@Test
	public void testSyntaxColoringUsesLiveOffsetsAfterApplyingEarlierOverlayDiff() throws Exception {
		List<String> scannedDocuments = new ArrayList<>();
		viewer.unconfigure();
		viewer.configure(syntaxColoringConfiguration(scannedDocuments));
		switchToDocument(new Document(SYNTAX_LEFT));
		assertTrue(open(SYNTAX_RIGHT, UnifiedDiffMode.OVERLAY_MODE).isOK());

		List<UnifiedDiff> diffs = UnifiedDiffManager.get(viewer);
		UnifiedDiffLineHeaderCodeMining finalMining = lineHeaderMiningFor(diffs.get(3));
		UnifiedDiff applied = diffs.remove(0);
		document.replace(0, applied.leftStr.length(), "new replacement extended\n");

		draw(finalMining, scannedDocuments);
		assertThat(scannedDocuments).contains(SYNTAX_RIGHT.substring(0, SYNTAX_RIGHT.length() - 1));
	}

	@Test
	public void testSyntaxColoringUsesLiveOffsetsAfterUndoingEarlierReplaceDiff() throws Exception {
		List<String> scannedDocuments = new ArrayList<>();
		viewer.unconfigure();
		viewer.configure(syntaxColoringConfiguration(scannedDocuments));
		switchToDocument(new Document(SYNTAX_LEFT));
		assertTrue(open(SYNTAX_RIGHT, UnifiedDiffMode.REPLACE_MODE).isOK());

		List<UnifiedDiff> diffs = UnifiedDiffManager.get(viewer);
		UnifiedDiffLineHeaderCodeMining finalMining = lineHeaderMiningFor(diffs.get(3));
		UnifiedDiff undone = diffs.remove(0);
		document.replace(0, "new replacement extended\n".length(), undone.leftStr);

		draw(finalMining, scannedDocuments);
		assertThat(scannedDocuments).contains(SYNTAX_LEFT.substring(0, SYNTAX_LEFT.length() - 1));
	}

	@Test
	public void testSyntaxColoringFallsBackWhenMiningOutlivesItsDiff() throws Exception {
		List<String> scannedDocuments = new ArrayList<>();
		viewer.unconfigure();
		viewer.configure(syntaxColoringConfiguration(scannedDocuments));
		switchToDocument(new Document(SYNTAX_LEFT));
		assertTrue(open(SYNTAX_RIGHT, UnifiedDiffMode.OVERLAY_MODE).isOK());

		List<UnifiedDiff> diffs = UnifiedDiffManager.get(viewer);
		UnifiedDiff addition = diffs.get(1);
		UnifiedDiffLineHeaderCodeMining staleMining = lineHeaderMiningFor(addition);
		diffs.remove(addition);

		draw(staleMining, scannedDocuments);
		assertThat(scannedDocuments).contains("old replacement\ncommon a\nnew addition");
	}

	@Test
	public void testSyntaxColoringScansAnnotationModelOnce() throws Exception {
		List<String> scannedDocuments = new ArrayList<>();
		viewer.unconfigure();
		viewer.configure(syntaxColoringConfiguration(scannedDocuments));
		CountingAnnotationModel countingModel = new CountingAnnotationModel();
		switchToDocument(new Document(SYNTAX_LEFT), countingModel);
		assertTrue(open(SYNTAX_RIGHT, UnifiedDiffMode.OVERLAY_MODE).isOK());

		List<UnifiedDiff> diffs = UnifiedDiffManager.get(viewer);
		UnifiedDiffLineHeaderCodeMining finalMining = lineHeaderMiningFor(diffs.get(3));
		countingModel.resetIteratorCalls();

		draw(finalMining, scannedDocuments);
		assertEquals(1, countingModel.getIteratorCalls(),
				"syntax coloring must collect all live diff positions in one annotation-model pass");
	}

	private UnifiedDiffLineHeaderCodeMining lineHeaderMiningFor(UnifiedDiff diff) throws Exception {
		for (ICodeMining mining : provide()) {
			if (mining instanceof UnifiedDiffLineHeaderCodeMining lineHeader
					&& lineHeader.getUnifiedDiff() == diff) {
				return lineHeader;
			}
		}
		return fail("no line-header mining for diff at " + diff.leftStart);
	}

	private void draw(UnifiedDiffLineHeaderCodeMining mining, List<String> scannedDocuments) {
		scannedDocuments.clear();
		Image image = new Image(display, 400, 100);
		GC gc = new GC(image);
		try {
			mining.draw(gc, viewer.getTextWidget(), null, 0, 0);
		} finally {
			gc.dispose();
			image.dispose();
		}
	}

	@Test
	public void testFooterMiningDisposalDuringPlainDrawingDoesNotLoseHeight() throws Exception {
		assertFooterDisposalDuringDrawing(false);
	}

	@Test
	public void testFooterMiningDisposalDuringStyledDrawingDoesNotLoseHeight() throws Exception {
		assertFooterDisposalDuringDrawing(true);
	}

	private void assertFooterDisposalDuringDrawing(boolean styled) throws Exception {
		switchToDocument(new Document("line 0\nx"));
		assertTrue(open("line 0\nchanged\n", MODE).isOK());
		UnifiedDiffFooterCodeMining footer = footerMining();
		UnifiedDiffFooterCodeMining[] painting = new UnifiedDiffFooterCodeMining[1];
		Rectangle[] measuredRectangle = new Rectangle[1];
		ProjectionViewer paintingViewer = new ProjectionViewer(shell, null, null, false, SWT.V_SCROLL) {
			@Override
			public List<StyleRange> computeStyleRanges(IDocument syntaxDocument, IRegion region) {
				// Invalidate the cache after draw measured its size, before it draws the border.
				measuredRectangle[0] = painting[0].getLastRectangle();
				painting[0].dispose();
				return styled ? new ArrayList<>(List.of(new StyleRange(region.getOffset(), region.getLength(),
						display.getSystemColor(SWT.COLOR_DARK_BLUE), null))) : new ArrayList<>();
			}
		};
		paintingViewer.setDocument(document);
		paintingViewer.getTextWidget().setSize(400, 100);
		Color deletionColor = new Color(display, 11, 22, 33);
		Color detailedDiffColor = new Color(display, 44, 55, 66);
		Color borderColor = new Color(display, 77, 88, 99);
		painting[0] = new UnifiedDiffFooterCodeMining(document, provider, footer.getUnifiedDiff(), 4,
				deletionColor, detailedDiffColor, borderColor, paintingViewer);
		Rectangle bounds = paintingViewer.getTextWidget().getBounds();
		Image image = new Image(display, bounds.width, bounds.height);
		GC gc = new GC(image);
		try {
			Color canvasColor = display.getSystemColor(SWT.COLOR_WHITE);
			gc.setBackground(canvasColor);
			gc.fillRectangle(image.getBounds());
			Point size = painting[0].draw(gc, paintingViewer.getTextWidget(), null, 0, 0);
			int zoom = display.getPrimaryMonitor().getZoom();
			ImageData data = image.getImageData(zoom);
			String context = "footer disposal during " + (styled ? "styled" : "plain") + " drawing: widget="
					+ bounds + ", client=" + paintingViewer.getTextWidget().getClientArea() + ", measured="
					+ measuredRectangle[0] + ", returned=" + size + ", zoom=" + zoom + "%, native image="
					+ data.width + "x" + data.height + ", display DPI=" + display.getDPI();
			assertNotNull(measuredRectangle[0], context + ": must measure before the syntax-coloring callback");
			assertTrue(size.y > 1 && size.y < bounds.height,
					context + ": image must contain the band interior, border and following row");
			assertEquals(new Point(measuredRectangle[0].width, measuredRectangle[0].height), size,
					context + ": must retain measured extent after cache invalidation");
			assertNull(painting[0].getLastRectangle(), context + ": disposal must clear the cached rectangle");
			assertNull(footerRenderCache(painting[0]), context + ": disposal must not publish a render cache");
			assertTrue(size.x >= 0 && size.x < bounds.width - 2,
					context + ": samples must be beyond the label and before the right edge");
			int sampleX = size.x + (bounds.width - size.x) / 2;
			assertColorInLogicalPixel(data, zoom, sampleX, 0, deletionColor.getRGB(),
					context + ": overlay must omit the shared top border");
			assertColorInLogicalPixel(data, zoom, sampleX, size.y - 2, deletionColor.getRGB(),
					context + ": band interior immediately above the bottom border");
			assertColorInLogicalPixel(data, zoom, sampleX, size.y - 1, borderColor.getRGB(),
					context + ": bottom border must still be painted after disposal at the measured height");
			assertColorInLogicalPixel(data, zoom, sampleX, size.y, canvasColor.getRGB(),
					context + ": drawing must not extend below the measured band");
		} finally {
			gc.dispose();
			image.dispose();
			painting[0].dispose();
			paintingViewer.getTextWidget().dispose();
			deletionColor.dispose();
			detailedDiffColor.dispose();
			borderColor.dispose();
		}
	}

	private static void assertColorInLogicalPixel(ImageData data, int zoom, int logicalX, int logicalY, RGB expected,
			String description) {
		int left = (int) Math.floor(logicalX * zoom / 100.0);
		int top = (int) Math.floor(logicalY * zoom / 100.0);
		int right = (int) Math.ceil((logicalX + 1) * zoom / 100.0);
		int bottom = (int) Math.ceil((logicalY + 1) * zoom / 100.0);
		String context = description + ": logical pixel=(" + logicalX + ", " + logicalY + "), zoom=" + zoom
				+ "%, image=" + data.width + "x" + data.height + ", native sample=[" + left + ", "
				+ top + " .. " + right + ", " + bottom + "), expected=" + expected + ", RGB tolerance=±2";
		assertTrue(left >= 0 && top >= 0 && right <= data.width && bottom <= data.height
				&& left < right && top < bottom, context + ": sample must be inside the image");
		boolean matched = false;
		StringBuilder samples = new StringBuilder();
		for (int pixelY = top; pixelY < bottom; pixelY++) {
			for (int pixelX = left; pixelX < right; pixelX++) {
				RGB actual = data.palette.getRGB(data.getPixel(pixelX, pixelY));
				samples.append(" (").append(pixelX).append(", ").append(pixelY).append(")=").append(actual);
				matched |= Math.abs(actual.red - expected.red) <= 2 && Math.abs(actual.green - expected.green) <= 2
						&& Math.abs(actual.blue - expected.blue) <= 2;
			}
		}
		if (!matched) {
			int margin = Math.max(1, (int) Math.ceil(zoom / 100.0));
			for (int pixelY = Math.max(0, top - margin); pixelY < Math.min(data.height, bottom + margin); pixelY++) {
				if (pixelY < top || pixelY >= bottom) {
					RGB actual = data.palette.getRGB(data.getPixel(left, pixelY));
					samples.append(" adjacent (").append(left).append(", ").append(pixelY).append(")=").append(actual);
				}
			}
		}
		assertTrue(matched, context + ": no matching native pixel; actual samples and adjacent rows:" + samples);
	}

	/**
	 * A word-level footer highlight following bold text must start after the bold
	 * text, not where the base font would put it. Inspects the pixels
	 * {@link UnifiedDiffFooterCodeMining#draw(GC, org.eclipse.swt.custom.StyledText, Color, int, int)}
	 * paints.
	 */
	@Test
	public void testFooterMiningDetailedDiffUsesStyledTextPosition() throws Exception {
		// several bold keywords, so the bold/regular difference clearly exceeds a space
		String keywords = "public public public public public public public public";
		switchToDocument(new Document("line 0\n" + keywords));

		IStatus status = UnifiedDiffManager.open(viewer, document, model, null, "line 0\n" + keywords + " changed\n",
				MODE, null, null, null, null, MergeViewerContentProvider.LEFT_CONTRIBUTOR,
				MergeViewerContentProvider.RIGHT_CONTRIBUTOR, true, CONTEXT_LINES);
		assertTrue(status.isOK(), "open() should succeed: " + status);

		List<ICodeMining> minings = provide();
		UnifiedDiffFooterCodeMining footer = null;
		for (ICodeMining mining : minings) {
			if (mining instanceof UnifiedDiffFooterCodeMining f) {
				footer = f;
			}
		}
		assertNotNull(footer, "a footer mining must be present");

		Color deletionColor = new Color(display, 11, 22, 33);
		Color detailedDiffColor = new Color(display, 44, 55, 66);
		Color borderColor = new Color(display, 77, 88, 99);
		UnifiedDiffFooterCodeMining paintingFooter = new UnifiedDiffFooterCodeMining(document, provider,
				footer.getUnifiedDiff(), 4, deletionColor, detailedDiffColor, borderColor, viewer);
		Image image = new Image(display, 1200, 100);
		GC gc = new GC(image);
		Font boldFont = null;
		try {
			paintingFooter.draw(gc, viewer.getTextWidget(), null, 0, 0);

			Font baseFont = viewer.getTextWidget().getFont();
			FontData[] boldData = baseFont.getFontData();
			for (FontData fontData : boldData) {
				fontData.setStyle(SWT.BOLD);
			}
			boldFont = new Font(display, boldData);
			// stringExtent measures at the display zoom, getImageData() at 100%
			int zoom = display.getPrimaryMonitor().getZoom();
			gc.setFont(baseFont);
			int baseWidth = gc.stringExtent(keywords + " ").x * 100 / zoom;
			gc.setFont(boldFont);
			int boldWidth = gc.stringExtent(keywords).x * 100 / zoom;
			assumeTrue(boldWidth > baseWidth, "the viewer font renders bold no wider than regular, "
					+ "so this test cannot tell the two measurements apart");

			int firstDetailedColumn = firstColumnWith(image, detailedDiffColor);
			assertThat(firstDetailedColumn).as("draw() must paint the word-level detailed-diff background")
					.isGreaterThanOrEqualTo(0);
			assertThat(firstDetailedColumn)
					.as("the highlight must be positioned with the bold font, not the narrower base font")
					.isGreaterThan(baseWidth);
		} finally {
			gc.dispose();
			image.dispose();
			paintingFooter.dispose();
			if (boldFont != null) {
				boldFont.dispose();
			}
			deletionColor.dispose();
			detailedDiffColor.dispose();
			borderColor.dispose();
		}
	}

	/**
	 * A detailed diff spanning several lines must restart each line's word-level
	 * highlight at the line start instead of accumulating the width of the
	 * preceding lines, which would make the highlight cascade to the right.
	 */
	@Test
	public void testFooterMiningMultiLineDetailedDiffResetsPerLine() throws Exception {
		switchToDocument(new Document("line 0\nx"));

		String target = "line 0\nalpha alpha\nbravo bravo\ncarol carol\n";
		IStatus status = UnifiedDiffManager.open(viewer, document, model, null, target, MODE, null, null, null, null,
				MergeViewerContentProvider.LEFT_CONTRIBUTOR, MergeViewerContentProvider.RIGHT_CONTRIBUTOR, true,
				CONTEXT_LINES);
		assertTrue(status.isOK(), "open() should succeed: " + status);

		List<ICodeMining> minings = provide();
		UnifiedDiffFooterCodeMining footer = null;
		for (ICodeMining mining : minings) {
			if (mining instanceof UnifiedDiffFooterCodeMining f) {
				footer = f;
			}
		}
		assertNotNull(footer, "a footer mining must be present");

		Color deletionColor = new Color(display, 11, 22, 33);
		Color detailedDiffColor = new Color(display, 44, 55, 66);
		Color borderColor = new Color(display, 77, 88, 99);
		UnifiedDiffFooterCodeMining paintingFooter = new UnifiedDiffFooterCodeMining(document, provider,
				footer.getUnifiedDiff(), 4, deletionColor, detailedDiffColor, borderColor, viewer);
		Image image = new Image(display, 400, 200);
		GC gc = new GC(image);
		try {
			paintingFooter.draw(gc, viewer.getTextWidget(), null, 0, 0);

			int lineHeight = viewer.getTextWidget().getLineHeight();
			int lineSpacing = viewer.getTextWidget().getLineSpacing();
			// the line metrics are at the display zoom, so read the pixels at that zoom
			int zoom = display.getPrimaryMonitor().getZoom();
			ImageData data = image.getImageData(zoom);
			RGB detailedRgb = detailedDiffColor.getRGB();

			List<Integer> paintedLastColumns = new ArrayList<>();
			for (int lineIndex = 0; lineIndex < 8; lineIndex++) {
				int yTop = lineIndex * (lineHeight + lineSpacing);
				int lastColumn = lastColumnWithInBand(data, detailedRgb, yTop, yTop + lineHeight);
				if (lastColumn >= 0) {
					paintedLastColumns.add(lastColumn);
				}
			}
			assertThat(paintedLastColumns).as("the multi-line detailed-diff background must span several lines")
					.hasSizeGreaterThanOrEqualTo(2);
			// cascading would widen each line by about a full line width
			int min = paintedLastColumns.stream().mapToInt(Integer::intValue).min().getAsInt();
			int max = paintedLastColumns.stream().mapToInt(Integer::intValue).max().getAsInt();
			assertThat(max).as("later lines must not cascade to the right").isLessThanOrEqualTo(min * 2);
		} finally {
			gc.dispose();
			image.dispose();
			paintingFooter.dispose();
			deletionColor.dispose();
			detailedDiffColor.dispose();
			borderColor.dispose();
		}
	}

	@Test
	public void testFooterMiningRendersWhitespaceWithoutMovingDetailedDiff() throws Exception {
		switchToDocument(new Document("line 0\npublic public public"));
		IStatus status = UnifiedDiffManager.open(viewer, document, model, null,
				"line 0\npublic public public changed\n", MODE, null, null, null, null,
				MergeViewerContentProvider.LEFT_CONTRIBUTOR, MergeViewerContentProvider.RIGHT_CONTRIBUTOR, true,
				CONTEXT_LINES);
		assertTrue(status.isOK(), "open() should succeed: " + status);

		UnifiedDiffFooterCodeMining footer = footerMining();
		Color deletionColor = new Color(display, 255, 255, 255);
		Color detailedDiffColor = new Color(display, 44, 55, 66);
		UnifiedDiffFooterCodeMining paintingFooter = new UnifiedDiffFooterCodeMining(document, provider,
				footer.getUnifiedDiff(), 4, deletionColor, detailedDiffColor, null, viewer);
		Image withoutWhitespace = new Image(display, 500, 100);
		Image withWhitespace = new Image(display, 500, 100);
		IPreferenceStore store = EditorsUI.getPreferenceStore();
		boolean oldShowWhitespace = store.getBoolean(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS);
		boolean oldEnclosedSpaces = store.getBoolean(AbstractTextEditor.PREFERENCE_SHOW_ENCLOSED_SPACES);
		try {
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, false);
			draw(paintingFooter, withoutWhitespace);
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, true);
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_ENCLOSED_SPACES, true);
			draw(paintingFooter, withWhitespace);

			int withoutWhitespaceColumn = firstColumnWith(withoutWhitespace, detailedDiffColor);
			int withWhitespaceColumn = firstColumnWith(withWhitespace, detailedDiffColor);
			assertThat(withoutWhitespaceColumn).as("the detailed-diff background must be painted")
					.isGreaterThanOrEqualTo(0);
			assertEquals(withoutWhitespaceColumn, withWhitespaceColumn,
					"visible whitespace must not move the detailed-diff background");
			assertThat(differentPixels(withoutWhitespace, withWhitespace))
					.as("visible spaces must add pixels to the rendered mining").isGreaterThan(0);
		} finally {
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, oldShowWhitespace);
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_ENCLOSED_SPACES, oldEnclosedSpaces);
			withoutWhitespace.dispose();
			withWhitespace.dispose();
			paintingFooter.dispose();
			deletionColor.dispose();
			detailedDiffColor.dispose();
		}
	}

	@Test
	public void testHeaderMiningCachesWhitespaceWithoutMovingDetailedDiff() throws Exception {
		switchToDocument(new Document("line 0\npublic public public\nline 2\n"));
		IStatus status = UnifiedDiffManager.open(viewer, document, model, null,
				"line 0\npublic public public changed\nline 2\n", MODE, null, null, null, null,
				MergeViewerContentProvider.LEFT_CONTRIBUTOR, MergeViewerContentProvider.RIGHT_CONTRIBUTOR, true,
				CONTEXT_LINES);
		assertTrue(status.isOK(), "open() should succeed: " + status);

		UnifiedDiffLineHeaderCodeMining header = headerMining();
		Color deletionColor = new Color(display, 255, 255, 255);
		Color detailedDiffColor = new Color(display, 44, 55, 66);
		UnifiedDiffLineHeaderCodeMining paintingHeader = new UnifiedDiffLineHeaderCodeMining(header.getPosition(),
				provider, header.getUnifiedDiff(), 4, deletionColor, detailedDiffColor, null, viewer);
		Image withoutWhitespace = new Image(display, 500, 100);
		Image firstWhitespacePaint = new Image(display, 500, 100);
		Image cachedWhitespacePaint = new Image(display, 500, 100);
		IPreferenceStore store = EditorsUI.getPreferenceStore();
		boolean oldShowWhitespace = store.getBoolean(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS);
		boolean oldEnclosedSpaces = store.getBoolean(AbstractTextEditor.PREFERENCE_SHOW_ENCLOSED_SPACES);
		try {
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, false);
			draw(paintingHeader, withoutWhitespace);
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, true);
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_ENCLOSED_SPACES, true);
			draw(paintingHeader, firstWhitespacePaint);
			draw(paintingHeader, cachedWhitespacePaint);

			int withoutWhitespaceColumn = firstColumnWith(withoutWhitespace, detailedDiffColor);
			int withWhitespaceColumn = firstColumnWith(firstWhitespacePaint, detailedDiffColor);
			assertThat(withoutWhitespaceColumn).as("the detailed-diff background must be painted")
					.isGreaterThanOrEqualTo(0);
			assertEquals(withoutWhitespaceColumn, withWhitespaceColumn,
					"visible whitespace must not move the detailed-diff background");
			assertEquals(withWhitespaceColumn, firstColumnWith(cachedWhitespacePaint, detailedDiffColor),
					"the cached repaint must preserve the detailed-diff position");
		} finally {
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, oldShowWhitespace);
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_ENCLOSED_SPACES, oldEnclosedSpaces);
			withoutWhitespace.dispose();
			firstWhitespacePaint.dispose();
			cachedWhitespacePaint.dispose();
			paintingHeader.dispose();
			deletionColor.dispose();
			detailedDiffColor.dispose();
		}
	}

	@Test
	public void testFooterMiningRendersLineFeedCharacters() throws Exception {
		switchToDocument(new Document("line 0\nx"));
		IStatus status = UnifiedDiffManager.open(viewer, document, model, null, "line 0\nfirst\nsecond\n", MODE,
				null, null, null, null, MergeViewerContentProvider.LEFT_CONTRIBUTOR,
				MergeViewerContentProvider.RIGHT_CONTRIBUTOR, true, CONTEXT_LINES);
		assertTrue(status.isOK(), "open() should succeed: " + status);

		UnifiedDiffFooterCodeMining footer = footerMining();
		Color deletionColor = new Color(display, 255, 255, 255);
		Color detailedDiffColor = new Color(display, 44, 55, 66);
		UnifiedDiffFooterCodeMining paintingFooter = new UnifiedDiffFooterCodeMining(document, provider,
				footer.getUnifiedDiff(), 4, deletionColor, detailedDiffColor, null, viewer);
		Image withoutLineFeeds = new Image(display, 300, 100);
		Image withLineFeeds = new Image(display, 300, 100);
		IPreferenceStore store = EditorsUI.getPreferenceStore();
		boolean oldShowWhitespace = store.getBoolean(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS);
		boolean oldShowLineFeed = store.getBoolean(AbstractTextEditor.PREFERENCE_SHOW_LINE_FEED);
		try {
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, true);
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_LINE_FEED, false);
			draw(paintingFooter, withoutLineFeeds);
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_LINE_FEED, true);
			draw(paintingFooter, withLineFeeds);

			assertThat(differentPixels(withoutLineFeeds, withLineFeeds))
					.as("line-feed markers must add pixels to the rendered mining").isGreaterThan(0);
		} finally {
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, oldShowWhitespace);
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_LINE_FEED, oldShowLineFeed);
			withoutLineFeeds.dispose();
			withLineFeeds.dispose();
			paintingFooter.dispose();
			deletionColor.dispose();
			detailedDiffColor.dispose();
		}
	}

	/** A trailing empty added CRLF line remains visible in a footer mining. */
	@Test
	public void testFooterMiningRendersTrailingBlankLineDelimiters() throws Exception {
		switchToDocument(new Document("line 0\r\npublic class MyClass {")); //$NON-NLS-1$
		String source = "line 0\r\npublic class MyClass { \r\n\r\n"; //$NON-NLS-1$
		IStatus status = UnifiedDiffManager.open(viewer, document, model, null, source, MODE, null, null, null, null,
				MergeViewerContentProvider.LEFT_CONTRIBUTOR, MergeViewerContentProvider.RIGHT_CONTRIBUTOR, false,
				CONTEXT_LINES);
		assertTrue(status.isOK(), "open() should succeed: " + status); //$NON-NLS-1$

		UnifiedDiffFooterCodeMining footer = footerMining();
		assertThat(footer.getUnifiedDiff().detailedDiffs)
				.as("the word diff must retain the trailing-space and delimiter addition") //$NON-NLS-1$
				.isNotEmpty();
		Color deletionColor = new Color(display, 255, 255, 255);
		Color detailedDiffColor = new Color(display, 44, 55, 66);
		UnifiedDiffFooterCodeMining paintingFooter = new UnifiedDiffFooterCodeMining(document, provider,
				footer.getUnifiedDiff(), 4, deletionColor, detailedDiffColor, null, viewer);
		Image withoutLineDelimiters = new Image(display, 500, 100);
		Image withLineDelimiters = new Image(display, 500, 100);
		IPreferenceStore store = EditorsUI.getPreferenceStore();
		boolean oldShowWhitespace = store.getBoolean(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS);
		boolean oldShowCarriageReturn = store.getBoolean(AbstractTextEditor.PREFERENCE_SHOW_CARRIAGE_RETURN);
		boolean oldShowLineFeed = store.getBoolean(AbstractTextEditor.PREFERENCE_SHOW_LINE_FEED);
		try {
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, true);
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_CARRIAGE_RETURN, false);
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_LINE_FEED, false);
			draw(paintingFooter, withoutLineDelimiters);
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_CARRIAGE_RETURN, true);
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_LINE_FEED, true);
			draw(paintingFooter, withLineDelimiters);

			int renderedHeight = paintingFooter.getLastRectangle().height;
			int lineHeight = viewer.getTextWidget().getLineHeight();
			int secondLineTop = lineHeight + viewer.getTextWidget().getLineSpacing();
			int delimiterMarkerWidth;
			GC markerGc = new GC(withLineDelimiters);
			try {
				markerGc.setFont(viewer.getTextWidget().getFont());
				delimiterMarkerWidth = markerGc.stringExtent("¤¶").x; //$NON-NLS-1$
			} finally {
				markerGc.dispose();
			}
			assertThat(renderedHeight).as("the footer mining must retain the trailing blank line") //$NON-NLS-1$
					.isGreaterThan(lineHeight);
			int lastDetailedColumn = lastColumnWithInBand(withLineDelimiters.getImageData(),
					detailedDiffColor.getRGB(), secondLineTop, renderedHeight);
			assertThat(lastDetailedColumn)
					.as("the added blank line's darker background must cover its CRLF marker") //$NON-NLS-1$
					.isGreaterThanOrEqualTo(0).isLessThan(delimiterMarkerWidth + 2);
			assertThat(differentPixels(withoutLineDelimiters, withLineDelimiters, 0, lineHeight))
					.as("the added content line's CRLF marker must be rendered").isGreaterThan(0); //$NON-NLS-1$
			assertThat(differentPixels(withoutLineDelimiters, withLineDelimiters, secondLineTop, renderedHeight))
					.as("the added blank line's CRLF marker must be rendered").isGreaterThan(0); //$NON-NLS-1$
		} finally {
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, oldShowWhitespace);
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_CARRIAGE_RETURN, oldShowCarriageReturn);
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_LINE_FEED, oldShowLineFeed);
			withoutLineDelimiters.dispose();
			withLineDelimiters.dispose();
			paintingFooter.dispose();
			deletionColor.dispose();
			detailedDiffColor.dispose();
		}
	}

	/** A trailing empty removed CRLF line remains visible as its own mining row. */
	@Test
	public void testHeaderMiningRendersTrailingBlankLineDelimiters() throws Exception {
		switchToDocument(new Document("line 0\r\npublic class MyClass {\r\n\t\r\nline 4\r\n")); //$NON-NLS-1$
		String source = "line 0\r\npublic class MyClass2 { \r\n\r\nline 4\r\n"; //$NON-NLS-1$
		IStatus status = UnifiedDiffManager.open(viewer, document, model, null, source, UnifiedDiffMode.REVERT_MODE,
				null, null, null, null, MergeViewerContentProvider.LEFT_CONTRIBUTOR,
				MergeViewerContentProvider.RIGHT_CONTRIBUTOR, false, CONTEXT_LINES);
		assertTrue(status.isOK(), "open() should succeed: " + status); //$NON-NLS-1$
		List<UnifiedDiff> diffs = UnifiedDiffManager.get(viewer);
		viewer.updateCodeMinings();
		waitForAttachedMinings(diffs, allRegions().size());

		UnifiedDiffLineHeaderCodeMining header = headerMining();
		CodeMiningLineHeaderAnnotation annotation = assertInstanceOf(CodeMiningLineHeaderAnnotation.class,
				attachedMiningAnnotationOf(header.getUnifiedDiff()));
		assertThat(header.getUnifiedDiff().detailedDiffs)
				.as("the word diff must retain the whitespace-only tab/space replacement") //$NON-NLS-1$
				.hasSize(2).anyMatch(diff -> diff.leftStr.contains("\t")); //$NON-NLS-1$
		int tabOffset = document.get().indexOf('\t');
		assertTrue(hasAnnotationCovering(".detailedAddition", tabOffset), //$NON-NLS-1$
				"the current tab must have a detailed-diff annotation"); //$NON-NLS-1$
		Color deletionColor = new Color(display, 255, 255, 255);
		Color detailedDiffColor = new Color(display, 44, 55, 66);
		UnifiedDiffLineHeaderCodeMining paintingHeader = new UnifiedDiffLineHeaderCodeMining(header.getPosition(),
				provider, header.getUnifiedDiff(), 4, deletionColor, detailedDiffColor, null, viewer);
		Image withoutLineDelimiters = new Image(display, 500, 100);
		Image withLineDelimiters = new Image(display, 500, 100);
		IPreferenceStore store = EditorsUI.getPreferenceStore();
		boolean oldShowWhitespace = store.getBoolean(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS);
		boolean oldShowCarriageReturn = store.getBoolean(AbstractTextEditor.PREFERENCE_SHOW_CARRIAGE_RETURN);
		boolean oldShowLineFeed = store.getBoolean(AbstractTextEditor.PREFERENCE_SHOW_LINE_FEED);
		try {
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, true);
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_CARRIAGE_RETURN, false);
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_LINE_FEED, false);
			draw(paintingHeader, withoutLineDelimiters);
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_CARRIAGE_RETURN, true);
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_LINE_FEED, true);
			draw(paintingHeader, withLineDelimiters);

			int renderedHeight = paintingHeader.getLastRectangle().height;
			assertThat(renderedHeight).as("the deletion mining must retain the trailing blank line") //$NON-NLS-1$
					.isGreaterThan(viewer.getTextWidget().getLineHeight());
			assertEquals(renderedHeight, annotation.getHeight(),
					"the editor must reserve the full painted height so the current source line remains visible"); //$NON-NLS-1$
			assertThat(UnifiedDiffCodeMiningProvider.createDetailedDiffBackgroundRanges(header.getUnifiedDiff(), 4,
					detailedDiffColor)).as("the mining must retain the trailing-space detailed range").hasSize(2); //$NON-NLS-1$
			int lineHeight = viewer.getTextWidget().getLineHeight();
			int secondLineTop = lineHeight + viewer.getTextWidget().getLineSpacing();
			int delimiterMarkerWidth;
			GC markerGc = new GC(withLineDelimiters);
			try {
				markerGc.setFont(viewer.getTextWidget().getFont());
				delimiterMarkerWidth = markerGc.stringExtent("¤¶").x; //$NON-NLS-1$
			} finally {
				markerGc.dispose();
			}
			assertThat(colorRunsInBand(withLineDelimiters, detailedDiffColor, 0, lineHeight))
					.as("the class-name and trailing-space changes must both have darker backgrounds") //$NON-NLS-1$
					.isGreaterThanOrEqualTo(2);
			assertThat(lastColumnWithInBand(withLineDelimiters.getImageData(), detailedDiffColor.getRGB(),
					secondLineTop, renderedHeight))
					.as("the removed blank line's darker background must cover only its CRLF marker") //$NON-NLS-1$
					.isGreaterThanOrEqualTo(0).isLessThan(delimiterMarkerWidth + 2);
			assertThat(differentPixels(withoutLineDelimiters, withLineDelimiters, 0, lineHeight))
					.as("the removed content line's CRLF marker must be rendered").isGreaterThan(0); //$NON-NLS-1$
			assertThat(differentPixels(withoutLineDelimiters, withLineDelimiters, secondLineTop, renderedHeight))
					.as("the removed blank line's CRLF marker must be rendered").isGreaterThan(0); //$NON-NLS-1$
		} finally {
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, oldShowWhitespace);
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_CARRIAGE_RETURN, oldShowCarriageReturn);
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_LINE_FEED, oldShowLineFeed);
			withoutLineDelimiters.dispose();
			withLineDelimiters.dispose();
			paintingHeader.dispose();
			deletionColor.dispose();
			detailedDiffColor.dispose();
		}
	}

	@Test
	public void testTallerEmojiMiningReservesSpaceAboveNumberedSourceLines() throws Exception {
		String editorSource = numberedLines(50).get();
		String comparedSource = editorSource.replace("line 9\n", "new replacement\n")
				.replace("line 41\nline 42\nline 43\n", "new section\n" + "\t😀 new entry\n".repeat(25));
		switchToDocument(new Document(editorSource));
		Font font = emojiTestFont(9);
		viewer.getTextWidget().setFont(font);
		viewer.getTextWidget().setLineSpacing(3);
		viewer.getTextWidget().setSize(800, 1200);
		installCodeMinings(provider);
		Image image = new Image(display, 800, 1200);
		GC gc = new GC(image);
		try {
			assumeTrue(emojiLineHeight(font) > viewer.getTextWidget().getLineHeight(),
					"the available font must render emoji taller than the editor's base line height");
			assertTrue(open(comparedSource).isOK());
			List<UnifiedDiff> diffs = UnifiedDiffManager.get(viewer);
			assertThat(diffs).hasSize(2);
			waitForAttachedMinings(diffs, allRegions().size());
			UnifiedDiff lastDiff = diffs.get(1);
			CodeMiningLineHeaderAnnotation annotation = assertInstanceOf(CodeMiningLineHeaderAnnotation.class,
					attachedMiningAnnotationOf(lastDiff));
			List<ICodeMining> minings = provide();
			ICodeMining mining = minings.stream().filter(candidate -> candidate instanceof UnifiedDiffLineHeaderCodeMining header
					&& header.getUnifiedDiff() == lastDiff).findFirst().orElseThrow();
			int widgetOffset = viewer.modelOffset2WidgetOffset(mining.getPosition().offset);
			int reservedHeight = annotation.getHeight(gc);
			int sourceY = viewer.getTextWidget().getLocationAtOffset(widgetOffset).y;
			Point painted = mining.draw(gc, viewer.getTextWidget(), null, 0, sourceY - reservedHeight);
			assertThat(reservedHeight).as("the framework reserves taller rows for emoji")
					.isGreaterThan(26 * (viewer.getTextWidget().getLineHeight() + viewer.getTextWidget().getLineSpacing()));
			assertEquals(reservedHeight, painted.y, "the painted band stops above the numbered source line");
			assertEquals(reservedHeight, annotation.getHeight(), "layout without a GC reserves the same height");
			assertEquals(editorSource, document.get(), "rendering leaves the numbered source unchanged");
			minings.forEach(ICodeMining::dispose);
		} finally {
			gc.dispose();
			image.dispose();
			viewer.getTextWidget().setFont(null);
			font.dispose();
		}
	}

	@Test
	public void testEmojiHeaderHeightMatchesClickOverlay() throws Exception {
		assertEmojiMiningHeight(false, false, 3);
	}

	@Test
	public void testEmojiLayoutCacheRefreshesWhenFontOrLineSpacingChanges() throws Exception {
		switchToDocument(new Document("old replacement"));
		String label = "new replacement\n😀\nnew final";
		List<UnifiedDiff> container = new ArrayList<>();
		UnifiedDiff diff = new UnifiedDiff(document, 0, document.getLength(), document.get(), new Document(label),
				0, label.length(), label, container, MODE);
		container.add(diff);
		Color color = display.getSystemColor(SWT.COLOR_GREEN);
		Font small = emojiTestFont(9);
		Font large = emojiTestFont(14);
		List<ICodeMining> minings = List.of(
				new UnifiedDiffLineHeaderCodeMining(new Position(0, document.getLength()), provider, diff, 4,
						color, color, null, viewer),
				new UnifiedDiffFooterCodeMining(document, provider, diff, 4, color, color, null, viewer));
		Image image = new Image(display, 500, 300);
		GC gc = new GC(image);
		try {
			for (ICodeMining mining : minings) {
				viewer.getTextWidget().setFont(small);
				viewer.getTextWidget().setLineSpacing(0);
				String initial = mining.getLabel();
				Point initialExtent = mining.draw(gc, viewer.getTextWidget(), null, 0, 0);
				assertSame(initial, mining.getLabel(), "painting reuses the measured reservation label");
				assertSame(initial, CompletableFuture.supplyAsync(mining::getLabel).get(10, TimeUnit.SECONDS),
						"background callers use cached metrics without touching SWT");
				viewer.getTextWidget().setLineSpacing(3);
				String spaced = mining.getLabel();
				assertNotSame(initial, spaced, "line spacing invalidates reservation rounding");
				Point spacedExtent = mining.draw(gc, viewer.getTextWidget(), null, 0, 0);
				assertThat(spacedExtent.y).isGreaterThanOrEqualTo(initialExtent.y);
				assertSame(spaced, mining.getLabel());
				viewer.getTextWidget().setFont(large);
				String resized = mining.getLabel();
				assertNotSame(spaced, resized, "font changes invalidate glyph metrics");
				Point resizedExtent = mining.draw(gc, viewer.getTextWidget(), null, 0, 0);
				assertThat(resizedExtent.y).isGreaterThanOrEqualTo(spacedExtent.y);
				assertSame(resized, mining.getLabel());
				mining.dispose();
				assertSame(resized, mining.getLabel(), "disposed minings do not allocate new layout resources");
			}
		} finally {
			minings.forEach(ICodeMining::dispose);
			gc.dispose();
			image.dispose();
			viewer.getTextWidget().setFont(null);
			small.dispose();
			large.dispose();
		}
	}

	@Test
	public void testEmojiMiningLabelAndClickIgnoreUnavailableWidget() throws Exception {
		class ClosingViewer extends ProjectionViewer {
			boolean unavailable;

			ClosingViewer() {
				super(shell, null, null, false, SWT.V_SCROLL);
			}

			@Override
			public StyledText getTextWidget() {
				return unavailable ? null : super.getTextWidget();
			}
		}
		ClosingViewer closingViewer = new ClosingViewer();
		closingViewer.setDocument(document);
		String label = "😀 new replacement";
		List<UnifiedDiff> container = new ArrayList<>();
		UnifiedDiff diff = new UnifiedDiff(document, 0, document.getLength(), document.get(), new Document(label),
				0, label.length(), label, container, MODE);
		container.add(diff);
		Color color = display.getSystemColor(SWT.COLOR_GREEN);
		List<ICodeMining> minings = List.of(
				new UnifiedDiffLineHeaderCodeMining(new Position(0, document.getLength()), provider, diff, 4,
						color, color, null, closingViewer),
				new UnifiedDiffFooterCodeMining(document, provider, diff, 4, color, color, null, closingViewer));
		StyledText textWidget = closingViewer.getTextWidget();
		GC gc = new GC(textWidget);
		try {
			for (ICodeMining mining : minings) {
				String cached = mining.getLabel();
				mining.draw(gc, textWidget, null, 0, 0);
				closingViewer.unavailable = true;
				assertSame(cached, mining.getLabel());
				mining.getAction().accept(null);
				assertEquals(0, textWidget.getChildren().length, "a stale click does not create an overlay");
				closingViewer.unavailable = false;
			}
			gc.dispose();
			textWidget.dispose();
			for (ICodeMining mining : minings) {
				assertNotNull(mining.getLabel());
				mining.getAction().accept(null);
			}
		} finally {
			closingViewer.unavailable = false;
			minings.forEach(ICodeMining::dispose);
			if (!gc.isDisposed()) {
				gc.dispose();
			}
		}
	}

	@Test
	public void testEmojiMiningUsesPlainLayoutWhenSyntaxHighlightingHasBadLocations() throws Exception {
		ProjectionViewer failingViewer = new ProjectionViewer(shell, null, null, false, SWT.V_SCROLL) {
			@Override
			public List<StyleRange> computeStyleRanges(IDocument syntaxDocument, IRegion region) throws BadLocationException {
				throw new BadLocationException();
			}
		};
		failingViewer.setDocument(document);
		String label = "😀 new replacement\nnew final";
		List<UnifiedDiff> container = new ArrayList<>();
		UnifiedDiff diff = new UnifiedDiff(document, 7, document.getLength() - 7, document.get(7, document.getLength() - 7),
				new Document(label), 0, label.length(), label, container, MODE);
		container.add(diff);
		Color color = display.getSystemColor(SWT.COLOR_GREEN);
		List<ICodeMining> minings = List.of(
				new UnifiedDiffLineHeaderCodeMining(new Position(7, document.getLength() - 7), provider, diff, 4,
						color, color, null, failingViewer),
				new UnifiedDiffFooterCodeMining(document, provider, diff, 4, color, color, null, failingViewer));
		document.set("");
		GC gc = new GC(failingViewer.getTextWidget());
		try {
			for (ICodeMining mining : minings) {
				assertNotNull(mining.getLabel(), "stale offsets and failed highlighting leave a usable plain label");
				Point extent = mining.draw(gc, failingViewer.getTextWidget(), null, 0, 0);
				assertThat(extent.y).isGreaterThanOrEqualTo(2 * failingViewer.getTextWidget().getLineHeight());
			}
		} finally {
			minings.forEach(ICodeMining::dispose);
			gc.dispose();
		}
	}

	@Test
	public void testHighlightingRuntimeFailuresAreLoggedOnceAndUseCachedPlainLayout() throws Exception {
		for (boolean invalidPresentation : new boolean[] { false, true }) {
			List<IStatus> failures = new ArrayList<>();
			int[] calls = { 0 };
			RuntimeException failure = new IllegalArgumentException("synthetic highlighting failure");
			ILogListener listener = (status, _) -> {
				if (status.getException() == failure || status.getException() instanceof IllegalStateException
						&& "Invalid presentation with style range starting before source offset".equals(status.getMessage())) {
					failures.add(status);
				}
			};
			ProjectionViewer failingViewer = new ProjectionViewer(shell, null, null, false, SWT.V_SCROLL) {
				@Override
				public List<StyleRange> computeStyleRanges(IDocument syntaxDocument, IRegion region) {
					calls[0]++;
					if (invalidPresentation) {
						return List.of(new StyleRange(region.getOffset() - 1, 1, null, null));
					}
					throw failure;
				}
			};
			failingViewer.setDocument(document);
			String label = "😀 new replacement";
			List<UnifiedDiff> container = new ArrayList<>();
			UnifiedDiff diff = new UnifiedDiff(document, 7, document.getLength() - 7, document.get(7, document.getLength() - 7),
					new Document(label), 0, label.length(), label, container, MODE);
			container.add(diff);
			Color color = display.getSystemColor(SWT.COLOR_GREEN);
			List<ICodeMining> minings = List.of(
					new UnifiedDiffLineHeaderCodeMining(new Position(7, document.getLength() - 7), provider, diff, 4,
							color, color, null, failingViewer),
					new UnifiedDiffFooterCodeMining(document, provider, diff, 4, color, color, null, failingViewer));
			GC gc = new GC(failingViewer.getTextWidget());
			Platform.addLogListener(listener);
			try {
				for (ICodeMining mining : minings) {
					String cached = mining.getLabel();
					assertNotNull(cached);
					assertSame(cached, mining.getLabel());
					mining.draw(gc, failingViewer.getTextWidget(), null, 0, 0);
					assertSame(cached, mining.getLabel(), "failed highlighting is cached rather than retried during painting");
				}
				assertEquals(2, calls[0], "highlighting is attempted only once per mining");
				assertEquals(2, failures.size(), "each mining logs its failure once");
			} finally {
				Platform.removeLogListener(listener);
				minings.forEach(ICodeMining::dispose);
				gc.dispose();
			}
		}
	}

	@Test
	public void testDisposalDuringHighlightingCannotAllocateNewMiningFonts() throws Exception {
		for (boolean footer : new boolean[] { false, true }) {
			for (String operation : List.of("label", "rowHeight", "draw")) {
				ICodeMining[] mining = new ICodeMining[1];
				int[] calls = { 0 };
				ProjectionViewer disposingViewer = new ProjectionViewer(shell, null, null, false, SWT.V_SCROLL) {
					@Override
					public List<StyleRange> computeStyleRanges(IDocument syntaxDocument, IRegion region) {
						calls[0]++;
						mining[0].dispose();
						return List.of(new StyleRange(region.getOffset(), region.getLength(), null, null, SWT.BOLD));
					}
				};
				disposingViewer.setDocument(document);
				String label = "😀 new replacement";
				List<UnifiedDiff> container = new ArrayList<>();
				UnifiedDiff diff = new UnifiedDiff(document, 0, document.getLength(), document.get(), new Document(label),
						0, label.length(), label, container, MODE);
				container.add(diff);
				Color color = display.getSystemColor(SWT.COLOR_GREEN);
				mining[0] = footer
						? new UnifiedDiffFooterCodeMining(document, provider, diff, 4, color, color, null, disposingViewer)
						: new UnifiedDiffLineHeaderCodeMining(new Position(0, document.getLength()), provider, diff, 4,
								color, color, null, disposingViewer);
				StyledText textWidget = disposingViewer.getTextWidget();
				GC gc = new GC(textWidget);
				try {
					switch (operation) {
					case "label" -> assertNotNull(mining[0].getLabel());
					case "rowHeight" -> assertEquals(0, miningRowHeight(mining[0], textWidget));
					case "draw" -> mining[0].draw(gc, textWidget, null, 0, 0);
					default -> fail("unknown operation");
					}
					assertEquals(1, calls[0]);
					assertNotNull(mining[0].getLabel());
					assertEquals(0, miningRowHeight(mining[0], textWidget));
					assertEquals(new Point(0, 0), mining[0].draw(gc, textWidget, null, 0, 0));
					assertEquals(1, calls[0], "disposed minings do not invoke highlighting again");
					assertThat((Map<?, ?>) rendererField(mining[0], "styledFonts"))
							.as("no fonts are allocated after disposal").isEmpty();
					assertNull(footer ? ((UnifiedDiffFooterCodeMining) mining[0]).getLastRectangle()
							: ((UnifiedDiffLineHeaderCodeMining) mining[0]).getLastRectangle());
				} finally {
					mining[0].dispose();
					gc.dispose();
				}
			}
		}
	}

	private int miningRowHeight(ICodeMining mining, StyledText textWidget) {
		return mining instanceof UnifiedDiffFooterCodeMining footer ? footer.getRowHeight(textWidget)
				: ((UnifiedDiffLineHeaderCodeMining) mining).getRowHeight(textWidget);
	}

	@Test
	public void testRefreshingMiningsReplacesInstancesDisposedByTheFramework() throws Exception {
		switchToDocument(new Document("old replacement\ncommon\n"));
		installCodeMinings(provider);
		assertTrue(open("😀 new replacement\ncommon\n").isOK());
		List<UnifiedDiff> diffs = UnifiedDiffManager.get(viewer);
		waitForAttachedMinings(diffs, allRegions().size());
		ICodeMining original = attachedMinings().get(0);
		GC gc = new GC(viewer.getTextWidget());
		try {
			assertThat(original.draw(gc, viewer.getTextWidget(), null, 0, 0).y).isGreaterThan(0);
			viewer.updateCodeMinings();
			waitUntil(() -> !attachedMinings().isEmpty() && attachedMinings().get(0) != original,
					() -> "a refresh replaces the framework-owned mining");
			ICodeMining replacement = attachedMinings().get(0);
			assertEquals(new Point(0, 0), original.draw(gc, viewer.getTextWidget(), null, 0, 0),
					"the framework disposed the original mining");
			assertThat(replacement.draw(gc, viewer.getTextWidget(), null, 0, 0).y).isGreaterThan(0);
			viewer.updateCodeMinings();
			waitUntil(() -> !attachedMinings().isEmpty() && attachedMinings().get(0) != replacement,
					() -> "a second refresh also leaves a live mining");
			assertThat(attachedMinings().get(0).draw(gc, viewer.getTextWidget(), null, 0, 0).y).isGreaterThan(0);
		} finally {
			gc.dispose();
		}
	}

	@Test
	public void testEmojiFooterHeightMatchesClickOverlay() throws Exception {
		assertEmojiMiningHeight(true, false, 3);
	}

	@Test
	public void testPlainTextEmojiMiningHeightMatchesClickOverlay() throws Exception {
		assertEmojiMiningHeight(false, true, 3);
	}

	@Test
	public void testEmojiMiningHeightMatchesClickOverlayWithoutLineSpacing() throws Exception {
		assertEmojiMiningHeight(false, false, 0);
		assertEmojiMiningHeight(true, false, 0);
	}

	private void assertEmojiMiningHeight(boolean footer, boolean plainText, int lineSpacing) throws Exception {
		if (plainText) {
			viewer.unconfigure();
			viewer.configure(new SourceViewerConfiguration());
		}
		switchToDocument(new Document("old replacement"));
		String label = "new replacement\n😀😎❌\nnew final\n\n";
		List<UnifiedDiff> container = new ArrayList<>();
		UnifiedDiff diff = new UnifiedDiff(document, 0, document.getLength(), document.get(), new Document(label),
				0, label.length(), label, container, MODE);
		container.add(diff);
		int finalStart = label.indexOf("final");
		diff.detailedDiffs.add(new UnifiedDiff(document, 0, 0, "", new Document(label), finalStart, finalStart + 5,
				"final", container, MODE));
		Font font = emojiTestFont(9);
		Color deletionColor = new Color(display, 11, 22, 33);
		Color detailedDiffColor = new Color(display, 44, 55, 66);
		ICodeMining mining = footer
				? new UnifiedDiffFooterCodeMining(document, provider, diff, 4, deletionColor, detailedDiffColor, null, viewer)
				: new UnifiedDiffLineHeaderCodeMining(new Position(0, document.getLength()), provider, diff, 4,
						deletionColor, detailedDiffColor, null, viewer);
		Image image = new Image(display, 500, 300);
		GC gc = new GC(image);
		try {
			viewer.getTextWidget().setFont(font);
			viewer.getTextWidget().setLineSpacing(lineSpacing);
			int baseHeight = viewer.getTextWidget().getLineHeight();
			Point extent = mining.draw(gc, viewer.getTextWidget(), null, 0, 0);
			assertEquals(extent, mining.draw(gc, viewer.getTextWidget(), null, 0, 0), "cached paint keeps its height");
			mining.getAction().accept(null);
			StyledText overlay = (StyledText) viewer.getTextWidget().getChildren()[0];
			int rowHeight = extent.y / overlay.getLineCount();
			if (!plainText) {
				int zoom = display.getPrimaryMonitor().getZoom();
				assertThat(lastColumnWithInBand(image.getImageData(zoom), detailedDiffColor.getRGB(),
						2 * rowHeight * zoom / 100, 3 * rowHeight * zoom / 100))
						.as("the detailed background follows the taller emoji row").isGreaterThanOrEqualTo(0);
			}
			assertEquals(4, overlay.getLineCount(), "the final blank row remains visible");
			rowHeight = overlay.getLocationAtOffset(overlay.getOffsetAtLine(1)).y;
			assertThat(extent.y - overlay.getLinePixel(overlay.getLineCount()))
					.as("only sub-row rounding space remains below the overlay")
					.isGreaterThanOrEqualTo(0).isLessThan(baseHeight + lineSpacing);
			for (int line = 0; line < overlay.getLineCount(); line++) {
				assertEquals(line * rowHeight, overlay.getLocationAtOffset(overlay.getOffsetAtLine(line)).y,
						"clicking does not change the row positions");
			}
			assertThat(overlay.getLineHeight()).as("the uniform row accommodates the overlay's fallback glyphs")
					.isLessThanOrEqualTo(rowHeight);
		} finally {
			for (Control child : viewer.getTextWidget().getChildren()) {
				child.dispose();
			}
			gc.dispose();
			image.dispose();
			mining.dispose();
			viewer.getTextWidget().setFont(null);
			font.dispose();
			deletionColor.dispose();
			detailedDiffColor.dispose();
		}
	}

	@Test
	public void testSanitizedManualSourcesReserveEmojiMiningsAtSmallFontSizes() throws Exception {
		String editorSource = manualFixture("editor");
		String comparedSource = manualFixture("compared");
		for (int fontSize : new int[] { 9, 14 }) {
			assertManualSourcesReserveMinings(editorSource, comparedSource, fontSize);
		}
	}

	private Font emojiTestFont(int size) {
		String family = display.getFontList("Monaco", true).length > 0
				? "Monaco" : viewer.getTextWidget().getFont().getFontData()[0].getName();
		return new Font(display, family, size, SWT.NORMAL);
	}

	private int emojiLineHeight(Font font) {
		TextLayout layout = new TextLayout(display);
		try {
			layout.setFont(font);
			var metrics = layout.getLineMetrics(0);
			layout.setAscent(metrics.getAscent() + metrics.getLeading());
			layout.setDescent(metrics.getDescent());
			layout.setText("😀");
			return layout.getLineBounds(0).height;
		} finally {
			layout.dispose();
		}
	}

	private String manualFixture(String side) throws Exception {
		try (var stream = getClass().getResourceAsStream("/testdata/unifieddiff-" + side + ".txt")) {
			assertNotNull(stream, "the sanitized comparison fixture is packaged with the tests");
			String source = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
			if (source.endsWith("\n")) {
				source = source.substring(0, source.length() - 1);
			}
			return source.replace("\r\n", "\n").replace("\n", "\r\n");
		}
	}

	private void assertManualSourcesReserveMinings(String editorSource, String comparedSource, int fontSize) throws Exception {
		switchToDocument(new Document(editorSource));
		Font font = emojiTestFont(fontSize);
		viewer.getTextWidget().setFont(font);
		viewer.getTextWidget().setSize(800, 1200);
		installCodeMinings(provider);
		Image image = new Image(display, 800, 1200);
		GC gc = new GC(image);
		List<ICodeMining> minings = List.of();
		try {
			IStatus status = UnifiedDiffManager.open(viewer, document, model, null, comparedSource,
					UnifiedDiffMode.OVERLAY_MODE, null, null, null, null, MergeViewerContentProvider.LEFT_CONTRIBUTOR,
					MergeViewerContentProvider.RIGHT_CONTRIBUTOR, true, -1);
			assertTrue(status.isOK());
			List<UnifiedDiff> diffs = UnifiedDiffManager.get(viewer);
			assertThat(diffs).hasSize(5);
			assertEquals(editorSource, document.get(), "overlay mode must not change the editor source");
			waitForAttachedMinings(List.of(diffs.get(0), diffs.get(1), diffs.get(2), diffs.get(4)), 0);
			minings = provide();
			for (ICodeMining mining : minings) {
				if (!(mining instanceof UnifiedDiffLineHeaderCodeMining header)) {
					continue;
				}
				CodeMiningLineHeaderAnnotation annotation = assertInstanceOf(CodeMiningLineHeaderAnnotation.class,
						attachedMiningAnnotationOf(header.getUnifiedDiff()));
				int widgetOffset = viewer.modelOffset2WidgetOffset(mining.getPosition().offset);
				int widgetLine = viewer.getTextWidget().getLineAtOffset(widgetOffset);
				int height = annotation.getHeight(gc);
				viewer.getTextWidget().setLineVerticalIndent(widgetLine, height);
				for (int topLine : new int[] { 0, widgetLine }) {
					viewer.getTextWidget().setTopIndex(topLine);
					int sourceY = viewer.getTextWidget().getLocationAtOffset(widgetOffset).y;
					Point painted = mining.draw(gc, viewer.getTextWidget(), null, 0, sourceY - height);
					assertEquals(height, painted.y, "the mining must end before its numbered source line");
					assertEquals(height, annotation.getHeight(), "reservation must also work without a GC");
				}
				header.getAction().accept(null);
				StyledText overlay = (StyledText) viewer.getTextWidget().getChildren()[0];
				assertEquals(header.getRawLabel(), overlay.getText(), "invisible layout rows must not enter copied text");
				assertThat(overlay.getLinePixel(overlay.getLineCount())).isLessThanOrEqualTo(height);
				overlay.dispose();
			}
			assertEquals(43, document.getLineOfOffset(diffs.get(3).leftStart) + 1, "the removed line stays at 43");
			assertEquals("", diffs.get(4).leftStr, "the final block is an insertion above the unchanged closing brace");
		} finally {
			minings.forEach(ICodeMining::dispose);
			gc.dispose();
			image.dispose();
			viewer.getTextWidget().setFont(null);
			font.dispose();
		}
	}

	@Test
	public void testClickOverlayIsReadOnlyAndUsesWhitespaceCharacterPainter() throws Exception {
		switchToDocument(new Document("line 0\nline 1 changed"));
		IStatus status = UnifiedDiffManager.open(viewer, document, model, null, "line 0\nline 1\n", MODE, null,
				null, null, null, MergeViewerContentProvider.LEFT_CONTRIBUTOR,
				MergeViewerContentProvider.RIGHT_CONTRIBUTOR, true, CONTEXT_LINES);
		assertTrue(status.isOK(), "open() should succeed: " + status);

		UnifiedDiffFooterCodeMining footer = footerMining();
		Color deletionColor = new Color(display, 255, 255, 255);
		Color detailedDiffColor = new Color(display, 44, 55, 66);
		UnifiedDiffFooterCodeMining paintingFooter = new UnifiedDiffFooterCodeMining(document, provider,
				footer.getUnifiedDiff(), 4, deletionColor, detailedDiffColor, null, viewer);
		Image image = new Image(display, 300, 100);
		IPreferenceStore store = EditorsUI.getPreferenceStore();
		boolean oldShowWhitespace = store.getBoolean(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS);
		try {
			draw(paintingFooter, image);
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, true);
			paintingFooter.getAction().accept(null);

			Control[] children = viewer.getTextWidget().getChildren();
			assertThat(children).as("clicking the mining creates an overlay").hasSize(1);
			assertThat(children[0].getTypedListeners(SWT.Paint, WhitespaceCharacterPainter.class))
					.as("the overlay uses JFace's whitespace painter").hasSize(1);
			StyledText overlay = (StyledText) children[0];
			String text = overlay.getText();
			assertThat(text).isNotEmpty();
			overlay.setSelection(0, text.length());
			assertEquals(text, overlay.getSelectionText(), "the mining text remains selectable for copying");
			Event typing = new Event();
			typing.character = 'x';
			typing.keyCode = 'x';
			overlay.notifyListeners(SWT.KeyDown, typing);
			assertEquals(text, overlay.getText(), "typing must not replace the selected mining text");
			Event deletion = new Event();
			deletion.character = SWT.BS;
			deletion.keyCode = SWT.BS;
			overlay.notifyListeners(SWT.KeyDown, deletion);
			assertEquals(text, overlay.getText(), "deleting must not remove the selected mining text");

			new HideAllDiffsRunnable(viewer, model).run();
			assertTrue(overlay.isDisposed(), "Hide All Diffs must close the click-through overlay");
		} finally {
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, oldShowWhitespace);
			for (Control child : viewer.getTextWidget().getChildren()) {
				child.dispose();
			}
			image.dispose();
			paintingFooter.dispose();
			deletionColor.dispose();
			detailedDiffColor.dispose();
		}
	}

	@Test
	public void testCancelledFooterConstructionDoesNotRegisterPresentationListener() throws Exception {
		UnifiedDiffFooterCodeMining original = styledFooterFixture();
		AtomicInteger registrations = new AtomicInteger();
		AtomicInteger backgroundRegistrations = new AtomicInteger();
		AtomicInteger removals = new AtomicInteger();
		AtomicInteger backgroundRemovals = new AtomicInteger();
		ProjectionViewer paintingViewer = new ProjectionViewer(shell, null, null, false, SWT.V_SCROLL) {
			@Override
			public void addTextPresentationListener(ITextPresentationListener listener) {
				registrations.incrementAndGet();
				if (Display.getCurrent() == null) {
					backgroundRegistrations.incrementAndGet();
				}
				super.addTextPresentationListener(listener);
			}

			@Override
			public void removeTextPresentationListener(ITextPresentationListener listener) {
				removals.incrementAndGet();
				if (Display.getCurrent() == null) {
					backgroundRemovals.incrementAndGet();
				}
				super.removeTextPresentationListener(listener);
			}
		};
		paintingViewer.setDocument(document);
		CountDownLatch started = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		CountDownLatch finished = new CountDownLatch(1);
		AtomicReference<UnifiedDiffFooterCodeMining> constructed = new AtomicReference<>();
		CompletableFuture<List<ICodeMining>> result = CompletableFuture.supplyAsync(() -> {
			started.countDown();
			try {
				assertTrue(release.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
				UnifiedDiffFooterCodeMining footer = new UnifiedDiffFooterCodeMining(document, provider,
						original.getUnifiedDiff(), original.getTabWidth(), original.getDeletionBackgroundColor(),
						original.getDetailedDiffColor(), null, paintingViewer);
				constructed.set(footer);
				return List.of(footer);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				throw new AssertionError(e);
			} finally {
				finished.countDown();
			}
		});
		try {
			assertTrue(started.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
			assertTrue(result.cancel(false));
			release.countDown();
			assertTrue(finished.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
			assertNotNull(constructed.get(), "cancellation does not stop an already running supplier");
			assertEquals(0, registrations.get(), "an undelivered footer must not be retained by the viewer");
			constructed.get().getLabel();
			constructed.get().getRowHeight(paintingViewer.getTextWidget());
			assertEquals(1, registrations.get(), "UI-side use registers the listener only once");
			assertEquals(0, backgroundRegistrations.get(), "listener registration stays on the UI thread");
			CompletableFuture.runAsync(constructed.get()::dispose).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
			waitForPendingWork();
			assertEquals(1, removals.get(), "disposal removes the registered listener");
			assertEquals(0, backgroundRemovals.get(), "listener removal stays on the UI thread");
			constructed.get().getLabel();
			assertEquals(1, registrations.get(), "a disposed footer cannot register again");
		} finally {
			release.countDown();
			finished.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
			if (constructed.get() != null) {
				constructed.get().dispose();
			}
			original.dispose();
			paintingViewer.getControl().dispose();
		}
	}

	@Test
	public void testHeaderCacheRecordedWithEmptyClipMatchesVisiblePaint() throws Exception {
		switchToDocument(new Document("old line\ncommon"));
		assertTrue(open("public public public changed\ncommon").isOK());
		UnifiedDiffLineHeaderCodeMining original = headerMining();
		List<UnifiedDiffLineHeaderCodeMining> headers = new ArrayList<>();
		for (int i = 0; i < 2; i++) {
			Position position = original.getPosition();
			headers.add(new UnifiedDiffLineHeaderCodeMining(new Position(position.offset, position.length), provider,
					original.getUnifiedDiff(), original.getTabWidth(), original.getDeletionBackgroundColor(),
					original.getDetailedDiffColor(), null, viewer));
		}
		Image cached = new Image(display, 600, 220);
		Image fresh = new Image(display, 600, 220);
		viewer.getTextWidget().setSize(600, 220);
		IPreferenceStore store = EditorsUI.getPreferenceStore();
		boolean oldWhitespace = store.getBoolean(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS);
		boolean oldEnclosed = store.getBoolean(AbstractTextEditor.PREFERENCE_SHOW_ENCLOSED_SPACES);
		int oldAlpha = store.getInt(AbstractTextEditor.PREFERENCE_WHITESPACE_CHARACTER_ALPHA_VALUE);
		try {
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, true);
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_ENCLOSED_SPACES, true);
			store.setValue(AbstractTextEditor.PREFERENCE_WHITESPACE_CHARACTER_ALPHA_VALUE, 128);
			GC gc = new GC(cached);
			try {
				gc.setAdvanced(true);
				assumeTrue(gc.getAdvanced(), "the platform must support advanced rendering");
				gc.setAdvanced(false);
				gc.setClipping(0, 0, 0, 0);
				headers.get(0).draw(gc, viewer.getTextWidget(), null, 0, 0);
				assertTrue(gc.getAdvanced(), "empty-clip recording must retain renderer-affecting alpha transitions");
			} finally {
				gc.dispose();
			}
			List<Image> images = List.of(cached, fresh);
			for (int i = 0; i < images.size(); i++) {
				gc = new GC(images.get(i));
				try {
					gc.setBackground(display.getSystemColor(SWT.COLOR_WHITE));
					gc.fillRectangle(images.get(i).getBounds());
					headers.get(i).draw(gc, viewer.getTextWidget(), null, 0, 0);
				} finally {
					gc.dispose();
				}
			}
			assertEquals(0, differentPixels(cached, fresh), "empty-clip recording must preserve visible header geometry");
		} finally {
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, oldWhitespace);
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_ENCLOSED_SPACES, oldEnclosed);
			store.setValue(AbstractTextEditor.PREFERENCE_WHITESPACE_CHARACTER_ALPHA_VALUE, oldAlpha);
			cached.dispose();
			fresh.dispose();
			headers.forEach(ICodeMining::dispose);
			original.dispose();
		}
	}

	@Test
	public void testHeaderCacheUsesCurrentAlphaForOrdinaryText() throws Exception {
		switchToDocument(new Document("old line\ncommon"));
		assertTrue(open("public new line\ncommon").isOK());
		UnifiedDiffLineHeaderCodeMining original = headerMining();
		List<UnifiedDiffLineHeaderCodeMining> headers = new ArrayList<>();
		for (int i = 0; i < 2; i++) {
			Position position = original.getPosition();
			headers.add(new UnifiedDiffLineHeaderCodeMining(new Position(position.offset, position.length), provider,
					original.getUnifiedDiff(), original.getTabWidth(), original.getDeletionBackgroundColor(),
					original.getDetailedDiffColor(), null, viewer));
		}
		Image cached = new Image(display, 600, 220);
		Image fresh = new Image(display, 600, 220);
		viewer.getTextWidget().setSize(600, 220);
		IPreferenceStore store = EditorsUI.getPreferenceStore();
		boolean oldWhitespace = store.getBoolean(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS);
		try {
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, false);
			GC gc = new GC(cached);
			try {
				gc.setAlpha(143);
				headers.get(0).draw(gc, viewer.getTextWidget(), null, 0, 0);
			} finally {
				gc.dispose();
			}
			List<Image> images = List.of(cached, fresh);
			for (int i = 0; i < images.size(); i++) {
				gc = new GC(images.get(i));
				try {
					gc.setBackground(display.getSystemColor(SWT.COLOR_WHITE));
					gc.fillRectangle(images.get(i).getBounds());
					headers.get(i).draw(gc, viewer.getTextWidget(), null, 0, 0);
				} finally {
					gc.dispose();
				}
			}
			assertEquals(0, differentPixels(cached, fresh), "header text must use the current alpha after cache reuse");
		} finally {
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, oldWhitespace);
			cached.dispose();
			fresh.dispose();
			headers.forEach(ICodeMining::dispose);
			original.dispose();
		}
	}

	private UnifiedDiffFooterCodeMining styledFooterFixture() throws Exception {
		switchToDocument(new Document("line 0\noriginal"));
		assertTrue(open("line 0\npublic\t value changed;  \r\npublic public changed\r\n\r\n", MODE).isOK());
		UnifiedDiffFooterCodeMining original = footerMining();
		UnifiedDiffFooterCodeMining painting = new UnifiedDiffFooterCodeMining(document, provider,
				original.getUnifiedDiff(), original.getTabWidth(), original.getDeletionBackgroundColor(),
				original.getDetailedDiffColor(), null, viewer);
		original.dispose();
		return painting;
	}

	private static Object footerRenderCache(UnifiedDiffFooterCodeMining footer) throws Exception {
		return rendererField(footer, "renderCache");
	}

	private static Object footerField(UnifiedDiffFooterCodeMining footer, String name) throws Exception {
		return rendererField(footer, name);
	}

	private static Object rendererField(ICodeMining mining, String name) throws Exception {
		var rendererField = mining.getClass().getDeclaredField("renderer");
		rendererField.setAccessible(true);
		Object renderer = rendererField.get(mining);
		var field = renderer.getClass().getDeclaredField(name);
		field.setAccessible(true);
		return field.get(renderer);
	}

	private void paintFooter(UnifiedDiffFooterCodeMining footer, Image image, int x, int y, Rectangle clip) {
		GC gc = new GC(image);
		try {
			gc.setBackground(display.getSystemColor(SWT.COLOR_WHITE));
			gc.fillRectangle(image.getBounds());
			gc.setClipping(clip);
			Font font = gc.getFont();
			Color background = gc.getBackground();
			Color foreground = gc.getForeground();
			int alpha = gc.getAlpha();
			footer.draw(gc, viewer.getTextWidget(), null, x, y);
			assertEquals(clip, gc.getClipping());
			assertEquals(font, gc.getFont());
			assertEquals(background, gc.getBackground());
			assertEquals(foreground, gc.getForeground());
			assertEquals(alpha, gc.getAlpha());
		} finally {
			gc.dispose();
		}
	}

	@Test
	public void testFooterCachesCompleteDrawingAcrossClipsAndMovement() throws Exception {
		UnifiedDiffFooterCodeMining footer = styledFooterFixture();
		Image first = new Image(display, 600, 220);
		Image second = new Image(display, 600, 220);
		IPreferenceStore store = EditorsUI.getPreferenceStore();
		boolean oldWhitespace = store.getBoolean(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS);
		try {
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, true);
			paintFooter(footer, first, 11, -20, new Rectangle(30, 5, 90, 70));
			Object cache = footerRenderCache(footer);
			assertNotNull(cache);
			paintFooter(footer, second, 11, -20, new Rectangle(30, 5, 90, 70));
			assertSame(cache, footerRenderCache(footer));
			assertEquals(0, differentPixels(first, second), "cold and cached clipped pixels must match");
			for (Point position : List.of(new Point(0, 0), new Point(17, 30), new Point(25, -40))) {
				viewer.getTextWidget().setSize(550, 220);
				paintFooter(footer, first, position.x, position.y, first.getBounds());
				assertSame(cache, footerRenderCache(footer), "movement and width changes must reuse the cache");
				UnifiedDiffFooterCodeMining fresh = new UnifiedDiffFooterCodeMining(document, provider,
						footer.getUnifiedDiff(), footer.getTabWidth(), footer.getDeletionBackgroundColor(),
						footer.getDetailedDiffColor(), null, viewer);
				try {
					paintFooter(fresh, second, position.x, position.y, second.getBounds());
					assertEquals(0, differentPixels(first, second), "visible replay must match a fresh full draw at " + position);
				} finally {
					fresh.dispose();
				}
			}
			paintFooter(footer, first, 11, 0, new Rectangle(30, 5, 90, 70));
			ImageData data = first.getImageData();
			assertColorInLogicalPixel(data, 100, 29, 10, new RGB(255, 255, 255), "left of clip stays clear");
			assertColorInLogicalPixel(data, 100, 130, 10, new RGB(255, 255, 255), "right of clip stays clear");
		} finally {
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, oldWhitespace);
			first.dispose();
			second.dispose();
			footer.dispose();
		}
	}

	@Test
	public void testFooterCacheInvalidatesForLayoutAndPresentation() throws Exception {
		UnifiedDiffFooterCodeMining footer = styledFooterFixture();
		Image image = new Image(display, 600, 220);
		StyledText text = viewer.getTextWidget();
		Font originalFont = text.getFont();
		FontData[] fontData = originalFont.getFontData();
		fontData[0].setHeight(fontData[0].getHeight() + 3);
		Font largerFont = new Font(display, fontData);
		Color originalForeground = text.getForeground();
		int originalSpacing = text.getLineSpacing();
		IPreferenceStore store = EditorsUI.getPreferenceStore();
		boolean oldWhitespace = store.getBoolean(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS);
		int oldAlpha = store.getInt(AbstractTextEditor.PREFERENCE_WHITESPACE_CHARACTER_ALPHA_VALUE);
		try {
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, false);
			draw(footer, image);
			Object cache = footerRenderCache(footer);
			assertNotNull(cache);
			for (Runnable change : List.<Runnable>of(
					() -> text.setLineSpacing(originalSpacing + 3),
					() -> text.setForeground(display.getSystemColor(SWT.COLOR_RED)),
					() -> text.setFont(largerFont),
					() -> text.setFont(originalFont),
					() -> store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, true),
					() -> store.setValue(AbstractTextEditor.PREFERENCE_WHITESPACE_CHARACTER_ALPHA_VALUE, oldAlpha == 100 ? 150 : 100))) {
				change.run();
				draw(footer, image);
				Object updated = footerRenderCache(footer);
				assertNotNull(updated);
				assertNotSame(cache, updated);
				cache = updated;
				draw(footer, image);
				assertSame(cache, footerRenderCache(footer));
			}
			viewer.changeTextPresentation(new TextPresentation(new org.eclipse.jface.text.Region(0, document.getLength()), 10), false);
			assertNull(footerRenderCache(footer), "main viewer presentation must invalidate the cache");
			draw(footer, image);
			assertNotNull(footerRenderCache(footer));
			assertNotSame(cache, footerRenderCache(footer));
		} finally {
			text.setFont(originalFont);
			text.setForeground(originalForeground);
			text.setLineSpacing(originalSpacing);
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, oldWhitespace);
			store.setValue(AbstractTextEditor.PREFERENCE_WHITESPACE_CHARACTER_ALPHA_VALUE, oldAlpha);
			largerFont.dispose();
			image.dispose();
			footer.dispose();
		}
	}

	@Test
	public void testFooterFullAndClippedPaintUseTheSameRenderer() throws Exception {
		switchToDocument(new Document("common\nold"));
		assertTrue(open("common\npublic value\n" + "publicvalue\n".repeat(8)).isOK());
		UnifiedDiffFooterCodeMining footer = footerMining();
		viewer.getTextWidget().setSize(600, 220);
		Image full = new Image(display, 600, 220);
		Image clipped = new Image(display, 600, 220);
		IPreferenceStore store = EditorsUI.getPreferenceStore();
		List<String> keys = List.of(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS,
				AbstractTextEditor.PREFERENCE_SHOW_ENCLOSED_SPACES,
				AbstractTextEditor.PREFERENCE_SHOW_CARRIAGE_RETURN,
				AbstractTextEditor.PREFERENCE_SHOW_LINE_FEED);
		Map<String, Boolean> oldSettings = new LinkedHashMap<>();
		for (String key : keys) {
			oldSettings.put(key, store.getBoolean(key));
		}
		int oldAlpha = store.getInt(AbstractTextEditor.PREFERENCE_WHITESPACE_CHARACTER_ALPHA_VALUE);
		try {
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, true);
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_ENCLOSED_SPACES, true);
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_CARRIAGE_RETURN, false);
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_LINE_FEED, false);
			store.setValue(AbstractTextEditor.PREFERENCE_WHITESPACE_CHARACTER_ALPHA_VALUE, 128);
			paintFooter(footer, full, 0, 0, full.getBounds());
			Object cache = footerRenderCache(footer);
			Rectangle clip = new Rectangle(0, miningRowHeight(footer, viewer.getTextWidget()) * 4, 600, 100);
			paintFooter(footer, clipped, 0, 0, clip);
			assertSame(cache, footerRenderCache(footer), "only the damage clip changes between paints");
			assertEquals(0, differentPixels(full, clipped, clip.y, clip.y + clip.height),
					"visible footer pixels must not depend on an offscreen whitespace renderer transition");
		} finally {
			oldSettings.forEach(store::setValue);
			store.setValue(AbstractTextEditor.PREFERENCE_WHITESPACE_CHARACTER_ALPHA_VALUE, oldAlpha);
			full.dispose();
			clipped.dispose();
			footer.dispose();
		}
	}

	@Test
	public void testFooterNormalizesIncomingGCAdvancedMode() throws Exception {
		UnifiedDiffFooterCodeMining footer = styledFooterFixture();
		Image image = new Image(display, 600, 220);
		GC gc = new GC(image);
		IPreferenceStore store = EditorsUI.getPreferenceStore();
		boolean oldWhitespace = store.getBoolean(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS);
		int oldAlpha = store.getInt(AbstractTextEditor.PREFERENCE_WHITESPACE_CHARACTER_ALPHA_VALUE);
		try {
			gc.setAdvanced(true);
			assumeTrue(gc.getAdvanced(), "the platform must support advanced rendering");

			// With whitespace off, default opaque rendering stays on the fast non-advanced path.
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, false);
			gc.setAdvanced(false);
			footer.draw(gc, viewer.getTextWidget(), null, 0, 0);
			assertFalse(gc.getAdvanced(), "opaque rendering without whitespace keeps non-advanced mode");
			Object opaqueCache = footerRenderCache(footer);
			assertNotNull(opaqueCache);

			// With translucent whitespace enabled, advanced mode is enabled upfront so clipped
			// and unclipped paints use the same renderer and share the cache.
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, true);
			store.setValue(AbstractTextEditor.PREFERENCE_WHITESPACE_CHARACTER_ALPHA_VALUE, 128);
			gc.setAdvanced(false);
			footer.draw(gc, viewer.getTextWidget(), null, 0, 0);
			assertTrue(gc.getAdvanced(), "translucent whitespace selects the renderer before measuring");
			Object cache = footerRenderCache(footer);
			assertNotNull(cache);
			assertNotSame(opaqueCache, cache);
			gc.setAdvanced(false);
			footer.draw(gc, viewer.getTextWidget(), null, 0, 0);
			assertTrue(gc.getAdvanced(), "the renderer is selected before measuring and replaying");
			assertSame(cache, footerRenderCache(footer), "normalizing the input mode preserves cached metrics");
			gc.setAdvanced(true);
			footer.draw(gc, viewer.getTextWidget(), null, 0, 0);
			assertSame(cache, footerRenderCache(footer), "an unchanged renderer reuses the cache");
		} finally {
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, oldWhitespace);
			store.setValue(AbstractTextEditor.PREFERENCE_WHITESPACE_CHARACTER_ALPHA_VALUE, oldAlpha);
			gc.dispose();
			image.dispose();
			footer.dispose();
		}
	}

	@Test
	public void testFooterCachePreservesRegionClippingAndAlpha() throws Exception {
		UnifiedDiffFooterCodeMining footer = styledFooterFixture();
		Image first = new Image(display, 600, 220);
		Image second = new Image(display, 600, 220);
		org.eclipse.swt.graphics.Region clip = new org.eclipse.swt.graphics.Region(display);
		org.eclipse.swt.graphics.Region restored = new org.eclipse.swt.graphics.Region(display);
		clip.add(0, 0, 200, 150);
		clip.subtract(45, 0, 30, 150);
		IPreferenceStore store = EditorsUI.getPreferenceStore();
		boolean oldWhitespace = store.getBoolean(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS);
		try {
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, true);
			for (Image image : List.of(first, second)) {
				GC gc = new GC(image);
				try {
					gc.setBackground(display.getSystemColor(SWT.COLOR_WHITE));
					gc.fillRectangle(image.getBounds());
					gc.setAlpha(143);
					gc.setClipping(clip);
					footer.draw(gc, viewer.getTextWidget(), null, 0, 0);
					assertEquals(143, gc.getAlpha());
					gc.getClipping(restored);
					assertEquals(clip.getBounds(), restored.getBounds());
					assertFalse(restored.contains(60, 20));
					assertTrue(restored.contains(20, 20));
				} finally {
					gc.dispose();
				}
			}
			assertEquals(0, differentPixels(first, second), "cold and cached alpha rendering must match");
			assertColorInLogicalPixel(second.getImageData(), 100, 60, 20, new RGB(255, 255, 255),
					"whitespace must not paint inside a hole in the incoming clip");
		} finally {
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, oldWhitespace);
			clip.dispose();
			restored.dispose();
			first.dispose();
			second.dispose();
			footer.dispose();
		}
	}

	@Test
	public void testFooterCacheRebuildsAfterDerivedFontDisposal() throws Exception {
		UnifiedDiffFooterCodeMining footer = styledFooterFixture();
		Image image = new Image(display, 600, 220);
		try {
			draw(footer, image);
			Object cache = footerRenderCache(footer);
			assertNotNull(cache);
			Map<?, ?> fonts = (Map<?, ?>) footerField(footer, "styledFonts");
			assertFalse(fonts.isEmpty());
			for (Object styles : fonts.values()) {
				for (Object font : ((Map<?, ?>) styles).values()) {
					((Font) font).dispose();
				}
			}
			draw(footer, image);
			assertNotNull(footerRenderCache(footer));
			assertNotSame(cache, footerRenderCache(footer));
		} finally {
			image.dispose();
			footer.dispose();
		}
	}

	@Test
	public void testFooterRetriesDisposedSyntaxColorsAndKeepsPlainFallbackVisible() throws Exception {
		UnifiedDiffFooterCodeMining original = styledFooterFixture();
		Color invalidColor = new Color(display, 10, 20, 30);
		Color firstValidColor = new Color(display, 30, 60, 90);
		Color secondValidColor = new Color(display, 90, 60, 30);
		Color background = new Color(display, 255, 255, 255);
		Color[] syntaxColor = { invalidColor };
		invalidColor.dispose();
		AtomicInteger computations = new AtomicInteger();
		ProjectionViewer paintingViewer = new ProjectionViewer(shell, null, null, false, SWT.V_SCROLL) {
			@Override
			public List<StyleRange> computeStyleRanges(IDocument syntaxDocument, IRegion region) {
				computations.incrementAndGet();
				StyleRange range = new StyleRange();
				range.start = region.getOffset();
				range.length = region.getLength();
				range.foreground = syntaxColor[0];
				return new ArrayList<>(List.of(range));
			}
		};
		paintingViewer.setDocument(document);
		paintingViewer.getTextWidget().setSize(600, 220);
		UnifiedDiffFooterCodeMining painting = new UnifiedDiffFooterCodeMining(document, provider,
				original.getUnifiedDiff(), 4, background, background, null, paintingViewer);
		Image image = new Image(display, 600, 220);
		Image blank = new Image(display, 600, 220);
		GC gc = new GC(image);
		GC blankGC = new GC(blank);
		try {
			gc.setBackground(background);
			gc.fillRectangle(image.getBounds());
			blankGC.setBackground(background);
			blankGC.fillRectangle(blank.getBounds());
			painting.draw(gc, paintingViewer.getTextWidget(), null, 0, 0);
			assertEquals(1, computations.get());
			assertNull(footerRenderCache(painting));
			assertNull(footerField(painting, "styleRanges"));
			assertThat(differentPixels(blank, image)).as("invalid syntax colors must not erase the footer text")
					.isGreaterThan(0);
			syntaxColor[0] = firstValidColor;
			painting.draw(gc, paintingViewer.getTextWidget(), null, 0, 0);
			assertEquals(2, computations.get());
			Object cache = footerRenderCache(painting);
			assertNotNull(cache);
			firstValidColor.dispose();
			syntaxColor[0] = secondValidColor;
			painting.draw(gc, paintingViewer.getTextWidget(), null, 0, 0);
			assertEquals(3, computations.get());
			assertNotNull(footerRenderCache(painting));
			assertNotSame(cache, footerRenderCache(painting));
		} finally {
			gc.dispose();
			blankGC.dispose();
			image.dispose();
			blank.dispose();
			painting.dispose();
			original.dispose();
			paintingViewer.getControl().dispose();
			invalidColor.dispose();
			firstValidColor.dispose();
			secondValidColor.dispose();
			background.dispose();
		}
	}

	@Test
	public void testFooterDoesNotPublishCacheDuringReentrantPresentationChange() throws Exception {
		UnifiedDiffFooterCodeMining original = styledFooterFixture();
		AtomicInteger computations = new AtomicInteger();
		ProjectionViewer paintingViewer = new ProjectionViewer(shell, null, null, false, SWT.V_SCROLL) {
			@Override
			public List<StyleRange> computeStyleRanges(IDocument syntaxDocument, IRegion region) {
				if (computations.incrementAndGet() == 1) {
					changeTextPresentation(new TextPresentation(new org.eclipse.jface.text.Region(0, document.getLength()), 10), false);
				}
				return new ArrayList<>(List.of(new StyleRange(region.getOffset(), region.getLength(),
						display.getSystemColor(SWT.COLOR_DARK_BLUE), null)));
			}
		};
		paintingViewer.setDocument(document);
		paintingViewer.getTextWidget().setSize(600, 220);
		UnifiedDiffFooterCodeMining painting = new UnifiedDiffFooterCodeMining(document, provider,
				original.getUnifiedDiff(), 4, original.getDeletionBackgroundColor(), original.getDetailedDiffColor(),
				null, paintingViewer);
		Image image = new Image(display, 600, 220);
		Image blank = new Image(display, 600, 220);
		GC gc = new GC(image);
		GC blankGC = new GC(blank);
		try {
			gc.setAdvanced(true);
			blankGC.setBackground(original.getDeletionBackgroundColor());
			blankGC.fillRectangle(blank.getBounds());
			Point fallbackExtent = painting.draw(gc, paintingViewer.getTextWidget(), null, 0, 0);
			assertNull(footerRenderCache(painting));
			assertNull(footerField(painting, "styleRanges"));
			assertThat(differentPixels(blank, image, 0, fallbackExtent.y))
					.as("the invalidated first paint must retain visible footer text").isGreaterThan(0);
			Point styledExtent = painting.draw(gc, paintingViewer.getTextWidget(), null, 0, 0);
			assertEquals(fallbackExtent.y, styledExtent.y, "both paints retain uniform row height");
			assertEquals(new Rectangle(0, 0, styledExtent.x, styledExtent.y), painting.getLastRectangle(),
					"the stable styled paint updates the overlay bounds");
			assertEquals(styledExtent, painting.draw(gc, paintingViewer.getTextWidget(), null, 0, 0),
					"stable cache replay retains the styled extent");
			assertEquals(2, computations.get());
			assertNotNull(footerRenderCache(painting));
		} finally {
			gc.dispose();
			blankGC.dispose();
			image.dispose();
			blank.dispose();
			painting.dispose();
			original.dispose();
			paintingViewer.getControl().dispose();
		}
	}

	@Test
	public void testFooterSkipsDisposedBandColors() throws Exception {
		UnifiedDiffFooterCodeMining original = styledFooterFixture();
		Image image = new Image(display, 600, 220);
		try {
			for (int disposedColor = 0; disposedColor < 3; disposedColor++) {
				Color deletion = new Color(display, 220, 220, 220);
				Color detailed = new Color(display, 180, 180, 180);
				Color border = new Color(display, 100, 100, 100);
				UnifiedDiffFooterCodeMining painting = new UnifiedDiffFooterCodeMining(document, provider,
						original.getUnifiedDiff(), 4, deletion, detailed, border, viewer);
				try {
					draw(painting, image);
					assertNotNull(footerRenderCache(painting));
					List.of(deletion, detailed, border).get(disposedColor).dispose();
					GC gc = new GC(image);
					try {
						assertEquals(new Point(0, 0), painting.draw(gc, viewer.getTextWidget(), null, 0, 0));
					} finally {
						gc.dispose();
					}
					assertNull(footerRenderCache(painting));
					assertNull(painting.getLastRectangle());
				} finally {
					painting.dispose();
					deletion.dispose();
					detailed.dispose();
					border.dispose();
				}
			}
		} finally {
			image.dispose();
			original.dispose();
		}
	}

	@Test
	public void testPlainFooterRemainsUncached() throws Exception {
		UnifiedDiffFooterCodeMining original = styledFooterFixture();
		ProjectionViewer plainViewer = new ProjectionViewer(shell, null, null, false, SWT.V_SCROLL) {
			@Override
			public List<StyleRange> computeStyleRanges(IDocument syntaxDocument, IRegion region) {
				return new ArrayList<>();
			}
		};
		plainViewer.setDocument(document);
		plainViewer.getTextWidget().setSize(600, 220);
		UnifiedDiffFooterCodeMining painting = new UnifiedDiffFooterCodeMining(document, provider,
				original.getUnifiedDiff(), 4, original.getDeletionBackgroundColor(), original.getDetailedDiffColor(),
				null, plainViewer);
		Image image = new Image(display, 600, 220);
		GC gc = new GC(image);
		try {
			Point extent = painting.draw(gc, plainViewer.getTextWidget(), null, 0, 0);
			assertTrue(extent.y > plainViewer.getTextWidget().getLineHeight());
			assertEquals(extent, painting.draw(gc, plainViewer.getTextWidget(), null, 0, 0));
			assertNull(footerRenderCache(painting));
		} finally {
			gc.dispose();
			image.dispose();
			painting.dispose();
			original.dispose();
			plainViewer.getControl().dispose();
		}
	}

	@Test
	public void testLargeFooterReusesCacheAcrossPaints() throws Exception {
		switchToDocument(new Document("line 0\noriginal"));
		String source = "public public\t value = public changed;  \r\n".repeat(210).substring(0, 8063);
		assertTrue(open("line 0\n" + source, MODE).isOK());
		UnifiedDiffFooterCodeMining footer = footerMining();
		Image image = new Image(display, 600, 400);
		GC gc = new GC(image);
		IPreferenceStore store = EditorsUI.getPreferenceStore();
		boolean oldWhitespace = store.getBoolean(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS);
		try {
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, true);
			gc.setAdvanced(true);
			Point extent = footer.draw(gc, viewer.getTextWidget(), null, 0, -200);
			Object cache = footerRenderCache(footer);
			assertNotNull(cache);
			for (int paint = 0; paint < 20; paint++) {
				assertEquals(extent, footer.draw(gc, viewer.getTextWidget(), null, 0, -200 - paint * 10));
				assertSame(cache, footerRenderCache(footer));
			}
		} finally {
			store.setValue(AbstractTextEditor.PREFERENCE_SHOW_WHITESPACE_CHARACTERS, oldWhitespace);
			gc.dispose();
			image.dispose();
			footer.dispose();
		}
	}

	private void draw(ICodeMining mining, Image image) {
		GC gc = new GC(image);
		try {
			mining.draw(gc, viewer.getTextWidget(), null, 0, 0);
		} finally {
			gc.dispose();
		}
	}

	private UnifiedDiffFooterCodeMining footerMining() throws Exception {
		for (ICodeMining mining : provide()) {
			if (mining instanceof UnifiedDiffFooterCodeMining footer) {
				return footer;
			}
		}
		return fail("a footer mining must be present");
	}

	private UnifiedDiffLineHeaderCodeMining headerMining() throws Exception {
		for (ICodeMining mining : provide()) {
			if (mining instanceof UnifiedDiffLineHeaderCodeMining header) {
				return header;
			}
		}
		return fail("a line-header mining must be present");
	}

	private static int differentPixels(Image first, Image second) {
		return differentPixels(first, second, 0, first.getBounds().height);
	}

	private static int differentPixels(Image first, Image second, int yTop, int yBottom) {
		ImageData firstData = first.getImageData();
		ImageData secondData = second.getImageData();
		int differences = 0;
		for (int x = 0; x < firstData.width; x++) {
			for (int y = Math.max(0, yTop); y < Math.min(firstData.height, yBottom); y++) {
				RGB firstRgb = firstData.palette.getRGB(firstData.getPixel(x, y));
				RGB secondRgb = secondData.palette.getRGB(secondData.getPixel(x, y));
				if (!firstRgb.equals(secondRgb)) {
					differences++;
				}
			}
		}
		return differences;
	}

	private static int colorRunsInBand(Image image, Color color, int yTop, int yBottom) {
		ImageData data = image.getImageData();
		RGB target = color.getRGB();
		int runs = 0;
		boolean previousColumnMatches = false;
		for (int x = 0; x < data.width; x++) {
			boolean columnMatches = false;
			for (int y = Math.max(0, yTop); y < Math.min(data.height, yBottom); y++) {
				RGB rgb = data.palette.getRGB(data.getPixel(x, y));
				if (Math.abs(rgb.red - target.red) <= 2 && Math.abs(rgb.green - target.green) <= 2
						&& Math.abs(rgb.blue - target.blue) <= 2) {
					columnMatches = true;
					break;
				}
			}
			if (columnMatches && !previousColumnMatches) {
				runs++;
			}
			previousColumnMatches = columnMatches;
		}
		return runs;
	}

	/**
	 * Returns the rightmost column in {@code [yTop, yBottom)} holding
	 * {@code target}, or {@code -1}. Matches with a small tolerance against
	 * anti-aliasing.
	 */
	private static int lastColumnWithInBand(ImageData data, RGB target, int yTop, int yBottom) {
		int bottom = Math.min(yBottom, data.height);
		int last = -1;
		for (int x = 0; x < data.width; x++) {
			for (int y = Math.max(0, yTop); y < bottom; y++) {
				RGB rgb = data.palette.getRGB(data.getPixel(x, y));
				if (Math.abs(rgb.red - target.red) <= 2 && Math.abs(rgb.green - target.green) <= 2
						&& Math.abs(rgb.blue - target.blue) <= 2) {
					last = x;
					break;
				}
			}
		}
		return last;
	}

	/**
	 * Returns the leftmost column holding {@code color}, or {@code -1}. Matches
	 * with a small tolerance against anti-aliasing.
	 */
	private static int firstColumnWith(Image image, Color color) {
		ImageData data = image.getImageData();
		RGB target = color.getRGB();
		for (int x = 0; x < data.width; x++) {
			for (int y = 0; y < data.height; y++) {
				RGB rgb = data.palette.getRGB(data.getPixel(x, y));
				if (Math.abs(rgb.red - target.red) <= 2 && Math.abs(rgb.green - target.green) <= 2
						&& Math.abs(rgb.blue - target.blue) <= 2) {
					return x;
				}
			}
		}
		return -1;
	}

	// ------------------------------------------------------------------ helpers

	/**
	 * A test configuration that colors all text and renders {@code public} in bold.
	 */
	private static SourceViewerConfiguration syntaxColoringConfiguration() {
		return syntaxColoringConfiguration(null);
	}

	private static SourceViewerConfiguration syntaxColoringConfiguration(List<String> scannedDocuments) {
		return new SourceViewerConfiguration() {
			@Override
			public IPresentationReconciler getPresentationReconciler(ISourceViewer sourceViewer) {
				PresentationReconciler reconciler = new PresentationReconciler();
				RuleBasedScanner scanner = new RuleBasedScanner() {
					@Override
					public void setRange(IDocument scannedDocument, int offset, int length) {
						if (scannedDocuments != null) {
							scannedDocuments.add(scannedDocument.get());
						}
						super.setRange(scannedDocument, offset, length);
					}
				};
				Color fg = Display.getCurrent().getSystemColor(SWT.COLOR_DARK_BLUE);
				scanner.setDefaultReturnToken(new Token(new TextAttribute(fg)));
				WordRule publicKeyword = new WordRule(new IWordDetector() {
					@Override
					public boolean isWordStart(char character) {
						return Character.isJavaIdentifierStart(character);
					}

					@Override
					public boolean isWordPart(char character) {
						return Character.isJavaIdentifierPart(character);
					}
				});
				publicKeyword.addWord("public", new Token(new TextAttribute(fg, null, SWT.BOLD)));
				scanner.setRules(new IRule[] { publicKeyword });
				DefaultDamagerRepairer dr = new DefaultDamagerRepairer(scanner);
				reconciler.setDamager(dr, IDocument.DEFAULT_CONTENT_TYPE);
				reconciler.setRepairer(dr, IDocument.DEFAULT_CONTENT_TYPE);
				return reconciler;
			}
		};
	}

	/** A provider that answers only when the test lets it, like a slow editor. */
	private final class PendingProvider implements ICodeMiningProvider {

		@Override
		public CompletableFuture<List<? extends ICodeMining>> provideCodeMinings(ITextViewer textViewer,
				IProgressMonitor monitor) {
			CompletableFuture<List<? extends ICodeMining>> request = new CompletableFuture<>();
			pendingRequests.add(request);
			return request;
		}

		@Override
		public void dispose() {
			// nothing to release
		}
	}

	private static final class CountingAnnotationModel extends AnnotationModel {
		private int iteratorCalls;

		@Override
		public Iterator<Annotation> getAnnotationIterator() {
			iteratorCalls++;
			return super.getAnnotationIterator();
		}

		int getIteratorCalls() {
			return iteratorCalls;
		}

		void resetIteratorCalls() {
			iteratorCalls = 0;
		}
	}

	private void installCodeMinings(ICodeMiningProvider... providers) {
		viewer.setCodeMiningProviders(providers);
		AnnotationPainter painter = new AnnotationPainter(viewer, null);
		viewer.setCodeMiningAnnotationPainter(painter);
		viewer.addPainter(painter);
	}

	private IStatus open(String source) {
		return open(source, MODE);
	}

	private IStatus open(String source, UnifiedDiffMode mode) {
		return UnifiedDiffManager.open(viewer, document, model, null, source, mode, null, null, null, null,
				MergeViewerContentProvider.LEFT_CONTRIBUTOR, MergeViewerContentProvider.RIGHT_CONTRIBUTOR, true,
				CONTEXT_LINES);
	}

	/**
	 * Lets the other provider answer every request made so far, once the fold
	 * listener had its turn and cancelled the requests it supersedes.
	 */
	private void answerPendingRequests() {
		waitForPendingWork();
		List<CompletableFuture<List<? extends ICodeMining>>> requests = new ArrayList<>(pendingRequests);
		pendingRequests.clear();
		for (CompletableFuture<List<? extends ICodeMining>> request : requests) {
			request.complete(List.of());
		}
		waitForPendingWork();
	}

	private List<ICodeMining> provide() throws Exception {
		return new ArrayList<>(
				provider.provideCodeMinings(viewer, new NullProgressMonitor()).get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
	}

	/**
	 * One overlay mining per diff, showing that very diff, and one expander per
	 * collapsed region, anchored to the first line after it.
	 */
	private void assertMinings(List<ICodeMining> minings, List<UnifiedDiff> diffs) {
		List<UnifiedDiff> shown = new ArrayList<>();
		List<Integer> expanders = new ArrayList<>();
		for (ICodeMining mining : minings) {
			if (mining instanceof UnifiedDiffLineHeaderCodeMining overlay) {
				shown.add(overlay.getUnifiedDiff());
			} else if (mining instanceof UnifiedDiffFooterCodeMining footer) {
				shown.add(footer.getUnifiedDiff());
			} else if (mining instanceof FoldedRegionCodeMining expander) {
				expanders.add(Integer.valueOf(expander.getPosition().getOffset()));
			} else {
				fail("unexpected mining " + mining);
			}
		}
		assertThat(shown).as("one overlay mining per shown diff").containsExactlyInAnyOrderElementsOf(diffs);
		assertThat(expanders).as("one band per region, wherever its state puts it")
				.containsExactlyInAnyOrderElementsOf(allRegions().stream().map(this::expectedAnchorOf).toList());
	}

	/**
	 * Where the band of a region belongs, in either state. A collapsed region keeps
	 * its own first line visible as the fold's caption, so the line after the region
	 * is the one line that is visible whether the region is collapsed or not, and
	 * anchoring there keeps the band still while the user toggles it.
	 */
	private Integer expectedAnchorOf(FoldRegion region) {
		try {
			int lastLine = document
					.getLineOfOffset(region.position().getOffset() + region.position().getLength() - 1);
			return Integer.valueOf(document.getLineOffset(lastLine + 1));
		} catch (BadLocationException e) {
			return fail("the region reaches past the document", e);
		}
	}

	/** An unchanged-region fold and whether it is currently collapsed. */
	private record FoldRegion(Position position, boolean collapsed) {
	}

	/** Every unchanged-region fold of the viewer, collapsed or expanded. */
	private List<FoldRegion> allRegions() {
		List<FoldRegion> result = new ArrayList<>();
		ProjectionAnnotationModel projectionModel = viewer.getProjectionAnnotationModel();
		for (Iterator<Annotation> it = projectionModel.getAnnotationIterator(); it.hasNext();) {
			Annotation annotation = it.next();
			if (annotation instanceof ProjectionAnnotation fold) {
				result.add(new FoldRegion(projectionModel.getPosition(annotation), fold.isCollapsed()));
			}
		}
		return result;
	}

	/** Waits until the framework attached exactly the minings of the diffs and regions. */
	private void waitForAttachedMinings(List<UnifiedDiff> diffs, int regions) {
		waitUntil(() -> {
			List<UnifiedDiff> shown = new ArrayList<>();
			int expanders = 0;
			for (ICodeMining mining : attachedMinings()) {
				if (mining instanceof UnifiedDiffLineHeaderCodeMining overlay) {
					shown.add(overlay.getUnifiedDiff());
				} else if (mining instanceof UnifiedDiffFooterCodeMining footer) {
					shown.add(footer.getUnifiedDiff());
				} else if (mining instanceof FoldedRegionCodeMining) {
					expanders++;
				}
			}
			return shown.size() == diffs.size() && shown.containsAll(diffs) && diffs.containsAll(shown)
					&& expanders == regions;
		}, () -> "the minings of " + diffs.size() + " diffs and " + regions
				+ " regions are attached, but the model holds " + attachedMinings());
	}

	private List<ICodeMining> attachedMinings() {
		List<ICodeMining> result = new ArrayList<>();
		for (Iterator<Annotation> it = model.getAnnotationIterator(); it.hasNext();) {
			if (it.next() instanceof AbstractInlinedAnnotation inlined) {
				result.addAll(inlined.getMinings());
			}
		}
		return result;
	}

	private Annotation attachedMiningAnnotationOf(UnifiedDiff diff) {
		for (Iterator<Annotation> it = model.getAnnotationIterator(); it.hasNext();) {
			Annotation annotation = it.next();
			if (annotation instanceof AbstractInlinedAnnotation inlined) {
				for (ICodeMining mining : inlined.getMinings()) {
					if (mining instanceof UnifiedDiffLineHeaderCodeMining overlay && overlay.getUnifiedDiff() == diff) {
						return annotation;
					}
				}
			}
		}
		return fail("no mining is attached for the diff on line " + diff.leftStart);
	}

	private boolean hasAnnotationCovering(String typeSuffix, int offset) {
		for (Iterator<Annotation> it = model.getAnnotationIterator(); it.hasNext();) {
			Annotation annotation = it.next();
			Position position = model.getPosition(annotation);
			String type = annotation.getType();
			if (type != null && type.endsWith(typeSuffix) && position != null && position.getOffset() <= offset
					&& offset < position.getOffset() + position.getLength()) {
				return true;
			}
		}
		return false;
	}

	private List<Position> collapsedRegions() {
		List<Position> result = new ArrayList<>();
		ProjectionAnnotationModel projectionModel = viewer.getProjectionAnnotationModel();
		for (Iterator<Annotation> it = projectionModel.getAnnotationIterator(); it.hasNext();) {
			Annotation annotation = it.next();
			if (annotation instanceof ProjectionAnnotation fold && fold.isCollapsed()) {
				result.add(projectionModel.getPosition(annotation));
			}
		}
		return result;
	}

	private void waitUntil(BooleanSupplier condition, Supplier<String> what) {
		long deadline = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS);
		while (!condition.getAsBoolean()) {
			if (System.currentTimeMillis() > deadline) {
				fail("timed out waiting until " + what.get());
			}
			if (!display.readAndDispatch()) {
				try {
					Thread.sleep(10);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
					fail("interrupted");
				}
			}
		}
	}

	private void waitForPendingWork() {
		while (display.readAndDispatch()) {
			// keep going until the queue is empty
		}
	}

	/** The document with the given lines changed, as the other side of the diff. */
	private String withChangedLines(int... lines) {
		String content = document.get();
		for (int line : lines) {
			content = content.replace("line " + line + "\n", "line " + line + " changed\n");
		}
		return content;
	}

	/** The diffs the manager would record for the given changed lines. */
	private List<UnifiedDiff> diffsOnLines(int... lines) throws BadLocationException {
		List<UnifiedDiff> diffs = new ArrayList<>();
		for (int line : lines) {
			int offset = document.getLineOffset(line);
			int length = document.getLineLength(line);
			diffs.add(new UnifiedDiff(document, offset, offset + length, document.get(offset, length), document,
					offset, offset + length + 8, "line " + line + " changed\n", diffs, MODE));
		}
		return diffs;
	}

	private static IDocument numberedLines(int count) {
		StringBuilder content = new StringBuilder();
		for (int i = 0; i < count; i++) {
			content.append("line ").append(i).append('\n');
		}
		return new Document(content.toString());
	}

	/**
	 * Replaces the viewer's document mid-test. Disconnects the undo manager from
	 * the old document, connects it to the new one, and re-wires the viewer.
	 */
	private void switchToDocument(IDocument newDocument) {
		switchToDocument(newDocument, new AnnotationModel());
	}

	private void switchToDocument(IDocument newDocument, IAnnotationModel newModel) {
		DocumentUndoManagerRegistry.disconnect(document);
		document = newDocument;
		model = newModel;
		viewer.setDocument(document, model);
		DocumentUndoManagerRegistry.connect(document);
		installCodeMinings(provider);
	}
}
