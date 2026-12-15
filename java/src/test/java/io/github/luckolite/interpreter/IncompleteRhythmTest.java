// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public final class IncompleteRhythmTest {
    @Test
    public void interiorOmissionsKeepLaterAttacksOnTheirOwnBeats() {
        for (int beats : new int[] {3, 4, 6}) {
            for (int beams = 1; beams <= 3; beams++) {
                int count = beats << beams;
                for (int missing : new int[] {1, count / 2, count - 2}) {
                    checkRun(beats, beams, missing, -1, false);
                    if (missing + 1 < count - 1)
                        checkRun(beats, beams, missing, missing + 1, false);
                }
                checkRun(beats, beams, 1, count - 2, true);
                checkRun(beats, beams, 1, count - 2, false);
                checkRun(beats, beams, -1, -1, false);
            }
        }
    }

    private static void checkRun(int beats, int beams, int first, int second, boolean printed) {
        int count = beats << beams;
        float unit = 1f / (1 << beams);
        var notes = new ArrayList<ScoreNoteEvent>();
        var expected = new ArrayList<Double>();
        for (int i = 0; i < count; i++) {
            if (i == first || i == second) continue;
            float x = (float) (.04 + .89 * (i + .065 * Math.sin(i * 3)) / count);
            var note = new ScoreNoteEvent(2, x, i % 7, 0, 1, .4f, false, 0, beams);
            if (printed && i == second - 1) note = note.withFollowingRest(unit);
            notes.add(note);
            expected.add((double) i * unit);
        }
        var clock = ScoreRhythmProjection.resolve(notes, notes, beats, List.of());
        assertEquals(notes.size(), clock.size());
        for (int i = 0; i < notes.size(); i++) {
            assertEquals(expected.get(i), clock.get(i).onsetBeats(), .0001);
            assertEquals(unit, clock.get(i).durationBeats(), .0001);
        }
    }

    @Test
    public void unevenSpacingDoesNotMoveTheRunAfterAnOmission() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 16; i++) {
            if (i == 3) continue;
            float x = (float) (.04 + .87 * (i + .22 * Math.sin(i * 1.11)) / 16);
            notes.add(new ScoreNoteEvent(2, x, i % 7, 0, 1, .4f, false, 0, 2));
        }
        var clock = ScoreRhythmProjection.resolve(notes, notes, 4, List.of());
        for (int i = 0; i < notes.size(); i++)
            assertEquals((i < 3 ? i : i + 1) * .25, clock.get(i).onsetBeats(), .0001);
    }

    @Test
    public void missingSixteenthBesideLongerAttackDoesNotShortenThatAttack() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 16; i++) {
            if (i == 1 || i == 7) continue;
            notes.add(new ScoreNoteEvent(2, .04f + .057f * i, i % 7, 0, 1, .4f,
                    false, 0, i == 0 ? 1 : 2));
        }
        var clock = ScoreRhythmProjection.resolve(notes, notes, 4, List.of());
        assertEquals(.5, clock.get(0).durationBeats(), .0001);
        assertEquals(2, clock.get(6).onsetBeats(), .0001);
        assertEquals(3.75, clock.get(13).onsetBeats(), .0001);
    }

    @Test
    public void trailingSilenceAndEngravingPaddingStayAtTheEnd() {
        for (int count : new int[] {15, 16}) {
            var notes = new ArrayList<ScoreNoteEvent>();
            for (int i = 0; i < count; i++) {
                float x = .03f + i * .059f + (i == 8 ? .035f : 0);
                notes.add(new ScoreNoteEvent(2, x, i % 7, 0, 1, .4f, false, 0, 2));
            }
            var clock = ScoreRhythmProjection.resolve(notes, notes, 4, List.of());
            for (int i = 0; i < count; i++)
                assertEquals(i * .25, clock.get(i).onsetBeats(), .0001);
        }
    }

    @Test
    public void denseChordsStillShareAnAttack() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 32; i++) {
            float x = .03f + i * .029f;
            notes.add(new ScoreNoteEvent(2, x, 1, 0, 1, .4f, false, 0, 3));
            notes.add(new ScoreNoteEvent(2, x + .003f, 4, 0, 1, .4f, false, 0, 3));
        }
        var clock = ScoreRhythmProjection.resolve(notes, notes, 4, List.of());
        for (int i = 0; i < notes.size(); i++)
            assertEquals((i / 2) * .125, clock.get(i).onsetBeats(), .0001);
    }

    @Test
    public void oppositeSpacingOffsetsStillLeaveRoomForMissingAttacks() {
        checkUnevenRun(4, 2, 5, 6);
        checkUnevenRun(5, 3, 5, 6);
        checkUnevenRun(5, 3, 31, -1);
    }

    private static void checkUnevenRun(int beats, int beams, int first, int second) {
        int count = beats << beams;
        var notes = new ArrayList<ScoreNoteEvent>();
        var expected = new ArrayList<Double>();
        for (int i = 0; i < count; i++) {
            if (i == first || i == second) continue;
            float x = (float) (.02 + .87 * (i + .22 * Math.sin(i * 1.11)) / count);
            notes.add(new ScoreNoteEvent(2, x, i % 7, 0, 1, .4f, false, 0, beams));
            expected.add(i / (double) (1 << beams));
        }
        var clock = ScoreRhythmProjection.resolve(notes, notes, beats, List.of());
        assertEquals(expected.size(), clock.size());
        for (int i = 0; i < clock.size(); i++)
            assertEquals(expected.get(i), clock.get(i).onsetBeats(), .0001);
    }

    @Test
    public void stretchedIntervalsAloneDoNotConsumeTrailingSilence() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (float x : new float[] {.045f, .138f, .271f, .428f, .530f, .612f, .748f})
            notes.add(new ScoreNoteEvent(2, x, notes.size(), 0, 1, .4f, false, 0, 1));
        var clock = ScoreRhythmProjection.resolve(notes, notes, 4, List.of());
        for (int i = 0; i < notes.size(); i++)
            assertEquals(i * .5, clock.get(i).onsetBeats(), .0001);
    }

    @Test
    public void rapidChordColumnsKeepTheirBeatsAcrossGapsAndTrailingSilence() {
        for (int beats : new int[] {3, 4, 6}) {
            int slots = beats * 8;
            for (int gap : new int[] {7, slots / 2 - 1, slots - 2, slots}) {
                var notes = new ArrayList<ScoreNoteEvent>();
                var expected = new ArrayList<Double>();
                for (int i = 0; i < slots; i++) {
                    if (i == gap || i == gap + 1) continue;
                    float x = (float) (.02 + (i + .22 * Math.sin(i * 2.98)) * .92 / slots);
                    notes.add(new ScoreNoteEvent(2, x, 1, 0, 1, .4f, false, 0, 3));
                    expected.add(i * .125);
                    if (i % 2 == 0) {
                        notes.add(new ScoreNoteEvent(2, x + .003f, 4, 0, 1, .4f, false, 0, 3));
                        expected.add(i * .125);
                    }
                }
                var clock = ScoreRhythmProjection.resolve(notes, notes, beats, List.of());
                for (int i = 0; i < notes.size(); i++)
                    assertEquals(expected.get(i), clock.get(i).onsetBeats(), .0001);
            }
        }
    }
}
