// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Keeps ink owned by a printed chord diagram out of staff and notehead recovery. */
final class PrintedChordGrids {
    private static final int INK_LIMIT = 140;

    private PrintedChordGrids() {}

    static byte[] suppress(byte[] labels, byte[] source, int width, int height,
            OmrMeasurePostProcessor.StaffSystems layout) {
        if (source == null || labels == null || source.length != labels.length
                || source.length != (long) width * height) return labels;
        byte[] result = labels;
        OmrMeasurePostProcessor.StaffRun previous = null;
        for (var system : layout.systems()) {
            var staff = system.firstStaff;
            var above = previous;
            previous = system.lastStaff;
            if (staff.gap() < 5 || staff.right() - staff.left() < 12 * staff.gap()) continue;
            for (var box : find(labels, source, width, height, staff, above)) {
                for (int y = box.top - 1; y <= box.bottom + 1; y++) {
                    for (int x = box.left - 1; x <= box.right + 1; x++) {
                        int p = y * width + x;
                        if (result[p] != OmrMeasurePostProcessor.STAFF
                                && result[p] != OmrMeasurePostProcessor.NOTEHEAD) continue;
                        if (result == labels) result = labels.clone();
                        result[p] = 0;
                    }
                }
            }
        }
        return result;
    }

    private static List<Box> find(byte[] labels, byte[] source, int width, int height,
            OmrMeasurePostProcessor.StaffRun staff, OmrMeasurePostProcessor.StaffRun above) {
        int left = Math.max(1, staff.left()), right = Math.min(width - 2, staff.right());
        float gap = staff.gap();
        float highest = Float.POSITIVE_INFINITY, lowest = Float.NEGATIVE_INFINITY;
        for (int sample = 0; sample <= 8; sample++) {
            float rail = topRule(staff, left + (right - left) * sample / 8, width);
            highest = Math.min(rail, highest);
            lowest = Math.max(rail, lowest);
        }
        int top = Math.max(1, (int) Math.floor(highest - 8 * gap));
        int bottom = Math.min(height - 2, (int) Math.ceil(lowest));
        int columns = right - left + 1, rows = bottom - top + 1;
        if (columns <= 0 || rows <= 0 || rows > 16 * gap || (long) columns * rows > 2_000_000L)
            return List.of();
        int[] limits = new int[right + 1];
        int sampleStep = Math.max(1, Math.round(gap * .25f));
        int[] firstRow = new int[columns], lastRow = new int[columns];
        for (int offset = 0; offset < columns; offset++) {
            int x = left + offset;
            float rule = topRule(staff, x, width);
            float start = rule - 8 * gap;
            if (above != null && x >= above.left() && x <= above.right()) {
                float previousBottom = above.track() != null ? above.track().at(x)[0]
                        : above.bottom() + above.slope() * (x - width * .5f);
                start = Math.max(start, previousBottom + above.gap());
            }
            firstRow[offset] = Math.max(0, (int) Math.ceil(start) - top);
            lastRow[offset] = Math.min(rows - 1, (int) Math.floor(rule - gap * .16f) - top);
            // In a shadow even the paper can fall below the absolute ink limit.
            // Estimate its local brightness across the same band as the diagram.
            int paper = 0;
            for (int j = firstRow[offset]; j <= lastRow[offset] && paper < INK_LIMIT + 40;
                    j += sampleStep)
                paper = Math.max(paper, source[(top + j) * width + x] & 255);
            limits[x] = paper >= INK_LIMIT + 40 ? INK_LIMIT : Math.min(paper - 24, paper * INK_LIMIT / 255);
        }
        int[] queue = new int[columns * rows];
        var visited = new BitSet(queue.length);
        var result = new ArrayList<Box>();
        for (int i = 0; i < queue.length; i++) {
            if (visited.get(i)) continue;
            int column = i % columns, row = i / columns;
            if (row < firstRow[column] || row > lastRow[column]) continue;
            int xSeed = left + column, ySeed = top + row;
            byte label = labels[ySeed * width + xSeed];
            if (label != OmrMeasurePostProcessor.STAFF && label != OmrMeasurePostProcessor.NOTEHEAD
                    || !ink(source, width, limits, xSeed, ySeed)) continue;
            int used = 1;
            queue[0] = i;
            visited.set(i);
            int minX = columns, maxX = 0, minY = rows, maxY = 0;
            boolean cropped = false;
            for (int next = 0; next < used; next++) {
                int x = queue[next] % columns, y = queue[next] / columns;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
                for (int ny = Math.max(0, y - 1); ny <= Math.min(rows - 1, y + 1); ny++) {
                    for (int nx = Math.max(0, x - 1); nx <= Math.min(columns - 1, x + 1); nx++) {
                        int neighbor = ny * columns + nx;
                        if (visited.get(neighbor) || !ink(source, width, limits, left + nx, top + ny)) continue;
                        if (ny < firstRow[nx] || ny > lastRow[nx]) {
                            cropped = true;
                            continue;
                        }
                        visited.set(neighbor);
                        queue[used++] = neighbor;
                    }
                }
            }
            int spanX = maxX - minX + 1, spanY = maxY - minY + 1;
            if (cropped || spanX < gap * 1.65f || spanX > gap * 5.5f || spanY < gap * 1.65f
                    || spanY > gap * 5.8f || minX == 0 || maxX == columns - 1
                    || minY == 0 || maxY == rows - 1) continue;
            var box = new Box(left + minX, top + minY, left + maxX, top + maxY);
            if (!clearStaff(box, staff, width)) continue;
            int[] xInk = new int[spanX], yInk = new int[spanY];
            for (int j = 0; j < used; j++) {
                xInk[queue[j] % columns - minX]++;
                yInk[queue[j] / columns - minY]++;
            }
            int[] vertical = regularLines(xInk, spanY, gap, .62f);
            int[] horizontal = regularLines(yInk, spanX, gap, .60f);
            // Finger dots can join a rule into a band too wide for the line
            // detector. Use only its long core when the other axis is proved.
            if (vertical != null && horizontal == null)
                horizontal = regularLines(yInk, spanX, gap, .76f);
            else if (horizontal != null && vertical == null)
                vertical = regularLines(xInk, spanY, gap, .76f);
            if (vertical != null && horizontal != null
                    && closedCells(source, width, limits, box, vertical, horizontal, gap)) result.add(box);
        }
        return result;
    }

    private static float topRule(OmrMeasurePostProcessor.StaffRun staff, int x, int width) {
        if (staff.track() == null) return staff.top() + staff.slope() * (x - width * .5f);
        var rules = staff.track().at(x);
        return rules[0] - 4 * rules[1];
    }

    private static boolean clearStaff(Box box, OmrMeasurePostProcessor.StaffRun staff, int width) {
        for (int sample = 0; sample <= 4; sample++) {
            int x = box.left + (box.right - box.left) * sample / 4;
            if (box.bottom + Math.max(2, staff.gap() * .16f) >= topRule(staff, x, width))
                return false;
        }
        return true;
    }

    private static int[] regularLines(int[] projection, int length, float gap, float coverage) {
        int[] centers = new int[projection.length];
        int n = 0;
        for (int i = 0; i < projection.length; i++) {
            if (projection[i] < length * coverage) continue;
            int start = i;
            while (i + 1 < projection.length && projection[i + 1] >= length * coverage) i++;
            if (i - start + 1 <= Math.max(3, gap * .60f)) centers[n++] = (start + i) / 2;
        }
        if (n > 9) return null;
        for (int a = 0; a + 3 < n; a++) {
            for (int b = a + 1; b + 2 < n; b++) {
                int step = centers[b] - centers[a];
                if (step < gap * .36f || step > gap * 1.55f) continue;
                float tolerance = Math.max(1, step * .25f);
                for (int c = b + 1; c + 1 < n; c++) {
                    if (Math.abs(centers[c] - centers[b] - step) > tolerance) continue;
                    for (int d = c + 1; d < n; d++) {
                        if (Math.abs(centers[d] - centers[c] - step) <= tolerance)
                            return new int[] {centers[a], centers[b], centers[c], centers[d]};
                    }
                }
            }
        }
        return null;
    }

    private static boolean closedCells(byte[] source, int width, int[] limits, Box box, int[] xs, int[] ys, float gap) {
        int crossings = 0, open = 0;
        int radius = Math.max(1, Math.round(gap * .12f));
        for (int col = 0; col < xs.length; col++) {
            for (int row = 0; row < ys.length; row++) {
                int x = box.left + xs[col], y = box.top + ys[row];
                boolean crossing = false;
                for (int dy = -radius; dy <= radius && !crossing; dy++) {
                    for (int dx = -radius; dx <= radius; dx++) {
                        if (x + dx >= box.left && x + dx <= box.right && y + dy >= box.top
                                && y + dy <= box.bottom && ink(source, width, limits, x + dx, y + dy)) {
                            crossing = true;
                            break;
                        }
                    }
                }
                if (crossing) crossings++;
                if (col > 0 && row > 0
                        && !ink(source, width, limits, x - (xs[col] - xs[col - 1]) / 2,
                                y - (ys[row] - ys[row - 1]) / 2)) open++;
            }
        }
        return crossings >= 14 && open >= 7;
    }

    private static boolean ink(byte[] source, int width, int[] limits, int x, int y) {
        return (source[y * width + x] & 255) < limits[x];
    }

    private record Box(int left, int top, int right, int bottom) {}
}
