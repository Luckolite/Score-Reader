// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class OpeningEighthMarginTest {
    private static final int W = 180, H = 130;
    private final byte[] gray = new byte[W * H];

    public OpeningEighthMarginTest() {
        Arrays.fill(gray, (byte) 255);
        for (int row = 36; row <= 84; row += 12)
            Arrays.fill(gray, row * W, (row + 1) * W, (byte) 0);
    }

    private void glyph(int x, int y) {
        for (int row = y - 8; row < y; row++)
            Arrays.fill(gray, row * W + x - 7, row * W + x + 3, (byte) 0);
        for (int t = 0; t <= 10; t++) {
            int k = (y + t) * W + x - Math.round(t * .66f);
            gray[k] = gray[k + 1] = 0;
        }
    }

    private int protect(int left, int head) {
        var staff = new OmrMeasurePostProcessor.StaffRun(36, 84, 12, 10, W - 1, List.of(), 0);
        return OmrMeasurePostProcessor.protectOpeningEighth(gray, W, H, staff, 10, left, head);
    }

    @Test public void accidentalAtFirstAttackCannotTrimOffEighth() {
        glyph(63, 60);
        assertTrue(protect(90, 93) < 56);
    }

    @Test public void loweredRestAlsoOwnsTheMargin() {
        glyph(63, 72);
        assertTrue(protect(64, 85) < 56);
    }

    @Test public void flatUprightStaysInHeader() {
        glyph(63, 60);
        for (int y = 39; y <= 60; y++) gray[y * W + 56] = 0;
        assertEquals(90, protect(90, 93));
    }

    @Test public void secondBulbIsNotAnEighth() {
        glyph(63, 60);
        glyph(69, 48);
        assertEquals(90, protect(90, 93));
    }

    @Test public void clefCurlIsTooCloseToStaffEdge() {
        glyph(34, 60);
        assertEquals(58, protect(58, 72));
    }

    @Test public void inkAfterFirstNoteDoesNotMoveOrigin() {
        glyph(63, 60);
        assertEquals(72, protect(72, 56));
    }

    @Test public void ambiguousBodiesDoNotChooseAnOpening() {
        glyph(54, 60);
        glyph(77, 60);
        assertEquals(87, protect(87, 97));
    }

    @Test public void disconnectedTailCannotSupplyRest() {
        glyph(63, 60);
        for (int y = 62; y <= 70; y++)
            Arrays.fill(gray, y * W + 53, y * W + 68, (byte) 255);
        assertEquals(90, protect(90, 93));
    }

    @Test public void undecoratedStaffKeepsMeasuredMargin() {
        assertEquals(90, protect(90, 93));
    }

    private boolean retainedFlag(boolean shoulder, boolean bend, boolean both) {
        for (int y = 60; y <= 92; y++) gray[y * W + 80] = 0;
        for (int y = 89; y <= 95; y++) Arrays.fill(gray, y * W + 73, y * W + 81, (byte) 0);
        if (shoulder) for (int y = 70; y <= 72; y++) Arrays.fill(gray, y * W + 80, y * W + 86, (byte) 0);
        for (int y = 73; y <= 91; y++)
            gray[y * W + (bend && y >= 86 ? 85 : 88)] = 0;
        byte[] raw = gray.clone();
        if (!both) for (int y = 70; y <= 91; y++)
            Arrays.fill(raw, y * W + 81, y * W + 90, (byte) 255);
        var note = new ScoreNoteEvent(0, 76f / W, 1, 0, 1, 92f / H, false, 0, 1, 2, 0, 1, 0, 0, 30)
                .withStemDirection(1);
        var rest = new ScoreRestEvent(0, 87f / W, 80f / H, 18f / H, 0, 1, .5);
        return !PrintedEighthRestRecovery.withoutAttachedFlags(List.of(rest), List.of(note),
                List.of(new MeasureRegion(0, 1, 0, 1)),
                List.of(new SixteenthRestDetector.Staff(60, 96, 9, 0, 1)), gray, raw, W, H).isEmpty();
    }

    @Test public void shoulderBelowRuleCanOwnCompactReturn() {
        Arrays.fill(gray, (byte) 255);
        assertFalse(retainedFlag(true, true, true));
    }

    @Test public void detachedBodyDoesNotBecomeAFlag() {
        Arrays.fill(gray, (byte) 255);
        assertTrue(retainedFlag(false, true, true));
    }

    @Test public void straightStrokeDoesNotBecomeAFlag() {
        Arrays.fill(gray, (byte) 255);
        assertTrue(retainedFlag(true, false, true));
    }

    @Test public void flagCannotRelyOnOnePlane() {
        Arrays.fill(gray, (byte) 255);
        assertTrue(retainedFlag(true, true, false));
    }

    private int quarter(boolean visible, boolean trailing) throws Exception {
        Arrays.fill(gray, (byte) 255);
        glyph(56, 46);
        byte[] source = gray.clone();
        if (!visible) Arrays.fill(source, (byte) 255);
        var notes = new java.util.ArrayList<ScoreNoteEvent>();
        var printed = new java.util.ArrayList<Object>();
        for (int y : new int[] {64, 88}) {
            var n = new ScoreNoteEvent(0, .44f, y == 64 ? 1 : -3, 0, 1, y / (float) H,
                    false, 0, 0, 2, 1, 1, 0, 0, 30).withStemDirection(1).withFollowingRest(.5f);
            notes.add(n);
            printed.add(IncomingTieGridScenes.make("DetectedNote", n,
                    IncomingTieGridScenes.make("Component", 120, 84, 100, y - 5, y + 5, 92f, (float) y), 12f));
        }
        var recovered = new java.util.ArrayList<ScoreRestEvent>();
        var rest = new ScoreRestEvent(0, .85f, 46f / H, 20f / H, 0, 1, .5);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("dyadRestPairs", List.class, List.class,
                List.class, List.class, List.class, byte[].class, byte[].class, byte[].class, int.class, int.class, java.util.Map.class);
        method.setAccessible(true);
        method.invoke(null, printed, notes, List.of(new MeasureRegion(40f / W, 158f / W, 0, 1)),
                trailing ? List.of(rest) : List.of(), recovered, new byte[gray.length], gray, source, W, H, new java.util.IdentityHashMap<>());
        if (!recovered.isEmpty()) for (var n : notes)
            assertEquals(.5, ScoreNoteTiming.beatInMeasure(n, notes, 2f), 1e-6);
        return recovered.size();
    }

    @Test public void quarterDyadBracketedByRests() throws Exception {
        assertEquals(1, quarter(true, true));
    }

    @Test public void quarterDyadRequiresTrailingRest() throws Exception {
        assertEquals(0, quarter(true, false));
    }

    @Test public void quarterDyadRequiresLeadingInkInBothPlanes() throws Exception {
        assertEquals(0, quarter(false, true));
    }

    private List<ScoreRestEvent> anchor(boolean first, boolean aligned, boolean both, boolean visual) throws Exception {
        return anchor(first, aligned, both, visual, 0);
    }

    private List<ScoreRestEvent> anchor(boolean first, boolean aligned, boolean both,
            boolean visual, int rail) throws Exception {
        return anchor(first, aligned, both, visual, rail, false);
    }

    private List<ScoreRestEvent> anchor(boolean first, boolean aligned, boolean both,
            boolean visual, int rail, boolean anchored) throws Exception {
        Arrays.fill(gray, (byte) 255);
        byte[] labels = new byte[gray.length];
        int x = first ? 108 : 34;
        if (visual) glyph(x, 52);
        for (int i = 0; i <= 10; i++)
            labels[(52 + i) * W + x - Math.round(i * .66f)] = OmrMeasurePostProcessor.STEM_OR_REST;
        if (rail != 0) {
            for (int col : new int[] {66, 144})
                for (int row = 31; row <= 94; row++) gray[row * W + col] = 0;
            for (int row = 28; row <= 34; row++)
                Arrays.fill(gray, row * W + 66, row * W + 145, (byte) 0);
        }
        var notes = new java.util.ArrayList<ScoreNoteEvent>();
        var printed = new java.util.ArrayList<Object>();
        for (int center : new int[] {62, 140}) {
            for (int y : new int[] {70, 94}) {
                var n = new ScoreNoteEvent(0, center / (float) W, y == 70 ? 1 : -3, 0, 1,
                        y / (float) H, false, 0, 1, 2, 0, 1, 0, 0, 30).withStemDirection(1);
                if (rail != 0) n = n.withBeamAndStem(anchored ? 3 : 2, 1, 0);
                if (anchored && y == 94) n = n.withPositionInMeasure(n.positionInMeasure() + .034f);
                if (center == 62 && (both || y == 70))
                    n = first ? n.withLeadingRest(.5f) : n.withFollowingRest(.5f);
                notes.add(n);
                printed.add(IncomingTieGridScenes.make("DetectedNote", n,
                        IncomingTieGridScenes.make("Component", 120, center - 8, center + 8, y - 5, y + 5,
                                (float) center, (float) y), 12f));
            }
        }
        var recovered = new java.util.ArrayList<ScoreRestEvent>();
        var rest = new ScoreRestEvent(0, !aligned ? .93f : first ? .19f : .60f, 52f / H, 20f / H, 0, 1, .5);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("dyadRestPairs", List.class, List.class,
                List.class, List.class, List.class, byte[].class, byte[].class, byte[].class, int.class, int.class, java.util.Map.class);
        method.setAccessible(true);
        byte[] raw = gray.clone();
        if (rail == 2) for (int row = 28; row <= 34; row++)
            Arrays.fill(raw, row * W + 76, row * W + 114, (byte) 255);
        var repairs = new java.util.IdentityHashMap<Object, Integer>();
        method.invoke(null, printed, notes, List.of(new MeasureRegion(0, 1, 0, 1)),
                anchored ? List.of(rest, new ScoreRestEvent(0, .19f, 52f / H, 20f / H, 0, 1, .5))
                        : List.of(rest), recovered, labels, gray, raw, W, H, repairs);
        if (rail != 0) {
            boolean accept = rail == 1 && visual && aligned;
            assertEquals(accept ? 4 : 0, repairs.size());
            for (var note : notes) assertEquals(accept ? 1 : anchored ? 3 : 2, note.beamCount());
        }
        if (!recovered.isEmpty() || anchored && !repairs.isEmpty()) for (int i = 0; i < 4; i++)
            assertEquals(i < 2 ? .5 : 1.5, ScoreNoteTiming.beatInMeasure(notes.get(i), notes, 2f), 1e-6);
        return recovered;
    }

    @Test public void twoExistingRestsRequireCorrectPlacementAndSingleBeam() throws Exception {
        assertTrue(anchor(false, true, true, true, 1, true).isEmpty());
        assertTrue(anchor(false, false, true, true, 1, true).isEmpty());
        assertTrue(anchor(false, true, true, true, 2, true).isEmpty());
        assertTrue(anchor(true, true, true, true, 2, true).isEmpty());
    }

    @Test public void extraFlagsNeedBothRestSlotsAndUnbrokenSingleBeam() throws Exception {
        assertEquals(1, anchor(false, true, true, true, 1).size());
        assertEquals(0, anchor(false, true, true, false, 1).size());
        assertEquals(0, anchor(false, true, true, true, 2).size());
    }

    @Test public void retainLeadAndAddOnlyInteriorRest() throws Exception {
        var found = anchor(true, true, true, true);
        assertEquals(1, found.size());
        assertEquals(.60, found.get(0).positionInMeasure(), .02);
    }

    @Test public void retainInteriorAndAddOnlyLeadingRest() throws Exception {
        var found = anchor(false, true, true, true);
        assertEquals(1, found.size());
        assertEquals(.19, found.get(0).positionInMeasure(), .02);
    }

    @Test public void conflictingAnchorPositionAbstains() throws Exception {
        assertTrue(anchor(false, false, true, true).isEmpty());
    }

    @Test public void anchorOnOnlyOneMemberAbstains() throws Exception {
        assertTrue(anchor(true, true, false, true).isEmpty());
    }

    @Test public void restPairNeedsVisibleSecondMember() throws Exception {
        assertTrue(anchor(false, true, true, false).isEmpty());
    }

    private boolean shadedRail(int spacing, int rails, boolean broken) throws Exception {
        return shadedRail(spacing, rails, broken, Math.round(.6f * spacing));
    }

    private boolean shadedRail(int spacing, int rails, boolean broken, int thickness) throws Exception {
        int left = 32, right = 140;
        int y = 84;
        Arrays.fill(gray, (byte) 160);
        for (int x = 0; x < W; x++) {
            int center = Math.round(y + 6f * (x - left) / (right - left));
            for (int line = 1; line <= 4; line++) {
                int row = center - line * spacing;
                for (int i = -1; i <= 1; i++) gray[(row + i) * W + x] = 70;
            }
            if (x < left || x > right || broken && x > 70 && x < 100) continue;
            for (int j = 0; j < rails; j++) {
                int start = center - Math.round((3.5f - .9f * j) * spacing);
                for (int k = 0; k < thickness; k++)
                    gray[(start + k) * W + x] = 35;
            }
        }
        var method = OmrScoreInterpreter.class.getDeclaredMethod("singleBeamCore", byte[].class,
                int.class, int.class, int.class, int.class, float.class, float.class, float.class);
        method.setAccessible(true);
        return (boolean) method.invoke(null, gray, W, H, left, right, (float) y, y + 6f, (float) spacing);
    }

    @Test public void shadedStaffNeedsOneContinuousBeamAtBothResolutions() throws Exception {
        for (int gap : new int[] {12, 16}) {
            assertTrue(shadedRail(gap, 1, false));
            int limit = (int) Math.ceil(.8f * gap);
            assertTrue(shadedRail(gap, 1, false, limit));
            assertFalse(shadedRail(gap, 1, false, limit + 1));
            assertFalse(shadedRail(gap, 0, false));
            assertFalse(shadedRail(gap, 2, false));
            assertFalse(shadedRail(gap, 1, true));
        }
    }

    @Test public void restFootNeedsAnUnbrokenStrokeAndABulbOnBothPlanes() throws Exception {
        for (int gap : new int[]{8, 12, 16}) {
            Arrays.fill(gray, (byte) 255);
            byte[] labels = new byte[gray.length];
            for (int i = 0; i <= 1.6f * gap; i++) {
                int k = (80 - i) * W + 60 + Math.round(.35f * i);
                gray[k] = 0;
                if (i >= 1.2f * gap) {
                    Arrays.fill(gray, k - gap * 2 / 3, k + 2, (byte) 0);
                    Arrays.fill(labels, k - gap * 2 / 3, k + 2, OmrMeasurePostProcessor.SYMBOL);
                }
            }
            var dot = IncomingTieGridScenes.make("Component", 6, 59, 61, 78, 80, 60f, 79f);
            var test = OmrScoreInterpreter.class.getDeclaredMethod("attachedRestFoot", byte[].class,
                    byte[].class, byte[].class, int.class, int.class, dot.getClass(), float.class);
            test.setAccessible(true);
            byte[] raw = gray.clone();
            assertTrue((boolean) test.invoke(null, labels, gray, raw, W, H, dot, (float) gap));
            assertFalse((boolean) test.invoke(null, new byte[gray.length], gray, raw, W, H, dot, (float) gap));
            Arrays.fill(raw, W * 77, W * 78, (byte) 255);
            assertFalse((boolean) test.invoke(null, labels, gray, raw, W, H, dot, (float) gap));
            assertFalse((boolean) test.invoke(null, labels, raw, gray, W, H, dot, (float) gap));
        }
    }

    private int splitSlots(boolean brokenRail, boolean missingTail, boolean conflict) throws Exception {
        return splitSlots(brokenRail, missingTail, conflict, false, false);
    }

    private int splitSlots(boolean brokenRail, boolean missingTail, boolean conflict,
            boolean shaded, boolean empty) throws Exception {
        Arrays.fill(gray, (byte) 255);
        var notes = new java.util.ArrayList<ScoreNoteEvent>();
        var printed = new java.util.ArrayList<Object>();
        int[] xs = {42, 75, 132}, ys = {70, 72, 76};
        for (int k = 0; k < 3; k++) {
            int x = xs[k], y = ys[k];
            for (int row = y - 40; row <= y + 24; row++) {
                int shaft = x + 6 - Math.round((row - y) / 12f);
                Arrays.fill(gray, row * W + shaft - 1, row * W + shaft + 2, (byte) 0);
            }
            for (int j = 0; j < 2; j++) {
                int cx = x - 2 * j, cy = y + 24 * j;
                int beams = k == 2 ? (j == 0 ? 3 : 1) : k == 0 && j == 0 ? 1 : 2;
                var n = new ScoreNoteEvent(0, cx / (float) W, j == 0 ? 1 : -3, 0, 1,
                        cy / (float) H, false, 0, beams, 2, 0, 1, 0, 0, 30).withStemDirection(shaded && j == 1 ? 0 : 1);
                if (j == 0) n = n.withPositionInMeasure(n.positionInMeasure() + .012f);
                notes.add(n);
                printed.add(IncomingTieGridScenes.make("DetectedNote", n,
                        IncomingTieGridScenes.make("Component", 120, cx - 8, cx + 8, cy - 5, cy + 5,
                                (float) cx, (float) cy), 12f));
            }
        }
        for (int row : new int[] {28, 39})
            for (int y = row; y < row + 7; y++) Arrays.fill(gray, y * W + 50, y * W + 86, (byte) 0);
        for (int y = 43; y <= 46; y++) Arrays.fill(gray, y * W + 141, y * W + 150, (byte) 0);
        for (int y = 47; y <= 67; y++) Arrays.fill(gray, y * W + 151, y * W + 154, (byte) 0);
        if (shaded) for (int y = 35; y < 39; y++)
            Arrays.fill(gray, y * W + 53, y * W + 83, (byte) 115);
        byte[] raw = gray.clone();
        if (brokenRail) for (int y = 39; y < 46; y++) Arrays.fill(raw, y * W + 56, y * W + 65, (byte) 255);
        if (missingTail) for (int y = 60; y <= 68; y++) Arrays.fill(raw, y * W + 150, y * W + 155, (byte) 255);
        var rests = List.of(new ScoreRestEvent(0, .1f, .5f, .1f, 0, 1, .5),
                new ScoreRestEvent(0, conflict ? .3f : .6f, .5f, .1f, 0, 1, .5));
        if (empty) rests = List.of();
        var repairs = new java.util.IdentityHashMap<Object, Integer>();
        var method = OmrScoreInterpreter.class.getDeclaredMethod("splitDyadSlots", List.class, List.class,
                MeasureRegion.class, List.class, List.class, byte[].class, byte[].class, int.class, int.class, java.util.Map.class);
        method.setAccessible(true);
        method.invoke(null, printed, notes, new MeasureRegion(0, 1, 0, 1), rests, new java.util.ArrayList<>(),
                gray, raw, W, H, repairs);
        if (!repairs.isEmpty()) for (int i = 0; i < 6; i++) {
            assertEquals(i < 4 ? 2 : 1, notes.get(i).beamCount());
            assertEquals(notes.get(i ^ 1).positionInMeasure(), notes.get(i).positionInMeasure(), 0);
            assertEquals(i < 2 ? .5 : i < 4 ? .75 : 1.5, ScoreNoteTiming.beatInMeasure(notes.get(i), notes, 2f), 1e-6);
        }
        return repairs.size();
    }

    @Test public void splitOpeningRequiresTwoRailsAndDetachedTailOnBothPlanes() throws Exception {
        assertEquals(2, splitSlots(false, false, false));
        assertEquals(0, splitSlots(true, false, false));
        assertEquals(0, splitSlots(false, true, false));
        assertEquals(0, splitSlots(false, false, true));
    }

    @Test public void shadedSplitNeedsBothStemsAndVerifiedRestSlots() throws Exception {
        assertEquals(2, splitSlots(false, false, false, true, false));
        assertEquals(0, splitSlots(true, false, false, true, false));
        assertEquals(0, splitSlots(false, false, false, true, true));
    }

    @Test public void anIsolatedBulbMayBrushTheHeadSearchEdge() {
        glyph(63,60);
        assertTrue(protect(66,68)<56);
        assertEquals(66,protect(66,62));
    }

    @Test public void clippedClefNeedsConfirmedInkBeforeMovingTheRestMargin() {
        var staff = new OmrMeasurePostProcessor.StaffRun(36, 84, 12, 44, W-1, List.of(), 0);
        glyph(68, 60);
        byte[] labels = new byte[gray.length];
        for (int row = 19; row <= 96; row++)
            Arrays.fill(labels, row*W+32, row*W+45, OmrMeasurePostProcessor.CLEF_OR_KEY);
        assertEquals(99, OmrMeasurePostProcessor.protectOpeningEighth(labels, gray, W, H, staff, 44, 99, 101));
        for (int row = 19; row <= 96; row++)
            Arrays.fill(gray, row*W+32, row*W+45, (byte) 0);
        assertTrue(OmrMeasurePostProcessor.protectOpeningEighth(labels, gray, W, H, staff, 44, 99, 101) < 60);
        assertEquals(99, OmrMeasurePostProcessor.protectOpeningEighth(labels, gray, W, H, staff, 44, 99, 65));
        Arrays.fill(labels, 0, W*34, (byte) 0);
        assertEquals(99, OmrMeasurePostProcessor.protectOpeningEighth(labels, gray, W, H, staff, 44, 99, 101));
    }

    @Test public void detachedRuleRequiresAnEighthAndUnbrokenBlankSpaceBelowIt() {
        glyph(68,60);
        assertTrue(SixteenthRestDetector.detachedEighthRule(gray,W,H,59,75,84,12));
        gray[77*W+62] = 0;
        assertFalse(SixteenthRestDetector.detachedEighthRule(gray,W,H,59,75,84,12));
        gray[77*W+62] = (byte)255;
        glyph(74,48);
        assertFalse(SixteenthRestDetector.detachedEighthRule(gray,W,H,59,75,84,12));
    }

    @Test public void aFooterBelowTheClefCannotReopenTheHeader() {
        byte[] labels = new byte[W * H];
        for (int y = 20; y < 98; y++) {
            Arrays.fill(labels, y * W + 34, y * W + 50, OmrMeasurePostProcessor.CLEF_OR_KEY);
            Arrays.fill(gray, y * W + 34, y * W + 50, (byte) 0);
        }
        for (int y = 124; y < 130; y++)
            Arrays.fill(labels, y * W + 10, y * W + 21, OmrMeasurePostProcessor.NOTEHEAD);
        for (int y = 69; y < 82; y++)
            Arrays.fill(labels, y * W + 89, y * W + 101, OmrMeasurePostProcessor.NOTEHEAD);
        assertEquals(89, OmrMeasurePostProcessor.beforeOpeningClef(labels, gray, W, H,
                10, 10, 110, 64, 10, 129, 84, 12));
        byte[] blank = new byte[W * H];
        Arrays.fill(blank, (byte) 255);
        assertEquals(10, OmrMeasurePostProcessor.beforeOpeningClef(labels, blank, W, H,
                10, 10, 110, 64, 10, 129, 84, 12));
        for (int y = 107; y < 119; y++)
            Arrays.fill(labels, y * W + 10, y * W + 21, OmrMeasurePostProcessor.NOTEHEAD);
        assertEquals(10, OmrMeasurePostProcessor.beforeOpeningClef(labels, gray, W, H,
                10, 10, 110, 64, 10, 129, 84, 12));
    }
}
