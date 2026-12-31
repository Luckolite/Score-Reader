// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/** Shared physical identity and final clock for printed marks owned by one source note. */
final class PrintedNoteOwner {
    private final ScoreExpressiveEvent.Kind kind;
    private final String prefix;
    private final String source;
    private final String qualifier;
    private final String name;

    PrintedNoteOwner(
            ScoreExpressiveEvent.Kind kind, String prefix, String source, String qualifier,
            String name) {
        this.kind = kind;
        this.prefix = prefix;
        this.source = source;
        this.qualifier = qualifier;
        this.name = name;
    }

    private static String hexBits(float value) {
        String hex = Integer.toHexString(Float.floatToRawIntBits(value));
        return "00000000".substring(hex.length()) + hex;
    }

    private static boolean unitFraction(String hex) {
        float value = Float.intBitsToFloat((int) Long.parseLong(hex, 16));
        return Float.isFinite(value) && value >= 0 && value <= 1;
    }

    String target(ScoreNoteEvent note) {
        if (note.kind() != ScoreNoteEvent.Kind.PITCHED
                || note.measureIndex() < 0
                || note.staffIndex() < 0
                || note.staffIndex() >= note.staffCount()
                || !Float.isFinite(note.positionInMeasure())
                || note.positionInMeasure() < 0
                || note.positionInMeasure() > 1
                || !Float.isFinite(note.pageY())
                || note.pageY() < 0
                || note.pageY() > 1) return null;
        return prefix + ":"
                + note.measureIndex()
                + ":"
                + note.staffIndex()
                + ":"
                + note.staffCount()
                + ":"
                + hexBits(note.positionInMeasure())
                + ":"
                + note.staffStep()
                + ":"
                + hexBits(note.pageY());
    }

    OptionalInt targetMeasure(String target) {
        if (target == null) return OptionalInt.empty();
        String[] fields = target.split(":", -1);
        if (fields.length != 7 || !fields[0].equals(prefix))
            return OptionalInt.empty();
        try {
            int measure = Integer.parseInt(fields[1]);
            int staff = Integer.parseInt(fields[2]);
            int count = Integer.parseInt(fields[3]);
            Integer.parseInt(fields[5]);
            if (measure < 0
                    || count < 1
                    || staff < 0
                    || staff >= count
                    || !fields[4].matches("[0-9a-f]{8}")
                    || !fields[6].matches("[0-9a-f]{8}")) return OptionalInt.empty();
            if (kind == ScoreExpressiveEvent.Kind.FALL_OFF
                    && (!unitFraction(fields[4]) || !unitFraction(fields[6])))
                return OptionalInt.empty();
            return OptionalInt.of(measure);
        } catch (NumberFormatException invalid) {
            return OptionalInt.empty();
        }
    }

    String offsetTarget(String target, int measures) {
        var measure = targetMeasure(target);
        if (measure.isEmpty()) return target;
        int shifted = Math.addExact(measure.getAsInt(), measures);
        if (shifted < 0)
            throw new IllegalArgumentException(name + " target moved before score start");
        int firstColon = target.indexOf(':');
        int secondColon = target.indexOf(':', firstColon + 1);
        return target.substring(0, firstColon + 1) + shifted + target.substring(secondColon);
    }

    /** Duplicate physical identities and foreign evidence do not choose an arbitrary owner. */
    int owner(ScoreExpressiveEvent mark, List<ScoreNoteEvent> notes) {
        if (mark.kind() != kind
                || (qualifier != null && (!qualifier.equals(mark.qualifierText())
                        || mark.strength() != ScoreExpressiveEvent.Strength.UNSPECIFIED))
                || (mark.scope() != ScoreExpressiveEvent.Scope.NOTE
                        && mark.scope() != ScoreExpressiveEvent.Scope.UNRESOLVED)
                || (mark.scope() == ScoreExpressiveEvent.Scope.NOTE && mark.start().isEmpty())
                || (mark.scope() == ScoreExpressiveEvent.Scope.UNRESOLVED
                        && mark.start().isPresent())
                || mark.end().isPresent()
                || mark.targetEventId().isEmpty()) return -1;
        if (mark.evidence().stream()
                .noneMatch(
                        e ->
                                e.sourceId().equals(source)
                                        && e.staffIndex() == mark.staffIndex()
                                        && e.staffCount() == mark.staffCount())) return -1;
        String targetId = mark.targetEventId().get();
        int measure = targetMeasure(targetId).orElse(-1);
        if (measure < 0) return -1;
        int found = -1;
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.get(i);
            if (note.measureIndex() != measure || note.staffIndex() != mark.staffIndex()
                    || note.staffCount() != mark.staffCount()) continue;
            if (!targetId.equals(target(note))) continue;
            if (found >= 0) return -1;
            found = i;
        }
        if (found < 0) return -1;
        var note = notes.get(found);
        return (mark.start().isEmpty() || note.measureIndex() == mark.start().get().measureIndex())
                        && note.staffIndex() == mark.staffIndex()
                        && note.staffCount() == mark.staffCount()
                ? found
                : -1;
    }

    /** Resolve a page-owned symbol only after the final whole-score clock is available. */
    Optional<ScoreAnchor> resolveFinalAttack(
            ScoreExpressiveEvent mark,
            List<ScoreNoteEvent> notes,
            int ownerIndex,
            long finalAttackTick,
            long[] measureStarts,
            int divisions) {
        if (divisions <= 0
                || measureStarts == null
                || measureStarts.length < 2
                || owner(mark, notes) != ownerIndex
                || ownerIndex < 0
                || ownerIndex >= notes.size()) return Optional.empty();
        var note = notes.get(ownerIndex);
        int measure = note.measureIndex();
        if (measure < 0
                || measure + 1 >= measureStarts.length
                || measure != targetMeasure(mark.targetEventId().orElse(null)).orElse(-1)) return Optional.empty();
        return ScoreAnchor.resolveFinalAttack(mark, measure, finalAttackTick, measureStarts, divisions);
    }
}
