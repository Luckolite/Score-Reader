// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class ShortUpperPortatoSlurs {
    private ShortUpperPortatoSlurs() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, int page,
            byte[] raw, byte[] gray, int width, int height) {
        if (raw == null || gray == null || raw == gray || raw.length != (long) width * height
                || raw.length != gray.length) return score;
        var notes = score.notes();
        var source = score.slurSource();
        if (!source.hasOriginalOwners()) return score;
        var heads = PrintedSlurContext.geometryHeads(notes, score.measures(), width, height);
        var spans = new ArrayList<>(source.spans());
        var pending = new ArrayList<>(source.candidates());
        for (int i = 0; i + 1 < heads.size(); i++) {
            var a = heads.get(i);
            var b = heads.get(i + 1);
            var first = notes.get(a.owner());
            var second = notes.get(b.owner());
            int bar = first.measureIndex();
            int steps = first.staffStep() - second.staffStep();
            boolean compact = first.beamCount() == 2 && first.staffStep() >= 7
                    && (steps == -2 || steps == 0 || steps == 2);
            if (!owner(a, first) || !owner(b, second) || second.measureIndex() != bar
                    || !compact && (first.staffStep() < 8 || steps < 0 || steps > 1)
                    || first.augmentationDots() != 1 || second.augmentationDots() != 0
                    || first.beamCount() < 1 || second.beamCount() != first.beamCount() + 1
                    || first.tupletDivisor() != second.tupletDivisor()
                    || i > 0 && a.x() - heads.get(i - 1).x() < 4
                            && notes.get(heads.get(i - 1).owner()).measureIndex() == bar
                    || i + 2 < heads.size() && heads.get(i + 2).x() - b.x() < 4
                            && notes.get(heads.get(i + 2).owner()).measureIndex() == bar) continue;
            var start = source.noteOrigins().get(a.owner()).orElse(null);
            var end = source.noteOrigins().get(b.owner()).orElse(null);
            if (start == null || end == null || start.pageIndex() != page || end.pageIndex() != page
                    || spans.stream().anyMatch(s -> s.start().equals(start) && s.end().equals(end))) continue;
            var region = score.measures().get(bar);
            float gap = (region.bottom() - region.top()) * height / 8.2f;
            if (gap < 13 || gap > 23 || b.x() - a.x() < gap * 1.85f || b.x() - a.x() > gap * 3.5f) continue;
            var observed = arc(raw, width, height, a, b, gap, page, compact);
            if (observed == null || !observed.equals(arc(gray, width, height, a, b, gap, page, compact))) continue;
            spans.add(new ScoreSlurPages.Span("printed-page-" + page + "-upper-portato-" + start.noteIndex(),
                    start, end, ScoreSlurSpan.Placement.ABOVE, ScoreSlurSpan.LineType.SOLID, List.of(observed)));
            pending.removeIf(s -> s.start().equals(start) && s.end().equals(end));
        }
        return spans.size() == source.spans().size() ? score
                : score.withSlurSource(new ScoreSlurSource(spans, source.noteOrigins(), pending))
                        .withClockContextSource(score.clockContextSource());
    }

    private static boolean owner(PrintedSlurOwners.GeometryHead head, ScoreNoteEvent note) {
        return !head.grace() && head.staffCount() == 1 && note.kind() == ScoreNoteEvent.Kind.PITCHED
                && note.visualSize() == ScoreNoteEvent.VisualSize.FULL && !note.crossStaffBeam()
                && note.stemDirection() == -1 && !note.tiedFromPrevious() && note.boundaryTies() == 0;
    }

    private static ScoreSlurSpan.ArcEvidence arc(byte[] ink, int width, int height,
            PrintedSlurOwners.GeometryHead a, PrintedSlurOwners.GeometryHead b, float gap, int page,
            boolean compact) {
        int x0 = Math.round(a.x() - gap * .38f), x1 = Math.round(b.x() + gap * .87f);
        int y0 = Math.round(Math.min(a.y(), b.y()) - gap * 3.1f);
        int y1 = Math.round(Math.max(a.y(), b.y()) - gap * .7f);
        if (x0 < 0 || x1 >= width || y0 < 0 || y1 >= height) return null;
        var complete = componentArc(ink, width, height, a, b, gap, page, x0, y0, x1, y1, compact, false);
        if (complete != null || !compact || b.y() - a.y() < gap * .8f) return complete;

        // A descending slur can meet the upper staff rule at its right tip.
        // Require continuous rule ink across the pair before clipping just that contact.
        int rule = upperRule(ink, width, x0, x1, b.y(), gap);
        return rule <= y0 ? null : componentArc(ink, width, height, a, b, gap, page,
                x0, y0, x1, rule - 1, true, true);
    }

    private static int upperRule(byte[] ink, int width, int left, int right, float headY, float gap) {
        int start = Math.round(headY - gap * 1.7f), end = Math.round(headY - gap * 1.35f);
        if (start < 1) return -1;
        for (int y = start; y <= end; y++) {
            int hits = 0;
            for (int x = left; x <= right; x++) {
                int index = y * width + x;
                if ((ink[index] & 255) < 145 && (ink[index - width] & 255) >= 145) hits++;
            }
            if (hits >= (right - left + 1) * .82f) return y;
        }
        return -1;
    }

    private static ScoreSlurSpan.ArcEvidence componentArc(byte[] ink, int width, int height,
            PrintedSlurOwners.GeometryHead a, PrintedSlurOwners.GeometryHead b, float gap, int page,
            int x0, int y0, int x1, int y1, boolean compact, boolean ruleContact) {
        var parts = RawNumeralComponents.captureLongWindow(ink, width, height, x0, y0, x1, y1, 145).components();
        boolean startDot = parts.stream().anyMatch(c -> dot(c, a, gap));
        if (!startDot && !ruleContact) return null;
        boolean endDot = parts.stream().anyMatch(c -> dot(c, b, gap));
        ScoreSlurSpan.ArcEvidence found = null;
        for (var part : parts) {
            int n = part.right - part.left + 1;
            if (n < gap * 1.9f || n > gap * (compact ? 3.6f : 3.45f) || part.left < a.x() - .25f * gap
                    || part.left > a.x() + .6f * gap || part.right < b.x() - .28f * gap
                    || part.right > b.x() + .66f * gap || part.top <= y0
                    || ruleContact != (part.bottom == y1) || part.bottom > y1) continue;
            int[] top = new int[n];
            int[] bottom = new int[n];
            Arrays.fill(top, Integer.MAX_VALUE);
            Arrays.fill(bottom, -1);
            for (int k = 0; k < part.size(); k++) {
                int pixel = part.pixel(k), x = pixel % width - part.left, y = pixel / width;
                top[x] = Math.min(top[x], y);
                bottom[x] = Math.max(bottom[x], y);
            }
            boolean thin = true;
            for (int x = 0; x < n; x++) {
                boolean tip = ruleContact && x < n * .16f || x >= n * (compact ? .81f : .84f);
                if (bottom[x] < 0 || !tip && bottom[x] - top[x] + 1 > gap * .43f) thin = false;
            }
            if (!thin || a.y() - top[0] < gap * (compact ? 1.10f : 1.38f) || a.y() - top[0] > gap * 2.24f
                    || b.y() - top[n - 1] < gap * (compact ? .98f : 1.26f) || b.y() - top[n - 1] > gap * 2.15f
                    || !PrintedSlurContours.completeReturningProfile(top, top, 0, n - 1, gap)) continue;
            if (ruleContact) {
                if (bottom[n - 1] != y1 || Math.abs(part.right - b.x()) > gap * .32f
                        || !startDot && !attachedDot(top, bottom, part.left, a, gap, 0, Math.round(n * .16f), .80f)) continue;
            } else if (!endDot && !attachedDot(top, bottom, part.left, b, gap,
                    Math.round(n * (compact ? .81f : .84f)), n, compact ? .74f : .80f)) continue;
            if (found != null) return null;
            found = new ScoreSlurSpan.ArcEvidence(page, part.left / (float) width, top[0] / (float) height,
                    part.right / (float) width, top[n - 1] / (float) height);
        }
        return found;
    }

    private static boolean dot(RawNumeralComponents.Component c, PrintedSlurOwners.GeometryHead head, float gap) {
        int w = c.right - c.left + 1, h = c.bottom - c.top + 1;
        return w >= gap * .23f && w <= gap * .60f && h >= gap * .23f && h <= gap * .60f
                && w >= h * .68f && w <= h * 1.52f && c.size() >= w * h * .62f
                && Math.abs((c.left + c.right) * .5f - head.x()) <= gap * .40f
                && head.y() - (c.top + c.bottom) * .5f >= gap * .86f
                && head.y() - (c.top + c.bottom) * .5f <= gap * 1.45f;
    }

    private static boolean attachedDot(int[] top, int[] bottom, int left,
            PrintedSlurOwners.GeometryHead head, float gap, int from, int to, float minClearance) {
        int width = 0;
        for (int i = from; i < to; i++)
            if (Math.abs(left + i - head.x()) <= gap * .38f && bottom[i] - top[i] >= gap * .30f
                    && head.y() - bottom[i] >= gap * minClearance && head.y() - bottom[i] <= gap * 1.20f) width++;
        return width >= gap * .17f;
    }
}
