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

    // Spacing error accumulates at the outer rules. An occluded estimate alone
    // cannot supersede the printed frame. Require the same exterior space from
    // a complete five-rule fit on both sides of the head and both image planes.
    static float[] confirmedOuterSpace(byte[] labels, byte[] prepared, byte[] source, int w, int h,
            float x, float y, int left, int right, float bottom, float gap) {
        float step = 2 * (bottom - y) / gap;
        if (!(step >= 8.25f && step < 8.5f || step > -.5f && step <= -.25f)
                || gap < 9 || gap > 32) return null;
        int target = step > 8 ? 9 : -1;
        var partial = localOccludedRules(labels, prepared, w, h, x, left, right, bottom, gap);
        if (partial == null || Math.abs(2 * (partial[0] - y) / partial[1] - target) > .2f) return null;
        var fit = confirmedCurvedPhase(prepared, source, w, h, x, y, left, right, bottom, gap, 0);
        if (fit == null || !Float.isFinite(fit.slope()) || Math.abs(fit.bottom() - partial[0]) > .12f * gap
                || Math.abs(fit.gap() - partial[1]) > .035f * gap
                || Math.abs(2 * (fit.bottom() - y) / fit.gap() - target) > .2f) return null;
        return new float[] {fit.bottom(), fit.gap()};
    }

    // A curved staff can flatten or reverse before the right barline.
    // Require a five-rule fit in both planes that disagrees with the tangent.
    static float[] closingUpperTrack(byte[] prepared, byte[] raw, int w, int h, float x, float y,
            int left, int right, float floor, float gap, float slope) {
        float phase = 2 * (floor - y) / gap;
        int prior = Math.round(phase);
        boolean edge = prior == 7 && phase >= 7.25f && phase < 7.5f && slope < 0;
        if (!edge && !(slope >= .075f && prior >= 0 && prior <= 8)) return null;
        var fit = confirmedCurvedPhase(prepared, raw, w, h, x, y, left, right, floor, gap, slope);
        if (fit == null || !Float.isFinite(fit.slope()) || Math.abs(fit.gap()-gap) > .09f*gap) return null;
        int step = Math.round(2 * (fit.bottom()-y) / fit.gap());
        if (edge) {
            if (step != 8 || fit.slope() < .025f || fit.bottom() <= floor) return null;
        } else if (step != prior - 2 || slope - fit.slope() < .065f
                || Math.abs(floor - fit.bottom() - gap) > .22f * gap) return null;
        return new float[]{fit.bottom(), fit.gap()};
    }

    // The opening of a curved bass staff can sit several spaces below its
    // extrapolated track. Verify a complete widening five-rule group in both
    // images. Keep a single narrow search and reject flat or marginal fits.
    static float[] recedingOpening(byte[] prepared, byte[] raw, int w, int h, float x, float y,
            int left, int right, float floor, float gap) {
        if (prepared == raw || prepared == null || raw == null || prepared.length != (long) w*h
                || raw.length != prepared.length || !(gap >= 9 && gap <= 26)
                || floor - y < -2.5f*gap || floor - y > 4*gap) return null;
        var fit = confirmedPhase(prepared, raw, w, h, x, y, left, right,
                floor + gap, 1.125f*gap, 3.6f, 0);
        // At the upper rule the extrapolated floor can already be close to the
        // true track. Check its neighborhood when the lower window missed.
        if (fit == null && floor - y >= 3*gap)
            fit = confirmedPhase(prepared, raw, w, h, x, y, left, right,
                    floor, 1.125f*gap, 3.6f, 0);
        if (fit == null || !(fit.slope() <= -.10f) || fit.gap() < 1.03f*gap
                || fit.bottom() < floor + .72f*gap || fit.bottom() > floor + 3.5f*gap) return null;
        int step = Math.round(2*(fit.bottom() - y)/fit.gap());
        if (step < 0 || step > 9) return null;
        return new float[]{fit.bottom(), fit.gap()};
    }

    // A bowed middle staff can drop by one rule relative to its extrapolated
    // track. The edge fit must slope outwards on both sides of the head.
    static float[] curvedInteriorEdge(byte[] prepared, byte[] raw, int w, int h, float x, float y,
            int left, int right, float floor, float gap, float slope) {
        if (prepared == raw || prepared == null || raw == null || prepared.length != (long) w*h
                || raw.length != prepared.length || !(gap >= 9 && gap <= 26)
                || floor - y < -gap || floor - y > 3*gap) return null;
        boolean opening = x < w * .5f;
        var fit = confirmedPhase(prepared, raw, w, h, x, y, left, right,
                floor, gap, opening ? 3.6f : 8f, opening ? 0 : slope);
        if (fit == null || !(opening ? fit.slope() <= -.05f : fit.slope() >= .03f)
                || Math.abs(fit.gap() - gap) > .08f * gap
                || Math.abs(fit.bottom() - floor - gap) > .25f * gap) return null;
        int step = Math.round(2 * (fit.bottom() - y) / fit.gap());
        return step >= 0 && step <= 8 ? new float[]{fit.bottom(), fit.gap()} : null;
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

    // A tangent extrapolated beyond the last verified segment can drift off a curved staff.
    // The measure bounds only center the search. Require five actual rules on both planes.
    static CurvedPhase displacedMeasurePhase(byte[] prepared, byte[] source, int width, int height,
            float x, float y, int left, int right, float mid, float gap, float bottom, float localGap) {
        float drift = Math.abs(bottom - 2 * localGap - mid);
        if (gap < 9 || gap > 26 || drift < .9f * gap || drift > 2.5f * gap
                || Math.abs(y - mid) > 3.5f * gap) return null;
        var fit = confirmedCurvedPhase(prepared, source, width, height, x, y, left, right,
                mid + 2 * gap, gap, 0);
        if (fit == null || Math.abs(fit.bottom() - 2 * fit.gap() - mid) > .65f * gap
                || Math.abs(fit.bottom() - bottom) < .8f * gap) return null;
        return fit;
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


    // A cropped horizontal projection can lose every slanted rule. Refit all five
    // at the same tilt on both sides and verify a finite ledger through the head.
    static boolean firstLedgerAbove(byte[] prepared, byte[] source, int width, int height,
            float x, float y, int left, int right, float bottom, float gap) {
        if (source == prepared || prepared == null || source == null || gap < 9 || gap > 32
                || !Float.isFinite(x + y + bottom + gap) || prepared.length != (long) width * height
                || source.length != prepared.length || bottom - y < gap * 6.5f || bottom - y > gap * 7.25f
                || right - left < gap || right - left > 1.8f * gap
                || x < 4 * gap || x >= width - 4 * gap || y < gap || y >= height - 8 * gap) return false;
        if (!ledgerAndStem(source, width, x, y, gap) || !ledgerAndStem(prepared, width, x, y, gap)) return false;
        var a = contrastPhase(source, width, height, x, left, right, bottom, gap, 3.6f, 0);
        if (!firstLedgerPhase(a, y, gap)) return false;
        var b = contrastPhase(prepared, width, height, x, left, right, bottom, gap, 3.6f, 0);
        return firstLedgerPhase(b, y, gap) && Math.abs(a.slope() - b.slope()) <= 2 * CURVED_TILT_STEP
                && Math.abs(a.bottom() - b.bottom()) <= gap * .14f && Math.abs(a.gap() - b.gap()) <= gap * .06f;
    }

    private static boolean firstLedgerPhase(ContrastPhase fit, float y, float gap) {
        if (fit == null || fit.score() < .75f || Math.abs(fit.gap() - gap) > gap * .08f
                || Math.abs(fit.slope()) < 2 * CURVED_TILT_STEP) return false;
        float distance = (fit.bottom() - y) / fit.gap() - 4;
        return distance >= .85f && distance <= 1.36f;
    }

    private static boolean ledgerAndStem(byte[] ink, int width, float x, float y, float gap) {
        for (int side : new int[] {-1, 1}) {
            int seen = 0, flank = Math.round(.31f * gap);
            for (int dx = Math.round(.84f * gap); dx <= Math.round(1.04f * gap); dx++) {
                int col = Math.round(x) + side * dx;
                for (int row = Math.round(y - .17f * gap); row <= Math.round(y + .17f * gap); row++) {
                    int i = row * width + col;
                    int tone = ink[i] & 255;
                    if (tone < 115 && (ink[i - width * flank] & 255) >= tone + 75
                            && (ink[i + width * flank] & 255) >= tone + 75
                            && (ink[row * width + Math.round(x + side * gap * 1.45f)] & 255) >= tone + 75) {
                        seen++;
                        break;
                    }
                }
            }
            if (seen < .16f * gap) return false;
        }
        int stem = 0;
        for (int row = Math.round(y + gap * .7f); row <= Math.round(y + gap * 2.65f); row++) {
            for (int col = Math.round(x - .95f * gap); col <= Math.round(x - .45f * gap); col++) {
                if ((ink[row * width + col] & 255) < 115) { stem++; break; }
            }
        }
        return stem >= 1.78f * gap;
    }


    // A blurred line can supply a stem crossing and a beam at the same time.
    // Determine the tilt away from the stem and account for both wings on
    // both rasters before rejecting either interpretation.
    static boolean bareRuledDownstem(byte[] prepared, byte[] source, int width, int height,
            float x, float y, int left, int right, float bottom, float gap, int stem, int tip) {
        if (source == prepared || prepared == null || source == null || gap < 10 || gap > 28
                || !Float.isFinite(x + y + bottom + gap) || prepared.length != (long) width * height
                || source.length != prepared.length || tip - y < gap * 2.9f || tip - y > gap * 4.65f
                || stem < x - gap || stem > x - .25f * gap || right - left < .8f * gap
                || x < 4 * gap || x >= width - 4 * gap || y < gap || tip >= height - gap
                || tip < bottom - gap * 4.5f || tip > bottom + gap) return false;
        int reach = Math.round(1.75f * gap);
        int top = Math.round(y + .6f * gap), stop = tip + Math.round(.7f * gap);
        if (!repeatedRails(prepared, width, stem - reach, top, stop, gap)
                || !repeatedRails(prepared, width, stem + reach, top, stop, gap)) return false;
        var fit = contrastPhase(prepared, width, height, x, left, right, bottom, gap, 3.6f, 0);
        if (fit == null || fit.score() < .79f || Math.abs(fit.gap() - gap) > gap * .11f) return false;
        int start = Math.round(y + gap * .87f), end = tip + Math.round(gap * .38f);
        int through = 0;
        for (int line = 0; line < 5; line++) {
            float row = fit.bottom() + fit.slope() * (stem - x) - line * fit.gap();
            if (row >= start && row < tip + gap * .1f) through++;
        }
        return through >= 2 && bareWings(prepared, width, x, stem, start, end, fit, 135)
                && bareWings(source, width, x, stem, start, end, fit, 95);
    }

    private static boolean repeatedRails(byte[] ink, int width, int col, int start, int end, float gap) {
        int last = -1, run = 0;
        for (int row = start; row <= end; row++) {
            if ((ink[row * width + col] & 255) < 135) run++;
            else {
                if (run >= 2 && run <= .41f * gap && row - run > start) {
                    if (last >= 0 && Math.abs(row - last - gap) <= gap * .22f) return true;
                    last = row;
                }
                run = 0;
            }
        }
        return false;
    }

    private static boolean bareWings(byte[] ink, int width, float x, int stem, int start,
            int end, ContrastPhase fit, int limit) {
        float gap = fit.gap();
        int near = Math.round(.4f * gap), far = Math.round(1.92f * gap);
        for (int side : new int[] {-1, 1}) {
            int outliers = 0;
            for (int dx = near; dx <= far; dx++) {
                int col = stem + side * dx;
                float floor = fit.bottom() + fit.slope() * (col - x);
                boolean extra = false;
                int run = 0, crossed = 0;
                for (int row = start; row <= end; row++) {
                    if ((ink[row * width + col] & 255) >= limit) { run = 0; continue; }
                    int line = Math.round((floor - row) / gap);
                    if (run == 0) crossed++;
                    if (++run > .55f * gap || line < 0 || line > 4
                            || Math.abs(floor - line * gap - row) > .36f * gap) return false;
                    if (run > .41f * gap || Math.abs(floor - line * gap - row) > .25f * gap) extra = true;
                }
                if (crossed < 2 || extra && ++outliers > .13f * gap) return false;
            }
        }
        return true;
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


    /** When long-range rule samples run out on a curved page, require five
     * visible rules on both sides of the head in both source rasters. */
    static float[] sparseCurvedPitch(byte[] prepared, byte[] raw, int width, int height,
            float x, float y, int left, int right, float floor, float spacing) {
        if (!(spacing >= 9 && spacing <= 26) || !Float.isFinite(x + y + floor)) return null;
        // Seed between the middle and bottom rules. The two searches use opposite
        // tilt directions and must agree if both recover an optical frame.
        float gap = spacing * 1.06f;
        int previous = Math.round((floor - y) * 2 / spacing);
        float[] result = null;
        for (int sign = -1; sign <= 1; sign += 2) {
            var fit = confirmedCurvedPhase(prepared, raw, width, height, x, y, left, right,
                    y + 3 * gap, gap, sign * 5 * CURVED_TILT_STEP);
            if (fit == null || !Float.isFinite(fit.slope())) continue;
            int step = Math.round((fit.bottom() - y) * 2 / fit.gap());
            if (result != null && Math.round((result[0] - y) * 2 / result[1]) != step) return null;
            if (step < 0 || step > 9 || previous == step || Math.abs(fit.slope()) < .05f
                    || Math.abs(fit.gap() - spacing) > spacing * .22f) return null;
            result = new float[]{fit.bottom(), fit.gap()};
        }
        return result != null ? result : flankPitch(prepared, raw, width, height, x, y, floor, spacing);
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
    private static boolean centralRules(byte[] raster, int width, int height, float x,
            float bottom, float gap, float slope) {
        int reach = Math.round(1.5f * gap), flank = Math.round(.24f * gap);
        int start = Math.round(x) - reach, end = Math.round(x) + reach;
        int top = Math.round(bottom - 4 * gap) - 2, last = Math.round(bottom) + 3;
        int border = flank + Math.round((reach + 1) * Math.abs(slope)) + 1;
        if (start < 0 || end > width || top < border || last + border >= height) return false;
        int[] votes = new int[last - top + 1];
        projectContrast(raster, width, x, slope, flank, top, last, start, end, votes);
        int supported = 0;
        for (int line = 0; line < 5; line++) {
            int at = Math.round(bottom - line * gap) - top;
            int count = Math.max(votes[at], Math.max(votes[at - 1], votes[at + 1]));
            if (count >= .5f * (end - start)) supported++;
        }
        return supported >= 3;
    }

    private static ContrastPhase flankPhase(byte[] prepared, byte[] raw, int width, int height,
            float x, float floor, float gap, float slope) {
        int left = Math.round(x - .4f * gap), right = Math.round(x + .4f * gap);
        var a = contrastPhase(raw, width, height, x, left, right, floor, gap, 3.6f, 0);
        float span = 3.6f;
        if (a == null) {
            span = 5.8f;
            a = contrastPhase(raw, width, height, x, left, right, floor, gap, span, slope);
        }
        if (a == null || Math.abs(a.slope() - slope) > .07f) return null;
        var b = contrastPhase(prepared, width, height, x, left, right, floor, gap, span, span > 4 ? slope : 0);
        if (b == null || Math.abs(a.bottom() - b.bottom()) > gap * .12f
                || Math.abs(a.slope() - b.slope()) > .04f || Math.abs(a.gap() - b.gap()) > gap * .06f) return null;
        return a;
    }

    // Dense chords can obscure all five lines together. Interpolate only between
    // agreeing measured flanks and check the surviving rules at the actual head.
    static CurvedPhase inclinedMeasure(byte[] prepared, byte[] raw, int width, int height,
            float floor, float gap, float slope, float left, float right) {
        if (raw == prepared || prepared == null || raw == null || raw.length != (long) width * height
                || prepared.length != raw.length || !Float.isFinite(floor+gap+slope+left+right)
                || gap < 9 || gap > 26 || Math.abs(slope) < .03f || Math.abs(slope) > .16f
                || right - left < 9*gap || right - left > 20*gap) return null;
        left -= 2*gap;
        right += 2*gap;
        float low = floor + slope*(left-width*.5f), high = floor + slope*(right-width*.5f);
        var a = flankPhase(prepared,raw,width,height,left,low,gap,slope);
        if (a == null || Math.abs(a.gap()-gap) > .08f*gap || Math.abs(a.bottom()-low) < .25f*gap) return null;
        var b = flankPhase(prepared,raw,width,height,right,high,gap,slope);
        if (b == null || Math.abs(b.gap()-gap) > .08f*gap || Math.abs(a.gap()-b.gap()) > .04f*gap
                || (a.bottom()-low)*(b.bottom()-high) <= 0) return null;
        float tilt = (b.bottom()-a.bottom()) / (right-left);
        if (Math.abs(tilt-a.slope()) > .025f || Math.abs(tilt-b.slope()) > .025f
                || Math.abs(tilt-slope) < .018f) return null;
        return new CurvedPhase(a.bottom() + (width*.5f-left)*tilt, (a.gap()+b.gap())*.5f, tilt);
    }

    static float[] inclinedHead(CurvedPhase frame, byte[] prepared, byte[] raw, int width, int height,
            float x, float y, float floor, float gap) {
        if (frame == null || !Float.isFinite(x+y+floor+gap)) return null;
        float tilt = frame.slope(), spacing = frame.gap();
        float bottom = frame.bottom() + (x-width*.5f)*tilt;
        float step = (bottom-y)*2/spacing;
        if (Math.abs(bottom-floor) < .4f*gap
                || Math.abs(bottom-floor) > 1.35f*gap || step < -.25f || step > 8.25f
                || Math.abs(step-Math.round(step)) > .27f
                || !centralRules(prepared,width,height,x,bottom,spacing,tilt)
                || !centralRules(raw,width,height,x,bottom,spacing,tilt)) return null;
        return new float[]{bottom,spacing};
    }

    // Verify the registered grid at the obscured column using two fresh
    // flank measurements. Never extend a one-sided estimate across a gap.
    static boolean bracketedFrame(byte[] prepared, byte[] raw, int width, int height,
            float x, float floor, float gap, float slope) {
        if (prepared == null || raw == null || raw == prepared || raw.length != (long) width*height
                || prepared.length != raw.length || !Float.isFinite(x+floor+gap+slope)
                || gap < 9 || gap > 26 || Math.abs(slope) > .24f
                || x < 4*gap || x >= width-4*gap || floor < 5*gap || floor >= height-gap) return false;
        float reach = 3*gap;
        var a = flankPhase(prepared,raw,width,height,x-reach,floor-reach*slope,gap,slope);
        if (a == null || Math.abs(a.gap()-gap) > .07f*gap) return false;
        var b = flankPhase(prepared,raw,width,height,x+reach,floor+reach*slope,gap,slope);
        if (b == null || Math.abs(b.gap()-gap) > .07f*gap
                || Math.abs(a.gap()-b.gap()) > .05f*gap) return false;
        float drift = (b.bottom()-a.bottom())/(2*reach);
        return Math.abs(drift-a.slope()) <= .04f && Math.abs(drift-b.slope()) <= .04f
                && Math.abs(drift-slope) <= .04f
                && Math.abs((a.bottom()+b.bottom())*.5f-floor) <= .18f*gap
                && centralRules(prepared,width,height,x,floor,gap,slope)
                && centralRules(raw,width,height,x,floor,gap,slope);
    }

    static float[] flankPitch(byte[] prepared, byte[] raw, int width, int height, float x, float y, float floor, float spacing) {
        return flankPitch(prepared, raw, width, height, x, y, floor, spacing, 3);
    }

    static float[] stackPitch(byte[] prepared, byte[] raw, int width, int height,
            float x, float y, float floor, float spacing) {
        return flankPitch(prepared, raw, width, height, x, y, floor, spacing, 4);
    }

    private static float[] flankPitch(byte[] prepared, byte[] raw, int width, int height,
            float x, float y, float floor, float spacing, int radius) {
        if (!Float.isFinite(x + y + floor + spacing) || x < 0 || x >= width || y < 0 || y >= height
                || raw == prepared || raw == null || prepared == null || raw.length != (long) width * height
                || prepared.length != raw.length || !(spacing >= 9 && spacing <= 26)
                || y > floor + .25f * spacing || y < floor - 4 * spacing) return null;
        float reach = spacing * radius;
        float gap = spacing * 1.06f;
        float[] result = null;
        for (int direction = -1; direction <= 1; direction += 2) {
            float slope = direction * 5 * CURVED_TILT_STEP;
            float seed = floor - spacing * 3 * direction;
            var a = flankPhase(prepared, raw, width, height, x - reach, seed - reach * slope, gap, slope);
            if (a == null) continue;
            var b = flankPhase(prepared, raw, width, height, x + reach, seed + reach * slope, gap, slope);
            if (b == null || Math.abs(a.gap() - b.gap()) > .08f * gap) continue;
            float drift = (b.bottom() - a.bottom()) / (2 * reach);
            if (Math.abs(a.slope() - drift) > .045f || Math.abs(b.slope() - drift) > .045f) continue;
            float measured = (a.bottom() + b.bottom()) * .5f, local = (a.gap() + b.gap()) * .5f;
            float phase = 2 * (measured - y) / local;
            int step = Math.round(phase);
            if (step < 0 || step > 9 || Math.abs(step - phase) > .24f || Math.abs(measured - floor) < 1.5f * spacing) continue;
            if (!centralRules(raw, width, height, x, measured, local, drift)
                    || !centralRules(prepared, width, height, x, measured, local, drift)) continue;
            if (result != null) return null;
            result = new float[]{measured, local};
        }
        return result;
    }

    // On bent paper the first ledger may obscure the local fit. Require
    // complete staff rules on both sides, then verify ledger ink at the caller.
    static CurvedPhase bracketLedger(byte[] prepared, byte[] raw,
            int width, int height, float centerX, float centerY, float floor, float gap, float slope) {
        if (Math.abs(centerY - floor - gap) > gap * .7f || !Float.isFinite(slope)) return null;
        int x = Math.round(centerX), half = Math.round(gap * .62f);
        var sides = new CurvedPhase[2];
        int[] shifts = new int[2];
        for (int side = 0; side < 2; side++) {
            for (int reach = 1; reach <= 2; reach++) {
                int dx = (2 * side - 1) * Math.round(gap * 1.5f * reach);
                var fit = confirmedCurvedPhase(prepared, raw, width, height,
                        x + dx, centerY + dx * slope, x + dx - half, x + dx + half,
                        floor + dx * slope, gap, slope);
                if (fit == null) continue;
                if (!Float.isFinite(fit.slope()) || Math.abs(fit.gap() - gap) > gap * .10f) return null;
                sides[side] = fit;
                shifts[side] = dx;
                break;
            }
            if (sides[side] == null) return null;
        }
        float tilt = (sides[1].bottom() - sides[0].bottom()) / (shifts[1] - shifts[0]);
        float bottom = sides[0].bottom() - shifts[0] * tilt;
        float spacing = .5f * (sides[0].gap() + sides[1].gap());
        if (Math.abs(tilt - sides[0].slope()) > .04f || Math.abs(tilt - sides[1].slope()) > .04f
                || Math.abs(sides[0].gap() - sides[1].gap()) > .06f * gap
                || Math.abs(bottom - floor) > .6f * gap
                || Math.abs(centerY - bottom - spacing) > .12f * spacing) return null;
        return new CurvedPhase(bottom, spacing, tilt);
    }

    // If the shaft ends outside the nominal staff, a whole-shaft test can
    // include an accidental beside the head. Refit all five rules on both rasters and
    // examine the entire possible branch, including any single crossing.
    static boolean bareRuledTip(byte[] prepared, byte[] raw, int w, int h, float x, float y,
            int left, int right, float floor, float gap, int stem, int tip, int[] strokes) {
        if (prepared == raw || raw == null || prepared == null || prepared.length != (long)w*h
                || prepared.length != raw.length || !Float.isFinite(x+y+floor+gap)
                || gap < 10 || gap > 28 || tip-y < 3*gap || tip-y > 5.75f*gap
                || stem < x - gap || stem > x - .25f*gap || right-left < gap
                || x < 4*gap || x >= w-4*gap || y < gap || tip >= h-gap) return false;
        boolean near = strokes[0] == 1 && strokes[1] == 1;
        int start = tip - Math.round(gap * (strokes[0] == 0 ? 1.52f : 2.28f));
        int end = tip + Math.round(gap*.50f);
        // A strike at the terminal rail itself cannot establish a bare shaft.
        // Resolve a near-tip strike only if the stem continues clearly beyond it.
        if (strokes[0] != 0) {
            if (strokes.length != 6 || strokes[5] != 1 || Math.abs(stem-strokes[3]) > .15f*gap
                    || strokes[2] < y + gap || strokes[2] > tip
                    || near && (tip-strokes[2] < .65f*gap || Math.abs(tip-strokes[4]) > .17f*gap)) return false;
            start = Math.min(start, strokes[2] - Math.round(.35f*gap));
        }
        int radius = Math.round(.62f*gap);
        for (int side : new int[] {-1,1}) {
            int run = 0, bands = 0;
            for (int row = start; row <= end; row++) {
                if ((prepared[row*w+stem+side*radius]&255) >= 135) { run = 0; continue; }
                if (++run > .43f*gap) return false;
                if (run == 2) bands++;
            }
            if (bands == 0) return false;
        }
        float seed = Math.max(tip-gap, Math.min(tip+1.8f*gap, floor));
        var fit = contrastPhase(prepared,w,h,x,left,right,seed,gap,3.6f,0);
        if (fit == null || fit.score() < .66f || Math.abs(fit.gap()-gap) > .09f*gap
                || !clearTip(prepared,w,x,stem,start,end,fit,135,near ? strokes[2] : -1)) return false;
        var original = contrastPhase(raw,w,h,x,left,right,seed,gap,3.6f,0);
        return original != null && original.score() >= .66f
                && Math.abs(original.bottom()-fit.bottom()) <= .11f*gap
                && Math.abs(original.gap()-fit.gap()) <= .05f*gap
                && Math.abs(original.slope()-fit.slope()) <= CURVED_TILT_STEP
                && clearTip(raw,w,x,stem,start,end,original,80,near ? strokes[2] : -1);
    }

    private static boolean clearTip(byte[] a, int w, float x, int stem, int start, int end,
            ContrastPhase fit, int limit, int strike) {
        float g = fit.gap();
        int inner = Math.round(.42f*g), outer = Math.round(1.02f*g);
        int rail = -1;
        if (strike >= 0) {
            float bottom = fit.bottom()+fit.slope()*(stem-x);
            rail = Math.round((bottom-strike)/g);
            if (rail < 1 || rail > 4 || Math.abs(bottom-rail*g-strike) > .18f*g) return false;
            inner = Math.round(.34f*g);
            outer = Math.round(.62f*g);
        }
        for (int side : new int[]{-1,1}) {
            for (int dx = inner; dx <= outer; dx++) {
                int col = stem + side*dx, run = 0, bands = 0, seen = 0;
                float bottom = fit.bottom() + fit.slope()*(col-x);
                for (int row = start; row <= end; row++) {
                    if ((a[row*w + col]&255) >= limit) { run = 0; continue; }
                    int line = Math.round((bottom-row)/g);
                    if (++run > .43f*g || line < 0 || line > 4
                            || Math.abs(bottom-line*g-row) > .28f*g) return false;
                    if (run == 2) { bands++; seen |= 1 << line; }
                }
                if (bands == 0 || strike >= 0 && (bands < 2 || (seen & (1 << rail)) == 0)) return false;
            }
        }
        return true;
    }

    // At a tilted staff, all three crossings of a hollow note's stem can
    // look diagonal. Verify the exact two wings sampled by the stroke search
    // against five independently measured rules on both exposures.
    static boolean ruledTriple(byte[] gray, byte[] raw, int w, int h, float x,
            int left, int right, float gap, int[] shaft, AttachedTremoloInk.Mark mark) {
        if (gray == raw || raw == null || gray == null || gray.length != (long)w*h
                || raw.length != gray.length || !Float.isFinite(gap+x) || gap < 10 || gap > 28
                || shaft == null || shaft[2] != 1 || mark == null || mark.beams() != 3
                || mark.top() < 0 || mark.bottom() >= h || x < 4*gap || x >= w-4*gap) return false;
        int stem = (mark.left()+mark.right())/2;
        if (Math.abs(stem-shaft[0]) > .16f*gap || stem < x-gap || stem > x-.25f*gap
                || mark.bottom()-mark.top() < 2.4f*gap || mark.bottom()-mark.top() > 3.4f*gap)
            return false;
        float seed = mark.bottom()+.5f*gap;
        var fit = contrastPhase(gray,w,h,x,left,right,seed,gap,3.6f,0);
        if (fit == null || fit.score() < .72f || Math.abs(fit.gap()-gap) > .09f*gap
                || !ruledWings(gray,w,x,stem,mark,fit,135)) return false;
        var other = contrastPhase(raw,w,h,x,left,right,seed,gap,3.6f,0);
        return other != null && other.score() >= .72f
                && Math.abs(other.bottom()-fit.bottom()) <= .11f*gap
                && Math.abs(other.gap()-fit.gap()) <= .05f*gap
                && Math.abs(other.slope()-fit.slope()) <= CURVED_TILT_STEP
                && ruledWings(raw,w,x,stem,mark,other,80);
    }

    private static boolean ruledWings(byte[] pixels, int w, float x, int stem,
            AttachedTremoloInk.Mark mark, ContrastPhase fit, int threshold) {
        float g = fit.gap();
        int inner = Math.round(.33f*g), outer = Math.round(.64f*g);
        int common = -1;
        for (int side : new int[] {-1,1}) {
            for (int dx = inner; dx <= outer; dx++) {
                int col = stem+side*dx, run = 0, mask = 0;
                float bottom = fit.bottom()+fit.slope()*(col-x);
                for (int row = mark.top(); row <= mark.bottom(); row++) {
                    if ((pixels[row*w+col]&255) >= threshold) { run=0; continue; }
                    int rail = Math.round((bottom-row)/g);
                    if (++run > .43f*g || rail < 0 || rail > 4
                            || Math.abs(bottom-rail*g-row) > .28f*g) return false;
                    if (run >= 2) mask |= 1 << rail;
                }
                common &= mask;
            }
        }
        return common == 7 || common == 14 || common == 28;
    }

    static CurvedPhase shaftPhase(byte[] gray, byte[] raw, int w, int h, float x, float y,
            int left, int right, float bottom, float gap, int tip) {
        if (gray == null || raw == null || gray == raw || gray.length != (long)w*h
                || raw.length != gray.length || gap < 10 || gap > 28
                || !Float.isFinite(x+y+bottom+gap)) return null;
        float seed = Math.max(tip-gap,Math.min(tip+1.8f*gap,bottom));
        var fit = contrastPhase(gray,w,h,x,left,right,seed,gap,3.6f,0);
        if (fit == null || fit.score() < .82f || Math.abs(fit.slope()) < 2*CURVED_TILT_STEP
                || Math.abs(fit.gap()-gap) > .10f*gap) return null;
        float step = 2*(fit.bottom()-y)/fit.gap();
        int slot = Math.round(step);
        if (slot < 4 || slot > 12 || Math.abs(step-slot) > .36f
                || 2*(bottom-y)/gap-slot < 2.4f || tip > fit.bottom()+.6f*gap
                || tip < fit.bottom()-3.8f*gap) return null;
        var original = contrastPhase(raw,w,h,x,left,right,seed,gap,3.6f,0);
        if (original == null || original.score() < .82f
                || Math.abs(original.gap()-fit.gap()) > .05f*gap
                || Math.abs(original.bottom()-fit.bottom()) > .12f*gap
                || Math.abs(original.slope()-fit.slope()) > CURVED_TILT_STEP
                || Math.abs(2*(original.bottom()-y)/original.gap()-slot) > .36f) return null;
        return new CurvedPhase(fit.bottom(),fit.gap(),fit.slope());
    }

    /** Across a bowed measure, beams can obscure different rules at each head.
     * Fit the complete ruling first, then follow its curvature in thirds. */
    static final class Bend {
        private record Axis(float middle, float gap, float slope) {}
        private final Axis seed;
        private final float[] centers = new float[3], gaps = new float[3];
        private final float center, span;
        private Bend original;

        private Bend(Axis seed, int left, int right) {
            this.seed = seed;
            center = (left + right) * .5f;
            span = right - left;
        }

        static Bend confirmed(byte[] prepared, byte[] source, int w, int h,
                MeasureRegion bar, float spacing, float trackSlope) {
            int left = Math.round(bar.left() * w), right = Math.round(bar.right() * w);
            float mid = (Math.round(bar.top() * h) + Math.round(bar.bottom() * h)) * .5f;
            int length = right - left;
            if (spacing < 9 || spacing > 24 || length < 14 * spacing || length > 26 * spacing
                    || left < 0 || right > w || mid < 6.5f * spacing || h - mid < 6.5f * spacing
                    || source == null || source == prepared || prepared == null
                    || prepared.length < w * h || source.length < w * h) return null;
            Bend a = fit(prepared, w, left, right, mid, spacing, trackSlope);
            if (a == null) return null;
            Bend b = fit(source, w, left, right, mid, spacing, trackSlope);
            if (b == null || Math.abs(a.seed.slope - b.seed.slope) > .025f) return null;
            for (int i = 0; i <= 4; i++) {
                float x = left + length * i * .25f;
                var p = a.at(x);
                var q = b.at(x);
                if (Math.abs(p.bottom - q.bottom) > .16f * spacing
                        || Math.abs(p.bottom - q.bottom - 4 * (p.gap - q.gap)) > .16f * spacing) return null;
            }
            a.original = b;
            return a;
        }

        CurvedPhase pitch(float x, float y) {
            if (Math.abs(x - center) > .5f * span) return null;
            var a = at(x);
            var b = original.at(x);
            float step = (a.bottom - y) * 2 / a.gap;
            int rounded = Math.round(step);
            if (rounded < -1 || rounded > 9 || Math.abs(step - rounded) > .33f
                    || Math.abs((b.bottom - y) * 2 / b.gap - rounded) > .33f) return null;
            return a;
        }

        private CurvedPhase at(float x) {
            float t = 3 * (x - center) / span;
            float gap = seed.gap + interpolate(gaps, t);
            float middle = seed.middle + seed.slope * (x - center) + interpolate(centers, t);
            return new CurvedPhase(middle + 2 * gap, gap, seed.slope);
        }

        private static float interpolate(float[] y, float t) {
            return y[1] + .5f * t * (y[2] - y[0] + t * (y[2] + y[0] - 2 * y[1]));
        }

        private static boolean ridge(byte[] ink, int index, int flank) {
            int threshold = (ink[index] & 255) + 30;
            return threshold < (ink[index - flank] & 255) && threshold < (ink[index + flank] & 255);
        }

        private static Bend fit(byte[] ink, int w, int left, int right, float mid,
                float spacing, float trackSlope) {
            int radius = (int)Math.ceil(3.4f * spacing), search = (int)(.87f * spacing);
            int[] counts = new int[2 * radius + 1];
            int flank = Math.round(.29f * spacing) * w;
            float center = .5f * (left + right);
            Axis best = null;
            float score = 0;
            for (int tilt = -8; tilt <= 8; tilt++) {
                float slope = tilt * .02f;
                java.util.Arrays.fill(counts, 0);
                int columns = 0;
                for (int x = left + 3; x < right - 2; x += 3) {
                    int y = Math.round(mid + (x - center) * slope) - radius;
                    for (int i = 0, p = y * w + x; i < counts.length; i++, p += w) {
                        if (ridge(ink, p, flank)) counts[i]++;
                    }
                    columns++;
                }
                for (float gap = .9f * spacing; gap < 1.17f * spacing; gap += .4f) {
                    for (int shift = -search; shift <= search; shift++) {
                        int sum = 0, weakest = columns;
                        for (int k = -2; k <= 2; k++) {
                            int hits = counts[radius + shift + Math.round(k * gap)];
                            sum += hits;
                            weakest = Math.min(weakest, hits);
                        }
                        float support = (.11f * sum + .45f * weakest) / columns;
                        if (support > score && weakest >= .2f * columns) {
                            score = support;
                            best = new Axis(mid + shift, gap, slope);
                        }
                    }
                }
            }
            if (best == null || score < .34f || Math.abs(best.slope) * (right - left) < spacing
                    || Math.abs(best.slope - trackSlope) < .05f) return null;
            var bend = new Bend(best, left, right);
            for (int i = 0; i < 3; i++) {
                if (!bend.refine(ink, w, left + i * (right - left) / 3,
                        left + (i + 1) * (right - left) / 3, i)) return null;
            }
            return bend;
        }

        private boolean refine(byte[] ink, int w, int start, int end, int part) {
            int flank = Math.round(.29f * seed.gap) * w, limit = Math.round(.34f * seed.gap);
            int rules = 0, sumK = 0, squares = 0;
            float sum = 0, weighted = 0;
            for (int k = -2; k <= 2; k++) {
                int columns = 0;
                float total = 0;
                for (int x = start + 1; x < end; x += 2) {
                    float target = seed.middle + k * seed.gap + seed.slope * (x - center);
                    int y = Math.round(target);
                    int hits = 0, rows = 0;
                    for (int row = y - limit; row <= y + limit; row++) {
                        if (ridge(ink, row * w + x, flank)) {
                            hits++;
                            rows += row;
                        }
                    }
                    if (hits > 0) {
                        total += (float) rows / hits - target;
                        columns++;
                    }
                }
                if (columns < .08f * (end - start)) continue;
                rules++;
                sumK += k;
                squares += k * k;
                sum += total / columns;
                weighted += k * total / columns;
            }
            if (rules < (part == 1 ? 5 : 4)) return false;
            gaps[part] = (rules * weighted - sumK * sum) / (rules * squares - sumK * sumK);
            centers[part] = (sum - sumK * gaps[part]) / rules;
            return Math.abs(gaps[part]) <= .12f * seed.gap;
        }
    }

    // Follow a continuous five-line bundle away from a known page-center frame.
    // The edge of a bowed page can leave the entire extrapolated staff behind.
    static final class Curl {
        private final int start, stride;
        private final float[] floors, gaps;
        private int size;

        Curl(byte[] a, byte[] b, int w, int h, float floor, float gap, float slope) {
            this(a, b, w, h, floor, gap, slope, .29f);
        }

        Curl(byte[] a, byte[] b, int w, int h, float floor, float gap, float slope, float contrastReach) {
            start = w/2;
            stride = Math.max(1, Math.round(.9f*gap));
            if (a == b || a == null || b == null || a.length != (long)w*h || a.length != b.length
                    || w < 16*gap || h < 10*gap || !(gap >= 9 && gap <= 32) || !Float.isFinite(floor) || !(Math.abs(slope) < .22f)) {
                floors = gaps = new float[0];
                return;
            }
            floors = new float[(w-start)/stride+1];
            gaps = new float[floors.length];
            float center = floor-2*gap, distance = gap, tilt = slope;
            int flank = Math.round(contrastReach*gap), radius = Math.round(.43f*gap), lastFull = -1;
            float[] rows = new float[5];
            for (int i=0, x=start; x+stride<w; i++, x+=stride) {
                float prediction = center + tilt*(i==0 ? 0 : stride);
                if (prediction < 4*gap || prediction > h-4*gap) break;
                float sum=0, sumR=0, sumRR=0, sumRY=0;
                int count=0;
                for (int k=-2; k<=2; k++) {
                    float target = prediction+k*distance;
                    int hits=0;
                    float weighted=0;
                    for (int dx=-stride; dx<=stride; dx++) {
                        int y=Math.round(target+dx*tilt);
                        for (int dy=-radius; dy<=radius; dy++) {
                            int at=(y+dy)*w+x+dx;
                            if (thin(a,at,flank*w) && thin(b,at,flank*w)) {
                                hits++;
                                weighted += y+dy-dx*tilt;
                            }
                        }
                    }
                    rows[k+2] = hits >= stride ? weighted/hits : Float.NaN;
                    if (hits < stride) continue;
                    sum+=rows[k+2]; sumR+=k; sumRR+=k*k; sumRY+=k*rows[k+2];
                    count++;
                }
                if (count == 5) {
                    float worst=.13f*gap;
                    int drop=3;
                    for (int k=-2;k<=2;k++) {
                        float residual=Math.abs(rows[k+2]-sum/5-k*sumRY/10);
                        if (residual>worst) { worst=residual; drop=k; }
                    }
                    if (drop!=3) {
                        sum-=rows[drop+2]; sumR-=drop; sumRR-=drop*drop; sumRY-=drop*rows[drop+2];
                        rows[drop+2]=Float.NaN;
                        count--;
                    }
                }
                if (count < 4 || count < 5 && (i==0 || i-lastFull>7)) break;
                float spacing = (count*sumRY-sumR*sum)/(count*sumRR-sumR*sumR);
                float observed = (sum-sumR*spacing)/count;
                if (Math.abs(spacing-gap)>.22f*gap || Math.abs(observed-prediction)>.32f*gap) break;
                for (int k=-2;k<=2;k++) if (Math.abs(rows[k+2]-observed-k*spacing)>.16f*gap) return;
                if (count==5) lastFull=i;
                if (i>0) tilt=.5f*(tilt+(observed-center)/stride);
                if (Math.abs(tilt)>.44f) break;
                center=observed;
                distance=i==0 ? spacing : .6f*distance+.4f*spacing;
                floors[i]=center+2*distance;
                gaps[i]=distance;
                size=lastFull+1;
            }
        }

        private static boolean thin(byte[] gray,int at,int span) {
            int threshold=(gray[at]&255)+14;
            return (gray[at-span]&255)>=threshold && (gray[at+span]&255)>=threshold;
        }

        float[] at(float x, float y, float oldFloor, float oldGap) {
            return at(x, y, oldFloor, oldGap, true);
        }

        // Require a long span of paired rule observations and a sustained bend
        // before changing which staff receives a component. Never extrapolate.
        float[] displaced(float x, float floor, float gap, float slope) {
            if (size < 18 || x < start + 10*stride || x >= start + (size-2)*stride) return null;
            float expected = floor + slope*(x-start);
            var here = shifted(x, expected, gap);
            if (here == null || Math.abs(here[0]-expected) < 1.45f*gap) return null;
            float left = x - 4*stride, before = expected - 4*stride*slope;
            var previous = shifted(left, before, gap);
            return previous != null && (here[0]-expected)*(previous[0]-before) > 0 ? here : null;
        }

        record LowerPitch(float bottom, float gap, int step) {}

        // Follow both sides of a pronounced bend. A mask on a slant can
        // straddle the rounding midpoint between a ledger and its space.
        LowerPitch lowerPitch(byte[] a, byte[] b, int w, int h, float x, float y, float oldFloor, float oldGap) {
            int i = Math.round((x - start) / stride);
            if (i < 10 || i + 4 >= size || !Float.isFinite(x+y+oldFloor+oldGap)) return null;
            float gap = gaps[i], slope = (floors[i+4] - floors[i-4]) / (8*stride);
            float floor = floors[i] + (x - start - i*stride) * slope;
            if (floor - oldFloor < 1.4f*oldGap || slope < .05f || slope > .42f
                    || Math.abs(gaps[i+4] - gaps[i-4]) > .16f*gap) return null;
            float slot = 2*(floor-y)/gap;
            if (slot < 6.65f || slot > 16) return null;
            if (slot <= 9.3f)
                return Math.abs(slot - Math.round(slot)) <= .25f ? new LowerPitch(floor, gap, Math.round(slot)) : null;
            int step = 0;
            for (int trial = 10; trial <= 16; trial++) {
                if (Math.abs(slot-trial) > .88f) continue;
                boolean proved = true;
                for (int line = 10; line <= trial; line += 2) {
                    float axis = y + (trial-line)*.5f*gap;
                    if (!ledgerBand(a, w, h, x, axis, slope, gap) || !ledgerBand(b, w, h, x, axis, slope, gap)) {
                        proved = false;
                        break;
                    }
                }
                if (!proved) continue;
                if (step != 0) return null;
                step = trial;
            }
            return step == 0 ? null : new LowerPitch(floor, gap, step);
        }

        int upperLedgerStep(byte[] a, byte[] b, int w, int h, float x, float y, float[] fit) {
            int i = Math.round((x - start)/stride);
            if (i < 10 || i + 2 >= size) return 0;
            float gap = fit[1], slope = (floors[i+2] - floors[i-2]) / (4*stride);
            float slot = 2*(fit[0]-y)/gap;
            if (!(slot >= 11.6f && slot <= 16 && slope >= .05f && slope <= .42f)
                    || Math.abs(gaps[i+2]-gaps[i-2]) > .16f*gap) return 0;
            int proved = 0;
            for (int step = 12; step <= 16; step++) {
                if (Math.abs(slot-step) > .88f) continue;
                boolean complete = true;
                for (int line = 10; line <= step; line += 2) {
                    float axis = y + .5f*gap*(step-line);
                    float length = step == line ? 1.55f : 1.25f;
                    float tolerance = step-line <= 1 ? .18f : .30f;
                    if (!ledgerBand(a,w,h,x,axis,slope,gap,length,tolerance,.42f)
                            || !ledgerBand(b,w,h,x,axis,slope,gap,length,tolerance,.42f)) {
                        complete = false;
                        break;
                    }
                }
                if (!complete) continue;
                if (proved != 0) return 0;
                proved = step;
            }
            return proved;
        }


        private static boolean ledgerBand(byte[] ink, int w, int h, float x, float y, float slope, float gap) {
            return ledgerBand(ink, w, h, x, y, slope, gap, 1.94f, .22f, .58f);
        }

        private static boolean ledgerBand(byte[] ink, int w, int h, float x, float y, float slope,
                float gap, float minimum, float tolerance, float wing) {
            int c = Math.round(x), row = Math.round(y), span = Math.round(2*gap);
            if (c < span || c + span >= w || row < span || row + span >= h) return false;
            int lo = 255, hi = 0;
            for (int dy = -Math.round(gap); dy <= gap; dy += 2)
                for (int dx = -span; dx <= span; dx += 2) {
                    int tone = ink[(row+dy)*w + c+dx] & 255;
                    lo = Math.min(lo,tone);
                    hi = Math.max(hi,tone);
                }
            if (hi - lo < 42) return false;
            int limit = (lo+hi)/2, range = Math.round(tolerance*gap);
            for (int dy = -range; dy <= range; dy++) {
                int at = (row+dy)*w+c;
                if ((ink[at]&255) >= limit) continue;
                int left = 0, right = 0;
                while (left > -span && (ink[at + left-1 + w*Math.round((left-1)*slope)]&255) < limit) left--;
                while (right < span && (ink[at + right+1 + w*Math.round((right+1)*slope)]&255) < limit) right++;
                int length = right-left+1;
                if (left > -span && right < span && -left >= wing*gap && right >= wing*gap
                        && length >= minimum*gap && length <= 2.85f*gap) return true;
            }
            return false;
        }

        // A separately proved open ledger head carries its own line/space evidence.
        float[] shifted(float x, float oldFloor, float oldGap) {
            return at(x, 0, oldFloor, oldGap, false);
        }

        // At the start of a refit, the local bend can still be shallow.
        // Require a continuous two-raster walk into the measured span and
        // agreement with the independent track at the head and in the bend.
        float[] approach(SelectedMeasureOrigins.RegisteredPitch pitch, float edge,
                float x, float y, float oldFloor, float oldGap) {
            int i = (int) ((x - start) / stride);
            if (i < 5 || i >= size - 1) return null;
            float floor = floors[i] + ((x - start) / stride - i) * (floors[i+1] - floors[i]);
            float gap = gaps[i] + ((x - start) / stride - i) * (gaps[i+1] - gaps[i]);
            float step = 2 * (floor - y) / gap;
            if (Math.abs(floor - oldFloor) < .72f * oldGap || step < 0 || step > 8
                    || Math.abs(step - Math.round(step)) > .3f) return null;
            for (var span : pitch.spans()) {
                if (Math.abs(x - span.left()) > 4 * gap) continue;
                float anchor = Math.max(x, span.left() + 3 * gap);
                if (anchor > edge || anchor > span.right()) continue;
                var there = shifted(anchor, oldFloor, oldGap);
                if (there == null || (there[0] - oldFloor) * (floor - oldFloor) <= 0
                        || !agrees(pitch.track().at(anchor), there[0], there[1])
                        || !agrees(pitch.track().at(x), floor, gap)) continue;
                return new float[]{floor, gap};
            }
            return null;
        }

        private static boolean agrees(float[] track, float floor, float gap) {
            return Math.abs(track[0] - floor) <= .16f * gap && Math.abs(track[1] - gap) <= .08f * gap;
        }

        private float[] at(float x, float y, float oldFloor, float oldGap, boolean requireStep) {
            float pos = (x-start)/stride;
            int i=(int)pos;
            if (!Float.isFinite(x+y+oldFloor+oldGap) || !(oldGap>0) || i<5 || i>=size-1) return null;
            float floor = floors[i]+(pos-i)*(floors[i+1]-floors[i]);
            float gap = gaps[i]+(pos-i)*(gaps[i+1]-gaps[i]);
            float shift = floor-oldFloor;
            if (Math.abs(shift)<.72f*oldGap
                    || Math.signum(shift)*(floors[i+1]-floors[i-4])<.30f*gap) return null;
            if (requireStep) {
                float step = 2*(floor-y)/gap;
                if (step < -2.3f || step > 13.3f || Math.abs(step-Math.round(step))>.36f) return null;
            }
            return new float[]{floor,gap};
        }
    }




    // A steep local slope can defeat a long projection. Measure the four
    // lower staff rules on either side of the shaft before examining a
    // suspected beam or tremolo at a rule crossing.
    static boolean crossingOnly(byte[] ink, byte[] raw, int w, int h, float x, float y,
            float gap, int step, int stem, int tip, int[] strokes) {
        if (ink == null || raw == null || ink == raw || ink.length != (long) w * h || ink.length != raw.length
                || !(gap >= 11 && gap <= 26) || !Float.isFinite(x + y)
                || step < 9 || step > 11 || stem < x - 1.1f * gap || stem > x - .35f * gap
                || stem < 2 * gap || stem + 2 * gap >= w || y < gap || y + 7 * gap >= h
                || tip - y < 3 * gap || tip - y > 4.25f * gap) return false;
        int side = Math.round(1.25f * gap);
        float target = y + (.5f * step - 3) * gap;
        float[] a = crossingRows(ink, w, stem - side, target, gap);
        if (a == null) return false;
        float[] b = crossingRows(ink, w, stem + side, target, gap);
        if (b == null) return false;
        float lean = b[0] - a[0];
        if (Math.abs(lean) > .85f * gap) return false;
        boolean endsOnRule = false, ownsStroke = strokes[0] == 0;
        for (int k = 0; k < 4; k++) {
            if (Math.abs(b[k] - a[k] - lean) > .20f * gap) return false;
            float row = (a[k] + b[k]) * .5f;
            if (Math.abs(row - tip) <= .3f * gap) endsOnRule = true;
            if (strokes[0] == 1 && strokes.length == 6 && strokes[5] == 1
                    && Math.abs(strokes[3] - stem) < .2f * gap && tip - strokes[2] > .7f * gap
                    && Math.abs(strokes[2] - row) <= .20f * gap) ownsStroke = true;
        }
        if (!endsOnRule || !ownsStroke) return false;
        int start = Math.round(y + .95f * gap);
        for (int dx = -side; dx <= side; dx++) {
            if (Math.abs(dx) < .38f * gap) continue;
            float t = .5f + .5f * dx / side;
            int run = 0;
            for (int row = start; row <= tip + .6f * gap; row++) {
                int p = row * w + stem + dx;
                if ((ink[p] & 255) >= 130 && (raw[p] & 255) >= 93) { run = 0; continue; }
                float first = a[0] + t * lean;
                int k = Math.round((row - first) / ((a[3] + t * (b[3] - a[3]) - first) / 3));
                float center = k < 0 ? first - gap : a[Math.min(3, k)] + t * (b[Math.min(3, k)] - a[Math.min(3, k)]);
                // An isolated blot behind the stem is not a down-flag.
                if (dx < 0 && dx > -.92f * gap && row < tip - .40f * gap
                        && row > tip - 1.38f * gap && Math.abs(row - center) < .58f * gap) continue;
                if (++run > .39f * gap || Math.abs(row - center) > .32f * gap) return false;
            }
        }
        return true;
    }

    private static float[] crossingRows(byte[] ink, int w, int col, float target, float gap) {
        int n = 0, run = 0;
        float[] rows = new float[4];
        for (int row = Math.round(target - .86f * gap); row <= target + 3.95f * gap; row++) {
            if ((ink[row * w + col] & 255) < 145) { run++; continue; }
            if (run == 0) continue;
            float middle = row - (run + 1) * .5f;
            if (run <= .43f * gap && (n == 0 ? Math.abs(middle - target) <= .65f * gap
                    : Math.abs(middle - rows[n - 1] - gap) <= .16f * gap)) {
                rows[n++] = middle;
                if (n == 4) return rows;
            }
            run = 0;
        }
        return null;
    }


    // On a second ledger the two nearest staff rules can look like
    // multiple beams. Require a bounded short ledger and several
    // uninterrupted, thin rule crossings on either side of the shaft.
    static boolean bareSecondLedger(byte[] ink, int w, int h, float x, float y, float gap,
            int stem, int tip, int[] stroke) {
        if (ink == null || ink.length != (long)w*h || !Float.isFinite(x+y+gap)
                || gap < 10 || gap > 25 || x < 3*gap || x + 3*gap >= w || y < gap || y + 6*gap >= h
                || tip-y < 3.4f*gap || tip-y > 4.5f*gap || stem < x-gap || stem > x-.35f*gap)
            return false;
        int cx = Math.round(x), radius = Math.round(gap*.78f), outer = Math.round(gap*1.43f);
        int start = Math.round(y + .84f*gap), end = Math.round(y + 1.38f*gap);
        int proof = 0;
        for (int row = start; row <= end; row++) {
            int p = row*w+cx;
            if ((ink[p-outer]&255) < 137 || (ink[p+outer]&255) < 137) continue;
            int dark = 0;
            for (int i = -radius; i <= radius; i++) if ((ink[p+i]&255) < 140) dark++;
            if (dark >= 1.53f*radius) proof++;
        }
        if (proof < 2) return false;
        if (stroke[0] != 0 && (stroke[0] != 1 || stroke.length != 6 || stroke[5] != 1
                || Math.abs(stroke[3]-stem) > .2f*gap || tip-stroke[2] < .56f*gap
                || Math.abs(stroke[2]-y-3.17f*gap) > .34f*gap)) return false;
        for (int side = -1; side <= 1; side += 2) {
            int good = 0;
            for (int dx = Math.round(.50f*gap); dx <= 1.32f*gap; dx++) {
                int col = stem + side*dx;
                int from = Math.round(y+1.48f*gap), until = Math.round(y+4.75f*gap);
                int lo = 255, hi = 0;
                for (int i = from; i <= until; i++) {
                    int v = ink[i*w+col]&255;
                    lo = Math.min(lo, v);
                    hi = Math.max(hi, v);
                }
                if (hi-lo < 54) continue;
                int threshold = lo + (hi-lo)/3, count = 0, run = 0;
                float last = 0;
                for (int i = from; i <= until; i++) {
                    if ((ink[i*w+col]&255) < threshold) { run++; continue; }
                    if (run == 0) continue;
                    float mid = i - (run+1)*.5f;
                    if (run > .39f*gap || (count == 0 ? Math.abs(mid-y-2.17f*gap) > .46f*gap
                            : Math.abs(mid-last-gap) > .21f*gap)) { count = 0; break; }
                    last = mid;
                    count++;
                    run = 0;
                }
                if (count >= 2 && count <= 3) good++;
            }
            if (good < .4f*gap) return false;
        }
        return true;
    }



    // Ahead of the first tracked column, extrapolation can miss a curved
    // staff by several spaces. Fit all five rails on each plane independently.
    static float[] insetPhase(byte[] gray, byte[] raw, int w, int h, float x, float y, int left, int right,
            float floor, float gap) {
        if (!(gap >= 10 && gap <= 24) || gray == null || raw == null || gray == raw
                || gray.length != (long) w * h || raw.length != gray.length
                || y < gap || y + 3 * gap >= h) return null;
        float seed = gap * 1.15f;
        var a = contrastPhase(raw, w, h, x, left, right, floor + gap, seed, 3.6f, 0);
        if (a == null || a.score() < .67f || a.slope() > -.1f || a.gap() < 1.09f * gap
                || a.bottom() - floor < gap || a.bottom() - floor > 3 * gap) return null;
        var b = contrastPhase(gray, w, h, x, left, right, floor + gap, seed, 3.6f, 0);
        if (b == null || b.score() < .67f || Math.abs(a.bottom() - b.bottom()) > .12f * gap
                || Math.abs(a.gap() - b.gap()) > .05f * gap || Math.abs(a.slope() - b.slope()) > .04f)
            return null;
        float g = (a.gap() + b.gap()) * .5f, bottom = (a.bottom() + b.bottom()) * .5f;
        float depth = (bottom - y) * 2 / g;
        if (Math.abs(depth - 9) < .26f) return new float[]{bottom, g};
        if (depth < 10.7f || depth > 12.7f) return null;
        // A space above the first ledger and a head on the second can
        // straddle the rounding boundary. Count sloping short rules directly.
        float slope = (a.slope() + b.slope()) * .5f;
        boolean through = insetLedger(gray, raw, w, x, y, g, slope);
        int step = through ? 12 : 11;
        if (Math.abs(depth - step) > .67f
                || !insetLedger(gray, raw, w, x, y + (through ? g : g * .5f), g, slope)) return null;
        return new float[]{y + step * g * .5f, g};
    }

    private static boolean insetLedger(byte[] gray, byte[] raw, int width, float x, float y, float gap, float slope) {
        int limit = Math.round(gap * 1.4f);
        for (int dy = -Math.round(gap * .21f); dy <= gap * .21f; dy++) {
            int run = 0, best = 0;
            for (int dx = -limit; dx <= limit; dx++) {
                int i = Math.round(y + dy + slope * dx) * width + Math.round(x) + dx;
                if ((gray[i] & 255) < 150 && (raw[i] & 255) < 160) best = Math.max(best, ++run);
                else run = 0;
            }
            if (best >= gap * 1.46f && best < gap * 2.5f) return true;
        }
        return false;
    }

    // The lower attack under a compact upper note can attract the stem
    // detector. Follow the short upstem itself to a clear cap on both planes.
    static boolean bareCompactUpstem(byte[] gray, byte[] raw, int w, int h, int x, int y, float g) {
        if (gray == raw || gray == null || raw == null || gray.length != (long)w*h || raw.length != gray.length
                || !(g >= 10 && g <= 29 && x >= 2*g && x < w-2*g && y >= 3*g && y < h)) return false;
        int first = Math.round(.66f*g), left = Math.round(.95f*g), right = Math.round(1.5f*g);
        int blank = 0;
        for (int d = first; d <= 2.8f*g; d++) {
            int row = (y-d)*w+x;
            int lo = w, hi = -w;
            boolean shared = false;
            for (int dx = -left; dx <= right; dx++) {
                if ((gray[row+dx]&255) >= 142 && (raw[row+dx]&255) >= 120) continue;
                if ((gray[row+dx]&255) < 142 && (raw[row+dx]&255) < 120) shared = true;
                lo = Math.min(lo,dx);
                hi = dx;
            }
            if (hi < lo) {
                if (d < 1.62f*g) return false;
                if (++blank >= 2) return true;
            } else if (!shared || blank != 0 || lo < -.08f*g || hi > .74f*g || hi-lo > .33f*g) return false;
        }
        return false;
    }

    // On a tilted staff several long rules intersect the downstem and
    // resemble beams. Require a continuous shaft, a clear tip and clear
    // paper between every pair of rules on both sides of the shaft.
    static boolean bareSlopingDownstem(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            int x, int y, float gap) {
        return bareSlopingDownstem(labels, gray, raw, w, h, x, y, gap, Float.NaN);
    }

    static boolean bareSlopingDownstem(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            int x, int y, float gap, float unprojectedBottom) {
        if (!(gap >= 10 && gap <= 23) || labels == null || gray == null || raw == null || raw == gray
                || gray.length != (long) w * h || labels.length != gray.length || raw.length != gray.length
                || x < 5 * gap || x + 5 * gap >= w || y < gap || y + 7 * gap >= h) return false;
        int flank = Math.round(gap * .27f), shaft = -1, best = 0, tip = 0;
        for (int col = x - Math.round(.95f * gap); col <= x - .32f * gap; col++) {
            int hits = 0, end = 0;
            for (int row = y + Math.round(.7f * gap); row <= y + 4.7f * gap; row++) {
                int i = row * w + col;
                if (labels[i] == OmrMeasurePostProcessor.STEM_OR_REST
                        && (gray[i] & 255) + 12 < Math.min(gray[i-flank] & 255, gray[i+flank] & 255)
                        && (raw[i] & 255) + 12 < Math.min(raw[i-flank] & 255, raw[i+flank] & 255)) {
                    hits++;
                    end = row;
                }
            }
            if (hits > best) {
                best = hits;
                tip = end;
                shaft = col;
            }
        }
        if (best < gap * 1.85f) return false;
        int side = Math.round(.75f * gap);
        if (bareTip(gray, raw, w, h, x, y, gap, shaft, tip, side, y+4.25f*(gap*1.1f), false)) return true;
        // A curved system can reverse its slope near an edge. Center the
        // second search on the unprojected staff and remeasure all five rules.
        float span = (unprojectedBottom-y)/gap;
        return span >= 3.6f && span <= 6.1f
                && bareTip(gray, raw, w, h, x, y, gap, shaft, tip, side, unprojectedBottom, true);
    }

    private static boolean bareTip(byte[] gray, byte[] raw, int w, int h, int x, int y, float gap,
            int shaft, int tip, int side, float floor, boolean reversed) {
        float seed = reversed ? gap : gap * 1.1f;
        var a = contrastPhase(raw, w, h, x, x - side, x + side, floor, seed, 3.6f, 0);
        if (a == null || a.score() < .57f || (reversed ? a.slope() < .1f : a.slope() > -.1f)) return false;
        var b = contrastPhase(gray, w, h, x, x - side, x + side, floor, seed, 3.6f, 0);
        if (b == null || b.score() < .57f || Math.abs(a.bottom() - b.bottom()) > .12f * gap
                || Math.abs(a.gap() - b.gap()) > .05f * gap || Math.abs(a.slope() - b.slope()) > .04f)
            return false;
        float g = (a.gap() + b.gap()) * .5f, bottom = (a.bottom() + b.bottom()) * .5f;
        float slope = (a.slope() + b.slope()) * .5f;
        float depth = (bottom - y) / g;
        if (depth < 3.82f || depth > (reversed ? 6.1f : 4.68f) || tip - y < 3 * g || tip - y > 4 * g) return false;
        int returnInk = 0;
        for (int dx = -Math.round(1.15f * g); dx <= 1.15f * g; dx++) {
            int col = shaft + dx;
            float rail = bottom + slope * (col - x);
            int dark = 0;
            boolean core = Math.abs(dx) < .25f * g;
            for (int row = core ? tip + Math.round(.36f * g) : y + Math.round(1.65f * g);
                    row <= tip + .85f * g; row++) {
                float line = (rail - row) / g;
                int i = row * w + col;
                float distance = Math.abs(line - Math.round(line));
                if (!core && dx > 0 && row <= tip && row >= tip - g && distance > .15f
                        && (gray[i] & 255) < 130 && (raw[i] & 255) < 130 && ++returnInk > .18f * g)
                    return false;
                if (line > -.22f && distance < .21f) continue;
                if ((gray[i] & 255) < 170 && (raw[i] & 255) < 170 && ++dark > .16f * g) return false;
            }
        }
        return true;
    }

    // A small head near the opposite end can own its own rhythm. Leave
    // beam and grace arbitration together until the stem owner is known.
    static boolean competingStemTip(float dx, float dy, int area, float gap) {
        return dx <= gap && dy >= 2.5f * gap && dy <= 5.4f * gap && area < .65f * gap * gap;
    }

    // A mislabeled staff can supply both a horizontal symbol run and the
    // thick-ink fallback for that same run. Require a physical downstem and
    // account for every dark band on both sides before rejecting a flag.
    static boolean ruleOnlyDownstem(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            float x, float y, float floor, float gap, int[] stem, boolean closeChord) {
        if (stem == null || stem[2] != 1 || gray == raw || gray == null || labels == null || raw == null
                || gray.length != (long)w*h || raw.length != gray.length || labels.length != gray.length
                || !(gap >= 10 && gap <= 25 && x-stem[0] > .28f*gap && x-stem[0] < .98f*gap
                        && stem[1]-y >= 2.8f*gap && stem[1]-y <= 4.9f*gap
                        && stem[0] > 4*gap && stem[0]+4*gap < w && y > gap && stem[1]+2*gap < h))
            return false;
        int shaft = stem[0], tip = stem[1];
        int symbols = 0;
        int offset = Math.round(.65f*gap);
        // A compact chord can merge a short symbol patch into its shaft.
        // Require contact at the shaft and still check both outer flanks.
        int shoulder = Math.round(.35f*gap);
        for (int row = tip - Math.round(1.8f*gap); row <= tip+.5f*gap; row++) {
            int i = row*w+shaft;
            if (labels[i-offset] == OmrMeasurePostProcessor.SYMBOL
                    || labels[i+offset] == OmrMeasurePostProcessor.SYMBOL
                    || closeChord && labels[i] == OmrMeasurePostProcessor.SYMBOL
                            && labels[i+shoulder] == OmrMeasurePostProcessor.SYMBOL) symbols++;
        }
        boolean displaced = symbols < .2f*gap;
        if (displaced && tip-floor < .6f*gap) return false;
        var a = PrintedDirectionStaff.nearbyPrintedRules(gray,w,h,shaft,floor,gap);
        if (a == null || displaced && a[0]-floor < .6f*gap || Math.abs(a[1]-gap) > .12f*gap
                || tip > a[0]+.4f*gap || tip < a[0]-2.6f*gap)
            return false;
        var b = PrintedDirectionStaff.printedRules(raw,w,h,shaft,a[0],a[1]);
        if (b == null || Math.abs(a[0]-b[0]) > .16f*gap || Math.abs(a[1]-b[1]) > .07f*gap) return false;
        float g = a[1];
        // Two touching heads can obscure the inner sample. A real connecting
        // beam must continue outside the chord column on at least one side.
        float inner = closeChord ? .85f : .60f, outer = closeChord ? 1.05f : .68f;
        int first = Math.max(Math.round(y+1.05f*g), Math.round(tip-1.8f*g));
        int last = Math.round(tip+.6f*g);
        for (int side : new int[]{-1,1}) {
            for (int dx = Math.round(inner*g); dx <= Math.round(outer*g); dx++) {
                int run = 0, dark = 0, bands = 0;
                for (int row = first; row <= last+1; row++) {
                    int i = row*w+shaft+side*dx;
                    if (row <= last && (gray[i]&255) < 130 && (raw[i]&255) < 135) {
                        if ((gray[i]&255) < 90) dark++;
                        run++;
                        continue;
                    }
                    if (run >= 2) {
                        float line = (a[0] - row + .5f*(run+1))/g;
                        if (line < -.25f || line > 4.25f || Math.abs(line-Math.round(line)) > .23f
                                || dark > .38f*g || run > .5f*g) return false;
                        bands++;
                    }
                    run = dark = 0;
                }
                if (bands < 2) return false;
            }
        }
        return true;
    }

}
