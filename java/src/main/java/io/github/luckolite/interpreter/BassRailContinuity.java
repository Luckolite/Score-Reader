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

    /** Blurred parallel beams can merge into one broad strip with small mask islands inside. */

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

    record BassBeamStrip(int top, int bottom) {}
}
