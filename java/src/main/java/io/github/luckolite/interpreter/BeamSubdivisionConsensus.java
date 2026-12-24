// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Check conflicting subdivisions against unbroken primary beams with complete ownership. */
final class BeamSubdivisionConsensus {
    private BeamSubdivisionConsensus() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score) {
        if (score.beamSource().groups().isEmpty()) return score;
        var source = score.beamSource().resolve();
        var notes = score.notes();
        var changes = new HashMap<Integer, ScoreNoteEvent>();
        for (var group : source.groups()) {
            finalPair(score, group, changes);
            int size = group.columns().size();
            if (size > 8 || !group.source().hooks().isEmpty()
                    || group.source().bridges().stream().anyMatch(mask -> mask != 1)) continue;
            check(score, group, changes);
        }
        repeatedDyads(score, source.groups(), changes);
        if (changes.isEmpty()) return score;
        var clock = score.clockContextSource();
        for (var v : clock.printedValues())
            if (changes.containsKey(v.noteIndex()) && v.status() == ScoreClockContextSource.Status.SOURCE_PREMISE)
                return score;
        for (var v : clock.voiceGroups())
            if (v.status() == ScoreClockContextSource.Status.SOURCE_PREMISE
                    && v.noteIndices().stream().anyMatch(changes::containsKey)) return score;
        var revised = new ArrayList<>(notes);
        var owners = new ArrayList<Integer>(notes.size());
        for (int i = 0; i < notes.size(); i++) owners.add(i);
        changes.forEach(revised::set);
        return score.withNotes(revised, owners).withClockContextSource(clock.withoutNoteObservations(changes.keySet()));
    }

    // A full primary beam can establish which half of an opposed opening
    // dyad belongs to a repeated accompaniment. Require the other three
    // stem owners and the return chord to agree on the following beats.
    private record Pattern(int measure, int staff, int direction, List<Integer> steps) {}

    private static void repeatedDyads(ScorePageInterpretation score, List<ScoreBeamSource.ResolvedGroup> groups,
            Map<Integer, ScoreNoteEvent> changes) {
        if (groups.size() < 2 || score.notes().size() > 512
                || score.meterChanges().stream().anyMatch(m -> m.quarterBeats() != 2)) return;
        var complete = new ArrayList<Pattern>();
        var candidates = new HashMap<Pattern, Integer>();
        var notes = score.notes();
        beams: for (var g : groups) {
            int size = g.columns().size();
            if ((size != 3 && size != 4) || !g.source().hooks().isEmpty()
                    || g.source().bridges().stream().anyMatch(mask -> mask != 1)) continue;
            var ids = new ArrayList<Integer>();
            for (var c : g.columns()) {
                if (!c.usable() || c.owners().size() != 1 || c.source().members().size() != 1) continue beams;
                ids.add(c.owners().get(0));
            }
            var ref = notes.get(ids.get(0));
            int bar = ref.measureIndex(), staff = ref.staffIndex(), stem = ref.stemDirection();
            if (bar < 0 || bar >= score.measures().size() || stem == 0 || bar == 0 && score.openingPickup()
                    || score.measures().get(bar).cadenceQuarterBeats() != 0) continue;
            for (var r : score.rests()) if (r.measureIndex() == bar && r.staffIndex() == staff) continue beams;
            var moving = new ArrayList<Integer>();
            var held = new ArrayList<Integer>();
            for (int i = 0; i < notes.size(); i++) {
                var n = notes.get(i);
                if (n.measureIndex() != bar || n.staffIndex() != staff) continue;
                if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.tupletDivisor() != 1
                        || n.crossStaffBeam() || n.stemDirection() == 0 || n.augmentationDots() != 0
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || n.beamCount() != 1 && !(n.beamCount() == 0 && n.unbeamedDurationBeats() == 1)
                        || ScoreNoteTiming.grace(n) || NoteOrnament.tremoloBeams(n.articulations()) != 0) continue beams;
                (n.stemDirection() == stem ? moving : held).add(i);
            }
            if (moving.size() != 4 || held.size() != 2) continue;
            var order = java.util.Comparator.comparingDouble((Integer i) -> notes.get(i).positionInMeasure());
            moving.sort(order);
            held.sort(order);
            if (!moving.subList(4 - size, 4).equals(ids) || notes.get(held.get(1)).beamCount() != 0) continue;
            var steps = new ArrayList<Integer>();
            float previous = -1;
            int origin = notes.get(moving.get(1)).staffStep();
            for (int i = 0; i < 4; i++) {
                var n = notes.get(moving.get(i));
                if (n.positionInMeasure() - previous < .08 || i > 0 && n.beamCount() != 1) continue beams;
                previous = n.positionInMeasure();
                if (i > 0) steps.add(n.staffStep() - origin);
                if (i % 2 == 0) {
                    var high = notes.get(held.get(i / 2));
                    if (Math.abs(n.positionInMeasure() - high.positionInMeasure()) > .02
                            || (n.staffStep() - high.staffStep()) * stem < 1) continue beams;
                    steps.add(high.staffStep() - n.staffStep());
                }
            }
            var pattern = new Pattern(bar, staff, stem, steps);
            int slow = held.get(0), fast = moving.get(0);
            if (size == 4 && notes.get(fast).beamCount() == 1 && notes.get(slow).beamCount() == 0)
                complete.add(pattern);
            else if (size == 3 && notes.get(fast).beamCount() == notes.get(slow).beamCount())
                candidates.put(pattern, notes.get(fast).beamCount() == 1 ? slow : fast);
        }
        for (var entry : candidates.entrySet()) {
            var a = entry.getKey();
            for (var b : complete) {
                if (a.measure == b.measure || a.staff != b.staff || a.direction != b.direction
                        || !a.steps.equals(b.steps)) continue;
                int id = entry.getValue();
                var n = notes.get(id);
                boolean fast = n.stemDirection() == a.direction;
                changes.put(id, n.withBeamAndStem(fast ? 1 : 0, n.stemDirection(), fast ? 0 : 1));
                break;
            }
        }
    }


    // A secondary bridge joins both ends. If only its last head inherited
    // the bridge, check the longer spacing of the preceding eighth too.
    private static void finalPair(ScorePageInterpretation score, ScoreBeamSource.ResolvedGroup group,
            Map<Integer, ScoreNoteEvent> changes) {
        var cols = group.columns();
        if (cols.size() != 3 || group.bridgeMask(0) != 1 || group.bridgeMask(1) != 3
                || !group.source().hooks().isEmpty()) return;
        var x = new float[3];
        ScoreNoteEvent first = null;
        for (int i = 0; i < 3; i++) {
            var c = cols.get(i);
            if (!c.usable() || c.owners().size() != c.source().members().size()) return;
            x[i] = score.notes().get(c.owners().get(0)).positionInMeasure();
            for (int id : c.owners()) {
                var n = score.notes().get(id);
                if (first == null) first = n;
                if (!ordinary(n) || n.tupletDivisor() != 1 || n.stemDirection() == 0
                        || n.measureIndex() != first.measureIndex() || n.staffIndex() != first.staffIndex()
                        || n.stemDirection() != first.stemDirection() || n.beamCount() != (i == 2 ? 2 : 1)
                        || Math.abs(n.positionInMeasure() - x[i]) > .012) return;
            }
        }
        float step = x[2] - x[1];
        if (step < .025 || x[1] - x[0] < 1.2 * step || x[1] - x[0] > 2.4 * step) return;
        for (int id : cols.get(1).owners()) changes.put(id, score.notes().get(id).withBeamCount(2));
    }

    private static boolean ordinary(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !ScoreNoteTiming.grace(n) && !n.crossStaffBeam() && n.augmentationDots() == 0
                && n.unbeamedDurationBeats() == 0 && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0
                && NoteOrnament.tremoloBeams(n.articulations()) == 0 && !n.tiedFromPrevious();
    }

    private static void check(ScorePageInterpretation score, ScoreBeamSource.ResolvedGroup group,
            Map<Integer, ScoreNoteEvent> changes) {
        var notes = score.notes();
        var cols = group.columns();
        int count = cols.size(), triplets = 0, straight = -1, doubled = -1;
        var x = new double[count];
        ScoreNoteEvent first = null;
        for (int i = 0; i < count; i++) {
            var c = cols.get(i);
            if (!c.usable() || c.owners().size() != c.source().members().size()) return;
            var head = notes.get(c.owners().get(0));
            if (first == null) first = head;
            if (head.stemDirection() == 0) return;
            for (int id : c.owners()) {
                var n = notes.get(id);
                if (!ordinary(n) || n.measureIndex() != first.measureIndex() || n.staffIndex() != first.staffIndex()
                        || n.stemDirection() != first.stemDirection() || n.beamCount() != head.beamCount()
                        || n.tupletDivisor() != head.tupletDivisor() || n.tupletNormalNotes() != head.tupletNormalNotes()
                        || Math.abs(n.positionInMeasure() - head.positionInMeasure()) > .012) return;
                x[i] += n.positionInMeasure() / c.owners().size();
            }
            if (head.beamCount() == 1 && head.tupletDivisor() == 3 && head.tupletNormalNotes() == 2) triplets++;
            else if (head.tupletDivisor() != 1) return;
            else if (head.beamCount() == 1) straight = i;
            else if (head.beamCount() == 2 && doubled == -1 && c.owners().size() == 1) doubled = i;
            else return;
        }
        double step = (x[count - 1] - x[0]) / (count - 1);
        if (step < .025) return;
        for (int i = 1; i < count; i++)
            if (Math.abs(x[i] - x[i - 1] - step) > .18 * step) return;

        // Two complete columns establish the ratio independently of chord size.
        if (count == 3 && triplets == 2 && straight >= 0) {
            for (int id : cols.get(straight).owners()) changes.put(id, notes.get(id).withTupletRatio(3, 2));
            return;
        }
        if (triplets != 0 || doubled < 0 || count % 2 != 0 || group.source().tupletMark() != null
                || Math.abs(1 - x[count - 1] - step) > .5 * step) return;
        int bar = first.measureIndex(), staff = first.staffIndex();
        if (bar < 0 || bar >= score.measures().size() || score.measures().get(bar).cadenceQuarterBeats() != 0
                || bar == 0 && score.openingPickup()) return;
        int span = 4, latest = -1;
        for (var m : score.meterChanges()) if (m.measureIndex() <= bar && m.measureIndex() > latest) {
            latest = m.measureIndex();
            span = m.denominator() == 4 ? m.numerator() : 0;
        }
        if (count > 2 * span || Math.abs(x[0] * span - (span - count * .5)) > .32) return;
        for (var r : score.rests()) if (r.measureIndex() == bar && r.staffIndex() == staff) return;

        // The last regular run must close the bar without displacing any other attack.
        var members = new BitSet();
        for (var col : cols) for (int id : col.owners()) members.set(id);
        int satellite = -1;
        var odd = notes.get(cols.get(doubled).owners().get(0));
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (members.get(i) || n.measureIndex() != bar || n.staffIndex() != staff
                    || n.positionInMeasure() < x[0] - .25 * step) continue;
            // An unowned stemless octave can inherit the only shaft at its onset.
            if (satellite >= 0 || !ordinary(n) || n.stemDirection() != 0 || n.beamCount() != 2
                    || n.tupletDivisor() != 1 || Math.abs(n.positionInMeasure() - x[doubled]) > .006
                    || Math.abs(n.staffStep() - odd.staffStep()) != 7 || owned(score.beamSource(), i)) return;
            satellite = i;
        }
        for (int id : cols.get(doubled).owners()) changes.put(id, notes.get(id).withBeamCount(1));
        if (satellite >= 0) changes.put(satellite, notes.get(satellite).withBeamCount(1));
    }

    private static boolean owned(ScoreBeamSource source, int id) {
        var anchor = source.noteOrigins().get(id);
        if (anchor.isEmpty()) return true;
        for (var c : source.detachedColumns()) if (c.members().contains(anchor.get())) return true;
        for (var g : source.groups()) for (var c : g.columns()) if (c.members().contains(anchor.get())) return true;
        return false;
    }
}
