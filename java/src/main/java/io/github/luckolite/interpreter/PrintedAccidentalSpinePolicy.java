// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Keeps each decoder's established accidental ownership rules during source sharing. */
final class PrintedAccidentalSpinePolicy {
    static final boolean RECOVERS_DOTTED_REPEATS = true;
    static final boolean PROVES_DOTTED_SIXTH_SHARPS = true;
    static final boolean RETAINS_BEAMED_SIGN_OWNERS = true;

    private PrintedAccidentalSpinePolicy() {}

    // Permit one extra missing row only where a staff line obscures the
    // upright. The two crossbars and both stem extensions are still required.
    static boolean interruptedByStaff(byte[] labels, byte target, int width, int nextRow,
            int spine, int glyphWidth, int missing, float gap) {
        if (target != OmrMeasurePostProcessor.CLEF_OR_KEY
                || missing != Math.max(2, Math.round(gap * .22f)) + 1) return false;
        int ruled = 0;
        for (int k = 1; k <= missing; k++) {
            int start = nextRow - k * width;
            if (labels[start + spine] != OmrMeasurePostProcessor.STAFF) continue;
            int support = 0;
            for (int x = 0; x < glyphWidth; x++)
                if (labels[start + x] == OmrMeasurePostProcessor.STAFF) support++;
            if (support >= .35f * gap) ruled++;
        }
        return 2 * ruled >= missing;
    }
}
