// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class HollowChordInkTest {
    private static final int W = 600, H = 420;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(80, 160, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(260, 340, 20, 1, 2));
    private final byte[] g = new byte[W * H], labels = new byte[W * H];

    private void head(int y) {
        for (int j = -12; j <= 12; j++) for (int i = -12; i <= 12; i++) {
            if (i * i + j * j > 150) continue;
            int p = (y + j) * W + 300 + i;
            labels[p] = OmrMeasurePostProcessor.NOTEHEAD;
            if (Math.abs(i + j) > 4 || Math.abs(j) > 6) g[p] = 0;
        }
        for (int j = -1; j <= 1; j++) Arrays.fill(g, (y+j)*W+275, (y+j)*W+326, (byte) 0);
    }

    private ScorePageInterpretation score(int beats, boolean whole) {
        Arrays.fill(g, (byte) 255);
        head(120);
        var anchor = new ScoreNoteEvent(0, .5f, 4, 0, 2, 120f / H, false, 0, 0, 2, 2).withStemDirection(1);
        var fragment = new ScoreNoteEvent(0, .48f, 3, 0, 2, 130f / H, false, 0, 0, 2, 4, 1, 0, 0,
                ScoreNoteEvent.CLEF_TREBLE, false, 0, true);
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .1f, .9f)),
                whole ? List.of(fragment, anchor) : List.of(anchor), 0, List.of(), List.of(),
                List.of(new ScoreMeterChange(0, beats, 4)));
    }

    private ScorePageInterpretation read(ScorePageInterpretation source) {
        return HollowChordInk.apply(source, labels, g, W, H, STAFFS);
    }

    @Test public void aSecondCounterSupportedByLabelsRecoversOneThird() {
        var single = score(4, false);
        head(140);
        var pair = read(single);
        assertEquals(2, pair.notes().size());
        assertEquals(2, pair.notes().get(1).staffStep());
        assertEquals(140f / H, pair.notes().get(1).pageY(), .0001f);
        assertSame(pair, read(pair));
        Arrays.fill(labels, (byte) 0);
        assertSame(single, read(single));
    }

    @Test public void sparseLabelsNeedTheContinuousStemThroughBothHeads() {
        var single = score(4, false);
        head(140);
        Arrays.fill(labels, (byte) 0);
        Arrays.fill(labels, 140*W + 294, 140*W + 306, OmrMeasurePostProcessor.NOTEHEAD);
        assertSame(single, read(single));
        for (int r = 97; r <= 140; r++) g[r*W+312] = 0;
        assertEquals(2, read(single).notes().size());
        Arrays.fill(labels, (byte) 0);
        assertSame(single, read(single));
    }

    @Test public void filledHeadAndSharedSecondAreProtected() {
        var single = score(4, false);
        head(140);
        for (int r = 133; r < 148; r++) Arrays.fill(g, r*W+293, r*W+308, (byte) 0);
        assertSame(single, read(single));
        var second = score(4, true);
        head(140);
        assertSame(second, read(second));
    }

    @Test public void shortBarAliasNeedsAnEmptyOuterRim() {
        var shortBar = score(2, true);
        assertEquals(1, read(shortBar).notes().size());
        for (int r = 123; r < 138; r++) Arrays.fill(g, r*W+275, r*W+279, (byte) 0);
        assertSame(shortBar, read(shortBar));
        var full = score(4, true);
        assertSame(full, read(full));
    }
}
