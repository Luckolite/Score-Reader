// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Restore printed beam links, then check ties once the bar-edge chords are settled. */
final class PrintedBeamCompletion {
    private PrintedBeamCompletion() {}

    private record Head(ScoreNoteEvent note, float x, float y, PlayingTechniqueDetector.Staff staff) {}
    private record Planes(byte[] prepared, byte[] raw, int width, int height) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] prepared, byte[] raw,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        return apply(score, prepared, raw, width, height, staffs, null);
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] prepared, byte[] raw,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs, byte[] labels) {
        if (width < 1 || height < 1 || raw == null || prepared == null
                || prepared.length != (long) width * height || raw.length != prepared.length) return score;
        score = OpposedDottedEighthVoices.closeDuplePairs(score, prepared, raw, width, height);
        var planes = new Planes(prepared, raw, width, height);
        if (raw == prepared) {
            if (staffs == null || staffs.size() != 2 || score.notes().size() > 1024
                    || score.rests().size() > 1024 || score.beamSource().noteOrigins().isEmpty()) return score;
            return complete(score, planes, staffs, false);
        }
        score = filledDyadRails(score, prepared, raw, width, height);
        score = StaffRestSilhouette.recover(score, prepared, raw, width, height, staffs);
        score = ContinuousTripleBeams.apply(score, raw, prepared, width, height, staffs, labels);
        score = PairedDottedQuarterBeams.apply(score, raw, prepared, width, height, staffs);
        score = restoreFilledChordBeams(score, planes, staffs);
        score = slurredTriplets(score, planes, staffs);
        score = restoreThreeUpperQuartets(score, planes, staffs);
        score = UnsupportedStaffMarks.neighboringMasks(score, labels, prepared, raw, width, height, staffs);
        score = EnsembleBeamThickness.closedGroups(score, labels, prepared, raw, width, height, staffs);
        score = UnsupportedStaffMarks.centeredSteps(score, labels, prepared, raw, width, height, staffs);
        score = EnsembleBeamThickness.singleBridges(score, prepared, raw, width, height, staffs);
        var completed = complete(score, planes, staffs, false);
        var beamed = ParallelSixteenthBeams.capture(dottedHooks(completed, planes), prepared, raw, width, height);
        return PrintedBarlineTies.apply(closeFlaggedOctaves(beamed), prepared, raw, width, height, staffs);
    }

    // Ink spread can fill the slit between two beams. Recover only a pair
    // whose two rests and following eighth close a separate lower voice.
    static ScorePageInterpretation filledDyadRails(ScorePageInterpretation score, byte[] prepared,
            byte[] raw, int width, int height) {
        var source = score.beamSource();
        if (raw == prepared || score.rests().size() < 2 || score.meterChanges().isEmpty()
                || source.noteOrigins().isEmpty()) return score;
        if (source.noteOrigins().size() != score.notes().size()) return score;
        var meter = new ScoreMeterMap(4, score.meterChanges());
        record Lane(int measure, int staff, int count) {}
        var lanes = new HashMap<Lane, List<Integer>>();
        for (var r : score.rests()) {
            if (r.durationBeats() == .5 && r.positionInMeasure() < .2f && r.measureIndex() >= 0
                    && r.measureIndex() < score.measures().size() && meter.quarterBeatsInMeasure(r.measureIndex()) == 2)
                lanes.put(new Lane(r.measureIndex(), r.staffIndex(), r.staffCount()), new ArrayList<>());
        }
        if (lanes.isEmpty()) return score;
        var notes = score.notes();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            var lane = lanes.get(new Lane(n.measureIndex(), n.staffIndex(), n.staffCount()));
            if (lane != null) lane.add(i);
        }
        for (var entry : lanes.entrySet()) {
            var key = entry.getKey();
            var row = entry.getValue();
            if (row.size() < 8 || row.size() > 12) continue;
            var down = row.stream().filter(i -> notes.get(i).stemDirection() == -1)
                    .sorted(java.util.Comparator.comparingDouble(i -> notes.get(i).positionInMeasure())).toList();
            if (down.size() != 6 || down.stream().anyMatch(i -> source.noteOrigins().get(i).isEmpty())) continue;
            var bar = score.measures().get(key.measure());
            float gap = 0;
            var lows = new ScoreNoteEvent[3];
            int page = source.noteOrigins().get(down.get(0)).get().pageIndex();
            if (down.stream().anyMatch(i -> source.noteOrigins().get(i).get().pageIndex() != page)) continue;
            for (int j = 0; j < 3; j++) {
                int ai = down.get(2 * j), bi = down.get(2 * j + 1);
                var a = notes.get(ai);
                var b = notes.get(bi);
                var low = a.staffStep() < b.staffStep() ? a : b;
                var high = low == a ? b : a;
                int steps = high.staffStep() - low.staffStep();
                float g = 2 * (low.pageY() - high.pageY()) * height / steps;
                if (steps < 2 || steps > 6 || !(g >= 9 && g <= 28) || j > 0 && Math.abs(g - gap) > .15f * gap
                        || Math.abs(a.positionInMeasure() - b.positionInMeasure()) > .02f
                        || a.beamCount() != (j == 0 ? 2 : 1) || b.beamCount() != a.beamCount()
                        || !ordinaryDyad(a) || !ordinaryDyad(b)) break;
                gap = j == 0 ? g : (gap + g) / 2;
                lows[j] = low;
            }
            if (lows[2] == null || lows[0].staffStep() != lows[1].staffStep()) continue;
            float step = lows[1].positionInMeasure() - lows[0].positionInMeasure();
            if (step <= .05f || Math.abs(lows[2].positionInMeasure() - lows[1].positionInMeasure() - step) > .3f * step)
                continue;
            var rests = score.rests().stream().filter(r -> r.measureIndex() == key.measure()
                    && r.staffIndex() == key.staff() && r.staffCount() == key.count()).toList();
            if (rests.size() != 2 || rests.stream().noneMatch(r -> r.durationBeats() == .5
                    && r.positionInMeasure() > lows[2].positionInMeasure() + .05f)
                    || row.stream().map(notes::get).noneMatch(n -> n.stemDirection() == 1 && n.augmentationDots() == 1
                    && n.unbeamedDurationBeats() == 1 && n.positionInMeasure() < lows[0].positionInMeasure())
                    || row.stream().map(notes::get).noneMatch(n -> n.stemDirection() == 1 && n.beamCount() == 1 && n.augmentationDots() == 0
                    && n.positionInMeasure() > lows[2].positionInMeasure())) continue;
            if (!filledRails(prepared, width, height, bar, gap, lows)
                    || !filledRails(raw, width, height, bar, gap, lows)) continue;
            String id = "filled-dyad-rails:" + page + ":" + down.get(0);
            var columns = List.of(0, 2).stream().map(j -> new ScoreBeamSource.Column(List.of(
                    new ScoreBeamSource.Anchor(page, down.get(j)), new ScoreBeamSource.Anchor(page, down.get(j + 1))))).toList();
            var pair = new ScoreBeamSource.Group(id, columns, List.of(3), List.of());
            var merged = PrintedBeamSource.supplement(score.beamSource(),
                    ScoreBeamSource.capture(page, notes.size(), List.of(pair), List.of()), page);
            if (merged == score.beamSource()) continue;
            var edited = new ArrayList<>(score.notes());
            for (int i : down.subList(2, 4)) edited.set(i, notes.get(i).withBeamCount(2));
            score = score.withBeamSource(merged).withNotes(edited,
                    java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                    .withClockContextSource(score.clockContextSource().withoutNoteObservations(Set.copyOf(down.subList(2, 4))));
        }
        return score;
    }

    private static boolean ordinaryDyad(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !n.crossStaffBeam() && !grace(n) && n.tupletDivisor() == 1 && n.augmentationDots() == 0
                && NoteOrnament.tremoloBeams(n.articulations()) == 0;
    }

    private static boolean filledRails(byte[] ink, int w, int h, MeasureRegion bar, float gap, ScoreNoteEvent[] lows) {
        var a = OpposedSixteenthVoice.sourceStem(lows[0], bar, ink, w, h, gap, -1);
        var b = OpposedSixteenthVoice.sourceStem(lows[1], bar, ink, w, h, gap, -1);
        if (a == null || b == null) return false;
        int dx = b.x() - a.x(), dy = b.endY() - a.endY();
        if (dx < 2 * gap || dx > 6 * gap || Math.abs(dy) > .24f * dx) return false;
        int inset = Math.round(.38f * gap), broad = 0, split = 0;
        for (int i = inset; i <= dx - inset; i++) {
            int y = a.endY() + Math.round((float) dy * i / dx);
            if (y < 2 * gap || y + .5f * gap >= h) return false;
            int pixel = y * w + a.x() + i;
            if ((ink[pixel - Math.round(1.7f * gap) * w] & 255) < 155
                    || (ink[pixel + Math.round(.28f * gap) * w] & 255) < 155) continue;
            int peak = 0, core = 0;
            for (int k = Math.round(.12f * gap); k <= Math.round(1.25f * gap); k++) {
                int gray = ink[pixel - k * w] & 255;
                if (k > .43f * gap && k < gap) peak = Math.max(peak, gray);
                else core = Math.max(core, gray);
            }
            if (core >= 95 || peak > 160) continue;
            broad++;
            if (peak >= core + 25) split++;
        }
        int length = dx - 2 * inset + 1;
        return broad >= .85f * length && split >= .25f * length;
    }

    private static ScorePageInterpretation dottedHooks(ScorePageInterpretation score, Planes p) {
        var notes = score.notes();
        if (score.beamSource().groups().isEmpty() || notes.size() > 1024 || score.rests().size() > 1024
                || notes.stream().noneMatch(n -> n.beamCount() == 2
                && n.augmentationDots() == 1 && n.stemDirection() == -1)) return score;
        var beams = score.beamSource();
        var groups = new ArrayList<>(beams.groups());
        var revised = new ArrayList<>(notes);
        var changed = new HashSet<Integer>();
        int index = -1;
        for (var group : beams.resolve().groups()) {
            index++;
            var source = group.source();
            if (!source.bridges().equals(List.of(3)) || !source.hooks().isEmpty()
                    || group.columns().stream().anyMatch(c -> !c.usable() || c.source().members().size() != 1)) continue;
            int first = group.columns().get(0).owners().get(0);
            var a = notes.get(first);
            var b = notes.get(group.columns().get(1).owners().get(0));
            if (a.measureIndex() < 0 || a.measureIndex() >= score.measures().size()
                    || score.clockContextSource().ownsNote(first)) continue;
            if (!forwardHook(score, revised, a, b, p)) continue;
            revised.set(first, a.withBeamCount(3));
            changed.add(first);
            groups.set(index, new ScoreBeamSource.Group(source.id(), source.columns(), source.bridges(),
                    List.of(new ScoreBeamSource.Hook(0, 3, ScoreBeamSource.Direction.FORWARD))));
        }
        return changed.isEmpty() ? score
                : score.withNotes(revised, java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                        .withBeamSource(new ScoreBeamSource(groups, beams.detachedColumns(), beams.noteOrigins()))
                        .withClockContextSource(score.clockContextSource().withoutNoteObservations(changed));
    }

    // A short attack before a dotted sixteenth can own a forward hook.
    // Require a single overfull line and two independent views of the rail gap.
    private static boolean forwardHook(ScorePageInterpretation score, List<ScoreNoteEvent> notes,
            ScoreNoteEvent a, ScoreNoteEvent b, Planes p) {
        int m = a.measureIndex();
        if (b.measureIndex() != m || m == 0 && score.openingPickup()
                || score.measures().get(m).cadenceQuarterBeats() != 0 || a.staffIndex() != b.staffIndex()
                || a.beamCount() != 2 || b.beamCount() != 2
                || a.augmentationDots() != 0 || b.augmentationDots() != 1
                || a.stemDirection() != -1 || b.stemDirection() != -1) return false;
        int steps = b.staffStep() - a.staffStep();
        if (Math.abs(steps) < 2) return false;
        var bar = score.measures().get(m);
        float left = bar.left() * p.width, width = (bar.right() - bar.left()) * p.width;
        float ax = left + a.positionInMeasure() * width, ay = a.pageY() * p.height;
        float bx = left + b.positionInMeasure() * width, by = b.pageY() * p.height;
        float gap = Math.round(2 * (ay - by) / steps);
        if (gap < 10 || gap > 28 || bx - ax < 1.65f * gap || bx - ax > 4.1f * gap) return false;
        double span = 0, duration = 0;
        for (var meter : score.meterChanges()) if (meter.measureIndex() <= m) span = meter.quarterBeats();
        float previous = -1;
        for (var n : notes) {
            if (n.measureIndex() != m || n.staffIndex() != a.staffIndex()) continue;
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.tupletDivisor() != 1 || n.crossStaffBeam()
                    || n.tiedFromPrevious() || n.boundaryTies() != 0 || ScoreNoteTiming.grace(n)
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.positionInMeasure() - previous < .018f
                    || n.positionInMeasure() > a.positionInMeasure() && n.positionInMeasure() < b.positionInMeasure()) return false;
            previous = n.positionInMeasure();
            duration += ScoreNoteTiming.writtenDurationBeats(n);
        }
        for (var rest : score.rests()) if (rest.measureIndex() == m && rest.staffIndex() == a.staffIndex())
            duration += rest.durationBeats();
        return span > 0 && duration == span + .125 && attached(p.prepared, p, ax, ay, bx, by, gap)
                && attached(p.raw, p, ax, ay, bx, by, gap);
    }

    private static boolean attached(byte[] ink, Planes p, float ax, float ay, float bx, float by, float gap) {
        int w = p.width, h = p.height;
        var left = PairedTremoloInk.stem(ink, w, h, ax, ay, gap, -1);
        var right = PairedTremoloInk.stem(ink, w, h, bx, by, gap, -1);
        if (left == null || right == null || left.endY() < 1 || left.x() + 1 >= w) return false;
        var owner = new OwnedTertiaryBeamlets.Axis(left.x(), left.endY(), 1);
        var peer = List.of(new OwnedTertiaryBeamlets.Axis(right.x(), right.endY(), 1));
        var axes = List.of(owner);
        int x = left.x() + 1;
        if ((ink[left.endY() * w + x] & 255) < 155 && (ink[(left.endY() - 1) * w + x] & 255) < 155)
            axes = List.of(owner, new OwnedTertiaryBeamlets.Axis(x, left.endY(), 1));
        return OwnedTertiaryBeamlets.proveSide(ink, w, h, axes, peer, gap, 1)
                && !OwnedTertiaryBeamlets.proveSide(ink, w, h, peer, axes, gap, -1);
    }

    private static boolean faintMixedRun(ScorePageInterpretation score, Planes p,
            List<PlayingTechniqueDetector.Staff> staffs, int index) {
        if (index + 2 >= score.notes().size() || staffs == null) return false;
        var first = score.notes().get(index);
        if (first.beamCount() != 2 || first.staffCount() != 2 || first.staffIndex() != 0
                || first.measureIndex() < 0 || first.measureIndex() >= score.measures().size()) return false;
        var bar = score.measures().get(first.measureIndex());
        float gap = upperQuartetGap(first, bar, p, staffs);
        if (gap == 0) return false;
        int y = Math.round(first.pageY() * p.height);
        int[] x = new int[3];
        for (int i = 0; i < 3; i++) {
            var n = score.notes().get(index + i);
            if (n.measureIndex() != first.measureIndex() || n.staffCount() != 2 || n.staffIndex() != 0
                    || n.stemDirection() != 1 || n.staffStep() != first.staffStep() || n.tupletDivisor() != 1
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.crossStaffBeam()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.beamCount() != (i == 2 ? 1 : 2)
                    || n.augmentationDots() != 0 || ScoreNoteTiming.grace(n)
                    || i != 0 && n.leadingRestBeats() != 0 || i != 2 && n.followingRestBeats() != 0
                    || Math.abs(n.pageY() * p.height - y) > gap * .3f) return false;
            x[i] = Math.round((bar.left() + (bar.right() - bar.left()) * n.positionInMeasure()) * p.width + .62f * gap);
            if (i > 0 && x[i] - x[i-1] > gap * 4) return false;
        }
        for (var ink : List.of(p.raw, p.prepared)) {
            if (!OmrScoreInterpreter.faintPairedRails(ink, p.width, x[0], x[1], y, gap, 2)
                    || !OmrScoreInterpreter.faintPairedRails(ink, p.width, x[1], x[2], y, gap, 1)) return false;
            int clear = Math.round(gap * .42f);
            if (x[0] < clear || x[2] + clear >= p.width) return false;
            for (int row = y - Math.round(4.5f * gap); row < y - 1.75f * gap; row++)
                if ((ink[row*p.width + x[0] - clear] & 255) < 120
                        || (ink[row*p.width + x[2] + clear] & 255) < 120) return false;
        }
        return true;
    }

    private static ScorePageInterpretation complete(ScorePageInterpretation score, Planes planes,
            List<PlayingTechniqueDetector.Staff> staffs, boolean late) {
        var source = score.beamSource();
        var notes = score.notes();
        var occupied = new HashSet<ScoreBeamSource.Anchor>();
        var ambiguous = new HashSet<ScoreBeamSource.Anchor>();
        var seen = new HashSet<ScoreBeamSource.Anchor>();
        for (var origin : source.noteOrigins()) {
            if (origin.isPresent() && !seen.add(origin.get())) ambiguous.add(origin.get());
        }
        occupied.addAll(ambiguous);
        for (var group : source.groups())
            for (var column : group.columns()) occupied.addAll(column.members());
        for (var column : source.detachedColumns()) occupied.addAll(column.members());
        var groups = new ArrayList<>(source.groups());
        if (late || planes.raw == planes.prepared) {
            // With one raster require a complete, isolated run of plain eighths.
            score = chordRails(score, planes, staffs, occupied, groups, ambiguous, late);
            return groups.equals(source.groups()) ? score
                    : score.withBeamSource(new ScoreBeamSource(groups, source.detachedColumns(), source.noteOrigins()));
        }
        var resolved = source.resolve().groups();
        for (int i = 0; i < resolved.size(); i++) {
            var group = resolved.get(i);
            var original = group.source();
            if (!original.hooks().isEmpty() || original.tupletMark() != null
                    || group.columns().stream().anyMatch(c -> c.owners().size() != 1
                            || c.source().members().size() != 1 || !c.usable())) continue;
            int first = group.columns().get(0).owners().get(0);
            int last = group.columns().get(group.columns().size() - 1).owners().get(0);
            if (last - first + 1 != group.columns().size()) continue;
            var completed = completeSecondaryRail(score, planes, staffs, original, first);
            if (completed != original) {
                groups.set(i, completed);
                original = completed;
            }
            int mask = original.bridges().get(0);
            if ((mask != 1 && mask != 3) || original.bridges().stream().anyMatch(bridge -> bridge != mask))
                continue;
            var mixedTail = mixedTripletTail(score, planes, staffs, source, occupied, original, first, last);
            if (mixedTail != null) {
                groups.set(i, mixedTail);
                continue;
            }
            var left = column(source, occupied, first - 1);
            var right = column(source, occupied, last + 1);
            var start = original.columns().get(0);
            if (left != null && (!samePage(start, left) || !edge(score, planes, staffs, first - 1, first, mask)))
                left = null;
            if (right != null && (!samePage(start, right) || !edge(score, planes, staffs, last, last + 1, mask)))
                right = null;
            if (left == null && right == null) continue;
            var columns = new ArrayList<>(original.columns());
            var bridges = new ArrayList<>(original.bridges());
            if (left != null) {
                columns.add(0, left);
                bridges.add(0, mask);
                occupied.addAll(left.members());
            }
            if (right != null) {
                columns.add(right);
                bridges.add(mask);
                occupied.addAll(right.members());
            }
            groups.set(i, new ScoreBeamSource.Group(original.id(), columns, bridges, List.of()));
        }
        for (int i = 0; i + 1 < notes.size(); i++) {
            var a = column(source, occupied, i);
            var b = column(source, occupied, i + 1);
            if (a == null || b == null || !samePage(a, b)) continue;
            boolean grace = gracePair(score, planes, staffs, i);
            if (grace) {
                add(groups, occupied, List.of(a, b), List.of(1));
                continue;
            }
            var c = column(source, occupied, i + 2);
            if (c != null && samePage(a, c) && faintMixedRun(score, planes, staffs, i)) {
                add(groups, occupied, List.of(a, b, c), List.of(3, 1));
                continue;
            }
            if (c == null || !samePage(a, c) || !eighthTriplet(notes.get(i)) || !eighthTriplet(notes.get(i + 1))
                    || !eighthTriplet(notes.get(i + 2)) || !edge(score, planes, staffs, i, i + 1, 1)
                    || !edge(score, planes, staffs, i + 1, i + 2, 1)) continue;
            add(groups, occupied, List.of(a, b, c), List.of(1, 1));
        }
        pairedRails(score, planes, staffs, occupied, groups);
        chordRails(score, planes, staffs, occupied, groups, ambiguous, late);
        return groups.equals(source.groups()) ? score
                : score.withBeamSource(new ScoreBeamSource(groups, source.detachedColumns(), source.noteOrigins()));
    }

    /** A source-filled head sharing an eighth-note shaft and its printed rail cannot be a half note. */
    private static ScorePageInterpretation restoreFilledChordBeams(ScorePageInterpretation score, Planes planes,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs == null || staffs.size() > 128 || score.notes().size() > 4096
                || score.beamSource().noteOrigins().size() != score.notes().size()) return score;
        var notes = score.notes();
        if (notes.stream().noneMatch(n -> n.beamCount() == 0
                && (n.unbeamedDurationBeats() == 1 || n.unbeamedDurationBeats() == 2))) return score;
        var edited = new ArrayList<>(notes);
        var changed = new HashSet<Integer>();
        var source = score.beamSource();
        var seen = new HashSet<ScoreBeamSource.Anchor>();
        var blocked = new HashSet<ScoreBeamSource.Anchor>();
        for (var origin : source.noteOrigins())
            if (origin.isPresent() && !seen.add(origin.get())) blocked.add(origin.get());
        for (var group : source.groups())
            if (group.tupletMark() != null || !group.hooks().isEmpty())
                for (var column : group.columns()) blocked.addAll(column.members());
        for (int bar = 0; bar < score.measures().size(); bar++) {
            var region = score.measures().get(bar);
            for (var staff : staffs) {
                float gap = staff.gap(), center = (staff.top() + staff.bottom()) * .5f / planes.height();
                if (gap < 10 || gap > 28 || center < region.top() || center > region.bottom()) continue;
                var order = new ArrayList<Integer>();
                for (int i = 0; i < notes.size(); i++) {
                    var n = notes.get(i);
                    if (n.measureIndex() == bar && n.staffIndex() == staff.index() && n.staffCount() == staff.count())
                        order.add(i);
                }
                order.sort(java.util.Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
                float measureWidth = (region.right() - region.left()) * planes.width();
                var ranges = new ArrayList<int[]>();
                for (int i = 0; i < order.size();) {
                    int next = i + 1;
                    while (next < order.size() && (notes.get(order.get(next)).positionInMeasure()
                            - notes.get(order.get(i)).positionInMeasure()) * measureWidth < gap * .65f) next++;
                    ranges.add(new int[] {i, next});
                    i = next;
                }
                for (int index = 0; index < ranges.size(); index++) {
                    int[] range = ranges.get(index);
                    if (range[1] - range[0] < 2 || range[1] - range[0] > 6) continue;
                    var chord = order.subList(range[0], range[1]);
                    int direction = filledChordDirection(notes, chord);
                    if (direction == 0 || !filledChordInk(notes, chord, region, gap, planes)) continue;
                    for (int owner : chord) edited.set(owner, notes.get(owner).withBeamAndStem(1, direction, 0));
                    var candidate = beamStem(edited, source, planes, blocked, order, range[0], range[1], gap, region, true, false);
                    float lean = 0;
                    if (candidate == null) {
                        lean = filledChordLean(notes, chord, region, planes, gap);
                        if (lean != 0) candidate = beamStem(edited, source, planes, blocked, order,
                                range[0], range[1], gap, region, true, false, lean);
                    }
                    if (candidate == null || !corroboratedEighth(score, planes, blocked, order, ranges, index, gap, region, candidate, lean)) {
                        for (int owner : chord) edited.set(owner, notes.get(owner));
                        continue;
                    }
                    for (int owner : chord) if (!edited.get(owner).equals(notes.get(owner))) changed.add(owner);
                }
            }
        }
        return changed.isEmpty() ? score
                : score.withNotes(edited, java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                        .withClockContextSource(score.clockContextSource().withoutNoteObservations(changed));
    }

    private static int filledChordDirection(List<ScoreNoteEvent> notes, List<Integer> chord) {
        int direction = 0;
        boolean beamed = false, unbeamed = false;
        for (int owner : chord) {
            var n = notes.get(owner);
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.tupletDivisor() != 1 || n.augmentationDots() != 0 || n.crossStaffBeam() || grace(n)
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0 || n.leadingRestBeats() != 0
                    || n.followingRestBeats() != 0) return 0;
            if (n.stemDirection() != 0) {
                if (direction != 0 && direction != n.stemDirection()) return 0;
                direction = n.stemDirection();
            }
            if (n.beamCount() == 0) {
                if (n.unbeamedDurationBeats() != 1 && n.unbeamedDurationBeats() != 2) return 0;
                unbeamed = true;
            } else if (n.beamCount() == 1) beamed = true;
            else return 0;
        }
        return beamed && unbeamed ? direction : 0;
    }

    private static boolean filledChordInk(List<ScoreNoteEvent> notes, List<Integer> chord, MeasureRegion region,
            float gap, Planes planes) {
        for (int owner : chord) {
            var n = notes.get(owner);
            float x = (region.left() + n.positionInMeasure() * (region.right() - region.left())) * planes.width();
            float y = n.pageY() * planes.height();
            if (!FilledSparseBeamHead.matches(planes.raw(), planes.width(), planes.height(), x, y, gap)
                    || !FilledSparseBeamHead.matches(planes.prepared(), planes.width(), planes.height(), x, y, gap)) return false;
        }
        return true;
    }

    // A tall tilted chord can move the shaft outside a vertical probe even
    // when each head is centered on the same printed stem.
    private static float filledChordLean(List<ScoreNoteEvent> notes, List<Integer> chord,
            MeasureRegion region, Planes p, float gap) {
        if (chord.size() < 3) return 0;
        var top = notes.get(chord.get(0));
        var bottom = top;
        for (int id : chord) {
            var n = notes.get(id);
            if (n.stemDirection() == 0 || n.unbeamedDurationBeats() > 1) return 0;
            if (n.pageY() < top.pageY()) top = n;
            if (n.pageY() > bottom.pageY()) bottom = n;
        }
        float extent = (bottom.pageY() - top.pageY()) * p.height;
        if (extent < 2.5f * gap) return 0;
        float span = (region.right() - region.left()) * p.width;
        float lean = (bottom.positionInMeasure() - top.positionInMeasure()) * span / extent;
        return Math.abs(lean) >= .04f && Math.abs(lean) <= .15f ? lean : 0;
    }

    private static Tip tiltedTip(byte[] ink, int width, int height, float x, float low, float high,
            int dir, float gap, float lean) {
        int near = Math.round(dir > 0 ? low : high), far = Math.round(dir > 0 ? high : low);
        int limit = Math.round(gap * 5);
        int from = far - dir * Math.round(gap * .25f), until = near - dir * limit;
        int threshold = BeamInkThreshold.at(ink, width, height, Math.round(x),
                Math.min(from, until), Math.max(from, until), gap);
        int best = 0, bestX = 0;
        for (int offset = Math.round(.4f * gap); offset <= Math.round(.85f * gap); offset++) {
            for (int y = from; y != until; y -= dir) {
                int col = Math.round(x + dir * offset + (y - near) * lean);
                if (col < 1 || col >= width - 1 || y < 0 || y >= height) break;
                int i = y * width + col;
                if ((ink[i] & 255) >= threshold && (ink[i - 1] & 255) >= threshold
                        && (ink[i + 1] & 255) >= threshold) break;
                int d = (near - y) * dir;
                if (d >= gap * 1.75f && d > best) {
                    best = d;
                    bestX = col;
                }
            }
        }
        return best == 0 || best >= limit - 1 ? null
                : new Tip(bestX, near - dir * (best - Math.round(gap * .28f)));
    }

    private static boolean corroboratedEighth(ScorePageInterpretation score, Planes planes,
            Set<ScoreBeamSource.Anchor> blocked, List<Integer> order, List<int[]> ranges, int index,
            float gap, MeasureRegion region, BeamStem candidate, float lean) {
        for (int side : new int[] {-1, 1}) {
            int adjacent = index + side;
            if (adjacent < 0 || adjacent >= ranges.size()) continue;
            int[] other = ranges.get(adjacent);
            var neighbor = beamStem(score.notes(), score.beamSource(), planes, blocked, order,
                    other[0], other[1], gap, region, true, false, lean);
            if (neighbor == null || neighbor.note().beamCount() != 1) continue;
            var left = side < 0 ? neighbor : candidate;
            var right = side < 0 ? candidate : neighbor;
            if (linked(score, planes, left, right, true)
                    && thickStripe(planes.raw(), planes, left.raw, right.raw, gap, lean != 0)
                    && thickStripe(planes.prepared(), planes, left.prepared, right.prepared, gap, lean != 0)) return true;
        }
        return false;
    }

    private static boolean thickStripe(byte[] ink, Planes planes, Tip a, Tip b, float gap, boolean tilted) {
        int dx = b.x - a.x;
        if (dx < gap * 1.25f || dx > gap * 8 || Math.abs(b.y - a.y) > dx * .45f) return false;
        int cutoff = tilted ? Math.min(160, BeamInkThreshold.at(ink, planes.width, planes.height,
                (a.x + b.x) / 2, Math.min(a.y, b.y), Math.max(a.y, b.y), gap)) : 160;
        int pad = Math.round(gap * .35f), samples = dx - 2 * pad;
        if (samples < 6) return false;
        // Reject a thin staff rule that might have biased the shaft-tip estimate.
        int thickness = Math.max(2, Math.round(gap * .13f));
        int drift = Math.round(gap * .48f);
        for (int shift = -drift; shift <= drift; shift++) {
            int count = 0;
            for (int x = pad; x < dx - pad; x++) {
                int y = Math.round(a.y + shift + x * (b.y - a.y) / (float) dx);
                if (y - thickness < 0 || y + thickness >= planes.height()) continue;
                int at = y * planes.width() + a.x + x, vertical = thickness * planes.width();
                if ((ink[at - vertical] & 255) < cutoff && (ink[at] & 255) < cutoff
                        && (ink[at + vertical] & 255) < cutoff) count++;
            }
            if (count >= samples * .85f) return true;
        }
        return false;
    }

    /** Some terminal shafts lose the second rail until the complete upper lane is known. */
    private static ScorePageInterpretation restoreThreeUpperQuartets(
            ScorePageInterpretation score, Planes planes, List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = score.notes();
        var source = score.beamSource();
        if (source.noteOrigins().size() != notes.size() || notes.size() < 12) return score;
        var byMeasure = new java.util.LinkedHashMap<Integer, List<Integer>>();
        for (int index = 0; index < notes.size(); index++) {
            var note = notes.get(index);
            if (note.staffCount() == 2 && note.staffIndex() == 0
                    && note.measureIndex() >= 0 && note.measureIndex() < score.measures().size())
                byMeasure.computeIfAbsent(note.measureIndex(), ignored -> new ArrayList<>()).add(index);
        }
        for (var rest : score.rests())
            if (rest.staffIndex() == 0) byMeasure.remove(rest.measureIndex());
        List<ScoreNoteEvent> edited = null;
        var changed = new HashSet<Integer>();
        for (var entry : byMeasure.entrySet()) {
            var owners = entry.getValue();
            if (!requiresWholeLaneProof(notes, owners)) continue;
            owners.sort(java.util.Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var bar = score.measures().get(entry.getKey());
            float gap = upperQuartetGap(notes.get(owners.get(0)), bar, planes, staffs);
            if (gap == 0 || bar.cadenceQuarterBeats() != 0) continue;
            var firstOrigin = source.noteOrigins().get(owners.get(0));
            if (firstOrigin.isEmpty()) continue;
            var heads = new ArrayList<ClosedSixteenthDyads.Head>(12);
            for (int owner : owners) {
                var note = notes.get(owner);
                float x = (bar.left() + note.positionInMeasure() * (bar.right() - bar.left())) * planes.width();
                heads.add(new ClosedSixteenthDyads.Head(owner, note.withBeamAndStem(2, -1),
                        x, note.pageY() * planes.height()));
            }
            if (!threePairedClosedQuartets(heads, planes, gap)) continue;
            var rebuilt = ClosedSixteenthDyads.replaceMonophonicDoubleRails(
                    source, firstOrigin.get().pageIndex(), heads);
            if (rebuilt == source) continue;
            source = rebuilt;
            if (edited == null) edited = new ArrayList<>(notes);
            for (var head : heads)
                if (!head.note().equals(notes.get(head.owner()))) {
                    edited.set(head.owner(), head.note());
                    changed.add(head.owner());
                }
        }
        return edited == null ? score
                : score.withNotes(edited, java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                        .withBeamSource(source)
                        .withClockContextSource(score.clockContextSource().withoutNoteObservations(changed));
    }

    private static boolean requiresWholeLaneProof(List<ScoreNoteEvent> notes, List<Integer> owners) {
        return owners.size() == 12 && owners.stream().anyMatch(i -> notes.get(i).beamCount() == 1)
                && owners.stream().allMatch(i -> ordinaryDownstemHead(notes.get(i)));
    }

    private static boolean ordinaryDownstemHead(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && note.beamCount() >= 1 && note.beamCount() <= 2 && note.stemDirection() <= 0
                && note.unbeamedDurationBeats() == 0 && note.augmentationDots() == 0
                && note.tupletDivisor() == 1 && note.tupletNormalNotes() == 1
                && !note.crossStaffBeam() && (note.articulations() & NoteOrnament.GRACE) == 0
                && NoteOrnament.tremoloBeams(note.articulations()) == 0
                && note.leadingRestBeats() == 0 && note.followingRestBeats() == 0;
    }

    private static float upperQuartetGap(ScoreNoteEvent first, MeasureRegion bar, Planes planes,
            List<PlayingTechniqueDetector.Staff> staffs) {
        float y = first.pageY() * planes.height();
        for (var staff : staffs)
            if (staff.count() == 2 && staff.index() == 0 && staff.gap() >= 11 && staff.gap() <= 29
                    && staff.top() >= bar.top() * planes.height() - staff.gap()
                    && staff.bottom() <= bar.bottom() * planes.height() + staff.gap()
                    && Math.abs(y - (staff.bottom() - first.staffStep() * staff.gap() * .5f))
                            <= staff.gap() * .7f) return staff.gap();
        return 0;
    }

    private static boolean threePairedClosedQuartets(List<ClosedSixteenthDyads.Head> heads,
            Planes planes, float gap) {
        var x = new float[4];
        var y = new float[4];
        for (int group = 0; group < 12; group += 4) {
            for (int i = 0; i < 4; i++) {
                var head = heads.get(group + i);
                x[i] = head.x();
                y[i] = head.y();
            }
            if (PairedGraceBeamInk.closedDownstemQuartet(
                    planes.prepared(), planes.raw(), planes.width(), planes.height(), x, y, gap) == null)
                return false;
        }
        return true;
    }

    // Run after duration corrections on the full page, before any projection.
    // A page of unrelated systems may have the same number of physical staff rows.
    private static boolean alignedEnsemble(List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs.size() < 3 || staffs.size() > 256) return false;
        for (int i = 0; i < staffs.size(); i++) {
            var staff = staffs.get(i);
            if (staff.count() != staffs.size() || staff.index() != i
                    || i > 0 && staffs.get(i - 1).bottom() >= staff.top()) return false;
        }
        return true;
    }

    // The shorter voice can lose its stem at a simultaneous attack. Do not
    // let the longer voice absorb it when the two shafts and the complete
    // lower double beam survive independently in both images.
    private static ScorePageInterpretation splitAttack(ScorePageInterpretation score, Planes p,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = score.notes();
        var origins = score.beamSource().noteOrigins();
        if (staffs == null || p.raw == p.prepared || p.raw == null || p.prepared == null
                || p.raw.length != (long) p.width * p.height || p.raw.length != p.prepared.length
                || notes.size() > 1024 || origins.size() != notes.size()) return score;
        List<ScoreNoteEvent> changed = null;
        for (int i = 0; i < notes.size(); i++) {
            var low = notes.get(i);
            if (low.stemDirection() != 0 || low.beamCount() != 1 || !plainAttack(low)
                    || low.measureIndex() < 0 || low.measureIndex() >= score.measures().size()
                    || origins.get(i).isEmpty()) continue;
            var bar = score.measures().get(low.measureIndex());
            float gap = 0;
            for (var staff : staffs) {
                if (staff.index() != low.staffIndex() || staff.count() != low.staffCount()
                        || Math.abs(staff.bottom() - low.staffStep() * .5f * staff.gap()
                        - low.pageY() * p.height) > .5f * staff.gap()) continue;
                if (gap != 0) { gap = 0; break; }
                gap = staff.gap();
            }
            if (gap == 0) gap = localAttackGap(notes, low, bar, p);
            if (!(gap >= 9 && gap <= 26)) continue;
            float span = (bar.right() - bar.left()) * p.width;
            ScoreNoteEvent high = null, tail = null;
            for (var n : notes) {
                if (n == low || n.measureIndex() != low.measureIndex() || n.staffIndex() != low.staffIndex()) continue;
                float dx = (n.positionInMeasure() - low.positionInMeasure()) * span / gap;
                if (dx < -.65f || dx > 7) continue;
                if (Math.abs(dx) <= .32f && high == null && n.stemDirection() == 1 && n.beamCount() == 1
                        && n.staffStep() > low.staffStep() && n.pageY() < low.pageY()) high = n;
                else if (dx >= 2.75f && tail == null && n.stemDirection() == -1 && n.beamCount() == 2) tail = n;
                else { high = null; break; }
            }
            if (high == null || tail == null || !plainAttack(high) || !plainAttack(tail)) continue;
            if (!lowerPair(p.raw, p, gap, bar, high, low, tail)
                    || !lowerPair(p.prepared, p, gap, bar, high, low, tail)) continue;
            var key = origins.get(i).get();
            if (Collections.frequency(origins, origins.get(i)) != 1
                    || score.beamSource().groups().stream().flatMap(g -> g.columns().stream())
                    .anyMatch(c -> c.members().contains(key))
                    || score.beamSource().detachedColumns().stream().anyMatch(c -> c.members().contains(key))) continue;
            if (changed == null) changed = new ArrayList<>(notes);
            changed.set(i, low.withBeamAndStem(2, -1));
        }
        return changed == null ? score : score.withRestTiming(changed, score.rests());
    }

    // A nominal system frame can miss a tilted staff. Estimate local scale
    // from concurrent heads, then require independent five-line fits.
    private static float localAttackGap(List<ScoreNoteEvent> notes, ScoreNoteEvent low,
            MeasureRegion bar, Planes p) {
        float span = (bar.right() - bar.left()) * p.width;
        int x = Math.round(bar.left() * p.width + low.positionInMeasure() * span);
        for (var n : notes) {
            if (n.staffIndex() != low.staffIndex() || n.measureIndex() != low.measureIndex()
                    || n.staffCount() != low.staffCount() || n.beamCount() != 1 || n.stemDirection() != 1
                    || n.staffStep() <= low.staffStep() || !plainAttack(n)) continue;
            float gap = 2 * p.height * (low.pageY() - n.pageY()) / (n.staffStep() - low.staffStep());
            if (!(gap >= 9 && gap <= 26)
                    || Math.abs(low.positionInMeasure() - n.positionInMeasure()) * span > .32f * gap) continue;
            float y = low.pageY() * p.height + low.staffStep() * .5f * gap;
            return registeredGap(p, x, y, gap);
        }
        return 0;
    }

    private static float registeredGap(Planes p, int x, float floor, float gap) {
        var a = PrintedDirectionStaff.printedRules(p.prepared, p.width, p.height, x, floor, gap);
        if (a == null || Math.abs(a[0] - floor) > .25f * gap) return 0;
        var b = PrintedDirectionStaff.printedRules(p.raw, p.width, p.height, x, floor, gap);
        return b != null && Math.abs(a[0] - b[0]) <= .16f * gap
                && Math.abs(a[1] - b[1]) <= .08f * gap ? b[1] : 0;
    }

    private static boolean plainAttack(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !n.crossStaffBeam() && !grace(n) && n.tupletDivisor() == 1 && n.augmentationDots() == 0
                && n.followingRestBeats() == 0 && NoteOrnament.tremoloBeams(n.articulations()) == 0;
    }

    private static boolean lowerPair(byte[] ink, Planes p, float gap, MeasureRegion bar,
            ScoreNoteEvent high, ScoreNoteEvent low, ScoreNoteEvent tail) {
        int x = Math.round((bar.left() + low.positionInMeasure() * (bar.right() - bar.left())) * p.width);
        int y = Math.round(low.pageY() * p.height);
        // Under heavy shading even blank paper can pass a fixed stem cutoff.
        int limit = BeamInkThreshold.at(ink, p.width, p.height, x, y, y + Math.round(3 * gap), gap);
        if (limit == 165) limit = 170;
        var a = OpposedSixteenthVoice.sourceStem(low, bar, ink, p.width, p.height, gap, -1, limit);
        var b = OpposedSixteenthVoice.sourceStem(tail, bar, ink, p.width, p.height, gap, -1, limit);
        return a != null && b != null
                && OpposedSixteenthVoice.sourceStem(high, bar, ink, p.width, p.height, gap, 1, limit) != null
                && (OpposedSixteenthVoice.doubleRails(ink, p.width, p.height, gap, -1,
                        new PairedTremoloInk.Stem[]{a, b}, 0, 1, 2.5f, .4f, Math.min(140, limit - 10))
                || shadedRails(ink, p.width, p.height, gap, a, b));
    }

    // In shadows the narrow channel between two beams may be darker than
    // the ink threshold. Require a sustained trough in ink density between
    // two continuous dark cores, following the slope of the stem tips.
    private static boolean shadedRails(byte[] ink, int width, int height, float gap,
            PairedTremoloInk.Stem a, PairedTremoloInk.Stem b) {
        int span = b.x() - a.x(), rise = b.endY() - a.endY();
        if (span < 2.5f * gap || Math.abs(rise) > .4f * span) return false;
        int inset = Math.round(.42f * gap);
        int near = Math.round(.32f * gap), far = Math.round(.56f * gap);
        int samples = span - 2 * inset + 1;
        for (int d = Math.round(.6f * gap); d <= Math.round(.8f * gap); d++) {
            int supported = 0;
            for (int dx = inset; dx <= span - inset; dx++) {
                int y = a.endY() + Math.round(rise * dx / (float) span) - d;
                if (y < far || y + far >= height) return false;
                int at = y * width + a.x() + dx;
                int channel = Math.min(ink[at] & 255, ink[at - width] & 255);
                int limit = Math.min(120, channel - 32);
                int i = near;
                while (i <= far && (ink[at + i * width] & 255) <= limit
                        && (ink[at - i * width] & 255) <= limit) i++;
                if (i > far) supported++;
            }
            if (supported >= .8f * samples) return true;
        }
        return false;
    }

    // A tilted shaft can cross the top two rules just below its free end.
    // A real beam thickens at least one flank, even if it sits on the rule.
    private static boolean thinCrossing(byte[] ink, int w, int x, int y, float gap, int limit) {
        int from = Math.round(.44f * gap), to = Math.round(.8f * gap);
        int radius = Math.round(.42f * gap);
        for (int side = -1; side <= 1; side += 2) {
            int count = 0;
            for (int i = from; i <= to; i++)
                for (int row = y - radius; row <= y + radius; row++)
                    if ((ink[row * w + x + side * i] & 255) < limit) count++;
            if (count < .055f * gap * (to - from + 1) || count > .34f * gap * (to - from + 1))
                return false;
        }
        return true;
    }

    // A remote chord member can be mistaken for a flagged attack even though
    // the same bare shaft crosses the stack and ends past the opposite head.
    private static ArrayList<ScoreNoteEvent> sharedQuarters(ScorePageInterpretation score, Planes planes,
            int[] first, int[] next) {
        var notes = score.notes();
        var source = score.beamSource();
        int width = planes.width, height = planes.height;
        ArrayList<ScoreNoteEvent> edits = null;
        outer: for (int index = 0; index < notes.size(); index++) {
            var seed = notes.get(index);
            if (seed.staffCount() != 2 || seed.beamCount() != 1 || seed.augmentationDots() > 1
                    || seed.measureIndex() < 0 || seed.measureIndex() >= score.measures().size()) continue;
            var bar = score.measures().get(seed.measureIndex());
            float span = width * (bar.right() - bar.left());
            var column = new ArrayList<Integer>();
            int dir = 0;
            var high = seed;
            var low = seed;
            for (int i = first[seed.measureIndex()] - 1; i >= 0; i = next[i] - 1) {
                var n = notes.get(i);
                if (n.staffIndex() != seed.staffIndex()
                        || Math.abs(n.positionInMeasure() - seed.positionInMeasure()) * span > .32f * 26) continue;
                if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam()
                        || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.tiedFromPrevious()
                        || n.boundaryTies() != 0 || n.tupletDivisor() != 1 || n.articulations() != 0
                        || n.augmentationDots() != seed.augmentationDots() || n.harmonicSemitones() != 0
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || n != seed && (n.beamCount() != 0 || n.unbeamedDurationBeats() != 1)) continue outer;
                if (n.stemDirection() != 0) {
                    if (dir != 0 && n.stemDirection() != dir) continue outer;
                    dir = n.stemDirection();
                }
                if (n.staffStep() > high.staffStep()) high = n;
                if (n.staffStep() < low.staffStep()) low = n;
                column.add(i);
            }
            int steps = high.staffStep() - low.staffStep();
            if (column.size() < 2 || column.size() > 4 || steps < 5 || steps > 9 || dir == 0
                    || (dir > 0 ? low : high) != seed) continue;
            float gap = 2 * height * (low.pageY() - high.pageY()) / steps;
            int x = Math.round(width * bar.left() + seed.positionInMeasure() * span);
            int near = Math.round(height * (dir > 0 ? high : low).pageY());
            int far = Math.round(height * seed.pageY());
            if (!(gap >= 9 && gap <= 26 && x > 3 * gap && x < width - 3 * gap
                    && Math.min(near, far) > 5 * gap && Math.max(near, far) < height - 5 * gap)) continue;
            for (int i : column) {
                var n = notes.get(i);
                if (Math.abs(n.positionInMeasure() - seed.positionInMeasure()) * span > .24f * gap
                        || Math.abs((n.pageY() - high.pageY()) * height - (high.staffStep() - n.staffStep()) * gap / 2) > .22f * gap)
                    continue outer;
                var origin = source.noteOrigins().get(i);
                if (origin.isEmpty() || Collections.frequency(source.noteOrigins(), origin) != 1
                        || source.groups().stream().flatMap(t -> t.columns().stream()).anyMatch(c -> c.members().contains(origin.get()))
                        || source.detachedColumns().stream().anyMatch(c -> c.members().contains(origin.get()))) continue outer;
            }
            int stem = isolatedStackShaft(planes.prepared, width, x, near, far, dir, gap);
            if (stem < 0 || Math.abs(stem - isolatedStackShaft(planes.raw, width, x, near, far, dir, gap)) > gap * .15f) continue;
            if (edits == null) edits = new ArrayList<>(notes);
            for (int i : column) edits.set(i, notes.get(i).withBeamAndStem(0, dir, 1));
        }
        return edits;
    }

    private static int isolatedStackShaft(byte[] ink, int w, int x, int near, int far, int dir, float gap) {
        int min = Math.round(gap * .46f), max = Math.round(gap * .78f);
        int span = Math.abs(far - near), reach = Math.round(gap * 3);
        int stem = -1;
        for (int k = min; k <= max; k++) {
            int hits = 0;
            for (int i = -reach; i < span; i++)
                if ((ink[(near + dir * i) * w + x + dir * k] & 255) < 222) hits++;
            if (hits >= (span + reach) * .95f) stem = x + dir * k;
            int opposite = 0;
            for (int i = 1; i < reach; i++)
                if ((ink[(far + dir * i) * w + x - dir * k] & 255) < 222) opposite++;
            if (opposite > reach * .55f) return -1;
        }
        if (stem < 0) return -1;
        // A visible extension beyond the free end is not an isolated quarter.
        int beyond = 0;
        for (int i = Math.round(3.85f * gap); i <= gap * 4.75f; i++)
            if ((ink[(near - dir * i) * w + stem] & 255) < 222) beyond++;
        if (beyond > gap * .45f) return -1;
        int branch = 0;
        for (int i = Math.round(gap * .75f); i <= gap * 4; i++) {
            int row = (near - dir * i) * w + stem;
            int dark = 0;
            for (int k = min; k <= gap * 1.1f; k++)
                if ((ink[row + k] & 255) < 150 || (ink[row - k] & 255) < 150
                        || Math.min(ink[row + k] & 255, ink[row - k] & 255) + 18
                        < Math.min(ink[row + max * 2] & 255, ink[row - max * 2] & 255)) dark++;
            if (dark >= gap * .17f) branch++;
        }
        return branch <= gap * .2f ? stem : -1;
    }

    private static ScorePageInterpretation unflaggedStacks(ScorePageInterpretation score, Planes p) {
        var notes = score.notes();
        var source = score.beamSource();
        if (notes.size() > 1024 || notes.size() != source.noteOrigins().size() || p.raw == p.prepared
                || p.raw == null || p.prepared == null || p.raw.length != (long) p.width * p.height
                || p.prepared.length != p.raw.length) return score;
        // Bucket once by measure. Notes added by a second voice can be out of order.
        int bars = score.measures().size();
        if (bars == 0 || bars > 4096) return score;
        int[] first = new int[bars], next = new int[notes.size()];
        for (int i = 0; i < notes.size(); i++) {
            int m = notes.get(i).measureIndex();
            if (m < 0 || m >= bars) continue;
            next[i] = first[m];
            first[m] = i + 1;
        }
        ArrayList<ScoreNoteEvent> edits = sharedQuarters(score, p, first, next);
        outer: for (var high : notes) {
            if (high.staffCount() < 2 || high.beamCount() != 1 || high.stemDirection() != 1 || high.staffStep() < 1
                    || high.staffStep() > 5 || !plainAttack(high) || high.measureIndex() < 0
                    || high.measureIndex() >= score.measures().size()) continue;
            var bar = score.measures().get(high.measureIndex());
            float span = (bar.right() - bar.left()) * p.width;
            var low = high;
            int size = 0;
            for (int i = first[high.measureIndex()] - 1; i >= 0; i = next[i] - 1) {
                var n = notes.get(i);
                if (n.staffIndex() != high.staffIndex()
                        || Math.abs(n.positionInMeasure() - high.positionInMeasure()) * span > .32f * 26) continue;
                if (n.staffStep() > high.staffStep() || n.beamCount() != 1 || n.stemDirection() != 1
                        || n.staffCount() != high.staffCount() || !plainAttack(n)) continue outer;
                if (n.staffStep() < low.staffStep()) low = n;
                size++;
            }
            int steps = high.staffStep() - low.staffStep();
            if (steps < 6 || size < 3) continue;
            float g = 2 * p.height * (low.pageY() - high.pageY()) / steps;
            if (!(g >= 9 && g <= 26)) continue;
            int x = Math.round(bar.left() * p.width + high.positionInMeasure() * span);
            int y = Math.round(high.pageY() * p.height);
            float floor = y + high.staffStep() * g * .5f;
            var a = PrintedDirectionStaff.printedRules(p.prepared, p.width, p.height, x, floor, g);
            if (a == null || Math.abs(a[0] - floor) > .25f * g) continue;
            var b = PrintedDirectionStaff.printedRules(p.raw, p.width, p.height, x, floor, g);
            if (b == null || Math.abs(a[0] - b[0]) > .16f * g || Math.abs(a[1] - b[1]) > .08f * g) continue;
            int tip = isolatedTip(p.prepared, p.width, p.height, x, y, a[0], a[1]);
            if (tip < 0 || Math.abs(tip - isolatedTip(p.raw, p.width, p.height, x, y, b[0], b[1])) > .16f * g) continue;
            var ids = new ArrayList<Integer>();
            for (int i = first[high.measureIndex()] - 1; i >= 0; i = next[i] - 1) {
                var n = notes.get(i);
                if (n.staffIndex() != high.staffIndex()
                        || Math.abs(n.positionInMeasure() - high.positionInMeasure()) * span > .32f * 26) continue;
                if (Math.abs(n.positionInMeasure() - high.positionInMeasure()) * span > .32f * g
                        || Math.abs(n.pageY() * p.height + n.staffStep() * g * .5f - floor) > .25f * g)
                    continue outer;
                var origin = source.noteOrigins().get(i);
                if (origin.isEmpty() || Collections.frequency(source.noteOrigins(), origin) != 1
                        || source.groups().stream().flatMap(t -> t.columns().stream()).anyMatch(c -> c.members().contains(origin.get()))
                        || source.detachedColumns().stream().anyMatch(c -> c.members().contains(origin.get()))) continue outer;
                ids.add(i);
            }
            if (edits == null) edits = new ArrayList<>(notes);
            for (int i : ids) edits.set(i, notes.get(i).withBeamAndStem(0, 1, 1));
        }
        return edits == null ? score : score.withRestTiming(edits, score.rests());
    }

    static int isolatedTip(byte[] ink, int w, int h, int x, int head, float floor, float gap) {
        return isolatedTip(ink, w, h, x, head, floor, gap, false);
    }

    private static int isolatedTip(byte[] ink, int w, int h, int x, int head, float floor, float gap, boolean tied) {
        if (!(gap >= 9 && gap <= 26 && x >= 2 * gap && x + 3 * gap < w
                && floor >= 6 * gap && floor + 3 * gap < h)) return -1;
        int top = Math.round(floor - 4 * gap);
        int first = top - Math.round(1.2f * gap);
        int last = head - Math.round(.62f * gap);
        if (last - top < gap || last - top > 3 * gap) return -1;
        int threshold = BeamInkThreshold.at(ink, w, h, x, first, last, gap);
        int near = Math.round(.36f * gap), far = Math.round(.76f * gap);
        int best = 0, tip = -1;
        for (int u = x + Math.round(.42f * gap); u <= x + Math.round(1.16f * gap); u++) {
            int y = first;
            while (y < top && (ink[y * w + u] & 255) >= threshold) y++;
            if (top - y < gap * (tied ? .19f : .27f) || top - y > gap * .92f) continue;
            for (int lean = -4; lean <= 4; lean++) {
                int hits = 0, blocked = 0, misses = 0;
                int row = y;
                for (; row <= last; row++) {
                    int center = u + Math.round(lean * .04f * (row - y));
                    int p = row * w + center;
                    if ((ink[p] & 255) < threshold) {
                        hits++;
                        misses = 0;
                    } else if (++misses > 2) break;
                    float line = top + Math.round((row - top) / gap) * gap;
                    if (Math.abs(row - line) <= Math.round(.25f * gap)) continue;
                    boolean branch = false;
                    for (int k = near; k <= far; k++)
                        if ((ink[p - k] & 255) < threshold || (ink[p + k] & 255) < threshold) branch = true;
                    if (branch && (!tied || row < top + .74f * gap) && ++blocked > .10f * gap) break;
                }
                if (row > last && hits > best && hits >= .94f * (last - y + 1)
                        && thinCrossing(ink, w, u, top, gap, threshold)
                        && (tied || thinCrossing(ink, w, u, top + Math.round(gap), gap, threshold))) {
                    best = hits;
                    tip = y;
                }
            }
        }
        return tip;
    }

    // A distant chord head can be recovered after the beam was captured.
    // Reattach only the far member of a proven continuous endpoint shaft.
    static ScorePageInterpretation endpointDyads(ScorePageInterpretation score, byte[] prepared, byte[] raw,
            int width, int height) {
        var source = score.beamSource();
        var notes = score.notes();
        if (source.groups().isEmpty() || source.noteOrigins().size() != notes.size()
                || notes.size() > 1024 || raw == null || prepared == null || raw == prepared
                || width < 1 || height < 1 || prepared.length != (long) width * height || raw.length != prepared.length)
            return score;
        var free = new HashMap<Integer, List<Integer>>();
        int next = 0;
        for (int i = 0; i < notes.size(); i++) {
            var anchor = source.noteOrigins().get(i).orElse(null);
            if (anchor != null) next = Math.max(next, anchor.noteIndex() + 1);
            else if (endpointEighth(notes.get(i)))
                free.computeIfAbsent(notes.get(i).measureIndex(), k -> new ArrayList<>()).add(i);
        }
        if (free.isEmpty()) return score;
        var runs = source.resolve().groups();
        for (var g : runs) for (var c : g.columns())
            for (var a : c.source().members()) next = Math.max(next, a.noteIndex() + 1);
        for (var c : source.detachedColumns())
            for (var a : c.members()) next = Math.max(next, a.noteIndex() + 1);
        var planes = new Planes(prepared, raw, width, height);
        var origins = new ArrayList<>(source.noteOrigins());
        var groups = new ArrayList<>(source.groups());
        boolean changed = false;
        for (int i = 0; i < runs.size(); i++) {
            var run = runs.get(i);
            var g = run.source();
            if (g.tupletMark() != null || !g.hooks().isEmpty() || g.columns().size() != 3
                    || run.bridgeMask(0) != 1 || run.bridgeMask(1) != 1) continue;
            for (int edge = 0; edge <= 2; edge += 2) {
                var col = run.columns().get(edge);
                if (col.owners().size() != 1 || col.source().members().size() != 1) continue;
                var head = notes.get(col.owners().get(0));
                var pool = free.get(head.measureIndex());
                if (pool == null || !endpointEighth(head) || head.stemDirection() == 0
                        || head.measureIndex() < 0 || head.measureIndex() >= score.measures().size()) continue;
                var bar = score.measures().get(head.measureIndex());
                int extra = -1;
                for (int candidate : pool) {
                    var other = notes.get(candidate);
                    if (Math.abs(other.positionInMeasure() - head.positionInMeasure())
                            * (bar.right() - bar.left()) * width > 2) continue;
                    if (extra != -1) { extra = -1; break; }
                    extra = candidate;
                }
                if (extra == -1 || origins.get(extra).isPresent() || next >= ScoreBeamSource.MAX_NOTES
                        || !endpointShaft(planes, bar, head, notes.get(extra))) continue;
                var anchor = col.source().members().get(0);
                var added = new ScoreBeamSource.Anchor(anchor.pageIndex(), next++);
                origins.set(extra, java.util.Optional.of(added));
                var columns = new ArrayList<>(groups.get(i).columns());
                columns.set(edge, new ScoreBeamSource.Column(List.of(anchor, added)));
                groups.set(i, new ScoreBeamSource.Group(g.id(), columns, g.bridges(), g.hooks()));
                changed = true;
            }
        }
        return changed ? score.withBeamSource(new ScoreBeamSource(groups, source.detachedColumns(), origins)) : score;
    }

    private static boolean endpointEighth(ScoreNoteEvent n) {
        return n.staffCount() == 1 && plainAttack(n) && n.beamCount() == 1
                && n.unbeamedDurationBeats() == 0 && !n.tiedFromPrevious();
    }

    private static boolean endpointShaft(Planes p, MeasureRegion bar, ScoreNoteEvent near, ScoreNoteEvent far) {
        int dir = near.stemDirection();
        int steps = dir * (near.staffStep() - far.staffStep());
        if (steps < 4 || steps > 10 || far.stemDirection() == -dir) return false;
        float gap = 2 * dir * (far.pageY() - near.pageY()) * p.height / steps;
        if (!(gap >= 8 && gap <= 30)) return false;
        float x = (bar.left() + (bar.right() - bar.left()) * near.positionInMeasure()) * p.width;
        if (x < gap || x >= p.width - gap) return false;
        int start = Math.round(far.pageY() * p.height);
        int end = Math.round(near.pageY() * p.height - dir * 1.4f * gap);
        // In an enlarged scan the stem blur can fill both three-pixel flanks.
        int flank = Math.max(3, Math.round(.30f * gap));
        return shaftTo(p, Math.round(x + dir * .62f * gap), start, end, gap, false, flank)
                && !shaftTo(p, Math.round(x - dir * .62f * gap), start,
                        Math.round(start + dir * 1.6f * gap), gap, false, flank);
    }


    // On a dense page the optical pass may keep a pair and lose the third
    // stem, or decline the whole beat. Recheck only free eighth columns.
    // A compound signature suggests where to look but cannot supply a rail.
    static ScorePageInterpretation compoundRails(ScorePageInterpretation score, byte[] prepared, byte[] raw,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        var source = score.beamSource();
        var notes = score.notes();
        if (score.meterChanges().isEmpty() || score.meterChanges().stream().noneMatch(m -> m.denominator() == 8
                && m.numerator() >= 6 && m.numerator() % 3 == 0) || source.groups().isEmpty() || !source.detachedColumns().isEmpty()
                || source.noteOrigins().size() != notes.size() || notes.size() > 1024
                || staffs == null || staffs.isEmpty() || staffs.size() > 256
                || raw == null || prepared == null || raw == prepared || width < 1 || height < 1
                || prepared.length != (long) width * height || raw.length != prepared.length) return score;
        var rows = new java.util.TreeMap<Integer, List<Integer>>();
        var origins = new ArrayList<>(source.noteOrigins());
        int page = source.groups().get(0).columns().get(0).members().get(0).pageIndex();
        int next = 0;
        for (int i = 0; i < notes.size(); i++) {
            var a = origins.get(i).orElse(null);
            if (a != null) {
                if (a.pageIndex() != page) return score;
                next = Math.max(next, a.noteIndex() + 1);
            }
            var n = notes.get(i);
            if (n.staffCount() == 1 && n.beamCount() == 1 && plainAttack(n)
                    && n.unbeamedDurationBeats() == 0 && n.measureIndex() >= 0 && n.measureIndex() < score.measures().size())
                rows.computeIfAbsent(n.measureIndex(), k -> new ArrayList<>()).add(i);
        }
        var groups = new ArrayList<>(source.groups());
        var ids = new HashSet<String>();
        var pair = new HashMap<Integer, Integer>();
        var runs = source.resolve().groups();
        for (int i = 0; i < runs.size(); i++) {
            var run = runs.get(i);
            var g = run.source();
            ids.add(g.id());
            boolean simple = g.columns().size() == 2 && g.bridges().get(0) == 1 && g.hooks().isEmpty();
            for (var c : run.columns()) {
                if (!c.usable() || c.owners().size() != c.source().members().size()) return score;
                if (simple) for (int owner : c.owners()) pair.put(owner, i);
            }
        }
        var planes = new Planes(prepared, raw, width, height);
        boolean changed = false;
        for (var entry : rows.entrySet()) {
            int measure = entry.getKey();
            ScoreMeterChange meter = null;
            for (var m : score.meterChanges()) if (m.measureIndex() <= measure) meter = m;
            if (meter == null || meter.denominator() != 8 || meter.numerator() < 6 || meter.numerator() % 3 != 0) continue;
            var order = entry.getValue();
            if (order.size() < 3 || order.size() > 96) continue;
            order.sort(java.util.Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var first = notes.get(order.get(0));
            float gap = 0, best = Float.POSITIVE_INFINITY;
            for (var s : staffs) {
                float distance = Math.abs(first.pageY() * height + first.staffStep() * .5f * s.gap() - s.bottom());
                if (s.count() == 1 && s.gap() >= 8 && s.gap() <= 30 && distance < best && distance < 1.5f * s.gap()) {
                    best = distance;
                    gap = s.gap();
                }
            }
            if (gap == 0) continue;
            var bar = score.measures().get(measure);
            var columns = new ArrayList<List<Integer>>();
            float scale = (bar.right() - bar.left()) * width;
            for (int a = 0; a < order.size();) {
                int b = a + 1;
                float x = notes.get(order.get(a)).positionInMeasure();
                while (b < order.size() && (notes.get(order.get(b)).positionInMeasure() - x) * scale < .35f * gap) b++;
                columns.add(order.subList(a, b));
                a = b;
            }
            for (int j = 0; j + 2 < columns.size(); j++) {
                var beat = columns.subList(j, j + 3);
                int existing = -1, used = 0, dir = 0, fresh = 0;
                boolean conflict = false;
                for (var c : beat) for (int index : c) {
                    int side = notes.get(index).stemDirection();
                    if (dir != 0 && side == -dir || c.size() > 3) conflict = true;
                    if (side != 0) dir = side;
                    if (origins.get(index).isEmpty()) { fresh++; continue; }
                    int owner = pair.getOrDefault(index, -1);
                    if (owner < 0 || existing >= 0 && owner != existing) conflict = true;
                    existing = owner;
                    used++;
                }
                if (dir == 0 || fresh == 0 || next + fresh > ScoreBeamSource.MAX_NOTES) continue;
                if (conflict && fresh != beat.stream().mapToInt(List::size).sum()) continue;
                if (existing >= 0) {
                    var prior = runs.get(existing).columns();
                    int offset = beat.get(0).containsAll(prior.get(0).owners()) ? 0 : 1;
                    if (used != prior.get(0).owners().size() + prior.get(1).owners().size()
                            || !beat.get(offset).containsAll(prior.get(0).owners())
                            || !beat.get(offset + 1).containsAll(prior.get(1).owners())) continue;
                }
                List<List<List<Integer>>> lanes;
                if (conflict) {
                    lanes = opposedCompoundRails(notes, beat, planes, bar, gap);
                    if (lanes.isEmpty()) continue;
                } else {
                    if (!compoundRailInk(notes, beat, planes, bar, dir, gap)) continue;
                    lanes = List.of(beat);
                }
                for (var lane : lanes) {
                    String id = existing < 0 ? "compound-rail:" + page + ":" + lane.get(0).get(0) : groups.get(existing).id();
                    if (existing < 0 && !ids.add(id)) continue;
                    var complete = new ArrayList<ScoreBeamSource.Column>();
                    for (var c : lane) {
                        var members = new ArrayList<ScoreBeamSource.Anchor>();
                        for (int index : c) {
                            var a = origins.get(index).orElse(null);
                            if (a == null) {
                                a = new ScoreBeamSource.Anchor(page, next++);
                                origins.set(index, java.util.Optional.of(a));
                            }
                            members.add(a);
                        }
                        complete.add(new ScoreBeamSource.Column(members));
                    }
                    var g = new ScoreBeamSource.Group(id, complete, List.of(1, 1), List.of());
                    if (existing < 0) groups.add(g);
                    else groups.set(existing, g);
                    changed = true;
                }
                j += 2;
            }
        }
        return changed ? score.withBeamSource(new ScoreBeamSource(groups, source.detachedColumns(), origins)) : score;
    }

    // Independent voices may converge on one written head partway through
    // the beat. Keep that head with the continuous run. The shorter rail
    // is evidence of a second shaft, not a second performed attack.
    private static List<List<List<Integer>>> opposedCompoundRails(List<ScoreNoteEvent> notes,
            List<List<Integer>> beat, Planes p, MeasureRegion bar, float gap) {
        var upper = new ArrayList<List<Integer>>();
        var lower = new ArrayList<List<Integer>>();
        int shared = -1;
        for (var c : beat) {
            if (c.size() > 2) return List.of();
            var up = new ArrayList<Integer>();
            var down = new ArrayList<Integer>();
            for (int i : c) {
                var n = notes.get(i);
                if (n.stemDirection() == 0) {
                    if (c.size() != 1 || shared != -1) return List.of();
                    shared = upper.size();
                }
                if (n.stemDirection() >= 0) up.add(i);
                if (n.stemDirection() <= 0) down.add(i);
            }
            if (!up.isEmpty() && !down.isEmpty() && c.size() == 2) {
                var high = notes.get(up.get(0));
                var low = notes.get(down.get(0));
                if (high.staffStep() <= low.staffStep() || high.pageY() >= low.pageY()) return List.of();
            }
            upper.add(up);
            lower.add(down);
        }
        if (lower.stream().anyMatch(List::isEmpty)) return List.of();
        boolean inset = shared == 1 && upper.get(0).isEmpty() && upper.get(2).size() == 1;
        if (!inset && (shared != -1 || upper.stream().anyMatch(c -> c.size() != 1))) return List.of();
        var top = inset ? upper.subList(1, 3) : upper;
        if (!compoundRailInk(notes, top, p, bar, 1, gap)
                || !compoundRailInk(notes, lower, p, bar, -1, gap, upper)) return List.of();
        return inset ? List.of(lower) : List.of(lower, upper);
    }

    private static boolean compoundRailInk(List<ScoreNoteEvent> notes, List<List<Integer>> columns,
            Planes p, MeasureRegion bar, int dir, float gap) {
        return compoundRailInk(notes, columns, p, bar, dir, gap, null);
    }

    private static boolean compoundRailInk(List<ScoreNoteEvent> notes, List<List<Integer>> columns,
            Planes p, MeasureRegion bar, int dir, float gap, List<List<Integer>> upper) {
        Tip first = null, prior = null;
        int slot = 0;
        for (var c : columns) {
            float x = (bar.left() + (bar.right() - bar.left()) * notes.get(c.get(0)).positionInMeasure()) * p.width;
            float low = p.height, high = 0;
            for (int i : c) {
                float y = notes.get(i).pageY() * p.height;
                low = Math.min(low, y);
                high = Math.max(high, y);
            }
            var a = tip(p.prepared, p, x, low, high, dir, gap, true, false);
            var b = tip(p.raw, p, x, low, high, dir, gap, true, false);
            if (upper != null) {
                var other = upper.get(slot++);
                // A displaced second can put the lower stem on the far side of the detector center.
                if ((a == null || b == null) && other.size() == 1 && c.size() == 1
                        && notes.get(other.get(0)).staffStep() == notes.get(c.get(0)).staffStep() + 1) {
                    float center = x + 1.15f * gap;
                    a = tip(p.prepared, p, center, low, high, dir, gap, true, false);
                    b = tip(p.raw, p, center, low, high, dir, gap, true, false);
                }
            }
            if ((a == null || b == null) && c.size() > 1) {
                // Seconds can be snapped to the shared shaft instead of the head center.
                boolean second = false;
                for (int i : c) for (int k : c)
                    if (Math.abs(notes.get(i).staffStep() - notes.get(k).staffStep()) == 1) second = true;
                if (second) {
                    float center = x - dir * .55f * gap;
                    a = tip(p.prepared, p, center, low, high, dir, gap, true, false);
                    b = tip(p.raw, p, center, low, high, dir, gap, true, false);
                }
            }
            if ((a == null || b == null) && c.size() == 1) {
                a = tip(p.prepared, p, x, low, high, dir, gap, true, false, -1, 8 * gap);
                b = tip(p.raw, p, x, low, high, dir, gap, true, false, -1, 8 * gap);
            }
            if (a == null || b == null || Math.abs(a.x - b.x) > .2f * gap || Math.abs(a.y - b.y) > .2f * gap)
                return false;
            int far = Math.round(dir > 0 ? high : low);
            if ((c.size() > 1 || Math.abs(a.y - far) > 6 * gap)
                    && !shaftTo(p, a.x, far, a.y, gap, false, Math.max(3, Math.round(.30f * gap)))) return false;
            if (prior != null && (!stripe(p.prepared, p, prior, a, gap) || !stripe(p.raw, p, prior, a, gap)))
                return false;
            if (first == null) first = a;
            prior = a;
        }
        float slope = (prior.y - first.y) / (float) (prior.x - first.x);
        return railBreak(p, first.x, first.y, slope, -1, gap) && railBreak(p, prior.x, prior.y, slope, 1, gap);
    }

    // Keep every anchor, column and detached owner. Only a proved second rail
    // between fully resolved stems may change the bridge mask.
    static ScorePageInterpretation secondary(ScorePageInterpretation score, byte[] prepared, byte[] raw,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        var evidence = new Planes(prepared, raw, width, height);
        score = UnclaimedBeamRuns.capture(score, prepared, raw, width, height);
        score = endpointDyads(score, prepared, raw, width, height);
        score = compoundRails(score, prepared, raw, width, height, staffs);
        score = ScoreOpposedStem.capture(score, prepared, raw, width, height);
        score = unflaggedStacks(score, evidence);
        score = splitAttack(score, evidence, staffs);
        score = EnsembleBeamThickness.completeSingleRun(score,prepared,raw,width,height,staffs);
        score = SystemEntrance.normalize(score, prepared, raw, width, height, staffs);
        if (staffs == null || staffs.size() > 256 || staffs.size() != 2 && prepared == raw
                || score.notes().size() > 1024 || score.rests().size() > 1024
                || prepared == null || raw == null || width < 1 || height < 1
                || prepared.length != (long) width * height || raw.length != prepared.length) return score;
        // A later rhythm repair may expose a literal rest between two stems.
        // Recheck just that interruption before considering secondary rails.
        boolean interrupted = alignedEnsemble(staffs) && !score.rests().isEmpty()
                && score.notes().stream().anyMatch(n -> n.beamCount() == 1 && n.followingRestBeats() == .25f);
        // Opposing stems must be traced only after all note values have settled.
        boolean opposed = staffs.size() >= 2 && prepared != raw
                && score.notes().stream().anyMatch(n -> n.staffCount() == 2 && n.beamCount() > 0);
        boolean ensemble = staffs.size() > 2 && score.notes().stream()
                .anyMatch(n -> n.staffCount() > 2 && (n.beamCount() == 2 || n.beamCount() == 1));
        if ((interrupted || opposed || ensemble) && !score.beamSource().noteOrigins().isEmpty())
            score = complete(score, new Planes(prepared, raw, width, height), staffs, true);
        if (opposed) score = PairedPrintedTriplets.numberedDyads(score, prepared, raw, width, height);
        if (staffs.size() != 2 && !alignedEnsemble(staffs)) return score;
        var source = score.beamSource();
        if (source.noteOrigins().size() != score.notes().size() || source.groups().isEmpty()
                || source.groups().size() > 512 || source.groups().stream().noneMatch(g -> g.bridges().contains(1))
                || score.notes().stream().noneMatch(n -> n.beamCount() == 2)) return score;
        var planes = new Planes(prepared, raw, width, height);
        var resolved = source.resolve().groups();
        ArrayList<ScoreBeamSource.Group> changed = null;
        for (int it = 0; it < source.groups().size(); it++) {
            var group = source.groups().get(it);
            if (!group.hooks().isEmpty() || group.tupletMark() != null || !group.bridges().contains(1)) continue;
            var cols = resolved.get(it).columns();
            if (cols.stream().anyMatch(c -> !c.usable() || c.owners().size() != c.source().members().size()))
                continue;
            ArrayList<Integer> masks = null;
            for (int k = 0; k < group.bridges().size(); k++) {
                if (group.bridges().get(k) != 1) continue;
                var first = cols.get(k).owners();
                var last = cols.get(k + 1).owners();
                if (prepared == raw && (first.size() < 2 || last.size() < 2)) continue;
                var a = score.notes().get(first.get(0));
                var b = score.notes().get(last.get(0));
                if (a.measureIndex() != b.measureIndex() || a.staffIndex() != b.staffIndex()
                        || a.staffCount() != staffs.size() || b.staffCount() != staffs.size()
                        || a.staffIndex() < 0 || a.staffIndex() >= staffs.size()
                        || a.measureIndex() < 0 || a.measureIndex() >= score.measures().size()
                        || a.beamCount() != 2 || b.beamCount() != 2 || a.augmentationDots() != 0
                        || b.augmentationDots() != 0 || a.tupletDivisor() != b.tupletDivisor()
                        || a.tupletDivisor() != 1 && a.tupletDivisor() != 3) continue;
                var line = staffs.get(a.staffIndex());
                if (line.count() != staffs.size() || line.index() != a.staffIndex() || !(line.gap() >= 8 && line.gap() <= 30)) continue;
                var bar = score.measures().get(a.measureIndex());
                float gap = line.gap();
                var left = beamStem(score.notes(), source, planes, Set.of(), first, 0, first.size(), gap, bar, true, true);
                var right = beamStem(score.notes(), source, planes, Set.of(), last, 0, last.size(), gap, bar, true, true);
                // A worn shaft can end at the inner rail. Require a second
                // optical proof of the full pair in each image before promotion.
                if (left == null || right == null || !linked(score, planes, left, right, true)) {
                    if (prepared == raw) continue;
                    left = beamStem(score, planes, Set.of(), first, 0, first.size(), gap, bar, true);
                    right = beamStem(score, planes, Set.of(), last, 0, last.size(), gap, bar, true);
                    if (left == null || right == null || !linked(score, planes, left, right, true)) continue;
                }
                if (masks == null) masks = new ArrayList<>(group.bridges());
                masks.set(k, 3);
            }
            if (masks != null) {
                if (changed == null) changed = new ArrayList<>(source.groups());
                changed.set(it, new ScoreBeamSource.Group(group.id(), group.columns(), masks, group.hooks()));
            }
        }
        return changed == null ? score : score.withBeamSource(
                new ScoreBeamSource(changed, source.detachedColumns(), source.noteOrigins()));
    }

    private static ScoreBeamSource.Group completeSecondaryRail(
            ScorePageInterpretation score, Planes planes, List<PlayingTechniqueDetector.Staff> staffs,
            ScoreBeamSource.Group group, int first) {
        if (!group.bridges().contains(3) || !group.bridges().contains(1)) return group;
        var bridges = new ArrayList<>(group.bridges());
        for (int i = 0; i < bridges.size(); i++) {
            if (bridges.get(i) == 1 && edge(score, planes, staffs, first + i, first + i + 1, 3))
                bridges.set(i, 3);
        }
        return bridges.equals(group.bridges()) ? group
                : new ScoreBeamSource.Group(group.id(), group.columns(), bridges, List.of());
    }

    /** Two sixteenths can begin the same triplet as two following eighths. */
    private static ScoreBeamSource.Group mixedTripletTail(
            ScorePageInterpretation score, Planes planes, List<PlayingTechniqueDetector.Staff> staffs,
            ScoreBeamSource source, Set<ScoreBeamSource.Anchor> occupied, ScoreBeamSource.Group group,
            int first, int last) {
        var notes = score.notes();
        if (last != first + 1 || last + 2 >= notes.size() || !group.bridges().equals(List.of(3))
                || !eighthTriplet(notes.get(last + 1)) || !eighthTriplet(notes.get(last + 2))
                || !ClosedMonophonicSixteenths.regularBeamHead(notes.get(first), 2)
                || notes.get(first).tupletDivisor() != 3 || notes.get(first).tupletNormalNotes() != 2) return null;
        var third = column(source, occupied, last + 1);
        var fourth = column(source, occupied, last + 2);
        var start = group.columns().get(0);
        if (third == null || fourth == null || !samePage(start, third) || !samePage(start, fourth)
                || !edge(score, planes, staffs, last, last + 1, 1, 2)
                || !edge(score, planes, staffs, last + 1, last + 2, 1)) return null;
        occupied.addAll(third.members());
        occupied.addAll(fourth.members());
        var columns = new ArrayList<>(group.columns());
        columns.add(third);
        columns.add(fourth);
        return new ScoreBeamSource.Group(group.id(), columns, List.of(3, 1, 1), List.of());
    }

    private static ScoreBeamSource.Column column(ScoreBeamSource source, Set<ScoreBeamSource.Anchor> occupied,
            int owner) {
        if (owner < 0 || owner >= source.noteOrigins().size()) return null;
        return source.noteOrigins().get(owner).filter(a -> !occupied.contains(a))
                .map(a -> new ScoreBeamSource.Column(List.of(a))).orElse(null);
    }

    private static boolean samePage(ScoreBeamSource.Column a, ScoreBeamSource.Column b) {
        return a.members().get(0).pageIndex() == b.members().get(0).pageIndex();
    }

    private static void add(List<ScoreBeamSource.Group> groups, Set<ScoreBeamSource.Anchor> occupied,
            List<ScoreBeamSource.Column> columns, List<Integer> bridges) {
        var first = columns.get(0).members().get(0);
        groups.add(new ScoreBeamSource.Group("beam-completion:" + first.pageIndex() + ":" + first.noteIndex(),
                columns, bridges, List.of()));
        for (var column : columns) occupied.addAll(column.members());
    }

    private static boolean eighthTriplet(ScoreNoteEvent note) {
        return ClosedMonophonicSixteenths.regularBeamHead(note, 1)
                && note.tupletDivisor() == 3 && note.tupletNormalNotes() == 2;
    }

    private static boolean edge(ScorePageInterpretation score, Planes planes,
            List<PlayingTechniqueDetector.Staff> staffs, int first, int second, int mask) {
        return edge(score, planes, staffs, first, second, mask, Integer.bitCount(mask));
    }

    private static boolean edge(ScorePageInterpretation score, Planes planes,
            List<PlayingTechniqueDetector.Staff> staffs, int first, int second, int mask, int firstLevels) {
        var a = score.notes().get(first);
        var b = score.notes().get(second);
        int levels = Integer.bitCount(mask);
        if (!sameStaffBar(a, b) || !ClosedMonophonicSixteenths.regularBeamHead(a, firstLevels)
                || !ClosedMonophonicSixteenths.regularBeamHead(b, levels)
                || a.stemDirection() != b.stemDirection() || a.tupletDivisor() != b.tupletDivisor()
                || a.tupletNormalNotes() != b.tupletNormalNotes() || a.augmentationDots() != 0
                || b.augmentationDots() != 0
                || score.rests().stream().anyMatch(r -> r.measureIndex() == a.measureIndex()
                        && r.staffIndex() == a.staffIndex() && r.positionInMeasure() > a.positionInMeasure()
                        && r.positionInMeasure() < b.positionInMeasure())) return false;
        var left = head(score, planes, staffs, a);
        var right = head(score, planes, staffs, b);
        if (left == null || right == null || left.staff() != right.staff()) return false;
        float gap = left.staff().gap();
        float span = right.x() - left.x();
        if (span < gap * 1.25f || span > gap * 3.8f) return false;
        var pl = shaft(planes.prepared(), planes, left, null);
        var pr = shaft(planes.prepared(), planes, right, null);
        if (!rails(planes.prepared(), planes, left.staff(), pl, pr, levels)) return false;
        var rl = shaft(planes.raw(), planes, left, levels == 2 ? pl : null);
        var rr = shaft(planes.raw(), planes, right, levels == 2 ? pr : null);
        return rails(planes.raw(), planes, left.staff(), rl, rr, levels);
    }

    private static PrintedBeamShafts.Shaft shaft(byte[] ink, Planes planes, Head head,
            PrintedBeamShafts.Shaft positioned) {
        var candidates = PrintedBeamShafts.at(ink, planes.width(), planes.height(), head.x(), head.y(),
                head.staff().gap(), new PrintedBeamShafts.Budget(26_000));
        if (candidates.size() == 1 && candidates.get(0).direction() == -head.note().stemDirection())
            return candidates.get(0);
        if (!candidates.isEmpty() || positioned == null) return null;
        int top = Math.min(positioned.startY(), positioned.endY());
        int bottom = Math.max(positioned.startY(), positioned.endY());
        for (int x = positioned.left(); x <= positioned.right(); x++) {
            int run = 0;
            for (int y = top; y <= bottom; y++) {
                run = (ink[y * planes.width() + x] & 255) < 170 ? run + 1 : 0;
                if (run >= (bottom - top + 1) * .86f) return positioned;
            }
        }
        return null;
    }

    private static boolean rails(byte[] ink, Planes planes, PlayingTechniqueDetector.Staff staff,
            PrintedBeamShafts.Shaft a, PrintedBeamShafts.Shaft b, int levels) {
        if (a == null || b == null || a.right() >= b.left() || a.direction() != b.direction()) return false;
        float gap = staff.gap();
        if (levels == 1) return WrappedEighthTriplets.matchesBeamRails(
                ink, planes.width(), planes.height(), a, b, gap, 1);
        var track = StaffPitchTrack.linear(planes.width(), staff.bottom(), gap, 0);
        return WrappedEighthTriplets.matchesExactlyTwoBeamRails(
                ink, planes.width(), planes.height(), a, b, gap, track);
    }

    private static boolean gracePair(ScorePageInterpretation score, Planes planes,
            List<PlayingTechniqueDetector.Staff> staffs, int first) {
        var notes = score.notes();
        var a = notes.get(first);
        var b = notes.get(first + 1);
        if (!sameStaffBar(a, b) || (a.articulations() & NoteOrnament.GRACE_SLASH) == 0
                || !grace(b) || a.beamCount() != 1 || b.beamCount() != 1
                || a.stemDirection() > 0 || b.stemDirection() > 0
                || first > 0 && sameStaffBar(notes.get(first - 1), a) && grace(notes.get(first - 1))
                || first + 2 >= notes.size() || !sameStaffBar(b, notes.get(first + 2))
                || grace(notes.get(first + 2))) return false;
        var left = head(score, planes, staffs, a);
        var right = head(score, planes, staffs, b);
        return left != null && right != null && left.staff() == right.staff()
                && SingleGracePairBeamInk.provesConnection(planes.raw(), planes.prepared(), planes.width(), planes.height(),
                        left.x(), left.y(), right.x(), right.y(), left.staff().gap());
    }

    private static boolean grace(ScoreNoteEvent note) {
        return (note.articulations() & NoteOrnament.GRACE) != 0;
    }

    private static boolean sameStaffBar(ScoreNoteEvent a, ScoreNoteEvent b) {
        return a.measureIndex() == b.measureIndex() && a.staffIndex() == b.staffIndex()
                && a.staffCount() == 1 && b.staffCount() == 1;
    }

    private static Head head(ScorePageInterpretation score, Planes planes,
            List<PlayingTechniqueDetector.Staff> staffs, ScoreNoteEvent note) {
        var bar = score.measures().get(note.measureIndex());
        float x = (bar.left() + (bar.right() - bar.left()) * note.positionInMeasure()) * planes.width();
        float y = note.pageY() * planes.height();
        PlayingTechniqueDetector.Staff selected = null;
        float error = Float.POSITIVE_INFINITY;
        for (var staff : staffs) {
            if (staff.count() != 1 || staff.gap() < 8 || staff.gap() > 30) continue;
            float e = Math.abs(y - (staff.bottom() - note.staffStep() * staff.gap() * .5f));
            if (e < error) {
                selected = staff;
                error = e;
            }
        }
        return selected == null || error > selected.gap() * .8f ? null : new Head(note, x, y, selected);
    }

    // Interleaved hands break adjacency in the page list. Follow physical
    // columns within a staff, leaving existing beam and detached owners alone.
    private record Stem(Head head, ScoreBeamSource.Column column,
            PrintedBeamShafts.Shaft prepared, PrintedBeamShafts.Shaft raw) {}

    private static void pairedRails(ScorePageInterpretation score, Planes planes,
            List<PlayingTechniqueDetector.Staff> staffs, Set<ScoreBeamSource.Anchor> occupied,
            List<ScoreBeamSource.Group> groups) {
        if (staffs == null || staffs.size() != 2 || staffs.get(0).index() == staffs.get(1).index()
                || score.beamSource().noteOrigins().size() != score.notes().size()) return;
        for (var staff : staffs)
            if (staff.count() != 2 || staff.gap() < 8 || staff.gap() > 30) return;
        for (var staff : staffs) {
            var order = new ArrayList<Integer>();
            for (int i = 0; i < score.notes().size(); i++) {
                var n = score.notes().get(i);
                if (n.staffCount() != 2 || n.measureIndex() < 0 || n.measureIndex() >= score.measures().size())
                    return;
                if (n.staffIndex() == staff.index()) order.add(i);
            }
            order.sort(java.util.Comparator.<Integer>comparingInt(i -> score.notes().get(i).measureIndex())
                    .thenComparingDouble(i -> score.notes().get(i).positionInMeasure()));
            var run = new ArrayList<ScoreBeamSource.Column>();
            Stem previous = null;
            for (int j = 0; j <= order.size(); j++) {
                Stem current = j == order.size() ? null : pairedStem(score, planes, staff, occupied, order, j);
                if (previous != null && current != null && connected(score, planes, previous, current)) {
                    if (run.isEmpty()) run.add(previous.column);
                    run.add(current.column);
                } else if (!run.isEmpty()) {
                    int mask = (1 << previous.head.note.beamCount()) - 1;
                    add(groups, occupied, List.copyOf(run), Collections.nCopies(run.size() - 1, mask));
                    run.clear();
                }
                previous = current;
            }
        }
    }

    private static Stem pairedStem(ScorePageInterpretation score, Planes planes,
            PlayingTechniqueDetector.Staff staff, Set<ScoreBeamSource.Anchor> occupied,
            List<Integer> order, int j) {
        int i = order.get(j);
        var n = score.notes().get(i);
        int levels = n.beamCount();
        if (levels < 1 || levels > 2 || n.stemDirection() == 0 || n.crossStaffBeam()
                || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                || grace(n) || NoteOrnament.tremoloBeams(n.articulations()) != 0) return null;
        var owner = column(score.beamSource(), occupied, i);
        if (owner == null) return null;
        var bar = score.measures().get(n.measureIndex());
        float width = (bar.right() - bar.left()) * planes.width;
        // A multi-head stem requires joint ownership. Do not capture a subset.
        boolean candidate = false;
        for (int k = j - 1; k <= j + 1; k += 2) {
            if (k < 0 || k >= order.size()) continue;
            var other = score.notes().get(order.get(k));
            if (other.measureIndex() != n.measureIndex()) continue;
            if (Math.abs(n.positionInMeasure() - other.positionInMeasure()) * width < staff.gap()) return null;
            if (other.stemDirection() == n.stemDirection() && other.beamCount() == levels) candidate = true;
        }
        if (!candidate) return null;
        float x = bar.left() * planes.width + width * n.positionInMeasure();
        float y = n.pageY() * planes.height;
        if (Math.abs(staff.bottom() - n.staffStep() * staff.gap() * .5f - y) > .8f * staff.gap()) return null;
        var head = new Head(n, x, y, staff);
        var prepared = shaft(planes.prepared, planes, head, null);
        if (prepared == null) return null;
        var raw = shaft(planes.raw, planes, head, null);
        return raw == null ? null : new Stem(head, owner, prepared, raw);
    }

    private static boolean connected(ScorePageInterpretation score, Planes planes, Stem left, Stem right) {
        var a = left.head.note;
        var b = right.head.note;
        var staff = left.head.staff;
        float span = (right.head.x - left.head.x) / staff.gap();
        if (span < 1.25f || span > 5 || a.measureIndex() != b.measureIndex()
                || a.stemDirection() != b.stemDirection() || a.beamCount() != b.beamCount()
                || a.tupletDivisor() != b.tupletDivisor() || a.tupletNormalNotes() != b.tupletNormalNotes()
                || a.followingRestBeats() > 0 || b.leadingRestBeats() > 0
                || !samePage(left.column, right.column)) return false;
        for (var r : score.rests())
            if (r.measureIndex() == a.measureIndex() && r.staffIndex() == a.staffIndex()
                    && r.positionInMeasure() > a.positionInMeasure() && r.positionInMeasure() < b.positionInMeasure())
                return false;
        return rails(planes.prepared, planes, staff, left.prepared, right.prepared, a.beamCount())
                && rails(planes.raw, planes, staff, left.raw, right.raw, a.beamCount());
    }

    // A shared stem belongs to every head in the column. Test the whole shaft
    // and the ink joining its tip, including beams between opposing stems.
    private record Tip(int x, int y) {}
    private record BeamStem(ScoreNoteEvent note, ScoreBeamSource.Column column, float gap,
                         Tip prepared, Tip raw) {}

    // The upstem and the dyad on its left have independent clocks. Require
    // a complete lower voice and either a continuous upper rail or a bare tip.
    private static void independentUpperVoice(ScorePageInterpretation score, Planes p, ClosedRuns runs,
            List<Integer> row, float width, float gap, MeasureRegion bar, HashMap<Integer, ScoreNoteEvent> edits) {
        if (row.size() < 5 || row.size() > 24 || gap < 9 || gap > 26 || bar.cadenceQuarterBeats() != 0) return;
        var notes = score.notes();
        int m = notes.get(row.get(0)).measureIndex();
        ScoreMeterChange signature = null;
        for (var meter : score.meterChanges()) if (meter.measureIndex() <= m) signature = meter;
        if (signature == null || signature.numerator() != 2 || signature.denominator() != 4
                || m == 0 && score.openingPickup()) return;
        var upper = new ArrayList<Integer>();
        var lower = new ArrayList<Integer>();
        for (int i : row) {
            var n = notes.get(i);
            if (n.stemDirection() == 0 || n.staffCount() != notes.get(row.get(0)).staffCount()) return;
            (n.stemDirection() == 1 ? upper : lower).add(i);
        }
        if (lower.size() != 4 || upper.isEmpty()) return;
        var a = notes.get(lower.get(0));
        var b = notes.get(lower.get(2));
        for (int j = 0; j < 4; j++) {
            var low = notes.get(lower.get(j));
            if (!plainAttack(low) || low.leadingRestBeats() != 0
                    || Math.abs(low.positionInMeasure() - (j < 2 ? a : b).positionInMeasure()) * width > .32f * gap
                    || low.beamCount() != a.beamCount() || low.unbeamedDurationBeats() != a.unbeamedDurationBeats())
                return;
        }
        if (a.staffStep() == notes.get(lower.get(1)).staffStep() || b.staffStep() == notes.get(lower.get(3)).staffStep()
                || (b.positionInMeasure() - a.positionInMeasure()) * width < 1.5f * gap
                || !opposedRunShaft(p, gap, bar, a) || !opposedRunShaft(p, gap, bar, b)) return;
        if (a.beamCount() == 0 && a.unbeamedDurationBeats() == 1 && upper.size() == 4) {
            var columns = new ArrayList<ScoreBeamSource.Column>();
            for (int j = 0; j < 4; j++) {
                int id = upper.get(j);
                var n = notes.get(id);
                if (!plainAttack(n) || n.leadingRestBeats() != 0) return;
                if (n.beamCount() != 1 && !(j == 2 && n.beamCount() == 0 && n.unbeamedDurationBeats() == 1
                        && !score.clockContextSource().ownsNote(id))) return;
                if ((j & 1) == 0 && !abovePair(n, notes, lower, j, width, gap)) return;
                var col = column(score.beamSource(), runs.unavailable, id);
                if (col == null || j > 0 && !samePage(columns.get(0), col)) return;
                columns.add(col);
            }
            if (!inkRun(score, upper, bar, p, gap, 1, false, true)) return;
            int before = runs.groups.size();
            runs.accept(columns);
            int id = upper.get(2);
            if (runs.groups.size() > before && notes.get(id).beamCount() == 0)
                edits.put(id, notes.get(id).withBeamAndStem(1, 1, 0));
        } else if (a.beamCount() == 1 && a.tiedFromPrevious() && notes.get(lower.get(1)).tiedFromPrevious()) {
            int id = upper.get(upper.size() - 1);
            var n = notes.get(id);
            if (upper.size() > 1 && (n.positionInMeasure() - notes.get(upper.get(upper.size() - 2)).positionInMeasure())
                    * width < 1.5f * gap) return;
            if (!plainAttack(n) || n.leadingRestBeats() != 0 || n.positionInMeasure() < .45f
                    || !n.tiedFromPrevious() || n.beamCount() != 1 || !abovePair(n, notes, lower, 0, width, gap)
                    || b.positionInMeasure() < .72f || b.positionInMeasure() - a.positionInMeasure() < .12f
                    || column(score.beamSource(), runs.occupied, id) == null || score.clockContextSource().ownsNote(id))
                return;
            int x = Math.round(bar.left() * p.width + n.positionInMeasure() * width);
            int y = Math.round(n.pageY() * p.height);
            float floor = y + n.staffStep() * gap * .5f;
            int tip = heldTip(p.prepared, p, x, y, floor, gap);
            if (tip >= 0 && Math.abs(tip - heldTip(p.raw, p, x, y, floor, gap)) < .16f * gap)
                edits.put(id, n.withBeamAndStem(0, 1, 1));
        }
    }

    private static boolean abovePair(ScoreNoteEvent n, List<ScoreNoteEvent> notes, List<Integer> lower,
            int start, float width, float gap) {
        for (int j = start; j <= start + 1; j++) {
            var low = notes.get(lower.get(j));
            if (n.staffStep() <= low.staffStep() || n.pageY() >= low.pageY()
                    || Math.abs(n.positionInMeasure() - low.positionInMeasure()) * width > .32f * gap) return false;
        }
        return true;
    }

    private static int heldTip(byte[] ink, Planes p, int x, int y, float floor, float gap) {
        var rules = PrintedDirectionStaff.printedRules(ink, p.width, p.height, x, floor, gap);
        if (rules == null || Math.abs(rules[0] - floor) > .26f * gap) return -1;
        return isolatedTip(ink, p.width, p.height, x, y, rules[0], rules[1], true);
    }


    private static ScorePageInterpretation chordRails(ScorePageInterpretation score, Planes planes,
            List<PlayingTechniqueDetector.Staff> staffs, Set<ScoreBeamSource.Anchor> occupied,
            List<ScoreBeamSource.Group> groups, Set<ScoreBeamSource.Anchor> blocked, boolean late) {
        if (staffs == null || staffs.isEmpty() || score.notes().size() > 4096
                || score.rests().size() > 4096 || staffs.size() > 256) return score;
        var edits = new HashMap<Integer, ScoreNoteEvent>();
        // Only free columns and the two open ends of ordinary groups can
        // participate. Repeated origins cannot identify a physical stem.
        for (var column : score.beamSource().detachedColumns()) blocked.addAll(column.members());
        var runs = late ? new ClosedRuns(groups, occupied, blocked) : null;
        for (var group : groups) {
            var columns = group.columns();
            int skip = group.tupletMark() == null && group.hooks().isEmpty() ? 1 : 0;
            for (int i = skip; i < columns.size() - skip; i++) blocked.addAll(columns.get(i).members());
        }
        var links = new ArrayList<RailLink>();
        var notes = score.notes();
        boolean aligned = planes.raw != planes.prepared && alignedEnsemble(staffs);
        var order = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (!late && n.staffCount() > 2 && (!aligned || staffs.size() != n.staffCount()))
                continue;
            if (n.measureIndex() >= 0 && n.measureIndex() < score.measures().size())
                order.add(i);
        }
        order.sort(java.util.Comparator.<Integer>comparingInt(i -> notes.get(i).measureIndex())
                .thenComparingInt(i -> notes.get(i).staffIndex())
                .thenComparingDouble(i -> notes.get(i).positionInMeasure()));
        for (int begin = 0, end; begin < order.size(); begin = end) {
            var first = notes.get(order.get(begin));
            end = begin + 1;
            while (end < order.size()) {
                var n = notes.get(order.get(end));
                if (n.measureIndex() != first.measureIndex() || n.staffIndex() != first.staffIndex()) break;
                end++;
            }
            if (end - begin < 2) continue;
            boolean subdivision = late && first.staffCount() >= 2 && planes.prepared != planes.raw
                    && order.subList(begin, end).stream().anyMatch(i -> {
                        int beams = notes.get(i).beamCount();
                        return beams == 1 || beams == 2;
                    });
            boolean interrupted = late && aligned && first.staffCount() == staffs.size()
                    && order.subList(begin, end).stream().anyMatch(i -> notes.get(i).followingRestBeats() == .25f);
            if (late && staffs.size() > 2 && first.staffCount() != 2 && !subdivision && !interrupted) continue;
            // A failed whole-lane rhythm repair must not leave partial beam claims.
            if (first.staffCount() == 2 && first.staffIndex() == 0 && end - begin == 12
                    && requiresWholeLaneProof(notes, order.subList(begin, end))) continue;
            var bar = score.measures().get(first.measureIndex());
            float width = (bar.right() - bar.left()) * planes.width();
            float gap = 0, nearest = Float.POSITIVE_INFINITY;
            int lane = -1, staffPosition = -1;
            for (int row = 0; row < staffs.size(); row++) {
                var staff = staffs.get(row);
                float y = first.pageY() * planes.height();
                if (subdivision && first.staffCount() > 2) {
                    // At a skewed system edge the first head may be nearer an
                    // adjacent staff. Register the midpoint at the middle rule.
                    var mid = notes.get(order.get((begin + end) / 2));
                    y = mid.pageY() * planes.height() + (mid.staffStep() - 4) * staff.gap() * .5f;
                }
                if (staff.count() == first.staffCount() && staff.gap() >= 8 && staff.gap() <= 30
                        && Math.abs((staff.top() + staff.bottom()) * .5f - y) < nearest) {
                    nearest = Math.abs((staff.top() + staff.bottom()) * .5f - y);
                    gap = staff.gap();
                    lane = staff.index();
                    staffPosition = row - lane;
                }
            }
            if (first.staffCount() > 2 && first.staffIndex() != lane) continue;
            if (gap == 0 || nearest > 10 * gap || width < 2 * gap) continue;
            var run = new ArrayList<ScoreBeamSource.Column>();
            // Avoid assigning a partial beam when a possible triplet still
            // lacks its numeral or independent confirmation from the other staff.
            int reserved = end;
            if (first.staffCount() == 2 && end - begin >= 6) {
                var tail = WrittenThreeBeatSpans.pendingChordTriplet(notes, order.subList(begin, end));
                for (var chord : tail) reserved -= chord.size();
            }
            if (subdivision && staffPosition >= 0 && staffPosition + first.staffCount() <= staffs.size()
                    && (first.staffCount() == 2 ? registeredPair(staffs, staffPosition)
                    : alignedEnsemble(staffs.subList(staffPosition, staffPosition + first.staffCount())))) {
                if (first.staffCount() >= 3 && lane == first.staffIndex())
                    independentUpperVoice(score, planes, runs, order.subList(begin, end), width, gap, bar, edits);
                if (lane == first.staffIndex())
                    sustainedRuns(score, planes, runs, order, begin, end, width, gap, bar);
                if (first.staffCount() > 2) {
                    subdivisionRails(score, planes, occupied, groups, order, begin, end, width, gap, bar);
                    closedPairs(score, planes, runs, order, begin, end, width, gap, bar);
                    if (!interrupted) continue;
                }
            }
            if (late && (staffs.size() == 2 || first.staffCount() == 2)) {
                if (first.staffCount() == 2 && lane == first.staffIndex()
                        && (staffs.size() == 2 || registeredPair(staffs, staffPosition)))
                    opposedRails(score, planes, blocked, order, begin, reserved, width, gap, bar, links);
                continue;
            }
            BeamStem previous = null, priorTip = null, firstStem = null;
            int priorColumn = -1;
            for (int j = begin; j <= end;) {
                int next = j + 1;
                while (next < end && (notes.get(order.get(next)).positionInMeasure()
                        - notes.get(order.get(j)).positionInMeasure()) * width < gap * .65f) next++;
                if (late) {
                    boolean candidate = j < end && next == j + 1
                            && (priorTip != null || notes.get(order.get(j)).followingRestBeats() == .25f);
                    var tip = candidate ? beamStem(score, planes, blocked, order, j, next, gap, bar, true) : null;
                    if (priorTip != null && tip != null && interruptedEighth(score, planes, priorTip, tip))
                        links.add(new RailLink(priorTip.column, tip.column, 1));
                    priorTip = tip != null && tip.note.followingRestBeats() == .25f ? tip : null;
                    j = next;
                    continue;
                }
                // Trace the whole physical run even when some columns were claimed earlier.
                BeamStem tip = planes.prepared == planes.raw || j >= reserved
                        || notes.get(order.get(j)).tupletDivisor() != 1
                        && !(aligned && next == j + 1 && completeTuplet(notes, order, begin, end, j)) ? null
                        : beamStem(score, planes, blocked, order, j, next, gap, bar, true);
                BeamStem current = j == end || planes.raw == planes.prepared && j >= reserved ? null
                        : beamStem(score, planes, occupied, order, j, next, gap, bar, false);
                if (priorTip != null && tip != null && (linked(score, planes, priorTip, tip, true)
                        || aligned && interruptedEighth(score, planes, priorTip, tip))) {
                    int levels = Math.min(priorTip.note.beamCount(), tip.note.beamCount());
                    links.add(new RailLink(priorTip.column, tip.column, (1 << levels) - 1));
                } else if (planes.prepared != planes.raw && priorColumn >= 0 && j < reserved && next == j + 1) {
                    // A long shaft may support only an unbroken, equal-depth pair.
                    // A mixed figure must retain the ordinary hooks and fragments.
                    var a = notes.get(order.get(priorColumn));
                    var b = notes.get(order.get(j));
                    int flags = a.beamCount();
                    if ((flags == 1 || flags == 2) && flags == b.beamCount() && (a.staffCount() == 2 || aligned)
                            && a.tupletDivisor() == 1 && b.tupletDivisor() == 1 && a.stemDirection() == b.stemDirection()
                            && a.augmentationDots() == 0 && b.augmentationDots() == 0
                            && (flags == 1 || (b.positionInMeasure() - a.positionInMeasure()) * width <= 4.5f * gap)) {
                        var left = beamStem(notes, score.beamSource(), planes, blocked, order, priorColumn, priorColumn + 1,
                                gap, bar, true, true);
                        var right = beamStem(notes, score.beamSource(), planes, blocked, order, j, next,
                                gap, bar, true, true);
                        if (left == null && priorColumn + 1 == j) left = priorTip;
                        if (right == null) right = tip;
                        if (left != null && right != null && linked(score, planes, left, right, true))
                            links.add(new RailLink(left.column, right.column, (1 << flags) - 1));
                    }
                }
                // One independent, opposite stem can lie between the two
                // ends of a double beam. Keep its attack and ownership intact.
                boolean opposite = priorColumn >= 0 && priorColumn + 1 == j && next == j + 1 && j < reserved
                        && notes.get(order.get(priorColumn)).beamCount() == 2
                        && notes.get(order.get(j)).beamCount() == 0
                        && notes.get(order.get(j)).stemDirection() == -notes.get(order.get(priorColumn)).stemDirection();
                if (!opposite) priorColumn = next == j + 1 ? j : -1;
                priorTip = tip;
                if (current != null && previous != null && linked(score, planes, previous, current)) {
                    if (run.isEmpty()) {
                        firstStem = previous;
                        run.add(previous.column);
                    }
                    run.add(current.column);
                } else if (!run.isEmpty()) {
                    // Never assign the surviving tail of a mixed or broken tuplet.
                    int actual = previous.note.tupletDivisor();
                    boolean closed = planes.raw != planes.prepared
                            || endsHere(planes, firstStem, -1) && endsHere(planes, previous, 1);
                    if (closed && (actual == 1 || run.size() == actual)) {
                        int mask = (1 << previous.note.beamCount()) - 1;
                        add(groups, occupied, List.copyOf(run), Collections.nCopies(run.size() - 1, mask));
                    }
                    run.clear();
                }
                previous = current;
                j = next;
            }
        }
        if (runs != null && !runs.removed.isEmpty()) groups.removeIf(runs.removed::contains);
        if (!links.isEmpty()) joinFragments(groups, occupied, links);
        if (edits.isEmpty()) return score;
        var revised = new ArrayList<>(notes);
        edits.forEach(revised::set);
        return score.withRestTiming(revised, score.rests());
    }

    // Replace only plain fragments contained in the proved run. The old
    // column may omit a chord tone, but may never claim a different head.
    private static final class ClosedRuns {
        final List<ScoreBeamSource.Group> groups;
        final Set<ScoreBeamSource.Anchor> occupied, unavailable;
        final HashMap<ScoreBeamSource.Anchor, ScoreBeamSource.Group> owners = new HashMap<>();
        final Set<ScoreBeamSource.Group> removed = new HashSet<>();

        ClosedRuns(List<ScoreBeamSource.Group> groups, Set<ScoreBeamSource.Anchor> occupied,
                Set<ScoreBeamSource.Anchor> blocked) {
            this.groups = groups;
            this.occupied = occupied;
            unavailable = Set.copyOf(blocked);
            for (var group : groups)
                for (var column : group.columns())
                    for (var member : column.members()) owners.put(member, group);
        }

        boolean hasFreeHead(ScoreBeamSource.Column column) {
            for (var member : column.members()) if (!occupied.contains(member)) return true;
            return false;
        }

        // A ledger line or a neighboring head may truncate the short
        // shaft scan without losing a single beam segment. After both
        // images prove the whole shaft, extend ownership in place.
        private void completeOwners(ScoreBeamSource.Group prior, List<ScoreBeamSource.Column> columns) {
            boolean wider = false;
            for (int i = 0; i < columns.size(); i++) {
                var old = prior.columns().get(i).members();
                var current = columns.get(i).members();
                if (!current.containsAll(old)) return;
                for (var member : current) {
                    if (old.contains(member)) continue;
                    if (occupied.contains(member)) return;
                    wider = true;
                }
            }
            if (!wider) return;
            var replacement = new ScoreBeamSource.Group(prior.id(), columns, prior.bridges(), prior.hooks());
            groups.set(groups.indexOf(prior), replacement);
            for (var column : columns) for (var member : column.members()) {
                occupied.add(member);
                owners.put(member, replacement);
            }
        }

        void accept(List<ScoreBeamSource.Column> columns) {
            var fragments = new HashSet<ScoreBeamSource.Group>();
            for (int i = 0; i < columns.size(); i++) {
                for (var member : columns.get(i).members()) {
                    if (!occupied.contains(member)) continue;
                    var prior = owners.get(member);
                    if (prior == null || prior.tupletMark() != null || !prior.hooks().isEmpty()
                            || prior.columns().size() > columns.size() || removed.contains(prior)
                            || prior.bridges().stream().anyMatch(mask -> mask != 1)) return;
                    if (prior.columns().size() == columns.size()) {
                        completeOwners(prior, columns);
                        return;
                    }
                    if (!fragments.add(prior)) continue;
                    if (i + prior.columns().size() > columns.size()) return;
                    for (int j = 0; j < prior.columns().size(); j++)
                        if (!columns.get(i + j).members().containsAll(prior.columns().get(j).members())) return;
                }
            }
            removed.addAll(fragments);
            add(groups, occupied, columns, Collections.nCopies(columns.size() - 1, 1));
        }
    }

    // Work in attack order rather than note order: a single shaft can own
    // several chord tones. Require both ends and every intervening stem.
    private static void sustainedRuns(ScorePageInterpretation score, Planes planes,
            ClosedRuns claims, List<Integer> order, int begin, int end,
            float width, float gap, MeasureRegion bar) {
        if (end - begin < 3) return;
        var notes = score.notes();
        var unavailable = claims.unavailable;
        var run = new ArrayList<EighthStem>(4);
        for (int i = begin; i < end;) {
            int next = i + 1;
            float left = notes.get(order.get(i)).positionInMeasure();
            while (next < end && (notes.get(order.get(next)).positionInMeasure() - left) * width < .65f * gap)
                next++;
            var stem = eighthStem(score, order, i, next, unavailable);
            if (stem == null && next == i + 1 && !run.isEmpty() && next < end) {
                int id = order.get(i);
                var note = notes.get(id);
                boolean neutral = note.tupletDivisor() == 2 && note.tupletNormalNotes() == 2
                        && note.beamCount() == 1 && plainAttack(note.withTupletRatio(1, 1));
                boolean quarter = note.beamCount() == 0 && note.unbeamedDurationBeats() == 1 && plainAttack(note);
                var owner = neutral || quarter ? column(score.beamSource(), unavailable, id) : null;
                if (owner != null) stem = new EighthStem(id, id, note.stemDirection(), owner);
            }
            if (stem == null && next == i + 2) {
                var a = notes.get(order.get(i));
                var b = notes.get(order.get(i + 1));
                if (a.beamCount() == 1 && b.beamCount() == 1 && plainAttack(a) && plainAttack(b)
                        && (a.stemDirection() == 0) != (b.stemDirection() == 0)
                        && a.staffCount() == b.staffCount() && Math.abs(a.staffStep() - b.staffStep()) >= 2) {
                    int near = a.stemDirection() != 0 ? i : i + 1;
                    int far = near == i ? i + 1 : i;
                    int dir = notes.get(order.get(near)).stemDirection();
                    var top = column(score.beamSource(), unavailable, order.get(i));
                    var bottom = column(score.beamSource(), unavailable, order.get(i + 1));
                    if (top != null && bottom != null && samePage(top, bottom)
                            && (notes.get(order.get(near)).staffStep() - notes.get(order.get(far)).staffStep()) * dir > 0)
                        stem = new EighthStem(order.get(near), order.get(far), dir,
                                new ScoreBeamSource.Column(List.of(top.members().get(0), bottom.members().get(0))));
                }
                if (opposedColumn(a, b, width, gap)) {
                    int dir = run.isEmpty() ? (a.beamCount() == 0 ? b.stemDirection()
                            : b.beamCount() == 0 ? a.stemDirection() : 0) : run.get(0).direction;
                    int idx = a.stemDirection() == dir ? i : i + 1;
                    if (dir != 0 && opposedRunShaft(planes, gap, bar, idx == i ? b : a))
                        stem = eighthStem(score, order, idx, idx + 1, unavailable);
                }
            }
            i = next;
            if (stem == null) {
                run.clear();
                continue;
            }
            if (!run.isEmpty() && (!samePage(run.get(0).column, stem.column)
                    || run.get(0).direction != stem.direction)) run.clear();
            if (stem.direction == 0 || !chordShaft(notes, stem, planes, bar, gap, stem.direction)) {
                run.clear();
                continue;
            }
            if (run.size() == 4) run.remove(0);
            run.add(stem);
            for (int size = run.size(); size >= 3; size--) {
                int start = run.size() - size;
                var heads = new ArrayList<Integer>(size);
                for (int k = start; k < run.size(); k++) heads.add(run.get(k).near);
                if (!inkRun(score, heads, bar, planes, gap, stem.direction, false, true)) continue;
                if (!confirmedEighths(score, order, begin, end, heads)) continue;
                claims.accept(run.subList(start, run.size()).stream().map(EighthStem::column).toList());
                run.clear();
                break;
            }
        }
    }


    private static boolean opposedRunShaft(Planes p, float gap, MeasureRegion bar, ScoreNoteEvent other) {
        if (companionShaft(p, gap, bar, other)) return true;
        if (other.beamCount() != 0 || other.stemDirection() == 0) return false;
        int x = Math.round((bar.left() + other.positionInMeasure() * (bar.right() - bar.left())) * p.width
                + other.stemDirection() * .62f * gap);
        int y = Math.round(other.pageY() * p.height);
        return x >= gap && x < p.width - gap
                && shaftTo(p, x, y, y - other.stemDirection() * Math.round(2.1f * gap), gap, true);
    }

    private static boolean confirmedEighths(ScorePageInterpretation score, List<Integer> order,
            int begin, int end, List<Integer> heads) {
        var notes = score.notes();
        int neutral = 0, quarter = -1;
        for (int j = 0; j < heads.size(); j++) {
            var n = notes.get(heads.get(j));
            if (n.beamCount() == 1 && n.tupletDivisor() == 1) continue;
            if (heads.size() != 4 || j == 0 || j == 3) return false;
            if (n.beamCount() == 1) neutral++;
            else if (quarter < 0) quarter = heads.get(j);
            else return false;
        }
        if (quarter < 0) return neutral == 0 || neutral == 2;
        if (neutral != 0 || end - begin > 32) return false;
        var target = notes.get(quarter);
        float beats = Float.NaN;
        for (var meter : score.meterChanges())
            if (meter.measureIndex() <= target.measureIndex()) beats = meter.quarterBeats();
        if (!Float.isFinite(beats)) return false;
        var lane = order.subList(begin, end).stream().map(notes::get).toList();
        return ScoreNoteTiming.resolvedWrittenDurationBeats(target, lane, beats) == .5;
    }

    // On pages with several systems, the page-wide staff count need not
    // equal a local part count. Trace only complete runs on that local staff.
    private static void subdivisionRails(ScorePageInterpretation score, Planes p,
            Set<ScoreBeamSource.Anchor> occupied, List<ScoreBeamSource.Group> groups,
            List<Integer> order, int begin, int end, float width, float gap, MeasureRegion bar) {
        var notes = score.notes();
        var source = score.beamSource();
        for (int j = begin; j < end; j++) {
            var n = notes.get(order.get(j));
            if (n.beamCount() != 2 || n.stemDirection() == 0 || !plainAttack(n)) continue;
            var owners = new ArrayList<Integer>();
            int other = -1;
            int from = j;
            if (j > begin && (n.positionInMeasure() - notes.get(order.get(j - 1)).positionInMeasure()) * width < .65f * gap)
                from--;
            int next = from;
            while (next < end) {
                var a = notes.get(order.get(next));
                if (a.staffCount() != n.staffCount()) break;
                if (a.stemDirection() == -n.stemDirection() && a.beamCount() == 1 && other < 0
                        && Math.abs(a.positionInMeasure() - n.positionInMeasure()) * width <= .32f * gap
                        && (a.staffStep() - n.staffStep()) * a.stemDirection() > 0 && plainAttack(a)) {
                    other = next++;
                    continue;
                }
                if (a.stemDirection() == -n.stemDirection() || a.beamCount() != 2 || !plainAttack(a)) break;
                owners.add(order.get(next++));
            }
            j = Math.max(j, next - 1);
            if (owners.size() != 4 && (owners.size() != 2 || other < 0)) continue;
            var cols = new ArrayList<ScoreBeamSource.Column>();
            for (int id : owners) {
                var c = column(source, occupied, id);
                if (c == null || !cols.isEmpty() && !samePage(cols.get(0), c)) break;
                cols.add(c);
            }
            if (cols.size() != owners.size()
                    || !inkRun(score, owners, bar, p, gap, n.stemDirection(), true)) continue;
            add(groups, occupied, cols, Collections.nCopies(cols.size() - 1, 3));
            if (other < 0 || cols.size() != 2 || next >= end) continue;
            int stop = next + 1;
            var start = notes.get(order.get(next));
            while (stop < end && (notes.get(order.get(stop)).positionInMeasure()
                    - start.positionInMeasure()) * width < gap * .65f) stop++;
            if (start.beamCount() != 1 || !plainAttack(start) || start.stemDirection() != -n.stemDirection()) continue;
            var high = column(source, occupied, order.get(other));
            var chord = new ArrayList<ScoreBeamSource.Anchor>();
            if (high == null || stop - next > 6) continue;
            for (int i = next; i < stop; i++) {
                var b = notes.get(order.get(i));
                var c = column(source, occupied, order.get(i));
                if (b.staffCount() != n.staffCount() || !plainAttack(b) || b.leadingRestBeats() > 0
                        || b.beamCount() != 1 || b.stemDirection() != -n.stemDirection()
                        || c == null || !samePage(high, c)) break;
                chord.addAll(c.members());
            }
            if (chord.size() != stop - next) continue;
            int head = next, far = next;
            for (int i = next + 1; i < stop; i++) {
                float y = notes.get(order.get(i)).pageY();
                if ((y - notes.get(order.get(head)).pageY()) * n.stemDirection() > 0) head = i;
                if ((y - notes.get(order.get(far)).pageY()) * n.stemDirection() < 0) far = i;
            }
            if (head != far) {
                var inner = notes.get(order.get(head));
                var outer = notes.get(order.get(far));
                int x = Math.round(bar.left() * p.width + inner.positionInMeasure() * width - n.stemDirection() * gap * .62f);
                if (x < gap || x >= p.width - gap || !shaftTo(p, x, Math.round(outer.pageY() * p.height),
                        Math.round(inner.pageY() * p.height), gap)) continue;
            }
            if (!inkRun(score, List.of(order.get(other), order.get(head)), bar, p, gap,
                    -n.stemDirection(), false)) continue;
            add(groups, occupied, List.of(high, new ScoreBeamSource.Column(chord)), List.of(1));
        }
    }
    // Infer the rail from the ink just inside both ends. A shaft traced
    // outward can stop at the inner band or overshoot into a staff rule.
    private static boolean inkRun(ScorePageInterpretation score, List<Integer> indices, MeasureRegion bar,
            Planes p, float gap, int dir, boolean doubled) {
        return inkRun(score, indices, bar, p, gap, dir, doubled, false);
    }

    private static boolean inkRun(ScorePageInterpretation score, List<Integer> indices, MeasureRegion bar,
            Planes p, float gap, int dir, boolean doubled, boolean closed) {
        var notes = score.notes();
        int size = indices.size();
        var first = notes.get(indices.get(0));
        var lastNote = notes.get(indices.get(size - 1));
        for (var r : score.rests())
            if (r.measureIndex() == first.measureIndex() && r.staffIndex() == first.staffIndex()
                    && r.positionInMeasure() > first.positionInMeasure()
                    && r.positionInMeasure() < lastNote.positionInMeasure()) return false;
        int[] xs = new int[size], ys = new int[size];
        for (int i = 0; i < size; i++) {
            var n = notes.get(indices.get(i));
            xs[i] = Math.round((bar.left() + (bar.right() - bar.left()) * n.positionInMeasure()) * p.width
                    + dir * gap * .62f);
            ys[i] = Math.round(n.pageY() * p.height);
            if (i > 0 && (n.leadingRestBeats() > 0 || xs[i] - xs[i - 1] < 1.25f * gap)) return false;
            if (xs[i] < gap || xs[i] >= p.width - gap || ys[i] < 0 || ys[i] >= p.height) return false;
        }
        int last = size - 1;
        int span = xs[last] - xs[0];
        if (span < 2.5f * gap || span > (closed && size == 4 ? 24 : 20) * gap) return false;
        int inset = Math.round(.72f * gap);
        int a = railEdge(p, xs[0] + inset, ys[0], dir, gap, doubled);
        int b = railEdge(p, xs[last] - inset, ys[last], dir, gap, doubled);
        // A wide interval may put the longer shaft beyond the usual
        // search radius. Only extend from the lower-confidence end when
        // its opposite tip is visible and the shafts explain the extra span.
        if (closed && (a < 0) != (b < 0)) {
            int rise = dir * (ys[0] - ys[last]);
            int shift = dir * Math.round(1.5f * gap);
            if (a < 0 && rise >= 2 * gap) a = railEdge(p, xs[0] + inset, ys[0] - shift, dir, gap, false);
            if (b < 0 && rise <= -2 * gap) b = railEdge(p, xs[last] - inset, ys[last] - shift, dir, gap, false);
        }
        if (a < 0 || b < 0 || Math.abs(b - a) > .36f * (span - 2 * inset)) return false;
        float slope = (float) (b - a) / (span - 2 * inset);
        for (int i = 0; i < size; i++) {
            int tip = Math.round(a + slope * (xs[i] - xs[0] - inset));
            if ((ys[i] - tip) * dir < gap * 1.5f || !shaftTo(p, xs[i], ys[i], tip, gap, closed && size >= 3)) return false;
        }
        int supported = 0, misses = 0, pad = Math.round(.4f * gap);
        for (int x = pad; x <= span - pad; x++) {
            int y = Math.round(a + slope * (x - inset));
            if (railInk(p, xs[0] + x, y, dir, gap, doubled)) {
                supported++;
                misses = 0;
            } else if (++misses > .6f * gap) return false;
        }
        if (supported < .83f * (span - 2 * pad + 1)) return false;
        return !closed || railBreak(p, xs[0], a - slope * inset, slope, -1, gap)
                && railBreak(p, xs[last], b + slope * inset, slope, 1, gap);
    }

    // Test both sides of a candidate pair along its own slope. A staff
    // rule can touch a beam but does not continue at the same thickness.
    private static boolean railBreak(Planes p, int x, float y, float slope, int side, float gap) {
        int clear = 0;
        for (int d = Math.round(.35f * gap); d < .95f * gap; d++) {
            int sx = x + side * d;
            int sy = Math.round(y + side * d * slope);
            if (sx < 0 || sx >= p.width || sy < gap || sy >= p.height - gap) return false;
            boolean continues = false;
            int radius = Math.round(.19f * gap);
            for (int dy = -radius; dy <= radius; dy++) {
                int k = (sy + dy) * p.width + sx;
                if ((p.prepared[k] & 255) < 150 && (p.prepared[k - radius * p.width] & 255) < 150
                        && (p.prepared[k + radius * p.width] & 255) < 150) {
                    continues = true;
                    break;
                }
            }
            clear = continues ? 0 : clear + 1;
            if (clear >= .25f * gap) return true;
        }
        return false;
    }

    private static int railEdge(Planes p, int x, int head, int dir, float gap, boolean doubled) {
        int depth = 0;
        for (int d = Math.round(5.8f * gap); d >= 1.5f * gap; d--) {
            int y = head - dir * d;
            if (railInk(p, x, y, dir, gap, doubled)) depth++;
            else if (depth > .12f * gap) return y - dir * (1 + depth / 2);
            else depth = 0;
        }
        return -1;
    }

    private static boolean railInk(Planes p, int x, int y, int dir, float gap, boolean doubled) {
        int pad = Math.round(.13f * gap);
        int offset = doubled ? dir * Math.round(.79f * gap) : 0;
        if (Math.min(y, y + offset) < pad || Math.max(y, y + offset) >= p.height - pad) return false;
        for (int dy = -pad; dy <= pad; dy++) {
            int i = (y + dy) * p.width + x;
            if ((p.prepared[i] & 255) >= 165 || (p.raw[i] & 255) >= 135) return false;
            if (doubled && ((p.prepared[i + offset * p.width] & 255) >= 165
                    || (p.raw[i + offset * p.width] & 255) >= 135)) return false;
        }
        return true;
    }

    private static boolean shaftInk(Planes p, int i, int cutoff, int flank) {
        int value = p.raw[i] & 255;
        // Faint shafts can retain edge contrast when thresholding loses the core.
        if (value < cutoff && (p.prepared[i] & 255) < 175) return true;
        return value + 20 < Math.min(p.raw[i - flank] & 255, p.raw[i + flank] & 255)
                && (p.prepared[i] & 255) + 12 < Math.min(p.prepared[i - flank] & 255, p.prepared[i + flank] & 255);
    }

    private static boolean shaftTo(Planes p, int x, int head, int tip, float gap) {
        return shaftTo(p, x, head, tip, gap, false);
    }

    private static boolean shaftTo(Planes p, int x, int head, int tip, float gap, boolean inclined) {
        return shaftTo(p, x, head, tip, gap, inclined, 3);
    }

    private static boolean shaftTo(Planes p, int x, int head, int tip, float gap, boolean inclined, int flank) {
        if (head < 0 || head >= p.height || tip < 0 || tip >= p.height || head == tip || Math.abs(head - tip) > gap * 8) return false;
        int length = Math.abs(head - tip), dir = Integer.signum(head - tip);
        int cutoff = BeamInkThreshold.at(p.raw, p.width, p.height, x, Math.min(head, tip), Math.max(head, tip), gap);
        int margin = Math.round(.24f * gap);
        // A slight page tilt moves a long shaft outside a single pixel column.
        // Fit one straight path in both planes, never chase individual dark pixels.
        for (int trial = 0; trial <= (inclined ? 2 : 0); trial++) {
            float lean = trial == 0 ? 0 : trial == 1 ? -.05f : .05f;
            int budget = (int) (length * (trial == 0 ? .14f : .10f));
            for (int dx = -margin; dx <= margin; dx++) {
                int missing = 0;
                for (int y = head; y != tip; y -= dir) {
                    int sx = x + dx + Math.round(lean * (y - head));
                    if (sx <= flank || sx >= p.width - flank - 1) { missing = budget + 1; break; }
                    int at = y * p.width + sx;
                    if (!shaftInk(p, at, cutoff, flank)
                            && !shaftInk(p, at - 1, cutoff, flank) && !shaftInk(p, at + 1, cutoff, flank)
                            && ++missing > budget) break;
                }
                if (missing <= budget) return true;
            }
        }
        return false;
    }


    private static boolean registeredPair(List<PlayingTechniqueDetector.Staff> staffs, int top) {
        if (top < 0 || top + 1 >= staffs.size()) return false;
        var upper = staffs.get(top);
        var lower = staffs.get(top + 1);
        return upper.count() == 2 && upper.index() == 0 && lower.count() == 2 && lower.index() == 1
                && upper.bottom() < lower.top();
    }

    private record EighthStem(int near, int far, int direction, ScoreBeamSource.Column column) {}

    // Take adjacent physical columns only. Quarter notes sharing a head
    // on the opposite shaft retain their independent ownership.
    private static void closedPairs(ScorePageInterpretation score, Planes p, ClosedRuns claims,
            List<Integer> order, int begin, int end,
            float width, float gap, MeasureRegion bar) {
        var notes = score.notes();
        EighthStem prior = null;
        for (int i = begin; i < end;) {
            int next = i + 1;
            float left = notes.get(order.get(i)).positionInMeasure();
            while (next < end && (notes.get(order.get(next)).positionInMeasure() - left) * width < .65f * gap) next++;
            var current = eighthStem(score, order, i, next, claims.unavailable);
            i = next;
            if (prior != null && current != null && samePage(prior.column, current.column)
                    && (claims.hasFreeHead(prior.column) || claims.hasFreeHead(current.column))) {
                int dir = prior.direction != 0 ? prior.direction : current.direction;
                if (dir != 0 && current.direction != -dir
                        && chordShaft(notes, prior, p, bar, gap, dir) && chordShaft(notes, current, p, bar, gap, dir)
                        && inkRun(score, List.of(prior.near, current.near), bar, p, gap, dir, false, true)) {
                    claims.accept(List.of(prior.column, current.column));
                    current = null;
                }
            }
            prior = current;
        }
    }

    private static EighthStem eighthStem(ScorePageInterpretation score, List<Integer> order, int start, int end,
            Set<ScoreBeamSource.Anchor> occupied) {
        if (end - start > 6) return null;
        var members = new ArrayList<ScoreBeamSource.Anchor>();
        var notes = score.notes();
        int dir = 0, near = -1, far = -1, quarter = -1;
        for (int j = start; j < end; j++) {
            int id = order.get(j);
            var n = notes.get(id);
            if (!plainAttack(n) || n.staffCount() != notes.get(order.get(start)).staffCount()) return null;
            if (n.beamCount() == 0 && quarter < 0) {
                quarter = id;
                continue;
            }
            if (n.beamCount() != 1 || n.stemDirection() == 0 && end - start > 1) return null;
            if (dir == 0) dir = n.stemDirection();
            if (dir != n.stemDirection()) return null;
            var c = column(score.beamSource(), occupied, id);
            if (c == null) return null;
            var anchor = c.members().get(0);
            if (!members.isEmpty() && anchor.pageIndex() != members.get(0).pageIndex()) return null;
            members.add(anchor);
            if (near < 0 || (notes.get(near).pageY() - n.pageY()) * dir > 0) near = id;
            if (far < 0 || (notes.get(far).pageY() - n.pageY()) * dir < 0) far = id;
        }
        if (near < 0 || quarter >= 0 && (near != far || notes.get(quarter).stemDirection() != -dir
                || notes.get(quarter).staffStep() != notes.get(near).staffStep())) return null;
        return new EighthStem(near, far, dir, new ScoreBeamSource.Column(members));
    }

    private static boolean chordShaft(List<ScoreNoteEvent> notes, EighthStem stem, Planes p,
            MeasureRegion bar, float gap, int dir) {
        if (stem.near == stem.far) return true;
        var a = notes.get(stem.near);
        var b = notes.get(stem.far);
        int x = Math.round((bar.left() + (bar.right() - bar.left()) * a.positionInMeasure()) * p.width + dir * gap * .62f);
        return x >= gap && x < p.width - gap
                && shaftTo(p, x, Math.round(b.pageY() * p.height), Math.round(a.pageY() * p.height), gap);
    }


    // Independent stems can start a beam together, even when one of the
    // heads sustains a longer value. Test each shaft and its own tip.
    private static void opposedRails(ScorePageInterpretation score, Planes planes,
            Set<ScoreBeamSource.Anchor> blocked, List<Integer> order, int begin, int end,
            float width, float gap, MeasureRegion bar, List<RailLink> links) {
        var notes = score.notes();
        boolean collision = false;
        for (int j = begin + 1; j < end; j++) {
            var a = notes.get(order.get(j - 1));
            var b = notes.get(order.get(j));
            if (opposedColumn(a, b, width, gap)) {
                collision = true;
                break;
            }
        }
        if (!collision) return;
        for (int direction = -1; direction <= 1; direction += 2) {
            BeamStem previous = null;
            boolean wasPair = false;
            boolean skipped = false;
            for (int j = begin; j < end;) {
                int next = j + 1;
                var first = notes.get(order.get(j));
                while (next < end && (notes.get(order.get(next)).positionInMeasure()
                        - first.positionInMeasure()) * width < gap * .65f) next++;
                boolean pair = next == j + 2 && opposedColumn(first, notes.get(order.get(j + 1)), width, gap);
                if (next == j + 1 && first.stemDirection() == -direction && !skipped) {
                    skipped = true;
                    j = next;
                    continue;
                }
                int idx = first.stemDirection() == direction ? j : pair ? j + 1 : -1;
                // A sustaining dyad may share its upper head with the moving line.
                boolean dyad = direction == 1 && next == j + 3;
                if (dyad) {
                    idx = sharedDyadAttack(notes, order, j, width, gap, bar, planes);
                    pair = idx >= 0;
                }
                BeamStem current = null;
                if (idx >= 0 && (next == j + 1 || dyad || pair && companionShaft(planes, gap, bar,
                        notes.get(order.get(idx == j ? j + 1 : j))))) {
                    var n = notes.get(order.get(idx));
                    if (n.tupletDivisor() == 1 && n.augmentationDots() == 0 && n.beamCount() > 0) {
                        current = beamStem(notes, score.beamSource(), planes, blocked, order, idx, idx + 1,
                                gap, bar, true, true);
                        if (current == null)
                            current = beamStem(score, planes, blocked, order, idx, idx + 1, gap, bar, true);
                    }
                }
                if ((pair || wasPair) && previous != null && current != null
                        && previous.note.beamCount() == current.note.beamCount()
                        && linked(score, planes, previous, current, true))
                    links.add(new RailLink(previous.column, current.column, (1 << current.note.beamCount()) - 1));
                previous = current;
                wasPair = pair;
                skipped = false;
                j = next;
            }
        }
    }

    private static int sharedDyadAttack(List<ScoreNoteEvent> notes, List<Integer> order, int j,
            float width, float gap, MeasureRegion bar, Planes planes) {
        int attack = -1;
        for (int i = j; i < j + 3; i++) {
            var note = notes.get(order.get(i));
            if (note.stemDirection() == 1 && note.beamCount() == 1) attack = i;
            else if (note.stemDirection() != -1 || note.beamCount() != 0) return -1;
        }
        if (attack < 0) return -1;
        var upper = notes.get(order.get(attack));
        boolean shared = false, separate = false;
        for (int i = j; i < j + 3; i++) {
            if (i == attack) continue;
            var lower = notes.get(order.get(i));
            if (!opposedColumn(upper, lower, width, gap)
                    || !companionShaft(planes, gap, bar, lower)) return -1;
            if (lower.staffStep() == upper.staffStep()) shared = true;
            else separate = true;
        }
        return shared && separate ? attack : -1;
    }

    // An erroneous stem direction on a shared chord must not split the column.
    private static boolean companionShaft(Planes p, float gap, MeasureRegion bar, ScoreNoteEvent n) {
        float x = (bar.left() + (bar.right() - bar.left()) * n.positionInMeasure()) * p.width;
        float y = n.pageY() * p.height;
        return tip(p.prepared, p, x, y, y, n.stemDirection(), gap, true, false) != null
                && tip(p.raw, p, x, y, y, n.stemDirection(), gap, true, false) != null;
    }

    private static boolean opposedColumn(ScoreNoteEvent a, ScoreNoteEvent b, float width, float gap) {
        int dir = a.stemDirection();
        return dir != 0 && b.stemDirection() == -dir && a.staffCount() == 2 && b.staffCount() == 2
                && Math.abs(b.positionInMeasure() - a.positionInMeasure()) * width <= .32f * gap
                && ((a.staffStep() - b.staffStep()) * dir > 0 && (b.pageY() - a.pageY()) * dir > 0
                    || a.staffStep() == b.staffStep() && a.pageY() == b.pageY()
                    && a.positionInMeasure() == b.positionInMeasure() && a.beamCount() + b.beamCount() == 1)
                && a.kind() == ScoreNoteEvent.Kind.PITCHED && b.kind() == ScoreNoteEvent.Kind.PITCHED
                && a.visualSize() == ScoreNoteEvent.VisualSize.FULL && b.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !a.crossStaffBeam() && !b.crossStaffBeam() && !grace(a) && !grace(b)
                && NoteOrnament.tremoloBeams(a.articulations()) == 0
                && NoteOrnament.tremoloBeams(b.articulations()) == 0;
    }

    // Never attach an orphaned tuplet tail. An ordinary triplet or a duplet
    // with one subdivided eighth must cover exactly three printed columns.
    private static boolean completeTuplet(List<ScoreNoteEvent> notes, List<Integer> order,
            int begin, int end, int index) {
        var note = notes.get(order.get(index));
        int count = note.tupletDivisor();
        if (!(count == 3 && note.tupletNormalNotes() == 2 || count == 2 && note.tupletNormalNotes() == 3))
            return false;
        int from = index;
        while (from > begin && index - from < 3 && notes.get(order.get(from - 1)).tupletDivisor() == count)
            from--;
        if (from + 3 > end || from + 3 < end && notes.get(order.get(from + 3)).tupletDivisor() == count)
            return false;
        int units = 0;
        for (int i = from; i < from + 3; i++) {
            var n = notes.get(order.get(i));
            if (n.tupletDivisor() != count || n.tupletNormalNotes() != note.tupletNormalNotes()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.stemDirection() == 0 || grace(n) || NoteOrnament.tremoloBeams(n.articulations()) != 0
                    || n.beamCount() < 1 || n.beamCount() > 2 || n.augmentationDots() != 0
                    || n.stemDirection() != note.stemDirection() || n.crossStaffBeam()
                    || i > from && n.leadingRestBeats() != 0 || i < from + 2 && n.followingRestBeats() != 0)
                return false;
            units += 3 - n.beamCount();
        }
        return count == 3 ? units == 3 || units == 6 : units == 4;
    }

    // A literal sixteenth rest can interrupt a quarter-length figure while a
    // single printed rail continues over it. Both tips must agree in both scans.
    private static boolean interruptedEighth(ScorePageInterpretation score, Planes p, BeamStem a, BeamStem b) {
        var left = a.note;
        var right = b.note;
        if (left.beamCount() != 1 || right.beamCount() != 2 || left.stemDirection() == 0
                || left.stemDirection() != right.stemDirection() || left.staffCount() != right.staffCount()
                || left.tupletDivisor() != 1 || right.tupletDivisor() != 1 || left.augmentationDots() != 0
                || right.augmentationDots() != 0 || left.followingRestBeats() != .25f
                || right.leadingRestBeats() != 0 || !samePage(a.column, b.column)) return false;
        boolean found = false;
        for (var r : score.rests()) {
            if (r.measureIndex() != left.measureIndex() || r.staffIndex() != left.staffIndex()
                    || r.positionInMeasure() <= left.positionInMeasure()
                    || r.positionInMeasure() >= right.positionInMeasure()) continue;
            if (found || r.staffCount() != left.staffCount() || r.kind() != ScoreRestEvent.Kind.LITERAL
                    || r.durationBeats() != .25) return false;
            found = true;
        }
        return found && aligned(p.prepared, p, a.prepared, b.prepared, a.gap, 0)
                && aligned(p.raw, p, a.raw, b.raw, a.gap, 0);
    }

    private static boolean endsHere(Planes planes, BeamStem stem, int side) {
        // A displaced neighboring chord can sit just outside the stem. Look
        // for a clear channel before that chord instead of sampling one column.
        int clear = 0, radius = Math.round(.24f * stem.gap);
        for (int dx = 1; dx <= .55f * stem.gap; dx++) {
            int x = stem.prepared.x + side * dx;
            if (x < 0 || x >= planes.width) return false;
            int hits = 0;
            for (int i = -radius; i <= radius; i++) {
                int y = stem.prepared.y + i;
                if (y < 0 || y >= planes.height) return false;
                if ((planes.raw[y * planes.width + x] & 255) < 150) hits++;
            }
            clear = hits < .16f * stem.gap ? clear + 1 : 0;
            if (clear >= .13f * stem.gap) return true;
        }
        return false;
    }

    private record RailLink(ScoreBeamSource.Column left, ScoreBeamSource.Column right, int mask) {}

    // Only open ends can be joined. Preserve the original bridges and leave
    // marked tuplets, hooks, detached columns and partial chords untouched.
    private static void joinFragments(List<ScoreBeamSource.Group> groups, Set<ScoreBeamSource.Anchor> occupied,
            List<RailLink> links) {
        var starts = new HashMap<ScoreBeamSource.Column, Integer>();
        var ends = new HashMap<ScoreBeamSource.Column, Integer>();
        for (int i = 0; i < groups.size(); i++) {
            var group = groups.get(i);
            if (group.tupletMark() != null || !group.hooks().isEmpty()) continue;
            var columns = group.columns();
            starts.put(columns.get(0), i);
            ends.put(columns.get(columns.size() - 1), i);
        }
        for (var link : links) {
            var l = ends.get(link.left);
            var r = starts.get(link.right);
            if (l == null && !Collections.disjoint(occupied, link.left.members())
                    || r == null && !Collections.disjoint(occupied, link.right.members())) continue;
            if (l == null && r == null) {
                int index = groups.size();
                add(groups, occupied, List.of(link.left, link.right), List.of(link.mask));
                starts.put(link.left, index);
                ends.put(link.right, index);
                continue;
            }
            if (l != null && l.equals(r)) continue;
            int keep = l == null ? r : l;
            var columns = new ArrayList<ScoreBeamSource.Column>();
            var bridges = new ArrayList<Integer>();
            if (l == null) columns.add(link.left);
            else {
                columns.addAll(groups.get(l).columns());
                bridges.addAll(groups.get(l).bridges());
            }
            bridges.add(link.mask);
            if (r == null) columns.add(link.right);
            else {
                columns.addAll(groups.get(r).columns());
                bridges.addAll(groups.get(r).bridges());
            }
            groups.set(keep, new ScoreBeamSource.Group(groups.get(keep).id(), columns, bridges, List.of()));
            if (l != null && r != null) groups.set(r, null);
            starts.remove(link.right);
            ends.remove(link.left);
            starts.put(columns.get(0), keep);
            ends.put(columns.get(columns.size() - 1), keep);
            occupied.addAll(link.left.members());
            occupied.addAll(link.right.members());
        }
        groups.removeIf(java.util.Objects::isNull);
    }

    private static BeamStem beamStem(ScorePageInterpretation score, Planes planes,
            Set<ScoreBeamSource.Anchor> occupied, List<Integer> order, int start, int end,
            float gap, MeasureRegion bar, boolean search) {
        return beamStem(score.notes(), score.beamSource(), planes, occupied, order, start, end, gap, bar, search, false);
    }

    private static BeamStem beamStem(List<ScoreNoteEvent> notes, ScoreBeamSource source, Planes planes,
            Set<ScoreBeamSource.Anchor> occupied, List<Integer> order, int start, int end,
            float gap, MeasureRegion bar, boolean search, boolean continuous) {
        return beamStem(notes, source, planes, occupied, order, start, end, gap, bar, search, continuous, 0);
    }

    private static BeamStem beamStem(List<ScoreNoteEvent> notes, ScoreBeamSource source, Planes planes,
            Set<ScoreBeamSource.Anchor> occupied, List<Integer> order, int start, int end,
            float gap, MeasureRegion bar, boolean search, boolean continuous, float lean) {
        if (end - start > 6) return null;
        var first = notes.get(order.get(start));
        if (!continuous && planes.prepared == planes.raw && (end != start + 1 || first.beamCount() != 1
                || first.augmentationDots() != 0 || first.tupletDivisor() != 1)) return null;
        int dir = 0;
        for (int k = start; k < end; k++) {
            var n = notes.get(order.get(k));
            if (n.stemDirection() == 0) continue;
            if (dir != 0 && n.stemDirection() != dir) return null;
            dir = n.stemDirection();
        }
        if (dir == 0 || (!search && first.augmentationDots() != 0)) return null;
        float x = 0, low = planes.height(), high = 0;
        var members = new ArrayList<ScoreBeamSource.Anchor>();
        for (int k = start; k < end; k++) {
            int i = order.get(k);
            var n = notes.get(i);
            if (n.measureIndex() != first.measureIndex() || n.staffIndex() != first.staffIndex()
                    || n.staffCount() != first.staffCount() || n.beamCount() < 1 || n.beamCount() > 2 || n.beamCount() != first.beamCount()
                    || n.crossStaffBeam()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.tupletNormalNotes() != first.tupletNormalNotes()
                    || n.tupletDivisor() != first.tupletDivisor() || n.augmentationDots() != first.augmentationDots() || grace(n)
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0) return null;
            var owner = column(source, occupied, i);
            if (owner == null) return null;
            var anchor = owner.members().get(0);
            if (!members.isEmpty() && members.get(0).pageIndex() != anchor.pageIndex()) return null;
            members.add(anchor);
            float cx = (bar.left() + (bar.right() - bar.left()) * n.positionInMeasure()) * planes.width();
            if (lean != 0) cx -= lean * (n.pageY() - first.pageY()) * planes.height();
            if (k == start) x = cx;
            if (Math.abs(cx - x) > gap * (lean == 0 ? .32f : .15f)) return null;
            float y = n.pageY() * planes.height();
            low = Math.min(low, y);
            high = Math.max(high, y);
        }
        if (members.size() > 1 && (high - low < gap * .85f || high - low > 5 * gap)) return null;
        if (lean != 0) x += lean * ((dir > 0 ? low : high) - first.pageY() * planes.height());
        var a = lean != 0 ? tiltedTip(planes.prepared, planes.width, planes.height, x, low, high, dir, gap, lean)
                : tip(planes.prepared, planes, x, low, high, dir, gap, search, continuous);
        if (a == null) return null;
        if (planes.raw == planes.prepared) return new BeamStem(first, new ScoreBeamSource.Column(members), gap, a, a);
        var b = lean != 0 ? tiltedTip(planes.raw, planes.width, planes.height, x, low, high, dir, gap, lean)
                : tip(planes.raw, planes, x, low, high, dir, gap, search, continuous);
        if (b == null || Math.abs(a.y - b.y) > gap * .35f) return null;
        if (Math.abs(a.x - b.x) > gap * .25f) {
            // A wide dark cap can make a neighboring column win by one pixel.
            // Require an independent continuous trace at the prepared stem itself.
            if (!continuous || !search || lean != 0 || end != start + 1 || first.staffCount() != 2
                    || first.beamCount() != 1 || Math.abs(a.x - b.x) > gap * .4f) return null;
            var common = tip(planes.raw, planes, x, low, high, dir, gap, true, true, a.x);
            if (common == null || Math.abs(common.y - a.y) > gap * .35f
                    || Math.abs(common.y - b.y) > gap * .35f) return null;
            b = common;
        }
        return new BeamStem(first, new ScoreBeamSource.Column(members), gap, a, b);
    }

    private static Tip tip(byte[] ink, Planes p, float x, float low, float high, int dir, float gap,
            boolean search, boolean continuous) {
        return tip(ink, p, x, low, high, dir, gap, search, continuous, -1);
    }

    private static Tip tip(byte[] ink, Planes p, float x, float low, float high, int dir, float gap,
            boolean search, boolean continuous, int requiredX) {
        return tip(ink, p, x, low, high, dir, gap, search, continuous, requiredX,
                gap * (continuous ? 8.5f : search ? 6.5f : 5));
    }

    private static Tip tip(byte[] ink, Planes p, float x, float low, float high, int dir, float gap,
            boolean search, boolean continuous, int requiredX, float limit) {
        int threshold = continuous ? 165 : 211;
        float support = continuous ? .87f : .71f;
        int near = Math.round(dir > 0 ? low : high), far = Math.round(dir > 0 ? high : low);
        if (low < 1 || high >= p.height - 1) return null;
        int longest = 0, stem = 0;
        for (int offset = Math.round(gap * .3f); offset <= Math.round(gap * .85f); offset++) {
            int sx = Math.round(x) + dir * offset;
            if (requiredX >= 0 && sx != requiredX) continue;
            if (sx <= 0 || sx >= p.width - 1) continue;
            int start = Math.round(gap * .25f) - Math.abs(far - near);
            int distance = start, hits = 0, solid = 0, blanks = 0;
            // A worn stem can fade between staff lines. Require a solid tip
            // as well as continuous support over most of its length.
            for (; distance < limit; distance++) {
                int y = near - dir * distance;
                if (y < 0 || y >= p.height) break;
                int i = y * p.width + sx;
                int value = Math.min(ink[i] & 255, Math.min(ink[i - 1] & 255, ink[i + 1] & 255));
                if (value < threshold) {
                    hits++;
                    blanks = 0;
                } else if (continuous && ++blanks > .16f * gap) break;
                solid = value < 125 ? solid + 1 : 0;
                if (distance >= longest && solid >= gap * .36f && hits >= (distance - start + 1) * support) {
                    longest = distance + 1;
                    stem = sx;
                }
            }
        }
        return longest < gap * (search ? 1.5f : 1.75f) || longest >= limit ? null
                : new Tip(stem, near - dir * (longest - Math.round(gap * .28f)));
    }

    private static boolean linked(ScorePageInterpretation score, Planes p, BeamStem a, BeamStem b) {
        return linked(score, p, a, b, false);
    }

    // A single rail may continue over an eighth rest between two dyads.
    // Keep requiring the same physical connection on each exposure.
    private static boolean pairedEighthRest(ScorePageInterpretation score, Planes p, BeamStem a, BeamStem b) {
        var left = a.note;
        var right = b.note;
        if (p.raw == p.prepared || !sameStaffBar(left, right) || !samePage(a.column, b.column)
                || a.column.members().size() != 2 || b.column.members().size() != 2
                || left.beamCount() != 1 || right.beamCount() != 1
                || left.stemDirection() != 1 || right.stemDirection() != 1
                || left.tupletDivisor() != 1 || right.tupletDivisor() != 1
                || left.augmentationDots() != 0 || right.augmentationDots() != 0
                || left.leadingRestBeats() != .5f || left.followingRestBeats() != .5f
                || right.leadingRestBeats() != 0 || right.followingRestBeats() != 0) return false;
        boolean before = false, between = false;
        for (var r : score.rests()) {
            if (r.measureIndex() != left.measureIndex()) continue;
            if (r.staffCount() != 1 || r.durationBeats() != .5 || r.kind() != ScoreRestEvent.Kind.LITERAL)
                return false;
            if (!before && r.positionInMeasure() < left.positionInMeasure()) before = true;
            else if (!between && r.positionInMeasure() > left.positionInMeasure()
                    && r.positionInMeasure() < right.positionInMeasure()) between = true;
            else return false;
        }
        return before && between;
    }

    private static boolean linked(ScorePageInterpretation score, Planes p, BeamStem a, BeamStem b, boolean search) {
        boolean bridged = a.note.followingRestBeats() == .5f && pairedEighthRest(score, p, a, b);
        if (!bridged) for (var r : score.rests())
            if (r.measureIndex() == a.note.measureIndex() && r.staffIndex() == a.note.staffIndex()
                    && r.positionInMeasure() > a.note.positionInMeasure()
                    && r.positionInMeasure() < b.note.positionInMeasure()) return false;
        if (a.note.staffCount() != b.note.staffCount() || a.note.tupletNormalNotes() != b.note.tupletNormalNotes()
                || (!search && a.note.beamCount() != b.note.beamCount()) || a.note.tupletDivisor() != b.note.tupletDivisor()
                || !samePage(a.column, b.column) || !bridged && a.note.followingRestBeats() > 0 || b.note.leadingRestBeats() > 0)
            return false;
        if (search) {
            int dir = a.note.stemDirection();
            if (dir == 0 || dir != b.note.stemDirection()) return false;
            int dy = Math.min(a.note.beamCount(), b.note.beamCount()) == 2 ? Math.round(a.gap * .79f) * dir : 0;
            return aligned(p.prepared, p, a.prepared, b.prepared, a.gap, dy)
                    && aligned(p.raw, p, a.raw, b.raw, a.gap, dy);
        }

        if (p.raw == p.prepared)
            return a.note.stemDirection() == b.note.stemDirection()
                    && stripe(p.raw, p, a.prepared, b.prepared, a.gap);
        if (a.note.beamCount() == 2) {
            int direction = a.note.stemDirection();
            if (direction == 0 || b.note.stemDirection() != direction) return false;
            int dy = Math.round(a.gap * .79f) * direction;
            if (!stripe(p.prepared, p, new Tip(a.prepared.x, a.prepared.y + dy),
                        new Tip(b.prepared.x, b.prepared.y + dy), a.gap)
                    || !stripe(p.raw, p, new Tip(a.raw.x, a.raw.y + dy),
                        new Tip(b.raw.x, b.raw.y + dy), a.gap)) return false;
        }
        return stripe(p.prepared, p, a.prepared, b.prepared, a.gap)
                && stripe(p.raw, p, a.raw, b.raw, a.gap);
    }

    private static boolean aligned(byte[] ink, Planes p, Tip a, Tip b, float gap, int dy) {
        int dx = b.x - a.x;
        if (dx < 1.08f * gap || dx > 8 * gap || Math.abs(b.y - a.y) > .45f * dx) return false;
        // A worn tip or a staff line can move the apparent end of a stem.
        // Translate both endpoints together, preserving the observed slope.
        int drift = Math.round(.55f * gap);
        for (int step = 0; step <= 2 * drift; step++) {
            int d = (step & 1) == 0 ? step / 2 : -(step + 1) / 2;
            if (!stripe(ink, p, a, b, gap, d)) continue;
            if (dy == 0) return true;
            int slack = Math.round(.11f * gap);
            for (int e = dy - slack; e <= dy + slack; e++)
                if (stripe(ink, p, a, b, gap, d + e)) return true;
        }
        return false;
    }

    private static boolean stripe(byte[] ink, Planes p, Tip a, Tip b, float gap) {
        int dx = b.x - a.x;
        return dx >= 1.25f * gap && dx <= 6 * gap && Math.abs(b.y - a.y) <= .45f * dx
                && stripe(ink, p, a, b, gap, 0);
    }

    private static boolean stripe(byte[] ink, Planes p, Tip a, Tip b, float gap, int offset) {
        int dx = b.x - a.x;
        int pad = Math.round(gap * .2f), thick = Math.round(gap * .13f);
        int misses = (dx - 2 * pad) / 10;
        for (int i = pad; i < dx - pad; i++) {
            int y = Math.round(a.y + offset + i * (b.y - a.y) / (float) dx);
            if (y < thick || y >= p.height - thick) return false;
            int j = y * p.width + a.x + i;
            if ((ink[j] & 255) < 170 && (ink[j - thick * p.width] & 255) < 170
                    && (ink[j + thick * p.width] & 255) < 170) continue;
            if (--misses < 0) return false;
        }
        return true;
    }

    private static ScorePageInterpretation slurredTriplets(ScorePageInterpretation score,
            Planes p, List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs == null || score.meterChanges().isEmpty() || score.notes().size() > 4096) return score;
        var notes = score.notes();
        var bars = new java.util.LinkedHashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++)
            bars.computeIfAbsent(notes.get(i).measureIndex(), ignored -> new ArrayList<>()).add(i);
        for (var entry : bars.entrySet()) {
            int m = entry.getKey();
            if (m < 0 || m >= score.measures().size() || entry.getValue().size() < 7
                    || score.measures().get(m).cadenceQuarterBeats() != 0 || m == 0 && score.openingPickup())
                continue;
            int beats = m == 0 && WrittenThreeBeatSpans.unmeteredOpening(score) ? 3 : 0;
            for (var change : score.meterChanges()) {
                if (change.measureIndex() > m) break;
                beats = change.denominator() == 4 ? change.numerator() : 0;
            }
            if (beats < 2 || beats > 4 || entry.getValue().stream().anyMatch(i -> notes.get(i).staffCount() != 2))
                continue;
            var upper = new ArrayList<Integer>();
            var lower = new ArrayList<Integer>();
            for (int i : entry.getValue()) (notes.get(i).staffIndex() == 0 ? upper : lower).add(i);
            var run = WrittenThreeBeatSpans.finalChords(notes, upper, lower, 1, beats);
            if (run.isEmpty()) run = WrittenThreeBeatSpans.finalChords(notes, lower, upper, 1, beats);
            if (!run.isEmpty()) score = slurredTriplet(score, p, staffs, run);
        }
        return score;
    }

    private static ScorePageInterpretation slurredTriplet(ScorePageInterpretation score,
            Planes p, List<PlayingTechniqueDetector.Staff> staffs, List<List<Integer>> run) {
        var notes = score.notes();
        var first = notes.get(run.get(0).get(0));
        var bar = score.measures().get(first.measureIndex());
        float gap = 0;
        for (var staff : staffs) {
            if (staff.count() != first.staffCount() || staff.index() != first.staffIndex()) continue;
            float residual = first.pageY() * p.height - staff.bottom() + first.staffStep() * staff.gap() * .5f;
            if (Math.abs(residual) > staff.gap() * .75f) continue;
            if (gap != 0) return score;
            gap = staff.gap();
        }
        if (gap < 8 || gap > 30) return score;
        var columns = new ArrayList<ScoreBeamSource.Column>();
        BeamStem prior = null;
        float[] x = new float[3];
        float top = p.height;
        for (int index = 0; index < run.size(); index++) {
            var chord = run.get(index);
            var stem = beamStem(score, p, Set.of(), chord, 0, chord.size(), gap, bar, false);
            if (stem == null || prior != null && (!samePage(prior.column, stem.column)
                    || !stripe(p.prepared, p, prior.prepared, stem.prepared, gap)
                    || !stripe(p.raw, p, prior.raw, stem.raw, gap))) return score;
            for (int i : chord) top = Math.min(top, notes.get(i).pageY() * p.height);
            x[index] = (bar.left() + (bar.right() - bar.left())
                    * notes.get(chord.get(0)).positionInMeasure()) * p.width;
            columns.add(stem.column);
            prior = stem;
        }
        if (Math.abs((x[0] + x[2]) * .5f - x[1]) > gap * .4f
                || !CurledTupletThree.belowCurve(p.raw, p.width, p.height, x[1], top, gap)
                || !CurledTupletThree.belowCurve(p.prepared, p.width, p.height, x[1], top, gap))
            return score;
        var source = score.beamSource();
        var owners = new HashSet<ScoreBeamSource.Anchor>();
        for (var column : columns)
            for (var member : column.members()) if (!owners.add(member)) return score;
        long mapped = source.noteOrigins().stream().filter(o -> o.isPresent() && owners.contains(o.get())).count();
        if (mapped != owners.size()) return score;
        for (var detached : source.detachedColumns())
            if (detached.members().stream().anyMatch(owners::contains)) return score;
        var groups = new ArrayList<>(source.groups());
        int match = -1;
        for (int i = 0; i < groups.size(); i++) {
            var g = groups.get(i);
            if (g.columns().stream().flatMap(c -> c.members().stream()).noneMatch(owners::contains)) continue;
            if (match >= 0 || !g.hooks().isEmpty() || g.tupletMark() != null
                    || g.bridges().stream().anyMatch(mask -> mask != 1)
                    || Collections.indexOfSubList(columns, g.columns()) < 0) return score;
            match = i;
        }
        if (match < 0) return score;
        groups.set(match, new ScoreBeamSource.Group(groups.get(match).id(), columns,
                List.of(1, 1), List.of(), ScoreBeamSource.TupletMark.NUMBERED));
        var revised = new ArrayList<>(notes);
        for (var chord : run)
            for (int index : chord) revised.set(index, notes.get(index).withTupletRatio(3, 2));
        return score.withNotes(revised, java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                .withBeamSource(new ScoreBeamSource(groups, source.detachedColumns(), source.noteOrigins()))
                .withClockContextSource(score.clockContextSource());
    }

    // A short flag on a stacked chord can blend with the next rest. Require
    // complete, ordered rest evidence for every gap in the same staff.
    static ScorePageInterpretation closeFlaggedOctaves(ScorePageInterpretation score) {
        if (score.meterChanges().isEmpty() || score.rests().size() < 2) return score;
        record Lane(int bar, int staff) {}
        var rests = new HashMap<Lane, List<ScoreRestEvent>>();
        for (var r : score.rests()) {
            if (r.staffCount() == 2)
                rests.computeIfAbsent(new Lane(r.measureIndex(), r.staffIndex()), k -> new ArrayList<>()).add(r);
        }
        var candidates = new HashMap<Lane, List<Integer>>();
        for (var entry : rests.entrySet()) {
            if (entry.getValue().size() >= 2 && entry.getValue().get(0).durationBeats() == .25)
                candidates.put(entry.getKey(), new ArrayList<>());
        }
        if (candidates.isEmpty()) return score;
        var notes = score.notes();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            var ids = candidates.get(new Lane(n.measureIndex(), n.staffIndex()));
            if (ids != null) ids.add(i);
        }
        var meter = new ScoreMeterMap(4, score.meterChanges());
        var changed = new HashSet<Integer>();
        var connected = new HashSet<Integer>();
        for (var group : score.beamSource().resolve().groups())
            for (var column : group.columns()) connected.addAll(column.owners());
        var revised = new ArrayList<>(notes);
        for (var entry : candidates.entrySet()) {
            var lane = entry.getKey();
            var ids = entry.getValue();
            var silence = rests.get(lane);
            if (lane.bar() < score.meterChanges().get(0).measureIndex() || lane.bar() >= score.measures().size()
                    || lane.bar() == 0 && score.openingPickup() || ids.isEmpty() || ids.size() % 2 != 0) continue;
            int count = ids.size() / 2;
            if (count != 1 && (count < 3 || count != silence.size())) continue;
            double sum = count * .25;
            float last = 0;
            boolean valid = true;
            for (var r : silence) {
                if (r.kind() != ScoreRestEvent.Kind.LITERAL || r.positionInMeasure() <= last
                        || count > 1 && r.durationBeats() != .25) valid = false;
                last = r.positionInMeasure();
                sum += r.durationBeats();
            }
            if (!valid || sum != meter.quarterBeatsInMeasure(lane.bar())) continue;
            int strong = 0;
            for (int i = 0; i < count; i++) {
                var a = notes.get(ids.get(i * 2));
                var b = notes.get(ids.get(i * 2 + 1));
                float x = a.positionInMeasure();
                int direction = a.stemDirection() + b.stemDirection();
                if (Math.abs(a.staffStep() - b.staffStep()) != 7 || direction == 0
                        || Math.abs(x - b.positionInMeasure()) > .018f
                        || (i == 0 ? x > .13f : x <= silence.get(i - 1).positionInMeasure() + .02f)
                        || x >= silence.get(i).positionInMeasure() - .02f
                        || Math.abs(x - i / (float) count) > .13f) valid = false;
                if (a.beamCount() == 2 || b.beamCount() == 2
                        || a.beamCount() + b.beamCount() == 4) strong++;
            }
            for (int id : ids) {
                var n = notes.get(id);
                if (connected.contains(id) || n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam()
                        || n.beamCount() < 1 || n.beamCount() > 3 || n.augmentationDots() > 1
                        || n.tupletDivisor() != 1 || (n.articulations() & NoteOrnament.GRACE) != 0
                        || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || score.clockContextSource().ownsNote(id))
                    valid = false;
            }
            if (!valid || strong * 2 <= count) continue;
            for (int id : ids) {
                var n = notes.get(id);
                if (n.beamCount() == 2 && n.augmentationDots() == 0) continue;
                changed.add(id);
                revised.set(id, n.withBeamDotsAndStem(2, 0, n.stemDirection(), 0));
            }
        }
        return changed.isEmpty() ? score
                : score.withNotes(revised, java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                        .withBeamSource(score.beamSource())
                        .withClockContextSource(score.clockContextSource().withoutNoteObservations(changed));
    }
}
