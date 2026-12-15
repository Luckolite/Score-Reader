// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class PedalScriptColumnTest {
    private static final int W = 160, H = 120;

    private static byte[] paper(int w, int h) {
        byte[] p = new byte[w * h];
        Arrays.fill(p, (byte) 255);
        return p;
    }

    private static void rect(byte[] p, int x, int y, int w, int h) {
        for (int r = y; r < y + h; r++) Arrays.fill(p, r * W + x, r * W + x + w, (byte) 0);
    }

    private static PrintedPedalGlyphs detector(byte[] p, int w) {
        byte[] template = new byte[40 * w];
        for (int y = 0; y < 40; y++)
            System.arraycopy(p, (y + 40) * W + 40, template, y * w, w);
        return new PrintedPedalGlyphs(template, w, 40, paper(24, 24), 24, 24);
    }

    @Test public void clippedLedgerAboveConnectedWordDoesNotConsumeIt() {
        byte[] p = paper(W, H);
        rect(p, 40, 40, 13, 28);
        rect(p, 40, 40, 30, 6);
        rect(p, 63, 40, 7, 40);
        rect(p, 54, 74, 54, 6);
        rect(p, 84, 60, 6, 18);
        rect(p, 100, 47, 6, 29);
        var detector = detector(p, 68);
        rect(p, 56, 8, 23, 24);
        rect(p, 50, 17, 38, 3);
        var marks = detector.detect(p, W, H, 0, 8, W, H, 20);
        assertEquals(1, marks.size());
        assertEquals(40, marks.get(0).top());
        assertEquals(1, marks.get(0).kind());
        rect(p, 59, 32, 5, 8);
        assertTrue(detector.detect(p, W, H, 0, 8, W, H, 20).isEmpty());
    }

    @Test public void brokenScriptKeepsItsObservedRightEdge() {
        byte[] p = paper(W, H);
        rect(p, 40, 44, 4, 21);
        rect(p, 40, 62, 11, 4);
        rect(p, 58, 40, 17, 4);
        rect(p, 71, 40, 4, 18);
        rect(p, 62, 54, 13, 4);
        rect(p, 54, 48, 5, 31);
        rect(p, 49, 75, 44, 5);
        rect(p, 79, 60, 5, 17);
        rect(p, 87, 47, 17, 4);
        rect(p, 99, 50, 5, 27);
        var detector = detector(p, 71);
        var marks = detector.detect(p, W, H, 0, 0, W, H, 20);
        assertEquals(1, marks.size());
        assertEquals(104, marks.get(0).right());
        assertEquals(1, marks.get(0).kind());
        rect(p, 105, 40, 1, 1);
        assertTrue(detector.detect(p, W, H, 0, 0, W, H, 20).isEmpty());
    }

    private static Optional<PedalBracketAnchors.Hook> chord(int stem, float second) {
        var notes = List.of(new ScoreNoteEvent(0, .4f, 2, 1, 2).withBeamAndStem(1, -1),
                new ScoreNoteEvent(0, second, 5, 1, 2).withBeamAndStem(1, stem));
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes);
        var mark = new PrintedPedalGlyphs.OwnedMark(new PrintedPedalGlyphs.Mark(1, 48, 80, 90, 102, .7f),
                new PlayingTechniqueDetector.Staff(25, 65, 10, 1, 2));
        return PrintedPedalColumns.locate(mark, score, paper(W, H), W, H).hook();
    }

    @Test public void compactBassChordRequiresBothHeadsInsideTheResolvedColumn() {
        var hook = chord(-1, .408f).orElseThrow();
        assertTrue(Math.abs(hook.position() - .408f) <= hook.tolerance());
        assertTrue(chord(1, .408f).isEmpty());
        assertTrue(chord(-1, .46f).isEmpty());
    }
}
