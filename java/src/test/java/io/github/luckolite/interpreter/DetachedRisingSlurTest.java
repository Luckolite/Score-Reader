// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class DetachedRisingSlurTest {
    private static final int W = 192, H = 160, X = 72, TIP = 52;
    private static final float GAP = 16f;

    private byte[] page(float slope) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 228);
        for (int row = TIP + 7; row < H; row += 16)
            Arrays.fill(gray, row * W + 8, row * W + W - 8, (byte) 135);
        for (int row = TIP; row <= TIP + 57; row++) gray[row * W + X] = 30;
        for (int dx = 6; dx < 30; dx++) {
            int y = TIP + 14 - Math.round((dx - 6) * slope);
            for (int dy = 0; dy < 4; dy++) gray[(y + dy) * W + X + dx] = 45;
        }
        return gray;
    }

    private boolean proves(byte[] gray) {
        return DetachedRisingSlur.proves(gray, W, H, X, TIP, GAP);
    }

    @Test public void provesTheDetachedArcOnShadedPaperAndPreservesInkAttachedToTheStem() {
        assertTrue(provesInShadow(page(.92f)));
        assertFalse(provesInShadow(page(.17f)));
        assertFalse(provesInShadow(page(-.3f)));

        byte[] rooted = page(.92f);
        for (int y = TIP; y < TIP + 4; y++)
            Arrays.fill(rooted, y * W + X, y * W + X + 9, (byte) 40);
        assertFalse(provesInShadow(rooted));
    }

    private boolean provesInShadow(byte[] gray) {
        for (int i = 0; i < gray.length; i++)
            gray[i] = (byte) Math.round((gray[i] & 255) * .4f + 36);
        return DetachedRisingSlur.provesInShadow(gray, W, H, X, TIP, GAP);
    }

    @Test public void acceptsDetachedRisingArcThroughStaffRule() {
        assertTrue(proves(page(.92f)));
    }

    @Test public void preservesRootedSteepRightBeam() {
        byte[] gray = page(.92f);
        for (int y = TIP; y < TIP + 4; y++)
            Arrays.fill(gray, y * W + X, y * W + X + 9, (byte) 40);
        assertFalse(proves(gray));
    }

    @Test public void preservesRootToLeftWithIndependentCurveOnRight() {
        byte[] gray = page(.92f);
        for (int y = TIP; y < TIP + 4; y++)
            Arrays.fill(gray, y * W + X - 9, y * W + X + 1, (byte) 40);
        assertFalse(proves(gray));
    }

    @Test public void preservesShallowFadedBeam() {
        assertFalse(proves(page(.17f)));
    }

    @Test public void preservesDescendingFlag() {
        assertFalse(proves(page(-.3f)));
    }

    @Test public void keepsAFlagWhenAnIndependentRisingSlurAlsoFits() throws Exception {
        byte[] gray = page(.92f);
        int headY = TIP + 56;
        for (int y = headY - 6; y <= headY + 6; y++)
            Arrays.fill(gray, y * W + X - 16, y * W + X + 1, (byte) 40);
        assertTrue(slurOwnsSingleBeam(gray, headY));

        // The shoulder begins below the tip and widens before curving away.
        for (int dy = 0; dy < 11; dy++) {
            int left = dy < 8 ? 0 : Math.min(4, Math.round((dy - 5) * .53f));
            int right = Math.min(10, Math.round(dy * .55f) + 4);
            int root = (TIP + 6 + dy) * W + X;
            Arrays.fill(gray, root + left, root + right + 1, (byte) 35);
        }
        assertTrue(proves(gray));
        assertFalse(slurOwnsSingleBeam(gray, headY));
    }

    private boolean slurOwnsSingleBeam(byte[] gray, int headY) throws Exception {
        Class<?> head = Class.forName("io.github.luckolite.interpreter.OmrScoreInterpreter$Component");
        var constructor = head.getDeclaredConstructor(int.class, int.class, int.class, int.class,
                int.class, float.class, float.class);
        constructor.setAccessible(true);
        var component = constructor.newInstance(145, X - 16, X, headY - 6, headY + 6,
                X - 7f, (float) headY);
        var method = BeamCountEvidence.class.getDeclaredMethod("slurOwnsBeamLayer",
                byte[].class, byte[].class, byte[].class, int.class, int.class, head, float.class, int.class, int.class);
        method.setAccessible(true);
        return (boolean) method.invoke(null, new byte[W * H], gray, gray.clone(), W, H, component, GAP, 2, 1);
    }

    private byte[] acrossTip(boolean curved) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 225);
        for (int row = TIP; row <= TIP + 54; row++) gray[row * W + X] = 25;
        for (int dx = -68; dx <= 68; dx++) {
            int center = TIP + Math.round(.08f * dx + (curved ? .0014f * dx * dx : 0));
            for (int y = center - 2; y <= center + 2; y++) gray[y * W + X + dx] = 40;
        }
        return gray;
    }

    @Test public void aSlopedBeamMeetingAStaffRuleDoesNotMakeABow() {
        for (int side : new int[] {-1, 1}) {
            byte[] gray = new byte[W * H];
            Arrays.fill(gray, (byte) 240);
            for (int x = 0; x < W; x++) {
                gray[TIP * W + x] = gray[(TIP + 1) * W + x] = 50;
            }
            for (int y = TIP - 48; y <= TIP; y++) gray[y * W + X] = 20;
            for (int dx = 0; dx < 64; dx++) {
                int center = TIP - 3 + Math.round(.12f * (dx - 6));
                for (int y = center - 3; y <= center + 4; y++) gray[y * W + X + side * dx] = 25;
            }
            assertFalse(DetachedRisingSlur.bowedAcrossTip(gray, W, H, X, TIP, GAP, 1));
        }
    }

    @Test public void longTiltedBowMustTurnAndReachBothSides() {
        byte[] ink = acrossTip(true);
        assertTrue(DetachedRisingSlur.bowedAcrossTip(ink, W, H, X, TIP, GAP, 1));
        assertFalse(DetachedRisingSlur.bowedAcrossTip(acrossTip(false), W, H, X, TIP, GAP, 1));
        assertFalse(DetachedRisingSlur.bowedAcrossTip(ink, W, H, X, TIP, GAP, 2));
        assertFalse(DetachedRisingSlur.bowedAcrossTip(ink, W, H, X, TIP, Float.NaN, 1));
        assertFalse(DetachedRisingSlur.bowedAcrossTip(ink, W, H, 2, TIP, GAP, 1));
        for (int y = TIP - 12; y <= TIP + 12; y++) ink[y * W + X + 30] = (byte) 225;
        assertFalse(DetachedRisingSlur.bowedAcrossTip(ink, W, H, X, TIP, GAP, 1));
    }

    @Test public void shadedBowNeedsContinuousCoreAndNoIndependentFlagRoot() {
        byte[] prepared = acrossTip(true);
        byte[] shaded = prepared.clone();
        for (int i = 0; i < shaded.length; i++) shaded[i] = (byte) ((shaded[i] & 255) / 2);
        assertFalse(DetachedRisingSlur.bowedAcrossTip(shaded, W, H, X, TIP, GAP, 1));
        assertTrue(DetachedRisingSlur.shadedCrossing(prepared, shaded, W, H, X, TIP, GAP, 1));
        assertFalse(DetachedRisingSlur.shadedCrossing(prepared, prepared.clone(), W, H, X, TIP, GAP, 1));
        var cut = shaded.clone();
        for (int y = TIP - 10; y <= TIP + 10; y++) cut[y * W + X + 30] = 110;
        assertFalse(DetachedRisingSlur.shadedCrossing(prepared, cut, W, H, X, TIP, GAP, 1));
        var branch = prepared.clone();
        for (int i = 5; i <= 13; i++) branch[(TIP + i) * W + X + i] = 25;
        assertFalse(DetachedRisingSlur.shadedCrossing(branch, shaded, W, H, X, TIP, GAP, 1));
    }

    @Test public void overlappingArcLeavesItsAttachedSingleBeamIntact() {
        byte[] ink = acrossTip(true);
        for (int y = TIP + 6; y <= TIP + 15; y++)
            Arrays.fill(ink, y * W + X - 60, y * W + X, (byte) 30);
        assertFalse(DetachedRisingSlur.bowedAcrossTip(ink, W, H, X, TIP, GAP, 1));
        assertTrue(DetachedRisingSlur.bowedAcrossTip(ink, W, H, X, TIP, GAP, 2));
        for (int y = TIP + 6; y <= TIP + 15; y++)
            Arrays.fill(ink, y * W + X + 1, y * W + X + 60, (byte) 30);
        assertFalse(DetachedRisingSlur.bowedAcrossTip(ink, W, H, X, TIP, GAP, 2));
    }

    @Test public void linkedQuarterStemWithCrossingArcHasNoBeam() throws Exception {
        byte[] ink = acrossTip(true);
        int headY = TIP + 54;
        for (int y = headY - 6; y <= headY + 6; y++)
            Arrays.fill(ink, y * W + X - 16, y * W + X + 1, (byte) 40);
        assertTrue(slurOwnsSingleBeam(ink, headY));
    }

    private static byte[] lowerBow(boolean curved) {
        var ink = new byte[224 * 224];
        Arrays.fill(ink, (byte) 226);
        for (int y = 92; y <= 155; y++) ink[y * 224 + 112] = 30;
        for (int row : new int[]{92, 124})
            for (int dy = -6; dy <= 6; dy++)
                Arrays.fill(ink, (row + dy) * 224 + 112, (row + dy) * 224 + 130, (byte) 25);
        for (int dx = -88; dx <= 88; dx++) {
            int y = 155 + Math.round(.08f * dx + (curved ? .0015f * dx * dx : 0));
            for (int dy = -2; dy <= 2; dy++) ink[(y + dy) * 224 + 112 + dx] = 30;
        }
        return ink;
    }

    private static boolean lowerDyad(byte[] a, byte[] b) throws Exception {
        Class<?> owner = OmrScoreInterpreter.class;
        var component = Class.forName(owner.getName() + "$Component").getDeclaredConstructors()[0];
        var note = Class.forName(owner.getName() + "$DetectedNote");
        var detected = note.getDeclaredConstructors()[0];
        component.setAccessible(true);
        detected.setAccessible(true);
        var upper = component.newInstance(210, 112, 129, 86, 98, 120f, 92f);
        var lower = component.newInstance(210, 112, 129, 118, 130, 120f, 124f);
        var first = new ScoreNoteEvent(0, .7f, 1, 0, 1, 92f/224, false, 0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0);
        var second = new ScoreNoteEvent(0, .7f, -3, 0, 1, 124f/224, false, 0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0);
        var method = SingleShaftChords.class.getDeclaredMethod("downDyadArc", note, note,
                byte[].class, byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        return (boolean) method.invoke(null, detected.newInstance(first, upper, 16f),
                detected.newInstance(second, lower, 16f), new byte[a.length], a, b, 224, 224);
    }

    @Test public void sharedDownstemRequiresContinuousBowOnBothImages() throws Exception {
        var arc = lowerBow(true);
        assertTrue(lowerDyad(arc, arc.clone()));
        assertFalse(lowerDyad(arc, arc));
        assertFalse(lowerDyad(arc, lowerBow(false)));
        var interrupted = arc.clone();
        for (int y = 105; y <= 111; y++) interrupted[y * 224 + 112] = (byte) 226;
        assertFalse(lowerDyad(arc, interrupted));
        var beam = arc.clone();
        for (int y = 141; y <= 150; y++)
            Arrays.fill(beam, y * 224 + 112, y * 224 + 180, (byte) 25);
        assertFalse(lowerDyad(arc, beam));
    }
}
