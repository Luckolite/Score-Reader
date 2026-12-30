// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class PairedSextupletClockTest {
    private static final int W=580, H=320, GAP=12;
    private final byte[] gray = new byte[W*H];

    private void six(int x, int y) {
        // Hand-drawn italic hook closing into one lower bowl.
        String[] shape = {
                "       ####", "     ######", "    ###  ##", "   ###",
                "  ###", " ###", " ###  ###", " ##########",
                " ###    ###", "###     ###", "###    ###", "###    ###",
                "###   ###", "###  ###", " ######", "  ####"
        };
        for (int i=0; i<shape.length; i++)
            for (int j=0; j<shape[i].length(); j++)
                if (shape[i].charAt(j)=='#') gray[(y+i)*W+x+j]=0;
    }

    private List<ScoreNoteEvent> read(int copies, boolean complete) {
        Arrays.fill(gray,(byte)255);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i=0; i<12; i++) {
            if (!complete && i==5) continue;
            int x = 75 + i*32;
            for (int voice=0; voice<2; voice++) {
                if (voice==1 && i==1) continue;
                for (int delta : new int[]{0,24}) {
                    int y=72+voice*120+delta;
                    for(int row=y-4; row<=y+4; row++) Arrays.fill(gray,row*W+x-6,row*W+x+7,(byte)0);
                    notes.add(new ScoreNoteEvent(0, (float)x/W, 6-delta/6, voice, 2, (float)y/H,
                            false, 0, voice==1 && i==0 ? 1 : 2));
                }
            }
        }
        if (copies>0) six(145,121);
        if (copies>1) six(149,148);
        var measures = List.of(new MeasureRegion(0,1,.1f,.9f));
        var staffs = List.of(new PlayingTechniqueDetector.Staff(60,108,GAP,0,2),
                new PlayingTechniqueDetector.Staff(180,228,GAP,1,2));
        return CrossStaffSextuplets.read(notes, List.of(), measures,
                List.of(new ScoreMeterChange(0,2,4)), staffs, gray, W, H).notes();
    }

    @Test public void aDoubledOpeningSlotRetainsItsEighth() {
        var notes = read(2,true);
        assertEquals(46, notes.size());
        assertTrue(notes.stream().allMatch(n -> n.tupletDivisor()==6 && n.tupletNormalNotes()==4));
        assertEquals(2,notes.stream().filter(n -> n.beamCount()==1).count());
    }

    @Test public void onePrintedNumberDoesNotEstablishTheSharedClock() {
        assertTrue(read(1,true).stream().allMatch(n -> n.tupletDivisor()==1));
    }

    @Test public void aGapInBothHandsDoesNotProveACompletePulse() {
        assertTrue(read(2,false).stream().allMatch(n -> n.tupletDivisor()==1));
    }
}
