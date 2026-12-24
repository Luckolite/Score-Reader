// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class DottedHalfDyadsTest {
    private static final int W = 1500, H = 600;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(110, 190, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(340, 420, 20, 1, 2));

    private static ScorePageInterpretation score(boolean rest, boolean tail) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int m = 0; m < 2; m++) {
            notes.add(new ScoreNoteEvent(m, .25f, 1, 1, 2, 410f/H, false, 0, 0,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withClef(ScoreNoteEvent.CLEF_BASS).withStemDirection(1));
            if (tail) notes.add(new ScoreNoteEvent(m, .7f, 2, 1, 2, 400f/H, false, 1, 0,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withClef(ScoreNoteEvent.CLEF_BASS).withStemDirection(1));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .46f, .05f, .94f),
                new MeasureRegion(.48f, .84f, .05f, .94f)), notes, 1, List.of(), List.of(),
                List.of(new ScoreMeterChange(0, tail ? 9 : 6, 8)),
                rest ? List.of(new ScoreRestEvent(0, .5f, .65f, .04f, 1, 2, .5)) : List.of());
    }

    private static byte[] page(boolean dots, boolean omit) {
        byte[] g = new byte[W * H];
        Arrays.fill(g, (byte) 255);
        for (int top : new int[]{110, 340})
            for (int i = 0; i < 5; i++) Arrays.fill(g, (top+i*20)*W, (top+i*20+2)*W, (byte) 0);
        for (int x : new int[]{285, 855}) {
            for (int y : new int[]{400, 440}) {
                if (omit && x == 855 && y == 440) continue;
                for (int i = -12; i <= 12; i++) for (int j = -14; j <= 14; j++) {
                    double k = j + .6 * i;
                    double ellipse = i * i / 144.0 + k * k / 100.0;
                    if (ellipse <= 1 && ellipse > .36) g[(y+j)*W + x+i] = 0;
                }
                if (dots) for (int i = -4; i <= 4; i++) for (int j = -4; j <= 4; j++)
                    if (i*i + j*j <= 16) g[(y-9+j)*W + x+42+i] = 0;
            }
            for (int y = 349; y < 440; y++) g[y*W+x+11] = 0;
        }
        return g;
    }

    private static ScorePageInterpretation apply(ScorePageInterpretation s, byte[] ink) {
        return DottedHalfDyads.apply(s, ink.clone(), ink, W, H, STAFFS);
    }

    @Test public void restoresDottedPairsWithOrWithoutAFollowingBeat() {
        for (boolean tail : List.of(true, false)) {
            var ink = page(true, false);
            var fixed = apply(score(false, tail), ink);
            assertEquals(tail ? 6 : 4, fixed.notes().size());
            assertEquals(4, fixed.notes().stream()
                    .filter(n -> n.augmentationDots() == 1 && n.unbeamedDurationBeats() == 2).count());
            assertSame(fixed, apply(fixed, ink));
        }
    }

    @Test public void abstainsWithoutDotsSecondHeadOrWhenPrintedRestPresent() {
        var s = score(false, true);
        assertSame(s, apply(s, page(false, false)));
        assertSame(s, apply(s, page(true, true)));
        var silence = score(true, false);
        assertSame(silence, apply(silence, page(true, false)));
    }
}
