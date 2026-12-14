// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.PrintedLyrics.align;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import io.github.luckolite.interpreter.PrintedLyrics.Anchor;
import io.github.luckolite.interpreter.PrintedLyrics.Match;
import io.github.luckolite.interpreter.PrintedLyrics.Word;
import java.util.List;
import java.util.Set;
import org.junit.Test;

public final class PrintedLyricsTest {
    private static Word word(String text, float x, float y) {
        return new Word(text, x - .015f, y, x + .015f, y + .012f);
    }

    private static Anchor note(int index, float x) {
        return new Anchor(index, 0, x, .28f, .30f, .01f);
    }

    @Test
    public void anchorsRespectPageOffsetAndTies() {
        var notes =
                List.of(
                        new ScoreNoteEvent(0, .25f, 2, 0, 1, .29f, false),
                        new ScoreNoteEvent(0, .75f, 4, 0, 1, .28f, true));
        var a = PrintedLyrics.anchors(List.of(new MeasureRegion(.1f, .9f, .25f, .35f)), notes, 9);
        assertEquals(9, a.get(0).index());
        assertEquals(.30f, a.get(0).x(), .0001f);
        assertEquals(.70f, a.get(1).x(), .0001f);
        assertEquals(.30f, a.get(1).staffBottom(), .0001f);
        assertEquals(.01f, a.get(1).spacing(), .0001f);
        assertTrue(a.get(1).tied());
    }

    @Test
    public void normalizeAndUseGlyphBoxesToSplitFusedText() {
        var box = new OcrText.Box(180, 620, 270, 644);
        var glyphs = new java.util.ArrayList<OcrText.Symbol>();
        for (int i = 0; i < 6; i++) {
            glyphs.add(
                    new OcrText.Symbol(
                            "redsky".substring(i, i + 1),
                            new OcrText.Box(180 + i * 15, 620, 195 + i * 15, 644)));
        }
        var line =
                new OcrText.Line(
                        "redsky",
                        box,
                        List.of(
                                new OcrText.Element("redsky", box, glyphs),
                                new OcrText.Element("noise", null, List.of())));
        var text = new OcrText("redsky", List.of(new OcrText.Block("redsky", box, List.of(line))));
        var words = PrintedLyrics.fromOcr(text, 1000, 2000);
        assertEquals(1, words.size());
        assertEquals(.31f, words.get(0).top(), .00001f);
        assertEquals(.225f, words.get(0).symbols().get(2).right(), .00001f);
        assertEquals(
                List.of(new Match(4, 1, "red"), new Match(5, 1, "sky")),
                align(
                        words,
                        List.of(note(4, .2025f), note(5, .2475f)),
                        Set.of("red", "sky")::contains));
        assertTrue(PrintedLyrics.fromOcr(text, 0, 2000).isEmpty());
    }

    @Test
    public void numberedAndRepeatedVersesRetainDistinctNoteIndices() {
        var words =
                List.of(
                        word("2", .1f, .32f),
                        word("3.", .1f, .34f),
                        word("Fly", .2f, .32f),
                        word("fly!", .3f, .32f),
                        word("We", .2f, .34f),
                        word("fly.", .3f, .34f));
        var notes = List.of(note(5, .3f), note(1, .2f), new Anchor(2, 1, .2f, .39f, .40f, .01f));
        assertEquals(
                List.of(
                        new Match(1, 1, "Fly"),
                        new Match(1, 3, "We"),
                        new Match(5, 1, "fly"),
                        new Match(5, 3, "fly")),
                align(words, notes));
    }

    @Test
    public void joinFragmentsAndContinueOnTheTopVoice() {
        var words =
                List.of(
                        word("Sun", .20f, .32f),
                        word("-", .23f, .32f),
                        word("ny", .27f, .32f),
                        word("days", .36f, .32f),
                        new Word("_", .38f, .326f, .43f, .329f));
        var notes =
                List.of(
                        note(0, .2f),
                        new Anchor(1, 0, .2f, .25f, .30f, .01f),
                        note(2, .27f),
                        note(3, .30f),
                        note(4, .36f),
                        note(5, .41f),
                        note(6, .60f));
        assertEquals(
                List.of(
                        new Match(1, 1, "Sun-"),
                        new Match(2, 1, "ny"),
                        new Match(3, 1, ""),
                        new Match(4, 1, "days"),
                        new Match(5, 1, "")),
                align(words, notes));
    }

    @Test
    public void tiedEndingDoesNotCarryIntoInstrumentalGap() {
        var notes =
                List.of(
                        note(0, .2f),
                        new Anchor(1, 0, .28f, .28f, .30f, .01f, true),
                        note(2, .55f),
                        note(3, .8f));
        assertEquals(
                List.of(new Match(0, 1, "stay"), new Match(1, 1, ""), new Match(3, 1, "here")),
                align(List.of(word("stay", .2f, .32f), word("here", .8f, .32f)), notes));
    }

    @Test
    public void rejectDirectionsAndChords() {
        var notes = List.of(note(0, .2f), note(1, .3f));
        for (var pair :
                List.of(
                        List.of("con", "brio"),
                        List.of("Dm", "G7"),
                        List.of("mf", "cresc."),
                        List.of("D.S.", "al Fine"))) {
            assertTrue(
                    pair.toString(),
                    align(
                                    List.of(
                                            word(pair.get(0), .2f, .32f),
                                            word(pair.get(1), .3f, .32f)),
                                    notes)
                            .isEmpty());
        }
        assertTrue(
                align(List.of(word("Heading", .2f, .18f), word("label", .75f, .32f)), notes)
                        .isEmpty());
    }

    @Test
    public void sameStaffOnNextSystemResetsVerse() {
        var notes = List.of(note(0, .2f), new Anchor(1, 0, .2f, .56f, .60f, .01f));
        var words =
                List.of(word("Sing", .2f, .32f), word("Dance", .2f, .34f), word("Sing", .2f, .62f));
        assertEquals(
                List.of(new Match(0, 1, "Sing"), new Match(0, 2, "Dance"), new Match(1, 1, "Sing")),
                align(words, notes));
    }
}
