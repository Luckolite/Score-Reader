// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** End-of-page preview where narrow sharp strokes have been classified as heads. */
final class PairedSharpPreview {
    private PairedSharpPreview() {}

    static boolean matches(byte[] labels, byte[] gray, int width, int height, int divider, int right,
            int[] tops, int[] bottoms, float[] gaps) {
        float gap = (gaps[0] + gaps[1]) / 2;
        if (gap < 10 || gap > 38 || Math.abs(gaps[0] - gaps[1]) > gap * .1f
                || divider < gap || right >= width || tops[0] < gap * 2 || bottoms[1] + 2 * gap >= height
                || tops[1] - bottoms[0] < 3 * gap) return false;
        // At low resolution both closing strokes can fuse into one thick rule.
        int edge = -1, dense = 0;
        for (int x = Math.round(divider - gap); x <= Math.min(right, divider + gap); x++) {
            int ink = 0;
            for (int y = tops[0]; y <= bottoms[1]; y++)
                if ((gray[y * width + x] & 255) < 170) ink++;
            if (ink > (bottoms[1] - tops[0]) * .86f) {
                if (edge >= 0 && x != edge + 1) return false;
                edge = x;
                dense++;
            }
        }
        if (dense < gap * .34f || dense > gap * .8f) return false;
        int meter = -1;
        for (int x = right; x > edge + gap * 3; x--) {
            int support = 0;
            for (int i = 0; i < 2; i++) {
                int ink = 0;
                for (int y = tops[i]; y <= bottoms[i]; y++)
                    if (labels[y * width + x] == OmrMeasurePostProcessor.SYMBOL
                            && (gray[y * width + x] & 255) < 155) ink++;
                if (ink >= gap) support++;
            }
            if (support == 2) {
                meter = x - Math.round(gap * .36f);
                break;
            }
        }
        int count = Math.round(((meter - edge) / gap - 1.3f) / .75f);
        if (count < 4 || count > 7) return false;
        int weak = 0;
        float step = (meter - edge - 1.3f * gap) / count;
        for (int i = 0; i < 2; i++) {
            if (!digits(labels, gray, width, tops[i], gaps[i], meter)) return false;
            for (int n = 0; n < count; n++) {
                // F C G D A E B, one staff space lower in bass, wrapped at the octave.
                float row = (1.5f * n + i + .5f) % 3.5f - .5f;
                int x = Math.round(edge + .35f * gap + (n + .5f) * step);
                int y = Math.round(tops[i] + row * gaps[i]);
                int key = 0, upper = 0, lower = 0;
                int radius = Math.round(.28f * gap);
                for (int xx = x - radius; xx <= x + radius; xx++)
                    for (int yy = y - Math.round(.81f * gap); yy <= y + .81f * gap; yy++) {
                        int k = yy * width + xx;
                        if ((gray[k] & 255) >= 150) continue;
                        if (labels[k] == OmrMeasurePostProcessor.CLEF_OR_KEY) key++;
                        if (yy < y - gap * .08f) upper++;
                        if (yy > y + gap * .08f) lower++;
                    }
                if (key < .08f * gap * gap || Math.min(upper, lower) < .12f * gap * gap) return false;
                if (key < .25f * gap * gap && ++weak > 1) return false;
            }
            int stemInk = 0;
            for (int y = Math.round(tops[i] - 1.45f * gap); y <= bottoms[i] + 1.45f * gap; y++)
                for (int x = edge + Math.round(gap * .22f); x <= right; x++) {
                    int k = y * width + x;
                    if ((gray[k] & 255) >= 160) continue;
                    if (labels[k] == OmrMeasurePostProcessor.STEM_OR_REST && ++stemInk > gap * .8f) return false;
                    if (labels[k] != OmrMeasurePostProcessor.NOTEHEAD) continue;
                    if (Math.abs(x - meter) < gap * .68f && y >= tops[i] && y <= bottoms[i]) continue;
                    boolean owned = false;
                    for (int n = 0; n < count; n++) {
                        float row = (1.5f * n + i + .5f) % 3.5f - .5f;
                        float center = edge + .35f * gap + (n + .5f) * step;
                        if (Math.abs(x - center) <= gap * .55f && Math.abs(y - tops[i] - row * gaps[i]) <= gap)
                            owned = true;
                    }
                    if (!owned) return false;
                }
        }
        return true;
    }

    private static boolean digits(byte[] labels, byte[] gray, int width, int top, float gap, int x) {
        if (x + gap >= width) return false;
        int clear = 0;
        for (int y = Math.round(top + gap * 1.65f); y <= top + gap * 2.35f; y++) {
            int ink = 0;
            for (int xx = Math.round(x - gap * .48f); xx <= x + gap * .48f; xx++)
                if ((gray[y * width + xx] & 255) < 155) ink++;
            if (ink <= gap * .1f) clear++;
        }
        if (clear < gap * .14f) return false;
        for (int part = 0; part < 2; part++) {
            int ink = 0;
            for (int y = Math.round(top + gap * (part * 2 + .16f)); y < top + gap * (part * 2 + 1.84f); y++)
                for (int xx = Math.round(x - gap * .48f); xx <= x + gap * .48f; xx++) {
                    int k = y * width + xx;
                    if (labels[k] == OmrMeasurePostProcessor.SYMBOL && (gray[k] & 255) < 155) ink++;
                }
            if (ink < gap * gap * .45f) return false;
        }
        return true;
    }
}
