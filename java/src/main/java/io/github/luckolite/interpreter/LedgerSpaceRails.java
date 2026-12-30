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

    // A slight error in staff spacing accumulates over three ledger lines. Verify
    // each line relative to the head instead of extrapolating one more interval.
    static boolean belowThree(byte[] ink, int w, int h, int x, int y, float gap) {
        if (!(gap >= 12 && gap <= 32) || ink == null || ink.length != (long) w * h
                || x < 1.6f * gap || x + 1.6f * gap >= w || y < 3.1f * gap || y + gap >= h)
            return false;
        int flank = Math.round(.86f * gap), end = Math.round(1.16f * gap);
        int light = 0, darkInk = 255;
        for (int row = y - Math.round(3 * gap); row <= y; row += 2) {
            int at = row * w + x;
            for (int i = -end; i <= end; i += 2) {
                int pixel = ink[at + i] & 255;
                light = Math.max(light, pixel);
                darkInk = Math.min(darkInk, pixel);
            }
        }
        if (light - darkInk < 60) return false;
        int threshold = (light + darkInk) / 2;
        int radius = Math.round(.30f * gap);
        for (int row = y - radius; row <= y + radius; row++) {
            int at = row * w + x;
            for (int i = flank; i <= end; i++)
                if ((ink[at - i] & 255) < threshold || (ink[at + i] & 255) < threshold) return false;
        }
        for (int line = 0; line < 3; line++) {
            int first = Math.round((line + .50f) * gap);
            int last = Math.round((line + .90f) * gap);
            int rows = 0, margin = Math.round(1.5f * gap);
            boolean bounded = false;
            for (int j = first; j <= last; j++) {
                int at = (y - j) * w + x;
                int dark = 0;
                for (int i = -flank; i <= flank; i++)
                    if ((ink[at + i] & 255) < threshold) dark++;
                if (dark >= .95f * (2 * flank + 1)) {
                    rows++;
                    if ((ink[at - margin] & 255) >= threshold && (ink[at + margin] & 255) >= threshold)
                        bounded = true;
                }
            }
            if (rows < 2 || !bounded) return false;
            if (line < 2) {
                int at = (y - Math.round((line + 1.1f) * gap)) * w + x;
                int lightPixels = 0;
                for (int i = -flank; i <= flank; i++)
                    if ((ink[at + i] & 255) >= threshold) lightPixels++;
                if (lightPixels < flank) return false;
            }
        }
        return true;
    }
}
