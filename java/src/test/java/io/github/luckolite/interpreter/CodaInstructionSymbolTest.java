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

    private static void sharedSign(byte[] ink, int x, String shape) {
        int size = 31, y = 86;
        byte[] sign = CodaGlyphInkTest.draw(size, shape);
        for (int i = 0; i < size; i++)
            System.arraycopy(sign, i * size, ink, (y + i) * 1000 + x - 15, size);
        for (int i = y + size; i <= 160; i++) ink[i * 1000 + x] = 0;
    }

    @Test
    public void usesPairedLocalRailsOnlyForAnOtherwiseCompleteReturn() {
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
                new MeasureRegion(.49f, .63f, .14f, .25f),
                new MeasureRegion(.65f, .80f, .14f, .25f),
                new MeasureRegion(.25f, .48f, .39f, .51f),
                new MeasureRegion(.50f, .80f, .39f, .51f),
                new MeasureRegion(.27f, .57f, .60f, .73f));
        var signs = List.of(
                new ScoreNavigationDetector.Glyph(SEGNO, .24f, .12f, .153f),
                new ScoreNavigationDetector.Glyph(CODA, .81f, .50f, .53f),
                new ScoreNavigationDetector.Glyph(CODA, .25f, .60f, .622f));
        byte[] rules = new byte[600000];
        Arrays.fill(rules, (byte) 255);
        for (int y = 120; y <= 160; y += 10)
            Arrays.fill(rules, y * 1000 + 350, y * 1000 + 750, (byte) 0);
        byte[] image = rules.clone();
        sharedSign(image, 480, "coda");
        var found = ScoreNavigationDetector.detect(words, signs, staffs, bars, 1000, 600, image, image.clone());
        assertEquals(List.of(new ScorePlaybackDirection(1, SEGNO),
                new ScorePlaybackDirection(2, TO_CODA),
                new ScorePlaybackDirection(6, DAL_SEGNO_AL_CODA),
                new ScorePlaybackDirection(6, CODA)), found);
        assertFalse(ScoreNavigationDetector.detect(words.subList(1, 2), signs, staffs, bars, 1000, 600, image, image.clone())
                .stream().anyMatch(d -> d.kind() == TO_CODA));
        for (String shape : List.of("circle", "broken", "window", "plus")) {
            byte[] other = rules.clone();
            sharedSign(other, 480, shape);
            assertEquals(-1, NavigationCodaGlyphs.barlineTrigger(image, other, 1000, 600, staffs, bars, 1, 6));
            assertEquals(-1, NavigationCodaGlyphs.barlineTrigger(other, image, 1000, 600, staffs, bars, 1, 6));
        }
        assertEquals(-1, NavigationCodaGlyphs.barlineTrigger(image, image, 1000, 600, staffs, bars, 1, 6));
        assertEquals(-1, NavigationCodaGlyphs.barlineTrigger(image, image.clone(), 1000, 600, staffs, bars, 2, 6));
        sharedSign(image, 640, "coda");
        assertEquals(-1, NavigationCodaGlyphs.barlineTrigger(image, image.clone(), 1000, 600, staffs, bars, 1, 6));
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

    @Test
    public void captionFollowsMeasuredRulesAndSignDespiteTiltedPageEstimate() {
        int w = 640, h = 400, size = 31;
        byte[] page = new byte[w * h];
        Arrays.fill(page, (byte) 255);
        byte[] symbol = CodaGlyphInkTest.draw(size, "coda");
        for (int i = 0; i < size; i++)
            System.arraycopy(symbol, i * size, page, (i + 106) * w + 211, size);
        byte[] withoutRules = page.clone();
        for (int y = 144; y <= 192; y += 12)
            Arrays.fill(page, y * w + 130, y * w + 610, (byte) 0);
        var bars = List.of(new MeasureRegion(.65f, .92f, .05f, .25f),
                new MeasureRegion(.375f, .68f, .30f, .55f),
                new MeasureRegion(.70f, .92f, .30f, .55f));
        var label = new PlayingTechniqueDetector.Word("Coda", .08f, .3675f, .225f, .4725f);
        var words = List.of(label);
        var staff = List.of(new PlayingTechniqueDetector.Staff(207, 255, 12, 0, 1));
        var marks = List.of(new ScoreNavigationDetector.Glyph(CODA, 226f / w, 106f / h, 136f / h));
        assertEquals(List.of(new ScorePlaybackDirection(1, CODA)),
                ScoreNavigationDetector.detect(words, marks, staff, bars, w, h, page, page.clone()));
        // Small changes to the OCR box must not move a caption off its staff.
        for (int y = 155; y <= 157; y++) {
            var compact = new PlayingTechniqueDetector.Word("Coda", .03f, y / (float) h, .18f, (y + 36f) / h);
            assertEquals(List.of(new ScorePlaybackDirection(1, CODA)), ScoreNavigationDetector.detect(
                    List.of(compact), marks, staff, bars, w, h, page, page.clone()));
        }
        // Bounding box includes the clef. A baseline-only match would send
        // playback to the next system.
        var tall = new PlayingTechniqueDetector.Word("Coda", .08f, .37f, .28f, .54f);
        var extended = new ArrayList<>(bars);
        extended.add(new MeasureRegion(.20f, .90f, .56f, .72f));
        var below = List.of(new PlayingTechniqueDetector.Staff(224, 272, 12, 0, 1));
        assertEquals(List.of(new ScorePlaybackDirection(1, CODA)), ScoreNavigationDetector.detect(
                List.of(tall), marks, below, extended, w, h, page, page.clone()));
        byte[] noSign = page.clone();
        Arrays.fill(noSign, 106 * w, 137 * w, (byte) 255);
        for (var absent : List.of(noSign, withoutRules)) {
            for (boolean first : new boolean[]{true, false}) {
                assertTrue(ScoreNavigationDetector.detect(List.of(tall), List.of(), below, extended,
                        w, h, first ? absent : page, first ? page : absent).isEmpty());
                assertEquals(-1, NavigationCodaGlyphs.captionedStart(first ? absent : page, first ? page : absent,
                        w, h, bars, label.right(), label.top(), label.bottom(), new ArrayList<>()));
            }
        }
        var duplicate = new ArrayList<>(bars);
        duplicate.add(bars.get(1));
        assertEquals(-1, NavigationCodaGlyphs.captionedStart(page, page.clone(), w, h, duplicate,
                label.right(), label.top(), label.bottom(), new ArrayList<>()));
        assertTrue(ScoreNavigationDetector.detect(List.of(tall), List.of(), below, duplicate,
                w, h, page, page.clone()).isEmpty());
    }
    @Test
    public void measuredTiltKeepsInlineSignOnBothImages() {
        int w = 480, h = 300;
        byte[] page = new byte[w * h];
        Arrays.fill(page, (byte) 255);
        var bars = List.of(new MeasureRegion(.10f, .29f, .22f, .52f),
                new MeasureRegion(.30f, .49f, .284f, .584f),
                new MeasureRegion(.50f, .69f, .348f, .648f));
        var word = new PlayingTechniqueDetector.Word("D.S. al", .5f, .50f, .90f, .80f);
        double slope = .20, cos = 1 / Math.sqrt(1 + slope * slope), sin = slope * cos;
        for (int y = 150; y < 240; y++)
            for (int x = 240; x < 432; x++) {
                double u = cos * (x - 336) + sin * (y - 195) - 62;
                double v = cos * (y - 195) - sin * (x - 336);
                if (Math.abs(Math.hypot(u, v) - 13) <= 2
                        || Math.max(Math.abs(u), Math.abs(v)) <= 20 && Math.min(Math.abs(u), Math.abs(v)) <= 2)
                    page[y * w + x] = 0;
            }
        var recovered = NavigationCodaGlyphs.tiltedSuffix(page, page.clone(), w, h, word, bars, 3);
        assertNotNull(recovered);
        assertEquals(397, recovered.centerX() * w, 2);
        assertEquals(207, (recovered.top() + recovered.bottom()) * h / 2, 2);
        byte[] erased = new byte[page.length];
        Arrays.fill(erased, (byte) 255);
        assertNull(NavigationCodaGlyphs.tiltedSuffix(page, erased, w, h, word, bars, 3));
        assertNull(NavigationCodaGlyphs.tiltedSuffix(erased, page, w, h, word, bars, 3));
        assertNull(NavigationCodaGlyphs.tiltedSuffix(page, page.clone(), w, h, word, bars, 2));
    }
    private static byte[] shaded(int n, int shade, int radius, String shape) {
        byte[] glyph = CodaGlyphInkTest.draw(n, shape);
        byte[] page = new byte[200 * 80];
        Arrays.fill(page, (byte) 255);
        for (int y = radius; y < n - radius; y++) {
            for (int x = radius; x < n - radius; x++) {
                int sum = 0;
                for (int i = y - radius; i <= y + radius; i++)
                    for (int j = x - radius; j <= x + radius; j++)
                        sum += glyph[i * n + j] & 255;
                int side = radius * 2 + 1;
                int paper = x < n / 2 ? shade : 255;
                page[(40 - n / 2 + y) * 200 + 147 - n / 2 + x] = (byte) (sum * paper / (255 * side * side));
            }
        }
        return page;
    }

    @Test
    public void unevenPaperStillRequiresAllFourCountersInBothImages() {
        var word = new PlayingTechniqueDetector.Word("D.S. al", .30f, .25f, .80f, .75f);
        var page = shaded(29, 120, 2, "coda");
        assertNotNull(NavigationCodaGlyphs.suffix(page, page.clone(), 200, 80, word));
        for (var shape : List.of("window", "theta", "broken", "circle", "plus")) {
            var other = shaded(29, 120, 2, shape);
            assertNull(shape, NavigationCodaGlyphs.suffix(other, page, 200, 80, word));
            assertNull(shape, NavigationCodaGlyphs.suffix(page, other, 200, 80, word));
        }
    }
}
