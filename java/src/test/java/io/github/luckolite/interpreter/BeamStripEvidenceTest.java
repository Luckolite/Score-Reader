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

    @Test public void tiltedParallelRailsNeedAChannelAndSemanticInk() {
        byte[] labels = new byte[160 * 160], prepared = new byte[labels.length], source = new byte[labels.length];
        Arrays.fill(prepared, (byte) 247);
        Arrays.fill(source, (byte) 148);
        for (int x = 71; x < 130; x++) {
            int y = 80 + Math.round(.20f * (x - 80));
            for (int dy = -9; dy <= 9; dy++) {
                if (Math.abs(dy) < 3 && x > 86) continue;
                int at = y * 160 + x + dy * 160;
                prepared[at] = 10;
                source[at] = 32;
                labels[at] = Math.abs(x - 80) < 6 && Math.abs(dy) < 4
                        ? OmrMeasurePostProcessor.NOTEHEAD : OmrMeasurePostProcessor.SYMBOL;
            }
        }
        assertTrue(BeamStripEvidence.betweenRails(labels, prepared, source, 160, 160, 80, 80, 14));
        assertFalse(BeamStripEvidence.betweenRails(new byte[labels.length], prepared, source, 160, 160, 80, 80, 14));
        assertFalse(BeamStripEvidence.betweenRails(labels, prepared, prepared, 160, 160, 80, 80, 14));
        Arrays.fill(source, (byte) 32);
        assertFalse(BeamStripEvidence.betweenRails(labels, prepared, source, 160, 160, 80, 80, 14));
    }

    private static float floor(int x, int y, int area, float ordinary) throws Exception {
        var track = StaffPitchTrack.linear(300, 100, 12, 0);
        var frame = new SelectedMeasureOrigins.PhysicalMember(new Object(), null, 12, 0, 299, 0, track);
        frame.measuredTail = new SelectedMeasureOrigins.RegisteredPitch(track, java.util.List.of(
                new SelectedMeasureOrigins.StaffSpan(150, 230)));
        frame.resolvedRegions.put(new MeasureRegion(.40f, .70f, .16f, .39f), true);
        var assigned = new OmrScoreInterpreter.Staff(42, 90, 12);
        assigned.measuredTailFrame = frame;
        var adjacent = new OmrScoreInterpreter.Staff(ordinary - 48, ordinary, 12);
        var head = IncomingTieGridScenes.make("Component", area, x - 7, x + 7, y - 6, y + 6, (float) x, (float) y);
        var method = RegionalPitchFrames.class.getDeclaredMethod("admissionPitch", byte[].class,
                byte[].class, int.class, int.class, assigned.getClass(), assigned.getClass(),
                head.getClass(), byte[].class);
        method.setAccessible(true);
        byte[] ink = new byte[300 * 240];
        Arrays.fill(ink, (byte) 255);
        return ((float[]) method.invoke(null, new byte[ink.length], ink, 300, 240, adjacent, assigned, head, ink))[0];
    }

    @Test public void rejectDistantLedgerOnlyAfterCheckingTheSelectedMeasuredSpan() throws Exception {
        assertEquals(100, floor(165, 100, 145, 185), .01f);
        assertEquals(185, floor(133, 100, 145, 185), .01f);
        assertEquals(185, floor(222, 100, 145, 185), .01f);
        assertEquals(185, floor(165, 103, 145, 185), .01f);
        assertEquals(185, floor(165, 100, 18, 185), .01f);
        assertEquals(136, floor(165, 100, 145, 136), .01f);
    }

    @Test public void mergedRailsMustHaveTwoShaftsOnTheSameEdge() {
        for (int sign : new int[] {-1, 1}) {
            byte[] ink = new byte[240 * 180];
            Arrays.fill(ink, (byte) 255);
            for (int x = 50; x <= 190; x++) {
                int y = 90 + Math.round(.15f * (x - 120));
                for (int j = -11; j <= 11; j++) if (j != 0) ink[(y + j) * 240 + x] = 0;
            }
            for (int shaft : new int[] {90, 132, 171}) {
                int y = 90 + Math.round(.15f * (shaft - 120));
                for (int j = 0; j <= 42; j++) ink[(y + sign * j) * 240 + shaft] = 0;
                if (shaft == 90) assertEquals(0, BeamStripEvidence.rails(ink, ink.clone(), 240, 180, 120, 90, 16));
            }
            byte[] blank = new byte[ink.length];
            Arrays.fill(blank, (byte) 255);
            assertEquals(2, BeamStripEvidence.rails(ink, ink.clone(), 240, 180, 120, 90, 16));
            assertEquals(2, BeamStripEvidence.rails(ink, ink.clone(), 240, 180, 61, 81, 16));
            assertEquals(0, BeamStripEvidence.rails(ink, blank, 240, 180, 120, 90, 16));
            assertEquals(0, BeamStripEvidence.rails(ink, ink, 240, 180, 120, 90, 16));
        }
    }

}
