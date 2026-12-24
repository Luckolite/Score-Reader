// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class RecurringPianoPulseTest {
    private final Map<Integer, List<ScoreNoteEvent>> rows = new HashMap<>();
    private final Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> slots = new IdentityHashMap<>();

    private ScoreNoteEvent attack(int bar, int column, int count, int hand, int beams, int step) {
        float x = (column + .5f) / count;
        var n = new ScoreNoteEvent(bar, x, step, hand, 2, hand == 0 ? .3f : .7f, false, 0,
                beams, 0, beams == 0 ? 1 : 0, 1, 0, 0, hand == 0 ? 30 : 18, false,
                0, false, 0, 0, 1, 1, ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
        rows.computeIfAbsent(bar, k -> new ArrayList<>()).add(n);
        return n;
    }

    @Test public void usesBothStaffsToRecoverThreeAttacksPerBeat() {
        for (int b = 0; b < 2; b++)
            for (int i = 0; i < 9; i++) attack(b, i, 9, i % 3 == 0 ? 1 : 0, 1, i);
        RecurringPianoPulse.place(rows, Map.of(), slots, true);
        assertTrue(slots.isEmpty());
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertEquals(18, slots.size());
        assertEquals(new GrandStaffPulseClock.Placement(2, .5, 3), slots.get(rows.get(0).get(6)));
        assertEquals(new GrandStaffPulseClock.Placement(8.0 / 3, 1.0 / 3, 3), slots.get(rows.get(1).get(8)));
    }

    @Test public void quarterChordCanPrecedeOrFollowTwoTripletGroups() {
        for (int b = 0; b < 2; b++) {
            int chord = b == 0 ? 0 : 6;
            for (int i = 0; i < 7; i++) attack(b, i, 7, 0, i == chord ? 0 : 1, i);
            attack(b, chord, 7, 0, 0, 9);
            attack(b, 0, 7, 1, 0, 1);
            attack(b, b == 0 ? 4 : 6, 7, 1, 0, 5);
        }
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertEquals(1, slots.get(rows.get(0).get(1)).onset(), 0);
        assertEquals(2, slots.get(rows.get(1).get(6)).onset(), 0);
        assertEquals(1, slots.get(rows.get(1).get(6)).duration(), 0);
    }

    private void accompaniment(int bar, int count, boolean complete) {
        if (complete) attack(bar, 0, count, 1, 0, -1);
        for (int i = 1; i < count; i++)
            for (int step : new int[]{3, 6}) attack(bar, i, count, 1, count == 3 ? 0 : 1, step);
        if (count == 3) attack(bar, 0, count, 0, 0, 6);
    }

    @Test public void missingBassDoesNotCreateANoteOrShiftAnsweringChords() {
        accompaniment(0, 4, true);
        accompaniment(1, 4, false);
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertEquals(6, slots.size());
        assertEquals(new GrandStaffPulseClock.Placement(.5, .5, 2), slots.get(rows.get(1).get(0)));
        assertEquals(6, rows.get(1).size());
    }

    @Test public void waltzNeedsRecurrenceAndNoConflictingBassRest() {
        accompaniment(0, 3, true);
        accompaniment(1, 3, true);
        RecurringPianoPulse.place(rows, Map.of(1, List.of(new ScoreRestEvent(1, .5f, .7f, .1f, 1, 2, .5))), slots, false);
        assertTrue(slots.isEmpty());
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertEquals(10, slots.size());
        assertEquals(new GrandStaffPulseClock.Placement(2, 1, 3), slots.get(rows.get(1).get(3)));
    }

    @Test public void repeatedSixteenthsRetainPriorPlacements() {
        for (int b = 0; b < 2; b++)
            for (int i = 0; i < 8; i++) attack(b, i, 8, 1, i % 4 == 1 ? 1 : 2, i % 2);
        var existing = new GrandStaffPulseClock.Placement(0, .5, 2);
        slots.put(rows.get(0).get(0), existing);
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertSame(existing, slots.get(rows.get(0).get(0)));
        assertEquals(new GrandStaffPulseClock.Placement(1.75, .25, 2), slots.get(rows.get(1).get(7)));
    }

    private void dyad(int bar, int x, int beams, int step) {
        for (int offset : new int[]{0, 4}) attack(bar, x, 100, 0, beams, step + offset);
    }

    private void octave(int bar, int x) {
        attack(bar, x, 100, 1, 0, 0);
        attack(bar, x, 100, 1, 0, 7);
    }

    private void dotted(int bar) {
        dyad(bar, 12, 0, 2);
        dyad(bar, 42, 1, 2);
        for (int i = 2; i <= 3; i++) {
            var row = rows.get(bar);
            row.set(i, row.get(i).withBeamDotsAndStem(1, 1, -1));
        }
        dyad(bar, 65, 2, 2);
        dyad(bar, 80, 0, 0);
        octave(bar, 12);
        attack(bar, 35, 100, 1, 0, 10);
        var half = attack(bar, 42, 100, 1, 0, 8);
        rows.get(bar).set(11, half.withBeamAndStem(0, -1, 2));
        attack(bar, 80, 100, 1, 0, 13);
    }

    @Test public void pairedDottedAndRestLedDyadsKeepIndependentSustains() {
        dotted(0);
        for (int i = 0; i < 5; i++) dyad(1, 22 + i * 16, i == 4 ? 2 : 1, i % 2);
        octave(1, 6);
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertTrue(slots.isEmpty());
        var rest = new ScoreRestEvent(1, .065f, .3f, .1f, 0, 2, .5);
        RecurringPianoPulse.place(rows, Map.of(1, List.of(rest)), slots, false);
        assertEquals(new GrandStaffPulseClock.Placement(1.75, .25, 3), slots.get(rows.get(0).get(4)));
        assertEquals(new GrandStaffPulseClock.Placement(1, 2, 3), slots.get(rows.get(0).get(11)));
        assertEquals(new GrandStaffPulseClock.Placement(2.5, .5, 3), slots.get(rows.get(1).get(9)));
    }

    @Test public void isolatedOrInterruptedDottedFigureStaysUntouched() {
        dotted(0);
        dotted(2);
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertTrue(slots.isEmpty());
        dotted(1);
        rows.get(1).remove(3);
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertTrue(slots.isEmpty());
    }

    private void answer(int bar) {
        dyad(bar, 8, 2, 2);
        attack(bar, 18, 100, 0, 2, 1);
        dyad(bar, 30, 0, 1);
        attack(bar, 80, 100, 0, 1, 1);
        for (int i = 0; i < 7; i++) attack(bar, 30 + i * 10, 100, 1, 2, i - bar);
    }

    @Test public void recurringTripletUsesBothQuarterChordAnchors() {
        answer(0);
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertTrue(slots.isEmpty());
        answer(4);
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertEquals(14, slots.size());
        assertEquals(new GrandStaffPulseClock.Placement(.5, 1.0 / 6, 2), slots.get(rows.get(0).get(6)));
        assertEquals(new GrandStaffPulseClock.Placement(1.75, .25, 2), slots.get(rows.get(4).get(12)));
    }

    @Test public void crowdedEndingOnlyUsesSevenCorroboratedAttacks() {
        for (int i = 0; i < 8; i++) attack(0, 12 + i * 12, 100, 1, 2, 7 - i);
        for (int i = 0; i < 7; i++) attack(0, 12 + i * 12, 100, 0, i >= 5 ? 1 : 2, i);
        attack(0, 90, 100, 0, 1, 2);
        attack(0, 96, 100, 0, 2, 7);
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertEquals(7, slots.size());
        assertEquals(new GrandStaffPulseClock.Placement(1.5, .25, 2), slots.get(rows.get(0).get(14)));
        assertFalse(slots.containsKey(rows.get(0).get(15)));
        slots.clear();
        rows.get(0).remove(3);
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertTrue(slots.isEmpty());
    }

    @Test public void repeatedOffbeatsKeepGraceNotesOutsideThePrincipalClock() {
        for (int bar : new int[]{0, 2}) {
            for (int i = 0; i < 8; i++) attack(bar, i, 8, i % 2, i == 7 ? 1 : 0, 3);
        }
        var grace = rows.get(2).get(3).withArticulations(NoteOrnament.GRACE);
        rows.get(2).add(grace);
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertFalse(slots.containsKey(grace));
        for (int bar : new int[]{0, 2}) {
            for (int i = 0; i < 8; i++)
                assertEquals(new GrandStaffPulseClock.Placement(i * .5, i == 7 ? .5 : 1, 4),
                        slots.get(rows.get(bar).get(i)));
        }
    }

    @Test public void isolatedAlternationCannotSupplyAnOpeningRest() {
        for (int i = 0; i < 8; i++) attack(0, i, 8, i % 2, i == 7 ? 1 : 0, 3);
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertTrue(slots.isEmpty());
    }

    @Test public void quarterAnchorsKeepSplitRepeatedChordsOnEighthPulses() {
        for (int i = 0; i < 8; i++) {
            for (int step : new int[]{1, 3, 5}) attack(0, i, 8, 0, 1, step + i / 2);
            if (i % 2 == 0) attack(0, i, 8, 1, 0, 2);
        }
        var row = rows.get(0);
        var split = new ScoreNoteEvent(0, .842f, 9, 0, 2, .3f, false, 0, 1,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1);
        row.add(split);
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertEquals(25, slots.size());
        assertEquals(3, slots.get(split).onset(), .0001);
        assertEquals(.5, slots.get(split).duration(), .0001);
        slots.clear();
        RecurringPianoPulse.place(rows, Map.of(0, List.of(new ScoreRestEvent(0, .4f, .3f, .1f, 0, 2, 1))),
                slots, false);
        assertTrue(slots.isEmpty());
        row.removeIf(n -> n.staffIndex() == 1 && n.positionInMeasure() > .8);
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertTrue(slots.isEmpty());
    }

    @Test public void repeatedMirrorsAnchorDamagedTerminalBeam() {
        var rests = new ArrayList<ScoreRestEvent>();
        var notes = new ArrayList<ScoreNoteEvent>();
        rows.put(0, notes);
        for (int beat = 0; beat < 3; beat++) {
            float x = (beat + .08f) / 3;
            rests.add(new ScoreRestEvent(0, x + 1f / 6, .7f, .1f, 1, 2, .5));
            for (int step : new int[]{0, 7})
                notes.add(new ScoreNoteEvent(0, x, step, 1, 2, .7f, false, 0, 1,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1));
            for (int i = 0; i < 5; i++) for (int step : new int[]{1, 3}) {
                boolean damaged = i == 4 && beat == 2;
                var n = new ScoreNoteEvent(0, x + (i + 1) / 18f, step + Math.min(i, 4 - i), 0, 2, .3f,
                        false, 0, damaged ? 1 : 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(-1);
                notes.add(damaged ? n : n.withTupletRatio(3, 2));
            }
        }
        RecurringPianoPulse.place(rows, Map.of(0, rests), slots, false);
        assertEquals(30, slots.size());
        var last = slots.get(notes.get(notes.size() - 1));
        assertEquals(17.0 / 6, last.onset(), .00001);
        assertEquals(1.0 / 6, last.duration(), .00001);
        slots.clear();
        rests.add(0, new ScoreRestEvent(0, .36f, .3f, .1f, 0, 2, .25));
        RecurringPianoPulse.place(rows, Map.of(0, rests), slots, false);
        assertEquals(30, slots.size());
        slots.clear();
        rests.set(0, new ScoreRestEvent(0, .46f, .3f, .1f, 0, 2, .25));
        RecurringPianoPulse.place(rows, Map.of(0, rests), slots, false);
        assertTrue(slots.isEmpty());
        rests.remove(0);
        rests.remove(0);
        RecurringPianoPulse.place(rows, Map.of(0, rests), slots, false);
        assertTrue(slots.isEmpty());
    }

    @Test public void markedTripletsCorroborateAMatchingReply() {
        var row = new ArrayList<ScoreNoteEvent>();
        rows.put(0, row);
        for (int half = 0; half < 2; half++) for (int j = 0; j < 4; j++) {
            float x = .5f * half + (j == 0 ? .05f : .18f + .075f * j);
            for (int step : new int[]{2, 5}) {
                var n = new ScoreNoteEvent(0, x, step, 0, 2, .3f, false, j == 0 ? 1 : 0, 2,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1);
                row.add(half == 1 && j > 0 ? n.withTupletRatio(3, 2) : n);
            }
        }
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertEquals(16, slots.size());
        assertEquals(1.5, slots.get(row.get(0)).duration(), .0001);
        assertEquals(1.5, slots.get(row.get(2)).onset(), .0001);
        assertEquals(1.0 / 6, slots.get(row.get(2)).duration(), .0001);
        assertEquals(23.0 / 6, slots.get(row.get(15)).onset(), .0001);
        slots.clear();
        // One quarter head between two dotted members of a common stem.
        var middle = row.get(0).withStaffStep(3).withBeamDotsAndStem(0, 0, 1, 1);
        row.add(1, middle);
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertEquals(17, slots.size());
        assertEquals(1.5, slots.get(middle).duration(), .0001);
        slots.clear();
        row.set(1, middle.withStemDirection(-1));
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertTrue(slots.isEmpty());
        row.set(1, middle.withStaffStep(6));
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertTrue(slots.isEmpty());
        row.remove(1);
        row.set(6, row.get(6).withStaffStep(3));
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertTrue(slots.isEmpty());
    }

    @Test public void literalRestsGroupDisplacedChordMembers() {
        var rests = new ArrayList<ScoreRestEvent>();
        for (int i = 0; i < 4; i++) {
            rests.add(new ScoreRestEvent(0, (i + .2f) / 4, .3f, .1f, 0, 2, .5));
            attack(0, 12 * i + 7, 48, 0, 1, 2);
            attack(0, 12 * i + 8, 48, 0, 1, 6);
        }
        RecurringPianoPulse.place(rows, Map.of(0, rests), slots, false);
        assertEquals(8, slots.size());
        assertEquals(3.5, slots.get(rows.get(0).get(7)).onset(), 0);
        slots.clear();
        rests.remove(1);
        RecurringPianoPulse.place(rows, Map.of(0, rests), slots, false);
        assertTrue(slots.isEmpty());
    }

    @Test public void tiedChordReleaseNeedsIndependentRestAndTies() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int j = 0; j < 3; j++) {
            for (int step = 0; step <= 6; step += 2) {
                float x = (j == 0 ? .1f : j == 1 ? .42f : .8f) + .006f * step;
                var n = new ScoreNoteEvent(0, x, step, 1, 2, .7f, j == 2 && step >= 2, 0,
                        j == 2 ? 1 : 0, 2, j == 0 ? 1 : j == 1 ? step == 0 ? 4 : 2 : 0);
                notes.add(j == 2 ? n.withFollowingRest(.5f) : n);
            }
        }
        rows.put(0, notes);
        var rests = Map.of(0, List.of(new ScoreRestEvent(0, .94f, .7f, .1f, 1, 2, .5)));
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertTrue(slots.isEmpty());
        RecurringPianoPulse.place(rows, rests, slots, false);
        assertEquals(12, slots.size());
        assertEquals(1, slots.get(notes.get(4)).onset(), 0);
        assertEquals(2, slots.get(notes.get(4)).duration(), 0);
        assertEquals(3, slots.get(notes.get(8)).onset(), 0);
        slots.clear();
        notes.set(9, notes.get(9).withoutIncomingTie());
        notes.set(10, notes.get(10).withoutIncomingTie());
        RecurringPianoPulse.place(rows, rests, slots, false);
        assertTrue(slots.isEmpty());
    }

    private void answer(int m, boolean clean) {
        var row = new ArrayList<ScoreNoteEvent>();
        for (int step : new int[]{-2, 5})
            row.add(new ScoreNoteEvent(m, .1f, step, 1, 2, .7f, false, 0, 0,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(-1));
        for (int step : new int[]{1, 3}) {
            row.add(new ScoreNoteEvent(m, .45f, step, 1, 2, .68f, false, 0, 1,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1));
            row.add(new ScoreNoteEvent(m, .8f, step, 1, 2, .68f, false, 0, clean ? 0 : 1,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, clean ? 1 : 0).withStemDirection(1));
        }
        row.add(new ScoreNoteEvent(m, .63f, -1, 1, 2, .73f, false, 0, 1,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1));
        rows.put(m, row);
    }

    @Test public void anAnswerNeedsACompleteIndependentCopy() {
        answer(0, false);
        answer(1, false);
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertTrue(slots.isEmpty());
        answer(0, true);
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertEquals(14, slots.size());
        var close = slots.get(rows.get(1).get(3));
        assertEquals(2, close.onset(), 0);
        assertEquals(1, close.duration(), 0);
        slots.clear();
        rows.get(1).remove(3);
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertTrue(slots.isEmpty());
    }

    @Test public void bassCanSustainThroughAnAscendingSubdivision() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 10; i++) {
            int step = i == 0 ? -4 : 6 + ((i - 1) % 3) * 2;
            int beams = i == 0 ? 0 : i < 4 ? 3 : i >= 8 ? 1 : 0;
            float x = i == 0 ? .08f : i < 4 ? .14f + i * .08f : i < 7 ? .47f : .75f;
            notes.add(new ScoreNoteEvent(0, x, step, 1, 2, .7f, false, 0, beams,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0)
                    .withStemDirection(i == 0 || i == 4 || i == 7 ? -1 : 1));
        }
        rows.put(0, notes);
        var rests = Map.of(0, List.of(new ScoreRestEvent(0, .08f, .7f, .1f, 1, 2, .5)));
        RecurringPianoPulse.place(rows, rests, slots, false);
        assertEquals(10, slots.size());
        assertEquals(new GrandStaffPulseClock.Placement(.625, .125, 3), slots.get(notes.get(1)));
        assertEquals(new GrandStaffPulseClock.Placement(2, 1, 3), slots.get(notes.get(7)));
        assertEquals(new GrandStaffPulseClock.Placement(2, .5, 3), slots.get(notes.get(8)));
        slots.clear();
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertTrue(slots.isEmpty());
        notes.set(7, notes.get(7).withStemDirection(1));
        RecurringPianoPulse.place(rows, rests, slots, false);
        assertTrue(slots.isEmpty());
    }
}
