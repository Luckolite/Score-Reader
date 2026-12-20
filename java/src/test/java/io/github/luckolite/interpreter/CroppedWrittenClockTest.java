// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class CroppedWrittenClockTest {
    private static List<MeasureRegion> measures() {
        return java.util.stream.IntStream.range(0, 4)
                .mapToObj(i -> new MeasureRegion(i / 4f, (i + 1) / 4f, .1f, .9f)).toList();
    }

    private static ScoreNoteEvent note(int m, int staff, float x, float duration, int stem) {
        return new ScoreNoteEvent(m, x, 4, staff, 2, staff == 0 ? .3f : .7f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, duration).withStemDirection(stem);
    }

    private static List<ScoreNoteEvent> passage(boolean completeOtherHand) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int bar = 0; bar < 4; bar++) {
            for (int beat = 0; beat < 4; beat++) {
                float x = .1f + .24f * beat;
                notes.add(note(bar, 0, x, .5f, 1));
                if (completeOtherHand) notes.add(note(bar, 1, x, 1f, -1));
            }
            if (!completeOtherHand) {
                notes.add(note(bar, 1, .1f, 1f, 1));
                notes.add(note(bar, 1, .1f, .5f, -1));
                notes.add(note(bar, 1, .35f, .5f, -1));
                notes.add(note(bar, 1, .6f, 1f, 1));
            }
        }
        return notes;
    }

    @Test public void repeatedCompleteHandSupportsOmittedMeterDespiteIndependentVoices() {
        assertEquals(new ScoreMeterChange(0, 2, 4),
                WrittenMeterLaneEvidence.croppedMeter(measures(), passage(false), 2048, 520));
    }

    @Test public void contraryCompleteHandAndNonCroppedPagesPreventInference() {
        assertNull(WrittenMeterLaneEvidence.croppedMeter(measures(), passage(true), 2048, 520));
        assertNull(WrittenMeterLaneEvidence.croppedMeter(measures(), passage(false), 2048, 2900));
        assertNull(WrittenMeterLaneEvidence.croppedMeter(measures().subList(0, 2),
                passage(false), 2048, 520));
    }
}
