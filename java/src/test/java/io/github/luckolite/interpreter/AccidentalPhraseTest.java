// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class AccidentalPhraseTest {
    private static boolean found(boolean above, boolean marked, boolean broken,
            boolean raw, boolean tied, boolean close, boolean wrongSide) {
        int w = 256, h = 240;
        byte[] gray = new byte[w * h], labels = new byte[w * h];
        Arrays.fill(gray, (byte) 255);
        int side = above ? -1 : 1;
        for (int x = 52; x <= 132; x++) {
            if (broken && x >= 98 && x <= 103) continue;
            double t = (x - 52) / 80.;
            int y = (int) Math.round(104 + 16 * t + side * (16 + 56 * t * (1 - t)));
            for (int i = -2; i <= 2; i++) {
                int pos = (y + i) * w + x;
                gray[pos] = 90;
                labels[pos] = OmrMeasurePostProcessor.SYMBOL;
            }
        }
        var track = StaffPitchTrack.fromVerifiedSamples(
                List.of(new float[]{0, 136, 16}, new float[]{w - 1, 136, 16}));
        var heads = new ArrayList<PrintedSlurOwners.GeometryHead>();
        var notes = new ArrayList<ScoreNoteEvent>();
        int[] xs = {52, close ? 125 : 90, 152};
        int[] ys = {104, wrongSide ? 112 + side * 40 : 112, 120};
        for (int i = 0; i < xs.length; i++) {
            heads.add(new PrintedSlurOwners.GeometryHead(i, xs[i], ys[i], 0, 1));
            var note = new ScoreNoteEvent(0, xs[i] / (float) w, (136 - ys[i]) / 8, 0, 1,
                    ys[i] / (float) h, tied && i == 2, 0, i == 0 ? 2 : 1);
            notes.add(i == 2 && marked ? note.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_SHARP) : note);
        }
        var frame = new PrintedSlurPageCapture.Frame<>(0, 0, w - 1, h - 1, track, heads);
        byte[] original = gray.clone();
        if (!raw) Arrays.fill(original, (byte) 255);
        return !PrintedSlurPageCapture.accidentalArcs(frame, notes, gray, original, labels,
                w, new long[]{100000}).isEmpty();
    }

    @Test public void accidentalDisplacesTheTipOnEitherSide() {
        for (boolean above : List.of(true, false))
            assertTrue(found(above, true, false, true, false, false, false));
    }

    @Test public void needsContinuousInkAndAnExplicitAccidental() {
        assertFalse(found(false, true, true, true, false, false, false));
        assertFalse(found(false, false, false, true, false, false, false));
        assertFalse(found(false, true, false, false, false, false, false));
    }

    @Test public void preservesTiesAndRejectsAmbiguousEndpointsOrInteriorCrossing() {
        assertFalse(found(false, true, false, true, true, false, false));
        assertFalse(found(false, true, false, true, false, true, false));
        assertFalse(found(false, true, false, true, false, false, true));
    }
}
