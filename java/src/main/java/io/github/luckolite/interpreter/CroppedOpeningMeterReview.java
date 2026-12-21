// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Standalone initial-meter retry for isolated system captures. */
final class CroppedOpeningMeterReview {
    private CroppedOpeningMeterReview() {}

    /** A wide isolated ensemble system can omit the original time signature. */
    static ScoreMeterChange suggest(ScorePageInterpretation score, float[] measures,
                                                int width, int height) {
        if (width < 2L * height || measures.length < 3 || !score.meterChanges().isEmpty()
                || score.openingPickup() || !score.multiRestGroups().isEmpty()
                || score.notes().isEmpty() || score.notes().stream().anyMatch(n -> n.staffCount() != 2))
            return null;
        if (score.measures().stream().anyMatch(m -> m.cadenceQuarterBeats() != 0)) return null;

        var lanes = new ArrayList<List<Double>>();
        for (int i = 0; i < measures.length; i++) lanes.add(WrittenMeterLaneEvidence.reliableLaneTotals(score.notes(), i));
        for (int quarters : new int[]{2, 3}) {
            // Later complete clocks may already establish a meter that the
            // default reading failed to apply to the first physical bar.
            if (measures[0] == 4 && measures[1] == quarters && measures[2] == quarters
                    && lanes.get(0).stream().anyMatch(v -> WrittenMeterLaneEvidence.closeDuration(v, quarters))) {
                boolean uniform = true;
                for (int i = 1; i < measures.length; i++) uniform &= measures[i] == quarters;
                if (uniform) return new ScoreMeterChange(0, quarters, 4);
            }
            // A run of complete opening clocks can establish the meter
            // even when the final, more polyphonic bars revert to default.
            int leading = 0, supported = 0;
            while (leading < measures.length && measures[leading] == quarters) {
                if (lanes.get(leading).stream().anyMatch(
                        v -> WrittenMeterLaneEvidence.closeDuration(v, quarters))) supported++;
                leading++;
            }
            if (leading >= 3 && 2 * leading >= measures.length && supported >= 2
                    && leading < measures.length) {
                boolean defaults = true;
                for (int i = leading; i < measures.length; i++) defaults &= measures[i] == 4;
                if (defaults) return new ScoreMeterChange(0, quarters, 4);
            }
        }
        for (float quarters : new float[]{1.5f, 2f, 3f}) {
            int agreement = 0;
            for (var bar : lanes) {
                if (bar.size() == 2 && bar.stream().allMatch(v -> WrittenMeterLaneEvidence.closeDuration(v, quarters)))
                    agreement++;
            }
            if (agreement >= 3 && 2 * agreement > measures.length) {
                return quarters == 1.5f ? new ScoreMeterChange(0, 3, 8)
                        : new ScoreMeterChange(0, (int) quarters, 4);
            }
        }
        // A complete six-quarter measure has independent cross-staff
        // support even when one written subdivision was missed.
        int wideAgreement = 0;
        for (var bar : lanes) {
            if (bar.size() == 2 && bar.stream().allMatch(v -> v >= 5.5 && v <= 6.05)
                    && bar.stream().anyMatch(v -> WrittenMeterLaneEvidence.closeDuration(v, 6))) {
                wideAgreement++;
                if (wideAgreement >= 2) return new ScoreMeterChange(0, 6, 4);
            } else wideAgreement = 0;
        }
        return WrittenMeterLaneEvidence.croppedMeter(score.measures(), score.notes(), width, height);
    }
}
