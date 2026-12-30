// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SeparateQuarterLineTest {
    private static ScoreNoteEvent note(float position, int step, int stem) {
        return new ScoreNoteEvent(0, position, step, 0, 1, .2f, false).withBeamAndStem(0, stem, 1);
    }

    @Test public void preserveRegularStemmedAttacksUnderUnresolvedMarks() {
        for (int beats = 3; beats <= 6; beats++) {
            var row = new ArrayList<ScoreNoteEvent>();
            row.add(note(.12f, 9, 0));
            row.add(note(.14f, 7, 0));
            for (int i = 0; i < beats; i++) row.add(note(.15f + .8f * i / beats, 2 - i, -1));
            for (int i = 0; i < beats; i++)
                assertEquals(i, ScoreNoteTiming.beatInMeasure(row.get(i + 2), row, beats), 0);
            assertTrue(Double.isNaN(ScoreWrittenVoiceClocks.separateQuarterLine(row.get(0), row, beats)));
            row.remove(row.size() - 1);
            assertTrue(Double.isNaN(ScoreWrittenVoiceClocks.separateQuarterLine(row.get(2), row, beats)));
        }
    }

    @Test public void doNotRegularizeInterleavedOrIncompleteVoices() {
        var lead = note(.15f, 1, -1);
        for (var other : List.of(note(.32f, -1, 1), note(.17f, 0, -1), note(.4f, 5, -1),
                note(.36f, 0, -1).withLeadingRest(.5f), note(.36f, 0, -1).withBeamAndStem(1,-1,0))) {
            var row = List.of(note(.13f, 8, 0), lead, other, note(.54f,-1,-1), note(.56f,6,0), note(.77f,-2,-1));
            assertTrue(Double.isNaN(ScoreWrittenVoiceClocks.separateQuarterLine(lead,row,4)));
        }
    }
}
