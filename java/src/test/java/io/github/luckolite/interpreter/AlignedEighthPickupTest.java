// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class AlignedEighthPickupTest {
    private static final int W = 600, H = 400;
    private static final List<PlayingTechniqueDetector.Staff> ROWS = List.of(
            new PlayingTechniqueDetector.Staff(40, 104, 16, 0, 3),
            new PlayingTechniqueDetector.Staff(160, 224, 16, 1, 3),
            new PlayingTechniqueDetector.Staff(280, 344, 16, 2, 3));

    private static byte[] flag(boolean curve) {
        var g = new byte[W * H];
        Arrays.fill(g, (byte) 255);
        for (int y = 0; y <= 48; y++) {
            int i = (60 + y) * W + 60;
            g[i - 10] = 0;
            if (curve) g[i + Math.min(7, 21 - y * 3 / 5)] = 0;
        }
        return g;
    }

    private static ScorePageInterpretation example(int page, boolean flag, double rest, int ties) {
        var a = new ScoreNoteEvent(0, .5f, 6, 0, 3, .15f, false, 0, 0).withBeamAndStem(0, -1, 1);
        var b = new ScoreNoteEvent(0, .51f, 4, 1, 3, .48f, false, 0, 1).withStemDirection(-1).withBoundaryTies(ties);
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(.05f, .15f, .04f, .95f),
                new MeasureRegion(.17f, .51f, .04f, .95f), new MeasureRegion(.53f, .94f, .04f, .95f)), List.of(a,b))
                .withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)))
                .withRests(List.of(new ScoreRestEvent(0, .52f, .80f, .08f, 2, 3, rest)));
        return OpeningPickupContent.pairedChord(score, page, flag(true), flag(flag), W, H, ROWS);
    }

    @Test public void printedFlagAndTwoCompanionPartsCloseTheOpening() {
        var result = example(0, true, .5, 1);
        assertTrue(result.openingPickup());
        assertEquals(1, result.notes().get(0).beamCount());
        assertEquals(0, result.notes().get(1).boundaryTies());
        assertEquals(.5, ScoreOpeningDuration.provedQuarterBeats(result, 3), 1e-6);
    }

    @Test public void preservesContraryEvidenceAndLaterPages() {
        assertFalse(example(0, false, .5, 0).openingPickup());
        assertFalse(example(0, true, 1, 0).openingPickup());
        assertFalse(example(0, true, .5, 4).openingPickup());
        assertFalse(example(1, true, .5, 1).openingPickup());
    }
}
