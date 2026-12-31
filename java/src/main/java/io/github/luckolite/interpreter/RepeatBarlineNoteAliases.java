// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;

/** Removes terminal note candidates entirely owned by an outgoing repeat's heavy rule. */
final class RepeatBarlineNoteAliases {
    private record Slot(int measure, int staff) {}
    record Outgoing(PrintedRepeatGlyphs.Mark mark, boolean endingRoof) {}
    private record Closing(Rule thin, Rule heavy) {}
    private record Rule(int left, int right) {
        int width() { return right - left + 1; }
        float center() { return (left + right) * .5f; }
    }

    private RepeatBarlineNoteAliases() {}

    // Under perspective the staff frame can miss the closing rule by a
    // full space. Anchor on the two isolated dots and test both vertical
    // strokes along the same tilt before reclaiming a compact mask.
    static boolean slopingRule(byte[] a, byte[] b, int w, int h, float gap,
            int left, int right, int top, int bottom) {
        if (!(gap >= 8 && gap <= 30) || right - left + 1 > gap * .85f
                || bottom - top + 1 > gap * 1.1f || a == null || b == null
                || a == b || a.length != (long) w * h || b.length != a.length) return false;
        int x = (left + right) / 2, y = (top + bottom) / 2;
        if (x < gap * 4 || x + gap * 4 >= w || y < gap * 5 || y + gap * 5 >= h) return false;
        int half = Math.round(.16f * gap);
        if (!both(a, b, y*w+x) || !both(a, b, y*w+x-half) && !both(a, b, y*w+x+half)) return false;
        for (int sign : new int[]{-1, 1}) {
            for (int shift = Math.round(1.24f * gap); shift <= 2.35f * gap; shift++) {
                int dot = x + sign * shift;
                for (int first = Math.round(y - gap * 2.2f); first <= y + gap * 1.2f; first++) {
                    if (!isolated(a, b, w, dot, first, gap)) continue;
                    for (int step = Math.round(.84f * gap); step <= gap * 1.17f; step++) {
                        int last = first + step;
                        for (int tilt = -2; tilt <= 2; tilt++) {
                            if (!isolated(a, b, w, dot + tilt, last, gap)) continue;
                            for (int drift = -3; drift <= 3; drift++) {
                                float slope = drift * .055f;
                                if (Math.abs(slope * step - tilt) > 2) continue;
                                if (containsRule(a, b, w, gap, left, right, top, bottom,
                                        sign, (first + last) / 2, slope)) return true;
                            }
                        }
                    }
                }
            }
        }
        return false;
    }

    /** Ink caught on a divider one space below the staff can resemble a ledger note.
     * Require a shared divider through the mask, two flanking staff lines and no
     * independent shaft or ledger extending from the candidate in either image. */
    static boolean dividerBurr(byte[] a, byte[] b, int w, int h, float gap,
            int left, int right, int top, int bottom) {
        if (a == null || b == null || a == b || a.length != (long) w * h || b.length != a.length
                || !(gap >= 9 && gap <= 30) || right - left < .8f * gap || right - left > Math.round(1.65f * gap)
                || bottom - top < .7f * gap || bottom - top > 1.65f * gap) return false;
        int x = (left + right) / 2, y = (top + bottom) / 2;
        if (x < 4 * gap || x + 4 * gap >= w || y < 5 * gap || y + 6 * gap >= h) return false;
        int from = y - Math.round(4 * gap), to = y + Math.round(5 * gap);
        int start = -1, end = -1;
        for (int col = left; col <= right; col++) {
            int hits = 0;
            for (int j = from; j <= to; j++)
                if (both(a, b, j * w + col)) hits++;
            if (hits < .91f * (to - from + 1)) continue;
            if (start < 0) start = col;
            if (end >= 0 && col != end + 1) return false;
            end = col;
        }
        int rail = (start + end) / 2;
        if (start < 0 || end - start + 1 < .17f * gap || end - start + 1 > .53f * gap
                || Math.abs(rail - x) > .47f * gap) return false;
        int inner = Math.round(1.21f * gap), outer = Math.round(2.35f * gap);
        for (int line = 1; line <= 2; line++) {
            boolean confirmed = false;
            for (int row = y - Math.round((line + .23f) * gap); row <= y - (line - .23f) * gap; row++) {
                int hits = 0;
                for (int dx = inner; dx <= outer; dx++) {
                    int i = row * w + rail;
                    if (both(a, b, i - dx)) hits++;
                    if (both(a, b, i + dx)) hits++;
                }
                if (hits >= 1.23f * (outer - inner + 1)) confirmed = true;
            }
            if (!confirmed) return false;
        }
        int radius = Math.round(.42f * gap);
        for (var plane : List.of(a, b)) {
            for (int row = y - radius; row <= y + radius; row++) {
                int hits = 0;
                for (int dx = inner; dx <= outer; dx++) {
                    int i = row * w + rail;
                    if ((plane[i - dx] & 255) < 119) hits++;
                    if ((plane[i + dx] & 255) < 119) hits++;
                }
                if (hits > .28f * (outer - inner + 1)) return false;
            }
            for (int col = left - radius; col <= right + radius; col++) {
                if (col >= start - .29f * gap && col <= end + .29f * gap) continue;
                int high = 0, low = 0;
                for (int dy = Math.round(gap); dy < 3 * gap; dy++) {
                    if ((plane[(y - dy) * w + col] & 255) < 119) high++;
                    if ((plane[(y + dy) * w + col] & 255) < 119) low++;
                }
                if (Math.max(high, low) > 1.4f * gap) return false;
            }
        }
        return true;
    }


    private static boolean both(byte[] a, byte[] b, int i) {
        return (a[i] & 255) < 132 && (b[i] & 255) < 143;
    }

    private static boolean isolated(byte[] a, byte[] b, int w, int x, int y, float gap) {
        int i = y*w+x, radius = Math.max(1, Math.round(.11f * gap)), flank = Math.round(.48f * gap);
        if (!both(a,b,i) || !both(a,b,i-radius) || !both(a,b,i+radius)
                || !both(a,b,i-radius*w) || !both(a,b,i+radius*w)) return false;
        return (a[i-flank]&255)>155 && (a[i+flank]&255)>155
                && (b[i-flank]&255)>139 && (b[i+flank]&255)>139;
    }

    private static boolean containsRule(byte[] a, byte[] b, int w, float gap, int left, int right,
            int top, int bottom, int sign, int mid, float slope) {
        int x = Math.round((left+right)*.5f + slope*(mid-(top+bottom)*.5f) - .15f*gap);
        int reach = Math.round(1.45f * gap), half = Math.round(.18f * gap);
        int good = 0;
        for (int dy = -reach; dy <= reach; dy++) {
            int i = (mid+dy)*w+x+Math.round(dy*slope);
            if (both(a,b,i) && both(a,b,i-half) && both(a,b,i+half)) good++;
        }
        if (good < .91f * (2*reach+1)) return false;
        for (int d = Math.round(.58f * gap); d <= 1.12f * gap; d++) {
            int thin = 0, paper = 0;
            for (int dy = -reach; dy <= reach; dy++) {
                int i = (mid+dy)*w+x+Math.round(dy*slope);
                if (both(a,b,i+sign*d)) thin++;
                int blank = i+sign*Math.round(.64f*d);
                if ((a[blank]&255)>142 && (b[blank]&255)>120) paper++;
            }
            if (thin >= .86f*(2*reach+1) && paper >= .36f*(2*reach+1)) return true;
        }
        return false;
    }

    /** An unclaimed mask component wholly inside a paired terminal rule is ink of
     * that rule. Test before assigning a head a pitch, stem or source owner. */
    static boolean terminalRuleHead(List<PlayingTechniqueDetector.Staff> staffs,
            MeasureRegion bar, byte[] prepared, byte[] original, int width, int height,
            int minX, int maxX, float headX, float headY) {
        return pairedRuleHead(staffs, bar, prepared, original, width, height,
                minX, maxX, headX, headY, Math.round(bar.right() * width));
    }

    static boolean pairedRuleHead(List<PlayingTechniqueDetector.Staff> staffs,
            MeasureRegion bar, byte[] prepared, byte[] original, int width, int height,
            int minX, int maxX, float headX, float headY, int edge) {
        if (prepared == null || original == null || prepared.length != (long) width * height
                || original.length != prepared.length) return false;
        if (headX < edge - (bar.bottom() - bar.top()) * height * .20f
                || headX > edge + (bar.bottom() - bar.top()) * height * .12f) return false;
        if (staffs.size() >= 3 && staffs.get(0).count() >= 3)
            return ensembleRule(staffs, bar, prepared, original, width, height, minX, maxX, headX, headY, edge);
        var upper = physicalStaff(staffs, bar, 0, height);
        var lower = physicalStaff(staffs, bar, 1, height);
        if (upper == null || lower == null
                || Math.abs(upper.gap() - lower.gap()) > .16f * upper.gap()) return false;
        if (edge == Math.round(bar.right() * width) && Math.abs(headX - edge) < .2f * upper.gap()
                && lower.top() > upper.bottom() && headY >= upper.top() - upper.gap() && headY <= upper.bottom()
                && headY + 8 * upper.gap() < bar.bottom() * height
                && leaningDivider(prepared, original, width, height, edge, upper.gap(), minX, maxX, headY))
            return true;
        // The left crop can start beyond a sloping divider. A mask wholly in
        // that gutter must follow the same uninterrupted core on both planes.
        if (edge == Math.round(bar.left() * width) && maxX < edge
                && edge - headX <= .55f * upper.gap() && lower.top() > upper.bottom()
                && headY >= upper.top() && headY <= upper.bottom()
                && headY + 8 * upper.gap() < bar.bottom() * height
                && leaningDivider(prepared, original, width, height, minX + (maxX - minX) / 2,
                        upper.gap(), minX, maxX, headY)) return true;
        PlayingTechniqueDetector.Staff owner = null;
        for (var staff : List.of(upper, lower)) {
            if (headY < staff.top() - .45f * staff.gap()
                    || headY > staff.bottom() + .45f * staff.gap()) continue;
            if (owner != null) return false;
            owner = staff;
        }
        if (owner == null) return false;
        var other = owner == upper ? lower : upper;
        // A crop can extend beyond the end of the staff. Resolve a displaced
        // edge only if a continuous dark rule also joins the two staves.
        if (headX < edge - owner.gap()) {
            if (edge != Math.round(bar.right() * width) || edge - headX > owner.gap() * 2.5f) return false;
            int x = Math.round(headX - .20f * owner.gap());
            int from = Math.round(upper.bottom()), to = Math.round(lower.top());
            if (x < 0 || x >= width || from < 0 || to >= height || to - from < 2 * owner.gap()
                    || !ruleColumn(prepared, width, x, from, to) || !ruleColumn(original, width, x, from, to))
                return false;
            edge = x;
        }
        if (minX <= edge && maxX >= edge && spansClosingRules(prepared, original, width, height,
                owner, minX, maxX, headX, headY)) return true;
        if (terminalOwns(prepared, width, height, edge, owner, other, minX, maxX, headX, headY)
                && terminalOwns(original, width, height, edge, owner, other, minX, maxX, headX, headY)) return true;
        // A light single divider may be thinner than a repeat stroke. Only
        // trust a compact mask in the gutter when the same core runs through
        // both staves and their intervening whitespace in both exposures.
        float gap = owner.gap();
        int from = Math.round(upper.top()), to = Math.round(lower.bottom());
        if (edge != Math.round(bar.left() * width) || prepared == original
                || Math.abs(headX - edge) > .55f * gap || maxX - minX + 1 > .65f * gap
                || minX < 2 * gap || maxX + 2 * gap >= width || from < 0 || to >= height
                || to - from < 10 * gap || headY < owner.top() || headY > owner.bottom()) return false;
        return continuousRule(prepared, original, width, height, owner, minX, maxX,
                headX, headY, from, to, true);
    }

    // A connected bar between piano staves can lean across the gutter. The
    // projected staff ends are unreliable on bent pages. Require one physical
    // core running through the candidate into the next staff, and no connected
    // shoulder where a real head would protrude on either exposure.
    private static boolean leaningDivider(byte[] a, byte[] b, int w, int h, int edge,
            float gap, int left, int right, float headY) {
        if (a == b || !(gap >= 10 && gap <= 30) || left < edge - .4f * gap || right > edge + .4f * gap
                || right - left + 1 > .66f * gap || edge < 2 * gap || edge + 2 * gap >= w
                || !(headY >= 2 * gap && headY + 8 * gap < h)) return false;
        int y = Math.round(headY), radius = Math.round(.22f * gap);
        int first = y - Math.round(1.7f * gap), last = y + Math.round(7.4f * gap);
        int ta = Math.round(.75f * BeamInkThreshold.at(a, w, h, edge, first, last, gap));
        int tb = Math.round(.75f * BeamInkThreshold.at(b, w, h, edge, first, last, gap));
        if (!narrowWaist(a, w, edge, y, radius, gap, ta)
                || !narrowWaist(b, w, edge, y, radius, gap, tb)) return false;
        for (int drift = -2; drift <= 2; drift++) {
            int run = 0;
            for (int col = edge - radius; col <= edge + radius; col++) {
                int hits = 0;
                for (int row = first; row <= last; row++) {
                    int i = row * w + col + Math.round((row - y) * drift * .04f);
                    if ((a[i] & 255) < ta && (b[i] & 255) < tb) hits++;
                }
                if (hits < .97f * (last - first + 1)) run = 0;
                else if (++run >= .20f * gap) return true;
            }
        }
        return false;
    }

    private static boolean narrowWaist(byte[] gray, int w, int edge, int y, int radius, float gap, int cutoff) {
        for (int row = y - radius; row <= y + radius; row++) {
            int mid = row * w + edge;
            if ((gray[mid] & 255) >= cutoff) return false;
            int left = mid, right = mid;
            while (left > mid - gap && (gray[left - 1] & 255) < cutoff) left--;
            while (right < mid + gap && (gray[right + 1] & 255) < cutoff) right++;
            if (right - left + 1 < .2f * gap || right - left + 1 > .64f * gap) return false;
        }
        return true;
    }



    // A broad vertical stripe continuous through several staves and the
    // whitespace between them owns the compact masks wholly inside its width.
    private static boolean ensembleRule(List<PlayingTechniqueDetector.Staff> staffs, MeasureRegion region,
            byte[] prepared, byte[] original, int w, int h, int minX, int maxX, float x, float y, int edge) {
        PlayingTechniqueDetector.Staff owner = null, adjacent = null;
        boolean ambiguous = false;
        int from = h, to = -1, lines = 0;
        for (var s : staffs) {
            if (s.count() < 3 || !(s.gap() >= 8 && s.gap() <= 36)
                    || s.top() < region.top() * h - s.gap() || s.bottom() > region.bottom() * h + s.gap())
                continue;
            from = Math.min(from, Math.round(s.top()));
            to = Math.max(to, Math.round(s.bottom()));
            lines++;
            if (y >= s.top() && y <= s.bottom()) owner = s;
            else if (y >= s.top() - s.gap() && y <= s.bottom() + s.gap()) {
                ambiguous |= adjacent != null;
                adjacent = s;
            }
        }
        // A stale frame can also put a fragment just outside its staff.
        // Only the locally re-registered repeat can claim such a fragment.
        boolean inStaff = owner != null;
        if (!inStaff && !ambiguous) owner = adjacent;
        if (owner == null || lines < 3 || from < 0 || to >= h) return false;
        float gap = owner.gap();
        if (Math.abs(x - edge) > gap || minX < 2*gap || maxX + 2*gap >= w
                || maxX - minX > 1.45f*gap || to - from < 14*gap) return false;
        if (inStaff && continuousRule(prepared, original, w, h, owner, minX, maxX, x, y, from, to, false))
            return true;
        // The page-edge frame can drift by a line at an interior repeat. Only
        // re-register a narrow mask already on a sustained vertical stroke.
        if (prepared == original || maxX - minX + 1 > gap
                || !ruleColumn(prepared, w, Math.round(x), Math.round(owner.top() + gap),
                        Math.round(owner.bottom() - gap))) return false;
        for (int shift = 0; shift <= 2; shift++) {
            float hint = owner.bottom() + (shift == 0 ? 0 : shift == 1 ? -gap : gap);
            var local = PrintedDirectionStaff.printedRules(prepared, w, h, x, hint, gap);
            if (local == null || Math.abs(local[1] - gap) > .10f * gap
                    || Math.abs(local[0] - owner.bottom()) > 1.2f * gap) continue;
            var corrected = new PlayingTechniqueDetector.Staff(local[0] - 4 * local[1],
                    local[0], local[1], owner.index(), owner.count());
            if (y >= corrected.top() && y <= corrected.bottom()
                    && outgoingMask(prepared, original, w, h, corrected, minX, maxX, x, y)) return true;
        }
        return false;
    }

    private static boolean continuousRule(byte[] prepared, byte[] original, int w, int h,
            PlayingTechniqueDetector.Staff owner, int minX, int maxX, float x, float y, int from, int to,
            boolean single) {
        float gap = owner.gap();
        int top = Math.round(owner.top()), bottom = Math.round(owner.bottom());
        int a = w, b = -1, shared = 0, run = 0;
        // A tilted repeat can split the heavy and thin strokes by a few pixels.
        // Find their local envelope and require a continuous common core.
        for (int col = Math.round(x - 1.35f * gap); col <= x + 1.35f * gap; col++) {
            if (ruleColumn(prepared, w, col, top, bottom) && ruleColumn(original, w, col, top, bottom)) {
                a = Math.min(a, col);
                b = col;
                if (ruleColumn(prepared, w, col, from, to) && ruleColumn(original, w, col, from, to)) {
                    shared = Math.max(shared, ++run);
                    continue;
                }
            }
            run = 0;
        }
        if (single && (shared < .30f * gap || b - a + 1 > .65f * gap
                || b - a + 1 > shared + .15f * gap || x < a || x > b)) return false;
        if (single)
            return clearDivider(prepared, w, owner, top, bottom, a, b, minX, maxX, y)
                    && clearDivider(original, w, owner, top, bottom, a, b, minX, maxX, y);
        if (shared < .30f * gap)
            return outgoingMask(prepared, original, w, h, owner, minX, maxX, x, y);
        var rule = new Rule(a,b);
        return rule.width() >= .46f*gap && rule.width() <= 1.5f*gap
                && minX >= a - .18f*gap && maxX <= b + .18f*gap
                && noHeadShoulder(prepared, w, owner, rule, y)
                && noHeadShoulder(original, w, owner, rule, y);
    }

    // Paper correction can narrow a rule by one pixel on either side.
    // Count that pixel only when it also runs the full staff height.
    private static boolean clearDivider(byte[] ink, int w, PlayingTechniqueDetector.Staff owner,
            int top, int bottom, int a, int b, int minX, int maxX, float y) {
        if (ruleColumn(ink, w, a - 1, top, bottom)) a--;
        if (ruleColumn(ink, w, b + 1, top, bottom)) b++;
        float gap = owner.gap();
        if (minX < a - .22f * gap || maxX > b + .22f * gap) return false;
        var rule = new Rule(a, b);
        if (noHeadShoulder(ink, w, owner, rule, y)) return true;
        // A row-wide frame can place a staff line in the supposed shoulder.
        var frame = PrintedDirectionStaff.printedRules(ink, w, ink.length / w,
                rule.center(), owner.bottom(), gap);
        if (frame == null || Math.abs(frame[0] - owner.bottom()) > .45f * gap
                || Math.abs(frame[1] - gap) > .08f * gap) return false;
        var local = new PlayingTechniqueDetector.Staff(frame[0] - 4 * frame[1],
                frame[0], frame[1], owner.index(), owner.count());
        return noHeadShoulder(ink, w, local, rule, y);
    }

    // An independent vocal staff breaks the bar through the lyrics. In that case
    // require the complete outgoing sign on this staff, including both dots.
    // The original photograph may have paper darker than the fixed ink cutoff.
    private static boolean outgoingMask(byte[] image, byte[] raw, int w, int h,
            PlayingTechniqueDetector.Staff owner, int left, int right, float x, float y) {
        float gap = owner.gap();
        int col = Math.round(x);
        if (image == raw || right - left + 1 > gap || col < 4 * gap || col + 2 * gap >= w) return false;
        var sign = outgoingRule(image, w, h, col, owner);
        if (sign == null || left < sign.heavy().left() - .18f * gap
                || right > sign.heavy().right() + .18f * gap
                || !clearRepeatMask(image, w, owner, sign, y)) return false;
        int x0 = col - Math.round(3.8f * gap), y0 = Math.round(owner.top() - gap);
        int width = Math.round(5.5f * gap), height = Math.round(6 * gap);
        if (y0 < 0 || y0 + height > h || x0 < 0 || x0 + width > w) return false;
        byte[] local = contrastPatch(raw, w, x0, y0, width, height);
        var staff = new PlayingTechniqueDetector.Staff(owner.top() - y0, owner.bottom() - y0,
                gap, owner.index(), owner.count());
        var check = outgoingRule(local, width, height, col - x0, staff);
        return check != null && Math.abs(check.heavy().center() + x0 - sign.heavy().center()) <= .18f * gap
                && Math.abs(check.thin().center() + x0 - sign.thin().center()) <= .18f * gap
                && clearRepeatMask(local, width, staff, check, y - y0);
    }


    // Two close rules can meet at the edges of a staff line. In the space
    // between lines require a clear central channel and no outer shoulders.
    private static boolean clearRepeatMask(byte[] ink, int w, PlayingTechniqueDetector.Staff staff,
            Closing sign, float y) {
        if (noHeadShoulder(ink, w, staff, sign.heavy(), y)) return true;
        float gap = staff.gap();
        float step = (y - staff.top()) / gap;
        if (Math.abs(step - Math.round(step)) < .36f
                || !noHeadShoulder(ink, w, staff, new Rule(sign.thin().left(), sign.heavy().right()), y))
            return false;
        int radius = Math.round(.22f * gap);
        int blocked = 0;
        for (int row = Math.round(y) - radius; row <= Math.round(y) + radius; row++) {
            int x = sign.thin().right() + 1;
            while (x < sign.heavy().left() && (ink[row * w + x] & 255) < 151) x++;
            if (x == sign.heavy().left() && ++blocked > .14f * gap) return false;
        }
        return true;
    }


    private static boolean terminalOwns(byte[] gray, int width, int height, int edge,
            PlayingTechniqueDetector.Staff owner, PlayingTechniqueDetector.Staff other,
            int minX, int maxX, float headX, float headY) {
        var rule = terminalHeavyRule(gray, width, height, edge, owner);
        var matching = terminalHeavyRule(gray, width, height, edge, other);
        float gap = owner.gap();
        return rule != null && matching != null
                && Math.abs(rule.left() - matching.left()) <= .28f * gap
                && Math.abs(rule.right() - matching.right()) <= .28f * gap
                && headX >= rule.left() && headX <= rule.right()
                && minX >= rule.left() - .18f * gap && maxX <= rule.right() + .18f * gap
                && noHeadShoulder(gray, width, owner, rule, headY);
    }

    private static Rule terminalHeavyRule(byte[] gray, int width, int height, int edge,
            PlayingTechniqueDetector.Staff staff) {
        float gap = staff.gap();
        int top = Math.round(staff.top() + .2f * gap), bottom = Math.round(staff.bottom() - .2f * gap);
        int left = edge - Math.round(.7f * gap), right = edge + Math.round(1.65f * gap);
        if (left < 0 || right >= width || top < 0 || bottom >= height || bottom <= top) return null;
        Rule found = null;
        for (int x = left; x <= right;) {
            if (!ruleColumn(gray, width, x, top, bottom)) {
                x++;
                continue;
            }
            int start = x++;
            while (x <= right && ruleColumn(gray, width, x, top, bottom)) x++;
            var rule = new Rule(start, x - 1);
            if (rule.width() < .46f * gap || rule.width() > 1.45f * gap
                    || Math.abs(start - edge) > .55f * gap || rule.right() < edge
                    || start == left || x > right) continue;
            if (found != null) return null;
            found = rule;
        }
        return found;
    }


    static ScorePageInterpretation remove(ScorePageInterpretation score, List<PlayingTechniqueDetector.Staff> staffs,
            byte[] prepared, byte[] original, int width, int height) {
        if (staffs == null || prepared == null || original == null || width < 1 || height < 1
                || prepared.length != (long) width * height || original.length != prepared.length) return score;
        var removed = new BitSet(score.notes().size());
        var terminal = new HashMap<Slot, List<Integer>>();
        for (int i = 0; i < score.notes().size(); i++) {
            var n = score.notes().get(i);
            if (endingNumber(score, i, staffs, prepared, original, width, height)) removed.set(i);
            if (n.staffCount()==1 && n.positionInMeasure()==0
                    && openingFragment(score,i,staffs,prepared,original,width,height)) removed.set(i);
            if (n.staffCount() == 2 && n.positionInMeasure() >= .999f)
                terminal.computeIfAbsent(new Slot(n.measureIndex(), n.staffIndex()), ignored -> new ArrayList<>()).add(i);
        }

        for (var e : terminal.entrySet()) {
            var ids = e.getValue();
            var key = e.getKey();
            if (ids.size() != 2 || key.measure() < 0 || key.measure() >= score.measures().size()
                    || ids.stream().anyMatch(i -> !unclaimed(score, i))) continue;
            var a = score.notes().get(ids.get(0));
            var b = score.notes().get(ids.get(1));
            float ay = a.pageY() * height, by = b.pageY() * height;
            var region = score.measures().get(key.measure());
            var staff = physicalStaff(staffs, region, key.staff(), height);
            var other = physicalStaff(staffs, region, 1 - key.staff(), height);
            if (staff == null || other == null || Math.min(ay, by) < staff.top()
                    || Math.max(ay, by) > staff.bottom()
                    || Math.abs(ay - by) < staff.gap() * .48f || Math.abs(ay - by) > staff.gap() * 1.25f)
                continue;
            int x = Math.round(region.right() * width);
            if (score.notes().stream().anyMatch(n -> n.measureIndex() == key.measure() && n.staffIndex() == key.staff()
                    && n.positionInMeasure() < .999f
                    && (1 - n.positionInMeasure()) * (region.right() - region.left()) * width < staff.gap() * 2.3f))
                continue;
            if (owns(original, width, height, x, staff, other, ay, by)
                    && owns(prepared, width, height, x, staff, other, ay, by)) ids.forEach(removed::set);
        }
        if (removed.isEmpty()) return score;
        var notes = new ArrayList<ScoreNoteEvent>(score.notes().size() - removed.cardinality());
        var owners = new ArrayList<Integer>(notes.size());
        for (int i = 0; i < score.notes().size(); i++) if (!removed.get(i)) {
            notes.add(score.notes().get(i));
            owners.add(i);
        }
        return score.withNotes(notes, owners)
                .withClockContextSource(score.clockContextSource().withoutUnownedNotes(removed));
    }

    // A head-sized fragment of an opening repeat may have been clamped
    // to the start of a system. Only a blank lane between two complete
    // rules, with paired dots and a separate first attack, can reclaim it.
    private static boolean openingFragment(ScorePageInterpretation page,int id,
            List<PlayingTechniqueDetector.Staff> staffs,byte[] prepared,byte[] raw,int w,int h) {
        var n=page.notes().get(id);
        int m=n.measureIndex();
        if (prepared==raw || m<0 || m>=page.measures().size() || n.staffIndex()!=0
                || n.kind()!=ScoreNoteEvent.Kind.PITCHED || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL
                || n.stemDirection()!=0 || n.beamCount()!=0 || n.unbeamedDurationBeats()!=1
                || n.augmentationDots()!=0 || n.tupletDivisor()!=1 || n.tiedFromPrevious()
                || n.boundaryTies()!=0 || n.articulations()!=0 || n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || n.leadingRestBeats()!=0 || n.followingRestBeats()!=0 || n.compactOpening()
                || page.clockContextSource().ownsNote(id) || page.tremoloSource().noteOrigins().get(id).isPresent())
            return false;
        var bar=page.measures().get(m);
        if (m>0 && page.measures().get(m-1).right()<=bar.left()) return false;
        float gap=(bar.bottom()-bar.top())*h/8.2f;
        float mid=(bar.top()+bar.bottom())*h*.5f;
        int x=Math.round(bar.left()*w);
        float y=n.pageY()*h;
        if (!(gap>=10 && gap<=25 && Math.abs(y-mid)<1.96f*gap)
                || staffs.stream().noneMatch(s->s.count()==1 && Math.abs(s.top()+s.bottom()-2*mid)<gap)) return false;
        float next=Float.POSITIVE_INFINITY;
        for (var last:page.notes()) if (last.measureIndex()==m && last!=n)
            next=Math.min(next,last.positionInMeasure()*(bar.right()-bar.left())*w);
        if (next<2.6f*gap || next>8*gap) return false;
        var staff=new PlayingTechniqueDetector.Staff(mid-2*gap,mid+2*gap,gap,0,1);
        var a=openingRule(prepared,w,h,x,y,staff);
        if (a==null || !aligned(a,openingRule(raw,w,h,x,y,staff),gap)) return false;
        return freeOfLinks(page, id);
    }

    // A broken second-ending numeral can look like a stemless ledger note.
    // Keep the music unless the outgoing sign, roof and detached "2." agree.
    private static boolean endingNumber(ScorePageInterpretation page, int id,
            List<PlayingTechniqueDetector.Staff> staffs, byte[] prepared, byte[] raw, int w, int h) {
        var n = page.notes().get(id);
        int m = n.measureIndex();
        if (m <= 0 || m >= page.measures().size() || n.staffIndex() != 0 || n.staffStep() < 10
                || n.stemDirection() != 0 || n.beamCount() != 1 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.tiedFromPrevious() || n.boundaryTies() != 0
                || n.augmentationDots() != 0 || n.articulations() != 0 || n.tupletDivisor() != 1
                || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || raw == prepared
                || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0 || n.crossStaffBeam()
                || page.clockContextSource().ownsNote(id) || page.tremoloSource().noteOrigins().get(id).isPresent())
            return false;
        var bar = page.measures().get(m);
        var prev = page.measures().get(m - 1);
        float x = w * (bar.left() + n.positionInMeasure() * (bar.right() - bar.left()));
        float y = n.pageY() * h;
        for (var staff : staffs) {
            float g = staff.gap();
            if (staff.index() != 0 || staff.count() != n.staffCount() || !(g >= 10 && g <= 32)
                    || staff.top() < bar.top() * h - g || staff.bottom() > bar.bottom() * h + g
                    || !(staff.top() - y > g && staff.top() - y < 2.4f * g)
                    || !(x - bar.left() * w >= g && x - bar.left() * w <= 3 * g)
                    || !(bar.left() > prev.right() && (bar.left() - prev.right()) * w < 2 * g)) continue;
            int edge = Math.round(bar.left() * w);
            var sign = outgoingRule(prepared, w, h, edge, staff);
            if (sign == null) {
                var fit = PrintedDirectionStaff.printedRules(prepared, w, h, edge, staff.bottom(), g);
                if (fit == null || Math.abs(fit[0] - staff.bottom()) > .65f * g
                        || Math.abs(fit[1] - g) > .12f * g) continue;
                staff = new PlayingTechniqueDetector.Staff(fit[0] - 4 * fit[1], fit[0], fit[1], 0, staff.count());
                sign = outgoingRule(prepared, w, h, edge, staff);
            }
            if (sign == null || !terminalRoof(prepared, w, h, staff, Math.round(sign.thin().center()), prev)
                    || !selectorInk(prepared, raw, w, h, x, y, g)) continue;
            for (var other : page.notes()) {
                if (other.measureIndex() == m && other.staffIndex() == 0 && other.staffCount() == n.staffCount()
                        && other.positionInMeasure() > n.positionInMeasure()
                        && other.pageY() * h >= staff.top() && other.pageY() * h <= staff.bottom())
                    return freeOfLinks(page, id);
            }
        }
        return false;
    }

    static byte[] contrastPatch(byte[] raw, int w, int x0, int y0, int width, int height) {
        float[] pixels = new float[width * height];
        int[] histogram = new int[256];
        for (int row = 0; row < height; row++) {
            int offset = (row + y0) * w + x0;
            for (int i = 0; i < width; i++) {
                int tone = raw[offset + i] & 255;
                pixels[row * width + i] = tone;
                histogram[tone]++;
            }
        }
        GlyphInkContrast.maskInPlace(pixels, histogram);
        byte[] local = new byte[pixels.length];
        for (int i = 0; i < pixels.length; i++) local[i] = (byte) Math.round(255 * (1 - pixels[i]));
        return local;
    }

    private static boolean selectorInk(byte[] prepared, byte[] raw, int w, int h, float x, float y, float gap) {
        int left = Math.round(x - 1.15f * gap), top = Math.round(y - 1.05f * gap);
        int width = Math.round(2.65f * gap), height = Math.round(2.2f * gap);
        if (left < 0 || top < 0 || left + width > w || top + height > h) return false;
        var graph = RawNumeralComponents.capture(prepared, w, h, left, top,
                left + width - 1, top + height - 1, () -> {}, () -> {});
        int l = w, t = h, r = 0, b = 0;
        RawNumeralComponents.Component stop = null;
        for (var c : graph.components()) {
            if (c.size() < 3) continue;
            if (c.left <= left || c.top <= top || c.right >= left + width - 1 || c.bottom >= top + height - 1)
                return false;
            if (c.left > x + gap * .45f) {
                if (stop != null || c.right - c.left > .55f * gap || c.bottom - c.top > .5f * gap
                        || c.size() < .05f * gap * gap) return false;
                stop = c;
            } else {
                l = Math.min(l, c.left);
                r = Math.max(r, c.right);
                t = Math.min(t, c.top);
                b = Math.max(b, c.bottom);
            }
        }
        if (stop == null || !(l < x && x < r && t < y && y < b)
                || stop.left <= r || stop.left - r > gap * .5f || Math.abs(stop.bottom - b) > .24f * gap
                || r - l > 1.35f * gap || b - t < gap || b - t > 2 * gap) return false;
        byte[] local = contrastPatch(raw, w, left, top, width, height);
        int dotPixels = 0;
        for (int row = stop.top; row <= stop.bottom; row++)
            for (int col = stop.left; col <= stop.right; col++)
                if ((local[(row - top) * width + col - left] & 255) < 120) dotPixels++;
        return dotPixels >= stop.size() * .45f && secondDigit(prepared, w, h, l, t, r, b, true)
                && secondDigit(local, width, height, l - left, t - top, r - left, b - top, false);
    }

    private static boolean secondDigit(byte[] ink, int w, int h, int left, int top, int right, int bottom, boolean primary) {
        int l = w, t = h, r = -1, b = -1;
        for (int y = top; y <= bottom; y++) {
            for (int x = left; x <= right; x++) {
                if ((ink[y * w + x] & 255) >= 120) continue;
                l = Math.min(l, x);
                r = Math.max(r, x);
                t = Math.min(t, y);
                b = Math.max(b, y);
            }
        }
        if (r <= l || b <= t) return false;
        var reading = JoinedDigitTemplates.inspect(ink, w, h, new BitSet(), l, t, r, b, () -> {}, true);
        return reading != null && reading.best() >= .6f && (primary ? reading.digit() == 2
                : reading.scores()[2] == reading.best() && reading.best() > reading.runner());
    }

    private static boolean freeOfLinks(ScorePageInterpretation page, int id) {
        var slur=page.slurSource().noteOrigins().get(id);
        if (slur.isPresent() && java.util.stream.Stream.concat(page.slurSource().spans().stream(),
                page.slurSource().candidates().stream()).anyMatch(s->slur.get().equals(s.start())||slur.get().equals(s.end()))) return false;
        var source=page.beamSource().resolve();
        return java.util.stream.Stream.concat(source.groups().stream().flatMap(q->q.columns().stream()),
                source.detachedColumns().stream()).noneMatch(c->c.owners().contains(id));
    }

    // A lone compact mask can be the foot of an opening repeat. Unlike
    // paired fragments, it must fit wholly inside the heavy stroke on both
    // rasters, with the thin stroke, dots and empty shoulders independently visible.
    static boolean openingMask(byte[] prepared, byte[] source, int width, int height,
            PlayingTechniqueDetector.Staff staff, int left, int right, int top, int bottom) {
        float gap = staff.gap();
        if (prepared == null || source == null || source == prepared
                || prepared.length != (long) width * height || source.length != prepared.length
                || !(gap >= 8 && gap <= 32 && left >= 4 * gap && right + 4 * gap < width)
                || right < left || bottom < top || top < staff.top() - 1 || bottom > staff.bottom() + 1
                || right - left + 1 > .77f * gap || bottom - top + 1 > 1.08f * gap) return false;
        // A thin barline can yield a single note mask even on a solo staff.
        // Require a common vertical core and no lateral head on either plane.
        if (staff.count() == 1
                && top >= staff.top() + .3f * gap && bottom <= staff.bottom() - .12f * gap
                && staff.top() >= gap && staff.bottom() + gap < height
                && continuousRule(prepared, source, width, height, staff, left, right,
                        (left + right) * .5f, (top + bottom) * .5f,
                        Math.round(staff.top()), Math.round(staff.bottom()), true)) return true;
        float y = (top + bottom) * .5f;
        for (int x = right + 1; x <= right + .5f * gap; x++) {
            var a = openingRule(prepared, width, height, x, y, staff);
            if (a == null || left < a.heavy().left() || right > a.heavy().right()) continue;
            var b = openingRule(source, width, height, x, y, staff);
            if (aligned(a, b, gap) && left >= b.heavy().left() && right <= b.heavy().right()) return true;
        }
        return false;
    }

    // A fragmented opening post can sit just left of the detected gutter.
    // Allow a small fringe in the mask only when both planes independently
    // show the heavy stroke, a clear shoulder, the thin stroke and both dots.
    static boolean forwardPost(byte[] ink, byte[] raw, int w, int h, PlayingTechniqueDetector.Staff staff,
            int left, int right, float cx, float cy) {
        float gap = staff.gap();
        if (ink == null || raw == null || ink == raw || ink.length != (long) w * h || raw.length != ink.length
                || staff.count() < 3 || !(gap >= 8 && gap <= 30 && cy >= staff.top() && cy <= staff.bottom())
                || left > cx || right < cx || right - left + 1 > gap) return false;
        if (matchesPost(ink, raw, w, h, staff, left, right, cx, cy)) return true;
        // A projected staff can drift slightly. Require the same shift for
        // every stroke and both dots in both images.
        float drift = .12f * gap;
        return matchesPost(ink, raw, w, h, shiftedPost(staff, -drift), left, right, cx, cy)
                || matchesPost(ink, raw, w, h, shiftedPost(staff, drift), left, right, cx, cy);
    }

    private static PlayingTechniqueDetector.Staff shiftedPost(PlayingTechniqueDetector.Staff staff, float drift) {
        return new PlayingTechniqueDetector.Staff(staff.top() + drift, staff.bottom() + drift,
                staff.gap(), staff.index(), staff.count());
    }

    private static boolean matchesPost(byte[] ink, byte[] raw, int w, int h, PlayingTechniqueDetector.Staff staff,
            int left, int right, float cx, float cy) {
        float gap = staff.gap();
        for (int x = Math.round(cx) + 1; x <= cx + gap; x++) {
            var a = openingRule(ink, w, h, x, cy, staff, 1.45f);
            if (a == null || !insidePost(a.heavy(), left, right, cx, gap)) continue;
            var b = openingRule(raw, w, h, x, cy, staff, 1.45f);
            if (aligned(a, b, gap) && insidePost(b.heavy(), left, right, cx, gap)) return true;
        }
        return false;
    }

    private static boolean insidePost(Rule bar, int left, int right, float cx, float gap) {
        return Math.abs(cx - bar.center()) <= .22f * gap && left >= bar.left() - .21f * gap
                && right <= bar.right() + .21f * gap;
    }


    private static Closing openingRule(byte[] image,int w,int h,int x,float y,PlayingTechniqueDetector.Staff staff) {
        return openingRule(image, w, h, x, y, staff, 1.1f);
    }

    private static Closing openingRule(byte[] image, int w, int h, int x, float y,
            PlayingTechniqueDetector.Staff staff, float dotReach) {
        float gap=staff.gap();
        int top=Math.round(staff.top()+.26f*gap),bottom=Math.round(staff.bottom()-.26f*gap);
        if (x<4*gap || x+3*gap>=w || top<0 || bottom>=h || ruleColumn(image,w,x,top,bottom)) return null;
        int a=x-1,b=x+1;
        while (a>=x-.68f*gap && !ruleColumn(image,w,a,top,bottom)) a--;
        while (b<=x+.68f*gap && !ruleColumn(image,w,b,top,bottom)) b++;
        if (a<x-.68f*gap || b>x+.68f*gap || b-a>.96f*gap) return null;
        int l=a,r=b;
        while (l>x-2*gap && ruleColumn(image,w,l-1,top,bottom)) l--;
        while (r<x+2*gap && ruleColumn(image,w,r+1,top,bottom)) r++;
        var heavy=new Rule(l,a);var thin=new Rule(b,r);
        if (heavy.width()<.4f*gap || heavy.width()>.92f*gap || thin.width()>.35f*gap
                || heavy.width()<1.7f*thin.width() || !noHeadShoulder(image,w,staff,heavy,y)
                || !noHeadShoulder(image,w,staff,thin,y)) return null;
        for (int col=Math.round(r+.5f*gap);col<=r+dotReach*gap;col++)
            if (repeatDot(image,w,h,staff,col,1.5f) && repeatDot(image,w,h,staff,col,2.5f)) return new Closing(thin,heavy);
        return null;
    }

    static List<Outgoing> recoverOutgoing(List<MeasureRegion> measures,
            List<PlayingTechniqueDetector.Staff> staffs, List<PrintedRepeatGlyphs.Mark> existing,
            byte[] prepared, byte[] original, int width, int height) {
        if (staffs == null || prepared == null || original == null || width < 1 || height < 1
                || prepared.length != (long) width * height || original.length != prepared.length) return List.of();
        var known = new BitSet(measures.size() + 1);
        for (var mark : existing) if (mark.outgoing() && mark.boundary() >= 0) known.set(mark.boundary());
        var result = new ArrayList<Outgoing>();
        for (int i = 0; i < measures.size(); i++) {
            int boundary = i + 1;
            if (known.get(boundary)) continue;
            var box = measures.get(i);
            var upper = physicalStaff(staffs, box, 0, height);
            var lower = physicalStaff(staffs, box, 1, height);
            if (upper == null || lower == null) continue;
            int x = Math.round(box.right() * width);
            var rawUpper = outgoingRule(original, width, height, x, upper);
            if (rawUpper == null) continue;
            var rawLower = outgoingRule(original, width, height, x, lower);
            if (!aligned(rawUpper, rawLower, upper.gap())) continue;
            var prepUpper = outgoingRule(prepared, width, height, x, upper);
            if (!aligned(rawUpper, prepUpper, upper.gap())) continue;
            var prepLower = outgoingRule(prepared, width, height, x, lower);
            if (!aligned(prepUpper, prepLower, upper.gap())) continue;
            float ux = rawUpper.thin().center(), lx = rawLower.thin().center();
            if (PrintedRepeatGlyphs.boundary(measures, upper, ux, true, width, height) != boundary
                    || PrintedRepeatGlyphs.boundary(measures, lower, lx, true, width, height) != boundary) continue;
            boolean ending = terminalRoof(original, width, height, upper, x, box)
                    || terminalRoof(prepared, width, height, upper, x, box);
            result.add(new Outgoing(new PrintedRepeatGlyphs.Mark(boundary, true, ux / width, 0, 2), ending));
            result.add(new Outgoing(new PrintedRepeatGlyphs.Mark(boundary, true, lx / width, 1, 2), ending));
        }
        return result;
    }

    /** A closure under a visible volta needs proved pass coverage before it may start a jump. */
    private static boolean terminalRoof(byte[] gray, int width, int height,
            PlayingTechniqueDetector.Staff staff, int x, MeasureRegion box) {
        float gap = staff.gap();
        int upper = Math.max(1, Math.round(staff.top() - 7f * gap));
        int lower = Math.min(height - 2, Math.round(staff.top() - 1.5f * gap));
        int hook = Math.round(1.55f * gap);
        int run = Math.round(4f * gap);
        int xPad = Math.round(.82f * gap);
        int first = Math.max(Math.round(box.left() * width) + run, x - xPad);
        int last = Math.min(width - 2, x + xPad);
        for (int col = first; col <= last; col++) {
            for (int y = upper; y <= lower && y + hook < staff.top() - .47f * gap; y++) {
                if (!thinRoof(gray, width, col, y, run)) continue;
                int ink = 0;
                for (int j = 1; j <= hook; j++) {
                    int p = (y + j) * width + col;
                    if (Math.min(gray[p] & 255, Math.min(gray[p - 1] & 255, gray[p + 1] & 255)) < 155) ink++;
                }
                if (ink >= .82f * hook) return true;
            }
        }
        return false;
    }

    private static boolean thinRoof(byte[] gray, int width, int x, int y, int span) {
        int ink = 0;
        for (int step = 2; step <= span; step++) {
            int p = y * width + x - step;
            if ((gray[p] & 255) < 155 && ((gray[p - width] & 255) < 155 || (gray[p + width] & 255) < 155)) ink++;
            else if (Math.min(gray[p] & 255, Math.min(gray[p - width] & 255, gray[p + width] & 255)) < 142) ink++;
        }
        return ink >= .82f * (span - 1);
    }

    private static boolean unclaimed(ScorePageInterpretation score, int i) {
        var n = score.notes().get(i);
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.beamCount() == 1 && n.stemDirection() == -1 && n.augmentationDots() == 0
                && n.tupletDivisor() == 1 && n.tupletNormalNotes() == 1 && n.articulations() == 0
                && !n.tiedFromPrevious() && n.boundaryTies() == 0 && n.leadingRestBeats() == 0
                && n.followingRestBeats() == 0 && score.beamSource().noteOrigins().get(i).isEmpty()
                && !score.clockContextSource().ownsNote(i);
    }

    private static PlayingTechniqueDetector.Staff physicalStaff(List<PlayingTechniqueDetector.Staff> staffs,
            MeasureRegion region, int index, int height) {
        PlayingTechniqueDetector.Staff found = null;
        for (var s : staffs) {
            if (s.index() != index || s.count() != 2 || !(s.gap() >= 7 && s.gap() <= 36)
                    || s.top() < region.top() * height - .75f * s.gap()
                    || s.bottom() > region.bottom() * height + .75f * s.gap()) continue;
            if (found != null) return null;
            found = s;
        }
        return found;
    }

    private static boolean owns(byte[] gray, int width, int height, int x,
            PlayingTechniqueDetector.Staff staff, PlayingTechniqueDetector.Staff other, float ay, float by) {
        var bar = outgoingRule(gray, width, height, x, staff);
        var matching = outgoingRule(gray, width, height, x, other);
        return aligned(bar, matching, staff.gap())
                && noHeadShoulder(gray, width, staff, bar.heavy(), ay)
                && noHeadShoulder(gray, width, staff, bar.heavy(), by);
    }

    private static boolean aligned(Closing a, Closing b, float gap) {
        return a != null && b != null
                && Math.abs(a.thin().center() - b.thin().center()) <= gap * .22f
                && Math.abs(a.heavy().left() - b.heavy().left()) <= gap * .22f
                && Math.abs(a.heavy().right() - b.heavy().right()) <= gap * .22f;
    }

    // A single note mask can bridge both vertical strokes across a staff line.
    // Require the complete sign on both exposures and paper between the rails.
    private static boolean spansClosingRules(byte[] ink, byte[] raw, int w, int h,
            PlayingTechniqueDetector.Staff staff, int left, int right, float x, float y) {
        float gap = staff.gap();
        if (ink == raw || y < gap || y + gap >= h || right - left + 1 > 2 * gap || x < left || x > right
                || y < staff.top() || y > staff.bottom()) return false;
        int col = Math.round(x);
        var sign = outgoingRule(ink, w, h, col, staff, true);
        if (sign == null || left > sign.thin().right() || right < sign.heavy().left()
                || left < sign.thin().left() - .22f * gap || right > sign.heavy().right() + .25f * gap)
            return false;
        var check = outgoingRule(raw, w, h, col, staff, true);
        return aligned(sign, check, gap) && openChannel(ink, w, staff, sign, y)
                && openChannel(raw, w, staff, check, y);
    }

    private static boolean openChannel(byte[] ink, int w, PlayingTechniqueDetector.Staff staff,
            Closing sign, float y) {
        float gap = staff.gap();
        if (!noHeadShoulder(ink, w, staff, new Rule(sign.thin().left(), sign.heavy().right()), y))
            return false;
        int radius = Math.round(.22f * gap), clear = 0;
        for (int row = Math.round(y) - radius; row <= Math.round(y) + radius; row++) {
            for (int x = sign.thin().right() + 1; x < sign.heavy().left(); x++) {
                if ((ink[row * w + x] & 255) >= 170) {
                    clear++;
                    break;
                }
            }
        }
        return clear >= 2 * radius;
    }



    private static Closing outgoingRule(byte[] gray, int width, int height, int x, PlayingTechniqueDetector.Staff staff) {
        return outgoingRule(gray, width, height, x, staff, false);
    }

    private static Closing outgoingRule(byte[] gray, int width, int height, int x,
            PlayingTechniqueDetector.Staff staff, boolean allowTilt) {
        float gap = staff.gap();
        int top = Math.round(staff.top() + .2f * gap), bottom = Math.round(staff.bottom() - .2f * gap);
        int left = x - Math.round(2.1f * gap), right = x + Math.round(.95f * gap);
        if (left < 0 || right >= width || top < 0 || bottom >= height || bottom <= top) return null;
        if (!ruleColumn(gray, width, x, top, bottom)) return null;
        var rule = new ArrayList<Rule>();
        for (int col = left; col <= right; col++) {
            if (!ruleColumn(gray, width, col, top, bottom)) continue;
            int end = rule.size() - 1;
            if (end >= 0 && rule.get(end).right() + 1 == col)
                rule.set(end, new Rule(rule.get(end).left(), col));
            else rule.add(new Rule(col, col));
        }
        if (rule.size() != 2) return null;
        var thin = rule.get(0);
        var heavy = rule.get(1);
        int separation = heavy.left() - thin.right() - 1;
        if (x < heavy.left() || x > heavy.right() || heavy.width() < .44f * gap
                || heavy.width() > .94f * gap || thin.width() > .36f * gap
                || heavy.width() < 1.75f * thin.width()
                || separation < .08f * gap || separation > .58f * gap) return null;
        int first = thin.left() - Math.round(gap * .9f), last = thin.left() - Math.round(gap * .36f);
        for (int col = first; col <= last; col++) {
            if (repeatDot(gray, width, height, staff, col, 1.5f)
                    && (repeatDot(gray, width, height, staff, col, 2.5f)
                    || allowTilt && (repeatDot(gray, width, height, staff, col - 1, 2.5f)
                            || repeatDot(gray, width, height, staff, col + 1, 2.5f)))) return new Closing(thin, heavy);
        }
        return null;
    }

    // A flat's upright cannot run through the full staff and into the gap
    // between parts. Check adjacent columns on both rasters before vetoing it.
    static boolean ownsSignatureStem(byte[] gray, byte[] raw, int w, int h, float boundary,
            float x, float top, float gap, int index, int count) {
        if (count < 2 || index < 0 || index >= count || !(gap >= 8 && gap <= 32)
                || gray == null || raw == null || gray.length != (long) w * h || raw.length != gray.length
                || !(Math.abs(x - boundary) <= gap)) return false;
        int from = Math.round(top - (index == 0 ? 0 : 2 * gap));
        int to = Math.round(top + (index == 0 ? 6 : 4) * gap);
        int left = Math.round(x - .26f * gap), right = Math.round(x + .26f * gap);
        if (from < 0 || to >= h || left < 0 || right >= w) return false;
        int run = 0;
        for (int col = left; col <= right; col++) {
            if (ruleColumn(gray, w, col, from, to) && ruleColumn(raw, w, col, from, to)) {
                if (++run >= Math.max(2, Math.round(.14f * gap))) return true;
            } else run = 0;
        }
        return false;
    }


    // Find the thin join between a barline and an adjacent accidental.
    static int afterRule(byte[] labels, byte[] gray, byte[] source, int width, int height,
            int left, int right, int top, int bottom, float staffTop, float gap, int index, int count) {
        if (!(gap >= 8 && gap <= 32) || right - left + 1 < 1.65f * gap || right - left + 1 > 2.65f * gap
                || bottom - top + 1 < 2.2f * gap || bottom - top + 1 > 3.8f * gap
                || labels == null || labels.length != (long) width * height
                || left < 0 || right >= width || top < 0 || bottom >= height
                || !ownsSignatureStem(gray, source, width, height, left, left, staffTop, gap, index, count))
            return -1;
        for (int x = left + Math.round(.3f * gap); x <= left + .92f * gap; x++) {
            if (right - x < .93f * gap || right - x > 1.7f * gap) continue;
            int support = 0;
            for (int y = top; y <= bottom; y++)
                if (labels[y * width + x] == OmrMeasurePostProcessor.CLEF_OR_KEY) support++;
            if (support < .3f * gap) return x + 1;
        }
        return -1;
    }


    private static boolean ruleColumn(byte[] gray, int width, int x, int top, int bottom) {
        int hits = 0;
        for (int y = top; y <= bottom; y++) if ((gray[y * width + x] & 255) < 150) hits++;
        return hits >= (bottom - top + 1) * .83f;
    }

    private static boolean repeatDot(byte[] gray, int width, int height,
            PlayingTechniqueDetector.Staff staff, int x, float space) {
        float gap = staff.gap(), center = staff.top() + gap * space;
        int radius = Math.max(1, Math.round(gap * .12f));
        int flank = Math.max(radius + 2, Math.round(gap * .34f));
        if (x < flank || x + flank >= width) return false;
        int reach = Math.round(gap * .24f);
        for (int y = Math.round(center) - reach; y <= Math.round(center) + reach; y++) {
            if (y - radius < 0 || y + radius >= height) continue;
            if ((gray[y * width + x] & 255) >= 128 || (gray[(y + radius) * width + x] & 255) >= 153
                    || (gray[y * width + x - radius] & 255) >= 153
                    || (gray[y * width + x + radius] & 255) >= 153
                    || (gray[y * width + x - flank] & 255) < 151
                    || (gray[y * width + x + flank] & 255) < 151) continue;
            return true;
        }
        return false;
    }

    /** A genuine head touching the rule still makes a short local protrusion outside its shaft. */
    private static boolean noHeadShoulder(byte[] gray, int width,
            PlayingTechniqueDetector.Staff staff, Rule bar, float headY) {
        float gap = staff.gap();
        int extent = Math.round(gap * .25f);
        int reach = Math.round(gap * .35f);
        int ruleStart = bar.left() - Math.round(gap * 2.5f);
        int ruleEnd = bar.left() - Math.round(gap * 1.4f);
        int owned = 0;
        for (int y = Math.round(headY) - reach; y <= Math.round(headY) + reach; y++) {
            float line = (y - staff.top()) / gap;
            if (y < 0 || (long) y * width >= gray.length || ruleStart < 0 || bar.right() + extent >= width)
                return false;
            if (Math.abs(line - Math.round(line)) <= .36f
                    && hasStaffRule(gray, y * width, ruleStart, ruleEnd)) continue;
            if (projects(gray, y * width, bar.left(), -1, extent)
                    || projects(gray, y * width, bar.right(), 1, extent)) ++owned;
        }
        return owned < Math.max(2, Math.round(.16f * gap));
    }

    private static boolean hasStaffRule(byte[] gray, int row, int start, int end) {
        int ink = 0;
        for (int x = start; x <= end; x++) if ((gray[row + x] & 255) < 154) ink++;
        return ink >= (end - start + 1) * .55f;
    }

    private static boolean projects(byte[] gray, int row, int x, int side, int extent) {
        for (int distance = 1; distance <= extent; distance++)
            if ((gray[row + x + distance * side] & 255) >= 151) return false;
        return true;
    }

    static boolean lowerRepeatWingAtEdge(byte[] ink, byte[] raw, int w, int h,
            MeasureRegion bar, float gap, float hx, float hy) {
        float middle = (bar.top() + bar.bottom()) * h * .5f;
        // A divider can be assigned to the following bar on a tilted system.
        return lowerRepeatWing(ink, raw, w, h, bar.right() * w, middle, gap, hx, hy)
                || lowerRepeatWing(ink, raw, w, h, bar.left() * w, middle, gap, hx, hy);
    }

    // Some closing repeats have two short oblique stripes above the staff and
    // their mirror below. The lower pair can merge into one apparent ledger note.
    static boolean lowerRepeatWing(byte[] ink, byte[] raw, int w, int h,
            float right, float middle, float gap, float hx, float hy) {
        return repeatWing(ink, raw, w, h, right, middle, gap, hx, hy, 1, 0);
    }

    // A merged wing and repeat dot can look like a quarter rest. The inner
    // end must reach the dot, the outer end must cover the paired stripes.
    static boolean ownsWingRest(byte[] ink, byte[] raw, int w, int h, float right, float middle,
            float gap, float x, float y, float span) {
        if (x > right || x < right - 2 * gap || span < 2.55f * gap || span > 4.2f * gap) return false;
        int side = y < middle ? -1 : 1;
        float wing = y + side * (span * .5f - .45f * gap);
        return repeatWing(ink, raw, w, h, right, middle, gap, x, wing, side, y - side * span * .5f);
    }

    private static boolean repeatWing(byte[] ink, byte[] raw, int w, int h, float right, float middle,
            float gap, float hx, float hy, int side, float dotEnd) {
        if (ink == null || raw == null || ink == raw || w <= 0 || h <= 0
                || (long) w * h > Math.min(ink.length, raw.length)
                || !(gap >= 8 && gap <= 24 && right >= 10 * gap && right < w - 6 * gap
                && middle >= 8 * gap && middle < h - 8 * gap
                && Math.abs(hx - right) <= gap * 2.6f && side * (hy - middle) >= gap && side * (hy - middle) <= 5 * gap)) {
            return false;
        }
        var prepared = wingEdge(ink, w, h, right, middle, gap);
        if (prepared == null) return false;
        var source = wingEdge(raw, w, h, right, middle, gap);
        if (source == null || Math.abs(prepared.dots().x() - source.dots().x()) > gap * .3f
                || Math.abs(prepared.dots().center() - source.dots().center()) > gap * .3f) return false;
        float x = (prepared.dots().x() + source.dots().x()) * .5f;
        float y = (prepared.dots().center() + source.dots().center()) * .5f;
        float distance = side * (hy - y);
        if (Math.abs(hx - x) > gap * .9f || distance < gap * 2.3f || distance > gap * 3.95f) return false;
        if (dotEnd != 0 && (Math.abs(dotEnd - y - side * .5f * gap) > .55f * gap
                || hx < x - .2f * gap || hx > Math.min(prepared.x(), source.x()) * w)) return false;
        return wingStripes(ink, raw, w, gap, x, y, 1, hx, hy, side)
                && wingStripes(ink, raw, w, gap, x, y, -1, hx, hy, side);
    }

    private static CaptionedRepeatEdge.Witness wingEdge(byte[] ink, int w, int h,
            float x, float y, float gap) {
        var edge = CaptionedRepeatEdge.find(ink, w, h, x, y, gap, true);
        if (edge == null) edge = CaptionedRepeatEdge.closingAtRoof(ink, w, h, x, y, gap);
        if (edge == null) edge = CaptionedRepeatEdge.find(ink, w, h, x, y, gap * .95f, true);
        if (edge == null) edge = CaptionedRepeatEdge.find(ink, w, h, x, y, gap * 1.05f, true);
        return edge;
    }

    private static boolean wingStripes(byte[] ink, byte[] raw, int w, float gap, float dx, float dy,
            int side, float hx, float hy, int owner) {
        int span = Math.round(gap * .30f), outer = Math.round(gap * .67f);
        int stripe = span * w, flank = outer * w;
        for (int x = Math.round(dx - gap * .36f); x <= dx + gap * .63f; x++) {
            if (side == owner && Math.abs(hx - x) > .49f * gap) continue;
            for (int d = Math.round(2.55f * gap); d < 3.70f * gap; d++) {
                int y = Math.round(dy) + side * d;
                if (side == owner && Math.abs(hy - y) > .55f * gap) continue;
                for (int divisor = 2; divisor <= 3; divisor++) {
                    int covered = 0, separated = 0;
                    for (int i = -span; i <= span; i++) {
                        int k = (y - side * Math.round(i / (float) divisor)) * w + x + i;
                        int core = Math.max(ink[k - stripe] & 255, ink[k + stripe] & 255);
                        int original = Math.max(raw[k - stripe] & 255, raw[k + stripe] & 255);
                        if (core > 132 || original > 138) continue;
                        int light = Math.min(ink[k - flank] & 255, ink[k + flank] & 255);
                        int paper = Math.min(raw[k - flank] & 255, raw[k + flank] & 255);
                        if (light - core < 28 || paper - original < 18) continue;
                        covered++;
                        if ((ink[k] & 255) - core >= 26 && (raw[k] & 255) - original >= 16) separated++;
                    }
                    if (covered >= .65f * (span * 2 + 1) && separated >= .42f * (span * 2 + 1)) return true;
                }
            }
        }
        return false;
    }

    /** Two small masks on the middle spaces of a heavy divider can survive
     * even when the repeat dots are too faint to identify the repeat. */
    static boolean heavyDividerPair(byte[] a, byte[] b, int width, int height,
            PlayingTechniqueDetector.Staff staff, int left, int right, int top, int bottom,
            int left2, int right2, int top2, int bottom2) {
        float gap = staff.gap();
        if (a == null || b == null || a == b || a.length != (long) width * height || b.length != a.length
                || staff.count() != 2 || staff.index() != 0 || !(gap >= 9 && gap <= 32)
                || Math.abs((top + bottom) * .5f - staff.top() - 1.5f * gap) > .36f * gap
                || Math.abs((top2 + bottom2) * .5f - staff.top() - 2.5f * gap) > .36f * gap
                || Math.max(right-left+1, right2-left2+1) > .62f * gap
                || Math.max(bottom-top+1, bottom2-top2+1) > .68f * gap) return false;
        int lo = Math.min(left, left2) - Math.round(.55f * gap);
        int hi = Math.max(right, right2) + Math.round(.55f * gap);
        int first = Math.round(staff.top() + .18f * gap), last = Math.round(staff.bottom() + 1.3f * gap);
        if (lo < 2*gap || hi + 2*gap >= width || first < 0 || last >= height) return false;
        int run = 0;
        for (int x = lo; x <= hi; x++) {
            int y = first;
            for (; y <= last; y++) {
                int i = y*width + x;
                if ((a[i]&255) >= 175 || (b[i]&255) >= 175) break;
            }
            if (y > last) {
                run++;
                continue;
            }
            int start = x - run;
            if (run >= .24f*gap && run <= .66f*gap
                    && start <= Math.min(right, right2) && x > Math.max(left, left2)
                    && noLateralBody(a, b, width, gap, start, x, (top+bottom)/2)
                    && noLateralBody(a, b, width, gap, start, x, (top2+bottom2)/2)) return true;
            run = 0;
        }
        return false;
    }

    private static boolean noLateralBody(byte[] a, byte[] b, int width, float gap, int left, int end, int y) {
        int reach = Math.round(.94f * gap);
        for (int row = y-1; row <= y+1; row++) {
            int l = 0, r = 0;
            for (int dx = 0; dx < reach; dx++) {
                int p = row*width + left-1-dx, q = row*width + end+dx;
                if ((a[p]&255)<165 || (b[p]&255)<165) l++;
                if ((a[q]&255)<165 || (b[q]&255)<165) r++;
            }
            if (Math.max(l,r) > .81f * gap) return false;
        }
        return true;
    }

}
