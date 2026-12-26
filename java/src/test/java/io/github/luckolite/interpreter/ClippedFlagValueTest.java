// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class ClippedFlagValueTest extends IndependentTieVoiceTest {
    private static final int X = 140, Y = 80, G = 10;
    private final byte[] source = new byte[W * H];

    private void head(int cx, int radius, int height) {
        for (int dx = -radius; dx <= radius; dx++)
            for (int dy = -height; dy <= height; dy++)
                if (dx * dx / (float) (radius * radius) + dy * dy / (float) (height * height) <= 1)
                    gray[(Y + dy) * W + cx + dx] = 0;
    }

    private ScoreNoteEvent read(int side, int flags, boolean full, boolean paired, boolean cue) throws Exception {
        Arrays.fill(gray, (byte) 255);
        head(X, full ? 7 : 4, full ? 5 : 3);
        head(X + 22, 7, 5);
        int shaft = X + 5 * side;
        for (int i = 0; i <= 35; i++) gray[(Y - side * i) * W + shaft] = 0;
        for (int i = 0; i < flags; i++)
            for (int dx = 1; dx <= 9; dx++)
                for (int dy = 2; dy <= 4; dy++) {
                    int y = Y - side * (35 - dx - dy - i * 8);
                    gray[y * W + shaft + dx] = 0;
                }
        Arrays.fill(source, (byte) 255);
        if (paired) System.arraycopy(gray, 0, source, 0, gray.length);
        var clipped = make("Component", 30, X + side - 3, X + side + 3, Y - 3, Y + 3, X + side * 1f, (float) Y);
        var next = make("Component", 95, X + 16, X + 28, Y - 5, Y + 5, X + 22f, (float) Y);
        var event = new ScoreNoteEvent(0, .2f, 2, 0, 1, .4f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1);
        if (cue) event = event.withVisualSize(ScoreNoteEvent.VisualSize.CUE);
        var principal = new ScoreNoteEvent(0, .3f, 2, 0, 1, .4f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1);
        var notes = List.of(make("DetectedNote", event, clipped, (float) G),
                make("DetectedNote", principal, next, (float) G));
        var events = new ArrayList<>(List.of(event, principal));
        var method = OmrScoreInterpreter.class.getDeclaredMethod("markGraceHeads",
                byte[].class, byte[].class, int.class, int.class, List.class, List.class, byte[].class);
        method.setAccessible(true);
        method.invoke(null, labels, gray, W, H, notes, events, source);
        return events.get(0);
    }

    @Test public void independentDoubleHookAndFullInkRestoreMeasuredTime() throws Exception {
        for (int side : new int[] {-1, 1}) {
            var event = read(side, 2, true, true, false);
            assertEquals(2, event.beamCount());
            assertEquals(side, event.stemDirection());
            assertEquals(0, event.articulations() & NoteOrnament.GRACE);
        }
    }

    @Test public void smallHeadSingleHookMissingSourceOrExplicitCueDoNotQualify() throws Exception {
        assertEquals(0, read(-1, 2, false, true, false).beamCount());
        assertEquals(0, read(-1, 1, true, true, false).beamCount());
        assertEquals(0, read(-1, 2, true, false, false).beamCount());
        assertEquals(0, read(-1, 2, true, true, true).beamCount());
    }
}
