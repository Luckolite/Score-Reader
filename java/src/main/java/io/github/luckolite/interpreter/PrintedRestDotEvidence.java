// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.SixteenthRestDetector.InkDot;
import io.github.luckolite.interpreter.SixteenthRestDetector.Staff;
import java.util.ArrayList;
import java.util.List;

/** Proves and assigns augmentation dots to a printed rest. */
final class PrintedRestDotEvidence {
    private PrintedRestDotEvidence() {}

    // A nearby clef or arpeggio can be mistaken for one or two dots.
    // A repair with independent ink proof also applies to a clean eighth rest.
    static boolean eighthValue(ScoreRestEvent rest) {
        double beats = rest.durationBeats();
        return rest.kind() == ScoreRestEvent.Kind.LITERAL
                && (beats == .5 || beats == .75 || beats == .875);
    }

    /** A separate staccato above a lower note must not lengthen the rest above it. */
    static int withoutFollowingNoteDot(
            int width,
            int height,
            List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes,
            Staff staff,
            int left,
            int right,
            int top,
            int[] ink,
            boolean[] line,
            int minY,
            int maxY) {
        return withoutFollowingNoteDot(
                width, height, measures, notes, staff, left, right, top, ink, line, minY, maxY,
                null);
    }

    static int withoutFollowingNoteDot(
            int width,
            int height,
            List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes,
            Staff staff,
            int left,
            int right,
            int top,
            int[] ink,
            boolean[] line,
            int minY,
            int maxY,
            FaintQuarterRestInk.Budget quarterBudget) {
        if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);

        float gap = staff.gap();
        if (maxY - minY < gap * 2) return maxY;
        int start = maxY;
        {
            if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
            while (start > minY && (ink[start - 1 - top] > 0 || line[start - 1 - top])) {
                if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                start--;
            }
        }

        if (maxY - start + 1 > gap * .6f) return maxY;
        {
            if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
            for (int y = start; y <= maxY; y++) {
                if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                if (ink[y - top] > gap * .6f) return maxY;
            }
        }

        int end = start - 1;
        {
            if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
            while (end > minY && ink[end - top] == 0) {
                if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                end--;
            }
        }

        if (start - end < gap * .25f
                || start - end > gap * .8f
                || end - minY < gap * 1.3f
                || end - minY > gap * 2.2f) return maxY;
        {
            if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 64);
            for (ScoreNoteEvent note : notes) {
                if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);

                if (note.staffIndex() != staff.index()
                        || note.staffCount() != staff.count()
                        || note.measureIndex() < 0
                        || note.measureIndex() >= measures.size()) continue;
                float y = note.pageY() * height;
                if (y < maxY + gap * .3f || y > maxY + gap * 2) continue;
                MeasureRegion region = measures.get(note.measureIndex());
                float x =
                        (region.left()
                                        + note.positionInMeasure()
                                                * (region.right() - region.left()))
                                * width;
                if (Math.abs(x - (left + right) * .5f) <= gap * .65f) return end;
            }
        }

        return maxY;
    }

    /** Dots belong to a recognized rest only in the adjacent upper staff space. */
    static List<InkDot> augmentationDots(
            byte[] gray,
            int width,
            int height,
            Staff staff,
            int restRight,
            MeasureRegion region,
            List<ScoreNoteEvent> notes,
            int measure) {
        return augmentationDots(
                gray, width, height, staff, restRight, region, notes, measure, null);
    }

    static List<InkDot> augmentationDots(
            byte[] gray,
            int width,
            int height,
            Staff staff,
            int restRight,
            MeasureRegion region,
            List<ScoreNoteEvent> notes,
            int measure,
            FaintQuarterRestInk.Budget quarterBudget) {
        if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);

        float gap = staff.gap();
        int left = Math.max(0, restRight + Math.max(2, Math.round(gap * .12f)));
        int right =
                Math.min(
                        width - 1,
                        Math.min(
                                Math.round(region.right() * width) - 1,
                                restRight + Math.round(gap * 2.4f)));
        int top = Math.max(0, Math.round(staff.top() + gap * 1.03f));
        int bottom = Math.min(height - 1, Math.round(staff.top() + gap * 1.97f));
        if (left >= right || top >= bottom)
            return (quarterBudget == null || quarterBudget.allocate(1, 128) ? List.of() : null);
        int w = right - left + 1, h = bottom - top + 1;
        int pixels = w * h;
        long capacity = Math.max(0L, pixels);
        if (quarterBudget != null) quarterBudget.allocate(capacity + 1, 32L + 8L * capacity);
        boolean[] seen = new boolean[pixels];
        if (quarterBudget != null) quarterBudget.allocate(capacity + 1, 32L + 8L * capacity);
        int[] stack = new int[pixels];
        maskRules(gray, width, staff, top, bottom, w, seen, quarterBudget);

        if (quarterBudget != null) quarterBudget.allocate(1, 256);
        List<InkDot> dots = new ArrayList<>();
        FaintQuarterRestInk.charge(quarterBudget, 1, 0);
        for (int y = 0, seed = 0; y < h; y++) {
            int row = (top + y) * width + left;
            for (int x = 0; x < w; x++, seed++) {
                FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                if (seen[seed] || (gray[row + x] & 255) >= 170) continue;
                inspectComponent(gray, width, height, staff, left, top, w, h, seed, seen, stack,
                        region, notes, measure, dots, quarterBudget);
            }
        }
        return adjacentDots(dots, restRight, gap, quarterBudget);
    }

    // A dot can touch the antialiased edge of a thick staff rule. Exclude
    // only long rows at the expected rule height before tracing components.
    private static void maskRules(byte[] gray, int width, Staff staff, int top, int bottom,
            int w, boolean[] seen, FaintQuarterRestInk.Budget budget) {
        float gap = staff.gap();
        FaintQuarterRestInk.charge(budget, 1, 0);
        for (int y = top; y <= bottom; y++) {
            FaintQuarterRestInk.charge(budget, 1, 0);
            float nearestLine = staff.top() + Math.round((y - staff.top()) / gap) * gap;
            if (Math.abs(y - nearestLine) > gap * .2f) continue;
            if (longRule(gray, y * width, width, budget))
                FaintQuarterRestInk.fill(budget, seen, (y - top) * w, (y - top + 1) * w, true);
        }
    }

    private static boolean longRule(byte[] gray, int row, int width, FaintQuarterRestInk.Budget budget) {
        FaintQuarterRestInk.charge(budget, 1, 0);
        int dark = 0;
        // A local budget can pay for a complete row. Preserve pixel-by-pixel
        // callbacks and the exact refusal point for every other budget.
        if (budget == null || budget.tryPrepayLocal(width)) {
            for (int x = 0; x < width; x++)
                if ((gray[row + x] & 255) < 170) dark++;
        } else {
            for (int x = 0; x < width; x++) {
                FaintQuarterRestInk.charge(budget, 1, 0);
                if ((gray[row + x] & 255) < 170) dark++;
            }
        }
        return dark > width * .25f;
    }

    private static void inspectComponent(byte[] gray, int width, int height, Staff staff,
            int left, int top, int w, int h, int seed, boolean[] seen, int[] stack,
            MeasureRegion region, List<ScoreNoteEvent> notes, int measure, List<InkDot> dots,
            FaintQuarterRestInk.Budget budget) {
        float gap = staff.gap();
        int size = 0;
        stack[size++] = seed;
        seen[seed] = true;
        int area = 0, minX = w, maxX = -1, minY = h, maxY = -1;
        FaintQuarterRestInk.charge(budget, 1, 0);
        while (size > 0) {
            FaintQuarterRestInk.charge(budget, 1, 0);
            int at = stack[--size], x = at % w, y = at / w;
            area++;
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y);
            FaintQuarterRestInk.charge(budget, 1, 0);
            for (int dy = -1; dy <= 1; dy++) {
                FaintQuarterRestInk.charge(budget, 1, 0);
                FaintQuarterRestInk.charge(budget, 1, 0);
                for (int dx = -1; dx <= 1; dx++) {
                    FaintQuarterRestInk.charge(budget, 1, 0);
                    int nx = x + dx, ny = y + dy;
                    if (nx < 0 || nx >= w || ny < 0 || ny >= h) continue;
                    int next = ny * w + nx;
                    if (!seen[next] && (gray[(top + ny) * width + left + nx] & 255) < 170) {
                        seen[next] = true;
                        stack[size++] = next;
                    }
                }
            }
        }

        int dw = maxX - minX + 1, dh = maxY - minY + 1;
        if (minX == 0
                || maxX == w - 1
                || minY == 0
                || maxY == h - 1
                || dw < gap * .16f
                || dh < gap * .16f
                || dw > gap * .7f
                || dh > gap * .7f
                || dw > dh * 2
                || dh > dw * 2
                || area < gap * gap * .025f
                || area > gap * gap * .32f
                || area < dw * dh * .5f) return;
        float x = left + (minX + maxX) * .5f, y = top + (minY + maxY) * .5f;
        if (Math.abs(y - (staff.top() + gap * 1.5f)) > gap * .25f) return;
        // Removing a long rule can cut the vertical strokes of a sharp
        // or stem into apparently isolated dots. Check the unmasked ink.
        if (crossesRule(gray, width, height, left + minX, left + maxX, top + minY,
                        staff.top() + gap, -1, gap, budget)
                || crossesRule(gray, width, height, left + minX, left + maxX, top + maxY,
                        staff.top() + 2 * gap, 1, gap, budget)) return;
        if (ownedByNote(x, width, staff, region, notes, measure, budget)) return;
        if (budget != null) budget.allocate(1, 256);
        FaintQuarterRestInk.add(budget, dots, new InkDot(x, y));
    }

    private static boolean ownedByNote(float x, int width, Staff staff, MeasureRegion region,
            List<ScoreNoteEvent> notes, int measure, FaintQuarterRestInk.Budget budget) {
        FaintQuarterRestInk.charge(budget, 1, 64);
        for (ScoreNoteEvent note : notes) {
            FaintQuarterRestInk.charge(budget, 1, 0);
            if (note.measureIndex() != measure || note.staffIndex() != staff.index()
                    || note.staffCount() != staff.count()) continue;
            float nx = (region.left() + note.positionInMeasure() * (region.right() - region.left())) * width;
            if (Math.abs(nx - x) < staff.gap() * .65f) return true;
        }
        return false;
    }

    private static List<InkDot> adjacentDots(List<InkDot> dots, int restRight, float gap,
            FaintQuarterRestInk.Budget budget) {
        if (budget != null) budget.allocate(1, 256);
        FaintQuarterRestInk.sort(budget, dots, java.util.Comparator.comparingDouble(InkDot::x));
        if (budget != null) budget.allocate(1, 256);
        List<InkDot> accepted = new ArrayList<>();
        float previous = restRight;
        FaintQuarterRestInk.charge(budget, 1, 64);
        for (InkDot dot : dots) {
            FaintQuarterRestInk.charge(budget, 1, 0);
            float distance = dot.x() - previous;
            if (accepted.isEmpty()
                    ? distance < gap * .25f || distance > gap * 1.3f
                    : distance < gap * .4f || distance > gap * 1.1f) continue;
            FaintQuarterRestInk.add(budget, accepted, dot);
            previous = dot.x();
            if (accepted.size() == 2) break;
        }
        if (budget != null) budget.allocate(1L + 4L * accepted.size(), 128L + 32L * accepted.size());
        return List.copyOf(accepted);
    }

    private static boolean crossesRule(byte[] gray, int width, int height, int left, int right,
            int edge, float rule, int direction, float gap, FaintQuarterRestInk.Budget budget) {
        if (Math.abs(edge - rule) > gap * .25f) return false;
        int beyond = Math.round(rule + direction * gap * .40f);
        if (beyond < 0 || beyond >= height) return false;
        int columns = right - left + 1;
        if (budget != null)
            FaintQuarterRestInk.charge(budget, (long) columns * (Math.abs(beyond - edge) + 2), 0);
        int run = 0;
        for (int x = left; x <= right; x++) {
            int y = edge;
            while (y != beyond && (gray[y * width + x] & 255) < 170) y += direction;
            if (y == beyond && (gray[y * width + x] & 255) < 170) {
                if (++run >= Math.max(2, Math.round(columns * .35f))) return true;
            } else run = 0;
        }
        return false;
    }
}
