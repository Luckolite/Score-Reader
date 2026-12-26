// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class CurvedLedgerBeamEndTest {
    private static final int W = 352, H = 270;
    private final byte[] labels = new byte[W * H];
    private final byte[] ink = new byte[W * H];

    private void stroke(int x, int y, int right, int bottom, int label) {
        for (int i = y; i <= bottom; i++) {
            Arrays.fill(ink, i * W + x, i * W + right + 1, (byte) 0);
            Arrays.fill(labels, i * W + x, i * W + right + 1, (byte) label);
        }
    }

    private void head(int x, int y) {
        for (int i = -8; i <= 8; i++) for (int j = -10; j <= 10; j++)
            if (i * i * 100 + j * j * 64 <= 6400) stroke(x + j, y + i, x + j, y + i, 2);
        stroke(x - 9, y, x - 8, 206, 1);
    }

    private void draw() {
        Arrays.fill(ink, (byte) 255);
        for (int y = 140; y <= 204; y += 16) stroke(16, y - 1, 334, y, 4);
        stroke(198, 107, 234, 109, 4);
        stroke(198, 123, 234, 125, 4);
        head(120, 156);
        head(216, 100);
        stroke(111, 199, 208, 206, 5);
    }

    private boolean admits(byte[] raw, boolean peer) throws Exception {
        var staff = new OmrScoreInterpreter.Staff(134, 198, 16);
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var constructor = type.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        var left = constructor.newInstance(240, 110, 130, 148, 164, 120f, 156f);
        var right = constructor.newInstance(240, 206, 226, 92, 108, 216f, 100f);
        var check = OmrScoreInterpreter.class.getDeclaredMethod("curvedLedgerBeamEnd",
                byte[].class, byte[].class, byte[].class, int.class, int.class, type,
                OmrScoreInterpreter.Staff.class, List.class, List.class);
        check.setAccessible(true);
        return (boolean) check.invoke(null, labels, ink, raw, W, H, right, staff,
                List.of(staff), peer ? List.of(left, right) : List.of(right));
    }

    @Test public void localRulesAndBothStemsSupportTheAttack() throws Exception {
        draw();
        assertTrue(admits(ink.clone(), true));
        assertFalse(admits(ink.clone(), false));
        assertFalse(admits(ink, true));
    }

    @Test public void aBeamOrAnIsolatedLedgerDoesNotProveAHead() throws Exception {
        draw();
        for (var region : new int[][]{{195, 120, 238, 127}, {192, 90, 239, 112},
                {204, 143, 212, 171}, {133, 189, 182, 209}, {104, 140, 136, 175}}) {
            var raw = ink.clone();
            for (int y = region[1]; y <= region[3]; y++)
                Arrays.fill(raw, y * W + region[0], y * W + region[2], (byte) 255);
            assertFalse(admits(raw, true));
        }
    }
}
