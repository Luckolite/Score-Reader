// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class PairedPulseValuesTest {
    private static final int W=640, H=360;
    private final byte[] labels=new byte[W*H], ink=new byte[W*H];
    private final List<ScoreNoteEvent> notes=new ArrayList<>();
    private final SixteenthRestDetector.Staff top=new SixteenthRestDetector.Staff(40,104,16,0,2);
    public PairedPulseValuesTest() {
        Arrays.fill(ink,(byte)255);
        for (int x=25; x<W; x+=40)
            notes.add(new ScoreNoteEvent(0,(float)x/W,5,1,2,.7f,false,0,2).withBeamAndStem(2,1,0));
    }
    private List<ScoreNoteEvent> decode(byte[] original) {
        return PairedPulseEvidence.pulseValues(notes,List.of(),List.of(new MeasureRegion(0,1,0,1,0)),
                List.of(top,new SixteenthRestDetector.Staff(205,269,16,1,2)),labels,ink,original,W,H).notes();
    }
    @Test public void aMissingDotNeedsBothPlanesAndAnIndependentRegularVoice() {
        for (int x:new int[]{25,265,345,505,585})
            notes.add(new ScoreNoteEvent(0,(float)x/W,4,0,2,72f/H,false,0,1).withBeamAndStem(1,-1,0));
        byte[] clean=ink.clone();
        assertSame(notes,decode(clean));
        for (int y=62;y<=66;y++) Arrays.fill(ink,y*W+43,y*W+48,(byte)0);
        assertSame(notes,decode(clean));
        var changed=decode(ink.clone());
        assertEquals(1,changed.get(16).augmentationDots());
        assertEquals(1,changed.get(16).unbeamedDurationBeats(),0);
        notes.remove(4);
        assertSame(notes,decode(ink.clone()));
    }
    @Test public void horizontalRuleCannotSubstituteForHalfRestPlate() {
        Arrays.fill(ink,W*72+260,W*72+360,(byte)0);
        Arrays.fill(labels,W*72+260,W*72+360,OmrMeasurePostProcessor.SYMBOL);
        assertNull(PairedPulseEvidence.sittingPulseRest(labels,ink,ink,W,H,top,0,300,0,W));
        for (int y=65;y<72;y++) {
            Arrays.fill(ink,y*W+290,y*W+311,(byte)0);
            Arrays.fill(labels,y*W+290,y*W+311,OmrMeasurePostProcessor.SYMBOL);
        }
        var result=PairedPulseEvidence.sittingPulseRest(labels,ink,ink,W,H,top,0,300,0,W);
        assertEquals(2,result.durationBeats(),0);
    }
    @Test public void solidHeadAndOneSidedBodiesDoNotEstablishAWholeChord() {
        for (int y=66;y<79;y++) Arrays.fill(ink,y*W+286,y*W+315,(byte)0);
        assertFalse(PairedPulseEvidence.wideOpenRim(ink,W,H,300,72,16));
        for (int y=68;y<75;y++) Arrays.fill(ink,y*W+295,y*W+306,(byte)255);
        assertTrue(PairedPulseEvidence.wideOpenRim(ink,W,H,300,72,16));
        for (int y=66;y<79;y++) Arrays.fill(ink,y*W+305,y*W+315,(byte)255);
        assertFalse(PairedPulseEvidence.wideOpenRim(ink,W,H,300,72,16));
    }
}
