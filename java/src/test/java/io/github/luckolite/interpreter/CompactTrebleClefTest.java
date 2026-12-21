// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public final class CompactTrebleClefTest {
    private static final int W = 280, H = 180, TOP = 50, GAP = 16, BOTTOM = TOP + 4 * GAP;
    private static final int LEFT = 106, TOP_OF_GLYPH = 48, RIGHT = 136, FOOT = 128;

    @Test
    public void completeStaffAndCompactTrebleLoopsCorroborateTheChange() {
        var page = new Scene();
        assertTrue(page.matches());
    }

    @Test
    public void openingEitherLoopOrRemovingPrintedRailsWithholdsTheChange() {
        var cut = new Scene();
        cut.paper(123, 54, 128, 56);
        assertFalse(cut.matches());
        var missing = new Scene();
        missing.paper(145, TOP + 2 * GAP, 230, TOP + 2 * GAP);
        assertFalse(missing.matches());
    }

    @Test
    public void cannotBorrowAnOverlappingNotehead() {
        var page = new Scene();
        page.ink(121, 97, 122, 98, OmrMeasurePostProcessor.NOTEHEAD);
        assertFalse(page.matches());
    }


    @Test
    public void splitReturnCueNeedsTheSeparateCrownAndPrintedBarline() {
        var page = new Scene();
        page.paper(108, 85, 110, 89);
        page.ink(120, 38, 127, 47, OmrMeasurePostProcessor.SYMBOL);
        assertFalse(page.returnCue());
        page.ink(146, TOP, 148, BOTTOM, OmrMeasurePostProcessor.STAFF);
        assertTrue(page.returnCue());
        assertFalse(page.matches());
        page.paper(120, 38, 127, 47);
        assertFalse(page.returnCue());
    }

    @Test
    public void reducedTrebleLoopUsesThePrintedSymbolWallAndCurl() {
        var page = new Scene();
        page.ink(121, 55, 122, 71, OmrMeasurePostProcessor.SYMBOL);
        page.ink(112, 122, 123, 127, OmrMeasurePostProcessor.CLEF_OR_KEY);
        assertTrue(page.reduced());
        page.paper(132, 59, 133, 64);
        assertFalse(page.reduced());
    }

    @Test
    public void rejectsANoteheadInsideTheReducedClefBody() {
        var page = new Scene();
        page.ink(112, 122, 123, 127, OmrMeasurePostProcessor.CLEF_OR_KEY);
        page.ink(134, 120, 136, 127, OmrMeasurePostProcessor.NOTEHEAD);
        assertTrue(page.reduced());
        page.ink(121, 97, 122, 98, OmrMeasurePostProcessor.NOTEHEAD);
        assertFalse(page.reduced());
    }

    @Test public void staffCutCrownNeedsPrintedLoopsTailAndClearOwners() {
        var page = new Scene();
        int clef = OmrMeasurePostProcessor.CLEF_OR_KEY;
        page.ink(112, 122, 123, 136, clef);
        page.ink(123, 117, 126, 135, clef);
        page.ink(110, 84, 114, 109, clef);
        page.ink(121, 56, 124, 82, clef);
        assertTrue(page.clipped());
        page.paper(127, 54, 130, 55);
        assertFalse(page.clipped());
        page.ink(127, 54, 130, 55, clef);
        page.ink(120, 88, 122, 91, OmrMeasurePostProcessor.NOTEHEAD);
        assertFalse(page.clipped());
        page.paper(120, 88, 122, 91);
        page.paper(106, 121, 136, 138);
        assertFalse(page.clipped());
    }

    @Test public void smallChangeInsideTheStaffNeedsBothLoopsAndBarline() {
        var page = new Scene();
        int clef = OmrMeasurePostProcessor.CLEF_OR_KEY;
        page.paper(LEFT, TOP_OF_GLYPH, RIGHT, 136);
        page.frame(121, 61, 133, 75, clef);
        page.frame(108, 86, 123, 108, clef);
        page.frame(124, 94, 135, 108, clef);
        page.ink(120, 75, 123, 123, clef);
        page.ink(106, 86, 112, 108, clef);
        page.ink(115, 77, 125, 85, clef);
        page.ink(112, 119, 123, 126, clef);
        assertFalse(page.small());
        page.ink(148, TOP, 150, BOTTOM, OmrMeasurePostProcessor.STAFF);
        assertTrue(page.small());
        // The fitted staff position is fractional, the mask bounds are integer pixels.
        assertTrue(CompactTrebleClef.matches(page.labels, page.gray, W, H,
                LEFT, 60, RIGHT, 125, BOTTOM - .75f, GAP));
        assertFalse(CompactTrebleClef.matches(page.labels, page.gray, W, H,
                LEFT, 61, RIGHT, 125, BOTTOM - .75f, GAP));
        page.paper(121, 65, 122, 66);
        assertTrue(page.small());
        page.paper(121, 64, 122, 69);
        assertFalse(page.small());
    }

    private static final class Scene {
        final byte[] gray = new byte[W * H], labels = new byte[W * H];

        Scene() {
            Arrays.fill(gray, (byte) 255);
            for (int i = 0; i < 5; i++)
                ink(18, TOP + i * GAP, W - 18, TOP + i * GAP, OmrMeasurePostProcessor.STAFF);
            int clef = OmrMeasurePostProcessor.CLEF_OR_KEY;
            frame(121, 54, 133, 72, clef);
            frame(108, 82, 124, 109, clef);
            frame(125, 94, 135, 109, clef);
            ink(123, TOP_OF_GLYPH, 124, FOOT, clef);
            ink(LEFT, 96, 108, 101, clef);
            ink(135, 100, RIGHT, 103, clef);
        }

        boolean matches() {
            return CompactTrebleClef.matches(
                    labels, gray, W, H, LEFT, TOP_OF_GLYPH, RIGHT, FOOT, BOTTOM, GAP);
        }

        boolean small() {
            return CompactTrebleClef.matches(
                    labels, gray, W, H, LEFT, 58, RIGHT, 125, BOTTOM, GAP);
        }

        boolean clipped() {
            return CompactTrebleClef.matchesRuleClosedReduced(
                    labels, gray, W, H, LEFT, 56, RIGHT, 137, BOTTOM, GAP);
        }

        boolean reduced() {
            return CompactTrebleClef.matchesReduced(
                    labels, gray, W, H, LEFT, TOP_OF_GLYPH, RIGHT, FOOT, BOTTOM, GAP);
        }

        boolean returnCue() {
            return CompactTrebleClef.matchesReturnCue(
                    labels, gray, W, H, LEFT, TOP_OF_GLYPH, RIGHT, FOOT, BOTTOM, GAP);
        }

        void frame(int left, int top, int right, int bottom, int label) {
            ink(left, top, right, top + 1, label);
            ink(left, bottom - 1, right, bottom, label);
            ink(left, top, left + 1, bottom, label);
            ink(right - 1, top, right, bottom, label);
        }

        void ink(int left, int top, int right, int bottom, int label) {
            for (int y = top; y <= bottom; y++)
                for (int x = left; x <= right; x++) {
                    gray[y * W + x] = 0;
                    labels[y * W + x] = (byte) label;
                }
        }

        void paper(int left, int top, int right, int bottom) {
            for (int y = top; y <= bottom; y++)
                for (int x = left; x <= right; x++) gray[y * W + x] = (byte) 255;
        }
    }

    @Test
    public void shortClefNeedsItsReturnAndBothStaggeredSharps() {
        int w = 360, h = 288;
        var page = new Scene();
        page.ink(112, 122, 123, 127, OmrMeasurePostProcessor.CLEF_OR_KEY);
        byte[] labels = new byte[w * h], ink = new byte[w * h];
        Arrays.fill(ink, (byte) 255);
        for (int y = 0; y < H; y++) {
            System.arraycopy(page.gray, y * W, ink, y * w, W);
            System.arraycopy(page.labels, y * W, labels, y * w, W);
        }
        int x = 192;
        for (int i = 0; i < 2; i++) {
            int ax = x - 21 - i * GAP, ay = BOTTOM - GAP / 2 + i * GAP;
            for (int j : new int[]{-4, 4})
                for (int y = ay - 21; y <= ay + 21; y++)
                    Arrays.fill(ink, y * w + ax + j, y * w + ax + j + 2, (byte) 0);
            for (int j : new int[]{-5, 5})
                for (int y = ay + j - 1; y <= ay + j + 1; y++)
                    Arrays.fill(ink, y * w + ax - 7, y * w + ax + 8, (byte) 0);
        }
        for (int control = 0; control < 6; control++) {
            var notes = new java.util.ArrayList<ScoreNoteEvent>();
            var bass = new ScoreNoteEvent(0, .1f, 3, 1, 2, .3f, false, 0, 1, 2, 0)
                    .withClef(ScoreNoteEvent.CLEF_BASS);
            notes.add(bass);
            for (int step : new int[]{5, -4, 1, -1})
                notes.add(new ScoreNoteEvent(0, (float) x / w, step, 1, 2,
                        (BOTTOM - step * GAP / 2f) / h, false, 0, 0, step == 1 ? 1 : 2, 1)
                        .withStemDirection(1)
                        .withClef(control == 5 ? ScoreNoteEvent.CLEF_BASS : ScoreNoteEvent.CLEF_UNKNOWN));
            notes.add(bass.withPositionInMeasure(.86f).withClef(control == 4 ? 30 : 18));
            byte[] raw = ink.clone();
            if (control == 1) Arrays.fill(raw, 46 * w, 77 * w, (byte) 255);
            if (control == 2 || control == 3) {
                int cx = x - 21 - (control - 2) * GAP;
                for (int y = 78; y <= 148; y++) Arrays.fill(raw, y * w + cx - 7, y * w + cx + 8, (byte) 255);
            }
            var score = new ScorePageInterpretation(java.util.List.of(new MeasureRegion(0, 1, 0, 1)),
                    notes, 1, java.util.List.of(), java.util.List.of());
            var marks = new java.util.ArrayList<SourceLocalAccidental.ProvedMark>();
            var result = PrintedAccidentalSpineRecovery.reconcileSpacedThirds(
                    score, labels, raw, ink, w, h, marks::add);
            assertEquals("control " + control, control == 0 || control == 5 ? 2 : 0, marks.size());
            if (control == 0 || control == 5) {
                for (int i = 1; i <= 4; i++) assertEquals(30, result.notes().get(i).clefBottomDiatonic());
                assertEquals(1, result.notes().get(4).writtenAccidental());
                assertSame(notes.get(5), result.notes().get(5));
            } else assertSame(score, result);
        }
    }
}
