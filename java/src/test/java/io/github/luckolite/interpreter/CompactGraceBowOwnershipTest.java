// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** Original detached bow above a two-hook grace flag and the upper head of a chord. */
public final class CompactGraceBowOwnershipTest {
    private static final int W = 192, H = 180;
    private static final float GAP = 16;
    private final byte[] gray = new byte[W * H];

    public CompactGraceBowOwnershipTest() {
        Arrays.fill(gray, (byte) 255);
        head(80, 118, 7, 5);
        head(122, 110, 10, 6);
        head(122, 134, 10, 6);
        fill(86, 84, 2, 35, 0);
        fill(113, 110, 2, 59, 0);
        for (int root : new int[] {85, 94}) {
            for (int x = 0; x <= 10; x++) {
                int y = root + Math.round(x * 1.21f);
                fill(87 + x, y, 1, x < 8 ? 3 : 2, 0);
            }
        }
        for (int x = 91; x <= 120; x++) {
            double t = (x - 91) / 29.;
            int y = (int) Math.round(80 + 13 * t - 10 * 4 * t * (1 - t));
            fill(x, y - 1, 1, 3, 0);
        }
    }

    @Test
    public void detachedBowBindsToGraceAndUpperChordHead() throws ReflectiveOperationException {
        var spans = recover();
        assertEquals(1, spans.size());
        assertEquals(0, spans.get(0).start().noteIndex());
        assertEquals(1, spans.get(0).end().noteIndex());
        assertEquals(ScoreSlurSpan.Placement.ABOVE, spans.get(0).placement());
    }

    @Test
    public void intactBowWithoutTheGraceShaftCannotBind() throws ReflectiveOperationException {
        fill(85, 106, 4, 7, 255);
        assertTrue(recover().isEmpty());
    }

    @Test
    public void intactGraceFlagWithoutTheBowCannotBind() throws ReflectiveOperationException {
        fill(100, 69, 7, 16, 255);
        assertTrue(recover().isEmpty());
    }

    private List<ScoreSlurPages.Span> recover() throws ReflectiveOperationException {
        var heads = List.of(new PrintedSlurOwners.GeometryHead(0, 80, 118, 0, 1, true),
                new PrintedSlurOwners.GeometryHead(1, 122, 110, 0, 1, false),
                new PrintedSlurOwners.GeometryHead(2, 122, 134, 0, 1, false));
        var track = StaffPitchTrack.fromVerifiedSamples(
                List.of(new float[] {0, 172, GAP}, new float[] {W - 1, 172, GAP}));
        var frames = List.of(new PrintedSlurPageCapture.Frame<>(0, 55, W - 1, H - 1, track, heads));
        var notes = List.of(note(80, 118, 6, 2, 1, NoteOrnament.GRACE),
                note(122, 110, 7, 1, -1, 0), note(122, 134, 4, 1, -1, 0));
        var candidates = new ArrayList<ScoreSlurPages.Span>();
        var capture = PrintedSlurPageCapture.class.getDeclaredMethod("addCompactStemBows", int.class,
                List.class, List.class, byte[].class, int.class, int.class, Set.class,
                boolean.class, List.class, List.class);
        capture.setAccessible(true);
        capture.invoke(null, 0, frames, notes, gray, W, H, Set.of(), true, List.of(), candidates);
        return candidates;
    }

    private ScoreNoteEvent note(int x, int y, int step, int beams, int stem, int marks) {
        return new ScoreNoteEvent(0, x / (float) W, step, 0, 1, y / (float) H,
                false, 0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0, 1, 0,
                marks, 30, false, 0, false, 0, 0, 1, stem);
    }

    private void head(int cx, int cy, int rx, int ry) {
        for (int y = cy - ry; y <= cy + ry; y++)
            for (int x = cx - rx; x <= cx + rx; x++)
                if (Math.pow((x - cx) / (double) rx, 2) + Math.pow((y - cy) / (double) ry, 2) <= 1)
                    gray[y * W + x] = 0;
    }

    private void fill(int left, int top, int width, int height, int value) {
        for (int y = top; y < top + height; y++)
            Arrays.fill(gray, y * W + left, y * W + left + width, (byte) value);
    }
}
