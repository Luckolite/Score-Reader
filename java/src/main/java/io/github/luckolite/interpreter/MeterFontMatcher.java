// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

public final class MeterFontMatcher {
    public record Reading(String text, float topScore, float bottomScore) {}

    private final MeterGlyphMatcher matcher;

    public MeterFontMatcher(File file) throws IOException {
        this(MeterGlyphAtlas.forFont(file));
    }

    private MeterFontMatcher(MeterGlyphMatcher.Rasterizer rasterizer) {
        matcher = new MeterGlyphMatcher(rasterizer);
    }

    MeterGlyphMatcher.Reading readGlyphs(
            int[] pixels, int width, int height, int middle, int firstLine, float gap) {
        return matcher.read(pixels, width, height, middle, firstLine, gap);
    }

    public Reading read(int[] p, int w, int h, int m, int f, float g) {
        return read(p, w, h, m, f, g, "", "");
    }

    public Reading read(int[] p, int w, int h, int m, int f, float g, String u, String l) {
        return read(p, w, h, m, f, g, u, l, null);
    }

    public Reading read(
            int[] p, int w, int h, int m, int f, float g, String u, String l, boolean[] ignored) {
        var r = matcher.read(p, w, h, m, f, g, u, l, ignored);
        return new Reading(r.text(), r.topScore(), r.bottomScore());
    }

    static boolean accepts(int winner, float score, float runner, String corroborated) {
        return MeterGlyphMatcher.accepts(winner, score, runner, corroborated);
    }

    private static final class Bundled {
        static final MeterFontMatcher MATCHER = new MeterFontMatcher(MeterGlyphAtlas.load());
    }

    /** Read stacked numerals without caller-supplied OCR, preserving unique optical ownership. */
    static List<ScoreMeterChange> standaloneReadings(
            byte[] labels, byte[] gray, int width, int height,
            List<MeasureRegion> measures, List<ScoreNoteEvent> notes) {
        return standaloneReadings(labels, gray, width, height, measures, notes, null);
    }

    static List<ScoreMeterChange> standaloneReadings(
            byte[] labels, byte[] gray, int width, int height,
            List<MeasureRegion> measures, List<ScoreNoteEvent> notes,
            java.util.function.BiConsumer<ScoreMeterChange, MeterChangeDetector.Crop> witness) {
        var bounded = witness == null ? null
                : new java.util.HashMap<ScoreMeterChange, Set<MeterChangeDetector.Crop>>();
        var choices = new TreeMap<Integer, Set<ScoreMeterChange>>();
        var serifChoices = new TreeMap<Integer, Set<ScoreMeterChange>>();
        var page = MeterCandidateSourcePolicy.pageCandidates(labels, gray, width, height, measures, notes);
        for (var reading : page.readings())
            choices.computeIfAbsent(reading.measureIndex(), ignored -> new HashSet<>()).add(reading);
        for (var crop : page.crops()) {
            int measure = MeterChangeDetector.followingMeasure(crop, width, height, measures);
            if (!MeterChangeDetector.precedesNotes(crop, labels, gray, width, height, measure, measures, notes))
                continue;
            var sampled = crop;
            String supported = supportedMeter(readCrop(gray, width, height, crop));
            if (supported.isBlank()) {
                var trimmed = MeterDoubleRuleCrop.trim(
                        crop, gray, width, height, measures.get(measure).left() * width);
                if (trimmed != crop
                        && MeterChangeDetector.followingMeasure(trimmed, width, height, measures) == measure
                        && MeterChangeDetector.precedesNotes(
                                trimmed, labels, gray, width, height, measure, measures, notes)) {
                    supported = supportedMeter(readCrop(gray, width, height, trimmed));
                    sampled = trimmed;
                }
            }
            if (supported.isBlank() && !choices.containsKey(measure)) {
                var cropped =
                        TerminalTripleMeter.crop(
                                crop, labels, gray, width, height, measure, measures, notes);
                if (cropped != null
                        && "3/4".equals(supportedMeter(readCrop(gray, width, height, cropped)))) {
                    supported = "3/4";
                    sampled = cropped;
                }
            }
            if (supported.isBlank()) {
                if (page.boundarySeeds().contains(crop)) {
                    var serif = serifBoundaryMeter(
                            crop, labels, gray, width, height, measure, measures, notes);
                    if (serif != null)
                        serifChoices.computeIfAbsent(measure, ignored -> new HashSet<>()).add(serif);
                }
                continue;
            }
            String[] digits = supported.split("/");
            var reading = new ScoreMeterChange(measure, Integer.parseInt(digits[0]), Integer.parseInt(digits[1]));
            choices.computeIfAbsent(measure, ignored -> new HashSet<>()).add(reading);
            if (bounded != null)
                bounded.computeIfAbsent(reading, ignored -> new java.util.LinkedHashSet<>()).add(sampled);
        }
        // The fallback only supplies an unclaimed owner. Standard music-font readings take precedence.
        serifChoices.forEach(choices::putIfAbsent);
        var pairedCompounds = new TreeMap<Integer, Set<ScoreMeterChange>>();
        for (var crop : page.crops()) {
            int measure = MeterChangeDetector.followingMeasure(crop, width, height, measures);
            if (measure < 0 || choices.containsKey(measure)) continue;
            var paired = PairedCompoundMeter.read(crop, labels, gray, width, height, measure, measures, notes);
            if (paired != null)
                pairedCompounds.computeIfAbsent(measure, ignored -> new HashSet<>()).add(paired);
        }
        pairedCompounds.forEach(choices::putIfAbsent);
        MeterSignatureGeometry.localHeaders(choices.keySet(), labels, gray, width, height, measures, notes,
                (index, header) -> {
                    if (!"2/4".equals(supportedMeter(readCrop(
                            header.raster(), header.width(), header.height(), header.sample())))) return;
                    var reading = new ScoreMeterChange(index, 2, 4);
                    choices.put(index, Set.of(reading));
                    if (bounded != null) bounded.put(reading, Set.of(header.source()));
                });
        var selected = choices.values().stream().filter(readings -> readings.size() == 1)
                .flatMap(Set::stream).toList();
        if (bounded != null) {
            for (var meter : selected)
                for (var crop : bounded.getOrDefault(meter, Set.of())) witness.accept(meter, crop);
        }
        return selected;
    }

    private static final class Serif {
        private static final MeterFontMatcher MATCHER = new MeterFontMatcher(ClefOctaveNumerals::serifMeterGlyph);
    }

    private static ScoreMeterChange serifBoundaryMeter(
            MeterChangeDetector.Crop crop, byte[] labels, byte[] gray, int width, int height,
            int measure, List<MeasureRegion> measures, List<ScoreNoteEvent> notes) {
        float gap = crop.gap();
        float ownerEdge = measures.get(measure).left() * width;
        if (Math.abs(crop.left() - ownerEdge) > gap * 1.35f || crop.right() - crop.left() > gap * 2.3f)
            return null;
        int pad = Math.round(gap * .2f);
        int bottom = Math.min(crop.bottom(), Math.round(crop.firstLine() + 4.25f * gap));
        var bounded = new MeterChangeDetector.Crop(
                Math.max(0, crop.left() - pad), crop.top(), Math.min(width, crop.right() + pad),
                bottom, crop.firstLine(), gap);
        if (MeterChangeDetector.followingMeasure(bounded, width, height, measures) != measure
                || !MeterChangeDetector.precedesNotes(bounded, labels, gray, width, height, measure, measures, notes))
            return null;
        var reading = readCrop(Serif.MATCHER, gray, width, bounded);
        String text = supportedMeter(reading);
        if (text.isBlank() && Math.min(reading.topScore(), reading.bottomScore()) >= .84f) {
            var refined = MeterCropStaff.refine(gray, width, height, bounded);
            if (!refined.equals(bounded)
                    && MeterChangeDetector.followingMeasure(refined, width, height, measures) == measure
                    && MeterChangeDetector.precedesNotes(
                            refined, labels, gray, width, height, measure, measures, notes)) {
                reading = readCrop(Serif.MATCHER, gray, width, refined);
                text = supportedMeter(reading);
            }
        }
        if (text.isBlank()) return null;
        String[] digits = text.split("/");
        var meter = new ScoreMeterChange(measure, Integer.parseInt(digits[0]), Integer.parseInt(digits[1]));
        // A strong optical pair can precede a rest or layered voices. A one-beat
        // or shorter header still needs matching duration evidence.
        boolean clearDigits = meter.quarterBeats() > 1
                && Math.min(reading.topScore(), reading.bottomScore()) >= .88f;
        return clearDigits || WrittenMeterLaneEvidence.supportsWrittenBar(meter, notes) ? meter : null;
    }

    private static String supportedMeter(Reading font) {
        return MusicalOcrEvidence.fontMeter(
                font.text(), font.topScore(), font.bottomScore(), Set.of(), Set.of());
    }

    static boolean provesPairedDuple(byte[] gray, int width, int height, MeterChangeDetector.Crop crop) {
        return "2/4".equals(dupleVote(gray, width, crop));
    }

    static String dupleVote(byte[] gray, int width, MeterChangeDetector.Crop crop) {
        var bundled = Bundled.MATCHER;
        int cw = crop.right() - crop.left(), ch = crop.bottom() - crop.top();
        int[] pixels = MeterCropRaster.copyGray(gray, width, crop.left(), crop.top(), cw, ch);
        MeterCropRaster.prepare(pixels, cw, ch, crop.top(), crop.firstLine(), crop.gap(), false);
        return bundled.matcher.readPairedDuple(pixels, cw, ch,
                Math.round(crop.firstLine() + 2 * crop.gap()) - crop.top(),
                crop.firstLine() - crop.top(), crop.gap()).text();
    }

    static Reading readCrop(byte[] gray, int width, int height, MeterChangeDetector.Crop crop) {
        var matcher = Bundled.MATCHER;
        var font = readCrop(matcher, gray, width, crop);
        if (!font.text().isBlank()) return font;
        var refined = MeterCropStaff.refine(gray, width, height, crop);
        return refined.equals(crop) ? font
                : readCrop(matcher, gray, width, refined);
    }

    Reading readOwnedCrop(byte[] gray, int width, MeterChangeDetector.Crop crop) {
        return readCrop(this, gray, width, crop);
    }

    private static Reading readCrop(MeterFontMatcher matcher, byte[] gray, int width,
            MeterChangeDetector.Crop crop) {
        int cw = crop.right() - crop.left(), ch = crop.bottom() - crop.top();
        int[] pixels = MeterCropRaster.copyPreparedGray(gray, width, crop, cw, ch);
        return matcher.read(pixels, cw, ch,
                Math.round(crop.firstLine() + 2 * crop.gap()) - crop.top(),
                crop.firstLine() - crop.top(), crop.gap());
    }
}
