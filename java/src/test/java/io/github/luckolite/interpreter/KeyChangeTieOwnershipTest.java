// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original scalar records for ownership at a key or page change. */
public final class KeyChangeTieOwnershipTest {
    private static final int KEY = ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
    private static final List<ScoreKeyChange> KEYS =
            List.of(new ScoreKeyChange(0, 1), new ScoreKeyChange(1, 0));

    private static ScoreNoteEvent f(int bar, float at, boolean tied) {
        return new ScoreNoteEvent(bar, at, 1, 0, 2, .5f, tied, 0, 0, KEY, 1)
                .withClef(ScoreNoteEvent.CLEF_TREBLE);
    }

    @Test public void keyDerivedPitchFollowsOnlyTheHeldVoice() {
        var first = f(0, .8f, false);
        var next = f(1, .1f, true);
        var later = f(1, .7f, false);
        var out = ScoreTiePitchGuard.apply(List.of(first, next, later), KEYS);
        assertTrue(out.get(1).tiedFromPrevious());
        assertEquals(1, out.get(1).writtenAccidental());
        assertSame(later, out.get(2));
        assertSame(first, out.get(0));
        assertEquals(KEY, next.writtenAccidental());
    }

    @Test public void inheritedOpeningKeyMayOnlyBeKnownDuringAssembly() {
        var pair = List.of(f(0, .8f, false), f(1, .1f, true));
        var local = ScoreTiePitchGuard.apply(pair, List.of(new ScoreKeyChange(1, 0)));
        assertEquals(pair, local);
        var out = ScoreTiePitchGuard.recheckWithKeyContext(local, KEYS);
        assertEquals(1, out.get(1).writtenAccidental());
        assertSame(out, ScoreTiePitchGuard.recheckWithKeyContext(out, KEYS));
    }

    @Test public void incomingPageAlterationReachesInternalTiesAndStopsAtReattack() {
        var raw = List.of(f(0, .8f, false).withBoundaryTies(4),
                f(1, .1f, false).withBoundaryTies(1), f(1, .6f, true),
                f(2, .1f, true), f(2, .7f, false));
        var resolved = ScoreBoundaryTies.resolve(raw, KEYS, List.of(1));
        var out = ScoreTiePitchGuard.recheckWithKeyContext(resolved, KEYS);
        for (int i = 1; i <= 3; i++) {
            assertTrue(out.get(i).tiedFromPrevious());
            assertEquals(1, out.get(i).writtenAccidental());
        }
        assertSame(raw.get(4), out.get(4));
    }

    @Test public void octaveChangeAndExplicitClefStillAgreeOnRegister() {
        var bass = new ScoreNoteEvent(1, .1f, 6, 0, 2, .5f, true, 0, 0, KEY, 1)
                .withClef(ScoreNoteEvent.CLEF_BASS).withOctaveShift(1);
        var out = ScoreTiePitchGuard.apply(List.of(f(0, .8f, false), bass), KEYS);
        assertEquals(1, out.get(1).writtenAccidental());
        assertEquals(1, out.get(1).octaveShift());
    }

    @Test public void laterCancellationCannotBorrowTheOldKey() {
        var raw = List.of(f(0, .8f, false), f(1, .1f, true), f(1, .7f, true).withWrittenAccidental(0));
        var out = ScoreTiePitchGuard.recheckWithKeyContext(raw, KEYS);
        assertFalse(out.get(2).tiedFromPrevious());
        assertEquals(0, out.get(2).writtenAccidental());
    }

    @Test public void ownershipRequiresUniqueReleaseAndUniqueTarget() {
        var a = f(0, .8f, false);
        var b = f(1, .1f, true);
        for (var input : List.of(List.of(a, a, b), List.of(a, b, b),
                List.of(a, f(0, .9f, false).withWrittenAccidental(0), b),
                List.of(a.withHarmonicSemitones(24), b),
                List.of(a, b.withOctaveShift(1)),
                List.of(a, b.withClef(ScoreNoteEvent.CLEF_UNKNOWN)),
                List.of(a, b.withBoundaryTies(1)),
                List.of(a, f(2, .1f, true)))) {
            var out = ScoreTiePitchGuard.recheckWithKeyContext(input, KEYS);
            assertSame(input, out);
        }
    }

    @Test public void matchingPitchAndUntiedReattackRemainIdentical() {
        var pair = List.of(f(0, .8f, false), f(1, .1f, true));
        assertSame(pair, ScoreTiePitchGuard.recheckWithKeyContext(pair, List.of(new ScoreKeyChange(0, 1))));
        var noTie = List.of(pair.get(0), f(1, .1f, false));
        assertSame(noTie, ScoreTiePitchGuard.recheckWithKeyContext(noTie, KEYS));
    }
    @Test public void changedSignatureInAChordOnlyAffectsTheMatchingHead() {
        var other = new ScoreNoteEvent(0, .8f, 4, 0, 2, .5f, false, 0, 0, KEY, 1)
                .withClef(ScoreNoteEvent.CLEF_TREBLE);
        var input = List.of(f(0, .8f, false), other, f(1, .1f, true));
        var out = ScoreTiePitchGuard.apply(input, KEYS);
        assertEquals(1, out.get(2).writtenAccidental());
        assertSame(other, out.get(1));
    }

    @Test public void internalContinuationCanReleaseIntoTheNextPage() {
        var raw = List.of(f(0, .8f, false).withBoundaryTies(4),
                f(1, .1f, false).withBoundaryTies(1), f(1, .6f, true),
                f(2, .1f, true).withBoundaryTies(4), f(3, .1f, false).withBoundaryTies(1));
        var resolved = ScoreBoundaryTies.resolve(raw, KEYS, List.of(3, 1));
        var out = ScoreTiePitchGuard.recheckWithKeyContext(resolved, KEYS);
        for (int i = 1; i <= 4; i++) {
            assertTrue(out.get(i).tiedFromPrevious());
            assertEquals(1, out.get(i).writtenAccidental());
        }
    }

    @Test public void knownDoubleAlterationNeedsNoGuessedOpeningKey() {
        for (int sign : new int[]{-2, -1, 0, 1, 3}) {
            var raw = List.of(f(0, .8f, false).withWrittenAccidental(sign).withBoundaryTies(4),
                    f(1, .1f, false).withBoundaryTies(1), f(1, .6f, true));
            var resolved = ScoreBoundaryTies.resolve(raw, List.of(), List.of(1));
            var out = ScoreTiePitchGuard.recheckWithKeyContext(resolved, List.of());
            assertEquals(sign, out.get(2).writtenAccidental());
        }
    }

    @Test public void restOrOrnamentCannotProveAHeldAccidental() {
        var a = f(0, .8f, false);
        var b = f(1, .1f, true);
        for (var input : List.of(List.of(a.withFollowingRest(1), b),
                List.of(a, b.withLeadingRest(1)), List.of(a, b.withArticulations(NoteOrnament.GRACE)),
                List.of(a.withArticulations(NoteOrnament.TRILL), b))) {
            assertSame(input, ScoreTiePitchGuard.recheckWithKeyContext(input, KEYS));
        }
    }
    @Test public void explicitTargetDefersOnlyUntilThePriorKeyArrives() {
        var pair = List.of(f(0, .8f, false), f(1, .1f, true).withWrittenAccidental(1));
        var local = ScoreTiePitchGuard.apply(pair, List.of(new ScoreKeyChange(1, 0)));
        assertSame(pair.get(1), local.get(1));
        assertSame(local, ScoreTiePitchGuard.recheckWithKeyContext(local, KEYS));
        assertFalse(ScoreTiePitchGuard.recheckWithKeyContext(local,
                List.of(new ScoreKeyChange(0, 0))).get(1).tiedFromPrevious());
    }
}
