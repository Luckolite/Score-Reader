// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static io.github.luckolite.interpreter.ScorePlaybackDirection.Kind.*;
import static org.junit.Assert.*;

public final class NumberedCodaDirectionTest {
    private static final List<PlayingTechniqueDetector.Staff> STAFFS =
            List.of(new PlayingTechniqueDetector.Staff(100, 140, 10, 0, 1));
    private static final List<MeasureRegion> BARS = List.of(
            new MeasureRegion(.1f, .3f, .2f, .4f),
            new MeasureRegion(.31f, .5f, .2f, .4f),
            new MeasureRegion(.51f, .7f, .2f, .4f),
            new MeasureRegion(.71f, .9f, .2f, .4f));

    @Test
    public void stackedNumberedTriggersKeepTwoTargetsAtOneBoundary() {
        var marks = detect(List.of(word("To Coda 1", .552f, .651f, .15f),
                        word("To Coda 2", .55f, .65f, .10f)), List.of());
        assertEquals(2, marks.size());
        assertTrue(marks.stream().allMatch(m -> m.measureBoundary() == 3 && m.kind() == TO_CODA));
        assertEquals(List.of("printed-coda:1", "printed-coda:2"),
                marks.stream().map(m -> m.details().targetId()).sorted().toList());
    }

    @Test
    public void splitNumberedCommandsPreserveMatchingDestinationAndOwnTheirSegno() {
        var marks = detect(List.of(
                        word("D.S.", .72f, .75f, .17f),
                        word("al Coda", .767f, .84f, .17f),
                        word("2", .85f, .861f, .17f),
                        word("Coda 2", .15f, .23f, .17f)),
                List.of(new ScoreNavigationDetector.Glyph(SEGNO, .764f, .17f, .21f),
                        new ScoreNavigationDetector.Glyph(SEGNO, .38f, .17f, .21f)));
        assertEquals(List.of(CODA, SEGNO, DAL_SEGNO_AL_CODA),
                marks.stream().map(ScorePlaybackDirection::kind).toList());
        assertEquals("printed-coda:2", marks.get(0).details().eventId());
        assertEquals("printed-coda:2", marks.get(2).details().codaTargetId());
        assertEquals(4, marks.get(2).measureBoundary());
    }

    @Test
    public void admitsNumberedLinesInTheOcrIngressWithoutBroadeningText() {
        assertEquals(DAL_SEGNO_AL_CODA, ScoreNavigationDetector.kind("D.S.  al Coda 1"));
        assertEquals(DAL_SEGNO_AL_CODA, ScoreNavigationDetector.kind("D.S. 𝄋 al Coda 2 𝄌𝄌"));
        assertEquals(DA_CAPO_AL_CODA, ScoreNavigationDetector.kind("D.C. al Coda 1"));
        assertEquals(TO_CODA, ScoreNavigationDetector.kind("To Coda 2"));
        assertEquals(CODA, ScoreNavigationDetector.kind("Coda 2"));
        assertNull(ScoreNavigationDetector.kind("Coda 0"));
        assertNull(ScoreNavigationDetector.kind("Read Coda 2"));
        assertNull(ScoreNavigationDetector.kind("To Coda 2 overview"));
    }

    private static PlayingTechniqueDetector.Word word(String text, float left, float right, float top) {
        return new PlayingTechniqueDetector.Word(text, left, top, right, top + .04f);
    }

    private static List<ScorePlaybackDirection> detect(
            List<PlayingTechniqueDetector.Word> words, List<ScoreNavigationDetector.Glyph> glyphs) {
        return ScoreNavigationDetector.detect(words, glyphs, STAFFS, BARS, 1000, 400);
    }
}
