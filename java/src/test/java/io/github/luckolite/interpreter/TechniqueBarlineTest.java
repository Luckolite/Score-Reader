// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class TechniqueBarlineTest {
    private static final int W = 800, H = 500;
    private static final List<PlayingTechniqueDetector.Staff> ROWS = List.of(
            new PlayingTechniqueDetector.Staff(80,144,16,0,3),
            new PlayingTechniqueDetector.Staff(220,284,16,1,3),
            new PlayingTechniqueDetector.Staff(360,424,16,2,3));
    private static final List<MeasureRegion> BARS = List.of(
            new MeasureRegion(.1f,.49f,.11f,.9f), new MeasureRegion(.51f,.9f,.11f,.9f));
    private static PlayingTechniqueDetector.Word word(int x, int row, String text) {
        int y = 40+140*row;
        return new PlayingTechniqueDetector.Word(text,x/(float)W,y/(float)H,(x+96f)/W,(y+32f)/H);
    }
    private static ScoreNoteEvent note(int measure, int staff, float pos) {
        return new ScoreNoteEvent(measure,pos,2,staff,3,(128+140*staff)/(float)H,false,0,0,2,1);
    }
    private static List<ScoreTechniqueChange> detect(List<PlayingTechniqueDetector.Word> words,
            float previous, float following) {
        return PlayingTechniqueDetector.detect(words,ROWS,BARS,List.of(note(0,0,previous),
                note(0,1,.6f),note(1,0,following),note(1,1,.12f)),W,H);
    }

    @Test public void crossedBoundaryOwnsFollowingAttackAndMergesSecondReading() {
        for (String text : List.of("arco","pizz.")) {
            var words = List.of(word(386,0,text), word(390,1,text), word(411,0,text));
            var changes = detect(words,.6f,.12f);
            assertEquals(2,changes.size());
            for (var c : changes) {
                assertEquals(1,c.measureIndex());
                assertEquals(0,c.positionInMeasure(),0);
            }
        }
    }

    @Test public void keepBothPrintedSignsWhenPreviousAttackCanOwnTheFirst() {
        var words = List.of(word(386,0,"arco"),word(390,1,"arco"),word(411,0,"arco"));
        var changes = detect(words,.98f,.12f);
        assertEquals(List.of(0,1),changes.stream().filter(c -> c.staffIndex()==0)
                .map(ScoreTechniqueChange::measureIndex).toList());
    }

    @Test public void requiresPhysicalOverlapPeerAndAdjacentSystem() {
        var a = word(386,0,"pizz.");
        for (var peer : List.of(word(390,1,"arco"),word(380,0,"pizz."),word(340,1,"pizz."))) {
            var changes = detect(List.of(a,peer),.6f,.12f);
            assertEquals(0,changes.get(0).measureIndex());
        }
        var words = List.of(a,word(390,1,"pizz."));
        var noHead = detect(words,.6f,.5f);
        assertEquals(0,noHead.get(0).measureIndex());
        var earlier = detect(List.of(word(355,0,"pizz."),word(381,1,"pizz.")),.6f,.12f);
        assertEquals(0,earlier.get(0).measureIndex());
        var nextSystem = List.of(BARS.get(0),new MeasureRegion(.1f,.49f,.9f,1));
        var different = PlayingTechniqueDetector.detect(words,ROWS,nextSystem,
                List.of(note(0,0,.6f),note(1,0,.12f)),W,H);
        assertTrue(different.stream().allMatch(c -> c.measureIndex() == 0));
    }
}
