// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Staff-local raw candidates; the full crossed ring and four holes must verify a coda. */
final class NavigationCodaGlyphs {
    static final float MAX_LABELLED_STAFF_DISTANCE = 8f;
    static final float MAX_PAIRED_STAFF_DISTANCE = 11f;

    private NavigationCodaGlyphs() {}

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
        var components = new PrintedInkComponents();
        var detail = new PrintedInkComponents();
        boolean paired = source != null && source != gray && source.length == gray.length;
        int[] levels = paired ? new int[]{80, 140, 58, 65} : new int[]{80, 140};
        for (var staff : staffs) {
            float gap = staff.gap();
            if (gap < 5 || !Float.isFinite(gap)) continue;
            int top = Math.max(0, Math.round(staff.top() - gap * 14));
            int ordinary = Math.min(height - 1, Math.round(staff.top() - gap * .5f));
            for (int level : levels) {
                // The darker pass can prove a full ring whose bottom stroke meets the top rail.
                int bottom = level >= 80 ? ordinary : Math.min(height - 1, Math.round(staff.top() + gap * .6f));
                if (bottom <= top) continue;
                if (level == 140 && !hasIntermediateInk(gray, top * width, (bottom + 1) * width))
                    continue;
                components.scan(gray, width, 0, top, width, bottom + 1, level, (l, t, endX, endY, count) -> {
                    int r = endX - 1, b = endY - 1, w = endX - l, h = endY - t;
                    boolean clipped = b == bottom && (level >= 80 || b < staff.top());
                    // A Coda arm may continue down into the barline. The ordinary
                    // band can separate that tail while retaining the entire ring.
                    boolean croppedAboveRule = paired && clipped && b == ordinary;
                    if (t == top || clipped && !croppedAboveRule
                            || staff.top() - b > gap * MAX_PAIRED_STAFF_DISTANCE || !CodaGlyphInk.fits(w, h, gap))
                        return true;
                    boolean ordinaryMatch = level >= 80 && !clipped
                            && CodaGlyphInk.matches(gray, width, height, l, t, r, b, gap);
                    if (!ordinaryMatch && (!paired || !adaptive(gray, width, height, l, t, r, b, gap)
                            || !sourceOutline(source, width, height, l, t, r, b, gap))) {
                        if (!paired || level != 140 || clipped || w > 48 || h > 48
                                || count * 5 < w * h || count * 4 > w * h * 3) return true;
                        // The dark pass can split a faint cross, while the lighter
                        // pass includes its halo. Rebox the same component locally.
                        int[] box = new int[4];
                        if (detail.scan(gray, width, l, t, endX, endY, 100, (x, y, right, bottomY, pixels) -> {
                            if (right - x < .8f * w || bottomY - y < .8f * h || pixels * 2 < count
                                    || right - x == w && bottomY - y == h
                                    || !CodaGlyphInk.fits(right - x, bottomY - y, gap)
                                    || !adaptive(gray, width, height, x, y, right - 1, bottomY - 1, gap)
                                    || !sourceOutline(source, width, height, x, y, right - 1, bottomY - 1, gap))
                                return true;
                            box[0] = x;
                            box[1] = y;
                            box[2] = right - 1;
                            box[3] = bottomY - 1;
                            return false;
                        })) return true;
                        l = box[0];
                        t = box[1];
                        r = box[2];
                        b = box[3];
                    }
                    float cx = (l + r) * .5f / width, cy = (t + b) * .5f / height;
                    for (var prior : result) {
                        float priorY = (prior.top() + prior.bottom()) * .5f;
                        if (Math.abs(prior.centerX() - cx) * width < gap
                                && Math.abs(priorY - cy) * height < gap) return true;
                    }
                    result.add(new ScoreNavigationDetector.Glyph(
                            ScorePlaybackDirection.Kind.CODA, cx, t / (float) height, b / (float) height));
                    return true;
                });
            }
        }
        return List.copyOf(result);
    }

    // A tilted system can crop the sign or merge its lower arm with the
    // barline. Only an otherwise complete return instruction needs this pass.
    static int barlineTrigger(byte[] gray, byte[] source, int width, int height,
            List<PlayingTechniqueDetector.Staff> staffs, List<MeasureRegion> measures,
            int origin, int boundary) {
        if (gray == null || source == null || source == gray || width <= 0 || height <= 0
                || gray.length != (long) width * height || source.length != gray.length
                || origin < 0 || boundary > measures.size()) return -1;
        var components = new PrintedInkComponents();
        int found = -1;
        for (int i = origin + 1; i < boundary; i++) {
            var before = measures.get(i - 1);
            var after = measures.get(i);
            float top = Math.max(before.top(), after.top()), bottom = Math.min(before.bottom(), after.bottom());
            float left = before.right() * width, right = after.left() * width;
            if (!(top < bottom && left <= right)) continue;
            for (var staff : staffs) {
                float gap = staff.gap(), center = (staff.top() + staff.bottom()) * .5f;
                if (!(gap >= 5 && center >= top * height && center <= bottom * height
                        && center >= 6 * gap && center < height - 6 * gap && right - left <= 2 * gap + .5f)) continue;
                int x = Math.round((left + right) * .5f), radius = Math.round(gap * 1.5f);
                if (x < radius || x + radius >= width) continue;
                int a = CaptionedRepeatEdge.rowCenter(gray, width, center, gap, x - radius, x + radius);
                int b = CaptionedRepeatEdge.rowCenter(source, width, center, gap, x - radius, x + radius);
                if (a < 0 || b < 0 || Math.abs(a - b) > gap * .25f) continue;
                int crop = Math.round(Math.min(a, b) - gap * 2.5f);
                int from = Math.max(0, Math.round(crop - 6 * gap));
                int start = Math.max(0, Math.round(left - 3 * gap));
                int end = Math.min(width, Math.round(right + 3 * gap));
                for (int level : new int[]{80, 140}) {
                    boolean clear = components.scan(gray, width, start, from, end, crop + 1, level,
                            (l, t, r, y, count) -> {
                                float cx = (l + r - 1) * .5f;
                                // Both sides of the shared edge round to raster pixels.
                                return cx < left - .5f || cx > right + .5f || t <= from || l <= start || r >= end
                                        || !CodaGlyphInk.fits(r - l, y - t, gap)
                                        || !adaptive(gray, width, height, l, t, r - 1, y - 1, gap)
                                        || !sourceOutline(source, width, height, l, t, r - 1, y - 1, gap);
                            });
                    if (clear) continue;
                    if (found >= 0 && found != i) return -1;
                    found = i;
                    break;
                }
            }
        }
        return found;
    }

    private static boolean adaptive(byte[] ink, int width, int height,
            int left, int top, int right, int bottom, float gap) {
        for (int level : new int[]{52, 55, 61, 64, 70, 79, 94, 109, 124, 139, 154}) {
            if (CodaGlyphInk.matches(ink, width, height, left, top, right, bottom, gap, level)) return true;
        }
        return false;
    }

    private static boolean sourceOutline(byte[] ink, int width, int height,
            int left, int top, int right, int bottom, float gap) {
        // The original and normalized photographs can expose slightly different glyph edges.
        for (int dx = -1; dx <= 1; dx++)
            for (int dyTop = -2; dyTop <= 1; dyTop++)
                for (int dyBottom = -1; dyBottom <= 1; dyBottom++)
                    if (adaptive(ink, width, height, left + dx, top + dyTop, right + dx, bottom + dyBottom, gap))
                        return true;
        return false;
    }

    private static boolean hasIntermediateInk(byte[] gray, int start, int end) {
        for (int p = start; p < end; p++) {
            int tone = gray[p] & 255;
            if (tone > 80 && tone <= 140) return true;
        }
        return false;
    }

    static ScoreNavigationDetector.Glyph suffix(byte[] gray, byte[] source, int width, int height,
            PlayingTechniqueDetector.Word word) {
        if (gray == null || source == null || gray == source || gray.length != (long) width * height
                || source.length != gray.length) return null;
        var plain = suffix(gray, source, width, height, word, false);
        return plain != null ? plain : suffix(gray, source, width, height, word, true);
    }

    private static ScoreNavigationDetector.Glyph suffix(byte[] gray, byte[] source, int width, int height,
            PlayingTechniqueDetector.Word word, boolean adaptive) {
        float span = (word.right() - word.left()) * width;
        float rise = (word.bottom() - word.top()) * height;
        if (!(span >= 30 && span <= 512 && rise >= 12 && rise <= span * .75f)) return null;
        int left = Math.max(0, (int) (word.left() * width + span * .55f));
        int right = Math.min(width, Math.round(word.right() * width + span * .12f));
        int top = Math.max(0, (int) (word.top() * height - rise * .15f));
        int bottom = Math.min(height, Math.round(word.bottom() * height + rise * .15f));
        var components = new PrintedInkComponents();
        ScoreNavigationDetector.Glyph[] found = {null};
        for (int level = 50; level <= 170; level += 10) {
            int threshold = level;
            components.scan(gray, width, left, top, right, bottom, threshold - 1, (l, t, r, b, count) -> {
                if (l <= left || t <= top || r >= right || b >= bottom
                        || r - l < span * .14f || r - l > span * .35f
                        || b - t < rise * .28f || b - t > rise * 1.1f) return true;
                float gap = span / 9;
                // A one-pixel vertical phase change can preserve a thin counter
                // after deskew. Both exposures must support the same registration.
                for (int offset : new int[]{0, -1, 1}) {
                    int y = t + offset, end = b - 1 + offset;
                    // A displaced sign may belong to a tilted system. Let the
                    // rail-based reader resolve it rather than masking that retry.
                    if (adaptive && Math.abs((word.top() + word.bottom()) * height - y - end) > end - y)
                        continue;
                    if (!inlineOutline(gray, width, height, l, y, r - 1, end, gap, adaptive)
                            || !inlineOutline(source, width, height, l, y, r - 1, end, gap, adaptive)) continue;
                    found[0] = new ScoreNavigationDetector.Glyph(ScorePlaybackDirection.Kind.CODA,
                            (l + r - 1) * .5f / width, y / (float) height, end / (float) height);
                    return false;
                }
                return true;
            });
            if (found[0] != null) return found[0];
        }
        return null;
    }

    // Never reinterpret a side label spanning one staff as an overhead
    // instruction on the next staff when the optical proof is incomplete.
    static final int UNBOUND_OPENING = -2;

    // Check beside the opening clef. A rising or falling system can place the
    // caption directly above a different staff in the page-wide coordinates.
    static int captionedStart(byte[] gray, byte[] source, int width, int height,
            List<MeasureRegion> measures, float right, float top, float bottom,
            List<ScoreNavigationDetector.Glyph> marks) {
        if (gray == null || source == null || gray == source || gray.length != (long) width * height
                || gray.length != source.length) return -1;
        float textGap = (bottom - top) * height / 3.5f;
        float y = (bottom + top) * height * .5f;
        if (!(textGap >= 6 && textGap <= 48)) return -1;
        float signGap = textGap;
        boolean overlaps = false;
        int found = -1;
        ScoreNavigationDetector.Glyph sign = null;
        for (int i = 0; i < measures.size(); i++) {
            var bar = measures.get(i);
            if (i > 0 && measures.get(i - 1).left() <= bar.left()) continue;
            if (y < bar.top() * height || y > bar.bottom() * height) continue;
            // A caption box can include the adjacent clef. Its height then
            // measures the header, not the type. Use the opening's geometry
            // only as a search hint, still requiring both rails and ring.
            boolean tall = bottom - top > (bar.bottom() - bar.top()) * .5f;
            float gap = (bar.bottom() - bar.top()) * height / 8.2f;
            if (!tall && Math.abs(gap - textGap) > textGap * .25f) gap = textGap;
            float at = tall ? (bar.top() + bar.bottom()) * height * .5f : y;
            if (!(gap >= 6 && gap <= 48 && at > 6 * gap && at < height - 6 * gap)) continue;
            float space = (bar.left() - right) * width;
            int x = Math.round(bar.left() * width), radius = Math.round(gap * 1.4f);
            if (space < gap * 3 || space > gap * 11
                    || x < 4 * gap || x + 2 * gap >= width) continue;
            if (tall && top * height <= at && bottom * height >= at) overlaps = true;
            int a = CaptionedRepeatEdge.rowCenter(gray, width, at, gap, x - radius, x + radius);
            int b = CaptionedRepeatEdge.rowCenter(source, width, at, gap, x - radius, x + radius);
            if (a < 0 || b < 0 || Math.abs(a - b) > gap * .25f || Math.abs(a - at) > gap * 1.5f) continue;
            int center = Math.round((a + b) * .5f);
            if (tall && (center < top * height || center > bottom * height)) continue;
            var glyph = openingSign(gray, source, width, height, x, center, gap);
            if (glyph == null) continue;
            if (found >= 0) return overlaps ? UNBOUND_OPENING : -1;
            found = i;
            sign = glyph;
            signGap = gap;
        }
        if (sign != null) {
            var owner = sign;
            float gap = signGap;
            marks.removeIf(mark -> mark.kind() == ScorePlaybackDirection.Kind.CODA
                    && Math.abs(mark.centerX() - owner.centerX()) * width <= gap * .5f
                    && mark.bottom() >= owner.top() && mark.top() <= owner.bottom());
        }
        return found < 0 && overlaps ? UNBOUND_OPENING : found;
    }

    private static ScoreNavigationDetector.Glyph openingSign(byte[] gray, byte[] source, int w, int h,
            int x, int center, float gap) {
        int left = Math.round(x - gap * 4), right = Math.round(x + gap * 1.5f);
        int top = Math.max(0, Math.round(center - 7 * gap)), bottom = Math.round(center - gap * 1.35f);
        var components = new PrintedInkComponents();
        ScoreNavigationDetector.Glyph[] found = {null};
        for (int threshold = 80; threshold <= 180; threshold += 20) {
            components.scan(gray, w, left, top, right, bottom, threshold, (l, t, r, b, count) -> {
                if (l == left || t == top || r == right || b == bottom
                        || Math.abs((l + r - 1) * .5f - x + gap) > 1.25f * gap
                        || !CodaGlyphInk.fits(r - l, b - t, gap)) return true;
                if (!adaptive(gray, w, h, l, t, r - 1, b - 1, gap)
                        || !sourceOutline(source, w, h, l, t, r - 1, b - 1, gap)) return true;
                found[0] = new ScoreNavigationDetector.Glyph(ScorePlaybackDirection.Kind.CODA,
                        (l + r - 1) * .5f / w, t / (float) h, (b - 1f) / h);
                return false;
            });
            if (found[0] != null) break;
        }
        return found[0];
    }

    static ScoreNavigationDetector.Glyph tiltedSuffix(byte[] gray, byte[] source, int width, int height,
            PlayingTechniqueDetector.Word word, List<MeasureRegion> measures, int boundary) {
        if (gray == null || source == null || gray == source || width < 1 || height < 1
                || gray.length != (long) width * height || source.length != gray.length
                || boundary < 3 || boundary > measures.size()) return null;
        var end = measures.get(boundary - 1);
        var before = measures.get(boundary - 2);
        var start = measures.get(boundary - 3);
        if (start.right() > before.left() || before.right() > end.left()) return null;
        float dx = (end.left() + end.right() - start.left() - start.right()) * width;
        float dy = (end.top() + end.bottom() - start.top() - start.bottom()) * height;
        float slope = dy / dx;
        if (!(Math.abs(slope) >= .08f && Math.abs(slope) <= .4f)) return null;
        int w = Math.round((word.right() - word.left()) * width);
        int h = Math.round((word.bottom() - word.top()) * height);
        if (w < 30 || w > 512 || h < 12 || h > w * .75f) return null;
        float cx = Math.round(word.left() * width) + w * .5f;
        float cy = Math.round(word.top() * height) + h * .5f;
        float cos = (float) (1 / Math.sqrt(1 + slope * slope)), sin = slope * cos;
        byte[] prepared = rotate(gray, width, height, w, h, cx, cy, cos, sin);
        if (prepared == null) return null;
        byte[] original = rotate(source, width, height, w, h, cx, cy, cos, sin);
        var sign = suffix(prepared, original, w, h, new PlayingTechniqueDetector.Word(word.text(), 0, 0, 1, 1));
        if (sign == null) return null;
        float u = (sign.centerX() - .5f) * w;
        float v = (sign.top() + sign.bottom() - 1) * .5f * h;
        float x = cx + cos * u - sin * v, y = cy + sin * u + cos * v;
        float radius = (sign.bottom() - sign.top()) * h * .5f;
        return new ScoreNavigationDetector.Glyph(ScorePlaybackDirection.Kind.CODA, x / width,
                (y - radius) / height, (y + radius) / height);
    }

    private static byte[] rotate(byte[] plane, int width, int height, int w, int h,
            float cx, float cy, float cos, float sin) {
        byte[] patch = new byte[w * h];
        for (int y = 0; y < h; y++) {
            float v = y - h * .5f;
            for (int x = 0; x < w; x++) {
                float u = x - w * .5f;
                float px = cx + cos * u - sin * v, py = cy + sin * u + cos * v;
                if (!(px >= 0 && py >= 0 && px < width - 1 && py < height - 1)) return null;
                int at = (int) py * width + (int) px;
                float fx = px - (int) px, fy = py - (int) py;
                float a = (plane[at] & 255) * (1 - fx) + (plane[at + 1] & 255) * fx;
                float b = (plane[at + width] & 255) * (1 - fx) + (plane[at + width + 1] & 255) * fx;
                patch[y * w + x] = (byte) Math.round(a * (1 - fy) + b * fy);
            }
        }
        return patch;
    }

    private static boolean inlineOutline(byte[] ink, int width, int height, int l, int t, int r, int b, float gap, boolean adaptive) {
        if (adaptive) {
            // A heavy stroke can shade the two adjacent counters unevenly.
            // Adjust local paper contrast only on a small unresolved suffix.
            int w = r - l + 1, h = b - t + 1;
            if (w < 14 || w > 36 || h < 14 || h > 36 || t < 0 || b >= height) return false;
            int radius = Math.min(2, Math.round(Math.min(w, h) / 14f));
            byte[] patch = new byte[w * h];
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int sum = 0, count = 0;
                    for (int j = Math.max(0, y - radius); j <= Math.min(h - 1, y + radius); j++) {
                        for (int i = Math.max(0, x - radius); i <= Math.min(w - 1, x + radius); i++) {
                            sum += ink[(t + j) * width + l + i] & 255;
                            count++;
                        }
                    }
                    int value = ink[(t + y) * width + l + x] & 255;
                    int adjusted = value - (sum / count - 128) * (radius + 2) / 5;
                    patch[y * w + x] = (byte) Math.max(0, Math.min(255, adjusted));
                }
            }
            for (int cut = 40; cut <= 180; cut += 2)
                if (CodaGlyphInk.matches(patch, w, h, 0, 0, w - 1, h - 1, gap, cut, true)) return true;
            return false;
        }
        for (int cut = 40; cut <= 180; cut += 3)
            if (CodaGlyphInk.matches(ink, width, height, l, t, r, b, gap, cut, true)) return true;
        return false;
    }


}
