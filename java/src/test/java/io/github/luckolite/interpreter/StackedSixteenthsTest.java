// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class StackedSixteenthsTest {
    private static ScoreBeamSource.Column at(int i) {
        return new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(2, i)));
    }

    private static ScoreBeamSource read(int len, String fault) {
        int w = 500, h = 170;
        byte[] g = new byte[w * h];
        Arrays.fill(g, (byte) 255);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 2 * len; i++) {
            int x = 16 + i * 40;
            int y = len == 6 ? 130 : 132 - 4 * (i % 4);
            boolean single = len == 6 && i % 3 == 1;
            int top = single ? 90 : 12;
            for (int head : single ? new int[]{top} : new int[]{top, 58}) {
                var n = new ScoreNoteEvent(0, (x + 11f) / w, head == top ? 8 : 4, 0, 1,
                        head / (float) h, false, 0, 2).withBeamAndStem(2,
                                i == 0 && fault.equals("opposed") ? 1 : -1);
                notes.add(len == 6 ? n.withTupletRatio(3, 2) : n);
            }
            for (int row = top; row < y; row++) g[row * w + x] = 0;
            if (i % len == len - 1) continue;
            for (int k = 0; k <= 40; k++) {
                int center = y - (len == 4 ? Math.round(.1f * k) : 0);
                for (int d = -10; d <= 10; d++) {
                    if (Math.abs(d) < 5 || d < 0 && len == 6 && i % 6 == 2 && !fault.equals("solid")) continue;
                    g[(center + d) * w + x + k] = 0;
                }
            }
        }
        var fragment = new ScoreBeamSource.Group("fragment", List.of(at(1), at(2)), List.of(fault.equals("conflict") ? 1 : 3), List.of());
        var origins = new ArrayList<>(ScoreBeamSource.capture(2, notes.size(), List.of(), List.of()).noteOrigins());
        origins.set(0, Optional.empty());
        var src = new ScoreBeamSource(List.of(fragment), List.of(), origins);
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes).withBeamSource(src);
        byte[] raw = g.clone();
        if (fault.equals("shaft")) for (int y = 22; y < 42; y++) raw[y * w + 16] = -1;
        if (fault.equals("primary")) for (int y = 130; y <= 141; y++) raw[y * w + 116] = -1;
        var output = ParallelSixteenthBeams.capture(score, g, raw, w, h);
        assertEquals(notes, output.notes());
        return output.beamSource();
    }

    @Test public void continuousPrimaryBetweenTriplets() {
        var s = read(6, "");
        assertEquals(2, s.groups().size());
        assertTrue(s.noteOrigins().stream().allMatch(Optional::isPresent));
        for (var g : s.groups()) {
            assertEquals(List.of(3, 3, 1, 3, 3), g.bridges());
            assertEquals(List.of(2, 1, 2, 2, 1, 2), g.columns().stream().map(c -> c.members().size()).toList());
        }
    }

    @Test public void twoSeparateInclinedQuartets() {
        var s = read(4, "");
        assertEquals(2, s.groups().size());
        for (var g : s.groups()) assertEquals(List.of(3, 3, 3), g.bridges());
    }

    @Test public void rejectsConflictingOpticsAndOpposedStem() {
        for (var fault : List.of("shaft", "solid", "conflict", "primary", "opposed"))
            assertEquals(fault, "fragment", read(6, fault).groups().get(0).id());
    }
}
