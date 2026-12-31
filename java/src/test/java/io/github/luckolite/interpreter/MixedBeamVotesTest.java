// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class MixedBeamVotesTest {
    private static ScorePageInterpretation read(boolean cut, int beats) {
        int w=390, h=260;
        byte[] a=new byte[w*h];
        Arrays.fill(a,(byte)255);
        var notes=new ArrayList<ScoreNoteEvent>();
        for (int j=0;j<6;j++) {
            int x=40+j*48+(j<2?0:40);
            if (j<2) {
                notes.add(new ScoreNoteEvent(0,x/(float)w,8,0,2,96f/h,false,1,0,2,1));
                notes.add(new ScoreNoteEvent(0,x/(float)w,0,0,2,160f/h,false,0,1,2,0).withStemDirection(-1));
                for (int y=96;y<=208;y++) a[y*w+x-10]=0;
            } else {
                notes.add(new ScoreNoteEvent(0,x/(float)w,0,0,2,160f/h,false,0,2,2,0).withStemDirection(1));
                for (int y=96;y<=160;y++) a[y*w+x+10]=0;
            }
        }
        for (int y=205;y<=211;y++) Arrays.fill(a,y*w+30,y*w+79,(byte)0);
        for (int y=93;y<=99;y++) for(int d : new int[]{0,12})
            Arrays.fill(a,(y+d)*w+186,(y+d)*w+331,(byte)0);
        byte[] b=a.clone();
        if (cut) for(int y=112;y<136;y++) b[y*w+30]=-1;
        var score=new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0,beats,4)))
                .withBeamSource(ScoreBeamSource.capture(0,notes.size(),List.of(),List.of()));
        return ParallelSixteenthBeams.capture(score,a,b,w,h);
    }

    @Test public void requiresBothShaftsAndAnExactMeasure() {
        var score=read(false,2);
        assertEquals(2,score.beamSource().groups().size());
        assertEquals(1,score.notes().get(0).beamCount());
        assertEquals(0,score.notes().get(0).augmentationDots());
        assertEquals(0,read(true,2).notes().get(0).beamCount());
        assertEquals(0,read(false,3).notes().get(0).beamCount());
    }
}
