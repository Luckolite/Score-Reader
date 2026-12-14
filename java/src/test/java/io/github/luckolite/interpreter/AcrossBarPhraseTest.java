// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

public class AcrossBarPhraseTest {
    private static final int W = 640, H = 480;
    private static final ScoreSlurSource EMPTY = ScoreSlurSource.empty(8);

    @Test
    public void oneBowCrossesTheStemReversal() {
        byte[] ink = page(false);
        var source = read(EMPTY, ink, ink.clone(), false, Set.of());
        assertEquals(1, source.spans().size());
        assertEquals(1, source.spans().get(0).evidence().size());
        assertSame(source, read(source, ink, ink.clone(), false, Set.of()));
        assertSame(EMPTY, read(EMPTY, ink, ink.clone(), false, Set.of(new PrintedSlurOwners.Tie(0, 7))));
    }

    @Test
    public void bothPrintedEdgesBecomeOneSlurWithTwoPiecesOfEvidence() {
        byte[] ink = page(true);
        var result = read(EMPTY, ink, ink.clone(), true, Set.of());
        assertEquals(1, result.spans().size());
        var span = result.spans().get(0);
        assertEquals(0, span.start().noteIndex());
        assertEquals(7, span.end().noteIndex());
        assertEquals(ScoreSlurSpan.Placement.ABOVE, span.placement());
        assertEquals(2, span.evidence().size());
    }

    @Test
    public void aDetachedBarEndOrMissingIncomingInkBlocksTheJoin() {
        byte[] ink = page(true);
        byte[] clipped = ink.clone();
        for (int y = 40; y < 120; y++)
            Arrays.fill(clipped, y * W + 515, y * W + 550, (byte) 245);
        assertSame(EMPTY, read(EMPTY, clipped, clipped.clone(), true, Set.of()));
        byte[] missing = ink.clone();
        Arrays.fill(missing, 270 * W, 340 * W, (byte) 245);
        assertSame(EMPTY, read(EMPTY, ink, missing, true, Set.of()));
        assertSame(EMPTY, read(EMPTY, missing, ink, true, Set.of()));
    }

    private static ScoreSlurSource read(ScoreSlurSource source, byte[] raw, byte[] ready,
            boolean wrap, Set<PrintedSlurOwners.Tie> ties) {
        var staffs = List.of(new PlayingTechniqueDetector.Staff(120, 192, 18, 0, 2),
                new PlayingTechniqueDetector.Staff(340, 412, 18, 0, 2));
        var measures = wrap
                ? List.of(new MeasureRegion(.55f, .84f, .2f, .5f), new MeasureRegion(.10f, .4f, .65f, .95f))
                : List.of(new MeasureRegion(.10f, .375f, .2f, .5f), new MeasureRegion(.375f, .65f, .2f, .5f));
        var notes = new ArrayList<ScoreNoteEvent>();
        var heads = new ArrayList<PrintedSlurOwners.Head>();
        for (int i = 0; i < 8; i++) {
            int y = wrap && i >= 4 ? 376 : 156;
            notes.add(new ScoreNoteEvent(i / 4, (i % 4 + .5f) / 4, 4, 0, 2, y / (float) H,
                    false, 0, 1, 2, 0, 1, 0, 0, 30, false, 0, false, 0, 0, 1,
                    !wrap && i < 4 ? 1 : -1, ScoreNoteEvent.Kind.PITCHED));
            heads.add(new PrintedSlurOwners.Head(i, headX(wrap, i), y, 0, 2, 0, i * 5040L, 70 + i));
        }
        return LongTerminalPhrase.appendAcrossBars(source, notes, measures, 0, heads, staffs,
                raw, ready, W, H, ties);
    }

    private static int headX(boolean wrap, int i) {
        return wrap ? (i < 4 ? 390 : 100) + i % 4 * 40 : 100 + i * 40;
    }

    private static byte[] page(boolean wrap) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 245);
        for (int i = 0; i < 8; i++) {
            int center = wrap && i >= 4 ? 376 : 156;
            int x = headX(wrap, i);
            for (int y = center - 5; y <= center + 5; y++)
                Arrays.fill(ink, y * W + x - 7, y * W + x + 8, (byte) 0);
        }
        if (wrap) {
            arch(ink, 390, 538, 100);
            arch(ink, 65, 220, 320);
        } else arch(ink, 100, 380, 100);
        return ink;
    }

    private static void arch(byte[] ink, int left, int right, int base) {
        for (int x = left; x <= right; x++) {
            float t = (x - left) / (float) (right - left);
            int y = Math.round(base - 24 * 4 * t * (1 - t));
            for (int i = y - 1; i <= y + 1; i++) ink[i * W + x] = 60;
        }
    }
}
