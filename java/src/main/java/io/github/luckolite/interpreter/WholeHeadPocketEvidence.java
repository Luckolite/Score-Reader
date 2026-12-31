// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** A whole oval has an upright, forward-leaning enclosed opening. */
final class WholeHeadPocketEvidence {
    /** A below-staff OCR box may overlap a bass whole note and its two short ledger lines. */
    static boolean bassLedgerWhole(
            ScoreNoteEvent note, byte[] gray, int width, int height, float x, float y, float gap) {
        if (note.staffCount() < 2 || note.staffIndex() != note.staffCount() - 1
                || note.staffStep() != -5
                || note.kind() != ScoreNoteEvent.Kind.PITCHED
                || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                || (note.unbeamedDurationBeats() != ScoreNoteEvent.DURATION_WHOLE
                    && note.unbeamedDurationBeats() != ScoreNoteEvent.DURATION_HALF)
                || note.stemDirection() != 0 || note.beamCount() != 0) return false;
        int left = Math.round(x - gap * .74f), right = Math.round(x + gap * .74f);
        int top = Math.round(y - gap * .6f), bottom = Math.round(y + gap * .6f);
        if (left < 0 || right >= width || top < 0 || bottom >= height
                || !Float.isFinite(gap) || gap < 8 || gap > 48 || gray == null || gray.length != (long) width * height
                || (!proved(gray, width, height, left, top, right, bottom, gap)
                    && !fadedBassPocket(gray, width, Math.round(x), Math.round(y), gap)))
            return false;
        return isolatedLedgerAbove(gray, width, height, x, y - gap * .5f, gap)
                && isolatedLedgerAbove(gray, width, height, x, y - gap * 1.5f, gap);
    }

    static boolean ledgerOctaveInk(byte[] ink, int width, int height,
            float x, float high, float low, float gap) {
        if (!Float.isFinite(gap) || gap < 12 || gap > 26 || Math.abs(low - high - 3.5f * gap) > gap * .24f)
            return false;
        int cx = Math.round(x), cy = Math.round(low), r = Math.round(gap * .59f);
        float interval = (low - high) / 3.5f;
        if (cx - r < 0 || cx + r >= width || high - r < 0 || cy + r >= height
                || !slantedHalf(ink, width, height, cx - r, cy - r, cx + r, cy + r, gap)
                || !hasEnclosedOpening(ink, width, height, cx - r, Math.round(high) - r,
                        cx + r, Math.round(high) + r, x, high, gap)) return false;
        for (int i = 0; i < 5; i++)
            if (!isolatedLedgerAbove(ink, width, height, x, high + interval * i, gap)) return false;
        return true;
    }

    private static boolean isolatedLedgerAbove(
            byte[] gray, int width, int height, float x, float y, float gap) {
        int left = Math.round(x - gap * .83f), right = Math.round(x + gap * .83f);
        int margin = Math.round(gap * .45f), tolerance = Math.max(1, Math.round(gap * .16f));
        if (left < margin || right >= width - margin) return false;
        for (int row = Math.max(0, Math.round(y) - tolerance);
                row <= Math.min(height - 1, Math.round(y) + tolerance); row++) {
            int at = row * width;
            if ((gray[at + left - margin] & 255) < 205
                    || (gray[at + right + margin] & 255) < 205) continue;
            int ink = 0;
            for (int col = left; col <= right; col++)
                if ((gray[at + col] & 255) < 175) ink++;
            if (ink >= (right - left + 1) * .93f) return true;
        }
        return false;
    }

    // The lower lip can fade into the paper. Require two thick walls around a
    // narrow opening that leans right, opposite to a stemmed half-note pocket.
    private static boolean fadedBassPocket(byte[] gray, int width, int cx, int cy, float gap) {
        int reach = Math.round(.66f * gap), wall = Math.round(.19f * gap);
        int first = 0, last = 0, rows = 0;
        for (int y = cy - Math.round(.24f * gap); y <= cy + Math.round(.26f * gap); y++) {
            int p = y * width + cx;
            if ((gray[p] & 255) < 190) continue;
            int a = 0, b = 0;
            while (a < reach && (gray[p - a] & 255) >= 170) a++;
            while (b < reach && (gray[p + b] & 255) >= 170) b++;
            if (a + b < gap * .24f || a + b > gap * .62f
                    || Math.max(a, b) + wall > reach) continue;
            int n = 0;
            while (n < wall && (gray[p - a - n] & 255) < 170
                    && (gray[p + b + n] & 255) < 170) n++;
            if (n < wall) continue;
            if (rows++ == 0) first = b - a;
            last = b - a;
        }
        return rows >= gap * .38f && last - first >= gap * .16f;
    }

    static boolean proved(
            byte[] gray,
            int width,
            int height,
            int left,
            int top,
            int right,
            int bottom,
            float gap) {
        if (gray == null
                || width < 1
                || height < 1
                || gray.length != (long) width * height
                || !Float.isFinite(gap)
                || gap < 6
                || left < 0
                || top < 0
                || right >= width
                || bottom >= height
                || right < left
                || bottom < top) return false;
        int w = right - left + 1, h = bottom - top + 1;
        if (w < gap * 1.35f || w > gap * 2.4f || h < gap * .65f || h > gap * 1.4f) return false;
        return pocket(gray, width, left, top, w, h, gap, 170, false)
                && pocket(gray, width, left, top, w, h, gap, 205, false);
    }

    /** A short ledger can split the opening of a whole oval into two small pockets. */
    static boolean shortLedgerPocket(
            byte[] gray, int width, int height, int left, int top, int right, int bottom,
            float centerX, float centerY, float gap) {
        int w = right - left + 1, h = bottom - top + 1;
        if (gray == null || gray.length != (long) width * height || gap < 8
                || w < gap * 1.35f || w > gap * 2.20f
                || h < gap * .70f || h > gap * 1.50f
                || top < 1 || bottom >= height - 1) return false;
        int reach = Math.max(2, Math.round(gap * .22f));
        int blank = Math.round(gap * .80f);
        if (left < blank || right + blank >= width) return false;
        int first = -1, last = -1;
        int center = Math.round(centerY);
        for (int y = Math.max(top + 1, center - Math.round(gap * .30f));
                y <= Math.min(bottom - 1, center + Math.round(gap * .30f)); y++) {
            int at = y * width;
            if ((gray[at + left - blank] & 255) < 185
                    || (gray[at + right + blank] & 255) < 185) continue;
            int crossing = 0;
            for (int x = left - reach; x <= right + reach; x++)
                if ((gray[at + x] & 255) < 170) crossing++;
            if (crossing < (w + 2 * reach) * .90f) continue;
            if (first < 0) first = y;
            last = y;
        }
        if (first < 0 || last - first + 1 > gap * .36f
                || first < top + h * .24f || last > bottom - h * .24f) return false;

        // Both sides of the crossing need aperture ink contrast between the
        // oval walls. At least one aperture must still have a paper-bright row.
        int x0 = Math.max(left + reach, Math.round(centerX - gap * .32f));
        int x1 = Math.min(right - reach, Math.round(centerX + gap * .32f));
        int upper = 0, lower = 0, bright = 0;
        for (int y = top + 2; y <= bottom - 2; y++) {
            if (y >= first && y <= last) continue;
            int at = y * width;
            if ((gray[at + left - reach] & 255) < 185
                    || (gray[at + right + reach] & 255) < 185) continue;
            int run = 0, longest = 0, paper = 0;
            for (int x = x0; x <= x1; x++) {
                if ((gray[at + x] & 255) >= 178) {
                    longest = Math.max(longest, ++run);
                    if ((gray[at + x] & 255) >= 205) paper++;
                } else run = 0;
            }
            if (longest < Math.max(3, Math.round(gap * .24f))) continue;
            boolean leftWall = false, rightWall = false;
            for (int x = left; x < x0; x++) leftWall |= (gray[at + x] & 255) < 115;
            for (int x = x1 + 1; x <= right; x++) rightWall |= (gray[at + x] & 255) < 115;
            if (!leftWall || !rightWall) continue;
            if (y < first) upper++; else lower++;
            if (paper >= Math.max(2, Math.round(gap * .18f))) bright++;
        }
        return upper >= 1 && lower >= 1 && upper + lower >= 3 && bright >= 1
                && hasEnclosedOpening(gray, width, height, left, top, right, bottom, centerX, centerY, gap);
    }

    /**
     * Refuses positive filled-body authority only for a real enclosed raw-light island
     * inside the proposed body bounds and central ellipse. External gliss pockets are outside
     * this body-local domain and cannot borrow the notehead's own shaft evidence.
     */
    static boolean hasEnclosedOpening(
            byte[] gray, int width, int height, int left, int top, int right, int bottom,
            float centerX, float centerY, float gap) {
        return hasEnclosedOpening(gray, width, height, left, top, right, bottom,
                centerX, centerY, gap, 4, 2);
    }

    static boolean hasEnclosedOpening(
            byte[] gray, int width, int height, int left, int top, int right, int bottom,
            float centerX, float centerY, float gap, int minimumArea, int minimumRows) {
        if (gray == null || width < 1 || height < 1 || gray.length != (long) width * height
                || !Float.isFinite(gap) || gap < 6 || !Float.isFinite(centerX) || !Float.isFinite(centerY)
                || left < 0 || top < 0 || right >= width || bottom >= height || right < left || bottom < top) return true;
        int w = right - left + 1, h = bottom - top + 1;
        long area = (long) w * h;
        if (area <= 0 || area > 32_768 || area * 6L > 200_000L) return true;
        boolean[] seen = new boolean[(int) area];
        int[] queue = new int[(int) area];
        float rx = Math.max(1f, w * .5f), ry = Math.max(1f, h * .5f);
        int[] neighborDeltas = {-1, 1, -w, w};
        for (int seed = 0; seed < area; seed++) {
            if (seen[seed] || (gray[(top + seed / w) * width + left + seed % w] & 255) < 205) continue;
            int read = 0, end = 1, minX = w, minY = h, maxX = -1, maxY = -1;
            long sumX = 0, sumY = 0;
            queue[0] = seed;
            seen[seed] = true;
            boolean edge = false;
            while (read < end) {
                int p = queue[read++], x = p % w, y = p / w;
                edge |= x == 0 || x == w - 1 || y == 0 || y == h - 1;
                minX = Math.min(minX, x); maxX = Math.max(maxX, x);
                minY = Math.min(minY, y); maxY = Math.max(maxY, y);
                sumX += left + x; sumY += top + y;
                // Reuse the bounded neighborhood offsets for every visited opening pixel.
                for (int d : neighborDeltas) {
                    int n = p + d;
                    if (n < 0 || n >= area || Math.abs(n % w - x) + Math.abs(n / w - y) != 1 || seen[n]) continue;
                    if ((gray[(top + n / w) * width + left + n % w] & 255) >= 205) {
                        seen[n] = true;
                        queue[end++] = n;
                    }
                }
            }
            if (edge || end < minimumArea || maxX - minX < 1 || maxY - minY + 1 < minimumRows) continue;
            double mx = sumX / (double) end, my = sumY / (double) end;
            double nx = (mx - centerX) / rx, ny = (my - centerY) / ry;
            if (nx * nx + ny * ny <= .70) return true;
        }
        return false;
    }
    /** Confirms a small open fragment inside one much taller printed glyph. */
    static boolean tallOpenGlyphFragment(byte[] gray, int width, int height,
            int minX, int minY, int maxX, int maxY, float centerX, float centerY, int area, float gap) {
        if (gray == null || gray.length != (long) width * height || !(gap >= 7 && gap <= 28)) return false;
        int radius = Math.round(gap * 2.4f);
        int x = Math.round(centerX), y = Math.round(centerY);
        int left = x - radius, right = x + radius + 1, top = y - radius, bottom = y + radius + 1;
        if (left < 0 || right > width || top < 0 || bottom > height) return false;
        int pad = Math.max(2, Math.round(gap * .42f));
        if (hasEnclosedOpening(gray, width, height, minX - pad, minY - pad, maxX + pad, maxY + pad,
                centerX, centerY, gap)) return false;
        return !new PrintedInkComponents().scan(gray, width, left, top, right, bottom, 150,
                (x0, y0, x1, y1, count) -> !(x0 > left && y0 > top && x1 < right && y1 < bottom
                        && x0 <= minX + 1 && x1 > maxX - 1
                        && y0 <= minY + 1 && y1 > maxY - 1
                        && y1 - y0 >= gap * 1.8f && x1 - x0 >= gap * .85f && count >= 2 * area));
    }

    // Two half-note counters on opposite sides of one ledger can be
    // fragmented into a stemless whole and a falsely flagged neighbour.
    static boolean ledgerThird(byte[] gray, int width, int height, float cx, float cy, float gap) {
        if (gray == null || gray.length != (long) width * height || !(gap >= 12 && gap <= 36)
                || !(cx >= 1.4f * gap && cx + 1.4f * gap < width && cy >= 3.5f * gap && cy + 1.5f * gap < height))
            return false;
        int x = Math.round(cx), y = Math.round(cy);
        int radius = (int) (.67f * gap), offset = Math.round(.52f * gap), depth = Math.round(.6f * gap);
        for (int center : new int[]{y - offset, y + offset})
            if (!slantedHalf(gray, width, height, x - radius, center - depth,
                    x + radius, center + depth, gap)) return false;
        int wing = Math.round(.93f * gap);
        boolean ledger = false;
        for (int row = y - Math.round(.2f * gap); row <= y + .2f * gap; row++) {
            int at = row * width + x, dx = -wing;
            while (dx <= wing && (gray[at + dx] & 255) < 170) dx++;
            if (dx > wing) ledger = true;
        }
        if (!ledger) return false;
        for (int col = x + Math.round(.45f * gap); col <= x + .92f * gap; col++) {
            int row = y - offset;
            while (row > y - 3 * gap && (gray[row * width + col] & 255) < 170) row--;
            if (row <= y - 3 * gap) return true;
        }
        return false;
    }

    static boolean slantedHalf(
            byte[] gray, int width, int height, int left, int top, int right, int bottom, float gap) {
        int w = right - left + 1, h = bottom - top + 1;
        if (gray == null || gray.length != (long) width * height
                || !Float.isFinite(gap) || gap < 6 || gap > 40
                || left < 0 || top < 0 || right >= width || bottom >= height
                || w < gap * .95f || w > gap * 1.4f || h < gap * .65f || h > gap * 1.35f)
            return false;
        return pocket(gray, width, left, top, w, h, gap, 170, true)
                && pocket(gray, width, left, top, w, h, gap, 205, true);
    }

    static boolean clippedHalf(
            byte[] gray, int width, int height, float centerX, float centerY, float gap) {
        return clippedHalf(gray, width, height, centerX, centerY, gap, false);
    }

    static boolean clippedHalf(byte[] gray, int width, int height, float centerX, float centerY,
            float gap, boolean lowerFragment) {
        // A lower-left fragment leaves most of the opening above and right of its mask.
        int x = Math.round(centerX + gap * (lowerFragment ? .34f : .22f));
        int y = Math.round(centerY - (lowerFragment ? gap * .20f : 0));
        int radius = Math.round(gap * .64f), depth = Math.round(gap * .64f);
        int left = x - radius, top = y - depth, w = radius * 2 + 1, h = depth * 2 + 1;
        return gray != null && gray.length == (long) width * height && gap >= 12 && gap <= 32
                && left >= 0 && top >= 0 && left + w <= width && top + h <= height
                && pocket(gray, width, left, top, w, h, gap, 170, true, true)
                && pocket(gray, width, left, top, w, h, gap, lowerFragment ? 140 : 205, true, true);
    }

    private static boolean pocket(
            byte[] gray, int stride, int left, int top, int w, int h, float gap, int threshold, boolean slantedHalf) {
        return pocket(gray, stride, left, top, w, h, gap, threshold, slantedHalf, false);
    }

    private static boolean pocket(
            byte[] gray, int stride, int left, int top, int w, int h, float gap, int threshold,
            boolean slantedHalf, boolean clipped) {
        boolean[] seen = new boolean[w * h];
        int[] queue = new int[w * h];
        double sx = 0, sy = 0, sxx = 0, syy = 0, sxy = 0;
        int total = 0, parts = 0;
        for (int seed = 0; seed < w * h; seed++) {
            if (seen[seed] || (gray[(top + seed / w) * stride + left + seed % w] & 255) < threshold)
                continue;
            int read = 0, end = 1;
            queue[0] = seed;
            seen[seed] = true;
            boolean edge = false;
            while (read < end) {
                int p = queue[read++], x = p % w, y = p / w;
                edge |= x == 0 || x == w - 1 || y == 0 || y == h - 1;
                for (int delta : new int[] {-1, 1, -w, w}) {
                    int n = p + delta;
                    if (n < 0
                            || n >= w * h
                            || Math.abs(n % w - x) + Math.abs(n / w - y) != 1
                            || seen[n]) continue;
                    if ((gray[(top + n / w) * stride + left + n % w] & 255) >= threshold) {
                        seen[n] = true;
                        queue[end++] = n;
                    }
                }
            }
            if (edge || end < Math.max(2, gap * gap * .025f)) continue;
            parts++;
            for (int i = 0; i < end; i++) {
                int x = queue[i] % w, y = queue[i] / w;
                total++;
                sx += x;
                sy += y;
                sxx += x * x;
                syy += y * y;
                sxy += x * y;
            }
        }
        if (parts < 1 || parts > 3 || total < gap * gap * .12f || total > gap * gap * .9f)
            return false;
        double mx = sx / total,
                my = sy / total,
                vx = sxx / total - mx * mx,
                vy = syy / total - my * my,
                cov = sxy / total - mx * my;
        if (clipped)
            return parts == 1 && total >= gap * gap * .13f && total <= gap * gap * .35f
                    && mx > w * .3 && mx < w * .65 && my > h * .32 && my < h * .65
                    && vx > 0 && vy >= vx * .45 && vy <= vx * 1.55
                    && cov <= -Math.sqrt(vx * vy) * .65;
        return mx > w * .25
                && mx < w * .75
                && my > h * .2
                && my < h * .8
                && vx > 0
                && (slantedHalf
                        ? vy >= vx * .32 && vy <= vx * 1.25 && cov <= -Math.sqrt(vx * vy) * .45
                        : vy >= vx * .7 && cov > Math.sqrt(vx * vy) * .12);
    }

    // In heavy ink the ledger can divide a slanted half head into two
    // unequal openings. Require a local maximum bounded on all four sides
    // in each diagonal quadrant, independently on the two rasters.
    static boolean dividedHalf(byte[] prepared, byte[] raw, int w, int h, float cx, float cy, float g) {
        if (prepared == null || raw == null || raw == prepared || prepared.length != (long)w*h
                || raw.length != prepared.length || !Float.isFinite(cx+cy+g)
                || !(g >= 10 && g <= 30 && cx > 2*g && cx+2*g < w && cy > 2*g && cy+2*g < h))
            return false;
        int x = Math.round(cx), y = Math.round(cy), reach = Math.round(.91f*g);
        for (int row = y-Math.round(g*.22f); row <= y+g*.22f; row++) {
            int start = row*w+x;
            int dx = -reach;
            while (dx <= reach && (prepared[start+dx]&255) < 135 && (raw[start+dx]&255) < 155) dx++;
            if (dx > reach && aperture(prepared,raw,w,x,row,g,1)
                    && aperture(prepared,raw,w,x,row,g,-1)) return true;
        }
        return false;
    }


    // Faded paper can leave the smaller opening below a fixed brightness
    // threshold. Require a continuous ledger and relative contrast in both
    // enclosed diagonal openings on each independent plane.
    static boolean shadedLedgerHalf(byte[] gray, byte[] raw, int w, int h, float cx, float cy, float g) {
        return shadedLedgerHalf(gray, raw, w, h, cx, cy, g, false);
    }

    static boolean dimLedgerHalf(byte[] gray, byte[] raw, int w, int h, float cx, float cy, float g) {
        return shadedLedgerHalf(gray, raw, w, h, cx, cy, g, true);
    }

    private static boolean shadedLedgerHalf(byte[] gray, byte[] raw, int w, int h,
            float cx, float cy, float g, boolean dim) {
        if (gray == null || raw == null || gray == raw || gray.length != (long) w * h
                || raw.length != gray.length || !(g >= 10 && g <= 25 && cx >= 2*g && cx + 2*g < w
                && cy > 2*g && cy + 2*g < h)) return false;
        int x = Math.round(cx), y = Math.round(cy);
        if (!aperture(gray, raw, w, x, y, g, 1, true, dim)
                || !aperture(gray, raw, w, x, y, g, -1, true, dim))
            return false;
        int reach = Math.round(.86f * g);
        for (int dy = -1; dy <= 1; dy++) {
            for (int tilt = -2; tilt <= 2; tilt++) {
                int dx = -reach;
                for (; dx <= reach; dx++) {
                    int at = (y + dy + Math.round(.1f * tilt * dx)) * w + x + dx;
                    if ((gray[at] & 255) > 140 || (raw[at] & 255) > 146) break;
                }
                if (dx > reach) return true;
            }
        }
        return false;
    }

    private static boolean aperture(byte[] gray, byte[] raw, int w, int x, int y, float g, int side) {
        return aperture(gray, raw, w, x, y, g, side, false, false);
    }

    private static boolean aperture(byte[] gray, byte[] raw, int w, int x, int y, float g, int side,
            boolean shaded, boolean dim) {
        int preparedFloor = dim ? (side > 0 ? 130 : 72) : 110;
        int rawFloor = dim ? (side > 0 ? 110 : 85) : 58;
        int radius = Math.round((shaded ? .38f : .36f) * g);
        for (int dy = Math.round(.16f*g); dy <= .48f*g; dy++)
            for (int dx = Math.round(.14f*g); dx <= .54f*g; dx++) {
                int at = (y-side*dy)*w + x + side*dx;
                if (shaded ? (gray[at]&255) < preparedFloor || (raw[at]&255) < rawFloor
                        : (gray[at]&255) < 48 || (raw[at]&255) < 85
                        || Math.max(gray[at]&255,raw[at]&255) < (side > 0 ? 154 : 88)) continue;
                int count = 0;
                for (int i = 0; i < 4; i++) {
                    int step = i == 0 ? -1 : i == 1 ? 1 : i == 2 ? -w : w;
                    for (int j = 1; j <= radius; j++) {
                        int near = at + step*j;
                        if ((gray[near]&255) + (shaded ? 45 : 36) <= (gray[at]&255)
                                && (raw[near]&255) + (shaded ? 20 : 29) <= (raw[at]&255)) {
                            count++;
                            break;
                        }
                    }
                }
                if (count == 4) return true;
            }
        return false;
    }
}
