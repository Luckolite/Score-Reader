// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class AlignedTupletPulsesTest {
    @Test public void opposedNumberedBeamsKeepDistinctAttacksOverASustain() {
        var notes = new ArrayList<ScoreNoteEvent>();
        var groups = new ArrayList<ScoreBeamSource.Group>();
        for (int length : List.of(6, 3)) {
            var columns = new ArrayList<ScoreBeamSource.Column>();
            for (int j = 0; j < length; j++) {
                int id = notes.size();
                columns.add(new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(1, id))));
                notes.add(new ScoreNoteEvent(0, .05f + id * .05f, 8 - id, 0, 2,
                        .2f + id * .01f, false, 0, 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0)
                        .withStemDirection(length == 6 ? -1 : 1));
            }
            groups.add(new ScoreBeamSource.Group("run" + length, columns,
                    java.util.Collections.nCopies(length - 1, 3), List.of()));
        }
        notes.add(new ScoreNoteEvent(0, .05f, 3, 1, 2, .7f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 4));
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .05f, .95f)), notes)
                .withBeamSource(ScoreBeamSource.capture(1, notes.size(), groups, List.of()));
        var six = new PlayingTechniqueDetector.Word("6", .16f, .32f, .19f, .36f);
        var three = new PlayingTechniqueDetector.Word("3", .39f, .13f, .41f, .17f);
        assertSame(score, AlignedTupletPulses.numberedRun(score, List.of(six)));
        var below = new PlayingTechniqueDetector.Word("3", .39f, .32f, .41f, .36f);
        assertSame(score, AlignedTupletPulses.numberedRun(score, List.of(six, below)));
        var empty = score.withBeamSource(ScoreBeamSource.empty(notes.size()));
        assertSame(empty, AlignedTupletPulses.numberedRun(empty, List.of(six, three)));
        var result = AlignedTupletPulses.numberedRun(score, List.of(six, three));
        var clock = AlignedTupletPulses.placements(result);
        assertEquals(9, clock.size());
        for (int j = 0; j < 9; j++) {
            var n = result.notes().get(j);
            assertEquals(j < 6 ? 6 : 3, n.tupletDivisor());
            assertEquals(j / 6., clock.get(n).onset(), 1e-6);
            assertEquals(1 / 6., clock.get(n).duration(), 1e-6);
        }
        assertEquals(notes.get(9), result.notes().get(9));
    }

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

    @Test public void mixedTripletRunsNeedBothAnIndependentClockAndPrintedTriplets() {
        var score = mixed(true, true);
        var result = AlignedTupletPulses.reconcile(score, 0, null);
        var placements = AlignedTupletPulses.placements(result);
        assertEquals(10, placements.size());
        assertEquals(9, result.notes().stream().filter(n -> n.tupletDivisor() == 3).count());
        for (var n : result.notes()) {
            if (n.staffIndex() != 0) continue;
            assertEquals(n.beamCount() == 1 ? .5 : 1.0 / 6, placements.get(n).duration(), .000001);
        }
        for (var ambiguous : List.of(mixed(false, true), mixed(true, false)))
            assertSame(ambiguous, AlignedTupletPulses.reconcile(ambiguous, 0, null));
    }

    private static ScorePageInterpretation mixed(boolean aligned, boolean printedTriplet) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int tick = 0; tick < 4; tick++) {
            float x = .09f + tick * .23f;
            notes.add(new ScoreNoteEvent(0, !aligned && tick == 1 ? x + .08f : x, 2, 1, 2, .65f,
                    false, 0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1));
            int count = tick == 2 ? 1 : 3;
            for (int j = 0; j < count; j++) {
                var n = new ScoreNoteEvent(0, x + j * .07f, j, 0, 2, .3f, false, 0,
                        count == 1 ? 1 : 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(-1);
                notes.add(tick == 3 && printedTriplet ? n.withTupletRatio(3, 2) : n);
            }
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .95f, .1f, .9f)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)));
    }

    @Test public void finalTripletChordNeedsEarlierRatiosAndEveryOppositeBeat() {
        var page = repeatedThirds(6, 3);
        var result = AlignedTupletPulses.reconcile(page, 0, null);
        var placements = AlignedTupletPulses.placements(result);
        assertEquals(18, placements.size());
        for (var note : result.notes()) if (note.staffIndex() == 1) {
            assertEquals(3, note.tupletDivisor());
            assertEquals(1.0 / 3, placements.get(note).duration(), .000001);
        }
        for (var control : List.of(repeatedThirds(3, 3), repeatedThirds(6, 2)))
            assertSame(control, AlignedTupletPulses.reconcile(control, 0, null));
    }

    private static ScorePageInterpretation repeatedThirds(int marked, int anchors) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int slot = 0; slot < 9; slot++) {
            float x = .08f + slot * .105f;
            if (slot % 3 == 0 && slot / 3 < anchors)
                notes.add(new ScoreNoteEvent(0, x, 4, 0, 2, .3f, false, 0, 1, 0, 0));
            for (int step : new int[]{1, 4}) {
                var n = new ScoreNoteEvent(0, x, step, 1, 2, .65f, false, 0, 1, 0, 0).withStemDirection(-1);
                notes.add(slot < marked ? n.withTupletRatio(3, 2) : n);
            }
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .95f, .1f, .9f)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)));
    }

    @Test public void alternatingPairsNeedARegularOpposingSubdivision() {
        var page = pairs(false, true);
        var result = AlignedTupletPulses.reconcile(page, 0, null);
        var timings = AlignedTupletPulses.placements(result);
        assertEquals(20, timings.size());
        for (var n : result.notes()) {
            assertEquals(3, n.tupletDivisor());
            assertEquals(n.beamCount() == 1 ? 1.0 / 3 : 1.0 / 6, timings.get(n).duration(), .000001);
            assertEquals(Math.round((n.positionInMeasure() - .06) / .08) / 6.0, timings.get(n).onset(), .00001);
        }
        for (var control : List.of(pairs(true, true), pairs(false, false)))
            assertSame(control, AlignedTupletPulses.reconcile(control, 0, null));
    }

    private static ScorePageInterpretation pairs(boolean straight, boolean metered) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int tick = 0; tick < 12; tick++) {
            float x = .06f + .08f * tick;
            if (tick % 3 != 1)
                notes.add(new ScoreNoteEvent(0, x, 3, 0, 2, .3f, false, 0, tick % 3 == 0 ? 1 : 2,
                        0, 0).withStemDirection(1));
            if (!straight || tick < 8)
                notes.add(new ScoreNoteEvent(0, straight ? .06f + .12f * tick : x, 2, 1, 2, .65f,
                        false, 0, 2, 0, 0).withStemDirection(-1));
        }
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .95f, .1f, .9f)), notes);
        return metered ? page.withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4))) : page;
    }
}
