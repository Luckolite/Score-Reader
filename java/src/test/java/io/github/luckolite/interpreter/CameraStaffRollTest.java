// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class CameraStaffRollTest {
    private static final int WIDTH = 880;
    private static final int HEIGHT = 700;
    private static final int[] STAFF_TOPS = {-112, 36};

    private record Image(byte[] labels, byte[] gray) {}

    @Test public void recoversBothRollDirectionsWithoutPaperEdges() {
        for (double slope : new double[] {-.202, .202}) {
            Image image = page(slope);
            var frame = CameraStaffRoll.detect(image.labels, image.gray, WIDTH, HEIGHT);
            assertNotNull(frame);
            var corrected = frame.rectify(image.labels, image.gray, image.gray, WIDTH, HEIGHT);
            assertNotNull(corrected);
            assertEquals(0, StaffLabelProjection.estimateStaffSlope(
                    corrected.labels(), corrected.width(), corrected.height()), .003f);
            var from = frame.source(.2, .4);
            var to = frame.source(.8, .4);
            double dx = (to.x() - from.x()) * WIDTH, dy = (to.y() - from.y()) * HEIGHT;
            assertEquals(slope, dy / dx, .002);
            var restored = frame.analysis(from.x(), from.y());
            assertEquals(.2, restored.x(), .00001);
            assertEquals(.4, restored.y(), .00001);
        }
    }

    @Test public void declinesHorizontalStavesAndUnprintedSemanticLines() {
        var upright = page(0);
        assertNull(CameraStaffRoll.detect(upright.labels, upright.gray, WIDTH, HEIGHT));
        var rolled = page(.202);
        Arrays.fill(rolled.gray, (byte) 255);
        assertNull(CameraStaffRoll.detect(rolled.labels, rolled.gray, WIDTH, HEIGHT));
    }

    @Test public void distinguishesScanShearFromMildRollInBothDirections() {
        for (double slope : new double[]{-.048, .048}) {
            for (boolean shear : new boolean[]{false, true}) {
                var image = page(slope, shear);
                var frame = CameraStaffRoll.detect(image.labels, image.gray, WIDTH, HEIGHT);
                assertNotNull(frame);
                var origin = frame.source(.2, .2);
                var across = frame.source(.8, .2);
                var down = frame.source(.2, .8);
                assertEquals(slope, HEIGHT * (across.y() - origin.y())
                        / (WIDTH * (across.x() - origin.x())), .002);
                assertEquals(shear ? 0 : -slope, WIDTH * (down.x() - origin.x())
                        / (HEIGHT * (down.y() - origin.y())), .002);
                var corrected = frame.rectify(image.labels, image.gray, image.gray, WIDTH, HEIGHT);
                assertNotNull(corrected);
                assertEquals(0, StaffLabelProjection.estimateStaffSlope(
                        corrected.labels(), corrected.width(), corrected.height()), .003f);
                if (shear) {
                    assertEquals((frame.source(1, 0).x() - frame.source(0, 0).x()) * WIDTH,
                            corrected.width(), .51);
                }
            }
        }
    }

    @Test public void mildRollNeedsPrintedFiveLineEvidence() {
        var tilted = page(.044);
        var flat = page(0);
        assertNull(CameraStaffRoll.detect(tilted.labels, flat.gray, WIDTH, HEIGHT));
    }

    private static Image page(double slope) {
        return page(slope, false);
    }

    private static Image page(double slope, boolean shear) {
        byte[] labels = new byte[WIDTH * HEIGHT], gray = new byte[labels.length];
        Arrays.fill(gray, (byte) 255);
        double cosine = shear ? 1 : 1 / Math.sqrt(1 + slope * slope), sine = slope * cosine;
        for (int y = 0; y < HEIGHT; y++) {
            double dy = y + .5 - HEIGHT * .5;
            for (int x = 0; x < WIDTH; x++) {
                double dx = x + .5 - WIDTH * .5;
                double u = cosine * dx + (shear ? 0 : sine * dy), v = cosine * dy - sine * dx;
                if (Math.abs(u) > 360) continue;
                for (int top : STAFF_TOPS) {
                    if (v >= top && v <= top + 68 && Math.abs(Math.IEEEremainder(u, 84)) < 1.25) {
                        labels[y * WIDTH + x] = OmrMeasurePostProcessor.STEM_OR_REST;
                        gray[y * WIDTH + x] = 0;
                    }
                    for (int staffLine = 0; staffLine < 5; staffLine++)
                        if (Math.abs(v - (top + 17 * staffLine)) <= 1) {
                            labels[y * WIDTH + x] = OmrMeasurePostProcessor.STAFF;
                            gray[y * WIDTH + x] = 0;
                        }
                }
            }
        }
        return new Image(labels, gray);
    }

    @Test public void shadowedPaperNeedsFourBordersAndExteriorNotationClutter() {
        int w = 768, h = 1024;
        byte[] labels = new byte[w * h], gray = new byte[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = y * w + x;
                if (x < 60 || x >= w - 60 || y < 90 - x / 20 || y >= h - 70 + x / 24) {
                    gray[i] = (byte) (55 + ((x / 14 + y / 13) % 2) * 30);
                    labels[i] = x % 15 < 7 ? OmrMeasurePostProcessor.STAFF : OmrMeasurePostProcessor.NOTEHEAD;
                } else {
                    gray[i] = (byte) (y > h - 160 ? 122 : 205);
                    if (y > 180 && y < h - 210 && x > 100 && x < w - 100) {
                        if (y % 140 < 75 && y % 16 < 3) labels[i] = OmrMeasurePostProcessor.STAFF;
                        else if (x % 40 < 11 && y % 85 < 12) labels[i] = OmrMeasurePostProcessor.NOTEHEAD;
                        if (labels[i] != 0) gray[i] = 44;
                    }
                }
            }
        }
        var camera = CameraStaffRoll.detect(labels, gray, w, h);
        assertNotNull(camera);
        assertEquals(.09, camera.source(0, 0).x(), .015);
        assertEquals(.96, camera.source(1, 1).y(), .02);
        byte[] noBottom = gray.clone();
        Arrays.fill(noBottom, w * (h - 90), noBottom.length, (byte) 122);
        assertNull(CameraPaperBoundary.clutteredFrame(labels, noBottom, w, h));
        byte[] blank = labels.clone();
        Arrays.fill(blank, 140 * w, (h - 140) * w, (byte) 0);
        assertNull(CameraPaperBoundary.clutteredFrame(blank, gray, w, h));
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                if (x < 70 || x > w - 70 || y < 100 || y > h - 100) labels[y * w + x] = 0;
        assertNull(CameraPaperBoundary.clutteredFrame(labels, gray, w, h));
    }

    @Test public void rolledPianoRowsMustShowFiveLinesAcrossBothSides() {
        int w = 1024, h = 560;
        for (int strings : new int[]{6, 7}) {
            var tab = new TablatureDecoder.Staff(160, strings == 6 ? 14 : 7, -1,
                    java.util.List.of(), java.util.List.of(), strings, java.util.List.of());
            byte[] pixels = new byte[w * h];
            Arrays.fill(pixels, (byte) 234);
            for (int x = 0; x < w; x++) {
                int top = 164 + Math.round(21f * x / w) - 10;
                if (strings == 7) top -= 11;
                for (int row = 0; row < 5; row++)
                    for (int dy = -2; dy <= 2; dy++) pixels[(top + 14 * row + dy) * w + x] = 35;
            }
            assertTrue(TablatureDecoder.staggeredFiveLines(tab, pixels, w, h));
            Arrays.fill(pixels, (byte) 234);
            for (int x = 0; x < w; x++) {
                int top = 160 + Math.round(21f * x / w) - 10;
                for (int row = 0; row < strings; row++)
                    for (int dy = -2; dy <= 2; dy++)
                        pixels[(top + Math.round(tab.gap() * row) + dy) * w + x] = 35;
            }
            assertFalse(TablatureDecoder.staggeredFiveLines(tab, pixels, w, h));
        }
    }

    private static Image paddedRow(int width, int left, boolean connected, double slope) {
        return paddedRow(width, left, connected, slope, 14);
    }

    private static Image paddedRow(int width, int left, boolean connected, double slope, int firstHead) {
        byte[] labels = new byte[width * 184], gray = new byte[width * 184];
        Arrays.fill(gray, (byte) 255);
        for (int top : new int[] {38, 112}) {
            for (int line = 0; line < 5; line++) {
                int at = (top + 8 * line) * width + left;
                Arrays.fill(labels, at, at + 361, OmrMeasurePostProcessor.STAFF);
                Arrays.fill(gray, at, at + 361, (byte) 25);
            }
            for (int x = left + firstHead; x < left + 360; x += 72) {
                for (int y = top + 10; y < top + 16; y++) {
                    int at = y * width + x;
                    Arrays.fill(labels, at, at + 8, OmrMeasurePostProcessor.NOTEHEAD);
                    Arrays.fill(gray, at, at + 8, (byte) 15);
                }
            }
        }
        for (int x = left; x <= left + 360; x += 72) {
            for (int y = 38; y <= 144; y++) {
                if (!connected && y > 70 && y < 112) continue;
                gray[y * width + x] = 0;
                labels[y * width + x] = OmrMeasurePostProcessor.STEM_OR_REST;
            }
        }
        var image = new Image(new byte[labels.length], new byte[gray.length]);
        Arrays.fill(image.gray, (byte) 255);
        for (int x = left; x <= left + 360; x++) {
            int dy = (int) Math.round(slope * (x - left - 180)) * width;
            for (int i = 38 * width + x; i <= 144 * width + x; i += width) {
                image.labels[i + dy] = labels[i];
                image.gray[i + dy] = gray[i];
            }
        }
        return image;
    }

    @Test public void smallTiltRequiresCompleteIsolatedPrintedPair() {
        int width = 2112;
        for (int left : new int[] {75, 1600}) {
            for (double slope : new double[] {-.009, .009}) {
                var pair = paddedRow(width, left, true, slope);
                var apart = paddedRow(width, left, false, slope);
                assertNotNull(CameraStaffRoll.detect(pair.labels, pair.gray, width, 184));
                assertNull(CameraStaffRoll.detect(apart.labels, apart.gray, width, 184));
                assertNull(CameraStaffRoll.detect(pair.labels, apart.gray, width, 184));
                pair.gray[92 * width + width / 2] = (byte) 225;
                assertNull(CameraStaffRoll.detect(pair.labels, pair.gray, width, 184));
            }
        }
        var clipped = paddedRow(width, 0, true, .009);
        assertNull(CameraStaffRoll.detect(clipped.labels, clipped.gray, width, 184));
        var flat = paddedRow(width, 500, true, 0);
        assertNull(CameraStaffRoll.detect(flat.labels, flat.gray, width, 184));
    }

    @Test public void unequalCameraEndpointsNeedOneRuleWithinBothMargins() {
        int width = 2112, left = 832;
        var pair = paddedRow(width, left, true, .009);
        for (int y = 95; y <= 152; y++) {
            int edge = y * width + left;
            if (pair.labels[edge + 1] == OmrMeasurePostProcessor.STAFF)
                Arrays.fill(pair.labels, edge - 9, edge, OmrMeasurePostProcessor.STAFF);
        }
        assertNotNull(CameraStaffRoll.detect(pair.labels, pair.gray, width, 184));
        // A similarly strong divider near only one endpoint is insufficient.
        for (int y = 35; y <= 142; y++) {
            int edge = y * width + left;
            pair.gray[edge] = (byte) 255;
            pair.gray[edge + 5] = 0;
        }
        assertNull(CameraStaffRoll.detect(pair.labels, pair.gray, width, 184));
    }

    @Test public void verifiedPairUsesOnlyThePlaneThatProvedItsBars() {
        int width = 2112;
        var pair = paddedRow(width, 832, true, .009);
        var camera = CameraStaffRoll.detect(pair.labels, pair.gray, width, 184);
        assertNotNull(camera);
        var washed = paddedRow(width, 832, false, .009).gray;
        var selected = camera.rectify(pair.labels, pair.gray, washed, width, 184);
        assertSame(selected.gray(), selected.corrected());
        var other = camera.rectify(pair.labels, pair.gray.clone(), washed, width, 184);
        assertFalse(Arrays.equals(other.gray(), other.corrected()));
        var relabeled = camera.rectify(pair.labels.clone(), pair.gray, washed, width, 184);
        assertFalse(Arrays.equals(relabeled.gray(), relabeled.corrected()));
    }

    @Test public void hiddenRailStartsNeedUnbrokenPrintedStaffsWithoutAnAttack() {
        int width = 2112, left = 832;
        var image = paddedRow(width, left, true, .009, 50);
        for (int y = 20; y < 155; y++) {
            int start = y * width + left;
            Arrays.fill(image.labels, start, start + 17, (byte) 0);
            for (int x = 1; x < 17; x++)
                if ((image.gray[start + x] & 255) < 50) image.gray[start + x] = (byte) 185;
        }
        assertNotNull(CameraStaffRoll.detect(image.labels, image.gray, width, 184));
        byte[] broken = image.gray.clone(), filled = image.gray.clone(), attack = image.labels.clone();
        for (int y = 20; y < 155; y++) {
            int start = y * width + left;
            Arrays.fill(broken, start + 4, start + 8, (byte) 255);
            Arrays.fill(filled, start + 1, start + 17, (byte) 20);
            if (y >= 43 && y < 51) Arrays.fill(attack, start + 3, start + 11, OmrMeasurePostProcessor.NOTEHEAD);
        }
        assertNull(CameraStaffRoll.detect(image.labels, broken, width, 184));
        assertNull(CameraStaffRoll.detect(image.labels, filled, width, 184));
        assertNull(CameraStaffRoll.detect(attack, image.gray, width, 184));
    }
}
