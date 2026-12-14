// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/** Resolve outward ties across a printed key change where displaced seconds share one onset. */
final class PairedSignatureTies {
    private PairedSignatureTies() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, byte[] raw,
            int width, int height) {
        if (gray == null || raw == null || raw == gray || width <= 0 || height <= 0
                || raw.length != (long) width * height || gray.length != raw.length) return score;
        var notes = score.notes();
        ArrayList<ScoreNoteEvent> revised = null;
        for (var change : score.keyChanges()) {
            int m = change.measureIndex();
            if (m <= 0 || m >= score.measures().size() || Math.abs(change.fifths()) < 3) continue;
            var left = score.measures().get(m - 1);
            var right = score.measures().get(m);
            float gap = (left.bottom() - left.top() + right.bottom() - right.top()) * height / 40;
            if (!Float.isFinite(gap) || gap < 10 || gap > 40 || left.right() > right.left()
                    || (right.left() - left.right()) * width > 2 * gap) continue;
            float end = -1, start = 2;
            for (var n : notes) {
                if (n.staffIndex() != 0) continue;
                if (n.measureIndex() == m - 1) end = Math.max(end, n.positionInMeasure());
                if (n.measureIndex() == m) start = Math.min(start, n.positionInMeasure());
            }
            if (end < .70f || start > .36f) continue;
            float x0 = (left.left() + end * (left.right() - left.left())) * width;
            float x1 = (right.left() + start * (right.right() - right.left())) * width;
            if (!Float.isFinite(x0 + x1) || x0 < 0 || x1 >= width || x1 - x0 < 7 * gap
                    || x1 - x0 > 15 * gap) continue;
            int lo = -1, hi = -1, count = 0;
            boolean blocked = false;
            for (int i = 0; i < notes.size(); i++) {
                var n = notes.get(i);
                if (n.staffIndex() != 0 || n.measureIndex() != m - 1 || end - n.positionInMeasure() > .015f)
                    continue;
                count++;
                if (!ordinary(n) || n.followingRestBeats() != 0 || n.beamCount() != 0
                        || n.unbeamedDurationBeats() != 1) blocked = true;
                if (lo < 0 || n.staffStep() < notes.get(lo).staffStep()) lo = i;
                if (hi < 0 || n.staffStep() > notes.get(hi).staffStep()) hi = i;
            }
            if (blocked || count != 2 || notes.get(hi).staffStep() - notes.get(lo).staffStep() != 1) continue;
            for (var r : score.rests())
                if (r.staffIndex() == 0 && ((r.measureIndex() == m - 1 && r.positionInMeasure() > end)
                        || (r.measureIndex() == m && r.positionInMeasure() < start))) blocked = true;
            if (blocked) continue;
            int lower = target(notes, m, start, notes.get(lo), score.keyChanges());
            int upper = target(notes, m, start, notes.get(hi), score.keyChanges());
            if (lower < 0 || upper < 0 || notes.get(lower).tiedFromPrevious() || notes.get(upper).tiedFromPrevious())
                continue;
            if (!arc(gray, raw, width, height, x0, x1, gap, notes.get(lo), notes.get(lower), 1)
                    || !arc(gray, raw, width, height, x0, x1, gap, notes.get(hi), notes.get(upper), -1)) continue;
            if (revised == null) revised = new ArrayList<>(notes);
            revised.set(lower, notes.get(lower).withIncomingTie(notes.get(lower).writtenAccidental()));
            revised.set(upper, notes.get(upper).withIncomingTie(notes.get(upper).writtenAccidental()));
        }
        return revised == null ? score : score.withNotes(revised, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    private static boolean ordinary(ScoreNoteEvent n) {
        return n.staffCount() == 2 && n.kind() == ScoreNoteEvent.Kind.PITCHED && !n.crossStaffBeam()
                && n.clefBottomDiatonic() != ScoreNoteEvent.CLEF_UNKNOWN && n.boundaryTies() == 0
                && n.visualSize() == ScoreNoteEvent.VisualSize.FULL && n.octaveShift() == 0
                && n.harmonicSemitones() == 0 && n.openStringTouch() == null;
    }

    private static int target(List<ScoreNoteEvent> notes, int m, float start, ScoreNoteEvent from,
            List<ScoreKeyChange> keys) {
        int index = -1;
        int pitch = ScoreTiePitchGuard.midi(from, keys);
        // No inherited key on a standalone page. Allow only a literal sign or an unchanged natural.
        if (pitch == Integer.MIN_VALUE)
            pitch = ScoreTiePitchGuard.writtenMidi(from.diatonicPitchIdentity(), from.writtenAccidental(), 0);
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffIndex() != 0 || n.staffStep() != from.staffStep()) continue;
            if (n.measureIndex() == m - 1 && from.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) return -1;
            if (n.measureIndex() != m || n.positionInMeasure() - start > .015f) continue;
            if (index >= 0 || !ordinary(n) || n.leadingRestBeats() != 0
                    || n.clefBottomDiatonic() != from.clefBottomDiatonic()
                    || ScoreTiePitchGuard.midi(n, keys) != pitch) return -1;
            index = i;
        }
        return index;
    }

    private static boolean arc(byte[] gray, byte[] raw, int width, int height, float x0, float x1, float gap,
            ScoreNoteEvent from, ScoreNoteEvent to, int side) {
        float y0 = from.pageY() * height, y1 = to.pageY() * height;
        if (!Float.isFinite(y0 + y1) || Math.abs(y1 - y0) > gap * .5f
                || Math.min(y0, y1) < 3 * gap || Math.max(y0, y1) >= height - 3 * gap) return false;
        int radius = Math.round(.16f * gap), wing = Math.round(.28f * gap) * width;
        // Follow a narrow ridge in both planes. A short interruption is allowed through a sharp or barline.
        for (int offset = 13; offset <= 22; offset += 3) {
            for (int rise = 17; rise <= 23; rise += 3) {
                int hits = 0, run = 0;
                for (int i = 2; i <= 30; i++) {
                    float t = i / 32f;
                    int x = Math.round(x0 + t * (x1 - x0));
                    int y = Math.round(y0 + t * (y1 - y0) + side * gap * (offset + rise * 4 * t * (1 - t)) / 20);
                    boolean found = false;
                    for (int dy = -radius; dy <= radius; dy++) {
                        int p = (y + dy) * width + x;
                        if (ridge(raw, p, wing) && ridge(gray, p, wing)) {
                            found = true;
                            break;
                        }
                    }
                    if (found) {
                        hits++;
                        run = 0;
                    } else if (++run > 2) break;
                    if (i == 30 && hits >= 24) return true;
                }
            }
        }
        return false;
    }

    private static boolean ridge(byte[] plane, int p, int wing) {
        int v = plane[p] & 255;
        return v < 152 && (plane[p - wing] & 255) > v + 30 && (plane[p + wing] & 255) > v + 30;
    }
}
