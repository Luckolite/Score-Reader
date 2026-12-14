// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RepeatedPedalWordTest {
    private static final int W = 520, H = 230;
    private final byte[] ink = new byte[W * H];
    private final PrintedPedalGlyphs.Mark seed = new PrintedPedalGlyphs.Mark(1, 40, 100, 100, 141, .38f);

    public RepeatedPedalWordTest() {
        Arrays.fill(ink, (byte) 230);
        word(40);
        word(230);
        box(242, 58, 3, 48);
    }

    private void box(int x, int y, int w, int h) {
        for (int i = y; i < y + h; i++) Arrays.fill(ink, i * W + x, i * W + x + w, (byte) 60);
    }

    private void word(int x) {
        box(x + 2, 100, 17, 5);
        box(x + 2, 100, 4, 16);
        box(x + 2, 112, 17, 5);
        box(x + 13, 100, 6, 39);
        box(x + 4, 135, 15, 5);
        box(x + 22, 121, 5, 20);
        box(x + 22, 121, 10, 4);
        box(x + 22, 136, 31, 5);
        box(x + 47, 109, 6, 31);
        box(x + 36, 123, 14, 4);
        box(x + 36, 123, 5, 17);
        box(x + 54, 135, 6, 6);
    }

    private List<PrintedPedalGlyphs.Mark> scan(byte[] raw, byte[] gray, boolean seeded) {
        var marks = new ArrayList<PrintedPedalGlyphs.Mark>();
        if (seeded) marks.add(seed);
        PrintedPedalGlyphs.recoverScriptWords(marks, raw, gray, W, H, 0, 30, W, 190,
                18, new PrintedInkComponents());
        return marks;
    }

    @Test public void stemContactAndFusedPeriodKeepThePrintedWordBounds() {
        var words = scan(ink, ink.clone(), true);
        assertEquals(2, words.size());
        assertEquals(230, words.get(1).left());
        assertEquals(141, words.get(1).bottom());
        box(282, 137, 4, 2);
        assertEquals(2, scan(ink, ink.clone(), true).size());
    }

    @Test public void missingSeedPeriodOrSecondPlanePreventsRecovery() {
        assertTrue(scan(ink, ink.clone(), false).isEmpty());
        assertEquals(1, scan(ink, ink, true).size());
        var erased = ink.clone();
        for (int y = 133; y < 144; y++) Arrays.fill(erased, y * W + 283, y * W + 295, (byte) 230);
        assertEquals(1, scan(ink, erased, true).size());
        assertEquals(1, scan(erased, ink, true).size());
        var other = ink.clone();
        for (int y = 100; y < 142; y++) Arrays.fill(other, y * W + 230, y * W + 250, (byte) 230);
        assertEquals(1, scan(ink, other, true).size());
    }
}
