// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** A detached G-clef tail and split sharp crossbars can survive in different mask pieces. */
final class PairedSharpHeader {
    private PairedSharpHeader() {}

    // Staff spaces from the top line in printed treble order.
    private static final float[] STEPS = {0, 1.5f, -.5f, 1, 2.5f, .5f, 2};

    record Run(int start, int end, int fifths) {}

    // An isolated sharp ahead of stacked meter digits. Verify long spines,
    // separate feet, two wide bars and an empty interval before the meter.
    static int ensembleSingle(byte[] gray, int w, int h, int start, float top, float gap, float offset) {
        if (gray == null || gray.length != (long)w*h || !(gap >= 10 && gap <= 32)
                || start < 6*gap || start > w-2*gap || top < 2*gap || top+5*gap >= h) return -1;
        int cut = start - Math.round(.5f*gap);
        boolean meter = precedingMeter(gray, w, h, cut, top, gap);
        // A sloped staff may put the page-wide top line through the meter.
        // Recover only its local phase, retaining the measured staff spacing.
        if (!meter && offset > 0) {
            float[] rules = PrintedDirectionStaff.printedRules(gray, w, h, start, top + 4 * gap, gap);
            if (rules == null)
                rules = PrintedDirectionStaff.printedRules(gray, w, h, start + 3 * gap, top + 4 * gap, gap);
            if (rules == null || Math.abs(rules[1] - gap) > gap * .05f) return -1;
            int localTop = Math.round(rules[0] - 4 * rules[1]);
            if (Math.abs(localTop - top) > gap * .8f || localTop < 2 * gap || localTop + 5 * gap >= h)
                return -1;
            top = localTop;
            meter = precedingMeter(gray, w, h, cut, top, gap);
        }
        if (!meter) return -1;
        int wing = Math.round(.29f*gap);
        for (int x = start-Math.round(3.9f*gap); x <= start-2.6f*gap; x++) {
            for (int dy=-2; dy<=2; dy++) {
                int cy = Math.round(top+offset*gap+dy*.25f*gap);
                int spines = 0, ends = 0, upper = 0, lower = 0;
                for (int j=-Math.round(1.2f*gap); j<=1.2f*gap; j++) {
                    int pos = (cy+j)*w+x;
                    if ((gray[pos-wing]&255)>=155 || (gray[pos+wing]&255)>=155) continue;
                    spines++;
                    if (Math.abs(j) >= .9f*gap && (gray[pos]&255)>170) ends++;
                    if (Math.abs(j) < .22f*gap || Math.abs(j) > .75f*gap) continue;
                    int dx = Math.round(.49f*gap), margin = Math.round(.83f*gap);
                    if ((gray[pos-dx]&255)<155 && (gray[pos+dx]&255)<155
                            && (gray[pos-margin]&255)>165 && (gray[pos+margin]&255)>165) {
                        if (j<0) upper++; else lower++;
                    }
                }
                if (spines < 2.0f*gap || ends < .22f*gap || upper < .12f*gap || lower < .12f*gap) continue;
                int blank = 0;
                for (int i = x+Math.round(.85f*gap); i <= start-1.65f*gap; i++) {
                    int ink = 0;
                    for (int y=cy-Math.round(gap); y<=cy+2.3f*gap; y++)
                        if ((gray[y*w+i]&255)<155) ink++;
                    if (ink < 1.3f*gap) blank++;
                }
                if (blank >= .6f*gap && blank >= start-x-2.68f*gap) return x;
            }
        }
        return -1;
    }

    private static boolean precedingMeter(byte[] gray, int w, int h, int cut, float top, float gap) {
        for (int row = Math.round(top - .15f * gap); row <= top + .15f * gap; row++)
            if (OmrMeasurePostProcessor.stackedBowls(gray, w, h, cut, row, gap)) return true;
        return false;
    }

    // A third sharp lies above the top rule in treble and its crossbars
    // can be split by that rule. Compare an evenly spaced F-C-G sequence.
    static int ensembleThird(byte[] labels, byte[] ink, int w, int h, int start, float top, float gap, boolean upper) {
        if (labels == null || ink == null || ink.length != (long)w*h || labels.length != ink.length
                || !(gap >= 10 && gap <= 32) || top < 2*gap || top+5*gap >= h
                || start < 12*gap || start >= w) return -1;
        int best = 0, center = -1;
        for (int x = start - Math.round(4.2f*gap); x < start - 2.5f*gap; x++) {
            // A first sharp in a shorter signature has another sign a space to its right.
            // The end of the signature instead has white space before the meter.
            int clear = 0;
            for (int col=x+Math.round(.72f*gap); col <= x+1.30f*gap; col++) {
                int count = 0;
                for (int row = Math.round(top); row < top+3*gap; row++)
                    if ((ink[row*w+col]&255)<165) count++;
                if (count < gap*.82f) clear++;
            }
            if (clear < gap*.29f) continue;
            for (int row = -1; row <= 5; row++) {
                float y = top + row*.25f*gap;
                int third = crossbars(labels, ink, w, x, y-.5f*gap, gap);
                if (third < 55) continue;
                for (int dx = Math.round(1.1f*gap); dx <= 1.65f*gap; dx++) {
                    int second = crossbars(labels, ink, w, x-dx, y+1.5f*gap, gap);
                    int first = crossbars(labels, ink, w, x-2*dx, y, gap);
                    if (first < 50 || second < 50 || first+second+third <= best) continue;
                    if (upper) {
                        int clef = 0;
                        for (int i=x-2*dx-Math.round(4*gap); i<x-2*dx-1.65f*gap; i++)
                            for (int j=Math.round(top-gap); j<top+4.8f*gap; j++)
                                if (labels[j*w+i] == OmrMeasurePostProcessor.CLEF_OR_KEY) clef++;
                        if (clef < 3.2f*gap*gap) continue;
                    }
                    best = first + second + third;
                    center = x;
                }
            }
        }
        return center;
    }

    static Run read(byte[] labels, byte[] gray, int width, int height, float top, float gap) {
        if (gray == null || labels == null || gray.length != (long) width * height
                || labels.length != gray.length || !(gap >= 8 && gap <= 36)
                || !(top >= 2 * gap && top + 6 * gap < height)) return null;
        int best = 0;
        Run result = null;
        int stride = Math.max(1, Math.round(.12f * gap));
        for (int x = Math.round(4 * gap); x < Math.min(width * .22f, width - 9 * gap); x += stride) {
            int first = crossbars(labels, gray, width, x, top, gap);
            if (first < 50 || !treble(labels, gray, width, x, top, gap)) continue;
            for (int scale = 16; scale <= 24; scale++) {
                float spacing = gap * scale / 20;
                int count = 1, sum = first, weak = 0;
                for (; count < STEPS.length; count++) {
                    int quality = crossbars(labels, gray, width, x + spacing * count,
                            top + STEPS[count] * gap, gap);
                    if (quality == 0 || quality < 50 && ++weak > 1) break;
                    sum += quality;
                }
                if (count >= 4 && sum > best) {
                    best = sum;
                    result = new Run(Math.round(x - gap * .55f),
                            Math.round(x + spacing * (count - 1) + gap * .55f), count);
                }
            }
        }
        return result;
    }

    private static int crossbars(byte[] labels, byte[] gray, int width, float x, float y, float gap) {
        int a = band(labels, gray, width, x, y - .36f * gap, gap);
        if (a == 0) return 0;
        int b = band(labels, gray, width, x, y + .36f * gap, gap);
        return b == 0 ? 0 : (a + b) / 2;
    }

    private static int band(byte[] labels, byte[] gray, int width, float x, float y, float gap) {
        int left = Math.round(x - .35f * gap), right = Math.round(x + .35f * gap);
        int max = 0;
        for (int j = -2; j <= 2; j++) {
            int offset = Math.round(y + j * gap * .09f) * width;
            int ink = 0, mask = 0;
            for (int i = offset + left; i <= offset + right; i++) {
                if ((gray[i] & 255) < 162) ink++;
                if (labels[i] == OmrMeasurePostProcessor.CLEF_OR_KEY) mask++;
            }
            int n = right - left + 1;
            if (ink * 3 >= n && mask * 6 >= n) max = Math.max(max, 50 * (ink + mask) / n);
        }
        return max;
    }

    private static boolean treble(byte[] labels, byte[] gray, int width, float x, float top, float gap) {
        // Require the ascending loop, the lower curl and the descending bulb in one column.
        for (float shift = 1.7f; shift <= 2.5f; shift += .2f) {
            float center = x - shift * gap;
            if (band(labels, gray, width, center + .43f * gap, top - .6f * gap, gap) > 0
                    && band(labels, gray, width, center - .55f * gap, top + 1.65f * gap, gap) > 0
                    && band(labels, gray, width, center + .2f * gap, top + 2.3f * gap, gap) > 0
                    && band(labels, gray, width, center - .5f * gap, top + 4.95f * gap, gap) > 0)
                return true;
        }
        return false;
    }

    // The same two signs must appear in both clefs, with bass a space lower.
    static Run pair(byte[] labels, byte[] gray, int width, int height, float top, float gap,
            float lower, float bassGap) {
        if (gray == null || labels == null || gray.length != (long) width * height
                || labels.length != gray.length || !(gap >= 8 && gap <= 36)
                || !(top >= 2 * gap && lower > top + 7 * gap && lower + 6 * gap < height)
                || !(bassGap >= .88f * gap && bassGap <= 1.12f * gap)) return null;
        int stride = Math.max(1, Math.round(.1f * gap));
        for (int x = Math.round(4 * gap); x < Math.min(width * .22f, width - 7 * gap); x += stride) {
            int first = crossbars(labels, gray, width, x, top, gap);
            if (first < 56) continue;
            int bass = crossbars(labels, gray, width, x, lower + bassGap, bassGap);
            if (bass < 56) continue;
            boolean aligned = treble(labels, gray, width, x, top, gap);
            // A small top-line shift can clip the G-clef loop or tail. Allow the
            // whole clef to move together only with four strong sharp readings.
            // Keep all key centers and the longer-key veto on the original frame.
            if (!aligned && (first < 75 || bass < 75
                    || !treble(labels, gray, width, x, top - .1f * gap, gap)
                    && !treble(labels, gray, width, x, top + .1f * gap, gap))) continue;
            for (int s = 17; s <= 23; s++) {
                float dx = s * gap / 20;
                int minimum = aligned ? 55 : 75;
                if (crossbars(labels, gray, width, x + dx, top + 1.5f * gap, gap) < minimum
                        || crossbars(labels, gray, width, x + dx, lower + 2.5f * bassGap, bassGap) < minimum)
                    continue;
                // A third sharp can be split across the staff rule. Veto even one
                // readable suffix in either row over the plausible spacing range.
                boolean longer = false;
                for (float step = 1.45f; step <= 2.65f; step += .15f) {
                    float next = x + step * gap;
                    if (crossbars(labels, gray, width, next, top - .5f * gap, gap) != 0
                            || crossbars(labels, gray, width, next, lower + .5f * bassGap, bassGap) != 0) {
                        longer = true;
                        break;
                    }
                }
                if (longer) continue;
                return new Run(Math.round(x - .55f * gap), Math.round(x + dx + .55f * gap), 2);
            }
        }
        return null;
    }
    /** Faded stems can leave only the crossbars of a sharp and its cancellation.
     * Require their full order in both clefs at both positions. */
    static Run cancelledOpening(byte[] labels, byte[] gray, int w, int h, int edge, int change,
            float upper, float highGap, float lower, float lowGap) {
        if (gray == null || gray.length != (long) w*h || labels == null || labels.length != gray.length
                || !(highGap >= 11 && highGap <= 32 && lowGap >= 11 && lowGap <= 32)
                || Math.abs(highGap - lowGap) > .12f*highGap || !(lower > upper + highGap*5)
                || edge < 5*highGap || change < edge + 6*highGap || change + 10*highGap >= w)
            return null;
        Run opening = pairedOrder(labels, gray, w, h, edge, upper, highGap, lower, lowGap, false);
        if (opening == null) return null;
        Run cancellation = pairedOrder(labels, gray, w, h, change, upper, highGap, lower, lowGap, true);
        return cancellation != null && cancellation.fifths == opening.fifths ? opening : null;
    }

    private static Run pairedOrder(byte[] labels, byte[] gray, int w, int h, int edge,
            float upper, float highGap, float lower, float lowGap, boolean inline) {
        float[] a = PrintedDirectionStaff.printedRules(gray, w, h, edge, upper + 4*highGap, highGap);
        float[] b = PrintedDirectionStaff.printedRules(gray, w, h, edge, lower + 4*lowGap, lowGap);
        if (a == null || b == null || a[0] < 6*a[1] || b[0] + 2*b[1] >= h
                || Math.abs(a[1]-b[1]) > .1f*a[1]) return null;
        float gap = (a[1]+b[1])*.5f;
        int start = Math.max(Math.round(2*gap), Math.round(edge + (inline ? .25f : -6)*gap));
        int stop = Math.min(Math.round(w - 10*gap), Math.round(edge + (inline ? 1.6f : .4f)*gap));
        Run best = null;
        int quality = 0;
        for (int x=start; x<=stop; x++) {
            if (crossbars(labels, gray, w, x, a[0]-4*a[1], a[1]) == 0
                    && crossbars(labels, gray, w, x, b[0]-3*b[1], b[1]) == 0) continue;
            // Cancellation naturals are narrower than the original sharps.
            for (int scale=14; scale<=(inline ? 19 : 22); scale++) {
                float stride = scale * gap / 20;
                int n = 0, sum = 0;
                for (; n<STEPS.length; n++) {
                    int axis = Math.round(x + n*stride);
                    int u = fragmentedBars(gray, w, axis, a[0]+(STEPS[n]-4)*a[1], a[1]);
                    int v = fragmentedBars(gray, w, axis, b[0]+(STEPS[n]-3)*b[1], b[1]);
                    if (Math.min(u, v) < (inline ? .2f : .32f)*gap || u+v < (inline ? .53f : .82f)*gap) break;
                    sum += u+v;
                }
                if (n < 3 || sum <= quality) continue;
                int end = Math.round(x+(n-1)*stride+.5f*gap);
                if (!inline && (end < edge-3*gap || end > edge+3*gap)) continue;
                best = new Run(Math.round(x-.5f*gap), end, n);
                quality = sum;
            }
        }
        return best;
    }

    private static int fragmentedBars(byte[] gray, int width, int x, float y, float gap) {
        int half = Math.round(.36f*gap), outside = Math.round(.68f*gap);
        int upper = 0, lower = 0;
        for (int j = Math.round(y-.62f*gap); j <= y+.62f*gap; j++) {
            if (Math.abs(j-y) < gap*.16f) continue;
            int row = j*width+x;
            if ((gray[row-outside]&255) < 155 && (gray[row+outside]&255) < 155) continue;
            int count = 0;
            for (int k=-half; k<=half; k++) if ((gray[row+k]&255) < 145) count++;
            if (j < y) upper = Math.max(upper, count);
            else lower = Math.max(lower, count);
        }
        return Math.min(upper, lower);
    }

}
