// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Non-playing evidence for printed metronome equations whose unit was not resolved. */
final class PrintedTempoReview {
    // Each attempt owns distinct source measures. Never show labels from a rejected crop.
    private final java.util.IdentityHashMap<MeasureRegion, Mark> pending = new java.util.IdentityHashMap<>();

    void observe(ScorePageInterpretation page, List<PlayingTechniqueDetector.Word> words,
            byte[] gray, int width, int height) {
        for (var mark : inspect(words, gray, width, height, page.measures(), page.tempoChanges()))
            pending.put(page.measures().get(mark.measureIndex()), mark);
    }

    List<Mark> selected(ScorePageInterpretation page) {
        if (pending.isEmpty()) return List.of();
        var selected = new ArrayList<Mark>();
        for (int i = 0; i < page.measures().size(); i++) {
            var mark = pending.get(page.measures().get(i));
            if (mark != null && mark.measureIndex() == i
                    && page.tempoChanges().stream().noneMatch(t -> t.measureIndex() == mark.measureIndex()))
                selected.add(mark);
        }
        return List.copyOf(selected);
    }

    record Mark(int measureIndex, float left, float top, float right, float bottom) {}

    static List<Mark> inspect(List<PlayingTechniqueDetector.Word> words, byte[] gray,
            int width, int height, List<MeasureRegion> measures, List<ScoreTempoChange> tempos) {
        if (words == null || words.isEmpty() || words.size() > 10000 || gray == null
                || width < 32 || height < 24 || (long) width * height != gray.length
                || measures == null || measures.isEmpty() || measures.size() > 512) return List.of();
        var marks = new ArrayList<Mark>();
        var scratch = new PrintedInkComponents();
        int budget = 96;
        for (var word : words) {
            if (word == null || word.text() == null || !(word.left() >= 0 && word.top() >= 0
                    && word.right() <= 1 && word.bottom() <= 1 && word.left() < word.right()
                    && word.top() < word.bottom())) continue;
            float size = (word.bottom() - word.top()) * height;
            if (size < 6 || size > 64 || (word.right() - word.left()) * width > size * 4) continue;
            String text = word.text().strip();
            if (text.length() < 2 || text.length() > 3 || !text.chars().allMatch(c -> c >= '0' && c <= '9'))
                continue;
            int rate = Integer.parseInt(text);
            if (rate < 20 || rate > 400) continue;
            var token = new MeasureNumberReconciler.NumberToken(rate, word.left(), word.top(),
                    word.right(), word.bottom());
            int m = TempoHeadingOwnership.nearestFollowingMeasure(token, measures, false);
            if (m < 0 || tempos.stream().anyMatch(t -> t.measureIndex() == m)
                    || marks.stream().anyMatch(mark -> mark.measureIndex == m)) continue;
            if (--budget < 0) break;
            int eq = TempoEquationInk.equalsSignLeft(token, gray, width, height);
            if (eq < 0 || eq >= width) continue;
            var digits = TempoEquationInk.printedDigitBounds(token, gray, width, height);
            int unit = TempoEquationInk.printedDigitHeight(digits, gray, width, height);
            if (unit < 7 || unit > 56 || !digitInk(digits, gray, width, height, unit)) continue;
            int x0 = Math.max(0, eq - unit * 4);
            int y0 = Math.max(0, Math.round(digits.top() * height) - unit);
            int y1 = Math.min(height, Math.round(digits.bottom() * height) + unit);
            int cy = Math.round(digits.bottom() * height);
            scratch.scan(gray, width, x0, y0, eq, y1, 170, (l, t, r, b, count) -> {
                int w = r - l, h = b - t;
                if (l <= x0 || t <= y0 || b >= y1 || eq - r < unit * .2f || eq - r > unit * 2.1f
                        || h < unit * .55f || h > unit * 1.12f || w < h * 1.18f || w > h * 1.95f
                        || Math.abs((t+b)/2 - cy) > unit * .4f
                        || count < w*h*.38f || count > w*h*.70f
                        || !ring(gray, width, l, t, r, b)) return true;
                marks.add(new Mark(m, l/(float)width, Math.min(t/(float)height, digits.top()),
                        digits.right(), Math.max(b/(float)height, digits.bottom())));
                return false;
            });
            if (marks.size() == 8) break;
        }
        return List.copyOf(marks);
    }

    private static boolean digitInk(MeasureNumberReconciler.NumberToken digits, byte[] gray,
            int width, int height, int unit) {
        int y0 = Math.max(0, Math.round(digits.top() * height));
        int y1 = Math.min(height, Math.round(digits.bottom() * height));
        int x0 = Math.max(0, Math.round(digits.left() * width));
        int x1 = Math.min(width, Math.round(digits.right() * width));
        int ink = 0, first = x1, last = x0;
        for (int y = y0; y < y1; y++)
            for (int x = x0; x < x1; x++)
                if ((gray[y * width + x] & 255) <= 170) {
                    ink++;
                    first = Math.min(first, x);
                    last = Math.max(last, x);
                }
        return ink >= unit * unit * .12f && last - first >= unit * .58f;
    }

    // A printed whole-pulse silhouette is wide with a paper centre and ink on all four sides.
    private static boolean ring(byte[] gray, int width, int l, int t, int r, int b) {
        int x = (l + r) / 2, y = (t + b) / 2;
        if ((gray[y*width+x] & 255) <= 195) return false;
        int top = y, bottom = y, left = x, right = x;
        while (top >= t && (gray[top*width+x] & 255) > 170) top--;
        while (bottom < b && (gray[bottom*width+x] & 255) > 170) bottom++;
        while (left >= l && (gray[y*width+left] & 255) > 170) left--;
        while (right < r && (gray[y*width+right] & 255) > 170) right++;
        return top >= t && bottom < b && left >= l && right < r
                && bottom - top > (b - t) * .45f && right - left < (r - l) * .72f;
    }
}
