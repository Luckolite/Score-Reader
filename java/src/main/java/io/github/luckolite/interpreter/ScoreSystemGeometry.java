// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.ScoreNoteTiming.SystemProfile;
import io.github.luckolite.interpreter.ScoreNoteTiming.MeasureLayout;
import java.util.ArrayList;
import java.util.List;

/** Measures the horizontal header offset retained by a printed system. */
final class ScoreSystemGeometry {
    private ScoreSystemGeometry() {}

    private static final float SYSTEM_CHANGE_Y = .06f;
    private static final float MIN_SYSTEM_HEADER_SHIFT = .035f;
    private static final float MAX_SYSTEM_HEADER_SHIFT = .30f;

    static SystemProfile systemProfile(List<ScoreNoteEvent> sameStaff, List<ScoreNoteEvent> allNotes) {
        if (sameStaff.stream().anyMatch(note -> !Float.isFinite(note.pageY()))) {
            List<ScoreNoteEvent> finite = new ArrayList<>();
            for (ScoreNoteEvent note : sameStaff)
                if (Float.isFinite(note.pageY())) finite.add(note);
            sameStaff = finite;
        }
        List<MeasureLayout> measures = new ArrayList<>();
        for (int start = 0; start < sameStaff.size(); ) {
            int measureIndex = sameStaff.get(start).measureIndex();
            float firstPosition = sameStaff.get(start).positionInMeasure();
            float yTotal = 0;
            int end = start;
            while (end < sameStaff.size() && sameStaff.get(end).measureIndex() == measureIndex) {
                yTotal += sameStaff.get(end).pageY();
                end++;
            }
            measures.add(
                    new MeasureLayout(
                            measureIndex, firstPosition, yTotal / Math.max(1, end - start)));
            start = end;
        }
        List<Float> systemFirstPositions = new ArrayList<>();
        List<Float> ordinaryFirstPositions = new ArrayList<>();
        java.util.Set<Integer> openingMeasures = new java.util.HashSet<>();
        for (int index = 0; index < measures.size(); index++) {
            MeasureLayout measure = measures.get(index);
            boolean startsSystem =
                    index == 0
                            || Math.abs(measure.centerY() - measures.get(index - 1).centerY())
                                    >= SYSTEM_CHANGE_Y;
            if (startsSystem) {
                systemFirstPositions.add(measure.firstPosition());
                openingMeasures.add(measure.measureIndex());
            } else ordinaryFirstPositions.add(measure.firstPosition());
        }
        if (systemFirstPositions.size() < 2 || ordinaryFirstPositions.isEmpty())
            return new SystemProfile(0, openingMeasures);
        if (recurringPair(allNotes, sameStaff.get(0), openingMeasures))
            systemFirstPositions.remove(0);
        float normalInset = lowerQuartile(ordinaryFirstPositions);
        float systemInset = lowerQuartile(systemFirstPositions);
        // systemInset = header + (1 - header) * normalInset. Solve for the
        // header rather than merely subtracting the two normalized positions.
        float shift = (systemInset - normalInset) / Math.max(.001f, 1 - normalInset);
        if (!Float.isFinite(shift) || shift < MIN_SYSTEM_HEADER_SHIFT) shift = 0;
        return new SystemProfile(Math.min(MAX_SYSTEM_HEADER_SHIFT, shift), openingMeasures);
    }

    // A part entering after a solo system may start beside a repeat or a
    // changed key. Only the later aligned openings measure the repeating
    // header. Check both staves so a single displaced voice cannot set it.
    private static boolean recurringPair(List<ScoreNoteEvent> notes, ScoreNoteEvent entry,
            java.util.Set<Integer> openings) {
        if (entry.staffCount() != 2 || entry.measureIndex() == 0 || openings.size() < 3) return false;
        var first = new java.util.HashMap<Integer, float[]>();
        boolean solo = false;
        for (ScoreNoteEvent n : notes) {
            if (n == null) continue;
            int bar = n.measureIndex();
            if (bar == entry.measureIndex() - 1) {
                if (n.staffCount() != 1) return false;
                solo = true;
            }
            if (bar <= entry.measureIndex() || !openings.contains(bar)) continue;
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1
                    || !Float.isFinite(n.positionInMeasure())) return false;
            var pair = first.computeIfAbsent(bar, ignored -> new float[]{1, 1});
            pair[n.staffIndex()] = Math.min(pair[n.staffIndex()], n.positionInMeasure());
        }
        if (!solo || first.size() + 1 != openings.size()) return false;
        float left = 1, right = 0;
        for (float[] pair : first.values()) {
            if (Math.abs(pair[0] - pair[1]) > ScoreNoteTiming.CROSS_STAFF_ONSET_POSITION) return false;
            left = Math.min(left, Math.min(pair[0], pair[1]));
            right = Math.max(right, Math.max(pair[0], pair[1]));
        }
        return left > ScoreNoteTiming.MAX_ORDINARY_MEASURE_INSET
                && right <= ScoreNoteTiming.MAX_LEARNABLE_MEASURE_INSET
                && right - left <= ScoreNoteTiming.LEARNED_INSET_TOLERANCE;
    }


    static float correctedSystemPosition(float position, float headerShift) {
        float safe = Math.max(0, Math.min(1, position));
        if (headerShift <= 0 || headerShift >= 1) return safe;
        return Math.max(0, Math.min(1, (safe - headerShift) / (1 - headerShift)));
    }

    private static float lowerQuartile(List<Float> values) {
        if (values == null || values.isEmpty()) return Float.NaN;
        List<Float> sorted = new ArrayList<>(values);
        sorted.sort(Float::compare);
        return sorted.get((sorted.size() - 1) / 4);
    }
}
