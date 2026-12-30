// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class PairedDetachedFlagsTest {
    private static final int W = 760, H = 220;
    private static final ScoreMeterChange COMMON = new ScoreMeterChange(0, 4, 4);
    private final byte[] ink = new byte[W * H];
    private final List<PlayingTechniqueDetector.Staff> staffs = List.of(
            new PlayingTechniqueDetector.Staff(40, 80, 10, 0, 2),
            new PlayingTechniqueDetector.Staff(140, 180, 10, 1, 2));

    private ScorePageInterpretation page(int offset) {
        Arrays.fill(ink, (byte) 255);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int staff = 0; staff < 2; staff++) {
            int y = 60 + staff * 100;
            int sign = staff == 0 ? -1 : 1;
            for (int i = 0; i < 16; i++) {
                int x = 48 + 44 * i + (staff == 1 && i == 7 ? offset : 0);
                notes.add(new ScoreNoteEvent(0, x / (float) W, 4, staff, 2, y / (float) H,
                        false, i == 2 ? 1 : 0, i == 6 ? 1 : 2, 2, 0).withStemDirection(sign));
                int shaft = x + 5 * sign;
                for (int d = 0; d <= 35; d++) ink[(y - sign * d) * W + shaft] = 0;
                for (int col = 1; col <= 9; col++)
                    for (int d : new int[]{2, 3, 4, 10, 11, 12})
                        ink[(y - sign * (35 - col - d)) * W + shaft + col] = 0;
            }
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(COMMON));
    }

    private ScorePageInterpretation repair(ScorePageInterpretation page) {
        return DenseFlagClosure.apply(page, ink, ink.clone(), W, H, staffs);
    }

    @Test public void pairedColumnsSupportBothCompleteVoices() {
        var before = page(0);
        var after = repair(before);
        assertEquals(32, after.notes().size());
        assertTrue(after.notes().stream().allMatch(n -> n.beamCount() == 2 && n.augmentationDots() == 0));
        assertSame(after, repair(after));
    }

    @Test public void simultaneousAttacksMustHaveMatchingColumns() {
        var before = page(6);
        assertSame(before, repair(before));
    }

    @Test public void pickupAndIncompatibleMeterEvidencePreventClosure() {
        var pickup = page(0).withOpeningPickup(true);
        assertSame(pickup, repair(pickup));
        var conflict = page(0).withMeterChanges(List.of(COMMON, new ScoreMeterChange(0, 3, 4)));
        assertSame(conflict, repair(conflict));
        var shorter = page(0).withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)));
        assertSame(shorter, repair(shorter));
    }
}
