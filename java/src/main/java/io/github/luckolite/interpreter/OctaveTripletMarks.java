// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

/** Assign the three printed dashes to the moving octaves, not a held inner voice. */
final class OctaveTripletMarks {
    private OctaveTripletMarks() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, byte[] raw, int w, int h) {
        if (gray == raw || raw == null || gray == null || w < 1 || h < 1
                || gray.length != (long) w * h || gray.length != raw.length) return score;
        var notes = score.notes();
        boolean candidate = false;
        for (var n : notes) {
            if (n.staffCount() == 2 && n.staffIndex() == 0 && n.tupletDivisor() == 3 && moving(n)) {
                candidate = true;
                break;
            }
        }
        if (!candidate) return score;
        var bars = score.measures();
        var groups = new java.util.HashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() >= 0 && n.measureIndex() < bars.size() && n.staffCount() == 2
                    && n.staffIndex() == 0 && n.kind() == ScoreNoteEvent.Kind.PITCHED)
                groups.computeIfAbsent(n.measureIndex(), ignored -> new ArrayList<>()).add(i);
        }
        ArrayList<ScoreNoteEvent> edited = null;
        for (var entry : groups.entrySet()) {
            var bar = bars.get(entry.getKey());
            float gap = (bar.bottom() - bar.top()) * h / 20;
            if (!(gap >= 12 && gap <= 32)) continue;
            var ids = entry.getValue();
            ids.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            for (int i = 0; i + 5 < ids.size(); i++) {
                var head = notes.get(ids.get(i));
                if (!moving(head)) continue;
                int[] chord = new int[6];
                int held = -1, count = 0;
                for (int j = i; j < ids.size() && count < 6; j++) {
                    int id = ids.get(j);
                    var n = notes.get(id);
                    if (moving(n) && n.stemDirection() == head.stemDirection()
                            && n.clefBottomDiatonic() == head.clefBottomDiatonic()) chord[count++] = id;
                    else if (held < 0 && count <= 2 && inner(n, head, bar, w, gap)) held = id;
                    else break;
                }
                if (count < 6 || !proved(notes, chord, bar, gray, raw, w, h, gap)) continue;
                int first = Math.min(notes.get(chord[0]).staffStep(), notes.get(chord[1]).staffStep());
                if (held < 0 && i > 0 && inner(notes.get(ids.get(i - 1)), head, bar, w, gap))
                    held = ids.get(i - 1);
                if (held >= 0 && (notes.get(held).staffStep() <= first || notes.get(held).staffStep() >= first + 7))
                    continue;
                for (int id : chord) {
                    var n = notes.get(id);
                    if ((n.articulations() & NoteArticulation.TENUTO) != 0) continue;
                    if (edited == null) edited = new ArrayList<>(notes);
                    edited.set(id, n.withArticulations(n.articulations() | NoteArticulation.TENUTO));
                }
                // A separate stem continuing through a tie has no new attack on the moving beam.
                if (held >= 0 && notes.get(held).stemDirection() < 0 && notes.get(held).articulations() == NoteArticulation.TENUTO
                        && notes.get(chord[0]).articulations() == NoteArticulation.TENUTO
                        && notes.get(chord[1]).articulations() == NoteArticulation.TENUTO
                        && continues(score, notes.get(held))) {
                    if (edited == null) edited = new ArrayList<>(notes);
                    edited.set(held, notes.get(held).withArticulations(0));
                }
                i += ids.get(i + 5) == chord[5] ? 5 : 6;
            }
        }
        return edited == null ? score : score.withNotes(edited, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    private static boolean continues(ScorePageInterpretation score, ScoreNoteEvent held) {
        int next = held.measureIndex() + 1;
        if (next >= score.measures().size() || held.positionInMeasure() < .55f) return false;
        for (var n : score.notes())
            if (n.measureIndex() == next && n.staffIndex() == held.staffIndex() && n.positionInMeasure() < .22f
                    && n.tiedFromPrevious() && n.diatonicPitchIdentity() == held.diatonicPitchIdentity()) return true;
        return false;
    }

    private static boolean inner(ScoreNoteEvent n, ScoreNoteEvent head, MeasureRegion bar, int w, float gap) {
        return n.stemDirection() == -head.stemDirection() && n.unbeamedDurationBeats() == 1
                && n.beamCount() == 0 && n.tupletDivisor() == 1 && n.clefBottomDiatonic() == head.clefBottomDiatonic()
                && Math.abs(n.positionInMeasure() - head.positionInMeasure()) * (bar.right() - bar.left()) * w < .7f * gap;
    }

    private static boolean moving(ScoreNoteEvent n) {
        return n.beamCount() == 1 && n.tupletDivisor() == 3 && n.tupletNormalNotes() == 2
                && n.stemDirection() != 0 && !n.crossStaffBeam() && n.augmentationDots() == 0
                && n.visualSize() == ScoreNoteEvent.VisualSize.FULL && !ScoreNoteTiming.grace(n)
                && (n.articulations() & NoteArticulation.ARTICULATIONS & ~NoteArticulation.TENUTO) == 0;
    }

    private static boolean proved(List<ScoreNoteEvent> notes, int[] chord, MeasureRegion bar,
            byte[] gray, byte[] raw, int w, int h, float gap) {
        float lastX = 0, lastOffset = 0;
        float span = (bar.right() - bar.left()) * w;
        for (int k = 0; k < 6; k += 2) {
            var a = notes.get(chord[k]);
            var b = notes.get(chord[k + 1]);
            if (Math.abs(a.staffStep() - b.staffStep()) != 7
                    || Math.abs(a.positionInMeasure() - b.positionInMeasure()) * span > .5f * gap) return false;
            if (!(Math.abs(a.pageY() - b.pageY()) * h >= 3 * gap
                    && Math.abs(a.pageY() - b.pageY()) * h <= 4.1f * gap)) return false;
            var top = a.staffStep() > b.staffStep() ? a : b;
            float x = bar.left() * w + top.positionInMeasure() * span, y = top.pageY() * h;
            if (!(x >= 2 * gap && x < w - 2 * gap && y >= 5 * gap && y < h)
                    || k > 0 && (x - lastX < 1.35f * gap || x - lastX > 4.5f * gap)) return false;
            float offset = dash(gray, raw, w, x, y, gap, top.stemDirection() > 0);
            if (offset < 0 || k > 0 && Math.abs(offset - lastOffset) > gap * .55f) return false;
            lastX = x;
            lastOffset = offset;
        }
        return true;
    }

    private static float dash(byte[] gray, byte[] raw, int w, float x, float y, float gap, boolean beamSide) {
        int near = Math.round(y - gap * (beamSide ? 2.6f : .9f));
        int far = Math.round(y - gap * (beamSide ? 4.2f : 1.75f));
        int col = Math.round(x + (beamSide ? gap * .23f : 0));
        int height = 0;
        for (int row = far; row <= near; row++) {
            int p = row * w + col;
            if (stroke(gray, p, gap) && stroke(raw, p, gap)) {
                if (++height > .39f * gap) return -1;
            } else {
                if (height >= Math.max(2, Math.round(.11f * gap))) return y - row + height * .5f;
                height = 0;
            }
        }
        return -1;
    }

    private static boolean stroke(byte[] data, int p, float gap) {
        if ((data[p] & 255) >= 165) return false;
        int l = 0, r = 0;
        while (l <= gap * 1.2f && (data[p - l - 1] & 255) < 165) l++;
        while (r <= gap * 1.2f && (data[p + r + 1] & 255) < 165) r++;
        return l + r + 1 >= gap * .91f && l + r + 1 <= gap * 1.53f && Math.abs(l - r) <= gap * .93f;
    }
}
