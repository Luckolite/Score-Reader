// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

/** Long single-voice runs with three independent, continuous printed beam rails. */
final class ContinuousTripleBeams {
    private ContinuousTripleBeams() {}
    record Head(int owner, ScoreNoteEvent note, float x, float y) {}
    private record Tail(int prior, ScoreNoteEvent note, String groupId) {}
    record Track(float middleX, float middleY, float slope, float separation, int side) {
        float outer(float x) { return middleY + (x - middleX) * slope; }
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] raw, byte[] prepared,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        return apply(score, raw, prepared, width, height, staffs, null);
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] raw, byte[] prepared,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs, byte[] labels) {
        if (raw == null || prepared == null || raw == prepared || raw.length != (long) width * height
                || prepared.length != raw.length || score.notes().size() > 4096 || staffs == null
                || staffs.size() > 128 || score.beamSource().noteOrigins().size() != score.notes().size())
            return score;
        var notes = score.notes();
        var source = score.beamSource();
        List<ScoreNoteEvent> edited = null;
        var changed = new HashSet<Integer>();
        var tails = new ArrayList<Tail>();
        for (int bar = 0; bar < score.measures().size(); bar++) {
            var region = score.measures().get(bar);
            for (var staff : staffs) {
                float gap = staff.gap();
                float center = (staff.top() + staff.bottom()) * .5f / height;
                if (gap < 10 || gap > 28 || center < region.top() || center > region.bottom()) continue;
                var row = new ArrayList<Head>();
                for (int i = 0; i < notes.size(); i++) {
                    var n = notes.get(i);
                    if (n.measureIndex() == bar && n.staffIndex() == staff.index() && n.staffCount() == staff.count())
                        row.add(new Head(i, n, (region.left() + n.positionInMeasure()
                                * (region.right() - region.left())) * width, n.pageY() * height));
                }
                row.sort(Comparator.comparingDouble(Head::x));
                for (int first = 0; first < row.size();) {
                    if (!eligible(row.get(first).note())) {
                        first++;
                        continue;
                    }
                    int begin = first;
                    int end = first + 1;
                    int knownStem = row.get(first).note().stemDirection();
                    while (end < row.size()) {
                        var before = row.get(end - 1);
                        var now = row.get(end);
                        int direction = now.note().stemDirection();
                        float separation = now.x() - before.x();
                        if (!eligible(now.note()) && !interiorHole(row, end)) break;
                        if (separation < 1.2f * gap || separation > 3.2f * gap
                                || knownStem != 0 && direction != 0 && knownStem != direction) break;
                        if (knownStem == 0) knownStem = direction;
                        end++;
                    }
                    var run = row.subList(first, end);
                    first = end;
                    if (begin > 0 && row.get(begin).x() - row.get(begin - 1).x() < gap
                            || end < row.size() && row.get(end).x() - row.get(end - 1).x() < gap)
                        continue;
                    if (run.size() < 6 || run.size() > 24
                            || run.stream().filter(h -> h.note().beamCount() == 3).count() < 2) continue;
                    var next = end < row.size() ? row.get(end) : null;
                    boolean missingTail = labels != null && labels.length == raw.length && next != null
                            && plausibleTailGap(run, next, score, staff);
                    if (!missingTail && run.stream().allMatch(h -> h.note().beamCount() == 3
                            && h.note().stemDirection() != 0 && NoteOrnament.tremoloBeams(h.note().articulations()) == 0))
                        continue;
                    long up = run.stream().filter(h -> h.note().stemDirection() > 0).count();
                    long down = run.stream().filter(h -> h.note().stemDirection() < 0).count();
                    if (up > 0 && down > 0 || Math.max(up, down) < run.size() * .7f) continue;
                    int stem = up > 0 ? 1 : -1;
                    if (score.rests().stream().anyMatch(r -> r.measureIndex() == run.get(0).note().measureIndex()
                            && r.staffIndex() == staff.index()
                            && r.positionInMeasure() > run.get(0).note().positionInMeasure()
                            && r.positionInMeasure() < run.get(run.size() - 1).note().positionInMeasure())) continue;
                    var track = provesRun(run, gap, -stem, raw, prepared, width, height);
                    if (track == null) continue;
                    var rebuilt = graph(source, run);
                    if (rebuilt == source) continue;
                    source = rebuilt;
                    if (missingTail) {
                        var tail = findTail(run, next, region, staff, track, raw, prepared, labels, width, height);
                        if (tail != null) tails.add(new Tail(run.get(run.size() - 1).owner(), tail,
                                source.groups().get(source.groups().size() - 1).id()));
                    }
                    if (edited == null) edited = new ArrayList<>(notes);
                    for (var head : run) {
                        edited.set(head.owner(), head.note().withBeamAndStem(3, stem, head.note().beamCount() == 0 ? 0 : head.note().unbeamedDurationBeats())
                                .withArticulations(NoteOrnament.withTremolo(head.note().articulations(), 0)));
                        changed.add(head.owner());
                    }
                }
            }
        }
        if (edited == null) return score;
        var result = score.withNotes(edited, IntStream.range(0, notes.size()).boxed().toList())
                .withBeamSource(source).withClockContextSource(score.clockContextSource().withoutNoteObservations(changed));
        // Descending original owners keep every insertion's old indexes valid.
        tails.sort(Comparator.comparingInt(Tail::prior).reversed());
        for (var tail : tails) result = insertTail(result, tail);
        return result;
    }

    private static boolean eligible(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && note.beamCount() >= 1 && note.beamCount() <= 3 && !note.crossStaffBeam()
                && note.tupletDivisor() == 1 && note.augmentationDots() == 0 && !ScoreNoteTiming.grace(note)
                && note.leadingRestBeats() == 0 && note.followingRestBeats() == 0;
    }

    private static boolean interiorHole(List<Head> row, int i) {
        if (i < 1 || i + 1 >= row.size()) return false;
        var n = row.get(i).note();
        var a = row.get(i - 1).note();
        var b = row.get(i + 1).note();
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.beamCount() == 0 && n.unbeamedDurationBeats() == 1 && n.augmentationDots() == 0
                && n.tupletDivisor() == 1 && !n.crossStaffBeam() && !ScoreNoteTiming.grace(n)
                && n.followingRestBeats() == 0 && n.leadingRestBeats() == 0
                && eligible(a) && eligible(b) && a.beamCount() >= 2 && b.beamCount() >= 2
                && Math.max(a.beamCount(), b.beamCount()) >= 3
                && a.stemDirection() == b.stemDirection() && a.stemDirection() != 0
                && (n.stemDirection() == 0 || n.stemDirection() == a.stemDirection());
    }

    private static Track provesRun(List<Head> run, float gap, int side, byte[] raw, byte[] prepared, int width, int height) {
        return provesRun(run, gap, side, raw, prepared, width, height, false);
    }

    static Track provesRun(List<Head> run, float gap, int side, byte[] raw, byte[] prepared, int width, int height,
            boolean numeralCorroborated) {
        float middleX = (run.get(0).x() + run.get(run.size() - 1).x()) * .5f - side * .4f * gap;
        float extreme = side > 0 ? Float.NEGATIVE_INFINITY : Float.POSITIVE_INFINITY;
        for (var h : run) extreme = side > 0 ? Math.max(extreme, h.y()) : Math.min(extreme, h.y());
        var samples = new ArrayList<Integer>();
        for (int i = 1; i < run.size(); i++) {
            float left = run.get(i - 1).x() - side * .4f * gap + .42f * gap;
            float right = run.get(i).x() - side * .4f * gap - .42f * gap;
            for (int j = 0; j < 7; j++) samples.add(Math.round(left + (right - left) * j / 6));
        }
        for (int distance = Math.round(1.4f * gap); distance <= 4.2f * gap; distance++) {
            float y = extreme + side * distance;
            for (int slopeIndex = -10; slopeIndex <= 10; slopeIndex++) {
                float slope = slopeIndex * .02f;
                var outer = new Track(middleX, y, slope, 0, side);
                if (!trackBand(outer, 0, samples, raw, prepared, width, height)) continue;
                for (int separationStep = 0; separationStep <= 5; separationStep++) {
                    var track = new Track(middleX, y, slope, (.4f + .05f * separationStep) * gap, side);
                    if (!trackBand(track, 1, samples, raw, prepared, width, height)
                            || !trackBand(track, 2, samples, raw, prepared, width, height)) continue;
                    boolean clearChannels = air(track, .5f, samples, raw, prepared, width, height)
                            && air(track, 1.5f, samples, raw, prepared, width, height);
                    if (!clearChannels && (!numeralCorroborated || !faintAir(track, .5f, samples, raw, prepared, width, height)
                            || !faintAir(track, 1.5f, samples, raw, prepared, width, height)
                            || !air(track, -.65f, samples, raw, prepared, width, height))) continue;
                    if (trackBand(track, 3, samples, raw, prepared, width, height)
                            && air(track, 2.5f, samples, raw, prepared, width, height)) continue;
                    int weaker = 0;
                    for (var h : run) {
                        float quality = shaft(h, track, gap, raw, prepared, width, height);
                        if (quality < .70f) {
                            weaker = run.size();
                            break;
                        }
                        if (quality < .83f) weaker++;
                    }
                    if (weaker <= Math.max(1, run.size() / 5)) return track;
                }
            }
        }
        return null;
    }

    private static boolean plausibleTailGap(List<Head> run, Head next, ScorePageInterpretation score,
            PlayingTechniqueDetector.Staff staff) {
        var last = run.get(run.size() - 1);
        var old = last.note();
        if (next.note().beamCount() != 0 || next.note().kind() != ScoreNoteEvent.Kind.PITCHED
                || next.note().crossStaffBeam() || ScoreNoteTiming.grace(next.note())
                || old.octaveShift() != next.note().octaveShift()
                || old.clefBottomDiatonic() == ScoreNoteEvent.CLEF_UNKNOWN
                || old.clefBottomDiatonic() != next.note().clefBottomDiatonic()) return false;
        float spacing = (last.x() - run.get(run.size() - 4).x()) / 3;
        float opening = next.x() - last.x();
        if (opening < 1.7f * spacing || opening > 2.3f * spacing) return false;
        return score.rests().stream().noneMatch(rest -> rest.measureIndex() == old.measureIndex()
                && rest.staffIndex() == staff.index() && rest.positionInMeasure() > old.positionInMeasure()
                && rest.positionInMeasure() < next.note().positionInMeasure());
    }

    /** At a missing terminal slot, require source head fragments, a filled body, one shaft,
     * the independently proved three rails and a definite gap beyond their endpoint. */
    private static ScoreNoteEvent findTail(List<Head> run, Head next, MeasureRegion region,
            PlayingTechniqueDetector.Staff staff, Track track, byte[] raw, byte[] prepared, byte[] labels,
            int width, int height) {
        var last = run.get(run.size() - 1);
        var old = last.note();
        float gap = staff.gap(), expected = (last.x() + next.x()) * .5f;
        var rules = tailRules(raw, prepared, width, height, expected, staff.bottom(), gap);
        if (rules == null) return null;
        float bottom = rules[0], pitchGap = rules[1];
        Head best = null;
        float bestInk = 0;
        var supportedSteps = new HashSet<Integer>();
        int reachX = Math.round(gap * .45f), reachY = Math.round(gap * .13f);
        for (int step = old.staffStep() - 3; step <= old.staffStep() + 3; step++) {
            float y = bottom - step * .5f * pitchGap;
            for (int dx = -reachX; dx <= reachX; dx++) {
                int x = Math.round(expected) + dx;
                for (int dy = -reachY; dy <= reachY; dy++) {
                    int yy = Math.round(y) + dy;
                    float ink = partialFilledBody(labels, raw, prepared, width, height, x, yy, gap);
                    if (ink < .81f) continue;
                    float position = (x / (float) width - region.left()) / (region.right() - region.left());
                    if (position <= old.positionInMeasure() || position >= next.note().positionInMeasure()) continue;
                    var note = new ScoreNoteEvent(old.measureIndex(), position, step, old.staffIndex(),
                            old.staffCount(), yy / (float) height, false, 0, 3, ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                            0, 1, 0, 0, old.clefBottomDiatonic(), false, 0, false, old.octaveShift(), 0, 1,
                            -track.side());
                    var head = new Head(-1, note, x, yy);
                    if (shaft(head, track, gap, raw, prepared, width, height) < .82f) continue;
                    supportedSteps.add(step);
                    if (ink > bestInk) {
                        best = head;
                        bestInk = ink;
                    }
                }
            }
        }
        if (best == null || supportedSteps.size() != 1) return null;

        var bridge = new ArrayList<Integer>(7);
        float left = last.x() - track.side() * .4f * gap + .42f * gap;
        float right = best.x() - track.side() * .4f * gap - .42f * gap;
        for (int i = 0; i < 7; i++) bridge.add(Math.round(left + (right - left) * i / 6));
        for (int i = 0; i < 3; i++)
            if (!trackBand(track, i, bridge, raw, prepared, width, height)) return null;
        if (!air(track, .5f, bridge, raw, prepared, width, height)
                || !air(track, 1.5f, bridge, raw, prepared, width, height)) return null;

        var gapSamples = new ArrayList<Integer>(7);
        float tailStem = best.x() - track.side() * .4f * gap;
        float from = tailStem + gap * .60f, to = Math.min(tailStem + gap * 1.50f, next.x() - gap * .75f);
        if (to - from < gap * .35f) return null;
        for (int i = 0; i < 7; i++) gapSamples.add(Math.round(from + (to - from) * i / 6));
        int continued = 0;
        for (int i = 0; i < 3; i++)
            if (trackBand(track, i, gapSamples, raw, prepared, width, height)) continued++;
        return continued <= 1 ? best.note() : null;
    }

    /** Beam ink may obscure the central staff rules; interpolate only between agreeing
     * bilateral raw/processed staff observations that bracket the proposed note. */
    private static float[] tailRules(byte[] raw, byte[] prepared, int width, int height,
            float x, float bottom, float gap) {
        var direct = pairedRules(raw, prepared, width, height, x, bottom, gap);
        if (direct != null) return direct;
        float leftX = 0, rightX = 0;
        float[] left = null, right = null;
        for (int i = 1; i <= 4; i++) {
            float shift = gap * .75f * i;
            if (left == null) {
                leftX = x - shift;
                left = pairedRules(raw, prepared, width, height, leftX, bottom, gap);
            }
            if (right == null) {
                rightX = x + shift;
                right = pairedRules(raw, prepared, width, height, rightX, bottom, gap);
            }
        }
        if (left == null || right == null || Math.abs(left[0] - right[0]) > gap * .3f
                || Math.abs(left[1] - right[1]) > gap * .08f) return null;
        float t = (x - leftX) / (rightX - leftX);
        return new float[]{left[0] + (right[0] - left[0]) * t, left[1] + (right[1] - left[1]) * t};
    }

    private static float[] pairedRules(byte[] raw, byte[] prepared, int width, int height,
            float x, float bottom, float gap) {
        var a = PrintedDirectionStaff.printedRules(raw, width, height, x, bottom, gap);
        var b = PrintedDirectionStaff.printedRules(prepared, width, height, x, bottom, gap);
        if (a == null || b == null || Math.abs(a[0] - b[0]) > gap * .15f
                || Math.abs(a[1] - b[1]) > gap * .08f) return null;
        return new float[]{(a[0] + b[0]) * .5f, (a[1] + b[1]) * .5f};
    }

    private static float partialFilledBody(byte[] labels, byte[] raw, byte[] prepared, int width, int height,
            int x, int y, float gap) {
        float rx = gap * .44f, ry = gap * .34f;
        int reachX = Math.round(rx * 1.5f), reachY = Math.round(ry);
        if (x - reachX < 0 || x + reachX >= width || y - reachY < 0 || y + reachY >= height
                || x - gap * 1.25f < 0) return 0;
        int ink = 0, total = 0, parts = 0;
        for (int dy = -reachY; dy <= reachY; dy++) {
            for (int dx = -reachX; dx <= reachX; dx++) {
                if (dx * dx / (rx * rx) + dy * dy / (ry * ry) > 1) continue;
                int at = (y + dy) * width + x + dx;
                total++;
                if (dark(raw, prepared, at)) ink++;
                if (labels[at] == OmrMeasurePostProcessor.NOTEHEAD) parts++;
            }
        }
        int clear = 0, shoulders = 0, shoulderReach = Math.round(gap * .18f);
        for (int side : new int[]{-1, 1}) {
            for (int dy = -shoulderReach; dy <= shoulderReach; dy++) {
                if (dy == 0) continue;
                int at = (y + dy) * width + x + side * reachX;
                shoulders++;
                if ((raw[at] & 255) > 175 && (prepared[at] & 255) > 175) clear++;
            }
        }
        int symbols = 0;
        for (int yy = y - reachY; yy <= y + reachY; yy++)
            for (int xx = x - Math.round(1.25f * gap); xx < x - Math.round(.5f * gap); xx++) {
                byte label = labels[yy * width + xx];
                if (label == OmrMeasurePostProcessor.SYMBOL || label == OmrMeasurePostProcessor.CLEF_OR_KEY)
                    symbols++;
            }
        if (parts < gap * gap * .045f || parts > gap * gap * .4f || clear < shoulders * .75f
                || symbols > gap * gap * .12f) return 0;
        return ink / (float) total;
    }

    private static ScorePageInterpretation insertTail(ScorePageInterpretation score, Tail tail) {
        int at = tail.prior() + 1;
        var source = score.beamSource();
        var groups = new ArrayList<>(source.groups());
        int groupIndex = -1;
        for (int i = 0; i < groups.size(); i++)
            if (groups.get(i).id().equals(tail.groupId())) groupIndex = i;
        if (groupIndex < 0) return score;
        var group = groups.get(groupIndex);
        var columns = new ArrayList<>(group.columns());
        var last = columns.get(columns.size() - 1).members().get(0);
        var priorOrigin = source.noteOrigins().get(tail.prior());
        if (priorOrigin.isEmpty() || !last.equals(priorOrigin.get())) return score;
        int unique = source.noteOrigins().stream().flatMap(Optional::stream)
                .filter(a -> a.pageIndex() == last.pageIndex()).mapToInt(ScoreBeamSource.Anchor::noteIndex)
                .max().orElse(0) + 1;
        var anchor = new ScoreBeamSource.Anchor(last.pageIndex(), unique);
        columns.add(new ScoreBeamSource.Column(List.of(anchor)));
        var bridges = new ArrayList<>(group.bridges());
        bridges.add(7);
        groups.set(groupIndex, new ScoreBeamSource.Group(group.id(), columns, bridges, List.of()));
        var notes = new ArrayList<>(score.notes());
        notes.add(at, tail.note());
        var indices = new ArrayList<>(IntStream.range(0, score.notes().size()).boxed().toList());
        indices.add(at, -1);
        var origins = new ArrayList<>(source.noteOrigins());
        origins.add(at, Optional.of(anchor));
        return score.withNotes(notes, indices)
                .withBeamSource(new ScoreBeamSource(groups, source.detachedColumns(), origins))
                .withClockContextSource(score.clockContextSource().afterNoteInsertions(indices));
    }

    static boolean trackBand(Track track, int level, List<Integer> samples,
            byte[] raw, byte[] prepared, int width, int height) {
        int hits = 0, intervalHits = 0;
        for (int i = 0; i < samples.size(); i++) {
            int x = samples.get(i);
            int y = Math.round(track.outer(x) - track.side() * level * track.separation());
            if (x < 1 || x >= width - 1 || y < 2 || y >= height - 2) return false;
            int count = 0;
            for (int dy = -1; dy <= 1; dy++)
                if (dark(raw, prepared, (y + dy) * width + x)) count++;
            if (count >= 2) {
                hits++;
                intervalHits++;
            }
            if (i % 7 == 6) {
                if (intervalHits < 5) return false;
                intervalHits = 0;
            }
        }
        return hits >= samples.size() * .90f;
    }

    private static boolean air(Track track, float level, List<Integer> samples,
            byte[] raw, byte[] prepared, int width, int height) {
        int hits = 0;
        for (int x : samples) {
            int y = Math.round(track.outer(x) - track.side() * level * track.separation());
            if (x < 1 || x >= width - 1 || y < 2 || y >= height - 2) return false;
            boolean clear = false;
            for (int dy = -1; dy <= 1; dy++) {
                int at = (y + dy) * width + x;
                clear |= (raw[at] & 255) > 175 && (prepared[at] & 255) > 175;
            }
            if (clear) hits++;
        }
        return hits >= samples.size() * .90f;
    }

    private static boolean faintAir(Track track, float level, List<Integer> samples,
            byte[] raw, byte[] prepared, int width, int height) {
        int hits = 0, intervalHits = 0;
        for (int i = 0; i < samples.size(); i++) {
            int x = samples.get(i), y = Math.round(track.outer(x) - track.side() * level * track.separation());
            if (x < 1 || x >= width - 1 || y < 3 || y >= height - 3) return false;
            for (int dy = -2; dy <= 2; dy++) {
                int at = (y + dy) * width + x;
                if (Math.min(raw[at] & 255, prepared[at] & 255) > 105) {
                    hits++;
                    intervalHits++;
                    break;
                }
            }
            if (i % 7 == 6) {
                if (intervalHits < 2) return false;
                intervalHits = 0;
            }
        }
        return hits >= samples.size() * .65f;
    }

    static float shaft(Head head, Track track, float gap,
            byte[] raw, byte[] prepared, int width, int height) {
        int x0 = Math.round(head.x() - track.side() * .4f * gap);
        int reach = Math.round(gap * .25f), start = Math.round(head.y() + track.side() * .22f * gap);
        float best = 0;
        for (int x = x0 - reach; x <= x0 + reach; x++) {
            int end = Math.round(track.outer(x)), length = (end - start) * track.side() + 1;
            if (x < 1 || x >= width - 1 || start < 0 || start >= height || end < 0 || end >= height
                    || length < gap || length > gap * 8) continue;
            int hits = 0, missing = 0, worst = 0;
            for (int y = start; y != end + track.side(); y += track.side()) {
                int at = y * width + x;
                if (dark(raw, prepared, at - 1) || dark(raw, prepared, at) || dark(raw, prepared, at + 1)) {
                    hits++;
                    missing = 0;
                } else {
                    missing++;
                    worst = Math.max(worst, missing);
                }
            }
            if (worst <= gap * .3f) best = Math.max(best, hits / (float) length);
        }
        return best;
    }

    static boolean dark(byte[] raw, byte[] prepared, int at) {
        return Math.max(raw[at] & 255, prepared[at] & 255) < 160;
    }

    static ScoreBeamSource graph(ScoreBeamSource source, List<Head> run) {
        var owners = new HashSet<ScoreBeamSource.Anchor>();
        var columns = new ArrayList<ScoreBeamSource.Column>();
        for (var head : run) {
            var origin = source.noteOrigins().get(head.owner());
            if (origin.isEmpty() || !owners.add(origin.get())) return source;
            columns.add(new ScoreBeamSource.Column(List.of(origin.get())));
        }
        for (var anchor : owners)
            if (source.noteOrigins().stream().filter(o -> o.isPresent() && o.get().equals(anchor)).count() != 1)
                return source;
        int physicalPage = columns.get(0).members().get(0).pageIndex();
        if (owners.stream().anyMatch(anchor -> anchor.pageIndex() != physicalPage)) return source;
        var groups = new ArrayList<ScoreBeamSource.Group>();
        for (var group : source.groups()) {
            var anchors = group.columns().stream().flatMap(c -> c.members().stream()).toList();
            if (anchors.stream().noneMatch(owners::contains)) groups.add(group);
            else if (!owners.containsAll(anchors) || group.tupletMark() != null || !group.hooks().isEmpty())
                return source;
        }
        var detached = new ArrayList<ScoreBeamSource.Column>();
        for (var column : source.detachedColumns()) {
            if (column.members().stream().noneMatch(owners::contains)) detached.add(column);
            else if (!owners.containsAll(column.members())) return source;
        }
        String id = "deep-beam:" + physicalPage + ":" + columns.get(0).members().get(0).noteIndex();
        if (groups.stream().anyMatch(group -> group.id().equals(id))) return source;
        groups.add(new ScoreBeamSource.Group(id, columns, Collections.nCopies(columns.size() - 1, 7), List.of()));
        return new ScoreBeamSource(groups, detached, source.noteOrigins());
    }
}
