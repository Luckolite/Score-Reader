// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.Arrays;
import org.junit.Test;

/** Procedural pixel figures over an isolated three-attack rail. */
public class SubdivisionDigitTest {
    private static boolean recognized(int gap, String... rows) {
        int w = 24 * gap, h = 16 * gap, x = 10 * gap, y = 4 * gap;
        byte[] gray = new byte[w*h];
        Arrays.fill(gray, (byte) 255);
        for (int i = 0; i < rows.length; i++)
            for (int j = 0; j < rows[i].length(); j++) {
                int value = switch (rows[i].charAt(j)) {
                    case '#' -> 40;
                    case '+' -> 115;
                    case '.' -> 130;
                    default -> 255;
                };
                gray[(y + i) * w + x + j] = (byte) value;
            }
        for (int line = 0; line < gap / 2; line++)
            Arrays.fill(gray, (6*gap + line)*w + 8*gap, (6*gap + line)*w + 12*gap + 2, (byte) 0);
        for (int stem = 8; stem <= 12; stem += 2)
            for (int row = 6*gap; row < 10*gap; row++) gray[row*w + stem*gap] = 0;
        return TupletNumeralSearch.findContrastedNumeral(gray, w, h, 7.5f*gap, 11.5f*gap,
                10*gap, 10*gap, gap, true, Float.NaN, Float.NaN, 3) != null;
    }

    @Test public void descendingTwoKeepsItsBroadTerminal() {
        assertFalse(recognized(11,
                "    #####  ",
                "   ##   ## ",
                "  ##    ###",
                "  ###   ###",
                "  ###  ####",
                "  ##   ### ",
                "      ###  ",
                "     ###   ",
                "    ###    ",
                "   ###   # ",
                "  ##    ## ",
                " ######### ",
                "#########  ",
                "........   "));
    }

    @Test public void twoOpenBowlsSurviveAtSmallScale() {
        assertTrue(recognized(8,
                "  ####  ",
                " ## .## ",
                " ##  ## ",
                "    ##  ",
                "  ###   ",
                "    ##  ",
                "  .  ## ",
                "##. .## ",
                "##  ##  ",
                " +###   "));
    }
}
