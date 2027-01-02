// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public final class LongLedgerSystemTieTest {
    private static final int W = 1980, H = 1100;
    private static final int GAP = 14;

    @Test
    public void longOutgoingLedgerArcNeedsTheIndependentIncomingBow() throws Exception {
        assertTrue(proves(true, true, 11));
        assertFalse(proves(false, true, 11));
        assertFalse(proves(true, false, 11));
        assertFalse(proves(true, true, 10));
    }

    private static boolean proves(boolean outgoing, boolean incoming, int nextStep) throws Exception {
        byte[] gray = new byte[W * H], labels = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int top : new int[] {246, 420, 690, 846})
            for (int y = top; y <= top + 4 * GAP; y += GAP)
                Arrays.fill(gray, y * W + 230, y * W + 1880, (byte) 0);
        wholeHead(gray, labels, 1120, 225);
        wholeHead(gray, labels, 360, 669);
        if (outgoing) bowl(gray, 1135, 1865, 240, 10);
        if (incoming) bowl(gray, 316, 348, 674, 7);

        var type = OmrScoreInterpreter.class;
        var headClass = Class.forName(type.getName() + "$Component");
        var noteClass = Class.forName(type.getName() + "$DetectedNote");
        var head = headClass.getDeclaredConstructor(
                int.class, int.class, int.class, int.class, int.class, float.class, float.class);
        var detection = noteClass.getDeclaredConstructor(ScoreNoteEvent.class, headClass, float.class);
        head.setAccessible(true);
        detection.setAccessible(true);
        var first = detection.newInstance(note(0, 225, 11),
                head.newInstance(120, 1109, 1131, 218, 232, 1120f, 225f), (float) GAP);
        var second = detection.newInstance(note(1, 669, nextStep),
                head.newInstance(120, 349, 371, 662, 676, 360f, 669f), (float) GAP);
        var proof = TieArcEvidence.class.getDeclaredMethod("hasTieArc", byte[].class, byte[].class,
                int.class, int.class, noteClass, noteClass);
        proof.setAccessible(true);
        return (boolean) proof.invoke(null, labels, gray, W, H, first, second);
    }

    private static ScoreNoteEvent note(int bar, int y, int step) {
        return new ScoreNoteEvent(bar, .05f, step, 0, 2, y / (float) H,
                false, 0, 0, 2, 4, 1, 0, 0, 30, false, 0, false);
    }

    private static void wholeHead(byte[] gray, byte[] labels, int x, int y) {
        for (int dy = -7; dy <= 7; dy++)
            for (int dx = -11; dx <= 11; dx++) {
                double outer = dx * dx / 121d + dy * dy / 49d;
                if (outer > 1) continue;
                labels[(y + dy) * W + x + dx] = OmrMeasurePostProcessor.NOTEHEAD;
                if (dx * dx / 40d + dy * dy / 16d >= 1) gray[(y + dy) * W + x + dx] = 0;
            }
    }

    private static void bowl(byte[] gray, int left, int right, int base, int depth) {
        for (int x = left; x <= right; x++) {
            double t = (x - left) / (double) (right - left);
            int y = base + (int) Math.round(4 * depth * t * (1 - t));
            gray[y * W + x] = 0;
            gray[(y + 1) * W + x] = 0;
        }
    }
}
