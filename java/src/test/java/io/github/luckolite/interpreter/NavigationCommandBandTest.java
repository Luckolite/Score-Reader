// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class NavigationCommandBandTest {
    private static final int W = 800, H = 600;
    private final byte[] page = new byte[W * H];
    private final List<MeasureRegion> bars = List.of(
            new MeasureRegion(.6f, .88f, .2f, .35f), new MeasureRegion(.31f, .55f, .45f, .64f));
    private final List<ScoreNavigationDetector.Glyph> signs = List.of(
            new ScoreNavigationDetector.Glyph(ScorePlaybackDirection.Kind.CODA, .3f, .46f, .50f));
    private final NavigationBandReader.Line command =
            new NavigationBandReader.Line("D.S.al\ufffd", 144, 20, 237, 61, .88f);
    private final NavigationBandReader.Line coda =
            new NavigationBandReader.Line("Coda", 66, 297, 134, 326, .92f);

    @Test public void noDispatchForAmbiguousAbsentOrSuppliedEvidence() {
        java.util.function.Supplier<NavigationBandReader> fail = () -> {
            throw new AssertionError("Unnecessary model request");
        };
        var empty = List.<PlayingTechniqueDetector.Word>of();
        assertSame(empty, NavigationCommandBand.supplement(empty, List.of(), bars, page, W, H, fail));
        assertSame(empty, NavigationCommandBand.supplement(empty, List.of(signs.get(0), signs.get(0)),
                bars, page, W, H, fail));
        assertSame(empty, NavigationCommandBand.supplement(empty, signs, List.of(bars.get(0)), page, W, H, fail));
        for (String literal : List.of("D.S.al", "D.C.", "D.S. al Fine", "Dal Segno al Coda")) {
            var known = List.of(new PlayingTechniqueDetector.Word(literal, .4f, .2f, .5f, .24f));
            assertSame(known, NavigationCommandBand.supplement(known, signs, bars, page, W, H, fail));
        }
    }

    @Test public void mapsBothStripsToOriginalCoordinatesOnce() {
        page[132 * W + 384] = 33;
        page[300 * W] = 55;
        int[] count = {0};
        var words = NavigationCommandBand.supplement(List.of(), signs, bars, page, W, H,
                () -> (packed, width, height) -> {
                    count[0]++;
                    assertEquals(416, width);
                    assertEquals(33, packed[0]);
                    assertEquals(255, packed[260 * width] & 255);
                    assertEquals(55, packed[276 * width + 24]);
                    return List.of(command, coda);
                });
        assertEquals(1, count[0]);
        assertEquals(2, words.size());
        assertEquals("Coda", words.get(0).text());
        assertEquals(42, words.get(0).left() * W, .01f);
        assertEquals(321, words.get(0).top() * H, .01f);
        assertEquals("D.S.al", words.get(1).text());
        assertEquals(621, words.get(1).right() * W, .01f);
        assertEquals(193, words.get(1).bottom() * H, .01f);
    }

    @Test public void ambiguousOrWeakCommandsAndMissingCaptionsAreRejected() {
        for (var lines : List.of(List.of(coda), List.of(command), List.of(command, command, coda),
                List.of(command, coda, coda),
                List.of(new NavigationBandReader.Line("D.C.al", 50, 20, 150, 61, .79f), coda),
                List.of(new NavigationBandReader.Line("D.C.al", 50, 20, 150, 61, Float.NaN), coda),
                List.of(new NavigationBandReader.Line("D.5.al", 50, 20, 150, 61, .93f), coda),
                List.of(new NavigationBandReader.Line("D.C.al", 50, 220, 150, 287, .89f), coda))) {
            assertTrue(NavigationCommandBand.supplement(List.of(), signs, bars,
                    page, W, H, () -> (packed, w, h) -> lines).isEmpty());
        }
    }

    @Test public void failedOptionalReadPreservesOriginalText() {
        var original = List.of(new PlayingTechniqueDetector.Word("fine", .4f, .1f, .45f, .16f));
        assertSame(original, NavigationCommandBand.supplement(original, signs, bars, page, W, H,
                () -> (packed, w, h) -> { throw new java.io.IOException("Unavailable"); }));
    }

    @Test public void slopingEndUsesSourceHeightAndDoesNotDuplicateCaption() {
        var rising = List.of(new MeasureRegion(.10f, .29f, .18f, .28f),
                new MeasureRegion(.31f, .49f, .22f, .32f),
                new MeasureRegion(.51f, .70f, .26f, .36f), bars.get(1));
        var existing = List.of(new PlayingTechniqueDetector.Word("Coda", .06f, .54f, .14f, .59f));
        var words = NavigationCommandBand.supplement(existing, signs, rising, page, W, H,
                () -> (packed, w, h) -> List.of(
                        new NavigationBandReader.Line("D.C.al", 144, 20, 237, 61, .89f),
                        new NavigationBandReader.Line("Coda", 66, 177, 134, 205, .99f)));
        assertEquals(2, words.size());
        assertSame(existing.get(0), words.get(0));
        assertEquals("D.C.al", words.get(1).text());
        assertEquals(464, words.get(1).left() * W, .01f);
        assertTrue(words.get(1).top() * H < 164);
        assertTrue(words.get(1).bottom() * H > 203);
    }
}
