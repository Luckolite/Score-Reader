// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import org.junit.Test;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

public class OpposedChordSlursTest {
    private static final int W = 250, H = 200;
    private static final float GAP = 18;

    @Test
    public void bothArmsDiscriminateReturningSlurFromStraightInk() throws Exception {
        var a = new PrintedSlurOwners.Head(1, 80, 70, 0, 2, 0, 0, 77);
        var b = new PrintedSlurOwners.Head(2, 151, 81, 0, 2, 0, 10080, 75);
        var trace = OpposedChordSlurs.class.getDeclaredMethod("trace", byte[].class, int.class, int.class,
                PrintedSlurOwners.Head.class, PrintedSlurOwners.Head.class, float.class, boolean.class);
        trace.setAccessible(true);
        for (boolean above : new boolean[] {true, false}) {
            byte[] arc = ribbon(above, true);
            assertNotNull(trace.invoke(null, arc, W, H, a, b, GAP, above));
            assertNull(trace.invoke(null, ribbon(above, false), W, H, a, b, GAP, above));
            for (int cut : above ? new int[] {100, 138} : new int[] {85, 119}) {
                byte[] missing = arc.clone();
                for (int y = 0; y < H; y++)
                    Arrays.fill(missing, y * W + cut, y * W + cut + 6, (byte) 244);
                assertNull(trace.invoke(null, missing, W, H, a, b, GAP, above));
            }
        }
    }

    private static byte[] ribbon(boolean above, boolean returning) {
        byte[] plane = new byte[W * H];
        Arrays.fill(plane, (byte) 244);
        int first = above ? 91 : 76, last = above ? 153 : 134;
        int y0 = above ? 55 : 90, y1 = above ? 62 : 96;
        for (int x = first; x <= last; x++) {
            float phase = (x - first) / (float) (last - first);
            float reach = returning ? 11 * 4 * phase * (1 - phase) : 0;
            int center = Math.round(y0 + (y1 - y0) * phase + (above ? -reach : reach));
            for (int y = center - 2; y <= center + 2; y++) plane[y * W + x] = 80;
        }
        return plane;
    }

    @Test
    public void movingVoiceOwnsTheBowEvenWhenAHalfNoteSharesItsPitch() {
        for (boolean displaced : new boolean[] {false, true}) {
            var ink = movingInk(displaced, true);
            var source = ScoreSlurSource.empty(4);
            var result = moving(source, displaced, ink, ink.clone(), Set.of());
            assertEquals(1, result.spans().size());
            var span = result.spans().get(0);
            assertEquals(2, span.start().noteIndex());
            assertEquals(3, span.end().noteIndex());
            assertEquals(ScoreSlurSpan.Placement.ABOVE, span.placement());
            assertSame(result, moving(result, displaced, ink, ink.clone(), Set.of()));
            assertSame(source, moving(source, displaced, ink, ink.clone(), Set.of(new PrintedSlurOwners.Tie(2, 3))));
            var line = movingInk(displaced, false);
            assertSame(source, moving(source, displaced, line, line.clone(), Set.of()));
            byte[] cut = ink.clone();
            for (int y = 0; y < H; y++) Arrays.fill(cut, y * W + 95, y * W + 108, (byte) 244);
            assertSame(source, moving(source, displaced, cut, ink, Set.of()));
            assertSame(source, moving(source, displaced, ink, cut, Set.of()));
        }
    }

    private static ScoreSlurSource moving(ScoreSlurSource source, boolean displaced, byte[] raw, byte[] gray,
            Set<PrintedSlurOwners.Tie> ties) {
        int upper = displaced ? 8 : 11;
        var notes = List.of(bass(upper - (displaced ? 1 : 2), -1), bass(upper, -1), bass(11, 1), bass(9, 1));
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes);
        var heads = List.of(
                new PrintedSlurOwners.Head(0, 55, displaced ? 126 : 108, 1, 2, 0, 0, 55),
                new PrintedSlurOwners.Head(1, 55, displaced ? 117 : 90, 1, 2, 0, 0, displaced ? 57 : 61),
                new PrintedSlurOwners.Head(2, 50, 90, 1, 2, 1, 0, 61),
                new PrintedSlurOwners.Head(3, 158, 108, 1, 2, 1, 10080, 58));
        return OpposedChordSlurs.append(source, score, 0, heads,
                List.of(new PlayingTechniqueDetector.Staff(117, 189, GAP, 1, 2)), raw, gray, W, H, ties);
    }

    private static ScoreNoteEvent bass(int step, int stem) {
        return new ScoreNoteEvent(0, .25f, step, 1, 2, .4f, false, 0, 0, 2, stem == 1 ? 1 : 2,
                1, 0, 0, 18, false, 0, false, 0, 0, 1, stem, ScoreNoteEvent.Kind.PITCHED);
    }

    private static byte[] movingInk(boolean displaced, boolean curved) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 244);
        int start = displaced ? 82 : 62;
        for (int x = start; x <= 147; x++) {
            float t = (x - start) / (147f - start);
            int center = Math.round(70 + (x - 50) / 6f - (curved ? 40 * t * (1 - t) : 0));
            for (int y = center - 1; y <= center + 1; y++) ink[y * W + x] = 65;
        }
        return ink;
    }
}
