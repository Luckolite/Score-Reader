// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class GrandStaffPulseClockTest {
    private static ScoreNoteEvent n(float x, int staff, int stem, int beams, int dots) {
        return new ScoreNoteEvent(0, x, stem + 3, staff, 2, staff == 0 ? .3f : .7f, false, dots,
                beams, 0, beams == 0 ? 1 : 0, 1, 0, 0, staff == 0 ? 30 : 18, false,
                0, false, 0, 0, 1, stem, ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }

    private static ScoreNoteEvent half(float x, int staff, int step) {
        return new ScoreNoteEvent(0, x, step, staff, 2, staff == 0 ? .3f : .7f, false, 0,
                0, 0, 2, 1, 0, 0, staff == 0 ? 30 : 18, false,
                0, false, 0, 0, 1, staff == 0 ? 1 : -1, ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }

    @Test public void staggeredSecondsStayOnTheHalfNotePulse() {
        var row = List.of(half(.18f, 0, 2), half(.17f, 1, 3), half(.55f, 1, 7),
                half(.64f, 1, 8), half(.65f, 0, 2));
        var clock = GrandStaffPulseClock.resolve(score(row, 4, 4));
        for (int i = 0; i < row.size(); i++) assertEquals(i < 2 ? 0 : 2, clock.get(row.get(i)).onset(), 0);
        assertTrue(GrandStaffPulseClock.resolve(score(row, 3, 4)).isEmpty());
        assertTrue(GrandStaffPulseClock.resolve(score(row, 4, 4, rest(2))).isEmpty());
        var extra = new ArrayList<>(row);
        extra.add(half(.42f, 1, 4));
        assertTrue(GrandStaffPulseClock.resolve(score(extra, 4, 4)).isEmpty());
    }

    @Test public void independentQuarterAnchorsSurviveFalseFlagsAndHeaderSpace() {
        var row = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 4; i++) {
            float x = .26f + .19f * i;
            row.add(n(x, 0, 1, 0, 0));
            row.add(n(x, 1, -1, 0, 0));
            row.add(n(x + .004f, 1, -1, 0, 0));
            if (i > 0) {
                row.add(n(x, 1, 1, i, 0));
                row.add(n(x + .006f, 1, 1, i, 0));
            }
        }
        var bar = score(row, 2, 2);
        try (var session = ScoreNoteTiming.beginTimingSession(bar)) {
            assertEquals(0, ScoreNoteTiming.beatInMeasure(row.get(0), row, 4), 0);
            var last = row.get(row.size() - 1);
            assertEquals(3, ScoreNoteTiming.beatInMeasure(last, row, 4), 0);
            assertEquals(1, ScoreNoteTiming.resolvedWrittenDurationBeats(last, row, 4), 0);
        }
        assertTrue(GrandStaffPulseClock.resolve(score(row, 3, 4)).isEmpty());
        assertTrue(GrandStaffPulseClock.resolve(score(row, 4, 4, rest(2))).isEmpty());
        row.add(n(.37f, 1, 1, 1, 0));
        assertTrue(GrandStaffPulseClock.resolve(score(row, 4, 4)).isEmpty());
    }

    private static List<ScoreNoteEvent> notes(int pulses) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < pulses; i++) {
            float start = (i + .15f) / pulses;
            notes.add(n(start, 0, 1, 1, i == 0 ? 0 : 1));
            notes.add(n(start, 1, -1, 0, 0));
            notes.add(n((i + .55f) / pulses, 0, 1, i == 0 ? 1 : 2, 0));
            notes.add(n((i + .78f) / pulses, 0, 1, 1, 0));
            notes.add(n((i + .78f) / pulses, 1, -1, 1, 0));
        }
        return notes;
    }

    private static ScoreRestEvent rest(int pulses) {
        return new ScoreRestEvent(0, .35f / pulses, .35f, .12f, 0, 2, .25);
    }

    private static ScorePageInterpretation score(List<ScoreNoteEvent> notes, int num, int den,
            ScoreRestEvent... rests) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .9f, .1f, .9f)),
                notes, 1, List.of(), List.of(), List.of(new ScoreMeterChange(0, num, den)), List.of(rests));
    }

    @Test public void printedRestAndBassAnchorTheClockForMultipleCompoundMeters() {
        for (int pulses = 2; pulses <= 4; pulses++) {
            var notes = notes(pulses);
            var score = score(notes, pulses * 3, 8, rest(pulses));
            float span = pulses * 1.5f;
            var clock = GrandStaffPulseClock.resolve(score);
            assertEquals(notes.size(), clock.size());
            try (var session = ScoreNoteTiming.beginTimingSession(score)) {
                double[] starts = {0, 0, .75, 1, 1};
                for (int i = 0; i < notes.size(); i++) {
                    var note = notes.get(i);
                    assertEquals(i / 5 * 1.5 + starts[i % 5],
                            ScoreNoteTiming.beatInMeasure(note, notes, span), 1e-6);
                }
                assertEquals(.25, ScoreNoteTiming.resolvedWrittenDurationBeats(notes.get(2), notes, span), 0);
                try (var nested = ScoreNoteTiming.beginTimingSession()) {
                    assertEquals(.75, ScoreNoteTiming.beatInMeasure(notes.get(2), notes, span), 0);
                }
            }
        }
    }

    @Test public void rejectMissingAndConflictingEvidence() {
        var row = notes(2);
        assertTrue(GrandStaffPulseClock.resolve(score(row, 3, 4, rest(2))).isEmpty());
        assertTrue(GrandStaffPulseClock.resolve(score(row, 6, 8)).isEmpty());
        assertTrue(GrandStaffPulseClock.resolve(score(row, 6, 8, rest(2), rest(2))).isEmpty());
        row.remove(1);
        assertTrue(GrandStaffPulseClock.resolve(score(row, 6, 8, rest(2))).isEmpty());
    }

    @Test public void repairSameShaftOnlyAndPreserveIndependentSustain() {
        var row = notes(2);
        var shortHead = n(.075f, 1, -1, 2, 0);
        row.add(shortHead);
        row.add(n(.575f, 1, -1, 0, 1));
        row.set(6, n(.575f, 1, 1, 0, 0));
        row.set(9, n(.89f, 1, 1, 1, 0));
        var clock = GrandStaffPulseClock.resolve(score(row, 6, 8, rest(2)));
        assertFalse(clock.isEmpty());
        assertEquals(1, clock.get(shortHead).duration(), 0);
        assertEquals(1.5, clock.get(row.get(11)).duration(), 0);
        row.set(10, n(.075f, 1, 1, 2, 0));
        assertTrue(GrandStaffPulseClock.resolve(score(row, 6, 8, rest(2))).isEmpty());
    }
}
