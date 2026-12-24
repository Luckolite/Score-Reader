// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public final class FaintMeterPairTest {
    private static MeterGlyphMatcher matcher(boolean ambiguous) {
        boolean[] ink = new boolean[12 * 16];
        Arrays.fill(ink, true);
        var full = new MeterGlyphMatcher.Glyph(12, 16, ink);
        var blank = new MeterGlyphMatcher.Glyph(12, 16, new boolean[ink.length]);
        return new MeterGlyphMatcher((text, size) ->
                text.equals("\ue084") || ambiguous && text.equals("\ue088") ? full : blank);
    }

    private static int[] pair(int density) {
        int[] pixels = new int[24 * 32];
        Arrays.fill(pixels, 255);
        for (int y = 0; y < 32; y++) for (int x = 6; x < 18; x++) {
            int tone = (x * 31 + y * 23) % 100;
            pixels[y * 24 + x] = y >= 16 || tone >= density ? 100
                    : tone < density - 8 ? 152 : tone < density - 4 ? 154 : 156;
        }
        return pixels;
    }

    @Test public void threeIndependentMasksPreserveTheLeadingPair() {
        int[] pixels = pair(30);
        var before = pixels.clone();
        assertEquals("4/4", matcher(false).read(pixels,24,32,16,0,8).text());
        assertArrayEquals(before, pixels);
    }

    @Test public void repeatsRequireDistinctMasksAndConfidentWinners() {
        var m = matcher(false);
        assertEquals("", m.read(pair(40),24,32,16,0,8).text());
        assertEquals("", matcher(true).read(pair(30),24,32,16,0,8).text());
        assertEquals("", m.read(pair(30),24,32,16,0,8,"3","4").text());
        int[] same = pair(30);
        for (int i=0;i<same.length;i++) if (same[i] == 156) same[i] = 154;
        assertEquals("", m.read(same,24,32,16,0,8).text());
    }
}
