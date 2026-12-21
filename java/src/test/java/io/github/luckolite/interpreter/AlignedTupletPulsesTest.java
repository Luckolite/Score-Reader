// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class AlignedTupletPulsesTest {
    @Test public void completeRestAndNoteClockPinsSixthBeatChords() {
        var input = page(false);
        var score = AlignedTupletPulses.reconcile(input, 0, null);
        var placed = AlignedTupletPulses.placements(score);
        for (var n : score.notes()) {
            assertNotNull(placed.get(n));
            if (n.staffIndex() == 0) {
                assertEquals(2, n.beamCount());
                assertEquals(3, n.tupletDivisor());
                assertEquals(2, n.tupletNormalNotes());
                assertEquals(0, n.augmentationDots());
                assertEquals(1.0 / 6, placed.get(n).duration(), .000001);
                double position = (n.positionInMeasure() - .10) / .22;
                assertEquals(Math.round(position * 6) / 6.0, placed.get(n).onset(), .000001);
            } else {
                assertEquals(.5, placed.get(n).duration(), .000001);
            }
        }
    }

    @Test public void missingIndependentRestLeavesAnIncompleteClockUnchanged() {
        var score = page(true);
        assertSame(score, AlignedTupletPulses.reconcile(score, 0, null));
        assertTrue(AlignedTupletPulses.placements(score).isEmpty());
    }

    private static ScorePageInterpretation page(boolean missingRest) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var rests = new ArrayList<ScoreRestEvent>();
        for (int beat = 0; beat < 4; beat++) {
            float anchor = .10f + .22f * beat;
            notes.add(new ScoreNoteEvent(0, anchor, 2, 1, 2, .65f, false, 0, 1,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1));
            if (!missingRest || beat != 2)
                rests.add(new ScoreRestEvent(0, anchor + .11f, .65f, .04f, 1, 2, .5));
            for (int slot = 1; slot <= 5; slot++) {
                float x = anchor + .22f * slot / 6;
                for (int pitch : new int[]{4, 6}) {
                    notes.add(new ScoreNoteEvent(0, x, pitch, 0, 2, .3f, false, slot == 1 ? 1 : 0,
                            2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1));
                }
            }
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .95f, .1f, .9f)), notes)
                .withRests(rests).withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4)));
    }
}
