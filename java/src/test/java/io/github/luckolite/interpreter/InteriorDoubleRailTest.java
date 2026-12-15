// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class InteriorDoubleRailTest {
    private static ScoreNoteEvent head(int x, int step, int direction) {
        return new ScoreNoteEvent(0, x / 200f, step, 1, 2, (125 - step * 10) / 200f,
                false, 0, 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0, 1, 0, 0,
                ScoreNoteEvent.CLEF_BASS).withStemDirection(direction);
    }

    @Test public void bothRastersMustConfirmTwoRailsAndNoIndependentStem() {
        var notes = List.of(head(60, 7, -1), head(96, 2, 0), head(128, 11, -1));
        var bars = List.of(new MeasureRegion(0, 1, 0, 1));
        var owners = new ArrayList<>(List.of(1, 2, 3));
        byte[] ink = new byte[40000];
        Arrays.fill(ink, (byte) 255);
        for (int y = 55; y < 130; y++) ink[y * 200 + 49] = ink[y * 200 + 117] = 0;
        for (int y = 104; y < 115; y++) Arrays.fill(ink, y * 200 + 49, y * 200 + 118, (byte) 0);
        var single = ink.clone();
        for (int y = 119; y < 130; y++) Arrays.fill(ink, y * 200 + 49, y * 200 + 118, (byte) 0);
        var stem = ink.clone();
        for (int y = 60; y < 106; y++) stem[y * 200 + 86] = 0;
        for (var control : List.of(stem, single)) {
            assertEquals(notes, SixteenthBeamRailAlias.removeInteriorRails(notes, owners, bars, ink, control, 200, 200));
            assertEquals(notes, SixteenthBeamRailAlias.removeInteriorRails(notes, owners, bars, control, ink, 200, 200));
        }
        assertEquals(List.of(notes.get(0), notes.get(2)),
                SixteenthBeamRailAlias.removeInteriorRails(notes, owners, bars, ink, ink.clone(), 200, 200));
        assertEquals(List.of(1, 3), owners);
    }
}
