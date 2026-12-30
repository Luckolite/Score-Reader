// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;

/** Page-wide proof for joining the two exported lanes into one instrument. */
final class PrintedGrandStaff {
    record Pair(int upperStaffIndex, int lowerStaffIndex, int staffCount) {}

    private PrintedGrandStaff() {}

    static Pair find(
            List<PlayingTechniqueDetector.Staff> staffs,
            ScorePageInterpretation score, byte[] gray, int width, int height) {
        return find(staffs, score, gray, width, height, null);
    }

    static Pair find(List<PlayingTechniqueDetector.Staff> staffs, ScorePageInterpretation score,
            byte[] gray, int width, int height, byte[] paper) {
        if (score.measures().isEmpty() || staffs.size() < 2 || staffs.size() % 2 != 0
                || score.notes().stream().anyMatch(n -> n.staffCount() != 2)
                || score.rests().stream().anyMatch(r -> r.staffCount() != 2)) return null;
        for (int lane = 0; lane < 2; lane++) {
            final int index = lane;
            if (score.notes().stream().noneMatch(n -> n.staffIndex() == index)
                    && score.rests().stream().noneMatch(r -> r.staffIndex() == index)) return null;
        }
        var pairs = GrandStaffDynamics.bracedPairs(staffs, score.measures(), gray, width, height, paper);
        if (pairs.size() != staffs.size() / 2)
            return crossedPair(staffs, score, gray, width, height);
        int first = 0;
        for (var pair : pairs) {
            var upper = pair.upper();
            var lower = pair.lower();
            if (upper.count() != 2 || upper.index() != 0 || lower.index() != 1
                    || first == score.measures().size()) return null;
            int after = first;
            float left = 1;
            while (after < score.measures().size()) {
                var bar = score.measures().get(after);
                if (bar.top() * height > upper.bottom() || bar.bottom() * height < lower.top()) break;
                left = Math.min(left, bar.left());
                after++;
            }
            int x = Math.round(left * width);
            if (after == first || !joined(gray, width, height, x, upper, lower)
                    && !GrandStaffDynamics.registeredBrace(gray, paper, width, height, x,
                            upper.top(), lower.bottom(), .5f * (upper.gap() + lower.gap())))
                return crossedPair(staffs, score, gray, width, height);
            first = after;
        }
        return first == score.measures().size() ? new Pair(0, 1, 2) : null;
    }

    /** Prove a slanted opening locally without changing the raster used for pitch or staff detection. */
    static Pair projectedHeaders(List<PlayingTechniqueDetector.Staff> staffs, ScorePageInterpretation score,
            byte[] raw, byte[] paper, int width, int height, float slope) {
        if (raw == null || paper == null || raw == paper || raw.length != (long) width * height
                || paper.length != raw.length || !Float.isFinite(slope) || Math.abs(slope) < .008f
                || Math.abs(slope) > .025f || staffs.size() < 4 || staffs.size() % 2 != 0
                || score.notes().stream().anyMatch(note -> note.staffCount() != 2)
                || score.rests().stream().anyMatch(rest -> rest.staffCount() != 2)) return null;
        var bars = score.measures();
        int at = 0;
        for (int row = 0; row < staffs.size(); row += 2) {
            var upper = staffs.get(row);
            var lower = staffs.get(row + 1);
            if (upper.index() != 0 || lower.index() != 1 || upper.count() != 2 || lower.count() != 2) return null;
            float left = 1, right = 0;
            int start = at;
            while (at < bars.size()) {
                var bar = bars.get(at);
                if (bar.top() * height > upper.bottom() || bar.bottom() * height < lower.top()) break;
                left = Math.min(left, bar.left());
                right = Math.max(right, bar.right());
                at++;
            }
            if (at - start < 2 || !projectedBrace(raw, paper, width, height,
                    Math.round(left * width), Math.round(right * width), upper, lower, slope)) return null;
        }
        return at == bars.size() ? new Pair(0, 1, 2) : null;
    }

    private static boolean projectedBrace(byte[] raw, byte[] paper, int width, int height, int x, int right,
            PlayingTechniqueDetector.Staff upper, PlayingTechniqueDetector.Staff lower, float slope) {
        float gap = .5f * (upper.gap() + lower.gap());
        float top = upper.top(), bottom = lower.bottom(), middle = .5f * (top + bottom);
        if (!Float.isFinite(gap + top + bottom) || gap < 7 || gap > 36 || bottom - top < 9 * gap
                || bottom - top > 25 * gap || top < 0 || bottom >= height || x < 0 || right > width
                || right <= x) return false;
        int advance = Math.round(slope * (x - right) * .5f);
        if (Math.abs(advance) > gap) return false;
        int x0 = Math.max(0, Math.round(x - 15 * gap)), x1 = Math.min(width, Math.round(x + 4 * gap));
        int y0 = Math.max(0, Math.round(top - 3 * gap)), y1 = Math.min(height, Math.round(bottom + 3 * gap));
        int tw = x1 - x0, th = y1 - y0;
        if (tw <= 0 || th <= 0) return false;
        byte[] first = new byte[tw * th], second = new byte[first.length];
        java.util.Arrays.fill(first, (byte) 255);
        java.util.Arrays.fill(second, (byte) 255);
        for (int y = y0; y < y1; y++) {
            for (int col = x0; col < x1; col++) {
                int sx = Math.round(col - slope * (y - middle)), sy = Math.round(y + slope * (col - x));
                if (sx < 0 || sx >= width || sy < 0 || sy >= height) continue;
                int dest = (y - y0) * tw + col - x0, source = sy * width + sx;
                first[dest] = raw[source];
                second[dest] = paper[source];
            }
        }
        float high = top - y0 + advance, low = bottom - y0 + advance;
        return GrandStaffDynamics.braceBesideOpeningRule(first, tw, th, x - x0, high, low, gap, true)
                && GrandStaffDynamics.braceBesideOpeningRule(second, tw, th, x - x0, high, low, gap, true);
    }

    /** Independently connected G/F rows recur at the same station in a larger ensemble. */
    static Pair ensemblePair(List<PlayingTechniqueDetector.Staff> rows, ScorePageInterpretation score,
            byte[] source, byte[] corrected, int width, int height) {
        int upper = MixedStaffBrace.ensembleUpper(rows, score, source, corrected, width, height);
        return upper < 0 ? null : new Pair(upper, upper + 1, score.notes().get(0).staffCount());
    }

    /** Cross-staff beaming with independently shared bar rules proves a single written part. */
    static Pair crossedPair(List<PlayingTechniqueDetector.Staff> staffs, ScorePageInterpretation score,
            byte[] gray, int width, int height) {
        if (gray == null || gray.length != (long) width * height || staffs.size() < 2
                || staffs.size() % 2 != 0 || !hasOwnedCrossing(score)) return null;
        int at = 0;
        for (int i = 0; i < staffs.size(); i += 2) {
            var upper = staffs.get(i);
            var lower = staffs.get(i + 1);
            if (upper.index() != 0 || lower.index() != 1 || upper.count() != 2 || lower.count() != 2)
                return null;
            int before = at, connected = 0;
            float gap = .5f * (upper.gap() + lower.gap());
            while (at < score.measures().size()) {
                var bar = score.measures().get(at);
                if (bar.top() * height > upper.bottom() || bar.bottom() * height < lower.top()) break;
                if (MixedStaffBrace.crossingRule(gray, width, height, Math.round(bar.right() * width), upper, lower, gap))
                    connected++;
                at++;
            }
            if (at - before < 3 || connected < 2 || connected * 3 < 2 * (at - before)) return null;
        }
        return at == score.measures().size() ? new Pair(0, 1, 2) : null;
    }

    private static boolean hasOwnedCrossing(ScorePageInterpretation score) {
        var notes = score.notes();
        for (var group : score.beamSource().resolve().groups()) {
            for (int i = 0; i + 1 < group.columns().size(); i++) {
                if ((group.bridgeMask(i) & 1) == 0) continue;
                var a = group.columns().get(i);
                var b = group.columns().get(i + 1);
                if (!a.usable() || !b.usable()) continue;
                for (int left : a.owners()) for (int right : b.owners()) {
                    if (left >= notes.size() || right >= notes.size()) continue;
                    var x = notes.get(left); var y = notes.get(right);
                    if (x.crossStaffBeam() && y.crossStaffBeam() && x.staffCount() == 2
                            && y.staffCount() == 2 && x.staffIndex() != y.staffIndex()
                            && x.measureIndex() == y.measureIndex()) return true;
                }
            }
        }
        return false;
    }

    private static boolean joined(byte[] gray, int width, int height, int before,
            PlayingTechniqueDetector.Staff upper, PlayingTechniqueDetector.Staff lower) {
        float gap = (upper.gap() + lower.gap()) * .5f;
        int x0 = Math.max(0, Math.round(before - 9 * gap));
        int x1 = Math.min(width, before);
        int top = Math.max(0, Math.round(upper.top()));
        int bottom = Math.min(height - 1, Math.round(lower.bottom()));
        int betweenTop = Math.round(upper.bottom());
        int betweenBottom = Math.round(lower.top());
        if (betweenBottom - betweenTop < gap || bottom <= top) return false;
        for (int x = x0; x < x1; x++) {
            int missed = 0, betweenMissed = 0;
            for (int y = top; y <= bottom; y++) {
                if ((gray[y * width + x] & 255) >= 145) {
                    missed++;
                    if (y >= betweenTop && y <= betweenBottom) betweenMissed++;
                }
            }
            if (missed <= Math.max(2, Math.round(gap * .45f))
                    && betweenMissed <= Math.max(1, Math.round(gap * .2f))) return true;
        }
        return GrandStaffDynamics.braceBesideOpeningRule(gray, width, height, before,
                upper.top(), lower.bottom(), gap);
    }
}
