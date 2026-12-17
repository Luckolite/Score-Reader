// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.Test;
import static org.junit.Assert.*;

public class AnchoredTripletRunsTest {
    private static ScoreNoteEvent note(float x, int staff, int beats) {
        return new ScoreNoteEvent(0, x, 4, staff, 2, staff == 0 ? .2f : .7f,
                false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0)
                .withBeamAndStem(beats == 0 ? 1 : 0, staff == 0 ? 1 : -1, beats);
    }

    private static ScorePageInterpretation example(float counter, int groups, int sustain) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var origins = new ArrayList<Optional<ScoreBeamSource.Anchor>>();
        for (float x : new float[] {.05f, .12f, .19f, .30f, .37f, .44f})
            notes.add(note(x, 1, 0).withTupletRatio(3, 2));
        notes.add(note(.53f, 1, sustain));
        notes.add(note(.05f, 0, 1));
        notes.add(note(counter, 0, 1));
        notes.add(note(.53f, 0, 2));
        for (int i = 0; i < notes.size(); i++)
            origins.add(Optional.of(new ScoreBeamSource.Anchor(0, i)));
        var src = new ScoreBeamSource(List.of(), List.of(), origins);
        for (int g = 0; g < groups; g++) {
            int i = g * 3;
            src = ClosedArpeggioTriplets.replaceGroups(src, List.of(i, i + 1, i + 2),
                    List.of(List.of(1, 1)), 1);
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withBeamSource(src).withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4)));
    }

    @Test public void twoRunsHandOffToHalfNoteWithoutMovingTheOtherStaff() {
        var score = example(.30f, 2, 2);
        var times = AnchoredTripletRuns.onsets(score);
        assertEquals(7, times.size());
        try (var session = ScoreNoteTiming.beginTimingSession(score)) {
            for (int i = 0; i <= 6; i++) {
                var note = score.notes().get(i);
                assertEquals(i / 3.0, times.get(note), 1e-7);
                assertEquals(i / 3.0, ScoreNoteTiming.beatInMeasure(note, score.notes(), 4), 1e-7);
            }
        }
    }

    @Test public void compoundMeterOrIncompleteEvidenceKeepsTheOriginalClock() {
        assertTrue(AnchoredTripletRuns.onsets(example(.30f, 1, 2)).isEmpty());
        assertTrue(AnchoredTripletRuns.onsets(example(.37f, 2, 2)).isEmpty());
        assertTrue(AnchoredTripletRuns.onsets(example(.30f, 2, 1)).isEmpty());
        var compound = example(.30f, 2, 2).withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8)));
        assertTrue(AnchoredTripletRuns.onsets(compound).isEmpty());
    }

    private static boolean beam(int from, int end, boolean cut, boolean doubleBeam) {
        byte[] ink = new byte[120 * 96];
        Arrays.fill(ink, (byte) 255);
        for (int x = from; x <= end; x++) {
            if (cut && x > 65 && x < 79) continue;
            for (int y = 68; y <= 78; y++) {
                ink[y * 120 + x] = 0;
                if (doubleBeam) ink[(y - 16) * 120 + x] = 0;
            }
        }
        var tips = new PairedTremoloInk.Stem[3];
        for (int i = 0; i < tips.length; i++)
            tips[i] = new PairedTremoloInk.Stem(30 + 30 * i, 20, 78);
        return AnchoredTripletRuns.isolatedBeam(ink, 120, 96, 16, -1, tips);
    }

    @Test public void aLongerBeamOrBrokenBridgeDoesNotQualify() {
        assertTrue(beam(30, 90, false, false));
        assertFalse(beam(30, 90, true, false));
        assertFalse(beam(10, 90, false, false));
        assertFalse(beam(30, 110, false, false));
        assertFalse(beam(30, 90, false, true));
    }
}
