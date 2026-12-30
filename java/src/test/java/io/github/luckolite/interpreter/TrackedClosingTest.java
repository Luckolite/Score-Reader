// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class TrackedClosingTest {
    private static final int W = 960, H = 280;
    private static final List<Integer> CUTS = List.of(70, 232, 423, 552, 752, 890);
    private static final float GAP = 14;
    private static final StaffPitchTrack CURVE = new StaffPitchTrack(List.of(
            new float[]{552, 180, GAP}, new float[]{652, 168, GAP},
            new float[]{752, 154, GAP}, new float[]{890, 128, GAP}));

    private static byte[] image(boolean cap) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 250);
        for (int x = 450; x <= 890; x++) {
            int floor = Math.round(CURVE.at(x)[0]);
            for (int line = 0; line < 5; line++) {
                int y = floor - 14 * line;
                gray[y * W + x] = gray[(y + 1) * W + x] = 35;
            }
            if (x == 552 || x == 752 || cap && x == 890)
                for (int y = floor - 56; y <= floor; y++)
                    gray[y * W + x] = gray[y * W + x + 1] = 5;
        }
        return gray;
    }

    private static SelectedMeasureOrigins.RegisteredPitch read(byte[] prepared, byte[] raw) {
        var row = new OmrMeasurePostProcessor.StaffRun(152, 208, GAP, 70, 890, CUTS, .085f, CURVE);
        var origins = new SelectedMeasureOrigins();
        origins.born(row, new int[]{152, 166, 180, 194, 208}, GAP, 70, 890, .085f, CURVE);
        OmrMeasurePostProcessor.proveInteriorSegments(List.of(new OmrMeasurePostProcessor.SystemRun(row)),
                prepared, raw, W, H, origins);
        return origins.member(row, GAP, 70, 890, .085f, CURVE).measuredTail;
    }

    @Test public void twoInteriorDividersBoundOnlyTheProvedCurve() {
        var result = read(image(true), image(true));
        assertNotNull(result);
        assertEquals(168, result.at(652)[0], 1);
        assertEquals(141, result.at(821)[0], 1);
        assertNull(result.at(490));
        assertNull(result.at(898));
    }

    @Test public void absentCapDoesNotCertifyFinalBar() {
        var result = read(image(true), image(false));
        assertNull(result);
    }

    @Test public void bothPlanesMustShowTheRulesAndDivider() {
        for (int[] band : new int[][] {{746, 760}, {620, 700}}) {
            var one = image(true);
            for (int y = 0; y < H; y++) Arrays.fill(one, y * W + band[0], y * W + band[1], (byte) 255);
            assertNull(read(one, image(true)));
            assertNull(read(image(true), one));
        }
    }

    @Test public void denseHeadRequiresLowerRuleContrastOnBothImages() {
        var prepared = image(true);
        var raw = image(true);
        float[] hint = {166, GAP};
        var refined = OmrScoreInterpreter.trackedLowerRules(CURVE, prepared, raw, W, H, 652, hint);
        assertNotNull(refined);
        assertEquals(168, refined[0], 1);
        assertEquals(GAP, refined[1], 1);
        for (int y = 147; y <= 161; y++) Arrays.fill(raw, y * W + 610, y * W + 694, (byte) 255);
        assertNull(OmrScoreInterpreter.trackedLowerRules(CURVE, prepared, raw, W, H, 652, hint));
    }
}
