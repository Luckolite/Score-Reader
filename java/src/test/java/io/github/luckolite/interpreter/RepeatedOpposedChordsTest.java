// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RepeatedOpposedChordsTest {
    private static final int W = 420, H = 300;
    private final byte[] ink = new byte[W * H];
    private final List<CrossStaffBeamDetector.Head> heads = new ArrayList<>();
    private final List<ScoreNoteEvent> notes = new ArrayList<>();

    private void note(int x, int y, int staff, int step, int beams, int dots, int stem) {
        heads.add(new CrossStaffBeamDetector.Head(x, y, 20));
        notes.add(new ScoreNoteEvent(0, x / (float) W, step, staff, 2, y / (float) H, false, dots,
                beams, 2, beams == 0 ? 1 : 0, 1, 0, 0, staff == 0 ? ScoreNoteEvent.CLEF_TREBLE :
                ScoreNoteEvent.CLEF_UNKNOWN, false, 0, false, 0, 0, 1, stem, ScoreNoteEvent.Kind.PITCHED,
                ScoreNoteEvent.VisualSize.FULL, 0, null));
    }

    private void rect(int x, int y, int w, int h, int value) {
        for (int row = y; row < y + h; row++) Arrays.fill(ink, row * W + x, row * W + x + w, (byte) value);
    }

    public RepeatedOpposedChordsTest() {
        Arrays.fill(ink, (byte) 255);
        for (int x : new int[]{45, 205}) {
            note(x, 100, 0, 7, 1, 0, 1);
            note(x, 155, 0, 2, 1, 0, -1);
            note(x, 180, 0, 0, 1, 0, -1);
            note(x + 70, 78, 0, 9, 2, 1, 1);
            note(x + 70, 140, 0, 3, 1, 0, -1);
            note(x + 70, 190, 0, -1, 1, 0, -1);
            note(x + 70, 218, 0, -4, 1, 0, -1);
            note(x + 122, 90, 0, 8, 3, 0, 1);
            rect(x + 52, 204, 37, 5, 0);
            for (int dx = 0; dx <= 70; dx++)
                rect(x - 10 + dx, 230 + Math.round(.27f * dx), 1, 13, 0);
        }
        note(374, 100, 0, 7, 0, 0, 1);
        note(374, 155, 0, 2, 0, 0, -1);
        note(374, 180, 0, 0, 0, 0, -1);
    }

    private boolean recover(byte[] raw) {
        return CrossStaffBeamDetector.restoreRepeatedOpposedChords(notes, heads,
                java.util.stream.IntStream.range(0, notes.size()).boxed().toList(), ink, raw, W, H);
    }

    @Test public void twoBeamsAndBothLedgerRowsProveTheLowerVoice() {
        assertTrue(recover(ink.clone()));
        assertEquals(12, notes.stream().filter(n -> n.staffIndex() == 1).count());
        for (int i : new int[]{6, 14}) {
            assertEquals(9, notes.get(i).staffStep());
            assertEquals(1, notes.get(i).beamCount());
        }
        assertEquals(0, notes.get(18).followingRestBeats(), 0);
        assertEquals(1, notes.get(18).unbeamedDurationBeats(), 0);
    }

    @Test public void lostSecondLedgerOrBeamLeavesBothHandsAlone() {
        var original = List.copyOf(notes);
        byte[] raw = ink.clone();
        rect(250, 204, 45, 5, 255);
        assertFalse(recover(raw));
        assertEquals(original, notes);
        System.arraycopy(raw, 0, ink, 0, ink.length);
        rect(225, 222, 25, 45, 255);
        assertFalse(recover(raw));
        assertEquals(original, notes);
    }

    @Test public void dottedRestNeedsAnIsolatedDotAndAnAngledTail() {
        rect(91, 95, 14, 10, 0);
        rect(94, 102, 18, 6, 0);
        for (int y = 111; y < 129; y++) rect(110 - Math.round(.46f * (y - 100)), y, 5, 1, 0);
        assertFalse(LedgerPitchCorrection.dottedRestInk(ink, W, H, 100, 100, 20));
        rect(128, 98, 7, 7, 0);
        assertTrue(LedgerPitchCorrection.dottedRestInk(ink, W, H, 100, 100, 20));
        rect(90, 111, 26, 19, 255);
        assertFalse(LedgerPitchCorrection.dottedRestInk(ink, W, H, 100, 100, 20));
    }
}
