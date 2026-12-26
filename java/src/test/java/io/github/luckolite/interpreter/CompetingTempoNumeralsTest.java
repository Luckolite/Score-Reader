// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class CompetingTempoNumeralsTest {
    private static List<MeasureRegion> measures() {
        return List.of(new MeasureRegion(.04f, .96f, 100f / 260, .9f));
    }

    private static MeasureNumberReconciler.NumberToken numeral(int value, int dx, int dy) {
        return new MeasureNumberReconciler.NumberToken(
                value, (164 + dx) / 500f, (60 + dy) / 260f, (178 + dx) / 500f, (90 + dy) / 260f);
    }

    private static List<ScoreTempoChange> detect(TempoUnitNoteTest.Page page,
            MeasureNumberReconciler.NumberToken... readings) {
        return TempoChangeDetector.detect(List.of(readings), page.gray, page.w, page.h, measures());
    }

    @Test
    public void contradictoryNumeralsOnOnePrintedEquationDoNotChangePlayback() {
        var page = new TempoUnitNoteTest.Page();
        var correct = numeral(96, 0, 0);
        assertEquals(1, detect(page, correct).size());
        for (int shift = -1; shift <= 1; shift++) {
            var other = numeral(86, shift, 1);
            assertEquals(1, detect(page, other).size());
            assertTrue(detect(page, correct, other).isEmpty());
            assertTrue(detect(page, other, correct).isEmpty());
        }
    }

    @Test
    public void wordAwareFallbackDoesNotResurrectADisputedRate() {
        var page = new TempoUnitNoteTest.Page();
        var first = numeral(96, 0, 0);
        var second = numeral(86, 0, 0);
        var words = List.of(
                new PlayingTechniqueDetector.Word("=96", .25f, .23f, .36f, .35f),
                new PlayingTechniqueDetector.Word("=86", .25f, .23f, .36f, .35f));
        assertTrue(TempoChangeDetector.detectWithWords(List.of(first, second), words,
                page.gray, page.w, page.h, measures()).isEmpty());
    }

    @Test
    public void agreeingCropsStillProduceOneEquation() {
        var page = new TempoUnitNoteTest.Page();
        assertEquals(detect(page, numeral(96, 0, 0)),
                detect(page, numeral(96, 0, 0), numeral(96, 1, 1)));
    }

    @Test
    public void distinctPrintedEquationsKeepTheirIndependentRates() {
        var page = new TempoUnitNoteTest.Page();
        for (int y = 40; y < 96; y++)
            System.arraycopy(page.gray, y * page.w + 95, page.gray, y * page.w + 295, 90);
        assertEquals(2, detect(page, numeral(96, 0, 0), numeral(120, 200, 0)).size());
    }
}
