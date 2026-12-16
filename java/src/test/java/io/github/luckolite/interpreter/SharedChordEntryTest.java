// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class SharedChordEntryTest {
    private static ScoreNoteEvent note(float position, int step) {
        return new ScoreNoteEvent(0, position, step, 1, 2, .78f, false, 0, 0, 2, 1, 1, 0, 0,
                18, false, 0, false, 0, 0, 1, 1, ScoreNoteEvent.Kind.PITCHED);
    }

    private static float entry(byte[] raw, String text, ScoreNoteEvent... notes) {
        var upper = new PlayingTechniqueDetector.Staff(20, 84, 16, 0, 2);
        var lower = new PlayingTechniqueDetector.Staff(164, 228, 16, 1, 2);
        var word = new PlayingTechniqueDetector.Word(text, .1f, .4f, .22f, .56f);
        return ScoreDynamicsDetector.sharedChordEntry(word, upper, List.of(new GrandStaffDynamics.Pair(upper, lower)),
                new MeasureRegion(0, 1, 0, 1), 0, List.of(notes), ink(), raw, 400, 250);
    }

    private static byte[] ink() {
        var ink = new byte[400 * 250];
        Arrays.fill(ink, (byte) 255);
        for (int y = 107; y < 135; y++) Arrays.fill(ink, y * 400 + 63, y * 400 + 74, (byte) 0);
        return ink;
    }

    @Test public void compactChordCanFollowAnInterstaffMark() {
        var a = note(.24f, 4);
        var b = note(.25f, 8);
        assertEquals(.24f, entry(ink(), "mf", b, a), 0);
        assertEquals(-1, entry(ink(), "P.", a, b), 0);
        assertEquals(-1, entry(ink(), "mf", a), 0);
        assertEquals(-1, entry(ink(), "mf", a, b, note(.13f, 0)), 0);
        var blank = ink();
        Arrays.fill(blank, (byte) 255);
        assertEquals(-1, entry(blank, "mf", a, b), 0);
    }
}
