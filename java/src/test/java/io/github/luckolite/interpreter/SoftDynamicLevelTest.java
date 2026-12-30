// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.Arrays;
import org.junit.Test;

/** Synthetic low-contrast letter bodies. */
public class SoftDynamicLevelTest {
    private static String read(String... rows) {
        int w = rows[0].length() * 4, h = rows.length * 4;
        byte[] ink = new byte[w * h];
        Arrays.fill(ink, (byte) 235);
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                char c = rows[y / 4].charAt(x / 4);
                if (c != ' ') ink[y * w + x] = (byte) (c == '#' ? 66 : 135);
            }
        return ScoreDynamicsDetector.softLevel(ink, w, 0, 0, w, h);
    }

    @Test public void compactPianoNeedsCounterAndDescender() {
        assertEquals("p", read("  ....  ", "  .####.", "  ##.## ", "  ##.## ",
                " ####.  ", "##.     ", "##      ", "..      "));
        assertNull(read("  ....  ", "  .####.", "  ##### ", "  ##### ",
                " ####.  ", "##.     ", "##      ", "..      "));
        assertNull(read("  ....  ", "  .####.", "  ##.## ", "  ##.## ",
                " ####.  ", "        ", "        ", "        "));
    }

    @Test public void lowShoulderDistinguishesMezzoFromSimplePiano() {
        assertEquals("mp", read(" ....... ###### ", "........  ##..##",
                "........  ##..##", "....... ###..## ", " ...... #####   ",
                "       ###      ", "       ###      ", "      ...       "));
    }

    @Test public void forteNeedsSeparatedHookAndFoot() {
        assertEquals("f", read("     .##", "    ##..", "    ##  ", "   .#   ",
                "   #.   ", "  ##    ", "###.    ", "..      "));
        assertEquals("mf", read("       .###", "      ####.", ".... .##   ", ".... ##    ",
                "....###    ", "    ###    ", "   ###     ", "   ..      "));
        assertNull(read("     .##", "    ##..", "    ##  ", "   .#   ",
                "   #.   ", "  ##    ", "        ", "        "));
    }
}
