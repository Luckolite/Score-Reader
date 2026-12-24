// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;

/** Repeated opposing beams on a single row of shared triplet noteheads. */
final class OpposedTriplets {
    private OpposedTriplets() {}
    private record Head(int index, int x, int y) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray,
            int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        if (gray == null || gray.length != (long) w * h || score.notes().size() < 6) return score;
        var notes = score.notes();
        int candidates = 0;
        for (var note : notes)
            if (note.tupletDivisor() == 3 && note.beamCount() == 1 && ++candidates == 6) break;
        if (candidates < 6) return score;
        var selected = new BitSet();
        for (int m = 0; m < score.measures().size(); m++) {
            var bar = score.measures().get(m);
            for (var staff : staffs) {
                float gap = staff.gap();
                if (gap < 10 || gap > 32 || staff.bottom() < bar.top()*h || staff.top() > bar.bottom()*h) continue;
                var line = new ArrayList<Head>();
                for (int i = 0; i < notes.size(); i++) {
                    var n = notes.get(i);
                    if (n.measureIndex() != m || n.staffIndex() != staff.index()) continue;
                    if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.staffCount() != staff.count()
                            || n.tupletDivisor() != 3 || n.tupletNormalNotes() != 2
                            || n.beamCount() != 1 || n.augmentationDots() != 0 || n.tiedFromPrevious()
                            || n.boundaryTies() != 0 || n.octaveShift() != 0
                            || n.crossStaffBeam() || n.visualSize() != ScoreNoteEvent.VisualSize.FULL) {
                        line.clear();
                        break;
                    }
                    line.add(new Head(i, Math.round(w*(bar.left()+n.positionInMeasure()*(bar.right()-bar.left()))),
                            Math.round(h*n.pageY())));
                }
                if (line.size() < 6 || line.size()%3 != 0) continue;
                line.sort(Comparator.comparingInt(Head::x));
                int count = 0;
                for (int i = 2; i < line.size(); i += 3) {
                    var a = line.get(i - 2);
                    var b = line.get(i - 1);
                    var c = line.get(i);
                    if (!group(gray, w, h, a, b, c, gap)) {
                        count = 0;
                        continue;
                    }
                    if (++count >= 2) for (int j = i - 5; j <= i; j++) selected.set(line.get(j).index);
                }
            }
        }
        if (selected.isEmpty()) return score;
        var edited = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (int i=0; i<notes.size(); i++) {
            var n = notes.get(i);
            if (selected.get(i)) {
                edited.add(n.withStemDirection(1)); owners.add(n.stemDirection() < 0 ? -1 : i);
                edited.add(n.withStemDirection(-1)); owners.add(n.stemDirection() < 0 ? i : -1);
            } else {
                edited.add(n); owners.add(i);
            }
        }
        return score.withNotes(edited, owners).withClockContextSource(
                score.clockContextSource().afterNoteInsertions(owners));
    }

    // Each triplet needs a downstem on every head. A continuous upper beam can
    // span an interior head without an independently legible upper stem.
    private static boolean group(byte[] gray, int w, int h, Head a, Head b, Head c, float gap) {
        if (b.x - a.x < 1.25f * gap || c.x - b.x < 1.25f * gap || c.x - a.x > 6 * gap
                || a.x < gap || c.x + gap >= w) return false;
        for (int di = -1; di <= 1; di += 2) {
            int left = shaft(gray, w, h, a, di, gap);
            int right = shaft(gray, w, h, c, di, gap);
            if (left < 2.15f * gap || right < 2.15f * gap
                    || di > 0 && shaft(gray, w, h, b, di, gap) < 2.1f * gap) return false;
            int offset = di * Math.round(.55f * gap);
            int x1 = a.x - offset, x2 = c.x - offset;
            int y1 = a.y + di * left, y2 = c.y + di * right;
            boolean beam = false;
            for (int inset = 1; inset <= .85f * gap; inset++) {
                int ink = 0;
                for (int x = x1; x <= x2; x++) {
                    int y = Math.round(y1 + (float) (x - x1) * (y2 - y1) / (x2 - x1)) - di * inset;
                    if (y <= 0 || y >= h - 1) continue;
                    int at = y * w + x;
                    if ((gray[at] & 255) < 175 && (gray[at + w] & 255) < 175
                            && (gray[at - w] & 255) < 175) ink++;
                }
                if (ink > .82f * (x2 - x1)) {
                    beam = true;
                    break;
                }
            }
            if (!beam) return false;
        }
        return true;
    }

    private static int shaft(byte[] gray, int w, int h, Head a, int di, float gap) {
        int length = 0;
        for (int i = Math.round(.4f * gap); i < .78f * gap; i++) {
            int x = a.x - di * i, j = 0;
            for (; j <= 6 * gap; j++) {
                int y = a.y + di * j;
                if (y < 0 || y >= h) break;
                int p = y * w + x;
                if ((gray[p] & 255) >= 180 && (gray[p - 1] & 255) >= 180
                        && (gray[p + 1] & 255) >= 180) break;
            }
            length = Math.max(length, j);
        }
        return length;
    }
}
