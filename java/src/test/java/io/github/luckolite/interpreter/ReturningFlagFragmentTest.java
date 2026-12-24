// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class ReturningFlagFragmentTest {
    private final int width = 174, height = 130;
    private final byte[] ink = new byte[width * height];
    private final NoteSlideDetector.Head owner = new NoteSlideDetector.Head(80, 53, 12, 0, 0);

    private void row(int y, int first, int last) {
        Arrays.fill(ink, y * width + first, y * width + last + 1, (byte) 20);
    }

    private void drawFlag() {
        Arrays.fill(ink, (byte) 255);
        for (int y = 50; y <= 56; y++) row(y, 74, 85);
        for (int y = 54; y <= 93; y++) row(y, 74, 75);
        for (int y = 56; y <= 84; y++) {
            int x = y < 66 ? 85 + (y - 56) / 4 : 87 - (y - 66) / 2;
            row(y, x, x + 1);
        }
        for (int y = 84; y <= 88; y++) row(y, 75, 80 - (y - 84));
        row(87, 22, 154);
    }

    private boolean owns(int minX, int minY, int maxX, int maxY) {
        return DownFlagBranchOwnership.ownsReturningFragment(
                ink, width, height, owner, minX, minY, maxX, maxY);
    }

    @Test public void returningWingCanOwnSmallFragmentAtStaffCrossing() {
        drawFlag();
        assertTrue(owns(77, 78, 84, 87));
        assertFalse(owns(84, 78, 89, 87));
    }

    @Test public void completeCounterInWingPreservesHollowHead() {
        drawFlag();
        for (int y = 77; y <= 84; y++) {
            if (y == 77 || y == 84) row(y, 84, 93);
            else {
                row(y, 84, 84);
                row(y, 93, 93);
            }
        }
        assertFalse(owns(84, 78, 92, 85));
    }

    @Test public void shaftAndStaffRuleAloneCannotOwnFragment() {
        drawFlag();
        for (int y = 68; y <= 88; y++)
            if (y != 87) Arrays.fill(ink, y * width + 76, y * width + 92, (byte) 255);
        assertFalse(owns(77, 78, 84, 87));
    }
}
