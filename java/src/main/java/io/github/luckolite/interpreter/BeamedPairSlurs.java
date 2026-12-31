// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/** Reads complete slurs on the side opposite a short, evenly spaced printed beam group. */
final class BeamedPairSlurs {
    private static final int INK_LIMIT = 150;

    private BeamedPairSlurs() {}

    static ScoreSlurSource append(ScoreSlurSource source, ScorePageInterpretation score, int page,
            List<PrintedSlurOwners.Head> heads,
            List<PrintedSlurPageCapture.Frame<PrintedSlurOwners.Head>> frames,
            byte[] original, byte[] prepared, byte[] labels, int width, int height,
            Set<PrintedSlurOwners.Tie> ties) {
        if (original == null || prepared == null || original == prepared || labels == null
                || original.length != (long) width * height || prepared.length != original.length
                || labels.length != original.length) return source;
        var spans = new ArrayList<>(source.spans());
        var pending = new ArrayList<>(source.candidates());
        var notes = score.notes();
        long remaining = 400_000;
        long upperPairRemaining = 100_000;
        int refits = 20, upperPairRefits = 8;
        for (int i = 0; i + 1 < heads.size(); i++) {
            var a = heads.get(i);
            var first = notes.get(a.owner());
            boolean above = first.stemDirection() == -1;
            boolean upperPair = above && first.beamCount() == 1;
            int distance = above && !upperPair ? 2 : 1;
            if (i + distance >= heads.size() || !owner(a, first, above, upperPair)) continue;
            var b = heads.get(i + distance);
            var last = notes.get(b.owner());
            if (!owner(b, last, above, upperPair) || first.measureIndex() != last.measureIndex()
                    || b.owner() != a.owner() + distance || a.voice() != b.voice() || a.attack() >= b.attack()
                    || b.soundingPitch() == a.soundingPitch() || last.tiedFromPrevious()
                    || ties.contains(new PrintedSlurOwners.Tie(a.owner(), b.owner()))
                    || spans.stream().anyMatch(s -> s.start().pageIndex() == page
                            && s.start().noteIndex() == a.owner())) continue;
            int rise = last.staffStep() - first.staffStep();
            if (upperPair) {
                if (first.staffStep() < 2 || first.staffStep() > 4 || rise != 2) continue;
            } else if (above ? !monotone(notes, a, heads.get(i + 1), b, rise)
                    : Math.abs(rise) < 2 || Math.abs(rise) > 5) continue;

            var track = tracksFor(frames, a, b);
            var bar = score.measures().get(first.measureIndex());
            float gap = track == null
                    ? (bar.bottom() - bar.top()) * height / 8.5f : track.at(a.x())[1];
            float span = (b.x() - a.x()) / gap;
            if (gap < 11 || gap > 19 || (above && !upperPair
                    ? span < 6.6f || span > 10.6f : span < 3.15f || span > 4.25f))
                continue;
            float floorA = a.y() + first.staffStep() * gap * .5f;
            float floorB = b.y() + last.staffStep() * gap * .5f;
            int left = Math.round(a.x() - gap * .62f), right = Math.round(b.x() + gap * .62f);
            int top = Math.round(Math.min(a.y(), b.y()) - gap * (above ? 4.3f : .3f));
            int bottom = Math.round(Math.max(a.y(), b.y()) + gap * (above ? .22f : 2.65f));
            if (left < 0 || right >= width || top < 0 || bottom >= height || top >= bottom) continue;
            int w = right - left + 1, h = bottom - top + 1;
            long area = 2L * w * h;
            if (upperPair) {
                if (area > upperPairRemaining || upperPairRefits == 0) continue;
                upperPairRemaining -= area;
                upperPairRefits--;
            } else {
                remaining -= area;
                if (remaining < 0) return source;
            }
            if (track == null || upperPair) {
                if (!upperPair && refits-- == 0) return source;
                track = localRules(original, prepared, width, height, a.x(), b.x(), floorA, floorB, gap);
                if (track == null) continue;
            }
            if (Math.abs(track.at(a.x())[0] - floorA) > gap * .4f
                    || Math.abs(track.at(b.x())[0] - floorB) > gap * .4f) continue;
            if (upperPair && !pairedHeadBodies(original, prepared, width, height, a, b, gap))
                continue;
            var raw = upperPair ? readUpperPair(original, labels, width, left, top, w, h, track, a, b, gap)
                    : read(original, labels, width, left, top, w, h, track, a, b, gap, above);
            if (raw == null) continue;
            var ready = upperPair ? readUpperPair(prepared, labels, width, left, top, w, h, track, a, b, gap)
                    : read(prepared, labels, width, left, top, w, h, track, a, b, gap, above);
            if (!OuterRuleSlurInk.sameStroke(raw, ready)) continue;
            var lane = heads.subList(Math.max(0, i - 2), Math.min(heads.size(), i + distance + 3));
            String id = "printed-page-" + page + "-masked-beamed-arc-" + a.owner();
            var rawOwned = PrintedSlurOwners.resolve(id, page, raw, lane, ties, original, width, height, track)
                    .span().orElse(null);
            var readyOwned = PrintedSlurOwners.resolve(id, page, ready, lane, ties, prepared, width, height, track)
                    .span().orElse(null);
            if (!connects(rawOwned, page, a, b) || !connects(readyOwned, page, a, b)) continue;
            spans.add(rawOwned);
            pending.removeIf(s -> connects(s, page, a, b));
        }
        appendDescendingPairs(page, notes, heads, frames, original, prepared, width, height, ties, spans, pending);
        return spans.size() == source.spans().size() ? source : ScoreSlurSource.capture(
                spans, pending, List.of(new ScoreSlurPages.Page(page, notes.size())));
    }

    /** Read the same outer-to-inner curve when other staves interleave the head roster. */
    static ScoreSlurSource appendGroupedDescendingPairs(ScoreSlurSource source, List<ScoreNoteEvent> notes,
            int page, List<? extends PrintedSlurPageCapture.Frame<? extends PrintedSlurOwners.Location>> frames,
            byte[] original, byte[] prepared, int width, int height) {
        if (original == null || original.length != prepared.length) return source;
        var pending = new ArrayList<>(source.candidates());
        int remaining = 24;
        for (var frame : frames) {
            var heads = frame.heads().stream().sorted(Comparator.comparingDouble(PrintedSlurOwners.Location::x)).toList();
            for (int i = 1; i < heads.size(); i++) {
                var a = heads.get(i - 1);
                var b = heads.get(i);
                var first = notes.get(a.owner());
                var last = notes.get(b.owner());
                // Before key context is available, keep the visible arc for pitch classification.
                if (remaining > 0 && last.tiedFromPrevious() && last.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        && first.staffStep() == last.staffStep() && first.measureIndex() == last.measureIndex()
                        && first.staffIndex() == last.staffIndex() && first.staffCount() == last.staffCount()
                        && first.beamCount() >= 2 && first.beamCount() == last.beamCount()
                        && first.stemDirection() != 0 && first.stemDirection() == last.stemDirection()
                        && first.kind() == ScoreNoteEvent.Kind.PITCHED && last.kind() == first.kind()
                        && !a.grace() && !b.grace() && frame.track().verified()
                        && source.spans().stream().noneMatch(s -> connects(s, page, a, b))
                        && pending.stream().noneMatch(s -> connects(s, page, a, b))) {
                    remaining--;
                    float space = frame.track().at(a.x())[1];
                    int side = first.stemDirection();
                    var evidence = alteredUnisonArc(original, prepared, width, height, a.x(), a.y(),
                            b.x(), b.y(), space, side, page);
                    if (evidence != null)
                        pending.add(new ScoreSlurPages.Span("printed-altered-arc:" + page + ":" + a.owner() + ":" + b.owner(),
                                new ScoreSlurPages.Anchor(page, a.owner()), new ScoreSlurPages.Anchor(page, b.owner()),
                                side < 0 ? ScoreSlurSpan.Placement.ABOVE : ScoreSlurSpan.Placement.BELOW,
                                ScoreSlurSpan.LineType.SOLID, List.of(evidence)));
                }
                if (!groupedDownstem(a, first) || !groupedDownstem(b, last)
                        || first.measureIndex() != last.measureIndex() || first.staffIndex() != last.staffIndex()
                        || first.staffCount() != last.staffCount() || first.staffStep() - last.staffStep() != 2
                        || last.tiedFromPrevious() || approachingChord(heads, i - 1, i, frame.track())) continue;
                float gap = frame.track().at(a.x())[1], span = (b.x() - a.x()) / gap;
                if (!frame.track().verified() || gap < 11 || gap > 19 || span < 6 || span > 7.6f
                        || source.spans().stream().anyMatch(s -> connects(s, page, a, b))
                        || pending.stream().anyMatch(s -> connects(s, page, a, b))) continue;
                if (remaining-- == 0)
                    return ScoreSlurSource.capture(source.spans(), pending, List.of(new ScoreSlurPages.Page(page, notes.size())));
                var track = localRules(original, prepared, width, height, a.x(), b.x(),
                        a.y() + first.staffStep() * gap * .5f, b.y() + last.staffStep() * gap * .5f, gap);
                if (track == null || !pairedHeadBodies(original, prepared, width, height, a, b, gap)) continue;
                var raw = readDescendingPair(original, width, height, track, a, b, gap);
                if (raw == null || !OuterRuleSlurInk.sameStroke(
                        raw, readDescendingPair(prepared, width, height, track, a, b, gap))) continue;
                String id = "printed-page-" + page + "-grouped-descending-arc-" + a.owner();
                pending.add(PrintedSlurOwners.geometryBinding(id, page, raw, a, b, width, height).span().orElseThrow());
            }
        }
        return pending.size() == source.candidates().size() ? source
                : ScoreSlurSource.capture(source.spans(), pending, List.of(new ScoreSlurPages.Page(page, notes.size())));
    }

    // Fit a thin bowed stroke in both planes. Allow the accidental to obscure
    // the centre, but require independent curved arms and white space inside.
    static ScoreSlurSpan.ArcEvidence alteredUnisonArc(byte[] raw, byte[] gray, int w, int h,
            float x0, float y0, float x1, float y1, float gap, int side, int page) {
        float span = x1 - x0;
        if (gap < 6 || gap > 48 || span < 2 * gap || span > 4 * gap
                || Math.abs(y1 - y0) > gap * .35f || x0 < 1 || x1 >= w - 1
                || Math.min(y0, y1) < gap * 2.5f || Math.max(y0, y1) >= h - gap * 2.5f || Math.abs(side) != 1) return null;
        int radius = Math.max(1, Math.round(gap * .1f));
        for (int base = Math.round(gap * .75f); base <= gap * 1.25f; base++) {
            for (int rise = Math.max(3, Math.round(gap * .42f)); rise <= gap * .9f; rise++) {
                int left = 0, right = 0, crown = 0;
                for (int i = 1; i < 16; i++) {
                    float t = i / 16f;
                    int x = Math.round(x0 + t * span);
                    int y = Math.round(y0 + t * (y1 - y0) + side * (base + rise * 4 * t * (1 - t)));
                    int center = y * w + x;
                    int inside = center - side * Math.round(gap * .43f) * w;
                    if ((raw[inside] & 255) < 175 || (gray[inside] & 255) < 175) continue;
                    int outside = center + side * Math.round(gap * .35f) * w;
                    if ((raw[outside] & 255) < 160 || (gray[outside] & 255) < 160) continue;
                    for (int dy = -radius; dy <= radius; dy++) {
                        int pixel = center + dy * w;
                        if ((raw[pixel] & 255) >= 155 || (gray[pixel] & 255) >= 155) continue;
                        if (i > 4 && i < 12 && ((raw[pixel] & 255) >= 112
                                || (gray[pixel] & 255) >= 112)) continue;
                        if (i <= 4) left++;
                        else if (i >= 12) right++;
                        else crown++;
                        break;
                    }
                }
                if (left == 4 && right == 4 && crown >= 2)
                    return new ScoreSlurSpan.ArcEvidence(page, x0 / w, (y0 + side * base) / h,
                            x1 / w, (y1 + side * base) / h);
            }
        }
        return null;
    }

    private static boolean groupedDownstem(PrintedSlurOwners.Location head, ScoreNoteEvent note) {
        return !head.grace() && head.staffCount() > 1 && note.kind() == ScoreNoteEvent.Kind.PITCHED
                && note.visualSize() == ScoreNoteEvent.VisualSize.FULL && !note.crossStaffBeam()
                && note.stemDirection() == -1 && note.beamCount() == 2
                && (note.articulations() & NoteArticulation.STACCATO) == 0;
    }

    private static boolean approachingChord(List<? extends PrintedSlurOwners.Location> heads,
            int first, int last, StaffPitchTrack track) {
        float a = heads.get(first).x(), b = heads.get(last).x();
        return first > 0 && a - heads.get(first - 1).x() < track.at(a)[1] * .65f
                || last + 1 < heads.size() && heads.get(last + 1).x() - b < track.at(b)[1] * .65f;
    }

    /** Recover only a complete off-rail contour above adjacent descending, double-beamed heads. */
    private static void appendDescendingPairs(int page, List<ScoreNoteEvent> notes,
            List<PrintedSlurOwners.Head> heads,
            List<PrintedSlurPageCapture.Frame<PrintedSlurOwners.Head>> frames,
            byte[] original, byte[] prepared, int width, int height, Set<PrintedSlurOwners.Tie> ties,
            List<ScoreSlurPages.Span> spans, List<ScoreSlurPages.Span> pending) {
        int remaining = 8;
        for (int i = 0; i + 1 < heads.size(); i++) {
            var a = heads.get(i);
            var b = heads.get(i + 1);
            var first = notes.get(a.owner());
            var last = notes.get(b.owner());
            if (!owner(a, first, true, false) || !owner(b, last, true, false)
                    || first.measureIndex() != last.measureIndex() || first.staffStep() - last.staffStep() != 2
                    || a.owner() + 1 != b.owner() || a.voice() != b.voice() || a.attack() >= b.attack()
                    || a.soundingPitch() <= b.soundingPitch() || last.tiedFromPrevious()
                    || spans.stream().anyMatch(s -> s.start().pageIndex() == page
                            && s.start().noteIndex() == a.owner())) continue;
            var frameTrack = tracksFor(frames, a, b);
            if (frameTrack == null) continue;
            float gap = frameTrack.at(a.x())[1], span = (b.x() - a.x()) / gap;
            if (gap < 11 || gap > 19 || span < 6f || span > 7.6f) continue;
            if (remaining-- == 0) break;
            float floorA = a.y() + first.staffStep() * gap * .5f;
            float floorB = b.y() + last.staffStep() * gap * .5f;
            var track = localRules(original, prepared, width, height, a.x(), b.x(), floorA, floorB, gap);
            if (track == null || !pairedHeadBodies(original, prepared, width, height, a, b, gap)) continue;
            var raw = readDescendingPair(original, width, height, track, a, b, gap);
            if (raw == null) continue;
            var ready = readDescendingPair(prepared, width, height, track, a, b, gap);
            if (!OuterRuleSlurInk.sameStroke(raw, ready)) continue;
            var lane = heads.subList(Math.max(0, i - 2), Math.min(heads.size(), i + 4));
            String id = "printed-page-" + page + "-descending-rail-arc-" + a.owner();
            var rawOwned = PrintedSlurOwners.resolve(id, page, raw, lane, ties, original, width, height, track)
                    .span().orElse(null);
            var readyOwned = PrintedSlurOwners.resolve(id, page, ready, lane, ties, prepared, width, height, track)
                    .span().orElse(null);
            if (!connects(rawOwned, page, a, b) || !connects(readyOwned, page, a, b)) continue;
            spans.add(rawOwned);
            pending.removeIf(s -> connects(s, page, a, b));
        }
    }

    static PrintedSlurContours.Bow readDescendingPair(byte[] ink, int width, int height,
            StaffPitchTrack track, PrintedSlurOwners.Location a, PrintedSlurOwners.Location b, float gap) {
        int left = Math.round(a.x() - gap * .25f), right = Math.round(b.x() + gap * .25f);
        if (left < 1 || right >= width - 1 || a.y() < gap * 3 || b.y() >= height) return null;
        var columns = new ArrayList<PrintedSlurContours.ForeignRun>();
        int crestInk = 0, tailInk = 0;
        for (int x = left; x <= right; x++) {
            var staff = track.at(x);
            float t = Math.max(0, Math.min(1, (x - a.x()) / (b.x() - a.x())));
            float chord = a.y() + (b.y() - a.y()) * t - gap * 1.22f;
            int low = Math.round(chord - gap * (.52f + 4 * t * (1 - t)));
            int high = Math.round(chord + gap * .30f);
            int first = high + 1, last = low - 1;
            for (int y = low; y <= high; y++) {
                if (onRule(staff, y) || (ink[y * width + x] & 255) > INK_LIMIT) continue;
                first = Math.min(first, y);
                last = y;
            }
            if (last < first) continue;
            if (last - first + 1 > gap * .65f) return null;
            if (!columns.isEmpty()) {
                var previous = columns.get(columns.size() - 1);
                if (x > previous.x() + 1
                        && !crossesPrintedRule(ink, width, height, track, previous, x, first, last, gap))
                    return null;
            }
            // The staff mask cannot supply a column or join unrelated dark bands across paper.
            for (int y = first; y <= last; y++)
                if ((ink[y * width + x] & 255) > INK_LIMIT) return null;
            if (first < staff[0] - 4 * staff[1] - gap * .08f) crestInk++;
            if (last > staff[0] - 3 * staff[1] + gap * .16f) tailInk++;
            columns.add(new PrintedSlurContours.ForeignRun(x,
                    List.of(new PrintedSlurContours.RawBand(first, last))));
        }
        if (crestInk < gap * .8f || tailInk < gap * .36f) return null;
        var bow = PrintedSlurContours.fitPixelCells(columns, track);
        if (bow == null || !bow.above() || bow.asymmetric() || bow.bendInGaps() < 1.25f
                || bow.bendInGaps() > 1.95f || bow.rmsInGaps() > .084f
                || Math.abs(bow.start().x() - a.x()) > gap * .48f
                || Math.abs(bow.end().x() - b.x()) > gap * .48f) return null;
        float start = topRuleDepth(bow.start(), track), end = topRuleDepth(bow.end(), track);
        return start >= gap * .40f && start <= gap * .92f
                && end >= gap * 1.35f && end <= gap * 2.04f ? bow : null;
    }

    /** Ignore a short rail occlusion only when both visible arms cross the same inked rule. */
    private static boolean crossesPrintedRule(byte[] gray, int width, int height, StaffPitchTrack track,
            PrintedSlurContours.ForeignRun previous, int x, int first, int last, float gap) {
        int left = previous.x(), missing = x - left - 1;
        if (missing > Math.max(1, Math.round(gap * .24f))) return false;
        var band = previous.members().get(0);
        float y0 = (band.first() + band.last()) * .5f;
        float y1 = (first + last) * .5f;
        float[] atLeft = track.at(left), atRight = track.at(x);
        for (int line = 0; line < 5; line++) {
            float from = y0 - (atLeft[0] - line * atLeft[1]);
            float to = y1 - (atRight[0] - line * atRight[1]);
            if (from * to >= 0 || Math.abs(from) > gap * .30f || Math.abs(to) > gap * .30f)
                continue;
            for (int column = left + 1; column < x; column++) {
                float[] at = track.at(column);
                int y = Math.round(at[0] - line * at[1]);
                if (y < 0 || y >= height || (gray[y * width + column] & 255) > 165) return false;
            }
            return true;
        }
        return false;
    }

    private static boolean onRule(float[] staff, int y) {
        for (int i = 0; i <= 4; i++)
            if (Math.abs(y - Math.round(staff[0] - i * staff[1])) <= 1) return true;
        return false;
    }

    private static boolean owner(PrintedSlurOwners.Head head, ScoreNoteEvent note, boolean above, boolean upperPair) {
        return !head.grace() && head.staffCount() == 1 && head.soundingPitch() >= 0
                && note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !note.crossStaffBeam() && note.beamCount() == (above && !upperPair ? 2 : 1)
                && note.stemDirection() == (above ? -1 : 1)
                && (note.articulations() & NoteArticulation.STACCATO) == 0;
    }

    private static boolean monotone(List<ScoreNoteEvent> notes, PrintedSlurOwners.Head a,
            PrintedSlurOwners.Head mid, PrintedSlurOwners.Head b, int rise) {
        var first = notes.get(a.owner());
        var interior = notes.get(mid.owner());
        return Math.abs(rise) == 4 && interior.staffStep() - first.staffStep() == rise / 2
                && owner(mid, interior, true, false) && interior.measureIndex() == first.measureIndex()
                && mid.voice() == a.voice() && mid.attack() > a.attack() && mid.attack() < b.attack()
                && Math.abs(mid.x() - (a.x() + b.x()) * .5f) <= (b.x() - a.x()) * .05f;
    }

    /** Match a complete thin arc below a run of downstem eighths, including a bar crossing. */
    static ScoreSlurSource appendBelowBeamRuns(ScoreSlurSource source, List<ScoreNoteEvent> notes,
            int page, List<PrintedSlurOwners.Head> heads, List<PlayingTechniqueDetector.Staff> staffs,
            byte[] raw, byte[] gray, int width, int height, Set<PrintedSlurOwners.Tie> ties) {
        if (raw == null || gray == null || gray == raw || raw.length != (long) width * height
                || gray.length != raw.length) return source;
        if ((long) heads.size() * staffs.size() > 200_000) return source;
        var spans = new ArrayList<>(source.spans());
        var pending = new ArrayList<>(source.candidates());
        long budget = 2_000_000;
        for (var staff : staffs) {
            float gap = staff.gap();
            if (staff.index() != 0 || staff.count() != 2 || !(gap >= 12 && gap <= 26)) continue;
            var attacks = new java.util.TreeMap<Long, PrintedSlurOwners.Head>();
            for (var h : heads)
                if (!h.grace() && h.staffIndex() == 0 && h.staffCount() == 2
                        && Math.abs(h.y() + notes.get(h.owner()).staffStep() * gap * .5f - staff.bottom()) <= gap * 1.45f)
                    attacks.merge(h.attack(), h, (a, b) -> a.y() > b.y() ? a : b);
            if (attacks.size() < 3 || attacks.size() > 512) continue;
            var line = List.copyOf(attacks.values());
            boolean eligible = false;
            for (int i = 2; i < line.size() && !eligible; i++)
                eligible = downBeamRun(notes, line, i - 2, i, gap);
            if (!eligible) continue;
            int left = Math.max(0, Math.round(line.get(0).x() - gap));
            int right = Math.min(width - 1, Math.round(line.get(line.size() - 1).x() + gap));
            int top = Math.max(0, Math.round(staff.bottom() - gap));
            int bottom = Math.min(height - 1, Math.round(staff.bottom() + gap * 5));
            long area = (long) (right - left + 1) * (bottom - top + 1);
            if (left >= right || top >= bottom || area > 650_000 || 2 * area > budget) continue;
            budget -= 2 * area;
            var original = belowBeamContours(raw, width, height, left, top, right, bottom, staff.bottom(), gap);
            if (original.isEmpty()) continue;
            var prepared = belowBeamContours(gray, width, height, left, top, right, bottom, staff.bottom(), gap);
            for (var bow : original) {
                if (prepared.stream().filter(other -> sameBeamBow(bow, other, gap)).count() != 1) continue;
                int start = -1, end = -1;
                for (int i = 0; i < line.size(); i++) {
                    var h = line.get(i);
                    if (Math.abs(h.x() - bow.start().x()) <= gap * .46f) start = start == -1 ? i : -2;
                    float dx = h.x() - bow.end().x();
                    if (dx >= gap * .12f && dx <= gap * 1.08f) end = end == -1 ? i : -2;
                }
                if (start < 0 || end - start < 2 || end - start > 11
                        || !downBeamRun(notes, line, start, end, gap)) continue;
                var first = line.get(start);
                var last = line.get(end);
                if (first.owner() >= last.owner() || first.soundingPitch() < 0 || last.soundingPitch() < 0
                        || first.soundingPitch() == last.soundingPitch()
                        || ties.contains(new PrintedSlurOwners.Tie(first.owner(), last.owner()))
                        || bow.start().y() - first.y() < gap * 1.65f || bow.start().y() - first.y() > gap * 5.5f
                        || bow.end().y() - last.y() < gap * 1.65f || bow.end().y() - last.y() > gap * 5.5f
                        || spans.stream().anyMatch(s -> connects(s, page, first, last))) continue;
                var proof = new ScoreSlurSpan.ArcEvidence(page,
                        bow.start().x() / (float) width, bow.start().y() / height,
                        bow.end().x() / (float) width, bow.end().y() / height);
                pending.removeIf(s -> connects(s, page, first, last));
                spans.add(new ScoreSlurPages.Span("printed-beam-run:" + page + ":" + first.owner() + ":" + last.owner(),
                        new ScoreSlurPages.Anchor(page, first.owner()), new ScoreSlurPages.Anchor(page, last.owner()),
                        ScoreSlurSpan.Placement.BELOW, ScoreSlurSpan.LineType.SOLID, List.of(proof)));
            }
        }
        return spans.size() == source.spans().size() ? source
                : ScoreSlurSource.capture(spans, pending, List.of(new ScoreSlurPages.Page(page, notes.size())));
    }

    private static boolean sameBeamBow(BeamBow a, BeamBow b, float gap) {
        return Math.abs(a.start().x() - b.start().x()) <= gap * .32f
                && Math.abs(a.end().x() - b.end().x()) <= gap * .32f
                && Math.abs(a.start().y() - b.start().y()) <= gap * .16f
                && Math.abs(a.end().y() - b.end().y()) <= gap * .16f
                && Math.abs(a.bendInGaps() - b.bendInGaps()) <= .16f;
    }

    private static boolean downBeamRun(List<ScoreNoteEvent> notes, List<PrintedSlurOwners.Head> line,
            int start, int end, float gap) {
        for (int i = start; i <= end; i++) {
            var h = line.get(i);
            var note = notes.get(h.owner());
            if (note.kind() != ScoreNoteEvent.Kind.PITCHED || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || note.tiedFromPrevious() || note.crossStaffBeam() || note.tupletDivisor() != 1
                    || note.beamCount() != 1 || note.stemDirection() > 0
                    || i != end && note.stemDirection() != -1) return false;
            if (i > start) {
                var prior = line.get(i - 1);
                if (h.attack() - prior.attack() != 5040 || h.voice() != prior.voice()
                        || h.x() - prior.x() < gap || h.x() - prior.x() > gap * 4.6f) return false;
            }
        }
        return true;
    }

    private static List<BeamBow> belowBeamContours(byte[] ink, int width, int height,
            int left, int top, int right, int bottom, float floor, float gap) {
        var result = new ArrayList<BeamBow>();
        var parts = RawNumeralComponents.captureLongWindow(ink, width, height, left, top, right, bottom, 167);
        for (var part : parts.components()) {
            int size = part.right - part.left + 1;
            if (size < gap * 2.6f || size > gap * 22f || part.left <= left || part.right >= right
                    || part.bottom < floor - gap * .10f
                    || part.size() > size * gap * .6f) continue;
            // A barline can join two opposing arcs. Keep only the first contiguous run per
            // column and omit the narrow vertical contact itself from the curve fit.
            int[] first = new int[size];
            Arrays.fill(first, height);
            for (int i = 0; i < part.size(); i++) {
                int p = part.pixel(i), col = p % width - part.left;
                first[col] = Math.min(first[col], p / width);
            }
            float[] centers = new float[size];
            int present = 0;
            int beam = 0;
            for (int i = 0; i < size; i++) {
                int x = part.left + i, y = first[i], stop = y;
                while (stop <= bottom && stop - y <= gap * .35f && (ink[stop * width + x] & 255) < 167) stop++;
                if (stop - y > gap * .35f || stop == y) continue;
                centers[i] = (y + stop - 1) * .5f;
                present++;
                int start = y - 1;
                while (start > 0 && y - start <= gap * 1.65f && (ink[start * width + x] & 255) >= 167) start--;
                int last = start;
                while (start > 0 && last - start <= gap && (ink[start * width + x] & 255) < 167) start--;
                if (y - last <= gap * 1.65f && last - start >= gap * .36f && last - start <= gap * .91f) beam++;
            }
            if (present < size * .94f || beam < size * .65f) continue;
            var bow = fitBeamBow(centers, part.left, gap);
            if (bow != null) result.add(bow);
        }
        return result;
    }

    private record BeamBow(PrintedSlurContours.Point start, PrintedSlurContours.Point end, float bendInGaps) {}

    private static BeamBow fitBeamBow(float[] points, int left, float gap) {
        int first = 0, last = points.length - 1;
        while (first < last && points[first] == 0) first++;
        while (last > first && points[last] == 0) last--;
        if (last - first < 2.6f * gap || Math.abs(points[first] - points[last]) > gap * .85f) return null;
        double xx = 0, xy = 0, yy = 0;
        int missing = 0;
        for (int i = first; i <= last; i++) {
            if (points[i] == 0) {
                if (++missing > gap * .38f) return null;
                continue;
            }
            missing = 0;
            float t = (i - first) / (float) (last - first);
            float x = 4 * t * (1 - t);
            float y = points[i] - points[first] - t * (points[last] - points[first]);
            xx += x * x;
            xy += x * y;
            yy += y * y;
        }
        if (xx == 0) return null;
        double rise = xy / xx;
        if (rise < gap * .36f || rise > gap * 1.45f || rise < Math.abs(points[first] - points[last]) * .85f
                || yy - rise * xy > (last - first + 1) * gap * gap * .0064) return null;
        return new BeamBow(new PrintedSlurContours.Point(left + first, points[first]),
                new PrintedSlurContours.Point(left + last, points[last]), (float) (rise / gap));
    }

    private static boolean connects(ScoreSlurPages.Span span, int page,
            PrintedSlurOwners.Location a, PrintedSlurOwners.Location b) {
        return span != null && span.start().pageIndex() == page
                && span.start().noteIndex() == a.owner() && span.end().noteIndex() == b.owner();
    }

    private static StaffPitchTrack tracksFor(List<PrintedSlurPageCapture.Frame<PrintedSlurOwners.Head>> frames,
            PrintedSlurOwners.Head a, PrintedSlurOwners.Head b) {
        for (var frame : frames)
            if (frame.heads().contains(a) && frame.heads().contains(b)
                    && frame.track().verifiedAt(a.x()) && frame.track().verifiedAt(b.x()))
                return frame.track();
        return null;
    }

    static StaffPitchTrack localRules(byte[] original, byte[] prepared, int width, int height,
            float left, float right, float startFloor, float endFloor, float gap) {
        var samples = new ArrayList<float[]>();
        for (int i = 0; i <= 6; i++) {
            float t = i / 6f;
            float x = left + (right - left) * t, expected = startFloor + (endFloor - startFloor) * t;
            var a = PrintedDirectionStaff.printedRules(original, width, height, x, expected, gap);
            var b = PrintedDirectionStaff.printedRules(prepared, width, height, x, expected, gap);
            if (a == null || b == null || Math.abs(a[0] - expected) > gap * .38f
                    || Math.abs(a[0] - b[0]) > gap * .16f || Math.abs(a[1] - b[1]) > gap * .09f) continue;
            samples.add(new float[] {x, (a[0] + b[0]) * .5f, (a[1] + b[1]) * .5f});
        }
        if (samples.size() < 6 || samples.get(0)[0] != left || Math.abs(samples.get(samples.size() - 1)[0] - right) > .01f)
            return null;
        return StaffPitchTrack.fromVerifiedSamples(samples);
    }

    private static PrintedSlurContours.Bow read(byte[] ink, byte[] labels, int width, int left, int top,
            int w, int h, StaffPitchTrack track, PrintedSlurOwners.Head a, PrintedSlurOwners.Head b,
            float gap, boolean above) {
        PrintedSlurContours.Bow accepted = null;
        for (var part : OuterRuleSlurInk.symbolComponents(ink, labels, width, left, top, w, h).components()) {
            if (part.left == 0 || part.right == w - 1 || part.top == 0 || part.bottom == h - 1
                    || Math.abs(part.left + left - a.x()) > gap * .4f
                    || Math.abs(part.right + left - b.x()) > gap * .4f) continue;
            var columns = above ? railColumns(part, w, left, top, ink, labels, width, track, gap)
                    : DetachedLedgerSlurComponents.columns(part, w, gap * 1.24f, left, top);
            var bow = PrintedSlurContours.fitPixelCells(columns, track);
            if (bow == null || bow.above() != above || bow.asymmetric() || bow.rmsInGaps() > .077f
                    || bow.bendInGaps() < .59f || bow.bendInGaps() > (above ? 1.62f : 1.35f)
                    || !nearHead(bow.start(), a, gap, above) || !nearHead(bow.end(), b, gap, above)) continue;
            if (!above) {
                float farthest = Float.NEGATIVE_INFINITY;
                for (var point : bow.points())
                    farthest = Math.max(farthest, point.y() - track.at(point.x())[0]);
                if (farthest < gap * .46f || farthest > gap * 2.8f) continue;
            }
            if (accepted != null) return null;
            accepted = bow;
        }
        return accepted;
    }

    /** Defer only contaminated ruled columns; their interpolated stroke must still have real ink. */
    private static List<PrintedSlurContours.ForeignRun> railColumns(RawNumeralComponents.Component part,
            int stride, int left, int top, byte[] ink, byte[] labels, int width, StaffPitchTrack track, float gap) {
        return railColumns(part, stride, left, top, ink, labels, width, track, gap, .42f, false);
    }

    static List<PrintedSlurContours.ForeignRun> railColumns(RawNumeralComponents.Component part,
            int stride, int left, int top, byte[] ink, byte[] labels, int width, StaffPitchTrack track,
            float gap, float bandWidth, boolean allowRailTail) {
        return railColumns(part, stride, left, top, ink, labels, width, track, gap, bandWidth, allowRailTail, false);
    }

    private static List<PrintedSlurContours.ForeignRun> railColumns(RawNumeralComponents.Component part,
            int stride, int left, int top, byte[] ink, byte[] labels, int width, StaffPitchTrack track,
            float gap, float bandWidth, boolean allowRailTail, boolean upperRuleFork) {
        int n = part.right - part.left + 1;
        int[] low = new int[n], high = new int[n], counts = new int[n];
        Arrays.fill(low, Integer.MAX_VALUE);
        for (int i = 0; i < part.size(); i++) {
            int cell = part.pixel(i), x = cell % stride - part.left, y = top + cell / stride;
            low[x] = Math.min(low[x], y);
            high[x] = Math.max(high[x], y);
            counts[x]++;
        }
        var cols = new ArrayList<PrintedSlurContours.ForeignRun>(n);
        int maxWidth = Math.round(gap * bandWidth), skipped = 0, forks = 0;
        for (int i = 0; i < n; i++) {
            int x = left + part.left + i;
            if (counts[i] == 0) return List.of();
            if (upperRuleFork && counts[i] != high[i] - low[i] + 1 && i >= n * .58f && i < n * .96f) {
                int lower = lowerArmStart(ink, labels, width, x, low[i], high[i], counts[i], track, gap);
                if (lower < 0) return List.of();
                low[i] = lower;
                counts[i] = high[i] - lower + 1;
                forks++;
            }
            if (counts[i] != high[i] - low[i] + 1 || counts[i] > maxWidth) {
                if (i == 0 || (i == n - 1 && !allowRailTail) || ++skipped > n * .095f
                        || high[i] - low[i] + 1 > gap * .65f
                        || !nearRule(x, (low[i] + high[i]) * .5f, track, gap)) return List.of();
                continue;
            }
            cols.add(new PrintedSlurContours.ForeignRun(x, List.of(new PrintedSlurContours.RawBand(low[i], high[i]))));
        }
        if (upperRuleFork && forks < 3) return List.of();
        for (int i = 1; i < cols.size(); i++) {
            var a = cols.get(i - 1);
            var b = cols.get(i);
            int dx = b.x() - a.x();
            if (dx <= 1) continue;
            if (dx - 1 > Math.round(gap * .40f)) return List.of();
            var c = a.members().get(0);
            var d = b.members().get(0);
            float start = (c.first() + c.last()) * .5f, end = (d.first() + d.last()) * .5f;
            for (int x = a.x() + 1; x < b.x(); x++) {
                int y = Math.round(start + (end - start) * (x - a.x()) / dx);
                if (!symbolInk(ink, labels, width, x, y)) return List.of();
            }
        }
        return cols;
    }

    private static boolean symbolInk(byte[] ink, byte[] labels, int width, int x, int y) {
        for (int dy = -2; dy <= 2; dy++) {
            int i = (y + dy) * width + x;
            if (i >= 0 && i < ink.length && labels[i] == OmrMeasurePostProcessor.SYMBOL
                    && (ink[i] & 255) <= INK_LIMIT) return true;
        }
        return false;
    }

    private static boolean nearRule(int x, float y, StaffPitchTrack track, float gap) {
        var staff = track.at(x);
        float phase = (staff[0] - y) / staff[1];
        int rule = Math.round(phase);
        return rule >= 0 && rule <= 4 && Math.abs(y - (staff[0] - rule * staff[1])) <= gap * .31f;
    }


    private static boolean pairedHeadBodies(byte[] raw, byte[] prepared, int width, int height,
            PrintedSlurOwners.Location first, PrintedSlurOwners.Location last, float gap) {
        return PrintedSlurOwners.headBody(raw, width, height, first, gap)
                && PrintedSlurOwners.headBody(raw, width, height, last, gap)
                && PrintedSlurOwners.headBody(prepared, width, height, first, gap)
                && PrintedSlurOwners.headBody(prepared, width, height, last, gap);
    }

    /** Both wings return from the top staff rule. Follow the lower arm after the rule forks away. */
    private static PrintedSlurContours.Bow readUpperPair(byte[] ink, byte[] labels, int width,
            int left, int top, int w, int h, StaffPitchTrack track, PrintedSlurOwners.Head a,
            PrintedSlurOwners.Head b, float gap) {
        PrintedSlurContours.Bow accepted = null;
        for (var part : OuterRuleSlurInk.symbolComponents(ink, labels, width, left, top, w, h).components()) {
            if (part.left == 0 || part.right == w - 1 || part.top == 0 || part.bottom == h - 1
                    || Math.abs(part.left + left - a.x()) > gap * .34f
                    || Math.abs(part.right + left - b.x()) > gap * .34f) continue;
            var columns = railColumns(part, w, left, top, ink, labels, width, track, gap, .60f, false, true);
            var bow = PrintedSlurContours.fitPixelCells(columns, track);
            if (bow == null || !bow.above() || bow.asymmetric() || bow.rmsInGaps() > .086f
                    || bow.bendInGaps() < .54f || bow.bendInGaps() > 1.25f
                    || !nearHead(bow.start(), a, gap, true) || !nearHead(bow.end(), b, gap, true)) continue;
            float start = topRuleDepth(bow.start(), track), end = topRuleDepth(bow.end(), track);
            float crest = Float.POSITIVE_INFINITY;
            for (var point : bow.points()) crest = Math.min(crest, topRuleDepth(point, track));
            if (start < gap * 1.30f || start > gap * 1.9f || end < gap * .34f || end > gap * .82f
                    || Math.abs(crest) > gap * .27f) continue;
            if (accepted != null) return null;
            accepted = bow;
        }
        return accepted;
    }

    private static float topRuleDepth(PrintedSlurContours.Point point, StaffPitchTrack track) {
        var staff = track.at(point.x());
        return point.y() - (staff[0] - 4 * staff[1]);
    }

    private static int lowerArmStart(byte[] ink, byte[] labels, int width, int x, int low, int high,
            int count, StaffPitchTrack track, float gap) {
        var staff = track.at(x);
        float rule = staff[0] - 4 * staff[1];
        if (Math.abs(low - rule) > gap * .14f) return -1;
        int split = low;
        while (split <= high && core(ink, labels, width, x, split)) split++;
        if (split - low > gap * .25f) return -1;
        int lower = split;
        while (lower <= high && !core(ink, labels, width, x, lower)) lower++;
        if (lower > high || lower - rule < gap * .16f || count != split - low + high - lower + 1)
            return -1;
        // The discarded upper stroke must continue horizontally beyond the fork.
        int extent = Math.round(gap * .75f), hits = 0;
        for (int dx = 1; dx <= extent && x + dx < width; dx++) {
            var field = track.at(x + dx);
            int y = Math.round(field[0] - 4 * field[1]);
            if (y < 1 || y + 1 >= ink.length / width) continue;
            for (int dy = -1; dy <= 1; dy++)
                if ((ink[(y + dy) * width + x + dx] & 255) <= INK_LIMIT) {
                    hits++;
                    break;
                }
        }
        return hits >= extent * .8f ? lower : -1;
    }

    private static boolean core(byte[] ink, byte[] labels, int width, int x, int y) {
        int at = y * width + x;
        return labels[at] == OmrMeasurePostProcessor.SYMBOL && (ink[at] & 255) <= INK_LIMIT;
    }

    private static boolean nearHead(PrintedSlurContours.Point point, PrintedSlurOwners.Head head,
            float gap, boolean above) {
        float clearance = above ? head.y() - point.y() : point.y() - head.y();
        return clearance >= gap * .68f && clearance <= gap * (above ? 1.30f : 1.64f);
    }
}
