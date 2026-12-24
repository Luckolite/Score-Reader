// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class DisplacedHalfSecondTest {
    private static final int W = 320, H = 360;
    private static byte[] ink(boolean sharp, boolean shaft, boolean open) {
        var g = new byte[W * H];
        Arrays.fill(g, (byte) 255);
        if (sharp) {
            for (int y = 82; y <= 138; y++) for (int x : new int[]{123, 132})
                Arrays.fill(g, W*y+x, W*y+x+3, (byte) 0);
            for (int y : new int[]{100, 115}) for (int j = y; j < y + 6; j++)
                Arrays.fill(g, W*j+118, W*j+139, (byte) 0);
        }
        if (shaft) for (int y = 20; y <= 120; y++) g[W*y+173] = 0;
        for (int dy = -10; dy <= 10; dy++) for (int dx = -12; dx <= 12; dx++) {
            if (dx*dx/144f + dy*dy/100f <= 1
                    && (!open || dx*dx/64f + Math.pow(dy + .65*dx, 2)/12 >= 1))
                g[(110+dy)*W+186+dx] = 0;
        }
        return g;
    }

    private static ScorePageInterpretation read(ScorePageInterpretation page, byte[] g) {
        return OpenThirds.apply(page, g, W, H,
                List.of(new PlayingTechniqueDetector.Staff(20, 100, 20, 0, 2),
                        new PlayingTechniqueDetector.Staff(220, 300, 20, 1, 2)));
    }

    @Test public void oppositeHalfNeedsSeparateSharpShaftAndSlantedOpening() {
        var low = new ScoreNoteEvent(0, .5f, -2, 0, 2, 120f/H, false,
                0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2).withStemDirection(1);
        var high = new ScoreNoteEvent(0, .5f, 4, 0, 2, 60f/H, false,
                0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2).withStemDirection(1);
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of(low, high));
        var g = ink(true, true, true);
        var result = read(page, g);
        assertEquals(3, result.notes().size());
        var n = result.notes().get(1);
        assertEquals(-1, n.staffStep());
        assertEquals(ScoreNoteEvent.ACCIDENTAL_SHARP, n.writtenAccidental());
        assertEquals(2, n.unbeamedDurationBeats(), 0);
        assertSame(result, read(result, g));
        assertSame(page, read(page, ink(false, true, true)));
        assertSame(page, read(page, ink(true, false, true)));
        assertSame(page, read(page, ink(true, true, false)));
    }
}
