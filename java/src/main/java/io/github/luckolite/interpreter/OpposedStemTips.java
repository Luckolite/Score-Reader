// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.HollowHeadEvidence.hasOpenCenter;
import static io.github.luckolite.interpreter.LedgerSpaceOwnership.plausibleHead;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.List;

final class OpposedStemTips {
    private OpposedStemTips() {}

    private static boolean pairedUnisonDots(byte[] gray, int width, int height, Component other, float gap) {
        float above = Float.NaN, below = Float.NaN;
        for (var dot : DetachedDotEvidence.findDarkDotComponents(gray, width, height, other, gap)) {
            float dx = dot.centerX()-other.centerX(), dy = dot.centerY()-other.centerY();
            int w = dot.maxX()-dot.minX()+1, h = dot.maxY()-dot.minY()+1;
            if (dx < gap || dx > 1.6f * gap || Math.abs(dy) < .32f * gap || Math.abs(dy) > .65f * gap
                    || Math.max(w,h) > .65f * gap || Math.min(w,h) < .28f * gap
                    || Math.max(w,h) > 1.5f*Math.min(w,h) || !PrintedTremoloOwnership.compactDotFill(dot.area(),w,h)
                    || !DetachedDotEvidence.augmentationDotContrast(gray, width, height, dot, gap)) continue;
            if (dy < 0) above = dx;
            else below = dx;
        }
        return Math.abs(above-below) < .18f*gap;
    }

    static boolean displacedSecondDoubleFlag(
            byte[] labels, byte[] gray, byte[] raw, int width, int height, Component head, Staff staff) {
        return displacedSecondDoubleFlag(labels, gray, raw, width, height, head, staff, false);
    }

    static boolean displacedSecondDoubleFlag(
            byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component head, Staff staff, boolean bothReturns) {
        float gap = staff.gap;
        if (gray == null || raw == null || gap < 8
                || head.maxX() - head.minX() < gap * 1.75f) return false;
        int radius = Math.round(gap * .22f);
        int center = Math.round(head.centerX());
        for (int x = Math.max(1, center - radius); x <= Math.min(width - 2, center + radius); x++) {
            int[] prepared = centeredUpShaft(gray, width, height, head, gap, x);
            if (prepared == null) continue;
            int[] source = centeredUpShaft(raw, width, height, head, gap, x);
            if (source == null || Math.abs(source[1] - prepared[1]) > gap * .18f) continue;
            if (bothReturns) {
                int y = Math.round(head.centerY());
                if (gray == raw || !PairedTremoloInk.doubleHook(gray, width, height,
                        new PairedTremoloInk.Stem(x, y, prepared[1]), gap, 1, .31 * gap)
                        || !PairedTremoloInk.doubleHook(raw, width, height,
                        new PairedTremoloInk.Stem(x, y, source[1]), gap, 1, .31 * gap)) continue;
            }
            if (CurvedFlagEvidence.hasCurvedFlag(labels, gray, width, height, head, gap, x, prepared[1], true)
                    && CurvedFlagEvidence.hasCurvedFlag(labels, raw, width, height, head, gap, x, source[1], true)
                    && BeamCountEvidence.detectBeamCount(labels, gray, width, height, head, staff, false, false, prepared) == 2
                    && BeamCountEvidence.detectBeamCount(labels, raw, width, height, head, staff, false, false, source) == 2)
                return true;
        }
        return false;
    }

    static int[] centeredUpShaft(
            byte[] gray, int width, int height, Component head, float gap, int x) {
        int tip = Math.round(head.centerY());
        while (tip >= 0 && (gray[tip * width + x] & 255) < 170) tip--;
        tip++;
        float length = head.centerY() - tip;
        if (length < gap * 2.8f || length > gap * 4.7f
                || !SingleShaftChords.thinShaftRun(gray, width, height, head, x, tip, -1, gap, 170)) return null;
        return new int[] {x, tip, -1};
    }

    static boolean bareShortTerminal(
            byte[] ink, int width, int height, int[] shaft, float gap) {
        return bareShortTerminal(ink, width, height, shaft, gap, 145);
    }

    static boolean bareShortTerminal(
            byte[] ink, int width, int height, int[] shaft, float gap, int threshold) {
        int x = shaft[0], tip = shaft[1], reach = Math.round(gap * .59f);
        int hub = Math.max(2, Math.round(gap * .18f));
        int from = tip - Math.round(gap * .44f);
        if (x - reach < 0 || x + reach >= width || from < 0 || tip + 2 >= height) return false;
        for (int y = from; y <= tip + 2; y++)
            for (int dx = -reach; dx <= reach; dx++)
                if (Math.abs(dx) > hub && (ink[y * width + x + dx] & 255) < threshold) return false;
        return true;
    }

    static boolean adjacentFlagRoots(
            byte[] gray,
            byte[] labels,
            int width,
            int height,
            int stemX,
            int near,
            int far,
            Staff staff,
            boolean adaptive) {
        int a = stemX + Math.max(2, Math.round(staff.gap * .12f));
        int b = stemX + Math.max(3, Math.round(staff.gap * .28f));
        int consecutive = 0;
        for (int column = a; column <= b; column++) {
            if (SingleShaftChords.thickNonHeadBands(
                            gray, labels, width, height, column, near, far, staff, column, adaptive)
                    == 2) consecutive++;
            else consecutive = 0;
            if (consecutive >= 2 && !shaftThroughRules(
                    gray, width, height, column, near, far, staff.gap)) return true;
        }
        return false;
    }

    // A tilted shaft may fill both inner probes. Semantic gaps at staff
    // crossings can split it into two roots even though the only ink beyond
    // the shaft is a pair of thin, staff-spaced lines.
    static boolean shaftThroughRules(byte[] gray, int width, int height, int x,
            int top, int bottom, float gap) {
        int end = x + Math.round(1.3f * gap);
        if (gap < 8 || x < 1 || end >= width || top < 0 || bottom >= height) return false;
        int cutoff = BeamInkThreshold.at(gray, width, height, x, top, bottom, gap);
        int run = 0, longest = 0;
        for (int y = top; y <= bottom; y++) {
            int i = y * width + x;
            run = (gray[i] & 255) < cutoff && (gray[i - 1] & 255) < cutoff ? run + 1 : 0;
            longest = Math.max(longest, run);
        }
        if (longest < 1.85f * gap) return false;
        float first = -1, second = -1;
        int startX = x + Math.round(.25f * gap), narrow = 0;
        for (int col = startX; col <= end; col++) {
            int bands = 0;
            boolean thin = true;
            for (int y = top; y <= bottom; y++) {
                if ((gray[y * width + col] & 255) >= cutoff) continue;
                int start = y++;
                while (y <= bottom && (gray[y * width + col] & 255) < cutoff) y++;
                if (++bands > 2) return false;
                if (y - start > .35f * gap) thin = false;
                float center = (start + y - 1) * .5f;
                if (bands == 1) {
                    if (first < 0) first = center;
                    if (Math.abs(first - center) > .2f * gap) return false;
                } else {
                    if (second < 0) second = center;
                    if (Math.abs(second - center) > .2f * gap) return false;
                }
            }
            if (bands != 2) return false;
            if (thin) narrow++;
        }
        return narrow >= .8f * (end - startX + 1) && Math.abs(second - first - gap) <= .2f * gap;
    }

    // Retain the already-published displaced whole-note and accent safeguards.
    /** Displaced whole-note seconds can overlap the end of a two-head column. */
    static List<Component> splitStaggeredWholeTriad(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff staff,
            ExactComponentMembers.Split lineage) {
        if (gray == null || staff == null) return List.of();
        float gap = staff.pitchGap;
        int w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        if (gap < 7 || gap > 32 || w < gap * 3.1f || w > gap * 4.2f
                || h < gap * 2.3f || h > gap * 2.95f) return List.of();
        int middle = (head.minX() + head.maxX()) / 2;
        int reach = Math.max(1, Math.round(gap * .28f));
        int leafRows = Math.round(gap * 1.10f), columnRows = Math.round(gap * 2.14f);
        List<Component> selected = List.of();
        int distance = Integer.MAX_VALUE;
        for (int seam = middle - reach; seam <= middle + reach; seam++) {
            var left = CompactLedgerSteps.horizontalHeadSlice(labels, width, head, head.minX(), seam);
            var right = CompactLedgerSteps.horizontalHeadSlice(labels, width, head, seam + 1, head.maxX());
            if (left == null || right == null) continue;
            for (var leaf : List.of(left, right)) {
                var column = leaf == left ? right : left;
                for (boolean leafOnTop : new boolean[] {true, false}) {
                    int leafTop = leafOnTop ? head.minY() : head.maxY() - leafRows + 1;
                    int columnTop = leafOnTop ? head.maxY() - columnRows + 1 : head.minY();
                    int split = columnTop + columnRows / 2 - 1;
                    var outer = ComponentExtraction.componentSlice(labels, width, leaf, leafTop, leafTop + leafRows - 1);
                    var high = ComponentExtraction.componentSlice(labels, width, column, columnTop, split);
                    var low = ComponentExtraction.componentSlice(labels, width, column, split + 1, columnTop + columnRows - 1);
                    if ((!independentWholeOval(labels, gray, width, height, outer, gap, true)
                            || !independentWholeOval(labels, gray, width, height, high, gap, false)
                            || !independentWholeOval(labels, gray, width, height, low, gap, false))
                            && (leafOnTop || leaf != right || !mixedHollows(
                                    labels, gray, width, height, high, low, outer, gap))) continue;
                    float columnSeparation = low.centerY() - high.centerY();
                    float second = leafOnTop ? high.centerY() - outer.centerY() : outer.centerY() - low.centerY();
                    if (columnSeparation < gap * .82f || columnSeparation > gap * 1.18f
                            || second < gap * .32f || second > gap * .72f
                            || Math.abs(high.centerX() - low.centerX()) > gap * .24f) continue;
                    var offer = leafOnTop ? List.of(outer, high, low) : List.of(high, low, outer);
                    for (int i = 0; i < selected.size(); i++)
                        if (Math.abs(selected.get(i).centerX() - offer.get(i).centerX()) > gap * .35f
                                || Math.abs(selected.get(i).centerY() - offer.get(i).centerY()) > gap * .22f)
                            return List.of();
                    if (Math.abs(seam - middle) < distance) {
                        selected = offer;
                        distance = Math.abs(seam - middle);
                    }
                }
            }
        }
        if (lineage == null || selected.isEmpty()) return selected;
        // Capture exact membership only for the accepted seam.
        var captured = new ArrayList<Component>(selected.size());
        for (var part : selected)
            captured.add(ComponentExtraction.componentSlice(labels, width, part, part.minY(), part.maxY(), lineage, true));
        lineage.commitRetainingResidual(captured);
        return captured;
    }

    // A downstem on the offset half can touch the edge of two stemless ovals.
    static boolean mixedHollows(byte[] labels, byte[] gray, int width, int height,
            Component high, Component low, Component outer, float gap) {
        if (high == null || low == null || outer == null
                || outer.centerX() - low.centerX() < gap * 1.30f
                || outer.centerX() - low.centerX() > gap * 1.85f
                || !openStackShaft(labels, gray, width, height, outer, outer, gap)) return false;
        for (Component part : List.of(high, low)) {
            if (!plausibleHead(part, gap) || part.maxX() - part.minX() + 1 < gap * 1.4f
                    || !MergedHeadGroups.hasRawUnisonHollowCore(gray, width, height, part)
                    || !hasOpenCenter(labels, gray, width, height, part, gap)) return false;
            int rows = 0, cy = Math.round(part.centerY()), cx = Math.round(part.centerX());
            for (int y = Math.max(part.minY(), cy - Math.round(gap * .27f));
                    y <= Math.min(part.maxY(), cy + Math.round(gap * .27f)); y++) {
                int left = 0, right = 0;
                for (int x = part.minX(); x <= part.maxX(); x++) {
                    if ((gray[y * width + x] & 255) >= 150) continue;
                    if (x < cx - gap * .25f) left++;
                    if (x > cx + gap * .25f) right++;
                }
                if (left >= 2 && right >= 2 && (gray[y * width + cx] & 255) >= 190) rows++;
            }
            if (rows < gap * .31f) return false;
        }
        return true;
    }

    static boolean openStackShaft(byte[] labels, byte[] gray, int width, int height,
            Component top, Component bottom, float gap) {
        if (Math.abs(top.centerX() - bottom.centerX()) > gap * .26f
                || bottom.centerY() < top.centerY()
                || !plausibleHead(bottom, gap)
                || !MergedHeadGroups.hasRawUnisonHollowCore(gray, width, height, bottom)
                || !hasOpenCenter(labels, gray, width, height, bottom, gap)) return false;
        int start = bottom.maxY() + Math.round(.30f * gap), stop = start + Math.round(1.65f * gap);
        if (stop > height) return false;
        for (int x = bottom.minX(); x <= Math.min(bottom.maxX(), bottom.minX() + Math.round(.26f * gap)); x++) {
            int count = 0, ink = 0;
            for (int y = start; y < stop; y++) {
                if (labels[y * width + x] == OmrMeasurePostProcessor.STEM_OR_REST) count++;
                if ((gray[y * width + x] & 255) < 195) ink++;
            }
            if (count >= (stop - start) * .85f && ink >= (stop - start) * .46f) return true;
        }
        return false;
    }

    private static boolean independentWholeOval(
            byte[] labels, byte[] gray, int width, int height, Component part, float gap,
            boolean displaced) {
        return part != null && plausibleHead(part, gap)
                && (WholeHeadPocketEvidence.proved(gray, width, height,
                        part.minX(), part.minY(), part.maxX(), part.maxY(), gap)
                        || displaced && part.maxX() - part.minX() + 1 >= gap * 1.45f
                                && MergedHeadGroups.hasRawUnisonHollowCore(gray, width, height, part)
                                && !MergedHeadGroups.wholeUnisonOpening(gray, width, part, gap).isEmpty())
                && !LedgerSpaceOwnership.hasAttachedStem(labels, width, height, part, gap)
                && StemAttachmentEvidence.attachedRawStem(gray, width, height, part, gap) == null;
    }

    private static List<Component> splitWholeSeconds(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff staff) {
        return splitWholeSeconds(labels, gray, width, height, head, staff, null);
    }

    static List<Component> splitWholeSeconds(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            ExactComponentMembers.Split lineage) {
        if (gray == null || staff == null) return List.of();
        float gap = staff.pitchGap, w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        if (w < gap * 3.1f || w > gap * 4.2f || h < gap * 1.15f || h > gap * 1.9f) return List.of();
        int middle = (head.minX() + head.maxX()) / 2;
        Component a = CompactLedgerSteps.horizontalHeadSlice(labels, width, head, head.minX(), middle, lineage);
        Component b = CompactLedgerSteps.horizontalHeadSlice(labels, width, head, middle + 1, head.maxX(), lineage);
        // A few pixels from the neighbouring oval can cross the horizontal cut.
        // Trim only that thin tail around each half's independently weighted centre.
        if (a != null && a.maxY() - a.minY() + 1 > gap * 1.3f)
            a =
                    ComponentExtraction.componentSlice(
                            labels,
                            width,
                            a,
                            Math.max(a.minY(), Math.round(a.centerY() - gap * .6f)),
                            Math.min(a.maxY(), Math.round(a.centerY() + gap * .6f)),
                            lineage,
                            true);
        if (b != null && b.maxY() - b.minY() + 1 > gap * 1.3f)
            b =
                    ComponentExtraction.componentSlice(
                            labels,
                            width,
                            b,
                            Math.max(b.minY(), Math.round(b.centerY() - gap * .6f)),
                            Math.min(b.maxY(), Math.round(b.centerY() + gap * .6f)),
                            lineage,
                            true);
        if (a == null
                || b == null
                || Math.abs(a.centerY() - b.centerY()) < gap * .3f
                || Math.abs(a.centerY() - b.centerY()) > gap * .75f) return List.of();
        for (Component part : List.of(a, b))
            if (!plausibleHead(part, gap)
                    || part.maxY() - part.minY() + 1 < gap * .65f
                    || part.maxY() - part.minY() + 1 > gap * 1.4f
                    || !hasOpenCenter(labels, gray, width, height, part, gap)
                    || LedgerSpaceOwnership.hasAttachedStem(labels, width, height, part, gap)) return List.of();
        if (lineage != null) lineage.commitRetainingResidual(List.of(a, b));
        return List.of(a, b);
    }

    static Component halfChordDotAnchor(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            List<Component> heads,
            float gap) {
        if (gray == null) return head;
        int edge = head.maxX();
        for (Component other : heads) {
            float dx = other.centerX() - head.centerX(), dy = Math.abs(other.centerY() - head.centerY());
            if (dx < gap * .9f
                    || dx > gap * 1.8f
                    || dy < gap * .3f
                    || dy > gap * .75f
                    || !hasOpenCenter(labels, gray, width, height, other, gap)) continue;
            int margin = Math.max(1, Math.round(gap * .15f));
            int left = Math.max(head.minX(), other.minX()) - margin,
                    right = Math.min(head.maxX(), other.maxX()) + margin;
            boolean shared = false;
            for (int x = Math.max(0, left); x <= Math.min(width - 1, right); x++)
                for (int direction : new int[] {-1, 1}) {
                    int yEdge =
                            direction < 0
                                    ? Math.min(head.minY(), other.minY())
                                    : Math.max(head.maxY(), other.maxY());
                    int ink = 0, samples = 0;
                    for (int k = 1; k <= Math.round(gap * 1.8f); k++) {
                        int y = yEdge + direction * k;
                        if (y < 0 || y >= height) break;
                        samples++;
                        if ((gray[y * width + x] & 255) < 165) ink++;
                    }
                    if (samples >= gap * 1.6f && ink >= samples * .92f) shared = true;
                }
            if (shared) edge = Math.max(edge, other.maxX());
        }
        return edge == head.maxX()
                ? head
                : new Component(
                        head.area(),
                        head.minX(),
                        edge,
                        head.minY(),
                        head.maxY(),
                        head.centerX(),
                        head.centerY());
    }

    static Component wholeChordDotAnchor(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            List<Component> heads,
            float gap) {
        if (gray == null) return head;
        int edge = head.maxX();
        for (Component column : heads) {
            if (Math.abs(column.centerX() - head.centerX()) > gap * .3f
                    || Math.abs(column.centerY() - head.centerY()) > gap * 3.2f
                    || !hasOpenCenter(labels, gray, width, height, column, gap)) continue;
            for (Component other : heads) {
                float dx = other.centerX() - column.centerX(),
                        dy = Math.abs(other.centerY() - column.centerY());
                // Two opposed dots can share the column beyond a displaced unison.
                // A single dot belongs only to the nearer head.
                if (column == head && dx >= 1.65f * gap && dx <= 2.35f * gap
                        && dy < .18f * gap && pairedUnisonDots(gray, width, height, other, gap)
                        && PrintedStemMetadata.detect(gray, width, height, other.minX(), other.maxX(),
                                other.minY(), other.maxY(), other.centerX(), other.centerY(), gap, 0) == -1)
                    edge = Math.max(edge, other.maxX());
                if (dx < gap * 1.3f
                        || dx > gap * 2.2f
                        || dy < gap * .3f
                        || dy > gap * .75f
                        || !hasOpenCenter(labels, gray, width, height, other, gap)
                        || LedgerSpaceOwnership.hasAttachedStem(labels, width, height, other, gap)) continue;
                edge = Math.max(edge, other.maxX());
            }
        }
        return edge == head.maxX()
                ? head
                : new Component(
                        head.area(),
                        head.minX(),
                        edge,
                        head.minY(),
                        head.maxY(),
                        head.centerX(),
                        head.centerY());
    }

    /**
     * A thin tie may touch a dot without erasing its independently round body. Require a dark inner
     * disk and clear outer ring except for at most two narrow connections. A bare slur cannot
     * supply the complete inner disk.
     */
    static List<Component> tieTouchingDotCores(
            byte[] gray,
            int width,
            int height,
            Component head,
            float gap,
            List<Component> neighboringHeads) {
        List<Component> result = new ArrayList<>();
        if (head.area() < gap * gap * .5f || head.maxX() - head.minX() + 1 < gap * .85f) return result;
        // Round the independently proved disk radius; flooring fractional spacing
        // can let a thick diagonal slur pass all eight inner probes. Keep the
        // crop inside its fractional bound so the connected tail does not widen it.
        int inner = Math.max(2, Math.round(gap * .18f));
        int outer = Math.max(inner + 2, Math.round(gap * .43f));
        int box = Math.max(inner + 1, (int) Math.floor(gap * .28f));
        int searchLeft = Math.max(outer, head.maxX() + Math.round(gap * .25f));
        for (int cy = Math.max(outer, Math.round(head.centerY() - gap * .6f));
                cy <= Math.min(height - 1 - outer, Math.round(head.centerY() + gap * .6f));
                cy++) {
            for (int cx = searchLeft;
                    cx <= Math.min(width - 1 - outer, head.maxX() + Math.round(gap * 1.55f));
                    cx++) {
                if ((gray[cy * width + cx] & 255) >= 70) continue;
                boolean onHead = false;
                for (Component other : neighboringHeads)
                    if (other != head
                            && cx >= other.minX() - gap * .15f
                            && cx <= other.maxX() + gap * .15f
                            && cy >= other.minY() - gap * .15f
                            && cy <= other.maxY() + gap * .15f) {
                        onHead = true;
                        break;
                    }
                if (onHead) continue;
                int darkInner = 0, clearOuter = 0;
                for (int direction = 0; direction < 8; direction++) {
                    double angle = direction * Math.PI / 4;
                    int ix = cx + (int) Math.round(Math.cos(angle) * inner),
                            iy = cy + (int) Math.round(Math.sin(angle) * inner);
                    int ox = cx + (int) Math.round(Math.cos(angle) * outer),
                            oy = cy + (int) Math.round(Math.sin(angle) * outer);
                    if ((gray[iy * width + ix] & 255) < 70) darkInner++;
                    if ((gray[oy * width + ox] & 255) > 200) clearOuter++;
                }
                if (darkInner != 8
                        || clearOuter < 6
                        || !shallowDotConnection(gray, width, height, cx, cy, gap, inner)
                        || steepDotConnection(gray, width, height, cx, cy, gap, searchLeft)) continue;
                int area = 0, minX = cx + box, maxX = cx - box, minY = cy + box, maxY = cy - box;
                long sx = 0, sy = 0;
                for (int y = cy - box; y <= cy + box; y++)
                    for (int x = cx - box; x <= cx + box; x++)
                        if ((gray[y * width + x] & 255) < 70) {
                            area++;
                            sx += x;
                            sy += y;
                            minX = Math.min(minX, x);
                            maxX = Math.max(maxX, x);
                            minY = Math.min(minY, y);
                            maxY = Math.max(maxY, y);
                        }
                if (area > 0)
                    result.add(
                            new Component(
                                    area,
                                    minX,
                                    maxX,
                                    minY,
                                    maxY,
                                    sx / (float) area,
                                    sy / (float) area));
            }
        }
        return result;
    }

    /** A bulb with a connected vertical tail belongs to a rest or flag. */
    private static boolean steepDotConnection(
            byte[] gray, int width, int height, int cx, int cy, float gap, int searchLeft) {
        int distance = Math.round(gap * 1.15f),
                left = searchLeft,
                right = cx + Math.round(gap * .85f);
        int top = cy - distance, bottom = cy + distance;
        if (left < 0 || right >= width || top < 0 || bottom >= height) return false;
        int localWidth = right - left + 1, size = localWidth * (bottom - top + 1);
        boolean[] seen = new boolean[size];
        int[] queue = new int[size];
        int take = 0, count = 1;
        queue[0] = (cy - top) * localWidth + cx - left;
        seen[queue[0]] = true;
        while (take < count) {
            int at = queue[take++], x = left + at % localWidth, y = top + at / localWidth;
            if (y == top || y == bottom) return true;
            for (int dy = -1; dy <= 1; dy++)
                for (int dx = -1; dx <= 1; dx++) {
                    int nx = x + dx, ny = y + dy;
                    if (nx < left || nx > right || ny < top || ny > bottom) continue;
                    int next = (ny - top) * localWidth + nx - left;
                    if (!seen[next] && (gray[ny * width + nx] & 255) < 135) {
                        seen[next] = true;
                        queue[count++] = next;
                    }
                }
        }
        return false;
    }

    /** A tie leaves the disk sideways. A rest bulb's steep tail is not a tie. */
    private static boolean shallowDotConnection(
            byte[] gray, int width, int height, int cx, int cy, float gap, int inner) {
        int radius = Math.max(inner, Math.round(gap * .45f)), distance = Math.round(gap * 1.15f);
        if (cy - radius < 0 || cy + radius >= height) return false;
        for (int direction : new int[] {-1, 1}) {
            if (cx + direction * distance < 0 || cx + direction * distance >= width) continue;
            boolean[] reachable = new boolean[radius * 2 + 1];
            for (int dy = -inner; dy <= inner; dy++) reachable[radius + dy] = true;
            boolean complete = true;
            int narrow = 0, samples = 0;
            for (int step = inner; step <= distance; step++) {
                boolean[] next = new boolean[reachable.length];
                boolean any = false;
                int x = cx + direction * step;
                for (int i = 0; i < reachable.length; i++)
                    if ((reachable[i]
                                    || i > 0 && reachable[i - 1]
                                    || i + 1 < reachable.length && reachable[i + 1])
                            && (gray[(cy + i - radius) * width + x] & 255) < 135) {
                        next[i] = true;
                        any = true;
                    }
                if (!any) {
                    complete = false;
                    break;
                }
                if (step >= radius) {
                    int first = -1, last = -1;
                    for (int row = 0; row < next.length; row++)
                        if (next[row]) {
                            if (first < 0) first = row;
                            last = row;
                        }
                    samples++;
                    if (last - first + 1 <= Math.max(2, Math.round(gap * .18f))) narrow++;
                }
                reachable = next;
            }
            if (complete && samples >= 3 && narrow >= samples * .6f) return true;
        }
        return false;
    }

    // The bordering shaft pixel may bleed into lettering even where
    // the traced column breaks. Confirm a second horizontal beam and
    // the end of the semantic shaft before accepting that narrow gap.
    private static boolean beamBeforeLettering(byte[] labels, byte[] gray, int w, int h,
            int x, int end, int tail, float gap) {
        if (gap < 10 || gap > 26 || end < gap * 2 || tail - end < .75f * gap
                || tail - end > 2.25f * gap || x < gap * 2 || x + gap * 2 >= w) return false;
        if ((gray[(end + 1) * w + x] & 255) < 170 || (gray[(end + 2) * w + x] & 255) < 205)
            return false;
        int tip = StemStrokeEvidence.findStemEnd(labels, w, x, false, end - Math.round(gap), tail);
        if (Math.abs(tip - end) > .22f * gap) return false;
        int depth = Math.round(1.6f * gap), reach = Math.round(1.55f * gap);
        for (int side = -1; side <= 1; side += 2) {
            int count = 0, run = 0;
            for (int y = end; y >= end - depth; y--) {
                int dark = 0;
                for (int dx = 1; dx <= reach; dx++)
                    if ((gray[y * w + x + side * dx] & 255) < 145) dark++;
                if (dark >= reach * .93f) {
                    if (++run == Math.round(.38f * gap)) count++;
                } else run = 0;
            }
            if (count == 2) return true;
        }
        return false;
    }

    static int[] stemBeforePaperTail(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            float gap,
            int[] original) {
        if (original == null || Math.abs(original[1] - head.centerY()) <= gap * 3.5f) return original;
        boolean shortTrace = Math.abs(original[1] - head.centerY()) <= gap * 7;
        int end = Math.round(head.centerY()), blank = 0;
        for (int y = end; (original[1] - y) * original[2] >= 0; y += original[2]) {
            if ((gray[y * width + original[0]] & 255) < 170) {
                end = y;
                blank = 0;
            } else if (++blank > (shortTrace ? 0 : 1)) break;
        }
        int[] strict = {original[0], end, original[2]};
        if (shortTrace) {
            int gapY = end + original[2];
            if (gapY < 0 || gapY >= height) return original;
            for (int x = Math.max(0, original[0] - 1);
                    x <= Math.min(width - 1, original[0] + 1);
                    x++) if ((gray[gapY * width + x] & 255) < 205) {
                    if (original[2] != 1 || !beamBeforeLettering(labels, gray, width, height,
                            original[0], end, original[1], gap)) return original;
                    break;
                }
        }
        if (Math.abs(end - head.centerY()) < gap * 2.3f
                || (original[1] - end) * original[2] < gap * .75f) return original;
        int start = strict[1] + original[2] * Math.max(2, Math.round(gap * .4f)), ink = 0;
        for (int y = start; (original[1] - y) * original[2] >= 0; y += original[2])
            for (int x = Math.max(0, original[0] - 1);
                    x <= Math.min(width - 1, original[0] + 1);
                    x++) if (labels[y * width + x] == OmrMeasurePostProcessor.STEM_OR_REST) ink++;
        if (ink > gap * .3f) return original;
        int left = Math.max(0, strict[0] - Math.round(gap * 3)),
                right = Math.min(width - 1, strict[0] + Math.round(gap * 3));
        if (shortTrace) {
            // Do not stop at an inner beam when a faint stem joins another real
            // beam beyond the gap. Lettering lacks this long, thick horizontal run.
            int longRows = 0;
            for (int y = start; (original[1] - y) * original[2] >= 0; y += original[2]) {
                if (StemStrokeEvidence.darkRunAtStem(
                                gray,
                                width,
                                y,
                                left,
                                right,
                                strict[0],
                                Math.max(2, Math.round(gap * .28f)),
                                1)
                        >= gap * 1.5f) longRows++;
                else longRows = 0;
                if (longRows >= Math.max(3, Math.ceil(gap * .3f))) return original;
            }
        }
        int margin = Math.max(2, Math.round(gap * (shortTrace ? .6f : .35f))),
                run = 0,
                thick = 0,
                stemInk = 0;
        for (int y = Math.max(0, strict[1] - margin);
                y <= Math.min(height - 1, strict[1] + margin);
                y++) {
            if (StemStrokeEvidence.darkRunAtStem(gray, width, y, left, right, strict[0], margin, 1) >= gap * 1.5f)
                run++;
            else run = 0;
            thick = Math.max(thick, run);
        }
        for (int d = margin; d <= Math.round(gap); d++) {
            int y = strict[1] - original[2] * d;
            if (y < 0 || y >= height) continue;
            for (int x = Math.max(0, strict[0] - 1); x <= Math.min(width - 1, strict[0] + 1); x++)
                if (labels[y * width + x] == OmrMeasurePostProcessor.STEM_OR_REST) stemInk++;
        }
        return thick >= Math.max(3, Math.ceil(gap * .3f)) && stemInk >= gap * .6f
                ? strict
                : original;
    }

    /**
     * A small white gap tolerated in a stem trace can lead into a separate down-bow square. Its cap
     * is not the beam endpoint. Require the complete detached cap and two legs, followed by a thick
     * beam attached to this stem.
     */
    static int[] stemBelowDetachedBow(
            byte[] gray, int width, int height, Component head, float gap, int[] stem) {
        if (gray == null || stem == null || stem[2] >= 0) return stem;
        int left = Math.max(0, stem[0] - Math.round(gap * 2)),
                right = Math.min(width - 1, stem[0] + Math.round(gap * 2));
        int top = Math.max(0, stem[1] - Math.round(gap * .5f)),
                bottom = Math.min(height - 1, stem[1] + Math.round(gap * 2));
        int w = right - left + 1, h = bottom - top + 1, seed = (stem[1] - top) * w + stem[0] - left;
        if ((gray[stem[1] * width + stem[0]] & 255) > 165) return stem;
        boolean[] seen = new boolean[w * h];
        int[] queue = new int[w * h];
        queue[0] = seed;
        seen[seed] = true;
        int take = 0, size = 1, minX = width, maxX = -1, minY = height, maxY = -1;
        while (take < size) {
            int at = queue[take++], x = at % w, y = at / w;
            minX = Math.min(minX, left + x);
            maxX = Math.max(maxX, left + x);
            minY = Math.min(minY, top + y);
            maxY = Math.max(maxY, top + y);
            for (int dy = -1; dy <= 1; dy++)
                for (int dx = -1; dx <= 1; dx++) {
                    int nx = x + dx, ny = y + dy;
                    if (nx < 0 || nx >= w || ny < 0 || ny >= h) continue;
                    int next = ny * w + nx;
                    if (!seen[next] && (gray[(top + ny) * width + left + nx] & 255) <= 165) {
                        seen[next] = true;
                        queue[size++] = next;
                    }
                }
        }
        int gw = maxX - minX + 1, gh = maxY - minY + 1;
        if (minX <= left
                || maxX >= right
                || minY <= top
                || maxY >= bottom
                || gw < gap * .65f
                || gw > gap * 1.65f
                || gh < gap * .65f
                || gh > gap * 1.65f
                || stem[1] > minY + gap * .3f) return stem;
        int capRows = 0, legRows = 0, legTotal = 0;
        for (int y = minY; y <= maxY; y++) {
            int row = 0, a = 0, b = 0, middle = 0;
            for (int x = minX; x <= maxX; x++)
                if (seen[(y - top) * w + x - left]) {
                    row++;
                    if (x < minX + gw * .25f) a++;
                    else if (x > maxX - gw * .25f) b++;
                    else middle++;
                }
            if (y < minY + gh * .4f && row >= gw * .75f) capRows++;
            if (y >= minY + gh * .45f) {
                legTotal++;
                if (a > 0 && b > 0 && middle <= gw * .1f) legRows++;
            }
        }
        if (capRows < Math.max(2, Math.round(gh * .18f)) || legRows < legTotal * .9f) return stem;
        int first = maxY + 1, last = Math.min(height - 1, maxY + Math.round(gap * .55f));
        while (first <= last && (gray[first * width + stem[0]] & 255) > 165) first++;
        if (first > last || first <= maxY + 1 || first >= head.centerY() - gap) return stem;
        int thick = Math.max(3, (int) Math.ceil(gap * .3f));
        for (int y = first; y < first + thick; y++) {
            if (y >= height
                    || StemStrokeEvidence.darkRunAtStem(
                                    gray,
                                    width,
                                    y,
                                    Math.max(0, stem[0] - Math.round(gap * 2.5f)),
                                    Math.min(width - 1, stem[0] + Math.round(gap * 2.5f)),
                                    stem[0],
                                    1,
                                    1)
                            < gap * 2) return stem;
        }
        return new int[] {stem[0], first, stem[2]};
    }
}
