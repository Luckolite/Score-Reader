// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.BassDyadRecovery.bassShaftContrast;
import static io.github.luckolite.interpreter.StaffHeadAssignment.nearestHeadStaff;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.List;

final class BassRailContinuity {
    private BassRailContinuity() {}

    /** Blurred parallel beams can merge into one broad strip with small mask islands inside. */
    /** A flat-bottomed bass rail with independently attached shafts has no separate head in its strip. */
    static List<Component> thickBassRailAliases(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            List<Component> heads, List<Staff> staffs) {
        var rejected = new ArrayList<Component>();
        if (!RasterEvidence.sameRaster(gray, raw) || gray == raw) return rejected;
        for (var head : heads) {
            var staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null || staff.count != 2 || staff.index != 1) continue;
            float gap = staff.pitchGap, depth = head.centerY() - staff.pitchBottom;
            if (gap >= 13 && gap <= 27 && depth >= -gap * .50f && depth <= gap * 2.75f
                    && railHasBassDyadOwners(labels, gray, raw, width, height, head, heads, gap, depth < gap * .38f)) {
                rejected.add(head);
                continue;
            }
            if (depth >= gap * .48f && depth <= gap * 2.25f
                    && inclinedTrailingBassRailAlias(labels, gray, raw, width, height, head, heads, gap)) {
                rejected.add(head);
                continue;
            }
            if (gap < 13 || gap > 27 || depth < gap * .35f || depth > gap * 1.8f
                    || head.maxX() - head.minX() + 1 < gap * .66f
                    || head.maxX() - head.minX() + 1 > gap * 1.85f
                    || head.maxY() - head.minY() + 1 > gap * .91f) continue;
            int x = Math.round(head.centerX()), y = Math.round(head.centerY());
            if (!flatRailFloor(gray, width, height, x, y, gap)
                    || !flatRailFloor(raw, width, height, x, y, gap)) continue;
            int first = Integer.MIN_VALUE;
            for (var owner : heads) {
                if (owner == head || Math.abs(owner.centerX() - head.centerX()) > gap * 4.5f
                        || head.centerY() - owner.centerY() < gap * 2.3f
                        || head.centerY() - owner.centerY() > gap * 6.65f
                        || owner.area() < gap * gap * .45f) continue;
                int stemX = owner.minX(), dx = Math.round(gap * .19f);
                boolean proved = false;
                for (int axis = stemX - dx; axis <= stemX + dx; axis++) {
                    if (straightStemAboveRail(gray, width, height, axis, y, owner, gap)
                            && straightStemAboveRail(raw, width, height, axis, y, owner, gap)) {
                        stemX = axis;
                        proved = true;
                        break;
                    }
                }
                if (!proved) continue;
                if (first == Integer.MIN_VALUE) first = stemX;
                else if (Math.abs(first - stemX) >= gap * 1.15f) {
                    rejected.add(head);
                    break;
                }
            }
        }
        return rejected;
    }

    /** A compact mask at the closed end of a rising rail can borrow its terminal chord's shaft. */
    private static boolean inclinedTrailingBassRailAlias(byte[] labels, byte[] gray, byte[] raw, int width,
            int height, Component mask, List<Component> heads, float gap) {
        int span = mask.maxX() - mask.minX() + 1, depth = mask.maxY() - mask.minY() + 1;
        if (gap < 15 || gap > 26 || span < gap * .63f || span > gap * 1.13f
                || depth < gap * .44f || depth > gap * .78f || mask.area() > gap * gap * .47f) return false;
        Component prior = null, terminal = null;
        for (var head : heads) {
            float dx = (head.centerX() - mask.centerX()) / gap;
            float dy = (mask.centerY() - head.centerY()) / gap;
            if (dy < 2.25f || dy > 5.10f
                    || !(dx >= -1.64f && dx <= -.98f || dx >= .64f && dx <= 1.16f)
                    || !bassDyadRailHead(gray, width, height, head, gap)
                    || !bassDyadRailHead(raw, width, height, head, gap)) continue;
            if (dx < 0 && (prior == null || head.centerY() > prior.centerY())) prior = head;
            if (dx > 0 && (terminal == null || head.centerY() > terminal.centerY())) terminal = head;
        }
        if (prior == null || terminal == null) return false;
        var priorHigh = higherBassRailPartner(gray, raw, width, height, heads, prior, gap);
        var terminalHigh = higherBassRailPartner(gray, raw, width, height, heads, terminal, gap);
        if (priorHigh == null || terminalHigh == null) return false;
        int first = Math.round(prior.centerX() - gap * .50f), last = Math.round(terminal.centerX() - gap * .50f);
        int from = Math.round(mask.centerY() - gap * .76f), to = Math.round(mask.centerY() + gap * 1.28f);
        int margin = Math.round(gap * .76f);
        if (first < margin || last + margin >= width || from < 0 || to >= height) return false;
        var samples = new ArrayList<InclinedRailPoint>(5);
        for (float phase : new float[]{.15f, .32f, .50f, .68f, .85f}) {
            int x = Math.round(first + (last - first) * phase);
            float a = BassDyadRecovery.singleBassRailAt(gray, width, x, from, to, gap);
            float b = BassDyadRecovery.singleBassRailAt(raw, width, x, from, to, gap);
            if (!Float.isFinite(a + b) || Math.abs(a - b) > gap * .15f) return false;
            samples.add(new InclinedRailPoint(x, (a + b) * .5f));
        }
        var origin = samples.get(0);
        var right = samples.get(samples.size() - 1);
        float slope = (right.y() - origin.y()) / (right.x() - origin.x());
        if (slope > -.13f || slope < -.36f) return false;
        for (var p : samples) {
            if (Math.abs(p.y() - origin.y() - slope * (p.x() - origin.x())) > gap * .14f) return false;
        }
        if (!inclinedAliasShaft(gray, raw, width, height, origin, slope, priorHigh, prior, gap)
                || !inclinedAliasShaft(gray, raw, width, height, origin, slope, terminalHigh, terminal, gap))
            return false;
        return inclinedTrailingCapOwnsMask(labels, gray, raw, width, height, origin, slope, mask, last, gap);
    }

    private static Component higherBassRailPartner(byte[] gray, byte[] raw, int width, int height,
            List<Component> heads, Component lower, float gap) {
        Component nearest = null;
        for (var head : heads) {
            float distance = (lower.centerY() - head.centerY()) / gap;
            if (distance < .77f || distance > 1.65f || Math.abs(head.centerX() - lower.centerX()) > gap * .21f
                    || !bassDyadRailHead(gray, width, height, head, gap)
                    || !bassDyadRailHead(raw, width, height, head, gap)) continue;
            if (nearest == null || head.centerY() > nearest.centerY()) nearest = head;
        }
        return nearest;
    }

    private static boolean inclinedAliasShaft(byte[] gray, byte[] raw, int width, int height,
            InclinedRailPoint origin, float slope, Component upper, Component lower, float gap) {
        int x0 = Math.round(lower.centerX() - gap * .50f), search = Math.round(gap * .20f);
        int flank = Math.round(gap * .28f);
        for (int x = x0 - search; x <= x0 + search; x++) {
            int y = Math.round(origin.y() + slope * (x - origin.x()) - gap * .43f);
            if (x - flank < 0 || x + flank >= width || y >= height) continue;
            if (BassDyadRecovery.bassChordShaft(gray, raw, width, x, List.of(upper, lower), y, flank, gap)) return true;
        }
        return false;
    }

    private static boolean inclinedTrailingCapOwnsMask(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            InclinedRailPoint origin, float slope, Component mask, int shaft, float gap) {
        int furthest = shaft + Math.round(gap * .63f), closed = -1;
        int start = mask.minX() - Math.round(gap * .30f);
        if (start < 0 || furthest >= width) return false;
        var columns = new BassBeamStrip[mask.maxX() - mask.minX() + 1];
        int open = 0, inkColumns = 0;
        for (int x = start; x <= furthest; x++) {
            int y = Math.round(origin.y() + slope * (x - origin.x()));
            var stripe = pairedBassBeamStrip(gray, raw, width, height, x, y, gap);
            if (stripe == null) stripe = bassBeamStripAcrossShaft(gray, raw, width, height, x, y, gap);
            if (stripe != null) {
                if (open > 1) return false;
                closed = x;
                open = 0;
                inkColumns++;
            } else open++;
            if (x >= mask.minX() && x <= mask.maxX()) columns[x - mask.minX()] = stripe;
        }
        if (closed < 0 || inkColumns < gap * 1.05f || Math.abs(closed - shaft) > gap * .23f
                || Math.abs(closed - mask.maxX()) > gap * .17f || open < gap * .30f) return false;
        int clearFrom = shaft + Math.round(gap * .27f);
        for (int x = clearFrom; x <= furthest; x++) {
            int y = Math.round(origin.y() + slope * (x - origin.x()));
            if (bassBeamStripAt(gray, width, height, x, y, gap) != null
                    || bassBeamStripAt(raw, width, height, x, y, gap) != null) return false;
        }
        int tailStart = Math.round(mask.centerY() + gap * .61f), tailEnd = Math.round(mask.centerY() + gap * 1.66f);
        int flank = Math.round(gap * .24f);
        if (tailEnd >= height || mask.minX() < flank || mask.maxX() + flank >= width) return false;
        for (int x = mask.minX(); x <= mask.maxX(); x++)
            if (bassShaftContrast(gray, raw, width, x, tailStart, tailEnd, flank, true, .72f, gap * .24f))
                return false;
        int[] members = PrintedNoteValues.completeHeadMembers(labels, width, height, mask);
        if (members == null) return false;
        int owned = 0;
        for (int pixel : members) {
            var stripe = columns[pixel % width - mask.minX()];
            if (stripe != null && pixel / width >= stripe.top() - 1 && pixel / width <= stripe.bottom() + 1
                    && (gray[pixel] & 255) < 175 && (raw[pixel] & 255) < 175) owned++;
        }
        return owned >= members.length * .92f;
    }

    /** The mask's pixels lie inside a real bass beam jointly owned by two printed dyads. */
    private static boolean railHasBassDyadOwners(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component mask, List<Component> heads, float gap, boolean nearCoarseRules) {
        if (railHasBassDyadOwners(labels, gray, raw, width, height, mask, heads, gap, nearCoarseRules, false, -1, false)
                || (nearCoarseRules || mask.maxX() - mask.minX() + 1 < gap * .64f)
                        && railHasBassDyadOwners(
                                labels, gray, raw, width, height, mask, heads, gap, nearCoarseRules, true, -1, false))
            return true;
        int leadingCap = leadingBassRailCap(gray, raw, width, height, mask, gap);
        if (leadingCap >= 0 && railHasBassDyadOwners(
                labels, gray, raw, width, height, mask, heads, gap, false, false, leadingCap, false)) return true;
        leadingCap = leadingBassRailCap(gray, raw, width, height, mask, gap, true);
        return leadingCap >= 0 && railHasBassDyadOwners(
                labels, gray, raw, width, height, mask, heads, gap, false, false, leadingCap, true);
    }

    private static boolean railHasBassDyadOwners(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component mask, List<Component> heads, float gap, boolean nearCoarseRules, boolean extendNearRail, int leadingCap, boolean shortRail) {
        int span = mask.maxX() - mask.minX() + 1, depth = mask.maxY() - mask.minY() + 1;
        boolean narrow = span < gap * .64f;
        if (span > gap * 3.75f || depth > gap * .89f
                || narrow && (!extendNearRail || span < gap * .40f || depth > gap * .60f
                        || mask.area() > gap * gap * .23f)) return false;
        int y = Math.round(mask.centerY());
        var strip = pairedBassBeamStrip(gray, raw, width, height, Math.round(mask.centerX()), y, gap);
        if (strip == null) return false;
        int[] members = PrintedNoteValues.completeHeadMembers(labels, width, height, mask);
        if (members == null) return false;
        var columns = new BassBeamStrip[span];
        for (int x = mask.minX(); x <= mask.maxX(); x++) {
            var column = pairedBassBeamStrip(gray, raw, width, height, x, y, gap);
            if (column == null && extendNearRail)
                column = bassBeamStripAcrossShaft(gray, raw, width, height, x, y, gap);
            columns[x - mask.minX()] = column;
        }
        int owned = 0;
        for (int pixel : members) {
            int x = pixel % width, row = pixel / width;
            var column = columns[x - mask.minX()];
            if (column != null && row >= column.top() - 1 && row <= column.bottom() + 1
                    && (gray[pixel] & 255) < 174 && (raw[pixel] & 255) < 174) owned++;
        }
        if (owned < members.length * .90f) return false;

        int flank = Math.round(gap * .27f);
        var shafts = new java.util.TreeMap<Integer, Boolean>();
        for (var owner : heads) {
            float dy = mask.centerY() - owner.centerY();
            if (dy < gap * 2.18f || dy > gap * 5.1f || Math.abs(owner.centerX() - mask.centerX()) > gap * (leadingCap >= 0 ? 10.6f : extendNearRail ? 10.3f : 4.55f)
                    || !bassDyadRailHead(gray, width, height, owner, gap)
                    || !bassDyadRailHead(raw, width, height, owner, gap)) continue;
            Component stackedHead = null;
            for (var upper : heads) {
                float distance = owner.centerY() - upper.centerY();
                if (distance >= gap * 1.35f && distance <= gap * 3.0f
                        && Math.abs(owner.centerX() - upper.centerX()) <= gap * .23f
                        && bassDyadRailHead(gray, width, height, upper, gap)
                        && bassDyadRailHead(raw, width, height, upper, gap)) {
                    stackedHead = upper;
                    break;
                }
            }
            int edge = owner.minX(), tolerance = Math.max(2, Math.round(gap * .19f));
            for (int x = edge - tolerance; x <= edge + tolerance; x++) {
                if (x - flank < 0 || x + flank >= width) continue;
                var anchor = pairedBassBeamStrip(gray, raw, width, height, x, y, gap);
                if (anchor == null) {
                    int offset = Math.round(gap * .34f);
                    anchor = pairedBassBeamStrip(gray, raw, width, height, x - offset, y, gap);
                    if (anchor == null)
                        anchor = pairedBassBeamStrip(gray, raw, width, height, x + offset, y, gap);
                }
                if (anchor == null) continue;
                int from = Math.round(owner.centerY() + gap * .42f), to = anchor.top() - 2;
                boolean attached = bassShaftContrast(gray, raw, width, x,
                        from, to, flank, true, .66f, gap * .80f);
                // The first shaft can fade below the lower head before it joins the wide cap.
                if (!attached && shortRail && stackedHead != null && Math.abs(x - leadingCap) <= gap * .20f
                        && Math.abs(x - stackedHead.minX()) <= gap * .20f) {
                    attached = bassShaftContrast(gray, raw, width, x, from, to, flank, false, .52f, gap * .75f)
                            && bassShaftContrast(gray, raw, width, x,
                                    Math.round(stackedHead.centerY() + gap * .32f),
                                    Math.round(owner.centerY() - gap * .32f), flank, false, .80f, gap * .30f);
                }
                if (!attached) continue;
                shafts.merge(x, stackedHead != null, (one, two) -> one || two);
                break;
            }
        }
        if (leadingCap >= 0)
            return leadingBassRailHasOwners(gray, raw, width, height, mask, shafts, leadingCap, y, gap, shortRail);
        if (extendNearRail) {
            // A small island at the middle shaft needs three full dyads on one rail,
            // like an obscured strip near a staff rule. Retain any separate lower shaft.
            if (narrow) {
                int from = y + Math.round(gap * .63f), to = y + Math.round(gap * 1.76f);
                if (mask.minX() - flank < 0 || mask.maxX() + flank >= width || to >= height) return false;
                for (int x = mask.minX(); x <= mask.maxX(); x++) {
                    if (bassShaftContrast(gray, raw, width, x, from, to,
                            flank, true, .74f, gap * .24f)) return false;
                }
            }
            var dyads = shafts.entrySet().stream().filter(java.util.Map.Entry::getValue)
                    .map(java.util.Map.Entry::getKey).toList();
            for (int i = 0; i + 2 < dyads.size(); i++) {
                int a = dyads.get(i), b = dyads.get(i + 1), c = dyads.get(i + 2);
                if (a <= mask.centerX() && c >= mask.centerX()
                        && (!narrow || Math.abs(b - mask.centerX()) <= gap * .33f)
                        && b - a >= gap * 1.5f && c - b >= gap * 1.5f
                        && c - a <= gap * 10.3f
                        && continuousBassBeamStrip(gray, raw, width, height, a, c, y, gap)) return true;
            }
            return false;
        }
        if (nearCoarseRules && shafts.values().stream().filter(Boolean::booleanValue).count() < 3) return false;
        for (var left : shafts.entrySet()) {
            for (var right : shafts.tailMap(left.getKey(), false).entrySet()) {
                int a = left.getKey(), b = right.getKey();
                if (b - a < gap * 1.5f || a > mask.centerX() || b < mask.centerX()) continue;
                boolean paired = left.getValue() && right.getValue();
                if (!paired && left.getValue() != right.getValue()) {
                    int single = left.getValue() ? b : a, chord = left.getValue() ? a : b;
                    paired = shafts.entrySet().stream().anyMatch(entry -> entry.getValue()
                            && Math.abs(entry.getKey() - chord) >= gap * 1.5f
                            && Math.abs(entry.getKey() - single) >= gap * 1.5f
                            && continuousBassBeamStrip(gray, raw, width, height, entry.getKey(), chord, y, gap));
                }
                if (paired && continuousBassBeamStrip(gray, raw, width, height, a, b, y, gap,
                        left.getValue() && right.getValue())) return true;
            }
        }
        return false;
    }

    /** Bound a narrow interruption of both rail edges at an attached vertical shaft. */
    private static BassBeamStrip bassBeamStripAcrossShaft(byte[] gray, byte[] raw, int width, int height,
            int x, int y, float gap) {
        int reach = Math.round(gap * .25f);
        BassBeamStrip left = null, right = null;
        int a = 0, b = 0;
        while (left == null && a < reach)
            left = pairedBassBeamStrip(gray, raw, width, height, x - ++a, y, gap);
        while (right == null && b < reach)
            right = pairedBassBeamStrip(gray, raw, width, height, x + ++b, y, gap);
        if (left == null || right == null || a + b - 1 > reach
                || Math.abs(left.top() - right.top()) > gap * .16f
                || Math.abs(left.bottom() - right.bottom()) > gap * .16f) return null;
        return new BassBeamStrip(Math.max(left.top(), right.top()), Math.min(left.bottom(), right.bottom()));
    }

    /** Establish the paper-to-ink boundary of a compact mask at the closed left end of its rail. */
    private static int leadingBassRailCap(byte[] gray, byte[] raw, int width, int height,
            Component mask, float gap) {
        return leadingBassRailCap(gray, raw, width, height, mask, gap, false);
    }

    private static int leadingBassRailCap(byte[] gray, byte[] raw, int width, int height,
            Component mask, float gap, boolean shortRail) {
        if (mask.area() > gap * gap * (shortRail ? .57f : .32f)
                || mask.maxX() - mask.minX() + 1 > gap * (shortRail ? 1.08f : .96f)
                || mask.maxY() - mask.minY() + 1 > gap * (shortRail ? .72f : .61f)) return -1;
        int y = Math.round(mask.centerY()), radius = Math.round(.17f * gap);
        int start = mask.minX() - Math.round(.65f * gap), end = mask.minX() + Math.round(.15f * gap);
        int extension = Math.round(gap * 1.75f);
        int flank = Math.round(gap * .23f);
        if (start - flank < 0 || mask.maxX() + flank >= width || y - radius < 0 || y + extension >= height)
            return -1;
        int prepared = leftBassRailEdge(gray, width, start, end, y, radius);
        int original = leftBassRailEdge(raw, width, start, end, y, radius);
        if (prepared < 0 || original < 0 || Math.abs(prepared - original) > gap * .14f
                || mask.minX() - original > gap * .25f || mask.centerX() - original > gap * .76f) return -1;
        for (int x = mask.minX(); x <= mask.maxX(); x++)
            if (bassShaftContrast(gray, raw, width, x, y + Math.round(gap * .61f), y + extension,
                            flank, true, .74f, gap * .24f)) return -1;
        return original;
    }

    private static int leftBassRailEdge(byte[] plane, int width, int start, int end, int y, int radius) {
        for (int x = start; x <= end; x++) {
            if (RasterEvidence.grayInk(plane, width, x, x, y - radius, y + radius, 162) < 2 * radius) continue;
            if (x - start < radius + 1
                    || RasterEvidence.grayInk(plane, width, x - radius - 1, x - radius - 1, y - radius, y + radius, 175) > 1)
                return -1;
            return x;
        }
        return -1;
    }

    private static boolean leadingBassRailHasOwners(byte[] gray, byte[] raw, int width, int height,
            Component mask, java.util.NavigableMap<Integer, Boolean> shafts, int cap, int y, float gap, boolean shortRail) {
        for (var first : shafts.entrySet()) {
            int a = first.getKey();
            if (!first.getValue() || Math.abs(a - cap) > gap * .31f || a >= mask.centerX()) continue;
            for (var last : shafts.tailMap(a, false).entrySet()) {
                int b = last.getKey();
                if (!last.getValue() || b - a < gap * (shortRail ? 3.7f : 6.1f)
                        || b - a > gap * (shortRail ? 5.15f : 10.6f)
                        || !shortRail && shafts.subMap(a, false, b, false).keySet().stream().noneMatch(
                                x -> x - a >= gap * 1.55f && b - x >= gap * 1.55f)) continue;
                if (!shortRail) {
                    if (continuousBassBeamStrip(gray, raw, width, height, a, b, y, gap)) return true;
                    continue;
                }
                for (var middle : shafts.subMap(a, false, b, false).entrySet()) {
                    int c = middle.getKey();
                    if (middle.getValue() && c - a >= gap * 1.55f && b - c >= gap * 1.55f
                            && c - a <= gap * 2.8f && b - c <= gap * 2.8f
                            && continuousBassBeamStrip(gray, raw, width, height, a, c, y, gap, true)
                            && continuousBassBeamStrip(gray, raw, width, height, c, b, y, gap, true)) return true;
                }
            }
        }
        return false;
    }

    static boolean bassDyadRailHead(byte[] ink, int width, int height, Component head, float gap) {
        return FilledHeadContours.printedFilledOval(ink, width, head, gap)
                || head.maxX() - head.minX() + 1 >= gap * .75f && head.maxY() - head.minY() + 1 >= gap * .72f
                        && FilledSparseBeamHead.completeInterior(
                                ink, width, height, head.centerX(), head.centerY(), gap);
    }

    private static boolean continuousBassBeamStrip(byte[] gray, byte[] raw, int width, int height,
            int a, int b, int y, float gap) {
        return continuousBassBeamStrip(gray, raw, width, height, a, b, y, gap, false);
    }

    static boolean continuousBassBeamStrip(byte[] gray, byte[] raw, int width, int height,
            int a, int b, int y, float gap, boolean attachedDyads) {
        int from = Math.min(a, b), to = Math.max(a, b), missing = 0;
        for (int x = from + 1; x < to; x++) {
            if (pairedBassBeamStrip(gray, raw, width, height, x, y, gap) != null) continue;
            // A shaft can merge into the strip and obscure its otherwise paired edges.
            if (attachedDyads && Math.min(x - from, to - x) <= gap * .34f
                    && bassBeamStripAcrossShaft(gray, raw, width, height, x, y, gap) != null) continue;
            missing++;
        }
        return missing <= (to - from) * .08f;
    }

    static BassBeamStrip pairedBassBeamStrip(byte[] gray, byte[] raw,
            int width, int height, int x, int y, float gap) {
        var prepared = bassBeamStripAt(gray, width, height, x, y, gap);
        var original = bassBeamStripAt(raw, width, height, x, y, gap);
        if (prepared == null || original == null || Math.abs(prepared.top() - original.top()) > gap * .23f
                || Math.abs(prepared.bottom() - original.bottom()) > gap * .23f) return null;
        return new BassBeamStrip(Math.max(prepared.top(), original.top()),
                Math.min(prepared.bottom(), original.bottom()));
    }

    private static BassBeamStrip bassBeamStripAt(byte[] ink, int width, int height, int x, int y, float gap) {
        int radius = Math.round(gap * 1.22f), top = y, bottom = y;
        if (x < 0 || x >= width || y - radius < 0 || y + radius >= height
                || (ink[y * width + x] & 255) >= 162) return null;
        while (top > y - radius && (ink[(top - 1) * width + x] & 255) < 162) top--;
        while (bottom < y + radius && (ink[(bottom + 1) * width + x] & 255) < 162) bottom++;
        int thickness = bottom - top + 1;
        return thickness >= gap * .50f && thickness <= gap * 1.28f ? new BassBeamStrip(top, bottom) : null;
    }

    private static boolean flatRailFloor(byte[] ink, int width, int height, int x, int y, float gap) {
        int radius = Math.round(gap), extent = Math.round(gap * 1.85f);
        int thickness = Math.round(gap * .32f);
        if (x - extent < 0 || x + extent >= width || y - radius < 0 || y + radius >= height
                || (ink[y * width + x] & 255) >= 165) return false;
        int floor = railFloor(ink, width, x, y, radius);
        for (int side : new int[]{-1, 1}) {
            int hits = 0;
            for (int i = 1; i <= extent; i++) {
                int col = x + side * i;
                if ((ink[y * width + col] & 255) < 165
                        && (ink[(y - thickness) * width + col] & 255) < 165
                        && Math.abs(railFloor(ink, width, col, y, radius) - floor) <= gap * .20f) hits++;
            }
            if (hits >= extent * .9f && floor - y >= gap * .29f && floor - y <= gap * .62f) return true;
        }
        return false;
    }

    private static int railFloor(byte[] ink, int width, int x, int y, int radius) {
        int floor = y;
        while (floor < y + radius && (ink[(floor + 1) * width + x] & 255) < 165) floor++;
        return floor;
    }

    private static boolean straightStemAboveRail(byte[] ink, int width, int height, int axis, int railY,
            Component owner, float gap) {
        int flank = Math.round(gap * .25f);
        int top = Math.round(owner.centerY() + gap * .43f), bottom = railY - Math.round(gap * .48f);
        if (axis - flank < 0 || axis + flank >= width || top < 0 || railY >= height || top >= bottom
                || (ink[railY * width + axis] & 255) >= 165) return false;
        int contrast = 0;
        for (int y = top; y <= bottom; y++) {
            int i = y * width + axis;
            int paper = Math.min(ink[i - flank] & 255, ink[i + flank] & 255);
            int stroke = Math.min(ink[i] & 255, Math.min(ink[i - 1] & 255, ink[i + 1] & 255));
            if (paper - stroke >= 8) contrast++;
        }
        return contrast >= (bottom - top + 1) * .66f;
    }

    static List<Component> mergedBeamInteriorHeads(
            byte[] gray, int width, int height, List<Component> heads, List<Staff> staffs) {
        List<Component> rejected = new ArrayList<>();
        if (gray == null) return rejected;
        for (Component head : heads) {
            Staff staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (head.maxX() - head.minX() + 1 > gap * 2
                    || head.maxY() - head.minY() + 1 > gap * 1.2f
                    || head.area() > gap * gap) continue;
            for (Component main : heads) {
                if (main == head
                        || main.area() < Math.max(head.area() * 1.3f, gap * gap * 1.05f)
                        || nearestHeadStaff(staffs, main.centerY()) != staff
                        || Math.abs(main.centerX() - head.centerX()) > gap * 1.5f
                        || Math.abs(main.centerY() - head.centerY()) < gap * 2
                        || Math.abs(main.centerY() - head.centerY()) > gap * 6) continue;
                int[] stem = attachedRawStem(gray, width, height, main, gap);
                if (stem == null
                        && head.maxX() - head.minX() + 1 <= Math.ceil(gap * .55f)
                        && head.maxY() - head.minY() + 1 <= Math.ceil(gap * .5f)
                        && head.area() <= gap * gap * .22f)
                    stem =
                            attachedRawStem(
                                    gray,
                                    width,
                                    height,
                                    main,
                                    gap,
                                    Math.max(1, Math.round(gap * .16f)),
                                    205);
                if (stem == null
                        || stem[0] < head.minX() - gap * .4f
                        || stem[0] > head.maxX() + gap * .4f
                        || Math.abs(stem[1] - head.centerY()) > gap * 1.85f) continue;
                if (RawBeamShapeEvidence.mergedBeamStrip(gray, width, height, head.centerX(), head.centerY(), gap)
                        || ParallelBeamTip.matches(
                                gray, width, height, head.centerX(), head.centerY(), gap)
                        || ParallelBeamTip.matches(
                                gray, width, height, head.centerX(), head.centerY() + gap * .5f, gap)
                        || ParallelBeamTip.matches(
                                gray, width, height, head.centerX(), head.centerY() - gap * .5f, gap)) {
                    rejected.add(head);
                    break;
                }
            }
        }
        return rejected;
    }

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
                && !clippedChordHead(head, staff, height, components)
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

    /**
     * Tremolo strokes cross both sides of a stem. A fragmented mask may join two strokes into a
     * plausible small head; the repeated short raw bands and the larger head owning that stem
     * distinguish them from a chord.
     */
    static void restoreSlashedDyads(List<DetectedNote> heads, List<ScoreNoteEvent> notes,
            byte[] labels, byte[] ink, int w, int h) {
        ownDisplacedDownstems(heads, notes, ink, w, h);
        for (int i = 1; i + 3 < heads.size(); i++) {
            var upper = notes.get(i);
            if (upper.staffCount() != 1 || upper.beamCount() != 0 || upper.unbeamedDurationBeats() != 1
                    || upper.stemDirection() != 1 || upper.tupletDivisor() != 1 || upper.augmentationDots() != 0)
                continue;
            var prior = notes.get(i - 1);
            if (prior.measureIndex() != upper.measureIndex() || prior.stemDirection() != 1
                    || prior.beamCount() != 0 || prior.unbeamedDurationBeats() != 1
                    || NoteOrnament.tremoloBeams(prior.articulations()) != 1 || prior.tupletDivisor() != 1)
                continue;
            var next = notes.get(i + 1);
            if (next.measureIndex() != upper.measureIndex() || next.beamCount() != 1
                    || next.stemDirection() != -1 || Math.abs(next.staffStep() - upper.staffStep()) != 1) continue;
            float gap = heads.get(i).staffGap();
            var here = heads.get(i).head();
            var before = heads.get(i - 1).head();
            float offset = heads.get(i + 1).head().centerX() - here.centerX();
            if (offset < 1.3f*gap || offset > 2.5f*gap || here.centerX() - before.centerX() < 3*gap
                    || !StemStrokeEvidence.printedDot(labels, ink, w, h, Math.round(here.centerX()), Math.round(here.centerY()), gap)
                    || !StemStrokeEvidence.printedDot(labels, ink, w, h, Math.round(before.centerX()), Math.round(before.centerY()), gap))
                continue;
            notes.set(i - 1, prior.withBeamDotsAndStem(0, 1, 1, 1));
            notes.set(i, upper.withBeamDotsAndStem(0, 1, 1, 1));
        }
        for (int i = 0; i < heads.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != 1 || n.stemDirection() != -1 || n.beamCount() > 1
                    || n.tupletDivisor() != 1 || n.augmentationDots() > 1 || n.unbeamedDurationBeats() > 1
                    || n.crossStaffBeam() || n.articulations() != 0 && n.articulations() != NoteOrnament.withTremolo(0, 1)) continue;
            var low = heads.get(i);
            float g = low.staffGap();
            int x = Math.round(low.head().centerX()), y = Math.round(low.head().centerY());
            if (!StemStrokeEvidence.printedDot(labels, ink, w, h, x, y, g)
                    || !StemStrokeEvidence.singleDownCut(ink, w, h, x, y, g)) continue;
            int mate = -1, melody = -1;
            for (int j = Math.max(0, i-4); j <= Math.min(i+4, heads.size()-1); j++) {
                if (i == j || Math.abs(heads.get(j).head().centerX() - x) > .23f * g) continue;
                var m = notes.get(j);
                if (m.measureIndex() != n.measureIndex() || m.staffCount() != 1 || m.tupletDivisor() != 1
                        || m.articulations() != 0 && m.articulations() != NoteOrnament.withTremolo(0, 1) || m.staffStep() <= n.staffStep()) continue;
                if (!StemStrokeEvidence.printedDot(labels, ink, w, h, x, Math.round(heads.get(j).head().centerY()), g))
                    continue;
                if (m.stemDirection() >= 0 && m.unbeamedDurationBeats() == 2 && m.augmentationDots() == 0)
                    melody = j;
                if (m.stemDirection() != -1 || m.beamCount() != n.beamCount()
                        || m.unbeamedDurationBeats() != n.unbeamedDurationBeats()
                        || m.augmentationDots() != n.augmentationDots()) continue;
                if (mate != -1) { mate = -1; break; }
                mate = j;
            }
            if (mate < 0) continue;
            int stroke = NoteOrnament.withTremolo(0, 1);
            notes.set(i, n.withBeamDotsAndStem(0, 1, -1, 1).withArticulations(stroke));
            notes.set(mate, notes.get(mate).withBeamDotsAndStem(0, 1, -1, 1).withArticulations(stroke));
            if (melody >= 0) notes.set(melody, notes.get(melody).withBeamDotsAndStem(0, 1, 1, 2));
        }
    }

    // A filled head cut by the page edge can be wider than twice its visible height.
    static boolean clippedChordHead(Component head, Staff staff, int height, List<Component> peers) {
        if (head.maxY() != height - 1 || staff.clipped == null) return false;
        float gap = staff.gap;
        float width = head.maxX() - head.minX() + 1, depth = height - head.minY();
        if (width < .9f * gap || width > 1.45f * gap || depth < .43f * gap
                || depth > .68f * gap || head.area() < .68f * width * depth) return false;
        for (var peer : peers) {
            float dy = head.centerY() - peer.centerY();
            if (dy > 1.2f * gap && dy < 2.8f * gap && Math.abs(head.centerX() - peer.centerX()) < .22f * gap
                    && peer.area() >= .48f * gap * gap && LedgerSpaceOwnership.plausibleHead(peer, gap)) return true;
        }
        return false;
    }

    private static void ownDisplacedDownstems(List<DetectedNote> heads, List<ScoreNoteEvent> notes,
            byte[] ink, int width, int height) {
        if (ink == null || ink.length != (long) width*height) return;
        for (int i=0; i+1<notes.size(); i++) {
            var low = notes.get(i);
            var high = notes.get(i+1);
            if (low.stemDirection()!=0 || high.stemDirection()!=-1 || low.beamCount()!=1 || high.beamCount()!=1
                    || low.positionInMeasure()!=high.positionInMeasure() || low.staffStep()+1!=high.staffStep()
                    || low.measureIndex()!=high.measureIndex() || low.staffIndex()!=high.staffIndex()
                    || low.staffCount()!=1 || high.staffCount()!=1 || low.augmentationDots()!=high.augmentationDots()
                    || low.visualSize()!=ScoreNoteEvent.VisualSize.FULL || low.visualSize()!=high.visualSize()
                    || ((low.articulations() | high.articulations()) & NoteOrnament.GRACE)!=0) continue;
            var a = heads.get(i).head();
            var b = heads.get(i+1).head();
            float gap = heads.get(i).staffGap();
            if (b.centerX()-a.centerX() < .9f*gap || b.centerX()-a.centerX() > 1.55f*gap
                    || Math.abs(b.minX()-a.maxX()) > .25f*gap || Math.abs(a.centerY()-b.centerY()-.5f*gap) > .2f*gap) continue;
            if (sharedDownstroke(ink,width,height,(a.maxX()+b.minX())/2,a.centerY(),b.centerY(),gap))
                notes.set(i,low.withStemDirection(-1));
        }
    }

    static boolean sharedDownstroke(byte[] ink, int w, int h, int x, float low, float high, float gap) {
        int len = Math.round(2*gap), start = Math.round(low+.62f*gap), prior = Math.round(high-.62f*gap);
        int radius = Math.round(.18f*gap);
        if (gap < 8 || prior-len < 0 || start+len>=h || x-radius<0 || x+radius>=w) return false;
        boolean shaft = false;
        for (int col=x-radius; col<=x+radius; col++) {
            int down=0, up=0;
            for (int dy=0; dy<len; dy++) {
                if ((ink[(start+dy)*w+col]&255)<160) down++;
                if ((ink[(prior-dy)*w+col]&255)<160) up++;
            }
            if (up>.55f*len) return false;
            if (down>=.91f*len) shaft=true;
        }
        return shaft;
    }
}
