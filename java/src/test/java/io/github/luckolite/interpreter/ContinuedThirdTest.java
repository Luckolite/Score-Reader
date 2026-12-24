// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ContinuedThirdTest {
    private static final int W = 600, H = 420;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(80, 160, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(260, 340, 20, 1, 2));
    private static ScoreNoteEvent note(int bar, int step, int sign) {
        var n = new ScoreNoteEvent(bar, bar == 0 ? .6f : .1f, step, 0, 2, (160-10f*step)/H,
                false, bar, 0, sign, 2).withStemDirection(1);
        return bar == 0 ? n.withTupletRatio(3, 2) : n;
    }

    @Test public void headNeedsNaturalAndFlatNeedsArc() {
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0,.5f,0,1), new MeasureRegion(.5f,1,0,1)),
                List.of(note(0, 0, 2), note(0, -4, -1), note(1, 2, 2), note(1, 0, 2), note(1, -4, 2)));
        var g = new byte[W*H];
        Arrays.fill(g, (byte)255);
        for (int y = -10; y <= 10; y++) for (int x = -14; x <= 14; x++)
            if (Math.abs(y) < 2 || (x*x/196f+y*y/100f <= 1.2 && Math.abs(x+y) >= 5))
                g[(140+y)*W+180+x] = 0;
        assertSame(page, OpenThirds.apply(page, g, W, H, STAFFS));
        for (int sign : new int[]{-1, 1}) {
            for (int j = 10; j <= 34; j++) g[(140+sign*j)*W+155+sign*4] = 0;
            for (int j = 10; j <= 12; j++) Arrays.fill(g,(140+sign*j)*W+150,(140+sign*j)*W+161,(byte)0);
        }
        var clean = OpenThirds.apply(page, g, W, H, STAFFS);
        assertEquals(6, clean.notes().size());
        assertEquals(2, clean.notes().get(1).staffStep());
        assertEquals(3, clean.notes().get(1).tupletDivisor());
        assertFalse(clean.notes().get(5).tiedFromPrevious());
        for (int x = 180; x <= 330; x++) {
            double t = (x-180)/150.0;
            g[(int)Math.round(213+80*t*(1-t))*W+x] = 0;
        }
        var tied = OpenThirds.apply(page, g, W, H, STAFFS);
        assertTrue(tied.notes().get(5).tiedFromPrevious());
        assertEquals(-1, tied.notes().get(5).writtenAccidental());
        assertSame(tied, OpenThirds.apply(tied, g, W, H, STAFFS));
    }
}
