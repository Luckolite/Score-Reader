// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public final class DenseAttackGridTest {
    private static ScoreNoteEvent head(float x, int step, int staff, int beams, int stem) {
        return new ScoreNoteEvent(0, x, step, staff, 2, .2f + .45f * staff,
                false, 0, beams, 2, beams == 0 ? 1 : 0)
                .withClef(staff == 0 ? 30 : 18).withStemDirection(stem);
    }

    @Test public void rapidSecondsKeepTheirOwnBeatBesideSlowerQuarters() {
        for (int beams : List.of(3, 4)) {
            int pulse = 1 << beams, beats = beams == 3 ? 2 : 4, slots = beats * pulse;
            var notes = new ArrayList<ScoreNoteEvent>();
            var expected = new ArrayList<Double>();
            for (int i = 0; i < slots; i++) {
                float x = .035f + .82f * (i + .5f) / slots;
                notes.add(head(x, i % 5, 0, beams, 1));
                expected.add((double) i / pulse);
                if (i % 4 == 1) {
                    notes.add(head(x + .32f / slots, i % 5 + 1, 0, beams, 1));
                    expected.add((double) i / pulse);
                }
                if (i % pulse == 0) {
                    notes.add(head(x, 3, 1, 0, -1));
                    expected.add((double) i / pulse);
                }
            }
            try (var session = ScoreNoteTiming.beginTimingSession()) {
                for (int i = 0; i < notes.size(); i++) {
                    var note = notes.get(i);
                    var written = ScoreNoteTiming.writtenPlacement(note, notes, beats).orElseThrow();
                    assertEquals(expected.get(i), written.onsetBeats(), 1e-7);
                    assertEquals(note.staffIndex() == 0 ? 1. / pulse : 1., written.durationBeats(), 1e-7);
                }
            }
        }
    }

    @Test public void holesAndPrintedSilenceCannotProveACompleteGrid() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 64; i++) notes.add(head((i + .5f) / 64, i % 5, 0, 4, 1));
        var target = notes.get(16);
        assertEquals(1., ScoreWrittenAttackClock.completeRapidOnset(target, notes, 4), 0);
        var original = notes.get(18);
        notes.set(18, original.withFollowingRest(.25f));
        assertTrue(Double.isNaN(ScoreWrittenAttackClock.completeRapidOnset(target, notes, 4)));
        notes.set(18, head(notes.get(17).positionInMeasure(), 4, 0, 4, 1));
        assertTrue(Double.isNaN(ScoreWrittenAttackClock.completeRapidOnset(target, notes, 4)));
    }
}
