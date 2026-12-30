// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class UntrackedEndingTest {
    private static final int W=980, H=360, EDGE=680, END=872;
    private static int floor(int x) {
        return 180 + Math.round((x - W / 2) * .12f);
    }

    private static void bar(byte[] ink, int x) {
        for (int y=floor(x)-48; y<=floor(x); y++)
            for (int dx=-1; dx<=1; dx++) ink[y*W+x+dx]=15;
    }

    private static int recover(boolean closed, boolean heads, boolean both, int interior) throws Exception {
        var ink=new byte[W*H];
        var labels=new byte[W*H];
        Arrays.fill(ink, (byte)235);
        for (int x=40; x<=END; x++)
            for (int row=0; row<5; row++)
                for (int dy=0; dy<=1; dy++) ink[(floor(x)-row*12+dy)*W+x]=30;
        bar(ink,494);
        bar(ink,626);
        if (interior > 0) bar(ink,interior);
        if (heads) for (int x : new int[]{711,807})
            for (int dx=-7; dx<=7; dx++) for (int dy=-5; dy<=5; dy++) {
                if (dx*dx+dy*dy*2>50) continue;
                int at=(floor(x)-18+dy)*W+x+dx;
                labels[at]=2;
                ink[at]=15;
            }
        var raw=ink.clone();
        if (closed) {
            bar(ink,END);
            if (both) bar(raw,END);
        }
        var staff=new OmrMeasurePostProcessor.StaffRun(132,180,12,40,EDGE,
                List.of(50,150,260,370,494,626,EDGE),.12f);
        var rows=new ArrayList<>(List.of(new OmrMeasurePostProcessor.SystemRun(staff)));
        var method=OmrMeasurePostProcessor.class.getDeclaredMethod("recoverShortDisplacedClosingRules",
                List.class,byte[].class,byte[].class,byte[].class,int.class,int.class,SelectedMeasureOrigins.class);
        method.setAccessible(true);
        method.invoke(null,rows,labels,ink,raw,W,H,new SelectedMeasureOrigins());
        var cuts=rows.get(0).boundaries;
        assertEquals(7,cuts.size());
        return cuts.get(6);
    }

    @Test public void requireBothAnchorsAndPrintedEnding() throws Exception {
        assertEquals(END,recover(true,true,true,0),2);
    }

    @Test public void missingOrSinglePlaneClosingCannotExtend() throws Exception {
        assertEquals(EDGE,recover(false,true,true,0));
        assertEquals(EDGE,recover(true,true,false,0));
    }

    @Test public void noExtensionAcrossAnotherBarOrBlankRules() throws Exception {
        assertEquals(EDGE,recover(true,false,true,0));
        assertEquals(EDGE,recover(true,true,true,752));
        assertEquals(EDGE,recover(true,true,true,EDGE));
    }
    private static float[] ledger(int direction, int halfLength, boolean both, float distance) throws Exception {
        int w = 120, h = 180;
        byte[] ink = new byte[w * h];
        Arrays.fill(ink, (byte)225);
        int edge = direction > 0 ? 110 : 62;
        int y = edge + direction * 15;
        var raw = ink.clone();
        for (int dx = -halfLength; dx <= halfLength; dx++) {
            int at = (y + Math.round(.24f * dx)) * w + 60 + dx;
            ink[at] = 15;
            if (both) raw[at] = 15;
        }
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var constructor = type.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        float center = edge + direction * distance;
        var head = constructor.newInstance(128, 52, 68, (int)center - 5, (int)center + 5, 60f, center);
        var track = StaffPitchTrack.linear(w, 110, 12, .24f);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("closingLedgerSpace", byte[].class,
                byte[].class, int.class, int.class, type, float[].class, StaffPitchTrack.class);
        method.setAccessible(true);
        return (float[])method.invoke(null, raw, ink, w, h, head, new float[]{110, 12}, track);
    }

    @Test public void shortLedgerRefinesBothOuterSpaces() throws Exception {
        for (int direction : new int[]{-1, 1}) {
            assertArrayEquals(new float[]{110 + direction * 3, 12}, ledger(direction, 9, true, 21), .01f);
            assertNull(ledger(direction, 9, false, 21));
            assertNull(ledger(direction, 30, true, 21));
            assertNull(ledger(direction, 9, true, 15));
        }
    }
}
