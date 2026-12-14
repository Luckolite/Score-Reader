// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;

/** Faint slurs under a beamed run or below a ledger-line bass phrase. */
final class LowerPianoSlurs {
    private LowerPianoSlurs() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] raw, byte[] gray,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        var source = score.slurSource();
        if (width <= 0 || height <= 0 || raw == null || gray == null || raw == gray
                || raw.length != (long) width * height || gray.length != raw.length
                || !source.hasOriginalOwners() || source.noteOrigins().size() != score.notes().size()) return score;
        var notes = score.notes();
        var groups = new LinkedHashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() < 0 || n.measureIndex() >= score.measures().size()
                    || n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam()
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || (n.articulations() & NoteOrnament.GRACE) != 0) continue;
            if (n.staffIndex() == 0 && (n.beamCount() != 2 || n.stemDirection() != -1)) continue;
            groups.computeIfAbsent(2 * n.measureIndex() + n.staffIndex(), k -> new ArrayList<>()).add(i);
        }
        if (groups.isEmpty()) return score;
        var pending = new ArrayList<>(source.candidates());
        var starts = new HashSet<ScoreSlurPages.Anchor>();
        var ends = new HashSet<ScoreSlurPages.Anchor>();
        for (var arcs : List.of(source.spans(), source.candidates()))
            for (var arc : arcs) {
                starts.add(arc.start());
                ends.add(arc.end());
            }
        for (var row : groups.values()) {
            boolean bass = notes.get(row.get(0)).staffIndex() == 1;
            if (bass ? row.size() != 4 : row.size() != 8 && row.size() != 12) continue;
            row.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var a = notes.get(row.get(0));
            var b = notes.get(row.get(row.size() - 1));
            var start = source.noteOrigins().get(row.get(0)).orElse(null);
            var end = source.noteOrigins().get(row.get(row.size() - 1)).orElse(null);
            if (start == null || end == null || start.pageIndex() != end.pageIndex()
                    || start.noteIndex() >= end.noteIndex()
                    || starts.contains(start) || ends.contains(end)) continue;
            var bar = score.measures().get(a.measureIndex());
            float span = (bar.right() - bar.left()) * width;
            float left = bar.left() * width + span * a.positionInMeasure();
            float right = bar.left() * width + span * b.positionInMeasure();
            float gap = 0;
            for (var staff : staffs)
                if (staff.index() == a.staffIndex() && staff.count() == 2 && staff.gap() >= 10 && staff.gap() <= 32
                        && Math.abs(a.pageY() * height + .5f * a.staffStep() * staff.gap()
                                - staff.bottom()) < staff.gap() * 1.5f) {
                    gap = staff.gap();
                    break;
                }
            if (gap == 0 || right - left < 8 * gap || right - left > 21 * gap) continue;
            boolean regular = true;
            float prev = -1;
            for (int owner : row) {
                var n = notes.get(owner);
                float space = (n.positionInMeasure() - prev) * span;
                if (n.tupletDivisor() != 1 || n.augmentationDots() != 0
                        || bass && (n.beamCount() != 0 || n.stemDirection() != 1 || n.staffStep() > 0
                                || n.unbeamedDurationBeats() != 1)
                        || prev >= 0 && (space < gap || space > (bass ? 6 : 3.6f) * gap)) regular = false;
                prev = n.positionInMeasure();
            }
            if (!regular) continue;
            var arc = trace(raw, gray, width, height, gap, left, right, a.pageY() * height,
                    b.pageY() * height, bass, start.pageIndex());
            if (arc != null) pending.add(new ScoreSlurPages.Span(
                    "printed-lower-phrase:" + start.pageIndex() + ":" + start.noteIndex(), start, end,
                    ScoreSlurSpan.Placement.BELOW, ScoreSlurSpan.LineType.SOLID, List.of(arc)));
        }
        return pending.size() == source.candidates().size() ? score
                : score.withSlurSource(new ScoreSlurSource(source.spans(), source.noteOrigins(), pending))
                        .withClockContextSource(score.clockContextSource());
    }

    private static ScoreSlurSpan.ArcEvidence trace(byte[] raw, byte[] gray, int w, int h, float g,
            float ax, float bx, float ay, float by, boolean bass, int page) {
        int center = Math.round((ax + bx) / 2), flank = Math.round(g * .31f);
        float baseline = (ay + by) * .5f;
        int top = Math.round(baseline + (bass ? 1.35f : 4.2f) * g);
        int bottom = Math.round(baseline + (bass ? 3.9f : 7.4f) * g);
        if (!(ax >= 0 && bx < w && top > flank && bottom < h - flank)) return null;
        int[] y = new int[33];
        // Track one narrow ridge from its crown toward both attacks, without jumping gaps.
        int radius = Math.round((bx - ax) * .027f);
        for (int row = top; row <= bottom; row++) {
            if (!ridge(raw, gray, row * w + center, w * flank)) continue;
            y[16] = row;
            boolean continuous = true;
            for (int dir = -1; dir <= 1; dir += 2) {
                for (int i = 16 + dir; i >= 2 && i <= 30; i += dir) {
                    int x = Math.round(ax + (bx - ax) * i / 32);
                    int previous = y[i - dir];
                    int prediction = previous + (i == 16 + dir ? 0 : previous - y[i - 2 * dir]);
                    int best = -1, error = Integer.MAX_VALUE;
                    for (int r = Math.max(flank, previous - radius); r <= Math.min(h - flank - 1, previous + radius); r++) {
                        int p = r * w + x;
                        if (!ridge(raw, gray, p, w * flank)) {
                            // Outer tips fade into the paper before the center of the note.
                            if (i != 2 && i != 30) continue;
                            p -= dir;
                            if (!ridge(raw, gray, p, w * flank)) continue;
                        }
                        int cost = Math.abs(prediction - r) * 12 + (raw[p] & 255);
                        if (cost < error) { best = r; error = cost; }
                    }
                    if (best < 0) { continuous = false; break; }
                    y[i] = best;
                }
                if (!continuous) break;
            }
            if (!continuous) continue;
            float rise = y[16] - (y[2] + y[30]) * .5f;
            float min = (bass ? .5f : 2.9f) * g, max = (bass ? 2 : 5.5f) * g;
            if (rise < .72f * g || rise > 2.9f * g || y[2] - ay < min || y[2] - ay > max
                    || y[30] - by < min || y[30] - by > max) continue;
            boolean smooth = true;
            for (int i = 3; i < 30; i++) {
                float t = (i - 2) / 28f;
                float expected = y[2] + t * (y[30] - y[2]) + 4 * rise * t * (1 - t);
                if (Math.abs(y[i] - expected) > .34f * g) smooth = false;
            }
            if (smooth) return new ScoreSlurSpan.ArcEvidence(page,
                    (ax + (bx - ax) / 16) / w, y[2] / (float) h,
                    (bx - (bx - ax) / 16) / w, y[30] / (float) h);
        }
        return null;
    }

    private static boolean ridge(byte[] raw, byte[] gray, int p, int flank) {
        int a = raw[p] & 255, b = gray[p] & 255;
        return a < 189 && b < 189
                && Math.min(raw[p - flank] & 255, raw[p + flank] & 255) >= a + 21
                && Math.min(gray[p - flank] & 255, gray[p + flank] & 255) >= b + 21;
    }
}
