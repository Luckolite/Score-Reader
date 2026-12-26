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

    private ScorePageInterpretation oneFlagRestWithLedger(int measure) {
        var base = score().withRests(List.of(new ScoreRestEvent(1,.9f,.42f,.04f,2,8,.5,
                ScoreRestEvent.Kind.LITERAL)));
        var clock = base.clockContextSource();
        var ledger = new ScoreClockContextSource.GlyphLedger(measure,1,1,1,0,0,1,0,
                "a".repeat(64),"test",ScoreClockContextSource.Status.SOURCE_PREMISE);
        return base.withClockContextSource(new ScoreClockContextSource(
                clock.origin(),base.notes().size(),base.measures().size(),base.rests().size(),
                List.of(),List.of(),List.of(),List.of(),List.of(ledger),
                List.of(),List.of(),List.of(),List.of()));
    }

    @Test public void restGlyphOwnershipAppliesToTheLanesOwnMeasure() throws Exception {
        var laneClass = Class.forName(ClosedManuscriptLane.class.getName() + "$Lane");
        var laneConstructor = laneClass.getDeclaredConstructor(int.class,int.class,int.class);
        laneConstructor.setAccessible(true);
        var lane = laneConstructor.newInstance(1,2,8);
        var method = ClosedManuscriptLane.class.getDeclaredMethod("soleUnownedFlagRest",
                ScorePageInterpretation.class,laneClass);
        method.setAccessible(true);
        assertEquals(-2,method.invoke(null,oneFlagRestWithLedger(1),lane));
        assertEquals(0,method.invoke(null,oneFlagRestWithLedger(0),lane));
        assertEquals(-2,method.invoke(null,oneFlagRestWithLedger(-1),lane));
    }
    private static LoopedDownFlags.Ink returningMark(int gap,boolean join,boolean interrupted) {
        int width=180, height=160, x=60, y=47;
        byte[] gray=new byte[width*height];
        java.util.Arrays.fill(gray,(byte)255);
        for (int v=Math.round(.5f*gap);v<=Math.round(2.7f*gap);v++) {
            if (interrupted && v>=Math.round(1.21f*gap) && v<Math.round(1.92f*gap)) continue;
            float phase = (float)v/gap;
            int u=x+Math.round((2.66f-.50f*phase)*gap);
            gray[(y+v)*width+u]=0;
        }
        if (join) {
            int left=x+Math.round(.6f*gap), right=x+Math.round(1.3f*gap);
            for (int v=Math.round(2.66f*gap);v<=Math.round(2.91f*gap);v++)
                java.util.Arrays.fill(gray,(y+v)*width+left,(y+v)*width+right+1,(byte)0);
        }
        return new LoopedDownFlags.Ink(gray,width,height,gap);
    }

    @Test public void returningFlagOwnsOnlyTheRestOnItsConnectedArm() {
        for (int gap:new int[]{11,13,15}) {
            int restX=60+Math.round(2.03f*gap), restY=47+Math.round(1.28f*gap);
            assertTrue(ClosedManuscriptLane.flagOwnsRest(returningMark(gap,true,false),60,47,restX,restY));
            assertFalse(ClosedManuscriptLane.flagOwnsRest(returningMark(gap,false,false),60,47,restX,restY));
            assertFalse(ClosedManuscriptLane.flagOwnsRest(returningMark(gap,true,true),60,47,restX,restY));
            assertFalse(ClosedManuscriptLane.flagOwnsRest(returningMark(gap,true,false),60,47,restX+gap,restY));
        }
    }
}
