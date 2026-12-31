// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.*;
import org.junit.Test;

public final class SustainedVoiceTimingTest {
    private static ScoreNoteEvent note(float x, int staff, int step, int stem, int length) {
        return new ScoreNoteEvent(0, x, step, staff, 2, staff == 0 ? .3f : .7f, false, 0,
                0, 2, length, 1, 0, 0, staff == 0 ? 30 : 18, false,
                0, false, 0, 0, 1, stem, ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }

    private static List<ScoreNoteEvent> voices(int staff, float sustain, float middle, int length) {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(note(sustain, staff, 3, 0, 4));
        int stem = staff == 0 ? 1 : -1;
        for (int step : new int[]{0, 7}) {
            notes.add(note(.17f, staff, step, stem, 1));
            notes.add(note(middle, staff, step + 1, stem, length));
            notes.add(note(.82f, staff, step + 2, stem, 1));
        }
        notes.add(note(.16f, 1 - staff, 6, 0, 4));
        return notes;
    }

    private static ScorePageInterpretation score(List<ScoreNoteEvent> notes, ScoreRestEvent... rests) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .9f, .1f, .9f)),
                notes, 1, List.of(), List.of(), List.of(), List.of(rests));
    }

    @Test public void openingWholeNoteMayBeDisplacedToEitherSideInEitherHand() {
        for (int staff : new int[]{0, 1}) for (float x : new float[]{.13f, .21f}) {
            var notes = voices(staff, x, .41f, 2);
            var page = score(notes);
            var placements = GrandStaffPulseClock.resolve(page);
            assertEquals(7, placements.size());
            double[] starts = {0, 0, 1, 3, 0, 1, 3};
            try (var session = ScoreNoteTiming.beginTimingSession(page)) {
                for (int i = 0; i < starts.length; i++) {
                    var n = notes.get(i);
                    assertEquals(starts[i], ScoreNoteTiming.beatInMeasure(n, notes, 4), 0);
                    assertEquals(n.unbeamedDurationBeats(),
                            ScoreNoteTiming.resolvedWrittenDurationBeats(n, notes, 4), 0);
                }
            }
        }
    }

    @Test public void delayOrIncompleteVoiceKeepsItsPrintedGap() {
        assertTrue(GrandStaffPulseClock.resolve(score(voices(0, .02f, .41f, 2))).isEmpty());
        assertTrue(GrandStaffPulseClock.resolve(score(voices(0, .13f, .41f, 1))).isEmpty());
        assertTrue(GrandStaffPulseClock.resolve(score(voices(0, .13f, .25f, 2))).isEmpty());
        var notes = voices(0, .13f, .41f, 2);
        assertTrue(GrandStaffPulseClock.resolve(score(notes,
                new ScoreRestEvent(0, .08f, .3f, .02f, 0, 2))).isEmpty());
        notes.set(4, note(.17f, 0, 7, 1, 2));
        assertTrue(GrandStaffPulseClock.resolve(score(notes)).isEmpty());
    }

    @Test public void overhangCannotConsumeTheLastAttack() {
        double[] impossible = { .5, .5, .5, .5, .5 };
        assertTrue(ScoreRhythmGeometry.overfillsMeasure(impossible, 2, true));
        assertFalse(ScoreRhythmGeometry.overfillsMeasure(impossible, 2, false));
        assertTrue(ScoreRhythmGeometry.fillsMeasure(impossible, 2));
        double[] sustain = { .5, .5, .5, 1 };
        assertFalse(ScoreRhythmGeometry.overfillsMeasure(sustain, 2, true));
        assertTrue(ScoreRhythmGeometry.fillsMeasure(sustain, 2));
    }

    private static ScoreNoteEvent attack(int stem, int beams, int dots) {
        return new ScoreNoteEvent(0, .1f, stem * 3, 0, 1, .4f, false, dots,
                beams, 2, beams == 0 ? 1 : 0, 1, 0, 0, 30, false,
                0, false, 0, 0, 1, stem, ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }

    @Test public void opposingQuarterDoesNotDotTheMovingVoice() {
        for (int stem : new int[]{1, -1}) {
            var group = new ScoreNoteTiming.RhythmGroup(.1f);
            group.add(attack(stem, 0, 1));
            group.add(attack(-stem, 1, 0));
            assertEquals(.5, group.writtenDuration(), 0);
            group.add(attack(-stem, 1, 1));
            assertEquals(.75, group.writtenDuration(), 0);
        }
    }

    @Test public void sameOrUncertainStemsPreserveSharedDots() {
        for (int stem : new int[]{0, 1}) {
            var group = new ScoreNoteTiming.RhythmGroup(.1f);
            group.add(attack(stem, 1, 0));
            group.add(attack(1, 0, 1));
            assertEquals(.75, group.writtenDuration(), 0);
        }
    }

    private static ScoreNoteEvent line(float x, int stem, int beams, int dots) {
        return new ScoreNoteEvent(0, x, stem * 4, 0, 1, .5f, false, dots,
                beams, 2, 0, 1, 0, 0, 30).withStemDirection(stem);
    }

    @Test public void oneDottedCounterlineMustRejoinTheMovingPulseExactly() {
        var notes = new java.util.ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 8; i++) {
            float x = .08f + .11f*i;
            notes.add(line(x, i == 1 ? 0 : 1, 2, 0));
            if (i == 0 || i == 3 || i == 4 || i == 6)
                notes.add(line(x, -1, i == 3 ? 2 : 1, i == 0 ? 1 : 0));
        }
        var groups = ScoreWrittenAttackClock.buildRhythmGroups(notes);
        double[] expected = new double[8];
        java.util.Arrays.fill(expected, .25);
        org.junit.Assert.assertArrayEquals(expected, ScoreWrittenVoiceClocks.parallelWrittenClock(groups, 2), 0);
        org.junit.Assert.assertNull(ScoreWrittenVoiceClocks.parallelWrittenClock(groups, 3));
        notes.remove(5);
        org.junit.Assert.assertNull(ScoreWrittenVoiceClocks.parallelWrittenClock(
                ScoreWrittenAttackClock.buildRhythmGroups(notes), 2));
    }

    @Test public void wideGraceRunRequiresBothRailsAndEveryShaft() {
        int w = 124, h = 202;
        byte[] ink = new byte[w*h], mask = new byte[w*h];
        java.util.Arrays.fill(ink, (byte) 255);
        int[] xs = {32,44,56,68}, ys = {172,140,108,76};
        for (int i = 0; i < xs.length; i++)
            for (int y = 30 + (68-xs[i])/2; y < ys[i]; y++) {
                ink[y*w + xs[i]] = 20;
                mask[y*w + xs[i]] = OmrMeasurePostProcessor.STEM_OR_REST;
            }
        for (int x = 32; x <= 68; x++) ink[(27+(68-x)/2)*w+x] = 20;
        org.junit.Assert.assertFalse(OmrScoreInterpreter.ascendingGraceRail(mask, ink, w, h, xs, ys, 12));
        for (int x = 32; x <= 68; x++) ink[(33+(68-x)/2)*w+x] = 20;
        org.junit.Assert.assertTrue(OmrScoreInterpreter.ascendingGraceRail(mask, ink, w, h, xs, ys, 12));
        for (int y = 45; y < 140; y++) mask[y*w + xs[1]] = 0;
        org.junit.Assert.assertFalse(OmrScoreInterpreter.ascendingGraceRail(mask, ink, w, h, xs, ys, 12));
    }

    @Test public void translatedNumeralRequiresContrastAndMatchingShape() {
        int w = 120, h = 60;
        byte[] ink = new byte[w*h];
        java.util.Arrays.fill(ink, (byte) 245);
        var ref = new TripletRhythmDetector.Glyph(82, 20, 89, 33);
        for (int y = 20; y <= 33; y++)
            for (int x = 82; x <= 89; x++) {
                if (x < 88 && y != 20 && y != 27 && y != 33) continue;
                ink[y*w+x] = 50;
                ink[(y-3)*w+x-57] = 106;
            }
        org.junit.Assert.assertEquals(new TripletRhythmDetector.Glyph(25, 17, 32, 30),
                TripletRhythmDetector.matchingThree(ink, w, h, ref, -55, 12));
        for (int y = 17; y <= 30; y++) java.util.Arrays.fill(ink, y*w+25, y*w+33, (byte) 111);
        org.junit.Assert.assertNull(TripletRhythmDetector.matchingThree(ink, w, h, ref, -55, 12));
    }

}
