// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;

/** Recovers a complete G-clef body between a proved opening rule and paired meter. */
final class OpeningTrebleInk {
    private OpeningTrebleInk() {}

    static byte[] normalize(byte[] labels, byte[] gray, int width, int height, float opening,
            PairedOpeningFourInk.Bounds meter) {
        float gap = meter.gap(), first = meter.upper();
        int left = Math.round(opening + .38f * gap), right = Math.round(meter.left() - .29f * gap);
        int top = Math.round(first - 1.95f * gap), bottom = Math.round(first + 6.35f * gap);
        int w = right - left, h = bottom - top;
        if (left < 0 || right > width || top < 0 || bottom > height || w < gap * 2.65f || w > gap * 4.1f)
            return labels;

        boolean[] ink = clefInk(gray, width, left, top, w, h, first, gap, 155);
        boolean[] seen = new boolean[ink.length];
        int[] queue = new int[ink.length];
        int[] body = largest(ink, seen, queue, w, h);
        if (body.length < gap * gap * 4f || body.length > gap * gap * 9f) return labels;
        var box = bounds(body, body.length, w, h);
        if (box.touches(w, h) || box.width() < gap * 2.3f || box.width() > gap * 3.4f
                || box.height() < gap * 5.9f || box.height() > gap * 7.7f
                || top + box.top < first - gap * 1.75f || top + box.top > first - gap * .65f
                || top + box.bottom < first + gap * 4.6f || top + box.bottom > first + gap * 5.9f)
            return labels;

        boolean[] contour = new boolean[ink.length];
        for (int i : body) contour[i] = true;
        if (!pairedCounters(contour, seen, queue, w, h, top, first, gap)) return labels;

        byte[] result = labels.clone();
        for (int i : body) result[(top + i / w) * width + left + i % w] = OmrMeasurePostProcessor.CLEF_OR_KEY;
        return result;
    }

    private static int[] largest(boolean[] ink, boolean[] seen, int[] queue, int w, int h) {
        int[] body = new int[0];
        for (int i = 0; i < ink.length; i++) {
            if (!ink[i] || seen[i]) continue;
            int size = flood(ink, seen, queue, i, w, h, true);
            if (size > body.length) body = Arrays.copyOf(queue, size);
        }
        return body;
    }

    // A narrow clef label can stop at both outside rules. Follow the printed
    // stroke outside the mask and require a crown and two distinct lower eyes.
    static Box narrowCrown(byte[] labels, byte[] gray, int width, int height,
            int x, float first, float gap, float firstNote) {
        if (gap < 9 || gap > 32 || x > width * .32f) return null;
        int left = Math.round(x - 1.4f * gap), right = Math.round(x + 2.1f * gap);
        int top = Math.round(first - 1.95f * gap), bottom = Math.round(first + 6.35f * gap);
        int w = right - left, h = bottom - top;
        if (left < 0 || right > width || top < 0 || bottom > height) return null;
        boolean[] ink = clefInk(gray, width, left, top, w, h, first, gap, 155);
        boolean[] seen = new boolean[ink.length];
        int[] queue = new int[ink.length];
        int[] body = largest(ink, seen, queue, w, h);
        if (body.length < gap * gap * 4 || body.length > gap * gap * 9) return null;
        var box = bounds(body, body.length, w, h);
        if (box.touches(w, h) || box.width() < gap * 2.1f || box.width() > gap * 3.4f
                || box.height() < gap * 5.9f || box.height() > gap * 7.7f
                || top + box.top > first - .65f * gap || top + box.bottom < first + 4.6f * gap
                || left + box.right >= firstNote) return null;
        int heads = 0, support = 0;
        Arrays.fill(ink, false);
        for (int i : body) {
            ink[i] = true;
            int label = labels[(top + i / w) * width + left + i % w];
            if (label == OmrMeasurePostProcessor.CLEF_OR_KEY) support++;
            if (label == OmrMeasurePostProcessor.NOTEHEAD && ++heads > .02f * gap * gap) return null;
        }
        if (support < gap * gap) return null;
        Arrays.fill(seen, false);
        Box crown = null, outer = null, inner = null;
        for (int i = 0; i < ink.length; i++) {
            if (ink[i] || seen[i]) continue;
            int size = flood(ink, seen, queue, i, w, h, false);
            if (size < gap * gap * .15f || size > gap * gap * .9f) continue;
            var hole = bounds(queue, size, w, h);
            if (hole.touches(w, h)) continue;
            float phase = (top + hole.centerY() - first) / gap;
            if (Math.abs(phase) < .6f && hole.width() <= gap * .65f && hole.height() >= gap) {
                if (crown != null) return null;
                crown = hole;
            }
            if (Math.abs(phase - 3) > .5f || hole.height() < gap * .5f || hole.height() > gap * 1.15f)
                continue;
            if (hole.width() >= gap * .75f && hole.width() < gap * 1.35f) outer = hole;
            if (hole.width() <= gap * .65f && hole.width() > gap * .25f) inner = hole;
        }
        if (crown == null || outer == null || inner == null
                || Math.abs(crown.centerX() - inner.centerX()) > gap * .4f
                || outer.centerX() - inner.centerX() < gap * .5f) return null;
        return new Box(left + box.left, top + box.top, left + box.right, top + box.bottom);
    }

    // A loop of the G clef can be segmented as a small note before the
    // playable region. Require the full clef contour in both exposures.
    static boolean ownsPrecedingFragment(byte[] gray, byte[] source, int width, int height,
            float x, float y, int area, float bottom, float gap, float edge) {
        if (gray == source || !(gap >= 9 && gap <= 32) || area >= .65f * gap * gap
                || x >= edge - 2.45f * gap || x <= edge - 6 * gap
                || y <= bottom - 2.1f * gap || y >= bottom - .12f * gap) return false;
        var box = new Box(Math.round(x - .7f * gap), Math.round(bottom - 6.1f * gap),
                Math.round(x + 2.45f * gap), Math.round(bottom + 2.25f * gap));
        if (box.left < 0 || box.top < 0 || box.right >= width || box.bottom >= height) return false;
        return refittedOpening(gray, source, width, height, box, bottom, gap, edge);
    }

    /** A physical staff immediately to the right can anchor a G-clef crop on a curved page. */
    static boolean refittedOpening(byte[] gray, byte[] source, int w, int h, Box glyph,
            float bottom, float scale, float firstNote) {
        if (gray == null || source == null || gray.length != (long) w * h || source.length != gray.length
                || !(scale >= 9 && scale <= 32) || glyph.right >= firstNote
                || glyph.left >= w * .27f || glyph.right - glyph.left < scale * 2
                || glyph.right - glyph.left > scale * 4.4f || glyph.bottom - glyph.top < scale * 5.2f
                || glyph.bottom - glyph.top > scale * 8.6f || firstNote - glyph.right > scale * 12
                || Math.abs((glyph.top + glyph.bottom) * .5f - (bottom - 2 * scale)) > scale * 3.7f)
            return false;
        var raw = site(source, w, h, glyph, scale);
        if (raw == null || Math.abs(raw.first() + 4 * raw.gap() - bottom) > scale * 2.5f) return false;
        var prepared = gray == source ? raw : site(gray, w, h, glyph, scale);
        if (prepared == null || Math.abs(raw.first() - prepared.first()) > scale * .22f
                || Math.abs(raw.gap() - prepared.gap()) > scale * .08f
                || Math.abs(raw.slope() - prepared.slope()) > .06f) return false;
        return readsUndottedTreble(source, w, h, glyph, raw)
                && (gray == source || readsUndottedTreble(gray, w, h, glyph, raw));
    }

    // On a curved page the header may be enlarged relative to the row.
    // Use the crown-to-tail span only as a scale seed. Both raster planes
    // must independently recover the same five rails and undotted contour.
    static boolean localOpening(byte[] gray, byte[] source, int w, int h, Box glyph,
            float bottom, float scale, float firstNote) {
        if (gray == null || source == null || gray == source || gray.length != (long) w * h
                || source.length != gray.length || !(scale >= 9 && scale <= 32)
                || glyph.left < 0 || glyph.right >= firstNote || glyph.right >= w
                || glyph.top < 0 || glyph.bottom >= h || glyph.left >= w * .27f) return false;
        float seed = (glyph.bottom - glyph.top + 1) / 8f;
        float span = glyph.right - glyph.left + 1;
        if (seed < scale || seed > scale * 1.25f || span < 2.6f * seed
                || Math.abs((glyph.top + glyph.bottom) * .5f - (bottom - 2 * scale)) > seed * 3.2f) return false;
        if (span > 4.4f * seed || firstNote - glyph.right > seed * 13) {
            if (span <= 4.4f * seed || span > 5.6f * seed || firstNote - glyph.right <= seed * 13
                    || !pairedOpeningRules(gray, source, w, glyph, seed)) return false;
        }
        // The opening vertical can merge with the left edge of the mask.
        // Leave the right edge intact, where the staff fit is measured.
        int inset = Math.max(0, Math.round(span - 3.4f * seed));
        var body = new Box(glyph.left + inset, glyph.top, glyph.right, glyph.bottom);
        var raw = site(source, w, h, body, seed);
        if (raw == null || raw.strength() < .40f || Math.abs(raw.first() + 4 * raw.gap() - bottom) > seed * 3.1f)
            return false;
        var clean = site(gray, w, h, body, seed);
        return clean != null && clean.strength() >= .40f && Math.abs(raw.first() - clean.first()) <= seed * .22f
                && Math.abs(raw.gap() - clean.gap()) <= seed * .08f && Math.abs(raw.slope() - clean.slope()) <= .06f
                && readsUndottedTreble(source, w, h, body, raw) && readsUndottedTreble(gray, w, h, body, raw);
    }

    // With a delayed lower entry, the system divider rather than the first
    // note locates the end of the header. Require a separate vertical inside
    // the left edge of the mask before stripping the merged opening rule.
    private static boolean pairedOpeningRules(byte[] gray, byte[] source, int w, Box glyph, float seed) {
        int above = glyph.top - Math.round(1.6f * seed);
        if (above < 0) return false;
        int first = glyph.top + Math.round(seed * 2.35f);
        int last = glyph.top + Math.round(seed * 5.85f);
        int separation = Math.round(seed * .5f);
        int limit = Math.min(w - 1, glyph.right + Math.round(13 * seed));
        boolean divider = false;
        for (int x = glyph.right + Math.round(2 * seed); x <= limit; x++) {
            int y = above;
            while (y <= last && (gray[y * w + x] & 255) < 155 && (source[y * w + x] & 255) < 155) y++;
            if (y > last) {
                divider = true;
                break;
            }
        }
        if (!divider) return false;
        for (int x = glyph.left; x <= glyph.left + seed; x++) {
            if (glyph.right - x > seed * 4.4f) continue;
            int supported = 0, isolated = 0;
            for (int y = first; y <= last; y++) {
                int at = y * w + x;
                if ((gray[at] & 255) < 155 && (source[at] & 255) < 155) supported++;
                int flank = at + separation;
                if ((gray[flank] & 255) > (gray[at] & 255) + 32
                        && (source[flank] & 255) > (source[at] & 255) + 32) isolated++;
            }
            if (supported >= (last - first + 1) * .95f && isolated >= (last - first + 1) * .45f)
                return true;
        }
        return false;
    }

    private record ClefSite(float first, float gap, float slope, float strength) {}

    private static ClefSite site(byte[] gray, int w, int h, Box glyph, float gap) {
        float centerX = (glyph.left + glyph.right) * .5f;
        int left = glyph.right + Math.round(.4f * gap), right = glyph.right + Math.round(4.9f * gap);
        int top = Math.round(glyph.top + gap * .56f), end = Math.round(glyph.top + gap * 7.05f);
        if (left < 0 || right >= w || top < gap * 4 || end + gap * 4 >= h) return null;
        int flank = Math.max(3, Math.round(gap * .25f)), samples = right - left + 1;
        float maxGap = gap * 1.18f;
        var projection = new int[end - top + 1];
        var fits = new java.util.ArrayList<ClefSite>();
        for (int tilt = -12; tilt <= 12; tilt++) {
            float slope = tilt * .025f;
            Arrays.fill(projection, 0);
            for (int x = left; x <= right; x++) {
                int shift = Math.round((x - centerX) * slope);
                for (int y = top, at = (top + shift) * w + x; y <= end; y++, at += w) {
                    int dark = Math.min(gray[at] & 255, Math.min(gray[at - w] & 255, gray[at + w] & 255));
                    if ((gray[at - flank * w] & 255) >= dark + 14
                            && (gray[at + flank * w] & 255) >= dark + 14) projection[y - top]++;
                }
            }
            ClefSite best = null;
            for (float localGap = gap * .82f; localGap <= maxGap; localGap += .35f) {
                for (int y = top; y <= glyph.top + gap * 2.1f; y++) {
                    int minimum = samples, sum = 0;
                    for (int rail = 0; rail < 5; rail++) {
                        int hits = projection[y - top + Math.round(rail * localGap)];
                        minimum = Math.min(minimum, hits);
                        sum += hits;
                    }
                    if (minimum < samples * .33f) continue;
                    float value = (.55f * minimum + .09f * sum) / samples;
                    if (best == null || value > best.strength()) best = new ClefSite(y, localGap, slope, value);
                }
            }
            if (best != null) fits.add(best);
        }
        ClefSite best = null;
        for (var fit : fits) if (best == null || fit.strength() > best.strength()) best = fit;
        if (best == null) return null;
        for (var fit : fits)
            if (fit.strength() >= best.strength() * .93f
                    && Math.abs(fit.first() - best.first()) > gap * .62f) return null;
        return best;
    }

    private static boolean readsUndottedTreble(byte[] gray, int w, int h, Box glyph, ClefSite phase) {
        float gap = phase.gap(), centerX = (glyph.left + glyph.right) * .5f;
        int left = glyph.left - Math.round(gap * 1.2f), top = Math.round(phase.first() - gap * 3.2f);
        int width = Math.round(gap * 12), height = Math.round(gap * 11);
        if (left < 0 || left + width > w || top < gap * 4 || top + height + gap * 4 >= h) return false;
        byte[] local = new byte[width * height];
        for (int x = 0; x < width; x++) {
            float shift = (left + x - centerX) * phase.slope();
            int row = (int) Math.floor(shift);
            float fraction = shift - row;
            for (int y = 0, at = (top + row) * w + left + x; y < height; y++, at += w)
                local[y * width + x] = (byte) Math.round((gray[at] & 255) * (1 - fraction)
                        + (gray[at + w] & 255) * fraction);
        }
        if (OctaveClefDigit.aboveAtRoundedBoundary(local, width, height, glyph.left - left,
                glyph.top - top, glyph.right - left, phase.first() - top, gap)) return false;
        int hits = 0;
        for (float fraction : new float[]{.24f, .34f, .44f}) {
            int trim = Math.round(fraction * gap);
            var mark = ChoralTreble.readTallOpening(local, width, height, glyph.left - left + trim,
                    glyph.top - top, glyph.right - left - trim, glyph.bottom - top, phase.first() - top, gap);
            if (mark != null) {
                if (mark.dots()) return false;
                hits++;
            }
        }
        return hits >= 2;
    }

    static boolean[] clefInk(byte[] gray, int width, int left, int top, int w, int h,
            float first, float gap, int grayLimit) {
        boolean[] ink = new boolean[w * h];
        int support = Math.max(2, Math.round(gap * .10f));
        for (int y = 0; y < h; y++) {
            float phase = (top + y - first) / gap;
            int rule = Math.round(phase);
            boolean atRail = rule >= 0 && rule <= 4 && Math.abs(phase - rule) <= .165f;
            for (int x = 0; x < w; x++) {
                int at = (top + y) * width + left + x;
                ink[y * w + x] = (gray[at] & 255) < grayLimit
                        && (!atRail || y >= support && y + support < h
                                && ((gray[at - support * width] & 255) < grayLimit
                                        || (gray[at + support * width] & 255) < grayLimit));
            }
        }
        return ink;
    }

    private static boolean pairedCounters(boolean[] contour, boolean[] seen, int[] queue,
            int w, int h, int top, float first, float gap) {
        Arrays.fill(seen, false);
        Box crown = null, curl = null;
        for (int i = 0; i < contour.length; i++) {
            if (contour[i] || seen[i]) continue;
            int size = flood(contour, seen, queue, i, w, h, false);
            if (size < gap * gap * .25f || size > gap * gap * 2.8f) continue;
            var hole = bounds(queue, size, w, h);
            if (hole.touches(w, h)) continue;
            float phase = (top + hole.centerY() - first) / gap;
            if (phase >= -.55f && phase <= .65f && hole.width() >= gap * .4f && hole.width() <= gap * 1.05f
                    && hole.height() >= gap * .65f && hole.height() <= gap * 1.6f) {
                if (crown != null) return false;
                crown = hole;
            }
            if (phase >= 1.75f && phase <= 3.5f && size >= gap * gap * .65f
                    && hole.width() >= gap * .85f && hole.width() <= gap * 2f
                    && hole.height() >= gap * 1.2f && hole.height() <= gap * 3.1f) {
                if (curl != null) return false;
                curl = hole;
            }
        }
        return crown != null && curl != null && crown.centerX() - curl.centerX() >= gap * .40f;
    }

    static int flood(boolean[] mask, boolean[] seen, int[] queue, int seed, int w, int h, boolean ink) {
        seen[seed] = true;
        queue[0] = seed;
        int size = 1;
        for (int at = 0; at < size; at++) {
            int x = queue[at] % w, y = queue[at] / w;
            for (int ny = Math.max(0, y - 1); ny <= Math.min(h - 1, y + 1); ny++)
                for (int nx = Math.max(0, x - 1); nx <= Math.min(w - 1, x + 1); nx++) {
                    if (!ink && nx != x && ny != y) continue;
                    int next = ny * w + nx;
                    if (!seen[next] && mask[next] == ink) {
                        seen[next] = true;
                        queue[size++] = next;
                    }
                }
        }
        return size;
    }

    record Box(int left, int top, int right, int bottom) {
        int width() { return right - left + 1; }
        int height() { return bottom - top + 1; }
        float centerX() { return (left + right) * .5f; }
        float centerY() { return (top + bottom) * .5f; }
        boolean touches(int w, int h) { return left == 0 || top == 0 || right == w - 1 || bottom == h - 1; }
    }

    static Box bounds(int[] pixels, int size, int w, int h) {
        int left = w, right = -1, top = h, bottom = -1;
        for (int i = 0; i < size; i++) {
            int x = pixels[i] % w, y = pixels[i] / w;
            left = Math.min(left, x);
            right = Math.max(right, x);
            top = Math.min(top, y);
            bottom = Math.max(bottom, y);
        }
        return new Box(left, top, right, bottom);
    }
}
