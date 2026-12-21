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
}
