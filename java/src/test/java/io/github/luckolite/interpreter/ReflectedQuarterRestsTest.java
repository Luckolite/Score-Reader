// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class ReflectedQuarterRestsTest {
    private static final int WIDTH = 400, HEIGHT = 150;
    private static final List<ScoreRestEvent> RESTS = List.of(
            new ScoreRestEvent(0, .25f, .4f, .4f, 0, 2, .5),
            new ScoreRestEvent(0, .5f, .4f, .4f, 0, 2, .5));

    private static byte[] ink(boolean reflected) {
        var pixels = new byte[WIDTH * HEIGHT];
        Arrays.fill(pixels, (byte) 255);
        int sign = reflected ? 1 : -1;
        for (int x : new int[] {100, 200}) {
            for (int dy = -25; dy < 26; dy++) {
                for (int i = -2; i <= 2; i++)
                    pixels[(60 + dy) * WIDTH + x + sign * (dy / 3 - 10 + i)] = 0;
                if (dy < -8) for (int i = 1; i < 20; i++)
                    pixels[(60 + dy) * WIDTH + x + sign * i] = 0;
            }
        }
        return pixels;
    }

    private static ScoreNoteEvent note(float x) {
        return new ScoreNoteEvent(0, x, 2, 1, 2, .75f, false, 0, 1,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0);
    }

    private static List<ScoreRestEvent> resolve(byte[] raw, byte[] gray, float middle) {
        return ReflectedQuarterRests.recover(RESTS, List.of(note(.25f), note(middle), note(.5f)),
                List.of(new MeasureRegion(0, 1, 0, 1)), gray, raw, WIDTH, HEIGHT);
    }

    @Test public void oppositeEighthPairConfirmsReflectedQuarterRests() {
        var result = resolve(ink(true), ink(true), .375f);
        for (var r : result) assertEquals(1, r.durationBeats(), 0);
    }

    @Test public void preserveOrdinaryRestsAndAmbiguousEvidence() {
        assertSame(RESTS, resolve(ink(false), ink(false), .375f));
        assertSame(RESTS, resolve(ink(true), ink(false), .375f));
        assertSame(RESTS, resolve(ink(true), ink(true), .49f));
    }
}
