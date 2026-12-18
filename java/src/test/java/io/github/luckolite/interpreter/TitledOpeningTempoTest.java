// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class TitledOpeningTempoTest {
    @Test
    public void aSlopedOpeningAcceptsThePrintedSoloPartCaption() {
        var title = new PlayingTechniqueDetector.Word("Suite for Strings", .24f, .11f, .76f, .14f);
        var part = new PlayingTechniqueDetector.Word("Solo Violin", .10f, .16f, .25f, .18f);
        byte[] gray = new byte[1000 * 1000];
        Arrays.fill(gray, (byte) 255);
        for (var box : List.of(title, part)) {
            for (int y = (int) (box.top() * 1000); y < box.bottom() * 1000; y += 3) {
                Arrays.fill(gray, y * 1000 + (int) (box.left() * 1000),
                        y * 1000 + (int) (box.right() * 1000), (byte) 0);
            }
        }
        var first = new MeasureRegion(.16f, .28f, .22f, .27f);
        var sloped = new MeasureRegion(.29f, .91f, .214f, .264f);
        var meter = List.of(new ScoreMeterChange(0, 4, 4));
        assertEquals(1, TitledOpeningSourcePolicy.firstMeasureAfterTitledOpening(
                0, List.of(title, part), gray, 1000, 1000, List.of(first, sloped), meter));
        var separateStaff = new MeasureRegion(.29f, .91f, .195f, .21f);
        assertEquals(0, TitledOpeningSourcePolicy.firstMeasureAfterTitledOpening(
                0, List.of(title, part), gray, 1000, 1000, List.of(first, separateStaff), meter));
        assertEquals(0, TitledOpeningSourcePolicy.firstMeasureAfterTitledOpening(
                0, List.of(part), gray, 1000, 1000, List.of(first, sloped), meter));
        assertEquals(25, TitledOpeningSourcePolicy.firstMeasureAfterTitledOpening(
                25, List.of(title, part), gray, 1000, 1000, List.of(first, sloped), meter));
    }

    @Test
    public void titlePatternAcceptsAnApostropheAndRejectsStrayCurrencyMarks() {
        assertEquals(true, "L\u2019Oiseau".matches(TitledOpeningSourcePolicy.TITLE_PATTERN));
        assertEquals(false, "L\u20acOiseau".matches(TitledOpeningSourcePolicy.TITLE_PATTERN));
    }

    @Test
    public void andanteHasAnAbsolutePreviewPolicyValue() {
        var printed = ExpressiveDirectionText.sectionalTempoCaption("Andante");
        assertEquals(ScoreExpressiveEvent.Kind.TEMPO_MARKING, printed.kind());
        assertEquals("andante", printed.qualifierText());
        assertEquals(84, ScoreExpressivePerformance.Policy.preview().markedTempo(printed.qualifierText()), 0);
    }
}
