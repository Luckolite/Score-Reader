// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class OpposedSymbolHeadTest {
    private static final int W = 300, H = 210;
    private final byte[] gray = new byte[W * H], labels = new byte[W * H];

    private static Object component(int area, int l, int r, int t, int b) throws Exception {
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var c = type.getDeclaredConstructors()[0];
        c.setAccessible(true);
        return c.newInstance(area, l, r, t, b, (l + r) / 2f, (t + b) / 2f);
    }


    private boolean recovered(boolean shared, boolean upperStem, boolean occupied) throws Exception {
        Arrays.fill(gray, (byte) 235);
        Arrays.fill(labels, (byte) 0);
        var staff = new OmrScoreInterpreter.Staff(60, 140, 20);
        Object head = component(320, 90, 110, 70, 90);
        int low = shared ? 80 : 102;
        var heads = new java.util.ArrayList<>();
        if (!shared) {
            heads.add(component(340, 90, 110, 92, 112));
            for (int y = 71; y < 76; y++)
                Arrays.fill(labels, y * W + 97, y * W + 103, OmrMeasurePostProcessor.NOTEHEAD);
        }
        if (occupied) heads.add(component(310, 90, 110, 70, 90));
        for (int center : new int[] {80, low})
            for (int y = center - 8; y <= center + 8; y++)
                Arrays.fill(gray, y * W + 91, y * W + 110, (byte) 30);
        for (int k = 1; k <= 55; k++) {
            if (upperStem) {
                gray[(80 - k) * W + 109] = 30;
                labels[(80 - k) * W + 109] = OmrMeasurePostProcessor.STEM_OR_REST;
            }
            gray[(low + k) * W + 91] = 30;
            labels[(low + k) * W + 91] = OmrMeasurePostProcessor.STEM_OR_REST;
        }
        var method = OmrScoreInterpreter.class.getDeclaredMethod("recoverOpposedHeads",
                List.class, List.class, List.class, byte[].class, byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        method.invoke(null, List.of(head), heads, List.of(staff), labels, gray, gray, W, H);
        return heads.contains(head);
    }

    @Test public void independentlyStemmedThirdRequiresAnUnoccupiedHead() throws Exception {
        assertTrue(recovered(false, true, false));
        assertFalse(recovered(false, false, false));
        assertFalse(recovered(false, true, true));
    }

    @Test public void sharedHeadNeedsBothShafts() throws Exception {
        assertTrue(recovered(true, true, false));
        assertFalse(recovered(true, false, false));
        assertFalse(recovered(true, true, true));
    }
}
