// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ContinuousBeamDividerTest {
    private static final int WIDTH = 640, HEIGHT = 480;
    private final byte[] labels = new byte[WIDTH * HEIGHT], gray = new byte[labels.length];
    private final List<MeasureRegion> bars = List.of(
            new MeasureRegion(.05f, .48f, 40f / HEIGHT, 440f / HEIGHT),
            new MeasureRegion(.52f, .95f, 40f / HEIGHT, 440f / HEIGHT));

    private void rails(int count) {
        Arrays.fill(gray, (byte) 255);
        for (int x = 200; x < 440; x++) {
            for (int i = 0; i < count; i++) {
                int top = 140 + i * 15 + (x - 200) / 12;
                for (int y = top; y < top + 9; y++) {
                    labels[y * WIDTH + x] = OmrMeasurePostProcessor.SYMBOL;
                    gray[y * WIDTH + x] = 15;
                }
            }
        }
    }

    private List<MeasureRegion> join(byte[] raw) {
        return ContinuousBeamDivider.join(bars, labels, gray, raw, WIDTH, HEIGHT);
    }

    @Test public void joinsAcrossContinuousSlopingStack() {
        rails(4);
        assertEquals(List.of(new MeasureRegion(.05f, .95f, 40f / HEIGHT, 440f / HEIGHT)), join(gray));
    }

    @Test public void retriesMaskedEndpointButStillRequiresFourRailsInSource() {
        rails(4);
        for (int y = 138; y < 154; y++)
            Arrays.fill(labels, WIDTH * y + 230, WIDTH * y + 250, (byte) 0);
        byte[] raw = gray.clone();
        assertEquals(1, join(raw).size());
        for (int y = 138; y < 154; y++)
            Arrays.fill(raw, WIDTH * y + 230, WIDTH * y + 260, (byte) 255);
        assertSame(bars, join(raw));
    }

    @Test public void rejectsThinOrUncorroboratedSupport() {
        rails(3);
        assertSame(bars, join(gray));
        byte[] raw = gray.clone();
        rails(4);
        assertSame(bars, join(raw));
        for (int y = 110; y < 230; y++)
            Arrays.fill(labels, WIDTH * y + 305, WIDTH * y + 335, (byte) 0);
        assertSame(bars, join(gray));
    }

    @Test public void trueDividerSurvivesInEitherRaster() {
        rails(4);
        byte[] raw = gray.clone();
        for (int y = 330; y < 407; y++) raw[y * WIDTH + 324] = 0;
        assertSame(bars, join(raw));
        for (int y = 250; y < 290; y++) gray[y * WIDTH + 319] = 0;
        assertSame(bars, join(gray));
    }
}
