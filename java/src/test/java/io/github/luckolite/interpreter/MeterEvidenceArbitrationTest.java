// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import org.junit.Test;

public final class MeterEvidenceArbitrationTest {
    private static final ScoreMeterChange TWO_FOUR = new ScoreMeterChange(0, 2, 4);
    private static final ScoreMeterChange THREE_FOUR = new ScoreMeterChange(0, 3, 4);
    private static final ScoreMeterChange FOUR_FOUR = new ScoreMeterChange(0, 4, 4);
    private static final ScoreMeterChange FIVE_EIGHT = new ScoreMeterChange(0, 5, 8);

    @Test public void earlyAndLateFragmentsCannotOutvoteOrErasePrintedMeter() {
        for (float[] x : List.of(new float[]{.08f, .26f}, new float[]{.49f, .72f})) {
            var notes = repeated(x, new float[]{1, 1});
            assertNull(MeterChangeDetector.resolveConflict(Set.of(TWO_FOUR, FOUR_FOUR), notes, 2));
            assertFalse(MeterChangeDetector.contradictedByWrittenBars(FOUR_FOUR, notes, 2));
        }
    }

    @Test public void graceCannotVoteForAnExtraWrittenHalfBeat() {
        var notes = new ArrayList<>(repeated(new float[]{.12f, .59f}, new float[]{1, 1}));
        for (int bar = 0; bar < 2; bar++)
            notes.add(note(bar, 0, 1, .04f, .5f, 1).withArticulations(NoteOrnament.GRACE));
        assertEquals(TWO_FOUR, MeterChangeDetector.resolveConflict(Set.of(TWO_FOUR, FIVE_EIGHT), notes, 2));
        assertFalse(MeterChangeDetector.contradictedByWrittenBars(TWO_FOUR, notes, 2));
    }

    @Test public void simultaneousOpposedVoicesCannotSupplyOneClockByTakingMaxima() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int bar = 0; bar < 2; bar++) {
            notes.add(note(bar, 0, 1, .08f, 2, 1));
            notes.add(note(bar, 0, 1, .08f, 1, -1));
            notes.add(note(bar, 0, 1, .62f, 1, -1));
        }
        assertNull(MeterChangeDetector.resolveConflict(Set.of(THREE_FOUR, FOUR_FOUR), notes, 2));
        assertFalse(MeterChangeDetector.contradictedByWrittenBars(FOUR_FOUR, notes, 2));
    }

    @Test public void twoDifferentRecurringClocksCannotBothServeAsAUniqueContradiction() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int bar = 0; bar < 2; bar++) {
            notes.add(note(bar, 0, 2, .07f, 1, 1));
            notes.add(note(bar, 0, 2, .59f, 1, 1));
            for (int i = 0; i < 3; i++)
                notes.add(note(bar, 1, 2, .07f + .30f * i, 1, -1));
        }
        assertFalse(MeterChangeDetector.contradictedByWrittenBars(FOUR_FOUR, notes, 2));
        assertNull(MeterChangeDetector.resolveConflict(Set.of(TWO_FOUR, THREE_FOUR), notes, 2));
    }

    @Test public void repeatedPartialLaneMakesCompetingPrintedClocksInconclusive() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int bar = 0; bar < 2; bar++)
            for (int i = 0; i < 3; i++)
                notes.add(note(bar, 0, 2, .07f + .31f * i, 1, 1));

        notes.add(note(0, 1, 2, .08f, 1, -1));
        notes.add(note(0, 1, 2, .27f, 1, -1));
        assertEquals(THREE_FOUR, MeterChangeDetector.resolveConflict(Set.of(TWO_FOUR, THREE_FOUR), notes, 2));

        notes.add(note(1, 1, 2, .08f, 1, -1));
        notes.add(note(1, 1, 2, .27f, 1, -1));
        assertNull(MeterChangeDetector.resolveConflict(Set.of(TWO_FOUR, THREE_FOUR), notes, 2));
    }

    @Test public void repeatedCompleteClocksPreserveValidRejectionAndResolution() {
        var notes = repeated(new float[]{.07f, .38f, .69f}, new float[]{1, 1, 1});
        assertEquals(THREE_FOUR, MeterChangeDetector.resolveConflict(Set.of(THREE_FOUR, FOUR_FOUR), notes, 2));
        assertTrue(MeterChangeDetector.contradictedByWrittenBars(FOUR_FOUR, notes, 2));
        assertFalse(MeterChangeDetector.contradictedByWrittenBars(FOUR_FOUR, notes, 1));
        assertFalse(MeterChangeDetector.contradictedByWrittenBars(THREE_FOUR, notes, 2));
        assertNull(MeterChangeDetector.resolveConflict(
                Set.of(THREE_FOUR, new ScoreMeterChange(0, 6, 8)), notes, 2));
    }

    @Test public void legacyRepairKeepsSourceEvidenceAndRetainedTiming() {
        var bad = new ScoreMeterChange(0, 1, 1);
        var notes = repeated(new float[]{.07f, .38f, .69f}, new float[]{1, 1, 1});
        var page = new ScorePageInterpretation(
                Collections.nCopies(2, new MeasureRegion(.1f, .9f, .1f, .9f)), notes)
                .withMeterChanges(List.of(bad));
        var origin = new ScoreClockContextSource.Origin("a".repeat(64), 0, 1, 20, 10, "b".repeat(64), "");
        var context = new ScoreClockContextSource(origin, notes.size(), 2, 0,
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
        page = page.withClockContextSource(context);
        assertSame(page, MeterChangeDetector.repairLegacyInterpretation(page, true));
        var corrected = MeterChangeDetector.repairLegacyInterpretation(page, false);
        assertTrue(corrected.meterChanges().isEmpty());
        assertEquals(context, corrected.clockContextSource());
        assertEquals(notes, corrected.notes());
    }

    private static List<ScoreNoteEvent> repeated(float[] positions, float[] durations) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int bar = 0; bar < 2; bar++)
            for (int i = 0; i < positions.length; i++)
                notes.add(note(bar, 0, 1, positions[i], durations[i], 1));
        return notes;
    }

    private static ScoreNoteEvent note(int bar, int staff, int count, float x, float duration, int stem) {
        return new ScoreNoteEvent(bar, x, 4, staff, count, staff == 0 ? .3f : .7f,
                false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, duration).withStemDirection(stem);
    }
}
