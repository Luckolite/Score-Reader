// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Resolve an unassigned ensemble row from the square, double-spine form of a C clef. */
final class SquareAltoClef {
    private SquareAltoClef() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        int count = staffs.size();
        if (count < 3 || score.measures().isEmpty() || gray == null || gray.length != (long) w * h) return score;
        var notes = score.notes();
        int[] unknown = new int[count];
        for (var note : notes) {
            int index = note.staffIndex();
            if (note.staffCount() != count || index < 0 || index >= count) return score;
            if (note.clefBottomDiatonic() != ScoreNoteEvent.CLEF_UNKNOWN
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED || note.octaveShift() != 0) unknown[index] = -1;
            else if (unknown[index] >= 0) unknown[index]++;
        }
        ArrayList<ScoreNoteEvent> changed = null;
        for (int i = 0; i < count; i++) {
            var staff = staffs.get(i);
            if (unknown[i] < 2 || staff.count() != count || staff.index() != i
                    || !marked(gray, w, h, score.measures().get(0).left() * w, staff.bottom(), staff.gap())) continue;
            if (changed == null) changed = new ArrayList<>(notes);
            for (int j = 0; j < notes.size(); j++) {
                var n = notes.get(j);
                if (n.staffIndex() == i) changed.set(j, n.withClef(ScoreNoteEvent.CLEF_ALTO));
            }
        }
        if (changed == null) return score;
        var owners = new ArrayList<Integer>(notes.size());
        for (int i = 0; i < notes.size(); i++) owners.add(i);
        return score.withNotes(changed, owners).withClockContextSource(score.clockContextSource());
    }

    static boolean marked(byte[] gray, int w, int h, float left, float bottom, float gap) {
        float mid = bottom - 2 * gap;
        if (!(gap >= 10 && gap <= 40 && mid > 2.4f * gap && mid + 2.4f * gap < h)) return false;
        int start = Math.max(Math.round(.16f * gap), Math.round(left - 10 * gap));
        int end = Math.min(w - Math.round(2 * gap), Math.round(left - 1.7f * gap));
        int radius = Math.round(1.4f * gap);
        for (int x = start; x < end; x++) {
            int misses = 0;
            for (int y = Math.round(mid) - radius; y <= Math.round(mid) + radius; y++) {
                if ((gray[y * w + x] & 255) >= 130 && ++misses > radius / 10) break;
            }
            if (misses > radius / 10) continue;
            for (int y = Math.round(mid - .33f * gap); y <= Math.round(mid + .33f * gap); y++)
                if (spines(gray, w, x, y, gap) && bowls(gray, w, x, y, gap)) return true;
        }
        return false;
    }

    private static boolean spines(byte[] g, int w, int x, int y, float gap) {
        int dark = 0, narrow = 0, channel = 0;
        for (int i = -7; i <= 7; i++) {
            if (i % 4 == 0) continue;
            int p = Math.round(y + i * .25f * gap) * w + x;
            if ((g[p - Math.round(.1f * gap)] & 255) < 130) dark++;
            if ((g[p + Math.round(.1f * gap)] & 255) < 130) dark++;
            if ((g[p + Math.round(.34f * gap)] & 255) < 135) channel++;
            if ((g[p + Math.round(.58f * gap)] & 255) < 135) narrow++;
        }
        return dark >= 22 && channel <= 4 && narrow >= 9;
    }

    private static boolean bowls(byte[] g, int w, int x, int y, float gap) {
        for (int sign = -1; sign <= 1; sign += 2) {
            if (!band(g, w, x, y + sign * .4f * gap, gap, true)
                    || !band(g, w, x, y + sign * 1.2f * gap, gap, true)
                    || !band(g, w, x, y + sign * .75f * gap, gap, false)
                    || !band(g, w, x, y + sign * 1.6f * gap, gap, false)) return false;
        }
        return true;
    }

    private static boolean band(byte[] g, int w, int x, float y, float gap, boolean ink) {
        int n = 0;
        for (int i = 7; i <= 12; i++) {
            int value = g[Math.round(y) * w + x + Math.round(.1f * i * gap)] & 255;
            if (ink ? value < 145 : value > 155) n++;
        }
        return n >= 4;
    }
}
