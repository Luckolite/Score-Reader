// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ShallowLedgerRunTest {
    private static byte[] white() {
        byte[] ink = new byte[160 * 110];
        Arrays.fill(ink, (byte) 255);
        return ink;
    }

    private static void stroke(byte[] ink, int x, int y, int width, int height) {
        for (int j = y; j < y + height; j++) Arrays.fill(ink, j * 160 + x, j * 160 + x + width, (byte) 0);
    }

    @Test public void isolatedDotIsNotScript() {
        byte[] ink = white();
        stroke(ink, 38, 43, 4, 5);
        assertFalse(ShallowLedgerRun.letter(ink, 160, 110, 25, 48, 10));
        stroke(ink, 38, 43, 14, 5);
        assertTrue(ShallowLedgerRun.letter(ink, 160, 110, 25, 48, 10));
    }

    @Test public void thinRuleDoesNotBridgeStems() {
        byte[] ink = white();
        var a = new ShallowLedgerRun.Head(32, 25, 11, 45);
        var b = new ShallowLedgerRun.Head(94, 24, 11, 45);
        stroke(ink, 32, 65, 62, 2);
        assertNull(ShallowLedgerRun.beam(ink, 160, a, b, 10));
        stroke(ink, 32, 65, 62, 6);
        assertNotNull(ShallowLedgerRun.beam(ink, 160, a, b, 10));
    }

    @Test public void clippedAndMissingInkStayEmpty() {
        byte[] ink = white();
        assertNull(ShallowLedgerRun.read(ink, 160, 51, 65, 10, 155));
        assertNull(ShallowLedgerRun.read(ink, 160, 51, 41, 10, 155));
        assertTrue(ShallowLedgerRun.heads(ink, ink, ink, 1600, 110, 42, 10).isEmpty());
    }

    private static ScoreNoteEvent note(float x, int beam, int direction) {
        return new ScoreNoteEvent(0, x, 10, 0, 1, .25f, false, 0, beam,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beam == 0 ? 1 : 0).withStemDirection(direction);
    }

    @Test public void onlyAdjacentSingleOwnerAttacksQualify() {
        var a = new ScoreBeamSource.Anchor(0, 0);
        var b = new ScoreBeamSource.Anchor(0, 1);
        var columns = List.of(new ScoreBeamSource.Column(List.of(a)), new ScoreBeamSource.Column(List.of(b)));
        var group = new ScoreBeamSource.Group("pair", columns, List.of(1), List.of());
        var resolved = new ScoreBeamSource.ResolvedGroup(group, List.of(
                new ScoreBeamSource.ResolvedColumn(columns.get(0), List.of(0), false),
                new ScoreBeamSource.ResolvedColumn(columns.get(1), List.of(1), false)));
        var head = note(.12f, 1, -1);
        var tail = note(.78f, 0, -1);
        var row = List.of(head, note(.42f, 1, -1), tail);
        assertTrue(ShallowLedgerRun.connected(resolved, 0, row));
        assertFalse(ShallowLedgerRun.connected(resolved, 1, row));
        assertFalse(ShallowLedgerRun.connected(resolved, 0, List.of(head, note(.13f, 1, -1), tail)));
        assertFalse(ShallowLedgerRun.connected(resolved, 0, List.of(head, note(.42f, 1, 1), tail)));
    }
}
