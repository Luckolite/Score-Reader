// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
import static io.github.luckolite.interpreter.ScorePlaybackDirection.Kind.*;

public final class CodaInstructionSymbolTest {
    private List<ScorePlaybackDirection> detect(String text, float x, float top, float bottom) {
        return ScoreNavigationDetector.detect(
                List.of(new PlayingTechniqueDetector.Word(text, .55f, .18f, .65f, .22f)),
                List.of(new ScoreNavigationDetector.Glyph(CODA, x, top, bottom)),
                List.of(new PlayingTechniqueDetector.Staff(100, 140, 10, 0, 1)),
                List.of(
                        new MeasureRegion(.1f, .5f, .2f, .4f),
                        new MeasureRegion(.51f, .9f, .2f, .4f)),
                1000,
                400);
    }

    @Test
    public void followingCodaGlyphCompletesOutgoingInstruction() {
        for (String text : List.of("To Coda", "D.S. al Coda", "D.C. al Coda")) {
            var marks = detect(text, .663f, .18f, .22f);
            assertEquals(1, marks.size());
            assertTrue(marks.get(0).kind().outgoing());
        }
    }

    @Test
    public void precedingIndependentDestinationSurvives() {
        assertEquals(2, detect("To Coda", .52f, .18f, .22f).size());
    }

    @Test
    public void separateLineDestinationSurvives() {
        assertEquals(2, detect("To Coda", .663f, .09f, .13f).size());
    }

    @Test
    public void separatedDestinationSurvives() {
        assertEquals(2, detect("To Coda", .8f, .18f, .22f).size());
    }

    @Test
    public void abbreviatedBelowSystemJumpRequiresAnOpticalSuffixAndReachableCoda() {
        var words = List.of(
                new PlayingTechniqueDetector.Word("D.S.al", .66f, .49f, .846f, .53f),
                new PlayingTechniqueDetector.Word("Coda", .11f, .64f, .20f, .68f));
        var staffs = List.of(
                new PlayingTechniqueDetector.Staff(100, 140, 10, 0, 1),
                new PlayingTechniqueDetector.Staff(250, 290, 10, 0, 1),
                new PlayingTechniqueDetector.Staff(380, 420, 10, 0, 1));
        var bars = List.of(
                new MeasureRegion(.10f, .23f, .14f, .25f),
                new MeasureRegion(.25f, .47f, .14f, .25f),
                new MeasureRegion(.49f, .80f, .14f, .25f),
                new MeasureRegion(.25f, .48f, .39f, .51f),
                new MeasureRegion(.50f, .80f, .39f, .51f),
                new MeasureRegion(.27f, .57f, .60f, .73f));
        var signs = List.of(
                new ScoreNavigationDetector.Glyph(SEGNO, .24f, .12f, .153f),
                new ScoreNavigationDetector.Glyph(CODA, .48f, .125f, .156f),
                new ScoreNavigationDetector.Glyph(CODA, .81f, .50f, .53f),
                new ScoreNavigationDetector.Glyph(CODA, .25f, .60f, .622f));
        var marks = ScoreNavigationDetector.detect(words, signs, staffs, bars, 1000, 600);
        assertEquals(List.of(new ScorePlaybackDirection(1, SEGNO),
                new ScorePlaybackDirection(2, TO_CODA),
                new ScorePlaybackDirection(5, DAL_SEGNO_AL_CODA),
                new ScorePlaybackDirection(5, CODA)), marks);
        for (int omitted = 0; omitted < signs.size(); omitted++) {
            var partial = new ArrayList<>(signs);
            partial.remove(omitted);
            assertFalse(ScoreNavigationDetector.detect(words, partial, staffs, bars, 1000, 600)
                    .stream().anyMatch(mark -> mark.kind() == DAL_SEGNO_AL_CODA));
        }
        assertFalse(ScoreNavigationDetector.detect(words.subList(0, 1), signs, staffs, bars, 1000, 600)
                .stream().anyMatch(mark -> mark.kind() == DAL_SEGNO_AL_CODA));
        var withClosingSign = new ArrayList<>(signs);
        withClosingSign.add(new ScoreNavigationDetector.Glyph(SEGNO, .798f, .36f, .401f));
        var linked = ScoreNavigationDetector.detect(words, withClosingSign, staffs, bars, 1000, 600);
        var outgoing = linked.stream().filter(mark -> mark.kind() == DAL_SEGNO_AL_CODA).findFirst().orElseThrow();
        var target = linked.stream().filter(mark -> mark.kind() == SEGNO && mark.measureBoundary() == 1)
                .findFirst().orElseThrow();
        assertFalse(target.details().eventId().isEmpty());
        assertEquals(target.details().eventId(), outgoing.details().targetId());
        assertTrue(linked.stream().anyMatch(mark -> mark.kind() == SEGNO && mark.measureBoundary() == 4));
        assertTrue(linked.stream().anyMatch(mark -> mark.kind() == TO_CODA && mark.measureBoundary() == 2));

        withClosingSign.set(signs.size(), new ScoreNavigationDetector.Glyph(SEGNO, .66f, .36f, .401f));
        assertFalse(ScoreNavigationDetector.detect(words, withClosingSign, staffs, bars, 1000, 600)
                .stream().anyMatch(mark -> mark.kind() == DAL_SEGNO_AL_CODA));
    }

    @Test
    public void completeCodaAtStaffRailRequiresBothRasterPlanes() {
        int width = 400, height = 220, left = 170, top = 50, size = 37;
        int center = left + size / 2, staffTop = 94;
        byte[] prepared = new byte[width * height];
        Arrays.fill(prepared, (byte) 255);
        byte[] ink = CodaGlyphInkTest.draw(size, "coda");
        for (int y = 0; y < size; y++)
            System.arraycopy(ink, y * size, prepared, (top + y) * width + left, size);
        for (int y = top + size; y <= staffTop + 10; y++) prepared[y * width + center] = 0;
        Arrays.fill(prepared, staffTop * width + 30, staffTop * width + width - 30, (byte) 0);
        var staves = List.of(new PlayingTechniqueDetector.Staff(staffTop, 134, 10, 0, 1));
        var paired = NavigationCodaGlyphs.detect(prepared, prepared.clone(), width, height, staves);
        assertEquals(1, paired.size());
        assertEquals(center, paired.get(0).centerX() * width, 1);
        assertTrue(NavigationCodaGlyphs.detect(prepared, width, height, staves).isEmpty());

        byte[] original = prepared.clone();
        for (int y = top; y <= top + size; y++)
            Arrays.fill(original, y * width + left, y * width + left + size, (byte) 255);
        assertTrue(NavigationCodaGlyphs.detect(prepared, original, width, height, staves).isEmpty());
    }

    @Test
    public void inlineSignRequiresFourCountersOnBothExposures() {
        int w = 400, h = 110, size = 37;
        var word = new PlayingTechniqueDetector.Word("D.S. al", .25f, .2f, .65f, .7f);
        byte[] clean = null;
        for (var shape : List.of("coda", "window", "theta", "broken", "circle", "plus")) {
            byte[] page = new byte[w * h];
            Arrays.fill(page, (byte) 255);
            byte[] glyph = CodaGlyphInkTest.draw(size, shape);
            for (int i = 0; i < size; i++)
                System.arraycopy(glyph, i * size, page, (i + 30) * w + 217, size);
            if (clean == null) {
                clean = page;
                assertNotNull(NavigationCodaGlyphs.suffix(clean, clean.clone(), w, h, word));
                assertNull(NavigationCodaGlyphs.suffix(clean, clean, w, h, word));
            } else {
                assertNull(shape, NavigationCodaGlyphs.suffix(page, clean, w, h, word));
                assertNull(shape, NavigationCodaGlyphs.suffix(clean, page, w, h, word));
            }
        }
    }

    @Test
    public void staffHeightBarlineAndCaptionDoNotCreateExtraDestinations() {
        var staffs = List.of(new PlayingTechniqueDetector.Staff(100, 140, 10, 0, 1),
                new PlayingTechniqueDetector.Staff(190, 230, 10, 0, 1));
        var bars = List.of(new MeasureRegion(.30f, .59f, .2f, .4f),
                new MeasureRegion(.61f, .9f, .2f, .4f),
                new MeasureRegion(.2f, .9f, .45f, .6f));
        var words = List.of(new PlayingTechniqueDetector.Word("Coda", .13f, .27f, .21f, .33f));
        var sign = new ScoreNavigationDetector.Glyph(CODA, .29f, .17f, .23f);
        var bar = new ScoreNavigationDetector.Glyph(CODA, .60f, .25f, .35f);
        assertEquals(List.of(new ScorePlaybackDirection(0, CODA)),
                ScoreNavigationDetector.detect(words, List.of(sign, bar), staffs, bars, 1000, 400));
        assertTrue(ScoreNavigationDetector.detect(List.of(), List.of(bar), staffs, bars, 1000, 400).isEmpty());
        assertEquals(List.of(new ScorePlaybackDirection(2, CODA)),
                ScoreNavigationDetector.detect(words, List.of(), staffs, bars, 1000, 400));
    }
}
