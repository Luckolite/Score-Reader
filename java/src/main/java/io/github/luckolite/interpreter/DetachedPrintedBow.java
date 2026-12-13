// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** An isolated ink component spanning two physical heads, on the requested side. */
final class DetachedPrintedBow {
    private DetachedPrintedBow() {}

    static PrintedSlurContours.Bow above(byte[] gray, int width, int height, StaffPitchTrack track,
            float leftX, float leftY, float rightX, float rightY, float gap) {
        if (rightX - leftX < gap * 1.3f || rightX - leftX > gap * 6f) return null;
        float upperHead = Math.min(leftY, rightY);
        return fit(gray, width, height, track, leftX, leftY, rightX, rightY, gap, -1,
                Math.round(leftX - gap * .55f), Math.round(upperHead - gap * 2.75f),
                Math.round(rightX + gap * .55f), Math.round(upperHead - gap * .30f), 130);
    }

    static PrintedSlurContours.Bow aboveShortGrace(byte[] gray, int width, int height,
            StaffPitchTrack track, float startX, float startY, float endX, float endY, float gap) {
        if (endX - startX < gap * 1.25f || endX - startX > gap * 3f) return null;
        float upperHead = Math.min(startY, endY);
        int left = Math.round(startX - gap * .55f);
        int top = Math.round(upperHead - gap * 2.75f);
        int right = Math.round(endX + gap * .55f);
        int bottom = Math.round(upperHead + gap * .15f);
        var bow = fit(gray, width, height, track, startX, startY, endX, endY, gap, -1,
                left, top, right, bottom, 100);
        return bow != null ? bow : fit(gray, width, height, track, startX, startY, endX, endY, gap, -1,
                left, top, right, bottom, 75);
    }

    static PrintedSlurContours.Bow aboveGraceShaft(byte[] gray, int width, int height,
            StaffPitchTrack track, PairedTremoloInk.Stem stem,
            float startY, float endX, float endY, float gap) {
        int left = Math.round(stem.x() - gap * .55f);
        int top = Math.round(stem.endY() - gap * 1.35f);
        int right = Math.round(endX + gap * .55f);
        int bottom = Math.round(endY - gap * .28f);
        if (track != null && !track.verifiedAt(stem.x()) && track.verifiedAt(endX)) {
            // The printed rules can extend left of the sampled track alongside the grace shaft.
            var samples = new ArrayList<float[]>(3);
            for (float x : new float[] {stem.x(), (stem.x() + endX) * .5f, endX}) {
                var hint = track.at(x);
                var rules = PrintedDirectionStaff.printedRules(gray, width, height, x, hint[0], hint[1]);
                if (rules == null || Math.abs(rules[0] - hint[0]) > gap * .25f
                        || Math.abs(rules[1] - hint[1]) > gap * .1f) return null;
                samples.add(new float[] {x, rules[0], rules[1]});
            }
            track = StaffPitchTrack.fromVerifiedSamples(samples);
        }
        for (int threshold : new int[] {100, 75}) {
            var bow = fit(gray, width, height, track, stem.x(), startY, endX, endY, gap, -1,
                    left, top, right, bottom, threshold, 2.7f);
            if (bow == null) continue;
            float dx = bow.start().x() - stem.x();
            float dy = stem.endY() - bow.start().y();
            if (dx >= gap * .12f && dx <= gap * .45f && dy >= gap * .03f && dy <= gap * .65f
                    && Math.abs(bow.end().x() - endX) <= gap * .45f
                    && endY - bow.end().y() >= gap * .55f && endY - bow.end().y() <= gap * 1.45f
                    && bow.rmsInGaps() <= .075f && bow.bendInGaps() >= .35f && bow.bendInGaps() <= 1.2f)
                return bow;
        }
        return null;
    }

    /** A single upright grace can own a short returning stroke beside its shaft. */
    static PrintedSlurContours.Bow aboveSingleGraceShaft(byte[] gray, int width, int height,
            StaffPitchTrack track, PairedTremoloInk.Stem stem, float startY, float endX, float endY, float gap) {
        var bow = fit(gray, width, height, track, stem.x(), startY, endX, endY, gap, -1,
                stem.x() + 1, stem.endY() - Math.round(gap * .48f),
                Math.round(endX + gap * .25f), Math.round(endY - gap * .48f), 150, 2.7f, true);
        if (bow == null || bow.asymmetric() || bow.rmsInGaps() > .068f
                || bow.bendInGaps() < .38f || bow.bendInGaps() > .88f
                || bow.end().x() - bow.start().x() < gap * 1.35f
                || bow.end().y() - bow.start().y() < gap * .9f) return null;
        return bow;
    }

    static PrintedSlurContours.Bow phrase(byte[] gray, int width, int height, StaffPitchTrack track,
            float startX, float startY, float endX, float endY, float gap, int side, int threshold) {
        return fit(gray, width, height, track, startX, startY, endX, endY, gap, side,
                Math.round(startX - gap * .55f),
                Math.round(Math.min(startY, endY) + gap * (side < 0 ? -3f : .25f)),
                Math.round(endX + gap * .55f),
                Math.round(Math.max(startY, endY) + gap * (side < 0 ? -.25f : 3f)), threshold);
    }

    record ReturningBelowRule(int first, int firstY, int last, int lastY, int peakX) {}

    static ReturningBelowRule returningBelowRule(byte[] gray, int width, int height, int start,
            int end, float gap, PrintedStaffAdmission.Rules floor) {
        if (start < 0 || end >= width) return null;
        int[] depth = new int[end - start + 1];
        int first = end + 1, last = start - 1, peak = 0, peakX = start;
        for (int x = start; x <= end; x++) {
            int rule = Math.round(floor.y(4, x));
            int bottom = rule + Math.round(gap);
            if (rule < 0 || bottom >= height) return null;
            int ink = 0;
            // Ignore the body of the bottom rule, including its antialiased edge.
            for (int y = rule + Math.max(2, Math.round(gap * .16f)); y <= bottom; y++) {
                if ((gray[y * width + x] & 255) >= 145) continue;
                ink++;
                if (ink > gap * .43f) return null;
                depth[x - start] = y - rule;
            }
            if (ink == 0) continue;
            if (last >= start && x - last > 1) return null;
            if (last >= start && Math.abs(depth[x - start] - depth[last - start]) > gap * .22f)
                return null;
            first = Math.min(first, x);
            last = x;
            if (depth[x - start] > peak) {
                peak = depth[x - start];
                peakX = x;
            }
        }
        if (first <= start || last >= end || last - first < gap * 2.3f
                || peakX < first + gap * .42f || peakX > last - gap * .42f
                || peak < gap * .55f || peak - depth[first - start] < gap * .33f
                || peak - depth[last - start] < gap * .27f) return null;
        return new ReturningBelowRule(first, Math.round(floor.y(4, first)) + depth[first - start],
                last, Math.round(floor.y(4, last)) + depth[last - start], peakX);
    }

    private static PrintedSlurContours.Bow fit(byte[] gray, int width, int height, StaffPitchTrack track,
            float startX, float startY, float endX, float endY, float gap, int side,
            int left, int top, int right, int bottom, int threshold) {
        return fit(gray, width, height, track, startX, startY, endX, endY, gap, side,
                left, top, right, bottom, threshold, 2.3f);
    }

    private static PrintedSlurContours.Bow fit(byte[] gray, int width, int height, StaffPitchTrack track,
            float startX, float startY, float endX, float endY, float gap, int side,
            int left, int top, int right, int bottom, int threshold, float maximumStartClearance) {
        return fit(gray, width, height, track, startX, startY, endX, endY, gap, side,
                left, top, right, bottom, threshold, maximumStartClearance, false);
    }

    private static PrintedSlurContours.Bow fit(byte[] gray, int width, int height, StaffPitchTrack track,
            float startX, float startY, float endX, float endY, float gap, int side,
            int left, int top, int right, int bottom, int threshold, float maximumStartClearance,
            boolean steepGrace) {
        if (track == null || !track.verifiedAt(startX) || !track.verifiedAt(endX)
                || left < 0 || right >= width || top < 0 || bottom >= height
                || left >= right || top >= bottom) return null;
        var window = RawNumeralComponents.captureLongWindow(gray, width, height, left, top, right, bottom, threshold);
        PrintedSlurContours.Bow selected = null;
        for (var ink : window.components()) {
            if (Math.abs(ink.left - startX) > .45f * gap || Math.abs(ink.right - endX) > .45f * gap
                    || ink.top <= top || ink.bottom >= bottom || ink.left <= left || ink.right >= right) continue;
            int span = ink.right - ink.left + 1;
            int[] first = new int[span], last = new int[span], count = new int[span];
            Arrays.fill(first, Integer.MAX_VALUE);
            for (int i = 0; i < ink.size(); i++) {
                int pixel = ink.pixel(i), y = pixel / width, x = pixel % width - ink.left;
                first[x] = Math.min(first[x], y);
                last[x] = Math.max(last[x], y);
                count[x]++;
            }
            var runs = new ArrayList<PrintedSlurContours.ForeignRun>();
            for (int x = 0; x < span; x++) {
                if (count[x] == 0 || count[x] != last[x] - first[x] + 1) break;
                double depth = count[x];
                if (steepGrace && count[x] > gap * .47f) {
                    int a = Math.max(0, x - 2), b = Math.min(span - 1, x + 2);
                    if (count[a] == 0 || count[b] == 0 || b == a || count[x] > gap * .76f) break;
                    float slope = (first[b] + last[b] - first[a] - last[a]) * .5f / (b - a);
                    depth /= Math.sqrt(1 + slope * slope);
                }
                if (depth > gap * .47f) break;
                runs.add(new PrintedSlurContours.ForeignRun(ink.left + x,
                        List.of(new PrintedSlurContours.RawBand(first[x], last[x]))));
            }
            if (runs.size() != span) continue;
            var bow = PrintedSlurContours.fitPixelCells(runs, track);
            if (bow == null || bow.above() != (side < 0)) continue;
            float startClear = side * (bow.start().y() - startY);
            float endClear = side * (bow.end().y() - endY);
            if (startClear < gap * .30f || startClear > gap * maximumStartClearance
                    || endClear < gap * .30f || endClear > gap * 2.3f) continue;
            if (selected != null) return null;
            selected = bow;
        }
        return selected;
    }

}
