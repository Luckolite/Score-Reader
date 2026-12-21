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
