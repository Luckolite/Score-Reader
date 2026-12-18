// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class DottedTupletPickupTest {
    private static ScoreNoteEvent attack(float position, int step, int beams, int dots) {
        return new ScoreNoteEvent(0, position, step, 0, 2, .2f, false, dots).withBeamCount(beams);
    }

    private static ScorePageInterpretation example(int count, int dots, int beams) {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(attack(.03f, 8, 1, dots));
        notes.add(attack(.22f, 4, beams, 0));
        for (int i = 0; i < count; i++)
            notes.add(attack(.26f + i * .04f, 4, 2, 0).withTupletRatio(7, 4));
        notes.add(attack(.61f, 4, 1, 0));
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f,.9f,.1f,.5f)), notes);
    }

    @Test public void pickupClosesFirstBeatBeforeSevenEvenAttacks() {
        var score = example(7, 2, 2);
        var clock = DottedPianoClock.clock(score);
        assertEquals(10, clock.size());
        assertEquals(.125, clock.get(score.notes().get(1)).duration(), 0);
        for (int i = 0; i < 7; i++)
            assertEquals(1 + i / 7., clock.get(score.notes().get(2 + i)).onset(), 1e-8);
    }

    @Test public void rejectsBrokenGroupsAndConflictingPickupRhythms() {
        assertTrue(DottedPianoClock.clock(example(6, 2, 2)).isEmpty());
        assertTrue(DottedPianoClock.clock(example(8, 2, 2)).isEmpty());
        assertTrue(DottedPianoClock.clock(example(7, 1, 2)).isEmpty());
        assertTrue(DottedPianoClock.clock(example(7, 2, 1)).isEmpty());
    }

    @Test public void requireTwoIndependentBrokenChordResolutions() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int half = 0; half < 2; half++) {
            int i = 0;
            for (int pitch : new int[]{-2, 5, 7, 12, 7, 9, 12}) {
                float x = .07f + .5f * half + .07f * Math.min(i, 4);
                var n = new ScoreNoteEvent(0, x, pitch, 1, 2, .4f, false, 0);
                notes.add(i++ < 4 ? n.withBeamCount(2) : n);
            }
        }
        var bars = List.of(new MeasureRegion(.1f,.9f,.1f,.5f));
        var slots = DottedPianoClock.clock(new ScorePageInterpretation(bars, notes));
        assertEquals(14, slots.size());
        assertEquals(2.75, slots.get(notes.get(10)).onset(), 0);
        notes.remove(8);
        assertTrue(DottedPianoClock.clock(new ScorePageInterpretation(bars, notes)).isEmpty());
    }

    @Test public void onlyUseSustainedHalfUnderAlignedQuarterAttacks() {
        var bars = List.of(new MeasureRegion(.1f,.9f,.1f,.5f));
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(new ScoreNoteEvent(0, .08f, 0, 1, 2, .4f, false, 0).withBeamAndStem(0, 1, 1));
        var held = new ScoreNoteEvent(0, .4f, 3, 1, 2, .4f, false, 1).withBeamAndStem(0, -1, 2);
        notes.add(held);
        for (float x : new float[]{.4f, .62f, .84f})
            for (int hand = 0; hand < 2; hand++)
                notes.add(new ScoreNoteEvent(0, x, 6, hand, 2, .2f, false, 0).withBeamAndStem(0, 1, 1));
        var slots = DottedPianoClock.clock(new ScorePageInterpretation(bars, notes));
        assertEquals(3, slots.get(held).duration(), 0);
        assertEquals(1, slots.get(held).onset(), 0);
        notes.remove(notes.size()-1);
        assertTrue(DottedPianoClock.clock(new ScorePageInterpretation(bars, notes)).isEmpty());
    }

    @Test public void pairedDescendingGroupsNeedAClosedSeptupletOrCounterStaffRests() {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(attack(.02f, 8, 1, 0));
        notes.add(attack(.13f, 7, 1, 0));
        for (int i = 0; i < 6; i++) notes.add(attack(.24f + i * .05f, 7 - i / 2, 2, 0));
        notes.add(attack(.54f, 4, 0, 0));
        for (int i = 0; i < 7; i++) notes.add(attack(.72f + i * .04f, 4 - i / 2, 2, 0));
        notes.set(9, notes.get(9).withIncomingTie(2));
        var bars = List.of(new MeasureRegion(.1f,.9f,.1f,.6f));
        assertTrue(DottedPianoClock.clock(new ScorePageInterpretation(bars, notes)).isEmpty());
        for (int i = 9; i < 16; i++) notes.set(i, notes.get(i).withTupletRatio(7, 4));
        var clock = DottedPianoClock.clock(new ScorePageInterpretation(bars, notes));
        assertEquals(16, clock.size());
        assertEquals(1 / 6., clock.get(notes.get(3)).duration(), 1e-8);
        assertEquals(3 + 6 / 7., clock.get(notes.get(15)).onset(), 1e-8);
        notes.set(4, attack(.34f, 10, 2, 0));
        assertTrue(DottedPianoClock.clock(new ScorePageInterpretation(bars, notes)).isEmpty());
    }

    @Test public void denseTailCannotRestartInsideEarlierBeats() {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(attack(.01f, 10, 1, 2));
        notes.add(attack(.1f, 6, 3, 0));
        for (int i = 0; i < 7; i++)
            notes.add(attack(.13f + i * .03f, 6, 2, 0).withTupletRatio(7, 4));
        notes.add(attack(.34f, 6, 1, 0));
        for (int i = 0; i < 4; i++) notes.add(attack(.4f + .03f * i, 6 + i % 2, 3, 0));
        for (int i = 0; i < 16; i++) notes.add(attack(.52f + .03f * i, 13 - i, 3, 0));
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(.1f,.9f,.1f,.6f)), notes);
        var clock = DottedPianoClock.clock(score);
        double beat = 0;
        for (var n : score.notes()) {
            assertEquals(beat, clock.get(n).onset(), 1e-8);
            beat += clock.get(n).duration();
        }
        assertEquals(4, beat, 1e-8);
    }

    @Test public void closingGroupsRequireAlignedBassResolution() {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(attack(.01f, 10, 1, 2));
        notes.add(attack(.1f, 6, 3, 0));
        for (int i = 0; i < 7; i++)
            notes.add(attack(.13f + i * .03f, 6, 2, 0).withTupletRatio(7, 4));
        notes.add(attack(.34f, 6, 2, 1));
        int[] steps = {5,5,6,5,4,5,6,7,8,10,10,9,8,7,7,9,8,7};
        for (int i = 0; i < steps.length; i++)
            notes.add(attack(.4f + i * .03f + (i >= 4 ? .015f : 0) + (i >= 10 ? .02f : 0),
                    steps[i], i == 9 ? 1 : 2, 0));
        var bars = List.of(new MeasureRegion(.1f,.9f,.1f,.6f));
        assertFalse(DottedPianoClock.clock(new ScorePageInterpretation(bars, notes)).containsKey(notes.get(9)));
        for (int i = 0; i < 3; i++)
            notes.add(new ScoreNoteEvent(0, .685f, i * 2, 1, 2, .5f, false, 0));
        var clock = DottedPianoClock.clock(new ScorePageInterpretation(bars, notes));
        assertEquals(.375, clock.get(notes.get(9)).duration(), 1e-8);
        assertEquals(1 / 20., clock.get(notes.get(14)).duration(), 1e-8);
        assertEquals(3, clock.get(notes.get(19)).onset(), 1e-8);
        assertEquals(4, clock.get(notes.get(27)).onset() + clock.get(notes.get(27)).duration(), 1e-8);
    }
}
