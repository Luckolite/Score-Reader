// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public final class SelectedMeterPhaseTest {
    private final byte[] gray = new byte[80 * 64];
    private final MeterChangeDetector.Crop crop = new MeterChangeDetector.Crop(20, 14, 42, 66, 16, 12);

    private MeterChangeDetector.Crop shift(int left, int right) {
        Arrays.fill(gray, (byte) 205);
        for (int y = 16; y <= 64; y += 12) {
            Arrays.fill(gray, (y + left) * 64 + 16, (y + left) * 64 + 20, (byte) 50);
            Arrays.fill(gray, (y + right) * 64 + 42, (y + right) * 64 + 46, (byte) 50);
        }
        return SelectedMeterWindows.localPhase(crop, gray, 64, 80);
    }

    @Test public void confirmsCoherentRailShiftWithoutChangingHorizontalOwnership() {
        assertEquals(new MeterChangeDetector.Crop(20, 11, 42, 63, 13, 12), shift(-3, -3));
        assertEquals(new MeterChangeDetector.Crop(20, 16, 42, 68, 18, 12), shift(2, 2));
    }

    @Test public void refusesMissingRailDisagreementAndUnchangedPhase() {
        assertNull(shift(0, 0));
        assertNull(shift(-3, 2));
        assertNull(shift(-1, -1));
        shift(-3, -3);
        Arrays.fill(gray, 37 * 64 + 16, 37 * 64 + 20, (byte) 205);
        assertNull(SelectedMeterWindows.localPhase(crop, gray, 64, 80));
    }
}
