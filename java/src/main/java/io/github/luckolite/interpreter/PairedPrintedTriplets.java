// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

/** Historic curled triplet figures above two independently engraved monophonic staves. */
final class PairedPrintedTriplets {
    private record Pair(int upper, int lower, int written) {}
    private record Figure(int start, int count) {}
    private record Bounds(int left, int top, int right, int bottom) {}

    private PairedPrintedTriplets() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, ScoreMeterChange inherited,
            byte[] prepared, byte[] source, int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        if (prepared == null || source == null || prepared.length != (long) width * height
                || source.length != prepared.length || score.measures().isEmpty()) return score;
        score = restLed(score, inherited, source, width, height, staffs);
        var old = score.notes();
        List<ScoreNoteEvent> changed = null;
        var silentBars = new java.util.BitSet();
        for (var rest : score.rests()) {
            int m = rest.measureIndex();
            if (rest.isFullMeasure() && rest.staffCount() == 2 && m >= 0 && m < score.measures().size())
                silentBars.set(m);
        }
        var meter = inherited;
        int next = 0;
        for (int bar = 0; bar < score.measures().size(); bar++) {
            while (next < score.meterChanges().size() && score.meterChanges().get(next).measureIndex() <= bar)
                meter = score.meterChanges().get(next++);
            if (bar == 0 && score.openingPickup() || score.measures().get(bar).cadenceQuarterBeats() != 0) continue;
            if (meter != null && (meter.denominator() != 4 || meter.numerator() < 2 || meter.numerator() > 6)) continue;
            var run = silentBars.get(bar) ? bracketedRun(score, bar, meter == null ? 0 : meter.numerator(),
                    source, width, height, staffs) : List.<Integer>of();
            if (!run.isEmpty()) {
                if (changed == null) changed = new ArrayList<>(old);
                for (int id : run) changed.set(id, old.get(id).withTupletRatio(3, 2));
                continue;
            }
            if (meter == null) continue;
            var row = paired(score, bar);
            if (row.size() < 2 || row.size() > 18) continue;
            int total = row.stream().mapToInt(Pair::written).sum();
            int span = meter.numerator() * 6;
            if (total <= span || (total - span) % 3 != 0) continue;
            var region = score.measures().get(bar);
            var gs = new float[2];
            for (int hand = 0; hand < 2; hand++) {
                int index = hand == 0 ? row.get(0).upper() : row.get(0).lower();
                final int staff = hand;
                var selected = staffs.stream().filter(s -> s.count() == 2 && s.index() == staff
                        && (s.top() + s.bottom()) * .5f / height > region.top()
                        && (s.top() + s.bottom()) * .5f / height < region.bottom())
                        .min(Comparator.comparingDouble(s -> Math.abs(s.top() - old.get(index).pageY() * height))).orElse(null);
                if (selected != null) gs[hand] = selected.gap();
            }
            if (gs[0] < 8 || gs[0] > 30 || gs[1] < 8 || gs[1] > 30) continue;
            var figures = new ArrayList<Figure>();
            for (int i = 0; i < row.size(); i++) {
                int count = 0;
                if (i + 1 < row.size() && row.get(i).written() + row.get(i + 1).written() == 9) count = 2;
                else if (i + 2 < row.size() && row.get(i).written() == 3
                        && row.get(i + 1).written() == 3 && row.get(i + 2).written() == 3
                        && literalTriple(score, row, i)) count = 3;
                if (count == 0 || !pairedFigure(row, i, count, old, region, gs, prepared, source, width, height)) continue;
                figures.add(new Figure(i, count));
            }
            if (figures.isEmpty() || total - figures.size() * 3 != span) continue;
            var claimed = new boolean[row.size()];
            boolean consistent = true;
            for (var figure : figures) for (int i = figure.start(); i < figure.start() + figure.count(); i++) {
                if (claimed[i]) consistent = false;
                claimed[i] = true;
            }
            for (int i = 0; i < row.size(); i++) {
                var pair = row.get(i);
                if (!claimed[i] && (old.get(pair.upper()).tupletDivisor() != 1
                        || old.get(pair.lower()).tupletDivisor() != 1)) consistent = false;
            }
            if (!consistent) continue;
            if (changed == null) changed = new ArrayList<>(old);
            for (int i = 0; i < row.size(); i++) if (claimed[i]) {
                var pair = row.get(i);
                changed.set(pair.upper(), old.get(pair.upper()).withTupletRatio(3, 2));
                changed.set(pair.lower(), old.get(pair.lower()).withTupletRatio(3, 2));
            }
        }
        return changed == null ? score : score.withNotes(changed,
                IntStream.range(0, old.size()).boxed().toList()).withClockContextSource(score.clockContextSource());
    }

    // A leading eighth rest participates in the first triplet. The later
    // beam breaks must repeat at the same phase as the numbered opening.
    private static ScorePageInterpretation restLed(ScorePageInterpretation score, ScoreMeterChange inherited,
            byte[] ink, int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs.size() != 2 || score.openingPickup() || score.rests().size() < 2
                || score.rests().size() > 128 || score.notes().size() > 2048
                || score.rests().stream().noneMatch(ScoreRestEvent::isFullMeasure)
                || score.meterChanges().size() > 1) return score;
        var meter = score.meterChanges().isEmpty() ? inherited : score.meterChanges().get(0);
        if (meter != null && (meter.measureIndex() != 0 || meter.denominator() != 4)) return score;
        int beats = meter == null ? 4 : meter.numerator();
        if (beats < 3 || beats > 6) return score;
        var old = score.notes();
        var rests = new ArrayList<>(score.rests());
        var lines = new ArrayList<List<Integer>>();
        var lead = new ArrayList<Integer>();
        var marked = new java.util.BitSet();
        next: for (int k = 0; k < rests.size(); k++) {
            var r = rests.get(k);
            int m = r.measureIndex(), hand = r.staffIndex();
            if (r.staffCount() != 2 || hand < 0 || hand > 1 || r.durationBeats() != .5 || r.isFullMeasure()
                    || r.positionInMeasure() > .18f || m < 0 || m >= score.measures().size()) continue;
            var bar = score.measures().get(m);
            if (bar.cadenceQuarterBeats() != 0) continue;
            int silent = 0;
            for (var other : rests) if (other != r && other.measureIndex() == m) {
                if (!other.isFullMeasure() || other.staffCount() != 2 || other.staffIndex() != 1 - hand) continue next;
                silent++;
            }
            if (silent != 1) continue;
            var ids = new ArrayList<Integer>();
            for (int i = 0; i < old.size(); i++) {
                var n = old.get(i);
                if (n.measureIndex() != m) continue;
                if (n.staffIndex() != hand || n.staffCount() != 2 || n.crossStaffBeam()
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || n.tupletDivisor() != 1 || n.beamCount() != 1 || n.followingRestBeats() != 0
                        || ScoreNoteTiming.grace(n) || NoteOrnament.tremoloBeams(n.articulations()) != 0) continue next;
                ids.add(i);
            }
            if (ids.size() != 3 * beats - 1) continue;
            ids.sort(Comparator.comparingDouble(i -> old.get(i).positionInMeasure()));
            float gap = staffs.get(hand).gap();
            if (!(gap >= 6 && gap <= 36)) continue;
            var first = old.get(ids.get(0));
            var last = old.get(ids.get(ids.size() - 1));
            float step = (last.positionInMeasure() - r.positionInMeasure()) / ids.size();
            if (first.leadingRestBeats() != .5 || last.positionInMeasure() < .8 || first.stemDirection() != -1) continue;
            int dots = 0, links = 0;
            for (int j = 0; j < ids.size(); j++) {
                var n = old.get(ids.get(j));
                dots += n.augmentationDots();
                if (n.stemDirection() > 0 || j > 0 && n.leadingRestBeats() != 0
                        || Math.abs(n.positionInMeasure() - r.positionInMeasure() - step * (j + 1)) > .28 * step
                        || dots > 1) continue next;
                if (j == 0) continue;
                var prev = old.get(ids.get(j - 1));
                if (PrintedTupletBeamOwner.connectedHeads(ink, w, h, x(bar, prev, w), prev.pageY() * h,
                        x(bar, n, w), n.pageY() * h, gap, -1)) {
                    if ((j + 1) % 3 == 0) continue next;
                    links++;
                }
            }
            if (links < beats) continue;
            if (numeral(ink, w, h, x(bar, first, w), first.pageY() * h, gap, false) != null)
                marked.set(lines.size());
            lines.add(ids);
            lead.add(k);
        }
        if (marked.isEmpty()) return score;
        var notes = new ArrayList<>(old);
        for (int i = 0; i < lines.size(); i++) {
            var line = lines.get(i);
            if (!marked.get(i)) {
                // A damaged numeral may borrow only from an independently
                // numbered copy with the same pitches, spacing and beam phase.
                boolean match = false;
                for (int j = marked.nextSetBit(0); j >= 0 && !match; j = marked.nextSetBit(j + 1)) {
                    match = true;
                    for (int k = 0; k < line.size(); k++) {
                        var a = old.get(line.get(k));
                        var b = old.get(lines.get(j).get(k));
                        if (a.staffIndex() != b.staffIndex() || a.staffStep() != b.staffStep()
                                || Math.abs(a.positionInMeasure() - b.positionInMeasure()) > .025f) {
                            match = false;
                            break;
                        }
                    }
                }
                if (!match) continue;
            }
            int k = lead.get(i);
            var r = rests.get(k);
            rests.set(k, new ScoreRestEvent(r.measureIndex(), r.positionInMeasure(), r.pageY(),
                    r.pageHeight(), r.staffIndex(), 2, 1.0 / 3));
            for (int id : line) notes.set(id, old.get(id).withoutAugmentationDots().withTupletRatio(3, 2)
                    .withLeadingRest(id == line.get(0) ? 1f / 3 : 0));
        }
        return score.withNotes(notes, IntStream.range(0, notes.size()).boxed().toList())
                .withRests(rests).withClockContextSource(score.clockContextSource());
    }


    // One active staff can carry a numbered beam over a whole-measure rest.
    // Meter alone cannot distinguish a triplet from an overlapping voice.
    private static List<Integer> bracketedRun(ScorePageInterpretation score, int bar, int beats,
            byte[] ink, int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        int silent = -1;
        double total = 0;
        for (var r : score.rests()) {
            if (r.measureIndex() != bar) continue;
            if (r.staffCount() != 2 || r.staffIndex() < 0 || r.staffIndex() > 1) return List.of();
            if (r.isFullMeasure()) {
                if (silent != -1) return List.of();
                silent = r.staffIndex();
            } else total += r.durationBeats();
        }
        if (silent < 0) return List.of();
        int hand = 1 - silent;
        var row = new ArrayList<Integer>();
        var notes = score.notes();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() != bar) continue;
            if (n.staffCount() != 2 || n.staffIndex() != hand || n.crossStaffBeam()
                    || n.tupletDivisor() != 1 || n.tupletNormalNotes() != 1
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || (n.articulations() & NoteOrnament.GRACE) != 0) return List.of();
            total += ScoreNoteTiming.writtenDurationBeats(n);
            row.add(i);
        }
        if (beats == 0 && row.size() >= 3) beats = precedingSpan(score, bar);
        if (beats == 0 || row.size() < 3 || row.size() > 18 || Math.abs(total - beats - .5) > .001) return List.of();
        row.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
        var region = score.measures().get(bar);
        float gap = 0;
        for (var staff : staffs) {
            float center = (staff.top() + staff.bottom()) * .5f / height;
            if (staff.index() != hand || staff.count() != 2 || center <= region.top() || center >= region.bottom()) continue;
            if (gap != 0) return List.of();
            gap = staff.gap();
        }
        if (!(gap >= 6 && gap <= 36)) return List.of();
        float[] x = new float[row.size()], y = new float[row.size()];
        for (int i = 0; i < row.size(); i++) {
            var n = notes.get(row.get(i));
            x[i] = (region.left() + n.positionInMeasure() * (region.right() - region.left())) * width;
            y[i] = n.pageY() * height;
            if (i > 0 && x[i] - x[i - 1] < gap) return List.of();
        }
        List<Integer> found = List.of();
        for (int i = 0; i + 2 < row.size(); i++) {
            int stem = notes.get(row.get(i)).stemDirection();
            if (Math.abs(stem) != 1) continue;
            boolean eligible = true;
            for (int j = i; j <= i + 2; j++) {
                var n = notes.get(row.get(j));
                if (n.stemDirection() != stem || n.beamCount() != 1 || n.augmentationDots() != 0
                        || ScoreNoteTiming.writtenDurationBeats(n) != .5
                        || Math.abs(y[j] - y[i]) > .35f * gap) eligible = false;
            }
            if (!eligible || x[i + 2] - x[i] < 4 * gap || x[i + 2] - x[i] > 14 * gap) continue;
            for (var rest : score.rests()) {
                if (rest.measureIndex() != bar || rest.isFullMeasure()) continue;
                if (rest.staffIndex() != hand || rest.positionInMeasure() >= notes.get(row.get(i)).positionInMeasure()
                        && rest.positionInMeasure() <= notes.get(row.get(i + 2)).positionInMeasure()) eligible = false;
            }
            if (!eligible) continue;
            for (int j = Math.max(0, i - 1); j <= Math.min(row.size() - 2, i + 2); j++) {
                boolean linked = PrintedTupletBeamOwner.connectedHeads(
                        ink, width, height, x[j], y[j], x[j + 1], y[j + 1], gap, stem);
                if (linked != (j == i || j == i + 1)) eligible = false;
            }
            if (!eligible || !numberedHook(ink, width, height, x[i], x[i + 2], y[i], gap, stem)) continue;
            if (!found.isEmpty()) return List.of();
            found = row.subList(i, i + 3);
        }
        return found;
    }

    // A cropped system may have no inherited meter. Require independent
    // agreement of both staves in the preceding bar without setting a meter.
    private static int precedingSpan(ScorePageInterpretation score, int bar) {
        if (bar == 0 || bar == 1 && score.openingPickup()
                || score.measures().get(bar - 1).cadenceQuarterBeats() != 0) return 0;
        double[] beats = new double[2];
        for (var rest : score.rests()) {
            if (rest.measureIndex() != bar - 1) continue;
            if (rest.staffCount() != 2 || rest.staffIndex() < 0 || rest.staffIndex() > 1 || rest.isFullMeasure()) return 0;
            beats[rest.staffIndex()] += rest.durationBeats();
        }
        var sorted = score.notes().stream().filter(n -> n.measureIndex() == bar - 1)
                .sorted(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure)).toList();
        ScoreNoteEvent[] previous = new ScoreNoteEvent[2];
        for (var n : sorted) {
            int staff = n.staffIndex();
            if (n.staffCount() != 2 || staff < 0 || staff > 1 || n.crossStaffBeam()
                    || n.tupletDivisor() != 1 || (n.articulations() & NoteOrnament.GRACE) != 0) return 0;
            double duration = ScoreNoteTiming.writtenDurationBeats(n);
            var last = previous[staff];
            if (last != null && n.positionInMeasure() - last.positionInMeasure() < .025f) {
                if (duration != ScoreNoteTiming.writtenDurationBeats(last)) return 0;
            } else {
                previous[staff] = n;
                beats[staff] += duration;
            }
        }
        return previous[0] != null && previous[1] != null && beats[0] == beats[1]
                && beats[0] >= 2 && beats[0] <= 6 && beats[0] == Math.rint(beats[0]) ? (int) beats[0] : 0;
    }

    private static boolean numberedHook(byte[] ink, int w, int h, float first, float last,
            float head, float gap, int stem) {
        float left = first + stem * .6f * gap, right = last + stem * .6f * gap;
        float mid = (left + right) * .5f;
        int near = Math.round(head - stem * 3 * gap), far = Math.round(head - stem * 7 * gap);
        var crop = RawNumeralComponents.captureWindow(ink, w, h, Math.round(left - gap),
                Math.min(near, far), Math.round(right + gap), Math.max(near, far), 165);
        if (crop == null) return false;
        for (var line : crop.components()) {
            if (Math.abs(line.left - left) > gap * .55f || Math.abs(line.right - right) > gap * .55f
                    || line.bottom - line.top < gap * .6f || line.bottom - line.top > gap * 1.7f) continue;
            int base = stem < 0 ? line.bottom : line.top;
            int[] depth = new int[line.right - line.left + 1];
            for (int i = 0; i < line.size(); i++) {
                int p = line.pixel(i), x = p % w - line.left;
                depth[x] = Math.max(depth[x], 1 + Math.abs(p / w - base));
            }
            boolean l = false, r = false, straight = true;
            for (int i = 0; i < depth.length; i++) {
                if (depth[i] < gap * .55f) continue;
                if (i < gap * .4f) l = true;
                else if (depth.length - 1 - i < gap * .4f) r = true;
                else straight = false;
            }
            if (!l || !r || !straight) continue;
            int edge = base + stem * Math.round(gap * 2.2f);
            int inner = base + stem * Math.round(gap * .26f);
            for (int level : new int[]{165, 200}) {
                var glyphs = RawNumeralComponents.captureWindow(ink, w, h, Math.round(mid - gap * 1.3f),
                        Math.min(edge, inner), Math.round(mid + gap * 1.3f), Math.max(edge, inner), level);
                if (glyphs == null) continue;
                for (var c : glyphs.components()) {
                    if (Math.abs((c.left + c.right) * .5f - mid) > gap * .45f
                            || c.bottom - c.top < gap * .75f || c.bottom - c.top > gap * 1.8f
                            || c.top == glyphs.top || c.bottom == glyphs.bottom) continue;
                    if (historicalThree(c, w)) return true;
                }
            }
        }
        return false;
    }

    private static List<Pair> paired(ScorePageInterpretation score, int bar) {
        if (score.rests().stream().anyMatch(r -> r.measureIndex() == bar)) return List.of();
        var notes = score.notes();
        var upper = new ArrayList<Integer>();
        var lower = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() != bar) continue;
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1 || written(n) == 0) return List.of();
            (n.staffIndex() == 0 ? upper : lower).add(i);
        }
        if (upper.size() != lower.size()) return List.of();
        var order = Comparator.comparingDouble((Integer i) -> notes.get(i).positionInMeasure());
        upper.sort(order); lower.sort(order);
        var pairs = new ArrayList<Pair>();
        float last = -.1f;
        for (int i = 0; i < upper.size(); i++) {
            var a = notes.get(upper.get(i)); var b = notes.get(lower.get(i));
            if (written(a) != written(b) || Math.abs(a.positionInMeasure() - b.positionInMeasure()) > .025f
                    || a.positionInMeasure() - last < .045f) return List.of();
            last = a.positionInMeasure();
            pairs.add(new Pair(upper.get(i), lower.get(i), written(a)));
        }
        return pairs;
    }

    private static int written(ScoreNoteEvent n) {
        if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                || n.stemDirection() == 0 || n.crossStaffBeam() || n.augmentationDots() != 0
                || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0 || ScoreNoteTiming.grace(n)
                || n.tupletDivisor() != 1 && (n.tupletDivisor() != 3 || n.tupletNormalNotes() != 2)) return 0;
        if (n.beamCount() == 0 && n.unbeamedDurationBeats() == 1) return 6;
        return n.beamCount() == 1 && n.unbeamedDurationBeats() == 0 ? 3 : 0;
    }

    private static boolean literalTriple(ScorePageInterpretation score, List<Pair> pairs, int start) {
        var source = score.beamSource();
        if (source.noteOrigins().size() != score.notes().size()) return false;
        for (int staff = 0; staff < 2; staff++) {
            var anchors = new ArrayList<ScoreBeamSource.Anchor>();
            for (int i = start; i < start + 3; i++) {
                var origin = source.noteOrigins().get(staff == 0 ? pairs.get(i).upper() : pairs.get(i).lower());
                if (origin.isEmpty()) return false;
                anchors.add(origin.get());
            }
            if (source.groups().stream().noneMatch(g -> g.bridges().equals(List.of(1, 1)) && g.hooks().isEmpty()
                    && g.columns().stream().map(ScoreBeamSource.Column::members).toList()
                            .equals(anchors.stream().map(List::of).toList()))) return false;
        }
        return true;
    }

    private static boolean pairedFigure(List<Pair> row, int start, int count, List<ScoreNoteEvent> notes,
            MeasureRegion bar, float[] gaps, byte[] prepared, byte[] source, int width, int height) {
        Bounds upper = null;
        for (int staff = 0; staff < 2; staff++) {
            var a = notes.get(staff == 0 ? row.get(start).upper() : row.get(start).lower());
            var z = notes.get(staff == 0 ? row.get(start + count - 1).upper() : row.get(start + count - 1).lower());
            float gap = gaps[staff], left = x(bar, a, width), right = x(bar, z, width);
            if (right - left < gap * 1.5f || right - left > gap * (count == 2 ? 6 : 9)) return false;
            float mid = count == 2 ? (left + right) * .5f
                    : x(bar, notes.get(staff == 0 ? row.get(start + 1).upper() : row.get(start + 1).lower()), width);
            float head = Math.min(a.pageY(), z.pageY()) * height;
            if (count == 3) head = Math.min(head, notes.get(staff == 0 ? row.get(start + 1).upper()
                    : row.get(start + 1).lower()).pageY() * height);
            var original = numeral(source, width, height, mid, head, gap, count == 2);
            var other = numeral(prepared, width, height, mid, head, gap, count == 2);
            if (original == null || other == null || Math.abs(center(original) - center(other)) > gap * .25f
                    || Math.abs(original.top() - other.top()) > gap * .25f) return false;
            if (upper != null && Math.abs(center(upper) - center(original)) > gap * .45f) return false;
            upper = original;
        }
        return true;
    }

    private static float x(MeasureRegion bar, ScoreNoteEvent n, int width) {
        return (bar.left() + (bar.right() - bar.left()) * n.positionInMeasure()) * width;
    }

    private static float center(Bounds b) { return (b.left() + b.right()) * .5f; }

    private static Bounds numeral(byte[] gray, int width, int height, float mid, float head, float gap, boolean arc) {
        int left = Math.max(0, Math.round(mid - gap * 1.5f));
        int right = Math.min(width - 1, Math.round(mid + gap * 1.5f));
        int top = Math.max(0, Math.round(head - gap * 3.5f));
        int bottom = Math.min(height - 1, Math.round(head - gap * .3f));
        if (right <= left || bottom <= top) return null;
        for (int cutoff : new int[]{165, 185, 145, 128}) {
            Bounds found = null;
            for (var c : RawNumeralComponents.captureLongWindow(gray, width, height, left, top, right, bottom, cutoff).components()) {
                int w = c.right - c.left + 1, h = c.bottom - c.top + 1;
                if (w < gap * .55f || w > gap * 1.45f || h < gap * .70f || h > gap * 1.6f
                        || c.left <= left || c.right >= right || c.top <= top || c.bottom >= bottom
                        || Math.abs((c.left + c.right) * .5f - mid) > gap * .75f) continue;
                if (!TripletRhythmDetector.isIsolatedThree(c, width) && !historicalThree(c, width)) continue;
                if (arc && !curvedCap(gray, width, height, gap, c)) continue;
                if (found != null) return null;
                found = new Bounds(c.left, c.top, c.right, c.bottom);
            }
            if (found != null) return found;
        }
        return null;
    }

    // Thick, italic metal-type threes have ball terminals inside the two left
    // pockets. Their bowls retain open rows, unlike a closed eight or six.
    static boolean historicalThree(RawNumeralComponents.Component c, int width) {
        int w = c.right - c.left + 1, h = c.bottom - c.top + 1;
        if (w < 6 || h < 7 || w < h * .62f || w > h * 1.25f) return false;
        var pixels = new boolean[w * h];
        for (int i = 0; i < c.size(); i++) { int p = c.pixel(i); pixels[(p / width - c.top) * w + p % width - c.left] = true; }
        int upperOpen = 0, lowerOpen = 0, upperPocket = 0, lowerPocket = 0, waist = w;
        int upperRight = 0, lowerRight = 0;
        for (int y = 0; y < h; y++) {
            int first = w, last = -1, pocket = 0, previous = -1;
            for (int x = 0; x < w; x++) if (pixels[y * w + x]) {
                if (previous >= 0) pocket = Math.max(pocket, x - previous - 1);
                previous = x; first = Math.min(first, x); last = x;
            }
            if (last < 0) continue;
            boolean open = first >= w * .37f && last >= w * .65f;
            boolean curled = pocket >= w * .12f && last >= w * .65f;
            float at = y / (float) h;
            if (at >= .14f && at < .44f) { if (open) upperOpen++; if (curled) upperPocket++; upperRight = Math.max(upperRight, last); }
            if (at >= .48f && at < .88f) { if (open) lowerOpen++; if (curled) lowerPocket++; lowerRight = Math.max(lowerRight, last); }
            if (at >= .37f && at < .63f) waist = Math.min(waist, last);
        }
        return upperOpen >= Math.max(1, (int)Math.ceil(h * .07f)) && lowerOpen >= 1
                && upperPocket >= 1 && lowerPocket >= Math.max(2, (int)Math.ceil(h * .13f))
                && upperRight >= w * .80f && lowerRight >= w * .68f && waist >= w * .55f;
    }

    private static boolean curvedCap(byte[] gray, int width, int height, float gap, RawNumeralComponents.Component digit) {
        float mid = (digit.left + digit.right) * .5f;
        int left = Math.max(0, Math.round(mid - gap * 1.7f)), right = Math.min(width - 1, Math.round(mid + gap * 1.7f));
        int top = Math.max(0, Math.round(digit.top - gap * 1.5f)), bottom = digit.top - Math.max(1, Math.round(gap * .05f));
        if (right <= left || bottom <= top || bottom >= height) return false;
        for (var c : RawNumeralComponents.captureLongWindow(gray, width, height, left, top, right, bottom, 165).components()) {
            int w = c.right - c.left + 1, h = c.bottom - c.top + 1;
            if (w < gap * 1.25f || w > gap * 3.0f || h < gap * .12f || h > gap * .85f
                    || Math.abs((c.left + c.right) * .5f - mid) > gap * .35f) continue;
            int l = Integer.MAX_VALUE, r = Integer.MAX_VALUE, middle = Integer.MAX_VALUE;
            for (int i = 0; i < c.size(); i++) {
                int pix = c.pixel(i), x = pix % width, y = pix / width;
                if (x < c.left + w * .18f) l = Math.min(l, y);
                if (x > c.right - w * .18f) r = Math.min(r, y);
                if (Math.abs(x - mid) < w * .18f) middle = Math.min(middle, y);
            }
            if (l != Integer.MAX_VALUE && r != Integer.MAX_VALUE && middle != Integer.MAX_VALUE
                    && l - middle >= gap * .08f && r - middle >= gap * .08f) return true;
        }
        return false;
    }
}
