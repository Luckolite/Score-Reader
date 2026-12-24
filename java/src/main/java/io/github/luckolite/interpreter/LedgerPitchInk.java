// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Recover ledger-line pitches when the outer spacing drifts from the staff grid. */
final class LedgerPitchInk {
    private LedgerPitchInk() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs.size() != 2 || gray == null || gray.length != (long) w * h) return score;
        var notes = score.notes();
        ArrayList<ScoreNoteEvent> edited = null;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            int step = n.staffStep();
            int distance = Math.max(-step, step - 8);
            if (distance < 3 || distance > 7) continue;
            int inward = step < 0 ? 1 : -1;
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1
                    || n.stemDirection() != inward || n.tiedFromPrevious() || n.crossStaffBeam()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || ScoreNoteTiming.grace(n))
                continue;
            float gap = staffs.get(n.staffIndex()).gap();
            if (!(gap >= 11 && gap <= 40)) continue;
            var bar = score.measures().get(n.measureIndex());
            int x = Math.round(w * (bar.left() + n.positionInMeasure() * (bar.right() - bar.left())));
            int y = Math.round(h * n.pageY());
            if (!confirmed(gray, w, h, x, y, gap, inward, distance)) continue;
            boolean collision = false;
            for (var other : notes)
                if (other.measureIndex() == n.measureIndex() && other.staffIndex() == n.staffIndex()
                        && other.staffStep() == step + inward
                        && Math.abs(n.positionInMeasure() - other.positionInMeasure()) * (bar.right() - bar.left()) * w < 1.2f * gap)
                    collision = true;
            if (collision) continue;
            if (edited == null) edited = new ArrayList<>(notes);
            edited.set(i, n.withStaffStep(step + inward));
        }
        if (edited == null) return score;
        var owners = new ArrayList<Integer>(notes.size());
        for (int i = 0; i < notes.size(); i++) owners.add(i);
        return score.withNotes(edited, owners).withClockContextSource(score.clockContextSource());
    }

    // A one-step correction changes a line to a space or vice versa. Require
    // every ledger on the staff side and no extra line outside the notehead.
    private static boolean confirmed(byte[] g, int w, int h, int x, int y, float gap, int inward, int distance) {
        boolean onLine = distance % 2 == 1;
        int expected = (distance - 1) / 2;
        // Count the central pixel once when converting full width to a radius.
        int r = (int) (.86f * gap);
        int low = -Math.round(1.14f * gap);
        int high = Math.round((expected + (onLine ? .15f : .35f)) * gap);
        if (x < r || x + r >= w || y - high < 0 || y + high >= h) return false;
        int count = 0, run = 0;
        float previous = 0;
        for (int i = low; i <= high; i++) {
            int at = (y - inward * i) * w + x;
            boolean full = true;
            for (int j = -r; j <= r; j++) {
                if ((g[at + j] & 255) < 170) continue;
                full = false;
                break;
            }
            if (full) {
                if (++run > Math.round(.32f * gap)) return false;
                continue;
            }
            if (run == 0) continue;
            float center = (i - (run + 1) * .5f) / gap;
            if (count == 0) {
                if (onLine ? Math.abs(center) > .22f : center < .36f || center > .83f) return false;
            } else if (center - previous < .72f || center - previous > 1.42f) return false;
            previous = center;
            run = 0;
            count++;
        }
        return run == 0 && count == expected;
    }
}
