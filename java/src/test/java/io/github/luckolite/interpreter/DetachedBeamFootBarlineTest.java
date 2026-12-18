// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class DetachedBeamFootBarlineTest {
    private static final int WIDTH = 320, HEIGHT = 160, TOP = 56, BOTTOM = 104;

    @Test public void beamDoesNotCompleteDetachedVerticalStroke() {
        assertEquals(2, measureCount(false));
    }

    @Test public void beamDoesNotHideIndependentCompleteRule() {
        assertEquals(3, measureCount(true));
    }

    private static int measureCount(boolean connected) {
        byte[] labels = new byte[WIDTH * HEIGHT], gray = new byte[labels.length];
        Arrays.fill(gray, (byte) 255);
        for (int y = TOP; y <= BOTTOM; y += 12) {
            Arrays.fill(labels, y * WIDTH + 16, y * WIDTH + 305, (byte) 4);
            Arrays.fill(gray, y * WIDTH + 16, y * WIDTH + 305, (byte) 70);
        }
        for (int x : new int[] {25,160,230,301})
            for (int y = TOP; y <= BOTTOM; y++) {
                labels[y * WIDTH + x] = 1;
                if (x != 160 || connected || y <= 94)
                    gray[y * WIDTH + x] = 0;
            }
        for (int y = 98; y <= 103; y++)
            Arrays.fill(gray, y * WIDTH + 134, y * WIDTH + 188, (byte) 0);
        return OmrMeasurePostProcessor.process(labels, gray, WIDTH, HEIGHT).size();
    }
}
