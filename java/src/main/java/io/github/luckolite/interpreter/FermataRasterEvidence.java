// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Raster shape witnesses for the dot and arch of a fermata. */
final class FermataRasterEvidence {
    private FermataRasterEvidence() {}

    /** Integer outer pixels round the dot bound outward; its proved roof remains mandatory. */
    static boolean fermataDot(int w, int h, int count, float gap) {
        return Float.isFinite(gap)
                && gap > 0
                && w >= gap * .26f
                && h >= gap * .26f
                && w <= Math.ceil(gap * .62f)
                && h <= Math.ceil(gap * .62f)
                && count >= gap * gap * .065f
                && w / (float) h > .65f
                && w / (float) h < 1.55f
                && count / (float) ((long) w * h) > .6f
                && count <= (long) w * h;
    }

    /** Both ends of an arch turn toward its dot; a ledger stripe or beam does not. */
    static boolean curvedRoof(
            int[] pixels, int count, int width, int left, int right, float gap, int direction) {
        double[] sums = new double[3];
        int[] sizes = new int[3];
        for (int i = 0; i < count; i++) {
            int x = pixels[i] % width, y = pixels[i] / width;
            float position = (x - left) / (float) Math.max(1, right - left);
            int band =
                    position <= .2f
                            ? 0
                            : position >= .8f ? 2 : position >= .4f && position <= .6f ? 1 : -1;
            if (band >= 0) {
                sums[band] += y;
                sizes[band]++;
            }
        }
        if (sizes[0] == 0 || sizes[1] == 0 || sizes[2] == 0) return false;
        double center = sums[1] / sizes[1];
        return -direction * (sums[0] / sizes[0] - center) >= gap * .12f
                && -direction * (sums[2] / sizes[2] - center) >= gap * .12f;
    }

    /** When a roof window cuts its legs beside the dot, check the full detached component. */
    static boolean detachedDownBow(byte[] gray, int width, int height, int left, int right,
            int top, int dotBottom, float gap) {
        int margin = Math.max(2, Math.round(gap * .17f));
        int bottom = dotBottom + margin;
        if (left < margin || right + margin >= width || top < margin || bottom >= height
                || bottom - top > 2.4f * gap) return false;
        var parts = RawNumeralComponents.captureLongWindow(
                gray, width, height, left - margin, top - margin, right + margin, bottom, 155);
        for (var part : parts.components()) {
            if (Math.abs(part.left - left) > 1 || Math.abs(part.right - right) > 1
                    || Math.abs(part.top - top) > 1 || part.bottom == bottom
                    || part.bottom - part.top + 1 < gap * .80f) continue;
            int[] pixels = new int[part.size()];
            for (int i = 0; i < pixels.length; i++) pixels[i] = part.pixel(i);
            var mark = new NoteArticulationDetector.Glyph(
                    part.left, part.top, part.right, part.bottom, pixels.length, pixels);
            if (ArticulationBowInk.completeDownBowShape(mark, width)) return true;
        }
        return false;
    }
}
