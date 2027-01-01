// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SquareAltoClefTest {
    private static final int W = 600, H = 480;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(40, 120, 20, 0, 3),
            new PlayingTechniqueDetector.Staff(196, 276, 20, 1, 3),
            new PlayingTechniqueDetector.Staff(330, 410, 20, 2, 3));
    private final byte[] g = new byte[W * H];

    private void ink(int x, int y, int width, int height) {
        for (int r = y; r < y + height; r++) Arrays.fill(g, r * W + x, r * W + x + width, (byte) 0);
    }

    private void header(int center) {
        Arrays.fill(g, (byte) 255);
        for (int i = -2; i <= 2; i++) ink(10, center + 20 * i - 1, 570, 3);
        ink(37, center - 40, 7, 81);
        ink(51, center - 40, 3, 81);
        for (int i : new int[]{-24, -8, 8, 24}) ink(52, center + i - 2, 18, 5);
        ink(68, center - 24, 2, 17);
        ink(68, center + 8, 2, 17);
    }

    private ScorePageInterpretation score(int endClef) {
        var a = new ScoreNoteEvent(0, .2f, 4, 1, 3, .5f, false, 0, 0, 2, 1);
        var b = new ScoreNoteEvent(0, .6f, 6, 1, 3, .45f, false, 0, 0, 2, 1);
        var c = new ScoreNoteEvent(0, .6f, 3, 0, 3, .15f, false, 0, 0, 2, 1);
        return new ScorePageInterpretation(List.of(new MeasureRegion(.25f, .95f, .04f, .95f)),
                List.of(a, b.withClef(endClef), c));
    }

    private ScorePageInterpretation read(ScorePageInterpretation p) {
        return SquareAltoClef.apply(p, g, W, H, STAFFS);
    }

    @Test public void shiftedLocalRulesAffectOnlyTheUnassignedRow() {
        header(240);
        var p = score(ScoreNoteEvent.CLEF_UNKNOWN);
        var q = read(p);
        assertEquals(ScoreNoteEvent.CLEF_ALTO, q.notes().get(0).clefBottomDiatonic());
        assertEquals(ScoreNoteEvent.CLEF_ALTO, q.notes().get(1).clefBottomDiatonic());
        assertEquals(p.notes().get(2), q.notes().get(2));
        assertSame(q, read(q));
    }

    @Test public void preserveExplicitClefsAndRejectTenorPosition() {
        header(236);
        var p = score(ScoreNoteEvent.CLEF_BASS);
        assertSame(p, read(p));
        header(216);
        var q = score(ScoreNoteEvent.CLEF_UNKNOWN);
        assertSame(q, read(q));
    }

    @Test public void aSolidBlockOrSingleSpineCannotSupplyASecondSpine() {
        var p = score(ScoreNoteEvent.CLEF_UNKNOWN);
        header(236);
        ink(37, 196, 32, 81);
        assertSame(p, read(p));
        header(236);
        for (int y = 196; y <= 276; y++) Arrays.fill(g, y * W + 51, y * W + 54, (byte) 255);
        assertSame(p, read(p));
        assertFalse(SquareAltoClef.marked(g, W, H, 150, 42, 20));
    }

    private void oldStyle(int center) {
        Arrays.fill(g, (byte) 255);
        ink(11, 40, 4, 370);
        for (int i = -2; i <= 2; i++) ink(14, 235 + 20 * i, 570, 3);
        ink(30, center - 34, 8, 69);
        for (int sign = -1; sign <= 1; sign += 2) {
            ink(38, center + sign * 10 - 2, 22, 5);
            ink(54, center + sign * 20 - 10, 5, 21);
            ink(54, center + sign * 30 - 2, 13, 5);
        }
    }

    @Test public void pairedLobesAtInitialRuleResolveUniformBassButRespectChanges() {
        oldStyle(236);
        var p = score(ScoreNoteEvent.CLEF_BASS);
        assertSame(p, read(p));
        var q = new ScorePageInterpretation(p.measures(), List.of(
                p.notes().get(0).withClef(ScoreNoteEvent.CLEF_BASS), p.notes().get(1), p.notes().get(2)));
        assertEquals(ScoreNoteEvent.CLEF_ALTO, read(q).notes().get(0).clefBottomDiatonic());
        oldStyle(216);
        assertSame(q, read(q));
        oldStyle(236);
        ink(30, 185, 9, 23);
        assertSame(q, read(q));
    }

    @Test public void matchingHighLoopsAndTailsRequireBothProjections() {
        Arrays.fill(g, (byte) 255);
        ink(11, 40, 4, 370);
        for (int mid : new int[]{80, 236}) {
            ink(40, mid - 60, 10, 124);
            ink(30, mid - 55, 14, 24);
            ink(26, mid, 28, 32);
        }
        assertEquals(ScoreNoteEvent.CLEF_TREBLE,
                SquareAltoClef.historical(g, W, H, 150, 236, 20, STAFFS.get(0)));
        for (int y = 280; y < 300; y++) Arrays.fill(g, y * W + 20, y * W + 60, (byte) 255);
        assertEquals(ScoreNoteEvent.CLEF_UNKNOWN,
                SquareAltoClef.historical(g, W, H, 150, 236, 20, STAFFS.get(0)));
    }

    @Test public void localStaffRulesRecoverAnOffsetClefButNotAShiftedSign() {
        oldStyle(248);
        for (int y = 186; y <= 286; y++) Arrays.fill(g, y * W + 16, y * W + 100, (byte) 255);
        for (int i = -2; i <= 2; i++) ink(15, 247 + 20 * i, 100, 3);
        ink(32, 210, 9, 77);
        ink(47, 210, 2, 77);
        for (int sign = -1; sign <= 1; sign += 2) {
            ink(48, 248 + sign * 10 - 2, 20, 5);
            ink(65, 248 + sign * 21 - 12, 6, 25);
            ink(62, 248 + sign * 30 - 2, 13, 5);
        }
        assertEquals(ScoreNoteEvent.CLEF_ALTO,
                SquareAltoClef.historical(g, W, H, 150, 236, 20, null));
        assertEquals(ScoreNoteEvent.CLEF_UNKNOWN,
                SquareAltoClef.historical(g, W, H, 150, 218, 20, null));
    }

    @Test public void aRepeatedClefCanDriftAcrossScannedRows() {
        Arrays.fill(g, (byte) 255);
        ink(11, 40, 4, 370);
        for (int mid : new int[]{78, 236}) {
            int offset = mid == 78 ? 4 : 0;
            ink(40 + offset, mid - 60, 10, 124);
            ink(30 + offset, mid - 55, 14, 24);
            ink(26 + offset, mid, 28, 32);
        }
        assertEquals(ScoreNoteEvent.CLEF_TREBLE,
                SquareAltoClef.historical(g, W, H, 150, 236, 20, STAFFS.get(0)));
        assertEquals(ScoreNoteEvent.CLEF_UNKNOWN,
                SquareAltoClef.historical(g, W, H, 150, 236, 20, null));
    }

    @Test public void refitNeedsFiveEvenlySpacedLocalRules() {
        Arrays.fill(g, (byte)255);
        for (int i=-2;i<=2;i++) ink(20,231+i*21,155,3);
        assertArrayEquals(new float[]{232,21}, SquareAltoClef.localRules(g,W,H,185,243,20),0);
        ink(20,199,155,2);
        assertNull(SquareAltoClef.localRules(g,W,H,185,243,20));
        assertNull(SquareAltoClef.localRules(g,W,H,30,243,20));
    }

    @Test public void clippedBracketNeedsContinuousFullHeightInk() {
        oldStyle(236);
        for (int y = 0; y < H; y++) System.arraycopy(g, y * W + 15, g, y * W + 23, 63);
        ink(0, 80, 12, 280);
        assertEquals(ScoreNoteEvent.CLEF_ALTO, SquareAltoClef.historical(g, W, H, 41, 236, 20, null));
        for (int y = 80; y < 360; y++) Arrays.fill(g, y * W + 3, y * W + 11, (byte) 255);
        assertEquals(ScoreNoteEvent.CLEF_UNKNOWN, SquareAltoClef.historical(g, W, H, 41, 236, 20, null));
    }

    @Test public void onlyTheGrayFringeMayDisagreeBetweenRepeatedLoops() {
        int[][] rectangles = {{39,-61,7,124}, {31,-55,4,40}, {31,-57,15,6}, {27,-12,5,38},
                {27,23,27,6}, {49,1,4,26}, {34,-4,20,7}, {32,54,13,6}};
        for (int shade : new int[]{138, 80}) {
            Arrays.fill(g, (byte) 255);
            ink(11, 40, 4, 370);
            for (var b : rectangles)
                for (int y = 78 + b[1]; y < 82 + b[1] + b[3]; y++)
                    Arrays.fill(g, y * W + b[0] - 2, y * W + b[0] + b[2] + 2, (byte) shade);
            for (int mid : new int[]{80, 236})
                for (var b : rectangles) ink(b[0], mid + b[1], b[2], b[3]);
            assertEquals(shade == 138 ? ScoreNoteEvent.CLEF_TREBLE : ScoreNoteEvent.CLEF_UNKNOWN,
                    SquareAltoClef.historical(g, W, H, 150, 236, 20, STAFFS.get(0)));
        }
    }

    @Test public void distantSharpNeedsItsOwnCrossbarsAndThePrecedingAltoClef() {
        oldStyle(236);
        ink(116, 181, 5, 51);
        ink(128, 181, 5, 51);
        assertFalse(SquareAltoClef.openingSharp(g, W, H, 54, 276, 20, 124, 180));
        ink(112, 197, 24, 6);
        ink(112, 211, 24, 6);
        assertTrue(SquareAltoClef.openingSharp(g, W, H, 54, 276, 20, 124, 180));
        assertFalse(SquareAltoClef.openingSharp(g, W, H, 54, 276, 20, 124, 150));
        for (int y = 0; y < H; y++) Arrays.fill(g, y * W, y * W + 72, (byte) 255);
        assertFalse(SquareAltoClef.openingSharp(g, W, H, 54, 276, 20, 124, 180));
    }

    @Test public void systemOpeningDistinguishesTwoCPositionsAndConflictingImages() {
        oldStyle(236);
        byte[] alto = g.clone();
        oldStyle(216);
        byte[] tenor = g.clone();
        assertEquals(ScoreNoteEvent.CLEF_ALTO,
                SquareAltoClef.innerOpening(alto, alto.clone(), W, H, 150, 276, 20));
        assertEquals(ScoreNoteEvent.CLEF_TENOR,
                SquareAltoClef.innerOpening(tenor, tenor.clone(), W, H, 150, 276, 20));
        assertEquals(ScoreNoteEvent.CLEF_UNKNOWN,
                SquareAltoClef.innerOpening(alto, tenor, W, H, 150, 276, 20));
        assertEquals(ScoreNoteEvent.CLEF_UNKNOWN,
                SquareAltoClef.innerOpening(alto, alto.clone(), W, H, 20, 276, 20));
    }

    @Test public void followsLeaningSpinesOnlyWhenBothRastersAgree() {
        header(236);
        byte[] tilted = new byte[g.length];
        Arrays.fill(tilted, (byte) 255);
        for (int y = 180; y < 290; y++) {
            int shift = Math.round((y - 236) * .07f);
            System.arraycopy(g, y * W + 10, tilted, y * W + 10 + shift, W - 20);
        }
        assertTrue(SquareAltoClef.besideAlto(tilted, tilted.clone(), W, H, 109, 276, 20));
        assertFalse(SquareAltoClef.besideAlto(tilted, tilted, W, H, 109, 276, 20));
        assertFalse(SquareAltoClef.besideAlto(tilted, tilted.clone(), W, H, 145, 276, 20));
        assertFalse(SquareAltoClef.besideAlto(tilted, tilted.clone(), W, H, 75, 276, 20));
        assertTrue(SquareAltoClef.slantedAlto(tilted, tilted.clone(), W, H, 180, 276, 20));
        Arrays.fill(g, (byte) 255);
        assertFalse(SquareAltoClef.slantedAlto(tilted, g, W, H, 180, 276, 20));
        assertFalse(SquareAltoClef.slantedAlto(tilted, tilted.clone(), W, H, 180, 296, 20));
    }
}
