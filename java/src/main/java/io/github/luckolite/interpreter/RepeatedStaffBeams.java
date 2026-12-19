// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

/** Recover lost secondary beams only where a repeated passage and its
 * independently timed accompaniment agree on the subdivision. */
final class RepeatedStaffBeams {
    private RepeatedStaffBeams() {}

    private record Shape(int step, int dots, int stem, boolean grace) {}
    private record Column(float x, int beams, List<Integer> indices, List<Shape> chord) {}
    private record Lane(List<Column> columns, int ticks) {}
    private record Passage(Lane voice, Lane accompaniment) {}
    private record Key(int staff, int ticks, List<List<Shape>> chords) {}

    static List<ScoreNoteEvent> restore(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests) {
        if (notes.size() < 24) return notes;
        var excluded = new HashSet<Integer>();
        for (var rest : rests) excluded.add(rest.measureIndex());
        var bars = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam() || n.tupletDivisor() > 1
                    || n.leadingRestBeats() > 0 || n.followingRestBeats() > 0
                    || n.beamCount() < 1 || n.beamCount() > 2 || n.augmentationDots() > 1
                    || (n.beamCount() == 2 && n.augmentationDots() != 0)) {
                excluded.add(n.measureIndex());
            } else if (!excluded.contains(n.measureIndex())) {
                bars.computeIfAbsent(n.measureIndex(), ignored -> new ArrayList<>()).add(i);
            }
        }
        if (bars.size() < 2) return notes;
        var complete = new HashMap<Key, List<Passage>>();
        var overfull = new ArrayList<Passage>();
        for (var entry : bars.entrySet()) {
            if (excluded.contains(entry.getKey()) || entry.getValue().size() < 12) continue;
            var a = lane(notes, entry.getValue(), 0);
            var b = lane(notes, entry.getValue(), 1);
            if (a == null || b == null) continue;
            if (a.ticks == b.ticks) {
                complete.computeIfAbsent(key(0, a, b), ignored -> new ArrayList<>()).add(new Passage(a, b));
                complete.computeIfAbsent(key(1, b, a), ignored -> new ArrayList<>()).add(new Passage(b, a));
            } else overfull.add(a.ticks > b.ticks ? new Passage(a, b) : new Passage(b, a));
        }
        if (complete.isEmpty()) return notes;
        ArrayList<ScoreNoteEvent> result = null;
        for (var target : overfull) {
            var voice = target.voice;
            int staff = notes.get(voice.columns.get(0).indices.get(0)).staffIndex();
            var matches = complete.get(key(staff, voice, target.accompaniment));
            if (matches == null) continue;
            Lane reference = null;
            for (var candidate : matches) {
                if (!aligned(target.accompaniment, candidate.accompaniment, false)
                        || !aligned(voice, candidate.voice, true)) continue;
                if (reference != null && !sameBeams(reference, candidate.voice)) {
                    reference = null;
                    break;
                }
                reference = candidate.voice;
            }
            if (reference == null) continue;
            if (result == null) result = new ArrayList<>(notes);
            for (int i = 0; i < voice.columns.size(); i++) {
                var column = voice.columns.get(i);
                if (column.beams == reference.columns.get(i).beams) continue;
                for (int index : column.indices) result.set(index, notes.get(index).withBeamCount(2));
            }
        }
        return result == null ? notes : result;
    }

    private static Key key(int staff, Lane voice, Lane accompaniment) {
        return new Key(staff, accompaniment.ticks, voice.columns.stream().map(Column::chord).toList());
    }

    private static Lane lane(List<ScoreNoteEvent> notes, List<Integer> indices, int staff) {
        var columns = new ArrayList<Column>();
        int ticks = 0;
        for (int index : indices) {
            var n = notes.get(index);
            if (n.staffIndex() != staff) continue;
            boolean grace = (n.articulations() & NoteOrnament.GRACE) != 0;
            var shape = new Shape(n.staffStep(), n.augmentationDots(), n.stemDirection(), grace);
            var last = columns.isEmpty() ? null : columns.get(columns.size() - 1);
            if (last == null || n.positionInMeasure() - last.x > .025f) {
                last = new Column(n.positionInMeasure(), n.beamCount(), new ArrayList<>(), new ArrayList<>());
                columns.add(last);
                if (!grace) ticks += n.beamCount() == 2 ? 1 : 2 + n.augmentationDots();
            } else {
                var first = last.chord.get(0);
                if (Math.abs(n.positionInMeasure() - last.x) > .012f || n.beamCount() != last.beams
                        || first.grace != grace || first.dots != shape.dots || first.stem != shape.stem)
                    return null;
            }
            last.indices.add(index);
            last.chord.add(shape);
        }
        if (columns.size() < 6) return null;
        for (var column : columns) column.chord.sort(Comparator.comparingInt(Shape::step));
        return new Lane(columns, ticks);
    }

    private static boolean sameBeams(Lane a, Lane b) {
        for (int i = 0; i < a.columns.size(); i++)
            if (a.columns.get(i).beams != b.columns.get(i).beams) return false;
        return true;
    }

    private static boolean aligned(Lane target, Lane source, boolean repair) {
        if (target.columns.size() != source.columns.size()) return false;
        float offset = target.columns.get(0).x - source.columns.get(0).x;
        for (int i = 0; i < target.columns.size(); i++) {
            var a = target.columns.get(i);
            var b = source.columns.get(i);
            if (Math.abs(a.x - b.x - offset) > .02f || a.chord.size() != b.chord.size()) return false;
            var first = a.chord.get(0);
            var other = b.chord.get(0);
            if (first.grace != other.grace || first.dots != other.dots) return false;
            if (a.beams != b.beams && (!repair || a.beams != 1 || first.grace)) return false;
        }
        return true;
    }
}

