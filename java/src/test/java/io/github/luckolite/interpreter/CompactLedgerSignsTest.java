// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class CompactLedgerSignsTest {
    private final int width=96,height=84;
    private final byte[] gray=new byte[width*height],labels=new byte[gray.length];
    private void rect(int x,int y,int w,int h) {
        for(int i=y;i<y+h;i++) {
            Arrays.fill(gray,i*width+x,i*width+x+w,(byte)60);
            Arrays.fill(labels,i*width+x,i*width+x+w,OmrMeasurePostProcessor.CLEF_OR_KEY);
        }
    }
    private boolean reads(byte[] raw) {
        return PrintedReleaseRecovery.compactFlat(labels,gray,raw,width,height,62,42,12);
    }
    @Test public void compactFlatRequiresAnExposedStemAndBowl() {
        Arrays.fill(gray,(byte)245);
        rect(39,24,3,26);
        assertFalse(reads(gray.clone()));
        rect(42,37,7,3);
        rect(46,39,3,6);
        rect(41,43,6,3);
        assertTrue(reads(gray.clone()));
        rect(46,25,3,13);
        assertFalse(reads(gray.clone()));
    }

    @Test public void aMaskWithoutOriginalInkIsNotAnAccidental() {
        Arrays.fill(gray,(byte)245);
        var paper=gray.clone();
        rect(39,24,3,26);
        rect(42,37,7,8);
        assertFalse(reads(paper));
    }

    @Test public void hollowStackVoteRequiresTwoImagesWithOpenCenters() {
        Arrays.fill(gray,(byte)245);
        var paper=gray.clone();
        rect(39,24,18,13);
        assertEquals(0,PrintedReleaseRecovery.bowlVotes(gray,gray,width,height,48,30,12));
        for (int y=27;y<=33;y++) {
            int x=48+30-y;
            Arrays.fill(gray,y*width+x-2,y*width+x+3,(byte)240);
        }
        assertTrue(PrintedReleaseRecovery.bowlVotes(gray,gray,width,height,48,30,12)>=8);
        assertEquals(0,PrintedReleaseRecovery.bowlVotes(gray,paper,width,height,48,30,12));
    }

    private static ScoreNoteEvent attack(float x,int step,int direction,int beams,int dots) {
        return new ScoreNoteEvent(0,x,step,0,2,.3f,false,dots,beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY,beams==0?1:0,1,0,0,ScoreNoteEvent.CLEF_UNKNOWN,
                false,0,false,0,0,1,direction,ScoreNoteEvent.Kind.PITCHED);
    }

    @Test public void splitFollowingACommonRestClosesEachVoiceIndependently() {
        var notes=List.of(attack(.1f,5,-1,1,0).withFollowingRest(.5f),
                attack(.1f,3,-1,1,0).withFollowingRest(.5f),attack(.37f,6,1,0,1),
                attack(.37f,3,-1,1,0),attack(.6f,4,-1,1,0),attack(.75f,5,-1,1,0),
                attack(.9f,6,1,1,0),attack(.9f,4,-1,1,0));
        var page=new ScorePageInterpretation(List.of(new MeasureRegion(.1f,.9f,.1f,.9f)),
                notes,1,List.of(),List.of(),List.of(new ScoreMeterChange(0,3,4)),
                List.of(new ScoreRestEvent(0,.24f,.3f,.1f,0,2,.5)));
        var placements=GrandStaffPulseClock.resolve(page);
        assertEquals(1.5,placements.get(notes.get(4)).onset(),0);
        assertEquals(2.5,placements.get(notes.get(6)).onset(),0);
    }
}
