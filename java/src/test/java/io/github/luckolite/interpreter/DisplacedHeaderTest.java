// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class DisplacedHeaderTest {
    private static final int W=480, H=640;
    private final byte[] gray = new byte[W*H];
    private final List<PlayingTechniqueDetector.Staff> staffs = new ArrayList<>();
    private final List<ScoreNoteEvent> notes = new ArrayList<>();

    public DisplacedHeaderTest() {
        Arrays.fill(gray,(byte)255);
        for (int i=0;i<4;i++) {
            int y=128+i*140;
            staffs.add(new PlayingTechniqueDetector.Staff(y-32,y+32,16,i,4));
            sharp(140,y-32);
            sharp(159,y-8);
            sharp(178,y-40);
            for (int j=-24;j<=24;j++) for (int k=-17;k<=17;k++) {
                if (k*k/256.0+j*j/576.0<=1 && k*k/100.0+j*j/324.0>=1
                        && (k<=0 || Math.abs(j)>=10)) gray[(y+j)*W+218+k]=0;
                if ((k-12)*(k-12)+(j+10)*(j+10)<=16) gray[(y+j)*W+218+k]=0;
            }
            notes.add(new ScoreNoteEvent(0,110f/340,4,i,4,y/(float)H,false,0,0,2,1));
            notes.add(new ScoreNoteEvent(0,.65f,5,i,4,y/(float)H,false,0,0,2,1).withStemDirection(1));
        }
    }

    private void sharp(int x,int y) {
        for (int j=-18;j<=18;j++) for (int k=-4;k<=4;k++)
            if (Math.abs(k)==4 || Math.abs(j)==6) gray[(y+j)*W+x+k]=0;
    }

    private ScorePageInterpretation recover(byte[] source) {
        var page=new ScorePageInterpretation(List.of(new MeasureRegion(100f/W,440f/W,0,1)),notes)
                .withKeyChanges(List.of(new ScoreKeyChange(0,3)));
        return EnsembleMeterMargins.apply(page,null,gray,source,W,H,staffs);
    }

    @Test public void fourSignsFollowingThreeSharps() {
        var result=recover(gray.clone());
        assertEquals(List.of(new ScoreMeterChange(0,4,4)),result.meterChanges());
        assertEquals(4,result.notes().size());
    }

    @Test public void missingInkAndStemmedOpeningAreKept() {
        byte[] blank=new byte[W*H];
        Arrays.fill(blank,(byte)255);
        assertEquals(notes,recover(blank).notes());
        notes.set(0,notes.get(0).withStemDirection(-1));
        assertEquals(notes,recover(gray.clone()).notes());
    }

    @Test public void keyMetadataAloneDoesNotProveSymbols() {
        for (int j=0;j<H;j++) Arrays.fill(gray,j*W+130,j*W+186,(byte)255);
        assertEquals(notes,recover(gray.clone()).notes());
    }
}
