// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class PrintedTripletMiddleShaftTest {
    private static final int WIDTH = 340, HEIGHT = 205;
    private static final List<MeasureRegion> BARS =
            List.of(new MeasureRegion(0, 1, 28f / HEIGHT, 156f / HEIGHT));
    private static final String[] THREE = {
        "..#######...", ".##########.", "###......###", "####.....###",
        ".##.....####", ".......####.", "......####..", "....#####...",
        "....#####...", "......####..", ".......####.", "##.....####.",
        "###....####.", "###....####.", ".###....###.", "..########..",
        "..########..", "....####...."
    };

    @Test public void beamAndNumeralRejoinTheMiddleNote() {
        var detected = read(true, true);
        assertEquals(List.of(3, 3, 3), detected.stream().map(ScoreNoteEvent::tupletDivisor).toList());
        assertEquals(List.of(1, 1, 1), detected.stream().map(ScoreNoteEvent::beamCount).toList());
    }

    @Test public void eitherMissingConnectionOrMissingNumeralPreservesTheQuarter() {
        for (var detected : List.of(read(false, true), read(true, false))) {
            assertEquals(List.of(1, 1, 1), detected.stream().map(ScoreNoteEvent::tupletDivisor).toList());
            assertEquals(List.of(1, 0, 1), detected.stream().map(ScoreNoteEvent::beamCount).toList());
        }
    }

    private static List<ScoreNoteEvent> read(boolean completeBeam, boolean withNumeral) {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 255);
        int[] x = {86, 146, 203}, y = {112, 106, 100};
        for (int col = x[0] + 9; col <= x[2] + 9; col++) {
            if (!completeBeam && col >= 172 && col <= 185) continue;
            int beamY = beamY(col);
            for (int row = beamY; row <= beamY + 4; row++) gray[row * WIDTH + col] = 0;
        }
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < x.length; i++) {
            for (int col = x[i] + 8; col <= x[i] + 10; col++)
                for (int row = beamY(col); row <= y[i]; row++) gray[row * WIDTH + col] = 0;
            for (int row = y[i] - 4; row <= y[i] + 4; row++)
                for (int col = x[i] - 7; col <= x[i] + 8; col++) gray[row * WIDTH + col] = 0;
            notes.add(new ScoreNoteEvent(0, x[i] / (float) WIDTH, i, 0, 1,
                    y[i] / (float) HEIGHT, false, 0, i == 1 ? 0 : 1, 2, i == 1 ? 1 : 0)
                    .withStemDirection(1));
        }
        if (withNumeral)
            for (int row = 0; row < THREE.length; row++)
                for (int col = 0; col < THREE[row].length(); col++)
                    if (THREE[row].charAt(col) == '#') gray[(33 + row) * WIDTH + 146 + col] = 0;
        return TripletRhythmDetector.apply(notes, BARS, gray, WIDTH, HEIGHT);
    }

    private static int beamY(int col) {
        return 67 - Math.round((col - 95) / 11f);
    }
}
