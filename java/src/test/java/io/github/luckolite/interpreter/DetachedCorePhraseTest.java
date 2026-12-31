// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class DetachedCorePhraseTest {
    private static boolean captured(boolean raw, boolean broken, boolean straight, boolean samePitch) {
        int w = 360, h = 220;
        byte[] gray = new byte[w * h], labels = new byte[w * h];
        Arrays.fill(gray, (byte) 255);
        for (int x = 50; x <= 300; x++) {
            if (broken && x >= 136 && x <= 153) continue;
            double t = (x - 175) / 125d;
            int y = (int) Math.round(83 - (straight ? 0 : 30 * (1 - t * t)));
            for (int d = -5; d <= 5; d++) {
                gray[(y + d) * w + x] = (byte) (Math.abs(d) < 3 ? 115 : 190);
                labels[(y + d) * w + x] = OmrMeasurePostProcessor.SYMBOL;
            }
        }
        var track = StaffPitchTrack.fromVerifiedSamples(
                List.of(new float[] {0, 164, 16}, new float[] {w - 1, 164, 16}));
        var heads = new ArrayList<PrintedSlurOwners.Head>();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 6; i++) {
            int x = 50 + i * 50;
            int step = i == 5 && !samePitch ? 7 : 8;
            int y = 164 - 8 * step;
            heads.add(new PrintedSlurOwners.Head(i, x, y, 0, 1, 0, i * 480L, -1));
            notes.add(new ScoreNoteEvent(0, x / (float) w, step, 0, 1, y / (float) h, false, 0, 2));
        }
        var frame = new PrintedSlurPageCapture.Frame<>(0, 0, w - 1, h - 1, track, heads);
        var blank = new byte[w * h];
        Arrays.fill(blank, (byte) 255);
        var source = PrintedSlurPageCapture.capture(0, 6, gray, labels, w, h, List.of(frame),
                Set.of(), notes, List.of(new MeasureRegion(0, 1, 0, 1)), raw ? gray.clone() : blank).source();
        return source.candidates().stream().anyMatch(a -> a.start().noteIndex() == 0 && a.end().noteIndex() == 5);
    }

    @Test public void completeCoreUnderSoftHaloKeepsItsOwners() {
        assertTrue(captured(true, false, false, false));
    }

    @Test public void absentInkFragmentsBeamsAndEqualPitchAbstain() {
        assertFalse(captured(false, false, false, false));
        assertFalse(captured(true, true, false, false));
        assertFalse(captured(true, false, true, false));
        assertFalse(captured(true, false, false, true));
    }
}
