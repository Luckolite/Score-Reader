// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public final class MixedAttackGridTest {
    private static ScoreNoteEvent note(float x, int step, int staff, int beams) {
        return new ScoreNoteEvent(0, x, step, staff, 2, .25f + .4f * staff, false, 0,
                beams, 2, beams == 0 ? 1 : 0).withClef(staff == 0 ? 30 : 18).withStemDirection(1);
    }

    private static void check(ScoreNoteEvent note, List<ScoreNoteEvent> notes, int tick, int length) {
        var position = ScoreNoteTiming.writtenPlacement(note, notes, 4).orElseThrow();
        assertEquals(tick / 16., position.onsetBeats(), 1e-7);
        assertEquals(length / 16., position.durationBeats(), 1e-7);
    }

    @Test public void mixedFlagsAndDisplacedSecondsKeepBothStavesOnThePrintedClock() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int tick = 0; tick < 64; tick += 4) {
            float x = .04f + .0105f * tick;
            if (tick % 16 == 0) notes.add(note(x, 2, 1, 0).withStemDirection(-1));
            notes.add(note(x, 3, 0, 4));
            notes.add(note(x + .0105f, 4, 0, 4));
            notes.add(note(x + .021f, 5, 0, 3));
            notes.add(note(x + .024f, 6, 0, 3));
        }
        try (var ignored = ScoreNoteTiming.beginTimingSession()) {
            int i = 0;
            for (int tick = 0; tick < 64; tick += 4) {
                if (tick % 16 == 0) check(notes.get(i++), notes, tick, 16);
                check(notes.get(i++), notes, tick, 1);
                check(notes.get(i++), notes, tick + 1, 1);
                check(notes.get(i++), notes, tick + 2, 2);
                check(notes.get(i++), notes, tick + 2, 2);
            }
        }
    }

    @Test public void explicitRestsRemainSilentAtBothEndsAndInsideTheRun() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int tick = 4; tick < 60; tick++) {
            if (tick >= 16 && tick < 20) continue;
            var n = note(.04f + tick * .014f, tick % 5, 0, 4);
            if (tick == 4) n = n.withLeadingRest(.25f);
            if (tick == 15 || tick == 59) n = n.withFollowingRest(.25f);
            notes.add(n);
        }
        try (var ignored = ScoreNoteTiming.beginTimingSession()) {
            for (int i = 0; i < notes.size(); i++) check(notes.get(i), notes, i + (i < 12 ? 4 : 8), 1);
            assertTrue(Double.isNaN(ScoreNoteTiming.rapidRailOnset(notes.get(0), notes, 3)));
        }
    }

    @Test public void ambiguousColumnsAndUnsupportedSilencesRetainOrdinaryResolution() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 64; i++) notes.add(note(.04f + i * .014f, i % 5, 0, 4));
        var n = notes.get(24);
        var first = notes.get(0);
        assertEquals(0., ScoreNoteTiming.rapidRailOnset(first, notes, 4), 0.);
        notes.remove(24);
        assertTrue(Double.isNaN(ScoreNoteTiming.rapidRailOnset(first, notes, 4)));
        for (var replacement : List.of(n.withFollowingRest(.25f), n.withCrossStaffBeam(),
                n.withCompactOpening(), n.withVisualSize(ScoreNoteEvent.VisualSize.CUE),
                n.withTupletRatio(3, 2), note(n.positionInMeasure() - .009f, 1, 0, 4))) {
            notes.add(24, replacement);
            assertTrue(Double.isNaN(ScoreNoteTiming.rapidRailOnset(first, notes, 4)));
            notes.remove(24);
        }
        notes.add(24, n);
        notes.add(25, note(n.positionInMeasure(), n.staffStep() + 1, 0, 4).withStemDirection(-1));
        assertTrue(Double.isNaN(ScoreNoteTiming.rapidRailOnset(first, notes, 4)));
    }
}
