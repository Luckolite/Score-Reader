// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class SharedSubdivisionGridTest {
    private static ScoreNoteEvent attack(int bar, float x, int staff, int step, int stem) {
        return new ScoreNoteEvent(bar, x, step, staff, 2, staff == 0 ? .3f : .7f, false, 0,
                1, 0, 0, 1, 0, 0, staff == 0 ? 30 : 18, false,
                0, false, 0, 0, 1, stem, ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }

    private static ScorePageInterpretation mixed(boolean marked, boolean shortBar) {
        var bars = List.of(new MeasureRegion(.05f, shortBar ? .22f : .43f, .1f, .9f),
                new MeasureRegion(.45f, .95f, .1f, .9f));
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int bar = 0; bar < 2; bar++) {
            int count = bar == 0 ? 3 : 5;
            for (int j = 0; j < count; j++) {
                float x = (j + .5f) / count;
                for (int staff = 0; staff < 2; staff++) {
                    if (j != count - 2) {
                        var high = attack(bar, x, staff, 8, 1);
                        if (j == count - 3 && staff == 0) high = high.withBeamDotsAndStem(0, 0, 1, 1);
                        notes.add(high);
                    }
                    var low = attack(bar, x, staff, j == count - 2 ? 1 : 4, -1);
                    if (marked && bar == 1 && j >= 2 && staff == 0) low = low.withTupletRatio(3, 2);
                    notes.add(low);
                }
            }
        }
        return new ScorePageInterpretation(bars, notes, 0, List.of(), List.of(),
                List.of(new ScoreMeterChange(0, 2, 4)), List.of());
    }

    @Test public void commonSubdivisionPreservesTheHeldVoiceAndOnlyShortensThePickup() {
        var fixed = SharedSubdivisionGrid.apply(mixed(true, true));
        assertTrue(fixed.openingPickup());
        assertEquals(1, ScoreOpeningDuration.provedQuarterBeats(fixed, 2), 0);
        assertFalse(Double.isFinite(ScoreOpeningDuration.provedClosingQuarterBeats(fixed, 2)));
        var positions = GrandStaffPulseClock.resolve(fixed);
        assertEquals(fixed.notes().size(), positions.size());
        for (var n : fixed.notes()) {
            var t = positions.get(n);
            if (n.measureIndex() == 1 && n.positionInMeasure() < .4) {
                assertEquals(.5, t.duration(), 0);
                assertEquals(1, n.tupletDivisor());
            } else {
                assertEquals(3, n.tupletDivisor());
                assertEquals(n.staffStep() == 8 && n.positionInMeasure() < .6 ? 2d / 3 : 1d / 3,
                        t.duration(), 1e-6);
                if (n.staffStep() == 1)
                    assertEquals(n.measureIndex() + 1d / 3, t.onset(), 1e-6);
            }
        }
    }

    @Test public void geometryAloneCannotProveTupletsOrAPickup() {
        var plain = mixed(false, true);
        assertSame(plain, SharedSubdivisionGrid.apply(plain));
        assertFalse(SharedSubdivisionGrid.apply(mixed(true, false)).openingPickup());
    }

    private static ScorePageInterpretation regular(boolean displaced) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int bar = 0; bar < 2; bar++) for (int j = 0; j < 9; j++) {
            float x = (j + .5f) / 9;
            if (bar == 1 && j == 4 && displaced) x += .075f;
            var moving = attack(bar, x, 0, j, 1);
            notes.add(bar == 0 ? moving.withTupletRatio(3, 2) : moving);
            if (j % 3 == 0) notes.add(attack(bar, x, 1, 3, -1).withBeamDotsAndStem(0, 0, -1, 1));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .48f, .1f, .9f),
                new MeasureRegion(.52f, .9f, .1f, .9f)), notes, 0, List.of(), List.of(),
                List.of(new ScoreMeterChange(0, 3, 4)), List.of());
    }

    @Test public void continuationKeepsAccompanimentOnItsOwnPulse() {
        var score = SharedSubdivisionGrid.apply(regular(false));
        var positions = GrandStaffPulseClock.resolve(score);
        for (var n : score.notes()) {
            assertEquals(n.staffIndex() == 0 ? 3 : 1, n.tupletDivisor());
            assertEquals(n.staffIndex() == 0 ? 1d / 3 : 1, positions.get(n).duration(), 1e-6);
        }
        var uneven = regular(true);
        assertSame(uneven, SharedSubdivisionGrid.apply(uneven));
    }
}
