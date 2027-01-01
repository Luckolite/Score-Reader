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
    private static ScoreNoteEvent attack(int bar, float x, int staff, int beams) {
        int stem = staff == 0 ? 1 : -1;
        return new ScoreNoteEvent(bar, x, stem + 3, staff, 2, staff == 0 ? .3f : .7f, false, 0,
                beams, 0, beams == 0 ? 1 : 0, 1, 0, 0, staff == 0 ? 30 : 18, false,
                0, false, 0, 0, 1, stem, ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }

    private static ScorePageInterpretation bars(boolean triples, int... beats) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var bars = new ArrayList<MeasureRegion>();
        var groups = new ArrayList<ScoreBeamSource.Group>();
        var rests = new ArrayList<ScoreRestEvent>();
        for (int m = 0; m < beats.length; m++) {
            bars.add(new MeasureRegion(.05f + .3f * m, .33f + .3f * m, .1f, .9f));
            for (int b = 0; b < beats[m]; b++) {
                var columns = new ArrayList<ScoreBeamSource.Column>();
                int divisions = triples ? 3 : 2;
                for (int i = 0; i < divisions; i++) {
                    float x = (b + (i + .5f) / divisions) / beats[m];
                    if (triples && b == 0 && i == 0) {
                        rests.add(new ScoreRestEvent(m, x, .3f, .1f, 0, 2, .5));
                        continue;
                    }
                    columns.add(new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, notes.size()))));
                    notes.add(attack(m, x, 0, 1));
                    if (!triples) notes.add(attack(m, x, 0, 1));
                }
                if (columns.size() == 3)
                    groups.add(new ScoreBeamSource.Group("g" + m + "-" + b, columns, List.of(1, 1), List.of()));
                notes.add(attack(m, (b + .2f) / beats[m], 1, 0));
            }
        }
        return new ScorePageInterpretation(bars, notes, 0, List.of(), List.of(), List.of(), rests)
                .withBeamSource(ScoreBeamSource.capture(0, notes.size(), groups, List.of()));
    }


    private static ScoreNoteEvent heldPart(float x, int step, int dots, int length) {
        return new ScoreNoteEvent(0, x, step, 1, 2, .8f - step * .01f, false, dots, 0, 2, length)
                .withStemDirection(1);
    }

    @Test public void aRestFramedRunNeedsACompleteHoldAndASeparateRelease() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (float x : new float[]{.20f, .30f, .40f})
            notes.add(new ScoreNoteEvent(0, x, 4, 0, 2, .3f, false, 0, 2).withStemDirection(1));
        notes.add(heldPart(.10f, 0, 0, 2));
        notes.add(heldPart(.10f, 4, 0, 2));
        notes.add(heldPart(.80f, 2, 0, 1));
        notes.add(heldPart(.80f, 6, 0, 1));
        var rests = List.of(new ScoreRestEvent(0, .10f, .3f, .06f, 0, 2, .25),
                new ScoreRestEvent(0, .55f, .3f, .02f, 0, 2, 2));
        var plan = new java.util.IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        GrandStaffPulseClock.alignedRestColumns(notes, rests, 3, plan);
        assertEquals(notes.size(), plan.size());
        assertEquals(.25, plan.get(notes.get(0)).onset(), 0);
        assertEquals(2, plan.get(notes.get(6)).onset(), 0);
        plan.clear();
        var offset = new ScoreRestEvent(0, .081f, .3f, .06f, 0, 2, .25);
        GrandStaffPulseClock.alignedRestColumns(notes, List.of(offset, rests.get(1)), 3, plan);
        assertEquals(notes.size(), plan.size());
        plan.clear();
        var wide = new ScoreRestEvent(0, .079f, .3f, .06f, 0, 2, .25);
        GrandStaffPulseClock.alignedRestColumns(notes, List.of(wide, rests.get(1)), 3, plan);
        assertTrue(plan.isEmpty());
        plan.clear();
        GrandStaffPulseClock.alignedRestColumns(notes, rests, 4, plan);
        assertTrue(plan.isEmpty());
        var moved = new ArrayList<>(notes);
        for (int i = 5; i < 7; i++) moved.set(i, moved.get(i).withPositionInMeasure(.46f));
        GrandStaffPulseClock.alignedRestColumns(moved, rests, 3, plan);
        assertTrue(plan.isEmpty());
        notes.remove(6);
        GrandStaffPulseClock.alignedRestColumns(notes, rests, 3, plan);
        assertTrue(plan.isEmpty());
    }

    @Test public void repeatedAgreementCountsChordMembersOnce() {
        for (int beats : new int[] {2, 3}) {
            var score = bars(false, beats, beats);
            var fixed = GrandStaffPulseClock.reconcile(score, 0, new ScoreMeterChange(0, 4, 4));
            assertEquals(List.of(new ScoreMeterChange(0, beats, 4)), fixed.meterChanges());
            assertEquals(score.notes(), fixed.notes());
            assertEquals(fixed, GrandStaffPulseClock.reconcile(score, 0, null));
        }
    }

    @Test public void repeatedPulseDoesNotOverrideFullPageClock() {
        var score = bars(false, 2, 2);
        var page = new ScorePageInterpretation(List.of(
                new MeasureRegion(.1f, .8f, .1f, .4f),
                new MeasureRegion(.1f, .8f, .5f, .9f)),
                score.notes(), 0, List.of(), List.of(), List.of(), score.rests());
        assertTrue(page == GrandStaffPulseClock.reconcile(page, 0, null));
    }

    @Test public void contextAndConflictingFullBarsWin() {
        var score = bars(false, 2, 2);
        var explicit = new ScoreMeterChange(0, 6, 8);
        assertTrue(score == GrandStaffPulseClock.reconcile(score, 1, null));
        assertTrue(score == GrandStaffPulseClock.reconcile(score, 0, explicit));
        var printed = score.withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4)));
        assertTrue(printed == GrandStaffPulseClock.reconcile(printed, 0, null));
        var mixed = bars(false, 2, 2, 4);
        assertTrue(mixed == GrandStaffPulseClock.reconcile(mixed, 0, null));
    }

    @Test public void repeatedThreeWaySubdivisionKeepsRestsAndBeamOwners() {
        var score = bars(true, 4, 4);
        var fixed = GrandStaffPulseClock.reconcile(score, 0, null);
        assertEquals(score.beamSource(), fixed.beamSource());
        for (var n : fixed.notes()) assertEquals(n.staffIndex() == 0 ? 3 : 1, n.tupletDivisor());
        for (var r : fixed.rests()) assertEquals(1.0 / 3, r.durationBeats(), 1e-6);
        assertTrue(fixed == GrandStaffPulseClock.reconcile(fixed, 0, null));
        var plain = score.withBeamSource(ScoreBeamSource.empty(score.notes().size()));
        assertTrue(plain == GrandStaffPulseClock.reconcile(plain, 0, null));
        var unanchored = bars(true, 4, 4).withMeterChanges(List.of(new ScoreMeterChange(0, 12, 8)));
        assertTrue(unanchored == GrandStaffPulseClock.reconcile(unanchored, 0, null));
    }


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

    private static ScorePageInterpretation ostinato(int heldStaff, int divisions, int stem, boolean aligned) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var bars = new ArrayList<MeasureRegion>();
        for (int m = 0; m < 4; m++) {
            bars.add(new MeasureRegion(.05f + m * .22f, .25f + m * .22f, .1f, .9f));
            for (int i = 0; i < divisions; i++) {
                float x = (i + .5f) / divisions;
                var n = attack(m, x, heldStaff, 1);
                notes.add(i == 0 ? n.withBeamDotsAndStem(0, divisions == 3 ? 1 : 0, stem, divisions == 3 ? 1 : 2)
                        : n.withBeamAndStem(1, -1));
                notes.add(attack(m, x + (aligned ? 0 : .10f), 1 - heldStaff, 1));
            }
        }
        return new ScorePageInterpretation(bars, notes, 0, List.of(), List.of(), List.of(), List.of());
    }

    @Test public void overlappingVoicesUseTheHeldSpanInEitherHand() {
        for (int hand : new int[] {0, 1}) for (int divisions : new int[] {3, 4}) {
            var score = ostinato(hand, divisions, 1, true);
            var fixed = GrandStaffPulseClock.reconcile(score, 0, null);
            assertEquals(List.of(divisions == 3 ? new ScoreMeterChange(0, 3, 8)
                    : new ScoreMeterChange(0, 2, 4)), fixed.meterChanges());
            var clock = GrandStaffPulseClock.resolve(fixed);
            for (int i = 0; i < divisions; i++) {
                var placement = clock.get(fixed.notes().get(2 * i));
                assertEquals(i * .5, placement.onset(), 0);
                assertEquals(i == 0 ? divisions * .5 : .5, placement.duration(), 0);
            }
        }
    }

    @Test public void aLongNoteAloneDoesNotEstablishPolyphonyOrMeter() {
        for (var score : List.of(ostinato(1, 3, -1, true), ostinato(0, 4, 1, false)))
            assertTrue(score == GrandStaffPulseClock.reconcile(score, 0, null));
    }

    @Test public void displacedHeldChordAllowsRestsOnlyOnTheOtherStaff() {
        var chord = attack(0, .10f, 0, 0).withBeamDotsAndStem(0, 1, 1, 2);
        var second = attack(0, .13f, 0, 0).withBeamDotsAndStem(0, 1, 1, 2);
        var notes = List.of(chord, second, attack(0, .43f, 0, 0).withStemDirection(-1),
                attack(0, .76f, 0, 0).withStemDirection(-1), attack(0, .1f, 1, 0));
        var other = new ScoreRestEvent(0, .45f, .7f, .1f, 1, 2, 1);
        var same = new ScoreRestEvent(0, .45f, .3f, .1f, 0, 2, 1);
        var clock = GrandStaffPulseClock.resolve(score(notes, 3, 4, other));
        assertEquals(4, clock.size());
        assertEquals(0, clock.get(second).onset(), 0);
        assertEquals(2, clock.get(notes.get(3)).onset(), 0);
        assertTrue(GrandStaffPulseClock.resolve(score(notes, 3, 4, same)).isEmpty());
    }


    private static ScorePageInterpretation overlapping(boolean displaced, boolean conflict) {
        var notes = new ArrayList<ScoreNoteEvent>();
        float[] positions = {.24f, .36f, .60f, .66f, .72f, .78f, .84f};
        int[] beams = {1, 0, 2, 2, 2, 2, 1};
        for (int i = 0; i < positions.length; i++) {
            var n = attack(0, displaced && i == 3 ? .62f : positions[i], 0, beams[i]);
            if (i == 0) n = n.withLeadingRest(.5f);
            if (i == 4 && conflict) n = n.withLeadingRest(.25f);
            notes.add(n);
        }
        notes.add(attack(0, .48f, 0, 1).withStemDirection(-1));
        return score(notes, 7, 8, new ScoreRestEvent(0, .1f, .3f, .1f, 0, 2, .5));
    }

    @Test public void sustainedVoiceDoesNotMoveWhenTheOtherVoiceEnters() {
        var score = overlapping(false, false);
        var clock = GrandStaffPulseClock.resolve(score);
        assertEquals(7, clock.size());
        assertEquals(.5, clock.get(score.notes().get(0)).onset(), 0);
        assertEquals(1, clock.get(score.notes().get(1)).duration(), 0);
        assertEquals(2, clock.get(score.notes().get(2)).onset(), 0);
        assertEquals(3, clock.get(score.notes().get(6)).onset(), 0);
        assertFalse(clock.containsKey(score.notes().get(7)));
    }

    @Test public void inconsistentSpacingAndInteriorRestsPreventVoiceReassignment() {
        assertTrue(GrandStaffPulseClock.resolve(overlapping(true, false)).isEmpty());
        assertTrue(GrandStaffPulseClock.resolve(overlapping(false, true)).isEmpty());
    }

    @Test public void completeEighthVoiceConfirmsTheOpposingQuarterPulse() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int k = 0; k < 6; k++) {
            float x = .08f + k * .16f;
            notes.add(attack(0, x, 1, 1));
            if (k % 2 == 0) notes.add(attack(0, x, 1, k == 2 ? 1 : 0).withStemDirection(1));
        }
        var score = score(notes, 3, 4);
        var clock = GrandStaffPulseClock.resolve(score);
        var middle = notes.get(4);
        assertEquals(1, clock.get(middle).duration(), 0);
        assertEquals(1, clock.get(middle).onset(), 0);
        assertEquals(.5, clock.get(notes.get(3)).duration(), 0);

        var columns = List.of(1, 4).stream().map(i -> new ScoreBeamSource.Column(
                List.of(new ScoreBeamSource.Anchor(0, i)))).toList();
        var group = new ScoreBeamSource.Group("moving", columns, List.of(1), List.of());
        var printed = score.withBeamSource(ScoreBeamSource.capture(0, notes.size(), List.of(group), List.of()));
        assertFalse(GrandStaffPulseClock.resolve(printed).containsKey(middle));
    }

    private static ScorePageInterpretation repeatedPulses(boolean uneven, boolean split) {
        var bars = new ArrayList<MeasureRegion>();
        var notes = new ArrayList<ScoreNoteEvent>();
        var groups = new ArrayList<ScoreBeamSource.Group>();
        for (int m = 0; m < 3; m++) {
            bars.add(new MeasureRegion(.05f + .3f * m, .33f + .3f * m, .1f, .9f));
            for (int b = 0; b < 3; b++) {
                float x = .12f + .30f * b;
                var bass = attack(m, x, 1, 0);
                notes.add(b == 2 ? bass : bass.withBeamDotsAndStem(0, 1, -1, 1));
                var columns = new ArrayList<ScoreBeamSource.Column>();
                for (int i = 0; i < 3; i++) {
                    columns.add(new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, notes.size()))));
                    notes.add(attack(m, x + .10f * i + (uneven && i == 1 ? .06f : 0), 0, 1));
                }
                groups.add(new ScoreBeamSource.Group("p" + m + b, columns,
                        List.of(1, split ? 3 : 1), List.of()));
            }
        }
        return new ScorePageInterpretation(bars, notes, 0, List.of(), List.of(), List.of(), List.of())
                .withBeamSource(ScoreBeamSource.capture(0, notes.size(), groups, List.of()));
    }

    @Test public void repeatedDottedBeatsSetTheMissingMeterAndCloseTheLastPulse() {
        var page = repeatedPulses(false, false);
        var fixed = GrandStaffPulseClock.reconcile(page, 0, null);
        assertEquals(List.of(new ScoreMeterChange(0, 9, 8)), fixed.meterChanges());
        var clock = GrandStaffPulseClock.resolve(fixed);
        assertEquals(36, clock.size());
        assertEquals(1.5, clock.get(fixed.notes().get(8)).duration(), 0);
        assertEquals(4, clock.get(fixed.notes().get(11)).onset(), 0);
        assertTrue(page == GrandStaffPulseClock.reconcile(page, 1, null));
        var printed = page.withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4)));
        assertEquals(printed.meterChanges(), GrandStaffPulseClock.reconcile(printed, 0, null).meterChanges());
    }

    @Test public void unevenSpacingAndSecondaryBeamsDoNotSupplyMissingDurations() {
        var page = repeatedPulses(true, false);
        assertTrue(GrandStaffPulseClock.reconcile(page, 0, null).meterChanges().isEmpty());
        var split = repeatedPulses(false, true);
        assertTrue(GrandStaffPulseClock.reconcile(split, 0, null).meterChanges().isEmpty());
        var divided = split.withMeterChanges(List.of(new ScoreMeterChange(0, 9, 8)));
        assertFalse(GrandStaffPulseClock.resolve(divided).containsKey(divided.notes().get(8)));
    }


    @Test public void mixedValuesOnOneStaffShareTheSameQuarterPulse() {
        var notes = new ArrayList<ScoreNoteEvent>();
        var bars = new ArrayList<MeasureRegion>();
        for (int m = 0; m < 3; m++) {
            bars.add(new MeasureRegion(.05f + .3f * m, .33f + .3f * m, .1f, .9f));
            for (int i = 0; i < 6; i++) {
                float x = .08f + .16f * i;
                notes.add(attack(m, x, m % 2, 1));
                if (i % 2 == 0) notes.add(attack(m, x, m % 2, 0));
            }
        }
        var page = new ScorePageInterpretation(bars, notes, 0, List.of(), List.of(), List.of(), List.of());
        assertEquals(List.of(new ScoreMeterChange(0, 3, 4)),
                GrandStaffPulseClock.reconcile(page, 0, null).meterChanges());
    }

    @Test public void alignedEighthsNeedOpenHeadsInBothHands() {
        var page = closingHalf(true);
        var placed = GrandStaffPulseClock.resolve(page);
        assertEquals(12, placed.size());
        for (var n : page.notes()) {
            var p = placed.get(n);
            assertEquals(Math.round((n.positionInMeasure() - .08) / .17) * .5, p.onset(), .00001);
            assertEquals(n.positionInMeasure() > .7 ? 2 : n.staffIndex() == 1 && n.stemDirection() > 0
                    ? 1 : .5, p.duration(), .00001);
        }
        assertTrue(GrandStaffPulseClock.resolve(closingHalf(false)).isEmpty());
    }

    private static ScorePageInterpretation closingHalf(boolean both) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int slot = 0; slot < 4; slot++) {
            float x = .08f + slot * .17f;
            notes.add(attack(0, x, 0, 1));
            notes.add(attack(0, x, 1, slot == 2 ? 2 : 1));
            if (slot % 2 == 0)
                notes.add(new ScoreNoteEvent(0, x, 6, 1, 2, .6f, false, 0, 1, 0, 0).withStemDirection(1));
        }
        for (int hand = 0; hand < 2; hand++)
            notes.add(new ScoreNoteEvent(0, .76f, 3, hand, 2, hand == 0 ? .3f : .7f, false, 0,
                    0, 0, both || hand == 0 ? 2 : 1));
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .95f, .1f, .9f)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4)));
    }

    @Test public void alternatingHandsShareEverySixteenthEvenAcrossBeams() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int slot = 0; slot < 8; slot++)
            notes.add(attack(0, .07f + slot * .12f, slot % 2, 2).withCrossStaffBeam());
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .95f, .1f, .9f)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)));
        var rests = List.of(new ScoreRestEvent(0, .07f, .7f, .04f, 1, 2),
                new ScoreRestEvent(0, .43f, .3f, .04f, 0, 2));
        var placed = GrandStaffPulseClock.resolve(page.withRests(rests));
        for (int slot = 0; slot < 8; slot++)
            assertEquals(slot * .25, placed.get(notes.get(slot)).onset(), .00001);
        assertTrue(GrandStaffPulseClock.resolve(page.withRests(rests.subList(0, 1))).isEmpty());
    }

    @Test public void isolatedOverlongOpeningCandidateRequiresCompleteRestAndRun() {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(new ScoreNoteEvent(0, .13f, 0, 0, 2, .3f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 4).withLeadingRest(1));
        for (int slot = 1; slot < 8; slot++)
            notes.add(attack(0, .07f + slot * .12f, 0, 2));
        var rest = new ScoreRestEvent(0, .07f, .3f, .04f, 0, 2, 1);
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .95f, .1f, .9f)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)))
                .withRests(List.of(rest, ScoreRestEvent.fullMeasure(0, .5f, .7f, .04f, 1, 2)));
        var result = GrandStaffPulseClock.reconcile(page, 0, null);
        assertEquals(7, result.notes().size());
        assertEquals(.25, result.notes().get(0).leadingRestBeats(), .00001);
        assertEquals(.25, result.rests().get(0).durationBeats(), .00001);
        assertTrue(result.rests().get(1).isFullMeasure());
        assertEquals(8, GrandStaffPulseClock.reconcile(page.withRests(List.of(rest)), 0, null).notes().size());
        assertEquals(8, GrandStaffPulseClock.reconcile(page.withMeterChanges(
                List.of(new ScoreMeterChange(0, 4, 4))), 0, null).notes().size());
    }

    @Test public void repeatedOffbeatFiguresNeedIndependentPulseAndRestEvidence() {
        for (int pulses = 2; pulses <= 4; pulses++) {
            for (int count : new int[]{2, 5}) {
                var notes = new ArrayList<ScoreNoteEvent>();
                var rests = new ArrayList<ScoreRestEvent>();
                double unit = 1.5 / (count + 1);
                for (int beat = 0; beat < pulses; beat++) {
                    float start = (.12f + beat) / pulses;
                    notes.add(new ScoreNoteEvent(0, start, 2, 0, 2, .3f, false, 1, 0,
                            ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(1));
                    if (beat < 2) rests.add(new ScoreRestEvent(0, start, .7f, .05f, 1, 2, unit));
                    for (int slot = 1; slot <= count; slot++) {
                        float x = start + .82f * slot / ((count + 1) * pulses);
                        notes.add(attack(0, x, 1, count == 2 ? 1 : slot == 2 ? 0 : 2));
                    }
                }
                var page = score(notes, pulses * 3, 8, rests.toArray(ScoreRestEvent[]::new));
                var clock = GrandStaffPulseClock.resolve(page);
                assertEquals(notes.size(), clock.size());
                for (int i = 0; i < notes.size(); i++) {
                    var slot = clock.get(notes.get(i));
                    assertEquals(i * unit, slot.onset(), .000001);
                    assertEquals(i % (count + 1) == 0 ? 1.5 : unit, slot.duration(), .000001);
                }
                if (count == 5) {
                    assertTrue(GrandStaffPulseClock.resolve(page.withRests(List.of(rests.get(0)))).isEmpty());
                    var moved = new ScoreRestEvent(0, rests.get(1).positionInMeasure() + .4f / pulses,
                            .7f, .05f, 1, 2, unit);
                    assertTrue(GrandStaffPulseClock.resolve(page.withRests(List.of(rests.get(0), moved))).isEmpty());
                }
            }
        }
    }

    private static ScoreNoteEvent nestedNote(int staff, float x, int stem, int dots, int beams, int step) {
        return new ScoreNoteEvent(0, x, step, staff, 2, staff == 0 ? .3f : .7f, false, dots,
                beams, 0, beams == 0 ? 1 : 0, 1, 0, 0, 30, false, 0, false, 0, 0, 1, stem,
                ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }

    private static ScorePageInterpretation nestedPage(double rest, int peerDots, int stem) {
        var notes = List.of(nestedNote(0, .08f, 1, peerDots, 0, 4),
                nestedNote(1, .08f, 1, 1, 0, 5),
                nestedNote(1, .33f, stem, 0, 1, 2), nestedNote(1, .33f, stem, 0, 1, 0),
                nestedNote(1, .57f, stem, 0, 1, 3),
                nestedNote(1, .81f, 1, 0, 1, 6), nestedNote(0, .81f, 1, 0, 1, 7));
        List<ScoreRestEvent> rests = rest == 0 ? List.of()
                : List.of(new ScoreRestEvent(0, .08f, .7f, .02f, 1, 2, rest));
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .9f, .1f, .9f)),
                notes, 0, List.of(), List.of(), List.of(new ScoreMeterChange(0, 2, 4)), rests);
    }

    @Test public void doubledSustainPreservesTheRestLedInnerVoice() {
        var score = nestedPage(.5, 1, -1);
        var notes = score.notes();
        try (var session = ScoreNoteTiming.beginTimingSession(score)) {
            double[] onsets = {0, 0, .5, .5, 1, 1.5, 1.5};
            for (int i = 1; i <= 5; i++) {
                assertEquals(onsets[i], ScoreNoteTiming.beatInMeasure(notes.get(i), notes, 2), 1e-6);
                assertEquals(i == 1 ? 1.5 : .5,
                        ScoreNoteTiming.resolvedWrittenDurationBeats(notes.get(i), notes, 2), 1e-6);
            }
        }
    }

    @Test public void nestedAttacksRequireIndependentEvidence() {
        for (var score : List.of(nestedPage(0, 1, -1), nestedPage(.25, 1, -1),
                nestedPage(.5, 0, -1), nestedPage(.5, 1, 1))) {
            var placements = GrandStaffPulseClock.resolve(score);
            for (var note : score.notes()) if (note.staffIndex() == 1)
                assertFalse(placements.containsKey(note));
        }
    }

    @Test public void anIndependentRestCanAnchorTheInnerEntrance() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (var n : nestedPage(.5, 1, -1).notes())
            notes.add(new ScoreNoteEvent(0, n.positionInMeasure(), n.staffStep(), n.staffIndex(), 3,
                    n.pageY(), false, n.augmentationDots(), n.beamCount(), 0, n.unbeamedDurationBeats(),
                    1, 0, 0, 30, false, 0, false, 0, 0, 1, n.stemDirection(),
                    ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL));
        notes.add(new ScoreNoteEvent(0, .08f, 0, 2, 3, .85f, false, 0, 1, 0, 0,
                1, .5f, 0, 18, false, 0, false, 0, 0, 1, 1,
                ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL));
        for (double length : new double[]{.5, .25}) {
            var score = new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .9f, .1f, .9f)),
                    notes, 0, List.of(), List.of(), List.of(new ScoreMeterChange(0, 2, 4)),
                    List.of(new ScoreRestEvent(0, .33f, .85f, .02f, 2, 3, length)));
            var plan = GrandStaffPulseClock.resolve(score);
            assertEquals(length == .5, plan.containsKey(notes.get(1)));
            if (length == .5) assertEquals(.5, plan.get(notes.get(2)).onset(), 0);
        }
    }

    @Test public void literalPeerRestAnchorsDelayedLineOverWhole() {
        var hold = attack(0, .11f, 0, 0).withBeamAndStem(0, 0, 4);
        var notes = List.of(hold, attack(0,.26f,0,1), attack(0,.31f,1,0).withLeadingRest(1), attack(0,.36f,0,1),
                attack(0,.54f,0,0), attack(0,.59f,1,0), attack(0,.78f,0,1),
                attack(0,.80f,1,0), attack(0,.90f,0,1));
        var rest = new ScoreRestEvent(0,.12f,.7f,.1f,1,2,1);
        var clock = GrandStaffPulseClock.resolve(score(notes, 2, 2, rest));
        double[] starts = {0,1,1,1.5,2,2,3,3,3.5};
        try (var session = ScoreNoteTiming.beginTimingSession(score(notes, 2, 2, rest))) {
            for (int i = 0; i < notes.size(); i++) {
                assertEquals(starts[i], clock.get(notes.get(i)).onset(), .0001);
                assertEquals(starts[i], ScoreNoteTiming.beatInMeasure(notes.get(i), notes, 4), .0001);
            }
        }
        assertFalse(GrandStaffPulseClock.resolve(score(notes, 2, 2)).containsKey(hold));
        assertFalse(GrandStaffPulseClock.resolve(score(notes.subList(0,8), 2, 2, rest)).containsKey(hold));
        var late = new ScoreRestEvent(0,.26f,.7f,.1f,1,2,1);
        assertFalse(GrandStaffPulseClock.resolve(score(notes, 2, 2, late)).containsKey(hold));
    }

    @Test public void compressedPulseStillRequiresAlignedMovingAttacks() {
        var hold = attack(0, .10f, 0, 0).withBeamAndStem(0, 0, 4);
        var rest = new ScoreRestEvent(0, .11f, .7f, .1f, 1, 2, 1);
        for (float middle : new float[]{.44f, .36f}) {
            var notes = List.of(hold, attack(0, .22f, 0, 1), attack(0, .27f, 1, 0).withLeadingRest(1),
                    attack(0, .30f, 0, 1), attack(0, middle, 0, 0), attack(0, .47f, 1, 0),
                    attack(0, .63f, 1, 0), attack(0, .65f, 0, 1), attack(0, .73f, 0, 1));
            var clock = GrandStaffPulseClock.resolve(score(notes, 2, 2, rest));
            if (middle == .44f) assertEquals(1, clock.get(notes.get(1)).onset(), .0001);
            else assertFalse(clock.containsKey(hold));
        }
    }

    private static ScorePageInterpretation restingParts(int count, float anchor, float silence) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var rests = new ArrayList<ScoreRestEvent>();
        for (int staff = 0; staff < count; staff++) {
            for (int i = 0; i < (staff == 0 ? 6 : 2); i++) {
                float x = staff == 0 ? new float[]{.05f, .26f, .43f, .60f, .70f, .81f}[i]
                        : i == 0 ? .05f : anchor;
                int beam = staff == 0 && (i == 0 || i > 2) ? 1 : 0;
                notes.add(new ScoreNoteEvent(0, x, 3, staff, count, .2f + staff * .3f, false, 0,
                        beam, 0, beam > 0 ? 0 : staff == 0 ? 1 : 2, 1,
                        staff > 0 && i == 1 ? silence : 0, 0, 30, false,
                        0, false, 0, 0, 1, staff == 0 ? 1 : -1, ScoreNoteEvent.Kind.PITCHED));
            }
            if (staff == 0) {
                rests.add(new ScoreRestEvent(0, .15f, .2f, .03f, staff, count, .5));
                rests.add(new ScoreRestEvent(0, .92f, .2f, .03f, staff, count, .5));
            } else rests.add(new ScoreRestEvent(0, .81f, .2f + staff * .3f, .05f, staff, count, 1));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes, 0,
                List.of(), List.of(), List.of(new ScoreMeterChange(0, 5, 4)), rests);
    }

    @Test public void printedShortRestsKeepTheirWrittenTimeAgainstLongNotes() {
        for (int count : new int[]{2, 3}) {
            var score = restingParts(count, .43f, 1);
            var plan = GrandStaffPulseClock.resolve(score);
            assertEquals(score.notes().size(), plan.size());
            double[] onset = {0, 1, 2, 3, 3.5, 4};
            for (int i = 0; i < onset.length; i++)
                assertEquals(onset[i], plan.get(score.notes().get(i)).onset(), 0);
            for (int i = 6; i < score.notes().size(); i++)
                assertEquals(i % 2 == 0 ? 0 : 2, plan.get(score.notes().get(i)).onset(), 0);
        }
    }

    @Test public void conflictingColumnsOrRestHintsDoNotForceAClock() {
        for (var score : List.of(restingParts(2, .60f, 1), restingParts(3, .43f, 2)))
            assertFalse(GrandStaffPulseClock.resolve(score).containsKey(score.notes().get(1)));
    }

    @Test public void heldPartNeedsIndependentAgreementFromBothMovingParts() {
        var row = new ArrayList<ScoreNoteEvent>();
        for (int slot = 1; slot <= 7; slot++)
            row.add(new ScoreNoteEvent(0, .10f + .10f * slot, 3, 1, 3, .5f, false, 0, 2).withStemDirection(1));
        for (float pos : new float[]{.10f, .50f})
            row.add(new ScoreNoteEvent(0, pos, 3, 0, 3, .2f, false, 0, 0, 0, 1).withStemDirection(-1));
        var held = new ScoreNoteEvent(0, .119f, 4, 2, 3, .8f, false, 0, 0, 0, 2).withStemDirection(-1);
        row.add(held);
        var rests = List.of(new ScoreRestEvent(0, .11f, .5f, .08f, 1, 3, .25));
        var plan = new java.util.IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        GrandStaffPulseClock.alignedRestColumns(row, rests, 2, plan);
        assertEquals(row.size(), plan.size());
        assertEquals(.25, plan.get(row.get(0)).onset(), 0);
        plan.clear();
        var exchanged = List.of(new ScoreRestEvent(0, .119f, .5f, .08f, 1, 3, .25));
        row.set(9, held.withPositionInMeasure(.11f));
        GrandStaffPulseClock.alignedRestColumns(row, exchanged, 2, plan);
        assertEquals(row.size(), plan.size());
        plan.clear();
        row.set(9, held.withPositionInMeasure(.121f));
        GrandStaffPulseClock.alignedRestColumns(row, rests, 2, plan);
        assertTrue(plan.isEmpty());
        row.set(9, held);
        row.set(8, row.get(8).withPositionInMeasure(.53f));
        GrandStaffPulseClock.alignedRestColumns(row, rests, 2, plan);
        assertTrue(plan.isEmpty());
    }

    @Test public void sharedColumnCannotDriftAcrossThreePartsOrIntoTheNextAttack() {
        var score = restingParts(3, .43f, 1);
        for (boolean drift : new boolean[]{true, false}) {
            var notes = new ArrayList<>(score.notes());
            notes.set(0, notes.get(0).withPositionInMeasure(.100f));
            notes.set(6, notes.get(6).withPositionInMeasure(.117f));
            notes.set(8, notes.get(8).withPositionInMeasure(drift ? .134f : .101f));
            var rests = new ArrayList<>(score.rests());
            if (!drift) rests.set(0, new ScoreRestEvent(0, .130f, .2f, .03f, 0, 3, .5));
            var plan = new java.util.IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            GrandStaffPulseClock.alignedRestColumns(notes, rests, 5, plan);
            assertTrue(plan.isEmpty());
        }
    }

    @Test public void compoundBarPreservesLeadingEighthRestOnAlignedParts() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int staff = 0; staff < 3; staff++) {
            for (int slot = staff == 0 ? 1 : 0; slot < 6; slot += staff == 0 ? 1 : 2) {
                notes.add(new ScoreNoteEvent(0, .12f + .15f * slot, 3, staff, 3, .2f + staff * .3f,
                        false, 0, staff == 0 ? 1 : 0, 0, staff == 0 ? 0 : 1, 1,
                        0, 0, 30, false, 0, false, 0, 0, 1, staff == 0 ? -1 : 1, ScoreNoteEvent.Kind.PITCHED));
            }
        }
        var opening = new ScoreRestEvent(0, .12f, .2f, .03f, 0, 3, .5);
        var plan = GrandStaffPulseClock.resolve(score(notes, 6, 8, opening));
        assertEquals(notes.size(), plan.size());
        for (int i = 0; i < 5; i++) assertEquals((i + 1) * .5, plan.get(notes.get(i)).onset(), 0);
        assertFalse(GrandStaffPulseClock.resolve(score(notes, 7, 8, opening)).containsKey(notes.get(0)));
        assertFalse(GrandStaffPulseClock.resolve(score(notes, 6, 8)).containsKey(notes.get(0)));
    }

    @Test public void alignedPartsRequireSharedAttacksAndAnIndependentTerminalRest() {
        var notes = new ArrayList<ScoreNoteEvent>();
        var rests = new ArrayList<ScoreRestEvent>();
        for (int hand = 0; hand < 3; hand++) {
            for (int i = 0; i < 5; i++) {
                int beam = i < 4 ? 1 : 0;
                notes.add(new ScoreNoteEvent(0, .05f + i * .14f, 3, hand, 3,
                        .2f + .3f * hand, false, 0, beam, 0, beam == 0 ? 1 : 0).withStemDirection(1));
            }
            if (hand != 0) {
                rests.add(new ScoreRestEvent(0, .8f, .2f + .3f * hand, .05f, hand, 3, .5));
                rests.add(new ScoreRestEvent(0, .9f, .2f + .3f * hand, .05f, hand, 3, .5));
            }
        }
        var plan = new java.util.IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        GrandStaffPulseClock.alignedRestColumns(notes, rests, 4, plan);
        assertEquals(notes.size(), plan.size());
        plan.clear();
        GrandStaffPulseClock.alignedRestColumns(notes, rests.subList(0, 2), 4, plan);
        assertTrue(plan.isEmpty());
        var shifted = new ArrayList<>(notes);
        shifted.remove(0);
        var slanted = new ArrayList<>(rests);
        slanted.add(new ScoreRestEvent(0, .028f, .2f, .05f, 0, 3, .5));
        GrandStaffPulseClock.alignedRestColumns(shifted, slanted, 4, plan);
        assertEquals(shifted.size(), plan.size());
        plan.clear();
        slanted.set(slanted.size() - 1, new ScoreRestEvent(0, .022f, .2f, .05f, 0, 3, .5));
        GrandStaffPulseClock.alignedRestColumns(shifted, slanted, 4, plan);
        assertTrue(plan.isEmpty());
        notes.set(3, notes.get(3).withPositionInMeasure(.5f));
        GrandStaffPulseClock.alignedRestColumns(notes, rests, 4, plan);
        assertTrue(plan.isEmpty());
    }
}
