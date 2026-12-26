// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Original raster evidence for advancing an existing metadata staff boundary. */
public final class MetadataStaffBoundary {
    private MetadataStaffBoundary() {}

    public static float advance(
            int width,
            int height,
            boolean[] dark,
            float original,
            float firstLine,
            float gap,
            float slope,
            int support) {
        if (width < 20
                || height < 20
                || dark == null
                || (long) width * height != dark.length
                || !Float.isFinite(original)
                || original < 0
                || !Float.isFinite(firstLine)
                || firstLine < 0
                || firstLine >= height
                || !Float.isFinite(gap)
                || gap <= 0
                || !Float.isFinite(slope)
                || support < 2
                || original - firstLine <= width * .03f) return original;
        int left = width / 10, right = width * 9 / 10;
        long required = (right - left) * 3L / 5;
        int supported = 0;
        for (int line = 0; line < 5; line++) {
            int hits = 0;
            // Metadata boundaries use narrow candidate bands. Check every column so that
            // periodically dashed texture cannot look solid in one crop and absent in another.
            for (int x = left; x < right; x++) {
                int y = Math.round(firstLine + slope * x + line * gap);
                boolean ink = false;
                for (int dy = -2; dy <= 2; dy++) {
                    int row = y + dy;
                    if (row >= 0 && row < height && dark[row * width + x]) {
                        ink = true;
                        break;
                    }
                }
                if (ink) hits++;
                if (hits > required || hits + right - x - 1 <= required) break;
            }
            if (hits > required) supported++;
            if (supported == 4) return firstLine;
        }
        return original;
    }
}
