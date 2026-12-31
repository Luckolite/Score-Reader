// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;

public final class SystemBeamRecoveryTest {
    @org.junit.Test
    public void retryRetainsOnlyVerifiedSystemsWithGlobalOwners() {
        verifySystems(3);
        verifySystems(2);
    }

    private void verifySystems(int lines) {
        byte[] gray = new byte[120 * 128 * lines];
        var notes = new ArrayList<ScoreNoteEvent>();
        var bars = new ArrayList<MeasureRegion>();
        var staffs = new ArrayList<PlayingTechniqueDetector.Staff>();
        for (int i = 0; i < lines; i++) {
            byte[] system = PrintedBeamIntakeTest.raw(1, true, i != 1, false);
            System.arraycopy(system, 0, gray, i * system.length, system.length);
            bars.add(new MeasureRegion(0, 1, i / (float) lines, (i + 1f) / lines - .001f));
            staffs.add(new PlayingTechniqueDetector.Staff(40 + i * 128, 88 + i * 128, 12, 0, 1));
            for (int x : new int[] {20, 88})
                notes.add(new ScoreNoteEvent(i, x / 120f, 0, 0, 1, (i + 88 / 128f) / lines, false, 0, 1));
        }
        var score = new ScorePageInterpretation(bars, notes);
        var recovered = PrintedBeamSource.recoverSystems(score, new byte[gray.length], gray,
                120, 128 * lines, staffs, 3);
        org.junit.Assert.assertEquals(lines - 1, recovered.beamSource().groups().size());
        org.junit.Assert.assertEquals(lines == 2 ? List.of(0, 1) : List.of(0, 1, 4, 5),
                recovered.beamSource().resolve().groups().stream()
                .flatMap(g -> g.columns().stream()).flatMap(c -> c.owners().stream()).toList());
        org.junit.Assert.assertEquals(score.notes(), recovered.notes());
        org.junit.Assert.assertSame(recovered, PrintedBeamSource.recoverSystems(recovered, new byte[gray.length],
                gray, 120, 128 * lines, staffs, 3));
    }
}
