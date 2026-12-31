// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public class RepeatedQuarterRestTurnsTest {
    private static final int W = 200, H = 100;

    private static List<RepeatedQuarterRestTurns.Pair> read(boolean stem, boolean sameBar, int shift) {
        byte[] raw = new byte[W * H];
        Arrays.fill(raw, (byte) 232);
        var turns = new ArrayList<RepeatedQuarterRestTurns.Turn>();
        for (int i = 0; i < 2; i++) {
            int x = 50 + i * 100;
            for (int dy = -14; dy <= 14; dy++) {
                int center = x - Integer.signum(dy) * shift;
                for (int dx = -5; dx <= 5; dx++) raw[(50 + dy) * W + center + dx] = 55;
            }
            if (stem && i == 1) for (int y = 17; y < 66; y++)
                for (int dx = 8; dx < 11; dx++) raw[y * W + x + dx] = 40;
            for (int side : new int[]{1,-1}) {
                var note = new ScoreNoteEvent(sameBar ? 0 : i, .5f - side * .04f, 4 - side,
                        1, 2, .5f + .1f * side, false, 0);
                assertTrue(RepeatedQuarterRestTurns.possible(note, 100, 20, false));
                var natural = note.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL);
                assertFalse(RepeatedQuarterRestTurns.possible(natural, 100, 20, false));
                assertTrue(RepeatedQuarterRestTurns.possible(natural, 100, 20, true));
                assertFalse(RepeatedQuarterRestTurns.possible(note, 320, 20, false));
                turns.add(new RepeatedQuarterRestTurns.Turn(turns.size(), note,
                        x - side * 4, 50 + side * 10, 20));
            }
        }
        return RepeatedQuarterRestTurns.find(turns, List.of(), raw.clone(), raw, W, H);
    }

    @Test public void repeatedIsolatedTurnsOwnOneQuarterEach() {
        var result = read(false, false, 3);
        assertEquals(2, result.size());
        var rest = result.get(0).rest();
        assertEquals(1, rest.staffIndex());
        assertEquals(.5f, rest.positionInMeasure(), .001f);
        assertEquals(1, rest.durationBeats(), 0);
    }

    @Test public void stemStraightColumnAndSingleMeasureDoNotProveRests() {
        assertTrue(read(true, false, 3).isEmpty());
        assertTrue(read(false, false, 0).isEmpty());
        assertTrue(read(false, true, 3).isEmpty());
    }

    @Test public void boldReturnRequiresBothTurnsAndIsolatedToeOnBothPlanes() {
        byte[] plane = new byte[160 * 192];
        Arrays.fill(plane, (byte) 218);
        for (int i = -2; i <= 2; i++) {
            int at = (96 + i*16) * 160 + 80;
            Arrays.fill(plane, at - 56, at + 56, (byte) 55);
        }
        for (int dy = -16; dy <= 23; dy++) {
            int shift = dy < -4 ? -dy - 6 : dy < 8 ? dy/2 + 2 : dy < 15 ? 2 : -4;
            int radius = dy < -4 ? 6 : dy < 8 ? 3 : dy < 15 ? 9 : 3;
            int at = (96 + dy) * 160 + 80 + shift;
            Arrays.fill(plane, at - radius, at + radius + 1, (byte) 38);
        }
        assertEquals(96f, turn(plane, plane.clone()), 0f);
        assertTrue(Float.isNaN(turn(plane, plane)));
        byte[] noToe = plane.clone();
        Arrays.fill(noToe, 113 * 160, 122 * 160, (byte) 218);
        assertTrue(Float.isNaN(turn(plane, noToe)));
        var bars = List.of(new MeasureRegion(.1f, .9f, .15f, .85f));
        var staffs = List.of(new SixteenthRestDetector.Staff(64, 128, 16, 0, 1));
        var shortRest = new ScoreRestEvent(0, .5f, .5f, .24f, 0, 1, .25);
        var full = RepeatedQuarterRestTurns.printedDuration(shortRest, bars, staffs,
                plane, plane.clone(), 160, 192);
        assertEquals(new ScoreRestEvent(0, .5f, .5f, .24f, 0, 1, 1), full);
        assertSame(shortRest, RepeatedQuarterRestTurns.printedDuration(shortRest, bars, staffs,
                plane, noToe, 160, 192));
        var dotted = new ScoreRestEvent(0, .5f, .5f, .24f, 0, 1, .375);
        assertSame(dotted, RepeatedQuarterRestTurns.printedDuration(dotted, bars, staffs,
                plane, plane.clone(), 160, 192));
        var displaced = new ScoreRestEvent(0, .5f, 106f/192, .24f, 0, 1, .375);
        byte[] spur = plane.clone();
        for (int y = 91; y < 96; y++) Arrays.fill(spur, y*160+100, y*160+103, (byte) 40);
        assertSame(displaced, RepeatedQuarterRestTurns.printedDuration(displaced, bars, staffs,
                spur, plane, 160, 192));
        byte[] separate = spur.clone();
        Arrays.fill(separate, 94*160+100, 94*160+103, (byte) 218);
        assertSame(displaced, RepeatedQuarterRestTurns.printedDuration(displaced, bars, staffs,
                separate, separate.clone(), 160, 192));
        var recovered = RepeatedQuarterRestTurns.printedDuration(displaced, bars, staffs,
                spur, spur.clone(), 160, 192);
        assertEquals(1, recovered.durationBeats(), 0);
        assertEquals(.5f, recovered.pageY(), 0);
        byte[] stem = plane.clone();
        for (int y = 40; y <= 118; y++)
            Arrays.fill(stem, y * 160 + 89, y * 160 + 93, (byte) 38);
        assertTrue(Float.isNaN(turn(stem, stem.clone())));
        byte[] chord = plane.clone();
        for (int y = 77; y <= 114; y++)
            Arrays.fill(chord, y * 160 + 73, y * 160 + 86, (byte) 38);
        assertTrue(Float.isNaN(turn(chord, chord.clone())));
    }

    private static float turn(byte[] gray, byte[] raw) {
        return RepeatedQuarterRestTurns.printedTurn(gray, raw, 160, 192, 80, 112, 16, true);
    }

    @Test public void detachedDotOrExtendedStemCannotBeARuleFleck() {
        int width = 160, height = 200;
        byte[] gray = new byte[width * height];
        Arrays.fill(gray, (byte) 232);
        for (int y = 64; y <= 128; y += 16)
            for (int dy = -1; dy <= 1; dy++)
                Arrays.fill(gray, (y+dy)*width + 24, (y+dy)*width + 135, (byte) 50);
        for (int y = 130; y <= 138; y++)
            Arrays.fill(gray, y*width + 75, y*width + 86, (byte) 64);
        assertTrue(RepeatedQuarterRestTurns.hangingSpeck(gray, gray.clone(), width, height, 80, 134, 16));
        byte[] detached = gray.clone();
        Arrays.fill(detached, 131*width, 133*width, (byte) 232);
        assertFalse(RepeatedQuarterRestTurns.hangingSpeck(gray, detached, width, height, 80, 134, 16));
        for (int y = 134; y < 165; y++) gray[y*width+76] = 52;
        assertFalse(RepeatedQuarterRestTurns.hangingSpeck(gray, gray.clone(), width, height, 80, 134, 16));
    }

    @Test public void displacedRestNeedsBothBendsAndAnIndependentSource() {
        int w = 130, h = 150, x = 65, y = 85;
        byte[] raw = new byte[w*h];
        Arrays.fill(raw, (byte) 220);
        for (int dy = -32; dy <= 9; dy++) {
            int radius = dy < -24 ? 2 : dy < -14 ? 5 : dy < -6 ? 2 : dy <= 2 ? 7 : 2;
            int center = x + (dy < -24 ? 4 : dy < -14 ? 0 : dy < -6 ? 2 : dy <= 2 ? 0 : -4);
            int at = (y + dy)*w + center;
            Arrays.fill(raw, at - radius, at + radius + 1, (byte) 44);
        }
        for (int row = 36; row <= 100; row += 16)
            Arrays.fill(raw, row*w+10, row*w+120, (byte) 48);
        byte[] prepared = raw.clone();
        assertTrue(RepeatedQuarterRestTurns.offsetTurn(prepared, raw, w, h, x, y, 16));
        assertFalse(RepeatedQuarterRestTurns.offsetTurn(raw, raw, w, h, x, y, 16));
        assertFalse(RepeatedQuarterRestTurns.offsetTurn(prepared, raw, w, h, x, y, Float.NaN));
        assertFalse(RepeatedQuarterRestTurns.offsetTurn(prepared, raw, w, h, x, 3, 16));
        Arrays.fill(prepared, (y+3)*w, (y+12)*w, (byte) 230);
        assertFalse(RepeatedQuarterRestTurns.offsetTurn(prepared, raw, w, h, x, y, 16));
        prepared = raw.clone();
        for (int row = y-15; row <= y-6; row++)
            Arrays.fill(prepared, row*w+x-8, row*w+x+9, (byte) 48);
        assertFalse(RepeatedQuarterRestTurns.offsetTurn(prepared, raw, w, h, x, y, 16));
    }

    @Test public void ruleStainNeedsAnIndependentFleckBesideItsNarrowTip() {
        int w = 160, h = 200;
        byte[] ink = new byte[w*h];
        Arrays.fill(ink, (byte) 232);
        for (int y = 64; y <= 128; y += 16)
            for (int dy = -1; dy <= 1; dy++)
                Arrays.fill(ink, (y+dy)*w+24, (y+dy)*w+135, (byte) 50);
        for (int y = 130; y <= 144; y++)
            Arrays.fill(ink, y*w+74, y*w+87, (byte) 64);
        byte[] clean = ink.clone();
        for (int y = 141; y <= 144; y++)
            Arrays.fill(ink, y*w+57, y*w+62, (byte) 64);
        assertFalse(RepeatedQuarterRestTurns.pairedRuleFlecks(ink, ink.clone(), w,h,80,134,16));
        for (int y = 139; y <= 144; y++) {
            Arrays.fill(ink, y*w+74, y*w+87, (byte) 232);
            Arrays.fill(ink, y*w+79, y*w+83, (byte) 64);
        }
        assertTrue(RepeatedQuarterRestTurns.pairedRuleFlecks(ink, ink.clone(), w,h,80,134,16));
        assertFalse(RepeatedQuarterRestTurns.pairedRuleFlecks(ink, clean, w,h,80,134,16));
        for (int y = 130; y <= 165; y++) ink[y*w+81] = 30;
        assertFalse(RepeatedQuarterRestTurns.pairedRuleFlecks(ink, ink.clone(), w,h,80,134,16));
    }
}
