// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Conservative preservation of an admitted filled head on a separately observed faded upshaft.
 * This certificate creates no head, erases no raster, and confers no rest/staff ownership.
 */
final class FadedUpStemNoteSupport {
    static final class Budget {
        private int remaining;

        Budget(int samples) {
            remaining = Math.max(0, samples);
        }

        private boolean debit(long n) {
            if (n < 0 || n > remaining) return false;
            remaining -= (int) n;
            return true;
        }
    }

    private FadedUpStemNoteSupport() {}

    static boolean proves(
            byte[] labels,
            byte[] gray,
            int w,
            int h,
            int l,
            int t,
            int r,
            int b,
            float gap,
            Budget budget) {
        return proves(labels, gray, w, h, l, t, r, b, gap, budget, -1, false);
    }

    static boolean provesDownStemEndingInBeam(byte[] labels, byte[] gray, int w, int h,
            int l, int t, int r, int b, float gap, Budget budget) {
        return proves(labels, gray, w, h, l, t, r, b, gap, budget, 1, false);
    }

    static boolean provesFadedDownStemBeamJoin(byte[] labels, byte[] gray, int w, int h,
            int l, int t, int r, int b, float gap, Budget budget) {
        return proves(labels, gray, w, h, l, t, r, b, gap, budget, 1, true);
    }

    private static boolean proves(byte[] labels, byte[] gray, int w, int h,
            int l, int t, int r, int b, float gap, Budget budget, int direction, boolean fadedJoin) {
        if (labels == null
                || gray == null
                || budget == null
                || w <= 0
                || h <= 0
                || labels.length != (long) w * h
                || gray.length != labels.length
                || !Float.isFinite(gap)
                || gap < 6
                || gap > 64
                || l < 0
                || t < 0
                || r >= w
                || b >= h
                || l > r
                || t > b) return false;
        int ww = r - l + 1, hh = b - t + 1;
        if (ww < gap * .55f || ww > gap * 1.6f || hh < gap * .4f || hh > gap * 1.2f) return false;
        int reach = Math.round(gap * 4), radius = Math.max(1, Math.round(gap * .30f));
        int edge = direction < 0 ? r : l;
        int first = edge - radius, last = edge + radius, paperStep = Math.max(3, Math.round(gap * .4f));
        if (first - paperStep - 2 < 0 || last + paperStep + 2 >= w || (direction < 0 ? t - reach < 0 : b + reach >= h)) return false;
        long columns = (long) last - first + 1;
        // Prepay every possible label/gray lookup, including roots and six exterior samples.
        long charge =
                (long) ww * hh * 2
                        + columns * ((long) hh * (2 * radius + 3) + (long) (reach + hh + 1) * 12
                                + (direction > 0 ? (long) (reach - (int) (gap * 2.5f) + 2) * 2 * paperStep : 0));
        if (charge > (direction < 0 ? 32768 : 65536) || !budget.debit(charge)) return false;
        int semantic = 0, supported = 0;
        int[] quadrants = new int[4];
        int[] rootFrom = new int[hh];
        java.util.Arrays.fill(rootFrom, -1);
        int mx = (l + r) / 2, my = (t + b) / 2;
        for (int y = t; y <= b; y++)
            for (int x = l; x <= r; x++)
                if (labels[y * w + x] == 2) {
                    semantic++;
                    if ((gray[y * w + x] & 255) < 205) {
                        supported++;
                        quadrants[(y > my ? 2 : 0) + (x > mx ? 1 : 0)]++;
                        if (direction < 0 || rootFrom[y - t] < 0) rootFrom[y - t] = x;
                    }
                }
        if (semantic < Math.max(8, Math.round(gap * gap * .11f)) || supported * 2 < semantic)
            return false;
        for (int q : quadrants) if (q < 2) return false;
        int minimumSegment = Math.max(3, Math.round(gap * .35f));
        int maximumGap = Math.max(1, Math.round(gap * .35f));
        for (int x = first; x <= last; x++) {
            int root = -1;
            for (int y = t; y <= b; y++) {
                int from = rootFrom[y - t];
                if (from < 0 || Math.abs(x - from) > radius * 2 + 2) continue;
                boolean connected = true;
                for (int xx = Math.min(from, x); xx <= Math.max(from, x); xx++)
                    if ((gray[y * w + xx] & 255) >= 225) {
                        connected = false;
                        break;
                    }
                if (connected && (direction < 0 || root < 0)) root = y;
            }
            if (root < 0) continue;
            int blanks = 0,
                    segment = 0,
                    segments = 0,
                    semanticRows = 0,
                    supportRows = 0,
                    lastInk = root;
            int darkBeamRows = 0;
            for (int distance = 0; distance <= reach; distance++) {
                int y = root + distance * direction;
                int leftPaper =
                        median(
                                gray[y * w + x - paperStep - 1] & 255,
                                gray[y * w + x - paperStep] & 255,
                                gray[y * w + x - paperStep + 1] & 255);
                int rightPaper =
                        median(
                                gray[y * w + x + paperStep - 1] & 255,
                                gray[y * w + x + paperStep] & 255,
                                gray[y * w + x + paperStep + 1] & 255);
                int paper = Math.max(leftPaper, rightPaper);
                boolean ink = false, model = false;
                for (int xx = x - 1; xx <= x + 1; xx++) {
                    int value = gray[y * w + xx] & 255;
                    boolean stem = labels[y * w + xx] == 1;
                    model |= stem;
                    if (paper >= 210
                            && ((value < 205 && paper - value >= 24)
                                    || (stem && paper - value >= 12))) ink = true;
                }
                boolean beamRow = direction > 0 && distance >= gap * 2.5f
                        && wideDarkInk(gray, w, x, y, paperStep);
                if (ink) {
                    supportRows++;
                    if (model) semanticRows++;
                    lastInk = y;
                    segment++;
                    blanks = 0;
                } else {
                    segments += segment / minimumSegment;
                    segment = 0;
                    if (++blanks > maximumGap
                            && !(fadedJoin && distance >= gap * 2.5f && supportRows >= gap * 1.8f
                                    && semanticRows >= gap * 1.2f
                                    && (blanks <= maximumGap + Math.max(2, Math.round(gap * .14f))
                                            || beamRow))) break;
                }
                int complete = segments + segment / minimumSegment;
                darkBeamRows = beamRow ? darkBeamRows + 1 : 0;
                if (Math.abs(root - lastInk) >= gap * 2.5f
                        && complete >= 3
                        && supportRows >= gap * 1.8f
                        && semanticRows >= Math.max(6, Math.round(gap * .72f))
                        && (direction < 0 || darkBeamRows >= (fadedJoin ? 5 : 3))) return true;
            }
        }
        return false;
    }

    /** A narrow downshaft crossing a printed rule independently owns its admitted head. */
    static boolean provesShortDownStemThroughStaff(byte[] labels, byte[] prepared, byte[] raw,
            int width, int height, int left, int top, int right, int bottom, float centerY, float gap) {
        if (labels == null || prepared == null || raw == null || prepared == raw
                || width <= 0 || height <= 0 || labels.length != (long) width * height
                || prepared.length != labels.length || raw.length != labels.length
                || !Float.isFinite(centerY) || !Float.isFinite(gap) || gap < 9 || gap > 50)
            return false;
        int headWidth = right - left + 1, headHeight = bottom - top + 1;
        int root = Math.round(centerY), end = Math.min(height - 1, root + Math.round(2.4f * gap));
        int flank = Math.max(3, Math.round(.28f * gap)), inner = Math.max(1, Math.round(.20f * gap));
        int from = Math.max(2 * flank, left - inner), to = Math.min(width - 1 - 2 * flank, left + inner);
        if (top < 0 || right >= width || bottom >= height || root < top || root > bottom
                || headWidth < .68f * gap || headWidth > 1.48f * gap
                || headHeight < .47f * gap || headHeight > 1.04f * gap) return false;
        for (int x = from; x <= to; x++) {
            boolean attached = false;
            int blanks = 0, narrowBefore = 0, narrowAfter = 0, last = root;
            boolean staffCrossing = false;
            for (int y = root; y <= end; y++) {
                int at = y * width + x;
                if ((prepared[at] & 255) >= 185 || (raw[at] & 255) >= 185) {
                    if (++blanks > 1) break;
                    continue;
                }
                blanks = 0;
                last = y;
                if (y <= bottom) {
                    for (int d = 0; d <= flank; d++)
                        if (x + d <= right && labels[at + d] == OmrMeasurePostProcessor.NOTEHEAD
                                && (prepared[at + d] & 255) < 198 && (raw[at + d] & 255) < 198) {
                            attached = true;
                            break;
                        }
                    continue;
                }
                if ((labels[at - 2 * flank] == OmrMeasurePostProcessor.STAFF
                        || labels[at + 2 * flank] == OmrMeasurePostProcessor.STAFF)
                        && (prepared[at - flank] & 255) <= 175 && (prepared[at + flank] & 255) <= 175
                        && (raw[at - flank] & 255) <= 175 && (raw[at + flank] & 255) <= 175) {
                    if (narrowBefore >= Math.round(.42f * gap)) staffCrossing = true;
                    continue;
                }
                boolean semanticStem = labels[at - 1] == OmrMeasurePostProcessor.STEM_OR_REST
                        || labels[at] == OmrMeasurePostProcessor.STEM_OR_REST
                        || labels[at + 1] == OmrMeasurePostProcessor.STEM_OR_REST;
                if (!semanticStem || (prepared[at - flank] & 255) < 192
                        || (prepared[at + flank] & 255) < 192 || (raw[at - flank] & 255) < 192
                        || (raw[at + flank] & 255) < 192) continue;
                if (staffCrossing) narrowAfter++;
                else narrowBefore++;
            }
            if (attached && staffCrossing && last - root >= Math.round(1.92f * gap)
                    && narrowAfter >= Math.round(.46f * gap)
                    && narrowBefore + narrowAfter >= Math.round(1.06f * gap)) return true;
        }
        return false;
    }

    /** Protect a compact black head whose inclined downshaft ends in a bilateral beam. */
    static boolean provesDiagonalDownshaftToRail(byte[] prepared, byte[] raw, int width, int height,
            int left, int top, int right, int bottom, float gap) {
        if (prepared == null || raw == null || raw == prepared || !Float.isFinite(gap)
                || gap < 9 || gap > 24 || prepared.length != (long) width * height
                || raw.length != prepared.length) return false;
        int headWidth = right - left + 1, headHeight = bottom - top + 1;
        int attach = Math.round(.20f * gap), reach = Math.round(2.35f * gap);
        int shaftFlank = Math.max(3, Math.round(.30f * gap));
        int beamFlank = Math.round(.95f * gap), outer = beamFlank + reach / 3 + 1;
        if (left < outer || right + outer >= width || top < 0 || bottom + reach >= height
                || headWidth < gap * .65f || headWidth > gap * 1.25f
                || headHeight < gap * .65f || headHeight > gap * 1.05f) return false;
        int middleY = (top + bottom) / 2, center = (left + right) / 2;
        if (!wideDarkInk(prepared, width, center, middleY, attach)
                || !wideDarkInk(raw, width, center, middleY, attach)) return false;
        for (int root = left + attach; root <= right - attach; root++) {
            for (int drift = -3; drift <= 3; drift++) {
                if (drift > -2 && drift < 2) continue;
                int narrowRows = 0, beamRows = 0, blanks = 0;
                for (int dy = -attach; dy <= reach; dy++) {
                    int x = root + Math.round(dy * drift * .10f), y = bottom + dy;
                    int at = y * width + x;
                    if (!sharedDarkNear(prepared, raw, at)) {
                        if (++blanks > 1) break;
                        continue;
                    }
                    blanks = 0;
                    if (dy < 1) continue;
                    if ((raw[at - shaftFlank] & 255) >= 185 && (raw[at + shaftFlank] & 255) >= 185
                            && (prepared[at - shaftFlank] & 255) >= 185
                            && (prepared[at + shaftFlank] & 255) >= 185) narrowRows++;
                    boolean beam = dy >= gap * .95f && narrowRows >= Math.round(gap * .84f)
                            && wideDarkInk(prepared, width, x, y, beamFlank)
                            && wideDarkInk(raw, width, x, y, beamFlank);
                    beamRows = beam ? beamRows + 1 : 0;
                    if (beamRows >= Math.round(gap * .40f)) return true;
                }
            }
        }
        return false;
    }

    private static boolean sharedDarkNear(byte[] prepared, byte[] raw, int at) {
        for (int offset = -1; offset <= 1; offset++)
            if ((prepared[at + offset] & 255) < 175 && (raw[at + offset] & 255) < 175) return true;
        return false;
    }

    private static boolean wideDarkInk(byte[] gray, int width, int x, int y, int reach) {
        int left = 0, right = 0;
        for (int dx = 1; dx <= reach; dx++) {
            if ((gray[y * width + x - dx] & 255) < 175) left++;
            if ((gray[y * width + x + dx] & 255) < 175) right++;
        }
        return left * 4 >= reach * 3 && right * 4 >= reach * 3;
    }

    private static int median(int a, int b, int c) {
        return a + b + c - Math.min(a, Math.min(b, c)) - Math.max(a, Math.max(b, c));
    }
}
