// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class DetachedChordTest {
    private final byte[] raw = new byte[40 * 68];
    private final byte[] paper = new byte[raw.length];
    private final byte[] labels = new byte[raw.length];

    public DetachedChordTest() {
        Arrays.fill(raw, (byte) 176);
        Arrays.fill(paper, (byte) 246);
        for (int y = 0; y < 68; y++) {
            if (y < 2 || y >= 15) raw[40 * y + 20] = paper[40 * y + 20] = 60;
            if (y > 56) Arrays.fill(labels, 40 * y + 17, 40 * y + 24, OmrMeasurePostProcessor.NOTEHEAD);
        }
    }

    private boolean detached() {
        return OmrMeasurePostProcessor.detachedChord(labels, paper, raw, 40, 20, 0, 67, 11f);
    }

    @Test public void blankSpaceSeparatesChordFromOtherStaff() {
        assertTrue(detached());
    }

    @Test public void faintOriginalRuleCanSurviveOnlyOnShadedSource() {
        for (int y = 2; y < 15; y++) raw[40 * y + 21] = (byte) 151;
        assertFalse(detached());
    }

    @Test public void continuousPreparedRuleStillConnects() {
        for (int y = 2; y < 15; y++) paper[40 * y + 19] = (byte) 180;
        assertFalse(detached());
    }

    @Test public void isolatedDotsDoNotProveChord() {
        Arrays.fill(labels, 0, 40 * 65, (byte) 0);
        assertFalse(detached());
    }
}
