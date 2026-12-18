// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.SheetInterpreter.NumberToken;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Small system-number crops follow independently verified printed five-line groups. */
final class PrintedSystemNumberOcr extends PrintedSystemNumberEvidence {
    record Crop(int left, int top, int right, int bottom, int systemMeasure) {}

    record Raster(byte[] pixels, int width, int height) {}

    record Reading(int value, int systemMeasure) {}

    record Bounds(float left, float top, float right, float bottom) {}

    interface Reader {
        String read(byte[] gray, int width, int height) throws Exception;
    }

    interface TextReader {
        OcrText read(byte[] gray, int width, int height) throws Exception;
    }

    private static final int[] OCR_SCALES = {3, 5, 7};

    private record CropKey(int left, int top, int right, int bottom, int scale) {
        CropKey(Crop crop, int scale) {
            this(crop.left, crop.top, crop.right, crop.bottom, scale);
        }
    }

    /** The two number passes use this fixed reader and original annotation plane for one page. */
    static final class PageReads {
        private final byte[] labels, gray;
        private final int width, height;
        private final TextReader reader;
        private final PortableOcr.RepeatableNumberInference provider;
        private Map<CropKey, String> evidence = Map.of();

        PageReads(byte[] labels, byte[] gray, int width, int height, TextReader reader,
                PortableOcr.Inference inference) {
            this.labels = labels;
            this.gray = gray;
            this.width = width;
            this.height = height;
            this.reader = reader;
            this.provider = inference instanceof PortableOcr.RepeatableNumberInference repeatable
                    ? repeatable : null;
        }

        List<SheetInterpreter.NumberToken> supplement(List<MeasureRegion> measures,
                List<SheetInterpreter.NumberToken> existing) throws Exception {
            evidence = Map.of();
            Map<CropKey, String> pending = provider != null && provider.canReuseSystemNumberText()
                    ? new HashMap<>() : null;
            var tokens = PrintedSystemNumberOcr.supplement(
                    labels, gray, width, height, measures, existing, reader, pending);
            if (pending != null) evidence = pending;
            return tokens;
        }

        int firstMeasureNumber(List<MeasureRegion> measures) throws Exception {
            return PrintedSystemNumberOcr.firstMeasureNumber(read(labels, gray, width, height,
                    measures, (pixels, w, h) -> reader.read(pixels, w, h).text(), this));
        }

        private String previous(Crop crop, int scale) {
            return evidence.isEmpty() || !provider.canReuseSystemNumberText()
                    ? null : evidence.get(new CropKey(crop, scale));
        }
    }

    private PrintedSystemNumberOcr() {}

    // Both box and text consensus require two positive votes. A lone 7x read cannot win.
    private static boolean noNumberVotes(String first, String second) {
        return OCR_SCALES.length == 3 && positiveNumber(first) == 0 && positiveNumber(second) == 0;
    }

    /** In a page-height engraving, the first number and a later numbered bar can prove the page start. */
    static int pageHeightFirstMeasureNumber(List<PlayingTechniqueDetector.Word> words, byte[] gray,
            int width, int height, List<MeasureRegion> measures) {
        if (measures == null || measures.size() < 3 || words == null || words.isEmpty()
                || gray == null || gray.length != (long) width * height)
            return 0;
        var first = measures.get(0);
        if (first.bottom() - first.top() < .45f || measures.stream().anyMatch(
                bar -> Math.abs(bar.top() - first.top()) > .01f || Math.abs(bar.bottom() - first.bottom()) > .01f))
            return 0;
        var staves = RawStaffLineDetector.detect(gray, width, height).stream()
                .filter(staff -> staff.top() >= first.top() * height && staff.bottom() <= first.bottom() * height)
                .toList();
        if (staves.size() != 2) return 0;
        var upper = staves.get(0);
        float gap = upper.gap(), left = first.left() * width;
        int value = 0;
        for (var word : words) {
            int number = engravedNumber(word);
            if (number <= 1) continue;
            float x = (word.left() + word.right()) * width * .5f;
            float y = (word.top() + word.bottom()) * height * .5f;
            if (x < left - gap * 7.5f || x > left - gap * 2 || y < upper.top() - gap * 4.5f
                    || y > upper.top() - gap * 1.1f || !OpeningPartTempo.printedWord(word, gray, width, height))
                continue;
            if (!laterEngravedNumber(words, gray, width, height, measures, number, y, gap)) continue;
            if (value != 0 && value != number) return 0;
            value = number;
        }
        return value;
    }

    private static boolean laterEngravedNumber(List<PlayingTechniqueDetector.Word> words, byte[] gray,
            int width, int height, List<MeasureRegion> measures, int first, float y, float gap) {
        for (int index = 1; index < measures.size(); index++) {
            float left = measures.get(index).left() * width;
            for (var word : words) {
                float center = (word.left() + word.right()) * width * .5f;
                if (center < left - gap * 1.8f || center > left + gap * .5f
                        || Math.abs((word.top() + word.bottom()) * height * .5f - y) > gap
                        || engravedNumber(word) != first + index) continue;
                if (OpeningPartTempo.printedWord(word, gray, width, height)) return true;
            }
        }
        return false;
    }

    private static int engravedNumber(PlayingTechniqueDetector.Word word) {
        if (!OpeningPartTempo.valid(word)) return 0;
        String text = word.text().strip();
        if (!text.matches("[1-9][0-9]{0,2}\\.?")) return 0;
        return Integer.parseInt(text.endsWith(".") ? text.substring(0, text.length() - 1) : text);
    }

    static List<Reading> read(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            Reader reader)
            throws Exception {
        return read(labels, gray, width, height, measures, reader, null);
    }

    private static List<Reading> read(byte[] labels, byte[] gray, int width, int height,
            List<MeasureRegion> measures, Reader reader, PageReads page) throws Exception {
        if (reader == null) return List.of();
        List<Reading> result = new ArrayList<>();
        for (Crop crop : candidates(labels, gray, width, height, measures)) {
            List<String> readings = new ArrayList<>();
            for (int scale : OCR_SCALES) {
                if (readings.size() == 2 && page != null && page.provider != null && page.provider.canReuseSystemNumberText()
                        && noNumberVotes(readings.get(0), readings.get(1))) break;
                String previous = page == null ? null : page.previous(crop, scale);
                if (previous != null) {
                    readings.add(previous);
                } else {
                    Raster raster = raster(gray, width, height, crop, scale);
                    readings.add(reader.read(raster.pixels, raster.width, raster.height));
                }
            }
            int value = agreedNumber(readings);
            if (value != 0) result.add(new Reading(value, crop.systemMeasure));
        }
        return List.copyOf(result);
    }

    /** Reads source-box evidence for only header crops not already covered by a printed token. */
    static List<SheetInterpreter.NumberToken> supplement(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<SheetInterpreter.NumberToken> existing,
            TextReader reader)
            throws Exception {
        return supplement(labels, gray, width, height, measures, existing, reader, null);
    }

    private static List<SheetInterpreter.NumberToken> supplement(byte[] labels, byte[] gray,
            int width, int height, List<MeasureRegion> measures,
            List<SheetInterpreter.NumberToken> existing, TextReader reader,
            Map<CropKey, String> pending) throws Exception {
        long pageArea = (long) width * height;
        if (reader == null
                || labels == null
                || gray == null
                || width <= 0
                || height <= 0
                || pageArea > 20_000_000L
                || pageArea != labels.length
                || gray.length != labels.length) return List.of();
        var occupied = new ArrayList<Bounds>();
        if (existing != null)
            for (var token : existing) {
                if (token == null
                        || !Float.isFinite(token.left())
                        || !Float.isFinite(token.top())
                        || !Float.isFinite(token.right())
                        || !Float.isFinite(token.bottom())
                        || token.left() < 0
                        || token.top() < 0
                        || token.right() > 1
                        || token.bottom() > 1
                        || token.right() <= token.left()
                        || token.bottom() <= token.top()) return List.of();
                occupied.add(new Bounds(token.left(), token.top(), token.right(), token.bottom()));
            }
        var result = new ArrayList<SheetInterpreter.NumberToken>();
        for (Crop crop : candidates(labels, gray, width, height, measures)) {
            float left = crop.left / (float) width, top = crop.top / (float) height;
            float right = crop.right / (float) width, bottom = crop.bottom / (float) height;
            if (occupied.stream()
                    .anyMatch(
                            b ->
                                    overlaps(
                                            left, top, right, bottom, b.left, b.top, b.right,
                                            b.bottom))) continue;
            var reads = new ArrayList<OcrText>();
            for (int scale : OCR_SCALES) {
                if (reads.size() == 2 && pending != null && reads.get(0) != null && reads.get(1) != null
                        && noNumberVotes(reads.get(0).text(), reads.get(1).text())) break;
                Raster raster = raster(gray, width, height, crop, scale);
                OcrText text = reader.read(raster.pixels, raster.width, raster.height);
                reads.add(text);
                if (pending != null && text != null) pending.put(new CropKey(crop, scale), text.text());
            }
            var reading = PrintedSystemNumberEvidence.resolveNumberConsensus(
                    crop.left, crop.top, crop.right, crop.bottom, crop.systemMeasure,
                    width, height, reads, OCR_SCALES);
            if (reading == null
                    || (reading.value() == 1 && rehearsalRomanOne(gray, width, height,
                            reading.left(), reading.top(), reading.right(), reading.bottom()))) continue;
            result.add(reading);
            occupied.add(
                    new Bounds(reading.left(), reading.top(), reading.right(), reading.bottom()));
        }
        return List.copyOf(result);
    }

    /** Recognize a Roman I with two bilateral caps in the surrounding source ink. */
    private static boolean rehearsalRomanOne(
            byte[] gray, int width, int height, float left, float top, float right, float bottom) {
        int x0 = Math.round(left * width), x1 = Math.round(right * width);
        int y0 = Math.round(top * height), y1 = Math.round(bottom * height);
        int tokenWidth = x1 - x0, tokenHeight = y1 - y0;
        if (tokenWidth < 5 || tokenHeight < 8) return false;
        int padX = Math.max(3, tokenWidth / 2), padY = tokenHeight + 3;
        int searchLeft = Math.max(0, x0 - padX), searchRight = Math.min(width - 1, x1 + padX);
        int searchTop = Math.max(0, y0 - padY), searchBottom = Math.min(height - 1, y1 + padY);
        if (searchRight <= searchLeft || searchBottom <= searchTop
                || (long) (searchRight - searchLeft + 1) * (searchBottom - searchTop + 1) > 16000)
            return false;
        var components = RawNumeralComponents.captureLongWindow(
                gray, width, height, searchLeft, searchTop, searchRight, searchBottom, 165);
        int middleX = (x0 + x1) / 2;
        for (var glyph : components.components()) {
            int glyphWidth = glyph.right - glyph.left + 1, glyphHeight = glyph.bottom - glyph.top + 1;
            if (glyph.left >= middleX || glyph.right <= middleX
                    || glyph.top > y0 + 2 || glyph.bottom < y1 - 3
                    || glyph.left == searchLeft || glyph.right == searchRight
                    || glyph.top == searchTop || glyph.bottom == searchBottom
                    || glyphWidth < 9 || glyphHeight < glyphWidth * 1.35f
                    || glyphHeight > tokenHeight * 2.8f || glyphWidth > tokenWidth * 1.5f) continue;
            int[] mid = {glyph.right, glyph.left};
            int[] upper = mid.clone(), lower = mid.clone();
            int cap = Math.max(2, Math.round(glyphHeight * .19f));
            for (int i = 0; i < glyph.size(); i++) {
                int at = glyph.pixel(i), x = at % width, y = at / width;
                int[] span = y < glyph.top + cap ? upper : y > glyph.bottom - cap ? lower
                        : y >= glyph.top + cap * 2 && y <= glyph.bottom - cap * 2 ? mid : null;
                if (span != null) {
                    span[0] = Math.min(span[0], x);
                    span[1] = Math.max(span[1], x);
                }
            }
            int stem = mid[1] - mid[0] + 1;
            if (stem < 2 || stem > glyphWidth * .6f) continue;
            int minimum = Math.max(2, Math.round(stem * .42f));
            if (mid[0] - upper[0] >= minimum && upper[1] - mid[1] >= minimum
                    && mid[0] - lower[0] >= minimum && lower[1] - mid[1] >= minimum) return true;
        }
        return false;
    }

    /** Resolves only a single numeric element with a two-scale value and box consensus. */
    static NumberToken resolve(
            Crop crop, int width, int height, List<OcrText> reads) {
        if (crop == null) return null;
        return PrintedSystemNumberEvidence.resolveNumberConsensus(
                crop.left, crop.top, crop.right, crop.bottom, crop.systemMeasure,
                width, height, reads, OCR_SCALES);
    }

    /** Independent physical system starts must agree with actual preceding written bars. */
    static int firstMeasureNumber(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            Reader reader)
            throws Exception {
        return firstMeasureNumber(read(labels, gray, width, height, measures, reader));
    }
}
