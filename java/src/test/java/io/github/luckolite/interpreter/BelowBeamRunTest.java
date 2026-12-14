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

public class BelowBeamRunTest {
    private static final int WIDTH = 340, HEIGHT = 220;
    private static final ScoreSlurSource EMPTY = ScoreSlurSource.empty(7);

    @Test
    public void beamGroupsShareOneCurveAcrossABarAndKeepTheLowerChordOwner() {
        byte[] ink = page(true, true);
        var result = recover(EMPTY, ink, ink.clone(), Set.of());
        assertEquals(1, result.spans().size());
        var bow = result.spans().get(0);
        assertEquals(1, bow.start().noteIndex());
        assertEquals(6, bow.end().noteIndex());
        assertEquals(ScoreSlurSpan.Placement.BELOW, bow.placement());
        assertSame(result, recover(result, ink, ink.clone(), Set.of()));
    }

    @Test
    public void aStraightRuleOrDetachedCurveAloneIsInsufficient() {
        for (byte[] ink : List.of(page(false, true), page(true, false)))
            assertSame(EMPTY, recover(EMPTY, ink, ink.clone(), Set.of()));
    }

    @Test
    public void noSinglePlaneOrTieCanProduceASlur() {
        byte[] ink = page(true, true);
        byte[] cut = ink.clone();
        for (int y = 125; y < HEIGHT; y++)
            Arrays.fill(cut, y * WIDTH + 95, y * WIDTH + 110, (byte) 248);
        assertSame(EMPTY, recover(EMPTY, ink, cut, Set.of()));
        assertSame(EMPTY, recover(EMPTY, cut, ink, Set.of()));
        assertSame(EMPTY, recover(EMPTY, ink, ink.clone(), Set.of(new PrintedSlurOwners.Tie(1, 6))));
    }

    private static ScoreSlurSource recover(ScoreSlurSource source, byte[] raw, byte[] prepared,
            Set<PrintedSlurOwners.Tie> ties) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var heads = new ArrayList<PrintedSlurOwners.Head>();
        for (int i = 0; i <= 6; i++) {
            int attack = Math.max(0, i - 1);
            int x = 60 + attack * 42;
            int y = i == 0 ? 50 : 90 - attack % 2 * 9;
            notes.add(new ScoreNoteEvent(attack / 3, (attack % 3 + .5f) / 3, (99 - y) / 9,
                    0, 2, y / (float) HEIGHT, false, 0, 1, 2, 0, 1, 0, 0, 30, false, 0, false, 0,
                    0, 1, i == 0 ? 1 : -1, ScoreNoteEvent.Kind.PITCHED));
            heads.add(new PrintedSlurOwners.Head(i, x, y, 0, 2, 0, attack * 5040L, 65 + i));
        }
        return BeamedPairSlurs.appendBelowBeamRuns(source, notes, 0, heads,
                List.of(new PlayingTechniqueDetector.Staff(27, 99, 18, 0, 2)),
                raw, prepared, WIDTH, HEIGHT, ties);
    }

    private static byte[] page(boolean bowed, boolean beam) {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 248);
        if (beam) for (int y = 115; y <= 124; y++) {
            Arrays.fill(gray, y * WIDTH + 50, y * WIDTH + 139, (byte) 15);
            Arrays.fill(gray, y * WIDTH + 176, y * WIDTH + 266, (byte) 15);
        }
        for (int x = 56; x <= 260; x++) {
            float t = (x - 56) / 204f;
            int center = Math.round(130 + (bowed ? 15 * 4 * t * (1 - t) : 0));
            for (int y = center - 1; y <= center + 1; y++) gray[y * WIDTH + x] = 60;
        }
        for (int y = 90; y < 175; y++)
            Arrays.fill(gray, y * WIDTH + 158, y * WIDTH + 161, (byte) 40);
        return gray;
    }
}
