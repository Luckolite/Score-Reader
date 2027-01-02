// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter.android;

import io.github.luckolite.interpreter.PdfTextSource;
import io.github.luckolite.interpreter.TabTextSource;
import io.github.luckolite.interpreter.TablatureDecoder;

import android.graphics.pdf.PdfRenderer;
import android.os.Build;
import java.util.*;

/** Android text-layer adapter. Raster geometry still decides which symbols belong to tablature. */
public final class TabPdfWords {
    private TabPdfWords() {}

    public static List<TablatureDecoder.Word> read(PdfRenderer.Page page) {
        if (Build.VERSION.SDK_INT < 35) return List.of();
        try {
            return read(page, new PdfSourceWord(page));
        } catch (RuntimeException unavailable) {
            android.util.Log.w("MusicSheetsOMR", "PDF text unavailable", unavailable);
            return List.of();
        }
    }

    @android.annotation.TargetApi(35)
    static List<TablatureDecoder.Word> read(PdfRenderer.Page page, PdfSourceWord source) {
        try {
            var words = new ArrayList<TablatureDecoder.Word>();
            float width = page.getWidth(), height = page.getHeight();
            for (int i = 0; i < PdfTextSource.RHYTHM.length(); i++) {
                String letter = PdfTextSource.RHYTHM.substring(i, i + 1);
                if (source.text().contains(letter))
                    for (var token :
                            source.tokens(
                                    letter, 2, PdfTextSource.WORD_GAP, PdfTextSource.SPACE_GAP)) {
                        var box = token.bounds();
                        float left = box.left / width,
                                top = box.top / height,
                                right = box.right / width,
                                bottom = box.bottom / height;
                        if (left >= 0
                                && top >= 0
                                && right <= 1
                                && bottom <= 1
                                && left < right
                                && top < bottom)
                            words.add(
                                    new TablatureDecoder.Word(
                                            token.text(), left, top, right, bottom));
                    }
            }
            for (String token : TabTextSource.tokens(source.text())) {
                if (TabTextSource.rhythmLetter(token)) continue;
                for (var match : source.matches(token)) {
                    for (var box : match.getBounds()) {
                        float left = box.left / width,
                                top = box.top / height,
                                right = box.right / width,
                                bottom = box.bottom / height;
                        if (left >= 0
                                && top >= 0
                                && right <= 1
                                && bottom <= 1
                                && left < right
                                && top < bottom)
                            words.add(new TablatureDecoder.Word(token, left, top, right, bottom));
                    }
                }
            }
            return TabTextSource.disjoint(words);
        } catch (RuntimeException unavailable) {
            android.util.Log.w(
                    "MusicSheetsOMR", "PDF text layer unavailable; using tab OCR", unavailable);
            return List.of();
        }
    }

    public record PageWords(
            List<TablatureDecoder.Word> tabs,
            List<TablatureDecoder.Word> directions,
            List<TablatureDecoder.Word> staffLabels) {}

    private static final PageWords EMPTY = new PageWords(List.of(), List.of(), List.of());

    /** Extract all channels against one glyph index, retaining tab evidence if a caption fails. */
    public static PageWords readPage(PdfRenderer.Page page) {
        if (Build.VERSION.SDK_INT < 35) return EMPTY;
        List<TablatureDecoder.Word> tabs = List.of();
        try {
            var source = new PdfSourceWord(page);
            tabs = read(page, source);
            var candidates = PdfTextSource.candidates(source.text());
            float width = page.getWidth(), height = page.getHeight();
            return new PageWords(
                    tabs,
                    positioned(source, candidates.directions(), width, height, width),
                    positioned(source, candidates.staff(), width, height, width * .28f));
        } catch (RuntimeException unavailable) {
            android.util.Log.w("MusicSheetsOMR", "PDF direction text unavailable", unavailable);
            return new PageWords(tabs, List.of(), List.of());
        }
    }

    @android.annotation.TargetApi(35)
    private static List<TablatureDecoder.Word> positioned(
            PdfSourceWord source,
            Map<String, Set<Integer>> candidates,
            float width,
            float height,
            float rightLimit) {
        var words = new ArrayList<TablatureDecoder.Word>();
        for (var candidate : candidates.entrySet()) {
            for (var match : source.matches(candidate.getKey())) {
                if (!candidate.getValue().contains(match.getTextStartIndex())
                        || match.getBounds().size() != 1) continue;
                var box = match.getBounds().get(0);
                if (box.isEmpty()
                        || box.left < 0
                        || box.top < 0
                        || box.right > rightLimit
                        || box.bottom > height) continue;
                words.add(
                        new TablatureDecoder.Word(
                                PdfTextSource.label(candidate.getKey()),
                                box.left / width,
                                box.top / height,
                                box.right / width,
                                box.bottom / height));
            }
        }
        words.sort(
                java.util.Comparator.comparingDouble(TablatureDecoder.Word::top)
                        .thenComparingDouble(TablatureDecoder.Word::left));
        // A solitary rehearsal F must never turn into a forte via case folding.
        var roots = words.stream().filter(w -> PdfTextSource.isChord(w.text())).toList();
        words.removeIf(w -> w.text().length() == 1 && "ABCDEFG".contains(w.text())
                && roots.stream().noneMatch(other ->
                        (other.right() <= w.left() || other.left() >= w.right())
                                && other.bottom() > w.top() && other.top() < w.bottom()));
        return List.copyOf(words);
    }
}
