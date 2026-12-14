// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import org.junit.Test;
import static org.junit.Assert.*;

public class LedgerSpacePhaseTest {
    @Test
    public void lowerSpaceRequiresBothLedgerStripesWithoutAnOuterWing() {
        int width = 240, height = 288, x = 152, y = 232;
        var prior = new ScoreNoteEvent(0, .5f, -1, 1, 2, 192f / height, false, 0, 2, 2, 0);
        var head = new ScoreNoteEvent(0, (float) x / width, -6, 1, 2, (float) y / height, false, 0, 2, 2, 0);
        var score = new ScorePageInterpretation(java.util.List.of(new MeasureRegion(0, 1, 0, 1)),
                java.util.List.of(prior, head), 1, java.util.List.of(), java.util.List.of());
        byte[] ink = new byte[width * height];
        java.util.Arrays.fill(ink, (byte) 255);
        for (int rule = 120; rule <= 184; rule += 16)
            for (int row = rule; row <= rule + 1; row++)
                java.util.Arrays.fill(ink, row * width + 4, row * width + width - 4, (byte) 32);
        for (int ledger : new int[] {202, 220})
            for (int row = ledger - 1; row <= ledger + 1; row++)
                java.util.Arrays.fill(ink, row * width + x - 8, row * width + x + 17, (byte) 32);
        for (int dy = -10; dy <= 10; dy++) for (int dx = -10; dx <= 10; dx++)
            if (dx * dx / 100.0 + (dy + .4 * dx) * (dy + .4 * dx) / 49 <= 1) ink[(y + dy) * width + x + dx] = 32;
        for (int control = 0; control < 3; control++) {
            var raw = ink.clone();
            if (control == 1) java.util.Arrays.fill(raw, y * width + x + 8, y * width + x + 15, (byte) 187);
            if (control == 2) java.util.Arrays.fill(raw, 201 * width, 204 * width, (byte) 255);
            var result = PrintedAccidentalSpineRecovery.reconcileLedgerSigns(score, raw, ink, width, height,
                    mark -> fail("Pitch correction should retain the key signature"));
            assertSame(prior, result.notes().get(0));
            assertEquals(control == 0 ? -5 : -6, result.notes().get(1).staffStep());
            assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY, result.notes().get(1).writtenAccidental());
        }
    }

    @Test
    public void lowerSpaceHasNoThirdLedger() {
        assertEquals(-5, LedgerSpacePhase.resolve(-5.6f, 214, 20, Float.NaN, 200, 180));
    }

    @Test
    public void asymmetricLowerOvalCanSitNearTheOuterQuarter() {
        assertEquals(-3, LedgerSpacePhase.resolve(-3.78f, 218, 20, Float.NaN, 200, 180));
    }

    @Test
    public void upperSpaceIsSymmetric() {
        assertEquals(11, LedgerSpacePhase.resolve(11.6f, 186, 20, Float.NaN, 200, 220));
    }

    @Test
    public void existingOuterRuleRetainsLinePitch() {
        assertEquals(-6, LedgerSpacePhase.resolve(-5.6f, 214, 20, 214, 200, 180));
    }

    @Test
    public void oneLedgerCannotEstablishSpace() {
        assertEquals(-6, LedgerSpacePhase.resolve(-5.6f, 214, 20, Float.NaN, 200, Float.NaN));
    }

    @Test
    public void wrongInnerSpacingCannotEstablishSpace() {
        assertEquals(-6, LedgerSpacePhase.resolve(-5.6f, 214, 20, Float.NaN, 200, 170));
    }

    @Test
    public void lineCenteredHeadKeepsPitch() {
        assertEquals(-6, LedgerSpacePhase.resolve(-5.9f, 214, 20, Float.NaN, 200, 180));
    }

    @Test
    public void existingSpaceKeepsPitch() {
        assertEquals(-5, LedgerSpacePhase.resolve(-5.2f, 214, 20, Float.NaN, 200, 180));
    }

    @Test
    public void insideStaffIsNotLedgerEvidence() {
        assertEquals(4, LedgerSpacePhase.resolve(3.6f, 186, 20, Float.NaN, 200, 220));
    }

    @Test
    public void provesThreeUpperRulesAndRejectsALineThroughTheHead() {
        int width = 160, height = 144, x = 80, headY = 62, top = 118;
        byte[] ink = new byte[width * height];
        java.util.Arrays.fill(ink, (byte) 255);
        for (int row = top - 1; row <= top + 1; row++)
            java.util.Arrays.fill(ink, row * width + 3, row * width + width - 3, (byte) 45);
        for (int ledger : new int[] {70, 86, 102})
            for (int row = ledger - 1; row <= ledger + 1; row++)
                java.util.Arrays.fill(ink, row * width + 63, row * width + 93, (byte) 45);
        for (int dy = -10; dy <= 10; dy++) for (int dx = -10; dx <= 10; dx++)
            if (dx * dx / 100.0 + (dy + .4 * dx) * (dy + .4 * dx) / 49 <= 1)
                ink[(headY + dy) * width + x + dx] = 45;
        assertTrue(LedgerSpacePhase.provesSpaceAboveThreeLedgers(ink, width, height, x, headY, top, 16));

        var fourth = ink.clone();
        for (int row = headY - 1; row <= headY + 1; row++)
            java.util.Arrays.fill(fourth, row * width + 63, row * width + 93, (byte) 45);
        assertFalse(LedgerSpacePhase.provesSpaceAboveThreeLedgers(fourth, width, height, x, headY, top, 16));

        for (int row = 85; row <= 87; row++)
            java.util.Arrays.fill(ink, row * width + 63, row * width + 93, (byte) 255);
        assertFalse(LedgerSpacePhase.provesSpaceAboveThreeLedgers(ink, width, height, x, headY, top, 16));
    }
}
