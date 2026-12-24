// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnsembleSignAndFlagTest {
    @Test public void independentMeterProbesDistinguishCutFromCommon() {
        byte[] gray = new byte[240 * 180];
        Arrays.fill(gray, (byte) 255);
        for (int y = 80; y <= 144; y += 16) Arrays.fill(gray, 240*y, 240*y+240, (byte) 0);
        for (int y = -24; y <= 24; y++)
            for (int x = -16; x <= 16; x++) {
                if (x > 0 && Math.abs(y) < 9) continue;
                if (x*x/256.0 + y*y/576.0 <= 1 && x*x/100.0 + y*y/324.0 >= 1)
                    gray[(112 + y) * 240 + 126 + x] = 0;
            }
        for (int y = 96; y <= 102; y++)
            for (int x = 135; x <= 141; x++)
                if ((x-138)*(x-138) + (y-99)*(y-99) <= 9) gray[y*240+x] = 0;
        assertTrue(EnsembleRestInk.meterSign(gray, 240, 180, 129, 78, 16, 4));
        assertFalse(EnsembleRestInk.meterSign(gray, 240, 180, 129, 78, 16, 2));
        assertFalse(EnsembleRestInk.meterSign(gray, 240, 180, 187, 78, 16, 4));
    }

    @Test public void brokenLongShaftStillNeedsOneThinReturnAndOneRoot() {
        byte[] ink = new byte[160*160];
        Arrays.fill(ink, (byte) 255);
        var a = new EnsembleRestInk.Raster(ink, 160, 160);
        for (int y = 36; y <= 96; y++) if (y != 49) ink[160*y+73] = 0;
        for (int y = 60; y <= 77; y++) ink[160*y+88] = 0;
        assertFalse(a.ledgerFlag(80, 24, 12));
        for (int y = 79; y <= 87; y++) Arrays.fill(ink, 160*y+73, 160*y+84, (byte) 0);
        assertTrue(a.ledgerFlag(80, 24, 12));
        for (int y = 67; y <= 73; y++) Arrays.fill(ink, 160*y+73, 160*y+84, (byte) 0);
        assertFalse(a.ledgerFlag(80, 24, 12));
    }

    @Test public void keyFlatRequiresAnOpenBowlOnTheLongShaft() {
        byte[] ink = new byte[160*160];
        Arrays.fill(ink, (byte) 255);
        var raster = new EnsembleRestInk.Raster(ink, 160, 160);
        for (int y = 54; y <= 91; y++) ink[160*y+70] = 0;
        assertFalse(raster.flat(75, 76, 16));
        for (int y = 72; y <= 84; y++)
            for (int x = 70; x <= 78; x++)
                if (y == 72 || y == 84 || x == 78) ink[160*y+x] = 0;
        assertTrue(raster.flat(75, 76, 16));
        for (int y = 72; y <= 84; y++) Arrays.fill(ink, y*160+70, y*160+79, (byte) 0);
        assertFalse(raster.flat(75, 76, 16));
        assertFalse(raster.flat(0, 0, 16));
    }
}
