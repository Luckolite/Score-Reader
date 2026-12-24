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
        var fixed = BeamSubdivisionConsensus.apply(score, true);
        for (var n : fixed.notes()) assertEquals(3, n.tupletDivisor());
        assertEquals(score.beamSource(), fixed.beamSource());
        assertSame(fixed, BeamSubdivisionConsensus.apply(fixed, true));
        notes.set(1, notes.get(1).withStemDirection(-1));
        var opposite = page(notes, cols, List.of(1, 1), List.of());
        assertSame(opposite, BeamSubdivisionConsensus.apply(opposite, true));
        var ambiguous = score.withBeamSource(score.beamSource().edited(
                List.of(0, 0, 2, 3, 4)));
        assertSame(ambiguous, BeamSubdivisionConsensus.apply(ambiguous, true));
    }

    @Test public void missingHookNeedsRegularClosedRun() {
        var notes = List.of(note(.52f, 2, 1), note(.64f, 4, 1), note(.76f, 6, 1), note(.88f, 8, 2));
        var cols = List.of(List.of(0), List.of(1), List.of(2), List.of(3));
        var beams = List.of(1, 1, 1);
        var score = page(notes, cols, beams, List.of());
        var fixed = BeamSubdivisionConsensus.apply(score, true);
        assertEquals(1, fixed.notes().get(3).beamCount());
        assertSame(fixed, BeamSubdivisionConsensus.apply(fixed, true));
        var hook = page(notes, cols, beams,
                List.of(new ScoreBeamSource.Hook(3, 2, ScoreBeamSource.Direction.BACKWARD)));
        assertSame(hook, BeamSubdivisionConsensus.apply(hook, true));
        var secondary = page(notes, cols, List.of(1, 1, 3), List.of());
        assertSame(secondary, BeamSubdivisionConsensus.apply(secondary, true));
        var withRest = score.withRests(List.of(new ScoreRestEvent(0, .96f, .4f, .05f, 0, 1, .25)));
        assertSame(withRest, BeamSubdivisionConsensus.apply(withRest, true));
    }

    @Test public void anUnownedOctaveCannotOverruleAnIndependentVoice() {
        var notes = new ArrayList<>(List.of(note(.77f, 3, 2), note(.89f, 4, 1), note(.77f, 10, 2).withStemDirection(0)));
        var cols = List.of(List.of(0), List.of(1));
        var score = page(notes, cols, List.of(1), List.of());
        var fixed = BeamSubdivisionConsensus.apply(score, true);
        assertEquals(1, fixed.notes().get(2).beamCount());
        notes.set(2, notes.get(2).withStemDirection(-1));
        var separate = page(notes, cols, List.of(1), List.of());
        assertSame(separate, BeamSubdivisionConsensus.apply(separate, true));
    }

    @Test public void continuousSecondaryBridgesCorrectOneUndercountedAttack() {
        var notes = List.of(note(.24f, 2, 2), note(.33f, 4, 1), note(.33f, 7, 1), note(.42f, 5, 2));
        var cols = List.of(List.of(0), List.of(1, 2), List.of(3));
        var score = page(notes, cols, List.of(3, 3), List.of());
        var fixed = BeamSubdivisionConsensus.apply(score, false);
        assertEquals(List.of(2, 2, 2, 2), fixed.notes().stream().map(ScoreNoteEvent::beamCount).toList());
        assertEquals(score.beamSource(), fixed.beamSource());
        assertSame(fixed, BeamSubdivisionConsensus.apply(fixed, false));
    }

    @Test public void secondaryBridgeRequiresUnambiguousUndottedAttacks() {
        var notes = new ArrayList<>(List.of(note(.18f, 2, 2), note(.29f, 4, 1), note(.40f, 5, 2)));
        var columns = List.of(List.of(0), List.of(1), List.of(2));
        var bridges = List.of(3, 3);
        var score = page(notes, columns, bridges, List.of());
        var ambiguous = score.withBeamSource(score.beamSource().edited(List.of(0, 0, 2)));
        assertSame(ambiguous, BeamSubdivisionConsensus.apply(ambiguous, false));
        notes.set(1, notes.get(1).withBeamDotsAndStem(1, 1, 1));
        var dotted = page(notes, columns, bridges, List.of());
        assertSame(dotted, BeamSubdivisionConsensus.apply(dotted, false));
        notes.set(1, notes.get(1).withBeamDotsAndStem(1, 0, -1));
        var opposite = page(notes, columns, bridges, List.of());
        assertSame(opposite, BeamSubdivisionConsensus.apply(opposite, false));
    }

    @Test public void threeAttacksDoNotConfirmAnEndOfTheSecondaryRail() {
        var notes = List.of(note(.18f, 2, 1), note(.29f, 4, 2), note(.40f, 5, 2));
        var score = page(notes, List.of(List.of(0), List.of(1), List.of(2)), List.of(3, 3), List.of());
        assertSame(score, BeamSubdivisionConsensus.apply(score, false));
    }

    @Test public void theOpeningSingleBeamHeuristicsStayOffLaterPages() {
        var notes = List.of(note(.52f, 2, 1), note(.64f, 4, 1), note(.76f, 6, 1), note(.88f, 8, 2));
        var score = page(notes, List.of(List.of(0), List.of(1), List.of(2), List.of(3)), List.of(1, 1, 1), List.of());
        assertSame(score, BeamSubdivisionConsensus.apply(score, false));
    }

    @Test public void aShortPairAtEitherEndUsesTheSecondaryBridge() {
        var columns = List.of(List.of(0), List.of(1), List.of(2));
        var start = page(List.of(note(.21f, 2, 2), note(.28f, 3, 1), note(.44f, 5, 1)),
                columns, List.of(3, 1), List.of());
        var end = page(List.of(note(.21f, 2, 1), note(.37f, 3, 1), note(.44f, 5, 2)),
                columns, List.of(1, 3), List.of());
        assertEquals(List.of(2, 2, 1), BeamSubdivisionConsensus.apply(start, false)
                .notes().stream().map(ScoreNoteEvent::beamCount).toList());
        assertEquals(List.of(1, 2, 2), BeamSubdivisionConsensus.apply(end, false)
                .notes().stream().map(ScoreNoteEvent::beamCount).toList());
    }
}
