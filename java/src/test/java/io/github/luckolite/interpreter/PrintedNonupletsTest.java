// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class PrintedNonupletsTest {
    private static final int W = 600, H = 380;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(80, 160, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(230, 310, 20, 1, 2));

    @Test public void printedNineAndIndependentEightOwnOneQuarterBeat() {
        var original = page(true);
        byte[] ink = ink(true, true);
        var repaired = PrintedNonuplets.apply(original, ink, ink.clone(), W, H, STAFFS);
        assertEquals(9, repaired.notes().stream().filter(ScoreNoteEvent::printedNonuplet).count());
        assertEquals(2, repaired.beamSource().groups().size());
        assertEquals(9, repaired.beamSource().groups().get(1).columns().size());
        try (var timing = ScoreNoteTiming.beginTimingSession(repaired)) {
            for (int i = 0; i < 9; i++) {
                var note = repaired.notes().get(i);
                assertEquals(i / 9.0, ScoreNoteTiming.beatInMeasure(note, repaired.notes(), 3), 1e-8);
                assertEquals(1 / 9.0, ScoreNoteTiming.resolvedWrittenDurationBeats(note, repaired.notes(), 3), 1e-8);
            }
            for (int i = 0; i < 8; i++) {
                var note = repaired.notes().get(10 + i);
                assertEquals(i / 8.0, ScoreNoteTiming.beatInMeasure(note, repaired.notes(), 3), 1e-8);
                assertEquals(.125, ScoreNoteTiming.resolvedWrittenDurationBeats(note, repaired.notes(), 3), 1e-8);
            }
            assertEquals(1, ScoreNoteTiming.beatInMeasure(repaired.notes().get(9), repaired.notes(), 3), 1e-8);
            assertEquals(.5, ScoreNoteTiming.resolvedWrittenDurationBeats(repaired.notes().get(9), repaired.notes(), 3), 1e-8);
        }
    }

    @Test public void requiresNumeralBothRastersAndIndependentlyOwnedCounterpulse() {
        var page = page(true);
        byte[] ink = ink(true, true), noNumeral = ink(false, true), shortRail = ink(true, false);
        assertSame(page, PrintedNonuplets.apply(page, ink, noNumeral, W, H, STAFFS));
        assertSame(page, PrintedNonuplets.apply(page, shortRail, shortRail.clone(), W, H, STAFFS));
        var unproved = page(false);
        assertSame(unproved, PrintedNonuplets.apply(unproved, ink, ink.clone(), W, H, STAFFS));
    }

    @Test public void nineInFourRemainsASeparateNestedRatio() {
        var note = page(true).notes().get(0);
        var nested = note.withBeamAndStem(2, -1).withTupletRatio(9, 4);
        assertFalse(nested.printedNonuplet());
        assertEquals(1 / 9.0, ScoreNoteTiming.writtenDurationBeats(nested), 1e-8);
        assertThrows(IllegalArgumentException.class, () -> note.withTupletRatio(9, 3));
    }

    private static ScorePageInterpretation page(boolean partner) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 9; i++) notes.add(note(64 + 32 * i, 105, 0, i < 5 ? 3 : 4, -1));
        notes.add(note(376, 125, 0, 1, -1));
        for (int i = 0; i < 8; i++) notes.add(note(64 + 35 * i, 265, 1, 3, 1));
        notes.add(note(376, 265, 1, 1, 1));
        var columns = new ArrayList<ScoreBeamSource.Column>();
        for (int i = 10; i < 18; i++) columns.add(new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, i))));
        var groups = partner ? List.of(new ScoreBeamSource.Group("opposed", columns, Collections.nCopies(7, 7), List.of()))
                : List.<ScoreBeamSource.Group>of();
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .1f, .9f)), notes)
                .withBeamSource(ScoreBeamSource.capture(0, notes.size(), groups, List.of()));
    }

    private static ScoreNoteEvent note(int x, int y, int staff, int beams, int direction) {
        return new ScoreNoteEvent(0, x / (float) W, 4, staff, 2, y / (float) H, false, 0,
                beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0, 1, 0, 0, 30, false, 0, false, 0, 0, 1, direction);
    }

    private static byte[] ink(boolean numeral, boolean threeRails) {
        var gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int rail = 0; rail < (threeRails ? 3 : 2); rail++) {
            int y = 177 - rail * 11;
            for (int dy = -2; dy <= 2; dy++) Arrays.fill(gray, (y + dy) * W + 56, (y + dy) * W + 313, (byte) 0);
        }
        for (int i = 0; i < 9; i++) {
            int x = 56 + 32 * i;
            for (int y = 105; y <= 177; y++) gray[y * W + x] = 0;
        }
        if (numeral) {
            // A synthetic closed lower bowl with a sloped upper stroke, rotated to a nine.
            for (int y = 0; y < 28; y++) for (int x = 0; x < 18; x++) {
                double outer = Math.pow((x - 8) / 6., 2) + Math.pow((y - 18) / 7., 2);
                double inner = Math.pow((x - 8) / 4., 2) + Math.pow((y - 18) / 5., 2);
                if (outer <= 1 && inner >= 1 || y >= 1 && y <= 17 && Math.abs(x - (14 - y * .72)) <= 1.2)
                    gray[(58 + 27 - y) * W + 184 + 17 - x] = 0;
            }
        }
        return gray;
    }
}
