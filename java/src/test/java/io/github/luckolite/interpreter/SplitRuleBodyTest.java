// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class SplitRuleBodyTest {
    @Test public void crossingNeedsBothLobesAndAnUnbrokenStaffRule() throws Exception {
        var probe = LedgerPitchCorrection.class.getDeclaredMethod("splitRuleBody",
                byte[].class, int.class, int.class, int.class, float.class, float.class);
        probe.setAccessible(true);
        for (int gap : new int[]{10, 14, 19, 24}) {
            byte[] plane = new byte[160 * 140];
            Arrays.fill(plane, (byte) 246);
            for (int y = 60 - gap * 2 / 5; y <= 60 + gap / 3; y++)
                Arrays.fill(plane, y * 160 + 80 - gap / 3, y * 160 + 81 + gap / 3, (byte) 58);
            assertEquals(false, probe.invoke(null, plane, 160, 140, 80, 60f, (float) gap));
            Arrays.fill(plane, 60 * 160 + 40, 60 * 160 + 120, (byte) 90);
            assertEquals(true, probe.invoke(null, plane, 160, 140, 80, 60f, (float) gap));
            assertEquals(false, probe.invoke(null, plane, 160, 140, 2, 60f, (float) gap));
            for (int y = 61; y < 60 + gap; y++) {
                Arrays.fill(plane, y * 160 + 40, y * 160 + 120, (byte) 246);
                plane[y * 160 + 80] = 0;
            }
            assertEquals(false, probe.invoke(null, plane, 160, 140, 80, 60f, (float) gap));
        }
    }
}
