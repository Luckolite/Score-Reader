// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** A half note cut by a staff line has a white counter on either side of that line. */
final class HollowStaffPitch {
    private HollowStaffPitch() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs.size() != 2 || gray == null || gray.length != (long) w * h) return score;
        var notes = score.notes();
        ArrayList<ScoreNoteEvent> changed = null;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            int step = n.staffStep(), stem = n.stemDirection();
            boolean spaceNote = step % 2 == 0;
            if (step < -6 || step > 14 || (!spaceNote && (step < 1 || step > 7)) || stem == 0 || n.beamCount() != 0
                    || n.unbeamedDurationBeats() != 2 || n.staffCount() != 2
                    || n.staffIndex() < 0 || n.staffIndex() > 1 || n.tiedFromPrevious() || n.crossStaffBeam()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.tupletDivisor() != 1 || ScoreNoteTiming.grace(n)) continue;
            var staff = staffs.get(n.staffIndex());
            float gap = staff.gap();
            if (!(gap >= 11 && gap <= 40) || staff.index() != n.staffIndex()) continue;
            var bar = score.measures().get(n.measureIndex());
            float span = w * (bar.right() - bar.left());
            int x = Math.round(bar.left() * w + n.positionInMeasure() * span);
            int y = Math.round(n.pageY() * h);
            int target = step - stem;
            if (!crossed(gray, w, h, x, y, gap, stem, staff.bottom() - .5f * gap * (spaceNote ? step : target), spaceNote)) continue;
            boolean shared = false;
            for (var other : notes)
                if (other.staffIndex() == n.staffIndex() && other.measureIndex() == n.measureIndex()
                        && other.staffStep() == target
                        && Math.abs(other.positionInMeasure() - n.positionInMeasure()) * span < 1.2f * gap)
                    shared = true;
            if (shared) continue;
            if (changed == null) changed = new ArrayList<>(notes);
            changed.set(i, n.withStaffStep(target));
        }
        if (changed == null) return score;
        var owners = new ArrayList<Integer>(notes.size());
        for (int i = 0; i < notes.size(); i++) owners.add(i);
        return score.withNotes(changed, owners).withClockContextSource(score.clockContextSource());
    }

    private static boolean crossed(byte[] g, int w, int h, int x, int y, float gap, int stem, float line, boolean spaceNote) {
        int radius = Math.round((spaceNote ? .77f : 1.4f) * gap);
        if (x < radius || x + radius >= w || line < gap || line + gap >= h) return false;
        int top = -1, bottom = -1;
        for (int row = Math.round(line - .2f * gap); row <= Math.round(line + .2f * gap); row++) {
            int ink = 0;
            for (int j = -radius; j <= radius; j++)
                if ((g[row * w + x + j] & 255) < 175) ink++;
            if (ink <= (spaceNote ? .95f : .82f) * (2 * radius + 1)) continue;
            if (top == -1) top = row;
            else if (bottom != row - 1) return false;
            bottom = row;
        }
        if (top == -1 || bottom - top + 1 > .3f * gap) return false;
        // A space note can touch the line on its stem side. In that case
        // the entire counter must be clear half a space beyond the line.
        int center = Math.round((top + bottom + (spaceNote ? stem * gap : 0)) * .5f);
        if (spaceNote && (center < gap || center + gap >= h
                || density(g, w, x, center, gap, 0, 0) > .1f)) return false;
        float offset = (center - y) * stem / gap;
        if (offset < .08f || offset > .4f) return false;
        return counter(g, w, x, center, gap);
    }

    static boolean counter(byte[] g, int w, int x, int center, float gap) {
        // The open diagonal slopes upward to the right. The opposite diagonal
        // and the far edges must both be ink, excluding a stem or a broken rim.
        float rim = 0;
        for (int d = -1; d <= 1; d += 2) {
            float edge = density(g, w, x, center, gap, d * .1f, -d * .47f);
            if (edge < .25f || density(g, w, x, center, gap, d * .2f, -d * .21f) >= .5f
                    || density(g, w, x, center, gap, -d * .31f, -d * .22f) < .6f) return false;
            rim += edge;
        }
        return rim >= 1.05f;
    }

    private static float density(byte[] g, int w, int x, int y, float gap, float dx, float dy) {
        x += Math.round(dx * gap);
        y += Math.round(dy * gap);
        int r = Math.round(.08f * gap), ink = 0;
        for (int i = y - r; i <= y + r; i++)
            for (int j = x - r; j <= x + r; j++)
                if ((g[i * w + j] & 255) < 170) ink++;
        return (float) ink / ((2 * r + 1) * (2 * r + 1));
    }
}
