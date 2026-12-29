// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

/** Independent crossbars with all thin shafts lost in the scan. */
public class CancelledOpeningKeyExtraTest {
    private static final int W = 800, H = 360, GAP = 16;
    private final byte[] labels = new byte[W*H], gray = new byte[W*H];

    private void draw(int x, int count, boolean bass, boolean natural) {
        int top = bass ? 224 : 72;
        int[] steps = {0, 3, -1, 2, 5, 1, 4};
        for (int k = 0; k < count; k++) {
            int y = top+(bass ? GAP : 0)+steps[k]*GAP/2;
            int half = natural ? 4 : 5;
            for (int j : new int[] {-6, 6}) for (int i = -2; i <= 2; i++) {
                int row = (y+j+i)*W + x + k*14;
                Arrays.fill(gray, row-half, row+half+1, (byte)0);
                if (k == 0) Arrays.fill(labels, row-half, row+half+1, OmrMeasurePostProcessor.CLEF_OR_KEY);
            }
        }
    }

    private PairedSharpHeader.Run read(int n, int canceled, boolean lower) {
        Arrays.fill(gray, (byte)255);
        for (int t : new int[] {72, 224}) for (int k = 0; k < 5; k++)
            Arrays.fill(gray, (t+k*GAP)*W+64, (t+k*GAP+1)*W, (byte)0);
        draw(148, n, false, false);
        draw(148, n, true, false);
        draw(480, canceled, false, true);
        if (lower) draw(480, canceled, true, true);
        return PairedSharpHeader.cancelledOpening(labels, gray, W, H, 203, 466, 72, GAP, 224, GAP);
    }

    @Test public void matchingCancellationsConfirmTheOpening() {
        for (int i=3; i<=6; i++) assertEquals(i, read(i, i, true).fifths());
    }
    @Test public void aLongerCancellationCannotConfirmTheOpening() {
        assertNull(read(4, 5, true));
    }
    @Test public void aShorterCancellationCannotConfirmTheOpening() {
        assertNull(read(4, 3, true));
    }
    @Test public void oneCancellationStaffIsInsufficient() {
        assertNull(read(4, 4, false));
    }
}
