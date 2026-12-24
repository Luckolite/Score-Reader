// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class HollowCadenceTest {
    private static final int W = 400, H = 600, X = 260, Y = 410, S = 20;
    private final byte[] g = new byte[W * H], labels = new byte[W * H];

    public HollowCadenceTest() {
        Arrays.fill(g, (byte) 255);
    }

    private void head(int stem, boolean filled) {
        for (int y = -10; y <= 10; y++) for (int x = -13; x <= 13; x++) {
            if (x*x/169. + y*y/100. <= 1 && (filled || Math.abs(x + y) > 5))
                g[(Y + y) * W + X + x] = 0;
        }
        if (stem != 0) for (int i = 0; i < 66; i++)
            g[(Y - stem*i)*W + X + stem*12] = 0;
    }

    @Test public void requireAttachedStem() {
        head(0, false);
        assertFalse(HollowCadence.open(g, W, X, Y, S, -1));
    }

    @Test public void distinguishQuarter() {
        head(-1, true);
        assertFalse(HollowCadence.open(g, W, X, Y, S, -1));
    }

    @Test public void upStem() {
        head(1, false);
        assertTrue(HollowCadence.open(g, W, X, Y, S, 1));
        assertFalse(HollowCadence.open(g, W, X, Y, S, -1));
    }

    @Test public void halfRestSitsAboveLine() {
        for (int y = -11; y <= 0; y++) for (int x = 25; x <= 48; x++)
            g[(Y + y) * W + x] = 0;
        assertTrue(HollowCadence.halfRest(g, W, H, 0, Y, S));
        assertFalse(HollowCadence.halfRest(g, W, H, 0, Y-S, S));
    }

    @Test public void pickupProtectsOnlyItsOwnMeasure() {
        head(-1, false);
        var region = new MeasureRegion(0, 1, 0, 1);
        var pickup = new ScorePageInterpretation(List.of(region),
                List.of(quarter(.15f), quarter(.40f))).withOpeningPickup(true);
        assertSame(pickup, apply(pickup));
        var bars = List.of(new MeasureRegion(0, .2f, 0, 1), new MeasureRegion(.2f, 1, 0, 1));
        var page = new ScorePageInterpretation(bars,
                List.of(quarter(.5f), quarter(1, .0625f), quarter(1, .3125f))).withOpeningPickup(true);
        var result = apply(page);
        assertTrue(result.openingPickup());
        assertEquals(4, result.notes().size());
        assertEquals(1, result.notes().get(3).measureIndex());
        assertEquals(2, result.notes().get(3).unbeamedDurationBeats(), 0);
    }

    private static ScoreNoteEvent quarter(float x) {
        return quarter(0, x);
    }

    private static ScoreNoteEvent quarter(int measure, float x) {
        return new ScoreNoteEvent(measure, x, 5, 2, 3, (float)Y/H, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withClef(18).withStemDirection(-1);
    }

    private ScorePageInterpretation apply(ScorePageInterpretation p) {
        return HollowCadence.apply(p, labels, g, W, H, List.of(
                new PlayingTechniqueDetector.Staff(100, 180, S, 0, 3),
                new PlayingTechniqueDetector.Staff(240, 320, S, 1, 3),
                new PlayingTechniqueDetector.Staff(380, 460, S, 2, 3)));
    }

    @Test public void twoQuarterNotesPredictNextBeat() {
        head(-1, false);
        var p = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)),
                List.of(quarter(.15f), quarter(.40f)));
        var recovered = apply(p);
        assertEquals(3, recovered.notes().size());
        assertEquals(3, recovered.clockContextSource().noteCount());
        assertEquals(5, recovered.notes().get(2).staffStep());
        assertEquals(2, recovered.notes().get(2).unbeamedDurationBeats(), 0);
        assertSame(recovered, apply(recovered));
    }

    @Test public void preserveRest() {
        head(-1, false);
        var p = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)),
                List.of(quarter(.15f), quarter(.40f)))
                .withRests(List.of(new ScoreRestEvent(0, .65f, .65f, .02f, 2, 3, 2)));
        assertSame(p, apply(p));
    }
}
