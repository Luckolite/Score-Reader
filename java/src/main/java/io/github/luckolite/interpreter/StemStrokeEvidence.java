// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Checks attached stems and their strokes against nearby staff rules. */
final class StemStrokeEvidence {
    private StemStrokeEvidence() {}

    static boolean rawColumnInk(byte[] gray, int width, int x, int y) {
        return (gray[(y - 1) * width + x] & 255) < 170
                || (gray[y * width + x] & 255) < 170
                || (gray[(y + 1) * width + x] & 255) < 170;
    }

    /** A ruled frame and six level thick cores prove a horizontal blurred rule. */
    static boolean levelStrokeAcrossStem(
            byte[] gray, int width, int height, int stemX, float center, float gap, int threshold) {
        return levelStrokeAcrossStem(gray, width, height, stemX, center, gap, threshold, 0);
    }

    static boolean levelStrokeAcrossStem(
            byte[] gray,
            int width,
            int height,
            int stemX,
            float center,
            float gap,
            int threshold,
            float slope) {
        float minimum = Float.POSITIVE_INFINITY, maximum = Float.NEGATIVE_INFINITY;
        for (int side : new int[] {-1, 1})
            for (float fraction : new float[] {.4f, .65f, .9f}) {
                int x = stemX + side * Math.round(gap * fraction);
                if (x < 1 || x >= width - 1) return false;
                float localCenter = center + slope * (x - stemX);
                int first = Math.max(1, Math.round(localCenter - gap * .5f)),
                        last = Math.min(height - 2, Math.round(localCenter + gap * .5f));
                int start = -1;
                float best = Float.NaN, distance = Float.POSITIVE_INFINITY;
                for (int y = first; y <= last + 1; y++) {
                    boolean ink = y <= last && (gray[y * width + x] & 255) < threshold;
                    if (ink && start < 0) start = y;
                    if (!ink && start >= 0) {
                        int length = y - start;
                        float middle = (start + y - 1) * .5f;
                        if (start > first
                                && y <= last
                                && length >= Math.max(3, Math.round(gap * .18f))
                                && length <= gap * .85f
                                && Math.abs(middle - localCenter) < distance) {
                            best = middle - slope * (x - stemX);
                            distance = Math.abs(middle - localCenter);
                        }
                        start = -1;
                    }
                }
                if (!Float.isFinite(best)) return false;
                minimum = Math.min(minimum, best);
                maximum = Math.max(maximum, best);
            }
        return maximum - minimum <= Math.max(1, gap * .1f);
    }

    /** A finite dark patch in a thin continuous staff rule is not a tremolo wing. */
    static boolean thinStaffRuleThroughStroke(
            byte[] gray, int width, int height, int x, float center, float gap, int threshold) {
        int side = Math.max(2, Math.round(gap * .38f)), y = Math.round(center);
        if (thickStrokeInk(gray, width, height, x - side, y, gap, threshold)
                && thickStrokeInk(gray, width, height, x + side, y, gap, threshold)) return false;
        int near = Math.round(gap * 2),
                far = Math.round(gap * 4),
                level = Math.min(220, threshold + 20);
        for (int direction : new int[] {-1, 1}) {
            int hits = 0, total = 0;
            for (int d = near; d <= far; d++) {
                int xx = x + direction * d;
                if (xx < 0 || xx >= width) return false;
                total++;
                boolean ink = false;
                for (int yy = Math.max(0, y - 1); yy <= Math.min(height - 1, y + 1); yy++)
                    if ((gray[yy * width + xx] & 255) < level) ink = true;
                if (ink) hits++;
            }
            if (total == 0 || hits < total * .85f) return false;
        }
        return true;
    }

    /** A narrow rule must continue past the local wings, with no added diagonal ink. */
    static boolean narrowContinuousRule(
            byte[] gray, int width, int height, int shaft, int row, float gap) {
        if (!FlagRootStaffRule.matches(gray, width, height, row, shaft, gap, 145)) return false;
        int inner = Math.round(gap * .38f), outer = Math.round(gap * 1.1f);
        int radius = Math.round(gap * .33f), thickness = Math.max(2, Math.round(gap * .23f));
        if (shaft - outer < 0 || shaft + outer >= width || row - radius < 0 || row + radius >= height)
            return false;
        for (int direction : new int[] {-1, 1}) {
            for (int offset = inner; offset <= outer; offset++) {
                int x = shaft + direction * offset, dark = 0;
                for (int y = row - radius; y <= row + radius; y++)
                    if ((gray[y * width + x] & 255) < 145) dark++;
                if (dark == 0 || dark > thickness) return false;
            }
        }
        return true;
    }

    static boolean boundedStrokeWing(
            byte[] gray, int width, int height, int stemX, float center, float gap, int side) {
        return strokeWingKey(gray, width, height, stemX, center, gap, side) >= 0;
    }

    static int strokeWingKey(
            byte[] gray, int width, int height, int stemX, float center, float gap, int side) {
        return strokeWingKey(gray, width, height, stemX, center, gap, side, 170);
    }

    static int strokeWingKey(
            byte[] gray,
            int width,
            int height,
            int stemX,
            float center,
            float gap,
            int side,
            int threshold) {
        int inner = Math.max(2, Math.round(gap * .32f)), outer = Math.round(gap * 1.5f);
        int top = Math.max(0, Math.round(center - gap)),
                bottom = Math.min(height - 1, Math.round(center + gap));
        int w = outer - inner + 1, h = bottom - top + 1;
        if (w < 2 || h < 2) return -1;
        boolean[] seen = new boolean[w * h];
        int[] queue = new int[w * h];
        int size = 0, take = 0;
        int seedX = Math.max(inner, Math.round(gap * .5f)) - inner;
        for (int y = Math.max(top, Math.round(center) - 2);
                y <= Math.min(bottom, Math.round(center) + 2);
                y++) {
            int at = (y - top) * w + seedX;
            if (thickStrokeInk(
                    gray, width, height, stemX + side * (inner + seedX), y, gap, threshold)) {
                seen[at] = true;
                queue[size++] = at;
            }
        }
        if (size == 0) return -1;
        int key = Integer.MAX_VALUE;
        while (take < size) {
            int at = queue[take++], x = at % w, y = at / w;
            if (x == w - 1 || y == 0 || y == h - 1) return -1;
            key = Math.min(key, (top + y) * width + stemX + side * (inner + x));
            for (int dy = -1; dy <= 1; dy++)
                for (int dx = -1; dx <= 1; dx++) {
                    int nx = x + dx, ny = y + dy;
                    if (nx < 0 || nx >= w || ny < 0 || ny >= h) continue;
                    int next = ny * w + nx;
                    if (!seen[next]
                            && thickStrokeInk(
                                    gray,
                                    width,
                                    height,
                                    stemX + side * (inner + nx),
                                    top + ny,
                                    gap,
                                    threshold)) {
                        seen[next] = true;
                        queue[size++] = next;
                    }
                }
        }
        return key;
    }

    static boolean thickStrokeInk(
            byte[] gray, int width, int height, int x, int y, float gap) {
        return thickStrokeInk(gray, width, height, x, y, gap, 170);
    }

    static boolean thickStrokeInk(
            byte[] gray, int width, int height, int x, int y, float gap, int threshold) {
        if ((gray[y * width + x] & 255) >= threshold) return false;
        int count = 1, radius = Math.max(3, Math.round(gap * .45f));
        for (int dy = 1;
                dy <= radius && y - dy >= 0 && (gray[(y - dy) * width + x] & 255) < threshold;
                dy++) count++;
        for (int dy = 1;
                dy <= radius && y + dy < height && (gray[(y + dy) * width + x] & 255) < threshold;
                dy++) count++;
        return count >= Math.max(3, Math.ceil(gap * .30f));
    }

    static boolean sideInkSeparatedFromDownstem(
            byte[] gray, int width, int height, int shaftX, int end, float gap) {
        if (!Float.isFinite(gap) || gap < 8 || gap > 32) return false;
        int left = shaftX + Math.max(2, Math.round(gap * .20f));
        int right = shaftX + Math.round(gap * .54f);
        int outside = shaftX + Math.round(gap * 1.5f);
        int top = end - Math.round(gap * 2.3f);
        if (left < 0 || right >= outside || outside >= width || top < 0 || end >= height)
            return false;
        int threshold = BeamInkThreshold.at(gray, width, height, shaftX, top, end, gap);
        int paper = Math.min(225, threshold + 35);
        boolean[] clear = new boolean[right - left + 1];
        java.util.Arrays.fill(clear, true);
        int maskedRows = 0;
        int sideRows = 0;
        for (int y = top; y <= end; y++) {
            if (rawRuleBeyondFlag(gray, width, y, shaftX, gap, Math.min(235, paper + 25))) {
                if (end - y < gap * 1.6f || ++maskedRows > Math.round(gap * .34f)) return false;
                continue;
            }
            int row = y * width;
            for (int x = left; x <= right; x++)
                clear[x - left] &= (gray[row + x] & 255) >= paper;
            for (int x = right + 1; x <= outside; x++) {
                if ((gray[row + x] & 255) <= threshold) {
                    sideRows++;
                    break;
                }
            }
        }
        if (sideRows < Math.round(gap * .62f)) return false;
        int needed = Math.max(2, Math.round(gap * .13f));
        int run = 0;
        for (boolean column : clear) {
            run = column ? run + 1 : 0;
            if (run >= needed) return true;
        }
        return false;
    }

    static boolean curvePastStemEnd(
            byte[] gray,
            int width,
            int height,
            int stemX,
            int end,
            float gap,
            boolean upward,
            int threshold) {
        return curvePastStemEndSide(gray, width, height, stemX, end, gap, upward, threshold, -1)
                || curvePastStemEndSide(gray, width, height, stemX, end, gap, upward, threshold, 1);
    }

    private static boolean curvePastStemEndSide(
            byte[] gray,
            int width,
            int height,
            int stemX,
            int end,
            float gap,
            boolean upward,
            int threshold,
            int side) {
        int direction = upward ? -1 : 1, previous = -1, first = -1, columns = 0;
        for (int dx = Math.max(3, Math.round(gap * .3f));
                dx <= Math.round(gap * (side == 1 ? 1.5f : 1.2f));
                dx++) {
            int x = stemX + side * dx;
            if (x < 0 || x >= width) return false;
            int found = -1;
            for (int d = 2; d <= Math.round(gap * 1.8f); d++) {
                int y = end + direction * d;
                if (y < 0 || y >= height) continue;
                if ((gray[y * width + x] & 255) <= threshold
                        && (previous < 0 || Math.abs(d - previous) <= 2)) {
                    found = d;
                    break;
                }
            }
            if (found < 0) {
                if (side == 1 && first < 0 && dx < gap * .6f) continue;
                return false;
            }
            if (first < 0) first = found;
            previous = found;
            columns++;
        }
        return columns >= Math.max(5, Math.round(gap * .8f)) && previous - first >= gap * .25f;
    }

    static boolean rawRuleBeyondFlag(byte[] gray, int width, int y, int stemX, float gap) {
        return rawRuleBeyondFlag(gray, width, y, stemX, gap, 165);
    }

    static boolean rawRuleBeyondFlag(
            byte[] gray, int width, int y, int stemX, float gap, int threshold) {
        for (int direction : new int[] {-1, 1}) {
            int samples = 0, ink = 0;
            for (int dx = Math.round(gap * 2); dx <= Math.round(gap * 4); dx++) {
                int x = stemX + direction * dx;
                if (x < 0 || x >= width) continue;
                samples++;
                if ((gray[y * width + x] & 255) <= threshold) ink++;
            }
            if (samples < Math.max(6, Math.round(gap)) || ink < samples * .85f) return false;
        }
        return true;
    }

    static int rowLabelCount(
            byte[] labels, int width, int y, int left, int right, byte wanted) {
        int count = 0;
        for (int x = left; x <= right; x++) if (labels[y * width + x] == wanted) count++;
        return count;
    }

    /** A semantic search can see a second, opposing stem across a clear strip
     * of paper. Retain the nearer endpoint only when both shafts are bare. */
    static int nearerBareTip(byte[] labels, byte[] gray, int width, int height, int x, int end,
            float headX, float headY, boolean up, float gap) {
        int dir = up ? -1 : 1;
        float side = (headX - x) * dir;
        if (gray == null || labels == null || gray.length != labels.length || gray.length != (long) width * height
                || !(gap >= 10 && gap <= 32) || !(side >= .32f * gap && side <= .9f * gap)
                || (end - headY) * dir < 3 * gap || x < gap || x + gap >= width
                || end < 0 || end >= height || !(headY >= 0 && headY < height))
            return end;
        int radius = Math.round(.2f * gap);
        int tip = -1, blank = 0, near = 0, far = 0;
        for (int y = Math.round(headY + dir * 1.3f * gap); y != end; y += dir) {
            int at = y * width + x;
            boolean ink = false, stem = false;
            for (int dx = -radius; dx <= radius; dx++) {
                boolean dark = (gray[at + dx] & 255) < 190;
                ink |= dark;
                if (labels[at + dx] == OmrMeasurePostProcessor.STEM_OR_REST) stem = true;
            }
            if (!ink) {
                if (far > 0 || stem) return end;
                if (blank++ == 0) tip = y - dir;
            } else if (blank == 0) {
                if (stem) near++;
            } else {
                if (!stem || near < gap * .5f || blank < gap * .75f || (tip - headY) * dir > 3.2f * gap)
                    return end;
                if (++far >= gap * .5f) {
                    int reach = Math.round(.65f * gap), span = Math.round(.45f * gap);
                    for (int j = -span; j <= blank + span; j++) {
                        int k = (tip + j * dir) * width + x;
                        for (int dx = radius + 1; dx <= reach; dx++)
                            if ((gray[k - dx] & 255) < 190 || (gray[k + dx] & 255) < 190)
                                return end;
                    }
                    return tip;
                }
            }
        }
        return end;
    }

    static int findStemEnd(
            byte[] labels, int width, int stemX, boolean upward, int top, int bottom) {
        int end = upward ? bottom : top;
        for (int y = top; y <= bottom; y++) {
            boolean stem = false;
            for (int dx = -2; dx <= 2; dx++) {
                int x = stemX + dx;
                if (x >= 0
                        && x < width
                        && labels[y * width + x] == OmrMeasurePostProcessor.STEM_OR_REST) {
                    stem = true;
                    break;
                }
            }
            if (stem && (upward ? y < end : y > end)) end = y;
        }
        return end;
    }

    static int darkRunAtStem(
            byte[] gray,
            int width,
            int y,
            int left,
            int right,
            int stemX,
            int tolerance,
            int allowedGap) {
        int best = 0;
        int clusterLeft = -1, clusterRight = -1, previousInk = -1;
        for (int x = left; x <= right; x++) {
            if ((gray[y * width + x] & 0xff) > 165) continue;
            if (clusterLeft < 0 || x - previousInk > allowedGap + 1) {
                if (clusterLeft >= 0
                        && clusterLeft <= stemX + tolerance
                        && clusterRight >= stemX - tolerance)
                    best = Math.max(best, clusterRight - clusterLeft + 1);
                clusterLeft = x;
            }
            clusterRight = x;
            previousInk = x;
        }
        if (clusterLeft >= 0
                && clusterLeft <= stemX + tolerance
                && clusterRight >= stemX - tolerance)
            best = Math.max(best, clusterRight - clusterLeft + 1);
        return best;
    }

    static int horizontalRunAtStem(
            byte[] labels,
            int width,
            int y,
            int left,
            int right,
            int stemX,
            int tolerance,
            int allowedGap) {
        int best = 0;
        int clusterLeft = -1, clusterRight = -1, previousInk = -1;
        for (int x = left; x <= right; x++) {
            if (labels[y * width + x] != OmrMeasurePostProcessor.STEM_OR_REST) continue;
            if (clusterLeft < 0 || x - previousInk > allowedGap + 1) {
                if (clusterLeft >= 0
                        && clusterLeft <= stemX + tolerance
                        && clusterRight >= stemX - tolerance)
                    best = Math.max(best, clusterRight - clusterLeft + 1);
                clusterLeft = x;
            }
            clusterRight = x;
            previousInk = x;
        }
        if (clusterLeft >= 0
                && clusterLeft <= stemX + tolerance
                && clusterRight >= stemX - tolerance)
            best = Math.max(best, clusterRight - clusterLeft + 1);
        return best;
    }

    // A dark swollen shaft can itself be segmented as a small head. Require
    // an uninterrupted core through both ends and no full body on either side.
    static boolean throughShaft(byte[] a, byte[] b, int w, int h, float gap, int x, int y) {
        if (a == b || a == null || b == null || a.length != (long) w * h || a.length != b.length
                || !(gap >= 12 && gap <= 30)) return false;
        int reach = Math.round(.9f * gap), radius = Math.round(.43f * gap);
        if (x < reach || x + reach >= w || y < reach || y + reach >= h) return false;
        int run = 0, longest = 0;
        for (int i = x - radius; i <= x + radius; i++) {
            int j = y - reach;
            for (; j <= y + reach; j++) {
                int k = j * w + i;
                if ((a[k] & 255) >= 130 || (b[k] & 255) >= 130) break;
            }
            run = j > y + reach ? run + 1 : 0;
            longest = Math.max(longest, run);
        }
        if (longest < .32f * gap) return false;
        int wing = Math.round(.72f * gap);
        for (int i = x - wing; i <= x + wing; i += 2 * wing) {
            int hits = 0;
            for (int j = y - radius; j <= y + radius; j++) {
                int k = j * w + i;
                if ((a[k] & 255) < 130 || (b[k] & 255) < 130) hits++;
            }
            if (hits > .58f * gap) return false;
        }
        return true;
    }

    // Sample across the stem in the measured staff's coordinates. A single flag
    // has one narrow returning edge with paper on both sides in successive spaces.
    static int tiltedLedgerStem(byte[] gray, byte[] raw, int width, int height,
            float x, float y, float bottom, float gap, float slope) {
        if (raw == null || gray == null || raw.length != gray.length || raw == gray
                || !(gap >= 9 && gap <= 28 && Math.abs(slope) >= .055f && Math.abs(slope) <= .24f)
                || x < 3.5f * gap || x + 3.5f * gap >= width || y < 6 * gap || y + gap >= height)
            return -1;
        float depth = (y - bottom) / gap;
        int ledger = Math.round(depth);
        if (ledger < 1 || ledger > 2 || Math.abs(depth - ledger) > .18f) return -1;
        return projectedStem(gray, raw, width, x, y, gap, slope, slope, ledger);
    }

    // The printed staff can bow up under a nearly vertical stem. Sample the
    // spaces along the rules, but progress up the actual dyad axis.
    static boolean singleSpaceFlag(byte[] gray, byte[] raw, int width, int height,
            float x, float y, float gap, float slope, float axis) {
        return gray != null && raw != null && raw != gray && raw.length == gray.length
                && gray.length == (long) width * height && gap >= 9 && gap <= 28
                && Math.abs(slope) >= .08f && Math.abs(slope) <= .28f && Math.abs(axis) <= .14f
                && x >= 3.5f * gap && x + 3.5f * gap < width && y >= 6 * gap && y + gap < height
                && projectedStem(gray, raw, width, x, y, gap, slope, axis, 0) == 1;
    }

    private static int projectedStem(byte[] gray, byte[] raw, int width, float x, float y, float gap,
            float slope, float axis, int ledger) {
        float shift = ledger == 0 ? .5f : 0;
        int walls = 0;
        for (int space = 0; space < Math.max(1, ledger) + 2; space++) {
            int shafts = 0, returns = 0, clear = 0;
            for (int offset = -1; offset <= 1; offset++) {
                float rise = (space + .5f + shift + offset * .12f) * gap;
                int first = -1, last = -1, side = -1, end = -1;
                for (int k = 0; k <= Math.round(2 * gap); k++) {
                    int at = Math.round(y - rise + slope * k) * width + Math.round(x + k + axis * rise);
                    boolean prepared = (gray[at] & 255) < 160, original = (raw[at] & 255) < 135;
                    if (k >= gap && prepared != original && Math.abs((gray[at] & 255) - (raw[at] & 255)) > 155)
                        return -1;
                    if (!prepared || !original) continue;
                    if (first < 0) first = k;
                    if (side < 0 && (last < 0 || k <= last + 1)) last = k;
                    else {
                        if (side < 0) side = k;
                        end = k;
                    }
                }
                if (last < .36f * gap || first > .75f * gap || last > .91f * gap) continue;
                shafts++;
                if (side < 0) clear++;
                else if (side - last >= .25f * gap && end - side <= .42f * gap
                        && side >= .93f * gap && end <= 1.72f * gap) returns++;
            }
            if (shafts < 2) return -1;
            if (returns >= 2) walls |= 1 << space;
            else if (clear < 2) return -1;
        }
        // A terminal beamed stem can look bare on its free side. Rule crossings
        // are thin on both flanks. A rail is heavier or fills the space between.
        for (int flank = 0; flank < 2; flank++) {
            float dx = (flank == 0 ? -1.15f : 2.2f) * gap;
            int run = 0, away = 0;
            for (int j = Math.round(gap * 1.65f); j <= Math.round(gap * 4.8f); j++) {
                int at = Math.round(y - j + slope * dx) * width + Math.round(x + dx + axis * j);
                if ((gray[at] & 255) >= 160 || (raw[at] & 255) >= 135) {
                    run = 0;
                    continue;
                }
                if (++run > gap * .48f) return -1;
                if (Math.abs(j - gap * (Math.round(j / gap - shift) + shift)) > gap * .31f && ++away > gap * .2f)
                    return -1;
            }
        }
        if (ledger == 0) return walls == 3 ? 1 : -1;
        if (walls == 0 && ledger == 2) return 0;
        return walls == (3 << (ledger - 1)) ? 1 : -1;
    }
    // A short diagonal crossing both sides of a descending shaft is a
    // tremolo slash, even when its blurred mask resembles a small head.
    static boolean singleDownCut(byte[] g, int w, int h, int x, int y, float gap) {
        if (g == null || g.length != (long) w*h || !(gap >= 10 && gap <= 28)
                || x < 2*gap || x + gap >= w || y < 0 || y + 4*gap >= h) return false;
        int side = Math.round(.4f * gap), rise = Math.round(.21f * gap);
        int far = Math.round(1.1f * gap);
        for (int dx = Math.round(.47f * gap); dx <= .8f * gap; dx++) {
            int shaft = x - dx, hits = 0;
            for (int d = Math.round(.65f*gap); d <= 2.2f*gap; d++)
                if ((g[(y+d)*w+shaft] & 255) < 178) hits++;
            if (hits < 1.32f * gap) continue;
            for (int d = Math.round(2.45f * gap); d < 3.45f * gap; d++) {
                int p = (y+d)*w + shaft;
                int high = g[p-rise*w+side] & 255, low = g[p+rise*w-side] & 255;
                if (high >= 122 || low >= 122 || (g[p] & 255) >= 95
                        || (g[p-rise*w-side] & 255) - high < 54
                        || (g[p+rise*w+side] & 255) - low < 54) continue;
                boolean isolated = true;
                for (int v = -side; v <= side; v++)
                    if ((g[p+v*w-far] & 255) < 155 || (g[p+v*w+far] & 255) < 155) isolated = false;
                if (isolated) return true;
            }
        }
        return false;
    }

    static boolean printedDot(byte[] labels, byte[] g, int w, int h, int x, int y, float gap) {
        if (labels == null || g == null || labels.length != (long) w*h || labels.length != g.length
                || !(gap >= 10 && gap <= 28) || x < 0 || x + 2*gap >= w || y < gap || y + gap >= h)
            return false;
        int marked = 0, dark = 0;
        for (int v = -Math.round(.78f*gap); v <= .28f*gap; v++)
            for (int u = Math.round(.92f*gap); u <= 1.55f*gap; u++) {
                int p = (y+v)*w + x+u;
                if (labels[p] == OmrMeasurePostProcessor.SYMBOL) {
                    marked++;
                    if ((g[p] & 255) < 145) dark++;
                }
            }
        return marked >= .115f*gap*gap && marked <= .39f*gap*gap && dark >= .055f*gap*gap;
    }


}
