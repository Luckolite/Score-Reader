// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;

public class CompactStaffRailRecoveryTest {
    private static final int W = 1280;
    private static final int H = 146;

    private record Image(byte[] label, byte[] gray) {}

    private static Image printed(double thickness, double uneven, int connections, boolean broken) {
        var label = new byte[W * H];
        var gray = new byte[W * H];
        Arrays.fill(gray, (byte) 250);
        for (double top : new double[] {24.5, 78.5}) {
            for (int line = 0; line < 5; line++) {
                double center = top + line * 5.5 + uneven * (line % 2);
                for (int y = (int) center - 4; y <= center + 4; y++) {
                    double distance = (y - center) / thickness;
                    int value = 250 - (int) Math.round(115 * Math.exp(-distance * distance / 2));
                    for (int x = 60; x < W - 50; x++) darken(gray, x, y, value);
                }
            }
            for (int x = 105; x < W - 90; x += 62) {
                int cy = (int) Math.round(top + 11);
                for (int y = cy - 1; y <= cy + 1; y++) for (int px = x - 1; px <= x + 1; px++) {
                    darken(gray, px, y, 126);
                    label[y * W + px] = OmrMeasurePostProcessor.NOTEHEAD;
                }
            }
        }
        for (int i = 0; i < connections; i++) {
            int x = 355 + 250 * i;
            for (int y = 24; y <= 101; y++)
                if (!broken || y < 58 || y > 67) darken(gray, x, y, 100);
        }
        return new Image(label, gray);
    }

    private static void darken(byte[] gray, int x, int y, int value) {
        int at = y * W + x;
        gray[at] = (byte) Math.min(gray[at] & 255, value);
    }

    @Test public void splitRulePhasesUseTwoIndependentConnectingBars() {
        var view = printed(.61, 0, 3, false);
        byte[] unchanged = view.gray().clone();
        var evidence = CompactStaffRailRecovery.prove(view.label(), view.gray(), W, H);
        assertNotNull(evidence);
        assertEquals(3, evidence.connectors().size());
        assertTrue(evidence.lower().top() > evidence.upper().bottom());
        byte[] prepared = evidence.geometryRaster(view.gray(), view.gray(), W);
        assertNotSame(view.gray(), prepared);
        var rows = new boolean[H];
        for (int y : evidence.upper().rows()) rows[y] = true;
        for (int y : evidence.lower().rows()) rows[y] = true;
        int changed = 0;
        for (int p = 0; p < prepared.length; p++) {
            if (prepared[p] != unchanged[p]) {
                assertTrue(rows[p / W]);
                changed++;
            }
        }
        assertTrue(changed > 0);
        assertArrayEquals(unchanged, view.gray());
    }

    @Test public void touchingButUnjoinedRowsAndTextureStayIndependent() {
        for (var control : new Image[] {
                printed(.61, 0, 0, false), printed(.61, 0, 1, false),
                printed(.61, 0, 3, true), printed(1.45, 0, 3, false),
                printed(.61, 1.25, 3, false)}) {
            assertNull(CompactStaffRailRecovery.prove(control.label(), control.gray(), W, H));
        }
        var empty = printed(.61, 0, 3, false);
        Arrays.fill(empty.label(), (byte) 0);
        assertNull(CompactStaffRailRecovery.prove(empty.label(), empty.gray(), W, H));
    }

    @Test public void aProvenFrameStaysWithItsPreparedPageAndCanBeReused() {
        var view = printed(.61, 0, 3, false);
        var source = view.gray();
        var prepared = source.clone();
        byte[] labels = view.label();
        var proof = CompactStaffRailRecovery.prove(labels, source, W, H);
        try (var memo = RegionalStaffSeeds.memoizePage()) {
            RegionalStaffSeeds.bindPreparedRasters(labels, prepared, W, H);
            RegionalStaffSeeds.bindCompactPair(labels, prepared, source, W, H, null);
            var lazy = RegionalStaffSeeds.compactPair(labels, prepared, W, H);
            assertNotNull(lazy);
            assertSame(lazy, RegionalStaffSeeds.compactPair(labels, prepared, W, H));
            RegionalStaffSeeds.bindCompactPair(labels, prepared, source, W, H, proof);
            assertSame(proof, RegionalStaffSeeds.compactPair(labels, prepared, W, H));
            try (var next = RegionalStaffSeeds.memoizePage()) {
                byte[] nextRaster = prepared.clone();
                RegionalStaffSeeds.bindPreparedRasters(labels, nextRaster, W, H);
                assertNull(RegionalStaffSeeds.compactPair(labels, nextRaster, W, H));
            }
            assertSame(proof, RegionalStaffSeeds.compactPair(labels, prepared, W, H));
            var newLabels = labels.clone();
            RegionalStaffSeeds.bindPreparedRasters(newLabels, prepared, W, H);
            assertNull(RegionalStaffSeeds.compactPair(newLabels, prepared, W, H));
        }
    }

    private static Image insetPair(int connections, boolean heads) {
        var label = new byte[W * H];
        var gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int top : new int[] {18, 92}) {
            for (int line = 0; line < 5; line++) {
                int offset = (top + line * 8) * W;
                Arrays.fill(label, offset + 62, offset + 351, OmrMeasurePostProcessor.STAFF);
                Arrays.fill(gray, offset + 62, offset + 351, (byte) 25);
            }
            if (heads) for (int x = 98; x < 350; x += 72)
                for (int y = top + 10; y <= top + 15; y++) {
                    Arrays.fill(label, y * W + x, y * W + x + 8, OmrMeasurePostProcessor.NOTEHEAD);
                    Arrays.fill(gray, y * W + x, y * W + x + 8, (byte) 18);
                }
        }
        for (int i = 0; i < 5; i++) {
            int x = 62 + i * 72;
            for (int y = 18; y <= 124; y++) {
                if (i > connections && i < 4 && y > 50 && y < 92) continue;
                gray[y * W + x] = 0;
                label[y * W + x] = OmrMeasurePostProcessor.STEM_OR_REST;
            }
        }
        return new Image(label, gray);
    }

    @Test public void wideMarginKeepsJoinedRowsAndPitchFrame() {
        var image = insetPair(3, true);
        var geometry = NativeDecoderStages.geometry(image.label(), image.gray(), W, H);
        assertEquals(4, geometry.measures().size());
        assertNotNull(geometry.compactPair());
        assertEquals(18, geometry.compactPair().upper().top());
        assertEquals(124, geometry.compactPair().lower().bottom());
    }

    @Test public void oneInteriorJoinOrEmptyGridCannotProveAnIsolatedPair() {
        for (var image : new Image[] {insetPair(1, true), insetPair(3, false)}) {
            var geometry = NativeDecoderStages.geometry(image.label(), image.gray(), W, H);
            assertTrue(geometry.measures().isEmpty());
            assertNull(geometry.compactPair());
        }
    }

    @Test public void whiteningCannotInventPrintedPitchSupport() {
        var image = insetPair(3, true);
        var source = insetPair(1, true);
        var geometry = NativeDecoderStages.geometry(image.label(), image.gray(), source.gray(), W, H, null, null);
        assertNull(geometry.compactPair());
        assertTrue(geometry.measures().isEmpty());
    }

    private static Image paddedRow(int width, int left, boolean connected, boolean openingRest) {
        byte[] labels = new byte[width * H], gray = new byte[width * H];
        Arrays.fill(gray, (byte) 255);
        for (int top : new int[] {18, 92}) {
            for (int line = 0; line < 5; line++) {
                int at = (top + 8 * line) * width + left;
                Arrays.fill(labels, at, at + 361, OmrMeasurePostProcessor.STAFF);
                Arrays.fill(gray, at, at + 361, (byte) 25);
            }
            for (int x = left + (openingRest ? 50 : 14); x < left + 360; x += 36) {
                for (int y = top + 10; y < top + 16; y++) {
                    int at = y * width + x;
                    Arrays.fill(labels, at, at + 8, OmrMeasurePostProcessor.NOTEHEAD);
                    Arrays.fill(gray, at, at + 8, (byte) 15);
                }
            }
        }
        for (int x = left; x <= left + 360; x += 36) {
            for (int y = 18; y <= 124; y++) {
                if (!connected && y > 50 && y < 92) continue;
                gray[y * width + x] = 0;
                labels[y * width + x] = OmrMeasurePostProcessor.STEM_OR_REST;
            }
        }
        return new Image(labels, gray);
    }

    @Test public void blankPaddingCannotMergeNarrowBarsOrJoinIndependentRows() {
        int width = 2112;
        for (int left : new int[] {60, 832, 1660}) {
            var printed = paddedRow(width, left, true, true);
            var geometry = NativeDecoderStages.geometry(printed.label(), printed.gray(), width, H);
            assertEquals(10, geometry.measures().size());
            assertNotNull(geometry.compactPair());
            for (int i = 0; i < 10; i++) {
                var bar = geometry.measures().get(i);
                float x = left + 36 * i + 18;
                assertTrue(bar.left() * width < x && bar.right() * width > x);
            }
            // Every uninterrupted segment on this tightly packed grid is shorter than two spaces.
            var dense = paddedRow(width, left, true, false);
            assertNull(NativeDecoderStages.geometry(dense.label(), dense.gray(), width, H).compactPair());
            var separate = paddedRow(width, left, false, true);
            var isolated = NativeDecoderStages.geometry(separate.label(), separate.gray(), width, H);
            assertTrue(isolated.measures().isEmpty());
            assertNull(isolated.compactPair());
        }
    }
}
