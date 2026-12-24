// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** A raised ledger space can be wider than the gaps between the staff lines. */
final class InnerLedgerBeam {
    private InnerLedgerBeam() {}

    static boolean proved(byte[] gray, byte[] labels, int w, int h, int x, int y, float top, float gap) {
        if (gray == null || labels == null || gray.length != (long) w * h || labels.length != gray.length
                || !(gap >= 10 && gap <= 30) || top - y < 1.7f * gap || top - y > 2.8f * gap) return false;
        int r = Math.round(gap), count = 0;
        if (x < 4 * r || x + 4 * r >= w || y < 4 * r || y + 3 * r >= h) return false;
        for (int j = -r/3; j <= r/3; j++)
            for (int i = -r/3; i <= r/3; i++)
                if (labels[(y+j)*w+x+i] == OmrMeasurePostProcessor.NOTEHEAD
                        && (gray[(y+j)*w+x+i] & 255) < 160) count++;
        if (count < .32f * gap * gap) return false;
        int rails = 0;
        for (int j = -r; j <= 1.25f * gap; j++) {
            int dark = 0;
            for (int i = -r; i <= r; i++)
                if ((gray[(y+j)*w+x+i] & 255) < 175) dark++;
            if (dark < 1.80f*gap) continue;
            if (j < .35f * gap) return false;
            rails++;
        }
        if (rails < 2) return false;
        int shaft = 0;
        for (int i = r/2; i < r; i++) {
            int j = 0;
            for (; j < 4*r; j++) {
                int k = (y-j)*w+x+i;
                if ((gray[k] & 255) >= 175 && (gray[k-1] & 255) >= 175 && (gray[k+1] & 255) >= 175) break;
            }
            shaft = Math.max(shaft, j);
        }
        if (shaft < 2.35f * gap || shaft > 3.85f * gap) return false;
        int rows = 0;
        for (int j = shaft-1; j >= shaft-.86f*gap; j--) {
            int dark = 0;
            for (int i = -r; i <= 2*r; i++) if ((gray[(y-j)*w+x+i] & 255) < 175) dark++;
            if (dark >= 2.65f * gap) rows++;
        }
        return rows >= .32f * gap;
    }
}
