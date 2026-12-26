// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;
import static io.github.luckolite.interpreter.ScoreExpressiveEvent.Kind.*;

public final class OverlappingTempoEvidenceTest {
    private static List<ScoreExpressiveEvent> recognize(PlayingTechniqueDetector.Word... words) {
        int width = 500, height = 260;
        var bar = new MeasureRegion(.40f, .78f, .35f, .70f);
        var staff = new PlayingTechniqueDetector.Staff(100, 164, 16, 0, 1);
        var rest = new ScoreRestEvent(0, .5f, .49f, .03f, 0, 1, 4);
        var score = new ScorePageInterpretation(List.of(bar), List.of(), 1,
                List.of(), List.of(), List.of(new ScoreMeterChange(0, 3, 4)),
                List.of(rest), List.of(), List.of());
        byte[] ink = new byte[width * height];
        Arrays.fill(ink, (byte) 255);
        for (int y = 100; y <= 164; y += 16)
            Arrays.fill(ink, y * width + 20, y * width + 480, (byte) 0);
        for (int y = 100; y <= 164; y++) ink[y * width + 190] = 0;
        for (int y = 117; y <= 123; y++)
            Arrays.fill(ink, y * width + 282, y * width + 307, (byte) 0);
        return ScoreExpressionDetector.apply(score, List.of(words), List.of(staff), ink, width, height)
                .expressiveEvents();
    }

    private static PlayingTechniqueDetector.Word word(String text, float left, float top, float right) {
        return new PlayingTechniqueDetector.Word(text, left, top, right, top + .09f);
    }

    @Test
    public void largerReadingWithExplicitNegationSuppressesTheSameCroppedAction() {
        assertNegated("rall.", "senza rall.", RALLENTANDO);
        assertNegated("rit.", "non molto rit.", RITARDANDO);
        assertNegated("accel.", "without accel.", ACCELERANDO);
        var crop = word("riten.", .388f, .66f, .54f);
        var parent = word("no riten.", .305f, .658f, .546f);
        assertTrue(PrintedTempoExpressionEvidence.contextualTempoCrop(crop, List.of(parent), 500, 260));
    }

    private static void assertNegated(String crop, String phrase, ScoreExpressiveEvent.Kind kind) {
        var shortReading = word(crop, .388f, .66f, .54f);
        var fullReading = word(phrase, .305f, .658f, .546f);
        assertTrue(crop, recognize(shortReading).stream().anyMatch(e -> e.kind() == kind));
        assertFalse(phrase, recognize(shortReading, fullReading).stream().anyMatch(e -> e.kind() == kind));
        assertFalse(phrase, recognize(fullReading, shortReading).stream().anyMatch(e -> e.kind() == kind));
    }

    @Test
    public void unrelatedWordsAndNeighboringLinesCannotVetoTheAction() {
        var crop = word("rall.", .388f, .66f, .54f);
        for (var contrary : List.of(
                word("senza rall.", .305f, .54f, .546f),
                word("non rit.", .305f, .658f, .546f),
                word("senza rall.", .09f, .658f, .33f),
                word("senza ped. rall.", .305f, .658f, .546f),
                word("senza rall. poi rall.", .305f, .658f, .546f))) {
            assertTrue(contrary.text(), recognize(crop, contrary).stream().anyMatch(e -> e.kind() == RALLENTANDO));
        }
    }

    @Test
    public void sameActionFromQualifiedReadingDoesNotEmitTwoActions() {
        var unqualified = word("rall.", .388f, .66f, .54f);
        var qualified = word("poco rall.", .383f, .658f, .546f);
        var events = recognize(unqualified, qualified).stream().filter(e -> e.kind() == RALLENTANDO).toList();
        assertEquals(1, events.size());
        assertEquals(ScoreExpressiveEvent.Strength.POCO, events.get(0).strength());
        assertEquals(events, recognize(qualified, unqualified).stream()
                .filter(e -> e.kind() == RALLENTANDO).toList());
    }
}
