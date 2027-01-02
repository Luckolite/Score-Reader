// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public final class WideReturningSystemTieTest {
    private static final int W = 1600, H = 1320, GAP = 15;
    private static final int FIRST_X = 1270, LAST_X = 222, FIRST_Y = 160, LAST_Y = 800;

    @Test
    public void wideSystemsAdmitBothProvedReturningShoulders() throws Exception {
        assertTrue(proves(true, true, 9, 2));
    }

    @Test
    public void wideSeparationDoesNotAllowAOneSidedSlurOrAnotherPitch() throws Exception {
        assertFalse(proves(false, true, 9, 2));
        assertFalse(proves(true, false, 9, 2));
        assertFalse(proves(true, true, 10, 2));
        assertFalse(proves(true, true, 9, 1));
    }

    private static boolean proves(boolean outgoing, boolean incoming, int nextStep, int nextDuration)
            throws Exception {
        byte[] gray = new byte[W * H], labels = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int system : new int[] {168, 808})
            for (int staff = 0; staff < 3; staff++)
                for (int rule = 0; rule < 5; rule++) {
                    int y = system + staff * 177 + rule * GAP;
                    Arrays.fill(gray, y * W + 140, y * W + 1540, (byte) 0);
                }
        halfHead(gray, labels, FIRST_X, FIRST_Y);
        halfHead(gray, labels, LAST_X, LAST_Y);
        if (outgoing) bowl(gray, FIRST_X + 12, 1520, FIRST_Y - 8, 11);
        if (incoming) bowl(gray, 161, LAST_X - 12, LAST_Y - 7, 7);

        var type = OmrScoreInterpreter.class;
        var headClass = Class.forName(type.getName() + "$Component");
        var noteClass = Class.forName(type.getName() + "$DetectedNote");
        var head = headClass.getDeclaredConstructor(
                int.class, int.class, int.class, int.class, int.class, float.class, float.class);
        var detection = noteClass.getDeclaredConstructor(ScoreNoteEvent.class, headClass, float.class);
        head.setAccessible(true);
        detection.setAccessible(true);
        var first = detection.newInstance(note(0, FIRST_Y, 9, 2),
                head.newInstance(120, FIRST_X - 10, FIRST_X + 10, FIRST_Y - 7, FIRST_Y + 7,
                        (float) FIRST_X, (float) FIRST_Y), (float) GAP);
        var second = detection.newInstance(note(1, LAST_Y, nextStep, nextDuration),
                head.newInstance(120, LAST_X - 10, LAST_X + 10, LAST_Y - 7, LAST_Y + 7,
                        (float) LAST_X, (float) LAST_Y), (float) GAP);
        var proof = TieArcEvidence.class.getDeclaredMethod("hasTieArc", byte[].class, byte[].class,
                int.class, int.class, noteClass, noteClass);
        proof.setAccessible(true);
        return (boolean) proof.invoke(null, labels, gray, W, H, first, second);
    }

    private static ScoreNoteEvent note(int bar, int y, int step, int duration) {
        return new ScoreNoteEvent(bar, .12f, step, 0, 3, y / (float) H,
                false, bar == 0 ? 1 : 0, 0, 2, duration, 1, 0, 0, 30, false, 0, false);
    }

    private static void halfHead(byte[] gray, byte[] labels, int x, int y) {
        for (int dy = -7; dy <= 7; dy++)
            for (int dx = -10; dx <= 10; dx++) {
                if (dx * dx / 100d + dy * dy / 49d > 1) continue;
                labels[(y + dy) * W + x + dx] = OmrMeasurePostProcessor.NOTEHEAD;
                if (dx * dx / 40d + dy * dy / 16d >= 1) gray[(y + dy) * W + x + dx] = 0;
            }
    }

    private static void bowl(byte[] gray, int left, int right, int base, int depth) {
        for (int x = left; x <= right; x++) {
            double t = (x - left) / (double) (right - left);
            int y = base - (int) Math.round(4 * depth * t * (1 - t));
            gray[y * W + x] = 0;
            gray[(y - 1) * W + x] = 0;
        }
    }
}
