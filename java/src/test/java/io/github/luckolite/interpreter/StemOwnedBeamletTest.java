// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public class StemOwnedBeamletTest {
    private static final int WIDTH = 100, HEIGHT = 150, X = 50, TIP = 75, GAP = 16;

    private byte[] drawing(int slopeSign, int direction, int beamletStart, int beamletEnd) {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 255);
        for (int dx = -32; dx <= 32; dx++) {
            int distance = 5 + Math.round(dx * slopeSign * .24f);
            for (int thickness = -4; thickness <= 4; thickness++) {
                paint(gray, X + dx, distance + thickness, direction);
                if (dx >= beamletStart && dx <= beamletEnd)
                    paint(gray, X + dx, distance + thickness + 13, direction);
            }
        }
        for (int d = 0; d < 55; d++) paint(gray, X, d, direction);
        return gray;
    }

    private void paint(byte[] gray, int x, int distance, int direction) {
        gray[(TIP - direction * distance) * WIDTH + x] = 0;
    }

    @Test
    public void ownsShortSecondaryBeamletOnEitherStemDirection() {
        for (int direction : new int[] {-1, 1}) {
            for (int slope : new int[] {-1, 1}) {
                assertTrue(StemOwnedBeamlet.proves(
                        drawing(slope, direction, -12, 0), WIDTH, HEIGHT,
                        new int[] {X, TIP, direction}, GAP));
            }
        }
    }

    @Test
    public void terminalHookNeedsClearPaperAndContinuousPrimary() {
        for (int direction : new int[] {-1, 1}) {
            for (int side : new int[] {-1, 1}) {
                int[] shaft = {X, TIP, direction};
                byte[] gray = drawing(side, direction, Math.min(0, side * 12), Math.max(0, side * 12));
                for (int y = 0; y < HEIGHT; y++)
                    for (int dx = 1; dx <= 32; dx++) gray[y * WIDTH + X - side * dx] = (byte) 255;
                assertTrue(StemOwnedBeamlet.proves(gray, WIDTH, HEIGHT, shaft, GAP));
                paint(gray, X - side * 8, 6, direction);
                assertFalse(StemOwnedBeamlet.proves(gray, WIDTH, HEIGHT, shaft, GAP));
                gray[(TIP - direction * 6) * WIDTH + X - side * 8] = (byte) 255;
                for (int y = 0; y < HEIGHT; y++) gray[y * WIDTH + X + side * 14] = (byte) 255;
                assertFalse(StemOwnedBeamlet.proves(gray, WIDTH, HEIGHT, shaft, GAP));
            }
        }
    }

    @Test
    public void refusesDetachedInkAndAThinStaffRule() {
        var shaft = new int[] {X, TIP, 1};
        assertFalse(StemOwnedBeamlet.proves(drawing(1, 1, -12, -3), WIDTH, HEIGHT, shaft, GAP));
        byte[] ruled = drawing(1, 1, 1, 0);
        for (int x = 12; x < 90; x++) {
            paint(ruled, x, 17, 1);
            paint(ruled, x, 18, 1);
        }
        assertFalse(StemOwnedBeamlet.proves(ruled, WIDTH, HEIGHT, shaft, GAP));
    }

    @Test
    public void terminalHookFlattensOnlyTheInsideOfACrossedRule() throws Exception {
        var probe = OmrScoreInterpreter.class.getDeclaredMethod("terminalHookOnRule",
                byte[].class, byte[].class, int.class, int.class, float.class, int[].class);
        probe.setAccessible(true);
        int w = 170, h = 120;
        byte[] ink = new byte[w * h];
        Arrays.fill(ink, (byte) 255);
        for (int y = 30; y <= 38; y++) Arrays.fill(ink, y * w + 38, y * w + 91, (byte) 26);
        for (int y = 43; y <= 51; y++) Arrays.fill(ink, y * w + 78, y * w + 91, (byte) 26);
        for (int y = 30; y <= 85; y++) ink[y * w + 90] = 30;
        for (int y = 50; y <= 52; y++) Arrays.fill(ink, y * w, (y + 1) * w, (byte) 66);
        int[] mark = {1, 1, 51, 90, 30, -1};
        byte[] source = ink.clone();
        assertTrue((boolean) probe.invoke(null, ink, source, w, h, 16f, mark));
        Arrays.fill(source, 47 * w + 91, 47 * w + 104, (byte) 26);
        assertFalse((boolean) probe.invoke(null, ink, source, w, h, 16f, mark));
        Arrays.fill(ink, 50 * w, 53 * w, (byte) 255);
        assertFalse((boolean) probe.invoke(null, ink, ink.clone(), w, h, 16f, mark));
    }

    @Test public void clippedStemNeedsTwoContinuousRailsInBothPlanes() {
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        int seam = TIP - 8;
        for (int y = seam - 12; y <= seam + 12; y++) {
            if (Math.abs(y - seam) < 2) continue;
            Arrays.fill(ink, y * WIDTH + X - 30, y * WIDTH + X, (byte) 20);
        }
        assertTrue(StemOwnedBeamlet.clippedPair(ink, ink.clone(), WIDTH, HEIGHT, X, TIP, GAP));
        assertFalse(StemOwnedBeamlet.clippedPair(ink, null, WIDTH, HEIGHT, X, TIP, GAP));
        assertFalse(StemOwnedBeamlet.clippedPair(ink, ink, WIDTH, HEIGHT, X, TIP, GAP));
        var broken = ink.clone();
        for (int y = seam - 12; y < seam; y++) broken[y * WIDTH + X - 12] = (byte) 255;
        assertFalse(StemOwnedBeamlet.clippedPair(ink, broken, WIDTH, HEIGHT, X, TIP, GAP));
        var single = ink.clone();
        Arrays.fill(single, 0, seam * WIDTH, (byte) 255);
        assertFalse(StemOwnedBeamlet.clippedPair(single, single.clone(), WIDTH, HEIGHT, X, TIP, GAP));
        for (int y = seam - 1; y <= seam + 1; y++)
            Arrays.fill(ink, y * WIDTH + X - 30, y * WIDTH + X, (byte) 20);
        assertFalse(StemOwnedBeamlet.clippedPair(ink, ink.clone(), WIDTH, HEIGHT, X, TIP, GAP));
    }

    @Test
    public void extendedShaftNeedsSeparateClosedRails() throws Exception {
        var test = OmrScoreInterpreter.class.getDeclaredMethod("closedDownstemRibbon",
                byte[].class, int.class, int.class, int.class, int.class, int.class, float.class, int.class);
        test.setAccessible(true);
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 255);
        for (int center : new int[]{62, 75})
            for (int y = center - 3; y <= center + 3; y++)
                Arrays.fill(gray, y * WIDTH + 30, y * WIDTH + 69, (byte) 22);
        assertTrue((boolean) test.invoke(null, gray, WIDTH, HEIGHT, 30, 68, 81, 16f, 45));
        gray[75 * WIDTH + 77] = 19;
        assertFalse((boolean) test.invoke(null, gray, WIDTH, HEIGHT, 30, 68, 81, 16f, 45));
        gray[75 * WIDTH + 77] = (byte) 255;
        for (int y = 65; y <= 72; y++) Arrays.fill(gray, y * WIDTH + 30, y * WIDTH + 69, (byte) 22);
        assertFalse((boolean) test.invoke(null, gray, WIDTH, HEIGHT, 30, 68, 81, 16f, 45));
    }

    @Test public void opposedHooksNeedTwoSeparatedCoresAndAnOpenMiddle() {
        int[] left = {20, 50, -1}, mid = {50, 50, -1}, right = {80, 50, -1};
        for (int mode = 0; mode < 5; mode++) {
            byte[] ink = new byte[WIDTH*HEIGHT];
            Arrays.fill(ink, (byte)171);
            for (int y = 51; y <= 57; y++) Arrays.fill(ink, y*WIDTH+20, y*WIDTH+81, (byte)38);
            for (int y = 60; y <= 67; y++) {
                if (mode != 1) Arrays.fill(ink, y*WIDTH+20, y*WIDTH+29, (byte)38);
                if (mode != 2) Arrays.fill(ink, y*WIDTH+72, y*WIDTH+81, (byte)38);
                if (mode == 3) Arrays.fill(ink, y*WIDTH+20, y*WIDTH+81, (byte)38);
            }
            for (int y = 58; y <= 59; y++) Arrays.fill(ink, y*WIDTH+72, y*WIDTH+81, (byte)(mode == 4 ? 42 : 118));
            boolean proved = StemOwnedBeamlet.oppositeHooks(ink,WIDTH,HEIGHT,left,mid,right,12);
            if (mode == 0) assertTrue(proved);
            else assertFalse(proved);
        }
    }

    @Test public void downwardTerminalNeedsAnAttachedPairClearOfTheHead() {
        var stem = new ObservedStaffRuleFringe.Observation();
        stem.stemX = X;
        stem.stemEnd = TIP;
        stem.valid = stem.attached = true;
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 245);
        for (int y = TIP - 20; y <= TIP + 4; y++) {
            if (Math.abs(y - TIP + 8) >= 2)
                Arrays.fill(ink, y * WIDTH + X - 30, y * WIDTH + X, (byte) 20);
        }
        for (int y = 25; y <= TIP; y++) ink[y * WIDTH + X] = 20;
        assertTrue(StemOwnedBeamlet.terminalPair(ink, ink.clone(), WIDTH, HEIGHT, stem, X+9, 25, GAP));
        assertFalse(StemOwnedBeamlet.terminalPair(ink, ink.clone(), WIDTH, HEIGHT, stem, X+9, 52, GAP));
        stem.attached = false;
        assertFalse(StemOwnedBeamlet.terminalPair(ink, ink.clone(), WIDTH, HEIGHT, stem, X+9, 25, GAP));
        stem.attached = true;
        Arrays.fill(ink, (TIP-20)*WIDTH, (TIP-12)*WIDTH, (byte) 245);
        assertFalse(StemOwnedBeamlet.terminalPair(ink, ink.clone(), WIDTH, HEIGHT, stem, X+9, 25, GAP));
    }

    @Test public void tiltedShaftRequiresCorroboratedSingleReturn() {
        byte[] ink = new byte[160 * 160];
        Arrays.fill(ink, (byte) 255);
        for (int y = 1; y < 62; y++)
            for (int x = 7; x <= 9; x++)
                ink[(100 - y + Math.round(.125f * x)) * 160 + 70 + x + Math.round(.125f * y)] = 0;
        assertTrue(StemStrokeEvidence.tiltedLedgerStem(ink, ink.clone(), 160, 160, 70, 100, 68, 16, .125f) == 0);
        byte[] beam = ink.clone();
        for (int y = 56; y <= 65; y++)
            for (int x = -28; x <= 7; x++)
                beam[(100 - y + Math.round(.125f * x)) * 160 + 70 + x + Math.round(.125f * y)] = 0;
        assertTrue(StemStrokeEvidence.tiltedLedgerStem(beam, beam.clone(), 160, 160, 70, 100, 68, 16, .125f) < 0);
        byte[] plain = ink.clone();
        for (int y = 18; y < 46; y++)
            for (int x = 19; x <= 22; x++)
                ink[(100 - y + Math.round(.125f * x)) * 160 + 70 + x + Math.round(.125f * y)] = 0;
        assertTrue(StemStrokeEvidence.tiltedLedgerStem(ink, ink.clone(), 160, 160, 70, 100, 68, 16, .125f) == 1);
        assertTrue(StemStrokeEvidence.tiltedLedgerStem(ink, plain, 160, 160, 70, 100, 68, 16, .125f) < 0);
    }

    @Test public void singleReturnOnBowedRulesNeedsOneRootAndTwoCleanSpaces() {
        byte[] ink = new byte[160 * 160];
        Arrays.fill(ink, (byte) 255);
        for (int rise = 1; rise < 60; rise++)
            for (int x = 7; x <= 10; x++)
                ink[(108 - rise + Math.round(-.2f * x)) * 160 + 70 + x] = 0;
        for (int rise = 8; rise <= 72; rise += 16)
            for (int x = -24; x <= 36; x++)
                ink[(108 - rise + Math.round(-.2f * x)) * 160 + 70 + x] = 0;
        byte[] bare = ink.clone();
        for (int rise = 12; rise < 41; rise++)
            for (int x = 19; x <= 22; x++)
                ink[(108 - rise + Math.round(-.2f * x)) * 160 + 70 + x] = 0;
        assertTrue(StemStrokeEvidence.singleSpaceFlag(ink, ink.clone(), 160, 160, 70, 108, 16, -.2f, 0));
        assertFalse(StemStrokeEvidence.singleSpaceFlag(ink, bare, 160, 160, 70, 108, 16, -.2f, 0));
        assertFalse(StemStrokeEvidence.singleSpaceFlag(ink, ink.clone(), 160, 160, 70, 108, 16, 0, 0));
        for (int rise = 28; rise <= 36; rise++)
            for (int x = 10; x <= 19; x++)
                ink[(108 - rise + Math.round(-.2f * x)) * 160 + 70 + x] = 0;
        assertFalse(StemStrokeEvidence.singleSpaceFlag(ink, ink.clone(), 160, 160, 70, 108, 16, -.2f, 0));
    }

    @Test public void crossingRulesMustLeaveAFreeReturnInsideTheFlag() {
        int w=120, h=120, x=48, top=28;
        byte[] ink=new byte[w*h];
        Arrays.fill(ink,(byte)235);
        for(int y=0;y<50;y++) {
            int at=(top+y)*w+x;
            Arrays.fill(ink,at-1,at+2,(byte)18);
            if(y<=3 || y>=15 && y<=18 || y>=30 && y<=33)
                Arrays.fill(ink,at-22,at+25,(byte)18);
            if(y>=12 && y<=14) Arrays.fill(ink,at+1,at+9,(byte)18);
            if(y>=19 && y<=44) Arrays.fill(ink,at+12,at+15,(byte)18);
        }
        byte[] raw=ink.clone();
        assertTrue(OmrScoreInterpreter.ruledFlagReturn(ink,raw,w,h,x,top,top+49,15));
        assertFalse(OmrScoreInterpreter.ruledFlagReturn(ink,ink,w,h,x,top,top+49,15));
        for (int y=22;y<30;y++) Arrays.fill(ink,(top+y)*w+x,(top+y)*w+x+13,(byte)18);
        assertFalse(OmrScoreInterpreter.ruledFlagReturn(ink,raw,w,h,x,top,top+49,15));
        assertFalse(OmrScoreInterpreter.ruledFlagReturn(raw,ink,w,h,x,top,top+49,15));
        Arrays.fill(ink,(byte)231);
        assertFalse(OmrScoreInterpreter.ruledFlagReturn(ink,raw,w,h,x,top,top+49,15));
    }
}
