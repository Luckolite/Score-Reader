// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public final class FilledSecondCoresTest {
    @Test public void bothBodiesRequireIndependentInkAndLabelEvidence() throws Exception {
        int w = 100;
        var head = IncomingTieGridScenes.make("Component", 244, 36, 64, 41, 59, 50f, 50f);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("filledSecondCores",
                byte[].class, byte[].class, int.class, head.getClass(), float.class);
        method.setAccessible(true);
        for (int side : new int[]{-1, 1}) {
            var labels = new byte[w * w];
            var gray = new byte[w * w];
            Arrays.fill(gray, (byte) 245);
            for (int sign : new int[]{-1, 1})
                for (int y = -6; y <= 6; y++)
                    for (int x = -7; x <= 7; x++) {
                        if ((x*x)/49.0 + (y*y)/36.0 > 1) continue;
                        int p = (50 - 3 * sign + y) * w + 50 + 7 * sign + x;
                        labels[p] = OmrMeasurePostProcessor.NOTEHEAD;
                        gray[p] = 20;
                    }
            assertTrue((boolean) method.invoke(null, labels, gray, w, head, 12f));
            for (int y = -2; y <= 2; y++) {
                int p = (50 - 3 * side + y) * w + 50 + 7 * side;
                Arrays.fill(gray, p - 2, p + 3, (byte) 245);
            }
            assertFalse((boolean) method.invoke(null, labels, gray, w, head, 12f));
            for (int y = -2; y <= 2; y++) {
                int p = (50 - 3 * side + y) * w + 50 + 7 * side;
                Arrays.fill(gray, p - 2, p + 3, (byte) 20);
                Arrays.fill(labels, p - 2, p + 3, (byte) 0);
            }
            assertFalse((boolean) method.invoke(null, labels, gray, w, head, 12f));
        }
    }
}
