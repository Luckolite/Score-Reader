// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class QuarterColumnsTest {
    private static final int W = 500, H = 320;
    private final byte[] labels = new byte[W*H], ink = new byte[W*H];
    private final List<ScoreNoteEvent> notes = new ArrayList<>();
    private final List<SixteenthRestDetector.Staff> staffs = List.of(
            new SixteenthRestDetector.Staff(40,104,16,0,2),
            new SixteenthRestDetector.Staff(190,254,16,1,2));

    public QuarterColumnsTest() {
        Arrays.fill(ink, (byte)255);
    }
    private void note(int x, int staff) {
        notes.add(new ScoreNoteEvent(0,(float)x/W,3,staff,2,(staff==0 ? 80f:230f)/H,false,0,1)
                .withBeamAndStem(1,-1,0));
    }
    private void rest(int x, int y) {
        for (int dy=-20; dy<=20; dy++) {
            int radius = Math.abs(dy)<5 ? 2 : Math.abs(dy)<14 ? 6 : 3;
            int left = (y+dy)*W + x - radius + (dy<0 ? 1 : -1);
            Arrays.fill(ink,left,left+2*radius+1,(byte)0);
            Arrays.fill(labels,left,left+2*radius+1,OmrMeasurePostProcessor.STEM_OR_REST);
        }
    }
    private OmrScoreInterpreter.RestLead read(byte[] raw) {
        return OmrScoreInterpreter.recoverQuarterColumns(notes,List.of(),List.of(new MeasureRegion(0,1,0,1,0)),
                staffs,labels,ink,raw,W,H);
    }
    @Test public void pairedRestsMustMatchPrintedAttacksAndBothRasters() {
        note(25,1);
        note(400,1);
        for (int x : new int[]{25,90,150,212,275,337,400,465}) note(x,0);
        rest(150,222);
        assertSame(notes,read(ink.clone()).notes());
        byte[] erased = ink.clone();
        rest(275,222);
        assertSame(notes,read(erased).notes());
        var result = read(ink.clone());
        assertEquals(2,result.rests().size());
        assertEquals(2,result.notes().get(0).followingRestBeats(),0);
        assertEquals(1,result.notes().get(1).unbeamedDurationBeats(),0);
        notes.remove(4);
        assertSame(notes,read(ink.clone()).notes());
    }
    @Test public void simultaneousReleaseNeedsBothHands() {
        for (int i=0; i<2; i++) for (int x : new int[]{25,150,275}) note(x,i);
        rest(400,222);
        assertSame(notes,read(ink.clone()).notes());
        rest(400,72);
        var result = read(ink.clone());
        assertEquals(2,result.rests().size());
        for (var n:result.notes()) assertEquals(1,n.unbeamedDurationBeats(),0);
        assertEquals(1,result.notes().get(5).followingRestBeats(),0);
    }
}
