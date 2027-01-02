// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.ComponentExtraction.componentSlice;
import static io.github.luckolite.interpreter.FadedBeamEvidence.sameUpstem;
import static io.github.luckolite.interpreter.FilledHeadContours.filledThirdCore;
import static io.github.luckolite.interpreter.FilledHeadContours.printedOpenOval;
import static io.github.luckolite.interpreter.HeaderHeadExclusions.sparseOvalBorrowsDivider;
import static io.github.luckolite.interpreter.HollowChordRecovery.enclosedHollowInk;
import static io.github.luckolite.interpreter.LedgerSpaceOwnership.hasAttachedStem;
import static io.github.luckolite.interpreter.PrintedStaffDiscovery.staffRuleAt;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.StaffHeadAssignment.nearestHeadStaff;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class HollowHeadEvidence {
    private HollowHeadEvidence() {}

    /**
     * A full-staff axis is ambiguous with a barline, not a new hollow-head shaft. This veto applies
     * only to additional raw recovery; ordinary labelled heads remain.
     */
    /** A physically capped shaft terminates before the outer rule. */
    static boolean paperCapInsideStaff(byte[] gray, int width, int height, Staff staff, int[] stem) {
        int x = stem[0], tip = stem[1], direction = stem[2];
        int edge = Math.round(direction < 0 ? staff.top : staff.bottom);
        float gap = staff.gap;
        int margin = (edge - tip) * direction;
        if (gray == null || x < 1 || x + 1 >= width || edge < 0 || edge >= height
                || margin < gap * .34f || margin > gap * 1.1f) return false;
        int white = 0;
        for (int offset = 1; offset <= margin - Math.round(gap * .14f); offset++) {
            int at = (tip + offset * direction) * width + x;
            if ((gray[at - 1] & 255) < 225 || (gray[at] & 255) < 225 || (gray[at + 1] & 255) < 225) {
                white = 0;
                continue;
            }
            if (++white >= Math.max(3, Math.round(gap * .23f))) return true;
        }
        return false;
    }

    static boolean hasWholeStaffAxis(
            byte[] gray, int width, int height, Staff staff, int x) {
        int top = Math.round(staff.top), bottom = Math.round(staff.bottom);
        if (x < 0 || x >= width || top < 0 || bottom >= height || bottom <= top) return true;
        int dark = 0, total = bottom - top + 1;
        for (int y = top; y <= bottom; y++) if ((gray[y * width + x] & 255) < 170) dark++;
        return dark >= total * .85f;
    }

    /** A clipped mask can cover only one rim of an isolated low member of a written half chord. */
    static boolean terminalBassHalfChordMember(
            byte[] labels, byte[] gray, byte[] original, int width, int height,
            Component head, Staff staff, MeasureRegion measure, List<Component> heads) {
        float gap = staff.gap;
        float depth = (head.centerY() - staff.bottom) / gap;
        float toClose = (measure.right() * width - head.centerX()) / gap;
        if (staff.count != 2 || staff.index != 1 || depth < .30f || depth > 1.05f
                || toClose < .65f || toClose > 2.1f
                || head.maxX() - head.minX() + 1 > gap * 1.14f
                || !sameRaster(gray, original)
                || hasAttachedStem(labels, width, height, head, gap)
                || StemAttachmentEvidence.attachedRawStem(gray, width, height, head, gap) != null
                || StemAttachmentEvidence.attachedRawStem(original, width, height, head, gap) != null) return false;

        // The model contour can be biased toward the left rim.
        float center = head.centerX() + gap * .15f;
        if (!PrintedCadenceDurations.hollowPocket(gray, width, height, center, head.centerY(), gap)
                || !PrintedCadenceDurations.hollowPocket(
                        original, width, height, center, head.centerY(), gap)) return false;

        float topMember = Float.POSITIVE_INFINITY, bottomMember = Float.NEGATIVE_INFINITY;
        boolean stemmed = false;
        for (Component peer : heads) {
            float above = (head.centerY() - peer.centerY()) / gap;
            if (above < 2.6f || above > 7.3f || Math.abs(peer.centerX() - head.centerX()) > gap * .85f
                    || peer.centerX() >= measure.right() * width
                    || !hasOpenCenter(labels, gray, width, height, peer, gap)
                    || !hasOpenCenter(labels, original, width, height, peer, gap)) continue;
            topMember = Math.min(topMember, peer.centerY());
            bottomMember = Math.max(bottomMember, peer.centerY());
            stemmed |= hasAttachedStem(labels, width, height, peer, gap);
            if (bottomMember - topMember >= gap * .8f && stemmed) return true;
        }
        return false;
    }

    /** A narrow model fragment can cover the attached edge rather than the center of a printed half. */
    // A higher chord tone can intrude into the top-left of a second's
    // bounding box. Split only the lower connected ink in that half.
    private static List<Component> displacedOpenSecond(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            Component head, Staff staff, ExactComponentMembers.Collector collector) {
        if (staff == null || staff.count != 2 || staff.index != 0 || collector == null
                || gray == raw || !sameRaster(gray, raw)) return List.of();
        float gap = staff.pitchGap;
        int width = head.maxX() - head.minX() + 1, height = head.maxY() - head.minY() + 1;
        if (gap < 9 || gap > 28 || width < 2.3f * gap || width > 3.1f * gap
                || height < 1.3f * gap || height > 1.85f * gap) return List.of();
        int seam = (head.minX() + head.maxX()) / 2;
        int start = secondSeam(labels, gray, raw, w, head.minX(), seam, head.minY(), gap);
        if (start < 0) return List.of();
        var lower = new Component(head.area(), head.minX(), head.maxX(), start, head.maxY(), head.centerX(), head.centerY());
        var a = CompactLedgerSteps.horizontalHeadSlice(labels, w, lower, head.minX(), seam);
        var b = CompactLedgerSteps.horizontalHeadSlice(labels, w, head, seam + 1, head.maxX());
        if (a == null || b == null || a.area() + b.area() != head.area()
                || Math.min(a.area(), b.area()) < .65f * gap * gap || a.centerY() - b.centerY() < .34f * gap
                || a.centerY() - b.centerY() > .68f * gap || b.centerX() - a.centerX() < gap
                || !printedOpenOval(labels, gray, w, h, a, gap) || !printedOpenOval(labels, gray, w, h, b, gap)
                || !printedOpenOval(labels, raw, w, h, b, gap)) return List.of();
        var lineage = collector.beginSplit(head, labels, w);
        if (lineage == null) return List.of();
        var parts = List.of(CompactLedgerSteps.horizontalHeadSlice(labels, w, lower, head.minX(), seam, lineage),
                CompactLedgerSteps.horizontalHeadSlice(labels, w, head, seam + 1, head.maxX(), lineage));
        return lineage.commit(parts) ? parts : List.of();
    }

    static int secondSeam(byte[] labels, byte[] gray, byte[] raw, int w, int left, int seam, int top, float gap) {
        int from = top - Math.round(3 * gap), to = top - Math.round(gap);
        if (from < 0 || seam + 1 >= w) return -1;
        int hits = 0;
        for (int y = from; y < to; y++) {
            for (int x = seam; x <= seam + 1; x++) {
                int i = y * w + x;
                if (labels[i] == OmrMeasurePostProcessor.STEM_OR_REST
                        && (gray[i] & 255) < 205 && (raw[i] & 255) < 205) {
                    hits++;
                    break;
                }
            }
        }
        if (hits < .86f * (to - from)) return -1;
        boolean intruder = false;
        int blank = 0;
        for (int y = top; y <= top + .65f * gap; y++) {
            int ink = 0;
            for (int x = left; x <= seam; x++) if (labels[y * w + x] == OmrMeasurePostProcessor.NOTEHEAD) ink++;
            if (ink > 0) {
                if (intruder && blank >= 2) return y;
                intruder |= ink >= .4f * gap;
                blank = 0;
            } else blank++;
        }
        return -1;
    }

    private static List<Component> splitOpenColumn(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            Component top, Component body, Staff staff, ExactComponentMembers.Collector collector) {
        if (staff == null || gray == null || raw == null) return List.of();
        float gap = staff.pitchGap;
        int rows = body.maxY() - body.minY() + 1;
        if (rows < 1.70f * gap || rows > 2.20f * gap
                || body.maxX() - body.minX() + 1 < gap * .88f || body.maxX() - body.minX() + 1 > gap * 1.64f
                || Math.abs(top.centerX() - body.centerX()) > gap*.32f
                || Math.abs(body.minY() - top.centerY() - gap*.5f) > gap*.22f
                || !filledThirdCore(labels, gray, w, top, gap)) return List.of();
        int cx = Math.round(top.centerX()), cy = Math.round(top.centerY() + gap);
        if (!PrintedNoteValues.stackedOpenPockets(gray, w, cx, cy, gap)
                || !PrintedNoteValues.stackedOpenPockets(raw, w, cx, cy, gap)) return List.of();
        var lineage = collector == null ? null : collector.beginSplit(body, labels, w);
        int cut = (body.minY() + body.maxY()) / 2;
        var mid = componentSlice(labels, w, body, body.minY(), cut, lineage);
        var low = componentSlice(labels, w, body, cut + 1, body.maxY(), lineage);
        if (mid == null || low == null || Math.abs(mid.centerX() - low.centerX()) > .34f * gap
                || !hasAttachedStem(labels, w, h, low, gap)) return List.of();
        if (lineage != null) lineage.commit(List.of(mid, low));
        return List.of(top, mid, low);
    }

    static List<Component> initialHeadSplit(byte[] labels, byte[] gray, byte[] annotationGray,
            int width, int height, Component original, List<Staff> staffs, List<Component> rawHeads, boolean packedSteps,
            IdentityHashMap<Component, Component> separateAttacks, ExactComponentMembers.Collector memberCollector,
            Map<Component, Integer> unlabelledHalfShafts) {
        if (ruledHalfBody(original, staffs, gray, annotationGray, width, height)
                && isolatedRuledHead(original, rawHeads)) {
            unlabelledHalfShafts.put(original, -1);
            return List.of(original);
        }
        List<Component> exactSplit = packedSteps ? CompactLedgerSteps.splitSteppedAttacks(labels, gray, width, height, original,
                staffs.get(0), memberCollector) : List.of();
        if (!exactSplit.isEmpty()) {
            for (var part : exactSplit) separateAttacks.put(part, original);
        } else exactSplit =
                StackedHeadSplitting.splitStackedHeads(
                        labels,
                        gray,
                        width,
                        height,
                        List.of(original),
                        staffs,
                        memberCollector);
        if (exactSplit.size() == 2) {
            var stack = splitOpenColumn(labels, gray, annotationGray, width, height,
                    exactSplit.get(0), exactSplit.get(1), nearestHeadStaff(staffs, original.centerY()), memberCollector);
            if (!stack.isEmpty()) {
                unlabelledHalfShafts.put(stack.get(1), -1);
                unlabelledHalfShafts.put(stack.get(2), -1);
                return stack;
            }
        }
        if (exactSplit.size() == 1 && exactSplit.get(0) == original) {
            var open = displacedOpenSecond(labels, gray, annotationGray, width, height, original,
                    nearestHeadStaff(staffs, original.centerY()), memberCollector);
            if (!open.isEmpty()) {
                for (var half : open) unlabelledHalfShafts.put(half, 1);
                return open;
            }
            var pair = darkCoreThird(labels, gray, annotationGray, width, height, original, staffs, memberCollector);
            if (!pair.isEmpty()) return pair;
        }
        return exactSplit;
    }

    // On a blurred scan the foreground mask and even midtones can fill
    // the gap between two dark ovals. Require both exposures to preserve
    // the same narrow waist between full-width cores.
    static int darkWaist(byte[] plane, int w, int left, int top, int right, int bottom, float gap) {
        int upper = 0, lower = 0, narrow = Integer.MAX_VALUE, cut = -1;
        float mid = (top + bottom) * .5f;
        for (int y = top; y <= bottom; y++) {
            int dark = 0;
            for (int i = y * w + left; i <= y * w + right; i++)
                if ((plane[i] & 255) <= 16) dark++;
            if (Math.abs(y - mid) <= gap * .18f) {
                if (dark < narrow) {
                    narrow = dark;
                    cut = y;
                }
            }
            if (dark >= gap * .9f) {
                if (y < mid) upper++;
                else lower++;
            }
        }
        return upper >= .32f * gap && lower >= .32f * gap && narrow >= .32f * gap
                && narrow <= .82f * gap ? cut : -1;
    }

    private static List<Component> darkCoreThird(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            Component parent, List<Staff> staffs, ExactComponentMembers.Collector collector) {
        if (gray == raw || !sameRaster(gray, raw)) return List.of();
        var staff = nearestHeadStaff(staffs, parent.centerY());
        if (staff == null || staff.gap < 9) return List.of();
        float gap = staff.gap;
        int height = parent.maxY() - parent.minY() + 1, width = parent.maxX() - parent.minX() + 1;
        if (height < 1.75f * gap || height > 2.25f * gap || width < gap || width > gap * 1.7f
                || parent.area() < 1.7f * gap * gap) return List.of();
        int cut = darkWaist(gray, w, parent.minX(), parent.minY(), parent.maxX(), parent.maxY(), gap);
        if (cut < 0 || cut != darkWaist(raw, w, parent.minX(), parent.minY(), parent.maxX(), parent.maxY(), gap))
            return List.of();
        var lineage = collector == null ? null : collector.beginSplit(parent, labels, w);
        var a = componentSlice(labels, w, parent, parent.minY(), cut, lineage);
        var b = componentSlice(labels, w, parent, cut + 1, parent.maxY(), lineage);
        if (a == null || b == null || Math.abs(a.centerX() - b.centerX()) > gap * .24f
                || Math.abs(b.centerY() - a.centerY() - gap) > gap * .18f
                || !filledThirdCore(labels, gray, w, a, gap) || !filledThirdCore(labels, gray, w, b, gap)
                || !filledThirdCore(labels, raw, w, a, gap) || !filledThirdCore(labels, raw, w, b, gap))
            return List.of();
        var parts = List.of(a, b);
        if (lineage != null) lineage.commit(parts);
        return parts;
    }

    // The upper counter of a ruled half head may be the only surviving aperture.
    // Confirm a single enclosed oval and its two ledger lines before splitting.
    private static boolean ruledHalfBody(Component c, List<Staff> staffs, byte[] a, byte[] b, int w, int h) {
        if (c.area() < 100 || a == b || !sameRaster(a,b)) return false;
        Staff st = nearestHeadStaff(staffs, c.centerY());
        if (st == null || st.count != 1 || st.gap < 11 || st.gap > 28 || c.centerY() > st.top - st.gap*1.5f)
            return false;
        float g = st.gap;
        int x = Math.round(c.centerX()), y = Math.round(c.centerY());
        if (c.maxX()-c.minX()+1 < .9f*g || c.maxX()-c.minX()+1 > 1.58f*g
                || c.maxY()-c.minY()+1 < .85f*g || c.maxY()-c.minY()+1 > 1.56f*g
                || x < 2*g || x+2*g >= w || y < 1.4f*g || y+2*g >= h
                || !pairedLedgerPocket(a,b,w,x,y,g)) return false;
        int[] u = attachedRawStem(a,w,h,c,g,0,170,4,null,1.8f);
        int[] v = attachedRawStem(b,w,h,c,g,0,170,4,null,1.8f);
        return u != null && v != null && u[2]==1 && v[2]==1
                && Math.abs(u[0]-v[0]) < .14f*g && Math.abs(u[1]-v[1]) < .3f*g
                && Math.abs(u[0]-c.minX()) < .22f*g && u[1]-y > 2.5f*g;
    }

    static boolean pairedLedgerPocket(byte[] a, byte[] b, int w, int x, int y, float g) {
        if (w <= 0 || a == null || b == null || a.length != b.length || !(g >= 11 && g <= 28)
                || x < 2*g || x+2*g >= w || y < 1.4f*g || y+2*g >= a.length/w) return false;
        int reach = Math.round(.79f*g);
        int center = -1;
        for (int i = 0; i < 2; i++) {
            int expected = i == 0 ? y : center + Math.round(g);
            int lo = -1, hi = -1;
            for (int r = expected-Math.round(g*.29f); r <= expected+Math.round(g*.29f); r++) {
                int hits = 0;
                for (int p = r*w + x - reach; p <= r*w + x + reach; p++)
                    if (Math.max(a[p]&255,b[p]&255)<125) hits++;
                if (hits < .88f*(2*reach+1)) continue;
                if (lo < 0) lo = r;
                hi = r;
            }
            if (lo < 0 || hi-lo > .44f*g) return false;
            if (i == 0) center = (lo+hi)/2;
            else if (Math.abs((lo+hi)*.5f-expected) > .22f*g) return false;
        }
        int pixels = 0, rows = 0;
        for (int r = center - Math.round(.52f*g); r <= center - .1f*g; r++) {
            int hits = 0;
            for (int col = x+1; col <= x+.50f*g; col++) {
                int p = r*w+col;
                if (Math.min(a[p]&255,b[p]&255)<106 || Math.max(a[p]&255,b[p]&255)<150) continue;
                boolean enclosed = true;
                for (int ray = 0; ray < 4; ray++) {
                    int dir = ray < 2 ? (ray == 0 ? -1 : 1) : (ray == 2 ? -w : w);
                    int d = 1;
                    while (d <= .55f*g && Math.max(a[p+d*dir]&255,b[p+d*dir]&255)>92) d++;
                    if (d > .55f*g) { enclosed = false; break; }
                }
                if (enclosed) hits++;
            }
            if (hits > 0) rows++;
            pixels += hits;
        }
        return rows >= 2 && pixels >= Math.max(3,Math.round(.016f*g*g));
    }

    private static boolean isolatedRuledHead(Component head, List<Component> others) {
        int span = head.maxX() - head.minX() + 1;
        for (var other : others) {
            if (other != head && other.area() > head.area() * .15f
                    && Math.abs(other.centerX() - head.centerX()) < span * .9f
                    && Math.abs(other.centerY() - head.centerY()) < span * 2.6f) return false;
        }
        return true;
    }

    static boolean clippedHollowDownstem(
            byte[] gray, byte[] raw, int width, int height, Component head, float gap) {
        int w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        if (!sameRaster(gray, raw) || gray == raw || gap < 12 || gap > 32) return false;
        boolean lowerFragment = w >= gap * .90f && w <= gap * 1.10f
                && h >= gap * .60f && h <= gap * .78f;
        if (!lowerFragment && (w < gap * .25f || w > gap * .60f
                || h < gap * .45f || h > gap * .90f)) return false;
        int[] preparedShaft = attachedRawStem(gray, width, height, head, gap, 0, 170, 4, null, 1.8f);
        if (preparedShaft == null || preparedShaft[2] != 1
                || Math.abs(preparedShaft[0] - head.minX()) > gap * .18f
                || preparedShaft[1] - head.centerY() > gap * (lowerFragment ? 3.8f : 3.5f)) return false;
        int[] printedShaft = attachedRawStem(raw, width, height, head, gap, 0, 170, 4, null, 1.8f);
        return printedShaft != null && printedShaft[2] == 1
                && Math.abs(preparedShaft[0] - printedShaft[0]) <= gap * .1f
                && Math.abs(preparedShaft[1] - printedShaft[1]) <= gap * .22f
                && WholeHeadPocketEvidence.clippedHalf(gray, width, height, head.centerX(), head.centerY(), gap, lowerFragment)
                && WholeHeadPocketEvidence.clippedHalf(raw, width, height, head.centerX(), head.centerY(), gap, lowerFragment);
    }

    static boolean hasOpenCenter(
            byte[] labels, byte[] gray, int width, int height, Component head, float gap) {
        float headWidth = head.maxX() - head.minX() + 1f;
        float headHeight = head.maxY() - head.minY() + 1f;
        float semanticFill = head.area() / Math.max(1f, headWidth * headHeight);
        // A merged pair of filled seconds has low rectangular fill too. When raw ink is
        // available require a real white pocket, not just the model component's outline.
        if (gray == null || gray.length != width * height) return semanticFill <= .62f;
        if (ShadedHollowPocket.proved(
                gray, width, height, head.minX(), head.minY(), head.maxX(), head.maxY(), gap)) return true;

        int left = Math.max(0, Math.round(head.centerX() - headWidth * .23f));
        int right = Math.min(width - 1, Math.round(head.centerX() + headWidth * .23f));
        int top = Math.max(0, Math.round(head.centerY() - headHeight * .28f));
        int bottom = Math.min(height - 1, Math.round(head.centerY() + headHeight * .28f));
        int samples = 0, brightHole = 0;
        for (int y = top; y <= bottom; y++)
            for (int x = left; x <= right; x++) {
                samples++;
                int index = y * width + x;
                // The segmentation model sometimes paints the complete oval as NOTEHEAD even when
                // the rendered page has a plainly white center. The raw page pixel is the direct
                // evidence for a hollow half/whole head; requiring a non-NOTEHEAD semantic label
                // here
                // converted those sustained notes to one-beat quarters and left silent measure
                // tails.
                if ((gray[index] & 0xff) >= 185) brightHole++;
            }
        if (samples >= 3 && brightHole >= Math.max(2, Math.round(samples * .34f))) return true;
        // A full-size oval crossed by a rule can retain only two tiny pockets.
        // Prove closed raw-ink topology instead of counting exterior corner pixels.
        if (headWidth >= gap * .95f
                && headWidth <= gap * 1.3f
                && headHeight >= gap * .65f
                && headHeight <= gap * 1.1f
                && centralHeadRule(gray, width, height, head, gap)
                && enclosedHollowInk(gray, width, head, true)) return true;
        // A tiny grace head or a fragmented model component can enclose a few antialiased
        // corner pixels without being a hollow half. Expanded pocket recovery is full-size only.
        if (headWidth < gap * 1.05f
                || headHeight < gap * .7f
                || headHeight < gap * .85f && headWidth < gap * 1.15f)
            return headWidth >= gap * .95f
                    && headHeight >= gap * .65f
                    && centralHeadRule(gray, width, height, head, gap)
                    && HollowChordRecovery.enclosedHollowInk(gray, width, head);
        // Tinted scans and staff lines leave gray, rather than white, enclosed pockets.
        // Adapt only this four-sided pocket test; the simple center test stays conservative.
        int[] shades = new int[256];
        int shadeCount = 0;
        int margin = Math.max(2, Math.round(gap));
        for (int y = Math.max(0, head.minY() - margin);
                y <= Math.min(height - 1, head.maxY() + margin);
                y++)
            for (int x = Math.max(0, head.minX() - margin);
                    x <= Math.min(width - 1, head.maxX() + margin);
                    x++) {
                shades[gray[y * width + x] & 255]++;
                shadeCount++;
            }
        int background = 255, seen = 0;
        for (int value = 0; value < 256; value++)
            if ((seen += shades[value]) >= shadeCount * .8) {
                background = value;
                break;
            }
        int pocketThreshold = Math.min(185, Math.max(145, background - 40));
        // A thick ledger/staff line can cover the middle of a hollow oval. Look for the
        // remaining enclosed white pockets above/below it, not just an average over its centre.
        // Requiring dark ink on both sides rejects the exterior corners of a filled/slanted head.
        int enclosed = 0, pocketRows = 0, abovePocket = 0, belowPocket = 0;
        for (int y = Math.max(head.minY() + 1, top - 2);
                y <= Math.min(head.maxY() - 1, bottom + 2);
                y++) {
            int rowHoles = 0;
            for (int x = Math.max(head.minX() + 1, left - 1);
                    x <= Math.min(head.maxX() - 1, right + 1);
                    x++) {
                if ((gray[y * width + x] & 0xff) < pocketThreshold) continue;
                boolean inkLeft = false, inkRight = false, inkAbove = false, inkBelow = false;
                for (int xx = head.minX(); xx < x; xx++)
                    if ((gray[y * width + xx] & 0xff) <= 135) {
                        inkLeft = true;
                        break;
                    }
                for (int xx = x + 1; xx <= head.maxX(); xx++)
                    if ((gray[y * width + xx] & 0xff) <= 135) {
                        inkRight = true;
                        break;
                    }
                for (int yy = head.minY(); yy < y; yy++)
                    if ((gray[yy * width + x] & 0xff) <= 135) {
                        inkAbove = true;
                        break;
                    }
                for (int yy = y + 1; yy <= head.maxY(); yy++)
                    if ((gray[yy * width + x] & 0xff) <= 135) {
                        inkBelow = true;
                        break;
                    }
                if (inkLeft && inkRight && inkAbove && inkBelow) rowHoles++;
            }
            enclosed += rowHoles;
            if (rowHoles >= 2) pocketRows++;
            if (y < head.centerY() - 1) abovePocket += rowHoles;
            if (y > head.centerY() + 1) belowPocket += rowHoles;
        }
        // Heavy outlines can leave small pockets above and below a staff rule.
        // Require more enclosed rows before accepting their smaller combined area.
        return pocketRows >= 2
                        && enclosed >= Math.max(4, Math.round(headWidth * headHeight * .055f))
                || headWidth <= gap * 1.3f && headHeight <= gap && pocketRows >= 3 && enclosed >= 6
                || headWidth <= gap * 1.3f
                        && headHeight <= gap * .95f
                        && enclosed >= 5
                        && abovePocket >= 2
                        && belowPocket >= 2
                        && centralHeadRule(gray, width, height, head, gap)
                || pocketRows >= Math.max(4, Math.round(gap * .22f))
                        && enclosed >= Math.max(8, Math.round(headWidth * headHeight * .04f))
                || fadedEnclosedHeadPocket(gray, width, head, gap, left, right, top, bottom)
                        && !filledSecondCores(labels, gray, width, head, gap);
    }

    // A staff rule can bound the white corner outside two touching ovals.
    // Require ink and notehead labels in both cores before rejecting that pocket.
    static boolean filledSecondCores(byte[] labels, byte[] gray, int width, Component head, float gap) {
        if (labels == null || labels.length != gray.length || head.maxX() - head.minX() + 1 < 1.8f * gap)
            return false;
        var pair = CompactLedgerSteps.sideBySideSeconds(labels, width, head, gap);
        return pair.size() == 2 && filledThirdCore(labels, gray, width, pair.get(0), gap)
                && filledThirdCore(labels, gray, width, pair.get(1), gap);
    }

    private static boolean centralHeadRule(
            byte[] gray, int width, int height, Component head, float gap) {
        int left = Math.max(0, head.minX() - Math.round(gap * .5f)),
                right = Math.min(width - 1, head.maxX() + Math.round(gap * .5f));
        for (int y = Math.max(0, Math.round(head.centerY()) - 1);
                y <= Math.min(height - 1, Math.round(head.centerY()) + 1);
                y++) {
            int ink = 0;
            for (int x = left; x <= right; x++) if ((gray[y * width + x] & 255) <= 135) ink++;
            if (ink >= (right - left + 1) * .9f) return true;
        }
        return false;
    }

    /** Rejoin separate mask rims only when the original ink proves one closed half head. */
    static void recoverHalfHeadFragments(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            List<Staff> staffs, List<MeasureRegion> measures, List<Component> heads,
            List<Component> recovered, Map<Component, Integer> halfShafts) {
        if (raw == null || staffs.size() < 2) return;
        boolean splitRasters = raw != gray;
        var ordered = new ArrayList<>(heads);
        ordered.sort(Comparator.comparingDouble(Component::centerX));
        var removed = java.util.Collections.newSetFromMap(new IdentityHashMap<Component, Boolean>());
        var joined = new ArrayList<Component>();
        for (int i = 0; i < ordered.size(); i++) {
            Component first = ordered.get(i);
            Staff staff = nearestHeadStaff(staffs, first.centerY());
            if (staff == null || staff.count != 2 || staff.index != 1
                    || staff.gap < 20 || staff.gap > 42 || removed.contains(first)
                    || !(halfRimSeed(first, staff.gap)
                            || splitRasters && leftOffsetHalfRim(first, staff.gap))) continue;
            for (int j = i + 1; j < ordered.size(); j++) {
                Component second = ordered.get(j);
                float separation = second.centerX() - first.centerX();
                if (separation > (splitRasters ? .72f : .58f) * staff.gap) break;
                if (removed.contains(second) || nearestHeadStaff(staffs, second.centerY()) != staff) continue;
                Component oval = separation <= .58f * staff.gap && halfRimSeed(first, staff.gap)
                        && halfRimSeed(second, staff.gap)
                        ? fragmentedHalfOval(labels, gray, raw, width, height, staff, staffs, measures, first, second)
                        : null;
                if (oval == null && splitRasters)
                    oval = offsetHalfOval(labels, gray, raw, width, height, staff, staffs, measures, first, second);
                if (oval == null) continue;
                removed.add(first);
                removed.add(second);
                joined.add(oval);
                halfShafts.put(oval, 1);
                for (var fragment : heads)
                    if (fragment.area() < staff.gap * staff.gap * .5f
                            && fragment.minX() >= oval.minX() && fragment.maxX() <= oval.maxX()
                            && fragment.minY() >= oval.minY() && fragment.maxY() <= oval.maxY()) removed.add(fragment);
                break;
            }
        }
        heads.removeAll(removed);
        recovered.removeAll(removed);
        heads.addAll(joined);
        recovered.addAll(joined);
    }

    /**
     * A divided mask can tie the hollow rims together between the bottom rule and ledger.
     * The two original pockets and a common capped stem prove the printed dyad.
     */
    static void recoverRuledHalfDyads(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            List<Staff> staffs, List<MeasureRegion> measures, List<Component> heads,
            List<Component> recovered, Map<Component, Integer> halfShafts) {
        if (raw == null || raw == gray || staffs.size() < 2) return;
        var ordered = new ArrayList<>(heads);
        ordered.sort(Comparator.comparingDouble(Component::centerX));
        var consumed = java.util.Collections.newSetFromMap(new IdentityHashMap<Component, Boolean>());
        var dyads = new ArrayList<Component>();
        for (int i = 0; i < ordered.size(); i++) {
            Component first = ordered.get(i);
            Staff staff = nearestHeadStaff(staffs, first.centerY());
            if (staff == null || staff.count != 2 || staff.index != 0 || staff.gap < 20 || staff.gap > 42
                    || consumed.contains(first)) continue;
            float gap = staff.gap;
            for (int j = i + 1; j < ordered.size(); j++) {
                Component second = ordered.get(j);
                if (second.centerX() - first.centerX() > gap * .35f) break;
                if (consumed.contains(second) || nearestHeadStaff(staffs, second.centerY()) != staff) continue;
                Component top = first.centerY() < second.centerY() ? first : second;
                Component bottom = top == first ? second : first;
                var pair = ruledHalfDyad(labels, gray, raw, width, height, staff, staffs, measures, top, bottom);
                if (pair.isEmpty()) continue;
                consumed.add(top);
                consumed.add(bottom);
                dyads.addAll(pair);
                break;
            }
        }
        heads.removeAll(consumed);
        recovered.removeAll(consumed);
        for (Component head : dyads) halfShafts.put(head, 1);
        heads.addAll(dyads);
        recovered.addAll(dyads);
    }

    /** Recover staff-ruled interiors of an upstem half chord between two labelled hollow members. */
    static void recoverRuledHalfChordInteriors(
            byte[] labels, byte[] gray, byte[] raw, int width, int height, List<Staff> staffs,
            List<MeasureRegion> measures, List<Component> heads, List<Component> recovered,
            Map<Component, Integer> halfShafts, Map<Component, Float> columns) {
        if (!sameRaster(gray, raw) || gray == raw) return;
        List<Component> anchors = new ArrayList<>(heads);
        anchors.sort(Comparator.comparingDouble(Component::centerX));
        for (int i = 0; i < anchors.size(); i++) {
            Component top = anchors.get(i);
            Staff staff = nearestHeadStaff(staffs, top.centerY());
            if (staff == null || staff.count != 2 || staff.index != 1 || recovered.contains(top)) continue;
            float gap = staff.gap;
            int x = Math.round(top.centerX());
            if (gap < 20 || gap > 42
                    || Math.abs(top.centerY() - staffRuleAt(staff, 0, x, width) + gap * 1.5f) > gap * .28f
                    || !hasAttachedStem(labels, width, height, top, gap)
                    || !hasOpenCenter(labels, gray, width, height, top, gap)
                    || !hasOpenCenter(labels, raw, width, height, top, gap)) continue;
            for (int j = i + 1; j < anchors.size(); j++) {
                Component side = anchors.get(j);
                float dx = side.centerX() - top.centerX();
                if (dx > gap * .80f) break;
                if (dx < gap * .38f || recovered.contains(side)
                        || Math.abs(side.centerY() - staffRuleAt(staff, 2, Math.round(side.centerX()), width)
                                + gap * .5f) > gap * .20f
                        || !hasOpenCenter(labels, gray, width, height, side, gap)
                        || !hasOpenCenter(labels, raw, width, height, side, gap)) continue;

                int bar = ScoreGeometry.containingMeasureForStaff(measures, top.centerX() / width, top.centerY() / height, staff, height);
                if (bar < 0 || bar != ScoreGeometry.containingMeasureForStaff(
                        measures, side.centerX() / width, side.centerY() / height, staff, height)) continue;
                Component first = ruledHalfChordInterior(labels, gray, raw, width, height, staff, heads, x, 0);
                Component second = ruledHalfChordInterior(labels, gray, raw, width, height, staff, heads, x, 1);
                if (first == null || second == null) continue;
                int blank = Math.max(1, Math.round(gap * .16f));
                int[] stem = attachedRawStem(gray, width, height, first, gap, blank, 207);
                int[] source = attachedRawStem(raw, width, height, first, gap, blank, 207);
                if (!sameUpstem(stem, source, gap)
                        || !sameUpstem(stem, attachedRawStem(gray, width, height, second, gap, blank, 207), gap)
                        || !sameUpstem(source, attachedRawStem(raw, width, height, second, gap, blank, 207), gap)
                        || top.centerY() - stem[1] < gap * 1.8f || top.centerY() - stem[1] > gap * 2.7f
                        || Math.abs(side.centerX() - stem[0]) > gap * .20f
                        || CurvedFlagEvidence.hasCurvedFlag(labels, gray, width, height, top, gap, stem[0], stem[1], true)
                        || CurvedFlagEvidence.hasCurvedFlag(labels, raw, width, height, top, gap, source[0], source[1], true)
                        || sparseOvalBorrowsDivider(raw, gray, width, height, measures, staffs, staff, first, stem))
                    continue;
                columns.put(top, top.centerX());
                columns.put(side, top.centerX());
                for (Component low : anchors) {
                    if (Math.abs(low.centerX() - top.centerX()) > gap * .28f
                            || low.centerY() <= staff.bottom
                            || !terminalBassHalfChordMember(
                                    labels, gray, raw, width, height, low, staff, measures.get(bar), heads)) continue;
                    columns.put(low, top.centerX());
                }
                for (Component member : List.of(first, second)) {
                    columns.put(member, top.centerX());
                    heads.removeIf(head -> head.area() < gap * gap * .18f
                            && head.minX() >= member.minX() && head.maxX() <= member.maxX()
                            && head.minY() >= member.minY() && head.maxY() <= member.maxY());
                    heads.add(member);
                    recovered.add(member);
                    halfShafts.put(member, 1);
                }
                break;
            }
        }
    }

    private static Component ruledHalfChordInterior(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Staff staff, List<Component> heads, int anchorX, int line) {
        float gap = staff.gap;
        int radius = Math.round(gap * .12f);
        int halfWidth = Math.round(gap * .54f), halfHeight = Math.round(gap * .40f);
        float rule = staffRuleAt(staff, line, anchorX, width);
        for (Component head : heads)
            if (head.area() >= gap * gap * .18f && Math.abs(head.centerX() - anchorX) < gap * .52f
                    && Math.abs(head.centerY() - rule) < gap * .30f) return null;

        for (int y = Math.round(rule) - radius; y <= Math.round(rule) + radius; y++)
            for (int x = anchorX - radius; x <= anchorX + radius; x++) {
                if (x - halfWidth < 0 || x + halfWidth >= width
                        || y - halfHeight < 0 || y + halfHeight >= height) continue;
                Component oval = hollowDyadBody(x, y, halfWidth, halfHeight);
                if (!printedOpenOval(labels, gray, width, height, oval, gap)
                        || !enclosedHollowInk(gray, width, oval, true)
                        || !enclosedHollowInk(raw, width, oval, true)) continue;
                int support = 0;
                for (int row = oval.minY(); row <= oval.maxY(); row++)
                    support += StemStrokeEvidence.rowLabelCount(labels, width, row, oval.minX(), oval.maxX(),
                            OmrMeasurePostProcessor.NOTEHEAD);
                if (support >= gap * gap * .013f) return oval;
            }
        return null;
    }

    private record RuledDyadCenter(int x, int y) {}

    private static List<Component> ruledHalfDyad(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Staff staff, List<Staff> staffs, List<MeasureRegion> measures, Component top, Component bottom) {
        float gap = staff.gap;
        var center = crownAndMergedRim(top, bottom, gap, staff.pitchGap);
        if (center == null) center = joinedMiddleAndLowerRim(top, bottom, gap, staff.pitchGap);
        if (center == null) return List.of();
        int x = center.x(), y = center.y(), lowerY = y + Math.round(staff.pitchGap);
        int halfWidth = Math.round(gap * .59f), halfHeight = Math.round(gap * .40f);
        if (Math.abs(staffRuleAt(staff, 4, x, width) - y) > gap * .14f
                || x - halfWidth < gap || x + halfWidth + gap >= width
                || y - halfHeight < 0 || lowerY + halfHeight >= height) return List.of();
        Component upper = hollowDyadBody(x, y, halfWidth, halfHeight);
        Component lower = hollowDyadBody(x, lowerY, halfWidth, halfHeight);
        if (!ruledHalfRim(labels, gray, width, height, upper, gap)
                || !ruledHalfRim(labels, raw, width, height, upper, gap)
                || !ruledHalfRim(labels, gray, width, height, lower, gap)
                || !ruledHalfRim(labels, raw, width, height, lower, gap)) return List.of();
        int[] original = ruledDyadStem(raw, width, height, upper, lower, gap);
        int[] analysis = ruledDyadStem(gray, width, height, upper, lower, gap);
        if (original == null || analysis == null || Math.abs(original[0] - analysis[0]) > gap * .10f
                || Math.abs(original[1] - analysis[1]) > gap * .25f
                || sparseOvalBorrowsDivider(raw, gray, width, height, measures, staffs, staff, upper, analysis))
            return List.of();
        return List.of(upper, lower);
    }

    private static RuledDyadCenter crownAndMergedRim(Component crown, Component merged, float gap, float pitchGap) {
        int span = merged.maxY() - merged.minY() + 1, breadth = merged.maxX() - merged.minX() + 1;
        if (crown.area() < gap * gap * .06f || crown.area() > gap * gap * .16f
                || crown.maxY() - crown.minY() + 1 > gap * .36f
                || span < gap * 1.35f || span > gap * 1.7f
                || breadth < gap * 1.10f || breadth > gap * 1.55f
                || merged.minY() - crown.maxY() < 0 || merged.minY() - crown.maxY() > gap * .16f) return null;
        int x = Math.round(merged.maxX() - gap * .55f), y = crown.maxY();
        int halfWidth = Math.round(gap * .59f), lowerY = y + Math.round(pitchGap);
        if (crown.minX() < x - halfWidth || crown.maxX() > x + halfWidth * .45f
                || Math.abs(merged.centerY() - lowerY) > gap * .18f) return null;
        return new RuledDyadCenter(x, y);
    }

    /** The upper crown can disappear from the mask, leaving a middle join and a separate lower rim. */
    private static RuledDyadCenter joinedMiddleAndLowerRim(Component middle, Component lower, float gap,
            float pitchGap) {
        int midWidth = middle.maxX() - middle.minX() + 1, midHeight = middle.maxY() - middle.minY() + 1;
        int footWidth = lower.maxX() - lower.minX() + 1, footHeight = lower.maxY() - lower.minY() + 1;
        int seam = lower.minY() - middle.maxY();
        if (middle.area() < gap * gap * .26f || middle.area() > gap * gap * .48f
                || lower.area() < gap * gap * .14f || lower.area() > gap * gap * .36f
                || midWidth < gap * .70f || midWidth > gap
                || midHeight < gap * .83f || midHeight > gap * 1.12f
                || footWidth < gap * .72f || footWidth > gap * 1.06f
                || footHeight < gap * .37f || footHeight > gap * .58f
                || seam < 0 || seam > gap * .22f || Math.abs(middle.centerX() - lower.centerX()) > gap * .12f)
            return null;
        int x = Math.round((middle.centerX() + lower.centerX()) * .5f);
        int y = middle.minY() - Math.max(1, Math.round(gap * .035f));
        float middleOffset = middle.centerY() - y, lowerOffset = lower.centerY() - (y + Math.round(pitchGap));
        if (middleOffset < gap * .36f || middleOffset > gap * .65f
                || lowerOffset < gap * .15f || lowerOffset > gap * .38f) return null;
        return new RuledDyadCenter(x, y);
    }

    static Component hollowDyadBody(int x, int y, int halfWidth, int halfHeight) {
        return new Component((2 * halfWidth + 1) * (2 * halfHeight + 1),
                x - halfWidth, x + halfWidth, y - halfHeight, y + halfHeight, x, y);
    }

    private static int[] ruledDyadStem(byte[] gray, int width, int height,
            Component upper, Component lower, float gap) {
        int blank = Math.max(1, Math.round(gap * .16f));
        int[] first = attachedRawStem(gray, width, height, upper, gap, blank, 202);
        int[] last = attachedRawStem(gray, width, height, lower, gap, blank, 202);
        if (first == null || last == null || first[2] != -1 || last[2] != -1
                || Math.abs(first[0] - last[0]) > gap * .10f || Math.abs(first[1] - last[1]) > gap * .20f
                || upper.centerY() - first[1] > gap * 4.25f) return null;
        return first;
    }

    private static boolean halfRimFragment(Component head, float gap) {
        int w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        return w >= gap * .54f && w <= gap * .98f
                && h >= gap * .38f && h <= gap * .69f
                && head.area() >= gap * gap * .16f && head.area() < gap * gap * .46f;
    }

    private static boolean halfRimSeed(Component head, float gap) {
        return halfRimFragment(head, gap)
                || head.area() >= gap * gap * .06f && head.area() < gap * gap * .16f
                        && head.maxX() - head.minX() + 1 >= gap * .27f
                        && head.maxY() - head.minY() + 1 >= gap * .26f;
    }

    private static Component fragmentedHalfOval(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Staff staff, List<Staff> staffs, List<MeasureRegion> measures, Component first, Component second) {
        float gap = staff.gap;
        Component upper = first.centerY() < second.centerY() ? first : second;
        Component lower = upper == first ? second : first;
        int overlap = Math.min(upper.maxX(), lower.maxX()) - Math.max(upper.minX(), lower.minX()) + 1;
        boolean dividedByRule = halfRimFragment(upper, gap) && halfRimFragment(lower, gap)
                && overlap >= gap * .42f && Math.abs(upper.centerX() - lower.centerX()) <= gap * .27f
                && Math.abs(lower.minY() - upper.maxY()) <= gap * .13f;
        // A much smaller upper-left rim can survive a diagonal break in a hollow
        // head in a space. It still needs its opposite rim, not an isolated dash.
        boolean diagonalBreak = !halfRimFragment(upper, gap) && halfRimFragment(lower, gap)
                && upper.centerX() + gap * .29f < lower.centerX() && overlap >= -gap * .12f
                && lower.minY() - upper.maxY() >= 0 && lower.minY() - upper.maxY() <= gap * .20f;
        if (!dividedByRule && !diagonalBreak) return null;
        int margin = Math.round(gap * .09f);
        int left = Math.min(upper.minX(), lower.minX()) - margin;
        int right = Math.max(upper.maxX(), lower.maxX()) + margin;
        int top = upper.minY(), bottom = lower.maxY();
        if (left < gap || right + gap >= width || top < 0 || bottom >= height
                || right - left + 1 > gap * 1.40f || bottom - top + 1 > gap * 1.30f) return null;
        float x = (left + right) * .5f, seam = (upper.maxY() + lower.minY()) * .5f;
        float y = Float.NaN;
        for (int i = 0; i < (dividedByRule ? 5 : 4); i++) {
            float rule = staffRuleAt(staff, i, Math.round(x), width);
            float slot = dividedByRule ? rule
                    : (rule + staffRuleAt(staff, i + 1, Math.round(x), width)) * .5f;
            if (Math.abs(slot - seam) <= gap * .16f) {
                y = slot;
                break;
            }
        }
        if (!Float.isFinite(y) || y <= top || y >= bottom) return null;
        var oval = new Component(upper.area() + lower.area(), left, right, top, bottom, x, y);
        if (!ruledHalfRim(labels, gray, width, height, oval, gap)
                || raw != gray && !ruledHalfRim(labels, raw, width, height, oval, gap)) return null;

        int blank = Math.max(1, Math.round(gap * .16f));
        int[] own = attachedRawStem(gray, width, height, oval, gap, blank, 202);
        int[] original = raw == gray ? own : attachedRawStem(raw, width, height, oval, gap, blank, 202);
        if (own == null || original == null || own[2] != -1 || original[2] != -1
                || Math.abs(own[0] - original[0]) > gap * .13f
                || Math.abs(own[1] - original[1]) > gap * .28f
                || y - original[1] > gap * 4.25f
                || sparseOvalBorrowsDivider(raw, gray, width, height, measures, staffs, staff, oval, own))
            return null;
        return oval;
    }

    private static boolean leftOffsetHalfRim(Component head, float gap) {
        int width = head.maxX() - head.minX() + 1, height = head.maxY() - head.minY() + 1;
        return head.area() >= gap * gap * .025f && head.area() <= gap * gap * .10f
                && width >= gap * .22f && width <= gap * .46f
                && height >= gap * .13f && height <= gap * .43f;
    }

    /** The right mouth of an open head can own most of the label while its left rim is split off. */
    private static Component offsetHalfOval(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Staff staff, List<Staff> staffs, List<MeasureRegion> measures, Component left, Component right) {
        float gap = staff.gap;
        int rimWidth = right.maxX() - right.minX() + 1, rimHeight = right.maxY() - right.minY() + 1;
        float dx = right.centerX() - left.centerX(), dy = right.centerY() - left.centerY();
        if (!leftOffsetHalfRim(left, gap) || dx < gap * .46f || dy < gap * .13f || dy > gap * .31f
                || rimWidth < gap * .54f || rimWidth > gap * 1.04f
                || rimHeight < gap * .67f || rimHeight > gap * .84f
                || right.area() < gap * gap * .21f || right.area() > gap * gap * .41f) return null;
        int x = Math.round((left.minX() + right.maxX()) * .5f - gap * .11f);
        float bottom = staffRuleAt(staff, 4, x, width);
        int step = Math.round(2 * (bottom - right.centerY()) / staff.pitchGap);
        if (step < -1 || step > 7 || (step & 1) == 0) return null;
        int y = Math.round(bottom - step * staff.pitchGap * .5f - gap * .10f);
        int halfWidth = Math.round(gap * .58f), halfHeight = Math.round(gap * .38f);
        if (x - halfWidth < gap || x + halfWidth + gap >= width || y - halfHeight < 0
                || y + halfHeight >= height || Math.abs(left.centerY() - y) > gap * .18f) return null;
        Component oval = hollowDyadBody(x, y, halfWidth, halfHeight);
        if (!ruledHalfRim(labels, gray, width, height, oval, gap)
                || !ruledHalfRim(labels, raw, width, height, oval, gap)) return null;
        int blank = Math.max(1, Math.round(gap * .16f));
        int[] own = attachedRawStem(gray, width, height, oval, gap, blank, 202);
        int[] original = attachedRawStem(raw, width, height, oval, gap, blank, 202);
        if (own == null || original == null || own[2] != -1 || original[2] != -1
                || Math.abs(own[0] - original[0]) > gap * .10f || Math.abs(own[1] - original[1]) > gap * .25f
                || y - original[1] > gap * 4.25f
                || sparseOvalBorrowsDivider(raw, gray, width, height, measures, staffs, staff, oval, own))
            return null;
        return oval;
    }

    /** Snap a sparse stem-owned oval to independently printed rails rather than a partial mask rim. */
    static void recenterSparseBassHalves(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Staff staff, List<Staff> staffs, List<MeasureRegion> measures,
            List<SymbolStemHeadRecovery.Head> sparse, List<Component> heads, List<Component> recovered,
            Map<Component, Integer> halfShafts) {
        float gap = staff.gap;
        if (gap < 20 || gap > 42) return;
        for (var seed : sparse) {
            if (nearestHeadStaff(staffs, seed.y()) != staff) continue;
            var oval = recenteredBassHalf(labels, gray, raw, width, height, staff, staffs, measures, seed);
            if (oval == null) continue;
            var overlaps = new ArrayList<Component>();
            boolean independent = false;
            for (Component head : heads) {
                if (Math.abs(head.centerX() - oval.centerX()) > gap * .50f
                        || Math.abs(head.centerY() - oval.centerY()) > gap * .43f) continue;
                if (halfShafts.containsKey(head)
                        || printedSecondPair(labels, gray, raw, width, height, head, gap)
                        || filledBassHeadOwnsSeparateInk(raw, gray, width, height, head, oval, gap)) {
                    independent = true;
                    break;
                }
                overlaps.add(head);
            }
            if (independent) continue;
            heads.removeAll(overlaps);
            recovered.removeAll(overlaps);
            heads.add(oval);
            recovered.add(oval);
            halfShafts.put(oval, 1);
        }
    }

    // The centroid of two displaced notes can fall within half a space of one
    // shaft. A replacement for a partial rim must not consume the other oval.
    private static boolean printedSecondPair(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, float gap) {
        var pair = CompactLedgerSteps.sideBySideSeconds(labels, width, head, gap);
        if (pair.size() != 2) return false;
        for (var part : pair)
            if (!printedOpenOval(labels, raw, width, height, part, gap)
                    || !printedOpenOval(labels, gray, width, height, part, gap)) return false;
        return true;
    }

    private static boolean filledBassHeadOwnsSeparateInk(byte[] raw, byte[] gray, int width, int height,
            Component fragment, Component oval, float gap) {
        if (!FilledHeadContours.printedFilledOval(raw, width, fragment, gap) || !FilledHeadContours.printedFilledOval(gray, width, fragment, gap))
            return false;
        // A clipped hollow rim can look solid in its smaller box. Only replace it when both
        // rasters attach that fragment to the same physical shaft as the complete original oval.
        int blank = Math.max(1, Math.round(gap * .16f));
        return !sameUpstem(attachedRawStem(raw, width, height, fragment, gap, blank, 202),
                        attachedRawStem(raw, width, height, oval, gap, blank, 202), gap)
                || !sameUpstem(attachedRawStem(gray, width, height, fragment, gap, blank, 202),
                        attachedRawStem(gray, width, height, oval, gap, blank, 202), gap);
    }

    private static Component recenteredBassHalf(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Staff staff, List<Staff> staffs, List<MeasureRegion> measures, SymbolStemHeadRecovery.Head seed) {
        float gap = staff.gap;
        var coarse = new Component(seed.area(), seed.left(), seed.right(), seed.top(), seed.bottom(), seed.x(), seed.y());
        int blank = Math.max(1, Math.round(gap * .16f));
        int[] rough = attachedRawStem(raw, width, height, coarse, gap, blank, 202);
        if (rough == null || rough[2] != -1) return null;
        int x = Math.round(rough[0] - gap * .51f), shoulder = Math.round(gap * 1.45f);
        float[] left = PrintedDirectionStaff.printedRules(raw, width, height, x - shoulder, staff.bottom, gap);
        float[] right = PrintedDirectionStaff.printedRules(raw, width, height, x + shoulder, staff.bottom, gap);
        if (left == null || right == null || Math.abs(left[0] - right[0]) > gap * .12f
                || Math.abs(left[1] - right[1]) > gap * .08f) return null;
        float bottom = (left[0] + right[0]) * .5f, localGap = (left[1] + right[1]) * .5f;
        int step = Math.round((bottom - seed.y()) * 2 / localGap);
        if (step < -1 || step > 7) return null;
        int y = Math.round(bottom - step * localGap * .5f);
        int halfWidth = Math.round(gap * .58f), halfHeight = Math.round(gap * .39f);
        if (Math.abs(x - seed.x()) > gap * .23f || Math.abs(y - seed.y()) > gap * .28f
                || x - halfWidth < gap || x + halfWidth + gap >= width
                || y - halfHeight < 0 || y + halfHeight >= height) return null;
        var oval = hollowDyadBody(x, y, halfWidth, halfHeight);
        if (!ruledHalfRim(labels, gray, width, height, oval, gap)
                || !ruledHalfRim(labels, raw, width, height, oval, gap)) return null;
        int ink = 0;
        for (int row = oval.minY(); row <= oval.maxY(); row++)
            ink += StemStrokeEvidence.rowLabelCount(labels, width, row, oval.minX(), oval.maxX(), OmrMeasurePostProcessor.NOTEHEAD);
        if (ink < gap * gap * .025f) return null;
        int[] source = attachedRawStem(raw, width, height, oval, gap, blank, 202);
        int[] prepared = attachedRawStem(gray, width, height, oval, gap, blank, 202);
        if (!sameUpstem(source, prepared, gap) || !sameUpstem(source, rough, gap)
                || y - source[1] < gap * 2.9f || y - source[1] > gap * 4.25f
                || sparseOvalBorrowsDivider(raw, gray, width, height, measures, staffs, staff, oval, prepared))
            return null;
        if (hasWholeStaffAxis(gray, width, height, staff, prepared[0])
                && !(paperCapInsideStaff(gray, width, height, staff, prepared)
                        && paperCapInsideStaff(raw, width, height, staff, source))) return null;
        return oval;
    }

    private static boolean ruledHalfRim(byte[] labels, byte[] gray, int width, int height, Component oval, float gap) {
        return HollowLedgerCenter.straddles(gray, width, height, oval.centerX(), oval.centerY(), gap)
                && printedOpenOval(labels, gray, width, height, oval, gap)
                && enclosedHollowInk(gray, width, oval, true)
                && HollowChordRecovery.independentHollowContours(gray, width, height, oval, gap);
    }

    // At large scales the two bowls of a second can fragment into one symbol
    // and a partial head. Reconstruct only two fully closed, printed bowls.
    static void recoverOpenSeconds(
            byte[] labels, byte[] gray, byte[] raw, int width, int height, List<Staff> staffs,
            List<Component> symbols, List<Component> heads, java.util.Set<Component> reserved,
            Map<Component, Integer> shafts, Map<Component, Float> columns) {
        if (!sameRaster(gray, raw) || !sameRaster(gray, labels)
                || gray.length != (long) width * height) return;
        compactOpenSeconds(labels, gray, raw, width, height, staffs, heads, reserved, shafts, columns);
        boolean large = false;
        for (var staff : staffs) if (staff.pitchGap >= 16) large = true;
        if (!large || symbols.isEmpty()) return;
        var seeds = new ArrayList<Component>();
        for (var group : List.of(symbols, heads))
            for (var item : group)
                if (item.area() >= 80 && item.maxX() - item.minX() >= 12) seeds.add(item);
        for (var seed : seeds) {
            var staff = nearestHeadStaff(staffs, seed.centerY());
            if (staff == null) continue;
            var pair = openSecond(labels, gray, raw, width, height, seed, staff);
            if (pair == null) continue;
            var left = pair.heads().get(0);
            var right = pair.heads().get(1);
            float gap = staff.pitchGap;
            float x = (left.centerX() + right.centerX()) * .5f, y = (left.centerY() + right.centerY()) * .5f;
            Component fragment = null, otherSide = null;
            boolean conflict = false;
            for (var other : heads) {
                if (Math.abs(other.centerX() - x) > 1.35f * gap || Math.abs(other.centerY() - y) > .98f * gap)
                    continue;
                if (reserved.contains(other) || columns.containsKey(other)
                        || Math.abs(other.centerY() - y) > .5f * gap || other.minX() < x - gap * 1.55f
                        || other.maxX() > x + gap * 1.55f || other.maxY() - other.minY() > 1.68f * gap) {
                    conflict = true;
                    break;
                }
                if (fragment == null) fragment = other;
                else if (otherSide == null && (fragment.centerX() - x) * (other.centerX() - x) < 0
                        && Math.abs(fragment.centerX() - other.centerX()) > .81f * gap
                        && (fragment.centerY() - other.centerY()) * (fragment.centerX() - other.centerX()) < 0
                        && Math.min(fragment.area(), other.area()) < .35f * gap * gap)
                    otherSide = other;
                else {
                    conflict = true;
                    break;
                }
            }
            if (conflict) continue;
            if (fragment != null) heads.remove(fragment);
            if (otherSide != null) heads.remove(otherSide);
            for (var part : pair.heads()) {
                heads.add(part);
                columns.put(part, left.centerX());
                shafts.put(part, pair.stem());
            }
        }
    }

    /** Small open seconds can arrive as one rim and one separate head. Refit the pair only
     * to a single printed shaft, two diagonal openings and surviving ink for both members. */
    private static void compactOpenSeconds(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            List<Staff> staffs, List<Component> heads, java.util.Set<Component> reserved,
            Map<Component, Integer> shafts, Map<Component, Float> columns) {
        // A single source raster can show the same shaft and both openings.
        // A supplied second plane must still agree at every sampled location.
        if (!MergedHeadGroups.hasCompactStaff(staffs)) return;
        for (Component seed : List.copyOf(heads)) {
            if (seed.area() < 4 || reserved.contains(seed)
                    || shafts.containsKey(seed) || columns.containsKey(seed)) continue;
            Staff staff = nearestHeadStaff(staffs, seed.centerY());
            if (staff == null) continue;
            float g = staff.pitchGap;
            if (g < 5 || g > 8 || seed.area() > 1.7f * g * g || seed.maxX() - seed.minX() > 1.9f * g
                    || seed.centerX() < 3 * g || seed.centerX() >= width - 3 * g
                    || seed.centerY() < 4.5f * g || seed.centerY() >= height - 4.5f * g) continue;
            float bottom = staff.pitchBottom + staff.pitchSlope * (seed.centerX() - width * .5f);
            int first = Math.round((bottom - seed.centerY()) * 2 / g);
            if (first < -1 || first > 9) continue;
            var support = compactOpenShaft(labels, gray, raw, width, seed, bottom, g, first);
            if (support == null) continue;
            int axis = support.axis(), step = support.step(), stem = support.stem();
            int offset = Math.round(.56f * g);
            int left = axis - offset, right = axis + offset;
            int low = Math.round(bottom - step * .5f * g), high = Math.round(bottom - (step + 1) * .5f * g);
            boolean fringe = seed.area() > 1.4f * g * g || seed.maxX() - seed.minX() > 1.65f * g;
            int lowerContrast = pairedAperture(gray, raw, width, left, low, g);
            if (lowerContrast < 85) continue;
            int upperContrast = pairedAperture(gray, raw, width, right, high, g);
            if (upperContrast < 85) continue;
            Component a = null, b = null;
            boolean blocked = false;
            for (Component near : heads) {
                if (Math.abs(near.centerX() - axis) > 1.4f * g || Math.abs(near.centerY() - low) > 1.5f * g) continue;
                boolean lower = near.centerX() < axis;
                if (reserved.contains(near) || columns.containsKey(near) || shafts.containsKey(near)
                        || Math.abs(near.centerX() - (lower ? left : right)) > .46f * g
                        || Math.abs(near.centerY() - (lower ? low : high)) > .32f * g
                        || (near != seed && near.maxX() - near.minX() > 1.65f * g)
                        || near.maxY() - near.minY() > 1.32f * g
                        || (lower ? a : b) != null) {
                    blocked = true;
                    break;
                }
                if (lower) a = near;
                else b = near;
            }
            if (blocked || seed != a && seed != b) continue;
            if (fringe && a != null && b != null) continue;
            if (a == null || b == null) {
                int x = a == null ? left : right, y = a == null ? low : high;
                int count = 0, accidental = 0, r = Math.round(.5f * g);
                for (int v = y - r; v <= y + r; v++)
                    for (int u = x - r; u <= x + r; u++) {
                        int at = v * width + u;
                        if (Math.max(gray[at] & 255, raw[at] & 255) >= 175) continue;
                        if (labels[at] == OmrMeasurePostProcessor.SYMBOL) count++;
                        if (labels[at] == OmrMeasurePostProcessor.CLEF_OR_KEY) accidental++;
                    }
                // A partial merge or a bowl labeled as an accidental needs stronger
                // contrast on both heads. A second shaft could be a real flat or voice.
                if ((count < .36f * g * g || fringe)
                        && (Math.max(count, accidental) < .36f * g * g
                                || Math.min(lowerContrast, upperContrast) < 110
                                || outerHalfStroke(gray, raw, width, x, y, g, a == null ? -1 : 1))) continue;
            }
            if (a != null) heads.remove(a);
            if (b != null) heads.remove(b);
            int ry = Math.round(.44f * g);
            for (int i = 0; i < 2; i++) {
                int x = i == 0 ? left : right, y = i == 0 ? low : high;
                var part = new Component(Math.round(.77f * g * g), x - offset, x + offset, y - ry, y + ry, x, y);
                heads.add(part);
                shafts.put(part, stem);
                columns.put(part, (float) axis);
            }
        }
    }

    // At a radius rounding boundary, a staff line can mask one rim on the
    // corrected plane. Both images must independently confirm the inner slit.
    private static int pairedAperture(byte[] gray, byte[] raw, int width, int x, int y, float gap) {
        int corrected = HollowChordRecovery.miniatureSlit(gray, width, x, y, gap);
        if (corrected < 70 || raw == gray) return corrected;
        int source = HollowChordRecovery.miniatureSlit(raw, width, x, y, gap);
        int lower = Math.min(corrected, source);
        if (lower >= 85 || lower < 70 || Math.max(source, corrected) < 85) return lower;
        int radius = Math.round(.32f * gap) - 1;
        return radius >= 2 && HollowChordRecovery.miniatureSlitAtRadius(gray, width, x, y, radius) >= 100
                && HollowChordRecovery.miniatureSlitAtRadius(raw, width, x, y, radius) >= 100 ? 85 : lower;
    }

    private static boolean outerHalfStroke(
            byte[] gray, byte[] raw, int width, int x, int y, float gap, int side) {
        for (int dx = Math.round(.3f * gap); dx <= .9f * gap; dx++) {
            for (int direction = -1; direction <= 1; direction += 2) {
                int ink = 0;
                for (int dy = Math.round(.65f * gap); dy <= 1.85f * gap; dy++) {
                    int at = (y + direction * dy) * width + x + side * dx;
                    if (Math.min(gray[at] & 255, raw[at] & 255) < 190) ink++;
                }
                if (ink >= gap) return true;
            }
        }
        return false;
    }

    private record OpenShaft(int axis, int stem, int step) {}

    // Each seed could be on either side of the shaft. Distinct axes are competing readings.
    private static OpenShaft compactOpenShaft(byte[] labels, byte[] gray, byte[] raw, int width,
            Component seed, float bottom, float g, int first) {
        int axis = 0, stem = 0, step = 0, best = 0;
        for (int member = 0; member < 2; member++) {
            int low = first - member;
            int orientation = member == 0 ? 1 : -1;
            int y = Math.round(bottom - (low + .5f) * .5f * g);
            for (int dx = 1; dx <= 1.05f * g; dx++) {
                int x = Math.round(seed.centerX()) + orientation * dx;
                for (int side = -1; side <= 1; side += 2) {
                    int shaft = 0, ink = 0;
                    for (int dy = Math.round(.95f * g); dy <= 3.05f * g; dy++) {
                        int at = (y - dy * side) * width + x;
                        int shade = Math.max(gray[at] & 255, raw[at] & 255);
                        if (shade > 198) {
                            ink = 0;
                            break;
                        }
                        if (labels[at] == OmrMeasurePostProcessor.STEM_OR_REST) shaft++;
                        ink += 255 - shade;
                    }
                    if (shaft < .95f * g || ink == 0) continue;
                    if (best != 0 && (Math.abs(x - axis) > .3f * g || side != stem || low != step)) {
                        best = -1;
                        break;
                    }
                    if (ink > best) {
                        best = ink;
                        axis = x;
                        stem = side;
                        step = low;
                    }
                }
                if (best < 0) break;
            }
            if (best < 0) break;
        }
        return best <= 0 ? null : new OpenShaft(axis, stem, step);
    }

    private static StemmedPair openSecond(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component seed, Staff staff) {
        float g = staff.pitchGap;
        int w = seed.maxX() - seed.minX() + 1, h = seed.maxY() - seed.minY() + 1;
        if (!(g >= 16 && g <= 36) || w < .78f * g || w > 3.15f * g || h < .52f * g || h > 1.8f * g
                || seed.area() < .27f * g * g) return null;
        int center = (seed.minX() + seed.maxX()) / 2, mid = (seed.minY() + seed.maxY()) / 2;
        if (w >= 1.7f * g && h >= .92f * g)
            return HollowChordRecovery.openSecondAt(labels, gray, raw, width, height, center, mid, staff);
        // Separate symbol fragments can describe the individual bowls. Both
        // interpretations still require a shared shaft and two closed heads.
        if (h > 1.3f * g || w > 1.55f * g) return null;
        int dx = Math.round(.55f * g), dy = Math.round(.25f * g);
        var first = HollowChordRecovery.openSecondAt(labels, gray, raw, width, height, center + dx, mid - dy, staff);
        var second = HollowChordRecovery.openSecondAt(labels, gray, raw, width, height, center - dx, mid + dy, staff);
        return first == null ? second : second == null ? first : null;
    }

    /**
     * Light outlines around a ledger-obscured hollow head can miss the dark wall cutoff. Require
     * substantial enclosed area over several rows, with independently darker ink on all four sides
     * of every accepted pixel.
     */
    private static boolean fadedEnclosedHeadPocket(
            byte[] gray,
            int width,
            Component head,
            float gap,
            int left,
            int right,
            int top,
            int bottom) {
        float w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        // An upright numeral can have two open bowls that satisfy four ray
        // tests. This fallback is for a horizontal note oval, not a tall glyph.
        if (w < gap * 1.1f || h < gap * .9f || h > w * 1.05f) return false;
        int enclosed = 0, rows = 0, fadedEnclosed = 0, fadedRows = 0, fadedPeak = 0;
        for (int y = Math.max(head.minY() + 1, top - 2);
                y <= Math.min(head.maxY() - 1, bottom + 2);
                y++) {
            int row = 0, fadedRow = 0;
            for (int x = Math.max(head.minX() + 1, left - 1);
                    x <= Math.min(head.maxX() - 1, right + 1);
                    x++) {
                int pocket = gray[y * width + x] & 255;
                if (pocket < 185) continue;
                int l = 255, r = 255, a = 255, b = 255;
                for (int xx = head.minX(); xx < x; xx++) l = Math.min(l, gray[y * width + xx] & 255);
                for (int xx = x + 1; xx <= head.maxX(); xx++)
                    r = Math.min(r, gray[y * width + xx] & 255);
                for (int yy = head.minY(); yy < y; yy++) a = Math.min(a, gray[yy * width + x] & 255);
                for (int yy = y + 1; yy <= head.maxY(); yy++)
                    b = Math.min(b, gray[yy * width + x] & 255);
                int wall = Math.max(Math.max(l, r), Math.max(a, b));
                if (wall <= 200 && pocket >= wall + 30) {
                    if (wall <= 180) row++;
                    if (wall > 135) {
                        fadedRow++;
                        fadedPeak = Math.max(fadedPeak, pocket);
                    }
                }
            }
            enclosed += row;
            if (row >= 2) rows++;
            fadedEnclosed += fadedRow;
            if (fadedRow >= 2) fadedRows++;
        }
        return rows >= 3 && enclosed >= Math.max(8, Math.round(w * h * .055f))
                || fadedPeak >= 200
                        && fadedRows >= 3
                        && fadedEnclosed >= Math.max(8, Math.round(w * h * .025f));
    }
}
