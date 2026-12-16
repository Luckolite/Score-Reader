// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public class DistantSheetTest {
    private static final int W = 1200, H = 1000;

    private static byte[] page(int surround, int left, boolean music) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) surround);
        for (int y = 100; y < 900; y++) {
            int start = y * W + left;
            Arrays.fill(gray, start, start + 600, (byte) 255);
            int row = (y - 100) % 160;
            if (music && row >= 55 && row <= 88 && (row - 55) % 8 < 2)
                Arrays.fill(gray, start + 45, start + 555, (byte) 20);
        }
        return gray;
    }

    @Test public void findsIndependentMarginsOnBothSidesAndPreservesCoordinates() {
        for (int left : new int[]{72, 300, 495}) {
            for (int tone : new int[]{55, 180, 240}) {
                byte[] photo = page(tone, left, true);
                byte[] original = photo.clone();
                var camera = CameraPaperBoundary.perspective(photo, W, H);
                assertNotNull(camera);
                assertTrue(camera.distant);
                var source = camera.source(.25, .75);
                assertEquals(left + 150, source.x() * W, .01);
                assertEquals(700, source.y() * H, .01);
                assertEquals(.25, camera.analysis(source.x(), source.y()).x(), .00001);
                assertArrayEquals(original, photo);
            }
        }
    }

    @Test public void whiteMarginsPreserveIsolatedFaintInkAndRejectFullWidth() {
        var gray = page(255, 300, true);
        gray[62 * W + 244] = (byte) 218;
        var camera = CameraPaperBoundary.perspective(gray, W, H);
        assertNotNull(camera);
        assertTrue(camera.source(0, 0).x() * W < 244);
        assertTrue(camera.source(0, 0).y() * H < 62);
        gray[830 * W + 15] = gray[830 * W + W - 12] = (byte) 214;
        assertNull(CameraPaperBoundary.perspective(gray, W, H));
    }

    @Test public void straightensSkewAndMapsBackToTheSource() {
        byte[] original = page(95, 250, true);
        byte[] photo = new byte[original.length];
        Arrays.fill(photo, (byte) 95);
        for (int x = 0; x < W; x++) {
            int shift = (x - 250) / 16;
            for (int y = 100; y < 900; y++) photo[(y + shift) * W + x] = original[y * W + x];
        }
        var camera = CameraPaperBoundary.perspective(photo, W, H);
        assertNotNull(camera);
        assertEquals(100, camera.source(0, 0).y() * H, 1);
        assertEquals(937, camera.source(1, 1).y() * H, 1);
    }

    @Test public void leavesAFullWidthScoreAndPartialSheetAlone() {
        byte[] gray = page(75, 0, true);
        assertNull(CameraPaperBoundary.perspective(gray, W, H));
        gray = page(255, 300, true);
        for (int y = 0; y < H; y++) {
            if (gray[y * W + 400] == 20) Arrays.fill(gray, y * W + 50, y * W + W - 50, (byte) 20);
        }
        assertNull(CameraPaperBoundary.perspective(gray, W, H));
    }

    @Test public void rejectsBlankPaperAndNonMusicalTexture() {
        byte[] gray = page(100, 300, false);
        assertNull(CameraPaperBoundary.perspective(gray, W, H));
        for (int y = 145; y < 830; y++)
            if (y % 20 < 14) Arrays.fill(gray, y * W + 365, y * W + 850, (byte) 120);
        assertNull(CameraPaperBoundary.perspective(gray, W, H));
    }

    @Test public void segmentsTheEnlargedPaperAndFallsBackOnSparseResults() throws Exception {
        byte[] gray = page(70, 72, true);
        var camera = CameraPaperBoundary.perspective(gray, W, H);
        int[] calls = {0};
        var result = DistantSheet.read(camera, gray, W, H, (pixels, w, h) -> {
            calls[0]++;
            assertEquals(W, w);
            assertEquals(1600, h);
            assertEquals(255, pixels[2 * w + 2] & 255);
            return new byte[pixels.length];
        }, raster -> {
            calls[0]++;
            assertEquals(raster.gray().length, raster.labels().length);
            return new ScorePageInterpretation(List.of(), List.of());
        });
        assertNull(result);
        assertEquals(2, calls[0]);
    }
}
