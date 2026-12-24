// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Resolve detached sharp signs in dense chromatic chord stacks. */
final class CrowdedSharp {
    private CrowdedSharp() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] g, int w, int h) {
        if (w < 2L * h || h < 100 || g == null || g.length != (long) w * h || score.notes().size() > 1024)
            return score;
        var notes = score.notes();
        boolean sharp = false;
        for (var n : notes) if (n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_SHARP) {
            sharp = true;
            break;
        }
        if (!sharp) return score;
        ArrayList<ScoreNoteEvent> changed = null;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam()
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.tiedFromPrevious()
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || ScoreNoteTiming.grace(n)) continue;
            var bar = score.measures().get(n.measureIndex());
            float span = (bar.right() - bar.left()) * w;
            int accidentals = 0;
            boolean adjacent = false, hasSharp = false;
            var gaps = new ArrayList<Float>();
            for (var other : notes) {
                if (other == n || other.measureIndex() != n.measureIndex() || other.staffIndex() != n.staffIndex())
                    continue;
                if (other.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) accidentals++;
                if (other.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_SHARP) hasSharp = true;
                if (Math.abs(other.positionInMeasure() - n.positionInMeasure()) * span >= 6) continue;
                if (other.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) adjacent = true;
                int steps = n.staffStep() - other.staffStep();
                if (Math.abs(steps) >= 2) gaps.add((other.pageY() - n.pageY()) * h * 2 / steps);
            }
            if (gaps.isEmpty() || !hasSharp || (!adjacent && accidentals < 3)) continue;
            gaps.sort(Float::compare);
            int gap = Math.round((gaps.get(gaps.size()/2) + gaps.get((gaps.size()-1)/2)) * .5f);
            if (gap < 10 || gap > 30) continue;
            int x = Math.round(bar.left() * w + n.positionInMeasure() * span), y = Math.round(n.pageY() * h);
            if (!printed(g, w, h, x, y, gap)) continue;
            if (changed == null) changed = new ArrayList<>(notes);
            changed.set(i, n.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_SHARP));
        }
        return changed == null ? score : score.withNotes(changed, java.util.stream.IntStream.range(
                0, notes.size()).boxed().toList()).withClockContextSource(score.clockContextSource());
    }

    static boolean printed(byte[] g, int w, int h, int x, int y, int gap) {
        if (x < 3.3f*gap || x >= w || y < 2*gap || y + 2*gap >= h) return false;
        for (int left = Math.round(x - 2.9f*gap); left < Math.round(x - 1.18f*gap); left++) {
            for (int delta = Math.round(.42f*gap); delta <= Math.round(.7f*gap); delta++) {
                int right = left + delta;
                if (right > x - .62f*gap) continue;
                for (int dy = -3; dy <= 3; dy++) {
                    int cy = y + dy;
                    // A natural has one short and one long tip on each end.
                    if (vertical(g, w, left, cy, gap, 8, 12) < 5 || vertical(g, w, right, cy, gap, -12, -8) < 5)
                        continue;
                    int a = vertical(g, w, left, cy, gap, -10, 4), b = vertical(g, w, right, cy, gap, -4, 10);
                    if (a < 13 || b < 13) continue;
                    int fill = vertical(g, w, (left + right) / 2, cy, gap, -2, 2);
                    if (fill > 3 || a + b - fill - Math.abs(dy)*.5f - Math.abs(delta - .55f*gap)*.5f < 27)
                        continue;
                    // Both sharp strokes protrude to the left of the upright.
                    int spur = left - Math.round(.17f * gap);
                    if (vertical(g, w, spur, cy, gap, -6, -2) < 2
                            || vertical(g, w, spur, cy, gap, 5, 8) < 2) continue;
                    if (crossbar(g, w, left, right, cy, gap, -7) && crossbar(g, w, left, right, cy, gap, 3))
                        return true;
                }
            }
        }
        return false;
    }

    private static int vertical(byte[] g, int w, int x, int y, int gap, int start, int end) {
        int count = 0;
        for (int i = start; i <= end; i++) if ((g[Math.round(y + .1f*gap*i)*w+x] & 255) < 155) count++;
        return count;
    }

    private static boolean crossbar(byte[] g, int w, int left, int right, int y, int gap, int start) {
        for (int i = start; i <= start + 4; i++) {
            int offset = Math.round(y + .1f*gap*i)*w, count = 0;
            for (int x = left+1; x < right; x++) if ((g[offset+x] & 255) < 155) count++;
            if (count >= right - left - 2) return true;
        }
        return false;
    }
}
