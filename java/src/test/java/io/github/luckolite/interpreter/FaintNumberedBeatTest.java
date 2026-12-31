// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public final class FaintNumberedBeatTest {
    private static final int W = 280, H = 200;

    @Test public void paleThreeOnOneSharedShaftTimesBothChordHeads() {
        var notes = read(3, true, true, true);
        assertEquals(14, notes.size());
        for (int i = 0; i < notes.size(); i++)
            assertEquals(i >= 4 && i < 10 ? 3 : 1, notes.get(i).tupletDivisor());
    }

    @Test public void aSeparateQuarterKeepsItsOwnDuration() {
        var notes = read(2, true, true, true);
        for (int i = 0; i < 3; i++) assertEquals(3, notes.get(i).tupletDivisor());
        assertEquals(1, notes.get(3).tupletDivisor());
        assertEquals(1.0, ScoreNoteTiming.writtenDurationBeats(notes.get(3)), 0);
    }

    @Test public void neitherMeterAloneNorOneRasterCanAuthorizeAThree() {
        for (var notes : List.of(read(3, false, true, true), read(3, true, false, true),
                read(3, true, true, false), read(4, true, true, true)))
            for (var n : notes) assertEquals(1, n.tupletDivisor());
    }

    private static List<ScoreNoteEvent> read(int meter, boolean ink, boolean both, boolean rail) {
        byte[] pixels = new byte[W * H];
        Arrays.fill(pixels, (byte) 255);
        var notes = new ArrayList<ScoreNoteEvent>();
        int first = meter == 2 ? 0 : 2, count = meter == 2 ? 4 : 7;
        for (int i = 0; i < count; i++) {
            int x = 45 + i * 29;
            boolean quarter = meter == 2 && i == 3;
            for (int k = 0; k < (meter == 2 ? 1 : 2); k++)
                notes.add(new ScoreNoteEvent(0, x / (float) W, 4 - 6 * k, 0, 1, (110 + 36 * k) / (float) H,
                        false, 0, quarter ? 0 : 1, 0, quarter ? 1 : 0, 1, 0, 0, 30, false, 0, false, 0, 0, 1, 1));
            for (int y = 68; y <= 110; y++) pixels[y * W + x + 6] = 0;
        }
        int left = 51 + first * 29;
        if (rail) for (int y = 68; y <= 73; y++) Arrays.fill(pixels, y * W + left, y * W + left + 59, (byte) 0);
        byte[] second = pixels.clone();
        if (ink) {
            String[] digit = {"...#####...", ".#########.", "##......###", "........###", "........###",
                    ".......###.", "......###..", "...#####...", "...######..", ".......###.",
                    "........###", "........###", "........###", ".......###.", "##....####.", ".########..", "...####...."};
            for (int y = 0; y < digit.length; y++)
                for (int x = 0; x < digit[y].length(); x++)
                    if (digit[y].charAt(x) == '#') pixels[(40 + y) * W + left + 24 + x] = (byte) 190;
        }
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .31f, .802f)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, meter, 4)));
        return TripletRhythmDetector.recoverSourceTriplets(score, pixels, both ? pixels.clone() : second, W, H).notes();
    }
}
