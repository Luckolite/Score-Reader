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

    private static byte[] framed(int background, int paper, int top) {
        byte[] image = new byte[1920 * 1440];
        Arrays.fill(image, (byte) background);
        score(image, 200, top, 750, 1000, paper);
        return image;
    }

    private static void score(byte[] image, int x, int y, int w, int h, int paper) {
        fill(image, x, y, w, h, paper);
        for (int i = 0; i < 5; i++)
            for (int k = 0; k < 5; k++)
                fill(image, x + w / 12, y + h / 16 + i * h / 5 + k * w / 75, w - w / 6, 2, 25);
    }

    private static void fill(byte[] image, int x, int y, int w, int h, int tone) {
        for (int row = Math.max(0, y); row < y + h; row++)
            Arrays.fill(image, row * 1920 + x, row * 1920 + x + w, (byte) tone);
    }

    @Test public void rechecksOnlyAnIsolatedOutlineAndRequiresFreshStaffEvidence() {
        byte[] preview = page(50, 300, false);
        var probe = new DistantSheet.Probe();
        assertNull(CameraPaperBoundary.perspective(preview, W, H, probe));
        assertTrue(probe.pending());
        assertNull(probe.verify(null, W, H));
        byte[] pixels = new byte[4 * W * H];
        Arrays.fill(pixels, (byte) 255);
        var source = new DistantSheet.Original(pixels, 2 * W, 2 * H);
        assertNull(probe.verify(source, W, H));
        assertNull(probe.verify(source, W, H + 10));
        for (int staff = 0; staff < 5; staff++) {
            for (int line = 0; line < 5; line++) {
                int start = (310 + staff * 320 + line * 16) * 2 * W;
                for (int y = 0; y < 3; y++)
                    Arrays.fill(pixels, start + y * 2 * W + 690, start + y * 2 * W + 1710, (byte) 20);
            }
        }
        var camera = probe.verify(source, W, H);
        assertNotNull(camera);
        assertEquals(W, DistantSheet.crop(camera, preview, W, H, source).width());
        var solo = new ScoreNoteEvent(0, .2f, 1, 0, 1, .45f, false, 0);
        assertFalse(DistantSheet.acceptsRescue(new ScorePageInterpretation(List.of(), List.of(solo)),
                camera, source));
        var treble = solo.withClef(ScoreNoteEvent.CLEF_TREBLE);
        assertTrue(DistantSheet.acceptsRescue(new ScorePageInterpretation(List.of(), List.of(treble)),
                camera, source));
        var upper = new ScoreNoteEvent(0, .2f, 1, 0, 2, .45f, false, 0).withClef(ScoreNoteEvent.CLEF_TREBLE);
        var pair = new ScorePageInterpretation(List.of(), List.of(upper));
        assertFalse(DistantSheet.acceptsRescue(pair, camera, new DistantSheet.Original(preview, W, H)));
        assertTrue(DistantSheet.acceptsRescue(pair, camera, source));
        Arrays.fill(preview, (byte) 255);
        probe = new DistantSheet.Probe();
        assertNull(CameraPaperBoundary.perspective(preview, W, H, probe));
        assertFalse(probe.pending());
    }

    @Test public void usesOriginalDetailAndDeskewsPrintIndependentlyOfPaper() {
        int width = 2048, height = 1800;
        for (int rise : new int[]{-25, 0, 25}) {
            byte[] preview = new byte[width * height];
            Arrays.fill(preview, (byte) 50);
            for (int y = 200; y < 1600; y++)
                Arrays.fill(preview, y * width + 512, y * width + 1536, (byte) 255);
            for (int x = 64; x < 960; x++) {
                int skew = Math.round((x - 512) * rise / 1024f);
                for (int staff = 0; staff < 5; staff++) {
                    for (int line = 0; line < 5; line++) {
                        int y = 300 + staff * 260 + line * 17 + skew;
                        preview[y * width + 512 + x] = preview[(y + 1) * width + 512 + x] = 25;
                    }
                }
            }
            var camera = CameraPaperBoundary.perspective(preview, width, height);
            assertNotNull(camera);
            var l = camera.analysis(640.0 / width, (300 - rise * .375) / height);
            var r = camera.analysis(1408.0 / width, (300 + rise * .375) / height);
            assertEquals(l.y(), r.y(), .001);
            byte[] original = new byte[preview.length * 4];
            Arrays.fill(original, (byte) 171);
            var crop = DistantSheet.crop(camera, preview, width, height,
                    new DistantSheet.Original(original, width * 2, height * 2));
            assertTrue(crop.width() >= 1024 && crop.width() <= 1280);
            var retained = camera.rectify(new byte[preview.length], preview, preview, width, height);
            assertEquals(crop.width(), retained.width());
            assertEquals(crop.height(), retained.height());
            assertEquals(171, crop.gray()[crop.gray().length / 2 + crop.width() / 2] & 255);
            if (rise != 0) assertTrue((crop.gray()[0] & 255) == 255
                    || (crop.gray()[crop.width() - 1] & 255) == 255);
            for (int x : new int[]{512, 1536}) {
                for (int y : new int[]{200, 1600}) {
                    var kept = camera.analysis((double) x / width, (double) y / height);
                    assertTrue(kept.y() >= -.00001 && kept.y() <= 1.00001);
                }
            }
        }
    }

    @Test public void keepsDenseStaffsAtFullAnalysisWidth() {
        byte[] preview = framed(60, 255, 200);
        var camera = CameraPaperBoundary.perspective(preview, 1920, 1440);
        assertNotNull(camera);
        assertEquals(1920, DistantSheet.crop(camera, preview, 1920, 1440, null).width());
        assertThrows(IllegalArgumentException.class, () -> DistantSheet.crop(camera, preview, 1920, 1440,
                new DistantSheet.Original(new byte[2048 * 512], 2048, 512)));
    }

    @Test public void partialSheetCannotStartAtARuleBelowTheFirstStaff() {
        for (int background : new int[]{50, 240}) {
            byte[] image = framed(background, 255, -10);
            fill(image, 300, 92, 550, 13, 25);
            assertNull(CameraPaperBoundary.perspective(image, 1920, 1440));
        }
    }

    @Test public void preservesTitleBetweenEdgeAndHeavyRule() {
        for (int background : new int[]{50, 240}) {
            byte[] image = framed(background, 255, 200);
            fill(image, 300, 207, 550, 13, 25);
            fill(image, 230, 201, 32, 6, 35);
            var camera = CameraPaperBoundary.perspective(image, 1920, 1440);
            assertNotNull(camera);
            assertEquals(200, camera.source(.5, 0).y() * 1440, .5);
            var title = camera.analysis(246.0 / 1920, 204.0 / 1440);
            assertTrue(title.y() > 0);
            var crop = camera.rectify(null, image, image, 1920, 1440);
            assertEquals(35, crop.gray()[(int) (title.y() * crop.height()) * crop.width()
                    + (int) (title.x() * crop.width())] & 255);
        }
    }

    @Test public void retainsBothScoresEvenWhenOneIsMuchSmaller() {
        for (int background : new int[]{50, 240}) {
            for (int secondary : new int[]{150, 255}) {
                byte[] image = framed(background, 255, 200);
                score(image, 1010, 200, 390, 520, secondary);
                assertNull(CameraPaperBoundary.perspective(image, 1920, 1440));
            }
        }
    }

    @Test public void recognizesDarkerPaperOnBrightSurround() {
        for (int paper : new int[]{135, 180, 225, 240}) {
            var camera = CameraPaperBoundary.perspective(framed(255, paper, 200), 1920, 1440);
            assertNotNull("paper " + paper, camera);
            assertEquals(200, camera.source(0, 0).x() * 1920, .5);
            assertEquals(1200, camera.source(1, 1).y() * 1440, .5);
        }
    }

    @Test public void darkRuleJustInsideGrayPaperDoesNotMoveTheEdge() {
        byte[] image = framed(255, 180, 200);
        fill(image, 300, 203, 550, 5, 25);
        var camera = CameraPaperBoundary.perspective(image, 1920, 1440);
        assertNotNull(camera);
        assertEquals(200, camera.source(.5, 0).y() * 1440, .5);
    }

    @Test public void followsSmoothLightingAcrossUnborderedScans() {
        for (int axis = 0; axis < 3; axis++) {
            byte[] image = framed(255, 255, 200);
            for (int y = 0; y < 1440; y++) {
                for (int x = 0; x < 1920; x++) {
                    int shade = axis == 0 ? 40 * x / 1920 : axis == 1 ? 40 * y / 1440
                            : 24 * (1919 - x) / 1920 + 20 * y / 1440;
                    int i = y * 1920 + x;
                    image[i] = (byte) Math.max(0, (image[i] & 255) - shade);
                }
            }
            var camera = CameraPaperBoundary.perspective(image, 1920, 1440);
            assertNotNull("axis " + axis, camera);
            assertTrue(camera.source(0, 0).x() * 1920 < 262);
            assertTrue(camera.source(1, 1).y() * 1440 > 1103);
        }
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
