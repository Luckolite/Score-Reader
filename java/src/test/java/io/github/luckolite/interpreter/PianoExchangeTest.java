// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class PianoExchangeTest {
    private static final int W = 320, H = 340;
    private static final List<MeasureRegion> BARS = List.of(new MeasureRegion(0, 1, 0, 1));
    private static final List<SixteenthRestDetector.Staff> STAFFS = List.of(
            new SixteenthRestDetector.Staff(40, 120, 20, 0, 2),
            new SixteenthRestDetector.Staff(200, 280, 20, 1, 2));
    private static final List<ScoreRestEvent> RESTS = List.of(
            new ScoreRestEvent(0, .12f, 80f/H, 55f/H, 0, 2, 1),
            new ScoreRestEvent(0, .55f, 240f/H, 32f/H, 1, 2, .5));
    private static final ScoreNoteEvent BULB = new ScoreNoteEvent(0, 119f/W, 5, 0, 2,
            69f/H, false, 0, 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0);

    private static List<ScoreNoteEvent> notes() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 6; i++)
            notes.add(new ScoreNoteEvent(0, (40 + i * 44f)/W, 4, i < 3 ? 1 : 0, 2,
                    (i < 3 ? 240f : 80f)/H, false, 0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0));
        return notes;
    }

    private static byte[] page() {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int y = 67; y <= 75; y++) Arrays.fill(ink, y * W + 115, y * W + 136, (byte) 0);
        for (int y = 76; y <= 96; y++) {
            int c = 128 + Math.round(4 - .35f * (y - 80));
            Arrays.fill(ink, y * W + c - 2, y * W + c + 3, (byte) 0);
        }
        return ink;
    }

    @Test public void restoreMissingEighthAndRetireOnlyItsFalseHead() {
        var notes = notes();
        var restored = PrintedEighthRestRecovery.exchanges(notes, RESTS, BARS, STAFFS, page(), page(), W, H);
        assertEquals(1, restored.size());
        assertNull(restored.get(0).alias());
        assertEquals(.5, restored.get(0).rest().durationBeats(), 0);
        notes.add(BULB);
        var replaced = PrintedEighthRestRecovery.exchanges(notes, RESTS, BARS, STAFFS, page(), page(), W, H);
        assertSame(BULB, replaced.get(0).alias());
        var occupied = new ArrayList<>(RESTS);
        occupied.add(restored.get(0).rest());
        assertTrue(PrintedEighthRestRecovery.exchanges(notes, occupied, BARS, STAFFS, page(), page(), W, H).isEmpty());
    }

    @Test public void timingAloneCannotReplaceAFlaggedNote() {
        var notes = notes();
        notes.add(BULB);
        byte[] shaft = page(), missing = page();
        for (int y = 35; y <= 72; y++) shaft[y * W + 118] = 0;
        Arrays.fill(missing, W * 80, W * 96, (byte) 255);
        for (var bad : List.of(shaft, missing)) {
            assertTrue(PrintedEighthRestRecovery.exchanges(notes, RESTS, BARS, STAFFS, bad, page(), W, H).isEmpty());
            assertTrue(PrintedEighthRestRecovery.exchanges(notes, RESTS, BARS, STAFFS, page(), bad, W, H).isEmpty());
        }
        notes.remove(0);
        assertTrue(PrintedEighthRestRecovery.exchanges(notes, RESTS, BARS, STAFFS, page(), page(), W, H).isEmpty());
    }
}
