// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Local staff geometry for a direction beside the last bar of a tilted row. */
final class LocalDirectionRails {
    private LocalDirectionRails() {}

    record Frame(float bottom, float gap) {}

    static Frame at(byte[] prepared, byte[] source, int width, int height,
            MeasureRegion previous, MeasureRegion current, float x, float nominalGap) {
        if (prepared == null || source == null || source == prepared || previous == null || current == null
                || width <= 0 || height <= 0 || prepared.length != (long) width * height
                || source.length != prepared.length || !Float.isFinite(x)
                || !(nominalGap >= 6 && nominalGap <= 48)) return null;
        float left = width * current.left(), right = width * current.right();
        float separation = left - width * previous.right();
        if (!(x >= left - nominalGap && x <= right + nominalGap && right > left
                && separation >= -nominalGap && separation <= nominalGap * 3)) return null;
        float center = (left + right) * .5f;
        float dx = center - width * (previous.left() + previous.right()) * .5f;
        float mid = height * (current.top() + current.bottom()) * .5f;
        float dy = mid - height * (previous.top() + previous.bottom()) * .5f;
        if (!(dx > nominalGap && Math.abs(dy) <= .4f * dx)) return null;
        float slope = dy / dx;
        // The region includes the rise across the bar as well as both margins.
        // Use that height only as a search hint, never as the measured staff.
        float span = height * (current.bottom() - current.top()) - Math.abs(slope) * (right - left);
        float gap = span / 8.2f;
        if (!(gap >= 6 && gap >= .75f * nominalGap && gap <= 1.25f * nominalGap)) return null;
        float y = mid + (x - center) * slope;
        if (!Float.isFinite(y)) return null;
        float[] a = read(prepared, width, height, x, y, gap, slope);
        if (a == null) return null;
        float[] b = read(source, width, height, x, y, gap, slope);
        if (b == null || Math.abs(a[0] - b[0]) > gap * .2f || Math.abs(a[1] - b[1]) > gap * .08f)
            return null;
        float bottom = (a[0] + b[0]) * .5f, spacing = (a[1] + b[1]) * .5f;
        if (Math.abs(bottom - 2 * spacing - y) > gap * .65f) return null;
        return new Frame(bottom, spacing);
    }

    private static float[] read(byte[] gray, int width, int height, float x, float y, float gap, float slope) {
        if (Math.abs(slope) <= .1f)
            return PrintedDirectionStaff.printedRules(gray, width, height, x, y + 2 * gap, gap);
        int radius = Math.round(6 * gap), cx = Math.round(x), size = 2 * radius + 1;
        if (cx < radius || cx >= width - radius) return null;
        byte[] patch = new byte[size * size];
        for (int dx = -radius; dx <= radius; dx++) {
            int cy = Math.round(y + slope * dx);
            if (cy < radius || cy >= height - radius) return null;
            int at = (cy - radius) * width + cx + dx;
            for (int i = radius + dx; i < patch.length; i += size, at += width)
                patch[i] = gray[at];
        }
        float[] rails = PrintedDirectionStaff.printedRules(
                patch, size, size, radius, radius + 2 * gap, gap);
        if (rails != null) rails[0] += Math.round(y) - radius;
        return rails;
    }
}
