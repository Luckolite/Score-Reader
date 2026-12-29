// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Selects the attempts for local printed staff rules. */
final class StaffLocalRules {
    private StaffLocalRules() {}

    static final float CURVED_TILT_STEP = .026f;

    /**
     * A curved, unverified pitch frame can follow partial ruling or beam ink.
     * Confirm all five rules on both sides of the note and on both input planes.
     */
    static CurvedPhase confirmedCurvedPhase(byte[] prepared, byte[] source, int width, int height,
            float x, float y, int headLeft, int headRight, float floor, float gap, float nominalSlope) {
        if (source == prepared || prepared == null || source == null || gap < 9 || gap > 32
                || prepared.length != (long) width * height || source.length != prepared.length) return null;
        var phase = confirmedPhase(prepared, source, width, height, x, y, headLeft, headRight, floor, gap, 3.6f, 0);
        if (phase != null) return phase;
        // Dense notation can interrupt nearby rails while the same five lines
        // remain visible on both sides of a wider local window.
        phase = confirmedPhase(prepared, source, width, height, x, y, headLeft, headRight, floor, gap, 5.8f, nominalSlope);
        return phase != null ? phase
                : confirmedPhase(prepared, source, width, height, x, y, headLeft, headRight, floor, gap, 7.3f, nominalSlope);
    }

    private static CurvedPhase confirmedPhase(byte[] prepared, byte[] source, int width, int height,
            float x, float y, int headLeft, int headRight, float floor, float gap, float span, float nominalSlope) {
        var a = contrastPhase(source, width, height, x, headLeft, headRight, floor, gap, span, nominalSlope);
        if (a == null) return null;
        float sourceStep = (a.bottom() - y) * 2 / a.gap();
        int step = Math.round(sourceStep);
        if (step < -3 || step > 11 || Math.abs(sourceStep - step) > .26f) return null;
        var b = contrastPhase(prepared, width, height, x, headLeft, headRight, floor, gap, span, nominalSlope);
        if (b == null || Math.abs(a.bottom() - b.bottom()) >= gap * .16f
                || Math.abs(a.gap() - b.gap()) >= gap * .08f
                || Math.abs((b.bottom() - y) * 2 / b.gap() - step) > .26f) return null;
        float slope = Math.abs(a.slope() - b.slope()) <= 2 * CURVED_TILT_STEP
                ? (a.slope() + b.slope()) * .5f : Float.NaN;
        if (span > 3.6f && !Float.isFinite(slope)) return null;
        return new CurvedPhase(a.bottom(), a.gap(), slope);
    }

    record CurvedPhase(float bottom, float gap, float slope) {}

    private record ContrastPhase(int bottom, float gap, float slope, float score) {}

    private static ContrastPhase contrastPhase(byte[] gray, int width, int height,
            float x, int headLeft, int headRight, float floor, float gap, float span, float nominalSlope) {
        int left = Math.round(x - gap * span), right = Math.round(x + gap * span);
        int leftEnd = headLeft - Math.round(gap * .2f), rightStart = headRight + Math.round(gap * .2f);
        int colsLeft = leftEnd - left, colsRight = right - rightStart;
        int top = Math.round(floor - gap * 7), end = Math.round(floor + gap * 2.3f);
        int flank = Math.max(3, Math.round(gap * .23f)), lean = Math.max(Math.round(gap * 1.1f), (int)Math.ceil(gap * span * 10 * CURVED_TILT_STEP));
        if (left < 0 || right > width || colsLeft < 16 || colsRight < 16
                || top < flank + lean || end + flank + lean >= height) return null;
        int first = Math.round(floor - 2 * gap), last = Math.round(floor + 2 * gap);
        int[] a = new int[end - top + 1], b = new int[a.length];
        float[] scores = new float[last - first + 1];
        ContrastPhase best = null;
        int subdivisions = span > 3.6f ? 2 : 1;
        float tiltStep = CURVED_TILT_STEP / subdivisions;
        int center = Math.round(nominalSlope / tiltStep);
        int radius = subdivisions == 1 ? 10 : 5;
        int limit = 10 * subdivisions;
        // The tracked direction only guides the search. Each raster must still prove all five rules.
        for (int tilt = Math.max(-limit, center - radius); tilt <= Math.min(limit, center + radius); tilt++) {
            float slope = tilt * tiltStep;
            java.util.Arrays.fill(a, 0);
            java.util.Arrays.fill(b, 0);
            projectContrast(gray, width, x, slope, flank, top, end, left, leftEnd, a);
            projectContrast(gray, width, x, slope, flank, top, end, rightStart, right, b);
            for (float localGap = gap * .84f; localGap < gap * 1.16f; localGap += .35f) {
                for (int bottom = first; bottom <= last; bottom++) {
                    int count = 0;
                    float minimum = 1;
                    for (int rail = 0; rail < 5; rail++) {
                        int at = bottom - Math.round(localGap * rail) - top;
                        minimum = Math.min(minimum, Math.min(a[at] / (float) colsLeft, b[at] / (float) colsRight));
                        count += a[at] + b[at];
                    }
                    if (minimum < .4f) continue;
                    float score = minimum * .52f + .096f * count / (colsLeft + colsRight);
                    scores[bottom - first] = Math.max(scores[bottom - first], score);
                    if (best == null || score > best.score()) best = new ContrastPhase(bottom, localGap, slope, score);
                }
            }
        }
        if (best == null) return null;
        for (int bottom = first; bottom <= last; bottom++)
            if (scores[bottom - first] >= best.score() * .92f
                    && Math.abs(bottom - best.bottom()) > gap * .62f) return null;
        return best;
    }

    private static void projectContrast(byte[] gray, int width, float x, float slope, int flank,
            int top, int end, int left, int right, int[] counts) {
        int distance = flank * width;
        for (int col = left; col < right; col++) {
            int shift = Math.round((col - x) * slope);
            for (int row = top, at = (top + shift) * width + col; row <= end; row++, at += width) {
                int tone = gray[at] & 255;
                if ((gray[at - distance] & 255) >= tone + 14
                        && (gray[at + distance] & 255) >= tone + 14) counts[row - top]++;
            }
        }
    }


    static float[] localRules(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            float x,
            int headLeft,
            int headRight,
            float referenceBottom,
            float gap) {
        return localRules(
                labels, gray, width, height, x, headLeft, headRight, referenceBottom, gap, false);
    }

    static float[] localRules(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            float x,
            int headLeft,
            int headRight,
            float referenceBottom,
            float gap,
            boolean curved) {
        // Curled paper can turn sharply after the final reliable wide sample.
        // Compare complete rules in a sloped window instead of extrapolating
        // the last wide-strip slope past the printed note.
        // Require page-level curvature evidence before trying inclined rules:
        // beams on a flat staff can otherwise form a competing tilted pattern.
        if (StaffRasterSourcePolicy.REUSE_LOCAL_PROJECTION) {
            if (!curved) {
                return StaffPitchTrack.localRulesWithSlope(labels, gray, width, height, x, headLeft, headRight,
                        referenceBottom, gap, 0);
            }
            return StaffPitchTrack.retryLocalRules(labels, gray, width, height, x, headLeft, headRight,
                    referenceBottom, gap, false, false, 205);
        } else {
            for (float slope :
                    curved
                            ? new float[] {0, .04f, -.04f, .08f, -.08f, .12f, -.12f, .16f, -.16f}
                            : new float[] {0}) {
                float[] found =
                        StaffPitchTrack.localRulesWithSlope(
                                labels,
                                gray,
                                width,
                                height,
                                x,
                                headLeft,
                                headRight,
                                referenceBottom,
                                gap,
                                slope);
                if (found != null) return found;
            }
            return null;
        }
    }

    /** White paper can curl beyond the last broad sample. Require all five rules
     * on both sides of the head before replacing that broad pitch reference. */
    static float[] localPrintedRules(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            float x,
            int headLeft,
            int headRight,
            float referenceBottom,
            float gap) {
        if (StaffRasterSourcePolicy.REUSE_LOCAL_PROJECTION) {
            return StaffPitchTrack.retryLocalRules(labels, gray, width, height, x, headLeft, headRight,
                    referenceBottom, gap, true, false, 205);
        } else {
            for (float slope : new float[] {0, .04f, -.04f, .08f, -.08f, .12f, -.12f, .16f, -.16f}) {
                float[] found =
                        StaffPitchTrack.localRulesWithSlope(
                                labels,
                                gray,
                                width,
                                height,
                                x,
                                headLeft,
                                headRight,
                                referenceBottom,
                                gap,
                                slope,
                                true);
                if (found != null) return found;
            }
            return null;
        }
    }

    /** A pale local group still needs all five contrasted rules on both sides
     * and the same semantic staff support as the ordinary printed-rule path. */
    static float[] localFadedRules(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            float x,
            int headLeft,
            int headRight,
            float referenceBottom,
            float gap) {
        if (StaffRasterSourcePolicy.REUSE_LOCAL_PROJECTION) {
            return StaffPitchTrack.retryLocalRules(labels, gray, width, height, x, headLeft, headRight,
                    referenceBottom, gap, true, false, 225);
        } else {
            for (float slope : new float[] {0, .04f, -.04f, .08f, -.08f, .12f, -.12f, .16f, -.16f}) {
                float[] found =
                        StaffPitchTrack.localRulesWithSlope(
                                labels,
                                gray,
                                width,
                                height,
                                x,
                                headLeft,
                                headRight,
                                referenceBottom,
                                gap,
                                slope,
                                true,
                                false,
                                225);
                if (found != null) return found;
            }
            return null;
        }
    }

    /** A beam may cover one rule beside a head near the printed staff edge.
     * Keep nine independently contrasted side/rule observations and require
     * thick ink plus a staff label at the single covered observation. */
    static float[] localOccludedRules(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            float x,
            int headLeft,
            int headRight,
            float referenceBottom,
            float gap) {
        if (StaffRasterSourcePolicy.REUSE_LOCAL_PROJECTION) {
            return StaffPitchTrack.retryLocalRules(labels, gray, width, height, x, headLeft, headRight,
                    referenceBottom, gap, true, true, 205);
        } else {
            for (float slope : new float[] {0, .04f, -.04f, .08f, -.08f, .12f, -.12f, .16f, -.16f}) {
                float[] found =
                        StaffPitchTrack.localRulesWithSlope(
                                labels,
                                gray,
                                width,
                                height,
                                x,
                                headLeft,
                                headRight,
                                referenceBottom,
                                gap,
                                slope,
                                true,
                                true);
                if (found != null) return found;
            }
            return null;
        }
    }
}
