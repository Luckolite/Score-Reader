// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public class PairedCutInkTest {
    private static final int W = 430, H = 320, GAP = 16;
    private final byte[] labels = new byte[W * H], raw = new byte[W * H];

    public PairedCutInkTest() {
        Arrays.fill(raw, (byte) 255);
        for (int center : new int[]{80, 240}) {
            for (int i = -2; i <= 2; i++)
                Arrays.fill(raw, (center + i * GAP) * W + 10, (center + i * GAP) * W + W - 10, (byte) 40);
            for (int dy = -24; dy <= 24; dy++)
                Arrays.fill(labels, (center + dy) * W + 40, (center + dy) * W + 54, (byte) 3);
        }
    }

    private void meter(int x, int y, boolean cut) {
        for (int u = -18; u <= 18; u++) for (int v = -24; v <= 24; v++) {
            double outer = u*u / 225. + v*v / 289.;
            double inner = (u-3)*(u-3) / 121. + v*v / 196.;
            if (outer <= 1 && inner >= 1 && (u < 0 || Math.abs(v) > 6)
                    || (u-9)*(u-9)+(v+8)*(v+8) < 36 || cut && Math.abs(u) <= 1)
                raw[(y+v)*W+x+u] = 0;
        }
    }

    private static ScoreNoteEvent event(int x, int y) {
        return new ScoreNoteEvent(0, (x-120)/280f, 4, y < 160 ? 0 : 1, 2, y/(float) H, false, 0,
                2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0);
    }

    private MeterChangeDetector.OpeningMeterOwnership read(List<ScoreNoteEvent> notes, byte[] prepared) {
        return PairedStaffHeader.ownSingle(new MeterChangeDetector.OpeningMeterOwnership(notes, null),
                List.of(new PlayingTechniqueDetector.Staff(48, 112, GAP, 0, 2),
                        new PlayingTechniqueDetector.Staff(208, 272, GAP, 1, 2)),
                List.of(new MeasureRegion(120f/W,400f/W,30f/H,290f/H)),
                labels, prepared, raw, W, H);
    }

    @Test public void bothCutsOwnSplitHeadsAndKeepThePickup() {
        meter(128,80,true);
        meter(130,240,true);
        var pickup = event(177,278);
        var result = read(List.of(event(120,80),event(134,73),event(130,240),pickup),raw);
        assertEquals(new ScoreMeterChange(0,2,2),result.meter());
        assertEquals(List.of(pickup),result.notes());
    }

    @Test public void rejectCommonTimeMissingSourceAndUnalignedCopies() {
        var notes = List.of(event(125,80),event(190,240));
        meter(128,80,true);
        meter(130,240,false);
        assertNull(read(notes,raw).meter());
        byte[] before = raw.clone();
        meter(130,240,true);
        assertNull(read(notes,before).meter());
        assertNull(read(List.of(event(130,80)),raw).meter());
        var shifted = new PairedCutInkTest();
        shifted.meter(128,80,true);
        shifted.meter(146,240,true);
        assertNull(shifted.read(notes,shifted.raw).meter());
    }
}
