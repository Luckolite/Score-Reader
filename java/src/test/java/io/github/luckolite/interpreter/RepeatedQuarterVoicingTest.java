// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RepeatedQuarterVoicingTest {
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(60, 140, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(240, 320, 20, 1, 2));

    private static ScorePageInterpretation bar(int beats, int hand, int flagStem, boolean stagger) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < beats; i++) {
            for (int staff = 0; staff < 2; staff++) {
                for (int step : new int[] {0, 2, 4}) {
                    boolean flag = i == 1 && step == 2 && staff == hand;
                    float x = (i + .2f) / beats + (stagger && staff == 1 ? .05f : 0);
                    notes.add(new ScoreNoteEvent(0, x, step, staff, 2, .25f + .4f * staff - .02f * step,
                            false, 0, flag ? 1 : 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, flag ? 0 : 1)
                            .withStemDirection(flag ? flagStem : 1));
                }
            }
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .1f, .9f)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, beats, 4)));
    }

    private static ScorePageInterpretation fix(ScorePageInterpretation page) {
        return PairedChordHeads.repeatedQuarters(page, 1000, STAFFS);
    }

    @Test public void bothHandsAndDifferentMeters() {
        for (int beats : new int[] {3, 4, 5}) for (int hand : new int[] {0, 1}) {
            var source = bar(beats, hand, 0, false);
            var corrected = fix(source);
            var expected = new ArrayList<>(source.notes());
            int i = 7 + hand * 3;
            expected.set(i, expected.get(i).withBeamAndStem(0, 0, 1f));
            assertEquals(expected, corrected.notes());
            assertSame(corrected, fix(corrected));
        }
    }

    @Test public void preserveIndependentStemStaggerRestAndMissingMeter() {
        var source = bar(4, 0, 0, false);
        for (var page : List.of(bar(3, 1, -1, false), bar(4, 0, 0, true),
                source.withRests(List.of(new ScoreRestEvent(0, .4f, .4f, .08f, 0, 2))),
                source.withMeterChanges(List.of()))) assertSame(page, fix(page));
    }
}
