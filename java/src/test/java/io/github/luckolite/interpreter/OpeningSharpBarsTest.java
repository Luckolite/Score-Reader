// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;
import org.junit.Test;
import static org.junit.Assert.*;
public class OpeningSharpBarsTest {
    @Test public void blurredSharpRequiresBothPitchesAndTheMatchingMeter() {
        int w = 200, h = 260, gap = 16;
        byte[] gray = new byte[w * h], labels = new byte[w * h];
        java.util.Arrays.fill(gray, (byte) 245);
        var upper = new OmrScoreInterpreter.Staff(48, 112, gap);
        var lower = new OmrScoreInterpreter.Staff(160, 224, gap);
        for (int y : new int[]{48, 176}) {
            for (int side : new int[]{-1, 1}) {
                for (int dx = -7; dx <= 7; dx++) {
                    int mid = (y + side * 8 - Math.round(dx * .45f)) * w + 80 + dx;
                    for (int dy = -3; dy <= 3; dy++) {
                        gray[mid + w * dy] = 47;
                        labels[mid + w * dy] = OmrMeasurePostProcessor.CLEF_OR_KEY;
                    }
                }
            }
        }
        assertTrue(OmrScoreInterpreter.matchingSharpBars(labels, gray, gray.clone(), w, h, upper, lower, 76));
        assertFalse(OmrScoreInterpreter.matchingSharpBars(labels, gray, gray.clone(), w, h, upper, lower, 60));
        assertFalse(OmrScoreInterpreter.pairedSharpMeterInk(labels, gray, gray.clone(), w, h, upper, lower, 60));
        for (int top : new int[]{48, 160})
            for (int row = 0; row < 64; row++)
                for (int col = 98; col < 118; col++)
                    if (col >= 108 && col <= 115 || row % 32 > 14 && row % 32 < 21)
                        gray[(top + row) * w + col] = 47;
        assertTrue(OmrScoreInterpreter.pairedSharpMeterInk(labels, gray, gray.clone(), w, h, upper, lower, 60));
        upper.count = lower.count = 2;
        lower.index = 1;
        var bars = java.util.List.of(new MeasureRegion(.52f, 1, 0, 1));
        var staffs = java.util.List.of(upper, lower);
        var digit = new ScoreRestEvent(0, .04f, 80f / h, 60f / h, 0, 2, 1);
        assertTrue(OmrScoreInterpreter.pairedMeterOwnsOpeningRest(
                digit, bars, staffs, labels, gray, gray.clone(), w, h));
        assertFalse(OmrScoreInterpreter.pairedMeterOwnsOpeningRest(
                new ScoreRestEvent(0, .04f, 80f / h, 40f / h, 0, 2, 1),
                bars, staffs, labels, gray, gray.clone(), w, h));
        byte[] raw = gray.clone();
        for (int row = 155; row < 196; row++)
            java.util.Arrays.fill(raw, row * w + 69, row * w + 90, (byte) 245);
        assertFalse(OmrScoreInterpreter.pairedSharpMeterInk(labels, gray, raw, w, h, upper, lower, 60));
        assertFalse(OmrScoreInterpreter.matchingSharpBars(labels, gray, raw, w, h, upper, lower, 76));
        java.util.Arrays.fill(labels, (byte) 0);
        assertFalse(OmrScoreInterpreter.pairedSharpMeterInk(labels, gray, gray.clone(), w, h, upper, lower, 60));
    }
}
