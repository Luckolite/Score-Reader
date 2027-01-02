// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class AdjacentMeterSourceTest {
    private static final int WIDTH = 400;
    private static final int HEIGHT = 200;
    private final byte[] raw = new byte[WIDTH * HEIGHT];
    private final byte[] corrected = new byte[raw.length];
    private final byte[] labels = new byte[raw.length];

    private ScorePageInterpretation page(List<ScoreMeterChange> meter) {
        Arrays.fill(raw, (byte) 255);
        Arrays.fill(corrected, (byte) 255);
        corrected[7] = 100;
        var score =
                new ScorePageInterpretation(
                        List.of(new MeasureRegion(.1f, .9f, .1f, .9f)),
                        List.of(new ScoreNoteEvent(0, .6f, 3, 0, 1, .4f, false, 0, 1)),
                        5,
                        List.of(),
                        List.of(),
                        meter);
        return score.withClockContextSource(
                ScoreClockContextCapture.capture(
                        labels, corrected, WIDTH, HEIGHT, score, null, null, null, raw));
    }

    private AdjacentMeterSource.Observation observe(ScorePageInterpretation score, boolean review) {
        return AdjacentMeterSource.observe(
                score,
                labels,
                raw,
                corrected,
                WIDTH,
                HEIGHT,
                review,
                unused -> {
                    throw new AssertionError("Unexpected font search");
                });
    }

    @Test
    public void unmarkedSuccessorRequiresReviewAndAllRasterIdentities() {
        var score = page(List.of());
        assertNull(observe(score, false));
        var result = observe(score, true);
        assertNotNull(result);
        assertNull(result.meter());
        assertEquals(score.clockContextSource().origin(), result.origin());
        for (byte[] frame : List.of(raw, corrected, labels)) {
            frame[0] ^= 1;
            assertNull(observe(score, true));
            frame[0] ^= 1;
        }
    }

    @Test
    public void sameBytesUnderAnotherGeometryAndTruncatedFramesCannotIssueEvidence() {
        var score = page(List.of());
        assertNull(
                AdjacentMeterSource.observe(
                        score, labels, raw, corrected, HEIGHT, WIDTH, true, null));
        assertNull(
                AdjacentMeterSource.observe(
                        score, labels, raw, new byte[0], WIDTH, HEIGHT, true, null));
        assertNull(
                AdjacentMeterSource.observe(
                        score, null, raw, corrected, WIDTH, HEIGHT, true, null));
    }

    @Test
    public void matchingDigitsWithoutWitnessedInkCannotSupplyThePredecessorMeter() {
        var score = page(List.of(new ScoreMeterChange(0, 4, 4)));
        assertNull(
                AdjacentMeterSource.observe(
                        score,
                        labels,
                        raw,
                        corrected,
                        WIDTH,
                        HEIGHT,
                        false,
                        unused -> score.meterChanges()));
    }
}
