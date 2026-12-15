// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class JoinedRestChordTest {
    private static final int W = 400, H = 360;

    private static void line(byte[] page, int x, int y, int w, int h) {
        for (int j = y; j < y + h; j++) Arrays.fill(page, j * W + x, j * W + x + w, (byte) 0);
    }

    private static byte[] bracket(boolean hook, boolean curl) {
        byte[] page = new byte[W * H];
        Arrays.fill(page, (byte) 255);
        line(page, 72, 90, 80, 4);
        line(page, 72, 90, 3, 13);
        if (hook) line(page, 149, 90, 3, 13);
        line(page, 111, 94, 10, 7);
        line(page, 109, 101, 8, 4);
        line(page, 114, 105, 4, 7);
        if (curl) line(page, 104, 105, 4, 7);
        line(page, 105, 112, 10, 3);
        return page;
    }

    private static TripletRhythmDetector.Rhythm read(byte[] other, int direction) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 2; i++)
            notes.add(new ScoreNoteEvent(0, .36f, 9 - i * 4, 1, 2, (135f + i * 32) / H,
                    false, 0, 0, 2, 1, 1).withStemDirection(i == 0 ? -1 : direction).withLeadingRest(.5f));
        var rest = new ScoreRestEvent(0, .2f, .55f, .08f, 1, 2, .5);
        return TripletRhythmDetector.withRests(notes, List.of(rest),
                List.of(new MeasureRegion(0, 1, .1f, .9f)), bracket(true, true), other, W, H);
    }

    @Test public void scalesOneRestAndBothChordHeadsExactlyOnce() {
        var result = read(bracket(true, true), -1);
        assertEquals(1.0 / 3, result.rests().get(0).durationBeats(), .00001);
        for (var note : result.notes()) {
            assertEquals(1.0 / 3, note.leadingRestBeats(), .00001);
            assertEquals(3, note.tupletDivisor());
            assertEquals(2, note.tupletNormalNotes());
        }
    }

    @Test public void rejectsMissingHooksOpenStrokesAndOpposedVoices() {
        for (var result : List.of(read(bracket(false, true), -1), read(bracket(true, false), -1),
                read(bracket(true, true), 1))) {
            assertEquals(.5, result.rests().get(0).durationBeats(), 0);
            for (var note : result.notes()) assertEquals(1, note.tupletDivisor());
        }
    }
}
