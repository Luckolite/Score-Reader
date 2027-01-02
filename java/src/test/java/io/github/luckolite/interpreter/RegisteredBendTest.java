// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class RegisteredBendTest {
    private static final int W = 600, H = 240;
    private final byte[] prepared = new byte[W * H];
    private final byte[] raw;
    private final SelectedMeasureOrigins.RegisteredPitch track = registered(160);

    private static SelectedMeasureOrigins.RegisteredPitch registered(int floor) {
        var fit = new StaffPitchTrack(List.of(new float[]{300, floor, 12},
                new float[]{420, floor - 6, 12}, new float[]{510, floor - 18, 12}));
        return new SelectedMeasureOrigins.RegisteredPitch(fit,
                List.of(new SelectedMeasureOrigins.StaffSpan(432, 510)));
    }

    public RegisteredBendTest() {
        Arrays.fill(prepared, (byte) 238);
        for (int x = 280; x < 540; x++) {
            int floor = Math.round(track.track().at(x)[0]);
            for (int line = 0; line < 5; line++) prepared[(floor - line * 12) * W + x] = 30;
        }
        raw = prepared.clone();
    }

    @Test public void shallowApproachRequiresSupportInsideTheBend() {
        var walk = new StaffLocalRules.Curl(prepared, raw, W, H, 160, 12, 0);
        assertNull(walk.at(420, 130, 166, 12));
        assertEquals(154, walk.approach(track, 490, 420, 130, 166, 12)[0], .5f);
        assertEquals(150, walk.approach(track, 490, 450, 120, 166, 12)[0], .5f);
        assertNull(walk.approach(track, 455, 420, 130, 166, 12));
        assertNull(walk.approach(registered(166), 490, 420, 130, 166, 12));
        assertNull(walk.approach(track, 490, 420, 127, 166, 12));
        assertNull(walk.approach(track, 490, 420, 130, 154, 12));
    }

    @Test public void brokenRawRulesCannotCarryTheRefitAcrossTheGap() {
        for (int y = 0; y < H; y++) Arrays.fill(raw, y * W + 430, y * W + 460, (byte) 238);
        var walk = new StaffLocalRules.Curl(prepared, raw, W, H, 160, 12, 0);
        assertNull(walk.approach(track, 490, 420, 130, 166, 12));
    }

    @Test public void lowerLedgerUsesOnlyAnAlignedAnchorInTheBottomSpace() {
        for (float lowerY : new float[]{140, 145}) {
            var pitch = RegionalPitchFrames.anchoredLedgerPitch(100, 120, 101, lowerY, 125, 12);
            assertNotNull(pitch);
            assertEquals(lowerY == 140 ? -2 : -3, Math.round(2 * (pitch[0]-lowerY) / pitch[1]));
        }
        assertNull(RegionalPitchFrames.anchoredLedgerPitch(100, 120, 105, 140, 125, 12));
        assertNull(RegionalPitchFrames.anchoredLedgerPitch(100, 120, 101, 140, 130, 12));
        assertNull(RegionalPitchFrames.anchoredLedgerPitch(100, 120, 101, 141, 125, 12));
        assertNull(RegionalPitchFrames.anchoredLedgerPitch(100, 120, 101, 150, 125, 12));
    }

    @Test public void ledgerBeyondTheStaffStillNeedsTheCorrectRegisteredSpan() {
        var phase = track.at(510);
        assertNotNull(phase);
        var pair = RegionalPitchFrames.anchoredLedgerPitch(510, 136, 509, 161, phase[0], phase[1]);
        assertNotNull(pair);
        assertEquals(-3, Math.round(2 * (pair[0] - 161) / pair[1]));
        assertNull(RegionalPitchFrames.anchoredLedgerPitch(510, 136, 509, 161, 180, 12));
        assertNull(RegionalPitchFrames.anchoredLedgerPitch(510, 136, 509, 157, phase[0], phase[1]));
    }
}
