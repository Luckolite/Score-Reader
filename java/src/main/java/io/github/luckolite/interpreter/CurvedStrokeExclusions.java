// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.StaffHeadAssignment.nearestHeadStaff;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.List;

final class CurvedStrokeExclusions {
    private CurvedStrokeExclusions() {}

    static CurvedExitHeads curvedExitHeadFragments(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<Component> heads,
            List<Staff> staffs) {
        List<Component> result = new ArrayList<>();
        List<CurvedExitInk.Mark> marks = new ArrayList<>();
        if (gray == null) return new CurvedExitHeads(result, marks);
        for (Component head : heads) {
            Staff staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (head.area() > gap * gap * .8f
                    || head.maxX() - head.minX() + 1 > gap * 1.3f
                    || head.maxY() - head.minY() + 1 > gap * 1.1f) continue;
            for (Component main : heads) {
                if (main == head
                        || main.centerX() >= head.centerX()
                        || nearestHeadStaff(staffs, main.centerY()) != staff
                        || head.centerX() - main.centerX() < gap
                        || head.centerX() - main.centerX() > gap * 3
                        || main.maxX() - main.minX() + 1 < gap * 1.4f
                        || !HollowHeadEvidence.hasOpenCenter(labels, gray, width, height, main, gap)) continue;
                float[] local = RegionalPitchFrames.localStaffPitch(labels, gray, width, height, staff, main);
                var mark =
                        CurvedExitInk.find(
                                gray,
                                width,
                                height,
                                new CurvedExitInk.Box(
                                        head.minX(),
                                        head.minY(),
                                        head.maxX(),
                                        head.maxY(),
                                        head.centerX(),
                                        head.centerY()),
                                new CurvedExitInk.Box(
                                        main.minX(),
                                        main.minY(),
                                        main.maxX(),
                                        main.maxY(),
                                        main.centerX(),
                                        main.centerY()),
                                local[0],
                                local[1]);
                if (mark != null) {
                    result.add(head);
                    marks.add(mark);
                    break;
                }
            }
        }
        return new CurvedExitHeads(result, marks);
    }

    /** A small mask island on a straight or curved entrance stroke is not a separate attack. */
    static List<Component> entranceStrokeFragments(
            byte[] gray, int width, int height, List<Component> heads, List<Staff> staffs,
            java.util.Set<Component> curvedOwners) {
        List<Component> rejected = new ArrayList<>();
        if (gray == null) return rejected;
        for (Component head : heads) {
            Staff staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null) continue;
            float gap =
                    staff.pitchTrack != null
                            ? staff.pitchTrack.at(head.centerX())[1]
                            : staff.printedPhase || staff.printedSlope ? staff.pitchGap : staff.gap;
            // A dense mask can cover the elbow of a curved scoop without containing a notehead.
            boolean wideMask = head.area() > gap * gap * .3f;
            if (head.area() > gap * gap * .42f
                    || head.maxX() - head.minX() + 1 > gap * .85f
                    || head.maxY() - head.minY() + 1 > gap * .9f
                    || attachedRawStem(gray, width, height, head, gap * .65f) != null) continue;
            for (Component main : heads) {
                float dx = main.centerX() - head.centerX(), dy = head.centerY() - main.centerY();
                if (main == head
                        || nearestHeadStaff(staffs, main.centerY()) != staff
                        || main.area() < head.area() * 3
                        || main.maxX() - main.minX() + 1 < gap
                        || dx < gap
                        || dx > gap * 3
                        || dy < gap * .5f
                        || dy > gap * 2.5f) continue;
                boolean stem = attachedRawStem(gray, width, height, main, gap * .65f) != null;
                boolean straight = !wideMask && stem && head.maxY() - head.minY() + 1 <= gap * .65f
                        && rawStraightEntrance(gray, width, height, head, main, gap);
                var curved = stem && !straight
                        ? rawCurvedEntrance(gray, width, height, head, main, gap, 165, false)
                        : CurveProof.NONE;
                if (!wideMask && !straight && curved == CurveProof.NONE
                        && attachedRawStem(gray, width, height, head, gap * .65f, 2, 180) == null
                        && attachedRawStem(gray, width, height, main, gap, 2, 180) != null)
                    curved = rawCurvedEntrance(gray, width, height, head, main, gap, 180, true);
                if (straight || curved != CurveProof.NONE) {
                    rejected.add(head);
                    if (curved == CurveProof.RAIL_FRINGE || wideMask) curvedOwners.add(main);
                    break;
                }
            }
        }
        return rejected;
    }

    private enum CurveProof { NONE, COMPLETE, RAIL_FRINGE }

    /** A scoop has one thin rising curve ending beside the destination, not an oval attack. */
    private static CurveProof rawCurvedEntrance(
            byte[] gray,
            int width,
            int height,
            Component head,
            Component main,
            float gap,
            int inkThreshold,
            boolean joined) {
        int left = head.minX() - Math.round(gap * (joined ? 1.8f : 1)),
                right = main.minX() - Math.max(2, Math.round(gap * .2f));
        int top = Math.round(main.centerY() - gap * .5f), bottom = head.maxY() + Math.round(gap * .65f);
        int ruleLeft = left - Math.round(gap * 2), ruleRight = right + Math.round(gap * 2);
        if (ruleLeft < 0
                || ruleRight >= width
                || top < 1
                || bottom >= height - 1
                || right - left < gap) return CurveProof.NONE;
        int w = right - left + 1, h = bottom - top + 1;
        byte[] ink = new byte[w * h];
        boolean[] rules = new boolean[h];
        for (int y = top; y <= bottom; y++) {
            int dark = 0;
            for (int x = ruleLeft; x <= ruleRight; x++)
                if ((gray[y * width + x] & 255) < inkThreshold) dark++;
            rules[y - top] = dark >= (ruleRight - ruleLeft + 1) * .9f;
        }
        for (int y = 0; y < h; ) {
            int start = y;
            while (y < h && rules[y]) y++;
            if (y - start > Math.max(3, Math.round(gap * .3f)))
                java.util.Arrays.fill(rules, start, y, false);
            if (y == start) y++;
        }
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                if (!rules[y] && (gray[(top + y) * width + left + x] & 255) < inkThreshold)
                    ink[y * w + x] = OmrMeasurePostProcessor.SYMBOL;
        // Restore only crossings supported on both sides of a narrow staff stripe.
        for (int y = 0; y < h; ) {
            if (!rules[y]) {
                y++;
                continue;
            }
            int first = y;
            while (y < h && rules[y]) y++;
            if (first == 0 || y == h) continue;
            for (int x = 1; x < w - 1; x++) {
                if (ink[(first - 1) * w + x] != 0 && ink[y * w + x] != 0)
                    for (int yy = first; yy < y; yy++)
                        ink[yy * w + x] = OmrMeasurePostProcessor.SYMBOL;
            }
        }
        Component curve = AccidentalRailEvidence.retainSeedConnectedInk(ink, w, h, head, left, top);
        if (curve == null) return CurveProof.NONE;
        int span = curve.maxX() - curve.minX() + 1, rise = curve.maxY() - curve.minY() + 1;
        if (curve.minX() == 0
                || curve.maxX() == w - 1 && !joined
                || curve.minY() == 0
                || curve.maxY() == h - 1
                || span < gap * 1.2f
                || span > gap * 2.5f
                || rise < gap * .9f
                || rise > gap * 2.2f
                || span < (head.maxX() - head.minX() + 1) * 1.6f
                || rise < (head.maxY() - head.minY() + 1) * 1.5f
                || curve.area() > span * rise * .6f
                || main.minX() - (left + curve.maxX()) > gap * .65f
                || Math.abs(top + curve.minY() - main.centerY()) > gap * (joined ? .8f : .6f))
            return CurveProof.NONE;
        if (joined
                && !entranceJoinsHead(
                        gray, width, height, ink, w, h, left, top, main, inkThreshold))
            return CurveProof.NONE;
        float[] centers = new float[3], columnCenters = new float[w];
        int[] bins = new int[3], columnCounts = new int[w];
        boolean railFringe = false;
        for (int x = curve.minX(); x <= curve.maxX(); x++) {
            int count = 0, sum = 0, runs = 0, last = -1;
            boolean previous = false;
            for (int y = curve.minY(); y <= curve.maxY(); y++) {
                boolean dark = ink[y * w + x] != 0;
                if (dark) {
                    count++;
                    sum += y;
                    last = y;
                    if (!previous) runs++;
                }
                previous = dark;
            }
            if (count == 0) return CurveProof.NONE;
            if (runs > 1) {
                // The rising tip can carry one pixel from the edge of a removed staff rule.
                // A second substantial trace, or a fork earlier in the curve, stays ambiguous.
                if (x != curve.maxX() || runs != 2 || ink[(last - 1) * w + x] != 0
                        || !(rules[last - 1] || last + 1 < h && rules[last + 1])) return CurveProof.NONE;
                count--;
                sum -= last;
                railFringe = true;
            }
            columnCenters[x] = sum / (float) count;
            columnCounts[x] = count;
            int bin = Math.min(2, (x - curve.minX()) * 3 / span);
            centers[bin] += columnCenters[x];
            bins[bin]++;
        }
        int checked = 0, thin = 0, strongColumns = 0;
        for (int x = curve.minX() + 2; x <= curve.maxX() - 2; x++) {
            float slope = (columnCenters[x + 2] - columnCenters[x - 2]) * .25f;
            int core = columnCounts[x];
            if (joined) {
                core = 0;
                for (int y = curve.minY(); y <= curve.maxY(); y++)
                    if (ink[y * w + x] != 0 && (gray[(top + y) * width + left + x] & 255) < 165)
                        core++;
            }
            if (core > 0) strongColumns++;
            checked++;
            if (core / Math.sqrt(1 + slope * slope) <= Math.max(3, gap * .35f)) thin++;
        }
        if (checked < gap * .7f || thin < checked * .85f || joined && strongColumns < checked * .8f)
            return CurveProof.NONE;
        for (int i = 0; i < 3; i++) {
            if (bins[i] == 0) return CurveProof.NONE;
            centers[i] /= bins[i];
        }
        if (centers[0] - centers[1] < gap * .08f
                || centers[1] - centers[2] < gap * .25f
                || centers[0] - centers[2] < gap * .6f
                || centers[1] - (centers[0] + centers[2]) * .5f < gap * .08f)
            return CurveProof.NONE;
        return railFringe ? CurveProof.RAIL_FRINGE : CurveProof.COMPLETE;
    }

    /**
     * A clipped scoop is accepted only when its ascending ink actually reaches the destination head
     * within the short omitted clearance.
     */
    private static boolean entranceJoinsHead(
            byte[] gray,
            int width,
            int height,
            byte[] ink,
            int w,
            int h,
            int left,
            int top,
            Component main,
            int threshold) {
        boolean[] previous = new boolean[h];
        for (int y = 0; y < h; y++) previous[y] = ink[y * w + w - 1] != 0;
        for (int x = left + w; x <= main.minX() + 2; x++) {
            if (x < 0 || x >= width) return false;
            boolean[] next = new boolean[h];
            for (int y = 0; y < h; y++)
                if (top + y >= 0
                        && top + y < height
                        && (gray[(top + y) * width + x] & 255) < threshold)
                    for (int dy = -1; dy <= 1; dy++)
                        if (y + dy >= 0 && y + dy < h && previous[y + dy]) {
                            next[y] = true;
                            break;
                        }
            previous = next;
        }
        for (int y = Math.max(0, main.minY() - top); y <= Math.min(h - 1, main.maxY() - top); y++)
            if (previous[y]) return true;
        return false;
    }

    private static boolean rawStraightEntrance(
            byte[] gray, int width, int height, Component head, Component main, float gap) {
        int left = head.minX() - Math.round(gap * .5f),
                right = main.minX() - Math.max(2, Math.round(gap * .25f));
        int top = Math.round(head.centerY() - gap * 2.2f),
                bottom = Math.round(head.centerY() + gap * 2.2f);
        int ruleLeft = left - Math.round(gap * 2), ruleRight = right + Math.round(gap * 2);
        if (ruleLeft < 0
                || ruleRight >= width
                || top < 0
                || bottom >= height
                || right - left < gap * 1.3f) return false;
        boolean[] rules = new boolean[bottom - top + 1];
        for (int y = top; y <= bottom; y++) {
            int n = 0;
            for (int x = ruleLeft; x <= ruleRight; x++) if ((gray[y * width + x] & 255) < 165) n++;
            rules[y - top] = n >= (ruleRight - ruleLeft + 1) * .9f;
        }
        for (int y = 0; y < rules.length; ) {
            int start = y;
            while (y < rules.length && rules[y]) y++;
            if (y - start > Math.max(3, Math.round(gap * .3f)))
                java.util.Arrays.fill(rules, start, y, false);
            if (y == start) y++;
        }
        for (float slope = .65f; slope <= 1.56f; slope += .1f)
            for (int offset = -1; offset <= 1; offset++) {
                int visible = 0, supported = 0, thin = 0;
                for (int x = left; x <= right; x++) {
                    float cy = head.centerY() + offset - slope * (x - head.centerX());
                    int y0 = Math.round(cy), radius = Math.max(3, Math.round(gap * .6f));
                    if (y0 - radius < top || y0 + radius > bottom || rules[y0 - top]) continue;
                    visible++;
                    boolean ink = false, wide = false;
                    for (int y = y0 - radius; y <= y0 + radius; y++) {
                        if (rules[y - top] || (gray[y * width + x] & 255) >= 165) continue;
                        float distance = Math.abs(y - cy);
                        if (distance <= Math.max(1.5f, gap * .18f)) ink = true;
                        if (distance > Math.max(3, gap * .3f)) wide = true;
                    }
                    if (ink) supported++;
                    if (ink && !wide) thin++;
                }
                if (visible >= gap && supported >= visible * .9f && thin >= visible * .85f)
                    return true;
            }
        return false;
    }

    static int slurInkThreshold(
            byte[] gray, int width, int height, Component head, float gap) {
        int[] values = new int[256];
        int count = 0;
        int left = Math.max(0, Math.round(head.centerX() - gap * 2)),
                right = Math.min(width - 1, Math.round(head.centerX() + gap * 2));
        int top = Math.max(0, Math.round(head.centerY() - gap * 1.2f)),
                bottom = Math.min(height - 1, Math.round(head.centerY() + gap * 1.2f));
        for (int y = top; y <= bottom; y++)
            for (int x = left; x <= right; x++) {
                values[gray[y * width + x] & 255]++;
                count++;
            }
        int cumulative = 0, paper = 255;
        for (int i = 0; i < 256; i++) {
            cumulative += values[i];
            if (cumulative >= count * .85f) {
                paper = i;
                break;
            }
        }
        return Math.min(165, Math.max(40, paper - 30));
    }

    private static boolean flatStemlessFragment(
            byte[] gray, int width, int height, Component head, float gap) {
        if (gray == null) return false;
        int inkThreshold = slurInkThreshold(gray, width, height, head, gap);
        float w = head.maxX() - head.minX() + 1f, h = head.maxY() - head.minY() + 1f;
        if (h < gap * .65f
                && w > h * 1.8f
                && attachedRawStem(
                                gray,
                                width,
                                height,
                                head,
                                gap * .65f,
                                Math.max(1, Math.round(gap * .65f * .16f)),
                                inkThreshold)
                        == null) return true;
        if (w > gap * 1.2f
                || h > gap * .95f
                || head.area() > gap * gap * .5f
                || attachedRawStem(
                                gray,
                                width,
                                height,
                                head,
                                gap * .65f,
                                Math.max(1, Math.round(gap * .65f * .16f)),
                                inkThreshold)
                        != null) return false;
        return rawSlurBowl(gray, width, height, head, gap)
                || rawNestedCurves(gray, width, height, head, gap, false);
    }

    /** Remove only independently proved, unretained nested-curve islands from a capture copy. */
    static byte[] printedSlurLabels(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<? extends PrintedSlurOwners.Location> retained) {
        if (labels == null
                || gray == null
                || labels.length != (long) width * height
                || gray.length != labels.length) return labels;
        var staffs = PrintedStaffDiscovery.findStaffs(labels, gray, width, height, measures);
        var components = ComponentExtraction.findComponents(labels, width, height, OmrMeasurePostProcessor.NOTEHEAD);
        var rejected = new ArrayList<Component>();
        for (var head : components) {
            var staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (head.maxX() - head.minX() + 1 > gap * 1.2f
                    || head.maxY() - head.minY() + 1 > gap * .95f
                    || head.area() > gap * gap * .5f) continue;
            boolean owned = false;
            for (var note : retained)
                if (Math.abs(note.x() - head.centerX()) <= gap * .8f
                        && Math.abs(note.y() - head.centerY()) <= gap * .65f) {
                    owned = true;
                    break;
                }
            if (owned || attachedRawStem(gray, width, height, head, gap * .65f) != null) continue;
            if (rawNestedCurves(gray, width, height, head, gap, false)) rejected.add(head);
        }
        var protectedHeads = new ArrayList<Component>(components);
        protectedHeads.removeAll(rejected);
        return LedgerHeadRecovery.tieLabelsWithoutSlurHeads(labels, width, rejected, protectedHeads);
    }

    // A slur blending into a staff rule may leave a small, nearly round semantic
    // island. Follow a neighboring rule through the tilt. The slur must spread
    // to opposite sides of the crossed rule and separate from it again.
    private static boolean crossedInteriorRule(byte[] gray, byte[] raw, int w, int h,
            Component head, float gap) {
        if (!(gap >= 9 && gap <= 30) || head.area() > .43f * gap * gap
                || head.maxX() - head.minX() + 1 > .8f * gap || head.maxY() - head.minY() + 1 > .85f * gap
                || gray == raw || !RasterEvidence.sameRaster(gray, raw) || gray.length != (long) w * h
                || head.centerX() < 3 * gap || head.centerX() >= w - 3 * gap
                || head.centerY() < 3 * gap || head.centerY() >= h - 3 * gap
                || attachedRawStem(gray, w, h, head, gap) != null
                || WholeHeadPocketEvidence.hasEnclosedOpening(gray, w, h, head.minX(), head.minY(),
                        head.maxX(), head.maxY(), head.centerX(), head.centerY(), gap)) return false;
        int path = ruleCrossingPath(gray, w, h, head, gap);
        return path != 0 && (path & ruleCrossingPath(raw, w, h, head, gap)) != 0;
    }

    private static int ruleCrossingPath(byte[] ink, int w, int h, Component head, float gap) {
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        int threshold = Math.round(slurInkThreshold(ink, w, h, head, gap) * .72f);
        int radius = Math.round(.38f * gap);
        float upper = narrowNeighbor(ink, w, x, y - Math.round(gap), radius, threshold);
        float lower = narrowNeighbor(ink, w, x, y + Math.round(gap), radius, threshold);
        float measured = (lower - upper) * .5f;
        if (!(Math.abs(measured - gap) < .13f * gap)) return 0;
        // Bound the search by both staff scales so it cannot reach the next rule.
        gap = Math.min(gap, measured);
        int reach = Math.round(2.3f * gap);
        int half = Math.round(.66f * gap), offset = Math.round(gap);
        int result = 0;
        for (int neighbor = -1; neighbor <= 1; neighbor += 2) {
            int covered = 0, split = 0, left = 0, right = 0;
            for (int side = -1; side <= 1; side += 2) {
                int rule = y + neighbor * offset;
                for (int d = 1; d <= reach; d++) {
                    int col = x + side * d;
                    float next = narrowNeighbor(ink, w, col, rule, radius, threshold);
                    if (!Float.isFinite(next)) continue;
                    rule = Math.round(next);
                    int axis = rule - neighbor * offset;
                    if (Math.abs(axis - y) > gap) break;
                    if ((ink[axis * w + col] & 255) >= threshold) continue;
                    int above = 0, below = 0, count = 1;
                    for (int r = 1; r <= half; r++) {
                        if ((ink[(axis - r) * w + col] & 255) < threshold) {
                            above = r;
                            count++;
                        }
                        if ((ink[(axis + r) * w + col] & 255) < threshold) {
                            below = r;
                            count++;
                        }
                    }
                    if (d <= gap * .3f && count > .96f * gap) return 0;
                    if (count < .27f * gap) continue;
                    covered++;
                    if (d < 1.7f * gap) continue;
                    if (above + below >= count) split++;
                    if (side < 0) left += below - above;
                    else right += below - above;
                }
            }
            int outer = reach - (int) (1.7f * gap);
            if (covered >= reach * 1.65f && split >= outer * .4f
                    && Math.min(Math.abs(left), Math.abs(right)) >= outer * gap * .12f && left * right < 0)
                result |= left < 0 ? 1 : 2;
        }
        return result;
    }

    private static float narrowNeighbor(byte[] ink, int w, int x, int y, int radius, int threshold) {
        for (int d = 0; d <= radius; d++) {
            int row = (ink[(y - d) * w + x] & 255) < threshold ? y - d : y + d;
            if ((ink[row * w + x] & 255) >= threshold) continue;
            int first = row, last = row;
            while (first > y - radius && (ink[(first - 1) * w + x] & 255) < threshold) first--;
            while (last < y + radius && (ink[(last + 1) * w + x] & 255) < threshold) last++;
            return last - first > radius ? Float.NaN : (first + last) * .5f;
        }
        return Float.NaN;
    }

    static boolean ownedByCurvedStroke(byte[] gray, byte[] raw, int width, int height,
            Component head, Staff staff, List<Component> components) {
        float gap = staff.gap;
        if ((flatStemlessFragment(gray, width, height, head, gap)
                        || crossedInteriorRule(gray, raw, width, height, head, gap))
                && !SlashedDyadRecovery.clippedChordHead(head, staff, height, components)
                || staffCrossedNestedSlur(gray, width, height, head, staff)) return true;
        // A wave turn can just clear the semantic size gate. Only test small
        // islands inside the vertical extent of an independent chord column.
        if (gray == null || raw == null || gap < 8 || gap > 32
                || head.area() > gap * gap * .22f || head.maxX() - head.minX() + 1 > gap * .75f
                || head.maxY() - head.minY() + 1 > gap * .7f || components.size() > 2048) return false;
        float x = 0, top = Float.POSITIVE_INFINITY, bottom = Float.NEGATIVE_INFINITY;
        int members = 0;
        for (var other : components) {
            float dx = other.centerX() - head.centerX();
            if (other.centerY() < staff.top - 2.5f * gap || other.centerY() > staff.bottom + 2.5f * gap
                    || dx < 1.25f * gap || dx > 2.6f * gap || Math.abs(other.centerY() - head.centerY()) > gap * 6
                    || other.area() < .55f * gap * gap || other.area() > 2.2f * gap * gap
                    || other.maxX() - other.minX() + 1 < .8f * gap || other.maxY() - other.minY() + 1 < .6f * gap) continue;
            if (members == 0) x = other.centerX();
            else if (Math.abs(other.centerX() - x) > gap * .25f) return false;
            top = Math.min(top, other.centerY());
            bottom = Math.max(bottom, other.centerY());
            members++;
        }
        return members >= 3 && ScoreArpeggioDetector.ownsHeadFragment(
                gray, raw, width, height, head.centerX(), head.centerY(), top, bottom, gap);
    }

    /** Both thin traces must outspan the island after removing the intersecting staff rule. */
    private static boolean staffCrossedNestedSlur(
            byte[] gray, int width, int height, Component head, Staff staff) {
        float gap = staff.gap;
        if (gray == null || gap < 7 || gap > 32
                || head.centerY() >= staff.top && head.centerY() <= staff.bottom
                || Math.min(Math.abs(head.centerY() - staff.top), Math.abs(head.centerY() - staff.bottom))
                        > gap * .65f
                || head.maxX() - head.minX() + 1 > gap * 1.65f
                || head.maxY() - head.minY() + 1 > gap * 1.15f
                || attachedRawStem(gray, width, height, head, gap) != null
                || !rawNestedCurves(gray, width, height, head, gap, true)) return false;
        return !WholeHeadPocketEvidence.proved(
                        gray, width, height, head.minX(), head.minY(), head.maxX(), head.maxY(), gap)
                && !WholeHeadPocketEvidence.hasEnclosedOpening(
                        gray, width, height, head.minX(), head.minY(), head.maxX(), head.maxY(),
                        head.centerX(), head.centerY(), gap);
    }

    /** Two separate thin curves can be merged into one semantic head island. */
    private static boolean rawNestedCurves(
            byte[] gray, int width, int height, Component head, float gap, boolean crossesRule) {
        int threshold = slurInkThreshold(gray, width, height, head, gap);
        int left = Math.max(0, Math.round(head.centerX() - gap * 8)),
                right = Math.min(width - 1, Math.round(head.centerX() + gap * 8));
        int top = Math.max(0, Math.round(head.centerY() - gap * 3)),
                bottom = Math.min(height - 1, Math.round(head.centerY() + gap * 3));
        int w = right - left + 1, h = bottom - top + 1;
        boolean[] rules = new boolean[h];
        for (int y = 0; y < h; y++) {
            int n = 0;
            for (int x = left; x <= right; x++)
                if ((gray[(top + y) * width + x] & 255) <= threshold) n++;
            rules[y] = n >= w * .9f;
        }
        for (int y = 0; y < h; ) {
            int start = y;
            while (y < h && rules[y]) y++;
            if (y - start > Math.max(2, Math.round(gap * .3f)))
                java.util.Arrays.fill(rules, start, y, false);
            if (start == y) y++;
        }
        if (crossesRule) {
            boolean intersectsHead = false;
            for (int y = head.minY(); y <= head.maxY(); y++)
                intersectsHead |= rules[y - top];
            if (!intersectsHead) return false;
        }
        boolean[] seen = new boolean[w * h];
        int[] stack = new int[w * h];
        int proved = 0, totalOverlap = 0, sign = 0;
        for (int origin = 0; origin < seen.length; origin++) {
            int ox = origin % w, oy = origin / w;
            if (seen[origin]
                    || rules[oy]
                    || (gray[(top + oy) * width + left + ox] & 255) > threshold) continue;
            int size = 0;
            stack[size++] = origin;
            seen[origin] = true;
            int minX = w, maxX = -1, minY = h, maxY = -1, overlap = 0;
            int[] counts = new int[w], sums = new int[w], low = new int[w], high = new int[w];
            java.util.Arrays.fill(low, h);
            while (size > 0) {
                int at = stack[--size], x = at % w, y = at / w;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
                counts[x]++;
                sums[x] += y;
                low[x] = Math.min(low[x], y);
                high[x] = Math.max(high[x], y);
                if (x + left >= head.minX()
                        && x + left <= head.maxX()
                        && y + top >= head.minY()
                        && y + top <= head.maxY()) overlap++;
                for (int dy = -1; dy <= 1; dy++)
                    for (int dx = -1; dx <= 1; dx++) {
                        int xx = x + dx, yy = y + dy;
                        if (xx < 0 || xx >= w || yy < 0 || yy >= h || rules[yy]) continue;
                        int next = yy * w + xx;
                        if (!seen[next]
                                && (gray[(top + yy) * width + left + xx] & 255) <= threshold) {
                            seen[next] = true;
                            stack[size++] = next;
                        }
                    }
            }
            if (overlap == 0) continue;
            int span = maxX - minX + 1;
            if (minX == 0
                    || maxX == w - 1
                    || minY == 0
                    || maxY == h - 1
                    || overlap < head.area() * .1f
                    || span < gap * 2
                    || span < (head.maxX() - head.minX() + 1) * (crossesRule ? 1.6f : 1.8f)) return false;
            float[] centers = new float[3];
            int[] bins = new int[3];
            for (int x = minX; x <= maxX; x++) {
                if (counts[x] == 0 || counts[x] > gap * .45f || high[x] - low[x] + 1 != counts[x])
                    return false;
                int bin = Math.min(2, (x - minX) * 3 / span);
                centers[bin] += sums[x] / (float) counts[x];
                bins[bin]++;
            }
            for (int i = 0; i < 3; i++) {
                if (bins[i] == 0) return false;
                centers[i] /= bins[i];
            }
            float bend = centers[1] - (centers[0] + centers[2]) * .5f;
            if (Math.abs(bend) < Math.max(1.25f, gap * .1f)) return false;
            int direction = bend > 0 ? 1 : -1;
            if (sign != 0 && sign != direction) return false;
            sign = direction;
            proved++;
            totalOverlap += overlap;
        }
        return (crossesRule ? proved == 2 : proved >= 2) && totalOverlap >= head.area() * .35f;
    }

    /**
     * A segmentation island can cover only the roundest part of a longer slur. Inspect its complete
     * raw component after removing thin, continuous staff rules.
     */
    private static boolean rawSlurBowl(
            byte[] gray, int width, int height, Component head, float gap) {
        int inkThreshold = slurInkThreshold(gray, width, height, head, gap);
        return rawSlurBowl(gray, width, height, head, gap, inkThreshold, false);
    }

    static boolean rawSlurBowl(
            byte[] gray,
            int width,
            int height,
            Component head,
            float gap,
            int inkThreshold,
            boolean graceConnector) {
        int left = Math.max(0, Math.round(head.centerX() - gap * 2)),
                right = Math.min(width - 1, Math.round(head.centerX() + gap * 2));
        int top = Math.max(0, Math.round(head.centerY() - gap * 1.2f)),
                bottom = Math.min(height - 1, Math.round(head.centerY() + gap * 1.2f));
        int w = right - left + 1, h = bottom - top + 1;
        boolean[] rules = new boolean[h];
        for (int y = 0; y < h; y++) {
            int count = 0;
            for (int x = left; x <= right; x++)
                if ((gray[(top + y) * width + x] & 255) <= inkThreshold) count++;
            rules[y] = count >= w * .9f;
        }
        for (int y = 0; y < h; ) {
            int start = y;
            while (y < h && rules[y]) y++;
            if (y - start > Math.max(2, Math.round(gap * .3f)))
                java.util.Arrays.fill(rules, start, y, false);
            if (y == start) y++;
        }
        boolean[] visited = new boolean[w * h];
        int[] stack = new int[w * h];
        for (int origin = 0; origin < visited.length; origin++) {
            int ox = origin % w, oy = origin / w;
            if (visited[origin]
                    || rules[oy]
                    || (gray[(top + oy) * width + left + ox] & 255) > inkThreshold) continue;
            int size = 0;
            stack[size++] = origin;
            visited[origin] = true;
            int minX = w, maxX = -1, minY = h, maxY = -1, overlap = 0;
            int[] counts = new int[w], sums = new int[w];
            while (size > 0) {
                int at = stack[--size], x = at % w, y = at / w;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
                counts[x]++;
                sums[x] += y;
                if (x + left >= head.minX()
                        && x + left <= head.maxX()
                        && y + top >= head.minY()
                        && y + top <= head.maxY()) overlap++;
                for (int dy = -1; dy <= 1; dy++)
                    for (int dx = -1; dx <= 1; dx++) {
                        int xx = x + dx, yy = y + dy;
                        if (xx < 0 || xx >= w || yy < 0 || yy >= h || rules[yy]) continue;
                        int next = yy * w + xx;
                        if (!visited[next]
                                && (gray[(top + yy) * width + left + xx] & 255) <= inkThreshold) {
                            visited[next] = true;
                            stack[size++] = next;
                        }
                    }
            }
            int span = maxX - minX + 1, rise = maxY - minY + 1;
            if (minX == 0
                    || maxX == w - 1
                    || minY == 0
                    || maxY == h - 1
                    || overlap < head.area() * (graceConnector ? .35f : .55f)
                    || span < gap * (graceConnector ? .9f : 1.25f)
                    || span < (head.maxX() - head.minX() + 1) * 1.5f
                    || rise > gap * 1.2f
                    || span < rise * (graceConnector ? .95f : 1.6f)) continue;
            float[] centers = new float[3];
            int[] bins = new int[3];
            for (int x = minX; x <= maxX; x++)
                if (counts[x] > 0) {
                    int bin = Math.min(2, (x - minX) * 3 / span);
                    centers[bin] += sums[x] / (float) counts[x];
                    bins[bin]++;
                }
            if (bins[0] == 0 || bins[1] == 0 || bins[2] == 0) continue;
            for (int i = 0; i < 3; i++) centers[i] /= bins[i];
            if (graceConnector
                    && centers[1] - (centers[0] + centers[2]) * .5f >= Math.max(1.1f, gap * .10f)
                    && Math.abs(centers[0] - centers[2]) <= gap * .9f) return true;
            // Straight ledger extensions and small intact ovals lack this returning bend.
            // Compact grace slurs can be deeper than a shallow tie. Require a stronger
            // returning bend and closer endpoint heights when admitting that geometry.
            boolean deep = rise > gap * .85f || span < rise * 2.4f;
            float shallowBend =
                    span < gap * 1.4f && Math.abs(centers[0] - centers[2]) < gap * .1f ? .09f : .1f;
            if (Math.abs(centers[1] - (centers[0] + centers[2]) * .5f)
                            >= Math.max(1.25f, gap * (deep ? .25f : shallowBend))
                    && Math.abs(centers[0] - centers[2]) <= gap * (deep ? .4f : .65f)) return true;
        }
        return false;
    }
}
