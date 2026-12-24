// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SteppedStaffPaperTest {
    private static final int W = 900, H = 300;

    private static byte[] page(int rules) {
        byte[] g = new byte[W*H];
        var noise = new java.util.Random(53);
        for (int i = 0; i < g.length; i++) g[i] = (byte) (184 + noise.nextInt(23));
        for (int i = 0; i < rules; i++)
            for (int x = 55; x < W-55; x++)
                g[(95 + 15*i + (x/12)%2)*W+x] = 0;
        return g;
    }

    private static ScorePageInterpretation score() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 6; i++) notes.add(new ScoreNoteEvent(i/3, .25f*(1+i%3), 4,
                0, 1, .42f, false, 0, 0, 2, 1));
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f,.5f,.2f,.6f),
                new MeasureRegion(.5f,.9f,.2f,.6f)), notes);
    }

    @Test public void fiveSteppedRulesOnTexturedPaperRemainReadable() {
        var s = score();
        var g = page(5);
        assertTrue(RawStaffLineDetector.detect(g,W,H).isEmpty());
        assertFalse(RawStaffLineDetector.detectDeskewed(g,W,H).isEmpty());
        assertSame(s, PrintedPageEvidence.rejectStafflessPage(s,g,g,W,H,false));
    }

    @Test public void fourRulesCannotOverrideTheArtworkFilter() {
        var s = score();
        var g = page(4);
        var result = PrintedPageEvidence.rejectStafflessPage(s,g,g,W,H,false);
        assertEquals(0, result.notes().size());
    }

    @Test public void aSparseScoreKeepsSteppedRulesOnEitherRaster() {
        var full = score();
        var sparse = new ScorePageInterpretation(full.measures(), List.of(full.notes().get(0)));
        var photo = page(0);
        var printed = page(5);
        assertSame(sparse, PrintedPageEvidence.rejectStafflessPage(sparse, photo, printed, W, H, false));
        assertSame(sparse, PrintedPageEvidence.rejectStafflessPage(sparse, printed, photo, W, H, false));
    }
}
