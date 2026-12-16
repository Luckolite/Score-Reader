// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

public class MovingLowerBowTest {
    private static final int W = 260, H = 225;
    private static final List<ScoreNoteEvent> NOTES = List.of(
            note(6, 1, 0, 1), note(8, 0, 2, 1), note(5, 0, 2, -1),
            note(3, 1, 0, -1), note(4, 1, 0, -1));
    private static final List<PrintedSlurOwners.Head> HEADS = List.of(
            new PrintedSlurOwners.Head(0, 26, 78, 0, 2, 0, 0, -1, 74),
            new PrintedSlurOwners.Head(1, 52, 60, 0, 2, 0, 0, 77),
            new PrintedSlurOwners.Head(2, 52, 87, 0, 2, 0, 0, 72),
            new PrintedSlurOwners.Head(3, 166, 105, 0, 2, 0, 20160, 69),
            new PrintedSlurOwners.Head(4, 210, 96, 0, 2, 0, 25200, 70));
    private static final ScoreSlurSource EMPTY = ScoreSlurSource.empty(NOTES.size());

    @Test
    public void lowerMovingVoiceRetainsOwnershipAcrossAStaffRule() {
        byte[] ink = page(true);
        var result = recover(EMPTY, ink, ink.clone(), Set.of());
        assertEquals(1, result.spans().size());
        var span = result.spans().get(0);
        assertEquals(2, span.start().noteIndex());
        assertEquals(4, span.end().noteIndex());
        assertEquals(ScoreSlurSpan.Placement.BELOW, span.placement());
        assertSame(result, recover(result, ink, ink.clone(), Set.of()));
    }

    @Test
    public void aTieBetweenTheSameOwnersIsNeverReclassified() {
        byte[] ink = page(true);
        assertSame(EMPTY, recover(EMPTY, ink, ink.clone(), Set.of(new PrintedSlurOwners.Tie(2, 4))));
    }

    @Test
    public void straightInkOrAMissingArmCannotEstablishTheBow() {
        byte[] line = page(false);
        assertSame(EMPTY, recover(EMPTY, line, line.clone(), Set.of()));
        byte[] ink = page(true);
        for (int cut : new int[] {84, 161}) {
            byte[] broken = ink.clone();
            for (int y = 0; y < H; y++)
                Arrays.fill(broken, y * W + cut, y * W + cut + 16, (byte) 248);
            assertSame(EMPTY, recover(EMPTY, broken, ink, Set.of()));
            assertSame(EMPTY, recover(EMPTY, ink, broken, Set.of()));
        }
    }

    private static ScoreSlurSource recover(ScoreSlurSource source, byte[] raw, byte[] gray,
            Set<PrintedSlurOwners.Tie> ties) {
        return PrintedSlurRecognition.appendMovingLowerBows(source, NOTES, 0, HEADS,
                List.of(new PlayingTechniqueDetector.Staff(60, 132, 18, 0, 2)), raw, gray, W, H, ties);
    }

    private static ScoreNoteEvent note(int step, int beams, float duration, int stem) {
        return new ScoreNoteEvent(0, .25f, step, 0, 2, .4f, false, 0, beams, 2, duration,
                1, 0, 0, 30, false, 0, false, 0, 0, 1, stem, ScoreNoteEvent.Kind.PITCHED);
    }

    private static byte[] page(boolean curved) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 248);
        for (int row = 60; row <= 132; row += 18)
            Arrays.fill(ink, row * W, (row + 1) * W, (byte) 60);
        for (int x = 56; x <= 200; x++) {
            float t = (x - 56) / 144f;
            int y = Math.round(118 + t * 30 + (curved ? 22 * 4 * t * (1 - t) : 0));
            for (int row = y - 1; row <= y + 1; row++) ink[row * W + x] = 55;
        }
        return ink;
    }

    private static final List<ScoreNoteEvent> SPLIT = List.of(
            note(8, 0, 2, -1),
            new ScoreNoteEvent(0, .25f, 10, 0, 2, .2f, false, 1, 0, 2, 2,
                    1, 0, 0, 30, false, 0, false, 0, 0, 1, 1, ScoreNoteEvent.Kind.PITCHED),
            note(7, 1, 0, -1), note(3, 1, 0, -1), next(6, 0), next(2, -1));

    private static ScoreNoteEvent next(int step, int stem) {
        return new ScoreNoteEvent(1, .1f, step, 0, 2, .4f, false, 0, 1, 2, 0,
                1, 0, 0, 30, false, 0, false, 0, 0, 1, stem, ScoreNoteEvent.Kind.PITCHED);
    }

    private static ScoreSlurSource split(byte[] raw, byte[] prepared, long release, Set<PrintedSlurOwners.Tie> ties) {
        var heads = List.of(
                new PrintedSlurOwners.Head(0, 24, 60, 0, 2, 0, 0, 77),
                new PrintedSlurOwners.Head(1, 26, 42, 0, 2, 1, 0, 81),
                new PrintedSlurOwners.Head(2, 140, 69, 0, 2, 0, 20160, 76),
                new PrintedSlurOwners.Head(3, 182, 105, 0, 2, 0, 25200, 69),
                new PrintedSlurOwners.Head(4, 236, 78, 0, 2, 1, release, 74),
                new PrintedSlurOwners.Head(5, 238, 114, 0, 2, 0, release, 68));
        return PrintedSlurRecognition.appendMovingLowerBows(ScoreSlurSource.empty(6), SPLIT, 0, heads,
                List.of(new PlayingTechniqueDetector.Staff(60, 132, 18, 0, 2)), raw, prepared, W, H, ties);
    }

    private static byte[] splitInk(boolean upper, boolean lower, int bend) {
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 245);
        if (upper) drawArc(ink, 39, 222, 27, 51, -12);
        if (lower) drawArc(ink, 28, 166, 108, 160, bend);
        return ink;
    }

    private static void drawArc(byte[] ink, int x0, int x1, int start, int end, int bend) {
        for (int x = x0; x <= x1; x++) {
            float t = (x - x0) / (float) (x1 - x0);
            int y = Math.round(start + (end - start) * t + 4 * bend * t * (1 - t));
            for (int row = y - 1; row <= y + 1; row++) ink[row * W + x] = 55;
        }
    }

    @Test
    public void splitVoicesOwnIndependentSlursAcrossAndWithinTheBar() {
        var ink = splitInk(true, true, 13);
        var result = split(ink, ink.clone(), 30240, Set.of());
        assertEquals(2, result.spans().size());
        for (var span : result.spans()) {
            boolean upper = span.placement() == ScoreSlurSpan.Placement.ABOVE;
            assertEquals(upper ? 1 : 0, span.start().noteIndex());
            assertEquals(upper ? 4 : 3, span.end().noteIndex());
        }
        var lower = splitInk(false, true, 13);
        assertEquals(0, split(ink, lower, 30240, Set.of()).spans().get(0).start().noteIndex());
        var upper = splitInk(true, false, 0);
        assertEquals(1, split(upper, ink, 30240, Set.of()).spans().get(0).start().noteIndex());
        assertEquals(0, split(upper, ink, 25200, Set.of()).spans().size());
        assertEquals(0, split(upper, ink, 30240, Set.of(new PrintedSlurOwners.Tie(1, 4))).spans().size());
    }

    @Test
    public void aStraightOrStillDescendingLineCannotReplaceAFlattenedTip() {
        for (int bend : new int[] {0, 10}) {
            var ink = splitInk(false, true, bend);
            assertEquals(0, split(ink, ink.clone(), 30240, Set.of()).spans().size());
        }
    }

    @Test
    public void slurEndsOnTheOuterNoteWhileTheTieKeepsTheLowerPitch() {
        var heads = List.of(
                new PrintedSlurOwners.Head(0, 44, 114, 0, 2, 0, 0, 67),
                new PrintedSlurOwners.Head(1, 104, 51, 0, 2, 0, 5040, 79),
                new PrintedSlurOwners.Head(2, 104, 69, 0, 2, 0, 5040, 75),
                new PrintedSlurOwners.Head(3, 104, 114, 0, 2, 0, 5040, 67));
        var staffs = List.of(new PlayingTechniqueDetector.Staff(60, 132, 18, 0, 2));
        var empty = ScoreSlurSource.empty(4);
        var ties = Set.of(new PrintedSlurOwners.Tie(0, 3));
        byte[] blank = new byte[W * H];
        Arrays.fill(blank, (byte) 248);
        var ink = blank.clone();
        drawArc(ink, 53, 101, 45, 34, -9);
        for (int stem : new int[] {-1, 1}) {
            var notes = List.of(note(2, 1, 0, 1), note(9, 0, 1, stem), note(7, 0, 1, stem),
                    new ScoreNoteEvent(0, .4f, 2, 0, 2, .5f, true, 0, 0, 2, 1,
                            1, 0, 0, 30, false, 0, false, 0, 0, 1, stem, ScoreNoteEvent.Kind.PITCHED));
            var result = PrintedSlurRecognition.appendMovingLowerBows(
                    empty, notes, 0, heads, staffs, ink, ink.clone(), W, H, ties);
            assertEquals(1, result.spans().size());
            assertEquals(1, result.spans().get(0).end().noteIndex());
            assertEquals(ScoreSlurSpan.Placement.ABOVE, result.spans().get(0).placement());
            assertSame(result, PrintedSlurRecognition.appendMovingLowerBows(
                    result, notes, 0, heads, staffs, ink, ink.clone(), W, H, ties));
            assertSame(empty, PrintedSlurRecognition.appendMovingLowerBows(
                    empty, notes, 0, heads, staffs, ink, blank, W, H, ties));
            assertSame(empty, PrintedSlurRecognition.appendMovingLowerBows(
                    empty, notes, 0, heads, staffs, ink, ink.clone(), W, H, Set.of()));
        }
    }

    @Test
    public void risingRunNeedsAnUnbrokenShoulderAndAVisibleReturn() {
        int width = 380, height = 240;
        var notes = new java.util.ArrayList<ScoreNoteEvent>();
        var heads = new java.util.ArrayList<PrintedSlurOwners.Head>();
        int[] steps = {1, 2, 4, 5, 6, 7, 10, 9, 17, 16, 13};
        for (int i = 0; i < steps.length; i++) {
            notes.add(new ScoreNoteEvent(i < 5 ? 0 : 1, .2f, steps[i], 0, 2, .4f, false,
                    0, 1, 2, 0, 1, 0, 0, 30, false, 0, false, 0, 0, 1, -1, ScoreNoteEvent.Kind.PITCHED));
            heads.add(new PrintedSlurOwners.Head(i, 30 + i * 32, 208 - steps[i] * 8, 0, 2, 0,
                    i * 5040L, 63 + steps[i]));
        }
        var staffs = List.of(new PlayingTechniqueDetector.Staff(144, 208, 16, 0, 2));
        var empty = ScoreSlurSource.empty(notes.size());
        byte[] ink = new byte[width * height];
        Arrays.fill(ink, (byte) 248);
        int[] curve = {168, 138, 115, 97, 82, 69, 60, 53, 50, 55, 68};
        for (int i = 1; i < curve.length; i++) {
            int a = 40 + Math.round(30.1f * (i - 1)), b = 40 + Math.round(30.1f * i);
            for (int x = a; x <= b; x++) {
                int y = curve[i - 1] + Math.round((curve[i] - curve[i - 1]) * (x - a) / (float) (b - a));
                for (int row = y - 1; row <= y + 1; row++) ink[row * width + x] = 45;
            }
        }
        var result = PrintedSlurRecognition.appendMovingLowerBows(
                empty, notes, 0, heads, staffs, ink, ink.clone(), width, height, Set.of());
        assertEquals(1, result.spans().size());
        assertEquals(0, result.spans().get(0).start().noteIndex());
        assertEquals(10, result.spans().get(0).end().noteIndex());
        for (int cut : new int[] {51, 205, 326}) {
            var missing = ink.clone();
            for (int y = 0; y < height; y++) Arrays.fill(missing, y * width + cut, y * width + cut + 10, (byte) 248);
            assertSame(empty, PrintedSlurRecognition.appendMovingLowerBows(
                    empty, notes, 0, heads, staffs, ink, missing, width, height, Set.of()));
        }
    }

    @Test public void heldBassDoesNotTakeTheSlurFromMovingUpstems() {
        int w = 560, h = 250;
        var notes = new java.util.ArrayList<ScoreNoteEvent>();
        var heads = new java.util.ArrayList<PrintedSlurOwners.Head>();
        for (int pulse = 0; pulse < 4; pulse++) {
            for (int stem : pulse % 2 == 0 ? new int[]{1, -1} : new int[]{1}) {
                int step = stem > 0 ? 5 - pulse : -2;
                heads.add(new PrintedSlurOwners.Head(notes.size(), 60 + pulse * 140, 184 - step * 10,
                        1, 2, 0, pulse * 15120L, 43 + step));
                notes.add(new ScoreNoteEvent(pulse / 2, pulse % 2 == 0 ? .1f : .6f, step, 1, 2,
                        (184 - step * 10f) / h, false, 1, 0, 2, stem > 0 ? 1 : 2, 1, 0, 0, 18,
                        false, 0, false, 0, 0, 1, stem, ScoreNoteEvent.Kind.PITCHED));
            }
        }
        var empty = ScoreSlurSource.empty(notes.size());
        var staffs = List.of(new PlayingTechniqueDetector.Staff(104, 184, 20, 1, 2));
        var raw = new byte[w * h];
        Arrays.fill(raw, (byte) 255);
        for (int x = 71; x <= 491; x++) {
            double t = (x - 71) / 420.;
            int y = (int) Math.round(110 - 120 * t * (1 - t));
            for (int dy = -2; dy <= 2; dy++) raw[(y + dy) * w + x] = 0;
        }
        var fixed = PrintedSlurRecognition.appendMovingLowerBows(
                empty, notes, 0, heads, staffs, raw, raw.clone(), w, h, Set.of());
        assertEquals(1, fixed.spans().size());
        assertEquals(0, fixed.spans().get(0).start().noteIndex());
        assertEquals(5, fixed.spans().get(0).end().noteIndex());
        assertSame(empty, PrintedSlurRecognition.appendMovingLowerBows(
                empty, notes, 0, heads, staffs, raw, raw.clone(), w, h, Set.of(new PrintedSlurOwners.Tie(0, 5))));
        var cut = raw.clone();
        for (int y = 0; y < h; y++) Arrays.fill(cut, y * w + 200, y * w + 245, (byte) 255);
        assertSame(empty, PrintedSlurRecognition.appendMovingLowerBows(
                empty, notes, 0, heads, staffs, raw, cut, w, h, Set.of()));
    }
}
