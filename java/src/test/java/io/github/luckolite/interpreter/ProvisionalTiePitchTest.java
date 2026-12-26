// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.List;
import org.junit.Test;

/** The visible continuation and its pitch in an isolated page are different evidence. */
public final class ProvisionalTiePitchTest {
    private static final int KEY = ScoreNoteEvent.ACCIDENTAL_FROM_KEY;

    private static ScoreNoteEvent f(int bar, float position, boolean tied, int sign) {
        return new ScoreNoteEvent(bar, position, 1, 0, 1, .4f, tied, 0, 0, sign, 1)
                .withClef(ScoreNoteEvent.CLEF_TREBLE);
    }

    private static ScorePageInterpretation continuation(int sign, int shoulder) {
        var keys = List.of(new ScoreKeyChange(0, 0), new ScoreKeyChange(1, 1));
        var local = ScoreTiePitchGuard.apply(List.of(f(0, .2f, false, KEY).withBoundaryTies(shoulder),
                f(1, .1f, true, sign), f(1, .4f, true, sign), f(1, .8f, false, sign)), keys);
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .4f, .1f, .4f),
                new MeasureRegion(.5f, .9f, .1f, .4f)), local, 0, keys,
                List.of(), List.of(), List.of(), List.of(), List.of());
        return ScoreTiePitchGuard.withInitialKeyContext(page, 1);
    }

    private static List<ScoreNoteEvent> joined(ScorePageInterpretation page, boolean adjacent) {
        var notes = new java.util.ArrayList<ScoreNoteEvent>();
        notes.add(f(0, .8f, false, KEY).withBoundaryTies(4));
        for (var n : page.notes())
            notes.add(f(n.measureIndex() + 1, n.positionInMeasure(), n.tiedFromPrevious(), n.writtenAccidental())
                    .withBoundaryTies(n.boundaryTies()));
        var keys = List.of(new ScoreKeyChange(0, 1), new ScoreKeyChange(1, 0), new ScoreKeyChange(2, 1));
        var resolved = ScoreBoundaryTies.resolve(notes, keys, adjacent ? List.of(1) : List.of());
        return ScoreTiePitchGuard.recheckWithKeyContext(resolved, keys);
    }

    @Test public void unmarkedContinuationRetainsOnlyLocalSoundUntilAssembly() {
        var source = continuation(KEY, 1);
        var local = source.notes();
        var complete = joined(source, true);
        var detached = joined(source, false);
        for (int i : new int[] {1, 2}) {
            assertEquals(KEY, local.get(i).writtenAccidental());
            assertTrue(ScoreTiePitchGuard.pendingOpening(local).get(i));
            assertTrue(complete.get(i + 1).tiedFromPrevious());
            assertEquals(KEY, complete.get(i + 1).writtenAccidental());
            assertEquals(0, detached.get(i + 1).writtenAccidental());
        }
        assertFalse(detached.get(1).tiedFromPrevious());
        assertFalse(ScoreTiePitchGuard.pendingOpening(local).get(3));
        assertFalse(complete.get(4).tiedFromPrevious());
        assertEquals(KEY, complete.get(4).writtenAccidental());
    }

    @Test public void printedNaturalSurvivesTheChangeAndBreaksTheContradictoryTie() {
        var source = continuation(0, 1);
        var complete = joined(source, true);
        assertTrue(complete.get(1).tiedFromPrevious());
        assertFalse(complete.get(2).tiedFromPrevious());
        assertTrue(complete.get(3).tiedFromPrevious());
        for (int i : new int[] {2, 3, 4}) assertEquals(0, complete.get(i).writtenAccidental());
        assertFalse(complete.get(4).tiedFromPrevious());
    }

    @Test public void noIncomingShoulderKeepsTheOrdinaryLocalResolution() {
        var local = continuation(KEY, 0).notes();
        assertEquals(0, local.get(1).writtenAccidental());
        assertEquals(0, local.get(2).writtenAccidental());
        assertEquals(KEY, local.get(3).writtenAccidental());
    }
}
