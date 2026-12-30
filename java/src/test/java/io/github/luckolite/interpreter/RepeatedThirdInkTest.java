// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RepeatedThirdInkTest {
    static final int W = 680, H = 300;
    final byte[] raw = new byte[W*H], labels = new byte[W*H];

    public RepeatedThirdInkTest() {
        Arrays.fill(raw, (byte) 255);
        for (int i : new int[]{40, 186}) for (int y = i; y <= i+64; y += 16)
            for (int x = 20; x < W-20; x++) {
                labels[y*W+x] = 4;
                raw[y*W+x] = 0;
            }
    }

    void box(int x,int y,int w,int h,int label) {
        for (int j=y; j<y+h; j++) for (int i=x; i<x+w; i++) {
            labels[j*W+i] = (byte)label;
            raw[j*W+i] = 0;
        }
    }

    void dyad(int x,boolean merged) {
        box(x-10,65,2,65,1);
        for (int y=57; y<=87; y++) {
            int radius=merged ? 9 : Math.abs(y-72)<3 ? 6 : 10;
            box(x-radius,y,2*radius+1,1,2);
        }
    }

    @Test public void intactRepeatedThirdsConfirmAnObscuredWaist() {
        dyad(140,false);
        dyad(260,false);
        dyad(380,true);
        var notes=OmrScoreInterpreter.extract(labels,raw,W,H,List.of(new MeasureRegion(.1f,.9f,.03f,.93f)));
        var tones=notes.stream().filter(n -> n.staffIndex()==0 && n.positionInMeasure()>.53f).toList();
        assertEquals(2,tones.size());
        assertEquals(2,Math.abs(tones.get(0).staffStep()-tones.get(1).staffStep()));
    }

    private List<ScoreNoteEvent> crosses(int count, boolean corroborate) {
        var heads = new ArrayList<ClosedSixteenthDyads.Head>();
        var notes = new ArrayList<ScoreNoteEvent>();
        for(int i=0;i<8;i++) {
            int x=85+70*i;
            for(int j=0;j<2;j++) {
                int y=64+16*j;
                var n=new ScoreNoteEvent(0,x/(float)W,5-2*j,0,2,y/(float)H,
                        false,0,2,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,0,1,0,0,30);
                heads.add(new ClosedSixteenthDyads.Head(notes.size(),n,x,y));
                notes.add(n);
            }
            if(i<count) {
                for (int a=-6; a<=6; a++) for (int b=-6; b<=6; b++)
                    if(Math.abs(Math.abs(a)-Math.abs(b))<=2) box(x-22+a,64+b,1,1,3);
            }
        }
        ClosedDoubleSharpBeams.restoreSpacedCrosses(List.of(heads),raw,corroborate?raw.clone():new byte[W*H],
                W,H,notes,new ArrayList<>());
        return notes;
    }

    @Test public void independentCrossesBelongToTheAlignedHead() {
        var notes=crosses(4,true);
        for(int i=0;i<16;i++) assertEquals(i<8 && i%2==0 ? ScoreNoteEvent.ACCIDENTAL_DOUBLE_SHARP
                : ScoreNoteEvent.ACCIDENTAL_FROM_KEY,notes.get(i).writtenAccidental());
    }

    @Test public void loneOrUncorroboratedCrossIsInsufficient() {
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY,crosses(1,true).get(0).writtenAccidental());
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY,crosses(4,false).get(0).writtenAccidental());
    }
    @Test public void oneOtherThirdDoesNotJustifySplittingAColumn() {
        dyad(140,false);
        dyad(380,true);
        var notes=OmrScoreInterpreter.extract(labels,raw,W,H,List.of(new MeasureRegion(.1f,.9f,.03f,.93f)));
        assertEquals(1, notes.stream().filter(n -> n.staffIndex()==0 && n.positionInMeasure()>.53f).count());
    }

    private static ScoreNoteEvent tone(int x,int y,int step,int staff) {
        return new ScoreNoteEvent(0,x/(float)W,step,staff,2,y/(float)H,false,0,2,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY,0,1,0,0,staff==0?30:18);
    }

    @Test public void keepSolidThirdWhileRejectingNumeralsOverACompleteLine() {
        var notes = new ArrayList<ScoreNoteEvent>();
        var bar = List.of(new MeasureRegion(0,1,0,1));
        var staffs = List.of(new PlayingTechniqueDetector.Staff(186,250,16,1,2));
        for (int i=0; i<16; i++) {
            int x=44+i*39;
            notes.add(tone(x,64,5,0));
            notes.add(tone(x,80,3,0));
            if(i%2==0) {
                box(x-9,226,19,15,2);
                notes.add(tone(x,233,2,1));
            }
        }
        var extra = tone(44,194,7,1);
        notes.add(extra);
        box(41,186,7,16,3);
        var clean = FingeringAnnotationFilter.alignedFingeringInk(staffs,bar,notes,raw,raw.clone(),W,H);
        assertEquals(notes.size()-1,clean.size());
        assertFalse(clean.contains(extra));
        box(35,187,19,15,2);
        assertSame(notes,FingeringAnnotationFilter.alignedFingeringInk(staffs,bar,notes,raw,raw.clone(),W,H));
    }

    private void sharp(int x, int y) {
        box(x - 5, y - 14, 3, 34, 3);
        box(x + 3, y - 20, 3, 34, 3);
        for (int dx = -7; dx <= 7; dx++) {
            int cy = y - Math.round(.5f * dx);
            box(x + dx, cy - 8, 1, 5, 3);
            box(x + dx, cy + 4, 1, 5, 3);
        }
    }

    @Test public void twoPrintedSharpsRemainIndependentOfEarlierCrosses() {
        Arrays.fill(raw, (byte) 255);
        int x = 85 + 70 * 5;
        sharp(x - 39, 80);
        sharp(x - 21, 64);
        var notes = crosses(4, true);
        assertEquals(ScoreNoteEvent.ACCIDENTAL_SHARP, notes.get(10).writtenAccidental());
        assertEquals(ScoreNoteEvent.ACCIDENTAL_SHARP, notes.get(11).writtenAccidental());
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY, notes.get(13).writtenAccidental());
    }

    @Test public void aSingleRailDoesNotCancelADoubleSharp() {
        Arrays.fill(raw, (byte) 255);
        int x = 85 + 70 * 5;
        box(x - 39, 61, 3, 36, 3);
        var notes = crosses(4, true);
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY, notes.get(11).writtenAccidental());
    }
}
