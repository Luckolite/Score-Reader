// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public final class SignedChordMemberTest {
    private static final int W = 148, H = 128;
    private final byte[] labels = new byte[W * H], gray = new byte[W * H];

    private void mark(int left, int top, int right, int bottom) {
        for (int y = top; y <= bottom; y++)
            for (int x = left; x <= right; x++) {
                labels[y * W + x] = 3;
                gray[y * W + x] = 0;
            }
    }

    private static Object call(String name, Object... args) throws Exception {
        var method = Arrays.stream(ScoreMethodLookup.in(ChordBeamSupport.class, ComponentExtraction.class).getDeclaredMethods())
                .filter(m -> m.getName().equals(name) && m.getParameterCount() == args.length)
                .findFirst().orElseThrow();
        method.setAccessible(true);
        return method.invoke(null, args);
    }

    private static Object make(String type, Object... args) throws Exception {
        var constructor = Class.forName(OmrScoreInterpreter.class.getName() + "$" + type)
                .getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        return constructor.newInstance(args);
    }


    private boolean recovers(boolean seed, boolean shaft, boolean sign, boolean source,
            boolean rival) throws Exception {
        Arrays.fill(labels, (byte) 0);
        Arrays.fill(gray, (byte) 247);
        if (sign) {
            mark(40, 58, 43, 91);
            mark(51, 69, 54, 102);
            mark(40, 69, 54, 73);
            mark(40, 86, 54, 90);
        }
        if (shaft)
            for (int y = 11; y <= 80; y++) Arrays.fill(gray, y * W + 79, y * W + 82, (byte) 0);
        for (int h : new int[]{58, 80})
            for (int y = -9; y <= 9; y++)
                for (int x = -10; x <= 10; x++) {
                    if (x * x / 100f + y * y / 81f > 1) continue;
                    int i = (h + y) * W + 71 + x;
                    labels[i] = (byte) (h == 58 || seed && x < -4 && Math.abs(y) <= 2 ? 2 : 5);
                    gray[i] = 0;
                }
        byte[] raw = gray.clone();
        if (!source)
            for (int y = 71; y <= 89; y++) Arrays.fill(raw, y * W + 61, y * W + 82, (byte) 247);
        var heads = new ArrayList<>(List.of(make("Component", 271, 61, 81, 49, 67, 71f, 58f)));
        if (rival) heads.add(make("Component", 211, 64, 82, 50, 66, 73f, 58f));
        var filled = new ArrayList<>();
        var staff = new OmrScoreInterpreter.Staff(38, 98, 15);
        call("recoverSignedChordMembers", call("findComponents", labels, W, H, (byte) 5),
                call("findComponents", labels, W, H, (byte) 2),
                call("findComponents", labels, W, H, (byte) 3),
                heads, filled, List.of(staff), labels, gray, raw, W, H);
        if (filled.isEmpty()) return false;
        assertEquals(1, filled.size());
        assertSame(heads.get(heads.size() - 1), filled.get(0));
        return true;
    }

    @Test public void intactSignedMemberWithOneFragment() throws Exception {
        assertTrue(recovers(true, true, true, true, false));
    }

    @Test public void requireAllWitnessesAndUniqueOwner() throws Exception {
        assertFalse(recovers(false, true, true, true, false));
        assertFalse(recovers(true, false, true, true, false));
        assertFalse(recovers(true, true, false, true, false));
        assertFalse(recovers(true, true, true, false, false));
        assertFalse(recovers(true, true, true, true, true));
    }
}
