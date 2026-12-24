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
                    || n.tiedFromPrevious() || n.crossStaffBeam()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || ScoreNoteTiming.grace(n))
                continue;
            float gap = staffs.get(n.staffIndex()).gap();
            if (!(gap >= 11 && gap <= 40)) continue;
            var bar = score.measures().get(n.measureIndex());
            int x = Math.round(w * (bar.left() + n.positionInMeasure() * (bar.right() - bar.left())));
            int y = Math.round(h * n.pageY());
            int target;
            int depth = step <= -4 && distance <= 6 && n.staffCount() == 2 ? lowerDepth(gray, w, h, x, y, gap, distance) : 0;
            if (depth > 0) target = -depth;
            else if (n.stemDirection() != inward || distance > 7) continue;
            else if (distance >= 3 && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && (confirmed(gray, w, h, x, y, gap, inward, distance, false)
                    || (distance == 4 && n.beamCount() > 0 && staffs.size() >= 3
                    && shortLedger(gray, w, h, x, y, gap, inward)))) target = step + inward;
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
    // Count short printed rules up to the first full staff rule. Wider spacing
    // between ledger lines can make a regular staff grid read a step too low.
    static int lowerDepth(byte[] g, int w, int h, int x, int y, float gap, int distance) {
        int max = Math.round((distance * .5f + .4f) * gap);
        int wing = Math.round(2.25f * gap);
        if (distance < 4 || distance > 6 || gap < 11 || gap > 30
                || y < max + 4.4f * gap || y + gap >= h || x < wing || x + wing >= w) return 0;
        int near = Math.round(.58f * gap), full = Math.round(1.6f * gap);
        int rows = 0, lines = 0;
        float first = -1, last = -1;
        boolean wide = false;
        for (int dy = -Math.round(.38f * gap); dy <= max; dy++) {
            int at = (y - dy) * w + x;
            int a = 0, b = 0;
            while (a < full && (g[at - a - 1] & 255) < 170) a++;
            while (b < full && (g[at + b + 1] & 255) < 170) b++;
            boolean rule = false;
            if (Math.max(a, b) == full) {
                int across = 0;
                for (int dx = -wing; dx <= wing; dx++) if ((g[at + dx] & 255) < 170) across++;
                rule = across > .90f * (2 * wing + 1);
            }
            if (rule || Math.min(a, b) >= near && a + b >= 1.63f * gap && (g[at] & 255) < 170) {
                if (++rows > .48f * gap) return 0;
                if (rule) wide = true;
                continue;
            }
            if (rows == 0) continue;
            if (rows == 1) { rows = 0; wide = false; continue; }
            float offset = (dy - (rows + 1) * .5f) / gap;
            if (lines > 0 && (offset - last < .84f || offset - last > 1.64f)) return 0;
            if (wide) {
                if (lines == 0 || offset - last < 1.03f || offset < 1.82f) return 0;
                int depth = lines * 2 + (first > .44f ? 1 : 0);
                if (depth >= distance || depth < distance - 2 || depth < 3) return 0;
                int center = y - Math.round(offset * gap), band = Math.round(.2f * gap);
                for (int line = 1; line <= 4; line++) {
                    int expected = center - Math.round(line * gap);
                    int hits = 0;
                    for (int dx = -wing; dx <= wing; dx++) {
                        for (int dy2 = -band; dy2 <= band; dy2++) {
                            if ((g[(expected + dy2) * w + x + dx] & 255) >= 170) continue;
                            hits++;
                            break;
                        }
                    }
                    if (hits < .86f * (2 * wing + 1)) return 0;
                }
                return depth;
            }
            if (lines == 0) {
                if (offset < -.18f || offset > 1.02f || offset > .19f && offset < .48f) return 0;
                first = offset;
            }
            lines++;
            last = offset;
            rows = 0;
        }
        return 0;
    }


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
        if (count != expected) return false;
        if (run == 0) return true;

        // The search can end in the first staff rule. Distinguish it from a
        // second ledger by comparing its wings with the rule through the head.
        if (outward || distance != 3 || run > maxRun || x < span || x + span >= w) return false;
        int line = Math.round(previous * gap);
        int edge = high - run + 1;
        if (edge - line < .85f * gap || edge - line > 1.25f * gap) return false;
        int head = (y - inward * line) * w + x;
        int staff = (y - inward * high) * w + x;
        int shortInk = 0, longInk = 0;
        for (int j = -span; j <= span; j++) {
            if ((g[head + j] & 255) < 170) shortInk++;
            if ((g[staff + j] & 255) < 170) longInk++;
        }
        return shortInk <= .65f * (2 * span + 1) && longInk >= .88f * (2 * span + 1);
    }

    // A reduced-width first ledger can end just beyond the head. Its center
    // must lie between the head and a full rule one space farther inward.
    static boolean shortLedger(byte[] g, int w, int h, int x, int y, float gap, int inward) {
        int span = Math.round(2 * gap);
        if (x < span || x + span >= w || y < span || y + span >= h) return false;
        int radius = Math.round(.73f * gap), first = 0, last = 0;
        for (int i = -Math.round(.65f * gap); i <= Math.round(gap); i++) {
            int p = (y - inward * i) * w + x;
            int j = -radius;
            while (j <= radius && (g[p + j] & 255) < 170) j++;
            if (j <= radius) continue;
            if (i < .35f * gap || (last > 0 && last != i - 1)) return false;
            if (first == 0) first = i;
            last = i;
        }
        if (last <= first || last - first + 1 > .3f * gap) return false;
        int center = Math.round((first + last) * .5f);
        if (center > .88f * gap) return false;
        int p = (y - inward * center) * w + x;
        int edge = Math.round(1.18f * gap);
        if ((g[p - edge] & 255) < 170 || (g[p + edge] & 255) < 170) return false;
        for (int i = center + Math.round(.88f * gap); i <= Math.min(span, center + Math.round(1.1f * gap)); i++) {
            int at = (y - inward * i) * w + x, dark = 0;
            for (int j = -span; j <= span; j++) if ((g[at + j] & 255) < 170) dark++;
            if (dark >= span * 1.8f) return true;
        }
        return false;
    }

}
