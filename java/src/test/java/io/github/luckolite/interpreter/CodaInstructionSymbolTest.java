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
    }
}
