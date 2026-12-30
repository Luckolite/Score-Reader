// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.STAFF;
import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.emptyLabelRow;
import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.staffLabelBits;

/** Projects semantic staff pixels while preserving each runtimeâ€™s packed label reads. */
final class StaffLabelProjection {
    private StaffLabelProjection() {}

    static float estimateStaffSlope(byte[] labels, int width, int height) {
        var memo = RegionalStaffSeeds.boundLabels(labels, width, height);
        if (memo == null) return estimateStaffSlope(labels, 0, width, height);
        if (Float.isNaN(memo.staffSlope))
            memo.staffSlope = estimateStaffSlope(labels, 0, width, height);
        return memo.staffSlope;
    }

    static float estimateStaffSlope(byte[] labels, int offset, int width, int height) {
        return estimateStaffSlope(labels, offset, width, height, false, null);
    }

    static float estimateCameraRoll(byte[] labels, int width, int height) {
        return estimateStaffSlope(labels, 0, width, height, true, null);
    }

    static float estimateCroppedRoll(byte[] labels, int width, int height) {
        return estimateStaffSlope(labels, 0, width, height, true, null);
    }

    static float regionalSlope(byte[] labels, int offset, int width, int height, float[] runnerUp) {
        if (runnerUp != null) runnerUp[0] = 0;
        return estimateStaffSlope(labels, offset, width, height, false, runnerUp);
    }

    private static float estimateStaffSlope(byte[] labels, int offset, int width, int height,
            boolean croppedRoll, float[] runnerUp) {
        return estimateStaffSlope(labels, offset, width, height, croppedRoll, runnerUp, 0);
    }

    private static float estimateStaffSlope(byte[] labels, int offset, int width, int height,
            boolean croppedRoll, float[] runnerUp, int samplePhase) {
        // Sampling alternate rows biases thin rules toward horizontal. Keep every
        // row, and reuse only staff pixels while testing candidate angles.
        int count = 0, activeColumns = 0;
        boolean bounded = width > 0 && width <= (1 << 20) && height > 0 && height <= (1 << 20);
        int[] columnCounts = bounded ? new int[(width + 2) / 3] : null;
        boolean checkEmptyRows = bounded && width >= 64 && (long) width * height <= labels.length - offset;
        long flatScore = 0;
        for (int y = 0, row = offset; y < height; y++, row += width) {
            if (checkEmptyRows && emptyLabelRow(labels, row, width)) continue;
            int rowCount = 0;
            for (int x = samplePhase, column = 0; x < width; x += 3, column++) {
                if (labels[row + x] != STAFF) continue;
                rowCount++;
                if (bounded && columnCounts[column]++ == 0) activeColumns++;
            }
            count += rowCount;
            flatScore += (long) rowCount * rowCount;
        }
        if (samplePhase == 0 && checkEmptyRows && activeColumns * 5L < width) {
            int otherPhase = betterCoveredPhase(labels, offset, width, height, count);
            if (otherPhase != 0) {
                float[] alternate = runnerUp == null ? null : new float[1];
                float recovered = estimateStaffSlope(
                        labels, offset, width, height, croppedRoll, alternate, otherPhase);
                // Confirm the angle with the complete mask, including points skipped by both samples.
                var rows = new int[height];
                projectStaffLabels(labels, offset, width, height, recovered, rows);
                if (!RawStaffLineDetector.detectFromStrength(rows, Math.max(12, width / 6), height).isEmpty()) {
                    if (runnerUp != null) runnerUp[0] = alternate[0];
                    return recovered;
                }
            }
        }
        if (count == 0) return 0f;
        // A sampled column contributes at most one pixel to a retained projected row.
        // Adjacent input rows are one unit apart. On positive half-integers in this
        // bounded range, the rounding interval extends at least as far below the
        // upper boundary as the lower one, so projection cannot merge those rows.
        // For row zero, a float displacement above y + .5 is at least one ULP above it.
        if (bounded && ((long) count * activeColumns <= flatScore * 1.05
                || StaffLabelProjection.cannotBeatFlatThreshold(columnCounts, activeColumns, flatScore * 1.05))) return 0f;
        // Group repeated x coordinates so the angle sweep translates each column once.
        boolean grouped = bounded && activeColumns <= count / 4;
        int[] xs = new int[grouped ? activeColumns : count], ys = new int[count];
        int[] columnEnds = grouped ? new int[activeColumns] : null;
        if (grouped) {
            int start = 0, group = 0;
            for (int col = 0; col < columnCounts.length; col++) {
                int size = columnCounts[col];
                if (size > 0) {
                    columnCounts[col] = start;
                    start += size;
                    xs[group] = col * 3 + samplePhase;
                    columnEnds[group++] = start;
                }
            }
        }
        int index = 0;
        for (int y = 0, row = offset; y < height; y++, row += width) {
            if (checkEmptyRows && emptyLabelRow(labels, row, width)) continue;
            for (int x = samplePhase, col = 0; x < width; x += 3, col++)
                if (labels[row + x] == STAFF) {
                    if (grouped) ys[columnCounts[col]++] = y;
                    else {
                        xs[index] = x;
                        ys[index++] = y;
                    }
                }
        }
        float bestSlope = 0f;
        float centerX = width / 2f;
        int[] projection = new int[height];
        long horizontalScore = bounded ? flatScore
                : StaffLabelProjection.staffProjectionScore(xs, ys, height, centerX, 0f, projection, columnEnds);
        long bestScore = horizontalScore;
        // Camera angles and book gutters can exceed the old roughly three-degree range.
        for (int step = -24; step <= 24; step++) {
            if (step == 0) continue; // Horizontal score was computed above.
            float slope = step * 0.006f;
            long score = StaffLabelProjection.staffProjectionScore(xs, ys, height, centerX, slope, projection, columnEnds);
            if (score > bestScore) {
                bestScore = score;
                bestSlope = slope;
            }
        }
        // A slight photographic tilt can lie halfway between the coarse angles.
        // At page width it still moves a rule by several pixels and can hide a row.
        float coarseSlope = bestSlope, nextSlope = 0;
        long nextScore = 0;
        for (int step = -5; step <= 5; step++) {
            if (step == 0) continue; // The coarse winner was already scored.
            float slope = coarseSlope + step * .0006f;
            long score = StaffLabelProjection.staffProjectionScore(xs, ys, height, centerX, slope, projection, columnEnds);
            if (score > bestScore) {
                nextScore = bestScore;
                nextSlope = bestSlope;
                bestScore = score;
                bestSlope = slope;
            } else if (score > nextScore) {
                nextScore = score;
                nextSlope = slope;
            }
        }
        if (runnerUp != null && nextScore > horizontalScore * 1.05 && nextScore >= bestScore * .998
                && Math.abs(nextSlope - bestSlope) < .00061f) runnerUp[0] = nextSlope;
        // Cropped photos can lose the paper edges while retaining the staff rules.
        // Extend the search only when the normal sweep runs into its angular limit.
        if (croppedRoll && bounded && Math.abs(coarseSlope) >= 24 * .006f) {
            float sign = Math.signum(coarseSlope);
            float steepSlope = bestSlope;
            long steepScore = bestScore;
            for (int step = 25; step <= 45; step++) {
                float slope = sign * step * .006f;
                long score = StaffLabelProjection.staffProjectionScore(xs, ys, height, centerX, slope, projection, columnEnds);
                if (score > steepScore) {
                    steepScore = score;
                    steepSlope = slope;
                }
            }
            float steepCoarse = steepSlope;
            for (int step = -5; step <= 5; step++) {
                if (step == 0) continue;
                float slope = steepCoarse + step * .0006f;
                long score = StaffLabelProjection.staffProjectionScore(xs, ys, height, centerX, slope, projection, columnEnds);
                if (score > steepScore) {
                    steepScore = score;
                    steepSlope = slope;
                }
            }
            if (steepScore > bestScore * 1.25) {
                StaffLabelProjection.staffProjectionScore(xs, ys, height, centerX, steepSlope, projection, columnEnds);
                int minimumRuleStrength = Math.max(8, activeColumns / 4);
                if (!RawStaffLineDetector.detectFromStrength(projection, minimumRuleStrength, height).isEmpty())
                    return steepSlope;
            }
            return 0f;
        }
        return bestScore > horizontalScore * 1.05 ? bestSlope : 0f;
    }

    /**
     * A fixed every-third-column sample can miss the same perforated rules after a one-pixel
     * crop. Retry only when the initial sample is weak and another phase has substantially
     * more staff labels. Ordinary full-width staffs keep the original single sweep.
     */
    private static int betterCoveredPhase(byte[] labels, int offset, int width, int height, int first) {
        int[] totals = new int[3];
        totals[0] = first;
        for (int y = 0, row = offset; y < height; y++, row += width) {
            if (emptyLabelRow(labels, row, width)) continue;
            int x = 0;
            for (; x <= width - Long.BYTES; x += Long.BYTES) {
                for (long bits = staffLabelBits(labels, row + x); bits != 0; bits &= bits - 1) {
                    int residue = (x + Long.numberOfTrailingZeros(bits) / Byte.SIZE) % 3;
                    if (residue != 0) totals[residue]++;
                }
            }
            for (; x < width; x++) {
                if (x % 3 != 0 && labels[row + x] == STAFF) totals[x % 3]++;
            }
        }
        int strongest = totals[1] >= totals[2] ? 1 : 2;
        return totals[strongest] >= Math.max(width / 2, first * 1.5f) ? strongest : 0;
    }

    static boolean cannotBeatFlatThreshold(int[] columns, int active, double threshold) {
        int depth = 0;
        for (int count : columns) depth = Math.max(depth, count);
        int[] depths = new int[depth + 1];
        for (int count : columns) depths[count]++;
        // Two columns can coincide on at most the smaller of their pixel counts.
        // Nest all columns' rows to reach that upper bound for every pair at once.
        long upper = 0;
        for (int level = 1; level <= depth; level++) {
            upper += (long) active * active;
            if (upper > threshold) return false;
            active -= depths[level];
        }
        return true;
    }

    static long staffProjectionScore(
            int[] xs, int[] ys, int height, float centerX, float slope) {
        int[] projection = new int[height];
        for (int i = 0; i < xs.length; i++) {
            int row = Math.round(ys[i] - slope * (xs[i] - centerX));
            if (row >= 0 && row < height) projection[row]++;
        }
        long score = 0;
        for (int value : projection) score += (long) value * value;
        return score;
    }

    static long staffProjectionScore(
            int[] xs, int[] ys, int height, float centerX, float slope, int[] projection, int[] columnEnds) {
        Arrays.fill(projection, 0);
        if (columnEnds != null) {
            int i = 0;
            for (int column = 0; column < columnEnds.length; column++) {
                float displacement = slope * (xs[column] - centerX);
                int shift = Math.round(-displacement);
                double residual = Math.abs((double) displacement + shift);
                // At an exact half the translated integers are still exactly representable.
                // Otherwise allow for rounding the subtraction anywhere in this column.
                if (residual == .5 || .5 - residual > .5 * Math.ulp(height + Math.abs(displacement))) {
                    for (; i < columnEnds[column]; i++) {
                        int row = ys[i] + shift;
                        if (row >= 0 && row < height) projection[row]++;
                    }
                } else {
                    for (; i < columnEnds[column]; i++) {
                        int row = Math.round(ys[i] - displacement);
                        if (row >= 0 && row < height) projection[row]++;
                    }
                }
            }
        } else {
            for (int i = 0; i < xs.length; i++) {
                int row = Math.round(ys[i] - slope * (xs[i] - centerX));
                if (row >= 0 && row < height) projection[row]++;
            }
        }
        long score = 0;
        for (int value : projection) score += (long) value * value;
        return score;
    }

    static int countStaffLabels(byte[] labels, int at, int end) {
        int count = 0;
        for (; at <= end - Long.BYTES; at += Long.BYTES)
            count += Long.bitCount(staffLabelBits(labels, at));
        for (; at < end; at++) if (labels[at] == STAFF) count++;
        return count;
    }

    /** Project a crop in local y coordinates, counting even the staff pixels projected outside it. */
    static int projectStaffLabels(byte[] labels, int offset, int width, int height,
            float slope, int[] projection) {
        // Only the normal full-page estimate owns a cache slot. Regional and camera
        // searches may project other slopes or crop origins on the same backing plane.
        var memo = offset == 0 ? RegionalStaffSeeds.boundLabels(labels, width, height) : null;
        if (memo != null && slope == memo.staffSlope) {
            if (memo.staffRows == null) {
                int[] rows = new int[height];
                memo.staffPixelCount = projectRows(labels, offset, width, height, slope, rows);
                memo.staffRows = rows;
            }
            for (int y = 0; y < height; y++) projection[y] += memo.staffRows[y];
            return memo.staffPixelCount;
        }
        return projectRows(labels, offset, width, height, slope, projection);
    }

    private static int projectRows(byte[] labels, int offset, int width, int height,
            float slope, int[] projection) {
        int total = 0;
        float centerX = width * .5f;
        boolean horizontal = slope == 0 && height <= (1 << 24);
        for (int y = 0, row = offset; y < height; y++, row += width) {
            if (horizontal) {
                int count = countStaffLabels(labels, row, row + width);
                projection[y] += count;
                total += count;
                continue;
            }
            int x = 0;
            for (; x <= width - Long.BYTES; x += Long.BYTES) {
                long bits = staffLabelBits(labels, row + x);
                total += Long.bitCount(bits);
                while (bits != 0) {
                    int column = x + Long.numberOfTrailingZeros(bits) / Byte.SIZE;
                    int target = Math.round(y - slope * (column - centerX));
                    if (target >= 0 && target < height) projection[target]++;
                    bits &= bits - 1;
                }
            }
            for (; x < width; x++) {
                if (labels[row + x] != STAFF) continue;
                int target = Math.round(y - slope * (x - centerX));
                if (target >= 0 && target < height) projection[target]++;
                total++;
            }
        }
        return total;
    }

    /** Copy contiguous runs with the same rounded source row. */
    static byte[] deskewGray(byte[] gray, int width, int height, float slope) {
        return deskewPlane(gray, width, height, slope, (byte) 255);
    }

    static byte[] deskewPlane(byte[] gray, int width, int height, float slope, byte paper) {
        byte[] result = new byte[gray.length];
        int[] shifts = new int[width], ends = new int[width];
        int runs = 0;
        for (int x = 0; x < width; x++) {
            int shift = Math.round(slope * (x - width * .5f));
            if (runs == 0 || shifts[runs - 1] != shift) shifts[runs++] = shift;
            ends[runs - 1] = x + 1;
        }
        for (int y = 0, row = 0; y < height; y++, row += width) {
            int left = 0;
            for (int i = 0; i < runs; i++) {
                int source = y + shifts[i], end = ends[i];
                if (source >= 0 && source < height)
                    System.arraycopy(gray, source * width + left, result, row + left, end - left);
                else if (paper != 0) Arrays.fill(result, row + left, row + end, paper);
                left = end;
            }
        }
        if (paper != 0) Arrays.fill(result, width * height, result.length, paper);
        return result;
    }

    /** Only source rows within the maximum shear can contribute to this staff.
     * Keep the original rounded projection at the edges, including half-pixel ties. */
    static int[] staffColumns(byte[] labels, int width, int height, float slope, int top, int bottom) {
        int[] columns = new int[width];
        float center = width * .5f;
        int margin = (int) Math.ceil(Math.abs(slope) * center);
        int first = Math.max(0, top - margin), last = Math.min(height - 1, bottom + margin);
        if (height > (1 << 24)) {
            first = 0;
            last = height - 1;
        }
        for (int y = first, row = first * width; y <= last; y++, row += width) {
            boolean inside = y >= top + margin && y <= bottom - margin && height <= (1 << 24);
            int x = 0;
            for (; x <= width - Long.BYTES; x += Long.BYTES) {
                for (long bits = staffLabelBits(labels, row + x); bits != 0; bits &= bits - 1) {
                    int col = x + Long.numberOfTrailingZeros(bits) / Byte.SIZE;
                    if (!inside) {
                        int projected = Math.round(y - slope * (col - center));
                        if (projected < top || projected > bottom) continue;
                    }
                    columns[col]++;
                }
            }
            for (; x < width; x++) {
                if (labels[row + x] != STAFF) continue;
                int projected = Math.round(y - slope * (x - center));
                if (projected >= top && projected <= bottom) columns[x]++;
            }
        }
        return columns;
    }

    static int[] projectPrintedRows(byte[] gray, int width, int height, float slope) {
        int[] rows = new int[height];
        long[] ink = new long[(int) ((width + 63L) >>> 6)];
        for (int y = 0, offset = 0; y < height; y++, offset += width) {
            PackedGrayInk.fill(gray, offset, width, 170, ink, 0);
            for (int word = 0; word < ink.length; word++) {
                for (long bits = ink[word]; bits != 0; bits &= bits - 1) {
                    int x = word * Long.SIZE + Long.numberOfTrailingZeros(bits);
                    int row = Math.round(y - slope * (x - width * .5f));
                    if (row >= 0 && row < height) rows[row]++;
                }
            }
        }
        return rows;
    }

    static void filterBrokenRows(byte[] gray, int width, int height, float slope, int[] rows) {
        float required = width * .25f;
        for (int row = 0; row < height; row++) {
            if (rows[row] < required) continue;
            int run = 0;
            for (int x = 0; x < width; x++) {
                int y = Math.round(row + slope * (x - width * .5f));
                boolean ink = false;
                for (int yy = Math.max(0, y - 1); yy <= Math.min(height - 1, y + 1); yy++) {
                    if ((gray[yy * width + x] & 255) < 180) {
                        ink = true;
                        break;
                    }
                }
                if (ink) {
                    if (++run >= required) break;
                } else {
                    run = 0;
                    if (width - x - 1 < required) break;
                }
            }
            if (run < required) rows[row] = 0;
        }
    }

}
