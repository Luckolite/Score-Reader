// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class PedalTailTest {
    private static byte[] paper(int w, int h) {
        byte[] a = new byte[w*h];
        Arrays.fill(a,(byte)255);
        return a;
    }

    private static void box(byte[] a, int x, int y, int w, int h) {
        for (int j=y; j<y+h; j++) Arrays.fill(a,j*52+x,j*52+x+w,(byte)0);
    }

    private static void stamp(byte[] source, byte[] page, int x) {
        for (int y=0; y<32; y++) System.arraycopy(source,52*y,page,400*(90+y)+x,52);
    }

    @Test public void lowerLoopNeedsSeparateMatchingWordAndTwoCounters() {
        byte[] down = paper(52,32);
        box(down,0,0,22,3);
        box(down,0,10,22,3);
        for (int x : new int[]{0,10,19}) box(down,x,0,3,13);
        box(down,10,10,4,20);
        box(down,5,28,47,4);
        box(down,20,18,4,10);
        box(down,20,17,10,3);
        box(down,35,18,3,10);
        box(down,35,15,12,3);
        box(down,44,9,3,20);
        byte[] up = paper(52,32);
        box(up,24,0,4,32);
        box(up,8,14,36,4);
        var detector = new PrintedPedalGlyphs(down,52,32,up,52,32);
        var staff = new PlayingTechniqueDetector.Staff(2,66,16,1,2);
        var bars = List.of(new MeasureRegion(0,1,0,1));
        byte[] page = paper(400,160);
        stamp(down,page,40);
        assertNull(detector.repeatedPedalTail(page,400,160,80,113,staff,bars));
        stamp(down,page,244);
        assertNotNull(detector.repeatedPedalTail(page,400,160,80,113,staff,bars));
        assertNull(detector.repeatedPedalTail(page,400,160,55,113,staff,bars));
        box(down,0,0,22,13);
        stamp(down,page,244);
        assertNull(detector.repeatedPedalTail(page,400,160,80,113,staff,bars));
    }
}
