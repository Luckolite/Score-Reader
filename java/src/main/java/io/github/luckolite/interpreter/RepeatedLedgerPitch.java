// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/** Expanded ledger spacing can place a note one diatonic step outside its printed pitch. */
final class RepeatedLedgerPitch {
    private RepeatedLedgerPitch() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        if (gray == null || gray.length != (long) width * height || width < 2L * height
                || staffs.size() != 2 || score.notes().size() > 1024) return score;
        var notes = score.notes();
        ArrayList<ScoreNoteEvent> changed = null;
        for (var staff : staffs) {
            float gap = staff.gap();
            if (gap < 10 || gap > 36 || staff.count() != 2) continue;
            var groups = new java.util.HashMap<Integer, List<Integer>>();
            for (int i = 0; i < notes.size(); i++) {
                var n = notes.get(i);
                int step = n.staffStep(), distance = Math.abs(step - 4) - 4;
                if (distance < 3 || distance > 8 || n.staffCount() != 2 || n.staffIndex() != staff.index()
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || n.crossStaffBeam() || ScoreNoteTiming.grace(n) || n.octaveShift() != 0
                        || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || n.measureIndex() < 0 || n.measureIndex() >= score.measures().size()) continue;
                var bar = score.measures().get(n.measureIndex());
                float x = (bar.left() + (bar.right() - bar.left()) * n.positionInMeasure()) * width;
                float y = n.pageY() * height;
                // A pitch must remain supported under small scale changes. This rejects
                // fat ovals and near-touching chord heads at the edge of the search band.
                if (!supports(gray, width, height, x, y, gap * 1.06f, step)) continue;
                if (supports(gray, width, height, x, y, gap, step)) {
                    groups.computeIfAbsent(step, k -> new ArrayList<>()).add(i);
                } else if (distance == 4 && supports(gray, width, height, x, y, gap * 1.12f, step)
                        && repeatedFigure(score, i, width, height, gap)) {
                    if (changed == null) changed = new ArrayList<>(notes);
                    changed.set(i, n.withStaffStep(step + (step < 0 ? 1 : -1)));
                }
            }
            for (var entry : groups.entrySet()) {
                var votes = entry.getValue();
                if (votes.size() < 2 && !repeatedFigure(score, votes.get(0), width, height, gap)) continue;
                int step = entry.getKey();
                if (changed == null) changed = new ArrayList<>(notes);
                for (int i : votes)
                    changed.set(i, notes.get(i).withStaffStep(step + (step < 0 ? 1 : -1)));
            }
        }
        if (changed == null) return score;
        return score.withNotes(changed, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    /** A single displaced ledger can also be confirmed by two copies of a monophonic
     * figure. The calculated step must match both the visible ledger and the vertical
     * shift of all the other attacks. */
    private static boolean repeatedFigure(ScorePageInterpretation score, int index, int width, int height, float gap) {
        var notes = score.notes();
        var target = notes.get(index);
        if (target.beamCount() < 1 || target.stemDirection() == 0 || target.tiedFromPrevious()
                || target.boundaryTies() != 0 || target.harmonicSemitones() != 0) return false;
        var bar = score.measures().get(target.measureIndex());
        // Two individually decoded notes at the same height can supply the
        // reference even when the neighboring attacks are chords.
        int corrected = target.staffStep() + (target.staffStep() < 0 ? 1 : -1);
        float span = (bar.right() - bar.left()) * width;
        if (target.augmentationDots() == 0 && target.tupletDivisor() == 1) {
            int matches = 0;
            float previous = Float.NEGATIVE_INFINITY;
            for (var n : notes) {
                if (n.measureIndex() != target.measureIndex() || n.staffIndex() != target.staffIndex()
                        || n.staffStep() != corrected || n.beamCount() != target.beamCount()
                        || n.stemDirection() != target.stemDirection() || n.augmentationDots() != 0
                        || n.tupletDivisor() != 1 || n.crossStaffBeam() || n.octaveShift() != 0
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || n.clefBottomDiatonic() != target.clefBottomDiatonic() || ScoreNoteTiming.grace(n)
                        || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || Math.abs(n.pageY() - target.pageY()) * height > .17f * gap
                        || Math.abs(n.positionInMeasure() - target.positionInMeasure()) * span < 1.5f * gap
                        || (n.positionInMeasure() - previous) * span < 1.5f * gap) continue;
                previous = n.positionInMeasure();
                if (++matches == 2) return true;
            }
        }
        var row = new ArrayList<ScoreNoteEvent>();
        for (var n : notes) {
            if (n.measureIndex() != target.measureIndex() || n.staffIndex() != target.staffIndex()) continue;
            if (n.beamCount() != target.beamCount() || n.stemDirection() != target.stemDirection()
                    || n.augmentationDots() != 0 || n.tupletDivisor() != 1 || n.crossStaffBeam()
                    || n.clefBottomDiatonic() != target.clefBottomDiatonic()
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.octaveShift() != 0
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || ScoreNoteTiming.grace(n)) return false;
            row.add(n);
        }
        if (row.size() < 6 || row.size() % 2 != 0) return false;
        row.sort(java.util.Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        for (int i = 1; i < row.size(); i++) {
            float delta = row.get(i).positionInMeasure() - row.get(i - 1).positionInMeasure();
            if (delta * span < 1.25f * gap) return false;
        }
        int half = row.size() / 2;
        float low = Float.POSITIVE_INFINITY, high = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < half; i++) {
            var a = row.get(i);
            var b = row.get(i + half);
            if ((a == target ? corrected : a.staffStep()) != (b == target ? corrected : b.staffStep())) return false;
            float drift = (b.pageY() - a.pageY()) * height;
            low = Math.min(low, drift);
            high = Math.max(high, drift);
        }
        return high - low < .22f * gap;
    }


    private static boolean supports(byte[] gray, int width, int height, float x, float y, float gap, int step) {
        int radius = Math.round(1.7f * gap), cx = Math.round(x), inward = step < 0 ? -1 : 1;
        int levels = (Math.abs(step - 4) - 5) / 2;
        if (cx <= radius || cx + radius >= width || y < gap || y + gap >= height
                || levels < 1 || levels > 3) return false;
        boolean line = step % 2 != 0;
        // A normal space can contain a wide head. Require long bilateral extensions
        // through the head and no independent short rule in the adjacent half-space.
        if (line && ledger(gray, width, height, cx, y, gap, inward, .43f, .82f, 1.55f) != Integer.MIN_VALUE)
            return false;
        float last = 0;
        for (int i = 0; i < levels; i++) {
            float start = i > 0 ? last + .83f : line ? -.26f : .46f;
            float end = i > 0 ? last + 1.42f : line ? .31f : .96f;
            if (!line && i == 0 && ledger(gray, width, height, cx, y, gap, inward, -.25f, .25f, 1.55f) != Integer.MIN_VALUE)
                return false;
            int delta = ledger(gray, width, height, cx, y, gap, inward, start, end,
                    line && i == 0 ? 1.8f : 1.55f);
            if (delta == Integer.MIN_VALUE) return false;
            last = delta / gap;
        }
        return true;
    }

    private static int ledger(byte[] gray, int width, int height, int x, float y, float gap, int inward,
            float start, float end, float minWidth) {
        int radius = Math.round(1.7f * gap), run = 0;
        for (int j = Math.round(start * gap); j <= Math.round(end * gap); j++) {
            int row = Math.round(y) + inward * j;
            if (row < 0 || row >= height) return Integer.MIN_VALUE;
            int at = row * width + x, left = 0, right = 0;
            while (left < radius && (gray[at - left] & 255) < 155) left++;
            while (right < radius && (gray[at + right] & 255) < 155) right++;
            boolean both = left < radius && right < radius && Math.min(left, right) >= .52f * gap
                    && left + right - 1 >= minWidth * gap;
            run = both ? run + 1 : 0;
            if (run >= 2) return j;
        }
        return Integer.MIN_VALUE;
    }
}
