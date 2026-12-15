// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Reads the asymmetric lower natural when a verified beam obscures its upper crossbar. */
final class BeamOccludedNatural {
    private BeamOccludedNatural() {}

    static boolean matches(
            byte[] gray,
            int width,
            int height,
            int seedLeft,
            int seedRight,
            float pitchY,
            float gap) {
        return matches(gray, width, height, seedLeft, seedRight, pitchY, gap, false);
    }

    static boolean matchesBesidePriorNote(byte[] gray, int width, int height,
            int seedLeft, int seedRight, float pitchY, float gap) {
        return matches(gray, width, height, seedLeft, seedRight, pitchY, gap, true);
    }

    private static boolean matches(byte[] gray, int width, int height,
            int seedLeft, int seedRight, float pitchY, float gap, boolean besidePrior) {
        if (gray == null || gray.length != width * height || gap < 6) return false;
        for (int left = Math.max(0, seedLeft - 2); left <= seedLeft + 2; left++)
            for (int right = seedRight - 2; right <= Math.min(width - 1, seedRight + 2); right++) {
                if (right - left < gap * .3f || right - left > gap * .85f) continue;
                for (int bottom = Math.round(pitchY + gap * .85f);
                        bottom <= Math.round(pitchY + gap * 1.5f);
                        bottom++)
                    for (int bridge = Math.round(pitchY + gap * .3f);
                            bridge <= Math.round(pitchY + gap * .8f);
                            bridge++) {
                        if (bottom - bridge < gap * .45f
                                || bottom - bridge > gap * .95f
                                || bridge - gap * 2 < 0
                                || bottom + gap * .35f >= height) continue;
                        if (!vertical(gray, width, left, Math.round(bridge - gap * 2), bridge, .9f)
                                || !vertical(
                                        gray,
                                        width,
                                        right,
                                        Math.round(bridge - gap * 1.3f),
                                        bottom,
                                        .9f)) continue;
                        if (!paper(gray, width, left, bridge + 3, bottom, .7f)
                                || !paper(
                                        gray,
                                        width,
                                        right,
                                        bottom + 2,
                                        Math.round(bottom + gap * .3f),
                                        .7f)
                                || !paper(
                                        gray,
                                        width,
                                        (left + right) / 2,
                                        Math.round(bridge - gap * .6f),
                                        Math.round(bridge - gap * .25f),
                                        .7f)) continue;
                        boolean joined = false;
                        for (int rise = 0; rise <= Math.round(gap * .3f); rise++) {
                            int ink = 0;
                            for (int x = left; x <= right; x++) {
                                int y =
                                        Math.round(
                                                bridge
                                                        - rise
                                                                * (x - left)
                                                                / (float) (right - left));
                                if (dark(gray, width, x, y) || dark(gray, width, x, y - 1)) ink++;
                            }
                            if (ink >= (right - left + 1) * .95f) {
                                joined = true;
                                break;
                            }
                        }
                        if (joined && (besidePrior
                                ? upperBridge(gray, width, left, right, pitchY, gap)
                                : beam(gray, width, height, left, right, bridge, gap))) return true;
                    }
            }
        return false;
    }

    private static boolean upperBridge(byte[] gray, int width,
            int left, int right, float pitchY, float gap) {
        for (int y = Math.round(pitchY - gap * .82f); y <= Math.round(pitchY - gap * .30f); y++)
            for (int rise = 0; rise <= Math.round(gap * .25f); rise++) {
                int ink = 0;
                for (int x = left; x <= right; x++) {
                    int row = Math.round(y - rise * (x - left) / (float) (right - left));
                    if (dark(gray, width, x, row) || dark(gray, width, x, row - 1)) ink++;
                }
                if (ink >= (right - left + 1) * .95f) return true;
            }
        return false;
    }

    private static boolean vertical(
            byte[] gray, int width, int x, int top, int bottom, float fraction) {
        int ink = 0;
        for (int y = top; y <= bottom; y++) if (dark(gray, width, x, y)) ink++;
        return ink >= (bottom - top + 1) * fraction;
    }

    private static boolean paper(
            byte[] gray, int width, int x, int top, int bottom, float fraction) {
        if (bottom < top) return false;
        int clear = 0;
        for (int y = top; y <= bottom; y++) if (!dark(gray, width, x, y)) clear++;
        return clear >= (bottom - top + 1) * fraction;
    }

    private static boolean dark(byte[] gray, int width, int x, int y) {
        return (gray[y * width + x] & 255) < 170;
    }

    private static boolean beam(
            byte[] gray, int width, int height, int left, int right, int bridge, float gap) {
        int first = Math.round(left - gap * 2),
                last = Math.round(right + gap * 2),
                thickness = Math.max(2, Math.round(gap * .16f));
        if (first < 0 || last >= width) return false;
        for (int y = Math.round(bridge - gap * 1.6f); y <= Math.round(bridge - gap * .8f); y++)
            for (int slope = -5; slope <= 5; slope++) {
                int ink = 0;
                for (int x = first; x <= last; x++) {
                    int row = Math.round(y + (x - left) * slope * .1f);
                    if (row < 0 || row + thickness >= height) continue;
                    boolean full = true;
                    for (int dy = 0; dy < thickness; dy++)
                        if (!dark(gray, width, x, row + dy)) {
                            full = false;
                            break;
                        }
                    if (full) ink++;
                }
                if (ink >= (last - first + 1) * .95f) return true;
            }
        return false;
    }

    /** A narrow natural with faded tips still leaves opposite extensions and a clear counter. */
    static boolean fadedNatural(byte[] prepared, byte[] source, int width, int height,
            int left, int right, int top, int bottom, int headLeft, float headY, float gap, boolean onRule) {
        if (prepared == null || source == null || prepared == source || prepared.length != (long) width * height
                || source.length != prepared.length || !(gap >= 12 && gap <= 26)
                || right - left + 1 < .72f * gap || right - left + 1 > 1.04f * gap
                || bottom - top + 1 < (onRule ? 3.20f : 2.35f) * gap
                || bottom - top + 1 > (onRule ? 3.66f : 3.22f) * gap
                || headLeft - right < .10f * gap || headLeft - right > .66f * gap
                || Math.abs((top + bottom) * .5f - headY) > .25f * gap
                || left < 0 || right >= width || top < 0 || bottom >= height) return false;
        int inset = Math.round((onRule ? .12f : .16f) * gap), y = (top + bottom) / 2;
        if (y < 1.55f * gap || y + 1.55f * gap >= height) return false;
        int a = left + inset, b = right - inset;
        if (b - a < .42f * gap || b - a > .68f * gap) return false;
        return asymmetricTips(prepared, width, a, b, y, gap, onRule)
                && asymmetricTips(source, width, a, b, y, gap, onRule);
    }

    private static boolean asymmetricTips(byte[] ink, int width, int a, int b, int y, float gap, boolean onRule) {
        for (int sign : new int[] {-1, 1}) {
            int inner = Math.round((onRule ? 1.32f : sign < 0 ? 1.24f : .95f) * gap);
            int outer = Math.round((onRule ? 1.52f : sign < 0 ? 1.47f : 1.14f) * gap);
            int hits = 0;
            for (int dy = inner; dy <= outer; dy++) {
                int row = (y + sign * dy) * width;
                int stroke = row + (sign < 0 ? a : b), open = row + (sign < 0 ? b : a);
                int dark = Math.min(ink[stroke] & 255, Math.min(ink[stroke - 1] & 255, ink[stroke + 1] & 255));
                int paper = Math.min(ink[open] & 255, Math.min(ink[open - 1] & 255, ink[open + 1] & 255));
                if (dark < 190 && paper >= 193 && paper - dark >= 23) hits++;
            }
            if (hits < (outer - inner + 1) * .8f) return false;
            // A staff line alone cannot supply the full depth of either connector.
            int bands = 0;
            for (int dy = Math.round(.30f * gap); dy <= Math.round(.80f * gap); dy++) {
                int row = (y + sign * dy) * width;
                int count = 0;
                for (int x = a; x <= b; x++) if ((ink[row + x] & 255) < 155) count++;
                if (count >= (b - a + 1) * .86f) bands++;
            }
            if (bands < .27f * gap) return false;
        }
        int counter = 0;
        for (int dy = -Math.round(.22f * gap); dy <= 0; dy++) {
            int row = (y + dy) * width;
            int middle = ink[row + (a + b + 1) / 2] & 255;
            if (middle >= 185 && middle - Math.max(ink[row + a] & 255, ink[row + b] & 255) >= 22) counter++;
        }
        return counter >= (onRule ? 1 : gap * .16f);
    }
}
