// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.stream.IntStream;

/** Long single-voice runs with three independent, continuous printed beam rails. */
final class ContinuousTripleBeams {
    private ContinuousTripleBeams() {}
    private record Head(int owner, ScoreNoteEvent note, float x, float y) {}
    private record Track(float middleX, float middleY, float slope, float separation, int side) {
        float outer(float x) { return middleY + (x - middleX) * slope; }
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] raw, byte[] prepared,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        if (raw == null || prepared == null || raw == prepared || raw.length != (long) width * height
                || prepared.length != raw.length || score.notes().size() > 4096 || staffs == null
                || staffs.size() > 128 || score.beamSource().noteOrigins().size() != score.notes().size())
            return score;
        var notes = score.notes();
        var source = score.beamSource();
        List<ScoreNoteEvent> edited = null;
        var changed = new HashSet<Integer>();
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
                    int end = first + 1;
                    while (end < row.size() && eligible(row.get(end).note())) end++;
                    var run = row.subList(first, end);
                    first = end;
                    if (run.size() < 6 || run.size() > 24
                            || run.stream().filter(h -> h.note().beamCount() == 3).count() < 2
                            || run.stream().allMatch(h -> h.note().beamCount() == 3 && h.note().stemDirection() != 0
                                    && NoteOrnament.tremoloBeams(h.note().articulations()) == 0))
                        continue;
                    long up = run.stream().filter(h -> h.note().stemDirection() > 0).count();
                    long down = run.stream().filter(h -> h.note().stemDirection() < 0).count();
                    if (up > 0 && down > 0 || Math.max(up, down) < run.size() * .7f) continue;
                    int stem = up > 0 ? 1 : -1;
                    boolean spaced = true;
                    for (int i = 1; i < run.size(); i++) {
                        float dx = run.get(i).x() - run.get(i - 1).x();
                        if (dx < 1.2f * gap || dx > 3.2f * gap) {
                            spaced = false;
                            break;
                        }
                    }
                    if (!spaced) continue;
                    if (score.rests().stream().anyMatch(r -> r.measureIndex() == run.get(0).note().measureIndex()
                            && r.staffIndex() == staff.index()
                            && r.positionInMeasure() > run.get(0).note().positionInMeasure()
                            && r.positionInMeasure() < run.get(run.size() - 1).note().positionInMeasure())) continue;
                    if (!provesRun(run, gap, -stem, raw, prepared, width, height)) continue;
                    var rebuilt = graph(source, run);
                    if (rebuilt == source) continue;
                    source = rebuilt;
                    if (edited == null) edited = new ArrayList<>(notes);
                    for (var head : run) {
                        edited.set(head.owner(), head.note().withBeamAndStem(3, stem)
                                .withArticulations(NoteOrnament.withTremolo(head.note().articulations(), 0)));
                        changed.add(head.owner());
                    }
                }
            }
        }
        return edited == null ? score : score.withNotes(edited, IntStream.range(0, notes.size()).boxed().toList())
                .withBeamSource(source).withClockContextSource(score.clockContextSource().withoutNoteObservations(changed));
    }

    private static boolean eligible(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && note.beamCount() >= 1 && note.beamCount() <= 3 && !note.crossStaffBeam()
                && note.tupletDivisor() == 1 && note.augmentationDots() == 0 && !ScoreNoteTiming.grace(note)
                && note.leadingRestBeats() == 0 && note.followingRestBeats() == 0;
    }

    private static boolean provesRun(List<Head> run, float gap, int side, byte[] raw, byte[] prepared, int width, int height) {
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
                            || !trackBand(track, 2, samples, raw, prepared, width, height)
                            || !air(track, .5f, samples, raw, prepared, width, height)
                            || !air(track, 1.5f, samples, raw, prepared, width, height)) continue;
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
                    if (weaker <= Math.max(1, run.size() / 5)) return true;
                }
            }
        }
        return false;
    }

    private static boolean trackBand(Track track, int level, List<Integer> samples,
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

    private static float shaft(Head head, Track track, float gap,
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

    private static boolean dark(byte[] raw, byte[] prepared, int at) {
        return Math.max(raw[at] & 255, prepared[at] & 255) < 160;
    }

    private static ScoreBeamSource graph(ScoreBeamSource source, List<Head> run) {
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
