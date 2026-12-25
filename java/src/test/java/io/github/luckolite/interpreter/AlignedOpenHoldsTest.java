// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class AlignedOpenHoldsTest {
    private static final int W=900, H=820;
    private final byte[] gray=new byte[W*H], labels=new byte[W*H];

    private ScorePageInterpretation read(boolean tied, boolean solid, boolean melody) {
        Arrays.fill(gray,(byte)255);
        var staffs = new ArrayList<PlayingTechniqueDetector.Staff>();
        for (int i=0; i<4; i++) staffs.add(new PlayingTechniqueDetector.Staff(60+i*200,140+i*200,20,i,4));
        var bars = new ArrayList<MeasureRegion>();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int m=0; m<3; m++) {
            bars.add(new MeasureRegion(m/3f,(m+1)/3f,0,1));
            notes.add(new ScoreNoteEvent(m,.5f,!melody && m==2 ? 5 : 4,0,4,.12f,m==2,0,0,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY,m==0?1:2).withClef(30).withOctaveShift(-1).withStemDirection(-1));
            if (m==0) {
                notes.add(new ScoreNoteEvent(0,.5f,9,3,4,650f/H,false,0,0,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY,1).withClef(18).withStemDirection(1));
                continue;
            }
            int x=150+m*300;
            for (int y=602; y<=650; y++) gray[W*y+x+8]=0;
            for (int v=-7;v<=7;v++) {
                int at=(650+v)*W+x-Math.round(.82f*v);
                for(int j=-8;j<=8;j++) if(solid || Math.abs(j)>=4) {
                    gray[at+j]=0;
                    labels[at+j]=OmrMeasurePostProcessor.NOTEHEAD;
                }
            }
        }
        if (tied) for (int x=470;x<=730;x++) {
            double t=(x-450)/300.0;
            int y=648-(int)Math.round(20*(.38+3.3*t*(1-t)));
            for(int v=y-1;v<=y+1;v++)gray[v*W+x]=0;
        }
        var score = new ScorePageInterpretation(bars,notes).withMeterChanges(List.of(new ScoreMeterChange(0,2,4)));
        return AlignedOpenHolds.apply(score,labels,gray,W,H,staffs);
    }

    @Test public void openRingsAndAnIndependentArchSupportARepeatedHold() {
        var result = read(true,false,true);
        assertEquals(6,result.notes().size());
        assertTrue(result.notes().stream().anyMatch(n -> n.staffIndex()==3 && n.measureIndex()==2 && n.tiedFromPrevious()));
    }

    @Test public void noInferenceFromTheUpperPartAlone() {
        assertEquals(4,read(false,false,true).notes().size());
        assertEquals(4,read(true,true,true).notes().size());
        assertEquals(4,read(true,false,false).notes().size());
    }
}
