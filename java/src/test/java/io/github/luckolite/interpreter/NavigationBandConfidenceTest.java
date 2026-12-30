// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class NavigationBandConfidenceTest {
    private static final class Mock implements PortableOcr.Inference {
        int calls;
        String alternate = "D.S.al";
        float alternateConfidence = .94f;

        @Override public float[][] detect(float[] input, int width, int height) {
            float[][] result = new float[height][width];
            for (int y = height / 3; y < height * 2 / 3; y++)
                Arrays.fill(result[y], width / 4, width * 3 / 4, .95f);
            return result;
        }

        @Override public float[][] recognize(float[] input, int width, int height) {
            boolean first = calls++ == 0;
            String text = first ? "D.S.al" : alternate;
            float[][] result = new float[text.length()][dictionary().size()];
            for (int i = 0; i < result.length; i++) {
                float p = first ? .60f : alternateConfidence;
                result[i][0] = 1 - p;
                result[i][dictionary().indexOf(text.substring(i, i + 1))] = p;
            }
            return result;
        }

        @Override public List<String> dictionary() {
            return List.of("", "D", ".", "S", "a", "l", "C");
        }
    }

    @Test public void matchingRetryKeepsFullBoundsAndOrdinaryReadsStaySingle() throws Exception {
        var mock = new Mock();
        var reader = new PortableOcr(mock);
        var page = new byte[160 * 48];
        var confirmed = reader.navigationLines(page, 160, 48).get(0);
        assertEquals(2, mock.calls);
        assertEquals(.94f, confirmed.confidence(), .001f);
        mock.calls = 0;
        var ordinary = reader.readGrayCrop(page, 160, 0, 320, 96, 2);
        assertEquals(1, mock.calls);
        var original = ordinary.getTextBlocks().get(0).getLines().get(0).getBoundingBox();
        assertEquals(original.left, confirmed.left() * 2, .01f);
        assertEquals(original.right, confirmed.right() * 2, .01f);
        assertEquals(original.top, confirmed.top() * 2, .01f);
        assertEquals(original.bottom, confirmed.bottom() * 2, .01f);
    }

    @Test public void conflictingOrWeakSecondReadingCannotRaiseConfidence() throws Exception {
        var mock = new Mock();
        var reader = new PortableOcr(mock);
        var page = new byte[160 * 48];
        mock.alternate = "D.C.al";
        var conflict = reader.navigationLines(page, 160, 48).get(0);
        assertEquals("D.S.al", conflict.text());
        assertEquals(.60f, conflict.confidence(), .001f);
        mock.calls = 0;
        mock.alternate = "D.S.al";
        mock.alternateConfidence = .79f;
        assertEquals(.60f, reader.navigationLines(page, 160, 48).get(0).confidence(), .001f);
    }
}
