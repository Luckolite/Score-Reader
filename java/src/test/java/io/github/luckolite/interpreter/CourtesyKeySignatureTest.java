// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Synthetic line-ending courtesy signatures, with no score-derived pixels. */
public final class CourtesyKeySignatureTest {
    private JoinedSignatureSharpTest page(boolean doubleBar, boolean nextRow) {
        var f = new JoinedSignatureSharpTest();
        f.row(100, 0, 0, false);
        var m = f.measures.get(0);
        f.measures.set(
                0,
                new MeasureRegion(
                        m.left(), 500f / JoinedSignatureSharpTest.W, m.top(), m.bottom()));
        for (int y = 100; y <= 164; y++)
            for (int x : doubleBar ? new int[] {490, 491, 497, 498} : new int[] {497, 498})
                f.ink(x, y, 1);
        if (nextRow) f.row(310, 0, 0, false);
        return f;
    }

    private void natural(JoinedSignatureSharpTest f, int x, int y) {
        for (int yy = y - 22; yy <= y + 9; yy++)
            for (int xx = x - 5; xx <= x - 4; xx++) f.ink(xx, yy, 3);
        for (int yy = y - 9; yy <= y + 22; yy++)
            for (int xx = x + 4; xx <= x + 5; xx++) f.ink(xx, yy, 3);
        for (int cy : new int[] {y - 8, y + 8})
            for (int yy = cy - 1; yy <= cy + 1; yy++)
                for (int xx = x - 4; xx <= x + 4; xx++) f.ink(xx, yy, 3);
    }

    @Test
    public void completeCourtesySharpsApplyToNextRow() {
        var f = page(true, true);
        f.sharp(518, 100);
        f.sharp(539, 124);
        assertEquals(List.of(2), f.keys());
    }

    @Test
    public void courtesyEvidenceOutweighsDamagedRepeatedHeader() {
        var f = page(true, true);
        f.sharp(518, 100);
        f.sharp(539, 124);
        f.sharp(80, 310);
        assertEquals(List.of(2), f.keys());
    }

    @Test
    public void courtesyNaturalWithoutPriorRemainsUnqualified() {
        var f = page(true, true);
        natural(f, 518, 132);
        assertEquals(List.of(), f.keys());
    }

    @Test
    public void singleBarDoesNotEstablishCourtesyContext() {
        var f = page(false, true);
        f.sharp(518, 100);
        f.sharp(539, 124);
        assertEquals(List.of(), f.keys());
    }

    @Test
    public void wrongSharpPitchOrderIsNotAKey() {
        var f = page(true, true);
        f.sharp(518, 100);
        f.sharp(539, 108);
        assertEquals(List.of(), f.keys());
    }

    @Test
    public void pageEndDoesNotMoveCourtesyIntoPreviousMusic() {
        var f = page(true, false);
        f.sharp(518, 100);
        f.sharp(539, 124);
        assertEquals(List.of(), f.keys());
    }

    @Test
    public void missingCompleteSharpStrokesAreNotEnough() {
        var f = page(true, true);
        for (int y = 80; y < 125; y++) for (int x : new int[] {513, 514, 522, 523}) f.ink(x, y, 3);
        assertEquals(List.of(), f.keys());
    }

    @Test
    public void noInputMaskIsChanged() {
        var f = page(true, true);
        f.sharp(518, 100);
        f.sharp(539, 124);
        var g = f.gray.clone();
        var l = f.labels.clone();
        f.keys();
        assertArrayEquals(g, f.gray);
        assertArrayEquals(l, f.labels);
    }

    private List<Integer> pairedTail(int first, int lowerOffset, boolean complete) {
        var f = new JoinedSignatureSharpTest();
        for (int top : new int[] {100, 260}) {
            f.row(top, 2, 0, false);
            for (int y = top; y <= top + 64; y++)
                for (int x : new int[] {505, 506, 512, 513}) f.ink(x, y, 1);
            int x = first + (top == 100 ? 0 : lowerOffset);
            natural(f, x, top);
            if (complete || top == 100) natural(f, x + 20, top + 24);
        }
        f.measures.clear();
        f.measures.add(new MeasureRegion(180f / JoinedSignatureSharpTest.W,
                500f / JoinedSignatureSharpTest.W, 65f / JoinedSignatureSharpTest.H,
                359f / JoinedSignatureSharpTest.H));
        f.row(490, 0, 0, false);
        return f.keys();
    }

    @Test
    public void paddedEndMeasuresCancellationFromPrintedDoubleBar() {
        assertEquals(List.of(2, 0), pairedTail(538, 0, true));
    }

    @Test
    public void paddedEndNeedsBothAlignedCancellationsCloseToTheBar() {
        assertEquals(List.of(2), pairedTail(538, 0, false));
        assertEquals(List.of(2), pairedTail(549, 0, true));
        assertEquals(List.of(2), pairedTail(533, 10, true));
    }

    private List<Integer> inlinePair(boolean dissent, boolean bar, int pitchOffset) {
        var f = new JoinedSignatureSharpTest();
        int w = JoinedSignatureSharpTest.W, h = JoinedSignatureSharpTest.H;
        for (int top : new int[] {100, 260}) {
            f.row(top, 2, 0, false);
            if (bar) for (int y = top; y <= top + 64; y++)
                for (int x = 398; x <= 400; x++) f.ink(x, y, 1);
            natural(f, 439, top + 24);
            for (int y = top - 16; y <= top + 38; y++)
                for (int x = 342; x <= 358; x++)
                    if (f.labels[y * w + x] == 1 || f.labels[y * w + x] == 2)
                        f.ink(x + 170, y, f.labels[y * w + x]);
        }
        // Only the semantic mask mistakes the first natural for a sharp.
        byte[] before = f.labels.clone();
        byte[] empty = f.gray.clone();
        for (int top : new int[] {100, 260}) natural(f, 418, top + pitchOffset);
        byte[] paper = f.gray.clone();
        System.arraycopy(before, 0, f.labels, 0, before.length);
        System.arraycopy(empty, 0, f.gray, 0, empty.length);
        for (int top : new int[] {100, 260}) f.sharp(418, top + pitchOffset);
        var regions = List.of(new MeasureRegion(180f/w, 400f/w, 65f/h, 359f/h),
                new MeasureRegion(400f/w, 620f/w, 65f/h, 359f/h));
        var keys = OmrScoreInterpreter.analyze(f.labels, paper, w, h, regions,
                dissent ? f.gray : paper).keyChanges();
        var result = new java.util.ArrayList<Integer>();
        for (var key : keys) result.add(key.fifths());
        return result;
    }

    @Test public void inlineCancellationRequiresPrintedEvidence() {
        assertEquals(List.of(2, 0), inlinePair(false, true, 0));
        assertEquals(List.of(2), inlinePair(true, true, 0));
        assertEquals(List.of(2), inlinePair(false, false, 0));
        assertEquals(List.of(2), inlinePair(false, true, 16));
    }

    private List<Integer> printedOnly(int damage) {
        var f = new JoinedSignatureSharpTest();
        int w = JoinedSignatureSharpTest.W, h = JoinedSignatureSharpTest.H;
        for (int top : new int[]{100, 260}) {
            f.row(top, 2, 0, false);
            for (int y = top; y <= top + 64; y++)
                for (int x = 390; x <= 392; x++) f.ink(x, y, 1);
            for (int y = top - 16; y <= top + 38; y++)
                for (int x = 342; x <= 358; x++)
                    if (f.labels[y*w+x] == 1 || f.labels[y*w+x] == 2)
                        f.ink(x + 110, y, f.labels[y*w+x]);
        }
        byte[] mask = f.labels.clone();
        for (int top : new int[]{100, 260}) {
            natural(f, 406, top);
            if (damage != 1 || top == 100) natural(f, 422, top + (damage == 2 ? 16 : 24));
            if (damage == 3) f.sharp(439, top);
        }
        var regions = List.of(new MeasureRegion(180f/w, 400f/w, 65f/h, 359f/h),
                new MeasureRegion(400f/w, 620f/w, 65f/h, 359f/h));
        byte[] source = f.gray.clone();
        if (damage == 4) for (int y = 80; y <= 150; y++)
            java.util.Arrays.fill(source, y*w+400, y*w+430, (byte) 255);
        var keys = OmrScoreInterpreter.analyze(mask, f.gray, w, h, regions, source).keyChanges();
        var result = new java.util.ArrayList<Integer>();
        for (var key : keys) result.add(key.fifths());
        return result;
    }

    @Test public void missingMaskRequiresBothCompleteCancellations() {
        assertEquals(List.of(2, 0), printedOnly(0));
        for (int damage = 1; damage <= 4; damage++)
            assertEquals(List.of(2), printedOnly(damage));
    }

    private List<Integer> disputedPair(boolean flatSource) {
        var f = new JoinedSignatureSharpTest();
        int w = JoinedSignatureSharpTest.W, h = JoinedSignatureSharpTest.H;
        for (int top : new int[]{100, 260}) {
            f.row(top, 0, 0, false);
            for (int y = top; y <= top + 64; y++)
                for (int x = 390; x <= 392; x++) f.ink(x, y, 1);
            for (int y = top - 16; y <= top + 38; y++)
                for (int x = 342; x <= 358; x++)
                    if (f.labels[y*w+x] == 1 || f.labels[y*w+x] == 2)
                        f.ink(x + 110, y, f.labels[y*w+x]);
        }
        // The mask drops one natural's internal strokes and labels
        // the opposite staff as two flats. Preserve both source versions.
        byte[] baseline = f.gray.clone();
        for (int top : new int[]{100, 260}) {
            natural(f, 406, top);
            natural(f, 422, top + 24);
        }
        byte[] paper = f.gray.clone();
        for (int y = 73; y <= 130; y++) java.util.Arrays.fill(f.labels, y*w+399, y*w+414, (byte) 0);
        for (int y = 80; y <= 120; y++) java.util.Arrays.fill(f.labels, y*w+403, y*w+409, (byte) 3);
        for (int y = 230; y <= 315; y++) java.util.Arrays.fill(f.labels, y*w+399, y*w+434, (byte) 0);
        System.arraycopy(baseline,230*w,f.gray,230*w,86*w);
        for (int i = 0; i < 2; i++) {
            int x=400+i*16, y=270+i*24;
            for (int yy = y - 28; yy <= y + 7; yy++)
                for (int xx = x; xx <= x + 2; xx++) f.ink(xx, yy, 3);
            for (int yy = y - 7; yy <= y + 7; yy++)
                for (int xx = x + 2; xx <= x + 12; xx++) {
                    double v = Math.pow((xx - x - 3) / 9d, 2) + Math.pow((yy - y) / 7d, 2);
                    if (v <= 1 && v >= .35) f.ink(xx, yy, 3);
                }
        }
        var regions = List.of(new MeasureRegion(180f/w, 400f/w, 65f/h, 359f/h),
                new MeasureRegion(400f/w, 620f/w, 65f/h, 359f/h));
        var keys = OmrScoreInterpreter.analyze(f.labels, paper, w, h, regions, flatSource ? f.gray : paper).keyChanges();
        var result = new java.util.ArrayList<Integer>();
        for (var key : keys) result.add(key.fifths());
        return result;
    }

    @Test public void disputedNaturalPair() {
        assertEquals(List.of(), disputedPair(false));
        assertEquals(List.of(-2), disputedPair(true));
    }

    private List<Integer> tallMixed(int height, boolean missingSource) {
        var f = new JoinedSignatureSharpTest();
        int w = JoinedSignatureSharpTest.W, h = JoinedSignatureSharpTest.H;
        for (int top : new int[]{100, 260}) {
            f.row(top, 1, 0, false);
            for (int y = top; y <= top + 64; y++)
                for (int x = 390; x <= 392; x++) f.ink(x, y, 1);
            for (int y = top - 16; y <= top + 38; y++)
                for (int x = 342; x <= 358; x++)
                    if (f.labels[y*w+x] == 1 || f.labels[y*w+x] == 2)
                        f.ink(x + 110, y, f.labels[y*w+x]);
        }
        byte[] before = f.gray.clone();
        for (int top : new int[] {100, 260}) {
            for (int y = -height; y <= 11; y++)
                for (int x = 400; x <= 402; x++) f.ink(x, top + y, 3);
            for (int y = -11; y <= height; y++)
                for (int x = 411; x <= 413; x++) f.ink(x, top + y, 3);
            for (int y : new int[] {top - 8, top + 8})
                for (int dy = -1; dy <= 1; dy++)
                    for (int x = 401; x <= 412; x++) f.ink(x, y + dy, 3);
            for (int y = top + 4; y <= top + 39; y++)
                for (int x = 418; x <= 420; x++) f.ink(x, y, 3);
            for (int y = -7; y <= 7; y++)
                for (int x = 420; x <= 430; x++) {
                    double r = Math.pow((x - 421) / 9d, 2) + Math.pow(y / 7d, 2);
                    if (r <= 1 && r >= .35) f.ink(x, top + 32 + y, 3);
                }
        }
        var regions = List.of(new MeasureRegion(180f/w, 400f/w, 65f/h, 359f/h),
                new MeasureRegion(400f/w, 620f/w, 65f/h, 359f/h));
        var keys = OmrScoreInterpreter.analyze(f.labels, f.gray, w, h, regions,
                missingSource ? before : f.gray).keyChanges();
        var result = new java.util.ArrayList<Integer>();
        for (var key : keys) result.add(key.fifths());
        return result;
    }

    @Test public void tallNaturalBeforeFlat() {
        assertEquals(List.of(1, -1), tallMixed(22, false));
        assertEquals(List.of(1, -1), tallMixed(30, false));
        assertNotEquals(List.of(1, -1), tallMixed(30, true));
        assertNotEquals(List.of(1, -1), tallMixed(35, false));
    }


    private List<Integer> cancelledDyad(boolean both, boolean correctPitch, boolean intact) {
        var f = new JoinedSignatureSharpTest();
        int w = JoinedSignatureSharpTest.W, h = JoinedSignatureSharpTest.H;
        for (int top : new int[]{100, 260}) {
            f.row(top, 1, 0, false);
            for (int y = top; y <= top + 64; y++)
                for (int x = 390; x <= 392; x++) f.ink(x, y, 1);
            for (int i = 0; i < 2; i++) {
                int x = 434 + 8*i, p = top + 40 - 32*i;
                for (int y = -28; y <= 7; y++)
                    for (int dx = 0; dx <= 2; dx++) f.ink(x + dx, p + y, 3);
                for (int y = -7; y <= 7; y++)
                    for (int dx = 2; dx <= 12; dx++) {
                        double r = Math.pow((dx - 3) / 9d, 2) + Math.pow(y / 7d, 2);
                        if (r <= 1 && r >= .35) f.ink(x + dx, p + y, 3);
                    }
                if (both || i == 0 || top == 100)
                    for (int y = -7; y <= 7; y++)
                        for (int dx = -10; dx <= 10; dx++)
                            if (dx*dx/100d + y*y/49d <= 1) f.ink(469 + dx, p + y, 2);
            }
            for (int y = top - 16; y <= top + 40; y++) f.ink(479, y, 1);
        }
        byte[] before = f.gray.clone();
        for (int top : new int[]{100, 260}) natural(f, 406, top + (correctPitch ? 0 : 16));
        var regions = List.of(new MeasureRegion(180f/w, 400f/w, 65f/h, 359f/h),
                new MeasureRegion(400f/w, 620f/w, 65f/h, 359f/h));
        var keys = OmrScoreInterpreter.analyze(f.labels, f.gray, w, h, regions,
                intact ? f.gray : before).keyChanges();
        var result = new java.util.ArrayList<Integer>();
        for (var key : keys) result.add(key.fifths());
        return result;
    }

    @Test public void cancellationBeforeLocalDyadsRequiresBothPrintedOwners() {
        assertEquals(List.of(1, 0), cancelledDyad(true, true, true));
        assertNotEquals(List.of(1, 0), cancelledDyad(false, true, true));
        assertNotEquals(List.of(1, 0), cancelledDyad(true, false, true));
        assertNotEquals(List.of(1, 0), cancelledDyad(true, true, false));
    }
}
