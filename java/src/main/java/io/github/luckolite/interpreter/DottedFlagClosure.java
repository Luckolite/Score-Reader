// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;
import java.util.stream.IntStream;

/** Resolve detached flags only when every attack and rest on a single line closes the bar. */
final class DottedFlagClosure {
    private DottedFlagClosure() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] gray, int w, int h,
            List<PlayingTechniqueDetector.Staff> lines) {
        int count = lines.size();
        var notes = page.notes();
        if (count < 3 || count > 8 || notes.size() > 1024 || page.meterChanges().size() != 1
                || gray == null || w <= 0 || h <= 0 || gray.length != (long) w * h) return page;
        var meter = page.meterChanges().get(0);
        if (meter.measureIndex() != 0 || meter.denominator() != 4 || meter.numerator() > 6) return page;
        var silence = new TreeMap<Integer, Double>();
        for (var r : page.rests()) {
            if (r.staffCount() != count || r.staffIndex() < 0 || r.staffIndex() >= count) return page;
            silence.merge(r.measureIndex() * count + r.staffIndex(), r.durationBeats(), Double::sum);
        }
        if (silence.isEmpty()) return page;
        var rows = new TreeMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != count || n.staffIndex() < 0 || n.staffIndex() >= count
                    || n.measureIndex() < 0 || n.measureIndex() >= page.measures().size()) return page;
            int row = n.measureIndex() * count + n.staffIndex();
            if (silence.containsKey(row)) rows.computeIfAbsent(row, key -> new ArrayList<>()).add(i);
        }
        var owned = new BitSet();
        for (var group : page.beamSource().resolve().groups())
            for (var column : group.columns()) for (int i : column.owners()) owned.set(i);
        var raster = new Raster(gray, w, h);
        var edited = new ArrayList<>(notes);
        for (var ids : rows.values()) {
            var n = notes.get(ids.get(0));
            var line = lines.get(n.staffIndex());
            var bar = page.measures().get(n.measureIndex());
            if (ids.size() < 3 || ids.size() > 32 || line.index() != n.staffIndex() || line.count() != count
                    || !(line.gap() >= 9 && line.gap() <= 30) || bar.cadenceQuarterBeats() != 0
                    || n.measureIndex() == 0 && page.openingPickup()) continue;
            double rests = silence.get(n.measureIndex() * count + n.staffIndex());
            if (!(rests > 0 && rests < meter.numerator())) continue;
            ids.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            resolve(page, ids, owned, raster, bar, line.gap(), rests, meter.numerator(), edited);
        }
        return notes.equals(edited) ? page : page.withNotes(edited, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(page.clockContextSource());
    }

    private static void resolve(ScorePageInterpretation page, List<Integer> ids, BitSet owned,
            Raster g, MeasureRegion bar, float gap, double rests, int beats, List<ScoreNoteEvent> edited) {
        var notes = page.notes();
        var changes = new TreeMap<Integer, Integer>();
        double time = 0, attached = 0;
        float span = (bar.right() - bar.left()) * g.w;
        for (int start = 0, end; start < ids.size(); start = end) {
            var first = notes.get(ids.get(start));
            float x = bar.left() * g.w + span * first.positionInMeasure();
            float top = g.h, bottom = 0;
            int shafts = 0, direction = 0, flags = -1, max = 0;
            for (end = start; end < ids.size(); end++) {
                int id = ids.get(end);
                var n = notes.get(id);
                if ((n.positionInMeasure() - first.positionInMeasure()) * span > .29 * gap) break;
                if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || n.crossStaffBeam() || n.tupletDivisor() != 1 || ScoreNoteTiming.grace(n)
                        || n.augmentationDots() != first.augmentationDots() || n.boundaryTies() != 0
                        || n.leadingRestBeats() != first.leadingRestBeats()
                        || n.followingRestBeats() != first.followingRestBeats()) return;
                if (n.stemDirection() != 0) {
                    if (direction != 0 && (direction != n.stemDirection() || flags != n.beamCount())) return;
                    direction = n.stemDirection();
                    flags = n.beamCount();
                    shafts++;
                }
                max = Math.max(max, n.beamCount());
                top = Math.min(top, n.pageY() * g.h);
                bottom = Math.max(bottom, n.pageY() * g.h);
            }
            int count = end - start;
            if (count == 0) return;
            time += first.leadingRestBeats();
            attached += first.leadingRestBeats() + first.followingRestBeats();
            int target = -1;
            // The previous dotted value leaves one thirty-second before the next eighth boundary.
            if (first.augmentationDots() == 0 && time % .5 == .375 && max > 0 && max <= 3) {
                if (count >= 2 && direction == 1 && (max == 3 || g.triple(x, top, gap, false))) target = 3;
                if (count == 1 && direction == 0 && max == 2 && end < ids.size()
                        && notes.get(ids.get(end)).stemDirection() == -1 && g.triple(x, bottom, gap, true)) target = 3;
            }
            // A detached head can inherit a second flag from nearby ink. Two
            // independently anchored heads plus a closing rest must agree.
            if (count >= 3 && shafts == count - 1 && flags == 1 && max == 2 && end == ids.size()
                    && first.followingRestBeats() == .5 && first.augmentationDots() == 0) target = 1;
            double duration = target < 0 ? ScoreNoteTiming.writtenDurationBeats(first) : 1.0 / (1 << target);
            for (int j = start; j < end; j++) {
                int id = ids.get(j);
                var n = notes.get(id);
                if (target < 0) {
                    if (ScoreNoteTiming.writtenDurationBeats(n) != duration) return;
                } else if (n.beamCount() != target) {
                    if (owned.get(id) || page.clockContextSource().ownsNote(id) || n.tiedFromPrevious()
                            || n.unbeamedDurationBeats() > 1) return;
                    changes.put(id, target);
                }
            }
            time += duration + first.followingRestBeats();
        }
        if (time != beats || attached != rests) return;
        changes.forEach((id, flags) -> edited.set(id, notes.get(id).withBeamCount(flags)));
    }

    private record Raster(byte[] gray, int w, int h) {
        boolean triple(float x, float y, float gap, boolean down) {
            int hits = 0;
            for (int i = Math.round(x + (down ? -.35f : .72f) * gap);
                    i < x + (down ? .6f : 1.3f) * gap; i++) {
                if (i < 0 || i >= w) continue;
                int run = 0, bands = 0;
                float last = 0;
                for (int j = Math.round(1.2f * gap); j < 4.8f * gap; j++) {
                    int row = Math.round(y) + (down ? j : -j);
                    if (row < 0 || row >= h) break;
                    if ((gray[row * w + i] & 255) < 150) {
                        run++;
                        continue;
                    }
                    if (run >= (down ? .43 : .16) * gap && run <= (down ? .82 : .53) * gap) {
                        float center = j - run * .5f;
                        if (center - last < .48 * gap || center - last > 1.07 * gap) bands = 0;
                        last = center;
                        if (++bands == 3) { hits++; break; }
                    }
                    run = 0;
                }
            }
            return hits >= (down ? .45 : .11) * gap;
        }
    }
}
