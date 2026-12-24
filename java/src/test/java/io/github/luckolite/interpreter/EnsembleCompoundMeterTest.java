// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class EnsembleCompoundMeterTest {
    private static final int W = 400, H = 480;
    private final byte[] image = new byte[W * H];

    private void rect(int left, int right, int top, int bottom) {
        for (int y = top; y <= bottom; y++)
            Arrays.fill(image, y * W + left, y * W + right + 1, (byte) 0);
    }

    @Test public void bothDenominatorCountersAndNumeratorStrokesAreNecessary() {
        Arrays.fill(image, (byte) 255);
        var crop = new MeterChangeDetector.Crop(74, 36, 126, 124, 40, 20f);
        rect(83, 89, 44, 77);
        rect(99, 122, 43, 47);
        rect(99, 104, 47, 55);
        rect(116, 122, 47, 58);
        for (int y = 58; y <= 75; y++) rect(116 - y + 58, 122 - y + 58, y, y);
        rect(99, 122, 75, 78);
        rect(89, 93, 82, 118);
        rect(106, 111, 82, 118);
        for (int y : new int[] {82, 98, 115}) rect(89, 111, y, y + 3);
        assertTrue(MeterChangeDetector.printedTwelveEight(image, W, H, crop));
        rect(89, 111, 86, 97);
        assertFalse(MeterChangeDetector.printedTwelveEight(image, W, H, crop));
    }

    @Test public void subdividedDupletRequiresIndependentPartsAndAPrintedTwo() {
        Arrays.fill(image, (byte) 255);
        var voices = new ArrayList<ScoreNoteEvent>();
        for (int row = 0; row < 3; row++) for (int i = 0; i < 4; i++)
            voices.add(new ScoreNoteEvent(0, .20f + .15f * i, 4, row, 3, (130f + 150 * row) / H,
                    false, i == 0 ? 1 : 0, Math.min(i, 2), ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                    i == 0 ? 1f : 0f).withStemDirection(1));
        var bars = List.of(new MeasureRegion(0, 1, 0, 1));
        var meter = List.of(new ScoreMeterChange(0, 6, 8));
        assertEquals(voices, BracketedDuplets.subdivided(voices, bars, meter, image, W, H));
        rect(193, 207, 54, 57);
        rect(204, 207, 57, 63);
        for (int y = 63; y <= 73; y++) rect(267 - y, 270 - y, y, y);
        rect(192, 208, 72, 75);
        var result = BracketedDuplets.subdivided(voices, bars, meter, image, W, H);
        for (int i = 0; i < result.size(); i++)
            assertEquals(new double[] {1.5, .75, .375, .375}[i % 4],
                    ScoreNoteTiming.writtenDurationBeats(result.get(i)), 0);
        var incomplete = voices.subList(0, 11);
        assertEquals(incomplete, BracketedDuplets.subdivided(incomplete, bars, meter, image, W, H));
        assertEquals(voices, BracketedDuplets.subdivided(voices, bars,
                List.of(new ScoreMeterChange(0, 4, 4)), image, W, H));
    }
}
