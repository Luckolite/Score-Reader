// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Source-owned scalar records at the entrance to a repeat. */
public class RepeatPitchOwnershipTest {
    private static final int KEY = ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
    private static ScoreNoteEvent note(float at, int staffCount, int accidental, boolean tied) {
        return new ScoreNoteEvent(0, at, 1, 0, staffCount, .3f, tied, 0, 0, accidental, 1)
                .withClef(ScoreNoteEvent.CLEF_TREBLE);
    }
    private static ScoreNoteEvent revisited(int fallback, List<ScoreKeyChange> keys, ScoreNoteEvent... heads) {
        var score = new ScorePageInterpretation(
                List.of(new MeasureRegion(0, .5f, 0, 1), new MeasureRegion(.5f, 1, 0, 1)),
                List.of(heads), 1, keys, List.of());
        var plan = ScoreNavigationPlan.create(2, List.of(
                new ScorePlaybackDirection(0, ScorePlaybackDirection.Kind.REPEAT_START),
                new ScorePlaybackDirection(2, ScorePlaybackDirection.Kind.REPEAT_END)));
        var result = ScoreNavigationProjection.project(score, plan,
                new ScoreNavigationProjection.Defaults(fallback, 120, 4, 4));
        var target = heads[heads.length - 1];
        assertTrue(target.tiedFromPrevious());
        var out = result.notes().get(result.notes().size() - 1);
        assertEquals(2, out.measureIndex());
        assertEquals(target.writtenAccidental(), out.writtenAccidental());
        return out;
    }

    @Test public void aNaturalCannotOwnAKeyDerivedSharp() {
        var prior = note(.1f, 1, 0, false);
        var after = note(.5f, 1, KEY, true);
        assertFalse(revisited(1, List.of(), prior, after).tiedFromPrevious());
        assertTrue(revisited(1, List.of(new ScoreKeyChange(0,0)), prior, after).tiedFromPrevious());
    }

    @Test public void matchingPrintedOpeningWinsOverAnInheritedKey() {
        var prior = note(.1f, 1, KEY, false);
        var after = note(.5f, 1, 1, true);
        var key = List.of(new ScoreKeyChange(0,0), new ScoreKeyChange(0,1), new ScoreKeyChange(1,0));
        assertTrue(revisited(0, key, prior, after).tiedFromPrevious());
        assertFalse(revisited(0, List.of(), prior, after).tiedFromPrevious());
    }

    @Test public void differentStaffLayoutsDoNotShareAnInternalTie() {
        assertFalse(revisited(0, List.of(), note(.1f, 1, KEY, false), note(.5f, 2, KEY, true))
                .tiedFromPrevious());
    }

    @Test public void explicitOctaveAndClefChangesCanRetainOneRegister() {
        var bass = new ScoreNoteEvent(0, .5f, 6, 0, 1, .3f, true, 0, 0, KEY, 1)
                .withClef(ScoreNoteEvent.CLEF_BASS).withOctaveShift(1);
        assertTrue(revisited(1, List.of(), note(.1f, 1, 1, false), bass).tiedFromPrevious());
        assertFalse(revisited(1, List.of(), note(.1f, 1, 1, false), bass.withOctaveShift(0))
                .tiedFromPrevious());
    }

    @Test public void harmonicSoundingOffsetMustMatch() {
        var before = note(.1f, 1, 1, false);
        var target = note(.5f, 1, 1, true).withHarmonicSemitones(24);
        assertFalse(revisited(0, List.of(), before, target).tiedFromPrevious());
        assertTrue(revisited(0, List.of(), before.withHarmonicSemitones(24), target).tiedFromPrevious());
    }

    @Test public void theLatestCancellationWinsAndARestEndsOwnership() {
        var before = note(.1f, 1, 1, false);
        var after = note(.6f, 1, 1, true);
        assertFalse(revisited(0, List.of(), before, note(.4f, 1, 0, false), after).tiedFromPrevious());
        assertFalse(revisited(0, List.of(), before.withFollowingRest(1), after).tiedFromPrevious());
        assertFalse(revisited(0, List.of(), before, after.withLeadingRest(1)).tiedFromPrevious());
    }

    @Test public void ambiguousUnisonDoesNotChooseAnOwner() {
        var prior = note(.1f, 1, 1, false);
        assertFalse(revisited(0, List.of(), prior, prior, note(.5f, 1, 1, true)).tiedFromPrevious());
    }
    @Test public void twoClaimantsCannotShareAnEarlierAttack() {
        var prior = note(.1f, 1, 1, false);
        var target = note(.5f, 1, 1, true);
        assertFalse(revisited(0, List.of(), prior, target, target).tiedFromPrevious());
    }

    @Test public void aGraceDoesNotSupplyAnOrdinaryRelease() {
        var prior = note(.1f, 1, 1, false).withArticulations(NoteOrnament.GRACE);
        assertFalse(revisited(0, List.of(), prior, note(.5f, 1, 1, true)).tiedFromPrevious());
    }

    @Test public void aTypedStringCannotBeBorrowedFromAnotherFret() {
        var lower = note(.1f, 1, 1, false).withBoundaryTies(TabTieIdentity.encode(4, 0, 6, 2, 64));
        var upper = note(.5f, 1, 1, true).withBoundaryTies(TabTieIdentity.encode(4, 1, 6, 7, 59));
        assertFalse(revisited(0, List.of(), lower, upper).tiedFromPrevious());
    }

    @Test public void inheritedSignatureBeforeTheRepeatAppliesOnEachVisit() {
        var before = new ScoreNoteEvent(1, .1f, 1, 0, 1, .3f, false, 0, 0, KEY, 1).withClef(30);
        var after = new ScoreNoteEvent(1, .5f, 1, 0, 1, .3f, true, 0, 0, 1, 1).withClef(30);
        var score = new ScorePageInterpretation(
                List.of(new MeasureRegion(0, .5f, 0, 1), new MeasureRegion(.5f, 1, 0, 1)),
                List.of(before, after), 1, List.of(new ScoreKeyChange(0, 1)), List.of());
        var plan = ScoreNavigationPlan.create(2, List.of(
                new ScorePlaybackDirection(1, ScorePlaybackDirection.Kind.REPEAT_START),
                new ScorePlaybackDirection(2, ScorePlaybackDirection.Kind.REPEAT_END)));
        var result = ScoreNavigationProjection.project(score, plan,
                new ScoreNavigationProjection.Defaults(0, 120, 4, 4));
        assertEquals(4, result.notes().size());
        assertTrue(result.notes().get(3).tiedFromPrevious());
        assertEquals(result.keyChanges().get(result.keyChanges().size()-1), new ScoreKeyChange(2,1));
    }
}
