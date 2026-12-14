// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Uses a local vertically reflected window to read a slashed downstem flag. */
final class ShortDownstemGrace {
    private ShortDownstemGrace() {}

    static boolean proves(byte[] gray, int width, int height, float x, float y, float gap) {
        if (gap < 8 || gap > 30) return false;
        var reflected = reflect(gray, width, height, x, y, gap);
        if (reflected == null) return false;
        int proved = 0;
        for (int stem = Math.round(x - gap * .63f); stem <= Math.round(x - gap * .26f); stem++) {
            if (!shortStroke(gray, width, height, stem, y, gap, 1)) continue;
            if (reflected.count(x, y, stem, gap) >= 1)
                proved++;
        }
        return proved >= 2;
    }

    /** Agree on the same neighboring shaft columns before changing the flag count. */
    static boolean singleFlag(byte[] source, byte[] normalized, int width, int height,
            float x, float y, float gap, int direction) {
        if (gap < 8 || gap > 30 || direction != 1 && direction != -1) return false;
        var original = direction > 0 ? reflect(source, width, height, x, y, gap) : null;
        var prepared = direction > 0 ? reflect(normalized, width, height, x, y, gap) : null;
        if (direction > 0 && (original == null || prepared == null)) return false;
        int left = direction > 0 ? Math.round(x - gap * .63f) : (int) Math.floor(x + gap * .24f);
        int right = Math.round(x + gap * (direction > 0 ? -.26f : .75f));
        int single = 0, multiple = 0;
        boolean agrees = false;
        for (int stem = left; stem <= right; stem++) {
            int a = 0, b = 0;
            if (shortStroke(source, width, height, stem, y, gap, direction)
                    && shortStroke(normalized, width, height, stem, y, gap, direction)) {
                a = original == null ? upFlag(source, width, height, x, y, stem, gap)
                        : original.count(x, y, stem, gap);
                b = prepared == null ? upFlag(normalized, width, height, x, y, stem, gap)
                        : prepared.count(x, y, stem, gap);
            }
            single = a == 1 && b == 1 ? single + 1 : 0;
            multiple = a > 1 || b > 1 ? multiple + 1 : 0;
            if (multiple >= 2) return false;
            agrees |= single >= 2;
        }
        return agrees;
    }

    /** A staff rule or slash can obscure the flag at a narrow shaft's center.
     * For an untyped slashed grace, require two matching columns on the same edge. */
    static boolean singleAtUpstemEdge(byte[] source, byte[] normalized, int width, int height,
            float x, float y, float gap) {
        if (gap < 10 || gap > 30) return false;
        int left = Math.round(x + gap * .18f), right = Math.round(x + gap * .45f);
        int shaft = -1;
        for (int stem = left; stem <= right; stem++) {
            if (!shortStroke(source, width, height, stem, y, gap, -1)
                    || !shortStroke(normalized, width, height, stem, y, gap, -1)) continue;
            if (SlashedGraceFlagInk.count(source, width, height, x, y, stem, gap) == 0
                    && SlashedGraceFlagInk.count(normalized, width, height, x, y, stem, gap) == 0)
                continue;
            if (shaft >= 0) return false; // Only a one-column root is ambiguous.
            shaft = stem;
        }
        if (shaft < 0) return false;
        return pairedSingle(source, normalized, width, height, x, y, gap, shaft - 2)
                || pairedSingle(source, normalized, width, height, x, y, gap, shaft + 1);
    }

    private static boolean pairedSingle(byte[] source, byte[] normalized, int width, int height,
            float x, float y, float gap, int left) {
        for (int edge = left; edge <= left + 1; edge++) {
            if (SlashedGraceFlagInk.count(source, width, height, x, y, edge, gap) != 1
                    || SlashedGraceFlagInk.count(normalized, width, height, x, y, edge, gap) != 1)
                return false;
        }
        return true;
    }

    private record ReflectedFlagWindow(byte[] gray, int width, int height, int left, int bottom) {
        int count(float x, float y, int stem, float gap) {
            return SlashedGraceFlagInk.count(gray, width, height, x - left, bottom - y, stem - left, gap);
        }
    }

    private static ReflectedFlagWindow reflect(byte[] gray, int width, int height, float x, float y, float gap) {
        int left = Math.max(0, Math.round(x - 3.6f * gap));
        int right = Math.min(width - 1, Math.round(x + 3.3f * gap));
        int top = Math.max(0, Math.round(y - gap));
        int bottom = Math.min(height - 1, Math.round(y + 3.8f * gap));
        int w = right - left + 1, h = bottom - top + 1;
        if (w < 4 * gap || h < 3.5f * gap) return null;
        byte[] reflected = new byte[w * h];
        for (int row = top; row <= bottom; row++)
            System.arraycopy(gray, row * width + left, reflected, (bottom - row) * w, w);
        return new ReflectedFlagWindow(reflected, w, h, left, bottom);
    }

    static boolean provesUpstem(byte[] gray, int width, int height, float x, float y, float gap) {
        if (gap < 8 || gap > 30) return false;
        for (int stem = (int) Math.floor(x + gap * .24f); stem <= Math.round(x + gap * .75f); stem++) {
            if (shortStroke(gray, width, height, stem, y, gap, -1)
                    && upFlag(gray, width, height, x, y, stem, gap) == 1)
                return true;
        }
        return false;
    }

    /** Two separate descending flag roots and no crossing stroke on a short upstem. */
    static boolean unslashedDoubleUpFlags(
            byte[] gray, int width, int height, float x, float y, float gap) {
        if (gray == null || gap < 9 || gap > 28) return false;
        for (int stem = (int) Math.floor(x + gap * .24f); stem <= Math.round(x + gap * .75f); stem++) {
            if (shortStroke(gray, width, height, stem, y, gap, -1)
                    && (doubleNearRoots(gray, width, height, stem, y, gap)
                        || doubleNearRoots(gray, width, height, stem - Math.max(1, Math.round(gap * .12f)), y, gap))
                    && !SlashedGraceFlagInk.crossesUpstem(
                            gray, width, height, stem, Math.round(y - gap * 2.8f), y, gap)) return true;
        }
        return false;
    }

    private static boolean doubleNearRoots(
            byte[] gray, int width, int height, int stem, float headY, float gap) {
        int left = stem + Math.max(2, Math.round(gap * .18f));
        int right = stem + Math.max(5, Math.round(gap * .48f));
        int top = Math.round(headY - gap * 2.38f);
        int bottom = Math.round(headY - gap * .82f);
        int last = bottom + Math.round((right - left) * 1.5f);
        if (stem < gap * 2.2f || stem + gap * 2.2f >= width
                || top < 1 || last >= height - 1) return false;
        boolean[] rules = new boolean[last - top + 1];
        for (int row = top; row <= last; row++)
            rules[row - top] = FlagRootStaffRule.matches(gray, width, height, row, stem, gap, 135);
        int bands = 0, start = -1, previous = -1, firstCenter = -1;
        for (int y = top; y <= bottom + 1; y++) {
            boolean root = false;
            if (y <= bottom) {
                for (float slope : DOUBLE_FLAG_SLOPES) {
                    int hits = 0;
                    for (int x = left; x <= right; x++) {
                        int row = y + Math.round((x - left) * slope);
                        if (!rules[row - top] && (gray[row * width + x] & 255) < 135) hits++;
                    }
                    if (hits >= right - left) { root = true; break; }
                }
            }
            if (root) {
                if (start < 0) start = y;
                previous = y;
            } else if (start >= 0) {
                int size = previous - start + 1;
                if (size >= 2) {
                    if (size > gap * .44f || ++bands > 2) return false;
                    int center = (start + previous) / 2;
                    if (bands == 1) firstCenter = center;
                    else if (center - firstCenter < gap * .32f || center - firstCenter > gap * .75f)
                        return false;
                }
                start = -1;
            }
        }
        return bands == 2;
    }

    private static final float[] DOUBLE_FLAG_SLOPES = {.5f, .75f, 1f, 1.25f, 1.5f};

    static int upFlag(byte[] gray, int width, int height, float x, float y, int stem, float gap) {
        int physical = SlashedGraceFlagInk.count(gray, width, height, x, y, stem, gap);
        if (physical != 0) return physical;
        // The adjacent inner edge can expose the returning flag when antialiasing moves
        // its first independent column. The caller already proved this printed shaft.
        return SlashedGraceFlagInk.count(gray, width, height, x, y, stem - 1, gap) == 1 ? 1 : 0;
    }

    private static boolean shortStroke(byte[] gray, int w, int h, int x, float y, float gap, int direction) {
        int origin = Math.round(y);
        int last = (int) (gap * 3.2f);
        int far = origin + direction * last;
        if (x < 2 || x + 2 >= w || Math.min(origin, far) < 1 || Math.max(origin, far) + 1 >= h)
            return false;
        int ink = 0, furthest = 0;
        for (int d = Math.round(gap * .47f); d <= last; d++) {
            int row = origin + direction * d;
            if ((gray[row * w + x] & 255) >= 160
                    || (gray[row * w + x - 1] & 255) >= 175
                            && (gray[row * w + x + 1] & 255) >= 175) continue;
            // A lone staff line does not lengthen the shaft.
            if ((gray[(row - 1) * w + x] & 255) >= 170
                    || (gray[(row + 1) * w + x] & 255) >= 170) continue;
            if (Math.abs(row - y) > gap * 2.2f
                    && FlagRootStaffRule.matches(gray, w, h, row, x, gap, 150)) continue;
            ink++;
            furthest = d;
        }
        return ink >= gap * .70f && furthest >= gap * 1.36f && furthest <= gap * 2.23f;
    }
}
