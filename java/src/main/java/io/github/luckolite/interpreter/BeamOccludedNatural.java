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

    // A rule through a natural's counter can close the opening while a
    // nearby stem joins its foot. Verify both bars and the surviving space
    // below the rule without treating the joined tail as the sign's width.
    static boolean ruledNatural(byte[] labels, byte[] prepared, byte[] raw, int w, int h,
            int left, int headLeft, float pitch, float gap) {
        if (labels == null || prepared == null || raw == null || raw == prepared
                || labels.length != (long) w * h || prepared.length != labels.length
                || raw.length != labels.length || !(gap >= 10 && gap <= 26)
                || !(pitch >= 1.6f * gap && pitch < h - 1.6f * gap)
                || left < 1 || headLeft >= w || headLeft-left < .65f * gap || headLeft-left > 1.5f * gap)
            return false;
        for (int a = left; a <= left + .31f * gap; a++) {
            for (int b = a + Math.round(.5f * gap); b < headLeft && b <= a + .79f * gap; b++) {
                if (headLeft - b > .48f * gap || !offsetTips(labels, prepared, raw, w, a, b, pitch, gap)) continue;
                if (ruledCounter(labels, prepared, raw, w, a, b, pitch, gap)) return true;
            }
        }
        return false;
    }

    private static boolean offsetTips(byte[] labels, byte[] gray, byte[] raw,
            int w, int a, int b, float pitch, float gap) {
        for (int sign = -1; sign <= 1; sign += 2) {
            int hits = 0;
            int start = Math.round(pitch + (sign < 0 ? -.91f : 1.25f) * gap);
            for (int y = start; y <= start + .24f * gap; y++) {
                int ink = y * w + (sign < 0 ? a : b), clear = y * w + (sign < 0 ? b : a);
                if (labels[ink] == OmrMeasurePostProcessor.CLEF_OR_KEY
                        && labels[clear] != OmrMeasurePostProcessor.CLEF_OR_KEY
                        && (gray[ink] & 255) < 145 && (gray[clear] & 255) - (gray[ink] & 255) > 56
                        && (raw[clear] & 255) - (raw[ink] & 255) > 26) hits++;
            }
            if (hits < .14f * gap) return false;
        }
        return true;
    }

    private static boolean ruledCounter(byte[] labels, byte[] gray, byte[] raw,
            int w, int a, int b, float pitch, float gap) {
        int upper = 0, lower = 0, open = 0, poles = 0;
        boolean crossed = false;
        for (int y = Math.round(pitch - .64f * gap); y <= pitch + .9f * gap; y++) {
            int row = y * w, filled = 0;
            for (int x = a; x <= b; x++) {
                int i = row + x;
                if (labels[i] == OmrMeasurePostProcessor.CLEF_OR_KEY && (gray[i] & 255) < 155
                        && (raw[i] & 255) < 162) filled++;
            }
            if (signInk(labels, row + a)
                    && signInk(labels, row + b)) poles++;
            if (Math.abs(y-pitch) <= .15f * gap && filled >= (b - a + 1) * .85f) crossed = true;
            if (filled >= (b - a + 1) * .86f) {
                if (y < pitch - .08f * gap) upper++;
                if (y > pitch + .33f * gap) lower++;
            }
            if (y <= pitch + .06f * gap || y >= pitch + .42f * gap) continue;
            int mid = row + (a + b) / 2;
            if (labels[mid] != OmrMeasurePostProcessor.CLEF_OR_KEY
                    && (gray[mid] & 255) - Math.max(gray[row + a] & 255, gray[row + b] & 255) > 58
                    && (raw[mid] & 255) - Math.max(raw[row + a] & 255, raw[row + b] & 255) > 26) open++;
        }
        return crossed && poles >= 1.14f * gap && upper >= .2f * gap && lower >= .2f * gap && open >= .12f * gap;
    }

    private static boolean signInk(byte[] labels, int i) {
        return labels[i] == OmrMeasurePostProcessor.CLEF_OR_KEY
                || labels[i - 1] == OmrMeasurePostProcessor.CLEF_OR_KEY
                || labels[i + 1] == OmrMeasurePostProcessor.CLEF_OR_KEY;
    }

    // When the natural touches a downstem its mask can be as wide as a sharp.
    // Locate both offset tips inside the sign instead of using the mask's right edge.
    static boolean joinedNatural(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            int left, int head, float y, float gap) {
        if (labels == null || gray == null || raw == null || gray == raw
                || labels.length != (long) w * h || gray.length != labels.length || raw.length != labels.length
                || !(gap >= 10 && gap <= 26 && y >= gap * 1.6f && y < h - 1.6f * gap)
                || left < 1 || head >= w || head - left < gap * .88f || head - left > gap * 1.3f) return false;
        for (int a = left; a <= left + gap * .26f; a++)
            for (int b = a + Math.round(gap * .48f); b <= a + gap * .72f && b <= head - gap * .22f; b++) {
                if (head - b > gap * .5f) continue;
                if (joinedPoles(labels, gray, w, a, b, y, gap)
                        && joinedPoles(labels, raw, w, a, b, y, gap)) return true;
            }
        return false;
    }

    private static boolean joinedPoles(byte[] labels, byte[] ink, int w, int a, int b, float y, float gap) {
        for (int sign = -1; sign <= 1; sign += 2) {
            int longPole = sign < 0 ? a : b, shortPole = sign < 0 ? b : a;
            int tips = 0, bars = 0;
            for (int i = 0; i < 6; i++) {
                int row = Math.round(y + sign * gap * (1.18f + i * .04f)) * w;
                int dark = ink[row + longPole] & 255;
                if (signInk(labels, row + longPole) && dark < 140
                        && (ink[row + shortPole] & 255) > dark + 65) tips++;
                row = Math.round(y + sign * gap * (.28f + i * .06f)) * w;
                int hits = 0;
                for (int x = a; x <= b; x++) if ((ink[row+x] & 255) < 135) hits++;
                if (hits >= (b - a + 1) * .84f) bars++;
            }
            if (tips < 4 || bars < 3) return false;
        }
        return true;
    }

    // A staff rule can join the preceding rest to the sign. Anchor the
    // two poles to the head, using the glyph height to refine their center.
    static boolean widenedNatural(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            int right, int top, int bottom, int head, float y, float gap) {
        float mid = (top + bottom) * .5f;
        return head > right && head - right <= .30f * gap && Math.abs(mid - y) <= gap * .24f
                && joinedNatural(labels, gray, raw, w, h, head - Math.round(1.1f * gap),
                        head, (mid + y) * .5f, gap);
    }
}
