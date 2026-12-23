// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;

/** Recover occluded chord members when consecutive attacks repeat in pairs. */
final class PairedChordHeads {
    private PairedChordHeads() {}
    private record Lane(int measure, int staff) {}
    private record Pair(Column left, Column right, boolean interior) {}
    private record Column(float x, List<Integer> ids) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, int width, int height,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = score.notes();
        if (gray == null || gray.length != (long) width * height || width < 2L * height || staffs.size() != 2
                || notes.size() < 8 || notes.size() > 1024) return score;
        var lanes = new HashMap<Lane, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != 2 || n.measureIndex() < 0 || n.measureIndex() >= score.measures().size()) return score;
            lanes.computeIfAbsent(new Lane(n.measureIndex(), n.staffIndex()), k -> new ArrayList<>()).add(i);
        }

        var insert = new HashMap<Integer, ScoreNoteEvent>();
        var aligned = new HashMap<Integer, ScoreNoteEvent>();
        for (var entry : lanes.entrySet()) {
            var lane = entry.getKey();
            var bar = score.measures().get(lane.measure);
            if (bar.cadenceQuarterBeats() != 0 || entry.getValue().size() < 8) continue;
            for (var staff : staffs) {
                float gap = staff.gap();
                if (staff.index() != lane.staff || !(gap >= 10 && gap <= 36)) continue;
                var cols = columns(notes, entry.getValue(), bar, width, gap);
                for (var pair : candidates(notes, cols)) {
                    var a = pair.left;
                    var b = pair.right;
                    if (a.ids.size() > b.ids.size()) { var temp = a; a = b; b = temp; }
                    if (a.ids.size() + 1 != b.ids.size() || !contains(notes, b, a)) continue;
                    var target = a;
                    var extra = b.ids.stream().map(notes::get).filter(n -> target.ids.stream()
                            .noneMatch(id -> notes.get(id).staffStep() == n.staffStep())).toList();
                    if (extra.size() != 1) continue;
                    var ref = extra.get(0);
                    var first = notes.get(a.ids.get(0));
                    boolean displaced = pair.interior
                            && ref.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL
                            && ref.stemDirection() == 0 && first.stemDirection() == 1
                            && a.ids.stream().map(notes::get).anyMatch(n -> n.staffStep() == ref.staffStep() - 1);
                    if (!displaced && (ref.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || ref.stemDirection() == 0)
                            || ref.clefBottomDiatonic() != first.clefBottomDiatonic()) continue;
                    if (!displaced && first.stemDirection() != ref.stemDirection()
                            || a.ids.stream().map(notes::get).anyMatch(PairedChordHeads::unsafe)
                            || b.ids.stream().map(notes::get).anyMatch(PairedChordHeads::unsafe)) continue;
                    if (score.rests().stream().anyMatch(r -> r.staffIndex() == lane.staff
                            && r.measureIndex() == lane.measure
                            && Math.abs(r.positionInMeasure() - first.positionInMeasure())
                            * (bar.right() - bar.left()) * width < gap)) continue;
                    float y = ref.pageY() * height;
                    float offset = displaced ? 1.15f * gap : 0;
                    if (!matches(gray, width, height, a.x + offset, b.x + offset, y, gap)) continue;
                    int owner = a.ids.get(0);
                    insert.put(owner, new ScoreNoteEvent(lane.measure, first.positionInMeasure(), ref.staffStep(),
                            lane.staff, 2, ref.pageY(), false, 0, ref.beamCount(),
                            ref.writtenAccidental(), ref.unbeamedDurationBeats()).withStemDirection(ref.stemDirection())
                            .withClef(first.clefBottomDiatonic()).withArticulations(first.articulations()));
                    for (int id : a.ids) {
                        var n = notes.get(id);
                        if (n.stemDirection() == 0 && Math.abs(n.staffStep() - ref.staffStep()) == 1)
                            aligned.put(id, n.withPositionInMeasure(first.positionInMeasure()));
                    }
                }
            }
        }
        if (insert.isEmpty()) return score;
        var owners = new ArrayList<Integer>();
        var restored = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < notes.size(); i++) {
            restored.add(aligned.getOrDefault(i, notes.get(i)));
            owners.add(i);
            if (insert.containsKey(i)) {
                restored.add(insert.get(i));
                owners.add(-1);
            }
        }
        return score.withNotes(restored, owners).withClockContextSource(score.clockContextSource().afterNoteInsertions(owners));
    }

    // One isolated flag without a stem cannot establish an independent
    // eighth voice in a bar of repeated synchronous quarter-note chords.
    static ScorePageInterpretation repeatedQuarters(ScorePageInterpretation score, int width,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = score.notes();
        if (staffs.size() != 2 || score.openingPickup() || score.meterChanges().isEmpty()
                || notes.size() < 15 || notes.size() > 1024) return score;
        var candidates = new java.util.BitSet();
        for (var n : notes) {
            if (n.staffCount() != 2 || n.measureIndex() < 0 || n.measureIndex() >= score.measures().size())
                return score;
            if (n.beamCount() == 1 && n.stemDirection() == 0) candidates.set(n.measureIndex());
        }
        if (candidates.isEmpty()) return score;
        for (var rest : score.rests()) candidates.clear(rest.measureIndex());
        ArrayList<ScoreNoteEvent> edited = null;
        for (int m = candidates.nextSetBit(0); m >= 0; m = candidates.nextSetBit(m + 1)) {
            var bar = score.measures().get(m);
            if (bar.cadenceQuarterBeats() != 0) continue;
            ScoreMeterChange meter = null;
            for (var change : score.meterChanges())
                if (change.measureIndex() <= m && (meter == null || change.measureIndex() > meter.measureIndex()))
                    meter = change;
            if (meter == null || meter.denominator() != 4 || meter.numerator() < 3 || meter.numerator() > 6)
                continue;
            var upper = new ArrayList<Integer>();
            var lower = new ArrayList<Integer>();
            for (int i = 0; i < notes.size(); i++) {
                var n = notes.get(i);
                if (n.measureIndex() == m) (n.staffIndex() == 0 ? upper : lower).add(i);
            }
            float gap = Math.min(staffs.get(0).gap(), staffs.get(1).gap());
            var a = columns(notes, upper, bar, width, gap);
            var b = columns(notes, lower, bar, width, gap);
            if (a.size() != meter.numerator() || b.size() != a.size()) continue;
            int isolated = loneFlag(notes, a, b, gap);
            if (isolated < 0) continue;
            if (edited == null) edited = new ArrayList<>(notes);
            edited.set(isolated, notes.get(isolated).withBeamAndStem(0, 0, 1f));
        }
        return edited == null ? score : score.withNotes(edited,
                java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    private static int loneFlag(List<ScoreNoteEvent> notes, List<Column> a, List<Column> b, float gap) {
        for (int i = 0; i < a.size(); i++)
            if (Math.abs(a.get(i).x - b.get(i).x) > .75f * gap) return -1;
        int flag = -1;
        for (var hand : List.of(a, b)) {
            var shape = new java.util.HashSet<Integer>();
            int direction = 0;
            for (var col : hand) {
                if (col != hand.get(0) && col.ids.size() != shape.size()) return -1;
                var steps = new java.util.HashSet<Integer>();
                for (int id : col.ids) {
                    var n = notes.get(id);
                    if (!steps.add(n.staffStep()) || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                            || n.tiedFromPrevious() || n.boundaryTies() != 0) return -1;
                    if (n.beamCount() == 1) {
                        if (flag >= 0 || col.ids.size() < 3 || n.stemDirection() != 0) return -1;
                        flag = id;
                    } else if (n.stemDirection() != 0) {
                        if (direction != 0 && direction != n.stemDirection()) return -1;
                        direction = n.stemDirection();
                    }
                }
                if (shape.isEmpty()) shape = steps;
                else if (!shape.equals(steps)) return -1;
            }
            if (direction == 0) return -1;
        }
        return flag;
    }


    private static List<Column> columns(List<ScoreNoteEvent> notes, List<Integer> ids, MeasureRegion bar,
            int width, float gap) {
        ids.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
        var cols = new ArrayList<Column>();
        for (int id : ids) {
            var n = notes.get(id);
            if ((n.beamCount() != 1 && !(n.beamCount() == 0 && n.unbeamedDurationBeats() == 1)) || n.augmentationDots() != 0 || n.tupletDivisor() != 1 || n.crossStaffBeam()
                    || n.octaveShift() != 0 || ScoreNoteTiming.grace(n)
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL) return List.of();
            float x = (bar.left() + (bar.right() - bar.left()) * n.positionInMeasure()) * width;
            if (cols.isEmpty() || x - cols.get(cols.size() - 1).x > gap * .95f)
                cols.add(new Column(x, new ArrayList<>()));
            cols.get(cols.size() - 1).ids.add(id);
        }
        for (var c : cols) if (c.ids.size() < 2 || c.ids.size() > 6) return List.of();
        return cols;
    }

    private static List<Pair> candidates(List<ScoreNoteEvent> notes, List<Column> cols) {
        if (cols.size() < 3) return List.of();
        int missing = isolatedGap(notes, cols);
        if (missing >= 0) {
            int reference = missing == 0 ? 1 : missing - 1;
            if (missing % 2 == 0 && missing + 1 < cols.size()
                    && cols.get(missing + 1).ids.stream().map(notes::get).noneMatch(PairedChordHeads::unsafe))
                reference = missing + 1;
            return List.of(new Pair(cols.get(missing), cols.get(reference), missing > 0 && missing + 1 < cols.size()));
        }
        if (cols.size() % 2 != 0) return List.of();
        int complete = 0;
        var gaps = new ArrayList<Pair>();
        for (int i = 0; i < cols.size(); i += 2) {
            var left = cols.get(i);
            var right = cols.get(i + 1);
            if (left.ids.size() == right.ids.size() && contains(notes, right, left)) complete++;
            else gaps.add(new Pair(left, right, false));
        }
        return complete * 4 >= cols.size() ? gaps : List.of();
    }

    // With three or more consecutive copies we can infer the template even for odd-length runs.
    private static int isolatedGap(List<ScoreNoteEvent> notes, List<Column> cols) {
        var full = cols.get(0).ids.size() >= cols.get(1).ids.size() ? cols.get(0) : cols.get(1);
        int missing = -1;
        for (int i = 0; i < cols.size(); i++) {
            var c = cols.get(i);
            if (!contains(notes, full, c)) return -1;
            if (c.ids.size() == full.ids.size()) continue;
            if (missing >= 0 || c.ids.size() + 1 != full.ids.size()) return -1;
            missing = i;
        }
        return missing;
    }

    private static boolean unsafe(ScoreNoteEvent n) {
        return n.tiedFromPrevious() || n.boundaryTies() != 0
                || (n.articulations() & ~NoteArticulation.ARTICULATIONS) != 0
                || n.harmonicSemitones() != 0 || n.openStringTouch() != null;
    }

    private static boolean contains(List<ScoreNoteEvent> notes, Column larger, Column smaller) {
        for (int i : smaller.ids) {
            var n = notes.get(i);
            if (larger.ids.stream().map(notes::get).noneMatch(m -> m.staffStep() == n.staffStep()
                    && m.beamCount() == n.beamCount() && m.writtenAccidental() == n.writtenAccidental())) return false;
        }
        return true;
    }

    private static boolean matches(byte[] ink, int width, int height, float x, float refX, float y, float gap) {
        if (Math.min(x, refX) < gap || Math.max(x, refX) + gap >= width || y < gap || y + gap >= height) return false;
        for (int shift = -2; shift <= 2; shift++) {
            int dark = 0, reference = 0, different = 0;
            for (int row = -4; row <= 4; row++) for (int col = -5; col <= 5; col++) {
                float dx = col * gap / 10;
                boolean body = (ink[Math.round(y + (row + shift) * gap / 10) * width + Math.round(x + dx)] & 255) < 155;
                if (body) dark++;
                boolean original = (ink[Math.round(y + row * gap / 10) * width + Math.round(refX + dx)] & 255) < 155;
                if (original) reference++;
                if (body != original) different++;
            }
            if (dark >= 75 && reference >= 75 && different <= 24) return true;
        }
        return false;
    }
}
