// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.Test;

public class BracedCrossStaffBeamChainTest {
    private static final List<ScoreNoteEvent> NOTES = List.of(
            note(0,2,.1f),note(0,2,.2f),note(0,1,.4f),note(0,1,.5f));
    private static final List<CrossStaffBeamDetector.OpposedPair> EDGE = List.of(
            new CrossStaffBeamDetector.OpposedPair(1,2));

    @Test public void joinsOnlyVerifiedTerminalBeamColumns() {
        var left=group("left",0,1);
        var right=group("right",2,3);
        var cases=List.of(List.<ScoreBeamSource.Group>of(), List.of(left), List.of(right), List.of(left,right));
        for (int i=0;i<cases.size();i++) {
            var original=ScoreBeamSource.capture(0,4,cases.get(i),List.of());
            var result=BracedCrossStaffBeamSource.append(original,EDGE,NOTES);
            check(result.groups().size()==1,"one connected group");
            var joined=result.groups().get(0);
            var owners=joined.columns().stream().map(c->c.members().get(0).noteIndex()).toList();
            var expected=List.of(List.of(1,2),List.of(0,1,2),List.of(1,2,3),List.of(0,1,2,3));
            check(owners.equals(expected.get(i)),"sequence "+owners);
            check(joined.bridges().equals(List.of(List.of(1),List.of(3,1),List.of(1,3),List.of(3,1,3)).get(i)),
                    "old secondary rails preserved");
            check(joined.hooks().size()==cases.get(i).size(),"old hooks retained");
            for (var hook:joined.hooks())
                check(hook.level()==3 && hook.columnIndex()==owners.indexOf(hook.direction()==ScoreBeamSource.Direction.FORWARD?0:3),
                        "hook reindexed to original head");
            check(BracedCrossStaffBeamSource.append(result,EDGE,NOTES)==result,"retry is idempotent");
        }
        var fork=ScoreBeamSource.capture(0,4,List.of(group("fork",0,1,3)),List.of());
        check(BracedCrossStaffBeamSource.append(fork,EDGE,NOTES)==fork,"nonterminal fork rejected");
        var original=ScoreBeamSource.capture(0,4,List.of(left,right),List.of());
        var duplicated=original.edited(List.of(0,1,2,0));
        check(BracedCrossStaffBeamSource.append(duplicated,EDGE,NOTES)==duplicated,"ambiguous arm rejected");
        var altered=new ArrayList<>(NOTES);
        altered.set(0,note(0,0,.1f));
        check(BracedCrossStaffBeamSource.append(original,EDGE,altered)==original,"independent vocal endpoint rejected");
        altered.set(0,note(1,2,.1f));
        check(BracedCrossStaffBeamSource.append(original,EDGE,altered)==original,"foreign bar rejected");
        var edited=original.edited(List.of(0,1,2,-1));
        check(BracedCrossStaffBeamSource.append(edited,EDGE,NOTES)==edited,"lost group owner rejected");
        var detached=ScoreBeamSource.capture(0,4,List.of(left),List.of(column(2)));
        check(BracedCrossStaffBeamSource.append(detached,EDGE,NOTES)==detached,"detached stem claim preserved");
        var numbered=new ScoreBeamSource.Group("triplet",List.of(column(0),column(1),column(2)),
                List.of(1,1),List.of(),ScoreBeamSource.TupletMark.NUMBERED);
        var tuplet=ScoreBeamSource.capture(0,4,List.of(numbered),List.of());
        check(BracedCrossStaffBeamSource.append(tuplet,List.of(new CrossStaffBeamDetector.OpposedPair(2,3)),NOTES)
                ==tuplet,"numbered tuplet preserved");
    }

    @Test public void keepsTheLowerStavesOriginalRestWitness() {
        var notes = List.of(
                new ScoreNoteEvent(0,.25f,4,2,3,.60f,false,0,2,0,0).withStemDirection(1),
                new ScoreNoteEvent(0,.40f,4,2,3,.60f,false,0,2,0,0).withStemDirection(1),
                new ScoreNoteEvent(0,.55f,4,1,3,.36f,false,0,1,0,0).withStemDirection(-1));
        var group = new ScoreBeamSource.Group("original", List.of(column(0), column(1)), List.of(3), List.of());
        var source = ScoreBeamSource.capture(0, 3, List.of(group), List.of());
        var crossed = BracedCrossStaffBeamSource.append(source,
                List.of(new CrossStaffBeamDetector.OpposedPair(1, 2)), notes);
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(.05f,.95f,.1f,.8f)),notes)
                .withRests(List.of(new ScoreRestEvent(0,.25f,.74f,.05f,2,3,.5)));
        var before = ScoreNoteTiming.restWitnessedBeamDurations(page.withBeamSource(source));
        org.junit.Assert.assertEquals(2, before.size());
        org.junit.Assert.assertEquals(before,
                ScoreNoteTiming.restWitnessedBeamDurations(page.withBeamSource(crossed)));
    }

    private static ScoreNoteEvent note(int measure,int staff,float x) {
        return new ScoreNoteEvent(measure,x,0,staff,3,.45f,false,0,1);
    }

    private static ScoreBeamSource.Group group(String id,int... owners) {
        var columns=IntStream.of(owners).mapToObj(BracedCrossStaffBeamChainTest::column).toList();
        boolean left=owners[0]==0;
        return new ScoreBeamSource.Group(id,columns,java.util.Collections.nCopies(columns.size()-1,3),
                List.of(new ScoreBeamSource.Hook(left?0:columns.size()-1,3,
                        left?ScoreBeamSource.Direction.FORWARD:ScoreBeamSource.Direction.BACKWARD)));
    }

    private static ScoreBeamSource.Column column(int owner) {
        return new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0,owner)));
    }

    private static void check(boolean success,String label) {
        if (!success) throw new AssertionError(label);
    }
}
