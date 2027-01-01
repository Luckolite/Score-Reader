// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class CameraPerspectiveSamplingTest {
    private static final int WIDTH = 64;
    private static final int HEIGHT = 32;

    @Test public void preservesGrayAndSemanticInkInsideClippedPixelEdges() {
        byte[] labels = filled(4), gray = filled(90), prepared = filled(150);
        var frame = frame(.25 / (WIDTH - 1), 2 * HEIGHT);
        var page = frame.rectify(labels, gray, prepared, WIDTH, HEIGHT);
        assertNotNull(page);

        // The half-pixel fringe on each side is still part of the source's edge pixel.
        for (int x : new int[] {0, WIDTH - 1}) {
            for (int y : new int[] {0, 2 * HEIGHT - 1}) {
                int i = y * WIDTH + x;
                assertEquals(4, page.labels()[i] & 255);
                assertEquals(90, page.gray()[i] & 255);
                assertEquals(150, page.corrected()[i] & 255);
            }
        }
        var outside = frame(.75 / (WIDTH - 1), 2 * HEIGHT)
                .rectify(labels, gray, prepared, WIDTH, HEIGHT);
        for (int x : new int[] {0, WIDTH - 1}) {
            assertEquals(0, outside.labels()[x] & 255);
            assertEquals(255, outside.gray()[x] & 255);
            assertEquals(255, outside.corrected()[x] & 255);
        }
    }

    @Test public void preservesAnIdentityFrame() {
        byte[] gray = new byte[WIDTH * HEIGHT], labels = new byte[gray.length];
        for (int i = 0; i < gray.length; i++) {
            gray[i] = (byte) (3 * i + i / WIDTH);
            labels[i] = (byte) (i % 6);
        }
        var page = frame(0, HEIGHT).rectify(labels, gray, gray, WIDTH, HEIGHT);
        assertArrayEquals(labels, page.labels());
        assertArrayEquals(gray, page.gray());
        assertSame(page.gray(), page.corrected());
    }

    @Test public void halfPixelTranslationsKeepEveryInteriorSourceRowAndColumn() {
        int w = 137, h = 119, outW = 109, outH = 93;
        byte[] labels = new byte[w * h], gray = new byte[w * h];
        for (int i = 0; i < labels.length; i++) labels[i] = (byte) (1 + (i % w + 2 * (i / w)) % 5);
        for (boolean reverse : new boolean[]{false, true}) {
            for (double delta : new double[]{-1e-8, 0, 1e-8}) {
                double x = 12.5 + delta, y = 8.5 + delta;
                double left = (x + (reverse ? outW : 0)) / w, right = (x + (reverse ? 0 : outW)) / w;
                double top = (y + (reverse ? outH : 0)) / h, bottom = (y + (reverse ? 0 : outH)) / h;
                var frame = CameraPerspective.fromRollCorners(new CameraPerspective.Point(left, top),
                        new CameraPerspective.Point(right, top), new CameraPerspective.Point(right, bottom),
                        new CameraPerspective.Point(left, bottom), outW, outH);
                var page = frame.rectify(labels, gray, gray, w, h);
                int tie = delta < 0 ? 0 : 1;
                for (int row = 0; row < outH; row++) {
                    int sy = 8 + tie + (reverse ? outH - 1 - row : row);
                    for (int column = 0; column < outW; column++) {
                        int sx = 12 + tie + (reverse ? outW - 1 - column : column);
                        assertEquals(labels[sy * w + sx], page.labels()[row * outW + column]);
                    }
                }
            }
        }
    }

    @Test public void obliqueSamplesMatchScalarInterpolationAcrossBothPlanes() {
        int w = 97, h = 141, outW = 125, outH = 189;
        var frame = CameraPerspective.fromRollCorners(new CameraPerspective.Point(-.015, .07),
                new CameraPerspective.Point(.86, .01), new CameraPerspective.Point(1.014, .97),
                new CameraPerspective.Point(.09, .91), outW, outH);
        byte[] labels = new byte[w * h], gray = new byte[w * h], prepared = new byte[w * h];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = (byte) (1 + i % 5);
            gray[i] = (byte) (i * 131);
            prepared[i] = (byte) (i * 73);
        }
        var page = frame.rectify(labels, gray, prepared, w, h);
        var crop = frame.crop(gray, w, h, outW);
        assertArrayEquals(page.gray(), crop.gray());
        for (int y = 0; y < outH; y++) for (int x = 0; x < outW; x++) {
            var p = frame.source((x + .5) / outW, (y + .5) / outH);
            double px = p.x() * w - .5, py = p.y() * h - .5;
            int i = y * outW + x, sx = (int) Math.floor(px + .5), sy = (int) Math.floor(py + .5);
            int label = sx < 0 || sx >= w || sy < 0 || sy >= h ? 0 : labels[sy * w + sx];
            assertEquals(label, page.labels()[i]);
            assertEquals(CameraPerspective.interpolate(gray, w, h, px, py), page.gray()[i]);
            assertEquals(CameraPerspective.interpolate(prepared, w, h, px, py), page.corrected()[i]);
        }
    }

    private static byte[] filled(int value) {
        byte[] pixels = new byte[WIDTH * HEIGHT];
        Arrays.fill(pixels, (byte) value);
        return pixels;
    }

    private static CameraPerspective frame(double extension, int outputHeight) {
        var frame = CameraPerspective.fromRollCorners(new CameraPerspective.Point(-extension, 0),
                new CameraPerspective.Point(1 + extension, 0),
                new CameraPerspective.Point(1 + extension, 1),
                new CameraPerspective.Point(-extension, 1), outputHeight);
        assertNotNull(frame);
        return frame;
    }
}
