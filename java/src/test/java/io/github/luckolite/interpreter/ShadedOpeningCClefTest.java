// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import org.junit.Test;

public class ShadedOpeningCClefTest {
    private static final int WIDTH = 240, HEIGHT = 220, X = 73, Y = 96, GAP = 17;
    private static final int LEFT = X + 6, RIGHT = X + 33, TOP = Y - 34, BOTTOM = Y + 34;

    @Test
    public void confirmsBothSourceAndPreparedCShape() {
        byte[] prepared = clef(true, false);
        byte[] source = clef(true, true);
        assertEquals(ScoreNoteEvent.CLEF_UNKNOWN,
                PrintedCClef.detectCompressed(source, WIDTH, HEIGHT, LEFT, RIGHT, TOP, BOTTOM, BOTTOM, GAP));
        assertEquals(ScoreNoteEvent.CLEF_ALTO, detect(source, prepared));
        assertEquals(ScoreNoteEvent.CLEF_UNKNOWN, detect(clef(false, true), prepared));
        assertEquals(ScoreNoteEvent.CLEF_UNKNOWN, detect(source, clef(false, false)));
    }

    @Test
    public void splitOpeningClefRequiresBothInkPlanesAndOrderedFlats() throws Exception {
        assertEquals(3, opening(true, true, true));
        assertEquals(0, opening(false, true, true));
        assertEquals(0, opening(true, false, true));
        assertEquals(0, opening(true, true, false));
    }

    private static int opening(boolean rawClef, boolean preparedClef, boolean ordered) throws Exception {
        byte[] source = clef(rawClef, false), prepared = clef(preparedClef, false);
        byte[] labels = new byte[source.length];
        String owner = OmrScoreInterpreter.class.getName();
        var body = Class.forName(owner + "$Component");
        var token = Class.forName(owner + "$AccidentalCandidate");
        var staff = Class.forName(owner + "$Staff");
        var component = body.getDeclaredConstructors()[0];
        var candidate = token.getDeclaredConstructors()[0];
        var frame = staff.getDeclaredConstructor(float.class, float.class, float.class);
        component.setAccessible(true);
        candidate.setAccessible(true);
        frame.setAccessible(true);
        var ink = new java.util.ArrayList<>();
        for (int[] box : new int[][] {{LEFT, 81, 91, 110}, {93, TOP, RIGHT, 91}}) {
            var part = component.newInstance(160, box[0], box[2], box[1], box[3],
                    (box[0] + box[2]) * .5f, (box[1] + box[3]) * .5f);
            ink.add(candidate.newInstance(part, (byte) 3));
        }
        int x = 121;
        for (int center : new int[] {105, 79, ordered ? 113 : 105}) {
            for (int y = center - 28; y <= center + 7; y++)
                for (int dx = 0; dx <= 12; dx++) {
                    double radius = Math.pow((dx - 3) / 9., 2) + Math.pow((y - center) / 7., 2);
                    if (dx > 2 && (radius < .35 || radius > 1)) continue;
                    int pixel = y * WIDTH + x + dx;
                    labels[pixel] = 3;
                    prepared[pixel] = source[pixel] = 0;
                }
            // The first bowl is split from its spine by a gap in the label plane.
            int right = x == 121 ? x + 2 : x + 12;
            var part = component.newInstance(145, x, right, center - 28, center + 7,
                    x + 2f, center - 9f);
            ink.add(candidate.newInstance(part, (byte) 3));
            if (x == 121) {
                var bowl = component.newInstance(60, x + 4, x + 12, center - 7,
                        center + 7, x + 8f, (float) center);
                ink.add(candidate.newInstance(bowl, (byte) 3));
                for (int y = center - 7; y <= center + 7; y++) labels[y * WIDTH + x + 3] = 0;
            }
            x += 20;
        }
        var method = OpeningSignatureRuns.class.getDeclaredMethod("openingHeaderFlats",
                byte[].class, byte[].class, byte[].class, int.class, int.class,
                java.util.List.class, java.util.List.class, staff, float.class);
        method.setAccessible(true);
        return ((java.util.List<?>) method.invoke(null, labels, prepared, source, WIDTH, HEIGHT,
                ink, java.util.List.of(), frame.newInstance((float) TOP, (float) BOTTOM, (float) GAP),
                190f)).size();
    }

    private static int detect(byte[] source, byte[] prepared) {
        return PrintedCClef.detectShadedOpening(source, prepared,
                WIDTH, HEIGHT, LEFT, RIGHT, TOP, BOTTOM, BOTTOM, GAP);
    }

    private static byte[] clef(boolean printed, boolean shaded) {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) (shaded ? 158 : 250));
        byte ink = (byte) (shaded ? 37 : 45);
        for (int row = TOP; row <= BOTTOM; row += GAP)
            Arrays.fill(gray, row * WIDTH + 25, row * WIDTH + 208, ink);
        if (!printed) return gray;
        for (int row = TOP + 1; row < BOTTOM; row++) {
            Arrays.fill(gray, row * WIDTH + X - 1, row * WIDTH + X + 2, ink);
            Arrays.fill(gray, row * WIDTH + X + 6, row * WIDTH + X + 9, ink);
        }
        int[][] outline = {{13, 4}, {20, 4}, {28, 8}, {30, 13}, {30, 21}, {28, 25}, {25, 30}};
        for (int direction : new int[]{-1, 1}) {
            for (int i = 1; i < outline.length; i++) {
                int[] a = outline[i - 1], b = outline[i];
                for (int p = 0; p <= 12; p++) {
                    int x = X + Math.round(a[0] + (b[0] - a[0]) * p / 12f);
                    int y = Y + direction * Math.round(a[1] + (b[1] - a[1]) * p / 12f);
                    for (int d = y - 1; d <= y + 1; d++)
                        Arrays.fill(gray, d * WIDTH + x - 1, d * WIDTH + x + 2, ink);
                }
            }
        }
        return gray;
    }
}
