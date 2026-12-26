// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.List;
import java.util.Arrays;
import org.junit.Test;

public final class ChordNaturalCarryTest {
    private static int read(int g, int prior, int current, boolean pair, boolean sharp, boolean tagged) {
        int w = 20 * g, h = 20 * g, x = 12 * g, y = 6 * g;
        var ink = new byte[w * h];
        var labels = new byte[ink.length];
        Arrays.fill(ink, (byte) 250);
        int left = x - Math.round(2.3f * g), right = left + Math.round(.56f * g);
        for (int i = -Math.round(1.4f * g); i <= 1.4f * g; i++) {
            int row = (y + i) * w;
            if (i < .65f * g || sharp) ink[row + left] = 30;
            if (i > -.65f * g || sharp) ink[row + right] = 30;
            for (int j = left; j <= right; j++) {
                double delta = (j - .5 * (left + right)) * .55;
                if (Math.abs(Math.abs(i + delta) - .5 * g) < .17 * g) ink[row + j] = 25;
                if (tagged) labels[row + j] = OmrMeasurePostProcessor.CLEF_OR_KEY;
            }
        }
        var a = new ScoreNoteEvent(0, .14f, 3, 0, 2, .3f, false, 0, 0, prior, 1);
        var b = new ScoreNoteEvent(0, .6f, 2, 0, 2, .325f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(1);
        var c = new ScoreNoteEvent(0, .6f, 3, 0, 2, .3f, false, 0, 0, current, 1);
        var notes = pair ? List.of(a, b, c) : List.of(a, c);
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)),
                notes, 1, List.of(), List.of());
        var result = PianoSharpCarry.apply(page, labels, ink, ink.clone(), w, h, mark -> {});
        return result.notes().get(notes.size() - 1).writtenAccidental();
    }

    @Test public void naturalRequiresOpposedExtensionsAndSamePitchHistory() {
        for (int sign : new int[]{-1, 1}) for (int g : new int[]{7, 8, 10}) {
            assertEquals("gap " + g, 0, read(g, sign, sign, true, false, true));
            assertEquals(sign, read(g, -sign, sign, true, false, true));
            assertEquals(sign, read(g, sign, sign, false, false, true));
            assertEquals(sign, read(g, sign, sign, true, true, true));
            assertEquals(sign, read(g, sign, sign, true, false, false));
        }
    }
}
