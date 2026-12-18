// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class PairedBeamDividerTest {
    private static final int W = 480, H = 480;
    private final byte[] gray = new byte[W * H];
    private final byte[] labels = new byte[gray.length];
    private final byte[] raw = new byte[gray.length];
    private final List<MeasureRegion> regions = List.of(
            new MeasureRegion(.1f, .475f, 40f / H, 440f / H),
            new MeasureRegion(.525f, .9f, 40f / H, 440f / H));

    private void paint(int x, int y, int width, int height, int label) {
        for (int row = y; row < y + height; row++) {
            int start = row * W + x;
            Arrays.fill(gray, start, start + width, (byte) 80);
            Arrays.fill(raw, start, start + width, (byte) 90);
            Arrays.fill(labels, start, start + width, (byte) label);
        }
    }

    private void beams() {
        Arrays.fill(gray, (byte) 245);
        Arrays.fill(raw, (byte) 230);
        Arrays.fill(labels, (byte) 0);
        paint(190, 166, 95, 14, 5);
        paint(190, 188, 95, 14, 5);
        paint(195, 390, 90, 17, 5);
    }

    private int count() {
        return PairedBeamDivider.join(regions, labels, gray, raw, W, H).size();
    }

    @Test
    public void requiresBothHandsAndSourceInk() {
        beams();
        assertEquals(1, count());
        Arrays.fill(raw, 380 * W, 415 * W, (byte) 255);
        assertEquals(2, count());
        beams();
        paint(230, 188, 20, 14, 0);
        assertEquals(2, count());
    }

    @Test
    public void retainsPrintedOrSegmentedBar() {
        beams();
        paint(242, 218, 3, 80, 0);
        assertEquals(2, count());
        beams();
        paint(241, 65, 3, 50, 1);
        assertEquals(2, count());
    }
}
