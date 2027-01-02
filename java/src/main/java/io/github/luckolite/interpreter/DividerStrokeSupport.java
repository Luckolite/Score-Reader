// Copyright 2027 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Necessary row coverage for a divider, before and after fitting the five staff rules. */
final class DividerStrokeSupport {
    private DividerStrokeSupport() {}

    static int lean(float gap) {
        return Math.max(2, Math.round(gap * .7f));
    }

    static boolean labeled(byte label) {
        return OmrMeasurePostProcessor.isVerticalInk(label) || label == OmrMeasurePostProcessor.CLEF_OR_KEY;
    }

    static boolean dark(byte[] source, byte[] prepared, int at) {
        return (source[at] & 255) < 155 && (prepared[at] & 255) < 155;
    }

    static boolean enough(int semantic, int dark, float gap) {
        return semantic >= gap * 2.4f && dark >= gap * 2.6f;
    }

    /**
     * Count each row that could contribute to any allowed shaft. The two kinds
     * of evidence can occur in different columns or on different rows.
     * A positive result still requires the full fit and a single coherent axis.
     */
    static boolean possible(byte[] labels, byte[] prepared, byte[] source, int width, int height,
            int x, float hint, float gap) {
        // nearbyPrintedRules moves the hint by at most 2.5 gaps, bilateralRules
        // by another .2 and directionPitch allows .3 of fit error and 8% drift.
        // Round the envelope outward, leaving room for integer endpoint rounding.
        float minGap = gap * .9f, maxGap = gap * 1.1f;
        int top = Math.max(0, (int) Math.floor(hint - 3.1f * gap - 4 * maxGap));
        int bottom = Math.min(height - 1, (int) Math.ceil(hint + 3.1f * gap));
        int radius = (lean(maxGap) + 1) / 2;
        int left = Math.max(1, x - radius), right = Math.min(width - 2, x + radius);
        int semantic = 0, dark = 0;
        for (int y = top; y <= bottom; y++) {
            int first = y * width + left, last = y * width + right;
            for (int at = first - 1; at <= last + 1; at++) {
                if (labeled(labels[at])) {
                    semantic++;
                    break;
                }
            }
            for (int at = first; at <= last; at++) {
                if (dark(source, prepared, at)) {
                    dark++;
                    break;
                }
            }
            if (enough(semantic, dark, minGap)) return true;
        }
        return false;
    }
}
