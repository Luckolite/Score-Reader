// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class StretchedLedgerSpaceTest {
    private static final int W = 1500, H = 210;
    private final byte[] gray = new byte[W * H], labels = new byte[W * H];

    private static Object component(int area, int l, int r, int t, int b) throws Exception {
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var c = type.getDeclaredConstructors()[0];
        c.setAccessible(true);
        return c.newInstance(area, l, r, t, b, (l + r) / 2f, (t + b) / 2f);
    }


    private int read(boolean secondRule, boolean peer, boolean stem) throws Exception {
        Arrays.fill(gray, (byte) 235);
        var staff = new OmrScoreInterpreter.Staff(60, 140, 20);
        Object head = component(340, 90, 110, 170, 190);
        for (int y = 171; y <= 189; y++) Arrays.fill(gray, y * W + 91, y * W + 110, (byte) 30);
        for (int y = 159; y <= 161; y++) Arrays.fill(gray, y * W + 84, y * W + 117, (byte) 30);
        if (stem) for (int y = 110; y <= 178; y++) gray[y * W + 109] = 30;
        if (secondRule) Arrays.fill(gray, 180 * W + 84, 180 * W + 117, (byte) 30);
        var notes = peer ? List.of(head, component(350, 90, 110, 110, 130)) : List.of(head);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("stretchedOuterSpace",
                head.getClass(), staff.getClass(), staff.getClass(), List.class, byte[].class,
                byte[].class, int.class, int.class);
        method.setAccessible(true);
        return (int) method.invoke(null, head, staff, staff, notes, gray, gray, W, H);
    }

    @Test public void oneLedgerAndSharedStemIdentifyTheOuterSpace() throws Exception {
        assertEquals(-3, read(false, true, true));
        assertEquals(0, read(true, true, true));
        assertEquals(0, read(false, false, true));
        assertEquals(0, read(false, true, false));
    }
}
