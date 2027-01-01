// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static io.github.luckolite.interpreter.TempoChangeDetector.ACCEPTS_ROOT_EQUALS;
import static io.github.luckolite.interpreter.TempoChangeDetector.APPROXIMATE_EQUATION;
import static io.github.luckolite.interpreter.TempoChangeDetector.CHECKS_LOW_RATE_TWICE;
import static io.github.luckolite.interpreter.TempoChangeDetector.DECIMAL_EQUATION;
import static io.github.luckolite.interpreter.TempoChangeDetector.ISOLATED_DIGITS;
import static io.github.luckolite.interpreter.TempoChangeDetector.MIN_HALF_NOTE_RATE;
import static io.github.luckolite.interpreter.TempoChangeDetector.PROVES_SPLIT_DECIMALS;
import static io.github.luckolite.interpreter.TempoChangeDetector.RANGE_EQUATION;
import static io.github.luckolite.interpreter.TempoChangeDetector.SKIPS_EMPTY_TEMPO_SEARCH;

import io.github.luckolite.interpreter.TempoChangeDetector.BeatGlyph;
import io.github.luckolite.interpreter.TempoChangeDetector.ProvedTempo;
import io.github.luckolite.interpreter.TempoChangeDetector.TempoRange;

/** Optical proof and measure ownership of printed tempo equations. */
final class TempoEquationDetection {
    static List<MeasureNumberReconciler.NumberToken> withIsolatedDigits(
            List<MeasureNumberReconciler.NumberToken> tokens,
            List<PlayingTechniqueDetector.Word> words,
            byte[] gray,
            int width,
            int height) {
        var result = new ArrayList<>(tokens);
        if (gray == null || gray.length != width * height) return List.copyOf(result);
        for (var word : words) {
            String text = word.text().trim();
            // A split OCR word can retain the equation's closing parenthesis or bracket.
            // Its original raster box still has to prove both the equals sign and beat note.
            var isolated = ISOLATED_DIGITS.matcher(text);
            boolean merged = !isolated.matches();
            MeasureNumberReconciler.NumberToken token;
            if (merged) {
                token = equalsPrefixedDigits(word, gray, width, height);
                if (token == null) continue;
            } else {
                int value = Integer.parseInt(isolated.group(1));
                if (value < MIN_HALF_NOTE_RATE || value > 400) continue;
                token =
                        new MeasureNumberReconciler.NumberToken(
                                value, word.left(), word.top(), word.right(), word.bottom());
            }
            int value = token.value();
            int equals = TempoEquationInk.equalsSignLeft(token, gray, width, height);
            // Padding on an isolated OCR number can hide a compact pale equation.
            if (equals < 0 && (merged || (token.bottom() - token.top()) * height > 24
                    || (token.right() - token.left()) * width > 64)) continue;
            var bounded = TempoEquationInk.printedDigitBounds(token, gray, width, height);
            if (equals < 0 && (bounded.top() > token.top() || bounded.bottom() < token.bottom())
                    && (bounded.bottom() - bounded.top()) * height <= 12.5f)
                equals = TempoEquationInk.equalsSignLeft(bounded, gray, width, height);
            if (equals < 0) continue;
            {
                int[] anchor = {-1};
                int digitHeight = TempoEquationInk.printedDigitHeight(bounded, gray, width, height);
                double unit =
                        TempoEquationInk.printedBeatUnitWithDigitHeight(
                                bounded, gray, width, height, equals, 200, digitHeight, anchor);
                if (CHECKS_LOW_RATE_TWICE) {
                    if (value < 30) {
                        if ((unit != 2 && unit != 3)
                                || TempoEquationInk.printedBeatUnitWithDigitHeight(
                                        bounded, gray, width, height, equals, 165, digitHeight, null) != unit)
                            continue;
                    } else if (!Double.isFinite(unit)) {
                        unit = TempoEquationInk.printedBeatUnitWithDigitHeight(
                                bounded, gray, width, height, equals, 165, digitHeight, anchor);
                    }
                    if (!Double.isFinite(unit) || anchor[0] < 0) continue;
                } else {
                    if (!Double.isFinite(unit))
                        unit =
                                TempoEquationInk.printedBeatUnitWithDigitHeight(
                                        bounded, gray, width, height, equals, 165, digitHeight, anchor);
                    if (!Double.isFinite(unit) || anchor[0] < 0 || value < 24 && unit < 2) continue;
                }
                // The printed beat note owns the direction start, before OCR's equals/digit edge.
                token =
                        new MeasureNumberReconciler.NumberToken(
                                value,
                                bounded.left(),
                                bounded.top(),
                                bounded.right(),
                                bounded.bottom(),
                                anchor[0] / (float) width);
            }
            final var accepted = token;
            // Replace only an overlapping OCR estimate that cannot prove its equals sign.
            result.removeIf(
                    old ->
                            old.value() == accepted.value()
                                    && old.left() < word.right()
                                    && old.right() > word.left()
                                    && old.top() < word.bottom()
                                    && old.bottom() > word.top()
                                    && TempoEquationInk.equalsSignLeft(old, gray, width, height) < 0);
            if (result.stream()
                    .noneMatch(
                            old ->
                                    old.value() == accepted.value()
                                            && old.left() < word.right()
                                            && old.right() > word.left()
                                            && old.top() < word.bottom()
                                            && old.bottom() > word.top())) result.add(accepted);
        }
        return List.copyOf(result);
    }

    private static MeasureNumberReconciler.NumberToken equalsPrefixedDigits(
            PlayingTechniqueDetector.Word word, byte[] gray, int width, int height) {
        String text = word.text().trim();
        var match =
                java.util.regex.Pattern.compile(
                                ACCEPTS_ROOT_EQUALS
                                    ? "^(?:[Jj♩♪√]\\s*\\.?\\s*)?=\\s*([0-9]{2,3})(?![0-9])"
                                    : "^(?:[Jj♩♪]\\s*\\.?\\s*)?=\\s*([0-9]{2,3})(?![0-9])")
                        .matcher(text);
        if (!match.find() || text.substring(match.end()).trim().matches("[-–—/].*|[.,]\\s*[0-9].*"))
            return null;
        int value = Integer.parseInt(match.group(1)), digits = match.group(1).length();
        if (value < MIN_HALF_NOTE_RATE
                || value > 400
                || width < 1
                || height < 1
                || gray.length != (long) width * height
                || !Float.isFinite(word.left())
                || !Float.isFinite(word.right())
                || !Float.isFinite(word.top())
                || !Float.isFinite(word.bottom())
                || word.left() < 0
                || word.top() < 0
                || word.right() > 1
                || word.bottom() > 1) return null;
        int left = Math.round(word.left() * width),
                right = Math.min(width - 1, Math.round(word.right() * width));
        int top = Math.round(word.top() * height),
                bottom = Math.min(height - 1, Math.round(word.bottom() * height));
        int w = right - left + 1, h = bottom - top + 1;
        if (w < 1 || h < 3 || (long) w * h > 500_000) return null;
        boolean[] seen = new boolean[w * h];
        int[] queue = new int[w * h];
        List<int[]> parts = new ArrayList<>();
        for (int sy = 0; sy < h; sy++)
            for (int sx = 0; sx < w; sx++) {
                int seed = sy * w + sx;
                if (seen[seed] || (gray[(top + sy) * width + left + sx] & 255) > 155) continue;
                int read = 0, count = 1, minX = sx, maxX = sx, minY = sy, maxY = sy;
                seen[seed] = true;
                queue[0] = seed;
                while (read < count) {
                    int at = queue[read++], x = at % w, y = at / w;
                    minX = Math.min(minX, x);
                    maxX = Math.max(maxX, x);
                    minY = Math.min(minY, y);
                    maxY = Math.max(maxY, y);
                    for (int dy = -1; dy <= 1; dy++)
                        for (int dx = -1; dx <= 1; dx++) {
                            int nx = x + dx, ny = y + dy;
                            if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue;
                            int next = ny * w + nx;
                            if (!seen[next]
                                    && (gray[(top + ny) * width + left + nx] & 255) <= 155) {
                                seen[next] = true;
                                queue[count++] = next;
                            }
                        }
                }
                if (count >= 3)
                    parts.add(new int[] {left + minX, top + minY, left + maxX, top + maxY, count});
            }
        parts.sort(Comparator.comparingInt(p -> p[0]));
        int[] first = null, previous = null;
        int n = 0, l = width, r = -1, t = height, b = -1;
        for (int[] part : parts) {
            int pw = part[2] - part[0] + 1, ph = part[3] - part[1] + 1;
            if (ph < h * .35f) continue;
            if (first == null && TempoEquationInk.beforePrintedEquals(part, parts, h)) continue;
            if (pw > ph * .95f) return null;
            if (first == null) first = part;
            int fh = first[3] - first[1] + 1;
            if (Math.abs(part[1] - first[1]) > Math.max(2, fh * .2f)
                    || Math.abs(part[3] - first[3]) > Math.max(2, fh * .2f)
                    || previous != null
                            && (part[0] <= previous[2] || part[0] - previous[2] > fh * .65f))
                return null;
            l = Math.min(l, part[0]);
            r = Math.max(r, part[2]);
            t = Math.min(t, part[1]);
            b = Math.max(b, part[3]);
            previous = part;
            if (++n == digits) break;
        }
        return n == digits
                ? new MeasureNumberReconciler.NumberToken(
                        value,
                        l / (float) width,
                        t / (float) height,
                        r / (float) width,
                        b / (float) height)
                : null;
    }

    private static final java.util.regex.Pattern SHORT_PULSE =
            java.util.regex.Pattern.compile("=\\s*([1-9][0-9]{1,2})");

    record CompactPulse(MeasureNumberReconciler.NumberToken digits, int equalsLeft, double unit) {}

    // A reduced beat glyph may be no taller than the adjacent rate. Only accept a complete
    // equation inside one OCR box, with independent evidence for each digit and both rules.
    // An underline can join a tempo pulse to the rest of an OCR caption.
    // Require visual digit groups and a proved beat before offering any rate.
    private static final java.util.regex.Pattern CAPTION_PULSE =
            java.util.regex.Pattern.compile("^[Jj♩♪]\\s*=\\s*([1-9][0-9]{1,2})\\s+\\p{L}[^0-9=]*$");
    private static final java.util.regex.Pattern DASH_PULSE =
            java.util.regex.Pattern.compile(
                    "^\\p{L}[^0-9()=]{0,60}\\(\\s*[dJj♩]\\s*[-–—]\\s*([1-9][0-9]{1,2})\\.?\\s*\\)$");

    private static CompactPulse captionPulse(
            PlayingTechniqueDetector.Word word, byte[] gray, int w, int h) {
        String text = word.text().strip();
        if (text.length() > 256 || text.length() < 5) return null;
        boolean dash = text.indexOf('=') < 0;
        var match = (dash ? DASH_PULSE : CAPTION_PULSE).matcher(text);
        if (!match.matches()
                || !(word.left() >= 0
                        && word.right() <= 1
                        && word.top() >= 0
                        && word.bottom() <= 1
                        && word.right() > word.left()
                        && word.bottom() > word.top())) return null;
        int rate = Integer.parseInt(match.group(1)), count = match.group(1).length();
        int left = Math.round(word.left() * w),
                right = Math.min(w - 1, Math.round(word.right() * w));
        int top = Math.round(word.top() * h),
                bottom = Math.min(h - 1, Math.round(word.bottom() * h));
        int span = bottom - top + 1;
        if (rate < 30
                || rate > 400
                || span < 12
                || right <= left
                || (long) span * (right - left + 1) > 500000) return null;
        // Skip the lower margin where a pencil stroke can bridge the digits.
        int low = bottom - span / 5;
        var parts = new ArrayList<int[]>();
        int[] current = null;
        for (int x = left; x <= right; x++) {
            int lo = low, hi = top;
            for (int y = top; y <= low; y++)
                if ((gray[y * w + x] & 255) <= 150) {
                    lo = Math.min(lo, y);
                    hi = y;
                }
            if (lo >= hi || parts.isEmpty() && hi - lo < span / 8) continue;
            if (current == null || x - current[2] > 2) {
                if (!dash && parts.size() == count + 2) break;
                current = new int[] {x, lo, x, hi};
                parts.add(current);
                if (parts.size() > 80) return null;
            } else {
                current[1] = Math.min(current[1], lo);
                current[2] = x;
                current[3] = Math.max(current[3], hi);
            }
        }
        int first = dash ? parts.size() - count - 1 : 2;
        if (first < (dash ? 3 : 2) || first + count > parts.size()) return null;
        int[] beat = parts.get(first - 2), sign = parts.get(first - 1), number = parts.get(first);
        int size = number[3] - number[1] + 1, length = sign[2] - sign[0] + 1;
        if (size < span * .27f
                || size > span * .68f
                || length < size * .45f
                || length > size * 1.3f
                || sign[0] - beat[2] > size
                || number[0] - sign[2] > size
                || sign[1] <= number[1]
                || sign[3] >= number[3]
                || beat[1] >= number[1] - size * .25f
                || Math.abs(beat[3] - number[3]) > size * .25f) return null;
        for (int i = first; i < first + count; i++) {
            var digit = parts.get(i);
            if (Math.abs(digit[1] - number[1]) > size * .18f
                    || Math.abs(digit[3] - number[3]) > size * .18f
                    || digit[2] - digit[0] >= size
                    || digit[0] - parts.get(i - 1)[2] > size * .8f) return null;
        }
        var token =
                new MeasureNumberReconciler.NumberToken(
                        rate,
                        number[0] / (float) w,
                        number[1] / (float) h,
                        parts.get(first + count - 1)[2] / (float) w,
                        number[3] / (float) h,
                        word.left());
        int eq = sign[0];
        if (dash) {
            int thick = sign[3] - sign[1] + 1;
            if (thick > size * .3f || length < .7f * size || sign[1] < number[1] + size * .35f)
                return null;
            int ink = 0;
            for (int y = sign[1]; y <= sign[3]; y++)
                for (int x = eq; x <= sign[2]; x++) if ((gray[y * w + x] & 255) <= 155) ink++;
            if (ink < length * thick * .55f) return null;
        } else {
            eq = TempoEquationInk.equalsSignLeft(token, gray, w, h);
            if (eq < 0 || Math.abs(eq - sign[0]) > .3f * size) return null;
        }
        double unit = TempoEquationInk.printedBeatUnit(token, gray, w, h, eq);
        return Double.isFinite(unit) ? new CompactPulse(token, eq, unit) : null;
    }

    static CompactPulse compactPulse(PlayingTechniqueDetector.Word word, byte[] gray, int w, int h) {
        var text = word.text().strip();
        if (!text.startsWith("=") || text.length() > 12) return null;
        var match = SHORT_PULSE.matcher(text);
        if (!match.matches() || !(word.left() >= 0 && word.right() <= 1 && word.top() >= 0
                && word.bottom() <= 1 && word.right() > word.left() && word.bottom() > word.top())) return null;
        int value = Integer.parseInt(match.group(1)), count = match.group(1).length();
        int left = Math.round(word.left() * w), right = Math.min(w - 1, Math.round(word.right() * w));
        int top = Math.round(word.top() * h), bottom = Math.min(h - 1, Math.round(word.bottom() * h));
        int span = bottom - top + 1;
        if (value < 30 || value > 400 || span < 18 || span > 128
                || right - left < span || right - left > span * 5) return null;
        int[] starts = new int[count + 2], ends = new int[count + 2];
        int groups = 0;
        // Ignore ink from the following system at the bottom of a padded text box.
        int low = bottom - span / 8;
        for (int x = left; x <= right; x++) {
            boolean ink = false;
            for (int y = top; y <= low && !ink; y++) ink = (gray[y * w + x] & 255) <= 130;
            if (!ink) continue;
            if (groups == 0 || x > ends[groups - 1] + 1) {
                if (groups == starts.length) return null;
                starts[groups++] = x;
            }
            ends[groups - 1] = x;
        }
        if (groups != starts.length) return null;
        int first = low, last = top;
        for (int i = 2; i < groups; i++) {
            int a = low, b = top;
            for (int y = top; y <= low; y++)
                for (int x = starts[i]; x <= ends[i]; x++)
                    if ((gray[y * w + x] & 255) <= 130) {
                        a = Math.min(a, y);
                        b = Math.max(b, y);
                    }
            if (b - a < span * .33f || b - a > span * .73f
                    || ends[i] - starts[i] >= b - a
                    || i > 2 && (Math.abs(a - first) > span * .1f || Math.abs(b - last) > span * .1f))
                return null;
            first = Math.min(first, a);
            last = Math.max(last, b);
        }
        int size = last - first + 1, eq = starts[1], length = ends[1] - eq + 1;
        if (length < size * .48f || length > size || starts[2] - ends[1] > size
                || eq - ends[0] > size || ends[0] - starts[0] < size * .22f) return null;
        int lines = 0, previous = -2, upper = 0;
        for (int y = first; y <= last; y++) {
            int hits = 0;
            for (int x = eq; x <= ends[1]; x++) if ((gray[y * w + x] & 255) <= 125) hits++;
            if (hits < length * .6f) continue;
            if (previous + 1 != y) {
                if (++lines == 1) upper = y;
                else if (y - upper < size * .2f || y - upper > size * .55f) return null;
            }
            previous = y;
        }
        if (lines != 2 || upper <= first || previous >= last) return null;
        int stem = -1, tip = -1, foot = -1;
        for (int x = starts[0]; x < eq - Math.max(2, size / 8); x++) {
            int a = last, b = first, ink = 0;
            for (int y = first; y <= last; y++)
                if ((gray[y * w + x] & 255) <= 220) {
                    a = Math.min(a, y);
                    b = y;
                    ink++;
                }
            if (ink >= size * .68f && a <= first + size * .16f) {
                if (stem < 0) stem = x;
                tip = x;
            }
            if (b >= last - size * .22f && ink >= size * .12f) foot = x;
        }
        if (stem < 0 || stem - starts[0] < size * .18f || stem - starts[0] > size * .52f
                || tip - stem > size * .26f || foot < stem || foot >= eq - size * .15f) return null;
        int core = 0;
        for (int y = first; y <= last; y++)
            for (int x = starts[0]; x < eq - Math.max(2, size / 8); x++) {
                int sample = gray[y * w + x] & 255;
                if (y < first + size * .42f && (x < stem - 1 || x > tip + 1) && sample < 190) return null;
                if (x < stem && y > first + size * .6f && sample < 110) core++;
            }
        if (core < size * size * .035f || foot - tip > size * .38f) return null;
        var digits = new MeasureNumberReconciler.NumberToken(value, starts[2] / (float) w,
                first / (float) h, ends[groups - 1] / (float) w, last / (float) h, starts[0] / (float) w);
        return new CompactPulse(digits, eq, foot - tip >= Math.round(size * .16f) ? 1.5 : 1);
    }



    private static final java.util.regex.Pattern HEADED_RATE =
            java.util.regex.Pattern.compile("[\\p{L}\\p{M}]{2,32}\\h*=\\h*([1-9][0-9]{1,2})");

    /** A skewed OCR box can swallow the right edge of a blurred equals sign. Recover only
     * a matching heading with a separate numeral, a two-ridge sign and a stemmed beat. */
    static int[] blurredHeading(MeasureNumberReconciler.NumberToken token,
            List<PlayingTechniqueDetector.Word> words, byte[] gray, int w, int h) {
        if (words == null || words.isEmpty() || words.size() > 10000 || token.value() < 30 || token.value() > 300
                || !(token.annotationLeft() >= 0 && token.annotationLeft() < token.left()
                && token.left() < token.right() && token.right() <= 1
                && token.top() >= 0 && token.top() < token.bottom() && token.bottom() <= 1)) return null;
        int span = Math.round((token.bottom() - token.top()) * h);
        int left = Math.round(token.left() * w), right = Math.min(w - 1, Math.round(token.right() * w));
        if (span < 28 || span > 240 || right - left < span * .5f || right - left > span * 2f) return null;
        boolean paired = false;
        for (var word : words) {
            if (word == null || word.text() == null || word.text().length() > 64
                    || Math.abs(word.left() - token.annotationLeft()) * w > span * .2f
                    || Math.abs(word.right() - token.right()) * w > span * .2f
                    || Math.abs(word.bottom() - token.bottom()) * h > span * .3f
                    || Math.abs(word.top() - token.top()) * h > span * .4f) continue;
            var match = HEADED_RATE.matcher(word.text().strip());
            if (match.matches() && Integer.parseInt(match.group(1)) == token.value()) {
                paired = true;
                break;
            }
        }
        if (!paired) return null;
        int middle = Math.round((token.top() + token.bottom()) * h * .5f);
        int top = middle - span / 4, bottom = middle + Math.round(span * .30f);
        int limit = Math.max(0, left - span);
        int[] starts = new int[5], ends = new int[5], ys = new int[5], ye = new int[5];
        int groups = 0;
        for (int x = right; x >= limit && groups < 5; x--) {
            if (!TempoEquationInk.tempoColumnHasInk(gray, w, x, top, bottom)) continue;
            ends[groups] = x;
            ys[groups] = bottom;
            while (x >= limit && TempoEquationInk.tempoColumnHasInk(gray, w, x, top, bottom)) {
                for (int y = top; y <= bottom; y++) if ((gray[y * w + x] & 255) <= 155) {
                    ys[groups] = Math.min(ys[groups], y);
                    ye[groups] = Math.max(ye[groups], y);
                }
                x--;
            }
            starts[groups++] = x + 1;
        }
        int digits = token.value() < 100 ? 2 : 3;
        for (int i = 2; i <= digits && i + 1 < groups; i++) {
            int dt = ys[0], db = ye[0];
            for (int n = 1; n < i; n++) {
                dt = Math.min(dt, ys[n]);
                db = Math.max(db, ye[n]);
            }
            int size = db - dt + 1, dl = starts[i - 1], dr = ends[0];
            int x0 = starts[i], x1 = ends[i], y0 = ys[i], y1 = ye[i];
            if (size < 12 || dt <= top || db >= bottom || size > span * .62f
                    || dr - dl < size * digits * .45f || dr - dl > size * digits * .92f
                    || Math.abs(left - (x0 + x1)/2) > size * .52f
                    || dl - x1 > size || dl - x1 < size * .16f
                    || x1 - x0 < size * .42f || x1 - x0 > size
                    || y1 - y0 < size * .20f || y1 - y0 > size * .5f
                    || y0 <= dt || y1 >= db || ye[i + 1] < db - size * .35f
                    || ye[i + 1] > db + size * .2f || x0 - ends[i + 1] > size * .85f
                    || ends[i + 1] - starts[i + 1] < size * .3f || ends[i + 1] - starts[i + 1] > size * .75f)
                continue;
            boolean aligned = true;
            for (int n = 0; n < i; n++) {
                if (ye[n] - ys[n] < size * .67f) aligned = false;
            }
            if (!aligned) continue;
            int separated = 0, center = (y0 + y1)/2;
            for (int x = x0; x <= x1; x++) {
                int upper = 255, lower = 255;
                for (int y = y0; y <= center - 2; y++) upper = Math.min(upper, gray[y * w + x] & 255);
                for (int y = center + 2; y <= y1; y++) lower = Math.min(lower, gray[y * w + x] & 255);
                int p = center * w + x;
                int valley = Math.max(gray[p] & 255, Math.max(gray[p - w] & 255, gray[p + w] & 255));
                if (valley >= Math.max(upper, lower) + 5) separated++;
            }
            if (separated < Math.max(3, Math.round((x1 - x0 + 1) * .2f))) continue;
            int flank = Math.round(size * .25f);
            for (int x = ends[i + 1] - flank; x <= ends[i + 1]; x++) {
                int count = 0;
                if (x < flank || x + flank >= w || dt < flank) continue;
                for (int y = dt - flank; y < dt + flank; y++) {
                    int p = y * w + x;
                    if ((gray[p] & 255) + 9 < Math.min(gray[p - flank] & 255, gray[p + flank] & 255)) count++;
                }
                if (count >= flank * 1.6f) return new int[]{dl, dt, dr, db, x0};
            }
        }
        return null;
    }


    static boolean conflictingNumeral(ProvedTempo reading, List<ProvedTempo> alternatives) {
        for (var other : alternatives)
            if (other.digits().value() != reading.digits().value()
                    && sameNumeralInk(reading.digits(), reading.equalsLeft(), other.digits(), other.equalsLeft()))
                return true;
        return false;
    }

    private static boolean sameNumeralInk(MeasureNumberReconciler.NumberToken a, int firstEquals,
            MeasureNumberReconciler.NumberToken b, int secondEquals) {
        if (firstEquals < 0 || Math.abs(firstEquals - secondEquals) > 1) return false;
        float horizontal = Math.min(a.right(), b.right()) - Math.max(a.left(), b.left());
        float vertical = Math.min(a.bottom(), b.bottom()) - Math.max(a.top(), b.top());
        return horizontal > 0 && vertical > 0
                && horizontal >= .8f * Math.max(a.right() - a.left(), b.right() - b.left())
                && vertical >= .8f * Math.max(a.bottom() - a.top(), b.bottom() - b.top());
    }

    private static boolean disputedNumeral(MeasureNumberReconciler.NumberToken token, int equals,
            List<ProvedTempo> disputed) {
        for (var reading : disputed)
            if (sameNumeralInk(token, equals, reading.digits(), reading.equalsLeft())) return true;
        return false;
    }

    static List<ScoreTempoChange> detectProved(
            List<MeasureNumberReconciler.NumberToken> tokens,
            byte[] gray, int width, int height, List<MeasureRegion> measures,
            java.util.Map<MeasureNumberReconciler.NumberToken, Integer> provedEquals,
            java.util.Map<MeasureNumberReconciler.NumberToken, Double> decimalRates, TempoDirectionGeometry geometry, List<BeatGlyph> beatGlyphs,
            List<PlayingTechniqueDetector.Word> words,
            java.util.Set<MeasureNumberReconciler.NumberToken> splitDecimal,
            List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests) {
        return detectProved(tokens, gray, width, height, measures, provedEquals, decimalRates, geometry,
                beatGlyphs, words, splitDecimal, notes, rests, null, java.util.Map.of());
    }

    private static List<ScoreTempoChange> detectProved(
            List<MeasureNumberReconciler.NumberToken> tokens,
            byte[] gray, int width, int height, List<MeasureRegion> measures,
            java.util.Map<MeasureNumberReconciler.NumberToken, Integer> provedEquals,
            java.util.Map<MeasureNumberReconciler.NumberToken, Double> decimalRates, TempoDirectionGeometry geometry, List<BeatGlyph> beatGlyphs,
            List<PlayingTechniqueDetector.Word> words,
            java.util.Set<MeasureNumberReconciler.NumberToken> splitDecimal,
            List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests, List<ProvedTempo> disputed,
            java.util.Map<MeasureNumberReconciler.NumberToken, Double> compactUnits) {
        if (tokens == null
                || tokens.isEmpty()
                || gray == null
                || gray.length != width * height
                || width <= 0
                || height <= 0
                || measures == null
                || measures.isEmpty()) return List.of();
        var result = new ArrayList<ProvedTempo>();
        // Measure boxes include clefs and ledger ink above the actual staff.
        // Use a verified five-line top for direction ownership, never for score geometry.
        // The verified staff top is needed only after a token has an actual tempo equation.
        // Keep the original eager failure route for malformed lists or overflow-sized rasters.
        List<MeasureRegion> directionMeasures =
                TempoHeadingOwnership.canDeferStaffSearch(tokens, gray, width, height, measures)
                        ? null
                        : geometry.measures();
        for (MeasureNumberReconciler.NumberToken token : tokens) {
            if (token.value() < MIN_HALF_NOTE_RATE || token.value() > 400) continue;
            boolean split;
            if (PROVES_SPLIT_DECIMALS) split = splitDecimal.contains(token);
            double rate = decimalRates.getOrDefault(token, (double) token.value());
            Double compactUnit = compactUnits.get(token);
            boolean provedApproximation = provedEquals.containsKey(token);
            int equalsLeft =
                    provedApproximation
                            ? provedEquals.get(token)
                            : TempoEquationInk.equalsSignLeft(token, gray, width, height);
            if (equalsLeft < 0) {
                int[] box = blurredHeading(token, words, gray, width, height);
                if (box == null) continue;
                token = new MeasureNumberReconciler.NumberToken(token.value(),
                        box[0] / (float) width, box[1] / (float) height,
                        box[2] / (float) width, box[3] / (float) height, token.annotationLeft());
                equalsLeft = box[4];
            }
            if (directionMeasures == null)
                directionMeasures = geometry.measures();
            token = TempoEquationInk.printedDigitBounds(token, gray, width, height);
            float equationLeft = TempoEquationInk.provedEquationLeft(token, gray, width, height, equalsLeft);
            // A direction such as "Lento, poco rubato (quarter = c. 88)" starts at the
            // change; the digits can extend to the next bar. Keep their ink box for symbol
            // recognition, but attach the change to the start of its OCR direction line.
            var anchor =
                    new MeasureNumberReconciler.NumberToken(
                            token.value(),
                            token.annotationLeft(),
                            token.top(),
                            token.annotationLeft() + (token.right() - token.left()),
                            token.bottom());
            int measureIndex =
                    TempoHeadingOwnership.nearestFollowingMeasure(
                            anchor,
                            directionMeasures,
                            token.annotationLeft() >= token.left() - .001f);
            // OCR may include the tempo note/equal sign in a line starting left of
            // the first bar. The verified digits may still clearly belong to the
            // opening staff. Do not relax ink checks or relocate later directions.
            if (measureIndex < 0 && TempoHeadingOwnership.nearestFollowingMeasure(token, directionMeasures, true) == 0)
                measureIndex = 0;
            // A section label can enlarge the original direction area above the verified staff.
            // Only a complete OCR/optical equation may use that retained measure envelope.
            if (measureIndex < 0 && provedApproximation)
                measureIndex = TempoHeadingOwnership.approximateFollowingMeasure(anchor, measures);
            if (measureIndex < 0)
                measureIndex =
                        TempoHeadingOwnership.provedOpeningTempo(
                                token, gray, width, height, equalsLeft, directionMeasures, geometry, false);
            if (measureIndex < 0)
                measureIndex = provedElevatedSystemTempo(token, gray, width, height, equalsLeft, directionMeasures, geometry);
            boolean heading = measureIndex < 0;
            if (heading)
                measureIndex = TempoHeadingOwnership.sectionHeadingOwner(token, gray, width, height, equalsLeft, words, directionMeasures, geometry);
            if (measureIndex < 0) continue;
            int afterCountedRest = TempoHeadingOwnership.followingRestEquation(
                    token, gray, width, height, equalsLeft, measureIndex, directionMeasures);
            if (afterCountedRest >= 0) measureIndex = afterCountedRest;
            int namedBoundary = TempoHeadingOwnership.namedTempoBoundary(
                    token, equalsLeft, measureIndex, words, directionMeasures, gray, width, height);
            if (namedBoundary >= 0) measureIndex = namedBoundary;
            MeasureRegion measure = directionMeasures.get(measureIndex);
            float position =
                    (Math.min(anchor.left(), equationLeft) - measure.left())
                            / Math.max(.0001f, measure.right() - measure.left());
            // Engravers place the number to the right of the note/equal sign. Snap a mark printed
            // near the barline to beat zero instead of delaying the change by the text width.
            position = Math.max(0f, Math.min(1f, position));
            if (measureIndex == 0 && token.bottom() <= measure.top()) position = 0f;
            if (PROVES_SPLIT_DECIMALS) {
                if (heading || afterCountedRest >= 0 || namedBoundary >= 0 || position < .22f
                        || split && atFirstAttack(measureIndex, position, notes, rests)) position = 0f;
            } else if (heading || afterCountedRest >= 0 || namedBoundary >= 0 || position < .22f) {
                position = 0f;
            }
            double unit = TempoEquationInk.printedBeatUnit(token, gray, width, height, equalsLeft);

            if (!Double.isFinite(unit) && compactUnit != null) unit = compactUnit;
            if (!Double.isFinite(unit) && explicitBpm(token, words)) unit = 1;
            if (!Double.isFinite(unit) || rate * unit < 15 || rate * unit > 1600) continue;

            // A low printed rate must independently prove a hollow beat note at both thresholds.
            if (rate < 30 && (unit != 2 && unit != 3
                    || TempoEquationInk.printedBeatUnit(token, gray, width, height, equalsLeft, 200) != unit
                    || TempoEquationInk.printedBeatUnit(token, gray, width, height, equalsLeft, 165) != unit)) continue;
            BeatGlyph glyph = null;
            if (beatGlyphs != null) {
                int digitHeight = TempoEquationInk.printedDigitHeight(token, gray, width, height);
                int[] light = new int[8], dark = new int[8];
                double a = TempoEquationInk.printedBeatUnitWithDigitHeight(token, gray, width, height, equalsLeft, 200, digitHeight, light);
                double b = TempoEquationInk.printedBeatUnitWithDigitHeight(token, gray, width, height, equalsLeft, 165, digitHeight, dark);
                if (Double.isFinite(a) && Math.abs(a - b) < .001
                        && Math.abs(light[2] - dark[2]) <= 2 && Math.abs(light[3] - dark[3]) <= 2
                        && light[7] < measure.top() * height)
                    glyph = new BeatGlyph(
                            measureIndex, light[4], light[5], light[6], light[7], light[2], light[3]);
            }
            result.add(new ProvedTempo(
                    new ScoreTempoChange(measureIndex, position, rate * unit, unit),
                    token, equalsLeft, glyph));
        }
        result.sort(Comparator.comparingInt((ProvedTempo mark) -> mark.change().measureIndex())
                .thenComparingDouble(mark -> mark.change().positionInMeasure()));
        // Retire known partial crops before comparing independent readings of the same numeral.
        List<ProvedTempo> complete = new ArrayList<>(result.size());
        for (int first = 0; first < result.size();) {
            int measure = result.get(first).change().measureIndex();
            int end = first + 1;
            while (end < result.size() && result.get(end).change().measureIndex() == measure) end++;
            var sameMeasure = result.subList(first, end);
            for (var mark : sameMeasure)
                if (sameMeasure.size() == 1 || !TempoEquationInk.isPartialTempoAlias(mark, sameMeasure, width, height))
                    complete.add(mark);
            first = end;
        }
        List<ScoreTempoChange> deduplicated = new ArrayList<>();
        for (var mark : complete) {
            if (mark.glyph() != null) beatGlyphs.add(mark.glyph());
            if (conflictingNumeral(mark, complete)) {
                if (disputed != null) disputed.add(mark);
                continue;
            }
            var change = mark.change();
            if (!deduplicated.isEmpty()) {
                var previous = deduplicated.get(deduplicated.size() - 1);
                if (previous.measureIndex() == change.measureIndex() && previous.bpm() == change.bpm()) continue;
            }
            deduplicated.add(change);
        }
        return List.copyOf(deduplicated);
    }

    static int provedElevatedSystemTempo(
            MeasureNumberReconciler.NumberToken token, byte[] gray, int width, int height,
            int equals, List<MeasureRegion> measures, TempoDirectionGeometry geometry) {
        float cx=(token.left()+token.right())*.5f, cy=(token.top()+token.bottom())*.5f;
        for(var m:measures)if(cx>=m.left()-.025f && cx<=m.right()+.025f
                && cy>m.top()+.002f && cy<m.bottom())return -1;
        if(!Double.isFinite(TempoEquationInk.printedBeatUnit(token,gray,width,height,equals,200))
                && !Double.isFinite(TempoEquationInk.printedBeatUnit(token,gray,width,height,equals,165)))return -1;
        int found=-1;
        for(var staff:geometry.staffs()) {
            float gap=staff.gap(), y=token.bottom()*height;
            if(y>=staff.top() || staff.top()-y>gap*8)continue;
            int first=-1;
            for(int i=0;i<measures.size();i++){
                var m=measures.get(i);
                if(Math.abs(m.top()*height-staff.top())>gap*.3f || staff.bottom()>m.bottom()*height)continue;
                if(first<0 || m.left()<measures.get(first).left())first=i;
            }
            if(first<0)continue;
            var m=measures.get(first);
            if(Math.abs(token.annotationLeft()-m.left())*width>gap*3 || token.right()>m.right())continue;
            if(found>=0 && found!=first)return -1;
            found=first;
        }
        return found;
    }

    // With no OCR, a pair of touching numerals can still prove a metronome
    // mark. Require the ordinary equals and beat checks before classifying
    // the digits, and keep only one undisputed heading above the first bar.
    private static MeasureNumberReconciler.NumberToken joinedOpeningTempo(
            byte[] gray, int width, int height, List<MeasureRegion> measures) {
        if (OpeningPartTempo.firstMeasure(measures) != 0) return null;
        var bar = measures.get(0);
        int bottom = Math.round(bar.top() * height);
        int top = Math.max(0, bottom - 180);
        int left = Math.round(bar.left() * width), right = Math.round(bar.right() * width);
        if (bottom - top < 25 || right - left < 50 || right - left > 3200) return null;
        MeasureNumberReconciler.NumberToken result = null;
        var parts = PrintedTempoInk.scanCompleteComponents(gray, width, height, left, right, top, bottom);
        if (parts.size() > 300) return null;
        for (var c : parts) {
            int h = c.height(), w = c.width();
            if (h < 18 || h > 64 || w < 1.1f * h || w > 1.9f * h
                    || c.area < .24f * w * h || c.area > .7f * w * h) continue;
            int pad = Math.round(.08f * h);
            var bounds = new MeasureNumberReconciler.NumberToken(0, (c.left - pad) / (float) width,
                    (c.top - pad) / (float) height, (c.right + pad) / (float) width,
                    (c.bottom + pad) / (float) height);
            int equals = TempoEquationInk.equalsSignLeft(bounds, gray, width, height);
            if (equals < 0 || !Double.isFinite(TempoEquationInk.printedBeatUnit(
                    bounds, gray, width, height, equals))) continue;
            int valley = -1, count = h;
            for (int x = c.left + Math.round(.4f * w); x <= c.left + .6f * w; x++) {
                int ink = 0;
                for (int y = c.top; y <= c.bottom; y++)
                    if ((gray[y * width + x] & 255) < 155) ink++;
                if (ink < count) {
                    valley = x;
                    count = ink;
                }
            }
            if (count > .24f * h || valley < 0) continue;
            int rate = joinedRate(gray, width, height, c, valley, pad);
            if (rate < MIN_HALF_NOTE_RATE
                    || rate != joinedRate(gray, width, height, c, valley, pad + 1)) continue;
            if (result != null) return null;
            result = new MeasureNumberReconciler.NumberToken(rate, bounds.left(), bounds.top(),
                    bounds.right(), bounds.bottom());
        }
        return result;
    }

    private static int joinedRate(byte[] gray, int width, int height, PrintedTempoInk c, int valley, int trim) {
        var mask = new java.util.BitSet();
        var a = JoinedDigitTemplates.inspect(gray, width, height, mask, c.left, c.top + trim,
                valley, c.bottom, () -> {});
        if (a.digit() <= 0 || a.best() < .65f) return -1;
        var b = JoinedDigitTemplates.inspect(gray, width, height, mask, valley + 1, c.top + trim,
                c.right, c.bottom, () -> {});
        return b.digit() < 0 || b.best() < .65f ? -1 : a.digit() * 10 + b.digit();
    }

    // A direction above a short pickup can extend into the next bar. Search
    // only the opening heading, with a little vertical room for overhanging
    // digits. Never read a suffix of a longer number as a separate rate.
    private static ScoreTempoChange separateOpeningDigits(
            byte[] gray, int w, int h, List<MeasureRegion> measures) {
        if (OpeningPartTempo.firstMeasure(measures) != 0) return null;
        var first = measures.get(0);
        int y = Math.round(first.top() * h), x = Math.round(first.left() * w);
        var parts = PrintedTempoInk.scanCompleteComponents(gray, w, h, x - 50,
                x + Math.min(820, Math.max(320, Math.round((first.right()-first.left()) * w))),
                y - 180, y + 16);
        if (parts.isEmpty() || parts.size() > 200) return null;
        var digits = new ArrayList<PrintedTempoInk>();
        for (var c : parts) {
            int size = c.height();
            if (size >= 16 && size <= 64 && c.width() >= .25f * size && c.width() <= size
                    && c.bottom < y + .3f * size) digits.add(c);
        }
        digits.sort(Comparator.comparingInt(c -> c.left));
        ScoreTempoChange found = null;
        var mask = new java.util.BitSet();
        var group = new ArrayList<PrintedTempoInk>();
        for (var firstDigit : digits) {
            int size = firstDigit.height();
            if (firstDigit.left < x) continue;
            group.clear();
            for (var next : digits) {
                if (Math.abs(firstDigit.top - next.top) > .14f * size
                        || Math.abs(firstDigit.bottom - next.bottom) > .14f * size) continue;
                if (!group.isEmpty() && next.left - group.get(group.size() - 1).right > .34f * size) {
                    if (group.contains(firstDigit)) break;
                    group.clear();
                }
                group.add(next);
            }
            if (group.size() < 2 || group.size() > 3 || group.get(0) != firstDigit) continue;
            var token = new MeasureNumberReconciler.NumberToken(0, firstDigit.left / (float) w,
                    firstDigit.top / (float) h, group.get(group.size()-1).right / (float) w, firstDigit.bottom / (float) h);
            int eq = TempoEquationInk.equalsSignLeft(token, gray, w, h);
            if (eq < 0 || firstDigit.left-eq > 1.65f*size) continue;
            double unit = TempoEquationInk.printedBeatUnit(token, gray, w, h, eq, 125);
            if ((unit != 1 && unit != 2) || unit != TempoEquationInk.printedBeatUnit(token, gray, w, h, eq, 115))
                continue;
            int rate = 0;
            for (var d : group) {
                var glyph = JoinedDigitTemplates.inspect(gray, w, h, mask, d.left, d.top, d.right, d.bottom, () -> {});
                if (glyph.digit() < 0 || glyph.best() < .64f || glyph.best() - glyph.runner() < .08f
                        || d == firstDigit && glyph.digit() == 0) {
                    rate = -1;
                    break;
                }
                rate = 10 * rate + glyph.digit();
            }
            if (rate < MIN_HALF_NOTE_RATE || rate > 300) continue;
            if (found != null) return null;
            found = new ScoreTempoChange(0, 0, rate * unit, unit);
        }
        return found;
    }

    static List<ScoreTempoChange> detectWithWords(
            List<MeasureNumberReconciler.NumberToken> tokens,
            List<PlayingTechniqueDetector.Word> words,
            byte[] gray, int width, int height, List<MeasureRegion> measures,
            List<BeatGlyph> beatGlyphs, List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests) {
        if (words == null
                || gray == null
                || width <= 0
                || height <= 0
                || (long) width * height != gray.length)
            return TempoChangeDetector.detect(tokens, gray, width, height, measures);
        var all = new ArrayList<MeasureNumberReconciler.NumberToken>();
        if (tokens != null) all.addAll(tokens);
        if (all.isEmpty() && words.isEmpty()) {
            var opening = joinedOpeningTempo(gray, width, height, measures);
            if (opening != null) all.add(opening);
            else {
                var separate = separateOpeningDigits(gray, width, height, measures);
                if (separate != null) return List.of(separate);
            }
        }
        var proved = new java.util.HashMap<MeasureNumberReconciler.NumberToken, Integer>();
        var decimalRates = new java.util.HashMap<MeasureNumberReconciler.NumberToken, Double>();
        java.util.HashSet<MeasureNumberReconciler.NumberToken> splitDecimal;
        if (PROVES_SPLIT_DECIMALS) splitDecimal = new java.util.HashSet<>();
        for (var word : words) {
            if (word == null || word.text() == null) continue;
            var range = TempoEquationInk.printedTempoRange(word, gray, width, height);
            if (range != null) {
                // A whole OCR line owns both endpoints. Do not let a split numeral create
                // an independent tempo event inside the same printed equation.
                all.removeIf(token -> token != null && token.left() < word.right() && token.right() > word.left()
                        && token.top() < word.bottom() && token.bottom() > word.top());
                all.add(range.lower());
                proved.put(range.lower(), range.equalsLeft());
                continue;
            }
            PlayingTechniqueDetector.Word decimalWord;
            if (PROVES_SPLIT_DECIMALS) decimalWord = joinSplitDecimalEquals(word, words, width, height);
            var decimal = DECIMAL_EQUATION.matcher((PROVES_SPLIT_DECIMALS ? decimalWord : word).text().trim());
            if (decimal.matches()) {
                double rate = Double.parseDouble(decimal.group(1) + "." + decimal.group(2));
                var integerPart = equalsPrefixedDigits(
                        new PlayingTechniqueDetector.Word("=" + decimal.group(1),
                                (PROVES_SPLIT_DECIMALS ? decimalWord : word).left(), (PROVES_SPLIT_DECIMALS ? decimalWord : word).top(), (PROVES_SPLIT_DECIMALS ? decimalWord : word).right(), (PROVES_SPLIT_DECIMALS ? decimalWord : word).bottom()),
                        gray, width, height);
                if (integerPart != null && rate >= 30 && rate <= 400
                        && TempoEquationInk.hasPrintedDecimalPoint(integerPart, gray, width, height)) {
                    if (PROVES_SPLIT_DECIMALS && decimalWord != word) {
                        int equals = TempoEquationInk.equalsSignLeft(integerPart, gray, width, height);
                        if (equals < 0 || !Double.isFinite(
                                        TempoEquationInk.printedBeatUnit(integerPart, gray, width, height, equals, 200))
                                && !Double.isFinite(
                                        TempoEquationInk.printedBeatUnit(integerPart, gray, width, height, equals, 165)))
                            continue;
                        splitDecimal.add(integerPart);
                    }
                    all.add(integerPart);
                    decimalRates.put(integerPart, rate);
                }
                continue;
            }
            String text = word.text().strip();
            int open = text.indexOf('(');
            boolean wrapped = open > 0 && text.endsWith(")")
                    && open <= 96 && Character.isLetter(text.codePointAt(0));
            var match = APPROXIMATE_EQUATION.matcher(wrapped ? text.substring(open + 1, text.length() - 1).strip() : text);
            if (!match.matches()) continue;
            int value = Integer.parseInt(match.group(1)), count = match.group(1).length();
            if (value < 30
                    || value > 400
                    || !Float.isFinite(word.left())
                    || !Float.isFinite(word.right())
                    || !Float.isFinite(word.top())
                    || !Float.isFinite(word.bottom())
                    || word.left() < 0
                    || word.top() < 0
                    || word.right() > 1
                    || word.bottom() > 1) continue;
            int left = Math.round(word.left() * width),
                    right = Math.min(width - 1, Math.round(word.right() * width));
            int top = Math.round(word.top() * height),
                    bottom = Math.min(height - 1, Math.round(word.bottom() * height));
            int h = bottom - top + 1;
            if (h < 3
                    || right <= left
                    || right - left > 12 * h
                    || (long) (right - left + 1) * h > 500_000) continue;
            // The final numeral is a bounded sequence of separate vertical ink groups.
            if (wrapped) {
                while (right >= left && !TempoEquationInk.tempoColumnHasInk(gray, width, right, top, bottom)) right--;
                int closing = right;
                while (right >= left && TempoEquationInk.tempoColumnHasInk(gray, width, right, top, bottom)) right--;
                if (right <= left || closing - right > h / 3) continue;
            }
            int groups = 0, digitLeft = -1, digitRight = -1;
            boolean inside = false;
            for (int x = right; x >= left; x--) {
                boolean ink = false;
                for (int y = top; y <= bottom; y++)
                    if ((gray[y * width + x] & 255) <= 155) {
                        ink = true;
                        break;
                    }
                if (ink) {
                    if (!inside) {
                        groups++;
                        if (groups > count) break;
                    }
                    if (digitRight < 0) digitRight = x;
                    digitLeft = x;
                } else if (inside && groups == count) break;
                inside = ink;
            }
            if (groups != count || digitLeft <= left || digitRight < digitLeft) continue;
            var digits =
                    equalsPrefixedDigits(
                            new PlayingTechniqueDetector.Word(
                                    "=" + value,
                                    digitLeft / (float) width,
                                    word.top(),
                                    digitRight / (float) width,
                                    word.bottom()),
                            gray,
                            width,
                            height);
            if (digits == null) continue;
            int dh = TempoEquationInk.printedDigitHeight(digits, gray, width, height);
            if (!wrapped && digitLeft - left > dh * 7) continue;
            int equationLeft = wrapped ? Math.max(left, digitLeft - dh * 7) : left;
            int eq = TempoEquationInk.equalsSignLeft(digits, gray, width, height, 125, equationLeft);
            if (eq < 0) eq = TempoEquationInk.equalsSignLeft(digits, gray, width, height, 175, equationLeft);
            if (eq < equationLeft || digitLeft - eq > dh * 6) continue;
            int[] anchor = {-1, -1};
            double unit =
                    TempoEquationInk.printedBeatUnitWithDigitHeight(
                            digits, gray, width, height, eq, 200, dh, anchor);
            if (!Double.isFinite(unit))
                unit =
                        TempoEquationInk.printedBeatUnitWithDigitHeight(
                                digits, gray, width, height, eq, 165, dh, anchor);
            if (!Double.isFinite(unit) || anchor[0] < Math.max(0, left - 2 * dh) || anchor[0] >= eq)
                continue;
            var accepted =
                    new MeasureNumberReconciler.NumberToken(
                            value,
                            digits.left(),
                            digits.top(),
                            digits.right(),
                            digits.bottom(),
                            wrapped ? word.left() : anchor[1] / (float) width);
            all.add(accepted);
            proved.put(accepted, eq);
        }
        var geometry = new TempoDirectionGeometry(gray, width, height, measures);
        var compactUnits = new java.util.HashMap<MeasureNumberReconciler.NumberToken, Double>();
        for (var word : words) {
            if (word == null
                    || word.text() == null
                    || (word.text().indexOf('=') < 0 && word.text().indexOf('(') < 0)) continue;
            var pulse = compactPulse(word, gray, width, height);
            if (pulse == null) pulse = captionPulse(word, gray, width, height);
            if (pulse == null) continue;
            boolean complete = false;
            for (var t : all) {
                if (t == null || t.value() != pulse.digits().value() || t.left() >= word.right()
                        || t.right() <= word.left() || t.top() >= word.bottom() || t.bottom() <= word.top()) continue;
                int sign = TempoEquationInk.equalsSignLeft(t, gray, width, height);
                if (sign >= 0 && Double.isFinite(TempoEquationInk.printedBeatUnit(t, gray, width, height, sign))) {
                    complete = true;
                    break;
                }
            }
            if (complete) continue;
            all.add(pulse.digits());
            proved.put(pulse.digits(), pulse.equalsLeft());
            compactUnits.put(pulse.digits(), pulse.unit());
        }
        var disputed = new ArrayList<ProvedTempo>();
        var ordinary = detectProved(all, gray, width, height, measures, proved, decimalRates,
                geometry, beatGlyphs, words, PROVES_SPLIT_DECIMALS ? splitDecimal : null, notes, rests, disputed, compactUnits);
        if (measures == null || measures.isEmpty() || words.isEmpty() || all.size() > 10000 || words.size() > 10000)
            return ordinary;
        if (SKIPS_EMPTY_TEMPO_SEARCH && all.isEmpty()) {
            int first = OpeningPartTempo.firstMeasure(measures);
            if (first < 0) return ordinary;
            float openingTop = measures.get(first).top();
            if (words.stream().noneMatch(word -> word != null && word.text() != null
                    && word.top() < openingTop
                    && ISOLATED_DIGITS.matcher(word.text().trim()).matches())) return ordinary;
        }
        var contextualMeasures = geometry.measures();
        int physicalOpening = OpeningPartTempo.firstMeasure(contextualMeasures);
        if (ordinary.stream()
                .anyMatch(
                        event ->
                                event.measureIndex() == physicalOpening
                                        && event.positionInMeasure() == 0f)) return ordinary;
        var crossedFlag = TempoHeadingOwnership.crossedFlagOpening(words, gray, width, height, contextualMeasures,
                physicalOpening, geometry);
        if (crossedFlag != null && !disputedNumeral(crossedFlag.digits(), crossedFlag.equalsLeft(), disputed)) {
            var result = new ArrayList<>(ordinary);
            result.add(crossedFlag.change());
            result.sort(Comparator.comparingInt(ScoreTempoChange::measureIndex)
                    .thenComparingDouble(ScoreTempoChange::positionInMeasure));
            if (beatGlyphs != null) beatGlyphs.add(crossedFlag.glyph());
            return List.copyOf(result);
        }
        if (SKIPS_EMPTY_TEMPO_SEARCH && all.isEmpty()) return ordinary;
        var ownedLaterEquations = new java.util.HashSet<PlayingTechniqueDetector.Word>();
        for (var token : all)
            for (var word : words) {
                if (!OpeningPartTempo.equationWord(word, token)) continue;
                int equals = TempoEquationInk.equalsSignLeft(token, gray, width, height);
                if (equals < 0) continue;
                var bounded = TempoEquationInk.printedDigitBounds(token, gray, width, height);
                if (!Double.isFinite(TempoEquationInk.printedBeatUnit(bounded, gray, width, height, equals, 200))
                        && !Double.isFinite(
                                TempoEquationInk.printedBeatUnit(bounded, gray, width, height, equals, 165)))
                    continue;
                var literal = TempoChangeDetector.detectProved(List.of(token), gray, width, height, measures, proved,
                        java.util.Map.of(), geometry);
                if (literal.stream()
                        .anyMatch(
                                event ->
                                        event.measureIndex() == physicalOpening
                                                && event.positionInMeasure() > 0f
                                                && ordinary.contains(event)))
                    ownedLaterEquations.add(word);
            }
        var contextual = new ArrayList<ScoreTempoChange>();
        for (var token : all)
            for (var word : words) {
                if (!OpeningPartTempo.equationWord(word, token)) continue;
                int equals = TempoEquationInk.equalsSignLeft(token, gray, width, height);
                if (equals < 0) continue;
                var bounded = TempoEquationInk.printedDigitBounds(token, gray, width, height);
                if (disputedNumeral(bounded, equals, disputed)) continue;
                double unit = TempoEquationInk.printedBeatUnit(bounded, gray, width, height, equals, 200);
                if (!Double.isFinite(unit))
                    unit = TempoEquationInk.printedBeatUnit(bounded, gray, width, height, equals, 165);
                if (!Double.isFinite(unit)) continue;
                int owner =
                        OpeningPartTempo.owner(
                                word,
                                words,
                                gray,
                                width,
                                height,
                                contextualMeasures,
                                ownedLaterEquations, geometry.staffs());
                if (owner < 0) continue;
                double rate = decimalRates.getOrDefault(token, (double) token.value());
                if (rate * unit < 15 || rate * unit > 1600) continue;
                var event = new ScoreTempoChange(owner, 0, rate * unit, unit);
                if (!contextual.contains(event)) contextual.add(event);
            }
        if (contextual.size() != 1 || ordinary.contains(contextual.get(0))) return ordinary;
        var result = new ArrayList<ScoreTempoChange>(ordinary);
        result.add(contextual.get(0));
        result.sort(
                Comparator.comparingInt(ScoreTempoChange::measureIndex)
                        .thenComparingDouble(ScoreTempoChange::positionInMeasure));
        return List.copyOf(result);
    }

    private static boolean atFirstAttack(int measure, float x, List<ScoreNoteEvent> notes,
            List<ScoreRestEvent> rests) {
        if (x > .42f) return false;
        ScoreNoteEvent first = null;
        for (var note : notes)
            if (note.measureIndex() == measure
                    && (first == null || note.positionInMeasure() < first.positionInMeasure()))
                first = note;
        if (first == null || first.staffCount() != 1 || first.kind() != ScoreNoteEvent.Kind.PITCHED
                || first.leadingRestBeats() > 0 || Math.abs(first.positionInMeasure() - x) > .035f)
            return false;
        for (var rest : rests)
            if (rest.measureIndex() == measure && rest.positionInMeasure() <= first.positionInMeasure())
                return false;
        return true;
    }

    private static PlayingTechniqueDetector.Word joinSplitDecimalEquals(
            PlayingTechniqueDetector.Word digits, List<PlayingTechniqueDetector.Word> words,
            int width, int height) {
        String text = digits.text().trim();
        if (!SplitDecimal.DIGITS.matcher(text).matches()) return digits;
        float digitHeight = (digits.bottom() - digits.top()) * height;
        if (digitHeight < 3 || (digits.right() - digits.left()) * width < digitHeight * .8f)
            return digits;
        float left = Float.NEGATIVE_INFINITY, top = Float.NEGATIVE_INFINITY;
        float right = Float.POSITIVE_INFINITY, bottom = Float.POSITIVE_INFINITY;
        PlayingTechniqueDetector.Word equals = null;
        for (var word : words) {
            if (word == null || word.text() == null || !"=".equals(word.text().trim())) continue;
            float gap = (digits.left() - word.right()) * width;
            float overlap = (Math.min(digits.bottom(), word.bottom())
                    - Math.max(digits.top(), word.top())) * height;
            if (word.left() >= digits.left() || gap < -digitHeight * .4f
                    || gap > digitHeight * .6f || overlap < digitHeight * .45f) continue;
            // Full-page and staff-local OCR can both report the same printed equals.
            left = Math.max(left, word.left());
            top = Math.max(top, word.top());
            right = Math.min(right, word.right());
            bottom = Math.min(bottom, word.bottom());
            if (right <= left || bottom <= top) return digits;
            if (equals == null) equals = word;
        }
        return equals == null ? digits : new PlayingTechniqueDetector.Word("=" + text,
                equals.left(), Math.min(digits.top(), equals.top()), digits.right(),
                Math.max(digits.bottom(), equals.bottom()));
    }

    private static final class SplitDecimal {
        private static final java.util.regex.Pattern DIGITS =
                java.util.regex.Pattern.compile("[0-9]{2,3}\\.[0-9]{1,17}");
    }

    // Printed "= 128 BPM" names the rate even without a separate note glyph.
    private static boolean explicitBpm(MeasureNumberReconciler.NumberToken token,
            List<PlayingTechniqueDetector.Word> words) {
        if (words == null) return false;
        for (var word : words) {
            if (word == null || word.text() == null || word.right() <= token.left()
                    || word.left() >= token.right() || word.top() >= token.bottom()
                    || word.bottom() <= token.top()) continue;
            String text = word.text().strip();
            if (text.startsWith("=")) text = text.substring(1).stripLeading();
            if (text.length() > 3 && text.regionMatches(true, text.length()-3, "bpm", 0, 3)
                    && text.substring(0, text.length()-3).stripTrailing().equals(Integer.toString(token.value())))
                return true;
        }
        return false;
    }
}
