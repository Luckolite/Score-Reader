// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import java.util.Set;

/** Independent complete printed staff copies may resolve an otherwise unproved OCR conflict. */
final class MeterCopyFontEvidence {
    record Copy(int measure, MeterChangeDetector.Crop crop) {}

    @FunctionalInterface
    interface FontReader {
        MeterGlyphMatcher.Reading read(
                int[] pixels, int width, int height, int middle, int firstLine, float gap)
                throws Exception;
    }

    private MeterCopyFontEvidence() {}

    static ScoreMeterChange resolve(
            int measure,
            Set<ScoreMeterChange> choices,
            List<Copy> copies,
            byte[] gray,
            int width,
            int height,
            FontReader font)
            throws Exception {
        if (choices == null
                || choices.size() < 2
                || copies == null
                || copies.size() < 2
                || font == null
                || gray == null
                || width < 1
                || height < 1
                || gray.length != (long) width * height) return null;
        for (var choice : choices)
            if (choice == null || choice.measureIndex() != measure) return null;
        var repeated = repeatedDigit(choices, copies, gray, width, height, font);
        if (repeated != null) return repeated;
        String agreement = null;
        var accepted = new java.util.ArrayList<MeterChangeDetector.Crop>();
        var groups = new java.util.ArrayList<Integer>();
        int independent = 0;
        for (var copy : copies) {
            if (copy == null
                    || copy.measure() != measure
                    || !completeStaff(gray, width, height, copy.crop())) return null;
            var crop = copy.crop();
            int sameGroup = -1;
            for (int i = 0; i < accepted.size(); i++) {
                var previous = accepted.get(i);
                float gap = Math.min(previous.gap(), crop.gap());
                if (Math.abs(previous.gap() - crop.gap()) > gap * .12f
                        || Math.abs(
                                        (previous.left()
                                                        + previous.right()
                                                        - crop.left()
                                                        - crop.right())
                                                * .5f)
                                > gap * .3f
                        || Math.abs(
                                        (previous.right() - previous.left())
                                                - (crop.right() - crop.left()))
                                > gap * .5f) return null;
                if (Math.abs(previous.firstLine() - crop.firstLine()) <= 6 * gap) {
                    if (sameGroup >= 0 && sameGroup != groups.get(i)) return null;
                    sameGroup = groups.get(i);
                }
            }
            // A refinement must match every member of one physical staff group.
            // It cannot bridge two groups or extend a group by transitive overlap.
            if (sameGroup >= 0)
                for (int i = 0; i < accepted.size(); i++)
                    if (groups.get(i) == sameGroup) {
                        var previous = accepted.get(i);
                        float gap = Math.min(previous.gap(), crop.gap());
                        if (Math.abs(previous.firstLine() - crop.firstLine()) > 6 * gap)
                            return null;
                    }
            int cw = crop.right() - crop.left(), ch = crop.bottom() - crop.top();
            int[] pixels = MeterCropRaster.copyPreparedGray(gray, width, crop, cw, ch);
            var reading =
                    font.read(
                            pixels,
                            cw,
                            ch,
                            Math.round(crop.firstLine() + 2 * crop.gap()) - crop.top(),
                            crop.firstLine() - crop.top(),
                            crop.gap());
            if (reading == null
                    || !Float.isFinite(reading.topScore())
                    || !Float.isFinite(reading.bottomScore())) return null;
            String supported =
                    MusicalOcrEvidence.fontMeter(
                            reading.text(),
                            reading.topScore(),
                            reading.bottomScore(),
                            Set.of(),
                            Set.of());
            if (supported.isBlank() || agreement != null && !agreement.equals(supported))
                return null;
            agreement = supported;
            accepted.add(crop);
            groups.add(sameGroup < 0 ? independent++ : sameGroup);
        }
        if (independent < 2) return null;
        for (var choice : choices)
            if ((choice.numerator() + "/" + choice.denominator()).equals(agreement)) return choice;
        return null;
    }

    // Two crops of one staff never constitute separate votes. When only the
    // denominator is disputed, compare the two printed digits themselves.
    private static ScoreMeterChange repeatedDigit(
            Set<ScoreMeterChange> choices, List<Copy> copies, byte[] gray, int w, int h,
            FontReader font) throws Exception {
        if (choices.size() != 2 || copies.size() != 2) return null;
        var a = copies.get(0);
        var b = copies.get(1);
        if (a == null || b == null || a.measure() != b.measure()) return null;
        var c = a.crop();
        var d = b.crop();
        if (c == null || d == null || c.left() != d.left() || c.right() != d.right()
                || c.firstLine() != d.firstLine() || c.gap() != d.gap() || c.top() == d.top()) return null;
        if (d.top() > c.top()) { var swap = c; c = d; d = swap; }
        if (c.bottom() >= d.bottom() || !validCrop(w, h, c)
                || !validCrop(w, h, d)) return null;
        int digit = choices.iterator().next().numerator();
        if (digit > 9 || digit < 2) return null;
        ScoreMeterChange same = null;
        for (var choice : choices) {
            if (choice.measureIndex() != a.measure() || choice.numerator() != digit) return null;
            if (choice.denominator() == digit) same = choice;
        }
        if (same == null) return null;
        int cw = c.right() - c.left(), ch = c.bottom() - c.top();
        float g = c.gap();
        if (g < 10 || g > 60 || cw < 1.3f*g || cw > 3.5f*g || ch > 5*g || !localStaff(gray, w, c)) return null;
        var r = font.read(MeterCropRaster.copyPreparedGray(gray, w, c, cw, ch), cw, ch,
                Math.round(c.firstLine() + 2*g) - c.top(), c.firstLine() - c.top(), g);
        if (r == null || !(r.topScore() >= .85f && r.bottomScore() >= .85f)
                || !(digit + "/" + digit).equals(r.text())) return null;
        return matchingDigits(gray, w, c) ? same : null;
    }

    private static boolean matchingDigits(byte[] gray, int w, MeterChangeDetector.Crop c) {
        float g = c.gap();
        int offset = Math.round(2*g), limit = Math.round(.12f*g);
        int x0 = c.left() + Math.round(.22f * (c.right() - c.left()));
        for (int dx = -limit; dx <= limit; dx++) {
            for (int dy = -limit; dy <= limit; dy++) {
                int shared = 0, union = 0, area = 0;
                for (int row = 0; row < offset; row++) {
                    float phase = row/g;
                    if (Math.abs(phase - Math.round(phase)) <= .20f) continue;
                    int p = (c.firstLine() + row) * w;
                    int q = p + (offset + dy) * w + dx;
                    for (int x = x0; x < c.right() - limit; x++) {
                        boolean upper = (gray[p+x] & 255) < 150, lower = (gray[q+x] & 255) < 150;
                        if (upper && lower) shared++;
                        if (upper || lower) union++;
                        area++;
                    }
                }
                if (shared > .55f*g*g && union < .8f*area && shared >= .78f*union) return true;
            }
        }
        return false;
    }

    private static boolean localStaff(byte[] gray, int w, MeterChangeDetector.Crop c) {
        int start = c.left() - Math.round(c.gap());
        if (start < 0) return false;
        int reach = Math.round(.15f * c.gap());
        for (int k = 0; k <= 4; k++) {
            int row = Math.round(c.firstLine() + k * c.gap());
            int best = 0;
            for (int y = Math.max(c.top(), row-reach); y <= Math.min(c.bottom()-1, row+reach); y++) {
                int dark = 0;
                for (int x = start; x < c.right(); x++)
                    if ((gray[y*w+x] & 255) < 150) dark++;
                best = Math.max(best, dark);
            }
            if (best < .86f * (c.right()-start)) return false;
        }
        return true;
    }

    private static boolean completeStaff(byte[] gray, int w, int h, MeterChangeDetector.Crop c) {
        if (!validCrop(w, h, c)) return false;
        float hint = c.firstLine() + 4 * c.gap();
        var a = PrintedDirectionStaff.printedRules(gray, w, h, c.left() - c.gap(), hint, c.gap());
        var b = PrintedDirectionStaff.printedRules(gray, w, h, c.right() + c.gap(), hint, c.gap());
        if (a == null && b == null) return false;
        if (a != null
                && b != null
                && (Math.abs((a[0] - 4 * a[1]) - (b[0] - 4 * b[1])) > c.gap() * .15f
                        || Math.abs(a[1] - b[1]) > c.gap() * .06f)) return false;
        float bottom = a == null ? b[0] : b == null ? a[0] : (a[0] + b[0]) * .5f;
        float gap = a == null ? b[1] : b == null ? a[1] : (a[1] + b[1]) * .5f;
        return Math.abs((bottom - 4 * gap) - c.firstLine()) <= c.gap() * .35f
                && Math.abs(gap - c.gap()) <= c.gap() * .12f;
    }

    private static boolean validCrop(int w, int h, MeterChangeDetector.Crop c) {
        if (c == null
                || !Float.isFinite(c.gap())
                || c.gap() < 6
                || c.gap() > Math.min(w, h) / 8f
                || c.left() < 0
                || c.right() > w
                || c.top() < 0
                || c.bottom() > h
                || c.left() >= c.right()
                || c.top() >= c.bottom()
                || c.firstLine() < c.top()
                || c.firstLine() + 4 * c.gap() >= c.bottom()) return false;
        return true;
    }
}
