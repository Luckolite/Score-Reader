// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Optical uncertainty only. A midpoint between staff positions is never evidence for changing the pitch. */
final class StaffGeometryReview {
    private StaffGeometryReview() {}

    record Flag(int measureIndex, int staffIndex, int sourceNoteIndex,
            int step, float opticalPosition, float gap) {}

    static List<Flag> inspect(ScorePageInterpretation score, byte[] labels, byte[] original,
            int width, int height) {
        return measure(score, labels, original, width, height, -1);
    }

    static List<Flag> measure(ScorePageInterpretation score, byte[] labels, byte[] original,
            int width, int height, int only) {
        if (score == null || labels == null || original == null || width < 97 || height < 24
                || labels.length != (long) width * height || original.length != labels.length)
            return List.of();
        var result = new ArrayList<Flag>();
        float[] rows = new float[32];
        boolean[] bilateral = new boolean[rows.length];
        for (int i = Math.max(0, only); i < score.notes().size() && (only < 0 || i == only); i++) {
            var n = score.notes().get(i);
            int bar = n.measureIndex(), step = n.staffStep();
            if (bar < 0 || bar >= score.measures().size() || !Float.isFinite(n.pageY())
                    || !Float.isFinite(n.positionInMeasure()) || n.crossStaffBeam()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || step < -2 || step > 10
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL) continue;
            var m = score.measures().get(bar);
            float y = n.pageY() * height;
            int x = Math.round(width * (m.left() + (m.right() - m.left()) * n.positionInMeasure()));
            if (x < 48 || x >= width - 48 || Math.round(y) < 3 || Math.round(y) >= height - 3
                    || !hasHead(labels, original, width, x, Math.round(y))) continue;
            int start = Math.max(0, Math.round(y - Math.max(1, 9 - step) * 16));
            int stop = Math.min(height - 1, Math.round(y + Math.max(1, step + 1) * 16));
            int count = findRules(labels, original, width, x, start, stop, rows, bilateral);
            float chosenGap = 0, chosenPosition = 0;
            for (int a = 0; a + 4 < count; a++) {
                // Least-squares fit limits the effect of a partially occluded outer rule.
                float gap = (2 * (rows[a + 4] - rows[a]) + rows[a + 3] - rows[a + 1]) / 10;
                float middle = 0;
                int supported = 0;
                for (int j = a; j <= a + 4; j++) {
                    middle += rows[j];
                    if (bilateral[j]) supported++;
                }
                middle *= .2f;
                if (supported < 3) continue;
                if (gap < 6 || gap > 32) continue;
                float position = 4 + (middle - y) * 2 / gap;
                float distance = Math.abs(position - step);
                if (distance > .8f || !regular(rows, a, middle, gap)) continue;
                if (chosenGap != 0) {
                    chosenGap = 0;
                    break;
                }
                chosenGap = gap;
                chosenPosition = position;
            }
            if (chosenGap != 0 && (only >= 0 || Math.abs(chosenPosition - step) >= .38f))
                result.add(new Flag(bar, n.staffIndex(), i, step, chosenPosition, chosenGap));
        }
        return List.copyOf(result);
    }

    private static boolean hasHead(byte[] labels, byte[] original, int w, int x, int y) {
        int hits = 0, darkRows = 0;
        for (int j = y - 3; j <= y + 3; j++) {
            int dark = 0;
            for (int p = j * w + x - 4; p <= j * w + x + 4; p++) {
                if (labels[p] == OmrMeasurePostProcessor.SYMBOL && (original[p] & 255) < 120)
                    dark++;
                if (labels[p] == OmrMeasurePostProcessor.NOTEHEAD && (original[p] & 255) < 205
                        && ++hits >= 3) return true;
            }
            if (dark >= 6) darkRows++;
        }
        return darkRows >= 5;
    }

    // Sample both wings outside the head. Raw ink, weighted by contrast, refines the
    // centre of the labelled band to avoid a one-pixel shift from a ragged mask.
    private static int findRules(byte[] labels, byte[] source, int w, int x, int start, int stop,
            float[] rows, boolean[] bilateral) {
        int count = 0, mass = 0;
        long moment = 0;
        boolean both = false;
        for (int y = start; y <= stop; y++) {
            int p = y * w + x, left = 0, right = 0;
            for (int d = 12; d <= 48; d += 2) {
                if (labels[p - d] == OmrMeasurePostProcessor.STAFF)
                    left += Math.max(0, 215 - (source[p - d] & 255));
                if (labels[p + d] == OmrMeasurePostProcessor.STAFF)
                    right += Math.max(0, 215 - (source[p + d] & 255));
            }
            if (left + right >= 275) {
                both |= left >= 80 && right >= 80;
                mass += left + right;
                moment += (long) y * (left + right);
            } else if (mass > 0) {
                if (count == rows.length) return 0;
                bilateral[count] = both;
                both = false;
                rows[count++] = moment / (float) mass;
                moment = mass = 0;
            }
        }
        return count;
    }

    private static boolean regular(float[] rows, int a, float middle, float gap) {
        for (int i = 0; i < 5; i++)
            if (Math.abs(rows[a + i] - middle - (i - 2) * gap) > gap * .12f) return false;
        return true;
    }
}
