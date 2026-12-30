// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** A beam mistaken for a head has parallel edges even through the proposed head. */
final class BeamStripEvidence {
    private BeamStripEvidence() {}

    static boolean strip(byte[] gray, byte[] raw, int width, int height, float cx, float cy, float gap) {
        if (!(gap >= 8) || raw == null || gray == null || raw.length != gray.length
                || gray.length != (long) width * height) return false;
        int x = Math.round(cx), y = Math.round(cy);
        if (x < 1.6f * gap || y < 1.8f * gap || x + 1.6f * gap >= width || y + 1.8f * gap >= height
                || (gray[y * width + x] & 255) > 150) return false;
        if (raw == gray) return betweenStems(gray, width, height, x, y, gap);
        // A central strip must reach past an isolated head on both sides.
        if (outerInk(gray, width, x, y, gap, -1) && outerInk(gray, width, x, y, gap, 1)) {
            for (int step = 0; step <= 6; step++) {
                float slope = ((step + 1) / 2) * (step % 2 == 0 ? -.10f : .10f);
                if (straight(gray, width, x, y, gap, slope) && straight(raw, width, x, y, gap, slope)) return true;
            }
        }
        // A terminal mask may cover the last stem. Follow the strip inward
        // only when a shaft extends beyond the strip on the same side in both images.
        if (x < 3 * gap || x + 3 * gap >= width || y < 2.6f * gap || y + 2.6f * gap >= height) return false;
        for (int side = -1; side <= 1; side += 2) {
            if (!shaft(gray, raw, width, x, y, side, gap)) continue;
            int dx = Math.round(-side * gap);
            for (int step = -3; step <= 3; step++) {
                float slope = step * .1f;
                int centerY = y + Math.round(dx * slope);
                if (straight(gray, width, x + dx, centerY, gap, slope)
                        && straight(raw, width, x + dx, centerY, gap, slope)) return true;
            }
        }
        if (y < gap * 3 || y + gap * 3 >= height) return false;
        for (int side = -1; side <= 1; side += 2) {
            int dx = Math.round(-side * gap * .68f);
            for (int step = -3; step <= 3; step++) {
                float slope = step * .1f;
                int centerY = y + Math.round(dx * slope);
                int far = (y + Math.round(2 * dx * slope)) * width + x + 2 * dx;
                if ((gray[far] & 255) >= 150 || (raw[far] & 255) >= 150) continue;
                if (straight(gray, width, x + dx, centerY, gap, slope)
                        && straight(raw, width, x + dx, centerY, gap, slope)
                        && connectedStem(gray, raw, width, x, y, side, slope, gap)) return true;
            }
        }
        return false;
    }

    // A narrow seam between two rails can vanish in a photo. Follow the
    // dense band past the mask and require two shafts on its same edge.
    private static boolean fusedRails(byte[] gray, byte[] raw, int w, int h, int x, int y, float gap) {
        if (gap < 8 || gap > 30 || y < 4 * gap || y + 4 * gap >= h) return false;
        int radius = Math.round(.68f * gap), span = Math.round(5 * gap);
        if (bandInk(gray, raw, w, y * w + x, radius) < radius * 1.38f) return false;
        int reach = Math.round(1.45f * gap), probe = Math.round(gap * 1.15f);
        boolean before = bandInk(gray, raw, w, y * w + x - reach, probe) >= gap * .85f;
        boolean after = bandInk(gray, raw, w, y * w + x + reach, probe) >= gap * .85f;
        if (!before && !after) return false;
        for (int side = -1; side <= 1; side++) {
            if (side <= 0 && !before || side >= 0 && !after) continue;
            int left = side < 0 ? x - span : side == 0 ? x - span / 2 : x;
            if (left < 1 || left + span >= w - 1) continue;
            for (int tilt = -6; tilt <= 6; tilt++) {
                float slope = tilt * .05f;
                int total = 0, clear = 0, step = Math.max(2, Math.round(.22f * gap)), count = 0;
                int margin = Math.round(1.1f * gap) * w;
                for (int col = left; col <= left + span; col += step) {
                    int p = (y + Math.round((col - x) * slope)) * w + col;
                    int ink = bandInk(gray, raw, w, p, radius);
                    if (ink < .61f * (2 * radius + 1)) {
                        total = 0;
                        break;
                    }
                    total += ink;
                    if ((gray[p - margin] & 255) > 165 && (gray[p + margin] & 255) > 165) clear++;
                    count++;
                }
                if (total < .84f * count * (2 * radius + 1) || clear < .28f * count || count == 0) continue;
                for (int sign = -1; sign <= 1; sign += 2) {
                    int first = -1;
                    for (int col = left; col <= left + span; col++) {
                        int p = (y + Math.round((col - x) * slope)) * w + col;
                        int depth = Math.round(1.82f * gap);
                        int i = radius;
                        for (; i <= depth; i++) {
                            int at = p + sign * w * i;
                            if ((gray[at] & 255) > 150 || (raw[at] & 255) > 130) break;
                        }
                        if (i <= depth) continue;
                        int tip = p + sign * depth * w, flank = Math.round(.33f * gap);
                        if (col < flank || col + flank >= w || (gray[tip - flank] & 255) < 150
                                && (gray[tip + flank] & 255) < 150) continue;
                        if (first < 0) first = col;
                        else if (col - first >= 1.55f * gap) return true;
                    }
                }
            }
        }
        return false;
    }

    private static int bandInk(byte[] gray, byte[] raw, int w, int p, int radius) {
        int ink = 0;
        for (int at = p - radius * w; at <= p + radius * w; at += w) {
            if ((gray[at] & 255) < 140 && (raw[at] & 255) < 118) ink++;
        }
        return ink;
    }

    // A single raster cannot corroborate a strip. Require two terminal shafts
    // on the same side and white space along both edges of a level beam.
    private static boolean betweenStems(byte[] ink, int w, int h, int x, int y, float gap) {
        if (!(gap >= 12 && gap <= 32) || x < 4 * gap || x + 4 * gap >= w
                || y < 2.6f * gap || y + 2.6f * gap >= h) return false;
        int center = y * w + x, edge = w * Math.round(.65f * gap), core = w * Math.round(.25f * gap);
        if ((ink[center - edge] & 255) < 170 || (ink[center + edge] & 255) < 170
                || (ink[center - core] & 255) >= 150 || (ink[center + core] & 255) >= 150) return false;
        for (int side = -1; side <= 1; side += 2) {
            for (int direction = -1; direction <= 1; direction += 2) {
                if (!terminal(ink, w, center, gap, side, direction, .3f, .68f)) continue;
                if (terminal(ink, w, center, gap, -side, direction, 2, 3.7f)
                        && straightAt(ink, w, x - side * Math.round(gap), y, gap, 0, 150)) return true;
            }
        }
        return false;
    }

    private static boolean terminal(byte[] ink, int w, int center, float gap, int side, int direction,
            float min, float max) {
        int span = Math.round(gap * 2), end = Math.round(gap * max);
        for (int i = 1; i <= end; i++) {
            int p = center + side * i;
            if ((ink[p] & 255) >= 150) return false;
            if (i < min * gap || (ink[p - direction * w * Math.round(.8f * gap)] & 255) < 170
                    || (ink[p + direction * w * span] & 255) >= 150) continue;
            int j = 1;
            while (j < span && (ink[p + direction * w * j] & 255) < 150) j++;
            if (j == span) return true;
        }
        return false;
    }

    // A faint shaft can sit slightly inside the terminal mask. Require the
    // same narrow column continuing out of the band on both source images.
    private static boolean connectedStem(byte[] gray, byte[] raw, int width,
            int x, int y, int side, float slope, float gap) {
        int flank = Math.max(2, Math.round(.2f * gap));
        int first = Math.round(.5f * gap), last = Math.round(2.45f * gap);
        for (int i = 0; i <= gap * 1.1f; i++) {
            int start = (y + Math.round(side * i * slope)) * width + x + side * i;
            if ((gray[start] & 255) >= 150 || (raw[start] & 255) >= 150) break;
            for (int d = -1; d <= 1; d += 2) {
                int hits = 0, run = 0, longest = 0;
                for (int j = first; j <= last; j++) {
                    int index = start + d * width * j;
                    if (ridge(gray, index, flank) && ridge(raw, index, flank)) {
                        hits++;
                        longest = Math.max(longest, ++run);
                    } else run = 0;
                }
                if (hits >= (last - first + 1) * .60f && longest >= gap * .60f) return true;
            }
        }
        return false;
    }

    private static boolean ridge(byte[] image, int p, int flank) {
        int v = image[p] & 255;
        return v <= 218 && (image[p - flank] & 255) >= v + 14 && (image[p + flank] & 255) >= v + 14;
    }

    private static boolean outerInk(byte[] gray, int width, int x, int y, float gap, int side) {
        int min = Math.round(.38f * gap);
        for (int i = 4; i <= 6; i++) {
            // Round the signed position exactly as in straightAt, including half pixels.
            int dx = Math.round(side * i * gap * .25f);
            int reach = Math.round(Math.abs(dx) * .30f) + min;
            // Every run of min pixels intersects a sample min pixels apart.
            // A white sample eliminates all overlapping windows.
            int sample = (y - reach + min - 1) * width + x + dx;
            for (int j = min - 1; j <= reach * 2; j += min, sample += min * width) {
                if ((gray[sample] & 255) >= 150) continue;
                int run = 1;
                while (run < min && (gray[sample - run * width] & 255) < 150) run++;
                for (int k = 1; run < min && (gray[sample + k * width] & 255) < 150; k++) run++;
                if (run == min) return true;
            }
        }
        return false;
    }

    private static boolean shaft(byte[] gray, byte[] raw, int width, int x, int y, int side, float gap) {
        int span = Math.round(gap * 2f);
        for (int i = Math.round(.2f * gap); i <= .65f * gap; i++) {
            for (int direction = -1; direction <= 1; direction += 2) {
                int start = y * width + x + side * i;
                int end = start + direction * width * (span - 1);
                if ((gray[end] & 255) >= 150 || (raw[end] & 255) >= 150
                        || (gray[start - direction * width * Math.round(gap * .8f)] & 255) < 150) continue;
                int j = 0;
                while (j < span && (gray[start] & 255) < 150 && (raw[start] & 255) < 150) {
                    start += direction * width;
                    j++;
                }
                if (j == span) return true;
            }
        }
        return false;
    }

    private static boolean straight(byte[] image, int width, int x, int y, float gap, float slope) {
        int center = y * width + x;
        if (straightAt(image, width, x, y, gap, slope, 150)) return true;
        int core = image[center] & 255;
        // Printed beams may be separated only by a light gray valley.
        // Recover their edges relative to the local core, never lighten ink.
        if (core >= 100) return false;
        int reach = Math.round(.75f * gap);
        int shift = Math.round(reach * slope) * width + reach;
        int threshold = Math.round(core + (230 - core) * .375f);
        if ((image[center - shift] & 255) >= threshold
                || (image[center + shift] & 255) >= threshold) return false;
        return threshold < 150 && straightAt(image, width, x, y, gap, slope, threshold);
    }

    private static boolean straightAt(byte[] image, int width, int x, int y, float gap, float slope, int cut) {
        int min = Math.round(.38f * gap), max = Math.round(1.15f * gap);
        int left = 0, right = 0, minA = max, minB = max, maxA = 0, maxB = 0;
        int thin = max, thick = 0;
        int missed = 0, low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        // Ignore up to four interrupted columns at stems and crossing marks.
        // Require support beyond a normal head width on both sides.
        for (int i = -6; i <= 6; i++) {
            int dx = Math.round(i * gap * .25f);
            int index = (y + Math.round(dx * slope)) * width + x + dx;
            int a = 0, b = 0;
            while (a <= max && (image[index - a * width] & 255) < cut) a++;
            while (b <= max && (image[index + b * width] & 255) < cut) b++;
            if (a == 0 || a + b - 1 < min || a + b - 1 > max) {
                if (i == -4 && left == 0) return false;
                if (++missed > 4) return false;
                continue;
            }
            if (i <= -4) left++;
            if (i >= 4) right++;
            minA = Math.min(minA, a);
            minB = Math.min(minB, b);
            maxA = Math.max(maxA, a);
            maxB = Math.max(maxB, b);
            if (maxA - minA > .3f * gap || maxB - minB > .3f * gap) return false;
            thin = Math.min(thin, a + b - 1);
            thick = Math.max(thick, a + b - 1);
            if (thick - thin > .32f * gap) return false;
            low = Math.min(low, a - b);
            high = Math.max(high, a - b);
            if (high - low > .42f * gap) return false;
        }
        return left >= 1 && right >= 1 && left + right >= 4;
    }

    // A semantic island may cover the gap between rails where a staff rule
    // crosses both. Keep their pixels for the stems, but reject the island
    // when both thick strips and the channel continue past a whole head.
    static boolean betweenRails(byte[] labels, byte[] gray, byte[] raw,
            int w, int h, float cx, float cy, float gap) {
        if (!(gap >= 10 && gap <= 26) || gray == null || raw == null || raw == gray
                || labels == null || labels.length != (long) w * h
                || gray.length != labels.length || raw.length != labels.length) return false;
        int x = Math.round(cx), y = Math.round(cy);
        int start = -Math.round(.34f * gap), end = Math.round(2.7f * gap), n = end - start + 1;
        if (x <= end || x + end >= w || y < gap * 2.2f || y + gap * 2.2f >= h) return false;
        int rail = Math.round(.4f * gap) * w, edge = Math.round(1.05f * gap) * w;
        for (int side = 1; side >= -1; side -= 2) {
            for (int tilt = -6; tilt <= 6; tilt++) {
                int symbols = 0, clear = 0, above = 0, below = 0, thick = 0;
                int i = start;
                for (; i <= end; i++) {
                    int at = (y + Math.round(i * tilt * .05f)) * w + x + side * i;
                    int a = at - rail, b = at + rail;
                    if ((gray[a] & 255) >= 150 || (raw[a] & 255) >= 150
                            || (gray[b] & 255) >= 150 || (raw[b] & 255) >= 150) break;
                    if (labels[a] == OmrMeasurePostProcessor.SYMBOL) symbols++;
                    if (labels[b] == OmrMeasurePostProcessor.SYMBOL) symbols++;
                    if (band(gray, raw, a, w) && band(gray, raw, b, w)) thick++;
                    int ink = Math.max(raw[a] & 255, raw[b] & 255);
                    if ((gray[at] & 255) > 90 && (raw[at] & 255) > ink + 45) clear++;
                    if ((gray[at - edge] & 255) > 170 && (raw[at - edge] & 255) > ink + 75) above++;
                    if ((gray[at + edge] & 255) > 170 && (raw[at + edge] & 255) > ink + 75) below++;
                }
                if (i > end && symbols >= 1.50f * n && thick >= .88f * n
                        && clear >= .40f * n && Math.max(above, below) >= .85f * n) return true;
            }
        }
        return false;
    }

    static int rails(byte[] gray, byte[] raw, int width, int height, float cx, float cy, float gap) {
        if (!(gap >= 8) || raw == null || gray == null || raw == gray || raw.length != gray.length
                || gray.length != (long) width * height) return 0;
        int x = Math.round(cx), y = Math.round(cy);
        if (x < 3 * gap || x + 3 * gap >= width || y < 3.5f * gap || y + 3.5f * gap >= height) return 0;
        int count = gap >= 12 ? broadStrip(gray, raw, width, x, y, gap) : 0;
        if (count != 0) return count;
        return fusedRails(gray, raw, width, height, x, y, gap) ? 2 : 0;
    }

    // Adjacent rails sometimes merge into one thick band. Look for
    // uninterrupted thickness beyond even a wide notehead and its ledger.
    private static int broadStrip(byte[] gray, byte[] raw, int w, int x, int y, float gap) {
        int reach = Math.round(1.96f * gap), radius = Math.round(.23f * gap);
        if (!band(gray, raw, y * w + x, radius * w)) return 0;
        for (int side = -1; side <= 1; side += 2) {
            for (int step = -3; step <= 3; step++) {
                float slope = step * .1f;
                int index = (y + Math.round(reach * slope)) * w + x + side * reach;
                if (!band(gray, raw, index, radius * w)) continue;
                boolean full = true;
                for (int i = reach - 1; i > 0; i--) {
                    int at = (y + Math.round(i * slope)) * w + x + side * i;
                    if (!band(gray, raw, at, radius * w)) {
                        full = false;
                        break;
                    }
                }
                if (full && bounded(gray, raw, w, x, y, gap, side, slope)
                        && (attachedStem(gray, raw, w, x, y, gap, side, slope)
                            || attachedStem(gray, raw, w, x, y, gap, -side, -slope)
                            || pairedRails(gray, raw, w, x, y, gap, side, slope))) {
                    return stacked(gray, raw, w, x, y, gap, side, slope) ? 2 : 1;
                }
            }
        }
        return 0;
    }

    // A second rail may be fused to the first. Distinguish a double
    // beam from an isolated strip by sustained ink beyond one rail.
    private static boolean stacked(byte[] gray, byte[] raw, int w, int x, int y,
            float gap, int side, float slope) {
        for (int sign = -1; sign <= 1; sign += 2) {
            for (int offset = 6; offset <= 11; offset++) {
                int count = 0;
                for (int j = 0; j <= 8; j++) {
                    int dx = Math.round(j * .24f * gap);
                    int at = (y + Math.round(dx * slope + sign * offset * .1f * gap)) * w + x + side * dx;
                    if (band(gray, raw, at, Math.round(.12f * gap) * w)) count++;
                }
                if (count >= 5) return true;
            }
        }
        return false;
    }
    // On faded copies the stems may disappear before the parallel beams.
    // Look for a continuous lighter channel between two thick rails.
    private static boolean pairedRails(byte[] gray, byte[] raw, int w, int x, int y,
            float gap, int side, float slope) {
        int r = Math.round(.15f * gap) * w;
        for (int sign = -1; sign <= 1; sign += 2) {
            for (int offset = 5; offset <= 11; offset++) {
                int dy = 2 * Math.round(offset * .05f * gap) * w * sign;
                int count = 0;
                for (int j = 0; j <= 8; j++) {
                    int dx = Math.round(j * .24f * gap);
                    int at = (y + Math.round(dx * slope)) * w + x + side * dx;
                    if (band(gray, raw, at + dy, r)
                            && valley(gray, at, dy) && valley(raw, at, dy)) count++;
                    if (j - count > 1) break;
                }
                if (count >= 7) return true;
            }
        }
        return false;
    }

    private static boolean valley(byte[] image, int at, int dy) {
        return (image[at + dy / 2] & 255) >= 50 + Math.max(image[at] & 255, image[at + dy] & 255);
    }

    // A dark band alone may be a page marking. Require a shared stem
    // away from the proposed head, allowing for staff lines across it.
    private static boolean attachedStem(byte[] gray, byte[] raw, int w, int x, int y,
            float gap, int side, float slope) {
        int flank = Math.round(.2f * gap);
        for (int dx = 1; dx <= 2.65f * gap; dx++) {
            int start = (y + Math.round(dx * slope)) * w + x + side * dx;
            if ((gray[start] & 255) > 155 || (raw[start] & 255) > 155) break;
            if (dx < .1f * gap) continue;
            for (int dir = -1; dir <= 1; dir += 2) {
                int support = 0;
                for (int k = 1; k <= 2.6f * gap; k++) {
                    int at = start + k * dir * w;
                    if ((gray[at] & 255) > 218 || (raw[at] & 255) > 218) break;
                    if (ridge(gray, at, flank) && ridge(raw, at, flank)
                            && ++support >= (dx < .52f * gap ? 1f : .7f) * gap) return true;
                }
            }
        }
        return false;
    }

    // A shadow or the background past a page edge has no pair of
    // nearby paper boundaries. Test both sides away from the candidate.
    private static boolean bounded(byte[] gray, byte[] raw, int w, int x, int y,
            float gap, int side, float slope) {
        int enclosed = 0;
        for (int j = 0; j <= 8; j++) {
            int dx = Math.round(j * .28f * gap);
            int at = (y + Math.round(dx * slope)) * w + x + side * dx;
            boolean above = false, below = false;
            for (int k = 1; k <= 2.65f * gap && !(above && below); k++) {
                int offset = w * k;
                above |= (gray[at - offset] & 255) > 170 && (raw[at - offset] & 255) > 170;
                below |= (gray[at + offset] & 255) > 170 && (raw[at + offset] & 255) > 170;
            }
            if (above && below && ++enclosed >= 5) return true;
        }
        return false;
    }

    private static boolean band(byte[] gray, byte[] raw, int at, int r) {
        return (gray[at] & 255) < 155 && (raw[at] & 255) < 155
                && (gray[at - r] & 255) < 155 && (raw[at - r] & 255) < 155
                && (gray[at + r] & 255) < 155 && (raw[at + r] & 255) < 155;
    }


    // If removing the long horizontal and vertical runs leaves no head-sized
    // ink, a thick line intersection cannot independently own a note.
    static boolean structuralOnly(byte[] gray, byte[] raw, int width, int height,
            float cx, float cy, float gap) {
        if (!(gap >= 8 && gap <= 36) || gray == null || raw == null
                || gray.length != (long) width * height || raw.length != gray.length) return false;
        int x = Math.round(cx), y = Math.round(cy);
        int rx = Math.round(.82f * gap), ry = Math.round(.68f * gap);
        int across = Math.round(2.4f * gap), along = Math.round(3.2f * gap);
        if (x < rx + across || y < ry + along || x >= width - rx - across
                || y >= height - ry - along) return false;
        int center = y * width + x;
        // A clean scan can have just one raster. Require the same stroke axis
        // at two ink thresholds instead of counting that raster twice.
        int low = gray == raw ? 110 : 150, high = gray == raw ? 190 : 150;
        if ((gray[center] & 255) >= low || (raw[center] & 255) >= high) return false;
        if (solidRail(gray, raw, width, x, y, gap, low, high)) return true;
        int band = Math.max(3, Math.round(.38f * gap));
        if (!(broadRun(gray, center, 1, width, across, band, low)
                    && broadRun(raw, center, 1, width, across, band, high))
                // A single view of a vertical stroke can split a chord column and
                // change the inferred meter. Require the corrected view as well.
                && !(gray != raw && broadRun(gray, center, width, 1, along, band, low)
                    && broadRun(raw, center, width, 1, along, band, high))) return false;
        int budget = (int) (.04f * gap * gap);
        return onlyLines(gray, center, width, rx, ry, across, along, budget, low)
                && onlyLines(raw, center, width, rx, ry, across, along, budget, high);
    }

    // Adjacent beams can print as one solid rectangle. A notehead at
    // either end still needs ink outside this unbroken structural band.
    static boolean solidRail(byte[] gray, byte[] raw, int width, int x, int y, float gap,
            int low, int high) {
        int half = Math.round(.4f * gap), span = Math.round(3.6f * gap);
        for (int side = -1; side <= 1; side += 2) {
            int end = x + side * span;
            if (end < 0 || end >= width) continue;
            int left = Math.min(end, x - side * half), right = Math.max(end, x - side * half);
            boolean full = true;
            for (int row = y - half; full && row <= y + half; row++) {
                for (int at = row * width + left; at <= row * width + right; at++) {
                    if ((gray[at] & 255) >= low || (raw[at] & 255) >= high) {
                        full = false;
                        break;
                    }
                }
            }
            if (full && exposedEdges(gray, width, left, right, y, gap, low)
                    && exposedEdges(raw, width, left, right, y, gap, high)) return true;
        }
        return false;
    }

    private static boolean exposedEdges(byte[] image, int width, int left, int right, int y, float gap, int cut) {
        for (int sign = -1; sign <= 1; sign += 2) {
            boolean exposed = false;
            for (int d = Math.round(.55f * gap); d <= gap; d++) {
                int row = (y + sign * d) * width, clear = 0;
                for (int x = left; x <= right; x++) if ((image[row + x] & 255) >= cut) clear++;
                if (clear >= .8f * (right - left + 1)) {
                    exposed = true;
                    break;
                }
            }
            if (!exposed) return false;
        }
        return true;
    }

    private static boolean broadRun(byte[] image, int center, int step, int offset, int span, int band, int cut) {
        if (!spans(image, center, step, span, cut)) return false;
        int count = 1;
        for (int sign = -1; sign <= 1; sign += 2) {
            int p = center + sign * offset;
            while (count < band && spans(image, p, step, span, cut)) {
                count++;
                p += sign * offset;
            }
        }
        return count == band;
    }

    private static boolean spans(byte[] image, int index, int step, int span, int cut) {
        if ((image[index] & 255) >= cut) return false;
        int length = 1;
        while (length < span && (image[index - length * step] & 255) < cut) length++;
        while (length < span && (image[index += step] & 255) < cut) length++;
        return length == span;
    }

    private static boolean onlyLines(byte[] image, int center, int width,
            int rx, int ry, int across, int along, int budget, int cut) {
        for (int dy = -ry; dy <= ry; dy++) {
            int row = center + dy * width;
            for (int i = row - rx; i <= row + rx; i++) {
                if ((image[i] & 255) < cut && !spans(image, i, 1, across, cut)
                        && !spans(image, i, width, along, cut) && --budget < 0) return false;
            }
        }
        return true;
    }

    /** The broad end of a tapered rail can attract a complete head mask. Trace
     * a single unbroken stroke through it to a second upright shaft. */
    static boolean taperedEnd(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            int x, int y, float gap) {
        if (labels == null || raw == null || gray == null || raw.length != gray.length || raw.length != labels.length
                || raw.length != (long) w * h || !(gap >= 9 && gap <= 40)
                || x < gap * 4 || x + gap * 4 >= w || y < gap * 4 || y + gap >= h
                || labels[y * w + x] != OmrMeasurePostProcessor.NOTEHEAD
                || !upright(labels, gray, raw, w, x, y, gap)) return false;
        // If a real shaft or beam continues beyond this putative end,
        // a lower chord member must keep its ownership.
        int radius = Math.round(.6f * gap);
        for (int dy = Math.round(.65f * gap); dy <= Math.round(.95f * gap); dy++) {
            int center = (y + dy) * w + x;
            for (int at = center - radius; at <= center + radius; at++)
                if ((raw[at] & 255) < 120 || labels[at] == OmrMeasurePostProcessor.STEM_OR_REST
                        || labels[at] == OmrMeasurePostProcessor.NOTEHEAD) return false;
        }
        return risingStroke(labels, gray, raw, w, x, y, gap, 1)
                || risingStroke(labels, gray, raw, w, x, y, gap, -1);
    }

    static boolean continuousShaft(byte[] gray, byte[] raw, int w, int x, int y, int head, float gap) {
        int radius = Math.round(gap * .32f);
        for (int row = head; row < y; row++) {
            int middle = row * w + x, at = middle - radius;
            while (at <= middle + radius && ((raw[at] & 255) > 185 || (gray[at] & 255) > 165)) at++;
            if (at > middle + radius) return false;
        }
        return true;
    }

    private static boolean upright(byte[] labels, byte[] gray, byte[] raw, int w, int x, int y, float gap) {
        int radius = Math.round(.25f * gap), stems = 0;
        for (int d = Math.round(.6f * gap); d <= Math.round(1.9f * gap); d++) {
            int at = (y - d) * w + x;
            boolean ink = false, stem = false;
            for (int k = at - radius; k <= at + radius; k++) {
                if ((raw[k] & 255) > 190 || (gray[k] & 255) > 165) continue;
                ink = true;
                if (labels[k] == OmrMeasurePostProcessor.STEM_OR_REST) stem = true;
            }
            if (!ink) return false;
            if (stem) stems++;
        }
        return stems >= gap * .4f;
    }

    private static boolean risingStroke(byte[] labels, byte[] gray, byte[] raw, int w,
            int x, int y, float gap, int side) {
        // Reject the inside of a long beam. The opposite side must terminate.
        for (int k = Math.round(.65f * gap); k < gap; k++)
            for (int j = -Math.round(gap * .6f); j <= Math.round(gap * .6f); j++)
                if ((raw[(y + j) * w + x - k * side] & 255) < 120) return false;
        int previous = y, firstDepth = 0, lastDepth = 0;
        int near = Math.round(gap * .3f);
        for (int d = -near; d <= Math.round(3.6f * gap); d++) {
            int column = x + side * d;
            int top = -1, bottom = -1, symbols = 0, pale = -1;
            for (int row = y - Math.round(1.65f * gap); row <= y + Math.round(.8f * gap); row++) {
                if (Math.abs(d) < near && row < y - gap * .5f) continue;
                int at = row * w + column;
                if ((raw[at] & 255) > 110) {
                    if (d >= near && (raw[at] & 255) < 150
                            && labels[at] == OmrMeasurePostProcessor.SYMBOL) {
                        if (bottom >= 0 && row > bottom + 2) return false;
                        if (pale < 0) pale = row;
                    }
                    continue;
                }
                if ((gray[at] & 255) > 145 || bottom >= 0 && row != bottom + 1) return false;
                if (top < 0) {
                    if (pale >= 0 && row > pale + 2) return false;
                    top = row;
                }
                bottom = row;
                if (labels[at] == OmrMeasurePostProcessor.SYMBOL) symbols++;
            }
            if (top < 0)
                return d > gap * 2 && y - previous >= .55f * gap
                        && lastDepth < firstDepth && upright(labels, gray, raw, w, column - side, previous, gap);
            int depth = bottom - top + 1, middle = (top + bottom) / 2;
            if (d == near) firstDepth = depth;
            if (d >= gap * .8f && symbols < depth * .5f) return false;
            if (d <= near && (top > y || bottom < y - 1 || depth < gap * .35f)) return false;
            if (depth > .95f * gap || Math.abs(middle - previous) > gap * .25f
                    || d >= near && middle > previous + 1) return false;
            previous = middle;
            lastDepth = depth;
        }
        return false;
    }

}
