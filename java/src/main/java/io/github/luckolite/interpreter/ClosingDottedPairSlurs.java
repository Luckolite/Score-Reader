// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Preserves short lower slurs in a closed four-pair run before a half note. */
final class ClosingDottedPairSlurs {
    private ClosingDottedPairSlurs() {}

    static ScorePageInterpretation capture(ScorePageInterpretation score, byte[] raw, byte[] normalized,
            byte[] labels, int width, int height) {
        if (raw == null || normalized == null || raw == normalized || labels == null || raw.length != (long) width * height
                || raw.length != normalized.length || raw.length != labels.length) return score;
        var source = detachedDottedBows(score.slurSource(), score.notes());
        var spans = new ArrayList<>(source.spans());
        var pending = new ArrayList<>(source.candidates());
        var notes = score.notes();
        for (int first = 0, after = 0; first < notes.size(); first = after) {
            int measure = notes.get(first).measureIndex();
            for (after = first + 1; after < notes.size() && notes.get(after).measureIndex() == measure; after++) {}
            if (after - first != 9 || score.rests().stream().anyMatch(rest -> rest.measureIndex() == measure)) continue;
            var bar = score.measures().get(measure);
            float gap = (bar.bottom() - bar.top()) * height / 8.2f;
            if (gap < 12 || gap > 23 || bar.cadenceQuarterBeats() != 0
                    || !cadence(notes.subList(first, after))) continue;
            var begin = notes.get(first);
            float floor = begin.pageY() * height + begin.staffStep() * gap * .5f;
            var rawStaff = StaffPitchTrack.forPrintedSlurs(raw, width, height, floor - 4 * gap, floor, gap);
            var readyStaff = StaffPitchTrack.forPrintedSlurs(normalized, width, height, floor - 4 * gap, floor, gap);
            if (rawStaff == null || readyStaff == null) continue;
            for (int i = first; i < after - 1; i += 2) {
                var a = notes.get(i);
                var b = notes.get(i + 1);
                if (a.staffStep() == b.staffStep() || b.tiedFromPrevious()) continue;
                var start = source.noteOrigins().get(i).orElse(null);
                var stop = source.noteOrigins().get(i + 1).orElse(null);
                if (start == null || stop == null || start.pageIndex() != stop.pageIndex() || start.noteIndex() >= stop.noteIndex()
                        || spans.stream().anyMatch(span -> span.start().equals(start) && span.end().equals(stop))) continue;
                float x1 = headX(bar, a, width), x2 = headX(bar, b, width);
                float y1 = a.pageY() * height, y2 = b.pageY() * height;
                if (x2 - x1 < 2.15f * gap || x2 - x1 > 4.25f * gap || Math.abs(y2 - y1) > 1.3f * gap) continue;
                var curve = read(raw, labels, width, height, rawStaff, x1, y1, x2, y2, gap);
                if (curve == null) continue;
                if (b.beamCount() == 2 && (!shortHook(raw, width, height, i, a, b, x1, y1, x2, y2, gap)
                        || !shortHook(normalized, width, height, i, a, b, x1, y1, x2, y2, gap))) continue;
                var prepared = read(normalized, labels, width, height, readyStaff, x1, y1, x2, y2, gap);
                if (!OuterRuleSlurInk.sameStroke(curve, prepared)) continue;
                int page = start.pageIndex();
                var evidence = new ScoreSlurSpan.ArcEvidence(page,
                        curve.start().x() / (float) width, curve.start().y() / height,
                        curve.end().x() / (float) width, curve.end().y() / height);
                var id = "printed-page-" + page + "-closing-dotted-pair-" + start.noteIndex();
                spans.add(new ScoreSlurPages.Span(id, start, stop, ScoreSlurSpan.Placement.BELOW,
                        ScoreSlurSpan.LineType.SOLID, List.of(evidence)));
                pending.removeIf(span -> span.start().equals(start) && span.end().equals(stop)
                        && span.placement() == ScoreSlurSpan.Placement.BELOW);
            }
        }
        return spans.size() == score.slurSource().spans().size() ? score
                : score.withSlurSource(new ScoreSlurSource(spans, source.noteOrigins(), pending))
                        .withClockContextSource(score.clockContextSource());
    }

    // The final beam and articulation assignments distinguish a short bow from a sustain.
    static ScoreSlurSource detachedDottedBows(ScoreSlurSource source, List<ScoreNoteEvent> notes) {
        List<ScoreSlurPages.Span> promoted = null;
        for (var span : source.candidates()) {
            int a = span.start().noteIndex(), b = span.end().noteIndex();
            if (span.start().pageIndex() != span.end().pageIndex()
                    || b != a + 1 || b >= notes.size() || b >= source.noteOrigins().size()
                    || !java.util.Objects.equals(span.start(), source.noteOrigins().get(a).orElse(null))
                    || !java.util.Objects.equals(span.end(), source.noteOrigins().get(b).orElse(null))
                    || span.evidence().isEmpty()) continue;
            var first = notes.get(a);
            var last = notes.get(b);
            if (first.staffCount() != 1 || last.staffCount() != 1 || first.staffStep() != last.staffStep()
                    || first.measureIndex() != last.measureIndex() || last.tiedFromPrevious()
                    || first.clefBottomDiatonic() != last.clefBottomDiatonic()
                    || first.positionInMeasure() >= last.positionInMeasure()
                    || first.crossStaffBeam() || last.crossStaffBeam() || first.beamCount() != 1
                    || first.augmentationDots() != 1 || last.beamCount() != 2 || last.augmentationDots() != 0
                    || (last.articulations() & (NoteArticulation.STACCATO | NoteArticulation.STACCATISSIMO)) == 0) continue;
            if (promoted == null) promoted = new ArrayList<>();
            promoted.add(span);
        }
        if (promoted == null) return source;
        var spans = new ArrayList<>(source.spans());
        spans.addAll(promoted);
        var pending = new ArrayList<>(source.candidates());
        pending.removeAll(promoted);
        return new ScoreSlurSource(spans, source.noteOrigins(), pending);
    }

    private static boolean cadence(List<ScoreNoteEvent> notes) {
        var half = notes.get(8);
        if (half.beamCount() != 0 || half.unbeamedDurationBeats() != 2 || half.augmentationDots() != 0
                || half.stemDirection() != 1 || half.staffCount() != 1 || half.staffIndex() != 0) return false;
        for (int i = 0; i < 8; i++) {
            var note = notes.get(i);
            boolean dotted = i % 2 == 0;
            if (note.stemDirection() != 1 || !ClosedMonophonicSixteenths.regularBeamHead(note, note.beamCount())
                    || note.beamCount() != 2 && (dotted || note.beamCount() != 3) || note.augmentationDots() != (dotted ? 1 : 0)
                    || note.tupletDivisor() != 1 || note.clefBottomDiatonic() != half.clefBottomDiatonic()) return false;
        }
        return true;
    }

    private static boolean shortHook(byte[] ink, int width, int height, int index,
            ScoreNoteEvent first, ScoreNoteEvent last, float x1, float y1, float x2, float y2, float gap) {
        var dot = new OwnedTertiaryBeamlets.Head(index, first, x1, y1, gap);
        var hook = new OwnedTertiaryBeamlets.Head(index + 1, last, x2, y2, gap);
        return OwnedTertiaryBeamlets.provesMonophonicBackwardHook(ink, width, height, hook, dot, gap);
    }

    private static PrintedSlurContours.Bow read(byte[] ink, byte[] labels, int width, int height,
            StaffPitchTrack track, float x1, float y1, float x2, float y2, float gap) {
        int left = Math.round(x1 - .62f * gap), right = Math.round(x2 + .62f * gap);
        int top = Math.round(Math.min(y1, y2) + .55f * gap), bottom = Math.round(Math.max(y1, y2) + 2.85f * gap);
        int horizontalReach = Math.round(gap * .86f);
        if (left < horizontalReach || right >= width - horizontalReach || top < 2 || bottom >= height - 2) return null;
        int w = right - left + 1, h = bottom - top + 1;
        PrintedSlurContours.Bow clean = null;
        for (var part : OuterRuleSlurInk.symbolComponents(ink, labels, width, left, top, w, h).components()) {
            if (part.left == 0 || part.right == w - 1 || part.top == 0 || part.bottom == h - 1) continue;
            var cols = DetachedLedgerSlurComponents.columns(part, w, gap * 1.40f, left, top);
            var fit = PrintedSlurContours.fitPixelCells(cols, track);
            if (!owns(fit, x1, y1, x2, y2, gap)) continue;
            if (clean != null) return null;
            clean = fit;
        }
        if (clean != null) return clean;
        var bands = new ArrayList<List<PrintedSlurContours.RawBand>>(w);
        for (int x = left; x <= right; x++) bands.add(strokeBands(ink, labels, width, x, top, bottom, gap));
        int center = Math.round((x1 + x2) * .5f);
        PrintedSlurContours.Bow result = null;
        for (var seed : bands.get(center - left)) {
            float yc = mid(seed);
            if (yc - (y1 + y2) * .5f < 1.2f * gap || yc - (y1 + y2) * .5f > 3.1f * gap) continue;
            var columns = new PrintedSlurContours.RawBand[w];
            columns[center - left] = seed;
            walk(bands, columns, center - left, -1, gap);
            walk(bands, columns, center - left, 1, gap);
            var observed = new ArrayList<PrintedSlurContours.ForeignRun>();
            for (int i = 0; i < w; i++) if (columns[i] != null)
                observed.add(new PrintedSlurContours.ForeignRun(left + i, List.of(columns[i])));
            if (!witnessedRuleCrossings(ink, width, track, observed, gap)) continue;
            var fit = PrintedSlurContours.fitPixelCells(observed, track);
            if (!owns(fit, x1, y1, x2, y2, gap)) continue;
            if (result != null) return null;
            result = fit;
        }
        return result;
    }

    /** Bridge a skipped band only at a staff rule with original ink at the fitted crossing. */
    private static boolean witnessedRuleCrossings(byte[] ink, int width, StaffPitchTrack track,
            List<PrintedSlurContours.ForeignRun> columns, float gap) {
        for (int i = 1; i < columns.size(); i++) {
            var left = columns.get(i - 1);
            var right = columns.get(i);
            int advance = right.x() - left.x();
            if (advance == 1) continue;
            float start = mid(left.members().get(0));
            float stop = mid(right.members().get(0));
            for (int x = left.x() + 1; x < right.x(); x++) {
                int y = Math.round(start + (stop - start) * (x - left.x()) / advance);
                float[] staff = track.at(x);
                int rule = Math.round((staff[0] - y) / staff[1]);
                if (rule < 0 || rule > 4 || Math.abs(y - (staff[0] - rule * staff[1])) > .37f * gap) return false;
                boolean supported = false;
                for (int dy = -2; dy <= 2; dy++)
                    supported |= (ink[(y + dy) * width + x] & 255) < 150;
                if (!supported) return false;
            }
        }
        return true;
    }

    private static List<PrintedSlurContours.RawBand> strokeBands(byte[] ink, byte[] labels, int width,
            int x, int top, int bottom, float gap) {
        var bands = new ArrayList<PrintedSlurContours.RawBand > ();
        int start = -1;
        for (int y = top; y <= bottom + 1; y++) {
            int at = y * width + x;
            boolean present = y <= bottom && labels[at] == OmrMeasurePostProcessor.SYMBOL && (ink[at] & 255) < 150
                    && !horizontalRule(ink, at, gap);
            if (present && start < 0) start = y;
            if (present || start < 0) continue;
            if (y - start <= gap * .48f) bands.add(new PrintedSlurContours.RawBand(start, y - 1));
            start = -1;
        }
        return bands;
    }

    private static boolean horizontalRule(byte[] ink, int at, float gap) {
        int inner = Math.round(gap * .25f), outer = Math.round(gap * .86f);
        int left = 0, right = 0;
        for (int dx = inner; dx < outer; dx++) {
            if ((ink[at - dx] & 255) < 150) left++;
            if ((ink[at + dx] & 255) < 150) right++;
        }
        float minimum = (outer - inner) * .8f;
        return left >= minimum && right >= minimum;
    }

    private static void walk(List<List<PrintedSlurContours.RawBand>> bands, PrintedSlurContours.RawBand[] selected,
            int center, int direction, float gap) {
        float prior = mid(selected[center]);
        int missing = 0;
        for (int i = center + direction; i >= 0 && i < selected.length; i += direction) {
            float limit = gap * (.25f + missing * .075f);
            PrintedSlurContours.RawBand best = null;
            for (var band : bands.get(i)) {
                float distance = Math.abs(mid(band) - prior);
                if (distance >= limit) continue;
                limit = distance;
                best = band;
            }
            if (best == null) {
                if (++missing > 3) break;
                continue;
            }
            selected[i] = best;
            prior = mid(best);
            missing = 0;
        }
    }

    private static boolean owns(PrintedSlurContours.Bow bow, float x1, float y1, float x2, float y2, float gap) {
        if (bow == null || bow.above() || bow.rmsInGaps() > .105f
                || bow.bendInGaps() < .38f || bow.bendInGaps() > 1.50f) return false;
        float first = bow.start().y() - y1, last = bow.end().y() - y2;
        return Math.abs(bow.start().x() - x1) <= gap * .45f && Math.abs(bow.end().x() - x2) <= gap * .49f
                && first >= gap * .87f && first <= gap * 2.40f && last >= gap * .87f && last <= gap * 2.55f;
    }

    private static float mid(PrintedSlurContours.RawBand band) {
        return (band.first() + band.last()) * .5f;
    }

    private static float headX(MeasureRegion bar, ScoreNoteEvent note, int width) {
        return (bar.left() + note.positionInMeasure() * (bar.right() - bar.left())) * width;
    }
}
