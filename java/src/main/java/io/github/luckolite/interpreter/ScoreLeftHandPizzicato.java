// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

/** A printed plus applies only to its physical note, even within a chord. */
public final class ScoreLeftHandPizzicato {
    private static final String SOURCE = "printed-left-hand-pizzicato";
    private static final String QUALIFIER = "left-hand-pizzicato";
    private static final PrintedNoteOwner OWNERS = new PrintedNoteOwner(
            ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION, "left-hand-pizzicato-note-v1",
            SOURCE, QUALIFIER, "Left-hand pizzicato");

    private ScoreLeftHandPizzicato() {}

    public static ScoreExpressiveEvent mark(ScoreNoteEvent note, float visualX) {
        String target = OWNERS.target(note);
        if (target == null) throw new IllegalArgumentException("Pitched note required");
        var evidence = new ScoreExpressiveEvent.Evidence(
                SOURCE, 0, visualX, note.staffIndex(), note.staffCount(), "+");
        return new ScoreExpressiveEvent(
                SOURCE + ":" + target, ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION,
                Optional.empty(), Optional.empty(), ScoreExpressiveEvent.Scope.UNRESOLVED,
                note.staffIndex(), note.staffCount(), Optional.of(target),
                ScoreExpressiveEvent.Strength.UNSPECIFIED, QUALIFIER, List.of(evidence));
    }

    public static boolean isMark(ScoreExpressiveEvent mark) {
        return mark.kind() == ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION
                && QUALIFIER.equals(mark.qualifierText())
                && mark.evidence().size() == 1
                && SOURCE.equals(mark.evidence().get(0).sourceId())
                && "+".equals(mark.evidence().get(0).printedText())
                && OWNERS.targetMeasure(mark.targetEventId().orElse(null)).isPresent();
    }

    static OptionalInt targetMeasure(ScoreExpressiveEvent mark) {
        return isMark(mark) ? OWNERS.targetMeasure(mark.targetEventId().orElseThrow()) : OptionalInt.empty();
    }

    static String offsetTarget(String target, int measures) {
        return OWNERS.offsetTarget(target, measures);
    }

    public static int owner(ScoreExpressiveEvent mark, List<ScoreNoteEvent> notes) {
        return isMark(mark) ? OWNERS.owner(mark, notes) : -1;
    }

    public static Optional<ScoreAnchor> resolveFinalAttack(
            ScoreExpressiveEvent mark, List<ScoreNoteEvent> notes, int ownerIndex,
            long tick, long[] measureStarts, int divisions) {
        return isMark(mark)
                ? OWNERS.resolveFinalAttack(mark, notes, ownerIndex, tick, measureStarts, divisions)
                : Optional.empty();
    }

    public static Set<ScoreNoteEvent> owners(List<ScoreExpressiveEvent> marks, List<ScoreNoteEvent> notes) {
        Set<ScoreNoteEvent> result = null;
        for (var mark : marks) {
            int index = owner(mark, notes);
            if (index < 0) continue;
            if (result == null) result = new HashSet<>();
            result.add(notes.get(index));
        }
        return result == null ? Set.of() : Set.copyOf(result);
    }
}
