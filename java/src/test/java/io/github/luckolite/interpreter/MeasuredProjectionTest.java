// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class MeasuredProjectionTest {
    private static final int W = 1200, H = 300;

    private static float bottom(int x) {
        int u = Math.max(0, x-540);
        return 160 - .06f*(x-W/2) + .00012f*u*u;
    }

    private static byte[] staff(boolean clipped) {
        byte[] plane = new byte[W*H];
        Arrays.fill(plane, (byte)238);
        for (int x=100; x<1080; x++) {
            if (clipped && x>750 && x<1030) continue;
            for (int line=0; line<5; line++) {
                int pixel = Math.round(bottom(x)-line*12)*W+x;
                plane[pixel] = plane[pixel+W] = 30;
            }
        }
        return plane;
    }

    @Test public void followsTurnOnlyWithSupportOnBothRasters() {
        var initial = StaffPitchTrack.linear(W,160,12,-.06f);
        var prepared = staff(false);
        var result = CurvedStaffTrack.projectedTail(prepared,staff(false),W,H,1080,160,12,-.06f,initial);
        assertNotNull(result);
        assertEquals(bottom(1040),result.at(1040)[0],1.5f);
        assertEquals(initial.at(280)[0],result.at(280)[0],.01f);
        assertNull(CurvedStaffTrack.projectedTail(prepared,staff(true),W,H,1080,160,12,-.06f,initial));
    }
}
