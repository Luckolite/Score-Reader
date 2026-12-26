// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class BassRestContactTest {
    private ScorePageInterpretation read(boolean head,boolean tail,boolean beam) {
        int w=360,h=320;
        var labels=new byte[w*h];
        var gray=new byte[w*h];
        Arrays.fill(gray,(byte)255);
        var notes=new ArrayList<ScoreNoteEvent>();
        for(int x:new int[]{40,90,140,190,240,290}) {
            if(x==40 || x==240) notes.add(new ScoreNoteEvent(0,x/(float)w,4,1,2,228f/h,false,0,0,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY,1).withFollowingRest(x==40?.5f:0));
            notes.add(new ScoreNoteEvent(0,x/(float)w,-2,0,2,134f/h,false,0,1,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,0));
            if (x==40) notes.add(new ScoreNoteEvent(0,x/(float)w,6,0,2,78f/h,false,0,2,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY,0).withStemDirection(-1));
        }
        for(int x:new int[]{40,140,240}) for(int y=75;y<=81;y++)
            for(int u=x-6;u<=x+50;u++) if(beam || x!=240) gray[y*w+u]=0;
        for(int u=135;u<=145;u++) for(int v=216;v<=226;v++) {
            gray[v*w+u]=0;
            if(head) labels[v*w+u]=OmrMeasurePostProcessor.NOTEHEAD;
        }
        if(tail) for(int y=222;y<=247;y++) gray[y*w+140]=0;
        var s=new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0,3,4)))
                .withRests(List.of(new ScoreRestEvent(0,140f/w,228f/h,.065f,1,2,.5,ScoreRestEvent.Kind.LITERAL)));
        return BassRestContact.apply(s,labels,gray,w,h,List.of(
                new PlayingTechniqueDetector.Staff(64,120,14,0,2),
                new PlayingTechniqueDetector.Staff(200,256,14,1,2)));
    }

    @Test public void headAndShaftReplaceRestAndRemoveContactOnPairedRail() {
        var s=read(true,true,true);
        assertEquals(9,s.notes().size());
        assertEquals(0,s.rests().size());
        assertEquals(0,s.clockContextSource().restCount());
        assertEquals(0,s.notes().get(0).followingRestBeats(),0);
        assertEquals(5,s.notes().get(3).staffStep());
        assertEquals(1,s.notes().get(3).staffIndex());
    }

    @Test public void partialEvidenceKeepsOriginalRest() {
        assertEquals(1,read(false,true,true).rests().size());
        assertEquals(1,read(true,false,true).rests().size());
        assertEquals(1,read(true,true,false).rests().size());
    }
}
