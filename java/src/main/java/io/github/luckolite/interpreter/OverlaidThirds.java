// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Recover a merged third by comparing ink relative to an opposing half-note stem. */
final class OverlaidThirds {
    private OverlaidThirds() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (score.measures().size() < 2 || score.notes().size() > 1024 || staffs.size() != 2
                || g == null || w < 2L * h || h < 100 || g.length != (long) w * h) return score;
        for (var anchor : score.notes()) {
            if (!simple(anchor) || anchor.unbeamedDurationBeats() != 2 || anchor.stemDirection() == 0) continue;
            float gap = staffs.get(anchor.staffIndex()).gap();
            if (!(gap >= 12 && gap <= 32)) continue;
            var ids = cluster(score, anchor, gap, w);
            if (ids.size() != 1) continue;
            int owner = ids.get(0), sign = -anchor.stemDirection();
            var middle = score.notes().get(owner);
            if (middle.staffStep() != anchor.staffStep() + sign * 3 || middle.boundaryTies() != 0
                    || middle.articulations() != 0 || middle.leadingRestBeats() != 0
                    || middle.followingRestBeats() != 0) continue;
            for (var ref : score.notes()) {
                if (ref.staffIndex() != anchor.staffIndex() || ref.staffStep() != anchor.staffStep()
                        || Math.abs(ref.measureIndex() - anchor.measureIndex()) != 1
                        || ref.unbeamedDurationBeats() != 2 || ref.augmentationDots() != anchor.augmentationDots()
                        || ref.stemDirection() != anchor.stemDirection() || !simple(ref)
                        || ref.clefBottomDiatonic() != anchor.clefBottomDiatonic()) continue;
                var other = cluster(score, ref, gap, w);
                if (other.size() != 2) continue;
                int a = score.notes().get(other.get(0)).staffStep(), b = score.notes().get(other.get(1)).staffStep();
                if (Math.abs(a - b) != 2 || a + b != 2 * middle.staffStep()) continue;
                int y = Math.round(anchor.pageY() * h);
                if (Math.abs(middle.pageY() * h - (y - sign * 1.5f * gap)) > .3f * gap
                        || !sameInk(g, w, h, x(score, middle, w), y,
                        x(score, score.notes().get(other.get(0)), w), Math.round(ref.pageY() * h), gap, sign)) continue;
                var notes = new ArrayList<ScoreNoteEvent>();
                var owners = new ArrayList<Integer>();
                for (int i = 0; i < score.notes().size(); i++) {
                    if (i != owner) {
                        notes.add(score.notes().get(i));
                        owners.add(i);
                        continue;
                    }
                    for (int step : new int[]{a, b}) {
                        float py = (y - (step - anchor.staffStep()) * gap / 2) / h;
                        notes.add(new ScoreNoteEvent(anchor.measureIndex(), middle.positionInMeasure(), step,
                                anchor.staffIndex(), 2, py, false, middle.augmentationDots(), 0,
                                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(sign)
                                .withClef(anchor.clefBottomDiatonic()));
                        owners.add(step == a ? i : -1);
                    }
                }
                return score.withNotes(notes, owners).withClockContextSource(
                        score.clockContextSource().afterNoteInsertions(owners));
            }
        }
        return score;
    }

    private static int x(ScorePageInterpretation score, ScoreNoteEvent n, int w) {
        var b = score.measures().get(n.measureIndex());
        return Math.round((b.left() + (b.right() - b.left()) * n.positionInMeasure()) * w);
    }

    private static boolean simple(ScoreNoteEvent n) {
        return n.staffCount() == 2 && n.beamCount() == 0 && n.augmentationDots() <= 1 && n.octaveShift() == 0
                && !n.tiedFromPrevious() && n.kind() == ScoreNoteEvent.Kind.PITCHED && !ScoreNoteTiming.grace(n)
                && n.tupletDivisor() == 1 && !n.crossStaffBeam() && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
    }

    private static List<Integer> cluster(ScorePageInterpretation score, ScoreNoteEvent anchor, float gap, int w) {
        var ids = new ArrayList<Integer>();
        int center = x(score, anchor, w);
        for (int i = 0; i < score.notes().size(); i++) {
            var n = score.notes().get(i);
            if (n == anchor || n.measureIndex() != anchor.measureIndex() || n.staffIndex() != anchor.staffIndex()
                    || Math.abs(x(score, n, w) - center) > .75f * gap) continue;
            if (!simple(n) || n.stemDirection() != -anchor.stemDirection() || n.unbeamedDurationBeats() != 1
                    || n.augmentationDots() != anchor.augmentationDots()
                    || n.clefBottomDiatonic() != anchor.clefBottomDiatonic()) return List.of();
            ids.add(i);
        }
        return ids;
    }

    private static boolean sameInk(byte[] g, int w, int h, int x, int y, int rx, int ry, float gap, int sign) {
        if (Math.min(x, rx) < gap || Math.max(x, rx) + gap >= w || Math.min(y, ry) < 3 * gap
                || Math.max(y, ry) + 3 * gap >= h) return false;
        for (int center : new int[]{10, 20}) {
            int shared = 0, mismatch = 0, clear = 0;
            for (int i = -3; i <= 3; i++) for (int j = -8; j <= 8; j++) {
                int offset = Math.round(j * gap / 10) - sign * Math.round((center + i) * gap / 10) * w;
                boolean a = (g[y*w+x+offset] & 255) < 155;
                boolean b = (g[ry*w+rx+offset] & 255) < 155;
                if (a != b) mismatch++;
                if (a && b && Math.abs(j) <= 4) shared++;
                if (!a && !b && Math.abs(j) >= 7) clear++;
            }
            if (shared < 51 || mismatch > 24 || clear < 13) return false;
        }
        return true;
    }
}
