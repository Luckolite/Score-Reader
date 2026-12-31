// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class MeasuredStackTest {
    private static ScorePageInterpretation read(String fault) {
        int width = 370, height = 300;
        byte[] prepared = new byte[width * height];
        Arrays.fill(prepared, (byte) 255);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 7; i++) {
            int x = 30 + i * 48;
            int high = i % 2 == 0 ? 176 : 106;
            for (int step : new int[]{0, 7}) {
                var note = new ScoreNoteEvent(0, x / (float) width, step + (i % 2) * 7, 1, 2,
                        (high + 70 - step * 10) / (float) height, false, 0, 1)
                        .withBeamAndStem(1, i == 1 && fault.equals("opposed") ? -1 : 1);
                if (i == 4 && (fault.equals("both") || step == 7 && fault.startsWith("dot")))
                    note = note.withBeamDotsAndStem(2, 1, 1);
                notes.add(i == 0 ? note.withLeadingRest(.25f) : note);
            }
            for (int y = 55; y <= high + 70; y++) prepared[y * width + x + 11] = 0;
            if (i == 6 || i == 2 && !fault.equals("joined")) continue;
            for (int offset : new int[]{-7, 7})
                for (int y = 54 + offset; y <= 62 + offset; y++)
                    Arrays.fill(prepared, width * y + x + 11, width * y + x + 60, (byte) 30);
        }
        var raw = prepared.clone();
        if (fault.equals("slit"))
            for (int y = 48; y < 68; y++) Arrays.fill(raw, y * width + 52, y * width + 77, (byte) 0);
        if (fault.endsWith("shaft"))
            for (int y = 140; y < 170; y++) raw[y * width + 41] = -1;
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)))
                .withBeamSource(ScoreBeamSource.capture(0, notes.size(), List.of(), List.of()));
        return ParallelSixteenthBeams.capture(score, prepared, raw, width, height);
    }

    @Test public void followsLongSharedStemsThroughBothOctaves() {
        var r = read("");
        assertEquals(2, r.beamSource().groups().size());
        assertEquals(List.of(3, 3), r.beamSource().groups().get(0).bridges());
        assertEquals(List.of(3, 3, 3), r.beamSource().groups().get(1).bridges());
        for (var g : r.beamSource().groups()) for (var c : g.columns()) assertEquals(2, c.members().size());
        for (var n : r.notes()) assertEquals(2, n.beamCount());
    }

    @Test public void onlyRemovesASingleInconsistentDotWithAFullBarOfShafts() {
        assertEquals(0, read("dot").notes().get(9).augmentationDots());
        assertEquals(1, read("both").notes().get(9).augmentationDots());
        assertEquals(1, read("dot-shaft").notes().get(9).augmentationDots());
    }

    @Test public void declinesWhenTheTwoPlanesOrStemsDisagree() {
        for (var fault : List.of("slit", "shaft", "opposed")) {
            var r = read(fault);
            assertEquals(fault, 1, r.notes().get(0).beamCount());
            assertEquals(1, r.beamSource().groups().size());
        }
        assertTrue(read("joined").beamSource().groups().isEmpty());
    }
}
