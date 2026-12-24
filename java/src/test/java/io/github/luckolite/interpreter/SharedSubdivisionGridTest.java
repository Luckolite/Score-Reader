// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class SharedSubdivisionGridTest {
    private static ScoreNoteEvent attack(int bar, float x, int staff, int step, int stem) {
        return new ScoreNoteEvent(bar, x, step, staff, 2, staff == 0 ? .3f : .7f, false, 0,
                1, 0, 0, 1, 0, 0, staff == 0 ? 30 : 18, false,
                0, false, 0, 0, 1, stem, ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }

    private static ScorePageInterpretation mixed(boolean marked, boolean shortBar) {
        var bars = List.of(new MeasureRegion(.05f, shortBar ? .22f : .43f, .1f, .9f),
                new MeasureRegion(.45f, .95f, .1f, .9f));
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int bar = 0; bar < 2; bar++) {
            int count = bar == 0 ? 3 : 5;
            for (int j = 0; j < count; j++) {
                float x = (j + .5f) / count;
                for (int staff = 0; staff < 2; staff++) {
                    if (j != count - 2) {
                        var high = attack(bar, x, staff, 8, 1);
                        if (j == count - 3 && staff == 0) high = high.withBeamDotsAndStem(0, 0, 1, 1);
                        notes.add(high);
                    }
                    var low = attack(bar, x, staff, j == count - 2 ? 1 : 4, -1);
                    if (marked && bar == 1 && j >= 2 && staff == 0) low = low.withTupletRatio(3, 2);
                    notes.add(low);
                }
            }
        }
        return new ScorePageInterpretation(bars, notes, 0, List.of(), List.of(),
                List.of(new ScoreMeterChange(0, 2, 4)), List.of());
    }

    @Test public void commonSubdivisionPreservesTheHeldVoiceAndOnlyShortensThePickup() {
        var fixed = SharedSubdivisionGrid.apply(mixed(true, true));
        assertTrue(fixed.openingPickup());
        assertEquals(1, ScoreOpeningDuration.provedQuarterBeats(fixed, 2), 0);
        assertFalse(Double.isFinite(ScoreOpeningDuration.provedClosingQuarterBeats(fixed, 2)));
        var positions = GrandStaffPulseClock.resolve(fixed);
        assertEquals(fixed.notes().size(), positions.size());
        for (var n : fixed.notes()) {
            var t = positions.get(n);
            if (n.measureIndex() == 1 && n.positionInMeasure() < .4) {
                assertEquals(.5, t.duration(), 0);
                assertEquals(1, n.tupletDivisor());
            } else {
                assertEquals(3, n.tupletDivisor());
                assertEquals(n.staffStep() == 8 && n.positionInMeasure() < .6 ? 2d / 3 : 1d / 3,
                        t.duration(), 1e-6);
                if (n.staffStep() == 1)
                    assertEquals(n.measureIndex() + 1d / 3, t.onset(), 1e-6);
            }
        }
    }

    @Test public void geometryAloneCannotProveTupletsOrAPickup() {
        var plain = mixed(false, true);
        assertSame(plain, SharedSubdivisionGrid.apply(plain));
        assertFalse(SharedSubdivisionGrid.apply(mixed(true, false)).openingPickup());
    }

    private static ScorePageInterpretation regular(boolean displaced) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int bar = 0; bar < 2; bar++) for (int j = 0; j < 9; j++) {
            float x = (j + .5f) / 9;
            if (bar == 1 && j == 4 && displaced) x += .075f;
            var moving = attack(bar, x, 0, j, 1);
            notes.add(bar == 0 ? moving.withTupletRatio(3, 2) : moving);
            if (j % 3 == 0) notes.add(attack(bar, x, 1, 3, -1).withBeamDotsAndStem(0, 0, -1, 1));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .48f, .1f, .9f),
                new MeasureRegion(.52f, .9f, .1f, .9f)), notes, 0, List.of(), List.of(),
                List.of(new ScoreMeterChange(0, 3, 4)), List.of());
    }

    @Test public void continuationKeepsAccompanimentOnItsOwnPulse() {
        var score = SharedSubdivisionGrid.apply(regular(false));
        var positions = GrandStaffPulseClock.resolve(score);
        for (var n : score.notes()) {
            assertEquals(n.staffIndex() == 0 ? 3 : 1, n.tupletDivisor());
            assertEquals(n.staffIndex() == 0 ? 1d / 3 : 1, positions.get(n).duration(), 1e-6);
        }
        var uneven = regular(true);
        assertSame(uneven, SharedSubdivisionGrid.apply(uneven));
    }

    private static List<ScoreNoteEvent> pairedRun(int columns) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int col = 0; col < columns; col++) for (int hand = 0; hand < 2; hand++) {
            if (col == 3 && hand == 1) continue;
            float x = (col + .5f + hand * .04f) / columns;
            int depth = col == 3 ? 0 : col == columns - 2 ? 1 : 2;
            int dots = col == 5 && hand == 0 ? 1 : 0;
            notes.add(new ScoreNoteEvent(0, x, col % 7, hand, 2, hand == 0 ? .3f : .7f,
                    false, dots, depth, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, depth == 0 ? 1 : 0)
                    .withStemDirection(hand == 0 ? 1 : -1));
        }
        return notes;
    }

    @Test public void opposingRunsKeepTimeAcrossOneMissingAttack() {
        for (int columns : new int[]{8, 12, 16}) {
            var notes = pairedRun(columns);
            var map = new java.util.IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            SharedSubdivisionGrid.alignedSixteenths(notes, map);
            assertEquals(notes.size(), map.size());
            for (var n : notes) {
                assertEquals((int) (n.positionInMeasure() * columns) * .25, map.get(n).onset(), .0001);
                assertEquals(.25, map.get(n).duration(), .0001);
            }
            map.clear();
            notes.add(0, notes.get(0));
            SharedSubdivisionGrid.alignedSixteenths(notes, map);
            assertTrue(map.isEmpty());
            notes = pairedRun(columns);
            notes.set(0, notes.get(0).withStemDirection(-1));
            SharedSubdivisionGrid.alignedSixteenths(notes, map);
            assertTrue(map.isEmpty());
        }
    }

    @Test public void sharedTurnPreservesOtherVoicesAndRequiresBothMirrors() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 12; i++) {
            float x = (i + .5f) / 12;
            if (i == 0) notes.add(attack(0, x, 0, 9, 1).withBeamDotsAndStem(0, 0, 1, 1));
            int d = Math.abs(i - 9);
            notes.add(attack(0, x, 0, d, 1).withBeamDotsAndStem(d == 0 ? 0 : 2, 0, 1, d == 0 ? 1 : 0));
            if (d != 0) notes.add(attack(0, x, 1, 7 - d, -1).withBeamDotsAndStem(2, 0, -1, 0));
        }
        var slots = new java.util.IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        SharedSubdivisionGrid.alignedSixteenths(notes, slots);
        assertEquals(1, slots.size());
        var turn = slots.get(notes.get(notes.size() - 5));
        assertEquals(2.25, turn.onset(), 0);
        assertEquals(.25, turn.duration(), 0);
        slots.clear();
        notes.set(notes.size() - 1, attack(0, 11.5f / 12, 1, 4, -1).withBeamDotsAndStem(2, 0, -1, 0));
        SharedSubdivisionGrid.alignedSixteenths(notes, slots);
        assertTrue(slots.isEmpty());
    }
    private static ScorePageInterpretation splitPulse(float offset, boolean repeated) {
        var bars = List.of(new MeasureRegion(0, 1, 0, .5f), new MeasureRegion(0, 1, .5f, 1));
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 12; i++) {
            float x = (i + .5f) / 12;
            notes.add(attack(0, x, 0, 1, -1).withTupletRatio(3, 2));
            notes.add(attack(1, x, 0, 1, -1));
            notes.add(attack(1, x, 0, repeated ? 3 : 3 + i % 3, -1));
        }
        notes.add(attack(1, 3.5f / 12, 0, 9, 1));
        notes.add(attack(1, (3.5f + offset) / 12, 0, 8, 1));
        return new ScorePageInterpretation(bars, notes, 0, List.of(), List.of(),
                List.of(new ScoreMeterChange(0, 4, 4)), List.of());
    }

    @Test public void offGridUpperPairKeepsStraightTimeOverARepeatedTriplet() {
        var fixed = SharedSubdivisionGrid.apply(splitPulse(1.7f, true));
        var times = new java.util.IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        SharedSubdivisionGrid.place(fixed, times);
        for (var n : fixed.notes()) {
            if (n.measureIndex() != 1) continue;
            if (n.stemDirection() > 0) {
                assertEquals(1, n.tupletDivisor());
                assertEquals(.5, times.get(n).duration(), 1e-6);
                assertEquals(n.staffStep() == 9 ? 1 : 1.5, times.get(n).onset(), 1e-6);
            } else {
                assertEquals(3, n.tupletDivisor());
                assertEquals(1d / 3, times.get(n).duration(), 1e-6);
            }
        }
        for (var input : List.of(splitPulse(2, true), splitPulse(1.7f, false)))
            for (var n : SharedSubdivisionGrid.apply(input).notes()) assertEquals(3, n.tupletDivisor());
    }
}
