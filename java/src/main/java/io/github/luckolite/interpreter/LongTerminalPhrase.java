// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/** Recovers a broad detached bow from a proved upstem to the final upper-staff attack. */
final class LongTerminalPhrase {
    private LongTerminalPhrase() {}

    static ScoreSlurSource append(ScoreSlurSource source, ScorePageInterpretation score, int page,
            List<PrintedSlurPageCapture.Frame<PrintedSlurOwners.Head>> frames,
            byte[] raw, byte[] ready, int width, int height, Set<PrintedSlurOwners.Tie> ties) {
        var measures = score.measures();
        var notes = score.notes();
        int last = measures.size() - 1;
        if (last < 1 || raw == null || ready == null || raw == ready
                || raw.length != (long) width * height || ready.length != raw.length) return source;
        var before = measures.get(last - 1);
        var terminal = measures.get(last);
        if (before.right() > terminal.left() || Math.abs(before.top() - terminal.top()) * height > 6)
            return source;
        for (var frame : frames) {
            var staff = frame.heads().stream().filter(h -> h.staffIndex() == 0 && h.staffCount() == 2
                            && notes.get(h.owner()).measureIndex() >= last - 1)
                    .sorted(Comparator.comparingDouble(PrintedSlurOwners.Head::x)).toList();
            if (staff.size() < 6) continue;
            var end = staff.get(staff.size() - 1);
            var previous = staff.get(staff.size() - 2);
            var lastNote = notes.get(end.owner());
            var track = frame.track();
            float[] finish = track.at(end.x());
            float gap = finish[1];
            if (gap < 10 || gap > 26 || end.grace()
                    || lastNote.kind() != ScoreNoteEvent.Kind.PITCHED || lastNote.measureIndex() != last
                    || lastNote.stemDirection() != -1 || end.attack() <= previous.attack()
                    || end.x() - previous.x() < gap * .85f) continue;
            if (!terminalStaff(raw, ready, width, height, end, finish)) continue;
            int left = Math.max(frame.left(), Math.round(before.left() * width));
            int right = Math.min(frame.right(), Math.round(terminal.right() * width));
            int top = Math.max(frame.top(), Math.round(finish[0] - gap * 8.75f));
            int bottom = Math.min(frame.bottom(), Math.round(finish[0] - gap * 4.1f));
            if (right - left < gap * 16 || right - left > gap * 40 || top >= bottom) continue;
            var a = contour(raw, width, height, left, top, right, bottom, track, end, gap);
            var b = contour(ready, width, height, left, top, right, bottom, track, end, gap);
            if (!agree(a, b, gap)
                    || !PrintedSlurOwners.headBody(raw, width, height, end, gap)
                    || !PrintedSlurOwners.headBody(ready, width, height, end, gap)) continue;
            var start = entrance(staff, notes, last - 1, a, b, raw, ready, width, height, gap);
            if (start == null || ties.contains(new PrintedSlurOwners.Tie(start.owner(), end.owner()))
                    || java.util.stream.Stream.concat(source.spans().stream(), source.candidates().stream())
                            .anyMatch(s -> s.start().pageIndex() == page && s.end().pageIndex() == page
                                    && s.placement() == ScoreSlurSpan.Placement.ABOVE
                                    && (s.start().noteIndex() == start.owner() || s.end().noteIndex() == end.owner())))
                continue;
            var span = PrintedSlurOwners.geometryBinding("printed-page-" + page + "-terminal-phrase-"
                    + start.owner() + "-" + end.owner(), page, b, start, end, width, height).span().orElseThrow();
            var spans = new ArrayList<>(source.spans());
            spans.add(span);
            return ScoreSlurSource.capture(spans, source.candidates(),
                    List.of(new ScoreSlurPages.Page(page, notes.size())));
        }
        return source;
    }

    /** A broad descending phrase can retain only faint fragments beside its first note. */
    static ScoreSlurSource appendFadedEntrance(ScoreSlurSource source, ScorePageInterpretation score, int page,
            List<? extends PrintedSlurOwners.Location> heads, List<PlayingTechniqueDetector.Staff> staffs,
            byte[] raw, byte[] ready, int width, int height, Set<PrintedSlurOwners.Tie> ties) {
        if (raw == null || ready == null || raw == ready || raw.length != (long) width * height
                || ready.length != raw.length) return source;
        var notes = score.notes();
        var measures = score.measures();
        var upper = heads.stream().filter(h -> h.staffIndex() == 0 && h.staffCount() == 2 && !h.grace()).toList();
        long work = 2_400_000;
        for (int i = 0; i < upper.size(); i++) {
            var first = upper.get(i);
            var a = notes.get(first.owner());
            if (!beamedPhraseHead(a) || a.staffStep() < 10 || a.positionInMeasure() > .44f
                    || a.measureIndex() + 1 >= measures.size()) continue;
            var bar = measures.get(a.measureIndex());
            float gap = upperStaffGap(staffs, bar, height);
            if (gap == 0) continue;
            for (int j = i + 7; j < upper.size() && j <= i + 14; j++) {
                var last = upper.get(j);
                var b = notes.get(last.owner());
                if (b.measureIndex() > a.measureIndex() + 1) break;
                float span = last.x() - first.x(), fall = last.y() - first.y();
                if (!beamedPhraseHead(b) || b.measureIndex() != a.measureIndex() + 1 || b.positionInMeasure() < .48f
                        || a.staffStep() - b.staffStep() < 4 || b.tiedFromPrevious()
                        || span < gap * 15 || span > gap * 24 || fall < gap * 2.4f || fall > gap * 5.1f
                        || ties.contains(new PrintedSlurOwners.Tie(first.owner(), last.owner()))) continue;
                int left = Math.round(first.x() - gap * .5f), right = Math.round(last.x() + gap * .65f);
                int top = Math.round(first.y() - gap * 2.85f), bottom = Math.round(last.y() - gap * 1.35f);
                if (left < 0 || right >= width || top < 0 || bottom >= height || bottom <= top) continue;
                work -= 2L * (right - left + 1) * (bottom - top + 1);
                if (work < 0) return source;
                var track = InclinedStaffSlurs.refit(raw, ready, width, height, first, last, a, b, gap);
                if (track == null) track = refitBeyondPhrase(raw, ready, width, height, first, last, a, b, gap);
                if (track == null) continue;
                var original = fadedBow(raw, width, height, left, top, right, bottom, first, last, gap, track, 205);
                if (original == null) continue;
                var prepared = fadedBow(ready, width, height, left, top, right, bottom, first, last, gap, track, 193);
                if (!OuterRuleSlurInk.sameStroke(original, prepared)
                        || !ownsFadedTip(original.start(), first, upper, raw, ready, width, height, gap)
                        || !ownsFadedTip(original.end(), last, upper, raw, ready, width, height, gap))
                    continue;
                if (java.util.stream.Stream.concat(source.spans().stream(), source.candidates().stream())
                        .anyMatch(s -> s.start().pageIndex() == page && s.end().pageIndex() == page
                                && s.placement() == ScoreSlurSpan.Placement.ABOVE
                                && (s.start().noteIndex() == first.owner() || s.end().noteIndex() == last.owner())))
                    continue;
                var binding = PrintedSlurOwners.geometryBinding("printed-page-" + page + "-faded-entrance-"
                        + first.owner() + "-" + last.owner(), page, original, first, last, width, height);
                var spans = new ArrayList<>(source.spans());
                var candidates = new ArrayList<>(source.candidates());
                if (first instanceof PrintedSlurOwners.Head start && last instanceof PrintedSlurOwners.Head end
                        && start.soundingPitch() >= 0 && end.soundingPitch() >= 0) {
                    var resolved = PrintedSlurOwners.resolveBinding(binding, List.of(start, end), ties).span();
                    if (resolved.isEmpty()) continue;
                    spans.add(resolved.orElseThrow());
                } else candidates.add(binding.span().orElseThrow());
                return ScoreSlurSource.capture(spans, candidates,
                        List.of(new ScoreSlurPages.Page(page, notes.size())));
            }
        }
        return source;
    }

    /** An upper phrase can bridge two beam groups or continue at the opposite system edge. */
    static ScoreSlurSource appendAcrossBars(ScoreSlurSource source, List<ScoreNoteEvent> notes,
            List<MeasureRegion> measures, int page, List<PrintedSlurOwners.Head> heads,
            List<PlayingTechniqueDetector.Staff> staffs, byte[] raw, byte[] ready,
            int width, int height, Set<PrintedSlurOwners.Tie> ties) {
        if (raw == null || ready == null || raw == ready || raw.length != (long) width * height
                || ready.length != raw.length) return source;
        var groups = new java.util.TreeMap<Integer, List<PrintedSlurOwners.Head>>();
        for (var h : heads)
            if (!h.grace() && h.staffIndex() == 0 && h.staffCount() == 2)
                groups.computeIfAbsent(notes.get(h.owner()).measureIndex(), k -> new ArrayList<>()).add(h);
        var spans = new ArrayList<>(source.spans());
        long remaining = 2_000_000;
        for (var entry : groups.entrySet()) {
            int index = entry.getKey();
            var left = entry.getValue();
            var right = groups.get(index + 1);
            if (right == null || index + 1 >= measures.size()) continue;
            var firstBar = measures.get(index);
            var lastBar = measures.get(index + 1);
            boolean wrap = lastBar.top() >= firstBar.bottom() && lastBar.right() < firstBar.left();
            if (!wrap && (firstBar.right() > lastBar.left()
                    || Math.abs(firstBar.top() - lastBar.top()) * height > 12)) continue;
            if (!beamGroup(left, notes, wrap ? -1 : 1) || !beamGroup(right, notes, -1)) continue;
            var first = left.get(0);
            var last = right.get(right.size() - 1);
            if (first.owner() >= last.owner() || first.voice() != last.voice()
                    || first.soundingPitch() < 0 || last.soundingPitch() < 0
                    || first.soundingPitch() == last.soundingPitch()
                    || ties.contains(new PrintedSlurOwners.Tie(first.owner(), last.owner()))
                    || java.util.stream.Stream.concat(spans.stream(), source.candidates().stream())
                            .anyMatch(s -> s.start().pageIndex() == page && s.end().pageIndex() == page
                                    && s.placement() == ScoreSlurSpan.Placement.ABOVE
                                    && (s.start().noteIndex() == first.owner() || s.end().noteIndex() == last.owner())))
                continue;
            float gap = upperStaffGap(staffs, firstBar, height);
            float nextGap = upperStaffGap(staffs, lastBar, height);
            if (gap == 0 || nextGap == 0 || Math.abs(gap - nextGap) > gap * .18f) continue;
            remaining -= (long) (2 * (firstBar.right() - firstBar.left()
                    + lastBar.right() - lastBar.left()) * width * 7 * Math.max(gap, nextGap));
            if (remaining < 0) break;
            var evidence = new ArrayList<ScoreSlurSpan.ArcEvidence>();
            if (wrap) {
                var outgoing = pairedArch(raw, ready, width, height, notes,
                        first, left.get(left.size() - 1), gap, false, true);
                var incoming = pairedArch(raw, ready, width, height, notes,
                        right.get(0), last, nextGap, true, false);
                if (outgoing == null || incoming == null
                        || Math.abs(outgoing.end().x() - firstBar.right() * width) > gap * .62f
                        || Math.abs(incoming.start().x() - lastBar.left() * width) > nextGap * .62f) continue;
                evidence.add(archEvidence(page, outgoing, width, height));
                evidence.add(archEvidence(page, incoming, width, height));
            } else {
                var arch = pairedArch(raw, ready, width, height, notes, first, last, gap, false, false);
                if (arch == null) continue;
                evidence.add(archEvidence(page, arch, width, height));
            }
            spans.add(new ScoreSlurPages.Span("printed-joined-beams:" + page + ":" + first.owner(),
                    new ScoreSlurPages.Anchor(page, first.owner()), new ScoreSlurPages.Anchor(page, last.owner()),
                    ScoreSlurSpan.Placement.ABOVE, ScoreSlurSpan.LineType.SOLID, evidence));
        }
        return spans.size() == source.spans().size() ? source
                : ScoreSlurSource.capture(spans, source.candidates(), List.of(new ScoreSlurPages.Page(page, notes.size())));
    }

    private static boolean beamGroup(List<PrintedSlurOwners.Head> heads, List<ScoreNoteEvent> notes,
            int direction) {
        if (heads.size() < 4 || heads.size() > 9) return false;
        PrintedSlurOwners.Head prior = null;
        for (var h : heads) {
            var n = notes.get(h.owner());
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.crossStaffBeam() || n.tiedFromPrevious() || n.beamCount() < 1
                    || n.stemDirection() != direction
                    || prior != null && (h.x() <= prior.x() || h.attack() <= prior.attack()
                            || h.voice() != prior.voice())) return false;
            prior = h;
        }
        return true;
    }

    private static ScoreSlurSpan.ArcEvidence archEvidence(int page, PrintedSlurContours.Bow bow,
            int width, int height) {
        return new ScoreSlurSpan.ArcEvidence(page, bow.start().x() / (float) width, bow.start().y() / height,
                bow.end().x() / (float) width, bow.end().y() / height);
    }

    private static PrintedSlurContours.Bow pairedArch(byte[] raw, byte[] ready, int width, int height,
            List<ScoreNoteEvent> notes, PrintedSlurOwners.Head a, PrintedSlurOwners.Head b,
            float gap, boolean incoming, boolean outgoing) {
        float span = (b.x() - a.x()) / gap;
        if (span < 5 || span > 30
                || !PrintedSlurOwners.headBody(raw, width, height, a, gap)
                || !PrintedSlurOwners.headBody(ready, width, height, a, gap)
                || !PrintedSlurOwners.headBody(raw, width, height, b, gap)
                || !PrintedSlurOwners.headBody(ready, width, height, b, gap)) return null;
        float rule = Math.min(a.y() + (notes.get(a.owner()).staffStep() - 8) * gap * .5f,
                b.y() + (notes.get(b.owner()).staffStep() - 8) * gap * .5f);
        int left = Math.max(0, Math.round(a.x() - gap * 3));
        int right = Math.min(width - 1, Math.round(b.x() + gap * 2));
        int top = Math.max(0, Math.round(rule - gap * 5));
        int bottom = Math.min(height - 1, Math.round(rule - gap * .32f));
        if (top >= bottom || left >= right) return null;
        var original = groupArch(raw, width, height, left, top, right, bottom, gap, a, b, incoming, outgoing);
        if (original == null) return null;
        var prepared = groupArch(ready, width, height, left, top, right, bottom, gap, a, b, incoming, outgoing);
        return agree(original, prepared, gap) ? original : null;
    }

    private static PrintedSlurContours.Bow groupArch(byte[] ink, int width, int height, int left, int top,
            int right, int bottom, float gap, PrintedSlurOwners.Head a, PrintedSlurOwners.Head b,
            boolean incoming, boolean outgoing) {
        var graph = RawNumeralComponents.captureLongWindow(ink, width, height, left, top, right, bottom, 165);
        PrintedSlurContours.Bow found = null;
        for (var part : graph.components()) {
            float start = (part.left - a.x()) / gap, end = (part.right - b.x()) / gap;
            if (part.left <= left || part.right >= right || part.top <= top
                    || part.bottom >= bottom && !outgoing
                    || (incoming ? start < -2.7f || start > -.65f : Math.abs(start) > .85f)
                    || (outgoing ? end < .60f || end > 1.85f : Math.abs(end) > .85f)) continue;
            int size = part.right - part.left + 1;
            int[] first = new int[size], last = new int[size], count = new int[size];
            Arrays.fill(first, height);
            for (int i = 0; i < part.size(); i++) {
                int p = part.pixel(i), col = p % width - part.left;
                first[col] = Math.min(first[col], p / width);
                last[col] = Math.max(last[col], p / width);
                count[col]++;
            }
            var points = new ArrayList<PrintedSlurContours.Point>(size);
            double[][] matrix = new double[3][4];
            for (int x = 0; x < size; x++) {
                if (count[x] == 0 || count[x] != last[x] - first[x] + 1 || count[x] > gap * .35f) break;
                float y = (first[x] + last[x]) * .5f;
                points.add(new PrintedSlurContours.Point(part.left + x, y));
                double t = 2.0 * x / (size - 1) - 1;
                PrintedContourGeometry.accumulate(matrix, new double[] {1, t, t * t}, y);
            }
            if (points.size() != size) continue;
            var fit = PrintedContourGeometry.solve(matrix);
            if (fit == null || fit[2] < gap * .65f || fit[2] > gap * 3.2f || Math.abs(fit[1]) > fit[2]) continue;
            double loss = 0;
            for (int x = 0; x < size; x++) {
                double t = 2.0 * x / (size - 1) - 1;
                double error = points.get(x).y() - fit[0] - t * (fit[1] + t * fit[2]);
                loss += error * error;
            }
            float rms = (float) Math.sqrt(loss / size) / gap;
            if (rms > .11f || points.get(0).y() - part.top < gap * .45f
                    || points.get(size - 1).y() - part.top < gap * .45f) continue;
            if (found != null) return null;
            found = new PrintedSlurContours.Bow(points, true, (float) fit[2] / gap, rms);
        }
        return found;
    }

    private static boolean beamedPhraseHead(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && note.beamCount() > 0 && !note.crossStaffBeam() && note.stemDirection() <= 0;
    }

    private static float upperStaffGap(List<PlayingTechniqueDetector.Staff> staffs, MeasureRegion bar, int height) {
        float gap = 0;
        for (var staff : staffs) {
            float center = (staff.top() + staff.bottom()) * .5f / height;
            if (staff.count() != 2 || staff.index() != 0 || center < bar.top() || center > bar.bottom()) continue;
            if (gap != 0 || staff.gap() < 14 || staff.gap() > 27) return 0;
            gap = staff.gap();
        }
        return gap;
    }

    /** Dense beams can hide the inner rules; prove the five rules outside both endpoints. */
    private static StaffPitchTrack refitBeyondPhrase(byte[] raw, byte[] ready, int width, int height,
            PrintedSlurOwners.Location first, PrintedSlurOwners.Location last,
            ScoreNoteEvent a, ScoreNoteEvent b, float gap) {
        float from = first.y() + a.staffStep() * gap * .5f;
        float to = last.y() + b.staffStep() * gap * .5f;
        float slope = (to - from) / (last.x() - first.x());
        var left = outsidePhraseRules(raw, ready, width, height, first.x(), from, gap, slope, -1);
        var right = outsidePhraseRules(raw, ready, width, height, last.x(), to, gap, slope, 1);
        if (left == null || right == null) return null;
        float incline = (right[1] - left[1]) / (right[0] - left[0]);
        if (Math.abs(incline - slope) > .028f || Math.abs(left[2] - right[2]) > gap * .07f) return null;
        var track = StaffPitchTrack.fromVerifiedSamples(List.of(left, right));
        var start = track.at(first.x());
        var end = track.at(last.x());
        return Math.abs(first.y() + a.staffStep() * start[1] * .5f - start[0]) <= gap * .28f
                && Math.abs(last.y() + b.staffStep() * end[1] * .5f - end[0]) <= gap * .28f ? track : null;
    }

    private static float[] outsidePhraseRules(byte[] raw, byte[] ready, int width, int height,
            float headX, float floor, float gap, float slope, int side) {
        for (int distance = Math.round(gap * .8f); distance <= Math.round(gap * 5); distance++) {
            float x = headX + side * distance, hint = floor + side * distance * slope;
            if (x < 0 || x >= width) break;
            var a = PrintedDirectionStaff.printedRules(raw, width, height, x, hint, gap);
            if (a == null || Math.abs(a[0] - hint) > gap * .47f || Math.abs(a[1] - gap) > gap * .08f)
                continue;
            var b = PrintedDirectionStaff.printedRules(ready, width, height, x, hint, gap);
            if (b != null && Math.abs(a[0] - b[0]) <= gap * .18f && Math.abs(a[1] - b[1]) <= gap * .08f)
                return new float[] {x, (a[0] + b[0]) * .5f, (a[1] + b[1]) * .5f};
        }
        return null;
    }

    private static PrintedSlurContours.Bow fadedBow(byte[] ink, int width, int height, int left, int top,
            int right, int bottom, PrintedSlurOwners.Location first, PrintedSlurOwners.Location last,
            float gap, StaffPitchTrack track, int threshold) {
        var graph = RawNumeralComponents.captureLongWindow(ink, width, height, left, top, right, bottom, threshold);
        PrintedSlurContours.Bow bow = null;
        for (var core : graph.components()) {
            if (core.left <= left || core.right >= right || core.top <= top || core.bottom >= bottom
                    || core.right - core.left < (last.x() - first.x()) * .84f
                    || core.left - first.x() < gap * 1.0f || core.left - first.x() > gap * 2.1f
                    || Math.abs(last.x() - core.right) > gap * .51f) continue;
            var columns = DetachedLedgerSlurComponents.columns(core, width, gap * 1.36f, 0, 0);
            if (columns.isEmpty()) continue;
            var shoulder = fadedShoulder(ink, width, height, first, columns.get(0), gap);
            if (shoulder.size() < gap * .68f) continue;
            shoulder.addAll(columns);
            var fit = PrintedSlurContours.fitPixelCells(shoulder, track);
            if (fit == null || !fit.above() || fit.rmsInGaps() > .085f
                    || fit.bendInGaps() < 1.2f || fit.bendInGaps() > 2.8f) continue;
            if (bow != null) return null;
            bow = fit;
        }
        return bow;
    }

    private static ArrayList<PrintedSlurContours.ForeignRun> fadedShoulder(byte[] ink, int width, int height,
            PrintedSlurOwners.Location first, PrintedSlurContours.ForeignRun core, float gap) {
        var cells = new ArrayList<PrintedSlurContours.ForeignRun>();
        var rim = core.members().get(0);
        float center = (rim.first() + rim.last()) * .5f;
        int reach = Math.round(gap * .17f), flank = Math.round(gap * .31f);
        for (int x = Math.round(first.x() - gap * .16f); x < core.x(); x++) {
            int y = Math.round(center + (core.x() - x) * .25f), best = 219, row = -1;
            for (int at = Math.max(flank, y - reach); at <= Math.min(height - 1 - flank, y + reach); at++) {
                int value = ink[at * width + x] & 255;
                int above = ink[(at - flank) * width + x] & 255;
                int below = ink[(at + flank) * width + x] & 255;
                if (value < best && Math.min(above, below) - value >= 11) {
                    best = value;
                    row = at;
                }
            }
            if (row >= 0) cells.add(new PrintedSlurContours.ForeignRun(x,
                    List.of(new PrintedSlurContours.RawBand(row, row))));
        }
        return cells;
    }

    private static boolean ownsFadedTip(PrintedSlurContours.Point tip, PrintedSlurOwners.Location head,
            List<? extends PrintedSlurOwners.Location> lane, byte[] raw, byte[] ready, int width, int height, float gap) {
        if (Math.abs(tip.x() - head.x()) > gap * .51f || head.y() - tip.y() < gap * .84f
                || head.y() - tip.y() > gap * 2.5f
                || !PrintedSlurOwners.headBody(raw, width, height, head, gap)
                || !PrintedSlurOwners.headBody(ready, width, height, head, gap)) return false;
        return lane.stream().noneMatch(other -> other.owner() != head.owner()
                && Math.abs(tip.x() - other.x()) <= gap * .51f && other.y() - tip.y() >= gap * .84f
                && other.y() - tip.y() <= gap * 2.5f);
    }

    private static boolean terminalStaff(byte[] raw, byte[] ready, int width, int height,
            PrintedSlurOwners.Head end, float[] frame) {
        float gap = frame[1];
        for (float offset : new float[] {0, -.60f, .60f, -1.15f, 1.15f}) {
            float x = end.x() + offset * gap;
            var a = PrintedDirectionStaff.printedRules(raw, width, height, x, frame[0], gap);
            var b = PrintedDirectionStaff.printedRules(ready, width, height, x, frame[0], gap);
            if (a != null && b != null && Math.abs(a[0] - b[0]) <= gap * .20f
                    && Math.abs(a[1] - b[1]) <= gap * .10f) return true;
        }
        return false;
    }

    private static PrintedSlurContours.Bow contour(byte[] ink, int width, int height,
            int left, int top, int right, int bottom, StaffPitchTrack track,
            PrintedSlurOwners.Head end, float gap) {
        var graph = RawNumeralComponents.captureLongWindow(ink, width, height, left, top, right, bottom, 160);
        PrintedSlurContours.Bow found = null;
        for (var component : graph.components()) {
            int count = component.right - component.left + 1;
            float reach = component.right - end.x();
            if (count < gap * 16 || count > gap * 31 || component.left <= left || component.right >= right
                    || component.top <= top || component.bottom >= bottom
                    || reach < gap * .38f || reach > gap * 1.55f) continue;
            int[] low = new int[count], high = new int[count], mass = new int[count];
            Arrays.fill(low, height);
            for (int i = 0; i < component.size(); i++) {
                int pixel = component.pixel(i), x = pixel % width - component.left, y = pixel / width;
                low[x] = Math.min(low[x], y);
                high[x] = Math.max(high[x], y);
                mass[x]++;
            }
            var cells = new ArrayList<PrintedSlurContours.ForeignRun>(count);
            for (int x = 0; x < count; x++) {
                if (mass[x] != high[x] - low[x] + 1 || mass[x] < 1 || mass[x] > gap * .64f) break;
                cells.add(new PrintedSlurContours.ForeignRun(component.left + x,
                        List.of(new PrintedSlurContours.RawBand(low[x], high[x]))));
            }
            if (cells.size() != count) continue;
            var bow = PrintedSlurContours.fitPixelCells(cells, track);
            if (bow == null || !bow.above() || bow.bendInGaps() < 1.3f || bow.bendInGaps() > 3.8f
                    || bow.rmsInGaps() > .11f || end.y() - bow.end().y() < gap * .85f
                    || end.y() - bow.end().y() > gap * 2.5f) continue;
            if (found != null) return null;
            found = bow;
        }
        return found;
    }

    private static boolean agree(PrintedSlurContours.Bow a, PrintedSlurContours.Bow b, float gap) {
        if (a == null || b == null || Math.abs(a.start().x() - b.start().x()) > gap * .55f
                || Math.abs(a.end().x() - b.end().x()) > gap * .55f
                || Math.abs(a.start().y() - b.start().y()) > gap * .32f
                || Math.abs(a.end().y() - b.end().y()) > gap * .32f
                || Math.abs(a.bendInGaps() - b.bendInGaps()) > .25f) return false;
        int left = Math.max(a.start().x(), b.start().x()), right = Math.min(a.end().x(), b.end().x());
        for (int x = left; x <= right; x++)
            if (Math.abs(a.points().get(x - a.start().x()).y() - b.points().get(x - b.start().x()).y())
                    > gap * .30f) return false;
        return true;
    }

    private static PrintedSlurOwners.Head entrance(List<PrintedSlurOwners.Head> heads,
            List<ScoreNoteEvent> notes, int before, PrintedSlurContours.Bow a, PrintedSlurContours.Bow b,
            byte[] raw, byte[] ready, int width, int height, float gap) {
        PrintedSlurOwners.Head owner = null;
        for (var head : heads) {
            var note = notes.get(head.owner());
            float offset = head.x() - a.start().x();
            if (note.measureIndex() != before || note.stemDirection() != 1 || note.beamCount() < 1
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED || head.grace()
                    || offset < -gap || offset > gap * .45f
                    || !underTip(raw, width, height, gap, head, a.start(), 150)
                    || !underTip(ready, width, height, gap, head, b.start(), 185)) continue;
            if (owner != null) return null;
            owner = head;
        }
        return owner;
    }

    private static boolean underTip(byte[] gray, int width, int height, float gap,
            PrintedSlurOwners.Head head, PrintedSlurContours.Point tip, int inkLimit) {
        if (!PrintedSlurOwners.headBody(gray, width, height, head, gap)) return false;
        var stem = PairedTremoloInk.stem(gray, width, height, head.x(), head.y(), gap, 1, inkLimit);
        if (stem == null || Math.abs(stem.x() - tip.x()) > gap * .50f) return false;
        float clearance = stem.endY() - tip.y();
        return clearance >= gap * .45f && clearance <= gap * 3.6f;
    }
}
