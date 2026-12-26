// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ClosedManuscriptLaneTest {
    private final ScoreNoteEvent half = note(.17f).withBeamAndStem(0,-1,2);
    private final ScoreNoteEvent dotted = note(.57f).withBeamDotsAndStem(0,1,-1,1);
    private final ScoreNoteEvent flagged = note(.85f).withBeamAndStem(1,-1,0);

    private static ScoreNoteEvent note(float x) {
        return new ScoreNoteEvent(1,x,5,2,8,.4f,false);
    }

    private ScorePageInterpretation score() {
        return new ScorePageInterpretation(List.of(new MeasureRegion(.05f,.45f,.2f,.8f),
                new MeasureRegion(.45f,.92f,.2f,.8f)),List.of(half,dotted,flagged));
    }

    @Test public void closedLaneUsesWrittenValuesOverHorizontalFractions() {
        var clock = new IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        ClosedManuscriptLane.place(score(), clock);
        assertEquals(new GrandStaffPulseClock.Placement(0,2,4),clock.get(half));
        assertEquals(new GrandStaffPulseClock.Placement(2,1.5,4),clock.get(dotted));
        assertEquals(new GrandStaffPulseClock.Placement(3.5,.5,4),clock.get(flagged));
    }

    @Test public void conflictingMeterOrRestRejectsTheWholeLane() {
        var clock = new IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        ClosedManuscriptLane.place(score().withMeterChanges(List.of(new ScoreMeterChange(0,3,4))),clock);
        assertTrue(clock.isEmpty());
        ClosedManuscriptLane.place(score().withRests(List.of(new ScoreRestEvent(1,.01f,.4f,.1f,2,8,.5,
                ScoreRestEvent.Kind.LITERAL))),clock);
        assertTrue(clock.isEmpty());
    }
}
