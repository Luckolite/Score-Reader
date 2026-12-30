// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class SixteenthBeamRailAliasTest {
    private static final int WIDTH = 980, HEIGHT = 402;
    private static final int LEFT = 54, RIGHT = 898, FIRST = 100, ADVANCE = 51;
    private static final int UPPER = 156, LOWER = 212, TAIL = 276;
    private static final MeasureRegion BAR =
            new MeasureRegion(
                    LEFT / (float) WIDTH, RIGHT / (float) WIDTH, 136f / HEIGHT, 267.2f / HEIGHT);

    @Test
    public void completeOctaveRowDropsOnlyTheRailReading() {
        var notes = notes();
        var pixels = page();
        assertEquals(notes.subList(0, 32), resolve(notes, pixels, pixels, 4));
        assertEquals(notes, resolve(notes, pixels, pixels, 3));
    }

    @Test
    public void completeTripleTimeOctavesDropAStemlessThirdRailReading() {
        var notes = new ArrayList<>(notes().subList(0, 24));
        int alias = FIRST + ADVANCE * 3 / 2;
        notes.add(head(alias, TAIL - 8, 0, 3, 0));
        var printed = page();
        assertEquals(notes.subList(0, 24), resolve(notes, printed, printed, 3));
        assertEquals(notes, resolve(notes, printed, printed, 4));

        var independent = printed.clone();
        paint(independent, alias - 11, TAIL - 9, alias - 7, TAIL + 39, 0);
        assertEquals(notes, resolve(notes, independent, printed, 3));
        assertEquals(notes, resolve(notes, printed, independent, 3));
    }

    @Test
    public void missingRailOrIndependentShaftOnEitherPlaneKeepsTheReading() {
        var notes = notes();
        var printed = page();
        var broken = printed.clone();
        int alias = FIRST + ADVANCE * 3 / 2;
        paint(broken, alias - 9, 260, alias + 10, 281, 255);
        assertEquals(notes, resolve(notes, printed, broken, 4));
        assertEquals(notes, resolve(notes, broken, printed, 4));

        var independent = printed.clone();
        paint(independent, alias - 11, 263, alias - 7, 320, 0);
        assertEquals(notes, resolve(notes, printed, independent, 4));
        assertEquals(notes, resolve(notes, independent, printed, 4));
    }

    @Test
    public void reverseTraceBelongsToTheExistingRightOctaveShaft() {
        var notes = new ArrayList<>(notes().subList(0, 32));
        int x = FIRST + ADVANCE * 2 - 20;
        var phantom =
                new ScoreNoteEvent(
                                0,
                                (x - LEFT) / (float) (RIGHT - LEFT),
                                0,
                                0,
                                1,
                                (TAIL - 8) / (float) HEIGHT,
                                false,
                                0,
                                0,
                                ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                                ScoreNoteEvent.DURATION_QUARTER,
                                1,
                                0,
                                0,
                                ScoreNoteEvent.CLEF_TREBLE)
                        .withStemDirection(1);
        notes.add(phantom);
        var pixels = page();
        assertEquals(notes.subList(0, 32), resolve(notes, pixels, pixels, 4));

        var separate = pixels.clone();
        paint(separate, x - 11, TAIL - 10, x - 7, TAIL + 40, 0);
        assertEquals(notes, resolve(notes, pixels, separate, 4));
        assertEquals(notes, resolve(notes, separate, pixels, 4));
    }

    @Test
    public void monophonicAliasBorrowsTheRightShaftOnlyInsideBothPrintedRails() {
        int step = 35, noteY = 210, aliasX = FIRST + 11 * step - 16, aliasY = TAIL - 13;
        var notes = new ArrayList<ScoreNoteEvent>();
        var pixels = new byte[WIDTH * HEIGHT];
        Arrays.fill(pixels, (byte) 255);
        for (int i = 0; i < 5; i++) paint(pixels, LEFT, 164 + i * 16, RIGHT, 166 + i * 16, 0);
        for (int i = 0; i < 14; i++) {
            int x = FIRST + i * step;
            notes.add(head(x, noteY, 2, 2, -1));
            paint(pixels, x - 10, noteY + 1, x - 7, TAIL + 1, 0);
            oval(pixels, x, noteY);
        }
        int last = FIRST + 13 * step - 7;
        paint(pixels, FIRST - 10, TAIL - 7, last, TAIL + 1, 0);
        paint(pixels, FIRST - 10, TAIL - 20, last, TAIL - 11, 0);
        notes.add(head(aliasX, aliasY, 0, 1, 1));
        assertEquals(notes.subList(0, 14), resolveSharedShaft(notes, pixels, pixels));

        var separate = pixels.clone();
        paint(separate, aliasX + 12, noteY - 20, aliasX + 15, aliasY + 1, 0);
        assertEquals(notes, resolveSharedShaft(notes, pixels, separate));
        assertEquals(notes, resolveSharedShaft(notes, separate, pixels));

        var cut = pixels.clone();
        paint(cut, aliasX - 4, TAIL - 8, aliasX + 4, TAIL + 1, 255);
        assertEquals(notes, resolveSharedShaft(notes, pixels, cut));
        assertEquals(notes, resolveSharedShaft(notes, cut, pixels));
    }

    private static List<ScoreNoteEvent> resolveSharedShaft(
            List<ScoreNoteEvent> notes, byte[] decoded, byte[] original) {
        return SixteenthBeamRailAlias.removeSharedShaftAliases(
                notes, List.of(BAR), decoded, original, WIDTH, HEIGHT);
    }

    private static List<ScoreNoteEvent> resolve(
            List<ScoreNoteEvent> notes, byte[] decoded, byte[] original, int numerator) {
        return SixteenthBeamRailAlias.removeClosedOctaveAliases(
                notes,
                List.of(BAR),
                List.of(),
                new ScoreMeterChange(0, numerator, 4),
                decoded,
                original,
                WIDTH,
                HEIGHT);
    }

    private static List<ScoreNoteEvent> notes() {
        var rows = new ArrayList<ScoreNoteEvent>();
        for (int slot = 0; slot < 16; slot++) {
            int x = FIRST + slot * ADVANCE;
            rows.add(head(x, UPPER, 8, 2, -1));
            rows.add(head(x, LOWER, 1, 2, -1));
        }
        rows.add(head(FIRST + ADVANCE * 3 / 2, TAIL - 8, 0, 1, 0));
        return List.copyOf(rows);
    }

    private static ScoreNoteEvent head(int x, int y, int step, int beams, int direction) {
        return new ScoreNoteEvent(
                        0,
                        (x - LEFT) / (float) (RIGHT - LEFT),
                        step,
                        0,
                        1,
                        y / (float) HEIGHT,
                        false,
                        0,
                        beams,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                        0,
                        1,
                        0,
                        0,
                        ScoreNoteEvent.CLEF_TREBLE)
                .withStemDirection(direction);
    }

    private static byte[] page() {
        var pixels = new byte[WIDTH * HEIGHT];
        Arrays.fill(pixels, (byte) 255);
        for (int i = 0; i < 5; i++) paint(pixels, LEFT, 164 + i * 16, RIGHT, 166 + i * 16, 0);
        for (int slot = 0; slot < 16; slot++) {
            int x = FIRST + slot * ADVANCE;
            paint(pixels, x - 10, UPPER, x - 7, TAIL, 0);
            oval(pixels, x, UPPER);
            oval(pixels, x, LOWER);
            if (slot % 4 == 0) {
                int terminal = x + 3 * ADVANCE - 7;
                paint(pixels, x - 10, TAIL - 7, terminal, TAIL, 0);
                paint(pixels, x - 10, TAIL - 19, terminal, TAIL - 12, 0);
            }
        }
        return pixels;
    }

    private static void oval(byte[] pixels, int x, int y) {
        for (int dy = -5; dy <= 5; dy++) {
            int half = (int) Math.round(9 * Math.sqrt(1 - dy * dy / 36.0));
            paint(pixels, x - half, y + dy, x + half + 1, y + dy + 1, 0);
        }
    }

    private static void paint(byte[] pixels, int x0, int y0, int x1, int y1, int value) {
        for (int y = y0; y < y1; y++)
            Arrays.fill(pixels, y * WIDTH + x0, y * WIDTH + x1, (byte) value);
    }

    private static ScoreNoteEvent hookNote(int x, int step, int beams, int dots, int stem) {
        return new ScoreNoteEvent(0,(x-LEFT)/(float)(RIGHT-LEFT),step,2,4,(200-10f*step)/HEIGHT,
                false,dots,beams,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,beams==0 ? 1 : 0).withStemDirection(stem);
    }

    @Test public void backwardHookNeedsDottedPairShaftAndBeamOnBothRasters() {
        var g = new byte[WIDTH*HEIGHT];
        Arrays.fill(g,(byte)255);
        var blank = g.clone();
        paint(g,394,195,416,205,0);
        paint(g,414,150,416,222,0);
        var noRail = g.clone();
        paint(g,338,212,416,222,0);
        var left = hookNote(350,3,1,1,-1);
        var alias = hookNote(400,0,0,0,1);
        var right = hookNote(430,5,2,0,-1);
        var input = List.of(left,alias,right);
        var owners = new ArrayList<>(List.of(0,1,2));
        assertEquals(input,SixteenthBeamRailAlias.removeInteriorRails(input,owners,List.of(BAR),g,noRail,WIDTH,HEIGHT));
        assertEquals(input,SixteenthBeamRailAlias.removeInteriorRails(input,owners,List.of(BAR),blank,g,WIDTH,HEIGHT));
        var even = List.of(left.withoutAugmentationDots(),alias,right);
        assertEquals(even,SixteenthBeamRailAlias.removeInteriorRails(even,owners,List.of(BAR),g,g,WIDTH,HEIGHT));
        assertEquals(List.of(left,right),SixteenthBeamRailAlias.removeInteriorRails(input,owners,List.of(BAR),g,g,WIDTH,HEIGHT));
        assertEquals(List.of(0,2),owners);
    }
    private static List<ScoreNoteEvent> slopingPair(List<Integer> owners, int defect) {
        return slopingPair(owners, defect, 0);
    }

    private static List<ScoreNoteEvent> slopingPair(List<Integer> owners, int defect, int masked) {
        var ns = new ArrayList<ScoreNoteEvent>();
        byte[] raw = new byte[WIDTH * HEIGHT];
        Arrays.fill(raw, (byte) 241);
        for (int x : new int[] { 120, 380 }) {
            for (int y = 178; y <= 214; y++)
                if (x != 380 || defect != 1)
                    raw[y * WIDTH + x] = raw[y * WIDTH + x + 1] = 50;
            if (x != 380 || defect != 2)
                for (int y = 172; y <= 182; y++)
                    Arrays.fill(raw, y * WIDTH + x - 5, y * WIDTH + x + 6, (byte) 50);
            for (int dx = -3; dx <= 28; dx++) {
                int y = 214 - dx / 2;
                for (int dy = -4; dy <= 4; dy++) raw[(y + dy) * WIDTH + x + dx] = 50;
                if (x == 380 && defect == 3) raw[(y - 10) * WIDTH + x + dx] = 50;
            }
            if (x == 380 && defect == 4) raw[214 * WIDTH + x - 8] = 50;
            for (int step : new int[] {7, 1}) {
                float pos = (x - LEFT) / (float) (RIGHT - LEFT);
                ns.add(new ScoreNoteEvent(0, pos, step, 1, 3, (220 - 6 * step) / (float) HEIGHT,
                        false).withBeamAndStem(0, 0, 1));
                owners.add(owners.size());
            }
        }
        var tips = new ArrayList<SixteenthBeamRailAlias.Tip>();
        if (masked > 0) {
            ns.remove(3);
            owners.remove(3);
            var tip = new SixteenthBeamRailAlias.Tip(380, 214, 12, masked == 3 ? 0 : 1, 3);
            tips.add(tip);
            if (masked == 2 || masked == 4) {
                ns.remove(1);
                owners.remove(1);
                tips.add(masked == 4 ? tip : new SixteenthBeamRailAlias.Tip(120, 214, 12, 1, 3));
            }
        }
        return SixteenthBeamRailAlias.removeInteriorRails(ns, owners, List.of(BAR), raw, raw, WIDTH, HEIGHT, tips);
    }

    @Test public void twoIndependentTipsKeepUpperHeadAndOwner() {
        var owners = new ArrayList<Integer>();
        var notes = slopingPair(owners, 0);
        assertEquals(List.of(0, 2), owners);
        assertEquals(2, notes.size());
        for (var n : notes) {
            assertEquals(7, n.staffStep());
            assertEquals(1, n.beamCount());
            assertEquals(-1, n.stemDirection());
        }
    }

    @Test public void retainUnconfirmedTipsAndSecondRails() {
        for (int i = 1; i <= 4; i++) {
            var owners = new ArrayList<Integer>();
            assertEquals(4, slopingPair(owners, i).size());
            assertEquals(List.of(0, 1, 2, 3), owners);
        }
    }

    @Test public void previouslyRejectedTipsStillIdentifyBothShafts() {
        for (int masked : new int[] {1, 2}) {
            var owners = new ArrayList<Integer>();
            var notes = slopingPair(owners, 0, masked);
            assertEquals(List.of(0, 2), owners);
            assertEquals(2, notes.size());
            for (var n : notes) {
                assertEquals(1, n.beamCount());
                assertEquals(-1, n.stemDirection());
            }
        }
    }

    @Test public void missingShaftWrongStaffAndDuplicateEvidenceDoNotCorroborate() {
        for (int defect = 1; defect <= 4; defect++) {
            var owners = new ArrayList<Integer>();
            assertEquals(3, slopingPair(owners, defect, 1).size());
            assertEquals(List.of(0, 1, 2), owners);
        }
        var owners = new ArrayList<Integer>();
        assertEquals(3, slopingPair(owners, 0, 3).size());
        for (var n : slopingPair(new ArrayList<>(), 0, 4)) assertEquals(0, n.beamCount());
    }
}
