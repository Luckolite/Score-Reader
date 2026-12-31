// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class TallLedgerStackTest {
    private static final int W = 128, H = 200;

    private static byte[] stack() {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int y = 50; y <= 154; y++) Arrays.fill(ink, W * y + 54, W * y + 56, (byte) 0);
        for (int y : new int[]{50, 85, 115, 134})
            for (int r = -4; r <= 4; r++) Arrays.fill(ink, W * (y + r) + 54, W * (y + r) + 67, (byte) 0);
        for (int y : new int[]{55, 65, 121, 131}) Arrays.fill(ink, W * y + 50, W * y + 71, (byte) 0);
        return ink;
    }

    @Test public void ledgerStrokesDoNotShortenAContinuousFourNoteChord() throws Exception {
        assertTrue(bare(stack(), stack()));
        byte[] broken = stack();
        Arrays.fill(broken, 97 * W, 101 * W, (byte) 255);
        assertFalse(bare(broken, stack()));
    }

    @Test public void preserveFlagsInEitherPlaneAndAnOpposedVoice() throws Exception {
        byte[] flagged = stack();
        for (int y = 151; y <= 154; y++) Arrays.fill(flagged, W * y + 55, W * y + 82, (byte) 0);
        assertFalse(bare(flagged, stack()));
        assertFalse(bare(stack(), flagged));
        byte[] opposed = stack();
        for (int y = 103; y <= 134; y++) opposed[W * y + 66] = 0;
        assertFalse(bare(opposed, opposed.clone()));
    }

    private static boolean bare(byte[] gray, byte[] raw) throws Exception {
        var c = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = c.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var heads = new java.util.ArrayList<>();
        for (int y : new int[]{50, 85, 115, 134})
            heads.add(ctor.newInstance(117, 54, 66, y - 4, y + 4, 60f, (float) y));
        var m = OmrScoreInterpreter.class.getDeclaredMethod("bareLedgerStack",
                byte[].class, byte[].class, int.class, int.class, c, List.class, float.class);
        m.setAccessible(true);
        return (boolean) m.invoke(null, gray, raw, W, H, heads.get(3), heads, 10f);
    }
}
