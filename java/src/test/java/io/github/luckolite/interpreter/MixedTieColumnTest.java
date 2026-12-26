// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.List;
import org.junit.Test;

public class MixedTieColumnTest {
    private static final List<ScoreKeyChange> KEYS =
            List.of(new ScoreKeyChange(0, 1), new ScoreKeyChange(1, 0));

    private static ScoreNoteEvent head(int bar, float position, boolean tied) {
        return new ScoreNoteEvent(bar, position, 1, 0, 2, .5f, tied, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withClef(30);
    }

    private static ScoreNoteEvent hit(int bar, float position) {
        return head(bar, position, false).withKind(ScoreNoteEvent.Kind.UNPITCHED);
    }

    @Test public void unpitchedReleaseInTheSameChordHasNoDiatonicRegister() {
        var a = head(0, .7f, false);
        var b = head(1, .1f, true);
        var hit = hit(0, .7f);
        for (var notes : List.of(List.of(hit, a, b), List.of(a, hit, b))) {
            var resolved = ScoreTiePitchGuard.apply(notes, KEYS);
            assertEquals(1, resolved.get(2).writtenAccidental());
            assertSame(hit, resolved.get(notes.indexOf(hit)));
        }
    }

    @Test public void unpitchedTargetInTheSameChordDoesNotOwnAPitchedContinuation() {
        var a = head(0, .7f, false);
        var b = head(1, .1f, true);
        var hit = hit(1, .1f);
        for (var notes : List.of(List.of(a, b, hit), List.of(a, hit, b))) {
            var resolved = ScoreTiePitchGuard.recheckWithKeyContext(notes, KEYS);
            assertEquals(1, resolved.get(notes.indexOf(b)).writtenAccidental());
            assertSame(hit, resolved.get(notes.indexOf(hit)));
        }
    }

    @Test public void anInterveningUnpitchedColumnCannotProveARelease() {
        var notes = List.of(head(0, .6f, false), hit(0, .9f), head(1, .1f, true));
        assertSame(notes, ScoreTiePitchGuard.recheckWithKeyContext(notes, KEYS));
    }

    @Test public void theLatestApplicableBarWinsEvenIfAnOlderMarkIsListedLast() {
        var keys = List.of(KEYS.get(1), KEYS.get(0));
        var notes = List.of(head(0, .7f, false), head(1, .1f, true));
        var resolved = ScoreTiePitchGuard.recheckWithKeyContext(notes, keys);
        assertEquals(1, resolved.get(1).writtenAccidental());
    }

    @Test public void pageReleaseUsesTheSameEffectiveSignatureAsLocalTies() {
        var keys = List.of(KEYS.get(1), KEYS.get(0));
        var notes = List.of(head(1, .7f, false).withBoundaryTies(8),
                head(2, .1f, false).withBoundaryTies(2));
        var resolved = ScoreBoundaryTies.resolve(notes, keys, List.of(2));
        assertEquals(0, resolved.get(1).writtenAccidental());
    }
}
