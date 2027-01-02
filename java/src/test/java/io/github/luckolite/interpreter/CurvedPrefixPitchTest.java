// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class CurvedPrefixPitchTest {
    private static final int W = 400, H = 240, X = 160, B = 144, GAP = 12;
    private final byte[] labels = new byte[W * H], gray = new byte[W * H];
    private final MeasureRegion bar = new MeasureRegion(.2f, .6f, .3f, .7f);
    private final StaffPitchTrack track = new StaffPitchTrack(List.of(
            new float[]{240, 150, GAP}, new float[]{340, 170, GAP}));
    private final SelectedMeasureOrigins.PhysicalMember row = new SelectedMeasureOrigins.PhysicalMember(
            this, null, GAP, 60, 360, .07f, track);

    public CurvedPrefixPitchTest() {
        row.verifiedSuffix = new SelectedMeasureOrigins.RegisteredPitch(track,
                List.of(new SelectedMeasureOrigins.StaffSpan(240, 340)));
        row.resolvedRegions.put(bar, true);
        Arrays.fill(gray, (byte) 255);
        for (int x = 45; x < 350; x++)
            for (int line = 0; line < 5; line++) {
                int y = B - line * GAP + Math.round((x - X) * .07f);
                int i = y * W + x;
                labels[i] = labels[i + W] = 4;
                gray[i] = gray[i + W] = 0;
            }
    }

    private float[] phase(int step, int shift, byte[] source) {
        return RegionalPitchFrames.curvedPrefixPitch(row, bar, labels, gray, source, W, H, X,
                B - step * 6, X - 8, X + 8, new float[]{B + shift, GAP});
    }

    @Test public void agreesAcrossBothExposuresOutsideCoveredSpan() {
        for (int step : new int[]{1, 4, 5}) {
            float[] fit = phase(step, GAP, gray.clone());
            assertNotNull(fit);
            assertEquals(step, Math.round(2 * (fit[0] - B + step * 6) / fit[1]));
        }
    }

    @Test public void rejectsUnverifiedOrUnownedPhase() {
        assertNull(phase(5, GAP, gray));
        assertNull(phase(5, GAP, new byte[gray.length]));
        assertNull(phase(5, GAP / 2, gray.clone()));
        assertNull(phase(5, GAP * 2, gray.clone()));
        row.resolvedRegions.clear();
        assertNull(phase(5, GAP, gray.clone()));
    }

    @Test public void respectsExistingSuffix() {
        row.verifiedSuffix = new SelectedMeasureOrigins.RegisteredPitch(track,
                List.of(new SelectedMeasureOrigins.StaffSpan(140, 340)));
        assertNull(phase(5, GAP, gray.clone()));
    }
}
