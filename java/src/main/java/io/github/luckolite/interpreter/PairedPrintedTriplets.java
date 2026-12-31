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
        return apply(score, inherited, null, prepared, source, width, height, staffs);
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score, ScoreMeterChange inherited,
            byte[] labels, byte[] prepared, byte[] source, int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        if (prepared == null || source == null || prepared.length != (long) width * height
                || source.length != prepared.length || score.measures().isEmpty()) return score;
        score = FusedSixteenths.apply(score, labels, source, width, height, staffs);
        var omitted = new java.util.BitSet();
        var added = new ArrayList<ScoreNoteEvent>();
        var parallel = ParallelOctavePulses.resolve(score.notes(), score.measures(), score.meterChanges(),
                inherited, labels, source, width, height, staffs, omitted, added);
        if (parallel != score.notes()) {
            var context = score.clockContextSource();
            for (int i = omitted.nextSetBit(0); i >= 0; i = omitted.nextSetBit(i + 1))
                if (context.ownsNote(i)) omitted.clear(i);
            var owners = new ArrayList<Integer>();
            var result = new ArrayList<ScoreNoteEvent>();
            for (int i = 0; i < parallel.size(); i++) {
                if (omitted.get(i)) continue;
                owners.add(i);
                result.add(parallel.get(i));
            }
            for (var n : added) {
                int i = result.size();
                while (i > 0 && (result.get(i - 1).measureIndex() > n.measureIndex()
                        || result.get(i - 1).measureIndex() == n.measureIndex()
                        && result.get(i - 1).positionInMeasure() > n.positionInMeasure())) i--;
                result.add(i, n);
                owners.add(i, -1);
            }
            score = score.withNotes(result, owners).withClockContextSource(
                    omitted.isEmpty() && added.isEmpty() ? context : context.afterNoteInsertions(owners));
        }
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

    // A lower moving line may be one complete beam while a longer upper
    // voice spans its attacks. Read the number at the rail, not at the
    // arithmetic centre of all notes in the bar.
    static ScorePageInterpretation numberedDyads(ScorePageInterpretation score,
            byte[] prepared, byte[] raw, int width, int height) {
        var beams = score.beamSource();
        if (raw == prepared || score.notes().size() > 2048 || beams.groups().isEmpty()) return score;
        var notes = score.notes();
        List<ScoreNoteEvent> changed = null;
        List<ScoreBeamSource.Group> groups = null;
        int index = -1;
        outer: for (var run : beams.resolve().groups()) {
            index++;
            var group = run.source();
            if (run.columns().size() != 3 || group.tupletMark() != null || !group.hooks().isEmpty()
                    || run.bridgeMask(0) != 1 || run.bridgeMask(1) != 1) continue;
            int measure = -1;
            float gap = 0, bottom = 0;
            float[] positions = new float[3];
            for (int k = 0; k < 3; k++) {
                var c = run.columns().get(k);
                if (c.owners().size() != 2 || c.source().members().size() != 2) continue outer;
                var a = notes.get(c.owners().get(0));
                var b = notes.get(c.owners().get(1));
                if (k == 0) measure = a.measureIndex();
                if (measure < 0 || measure >= score.measures().size()) continue outer;
                for (int owner : c.owners()) {
                    var n = notes.get(owner);
                    if (n.measureIndex() != measure || n.staffCount() != 2 || n.staffIndex() != 0
                            || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                            || n.stemDirection() > 0 || n.augmentationDots() != 0 || n.beamCount() != 1
                            || n.tupletDivisor() != 1 || n.crossStaffBeam() || n.harmonicSemitones() != 0
                            || n.followingRestBeats() != 0 || n.leadingRestBeats() != 0) continue outer;
                }
                int steps = a.staffStep() - b.staffStep();
                if (a.stemDirection() + b.stemDirection() >= 0 || Math.abs(steps) < 2) continue outer;
                float g = (b.pageY() - a.pageY()) * 2 * height / steps;
                if (!(g >= 8 && g <= 28) || k > 0 && Math.abs(g - gap) > .18f * gap) continue outer;
                gap = (gap * k + g) / (k + 1);
                bottom = Math.max(bottom, Math.max(a.pageY(), b.pageY()) * height);
                var bar = score.measures().get(measure);
                positions[k] = x(bar, a, width);
                if (Math.abs(positions[k] - x(bar, b, width)) > .26f * gap) continue outer;
            }
            float span = positions[2] - positions[0];
            if (span < 3 * gap || span > 12 * gap
                    || Math.abs(positions[1] - positions[0] - span / 2) > .4f * gap) continue;
            float mid = positions[1] - .6f * gap;
            var a = numeralUnderBeam(raw, width, height, mid, span, bottom, gap);
            if (a == null) continue;
            var b = numeralUnderBeam(prepared, width, height, mid, span, bottom, gap);
            if (b == null || Math.abs(center(a) - center(b)) > .2f * gap || Math.abs(a.top - b.top) > .2f * gap)
                continue;
            if (changed == null) {
                changed = new ArrayList<>(notes);
                groups = new ArrayList<>(beams.groups());
            }
            for (var c : run.columns()) for (int id : c.owners())
                changed.set(id, notes.get(id).withTupletRatio(3, 2));
            groups.set(index, new ScoreBeamSource.Group(group.id(), group.columns(), group.bridges(),
                    group.hooks(), ScoreBeamSource.TupletMark.NUMBERED));
        }
        return changed == null ? score : score.withRestTiming(changed, score.rests())
                .withBeamSource(new ScoreBeamSource(groups, beams.detachedColumns(), beams.noteOrigins()));
    }

    private static Bounds numeralUnderBeam(byte[] ink, int w, int h, float mid, float span, float head, float gap) {
        int left = Math.round(mid - 1.3f * gap), right = Math.round(mid + 1.3f * gap);
        int first = Math.round(mid - span * .4f), last = Math.round(mid + span * .4f);
        int top = Math.round(head + gap * 2), bottom = Math.round(head + 6 * gap);
        if (Math.min(left, first) < 0 || Math.max(right, last) >= w || top < 0 || bottom >= h) return null;
        int rail = -1, thickness = 0;
        for (int y = top; y < head + 4 * gap; y++) {
            int hits = 0;
            for (int x = first; x <= last; x++) if ((ink[y * w + x] & 255) < 150) hits++;
            if (hits < (last - first + 1) * .9f) thickness = 0;
            else if (++thickness >= gap * .2f) rail = y;
        }
        if (rail < 0) return null;
        Bounds found = null;
        for (var c : RawNumeralComponents.captureLongWindow(ink, w, h, left, top, right, bottom, 215).components()) {
            int width = c.right - c.left + 1, height = c.bottom - c.top + 1;
            if (c.top <= rail || c.top - rail > gap || c.bottom >= bottom
                    || height < gap * .85f || height > gap * 1.8f || width < .32f * gap || width > 1.25f * gap
                    || Math.abs((c.left + c.right) * .5f - mid) > gap * .42f
                    || !rightLobe(c, w, width, height) || !TripletRhythmDetector.isIsolatedThree(c, w)) continue;
            if (found != null) return null;
            found = new Bounds(c.left, c.top, c.right, c.bottom);
        }
        return found;
    }


    // A pale italic two can also survive the shape test, but its lower
    // stroke descends left instead of curving back down the right side.
    private static boolean rightLobe(RawNumeralComponents.Component c, int stride, int width, int height) {
        int rows = 0;
        for (int i = 0; i < c.size(); i++) {
            int p = c.pixel(i), y = p / stride - c.top;
            if (y >= .6f * height && y < .70f * height && p % stride - c.left >= .70f * width) rows |= 1 << y;
        }
        return Integer.bitCount(rows) >= 2;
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

    /** Confirm parallel octave triplets without absorbing a sustained voice in the same bar. */
    static final class ParallelOctavePulses {
        private ParallelOctavePulses() {}

        private record Pair(int high, int low) {}
        private record Column(Pair upper, Pair lower) {
            Pair staff(int index) { return index == 0 ? upper : lower; }
        }

        static List<ScoreNoteEvent> resolve(List<ScoreNoteEvent> notes, List<MeasureRegion> measures,
                List<ScoreMeterChange> meters, ScoreMeterChange inherited, byte[] labels, byte[] raw,
                int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
            return resolve(notes, measures, meters, inherited, labels, raw, w, h, staffs, new java.util.BitSet(), new ArrayList<>());
        }

        static List<ScoreNoteEvent> resolve(List<ScoreNoteEvent> notes, List<MeasureRegion> measures,
                List<ScoreMeterChange> meters, ScoreMeterChange inherited, byte[] labels, byte[] raw,
                int w, int h, List<PlayingTechniqueDetector.Staff> staffs, java.util.BitSet omitted, List<ScoreNoteEvent> added) {
            if (raw == null || raw.length != (long) w * h || notes.size() < 12) return notes;
            int next = 0, end = 0;
            ScoreMeterChange meter = inherited;
            List<ScoreNoteEvent> edited = null;
            for (int bar = 0; bar < measures.size(); bar++) {
                while (next < meters.size() && meters.get(next).measureIndex() <= bar) meter = meters.get(next++);
                int begin = end;
                while (end < notes.size() && notes.get(end).measureIndex() == bar) end++;
                if (meter == null || meter.denominator() != 2 && meter.denominator() != 4) continue;
                int beats = (int) meter.quarterBeats();
                var region = measures.get(bar);
                if (beats < 2 || beats > 6 || region.cadenceQuarterBeats() != 0) continue;
                if (end - begin == beats * 6) {
                    var dyads = opposingOctaves(notes, begin, end, beats, region, raw, w, h, staffs);
                    if (dyads.isEmpty()) continue;
                    if (edited == null) edited = new ArrayList<>(notes);
                    writeOctaves(notes, edited, dyads, region, labels, raw, w, h, staffs);
                    continue;
                }
                if (end - begin < beats * 11 || end - begin > beats * 15) continue;
                var columns = columns(notes, begin, end, beats);
                var close = finalChord(notes, begin, end, beats, columns);
                if (!close.isEmpty()) columns = columns.subList(0, (beats - 1) * 3);
                else if (columns.size() != 3 * beats) continue;
                float gap = octaveSpacing(columns, notes, h);
                if (!(gap >= 4 && gap <= 56) || !completeBeams(columns, notes, region, raw, w, h, gap)) continue;
                if (edited == null) edited = new ArrayList<>(notes);
                int addedStart = added.size();
                if (close.isEmpty())
                    heldPairs(notes, edited, columns, begin, end, region, labels, raw, w, h, gap, omitted, added);
                else
                    countervoice(notes, edited, begin, end, columns, region, labels, w, h, gap, omitted);
                for (int i : close) edited.set(i, plain(notes.get(i), 1, 1));
                for (var col : columns) {
                    int base = notes.get(col.upper.high).staffStep();
                    boolean matched = col.upper.low >= 0 && col.lower.low >= 0
                            && base == notes.get(col.lower.high).staffStep() + 2
                            && (notes.get(col.upper.low).staffStep() == base - 7
                                || notes.get(col.lower.low).staffStep() == base - 9);
                    for (int staff = 0; staff < 2; staff++) {
                        var pair = col.staff(staff);
                        var high = notes.get(pair.high);
                        if (pair.low >= 0 && (matched || col.staff(1 - staff).low < 0)
                                && high.octaveShift() != 0 && notes.get(pair.low).octaveShift() == 0
                                && notes.get(col.staff(1 - staff).high).octaveShift() == 0
                                && (col.staff(1 - staff).low < 0 || notes.get(col.staff(1 - staff).low).octaveShift() == 0))
                            high = high.withOctaveShift(0);
                        edited.set(pair.high, eighth(high, 1));
                        if (pair.low < 0) {
                            var peer = col.staff(1 - staff);
                            var a = notes.get(peer.high);
                            var b = notes.get(peer.low);
                            float y = high.pageY() + b.pageY() - a.pageY();
                            if (labels == null || labels.length != raw.length || y >= 1 || y <= high.pageY()
                                    || a.staffStep() - b.staffStep() != 7
                                    || Math.abs((y - high.pageY()) * h / gap - 3.5f) > .35f
                                    || high.staffStep() - a.staffStep() != 2 - 4 * staff) continue;
                            int sign = high.writtenAccidental() == b.writtenAccidental() ? high.writtenAccidental() : KEY;
                            var member = new ScoreNoteEvent(bar, high.positionInMeasure(), high.staffStep() - 7,
                                    staff, 2, y, false, 0, 1, sign, 0, 1, 0, 0, high.clefBottomDiatonic());
                            if (headArea(member, region, labels, w, h, gap) >= .25f)
                                added.add(eighth(member, 1));
                            continue;
                        }
                        var low = notes.get(pair.low);
                        // Three agreeing heads plus the printed octave span disambiguate
                        // rounding at the far end of a ledger stack.
                        if (matched && Math.abs((low.pageY() - high.pageY()) * h / gap - 3.5f) < .32f)
                            low = low.withStaffStep(high.staffStep() - 7);
                        edited.set(pair.low, eighth(low, 1));
                    }
                }
                parallelSigns(edited, columns, region, labels, raw, w, h, gap);
                counterSigns(edited, begin, end, added, addedStart, omitted, region, labels, raw, w, h, gap);
            }
            return edited == null ? notes : List.copyOf(edited);
        }

        // The countervoice may be assembled from one recovered half and one
        // existing head. Read its signs only after both owners are known.
        private static void counterSigns(List<ScoreNoteEvent> edited, int begin, int end,
                List<ScoreNoteEvent> added, int start, java.util.BitSet omitted, MeasureRegion bar,
                byte[] labels, byte[] raw, int w, int h, float g) {
            if (labels == null || labels.length != raw.length || g < 10) return;
            int limit = end + added.size() - start;
            for (int i = begin; i < limit; i++) {
                var a = i < end ? edited.get(i) : added.get(start + i - end);
                if (a.staffIndex() != 0 || i < end && omitted.get(i)
                        || a.stemDirection() != -1 || a.beamCount() != 0) continue;
                for (int j = begin; j < limit; j++) {
                    var b = j < end ? edited.get(j) : added.get(start + j - end);
                    if (b.staffIndex() != 1 || j < end && omitted.get(j) || b.stemDirection() != -1
                            || b.beamCount() != 0 || b.unbeamedDurationBeats() != a.unbeamedDurationBeats()
                            || Math.abs(x(bar, a, w) - x(bar, b, w)) > .45f * g
                            || a.clefBottomDiatonic() + a.staffStep()
                                - b.clefBottomDiatonic() - b.staffStep() != 14) continue;
                    int sign = counterSign(a, b, bar, labels, raw, w, h, g);
                    if (sign == KEY) continue;
                    if (i < end) edited.set(i, a.withWrittenAccidental(sign));
                    else added.set(start + i - end, a.withWrittenAccidental(sign));
                    if (j < end) edited.set(j, b.withWrittenAccidental(sign));
                    else added.set(start + j - end, b.withWrittenAccidental(sign));
                    break;
                }
            }
        }

        private static int counterSign(ScoreNoteEvent a, ScoreNoteEvent b, MeasureRegion bar,
                byte[] labels, byte[] raw, int w, int h, float g) {
            int first = a.writtenAccidental(), second = b.writtenAccidental();
            if (first != KEY && second != KEY) return KEY;
            var upper = mark(a, bar, labels, raw, w, h, g);
            var lower = mark(b, bar, labels, raw, w, h, g);
            for (var sign : new Mark[]{upper, lower})
                if (sign.area < .65f * g * g || sign.top < g || sign.bottom < .6f * g) return KEY;
            if (first != KEY || second != KEY) {
                int sign = first == KEY ? second : first;
                return sign == ScoreNoteEvent.ACCIDENTAL_SHARP || sign == ScoreNoteEvent.ACCIDENTAL_FLAT
                        ? sign : KEY;
            }
            if (!upper.bands || !lower.bands) return KEY;
            for (var n : new ScoreNoteEvent[]{a, b})
                if (!staggeredArms(raw, w, h, Math.round(x(bar, n, w)), Math.round(n.pageY() * h), g))
                    return KEY;
            return ScoreNoteEvent.ACCIDENTAL_NATURAL;
        }

        // A staff rule through a natural closes its centre. Its two bands
        // must still join the staggered upper-left and lower-right arms.
        private static boolean staggeredArms(byte[] raw, int w, int h, int x, int y, float gap) {
            if (x < 2.2f * gap || x >= w || y < 2 * gap || y + 2 * gap >= h) return false;
            int r = Math.round(.27f * gap);
            for (int cx = x - Math.round(1.8f * gap); cx < x - 1.05f * gap; cx++) {
                int sides = 0;
                for (int side = -1; side <= 1; side += 2) {
                    int band = (y + side * Math.round(.4f * gap)) * w + cx;
                    int dark = 0, arm = 0;
                    for (int j = -r; j <= r; j++) if ((raw[band+j] & 255) < 148) dark++;
                    if (dark < 1.6f * r) break;
                    for (int dy = Math.round(.92f * gap); dy < 1.6f * gap; dy++) {
                        int at = (y + side * dy) * w + cx;
                        if ((raw[at+side*r] & 255) < 145 && (raw[at-side*r] & 255) > 165) arm++;
                    }
                    if (arm >= Math.max(3, .15f * gap)) sides++;
                }
                if (sides == 2) return true;
            }
            return false;
        }

        private static boolean cross(byte[] raw, int w, int h, float g, int x, int y) {
            if (x < 2.2f * g || x >= w || y < g || y >= h - g) return false;
            int d = Math.round(.29f * g), r = Math.round(.41f * g);
            for (int cx = x - Math.round(1.68f * g); cx <= x - 1.04f * g; cx++) {
                for (int cy = y - Math.round(.17f * g); cy <= y + .19f * g; cy++) {
                    int c = cy * w + cx;
                    if ((raw[c] & 255) > 160 || (raw[c - r] & 255) < 145 || (raw[c + r] & 255) < 145
                            || (raw[c - d * w] & 255) < 130 && (raw[c + d * w] & 255) < 130) continue;
                    int tips = 0;
                    for (int i = -d; i <= d; i += d * 2)
                        for (int j = -d; j <= d; j += d * 2)
                            if ((raw[c + i * w + j] & 255) < 140) tips++;
                    if (tips >= 3) return true;
                }
            }
            return false;
        }

        // Only reconcile a duplicated octave when all four positions have
        // been verified. Look for fresh ink before carrying a previous sign.
        private static void parallelSigns(List<ScoreNoteEvent> edited, List<Column> columns, MeasureRegion bar,
                byte[] labels, byte[] raw, int w, int h, float gap) {
            if (labels == null || labels.length != raw.length) return;
            var carried = new java.util.HashMap<Integer, Integer>();
            for (var col : columns) {
                if (col.upper.low < 0 || col.lower.low < 0) continue;
                int[] ids = {col.upper.high, col.upper.low, col.lower.high, col.lower.low};
                int step = edited.get(ids[0]).staffStep();
                if (edited.get(ids[1]).staffStep() != step - 7 || edited.get(ids[2]).staffStep() != step - 2
                        || edited.get(ids[3]).staffStep() != step - 9) continue;
                int[] votes = new int[6];
                for (int id : ids) votes[edited.get(id).writtenAccidental() + 2]++;
                int agreed = KEY;
                for (int i = 0; i < votes.length; i++) if (votes[i] >= 3) agreed = i - 2;
                if (votes[agreed + 2] == 4) {
                    carried.put(step, agreed);
                    continue;
                }
                int marks = 0, crosses = 0;
                for (int id : ids) {
                    var n = edited.get(id);
                    int x = Math.round(x(bar, n, w)), y = Math.round(n.pageY() * h);
                    int area = 0;
                    for (int j = Math.max(0, y - Math.round(.6f * gap)); j <= y + .6f * gap && j < h; j++)
                        for (int i = Math.max(0, x - Math.round(1.97f * gap)); i <= x - .7f * gap && i < w; i++)
                            if (labels[j * w + i] == OmrMeasurePostProcessor.CLEF_OR_KEY) area++;
                    if (area > .18f * gap * gap) marks++;
                    if (votes[ScoreNoteEvent.ACCIDENTAL_DOUBLE_SHARP + 2] != 0 && cross(raw, w, h, gap, x, y))
                        crosses++;
                }
                if (crosses >= 2) agreed = ScoreNoteEvent.ACCIDENTAL_DOUBLE_SHARP;
                else if (marks >= 3 && votes[ScoreNoteEvent.ACCIDENTAL_NATURAL + 2] >= 2)
                    agreed = ScoreNoteEvent.ACCIDENTAL_NATURAL;
                else if (marks == 0 && carried.containsKey(step) && votes[carried.get(step) + 2] > 0)
                    agreed = carried.get(step);
                else if (marks > 0 || votes[agreed + 2] < 3) continue;
                for (int id : ids) edited.set(id, edited.get(id).withWrittenAccidental(agreed));
                carried.put(step, agreed);
            }
        }

        private record StemHead(float x, float y, int step, int beats) {}

        // A hollow downstem can merge with its accidental or the staff rule.
        // Locate its left shaft and open centre independently on both staves.
        private static StemHead opposingHead(ScoreNoteEvent high, MeasureRegion m, byte[] ink,
                int w, int h, float g, int drop) {
            int attack = Math.round(x(m, high, w));
            int y = Math.round(high.pageY() * h + drop * g / 2);
            if (attack < 3 * g || attack >= w - g || y < g || y + 4 * g >= h) return null;
            int shaft = -1, best = 0;
            int lo = Math.round(.4f * g), hi = Math.round(2.4f * g);
            for (int i = Math.round(attack - 1.3f * g); i > attack - 2.08f * g; i--) {
                int count = 0;
                for (int j = y + lo; j < y + hi; j++) if ((ink[j * w + i] & 255) < 155) count++;
                if (count > best) {
                    best = count;
                    shaft = i;
                }
            }
            if (shaft < 0 || best < (hi - lo) * .87f) return null;
            int centre = shaft + Math.round(.65f * g);
            int dark = 0, light = 0, total = 0;
            for (int j = y - Math.round(.47f * g); j <= y + .47f * g; j++) {
                for (int i = centre - Math.round(.52f * g); i <= centre + .52f * g; i++) {
                    int pixel = ink[j * w + i] & 255;
                    if (pixel < 150) dark++;
                    if (pixel > 175 && Math.abs(i - centre) < .36f * g && Math.abs(j - y) < .43f * g) light++;
                    total++;
                }
            }
            if (dark < .54f * total) return null;
            int beats = light >= .05f * g * g ? 2 : dark > .82f * total ? 1 : 0;
            return beats == 0 ? null : new StemHead(centre, y, high.staffStep() - drop, beats);
        }

        private static void heldPairs(List<ScoreNoteEvent> notes, List<ScoreNoteEvent> edited, List<Column> columns,
                int begin, int end, MeasureRegion bar, byte[] labels, byte[] raw, int w, int h, float gap,
                java.util.BitSet omitted, List<ScoreNoteEvent> added) {
            if (columns.size() != 12 || labels == null || labels.length != raw.length) return;
            for (int k : new int[]{0, 6}) {
                var col = columns.get(k);
                var upper = notes.get(col.upper.high);
                var lower = notes.get(col.lower.high);
                if (upper.staffStep() - lower.staffStep() != 2) continue;
                if (k > 0) {
                    int[] pair = {-1, -1};
                    for (int i = begin; i < end; i++) {
                        var n = notes.get(i);
                        float lead = (x(bar, upper, w) - x(bar, n, w)) / gap;
                        if (lead > .55f && lead < 1.55f && n.stemDirection() <= 0
                                && headArea(n, bar, labels, w, h, gap) >= .60f)
                            pair[n.staffIndex()] = i;
                    }
                    if (pair[0] >= 0 && pair[1] >= 0) {
                        var a = notes.get(pair[0]);
                        var b = notes.get(pair[1]);
                        if (a.staffStep() - b.staffStep() == 2 && a.stemDirection() + b.stemDirection() < 0
                                && Math.abs(x(bar, a, w) - x(bar, b, w)) < .35f * gap) {
                            for (int i : pair) edited.set(i, plain(notes.get(i), -1, 1));
                            continue;
                        }
                    }
                }
                for (int drop = 2; drop <= 6; drop++) {
                    var a = opposingHead(upper, bar, raw, w, h, gap, drop);
                    if (a == null || (k == 0 && a.beats != 2)) continue;
                    var b = opposingHead(lower, bar, raw, w, h, gap, drop);
                    if (b == null || a.beats != b.beats || Math.abs(a.x - b.x) > gap * .4f) continue;
                    if (a.beats == 2 && a.step % 2 != 0) continue;
                    for (int staff = 0; staff < 2; staff++) {
                        var head = staff == 0 ? a : b;
                        var high = staff == 0 ? upper : lower;
                        int owner = -1;
                        for (int i = begin; i < end; i++) {
                            var n = notes.get(i);
                            if (n.staffIndex() != staff || n.stemDirection() > 0
                                    || Math.abs(x(bar, n, w) - head.x) > .58f * gap
                                    || Math.abs(n.pageY() * h - head.y) > .62f * gap) continue;
                            if (owner == -1 || n.stemDirection() < notes.get(owner).stemDirection()) owner = i;
                        }
                        if (owner < 0) {
                            if (a.beats != 2) continue;
                            float position = (head.x / w - bar.left()) / (bar.right() - bar.left());
                            added.add(new ScoreNoteEvent(high.measureIndex(), position, head.step, staff, 2,
                                    head.y / h, false, 0, 0, KEY, 2, 1, 0, 0, high.clefBottomDiatonic())
                                    .withStemDirection(-1));
                        } else {
                            var n = notes.get(owner);
                            edited.set(owner, plain(n.withStaffStep(head.step), -1, head.beats));
                            for (int i = begin; i < end; i++) {
                                var other = notes.get(i);
                                if (other.staffIndex() != staff || other.stemDirection() != 0 || owner == i
                                        || Math.abs(other.pageY() * h - head.y) > .52f * gap) continue;
                                float dx = (head.x - x(bar, other, w)) / gap;
                                if (Math.abs(dx) < .53f || dx > 1 && dx < 1.75f
                                        && headArea(other, bar, labels, w, h, gap) < .15f) omitted.set(i);
                            }
                        }
                    }
                    break;
                }
            }
        }

        // Opposing stems sit just left of the first upstem at a beat. Require both
        // staves to agree before assigning an independent quarter-note voice.
        private static void countervoice(List<ScoreNoteEvent> notes, List<ScoreNoteEvent> edited,
                int begin, int end, List<Column> columns, MeasureRegion bar, byte[] labels,
                int w, int h, float gap, java.util.BitSet omitted) {
            for (int k = 0; k < columns.size(); k += 3) {
                var col = columns.get(k);
                float attack = x(bar, notes.get(col.upper.high), w);
                int[] owners = {-1, -1};
                boolean ambiguous = false;
                for (int i = begin; i < end; i++) {
                    var n = notes.get(i);
                    float dx = (attack - x(bar, n, w)) / gap;
                    if (dx < .55f || dx > 1.55f || n.stemDirection() != -1) continue;
                    if (owners[n.staffIndex()] >= 0) ambiguous = true;
                    owners[n.staffIndex()] = i;
                }
                if (ambiguous || owners[0] < 0 || owners[1] < 0) continue;
                var upper = notes.get(owners[0]);
                var lower = notes.get(owners[1]);
                if (Math.abs(x(bar, upper, w) - x(bar, lower, w)) > gap * .35f
                        || upper.staffStep() - lower.staffStep() != 2) continue;
                for (int index : owners) {
                    var n = notes.get(index);
                    edited.set(index, plain(n, -1, 1));
                    if (labels == null || labels.length != w * h || headArea(n, bar, labels, w, h, gap) < .55f)
                        continue;
                    for (int i = begin; i < end; i++) {
                        var other = notes.get(i);
                        float rise = (n.pageY() - other.pageY()) * h / gap;
                        if (other.staffIndex() != n.staffIndex() || other.stemDirection() != 0
                                || rise < 1.5f || rise > 2.35f || other.beamCount() != 1
                                || Math.abs(x(bar, other, w) - x(bar, n, w)) > .24f * gap
                                || headArea(other, bar, labels, w, h, gap) >= .16f) continue;
                        omitted.set(i);
                    }
                }
            }
        }

        private static float headArea(ScoreNoteEvent n, MeasureRegion bar, byte[] labels, int w, int h, float g) {
            int x = Math.round(x(bar, n, w)), y = Math.round(n.pageY() * h);
            int count = 0;
            for (int r = Math.max(0, y - Math.round(.4f * g)); r <= y + .4f * g && r < h; r++)
                for (int c = Math.max(0, x - Math.round(.5f * g)); c <= x + .5f * g && c < w; c++)
                    if (labels[r * w + c] == OmrMeasurePostProcessor.NOTEHEAD) count++;
            return count / (g * g);
        }

        // A run of octave triplets may close with a single chord on the last beat.
        // Require a matching stack with an inner tone on both staves, isolated
        // from the last beamed pair. Never truncate an incomplete triplet.
        private static List<Integer> finalChord(List<ScoreNoteEvent> notes, int begin, int end,
                int beats, List<Column> columns) {
            int run = 3 * (beats - 1);
            if (beats < 3 || columns.size() < run || columns.size() > run + 1) return List.of();
            float last = notes.get(columns.get(run - 1).upper.high).positionInMeasure();
            var chord = new ArrayList<Integer>();
            float x = -1;
            int[] mask = new int[2];
            int[] high = {-100, -100};
            for (int i = begin; i < end; i++) {
                var n = notes.get(i);
                if (n.positionInMeasure() <= last + .08f / beats) continue;
                if (x < 0) x = n.positionInMeasure();
                if (x - last < .15f / beats || Math.abs(n.positionInMeasure() - x) > .08f / beats
                        || n.stemDirection() < 0 || n.augmentationDots() != 0) return List.of();
                int staff = n.staffIndex();
                high[staff] = Math.max(high[staff], n.staffStep());
                chord.add(i);
            }
            if (chord.size() != 6 || high[0] - high[1] != 2) return List.of();
            for (int i : chord) {
                var n = notes.get(i);
                int distance = high[n.staffIndex()] - n.staffStep();
                if (distance > 7) return List.of();
                mask[n.staffIndex()] |= 1 << distance;
            }
            return mask[0] == mask[1] && (mask[0] & 129) == 129 && Integer.bitCount(mask[0]) == 3
                    ? chord : List.of();
        }

        private static ScoreNoteEvent plain(ScoreNoteEvent n, int stem, int beats) {
            if (ScoreNoteTiming.grace(n)) n = n.withArticulations(n.articulations() & ~NoteOrnament.GRACE);
            return n.withBeamDotsAndStem(0, 0, stem, beats).withTupletRatio(1, 1);
        }

        private static ScoreNoteEvent eighth(ScoreNoteEvent note, int stem) {
            if (ScoreNoteTiming.grace(note)) note = note.withArticulations(note.articulations() & ~NoteOrnament.GRACE);
            return note.withBeamDotsAndStem(1, 0, stem, 0).withTupletRatio(3, 2)
                    .withLeadingRest(0).withFollowingRest(0);
        }

        private static final int KEY = ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        private record Mark(int area, int width, int top, int bottom, boolean natural, boolean bands) {}

        private static void writeOctaves(List<ScoreNoteEvent> notes, List<ScoreNoteEvent> edited, List<Pair> dyads,
                MeasureRegion region, byte[] labels, byte[] raw, int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
            float gap = 0;
            for (var staff : staffs) {
                float center = (staff.top() + staff.bottom()) / (2 * h);
                if (staff.count() == 2 && center > region.top() && center < region.bottom()) {
                    gap = staff.gap();
                    break;
                }
            }
            var carried = new java.util.HashMap<Integer, Integer>();
            for (var pair : dyads) {
                var high = eighth(notes.get(pair.high), 1);
                var low = eighth(notes.get(pair.low), -1);
                int step = high.staffStep() + 12 * (low.staffIndex() - high.staffIndex()) - 7;
                if (step != low.staffStep() && step > 8 && step % 2 == 0 && ledger(low, region, raw, w, h, gap))
                    low = low.withStaffStep(step);
                if (labels != null && labels.length == raw.length && step == low.staffStep()) {
                    int pitch = high.staffStep() - 12 * high.staffIndex();
                    var a = mark(high, region, labels, raw, w, h, gap);
                    var b = mark(low, region, labels, raw, w, h, gap);
                    int first = high.writtenAccidental(), second = low.writtenAccidental();
                    int sign = KEY;
                    // Require two independently located signs. A faded natural can lose
                    // most of its mask while retaining both dark crossbars on paper.
                    if (a.area >= .04f * gap * gap && b.area >= .04f * gap * gap
                            || a.bands && b.bands && (a.area + b.area) >= .06f * gap * gap) {
                        if (first == KEY && second == KEY && a.width > 1.3f * gap && b.width > 1.3f * gap && a.bottom < gap && b.bottom < gap
                                && a.top > 1.25f * gap && b.top > 1.25f * gap)
                            sign = ScoreNoteEvent.ACCIDENTAL_DOUBLE_FLAT;
                        else if ((first == ScoreNoteEvent.ACCIDENTAL_FLAT || second == ScoreNoteEvent.ACCIDENTAL_FLAT) && a.bottom < gap && b.bottom < gap
                                && a.top >= gap && b.top >= gap)
                            sign = ScoreNoteEvent.ACCIDENTAL_FLAT;
                        else if ((first == ScoreNoteEvent.ACCIDENTAL_NATURAL || second == ScoreNoteEvent.ACCIDENTAL_NATURAL) && (first == KEY || second == KEY
                                || (a.natural || b.natural) && a.bands && b.bands))
                            sign = ScoreNoteEvent.ACCIDENTAL_NATURAL;
                    } else if (first != second && (first == KEY || second == KEY)
                            && a.area < .04f * gap * gap && b.area < .04f * gap * gap)
                        sign = carried.getOrDefault(pitch, KEY);
                    if (sign != KEY) {
                        high = high.withWrittenAccidental(sign);
                        low = low.withWrittenAccidental(sign);
                        carried.put(pitch, sign);
                    } else if (first == second && first != KEY) carried.put(pitch, first);
                    else if (a.area >= .04f * gap * gap || b.area >= .04f * gap * gap) carried.remove(pitch);
                }
                edited.set(pair.high, high);
                edited.set(pair.low, low);
            }
        }

        private static boolean ledger(ScoreNoteEvent n, MeasureRegion m, byte[] raw, int w, int h, float g) {
            int x = Math.round(w * (m.left() + n.positionInMeasure() * (m.right() - m.left())));
            int y = Math.round(n.pageY() * h);
            if (x < g || x + g >= w || y < g || y + g >= h) return false;
            for (int j = y - Math.round(g * .15f); j <= y + g * .15f; j++) {
                int dark = 0;
                for (int i = x - Math.round(g * .85f); i <= x + g * .85f; i++)
                    if ((raw[j*w+i] & 255) < 145) dark++;
                if (dark > 1.52f * g) return true;
            }
            return false;
        }

        private static Mark mark(ScoreNoteEvent n, MeasureRegion m, byte[] labels, byte[] raw, int w, int h, float g) {
            int x = Math.round(w * (m.left() + n.positionInMeasure() * (m.right() - m.left())));
            int y = Math.round(n.pageY() * h);
            int area = 0, left = x, right = 0, top = y, bottom = y;
            for (int j = Math.max(0, y - Math.round(g * 1.5f)); j <= y + 1.4f*g && j < h; j++)
                for (int i = Math.max(0, x - Math.round(g * 2.5f)); i < x - .6f*g && i < w; i++) {
                    if (labels[j*w+i] != OmrMeasurePostProcessor.CLEF_OR_KEY) continue;
                    area++;
                    left = Math.min(left, i);
                    right = Math.max(right, i);
                    top = Math.min(top, j);
                    bottom = Math.max(bottom, j);
                }
            boolean natural = false;
            if (area > 0) for (int i = x - Math.round(g * 1.75f); i < x - .95f*g && !natural; i++)
                for (int j = y - 3; j <= y + 3 && !natural; j++)
                    natural = SoftPrintedGlyph.natural(raw, w, h, i, j, g);
            return new Mark(area, Math.max(0, right-left+1), y-top, bottom-y, natural, crossbars(raw, w, h, x, y, g));
        }

        private static boolean crossbars(byte[] raw, int w, int h, int x, int y, float g) {
            if (x < 2.5f * g || x >= w || y < 2*g || y + 2*g >= h) return false;
            for (int cx = x - Math.round(1.85f * g); cx < x - g; cx++) {
                for (int cy = y - Math.round(.33f * g); cy <= y + .33f * g; cy++) {
                    if ((raw[cy*w+cx] & 255) < 100) continue;
                    int count = 0;
                    for (int i = -2; i <= 2; i++) {
                        int col = Math.round(cx + i * .1f * g);
                        int row = Math.round(cy - i * .04f * g);
                        int r = Math.round(.44f * g);
                        if ((raw[(row-r)*w+col] & 255) < 145 && (raw[(row+r)*w+col] & 255) < 145) count++;
                    }
                    if (count >= 4) return true;
                }
            }
            return false;
        }

        // Each hand can cross the division between staves. Follow the two
        // sounding lines, requiring separate opposing groups of three in ink.
        private static List<Pair> opposingOctaves(List<ScoreNoteEvent> notes, int begin, int end, int beats,
                MeasureRegion region, byte[] raw, int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
            var order = new ArrayList<Integer>();
            for (int i = begin; i < end; i++) {
                var n = notes.get(i);
                if (n.staffCount() != 2 || n.crossStaffBeam() || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.tupletDivisor() != 1 && n.tupletDivisor() != 3
                        || n.clefBottomDiatonic() != -1 && n.clefBottomDiatonic() != (n.staffIndex() == 0 ? 30 : 18))
                    return List.of();
                order.add(i);
            }
            order.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var pairs = new ArrayList<Pair>();
            int near = 0;
            float previous = -1;
            for (int i = 0; i < order.size(); i += 2) {
                int a = order.get(i), b = order.get(i + 1);
                var first = notes.get(a);
                var second = notes.get(b);
                if (first.positionInMeasure() - previous <= .08f / beats
                        || second.positionInMeasure() - first.positionInMeasure() > .08f / beats) return List.of();
                previous = first.positionInMeasure();
                int delta = first.staffStep() - second.staffStep() + 12 * (second.staffIndex() - first.staffIndex());
                int error = Math.abs(Math.abs(delta) - 7);
                if (error > 1 || error == 1 && ++near > 1) return List.of();
                pairs.add(delta > 0 ? new Pair(a, b) : new Pair(b, a));
            }
            float gap = 0;
            for (var staff : staffs) {
                float center = (staff.top() + staff.bottom()) / (2 * h);
                if (staff.count() == 2 && center > region.top() && center < region.bottom()) {
                    gap = staff.gap();
                    break;
                }
            }
            if (gap < 4 || gap > 56) return List.of();
            float span = w * (region.right() - region.left());
            int confirmed = 0;
            for (int i = 0; i < pairs.size(); i += 3) {
                int beams = 0;
                for (int stem = -1; stem <= 1; stem += 2) {
                    var a = notes.get(stem > 0 ? pairs.get(i).high : pairs.get(i).low);
                    var b = notes.get(stem > 0 ? pairs.get(i + 2).high : pairs.get(i + 2).low);
                    int left = Math.round(region.left() * w + span * a.positionInMeasure() + gap * (.5f * stem + .15f));
                    int right = Math.round(region.left() * w + span * b.positionInMeasure() + gap * (.5f * stem - .15f));
                    int edge = Math.round((stem > 0 ? Math.min(a.pageY(), b.pageY()) : Math.max(a.pageY(), b.pageY())) * h);
                    if (beam(raw, w, h, gap, left, right, edge, stem)) beams++;
                }
                if (beams == 0) return List.of();
                confirmed += beams;
            }
            return confirmed >= beats * 1.5f ? pairs : List.of();
        }

        private static float octaveSpacing(List<Column> columns, List<ScoreNoteEvent> notes, int h) {
            int octave = 0, parallel = 0;
            var sizes = new ArrayList<Float>();
            for (var col : columns) {
                // Two diatonic steps on treble and bass staves represent two sounding octaves.
                if (notes.get(col.upper.high).staffStep() - notes.get(col.lower.high).staffStep() == 2) parallel++;
                for (int staff = 0; staff < 2; staff++) {
                    var pair = col.staff(staff);
                    if (pair.low < 0) continue;
                    var a = notes.get(pair.high);
                    var b = notes.get(pair.low);
                    if (a.staffStep() - b.staffStep() == 7) octave++;
                    sizes.add((b.pageY() - a.pageY()) * h / 3.5f);
                }
            }
            if (sizes.size() < columns.size() * 1.8f || octave < sizes.size() * .75f
                    || parallel < columns.size() * .8f) return Float.NaN;
            sizes.sort(null);
            return sizes.get(sizes.size() / 2);
        }

        private static List<Column> columns(List<ScoreNoteEvent> notes, int begin, int end, int beats) {
            var order = new ArrayList<Integer>();
            for (int i = begin; i < end; i++) {
                var n = notes.get(i);
                if (n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.staffCount() != 2
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam()
                        || n.tupletDivisor() != 1 && n.tupletDivisor() != 3) return List.of();
                order.add(i);
            }
            order.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var columns = new ArrayList<Column>();
            for (int i = 0; i < order.size();) {
                int after = i + 1;
                float x = notes.get(order.get(i)).positionInMeasure();
                while (after < order.size() && notes.get(order.get(after)).positionInMeasure() - x < .08f / beats)
                    after++;
                if (after - i >= 3) {
                    var slots = order.subList(i, after);
                    Pair a = pair(notes, slots, 0);
                    Pair b = pair(notes, slots, 1);
                    if (a != null && b != null && (a.low >= 0 || b.low >= 0)) columns.add(new Column(a, b));
                }
                i = after;
            }
            return columns;
        }

        private static Pair pair(List<ScoreNoteEvent> notes, List<Integer> slots, int staff) {
            int only = -1, count = 0;
            Pair best = null;
            for (int a : slots) {
                var n = notes.get(a);
                if (n.staffIndex() != staff) continue;
                count++;
                only = a;
                for (int b : slots) {
                    var other = notes.get(b);
                    if (other.staffIndex() != staff || Math.abs(n.staffStep() - other.staffStep() - 7) > 1) continue;
                    if (best != null) return null;
                    best = new Pair(a, b);
                }
            }
            return count == 1 ? new Pair(only, -1) : best;
        }

        private static boolean completeBeams(List<Column> columns, List<ScoreNoteEvent> notes, MeasureRegion region,
                byte[] raw, int w, int h, float gap) {
            float span = w * (region.right() - region.left());
            for (int i = 0; i < columns.size(); i += 3) {
                for (int staff = 0; staff < 2; staff++) {
                    var a = notes.get(columns.get(i).staff(staff).high);
                    var b = notes.get(columns.get(i + 2).staff(staff).high);
                    int x0 = Math.round(region.left() * w + span * a.positionInMeasure() + gap * .65f);
                    int x1 = Math.round(region.left() * w + span * b.positionInMeasure() + gap * .35f);
                    int top = Math.round(Math.min(a.pageY(), b.pageY()) * h);
                    if (!beam(raw, w, h, gap, x0, x1, top, 1)) return false;
                }
            }
            return true;
        }

        private static boolean beam(byte[] raw, int w, int h, float gap, int x0, int x1, int top, int stem) {
            if (x0 < 0 || x1 >= w || x1 - x0 < gap * 2 || x1 - x0 > gap * 11) return false;
            int r = Math.max(1, Math.round(gap * .13f));
            int margin = Math.round(gap * .85f);
            for (int d = -6; d <= 6; d++) {
                float slope = d * .06f;
                for (int y0 = Math.round(top - gap * (stem > 0 ? 5 : -1.25f)); y0 <= top + gap * (stem > 0 ? -1.25f : 5); y0 += Math.max(1, r / 2)) {
                    int good = 0;
                    for (int x = x0; x <= x1; x++) {
                        int y = y0 + Math.round((x - x0) * slope);
                        if (y < r || y + r >= h) continue;
                        int p = y * w + x;
                        if ((raw[p] & 255) < 160 && (raw[p - r * w] & 255) < 185
                                && (raw[p + r * w] & 255) < 185) good++;
                    }
                    if (good < .88f * (x1 - x0 + 1)) continue;
                    // A continuous dark band is not a group of three.
                    if (ink(raw, w, h, x0 - margin, y0 - Math.round(margin * slope), r)
                            && ink(raw, w, h, x1 + margin, y0 + Math.round((x1 + margin - x0) * slope), r))
                        continue;
                    return true;
                }
            }
            return false;
        }

        private static boolean ink(byte[] raw, int w, int h, int x, int y, int r) {
            return x >= 0 && x < w && y >= r && y + r < h && (raw[(y-r)*w+x] & 255) < 185
                    && (raw[(y+r)*w+x] & 255) < 185;
        }
    }

    /** Some old engravings fill the white channel between the two sixteenth beams.
     * Require six physical shafts on each of two broad rails, repeated in the
     * same system. A wide slur or a single black rule cannot establish meter. */
    static final class FusedSixteenths {
        private FusedSixteenths() {}

        private record Rail(List<Integer> shafts, int start, int end) {}

        private static List<Rail> rails(byte[] ink, int w, int h, MeasureRegion bar, float bottom, float g) {
            int left = Math.max(0, Math.round(bar.left() * w));
            int right = Math.min(w, Math.round(bar.right() * w));
            int top = Math.max(0, Math.round(bottom + 1.15f * g));
            int end = Math.min(h, Math.round(bottom + 6.4f * g));
            var rails = new ArrayList<Rail>();
            var shafts = new ArrayList<Integer>();
            int from = -1, start = -1, previous = 0;
            for (int x = left; x <= right; x++) {
                int edge = -1;
                if (x < right) {
                    int run = 0;
                    for (int y = top; y < end; y++) {
                        if ((ink[y * w + x] & 255) < 160) run++;
                        else run = 0;
                        if (run >= 1.42f * g) edge = y;
                    }
                }
                int length = 0;
                while (edge >= length && length < 3 * g && (ink[(edge - length) * w + x] & 255) < 160)
                    length++;
                if (length >= 2.65f * g) {
                    if (from < 0) from = x;
                } else if (from >= 0) {
                    int centre = (from + x) / 2;
                    if (x - from >= .10f * g) {
                        if (!shafts.isEmpty() && centre - shafts.get(shafts.size() - 1) < .78f * g)
                            shafts.set(shafts.size() - 1, centre);
                        else shafts.add(centre);
                    }
                    from = -1;
                }
                if (edge >= 0) {
                    if (start < 0) start = x;
                    previous = x;
                } else if (start >= 0 && (x == right || x - previous > .15f * g)) {
                    if (previous - start >= 8 * g && shafts.size() == 6
                            && shafts.get(0) - start < g && previous - shafts.get(5) < g) {
                        boolean even = true;
                        for (int i = 1; i < shafts.size(); i++) {
                            float d = (shafts.get(i) - shafts.get(i - 1)) / g;
                            if (d < 1.55f || d > 5.5f) even = false;
                        }
                        if (even) rails.add(new Rail(List.copyOf(shafts), start, previous));
                    }
                    start = -1;
                    shafts.clear();
                }
            }
            return rails;
        }

        static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] labels, byte[] ink,
                int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
            if (labels == null || labels.length != ink.length || score.notes().size() < 48
                    || score.openingPickup() || score.measures().size() < 2 || !score.meterChanges().isEmpty()
                    || score.firstMeasureNumber() != 0) return score;
            var groups = new ArrayList<List<Rail>>();
            float gap = 0;
            var first = score.measures().get(0);
            for (var staff : staffs) {
                float center = (staff.top() + staff.bottom()) / (2 * h);
                if (staff.index() != 0 || staff.count() != 2 || center <= first.top() || center >= first.bottom()
                        || staff.gap() < 7 || staff.gap() > 45) continue;
                gap = staff.gap();
                for (var bar : score.measures()) {
                    if (center <= bar.top() || center >= bar.bottom() || bar.cadenceQuarterBeats() != 0
                            || (bar.right() - bar.left()) * w < 20 * gap) break;
                    var rails = rails(ink, w, h, bar, staff.bottom(), gap);
                    if (rails.size() != 2) break;
                    groups.add(rails);
                }
                break;
            }
            if (groups.size() < 2) return score;
            var changed = new ArrayList<>(score.notes());
            var remove = new java.util.BitSet();
            int start = 0;
            for (int index = 0; index < groups.size(); index++) {
                int end = start;
                while (end < changed.size() && changed.get(end).measureIndex() == index) end++;
                if (!assign(score.measures().get(index), groups.get(index), changed, start, end, remove,
                        labels, ink, w, h, gap)) return score;
                start = end;
            }
            var rests = new ArrayList<>(score.rests());
            while (start < changed.size()) {
                int index = changed.get(start).measureIndex(), end = start + 1;
                while (end < changed.size() && changed.get(end).measureIndex() == index) end++;
                if (index >= 0 && index < score.measures().size()
                        && score.rests().stream().noneMatch(r -> r.measureIndex() == index))
                    delayedEntrance(changed, start, end, score.measures().get(index), rests, remove,
                            labels, ink, w, h, gap);
                start = end;
            }
            var context = score.clockContextSource();
            for (int i = remove.nextSetBit(0); i >= 0; i = remove.nextSetBit(i + 1))
                if (context.ownsNote(i)) return score;
            var ids = IntStream.range(0, changed.size()).filter(i -> !remove.get(i)).boxed().toList();
            return score.withNotes(ids.stream().map(changed::get).toList(), ids)
                    .withRests(rests)
                    .withClockContextSource(context.withoutUnownedNotes(remove).withRestCount(rests.size()))
                    .withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8)));
        }

        // On soft scans the tip of an opening quarter rest and the bowl of
        // the following eighth rest can both acquire tiny head masks. Demand
        // two independent rest silhouettes and the matching beamed entrance.
        private static void delayedEntrance(List<ScoreNoteEvent> notes, int first, int end, MeasureRegion bar,
                List<ScoreRestEvent> rests, java.util.BitSet remove, byte[] labels, byte[] ink,
                int w, int h, float gap) {
            if (end - first < 11 || end - first > 12) return;
            var upper = new ArrayList<Integer>();
            var bass = new ArrayList<Integer>();
            int orphan = -1;
            for (int i = first; i < end; i++) {
                var n = notes.get(i);
                if (n.staffCount() != 2 || n.tupletDivisor() != 1 || n.crossStaffBeam()
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || ScoreNoteTiming.grace(n)) return;
                if (n.staffIndex() == 1) bass.add(i);
                else if (n.stemDirection() == -1 && n.beamCount() == 1) upper.add(i);
                else if (n.stemDirection() == 0 && n.beamCount() > 1 && orphan < 0) orphan = i;
                else return;
            }
            if (upper.size() != 6 || bass.size() != 5) return;
            for (int k = 0; k < 5; k++) {
                var low = notes.get(bass.get(k));
                var high = notes.get(upper.get(k == 0 ? 0 : k + 1));
                if (Math.abs(x(bar, high, w) - x(bar, low, w)) > .55f * gap) return;
                if (k >= 2 && low.stemDirection() != -1) return;
            }
            if (orphan >= 0) {
                var n = notes.get(orphan);
                var a = notes.get(upper.get(2));
                var b = notes.get(upper.get(3));
                if (n.staffStep() != a.staffStep() || n.positionInMeasure() <= a.positionInMeasure()
                        || n.positionInMeasure() >= b.positionInMeasure()
                        || Math.abs(n.staffStep() - b.staffStep()) != 1) return;
            }
            var firstRest = notes.get(bass.get(0));
            var secondRest = notes.get(bass.get(1));
            float y1 = firstRest.pageY() * h, y2 = secondRest.pageY() * h;
            if (Math.abs((y1 - y2) / gap - 2) > .4f) return;
            float mid = (y1 + y2) * .5f - gap * .25f;
            for (int k = 0; k < 2; k++) {
                var n = notes.get(bass.get(k));
                float cx = x(bar, n, w);
                if (area(labels, w, h, cx, n.pageY() * h, gap, OmrMeasurePostProcessor.NOTEHEAD)
                        > .34f * gap * gap || !restShape(labels, ink, w, h, cx, mid, gap, k == 0)) return;
            }
            if (orphan >= 0) remove.set(orphan);
            for (int k = 0; k < 2; k++) {
                var n = notes.get(bass.get(k));
                remove.set(bass.get(k));
                rests.add(new ScoreRestEvent(n.measureIndex(), n.positionInMeasure(), mid / h,
                        (k == 0 ? 2.5f : 2) * gap / h, 1, 2, k == 0 ? 1 : .5));
            }
            for (int k = 2; k < 5; k++) {
                int i = bass.get(k);
                notes.set(i, notes.get(i).withBeamDotsAndStem(1, 0, -1, 0));
            }
        }

        private static boolean restShape(byte[] labels, byte[] ink, int w, int h, float cx, float mid,
                float gap, boolean quarter) {
            if (cx < gap || cx >= w - gap || mid < 2 * gap || mid >= h - 2 * gap) return false;
            int rest = 0, top = 0, bottom = 0;
            for (int j = Math.round(mid - 1.35f * gap); j <= mid + 1.5f * gap; j++) {
                for (int i = Math.round(cx - .78f * gap); i <= cx + .78f * gap; i++) {
                    if (labels[j * w + i] == OmrMeasurePostProcessor.STEM_OR_REST) rest++;
                    if ((ink[j * w + i] & 255) >= 140) continue;
                    if (j > mid - .75f * gap && j < mid - .30f * gap) top++;
                    if (j > mid + 1.25f * gap) bottom++;
                }
            }
            float unit = gap * gap;
            return top > .2f * unit && rest > .45f * unit && (quarter ? bottom > .04f * unit : bottom < .03f * unit);
        }

        private static int area(byte[] labels, int w, int h, float x, float y, float gap, int label) {
            int count = 0;
            for (int j = Math.max(0, Math.round(y - .38f * gap)); j <= y + .4f * gap && j < h; j++)
                for (int i = Math.max(0, Math.round(x - .50f * gap)); i <= x + .50f * gap && i < w; i++)
                    if (labels[j * w + i] == label) count++;
            return count;
        }

        // At the first ledger a sloping shaft can pull the measured center
        // down a step. Require the actual horizontal line and an independent
        // aligned octave before moving the lower member of an opposed pair.
        static boolean ledgerOctave(ScoreNoteEvent low, ScoreNoteEvent high, byte[] ink,
                int w, int h, int x, float g) {
            if (high.staffStep() - low.staffStep() != 8 || low.staffStep() < -4 || low.staffStep() > -3
                    || Math.abs((low.pageY() - high.pageY()) * h / g - 3.5f) > .4f
                    || x < g || x + g >= w) return false;
            int line = Math.round(high.pageY() * h + (.5f * high.staffStep() + 1) * g);
            int radius = Math.round(.88f * g);
            int sum = 0, count = 0;
            for (int y = line - Math.round(.48f * g); y <= line + .48f * g; y++) {
                if (y < 0 || y >= h) return false;
                int black = 0;
                for (int dx = -radius; dx <= radius; dx++)
                    if ((ink[y * w + x + dx] & 255) < 155) black++;
                if (black >= 1.5f * g) {
                    sum += y;
                    count++;
                }
            }
            if (count < .15f * g) return false;
            float center = (float) sum / count;
            if (low.staffStep() == -4) {
                // A second horizontal ledger would confirm the original
                // ninth, even if the head center drifted above its line.
                for (int y = Math.round(center + .8f * g); y <= center + 1.2f * g; y++) {
                    if (y >= h) return false;
                    int black = 0;
                    for (int dx = -radius; dx <= radius; dx++)
                        if ((ink[y * w + x + dx] & 255) < 155) black++;
                    if (black >= 1.5f * g) return false;
                }
            }
            float offset = (low.pageY() * h - center) / g;
            return Math.abs(offset - (high.staffStep() == 5 ? 0 : .5f)) <= .27f;
        }

        private static boolean assign(MeasureRegion m, List<Rail> rails, List<ScoreNoteEvent> notes,
                int from, int to, java.util.BitSet removed, byte[] labels, byte[] ink, int w, int h, float g) {
            if (to - from < 26 || to - from > 56) return false;
            var stems = new ArrayList<>(rails.get(0).shafts);
            stems.addAll(rails.get(1).shafts);
            int[] slots = new int[to - from];
            int[] upper = new int[12], bass = new int[12], high = new int[12];
            java.util.Arrays.fill(high, -1);
            float unit = g * g;
            for (int i = from; i < to; i++) {
                var n = notes.get(i);
                if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                        || n.tupletDivisor() != 1 || n.visualSize() != ScoreNoteEvent.VisualSize.FULL) return false;
                float cx = x(m, n, w), cy = n.pageY() * h;
                int which = 0;
                for (int j = 1; j < stems.size(); j++)
                    if (Math.abs(cx - stems.get(j)) < Math.abs(cx - stems.get(which))) which = j;
                float target = stems.get(which) + .55f * g;
                float distance = (target - cx) / g;
                // A tiny component at the left of a stronger head can be part of
                // its accidental. Only reclaim it where the shaft owns real ink.
                if (area(labels, w, h, cx, cy, g, OmrMeasurePostProcessor.NOTEHEAD) < .44f * unit) {
                    int sign = area(labels, w, h, cx, cy, g, OmrMeasurePostProcessor.CLEF_OR_KEY);
                    if (distance > .52f && distance < 1.75f
                            && area(labels, w, h, target, cy, g, OmrMeasurePostProcessor.NOTEHEAD) >= .68f * unit) {
                        boolean alias = false;
                        for (int j = from; j < to; j++) {
                            var other = notes.get(j);
                            if (i != j && other.staffIndex() == n.staffIndex()
                                    && Math.abs(x(m, other, w) - target) < .4f * g
                                    && Math.abs(other.pageY() - n.pageY()) * h < .68f * g) alias = true;
                        }
                        if (alias) {
                            removed.set(i);
                            continue;
                        }
                        n = n.withPositionInMeasure((target / w - m.left()) / (m.right() - m.left()));
                        notes.set(i, n);
                    } else if (sign >= .04f * unit || Math.abs(distance) > 1 || n.stemDirection() == 0) {
                        removed.set(i);
                        continue;
                    }
                }
                slots[i - from] = which;
                if (n.staffIndex() == 1) bass[which]++;
                else {
                    upper[which]++;
                    if (high[which] < 0 || notes.get(high[which]).pageY() > n.pageY()) high[which] = i;
                }
            }
            int[] held = new int[2];
            for (int k = 0; k < 12; k += 6) {
                if (high[k] < 0 || bass[k] == 0) return false;
                int melody = 0;
                for (int j = k; j < k + 6; j++) {
                    if (upper[j] == 0 || (bass[j] == 0 && j != k + 5)) return false;
                    if (j % 2 != 0 || upper[j] < 2) continue;
                    for (int i = from; i < to; i++)
                        if (!removed.get(i) && slots[i - from] == j && notes.get(i).staffIndex() == 0
                                && (notes.get(i).pageY() - notes.get(high[j]).pageY()) * h > 2.15f * g) {
                            melody++;
                            break;
                        }
                }
                if (melody == 3) continue;
                if (melody != 1 && melody != 0 || notes.get(high[k]).stemDirection() != 1) return false;
                held[k / 6] = 1;
            }
            for (int i = from; i < to; i++) {
                if (removed.get(i)) continue;
                var n = notes.get(i);
                int j = slots[i - from];
                if (n.staffIndex() == 0 && i == high[j] && (held[j / 6] == 0 ? j % 2 == 0 : j % 6 == 0)) {
                    n = held[j / 6] == 0 ? n.withBeamDotsAndStem(1, 0, 1, 0) : n.withBeamDotsAndStem(0, 1, 1, 1);
                } else {
                    if (n.staffIndex() == 0 && upper[j] == 2 && held[j / 6] == 0 && j % 2 == 0) {
                        var melody = notes.get(high[j]);
                        int center = Math.round(x(m, n, w));
                        if (ledgerOctave(n, melody, ink, w, h, center, g)) {
                            n = n.withStaffStep(melody.staffStep() - 7);
                            if (n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
                                for (int k = i - 1; k >= from; k--) {
                                    var prior = notes.get(k);
                                    if (removed.get(k) || prior.staffIndex() != 0
                                            || prior.staffStep() != n.staffStep()) continue;
                                    if (prior.writtenAccidental() == melody.writtenAccidental())
                                        n = n.withWrittenAccidental(prior.writtenAccidental());
                                    break;
                                }
                            }
                        }
                    }
                    boolean tail = n.staffIndex() == 1 && j % 6 == 4 && bass[j + 1] == 0;
                    n = n.withBeamDotsAndStem(tail ? 1 : 2, 0, -1, 0);
                }
                notes.set(i, n.withoutCrossStaffBeam());
            }
            return true;
        }
    }


}
