// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;

/** A dotted pulse in several parts can locate a rest inside a continuous beam. */
final class InterruptedCompoundBeam {
    private InterruptedCompoundBeam() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] ink, int w, int h,
            List<PlayingTechniqueDetector.Staff> lines) {
        int count = lines.size();
        if (count < 4 || count > 8 || page.notes().size() > 1024 || page.meterChanges().size() != 1
                || ink == null || w <= 0 || h <= 0 || ink.length != (long) w * h) return page;
        var meter = page.meterChanges().get(0);
        if (meter.measureIndex() != 0 || meter.numerator() != 6 || meter.denominator() != 8) return page;
        for (int i = 0; i < count; i++) {
            var line = lines.get(i);
            if (line.index() != i || line.count() != count || !(line.gap() >= 10 && line.gap() <= 26)) return page;
        }
        var raster = new Raster(ink, w, h);
        if (page.notes().size() < 4) return page;
        var rows = new java.util.TreeMap<Integer, List<Integer>>();
        for (int i = 0; i < page.notes().size(); i++) {
            var n = page.notes().get(i);
            rows.computeIfAbsent(n.measureIndex(), key -> new ArrayList<>()).add(i);
        }
        var occupied = new BitSet();
        for (var r : page.rests()) if (r.measureIndex() >= 0 && r.measureIndex() < page.measures().size())
            occupied.set(r.measureIndex());
        var notes = new ArrayList<>(page.notes());
        var rests = new ArrayList<>(page.rests());
        var removed = new BitSet();
        boolean changed = false;
        for (var entry : rows.entrySet()) {
            int m = entry.getKey();
            if (m < 0 || m >= page.measures().size() || (m == 0 && page.openingPickup())
                    || page.measures().get(m).cadenceQuarterBeats() != 0) continue;
            var bar = page.measures().get(m);
            float span = (bar.right() - bar.left()) * w;
            if (!(span > 0)) continue;
            var pulse = new Pulse(raster, lines, bar.left() * w, span);
            if (pulse.closingPair(page, entry.getValue(), notes)) {
                changed = true;
                continue;
            }
            if (!occupied.get(m) && pulse.trailingRests(page, entry.getValue(), notes, rests, removed)) {
                changed = true;
                continue;
            }
            if (!pulse.solo(page, entry.getValue())) {
                if (occupied.get(m)) continue;
                pulse.aliases.clear();
                pulse.existing = false;
                if (!pulse.read(page, entry.getValue())) continue;
            }
            changed = true;
            for (var row : pulse.support) {
                var first = notes.get(row.get(0));
                var held = notes.get(row.get(1));
                if (first.staffStep() == 3 && first.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FLAT
                        && held.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FLAT && held.tiedFromPrevious()
                        && repeatDots(ink,w,h,bar.left()*w,bar.left()*w+span*first.positionInMeasure(),
                                first.pageY()*h,lines.get(first.staffIndex()).gap())) {
                    notes.set(row.get(0),first.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FROM_KEY));
                    notes.set(row.get(1),held.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FROM_KEY));
                }
                for (int k = 0; k < 3; k++) {
                    int index = row.get(k);
                    var n = notes.get(index);
                    // A missing direction survives read() only with a verified upstem.
                    notes.set(index, n.withBeamDotsAndStem(k == 2 ? 1 : 0, k == 0 ? 1 : 0,
                            n.stemDirection() == 0 ? 1 : n.stemDirection(), k == 2 ? 0 : 1));
                }
            }
            removed.or(pulse.aliases);
            int id = pulse.lead.get(pulse.lead.size() - 3);
            var second = notes.get(id);
            if (pulse.lead.size() == 3) notes.add(second.withBeamDotsAndStem(1, 0, 1, 0).withPositionInMeasure(pulse.first)
                    .withArticulations(0).withFollowingRest(0));
            else {
                int opening = pulse.lead.get(0);
                if (notes.get(opening).beamCount() == 2) notes.set(opening, notes.get(opening).withBeamCount(1));
            }
            notes.set(id, second.withBeamDotsAndStem(1, 0, 1, 0).withFollowingRest(.25f));
            int shortNote = pulse.lead.get(pulse.lead.size() - 2);
            notes.set(shortNote, notes.get(shortNote).withBeamCount(2));
            int close = pulse.lead.get(pulse.lead.size() - 1);
            notes.set(close, notes.get(close).withBeamDotsAndStem(0, 1, 1, 1));
            if (pulse.falseFlat) {
                notes.set(shortNote, notes.get(shortNote).withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FROM_KEY));
                notes.set(close, notes.get(close).withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FROM_KEY));
            }
            if (!pulse.existing) rests.add(new ScoreRestEvent(m, pulse.rest, second.pageY() - lines.get(second.staffIndex()).gap() / h,
                    2f * lines.get(second.staffIndex()).gap() / h, second.staffIndex(), count, .25));
        }
        if (!changed) return page;
        var owners = new ArrayList<Integer>();
        for (int j = 0; j < notes.size(); j++) if (!removed.get(j)) owners.add(j);
        owners.sort(Comparator.comparingInt((Integer i) -> notes.get(i).measureIndex())
                .thenComparingDouble(i -> notes.get(i).positionInMeasure()));
        var edited = owners.stream().map(notes::get).toList();
        owners.replaceAll(i -> i < page.notes().size() ? i : -1);
        return page.withNotes(edited, owners).withRests(rests)
                .withClockContextSource(page.clockContextSource().afterNoteInsertions(owners).withRestCount(rests.size()));
    }

    private static final class Pulse {
        final Raster g;
        final List<PlayingTechniqueDetector.Staff> lines;
        final float left, span;
        final BitSet aliases = new BitSet();
        final List<List<Integer>> support = new ArrayList<>();
        List<Integer> lead;
        float first, rest;
        boolean existing, falseFlat;

        Pulse(Raster raster, List<PlayingTechniqueDetector.Staff> lines, float left, float span) {
            g = raster;
            this.lines = lines;
            this.left = left;
            this.span = span;
        }

        // In a lone part a stray flag shortens a dotted beat. Check the bare
        // shaft and both printed rests completing the second beat.
        boolean closingPair(ScorePageInterpretation page, List<Integer> row, List<ScoreNoteEvent> notes) {
            if (row.size() != 2) return false;
            int first = row.get(0);
            var a = notes.get(first);
            var b = notes.get(row.get(1));
            int staff = a.staffIndex();
            if (staff < 0 || staff >= lines.size() || a.positionInMeasure() >= .2f
                    || b.positionInMeasure() <= .32f || b.positionInMeasure() >= .56f) return false;
            ScoreRestEvent tail = null;
            for (var rest : page.rests()) {
                if (rest.measureIndex() != a.measureIndex() || rest.staffIndex() != staff) continue;
                if (tail != null || rest.staffCount() != lines.size() || rest.kind() != ScoreRestEvent.Kind.LITERAL
                        || rest.durationBeats() != .5 || rest.positionInMeasure() <= b.positionInMeasure()) return false;
                tail = rest;
            }
            // One surviving eighth rest need not veto the other printed hook.
            // Its saved position must agree with one of the two separate shapes.
            boolean splitFlag = tail != null && a.beamCount() == 0 && a.unbeamedDurationBeats() == 1
                    && a.augmentationDots() == 0 && b.beamCount() == 2 && b.augmentationDots() == 0;
            if (tail != null && (a.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || b.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || a.kind() != ScoreNoteEvent.Kind.PITCHED || b.kind() != ScoreNoteEvent.Kind.PITCHED)) return false;
            for (int id : row) {
                var n = notes.get(id);
                if (n.staffIndex() != staff || n.staffCount() != lines.size() || n.stemDirection() == 0
                        || !splitFlag && (n.beamCount() != 1 || n.augmentationDots() != (n == a && tail != null ? 1 : 0))
                        || n.tupletDivisor() != 1 || n.boundaryTies() != 0 || n.tiedFromPrevious() || n.crossStaffBeam()
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != (n == b && tail != null ? .5f : 0)
                        || ScoreNoteTiming.grace(n) || page.clockContextSource().ownsNote(id)) return false;
            }
            var line = lines.get(staff);
            float gap = line.gap(), x = left + span * a.positionInMeasure(), y = a.pageY() * g.h;
            if (!g.dot(x, y, gap, a.staffStep()) || !g.bareStem(x, y, gap, a.stemDirection())) return false;
            if (splitFlag && (b.stemDirection() != 1 || !g.singleReturn(
                    left + span * b.positionInMeasure(), b.pageY() * g.h, gap))) return false;
            float start = left + span * b.positionInMeasure() + 2 * gap;
            float end = left + span - gap;
            for (float v = line.top() + .6f * gap; v < line.top() + 1.6f * gap; v++) {
                for (float u = start; u < end - 2 * gap; u++) {
                    if (!g.restHook(u, v, gap)) continue;
                    for (float t = u + 2 * gap; t < Math.min(end, u + 5 * gap); t++) {
                        if (!g.restHook(t, v, gap)) continue;
                        if (tail != null) {
                            float saved = left + span * tail.positionInMeasure();
                            if (Math.min(Math.abs(u - saved), Math.abs(t - saved)) > .55f * gap) continue;
                        }
                        if (splitFlag) notes.set(row.get(1), b.withBeamDotsAndStem(1, 0, b.stemDirection(), 0));
                        notes.set(first, a.withBeamDotsAndStem(0, 1, a.stemDirection(), 1));
                        return true;
                    }
                }
            }
            return false;
        }

        // A hanging eighth rest can be read as a stemless flagged head on the fourth line.
        // Require a second copy, an independently printed dot and a complete compound bar.
        boolean trailingRests(ScorePageInterpretation page, List<Integer> row, List<ScoreNoteEvent> notes,
                List<ScoreRestEvent> rests, BitSet removed) {
            for (int id : row) {
                var tail = notes.get(id);
                int staff = tail.staffIndex();
                if (staff < 0 || staff >= lines.size() || tail.staffCount() != lines.size()
                        || tail.staffStep() != 6 || tail.positionInMeasure() < .72f || tail.stemDirection() != 0
                        || tail.beamCount() != 1 || tail.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || tail.tupletDivisor() != 1 || tail.augmentationDots() != 0 || tail.boundaryTies() != 0
                        || tail.articulations() != 0 || tail.tiedFromPrevious() || tail.crossStaffBeam()
                        || page.clockContextSource().ownsNote(id)) continue;
                int first = -1, second = -1, count = 0;
                for (int j : row) {
                    var n = notes.get(j);
                    if (n.staffIndex() != staff || j == id) continue;
                    count++;
                    if (n.staffCount() != lines.size() || n.stemDirection() == 0 || n.beamCount() != 1
                            || n.augmentationDots() != 0 || n.tupletDivisor() != 1 || n.followingRestBeats() != 0
                            || n.leadingRestBeats() != 0 || ScoreNoteTiming.grace(n)) continue;
                    if (n.positionInMeasure() < .2f) first = j;
                    if (n.positionInMeasure() > .32f && n.positionInMeasure() < .56f) second = j;
                }
                if (count != 2 || first < 0 || second < 0) continue;
                var opening = notes.get(first);
                float gap = lines.get(staff).gap(), y = tail.pageY() * g.h;
                float x = left + span * tail.positionInMeasure();
                if (!g.dot(left + span * opening.positionInMeasure(), opening.pageY()*g.h, gap, opening.staffStep())
                        || !g.restHook(x, y, gap)) continue;
                float low = Math.max(x-5*gap, left + span * notes.get(second).positionInMeasure() + 2*gap);
                for (float prior = x-2*gap; prior >= low; prior--) {
                    if (!g.restHook(prior, y, gap)) continue;
                    notes.set(first, opening.withBeamDotsAndStem(0, 1, opening.stemDirection(), 1));
                    removed.set(id);
                    for (float center : new float[]{prior, x})
                        rests.add(new ScoreRestEvent(tail.measureIndex(), (center-left)/span, tail.pageY(),
                                2*gap/g.h, staff, lines.size(), .5));
                    return true;
                }
            }
            return false;
        }

        // A lone active part has no shared onset grid. Require all four heads,
        // a printed terminal dot and a local double beam at the third shaft.
        boolean solo(ScorePageInterpretation page, List<Integer> ids) {
            if (ids.size() < 4 || ids.size() > lines.size() + 3) return false;
            var notes = page.notes();
            var active = new ArrayList<Integer>();
            for (int id : ids) {
                var n = notes.get(id);
                if (n.stemDirection() == 0) continue;
                if (n.staffCount() != lines.size() || n.staffIndex() < 0 || n.staffIndex() >= lines.size()
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || n.stemDirection() != 1 || n.crossStaffBeam() || n.tupletDivisor() != 1
                        || n.tiedFromPrevious() || n.leadingRestBeats() != 0
                        || (n.followingRestBeats() != 0 && n.followingRestBeats() != .25f) || ScoreNoteTiming.grace(n)
                        || page.clockContextSource().ownsNote(id)) return false;
                active.add(id);
            }
            if (active.size() != 4) return false;
            active.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var a = notes.get(active.get(0));
            var b = notes.get(active.get(1));
            var c = notes.get(active.get(2));
            var d = notes.get(active.get(3));
            boolean propagatedFlat = c.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FLAT
                    && d.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FLAT;
            for (int id : ids) {
                var n = notes.get(id);
                if (n.staffIndex() == a.staffIndex() && n.stemDirection() == 0) {
                    float gap = lines.get(a.staffIndex()).gap();
                    if (!aliases.isEmpty() || n.staffStep() - c.staffStep() != 6 || n.beamCount() != 2
                            || n.staffCount() != lines.size() || n.tiedFromPrevious() || n.crossStaffBeam()
                            || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.augmentationDots() != 0
                            || n.tupletDivisor() != 1 || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                            || Math.abs((c.pageY()-n.pageY()) * g.h / gap - 3) > .35f
                            || n.boundaryTies() != 0 || n.articulations() != 0 || n.writtenAccidental() != 2
                            || page.clockContextSource().ownsNote(id)
                            || Math.abs(n.positionInMeasure()-c.positionInMeasure()) * span > .8f*gap) return false;
                    aliases.set(id);
                    continue;
                }
                if ((n.boundaryTies() != 0 && n != a) || (n.followingRestBeats() != 0 && n != b)) return false;
                if (n.staffIndex() == a.staffIndex() && (n.staffStep() != a.staffStep()
                        || n.writtenAccidental() != (propagatedFlat && (n == c || n == d)
                                ? ScoreNoteEvent.ACCIDENTAL_FLAT : ScoreNoteEvent.ACCIDENTAL_FROM_KEY)
                        || n.augmentationDots() > (n == d ? 1 : 0))) return false;
                if (n.staffIndex() != a.staffIndex() && (n.stemDirection() != 0 || n.beamCount() != 0)) return false;
            }
            for (var r : page.rests()) {
                if (r.measureIndex() != a.measureIndex() || r.staffIndex() != a.staffIndex()) continue;
                if (existing || r.staffCount() != lines.size() || r.durationBeats() != .25 || b.followingRestBeats() != .25f
                        || r.positionInMeasure() <= b.positionInMeasure() || r.positionInMeasure() >= c.positionInMeasure())
                    return false;
                existing = true;
            }
            if (!existing && b.followingRestBeats() != 0) return false;
            if (existing && b.beamCount() == 1 && c.beamCount() == 2 && d.augmentationDots() == 1) return false;
            if (a.beamCount() != 1 || b.beamCount() < 1 || b.beamCount() > 2 || c.beamCount() < 1 || c.beamCount() > 2
                    || d.beamCount() != 0 || d.unbeamedDurationBeats() != 1) return false;
            float gap = lines.get(a.staffIndex()).gap(), y = d.pageY() * g.h;
            if ((b.positionInMeasure() - a.positionInMeasure()) * span < 2 * gap
                    || (c.positionInMeasure() - b.positionInMeasure()) * span < 3 * gap
                    || (d.positionInMeasure() - c.positionInMeasure()) * span < 1.7 * gap) return false;
            float x = left + c.positionInMeasure() * span;
            rest = (b.positionInMeasure() + c.positionInMeasure()) * .5f;
            if (!g.dot(left + d.positionInMeasure() * span, y, gap, d.staffStep())
                    || !g.interrupted(left + a.positionInMeasure() * span, x, left + rest * span, y, gap)) return false;
            // The rest between the second and third attacks may have been
            // assigned to both following notes as a carried accidental.
            if (propagatedFlat && (!g.restTail(left + rest * span, y, gap)
                    || !g.clearAbove(x, c.pageY() * g.h, gap)
                    || !g.clearAbove(left + d.positionInMeasure() * span, y, gap))) return false;
            falseFlat = propagatedFlat;
            lead = active;
            return true;
        }

        // In an ensemble the matching accompaniment can supply the missing
        // downbeat, provided a head and stem also survive on the leading row.
        boolean read(ScorePageInterpretation page, List<Integer> ids) {
            int size = lines.size();
            if (ids.size() < 3 * size || ids.size() > 4 * size + 2) return false;
            var parts = new ArrayList<List<Integer>>();
            for (int k = 0; k < size; k++) parts.add(new ArrayList<>());
            var notes = page.notes();
            for (int i : ids) {
                var n = notes.get(i);
                int k = n.staffIndex();
                if (k < 0 || k >= size || n.staffCount() != size || n.kind() != ScoreNoteEvent.Kind.PITCHED
                        || n.crossStaffBeam() || n.tupletDivisor() != 1 || n.boundaryTies() != 0
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || page.clockContextSource().ownsNote(i)) return false;
                var line = lines.get(k);
                float x = left + span * n.positionInMeasure();
                if (k == size - 1 && (n.pageY() * g.h > line.bottom() + line.gap() * 1.4
                        && g.dynamic(n, line, x) || terminalWedge(g.ink, g.w, g.h, line, left + span, x, n)))
                    aliases.set(i);
                else parts.get(k).add(i);
            }
            float middle = 0, end = 0;
            for (int k = 0; k < size; k++) {
                var row = parts.get(k);
                row.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
                if (row.size() == 4) {
                    var contact = notes.get(row.get(0));
                    var attack = notes.get(row.get(1));
                    if (repeatContact(g.ink, g.w, g.h, lines.get(k), left, span, contact, attack))
                        aliases.set(row.remove(0));
                }
                if (row.size() < 3) return false;
                var a = notes.get(row.get(0));
                var b = notes.get(row.get(1));
                var c = notes.get(row.get(2));
                float gap = lines.get(k).gap();
                if (row.size() != 3 || b.positionInMeasure() < .42f || a.positionInMeasure() > .2f || c.augmentationDots() == 1) {
                    if (lead != null) return false;
                    lead = row;
                    continue;
                }
                for (int index : row) {
                    var n = notes.get(index);
                    if (ScoreNoteTiming.grace(n) || n.unbeamedDurationBeats() > 1
                            || n.visualSize() != ScoreNoteEvent.VisualSize.FULL) return false;
                }
                if (a.positionInMeasure() > .2 || b.positionInMeasure() > .72 || c.positionInMeasure() < .8
                        || a.staffStep() != b.staffStep() || a.tiedFromPrevious() || c.tiedFromPrevious()
                        || a.beamCount() > 1 || c.beamCount() > 2
                        || b.beamCount() > 1 && !g.bareStem(left + b.positionInMeasure() * span, b.pageY() * g.h, gap, b.stemDirection())
                        || b.augmentationDots() > 0 || c.augmentationDots() > 0
                        || a.stemDirection() == 0 || b.stemDirection() == 0 || c.stemDirection() == 0
                        && (c.beamCount() != 1 || !g.shaft(left + span * c.positionInMeasure(), c.pageY() * g.h, gap))
                        || !g.dot(left + span * a.positionInMeasure(), a.pageY() * g.h, gap, a.staffStep())) return false;
                if (!support.isEmpty() && (Math.abs(first - a.positionInMeasure()) * span > gap * .55
                        || Math.abs(middle - b.positionInMeasure()) * span > gap * .55
                        || Math.abs(end - c.positionInMeasure()) * span > gap * .55)) return false;
                first = a.positionInMeasure();
                middle = b.positionInMeasure();
                end = c.positionInMeasure();
                support.add(row);
            }
            if (lead == null || support.size() < 3) return false;
            var last = notes.get(lead.get(lead.size() - 1));
            float gap = lines.get(last.staffIndex()).gap();
            if (Math.abs(middle - last.positionInMeasure()) * span > .55 * gap
                    || last.augmentationDots() > 1 || last.beamCount() > 1 || last.unbeamedDurationBeats() > 1) return false;
            float close = left + last.positionInMeasure() * span;
            if ((last.augmentationDots() != 1 || last.beamCount() != 0)
                    && (!g.dot(close, last.pageY() * g.h, gap, last.staffStep())
                    || !g.bareStem(close, last.pageY() * g.h, gap, 1))) return false;
            for (int id : lead) {
                var n = notes.get(id);
                if ((ScoreNoteTiming.grace(n) || n.stemDirection() == 0 || n.stemDirection() == -1 && n.staffStep() - last.staffStep() == 2)
                        && n.positionInMeasure() > first && n.positionInMeasure() < middle) aliases.set(id);
            }
            lead.removeIf(aliases::get);
            int count = lead.size();
            if (count < 3 || count > 4) return false;
            for (int i = 0; i < count; i++) {
                var n = notes.get(lead.get(i));
                if (n.staffStep() != last.staffStep() || n.tiedFromPrevious() || n.stemDirection() != 1
                        || (i < count - 1 && n.augmentationDots() > 0 && (i != count - 3
                        || n.augmentationDots() != 1 || g.dot(left + span * n.positionInMeasure(), n.pageY() * g.h,
                                gap, n.staffStep())))
                        || i < count - 1 && (n.beamCount() < 1 || n.beamCount() > (i == count - 2 ? 3 : 2)
                        || i == 0 && count == 4 && n.beamCount() == 2
                        && !g.singleOpening(left + span * n.positionInMeasure(),
                                left + span * notes.get(lead.get(1)).positionInMeasure(), n.pageY() * g.h, gap))
                        || ScoreNoteTiming.grace(n)) return false;
            }
            float second = notes.get(lead.get(count - 3)).positionInMeasure();
            float third = notes.get(lead.get(count - 2)).positionInMeasure();
            if (count == 4 && Math.abs(first - notes.get(lead.get(0)).positionInMeasure()) * span > .6 * gap
                    || (second - first) * span < 2 * gap || (third - second) * span < 3 * gap
                    || (middle - third) * span < 1.7 * gap) return false;
            rest = (second + third) * .5f;
            boolean hasRestAlias = false, hasBeamAlias = false;
            for (int id : ids) {
                if (!aliases.get(id)) continue;
                var n = notes.get(id);
                if (n.staffIndex() != last.staffIndex()) continue;
                float dy = (last.pageY() - n.pageY()) * g.h / gap;
                boolean ornament = (ScoreNoteTiming.grace(n) && dy > -.15 || n.stemDirection() == -1 && dy > .75) && dy < 1.7
                        && Math.abs(n.positionInMeasure() - rest) * span < gap;
                boolean beam = n.stemDirection() == 0 && dy > 2.3 && dy < 3.8
                        && Math.abs(n.positionInMeasure() - third) * span < gap;
                if (n.tiedFromPrevious() || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || n.augmentationDots() != 0 || !ornament && !beam) return false;
                if (ornament) {
                    if (hasRestAlias || !g.restTail(left + span * rest, last.pageY() * g.h, gap)) return false;
                    hasRestAlias = true;
                }
                if (beam) {
                    if (hasBeamAlias) return false;
                    hasBeamAlias = true;
                }
            }
            var shortNote = notes.get(lead.get(count - 2));
            if (shortNote.beamCount() == 3 && (!hasBeamAlias || !thinRuleBelowHook(
                    g.ink, g.w, g.h, left + third * span, shortNote.pageY() * g.h, gap))) return false;
            falseFlat = shortNote.writtenAccidental() == -1 && last.writtenAccidental() == -1;
            for (int k = 0; k < count; k++)
                if (notes.get(lead.get(k)).writtenAccidental() != (falseFlat && k >= count - 2 ? -1 : 2)) return false;
            if (falseFlat && (!g.restTail(left + rest * span, last.pageY() * g.h, gap)
                    || !g.clearAbove(left + third * span, shortNote.pageY() * g.h, gap)
                    || !g.clearAbove(left + middle * span, last.pageY() * g.h, gap))) return false;
            return g.interrupted(left + first * span, left + third * span, left + rest * span,
                    last.pageY() * g.h, gap);
        }
    }

    // Repeat dots next to a barline can look like a flat when crossed by a
    // rule. Verify both dots, the bare space above them and the clear interval
    // between the repeat and the first head. A real flat has an upright.
    static boolean repeatDots(byte[] g, int w, int h, float left, float x, float y, float gap) {
        if (!(gap >= 10 && gap <= 30 && x-left >= 3*gap && x-left <= 5*gap)
                || left < gap || x >= w || y < 3*gap || y+gap >= h) return false;
        int shaft = 0;
        for (int u = Math.round(left); u <= left+.5f*gap; u++) {
            int hits = 0;
            for (int v = Math.round(y-2.3f*gap); v <= y+gap*.8f; v++)
                if ((g[v*w+u]&255) < 150) hits++;
            if (hits > 2.9f*gap) shaft++;
        }
        if (shaft < .14f*gap) return false;
        int dots = 0;
        for (int u = Math.round(left+.65f*gap); u <= x-.8f*gap; u++) {
            int upper = 0, lower = 0, above = 0;
            for (int j = -Math.round(.2f*gap); j <= .2f*gap; j++) {
                if ((g[(Math.round(y-2*gap)+j)*w+u]&255) < 150) above++;
                if ((g[(Math.round(y-gap)+j)*w+u]&255) < 150) upper++;
                if ((g[(Math.round(y)+j)*w+u]&255) < 150) lower++;
            }
            if (above > .15f*gap) return false;
            if (u <= left+1.45f*gap) {
                if (upper >= .2f*gap && lower >= .2f*gap) dots++;
            } else if (upper > .15f*gap || lower > .15f*gap) return false;
        }
        return dots >= .2f*gap && dots <= .8f*gap;
    }

    // When a beam tip was itself read as a head, check whether the
    // supposed third hook is just the staff rule continuing past the shaft.
    static boolean thinRuleBelowHook(byte[] ink, int w, int h, float x, float y, float gap) {
        var raster = new Raster(ink, w, h);
        for (float k = 1.4f; k <= 1.82f; k += .06f) {
            float row = y - k * gap;
            int clear = 0, thickness = 0;
            for (int i = -4; i <= 4; i++) {
                float u = x + (i * .09f - .1f) * gap;
                if (raster.dark(u, row) && !raster.dark(u, row - .32f * gap)
                        && !raster.dark(u, row + .32f * gap)) {
                    clear++;
                    thickness += strokeHeight(raster, u, row, gap);
                }
            }
            if (clear >= 8 && raster.dark(x + 1.1f * gap, row)
                    && raster.dark(x + 1.4f * gap, row)) {
                // A coincident hook adds more ink than the continuation of the rule.
                int beyond = strokeHeight(raster, x + 1.1f * gap, row, gap)
                        + strokeHeight(raster, x + 1.4f * gap, row, gap);
                if (thickness <= clear * (beyond * .5f + .13f * gap)) return true;
            }
        }
        return false;
    }

    private static int strokeHeight(Raster raster, float x, float y, float gap) {
        int height = 1;
        for (int d = 1; d <= .4f * gap && raster.dark(x, y - d); d++) height++;
        for (int d = 1; d <= .4f * gap && raster.dark(x, y + d); d++) height++;
        return height;
    }

    // A repeat rule touching its upper dot can look like a downstem.
    // Only discard it if both dots and the following attack are independent.
    static boolean repeatContact(byte[] ink, int w, int h, PlayingTechniqueDetector.Staff line,
            float left, float span, ScoreNoteEvent n, ScoreNoteEvent attack) {
        float gap = line.gap();
        return n.stemDirection() == -1 && n.beamCount() > 0 && n.augmentationDots() == 0
                && !n.tiedFromPrevious() && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && n.positionInMeasure() * span < gap
                && Math.abs(n.pageY() * h - line.top() - 1.5f * gap) < .35f * gap
                && repeatDots(ink, w, h, left, left + attack.positionInMeasure() * span,
                        line.bottom() - 1.5f * gap, gap);
    }

    // An italic loop above a descending stroke, with no intervening ledger line.
    static boolean lowLoop(byte[] ink, int w, int h, float x, float y, float bottom, float gap) {
        if (y - bottom < 2 * gap || y - bottom > 3 * gap || x < gap || x + 1.5 * gap >= w) return false;
        var r = new Raster(ink, w, h);
        for (float k = .7f; k < 1.25f; k += .08f)
            if (r.dark(x - .8f * gap, bottom + k * gap)) return false;
        float center = x + .6f * gap;
        if (!r.dark(x, y) || !r.dark(center, y - .5f * gap) || !r.dark(center, y - 1.5f * gap)) return false;
        for (float k = .8f; k <= 1.21f; k += .1f) {
            float row = y - k * gap;
            if (r.dark(center, row) || !r.dark(x + .25f * gap, row) || !r.dark(x + 1.1f * gap, row)) return false;
        }
        return true;
    }

    // At the right edge the two arms can meet inside the old bar margin.
    // Follow the opening from joined ink to blank paper between the arms.
    static boolean terminalWedge(byte[] ink, int w, int h, PlayingTechniqueDetector.Staff line,
            float end, float x, ScoreNoteEvent n) {
        float gap = line.gap(), y = n.pageY() * h;
        if (n.stemDirection() != 0 || n.beamCount() != 0 || n.writtenAccidental() != 2
                || n.augmentationDots() != 0 || n.tiedFromPrevious() || n.staffStep() > -3
                || end - x > 2 * gap || y < line.bottom() + gap || x + 1.4f * gap >= w) return false;
        var raster = new Raster(ink, w, h);
        for (int i = -2; i <= 2; i++) {
            float mid = y + i * gap * .08f;
            if (!raster.dark(x - 1.3f * gap, mid) || !raster.dark(x - .7f * gap, mid)
                    || !raster.dark(x, mid)) continue;
            int clear = 0;
            for (int j = 6; j <= 13; j++) {
                float u = x + j * gap * .1f;
                if (!raster.dark(u, mid) && raster.dark(u, mid - .36f * gap)
                        && raster.dark(u, mid + .36f * gap)) clear++;
            }
            if (clear >= 5) return true;
        }
        return false;
    }

    private record Raster(byte[] ink, int w, int h) {
        boolean dark(float x, float y) {
            int i = Math.round(x), j = Math.round(y);
            return i >= 0 && i < w && j >= 0 && j < h && (ink[j * w + i] & 255) < 150;
        }

        // A dynamic below the bottom staff has either a loop without a ledger
        // or two thin arms opening away from a joined tip.
        boolean dynamic(ScoreNoteEvent n, PlayingTechniqueDetector.Staff line, float x) {
            float gap = line.gap(), y = n.pageY() * h;
            if (n.positionInMeasure() < .18 && n.stemDirection() == 1 && n.beamCount() == 1
                    && !n.tiedFromPrevious() && n.augmentationDots() == 0
                    && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && lowLoop(ink, w, h, x, y, line.bottom(), gap)) return true;
            if (n.positionInMeasure() < .18 && (ScoreNoteTiming.grace(n) || n.stemDirection() == 0)) {
                for (float j = .7f; j < 1.25f; j += .08f)
                    if (dark(x - gap * .8f, line.bottom() + j * gap)) return false;
                if (!dark(x, y) || !dark(x, y - gap)) return false;
                for (float dx = .5f; dx <= 1; dx += .1f) {
                    float right = x + dx * gap;
                    if (!dark(right, y - gap) && dark(right, y - .6f * gap)
                            && dark(right, y - 1.4f * gap)) return true;
                }
                return false;
            }
            if (n.positionInMeasure() <= .93 || n.stemDirection() != 0 || !dark(x - .8f * gap, y)) return false;
            for (float j = -.15f; j <= .25f; j += .08f) {
                float tip = y + j * gap, right = x + .85f * gap;
                if (!dark(right, tip) && dark(right, tip - gap * .36f)
                        && dark(right, tip + gap * .36f) && dark(x, tip)) return true;
            }
            return false;
        }

        // Slur or staff intersections can register as flags. A clear shaft
        // with white space beside its tip rules out a flag on that side.
        // A single flag turns away from the shaft and leaves a white channel
        // on its return. A second flag would cross the channel below the bend.
        boolean singleReturn(float x, float y, float gap) {
            int shaft = 0, channel = 0, bend = 0;
            for (int j = 0; j < 8; j++) {
                float at = y - (1.27f + .064f * j) * gap;
                if (dark(x + .52f * gap, at)) shaft++;
                if (!dark(x + .85f * gap, at) && !dark(x + 1.04f * gap, at)
                        && dark(x + 1.47f * gap, at) && !dark(x + 1.92f * gap, at)) channel++;
                float t = j / 7f;
                if (dark(x + (.67f + .52f * t) * gap, y - (2.72f - .52f * t) * gap)) bend++;
            }
            return shaft >= 6 && channel >= 6 && bend >= 6;
        }

        boolean bareStem(float x, float y, float gap, int dir) {
            for (float dx = .3f; dx < .84f; dx += .05f) {
                int shaft = 0, clear = 0;
                for (float j = .6f; j < 3.2f; j += .1f) {
                    float at = y - dir * j * gap;
                    if (dark(x + dir * dx * gap, at)) shaft++;
                    if (j > 1.7f && !dark(x + (dir * dx + .5f) * gap, at)) clear++;
                }
                if (shaft >= 21 && clear >= 8) return true;
            }
            return false;
        }

        boolean shaft(float x, float y, float gap) {
            for (float dx = .3f; dx <= .8f; dx += .07f) {
                int ink = 0;
                for (float dy = .5f; dy < 2.55f; dy += .1f)
                    if (dark(x+gap*dx, y-gap*dy)) ink++;
                if (ink >= 16) return true;
            }
            return false;
        }

        // A sixteenth rest continues below the head level. Its upper hook
        // stops short of the continuous vertical stroke of a flat.
        boolean restTail(float x, float y, float gap) {
            for (float dx = .08f; dx < .7f; dx += .05f)
                if (dark(x+dx*gap,y+.85f*gap) && dark(x+dx*gap,y+gap)
                        && dark(x+dx*gap,y+1.1f*gap)
                        && !dark(x+(dx-.55f)*gap,y+.95f*gap)
                        && !dark(x+(dx+.55f)*gap,y+.95f*gap)) return true;
            return false;
        }

        boolean clearAbove(float x, float y, float gap) {
            for (float dx = .83f; dx < 2.05f; dx += .06f) {
                int dark = 0;
                for (float dy = 1.7f; dy < 2; dy += .05f)
                    if (dark(x-gap*dx,y-gap*dy)) dark++;
                if (dark >= 5) return false;
            }
            return true;
        }

        boolean restHook(float x, float y, float gap) {
            // Open notch between the bulb and hook, joined below, then a narrow sloping tail.
            for (float dx = -.2f; dx <= .21f; dx += .05f) {
                float c = x + dx*gap;
                int hits = 0;
                for (float t = 0; t < .3f; t += .06f) {
                    float a = y + t*gap;
                    if (dark(c-.36f*gap, a) && !dark(c, a) && dark(c+.34f*gap, a)) hits++;
                }
                if (hits < 2 || !dark(c, y+.46f*gap)) continue;
                int shaft = 0;
                for (float t = 1.08f; t < 1.6f; t += .08f) {
                    float b = y + t*gap, u = c + (1.36f-t)*.32f*gap;
                    if (dark(u, b) && !dark(u-.5f*gap, b) && !dark(u+.5f*gap, b)) shaft++;
                }
                if (shaft >= 4) return true;
            }
            return false;
        }

        boolean dot(float x, float y, float gap, int step) {
            if ((step & 1) == 0) y -= gap * .5f;
            for (float dy = -.1f; dy < .21f; dy += .1f)
                for (float dx = 1.0f; dx <= 1.55f; dx += .1f) {
                    float a = x + dx * gap, b = y + dy * gap;
                    if (dark(a, b) && dark(a - .1f * gap, b) && dark(a + .1f * gap, b)
                            && !dark(a - .45f * gap, b) && !dark(a + .45f * gap, b)) return true;
                }
            return false;
        }

        // A staff line under a beam can look like a second rail. It must
        // continue left of the shaft with clear paper on both sides, while
        // the actual beam starts at the shaft. An inner hook fills the gap.
        boolean singleOpening(float x, float next, float y, float gap) {
            if (x < 1.5f * gap || next >= w || next - x < 2.65f * gap
                    || y < 4 * gap || y >= h) return false;
            for (float t = 2.4f; t <= 2.75f; t += .05f) {
                float rule = y - t * gap;
                int clear = 0;
                for (int i = -6; i <= 6; i++) {
                    if (i == 0) continue;
                    float u = x + (i < 0 ? -.25f : .85f) * gap + i * .13f * gap;
                    if (dark(u, rule) && !dark(u, rule + .35f * gap) && !dark(u, rule - .35f * gap)
                            && dark(u, rule - .7f * gap) == (i > 0)
                            && dark(u, rule - .95f * gap) == (i > 0)) clear++;
                }
                if (clear >= 11) return true;
            }
            return false;
        }

        boolean interrupted(float first, float third, float rest, float y, float gap) {
            int head = 0, shaft = 0, rail = 0, mark = 0;
            for (float t = -.4f; t <= .41f; t += .08f)
                if (dark(first + t * gap, y)) head++;
            for (float dx = .28f; dx <= .85f; dx += .06f) {
                int hits = 0;
                for (float j = .5f; j <= 3; j += .125f) if (dark(first + dx * gap, y - j * gap)) hits++;
                shaft = Math.max(shaft, hits);
            }
            for (float dy = 2.7f; dy <= 3.8f; dy += .1f) {
                int hits = 0;
                for (int x = 1; x <= 10; x++)
                    if (dark(first + (third - first) * x / 10, y - dy * gap)
                            && dark(first + (third - first) * x / 10, y - (dy + .35f) * gap)) hits++;
                rail = Math.max(rail, hits);
            }
            for (int i = -5; i <= 5; i++)
                if (dark(rest + i * .1f * gap, y - gap) && dark(rest + i * .1f * gap, y)) mark++;
            int hook = 0;
            for (float dx = -.5f; dx <= .1f; dx += .1f)
                if (dark(third + dx * gap, y - 2.3f * gap) && dark(third + dx * gap, y - 2.55f * gap))
                    hook++;
            return head >= 8 && shaft >= 18 && rail >= 8 && mark >= 2 && hook >= 3;
        }
    }
}
