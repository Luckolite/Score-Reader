// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.FilledHeadContours.filledThirdCore;
import static io.github.luckolite.interpreter.FilledHeadContours.printedFilledOval;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.UpperLedgerChains.localLedgerContrast;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.List;

final class CompactLedgerSteps {
    private CompactLedgerSteps() {}

    private static Component clippedSecond(byte[] labels, int width, Component part,
            float bottom, float pitchGap, float gap) {
        int step = Math.round((bottom - part.centerY()) * 2 / pitchGap);
        float target = bottom - step * .5f * pitchGap;
        int lo = Math.max(part.minY(), Math.round(target - gap * .55f));
        int hi = Math.min(part.maxY(), Math.round(target + gap * .55f));
        return lo < hi ? ComponentExtraction.componentSlice(labels, width, part, lo, hi) : null;
    }

    // The outside of a first ledger may extend the low head beyond the pitch
    // rounding boundary. Anchor its pair to the staff only when the short rule,
    // both filled heads and their common shaft survive in both images.
    static StemmedPair firstLedgerSeconds(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component parent, float bottom, float gap) {
        int span = parent.maxX() - parent.minX() + 1, depth = parent.maxY() - parent.minY() + 1;
        if (gap < 12 || gap > 24 || span < 2.2f * gap || span > 3 * gap
                || depth < 1.86f * gap || depth > 2.2f * gap
                || Math.abs(parent.minY() - bottom) > .25f * gap
                || !sameRaster(gray, raw) || gray == raw || !sameRaster(gray, labels)
                || parent.minX() < gap || parent.maxX() >= width - gap
                || parent.maxY() + 2 * gap >= height || parent.minY() < gap) return null;
        int seam = (parent.minX() + parent.maxX()) / 2;
        boolean up = seamStem(labels, gray, raw, width, height, seam, parent.minY(), parent.maxY(), gap, -1, false);
        boolean down = seamStem(labels, gray, raw, width, height, seam, parent.minY(), parent.maxY(), gap, 1, false);
        if (up == down) return null;
        int reach = Math.round(.2f * gap), length = Math.round(.82f * gap);
        boolean labelled = false;
        for (int x = seam - reach; x <= seam + reach; x++) {
            int hits = 0;
            for (int i = 1; i <= length; i++) {
                int at = (up ? parent.minY() - i : parent.maxY() + i) * width + x;
                if (labels[at] == OmrMeasurePostProcessor.STEM_OR_REST
                        && (gray[at] & 255) < 165 && (raw[at] & 255) < 165) hits++;
            }
            if (hits >= (up ? .4f : .8f) * length) labelled = true;
        }
        if (!labelled) return null;
        Component left = horizontalHeadSlice(labels, width, parent, parent.minX(), seam);
        Component right = horizontalHeadSlice(labels, width, parent, seam + 1, parent.maxX());
        if (left == null || right == null || left.area() + right.area() != parent.area()
                || Math.abs(right.centerY() - bottom - gap * .5f) > .22f * gap
                || Math.abs(left.centerY() - bottom - gap * 1.2f) > .25f * gap) return null;
        int probe = Math.round(.35f * gap);
        boolean rule = false;
        for (int y = Math.round(bottom + gap); y <= Math.round(bottom + 1.45f * gap); y++) {
            int hits = 0;
            for (int x = parent.minX() - probe; x < parent.minX(); x++)
                if (localLedgerContrast(gray, width, x, y, probe)
                        && localLedgerContrast(raw, width, x, y, probe)) hits++;
            if (hits >= .65f * probe && Math.abs(y - left.centerY()) <= gap * .2f
                    && !localLedgerContrast(gray, width, parent.minX() - 2 * probe, y, probe)
                    && !localLedgerContrast(raw, width, parent.minX() - 2 * probe, y, probe)) rule = true;
        }
        if (!rule) return null;
        left = ComponentExtraction.componentSlice(labels, width, left, Math.max(left.minY(), Math.round(bottom + .45f * gap)),
                Math.min(left.maxY(), Math.round(bottom + 1.55f * gap)));
        right = clippedSecond(labels, width, right, bottom, gap, gap);
        if (left == null || right == null || left.centerY() - right.centerY() < gap * .35f
                || left.centerY() - right.centerY() > gap * .8f
                || PrintedPitchSteps.printedPitchStep(gray, width, height, left, bottom, gap) != -2
                || PrintedPitchSteps.printedPitchStep(gray, width, height, right, bottom, gap) != -1) return null;
        for (var part : List.of(left, right))
            if (!filledThirdCore(labels, gray, width, part, gap) || !filledThirdCore(labels, raw, width, part, gap)
                    || !printedFilledOval(gray, width, part, gap) || !printedFilledOval(raw, width, part, gap)
                    || MergedHeadGroups.hasRawUnisonHollowCore(raw, width, height, part)) return null;
        return new StemmedPair(List.of(left, right), up ? 1 : -1);
    }

    /** The merged mask can include ink above a displaced pair. Trim only to the local pitch grid,
     * then require two filled source ovals and a common stem at their shared seam. */
    /** Compact engraving can put successive ledger rules closer together
     * than the staff spacing. Count the actual rules along a labelled shaft. */
    // A nearby caption can touch the head. Require the labelled stem all
    // the way to a beam and independently resolve both short ledger lines.
    static boolean ledgerRunInk(byte[] labels, byte[] ink, int w, int h, int x, int y, float gap) {
        if (gap < 8 || gap > 24 || x < 2 * gap || x + 2 * gap >= w
                || y < 6 * gap || y + gap >= h) return false;
        int radius = Math.round(.52f * gap);
        for (int i = 0; i < 2; i++) {
            boolean rule = false;
            for (int row = Math.round(y - (i + .77f) * gap); row <= y - (i + .34f) * gap; row++) {
                if (RasterEvidence.grayInk(ink, w, x - radius, x + radius, row, row, 155) < .91f * (2 * radius + 1))
                    continue;
                int edge = Math.round(.95f * gap);
                if ((ink[row*w+x-edge] & 255) >= 160 && (ink[row*w+x+edge] & 255) >= 160) {
                    rule = true;
                    break;
                }
            }
            if (!rule) return false;
        }
        int shaft = 0, missing = 0, thick = 0;
        for (int dy = radius; dy <= 5.5f * gap; dy++) {
            int row = y - dy;
            boolean stem = false;
            for (int dx = 0; dx <= .78f * gap; dx++) {
                int at = row*w + x + dx;
                if (labels[at] == OmrMeasurePostProcessor.STEM_OR_REST && (ink[at] & 255) < 185) {
                    stem = true;
                    break;
                }
            }
            if (stem) {
                shaft++;
                missing = 0;
            } else missing++;
            if (dy > 3.4f * gap && shaft >= 2.3f * gap) {
                int beam = Math.round(1.24f * gap);
                if (RasterEvidence.grayInk(ink, w, x - beam, x + beam, row, row, 150) >= .91f * (2 * beam + 1)) {
                    if (++thick >= .32f * gap) return true;
                } else thick = 0;
            }
            if (missing > .64f * gap) break;
        }
        return false;
    }

    private static boolean lowerBeamedSpace(Component head, Staff staff, byte[] labels,
            byte[] gray, byte[] raw, int w, int h) {
        float gap = staff.pitchGap;
        if (gap < 8 || gap > 24 || head.area() < .62f*gap*gap || head.area() > 1.65f*gap*gap
                || head.maxX()-head.minX() > 1.7f*gap || head.maxY()-head.minY() > 1.45f*gap) return false;
        float floor = staff.pitchBottom + staff.pitchSlope*(head.centerX() - w*.5f);
        if (Math.abs(head.centerY() - floor - 2.5f*gap) > .29f*gap) return false;
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        return ledgerRunInk(labels, gray, w, h, x, y, gap) && ledgerRunInk(labels, raw, w, h, x, y, gap);
    }

    static int compactLedgerStep(Component head, Staff staff,
            byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        if (staff == null || gray == raw || !sameRaster(gray, raw)
                || !sameRaster(gray, labels) || raw.length != (long) w * h) return 0;
        if (staff.count != 2)
            return staff.count == 1 && lowerBeamedSpace(head, staff, labels, gray, raw, w, h) ? -5 : 0;
        float gap = staff.pitchGap;
        int sign = staff.index == 0 ? -1 : 1;
        int edge = Math.round(staff.pitchBottom - (sign < 0 ? 4 * gap : 0));
        float span = (head.centerY() - edge) * sign;
        if (gap < 10 || gap > 30 || span < gap * 2.4f || span > gap * 6.3f
                || head.area() < gap * gap * .42f || head.maxY() - head.minY() > gap * 1.6f
                || head.maxX() - head.minX() > gap * 1.8f || head.centerX() < gap * 2
                || head.centerX() + gap * 2 >= w || head.minY() < gap || head.maxY() + gap >= h
                || edge < gap || edge + gap >= h) return 0;
        int shaft = -1, length = Math.round(span - gap * .44f);
        for (int x = Math.round(head.centerX() - gap * .55f); x <= head.centerX() + gap * .55f; x++) {
            int votes = 0, dark = 0;
            for (int i = 0; i < length; i++) {
                int p = (edge + sign * i) * w + x;
                if (labels[p] == OmrMeasurePostProcessor.STEM_OR_REST) votes++;
                if ((gray[p] & 255) < 155 && (raw[p] & 255) < 160) dark++;
            }
            if (votes >= length * .48f && dark >= length * .77f) {
                shaft = x;
                break;
            }
        }
        if (shaft < 0) return 0;
        int count = 0, last = 0, radius = Math.round(gap * .48f);
        boolean open = false;
        for (int distance = Math.round(.48f * gap); distance <= span + gap * .24f; distance++) {
            int y = edge + sign * distance;
            int total = 0;
            for (int x = Math.round(head.centerX()) - radius; x <= Math.round(head.centerX()) + radius; x++) {
                int p = y * w + x;
                if ((gray[p] & 255) < 135 && (raw[p] & 255) < 145) total++;
            }
            if (total < radius * 1.74f) {
                open = false;
                continue;
            }
            if (open || distance - last < gap * .55f) continue;
            if (distance - last > gap * 1.3f) break;
            open = true;
            last = distance;
            count++;
        }
        if (count < 3 || span - last > gap * .55f) return 0;
        int step = count * 2 + (span - last > gap * .38f ? 1 : 0);
        step = Math.min(step, Math.round(2 * span / gap) + 1);
        return sign < 0 ? 8 + step : -step;
    }

    /** Two compact lobes on either side of a single shaft. An ordinary
     * sloped oval must not be split on the strength of its width alone. */
    private static StemmedPair compactShaftSeconds(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            Component head, float gap) {
        int width = head.maxX() - head.minX() + 1, height = head.maxY() - head.minY() + 1;
        if (gap < 10 || gap > 26 || width < gap * 1.45f || width > gap * 1.9f
                || height < gap * 1.15f || height > gap * 1.70f || head.area() < gap * gap
                || labels == null || !sameRaster(gray, labels) || head.minX() <= 0 || head.maxX() >= w - 1
                || head.minY() <= 0 || head.maxY() >= h - 1) return null;
        int seam = (head.minX() + head.maxX()) / 2;
        var left = horizontalHeadSlice(labels, w, head, head.minX(), seam);
        var right = horizontalHeadSlice(labels, w, head, seam + 1, head.maxX());
        if (left == null || right == null || left.area() < gap * gap * .40f || right.area() < gap * gap * .40f
                || Math.abs(left.centerY() - right.centerY()) < gap * .31f || Math.abs(left.centerY() - right.centerY()) > gap * .8f
                || right.centerX() - left.centerX() < gap * .60f
                || !seamStem(labels, gray, raw, w, h, seam, head.minY(), head.maxY(), gap, 1, false)) return null;
        int best = 0, length = Math.round(1.8f * gap);
        if (head.maxY() + length >= h) return null;
        for (int x = seam - Math.round(gap * .20f); x <= seam + gap * .20f; x++) {
            int votes = 0;
            for (int y = head.maxY() + 1; y <= head.maxY() + length; y++) {
                int p = y * w + x;
                if (labels[p] == OmrMeasurePostProcessor.STEM_OR_REST
                        && (raw[p] & 255) < 155 && (gray[p] & 255) < 155) votes++;
            }
            best = Math.max(best, votes);
        }
        if (best < length * .75f) return null;
        int lx = Math.round(left.centerX()), rx = Math.round(right.centerX());
        int ly = Math.round(left.centerY()), ry = Math.round(right.centerY());
        for (int y = -1; y <= 1; y++) {
            int a = (ly + y) * w + lx, b = (ry + y) * w + rx;
            if ((raw[a] & 255) > 110 || (raw[b] & 255) > 110 || (gray[a] & 255) > 110 || (gray[b] & 255) > 110)
                return null;
        }
        return new StemmedPair(List.of(left, right), -1);
    }

    static StemmedPair sourceDisplacedSeconds(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component parent, float gap, float bottom, float pitchGap) {
        if (gray == raw || !sameRaster(gray, raw) || gap < 12 || gap > 30
                || pitchGap < gap * .8f || pitchGap > gap * 1.2f) return null;
        if (parent.maxY() - parent.minY() + 1 <= 1.9f * gap)
            return compactShaftSeconds(labels, gray, raw, width, height, parent, gap);
        var seconds = sideBySideSeconds(labels, width, parent, gap, 2.12f);
        if (seconds.size() != 2) return null;
        var left = clippedSecond(labels, width, seconds.get(0), bottom, pitchGap, gap);
        var right = clippedSecond(labels, width, seconds.get(1), bottom, pitchGap, gap);
        if (left == null || right == null) return null;
        if (!printedFilledOval(gray, width, left, gap) || !printedFilledOval(gray, width, right, gap)
                || !printedFilledOval(raw, width, left, gap) || !printedFilledOval(raw, width, right, gap)) {
            // A one-row rounding difference can hide a displaced second on a tilted staff.
            // Check the ordinary split at the local scale and both full lobes before
            // clipping, since a staff rule can fill the edge of the clipped oval.
            if (parent.maxY() - parent.minY() + 1 > gap * 1.9f + 1
                    || sideBySideSeconds(labels, width, parent, pitchGap).isEmpty()) return null;
            for (var part : seconds)
                if (!ChordBeamSupport.filledChordCore(gray, width, part, true) || !ChordBeamSupport.filledChordCore(raw, width, part, true)
                        || !filledThirdCore(labels, gray, width, part, pitchGap)
                        || !filledThirdCore(labels, raw, width, part, pitchGap)) return null;
        }
        if (MergedHeadGroups.hasRawUnisonHollowCore(raw, width, height, left)
                || MergedHeadGroups.hasRawUnisonHollowCore(raw, width, height, right)) return null;
        float stepLeft = (bottom - left.centerY()) * 2 / pitchGap;
        float stepRight = (bottom - right.centerY()) * 2 / pitchGap;
        if (Math.abs(Math.round(stepLeft) - Math.round(stepRight)) != 1
                || Math.abs(stepLeft - Math.round(stepLeft)) > .3f
                || Math.abs(stepRight - Math.round(stepRight)) > .3f) return null;
        int seam = (parent.minX() + parent.maxX()) / 2;
        int direction = left.centerY() > right.centerY() ? -1 : 1;
        if (seamStem(labels, gray, raw, width, height, seam, parent.minY(), parent.maxY(), gap, direction, false))
            return new StemmedPair(List.of(left, right), -direction);
        // Engravers may use the same displaced pair on either side of a beam.
        // Require a narrow labelled shaft as well as ink in both planes for the opposite stem.
        if (seamStem(labels, gray, raw, width, height, seam, parent.minY(), parent.maxY(), gap, -direction, true))
            return new StemmedPair(List.of(left, right), direction);
        return null;
    }

    static boolean seamStem(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            int seam, int top, int bottom, float gap, int direction, boolean requireLabels) {
        int edge = direction < 0 ? top : bottom;
        int length = Math.round(gap * 1.8f), reach = Math.round(gap * .16f);
        for (int x = seam - reach; x <= seam + reach; x++) {
            int hits = 0, shaft = 0, blank = 0, maxBlank = 0;
            for (int k = 1; k <= length; k++) {
                int y = edge + direction * k;
                if (x < 1 || x >= width - 1 || y < 0 || y >= height) return false;
                int at = y * width + x;
                boolean ink = false;
                for (int dx = -1; dx <= 1; dx++)
                    ink |= Math.max(gray[at + dx] & 255, raw[at + dx] & 255) < 165;
                if (ink) {
                    hits++;
                    if (requireLabels && labels[at] == OmrMeasurePostProcessor.STEM_OR_REST) {
                        int margin = Math.round(.28f * gap);
                        if (x >= margin && x + margin < width
                                && (raw[at - margin] & 255) > 180 && (raw[at + margin] & 255) > 180)
                            shaft++;
                    }
                    blank = 0;
                } else {
                    blank++;
                    maxBlank = Math.max(maxBlank, blank);
                }
            }
            if (hits >= length * .85f && maxBlank <= gap * .24f
                    && (!requireLabels || shaft >= length * .65f)) return true;
        }
        return false;
    }

    static List<Component> sideBySideSeconds(
            byte[] labels, int width, Component head, float gap) {
        return sideBySideSeconds(labels, width, head, gap, 1.9f);
    }

    private static List<Component> sideBySideSeconds(
            byte[] labels, int width, Component head, float gap, float maxHeight) {
        float w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        if (w < gap * 2.1f || w > gap * 3.1f || h < gap * 1.05f || h > gap * maxHeight) return List.of();
        int middle = (head.minX() + head.maxX()) / 2;
        Component a = horizontalHeadSlice(labels, width, head, head.minX(), middle);
        Component b = horizontalHeadSlice(labels, width, head, middle + 1, head.maxX());
        if (a == null
                || b == null
                || a.area() < gap * gap * .4f
                || b.area() < gap * gap * .4f
                || Math.abs(a.centerY() - b.centerY()) < gap * .3f
                || Math.abs(a.centerY() - b.centerY()) > gap * .8f
                || a.maxY() - a.minY() < gap * .65f
                || b.maxY() - b.minY() < gap * .65f) return List.of();
        return List.of(a, b);
    }

    // Closely spaced attacks may touch at their corners. Dark lobes
    // on consecutive steps need independent shafts on the same side.
    static List<Component> splitSteppedAttacks(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff staff,
            ExactComponentMembers.Collector collector) {
        if (staff == null || gray == null) return List.of();
        float gap = staff.pitchGap;
        int w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        if (gap < 9 || w < 1.80f * gap || w > 3.65f * gap || h < 1.25f * gap || h > 2.35f * gap
                || head.area() < 1.30f * gap * gap || head.area() > 3.6f * gap * gap) return List.of();
        int count = w < 2.23f * gap ? 2 : 3;
        boolean compact = count == 3 && w < 2.65f * gap;
        if (count == 2 && (h > 1.75f * gap || head.area() > 2.25f * gap * gap)) return List.of();
        var lineage = collector == null ? null : collector.beginSplit(head, labels, width);
        if (collector != null && lineage == null) return List.of();
        var parts = new ArrayList<Component>(3);
        int area = 0, direction = 0, sides = 3;
        for (int i = 0; i < count; i++) {
            int left = head.minX() + (i * w + (count == 3 ? 1 : 0)) / count, right = head.minX() + ((i + 1) * w + (count == 3 ? 1 : 0)) / count - 1;
            Component part = horizontalHeadSlice(labels, width, head, left, right, lineage, true);
            if (part == null || part.area() < (compact ? .39f : .60f) * gap * gap || part.area() > 1.30f * gap * gap) return List.of();
            if (i > 0) {
                Component prior = parts.get(i - 1);
                float dy = part.centerY() - prior.centerY(), dx = part.centerX() - prior.centerX();
                if (Math.abs(dy) < (compact ? .27f : .32f) * gap || Math.abs(dy) > .68f * gap
                        || dx < (compact ? .68f : .80f) * gap || dx > 1.30f * gap || dy * direction < 0) return List.of();
                direction = dy > 0 ? 1 : -1;
            }
            sides &= darkAttackShaft(part, gray, width, height, gap);
            if (sides == 0) return List.of();
            parts.add(part);
            area += part.area();
        }
        if (area != head.area() || (lineage != null && !lineage.commit(parts))) return List.of();
        return parts;
    }

    static int darkAttackShaft(Component part, byte[] gray, int width, int height, float gap) {
        int sides = 3;
        int x = Math.round(part.centerX()), y = Math.round(part.centerY());
        int r = Math.round(.25f * gap), dark = 0;
        if (x < gap || x + gap >= width || y < r || y + r >= height) return 0;
        for (int j = y - r; j <= y + r; j++)
            for (int k = x - r; k <= x + r; k++) if ((gray[j * width + k] & 255) < 160) dark++;
        if (dark < .80f * (2 * r + 1) * (2 * r + 1)) return 0;
        for (int sign = -1; sign <= 1; sign += 2) {
            int bit = sign < 0 ? 1 : 2;
            int from = Math.round(.55f * gap), to = Math.round(2.15f * gap);
            int best = 0;
            if (y + sign * to >= 0 && y + sign * to < height) {
                for (int dx = Math.round(.28f * gap); dx <= .81f * gap; dx++) {
                    int ink = 0;
                    for (int d = from; d <= to; d++)
                        if ((gray[(y + sign * d) * width + x - sign * dx] & 255) < 170) ink++;
                    best = Math.max(best, ink);
                }
            }
            if (best < .75f * (to - from + 1)) sides &= ~bit;
        }
        return sides;
    }

    static boolean repeatedStepGroups(
            List<Component> heads, Staff staff, byte[] labels, byte[] gray, int width, int height) {
        int count = 0;
        for (Component head : heads) {
            if (head.maxX() - head.minX() + 1 >= 2.65f * staff.pitchGap
                    && splitSteppedAttacks(labels, gray, width, height, head, staff, null).size() == 3
                    && ++count >= 2) return true;
        }
        return false;
    }

    static Component horizontalHeadSlice(
            byte[] labels, int width, Component head, int left, int right) {
        return horizontalHeadSlice(labels, width, head, left, right, null);
    }

    static Component horizontalHeadSlice(
            byte[] labels,
            int width,
            Component head,
            int left,
            int right,
            ExactComponentMembers.Split lineage) {

        return horizontalHeadSlice(labels, width, head, left, right, lineage, false);
    }

    private static Component horizontalHeadSlice(byte[] labels, int width, Component head, int left, int right,
            ExactComponentMembers.Split lineage, boolean checkMargins) {
        var members = lineage == null ? null : lineage.beginChild();
        int area = 0, minY = head.maxY(), maxY = head.minY();
        long sumX = 0, sumY = 0;
        for (int y = head.minY(); y <= head.maxY(); y++)
            for (int x = left; x <= right; x++)
                if (labels[y * width + x] == OmrMeasurePostProcessor.NOTEHEAD) {
                    if (checkMargins && (x == head.minX() || x == head.maxX())) {
                        int inner = x == head.minX() ? x + 1 : x - 1;
                        boolean connected = false;
                        for (int row = Math.max(head.minY(), y - 1); row <= Math.min(head.maxY(), y + 1); row++)
                            if (labels[row * width + inner] == OmrMeasurePostProcessor.NOTEHEAD)
                                connected = true;
                        if (!connected) continue;
                    }
                    if (members != null) members.add(y, x, x);
                    area++;
                    sumX += x;
                    sumY += y;
                    minY = Math.min(minY, y);
                    maxY = Math.max(maxY, y);
                }
        Component sliced =
                area == 0
                        ? null
                        : new Component(
                                area,
                                left,
                                right,
                                minY,
                                maxY,
                                sumX / (float) area,
                                sumY / (float) area);
        if (lineage != null && sliced != null)
            lineage.captureIfExact(
                    sliced,
                    new ExactComponentMembers.Stats(
                            area,
                            left,
                            right,
                            minY,
                            maxY,
                            sumX / (float) area,
                            sumY / (float) area),
                    members);
        return sliced;
    }
}
