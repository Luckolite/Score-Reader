// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class CompactOctaveHookTest {
    private static final int W = 240, H = 240;

    @Test
    public void twoPartDownwardHookSelectsOnlyTheHighLedgerNote() {
        assertEquals(List.of(1, 0, 0), recognize(true, true, 104, false));
    }

    @Test
    public void aNumeralWithOnlyOneStrokeDoesNotShiftPitch() {
        assertEquals(List.of(0, 0, 0), recognize(true, false, 104, false));
        assertEquals(List.of(0, 0, 0), recognize(false, true, 104, false));
    }

    @Test
    public void noOctaveIsInferredForOnStaffOrAmbiguousHeads() {
        assertEquals(List.of(0, 0, 0), recognize(true, true, 154, false));
        assertEquals(List.of(0, 0, 0), recognize(true, true, 104, true));
    }

    @Test
    public void continuousLetterStemCannotImitateTwoDashes() {
        assertEquals(List.of(0, 0, 0), recognize(true, true, 104, false, true));
    }

    private static List<Integer> recognize(boolean corner, boolean tail, int noteY, boolean ambiguous) {
        return recognize(corner, tail, noteY, ambiguous, false);
    }

    private static List<Integer> recognize(boolean corner, boolean tail, int noteY,
            boolean ambiguous, boolean shoulder) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int cy : new int[] {65, 78}) {
            for (int y = cy - 7; y <= cy + 7; y++)
                for (int x = 63; x <= 77; x++) {
                    double radius = Math.pow((x - 70) / 7d, 2) + Math.pow((y - cy) / 7d, 2);
                    if (radius <= 1.07 && radius >= .27) gray[y * W + x] = 0;
                }
        }
        if (corner) {
            for (int x = 84; x <= 89; x++) gray[58 * W + x] = 0;
            for (int y = 58; y <= 66; y++) gray[y * W + 89] = 0;
        }
        if (tail)
            for (int y = 78; y <= 85; y++) gray[y * W + 89] = 0;
        // The right edge disappears, but ink still joins both ends.
        if (shoulder)
            for (int y = 67; y < 78; y++)
                for (int x = 89; x <= 92; x++) gray[y * W + x] = 0;
        List<ScoreNoteEvent> notes = List.of(note(70, noteY), note(ambiguous ? 73 : 105, 104),
                note(155, 157));
        return OctaveMarkDetector.apply(List.of(),
                        List.of(new PlayingTechniqueDetector.Staff(150, 214, 16, 0, 1)),
                        List.of(new MeasureRegion(0, 1, 0, 1)), notes, gray, W, H)
                .stream().map(ScoreNoteEvent::octaveShift).toList();
    }

    private static ScoreNoteEvent note(int x, int y) {
        return new ScoreNoteEvent(0, x / (float) W, 14, 0, 1,
                y / (float) H, false, 0, 0, 2, 2, 1);
    }
}
