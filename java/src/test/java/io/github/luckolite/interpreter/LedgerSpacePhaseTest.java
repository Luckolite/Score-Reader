// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import org.junit.Test;
import static org.junit.Assert.*;

public class LedgerSpacePhaseTest {
    @Test
    public void ledgerCountReachesStaffBeforeChangingPitch() {
        int width = 300, height = 360, x = 150;
        var bar = new MeasureRegion(0, 1, 0, 1);
        for (int step : new int[]{11, 12, 13, 14, -4}) {
            int inward = step < 0 ? -1 : 1;
            int levels = step < 0 ? 1 : (step - 9) / 2;
            int outer = 180 - inward * 23 * levels;
            int y = outer - inward * (step % 2 == 0 ? 12 : 0);
            var note = new ScoreNoteEvent(0, .5f, step, step < 0 ? 1 : 0, 2, (float) y / height,
                    false, 0, 2, 2, 0).withStemDirection(-inward);
            var score = new ScorePageInterpretation(java.util.List.of(bar),
                    java.util.List.of(note), 1, java.util.List.of(), java.util.List.of());
            byte[] ink = new byte[width * height];
            java.util.Arrays.fill(ink, (byte) 255);
            for (int i = 0; i < 5; i++)
                java.util.Arrays.fill(ink, (180 + i * 20 * inward) * width,
                        (182 + i * 20 * inward) * width, (byte) 60);
            for (int i = 1; i <= levels; i++) {
                int row = 180 - i * 23 * inward;
                for (int j = row - 1; j <= row + 1; j++)
                    java.util.Arrays.fill(ink, j * width + x - 16, j * width + x + 17, (byte) 45);
            }
            for (int j = y - 7; j <= y + 7; j++)
                java.util.Arrays.fill(ink, j * width + x - 9, j * width + x + 10, (byte) 45);
            for (int control = 0; control < 4; control++) {
                byte[] raw = ink.clone();
                if (control == 1) java.util.Arrays.fill(raw, 179 * width, 183 * width, (byte) 255);
                if (control == 2)
                    for (int j = outer - 1; j <= outer + 1; j++)
                        java.util.Arrays.fill(raw, j * width + x - 16, j * width + x - 10, (byte) 255);
                if (control == 3)
                    java.util.Arrays.fill(raw, y * width + x + 15, y * width + x + 19, (byte) 40);
                var fixed = PrintedAccidentalSpineRecovery.reconcileLedgerSigns(score, raw, ink, width, height,
                        mark -> fail("Ledger position cannot add an accidental"));
                boolean proved = control == 0 || control == 3 && step % 2 != 0;
                assertEquals("step " + step + " control " + control,
                        proved ? step - inward : step, fixed.notes().get(0).staffStep());
            }
        }
    }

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

    @Test
    public void splitPedalRequiresLedgerSpaceAndBothReturningArcs() {
        int w = 640, h = 640, x = 450, y = 232;
        var from = new ScoreNoteEvent(0, .5f, -6, 1, 2, (float) y / h, false, 0, 0, 2, 1,
                1, 0, 0, 18, false, 0, false, 0, 0, 1).withStemDirection(1);
        var to = new ScoreNoteEvent(1, .125f, -5, 1, 2, 552f / h, false, 0, 0, 2, 1,
                1, 0, 0, 18, false, 0, false, 0, 0, 1).withStemDirection(1);
        var score = new ScorePageInterpretation(java.util.List.of(
                new MeasureRegion(350f / w, 550f / w, 0, 288f / h),
                new MeasureRegion(100f / w, 260f / w, .5f, 608f / h)),
                java.util.List.of(from, to), 1, java.util.List.of(), java.util.List.of());
        byte[] ink = new byte[w * h];
        java.util.Arrays.fill(ink, (byte) 255);
        for (int rule = 120; rule <= 184; rule += 16)
            for (int row = rule; row <= rule + 1; row++)
                java.util.Arrays.fill(ink, row * w + 4, row * w + w - 4, (byte) 32);
        for (int ledger : new int[] {202, 220})
            for (int row = ledger - 1; row <= ledger + 1; row++)
                java.util.Arrays.fill(ink, row * w + x - 8, row * w + x + 17, (byte) 32);
        for (int dy = -10; dy <= 10; dy++) for (int dx = -10; dx <= 10; dx++)
            if (dx * dx / 100.0 + (dy + .4 * dx) * (dy + .4 * dx) / 49 <= 1)
                ink[(y + dy) * w + x + dx] = 32;
        for (int[] arc : new int[][] {{464, 536, 244}, {58, 110, 566}}) {
            for (int i = arc[0]; i <= arc[1]; i++) {
                float t = (i - arc[0]) / (float) (arc[1] - arc[0]);
                int row = arc[2] + Math.round(32 * t * (1 - t));
                ink[row * w + i] = 32;
            }
        }
        for (int control = 0; control < 4; control++) {
            var raw = ink.clone();
            if (control == 1) java.util.Arrays.fill(raw, 201 * w, 204 * w, (byte) 255);
            if (control == 2) java.util.Arrays.fill(raw, 242 * w, 260 * w, (byte) 255);
            if (control == 3) java.util.Arrays.fill(raw, 565 * w, 578 * w, (byte) 255);
            var result = PrintedAccidentalSpineRecovery.reconcileLedgerSigns(score, raw, ink, w, h,
                    mark -> fail("No accidental should be added"));
            assertEquals(control == 0 ? -5 : -6, result.notes().get(0).staffStep());
            assertEquals(control == 0, result.notes().get(1).tiedFromPrevious());
        }
    }

    @Test public void highOttavaQuarterNeedsTwoShortLedgersAndNoThirdWing() {
        int w = 300, h = 360;
        byte[] ink = new byte[w * h];
        java.util.Arrays.fill(ink, (byte) 255);
        for (int y = 180; y <= 252; y += 18)
            java.util.Arrays.fill(ink, y * w, (y + 2) * w, (byte) 45);
        for (int y : new int[]{144, 162})
            for (int row = y - 1; row <= y + 1; row++)
                java.util.Arrays.fill(ink, row * w + 138, row * w + 167, (byte) 45);
        for (int y = 125; y <= 139; y++)
            java.util.Arrays.fill(ink, y * w + 141, y * w + 162, (byte) 45);
        for (int y = 80; y <= 132; y++)
            java.util.Arrays.fill(ink, y * w + 158, y * w + 160, (byte) 45);
        var note = new ScoreNoteEvent(0, .5f, 14, 0, 2, 132f / h, false, 0, 0, 2, 1)
                .withStemDirection(1).withOctaveShift(1).withArticulations(NoteArticulation.TENUTO);
        var bar = new MeasureRegion(0, 1, 0, 1);
        var score = new ScorePageInterpretation(java.util.List.of(bar),
                java.util.List.of(note), 1, java.util.List.of(), java.util.List.of());
        var result = PrintedAccidentalSpineRecovery.reconcileLedgerSigns(
                score, ink, ink.clone(), w, h, mark -> fail("Unexpected accidental"));
        assertEquals(note.withStaffStep(13), result.notes().get(0));
        byte[] wing = ink.clone();
        java.util.Arrays.fill(wing, 132 * w + 136, 132 * w + 142, (byte) 45);
        assertFalse(LedgerSpacePhase.oneStepInward(note, bar, ink, wing, w, h));
        assertFalse(LedgerSpacePhase.oneStepInward(note.withOctaveShift(0), bar, ink, ink.clone(), w, h));
    }
}
