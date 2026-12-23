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
                if (supports(gray, width, height, x, y, gap, step)
                        && supports(gray, width, height, x, y, gap * 1.06f, step))
                    groups.computeIfAbsent(step, k -> new ArrayList<>()).add(i);
            }
            for (var entry : groups.entrySet()) {
                var votes = entry.getValue();
                if (votes.size() < 2) continue;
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
