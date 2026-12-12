// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/** Stable, note-local ownership for an independently proved printed harmonic circle. */
public final class ScoreNaturalHarmonicNotation {
    public static final String SOURCE = "printed-natural-harmonic";

    private static final PrintedNoteOwner OWNERS = new PrintedNoteOwner(
            ScoreExpressiveEvent.Kind.NATURAL_HARMONIC, "natural-harmonic-note-v1", SOURCE, null, "Natural-harmonic");

    private ScoreNaturalHarmonicNotation() {}

    public static String target(ScoreNoteEvent note) {
        return OWNERS.target(note);
    }

    static OptionalInt targetMeasure(String target) {
        return OWNERS.targetMeasure(target);
    }

    static String offsetTarget(String target, int measures) {
        return OWNERS.offsetTarget(target, measures);
    }

    public static int owner(ScoreExpressiveEvent mark, List<ScoreNoteEvent> notes) {
        return OWNERS.owner(mark, notes);
    }

    public static Optional<ScoreAnchor> resolveFinalAttack(
            ScoreExpressiveEvent mark, List<ScoreNoteEvent> notes, int ownerIndex,
            long finalAttackTick, long[] measureStarts, int divisions) {
        return OWNERS.resolveFinalAttack(
                mark, notes, ownerIndex, finalAttackTick, measureStarts, divisions);
    }
}
