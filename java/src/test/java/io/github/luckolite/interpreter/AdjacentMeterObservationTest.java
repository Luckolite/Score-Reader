// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.Test;

/** Same original two-staff Bravura control as Music Sheets' AdjacentJavaMeterReadTest. */
public final class AdjacentMeterObservationTest {
    @Test
    public void twoPrintedSignaturesProduceOneRasterBoundMeter() throws Exception {
        int gap = 7, w = gap * 64, h = gap * 24;
        byte[] paper = new byte[w * h], mask = new byte[paper.length];
        Arrays.fill(paper, (byte) 255);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int rail = 0; rail < 2; rail++) {
            var raster = new RasterMeterReadingsTest.Page(gap);
            raster.digit(4, 0);
            raster.digit(4, 1);
            raster.staff();
            int top = (4 + 10 * rail) * gap;
            for (int dy = -gap; dy < 5 * gap; dy++) {
                int row = (top + dy) * w, source = (raster.first + dy) * raster.w;
                System.arraycopy(raster.gray, source, paper, row, raster.w);
                System.arraycopy(raster.labels, source, mask, row, raster.w);
                if (dy >= 0 && dy % gap == 0) {
                    Arrays.fill(paper, row + raster.w - gap, row + w - gap, (byte) 0);
                    Arrays.fill(
                            mask,
                            row + raster.w - gap,
                            row + w - gap,
                            OmrMeasurePostProcessor.STAFF);
                }
            }
            for (int y = top - 2 * gap; y < top + 6 * gap; y++) {
                Arrays.fill(paper, y * w + 2 * gap, y * w + 3 * gap, (byte) 0);
                Arrays.fill(
                        mask,
                        y * w + 2 * gap,
                        y * w + 3 * gap,
                        OmrMeasurePostProcessor.CLEF_OR_KEY);
            }
            for (int measure = 0; measure < 3; measure++)
                notes.add(
                        new ScoreNoteEvent(
                                measure, .58f, 4, rail, 2, (top + 2f * gap) / h, false, 0, 1));
        }
        var bars =
                List.of(
                        new MeasureRegion(.015f, .40f, 0, 1),
                        new MeasureRegion(.40f, .70f, 0, 1),
                        new MeasureRegion(.70f, .98f, 0, 1));
        var printed = new ScoreMeterChange(0, 4, 4);
        var previous =
                new ScorePageInterpretation(bars, notes, 1, List.of(), List.of(), List.of(printed));
        previous =
                previous.withClockContextSource(
                        ScoreClockContextCapture.capture(
                                mask, paper, w, h, previous, null, null, null));

        var result =
                AdjacentMeterObservation.observe(
                        Map.of("score", previous), mask, paper, paper, w, h);
        assertEquals(List.of(4, 4), result.get("meter"));
        assertEquals(ScoreClockContextCapture.digest(paper), result.get("original"));
        assertEquals(ScoreClockContextCapture.digest(mask), result.get("labels"));
        assertEquals(result.get("original"), result.get("corrected"));
        assertEquals(w, result.get("width"));
        assertEquals(h, result.get("height"));
        mask[0] ^= 1;
        assertTrue(
                AdjacentMeterObservation.observe(
                                Map.of("score", previous), mask, paper, paper, w, h)
                        .isEmpty());
    }

    @Test
    public void onlyFlaggedUnmarkedPagesInviteAnIsolatedRetry() {
        int width = 400, height = 200;
        byte[] labels = new byte[width * height], raw = new byte[labels.length];
        Arrays.fill(raw, (byte) 255);
        var score =
                new ScorePageInterpretation(
                        List.of(new MeasureRegion(.1f, .9f, .1f, .9f)),
                        List.of(new ScoreNoteEvent(0, .6f, 3, 0, 1, .4f, false, 0, 1)),
                        5);
        score =
                score.withClockContextSource(
                        ScoreClockContextCapture.capture(
                                labels, raw, width, height, score, null, null, null));
        assertTrue(
                AdjacentMeterObservation.observe(
                                Map.of("score", score), labels, raw, raw, width, height)
                        .isEmpty());
        var result =
                AdjacentMeterObservation.observe(
                        Map.of("score", score, "timingReviewMeasures", new int[] {0}),
                        labels,
                        raw,
                        raw,
                        width,
                        height);
        assertEquals(true, result.get("unmarked"));
        assertFalse(result.containsKey("meter"));
    }
}
