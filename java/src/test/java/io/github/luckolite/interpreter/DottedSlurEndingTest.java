// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class DottedSlurEndingTest {
    private static ScoreNoteEvent note(float x, int dots, int beams) {
        return new ScoreNoteEvent(0, x, 4, 0, 1, .5f, false, dots, beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1);
    }

    private final List<ScoreNoteEvent> notes = List.of(note(.1f, 0, 1), note(.31f, 0, 2),
            note(.42f, 0, 1), note(.6f, 1, 1));

    private List<ScoreNoteEvent> read(boolean opening, boolean ending, boolean flag) {
        byte[] ink = new byte[500 * 200];
        Arrays.fill(ink, (byte) 255);
        for (int j = 86; j < 94; j++) {
            if (opening) Arrays.fill(ink, j * 500 + 72, j * 500 + 80, (byte) 0);
            if (ending) Arrays.fill(ink, j * 500 + 322, j * 500 + 330, (byte) 0);
        }
        for (int j = 31; j < 100; j++) Arrays.fill(ink, j * 500 + 309, j * 500 + 312, (byte) 0);
        if (flag) for (int j = 32; j < 40; j++) Arrays.fill(ink, j * 500 + 312, j * 500 + 326, (byte) 0);
        return DottedSlurEnding.recover(notes, List.of(new MeasureRegion(0, 1, 0, 1)),
                List.of(new PlayingTechniqueDetector.Staff(60, 140, 20, 0, 1)), ink, 500, 200);
    }

    @Test public void twoDotsAndBareStemRecoverThreeBeats() {
        var result = read(true, true, false);
        assertEquals(1, result.get(0).augmentationDots());
        assertEquals(0, result.get(3).beamCount());
        assertEquals(1, result.get(3).unbeamedDurationBeats(), 0);
    }

    @Test public void respectsFlagsAndMissingDots() {
        assertSame(notes, read(true, true, true));
        assertSame(notes, read(true, false, false));
        assertSame(notes, read(false, true, false));
    }
}
