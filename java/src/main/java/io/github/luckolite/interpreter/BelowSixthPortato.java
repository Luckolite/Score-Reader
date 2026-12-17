// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Reads short detached arches below the staccato of adjacent upstem sixths. */
final class BelowSixthPortato {
    private BelowSixthPortato() {}

    static void capture(ScorePageInterpretation score, int page, byte[] raw, byte[] gray,
            int width, int height, List<PrintedSlurOwners.GeometryHead> heads,
            List<ScoreSlurPages.Span> spans, List<Optional<ScoreSlurPages.Anchor>> origins,
            List<ScoreSlurPages.Span> candidates) {
        var notes = score.notes();
        int nextAnchor = notes.size();
        for (var origin : origins)
            if (origin.isPresent() && origin.get().pageIndex() == page)
                nextAnchor = Math.max(nextAnchor, origin.get().noteIndex() + 1);
        for (var arcs : List.of(spans, candidates)) {
            for (var existing : arcs) {
                if (existing.start().pageIndex() == page)
                    nextAnchor = Math.max(nextAnchor, existing.start().noteIndex() + 1);
                if (existing.end().pageIndex() == page)
                    nextAnchor = Math.max(nextAnchor, existing.end().noteIndex() + 1);
            }
        }
        var rows = new ArrayList<List<PrintedSlurOwners.GeometryHead>>();
        for (int i = 0; i < score.measures().size(); i++) rows.add(new ArrayList<>());
        for (var head : heads) {
            if (notes.get(head.owner()).staffCount() == 1)
                rows.get(notes.get(head.owner()).measureIndex()).add(head);
        }
        for (int bar = 0; bar < rows.size(); bar++) {
            var row = rows.get(bar);
            var region = score.measures().get(bar);
            float gap = (region.bottom() - region.top()) * height / 8.2f;
            if (row.size() < 4 || gap < 12 || gap > 24) continue;
            row.sort(Comparator.comparingDouble(PrintedSlurOwners.GeometryHead::x));
            for (int i = 0; i + 3 < row.size(); i++) {
                var first = lowerHead(row.get(i), row.get(i + 1), notes, gap, true);
                var last = lowerHead(row.get(i + 2), row.get(i + 3), notes, gap, false);
                if (first == null || last == null) continue;
                float distance = last.x() - first.x();
                var a = notes.get(first.owner());
                var b = notes.get(last.owner());
                if (distance < 2.48f * gap || distance > 4.45f * gap
                        || (i > 0 && first.x() - row.get(i - 1).x() < gap)
                        || (i + 4 < row.size() && row.get(i + 4).x() - last.x() < gap)
                        || a.clefBottomDiatonic() != b.clefBottomDiatonic()
                        || a.octaveShift() != b.octaveShift()
                        || a.staffStep() == b.staffStep()
                        || Math.abs(a.staffStep() - b.staffStep()) > 2) continue;
                var retainedStart = origins.get(first.owner()).orElse(null);
                var retainedEnd = origins.get(last.owner()).orElse(null);
                if (retainedStart != null && retainedStart.pageIndex() != page
                        || retainedEnd != null && retainedEnd.pageIndex() != page
                        || retainedStart != null && retainedEnd != null
                                && (present(spans, retainedStart, retainedEnd)
                                        || present(candidates, retainedStart, retainedEnd))) continue;
                var original = arc(raw, width, height, page, first, last, gap);
                if (original == null || !original.equals(arc(gray, width, height, page, first, last, gap))) continue;
                var start = retainedStart != null ? retainedStart : new ScoreSlurPages.Anchor(page, nextAnchor++);
                var end = retainedEnd != null ? retainedEnd : new ScoreSlurPages.Anchor(page, nextAnchor++);
                origins.set(first.owner(), Optional.of(start));
                origins.set(last.owner(), Optional.of(end));
                spans.add(new ScoreSlurPages.Span("printed-page-" + page + "-lower-sixth-portato-"
                        + start.noteIndex() + "-" + end.noteIndex(), start, end, ScoreSlurSpan.Placement.BELOW,
                        ScoreSlurSpan.LineType.SOLID, List.of(original)));
            }
        }
    }

    private static PrintedSlurOwners.GeometryHead lowerHead(PrintedSlurOwners.GeometryHead a,
            PrintedSlurOwners.GeometryHead b, List<ScoreNoteEvent> notes, float gap, boolean dotted) {
        var lower = a.y() > b.y() ? a : b;
        var upper = lower == a ? b : a;
        var low = notes.get(lower.owner());
        var high = notes.get(upper.owner());
        if (Math.abs(a.x() - b.x()) > .24f * gap || lower.y() - upper.y() < 2.3f * gap
                || lower.y() - upper.y() > 2.7f * gap || high.staffStep() - low.staffStep() != 5
                || low.beamCount() != high.beamCount()
                || (low.articulations() & NoteArticulation.STACCATO) == 0
                || !eligible(low, dotted) || !eligible(high, dotted)) return null;
        return lower;
    }

    private static boolean eligible(ScoreNoteEvent note, boolean dotted) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && note.staffCount() == 1 && note.stemDirection() == 1 && !note.crossStaffBeam()
                && note.augmentationDots() == (dotted ? 1 : 0) && (note.beamCount() == 2 || !dotted && note.beamCount() == 3)
                && note.tupletDivisor() == 1 && note.harmonicSemitones() == 0 && note.openStringTouch() == null
                && !note.tiedFromPrevious() && note.boundaryTies() == 0
                && (note.articulations() & NoteOrnament.GRACE) == 0;
    }

    private static boolean present(List<ScoreSlurPages.Span> spans, ScoreSlurPages.Anchor first,
            ScoreSlurPages.Anchor last) {
        return spans.stream().anyMatch(s -> s.placement() == ScoreSlurSpan.Placement.BELOW
                && s.start().equals(first) && s.end().equals(last));
    }

    private static ScoreSlurSpan.ArcEvidence arc(byte[] ink, int width, int height, int page,
            PrintedSlurOwners.GeometryHead first, PrintedSlurOwners.GeometryHead last, float gap) {
        if (!PrintedStaccatoSlurs.looseLowerDot(ink, width, height, first, gap)
                || !PrintedStaccatoSlurs.looseLowerDot(ink, width, height, last, gap)) return null;
        int x0 = Math.round(first.x() - gap * .65f), x1 = Math.round(last.x() + gap * .65f);
        int y0 = Math.round(Math.min(first.y(), last.y()) + gap * .75f);
        int y1 = Math.round(Math.max(first.y(), last.y()) + gap * 2.9f);
        if (x0 < 0 || x1 >= width || y0 < 0 || y1 >= height) return null;
        var components = RawNumeralComponents.capture(ink, width, height, x0, y0, x1, y1,
                145, () -> {}, () -> {});
        ScoreSlurSpan.ArcEvidence found = null;
        for (var c : components.components()) {
            if (Math.abs(c.left - first.x()) > .34f * gap || Math.abs(c.right - last.x()) > .34f * gap
                    || c.top <= y0 || c.bottom >= y1) continue;
            var ends = contour(c, width, gap);
            if (ends == null || ends[0] - first.y() < 1.36f * gap || ends[0] - first.y() > 2.27f * gap
                    || ends[1] - last.y() < 1.36f * gap || ends[1] - last.y() > 2.27f * gap) continue;
            if (found != null) return null;
            found = new ScoreSlurSpan.ArcEvidence(page, c.left / (float) width, ends[0] / height,
                    c.right / (float) width, ends[1] / height);
        }
        return found;
    }

    private static float[] contour(RawNumeralComponents.Component c, int width, float gap) {
        int span = c.right - c.left + 1;
        if (span < 2.2f * gap || span > 4.7f * gap || c.size() < span * .15f * gap
                || c.size() > span * .31f * gap) return null;
        int[] sizes = new int[span];
        int[] sums = new int[span];
        for (int i = 0; i < c.size(); i++) {
            int pixel = c.pixel(i);
            int x = pixel % width - c.left;
            sizes[x]++;
            sums[x] += pixel / width;
        }
        float[] y = new float[span];
        for (int i = 0; i < span; i++) {
            if (sizes[i] == 0 || sizes[i] > gap * .35f) return null;
            y[i] = sums[i] / (float) sizes[i];
            if (i > 0 && Math.abs(y[i] - y[i - 1]) > gap * .13f) return null;
        }
        float rise = y[span - 1] - y[0];
        int center = (span - 1) / 2;
        float bend = y[center] - y[0] - rise * center / (span - 1);
        if (bend < .32f * gap || bend > .78f * gap) return null;
        for (int i = 1; i < span - 1; i++) {
            float t = i / (float) (span - 1);
            if (Math.abs(y[i] - (y[0] + rise * t + bend * 4 * t * (1 - t))) > .15f * gap)
                return null;
        }
        return new float[] {y[0], y[span - 1]};
    }
}
