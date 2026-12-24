// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnsembleAccidentalShapesTest {
    private static final int W=400,H=480;
    private final byte[] gray=new byte[W*H], labels=new byte[W*H];
    private final List<PlayingTechniqueDetector.Staff> staffs=List.of(
            new PlayingTechniqueDetector.Staff(48,112,16,0,3),
            new PlayingTechniqueDetector.Staff(208,272,16,1,3),
            new PlayingTechniqueDetector.Staff(368,432,16,2,3));

    public EnsembleAccidentalShapesTest() {
        Arrays.fill(gray,(byte)255);
        shape(96,80,false);
        shape(96,240,false);
    }

    private void shape(int x,int y,boolean natural) {
        for (int v=y-27;v<=y+9;v++) {
            Arrays.fill(gray,v*W+x-34,v*W+x-30,(byte)0);
            Arrays.fill(labels,v*W+x-34,v*W+x-30,OmrMeasurePostProcessor.CLEF_OR_KEY);
        }
        for (int v=y-6;v<y+3;v++) {
            Arrays.fill(gray,v*W+x-32,v*W+x-19,(byte)0);
            Arrays.fill(labels,v*W+x-32,v*W+x-19,OmrMeasurePostProcessor.CLEF_OR_KEY);
        }
        if (natural) for(int v=y-7;v<=y+22;v++) {
            Arrays.fill(gray,v*W+x-26,v*W+x-21,(byte)0);
            Arrays.fill(labels,v*W+x-31,v*W+x-19,OmrMeasurePostProcessor.CLEF_OR_KEY);
        }
    }

    private ScoreNoteEvent note(int x,int hand,int step,int sign) {
        return new ScoreNoteEvent(0,x/(float)W,step,hand,3,(80+160*hand+8*(4-step))/(float)H,false,0,1,sign,0)
                .withStemDirection(1);
    }

    private List<ScoreNoteEvent> run(boolean peer,ScoreNoteEvent... pending) {
        var notes=new ArrayList<ScoreNoteEvent>();
        notes.add(note(96,0,4,-1));
        if (peer) notes.add(note(96,1,4,-1));
        notes.addAll(List.of(pending));
        var s=new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),notes);
        return EnsembleAccidentalShapes.apply(s,labels,gray,W,H,staffs).notes();
    }

    @Test public void bowlBelongsToTheFollowingHead() {
        shape(256,400,false);
        var alias=note(236,2,4,2).withStemDirection(0);
        var n=note(256,2,4,2);
        assertEquals(3,run(false,alias,n).size());
        var fixed=run(true,alias,n);
        assertEquals(3,fixed.size());
        assertEquals(-1,fixed.get(2).writtenAccidental());
    }

    @Test public void lowerFlatDoesNotAlterAThirdAboveIt() {
        shape(256,400,false);
        var fixed=run(true,note(256,2,6,-1),note(256,2,4,-1));
        assertEquals(2,fixed.get(2).writtenAccidental());
        assertEquals(-1,fixed.get(3).writtenAccidental());
    }

    @Test public void partiallyPrintedFlatNeedsIndependentAlignedSign() {
        shape(256,400,false);
        for(int y=373;y<378;y++) Arrays.fill(gray,y*W+222,y*W+226,(byte)255);
        var target=note(256,2,4,2);
        assertEquals(2,run(true,target).get(2).writtenAccidental());
        assertEquals(-1,run(true,target,note(256,1,4,-1)).get(2).writtenAccidental());
    }

    @Test public void shortTopNaturalStillNeedsSeparateLowerTail() {
        shape(256,400,true);
        for(int y=373;y<390;y++) Arrays.fill(gray,y*W+222,y*W+226,(byte)255);
        var target=note(256,2,4,1);
        var peer=note(256,1,4,0);
        assertEquals(1,run(true,target).get(2).writtenAccidental());
        assertEquals(0,run(true,target,peer).get(2).writtenAccidental());
        shape(256,240,true);
        var undecided=note(256,1,4,2);
        assertEquals(0,run(true,target,undecided).get(2).writtenAccidental());
        assertEquals(0,run(true,undecided,target).get(3).writtenAccidental());
        for(int y=410;y<421;y++) Arrays.fill(gray,y*W+222,y*W+230,(byte)0);
        assertEquals(1,run(true,target,peer).get(2).writtenAccidental());
    }

    @Test public void longRightStemMakesANatural() {
        shape(256,400,true);
        assertEquals(0,run(true,note(256,2,4,-1)).get(2).writtenAccidental());
    }
}
