// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class RegisteredBraceOpeningTest {
    private static final int W = 720, H = 460, GAP = 16, RULE = 240;

    @Test public void clippedAndOverextendedStartsCanUseTheOtherStaff() {
        byte[] page = raster(true, true);
        assertTrue(proved(page, page.clone(), 8, RULE, false));
        assertTrue(proved(page, page.clone(), 536, RULE, false));
        assertTrue(proved(page, page.clone(), RULE, 8, false));
    }

    @Test public void delayedTracksStillNeedBothImagesAndANearbyOpening() {
        byte[] page = raster(true, true), plain = raster(false, true);
        assertTrue(proved(page, page.clone(), 368, 384, false));
        assertFalse(proved(page, plain, 368, 384, false));
        assertFalse(proved(plain, page, 368, 384, false));
        assertFalse(proved(page, page.clone(), 536, 536, false));
    }

    @Test public void disagreementRequiresOneAnchorAndTwoContours() {
        byte[] page = raster(true, true);
        assertFalse(proved(page, page, 8, RULE, false));
        assertFalse(proved(page, page.clone(), 140, RULE, false));
        assertFalse(proved(page, page.clone(), 8, 536, false));
        assertFalse(proved(page, raster(false, true), RULE, 8, false));
        assertFalse(proved(raster(false, true), page, RULE, 8, false));
    }

    @Test public void recoveredMiddleTrackRequiresRealRailsOnBothPlanes() {
        byte[] page = raster(true, true), missing = raster(true, false);
        assertTrue(proved(page, page.clone(), RULE, RULE, true));
        assertFalse(proved(page, page, RULE, RULE, true));
        assertFalse(proved(page, missing, RULE, RULE, true));
        assertFalse(proved(missing, page, RULE, RULE, true));
    }

    private static boolean proved(byte[] source, byte[] prepared, int middle, int last, boolean recovered) {
        var origins = new SelectedMeasureOrigins();
        byte[] labels = new byte[source.length];
        origins.begin(labels, source, W, H);
        var tracks = new ArrayList<SelectedMeasureOrigins.PhysicalMember>();
        var staffs = new ArrayList<PlayingTechniqueDetector.Staff>();
        for (int i = 0; i < 3; i++) {
            int top = 40 + 140 * i;
            int left = i == 1 ? middle : i == 2 ? last : RULE;
            var track = StaffPitchTrack.linear(W, top + 64, GAP, 0);
            Object owner = new Object();
            if (!recovered || i != 1)
                origins.born(owner, new int[]{top, top + 16, top + 32, top + 48, top + 64},
                        GAP, left, W - 20, 0, track);
            tracks.add(origins.member(owner, GAP, left, W - 20, 0, track));
            staffs.add(new PlayingTechniqueDetector.Staff(top, top + 64, GAP, i, 3));
        }
        var measure = new MeasureRegion(320f / W, .95f, 40f / H, 384f / H);
        origins.emitted(new Object(), tracks, measure, 320, W - 20);
        origins.prepared(labels);
        var bars = List.of(measure);
        var frames = origins.braceStaffFrames(bars, labels, false);
        assertTrue(frames.size() == 3);
        assertTrue(origins.braceStaffFrames(bars, labels.clone(), false).isEmpty());
        return MixedStaffBrace.prove(frames, staffs, bars, source, prepared, W, H).size() == 1;
    }

    private static byte[] raster(boolean brace, boolean middle) {
        byte[] page = new byte[W * H];
        Arrays.fill(page, (byte) 255);
        for (int y = 180; y <= 384; y++) {
            Arrays.fill(page, y * W + RULE - 4, y * W + RULE + 4, (byte) 0);
            if (!brace) continue;
            float t = Math.abs(y - 282) / 102f;
            float inset = t < .22f ? 37 - 82 * t
                    : t < .46f ? 19 + 58 * (t - .22f) : 33 - 15 * (t - .46f);
            int x = RULE - Math.round(inset);
            Arrays.fill(page, y * W + x - 4, y * W + x + 4, (byte) 0);
        }
        for (int top : new int[]{40, 180, 320}) {
            if (top == 180 && !middle) continue;
            for (int y = top; y <= top + 64; y += GAP)
                Arrays.fill(page, y * W + RULE, y * W + W - 20, (byte) 0);
        }
        return page;
    }
}
