// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class IsolatedOctaveTest {
    private static final int W = 300, H = 450;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(80,160,20,0,2),
            new PlayingTechniqueDetector.Staff(220,300,20,1,2));

    @Test public void twoCountersAndArchMustBothBeVisible() {
        var low = new ScoreNoteEvent(0,.5f,-6,1,2,360f/H,false,0,0,2,2).withStemDirection(1);
        var dot = new ScoreNoteEvent(0,.5f,6,1,2,240f/H,false,0,3,2,0);
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),List.of(low,dot));
        var g = new byte[W*H];
        Arrays.fill(g,(byte)255);
        for (int y=384;y<403;y++) for (int x=143;x<=157;x++)
            if (x<146 || x>154 || y<387 || y>399 || Math.abs(y-393)<=1) g[y*W+x]=0;
        assertSame(page,LedgerOctaveHeads.apply(page,g,W,H,STAFFS));
        for (int y=218;y<=240;y++) for (int x=128;x<=172;x++) {
            double r = Math.hypot(x-150,y-240);
            if (r<=5 || r>=17 && r<=22) g[y*W+x]=0;
        }
        var fixed = LedgerOctaveHeads.apply(page,g,W,H,STAFFS);
        assertEquals(1,fixed.notes().size());
        assertEquals(-1,fixed.notes().get(0).octaveShift());
        for (int y=384;y<394;y++) Arrays.fill(g,y*W+143,y*W+158,(byte)0);
        assertSame(page,LedgerOctaveHeads.apply(page,g,W,H,STAFFS));
    }
}
