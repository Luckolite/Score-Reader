// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

/** Corroborate a single printed meter or an unmarked successor on the exact selected raster. */
final class AdjacentMeterSource {
    private AdjacentMeterSource() {}

    interface FontReader {
        List<ScoreMeterChange> read(BiConsumer<ScoreMeterChange, MeterChangeDetector.Crop> witness);
    }

    /** A null meter denotes an unmarked page. A missing observation conveys no evidence. */
    record Observation(ScoreClockContextSource.Origin origin, ScoreMeterChange meter) {}

    static Observation observe(
            ScorePageInterpretation score,
            byte[] labels,
            byte[] raw,
            byte[] corrected,
            int width,
            int height,
            boolean reviewUnmarked,
            FontReader font) {
        if (score == null
                || score.measures().isEmpty()
                || score.notes().isEmpty()
                || score.openingPickup()
                || corrected == null
                || corrected.length != (long) width * height) return null;
        var printed = score.meterChanges();
        if (printed.size() > 1 || printed.isEmpty() && !reviewUnmarked) return null;
        var origin = score.clockContextSource().origin();
        if (origin.width() != width || origin.height() != height) return null;
        var source = AcceptedMeterHeaderBounds.source(labels, raw, width, height, score.measures());
        if (source == null
                || !source.rawSha.equals(origin.annotationRasterSha256())
                || !source.labelSha.equals(origin.labelsSha256())) return null;
        String raster =
                corrected == raw ? source.rawSha : ScoreClockContextCapture.digest(corrected);
        if (!raster.equals(origin.rasterSha256())) return null;
        var candidates =
                MeterCandidateSourcePolicy.pageCandidates(
                        labels, raw, width, height, score.measures(), score.notes());
        if (!candidates.readings().isEmpty()) return null;
        if (printed.isEmpty())
            return candidates.crops().isEmpty() ? new Observation(origin, null) : null;
        if (printed.get(0).measureIndex() >= score.measures().size()) return null;

        var observations = new ArrayList<ScoreMeterProducerSource.Observation>();
        var selected =
                font.read(
                        (winner, crop) ->
                                observations.add(
                                        new ScoreMeterProducerSource.Observation(
                                                source,
                                                observations.size(),
                                                winner.measureIndex(),
                                                crop,
                                                winner.numerator() + "/" + winner.denominator(),
                                                1,
                                                "STANDALONE_FONT_READ")));
        if (!selected.equals(printed)
                || candidates.crops().stream()
                        .anyMatch(
                                crop ->
                                        observations.stream()
                                                .noneMatch(row -> row.crop().equals(crop))))
            return null;
        var captured = ScoreMeterProducerSource.capture(source, observations, selected);
        if (!captured.corroboratedReadings().equals(printed)) return null;
        return new Observation(origin, printed.get(0));
    }
}
