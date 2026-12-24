// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class RepeatedPhraseAliasesTest {
    private static final int W = 220, H = 120;
    private final byte[] gray = new byte[W * H];

    private void flag(int x, int y) {
        for (int j = -20; j < 6; j++) Arrays.fill(gray, (y+j)*W+x-7, (y+j)*W+x-4, (byte) 0);
        for (int i = 0; i <= 17; i++)
            for (int j = 0; j < 6; j++) gray[(y+1+j-i/2)*W+x-7+i] = 0;
    }

    @Test public void shiftedFlagsMatchButMissingFlagDoesNot() {
        Arrays.fill(gray, (byte) 255);
        flag(60, 55);
        assertFalse(RepeatedPhraseAliases.matches(gray, W, H, 60, 55, 152, 55, 16));
        flag(155, 52);
        assertTrue(RepeatedPhraseAliases.matches(gray, W, H, 60, 55, 152, 55, 16));
        assertFalse(RepeatedPhraseAliases.matches(gray, W, H, 60, 55, 210, 55, 16));
    }

    @Test public void repeatedRulesAndUniformInkDoNotQualify() {
        assertFalse(RepeatedPhraseAliases.matches(gray, W, H, 60, 55, 152, 55, 16));
        Arrays.fill(gray, (byte) 255);
        for (int y = 35; y < 82; y += 16) Arrays.fill(gray, y*W, (y+3)*W, (byte) 0);
        assertFalse(RepeatedPhraseAliases.matches(gray, W, H, 60, 55, 152, 55, 16));
    }
}
