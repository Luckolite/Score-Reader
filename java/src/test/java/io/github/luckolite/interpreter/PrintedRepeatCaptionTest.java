// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.junit.Test;

public class PrintedRepeatCaptionTest {
    private static final int WIDTH = 800;
    private static final int HEIGHT = 300;
    private static final List<List<Integer>> PITCHES =
            List.of(List.of(30, 31, 29), List.of(27, 28, 29), List.of(33, 29), List.of(28, 26));
    private static final List<ScorePageTimeline.PageRange> ARRANGEMENTS =
            List.of(new ScorePageTimeline.PageRange(0, 1), new ScorePageTimeline.PageRange(1, 2));

    @Test
    public void exactEngravedPassageSuppliesTheNumberedEndings() {
        var result = resolve(captionPage(false), PITCHES);
        var rows = result.get(0).directions();
        assertEquals(4, rows.size());
        assertEquals(4, result.get(0).resolvedIds().size());
        var plan = ScoreNavigationPlan.create(4, rows);
        var visits = new ArrayList<Integer>();
        for (int i = 0; i < plan.measureCount(); i++) visits.add(plan.sourceMeasure(i));
        assertEquals(List.of(0, 1, 2, 0, 1, 2, 0, 1, 3), visits);
        assertTrue(rows.stream().allMatch(d -> d.details().evidence().size() == 2));
    }

    @Test
    public void incompleteCaptionsAndUnrelatedMelodyStayUnresolved() {
        assertTrue(resolve(captionPage(true), PITCHES).isEmpty());
        assertTrue(resolve(captionPage(false),
                List.of(PITCHES.get(0), List.of(27, 28, 30), PITCHES.get(2), PITCHES.get(3))).isEmpty());
    }

    @Test
    public void ignoresCaptionAwayFromItsBarAndOrdinaryProse() {
        var bar = new MeasureRegion(.1f, .3f, .28f, .70f);
        var staff = new PlayingTechniqueDetector.Staff(100, 164, 16, 0, 1);
        var page = new ScorePageInterpretation(
                List.of(bar), List.of(), 1, List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of());
        var gray = new byte[WIDTH * HEIGHT];
        java.util.Arrays.fill(gray, (byte) 255);
        var annotated = PrintedRepeatNavigation.apply(page, List.of(
                new PlayingTechniqueDetector.Word("The Ending", .104f, .2f, .2f, .25f),
                new PlayingTechniqueDetector.Word("Ending", .157f, .2f, .22f, .25f),
                new PlayingTechniqueDetector.Word("Repeat Start", .104f, .2f, .24f, .25f)),
                List.of(staff), gray, WIDTH, HEIGHT, 0);
        assertEquals(List.of("Repeat Start"), annotated.expressiveEvents().stream()
                .map(ScoreExpressiveEvent::qualifierText).toList());
        assertTrue(annotated.playbackDirections().isEmpty());
    }

    private static List<PrintedRepeatDocument.Result> resolve(
            ScorePageInterpretation target, List<List<Integer>> targetPitches) {
        var donor = page(List.of(), List.of(
                direction(0, ScorePlaybackDirection.Kind.REPEAT_START, "", List.of(), -1),
                direction(3, ScorePlaybackDirection.Kind.REPEAT_END, "", List.of(), -1),
                direction(2, ScorePlaybackDirection.Kind.ENDING, "1., 2.", List.of(1, 2), 3),
                direction(3, ScorePlaybackDirection.Kind.ENDING, "3.", List.of(3), 4)));
        var projected = PrintedRepeatDocument.resolveCaptionRoutes(
                List.of(donor, target), ARRANGEMENTS, page -> page == 0 ? PITCHES : targetPitches);
        if (projected.isEmpty()) return List.of();
        return List.of(PrintedRepeatDocument.validatedCaptionPlayback(projected,
                ARRANGEMENTS.get(1), new int[] {0, 0}, List.of(), 4, new ScoreMeterMap(3, List.of())));
    }

    private static ScorePageInterpretation captionPage(boolean omitFirstEnding) {
        var events = new ArrayList<>(List.of(caption(0, "Repeat Start"),
                caption(3, "Repeat End"), caption(3, "Ending")));
        if (!omitFirstEnding) events.add(caption(2, "Ending"));
        return page(events, List.of());
    }

    private static ScorePageInterpretation page(
            List<ScoreExpressiveEvent> events, List<ScorePlaybackDirection> directions) {
        return new ScorePageInterpretation(
                Collections.nCopies(4, new MeasureRegion(.1f, .9f, .1f, .9f)), List.of(), 1,
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), directions, events);
    }

    private static ScoreExpressiveEvent caption(int bar, String text) {
        String id = PrintedRepeatNavigation.CAPTION_ID + "1:" + text + ":" + bar;
        return new ScoreExpressiveEvent(id, ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION,
                Optional.of(new ScoreAnchor(bar, 0)), Optional.empty(), ScoreExpressiveEvent.Scope.UNRESOLVED,
                0, 1, Optional.empty(), ScoreExpressiveEvent.Strength.UNSPECIFIED, text,
                List.of(new ScoreExpressiveEvent.Evidence(
                        PrintedRepeatNavigation.CAPTION_SOURCE + id, 1, .2f, 0, 1, text)));
    }

    private static ScorePlaybackDirection direction(
            int bar, ScorePlaybackDirection.Kind kind, String text, List<Integer> passes, int end) {
        String id = "printed-repeat:0:0:3:" + kind + ":" + bar;
        return new ScorePlaybackDirection(bar, kind, new ScorePlaybackDirection.Details(
                0, id, "", "", "printed-repeat:0:0:3", 3, passes,
                end < 0 ? Optional.empty() : Optional.of(new ScoreAnchor(end, 0)),
                ScorePlaybackDirection.AfterJumpRepeats.DEFAULT, text,
                List.of(new ScoreExpressiveEvent.Evidence(id, 0, .2f, 0, 1, text))));
    }

    @Test public void interiorVampLocallyLimitsAnUnpairedClosingSign() {
        var bars = java.util.List.of(new MeasureRegion(.10f, .34f, .38f, .66f),
                new MeasureRegion(.35f, .58f, .38f, .66f),
                new MeasureRegion(.59f, .88f, .38f, .66f));
        var staffs = java.util.List.of(new PlayingTechniqueDetector.Staff(44, 84, 10, 0, 1));
        var repeat = new java.util.ArrayList<>(java.util.List.of(
                new PrintedRepeatGlyphs.Mark(3, true, .88f, 0, 1)));
        byte[] gray = new byte[400 * 120];
        java.util.Arrays.fill(gray, (byte) 255);
        var words = java.util.List.of(new PlayingTechniqueDetector.Word("Vamp", .36f, .305f, .43f, .34f));
        assertEquals(3, PrintedRepeatNavigation.resolveVampOpenings(repeat, words, staffs,
                bars, gray, 400, 120));
        assertEquals(1, repeat.size());
        assertEquals(Integer.MAX_VALUE, PrintedRepeatNavigation.resolveVampOpenings(repeat,
                java.util.List.of(new PlayingTechniqueDetector.Word("Vamp", .13f, .01f, .21f, .04f)),
                staffs, bars, gray, 400, 120));
    }

    private static PrintedRepeatNavigation.Result vamp(boolean wrapped, boolean dots, String caption) {
        return vamp(wrapped, dots, caption, 1, null);
    }

    private static PrintedRepeatNavigation.Result vamp(boolean wrapped, boolean dots, String caption,
            int closingStaves, PlayingTechniqueDetector.Word extra) {
        var bars = List.of(new MeasureRegion(.1f, .35f, .14f, .39f),
                new MeasureRegion(.35f, .6f, .14f, .39f),
                wrapped ? new MeasureRegion(.1f, .6f, .6f, .9f) : new MeasureRegion(.6f, .9f, .14f, .39f));
        var staffs = List.of(new PlayingTechniqueDetector.Staff(60, 100, 10, 0, 1),
                new PlayingTechniqueDetector.Staff(200, 240, 10, 0, 1));
        var signs = new ArrayList<>(List.of(new PrintedRepeatGlyphs.Mark(3, true, .6f, 0, closingStaves)));
        var words = new ArrayList<>(List.of(new PlayingTechniqueDetector.Word(caption, .36f, .12f, .43f, .18f)));
        if (extra != null) words.add(extra);
        byte[] ink = new byte[800 * 300];
        java.util.Arrays.fill(ink, (byte) 255);
        for (int y = 60; y <= 100; y += 10)
            java.util.Arrays.fill(ink, y * 800 + 80, y * 800 + 480, (byte) 0);
        for (int y = 60; y <= 100; y++) {
            java.util.Arrays.fill(ink, y * 800 + 277, y * 800 + 283, (byte) 0);
            java.util.Arrays.fill(ink, y * 800 + 287, y * 800 + 289, (byte) 0);
        }
        if (dots) for (int y : new int[]{74, 75, 76, 84, 85, 86})
            java.util.Arrays.fill(ink, y * 800 + 294, y * 800 + 299, (byte) 0);
        int limit = PrintedRepeatNavigation.resolveVampOpenings(signs, words, staffs, bars, ink, 800, 300);
        return PrintedRepeatNavigation.assemble(signs, List.of(), 0, true, limit);
    }

    @Test public void captionAndDotEvidenceSurviveSystemBreaks() {
        for (boolean wrapped : List.of(false, true)) {
            var result = vamp(wrapped, true, "Vamp");
            assertTrue(result.unresolved().isEmpty());
            var plan = ScoreNavigationPlan.create(3, result.directions());
            assertEquals(5, plan.measureCount());
            assertEquals(1, plan.sourceMeasure(3));
        }
    }

    @Test public void unsupportedInteriorCueCannotSendPlaybackToTheBeginning() {
        for (boolean wrapped : List.of(false, true)) {
            var result = vamp(wrapped, false, "Vamp");
            assertTrue(result.directions().isEmpty());
            assertTrue(!result.unresolved().isEmpty());
        }
    }

    @Test public void unrelatedCaptionPreservesBackwardOnlyShorthand() {
        var result = vamp(true, false, "Piano");
        assertEquals(6, ScoreNavigationPlan.create(3, result.directions()).measureCount());
    }

    @Test public void aChangingRosterDoesNotProveAMissingRepeatStart() {
        var result = vamp(true, true, "Vamp.", 2, null);
        assertTrue(result.directions().isEmpty());
        assertTrue(!result.unresolved().isEmpty());
    }

    @Test public void repeatedCaptionReadsAgreeButCompetingStartsStayUnresolved() {
        var copy = new PlayingTechniqueDetector.Word("VAMP", .36f, .12f, .43f, .18f);
        var repeated = vamp(false, true, "Vamp.", 1, copy);
        assertEquals(5, ScoreNavigationPlan.create(3, repeated.directions()).measureCount());
        var different = new PlayingTechniqueDetector.Word("Vamp", .61f, .12f, .74f, .18f);
        var conflict = vamp(false, true, "Vamp", 1, different);
        assertTrue(conflict.directions().isEmpty());
        assertTrue(!conflict.unresolved().isEmpty());
    }

    @Test public void newlyProvedCloseReconsidersInteriorCueBeforeImplicitOpening() {
        var bars = List.of(new MeasureRegion(.1f, .35f, .14f, .39f),
                new MeasureRegion(.35f, .6f, .14f, .39f),
                new MeasureRegion(.6f, .9f, .14f, .39f),
                new MeasureRegion(.1f, .6f, .6f, .9f));
        var staffs = List.of(new PlayingTechniqueDetector.Staff(60, 100, 10, 0, 1),
                new PlayingTechniqueDetector.Staff(200, 240, 10, 0, 1));
        var alternate = List.of(new PrintedEndingBrackets.Mark(2, 3, List.of(1), "1.", .6f, 0, 1),
                new PrintedEndingBrackets.Mark(3, 4, List.of(2), "2.", .1f, 0, 1));
        byte[] ink = new byte[WIDTH * HEIGHT];
        java.util.Arrays.fill(ink, (byte) 255);
        for (String text : List.of("Piano", "Vamp")) {
            var pending = new ArrayList<>(List.of(new PrintedRepeatGlyphs.Mark(3, true, .9f, 0, 1)));
            var words = List.of(new PlayingTechniqueDetector.Word(text, .36f, .12f, .43f, .18f));
            var result = PrintedRepeatNavigation.recoverPending(new ArrayList<>(), alternate, 0,
                    pending, words, staffs, bars, ink, WIDTH, HEIGHT, 0, true);
            assertTrue(pending.isEmpty());
            // The first ending was already present. Only the neighboring
            // roof is new, so the unpaired close must remain suspended.
            var held = new ArrayList<>(List.of(new PrintedRepeatGlyphs.Mark(3, true, .9f, 0, 1)));
            var other = PrintedRepeatNavigation.recoverPending(new ArrayList<>(), alternate, 1,
                    held, words, staffs, bars, ink, WIDTH, HEIGHT, 0, true);
            assertEquals(1, held.size());
            assertTrue(other.directions().isEmpty());
            if (text.equals("Piano")) {
                assertTrue(result.unresolved().isEmpty());
                assertEquals(List.of(0, 1, 2, 0, 1, 3),
                        ScoreNavigationPlan.create(4, result.directions()).sourceMeasures());
            } else {
                assertTrue(result.directions().isEmpty());
                assertTrue(!result.unresolved().isEmpty());
            }
        }
    }

    @Test public void repeatInTrimmedMarginNeedsBothExposures() {
        var bars = List.of(new MeasureRegion(.375f, .6f, .14f, .39f),
                new MeasureRegion(.6f, .9f, .14f, .39f));
        var staffs = List.of(new PlayingTechniqueDetector.Staff(60, 100, 10, 0, 1));
        byte[] ink = new byte[WIDTH * HEIGHT];
        java.util.Arrays.fill(ink, (byte) 255);
        for (int y = 60; y <= 100; y += 10)
            java.util.Arrays.fill(ink, y * WIDTH + 80, y * WIDTH + 480, (byte) 0);
        for (int y = 60; y <= 100; y++) {
            java.util.Arrays.fill(ink, y * WIDTH + 277, y * WIDTH + 283, (byte) 0);
            java.util.Arrays.fill(ink, y * WIDTH + 287, y * WIDTH + 289, (byte) 0);
        }
        var bare = ink.clone();
        for (int y : new int[]{74, 75, 76, 84, 85, 86})
            java.util.Arrays.fill(ink, y * WIDTH + 294, y * WIDTH + 299, (byte) 0);
        var edges = new ArrayList<>(List.of(new PrintedRepeatGlyphs.Mark(2, true, .9f, 0, 1)));
        PrintedRepeatNavigation.recoverFramedEdges(edges, bars, List.of(), staffs, ink, bare, WIDTH, HEIGHT);
        assertEquals(1, edges.size());
        PrintedRepeatNavigation.recoverFramedEdges(edges, bars, List.of(), staffs, ink, ink.clone(), WIDTH, HEIGHT);
        var result = PrintedRepeatNavigation.assemble(edges, List.of(), 0, false);
        assertEquals(List.of(0, 1, 0, 1), ScoreNavigationPlan.create(2, result.directions()).sourceMeasures());
    }

    @Test public void paleNumberedRoofsMustAgreeAtAnEstablishedClose() {
        var bars = List.of(new MeasureRegion(.1f, .35f, .14f, .39f),
                new MeasureRegion(.35f, .6f, .14f, .39f),
                new MeasureRegion(.1f, .6f, .6f, .9f));
        var staffs = List.of(new PlayingTechniqueDetector.Staff(60, 100, 10, 0, 1),
                new PlayingTechniqueDetector.Staff(200, 240, 10, 0, 1));
        var signs = List.of(new PrintedRepeatGlyphs.Mark(0, false, .1f, 0, 1),
                new PrintedRepeatGlyphs.Mark(2, true, .6f, 0, 1));
        byte[] ink = new byte[WIDTH * HEIGHT];
        java.util.Arrays.fill(ink, (byte) 255);
        for (int i : List.of(0, 1)) {
            int left = i == 0 ? 280 : 80;
            int y = i == 0 ? 26 : 166;
            java.util.Arrays.fill(ink, y * WIDTH + left, y * WIDTH + 481, (byte) 186);
            for (int d = 0; d <= 16; d++) {
                ink[(y + d) * WIDTH + left] = (byte) 186;
                if (i == 0) ink[(y + d) * WIDTH + 480] = (byte) 186;
            }
        }
        var first = new PlayingTechniqueDetector.Word("1.", .36f, .1f, .38f, .14f);
        var second = new PlayingTechniqueDetector.Word("2.", .11f, .57f, .13f, .61f);
        var contrary = new PlayingTechniqueDetector.Word("3.", .11f, .57f, .13f, .61f);
        var endings = new ArrayList<PrintedEndingBrackets.Mark>();
        var incomplete = ink.clone();
        java.util.Arrays.fill(incomplete, WIDTH * 166, WIDTH * 167, (byte) 255);
        PrintedRepeatNavigation.recoverFaintPairs(bars, staffs, List.of(first, second),
                ink, incomplete, WIDTH, HEIGHT, signs, endings);
        assertTrue(endings.isEmpty());
        PrintedRepeatNavigation.recoverFaintPairs(bars, staffs, List.of(first, second, contrary),
                ink, ink.clone(), WIDTH, HEIGHT, signs, endings);
        assertTrue(endings.isEmpty());
        PrintedRepeatNavigation.recoverFaintPairs(bars, staffs, List.of(first, second),
                ink, ink.clone(), WIDTH, HEIGHT, signs, endings);
        var plan = PrintedRepeatNavigation.assemble(signs, endings, 0, false);
        assertEquals(List.of(0, 1, 0, 2), ScoreNavigationPlan.create(3, plan.directions()).sourceMeasures());
    }
}
