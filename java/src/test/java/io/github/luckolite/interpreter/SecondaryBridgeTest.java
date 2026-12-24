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

public class SecondaryBridgeTest {
    private static ScorePageInterpretation score(int bridge, float middle) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var sources = new ArrayList<Optional<Anchor>>();
        for (float x : new float[]{.1f, .1f, middle, .6f}) {
            sources.add(Optional.of(new Anchor(0, notes.size())));
            notes.add(new ScoreNoteEvent(0, x, notes.size() * 2, 0, 2, .25f, false,
                    0, x == .6f ? 2 : 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(-1));
        }
        var columns = List.of(new Column(List.of(new Anchor(0, 0), new Anchor(0, 1))),
                new Column(List.of(new Anchor(0, 2))), new Column(List.of(new Anchor(0, 3))));
        var group = new Group("figure", columns, List.of(1, bridge), List.of());
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withBeamSource(new ScoreBeamSource(List.of(group), List.of(), sources));
    }

    @Test public void secondaryBridgeExtendsToBothHeads() {
        var s = BeamSubdivisionConsensus.apply(score(3, .4f));
        assertEquals(1, s.notes().get(0).beamCount());
        assertEquals(2, s.notes().get(2).beamCount());
        assertEquals(2, s.notes().get(3).beamCount());
        assertSame(s, BeamSubdivisionConsensus.apply(s));
    }

    @Test public void requireBridgeAndIndependentSpacingEvidence() {
        for (var s : List.of(score(1, .4f), score(3, .35f)))
            assertSame(s, BeamSubdivisionConsensus.apply(s));
    }
}
