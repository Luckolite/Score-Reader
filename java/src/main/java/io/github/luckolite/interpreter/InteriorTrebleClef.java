// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Validate a printed treble clef above the bass in a three-staff system. */
final class InteriorTrebleClef {
    private InteriorTrebleClef() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] labels, byte[] gray, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs.size() != 3 || score.measures().isEmpty() || gray == null || labels == null
                || gray.length != (long) w * h || labels.length != gray.length) return score;
        var staff = staffs.get(1);
        float gap = staff.gap();
        if (staff.index() != 1 || staff.count() != 3 || !(gap >= 8 && gap <= 40)) return score;
        int middle = 0;
        for (var n : score.notes()) {
            if (n.staffCount() != 3) return score;
            if (n.staffIndex() != 1) continue;
            if (n.clefBottomDiatonic() != ScoreNoteEvent.CLEF_UNKNOWN
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.octaveShift() != 0) return score;
            middle++;
        }
        if (middle < 2) return score;
        float left = score.measures().get(0).left() * w;
        int start = Math.max(0, Math.round(left - 4 * gap));
        int end = Math.min(w, start + Math.round(4 * gap));
        if (!treble(labels, gray, w, h, start, end, staff.top(), gap)) return score;
        var changed = new ArrayList<>(score.notes());
        var owners = new ArrayList<Integer>(changed.size());
        for (int i = 0; i < changed.size(); i++) {
            var n = changed.get(i);
            if (n.staffIndex() == 1) changed.set(i, n.withClef(ScoreNoteEvent.CLEF_TREBLE));
            owners.add(i);
        }
        return score.withNotes(changed, owners).withClockContextSource(score.clockContextSource());
    }

    // Follow the long upper loop into the lower, left-sweeping bowl and tail.
    // Retain only foreground also identified as clef or key ink.
    private static boolean treble(byte[] labels, byte[] gray, int w, int h,
            int start, int end, float top, float gap) {
        if (start >= end || top < 2 * gap || top + 5 * gap >= h) return false;
        var center = new float[7];
        for (int band = 0; band < 7; band++) {
            int from = Math.round(top + (band - 2) * gap), to = Math.round(top + (band - 1) * gap);
            int count = 0, sum = 0;
            for (int y = from; y < to; y++)
                for (int x = start; x < end; x++) {
                    int i = y * w + x;
                    if (labels[i] != OmrMeasurePostProcessor.CLEF_OR_KEY || (gray[i] & 255) >= 180) continue;
                    count++;
                    sum += x - start;
                }
            if (count < (band == 1 ? .05f : .12f) * gap * gap || count > 2.2f * gap * gap) return false;
            center[band] = sum / (gap * count);
        }
        return center[0] > center[3] + .4f && center[1] > center[3] + .35f
                && center[5] > center[3] && center[6] < center[0];
    }
}
