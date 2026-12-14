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

    @Test
    public void mixedBaselineDoesNotTurnDynamicsIntoSyllables() {
        var notes =
                List.of(
                        note(10, .12f),
                        note(11, .22f),
                        note(12, .32f),
                        note(13, .42f),
                        note(14, .52f));
        var markings =
                List.of(
                        word("f", .12f, .32f),
                        word("mf", .22f, .32f),
                        word("cresc.", .32f, .32f),
                        word("poco", .42f, .32f),
                        word("a", .52f, .32f),
                        word("poco", .62f, .32f));
        assertTrue(align(markings, notes).isEmpty());
        var words =
                List.of(
                        word("mf", .12f, .32f),
                        word("My", .22f, .32f),
                        word("voice", .32f, .32f),
                        word("cresc.", .42f, .32f),
                        word("rallentando", .52f, .32f));
        var lyrics = List.of(new Match(11, 1, "My"), new Match(12, 1, "voice"));
        assertEquals(lyrics, align(words, notes));
        assertEquals(
                lyrics,
                PrintedLyrics.repair(
                        List.of(
                                new Match(10, 1, "mf"),
                                lyrics.get(0),
                                lyrics.get(1),
                                new Match(13, 1, "cresc"),
                                new Match(14, 1, "")),
                        notes));
    }

    private static List<Anchor> wideRun() {
        return List.of(
                note(50, .15f),
                new Anchor(51, 0, .25f, .275f, .30f, .01f),
                note(52, .29f),
                new Anchor(53, 0, .36f, .285f, .30f, .01f),
                note(54, .51f));
    }

    @Test
    public void stepwiseRunBridgesWideEngravingOnNewAndCachedPages() {
        var notes = wideRun();
        var start = new Match(50, 1, "High");
        var end = new Match(54, 1, "up");
        var expected =
                List.of(
                        start,
                        new Match(51, 1, ""),
                        new Match(52, 1, ""),
                        new Match(53, 1, ""),
                        end);
        assertEquals(
                expected, align(List.of(word("High", .15f, .32f), word("up", .51f, .32f)), notes));
        assertEquals(expected, PrintedLyrics.repair(List.of(start, end), notes));
        assertEquals(expected, PrintedLyrics.repair(expected, notes));
        assertEquals(
                expected, PrintedLyrics.repair(List.of(start, new Match(51, 1, "p"), end), notes));
    }

    @Test
    public void repairPreservesManualEntriesAndSeparatesVerses() {
        var edited =
                List.of(
                        new Match(50, 1, "Light"),
                        new Match(50, 2, "Glow"),
                        new Match(52, 1, "of"),
                        new Match(53, 2, "fine"),
                        new Match(54, 1, "dawn"));
        var expected =
                List.of(
                        edited.get(0),
                        edited.get(1),
                        new Match(51, 2, ""),
                        edited.get(2),
                        new Match(52, 2, ""),
                        edited.get(3),
                        edited.get(4));
        assertEquals(expected, PrintedLyrics.repair(edited, wideRun()));
        var still =
                List.of(
                        note(50, .15f),
                        note(51, .25f),
                        note(52, .29f),
                        note(53, .36f),
                        note(54, .51f));
        var sparse = List.of(edited.get(0), edited.get(4));
        assertEquals(sparse, PrintedLyrics.repair(sparse, still));
        var far = new java.util.ArrayList<>(wideRun());
        far.set(4, note(54, .8f));
        assertEquals(sparse, PrintedLyrics.repair(sparse, far));
        far.set(4, new Anchor(54, 1, .51f, .28f, .30f, .01f));
        assertEquals(sparse, PrintedLyrics.repair(sparse, far));
    }

    @Test
    public void tightlyPackedLeapingPickupDoesNotExtendTheLastVowel() {
        var notes =
                List.of(
                        note(0, .2f),
                        note(1, .25f),
                        note(2, .27f),
                        new Anchor(3, 0, .28f, .26f, .30f, .01f));
        var a = new Match(0, 1, "Fly");
        var b = new Match(3, 1, "free");
        assertEquals(
                List.of(a, b),
                PrintedLyrics.repair(
                        List.of(a, new Match(1, 1, ""), new Match(2, 1, ""), b), notes));
        assertEquals(
                List.of(a, b),
                align(List.of(word("Fly", .2f, .32f), word("free", .28f, .32f)), notes));
        var tied =
                List.of(note(0, .2f), new Anchor(1, 0, .27f, .28f, .30f, .01f, true), notes.get(3));
        var original = List.of(a, new Match(1, 1, ""), b);
        assertEquals(original, PrintedLyrics.repair(original, tied));
    }
}
