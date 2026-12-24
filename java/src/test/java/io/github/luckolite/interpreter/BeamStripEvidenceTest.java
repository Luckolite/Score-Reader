// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;

import static org.junit.Assert.*;

public final class BeamStripEvidenceTest {
    private static byte[] ink(int gap, float slope) {
        byte[] page = new byte[160 * 160];
        Arrays.fill(page, (byte) 255);
        for (int x = 20; x <= 140; x++) {
            int center = 80 + Math.round((x - 80) * slope);
            for (int y = center - gap / 4; y <= center + gap / 4; y++) page[y * 160 + x] = 0;
        }
        return page;
    }

    @Test
    public void parallelEdgesMustExtendThroughTheHeadOnBothImages() {
        for (int gap : new int[] {10, 16, 22}) {
            for (float slope : new float[] {-.2f, 0, .1f}) {
                byte[] beam = ink(gap, slope);
                for (int y = 80; y < 140; y++) beam[y * 160 + 80] = 0;
                assertTrue(BeamStripEvidence.strip(beam, beam.clone(), 160, 160, 80, 80, gap));
                byte[] head = beam.clone();
                for (int y = 80 - gap / 2; y <= 80 + gap / 2; y++) {
                    Arrays.fill(head, y * 160 + 80 - gap / 2, y * 160 + 81 + gap / 2, (byte) 0);
                }
                assertFalse(BeamStripEvidence.strip(beam, head, 160, 160, 80, 80, gap));
                assertFalse(BeamStripEvidence.strip(head, beam, 160, 160, 80, 80, gap));
                assertFalse(BeamStripEvidence.strip(beam, beam.clone(), 160, 160, 20, 80, gap));
            }
        }
    }

    @Test
    public void broadChordAndStaffRuleAreNotABeam() {
        byte[] page = ink(2, 0);
        for (int i : new int[] {-1, 1}) {
            for (int y = -10; y <= 10; y++) {
                for (int x = -12; x <= 12; x++) {
                    if (x * x + y * y < 100) page[(80 + y + i * 5) * 160 + 80 + x + i * 10] = 0;
                }
            }
        }
        assertFalse(BeamStripEvidence.strip(page, page.clone(), 160, 160, 80, 80, 20));
    }

    @Test
    public void terminalBeamRequiresTheSameShaftInBothImages() {
        for (int sign : new int[] {-1, 1}) {
            byte[] strip = new byte[160 * 160];
            Arrays.fill(strip, (byte) 255);
            for (int x = -52; x <= 8; x++) {
                for (int y = -6; y <= 6; y++)
                    strip[(80 + y) * 160 + 80 + sign * x] = 0;
            }
            byte[] shaft = strip.clone();
            for (int y = 0; y < 45; y++) shaft[(80 + sign * y) * 160 + 80 + sign * 7] = 0;
            assertTrue(BeamStripEvidence.strip(shaft, shaft.clone(), 160, 160, 80, 80, 20));
            assertFalse(BeamStripEvidence.strip(shaft, strip, 160, 160, 80, 80, 20));
            assertFalse(BeamStripEvidence.strip(strip, shaft, 160, 160, 80, 80, 20));
        }
    }

    @Test
    public void lowContrastValleysMustSeparateParallelRailsInBothImages() {
        for (int gap : new int[] {10, 16, 22}) {
            byte[] page = ink(gap, .2f);
            byte[] solid = page.clone();
            for (int x = 20; x <= 140; x++) {
                int y = 80 + Math.round((x - 80) * .2f);
                for (int dy = gap / 4 + 1; dy <= gap + gap / 4; dy++) {
                    int offset = (y + dy) * 160 + x;
                    page[offset] = (byte) (dy < .7f * gap ? 115 : 0);
                    solid[offset] = 0;
                }
            }
            assertTrue(BeamStripEvidence.strip(page, page.clone(), 160, 160, 80, 80, gap));
            assertFalse(BeamStripEvidence.strip(page, solid, 160, 160, 80, 80, gap));
            assertFalse(BeamStripEvidence.strip(solid, page, 160, 160, 80, 80, gap));
        }
    }

    @Test
    public void faintTerminalStemMustConnectAtTheSameColumn() {
        for (int sign : new int[] {-1, 1}) {
            byte[] band = new byte[160 * 160];
            Arrays.fill(band, (byte) 250);
            for (int x = -48; x <= 9; x++)
                for (int y = -5; y <= 5; y++) band[(80 + y) * 160 + 80 + sign * x] = 0;
            var stem = band.clone();
            var shifted = band.clone();
            var detached = band.clone();
            var shortStem = band.clone();
            for (int y = 6; y <= 50; y++) {
                int pos = (80 + sign * y) * 160 + 80;
                stem[pos + sign * 8] = (byte) 183;
                shifted[pos + sign * 4] = (byte) 183;
                detached[pos + sign * 14] = (byte) 183;
                if (y < 24) shortStem[pos + sign * 8] = (byte) 183;
            }
            assertTrue(BeamStripEvidence.strip(stem, stem.clone(), 160, 160, 80, 80, 20));
            for (var invalid : new byte[][] {band, shifted, detached, shortStem}) {
                assertFalse(BeamStripEvidence.strip(stem, invalid, 160, 160, 80, 80, 20));
                assertFalse(BeamStripEvidence.strip(invalid, stem, 160, 160, 80, 80, 20));
            }
            assertFalse(BeamStripEvidence.strip(detached, detached.clone(), 160, 160, 80, 80, 20));
        }
    }

    @Test
    public void signedOuterSupportMatchesHalfPixelSampling() {
        var page = new byte[160 * 160];
        Arrays.fill(page, (byte) 255);
        for (int y = 75; y <= 85; y++)
            Arrays.fill(page, y * 160 + 59, y * 160 + 118, (byte) 0);
        assertTrue(BeamStripEvidence.strip(page, page.clone(), 160, 160, 80, 80, 21.5f));
        for (int y = 75; y <= 85; y++) page[y * 160 + 59] = (byte) 255;
        assertFalse(BeamStripEvidence.strip(page, page.clone(), 160, 160, 80, 80, 21.5f));
    }

    @Test public void mergedRailsRequireDarkThicknessAndPaperOnBothSides() {
        var strip = new byte[160 * 160];
        Arrays.fill(strip, (byte) 245);
        for (int y = 61; y <= 99; y++)
            Arrays.fill(strip, y * 160 + 71, y * 160 + 133, (byte) 70);
        var plain = strip.clone();
        for (int y = 100; y < 133; y++) strip[y * 160 + 110] = 0;
        assertEquals(0, BeamStripEvidence.rails(strip, plain, 160, 160, 80, 80, 20));
        assertEquals(0, BeamStripEvidence.rails(plain, strip, 160, 160, 80, 80, 20));
        assertEquals(2, BeamStripEvidence.rails(strip, strip.clone(), 160, 160, 80, 80, 20));
        var edge = strip.clone();
        Arrays.fill(edge, 99 * 160, edge.length, (byte) 70);
        assertEquals(0, BeamStripEvidence.rails(edge, edge.clone(), 160, 160, 80, 80, 20));
        var split = strip.clone();
        for (int y = 61; y <= 99; y++) split[y * 160 + 101] = (byte) 255;
        assertEquals(0, BeamStripEvidence.rails(strip, split, 160, 160, 80, 80, 20));
        assertEquals(0, BeamStripEvidence.rails(split, strip, 160, 160, 80, 80, 20));
    }

    @Test public void fadedStemsNeedASecondRailAcrossBothImages() {
        var page = new byte[160 * 160];
        Arrays.fill(page, (byte) 245);
        for (int y = 74; y <= 106; y++)
            Arrays.fill(page, y * 160 + 74, y * 160 + 133, (byte) 55);
        var plain = page.clone();
        for (int y = 87; y <= 93; y++)
            Arrays.fill(page, y * 160 + 74, y * 160 + 133, (byte) 129);
        assertEquals(2, BeamStripEvidence.rails(page, page.clone(), 160, 160, 80, 80, 20));
        assertEquals(0, BeamStripEvidence.rails(page, plain, 160, 160, 80, 80, 20));
        assertEquals(0, BeamStripEvidence.rails(plain, page, 160, 160, 80, 80, 20));
    }

    @Test public void onlySingleRailsCanBeClearedBeforeCountingBeams() {
        for (int gap : new int[] {14, 18, 22}) {
            for (float slope : new float[] {-.2f, 0, .2f}) {
                var plain = ink(gap, slope);
                var stem = plain.clone();
                for (int y = 80 + Math.round(gap * slope); y < 134; y++) stem[y * 160 + 80 + gap] = 0;
                assertEquals(1, BeamStripEvidence.rails(stem, stem.clone(), 160, 160, 80, 80, gap));
                assertEquals(0, BeamStripEvidence.rails(plain, stem, 160, 160, 80, 80, gap));
                assertEquals(0, BeamStripEvidence.rails(stem, plain, 160, 160, 80, 80, gap));
                assertEquals(0, BeamStripEvidence.rails(stem, stem, 160, 160, 80, 80, gap));
                var displaced = plain.clone();
                for (int y = 80; y < 134; y++) displaced[y * 160 + 80] = 0;
                assertEquals(0, BeamStripEvidence.rails(stem, displaced, 160, 160, 80, 80, gap));
                assertEquals(0, BeamStripEvidence.rails(displaced, displaced.clone(), 160, 160, 80, 80, gap));
            }
        }
    }

    private static final int SIZE = 320, MID = SIZE / 2;

    private static void stroke(byte[] image, int dx, int dy, int halfWidth, int halfHeight, int intensity) {
        for (int y = MID + dy - halfHeight; y <= MID + dy + halfHeight; y++) {
            int index = y * SIZE + MID + dx;
            Arrays.fill(image, index - halfWidth, index + halfWidth + 1, (byte) intensity);
        }
    }

    private static void lobe(byte[] page, int gap, int dx, int dy, boolean hollow) {
        for (int y = -gap; y <= gap; y++) {
            for (int x = -gap; x <= gap; x++) {
                double r = Math.pow(x / (.64 * gap), 2) + Math.pow((y + .25 * x) / (.43 * gap), 2);
                if (r <= 1 && (!hollow || r > .45)) page[(MID + dy + y) * SIZE + MID + dx + x] = 0;
            }
        }
    }

    private static boolean structural(byte[] a, byte[] b, int gap) {
        return BeamStripEvidence.structuralOnly(a, b, SIZE, SIZE, MID, MID, gap);
    }

    @Test public void longStrokesOwnTheirIntersectionsAcrossStaffSizes() {
        for (int g : new int[]{8, 11, 14, 18, 21, 28, 36}) {
            for (int shade : new int[]{0, 75, 135}) {
                var bar = new byte[SIZE * SIZE];
                Arrays.fill(bar, (byte) 248);
                stroke(bar, 0, 0, g / 4, 2 * g, shade);
                for (int rule = -2; rule <= 2; rule++)
                    stroke(bar, 0, rule * g, 3 * g, g / 16, shade);
                var beam = new byte[SIZE * SIZE];
                Arrays.fill(beam, (byte) 248);
                stroke(beam, 0, 0, 2 * g, g / 4, shade);
                stroke(beam, 0, -g, g / 16, 2 * g, shade);
                assertTrue(structural(bar, bar.clone(), g));
                assertTrue(structural(beam, beam.clone(), g));
                assertFalse(structural(bar, beam, g));
                assertFalse(structural(bar, bar, g));
                assertEquals(shade < 110, structural(beam, beam, g));
                for (var base : new byte[][]{bar, beam}) {
                    for (boolean hollow : new boolean[]{false, true}) {
                        var note = base.clone();
                        lobe(note, g, 0, 0, hollow);
                        assertFalse(structural(note, base, g));
                        assertFalse(structural(base, note, g));
                        assertFalse(structural(note, note.clone(), g));
                        assertFalse(structural(note, note, g));
                    }
                }
            }
        }
    }

    @Test public void closeChordsAndLedgerLinesRetainTheirHeads() {
        for (int gap = 8; gap <= 36; gap++) {
            byte[] page = new byte[SIZE * SIZE];
            Arrays.fill(page, (byte) 255);
            stroke(page, 0, 0, 2 * gap, gap / 12, 0);
            stroke(page, gap / 2, -gap, gap / 16, 2 * gap, 0);
            lobe(page, gap, 0, 0, false);
            lobe(page, gap, gap, -gap / 2, false);
            lobe(page, gap, 0, gap, false);
            assertFalse(structural(page, page.clone(), gap));
        }
    }

    @Test public void cleanScanWithFaintHeadAgainstADarkLineStaysIntact() {
        var raster = new byte[SIZE * SIZE];
        Arrays.fill(raster, (byte) 255);
        lobe(raster, 20, 0, 0, false);
        for (int i = 0; i < raster.length; i++) if (raster[i] == 0) raster[i] = (byte) 165;
        stroke(raster, 0, 0, 40, 4, 25);
        assertFalse(structural(raster, raster, 20));
        assertFalse(BeamStripEvidence.structuralOnly(raster, null, SIZE, SIZE, MID, MID, 20));
        assertFalse(BeamStripEvidence.structuralOnly(raster, raster, SIZE, SIZE, 2, MID, 20));
    }

    @Test public void mergedBeamNeedsContinuousInkAndExposedEdges() {
        for (int sign : new int[]{-1, 1}) {
            var ink = new byte[SIZE * SIZE];
            Arrays.fill(ink, (byte) 255);
            stroke(ink, sign * 32, 0, 44, 12, 15);
            assertTrue(structural(ink, ink.clone(), 20));
            assertTrue(structural(ink, ink, 20));
            var cut = ink.clone();
            stroke(cut, sign * 12, 0, 4, 15, 255);
            assertFalse(structural(cut, ink, 20));
            assertFalse(structural(ink, cut, 20));
            var shadow = ink.clone();
            stroke(shadow, sign * 32, 0, 44, 30, 15);
            assertFalse(BeamStripEvidence.solidRail(shadow, shadow.clone(), SIZE, MID, MID, 20, 150, 150));
        }
    }
}
