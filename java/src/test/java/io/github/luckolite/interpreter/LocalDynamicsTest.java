// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public final class LocalDynamicsTest {
    private static final int W = 640, H = 440;

    private static PlayingTechniqueDetector.Word sign(byte[] gray, int left, int top) {
        for (int y = 0; y < 22; y++)
            for (int x = 0; x < 18; x++)
                if (x < 5 || y < 14 && (y < 4 || y > 9 || x > 13))
                    gray[(top + y) * W + left + x] = 0;
        return new PlayingTechniqueDetector.Word("p", (float)left / W, (float)top / H,
                (left + 18f) / W, (top + 22f) / H);
    }

    private static boolean ownsUpper(boolean rules, int head, int peer, boolean reverse) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        if (rules)
            for (int line = 84; line <= 132; line += 12)
                Arrays.fill(gray, W * line, W * (line + 1), (byte) 0);
        var upper = sign(gray, 210, 138);
        var lower = sign(gray, 210 + peer, 257);
        var high = new ScoreNoteEvent(0, (float) head / W, 4, 0, 3, 108f / H, false, 0, 0, 2, 1);
        var low = new ScoreNoteEvent(0, 220f / W, 4, 1, 3, 224f / H, false, 0, 0, 2, 1);
        var result = ScoreDynamicsDetector.detectDirectionCore(
                reverse ? List.of(lower, upper) : List.of(upper, lower),
                List.of(new PlayingTechniqueDetector.Staff(90, 138, 12, 0, 3),
                        new PlayingTechniqueDetector.Staff(200, 248, 12, 1, 3),
                        new PlayingTechniqueDetector.Staff(320, 368, 12, 2, 3)),
                List.of(new MeasureRegion(0, 1, 0, 1)),
                head > 0 ? List.of(high, low) : List.of(low), gray, W, H, gray, false);
        return result.changes().stream().anyMatch(c -> c.staffIndex() == 0);
    }

    @Test public void alignedCopiesUseLocalRulesInEitherOrder() {
        assertTrue(ownsUpper(true, 220, 0, false));
        assertTrue(ownsUpper(true, 220, 0, true));
    }

    @Test public void requiresLocalRulesAndHead() {
        assertFalse(ownsUpper(false, 220, 0, false));
        assertFalse(ownsUpper(true, 0, 0, false));
        assertFalse(ownsUpper(true, 255, 0, false));
    }

    @Test public void unrelatedSignsDoNotReassign() {
        assertFalse(ownsUpper(true, 220, 60, false));
    }
}
