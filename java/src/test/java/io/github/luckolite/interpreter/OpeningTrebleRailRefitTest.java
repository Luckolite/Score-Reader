// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class OpeningTrebleRailRefitTest {
    private static final int WIDTH = 620, HEIGHT = 550;
    private static final OpeningTrebleInk.Box GLYPH = new OpeningTrebleInk.Box(72, 200, 124, 331);

    @Test public void smallMaskInsideTheClefNeedsBothContoursAndClearance() {
        byte[] source = header(true, true);
        assertTrue(OpeningTrebleInk.ownsPrecedingFragment(source.clone(), source, WIDTH, HEIGHT,
                84, 282, 110, 304, 17, 142));
        assertFalse(OpeningTrebleInk.ownsPrecedingFragment(header(false, true), source, WIDTH, HEIGHT,
                84, 282, 110, 304, 17, 142));
        assertFalse(OpeningTrebleInk.ownsPrecedingFragment(source.clone(), source, WIDTH, HEIGHT,
                84, 282, 110, 304, 17, 124));
        assertFalse(OpeningTrebleInk.ownsPrecedingFragment(source.clone(), source, WIDTH, HEIGHT,
                84, 282, 300, 304, 17, 142));
    }

    @Test
    public void recoverAHeaderOnlyWithMatchingStaffAndContourInBothImages() {
        byte[] source = header(true, true);
        byte[] shifted = header(true, true);
        assertTrue(OpeningTrebleInk.refittedOpening(shifted, source, WIDTH, HEIGHT, GLYPH, 325, 20, 202));
        assertFalse(OpeningTrebleInk.refittedOpening(header(false, true), source,
                WIDTH, HEIGHT, GLYPH, 325, 20, 202));
        assertFalse(OpeningTrebleInk.refittedOpening(shifted, header(true, false),
                WIDTH, HEIGHT, GLYPH, 325, 20, 202));
        assertFalse(OpeningTrebleInk.refittedOpening(shifted, source, WIDTH, HEIGHT, GLYPH, 325, 20, 120));
    }

    @Test
    public void tallerCrownNeedsContinuousInkInBothImages() {
        var taller = new OpeningTrebleInk.Box(72, 178, 124, 331);
        byte[] complete = header(true, true);
        block(complete, 101, 181, 108, 222);
        assertTrue(OpeningTrebleInk.refittedOpening(complete.clone(), complete,
                WIDTH, HEIGHT, taller, 325, 20, 202));
        byte[] separatedTip = header(true, true);
        block(separatedTip, 101, 181, 108, 184);
        assertFalse(OpeningTrebleInk.refittedOpening(complete, separatedTip,
                WIDTH, HEIGHT, taller, 325, 20, 202));
        assertFalse(OpeningTrebleInk.refittedOpening(separatedTip, complete,
                WIDTH, HEIGHT, taller, 325, 20, 202));
    }

    @Test public void enlargedHeaderCanSeparateTheLeftRuleFromTheCrown() {
        byte[] source = header(true, true);
        block(source, 101, 181, 108, 222);
        block(source, 58, 220, 61, 300);
        var attached = new OpeningTrebleInk.Box(58, 178, 124, 331);
        assertTrue(OpeningTrebleInk.localOpening(source.clone(), source, WIDTH, HEIGHT, attached, 304, 17, 202));
        assertFalse(OpeningTrebleInk.localOpening(source.clone(), source, WIDTH, HEIGHT, attached, 390, 17, 202));
        assertFalse(OpeningTrebleInk.localOpening(source.clone(), source, WIDTH, HEIGHT, attached, 304, 17, 122));
        assertFalse(OpeningTrebleInk.localOpening(header(false, true), source, WIDTH, HEIGHT, attached, 304, 17, 202));
        assertFalse(OpeningTrebleInk.localOpening(source, header(true, false), WIDTH, HEIGHT, attached, 304, 17, 202));
    }

    @Test public void delayedLowerEntryNeedsTheOpeningRuleAndSystemDivider() {
        byte[] source = header(true, true);
        block(source, 101, 181, 108, 222);
        block(source, 43, 215, 47, 301);
        byte[] alone = source.clone();
        block(source, 273, 110, 277, 300);
        var merged = new OpeningTrebleInk.Box(40, 178, 124, 331);
        assertTrue(OpeningTrebleInk.localOpening(source.clone(), source, WIDTH, HEIGHT, merged,
                304, 17, 408));
        assertFalse(OpeningTrebleInk.localOpening(alone, source, WIDTH, HEIGHT, merged,
                304, 17, 408));
        assertFalse(OpeningTrebleInk.localOpening(source, alone, WIDTH, HEIGHT, merged,
                304, 17, 408));
        assertFalse(OpeningTrebleInk.localOpening(source.clone(), source, WIDTH, HEIGHT, merged,
                304, 17, 118));
        byte[] missing = source.clone();
        for (int y = 200; y < 315; y++)
            Arrays.fill(missing, y * WIDTH + 40, y * WIDTH + 52, (byte) 255);
        assertFalse(OpeningTrebleInk.localOpening(source, missing, WIDTH, HEIGHT, merged,
                304, 17, 408));
        assertFalse(OpeningTrebleInk.localOpening(missing, source, WIDTH, HEIGHT, merged,
                304, 17, 408));
        var incomplete = header(true, false);
        block(incomplete, 273, 110, 277, 300);
        block(incomplete, 43, 215, 47, 301);
        assertFalse(OpeningTrebleInk.localOpening(source, incomplete, WIDTH, HEIGHT, merged,
                304, 17, 408));
    }

    private static byte[] header(boolean lines, boolean crown) {
        byte[] raster = new byte[WIDTH * HEIGHT];
        Arrays.fill(raster, (byte) 255);
        if (lines)
            for (int y = 220; y <= 300; y += 20) block(raster, 69, y, 310, y);
        if (crown) block(raster, 101, 202, 108, 223);
        block(raster, 76, 255, 91, 290);
        block(raster, 87, 308, 100, 331);
        return raster;
    }

    private static void block(byte[] raster, int left, int top, int right, int bottom) {
        for (int x = left; x <= right; x++) {
            int shift = Math.round((x - 98) * .11f);
            for (int y = top; y <= bottom; y++) raster[(y + shift) * WIDTH + x] = 0;
        }
    }
}
