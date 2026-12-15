// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class OpeningBassLedgerThirdTest {
    private static final int W = 780, H = 560, X = 332;
    private final byte[] labels = new byte[W * H], ink = new byte[W * H];

    private void line(int x, int y, int w, int h, byte label) {
        for (int r = y; r < y + h; r++) {
            Arrays.fill(labels, r * W + x, r * W + x + w, label);
            Arrays.fill(ink, r * W + x, r * W + x + w, (byte) 32);
        }
    }

    private void head(int x, int y) {
        for (int dy = -10; dy <= 10; dy++) {
            int radius = (int) Math.round(10 * Math.sqrt(1 - dy * dy / 110.0));
            line(x - radius + dy / -3, y + dy, 2 * radius + 1, 1, OmrMeasurePostProcessor.NOTEHEAD);
        }
    }

    private List<Integer> pitches(boolean sourceLedger, int stem) {
        Arrays.fill(ink, (byte) 235);
        Arrays.fill(labels, (byte) 0);
        for (int top : new int[] {100, 400}) {
            for (int i = 0; i < 5; i++)
                line(25, top + 18 * i - 1, 730, 3, OmrMeasurePostProcessor.STAFF);
        }
        line(X - 10, 364, 3, stem, OmrMeasurePostProcessor.STEM_OR_REST);
        head(X, 365);
        head(X, 390);
        line(X - 18, 374, 37, 4, OmrMeasurePostProcessor.SYMBOL);
        byte[] original = ink.clone();
        if (!sourceLedger) {
            for (int y = 374; y < 378; y++) {
                Arrays.fill(original, y * W + X - 18, y * W + X - 10, (byte) 235);
                Arrays.fill(original, y * W + X + 10, y * W + X + 19, (byte) 235);
            }
        }
        var bars = List.of(new MeasureRegion(.04f, .36f, .17f, .85f),
                new MeasureRegion(300f / W, .95f, .17f, .85f));
        return OmrScoreInterpreter.analyze(labels, ink, W, H, bars, original).notes().stream()
                .filter(n -> n.staffIndex() == 1).map(ScoreNoteEvent::staffStep).sorted().toList();
    }

    @Test public void admittedHeadStillUsesItsSharedLedgerAndShaft() {
        assertEquals(List.of(9, 11), pitches(true, 92));
    }

    @Test public void unconfirmedLedgerDoesNotCreateAThird() {
        assertEquals(List.of(9), pitches(false, 92));
    }

    @Test public void shortStemPreservesTheStaffEstimate() {
        assertEquals(List.of(9, 12), pitches(true, 57));
    }
}
