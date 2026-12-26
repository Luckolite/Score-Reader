// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Optional;
import org.junit.Test;
import static org.junit.Assert.*;

public class ParallelManuscriptLanesTest {
    private ScorePageInterpretation score(boolean omitFinalOwner) {
        var notes=new ArrayList<ScoreNoteEvent>();
        var origins=new ArrayList<Optional<ScoreBeamSource.Anchor>>();
        var columns=new ArrayList<ScoreBeamSource.Column>();
        for(int i=0;i<9;i++) {
            notes.add(new ScoreNoteEvent(0,.1f+i*.09f,6,1,4,.4f,false).withBeamAndStem(i>=7?2:1,-1,0));
            var anchor=new ScoreBeamSource.Anchor(0,i);
            columns.add(new ScoreBeamSource.Column(List.of(anchor)));
            origins.add(omitFinalOwner && i==8?Optional.empty():Optional.of(anchor));
        }
        var groups=List.of(new ScoreBeamSource.Group("parallel-rail-0-0-1-0",columns.subList(0,4),List.of(1,1,1),List.of()),
                new ScoreBeamSource.Group("parallel-rail-0-0-1-4",columns.subList(4,9),List.of(1,1,1,3),List.of()));
        return new ScorePageInterpretation(List.of(new MeasureRegion(.04f,.93f,.2f,.8f)),notes)
                .withBeamSource(new ScoreBeamSource(groups,List.of(),origins));
    }

    @Test public void twoCompleteRailsShareTheDupleClock() {
        var score=score(false);
        var clock=new IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        ParallelManuscriptLanes.place(score,clock);
        assertEquals(9,clock.size());
        assertEquals(new GrandStaffPulseClock.Placement(2,.5,4),clock.get(score.notes().get(4)));
        assertEquals(new GrandStaffPulseClock.Placement(3.75,.25,4),clock.get(score.notes().get(8)));
    }

    @Test public void unresolvedOwnerRejectsTheLaneClock() {
        var clock=new IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        ParallelManuscriptLanes.place(score(true),clock);
        assertTrue(clock.isEmpty());
    }
}
