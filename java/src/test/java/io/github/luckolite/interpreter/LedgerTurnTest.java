// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class LedgerTurnTest {
    private static ScoreNoteEvent head(int m,float x,int hand,int step,int dir,int beams) {
        return new ScoreNoteEvent(m,x,step,hand,2,.25f+.4f*hand-.02f*step,
                false,0,beams,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,0).withStemDirection(dir);
    }

    @Test public void playTurnBeforeMatchingLowerVoiceAndKeepUpperAttack() {
        var notes = new ArrayList<ScoreNoteEvent>();
        var rests = new ArrayList<ScoreRestEvent>();
        for (int m=0;m<2;m++) {
            for (float x:new float[]{.1f,.4f,.74f}) {
                notes.add(head(m,x,0,2,1,1));
                notes.add(head(m,x,0,4,1,1));
                if(x>.7f) {
                    notes.add(head(m,.61f,1,-3,-1,2).withArticulations(NoteOrnament.GRACE));
                    notes.add(head(m,.67f,1,4,-1,2).withArticulations(NoteOrnament.GRACE));
                    notes.add(head(m,x,1,6,1,1));
                }
                notes.add(head(m,x+.003f,1,-3,-1,1));
                rests.add(new ScoreRestEvent(m,x+.15f,.24f,.05f,0,2,.5));
            }
        }
        var page=new ScorePageInterpretation(List.of(new MeasureRegion(0,.5f,0,1),
                new MeasureRegion(.5f,1,0,1)),notes,1,List.of(),List.of(),
                List.of(new ScoreMeterChange(0,3,4)),rests);
        var lower=notes.get(11);
        var upper=notes.get(10);
        try(var session=ScoreNoteTiming.beginTimingSession(page)) {
            assertEquals(2, ScoreNoteTiming.beatInMeasure(upper,notes,3),1e-6);
            assertEquals(.5, ScoreNoteTiming.resolvedWrittenDurationBeats(upper,notes,3),1e-6);
            assertEquals(2.125, ScoreNoteTiming.beatInMeasure(lower,notes,3),1e-6);
            assertEquals(.375, ScoreNoteTiming.resolvedWrittenDurationBeats(lower,notes,3),1e-6);
            var written=ScoreNoteTiming.writtenPlacement(lower,notes,3).orElseThrow();
            assertEquals(2,written.onsetBeats(),1e-6);
            assertEquals(.5,written.durationBeats(),1e-6);
            var grace=ScoreNoteTiming.writtenPlacement(notes.get(8),notes,3).orElseThrow();
            assertEquals(11,grace.principalIndex());
        }
    }

    @Test public void smallHeadNeedsTwoShortBeams() {
        byte[] g=new byte[180*180];
        Arrays.fill(g,(byte)255);
        for(int y=92;y<140;y++)g[y*180+60]=0;
        for(int y=82;y<=94;y++)Arrays.fill(g,y*180+60,y*180+73,(byte)0);
        for(int y=113;y<=119;y++)Arrays.fill(g,y*180+60,y*180+94,(byte)0);
        assertEquals(-1,GraceSignInk.smallOctave(g,180,180,100,20,20));
        for(int y=124;y<=130;y++)Arrays.fill(g,y*180+60,y*180+94,(byte)0);
        assertTrue(GraceSignInk.smallOctave(g,180,180,100,20,20)>0);
        for(int y=82;y<=94;y++)Arrays.fill(g,y*180+54,y*180+80,(byte)0);
        assertEquals(-1,GraceSignInk.smallOctave(g,180,180,100,20,20));
    }
}
