// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class IsolatedLedgerApertureTest {
    private static final int W = 160;
    private static byte[] ruled(boolean opening) {
        byte[] ink = new byte[W*W];
        Arrays.fill(ink, (byte) 240);
        for (int y = 50; y <= 69; y++) Arrays.fill(ink, y*W+70, y*W+92, (byte) 30);
        for (int line : new int[]{60,80})
            for (int y = line-1; y <= line+1; y++)
                Arrays.fill(ink, y*W+62, y*W+99, (byte) 30);
        if (opening)
            for (int y=53; y<57; y++) Arrays.fill(ink,y*W+84,y*W+88,(byte)205);
        return ink;
    }
    @Test public void requiresEnclosedUpperPocketAndSecondLedgerInBothViews() {
        byte[] a = ruled(true), b = a.clone();
        assertTrue(OmrScoreInterpreter.pairedLedgerPocket(a,b,W,80,60,20));
        assertFalse(OmrScoreInterpreter.pairedLedgerPocket(a,ruled(false),W,80,60,20));
        Arrays.fill(b,78*W,82*W,(byte)240);
        assertFalse(OmrScoreInterpreter.pairedLedgerPocket(a,b,W,80,60,20));
        for (int y=53; y<57; y++) Arrays.fill(a,y*W+86,y*W+99,(byte)205);
        assertFalse(OmrScoreInterpreter.pairedLedgerPocket(a,a.clone(),W,80,60,20));
    }
    private static boolean borrowed(int step, float x, float y, int direction, double duration) {
        var bars = List.of(new MeasureRegion(.1f,.9f,.2f,.4f,0),new MeasureRegion(.3f,.7f,.45f,.7f,0));
        var n = new ScoreNoteEvent(1,x,step,0,1,y,false,0,0).withStemDirection(direction);
        var r = new ScoreRestEvent(0,.5f,.47f,.11f,0,1,duration);
        return SixteenthRestDetector.belongsToLowerLedger(r,List.of(n),bars,400,400,20);
    }
    @Test public void anotherSystemNeedsDirectSpatialOverlap() {
        assertTrue(borrowed(14,.5f,.44f,-1,.25));
        assertTrue(borrowed(13,.5f,.44f,0,.25));
        assertFalse(borrowed(13,.5f,.47f,0,.25));
        assertFalse(borrowed(14,.61f,.44f,-1,.25));
        assertFalse(borrowed(14,.5f,.56f,-1,.25));
        assertFalse(borrowed(8,.5f,.44f,-1,.25));
        assertFalse(borrowed(14,.5f,.44f,-1,.5));
    }
}
