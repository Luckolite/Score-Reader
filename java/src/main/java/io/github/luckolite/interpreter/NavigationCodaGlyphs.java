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
                            || !sourceOutline(source, width, height, l, t, r, b, gap))) return true;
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
                if (!CodaGlyphInk.matches(gray, width, height, l, t, r - 1, b - 1, gap, threshold, true))
                    return true;
                for (int cut = 40; cut <= 180; cut += 5) {
                    if (!CodaGlyphInk.matches(source, width, height, l, t, r - 1, b - 1, gap, cut, true)) continue;
                    found[0] = new ScoreNavigationDetector.Glyph(ScorePlaybackDirection.Kind.CODA,
                            (l + r - 1) * .5f / width, t / (float) height, (b - 1f) / height);
                    return false;
                }
                return true;
            });
            if (found[0] != null) return found[0];
        }
        return null;
    }
}
