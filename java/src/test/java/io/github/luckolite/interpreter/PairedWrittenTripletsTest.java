// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.Test;

public class PairedWrittenTripletsTest {
    @Test public void twoClosedBarsWithQuarterAnchorsEstablishUnnumberedTriplets() {
        var score = PairedWrittenTriplets.apply(page(3, true, false), null);
        assertEquals(24, score.notes().stream().filter(n -> n.tupletDivisor() == 3).count());
        assertEquals(3, score.rests().size());
        for (var rest : score.rests()) assertEquals(1.0 / 3, rest.durationBeats(), 1e-8);
        var placements = PairedWrittenTriplets.onsets(score);
        assertEquals(score.notes().size(), placements.size());
        try (var session = ScoreNoteTiming.beginTimingSession(score)) {
            for (var note : score.notes()) {
                assertEquals(placements.get(note), ScoreNoteTiming.beatInMeasure(note, score.notes(), 3), 1e-8);
                assertEquals(note.staffIndex() == 0 ? 1 : 1.0 / 3,
                        ScoreNoteTiming.resolvedWrittenDurationBeats(note, score.notes(), 3), 1e-8);
            }
        }
    }

    @Test public void compoundOrCommonMeterVetoesTheSameGeometry() {
        var common = page(4, true, false);
        assertSame(common, PairedWrittenTriplets.apply(common, null));
        var compound = common.withMeterChanges(List.of(new ScoreMeterChange(0, 9, 8)));
        assertSame(compound, PairedWrittenTriplets.apply(compound, null));
    }

    @Test public void missingBeamProofOrQuarterAnchorPreventsRepeatedEvidence() {
        var isolated = page(3, false, false);
        assertSame(isolated, PairedWrittenTriplets.apply(isolated, null));
        var shifted = page(3, true, true);
        assertSame(shifted, PairedWrittenTriplets.apply(shifted, null));
    }

    @Test public void neighboringClosedPulsesCorroborateAnEighthRelayBetweenStaves() {
        var input = page(3, true, false, true);
        var score = PairedWrittenTriplets.apply(input, null);
        var placements = PairedWrittenTriplets.onsets(score);
        assertEquals(9, score.notes().stream().filter(n -> n.measureIndex() == 1 && n.tupletDivisor() == 3).count());
        assertEquals(score.notes().size(), placements.size());
        var unproved = page(3, false, false, true);
        assertSame(unproved, PairedWrittenTriplets.apply(unproved, null));
    }

    private static ScorePageInterpretation page(int meter, boolean allGroups, boolean shifted) {
        return page(meter, allGroups, shifted, false);
    }

    private static ScorePageInterpretation page(int meter, boolean allGroups, boolean shifted, boolean relay) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var rests = new ArrayList<ScoreRestEvent>();
        var groups = new ArrayList<ScoreBeamSource.Group>();
        var origins = new ArrayList<Optional<ScoreBeamSource.Anchor>>();
        for (int bar = 0; bar < 3; bar++) {
            for (int beat = 0; beat < 3; beat++) {
                float x = .1f + beat * .3f;
                if (!relay || bar != 1 || beat == 0) {
                    var anchor = new ScoreBeamSource.Anchor(0, notes.size());
                    origins.add(Optional.of(anchor));
                    notes.add(note(bar, x + (shifted && bar > 0 && beat == 1 ? .07f : 0),
                            0, 1, 0, relay && bar == 1 ? 2 : 1));
                }
                int first = bar == 0 ? 1 : 0;
                if (first == 1) rests.add(new ScoreRestEvent(bar, x, .6f, .02f, 1, 2, .5));
                var columns = new ArrayList<ScoreBeamSource.Column>();
                var bridges = new ArrayList<Integer>();
                for (int slot = first; slot < 3; slot++) {
                    var printed = new ScoreBeamSource.Anchor(0, notes.size());
                    origins.add(Optional.of(printed));
                    notes.add(note(bar, x + slot * .1f, relay && bar == 1 && beat == 2 ? 0 : 1,
                            beat % 2 == 0 ? 1 : -1, 1, 0));
                    columns.add(new ScoreBeamSource.Column(List.of(printed)));
                    if (columns.size() > 1) bridges.add(1);
                }
                if (allGroups || bar == 0 || beat != 1)
                    groups.add(new ScoreBeamSource.Group("beam:" + bar + ":" + beat, columns, bridges, List.of()));
            }
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(.05f, .30f, .1f, .8f),
                new MeasureRegion(.31f, .62f, .1f, .8f), new MeasureRegion(.63f, .96f, .1f, .8f)), notes)
                .withRests(rests).withMeterChanges(List.of(new ScoreMeterChange(0, meter, 4)))
                .withBeamSource(new ScoreBeamSource(groups, List.of(), origins));
    }

    private static ScoreNoteEvent note(int bar, float x, int staff, int stem, int beams, int duration) {
        return new ScoreNoteEvent(bar, x, staff == 0 ? 2 : 5, staff, 2, staff == 0 ? .3f : .6f,
                false, 0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, duration).withStemDirection(stem);
    }
}
