// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;

import static org.junit.Assert.*;

public class ScoreLayoutOrientationTest {
    private static final int WIDTH = 960, HEIGHT = 1280;

    /** Hand-drawn treble clef on staves whose left edge leans across the page. */
    private static byte[] slanted(int systems, boolean clefs) {
        String[] treble = {
                "       ##   ", "      ####  ", "     ##  #  ", "     #   #  ",
                "     #  ##  ", "     # ###  ", "     ####   ", "     ###    ",
                "    ####    ", "   ####     ", "  #####     ", "  ### #     ",
                " ###  #     ", "###  #####  ", "##  ####### ", "## ## #  ###",
                "# ##   #  ##", "# ##   #  ##", "# ##   #  ##", "#  ##  #  ##",
                " #  #  # ## ", " ##    #### ", "  ########  ", "    #####   ",
                "        #   ", "        #   ", "  ###   #   ", " ####   #   ",
                " ####  ##   ", "  ######    ", "   ####     "
        };
        byte[] pixels = new byte[WIDTH * HEIGHT];
        Arrays.fill(pixels, (byte) 255);
        for (int i = 0; i < systems; i++) {
            int top = 150 + i * 185;
            for (int line = 0; line < 5; line++) {
                int y = top + 9 * line;
                int left = 235 - y / 5;
                Arrays.fill(pixels, y * WIDTH + left, y * WIDTH + 865, (byte) 0);
            }
            if (!clefs) continue;
            for (int row = 0; row < treble.length * 2; row++) {
                int y = top + row - 14;
                int left = 235 - y / 5;
                for (int x = 0; x < 24; x++)
                    if (treble[row / 2].charAt(x / 2) == '#')
                        pixels[y * WIDTH + left + 5 + x] = 0;
            }
        }
        return pixels;
    }

    private static byte[] turn(byte[] pixels, int width, int height) {
        byte[] out = new byte[pixels.length];
        for (int i = 0; i < pixels.length; i++)
            out[(i % width) * height + height - 1 - i / width] = pixels[i];
        return out;
    }

    @Test public void repeatedSlantedClefsRecoverAllThreeTurns() {
        byte[] pixels = slanted(5, true);
        assertTrue(ScoreImageLayout.detect(pixels, WIDTH, HEIGHT).isEmpty());
        for (int i = 1; i < 4; i++) {
            int w = i % 2 == 1 ? HEIGHT : WIDTH;
            int h = i % 2 == 1 ? WIDTH : HEIGHT;
            pixels = turn(pixels, h, w);
            var detected = ScoreImageLayout.detect(pixels, w, h);
            assertEquals(1, detected.size());
            assertEquals(i, detected.get(0).turns());
        }
    }

    @Test public void bareSystemsAndOneIsolatedClefCannotSetOrientation() {
        for (byte[] pixels : new byte[][]{slanted(5, false), slanted(1, true)})
            assertTrue(ScoreImageLayout.detect(turn(pixels, WIDTH, HEIGHT), HEIGHT, WIDTH).isEmpty());
    }

    private static byte[] closingSystem(boolean clefs) {
        byte[] pixels = new byte[WIDTH * HEIGHT];
        Arrays.fill(pixels, (byte) 255);
        for (int top : new int[]{110, 198, 286}) {
            for (int line = 0; line < 5; line++) {
                int row = (top + line * 8) * WIDTH;
                Arrays.fill(pixels, row + 110, row + 900, (byte) 0);
            }
            for (int y = top; y <= top + 32; y++) {
                int row = y * WIDTH;
                pixels[row + 893] = 0;
                Arrays.fill(pixels, row + 896, row + 900, (byte) 0);
            }
            if (!clefs) continue;
            // C clef with mirrored curves to the right of its double upright.
            String[] arch = {"  ####  ", " ##  ## ", " ##   ##", "      ##", "      ##",
                    "  #   ##", "  ##  ##", " ## ##  ", "##      "};
            for (int y = 0; y <= 32; y++) {
                int row = (top + y) * WIDTH + 114;
                Arrays.fill(pixels, row, row + 4, (byte) 0);
                pixels[row + 6] = 0;
                String curve = arch[Math.min(y, 32 - y) / 2];
                for (int x = 0; x < 16; x++)
                    if (curve.charAt(x / 2) == '#') pixels[row + 8 + x] = 0;
            }
        }
        return pixels;
    }

    @Test public void finalDoubleBarsCannotStandInForRepeatedClefs() {
        assertTrue(ScoreImageLayout.detect(closingSystem(false), WIDTH, HEIGHT).isEmpty());
        byte[] sideways = turn(closingSystem(true), WIDTH, HEIGHT);
        var detected = ScoreImageLayout.detect(turn(sideways, HEIGHT, WIDTH), WIDTH, HEIGHT);
        assertEquals(1, detected.size());
        assertEquals(2, detected.get(0).turns());
    }
}
