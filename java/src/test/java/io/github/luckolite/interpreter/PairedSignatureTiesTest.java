// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class PairedSignatureTiesTest {
    private static final int W = 1000, H = 400;

    private static ScoreNoteEvent note(int measure, int step, int sign) {
        return new ScoreNoteEvent(measure, measure == 0 ? .8f : .2f, step, 0, 2,
                (160 - step * 10) / (float) H, false, 0, 0, sign, 1, 1, 0, 0, 30,
                false, 0, false, 0, 0, 1);
    }

    private static ScorePageInterpretation pair(int sign, List<ScoreKeyChange> keys) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, .5f, 0, 1),
                new MeasureRegion(.5f, 1, 0, 1)), List.of(note(0, 0, 2), note(0, 1, sign),
                note(1, -6, 2), note(1, 0, 2), note(1, 1, 2)), 1, keys, List.of());
    }

    private static byte[] image(int upper, int lower) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 230);
        for (int x = 400; x <= 600; x++) {
            float t = (x - 400) / 200f;
            for (int side : new int[]{1, -1}) {
                int rise = side == 1 ? lower : upper;
                if (rise < 0) continue;
                int y = (side == 1 ? 160 : 150) + side * Math.round(19 + rise * 4 * t * (1 - t));
                for (int dy = -1; dy <= 1; dy++) ink[(y + dy) * W + x] = 45;
            }
        }
        return ink;
    }

    @Test public void pairsOnlySharedPitchesAndPreservesRoles() {
        var input = pair(1, List.of(new ScoreKeyChange(1, 5)));
        byte[] ink = image(20, 20);
        var result = PairedSignatureTies.apply(input, ink, ink.clone(), W, H);
        assertEquals(input.notes().size(), result.notes().size());
        for (int i = 0; i < input.notes().size(); i++) {
            assertEquals(i >= 3, result.notes().get(i).tiedFromPrevious());
            assertEquals(input.notes().get(i), result.notes().get(i).withoutIncomingTie());
        }
        assertTrue(result == PairedSignatureTies.apply(result, ink, ink.clone(), W, H));
    }

    @Test public void requiresBothRidgesAndConsistentPitch() {
        var keys = List.of(new ScoreKeyChange(1, 5));
        var input = pair(1, keys);
        byte[] ink = image(20, 20);
        for (byte[] bad : new byte[][]{image(20, -1), image(-1, 20), image(0, 20), image(20, 0)}) {
            assertTrue(input == PairedSignatureTies.apply(input, bad, ink, W, H));
            assertTrue(input == PairedSignatureTies.apply(input, ink, bad, W, H));
        }
        for (var other : List.of(pair(0, keys), pair(1, List.of()),
                pair(1, List.of(new ScoreKeyChange(0, -3), new ScoreKeyChange(1, 5)))))
            assertTrue(other == PairedSignatureTies.apply(other, ink, ink.clone(), W, H));
    }
}
