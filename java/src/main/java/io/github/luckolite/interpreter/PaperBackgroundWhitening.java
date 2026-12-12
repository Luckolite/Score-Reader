// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Objects;

/** Corrects decoder paper and faded ink while leaving the segmentation raster authoritative. */
public final class PaperBackgroundWhitening {
    public static final String MODEL_ASSET = "paper_field_v1.onnx";
    public static final String MODEL_SHA256 =
            "dc27aec9f1d29cc423510277992523991fbbb568770a3acf73875107476ab460";
    public static final String RASTER_POLICY = "original-segmentation-paper-field-decoder-v2";
    private static final int MAX_PIXELS = 20_000_000;
    private static final int FIELD_SIDE = 960;
    private static final int RADIUS = 12;
    private static final int MIN_FADED_TONE = 96;
    private static final int MAX_FADED_TONE = 220;
    private static final int MIN_PAPER_CONTRAST = 32;

    public interface Inference {
        Fields run(float[] features, int width, int height) throws Exception;
    }

    public record Fields(float[][] paper, float[][] contrast) {}

    public record Result(
            byte[] decoderGray, boolean changed, String rawSha256, String decoderSha256) {}

    private PaperBackgroundWhitening() {}

    public static Result apply(byte[] original, int width, int height, Inference inference)
            throws Exception {
        return apply(original, null, width, height, inference);
    }

    public static Result apply(
            byte[] original, byte[] labels, int width, int height, Inference inference)
            throws Exception {
        Objects.requireNonNull(original, "original");
        Objects.requireNonNull(inference, "inference");
        long size = (long) width * height;
        if (width < 1 || height < 1 || size > MAX_PIXELS || size != original.length) {
            throw new IllegalArgumentException("Invalid grayscale dimensions");
        }
        if (labels != null && labels.length != size) {
            throw new IllegalArgumentException("Notation labels must match grayscale dimensions");
        }
        String rawHash = rasterSha256(original, width, height);
        byte[] fullPaper = null;
        PaperToneMask mask = null;
        boolean brightPaper = bright(original);
        if (!brightPaper) {
            var decision = classifyClosedPaper(original, width, height);
            if (decision.verdict() < 0) {
                fullPaper = close(original, width, height);
                brightPaper = bright(fullPaper);
            } else {
                brightPaper = decision.verdict() > 0;
                mask = decision.mask();
            }
        }
        if (brightPaper) {
            byte[] output = darkenFadedInk(original, labels, width, height, fullPaper, mask);
            return result(original, output, width, height, rawHash);
        }
        double scale = Math.min(1., FIELD_SIDE / (double) Math.max(width, height));
        int fieldWidth = Math.max(8, (int) Math.rint(width * scale));
        int fieldHeight = Math.max(8, (int) Math.rint(height * scale));
        float[] small = resizeArea(original, width, height, fieldWidth, fieldHeight);
        float[] paperEstimate = close(small, fieldWidth, fieldHeight);
        int fieldSize = fieldWidth * fieldHeight;
        float[] features = new float[2 * fieldSize];
        for (int i = 0; i < fieldSize; i++) {
            features[i] = small[i] / 255f;
            features[fieldSize + i] = paperEstimate[i] / 255f;
        }
        Fields fields = inference.run(features, fieldWidth, fieldHeight);
        validate(fields.paper(), fieldWidth, fieldHeight, .23f);
        validate(fields.contrast(), fieldWidth, fieldHeight, .35f);
        byte[] output = new byte[original.length];
        int[] left = new int[width];
        int[] right = new int[width];
        float[] fraction = new float[width];
        for (int x = 0; x < width; x++) {
            double position = Math.max(0., (x + .5) * fieldWidth / width - .5);
            left[x] = (int) position;
            right[x] = Math.min(fieldWidth - 1, left[x] + 1);
            fraction[x] = (float) (position - left[x]);
        }
        for (int y = 0; y < height; y++) {
            double position = Math.max(0., (y + .5) * fieldHeight / height - .5);
            int top = (int) position, bottom = Math.min(fieldHeight - 1, top + 1);
            float fy = (float) (position - top);
            float[] paperTop = fields.paper()[top], paperBottom = fields.paper()[bottom];
            float[] contrastTop = fields.contrast()[top], contrastBottom = fields.contrast()[bottom];
            for (int x = 0; x < width; x++) {
                int index = y * width + x;
                float paper = interpolate(paperTop, paperBottom, left[x], right[x], fraction[x], fy);
                float contrast = interpolate(contrastTop, contrastBottom, left[x], right[x], fraction[x], fy);
                float ink = Math.max(0f, 1f - (original[index] & 255) / (255f * paper));
                float restored = 255f * (1f - ink / contrast);
                int value = Math.max(0, Math.min(255, (int) Math.rint(restored)));
                output[index] = (byte) value;
            }
        }
        return result(
                original, darkenFadedInk(output, labels, width, height, null), width, height, rawHash);
    }

    private static Result result(byte[] original, byte[] output, int width, int height, String rawHash)
            throws Exception {
        if (output == original || Arrays.equals(output, original)) {
            return new Result(original, false, rawHash, rawHash);
        }
        return new Result(output, true, rawHash, rasterSha256(output, width, height));
    }

    private static byte[] darkenFadedInk(
            byte[] gray, byte[] labels, int width, int height, byte[] paper) {
        return darkenFadedInk(gray, labels, width, height, paper, null);
    }

    private static byte[] darkenFadedInk(
            byte[] gray, byte[] labels, int width, int height, byte[] paper, PaperToneMask mask) {
        if (labels == null) return gray;
        byte[] output = gray;
        // Bound speculative work on dense pages; the full close handles the remainder.
        int localChecks = 1 + gray.length / 256;
        int exactChecks = Math.min(128, 1 + gray.length / 4096);
        int[] columnCounts = null;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int index = y * width + x;
                int label = labels[index] & 255;
                int tone = gray[index] & 255;
                // The five foreground classes provide notation evidence. A nearby black
                // core means this gray is likely the antialiased edge of a crisp stroke.
                if (label < 1 || label > 5 || tone < MIN_FADED_TONE || tone >= MAX_FADED_TONE) {
                    continue;
                }
                int core = darkestNeighbor(gray, width, height, x, y);
                if (core < MIN_FADED_TONE) continue;
                int required = tone + MIN_PAPER_CONTRAST;
                if (paper == null && !supplies(mask, x, y, required) && (localChecks-- <= 0
                        || !oppositePaper(gray, width, height, x, y, required))) {
                    if (mask == null && supportsBinaryField(width, height)) {
                        mask = closedToneMask(gray, width, height, 251);
                    }
                    if (!supplies(mask, x, y, required)) {
                        if (exactChecks-- <= 0) {
                            paper = close(gray, width, height);
                        } else {
                            if (columnCounts == null) columnCounts = new int[4 * RADIUS + 1];
                            if (!closingHasTone(gray, width, height, x, y, required, columnCounts))
                                continue;
                        }
                    }
                }
                if (paper != null && (paper[index] & 255) - tone < MIN_PAPER_CONTRAST) continue;
                int gain = limitFadedInkGain(tone, core - MIN_FADED_TONE + 1);
                if (output == gray) output = gray.clone();
                output[index] = (byte) (tone - gain);
            }
        }
        return output;
    }

    /** Thresholding a max followed by a min is equivalent to closing the binary threshold. */
    private static boolean closingHasTone(byte[] gray, int width, int height, int x, int y,
            int threshold, int[] counts) {
        int left = Math.max(0, x - 2 * RADIUS), right = Math.min(width - 1, x + 2 * RADIUS);
        int columns = right - left + 1;
        int firstCenter = Math.max(0, x - RADIUS) - left;
        int lastCenter = Math.min(width - 1, x + RADIUS) - left;
        long centers = ((1L << (lastCenter - firstCenter + 1)) - 1) << firstCenter;
        int top = Math.max(0, y - RADIUS), bottom = Math.min(height - 1, y + RADIUS);
        Arrays.fill(counts, 0, columns, 0);
        for (int row = Math.max(0, top - RADIUS); row <= Math.min(height - 1, top + RADIUS); row++) {
            int base = row * width + left;
            for (int col = 0; col < columns; col++)
                if ((gray[base + col] & 255) >= threshold) counts[col]++;
        }
        long brightColumns = 0;
        for (int col = 0; col < columns; col++)
            if (counts[col] != 0) brightColumns |= 1L << col;
        for (int row = top; row <= bottom; row++) {
            // Grow vertical hits horizontally by 1+2+3+6 = RADIUS pixels.
            long supported = brightColumns | (brightColumns << 1) | (brightColumns >>> 1);
            supported |= (supported << 2) | (supported >>> 2);
            supported |= (supported << 3) | (supported >>> 3);
            supported |= (supported << 6) | (supported >>> 6);
            if ((supported & centers) != centers) return false;
            if (row == bottom) return true;
            int remove = row - RADIUS, add = row + RADIUS + 1;
            if (remove >= 0) {
                int base = remove * width + left;
                for (int col = 0; col < columns; col++)
                    if ((gray[base + col] & 255) >= threshold && --counts[col] == 0)
                        brightColumns &= ~(1L << col);
            }
            if (add < height) {
                int base = add * width + left;
                for (int col = 0; col < columns; col++)
                    if ((gray[base + col] & 255) >= threshold && counts[col]++ == 0)
                        brightColumns |= 1L << col;
            }
        }
        return false;
    }

    static byte[] darkenFadedInk(byte[] gray, byte[] labels, int width, int height) {
        return darkenFadedInk(gray, labels, width, height, null);
    }

    static boolean hasFadedInkCandidates(byte[] gray, int width, int height) {
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int tone = gray[y * width + x] & 255;
                if (tone >= MIN_FADED_TONE && tone < MAX_FADED_TONE
                        && darkestNeighbor(gray, width, height, x, y) >= MIN_FADED_TONE) return true;
            }
        }
        return false;
    }

    // Every dilation window participating in this pixel's closing contains the
    // pixel. Along its row (or column), that window includes the whole radius
    // on at least one side. Bright witnesses on both sides prove the threshold.
    private static boolean oppositePaper(byte[] gray, int width, int height, int x, int y,
            int threshold) {
        int index = y * width + x;
        return (paperOnRay(gray, index, -1, Math.min(RADIUS, x), threshold)
                        && paperOnRay(gray, index, 1, Math.min(RADIUS, width - 1 - x), threshold))
                || (paperOnRay(gray, index, -width, Math.min(RADIUS, y), threshold)
                        && paperOnRay(gray, index, width, Math.min(RADIUS, height - 1 - y), threshold));
    }

    private static boolean paperOnRay(byte[] gray, int index, int step, int length, int threshold) {
        for (int i = 0; i < length; i++) {
            index += step;
            if ((gray[index] & 255) >= threshold) return true;
        }
        return false;
    }

    static int limitFadedInkGain(int tone, int gain) {
        if (tone < MIN_FADED_TONE || tone >= MAX_FADED_TONE) return 0;
        return Math.min(gain, Math.min(MAX_FADED_TONE - tone, (255 - tone) / 2));
    }

    private static int darkestNeighbor(byte[] gray, int width, int height, int x, int y) {
        int darkest = 255;
        for (int row = Math.max(0, y - 1); row <= Math.min(height - 1, y + 1); row++) {
            for (int col = Math.max(0, x - 1); col <= Math.min(width - 1, x + 1); col++) {
                darkest = Math.min(darkest, gray[row * width + col] & 255);
            }
        }
        return darkest;
    }

    public static String rasterSha256(byte[] gray, int width, int height) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        digest.update(ByteBuffer.allocate(8).putInt(width).putInt(height).array());
        byte[] hash = digest.digest(gray);
        StringBuilder hex = new StringBuilder(64);
        for (byte value : hash) {
            int unsigned = value & 255;
            hex.append(Character.forDigit(unsigned >>> 4, 16));
            hex.append(Character.forDigit(unsigned & 15, 16));
        }
        return hex.toString();
    }

    private static void validate(float[][] field, int width, int height, float minimum) {
        if (field == null || field.length != height) {
            throw new IllegalArgumentException("Invalid paper field height");
        }
        for (float[] row : field) {
            if (row == null || row.length != width) {
                throw new IllegalArgumentException("Invalid paper field width");
            }
            for (float value : row) {
                if (!Float.isFinite(value) || value < minimum - .00001f || value > 1.00001f) {
                    throw new IllegalArgumentException("Invalid paper field value");
                }
            }
        }
    }

    private record PaperToneMask(long[] pixels, int stride, int threshold, int brightPixels) {}

    private record PaperDecision(int verdict, PaperToneMask mask) {}

    private static boolean supportsBinaryField(int width, int height) {
        return width >= 64 && height >= 64 && Math.max(width, height) <= 16_384;
    }

    private static boolean supplies(PaperToneMask mask, int x, int y, int required) {
        return mask != null && required <= mask.threshold()
                && (mask.pixels()[y * mask.stride() + (x >>> 6)] & (1L << (x & 63))) != 0;
    }

    /** Classify a closed paper field without materializing its grayscale pixels. */
    private static PaperDecision classifyClosedPaper(byte[] gray, int width, int height) {
        if (!supportsBinaryField(width, height)) return new PaperDecision(-1, null);
        int count = gray.length;
        PaperToneMask mask = closedToneMask(gray, width, height, 250);
        int below = count - mask.brightPixels();
        int median = classifyClosedQuantile(below, (count - 1) * .5);
        if (median <= 0) return new PaperDecision(median, null);
        // A decile already above the higher tone also clears the lower tone.
        if (classifyClosedQuantile(below, (count - 1) * .1) == 1)
            return new PaperDecision(1, mask);
        int lower = classifyClosedQuantile(count - closedToneMask(gray, width, height, 240).brightPixels(),
                (count - 1) * .1);
        return new PaperDecision(lower, lower == 1 ? mask : null);
    }

    private static PaperToneMask closedToneMask(byte[] gray, int width, int height, int threshold) {
        int stride = (width + 63) >>> 6;
        long[] values = new long[stride * height];
        int bright = brightAfterClosing(gray, width, height, stride, values, new long[values.length],
                threshold);
        return new PaperToneMask(values, stride, threshold, bright);
    }

    private static int classifyClosedQuantile(int below, double rank) {
        if (below <= (int) rank) return 1;
        if (below > (int) Math.ceil(rank)) return 0;
        // The interpolated quantile straddles the threshold; retain the grayscale check.
        return -1;
    }

    private static int brightAfterClosing(byte[] gray, int width, int height, int stride,
            long[] values, long[] scratch, int threshold) {
        long tailMask = -1L >>> ((64 - (width & 63)) & 63);
        for (int y = 0; y < height; y++) {
            int start = y * width, dest = y * stride;
            for (int x = 0; x < width; x += 64) {
                int end = Math.min(64, width - x);
                long bits = 0;
                for (int bit = 0; bit < end; bit++)
                    if ((gray[start + x + bit] & 255) >= threshold) bits |= 1L << bit;
                values[dest++] = bits;
            }
        }
        horizontalBinaryFilter(values, scratch, stride, height, tailMask, true);
        verticalBinaryFilter(scratch, values, stride, height, true);
        verticalBinaryFilter(values, scratch, stride, height, false);
        horizontalBinaryFilter(scratch, values, stride, height, tailMask, false);
        int bright = 0;
        for (long bits : values) bright += Long.bitCount(bits);
        return bright;
    }

    private static void horizontalBinaryFilter(long[] source, long[] output, int stride, int height,
            long tailMask, boolean maximum) {
        long invert = maximum ? 0L : -1L;
        for (int y = 0; y < height; y++) {
            int row = y * stride, last = row + stride - 1;
            long previous = 0L;
            long here = (source[row] ^ invert) & (row == last ? tailMask : -1L);
            for (int at = row; at <= last; at++) {
                long next = at == last ? 0L
                        : (source[at + 1] ^ invert) & (at + 1 == last ? tailMask : -1L);
                long hits = here;
                for (int d = 1; d <= RADIUS; d++) {
                    hits |= (here << d) | (previous >>> (64 - d));
                    hits |= (here >>> d) | (next << (64 - d));
                }
                output[at] = (hits ^ invert) & (at == last ? tailMask : -1L);
                previous = here;
                here = next;
            }
        }
    }

    private static void verticalBinaryFilter(long[] source, long[] output, int stride, int height,
            boolean maximum) {
        for (int y = 0; y < height; y++) {
            int first = Math.max(0, y - RADIUS) * stride;
            int last = Math.min(height - 1, y + RADIUS) * stride;
            int dest = y * stride;
            System.arraycopy(source, first, output, dest, stride);
            if (maximum) {
                for (int at = first + stride; at <= last; at += stride)
                    for (int x = 0; x < stride; x++) output[dest + x] |= source[at + x];
            } else {
                for (int at = first + stride; at <= last; at += stride)
                    for (int x = 0; x < stride; x++) output[dest + x] &= source[at + x];
            }
        }
    }

    private static boolean bright(byte[] gray) {
        int[] histogram = new int[256];
        for (byte value : gray) histogram[value & 255]++;
        return quantile(histogram, gray.length, .1) > .94
                && quantile(histogram, gray.length, .5) > .98;
    }

    private static double quantile(int[] histogram, int count, double fraction) {
        double position = (count - 1) * fraction;
        int low = (int) position;
        int high = (int) Math.ceil(position);
        int cumulative = 0;
        float lower = 0f;
        for (int value = 0; value < 256; value++) {
            int previous = cumulative;
            cumulative += histogram[value];
            if (previous <= low && cumulative > low) lower = value / 255f;
            if (cumulative > high) {
                return lower + (value / 255f - lower) * (position - low);
            }
        }
        throw new IllegalArgumentException("Empty grayscale histogram");
    }

    private static byte[] close(byte[] source, int width, int height) {
        byte[] temporary = new byte[source.length];
        byte[] result = new byte[source.length];
        if (width >= 64 && height >= 64 && Math.max(width, height) <= 16_384) {
            int longest = Math.max(width, height);
            byte[] strip = new byte[PAPER_STRIP_ROWS * longest];
            byte[] prefixes = new byte[longest], suffixes = new byte[longest];
            // The two minimum passes commute. Preserve the clipped rectangle.
            filterBlocked(source, temporary, width, height, true, true, strip, prefixes, suffixes);
            filterBlocked(temporary, result, height, width, true, false, strip, prefixes, suffixes);
            filterBlocked(result, temporary, height, width, false, true, strip, prefixes, suffixes);
            filterBlocked(temporary, result, width, height, false, false, strip, prefixes, suffixes);
            return result;
        }
        filter(source, temporary, width, height, false, true);
        filter(temporary, result, width, height, true, true);
        filter(result, temporary, width, height, false, false);
        filter(temporary, result, width, height, true, false);
        return result;
    }

    private static final int PAPER_STRIP_ROWS = 16;

    private static void filterBlocked(byte[] source, byte[] output, int width, int height,
            boolean maximum, boolean transpose, byte[] strip, byte[] prefixes, byte[] suffixes) {
        // Negating an unsigned byte's order lets both passes use the same row kernel.
        int invert = maximum ? 0 : 255;
        for (int firstRow = 0; firstRow < height; firstRow += PAPER_STRIP_ROWS) {
            int rows = Math.min(PAPER_STRIP_ROWS, height - firstRow);
            for (int row = 0; row < rows; row++) {
                int base = (firstRow + row) * width;
                int dest = transpose ? row * width : base;
                filterBlockRow(source, base, transpose ? strip : output,
                        dest, width, invert, prefixes, suffixes);
            }
            if (transpose) {
                for (int column = 0; column < width; column++) {
                    int dest = column * height + firstRow;
                    for (int row = 0, at = column; row < rows; row++, at += width)
                        output[dest + row] = strip[at];
                }
            }
        }
    }

    private static void filterBlockRow(byte[] source, int base, byte[] target,
            int dest, int width, int invert, byte[] prefixes, byte[] suffixes) {
        int diameter = 2 * RADIUS + 1;
        // A complete window is the union of a suffix and a prefix from
        // adjacent blocks, or exactly one whole block.
        for (int left = 0; left < width; left += diameter) {
            int right = Math.min(width, left + diameter);
            int prefix = (source[base + left] & 255) ^ invert;
            int suffix = (source[base + right - 1] & 255) ^ invert;
            prefixes[left] = (byte) prefix;
            suffixes[right - 1] = (byte) suffix;
            for (int x = left + 1, y = right - 2; x < right; x++, y--) {
                prefix = Math.max(prefix, (source[base + x] & 255) ^ invert);
                suffix = Math.max(suffix, (source[base + y] & 255) ^ invert);
                prefixes[x] = (byte) prefix;
                suffixes[y] = (byte) suffix;
            }
        }
        for (int x = 0; x < RADIUS; x++)
            target[dest + x] = (byte) ((prefixes[x + RADIUS] & 255) ^ invert);
        for (int x = RADIUS; x < width - RADIUS; x++) {
            int left = suffixes[x - RADIUS] & 255, right = prefixes[x + RADIUS] & 255;
            target[dest + x] = (byte) (Math.max(left, right) ^ invert);
        }
        // The final block's suffix already covers an interval clipped to it.
        int lastBlock = (width - 1) / diameter * diameter;
        for (int x = width - RADIUS; x < width; x++) {
            int first = x - RADIUS;
            int left = suffixes[first] & 255, right = prefixes[width - 1] & 255;
            target[dest + x] = (byte) ((first >= lastBlock ? left : Math.max(left, right)) ^ invert);
        }
    }

    private static float[] close(float[] source, int width, int height) {
        float[] temporary = new float[source.length];
        float[] result = new float[source.length];
        filter(source, temporary, width, height, false, true);
        filter(temporary, result, width, height, true, true);
        filter(result, temporary, width, height, false, false);
        filter(temporary, result, width, height, true, false);
        return result;
    }

    private static void filter(
            byte[] source,
            byte[] output,
            int width,
            int height,
            boolean vertical,
            boolean maximum) {
        int length = vertical ? height : width;
        int lines = vertical ? width : height;
        int step = vertical ? width : 1;
        int[] queue = new int[length];
        for (int line = 0; line < lines; line++) {
            int base = vertical ? line : line * width;
            int head = 0, tail = 0, next = 0;
            for (int position = 0; position < length; position++) {
                int right = Math.min(length - 1, position + RADIUS);
                while (next <= right) {
                    int value = source[base + next * step] & 255;
                    while (tail > head) {
                        int previous = source[base + queue[tail - 1] * step] & 255;
                        if (maximum ? previous > value : previous < value) break;
                        tail--;
                    }
                    queue[tail++] = next++;
                }
                while (queue[head] < position - RADIUS) head++;
                output[base + position * step] = source[base + queue[head] * step];
            }
        }
    }

    private static void filter(
            float[] source,
            float[] output,
            int width,
            int height,
            boolean vertical,
            boolean maximum) {
        int length = vertical ? height : width;
        int lines = vertical ? width : height;
        int step = vertical ? width : 1;
        int[] queue = new int[length];
        for (int line = 0; line < lines; line++) {
            int base = vertical ? line : line * width;
            int head = 0, tail = 0, next = 0;
            for (int position = 0; position < length; position++) {
                int right = Math.min(length - 1, position + RADIUS);
                while (next <= right) {
                    float value = source[base + next * step];
                    while (tail > head) {
                        float previous = source[base + queue[tail - 1] * step];
                        if (maximum ? previous > value : previous < value) break;
                        tail--;
                    }
                    queue[tail++] = next++;
                }
                while (queue[head] < position - RADIUS) head++;
                output[base + position * step] = source[base + queue[head] * step];
            }
        }
    }

    private static float[] resizeArea(
            byte[] source, int width, int height, int targetWidth, int targetHeight) {
        float[] result = new float[targetWidth * targetHeight];
        double scaleX = width / (double) targetWidth;
        double scaleY = height / (double) targetHeight;
        for (int y = 0; y < targetHeight; y++) {
            double top = y * scaleY, bottom = (y + 1) * scaleY;
            for (int x = 0; x < targetWidth; x++) {
                double left = x * scaleX, right = (x + 1) * scaleX;
                double sum = 0.;
                for (int sy = (int) top; sy < Math.min(height, Math.ceil(bottom)); sy++) {
                    double wy = Math.min(bottom, sy + 1.) - Math.max(top, sy);
                    for (int sx = (int) left; sx < Math.min(width, Math.ceil(right)); sx++) {
                        double wx = Math.min(right, sx + 1.) - Math.max(left, sx);
                        sum += (source[sy * width + sx] & 255) * wx * wy;
                    }
                }
                result[y * targetWidth + x] = (float) (sum / (scaleX * scaleY));
            }
        }
        return result;
    }

    private static float interpolate(float[] top, float[] bottom, int left, int right, float fx, float fy) {
        float upper = top[left] * (1f - fx) + top[right] * fx;
        float lower = bottom[left] * (1f - fx) + bottom[right] * fx;
        return upper * (1f - fy) + lower * fy;
    }
}
