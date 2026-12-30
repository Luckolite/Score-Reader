// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original shaded ovals with known outline, centre and duration. */
public class ShadedHollowPocketTest {
    private static final int W = 500, H = 260, GAP = 16, CX = 200, CY = 128;

    private byte[][] page(int paper, boolean hollow, boolean ruled, boolean open) {
        byte[] gray = new byte[W * H], labels = new byte[W * H];
        Arrays.fill(gray, (byte) paper);
        for (int y = 80; y <= 144; y += 16)
            for (int x = 20; x < 480; x++) {
                labels[y * W + x] = 4;
                gray[y * W + x] = 35;
            }
        for (int y = CY - 7; y <= CY + 7; y++)
            for (int x = CX - 10; x <= CX + 10; x++) {
                if (Math.pow((x - CX) / 10., 2) + Math.pow((y - CY) / 7., 2) > 1) continue;
                labels[y * W + x] = 2;
                boolean centre = Math.pow((x - CX) / 7.5, 2) + Math.pow((y - CY) / 4.5, 2) < 1;
                gray[y * W + x] = (byte) (hollow && centre ? paper : 35);
                if (ruled && y == CY) gray[y * W + x] = 35;
                if (open && x >= CX + 7 && Math.abs(y - CY) <= 2) gray[y * W + x] = (byte) paper;
            }
        for (int y = CY - 45; y < CY; y++) {
            labels[y * W + CX + 10] = 1;
            gray[y * W + CX + 10] = 35;
        }
        return new byte[][] {labels, gray};
    }

    private boolean proved(byte[][] a) {
        return ShadedHollowPocket.proved(a[1], W, H, CX - 10, CY - 7, CX + 10, CY + 7, GAP);
    }

    @Test
    public void darkPaperClosedOvalIsHollow() {
        assertTrue(proved(page(105, true, false, false)));
    }

    @Test
    public void ruledDarkPaperOvalHasTwoClosedPockets() {
        assertTrue(proved(page(105, true, true, false)));
    }

    @Test
    public void filledOvalHasNoEnclosedPocket() {
        assertFalse(proved(page(105, false, false, false)));
    }

    @Test
    public void openArcIsNotAClosedOval() {
        assertFalse(proved(page(105, true, false, true)));
    }

    @Test
    public void whitePaperUsesExistingRecovery() {
        assertFalse(proved(page(250, true, false, false)));
    }

    @Test
    public void darkHalfRetainsTwoBeatBaseDuration() {
        var a = page(105, true, true, false);
        var m = List.of(new MeasureRegion(.04f, .96f, 60f / H, 170f / H));
        var notes = OmrScoreInterpreter.analyze(a[0], a[1], W, H, m).notes();
        assertEquals(1, notes.size());
        assertEquals(2, notes.get(0).unbeamedDurationBeats(), 0);
    }

    @Test
    public void filledDarkQuarterRetainsOneBeatBaseDuration() {
        var a = page(105, false, false, false);
        var m = List.of(new MeasureRegion(.04f, .96f, 60f / H, 170f / H));
        var notes = OmrScoreInterpreter.analyze(a[0], a[1], W, H, m).notes();
        assertEquals(1, notes.size());
        assertEquals(1, notes.get(0).unbeamedDurationBeats(), 0);
    }

    @Test
    public void preservesRawPixels() {
        var a = page(105, true, true, false);
        byte[] saved = a[1].clone();
        proved(a);
        assertArrayEquals(saved, a[1]);
    }

    private byte[][] divided(int pocket, boolean broken, boolean ruled, boolean inverted) {
        var a = page(248, false, false, false);
        byte[] gray = a[1];
        for (int dy = -1; dy <= 1; dy++)
            for (int dx = -20; dx <= 20; dx++)
                gray[(CY + dy) * W + CX + dx] = (byte) (ruled || Math.abs(dx) < 8 ? 25 : 240);
        for (int s : new int[] {-1, 1})
            for (int y = 2; y <= 4; y++)
                for (int x = 3; x <= (broken && s > 0 ? 12 : 5); x++)
                    gray[(CY - s * y) * W + CX + s * x * (inverted ? -1 : 1)] = (byte) pocket;
        return a;
    }

    @Test
    public void dividedCounterRequiresBothClosedLobesOnTheSameRule() {
        for (int value : new int[] {110, 155}) {
            byte[][] a = divided(value, false, true, false);
            assertTrue(ShadedHollowPocket.dividedCounter(a[0], a[1], W, H, CX, CY, GAP));
            assertFalse(ShadedHollowPocket.dividedCounter(
                    a[0], divided(value, true, true, false)[1], W, H, CX, CY, GAP));
            assertFalse(ShadedHollowPocket.dividedCounter(
                    a[0], divided(value, false, false, false)[1], W, H, CX, CY, GAP));
            assertFalse(ShadedHollowPocket.dividedCounter(
                    a[0], divided(value, false, true, true)[1], W, H, CX, CY, GAP));
            a[0][(CY - 3) * W + CX + 4] = 0;
            assertFalse(ShadedHollowPocket.dividedCounter(a[0], a[1], W, H, CX, CY, GAP));
        }
    }

    @Test
    public void dimDividedCounterKeepsItsStemmedHalfValue() {
        for (int value : new int[] {35, 115, 155}) {
            var a = divided(value, false, true, false);
            var m = List.of(new MeasureRegion(.04f, .96f, 60f / H, 170f / H));
            var notes = OmrScoreInterpreter.analyze(a[0], a[1], W, H, m).notes();
            assertEquals(1, notes.size());
            assertEquals(value == 35 ? 1 : 2, notes.get(0).unbeamedDurationBeats(), 0);
        }
    }

    @Test
    public void isolatedCounterDoesNotSetTheDurationOfAStack() throws Exception {
        var a = divided(115, false, true, false);
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = type.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        int count = 0;
        for (byte label : a[0]) if (label == 2) count++;
        var head = ctor.newInstance(count, CX - 10, CX + 10, CY - 7, CY + 7, (float) CX, (float) CY);
        var peer = ctor.newInstance(count, CX - 10, CX + 10, CY + 9, CY + 23, (float) CX, (float) CY + 16);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("detectUnbeamedDuration",
                byte[].class, byte[].class, int.class, int.class, type, float.class, int.class, List.class);
        method.setAccessible(true);
        assertEquals(2f, (float) method.invoke(null, a[0], a[1], W, H, head, (float) GAP, 0, List.of(head)), 0);
        assertEquals(1f, (float) method.invoke(null, a[0], a[1], W, H, head, (float) GAP, 0, List.of(head, peer)), 0);
    }
}
