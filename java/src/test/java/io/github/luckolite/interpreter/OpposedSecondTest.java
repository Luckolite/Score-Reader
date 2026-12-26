// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class OpposedSecondTest {
    private static final int W = 96, H = 88;

    private static final class Voices {
        final byte[] labels = new byte[W * H], gray = new byte[W * H];
        byte[] raw;
        final Object upper, lower;
        Voices(boolean leftOpen, boolean rightOpen) throws Exception {
            Arrays.fill(gray, (byte) 255);
            for (int y = 6; y < 81; y++) {
                gray[y * W + 48] = 0;
                labels[y * W + 48] = OmrMeasurePostProcessor.STEM_OR_REST;
            }
            upper = body(42, 38, leftOpen);
            lower = body(54, 44, rightOpen);
            raw = gray.clone();
        }

        Object body(int x, int y, boolean open) throws Exception {
            for (int i = -5; i <= 5; i++)
                for (int j = -5; j <= 5; j++) {
                    int at = (y + j) * W + x + i;
                    if (Math.abs(j + .54f * i) < (open ? 2.6f : 0)) continue;
                    labels[at] = OmrMeasurePostProcessor.NOTEHEAD;
                    gray[at] = 0;
                }
            return IncomingTieGridScenes.make("Component", 95, x - 5, x + 5, y - 5, y + 5, (float) x, (float) y);
        }

        Object proof() throws Exception {
            var method = OmrScoreInterpreter.class.getDeclaredMethod("opposedSecond",
                    byte[].class, byte[].class, byte[].class, int.class, int.class, List.class, float.class);
            method.setAccessible(true);
            return method.invoke(null, labels, gray, raw, W, H, List.of(upper, lower), 11f);
        }
    }

    @Test public void aSharedMaskCanCarryTwoDifferentValues() throws Exception {
        for (boolean topOpen : new boolean[]{false, true}) {
            var v = new Voices(topOpen, !topOpen);
            var proof = v.proof();
            assertNotNull(proof);
            var assign = proof.getClass().getDeclaredMethod("assign", ScoreNoteEvent.class, v.upper.getClass());
            assign.setAccessible(true);
            var note = IncomingTieGridScenes.note(0, 180, 240, 0, 2);
            var getter = note.getClass().getDeclaredMethod("event");
            getter.setAccessible(true);
            for (boolean top : new boolean[]{true, false}) {
                var event = (ScoreNoteEvent) assign.invoke(proof, getter.invoke(note), top ? v.upper : v.lower);
                assertEquals(top ? 1 : -1, event.stemDirection());
                assertEquals(top == topOpen ? 2 : 1, event.unbeamedDurationBeats(), 0f);
            }
        }
    }

    @Test public void aSingleStemOrContradictoryOriginalCannotSplitValues() throws Exception {
        var v = new Voices(true, false);
        Arrays.fill(v.labels, 0, 33 * W, (byte) 0);
        assertNull(v.proof());
        var other = new Voices(false, true);
        other.raw = new Voices(false, false).raw;
        assertNull(other.proof());
        assertNull(new Voices(false, false).proof());
        assertNull(new Voices(true, true).proof());
    }
}
