// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.EnsembleKeySignatures.completeHeaderTreble;
import static io.github.luckolite.interpreter.EnsembleKeySignatures.headerPrintedFrame;
import static io.github.luckolite.interpreter.StaffHeadAssignment.nearestHeadStaff;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class DoubleBarAccidentals {
    private DoubleBarAccidentals() {}

    /** Recover a mixed-label sharp only in a separated slot after a full double bar. */
    static byte[] normalizeDoubleBarSharps(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> staffs,
            List<Component> noteHeads,
            List<Component> glyphs,
            List<Component> symbols) {
        byte[] result = labels;
        List<Component> seeds = null;
        byte[] ink = null;
        int[] queue = null, largest = null;
        for (Staff staff : staffs)
            for (MeasureRegion measure : measures) {
                float cy = (staff.top + staff.bottom) * .5f, gap = staff.pitchGap;
                if (cy < measure.top() * height || cy > measure.bottom() * height) continue;
                float boundary = measure.left() * width;
                if (!SignatureCancellationInk.hasDoubleBar(labels, gray, width, height, boundary, staff)) continue;
                if (seeds == null) {
                    if (noteHeads == null)
                        noteHeads = ComponentExtraction.findComponents(labels, width, height, OmrMeasurePostProcessor.NOTEHEAD);
                    seeds = new ArrayList<>(noteHeads.size() + glyphs.size() + symbols.size());
                    seeds.addAll(noteHeads);
                    seeds.addAll(glyphs);
                    seeds.addAll(symbols);
                }
                for (Component seed : seeds) {
                    if (seed.centerX() < boundary + gap * .2f
                            || seed.centerX() > boundary + gap * 2.1f
                            || seed.centerY() < staff.top - gap * 1.7f
                            || seed.centerY() > staff.bottom + gap * 1.7f) continue;
                    int left = Math.max(0, Math.round(seed.centerX() - gap * .7f)),
                            right = Math.min(width - 1, Math.round(seed.centerX() + gap * .7f));
                    int top = Math.max(0, Math.round(seed.centerY() - gap * 2.5f)),
                            bottom = Math.min(height - 1, Math.round(seed.centerY() + gap * 2.5f));
                    if (left < boundary + gap * .05f) continue;
                    int w = right - left + 1, h = bottom - top + 1, size = w * h;
                    // The selected glyph must fit inside the crop with a one-pixel border.
                    if (w - 2 < Math.round(gap * .65f) || h - 2 < gap * 1.55f) continue;
                    // A first played chord must not be swallowed as a signature.
                    float firstHead = Float.POSITIVE_INFINITY;
                    for (Component head : noteHeads)
                        if (head.centerX() > right
                                && Math.abs(head.centerY() - cy) < gap * 5
                                && head.minY() <= staff.bottom + gap * 3
                                && head.maxY() >= staff.top - gap * 3)
                            firstHead = Math.min(firstHead, head.minX());
                    if (!Float.isFinite(firstHead)) continue;
                    if (ink == null || ink.length < size) {
                        ink = new byte[size];
                        queue = new int[size];
                        largest = new int[size];
                    }
                    int cropInk = 0;
                    for (int y = 0; y < h; y++) {
                        int row = (top + y) * width + left, cropRow = y * w;
                        for (int x = 0; x < w; x++) {
                            byte v = labels[row + x];
                            boolean marked = v != 0 && v != 4;
                            ink[cropRow + x] = marked ? (byte) 3 : 0;
                            if (marked) cropInk++;
                        }
                    }
                    if (cropInk < 3 || cropInk < gap * gap * .42f) continue;
                    // The flood clears each candidate pixel. Restore only the largest glyph.
                    int largestSize = 0;
                    for (int origin = 0; origin < size; origin++) {
                        if (ink[origin] == 0) continue;
                        int tail = 1;
                        queue[0] = origin;
                        ink[origin] = 0;
                        for (int head = 0; head < tail; head++) {
                            int at = queue[head], xx = at % w, yy = at / w;
                            for (int ny = Math.max(0, yy - 1); ny <= Math.min(h - 1, yy + 1); ny++)
                                for (int nx = Math.max(0, xx - 1);
                                        nx <= Math.min(w - 1, xx + 1);
                                        nx++) {
                                    int next = ny * w + nx;
                                    if (ink[next] != 0) {
                                        ink[next] = 0;
                                        queue[tail++] = next;
                                    }
                                }
                        }
                        if (tail > largestSize) {
                            largestSize = tail;
                            int[] previousLargest = largest;
                            largest = queue;
                            queue = previousLargest;
                        }
                    }
                    if (largestSize < 3) continue;
                    int l = w, r = -1, t = h, b = -1;
                    long sumX = 0, sumY = 0;
                    for (int i = 0; i < largestSize; i++) {
                        int at = largest[i], y = at / w, x = at - y * w;
                        ink[at] = 3;
                        l = Math.min(l, x);
                        r = Math.max(r, x);
                        t = Math.min(t, y);
                        b = Math.max(b, y);
                        sumX += x;
                        sumY += y;
                    }
                    if (l == 0 || r == w - 1 || t == 0 || b == h - 1) continue;
                    Component glyph = new Component(largestSize, l, r, t, b,
                            sumX / (float) largestSize, sumY / (float) largestSize);
                    if (firstHead - (left + glyph.centerX()) < gap * 1.35f) continue;
                    if (!AccidentalPitchCenters.isSharpGlyph(ink, w, h, new AccidentalCandidate(glyph, (byte) 3), gap))
                        continue;
                    if (result == labels) result = labels.clone();
                    for (int i = 0; i < largestSize; i++) {
                        int at = largest[i], y = at / w, x = at - y * w;
                        result[(top + y) * width + left + x] = 3;
                    }
                }
            }
        return result;
    }

    /** A treble clef's round lower tip may be split into the notehead class. */
    static boolean isTrebleTailHead(
            byte[] labels,
            int width,
            int height,
            Component head,
            List<Staff> staffs,
            List<Component> glyphs) {
        Staff staff = nearestHeadStaff(staffs, head.centerY());
        if (staff == null) return false;
        float gap = staff.pitchGap;
        if (head.centerY() < staff.pitchBottom + gap * .25f
                || head.centerY() > staff.pitchBottom + gap * 1.6f
                || head.maxX() - head.minX() + 1 > gap * 1.2f
                || head.maxY() - head.minY() + 1 > gap * 1.2f) return false;
        for (Component original : glyphs) {
            Component glyph =
                    BassClefHeaders.joinTrebleCurl(
                            BassClefHeaders.joinSmallTrebleFragments(original, glyphs, staff), glyphs, staff);
            float gh = glyph.maxY() - glyph.minY() + 1, gw = glyph.maxX() - glyph.minX() + 1;
            if (gh < gap * 4.8f
                    || gh > gap * 8.8f
                    || gw < gap * 1.25f
                    || gw > gap * 3.4f
                    || glyph.area() < gap * gap * 1.65f
                    || glyph.minY() >= staff.top - gap * .35f
                    || glyph.maxY() <= staff.bottom + gap * .2f
                    || Math.abs(glyph.centerY() - (staff.top + staff.bottom) * .5f) >= gap * 1.1f
                    || head.minX() < glyph.minX()
                    || head.maxX() > glyph.maxX()
                    || head.maxY() > glyph.maxY() + gap * .3f) continue;
            // Require direct contact with clef ink, not merely a nearby note below it.
            for (int y = head.minY(); y <= head.maxY(); y++)
                for (int x = head.minX(); x <= head.maxX(); x++) {
                    if (labels[y * width + x] != OmrMeasurePostProcessor.NOTEHEAD) continue;
                    for (int dy = -1; dy <= 1; dy++)
                        for (int dx = -1; dx <= 1; dx++) {
                            int xx = x + dx, yy = y + dy;
                            if (xx < glyph.minX()
                                    || xx > glyph.maxX()
                                    || yy < glyph.minY()
                                    || yy > glyph.maxY()
                                    || xx < 0
                                    || xx >= width
                                    || yy < 0
                                    || yy >= height) continue;
                            if (labels[yy * width + xx] == OmrMeasurePostProcessor.CLEF_OR_KEY)
                                return true;
                        }
                }
        }
        return false;
    }

    /** The complete printed key body owns a bounded mask body inside its bounds. */
    private static boolean completeHeaderSharpOwnsHead(
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            List<Component> heads,
            List<Component> clefs,
            List<Component> symbols) {
        if (staff.pitchTrack == null || !staff.pitchTrack.verified() || head.centerX() > width * .25f)
            return false;
        Staff printed = headerPrintedFrame(staff, head.centerX());
        float gap = printed.gap;
        if (head.area() > gap * gap * 2f
                || head.maxX() - head.minX() + 1 > gap * 1.6f
                || head.maxY() - head.minY() + 1 > gap * 3.2f) return false;
        var candidates = new ArrayList<AccidentalCandidate>();
        for (Component c : clefs)
            candidates.add(new AccidentalCandidate(c, OmrMeasurePostProcessor.CLEF_OR_KEY));
        for (Component c : symbols)
            candidates.add(new AccidentalCandidate(c, OmrMeasurePostProcessor.SYMBOL));
        Component clef = null;
        for (AccidentalCandidate c : candidates)
            if (c.component().maxX() < head.minX()
                    && head.centerX() - c.component().maxX() < gap * 3
                    && completeHeaderTreble(c.component(), staff))
                if (clef == null || c.component().maxX() > clef.maxX()) clef = c.component();
        if (clef == null)
            clef =
                    OpeningSignatureRuns.fragmentedHeaderClef(
                            candidates, gray, width, height, staff, head.maxX() + gap * 1.8f);
        if (clef == null
                || !completeHeaderTreble(clef, staff)
                || clef.maxX() >= head.minX()
                || head.centerX() - clef.maxX() > gap * 3) return false;
        var glyphs =
                OpeningSignatureRuns.printedHeaderSymbols(
                        gray, width, height, clef.maxX() + gap * .2f, clef.maxX() + gap * 10.5f, staff);
        if (!EnsembleKeySignatures.headerSharpOwnsFragment(glyphs, head, clef, staff)) return false;
        for (SignatureGlyph glyph : glyphs)
            if (EnsembleKeySignatures.firstPrintedHeaderSharp(glyph, clef, staff)
                    && glyph.printedBody() != null
                    && EnsembleKeySignatures.headerSharpOwnsFragment(List.of(glyph), head, clef, staff)) {
                Component body = glyph.printedBody();
                float first = Float.MAX_VALUE;
                for (Component main : heads) {
                    Staff local = headerPrintedFrame(staff, main.centerX());
                    if (main != head
                            && !EnsembleKeySignatures.headerSharpOwnsFragment(List.of(glyph), main, clef, staff)
                            && main.area() > gap * gap * .35f
                            && main.maxX() - main.minX() + 1 > gap * .75f
                            && main.maxY() - main.minY() + 1 > gap * .4f
                            && main.minX() > clef.maxX()
                            && main.centerY() >= local.top - local.gap * 3
                            && main.centerY() <= local.bottom + local.gap * 3)
                        first = Math.min(first, main.minX());
                }
                if (first > body.maxX() + gap * 1.5f && first < body.maxX() + gap * 10) return true;
            }
        return false;
    }

    /** The complete printed key body owns a bounded mask body inside its bounds. */
    private static boolean completeHeaderFlatOwnsHead(
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            List<Component> heads,
            List<Component> clefs,
            List<Component> symbols) {
        if (staff.pitchTrack == null || !staff.pitchTrack.verified() || head.centerX() > width * .25f)
            return false;
        Staff printed = headerPrintedFrame(staff, head.centerX());
        float gap = printed.gap;
        if (head.area() > gap * gap * 2f
                || head.maxX() - head.minX() + 1 > gap * 1.6f
                || head.maxY() - head.minY() + 1 > gap * 3.2f) return false;
        var candidates = new ArrayList<AccidentalCandidate>();
        for (Component c : clefs)
            candidates.add(new AccidentalCandidate(c, OmrMeasurePostProcessor.CLEF_OR_KEY));
        for (Component c : symbols)
            candidates.add(new AccidentalCandidate(c, OmrMeasurePostProcessor.SYMBOL));
        Component clef = null;
        for (AccidentalCandidate c : candidates)
            if (c.component().maxX() < head.minX()
                    && head.centerX() - c.component().maxX() < gap * 3
                    && completeHeaderTreble(c.component(), staff))
                if (clef == null || c.component().maxX() > clef.maxX()) clef = c.component();
        if (clef == null)
            clef =
                    OpeningSignatureRuns.fragmentedHeaderClef(
                            candidates, gray, width, height, staff, head.maxX() + gap * 1.8f);
        if (clef == null
                || !completeHeaderTreble(clef, staff)
                || clef.maxX() >= head.minX()
                || head.centerX() - clef.maxX() > gap * 3) return false;
        var glyphs =
                OpeningSignatureRuns.printedHeaderSymbols(
                        gray, width, height, clef.maxX() + gap * .2f, clef.maxX() + gap * 10.5f, staff);
        if (!headerFlatOwnsFragment(glyphs, head, clef, staff)) return false;
        for (SignatureGlyph glyph : glyphs)
            if (firstPrintedHeaderFlat(glyph, clef, staff)
                    && glyph.printedBody() != null
                    && headerFlatOwnsFragment(List.of(glyph), head, clef, staff)) {
                Component body = glyph.printedBody();
                float first = Float.MAX_VALUE;
                for (Component main : heads) {
                    Staff local = headerPrintedFrame(staff, main.centerX());
                    if (main != head
                            && !headerFlatOwnsFragment(List.of(glyph), main, clef, staff)
                            && main.area() > gap * gap * .35f
                            && main.maxX() - main.minX() + 1 > gap * .75f
                            && main.maxY() - main.minY() + 1 > gap * .4f
                            && main.minX() > clef.maxX()
                            && main.centerY() >= local.top - local.gap * 3
                            && main.centerY() <= local.bottom + local.gap * 3)
                        first = Math.min(first, main.minX());
                }
                if (first > body.maxX() + gap * 1.5f && first < body.maxX() + gap * 10) return true;
            }
        return false;
    }

    /**
     * Small connected header crossbars belong to a symbolic glyph, not a chord. This establishes
     * ownership only; it does not infer an accidental value.
     */
    static boolean isOwnedHeaderCrossbar(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            List<Staff> staffs,
            List<Component> heads,
            List<Component> clefs,
            List<Component> symbols) {
        if (gray == null) return false;
        Staff staff = nearestHeadStaff(staffs, head.centerY());
        if (staff == null) return false;
        if (completeHeaderSharpOwnsHead(gray, width, height, head, staff, heads, clefs, symbols))
            return true;
        if (completeHeaderFlatOwnsHead(gray, width, height, head, staff, heads, clefs, symbols))
            return true;
        Staff local = headerPrintedFrame(staff, head.centerX());
        float gap = staff.pitchTrack != null ? local.gap : staff.pitchGap;
        float top = staff.pitchTrack != null ? local.top : staff.pitchBottom - gap * 4;
        float bottom = top + gap * 4;
        if (head.area() > gap * gap * .5f
                || head.maxX() - head.minX() + 1 > gap * 1.05f
                || head.maxY() - head.minY() + 1 > gap * .8f
                || head.centerX() > width * .25f
                || head.centerY() < top - gap * .8f
                || head.centerY() > bottom + gap * .8f
                || StemAttachmentEvidence.attachedRawStem(gray, width, height, head, gap * .65f, 2, 180) != null
                || HollowHeadEvidence.hasOpenCenter(labels, gray, width, height, head, gap)) return false;
        boolean clef = false;
        List<Component> parts = new ArrayList<>(clefs);
        parts.addAll(symbols);
        for (Component seed : clefs) {
            if (seed.area() < gap * gap * .6f
                    || seed.maxX() >= head.minX() - gap * .6f
                    || head.minX() - seed.maxX() > gap * 4
                    || Math.abs(seed.centerY() - (top + gap * 2)) > gap * 2) continue;
            Component joined = seed;
            for (int pass = 0; pass < 3; pass++)
                for (Component part : parts) {
                    if (part.minX() >= joined.minX()
                            && part.maxX() <= joined.maxX()
                            && part.minY() >= joined.minY()
                            && part.maxY() <= joined.maxY()) continue;
                    if (part.area() < gap * gap * .025f
                            || part.minX() < seed.minX() - gap * .8f
                            || part.maxX() > head.minX() - gap * .6f
                            || part.maxX() > seed.maxX() + gap * 1.2f
                            || part.minY() < top - gap * 3
                            || part.maxY() > bottom + gap * 1.8f
                            || part.minY() > joined.maxY() + gap * 1.2f
                            || part.maxY() < joined.minY() - gap * 1.2f) continue;
                    int area = joined.area() + part.area();
                    joined =
                            new Component(
                                    area,
                                    Math.min(joined.minX(), part.minX()),
                                    Math.max(joined.maxX(), part.maxX()),
                                    Math.min(joined.minY(), part.minY()),
                                    Math.max(joined.maxY(), part.maxY()),
                                    (joined.centerX() * joined.area() + part.centerX() * part.area())
                                            / area,
                                    (joined.centerY() * joined.area() + part.centerY() * part.area())
                                            / area);
                }
            if (joined.maxY() - joined.minY() >= gap * 5
                    && joined.maxY() - joined.minY() <= gap * 8.8f
                    && joined.maxX() - joined.minX() >= gap * 1.25f
                    && joined.maxX() - joined.minX() <= gap * 4
                    && joined.area() >= gap * gap * 3
                    && joined.minY() < top - gap * .6f
                    && joined.maxY() > bottom + gap * .2f) {
                clef = true;
                break;
            }
        }
        if (!clef) return false;
        for (Component other : heads) {
            if (other == head
                    || other.area() > gap * gap * .5f
                    || other.maxX() - other.minX() + 1 > gap * 1.05f
                    || other.maxY() - other.minY() + 1 > gap * .8f
                    || Math.abs(other.centerX() - head.centerX()) > gap * .3f
                    || Math.abs(other.centerY() - head.centerY()) < gap * .8f
                    || Math.abs(other.centerY() - head.centerY()) > gap * 1.4f
                    || StemAttachmentEvidence.attachedRawStem(gray, width, height, other, gap * .65f, 2, 180) != null
                    || HollowHeadEvidence.hasOpenCenter(labels, gray, width, height, other, gap)) continue;
            boolean following = false;
            for (Component main : heads)
                if (main.area() > gap * gap * .65f
                        && main.minX() > Math.max(head.maxX(), other.maxX()) + gap
                        && main.minX() < Math.max(head.maxX(), other.maxX()) + gap * 6
                        && nearestHeadStaff(staffs, main.centerY()) == staff) {
                    following = true;
                    break;
                }
            if (!following) continue;
            boolean primarySlot =
                    Math.abs((other.centerY() + head.centerY()) * .5f - top) <= gap * .25f;
            boolean orderedSecond = false;
            // The next signature sharp is a fourth below the first. Its faded spine
            // may lose the extreme tips, but two connected bars plus the independently
            // owned first glyph establish the ordered header pair, not a played chord.
            if (!primarySlot
                    && Math.abs((other.centerY() + head.centerY()) * .5f - (top + gap * 1.5f))
                            <= gap * .3f)
                for (Component before : heads)
                    if (before.centerX() < head.centerX() - gap * .7f
                            && before.centerX() > head.centerX() - gap * 2.2f
                            && Math.abs(before.centerY() - top) < gap * .65f
                            && isOwnedHeaderCrossbar(
                                    labels, gray, width, height, before, staffs, heads, clefs,
                                    symbols)) {
                        orderedSecond = true;
                        break;
                    }
            int left = Math.round(Math.min(head.minX(), other.minX()) - gap * .6f),
                    right = Math.round(Math.max(head.maxX(), other.maxX()) + gap * .6f);
            int first = Math.min(head.minY(), other.minY()), last = Math.max(head.maxY(), other.maxY());
            int y0 = Math.round(first - gap * .8f), y1 = Math.round(last + gap * .8f);
            int reach = Math.round(gap * .6f), probe = Math.max(2, Math.round(gap * .16f));
            if (left < reach || right + reach >= width || y0 < probe || y1 + probe >= height)
                continue;
            int w = right - left + 1, h = y1 - y0 + 1;
            byte[] ink = new byte[w * h];
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++)
                    if ((gray[(y0 + y) * width + left + x] & 255) < 235
                            && (HeaderHeadExclusions.headerInkContrast(gray, width, left + x, y0 + y, reach) >= 12
                                    || (gray[(y0 + y - probe) * width + left + x] & 255) < 235
                                            && (gray[(y0 + y + probe) * width + left + x] & 255)
                                                    < 235
                                            && HeaderHeadExclusions.headerInkContrast(
                                                            gray,
                                                            width,
                                                            left + x,
                                                            y0 + y - probe,
                                                            reach)
                                                    >= 12
                                            && HeaderHeadExclusions.headerInkContrast(
                                                            gray,
                                                            width,
                                                            left + x,
                                                            y0 + y + probe,
                                                            reach)
                                                    >= 12)) ink[y * w + x] = 5;
            // A faded staff crossing may interrupt an otherwise narrow upright spine.
            // Bridge only short vertical gaps; separate crossbars remain unconnected.
            byte[] originalInk = ink.clone();
            for (int x = 1; x < w - 1; x++)
                for (int y = 1; y < h - 1; y++)
                    if (originalInk[y * w + x] == 0 && originalInk[(y - 1) * w + x] != 0) {
                        int end = y;
                        while (end < h - 1
                                && originalInk[end * w + x] == 0
                                && end - y < Math.round(gap * .35f)) end++;
                        if (end < h - 1 && originalInk[end * w + x] != 0)
                            for (int fill = y; fill < end; fill++) ink[fill * w + x] = 5;
                    }
            Component glyph = AccidentalRailEvidence.retainSeedConnectedInk(ink, w, h, head, left, y0);
            if (glyph == null) continue;
            if (glyph.minX() == 0
                    || glyph.maxX() == w - 1
                    || glyph.minY() == 0
                    || glyph.maxY() == h - 1
                    || glyph.maxY() - glyph.minY() < gap * (orderedSecond ? 1.85f : 2)
                    || glyph.maxY() - glyph.minY() > gap * 3.8f
                    || glyph.maxX() - glyph.minX() > gap * 1.8f
                    || y0 + glyph.minY() > first - gap * (orderedSecond ? .1f : .3f)
                    || y0 + glyph.maxY() < last + gap * (orderedSecond ? .1f : .3f)) continue;
            int shared = 0;
            for (int y = other.minY(); y <= other.maxY(); y++)
                for (int x = other.minX(); x <= other.maxX(); x++)
                    if (ink[(y - y0) * w + x - left] != 0) shared++;
            if (shared >= other.area() * .5f
                    && (primarySlot
                            || orderedSecond
                            || AccidentalPitchCenters.isSharpGlyph(
                                    ink,
                                    w,
                                    h,
                                    new AccidentalCandidate(glyph, OmrMeasurePostProcessor.SYMBOL),
                                    gap))) return true;
        }
        return false;
    }

    static Map<Component, Component> splitNaturalHeads(
            byte[] labels, byte[] gray, byte[] raw, int width, int height,
            List<Component> heads, List<Staff> staffs, List<Component> rejected) {
        var owners = new IdentityHashMap<Component, Component>();
        if (gray == null || raw == null || labels == null || gray.length != raw.length) return owners;
        for (Component top : heads) {
            Staff staff = nearestHeadStaff(staffs, top.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (top.area() > gap * gap * .4f || top.maxY() - top.minY() > gap * .65f
                    || top.minX() < 2 * gap || top.maxX() > width - 2 * gap
                    || top.minY() < 2 * gap || top.maxY() > height - 3 * gap) continue;
            for (Component bottom : heads) {
                float dy = bottom.centerY() - top.centerY();
                if (dy < gap * .63f || dy > gap * 1.02f || bottom.area() > gap * gap * .4f
                        || bottom.maxY() - bottom.minY() > gap * .65f
                        || Math.abs(bottom.centerX() - top.centerX()) > gap * .18f) continue;
                float x = (top.centerX() + bottom.centerX()) * .5f;
                float y = (top.centerY() + bottom.centerY()) * .5f;
                if (!SoftPrintedGlyph.tips(labels, width, x, y, gap)
                        || !SoftPrintedGlyph.natural(gray, width, height, x, y, gap)
                        || !SoftPrintedGlyph.natural(raw, width, height, x, y, gap)) continue;
                Component owner = null;
                for (Component next : heads) {
                    if (next.minX() <= Math.max(top.maxX(), bottom.maxX())
                            || next.centerX() - x > gap * 1.6f || next.area() < gap * gap * .5f
                            || Math.abs(next.centerY() - y) > gap * .25f) continue;
                    if (owner != null) {
                        owner = null;
                        break;
                    }
                    owner = next;
                }
                if (owner == null) continue;
                rejected.add(top);
                rejected.add(bottom);
                owners.put(owner, top);
            }
        }
        return owners;
    }

    private static boolean detachedRuleTip(byte[] gray, byte[] raw, int w, int h, Component head,
            Staff staff, List<Component> heads) {
        float gap = staff.pitchGap;
        if (staff.count != 2 || staff.index != 0 || !(gap >= 12 && gap <= 26)
                || raw == gray || !RasterEvidence.sameRaster(gray, raw) || head.area() > 1.02f * gap * gap
                || head.maxX() - head.minX() + 1 > gap * 1.26f || head.maxY() - head.minY() + 1 > gap * 1.18f)
            return false;
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        if (Math.abs(PrintedStaffDiscovery.staffRuleAt(staff, 4, x, w) - gap - y) > .18f * gap
                || !separatedRuleIsland(gray, raw, w, h, x, y, gap)
                || attachedRawStem(gray, w, h, head, gap) != null
                || attachedRawStem(raw, w, h, head, gap) != null) return false;
        // The upper ledger note owns the descending shaft. A genuine lower
        // chord member would join the shaft, not sit centred past its end.
        for (Component owner : heads) {
            if (Math.abs(owner.minX() - x) > gap * .3f || owner.area() < 1.55f * gap * gap
                    || y - owner.centerY() < 5 * gap || y - owner.centerY() > 7.5f * gap) continue;
            int[] a = attachedRawStem(gray, w, h, owner, gap);
            int[] b = attachedRawStem(raw, w, h, owner, gap);
            if (a != null && b != null && Math.abs(a[0] - x) <= .28f * gap
                    && Math.abs(b[0] - x) <= .28f * gap && Math.abs(a[0] - b[0]) <= .15f * gap
                    && Math.min(a[1], b[1]) >= y - 1.2f * gap) return true;
        }
        return false;
    }

    static boolean separatedRuleIsland(byte[] gray, byte[] raw, int w, int h, int x, int y, float gap) {
        if (x < 2 * gap || x + 2 * gap >= w || y < gap || y + gap >= h) return false;
        int inner = Math.round(gap), outer = Math.round(1.4f * gap);
        for (int dir = -1; dir <= 1; dir += 2) {
            if (!LedgerHeadRecovery.ruledShoulder(gray, raw, w, x, y, gap, 0, dir, inner, outer)) return false;
            boolean clear = false;
            for (int j = Math.round(.63f * gap); j <= .92f * gap; j++) {
                int offset = (y + dir * j) * w + x;
                int darkest = 255;
                for (int i = -inner; i <= inner; i++)
                    darkest = Math.min(darkest, Math.min(gray[offset+i] & 255, raw[offset+i] & 255));
                if (darkest >= 140) {
                    clear = true;
                    break;
                }
            }
            if (!clear) return false;
        }
        return true;
    }

    static boolean bottomRuleMark(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            Component head, Staff staff, List<Component> heads) {
        float gap = staff.pitchGap;
        if (detachedRuleTip(gray, raw, w, h, head, staff, heads)) return true;
        if (gap < 10 || gap > 30 || staff.count != 2 || !RasterEvidence.sameRaster(gray, raw) || labels == null
                || head.area() > gap*gap*.42f || head.maxX()-head.minX() > gap*1.05f
                || head.maxY()-head.minY() > gap*.9f) return false;
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        int bottom = Math.round(PrintedStaffDiscovery.staffRuleAt(staff, 4, x, w));
        if (Math.abs(y-bottom) > .69f*gap || !bottomRuleInk(labels, gray, raw, w, h, x, bottom, gap))
            return false;
        // The performance mark lies below an independent upper attack.
        for (var owner : heads) {
            float dy = y - owner.centerY();
            if (dy > 4*gap && dy < 8*gap && Math.abs(x-owner.centerX()) < .82f*gap
                    && owner.area() > .65f*gap*gap) return true;
        }
        return false;
    }

    /** A hairpin, accent or italic dynamic lying on the last rail can produce
     * small note masks. Protect independent shafts and short ledger lines. */
    static boolean bottomRuleInk(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            int x, int bottom, float gap) {
        int span = Math.round(2*gap), depth = Math.round(.5f*gap);
        if (x < span || x+span >= w || bottom < span || bottom+span >= h) return false;
        int broadest = 0;
        for (int y = bottom-depth; y <= bottom+depth; y++) {
            int ink = 0;
            for (int u = x-span; u <= x+span; u++) {
                int p = y*w+u;
                if (labels[p] == OmrMeasurePostProcessor.SYMBOL && (gray[p]&255)<185 && (raw[p]&255)<185)
                    ink++;
            }
            broadest = Math.max(broadest,ink);
        }
        if (broadest < 3*gap) return false;
        int reach = Math.round(.78f*gap);
        for (int u = x-reach; u <= x+reach; u++) {
            int dark = 0;
            for (int y = bottom-span; y <= bottom+span; y++) {
                int p = y*w+u;
                if (Math.abs(y-bottom) < gap && labels[p] == OmrMeasurePostProcessor.STEM_OR_REST)
                    return false;
                dark = (gray[p]&255)<175 || (raw[p]&255)<175 ? dark+1 : 0;
                if (dark > 1.72f*gap) return false;
            }
        }
        return true;
    }

    private static boolean firstPrintedHeaderFlat(
            SignatureGlyph glyph, Component clef, Staff staff) {
        if (clef == null
                || glyph.accidental() != ScoreNoteEvent.ACCIDENTAL_FLAT
                || !Float.isFinite(glyph.pitchY())) return false;
        Staff printed = headerPrintedFrame(staff, glyph.x());
        return glyph.x() > clef.maxX()
                && glyph.x() - clef.maxX() < printed.gap * 2.2f
                && Math.abs(glyph.pitchY() - (printed.top + printed.gap * 2)) <= printed.gap * .35f;
    }

    /** A mask island contained by the proved printed flat cannot truncate its header. */
    private static boolean headerFlatOwnsFragment(
            List<SignatureGlyph> glyphs, Component head, Component clef, Staff staff) {
        for (SignatureGlyph glyph : glyphs) {
            if (!firstPrintedHeaderFlat(glyph, clef, staff) || glyph.printedBody() == null) continue;
            Component body = glyph.printedBody();
            if (head.minX() >= body.minX() - 1
                    && head.maxX() <= body.maxX() + 1
                    && head.minY() >= body.minY() - 1
                    && head.maxY() <= body.maxY() + 1) return true;
        }
        return false;
    }
}
