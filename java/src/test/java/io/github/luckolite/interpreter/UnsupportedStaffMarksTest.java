// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class UnsupportedStaffMarksTest {
    private static final int W=400,H=480;
    private final byte[] gray=new byte[W*H], labels=new byte[W*H];
    private final List<PlayingTechniqueDetector.Staff> staff=List.of(
            new PlayingTechniqueDetector.Staff(48,112,16,0,3),
            new PlayingTechniqueDetector.Staff(208,272,16,1,3),
            new PlayingTechniqueDetector.Staff(368,432,16,2,3));

    public UnsupportedStaffMarksTest() {
        Arrays.fill(gray,(byte)255);
    }

    private ScorePageInterpretation run(ScoreNoteEvent... notes) {
        var p=new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),List.of(notes));
        return UnsupportedStaffMarks.apply(p,labels,gray,W,H,staff);
    }

    @Test public void centeredBlockRestoresSilentBar() {
        var mark=new ScoreNoteEvent(0,.5f,5,0,3,70f/H,false,0,0,2,1);
        Arrays.fill(gray,64*W,65*W,(byte)0);
        for(int v=65;v<=72;v++) Arrays.fill(gray,v*W+189,v*W+212,(byte)0);
        var p=run(mark);
        assertTrue(p.notes().isEmpty());
        assertTrue(p.rests().get(0).isFullMeasure());
        assertEquals(1,p.clockContextSource().restCount());
        assertEquals(2,run(mark,mark.withPositionInMeasure(.75f)).notes().size());
    }

    @Test public void openingBetweenFlagAndStemIsNotASecondHead() {
        var n=new ScoreNoteEvent(0,.5f,3,1,3,248f/H,false,0,1,2,0)
                .withStemDirection(-1).withFollowingRest(.5f);
        var p=new ScoreNoteEvent(0,.5f,5,1,3,232f/H,false,0,1,2,0)
                .withStemDirection(-1).withFollowingRest(.5f);
        for(int v=238;v<=258;v++) gray[v*W+192]=gray[v*W+208]=0;
        assertEquals(List.of(p),run(n,p).notes());
        labels[248*W+200]=OmrMeasurePostProcessor.NOTEHEAD;
        assertEquals(2,run(n,p).notes().size());
    }

    @Test public void isolatedStemlessHeadWithoutBlockIsPreserved() {
        var n=new ScoreNoteEvent(0,.5f,5,0,3,70f/H,false,0,0,2,1);
        assertEquals(List.of(n),run(n).notes());
    }

    // A detached arch and its lower loop are one piece of off-staff script.
    private void drawArch(boolean closeLoop) {
        for (int y = 278; y <= 313; y++) {
            for (int x = 184; x <= 230; x++) {
                double arch = Math.hypot((x-204)/19., (y-291)/12.);
                double loop = Math.hypot((x-220)/6., (y-302)/9.);
                if (arch <= 1.12 && arch >= .79 && (y < 291 || x > 218)
                        || closeLoop && loop <= 1.25 && loop >= .64) gray[y*W+x] = 0;
            }
        }
    }

    @Test public void openArchWithDescendingLoopIsNotAWholeNote() {
        drawArch(true);
        var mark = new ScoreNoteEvent(0,.5f,-2,1,3,288f/H,false,0,0,2,4);
        assertTrue(run(mark).notes().isEmpty());
        assertEquals(1, run(mark.withStemDirection(1)).notes().size());
        assertEquals(1, run(mark.withFollowingRest(.5f)).notes().size());
        Arrays.fill(gray,288*W+181,288*W+220,(byte)0);
        assertEquals(1, run(mark).notes().size());
    }

    @Test public void requireClosedLoopAndRejectAClosedHeadOrLongShaft() {
        var mark = new ScoreNoteEvent(0,.5f,-2,1,3,288f/H,false,0,0,2,4);
        drawArch(false);
        assertEquals(1, run(mark).notes().size());
        drawArch(true);
        for (int y = 285; y <= 299; y++) {
            for (int x = 192; x <= 208; x++) {
                double d = Math.hypot(x - 200, y - 292);
                if (d >= 5 && d <= 7) gray[y*W+x] = 0;
            }
        }
        assertEquals(1, run(mark).notes().size());
        Arrays.fill(gray,(byte)255);
        drawArch(true);
        for (int y = 246; y <= 290; y++) gray[y*W+187] = 0;
        assertEquals(1, run(mark).notes().size());
    }
}
