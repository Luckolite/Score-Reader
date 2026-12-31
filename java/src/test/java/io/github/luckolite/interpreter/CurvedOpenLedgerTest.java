// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

/** A bowed five-line system and a hollow head crossed by the third high rule. */
public final class CurvedOpenLedgerTest {
    private static final int W = 720, H = 280, X = 584, G = 14, FLOOR = 158;
    private static int floor(int x) { return FLOOR + Math.round((x - W/2) * (x - W/2) * .00062f); }
    private static final int Y = floor(X) - 7 * G;

    private static byte[] ink(boolean ledger, boolean curve) {
        var a = new byte[W * H];
        Arrays.fill(a, (byte) 242);
        for (int x = 0; x < W; x++) {
            for (int i = 0; i < 5; i++) {
                int row = (curve ? floor(x) : FLOOR) - G * i;
                for (int dy = -1; dy <= 1; dy++) a[(row + dy) * W + x] = 26;
            }
        }
        for (int y = -8; y <= 8; y++)
            for (int x = -14; x <= 14; x++)
                if (x*x/196. + y*y/64. <= 1 && x*x/25. + y*y/36. >= 1)
                    a[(Y + y) * W + X + x] = 26;
        for (int i = 0; i <= (ledger ? 2 : 1); i++)
            for (int dy = -1; dy <= 1; dy++)
                Arrays.fill(a, (Y + G*i + dy)*W + X-G, (Y + G*i + dy)*W + X+G+1, (byte) 26);
        return a;
    }

    private static Object proof(byte[] raw, boolean verified) throws Exception {
        var staff = new OmrScoreInterpreter.Staff(FLOOR-4*G, FLOOR, G);
        staff.pitchTrack = verified ? StaffPitchTrack.fromVerifiedSamples(List.of(
                new float[]{X-2*G,FLOOR,G}, new float[]{X,FLOOR,G}, new float[]{X+2*G,FLOOR,G}))
                : StaffPitchTrack.linear(W, FLOOR, G, 0);
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = type.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var mask = ctor.newInstance(320, X-G, X+G, Y-8, Y+8, (float) X, (float) Y);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("curvedOpenLedger",
                OmrScoreInterpreter.Staff.class, type, List.class, List.class, byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        return method.invoke(null, staff, mask, List.of(mask), List.of(new MeasureRegion(0,1,0,1)),
                ink(true, true), raw, W, H);
    }

    @Test public void measuredTrackReachesDistantOpenHead() throws Exception {
        assertNotNull(proof(ink(true, true), false));
    }

    @Test public void protectsVerifiedTrackAndRequiresBothRuleSeries() throws Exception {
        assertNull(proof(ink(true, true), true));
        assertNull(proof(ink(false, true), false));
        assertNull(proof(ink(true, false), false));
    }
}
