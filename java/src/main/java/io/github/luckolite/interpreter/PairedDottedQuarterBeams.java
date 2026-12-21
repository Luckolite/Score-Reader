// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.stream.IntStream;

import io.github.luckolite.interpreter.ContinuousTripleBeams.Head;
import io.github.luckolite.interpreter.ContinuousTripleBeams.Track;
import static io.github.luckolite.interpreter.ContinuousTripleBeams.dark;
import static io.github.luckolite.interpreter.ContinuousTripleBeams.shaft;
import static io.github.luckolite.interpreter.ContinuousTripleBeams.trackBand;

/** Restores six ordinary sixteenth attacks when their two printed rails close an opposing dotted-quarter pulse. */
final class PairedDottedQuarterBeams {
    private PairedDottedQuarterBeams() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] raw, byte[] prepared,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        if (raw == null || prepared == null || raw == prepared || raw.length != (long) width * height
                || prepared.length != raw.length || staffs == null || staffs.size() > 128
                || score.notes().size() > 4096 || score.beamSource().noteOrigins().size() != score.notes().size())
            return score;
        var notes = score.notes();
        var edited = new ArrayList<>(notes);
        var changed = new HashSet<Integer>();
        var source = score.beamSource();
        for (int measure = 0; measure < score.measures().size(); measure++) {
            final int bar = measure;
            var region = score.measures().get(bar);
            if (region.cadenceQuarterBeats() != 0 || score.rests().stream().anyMatch(r -> r.measureIndex() == bar))
                continue;
            for (var staff : staffs) {
                float gap = staff.gap();
                if (staff.count() != 2 || staff.index() != 0 || gap < 10 || gap > 28
                        || staff.top() / height < region.top() - .04f
                        || staff.bottom() / height > region.bottom() + .04f) continue;
                var upper = columns(notes, bar, 0, region, width, height, gap);
                var lower = columns(notes, bar, 1, region, width, height, gap);
                if (lower.size() != 2 || upper.size() < 6 || upper.size() > 12) continue;
                if (lower.stream().anyMatch(column -> column.stream().noneMatch(h -> ordinary(h.note())
                        && h.note().beamCount() == 0 && h.note().unbeamedDurationBeats() == 1
                        && h.note().augmentationDots() == 1
                        && printedDot(raw, width, height, h, gap) && printedDot(prepared, width, height, h, gap)))) continue;
                var proved = new ArrayList<List<List<Head>>>();
                for (int pulse = 0; pulse < lower.size(); pulse++) {
                    float start = lower.get(pulse).get(0).x();
                    float end = pulse == 0 ? lower.get(1).get(0).x() : region.right() * width;
                    var group = upper.stream().filter(c -> c.get(0).x() >= start - gap * .7f
                            && c.get(0).x() < end - gap * .65f).toList();
                    if (group.size() != 6 || Math.abs(group.get(0).get(0).x() - start) > gap * .7f
                            || group.stream().flatMap(List::stream).anyMatch(h -> !upperHead(h.note()))
                            || group.stream().flatMap(List::stream).filter(h -> h.note().beamCount() == 2).count() < 3)
                        continue;
                    // A genuine upper dot contradicts this regular six-attack pulse. A tiny isolated speck does not.
                    if (group.stream().flatMap(List::stream).anyMatch(h -> h.note().augmentationDots() != 0
                            && (printedDot(raw, width, height, h, gap) || printedDot(prepared, width, height, h, gap))))
                        continue;
                    var stems = group.stream().map(c -> c.stream().max(Comparator.comparingDouble(Head::y))
                            .orElseThrow()).toList();
                    if (!regularSpacing(stems, gap) || !provesDoubleRail(stems, gap, raw, prepared, width, height)) continue;
                    proved.add(group);
                }
                if (proved.isEmpty()) continue;
                var rebuilt = replaceGroups(source, proved);
                if (rebuilt == source) continue;
                source = rebuilt;
                for (var group : proved) for (var chord : group) for (var head : chord) {
                    var updated = head.note().withBeamAndStem(2, 1, 0).withoutAugmentationDots();
                    if (!updated.equals(head.note())) {
                        edited.set(head.owner(), updated);
                        changed.add(head.owner());
                    }
                }
            }
        }
        return source == score.beamSource() ? score
                : score.withNotes(edited, IntStream.range(0, notes.size()).boxed().toList())
                        .withBeamSource(source).withClockContextSource(score.clockContextSource().withoutNoteObservations(changed));
    }

    private static boolean ordinary(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && note.staffCount() == 2 && note.tupletDivisor() == 1 && !note.crossStaffBeam()
                && !ScoreNoteTiming.grace(note) && note.leadingRestBeats() == 0 && note.followingRestBeats() == 0
                && note.augmentationDots() <= 1 && NoteOrnament.tremoloBeams(note.articulations()) == 0;
    }

    private static boolean upperHead(ScoreNoteEvent note) {
        return ordinary(note) && note.stemDirection() >= 0 && note.beamCount() <= 3
                && (note.beamCount() != 0 || note.unbeamedDurationBeats() == 1);
    }

    private static List<List<Head>> columns(List<ScoreNoteEvent> notes, int measure, int staff,
            MeasureRegion region, int width, int height, float gap) {
        var row = new ArrayList<Head>();
        for (int index = 0; index < notes.size(); index++) {
            var note = notes.get(index);
            if (note.measureIndex() != measure || note.staffIndex() != staff || note.staffCount() != 2) continue;
            row.add(new Head(index, note, (region.left() + note.positionInMeasure()
                    * (region.right() - region.left())) * width, note.pageY() * height));
        }
        row.sort(Comparator.comparingDouble(Head::x));
        var columns = new ArrayList<List<Head>>();
        for (var head : row) {
            if (columns.isEmpty() || head.x() - columns.get(columns.size() - 1).get(0).x() > gap * .62f)
                columns.add(new ArrayList<>());
            columns.get(columns.size() - 1).add(head);
        }
        return columns;
    }

    private static boolean regularSpacing(List<Head> stems, float gap) {
        for (int i = 1; i < stems.size(); i++) {
            float spacing = stems.get(i).x() - stems.get(i - 1).x();
            if (spacing < gap * 1.65f || spacing > gap * 3.5f) return false;
        }
        return true;
    }

    private static boolean printedDot(byte[] ink, int width, int height, Head head, float gap) {
        int left = Math.round(head.x() + .72f * gap), right = Math.round(head.x() + 2 * gap);
        int top = Math.round(head.y() - .8f * gap), bottom = Math.round(head.y() + .55f * gap);
        if (left < 0 || right >= width || top < 0 || bottom >= height) return false;
        var components = RawNumeralComponents.captureLongWindow(ink, width, height, left, top, right, bottom, 155);
        for (var part : components.components()) {
            int w = part.right - part.left + 1, h = part.bottom - part.top + 1;
            if (part.left > left && part.right < right && part.top > top && part.bottom < bottom
                    && w >= gap * .30f && w <= gap * .63f && h >= gap * .30f && h <= gap * .63f
                    && part.size() >= w * h * .62f && Math.abs(w - h) < gap * .2f) return true;
        }
        return false;
    }

    private static boolean provesDoubleRail(List<Head> stems, float gap, byte[] raw, byte[] prepared,
            int width, int height) {
        float middle = (stems.get(0).x() + stems.get(stems.size() - 1).x()) * .5f + gap * .4f;
        float highest = stems.stream().map(Head::y).min(Float::compare).orElseThrow();
        var samples = new ArrayList<Integer>();
        for (int i = 1; i < stems.size(); i++) {
            float left = stems.get(i - 1).x() + gap * .9f, right = stems.get(i).x() - gap * .30f;
            for (int sample = 0; sample < 7; sample++) samples.add(Math.round(left + (right - left) * sample / 6));
        }
        for (int distance = Math.round(gap * 2.2f); distance <= gap * 4.8f; distance++) {
            float y = highest - distance;
            for (int sl = -7; sl <= 7; sl++) {
                float slope = sl * .01f;
                if (!thickRail(new Track(middle, y, slope, 0, -1), 0, samples, raw, prepared, width, height)) continue;
                for (float separation = gap * .65f; separation <= gap * 1.15f; separation += .5f) {
                    var track = new Track(middle, y, slope, separation, -1);
                    if (!thickRail(track, 1, samples, raw, prepared, width, height)
                            || thickRail(track, 2, samples, raw, prepared, width, height)
                            || !lightChannel(track, -.55f, samples, raw, prepared, width, height, 1, 175, 3, 0, .75f)
                            || !lightChannel(track, 1.5f, samples, raw, prepared, width, height, 1, 175, 3, 0, .75f)
                            || !lightChannel(track, .5f, samples, raw, prepared, width, height, 2, 140, 2, 1, .70f))
                        continue;
                    if (stems.stream().allMatch(head -> shaft(head, track, gap, raw, prepared, width, height) >= .74f)
                            && cut(track, stems, gap, raw, prepared, width, height)) return true;
                }
            }
        }
        return false;
    }

    /** A staff line must not count as a thick beam, even when it is continuous below it. */
    private static boolean thickRail(Track track, int level, List<Integer> samples, byte[] raw, byte[] prepared,
            int width, int height) {
        int hits = 0, intervalHits = 0;
        for (int i = 0; i < samples.size(); i++) {
            int x = samples.get(i), y = Math.round(track.outer(x) - track.side() * level * track.separation());
            if (x < 1 || x >= width - 1 || y < 3 || y >= height - 3) return false;
            if (dark(raw, prepared, (y - 2) * width + x) && dark(raw, prepared, y * width + x)
                    && dark(raw, prepared, (y + 2) * width + x)) {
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

    private static boolean lightChannel(Track track, float level, List<Integer> samples, byte[] raw,
            byte[] prepared, int width, int height, int radius, int threshold, int intervalMinimum,
            int weakLimit, float coverage) {
        int hits = 0, intervalHits = 0, weakIntervals = 0;
        for (int i = 0; i < samples.size(); i++) {
            int x = samples.get(i), y = Math.round(track.outer(x) - track.side() * level * track.separation());
            if (x < 0 || x >= width || y < radius || y >= height - radius) return false;
            for (int dy = -radius; dy <= radius; dy++) {
                int at = (y + dy) * width + x;
                if (Math.min(raw[at] & 255, prepared[at] & 255) > threshold) {
                    hits++;
                    intervalHits++;
                    break;
                }
            }
            if (i % 7 == 6) {
                if (intervalHits < intervalMinimum && ++weakIntervals > weakLimit) return false;
                intervalHits = 0;
            }
        }
        return hits >= samples.size() * coverage;
    }

    private static boolean cut(Track track, List<Head> stems, float gap, byte[] raw, byte[] prepared,
            int width, int height) {
        float first = stems.get(0).x() + gap * .4f, last = stems.get(stems.size() - 1).x() + gap * .4f;
        for (int side : new int[] {-1, 1}) {
            float edge = side < 0 ? first : last;
            var samples = new ArrayList<Integer>();
            for (int i = 0; i < 7; i++) samples.add(Math.round(edge + side * gap * (.8f + i * .1f)));
            if (trackBand(track, 0, samples, raw, prepared, width, height)
                    || trackBand(track, 1, samples, raw, prepared, width, height)) return false;
        }
        return true;
    }

    private static ScoreBeamSource replaceGroups(ScoreBeamSource source, List<List<List<Head>>> runs) {
        var anchors = new HashSet<ScoreBeamSource.Anchor>();
        var completed = new ArrayList<ScoreBeamSource.Group>();
        for (var run : runs) {
            var columns = new ArrayList<ScoreBeamSource.Column>();
            for (var chord : run) {
                var members = new ArrayList<ScoreBeamSource.Anchor>();
                for (var head : chord) {
                    var origin = source.noteOrigins().get(head.owner());
                    if (origin.isEmpty() || !anchors.add(origin.get())) return source;
                    members.add(origin.get());
                }
                columns.add(new ScoreBeamSource.Column(members));
            }
            var first = columns.get(0).members().get(0);
            if (columns.stream().flatMap(c -> c.members().stream()).anyMatch(a -> a.pageIndex() != first.pageIndex()))
                return source;
            completed.add(new ScoreBeamSource.Group("paired-double:" + first.pageIndex() + ":" + first.noteIndex(),
                    columns, Collections.nCopies(columns.size() - 1, 3), List.of()));
        }
        if (anchors.stream().anyMatch(a -> source.noteOrigins().stream().filter(o -> o.isPresent() && o.get().equals(a)).count() != 1))
            return source;
        var retained = new ArrayList<ScoreBeamSource.Group>();
        for (var group : source.groups()) {
            var members = group.columns().stream().flatMap(c -> c.members().stream()).toList();
            if (members.stream().noneMatch(anchors::contains)) retained.add(group);
            else if (!anchors.containsAll(members) || group.tupletMark() != null || !group.hooks().isEmpty()) return source;
        }
        var detached = new ArrayList<ScoreBeamSource.Column>();
        for (var column : source.detachedColumns()) {
            if (column.members().stream().noneMatch(anchors::contains)) detached.add(column);
            else if (!anchors.containsAll(column.members())) return source;
        }
        if (completed.stream().anyMatch(g -> retained.stream().anyMatch(old -> old.id().equals(g.id())))) return source;
        retained.addAll(completed);
        return new ScoreBeamSource(retained, detached, source.noteOrigins());
    }
}
