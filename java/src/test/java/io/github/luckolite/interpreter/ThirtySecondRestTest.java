// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original synthetic three-bulb rest geometry; no score pixels are embedded. */
public class ThirtySecondRestTest {
    private static final int W = 480, H = 200;

    private byte[] raster(int bulbs, boolean tail) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int y = 60; y <= 124; y += 16) for (int x = 20; x < 460; x++) gray[y * W + x] = 0;
        for (int cy = 70; cy < 70 + bulbs * 16; cy += 16)
            for (int y = cy - 5; y <= cy + 5; y++)
                for (int x = 164; x <= 182; x++)
                    if (Math.pow((x - (176 - 3 * (cy - 70) / 16)) / 6.0, 2)
                                    + Math.pow((y - cy) / 5.0, 2)
                            <= 1) gray[y * W + x] = 0;
        if (tail)
            for (int y = 67; y <= 123; y++) {
                int x = 185 - (y - 67) * 14 / 56;
                gray[y * W + x] = 0;
                gray[y * W + x + 1] = 0;
            }
        return gray;
    }

    private List<ScoreRestEvent> detect(byte[] gray) {
        return SixteenthRestDetector.detect(
                gray,
                W,
                H,
                List.of(new MeasureRegion(0, 1, 0, 1)),
                List.of(new SixteenthRestDetector.Staff(60, 124, 16, 0, 1)),
                List.of());
    }

    @Test
    public void threeBulbsAreOneThirtySecondRest() {
        var rests = detect(raster(3, true));
        assertEquals(rests.toString(), 1, rests.size());
        assertEquals(.125, rests.get(0).durationBeats(), 0);
    }

    @Test
    public void disconnectedBulbsDoNotCreateThirtySecondSilence() {
        assertTrue(detect(raster(3, false)).stream().noneMatch(r -> r.durationBeats() == .125));
    }

    @Test
    public void detectionPreservesSourcePixels() {
        byte[] gray = raster(3, true), before = gray.clone();
        detect(gray);
        assertArrayEquals(before, gray);
    }

    @Test
    public void completeThreeBulbRestSurvivesWaveSilhouetteGuard() {
        byte[] gray = raster(3, true);
        for (int y = 124; y <= 129; y++) {
            gray[y * W + 170] = 0;
            gray[y * W + 171] = 0;
        }
        assertTrue(RestVerticalWave.crosses(gray, W, H, 164, 186, 65, 129, 16));
        var rests = detect(gray);
        assertEquals(rests.toString(), 1, rests.size());
        assertEquals(.125, rests.get(0).durationBeats(), 0);
    }

    @Test
    public void narrowArpeggioWaveIsNotAThirtySecondRest() {
        byte[] gray = raster(0, false);
        for (int y = 64; y <= 130; y++) {
            int x = 176 + Math.round(4 * (float) Math.sin((y - 64) * Math.PI / 8));
            gray[y * W + x] = 0;
            gray[y * W + x + 1] = 0;
        }
        assertTrue(detect(gray).stream().noneMatch(r -> r.durationBeats() == .125));
    }

    @Test
    public void closingDividerOwnsTheRuleIntersections() throws ReflectiveOperationException {
        byte[] gray = closingDividerRaster(false);
        assertTrue(closingDividerOwns(gray));
        for (int y = 87; y < 100; y++)
            Arrays.fill(gray, y * W + 185, y * W + 190, (byte) 255);
        assertFalse(closingDividerOwns(gray));
    }

    @Test
    public void closingDividerPreservesTheIndependentThreeBulbGlyph() throws ReflectiveOperationException {
        assertFalse(closingDividerOwns(closingDividerRaster(true)));
    }

    private byte[] closingDividerRaster(boolean rest) {
        byte[] gray = raster(rest ? 3 : 0, rest);
        for (int y = 60; y <= 124; y += 16)
            Arrays.fill(gray, y * W + 189, y * W + 460, (byte) 255);
        for (int y = 60; y <= 124; y++)
            Arrays.fill(gray, y * W + 187, y * W + 189, (byte) 0);
        return gray;
    }

    private boolean closingDividerOwns(byte[] gray) throws ReflectiveOperationException {
        var proof = SixteenthRestDetector.class.getDeclaredMethod(
                "closingDividerOwnsShortRest", byte[].class, int.class, int.class,
                SixteenthRestDetector.Staff.class, int.class, int.class, int.class, int.class, float.class);
        proof.setAccessible(true);
        return (boolean) proof.invoke(null, gray, W, H,
                new SixteenthRestDetector.Staff(60, 124, 16, 0, 1), 158, 196, 64, 127, 188f);
    }


    @Test public void shiftedDividerNeedsEverySpaceAndPreservesANearbyRest() throws ReflectiveOperationException {
        byte[] gray = raster(0, false);
        for (int y = 36; y <= 130; y++) {
            int x = 188 - (y - 60) / 13;
            Arrays.fill(gray, y * W + x, y * W + x + 3, (byte) 0);
        }
        assertTrue(shiftedDividerOwns(gray, 188));
        assertFalse(shiftedDividerOwns(gray, 188, 2, 65));
        assertFalse(shiftedDividerOwns(gray, 180));
        byte[] broken = gray.clone();
        for (int y = 99; y <= 103; y++) Arrays.fill(broken, y * W + 175, y * W + 200, (byte) 255);
        assertFalse(shiftedDividerOwns(broken, 188));
        byte[] nearby = raster(3, true);
        for (int i = 0; i < gray.length; i++) if (gray[i] == 0) nearby[i] = 0;
        assertFalse(shiftedDividerOwns(nearby, 188));
    }

    @Test public void independentShortRestSurvivesBesideASlopingDivider() {
        byte[] gray = raster(3, true);
        for (int y = 38; y <= 130; y++) {
            int x = 156 - (y - 60) / 14;
            Arrays.fill(gray, y * W + x, y * W + x + 2, (byte) 0);
        }
        var rests = SixteenthRestDetector.detect(gray, W, H,
                List.of(new MeasureRegion(0, 156f / W, 0, 1), new MeasureRegion(156f / W, 1, 0, 1)),
                List.of(new SixteenthRestDetector.Staff(60, 124, 16, 0, 1)), List.of());
        assertEquals(rests.toString(), 1, rests.size());
        assertEquals(1, rests.get(0).measureIndex());
        assertEquals(.125, rests.get(0).durationBeats(), 0);
    }

    private boolean shiftedDividerOwns(byte[] gray, int x) throws ReflectiveOperationException {
        return shiftedDividerOwns(gray, x, 32, 95);
    }

    private boolean shiftedDividerOwns(byte[] gray, int x, int top, int bottom) throws ReflectiveOperationException {
        var proof = SixteenthRestDetector.class.getDeclaredMethod(
                "shiftedDividerOwnsShortRest", byte[].class, int.class, int.class,
                float.class, float.class, int.class, int.class, int.class, int.class, MeasureRegion.class);
        proof.setAccessible(true);
        return (boolean) proof.invoke(null, gray, W, H, 92f, 16f, x - 4, x + 4, top, bottom,
                new MeasureRegion(188f / W, 1, 0, 1));
    }

    private double clipped(byte[] gray) {
        boolean[] rules = new boolean[55];
        for (int y = 76; y <= 124; y += 16) rules[y - 74] = true;
        var rests = new java.util.ArrayList<ScoreRestEvent>();
        SixteenthRestDetector.inspect(gray, W, H, List.of(new MeasureRegion(0, 1, 0, 1)), List.of(),
                new SixteenthRestDetector.Staff(60, 124, 16, 0, 1), 74, 128, rules,
                164, 185, rests, new java.util.ArrayList<>(), true, false, false, false, true, false,
                false, 92f / H, false);
        assertEquals(rests.toString(), 1, rests.size());
        return rests.get(0).durationBeats();
    }

    @Test public void clippedBandNeedsConnectedThirdBulb() {
        byte[] complete = raster(3, true), copy = complete.clone();
        assertEquals(.125, clipped(complete), 0);
        assertArrayEquals(copy, complete);
        byte[] two = raster(3, true);
        Arrays.fill(two, W * 64, W * 74, (byte) 255);
        assertEquals(.25, clipped(two), 0);
        byte[] separate = complete.clone();
        Arrays.fill(separate, W * 73, W * 74, (byte) 255);
        assertEquals(.25, clipped(separate), 0);
        for (int y = 67; y <= 70; y++) Arrays.fill(two, W * y + 154, W * y + 210, (byte) 0);
        assertEquals(.25, clipped(two), 0);
    }

    @Test public void joinedShouldersRequireIndependentDarkLobes() {
        byte[] full = raster(3, true), two = full.clone();
        Arrays.fill(two, W * 64, W * 74, (byte) 255);
        for (var gray : List.of(full, two)) {
            for (int y = 68; y <= 83; y++) for (int x = 168; x <= 182; x++) {
                int at = y * W + x;
                if ((gray[at] & 255) > 120) gray[at] = 120;
            }
        }
        assertEquals(.125, clipped(full), 0);
        assertEquals(.25, clipped(two), 0);
        Arrays.fill(full, W * 73, W * 74, (byte) 255);
        assertEquals(.25, clipped(full), 0);
    }

    private List<ScoreRestEvent> wide(byte[] gray, byte[] original) {
        var rests = new java.util.ArrayList<ScoreRestEvent>();
        boolean[] rules = new boolean[66];
        for (int y = 76; y <= 124; y += 16) rules[y - 64] = true;
        SixteenthRestDetector.inspectOwnedMode(gray, original, W, H,
                List.of(new MeasureRegion(0, 1, 0, 1)), List.of(),
                new SixteenthRestDetector.Staff(60, 124, 16, 0, 1), 64, 129, rules,
                163, 189, rests, new java.util.ArrayList<>(), true, false, false, false,
                false, false, false, 92f / H, false, null);
        return rests;
    }

    @Test public void wideFlaggedContourNeedsTheCompleteOriginalDiagonal() {
        byte[] upright = raster(3, true), wide = upright.clone();
        for (int row = 64; row < 124; row++) {
            int shift = Math.round((94 - row) / 10f);
            for (int x = 148; x <= 210; x++) wide[row * W + x] = upright[row * W + x - shift];
        }
        var detected = wide(wide, wide);
        assertEquals(1, detected.size());
        assertEquals(.125, detected.get(0).durationBeats(), 0);
        assertEquals(detected, wide(wide, wide.clone()));
        byte[] broken = wide.clone();
        Arrays.fill(broken, W * 73, W * 74, (byte) 255);
        assertTrue(wide(wide, broken).isEmpty());
        assertTrue(wide(broken, broken).isEmpty());
    }
}
