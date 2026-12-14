// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public class MovingBassUnderChordsTest {
    private static ScoreNoteEvent head(float x, int step, int stem, int beats, int dots) {
        return new ScoreNoteEvent(3, x, step, 1, 2, .55f - step * .006f, false, dots,
                beats == 0 ? 1 : 0, 2, beats).withStemDirection(stem);
    }

    private static List<ScoreNoteEvent> phrase(boolean dotted) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int step : new int[] {3, 6, 8}) {
            notes.add(head(.09f, step, 1, 1, 0));
        }
        for (int step : new int[] {3, 6, 8}) {
            notes.add(head(.31f, step, 1, dotted ? 2 : 1, dotted ? 1 : 0));
        }
        if (!dotted) {
            notes.add(head(.49f, 4, 1, 2, 0));
            notes.add(head(.49f, 9, 1, 2, 0));
        }
        for (int i = 0; i < 4; i++) notes.add(head(.55f + .11f * i, i - 2, -1, 0, 0));
        return notes;
    }

    @Test public void alignedQuarterChordsAndDisplacedHalfChordRetainTheirValues() {
        check(false);
    }

    @Test public void dottedHalfAndLowerEighthsEndTogether() {
        check(true);
    }

    private static void check(boolean dotted) {
        var notes = phrase(dotted);
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.get(i);
            int tail = i - (notes.size() - 4);
            double onset = tail >= 0 ? 2 + tail * .5 : i / 3;
            double duration = tail >= 0 ? .5 : i < 3 ? 1 : dotted ? 3 : i < 6 ? 1 : 2;
            assertEquals(onset, ScoreNoteTiming.beatInMeasure(note, notes, 4), 0);
            assertEquals(duration, ScoreNoteTiming.resolvedWrittenDurationBeats(note, notes, 4), 0);
        }
    }

    @Test public void rejectsIncompleteOrContradictoryEvidence() {
        var notes = phrase(false);
        var end = notes.get(notes.size() - 1);
        for (var wrong : List.of(end.withStemDirection(1), end.withCrossStaffBeam(),
                end.withBeamDotsAndStem(2, 0, -1), end.withFollowingRest(.5f), head(.78f, 1, -1, 0, 0))) {
            var changed = new ArrayList<>(notes);
            changed.set(notes.size() - 1, wrong);
            assertTrue(Double.isNaN(ScoreWrittenVoiceClocks.onsetBesideHold(notes.get(0), changed, 4)));
        }
        assertTrue(Double.isNaN(ScoreWrittenVoiceClocks.onsetBesideHold(notes.get(0), notes, 3)));
        var shortHold = phrase(true);
        shortHold.replaceAll(n -> n.withoutAugmentationDots());
        assertTrue(Double.isNaN(ScoreWrittenVoiceClocks.onsetBesideHold(shortHold.get(0), shortHold, 4)));
    }
}
