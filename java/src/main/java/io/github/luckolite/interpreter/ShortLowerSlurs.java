// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Resolves short below-staff slurs where a single full-staff fit loses the local slope. */
final class ShortLowerSlurs {
    private ShortLowerSlurs() {}

    static ScoreSlurSource append(ScoreSlurSource source, int page, ScorePageInterpretation score,
            List<PrintedSlurOwners.Head> heads, byte[] original, byte[] prepared, byte[] labels,
            int width, int height) {
        if (original == null || original == prepared || original.length != (long) width * height
                || prepared.length != original.length || labels == null) return source;
        var spans = new ArrayList<>(source.spans());
        var pending = new ArrayList<>(source.candidates());
        var notes = score.notes();
        int remaining = 40;
        for (int i = 1; i < heads.size(); i++) {
            var first = heads.get(i - 1);
            var last = heads.get(i);
            boolean lowerStaff = first.staffCount() == 2 && first.staffIndex() == 1
                    && last.staffCount() == 2 && last.staffIndex() == 1 && first.voice() == last.voice();
            if (last.owner() != first.owner() + 1
                    || !lowerStaff && (first.staffCount() != 1 || last.staffCount() != 1)
                    || first.grace() || last.grace() || first.attack() >= last.attack()
                    || first.soundingPitch() < 0 || last.soundingPitch() < 0
                    || first.soundingPitch() == last.soundingPitch()) continue;
            var a = notes.get(first.owner());
            var b = notes.get(last.owner());
            if (a.measureIndex() != b.measureIndex() || a.stemDirection() != 1 || b.stemDirection() != 1
                    || a.staffStep() < -1 || a.staffStep() > 4 || b.staffStep() < -1 || b.staffStep() > 4
                    || a.crossStaffBeam() || b.crossStaffBeam() || b.tiedFromPrevious()) continue;
            var bar = score.measures().get(a.measureIndex());
            // A compact lower-staff measure box can estimate a smaller gap than its five printed rules.
            boolean closingRest = !lowerStaff && first.voice() == last.voice()
                    && a.augmentationDots() == 1 && a.beamCount() == 0 && a.unbeamedDurationBeats() == 1
                    && b.augmentationDots() == 0 && b.beamCount() == 1
                    && a.staffStep() - b.staffStep() == 1 && a.followingRestBeats() == 0
                    && b.followingRestBeats() >= .5f
                    && (i + 1 == heads.size() || notes.get(heads.get(i + 1).owner()).measureIndex()
                            != a.measureIndex());
            float gap = (bar.bottom() - bar.top()) * height / (closingRest ? 8.35f : lowerStaff ? 9 : 10);
            float span = last.x() - first.x();
            float firstFloor = first.y() + a.staffStep() * gap * .5f;
            float lastFloor = last.y() + b.staffStep() * gap * .5f;
            float slope = Math.abs(lastFloor - firstFloor) / span;
            if (gap < 7 || gap > 16 || span < gap * (closingRest ? 3.35f : lowerStaff ? 3.85f : 4.55f)
                    || span > gap * (closingRest ? 4.05f : lowerStaff ? 4.45f : 6.3f)
                    || !closingRest && slope < (lowerStaff ? .015f : .025f) || slope > .18f
                    || spans.stream().anyMatch(s -> connects(s, page, first.owner(), last.owner())))
                continue;
            if (remaining-- == 0) break;
            var lane = heads.subList(Math.max(0, i - 2), Math.min(heads.size(), i + 2));
            boolean beamed = a.beamCount() == 1 && b.beamCount() == 1 && first.voice() == last.voice();
            var rawStaff = localTrack(original, width, height, first.x(), last.x(),
                    firstFloor, lastFloor, gap, beamed && !lowerStaff);
            if (rawStaff == null) continue;
            var rawTrack = rawStaff.track();
            if (lowerStaff && !ownedLowerStaff(rawTrack, first, last, a, b, gap)) continue;
            var raw = rawStaff.sparse() || closingRest ? null
                    : read(original, labels, width, height, rawTrack, lane, first, last, gap, page);
            boolean crossing = raw == null;
            if (crossing && !rawStaff.sparse())
                raw = readRuleCrossing(original, labels, width, height, rawTrack, lane,
                        first, last, gap, page, false, lowerStaff, closingRest);
            boolean beamedRule = raw == null && beamed;
            if (beamedRule)
                raw = readRuleCrossing(original, labels, width, height, rawTrack, lane,
                        first, last, gap, page, true, lowerStaff, false);
            if (raw == null) continue;
            var readyStaff = localTrack(prepared, width, height, first.x(), last.x(),
                    firstFloor, lastFloor, gap, beamedRule && !lowerStaff);
            if (readyStaff == null || !agree(rawTrack, readyStaff.track(), first.x(), last.x(), gap)) continue;
            var readyTrack = readyStaff.track();
            if (lowerStaff && !ownedLowerStaff(readyTrack, first, last, a, b, gap)) continue;
            var ready = crossing
                    ? readRuleCrossing(prepared, labels, width, height, readyTrack, lane,
                            first, last, gap, page, beamedRule, lowerStaff, closingRest)
                    : read(prepared, labels, width, height, readyTrack, lane, first, last, gap, page);
            if (!sameContour(raw.bow(), ready == null ? null : ready.bow(), gap)
                    && (crossing || !corroborateDetached(raw.bow(), prepared, width, readyTrack))) continue;
            spans.add(raw.span());
            pending.removeIf(s -> connects(s, page, first.owner(), last.owner()));
        }
        return spans.size() == source.spans().size() ? source
                : ScoreSlurSource.capture(spans, pending,
                        List.of(new ScoreSlurPages.Page(page, notes.size())));
    }

    /** Recovers a detached lower phrase when the upper heads share each of its three attacks. */
    static ScoreSlurSource appendChordTriosBelow(
            ScoreSlurSource source, int page, List<ScoreNoteEvent> notes,
            List<PrintedSlurOwners.Head> heads,
            byte[] original, byte[] prepared, int width, int height) {
        if (original == null || original.length != prepared.length || prepared.length != (long) width * height)
            return source;
        var spans = new ArrayList<>(source.spans());
        var candidates = new ArrayList<>(source.candidates());
        var columns = new java.util.TreeMap<Long, List<PrintedSlurOwners.Head>>();
        for (var head : heads) {
            if (head.staffCount() == 1 && !head.grace() && head.soundingPitch() >= 0)
                columns.computeIfAbsent(head.attack(), key -> new ArrayList<>()).add(head);
        }
        var attacks = new ArrayList<>(columns.values());
        for (int i = 2; i < attacks.size(); i++) {
            var first = lowerChordHead(attacks.get(i - 2), notes);
            var middle = lowerChordHead(attacks.get(i - 1), notes);
            var last = lowerChordHead(attacks.get(i), notes);
            if (first == null || middle == null || last == null) continue;
            var a = notes.get(first.owner());
            var b = notes.get(middle.owner());
            var c = notes.get(last.owner());
            float firstGap = chordGap(attacks.get(i - 2), notes);
            float middleGap = chordGap(attacks.get(i - 1), notes);
            float lastGap = chordGap(attacks.get(i), notes);
            float gap = (firstGap + middleGap + lastGap) / 3, run = last.x() - first.x();
            if (a.measureIndex() != b.measureIndex() || b.measureIndex() != c.measureIndex()
                    || first.soundingPitch() == last.soundingPitch() || gap < 10 || gap > 30
                    || run < gap * 4.6f || run > gap * 8.1f
                    || middle.x() - first.x() < gap || last.x() - middle.x() < gap) continue;
            if (spans.stream().anyMatch(mark -> connects(mark, page, first.owner(), last.owner())
                    && mark.placement() == ScoreSlurSpan.Placement.BELOW)) continue;
            float floor = first.y() + a.staffStep() * gap * .5f;
            float middleFloor = middle.y() + b.staffStep() * gap * .5f;
            float endFloor = last.y() + c.staffStep() * gap * .5f;
            if (Math.abs(middleFloor - floor) > gap * .15f || Math.abs(endFloor - floor) > gap * .15f
                    || Math.abs(firstGap - gap) > gap * .08f || Math.abs(lastGap - gap) > gap * .08f) continue;
            int left = Math.max(0, Math.round(first.x() - gap * .6f));
            int right = Math.min(width - 1, Math.round(last.x() + gap * .6f));
            float reference = (floor + middleFloor + endFloor) / 3;
            PrintedStaffAdmission.Rules rails = (line, x) -> reference - (4 - line) * gap;
            var visible = PrintedStaffAdmission.railEvidence(original, width, height, left, right, gap, rails);
            var aligned = PrintedStaffAdmission.railEvidence(prepared, width, height, left, right, gap, rails);
            if (visible.alignedColumns() < visible.columns() * .62f
                    || aligned.alignedColumns() < aligned.columns() * .62f) continue;
            var track = StaffPitchTrack.fromVerifiedSamples(List.of(
                    new float[] {left, reference, gap}, new float[] {first.x(), reference, gap},
                    new float[] {middle.x(), reference, gap}, new float[] {last.x(), reference, gap},
                    new float[] {right, reference, gap}));
            var raw = readChordTrioBelow(original, width, height, track, first, last, gap);
            if (raw == null) continue;
            var decoded = readChordTrioBelow(prepared, width, height, track, first, last, gap);
            if (decoded == null || Math.abs(raw.start().x() - decoded.start().x()) > gap * .15f
                    || Math.abs(raw.end().x() - decoded.end().x()) > gap * .15f
                    || Math.abs(raw.start().y() - decoded.start().y()) > gap * .15f
                    || Math.abs(raw.end().y() - decoded.end().y()) > gap * .15f
                    || Math.abs(raw.bendInGaps() - decoded.bendInGaps()) > .12f) continue;
            spans.add(PrintedSlurOwners.geometryBinding(
                    "printed-page-" + page + "-chord-trio-below-" + first.owner(),
                    page, raw, first, last, width, height).span().orElseThrow());
            candidates.removeIf(mark -> connects(mark, page, first.owner(), last.owner())
                    && mark.placement() == ScoreSlurSpan.Placement.BELOW);
        }
        return spans.size() == source.spans().size() ? source : ScoreSlurSource.capture(
                spans, candidates, List.of(new ScoreSlurPages.Page(page, notes.size())));
    }

    private static PrintedSlurOwners.Head lowerChordHead(
            List<PrintedSlurOwners.Head> heads, List<ScoreNoteEvent> notes) {
        if (heads.size() != 2) return null;
        var lower = heads.get(0).y() > heads.get(1).y() ? heads.get(0) : heads.get(1);
        var upper = heads.get(0) == lower ? heads.get(1) : heads.get(0);
        float gap = chordGap(heads, notes);
        var a = notes.get(lower.owner());
        var b = notes.get(upper.owner());
        if (gap < 10 || gap > 30 || Math.abs(lower.x() - upper.x()) > gap * .16f
                || lower.y() - upper.y() < gap * .68f || lower.y() - upper.y() > gap * 2f
                || a.stemDirection() != 1 || b.stemDirection() != 1 || a.beamCount() != b.beamCount()
                || a.crossStaffBeam() || b.crossStaffBeam() || a.tiedFromPrevious()
                || a.leadingRestBeats() != 0 || a.followingRestBeats() != 0)
            return null;
        return lower;
    }

    private static float chordGap(List<PrintedSlurOwners.Head> heads, List<ScoreNoteEvent> notes) {
        var a = heads.get(0);
        var b = heads.get(1);
        int steps = notes.get(a.owner()).staffStep() - notes.get(b.owner()).staffStep();
        return steps == 0 ? 0 : 2 * (b.y() - a.y()) / steps;
    }

    private static PrintedSlurContours.Bow readChordTrioBelow(
            byte[] ink, int width, int height, StaffPitchTrack track,
            PrintedSlurOwners.Head first, PrintedSlurOwners.Head last, float gap) {
        int left = Math.round(first.x() - gap * .35f), right = Math.round(last.x() + gap * .35f);
        if (left < 0 || right >= width || Math.max(first.y(), last.y()) + gap * 3 >= height) return null;
        var columns = new ArrayList<PrintedSlurContours.ForeignRun>();
        for (int x = left; x <= right; x++) {
            float fraction = (x - first.x()) / (last.x() - first.x());
            float expected = first.y() + (last.y() - first.y()) * fraction;
            float[] rule = track.at(x);
            int top = Math.round(expected + gap * .60f), bottom = Math.round(expected + gap * 2.6f);
            var bands = new ArrayList<PrintedSlurContours.RawBand>();
            int begin = -1;
            for (int y = top; y <= bottom + 1; y++) {
                float phase = (rule[0] - y) / rule[1];
                boolean onRule = phase >= 0 && phase <= 4.2f && Math.abs(phase - Math.round(phase)) <= .12f;
                boolean dark = y <= bottom && !onRule && (ink[y * width + x] & 255) < 145;
                if (dark && begin < 0) begin = y;
                if (!dark && begin >= 0) {
                    if (y - begin <= gap * .45f) bands.add(new PrintedSlurContours.RawBand(begin, y - 1));
                    begin = -1;
                }
            }
            if (bands.size() == 1) columns.add(new PrintedSlurContours.ForeignRun(x, bands));
        }
        if (columns.size() < (last.x() - first.x()) * .88f) return null;
        var bow = PrintedSlurContours.fitPixelCells(columns, track);
        if (bow == null || bow.above() || bow.rmsInGaps() > .085f || bow.bendInGaps() < .80f
                || bow.bendInGaps() > 1.5f || Math.abs(bow.start().x() - first.x()) > gap * .4f
                || Math.abs(bow.end().x() - last.x()) > gap * .4f) return null;
        float leftDepth = bow.start().y() - first.y(), rightDepth = bow.end().y() - last.y();
        return leftDepth >= gap * .62f && leftDepth <= gap * 1.4f
                && rightDepth >= gap * .62f && rightDepth <= gap * 1.4f ? bow : null;
    }

    private record Dyad(PrintedSlurOwners.Head lower, PrintedSlurOwners.Head upper) {}

    /** Proves fully disconnected arcs around three tightly grouped engraved chord attacks. */
    static ScoreSlurSource appendDetachedChordTrios(
            ScoreSlurSource source, int page, List<ScoreNoteEvent> notes,
            List<PrintedSlurOwners.Head> heads, byte[] original, byte[] prepared, int width, int height) {
        if (original == null || original.length != prepared.length || prepared.length != (long) width * height)
            return source;
        var attacks = new java.util.TreeMap<Long, List<PrintedSlurOwners.Head>>();
        for (var head : heads) {
            if (head.staffCount() == 1 && !head.grace() && head.soundingPitch() >= 0)
                attacks.computeIfAbsent(head.attack(), key -> new ArrayList<>()).add(head);
        }
        var columns = new ArrayList<>(attacks.values());
        var spans = new ArrayList<>(source.spans());
        var candidates = new ArrayList<>(source.candidates());
        int remaining = 40;
        for (int i = 2; i < columns.size() && remaining > 0; i++) {
            var a = dyad(columns.get(i - 2));
            var b = dyad(columns.get(i - 1));
            var c = dyad(columns.get(i));
            if (a == null || b == null || c == null) continue;
            var first = notes.get(a.lower().owner());
            var middle = notes.get(b.lower().owner());
            var last = notes.get(c.lower().owner());
            if (first.measureIndex() != middle.measureIndex() || middle.measureIndex() != last.measureIndex()
                    || first.beamCount() != 2 || middle.beamCount() != 2 || last.beamCount() != 0
                    || first.stemDirection() != 1 || first.tiedFromPrevious()
                    || middle.tiedFromPrevious() || last.tiedFromPrevious()
                    || first.crossStaffBeam() || middle.crossStaffBeam() || last.crossStaffBeam()) continue;
            boolean contrary = middle.stemDirection() == -1 && last.stemDirection() == -1
                    && octave(a) && octave(b) && octave(c)
                    && notes.get(a.upper().owner()).stemDirection() == 1
                    && notes.get(b.upper().owner()).stemDirection() == -1
                    && notes.get(c.upper().owner()).stemDirection() == -1;
            boolean displaced = middle.stemDirection() == 1 && last.stemDirection() == 1
                    && first.staffStep() - middle.staffStep() == 1
                    && middle.staffStep() - last.staffStep() == 1
                    && notes.get(a.upper().owner()).staffStep() - first.staffStep() == 1
                    && notes.get(b.upper().owner()).staffStep() - middle.staffStep() == 1;
            if (!contrary && !displaced || spans.stream().anyMatch(mark ->
                    connects(mark, page, a.lower().owner(), c.lower().owner())
                            || connects(mark, page, a.upper().owner(), c.upper().owner()))) continue;
            float gap = chordGap(columns.get(i), notes);
            float run = c.lower().x() - a.lower().x();
            if (gap < 10 || gap > 28 || run < gap * 3.9f || run > gap * 6.8f
                    || b.lower().x() - a.lower().x() < gap
                    || c.lower().x() - b.lower().x() < gap) continue;
            float floor = a.lower().y() + first.staffStep() * gap * .5f;
            float endFloor = c.lower().y() + last.staffStep() * gap * .5f;
            if (Math.abs(endFloor - floor) > gap * .15f) continue;
            int left = Math.max(0, Math.round(a.lower().x() - gap * 1.25f));
            int right = Math.min(width - 1, Math.round(c.lower().x() + gap * 1.25f));
            PrintedStaffAdmission.Rules rails = (line, x) -> floor - (4 - line) * gap;
            var visible = PrintedStaffAdmission.railEvidence(original, width, height, left, right, gap, rails);
            var aligned = PrintedStaffAdmission.railEvidence(prepared, width, height, left, right, gap, rails);
            float railSupport = contrary ? .56f : .62f;
            if (visible.alignedColumns() < visible.columns() * railSupport
                    || aligned.alignedColumns() < aligned.columns() * railSupport) continue;
            remaining--;
            var track = StaffPitchTrack.fromVerifiedSamples(List.of(
                    new float[] {left, floor, gap}, new float[] {a.lower().x(), floor, gap},
                    new float[] {c.lower().x(), floor, gap}, new float[] {right, floor, gap}));
            var low = readDetachedTrio(original, prepared, width, height, track, gap,
                    a.lower(), c.lower(), false, contrary);
            if (low == null) continue;
            if (contrary) {
                var high = readDetachedTrio(original, prepared, width, height, track, gap,
                        a.upper(), c.upper(), true, true);
                if (high == null) continue;
                appendTrio(spans, candidates, page, width, height, high, a.upper(), c.upper());
            }
            appendTrio(spans, candidates, page, width, height, low, a.lower(), c.lower());
        }
        return spans.size() == source.spans().size() ? source : ScoreSlurSource.capture(
                spans, candidates, List.of(new ScoreSlurPages.Page(page, notes.size())));
    }

    private static Dyad dyad(List<PrintedSlurOwners.Head> column) {
        if (column.size() != 2) return null;
        var a = column.get(0);
        var b = column.get(1);
        return a.y() > b.y() ? new Dyad(a, b) : new Dyad(b, a);
    }

    private static boolean octave(Dyad chord) {
        return chord.upper().soundingPitch() - chord.lower().soundingPitch() == 12
                && Math.abs(chord.upper().x() - chord.lower().x()) < 3;
    }

    private static void appendTrio(List<ScoreSlurPages.Span> spans, List<ScoreSlurPages.Span> candidates,
            int page, int width, int height, PrintedSlurContours.Bow bow,
            PrintedSlurOwners.Head first, PrintedSlurOwners.Head last) {
        var span = PrintedSlurOwners.geometryBinding(
                "printed-page-" + page + "-detached-chord-trio-" + first.owner(),
                page, bow, first, last, width, height).span().orElseThrow();
        spans.add(span);
        candidates.removeIf(mark -> connects(mark, page, first.owner(), last.owner())
                && mark.placement() == span.placement());
    }

    private static PrintedSlurContours.Bow readDetachedTrio(byte[] visible, byte[] prepared,
            int width, int height, StaffPitchTrack track, float gap, PrintedSlurOwners.Head a,
            PrintedSlurOwners.Head b, boolean above, boolean contrary) {
        int left = Math.max(0, Math.round(a.x() - gap * 1.4f));
        int right = Math.min(width - 1, Math.round(b.x() + gap * 1.4f));
        int top = Math.round(above ? Math.min(a.y(), b.y()) - gap * 3f
                : a.y() + gap * (contrary ? .95f : .58f));
        int bottom = Math.round(above ? Math.min(a.y(), b.y()) - gap * .24f
                : Math.max(a.y(), b.y()) + gap * (contrary ? 4.8f : 3.4f));
        if (top < 0 || bottom >= height || top >= bottom || left >= right) return null;
        var raw = findDetachedTrio(visible, width, height, track, gap, a, b, above, contrary,
                left, top, right, bottom, 145);
        if (raw == null) return null;
        var core = findDetachedTrio(prepared, width, height, track, gap, a, b, above, contrary,
                left, top, right, bottom, 120);
        if (core == null || Math.abs(raw.start().x() - core.start().x()) > 2
                || Math.abs(raw.start().y() - core.start().y()) > 2
                || Math.abs(raw.end().x() - core.end().x()) > 2
                || Math.abs(raw.end().y() - core.end().y()) > 2
                || Math.abs(raw.bendInGaps() - core.bendInGaps()) > .12f) return null;
        return raw;
    }

    private static PrintedSlurContours.Bow findDetachedTrio(byte[] ink, int width, int height,
            StaffPitchTrack track, float gap, PrintedSlurOwners.Head a, PrintedSlurOwners.Head b,
            boolean above, boolean contrary, int left, int top, int right, int bottom, int threshold) {
        var graph = RawNumeralComponents.capture(ink, width, height, left, top, right, bottom,
                threshold, () -> {}, () -> {});
        PrintedSlurContours.Bow result = null;
        for (var component : graph.components()) {
            if (component.left <= left || component.right >= right || component.top <= top
                    || component.bottom >= bottom || component.right - component.left < gap * 3.2f
                    || Math.abs(component.left - a.x()) > gap * (above ? 1.48f : .72f)
                    || Math.abs(component.right - b.x()) > gap * (contrary && !above ? 1.18f : .62f))
                continue;
            var bow = PrintedSlurContours.fitPixelCells(
                    DetachedLedgerSlurComponents.columns(component, width, gap, 0, 0, 2), track);
            if (bow == null || bow.above() != above || bow.rmsInGaps() > .065f
                    || bow.bendInGaps() < (contrary && !above ? 1.2f : .56f)
                    || bow.bendInGaps() > (contrary && !above ? 2f : 1.27f)) continue;
            float start = above ? a.y() - bow.start().y() : bow.start().y() - a.y();
            float end = above ? b.y() - bow.end().y() : bow.end().y() - b.y();
            if (start < gap * (above ? 2f : contrary ? 1.25f : .7f)
                    || start > gap * (above ? 3.2f : contrary ? 2.1f : 1.25f)
                    || end < gap * (contrary && !above ? 2.3f : .64f)
                    || end > gap * (contrary && !above ? 3.65f : 1.35f)) continue;
            if (result != null) return null;
            result = bow;
        }
        return result;
    }

    private static boolean connects(ScoreSlurPages.Span arc, int page, int first, int last) {
        return arc.start().pageIndex() == page && arc.end().pageIndex() == page
                && arc.start().noteIndex() == first && arc.end().noteIndex() == last;
    }

    private record LocalStaff(StaffPitchTrack track, boolean sparse) {}

    private static LocalStaff localTrack(byte[] ink, int width, int height, float first, float last,
            float firstFloor, float lastFloor, float gap, boolean beamed) {
        var samples = new ArrayList<float[]>();
        for (int i = 0; i <= 6; i++) {
            float fraction = i / 6f;
            float x = first + fraction * (last - first);
            float floor = firstFloor + fraction * (lastFloor - firstFloor);
            var rules = PrintedDirectionStaff.printedRules(ink, width, height, x, floor, gap);
            if (rules != null && Math.abs(rules[0] - floor) <= gap * .28f
                    && Math.abs(rules[1] - gap) <= gap * .12f)
                samples.add(new float[] {x, rules[0], rules[1]});
        }
        if (samples.size() < (beamed ? 4 : 6) || samples.get(0)[0] != first
                || Math.abs(samples.get(samples.size() - 1)[0] - last) > .01f) return null;
        if (samples.size() < 6) {
            // The tangent can hide the center of the rule. Both arms must retain the same five-rule frame.
            if (samples.get(1)[0] > first + (last - first) / 3
                    || samples.get(samples.size() - 2)[0] < last - (last - first) / 3) return null;
            float floor = samples.get(0)[1], rise = samples.get(samples.size() - 1)[1] - floor;
            for (var sample : samples) {
                float fraction = (sample[0] - first) / (last - first);
                if (Math.abs(sample[1] - (floor + fraction * rise)) > gap * .14f
                        || Math.abs(sample[2] - samples.get(0)[2]) > gap * .07f) return null;
            }
        }
        return new LocalStaff(StaffPitchTrack.fromVerifiedSamples(samples), samples.size() < 6);
    }

    private static boolean ownedLowerStaff(StaffPitchTrack track, PrintedSlurOwners.Head first,
            PrintedSlurOwners.Head last, ScoreNoteEvent a, ScoreNoteEvent b, float gap) {
        var left = track.at(first.x());
        var right = track.at(last.x());
        float slope = Math.abs(left[0] - right[0]) / (last.x() - first.x());
        return Math.abs(left[0] - (first.y() + a.staffStep() * left[1] * .5f)) <= gap * .22f
                && Math.abs(right[0] - (last.y() + b.staffStep() * right[1] * .5f)) <= gap * .22f
                && slope >= .025f && slope <= .1f;
    }

    private static boolean agree(StaffPitchTrack raw, StaffPitchTrack prepared,
            float first, float last, float gap) {
        for (int i = 0; i <= 6; i++) {
            float x = first + (last - first) * (i / 6f);
            var a = raw.at(x);
            var b = prepared.at(x);
            if (Math.abs(a[0] - b[0]) > gap * .2f || Math.abs(a[1] - b[1]) > gap * .08f)
                return false;
        }
        return true;
    }

    private record Proof(PrintedSlurContours.Bow bow, ScoreSlurPages.Span span) {}

    /** Trace a short returning stroke through or along the bottom staff rule. */
    private static Proof readRuleCrossing(byte[] ink, byte[] labels, int width, int height,
            StaffPitchTrack track, List<PrintedSlurOwners.Head> lane, PrintedSlurOwners.Head first,
            PrintedSlurOwners.Head last, float gap, int page, boolean beamed, boolean lowerStaff, boolean closingRest) {
        int left = Math.round(first.x()), right = Math.round(last.x());
        float span = right - left;
        if (left < 1 || right >= width - 1 || span < 1) return null;
        int reference = beamed ? referenceStripe(ink, width, height, track, left, right, gap) : -1;
        if (beamed && (reference < 0 || reference > 205)) return null;
        var observations = new ArrayList<PrintedSlurContours.Point>();
        int ridgeCount = 0;
        int detachedLeft = 0, detachedRight = 0;
        for (int x = left; x <= right; x++) {
            float floor = track.at(x)[0];
            int top = Math.round(floor - gap * .79f), bottom = Math.round(floor + gap * 1.65f);
            if (top < 1 || bottom >= height - 1) return null;
            int start = -1, end = -1, ridge = -1, ridgeTone = reference - 30;
            for (int y = top; y <= bottom; y++) {
                int at = y * width + x;
                if (labels[at] != OmrMeasurePostProcessor.SYMBOL) continue;
                int shade = ink[at] & 255;
                if (Math.abs(y - floor) <= gap * .32f) {
                    if (beamed && shade < ridgeTone) {
                        ridge = y;
                        ridgeTone = shade;
                    }
                    continue;
                }
                if (shade > (beamed ? 165 : 150)) continue;
                if (start < 0) start = y;
                else if (y != end + 1) return null;
                end = y;
            }
            if (start >= 0) {
                if (end - start > gap * (closingRest ? .48f : lowerStaff ? .44f : .35f)) return null;
                observations.add(new PrintedSlurContours.Point(x, (start + end) * .5f));
                if (beamed && x - left < span * .24f) detachedLeft++;
                if (beamed && right - x < span * .24f) detachedRight++;
            } else if (ridge >= 0) {
                observations.add(new PrintedSlurContours.Point(x, ridge));
                ridgeCount++;
            }
        }
        if (observations.size() < span * .76f || beamed && (detachedLeft < 5 || detachedRight < 5)) return null;
        var fit = crossingFit(observations, left, span);
        if (fit == null) return null;
        double bend = -fit[2] * .25 / gap;
        if (bend < .60 || bend > .95 || fit[1] < gap * 1.35 || fit[1] + 2 * fit[2] > -gap * 2)
            return null;
        double squared = 0;
        for (var point : observations) {
            float t = (point.x() - left) / span;
            double error = point.y() - crossingY(fit, t);
            if (Math.abs(error) > gap * .18
                    // One shoulder pixel can still be blended with the fitted staff rule.
                    && (Math.abs(point.y() - track.at(point.x())[0]) > gap * .50f
                            || Math.abs(error) > gap * .24)) return null;
            squared += error * error;
        }
        float rms = (float) Math.sqrt(squared / observations.size()) / gap;
        if (rms > .085f) return null;
        var points = new ArrayList<PrintedSlurContours.Point>();
        int seen = 0, overlap = 0, missing = 0;
        for (int x = left; x <= right; x++) {
            float y = (float) crossingY(fit, (x - left) / span);
            float clearance = y - track.at(x)[0];
            boolean observed = seen < observations.size() && observations.get(seen).x() == x;
            if (observed) {
                y = observations.get(seen++).y();
                missing = 0;
            } else if (Math.abs(clearance) <= gap * .35f) {
                // The fitted path must run through printed ink at the ruled crossing.
                int row = Math.round(y);
                if (row < 1 || row >= height - 1) return null;
                int center = row * width + x;
                int shade = Math.min(ink[center] & 255,
                        Math.min(ink[center - width] & 255, ink[center + width] & 255));
                // A closing cap can taper on clear paper just outside the ruled stroke.
                boolean paleClosingTip = closingRest && right - x <= gap * .22f && clearance > 0;
                if (shade > (beamed ? 174 : paleClosingTip ? 165 : 150)) return null;
                overlap++;
            } else {
                // A pale tapered tip or one weak isolated column may fall below the mask threshold.
                boolean tip = beamed && Math.min(x - left, right - x) <= gap * .24f;
                if (++missing > (tip ? 3 : 1)) return null;
            }
            points.add(new PrintedSlurContours.Point(x, y));
        }
        float firstOffset = points.get(0).y() - track.at(left)[0];
        float middleOffset = points.get(points.size() / 2).y() - track.at((left + right) / 2f)[0];
        float lastOffset = points.get(points.size() - 1).y() - track.at(right)[0];
        boolean crossing = overlap + ridgeCount >= 2 && overlap + ridgeCount <= gap * (beamed ? 1.15f : 1.05f)
                && firstOffset >= gap * (beamed ? -.10f : .30f)
                && middleOffset >= gap * .45f && lastOffset <= -gap * .28f;
        if (closingRest)
            crossing = overlap >= 2 && overlap <= gap * 1.5f && firstOffset <= -gap * .28f
                    && middleOffset >= gap * .50f && lastOffset >= gap * .12f;
        boolean tangent = beamed && ridgeCount >= span * .25f && firstOffset <= -gap * .30f
                && lastOffset <= -gap * .30f && Math.abs(middleOffset) <= gap * .28f;
        if (!crossing && !tangent) return null;
        var bow = new PrintedSlurContours.Bow(points, false, (float) bend, rms);
        if (!nearTip(bow.start(), first, gap) || !nearTip(bow.end(), last, gap)) return null;
        var bound = PrintedSlurOwners.bind("printed-page-" + page + "-local-below-" + first.owner(),
                page, bow, lane, ink, width, height, track).span().orElse(null);
        return bound != null && bound.start().noteIndex() == first.owner() && bound.end().noteIndex() == last.owner()
                ? new Proof(bow, bound) : null;
    }

    private static int referenceStripe(byte[] ink, int width, int height, StaffPitchTrack track,
            int left, int right, float gap) {
        int reference = 255;
        for (int side = -1; side <= 1; side += 2) {
            int anchor = side < 0 ? left : right;
            int sum = 0;
            for (int i = 0; i < 3; i++) {
                int x = anchor + side * Math.round(gap * (.8f + i * .24f));
                if (x < 0 || x >= width) return -1;
                int y = Math.round(track.at(x)[0]);
                if (y < 1 || y >= height - 1) return -1;
                int at = y * width + x;
                sum += Math.min(ink[at] & 255, Math.min(ink[at - width] & 255, ink[at + width] & 255));
            }
            reference = Math.min(reference, sum / 3);
        }
        return reference;
    }

    private static double[] crossingFit(List<PrintedSlurContours.Point> points, int left, float span) {
        double x1 = 0, x2 = 0, x3 = 0, x4 = 0, y = 0, xy = 0, xxy = 0;
        double origin = points.get(0).y();
        for (var point : points) {
            double x = (point.x() - left) / span, yy = point.y() - origin;
            double square = x * x;
            x1 += x;
            x2 += square;
            x3 += square * x;
            x4 += square * square;
            y += yy;
            xy += x * yy;
            xxy += square * yy;
        }
        double n = points.size();
        double xx = x2 - x1 * x1 / n, xxx = x3 - x1 * x2 / n, xxxx = x4 - x2 * x2 / n;
        double rhsX = xy - x1 * y / n, rhsXX = xxy - x2 * y / n;
        double determinant = xx * xxxx - xxx * xxx;
        if (Math.abs(determinant) < 1e-8) return null;
        double linear = (rhsX * xxxx - rhsXX * xxx) / determinant;
        double quadratic = (rhsXX * xx - rhsX * xxx) / determinant;
        return new double[] {origin + (y - linear * x1 - quadratic * x2) / n, linear, quadratic};
    }

    private static double crossingY(double[] coefficients, float x) {
        return coefficients[0] + x * (coefficients[1] + x * coefficients[2]);
    }




    private static Proof read(byte[] ink, byte[] labels, int width, int height, StaffPitchTrack track,
            List<PrintedSlurOwners.Head> lane, PrintedSlurOwners.Head first,
            PrintedSlurOwners.Head last, float gap, int page) {
        int left = Math.round(first.x() - gap * .7f), right = Math.round(last.x() + gap * .7f);
        int top = Math.round(Math.min(first.y(), last.y()) + gap * .55f);
        int bottom = Math.round(Math.max(first.y(), last.y()) + gap * 2.8f);
        if (left < 0 || right >= width || top < 0 || bottom >= height) return null;
        var hints = PrintedSlurOwners.headEvidence(lane, ink, width, height, track);
        var scan = PrintedSlurContours.find(ink, labels, width, height, left, top, right, bottom,
                track, null, hints);
        if (scan.limitReached()) return null;
        Proof result = null;
        for (var bow : scan.bows()) {
            if (bow.above() || bow.asymmetric() || bow.bendInGaps() < .58f || bow.bendInGaps() > 1.10f
                    || bow.rmsInGaps() > .115f || !nearTip(bow.start(), first, gap)
                    || !nearTip(bow.end(), last, gap)) continue;
            var binding = PrintedSlurOwners.bind("printed-page-" + page + "-local-below-" + first.owner(),
                    page, bow, lane, ink, width, height, track);
            var span = binding.span().orElse(null);
            if (span == null || span.start().noteIndex() != first.owner()
                    || span.end().noteIndex() != last.owner()) continue;
            if (result != null) return null;
            result = new Proof(bow, span);
        }
        return result;
    }

    private static boolean nearTip(PrintedSlurContours.Point tip, PrintedSlurOwners.Head head, float gap) {
        return Math.abs(tip.x() - head.x()) <= gap * .34f
                && tip.y() - head.y() >= gap * .58f && tip.y() - head.y() <= gap * 1.55f;
    }

    private static boolean sameContour(PrintedSlurContours.Bow raw, PrintedSlurContours.Bow prepared,
            float gap) {
        return prepared != null && Math.abs(raw.start().x() - prepared.start().x()) <= 1
                && Math.abs(raw.end().x() - prepared.end().x()) <= 1
                && Math.abs(raw.start().y() - prepared.start().y()) <= 1.5f
                && Math.abs(raw.end().y() - prepared.end().y()) <= 1.5f
                && Math.abs(raw.bendInGaps() - prepared.bendInGaps()) <= 1.5f / gap;
    }

    /** Once clear of the bottom rule, the corroborating plane must carry the entire returning stroke. */
    private static boolean corroborateDetached(PrintedSlurContours.Bow raw, byte[] ink, int width,
            StaffPitchTrack track) {
        int count = 0, missed = 0, previous = raw.start().x() - 1;
        for (var point : raw.points()) {
            int x = point.x(), y = Math.round(point.y());
            var field = track.at(x);
            if (x != previous + 1 || y - field[0] < field[1] * .4f) return false;
            boolean supported = false;
            for (int yy = y - 1; yy <= y + 1; yy++)
                if ((ink[yy * width + x] & 255) <= 150) supported = true;
            if (!supported && (++missed > 2 || count == 0 || x == raw.end().x())) return false;
            count++;
            previous = x;
        }
        return count >= 30;
    }
}
