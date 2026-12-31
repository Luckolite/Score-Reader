// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

/** Recovers two complete sixteenth voices when each printed shaft owns its own double rail. */
final class ParallelSixteenthBeams {
    private static final int COLUMNS = 16;
    private static final int BEAM_SIZE = 4;
    private static final List<Integer> BRIDGES = List.of(3, 3, 3);

    private ParallelSixteenthBeams() {}

    private record StaffBar(int staff, int measure) {}
    private record Voices(List<Integer> up, List<Integer> down) {}

    private static List<Voices> candidates(ScorePageInterpretation score) {
        if (score.notes().size() < 2 * COLUMNS) return List.of();
        var byStaff = new HashMap<StaffBar, List<Integer>>();
        var notes = score.notes();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() < 0 || n.measureIndex() >= score.measures().size()) continue;
            byStaff.computeIfAbsent(new StaffBar(n.staffIndex(), n.measureIndex()),
                    unused -> new ArrayList<>()).add(i);
        }
        for (var rest : score.rests())
            byStaff.remove(new StaffBar(rest.staffIndex(), rest.measureIndex()));

        var result = new ArrayList<Voices>();
        for (var lane : byStaff.values()) {
            if (lane.size() != 2 * COLUMNS) continue;
            int clef = notes.get(lane.get(0)).clefBottomDiatonic();
            if (lane.stream().map(notes::get).anyMatch(n -> n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.stemDirection() == 0
                    || n.beamCount() != 2 || n.augmentationDots() != 0 || n.tupletDivisor() != 1
                    || n.crossStaffBeam() || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || n.clefBottomDiatonic() != clef || (n.articulations() & NoteOrnament.GRACE) != 0
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0)) continue;
            var order = Comparator.<Integer>comparingDouble(i -> notes.get(i).positionInMeasure());
            var up = lane.stream().filter(i -> notes.get(i).stemDirection() > 0).sorted(order).toList();
            var down = lane.stream().filter(i -> notes.get(i).stemDirection() < 0).sorted(order).toList();
            if (up.size() == COLUMNS && down.size() == COLUMNS && evenlyPaired(notes, up, down))
                result.add(new Voices(up, down));
        }
        result.sort(Comparator.comparingInt(voice -> voice.up().get(0)));
        return result;
    }

    private static boolean evenlyPaired(List<ScoreNoteEvent> notes, List<Integer> up, List<Integer> down) {
        float first = notes.get(up.get(0)).positionInMeasure();
        float last = notes.get(up.get(COLUMNS - 1)).positionInMeasure();
        float delta = (last - first) / (COLUMNS - 1);
        if (delta < .045f || first > 1.3f * delta || 1 - last > 1.3f * delta) return false;
        float previous = first - delta;
        for (int i = 0; i < COLUMNS; i++) {
            float x = notes.get(up.get(i)).positionInMeasure();
            float y = notes.get(down.get(i)).positionInMeasure();
            if (Math.abs(x - y) > .40f * delta || x - previous < .62f * delta
                    || x - previous > 1.45f * delta) return false;
            previous = x;
        }
        return true;
    }

    static ScorePageInterpretation capture(ScorePageInterpretation score, byte[] gray, byte[] raw,
            int width, int height) {
        if (gray == null || raw == null || width < 1 || height < 1
                || gray.length != (long) width * height || raw.length != gray.length) return score;
        var source = score.beamSource();
        for (var voices : candidates(score)) {
            var notes = score.notes();
            int page = source.noteOrigins().get(voices.up().get(0))
                    .map(ScoreBeamSource.Anchor::pageIndex).orElse(-1);
            if (page < 0) continue;
            var bar = score.measures().get(notes.get(voices.up().get(0)).measureIndex());
            float gap = pitchGap(notes, voices, height);
            if (gap < 8 || gap > 32
                    || !printedRuns(notes, bar, voices.up(), 1, gap, raw, width, height)
                    || !printedRuns(notes, bar, voices.down(), -1, gap, raw, width, height)
                    || !printedRuns(notes, bar, voices.up(), 1, gap, gray, width, height)
                    || !printedRuns(notes, bar, voices.down(), -1, gap, gray, width, height)) continue;
            source = completeGroups(source, notes.size(), voices, page);
        }
        source = chordRuns(score, source, gray, raw, width, height);
        return measuredStacks(source == score.beamSource() ? score : score.withBeamSource(source),
                gray, raw, width, height);
    }

    // In a single voice the rail belongs to the whole chord. Wide leaps can
    // make the shaft from the far head much longer than a normal stem. Locate
    // the rails from the nearest heads, then trace back to the farthest head.
    private record Stack(List<Integer> ids, int x, int top, int bottom) {}

    private static ScoreBeamSource chordRuns(ScorePageInterpretation score, ScoreBeamSource source,
            byte[] gray, byte[] raw, int width, int height) {
        var notes = score.notes();
        if (gray == raw || notes.size() < 16 || notes.size() > 4096
                || source.noteOrigins().size() != notes.size()) return source;
        boolean missing = false;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() == 1 && n.beamCount() == 2 && n.stemDirection() == -1
                    && source.noteOrigins().get(i).isEmpty()) {
                missing = true;
                break;
            }
        }
        if (!missing) return source;
        int page = -1;
        var reverse = new HashMap<ScoreBeamSource.Anchor, Integer>();
        for (int i = 0; i < notes.size(); i++) {
            var a = source.noteOrigins().get(i).orElse(null);
            if (a == null) continue;
            if (reverse.put(a, i) != null || page >= 0 && page != a.pageIndex()) return source;
            page = a.pageIndex();
        }
        if (page < 0) return source;
        var bars = new java.util.LinkedHashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++)
            bars.computeIfAbsent(notes.get(i).measureIndex(), unused -> new ArrayList<>()).add(i);
        for (var rest : score.rests()) bars.remove(rest.measureIndex());
        for (var entry : bars.entrySet()) {
            var ids = entry.getValue();
            if (ids.size() != 16 && ids.size() != 20 || entry.getKey() < 0
                    || entry.getKey() >= score.measures().size()
                    || ids.stream().allMatch(i -> score.beamSource().noteOrigins().get(i).isPresent())) continue;
            var bar = score.measures().get(entry.getKey());
            float gap = (bar.bottom() - bar.top()) * height / 8.2f;
            if (!(gap >= 9 && gap <= 30)) continue;
            int length = ids.size() == 20 ? 6 : 4;
            var columns = stacks(notes, ids, bar, width, height, gap, length);
            if (columns.size() != 2 * length) continue;
            for (var plane : List.of(gray, raw)) {
                if (!pairedRails(columns, plane, width, height, gap, length)) {
                    columns = List.of();
                    break;
                }
            }
            if (columns.isEmpty()) continue;
            source = projectChords(source, page, columns, length, reverse);
        }
        return source;
    }

    private static List<Stack> stacks(List<ScoreNoteEvent> notes, List<Integer> ids, MeasureRegion bar,
            int width, int height, float gap, int length) {
        var columns = new ArrayList<Stack>();
        ids.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
        for (int id : ids) {
            var n = notes.get(id);
            if (n.staffCount() != 1 || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam()
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.stemDirection() != -1
                    || n.beamCount() != 2 || n.augmentationDots() != 0 || n.leadingRestBeats() != 0
                    || n.followingRestBeats() != 0 || (n.articulations() & NoteOrnament.GRACE) != 0
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0
                    || n.tupletDivisor() != (length == 6 ? 3 : 1)
                    || length == 6 && n.tupletNormalNotes() != 2) return List.of();
            int x = Math.round(width * (bar.left() + (bar.right() - bar.left()) * n.positionInMeasure()));
            int y = Math.round(height * n.pageY());
            if (x < gap || x >= width - gap || y < 0 || y >= height) return List.of();
            int i = columns.size() - 1;
            if (i < 0 || x - columns.get(i).x() >= 1.6f * gap) {
                if (i >= 0 && x - columns.get(i).x() > 4 * gap) return List.of();
                columns.add(new Stack(List.of(id), x, y, y));
            } else {
                var c = columns.get(i);
                if (x - c.x() > .25f * gap || c.ids().size() != 1 || Math.abs(y - c.top()) < .75f * gap)
                    return List.of();
                columns.set(i, new Stack(List.of(c.ids().get(0), id), c.x(),
                        Math.min(y, c.top()), Math.max(y, c.top())));
            }
        }
        return columns;
    }

    private static boolean pairedRails(List<Stack> columns, byte[] ink, int w, int h, float gap, int len) {
        int offset = Math.round(gap * .55f);
        int sep = Math.round(gap * .37f);
        int split = (columns.get(len - 1).x() + columns.get(len).x()) / 2 - offset;
        for (int start : new int[]{0, len}) {
            var run = columns.subList(start, start + len);
            int nearest = 0, chords = 0;
            for (var c : run) {
                nearest = Math.max(nearest, c.bottom());
                if (c.ids().size() == 2) chords++;
            }
            if (chords < 3) return false;
            int a = (run.get(0).x() + run.get(1).x()) / 2 - offset;
            int b = (run.get(len - 2).x() + run.get(len - 1).x()) / 2 - offset;
            int first = railSlit(ink, w, h, a, nearest, gap, sep);
            int last = railSlit(ink, w, h, b, nearest, gap, sep);
            if (first < 0 || last < 0 || Math.abs(last - first) > .24f * (b - a)) return false;
            float slope = (last - first) / (float) (b - a);
            for (int i = 0; i < len; i++) {
                var c = run.get(i);
                int x = c.x() - offset;
                int y = Math.round(first + slope * (x - a));
                if (y < c.bottom() + 1.35f * gap || y >= h - gap || y - c.top() > 16 * gap) return false;
                boolean connected = false;
                for (int k = x - Math.round(.18f * gap); k <= x + Math.round(.18f * gap); k++) {
                    int missed = 0;
                    for (int row = c.top(); row < y - sep; row++) {
                        if ((ink[row * w + k] & 255) > 200 && ++missed > .25f * gap) break;
                    }
                    if (missed <= .25f * gap) connected = true;
                }
                if (!connected) return false;
                if (i == len - 1) break;
                int end = run.get(i + 1).x() - offset;
                boolean interrupted = len == 6 && i == 2;
                for (int p = x + sep; p <= end - sep; p++) {
                    int mid = Math.round(first + slope * (p - a));
                    int lower = ink[(mid + sep) * w + p] & 255;
                    int upper = ink[(mid - sep) * w + p] & 255;
                    if (lower > 140 || (interrupted ? upper < 170 : upper > 140)) return false;
                    if (!interrupted && p == (x + end) / 2
                            && (ink[mid * w + p] & 255) < Math.max(lower, upper) + 34) return false;
                }
            }
            // Require a break in the primary at both predicted inclinations.
            // A crossing staff line can darken a single row, unlike a full rail.
            int edge = Math.round(first + slope * (split - a)) + sep;
            int radius = Math.round(.2f * gap), darkRows = 0;
            if (edge - radius < 0 || edge + radius >= h) return false;
            for (int y = edge - radius; y <= edge + radius; y++)
                if ((ink[y * w + split] & 255) < 155) darkRows++;
            if (darkRows > radius) return false;
        }
        return true;
    }

    private static int railSlit(byte[] ink, int w, int h, int x, int nearest, float gap, int sep) {
        int best = -1, contrast = 40;
        for (int y = nearest + Math.round(1.4f * gap); y <= nearest + 6 * gap && y < h - gap; y++) {
            int p = y * w + x;
            int dark = Math.max(ink[p - sep * w] & 255, ink[p + sep * w] & 255);
            int delta = (ink[p] & 255) - dark;
            if (dark < 95 && delta > contrast) {
                best = y;
                contrast = delta;
            }
        }
        return best;
    }

    private static ScoreBeamSource projectChords(ScoreBeamSource source, int page, List<Stack> stacks,
            int len, HashMap<ScoreBeamSource.Anchor, Integer> reverse) {
        return projectChords(source,page,stacks,len,reverse,null);
    }

    private static ScoreBeamSource projectChords(ScoreBeamSource source, int page, List<Stack> stacks,
            int len, HashMap<ScoreBeamSource.Anchor, Integer> reverse, List<Integer> pattern) {
        var slots = new HashMap<Integer, Integer>();
        for (int j = 0; j < stacks.size(); j++)
            for (int owner : stacks.get(j).ids()) slots.put(owner, j);
        for (var c : source.detachedColumns())
            for (var a : c.members()) if (slots.containsKey(reverse.get(a))) return source;
        boolean measured = stacks.size() == len;
        var bridges = pattern != null ? pattern : len == 3 ? List.of(3, 3) : len == 4 ? BRIDGES : List.of(3, 3, 1, 3, 3);
        var kept = new ArrayList<ScoreBeamSource.Group>();
        for (var g : source.groups()) {
            int first = -1;
            boolean outside = false;
            for (int i = 0; i < g.columns().size(); i++) {
                for (var a : g.columns().get(i).members()) {
                    Integer slot = slots.get(reverse.get(a));
                    if (slot == null) outside = true;
                    else {
                        if (i == 0 && first < 0) first = slot;
                        if (first < 0 || slot != first + i || slot / len != first / len) return source;
                    }
                }
            }
            if (first < 0) kept.add(g);
            else if (outside || !g.hooks().isEmpty() || g.tupletMark() != null
                    || !measured && !g.bridges().equals(bridges.subList(first % len, first % len + g.bridges().size())))
                return source;
        }
        var recovered = new ArrayList<ScoreBeamSource.Group>();
        for (int start = 0; start < stacks.size(); start += len) {
            var columns = stacks.subList(start, start + len).stream()
                    .map(c -> new ScoreBeamSource.Column(c.ids().stream()
                            .map(i -> new ScoreBeamSource.Anchor(page, i)).toList())).toList();
            recovered.add(new ScoreBeamSource.Group("stacked-sixteenths:" + page + ":"
                    + stacks.get(start).ids().get(0), columns, bridges, List.of()));
        }
        var retained = new ScoreBeamSource(kept, source.detachedColumns(), source.noteOrigins());
        var merged = PrintedBeamSource.supplement(retained,
                ScoreBeamSource.capture(page, source.noteOrigins().size(), recovered, List.of()), page);
        return merged.groups().size() == kept.size() + recovered.size() ? merged : source;
    }


    // A leap between octaves can put one end of the stem well beyond
    // the normal head-to-rail search. Locate the rails from the nearer
    // heads and then require a continuous shaft to the far end of each
    // chord. A meter boundary suggests a group but never proves a split.
    private static ScorePageInterpretation measuredStacks(ScorePageInterpretation score,
            byte[] gray, byte[] raw, int w, int h) {
        var source = score.beamSource();
        var notes = score.notes();
        if (gray == raw || notes.size() < 7 || notes.size() > 4096
                || source.noteOrigins().size() != notes.size() || score.meterChanges().isEmpty()) return score;
        var meter = new ScoreMeterMap(4, score.meterChanges());
        var lanes = new java.util.LinkedHashMap<StaffBar, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() == 2 && n.measureIndex() >= 0 && n.measureIndex() < score.measures().size())
                lanes.computeIfAbsent(new StaffBar(n.staffIndex(), n.measureIndex()), k -> new ArrayList<>()).add(i);
        }
        if (lanes.isEmpty()) return score;
        int page = -1;
        var reverse = new HashMap<ScoreBeamSource.Anchor, Integer>();
        for (int i = 0; i < notes.size(); i++) {
            var a = source.noteOrigins().get(i).orElse(null);
            if (a == null) continue;
            if (reverse.put(a, i) != null || page >= 0 && page != a.pageIndex()) return score;
            page = a.pageIndex();
        }
        if (page < 0) return score;
        var changed = new HashSet<Integer>();
        ArrayList<ScoreNoteEvent> revised = null;
        for (var entry : lanes.entrySet()) {
            var ids = entry.getValue();
            int m = entry.getKey().measure();
            if (ids.size() < 7 || ids.size() > 48) continue;
            ids.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var bar = score.measures().get(m);
            var high = notes.get(ids.get(0));
            var low = high;
            for (int id : ids) {
                var n = notes.get(id);
                if (n.staffStep() > high.staffStep()) high = n;
                if (n.staffStep() < low.staffStep()) low = n;
            }
            int steps = high.staffStep() - low.staffStep();
            float gap = 2 * (low.pageY() - high.pageY()) * h / steps;
            if (steps < 7 || !(gap >= 12 && gap <= 28)) continue;
            var columns = stackedAttacks(notes, ids, bar, gap, w, h, false);
            // When the lane mixes values, require a complete undotted
            // partition with independent physical confirmation of each beam.
            if (columns.isEmpty() && ids.size() <= 24
                    && ids.stream().anyMatch(i -> notes.get(i).augmentationDots()>0)
                    && ids.stream().noneMatch(score.clockContextSource()::ownsNote)
                    && score.rests().stream().noneMatch(r -> r.measureIndex()==m && r.staffIndex()==entry.getKey().staff())) {
                var mixed = stackedAttacks(notes,ids,bar,gap,w,h,true);
                var patterns = mixedBeats(notes, mixed, meter.quarterBeatsInMeasure(m));
                if (patterns.isEmpty()) continue;
                var merged = source;
                boolean valid = true;
                for (var beat : patterns) {
                    int start = beat.start(), end = start + beat.beams().size();
                    if (!mixedRail(gray,w,h,mixed,start,end-1,beat.dir(),gap,end-start>2)
                            || !mixedRail(raw,w,h,mixed,start,end-1,beat.dir(),gap,end-start>2)) {
                        valid=false;
                        break;
                    }
                    var bridges = switch(end-start) {
                        case 2 -> List.of(1);
                        case 3 -> List.of(1,3);
                        default -> BRIDGES;
                    };
                    var joined = projectChords(merged,page,mixed.subList(start,end),end-start,reverse,bridges);
                    if (joined == merged) {
                        valid=false;
                        break;
                    }
                    merged=joined;
                }
                if (!valid) continue;
                if (revised==null) revised=new ArrayList<>(notes);
                for (var beat : patterns) {
                    for (int j=0;j<beat.beams().size();j++) {
                        for (int id:mixed.get(beat.start()+j).ids()) {
                            revised.set(id,notes.get(id).withBeamDotsAndStem(beat.beams().get(j),0,beat.dir(),0));
                            changed.add(id);
                        }
                    }
                }
                source=merged;
                continue;
            }




            boolean pickup = notes.get(ids.get(0)).leadingRestBeats() == .25;
            int beats = (int) meter.quarterBeatsInMeasure(m);
            if (beats < 2 || beats > 4 || beats != meter.quarterBeatsInMeasure(m)) continue;
            int count = beats * 4 - (pickup ? 1 : 0);
            if (columns.size() == count - 3 && pickup && columns.size() >= 8
                    && notes.get(ids.get(ids.size() - 1)).followingRestBeats() > 0) count -= 4;
            else if (columns.size() != count) continue;
            int proved = 0;
            for (int start = 0, len = pickup ? 3 : 4; start < count; start += len, len = 4) {
                var packet = columns.subList(start, start + len);
                int direction = 0;
                boolean mixed = false;
                for (var c : packet) for (int id : c.ids()) {
                    int stem = notes.get(id).stemDirection();
                    if (stem == 0) continue;
                    if (direction != 0 && stem != direction) mixed = true;
                    direction = stem;
                }
                if (mixed || direction == 0
                        || !tracedRails(columns, start, len, gray, w, h, gap, direction)
                        || !tracedRails(columns, start, len, raw, w, h, gap, direction)) continue;
                var merged = projectChords(source, page, packet, len, reverse);
                if (merged == source) continue;
                source = merged;
                proved += len;
                for (var c : packet) for (int id : c.ids()) {
                    var n = notes.get(id);
                    if (n.beamCount() == 2 && n.stemDirection() == direction) continue;
                    if (revised == null) revised = new ArrayList<>(notes);
                    revised.set(id, n.withBeamAndStem(2, direction, 0));
                    changed.add(id);
                }
            }
            // A single dotted chord tone cannot extend independently on
            // a shared shaft when the measured lane already fills the bar.
            if (proved == count && columns.size() == count
                    && ids.stream().mapToInt(i -> notes.get(i).augmentationDots()).sum() == 1) {
                for (var c : columns) if (c.ids().size() >= 2) for (int id : c.ids()) {
                    if (notes.get(id).augmentationDots() != 1) continue;
                    if (revised == null) revised = new ArrayList<>(notes);
                    var n = revised.get(id);
                    revised.set(id, n.withBeamDotsAndStem(2, 0, n.stemDirection()));
                    changed.add(id);
                }
            }
        }
        if (revised != null) score = score.withNotes(revised,
                java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource().withoutNoteObservations(changed));
        return source == score.beamSource() ? score : score.withBeamSource(source);
    }

    private static List<Stack> stackedAttacks(List<ScoreNoteEvent> notes, List<Integer> ids,
            MeasureRegion bar, float gap, int w, int h, boolean mixed) {
        var out = new ArrayList<Stack>();
        for (int id : ids) {
            var n = notes.get(id);
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam() || n.tupletDivisor() != 1
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.beamCount() > 2
                    || n.unbeamedDurationBeats() > 1 || (n.articulations() & NoteOrnament.GRACE) != 0
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0) return List.of();
            int x = Math.round(w * (bar.left() + (bar.right() - bar.left()) * n.positionInMeasure()));
            int y = Math.round(h * n.pageY());
            if (x < gap || x >= w - gap || y < gap || y >= h - gap) return List.of();
            var last = out.isEmpty() ? null : out.get(out.size() - 1);
            if (last == null || x - last.x() >= 1.5f * gap) {
                if (last != null && x - last.x() > (mixed ? 7f : 4.5f) * gap) return List.of();
                out.add(new Stack(new ArrayList<>(List.of(id)), x, y, y));
            } else {
                if (x - last.x() > .24f * gap || last.ids().size() >= 3) return List.of();
                for (int other : last.ids())
                    if (Math.abs(notes.get(other).pageY() * h - y) < (mixed ? .34f : .67f) * gap) return List.of();
                last.ids().add(id);
                out.set(out.size() - 1, new Stack(last.ids(), last.x(),
                        Math.min(last.top(), y), Math.max(last.bottom(), y)));
            }
        }
        return out;
    }

    private static boolean tracedRails(List<Stack> columns, int start, int len,
            byte[] ink, int w, int h, float gap, int sign) {
        int offset = sign * Math.round(.55f * gap), sep = Math.round(.37f * gap);
        int x0 = 0, y0 = 0, x1 = 0, y1 = 0;
        for (int j : new int[]{start, start + len - 2}) {
            var a = columns.get(j);
            var b = columns.get(j + 1);
            int x = (a.x() + b.x()) / 2 + offset;
            int near = sign > 0 ? Math.min(a.top(), b.top()) : Math.max(a.bottom(), b.bottom());
            int y = -1, contrast = 25;
            for (int delta = Math.round(1.3f * gap); delta < 12 * gap; delta++) {
                int row = near - sign * delta;
                if (row < gap || row >= h - gap) break;
                int p = row * w + x;
                int dark = Math.max(ink[p - sep * w] & 255, ink[p + sep * w] & 255);
                int value = (ink[p] & 255) - dark;
                if (dark < 125 && value > contrast) {
                    y = row;
                    contrast = value;
                }
            }
            if (y < 0) return false;
            if (j == start) { x0 = x; y0 = y; }
            else { x1 = x; y1 = y; }
        }
        float slope = (y1 - y0) / (float) (x1 - x0);
        if (!(Math.abs(slope) <= .32f)) return false;
        for (int j = start; j < start + len; j++) {
            var c = columns.get(j);
            int x = c.x() + offset;
            int y = Math.round(y0 + slope * (x - x0));
            int far = sign > 0 ? c.bottom() : c.top();
            int near = sign > 0 ? c.top() : c.bottom();
            if (y < gap || y >= h - gap || sign * (near - y) < 1.15f * gap
                    || sign * (far - y) > 16 * gap) return false;
            int radius = Math.round(.23f * gap);
            boolean linked = false;
            for (int k = x - radius; k <= x + radius && !linked; k++) {
                int missed = 0;
                for (int v = Math.min(y, far); v < Math.max(y, far); v++)
                    if ((ink[v * w + k] & 255) > 218 && ++missed > .5f * gap) break;
                linked = missed <= .5f * gap;
            }
            if (!linked) return false;
            if (j == start + len - 1) break;
            int end = columns.get(j + 1).x() + offset;
            int gaps = 0, filled = 0;
            for (int u = x + sep; u <= end - sep; u++) {
                int p = Math.round(y0 + slope * (u - x0)) * w + u;
                int dark = Math.max(ink[p - sep * w] & 255, ink[p + sep * w] & 255);
                if (dark > 155) gaps++;
                if ((ink[p] & 255) - dark < 18) filled++;
            }
            if (gaps > .15f * gap || filled > .60f * (end - x - 2 * sep)) return false;
        }
        for (int j : new int[]{start, start + len}) {
            if (j == 0 || j == columns.size()) continue;
            int x = (columns.get(j - 1).x() + columns.get(j).x()) / 2 + offset;
            int edge = Math.round(y0 + slope * (x - x0)) - sign * sep;
            int radius = Math.round(.22f * gap), dark = 0;
            if (edge - radius < 0 || edge + radius >= h) return false;
            for (int v = edge - radius; v <= edge + radius; v++)
                if ((ink[v * w + x] & 255) < 145) dark++;
            if (dark > radius) return false;
        }
        return true;
    }

    private static float pitchGap(List<ScoreNoteEvent> notes, Voices voices, int height) {
        var samples = new float[COLUMNS];
        int count = 0;
        for (int i = 0; i < COLUMNS; i++) {
            var up = notes.get(voices.up().get(i));
            var down = notes.get(voices.down().get(i));
            if (up.staffStep() == down.staffStep()) continue;
            samples[count++] = 2 * height * (down.pageY() - up.pageY()) / (up.staffStep() - down.staffStep());
        }
        if (count < 4) return 0;
        Arrays.sort(samples, 0, count);
        return samples[count / 2];
    }

    private static boolean printedRuns(List<ScoreNoteEvent> notes, MeasureRegion bar, List<Integer> owners,
            int direction, float gap, byte[] plane, int width, int height) {
        float barWidth = (bar.right() - bar.left()) * width;
        if (barWidth <= 0) return false;
        var stems = new PairedTremoloInk.Stem[COLUMNS];
        for (int i = 0; i < COLUMNS; i++) {
            var n = notes.get(owners.get(i));
            var stem = OpposedSixteenthVoice.sourceStem(n, bar, plane, width, height, gap, direction);
            // In a close vertical pair a displaced head may share its neighbor's rhythmic x.
            if (stem == null) {
                float offset = 1.1f * gap / barWidth;
                var displaced = n.withPositionInMeasure(n.positionInMeasure() - direction * offset);
                stem = OpposedSixteenthVoice.sourceStem(displaced, bar, plane, width, height, gap, direction);
            }
            if (stem == null) {
                float offset = .58f * gap / barWidth;
                var displaced = n.withPositionInMeasure(n.positionInMeasure() - direction * offset);
                stem = OpposedSixteenthVoice.sourceStem(displaced, bar, plane, width, height, gap, direction);
            }
            if (stem == null || i > 0 && stem.x() - stems[i - 1].x() < gap) return false;
            stems[i] = stem;
        }
        for (int first = 0; first < COLUMNS; first += BEAM_SIZE) {
            int last = first + BEAM_SIZE - 1;
            if (!OpposedSixteenthVoice.doubleRails(
                    plane, width, height, gap, direction, stems, first, last, 3, .24f, 160)
                    && !trimmedQuartet(plane, width, height, gap, direction, stems, first, last, true)
                    && !trimmedQuartet(plane, width, height, gap, direction, stems, first, last, false))
                return false;
            if (first > 0 && !breakAfter(stems[first - 1], stems[first], gap, direction, plane, width, height))
                return false;
        }
        return true;
    }

    /** Use the other three observed caps when an end shaft runs into adjacent ink. */
    private static boolean trimmedQuartet(byte[] plane, int width, int height, float gap, int direction,
            PairedTremoloInk.Stem[] stems, int first, int last, boolean trimFirst) {
        int end = trimFirst ? first : last;
        var stem = stems[end];
        var a = stems[trimFirst ? first + 1 : first];
        var b = stems[trimFirst ? last : last - 1];
        var middle = stems[trimFirst ? first + 2 : last - 2];
        float slope = (b.endY() - a.endY()) / (float) (b.x() - a.x());
        if (Math.abs(slope) > .24f
                || Math.abs(middle.endY() - (a.endY() + slope * (middle.x() - a.x()))) > gap * .25f)
            return false;
        int cap = Math.round(a.endY() + slope * (stem.x() - a.x()));
        int inward = (cap - stem.endY()) * direction;
        if (inward < gap * .22f || inward > gap * .82f
                || cap < 0 || cap >= height || (plane[cap * width + stem.x()] & 255) >= 160) return false;
        stems[end] = new PairedTremoloInk.Stem(stem.x(), stem.headY(), cap);
        if (OpposedSixteenthVoice.doubleRails(
                plane, width, height, gap, direction, stems, first, last, 3, .24f, 160)) {
            return true;
        }
        stems[end] = stem;
        return false;
    }

    private static boolean breakAfter(PairedTremoloInk.Stem left, PairedTremoloInk.Stem right,
            float gap, int direction, byte[] plane, int width, int height) {
        int x = left.x() + Math.round(gap * .65f);
        if (x >= right.x() - gap * .35f || x <= 0 || x >= width - 1) return false;
        int near = left.endY() + direction * Math.round(gap * .24f);
        int far = left.endY() + direction * Math.round(gap * .94f);
        if (Math.min(near, far) <= 0 || Math.max(near, far) >= height - 1) return false;
        return mostlyWhite(plane, width, x, near) || mostlyWhite(plane, width, x, far);
    }

    private static boolean mostlyWhite(byte[] plane, int width, int x, int y) {
        int dark = 0;
        for (int dy = -1; dy <= 1; dy++)
            for (int dx = -1; dx <= 1; dx++)
                if ((plane[(y + dy) * width + x + dx] & 255) < 160) dark++;
        return dark < 3;
    }

    private static ScoreBeamSource completeGroups(ScoreBeamSource source, int size, Voices voices, int page) {
        var targets = new ArrayList<List<Integer>>();
        for (var voice : List.of(voices.up(), voices.down()))
            for (int i = 0; i < COLUMNS; i += BEAM_SIZE) targets.add(voice.subList(i, i + BEAM_SIZE));
        var owners = new HashSet<Integer>(voices.up());
        owners.addAll(voices.down());

        var resolved = source.resolve();
        var anchorOwners = new HashMap<ScoreBeamSource.Anchor, Integer>();
        for (int i = 0; i < size; i++) {
            var anchor = source.noteOrigins().get(i).orElse(null);
            if (anchor != null && anchorOwners.put(anchor, i) != null && owners.contains(i)) return source;
        }
        for (var id : owners) {
            var anchor = source.noteOrigins().get(id);
            if (anchor.isPresent() && !Integer.valueOf(id).equals(anchorOwners.get(anchor.get()))) return source;
        }
        for (var column : source.detachedColumns())
            for (var anchor : column.members())
                if (owners.contains(anchorOwners.get(anchor))) return source;

        var kept = new ArrayList<>(source.groups());
        for (var group : resolved.groups()) {
            boolean overlaps = group.source().columns().stream().flatMap(c -> c.members().stream())
                    .anyMatch(a -> owners.contains(anchorOwners.get(a)));
            if (!overlaps) continue;
            var prior = singletonOwners(group);
            if (prior.isEmpty()) return source;
            var match = targets.stream().filter(t -> java.util.Collections.indexOfSubList(t, prior) >= 0)
                    .findFirst().orElse(null);
            if (match == null) return source;
            if (match.equals(prior)) targets.remove(match);
            else kept.remove(group.source());
        }
        if (targets.isEmpty()) return source;
        var retained = new ScoreBeamSource(kept, source.detachedColumns(), source.noteOrigins());
        var recovered = new ArrayList<ScoreBeamSource.Group>();
        for (var group : targets) {
            var columns = group.stream().map(i -> new ScoreBeamSource.Column(
                    List.of(new ScoreBeamSource.Anchor(page, i)))).toList();
            recovered.add(new ScoreBeamSource.Group("parallel-sixteenths:" + page + ":" + group.get(0),
                    columns, BRIDGES, List.of()));
        }
        var merged = PrintedBeamSource.supplement(retained,
                ScoreBeamSource.capture(page, size, recovered, List.of()), page);
        return merged.groups().size() == kept.size() + targets.size() ? merged : source;
    }

    private static List<Integer> singletonOwners(ScoreBeamSource.ResolvedGroup group) {
        if (!group.source().hooks().isEmpty() || group.source().tupletMark() != null) return List.of();
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < group.columns().size(); i++) {
            var column = group.columns().get(i);
            if (!column.usable() || column.owners().size() != 1 || column.source().members().size() != 1
                    || i > 0 && group.bridgeMask(i - 1) != 3) return List.of();
            owners.add(column.owners().get(0));
        }
        return owners;
    }

    // Measure conflicting duration votes against the actual rail and its
    // stems. Do not snap individual attacks to the nearest metrical cell.
    static boolean connectedRail(byte[] plane, int w, int h, int x0, int y0, int x1, int y1, float gap) {
        if (!(gap>=9 && gap<=28 && x0>=0 && x1<w && x1-x0>=1.5f*gap && x1-x0<=14*gap
                && Math.abs(y1-y0)<=.4f*(x1-x0) && Math.min(y0,y1)>gap && Math.max(y0,y1)<h-gap))
            return false;
        int missed=0;
        int radius=Math.round(.10f*gap);
        for (int x=x0;x<=x1;x++) {
            int y=Math.round(y0+(y1-y0)*(x-x0)/(float)(x1-x0));
            if (Math.max(plane[(y-radius)*w+x]&255,plane[(y+radius)*w+x]&255)>180
                    && ++missed>.22f*gap) return false;
        }
        return true;
    }

    private static boolean mixedRail(byte[] plane, int w, int h, List<Stack> line,
            int from, int to, int dir, float gap, boolean second) {
        int shift=Math.round(.64f*gap)*dir;
        int x0=line.get(from).x()+shift, x1=line.get(to).x()+shift;
        int near=dir==1?Integer.MAX_VALUE:Integer.MIN_VALUE;
        for (int j=from;j<=to;j++)
            near=dir==1?Math.min(near,line.get(j).top()):Math.max(near,line.get(j).bottom());
        if (x0<gap || x1>=w-gap) return false;
        for (int distance=Math.round(1.8f*gap);distance<=5*gap;distance++) {
            int y0=near-dir*distance;
            for (int delta=-Math.round(1.3f*gap);delta<=1.3f*gap;delta++) {
                int y1=y0+delta;
                if (!connectedRail(plane,w,h,x0,y0,x1,y1,gap)) continue;
                boolean valid=true;
                for (int j=from;j<=to;j++) {
                    var c=line.get(j);
                    int x=c.x()+shift;
                    int y=Math.round(y0+delta*(x-x0)/(float)(x1-x0));
                    int far=dir>0?c.bottom():c.top();
                    if (dir*(far-y)<2*gap) { valid=false; break; }
                    int missed=0, radius=Math.round(.18f*gap);
                    for (int v=y;v!=far;v+=dir) {
                        int dark=255;
                        for (int u=x-radius;u<=x+radius;u++) dark=Math.min(dark,plane[v*w+u]&255);
                        if (dark>221 && ++missed>.55f*gap) { valid=false; break; }
                    }
                    if (!valid) break;
                    if (j==to) continue;
                    int mid=(x+line.get(j+1).x()+shift)/2;
                    int peak=Math.round(y0+delta*(mid-x0)/(float)(x1-x0));
                    boolean extra=false;
                    for (int offset=Math.round(.65f*gap);offset<=1.05f*gap;offset++) {
                        int v=peak+dir*offset;
                        if (v<1 || v>=h-1) continue;
                        int slit=0; for(int t=3;t<offset-1;t++) slit=Math.max(slit,plane[(peak+dir*t)*w+mid]&255);
                        if ((plane[v*w+mid]&255)<135 && (plane[(v+1)*w+mid]&255)<150
                                && slit>120) extra=true;
                    }
                    if (extra!=(second && (to-from>2 || j>from))) { valid=false; break; }
                }
                if (valid) return true;
            }
        }
        return false;
    }




    private record MixedBeat(int start, List<Integer> beams, int dir) {}

    private static List<MixedBeat> mixedBeats(List<ScoreNoteEvent> notes, List<Stack> columns, double beats) {
        var result = new ArrayList<MixedBeat>();
        int complete = 0;
        boolean conflict = false, split = false;
        for (int start=0; start<columns.size(); complete++) {
            int units=0, dir=0;
            var beams = new ArrayList<Integer>();
            while (units<4 && start+beams.size()<columns.size()) {
                var column = columns.get(start+beams.size());
                int count=0;
                for (int id:column.ids()) {
                    var n=notes.get(id);
                    if (n.leadingRestBeats()!=0 || n.followingRestBeats()!=0 || n.augmentationDots()>1)
                        return List.of();
                    count=Math.max(count,n.beamCount());
                    if (n.beamCount()>0 && n.stemDirection()!=0) {
                        if (dir!=0 && n.stemDirection()!=dir) return List.of();
                        dir=n.stemDirection();
                    }
                }
                for (int id:column.ids()) {
                    var n=notes.get(id);
                    if (count==0 && (n.unbeamedDurationBeats()!=1 || n.augmentationDots()!=0)) return List.of();
                    if (count>0 && n.beamCount()!=count) {
                        if (n.stemDirection()!=0 || n.beamCount()!=0) return List.of();
                        conflict=true;
                    }
                }
                units+=4>>count;
                beams.add(count);
            }
            if (units!=4) return List.of();
            if (beams.size()>1) {
                if (dir==0 || beams.size()==3 && beams.get(0)!=1) return List.of();
                result.add(new MixedBeat(start,beams,dir));
                if (beams.size()>2) split=true;
            }
            start+=beams.size();
        }
        return complete==beats && conflict && split && result.size()>=2 ? result : List.of();
    }
}
