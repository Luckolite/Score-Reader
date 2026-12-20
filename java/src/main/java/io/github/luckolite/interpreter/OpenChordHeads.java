// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

/** Independently hollow heads attached to a single printed shaft share a half-note value. */
final class OpenChordHeads {
    private OpenChordHeads() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] prepared, byte[] source,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        if (prepared == null || source == null || prepared == source || prepared.length != (long) width * height
                || source.length != prepared.length) return score;
        var notes = score.notes();
        List<ScoreNoteEvent> changed = null;
        for (int bar = 0; bar < score.measures().size(); bar++) {
            var region = score.measures().get(bar);
            for (var staff : staffs) {
                float gap = staff.gap();
                if (gap < 12 || gap > 30 || (staff.top() + staff.bottom()) * .5f / height < region.top()
                        || (staff.top() + staff.bottom()) * .5f / height > region.bottom()) continue;
                var row = new ArrayList<Integer>();
                for (int i = 0; i < notes.size(); i++) {
                    var note = notes.get(i);
                    if (note.measureIndex() == bar && note.staffIndex() == staff.index()
                            && note.staffCount() == staff.count() && candidate(note)) row.add(i);
                }
                row.sort(Comparator.comparingDouble(i -> x(region, notes.get(i), width)));
                for (int first = 0; first < row.size();) {
                    float left = x(region, notes.get(row.get(first)), width);
                    int end = first + 1;
                    while (end < row.size() && x(region, notes.get(row.get(end)), width) - left <= gap * .75f) end++;
                    var chord = row.subList(first, end);
                    if (chord.size() >= 2 && chord.size() <= 6
                            && chord.stream().anyMatch(i -> notes.get(i).unbeamedDurationBeats() == 2)
                            && chord.stream().anyMatch(i -> notes.get(i).unbeamedDurationBeats() != 2
                                    || notes.get(i).stemDirection() == 0)) {
                        var repaired = prove(chord, notes, region, staff, prepared, source, width, height);
                        if (repaired != null) {
                            if (changed == null) changed = new ArrayList<>(notes);
                            for (int i = 0; i < chord.size(); i++) changed.set(chord.get(i), repaired.get(i));
                        }
                    }
                    first = end;
                }
            }
        }
        if (changed == null) return score;
        var recovered = score.withNotes(changed, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
        return PrintedBarlineTies.apply(recovered, prepared, source, width, height, staffs);
    }

    private static boolean candidate(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && note.beamCount() == 0 && note.tupletDivisor() == 1 && !note.crossStaffBeam()
                && !ScoreNoteTiming.grace(note) && note.augmentationDots() == 0
                && (note.unbeamedDurationBeats() == 1 || note.unbeamedDurationBeats() == 2
                        || note.unbeamedDurationBeats() == 4);
    }

    private static float x(MeasureRegion bar, ScoreNoteEvent note, int width) {
        return (bar.left() + (bar.right() - bar.left()) * note.positionInMeasure()) * width;
    }

    private static List<ScoreNoteEvent> prove(List<Integer> chord, List<ScoreNoteEvent> notes, MeasureRegion region,
            PlayingTechniqueDetector.Staff staff, byte[] prepared, byte[] source, int width, int height) {
        float gap = staff.gap(), top = Float.POSITIVE_INFINITY, bottom = Float.NEGATIVE_INFINITY;
        float mean = 0;
        int direction = 0, known = 0;
        var ys = new ArrayList<Float>();
        for (int index : chord) {
            var note = notes.get(index);
            float px = x(region, note, width), py = note.pageY() * height;
            top = Math.min(top, py);
            bottom = Math.max(bottom, py);
            mean += px;
            if (note.stemDirection() != 0) {
                if (direction != 0 && direction != note.stemDirection()) return null;
                direction = note.stemDirection();
                known++;
            }
            if (!OmrScoreInterpreter.pairedFloatingPocket(source, prepared, width, height,
                    Math.round(px), Math.round(py), gap)) return null;
            ys.add(py);
        }
        if (known < 2 || bottom - top < gap * .7f || bottom - top > gap * 6) return null;
        ys.sort(Float::compare);
        for (int i = 1; i < ys.size(); i++) if (ys.get(i) - ys.get(i - 1) < gap * .67f) return null;
        mean /= chord.size();
        float from = direction > 0 ? top - gap * 1.45f : top;
        float to = direction < 0 ? bottom + gap * 1.45f : bottom;
        int rawStem = DottedOpenChordInk.stem(source, width, height, mean, from, to, gap, direction);
        int preparedStem = DottedOpenChordInk.stem(prepared, width, height, mean, from, to, gap, direction);
        if (rawStem < 0 || preparedStem < 0 || Math.abs(rawStem - preparedStem) > gap * .18f) return null;
        var edits = new ArrayList<ScoreNoteEvent>();
        for (int index : chord) {
            var note = notes.get(index);
            float px = x(region, note, width), py = note.pageY() * height;
            if ((rawStem - px) * direction < gap * .12f || (rawStem - px) * direction > gap * 1.1f) return null;
            var edited = note.withBeamDotsAndStem(0, 0, direction, 2);
            edits.add(edited);
        }
        return edits;
    }
}
