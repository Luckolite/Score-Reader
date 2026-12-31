// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class SharedHollowStackTest {
    private final byte[] labels = new byte[96 * 96], gray = new byte[96 * 96];

    private Object oval(int x, int y) throws Exception {
        int pixels = 0;
        for (int dy = -6; dy <= 6; dy++) {
            for (int dx = -9; dx <= 9; dx++) {
                double r = dx * dx / 81. + dy * dy / 36.;
                if (r > 1) continue;
                pixels++;
                int i = (y + dy) * 96 + x + dx;
                labels[i] = OmrMeasurePostProcessor.NOTEHEAD;
                if (r >= .4) gray[i] = 0;
            }
        }
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = type.getDeclaredConstructor(int.class, int.class, int.class, int.class,
                int.class, float.class, float.class);
        ctor.setAccessible(true);
        return ctor.newInstance(pixels, x - 9, x + 9, y - 6, y + 6, (float) x, (float) y);
    }

    private void shaft(int x) {
        for (int y = 44; y < 80; y++) {
            labels[y * 96 + x] = OmrMeasurePostProcessor.STEM_OR_REST;
            gray[y * 96 + x] = 0;
        }
    }

    @Test public void offsetHalfNeedsShaftAndTwoOpenCounters() throws Exception {
        Arrays.fill(gray, (byte) 255);
        var high = oval(25, 20);
        var low = oval(25, 32);
        var leaf = oval(43, 38);
        var c = high.getClass();
        var mixed = OmrScoreInterpreter.class.getDeclaredMethod("mixedHollows", byte[].class,
                byte[].class, int.class, int.class, c, c, c, float.class);
        mixed.setAccessible(true);
        Object[] args = {labels, gray, 96, 96, high, low, leaf, 12f};
        assertEquals(false, mixed.invoke(null, args));
        shaft(35);
        assertEquals(true, mixed.invoke(null, args));
        for (int y = 14; y <= 26; y++) Arrays.fill(gray, y * 96 + 17, y * 96 + 34, (byte) 0);
        assertEquals(false, mixed.invoke(null, args));
    }

    @Test public void alignedDownstemDisambiguatesOpenStackFromDetachedSlashes() throws Exception {
        Arrays.fill(gray, (byte) 255);
        var high = oval(25, 15);
        var low = oval(25, 39);
        var c = high.getClass();
        var owned = OmrScoreInterpreter.class.getDeclaredMethod("openStackShaft", byte[].class,
                byte[].class, int.class, int.class, c, c, float.class);
        owned.setAccessible(true);
        Object[] args = {labels, gray, 96, 96, high, low, 12f};
        shaft(33);
        assertEquals(false, owned.invoke(null, args));
        shaft(17);
        assertEquals(true, owned.invoke(null, args));
        Arrays.fill(gray, (byte) 255);
        assertEquals(false, owned.invoke(null, args));
    }

    private static ScoreNoteEvent tone(float x, int step, int beats) {
        return new ScoreNoteEvent(0, x, step, 1, 2, .6f - step * .005f, false,
                0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beats).withStemDirection(beats == 4 ? 0 : -1);
    }

    @Test public void adjacentMovingHalfSharesTheOpeningOnlyWithCompleteCompatibleVoices() {
        var a = tone(.08f, 6, 4);
        var b = tone(.08f, 4, 4);
        var c = tone(.14f, 3, 2);
        var d = tone(.53f, 1, 2);
        var voice = List.of(a, b, c, d);
        assertEquals(0, ScoreWrittenVoiceClocks.onsetBesideHold(c, voice, 4), 0);
        assertEquals(2, ScoreWrittenVoiceClocks.onsetBesideHold(d, voice, 4), 0);
        for (var other : List.of(tone(.24f, 3, 2), tone(.14f, 2, 2), tone(.14f, 3, 1)))
            assertTrue(Double.isNaN(ScoreWrittenVoiceClocks.onsetBesideHold(other,
                    List.of(a, b, other, d), 4)));
    }
}
