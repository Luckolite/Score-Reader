// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class TwoLedgerDownstemTest {
    private static final int W = 240, H = 240, X = 100, Y = 85, GAP = 18, TOP = 135;

    private static byte[] draw(boolean missing, int end) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 240);
        for (int dy = -9; dy <= 9; dy++) {
            int r = (int) (10 * Math.sqrt(1 - dy * dy / 100.0));
            Arrays.fill(ink, (Y + dy) * W + X - r, (Y + dy) * W + X + r + 1, (byte) 15);
        }
        for (int y = Y; y <= end; y++) Arrays.fill(ink, y * W + X - 10, y * W + X - 7, (byte) 15);
        for (int y : new int[]{Y + 13, Y + 31}) {
            if (missing && y == Y + 31) continue;
            for (int i = y; i <= y + 2; i++)
                Arrays.fill(ink, i * W + X - 16, i * W + X + 17, (byte) 15);
        }
        return ink;
    }

    private static boolean proves(byte[] gray, byte[] raw) throws ReflectiveOperationException {
        var type = OmrScoreInterpreter.class;
        var component = Class.forName(type.getName() + "$Component");
        var ctor = component.getDeclaredConstructor(int.class, int.class, int.class, int.class, int.class,
                float.class, float.class);
        ctor.setAccessible(true);
        var head = ctor.newInstance(306, X - 10, X + 10, Y - 9, Y + 9, (float) X, (float) Y);
        var method = BassLedgerEvidence.class.getDeclaredMethod("downstemTwoLedgerBassSpace", byte[].class, byte[].class,
                int.class, int.class, component, float.class, float.class);
        method.setAccessible(true);
        return (boolean) method.invoke(null, gray, raw, W, H, head, (float) TOP, (float) GAP);
    }

    @Test public void bothLedgerRowsAndLongBassShaftAreRequired() throws Exception {
        byte[] original = draw(false, 202);
        assertTrue(proves(original.clone(), original));
        assertFalse(proves(draw(true, 202), original));
        assertFalse(proves(original, draw(true, 202)));
        assertFalse(proves(original, draw(false, TOP)));
    }
}
