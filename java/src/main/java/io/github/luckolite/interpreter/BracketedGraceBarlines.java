// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Recovers a staff barline merged with a low grace flag below a tuplet bracket. */
final class BracketedGraceBarlines {
    private BracketedGraceBarlines() {}

    static List<MeasureRegion> recover(List<MeasureRegion> measures, byte[] labels, byte[] gray,
            byte[] source, int width, int height) {
        if (labels == null || gray == null || source == null || labels.length != (long) width * height
                || labels.length != gray.length || gray.length != source.length) return measures;
        measures = includeLeadingGrace(measures, labels, gray, source, width, height);
        List<MeasureRegion> result = null;
        for (int i = 0; i < measures.size(); i++) {
            var m = measures.get(i);
            int x = separator(m, labels, gray, source, width, height);
            if (x < 0) {
                if (result != null) result.add(m);
                continue;
            }
            if (result == null) result = new ArrayList<>(measures.subList(0, i));
            float gap = (m.bottom() - m.top()) * height / 8.2f;
            // Keep a grace head tucked left of the barline in the next measure.
            float onset = (x - gap * .55f) / width;
            float previousRight = onset - .0045f;
            result.add(new MeasureRegion(m.left(), previousRight, m.top(), m.bottom()));
            result.add(new MeasureRegion(onset, m.right(), m.top(), m.bottom()));
        }
        return result == null ? measures : List.copyOf(result);
    }

    /** A low grace can be printed on the rule itself. Give the following principal its
     * grace even when the generic measure inset would clip the grace's head. */
    private static List<MeasureRegion> includeLeadingGrace(List<MeasureRegion> bars, byte[] labels,
            byte[] gray, byte[] source, int width, int height) {
        List<MeasureRegion> result = null;
        for (int i = 1; i < bars.size(); i++) {
            var first = result == null ? bars.get(i - 1) : result.get(i - 1);
            var next = bars.get(i);
            if (!WrittenMeasureRowPreservation.sameRow(first, next)
                    || first.cadenceQuarterBeats() != 0 || next.cadenceQuarterBeats() != 0) continue;
            float gap = (next.bottom() - next.top()) * height / 8.2f;
            float floor = next.bottom() * height - gap * 2.1f;
            float center = (first.right() + next.left()) * width * .5f;
            if (gap < 10 || gap > 26 || floor < gap * 6 || floor + gap * 3.5f >= height
                    || (next.left() - first.right()) * width > gap * 1.6f
                    || next.left() <= first.right() || center < gap * 3 || center + gap * 5 >= width
                    || (first.right() - first.left()) * width < gap * 6
                    || (next.right() - next.left()) * width < gap * 6) continue;
            int middle = Math.round(floor - gap * 2);
            for (int x = Math.round(center - gap * .45f); x <= center + gap * .45f; x++) {
                if (!dark(gray, width, x, middle) || !dark(gray, width, x, middle - Math.round(gap * .5f))
                        || !hasGraceAndPrincipal(labels, width, x, Math.round(floor), gap)
                        || !graceRule(gray, width, height, x, floor, gap)
                        || source != gray && !graceRule(source, width, height, x, floor, gap)) continue;
                float start = (x - gap * .98f) / width;
                if (result == null) result = new ArrayList<>(bars);
                result.set(i - 1, new MeasureRegion(first.left(), start - gap * .35f / width,
                        first.top(), first.bottom()));
                result.set(i, new MeasureRegion(start, next.right(), next.top(), next.bottom()));
                break;
            }
        }
        return result == null ? bars : List.copyOf(result);
    }

    private static boolean graceRule(byte[] gray, int width, int height, int x, float floor, float gap) {
        int[] rows = new int[5];
        for (int i = 0; i < 5; i++) rows[i] = Math.round(floor - gap * (4 - i));
        if (FiniteBarlineEvidence.connectionStaffRows(gray, width, height, x, rows, gap, 0) == null)
            return false;
        if (dark(gray, width, x, rows[0] - Math.round(gap * .3f))) return false;
        int ink = 0;
        for (int y = rows[0]; y <= rows[4]; y++) if (dark(gray, width, x, y)) ink++;
        return ink >= gap * 3.8f;
    }

    private static int separator(MeasureRegion region, byte[] labels, byte[] gray, byte[] source,
            int width, int height) {
        float gap = (region.bottom() - region.top()) * height / 8.2f;
        int left = Math.round(region.left() * width), right = Math.round(region.right() * width);
        float expectedBottom = region.bottom() * height - gap * 2.1f;
        int mid = Math.round(expectedBottom - gap * 2);
        if (gap < 10 || gap > 26 || right - left < 45 * gap || region.cadenceQuarterBeats() != 0
                || left < 0 || right >= width || mid - gap * 4 < 0 || mid + gap * 4 >= height)
            return -1;
        int found = -1;
        for (int x = left + Math.round(gap * 7); x < right - gap * 7; x++) {
            if (!dark(gray, width, x, mid) || !dark(gray, width, x, mid - Math.round(gap * .5f))
                    || !dark(gray, width, x, mid + Math.round(gap * .5f))) continue;
            if (!printedSeparator(labels, gray, width, height, x, expectedBottom, gap)
                    || gray != source && !printedSeparator(labels, source, width, height, x, expectedBottom, gap))
                continue;
            if (found >= 0 && x - found > gap * .25f) return -1;
            if (found < 0) found = x;
        }
        return found;
    }

    private static boolean printedSeparator(byte[] labels, byte[] gray, int width, int height,
            int x, float expectedBottom, float gap) {
        var rails = PrintedDirectionStaff.printedRules(gray, width, height, x - 2 * gap, expectedBottom, gap);
        if (rails == null || Math.abs(rails[0] - expectedBottom) > gap * .40f) return false;
        int bottom = Math.round(rails[0]), top = Math.round(rails[0] - 4 * rails[1]);
        gap = rails[1];
        if (dark(gray, width, x, top - Math.round(gap * .25f))
                || !dark(gray, width, x, top) || !dark(gray, width, x, bottom)) return false;
        int shaft = 0, ink = 0;
        for (int y = top; y <= bottom; y++) {
            if (dark(gray, width, x, y)) ink++;
            if (labels[y * width + x] == OmrMeasurePostProcessor.STEM_OR_REST) shaft++;
        }
        if (ink < (bottom - top + 1) * .94f || shaft < (bottom - top + 1) * .60f) return false;
        if (!rightBracketStartsAbove(gray, width, x, top, gap)) return false;
        return hasGraceAndPrincipal(labels, width, x, bottom, gap);
    }

    private static boolean rightBracketStartsAbove(byte[] gray, int width, int x, int top, float gap) {
        for (int h = x + Math.round(gap * .75f); h <= x + gap * 2.15f; h++)
            for (int y = top - Math.round(gap * 1.65f); y <= top - gap * .60f; y++) {
                if (!dark(gray, width, h, y)
                        || dark(gray, width, h - Math.round(gap * .35f), y)) continue;
                int reach = Math.round(gap * 2.5f), support = 0;
                for (int d = 1; d <= reach; d++)
                    if (dark(gray, width, h + d, y)) support++;
                if (support < reach * .90f) continue;
                int hook = Math.round(gap * .60f), hookSupport = 0;
                for (int d = 1; d <= hook; d++)
                    if (dark(gray, width, h, y + d)) hookSupport++;
                if (hookSupport >= hook * .85f) return true;
            }
        return false;
    }

    private static boolean hasGraceAndPrincipal(byte[] labels, int width, int x, int bottom, float gap) {
        if (bottom - gap * 1.4f < 0 || bottom + gap * 3 >= labels.length / width
                || x < gap || x + gap * 3.8f >= width) return false;
        int small = 0, full = 0;
        for (int y = bottom + 1; y <= bottom + gap * 2.95f; y++)
            for (int xx = x - Math.round(gap * .65f); xx <= x + gap * .85f; xx++)
                if (labels[y * width + xx] == OmrMeasurePostProcessor.NOTEHEAD) small++;
        for (int y = bottom - Math.round(gap * 1.4f); y <= bottom + gap * 2.75f; y++)
            for (int xx = x + Math.round(gap * 1.45f); xx <= x + gap * 3.8f; xx++)
                if (labels[y * width + xx] == OmrMeasurePostProcessor.NOTEHEAD) full++;
        return small >= gap * gap * .14f && small <= gap * gap * .70f
                && full >= gap * gap * .63f && full >= small * 1.55f;
    }

    private static boolean dark(byte[] gray, int width, int x, int y) {
        return (gray[y * width + x] & 255) < 155;
    }
}
