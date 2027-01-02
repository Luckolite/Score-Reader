// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class BeamedLedgerHeadsTest {
    private static final int W = 420, H = 440, X = 160, Y = 170;
    private final byte[] g = new byte[W * H], labels = new byte[W * H];

    public BeamedLedgerHeadsTest() {
        Arrays.fill(g, (byte) 255);
    }

    private void draw(boolean line) {
        int cy = Y + (line ? 31 : 26);
        for (int y = cy - 8; y <= cy + 8; y++) {
            Arrays.fill(g, y*W + X - 9, y*W + X + 10, (byte) 0);
            Arrays.fill(labels, y*W + X - 9, y*W + X + 10, OmrMeasurePostProcessor.NOTEHEAD);
        }
        for (int y = Y; y <= cy; y++) g[y*W + X + 11] = 0;
        Arrays.fill(g, (Y+11)*W + X-18, (Y+11)*W + X+19, (byte) 0);
        if (line) Arrays.fill(g, cy*W + X-18, cy*W + X+19, (byte) 0);
    }

    private ScorePageInterpretation page(int dots) {
        var n = new ScoreNoteEvent(0, X/(float)W, -1, 0, 2, (float)Y/H, false, dots, 1,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withClef(30).withStemDirection(1);
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of(n));
    }

    private ScorePageInterpretation read(ScorePageInterpretation page) {
        return RepeatedLedgerDyad.apply(page, labels, g, W, H, List.of(
                new PlayingTechniqueDetector.Staff(80, 160, 20, 0, 2),
                new PlayingTechniqueDetector.Staff(300, 380, 20, 1, 2)));
    }

    @Test public void firstLedgerSplitsTwoSpaceHeads() {
        draw(false);
        var result = read(page(0));
        assertEquals(2, result.notes().size());
        assertEquals(-3, result.notes().get(1).staffStep());
        assertEquals(1, result.notes().get(1).beamCount());
        assertSame(result, read(result));
    }

    @Test public void secondLedgerThroughCenterMovesOneStepLower() {
        draw(true);
        for (int y = Y+29; y <= Y+33; y++) Arrays.fill(g, y*W + X+29, y*W + X+34, (byte) 0);
        var result = read(page(1));
        assertEquals(2, result.notes().size());
        assertEquals(-4, result.notes().get(1).staffStep());
        assertEquals(1, result.notes().get(1).augmentationDots());
    }

    @Test public void maskAloneCannotEstablishOwnership() {
        draw(false);
        for (int y = Y; y <= Y+26; y++) g[y*W + X + 11] = (byte) 255;
        var input = page(0);
        assertSame(input, read(input));
    }

    @Test public void dottedAnchorNeedsASecondDot() {
        draw(true);
        var input = page(1);
        assertSame(input, read(input));
    }

    @Test public void requireHeadLabels() {
        draw(false);
        Arrays.fill(labels, (byte) 0);
        var input = page(0);
        assertSame(input, read(input));
    }

    @Test public void lowerLedgerRequiresTwoBarsShaftAndBoundedSecondary() {
        for (int absent = -1; absent < 6; absent++) {
            Arrays.fill(g, (byte)245);
            if (absent != 0) for (int y = Y-72; y < Y-64; y++) Arrays.fill(g,y*W+X-40,y*W+X+36,(byte)20);
            if (absent != 1) for (int y = Y-58; y < Y-50; y++) Arrays.fill(g,y*W+X-40,y*W+X+(absent == 2 ? 36 : 6),(byte)20);
            if (absent != 3) for (int y = Y-72; y <= Y; y++) g[y*W+X+5] = 12;
            if (absent != 4) Arrays.fill(g,(Y-25)*W+X-11,(Y-25)*W+X+11,(byte)20);
            if (absent != 5) Arrays.fill(g,(Y-10)*W+X-11,(Y-10)*W+X+11,(byte)20);
            assertEquals(absent == -1, LedgerPitchCorrection.lowerLedgerBeamEnd(g,W,H,X,Y,16));
        }
    }
}
