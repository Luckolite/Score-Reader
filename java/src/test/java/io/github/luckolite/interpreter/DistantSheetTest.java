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

    @Test public void recoversSmallSheetsEvenWhenGridRowsMissAllTheInk() {
        int width = 1920, height = 1920;
        for (int surround : new int[]{65, 240, 255}) {
            byte[] photo = new byte[width * height];
            Arrays.fill(photo, (byte) surround);
            for (int y = 0; y < 480; y++) {
                int at = (600 + y) * width + 180;
                Arrays.fill(photo, at, at + 360, (byte) 255);
                int rule = y % 90 - 20;
                if (rule >= 0 && rule <= 16 && rule % 4 == 0)
                    Arrays.fill(photo, at + 30, at + 330, (byte) 30);
            }
            var camera = CameraPaperBoundary.perspective(photo, width, height);
            assertNotNull("surround " + surround, camera);
            assertTrue(camera.distant);
            assertEquals(360, camera.source(.5, .5).x() * width, 1);
            assertTrue(camera.source(0, 0).y() * height < 620);
            assertTrue(camera.source(1, 1).y() * height > 996);
        }
    }

    @Test public void distinguishesNarrowMarginsFromMissingEdges() {
        for (int surround : new int[]{60, 240}) {
            for (int left : new int[]{1, 7, 589, 599}) {
                var camera = CameraPaperBoundary.perspective(page(surround, left, true), W, H);
                assertNotNull(camera);
                assertEquals(left, camera.source(0, 0).x() * W, .01);
                assertEquals(left + 600, camera.source(1, 1).x() * W, .01);
            }
            assertNull(CameraPaperBoundary.perspective(page(surround, 0, true), W, H));
            assertNull(CameraPaperBoundary.perspective(page(surround, 600, true), W, H));
        }
    }

    @Test public void keepsPalePaperAboveDarkHeaderStrokes() {
        byte[] photo = page(240, 300, true);
        for (int y : new int[]{128, 136, 139, 140})
            Arrays.fill(photo, y * W + 345, y * W + 855, (byte) 25);
        var camera = CameraPaperBoundary.perspective(photo, W, H);
        assertNotNull(camera);
        assertEquals(100, camera.source(.5, 0).y() * H, .01);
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

    @Test public void ignoresDetachedHighlightsAndFollowsShadowedPaper() {
        byte[] photo = page(60, 240, true);
        for (int y = 100; y < 900; y++) {
            for (int x = 240; x < 840; x++)
                if (photo[y * W + x] == -1) photo[y * W + x] = (byte) (145 + (x - 240) / 6);
            Arrays.fill(photo, y * W + 920, y * W + 990, (byte) 255);
        }
        var camera = CameraPaperBoundary.perspective(photo, W, H);
        assertNotNull(camera);
        assertEquals(240, camera.source(0, 0).x() * W, 1);
        assertEquals(840, camera.source(1, 1).x() * W, 1);
    }

    @Test public void straightensWhiteSurroundWithoutLosingFaintMarkings() {
        byte[] input = page(255, 300, true);
        byte[] photo = new byte[input.length];
        Arrays.fill(photo, (byte) 255);
        for (int x = 340; x < 860; x++)
            for (int y = 100; y < 900; y++)
                photo[(y + (x - 340) / 12) * W + x] = input[y * W + x];
        photo[10 * W + 9] = (byte) 230;
        photo[90 * W + 278] = photo[90 * W + 279] = (byte) 230;
        var camera = CameraPaperBoundary.perspective(photo, W, H);
        assertNotNull(camera);
        var mark = camera.analysis(278.0 / W, 90.0 / H);
        assertTrue(mark.x() > 0 && mark.y() > 0);
        assertTrue(camera.source(1, 0).y() - camera.source(0, 0).y() > .04);
    }

    @Test public void refusesCompetingPagesAndContinuousRuling() {
        byte[] photo = page(70, 60, true);
        for (int y = 100; y < 900; y++)
            Arrays.fill(photo, y * W + 710, y * W + 1140, (byte) 255);
        assertNull(CameraPaperBoundary.perspective(photo, W, H));
        photo = page(70, 300, false);
        for (int y = 120; y < 880; y += 8)
            Arrays.fill(photo, y * W + 345, y * W + 855, (byte) 60);
        assertNull(CameraPaperBoundary.perspective(photo, W, H));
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
