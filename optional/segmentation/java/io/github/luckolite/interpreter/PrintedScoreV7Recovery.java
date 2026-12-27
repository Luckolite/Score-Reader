// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;

/** Recreates the V7 low-contrast retry raster without a second model. */
public final class PrintedScoreV7Recovery {
    private static final int CLOSE_RADIUS = 8;
    private static final int BLUR_RADIUS = 12;
    private static final int BLUR_AREA = 625;

    private PrintedScoreV7Recovery() {}

    public static byte[] normalize(byte[] gray, int width, int height) {
        if (width < 1 || height < 1 || width > 3072 || gray.length != (long) width * height) {
            throw new IllegalArgumentException("Invalid low-contrast retry raster");
        }
        byte[] temp = new byte[gray.length];
        byte[] paper = new byte[gray.length];
        extreme(gray, temp, width, height, true, true);
        extreme(temp, paper, width, height, false, true);
        extreme(paper, temp, width, height, true, false);
        extreme(temp, paper, width, height, false, false);

        int[] rowSums = horizontalBoxSums(paper, width, height);
        float[] ink = new float[gray.length];
        for (int x = 0; x < width; x++) {
            int sum = 0;
            for (int y = -BLUR_RADIUS; y <= BLUR_RADIUS; y++) {
                sum += rowSums[reflect(y, height) * width + x];
            }
            for (int y = 0; y < height; y++) {
                int pixel = y * width + x;
                float field = (float) ((double) sum / BLUR_AREA);
                ink[pixel] = 1 - (gray[pixel] & 0xff) / Math.max(field, 1f);
                sum -= rowSums[reflect(y - BLUR_RADIUS, height) * width + x];
                sum += rowSums[reflect(y + BLUR_RADIUS + 1, height) * width + x];
            }
        }

        float[] sorted = ink.clone();
        Arrays.sort(sorted);
        float median = (sorted[(sorted.length - 1) / 2] + sorted[sorted.length / 2]) * .5f;
        double rank = (sorted.length - 1) * .9975;
        int lower = (int) rank;
        float low = Math.max(0f, sorted[lower] - median);
        float high = Math.max(0f, sorted[Math.min(lower + 1, sorted.length - 1)] - median);
        float limit = (float) Math.max(.1, low + (rank - lower) * (high - low));
        byte[] result = new byte[gray.length];
        for (int i = 0; i < result.length; i++) {
            float value = 255 * (1 - Math.max(0f, ink[i] - median) / limit);
            result[i] = (byte) Math.max(0, Math.min(255, (int) Math.rint(value)));
        }
        return result;
    }

    private static void extreme(byte[] source, byte[] target, int width, int height,
            boolean horizontal, boolean maximum) {
        int length = horizontal ? width : height;
        int lines = horizontal ? height : width;
        int step = horizontal ? 1 : width;
        int[] queue = new int[length];
        for (int line = 0; line < lines; line++) {
            int offset = horizontal ? line * width : line;
            int head = 0, tail = 0, next = 0;
            for (int i = 0; i < length; i++) {
                while (head < tail && queue[head] < i - CLOSE_RADIUS) head++;
                while (next < length && next <= i + CLOSE_RADIUS) {
                    int value = source[offset + next * step] & 0xff;
                    while (head < tail) {
                        int previous = source[offset + queue[tail - 1] * step] & 0xff;
                        if (maximum ? previous > value : previous < value) break;
                        tail--;
                    }
                    queue[tail++] = next++;
                }
                target[offset + i * step] = source[offset + queue[head] * step];
            }
        }
    }

    private static int[] horizontalBoxSums(byte[] source, int width, int height) {
        int[] result = new int[source.length];
        for (int y = 0; y < height; y++) {
            int row = y * width;
            int sum = 0;
            for (int x = -BLUR_RADIUS; x <= BLUR_RADIUS; x++) {
                sum += source[row + reflect(x, width)] & 0xff;
            }
            for (int x = 0; x < width; x++) {
                result[row + x] = sum;
                sum -= source[row + reflect(x - BLUR_RADIUS, width)] & 0xff;
                sum += source[row + reflect(x + BLUR_RADIUS + 1, width)] & 0xff;
            }
        }
        return result;
    }

    /** OpenCV's default box-filter border reflects across the edge pixel. */
    private static int reflect(int index, int length) {
        if (length == 1) return 0;
        while (index < 0 || index >= length) {
            index = index < 0 ? -index : 2 * length - index - 2;
        }
        return index;
    }
}
