// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original synthetic ruled staves; no score-derived image fixtures. */
public class CurvedStaffTailTest {
    private static final int W = 800, H = 260, RIGHT = 570, END = 730;

    private static float bottom(int x) {
        return 190 - Math.max(0, x - 540) * Math.max(0, x - 540) * .0008f;
    }

    private static byte[] page(int lines, boolean bar, boolean beam, boolean broken) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 210);
        for (int x = 40; x <= END; x++) {
            if (broken && x > 610 && x < 645) continue;
            for (int line = 0; line < lines; line++) {
                int y = Math.round(bottom(x) - 12 * line);
                gray[y * W + x] = 45;
                gray[(y + 1) * W + x] = 70;
            }
            if (beam && x > 630 && x < 647)
                for (int dy = -5; dy <= 5; dy++)
                    gray[(Math.round(bottom(x) - 24) + dy) * W + x] = 20;
        }
        if (bar) bar(gray, END);
        return gray;
    }

    private static void bar(byte[] g, int x) {
        for (int y = Math.round(bottom(x) - 48); y <= Math.round(bottom(x)); y++) g[y * W + x] = 30;
    }

    private static int end(byte[] gray) {
        return CurvedStaffTail.closingBar(gray, W, H, RIGHT, 190, 12, 0);
    }

    @Test
    public void broadCapRestoresAClippedEndingOnlyWithBothRasters() {
        var raw = straightCappedStaff(5, false, false);
        var prepared = raw.clone();
        assertEquals(603, StaffEndpointInk.closedRailCap(raw, prepared, W, H, 570, 195, 12), 2);
        for (int y = 142; y <= 190; y++) Arrays.fill(raw, y * W + 598, y * W + 605, (byte) 235);
        assertEquals(-1, StaffEndpointInk.closedRailCap(raw, prepared, W, H, 570, 195, 12));
    }

    @Test
    public void broadCapDoesNotCrossAnotherBarOrSwallowContinuingStaffRules() {
        for (var raw : new byte[][] {straightCappedStaff(5, true, false),
                straightCappedStaff(5, false, true), straightCappedStaff(4, false, false)}) {
            assertEquals(-1, StaffEndpointInk.closedRailCap(raw, raw.clone(), W, H, 570, 195, 12));
        }
    }

    @Test
    public void broadCapRequiresStaffInkAcrossTheClippedSpan() {
        var raw = straightCappedStaff(5, false, false);
        for (int y = 140; y <= 192; y++) Arrays.fill(raw, y * W + 572, y * W + 588, (byte) 235);
        assertEquals(-1, StaffEndpointInk.closedRailCap(raw, raw.clone(), W, H, 570, 195, 12));
    }

    private static byte[] straightCappedStaff(int rails, boolean earlierRule, boolean continues) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 235);
        for (int line = 0; line < rails; line++) {
            int y = 190 - 12 * line;
            Arrays.fill(gray, y * W + 40, y * W + (continues ? 640 : 605), (byte) 45);
        }
        for (int y = 142; y <= 190; y++) {
            Arrays.fill(gray, y * W + 598, y * W + 605, (byte) 30);
            if (earlierRule) gray[y * W + 572] = 30;
        }
        return gray;
    }

    @Test
    public void theOriginalRestOwnsTheTailEvenWhenCorrectionErasesItsContour() {
        byte[] original = new byte[W * H];
        Arrays.fill(original, (byte) 235);
        for (int line = 0; line < 5; line++) {
            int y = Math.round(190 - line * 14.25f);
            Arrays.fill(original, y * W + 40, y * W + 644, (byte) 30);
        }
        for (int y = 133; y <= 190; y++)
            Arrays.fill(original, y * W + 636, y * W + 644, (byte) 30);
        byte[] corrected = original.clone();
        for (int y = 150; y <= 156; y++)
            for (int x = 596; x <= 604; x++)
                if ((x - 600) * (x - 600) / 16.0 + (y - 153) * (y - 153) / 9.0 <= 1)
                    original[y * W + x] = 30;
        for (int y = 150; y <= 176; y++) {
            int x = 608 - (y - 150) * 10 / 26;
            original[y * W + x] = 30;
            original[y * W + x + 1] = 30;
        }
        var proof = StaffEndpointInk.closingRest(original, corrected, W, H, 600, 195, 14.25f);
        assertNotNull(proof);
        assertTrue(proof.owns(602, 153));
        assertTrue(proof.owns(640, 167));
        assertFalse(proof.owns(580, 153));
        assertNull(StaffEndpointInk.closingRest(corrected.clone(), corrected, W, H, 600, 195, 14.25f));
    }

    @Test
    public void followsCurledFiveRulesToClosingBar() {
        assertEquals(END, end(page(5, true, false, false)), 2);
    }

    @Test
    public void bridgesBriefBeamOcclusion() {
        assertEquals(END, end(page(5, true, true, false)), 2);
    }

    @Test
    public void doesNotInventClosingBar() {
        assertEquals(RIGHT, end(page(5, false, false, false)));
    }

    @Test
    public void rejectsFourRuleCandidate() {
        assertEquals(RIGHT, end(page(4, true, false, false)));
    }

    @Test
    public void rejectsDisconnectedContinuation() {
        assertEquals(RIGHT, end(page(5, true, false, true)));
    }

    @Test
    public void stopsAtFirstBarRatherThanMergingMeasures() {
        byte[] gray = page(5, true, false, false);
        bar(gray, 680);
        assertEquals(680, end(gray), 2);
    }

    @Test
    public void earlierBarWithoutEnoughCurvatureKeepsOriginalExtent() {
        byte[] gray = page(5, true, false, false);
        bar(gray, 650);
        assertEquals(RIGHT, end(gray));
    }

    @Test
    public void existingBarNearExtentIsNotCrossed() {
        byte[] gray = page(5, true, false, false);
        bar(gray, RIGHT);
        assertEquals(RIGHT, end(gray));
    }

    @Test
    public void flatPaperAndPageEdgesAreSafe() {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 110);
        assertEquals(RIGHT, end(gray));
        assertEquals(W - 2, CurvedStaffTail.closingBar(gray, W, H, W - 2, 190, 12, 0));
    }

    @Test
    public void shadowedPaperDoesNotLookLikeAnExtendedBar() {
        byte[] gray = page(5, true, false, false);
        for (int i = 0; i < gray.length; i++) if ((gray[i] & 255) == 210) gray[i] = (byte) 155;
        assertEquals(END, end(gray), 2);
    }

    @Test
    public void closedTailPreservesMainStaffAndFollowsRepeatedPitch() {
        byte[] gray = page(5, true, false, false);
        StaffPitchTrack track = StaffPitchTrack.closedTail(gray, W, H, 190, 12);
        assertNotNull(track);
        assertArrayEquals(new float[] {190, 12}, track.at(100), .001f);
        assertArrayEquals(new float[] {190, 12}, track.at(790), .001f);
        for (int x : new int[] {670, 695, 715}) {
            float[] local = track.at(x);
            assertEquals(12, Math.round((local[0] - (bottom(x) - 72)) * 2 / local[1]));
        }
    }

    @Test public void bowedSingleStaffNeedsBothPlanesAndContraryTail() {
        byte[] ink = new byte[W*H];
        Arrays.fill(ink, (byte) 240);
        for (int x = 0; x <= END; x++) {
            float d = Math.max(0, x - W/2);
            int floor = Math.round(150 + .04f * (x - W/2) - .00012f * d * d);
            for (int y = floor; y >= floor-48; y -= 12) {
                ink[y*W+x] = 20;
                ink[(y+1)*W+x] = 40;
            }
        }
        var track = CurvedStaffTrack.projectedTail(ink, ink.clone(), W, H, END, 150, 12, .04f, null);
        assertNotNull(track);
        assertEquals(150, track.at(END)[0], 2);
        assertEquals(142, track.at(200)[0], .1);
        assertNull(CurvedStaffTrack.projectedTail(ink, new byte[W*H], W, H, END, 150, 12, .04f, null));
        assertNull(CurvedStaffTrack.projectedTail(ink, ink.clone(), W, H, END, 150, 12, 0, null));
        var straight = StaffPitchTrack.linear(W, 150, 12, .04f);
        var joined = CurvedStaffTrack.projectedTail(ink, ink.clone(), W, H, END, 150, 12, .04f, straight);
        assertNotNull(joined);
        assertEquals(150, joined.at(END)[0], 2);
        var verified = StaffPitchTrack.fromVerifiedSamples(java.util.List.of(
                new float[]{400,150,12}, new float[]{730,163,12}));
        assertNull(CurvedStaffTrack.projectedTail(ink, ink.clone(), W, H, END, 150, 12, .04f, verified));
    }

    @Test public void isolatedRuleRequiresFourConsistentCenters() {
        float[] rules = {120, 107, 94, 81, 68};
        assertEquals(-1, CurvedStaffTrack.isolatedRule(rules, 13));
        for (int line = 0; line < 5; line++) {
            float[] displaced = rules.clone();
            displaced[line] += 2;
            assertEquals(line, CurvedStaffTrack.isolatedRule(displaced, 13));
        }
        assertEquals(-1, CurvedStaffTrack.isolatedRule(new float[]{120, 107, 96, 81, 70}, 13));
        assertEquals(-1, CurvedStaffTrack.isolatedRule(new float[]{120, 107, 94, 81, 68.5f}, 13));
    }
}
