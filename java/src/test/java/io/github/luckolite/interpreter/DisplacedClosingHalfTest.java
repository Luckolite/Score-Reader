// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class DisplacedClosingHalfTest {
    private static ScoreNoteEvent note(float x, int step, int stem, float value) {
        return new ScoreNoteEvent(0, x, step, 1, 2, .7f - step * .006f, false,
                0, value == .5f ? 1 : 0, 2, value == .5f ? 0 : value).withStemDirection(stem);
    }

    @Test public void displacedSecondFollowsBothClosingVoices() {
        var inset = note(.42f, 3, 0, 2);
        var row = new ArrayList<>(List.of(note(.04f, 1, -1, 2), note(.04f, 6, 1, .5f),
                note(.17f, 7, 1, .5f), note(.29f, 8, 1, 1), inset,
                note(.46f, 0, -1, 2), note(.46f, 4, -1, 2)));
        for (var n : row.subList(4, row.size()))
            assertEquals(2, ScoreNoteTiming.beatInMeasure(n, row, 4), 0);
        assertEquals(2, ScoreWrittenVoiceClocks.onsetBesideHold(inset, row, 4), 0);
        for (var other : List.of(note(.46f, 5, -1, 2), note(.46f, 4, 1, 2), note(.55f, 4, -1, 2))) {
            row.set(6, other);
            assertTrue(Double.isNaN(ScoreWrittenVoiceClocks.onsetBesideHold(inset, row, 4)));
        }
        row.set(6, note(.46f, 4, -1, 2));
        row.set(3, note(.29f, 8, 1, .5f));
        assertTrue(Double.isNaN(ScoreWrittenVoiceClocks.onsetBesideHold(inset, row, 4)));
    }
}
