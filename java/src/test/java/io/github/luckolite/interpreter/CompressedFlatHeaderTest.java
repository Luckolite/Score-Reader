// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class CompressedFlatHeaderTest {
    private static final int W = 640, H = 450, EDGE = 300;
    private static final int[] OFFSETS = {4, 1, 5, 2, 6, 3, 7};

    private static byte[] pair(int gap, int count, boolean bowl, int delta) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int top : new int[]{70, 245 + gap}) {
            for (int i = 0; i < count; i++) {
                int x = EDGE - Math.round((1.7f + .7f * (count - 1 - i)) * gap);
                int y = top + Math.round((.7f + OFFSETS[i] * .5f) * gap);
                if (top > 70 && i == count - 1) y += delta;
                for (int j = 0; j < 2.4f * gap; j++)
                    for (int k = 0; k < 3; k++) ink[(y-j)*W+x+k] = 0;
                if (bowl || i + 1 < count) for (int j = 0; j < 1.1f * gap; j++)
                    for (int k = 1; k < .82f * gap; k++)
                        if (Math.abs(k - j * .8f) < .17f * gap || j >= .72f * gap)
                            ink[(y-j)*W+x+k] = 0;
            }
        }
        return ink;
    }

    @Test public void alignedFlatsCanExtendSeveralSignatureLengths() {
        for (int gap : new int[]{14, 18, 22}) for (int count = 3; count <= 7; count++)
            assertEquals("spacing " + gap + " count " + count, count,
                    PairedStaffHeader.compressedFlats(pair(gap, count, true, 0),
                            W, H, EDGE, gap, 70, 245, count - 1));
    }

    @Test public void bareShaftAndMisalignedCopyCannotExtendTheKey() {
        for (int gap : new int[]{14, 18, 22}) {
            assertEquals(0, PairedStaffHeader.compressedFlats(pair(gap, 3, false, 0),
                    W, H, EDGE, gap, 70, 245, 2));
            assertEquals(0, PairedStaffHeader.compressedFlats(pair(gap, 3, true, gap),
                    W, H, EDGE, gap, 70, 245, 2));
        }
    }
}
