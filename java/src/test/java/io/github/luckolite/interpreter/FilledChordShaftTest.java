// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class FilledChordShaftTest {
    private static final int W = 200, H = 300;

    private static byte[] ink(boolean stem, boolean hole) {
        var pixels = new byte[W * H];
        Arrays.fill(pixels, (byte) 255);
        if (stem) for (int i = 25; i < 105; i++) pixels[i * W + 112] = 0;
        for (int i = 90; i < 111; i++) Arrays.fill(pixels, i * W + 88, i * W + 112, (byte) 0);
        if (hole) for (int i = 96; i <= 104; i++)
            Arrays.fill(pixels, i * W + 94, i * W + 106, (byte) 255);
        return pixels;
    }

    private static ScorePageInterpretation page(int direction) {
        var lower = new ScoreNoteEvent(0, .5f, 0, 0, 2, 100f / H, false, 0, 0, 0, 2).withStemDirection(1);
        var upper = new ScoreNoteEvent(0, .5f, 3, 0, 2, 70f / H, false, 0, 1, 0, 0).withStemDirection(direction);
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of(lower, upper));
    }

    private static ScorePageInterpretation fix(ScorePageInterpretation input, byte[] raw) {
        return OpenChordHeads.apply(input, ink(true, false), raw, W, H, List.of(
                new PlayingTechniqueDetector.Staff(20, 100, 20, 0, 2),
                new PlayingTechniqueDetector.Staff(170, 250, 20, 1, 2)));
    }

    @Test public void solidHeadSharesTheBeamOnItsShaft() {
        var result = fix(page(1), ink(true, false));
        assertEquals(1, result.notes().get(0).beamCount());
        assertEquals(0, result.notes().get(0).unbeamedDurationBeats(), 0);
    }

    @Test public void opposedStemsMissingRailsAndOpenHeadsArePreserved() {
        var same = page(1);
        var other = page(-1);
        assertSame(other, fix(other, ink(true, false)));
        assertSame(same, fix(same, ink(false, false)));
        assertSame(same, fix(same, ink(true, true)));
    }
}
