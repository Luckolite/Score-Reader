// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.lang.reflect.*;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Independent five-line staves on an original synthetic curled page. */
public class BowedStaffPairTest {
    private static final int W = 1280, H = 620;

    private static Object construct(String name, Object... args) throws Exception {
        var c =
                Class.forName(OmrScoreInterpreter.class.getName() + "$" + name)
                        .getDeclaredConstructors()[0];
        c.setAccessible(true);
        return c.newInstance(args);
    }

    private static Object call(String name, Object... args) throws Exception {
        for (var m : ScoreMethodLookup.in(LedgerPitchCorrection.class, StaffHeadAssignment.class).getDeclaredMethods())
            if (m.getName().equals(name) && m.getParameterCount() == args.length) {
                m.setAccessible(true);
                return m.invoke(null, args);
            }
        throw new NoSuchMethodException(name);
    }


    private final byte[] ink = new byte[W * H];
    private final OmrScoreInterpreter.Staff top = staff(240, 0);
    private final OmrScoreInterpreter.Staff bottom = staff(440, 1);

    private static OmrScoreInterpreter.Staff staff(int y, int index) {
        var s = new OmrScoreInterpreter.Staff(y - 64, y, 16);
        s.index = index;
        s.count = 2;
        s.printedSlope = true;
        s.pitchTrack = StaffPitchTrack.linear(W, y, 16, 0);
        return s;
    }

    private static int shift(int x) {
        float delta = x - W * .5f;
        return Math.round(-.065f * delta - .000065f * delta * delta);
    }

    private void paint(boolean bend) {
        Arrays.fill(ink, (byte) 255);
        for (int x = 50; x < W - 50; x++)
            for (int y : new int[]{240, 440})
                for (int i = 0; i < 5; i++) {
                    int row = y - i * 16 + (bend ? shift(x) : 0);
                    for (int dy = -1; dy <= 1; dy++) ink[(row + dy) * W + x] = 0;
                }
    }

    private void read(byte[] source) throws Exception {
        call("followCurvedPairs", List.of(top, bottom), ink, source, W, H);
    }

    @Test
    public void bothPartsFollowThePrintedCurveWithoutChangingTheRoster() throws Exception {
        paint(true);
        read(ink.clone());
        assertNotNull(top.bowedPair);
        assertNotNull(bottom.bowedPair);
        assertEquals(240 + shift(1080), top.bowedPair.at(1080)[0], 1.5);
        assertEquals(440 + shift(1080), bottom.bowedPair.at(1080)[0], 1.5);
        assertEquals(0, top.index);
        assertEquals(1, bottom.index);
        assertFalse((boolean) call("curvedPairAt", top, 0f));
    }

    @Test
    public void anUnverifiedLowerStaffCannotMoveEitherPart() throws Exception {
        paint(true);
        byte[] original = ink.clone();
        Arrays.fill(original, W * 300, original.length, (byte) 255);
        read(original);
        assertNull(top.bowedPair);
        assertNull(bottom.bowedPair);
    }

    @Test
    public void keepStraightAndAlreadyVerifiedFrames() throws Exception {
        paint(false);
        read(ink.clone());
        assertNull(top.bowedPair);
        paint(true);
        bottom.pitchTrack = StaffPitchTrack.fromVerifiedSamples(
                List.of(new float[]{200, 440, 16}, new float[]{980, 440, 16}));
        read(ink.clone());
        assertNull(top.bowedPair);
        assertNull(bottom.bowedPair);
    }

    @Test
    public void rejectRepeatedImageAndCrossSystemNeighbors() throws Exception {
        paint(true);
        read(ink);
        assertNull(top.bowedPair);
        bottom.index = 0;
        read(ink.clone());
        assertNull(top.bowedPair);
    }

    private static Object head() throws Exception {
        return construct("Component", 192, 629, 651, 86, 102, 640f, 94f);
    }

    private void rail(int y, int radius) {
        for (int dy = -1; dy <= 1; dy++)
            for (int dx = -radius; dx <= radius; dx++)
                ink[(y + dy) * W + 640 + dx] = 25;
    }

    private void track() {
        Arrays.fill(ink, (byte) 145);
        top.bowedPair = StaffPitchTrack.fromVerifiedSamples(
                List.of(new float[]{200, 206, 16}, new float[]{980, 206, 16}));
    }

    @Test
    public void requireTheWholeShortLedgerChainOnBothImages() throws Exception {
        track();
        var local = new OmrScoreInterpreter.Staff(142, 206, 16);
        rail(110, 14);
        rail(126, 14);
        byte[] other = ink.clone();
        assertTrue((boolean) call("curvedLedgerChain", ink, other, W, H, head(), top, local));
        rail(110, 40);
        assertFalse((boolean) call("curvedLedgerChain", ink, other, W, H, head(), top, local));
        Arrays.fill(ink, (byte) 145);
        rail(126, 14);
        assertFalse((boolean) call("curvedLedgerChain", other, ink, W, H, head(), top, local));
    }

    @Test
    public void locateTheHeadRelativeToOneUnambiguousRail() throws Exception {
        track();
        rail(94, 15);
        assertEquals(10, call("firstShortRail", top, ink, W, H, head(), 16f));
        rail(102, 15);
        assertEquals(0, call("firstShortRail", top, ink, W, H, head(), 16f));
        track();
        rail(102, 15);
        assertEquals(11, call("firstShortRail", top, ink, W, H, head(), 16f));
    }

    @Test
    public void requireBothImagesForAnEntireRestBetweenTheRules() throws Exception {
        Arrays.fill(ink, (byte) 145);
        byte[] clean = new byte[ink.length];
        Arrays.fill(clean, (byte) 255);
        int x = 640, y = 174;
        for (int[] p : new int[][]{{-2,-26},{2,-21},{4,-12},{-3,-6},{1,5},{-8,9},{-5,21}}) {
            int at = (y + p[1]) * W + x + p[0];
            clean[at] = ink[at] = 20;
        }
        assertTrue((boolean) call("printedQuarterTurn", clean, ink, W, H, x, y, 16f));
        Arrays.fill(ink, (byte) 145);
        assertFalse((boolean) call("printedQuarterTurn", clean, ink, W, H, x, y, 16f));
        for (int j : new int[]{y-11, y+12})
            for (int dy = -8; dy <= 8; dy++)
                Arrays.fill(ink, (j + dy) * W + x - 8, (j + dy) * W + x + 9, (byte) 20);
        assertFalse((boolean) call("printedQuarterTurn", ink, ink.clone(), W, H, x, y, 16f));
    }

    @Test
    public void ignoreBlankPaperAndOpposingCurves() throws Exception {
        Arrays.fill(ink, (byte) 235);
        read(ink.clone());
        assertNull(top.bowedPair);
        paint(true);
        Arrays.fill(ink, W * 300, ink.length, (byte) 255);
        for (int x = 50; x < W - 50; x++)
            for (int i = 0; i < 5; i++)
                for (int dy = -1; dy <= 1; dy++)
                    ink[(440 - 16 * i - shift(x) + dy) * W + x] = 0;
        read(ink.clone());
        assertNull(bottom.bowedPair);
    }

    @Test public void continuationNeedsAllFiveRulesOnBothImages() {
        Arrays.fill(ink, (byte) 255);
        for (int x = W / 2; x < W - 20; x++) {
            int d = x - W / 2;
            for (int i = 0; i < 5; i++) {
                int row = 240 - 16 * i + Math.round(.00014f * d * d);
                ink[row * W + x] = ink[(row + 1) * W + x] = 30;
            }
        }
        var prior = StaffPitchTrack.linear(W, 240, 16, -.06f);
        var fit = CurvedStaffTrack.ensembleTail(ink, ink.clone(), W, H, W - 25, 16, prior);
        assertEquals(prior.at(220)[0], fit.at(220)[0], .01f);
        assertEquals(275.5, fit.at(W / 2 + 500)[0], 2.0);
        var missing = ink.clone();
        Arrays.fill(missing, W * 140, W * 310, (byte) 255);
        assertSame(prior, CurvedStaffTrack.ensembleTail(ink, missing, W, H, W - 25, 16, prior));
        assertSame(prior, CurvedStaffTrack.ensembleTail(ink, ink, W, H, W - 25, 16, prior));
        var verified = StaffPitchTrack.fromVerifiedSamples(List.of(
                new float[]{0, 240, 16}, new float[]{W-1, 215, 16}));
        assertSame(verified, CurvedStaffTrack.ensembleTail(ink, ink.clone(), W, H, W - 25, 16, verified));
    }

}
