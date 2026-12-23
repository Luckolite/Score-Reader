// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import io.github.luckolite.interpreter.ScoreBeamSource.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.Test;

public class TripletTransferTest {
    private static ScorePageInterpretation score(int hand, int bridge, float pause) {
        var origins = new ArrayList<Optional<Anchor>>();
        var columns = new ArrayList<Column>();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 8; i++) {
            var anchor = new Anchor(0, i);
            origins.add(Optional.of(anchor));
            columns.add(new Column(List.of(anchor)));
            int staff = i < 5 ? hand : 1 - hand;
            notes.add(new ScoreNoteEvent(0, .28f + .09f * i, i, staff, 2, .3f + .4f * staff,
                    false, 0, i >= 1 && i < 5 ? 2 : 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0)
                    .withStemDirection(1).withLeadingRest(i == 0 ? 1 : 0));
        }
        var groups = List.of(new Group("run", columns.subList(1, 5), List.of(bridge, 1, 1), List.of()),
                new Group("answer", columns.subList(5, 8), List.of(1, 1), List.of()));
        var rests = List.of(new ScoreRestEvent(0, .05f, .3f + .4f * hand, .04f, hand, 2, .5),
                new ScoreRestEvent(0, pause, .3f + .4f * hand, .04f, hand, 2, .5));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withBeamSource(new ScoreBeamSource(groups, List.of(), origins)).withRests(rests);
    }

    @Test public void runClosesWithThreeEqualAttacksInEitherHand() {
        for (int i = 0; i < 2; i++) {
            var meter = new ScoreMeterChange(0, 3, 4);
            var s = PairedWrittenTriplets.apply(score(i, 3, .21f), meter);
            assertEquals(.25, s.rests().get(1).durationBeats(), 0);
            assertEquals(.75, s.notes().get(0).leadingRestBeats(), 0);
            assertEquals(2, s.notes().get(0).beamCount());
            assertEquals(3, s.notes().get(5).tupletDivisor());
            assertSame(s, PairedWrittenTriplets.apply(s, meter));
        }
    }

    @Test public void wrongMeterOrAmbiguousPrefixKeepsTheWrittenRhythm() {
        for (var s : List.of(score(1, 1, .21f), score(0, 3, .15f)))
            assertSame(s, PairedWrittenTriplets.apply(s, new ScoreMeterChange(0, 3, 4)));
        var s = score(0, 3, .21f);
        assertSame(s, PairedWrittenTriplets.apply(s, new ScoreMeterChange(0, 4, 4)));
    }
}
