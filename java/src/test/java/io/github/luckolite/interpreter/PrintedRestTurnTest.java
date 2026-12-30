// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class PrintedRestTurnTest {
    private static final int W = 200, H = 240, X = 100, Y = 120, GAP = 16;

    private static byte[] staff() {
        byte[] a = new byte[W * H];
        Arrays.fill(a, (byte) 233);
        for (int row = Y - 2 * GAP; row <= Y + 2 * GAP; row += GAP)
            for (int dy = -1; dy <= 1; dy++)
                Arrays.fill(a, (row + dy)*W + 10, (row + dy)*W + W - 10, (byte) 25);
        return a;
    }

    private static void band(byte[] a, int from, int to, int left, int right) {
        for (int row = Y + from; row <= Y + to; row++)
            Arrays.fill(a, row * W + X + left, row * W + X + right + 1, (byte) 8);
    }

    private static byte[] turns() {
        var a = staff();
        band(a,-23,-16, 1, 6);
        band(a,-15,-8, 0,11);
        band(a,-7,0,-4,6);
        band(a,1,8,2,6);
        band(a,9,16,-5,9);
        band(a,17,25,-4,1);
        return a;
    }

    @Test public void bothPlanesMustResolveTheTurnsAndNarrowNeck() {
        var a = turns();
        assertEquals(Y, RepeatedQuarterRestTurns.openingTurn(a,a.clone(),W,H,X,Y+16,GAP), 1f);
        var chord = staff();
        band(chord,-14,-2,-6,6);
        band(chord,1,16,-6,6);
        assertTrue(Float.isNaN(RepeatedQuarterRestTurns.openingTurn(a,chord,W,H,X,Y+16,GAP)));
        assertTrue(Float.isNaN(RepeatedQuarterRestTurns.openingTurn(chord,chord.clone(),W,H,X,Y+16,GAP)));
    }

    @Test public void outerRuleFlankCannotSuppressARealShaft() {
        var a = staff();
        band(a,32,40,-3,3);
        assertTrue(RepeatedQuarterRestTurns.hangingSpeck(a,a.clone(),W,H,X,Y+37,GAP));
        var dot = staff();
        band(dot,36,40,-3,3);
        assertFalse(RepeatedQuarterRestTurns.hangingSpeck(dot,dot.clone(),W,H,X,Y+37,GAP));
        band(a,36,80,2,3);
        assertFalse(RepeatedQuarterRestTurns.hangingSpeck(a,a.clone(),W,H,X,Y+37,GAP));
    }
}
