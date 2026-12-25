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
        if (score.measures().isEmpty() || staffs.size() < 2 || staffs.size() % 2 != 0
                || score.notes().stream().anyMatch(n -> n.staffCount() != 2)
                || score.rests().stream().anyMatch(r -> r.staffCount() != 2)) return null;
        for (int lane = 0; lane < 2; lane++) {
            final int index = lane;
            if (score.notes().stream().noneMatch(n -> n.staffIndex() == index)
                    && score.rests().stream().noneMatch(r -> r.staffIndex() == index)) return null;
        }
        var pairs = GrandStaffDynamics.bracedPairs(staffs, score.measures(), gray, width, height);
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
            if (after == first || !joined(gray, width, height, Math.round(left * width), upper, lower))
                return crossedPair(staffs, score, gray, width, height);
            first = after;
        }
        return first == score.measures().size() ? new Pair(0, 1, 2) : null;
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
                if (crossingRule(gray, width, height, Math.round(bar.right() * width), upper, lower, gap))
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

    private static boolean crossingRule(byte[] gray, int width, int height, int x,
            PlayingTechniqueDetector.Staff upper, PlayingTechniqueDetector.Staff lower, float gap) {
        int top = Math.max(0, Math.round(upper.bottom()) + 2);
        int bottom = Math.min(height - 1, Math.round(lower.top()) - 2);
        if (gap < 6 || gap > 36 || bottom - top < 2 * gap) return false;
        int flank = Math.max(2, Math.round(.48f*gap));
        for (int u = Math.max(flank, Math.round(x-gap)); u <= Math.min(width-1-flank, Math.round(x+1.5f*gap)); u++) {
            int connected = 0, left = 0, right = 0;
            for (int y = top; y <= bottom; y++) {
                if ((gray[y*width+u-1]&255)<165 || (gray[y*width+u]&255)<165
                        || (gray[y*width+u+1]&255)<165) connected++;
                if ((gray[y*width+u-flank]&255)<165) left++;
                if ((gray[y*width+u+flank]&255)<165) right++;
            }
            int span = bottom-top+1;
            if (connected >= .9f*span && left < .4f*span && right < .4f*span) return true;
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
