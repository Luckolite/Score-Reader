// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.HashSet;
import java.util.List;

/** Detached double strokes repeated on every beat in parallel ensemble parts. */
final class ParallelTremoloInk {
    private ParallelTremoloInk() {}

    private record Lane(int bar, int staff) {}
    private record Mark(int left, int right, int alias, ScoreTremoloSource.Evidence ink, boolean split) {}

    static ScorePageInterpretation recover(ScorePageInterpretation score, byte[] gray, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = score.notes();
        if (staffs.size() < 3 || notes.size() < 12 || !score.tremoloSource().pairs().isEmpty()
                || gray == null || w <= 0 || h <= 0 || gray.length != (long) w * h) return score;
        var lanes = new LinkedHashMap<Lane, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() >= 3 && n.measureIndex() >= 0 && n.measureIndex() < score.measures().size())
                lanes.computeIfAbsent(new Lane(n.measureIndex(), n.staffIndex()), k -> new ArrayList<>()).add(i);
        }
        for (var r : score.rests()) lanes.remove(new Lane(r.measureIndex(), r.staffIndex()));
        var accepted = new LinkedHashSet<Mark>();
        for (var e : lanes.entrySet()) {
            var lane = e.getKey();
            var peer = lanes.get(new Lane(lane.bar, lane.staff + 1));
            if (peer == null || lane.bar == 0 && score.openingPickup()) continue;
            var bar = score.measures().get(lane.bar);
            if (bar.cadenceQuarterBeats() != 0) continue;
            int beats = 0;
            for (var meter : score.meterChanges())
                if (meter.measureIndex() <= lane.bar) beats = meter.denominator() == 4 ? meter.numerator() : 0;
            if (beats < 3 || beats > 4) continue;
            var a = line(e.getValue(), notes, bar, beats, gray, w, h, staffs);
            if (a.isEmpty()) continue;
            var b = line(peer, notes, bar, beats, gray, w, h, staffs);
            if (b.isEmpty()) continue;
            int split = 0;
            for (int i = 0; i < beats; i++) {
                var u = a.get(i);
                var v = b.get(i);
                if (Math.abs(notes.get(u.left).positionInMeasure() - notes.get(v.left).positionInMeasure()) > .025
                        || Math.abs(notes.get(u.right).positionInMeasure() - notes.get(v.right).positionInMeasure()) > .025) {
                    split = 0;
                    break;
                }
                if (u.split || v.split) split++;
            }
            if (split == beats) {
                accepted.addAll(a);
                accepted.addAll(b);
            }
        }
        if (accepted.isEmpty()) return score;
        var aliases = new HashSet<Integer>();
        var revised = new ArrayList<>(notes);
        for (var mark : accepted) {
            if (mark.alias >= 0) aliases.add(mark.alias);
            for (int id : new int[]{mark.left, mark.right})
                revised.set(id, notes.get(id).withBeamDotsAndStem(0, 0, 1, 1));
        }
        var retained = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        int[] indices = new int[notes.size()];
        for (int i = 0; i < notes.size(); i++) if (!aliases.contains(i)) {
            indices[i] = retained.size();
            retained.add(revised.get(i));
            owners.add(i);
        }
        var pairs = new ArrayList<ScoreTremoloSource.Pair>();
        for (var mark : accepted) {
            int a = indices[mark.left], b = indices[mark.right];
            pairs.add(new ScoreTremoloSource.Pair("parallel:" + a, List.of(new ScoreTremoloSource.Anchor(0, a)),
                    List.of(new ScoreTremoloSource.Anchor(0, b)), 2, List.of(mark.ink),
                    ScoreTremoloSource.ClockPolicy.SHARED_DURATION));
        }
        return score.withNotes(retained, owners).withTremoloSource(ScoreTremoloSource.capture(0, retained.size(), pairs));
    }

    private static List<Mark> line(List<Integer> ids, List<ScoreNoteEvent> notes, MeasureRegion bar, int beats,
            byte[] gray, int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        if (ids.size() < beats * 2 || ids.size() > beats * 3) return List.of();
        ids.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
        var first = notes.get(ids.get(0));
        float gap = 0;
        for (var staff : staffs)
            if (staff.index() == first.staffIndex() && staff.count() == first.staffCount()
                    && staff.top() >= bar.top() * h && staff.bottom() <= bar.bottom() * h) gap = staff.gap();
        if (!(gap >= 10 && gap <= 32)) return List.of();
        for (int i : ids) {
            var n = notes.get(i);
            if (n.staffCount() != first.staffCount() || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.tiedFromPrevious()
                    || n.boundaryTies() != 0 || n.stemDirection() < 0 || n.crossStaffBeam()
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0 || ScoreNoteTiming.grace(n)
                    || n.beamCount() > 2 || n.unbeamedDurationBeats() > 1 || n.augmentationDots() != 0
                    || n.tupletDivisor() != 1 || NoteOrnament.tremoloBeams(n.articulations()) != 0) return List.of();
        }
        var result = new ArrayList<Mark>();
        float left = bar.left() * w, span = (bar.right() - bar.left()) * w;
        for (int i = 0; i < ids.size();) {
            int a = ids.get(i++);
            if (i == ids.size() || notes.get(a).stemDirection() != 1) return List.of();
            int alias = notes.get(ids.get(i)).stemDirection() == 0 ? ids.get(i++) : -1;
            if (i == ids.size()) return List.of();
            int b = ids.get(i++);
            var u = notes.get(a);
            var v = notes.get(b);
            if (v.stemDirection() != 1 || u.staffStep() == v.staffStep()
                    || Math.abs((u.positionInMeasure() - first.positionInMeasure()) * beats - result.size()) > .21f
                    || Math.abs((v.positionInMeasure() - u.positionInMeasure()) * beats - .5f) > .16f) return List.of();
            var start = PairedTremoloInk.stem(gray, w, h, left + span * u.positionInMeasure(), u.pageY() * h, gap, 1);
            var end = PairedTremoloInk.stem(gray, w, h, left + span * v.positionInMeasure(), v.pageY() * h, gap, 1);
            var mark = floating(gray, w, h, gap, a, b, alias, start, end);
            if (mark == null) return List.of();
            if (alias >= 0) {
                var n = notes.get(alias);
                float x = left + span * n.positionInMeasure(), y = n.pageY() * h;
                if (x <= start.x() + gap * .5f || x >= end.x() - gap * .5f
                        || y < mark.ink.top() * h || y > mark.ink.bottom() * h) return List.of();
            }
            result.add(mark);
        }
        return result.size() == beats ? result : List.of();
    }

    private static Mark floating(byte[] gray, int w, int h, float gap, int a, int b, int alias,
            PairedTremoloInk.Stem start, PairedTremoloInk.Stem end) {
        if (start == null || end == null) return null;
        int span = end.x() - start.x(), dy = end.endY() - start.endY();
        int top = Math.min(start.endY(), end.endY()), bottom = Math.max(start.endY(), end.endY()) + Math.round(1.6f * gap);
        if (span < 3 * gap || span > 6 * gap || Math.abs(dy) > gap || top < 0 || bottom >= h) return null;
        int near = Math.round(.27f * gap), far = Math.round(.99f * gap), rail = 0, split = 0;
        int left = 0, right = 0, margin = Math.round(.9f * gap);
        for (int i = 1; i < span; i++) {
            int pos = (start.endY() + Math.round((float) dy * i / span)) * w + start.x() + i;
            if (i < margin || span - i < margin) {
                int blank = 0;
                for (int j = 0; j < 1.45f * gap; j++) if ((gray[pos + j * w] & 255) > 160) blank++;
                if (blank > .7f * gap) {
                    if (i < margin) left++;
                    else right++;
                }
            } else if ((gray[pos + near * w] & 255) < 115 && (gray[pos + far * w] & 255) < 115) {
                rail++;
                for (int j = near + 1; j < far; j++) if ((gray[pos + j * w] & 255) > 140) {
                    split++;
                    break;
                }
            }
        }
        int center = span - 2 * margin + 1;
        if (left < 2 || right < 2 || rail < .75f * center) return null;
        var ink = new ScoreTremoloSource.Evidence(0, (float) start.x() / w, (float) top / h,
                (float) end.x() / w, (float) bottom / h);
        return new Mark(a, b, alias, ink, split >= .24f * center);
    }
}
