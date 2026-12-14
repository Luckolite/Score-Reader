// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class PianoCaptionTest {
    private static final int W = 800, H = 480;

    @Test public void directionsAreLiteralAndDoNotToggleTheDamperPedal() {
        for (String text : List.of("Una corda", "tre corde.", "mezza voce", "poco espress.", "poco espressivo")) {
            var parsed = ExpressiveDirectionText.parse(text);
            assertEquals(1, parsed.size());
            assertEquals(ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION, parsed.get(0).kind());
            assertEquals(text, parsed.get(0).printedText());
        }
        for (String invalid : List.of("puna corda", "una", "corda", "a mezza voce lesson", "poco"))
            assertFalse(ExpressiveDirectionText.pianoCaption(invalid));
    }

    @Test public void requiresInkRulesAndAPitchedAttackOnTheSameSystem() {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        var word = new PlayingTechniqueDetector.Word("mezza voce", .5f, 86f/H, .7f, 110f/H);
        var staff = new PlayingTechniqueDetector.Staff(130, 186, 14, 0, 2);
        var bar = new MeasureRegion(.1f, .9f, .2f, .85f);
        var note = new ScoreNoteEvent(0, .5f, 4, 0, 2, 158f/H, false, 0, 0, 2, 1, 1, 0, 0);
        var score = new ScorePageInterpretation(List.of(bar), List.of(note), 1, List.of(), List.of());
        for (int y = 130; y <= 186; y += 14)
            Arrays.fill(gray, y*W + 50, y*W + 750, (byte) 20);
        assertTrue(ScoreExpressionDetector.apply(score, List.of(word), List.of(staff), gray, W, H)
                .expressiveEvents().isEmpty());
        for (int x = 404; x < 556; x += 12)
            for (int y = 92; y <= 105; y++) Arrays.fill(gray, y*W+x, y*W+x+4, (byte) 25);
        var marks = ScoreExpressionDetector.apply(score, List.of(word, word), List.of(staff), gray, W, H)
                .expressiveEvents();
        assertEquals(1, marks.size());
        assertEquals("staff-text-above", marks.get(0).qualifierText());
        assertTrue(ExpressiveDirectionText.ownsStringCaption(marks.get(0)));
        Arrays.fill(gray, 158*W, 159*W, (byte) 255);
        assertTrue(ScoreExpressionDetector.apply(score, List.of(word), List.of(staff), gray, W, H)
                .expressiveEvents().isEmpty());
    }

    @Test public void strayPrefixNeedsAThinStrokeAcrossBothEdges() {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        var word = new PlayingTechniqueDetector.Word("puna corda", .5f, 100f/H, .75f, 140f/H);
        for (int y = 80; y < 160; y++) {
            int x = 410 - (y - 120) / 2;
            Arrays.fill(gray, y*W+x, y*W+x+3, (byte) 50);
        }
        assertTrue(PrintedExpressionRecognition.crossingInitial(word, gray, W, H));
        Arrays.fill(gray, 140*W, 160*W, (byte) 255);
        assertFalse(PrintedExpressionRecognition.crossingInitial(word, gray, W, H));
    }
}
