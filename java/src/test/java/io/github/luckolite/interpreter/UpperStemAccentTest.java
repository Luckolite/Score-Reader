// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class UpperStemAccentTest {
    private static final int W = 200, H = 160;
    private static final NoteArticulationDetector.Anchor NOTE =
            new NoteArticulationDetector.Anchor(80, 121, 20, 0, null, 48, 128, 0, 2);

    private static byte[] mark(int length, boolean stem) {
        byte[] page = new byte[W * H];
        Arrays.fill(page, (byte) 240);
        for (int x = 0; x <= length; x++) {
            int spread = Math.round(x * .21f);
            for (int y = -1; y <= 1; y++) {
                page[(37 + y - spread) * W + 108 - x] = 0;
                page[(37 + y + spread) * W + 108 - x] = 0;
            }
        }
        if (stem) for (int y = 58; y <= 121; y++) page[y * W + 92] = 0;
        return page;
    }

    private static int recovered(byte[] prepared, byte[] raw) {
        var note = new ScoreNoteEvent(0, .4f, 1, 0, 2, 121f / H, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1, 1, 0, 0, 30, false, 0, false,
                0, 0, 1, 1, ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
        var notes = new java.util.ArrayList<>(java.util.List.of(note));
        NoteArticulationDetector.recoverShaftMarks(notes, java.util.List.of(NOTE), prepared, raw, W, H);
        return notes.get(0).articulations();
    }

    @Test public void shortArmsAndDetachedDotNeedBothRasters() {
        var accent = mark(51, true);
        assertEquals(NoteArticulation.ACCENT, recovered(accent, accent.clone()));
        assertEquals(0, recovered(accent, mark(51, false)));
        assertEquals(0, recovered(mark(70, true), mark(70, true)));
        var blank = mark(0, true);
        var dot = blank.clone();
        for (int row = -5; row <= 5; row++)
            for (int col = -5; col <= 5; col++)
                if (row * row + col * col <= 25) dot[(43 + row) * W + 92 + col] = 0;
        assertEquals(NoteArticulation.STACCATO, recovered(dot, dot.clone()));
        assertEquals(0, recovered(dot, blank));
        for (int y = 43; y < 59; y++) dot[y * W + 92] = 0;
        assertEquals(0, recovered(dot, dot.clone()));
    }

    @Test public void croppedSystemRequiresASeparateShaftAndTwoShortArms() {
        var prepared = mark(42, true);
        assertTrue(NoteArticulationDetector.upperStemAccent(NOTE, prepared, prepared.clone(), W, H));
        byte[] crossed = mark(42, true);
        for (int y = 46; y <= 48; y++) Arrays.fill(crossed, y * W, (y + 1) * W, (byte) 0);
        assertTrue(NoteArticulationDetector.upperStemAccent(NOTE, crossed, crossed.clone(), W, H));
        for (byte[] bad : new byte[][] {mark(42, false), mark(65, true), mark(19, true)}) {
            assertFalse(NoteArticulationDetector.upperStemAccent(NOTE, bad, prepared, W, H));
            assertFalse(NoteArticulationDetector.upperStemAccent(NOTE, prepared, bad, W, H));
        }
    }
}
