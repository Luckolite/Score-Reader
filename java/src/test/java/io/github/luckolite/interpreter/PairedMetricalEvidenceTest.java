// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class PairedMetricalEvidenceTest {
    @Test public void independentSustainedClockAndLiteralTripletChordsResolveOmittedMeter() {
        var score = page(2, true);
        var result = PairedMetricalEvidence.apply(score, 0, 1200, 300);
        assertEquals(List.of(new ScoreMeterChange(0, 2, 4)), result.meterChanges());
        assertEquals(score.notes().size(), result.notes().size());
        assertEquals(36, result.notes().stream().filter(n -> n.tupletDivisor() == 3
                && n.tupletNormalNotes() == 2).count());
        assertTrue(result.beamSource().groups().stream().allMatch(
                g -> g.tupletMark() == ScoreBeamSource.TupletMark.UNNUMBERED));
    }

    @Test public void aStraightCompoundClockDoesNotCreateTriplets() {
        var score = page(3, true);
        var result = PairedMetricalEvidence.apply(score, 0, 1200, 300);
        assertSame(score, result);
        assertEquals(new ScoreMeterChange(0, 3, 4), WrittenMeterLaneEvidence.croppedMeter(
                score.measures(), score.notes(), 1200, 300));
        assertEquals(score.notes(), result.notes());
        assertEquals(score.beamSource(), result.beamSource());
    }

    @Test public void conflictingExplicitMeterAndLaterPageAreRetained() {
        var score = page(2, true);
        var explicit = score.withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4)));
        assertSame(explicit, PairedMetricalEvidence.apply(explicit, 0, 1200, 300));
        assertSame(score, PairedMetricalEvidence.apply(score, 1, 1200, 300));
    }

    @Test public void noIndependentClockMeansNoTripletConversion() {
        var score = page(0, false);
        var result = PairedMetricalEvidence.apply(score, 0, 1200, 300);
        assertFalse(result.notes().stream().anyMatch(n -> n.tupletDivisor() == 3));
        assertTrue(result.beamSource().groups().stream().allMatch(g -> g.tupletMark() == null));
    }

    @Test public void repeatedClosedStaffCanResolveIncompleteOppositeVoices() {
        var measures = page(2, true).measures();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int bar = 0; bar < 2; bar++) {
            for (int beat = 0; beat < 3; beat++) {
                notes.add(new ScoreNoteEvent(bar, .1f + beat * .3f, 2, 1, 2, .65f, false, 0, 0,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(-1));
            }
        }
        var score = new ScorePageInterpretation(measures, List.copyOf(notes));
        assertEquals(List.of(new ScoreMeterChange(0, 3, 4)),
                PairedMetricalEvidence.apply(score, 0, 1200, 300).meterChanges());
        notes.add(new ScoreNoteEvent(2, .1f, 2, 1, 2, .65f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 4));
        var conflict = new ScorePageInterpretation(measures, notes);
        assertSame(conflict, PairedMetricalEvidence.apply(conflict, 0, 1200, 300));
    }

    @Test public void pairedDottedHalvesPrecedePrintedMeterChange() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 6; i++) {
            notes.add(new ScoreNoteEvent(0, .08f + i * .15f, i, 0, 2, .3f, false, 0, 1,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(-1));
        }
        var later = new ScoreMeterChange(1, 4, 4);
        for (int staff = 0; staff < 2; staff++) {
            notes.add(new ScoreNoteEvent(0, .08f, 4, staff, 2, .3f + staff * .35f, false, 1, 0,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2).withStemDirection(1));
            var score = new ScorePageInterpretation(page(2, true).measures(), List.copyOf(notes))
                    .withMeterChanges(List.of(later));
            var result = PairedMetricalEvidence.apply(score, 0, 1200, 300);
            if (staff == 0) assertSame(score, result);
            else assertEquals(List.of(new ScoreMeterChange(0, 3, 4), later), result.meterChanges());
        }
    }

    private static ScorePageInterpretation page(int sustained, boolean opposite) {
        var measures = List.of(new MeasureRegion(.01f,.31f,.1f,.9f),
                new MeasureRegion(.32f,.64f,.1f,.9f),new MeasureRegion(.65f,.99f,.1f,.9f));
        var notes = new ArrayList<ScoreNoteEvent>();
        var groups = new ArrayList<ScoreBeamSource.Group>();
        for (int bar = 0; bar < measures.size(); bar++) {
            for (int group = 0; group < 2; group++) {
                var columns = new ArrayList<ScoreBeamSource.Column>();
                for (int i = 0; i < 3; i++) {
                    float x = .09f + .155f * (3 * group + i);
                    var owners = new ArrayList<ScoreBeamSource.Anchor>();
                    for (int pitch : new int[]{4, 6}) {
                        owners.add(new ScoreBeamSource.Anchor(0, notes.size()));
                        notes.add(new ScoreNoteEvent(bar, x, pitch, 0, 2,.3f, false,0,1,
                                ScoreNoteEvent.ACCIDENTAL_FROM_KEY,0).withStemDirection(1));
                    }
                    columns.add(new ScoreBeamSource.Column(owners));
                }
                groups.add(new ScoreBeamSource.Group("beam-" + bar + "-" + group, columns, List.of(1,1),List.of()));
            }
            if (opposite) {
                var bass = new ScoreNoteEvent(bar,.09f,2,1,2,.65f,false,0,0,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY,0).withStemDirection(-1);
                if (sustained == 3) bass = bass.withBeamDotsAndStem(0, 1, -1, 2);
                else bass = bass.withBeamDotsAndStem(0, 0, -1, sustained);
                notes.add(bass);
            }
        }
        return new ScorePageInterpretation(measures, notes)
                .withBeamSource(ScoreBeamSource.capture(0, notes.size(), groups,List.of()));
    }

    @Test public void repeatedChordSequenceToleratesMinorityBeamButNeedsBothHands() {
        var score = sequences(false, true, true);
        var resolved = PairedMetricalEvidence.apply(score, 0, 1600, 400);
        assertEquals(List.of(new ScoreMeterChange(0, 3, 4)), resolved.meterChanges());
        assertEquals(score.notes(), resolved.notes());
        var missing = sequences(false, false, true);
        assertSame(missing, PairedMetricalEvidence.apply(missing, 0, 1600, 400));
        var explicit = score.withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4)));
        assertSame(explicit, PairedMetricalEvidence.apply(explicit, 0, 1600, 400));
    }

    @Test public void compoundSequenceNeedsOneCompleteReadingAndAlignedAttacks() {
        var score = sequences(true, true, true);
        assertEquals(List.of(new ScoreMeterChange(0, 12, 8)),
                PairedMetricalEvidence.apply(score, 0, 1600, 400).meterChanges());
        for (var control : List.of(sequences(true, true, false), sequences(true, false, true)))
            assertSame(control, PairedMetricalEvidence.apply(control, 0, 1600, 400));
    }

    private static ScorePageInterpretation sequences(boolean compound, boolean paired, boolean complete) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int bar = 0; bar < 2; bar++) {
            int tick = 0;
            for (int duration : compound ? new int[]{6, 6, 6, 6} : new int[]{4, 2, 2, 4}) {
                float x = .07f + .92f * tick / (compound ? 24 : 12);
                if (compound) {
                    int dots = tick == 6 && (bar == 1 || !complete) ? 0 : 1;
                    notes.add(new ScoreNoteEvent(bar, x, 2, 1, 2, .65f, false, dots, 0,
                            ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(-1));
                    if (paired) for (int slot = 0; slot < 3; slot++)
                        notes.add(new ScoreNoteEvent(bar, x + slot * .075f, 4, 0, 2, .3f, false, 0, 1,
                                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1));
                } else {
                    for (int staff = 0; staff < (paired ? 2 : 1); staff++) for (int pitch = 0; pitch < 3; pitch++) {
                        int beams = duration == 2 || pitch == 0 ? 1 : 0;
                        notes.add(new ScoreNoteEvent(bar, x, 2 * pitch, staff, 2, .3f + staff * .35f, false,
                                0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0)
                                .withStemDirection(staff == 0 ? 1 : -1));
                    }
                }
                tick += duration;
            }
        }
        return new ScorePageInterpretation(page(2, true).measures().subList(0, 2), notes);
    }
    @Test public void pairedChordRestsPoolDurationsWithoutChangingPrintedMeters() {
        var notes = new ArrayList<ScoreNoteEvent>();
        var rests = new ArrayList<ScoreRestEvent>();
        for (int bar = 0; bar < 2; bar++) {
            for (int hand = 0; hand < 2; hand++) for (int step = 0; step < 4; step++) {
                float x = .08f + .14f * (step == 0 ? 0 : step + 1);
                for (int pitch = 0; pitch < 2; pitch++) {
                    int beams = bar == 1 && step == 0 && pitch == 0 ? 2 : 1;
                    notes.add(new ScoreNoteEvent(bar, x, 2 * pitch, hand, 2, .3f + hand * .35f,
                            false, 0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0));
                }
            }
            rests.add(new ScoreRestEvent(bar, .22f, .3f, .05f, 0, 2, .5));
            rests.add(new ScoreRestEvent(bar, .85f, .3f, .05f, 0, 2, .5));
        }
        var score = new ScorePageInterpretation(page(2, true).measures(), notes).withRests(rests);
        var resolved = PairedMetricalEvidence.apply(score, 0, 1200, 300);
        assertEquals(List.of(new ScoreMeterChange(0, 3, 4)), resolved.meterChanges());
        var clock = GrandStaffPulseClock.resolve(resolved);
        assertEquals(notes.size(), clock.size());
        assertEquals(.5, clock.get(notes.get(16)).duration(), 0);
        assertEquals(1, clock.get(notes.get(26)).onset(), 0);
        var printed = score.withMeterChanges(List.of(new ScoreMeterChange(0,4,4)));
        assertSame(printed, PairedMetricalEvidence.apply(printed, 0, 1200, 300));
        assertEquals(0, RestClosedPulses.resolve(score.withRests(rests.subList(0,3)), null));
    }

    @Test public void alignedShortChordsNeedBothInterveningRestsAndAClosingRest() {
        for (int beats : new int[]{3, 4}) {
            var notes = new ArrayList<ScoreNoteEvent>();
            var rests = new ArrayList<ScoreRestEvent>();
            for (int i = 0; i < beats; i++) for (int h = 0; h < 2; h++) {
                for (int pitch : new int[]{0, 2}) {
                    notes.add(new ScoreNoteEvent(0, (i + .2f) / beats, pitch, h, 2, .3f + h * .4f,
                            false, 0, h == 0 && pitch == 0 ? 2 : 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0));
                }
                rests.add(new ScoreRestEvent(0, (i + .7f) / beats, .3f + h * .4f, .05f, h, 2, .5));
            }
            var map = new java.util.IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            rests.remove(rests.size() - 1);
            RestClosedPulses.separatedChords(notes, rests, beats, map);
            assertEquals(notes.size(), map.size());
            assertEquals(beats - 1, map.get(notes.get(notes.size() - 1)).onset(), 0);
            map.clear();
            rests.remove(1);
            RestClosedPulses.separatedChords(notes, rests, beats, map);
            assertEquals(0, map.size());
        }
    }

    private static ScorePageInterpretation dividedHalves(int slow, boolean sameStem) {
        var bars = new ArrayList<MeasureRegion>();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int m = 0; m < 2; m++) {
            bars.add(new MeasureRegion(.03f + .47f * m, .48f + .47f * m, .1f, .9f));
            notes.add(new ScoreNoteEvent(m, .08f, -2, slow, 2, .28f + slow * .4f, false, 0, 0,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2).withStemDirection(sameStem ? 1 : -1));
            for (int i = 0; i < 8; i++) {
                float x = .08f + .12f * i;
                notes.add(new ScoreNoteEvent(m, x, i, 1 - slow, 2, .3f + (1 - slow) * .4f,
                        false, 0, m == 0 && i == 2 ? 1 : 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0)
                        .withStemDirection(-1));
                if (i % 2 == 0) notes.add(new ScoreNoteEvent(m, x, i, slow, 2, .28f + slow * .4f,
                        false, 0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1));
            }
        }
        return new ScorePageInterpretation(bars, notes);
    }

    @Test public void opposedHalfAndNestedSubdivisionsCloseAnUnmarkedDupleBar() {
        for (int slow = 0; slow < 2; slow++) {
            var s = dividedHalves(slow, false);
            assertEquals(List.of(new ScoreMeterChange(0, 2, 4)),
                    PairedMetricalEvidence.apply(s, 0, 1600, 410).meterChanges());
            var same = dividedHalves(slow, true);
            assertSame(same, PairedMetricalEvidence.apply(same, 0, 1600, 410));
            var marked = s.withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)));
            assertSame(marked, PairedMetricalEvidence.apply(marked, 0, 1600, 410));
        }
    }
}
