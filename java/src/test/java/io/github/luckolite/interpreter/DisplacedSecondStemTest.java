// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class DisplacedSecondStemTest {
    static final int W = 80, H = 140, X = 40, TOP = 55, BOTTOM = 84;
    final byte[] labels = new byte[W * H], gray = new byte[W * H], source = new byte[W * H];

    private void print(int direction, int halfWidth, int gapLength) {
        Arrays.fill(gray, (byte) 255);
        Arrays.fill(source, (byte) 255);
        for (int d = 1; d <= 29; d++) {
            int y = (direction > 0 ? BOTTOM : TOP) + direction * d;
            if (d >= 8 && d < 8 + gapLength) continue;
            for (int x = X - halfWidth; x <= X + halfWidth; x++) {
                labels[y * W + x] = OmrMeasurePostProcessor.STEM_OR_REST;
                source[y * W + x] = gray[y * W + x] = 0;
            }
        }
    }

    private boolean stem(int direction, boolean labelled) {
        return OmrScoreInterpreter.seamStem(labels, gray, source, W, H,
                X, TOP, BOTTOM, 16, direction, labelled);
    }

    @Test public void acceptsOppositeShaftOnEitherSide() {
        print(1, 1, 1);
        assertFalse(stem(-1, false));
        assertTrue(stem(1, true));
        print(-1, 1, 0);
        assertTrue(stem(-1, true));
        assertFalse(stem(1, true));
    }
    @Test public void defaultDoesNotRequireLabels() {
        print(1, 1, 0);
        Arrays.fill(labels, (byte) 0);
        assertTrue(stem(1, false));
        assertFalse(stem(1, true));
    }
    @Test public void rejectsBroadBlot() {
        print(1, 7, 0);
        assertFalse(stem(1, true));
    }
    @Test public void rejectsBrokenConnection() {
        print(1, 1, 4);
        assertFalse(stem(1, true));
    }
    @Test public void requiresInkInBothPlanes() {
        print(1, 1, 0);
        Arrays.fill(source, (byte) 255);
        assertFalse(stem(1, true));
    }
    @Test public void croppedStemIsInconclusive() {
        print(-1, 1, 0);
        assertFalse(OmrScoreInterpreter.seamStem(labels, gray, source, W, H,
                X, 18, BOTTOM, 16, -1, true));
    }
}
