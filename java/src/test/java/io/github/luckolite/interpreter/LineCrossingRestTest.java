// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class LineCrossingRestTest {
    private static final int W = 160;
    private final ScoreNoteEvent cap = new ScoreNoteEvent(0, .5f, 5, 0, 1, .5f, false, 0, 0);
    private final List<MeasureRegion> bars = List.of(new MeasureRegion(0, 1, 0, 1));
    private final List<SixteenthRestDetector.Staff> staffs =
            List.of(new SixteenthRestDetector.Staff(59, 115, 14, 0, 1));

    private static void line(byte[] p, int y, int a, int b) {
        Arrays.fill(p, y * W + a, y * W + b + 1, (byte) 20);
    }

    private static byte[] figure(boolean tail, int paper) {
        byte[] p = new byte[W * W];
        Arrays.fill(p, (byte) paper);
        for (int y = 61; y <= 117; y += 14) line(p, y, 10, 150);
        for (int y = 77; y <= 81; y++) line(p, y, 70, 77);
        line(p, 80, 83, 84);
        line(p, 81, 81, 84);
        for (int y = 82; y < 87; y++) line(p, y, 70, 84);
        if (tail) for (int y = 87; y < 102; y++) {
            int x = 79 - (y - 87) / 2;
            line(p, y, x, x + 3);
        }
        return p;
    }

    private List<StaffRestSilhouette.Claim> find(List<ScoreNoteEvent> events, byte[] a, byte[] b) {
        return StaffRestSilhouette.find(events, List.of(), bars, staffs, a, b, W, W);
    }

    @Test public void isolatedBulbTradesForOneLiteralEighth() {
        var claims = find(List.of(cap), figure(true, 255), figure(true, 169));
        assertEquals(1, claims.size());
        assertSame(cap, claims.get(0).aliases().get(0));
        assertEquals(.5, claims.get(0).rest().durationBeats(), 0);
        assertEquals(1, claims.get(0).rest().staffCount());
    }

    @Test public void onePlaneWithMissingTailAbstains() {
        assertTrue(find(List.of(cap), figure(false, 255), figure(true, 169)).isEmpty());
        assertTrue(find(List.of(cap), figure(true, 255), figure(false, 169)).isEmpty());
    }

    @Test public void chordAndIndependentStemRetainTheirNotes() {
        var lower = new ScoreNoteEvent(0, .5f, 1, 0, 1, .68f, false, 0, 1);
        assertTrue(find(List.of(cap, lower), figure(true, 255), figure(true, 169)).isEmpty());
        assertTrue(find(List.of(cap.withStemDirection(1)), figure(true, 255), figure(true, 169)).isEmpty());
    }

    @Test public void verticalStemDoesNotSupplyTheTail() {
        var p = figure(false, 255);
        for (int y = 87; y < 112; y++) line(p, y, 78, 81);
        assertTrue(find(List.of(cap), p, p.clone()).isEmpty());
    }

    @Test public void sameRasterCannotCorroborateItself() {
        var p = figure(true, 255);
        assertTrue(find(List.of(cap), p, p).isEmpty());
    }

    @Test public void filledNotchNeedsAnOpeningAndTwoBeamedChords() {
        byte[] ink = figure(true, 255);
        for (int row = 0; row < W; row++) {
            System.arraycopy(ink, row * W + 62, ink, row * W + 14, 28);
            Arrays.fill(ink, row * W + 42, (row + 1) * W, (byte) 255);
        }
        for (int y = 77; y <= 86; y++) line(ink, y, 81, 95);
        for (int y = 87; y <= 98; y++) {
            int x = 90 - Math.round(.66f * (y - 86));
            line(ink, y, x - 1, x + 1);
        }
        var opening = new ScoreNoteEvent(0, .2f, 5, 0, 1, .5f, false, 0, 0);
        var interior = new ScoreNoteEvent(0, .5625f, 5, 0, 1, .5f, false, 0, 0);
        var a = new ScoreNoteEvent(0, .34f, 1, 0, 1, .64f, false, 0, 1);
        var b = new ScoreNoteEvent(0, .34f, -3, 0, 1, .81f, false, 0, 1);
        var c = new ScoreNoteEvent(0, .84f, 1, 0, 1, .64f, false, 0, 1);
        var d = new ScoreNoteEvent(0, .84f, -3, 0, 1, .81f, false, 0, 1);
        assertTrue(find(List.of(a, b, interior, c, d), ink, ink.clone()).isEmpty());
        assertEquals(1, find(List.of(opening, a, b, interior, c), ink, ink.clone()).size());
        assertEquals(2, find(List.of(opening, a, b, interior, c, d), ink, ink.clone()).size());
        byte[] missing = ink.clone();
        for (int y = 87; y <= 98; y++) Arrays.fill(missing, y * W + 75, y * W + 96, (byte) 255);
        assertEquals(1, find(List.of(opening, a, b, interior, c, d), ink, missing).size());
    }

    @Test public void aStemlessDoubleBeamNeedsBothNeighboringChordsAndBothTails() {
        var left = new ScoreNoteEvent(0, .25f, 0, 0, 1, .72f, false, 0, 2);
        var lower = new ScoreNoteEvent(0, .25f, -2, 0, 1, .81f, false, 0, 2);
        var right = new ScoreNoteEvent(0, .75f, 0, 0, 1, .72f, false, 0, 1);
        var bass = new ScoreNoteEvent(0, .75f, -2, 0, 1, .81f, false, 0, 1);
        var hook = cap.withBeamAndStem(2, 0, 0);
        var group = List.of(left, lower, hook, right, bass);
        var prepared = figure(true, 255);
        var raw = figure(true, 169);
        assertEquals(1, find(group, prepared, raw).size());
        assertTrue(find(group, prepared, figure(false, 169)).isEmpty());
        assertTrue(find(group.subList(1, 5), prepared, raw).isEmpty());
        assertTrue(find(group.subList(0, 4), prepared, raw).isEmpty());
        assertTrue(find(List.of(left, lower, hook.withStemDirection(1), right, bass), prepared, raw).isEmpty());
    }
}
