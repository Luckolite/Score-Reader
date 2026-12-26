// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;

import static org.junit.Assert.*;

public class ScoreImageLayoutTest {
    private static final int W = 1200;
    private static final int H = 850;

    private static void rect(byte[] page, int w, int x, int y, int width, int height, int tone) {
        for (int row = y; row < y + height; row++)
            Arrays.fill(page, row * w + x, row * w + x + width, (byte) tone);
    }

    private static byte[] spread(int surround, int lines, boolean right) {
        byte[] page = new byte[W * H];
        Arrays.fill(page, (byte) surround);
        for (int x : new int[]{30, 620}) {
            rect(page, W, x, 30, 550, 790, 255);
            if (!right && x > W / 2) continue;
            for (int y = 140; y < 740; y += 120) {
                for (int rule = 0; rule < lines; rule++)
                    rect(page, W, x + 25, y + rule * 7, 500, 1, 0);
                for (int i = 0; i < 12; i++) {
                    int xx = x + 53 + 35 * i;
                    rect(page, W, xx, y - 6, 1, 23, 0);
                    rect(page, W, xx - 6, y + 15, 7, 5, 0);
                }
            }
        }
        return page;
    }

    @Test public void narrowResampledBindingKeepsBothPaperEdges() {
        int w = 2048;
        byte[] page = new byte[w * H];
        Arrays.fill(page, (byte) 166);
        rect(page, w, 30, 30, 925, 790, 255);
        rect(page, w, 955, 30, 1, 790, 191);
        rect(page, w, 956, 30, 1, 790, 172);
        rect(page, w, 957, 30, 1, 790, 192);
        rect(page, w, 958, 30, 1060, 790, 230);
        assertEquals(956, ScoreImageLayout.refineBinding(page, w, 954));
        assertEquals(960, ScoreImageLayout.refineBinding(page, w, 960));
        assertEquals(530, ScoreImageLayout.refineBinding(page, w, 530));
    }

    @Test public void twoSheetsKeepAllFourEdgesAndReadingOrder() {
        var regions = ScoreImageLayout.detect(spread(100, 5, true), W, H);
        assertEquals(2, regions.size());
        assertEquals(new ScoreImageLayout.Region(30.0/W, 30.0/H, 580.0/W, 820.0/H, 0), regions.get(0));
        assertEquals(new ScoreImageLayout.Region(620.0/W, 30.0/H, 1170.0/W, 820.0/H, 0), regions.get(1));
    }

    @Test public void whiteGutterDoesNotConsumeEitherStaff() {
        var regions = ScoreImageLayout.detect(spread(255, 5, true), W, H);
        assertEquals(2, regions.size());
        assertEquals(.5, regions.get(1).left(), .01);
        assertEquals(regions.get(0).right(), regions.get(1).left(), 0);
        assertEquals(0, regions.get(0).left(), 0);
        assertEquals(1, regions.get(1).right(), 0);
    }

    @Test public void narrowGutterStillRequiresTwoIndependentSystems() {
        byte[] page = spread(255, 5, true);
        for (int y = 140; y < 740; y += 120)
            for (int rule = 0; rule < 5; rule++) {
                rect(page, W, 540, y + 7 * rule, 48, 1, 0);
                rect(page, W, 612, y + 7 * rule, 48, 1, 0);
            }
        var regions = ScoreImageLayout.detect(page, W, H);
        assertEquals(2, regions.size());
        assertEquals(.5, regions.get(0).right(), .005);
    }

    @Test public void touchingPhotographsKeepTheSeamThroughUnevenLight() {
        byte[] page = spread(255, 5, true);
        int seam = W / 2 - 18;
        for (int y = 0; y < H; y++) {
            int light = y * 42 / H;
            for (int x = 0; x < W; x++) {
                int i = y * W + x;
                if (page[i] != 0) page[i] = (byte) ((x < seam ? 162 : 206) + light);
            }
        }
        var regions = ScoreImageLayout.detect(page, W, H);
        assertEquals(2, regions.size());
        assertEquals((double) seam / W, regions.get(0).right(), 0);
        assertEquals(regions.get(0).right(), regions.get(1).left(), 0);
    }

    @Test public void dimPaperAndTiltedStavesRetainThePageEdges() {
        byte[] source = spread(100, 5, true);
        byte[] page = source.clone();
        for (int y = 30; y < H - 30; y++) {
            for (int x = 30; x < W - 30; x++) {
                if (x >= 580 && x < 620) continue;
                int originalY = x < 580 ? y : Math.max(30, y - (x - 620) / 25);
                page[y * W + x] = source[originalY * W + x] == 0 ? 0 : (byte) 173;
            }
        }
        var regions = ScoreImageLayout.detect(page, W, H);
        assertEquals(2, regions.size());
        assertEquals(new ScoreImageLayout.Region(30.0/W, 30.0/H, 580.0/W, 820.0/H, 0), regions.get(0));
        assertEquals(new ScoreImageLayout.Region(620.0/W, 30.0/H, 1170.0/W, 820.0/H, 0), regions.get(1));
    }

    @Test public void ambiguousLayoutsKeepTheOriginalRead() {
        assertTrue(ScoreImageLayout.detect(null, W, H).isEmpty());
        assertTrue(ScoreImageLayout.detect(new byte[5], W, H).isEmpty());
        assertTrue(ScoreImageLayout.detect(spread(100, 0, true), W, H).isEmpty());
        assertTrue(ScoreImageLayout.detect(spread(100, 5, false), W, H).isEmpty());
        assertTrue(ScoreImageLayout.detect(spread(100, 6, true), W, H).isEmpty());
        byte[] continuous = spread(255, 5, true);
        for (int y = 140; y < 740; y += 120)
            for (int rule = 0; rule < 5; rule++)
                rect(continuous, W, 540, y + 7 * rule, 140, 1, 0);
        assertTrue(ScoreImageLayout.detect(continuous, W, H).isEmpty());
    }

    private static byte[] turn(byte[] p, int width, int height) {
        byte[] out = new byte[p.length];
        for (int i = 0; i < p.length; i++)
            out[(i % width) * height + height - 1 - i / width] = p[i];
        return out;
    }

    @Test public void repeatedBassClefsConfirmClockwiseAndInvertedScans() {
        byte[] p = new byte[700 * 950];
        Arrays.fill(p, (byte) 255);
        // A separate hand-drawn clef, with the two dots bracketing the F line.
        String[] bass = {
            "  #####     ", " #   ###    ", "#      ## ##", "###    ## ##",
            "####   ##   ", "###    ##   ", "       ## ##", "       ## ##",
            "      ##    ", "      ##    ", "     ##     ", "    ##      ",
            "   ##       ", "  ##        ", " #          ", "#           "
        };
        for (int y = 120; y < 820; y += 165) {
            for (int line = 0; line < 5; line++)
                rect(p, 700, 55, y + 9 * line, 590, 1, 0);
            for (int row = 0; row < bass.length; row++)
                for (int x = 0; x < 12; x++)
                    if (bass[row].charAt(x) == '#') rect(p, 700, 61 + x * 2, y + row * 2, 2, 2, 0);
        }
        int width = 700, height = 950;
        assertTrue(ScoreImageLayout.detect(p, width, height).isEmpty());
        for (int angle = 1; angle < 4; angle++) {
            p = turn(p, width, height);
            int originalWidth = width;
            width = height;
            height = originalWidth;
            var regions = ScoreImageLayout.detect(p, width, height);
            assertEquals(1, regions.size());
            assertEquals(new ScoreImageLayout.Region(0, 0, 1, 1, angle), regions.get(0));
        }
    }

    @Test public void insetRequiresBothMarginsAndAnActualHigherResolutionStaff() {
        int w = 2048, h = 180;
        var page = new byte[w * h];
        Arrays.fill(page, (byte)255);
        for (int y = 60; y <= 84; y += 6)
            Arrays.fill(page, y * w + 314, y * w + 1514, (byte)0);
        var regions = ScoreImageLayout.detect(page, w, h);
        assertTrue(ScoreImageLayout.insetSystem(regions, w, h));
        var crop = regions.get(0);
        assertEquals(299.0 / w, crop.left(), 1e-6);
        assertEquals(1529.0 / w, crop.right(), 1e-6);
        assertFalse(ScoreImageLayout.sufficientDetail(crop, null, w, h));
        assertFalse(ScoreImageLayout.sufficientDetail(crop,
                new DistantSheet.Original(page, w, h), w, h));
        assertTrue(ScoreImageLayout.sufficientDetail(crop,
                new DistantSheet.Original(new byte[4 * w * h], 2 * w, 2 * h), w, h));
        page[2] = 0;
        assertTrue(ScoreImageLayout.detect(page, w, h).isEmpty());
        page[2] = (byte)255;
        Arrays.fill(page, 90 * w + 314, 90 * w + 1514, (byte)0);
        assertTrue(ScoreImageLayout.detect(page, w, h).isEmpty());
    }

    @Test public void insetUsesModeratelySharperSourceOnlyWithMatchingStaffGeometry() {
        int w = 2048, h = 224;
        var preview = wideStaff(w, h, .11, .89, 6);
        var regions = ScoreImageLayout.detect(preview, w, h);
        assertTrue(ScoreImageLayout.insetSystem(regions, w, h));
        var region = regions.get(0);
        int originalWidth = 2400, originalHeight = Math.round((float) h * originalWidth / w);
        var original = wideStaff(originalWidth, originalHeight, .11, .89, 7);
        assertTrue(ScoreImageLayout.sufficientDetail(region,
                new DistantSheet.Original(original, originalWidth, originalHeight), w, h));
        var shifted = wideStaff(originalWidth, originalHeight, .16, .94, 7);
        assertFalse(ScoreImageLayout.sufficientDetail(region,
                new DistantSheet.Original(shifted, originalWidth, originalHeight), w, h));
        Arrays.fill(original, (byte)255);
        assertFalse(ScoreImageLayout.sufficientDetail(region,
                new DistantSheet.Original(original, originalWidth, originalHeight), w, h));
    }

    private static byte[] wideStaff(int width, int height, double left, double right, int gap) {
        var image = new byte[width * height];
        Arrays.fill(image, (byte)255);
        for (int system : new int[] {height / 4, height / 2}) {
            for (int line = 0; line < 5; line++)
                rect(image, width, (int)Math.round(width * left), system + line * gap,
                        (int)Math.round(width * (right - left)), 1, 0);
        }
        return image;
    }
}
