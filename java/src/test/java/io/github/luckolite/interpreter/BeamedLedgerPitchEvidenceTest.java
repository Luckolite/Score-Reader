// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public final class BeamedLedgerPitchEvidenceTest {
    private static final int W = 270, H = 335, X = 140;
    private static final float GAP = 16;

    @Test
    public void upperSpaceAndSeparateFlatNeedTheirOwnInkInBothPlanes() throws Exception {
        byte[] ink = blank();
        staff(ink, 194);
        oval(ink, X, 102);
        box(ink, X - 16, 111, X + 16, 113, 55);
        flat(ink, X - 32, 102);
        assertTrue(paired("pairedSpaceAboveFirstLedger", ink, ink.clone(), 102, 194));
        assertTrue(pairedFlat(ink, ink.clone()));
        byte[] missingFlat = ink.clone();
        box(missingFlat, X - 27, 95, X - 17, 107, 255);
        assertFalse(pairedFlat(ink, missingFlat));
        byte[] centered = ink.clone();
        box(centered, X - 16, 100, X + 16, 103, 55);
        assertFalse(paired("pairedSpaceAboveFirstLedger", ink, centered, 102, 194));
    }

    @Test
    public void lowerSpaceUsesTheShortWingsButPreservesACenteredLedger() throws Exception {
        byte[] ink = blank();
        staff(ink, 240);
        oval(ink, X, 285);
        box(ink, X - 11, 256, X + 16, 258, 55);
        box(ink, X - 11, 273, X + 16, 275, 55);
        assertTrue(lower(ink, ink.clone()));
        byte[] missing = ink.clone();
        box(missing, X - 13, 272, X + 18, 276, 255);
        assertFalse(lower(ink, missing));
        byte[] centered = ink.clone();
        box(centered, X - 16, 284, X + 16, 286, 55);
        assertFalse(lower(centered, ink));
    }

    @Test
    public void aContinuousRailNeedsBothSourcesAndDoesNotOwnADetachedDiamond() {
        byte[] ink = blank();
        box(ink, X - 50, 80, X + 50, 88, 45);
        assertTrue(ArtificialHarmonics.pairedRailOwnsFalseTouch(ink, ink.clone(), W, H, X, 84, GAP));
        byte[] diamond = blank();
        for (int dy = -6; dy <= 6; dy++) {
            int reach = 8 - Math.abs(dy);
            box(diamond, X - reach, 84 + dy, X - reach + 1, 84 + dy, 45);
            box(diamond, X + reach - 1, 84 + dy, X + reach, 84 + dy, 45);
        }
        assertFalse(ArtificialHarmonics.pairedRailOwnsFalseTouch(ink, diamond, W, H, X, 84, GAP));
    }

    @Test
    public void expandedUpperLedgerNeedsTheCompleteRowsAndTheOvalOnTheLastLine() throws Exception {
        int y = 83, bottom = 216;
        byte[] ink = blank();
        staff(ink, bottom);
        oval(ink, X, y);
        for (int row : new int[] {135, 118, 100, y})
            box(ink, X - 15, row - 1, X + 15, row + 1, 55);
        assertTrue(expandedUpper(ink, ink.clone(), y, bottom));

        byte[] missing = ink.clone();
        box(missing, X - 15, 117, X + 15, 119, 255);
        assertFalse(expandedUpper(ink, missing, y, bottom));

        byte[] space = blank();
        staff(space, bottom);
        oval(space, X, y);
        for (int row : new int[] {135, 118, 100, 91})
            box(space, X - 15, row - 1, X + 15, row + 1, 55);
        assertFalse(expandedUpper(space, space.clone(), y, bottom));
    }

    private static boolean expandedUpper(byte[] a, byte[] b, int y, int bottom)
            throws Exception {
        var h = head(y);
        var m = UpperLedgerChains.class.getDeclaredMethod("expandedUpperLedgerLine",
                byte[].class, byte[].class, int.class, int.class, h.getClass(),
                float.class, float.class, int.class);
        m.setAccessible(true);
        return (boolean) m.invoke(null, a, b, W, H, h, (float) bottom, GAP, 17);
    }

    @Test
    public void expandedFirstUpperLedgerStopsAtPaperBeforeADetachedSlur() throws Exception {
        int y = 120, bottom = 205;
        byte[] ink = blank();
        staff(ink, bottom);
        oval(ink, X, y);
        box(ink, X - 15, y - 1, X + 14, y + 1, 55);
        box(ink, X + 24, y - 1, X + 30, y + 1, 55);
        assertTrue(paired("expandedFirstUpperLedger", ink, ink.clone(), y, bottom));

        byte[] extended = ink.clone();
        box(extended, X + 14, y - 1, X + 24, y + 1, 55);
        assertFalse(paired("expandedFirstUpperLedger", ink, extended, y, bottom));

        byte[] detached = ink.clone();
        box(detached, X + 8, y - 1, X + 11, y + 1, 255);
        assertFalse(paired("expandedFirstUpperLedger", ink, detached, y, bottom));
    }

    @Test
    public void aWideFirstLedgerRequiresBothWingsThroughTheFilledHead() throws Exception {
        int y = 120, bottom = 207;
        byte[] ink = blank();
        staff(ink, bottom);
        oval(ink, X, y);
        box(ink, X - 16, y - 1, X + 12, y + 1, 55);
        assertTrue(paired("expandedFirstUpperLedger", ink, ink.clone(), y, bottom));

        byte[] space = blank();
        staff(space, bottom);
        oval(space, X, y);
        box(space, X - 16, y + 6, X + 14, y + 8, 55);
        assertFalse(paired("expandedFirstUpperLedger", ink, space, y, bottom));
    }

    @Test
    public void detachedTieCapDoesNotBecomeTheCenteredLedgerOfAChord() throws Exception {
        int y = 120, top = 144;
        byte[] note = blank();
        staff(note, top + 4 * (int) GAP);
        oval(note, X, y);
        oval(note, X, top);
        box(note, X - 10, y, X - 9, top + 20, 55);

        byte[] connected = note.clone();
        box(connected, X - 14, y - 1, X + 14, y + 1, 55);
        assertEquals(10, expandedDyad(connected, connected.clone(), y, top));

        byte[] detached = note.clone();
        box(detached, X + 12, y - 1, X + 13, y + 1, 55);
        box(detached, X + 14, y - 2, X + 15, y, 55);
        box(detached, X + 16, y - 3, X + 17, y - 1, 55);
        assertEquals(0, expandedDyad(detached, detached.clone(), y, top));
        assertEquals(0, expandedDyad(connected, detached, y, top));
        assertEquals(0, expandedDyad(detached, connected, y, top));
    }

    private static int expandedDyad(byte[] a, byte[] b, int y, int top) throws Exception {
        var h = head(y);
        var low = head(top);
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Staff");
        var ctor = type.getDeclaredConstructor(float.class, float.class, float.class);
        ctor.setAccessible(true);
        var staff = ctor.newInstance((float) top, top + 4 * GAP, GAP);
        var count = type.getDeclaredField("count");
        count.setAccessible(true);
        count.setInt(staff, 2);
        var method = StaffHeadAssignment.class.getDeclaredMethod("expandedTrebleLedgerDyad",
                byte[].class, byte[].class, int.class, int.class, h.getClass(),
                type, type, java.util.List.class);
        method.setAccessible(true);
        return (int) method.invoke(null, a, b, W, H, h, staff, staff, java.util.List.of(h, low));
    }

    private static Object head(int y) throws Exception {
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = type.getDeclaredConstructor(int.class, int.class, int.class, int.class,
                int.class, float.class, float.class);
        ctor.setAccessible(true);
        return ctor.newInstance(230, X - 10, X + 10, y - 8, y + 8, (float) X, (float) y);
    }

    private static boolean paired(String name, byte[] a, byte[] b, int y, int bottom) throws Exception {
        var h = head(y);
        var m = ScoreMethodLookup.in(LedgerShaftOwnership.class, StaffHeadAssignment.class, UpperLedgerChains.class).getDeclaredMethod(name, byte[].class, byte[].class,
                int.class, int.class, h.getClass(), float.class, float.class);
        m.setAccessible(true);
        return (boolean) m.invoke(null, a, b, W, H, h, (float) bottom, GAP);
    }

    private static boolean pairedFlat(byte[] a, byte[] b) throws Exception {
        var h = head(102);
        var m = LedgerShaftOwnership.class.getDeclaredMethod("pairedLedgerFlat", byte[].class, byte[].class,
                int.class, int.class, h.getClass(), float.class);
        m.setAccessible(true);
        return (boolean) m.invoke(null, a, b, W, H, h, GAP);
    }

    private static boolean lower(byte[] a, byte[] b) throws Exception {
        var h = head(285);
        var m = LedgerShaftOwnership.class.getDeclaredMethod("pairedLowerLedgerSpace", byte[].class, byte[].class,
                int.class, int.class, h.getClass(), float.class, float.class, int.class);
        m.setAccessible(true);
        return (boolean) m.invoke(null, a, b, W, H, h, 240f, GAP, 2);
    }

    private static byte[] blank() {
        var result = new byte[W * H];
        Arrays.fill(result, (byte) 255);
        return result;
    }

    private static void staff(byte[] ink, int bottom) {
        for (int y = bottom; y >= bottom - 4 * GAP; y -= (int) GAP)
            box(ink, 20, y - 1, W - 20, y + 1, 55);
    }

    private static void flat(byte[] ink, int x, int y) {
        box(ink, x, y - 16, x + 1, y + 10, 55);
        box(ink, x, y - 10, x + 10, y - 8, 55);
        box(ink, x + 10, y - 8, x + 12, y + 1, 55);
        for (int dy = 2; dy <= 11; dy++) {
            int end = x + 12 - dy;
            box(ink, Math.max(x, end - 2), y + dy, end, y + dy, 55);
        }
    }

    private static void oval(byte[] ink, int x, int y) {
        for (int dy = -8; dy <= 8; dy++)
            for (int dx = -10; dx <= 10; dx++)
                if (dx * dx / 100f + (dy + .2f * dx) * (dy + .2f * dx) / 49 <= 1)
                    ink[(y + dy) * W + x + dx] = 55;
    }

    private static void box(byte[] ink, int x0, int y0, int x1, int y1, int val) {
        for (int y = y0; y <= y1; y++)
            Arrays.fill(ink, y * W + x0, y * W + x1 + 1, (byte) val);
    }

    @Test
    public void lowerOctaveNeedsTheUpperHeadAndTwoIndependentRules() throws Exception {
        byte[] ink = blank();
        staff(ink, 240);
        oval(ink, X, 224);
        oval(ink, X, 285);
        box(ink, X + 8, 190, X + 9, 285, 35);
        box(ink, X - 11, 256, X + 16, 258, 55);
        box(ink, X - 11, 273, X + 16, 275, 55);
        assertTrue(octave(ink, ink.clone(), 224));
        assertFalse(octave(ink, ink.clone(), 240));
        byte[] severed = ink.clone();
        box(severed, X + 4, 262, X + 13, 264, 255);
        assertFalse(octave(ink, severed, 224));
        byte[] missing = ink.clone();
        box(missing, X - 13, 272, X + 18, 276, 255);
        assertFalse(octave(ink, missing, 224));
        box(ink, X - 16, 284, X + 16, 286, 55);
        assertFalse(octave(ink, ink.clone(), 224));
    }

    private static boolean octave(byte[] a, byte[] b, int top) throws Exception {
        var h = head(285);
        var m = LedgerShaftOwnership.class.getDeclaredMethod("octaveLedgerSpace", byte[].class, byte[].class,
                int.class, int.class, h.getClass(), java.util.List.class, float.class, float.class);
        m.setAccessible(true);
        return (boolean) m.invoke(null, a, b, W, H, h, java.util.List.of(h, head(top)), 240f, GAP);
    }
}
