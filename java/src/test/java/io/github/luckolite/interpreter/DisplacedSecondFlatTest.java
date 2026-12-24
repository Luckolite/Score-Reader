// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class DisplacedSecondFlatTest {
    private static final int W = 180, H = 180;
    private final byte[] gray = new byte[W * H], labels = new byte[W * H];

    private static void rect(byte[] a, int left, int right, int top, int bottom, int color) {
        for (int y = top; y <= bottom; y++)
            Arrays.fill(a, y * W + left, y * W + right + 1, (byte) color);
    }

    private static Object make(String name, Object... args) throws Exception {
        var c = Class.forName(OmrScoreInterpreter.class.getName() + "$" + name)
                .getDeclaredConstructors()[0];
        c.setAccessible(true);
        return c.newInstance(args);
    }

    private int upper(boolean natural) throws Exception {
        Arrays.fill(gray, (byte) 255);
        rect(labels, 50, 52, 55, 84, 3);
        rect(labels, 59, 61, 63, 94, 3);
        rect(labels, 50, 61, 63, 66, 3);
        rect(labels, 50, 61, 80, 83, 3);
        if (natural) {
            for (int i = 0; i < labels.length; i++)
                if (labels[i] != 0) gray[i] = 0;
        } else {
            rect(gray, 50, 52, 55, 94, 0);
            rect(gray, 50, 61, 79, 80, 0);
            rect(gray, 50, 61, 90, 91, 0);
            rect(gray, 60, 61, 79, 91, 0);
        }
        var mark = make("Component", 220, 50, 61, 55, 94, 55.5f, 74.5f);
        var seed = make("AccidentalCandidate", mark, (byte) 3);
        var pair = make("Component", 520, 69, 105, 68, 92, 87f, 80f);
        var upper = make("Component", 260, 87, 105, 68, 84, 96f, 76f);
        var lower = make("Component", 260, 69, 87, 76, 92, 78f, 84f);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("displacedSecondAccidental",
                byte[].class, byte[].class, int.class, int.class, List.class, pair.getClass(),
                pair.getClass(), List.class, float.class, List.class);
        method.setAccessible(true);
        return (int) method.invoke(null, labels, gray, W, H, List.of(seed), pair, upper,
                List.of(lower, upper), 16f, List.of(pair));
    }

    @Test public void lowerFlatCannotAlsoCancelUpperNote() throws Exception {
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY, upper(false));
    }

    @Test public void actualNaturalKeepsUpperOwnership() throws Exception {
        assertEquals(ScoreNoteEvent.ACCIDENTAL_NATURAL, upper(true));
    }
}
