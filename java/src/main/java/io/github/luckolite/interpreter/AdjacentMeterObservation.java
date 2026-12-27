// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Reports source observations for an ordered document read; never modifies a score. */
final class AdjacentMeterObservation {
    private AdjacentMeterObservation() {}

    static Map<String, Object> observe(
            Map<String, Object> result, byte[] labels, byte[] original, byte[] corrected, int width, int height) {
        if (!(result.get("score") instanceof ScorePageInterpretation score)
                || score.measures().isEmpty() || score.notes().isEmpty() || score.openingPickup())
            return Map.of();
        var printed = score.meterChanges();
        if (printed.size() > 1 || printed.isEmpty()
                && (!(result.get("timingReviewMeasures") instanceof int[] flagged) || flagged.length == 0))
            return Map.of();
        var origin = score.clockContextSource().origin();
        var source = AcceptedMeterHeaderBounds.source(labels, original, width, height, score.measures());
        var correctedSha = corrected == original ? source.rawSha : ScoreClockContextCapture.digest(corrected);
        if (!source.rawSha.equals(origin.annotationRasterSha256())
                || !source.labelSha.equals(origin.labelsSha256())
                || !correctedSha.equals(origin.rasterSha256())) return Map.of();
        var candidates = MeterCandidateSourcePolicy.pageCandidates(
                labels, original, width, height, score.measures(), score.notes());
        if (!candidates.readings().isEmpty()) return Map.of();
        var identity = new java.util.LinkedHashMap<String, Object>();
        identity.put("original", source.rawSha);
        identity.put("labels", source.labelSha);
        identity.put("corrected", correctedSha);
        identity.put("width", width);
        identity.put("height", height);
        if (printed.isEmpty()) {
            if (!candidates.crops().isEmpty()) return Map.of();
            identity.put("unmarked", true);
            return identity;
        }
        if (printed.get(0).measureIndex() >= score.measures().size()) return Map.of();
        var observations = new ArrayList<ScoreMeterProducerSource.Observation>();
        var selected = MeterFontMatcher.standaloneReadings(labels, original, width, height, score.measures(),
                score.notes(), (winner, crop) -> observations.add(new ScoreMeterProducerSource.Observation(
                        source, observations.size(), winner.measureIndex(), crop,
                        winner.numerator() + "/" + winner.denominator(), 1, "STANDALONE_FONT_READ")));
        if (!selected.equals(printed) || candidates.crops().stream().anyMatch(crop ->
                observations.stream().noneMatch(row -> row.crop().equals(crop)))) return Map.of();
        var captured = ScoreMeterProducerSource.capture(source, observations, selected);
        if (!captured.corroboratedReadings().equals(printed)) return Map.of();
        var meter = printed.get(0);
        identity.put("meter", List.of(meter.numerator(), meter.denominator()));
        return identity;
    }
}
