// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Distinguish a detached printed sharp from the first beat of a beamed scalar run. */
final class ScaleAccidental {
    private ScaleAccidental() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs.size() != 2 || score.notes().size() < 6 || score.notes().size() > 1024
                || g == null || w < 2L * h || h < 100 || g.length != (long) w * h) return score;
        candidates:
        for (int i = 0; i < score.notes().size(); i++) {
            var alias = score.notes().get(i);
            int m = alias.measureIndex(), hand = alias.staffIndex();
            if (m < 1 || m >= score.measures().size() || hand < 0 || hand >= staffs.size()
                    || alias.staffCount() != 2 || alias.stemDirection() != 0 || alias.positionInMeasure() > .16f
                    || alias.beamCount() != 0 || alias.unbeamedDurationBeats() != 1 || alias.articulations() != 0 || !plain(alias)) continue;
            int first = -1, direction = 0, step = 0, count = 0, delta = 0;
            for (int j = 0; j < score.notes().size(); j++) {
                var n = score.notes().get(j);
                if (j == i || n.measureIndex() != m || n.staffIndex() != hand) continue;
                if (n.positionInMeasure() <= alias.positionInMeasure()) continue candidates;
                if (n.beamCount() == 0) {
                    if (n.stemDirection() == 0) continue candidates;
                    continue;
                }
                if (!plain(n) || n.beamCount() != 1) continue candidates;
                if (n.stemDirection() != 0) {
                    if (direction != 0 && direction != n.stemDirection()) continue candidates;
                    direction = n.stemDirection();
                }
                if (count == 0) first = j;
                else {
                    if (count == 1) delta = n.staffStep() - step;
                    if (Math.abs(delta) != 1 || n.staffStep() != step + delta) continue candidates;
                }
                count++;
                step = n.staffStep();
            }
            if (count < 4 || direction == 0) continue;
            var n = score.notes().get(first);
            if (Math.abs(n.staffStep() - alias.staffStep()) > 1) continue;
            var b = score.measures().get(m);
            var staff = staffs.get(hand);
            float gap = staff.gap(), span = (b.right() - b.left()) * w;
            float dist = (n.positionInMeasure() - alias.positionInMeasure()) * span / gap;
            if (gap < 12 || gap > 32 || dist < 1.05f || dist > 2.3f) continue;
            int x = Math.round(b.left() * w + alias.positionInMeasure() * span);
            int y = Math.round(staff.bottom() - n.staffStep() * gap / 2);
            if (!sharp(g, w, h, x, y, gap) || score.clockContextSource().ownsNote(i)) continue;
            var kept = new ArrayList<ScoreNoteEvent>();
            var owners = new ArrayList<Integer>();
            for (int j = 0; j < score.notes().size(); j++) if (j != i) {
                var head = score.notes().get(j);
                if (j == first) head = head.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_SHARP);
                if (head.measureIndex() == m && head.staffIndex() == hand && head.beamCount() == 1)
                    head = head.withStemDirection(direction);
                kept.add(head);
                owners.add(j);
            }
            var removed = new java.util.BitSet();
            removed.set(i);
            return score.withNotes(kept, owners)
                    .withClockContextSource(score.clockContextSource().withoutUnownedNotes(removed));
        }
        return score;
    }

    private static boolean plain(ScoreNoteEvent n) {
        return n.staffCount() == 2 && n.augmentationDots() == 0 && !n.tiedFromPrevious() && n.boundaryTies() == 0
                && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.tupletDivisor() == 1 && !n.crossStaffBeam()
                && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
    }

    static boolean sharp(byte[] g, int w, int h, int x, int y, float gap) {
        if (x < 2 * gap || y < 2 * gap || x + 2 * gap >= w || y + 2 * gap >= h) return false;
        int upper = 0, lower = 0, fork = 0;
        for (int i = -14; i <= 9; i++) {
            int offset = Math.round(y + i * gap / 10) * w + x;
            int ink = 0, runs = 0;
            boolean previous = false;
            for (int j = -8; j <= 8; j++) {
                boolean black = (g[offset + Math.round(j * gap / 10)] & 255) < 155;
                if (black) {
                    ink++;
                    if (!previous) runs++;
                }
                previous = black;
            }
            if (i <= -8 && runs == 2 && ink >= 3 && ink <= 7) fork++;
            if (ink >= 7 && ink <= 12 && runs == 1) {
                if (i <= -3) upper++;
                if (i >= 1) lower++;
            }
        }
        return upper >= 2 && lower >= 2 && fork >= 2;
    }
}
