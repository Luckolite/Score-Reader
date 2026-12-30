// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.Test;

public final class SplitAttackTest {
    private static final int W = 240, H = 180;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS =
            List.of(new PlayingTechniqueDetector.Staff(36, 100, 16, 0, 1));

    private static ScoreNoteEvent note(int x, int y, int count, int direction) {
        return new ScoreNoteEvent(0, x / (float) W, (100 - y) / 8, 0, 1,
                y / (float) H, false, 0, count, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0)
                .withStemDirection(direction);
    }

    private static void line(byte[] a, int x1, int x2, int y1, int y2) {
        for (int y = y1; y <= y2; y++) Arrays.fill(a, y * W + x1, y * W + x2, (byte) 0);
    }

    private static byte[] ink(boolean high, boolean second) {
        byte[] a = new byte[W * H];
        Arrays.fill(a, (byte) 255);
        if (high) line(a, 70, 73, 30, 86);
        line(a, 50, 53, 98, 148);
        line(a, 130, 133, 106, 148);
        line(a, 50, 133, 142, 148);
        if (second) line(a, 50, 133, 130, 136);
        return a;
    }

    private static void verify(byte[] prepared, byte[] raw, int direction, int beams) {
        var notes = List.of(note(61, 100, 1, direction), note(61, 84, 1, 1), note(141, 108, 2, -1));
        var origins = java.util.stream.IntStream.range(0, 3)
                .mapToObj(i -> Optional.of(new ScoreBeamSource.Anchor(0, i))).toList();
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withBeamSource(new ScoreBeamSource(List.of(), List.of(), origins));
        var result = PrintedBeamCompletion.secondary(page, prepared, raw, W, H, STAFFS);
        assertEquals(beams, result.notes().get(0).beamCount());
        assertEquals(beams == 2 ? -1 : direction, result.notes().get(0).stemDirection());
        assertEquals(notes.subList(1, 3), result.notes().subList(1, 3));
    }

    @Test public void restoresOnlyTheShortLine() {
        verify(ink(true, true), ink(true, true), 0, 2);
    }

    @Test public void preservesSharedChordsAndUncorroboratedBeams() {
        var a = ink(true, true);
        verify(a, a, 0, 1);
        verify(a, ink(false, true), 0, 1);
        verify(ink(true, false), a, 0, 1);
        verify(a, ink(true, true), 1, 1);
    }
    private static byte[] shaded(int from, int to, int start, int end, int value) {
        byte[] a = ink(true, false);
        for (int y = 125; y <= 148; y++) {
            Arrays.fill(a, y * W + 50, y * W + 133,
                    (byte) (y >= from && y <= to ? value : 48));
        }
        line(a, 50, start, from, to);
        line(a, end, 133, from, to);
        return a;
    }

    @Test public void requiresTwoDistinctBroadCoresAcrossBothPlanes() {
        var a = shaded(135, 137, 53, 130, 102);
        verify(a, a.clone(), 0, 2);
        verify(a, shaded(135, 137, 53, 130, 48), 0, 1);
        verify(a, shaded(135, 137, 53, 130, 71), 0, 1);
        verify(a, shaded(136, 136, 53, 130, 102), 0, 1);
        verify(a, shaded(135, 137, 53, 89, 102), 0, 1);
        var rule = ink(true, false);
        line(rule, 50, 133, 132, 133);
        verify(rule, a, 0, 1);
    }

    @Test public void darkPaperIsNotAContinuousShaft() {
        var original = ink(true, true);
        for (int i = 0; i < original.length; i++)
            if (original[i] != 0) original[i] = 114;
        verify(ink(true, true), original, 0, 2);
        Arrays.fill(original, (byte) 114);
        verify(ink(true, true), original, 0, 1);
    }

    @Test public void bareShaftNeedsThinStaffRulesAndNoBranch() {
        var page = new byte[W * H];
        Arrays.fill(page, (byte) 255);
        for (int row = 36; row <= 100; row += 16) line(page, 0, W, row - 1, row + 1);
        line(page, 90, 93, 29, 77);
        assertEquals(29, PrintedBeamCompletion.isolatedTip(page, W, H, 80, 76, 100, 16));
        var flagged = page.clone();
        line(flagged, 91, 114, 29, 35);
        assertEquals(-1, PrintedBeamCompletion.isolatedTip(flagged, W, H, 80, 76, 100, 16));
        line(page, 60, 91, 32, 39);
        assertEquals(-1, PrintedBeamCompletion.isolatedTip(page, W, H, 80, 76, 100, 16));
    }
}
