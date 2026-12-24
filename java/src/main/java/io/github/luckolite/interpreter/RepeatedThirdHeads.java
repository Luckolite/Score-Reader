// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** Use separately decoded thirds on this staff to test for repeated fused noteheads. */
final class RepeatedThirdHeads {
    private RepeatedThirdHeads() {}

    private record Key(int staff, int middle, int clef, int beams, int stem, int marks) {}
    private record Sample(int index, float x, float y, float gap) {}
    private record Split(float halfGap, int marks) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = score.notes();
        if (gray == null || gray.length != (long) width * height || width < 2L * height
                || staffs.size() != 2 || notes.size() < 4 || notes.size() > 512) return score;
        var templates = new HashMap<Key, Sample>();
        var singles = new HashMap<Key, List<Sample>>();
        for (var staff : staffs) {
            float gap = staff.gap();
            if (!(gap >= 10 && gap <= 36) || staff.count() != 2) continue;
            for (int i = 0; i < notes.size(); i++) {
                var n = notes.get(i);
                if (n.staffIndex() != staff.index() || !eligible(n)
                        || n.measureIndex() < 0 || n.measureIndex() >= score.measures().size()) continue;
                var bar = score.measures().get(n.measureIndex());
                float span = (bar.right() - bar.left()) * width;
                float x = bar.left() * width + span * n.positionInMeasure(), y = n.pageY() * height;
                if (x < gap || x + gap >= width || y < 3 * gap || y + 3 * gap >= height) continue;
                int partners = 0;
                ScoreNoteEvent upper = null;
                for (var other : notes) {
                    if (other == n || other.measureIndex() != n.measureIndex() || other.staffIndex() != n.staffIndex()
                            || Math.abs(other.positionInMeasure() - n.positionInMeasure()) * span > .72f * gap) continue;
                    partners++;
                    if (other.staffStep() == n.staffStep() + 2 && eligible(other)
                            && other.stemDirection() == n.stemDirection() && other.beamCount() == n.beamCount()
                            && other.articulations() == n.articulations()) upper = other;
                }
                int marks = n.articulations() & NoteArticulation.STACCATO;
                if (partners == 1 && upper != null && marks == n.articulations()) {
                    float delta = y - upper.pageY() * height;
                    if (delta < .82f * gap || delta > 1.18f * gap) continue;
                    var key = new Key(staff.index(), n.staffStep() + 1, n.clefBottomDiatonic(),
                            n.beamCount(), n.stemDirection(), marks);
                    templates.putIfAbsent(key, new Sample(i, x, y - delta / 2, delta));
                } else if (partners == 0) {
                    var key = new Key(staff.index(), n.staffStep(), n.clefBottomDiatonic(),
                            n.beamCount(), n.stemDirection(), marks);
                    singles.computeIfAbsent(key, k -> new ArrayList<>()).add(new Sample(i, x, y, gap));
                }
            }
        }
        var splits = new HashMap<Integer, Split>();
        for (var key : templates.keySet()) {
            var candidates = singles.getOrDefault(key, List.of());
            if (candidates.size() < 2) continue;
            var ref = templates.get(key);
            var matched = new ArrayList<Sample>();
            for (var s : candidates) {
                if (!matches(gray, width, ref, s)) continue;
                if (notes.get(s.index).articulations() != key.marks
                        && !dotOnly(gray, width, s, key.stem)) continue;
                matched.add(s);
            }
            if (matched.size() < 2) continue;
            for (var s : matched) splits.put(s.index, new Split(ref.gap / (2 * height), key.marks));
        }
        if (splits.isEmpty()) return score;
        var edited = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) {
            var split = splits.get(i);
            var n = notes.get(i);
            edited.add(split == null ? n : member(n, split, -1));
            owners.add(i);
            if (split != null) {
                edited.add(member(n, split, 1));
                owners.add(-1);
            }
        }
        return score.withNotes(edited, owners).withClockContextSource(score.clockContextSource().afterNoteInsertions(owners));
    }

    private static boolean eligible(ScoreNoteEvent n) {
        int marks = n.articulations();
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.staffCount() == 2
                && n.visualSize() == ScoreNoteEvent.VisualSize.FULL && !n.crossStaffBeam()
                && n.tupletDivisor() == 1 && n.beamCount() > 0 && n.beamCount() <= 2
                && n.stemDirection() != 0 && !n.tiedFromPrevious() && n.boundaryTies() == 0
                && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && n.harmonicSemitones() == 0 && n.openStringTouch() == null && !ScoreNoteTiming.grace(n)
                && (marks == 0 || marks == NoteArticulation.STACCATO
                        || marks == (NoteArticulation.STACCATO | NoteOrnament.MORDENT));
    }

    private static ScoreNoteEvent member(ScoreNoteEvent n, Split split, int side) {
        return new ScoreNoteEvent(n.measureIndex(), n.positionInMeasure(), n.staffStep() + side,
                n.staffIndex(), n.staffCount(), n.pageY() - side * split.halfGap, false, n.augmentationDots(),
                n.beamCount(), n.writtenAccidental(), n.unbeamedDurationBeats(), n.tupletDivisor(),
                n.followingRestBeats(), split.marks, n.clefBottomDiatonic(), false, n.leadingRestBeats(),
                n.compactOpening(), n.octaveShift(), 0, n.tupletNormalNotes(), n.stemDirection(), n.kind(), n.visualSize());
    }

    // Compare the full head pair and require ink at both outer shoulders, away from the shaft.
    private static boolean matches(byte[] gray, int width, Sample ref, Sample s) {
        int mismatch = 0, top = 0, bottom = 0;
        for (int dy = -11; dy <= 11; dy++) for (int dx = -8; dx <= 8; dx++) {
            boolean ink = dark(gray, width, s, dx, dy);
            if (ink != dark(gray, width, ref, dx, dy)) mismatch++;
            if (ink && Math.abs(dx) <= 4) {
                if (dy <= -7) top++;
                if (dy >= 7) bottom++;
            }
        }
        return mismatch <= 75 && top >= 23 && bottom >= 23;
    }

    private static boolean dark(byte[] gray, int width, Sample s, int dx, int dy) {
        int x = Math.round(s.x + s.gap * dx / 10), y = Math.round(s.y + s.gap * dy / 10);
        return (gray[y * width + x] & 255) < 155;
    }

    // A compact isolated dot matching the articulation on the template cannot be a zigzag.
    private static boolean dotOnly(byte[] gray, int width, Sample s, int stem) {
        int ink = 0;
        for (int dy = 13; dy <= 27; dy++) for (int dx = -9; dx <= 9; dx++) {
            if (!dark(gray, width, s, dx, dy * stem)) continue;
            if (Math.abs(dx) > 4 || dy >= 24) return false;
            ink++;
        }
        return ink >= 5 && ink <= 34;
    }
}
