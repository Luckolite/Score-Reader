// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Restore dropped segmentation islands only where the page repeatedly supplies
 * the same printed head shape. Keep the input and every non-background label intact. */
final class PageHeadConsensus {
    private PageHeadConsensus() {}

    private record Sample(int center, byte[] tone) {}
    private record Match(int center, int source, int error) {}

    static byte[] recover(byte[] labels, byte[] ink, int w, int h, float gap) {
        if (!(gap >= 8 && gap <= 26) || labels == null || ink == null
                || labels.length != (long) w * h || ink.length != labels.length
                || w < 4 * gap || h < 4 * gap) return labels;
        int[] regions = coreRegion(labels, ink, w, h, gap);
        if (regions == null) return labels;
        int[] offsets = new int[169];
        int n = 0;
        for (int y = -6; y <= 6; y++)
            for (int x = -6; x <= 6; x++)
                offsets[n++] = Math.round(y * .14f * gap) * w + Math.round(x * .14f * gap);
        List<Sample> samples = samples(labels, ink, w, h, gap, offsets);
        if (samples.size() < 6) return labels;
        var matches = new ArrayList<Match>();
        for (int focus : regions) {
            if (!search(labels, ink, w, h, gap, focus, offsets, samples, matches)) return labels;
        }
        if (regions[0] < 0) {
            // A slur or accidental can obscure a head rim. A shaft can confirm a
            // partial match, but such contacts cannot establish their own consensus.
            int strong = 0;
            for (var item : matches) if (item.error < 22 * n) strong++;
            if (strong < 3) return labels;
        } else {
            if (matches.size() > regions.length) return labels;
            matches.removeIf(v -> !SingleStemInk.supports(labels, ink, w, h, v.center, gap)
                    || !unclaimedOrFragment(labels, v, w, gap));
            // A rim interrupted by another symbol can match less closely.
            // Accept such a contact only alongside an independently supported
            // strong match, never as the evidence for itself.
            boolean strong = false;
            for (var item : matches) if (item.error < 24 * n) strong = true;
            if (!strong) return labels;
        }
        byte[] out = labels.clone();
        int r = Math.round(.74f * gap);
        for (var match : matches) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dx = -r; dx <= r; dx++) {
                    int offset = dy * w + dx;
                    int p = match.center + offset;
                    if (labels[match.source + offset] == OmrMeasurePostProcessor.NOTEHEAD
                            && labels[p] == 0 && (ink[p] & 255) < 165)
                        out[p] = OmrMeasurePostProcessor.NOTEHEAD;
                }
            }
        }
        return out;
    }

    private static boolean search(byte[] labels, byte[] ink, int w, int h, float gap, int focus,
            int[] offsets, List<Sample> samples, List<Match> matches) {
        int m = (int) Math.ceil(gap), n = offsets.length;
        int near = Math.round(.6f * gap), side = Math.round(.26f * gap);
        int skew = Math.round(.08f * gap) * w, rise = Math.round(.27f * gap) * w;
        int diagonal = Math.round(.23f * gap) - Math.round(.22f * gap) * w;
        int budget = 500000;
        byte[] patch = new byte[n];
        // For isolated cores, scan only the local window. Verify each
        // shaft independently before recovering even a very close match.
        int radius = Math.round(.6f * gap);
        int top = focus < 0 ? m : Math.max(m, focus / w - radius);
        int bottom = focus < 0 ? h - m : Math.min(h - m, focus / w + radius + 1);
        int left = focus < 0 ? m : Math.max(m, focus % w - radius);
        int right = focus < 0 ? w - m : Math.min(w - m, focus % w + radius + 1);
        for (int y = top; y < bottom; y++) {
            for (int p = y * w + left; p < y * w + right; p++) {
                if (labels[p] != 0 || (ink[p] & 255) >= 135
                        || (ink[p + side + skew] & 255) >= 155 || (ink[p - side - skew] & 255) >= 155
                        || (ink[p + diagonal] & 255) >= 155 || (ink[p - diagonal] & 255) >= 155
                        || (ink[p + rise] & 255) >= 155 || (ink[p - rise] & 255) >= 155) continue;
                if ((budget -= samples.size()) < 0) return false;
                if (focus < 0 && claimed(labels, p, w, near)) continue;
                for (int j = 0; j < n; j++) patch[j] = ink[p + offsets[j]];
                int limit = SingleStemInk.supportsContact(labels, ink, w, h, p, gap)
                        ? 35 * n : (focus >= 0 ? 24 : 22) * n;
                int first = limit, second = first, source = -1;
                for (var sample : samples) {
                    int error = 0;
                    for (int j = 0; j < n && error < second; j++)
                        error += Math.abs((patch[j] & 255) - (sample.tone[j] & 255));
                    if (error < first) {
                        second = first;
                        first = error;
                        source = sample.center;
                    } else if (error < second) second = error;
                }
                if (second >= limit) continue;
                int j = matches.size() - 1;
                for (; j >= 0; j--) {
                    int q = matches.get(j).center;
                    if (Math.abs(q / w - y) < gap && Math.abs(q % w - p % w) < gap) break;
                }
                if (j < 0) matches.add(new Match(p, source, second));
                else if (second < matches.get(j).error) matches.set(j, new Match(p, source, second));
                if (matches.size() > 128) return false;
            }
        }
        return true;
    }

    // A lost side of a head can leave a small labelled rim. Require it to sit
    // inside the template footprint and leave every labelled pixel untouched.
    private static boolean unclaimedOrFragment(byte[] labels, Match match, int w, float gap) {
        int r = Math.round(.84f * gap), count = 0, aligned = 0, adjacent = 0;
        for (int y = -r; y <= r; y++) {
            for (int x = -r; x <= r; x++) {
                int offset = y * w + x;
                if (labels[match.center + offset] != OmrMeasurePostProcessor.NOTEHEAD) continue;
                if (++count > .36f * gap * gap) return false;
                int p = match.source + offset;
                if (labels[p] == OmrMeasurePostProcessor.NOTEHEAD) aligned++;
                else if (labels[p - 1] == OmrMeasurePostProcessor.NOTEHEAD
                        || labels[p + 1] == OmrMeasurePostProcessor.NOTEHEAD
                        || labels[p - w] == OmrMeasurePostProcessor.NOTEHEAD
                        || labels[p + w] == OmrMeasurePostProcessor.NOTEHEAD) adjacent++;
            }
        }
        // Separate raster rounding can move a thin rim by one pixel. Always
        // require direct overlap too, so a neighboring glyph cannot qualify.
        return count == 0 || aligned >= .25f * count && aligned + adjacent >= .55f * count;
    }

    // A negative position requests a page search. Isolated cores always require
    // their own matching print and stem, regardless of how many were detected.
    private static int[] coreRegion(byte[] labels, byte[] ink, int w, int h, float gap) {
        int step = Math.max(2, Math.round(.30f * gap));
        int u = Math.round(.22f * gap), v = u * w;
        int first = -1, second = -1;
        for (int y = u; y < h - u; y += step) {
            for (int x = u; x < w - u; x += step) {
                int p = y * w + x;
                if (labels[p] != 0 || (ink[p] & 255) >= 135
                        || labels[p - u] != 0 || labels[p + u] != 0
                        || labels[p - v] != 0 || labels[p + v] != 0
                        || (ink[p - u] & 255) >= 155 || (ink[p + u] & 255) >= 155
                        || (ink[p - v] & 255) >= 155 || (ink[p + v] & 255) >= 155) continue;
                if (first < 0) first = p;
                else if (Math.abs(first % w - x) >= gap || Math.abs(first / w - y) >= gap) {
                    if (second < 0) second = p;
                    else if (Math.abs(second % w - x) >= gap || Math.abs(second / w - y) >= gap)
                        return new int[] {-1};
                }
            }
        }
        if (first < 0) return null;
        return second < 0 ? new int[] {first} : new int[] {first, second};
    }

    private static boolean claimed(byte[] labels, int center, int width, int radius) {
        for (int y = -radius; y <= radius; y++)
            for (int x = -radius; x <= radius; x++)
                if (labels[center + y * width + x] == OmrMeasurePostProcessor.NOTEHEAD) return true;
        return false;
    }

    private static List<Sample> samples(byte[] labels, byte[] ink, int w, int h, float gap, int[] offsets) {
        var found = new ArrayList<Sample>();
        var seen = new BitSet(labels.length);
        int[] queue = new int[2048];
        for (int p = 0; p < labels.length && found.size() < 160; p++) {
            if (labels[p] != OmrMeasurePostProcessor.NOTEHEAD || seen.get(p)) continue;
            int count = 1, left = w, right = 0, top = h, bottom = 0;
            long sx = 0, sy = 0;
            queue[0] = p;
            seen.set(p);
            for (int j = 0; j < count; j++) {
                int q = queue[j], x = q % w, y = q / w;
                sx += x;
                sy += y;
                left = Math.min(left, x);
                right = Math.max(right, x);
                top = Math.min(top, y);
                bottom = Math.max(bottom, y);
                if (x == 0 || x == w - 1 || y == 0 || y == h - 1) continue;
                for (int dy = -1; dy <= 1; dy++) for (int r = q + dy * w - 1; r <= q + dy * w + 1; r++) {
                    if (labels[r] != OmrMeasurePostProcessor.NOTEHEAD || seen.get(r)) continue;
                    if (count == queue.length) return List.of();
                    queue[count++] = r;
                    seen.set(r);
                }
            }
            if (count < .55f * gap * gap || count > 1.55f * gap * gap
                    || right - left + 1 <= .75f * gap || right - left + 1 >= 1.7f * gap
                    || bottom - top + 1 <= .65f * gap || bottom - top + 1 >= 1.4f * gap) continue;
            int x = Math.round((float) sx / count), y = Math.round((float) sy / count);
            if (x <= gap || y <= gap || x >= w - gap || y >= h - gap) continue;
            int center = y * w + x;
            if (labels[center] != OmrMeasurePostProcessor.NOTEHEAD || (ink[center] & 255) >= 135) continue;
            byte[] tone = new byte[offsets.length];
            for (int j = 0; j < tone.length; j++) tone[j] = ink[center + offsets[j]];
            found.add(new Sample(center, tone));
        }
        return found;
    }
}
