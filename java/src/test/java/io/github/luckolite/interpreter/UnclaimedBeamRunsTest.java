// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class UnclaimedBeamRunsTest {
    private static final int W = 260, H = 200;
    private final byte[] ink = new byte[W * H];
    private final List<ScoreNoteEvent> notes = new ArrayList<>();

    private void box(int x, int y, int width, int height, int value) {
        for (int r = y; r < y + height; r++)
            Arrays.fill(ink, r * W + x, r * W + x + width, (byte) value);
    }

    private ScorePageInterpretation score(int reserved) {
        var bars = List.of(new MeasureRegion(0, 1, .2f, .61f), new MeasureRegion(0, 1, .2f, .61f));
        var all = new ArrayList<>(notes);
        all.add(new ScoreNoteEvent(1, .25f, 4, 0, 1, .45f, false, 0, 0));
        var origins = new ArrayList<Optional<ScoreBeamSource.Anchor>>();
        for (int i = 0; i < all.size(); i++) origins.add(i == reserved || i == notes.size()
                ? Optional.of(new ScoreBeamSource.Anchor(1, i)) : Optional.empty());
        return new ScorePageInterpretation(bars, all)
                .withBeamSource(new ScoreBeamSource(List.of(), List.of(), origins));
    }

    private ScorePageInterpretation read(ScorePageInterpretation s) {
        return UnclaimedBeamRuns.capture(s, ink, ink.clone(), W, H);
    }

    private void draw(int count, int levels) {
        Arrays.fill(ink, (byte) 255);
        for (int i = 0; i < count; i++) {
            int x = 30 + 25 * i;
            var n = new ScoreNoteEvent(0, (x - 5f) / W, 4, 0, 1, .5f, false, 0, levels)
                    .withBeamAndStem(levels, 1);
            notes.add(count == 3 ? n.withTupletRatio(3, 2) : n);
            box(x - 10, 96, 11, 8, 0);
            box(x, 58, 2, 42, 0);
            if (i % 4 != 0) {
                box(x - 25, 58, 26, 5, 0);
                if (levels == 2) box(x - 25, 66, 26, 5, 0);
            }
        }
    }

    @Test public void tripletNeedsBothExposuresAndAllThreeStems() {
        draw(3, 1);
        var s = score(-1);
        var after = read(s);
        assertEquals(List.of(1, 1), after.beamSource().groups().get(0).bridges());
        assertEquals(s.notes(), after.notes());
        assertSame(after, read(after));
        var raw = ink.clone();
        box(54, 72, 4, 16, 255);
        assertSame(s, UnclaimedBeamRuns.capture(s, ink, raw, W, H));
        assertSame(s, UnclaimedBeamRuns.capture(s, raw, ink, W, H));
    }

    @Test public void neverSplitAContinuousRailOrOverwriteOwnership() {
        draw(8, 2);
        var s = score(-1);
        assertEquals(2, read(s).beamSource().groups().size());
        var reserved = score(2);
        assertSame(reserved, read(reserved));
        box(105, 58, 26, 5, 0);
        assertSame(s, read(s));
    }

    @Test public void rejectMissingInnerBeam() {
        draw(8, 2);
        box(61, 65, 12, 7, 255);
        var s = score(-1);
        assertSame(s, read(s));
    }
}
