// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Retains short portato bows below adjacent stem-up dotted pairs. */
final class ShortLowerPrintedSlurs {
    private ShortLowerPrintedSlurs() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] raw, byte[] gray, int width, int height) {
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
            if (!owner(a, first) || !owner(b, second) || second.measureIndex() != bar
                    || first.augmentationDots() != 1 || second.augmentationDots() != 0
                    || first.beamCount() < 1 || first.beamCount() > 2
                    || second.beamCount() != first.beamCount() + 1
                    || first.tupletDivisor() != second.tupletDivisor()
                    || first.clefBottomDiatonic() != second.clefBottomDiatonic()
                    || i > 0 && a.x() - heads.get(i - 1).x() < 4
                            && notes.get(heads.get(i - 1).owner()).measureIndex() == bar
                    || i + 2 < heads.size() && heads.get(i + 2).x() - b.x() < 4
                            && notes.get(heads.get(i + 2).owner()).measureIndex() == bar) continue;
            var start = source.noteOrigins().get(a.owner()).orElse(null);
            var end = source.noteOrigins().get(b.owner()).orElse(null);
            if (start == null || end == null || start.pageIndex() != end.pageIndex()
                    || spans.stream().anyMatch(span -> span.start().equals(start) && span.end().equals(end))) continue;
            var region = score.measures().get(bar);
            float gap = (region.bottom() - region.top()) * height / 8.2f;
            if (gap < 12 || gap > 25 || b.x() - a.x() < gap * 2.3f || b.x() - a.x() > gap * 3.65f
                    || Math.abs(a.y() - b.y()) > gap * 1.65f) continue;
            float floor = a.y() + first.staffStep() * gap * .5f;
            var original = read(raw, width, height, a, b, floor, gap);
            if (original == null) continue;
            var prepared = read(gray, width, height, a, b, floor, gap);
            if (!OuterRuleSlurInk.sameStroke(original, prepared)) continue;
            int page = start.pageIndex();
            spans.add(new ScoreSlurPages.Span("printed-page-" + page + "-lower-portato-" + start.noteIndex(),
                    start, end, ScoreSlurSpan.Placement.BELOW, ScoreSlurSpan.LineType.SOLID,
                    List.of(new ScoreSlurSpan.ArcEvidence(page, original.start().x() / (float) width,
                            original.start().y() / height, original.end().x() / (float) width,
                            original.end().y() / height))));
            pending.removeIf(span -> span.start().equals(start) && span.end().equals(end)
                    && span.placement() == ScoreSlurSpan.Placement.BELOW);
        }
        return spans.size() == source.spans().size() ? score
                : score.withSlurSource(new ScoreSlurSource(spans, source.noteOrigins(), pending))
                        .withClockContextSource(score.clockContextSource());
    }

    private static boolean owner(PrintedSlurOwners.GeometryHead head, ScoreNoteEvent note) {
        return !head.grace() && head.staffCount() == 1 && note.kind() == ScoreNoteEvent.Kind.PITCHED
                && note.visualSize() == ScoreNoteEvent.VisualSize.FULL && !note.crossStaffBeam()
                && note.stemDirection() == 1 && !note.tiedFromPrevious() && note.boundaryTies() == 0;
    }

    private static PrintedSlurContours.Bow read(byte[] ink, int width, int height,
            PrintedSlurOwners.GeometryHead a, PrintedSlurOwners.GeometryHead b, float floor, float gap) {
        int half = Math.round(gap * .60f);
        int left = Math.round(a.x() - .55f * gap), right = Math.round(b.x() + .55f * gap);
        int top = Math.round(Math.min(a.y(), b.y()) + .7f * gap);
        int bottom = Math.round(Math.max(a.y(), b.y()) + 2.2f * gap);
        if (left < half || right >= width - half || top < 1 || bottom >= height - 1) return null;
        if (!hasPortatoDot(ink, width, a, gap) || !hasPortatoDot(ink, width, b, gap)) return null;
        var track = StaffPitchTrack.forPrintedSlurs(ink, width, height, floor - 4 * gap, floor, gap);
        if (track == null) return null;
        var bands = new ArrayList<List<PrintedSlurContours.RawBand>>(right - left + 1);
        for (int x = left; x <= right; x++) {
            var column = new ArrayList<PrintedSlurContours.RawBand>();
            int start = -1;
            float[] staff = track.at(x);
            for (int y = top; y <= bottom + 1; y++) {
                int row = y * width + x;
                boolean present = y <= bottom && dark(ink, row) && !rule(ink, row, y, staff, half);
                if (present && start < 0) start = y;
                if (present || start < 0) continue;
                if (y - start <= .45f * gap) column.add(new PrintedSlurContours.RawBand(start, y - 1));
                start = -1;
            }
            bands.add(column);
        }
        int center = Math.round((a.x() + b.x()) * .5f) - left;
        PrintedSlurContours.Bow result = null;
        for (var start : bands.get(center)) {
            float drop = y(start) - (a.y() + b.y()) * .5f;
            if (drop < 1.50f * gap || drop > 2.55f * gap) continue;
            var path = new PrintedSlurContours.RawBand[bands.size()];
            path[center] = start;
            walk(bands, path, center, -1, gap);
            walk(bands, path, center, 1, gap);
            var trace = new ArrayList<PrintedSlurContours.ForeignRun>();
            for (int i = 0; i < path.length; i++) {
                if (path[i] != null) trace.add(new PrintedSlurContours.ForeignRun(left + i, List.of(path[i])));
            }
            var fit = fitTrace(ink, width, track, trace, a, b, gap);
            if (!owns(fit, a, b, gap)) continue;
            if (result != null) return null;
            result = fit;
        }
        return result;
    }

    private static PrintedSlurContours.Bow fitTrace(byte[] ink, int width, StaffPitchTrack track,
            List<PrintedSlurContours.ForeignRun> trace, PrintedSlurOwners.GeometryHead a,
            PrintedSlurOwners.GeometryHead b, float gap) {
        int trims = Math.round(gap * .55f);
        for (int removed = 0; removed <= 2 * trims; removed++) {
            for (int left = Math.max(0, removed - trims); left <= Math.min(trims, removed); left++) {
                int right = trace.size() - (removed - left);
                if (left >= right) continue;
                var inside = trace.subList(left, right);
                if (Math.abs(inside.get(0).x() - a.x()) > gap * .60f
                        || Math.abs(inside.get(inside.size() - 1).x() - b.x()) > gap * .60f
                        || !witnessedCrossings(ink, width, track, inside, gap)) continue;
                var fit = PrintedSlurContours.fitPixelCells(inside, track);
                if (owns(fit, a, b, gap)) return fit;
            }
        }
        return null;
    }
    private static boolean owns(PrintedSlurContours.Bow fit, PrintedSlurOwners.GeometryHead a,
            PrintedSlurOwners.GeometryHead b, float gap) {
        if (fit == null || fit.above() || fit.rmsInGaps() > .105f
                || fit.bendInGaps() < .43f || fit.bendInGaps() > 1.42f) return false;
        return Math.abs(fit.start().x() - a.x()) <= gap * .60f
                && Math.abs(fit.end().x() - b.x()) <= gap * .60f
                && fit.start().y() - a.y() >= gap * .82f && fit.start().y() - a.y() <= gap * 1.85f
                && fit.end().y() - b.y() >= gap * .80f && fit.end().y() - b.y() <= gap * 2.10f;
    }

    private static boolean hasPortatoDot(byte[] ink, int width, PrintedSlurOwners.GeometryHead head, float gap) {
        int x0 = Math.round(head.x() - .30f * gap), x1 = Math.round(head.x() + .31f * gap);
        int y0 = Math.round(head.y() + .80f * gap), y1 = Math.round(head.y() + 1.40f * gap);
        int reach = Math.round(gap * .57f);
        for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) {
            int center = y * width + x;
            if (dark(ink, center) && dark(ink, center - 1) && dark(ink, center + 1)
                    && dark(ink, center - width) && dark(ink, center + width)
                    && !dark(ink, center - reach) && !dark(ink, center + reach)) return true;
        }
        return false;
    }

    private static boolean rule(byte[] ink, int index, int y, float[] staff, int reach) {
        int string = Math.round((staff[0] - y) / staff[1]);
        if (string < 0 || string > 4 || Math.abs(y - (staff[0] - string * staff[1])) > .25f * staff[1]) return false;
        return dark(ink, index - reach) && dark(ink, index + reach)
                && dark(ink, index - reach / 2) && dark(ink, index + reach / 2);
    }

    private static boolean witnessedCrossings(byte[] ink, int width, StaffPitchTrack track,
            List<PrintedSlurContours.ForeignRun> trace, float gap) {
        for (int i = 1; i < trace.size(); i++) {
            var a = trace.get(i - 1);
            var b = trace.get(i);
            int widthBetween = b.x() - a.x();
            if (widthBetween == 1) continue;
            float y1 = y(a.members().get(0)), y2 = y(b.members().get(0));
            for (int x = a.x() + 1; x < b.x(); x++) {
                int interpolated = Math.round(y1 + (y2 - y1) * (x - a.x()) / widthBetween);
                float[] staff = track.at(x);
                int string = Math.round((staff[0] - interpolated) / staff[1]);
                if (string < 0 || string > 4 || Math.abs(interpolated - (staff[0] - string * staff[1])) > .31f * gap
                        || !dark(ink, interpolated * width + x)
                            && !dark(ink, (interpolated - 1) * width + x)
                            && !dark(ink, (interpolated + 1) * width + x)) return false;
            }
        }
        return true;
    }

    private static void walk(List<List<PrintedSlurContours.RawBand>> bands, PrintedSlurContours.RawBand[] path,
            int center, int direction, float gap) {
        float prior = y(path[center]);
        int skipped = 0;
        for (int i = center + direction; i >= 0 && i < path.length; i += direction) {
            var nearest = (PrintedSlurContours.RawBand) null;
            float distance = (.22f + skipped * .07f) * gap;
            for (var band : bands.get(i)) {
                float delta = Math.abs(y(band) - prior);
                if (delta >= distance) continue;
                nearest = band;
                distance = delta;
            }
            if (nearest == null) {
                if (++skipped > 3) break;
                continue;
            }
            path[i] = nearest;
            prior = y(nearest);
            skipped = 0;
        }
    }

    private static boolean dark(byte[] ink, int index) {
        return (ink[index] & 255) < 145;
    }

    private static float y(PrintedSlurContours.RawBand band) {
        return (band.first() + band.last()) * .5f;
    }
}
