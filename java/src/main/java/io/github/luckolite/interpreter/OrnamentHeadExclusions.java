// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.StaffHeadAssignment.nearestHeadStaff;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class OrnamentHeadExclusions {
    private OrnamentHeadExclusions() {}

    static boolean isCompleteZigzagOrnamentHead(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            List<Staff> staffs,
            List<Component> heads) {
        if (labels == null
                || gray == null
                || width < 1
                || height < 1
                || (long) width * height != gray.length
                || labels.length != gray.length) return false;
        Staff staff = nearestHeadStaff(staffs, head.centerY());
        if (staff == null) return false;
        float gap = staff.pitchGap;
        if (!(gap >= 4 && gap <= 128)
                || !Float.isFinite(gap)
                || head.maxY() > staff.pitchBottom - gap * 4.5f
                || head.centerY() < staff.pitchBottom - gap * 8
                || head.area() > gap * gap * .9f
                || head.maxX() - head.minX() + 1 > gap * 1.3f
                || head.maxY() - head.minY() + 1 > gap
                || StemAttachmentEvidence.attachedRawStem(gray, width, height, head, gap * .65f, 2, 180) != null)
            return false;
        // The permitted complete glyph may extend beyond either side of the seed.
        int left = Math.round(head.minX() - gap * 3.2f), right = Math.round(head.maxX() + gap * 3.2f);
        int top = Math.round(head.minY() - gap * 1.3f), bottom = Math.round(head.maxY() + gap * 1.3f);
        if (left < 0
                || right >= width
                || top < 0
                || bottom >= height
                || right < left
                || bottom < top
                || (long) (right - left + 1) * (bottom - top + 1) > 65536) return false;
        int w = right - left + 1, h = bottom - top + 1;
        byte[] ink = new byte[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                if ((gray[(top + y) * width + left + x] & 255) < 205) ink[y * w + x] = 5;
        Component glyph = AccidentalRailEvidence.retainSeedConnectedInk(ink, w, h, head, left, top);
        if (glyph == null) return false;
        int span = glyph.maxX() - glyph.minX() + 1, rise = glyph.maxY() - glyph.minY() + 1;
        if (glyph.minX() == 0
                || glyph.maxX() == w - 1
                || glyph.minY() == 0
                || glyph.maxY() == h - 1
                || span < gap * 1.8f
                || span > gap * 3.2f
                || rise < gap * .6f
                || rise > gap * 1.3f) return false;
        int symbol = 0;
        float[] centers = new float[span];
        boolean[] strong = new boolean[4];
        // Whole observed support contributes its measured contrast; faint columns are
        // not required to contain an uninterrupted strict-core centerline.
        for (int x = glyph.minX(); x <= glyph.maxX(); x++) {
            int mass = 0, moment = 0;
            int bin = Math.min(3, (x - glyph.minX()) * 4 / span);
            for (int y = glyph.minY(); y <= glyph.maxY(); y++) {
                if (ink[y * w + x] == 0) continue;
                int at = (top + y) * width + left + x, tone = gray[at] & 255;
                int contrast = 205 - tone;
                mass += contrast;
                moment += contrast * y;
                if (tone < 165) strong[bin] = true;
                if (labels[at] == 5) symbol++;
            }
            if (mass == 0) return false;
            centers[x - glyph.minX()] = moment / (float) mass;
        }
        if (symbol < glyph.area() * .2f) return false;
        for (boolean core : strong) if (!core) return false;
        float[] extremes = {Float.MAX_VALUE, -Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE};
        int[] at = new int[4];
        for (int x = 1; x < span - 1; x++) {
            float value = (centers[x - 1] + centers[x] + centers[x + 1]) / 3;
            int bin = Math.min(3, x * 4 / span);
            if (bin % 2 == 0 ? value < extremes[bin] : value > extremes[bin]) {
                extremes[bin] = value;
                at[bin] = x;
            }
        }
        for (int i = 1; i < 4; i++) if (at[i] - at[i - 1] < gap * .3f) return false;
        if (extremes[1] - extremes[0] < gap * .12f
                || extremes[1] - extremes[2] < gap * .12f
                || extremes[3] - extremes[2] < gap * .12f) return false;
        // A complete measured glyph and a clear separating row replace the old
        // seed-center distance assumption; the principal is still independent.
        Component owner = null;
        for (Component main : heads) {
            if (main == head
                    || main.area() < head.area() * 1.4f
                    || main.maxX() - main.minX() + 1 < gap
                    || main.centerX() < left + glyph.minX()
                    || main.centerX() > left + glyph.maxX()
                    || main.minY() <= top + glyph.maxY() + 1
                    || main.centerY() - (top + glyph.maxY()) > gap * 7
                    || nearestHeadStaff(staffs, main.centerY()) != staff) continue;
            boolean separated = false;
            for (int y = top + glyph.maxY() + 1; y < main.minY(); y++) {
                boolean clear = true;
                for (int x = Math.max(main.minX(), left + glyph.minX());
                        x <= Math.min(main.maxX(), left + glyph.maxX());
                        x++)
                    if ((gray[y * width + x] & 255) < 205) {
                        clear = false;
                        break;
                    }
                if (clear) {
                    separated = true;
                    break;
                }
            }
            if (!separated) continue;
            if (owner != null) return false;
            owner = main;
        }
        return owner != null;
    }

    static boolean unsupportedDefaultQuarter(byte[] labels, byte[] prepared, byte[] source,
            int width, int height, Component head, Staff staff, float gap) {
        if (waveRibbonHead(labels, prepared, width, height, head, staff, gap)) return true;
        var frame = staff.provedContinuation;
        return frame != null && frame.continuationSuffixOnly && head.centerX() >= frame.continuationStart
                && head.centerX() <= frame.continuationEnd && RasterEvidence.sameRaster(source, prepared) && source != prepared
                && attachedRawStem(source, width, height, head, gap) == null
                && attachedRawStem(prepared, width, height, head, gap) == null
                && !FilledHeadContours.printedFilledOval(source, width, head, gap)
                && !FilledHeadContours.printedFilledOval(prepared, width, head, gap);
    }

    private static boolean waveRibbonHead(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff staff, float gap) {
        return gray != null && gap >= 7 && gap <= 32
                && head.centerY() >= staff.top - gap * .3f && head.centerY() <= staff.bottom + gap * .3f
                && head.maxX() - head.minX() + 1 <= gap * 1.8f
                && head.maxY() - head.minY() + 1 <= gap * 1.15f
                && WaveGlissDetector.ownsInterior(labels, gray, width, height,
                        head.minX(), head.minY(), head.maxX(), head.maxY(), head.area(), gap)
                && attachedRawStem(gray, width, height, head, gap) == null;
    }

    static boolean isStrictZigzagOrnamentHead(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            List<Staff> staffs,
            List<Component> heads) {
        if (gray == null) return false;
        Staff staff = nearestHeadStaff(staffs, head.centerY());
        if (staff == null) return false;
        float gap = staff.pitchGap;
        if (head.maxY() > staff.pitchBottom - gap * 4.5f
                || head.centerY() < staff.pitchBottom - gap * 8
                || head.area() > gap * gap * .9f
                || head.maxX() - head.minX() + 1 > gap * 1.3f
                || head.maxY() - head.minY() + 1 > gap
                || StemAttachmentEvidence.attachedRawStem(gray, width, height, head, gap * .65f, 2, 180) != null)
            return false;
        boolean owner = false;
        for (Component main : heads)
            if (main != head
                    && main.area() >= head.area() * 1.4f
                    && main.maxX() - main.minX() + 1 >= gap
                    && Math.abs(main.centerX() - head.centerX()) < gap
                    && main.centerY() - head.centerY() >= gap * 2
                    && main.centerY() - head.centerY() <= gap * 7
                    && nearestHeadStaff(staffs, main.centerY()) == staff) {
                owner = true;
                break;
            }
        if (!owner) return false;
        int left = Math.round(head.minX() - gap * 1.4f), right = Math.round(head.maxX() + gap * .8f);
        int top = Math.round(head.minY() - gap * .3f), bottom = Math.round(head.maxY() + gap * .3f);
        if (left < 0 || right >= width || top < 0 || bottom >= height) return false;
        int w = right - left + 1, h = bottom - top + 1;
        byte[] ink = new byte[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                if ((gray[(top + y) * width + left + x] & 255) < 205) ink[y * w + x] = 5;
        Component glyph = AccidentalRailEvidence.retainSeedConnectedInk(ink, w, h, head, left, top);
        if (glyph == null) return false;
        int span = glyph.maxX() - glyph.minX() + 1, rise = glyph.maxY() - glyph.minY() + 1, symbol = 0;
        if (glyph.minX() == 0
                || glyph.maxX() == w - 1
                || glyph.minY() == 0
                || glyph.maxY() == h - 1
                || span < gap * 1.8f
                || span > gap * 3.2f
                || rise < gap * .6f
                || rise > gap * 1.3f) return false;
        float[] centers = new float[w];
        java.util.Arrays.fill(centers, Float.NaN);
        int first = w, last = -1;
        for (int x = glyph.minX(); x <= glyph.maxX(); x++) {
            int count = 0, sum = 0, runs = 0;
            boolean previous = false;
            for (int y = glyph.minY(); y <= glyph.maxY(); y++) {
                if (ink[y * w + x] != 0 && labels[(top + y) * width + left + x] == 5) symbol++;
                boolean dark =
                        ink[y * w + x] != 0 && (gray[(top + y) * width + left + x] & 255) < 165;
                if (dark) {
                    count++;
                    sum += y;
                    if (!previous) runs++;
                }
                previous = dark;
            }
            if (runs > 1) return false;
            if (count > 0) {
                centers[x] = sum / (float) count;
                first = Math.min(first, x);
                last = x;
            }
        }
        if (symbol < glyph.area() * .2f || last - first + 1 < gap * 1.4f) return false;
        float[] extremes = {Float.MAX_VALUE, -Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE};
        int[] at = new int[4];
        for (int x = first + 1; x < last; x++) {
            if (!Float.isFinite(centers[x - 1] + centers[x] + centers[x + 1])) return false;
            float value = (centers[x - 1] + centers[x] + centers[x + 1]) / 3;
            int bin = Math.min(3, (x - first) * 4 / (last - first + 1));
            if (bin % 2 == 0 ? value < extremes[bin] : value > extremes[bin]) {
                extremes[bin] = value;
                at[bin] = x;
            }
        }
        for (int i = 1; i < 4; i++) if (at[i] - at[i - 1] < gap * .3f) return false;
        return extremes[1] - extremes[0] >= gap * .12f
                && extremes[1] - extremes[2] >= gap * .12f
                && extremes[3] - extremes[2] >= gap * .12f;
    }

    /** A tall detached count above a fully capped multimeasure-rest bar. */
    static boolean isHeavyRestCount(
            byte[] gray, int width, int height, Component head, Staff staff) {
        if (gray == null) return false;
        float gap = staff.pitchGap, top = staff.pitchBottom - gap * 4;
        if (head.maxY() >= top - gap * .1f || head.centerY() < top - gap * 3.5f) return false;
        boolean countShape = false;
        for (PrintedTempoInk glyph :
                PrintedTempoInk.scanCompleteComponents(
                        gray,
                        width,
                        height,
                        Math.round(head.centerX() - gap * 2.5f),
                        Math.round(head.centerX() + gap * 2.5f),
                        Math.round(top - gap * 4),
                        Math.round(top))) {
            if (head.centerX() < glyph.left
                    || head.centerX() > glyph.right
                    || head.centerY() < glyph.top
                    || head.centerY() > glyph.bottom) continue;
            if (glyph.height() > gap * 1.3f
                    && glyph.height() < gap * 3.3f
                    && glyph.width() > gap * .4f
                    && glyph.width() < glyph.height() * .95f) countShape = true;
        }
        if (!countShape) return false;
        int[] stem = attachedRawStem(gray, width, height, head, gap);
        if (stem != null && Math.abs(stem[1] - head.centerY()) > gap * 2) return false;
        for (int y = Math.max(0, Math.round(staff.pitchBottom - gap * 2.7f));
                y <= Math.min(height - 1, Math.round(staff.pitchBottom - gap * 1.3f));
                y++)
            if (heavyRestBarAtRow(gray, width, height, Math.round(head.centerX()), y, gap))
                return true;
        return false;
    }

    /** A small semantic oval can lie entirely inside a thick ending barline. */
    static boolean isThickBarlineHead(
            byte[] gray, int width, int height, Component head, List<Staff> staffs) {
        if (gray == null) return false;
        Staff staff = nearestHeadStaff(staffs, head.centerY());
        if (staff == null) return false;
        float gap = staff.pitchGap, top = staff.pitchBottom - gap * 4, bottom = staff.pitchBottom;
        if (TieBarlineCorner.matches(
                gray,
                width,
                height,
                head.minX(),
                head.maxX(),
                head.minY(),
                head.maxY(),
                head.centerX(),
                head.centerY(),
                top,
                bottom,
                gap)) return true;
        if (head.minY() < top || head.maxY() > bottom || head.maxX() - head.minX() + 1 > gap * .85f)
            return false;
        int cx = Math.round(head.centerX()),
                first = Math.round(top + gap * .2f),
                last = Math.round(bottom - gap * .2f);
        if (cx < 0 || cx >= width || first < 0 || last >= height) return false;
        int minLeft = width, maxLeft = -1, minRight = width, maxRight = -1, rows = 0;
        for (int y = first; y <= last; y++) {
            float ruleDistance = Math.abs((y - top) / gap - Math.round((y - top) / gap)) * gap;
            if (ruleDistance < gap * .18f) continue;
            if ((gray[y * width + cx] & 255) >= 165) return false;
            int left = cx, right = cx;
            while (left > 0 && (gray[y * width + left - 1] & 255) < 165) left--;
            while (right + 1 < width && (gray[y * width + right + 1] & 255) < 165) right++;
            int span = right - left + 1;
            if (span < gap * .25f || span > gap * .85f) return false;
            minLeft = Math.min(minLeft, left);
            maxLeft = Math.max(maxLeft, left);
            minRight = Math.min(minRight, right);
            maxRight = Math.max(maxRight, right);
            rows++;
        }
        int tolerance = Math.max(1, Math.round(gap * .12f));
        if (rows < gap
                || maxLeft - minLeft > tolerance
                || maxRight - minRight > tolerance
                || head.minX() < minLeft - 1
                || head.maxX() > maxRight + 1) return false;
        // A true head protrudes from its stem; a plain bar ends at the outer staff rules.
        for (int y : new int[] {Math.round(top - gap * .3f), Math.round(bottom + gap * .3f)}) {
            if (y < 0 || y >= height || (gray[y * width + cx] & 255) < 165) return false;
        }
        return true;
    }

    /** A whole-measure rest hangs as a filled rectangle below the second rule. */
    static boolean isWholeMeasureRestHead(
            byte[] gray, int width, int height, Component head, List<Staff> staffs) {
        if (gray == null) return false;
        Staff staff = nearestHeadStaff(staffs, head.centerY());
        if (staff == null) return false;
        float gap = staff.pitchGap, rule = staff.pitchBottom - gap * 3;
        if (head.centerY() < rule + gap * .12f
                || head.centerY() > rule + gap * .7f
                || attachedRawStem(gray, width, height, head, gap) != null) return false;
        int cx = Math.round(head.centerX()), start = Math.max(0, Math.round(rule + gap * .15f));
        int end = Math.min(height - 1, Math.round(rule + gap * .8f));
        // The antialiased edge of the second staff rule may extend into the
        // nominal body band. Skip only rows that continue past both shoulders.
        int leftShoulder = cx - Math.round(gap * 1.05f);
        int rightShoulder = cx + Math.round(gap * 1.05f);
        int proposedStart = start;
        while (start <= end && start <= rule + gap * .28f
                && leftShoulder >= 0 && rightShoulder < width
                && continuousRestRule(gray, width, start, leftShoulder, rightShoulder)) start++;
        if (start > end) return false;
        float headJoinLimit = start > proposedStart ? .38f : .25f;
        int minX = width, maxX = -1, first = -1, last = -1;
        int[] lefts = new int[end - start + 1], rights = new int[end - start + 1];
        java.util.Arrays.fill(lefts, -1);
        for (int y = start; y <= end; y++) {
            if ((gray[y * width + cx] & 255) >= 180) continue;
            int left = cx, right = cx;
            while (left > 0 && (gray[y * width + left - 1] & 255) < 180) left--;
            while (right + 1 < width && (gray[y * width + right + 1] & 255) < 180) right++;
            if (right - left + 1 > gap * 1.8f) return false;
            lefts[y - start] = left;
            rights[y - start] = right;
            minX = Math.min(minX, left);
            maxX = Math.max(maxX, right);
            if (first < 0) first = y;
            last = y;
        }
        int w = maxX - minX + 1, h = last - first + 1;
        if (first < 0
                || first > rule + gap * headJoinLimit
                || last >= end
                || w < gap * .9f
                || h < gap * .3f
                || h > gap * .65f) return false;
        int tolerance = Math.max(1, Math.round(gap * .1f));
        for (int y = first; y <= last; y++) {
            int left = lefts[y - start], right = rights[y - start];
            if (left < 0 || left - minX > tolerance || maxX - right > tolerance) return false;
        }
        Component block =
                new Component(
                        w * h, minX, maxX, first, last, (minX + maxX) * .5f, (first + last) * .5f);
        if (attachedRawStem(gray, width, height, block, gap) != null) return false;
        // The supporting staff rule must continue on both sides of the block.
        int lineY = Math.round(rule), support = 0;
        for (int side : new int[] {-1, 1}) {
            int x = Math.round((side < 0 ? minX : maxX) + side * gap * .5f);
            if (x < 0 || x >= width) continue;
            for (int y = Math.max(0, lineY - 2); y <= Math.min(height - 1, lineY + 2); y++)
                if ((gray[y * width + x] & 255) < 180) {
                    support++;
                    break;
                }
        }
        return support == 2;
    }

    private static boolean continuousRestRule(byte[] gray, int width, int y, int left, int right) {
        for (int x = left; x <= right; x++) if ((gray[y * width + x] & 255) >= 180) return false;
        return true;
    }

    /**
     * A compact prediction inside the thick centre of a two-capped multimeasure rest. Both end caps
     * must extend beyond both edges of the horizontal band.
     */
    static boolean isHeavyRestBarFragment(
            byte[] gray, int width, int height, Component head, List<Staff> staffs) {
        if (gray == null) return false;
        Staff staff = nearestHeadStaff(staffs, head.centerY());
        if (staff == null) return false;
        float gap = staff.pitchGap;
        if (Math.abs(head.centerY() - (staff.pitchBottom - gap * 2)) > gap * .7f) return false;
        boolean compact =
                head.maxX() - head.minX() + 1 <= gap * .8f
                        && head.maxY() - head.minY() + 1 <= gap * 1.25f
                        && head.area() <= gap * gap * .4f;
        // Reuse the existing protective small-head shaft witness. A genuine interior shaft
        // cannot become an intrinsic plate fragment merely because its oval overlaps a rest.
        for (int y = head.minY(); y <= head.maxY(); y++)
            if (compact
                            && heavyRestBarAtRow(
                                    gray, width, height, Math.round(head.centerX()), y, gap, head)
                    || countedRestBodyAtRow(gray, width, height, head, y, staff)) return true;
        return false;
    }

    /** A readable count corroborates shorter H-rests and larger mask islands in their band. */
    private static boolean countedRestBodyAtRow(
            byte[] gray, int width, int height, Component head, int y, Staff staff) {
        float gap = staff.pitchGap;
        int x = Math.round(head.centerX());
        if (head.maxY() - head.minY() + 1 > gap * 1.2f || (gray[y * width + x] & 255) >= 165)
            return false;
        int left = x, right = x;
        while (left > 0 && (gray[y * width + left - 1] & 255) < 165) left--;
        while (right + 1 < width && (gray[y * width + right + 1] & 255) < 165) right++;
        if (right - left < gap * 4 || right - left > gap * 60) return false;
        int top = y, bottom = y;
        while (top > 0 && restBandRow(gray, width, left, right, top - 1)) top--;
        while (bottom + 1 < height && restBandRow(gray, width, left, right, bottom + 1)) bottom++;
        if (bottom - top + 1 < gap * .35f
                || bottom - top + 1 > gap * 1.2f
                || head.minX() < left
                || head.maxX() > right
                || head.minY() < top - gap * .2f
                || head.maxY() > bottom + gap * .2f
                || !restEndCap(gray, width, height, left, top, bottom, gap)
                || !restEndCap(gray, width, height, right, top, bottom, gap)
                || interiorRestBandShaft(gray, width, height, head, left, right, top, bottom, gap))
            return false;
        float staffTop = staff.pitchBottom - gap * 4;
        MeasureRegion region =
                new MeasureRegion(
                        Math.max(0, (left - gap) / width),
                        Math.min(1, (right + gap) / width),
                        Math.max(0, (staffTop - gap * 2) / height),
                        Math.min(1, (staff.pitchBottom + gap * 2) / height));
        var count =
                MultiMeasureRestDetector.standaloneCount(
                        gray,
                        width,
                        height,
                        new MultiMeasureRestDetector.RestBarCandidate(0, region));
        return count != null
                && count.bottom() * height < staffTop
                && Math.abs((count.left() + count.right()) * .5f * width - (left + right) * .5f)
                        < gap;
    }

    private static boolean heavyRestBarAtRow(
            byte[] gray, int width, int height, int x, int y, float gap) {
        return heavyRestBarAtRow(gray, width, height, x, y, gap, null);
    }

    private static boolean heavyRestBarAtRow(
            byte[] gray, int width, int height, int x, int y, float gap, Component head) {
        // A thin staff rule can run through the centre of the thick rest. Inspect
        // the predicted fragment's rows so that rule cannot hide the end caps.
        if ((gray[y * width + x] & 255) >= 165) return false;
        int left = x, right = x;
        while (left > 0 && (gray[y * width + left - 1] & 255) < 165) left--;
        while (right + 1 < width && (gray[y * width + right + 1] & 255) < 165) right++;
        if (right - left < gap * 6) return false;
        int top = y, bottom = y;
        while (top > 0 && restBandRow(gray, width, left, right, top - 1)) top--;
        while (bottom + 1 < height && restBandRow(gray, width, left, right, bottom + 1)) bottom++;
        int thick = bottom - top + 1;
        if (thick < gap * .35f
                || thick > gap * 1.2f
                || interiorRestBandShaft(gray, width, height, head, left, right, top, bottom, gap))
            return false;
        return restEndCap(gray, width, height, left, top, bottom, gap)
                && restEndCap(gray, width, height, right, top, bottom, gap);
    }

    /** Select only eligible interior shafts before reducing competing columns by length. */
    private static boolean interiorRestBandShaft(
            byte[] gray,
            int width,
            int height,
            Component head,
            int left,
            int right,
            int top,
            int bottom,
            float gap) {
        if (head == null) return false;
        float protectiveGap = gap * .65f;
        return StemAttachmentEvidence.attachedRawStem(
                        gray,
                        width,
                        height,
                        head,
                        protectiveGap,
                        Math.max(1, Math.round(protectiveGap * .16f)),
                        170,
                        9,
                        new int[] {left, right, top, bottom, Math.max(2, Math.round(gap * .25f))})
                != null;
    }

    /** A null band preserves the legacy unfiltered shaft contract. */
    private static boolean eligibleRestBandShaft(int[] band, int x, int end, int direction) {
        return band == null
                || x > band[0] + band[4]
                        && x < band[1] - band[4]
                        && (direction < 0 ? end < band[2] : end > band[3]);
    }

    private static boolean restBandRow(byte[] gray, int width, int left, int right, int y) {
        for (int i = 1; i <= 5; i++)
            if ((gray[y * width + left + (right - left) * i / 6] & 255) >= 165) return false;
        return true;
    }

    private static boolean restEndCap(
            byte[] gray, int width, int height, int edge, int top, int bottom, float gap) {
        int margin = Math.max(2, Math.round(gap * .4f));
        if (top - margin < 0 || bottom + margin >= height) return false;
        for (int x = Math.max(0, Math.round(edge - gap * .25f));
                x <= Math.min(width - 1, Math.round(edge + gap * .25f));
                x++) {
            boolean solid = true;
            for (int y = top - margin; y <= bottom + margin; y++)
                if ((gray[y * width + x] & 255) >= 165) {
                    solid = false;
                    break;
                }
            if (solid) return true;
        }
        return false;
    }

    /**
     * Remove only complete upright double-bowl text from geometric head vetoes. Other header
     * removals retain their original geometry to avoid turning partial numeral stems into new
     * barlines.
     */
    static byte[] normalizeTextGeometry(
            byte[] labels, byte[] gray, int width, int height, List<MeasureRegion> measures) {
        if (labels == null
                || gray == null
                || labels.length != (long) width * height
                || gray.length != labels.length
                || measures == null
                || measures.isEmpty()) return labels;
        List<Staff> staffs = PrintedStaffDiscovery.findStaffs(labels, gray, width, height, measures);
        byte[] result = labels;
        for (Component head :
                ComponentExtraction.findComponents(labels, width, height, OmrMeasurePostProcessor.NOTEHEAD)) {
            int[] bounds = uprightTextBowlBounds(gray, width, height, head, staffs);
            if (bounds == null) continue;
            for (int y = bounds[2]; y <= bounds[3]; y++)
                for (int x = bounds[0]; x <= bounds[1]; x++) {
                    int at = y * width + x;
                    if (result[at] != OmrMeasurePostProcessor.NOTEHEAD) continue;
                    if (result == labels) result = labels.clone();
                    result[at] = 0;
                }
        }
        return result;
    }

    /** Complete upright text with two vertically elongated counters is not a note oval. */
    static int[] uprightTextBowlBounds(
            byte[] gray, int width, int height, Component head, List<Staff> staffs) {
        if (gray == null) return null;
        Staff staff = nearestHeadStaff(staffs, head.centerY());
        if (staff == null) return null;
        float gap = staff.pitchGap;
        if (head.maxX() - head.minX() + 1 > gap * 1.6f || head.maxY() - head.minY() + 1 > gap * 2.5f)
            return null;
        for (PrintedTempoInk glyph :
                PrintedTempoInk.scanCompleteComponents(
                        gray,
                        width,
                        height,
                        Math.round(head.minX() - gap),
                        Math.round(head.maxX() + gap),
                        Math.round(head.minY() - gap * 2),
                        Math.round(head.maxY() + gap * 2))) {
            int w = glyph.width(), h = glyph.height();
            if (head.centerX() < glyph.left
                    || head.centerX() > glyph.right
                    || head.centerY() < glyph.top
                    || head.centerY() > glyph.bottom
                    || w < gap * .7f
                    || w > gap * 1.5f
                    || h < gap * 1.3f
                    || h > gap * 2.5f
                    || h < w * 1.3f
                    || h > w * 2.2f
                    || glyph.area < w * h * .25f
                    || glyph.area > w * h * .85f) continue;
            byte[] white = new byte[w * h];
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++)
                    if ((gray[(glyph.top + y) * width + glyph.left + x] & 255) >= 155)
                        white[y * w + x] = 1;
            List<Component> holes = new ArrayList<>();
            for (Component c : ComponentExtraction.findComponents(white, w, h, (byte) 1)) {
                if (c.minX() == 0 || c.minY() == 0 || c.maxX() == w - 1 || c.maxY() == h - 1) continue;
                if (c.area() >= Math.max(3, Math.round(gap * gap * .025f))) holes.add(c);
            }
            if (holes.size() != 2) continue;
            holes.sort(Comparator.comparingDouble(c -> c.centerY()));
            Component upper = holes.get(0), lower = holes.get(1);
            boolean upright = true;
            for (Component c : holes) {
                int cw = c.maxX() - c.minX() + 1, ch = c.maxY() - c.minY() + 1;
                upright &=
                        cw >= gap * .12f
                                && ch >= gap * .22f
                                && cw <= ch * 1.25f
                                && ch <= h * .45f
                                && c.area() >= glyph.area * .07f;
            }
            if (!upright
                    || Math.abs(upper.centerX() - lower.centerX()) > w * .25f
                    || upper.centerY() > h * .45f
                    || lower.centerY() < h * .55f
                    || lower.minY() - upper.maxY() < gap * .15f
                    || lower.minY() - upper.maxY() > gap * .9f
                    || upper.area() + lower.area() < glyph.area * .18f) continue;
            return new int[] {glyph.left, glyph.right, glyph.top, glyph.bottom};
        }
        return null;
    }

    /** Small baseline-aligned lettering with a dotted ascender is not a group of note ovals. */
    static int[] staffTextBounds(
            byte[] gray, int width, int height, Component head, List<Staff> staffs) {
        if (gray == null) return null;
        Staff staff = nearestHeadStaff(staffs, head.centerY());
        if (staff == null) return null;
        float gap = staff.pitchGap;
        if (head.maxX() - head.minX() + 1 > gap * 1.4f
                || head.maxY() - head.minY() + 1 > gap * .85f
                || attachedRawStem(gray, width, height, head, gap) != null) return null;
        int left = Math.max(0, Math.round(head.centerX() - gap * 3)),
                right = Math.min(width - 1, Math.round(head.centerX() + gap * 3));
        for (int baseline = Math.round(head.centerY());
                baseline <= Math.round(head.centerY() + gap * .75f);
                baseline++) {
            if (baseline < 0 || baseline >= height) continue;
            int ink = 0;
            for (int x = left; x <= right; x++) if ((gray[baseline * width + x] & 255) < 155) ink++;
            if (ink < (right - left + 1) * .9f) continue;
            // The final row is the notation rule; a one-pixel white margin keeps the
            // original glyph edges complete after removing that rule.
            int top = Math.max(0, Math.round(baseline - gap * 1.2f)),
                    rw = right - left + 1,
                    rh = baseline - top + 1;
            byte[] patch = new byte[rw * rh];
            java.util.Arrays.fill(patch, (byte) 255);
            for (int y = top; y < baseline; y++)
                for (int x = left; x <= right; x++)
                    patch[(y - top) * rw + x - left] = gray[y * width + x];
            List<PrintedTempoInk> glyphs = PrintedTempoInk.scanCompleteComponents(patch, rw, rh, 0, rw - 1, 0, rh - 1);
            List<PrintedTempoInk> bodies = new ArrayList<>();
            for (PrintedTempoInk c : glyphs)
                if (c.height() > gap * .4f
                        && c.height() < gap * 1.1f
                        && c.width() > gap * .1f
                        && c.width() < gap * .85f
                        && baseline - (c.bottom + top) < gap * .22f) bodies.add(c);
            bodies.sort(Comparator.comparingInt(c -> c.left));
            for (int start = 0; start < bodies.size(); start++) {
                List<PrintedTempoInk> word = new ArrayList<>();
                word.add(bodies.get(start));
                for (int i = start + 1; i < bodies.size(); i++) {
                    PrintedTempoInk last = word.get(word.size() - 1), next = bodies.get(i);
                    if (next.left - last.right > gap * .5f) break;
                    word.add(next);
                }
                if (word.size() < 3) continue;
                boolean dotted = false, ascender = false, contains = false;
                for (PrintedTempoInk c : word) {
                    contains |=
                            head.centerX() >= c.left + left - gap * .1f
                                    && head.centerX() <= c.right + left + gap * .1f;
                    ascender |= c.height() > gap * .7f && c.width() < gap * .5f;
                    if (c.width() > gap * .4f) continue;
                    for (PrintedTempoInk dot : glyphs)
                        if (dot.height() >= 1
                                && dot.height() < gap * .3f
                                && dot.width() < gap * .3f
                                && dot.area >= 2
                                && dot.bottom < c.top
                                && c.top - dot.bottom < gap * .4f
                                && Math.abs((dot.left + dot.right) - (c.left + c.right))
                                        < gap * .3f) dotted = true;
                }
                if (dotted && ascender && contains)
                    return new int[] {
                        word.get(0).left + left,
                        word.get(word.size() - 1).right + left,
                        top,
                        baseline - 1
                    };
            }
        }
        return null;
    }

    /** A small isolated beat symbol can be separated from its equation by the staff. */
    static boolean isDetachedTempoUnit(
            byte[] gray, int width, int height, Component head, Staff staff) {
        float gap = staff.pitchGap, top = staff.pitchBottom - 4 * gap;
        if (head.maxY() >= top
                || head.minY() < top - 3 * gap
                || head.maxX() - head.minX() + 1 > gap * .9f
                || head.maxY() - head.minY() + 1 > gap * .75f) return false;
        boolean smallBeat = false;
        for (PrintedTempoInk glyph :
                PrintedTempoInk.scanCompleteComponents(
                        gray,
                        width,
                        height,
                        Math.round(head.minX() - gap),
                        Math.round(head.maxX() + gap),
                        Math.round(head.minY() - 3 * gap),
                        Math.round(head.maxY() + gap * .3f))) {
            if (glyph.left > head.centerX()
                    || glyph.right < head.centerX()
                    || glyph.bottom < head.centerY()
                    || glyph.width() > gap * .95f
                    || glyph.height() < gap * 1.3f
                    || glyph.height() > gap * 2.8f
                    || glyph.top > head.minY() - gap * .7f
                    || glyph.bottom > head.maxY() + gap * .2f) continue;
            int[] stem = attachedRawStem(gray, width, height, head, gap * .5f);
            if (stem != null && stem[1] < head.minY() - gap * .7f) smallBeat = true;
        }
        if (!smallBeat) return false;
        List<PrintedTempoInk> ink =
                PrintedTempoInk.scanCompleteComponents(
                        gray,
                        width,
                        height,
                        Math.round(head.maxX() - gap * .2f),
                        Math.round(head.maxX() + gap * 7),
                        Math.round(staff.pitchBottom + gap * .3f),
                        Math.round(staff.pitchBottom + gap * 3.5f));
        for (PrintedTempoInk upper : ink)
            for (PrintedTempoInk lower : ink) {
                if (upper.top >= lower.top
                        || upper.width() < gap * .5f
                        || upper.width() > gap * 1.6f
                        || lower.width() < gap * .5f
                        || lower.width() > gap * 1.6f
                        || upper.height() > gap * .35f
                        || lower.height() > gap * .35f
                        || upper.area < upper.width() * upper.height() * .7f
                        || lower.area < lower.width() * lower.height() * .7f
                        || Math.abs(upper.left - lower.left) > gap * .15f
                        || Math.abs(upper.right - lower.right) > gap * .2f
                        || lower.top - upper.bottom < gap * .08f
                        || lower.top - upper.bottom > gap * .5f
                        || lower.bottom - upper.top > gap
                        || upper.left - head.maxX() > gap * 1.5f) continue;
                List<PrintedTempoInk> digits = new ArrayList<>();
                for (PrintedTempoInk text : ink)
                    if (text.left > lower.right + gap * .15f
                            && text.left < lower.right + gap * 4.5f
                            && text.height() > gap * .9f
                            && text.height() < gap * 2.3f
                            && text.width() > gap * .3f
                            && text.width() < gap * 1.5f
                            && text.area > gap * gap * .18f
                            && text.top < upper.top
                            && text.bottom >= lower.bottom) digits.add(text);
                digits.sort(Comparator.comparingInt(c -> c.left));
                if (digits.size() < 2
                        || digits.size() > 3
                        || digits.get(0).left > lower.right + gap * 1.5f) continue;
                boolean aligned = true;
                for (int i = 1; i < digits.size(); i++) {
                    PrintedTempoInk a = digits.get(i - 1), b = digits.get(i);
                    aligned &=
                            b.left > a.right
                                    && b.left - a.right < gap * .75f
                                    && Math.abs(a.top - b.top) < gap * .2f
                                    && Math.abs(a.bottom - b.bottom) < gap * .2f;
                }
                if (aligned) return true;
            }
        return false;
    }
}
