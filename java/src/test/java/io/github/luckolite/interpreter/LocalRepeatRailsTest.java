// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class LocalRepeatRailsTest {
    private static final int W = 420, H = 245, GAP = 16;
    private static final int DOT_X = 235, INNER = 246, OUTER = 253;
    private static final int TOP = 70;
    private static final List<PlayingTechniqueDetector.Staff> STAFF = List.of(
            new PlayingTechniqueDetector.Staff(TOP, TOP + 4 * GAP, GAP, 0, 1));
    private static final List<MeasureRegion> BARS = List.of(
            new MeasureRegion(.20f, INNER / (float) W, .23f, .64f),
            new MeasureRegion((OUTER + 8f) / W, .90f, .23f, .64f));

    private static int top(int x) {
        return TOP + Math.round((x - DOT_X) * .14f);
    }

    private byte[] page(boolean dots, boolean pair, boolean shade) {
        byte[] data = new byte[W * H];
        Arrays.fill(data, (byte) 240);
        for (int x = 207; x <= 305; x++) {
            for (int line = 0; line < 5; line++) {
                int y = top(x) + line * GAP;
                data[y * W + x] = 35;
                data[(y + 1) * W + x] = 35;
            }
        }
        for (int x = INNER; x <= OUTER + 7; x++) {
            int tone = x >= OUTER || pair && x <= INNER + 1 ? 30 : shade ? 158 : 240;
            if (tone == 240) continue;
            for (int y = top(x); y <= top(x) + 4 * GAP; y++) {
                if (tone < (data[y * W + x] & 255)) data[y * W + x] = (byte) tone;
            }
        }
        if (dots) {
            for (int y : new int[] {TOP + 24, TOP + 40}) {
                for (int dy = -3; dy <= 3; dy++) {
                    for (int dx = -3; dx <= 3; dx++) {
                        if (dx * dx + dy * dy <= 9) data[(y + dy) * W + DOT_X + dx] = 30;
                    }
                }
            }
        }
        return data;
    }

    @Test
    public void localFiveRuleFitRecoversAnOutgoingRepeatBeforeBinding() {
        byte[] prepared = page(true, true, false);
        assertTrue(PrintedRepeatGlyphs.detect(prepared, W, H, STAFF, BARS).isEmpty());
        var found = PrintedRepeatGlyphs.detect(prepared, page(true, true, true), W, H, STAFF, BARS);
        assertEquals(1, found.size());
        assertTrue(found.get(0).outgoing());
        assertEquals(1, found.get(0).boundary());
    }

    @Test
    public void originalMustProveBothDotCoresAndBothBarCores() {
        byte[] prepared = page(true, true, false);
        assertTrue(PrintedRepeatGlyphs.detect(prepared, page(false, true, true), W, H, STAFF, BARS).isEmpty());
        assertTrue(PrintedRepeatGlyphs.detect(prepared, page(true, false, false), W, H, STAFF, BARS).isEmpty());
    }
}
