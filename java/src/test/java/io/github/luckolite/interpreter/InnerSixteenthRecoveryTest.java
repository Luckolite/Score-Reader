// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import org.junit.Test;

public final class InnerSixteenthRecoveryTest {
    private static final int W = 400, H = 420;
    private static final MeasureRegion BAR = new MeasureRegion(0, 1, 0, 360f / H);
    private final byte[] page = new byte[W * H];
    private final ArrayList<ScoreNoteEvent> notes = new ArrayList<>();

    private void box(int x, int y, int w, int h) {
        for (int row = y; row < y + h; row++) Arrays.fill(page, row * W + x, row * W + x + w, (byte) 0);
    }

    private ScoreNoteEvent note(int x, int step, int stem) {
        return new ScoreNoteEvent(0, x / (float) W, step, 0, 2, (100 - 10 * step) / (float) H,
                false, 0, stem < 0 ? 2 : 0, 2, stem < 0 ? 0 : 1, 1, 0, 0, 30,
                false, 0, false, 0, 0, 1).withStemDirection(stem);
    }

    private void draw(boolean cross) {
        Arrays.fill(page, (byte) 255);
        int[] steps = {2, 1, 2, 0, -1, -2, -1, -3};
        int[] xs = {36, 70, 104, 138, 200, 248, 280, 312};
        for (int i = 0; i < xs.length; i++) {
            int x = xs[i], y = 100 - steps[i] * 10;
            if (i == 2) notes.add(note(x, 5, 1));
            if (i != 5) notes.add(note(x, steps[i], -1));
            box(x - 9, y - 7, 19, 15);
            box(x - 10, y, 2, 192 - y);
        }
        for (int i : new int[] {0, 4})
            for (int rail : new int[] {172, 188}) box(xs[i] - 10, rail, xs[i + 3] - xs[i] + 1, 9);
        if (cross) {
            for (int i = -9; i <= 9; i++) {
                box(217 + i, 120 + i, 7, 1);
                box(217 - i, 120 + i, 7, 1);
            }
        } else {
            box(219, 100, 2, 43);
            box(227, 100, 2, 43);
            box(216, 111, 16, 5);
            box(216, 127, 16, 5);
        }
    }

    private ScoreNoteEvent recover(byte[] raw) {
        return InnerSixteenthRecovery.find(notes, BAR, page, raw, W, H);
    }

    @Test public void sharedHeadKeepsBothLengthsAndRequiresBothVoices() {
        var voice = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 8; i++) {
            int x = 32 + i * 47;
            voice.add(note(x, -1, -1));
            if (i == 0 || i == 4) voice.add(note(x, i == 0 ? -1 : 2, 1));
        }
        var clock = OpposedSixteenthVoice.sharedQuarters(voice);
        assertEquals(10, clock.size());
        assertEquals(.25, clock.get(voice.get(0)).duration(), 0);
        assertEquals(1, clock.get(voice.get(1)).duration(), 0);
        assertEquals(1, clock.get(voice.get(6)).onset(), 0);
        voice.set(1, voice.get(1).withStaffStep(0));
        assertTrue(OpposedSixteenthVoice.sharedQuarters(voice).isEmpty());
        voice.set(1, note(32, -1, 1));
        voice.set(3, voice.get(3).withBeamCount(1));
        assertTrue(OpposedSixteenthVoice.sharedQuarters(voice).isEmpty());
    }

    @Test public void returningSharpRequiresTheLedgerWingOnBothPlanes() {
        Arrays.fill(page, (byte) 235);
        for (int i = 0; i < 8; i++) notes.add(note(44 + i * 40, i == 2 ? -2 : -4, -1));
        var raised = notes.get(3).withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_SHARP)
                .withStaffStep(-5).withStemDirection(0);
        notes.set(3, raised);
        box(155, 132, 18, 16);
        box(150, 139, 14, 2);
        var raw = page.clone();
        assertTrue(InnerSixteenthRecovery.repeatsOnLedger(notes, BAR, page, raw, W, H));
        box(150, 133, 2, 14);
        assertFalse(InnerSixteenthRecovery.repeatsOnLedger(notes, BAR, page, raw, W, H));
    }

    @Test public void staffRulesAloneCannotSupplyASharp() {
        Arrays.fill(page, (byte) 230);
        for (int sign : new int[]{-1, 1}) {
            box(60, 100 + sign * 9 - 1, 80, 3);
            box(100 + sign * 4, 76, 1, 49);
        }
        assertFalse(PrintedAccidentalSpineRecovery.crossedRules(page, W, 100, 100, 20));
        Arrays.fill(page, (byte) 230);
        for (int sign : new int[]{-1, 1}) {
            box(60, 100 + sign * 9 - 1, 80, 3);
            box(100 + sign * 4, 76, 1, 8);
            box(100 + sign * 4, 116, 1, 8);
            box(95, 100 + sign * 9 + 3, 3, 3);
            box(103, 100 + sign * 9 - 5, 3, 3);
        }
        assertTrue(PrintedAccidentalSpineRecovery.crossedRules(page, W, 100, 100, 20));
        for (int y = 76; y < 84; y++) page[y * W + 104] = (byte) 230;
        assertFalse(PrintedAccidentalSpineRecovery.crossedRules(page, W, 100, 100, 20));
    }

    @Test public void restoresOneRaisedNeighborWithBothBeams() {
        draw(false);
        var head = recover(page.clone());
        assertNotNull(head);
        assertEquals(ScoreNoteEvent.ACCIDENTAL_SHARP, head.writtenAccidental());
        assertEquals(-2, head.staffStep());
        assertEquals(-1, head.stemDirection());
        assertEquals(2, head.beamCount());
        assertEquals(248, W * head.positionInMeasure(), 2);
        notes.add(6, head);
        assertNull(recover(page.clone()));
    }

    @Test public void distinguishesDoubleSharp() {
        draw(true);
        var head = recover(page.clone());
        assertNotNull(head);
        assertEquals(ScoreNoteEvent.ACCIDENTAL_DOUBLE_SHARP, head.writtenAccidental());
    }

    @Test public void requiresSignHeadAndRailsOnBothPlanes() {
        draw(true);
        for (int[] patch : new int[][] {{210, 110, 21, 21}, {238, 110, 21, 21}, {190, 188, 111, 9}}) {
            var raw = page.clone();
            for (int y = patch[1]; y < patch[1] + patch[3]; y++)
                Arrays.fill(raw, y * W + patch[0], y * W + patch[0] + patch[2], (byte) 255);
            assertNull(recover(raw));
        }
    }
}
