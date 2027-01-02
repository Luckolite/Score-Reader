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

    // A return can disappear at the staff, especially on a displaced second.
    // The dotted rhythm identifies where to look, but never supplies missing ink.
    static ScorePageInterpretation shortFlags(ScorePageInterpretation page, byte[] labels, byte[] raw,
            int w, int h, List<PlayingTechniqueDetector.Staff> lines) {
        var notes = page.notes();
        int count = notes.isEmpty() ? 0 : notes.get(0).staffCount();
        if (count < 1 || count > 2 || notes.size() > 1024 || page.meterChanges().size() != 1
                || raw == null || labels == null || w < 1 || h < 1 || raw.length != (long) w * h
                || labels.length != raw.length || lines.size() < count) return page;
        var meter = page.meterChanges().get(0);
        if (meter.measureIndex() != 0 || meter.denominator() != 4 && meter.denominator() != 8
                || meter.quarterBeats() > 6) return page;
        boolean candidate = false;
        for (var n : notes) {
            if (n.staffCount() != count || n.staffIndex() < 0 || n.staffIndex() >= count
                    || n.measureIndex() < 0 || n.measureIndex() >= page.measures().size()) return page;
            if (n.beamCount() >= 2 || n.augmentationDots() == 1
                    || n.beamCount() == 0 && n.unbeamedDurationBeats() == 1 && n.stemDirection() == 1)
                candidate = true;
        }
        if (!candidate) return page;
        var rows = new TreeMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            rows.computeIfAbsent(n.measureIndex() * count + n.staffIndex(), k -> new ArrayList<>()).add(i);
        }
        for (var rest : page.rests()) {
            if (rest.staffCount() != count || rest.staffIndex() < 0 || rest.staffIndex() >= count) return page;
            rows.remove(rest.measureIndex() * count + rest.staffIndex());
        }
        var owned = new BitSet();
        for (var group : page.beamSource().resolve().groups())
            for (var column : group.columns()) for (int i : column.owners()) owned.set(i);
        var changes = new BitSet();
        var thirds = new BitSet();
        var ink = new Raster(raw, w, h);
        for (var ids : rows.values()) {
            var first = notes.get(ids.get(0));
            var bar = page.measures().get(first.measureIndex());
            PlayingTechniqueDetector.Staff line = null;
            for (var staff : lines) {
                if (staff.index() != first.staffIndex() || staff.count() != count) continue;
                float y = first.pageY() * h + first.staffStep() * .5f * staff.gap();
                if (Math.abs(y - staff.bottom()) > .55f * staff.gap()) continue;
                if (line != null) { line = null; break; }
                line = staff;
            }
            if (bar.cadenceQuarterBeats() != 0 || first.measureIndex() == 0 && page.openingPickup()
                    || line == null
                    || !(line.gap() >= 6 && line.gap() <= 30) || ids.size() < 3 || ids.size() > 48) continue;
            checkHooks(page, ids, owned, changes, thirds, labels, ink, bar,
                    line.gap(), meter.quarterBeats());
        }
        if (changes.isEmpty()) return page;
        var edited = new ArrayList<>(notes);
        for (int i = changes.nextSetBit(0); i >= 0; i = changes.nextSetBit(i + 1))
            edited.set(i, notes.get(i).withBeamDotsAndStem(thirds.get(i) ? 3 : notes.get(i).beamCount() + 1,
                    notes.get(i).augmentationDots(), notes.get(i).stemDirection(), 0));
        return page.withNotes(edited, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(page.clockContextSource());
    }

    // A missing flag on a dotted eighth adds exactly three sixteenths.
    // The separate sixteenth must independently show both returning strokes.
    private static long dottedPair(ScorePageInterpretation page, List<Integer> ids,
            BitSet owned, Raster ink, MeasureRegion bar, float gap) {
        if (gap < 10 || gap > 24) return 0;
        var notes = page.notes();
        float span = (bar.right() - bar.left()) * ink.w;
        long candidate = 0;
        for (int j = 0; j + 1 < ids.size(); j++) {
            int a = ids.get(j), b = ids.get(j + 1);
            var n = notes.get(a);
            var next = notes.get(b);
            if (n.beamCount() != 0 || n.unbeamedDurationBeats() != 1 || n.augmentationDots() != 1
                    || next.beamCount() != 2 || next.augmentationDots() != 0
                    || n.stemDirection() != -1 || next.stemDirection() != -1
                    || n.tiedFromPrevious() || next.tiedFromPrevious()
                    || n.boundaryTies() != 0 || next.boundaryTies() != 0
                    || owned.get(a) || owned.get(b) || page.clockContextSource().ownsNote(a)
                    || page.clockContextSource().ownsNote(b)
                    || (next.positionInMeasure() - n.positionInMeasure()) * span < 3 * gap
                    || j > 0 && (n.positionInMeasure() - notes.get(ids.get(j-1)).positionInMeasure()) * span < gap
                    || j + 2 < ids.size() && (notes.get(ids.get(j+2)).positionInMeasure()
                            - next.positionInMeasure()) * span < gap) continue;
            if (ink.returns(bar, n, gap) != 1 || ink.returns(bar, next, gap) != 2) continue;
            if (candidate != 0) return 0;
            candidate = 1L << j;
        }
        return candidate;
    }

    private static void checkHooks(ScorePageInterpretation page, List<Integer> ids, BitSet owned,
            BitSet changes, BitSet thirds, byte[] labels, Raster ink, MeasureRegion bar, float gap, double beats) {
        var notes = page.notes();
        float span = (bar.right() - bar.left()) * ink.w;
        double time = 0;
        boolean dotted = false, shortDotted = false;
        long mask = 0;
        for (int start = 0, end; start < ids.size(); start = end) {
            int index = ids.get(start);
            var n = notes.get(index);
            double value = ScoreNoteTiming.writtenDurationBeats(n);
            int direction = 0;
            for (end = start; end < ids.size(); end++) {
                var other = notes.get(ids.get(end));
                float dx = (other.positionInMeasure() - n.positionInMeasure()) * span;
                if (dx < -.2f * gap) return;
                if (dx > .2f * gap) {
                    if (dx < gap) return;
                    break;
                }
                if (other.kind() != ScoreNoteEvent.Kind.PITCHED || other.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || other.crossStaffBeam() || other.tupletDivisor() != 1 || ScoreNoteTiming.grace(other)
                        || other.leadingRestBeats() != 0 || other.followingRestBeats() != 0
                        || other.augmentationDots() != n.augmentationDots()
                        || ScoreNoteTiming.writtenDurationBeats(other) != value
                        || direction * other.stemDirection() < 0) return;
                if (other.stemDirection() != 0) direction = other.stemDirection();
            }
            if (end == start) return;
            // For a touching second the attack lies at the shaft between
            // the two heads. Follow that shaft rather than the outer edges.
            if (end == start + 2 && direction == 1 && n.beamCount() == 0 && n.unbeamedDurationBeats() == 1
                    && n.augmentationDots() <= 1 && !owned.get(index) && !page.clockContextSource().ownsNote(index)
                    && !n.tiedFromPrevious()) {
                int id = ids.get(start + 1);
                var other = notes.get(id);
                if (Math.abs(n.staffStep() - other.staffStep()) == 1 && !owned.get(id)
                        && !page.clockContextSource().ownsNote(id) && !other.tiedFromPrevious()
                        && other.beamCount() == 0 && other.unbeamedDurationBeats() == 1) {
                    float x = bar.left() * ink.w + span * n.positionInMeasure();
                    float y = Math.max(n.pageY(), other.pageY()) * ink.h;
                    var stem = PairedTremoloInk.stem(ink.gray, ink.w, ink.h, x - .6f * gap, y, gap, 1);
                    if (stem != null && Math.abs(stem.x() - x) <= .24f * gap
                            && FloatingTremoloPairs.printedUpFlag(ink.gray, ink.w, ink.h, stem, gap)
                            && !ink.doubleHook(labels, x - .58f * gap, y, gap, 1)) {
                        mask |= 3L << start;
                        value *= .5;
                    }
                }
            }
            // A single detached sixteenth following a dotted eighth must
            // show a second band with a separate white interval.
            if (dotted && value == .5 && n.beamCount() == 1 && n.augmentationDots() == 0
                    && end == start + 1 && direction != 0 && !owned.get(index)
                    && !page.clockContextSource().ownsNote(index) && !n.tiedFromPrevious()
                    && n.boundaryTies() == 0 && time % 1 == .75) {
                float x = bar.left() * ink.w + span * n.positionInMeasure();
                if (ink.doubleHook(labels, x, n.pageY() * ink.h, gap, direction)) {
                    mask |= 1L << start;
                    value = .25;
                }
            }
            // A dotted sixteenth and a thirty-second close the same half-beat.
            // Verify the third ribbon before shortening a detached attack.
            if (shortDotted && value == .25 && n.beamCount() == 2 && n.augmentationDots() == 0
                    && end == start + 1 && direction != 0 && !owned.get(index)
                    && !page.clockContextSource().ownsNote(index) && !n.tiedFromPrevious()
                    && n.boundaryTies() == 0 && time % .5 == .375) {
                float x = bar.left() * ink.w + span * n.positionInMeasure();
                float y = n.pageY() * ink.h;
                if (ink.triple(x, y, gap, direction < 0)
                        && PairedTremoloInk.stem(ink.gray, ink.w, ink.h, x, y, gap, direction) != null) {
                    mask |= 1L << start;
                    value = .125;
                }
            }
            shortDotted = n.augmentationDots() == 1 && value == .375;
            dotted = n.augmentationDots() == 1 && value == .75;
            time += value;
        }
        // Only inspect additional strokes when the written clock is
        // still overfull. Never adjust a partial, complete or tied group.
        if (mask == 0 && time == beats + .75) {
            mask = dottedPair(page, ids, owned, ink, bar, gap);
            if (mask != 0) time -= .75;
        }
        long extra = 0;
        if (time > beats && (time - beats) % .125 == 0 && gap >= 9 && gap <= 24) {
            for (int j = 0; j < ids.size(); j++) {
                int id = ids.get(j);
                var note = notes.get(id);
                int count = note.beamCount(), sign = note.stemDirection();
                if (count < 1 || count > 2 || note.augmentationDots() != 0 || Math.abs(sign) != 1
                        || (mask & (1L << j)) != 0 || owned.get(id) || page.clockContextSource().ownsNote(id)
                        || note.tiedFromPrevious() || note.boundaryTies() != 0
                        || j > 0 && (note.positionInMeasure()
                                - notes.get(ids.get(j - 1)).positionInMeasure()) * span < gap
                        || j + 1 < ids.size() && (notes.get(ids.get(j + 1)).positionInMeasure()
                                - note.positionInMeasure()) * span < gap) continue;
                float x = bar.left() * ink.w + span * note.positionInMeasure();
                var stem = PairedTremoloInk.stem(ink.gray, ink.w, ink.h, x, note.pageY() * ink.h, gap, sign);
                if (stem == null || Math.abs(stem.x() - x - sign * .55 * gap) > .22 * gap
                        || Math.abs(stem.endY() - stem.headY()) > 4.8 * gap) continue;
                // At small staff sizes a partial column is a substantial
                // fraction of a hook. Round only for a long shaft and a
                // separate third return in the symbol mask.
                boolean extended = Math.abs(stem.endY() - stem.headY()) >= 3.9 * gap
                        && symbolBands(labels, ink.w, ink.h, stem, gap, sign, true);
                double support = extended ? Math.max(2, Math.round(.23f * gap)) : .23 * gap;
                if (PairedTremoloInk.flagRibbons(ink.gray, ink.w, ink.h, stem, gap, sign, support, true)) {
                    extra |= 1L << j;
                    time -= count == 1 ? .375 : .125;
                } else if (count == 1 && symbolBands(labels, ink.w, ink.h, stem, gap, sign, false)
                        && PairedTremoloInk.doubleHook(ink.gray, ink.w, ink.h, stem, gap, sign, .31 * gap))
                    time -= .25;
                else continue;
                mask |= 1L << j;
                if (time < beats) return;
            }
        }
        if (time != beats || mask == 0) return;
        for (int j = 0; j < ids.size(); j++) {
            if ((mask & (1L << j)) != 0) changes.set(ids.get(j));
            if ((extra & (1L << j)) != 0) thirds.set(ids.get(j));
        }
    }

    /** An exact bar is already protected by shortFlags. In an overfull bar
     * recover only isolated, independently visible extra ribbons. */
    static ScorePageInterpretation compactFlags(ScorePageInterpretation page, byte[] gray, byte[] raw,
            int w, int h, List<PlayingTechniqueDetector.Staff> lines) {
        var notes = page.notes();
        if (notes.isEmpty() || notes.size() > 1024 || gray == raw || gray == null || raw == null
                || w < 1 || h < 1 || gray.length != (long) w * h || gray.length != raw.length
                || page.meterChanges().size() != 1 || lines.isEmpty()) return page;
        int count = notes.get(0).staffCount();
        var meter = page.meterChanges().get(0);
        if (count > 2 && meter.measureIndex() == 0)
            return DenseFlagClosure.opposedFlags(page, gray, raw, w, h, lines, meter);
        if (count < 1 || count > 2 || meter.measureIndex() != 0 || meter.quarterBeats() > 6
                || lines.stream().noneMatch(s -> s.gap() >= 5 && s.gap() <= 18)) return page;
        var rows = new TreeMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != count || n.staffIndex() < 0 || n.staffIndex() >= count
                    || n.measureIndex() < 0 || n.measureIndex() >= page.measures().size()) return page;
            rows.computeIfAbsent(n.measureIndex() * count + n.staffIndex(), k -> new ArrayList<>()).add(i);
        }
        var protectedNotes = new BitSet();
        for (var group : page.beamSource().resolve().groups())
            for (var column : group.columns()) for (int i : column.owners()) protectedNotes.set(i);
        var changes = new BitSet();
        var thirds = new BitSet();
        var returns = new BitSet();
        for (var ids : rows.values()) {
            var first = notes.get(ids.get(0));
            var bar = page.measures().get(first.measureIndex());
            if (bar.cadenceQuarterBeats() != 0 || first.measureIndex() == 0 && page.openingPickup()
                    || ids.size() < 4 || ids.size() > 48) continue;
            float gap = 0;
            for (var staff : lines) {
                if (staff.index() != first.staffIndex() || staff.count() != count) continue;
                float y = first.pageY() * h + first.staffStep() * .5f * staff.gap();
                if (Math.abs(y - staff.bottom()) > .55f * staff.gap()) continue;
                if (gap != 0) { gap = 0; break; }
                gap = staff.gap();
            }
            if (!(gap >= 5 && gap <= 18)) continue;
            float span = (bar.right() - bar.left()) * w;
            double time = 0;
            long blocked = 0;
            for (int j = 0; j < ids.size(); j++) {
                var n = notes.get(ids.get(j));
                if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || n.crossStaffBeam() || n.tupletDivisor() != 1 || ScoreNoteTiming.grace(n)) {
                    time = 0;
                    break;
                }
                if (j != 0) {
                    var previous = notes.get(ids.get(j - 1));
                    float dx = (n.positionInMeasure() - previous.positionInMeasure()) * span;
                    if (dx < gap) {
                        blocked |= 3L << (j - 1);
                        if (dx < -.2f * gap || ScoreNoteTiming.writtenDurationBeats(n)
                                != ScoreNoteTiming.writtenDurationBeats(previous)) { time = 0; break; }
                        continue;
                    }
                }
                time += ScoreNoteTiming.writtenDurationBeats(n);
            }
            if (time <= meter.quarterBeats()) continue;
            long mask = 0, triple = 0;
            for (int j = 0; j < ids.size(); j++) {
                int i = ids.get(j);
                var n = notes.get(i);
                int sign = n.stemDirection(), beams = n.beamCount();
                if ((blocked & (1L << j)) != 0 || beams < 1 || beams > 2 || sign == 0
                        || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.articulations() != 0
                        || protectedNotes.get(i) || page.clockContextSource().ownsNote(i)) continue;
                float x = bar.left() * w + span * n.positionInMeasure(), y = n.pageY() * h;
                int value = pairedHooks(gray, raw, w, h, x, y, gap, sign, beams);
                if (value <= beams) continue;
                time -= ScoreNoteTiming.writtenDurationBeats(n) * (1 - 1. / (1 << (value - beams)));
                if (time < meter.quarterBeats()) break;
                mask |= 1L << j;
                if (value == 3) triple |= 1L << j;
            }
            if (time < meter.quarterBeats()) continue;
            // A printed second shares one shaft between its heads. Only
            // the inner head gives the true flag-to-head distance.
            for (int j = 1; blocked != 0 && time > meter.quarterBeats() && j < ids.size(); j++) {
                long dyad = 3L << (j - 1);
                if ((blocked & dyad) != dyad) continue;
                int i = ids.get(j - 1), k = ids.get(j);
                var a = notes.get(i);
                var b = notes.get(k);
                if (a.positionInMeasure() != b.positionInMeasure()
                        || Math.abs(a.staffStep() - b.staffStep()) != 1
                        || Math.abs(Math.abs(a.pageY() - b.pageY()) * h - .5f * gap) > .2f * gap
                        || a.leadingRestBeats() != 0 || b.leadingRestBeats() != 0
                        || a.followingRestBeats() != 0 || b.followingRestBeats() != 0
                        || a.beamCount() != b.beamCount() || a.beamCount() > 1
                        || a.augmentationDots() != 0 || b.augmentationDots() != 0
                        || a.stemDirection() * b.stemDirection() < 0
                        || a.tiedFromPrevious() || b.tiedFromPrevious()
                        || (a.boundaryTies() | b.boundaryTies() | a.articulations() | b.articulations()) != 0
                        || protectedNotes.get(i) || protectedNotes.get(k)
                        || page.clockContextSource().ownsNote(i) || page.clockContextSource().ownsNote(k)
                        || j > 1 && (a.positionInMeasure() - notes.get(ids.get(j - 2)).positionInMeasure()) * span < gap
                        || j + 1 < ids.size() && (notes.get(ids.get(j + 1)).positionInMeasure()
                                - b.positionInMeasure()) * span < gap) continue;
                int sign = a.stemDirection() != 0 ? a.stemDirection() : b.stemDirection();
                double value = ScoreNoteTiming.writtenDurationBeats(a);
                if (sign == 0 || value != (a.beamCount() == 0 ? 1 : .5)
                        || time - value + .25 < meter.quarterBeats()) continue;
                float x = bar.left() * w + span * a.positionInMeasure() - sign * .53f * gap;
                float y = (sign > 0 ? Math.min(a.pageY(), b.pageY()) : Math.max(a.pageY(), b.pageY())) * h;
                if (pairedHooks(gray, raw, w, h, x, y, gap, sign, 1) != 2) continue;
                mask |= dyad;
                time -= value - .25;
            }
            // An outgoing tie can leave a fully visible flag underneath its note.
            // Allow that ownership only at the final attack, with an exact written close.
            if (time == meter.quarterBeats() + .25) {
                int last = ids.size() - 1;
                int id = ids.get(last);
                var n = notes.get(id);
                long bit = 1L << last;
                int ties = n.boundaryTies();
                if (ties != 0 && (ties & ~12) == 0 && !n.tiedFromPrevious()
                        && n.beamCount() == 1 && n.augmentationDots() == 0 && n.stemDirection() != 0
                        && n.articulations() == 0 && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0
                        && ((blocked | mask) & bit) == 0 && !protectedNotes.get(id)
                        && !page.clockContextSource().ownsNote(id)) {
                    float x = bar.left() * w + span * n.positionInMeasure();
                    if (pairedHooks(gray, raw, w, h, x, n.pageY() * h,
                            gap, n.stemDirection(), 1) == 2) {
                        mask |= bit;
                        time -= .25;
                    }
                }
            }
            if (time == meter.quarterBeats() + .125) {
                int candidate = -1;
                for (int j = ids.size() - 1; j >= 0; j--) {
                    int i = ids.get(j);
                    var n = notes.get(i);
                    long bit = 1L << j;
                    if (n.augmentationDots() != 1 || n.stemDirection() <= 0
                            || ((blocked | triple) & bit) != 0 || n.followingRestBeats() != 0
                            || n.leadingRestBeats() != 0 || protectedNotes.get(i)
                            || page.clockContextSource().ownsNote(i) || n.tiedFromPrevious()
                            || n.boundaryTies() != 0 || n.articulations() != 0) continue;
                    float x = bar.left() * w + span * n.positionInMeasure(), y = n.pageY() * h;
                    boolean space = (n.staffStep() & 1) != 0;
                    float right = bar.right() * w;
                    if (j + 1 < ids.size()) {
                        var next = notes.get(ids.get(j + 1));
                        int sign = next.stemDirection();
                        float sx = bar.left() * w + span * next.positionInMeasure(), sy = next.pageY() * h;
                        if (sign == 0 || sign > 0 && sy - y < 1.35f * gap) continue;
                        var shaft = PairedTremoloInk.stem(gray, w, h, sx, sy, gap, sign);
                        if (shaft == null || (shaft.endY() - y) * sign > 0
                                || (shaft.headY() - y) * sign < .5f * gap) continue;
                        var source = PairedTremoloInk.stem(raw, w, h, sx, sy, gap, sign);
                        if (source == null || source.x() != shaft.x() || (source.endY() - y) * sign > 0) continue;
                        // A lower following upstem leaves the entire intervening space visible.
                        right = sign > 0 ? sx : shaft.x() - 1;
                    }
                    if ((mask & bit) == 0 && (n.beamCount() != 2
                            || pairedHooks(gray, raw, w, h, x, y, gap, 1, 1) != 2)) continue;
                    if (flagReturn(gray, w, h, x, y, gap, right, space)
                            && flagReturn(raw, w, h, x, y, gap, right, space)) {
                        if (candidate >= 0) {
                            candidate = -1;
                            break;
                        }
                        candidate = j;
                    }
                }
                if (candidate >= 0) {
                    mask |= 1L << candidate;
                    returns.set(ids.get(candidate));
                }
            }
            for (int j = 0; j < ids.size(); j++) {
                if ((mask & (1L << j)) != 0) changes.set(ids.get(j));
                if ((triple & (1L << j)) != 0) thirds.set(ids.get(j));
            }
        }
        if (changes.isEmpty()) return DenseFlagClosure.apply(page, gray, raw, w, h, lines);
        var edited = new ArrayList<>(notes);
        for (int i = changes.nextSetBit(0); i >= 0; i = changes.nextSetBit(i + 1))
            edited.set(i, notes.get(i).withBeamDotsAndStem(thirds.get(i) ? 3 : 2,
                    returns.get(i) ? 0 : notes.get(i).augmentationDots(),
                    notes.get(i).stemDirection(), 0));
        var completed = page.withNotes(edited, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(page.clockContextSource());
        return DenseFlagClosure.apply(completed, gray, raw, w, h, lines);
    }

    // A curled flag may cross the staff and end inside the dot search window.
    // Keep any detached ink, even when it is present on only one plane.
    private static boolean flagReturn(byte[] ink, int w, int h, float x, float y,
            float gap, float right, boolean space) {
        int from = Math.round(x + .84f * gap), to = (int) Math.floor(right);
        int top = Math.round(y - (space ? 1.15f : 1.35f) * gap), bottom = Math.round(y + .72f * gap);
        if (from < 0 || to >= w || top < 0 || bottom >= h
                || right - x < 1.8f * gap || right - x > 2.45f * gap) return false;
        int tip = -1;
        for (int j = top; j <= bottom; j++) {
            float offset = (y - j) / gap;
            boolean rule = Math.abs(offset - (space ? .5f : Math.round(offset))) < .14f;
            if (!space && rule && offset > .8f) continue;
            int left = -1, last = -1;
            for (int i = from; i <= to; i++) {
                int value = ink[j * w + i] & 255;
                if (value > 195 || rule && value >= 80)
                    continue;
                if (left < 0) left = i;
                last = i;
            }
            if (offset > (space ? .34f : .54f)) {
                if (left < x + 1.1f * gap || last > x + 1.8f * gap || last - left > .29f * gap
                        || tip >= 0 && Math.abs(tip - left) > 1) return false;
                tip = left;
            } else if (last >= 0 && (offset < (space ? .18f : .32f) || Math.abs(tip - left) > 1
                    || last - left > .24f * gap)) return false;
        }
        return true;
    }


    private static int pairedHooks(byte[] gray, byte[] raw, int w, int h,
            float x, float y, float gap, int sign, int beams) {
        var shaft = PairedTremoloInk.stem(gray, w, h, x, y, gap, sign);
        if (shaft == null || Math.abs(shaft.x() - x - sign * .53f * gap) > .23f * gap) return beams;
        float length = sign * (shaft.headY() - shaft.endY()) / gap;
        if (length < 3 || length > 4.8f) return beams;
        var source = PairedTremoloInk.stem(raw, w, h, x, y, gap, sign);
        if (source == null || Math.abs(source.x() - shaft.x()) > .15f * gap
                || Math.abs(source.endY() - shaft.endY()) > .2f * gap) return beams;
        boolean third = length >= 3.8f;
        if (!third && beams == 2) return beams;
        // The final pixel of a downsampled stem can sit one row inside or
        // outside its printed end. Both planes must agree at a common phase.
        for (int delta : new int[]{0, -1, 1}) {
            var a = delta == 0 ? shaft : new PairedTremoloInk.Stem(
                    shaft.x(), shaft.headY(), shaft.endY() + delta);
            var b = delta == 0 ? source : new PairedTremoloInk.Stem(
                    source.x(), source.headY(), source.endY() + delta);
            if (PairedTremoloInk.flagRibbons(gray, w, h, a, gap, sign, 2, third)
                    && PairedTremoloInk.flagRibbons(raw, w, h, b, gap, sign, 2, third))
                return third ? 3 : 2;
        }
        return beams;
    }

    private static boolean symbolBands(byte[] labels, int width, int height,
            PairedTremoloInk.Stem stem, float gap, int sign, boolean third) {
        int first = Math.round(.27f * gap), second = Math.round(1.06f * gap), last = Math.round(1.86f * gap);
        int hits = 0, reach = Math.round(.76f * gap);
        int far = stem.endY() + sign * (reach + (third ? last : second));
        if (far < 0 || far >= height || stem.x() + reach >= width) return false;
        for (int dx = Math.round(.25f * gap); dx <= reach; dx++) {
            int at = (stem.endY() + sign * dx) * width + stem.x() + dx;
            if (labels[at + sign * first * width] == OmrMeasurePostProcessor.SYMBOL
                    && labels[at + sign * second * width] == OmrMeasurePostProcessor.SYMBOL
                    && (!third || labels[at + sign * last * width] == OmrMeasurePostProcessor.SYMBOL)) hits++;
        }
        return hits >= .18f * gap;
    }

    private record Raster(byte[] gray, int w, int h) {
        int returns(MeasureRegion bar, ScoreNoteEvent n, float gap) {
            int x = Math.round(w * (bar.left() + (bar.right() - bar.left()) * n.positionInMeasure()));
            int y = Math.round(h * n.pageY());
            var stem = PairedTremoloInk.stem(gray, w, h, x, y, gap, -1);
            if (stem == null || stem.endY() - y < 3 * gap || stem.endY() - y > 4.3f * gap) return 0;
            return ReturningDownFlags.count(gray, w, h, x, y, gap);
        }

        boolean doubleHook(byte[] labels, float x, float y, float gap, int direction) {
            if (!Float.isFinite(x + y) || Math.abs(direction) != 1) return false;
            int axis = Math.round(x + direction * .58f * gap);
            int row = Math.round(y);
            if (axis < gap || axis + gap >= w || row < 0 || row >= h
                    || row - direction * 4 * gap < 0 || row - direction * 4 * gap >= h) return false;
            int shaft = 0;
            for (int i = axis - 1; i <= axis + 1; i++) {
                int dark = 0;
                for (int j = 0; j < 3 * gap; j++)
                    if ((gray[(row - direction * j) * w + i] & 255) < 192) dark++;
                shaft = Math.max(shaft, dark);
            }
            if (shaft < 2.5f * gap) return false;
            int run = 0;
            for (int i = axis + Math.round(.22f * gap); i <= axis + Math.round(.73f * gap); i++) {
                int start = 0, end = 0;
                float previous = 0;
                boolean clear = false, pair = false;
                for (int j = Math.round(gap); j < Math.round(4 * gap); j++) {
                    int p = (row - direction * j) * w + i;
                    if (labels[p] == OmrMeasurePostProcessor.SYMBOL && (gray[p] & 255) < 165) {
                        if (start == 0) start = j;
                        continue;
                    }
                    if (start != 0) {
                        if (j - start >= .14f * gap && j - start <= .63f * gap) {
                            float middle = (j + start) * .5f;
                            if (clear && start - end >= .1f * gap && previous >= 1.33f * gap
                                    && previous <= 2.75f * gap && middle >= 2.05f * gap && middle <= 3.66f * gap
                                    && middle - previous >= .48f * gap && middle - previous <= 1.15f * gap) {
                                pair = true;
                                break;
                            }
                            previous = middle;
                            end = j;
                            clear = false;
                        }
                        start = 0;
                    }
                    if ((gray[p] & 255) > 182) clear = true;
                }
                run = pair ? run + 1 : 0;
                if (run >= .23f * gap) return true;
            }
            return false;
        }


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
