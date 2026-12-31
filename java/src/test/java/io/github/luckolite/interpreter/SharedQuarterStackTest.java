// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SharedQuarterStackTest {
    private static final int W = 220, H = 260;

    private static byte[] image(int dir) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        int x = 100 + dir * 10;
        for (int y = 0; y <= 104; y++) ink[(130 + dir * (24 - y)) * W + x] = (byte) 200;
        for (int y : new int[]{106, 154})
            for (int dy = -5; dy <= 5; dy++) Arrays.fill(ink, (y + dy) * W + 90, (y + dy) * W + 111, (byte) 0);
        return ink;
    }

    private static ScorePageInterpretation chord(int dir, int other, int dots, boolean claimed) {
        var far = new ScoreNoteEvent(0, .5f, 4 - dir * 3, 0, 2, (130 + dir * 24f) / H, false, dots, 1, 2, 0);
        var near = new ScoreNoteEvent(0, .5f, 4 + dir * 3, 0, 2, (130 - dir * 24f) / H, false, dots, 0, 2, 1);
        var anchor = new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, 0)));
        var beams = ScoreBeamSource.capture(0, 2, List.of(), claimed ? List.of(anchor) : List.of());
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 200f / W, .1f, .9f)),
                List.of(far.withStemDirection(other), near.withStemDirection(dir))).withBeamSource(beams);
    }

    private static ScorePageInterpretation process(ScorePageInterpretation score, byte[] prepared, byte[] raw) {
        return PrintedBeamCompletion.secondary(score, prepared, raw, W, H, List.of());
    }

    @Test public void aSharedBareShaftCarriesTheSameValueToItsFarHead() {
        for (int dir : new int[]{-1, 1}) {
            int dots = dir > 0 ? 1 : 0;
            var score = chord(dir, 0, dots, false);
            var after = process(score, image(dir), image(dir));
            assertEquals(score.beamSource(), after.beamSource());
            for (var n : after.notes()) {
                assertEquals(0, n.beamCount());
                assertEquals(1, n.unbeamedDurationBeats(), 0);
                assertEquals(dots, n.augmentationDots());
                assertEquals(dir, n.stemDirection());
            }
        }
    }

    @Test public void rejectsOpposedStemsOwnedRailsAndOneSidedDamage() {
        for (var score : List.of(chord(1, -1, 0, false), chord(1, 0, 0, true)))
            assertEquals(score, process(score, image(1), image(1)));
        var score = chord(1, 0, 0, false);
        var branch = image(1);
        for (int y = 51; y <= 59; y++) Arrays.fill(branch, y * W + 110, y * W + 144, (byte) 0);
        assertEquals(score, process(score, image(1), branch));
        var opposite = image(1);
        for (int y = 154; y < 210; y++) opposite[y * W + 90] = 0;
        assertEquals(score, process(score, opposite, image(1)));
        var broken = image(1);
        Arrays.fill(broken, 117 * W, 138 * W, (byte) 255);
        assertEquals(score, process(score, image(1), broken));
    }
}
