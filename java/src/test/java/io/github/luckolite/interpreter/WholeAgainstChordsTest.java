// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public final class WholeAgainstChordsTest {
    private static ScoreNoteEvent note(float x, int step, int stem, int beams) {
        return new ScoreNoteEvent(3, x, step, 0, 2, .31f - step * .004f, false,
                0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, stem == 0 ? 4f : beams == 0 ? 1f : 0f)
                .withStemDirection(stem);
    }

    private static List<ScoreNoteEvent> chords(int stem, boolean mixed) {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(note(.083f, 4, 0, 0));
        float[] positions = mixed ? new float[]{.18f, .36f, .53f, .67f, .83f}
                : new float[]{.18f, .40f, .61f, .82f};
        for (int i = 0; i < positions.length; i++) {
            int beams = mixed && (i == 2 || i == 3) ? 1 : 0;
            notes.add(note(positions[i], 4 + stem * (1 + i % 2), stem, beams));
            notes.add(note(positions[i] + .002f, 4 + stem * (4 + i % 2), stem, beams));
        }
        return notes;
    }

    @Test public void fullChordsBesideAWholeKeepTheirOwnWrittenClock() {
        for (int stem : new int[]{-1, 1}) {
            for (boolean mixed : new boolean[]{false, true}) {
                var notes = chords(stem, mixed);
                double[] times = mixed ? new double[]{0, 1, 2, 2.5, 3} : new double[]{0, 1, 2, 3};
                for (int i = 0; i < notes.size(); i++) {
                    var n = notes.get(i);
                    assertEquals(i == 0 ? 0 : times[(i - 1) / 2],
                            ScoreNoteTiming.beatInMeasure(n, notes, 4), .0001);
                    assertEquals(i == 0 ? 4 : n.beamCount() > 0 ? .5 : 1,
                            ScoreNoteTiming.resolvedWrittenDurationBeats(n, notes, 4), .0001);
                }
            }
        }
    }

    private static List<ScoreNoteEvent> singleQuarters(int stem) {
        return new ArrayList<>(List.of(note(.12f, 4 + stem * 3, stem, 0), note(.14f, 4, 0, 0),
                note(.36f, 4 + stem * 4, stem, 0), note(.59f, 4 + stem * 3, stem, 0),
                note(.82f, 4 + stem, stem, 0)));
    }

    @Test public void aWholeAndFourEvenSingleQuartersStartTogether() {
        for (int stem : new int[]{-1, 1}) {
            var notes = singleQuarters(stem);
            for (int i = 0; i < notes.size(); i++) {
                var n = notes.get(i);
                assertEquals(Math.max(0, i - 1),
                        ScoreWrittenVoiceClocks.onsetBesideFullBarHold(n, notes, 4), .0001);
                assertEquals(Math.max(0, i - 1), ScoreNoteTiming.beatInMeasure(n, notes, 4), .0001);
                assertEquals(i == 1 ? 4 : 1,
                        ScoreNoteTiming.resolvedWrittenDurationBeats(n, notes, 4), .0001);
            }
        }
    }

    @Test public void singleQuartersNeedAnIndependentCompleteLine() {
        for (var alternative : List.of(note(.59f, 7, -1, 0), note(.59f, 3, 1, 0),
                note(.59f, 7, 1, 1), note(.59f, 7, 1, 0).withLeadingRest(.5f),
                note(.36f, 7, 1, 0), note(.72f, 7, 1, 0))) {
            var notes = singleQuarters(1);
            notes.set(3, alternative);
            refuse(notes);
        }
        var displaced = singleQuarters(1);
        displaced.set(1, note(.17f, 4, 0, 0));
        refuse(displaced);
        var wrongMeter = singleQuarters(1);
        assertTrue(Double.isNaN(ScoreWrittenVoiceClocks.onsetBesideFullBarHold(
                wrongMeter.get(1), wrongMeter, 3)));
    }

    private static void refuse(List<ScoreNoteEvent> notes) {
        assertTrue(Double.isNaN(ScoreWrittenVoiceClocks.onsetBesideFullBarHold(
                notes.get(1), notes, 4)));
    }

    @Test public void rejectsIncompleteOrContradictoryChords() {
        var notes = chords(-1, true);
        notes.remove(4);
        refuse(notes);
        notes = chords(-1, true);
        notes.set(3, notes.get(3).withStemDirection(1));
        refuse(notes);
        notes = chords(-1, true);
        notes.set(4, note(.36f, 6, -1, 0));
        refuse(notes);
        notes = chords(-1, true);
        notes.set(3, notes.get(4));
        refuse(notes);
    }

    @Test public void rejectsRestSpaceMissingTimeAndImplausibleDisplacement() {
        var notes = chords(-1, true);
        notes.set(1, notes.get(1).withLeadingRest(.5f));
        refuse(notes);
        notes = chords(-1, true);
        notes.subList(5, 7).clear();
        refuse(notes);
        notes = chords(-1, true);
        notes.set(0, note(.01f, 4, 0, 0));
        refuse(notes);
    }

    private static List<ScoreNoteEvent> delayedChords(int stem) {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(new ScoreNoteEvent(3, .07f, 7, 0, 2, .3f, false,
                0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2f).withStemDirection(-stem));
        float[] positions = {.28f, .48f, .64f, .80f};
        for (int i = 0; i < positions.length; i++) {
            int beams = i == 1 || i == 2 ? 2 : 1;
            for (int k = 0; k < 2; k++)
                notes.add(note(positions[i] + .001f * k, 4 + k * 2, stem, beams)
                        .withLeadingRest(i == 0 ? .5f : 0));
        }
        return notes;
    }

    @Test public void theMovingVoiceOwnsItsRestOnceAndRetainsItsPrintedValues() {
        for (int stem : new int[]{-1, 1}) {
            var notes = delayedChords(stem);
            double[] times = {.5, 1, 1.25, 1.5};
            for (int i = 0; i < notes.size(); i++) {
                var n = notes.get(i);
                double expected = i == 0 ? 0 : times[(i - 1) / 2];
                assertEquals(expected, ScoreWrittenVoiceClocks.onsetBesideFullBarHold(n, notes, 2), .0001);
                assertEquals(expected, ScoreNoteTiming.beatInMeasure(n, notes, 2), .0001);
                assertEquals(ScoreNoteTiming.writtenDurationBeats(n),
                        ScoreNoteTiming.resolvedWrittenDurationBeats(n, notes, 2), .0001);
            }
        }
    }

    @Test public void aMissingOrConflictingRestCannotCloseTheMovingVoice() {
        for (int index : new int[]{1, 2, 4, 8}) {
            var notes = delayedChords(-1);
            notes.set(index, notes.get(index).withLeadingRest(.25f));
            assertTrue(Double.isNaN(ScoreWrittenVoiceClocks.onsetBesideFullBarHold(notes.get(3), notes, 2)));
        }
    }
}
