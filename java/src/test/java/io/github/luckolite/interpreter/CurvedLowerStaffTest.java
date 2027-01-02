// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class CurvedLowerStaffTest {
    static final int W = 1100, H = 450, X = 910, G = 14, BASE = 222;
    static int floor(int x) {return BASE + Math.round((x-W/2)*(x-W/2)*.00034f);}
    static final int Y = floor(X)-7*G-3;

    static byte[] raster(boolean middle) {
        byte[] p = new byte[W*H];
        Arrays.fill(p, (byte)235);
        for (int x = 0; x < W; x++) {
            for (int j = 0; j < 5; j++)
                for (int d = -1; d <= 1; d++) p[(floor(x)-j*G+d)*W+x] = 40;
            if (Math.abs(x-X) > 16) continue;
            for (int j = 0; j <= 2; j++) {
                if (!middle && j == 1) continue;
                for (int d = -1; d <= 1; d++) p[(Y + j*G + floor(x)-floor(X)+d)*W+x] = 40;
            }
        }
        for (int dy = -7; dy <= 7; dy++)
            for (int dx = -10; dx <= 10; dx++)
                if (dx*dx + dy*dy*2 <= 100) p[(Y+dy)*W + X+dx] = 40;
        return p;
    }

    static int read(byte[] prepared, byte[] raw, boolean verified) throws Exception {
        var staff = new OmrScoreInterpreter.Staff(BASE-4*G, BASE, G);
        staff.index = 1;
        staff.count = 2;
        staff.pitchTrack = verified ? StaffPitchTrack.fromVerifiedSamples(List.of(
                new float[]{X-2*G,BASE,G}, new float[]{X,BASE,G}, new float[]{X+2*G,BASE,G}))
                : StaffPitchTrack.linear(W, BASE, G, 0);
        var owner = OmrScoreInterpreter.class;
        var type = Class.forName(owner.getName()+"$Component");
        var ctor = type.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var mask = ctor.newInstance(220, X-10, X+10, Y-7, Y+7, (float)X, (float)Y);
        var method = RegionalPitchFrames.class.getDeclaredMethod("resolvedHeadFrames", OmrScoreInterpreter.Staff.class,
                type, byte[].class, byte[].class, byte[].class, int.class, int.class,
                MeasureRegion.class, float[].class, Class.forName(owner.getName()+"$RecoveredStaffHead"),
                boolean.class, List.class);
        method.setAccessible(true);
        var result = method.invoke(null, staff, mask, new byte[W*H], prepared, raw, W, H,
                new MeasureRegion(.65f,.99f,.10f,.7f), new float[]{BASE,G}, null, false, List.of(mask));
        var frame = result.getClass().getDeclaredMethod("displacedPitch");
        frame.setAccessible(true);
        float[] pitch = (float[])frame.invoke(result);
        if (pitch == null) return 0;
        return Math.round(2*(pitch[0]-Y)/pitch[1]);
    }

    @Test public void followsContinuousLowerRulesToTheThirdLedger() throws Exception {
        assertEquals(14, read(raster(true), raster(true), false));
    }

    @Test public void requiresMatchingLedgersAndUnverifiedPitch() throws Exception {
        assertEquals(0, read(raster(true), raster(false), false));
        assertEquals(0, read(raster(false), raster(true), false));
        assertEquals(0, read(raster(true), raster(true), true));
    }

    @Test public void countedLedgerOutranksRoundingButNotAnAmbiguousSeries() {
        byte[] a = raster(true), b = raster(true);
        var curl = new StaffLocalRules.Curl(a, b, W, H, BASE, G, 0, .25f);
        // Move the mask centre towards the next space, leaving the ink in place.
        var proved = curl.lowerPitch(a, b, W, H, X, Y-1, BASE, G);
        assertNotNull(proved);
        assertEquals(15, Math.round(2*(proved.bottom() - Y+1)/proved.gap()));
        assertEquals(14, proved.step());
        assertNull(curl.lowerPitch(a, b, W, H, X, Y-1, floor(X), G));

        // Superimposed second series is not a licence to pick either pitch.
        for (int x = X-16; x <= X+16; x++)
            for (int j = 0; j < 3; j++)
                for (int d = -1; d <= 1; d++) {
                    int at = (Y + G/2 + j*G + floor(x)-floor(X) + d)*W + x;
                    a[at] = b[at] = 40;
                }
        assertNull(curl.lowerPitch(a, b, W, H, X, Y-1, BASE, G));
    }

    @Test public void noExtrapolationThroughLostRules() {
        byte[] a = raster(true), b = raster(true);
        for (int y = 0; y < H; y++)
            Arrays.fill(b, y*W + X-10*G, y*W + X-5*G, (byte)235);
        var curl = new StaffLocalRules.Curl(a, b, W, H, BASE, G, 0, .25f);
        assertNull(curl.lowerPitch(a, b, W, H, X, Y, BASE, G));
    }
    @Test public void upperVoiceRequiresAllInclinedRulesInBothPlanes() {
        byte[] a = raster(true), b = raster(true);
        var curl = new StaffLocalRules.Curl(a, b, W, H, BASE, G, 0);
        var fit = curl.shifted(X, BASE, G);
        assertNotNull(fit);
        assertEquals(14, curl.upperLedgerStep(a, b, W, H, X, Y, fit));
        assertEquals(0, curl.upperLedgerStep(a, raster(false), W, H, X, Y, fit));
        assertEquals(0, curl.upperLedgerStep(raster(false), b, W, H, X, Y, fit));
    }

}
