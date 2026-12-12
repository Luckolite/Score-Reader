// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/** Stable, note-local ownership for an independently proved printed outgoing falloff. */
public final class ScoreFallOffNotation {
    public static final String SOURCE = "printed-fall-off";
    public static final String CURVED = "falloff-v1:curved";

    private static final PrintedNoteOwner OWNERS = new PrintedNoteOwner(
            ScoreExpressiveEvent.Kind.FALL_OFF, "fall-off-note-v1", SOURCE, CURVED, "Falloff");

    private ScoreFallOffNotation() {}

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
