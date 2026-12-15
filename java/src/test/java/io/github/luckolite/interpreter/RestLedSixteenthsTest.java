// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class RestLedSixteenthsTest {
    private static final int W = 460, H = 360;

    private static ScoreNoteEvent note(int x, int y, int beams, int step) {
        return new ScoreNoteEvent(0, x / (float) W, step, 0, 2, y / (float) H,
                false, 0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0, 1, 0, 0,
                ScoreNoteEvent.CLEF_TREBLE, false, 0, false, 0, 0, 1).withStemDirection(beams == 2 ? 1 : -1);
    }

    private static ScorePageInterpretation figure() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int x = 40; x <= 340; x += 100) {
            notes.add(note(x, 175, 1, 4));
            notes.add(note(x, 195, 1, 2));
            notes.add(note(x + 33, 120, 2, 10));
            notes.add(note(x + 33, 140, 2, 8));
            notes.add(note(x + 66, 150, 2, 7));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes, 1, List.of(), List.of());
    }

    private static byte[] ink(int count, boolean rests) {
        byte[] plane = new byte[W * H];
        Arrays.fill(plane, (byte) 250);
        String[] three = {"..####..", ".######.", "##...###", ".....###", "....###.", "..####..",
                "..####..", "....###.", ".....###", "##...###", ".######.", "..####.."};
        for (int x = 40; x <= 340; x += 100) {
            if (rests)
                for (int y : new int[] {103, 122})
                    for (int j = 0; j < 9; j++)
                        Arrays.fill(plane, (y + j) * W + x - 7, (y + j) * W + x + 7, (byte) 30);
            if (count-- <= 0) continue;
            for (int j = 0; j < 24; j++)
                for (int i = 0; i < 16; i++)
                    if (three[j / 2].charAt(i / 2) == '#') plane[(28 + j) * W + x + 25 + i] = 24;
        }
        return plane;
    }

    private static ScorePageInterpretation read(ScorePageInterpretation input, byte[] one, byte[] two) {
        return TripletRhythmDetector.recoverRestLedPairs(input,
                TripletRhythmDetector.onsets(input.notes()), one, two, W, H);
    }

    @Test public void recoversOnlyUpperVoiceAndItsSixteenthRests() {
        var original = figure();
        var result = read(original, ink(2, true), ink(2, true));
        assertEquals(4, result.rests().size());
        for (var rest : result.rests()) assertEquals(1.0 / 6, rest.durationBeats(), 1e-6);
        for (var n : result.notes()) assertEquals(n.beamCount() == 2 ? 3 : 1, n.tupletDivisor());
        assertSame(result, read(result, ink(2, true), ink(2, true)));
    }

    @Test public void rejectsUncorroboratedNumeralAndMissingRestHooks() {
        var original = figure();
        assertSame(original, read(original, ink(2, true), ink(1, true)));
        assertSame(original, read(original, ink(2, true), ink(2, false)));
    }

    @Test public void anchorsBothVoicesAtTheWrittenEighthPulse() {
        var score = read(figure(), ink(2, true), ink(2, true));
        var notes = score.notes();
        var rhythm = ScoreRhythmProjection.resolve(score, notes, 2);
        for (int i = 0; i < notes.size(); i++) {
            int member = i % 5;
            double expected = (i / 5) * .5 + (member < 2 ? 0 : member < 4 ? 1. / 6 : 1. / 3);
            assertEquals(expected, rhythm.get(i).onsetBeats(), 1.e-6);
            assertEquals(member < 2 ? .5 : 1. / 6, rhythm.get(i).durationBeats(), 1.e-6);
            assertEquals(2., AlternatingRestLedTriplets.restPulses(score).get(notes.get(i)).beats(), 0);
        }
        assertTrue(AlternatingRestLedTriplets.restPulses(
                score.withRests(score.rests().subList(0, 3))).isEmpty());
        var misplaced = new ArrayList<>(score.rests());
        misplaced.set(1, new ScoreRestEvent(0, .98f, .2f, .05f, 0, 2, 1. / 6));
        assertTrue(AlternatingRestLedTriplets.restPulses(score.withRests(misplaced)).isEmpty());
    }

    @Test public void alternatingRestsDoNotShortenOrDelayTheQuarterVoice() {
        var notes = new ArrayList<ScoreNoteEvent>();
        var rests = new ArrayList<ScoreRestEvent>();
        for (int beat = 0; beat < 4; beat++) {
            float x = .06f + .23f * beat;
            int flag = beat == 3 ? 0 : 1;
            notes.add(voiceHead(x, 0, 3, 0, 1).withBoundaryTies(beat == 0 ? 1 : 0));
            for (int step : new int[]{-3, -1})
                notes.add(voiceHead(x + .115f * flag, 0, step, flag, beat == 0 ? 0 : -1)
                        .withFollowingRest(beat == 0 ? .5f : 0));
            for (int step : new int[]{-4, 3})
                notes.add(voiceHead(x, 1, step, flag, 1).withFollowingRest(.5f * flag));
            if (beat == 3) break;
            if (beat != 0) rests.add(new ScoreRestEvent(0, x, .4f, .05f, 0, 2, .5));
            rests.add(new ScoreRestEvent(0, x + .115f, .7f, .05f, 1, 2, .5));
        }
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withRests(List.copyOf(rests));
        var rhythm = ScoreRhythmProjection.resolve(score, notes, 4);
        for (int i = 0; i < notes.size(); i++) {
            int beat = i / 5, member = i % 5;
            double offset = beat < 3 && (member == 1 || member == 2) ? .5 : 0;
            assertEquals(beat + offset, rhythm.get(i).onsetBeats(), 0);
            assertEquals(member == 0 || beat == 3 ? 1 : .5, rhythm.get(i).durationBeats(), 0);
        }
        rests.add(new ScoreRestEvent(0, .06f, .4f, .05f, 0, 2, .5));
        assertEquals(20, AlternatingRestLedTriplets.restPulses(score.withRests(List.copyOf(rests))).size());
        rests.remove(0);
        assertTrue(AlternatingRestLedTriplets.restPulses(score.withRests(List.copyOf(rests))).isEmpty());
        rests.add(new ScoreRestEvent(0, .06f, .7f, .05f, 1, 2, .5));
        assertTrue(AlternatingRestLedTriplets.restPulses(score.withRests(rests)).isEmpty());
    }

    private static ScoreNoteEvent voiceHead(float x, int staff, int step, int beams, int stem) {
        return new ScoreNoteEvent(0, x, step, staff, 2, .3f + .4f * staff - step * .01f,
                false, 0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0,
                1, 0, 0, staff == 0 ? 30 : 18, false, 0, false, 0, 0, 1, stem,
                ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }
}
