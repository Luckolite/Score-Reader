// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public final class FusedSecondLedgerTest {
    @Test
    public void onlySeparatedLedgerStrikesWithClearanceCanOwnAnExpandedHead() {
        byte[] page = new byte[140 * 120];
        Arrays.fill(page, (byte) 228);
        for (int y = 41; y <= 110; y++) page[y * 140 + 56] = 12;
        for (int y : new int[]{38, 39, 54, 55}) stroke(page, y);
        assertTrue(supported(page, 56));
        assertFalse(supported(page, 70));
        byte[] filled = page.clone();
        for (int y = 39; y < 54; y++) stroke(filled, y);
        assertFalse(supported(filled, 56));
        byte[] clutter = page.clone();
        for (int y = 60; y < 68; y++) stroke(clutter, y);
        assertFalse(supported(clutter, 56));
        Arrays.fill(page, 54 * 140, 56 * 140, (byte) 228);
        assertFalse(supported(page, 56));
    }

    @Test
    public void apertureMustHaveAnEnclosedCoreInBothPlanes() {
        byte[] page = new byte[140 * 120];
        Arrays.fill(page, (byte) 24);
        Arrays.fill(page, 40 * 140 + 65, 40 * 140 + 70, (byte) 172);
        Arrays.fill(page, 41 * 140 + 65, 41 * 140 + 70, (byte) 172);
        assertTrue(OmrScoreInterpreter.ledgerAperture(page, page.clone(), 140, 70, 40, 16));
        byte[] open = page.clone();
        Arrays.fill(open, 40 * 140 + 55, 40 * 140 + 72, (byte) 172);
        Arrays.fill(open, 41 * 140 + 55, 41 * 140 + 72, (byte) 172);
        assertFalse(OmrScoreInterpreter.ledgerAperture(page, open, 140, 70, 40, 16));
        Arrays.fill(open, (byte) 24);
        assertFalse(OmrScoreInterpreter.ledgerAperture(page, open, 140, 70, 40, 16));
    }

    @Test
    public void chipNeedsTwoCompleteAlignedPairsAndNoOwnStem() throws Exception {
        var component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component")
                .getDeclaredConstructors()[0];
        var detected = Class.forName(OmrScoreInterpreter.class.getName() + "$DetectedNote")
                .getDeclaredConstructors()[0];
        component.setAccessible(true);
        detected.setAccessible(true);
        var filter = OmrScoreInterpreter.class.getDeclaredMethod("excludeUnstemmedChips",
                java.util.List.class, byte[].class, byte[].class, int.class, int.class);
        filter.setAccessible(true);
        byte[] paper = new byte[300 * 240];
        Arrays.fill(paper, (byte) 250);
        var notes = new java.util.ArrayList<Object>();
        for (int x : new int[]{64, 180}) {
            for (int staff = 0; staff < 2; staff++) {
                int y = 50 + 110 * staff;
                var e = new ScoreNoteEvent(0, x / 300f, 10, staff, 2).withBeamAndStem(0, -1, 2f);
                var c = component.newInstance(300, x - 10, x + 10, y - 9, y + 9, (float) x, (float) y);
                notes.add(detected.newInstance(e, c, 16f));
            }
        }
        var chip = component.newInstance(53, 210, 218, 90, 98, 214f, 94f);
        var event = new ScoreNoteEvent(0, .7f, 5, 0, 2).withBeamAndStem(0, 0, 1f);
        var fragment = detected.newInstance(event, chip, 16f);
        notes.add(fragment);
        var stem = paper.clone();
        for (int y = 38; y <= 98; y++) Arrays.fill(stem, y * 300 + 216, y * 300 + 219, (byte) 16);
        filter.invoke(null, notes, paper, stem, 300, 240);
        assertTrue(notes.contains(fragment));
        var pair = notes.remove(0);
        filter.invoke(null, notes, paper, paper.clone(), 300, 240);
        assertTrue(notes.contains(fragment));
        notes.add(pair);
        filter.invoke(null, notes, paper, paper.clone(), 300, 240);
        assertFalse(notes.contains(fragment));
    }

    private static void stroke(byte[] page, int row) {
        Arrays.fill(page, row * 140 + 49, row * 140 + 91, (byte) 12);
    }

    private static boolean supported(byte[] page, int shaft) {
        return OmrScoreInterpreter.fusedSecondLedger(page, 140, 120, 70, 40, 16, shaft);
    }

    @Test public void crossingMustReachTheSameShaftOnBothPlanes() {
        int[] first = {32, 80}, second = {33, 91};
        assertTrue(OmrScoreInterpreter.crossedHalfTip(first, second, 34, 78, 16));
        assertFalse(OmrScoreInterpreter.crossedHalfTip(first, second, 26, 78, 16));
        assertFalse(OmrScoreInterpreter.crossedHalfTip(first, second, 34, 89, 16));
        assertFalse(OmrScoreInterpreter.crossedHalfTip(first, new int[]{32, 96}, 34, 78, 16));
    }
}
