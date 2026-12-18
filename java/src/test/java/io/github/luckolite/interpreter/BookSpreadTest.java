// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;

import static org.junit.Assert.*;

public class BookSpreadTest {
    private static final int W = 1440, H = 1440;

    private static byte[] book(boolean both) {
        byte[] g = new byte[W * H];
        Arrays.fill(g, (byte) 53);
        for (int y = 320; y < 1110; y++) {
            int seam = 720 - (y - 720) / 8;
            for (int x = seam - 450; x < seam + 450; x++) {
                int dx = x - seam;
                int tone = Math.min(215, 83 + Math.abs(dx) * 2);
                int row = y - 430 - dx / (dx < 0 ? 12 : 8);
                if (row >= 0 && row < 570 && row % 140 <= 33 && row % 140 % 8 < 2
                        && Math.abs(dx) > 60 && Math.abs(dx) < 406 && (both || dx < 0))
                    tone = 34;
                g[y * W + x] = (byte) tone;
            }
        }
        return g;
    }

    @Test public void followsSlopingBindingAndKeepsPagesInReadingOrder() {
        var gray = book(true);
        var pages = BookSpread.detect(gray, W, H);
        assertEquals(2, pages.size());
        for (var page : pages) {
            var plane = page.plane();
            assertEquals(-.125, plane.lean(), .03);
            assertEquals(720, plane.x(plane.fold(), .5) * W, 12);
            assertTrue(plane.slope() > .04);
            double x = (page.left() + page.right()) / 2;
            double y = page.sourceY(x, .4);
            double u = page.sourceX(x, y);
            assertEquals(x, page.analysisX(u, y), 1e-6);
            assertEquals(.4, page.analysisY(x, y), 1e-6);
            var crop = ScoreLayoutRaster.crop(page, gray, W, H, 512);
            assertNotNull(crop);
            assertEquals(crop.width() * crop.height(), crop.gray().length);
        }
        assertEquals(pages.get(0).right(), pages.get(1).left(), 0);
    }

    @Test public void scalingProtectsSmallerStavesAndNeverEnlargesTheRequest() {
        var wide = new ScoreImageLayout.Region(0, 0, .5, 1, 0,
                new BookSpread.Plane(.5, .5, 0, 0, 33.0 / 2048));
        var fine = new ScoreImageLayout.Region(.5, 0, 1, 1, 0,
                new BookSpread.Plane(.5, .5, 0, 0, 9.0 / 1024));
        var medium = new ScoreImageLayout.Region(.5, 0, 1, 1, 0,
                new BookSpread.Plane(.5, .5, 0, 0, 10.0 / 1024));
        assertEquals(1024, BookSpread.analysisWidth(Arrays.asList(wide, medium), 2048));
        assertEquals(2048, BookSpread.analysisWidth(Arrays.asList(wide, fine), 2048));
        assertEquals(960, BookSpread.analysisWidth(Arrays.asList(wide, medium), 960));
        assertEquals(2048, BookSpread.analysisWidth(Arrays.asList(
                new ScoreImageLayout.Region(0, 0, 1, 1, 1)), 2048));
    }

    @Test public void shadowAndOnePageOfMusicAreInsufficient() {
        assertTrue(BookSpread.detect(book(false), W, H).isEmpty());
        assertTrue(BookSpread.detect(new byte[W * H], W, H).isEmpty());
    }
}
