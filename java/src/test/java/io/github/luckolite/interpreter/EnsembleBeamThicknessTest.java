// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnsembleBeamThicknessTest {
    private static final int W = 400, H = 480, Y = 220, S = 16;
    private final byte[] g = new byte[W * H];
    private final List<PlayingTechniqueDetector.Staff> staves = List.of(
            new PlayingTechniqueDetector.Staff(40, 104, S, 0, 3),
            new PlayingTechniqueDetector.Staff(188, 252, S, 1, 3),
            new PlayingTechniqueDetector.Staff(348, 412, S, 2, 3));

    public EnsembleBeamThicknessTest() {
        Arrays.fill(g, (byte)255);
    }

    private void draw(int x, int dir, boolean thick, boolean shafts) {
        int left = x + dir*8;
        for (int i = 43; i <= (thick ? 69 : 55); i++) {
            int y = Y-dir*i;
            Arrays.fill(g, y*W+left, y*W+left+33, (byte)0);
        }
        if (shafts) for (int i = 0; i < 50; i++) {
            int y = Y-dir*i;
            g[y*W+left] = g[y*W+left+32] = 0;
        }
    }

    private static ScoreNoteEvent note(int x, int step, int dir, int beams) {
        return new ScoreNoteEvent(0, x/(float)W, step, 1, 3, (Y+(4-step)*8f)/H, false, 0, beams)
                .withStemDirection(dir);
    }

    private static ScorePageInterpretation row(List<ScoreNoteEvent> notes) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)));
    }

    private static ScorePageInterpretation passage(int dir) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i=0; i<8; i++) {
            notes.add(note(64+32*i, 4, -1, 2));
            if (i == 3) notes.add(note(160, -3, dir, 2));
        }
        return row(notes);
    }

    private ScorePageInterpretation apply(ScorePageInterpretation p) {
        return EnsembleBeamThickness.apply(p, g, W, H, staves);
    }

    @Test public void removeOnlyAliasInsideRail() {
        draw(160, -1, true, true);
        var result = apply(passage(0));
        assertEquals(8, result.notes().size());
        assertEquals(8, result.clockContextSource().noteCount());
        assertSame(result, apply(result));
    }

    @Test public void preserveIndependentlyStemmedOctave() {
        draw(160, -1, true, true);
        var p = passage(1);
        assertSame(p, apply(p));
    }

    @Test public void preserveThinBeam() {
        draw(160, -1, false, true);
        var p = passage(0);
        assertSame(p, apply(p));
    }

    @Test public void requireBothStems() {
        draw(160, -1, true, false);
        var p = passage(0);
        assertSame(p, apply(p));
    }

    private ScorePageInterpretation repeated() {
        return row(List.of(note(32,4,1,1), note(96,4,1,1), note(160,4,1,2),
                note(192,4,1,1), note(224,4,1,1)));
    }

    @Test public void assignSecondBeamToBothEnds() {
        draw(160, 1, true, true);
        draw(192, 1, false, true);
        var result = apply(repeated());
        assertEquals(2, result.notes().get(3).beamCount());
        assertEquals(1, result.notes().get(4).beamCount());
        assertSame(result, apply(result));
    }

    @Test public void conflictingBeamWidthsAbstain() {
        draw(160, 1, true, true);
        draw(192, 1, true, true);
        var p = repeated();
        assertSame(p, apply(p));
    }
}
