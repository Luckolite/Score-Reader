// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.Test;

public final class CompactFilledThirdTest {
    private static final int W = 108, H = 100, X = 54, Y = 44;
    private final byte[] labels = new byte[W * H], gray = new byte[W * H];
    private final byte[] source;
    private final Object upper;

    public CompactFilledThirdTest() throws Exception {
        Arrays.fill(gray, (byte) 255);
        for (int dy = -3; dy <= 10; dy++) {
            int radius = Math.abs(dy - 3.5) <= 1 ? 2 : 4;
            int row = (Y + dy) * W + X;
            Arrays.fill(gray, row - radius, row + radius, (byte) 40);
            Arrays.fill(labels, row - radius, row + radius,
                    dy < 4 ? OmrMeasurePostProcessor.NOTEHEAD : OmrMeasurePostProcessor.SYMBOL);
        }
        for (int y = Y + 7; y < Y + 19; y++) {
            gray[y * W + X - 4] = 50;
            labels[y * W + X - 4] = OmrMeasurePostProcessor.STEM_OR_REST;
        }
        source = gray.clone();
        upper = IncomingTieGridScenes.make("Component", 48, X - 4, X + 3, Y - 3, Y + 4, (float) X, (float) Y);
    }

    private List<Object> recover(Object other, boolean reserved) throws Exception {
        var method = OmrScoreInterpreter.class.getDeclaredMethod("recoverCompactFilledChords",
                List.class, List.class, List.class, List.class, byte[].class, byte[].class, byte[].class,
                int.class, int.class, Set.class);
        method.setAccessible(true);
        var heads = new ArrayList<>(List.of(upper));
        if (other != null) heads.add(other);
        var staff = new OmrScoreInterpreter.Staff(Y - 7, Y + 21, 7);
        staff.count = 2;
        method.invoke(null, List.of(staff), heads, new ArrayList<>(), List.of(), labels, gray,
                source, W, H, reserved ? Set.of(other) : Set.of());
        return heads;
    }

    @Test public void preservesOccupiedOrReservedHeadAndAbsorbsJustALooseRim() throws Exception {
        assertEquals(2, recover(null, false).size());
        var rim = IncomingTieGridScenes.make("Component", 6, X - 1, X + 1, Y + 8, Y + 9, (float) X, Y + 8.5f);
        assertFalse(recover(rim, false).contains(rim));
        assertSame(rim, recover(rim, true).get(1));
        var head = IncomingTieGridScenes.make("Component", 31, X - 3, X + 3, Y + 4, Y + 10, (float) X, Y + 7f);
        assertSame(head, recover(head, false).get(1));
    }

    @Test public void aRectangularRestOrAContradictorySourceCannotSupplyThePartner() throws Exception {
        Arrays.fill(source, (Y + 6) * W, (Y + 11) * W, (byte) 255);
        assertEquals(1, recover(null, false).size());
        Arrays.fill(gray, (Y + 6) * W, (Y + 11) * W, (byte) 255);
        assertEquals(1, recover(null, false).size());
    }

    @Test public void rejectsSolidInkAndRequiresTheJoiningShaft() throws Exception {
        Arrays.fill(labels, (Y + 11) * W, (Y + 19) * W, (byte) 0);
        assertEquals(1, recover(null, false).size());
        for (int y = Y + 11; y < Y + 19; y++)
            labels[y * W + X - 4] = OmrMeasurePostProcessor.STEM_OR_REST;
        for (int y = Y + 3; y <= Y + 4; y++) {
            Arrays.fill(gray, y * W + X - 4, y * W + X + 4, (byte) 35);
            Arrays.fill(source, y * W + X - 4, y * W + X + 4, (byte) 35);
        }
        assertEquals(1, recover(null, false).size());
    }
}
