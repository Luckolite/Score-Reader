// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnsemblePhrasePulseTest {
    private static ScoreNoteEvent n(int staff, float x, int step, int beams, int value) {
        return new ScoreNoteEvent(0, x, step, staff, 3, .20f + .30f * staff, false, 0, beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, value).withStemDirection(value == 4 ? 0 : 1);
    }

    @Test public void pairedResponseNeedsIndependentClosingPulseAndMatchingContour() {
        for (int control = 0; control < 3; control++) {
            var row = new ArrayList<ScoreNoteEvent>();
            row.add(n(2, .1f, 1, 0, 4));
            for (int i = 0; i < 4; i++) {
                row.add(n(0, .1f + .12f * i, 5 - i, 1, 0));
                row.add(n(1, .58f + .11f * i, 4 + i, 1, 0));
                row.add(n(2, .58f + .11f * i, control == 1 && i == 2 ? 8 : i, 1, 0));
            }
            row.add(n(0, control == 2 ? .75f : .58f, 4, 0, 2));
            var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            EnsemblePhrasePulse.place(row, List.of(), out);
            if (control != 0) assertTrue(out.isEmpty());
            else {
                assertEquals(8, out.size());
                assertEquals(2.5, out.get(row.get(6)).onset(), .0001);
            }
        }
    }

    @Test public void incompleteInnerVoiceMustMatchEveryPresentColumn() {
        for (boolean aligned : new boolean[]{true, false}) {
            var row = new ArrayList<ScoreNoteEvent>();
            row.add(n(2, .1f, 1, 0, 4));
            row.add(n(1, .1f, 4, 0, 2));
            row.add(n(2, .1f, 6, 0, 2).withBeamDotsAndStem(0, 1, 1, 2));
            for (int i = 0; i < 4; i++) {
                row.add(n(1, .55f + .12f * i, 4 - i, 1, 0));
                if (i != 1) row.add(n(2, .55f + .12f * i + (!aligned && i == 2 ? .07f : 0), 6 - i, 1, 0));
            }
            var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            EnsemblePhrasePulse.place(row, List.of(), out);
            if (aligned) assertEquals(2, out.get(row.get(2)).duration(), .0001);
            else assertTrue(out.isEmpty());
        }
    }

    @Test public void thickRailMustContinuePastBothStrokeTips() {
        byte[] gray = new byte[200 * 200];
        for (boolean finite : new boolean[]{true, false}) {
            Arrays.fill(gray, (byte) 255);
            for (int x = 0; x < 200; x++) {
                int radius = finite && Math.abs(x - 100) > 17 ? 0 : 2;
                for (int y = 100 - radius; y <= 100 + radius; y++) gray[y * 200 + x] = 0;
                gray[84 * 200 + x] = 0;
                gray[116 * 200 + x] = 0;
            }
            assertEquals(!finite, PrintedRuleInkOwnership.matchesLedgerStack(gray, 200, 200, 100, 100,
                    68, 16, 0, 160));
        }
    }
}
