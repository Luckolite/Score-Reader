// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class PairedChordPickupTest {
    private static final int W = 800, H = 340;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(40, 120, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(180, 260, 20, 1, 2));
    private static final List<MeasureRegion> BARS = List.of(new MeasureRegion(.1f, .25f, .05f, .83f),
            new MeasureRegion(.26f, .64f, .05f, .83f), new MeasureRegion(.65f, .96f, .05f, .83f));

    private static ScoreNoteEvent note(int step, boolean dotted, float x) {
        return new ScoreNoteEvent(0, x, step, 1, 2, .77f - step * .025f, false,
                dotted ? 1 : 0, dotted ? 0 : 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                dotted ? 1 : 0).withStemDirection(1);
    }

    private static ScorePageInterpretation page(boolean dotted, float x) {
        var peer = new ScoreRestEvent(0, x, .25f, .07f, 0, 2, .5);
        var outside = new ScoreRestEvent(0, .06f, .94f, .06f, 1, 2, .5);
        return new ScorePageInterpretation(BARS, List.of(note(1, dotted, .5f), note(4, dotted, .512f)))
                .withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8)))
                .withRests(dotted ? List.of(outside, peer) : List.of(peer));
    }

    private static byte[] silhouette(boolean hook) {
        byte[] g = new byte[W * H];
        Arrays.fill(g, (byte) 255);
        for (int y = 43; y <= 97; y++) {
            int x = 140 + (y < 60 ? 3 : y < 70 ? -1 : y < 80 ? 1 : y < 93 ? -2 : -6);
            int radius = y >= 60 && y <= 70 || hook && y >= 84 && y < 93 ? 6 : 2;
            Arrays.fill(g, y * W + x - radius, y * W + x + radius + 1, (byte) 0);
        }
        return g;
    }

    @Test public void displacedDyadNeedsAnAlignedEighthRest() {
        var source = page(false, .508f);
        var fixed = OpeningPickupContent.pairedChord(source, 0, null, null, W, H, STAFFS);
        assertTrue(fixed.openingPickup());
        assertEquals(.5, ScoreOpeningDuration.provedQuarterBeats(fixed, 3), .0001);
        var late = page(false, .84f);
        assertSame(late, OpeningPickupContent.pairedChord(late, 0, null, null, W, H, STAFFS));
        assertSame(source, OpeningPickupContent.pairedChord(source, 1, null, null, W, H, STAFFS));
    }

    @Test public void quarterRestMustBeVisibleOnBothPlanes() {
        var source = page(true, .84f);
        byte[] ink = silhouette(true);
        var fixed = OpeningPickupContent.pairedChord(source, 0, ink, ink.clone(), W, H, STAFFS);
        assertTrue(fixed.openingPickup());
        assertEquals(1.5, ScoreOpeningDuration.provedQuarterBeats(fixed, 3), .0001);
        assertEquals(2, fixed.clockContextSource().restCount());
        assertSame(source, OpeningPickupContent.pairedChord(source, 0, ink, silhouette(false), W, H, STAFFS));
    }
}
