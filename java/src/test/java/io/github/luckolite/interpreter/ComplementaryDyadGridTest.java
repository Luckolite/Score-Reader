// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class ComplementaryDyadGridTest {
    private static final int W=600, H=400;
    private boolean close(int shift, int misplaced, boolean extraDot) {
        var heads = new ArrayList<ClosedSixteenthDyads.Head>();
        var result = new ArrayList<ScoreNoteEvent>();
        var rests = new ArrayList<ScoreRestEvent>();
        for (int i=0; i<8; i++) for (int part=0; part<2; part++) {
            int x = 92+i*55;
            if (part==0 && (i==2 || i==6)) {
                rests.add(new ScoreRestEvent(0,(float)(x+shift)/W,.22f,30f/H,part,2,.25));
                continue;
            }
            for (int step : new int[]{2,6}) {
                int y = 100+part*150-step*6;
                int dots = part==0 && (i==0 || extraDot && i==3) ? 1 : 0;
                int beam = part==1 && i==0 ? 3 : part==0 && i==3 ? 1 : 2;
                if (part==1 && i==5) x+=misplaced;
                var note = new ScoreNoteEvent(0,(float)x/W,step,part,2,(float)y/H,false,dots,beam);
                heads.add(new ClosedSixteenthDyads.Head(result.size(),note,x,y));
                result.add(note);
            }
        }
        var ink = new ClosedSixteenthDyads.Ink(new byte[W*H],W,H);
        boolean corrected = ClosedSixteenthDyads.closeAgainstRests(heads,rests,8,
                new MeasureRegion(0,1,0,1),ink,result);
        if (corrected) assertTrue(result.stream().allMatch(n -> n.augmentationDots()==0 && n.beamCount()==2));
        else assertTrue(result.stream().anyMatch(n -> n.augmentationDots()==1));
        return corrected;
    }

    @Test public void restsAndMatchingAttacksCompleteTheGrid() { assertTrue(close(3,0,false)); }
    @Test public void offbeatRestsPreserveTheOriginal() { assertFalse(close(20,0,false)); }
    @Test public void displacedBassNotesAreNotASecondWitness() { assertFalse(close(0,14,false)); }
    @Test public void repeatedDotsCannotBeOverruled() { assertFalse(close(0,0,true)); }
}
