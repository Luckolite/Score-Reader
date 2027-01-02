// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import java.util.Map;

/** Reports source observations for an ordered document read; never modifies a score. */
final class AdjacentMeterObservation {
    private AdjacentMeterObservation() {}

    static Map<String, Object> observe(
            Map<String, Object> result, byte[] labels, byte[] original, byte[] corrected, int width, int height) {
        if (!(result.get("score") instanceof ScorePageInterpretation score)) return Map.of();
        boolean review = result.get("timingReviewMeasures") instanceof int[] flagged && flagged.length > 0;
        var observation = AdjacentMeterSource.observe(score, labels, original, corrected, width, height,
                review, witness -> MeterFontMatcher.standaloneReadings(
                        labels, original, width, height, score.measures(), score.notes(), witness));
        if (observation == null) return Map.of();
        var origin = observation.origin();
        var identity = new java.util.LinkedHashMap<String, Object>();
        identity.put("original", origin.annotationRasterSha256());
        identity.put("labels", origin.labelsSha256());
        identity.put("corrected", origin.rasterSha256());
        identity.put("width", width);
        identity.put("height", height);
        var meter = observation.meter();
        if (meter == null) identity.put("unmarked", true);
        else identity.put("meter", List.of(meter.numerator(), meter.denominator()));
        return identity;
    }
}
