// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class ParallelOpeningChordsTest {
    @Test public void matchingHandsCarryUnequalWrittenSpansUntilPrintedMeter() {
        var input = study(2, false);
        assertTrue(FreeTimeCadenza.spans(input).isEmpty());
        var aligned = FreeTimeCadenza.alignOpeningChords(input);
        assertEquals(input.meterChanges(), aligned.meterChanges());
        assertTrue(aligned.notes().stream().allMatch(n -> n.beamCount() == 2 && n.augmentationDots() == 0));
        assertEquals(Map.of(0, 5.25, 1, 5.5), FreeTimeCadenza.spans(aligned));
        var meter = new ScoreMeterMap(4, aligned.meterChanges())
                .withFreeTimeSpans(FreeTimeCadenza.spans(aligned), 3);
        assertEquals(10.75, meter.startBeat(2), 0);
        assertEquals(3, meter.quarterBeatsInMeasure(2), 0);
        assertSame(aligned, FreeTimeCadenza.alignOpeningChords(aligned));
    }

    @Test public void anExplicitMeterOrMutuallyShortRailsBlockExpansion() {
        for (var input : List.of(study(0, false), study(1, false), study(2, true))) {
            assertSame(input, FreeTimeCadenza.alignOpeningChords(input));
            assertTrue(FreeTimeCadenza.spans(input).isEmpty());
        }
    }

    private static ScorePageInterpretation study(int firstMeter, boolean both) {
        var bars = List.of(new MeasureRegion(.05f, .93f, .05f, .30f),
                new MeasureRegion(.05f, .93f, .35f, .60f), new MeasureRegion(.05f, .51f, .65f, .90f));
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int bar = 0; bar < 2; bar++) {
            for (int i = 0; i < 21 + bar; i++) {
                for (int hand = 0; hand < 2; hand++) {
                    boolean lost = i == 7 && (hand == 0 || both);
                    for (int j = 0; j < 2; j++)
                        notes.add(new ScoreNoteEvent(bar, .03f + i * .94f / (20 + bar), j * 2, hand, 2,
                                .12f + .3f * bar + .12f * hand - j * .02f, false, lost ? 1 : 0, lost ? 1 : 2));
                }
            }
        }
        return new ScorePageInterpretation(bars, notes, 0, List.of(), List.of(),
                List.of(new ScoreMeterChange(firstMeter, 3, 4)));
    }
}
