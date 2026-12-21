// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class StaffRestSilhouetteTest {
    private static final int W = 440, H = 300;
    private static final float GAP = 14;
    private static final List<SixteenthRestDetector.Staff> STAFFS = List.of(
            new SixteenthRestDetector.Staff(80, 136, GAP, 0, 2),
            new SixteenthRestDetector.Staff(200, 256, GAP, 1, 2));
    private static final List<MeasureRegion> BARS = List.of(new MeasureRegion(0, 1, 0, 1));

    @Test public void isolatedLeadingNoteAliasYieldsToBothPrintedRestBulbsAndTail() {
        var notes = notes(2);
        byte[] ink = ink(true);
        var found = StaffRestSilhouette.find(notes, List.of(), BARS, STAFFS, ink, ink.clone(), W, H);
        assertEquals(found.toString(), 1, found.size());
        assertEquals(.25, found.get(0).rest().durationBeats(), 0);
        assertSame(notes.get(0), found.get(0).aliases().get(0));
        assertEquals(0, found.get(0).rest().staffIndex());
    }

    @Test public void requiresTheSameTwoBulbShapeInBothRastersAndLeadingDoubleBeam() {
        byte[] ink = ink(true), incomplete = ink(false);
        assertFalse(StaffRestSilhouette.find(notes(2), List.of(), BARS, STAFFS, ink, incomplete, W, H)
                .stream().anyMatch(c -> c.rest().durationBeats() == .25));
        assertFalse(StaffRestSilhouette.find(notes(1), List.of(), BARS, STAFFS, ink, ink.clone(), W, H)
                .stream().anyMatch(c -> c.rest().durationBeats() == .25));
    }

    private static List<ScoreNoteEvent> notes(int beams) {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(new ScoreNoteEvent(0, 71 / (float) W, 3, 0, 2, 113 / (float) H, false, 0, 1));
        for (int x : new int[] {111, 146, 181})
            notes.add(new ScoreNoteEvent(0, x / (float) W, -1, 0, 2, 145 / (float) H, false, 0, beams)
                    .withStemDirection(1));
        return notes;
    }

    private static byte[] ink(boolean bothBulbs) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int y : new int[] {80, 94, 108, 122, 136, 200, 214, 228, 242, 256})
            for (int x = 12; x <= 427; x++) gray[y * W + x] = 0;
        for (int y = 96; y <= 133; y++) {
            int x = (int) Math.round(83 - (y - 99) * .23);
            for (int d = 0; d <= 2; d++) gray[y * W + x + d] = 0;
        }
        oval(gray, 75, 99, 5, 4);
        if (bothBulbs) oval(gray, 72, 113, 5, 4);
        for (int x : new int[] {111, 146, 181}) {
            oval(gray, x, 145, 9, 7);
            for (int y = 84; y <= 145; y++) gray[y * W + x + 8] = 0;
        }
        for (int y : new int[] {84, 91}) for (int x = 119; x <= 189; x++)
            for (int dy = -1; dy <= 1; dy++) gray[(y + dy) * W + x] = 0;
        return gray;
    }

    private static void oval(byte[] gray, int x, int y, int rx, int ry) {
        for (int dy = -ry; dy <= ry; dy++) for (int dx = -rx; dx <= rx; dx++)
            if ((double) dx * dx / (rx * rx) + (double) dy * dy / (ry * ry) <= 1)
                gray[(y + dy) * W + x + dx] = 0;
    }
}
