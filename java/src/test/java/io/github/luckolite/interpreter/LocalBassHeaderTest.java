// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LocalBassHeaderTest {
    private static final int WIDTH = 220;
    private static final int HEIGHT = 180;
    private static final float TOP = 60;
    private static final float GAP = 18;

    @Test public void provesBothDotsAndTailInThePrintedStaffFrame() throws Exception {
        assertTrue(proves(raster(true), raster(true), TOP));
    }

    @Test public void rejectsAnUnprovedSourceDotOrAnIncorrectStaffPhase() throws Exception {
        assertFalse(proves(raster(true), raster(false), TOP));
        assertFalse(proves(raster(true), raster(true), TOP - GAP));
    }

    private static boolean proves(byte[] prepared, byte[] source, float top) throws Exception {
        return proves(prepared, source, top, false);
    }

    private static byte[] tallCurl() {
        byte[] raw = raster(true);
        for (int y = 61; y <= 128; y++) {
            Arrays.fill(raw, y * WIDTH + 95, y * WIDTH + 130, (byte) 255);
            int x = 126 - Math.max(0, y - 94);
            Arrays.fill(raw, y * WIDTH + x - 4, y * WIDTH + x + 3, (byte) 30);
        }
        Arrays.fill(raw, 87 * WIDTH + 128, 87 * WIDTH + 135, (byte) 128);
        return raw;
    }

    @Test public void correctsPartialSpaceBiasOnlyWithFiveMatchingRules() throws Exception {
        byte[] raw = tallCurl();
        for (int y = 60; y <= 132; y += 18)
            Arrays.fill(raw, y * WIDTH + 20, y * WIDTH + 200, (byte) 0);
        assertFalse(proves(raw.clone(), raw, TOP - 7, true));
        assertTrue(header(raw.clone(), raw, TOP - 7, true, true));
        assertTrue(header(raw.clone(), raw, TOP + 8, true, true));
        assertFalse(header(raw.clone(), raw, TOP - GAP, true, true));
        byte[] incomplete = raw.clone();
        Arrays.fill(incomplete, WIDTH * 132, WIDTH * 133, (byte) 255);
        assertFalse(header(raw, incomplete, TOP - 7, true, true));
        byte[] noDot = raw.clone();
        for (int y = 66; y <= 72; y++)
            Arrays.fill(noDot, y * WIDTH + 134, y * WIDTH + 141, (byte) 255);
        assertFalse(header(raw, noDot, TOP - 7, true, true));
    }

    @Test public void tallCurlCanTouchADotOnlyThroughLightInk() throws Exception {
        byte[] raw = tallCurl();
        assertTrue(proves(raw.clone(), raw, TOP, true));
        byte[] merged = raw.clone();
        Arrays.fill(merged, 87 * WIDTH + 128, 87 * WIDTH + 135, (byte) 45);
        assertFalse(proves(raw, merged, TOP, true));
        byte[] missing = raw.clone();
        Arrays.fill(missing, WIDTH * 113, WIDTH * 129, (byte) 255);
        assertFalse(proves(raw, missing, TOP, true));
    }

    private static boolean proves(byte[] prepared, byte[] source, float top, boolean tall) throws Exception {
        return header(prepared, source, top, tall, false);
    }

    private static boolean header(byte[] prepared, byte[] source, float top, boolean tall,
            boolean align) throws Exception {
        return header(prepared, source, top, tall, align, false);
    }

    @Test public void displacedSignatureNeedsBothLocalBassDots() throws Exception {
        assertTrue(header(raster(true), raster(true), TOP - GAP, false, false, true));
        assertFalse(header(raster(true), raster(false), TOP - GAP, false, false, true));
    }

    private static boolean header(byte[] prepared, byte[] source, float top, boolean tall,
            boolean align, boolean tracked) throws Exception {
        var interpreter = OmrScoreInterpreter.class;
        var staffClass = Class.forName(interpreter.getName() + "$Staff");
        var component = Class.forName(interpreter.getName() + "$Component");
        var staffCtor = staffClass.getDeclaredConstructor(float.class, float.class, float.class);
        staffCtor.setAccessible(true);
        var staff = staffCtor.newInstance(top, top + 4 * GAP, GAP);
        if (tracked) {
            var field = staffClass.getDeclaredField("pitchTrack");
            field.setAccessible(true);
            field.set(staff, StaffPitchTrack.fromVerifiedSamples(java.util.List.of(
                    new float[] {0, TOP + 4 * GAP, GAP}, new float[] {WIDTH - 1, TOP + 4 * GAP, GAP})));
        }
        var glyphCtor = component.getDeclaredConstructor(int.class, int.class, int.class,
                int.class, int.class, float.class, float.class);
        glyphCtor.setAccessible(true);
        var glyph = tall ? glyphCtor.newInstance(750, 90, 128, 61, 128, 114f, 90f)
                : glyphCtor.newInstance(290, 100, 128, 61, 109, 119f, 85f);
        var test = ScoreMethodLookup.in(
                ClefFrameEvidence.class,
                KeySignatureChanges.class,
                PrintedClefChanges.class).getDeclaredMethod(
                tracked ? "trackedBassHeader" : align ? "alignedBassHeader" : "provesLocalBassHeader", component, byte[].class,
                byte[].class, byte[].class, int.class, int.class, staffClass, float.class);
        test.setAccessible(true);
        Object result = test.invoke(null, glyph, new byte[WIDTH * HEIGHT], prepared, source,
                WIDTH, HEIGHT, staff, 170f);
        return align ? result != null : (boolean) result;
    }

    private static byte[] raster(boolean secondDot) {
        var image = new byte[WIDTH * HEIGHT];
        Arrays.fill(image, (byte) 255);
        for (int line = 0; line < 5; line++) {
            int at = Math.round(TOP + GAP * line) * WIDTH;
            Arrays.fill(image, at + 20, at + 200, (byte) 0);
        }
        for (int y = 61; y <= 109; y++) {
            int x = 126 - Math.max(0, y - 67) / 2 - (y > 102 ? 3 : 0);
            Arrays.fill(image, y * WIDTH + x - 4, y * WIDTH + x + 3, (byte) 0);
        }
        dot(image, 137, 69);
        if (secondDot) dot(image, 137, 87);
        return image;
    }

    private static void dot(byte[] image, int x, int y) {
        for (int row = y - 3; row <= y + 3; row++)
            for (int col = x - 3; col <= x + 3; col++)
                if ((row - y) * (row - y) + (col - x) * (col - x) <= 9)
                    image[row * WIDTH + col] = 0;
    }
}
