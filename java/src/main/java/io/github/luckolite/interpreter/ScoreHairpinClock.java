// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;

/** Written clocks for admitted hairpin columns, without treating page spacing as beat fractions. */
public final class ScoreHairpinClock {
    private ScoreHairpinClock() {}

    public static OptionalDouble start(
            ScoreDynamicChange change,
            List<ScoreNoteEvent> notes,
            Map<Integer, ScoreNoteTiming.WrittenPlacement> retained,
            float beats) {
        Objects.requireNonNull(change);
        Objects.requireNonNull(notes);
        if (change.direction() == 0 || !Float.isFinite(beats) || beats <= 0)
            return OptionalDouble.empty();
        var exact =
                column(
                        change,
                        change.measureIndex(),
                        change.positionInMeasure(),
                        notes,
                        retained,
                        beats);
        if (exact.isPresent()) return exact;
        if (openingWidth(change, notes, retained, beats).isPresent()) return OptionalDouble.of(0);
        var opening = openingAttack(change, notes, retained, beats);
        if (opening.isPresent()) return opening;
        // A whole-bar held column starts at zero even when its centered whole heads
        // sit to the right of the printed wedge opening. Never infer this from silence.
        var checked = ScorePlacementMap.validatedWritten(retained, notes);
        var local = new ArrayList<ScoreNoteEvent>();
        for (var note : notes) {
            if (note == null) return OptionalDouble.empty();
            if (note.measureIndex() == change.measureIndex()) local.add(note);
        }
        boolean found = false;
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.get(i);
            if (note.measureIndex() != change.measureIndex()
                    || note.staffCount() != change.staffCount()
                    || !change.sharedTiming() && note.staffIndex() != change.staffIndex()) continue;
            if (note.positionInMeasure() <= change.positionInMeasure()
                    || (note.articulations() & NoteOrnament.GRACE) != 0
                    || note.leadingRestBeats() != 0
                    || note.followingRestBeats() != 0) return OptionalDouble.empty();
            var p = checked.get(i);
            if (p == null) p = ScoreNoteTiming.writtenPlacement(note, local, beats).orElse(null);
            if (p == null || p.grace() || p.onsetBeats() != 0 || p.durationBeats() != beats)
                return OptionalDouble.empty();
            found = true;
        }
        return found ? OptionalDouble.of(0) : OptionalDouble.empty();
    }

    public static OptionalDouble end(
            ScoreDynamicChange change,
            List<ScoreNoteEvent> notes,
            Map<Integer, ScoreNoteTiming.WrittenPlacement> retained,
            float beats) {
        Objects.requireNonNull(change);
        Objects.requireNonNull(notes);
        if (change.direction() == 0 || !Float.isFinite(beats) || beats <= 0)
            return OptionalDouble.empty();
        if (change.endPosition() == 1) return OptionalDouble.of(beats);
        if (change.endPosition() == 0) return OptionalDouble.of(0);
        var width = openingWidth(change, notes, retained, beats);
        if (width.isPresent()) return width;
        return column(
                change, change.endMeasureIndex(), change.endPosition(), notes, retained, beats);
    }

    /** Keep a short opening wedge visible when its closing tip sits on the first attack column. */
    private static OptionalDouble openingWidth(ScoreDynamicChange change,
            List<ScoreNoteEvent> notes, Map<Integer, ScoreNoteTiming.WrittenPlacement> retained, float beats) {
        float start = change.positionInMeasure(), end = change.endPosition();
        if (change.measureIndex() != change.endMeasureIndex() || start > .13f
                || end > .23f || end - start < .02f || end - start > .12f)
            return OptionalDouble.empty();
        float first = Float.POSITIVE_INFINITY, second = Float.POSITIVE_INFINITY;
        for (var note : notes) {
            if (note.measureIndex() != change.measureIndex() || note.staffCount() != change.staffCount()
                    || !change.sharedTiming() && note.staffIndex() != change.staffIndex()
                    || ScoreNoteTiming.grace(note)) continue;
            float position = note.positionInMeasure();
            if (position < first - .006f) {
                second = first;
                first = position;
            } else if (position > first + .006f && position < second) {
                second = position;
            }
        }
        if (!Float.isFinite(first) || start >= first || Math.abs(end - first) > .006f)
            return OptionalDouble.empty();
        var firstAttack = column(change, change.measureIndex(), first, notes, retained, beats);
        if (firstAttack.isEmpty() || firstAttack.getAsDouble() != 0) return OptionalDouble.empty();
        float geometricWidth = (end - start) * beats;
        if (!Float.isFinite(second)) return OptionalDouble.of(geometricWidth);
        var secondAttack = column(change, change.measureIndex(), second, notes, retained, beats);
        if (secondAttack.isPresent()) {
            double later = secondAttack.getAsDouble();
            if (later >= geometricWidth * .72f && later <= geometricWidth * 1.45f)
                return OptionalDouble.of(later);
        }
        return OptionalDouble.of(geometricWidth);
    }

    /** The visual margin before beat one can exceed the written time of the second attack. */
    private static OptionalDouble openingAttack(ScoreDynamicChange change, List<ScoreNoteEvent> notes,
            Map<Integer, ScoreNoteTiming.WrittenPlacement> retained, float beats) {
        if (change.endMeasureIndex() != change.measureIndex() || change.endPosition() == 1)
            return OptionalDouble.empty();
        double nearStart = change.positionInMeasure() * beats;
        var end = column(change, change.measureIndex(), change.endPosition(), notes, retained, beats);
        if (end.isEmpty() || end.getAsDouble() <= 0 || end.getAsDouble() > nearStart)
            return OptionalDouble.empty();
        float first = Float.POSITIVE_INFINITY;
        boolean valid = false;
        for (var note : notes) {
            if (note == null) return OptionalDouble.empty();
            if (note.measureIndex() != change.measureIndex() || note.staffCount() != change.staffCount()
                    || !change.sharedTiming() && note.staffIndex() != change.staffIndex()) continue;
            float position = note.positionInMeasure();
            if (!Float.isFinite(position)) return OptionalDouble.empty();
            if (position > first) continue;
            boolean ordinary = !ScoreNoteTiming.grace(note) && note.leadingRestBeats() == 0;
            valid = ordinary && (position < first || valid);
            first = position;
        }
        if (!valid || first <= change.positionInMeasure() || first >= change.endPosition()
                || first - change.positionInMeasure() > .12f) return OptionalDouble.empty();
        var attack = column(change, change.measureIndex(), first, notes, retained, beats);
        return attack.isPresent() && attack.getAsDouble() == 0 ? attack : OptionalDouble.empty();
    }

    private static OptionalDouble column(
            ScoreDynamicChange c,
            int measure,
            float position,
            List<ScoreNoteEvent> notes,
            Map<Integer, ScoreNoteTiming.WrittenPlacement> retained,
            float beats) {
        var at =
                new ScoreDynamicChange(
                        measure,
                        position,
                        c.staffIndex(),
                        c.staffCount(),
                        measure,
                        position,
                        c.decibels(),
                        0,
                        c.sharedStaffs(),
                        c.fixedTarget(),
                        c.sharedTiming());
        return ScoreDynamicClock.onset(at, notes, retained, beats);
    }
}
