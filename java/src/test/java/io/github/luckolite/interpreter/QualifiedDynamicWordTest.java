// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class QualifiedDynamicWordTest {
    private static PlayingTechniqueDetector.Word word(String text) {
        return new PlayingTechniqueDetector.Word(text, .25f, .5f, .5f, .75f);
    }

    @Test public void preservesQualifiedLabelsAndTheirPrintedBounds() {
        byte[] gray = new byte[80 * 60];
        for (String token : List.of("cresc.", "cresc.un", "cresc.un poco"))
            assertEquals(List.of(word("cresc.un poco")),
                    ScoreDynamicsDetector.ocrWords("cresc.un poco", word(token), gray, 80, 60));
        assertEquals(List.of(word("dim. un poco")), ScoreDynamicsDetector.ocrWords(
                "mf dim. un poco", word("dim."), gray, 80, 60));
        assertEquals(List.of(word("mf")), ScoreDynamicsDetector.ocrWords(
                "mf dim. un poco", word("mf"), gray, 80, 60));
        Arrays.fill(gray, (byte) 255);
        assertTrue(ScoreDynamicsDetector.ocrWords("cresc.un poco",
                word("cresc.un"), gray, 80, 60).isEmpty());
    }

    @Test public void acceptsOnlyCompleteMusicalDirections() {
        for (String value : List.of("cresc.un poco", "Cresc. un poco", "crescendo un poco."))
            assertEquals(1, ScoreDynamicsDetector.textDirection(value));
        for (String value : List.of("dim un poco", "dimin.un poco", "decresc. un poco", "dim.poco a poco"))
            assertEquals(-1, ScoreDynamicsDetector.textDirection(value));
        for (String text : List.of("dimun poco", "un poco", "cresc.un", "mf dim. un poco",
                "cresc.un poco later", "the crescendo un poco", "dim. un poco louder"))
            assertEquals(0, ScoreDynamicsDetector.textDirection(text));
    }

    @Test public void preservesPrintedQualifierThroughAssembly() {
        var change = new ScoreDynamicChange(0, .2f, 0, 1, 1, 1f, 0, 1, false);
        var event = ScoreDynamicContinuation.evidence(change, "cresc.un poco", .25f);
        assertEquals("cresc.un poco",
                ScoreDynamicContinuation.lexicalCaption(change, List.of(event)).orElseThrow());
    }
}
