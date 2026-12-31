// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Staff-local raw candidates; verify the full crossed body and paired terminals. */
final class NavigationSegnoGlyphs {
    // A system heading can place the Segno slightly above the usual six-space band.
    static final float MAX_STAFF_DISTANCE = 6.25f;
    private static final float MAX_BODY_HEIGHT = 5f;
    private static final float MAX_BODY_WIDTH = 4f;

    private NavigationSegnoGlyphs() {}

    static List<ScoreNavigationDetector.Glyph> detect(
            byte[] gray, int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        return detect(gray, null, width, height, staffs);
    }

    static List<ScoreNavigationDetector.Glyph> detect(byte[] gray, byte[] source,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        if (gray == null
                || width <= 0
                || height <= 0
                || gray.length != (long) width * height
                || staffs == null) return List.of();
        var result = new ArrayList<ScoreNavigationDetector.Glyph>();
        boolean[] seen = new boolean[0];
        int[] queue = new int[0];
        for (var staff : staffs) {
            float gap = staff.gap();
            if (gap < 5 || !Float.isFinite(gap)) continue;
            // Boundary ownership can accept a sign ending just over six gaps above the staff.
            // Leave room for a destination printed larger than the notes on its staff.
            int top =
                    Math.max(0, Math.round(staff.top()
                            - gap * (MAX_STAFF_DISTANCE + MAX_BODY_HEIGHT + .25f)));
            int nominalEnd = Math.round(staff.top() - gap * .5f);
            boolean paired = source != null && source != gray && source.length == gray.length;
            int bottom = Math.min(height - 1, paired ? Math.round(staff.top() + gap * 1.2f) : nominalEnd);
            if (bottom <= top) continue;
            int rows = bottom - top + 1, bandSize = width * rows, offset = top * width;
            boolean fresh = seen.length < bandSize;
            if (fresh) seen = new boolean[bandSize];
            if (queue.length == 0) queue = new int[Math.min(256, bandSize)];
            boolean hasIntermediateInk = false;
            for (int threshold = 80; threshold <= 140; threshold += 60) {
                if (threshold == 140 && !hasIntermediateInk) break;
                if (!fresh || threshold != 80) Arrays.fill(seen, 0, bandSize, false);
                // Only follow connected ink into the staff. Do not scan the rules
                // themselves as additional seeds for a navigation symbol.
                int seeds = Math.max(0, Math.min(rows, nominalEnd - top + 1)) * width;
                for (int seed = 0; seed < seeds; seed++) {
                    int tone = gray[offset + seed] & 255;
                    if (tone > threshold) {
                        if (!hasIntermediateInk && tone <= 140) hasIntermediateInk = true;
                        continue;
                    }
                    if (seen[seed]) continue;
                    int take = 0, size = 1, l = width, r = -1, t = seed / width, b = t;
                    queue[0] = seed;
                    seen[seed] = true;
                    while (take < size) {
                        int at = queue[take++], y = at / width, row = y * width;
                        int first = at - row, last = first;
                        while (first > 0 && !seen[row + first - 1]
                                && (gray[offset + row + first - 1] & 255) <= threshold) first--;
                        while (last + 1 < width && !seen[row + last + 1]
                                && (gray[offset + row + last + 1] & 255) <= threshold) last++;
                        Arrays.fill(seen, row + first, row + last + 1, true);
                        l = Math.min(l, first);
                        r = Math.max(r, last);
                        b = Math.max(b, y);
                        // Include the diagonal neighbors at each end of the run.
                        int firstNeighbor = Math.max(0, first - 1);
                        int lastNeighbor = Math.min(width - 1, last + 1);
                        for (int step = -1; step <= 1; step += 2) {
                            int ny = y + step;
                            if (ny < 0 || ny >= rows) continue;
                            int neighborRow = row + step * width;
                            int lastPixel = neighborRow + lastNeighbor;
                            for (int next = neighborRow + firstNeighbor; next <= lastPixel; next++) {
                                if (seen[next] || (gray[offset + next] & 255) > threshold) continue;
                                seen[next] = true;
                                if (size == queue.length)
                                    queue = Arrays.copyOf(queue, size + Math.min(size, bandSize - size));
                                queue[size++] = next;
                                while (next < lastPixel && !seen[next + 1]
                                        && (gray[offset + next + 1] & 255) <= threshold) next++;
                            }
                        }
                    }
                    float w = r - l + 1, h = b - t + 1;
                    if (t == 0 || b == rows - 1 || w < gap || h < gap
                            || staff.top() - (top + b) > gap * MAX_STAFF_DISTANCE + 1
                            || w > gap * MAX_BODY_WIDTH || h > gap * MAX_BODY_HEIGHT) continue;
                    if (paired && w >= 16 && b + top >= staff.top() - 2.25f * gap) {
                        var close = closeSign(gray, source, width, height, l, top + t, r, top + b, staff);
                        if (close != null) {
                            if (!alreadySeen(result, close.centerX(), (close.top() + close.bottom()) * .5f,
                                    gap, width, height)) result.add(close);
                            continue;
                        }
                    }
                    if (h < gap * 1.6f
                            || w / h < .55f
                            || w / h > .95f) continue;
                    float cx = (l + r) * .5f / width, cy = (2 * top + t + b) * .5f / height;
                    if (alreadySeen(result, cx, cy, gap, width, height)) continue;
                    float glyphGap = Math.max(gap, Math.max(w / 3f, h / 3.5f));
                    boolean extended = top + b >= nominalEnd;
                    if (extended && !clearOfStaff(gray, source, width, height, (l + r) / 2, top + b, staff))
                        continue;
                    boolean separate = SegnoFragmentInk.matches(gray, width, height, l, top + t, r, top + b, glyphGap);
                    if (extended && separate)
                        separate = SegnoFragmentInk.matches(source, width, height, l, top + t, r, top + b, glyphGap);
                    if (!separate) {
                        if (source == null || source == gray || source.length != gray.length) continue;
                        boolean cores = SegnoFragmentInk.darkDotCores(gray, width, height, l, top + t, r, top + b, glyphGap)
                                && SegnoFragmentInk.darkDotCores(source, width, height, l, top + t, r, top + b, glyphGap);
                        if (cores && w >= 12 && h >= 16)
                            cores = curls(gray, width, l, top + t, r, top + b)
                                    && curls(source, width, l, top + t, r, top + b);
                        if (!cores && !(joined(gray, width, l, top + t, r, top + b, gap)
                                && joined(source, width, l, top + t, r, top + b, gap))) continue;
                    }
                    result.add(
                            new ScoreNavigationDetector.Glyph(
                                    ScorePlaybackDirection.Kind.SEGNO,
                                    cx,
                                    (top + t) / (float) height,
                                    (top + b) / (float) height));
                }
            }
        }
        return List.copyOf(result);
    }

    // Reuse the navigation reader's complete, paired evidence for a tiny
    // semantic island in the curl of a sign with engraved terminals.
    static boolean ownsCloseFragment(byte[] gray, byte[] source, int width, int height,
            int x, int y, float staffTop, float gap) {
        if (gray == null || source == null || gray == source || source.length != gray.length
                || gray.length != (long) width * height || !(gap >= 8 && gap <= 32)
                || y > staffTop - .6f * gap || y < staffTop - 3.5f * gap) return false;
        int reach = Math.round(3 * gap);
        if (x < reach || x + reach >= width || y < reach || y + reach >= height) return false;
        var staff = new PlayingTechniqueDetector.Staff(staffTop, staffTop + 4 * gap, gap, 0, 1);
        var scan = new PrintedInkComponents();
        for (int level = 80; level <= 140; level += 60) {
            boolean complete = scan.scan(gray, width, x - reach, y - reach, x + reach + 1, y + reach + 1,
                    level, (l, t, r, b, count) -> x < l || x >= r || y < t || y >= b
                            || r - l < 16 || b - 1 < staffTop - 2.25f * gap
                            || closeSign(gray, source, width, height, l, t, r - 1, b - 1, staff) == null);
            if (!complete) return true;
        }
        return false;
    }

    // Some engraved segni have ball terminals on the S and no outer dots.
    // Only admit that form immediately above a measured staff. Require the
    // full opposing curls, diagonal and symmetric sides on both readings.
    private static ScoreNavigationDetector.Glyph closeSign(byte[] gray, byte[] source, int width, int height,
            int left, int top, int right, int bottom, PlayingTechniqueDetector.Staff staff) {
        int w = right - left + 1, h = bottom - top + 1;
        float gap = staff.gap();
        if (w < 1.4f * gap || w > 2.25f * gap || h < .75f * w
                || h > 1.43f * w || bottom > staff.top() + Math.ceil(.5f * gap))
            return null;
        // A light slash can lose either tip at the component threshold.
        // Bound the inferred height by local scale. Allow one pixel of
        // asymmetry when a resampled contour clips the slash unequally.
        int extent = h < 1.15f * w
                ? Math.max(h, Math.min(Math.round(w * 1.24f), (int) (gap * 2.5f))) : h;
        int y = top - (extent - h) / 2;
        if (y < 0 || y + extent > height) return null;
        int x = (left + right) / 2;
        int limit = extent == h ? y : Math.max(0, y - Math.round(.10f * w));
        if (extent > h && y + extent < height) y++;
        while (true) {
            int style = crossedBody(gray, width, left, y, w, extent);
            if (style != 0 && style == crossedBody(source, width, left, y, w, extent)) break;
            if (y == limit) return null;
            y--;
        }
        float center = (staff.top() + staff.bottom()) * .5f;
        int radius = Math.round(1.5f * gap);
        if (center < 6 * gap || center >= height - 6 * gap || x < radius || x + radius >= width) return null;
        int a = CaptionedRepeatEdge.rowCenter(gray, width, center, gap, x - radius, x + radius);
        int b = CaptionedRepeatEdge.rowCenter(source, width, center, gap, x - radius, x + radius);
        int clearance = Math.min(a, b) - (y + extent - 1);
        return Math.abs(a - b) <= .25f * gap && clearance >= Math.round(2.12f * gap)
                && clearance <= Math.round(2.8f * gap)
                ? new ScoreNavigationDetector.Glyph(ScorePlaybackDirection.Kind.SEGNO,
                        (left + right) * .5f / width, y / (float) height, (y + extent - 1) / (float) height)
                : null;
    }

    /**
     * An engraved return sign can touch the ending bracket or lose a slash tip.
     * At a proved D.S. close, use the local staff instead of a component box.
     * The two exposures must agree on the crossed body and both flank dots.
     */
    static boolean atClosingBar(byte[] gray, byte[] source, int width, int height,
            MeasureRegion previous, MeasureRegion bar) {
        if (gray == null || source == null || source == gray) return false;
        float dx = (bar.left() + bar.right() - previous.left() - previous.right()) * width;
        if (!(dx > 0)) return false;
        float slope = (bar.top() + bar.bottom() - previous.top() - previous.bottom()) * height / dx;
        float span = (bar.bottom() - bar.top()) * height - Math.abs(slope) * (bar.right() - bar.left()) * width;
        float hint = span / 8.2f, edge = bar.right() * width;
        float sample = edge - 3 * hint;
        var frame = LocalDirectionRails.at(gray, source, width, height, previous, bar, sample, hint);
        if (frame == null || !(frame.gap() >= 8 && frame.gap() <= 24)) return false;
        float gap = frame.gap();
        float center = frame.bottom() - 2 * gap + (edge - sample) * slope;
        if (returnSign(gray, source, width, height, edge, center, gap, slope, false)) return true;
        // A printed natural can move the box edge past the actual double rule.
        // Search inside that edge only if the double rule and natural are both present.
        float inner = edge - 2 * gap;
        return CourtesyCancellationClosing.atClosingSign(gray, source, width, height, previous, bar, inner, gap)
                && returnSign(gray, source, width, height, inner, center - 2 * gap * slope, gap, slope, true);
    }

    private static boolean returnSign(byte[] gray, byte[] source, int width, int height,
            float edge, float center, float gap, float slope, boolean courtesy) {
        int radius = Math.round(2.25f * gap), size = 2 * radius + 1;
        byte[] prepared = new byte[size * size], original = new byte[size * size];
        for (int i = 0; i < prepared.length; i++) {
            float across = i % size - radius, rise = i / size - radius - 4 * gap;
            int x = Math.round(edge + across - (!courtesy && Math.abs(slope) > .1f ? slope * rise : 0));
            int y = Math.round(center + rise + slope * across);
            if (x < 0 || x >= width || y < 0 || y >= height) return false;
            prepared[i] = gray[y * width + x];
            original[i] = source[y * width + x];
        }
        int tolerance = Math.round(.7f * gap);
        for (int w = Math.max(16, Math.round(1.4f * gap)); w <= 2.25f * gap; w++)
            for (int h = Math.round(1.15f * w); h <= 1.43f * w; h++)
                for (int x = radius - tolerance - w / 2; x <= radius + tolerance - w / 2; x++)
                    for (int b = Math.round(radius + 1.2f * gap); b <= Math.round(radius + 1.88f * gap); b++) {
                        int y = b - h + 1;
                        if (crossedBody(prepared, size, x, y, w, h) == 1
                                && crossedBody(original, size, x, y, w, h) == 1) return true;
                        if (courtesy && joined(prepared, size, x, y, x + w - 1, b, gap)
                                && joined(original, size, x, y, x + w - 1, b, gap)) return true;
                    }
        return false;
    }

    private static int crossedBody(byte[] ink, int stride, int left, int top, int w, int h) {
        int a = terminal(ink, top * stride + left, 1, stride, w, h);
        return a != 0 && a == terminal(ink, (top + h - 1) * stride + left + w - 1, -1, -stride, w, h) ? a : 0;
    }

    // Distinguish a dot, an empty flank and ambiguous ink. A one-sided dot is insufficient.
    private static int terminal(byte[] ink, int origin, int dx, int dy, int w, int h) {
        int paper = Math.min(tone(ink, origin, dx, dy, w, h, .27f, .23f),
                tone(ink, origin, dx, dy, w, h, .48f, .30f));
        if (tone(ink, origin, dx, dy, w, h, .41f, .17f) + 45 > paper
                || tone(ink, origin, dx, dy, w, h, .13f, .37f) + 42 > paper
                || tone(ink, origin, dx, dy, w, h, .34f, .42f) + 42 > paper
                || tone(ink, origin, dx, dy, w, h, .50f, .50f) + 65 > paper
                || tone(ink, origin, dx, dy, w, h, .24f, .09f) + 30 > paper
                || tone(ink, origin, dx, dy, w, h, .09f, .24f) + 20 > paper) return 0;
        for (int i = 1; i <= 4; i++) {
            float f = i * .1f;
            int p = origin + Math.round((.87f - .74f * f) * (w - 1)) * dx + Math.round(f * (h - 1)) * dy;
            int darkest = 255;
            for (int row = -1; row <= 1; row++)
                for (int col = -1; col <= 1; col++)
                    darkest = Math.min(darkest, ink[p + row * dy + col * dx] & 255);
            if (darkest + 30 > paper) return 0;
        }
        int dot = tone(ink, origin, dx, dy, w, h, .88f, .38f);
        return dot + 45 < paper ? 1 : dot + 15 >= paper ? 2 : 0;
    }

    private static boolean alreadySeen(List<ScoreNavigationDetector.Glyph> result, float cx, float cy,
            float gap, int width, int height) {
        for (var prior : result)
            if (Math.abs(prior.centerX() - cx) * width < gap
                    && Math.abs((prior.top() + prior.bottom()) * .5f - cy) * height < gap)
                return true;
        return false;
    }

    // A tilted system can leave the nominal row above the local rules.
    // Keep the same half-space clearance on both physical staff readings.
    private static boolean clearOfStaff(byte[] gray, byte[] source, int width, int height, int x, int y,
            PlayingTechniqueDetector.Staff staff) {
        float gap = staff.gap(), center = (staff.top() + staff.bottom()) * .5f;
        int radius = Math.round(1.5f * gap);
        if (center < 6 * gap || center >= height - 6 * gap || x < radius || x + radius >= width) return false;
        int a = CaptionedRepeatEdge.rowCenter(gray, width, center, gap, x - radius, x + radius);
        int b = CaptionedRepeatEdge.rowCenter(source, width, center, gap, x - radius, x + radius);
        return Math.abs(a - b) <= .25f * gap && Math.min(a, b) - y >= 2.5f * gap;
    }

    // A diagonal between two dots can also occur in dense lettering.
    private static boolean curls(byte[] ink, int stride, int left, int top, int right, int bottom) {
        int w = right - left + 1, h = bottom - top + 1;
        return openCurl(ink, top * stride + left, 1, stride, w, h)
                && openCurl(ink, bottom * stride + right, -1, -stride, w, h);
    }

    // A heavy impression may join the side dots to the diagonal at every
    // threshold. Both curls must have open counters, dark outer lobes and
    // clear paper beyond their dots. Check each half by rotating it 180Â°.
    private static boolean joined(byte[] ink, int stride, int left, int top, int right, int bottom, float gap) {
        int w = right - left + 1, h = bottom - top + 1;
        if (w < 12 || h < 16 || w > 2.6f * gap || h > 3.2f * gap || w < .64f * h) return false;
        return curl(ink, stride, left, top, w, h, 1)
                && curl(ink, stride, right, bottom, w, h, -1);
    }

    private static boolean curl(byte[] ink, int stride, int x, int y, int w, int h, int direction) {
        int origin = y * stride + x, dy = direction * stride;
        if (!openCurl(ink, origin, direction, dy, w, h)) return false;
        int paper = tone(ink, origin, direction, dy, w, h, .66f, .13f);
        // Follow the slash from this corner into the crossing.
        for (int i = 1; i <= 5; i++) {
            float f = i * .10f;
            int px = x + Math.round((1 - f) * (w - 1) * direction);
            int py = y + Math.round(f * (h - 1) * direction);
            int darkest = 255;
            for (int row = py - 1; row <= py + 1; row++)
                for (int col = px - 1; col <= px + 1; col++)
                    darkest = Math.min(darkest, ink[row * stride + col] & 255);
            if (darkest + 35 > paper) return false;
        }
        return true;
    }

    private static boolean openCurl(byte[] ink, int origin, int direction, int dy, int w, int h) {
        int rim = Math.max(tone(ink, origin, direction, dy, w, h, .13f, .21f),
                tone(ink, origin, direction, dy, w, h, .40f, .15f));
        int opening = Math.min(tone(ink, origin, direction, dy, w, h, .27f, .23f),
                tone(ink, origin, direction, dy, w, h, .50f, .29f));
        if (opening < rim + 30 || tone(ink, origin, direction, dy, w, h, .30f, .40f) + 30 > opening)
            return false;
        int paper = tone(ink, origin, direction, dy, w, h, .66f, .13f);
        int dot = tone(ink, origin, direction, dy, w, h, .88f, .38f);
        if (paper < dot + 42 || tone(ink, origin, direction, dy, w, h, .91f, .52f) < dot + 30)
            return false;
        return true;
    }

    private static int tone(byte[] ink, int origin, int dx, int dy, int w, int h, float u, float v) {
        int left = Math.round((u - .045f) * w), right = Math.round((u + .045f) * w);
        int top = Math.round((v - .045f) * h), bottom = Math.round((v + .045f) * h);
        int sum = 0;
        for (int i = top; i < bottom; i++)
            for (int j = left; j < right; j++) sum += ink[origin + i * dy + j * dx] & 255;
        return sum / ((right - left) * (bottom - top));
    }
}
