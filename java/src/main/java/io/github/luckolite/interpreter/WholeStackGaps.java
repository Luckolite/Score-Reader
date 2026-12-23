// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;

/** Detect a missing inner whole note in two adjacent prints of the same chord. */
final class WholeStackGaps {
    private WholeStackGaps() {}
    private record Stack(int first, int alias, List<Integer> steps, int pitch,
                         float x, float y, float gap, float middle) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, int width, int height,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs == null || staffs.size() != 2 || staffs.get(0).index() != 0 || staffs.get(1).index() != 1
                || score.measures().size() > 128 || width < 2L * height || height < 100 || gray == null
                || gray.length != (long) width * height || score.notes().size() < 6
                || score.notes().size() > 1024 || score.measures().size() < 2
                || score.meterChanges().stream().anyMatch(m -> m.quarterBeats() != 4)) return score;
        var notes = score.notes();
        var bars = new java.util.HashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != 2 || n.measureIndex() < 0 || n.measureIndex() >= score.measures().size())
                return score;
            bars.computeIfAbsent(n.measureIndex(), k -> new ArrayList<>()).add(i);
        }
        for (int m = 0; m + 1 < score.measures().size(); m++) {
            if (!bars.containsKey(m) || !bars.containsKey(m + 1)
                    || !WrittenThreeBeatSpans.sameRow(score.measures().get(m), score.measures().get(m + 1))) continue;
            var a = stack(score, bars.get(m), gray, width, height);
            if (a == null) continue;
            var b = stack(score, bars.get(m + 1), gray, width, height);
            if (b == null || !a.steps.equals(b.steps) || a.pitch != b.pitch
                    || Math.abs(a.gap - b.gap) > .15f * a.gap) continue;
            // A spurious header note can be removed only with a common-time glyph on both staves.
            if (a.alias >= 0) {
                var n = notes.get(a.alias);
                var bar = score.measures().get(m);
                float x = (bar.left() + (bar.right() - bar.left()) * n.positionInMeasure()) * width;
                boolean common = true;
                for (var staff : staffs)
                    common &= meter(gray, width, height, x, (staff.top() + staff.bottom()) / 2, a.gap);
                if (!common || x > a.x - 2 * a.gap) continue;
            }
            var aliases = new BitSet();
            boolean conflict = false;
            for (int i = 0; i < score.rests().size(); i++) {
                var r = score.rests().get(i);
                if (r.measureIndex() < m || r.measureIndex() > m + 1 || r.staffIndex() != 0) continue;
                var stack = r.measureIndex() == m ? a : b;
                var other = stack == a ? b : a;
                var bar = score.measures().get(r.measureIndex());
                float x = (bar.left() + (bar.right() - bar.left()) * r.positionInMeasure()) * width;
                float offset = (r.pageY() * height - stack.middle) / stack.gap;
                // A repeated V-shaped articulation below the stack can be mislabeled as a rest.
                if (r.staffCount() != 2 || r.kind() != ScoreRestEvent.Kind.LITERAL || r.durationBeats() != .5 || Math.abs(stack.x - x) > .5f * stack.gap
                        || offset < 2.6f || !accent(gray, width, height, stack, offset)
                        || !accent(gray, width, height, other, offset)) conflict = true;
                aliases.set(i);
            }
            if (conflict || score.clockContextSource().voiceGroups().stream().anyMatch(
                    group -> group.restIndices().stream().anyMatch(aliases::get))) continue;
            var edited = new ArrayList<ScoreNoteEvent>();
            var owners = new ArrayList<Integer>();
            for (int i = 0; i < notes.size(); i++) {
                if (i == a.alias) continue;
                var n = notes.get(i);
                edited.add(n);
                owners.add(i);
                if (i == a.first || i == b.first) {
                    var stack = i == a.first ? a : b;
                    edited.add(new ScoreNoteEvent(n.measureIndex(), n.positionInMeasure(), stack.pitch, 0, 2,
                            stack.y / height, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 4)
                            .withClef(n.clefBottomDiatonic()).withArticulations(n.articulations()));
                    owners.add(-1);
                }
            }
            var rests = new ArrayList<ScoreRestEvent>();
            for (int i = 0; i < score.rests().size(); i++) if (!aliases.get(i)) rests.add(score.rests().get(i));
            return score.withNotes(edited, owners).withRests(rests).withClockContextSource(
                    score.clockContextSource().afterNoteInsertions(owners).withoutRestAliases(aliases));
        }
        return score;
    }

    private static Stack stack(ScorePageInterpretation score, List<Integer> ids, byte[] gray, int width, int height) {
        if (ids.size() < 3 || ids.size() > 8) return null;
        var notes = score.notes();
        var members = new ArrayList<Integer>();
        int alias = -1;
        for (int id : ids) {
            var n = notes.get(id);
            if (n.staffIndex() != 0 || n.clefBottomDiatonic() != ScoreNoteEvent.CLEF_TREBLE
                    || n.stemDirection() != 0 || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || n.augmentationDots() != 0 || n.tupletDivisor() != 1 || n.tiedFromPrevious()
                    || n.harmonicSemitones() != 0 || n.openStringTouch() != null || ScoreNoteTiming.grace(n)
                    || n.boundaryTies() != 0 || n.crossStaffBeam() || n.octaveShift() != 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || (n.articulations() & ~NoteArticulation.ARTICULATIONS) != 0) return null;
            if (n.beamCount() == 0 && n.unbeamedDurationBeats() == 4) members.add(id);
            else if (alias == -1 && n.measureIndex() == 0 && n.staffStep() == 4 && n.beamCount() == 1
                    && n.positionInMeasure() < .25f) alias = id;
            else return null;
        }
        if (members.size() < 3) return null;
        members.sort(Comparator.comparingInt(i -> notes.get(i).staffStep()));
        var low = notes.get(members.get(0));
        var high = notes.get(members.get(members.size() - 1));
        var bar = score.measures().get(low.measureIndex());
        if (bar.cadenceQuarterBeats() != 0) return null;
        float gap = 2 * (low.pageY() - high.pageY()) * height / (high.staffStep() - low.staffStep());
        if (!(gap >= 10 && gap <= 36)) return null;
        float middle = low.pageY() * height + (low.staffStep() - 4) * gap / 2;
        float pos = 0;
        for (int id : members) pos += notes.get(id).positionInMeasure() / members.size();
        float x = (bar.left() + (bar.right() - bar.left()) * pos) * width;
        if (x < 2 * gap || x + 2 * gap >= width) return null;
        var steps = new ArrayList<Integer>();
        int pitch = Integer.MIN_VALUE;
        float y = 0;
        for (int id : members) {
            var n = notes.get(id);
            if (Math.abs(n.positionInMeasure() - pos) * (bar.right() - bar.left()) * width > gap * .5f
                    || n.pageY() * height < gap || n.pageY() * height > height - gap) return null;
            if (!steps.isEmpty() && n.staffStep() <= steps.get(steps.size() - 1)) return null;
            if (!steps.isEmpty() && n.staffStep() - steps.get(steps.size() - 1) == 4) {
                if (pitch != Integer.MIN_VALUE) return null;
                pitch = n.staffStep() - 2;
                y = middle - (pitch - 4) * gap / 2;
                if (y < gap || y + gap >= height || !hollow(gray, width, x, y, gap)) return null;
            }
            steps.add(n.staffStep());
        }
        return pitch == Integer.MIN_VALUE ? null : new Stack(members.get(0), alias, steps, pitch, x, y, gap, middle);
    }

    private static boolean dark(byte[] g, int w, float x, float y) {
        return (g[Math.round(y) * w + Math.round(x)] & 255) < 155;
    }

    // Whole notes have heavy lateral strokes around an open, right-slanting center.
    private static boolean hollow(byte[] g, int w, float x, float y, float gap) {
        for (int dx = -2; dx <= 2; dx++) for (int dy = -2; dy <= 2; dy++) {
            int rim = 0, white = 0;
            for (int j = -3; j <= 3; j++) {
                float cy = y + (j + dy) * gap / 10;
                float cx = x + (dx + .42f * j) * gap / 10;
                if (dark(g, w, cx - .5f * gap, cy)) rim++;
                if (dark(g, w, cx + .5f * gap, cy)) rim++;
                if (!dark(g, w, cx, cy)) white++;
            }
            if (rim >= 12 && white >= 5) return true;
        }
        return false;
    }

    private static boolean meter(byte[] g, int w, int h, float x, float y, float gap) {
        if (x < 2 * gap || x + 2 * gap >= w || y < 2 * gap || y + 2 * gap >= h) return false;
        for (int dx = 0; dx <= 7; dx++) for (int dy = -7; dy <= 7; dy++) {
            float cx = x + dx * gap / 10, cy = y + dy * gap / 10;
            int solid = 0, space = 0;
            for (int j = -6; j <= 6; j++) {
                if (Math.abs(j) < 2) continue;
                if (dark(g, w, cx - .53f * gap, cy + j * gap / 10)) solid++;
                if (!dark(g, w, cx, cy + j * gap / 10)) space++;
                if (j < 0 && dark(g, w, cx + .45f * gap, cy + j * gap / 10)) solid++;
                if (j > 0 && !dark(g, w, cx + .45f * gap, cy + j * gap / 10)) space++;
            }
            if (solid >= 13 && space >= 12) return true;
        }
        return false;
    }

    private static boolean accent(byte[] g, int w, int h, Stack s, float offset) {
        float y = s.middle + offset * s.gap;
        if (y < 2 * s.gap || y + 2 * s.gap >= h) return false;
        for (int dx = -3; dx <= 3; dx++) for (int dy = -3; dy <= 3; dy++) {
            int dark = 0, gap = 0;
            for (int j = 0; j < 9; j++) {
                float cy = y + (dy + j) * s.gap / 10;
                float cx = s.x + dx * s.gap / 10;
                if (dark(g, w, cx - (8 - j) * .045f * s.gap, cy)) dark++;
                if (dark(g, w, cx + (8 - j) * .045f * s.gap, cy)) dark++;
                if (j < 5 && !dark(g, w, cx, cy)) gap++;
            }
            if (dark >= 13 && gap >= 3) return true;
        }
        return false;
    }
}
