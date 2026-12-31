// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Local ink proof for a repeat edge when handwritten dots touch the staff rules. */
final class CaptionedRepeatEdge {
    record Witness(float x, int staffCenter, DotPair dots, int heavyLeft, int heavyRight) {
        Witness(float x, int staffCenter, DotPair dots) { this(x, staffCenter, dots, -1, -1); }
    }
    record DotPair(float x, float upper, float lower) {
        float center() { return (upper + lower) * .5f; }
        float gap() { return lower - upper; }
    }

    private record Rail(int first, int last) {
        int width() { return last - first + 1; }
    }

    private CaptionedRepeatEdge() {}

    // Segmentation may split one heavy rule into apparent stacked noteheads.
    // Require both rasters to own the entire candidate before splitting it.
    static boolean heavyOpening(byte[] prepared, byte[] source, int w, int h, float edge,
            float mid, float gap, int left, int right, int top, int bottom) {
        if (prepared == source || source == null || gap < 8 || gap > 32
                || left > right || top > bottom || right - left > 1.2f * gap
                || top < mid - 2.2f * gap || bottom > mid + 2.2f * gap
                || right < edge - gap || left > edge + 1.5f * gap) return false;
        // The center of a covered mask has to lie on a broad vertical
        // stroke. Skip the staff fit for isolated noteheads and thin stems.
        if (prepared == null || prepared.length != (long) w * h
                || left < gap || right >= w - gap || mid < 2 * gap || mid >= h - 2 * gap) return false;
        int x = (left + right) / 2, offset = Math.round(.18f * gap), hits = 0;
        for (int line = -3; line <= 3; line += 2) {
            int at = Math.round(mid + line * .5f * gap) * w + x;
            if ((prepared[at] & 255) < 158 && ((prepared[at - offset] & 255) < 158
                    || (prepared[at + offset] & 255) < 158)) hits++;
        }
        if (hits < 3) return false;
        // A closing repeat can extend into the next box when the divider
        // lands on the dots. Search from the mask for the reversed rail pair.
        var a = left > edge + gap ? null : find(prepared, w, h, edge, mid, gap, false);
        boolean closing = !covers(a, left, right, gap) && right >= edge - .5f * gap;
        if (closing) a = find(prepared, w, h, x, mid, gap, true);
        if (!covers(a, left, right, gap)
                && !(closing && localRail(a, prepared, w, left, right, top, bottom, gap))) return false;
        var b = find(source, w, h, closing ? x : edge, mid, gap, closing);
        return (covers(b, left, right, gap)
                || closing && localRail(b, source, w, left, right, top, bottom, gap))
                && Math.abs(a.x - b.x) * w <= .16f * gap
                && Math.abs(a.staffCenter - b.staffCenter) <= .25f * gap
                && Math.abs(a.dots.x - b.dots.x) <= .18f * gap;
    }

    // Flattening the staff can join the narrow repeat rail to its two dots.
    // Confirm the complete repeat in both original frames before rejecting a rest.
    static boolean ownsQuarterRest(byte[] prepared, byte[] source, int w, int h, float edge,
            float x, float y, float span, float gap) {
        if (prepared == source || gap < 8 || gap > 28 || span < 2.55f * gap || span > 4.2f * gap
                || x < edge || x - edge > 2 * gap) return false;
        var a = onStrip(prepared, w, h, edge, y, gap, false);
        if (!insideDotPair(a, w, x, y, gap)) return false;
        var b = onStrip(source, w, h, edge, y, gap, false);
        return insideDotPair(b, w, x, y, gap) && Math.abs(a.x - b.x) * w <= .16f * gap
                && Math.abs(a.staffCenter - b.staffCenter) <= .25f * gap
                && Math.abs(a.dots.x - b.dots.x) <= .18f * gap;
    }

    private static boolean insideDotPair(Witness mark, int width, float x, float y, float gap) {
        return mark != null && x >= mark.x * width && x <= mark.dots.x
                && Math.abs(y - mark.staffCenter) <= .35f * gap;
    }

    // A slanted rule can shift relative to its measured center as it crosses
    // the staff. At the mask, require a bounded run connected to the rail core.
    private static boolean localRail(Witness mark, byte[] ink, int width,
            int left, int right, int top, int bottom, float gap) {
        if (mark == null || mark.heavyLeft < 0 || right - left > gap || bottom - top > 2 * gap
                || left < mark.heavyLeft - .4f * gap || right > mark.heavyRight + .4f * gap) return false;
        // Test both lobes of a tall mask before it can be split into a chord.
        if (bottom - top > gap) {
            int half = (top + bottom) / 2;
            return localRail(mark, ink, width, left, right, top, half, gap)
                    && localRail(mark, ink, width, left, right, half + 1, bottom, gap);
        }
        int core = (mark.heavyLeft + mark.heavyRight) / 2;
        int mid = (left + right) / 2;
        int radius = Math.round(.42f * gap), center = (top + bottom) / 2;
        if (center < radius || center >= ink.length / width - radius || core < 2*gap || core >= width - 2*gap)
            return false;
        int hits = 0;
        for (int y = center - radius; y <= center + radius; y++) {
            int at = y * width;
            if ((ink[at + core] & 255) >= 115) continue;
            int start = core, end = core;
            while (core - start <= gap && (ink[at + start - 1] & 255) < 115) start--;
            while (end - core <= gap && (ink[at + end + 1] & 255) < 115) end++;
            if (end - start + 1 >= .4f * gap && end - start + 1 <= 1.15f * gap
                    && mid >= start && mid <= end
                    && left >= start - .19f * gap && right <= end + .19f * gap
                    && ++hits >= Math.max(2, Math.round(.18f * gap))) return true;
        }
        return false;
    }


    private static boolean covers(Witness mark, int left, int right, float gap) {
        return mark != null && mark.heavyLeft >= 0 && left >= mark.heavyLeft - .19f * gap
                && right <= mark.heavyRight + .19f * gap
                && (left + right) * .5f >= mark.heavyLeft && (left + right) * .5f <= mark.heavyRight;
    }

    static Witness find(byte[] gray, int width, int height, float anchor, float nominalCenter,
            float gap, boolean closing) {
        return find(gray, width, height, anchor, nominalCenter, gap, closing, false);
    }

    static Witness onStrip(byte[] gray, int width, int height, float anchor, float nominalCenter,
            float gap, boolean closing) {
        return find(gray, width, height, anchor, nominalCenter, gap, closing, true);
    }

    private static Witness find(byte[] gray, int width, int height, float anchor, float nominalCenter,
            float gap, boolean closing, boolean strip) {
        if (gray == null || width <= 0 || height <= 0 || gray.length != (long) width * height
                || !Float.isFinite(anchor) || !Float.isFinite(nominalCenter) || !Float.isFinite(gap)
                || gap < 5 || gap > Math.min(width, height) / 15f
                || nominalCenter < gap * 5 || nominalCenter >= height - gap * 5)
            return null;
        int begin = Math.round(anchor - gap * (closing ? 2.8f : 1.1f));
        int end = Math.round(anchor + gap * (closing ? 1.8f : 5.1f));
        int musicLeft = Math.round(anchor + gap * (closing ? -8f : 5.7f));
        int musicRight = Math.round(anchor + gap * (closing ? -4f : 9.5f));
        if (begin < gap * 3 || end >= width - gap * 3 || musicLeft < 0 || musicRight > width)
            return null;
        int center = strip ? staffCenter(gray, width, nominalCenter, gap, musicLeft, musicRight, .45f, 3)
                : staffCenter(gray, width, nominalCenter, gap, musicLeft, musicRight);
        if (center < 0) return null;
        var witness = findAtCenter(gray, width, center, gap, begin, end, closing, strip);
        if (witness != null || strip || closing) return witness;
        int near = adjacentCenter(gray, width, nominalCenter, gap, anchor, center, false);
        return near < 0 ? null : findAtCenter(gray, width, near, gap, begin, end, false, false);
    }

    // A distant caption or beam can replace an outer rule in the staff fit.
    // Retry a one-space displacement only on a separately supported local staff.
    private static int adjacentCenter(byte[] gray, int width, float nominal, float gap,
            float anchor, int center, boolean closing) {
        int left = Math.round(anchor + (closing ? -4 : 1) * gap);
        int right = Math.round(anchor + (closing ? -1 : 4) * gap);
        int near = staffCenter(gray, width, nominal, gap, left, right, 1.55f, 4);
        float shift = Math.abs(near - center);
        return shift >= .72f * gap && shift <= 1.28f * gap ? near : -1;
    }

    private static Witness findAtCenter(byte[] gray, int width, int center, float gap,
            int begin, int end, boolean closing, boolean strip) {
        var rails = uprightInk(gray, width, center, gap, begin, end);
        Witness result = null;
        for (int i = 1; i < rails.size(); i++) {
            Rail left = rails.get(i - 1), right = rails.get(i);
            Rail outer = closing ? right : left, inner = closing ? left : right;
            int innerWidth = inner.width(), outerWidth = outer.width(), space = right.first - left.last - 1;
            if (innerWidth < 2 || innerWidth > gap * .62f || outerWidth < Math.max(innerWidth * 1.35f, gap * .4f)
                    || outerWidth > gap * 1.3f || space < 2 || space > gap * .95f) continue;
            var dots = pairedDots(gray, width, center, gap, closing ? inner.first : inner.last, closing ? -1 : 1);
            if (dots == null && strip && !closing)
                dots = pairedDots(gray, width, center, gap, inner.last, 1, true);
            if (dots == null) continue;
            if (result != null) return null;
            result = new Witness((left.last + right.first) * .5f / width, center, dots, outer.first, outer.last);
        }
        return result;
    }

    private static int staffCenter(byte[] gray, int width, float nominalCenter, float gap, int left, int right) {
        return staffCenter(gray, width, nominalCenter, gap, left, right, 1.55f, 3);
    }

    static int rowCenter(byte[] gray, int width, float nominalCenter, float gap, int left, int right) {
        return staffCenter(gray, width, nominalCenter, gap, left, right, 3, 4);
    }

    private static int staffCenter(byte[] gray, int width, float nominalCenter, float gap, int left, int right,
            float radius, int minimum) {
        float extent = radius == 1.55f ? 3.7f : radius + 2.15f;
        float supportFraction = radius == 1.55f ? .56f : .47f;
        int first = Math.round(nominalCenter - gap * extent), last = Math.round(nominalCenter + gap * extent);
        int[] horizontalSupport = new int[last - first + 1];
        int neighbor = Math.round(gap * .30f) * width;
        for (int y = first; y <= last; y++) {
            for (int x = left; x < right; x++) {
                int pixel = y * width + x;
                if ((gray[pixel] & 255) + 12 < Math.min(gray[pixel - neighbor] & 255, gray[pixel + neighbor] & 255))
                    horizontalSupport[y - first]++;
            }
        }
        int bestCenter = -1, bestRails = 2, bestSupport = 0;
        float[] spacings = {.91f * gap, gap, 1.09f * gap};
        for (int center = Math.round(nominalCenter - gap * radius);
                center <= Math.round(nominalCenter + gap * radius); center++) {
            for (float spacing : spacings) {
                int realRails = 0, support = 0;
                for (int line = -2; line <= 2; line++) {
                    float ideal = center + line * spacing;
                    int best = 0;
                    for (int y = Math.max(first, Math.round(ideal - gap * .15f));
                            y <= Math.min(last, Math.round(ideal + gap * .15f)); y++)
                        best = Math.max(best, horizontalSupport[y - first]);
                    if (best > (right - left) * supportFraction) realRails++;
                    support += best;
                }
                if (realRails >= minimum && (realRails > bestRails || realRails == bestRails
                        && (support > bestSupport || support == bestSupport
                                && Math.abs(center - nominalCenter) < Math.abs(bestCenter - nominalCenter)))) {
                    bestRails = realRails;
                    bestCenter = center;
                    bestSupport = support;
                }
            }
        }
        return bestCenter;
    }

    private static List<Rail> uprightInk(byte[] gray, int width, int center, float gap, int begin, int end) {
        int top = Math.round(center - gap * 1.35f), bottom = Math.round(center + gap * 1.35f);
        int[] offsets = scaled(gap, -2.2f,-1.9f,-1.6f,1.6f,1.9f,2.2f);
        int[] paper = new int[offsets.length];
        var rails = new ArrayList<Rail>();
        int start = -1;
        for (int x = begin; x <= end + 1; x++) {
            int darkRows = 0;
            if (x <= end) for (int y = top; y <= bottom; y++) {
                int pixel = y * width + x;
                int tone = gray[pixel] & 255;
                if (tone < 158 && localMedian(gray, pixel, offsets, paper) - tone > 25) darkRows++;
            }
            if (darkRows >= (bottom - top + 1) * .67f) {
                if (start < 0) start = x;
            } else if (start >= 0) {
                rails.add(new Rail(start, x - 1));
                start = -1;
            }
        }
        return rails;
    }

    private static DotPair pairedDots(byte[] gray, int width, int center, float gap, int inner, int side) {
        return pairedDots(gray, width, center, gap, inner, side, false);
    }

    private static DotPair pairedDots(byte[] gray, int width, int center, float gap, int inner, int side,
            boolean narrow) {
        return pairedDots(gray, width, center, gap, inner, side, narrow, .8f);
    }

    private static DotPair pairedDots(byte[] gray, int width, int center, float gap, int inner, int side,
            boolean narrow, float tolerance) {
        int[] left = narrow ? scaled(gap, -.42f, -.36f, -.3f) : scaled(gap, -.55f, -.45f, -.4f);
        int[] right = narrow ? scaled(gap, .3f, .36f, .42f) : scaled(gap, .4f, .45f, .55f);
        int[] dot = narrow ? new int[]{-1, 0, 1} : new int[]{-2, -1, 0, 1, 2};
        int[] paperSamples = new int[3], dotSamples = new int[dot.length];
        int top = Math.round(center - 1.6f * gap), bottom = Math.round(center + 1.6f * gap);
        columns: for (int distance = Math.round(gap * .40f); distance <= Math.round(gap * 1.35f); distance++) {
            int x = inner + side * distance;
            int start = -1;
            double peak = 0;
            var spots = new ArrayList<Float>();
            for (int y = top; y <= bottom + 1; y++) {
                int pixel = y * width + x;
                double contrast = y > bottom ? 0 : Math.min(localMedian(gray,pixel,left,paperSamples),
                        localMedian(gray,pixel,right,paperSamples)) - localMedian(gray,pixel,dot,dotSamples);
                if (contrast >= 25) {
                    if (start < 0) start = y;
                    peak = Math.max(peak, contrast);
                } else if (start >= 0) {
                    if (y - start >= gap * (narrow ? .11f : .13f) && y - start <= gap * .8f && peak >= (narrow ? 34 : 55)) {
                        float middle = (start + y - 1) * .5f;
                        for (float upper : spots) {
                            float spacing = middle - upper;
                            if (spacing >= gap * .62f && spacing <= gap * 1.32f
                                    && Math.abs((middle + upper) * .5f - center) <= gap * tolerance) {
                                // Staff crossings interrupt local contrast even on an unbroken barline.
                                // In a shaded photograph even bare paper can fall below
                                // the nominal threshold. Require local paper on both sides.
                                int dark = 0;
                                for (int row = top; row <= bottom; row++) {
                                    int at = row * width + x;
                                    int value = gray[at] & 255;
                                    if (value >= 158) continue;
                                    if (value >= 105) {
                                        double paper = Math.min(localMedian(gray, at, left, paperSamples),
                                                localMedian(gray, at, right, paperSamples));
                                        if (paper >= 120 && value + 16 >= paper) continue;
                                    }
                                    dark++;
                                }
                                if (dark >= (bottom - top + 1) * .92f) continue columns;
                                return new DotPair(x, upper, middle);
                            }
                        }
                        spots.add(middle);
                    }
                    start = -1;
                    peak = 0;
                }
            }
        }
        return null;
    }

    private static int[] scaled(float gap, float... distances) {
        int[] result = new int[distances.length];
        for (int i = 0; i < distances.length; i++) result[i] = Math.round(gap * distances[i]);
        return result;
    }

    private static double localMedian(byte[] gray, int pixel, int[] offsets, int[] samples) {
        for (int i = 0; i < offsets.length; i++) samples[i] = gray[pixel + offsets[i]] & 255;
        Arrays.sort(samples);
        return (samples[samples.length / 2] + samples[(samples.length - 1) / 2]) * .5;
    }

    // A camera blur can close the paper slit between the thin and heavy rails.
    // Require a lighter valley between separate dark cores in several staff spaces.
    static Witness closingAtRoof(byte[] ink, int width, int height, float anchor, float nominal, float gap) {
        if (!(gap >= 8 && gap <= 30 && anchor >= 9 * gap && anchor < width - 5 * gap
                && nominal >= 5 * gap && nominal < height - 5 * gap)) return null;
        int center = staffCenter(ink, width, nominal, gap, Math.round(anchor - 8 * gap), Math.round(anchor - 4 * gap));
        if (center < 0) return null;
        var witness = closingAtCenter(ink, width, center, anchor, gap);
        if (witness != null) return witness;
        int near = adjacentCenter(ink, width, nominal, gap, anchor, center, true);
        return near < 0 ? null : closingAtCenter(ink, width, near, anchor, gap);
    }

    // A one-pixel slit can disappear after deskewing. Reuse the contrast
    // proof from the repeat detector before assigning an augmentation dot.
    static boolean closingDot(byte[] ink, int w, int h, float x, float y, float middle, float gap) {
        if (gap < 8 || gap > 30 || x < 6*gap || x >= w-6*gap || middle < 3*gap || middle >= h-3*gap)
            return false;
        int column = Math.round(x + 1.72f*gap);
        for (int i = -1; i <= 1; i++) {
            if ((ink[Math.round(middle+i*gap)*w+column] & 255) > 130) return false;
        }
        var hit = closingAtCenter(ink, w, Math.round(middle), x + 1.45f*gap, gap);
        return hit != null && Math.abs(hit.dots.x - x) < .25f*gap
                && Math.min(Math.abs(hit.dots.upper - y), Math.abs(hit.dots.lower - y)) < .22f*gap;
    }

    // A mask at a system end can straddle both vertical rules. The
    // two images must cover its full width and agree on the slit and dots.
    static boolean closingMask(byte[] a, byte[] b, int w, int h, float edge, float middle, float gap,
            int left, int right, int top, int bottom) {
        if (a == b || b == null || a == null || a.length != (long) w*h || b.length != a.length
                || gap < 8 || gap > 30 || edge < 6*gap || edge >= w-6*gap
                || middle < 3*gap || middle >= h-3*gap || top < middle-2.3f*gap || bottom > middle+2.3f*gap
                || left > edge || right < edge || right-left > 1.35f*gap || bottom-top > 1.5f*gap) return false;
        int center = Math.round(middle);
        var first = closingAtCenter(a, w, center, edge, gap, left, right);
        if (first == null) return false;
        var second = closingAtCenter(b, w, center, edge, gap, left, right);
        return second != null && Math.abs(second.x-first.x)*w < .16f*gap
                && Math.abs(first.dots.x-second.dots.x) <= .2f*gap
                && Math.abs(first.dots.upper-second.dots.upper) <= .2f*gap
                && Math.abs(first.dots.lower-second.dots.lower) <= .2f*gap;
    }

    private static Witness closingAtCenter(byte[] ink, int width, int center, float anchor, float gap) {
        return closingAtCenter(ink, width, center, anchor, gap, -1, -1);
    }

    private static Witness closingAtCenter(byte[] ink, int width, int center, float anchor, float gap,
            int left, int right) {
        var rails = uprightInk(ink, width, center, gap, Math.round(anchor - 1.8f * gap),
                Math.round(anchor + 1.8f * gap));
        if (rails.isEmpty() || rails.size() > 2) return null;
        int first = rails.get(0).first(), last = rails.get(rails.size() - 1).last();
        if (last - first < .9f * gap || last - first > 1.75f * gap) return null;
        if (left >= 0 && (left < first || right > last + .1f * gap)) return null;
        var dots = pairedDots(ink, width, center, gap, first, -1, false, .48f);
        if (dots == null) return null;
        // A fractional inset can miss a dark core by one pixel. Verify the
        // complete slit on either adjacent sample grid, never mixing rows.
        for (int inset = Math.round(.25f * gap); inset <= Math.ceil(.25f * gap); inset++) {
            for (int slit = first + inset; slit < first + gap * .70f && slit + inset * 2 <= last; slit++) {
                if (left >= 0 && (left > slit || right < slit + 2 * inset)) continue;
                int clear = 0;
                for (int y = Math.round(center - 1.6f * gap); y < center + 1.6f * gap; y++) {
                    int i = y * width + slit;
                    int core = Math.max(ink[i - inset] & 255, Math.max(ink[i + inset] & 255, ink[i + 2 * inset] & 255));
                    if (core < 116 && (ink[i] & 255) >= core + 38) clear++;
                }
                if (clear >= .73f * gap) return new Witness(slit / (float) width, center, dots);
            }
        }
        return null;
    }
}
