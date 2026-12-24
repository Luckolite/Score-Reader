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
        if (prepared == null || source == null || prepared.length != (long) width * height
                || source.length != prepared.length) return score;
        score = splitSeconds(score, source, width, height, staffs);
        if (prepared == source) return score;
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

    // Adjacent half notes are printed on opposite sides of their shaft.
    // Require a matching half in the other hand and an open counter on
    // both sides; never infer two attacks from a displaced second.
    private static ScorePageInterpretation splitSeconds(ScorePageInterpretation score, byte[] source,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs == null || staffs.size() != 2 || staffs.get(0).count() != 2 || staffs.get(1).count() != 2) return score;
        var notes = score.notes();
        List<ScoreNoteEvent> changed = null;
        for (int i = 0; i < notes.size(); i++) {
            var a = notes.get(i);
            if (a.staffCount() != 2 || a.staffIndex() < 0 || a.staffIndex() > 1
                    || a.measureIndex() < 0 || a.measureIndex() >= score.measures().size()
                    || a.positionInMeasure() > .25f || a.beamCount() < 1 || !simple(a)) continue;
            var bar = score.measures().get(a.measureIndex());
            float gap = staffs.get(a.staffIndex()).gap();
            if (!(gap >= 12 && gap <= 30)) continue;
            float ax = x(bar, a, width);
            var local = new ArrayList<Integer>();
            boolean anchor = false;
            for (int j = Math.max(0, i - 8); j < Math.min(notes.size(), i + 9); j++) {
                var n = notes.get(j);
                if (n.measureIndex() != a.measureIndex() || Math.abs(x(bar, n, width) - ax) > 2 * gap) continue;
                if (n.staffIndex() == a.staffIndex()) local.add(j);
                else if (n.unbeamedDurationBeats() == 2 && n.stemDirection() != 0 && simple(n)) anchor = true;
            }
            if (!anchor || local.size() < 2 || local.size() > 3 || local.get(0) != i) continue;
            var b = notes.get(local.get(1));
            if (!simple(b) || Math.abs(b.staffStep() - a.staffStep()) != 1) continue;
            float bx = x(bar, b, width);
            boolean shared = Math.abs(bx - ax) < .18f * gap;
            if (shared && (local.size() != 2 || a.stemDirection() * b.stemDirection() >= 0)
                    || !shared && (bx - ax < gap || bx - ax > 1.65 * gap)) continue;
            float stem = (ax + bx) * .5f;
            float ay = a.pageY() * height, by = b.pageY() * height;
            int direction = notes.get(local.get(local.size() - 1)).stemDirection();
            if (!shared && direction >= 0) continue;
            float low = Math.max(ay, by);
            float high = Math.min(ay, by);
            if (shared && DottedOpenChordInk.stem(source, width, height, stem - .65f * gap,
                    high - 2 * gap, high, gap, 1) < 0) continue;
            if (DottedOpenChordInk.stem(source, width, height, stem + .65f * gap, low, low + 2 * gap,
                    gap, -1) < 0 || !pocket(source, width, height, stem - .69f * gap, shared ? Math.min(ay, by) : ay, gap)
                    || !pocket(source, width, height, stem + .69f * gap, shared ? Math.max(ay, by) : by, gap)) continue;
            if (local.size() == 3) {
                var c = notes.get(local.get(2));
                if (!simple(c) || c.stemDirection() != direction || Math.abs(x(bar, c, width) - bx) > .35f * gap
                        || !pocket(source, width, height, x(bar, c, width), c.pageY() * height, gap)) continue;
            }
            if (changed == null) changed = new ArrayList<>(notes);
            for (int id : local) {
                var n = notes.get(id);
                changed.set(id, n.withBeamDotsAndStem(0, 0, shared ? n.stemDirection() : direction, 2));
            }
        }
        return changed == null ? score : score.withNotes(changed, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    private static boolean simple(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !ScoreNoteTiming.grace(n) && !n.crossStaffBeam() && n.augmentationDots() == 0
                && n.tupletDivisor() == 1 && !n.tiedFromPrevious() && n.articulations() == 0;
    }

    private static boolean pocket(byte[] ink, int w, int h, float cx, float cy, float gap) {
        int x = Math.round(cx), y = Math.round(cy), radius = Math.round(.33f * gap), flank = Math.round(.5f * gap);
        if (x < gap || x + gap >= w || y < gap || y + gap >= h) return false;
        int hits = 0, rows = 0;
        for (int dy = -radius; dy <= radius; dy++) {
            int count = 0;
            for (int dx = -radius; dx <= radius; dx++) {
                int index = (y + dy) * w + x + dx;
                if ((ink[index] & 255) > 160 && (ink[index - flank] & 255) < 150
                        && (ink[index + flank] & 255) < 150) count++;
            }
            hits += count;
            if (count >= 2) rows++;
        }
        return rows >= 2 && hits >= Math.max(5, gap * gap * .015f);
    }


}
