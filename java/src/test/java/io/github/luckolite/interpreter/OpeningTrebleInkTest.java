// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;

import java.util.Arrays;
import org.junit.Test;

public class OpeningTrebleInkTest {
    private static final int WIDTH = 740, HEIGHT = 620, OPENING = 120, TOP = 150, GAP = 30;
    private static final int HEAD = 260 * WIDTH + 302;
    private static final int CROWN = 124 * WIDTH + 201;
    private static final PairedOpeningFourInk.Bounds METER =
            new PairedOpeningFourInk.Bounds(250, 312, TOP, 460, GAP);

    @Test
    public void marksOnlyTheProvedInkAndKeepsTheFirstHead() {
        byte[] labels = new byte[WIDTH * HEIGHT];
        labels[HEAD] = labels[CROWN] = OmrMeasurePostProcessor.NOTEHEAD;
        byte[] result = OpeningTrebleInk.normalize(labels, page(true), WIDTH, HEIGHT, OPENING, METER);
        assertNotSame(labels, result);
        assertEquals(OmrMeasurePostProcessor.CLEF_OR_KEY, result[CROWN]);
        assertEquals(OmrMeasurePostProcessor.NOTEHEAD, result[HEAD]);
        assertEquals(OmrMeasurePostProcessor.NOTEHEAD, labels[CROWN]);
    }

    @Test
    public void doesNotMarkAStemAndCurlWithoutAnOpenCrown() {
        byte[] labels = new byte[WIDTH * HEIGHT];
        labels[CROWN] = OmrMeasurePostProcessor.NOTEHEAD;
        assertSame(labels, OpeningTrebleInk.normalize(labels, page(false), WIDTH, HEIGHT, OPENING, METER));
    }

    private static byte[] page(boolean crownCounter) {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 250);
        for (int rail = 0; rail < 5; rail++)
            Arrays.fill(gray, (TOP + rail * GAP) * WIDTH + OPENING, (TOP + rail * GAP) * WIDTH + 620, (byte) 40);
        for (int y = 110; y < 315; y++)
            for (int x = 130; x < 240; x++) {
                boolean crown = ellipse(x, y, 201, 150, 19, 31)
                        && (!crownCounter || !ellipse(x, y, 201, 150, 10, 18));
                boolean curl = ellipse(x, y, 182, 229, 42, 47) && !ellipse(x, y, 178, 231, 19, 30);
                boolean shaft = x >= 204 && x <= 211 && y >= 170 && y <= 309;
                if (crown || curl || shaft) gray[y * WIDTH + x] = 45;
            }
        return gray;
    }

    private static boolean ellipse(int x, int y, int centerX, int centerY, double rx, double ry) {
        double dx = (x - centerX) / rx, dy = (y - centerY) / ry;
        return dx * dx + dy * dy <= 1;
    }

    @Test public void narrowMaskNeedsBothLowerEyesAndTheCrownOnOneBody() {
        byte[] labels = new byte[WIDTH * HEIGHT];
        byte[] gray = new byte[labels.length];
        Arrays.fill(gray, (byte) 250);
        for (int y = 110; y <= 315; y++) {
            for (int x = 130; x < 240; x++) {
                boolean top = ellipse(x, y, 176, 150, 18, 31) && !ellipse(x, y, 176, 150, 6, 18);
                boolean coil = ellipse(x, y, 182, 232, 42, 44)
                        && !ellipse(x, y, 173, 240, 7, 11) && !ellipse(x, y, 201, 236, 13, 12);
                boolean tail = x >= 181 && x <= 187 && y >= 172 && y <= 309;
                if (top || coil || tail) gray[y * WIDTH + x] = 45;
                if (x >= 152 && x <= 198 && y >= TOP && y < TOP + 4 * GAP)
                    labels[y * WIDTH + x] = OmrMeasurePostProcessor.CLEF_OR_KEY;
            }
        }
        var original = OpeningTrebleInk.narrowCrown(labels, gray, WIDTH, HEIGHT, 180, TOP, GAP, 250);
        org.junit.Assert.assertNotNull(original);
        // On a lower staff a margin cut can remove the outside of the curl.
        // Once it enters either lower eye the enclosed shape is gone.
        byte[] lower = new byte[gray.length], lowerLabels = new byte[labels.length];
        Arrays.fill(lower, (byte) 250);
        int offset = 220;
        for (int y = 110; y <= 315; y++) {
            System.arraycopy(gray, y * WIDTH + 157, lower, (y + offset) * WIDTH + 157, 80);
            System.arraycopy(labels, y * WIDTH + 157, lowerLabels, (y + offset) * WIDTH + 157, 80);
        }
        org.junit.Assert.assertNotNull(OpeningTrebleInk.narrowCrown(
                lowerLabels, lower, WIDTH, HEIGHT, 180, TOP + offset, GAP, 250));
        for (int y = 200; y <= 280; y++)
            Arrays.fill(lower, (y + offset) * WIDTH + 157, (y + offset) * WIDTH + 173, (byte) 250);
        org.junit.Assert.assertNull(OpeningTrebleInk.narrowCrown(
                lowerLabels, lower, WIDTH, HEIGHT, 180, TOP + offset, GAP, 250));
        org.junit.Assert.assertNull(OpeningTrebleInk.narrowCrown(labels, gray, WIDTH, HEIGHT, 180, TOP, GAP, 210));
        for (int[] center : new int[][]{{176, 150}, {173, 240}, {201, 236}}) {
            var damaged = gray.clone();
            for (int y = center[1] - 20; y <= center[1] + 20; y++)
                Arrays.fill(damaged, y * WIDTH + center[0] - 14, y * WIDTH + center[0] + 15, (byte) 45);
            org.junit.Assert.assertNull(OpeningTrebleInk.narrowCrown(labels, damaged, WIDTH, HEIGHT, 180, TOP, GAP, 250));
        }
        for (int y = 195; y < 204; y++)
            Arrays.fill(labels, y * WIDTH + 181, y * WIDTH + 188, OmrMeasurePostProcessor.NOTEHEAD);
        org.junit.Assert.assertNull(OpeningTrebleInk.narrowCrown(labels, gray, WIDTH, HEIGHT, 180, TOP, GAP, 250));
    }
}
