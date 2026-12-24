// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** On enlarged ledger spacing the nearest two printed rails locate a filled head more
 * reliably than extrapolating the distance between rules inside the staff. */
final class LedgerSpaceRails {
    private LedgerSpaceRails() {}

    static boolean supported(byte[] gray, byte[] labels, int w, int h, int x, int y,
            float gap, int direction) {
        return supported(gray, labels, w, h, x, y, gap, direction, false);
    }

    // For the first ledger space the far rail is the staff itself. Require it
    // to continue beyond the isolated short line underneath the head.
    static boolean firstBelow(byte[] gray, byte[] labels, int w, int h, int x, int y, float gap) {
        return supported(gray, labels, w, h, x, y, gap, -1, true);
    }

    private static boolean supported(byte[] gray, byte[] labels, int w, int h, int x, int y,
            float gap, int direction, boolean first) {
        if (first && (x < 2 * gap || x + 2 * gap >= w)) return false;
        if (!(gap >= 12 && gap <= 32) || gray == null || labels == null
                || x < gap || x + gap >= w || y < 2.15f * gap || y + 2.15f * gap >= h) return false;
        int radius = Math.round(.33f * gap), heads = 0;
        for (int j = y - radius; j <= y + radius; j++)
            for (int i = x - radius; i <= x + radius; i++)
                if (labels[j * w + i] == OmrMeasurePostProcessor.NOTEHEAD && (gray[j * w + i] & 255) < 180)
                    heads++;
        if (heads < .82f * (2 * radius + 1) * (2 * radius + 1)) return false;
        int r = Math.round(.88f * gap), near = 0, far = 0;
        for (int j = -Math.round(.23f * gap); j <= 2.04f * gap; j++) {
            int at = (y + direction * j) * w + x;
            int dark = 0;
            for (int i = -r; i <= r; i++) if ((gray[at + i] & 255) < 180) dark++;
            if (dark < .87f * (2 * r + 1)) continue;
            if (j < .32f * gap) return false;
            if (j < .8f * gap) near++;
            else if (first) {
                int extent = Math.round(1.4f * gap);
                if (j > 1.15f * gap && j < 1.65f * gap
                        && (gray[at-extent] & 255) < 180 && (gray[at+extent] & 255) < 180) far++;
            } else if (j > 1.34f * gap) far++;
        }
        return near >= 2 && far >= (first ? 2 : 1);
    }

    // Expanded short rules can sit off the extrapolated staff grid. Both must be
    // on the same side of the head, with no competing pair on the other side.
    static boolean belowBetween(byte[] gray, byte[] labels, int w, int h, int x, int y,
            float above, float below, float gap) {
        return above >= 2.2f * gap && above <= 3.2f * gap && below >= 2.2f * gap && below <= 3.4f * gap
                && gray != null && gray.length == (long) w * h && labels != null && labels.length == gray.length
                && supported(gray, labels, w, h, x, y, gap, -1)
                && !supported(gray, labels, w, h, x, y, gap, 1);
    }
}
