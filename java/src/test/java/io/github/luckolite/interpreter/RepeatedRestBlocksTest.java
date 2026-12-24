// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RepeatedRestBlocksTest {
    private static final int W=400, H=480;
    private final byte[] gray=new byte[W*H];
    private final List<PlayingTechniqueDetector.Staff> staff=new ArrayList<>();
    private final List<ScoreNoteEvent> notes=new ArrayList<>();

    public RepeatedRestBlocksTest() {
        Arrays.fill(gray,(byte)255);
        for (int i=0;i<3;i++) {
            int y=80+i*160;
            staff.add(new PlayingTechniqueDetector.Staff(y-32,y+32,16,i,3));
            for (int j=-32;j<=32;j+=16) Arrays.fill(gray,(y+j)*W,(y+j+1)*W,(byte)0);
            for (int x:new int[]{120,320}) {
                for (int row=-23;row<=23;row++) {
                    int l=row<0?-4:-8, r=row<0?9:5;
                    if (row>16 || row< -16) { l=-4; r=4; }
                    Arrays.fill(gray,(y+row)*W+x+l,(y+row)*W+x+r,(byte)0);
                }
            }
            notes.add(new ScoreNoteEvent(0,.08f,3,i,3,(y+8)/(float)H,false,0,1,2,0).withStemDirection(1));
            notes.add(new ScoreNoteEvent(0,.30f,2,i,3,(y+16)/(float)H,false,0,2,2,0));
            notes.add(new ScoreNoteEvent(0,.55f,5,i,3,(y-8)/(float)H,false,0,0,2,1).withStemDirection(-1));
        }
    }

    private ScorePageInterpretation run(ScorePageInterpretation score) {
        return RepeatedRestBlocks.apply(score,gray,W,H,staff);
    }

    private ScorePageInterpretation score() {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),notes);
    }

    @Test public void alignedRestsRestoreAlternatingQuarterPulses() {
        var p=run(score());
        assertEquals(6,p.notes().size());
        assertEquals(6,p.rests().size());
        assertEquals(6,p.clockContextSource().restCount());
        for (var n:p.notes()) {
            assertEquals(1,n.followingRestBeats(),0);
            assertEquals(1,n.unbeamedDurationBeats(),0);
            assertEquals(0,n.beamCount());
        }
    }

    @Test public void rejectOtherMeters() {
        var p=score().withMeterChanges(List.of(new ScoreMeterChange(0,6,8)));
        assertSame(p,run(p));
    }

    @Test public void oneRowOfStemlessFragmentsDoesNotTrigger() {
        notes.set(1,notes.get(1).withStemDirection(1));
        notes.set(4,notes.get(4).withStemDirection(1));
        var p=score();
        assertSame(p,run(p));
    }

    @Test public void requireRepeatedInk() {
        Arrays.fill(gray,(byte)255);
        var p=score();
        assertSame(p,run(p));
    }

    @Test public void downstemBendCannotOwnSeparateDescendingShaft() {
        notes.set(1,notes.get(1).withStaffStep(5).withStemDirection(-1));
        assertEquals(6,run(score()).notes().size());
        for (int y=86;y<=130;y++) gray[y*W+113]=0;
        assertTrue(run(score()).notes().contains(notes.get(1)));
    }

    @Test public void alternateRestFragmentsNeedThreePrintedCopies() {
        notes.set(1,notes.get(1).withStaffStep(1).withStemDirection(1).withBeamCount(1));
        assertEquals(6,run(score()).notes().size());
        notes.set(1,notes.get(1).withStaffStep(3).withStemDirection(0).withBeamCount(2));
        assertEquals(6,run(score()).notes().size());
        notes.set(1,notes.get(1).withBeamCount(3));
        assertEquals(6,run(score()).notes().size());
        for(int y=375;y<=425;y++) Arrays.fill(gray,y*W+100,y*W+140,(byte)255);
        assertTrue(run(score()).notes().contains(notes.get(1)));
    }

    @Test public void isolatedSingleFlagBendAndIndependentStem() {
        notes.set(1,notes.get(1).withStemDirection(1).withBeamCount(1));
        assertEquals(6,run(score()).notes().size());
        for (int y=45;y<=80;y++) gray[y*W+129]=0;
        assertTrue(run(score()).notes().contains(notes.get(1)));
    }
}
