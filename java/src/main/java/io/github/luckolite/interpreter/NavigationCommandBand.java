// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;
import java.util.regex.Pattern;

/** A printed return needs a destination caption and a separate command at the end
 * of the preceding system. Retry both in one compact image, only for a verified sign.
 */
public final class NavigationCommandBand {
    private static final ThreadLocal<NavigationBandReader> LOCAL = new ThreadLocal<>();
    private static final Pattern PREFIX = Pattern.compile("(?i)(?:d[. ]*[sc]|dal +segno|da +capo)[. ]*al");

    private NavigationCommandBand() {}

    /** Scope the in-process host to one decoder invocation, including any camera correction. */
    public static void decode(String[] args, NavigationBandReader reader) throws Exception {
        var previous = LOCAL.get();
        LOCAL.set(reader);
        try {
            Main.main(args);
        } finally {
            if (previous == null) LOCAL.remove();
            else LOCAL.set(previous);
        }
    }

    private static NavigationBandReader reader() {
        var reader = LOCAL.get();
        if (reader != null) return reader;
        if (System.getProperty("score.reader.navigationModels") == null) return null;
        var providers = ServiceLoader.load(NavigationBandReader.class).iterator();
        return providers.hasNext() ? providers.next() : null;
    }

    static List<PlayingTechniqueDetector.Word> supplement(List<PlayingTechniqueDetector.Word> words,
            List<ScoreNavigationDetector.Glyph> signs, List<MeasureRegion> bars,
            byte[] source, int width, int height) {
        return supplement(words, signs, bars, source, width, height, NavigationCommandBand::reader);
    }

    static List<PlayingTechniqueDetector.Word> supplement(List<PlayingTechniqueDetector.Word> words,
            List<ScoreNavigationDetector.Glyph> signs, List<MeasureRegion> bars,
            byte[] source, int width, int height, java.util.function.Supplier<NavigationBandReader> getReader) {
        if (signs.isEmpty() || bars.size() < 2 || width < 1 || height < 1
                || source == null || (long) width * height != source.length) return words;
        ScoreNavigationDetector.Glyph owner = null;
        int boundary = -1;
        for (var sign : signs) {
            if (sign.kind() != ScorePlaybackDirection.Kind.CODA || sign.centerX() >= .48f) continue;
            float unit = sign.bottom() - sign.top();
            if (!(unit * height >= 12 && unit * height <= 96)) continue;
            for (int i = 1; i < bars.size(); i++) {
                var bar = bars.get(i);
                float offset = (bar.left() - sign.centerX()) * width;
                if (bar.left() >= bars.get(i - 1).left() || offset < 0 || offset > unit * height
                        || sign.bottom() < bar.top() - unit || sign.bottom() > bar.bottom()) continue;
                if (owner != null) return words;
                owner = sign;
                boundary = i;
                break;
            }
        }
        if (owner == null) return words;
        for (var word : words) {
            var kind = ScoreNavigationDetector.kind(word.text());
            if (kind != null && kind.jump() || PREFIX.matcher(word.text().strip()).lookingAt()) return words;
        }
        try {
            var host = getReader.get();
            return host == null ? words : retry(host, words, owner, source, width, height, bars, boundary);
        } catch (InterruptedException cancelled) {
            Thread.currentThread().interrupt();
        } catch (Exception | LinkageError | ServiceConfigurationError unavailable) {
            // OCR is optional. Preserve the ordinary page and its original words.
        }
        return words;
    }

    private static List<PlayingTechniqueDetector.Word> retry(NavigationBandReader host,
            List<PlayingTechniqueDetector.Word> words, ScoreNavigationDetector.Glyph sign,
            byte[] source, int width, int height, List<MeasureRegion> bars, int boundary) throws Exception {
        int unit = Math.round((sign.bottom() - sign.top()) * height);
        int x = Math.round(sign.centerX() * width), base = Math.round(sign.bottom() * height);
        int top = Math.max(0, base - 7 * unit), bottom = Math.min(height, base + Math.round(unit * 3.5f));
        int left = (int) (.48 * width), stride = width - left;
        float slope = endingSlope(bars, boundary, width, height);
        int edge = Math.round(bars.get(boundary - 1).right() * width);
        if (slope != 0) {
            int under = Math.round(bars.get(boundary - 1).bottom() * height);
            left = Math.max(0, edge - 10 * unit);
            stride = Math.min(width - left, 13 * unit);
            top = Math.max(0, under - 3 * unit);
            bottom = Math.min(height, under + 3 * unit);
        }
        int captionLeft = Math.max(0, x - unit * 10), captionRight = x - Math.round(unit * (slope == 0 ? 1.6f : 2.5f));
        int captionHeight = Math.min(height - base, 3 * unit), captionStart = bottom - top + unit;
        int rows = (captionStart + captionHeight + unit + 15) & ~15;
        if (top >= bottom || left >= width || stride <= 0 || captionHeight < unit || captionLeft >= captionRight || captionRight - captionLeft + unit > stride
                || (long) stride * rows > 1_000_000) return words;
        byte[] packed = new byte[stride * rows];
        Arrays.fill(packed, (byte) 255);
        if (slope == 0) {
            for (int y = 0; y < bottom - top; y++)
                System.arraycopy(source, (top + y) * width + left, packed, y * stride, stride);
        } else {
            for (int col = 0; col < stride; col++) {
                float shift = (col + left - edge) * slope;
                int first = (int) Math.floor(shift);
                float blend = shift - first;
                for (int y = Math.max(0, -top - first);
                        y < Math.min(bottom - top, height - top - first - 1); y++) {
                    int at = (top + first + y) * width + left + col;
                    packed[y * stride + col] = (byte) Math.round(
                            (source[at] & 255) * (1 - blend) + (source[at + width] & 255) * blend);
                }
            }
        }
        for (int y = 0; y < captionHeight; y++)
            System.arraycopy(source, (base + y) * width + captionLeft, packed,
                    (captionStart + y) * stride + unit, captionRight - captionLeft);

        PlayingTechniqueDetector.Word command = null, caption = null;
        for (var line : host.read(packed, stride, rows)) {
            if (!(line.confidence() >= .80f && line.confidence() <= 1 && line.left() >= 0
                    && line.right() > line.left() && line.right() <= stride && line.top() >= 0
                    && line.bottom() > line.top() && line.bottom() <= rows)) continue;
            String text = line.text().strip();
            if (text.equalsIgnoreCase("Coda")) {
                if (line.top() < captionStart || line.bottom() > captionStart + captionHeight
                        || line.left() < unit || line.right() > captionRight - captionLeft + unit) continue;
                if (caption != null) return words;
                caption = translate(text, line, captionLeft - unit, base - captionStart, width, height, 0, 0);
            } else {
                if (line.bottom() > bottom - top) continue;
                // Some recognizers include an unknown token for the attached sign.
                // Keep its ink inside the box. The detector must verify that suffix.
                if (text.endsWith("\ufffd")) text = text.substring(0, text.length() - 1).trim();
                if (!PREFIX.matcher(text).matches()) continue;
                if (command != null) return words;
                command = translate(text, line, left, top, width, height, edge, slope);
            }
        }
        if (command == null || caption == null) return words;
        var result = new ArrayList<>(words);
        if (words.stream().noneMatch(w -> w.text().strip().equalsIgnoreCase("Coda"))) result.add(caption);
        result.add(command);
        return result;
    }

    // Match the final three physical bars used by tilted suffix verification.
    private static float endingSlope(List<MeasureRegion> bars, int boundary, int width, int height) {
        if (boundary < 3) return 0;
        var end = bars.get(boundary - 1);
        var middle = bars.get(boundary - 2);
        var start = bars.get(boundary - 3);
        if (start.right() > middle.left() || middle.right() > end.left()) return 0;
        float dx = (end.left() + end.right() - start.left() - start.right()) * width;
        float dy = (end.top() + end.bottom() - start.top() - start.bottom()) * height;
        float slope = dy / dx;
        return Math.abs(slope) >= .08f && Math.abs(slope) <= .4f ? slope : 0;
    }

    private static PlayingTechniqueDetector.Word translate(String text, NavigationBandReader.Line line,
            int x, int y, int width, int height, int edge, float slope) {
        float a = slope * (x + line.left() - edge), b = slope * (x + line.right() - edge);
        float top = y + line.top() + Math.min(a, b), bottom = y + line.bottom() + Math.max(a, b);
        if (top < 0 || bottom > height) return null;
        return new PlayingTechniqueDetector.Word(text,
                (x + line.left()) / width, top / height,
                (x + line.right()) / width, bottom / height);
    }
}
