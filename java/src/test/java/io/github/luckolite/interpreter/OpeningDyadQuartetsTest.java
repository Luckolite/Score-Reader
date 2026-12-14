// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class OpeningDyadQuartetsTest {
    @Test
    public void movingSixteenthsExchangeStaffsWithoutMovingTheLowerRestIntoTheNextBar() {
        int w = 400, h = 360;
        byte[] ink = new byte[w * h];
        java.util.Arrays.fill(ink, (byte) 255);
        for (int i = 0; i < 2; i++) {
            int left = i == 0 ? 63 : 209;
            for (int x = left; x <= left + (i == 0 ? 96 : 120); x++) {
                int y = i == 0 ? 306 - (x - left) / 2 : 43 + (x - left) / 2;
                for (int k = -5; k <= 5; k++) {
                    ink[(y - 7 + k) * w + x] = 0;
                    ink[(y + 7 + k) * w + x] = 0;
                }
            }
        }
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 5; i++) {
            float x = (32 + 32 * i) / 320f;
            notes.add(new ScoreNoteEvent(1, x, i == 0 ? -3 : 3, 1, 2, i == 0 ? .75f : .65f,
                    false, 0, 2).withBeamAndStem(i == 4 ? 1 : i == 1 ? 0 : 2, -1, i == 1 ? 1 : 0));
        }
        for (int i = 0; i < 5; i++) {
            float x = i == 0 ? .1f : (120 + 40 * i) / 320f;
            notes.add(new ScoreNoteEvent(1, x, 6, 1, 2, .6f, false, 0, 2)
                    .withBeamAndStem(i == 1 ? 0 : 2, 1, i == 1 ? 1 : 0));
        }
        for (int i = 0; i <= 1; i++)
            notes.add(new ScoreNoteEvent(1, i == 0 ? .1f : .5f, -2, 0, 2, .3f, i == 1, 0, 0)
                    .withBeamAndStem(0, 1, 1));
        var bar = new MeasureRegion(.1f, .9f, .1f, .9f);
        var page = new ScorePageInterpretation(List.of(bar, bar, bar), notes)
                .withRests(List.of(new ScoreRestEvent(1, .78f, .72f, .03f, 1, 2, .5)));
        var edits = new java.util.IdentityHashMap<ScoreNoteEvent, ScoreNoteEvent>();
        var broken = ink.clone();
        java.util.Arrays.fill(broken, 0, h * w / 2, (byte) 255);
        assertTrue(!OpeningDyadQuartets.repairExchange(page, notes, 1, ink, broken, w, h, edits));
        assertTrue(edits.isEmpty());
        assertTrue(OpeningDyadQuartets.repairExchange(page, notes, 1, ink, ink.clone(), w, h, edits));
        assertTrue(!edits.get(notes.get(6)).tiedFromPrevious());
        var bowed = ink.clone();
        for (int x = 72; x <= 200; x++) {
            float t = (x - 72) / 128f;
            int y = Math.round(216 - 16 * (1.25f + 4 * t * (1 - t)));
            for (int k = -1; k <= 1; k++) bowed[(y + k) * w + x] = 0;
        }
        assertTrue(OpeningDyadQuartets.repairExchange(page, notes, 1, bowed, ink, w, h, edits));
        assertTrue(!edits.get(notes.get(6)).tiedFromPrevious());
        var straight = ink.clone();
        java.util.Arrays.fill(straight, 180 * w, 181 * w, (byte) 0);
        assertTrue(OpeningDyadQuartets.repairExchange(page, notes, 1, straight, straight.clone(), w, h, edits));
        assertTrue(!edits.get(notes.get(6)).tiedFromPrevious());
        assertTrue(OpeningDyadQuartets.repairExchange(page, notes, 1, bowed, bowed.clone(), w, h, edits));
        assertTrue(edits.get(notes.get(6)).tiedFromPrevious());
        assertTrue(!edits.get(notes.get(7)).tiedFromPrevious());
        var fixed = page.withNotes(notes.stream().map(n -> edits.getOrDefault(n, n)).toList(),
                java.util.stream.IntStream.range(0, notes.size()).boxed().toList());
        try (var session = ScoreNoteTiming.beginTimingSession(fixed)) {
            double[] expected = {0, .25, .5, .75, 1, 0, 1, 1.25, 1.5, 1.75, 0, 1};
            for (int i = 0; i < expected.length; i++) {
                var placement = ScoreNoteTiming.writtenPlacement(fixed.notes().get(i), fixed.notes(), 2).orElseThrow();
                assertEquals(expected[i], placement.onsetBeats(), 0);
                assertEquals(i == 4 ? .5 : i == 5 || i == 10 ? 1 : .25, placement.durationBeats(), 0);
            }
        }
    }

    @Test
    public void writesBothOpeningHeadsOnTheFirstOfEightSixteenthAttacks() {
        var score = page(false);
        assertEquals(9, OpeningDyadQuartets.onsets(score).size());
        try (var session = ScoreNoteTiming.beginTimingSession(score)) {
            for (int i = 0; i < 9; i++) {
                var bass = score.notes().get(i);
                assertEquals(Math.max(0, i - 1) * .25,
                        ScoreNoteTiming.beatInMeasure(bass, score.notes(), 2), 0);
                assertEquals(.25, ScoreNoteTiming.resolvedWrittenDurationBeats(bass, score.notes(), 2), 0);
            }
            assertTrue(java.util.stream.IntStream.range(0, 9).anyMatch(i ->
                    ScoreNoteTiming.beatInMeasure(score.notes().get(i), score.notes(), 4)
                            != Math.max(0, i - 1) * .25));
        }
    }

    @Test
    public void refusesAReplacedUpperEighthOrAnExplicitBassRest() {
        assertTrue(OpeningDyadQuartets.onsets(page(true)).isEmpty());
        var score = page(false).withRests(List.of(new ScoreRestEvent(
                0, .34f, .74f, .03f, 1, 2, .5f, ScoreRestEvent.Kind.LITERAL)));
        assertTrue(OpeningDyadQuartets.onsets(score).isEmpty());
    }

    private static ScorePageInterpretation page(boolean differentRhythm) {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(note(.17f, -4, 1, 2, 1, 0, 0));
        for (int i = 0; i < 8; i++)
            notes.add(note(.17f + i * .105f, -2 + i % 5, 1, 2, 1, 0, 0));
        notes.add(note(.07f, 5, 0, 1, 1, 0, NoteOrnament.GRACE));
        notes.add(note(.19f, 12, 0, differentRhythm ? 0 : 1, -1, differentRhythm ? 1 : 0, 0));
        notes.add(note(.415f, 7, 0, 0, -1, 1, 0));
        notes.add(note(.82f, 7, 0, 1, -1, 0, 0));
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .9f, .2f, .8f)), notes);
    }

    private static ScoreNoteEvent note(float x, int step, int staff, int beams, int stem,
            float value, int ornaments) {
        float y = (staff == 0 ? .42f : .74f) - step * .008f;
        return new ScoreNoteEvent(0, x, step, staff, 2, y, false, 0, beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, value, 1, 0, ornaments, staff == 0 ? 30 : 18,
                false, 0, false, 0, 0, 1, stem,
                ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }
}
