// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class BeamSubdivisionConsensusTest {
    private static ScoreNoteEvent note(float x, int step, int beams) {
        return new ScoreNoteEvent(0, x, step, 0, 1, .4f, false,
                0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1);
    }

    private static ScorePageInterpretation page(List<ScoreNoteEvent> notes, List<List<Integer>> ids,
            List<Integer> bridges, List<ScoreBeamSource.Hook> hooks) {
        var cols = new ArrayList<ScoreBeamSource.Column>();
        for (var members : ids)
            cols.add(new ScoreBeamSource.Column(members.stream().map(i -> new ScoreBeamSource.Anchor(0, i)).toList()));
        var group = new ScoreBeamSource.Group("run", cols, bridges, hooks);
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .9f, .1f, .9f)), List.copyOf(notes))
                .withBeamSource(ScoreBeamSource.capture(0, notes.size(), List.of(group), List.of()));
    }

    @Test public void votesCountAttacksRatherThanHeads() {
        var notes = new ArrayList<>(List.of(note(.1f, 1, 1), note(.1f, 3, 1), note(.1f, 5, 1),
                note(.2f, 4, 1).withTupletRatio(3, 2), note(.3f, 3, 1).withTupletRatio(3, 2)));
        var cols = List.of(List.of(0, 1, 2), List.of(3), List.of(4));
        var score = page(notes, cols, List.of(1, 1), List.of());
        var fixed = BeamSubdivisionConsensus.apply(score);
        for (var n : fixed.notes()) assertEquals(3, n.tupletDivisor());
        assertEquals(score.beamSource(), fixed.beamSource());
        assertSame(fixed, BeamSubdivisionConsensus.apply(fixed));
        notes.set(1, notes.get(1).withStemDirection(-1));
        var opposite = page(notes, cols, List.of(1, 1), List.of());
        assertSame(opposite, BeamSubdivisionConsensus.apply(opposite));
        var ambiguous = score.withBeamSource(score.beamSource().edited(
                List.of(0, 0, 2, 3, 4)));
        assertSame(ambiguous, BeamSubdivisionConsensus.apply(ambiguous));
    }

    @Test public void missingHookNeedsRegularClosedRun() {
        var notes = List.of(note(.52f, 2, 1), note(.64f, 4, 1), note(.76f, 6, 1), note(.88f, 8, 2));
        var cols = List.of(List.of(0), List.of(1), List.of(2), List.of(3));
        var beams = List.of(1, 1, 1);
        var score = page(notes, cols, beams, List.of());
        var fixed = BeamSubdivisionConsensus.apply(score);
        assertEquals(1, fixed.notes().get(3).beamCount());
        assertSame(fixed, BeamSubdivisionConsensus.apply(fixed));
        var hook = page(notes, cols, beams,
                List.of(new ScoreBeamSource.Hook(3, 2, ScoreBeamSource.Direction.BACKWARD)));
        assertSame(hook, BeamSubdivisionConsensus.apply(hook));
        var secondary = page(notes, cols, List.of(1, 1, 3), List.of());
        assertSame(secondary, BeamSubdivisionConsensus.apply(secondary));
        var withRest = score.withRests(List.of(new ScoreRestEvent(0, .96f, .4f, .05f, 0, 1, .25)));
        assertSame(withRest, BeamSubdivisionConsensus.apply(withRest));
    }

    @Test public void anUnownedOctaveCannotOverruleAnIndependentVoice() {
        var notes = new ArrayList<>(List.of(note(.77f, 3, 2), note(.89f, 4, 1), note(.77f, 10, 2).withStemDirection(0)));
        var cols = List.of(List.of(0), List.of(1));
        var score = page(notes, cols, List.of(1), List.of());
        var fixed = BeamSubdivisionConsensus.apply(score);
        assertEquals(1, fixed.notes().get(2).beamCount());
        notes.set(2, notes.get(2).withStemDirection(-1));
        var separate = page(notes, cols, List.of(1), List.of());
        assertSame(separate, BeamSubdivisionConsensus.apply(separate));
    }
}
