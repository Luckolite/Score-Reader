// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public final class EnsemblePhotoTest {
    @Test public void bothBowlsNeedOpenCountersAndABoundedSpine() {
        byte[] gray = new byte[120 * 120];
        Arrays.fill(gray, (byte) 215);
        for (int y = 24; y <= 96; y++) gray[y * 120 + 30] = 42;
        for (int y : new int[]{33,87}) {
            gray[y*120+56] = 70;
            gray[y*120+78] = 80;
        }
        assertTrue(OmrScoreInterpreter.pairedBowls(gray,120,120,30,60,20));
        gray[87*120+69] = 55;
        assertFalse(OmrScoreInterpreter.pairedBowls(gray,120,120,30,60,20));
        assertFalse(OmrScoreInterpreter.pairedBowls(gray,120,120,90,60,20));
    }

    @Test public void repeatedHeaderNeedsInkAndMatchingShape() {
        byte[] gray = new byte[120 * 200];
        Arrays.fill(gray, (byte) 225);
        assertFalse(OmrScoreInterpreter.sameHeaderMark(gray,120,200,40,50,150,16));
        for (int center : new int[]{50,152})
            for (int y = center-16; y <= center+16; y++)
                Arrays.fill(gray, y*120+34, y*120+47, (byte) 55);
        assertTrue(OmrScoreInterpreter.sameHeaderMark(gray,120,200,40,50,150,16));
        Arrays.fill(gray,120*100,gray.length,(byte)225);
        assertFalse(OmrScoreInterpreter.sameHeaderMark(gray,120,200,40,50,150,16));
    }

    @Test public void staffLineAndLocalHeadDoNotMakeAContinuousBeam() {
        byte[] gray = new byte[120 * 100];
        Arrays.fill(gray, (byte) 210);
        Arrays.fill(gray, 50*120, 51*120, (byte) 45);
        for (int y=42; y<=58; y++) Arrays.fill(gray,y*120+50,y*120+70,(byte) 35);
        assertFalse(OmrScoreInterpreter.continuousBeam(gray,120,100,60,50,16));
        for (int y=47; y<=53; y++) Arrays.fill(gray,y*120+15,y*120+105,(byte) 75);
        assertTrue(OmrScoreInterpreter.continuousBeam(gray,120,100,60,50,16));
        assertFalse(OmrScoreInterpreter.continuousBeam(gray,120,100,6,50,16));
    }

    @Test public void threeDistinctBeamsRequireThreeDarkCenters() {
        byte[] gray = new byte[100 * 180];
        Arrays.fill(gray, (byte) 200);
        for (int dy : new int[]{32,44,56}) {
            for (int y=90-dy-3; y<=90-dy+3; y++)
                Arrays.fill(gray,y*100+30,y*100+70,(byte) 65);
            assertEquals(dy == 56, OmrScoreInterpreter.threePrintedBeams(gray,100,180,50,90,16,1));
        }
        assertFalse(OmrScoreInterpreter.threePrintedBeams(gray,100,180,50,90,16,-1));
    }
}
