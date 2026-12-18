// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Source ownership for a pale, stemless candidate before the start of a printed system. */
final class LeftOfPrintedStaffArtwork {
    static boolean proves(
            byte[] gray, int width, int height, int left, int right, int top, int bottom,
            float staffTop, float gap, int ink) {
        if (gray == null || gap < 8) return false;
        int radius = Math.round(gap * .16f);
        int staffEnd = Math.round(staffTop + gap * 4);
        int near = right + Math.round(gap * .9f);
        int distal = right + Math.round(gap * 5);
        if (left < 0 || top < 0 || bottom >= height || distal >= width
                || staffTop < radius || staffEnd + radius >= height) return false;
        // Pale real notes must have either printed head ink or a staff at their position.
        for (int y = top; y <= bottom; y++)
            for (int x = left; x <= right; x++)
                if ((gray[y * width + x] & 255) < ink) return false;
        for (int x = left; x <= near; x += Math.max(1, radius))
            if (printedRules(gray, width, x, staffTop, gap, radius) >= 2) return false;
        int columns = 0;
        for (int x = near + 1; x <= distal; x++) {
            if (printedRules(gray, width, x, staffTop, gap, radius) < 4) columns = 0;
            else if (++columns >= Math.round(gap * 1.25f)) return true;
        }
        return false;
    }

    private static int printedRules(
            byte[] gray, int width, int x, float top, float gap, int radius) {
        int found = 0;
        for (int line = 0; line < 5; line++) {
            int center = Math.round(top + line * gap);
            for (int y = center - radius; y <= center + radius; y++) {
                if ((gray[y * width + x] & 255) >= 155) continue;
                found++;
                break;
            }
        }
        return found;
    }
}
