// Copyright 2027 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.List;
import java.util.Set;
import org.junit.Test;

/** Identical original strings in test_pdf_text_grammar.py and the API 35 adapter test. */
public final class PdfTextSourceTest {
    @Test
    public void dottedDurationsRespectBoundaries() {
        String text = "Queen Energy Song Whole Half Theme Q... Q. E.. S W H T ♩ = 88 𝅘𝅥𝅮 = 117";
        var tokens = TabTextSource.tokens(text);
        assertTrue(
                tokens.containsAll(
                        List.of("Q.", "E..", "S", "W", "H", "T", "♩", "=", "88", "𝅘𝅥𝅮", "117")));
        assertFalse(tokens.contains("Q"));
        assertFalse(tokens.contains("E"));
        assertTrue(TabTextSource.tokens("überQ e eH ΘW T\u0301").isEmpty());
    }

    @Test
    public void joinedWordsAreLocatedBeforeUnicodeNormalization() {
        String text =
                "𝅘𝅥 mfmp mpArco solo pizz. ff D‹ F#m7/C#\r\nViolin II\r\n  Freely ♩ = 60\r\nexample coffeepot";
        var words = PdfTextSource.candidates(text);
        assertEquals(
                Set.of("mf", "mp", "Arco", "solo", "pizz.", "ff", "D‹", "F#m7/C#", "Freely ♩ = 60"),
                words.directions().keySet());
        assertEquals(
                Set.of(text.indexOf("mp"), text.indexOf("mpArco")), words.directions().get("mp"));
        assertEquals(Set.of("Violin II"), words.staff().keySet());
        assertEquals("Dm", PdfTextSource.label("D‹"));
        words.directions()
                .forEach(
                        (literal, positions) -> {
                            for (int start : positions) assertTrue(text.startsWith(literal, start));
                        });
    }
}
