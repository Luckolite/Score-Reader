// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RepeatedQuarterRestsTest {
    private static final int W = 640, H = 500, S = 16, Y = 380;
    private final byte[] g = new byte[W * H], labels = new byte[W * H];

    public RepeatedQuarterRestsTest() {
        Arrays.fill(g, (byte) 255);
        rest(200);
    }

    private void rest(int x) {
        int[][] bands = {{-26,-2,2},{-21,1,4},{-12,2,6},{-6,-2,6},{5,-2,5},
                {9,-4,8},{21,-6,3}};
        for (int[] b : bands)
            for (int v = b[0]-3; v <= b[0]+3; v++)
                for (int u = b[1]-b[2]; u <= b[1]+b[2]; u++)
                    g[(Y + v) * W + x + u] = 0;
    }

    private static ScoreNoteEvent note(int step, int x) {
        return new ScoreNoteEvent(0, (float) x/W, step, 2, 3, (Y + (4-step)*8f)/H, false, 0, 1);
    }

    private static ScorePageInterpretation input(int direction) {
        var notes = List.of(note(9, 60).withStemDirection(-1).withFollowingRest(.5f),
                note(0, 60).withStemDirection(-1).withFollowingRest(.5f),
                note(4, 200).withStemDirection(direction), note(2, 480).withBeamAndStem(0, 1, 1));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withRests(List.of(new ScoreRestEvent(0, 130f/W, (float)Y/H, 32f/H, 2, 3, .5)));
    }

    private ScorePageInterpretation apply(ScorePageInterpretation p) {
        return RepeatedQuarterRests.apply(p, labels, g, W, H, List.of(
                new PlayingTechniqueDetector.Staff(40, 104, S, 0, 3),
                new PlayingTechniqueDetector.Staff(170, 234, S, 1, 3),
                new PlayingTechniqueDetector.Staff(Y-32, Y+32, S, 2, 3)));
    }

    @Test public void oneGlyphIsInsufficient() {
        var p = input(0);
        assertSame(p, apply(p));
    }

    @Test public void stemmedAttackIsRetained() {
        rest(340);
        var p = input(1);
        assertSame(p, apply(p));
    }

    @Test public void repeatedSilhouettesRestoreOnlyRests() {
        rest(340);
        var p = apply(input(0));
        assertEquals(3, p.notes().size());
        assertEquals(3, p.rests().size());
        assertEquals(3, p.clockContextSource().noteCount());
        assertEquals(3, p.clockContextSource().restCount());
    }

    @Test public void restoreHeadAtItsPrintedPosition() {
        rest(340);
        for (int y = Y-14; y <= Y-2; y++) for (int x = 52; x <= 68; x++) {
            g[y*W+x] = 0;
            labels[y*W+x] = OmrMeasurePostProcessor.NOTEHEAD;
        }
        var p = apply(input(0));
        assertEquals(4, p.notes().size());
        assertEquals(5, p.notes().get(1).staffStep());
        assertEquals(60f/W, p.notes().get(1).positionInMeasure(), 0);
        assertEquals(4, p.clockContextSource().noteCount());
    }
}
