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
        if (staffs.size() < 2 || gray == null || gray.length != (long) w * h) return score;
        var notes = score.notes();
        ArrayList<ScoreNoteEvent> edited = null;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            int step = n.staffStep();
            int distance = Math.max(-step, step - 8);
            if (distance < 1 || distance == 2 || distance > 7) continue;
            int inward = step < 0 ? 1 : -1;
            if (n.staffCount() != staffs.size() || n.staffIndex() < 0 || n.staffIndex() >= staffs.size()
                    || staffs.get(n.staffIndex()).index() != n.staffIndex()
                    || n.stemDirection() != inward || n.tiedFromPrevious() || n.crossStaffBeam()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || ScoreNoteTiming.grace(n))
                continue;
            float gap = staffs.get(n.staffIndex()).gap();
            if (!(gap >= 11 && gap <= 40)) continue;
            var bar = score.measures().get(n.measureIndex());
            int x = Math.round(w * (bar.left() + n.positionInMeasure() * (bar.right() - bar.left())));
            int y = Math.round(h * n.pageY());
            int target;
            if (distance >= 3 && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && confirmed(gray, w, h, x, y, gap, inward, distance, false)) target = step + inward;
            else if (distance % 2 == 1 && confirmed(gray, w, h, x, y, gap, inward, distance, true))
                target = step - inward;
            else continue;
            boolean collision = false;
            for (var other : notes)
                if (other.measureIndex() == n.measureIndex() && other.staffIndex() == n.staffIndex()
                        && other.staffStep() == target
                        && Math.abs(n.positionInMeasure() - other.positionInMeasure()) * (bar.right() - bar.left()) * w < 1.2f * gap)
                    collision = true;
            if (collision) continue;
            if (edited == null) edited = new ArrayList<>(notes);
            edited.set(i, n.withStaffStep(target));
        }
        if (edited == null) return score;
        var owners = new ArrayList<Integer>(notes.size());
        for (int i = 0; i < notes.size(); i++) owners.add(i);
        return score.withNotes(edited, owners).withClockContextSource(score.clockContextSource());
    }

    // A one-step correction changes a line to a space or vice versa. Require
    // every ledger on the staff side. An outward shift also needs a full
    // staff line beyond the short ledgers to establish the outer pitch.
    private static boolean confirmed(byte[] g, int w, int h, int x, int y, float gap,
            int inward, int distance, boolean outward) {
        boolean onLine = distance % 2 == 1;
        int expected = (distance - 1) / 2 + (outward ? 2 : 0);
        // Count the central pixel once when converting full width to a radius.
        int r = (int) (.86f * gap);
        int low = -Math.round((outward ? .35f : 1.14f) * gap);
        int high = Math.round((outward ? expected - .65f : expected + (onLine ? .15f : .35f)) * gap);
        int span = Math.round(2.5f * gap);
        if (outward && (x < span || x + span >= w)) return false;
        if (x < r || x + r >= w || y - high < 0 || y + high >= h) return false;
        int count = 0, run = 0, maxRun = Math.round(.32f * gap);
        boolean faintStart = false, faintEnd = false;
        float previous = 0;
        for (int i = low; i <= high; i++) {
            int at = (y - inward * i) * w + x;
            int lightest = 0;
            for (int j = -r; j <= r; j++) {
                lightest = Math.max(lightest, g[at + j] & 255);
                if (lightest >= 170) break;
            }
            if (lightest < 170) {
                if (run == 0) faintStart = lightest >= 150;
                faintEnd = lightest >= 150;
                if (++run > maxRun + 1) return false;
                continue;
            }
            if (run == 0) continue;
            float center = (i - (run + 1) * .5f) / gap;
            // An antialiased fringe can extend just one edge of a printed rule.
            if (run > maxRun) {
                if (faintStart == faintEnd) return false;
                center += (faintStart ? .5f : -.5f) / gap;
            }
            if (count == 0) {
                if (onLine ? Math.abs(center) > .22f : center < .36f || center > .83f) return false;
            } else if (center - previous < .72f || center - previous > 1.42f) return false;
            if (outward) {
                int mid = (y - inward * Math.round(center * gap)) * w + x;
                int ink = 0;
                for (int j = -span; j <= span; j++) if ((g[mid + j] & 255) < 170) ink++;
                if (count == expected - 1 ? ink < .88f * (2 * span + 1) : ink > .65f * (2 * span + 1))
                    return false;
            }
            previous = center;
            run = 0;
            count++;
        }
        return run == 0 && count == expected;
    }
}
