// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** Check conflicting subdivisions against unbroken primary beams with complete ownership. */
final class BeamSubdivisionConsensus {
    private BeamSubdivisionConsensus() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score) {
        return apply(score, true);
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score, boolean openingPage) {
        if (score.beamSource().groups().isEmpty()) return score;
        var source = score.beamSource().resolve();
        var changes = new HashMap<Integer, ScoreNoteEvent>();
        for (var group : source.groups()) {
            secondaryBridge(score, group, changes);
            sharedStems(score, group, changes);
            if (!openingPage) continue;
            int size = group.columns().size();
            if (size > 8 || !group.source().hooks().isEmpty()
                    || group.source().bridges().stream().anyMatch(mask -> mask != 1)) continue;
            check(score, group, changes);
        }
        if (openingPage) repeatedDyads(score, source.groups(), changes);
        return applyChanges(score, changes);
    }

    // A shared stem has one written value. Only repair a bare quarter fallback
    // when a sibling and the actual bridges or hook agree on the subdivision.
    private static void sharedStems(ScorePageInterpretation score, ScoreBeamSource.ResolvedGroup group,
            Map<Integer, ScoreNoteEvent> changes) {
        var columns = group.columns();
        if (group.source().tupletMark() != null || columns.size() > 8) return;
        for (int at = 0; at < columns.size(); at++) {
            var c = columns.get(at);
            if (!c.usable() || c.owners().size() < 2 || c.owners().size() != c.source().members().size()) continue;
            var notes = score.notes();
            var first = notes.get(c.owners().get(0));
            if (first.stemDirection() == 0) continue;
            boolean different = false;
            for (int id : c.owners()) {
                var member = notes.get(id);
                if (member.beamCount() != first.beamCount()
                        || member.leadingRestBeats() != first.leadingRestBeats()
                        || member.followingRestBeats() != first.followingRestBeats()) {
                    different = true;
                    break;
                }
            }
            if (!different) continue;
            int left = at == 0 ? 0 : group.bridgeMask(at - 1);
            int right = at + 1 == columns.size() ? 0 : group.bridgeMask(at);
            if ((left | right) == 0) continue;
            int mask = left | right;
            for (var hook : group.source().hooks())
                if (hook.columnIndex() == at) mask |= 1 << (hook.level() - 1);
            if (mask != 1 && mask != 3) continue;
            int beams = mask == 1 ? 1 : 2;
            boolean missing = false, supported = false, valid = true;
            float leading = 0, following = 0;
            float low = first.positionInMeasure(), high = low;
            for (int id : c.owners()) {
                var n = notes.get(id);
                if (n.measureIndex() != first.measureIndex() || n.staffIndex() != first.staffIndex()
                        || n.staffCount() != first.staffCount() || n.stemDirection() != first.stemDirection()
                        || n.tupletDivisor() != 1 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                        || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || ScoreNoteTiming.grace(n)
                        || n.crossStaffBeam() || n.tiedFromPrevious() || n.boundaryTies() != 0
                        || n.augmentationDots() != first.augmentationDots()
                        || NoteOrnament.tremoloBeams(n.articulations()) != 0 || changes.containsKey(id)) {
                    valid = false;
                    break;
                }
                leading = Math.max(leading, n.leadingRestBeats());
                following = Math.max(following, n.followingRestBeats());
                low = Math.min(low, n.positionInMeasure());
                high = Math.max(high, n.positionInMeasure());
                if (n.beamCount() == 0 && n.unbeamedDurationBeats() == 1) missing = true;
                else if (n.beamCount() == beams && n.unbeamedDurationBeats() == 0) supported = true;
                else { valid = false; break; }
            }
            if (!valid || !supported || high - low > .035f) continue;
            if (!missing) {
                if (at == 0 && first.staffCount() == 1 && leading > 0 && following > 0
                        && closedRestColumn(score, group, low, high, leading, following)) {
                    for (int id : c.owners()) {
                        var n = notes.get(id);
                        changes.put(id, n.withLeadingRest(leading).withFollowingRest(following));
                    }
                }
                continue;
            }
            if (leading != 0 || following != 0) continue;
            for (int id : c.owners()) {
                var n = notes.get(id);
                if (n.beamCount() == 0) changes.put(id, n.withBeamAndStem(beams, n.stemDirection(), 0));
            }
        }
    }


    // The two rests can be attached to opposite ends of a tilted chord. Require
    // both printed rests, no other attacks and agreement with any printed meter.
    private static boolean closedRestColumn(ScorePageInterpretation score, ScoreBeamSource.ResolvedGroup group,
            float low, float high, float leading, float following) {
        if (group.columns().size() != 2 || group.bridgeMask(0) != 1 || !group.source().hooks().isEmpty())
            return false;
        var first = group.columns().get(0);
        var second = group.columns().get(1);
        if (!second.usable() || second.owners().size() != second.source().members().size()) return false;
        var notes = score.notes();
        int bar = notes.get(first.owners().get(0)).measureIndex();
        float beats = 0;
        for (var meter : score.meterChanges())
            if (meter.measureIndex() <= bar) beats = meter.quarterBeats();
        if (beats > 0 && beats != leading + 1 + following) return false;
        for (int id : first.owners()) {
            var n = notes.get(id);
            if (n.augmentationDots() != 0 || n.beamCount() != 1
                    || n.leadingRestBeats() != 0 && n.leadingRestBeats() != leading
                    || n.followingRestBeats() != 0 && n.followingRestBeats() != following) return false;
        }
        float next = 1;
        for (int id : second.owners()) {
            var n = notes.get(id);
            if (n.measureIndex() != bar || n.staffCount() != 1 || !ordinary(n)
                    || n.tupletDivisor() != 1 || n.beamCount() != 1) return false;
            next = Math.min(next, n.positionInMeasure());
        }
        int count = 0;
        for (var n : notes) if (n.measureIndex() == bar) count++;
        if (count != first.owners().size() + second.owners().size()) return false;
        boolean before = false, between = false;
        for (var rest : score.rests()) {
            if (rest.measureIndex() != bar) continue;
            if (rest.staffCount() != 1 || rest.kind() != ScoreRestEvent.Kind.LITERAL) return false;
            float x = rest.positionInMeasure();
            if (!before && x < low && rest.durationBeats() == leading) before = true;
            else if (!between && x > high && x < next && rest.durationBeats() == following) between = true;
            else return false;
        }
        return before && between;
    }

    static ScorePageInterpretation applyConfirmedSingles(ScorePageInterpretation score, List<Integer> owners) {
        if (owners.isEmpty()) return score;
        var confirmed = new HashSet<>(owners);
        var changes = new HashMap<Integer, ScoreNoteEvent>();
        for (var group : score.beamSource().resolve().groups()) {
            if (group.columns().size() < 3 || !group.source().hooks().isEmpty()
                    || group.source().tupletMark() != null
                    || group.source().bridges().stream().anyMatch(mask -> mask != 1)) continue;
            for (var column : group.columns()) {
                if (!column.usable() || column.owners().size() != 1 || column.source().members().size() != 1) continue;
                int owner = column.owners().get(0);
                if (!confirmed.contains(owner)) continue;
                var note = score.notes().get(owner);
                if (ordinary(note) && note.beamCount() == 2 && note.tupletDivisor() == 1)
                    changes.put(owner, note.withBeamCount(1));
            }
        }
        return applyChanges(score, changes);
    }

    private static ScorePageInterpretation applyChanges(
            ScorePageInterpretation score, Map<Integer, ScoreNoteEvent> changes) {
        if (changes.isEmpty()) return score;
        var notes = score.notes();
        var clock = score.clockContextSource();
        for (var v : clock.printedValues())
            if (changes.containsKey(v.noteIndex()) && v.status() == ScoreClockContextSource.Status.SOURCE_PREMISE)
                return score;
        for (var v : clock.voiceGroups())
            if (v.status() == ScoreClockContextSource.Status.SOURCE_PREMISE
                    && v.noteIndices().stream().anyMatch(changes::containsKey)) return score;
        var revised = new ArrayList<>(notes);
        changes.forEach(revised::set);
        // Same note order and geometry. Retain the registered sources without reindexing.
        return score.withRestTiming(revised, score.rests())
                .withClockContextSource(clock.withoutNoteObservations(changes.keySet()));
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


    // A double beam can corroborate a missing subdivision when other complete
    // attacks independently retain both levels.
    private static void secondaryBridge(ScorePageInterpretation score, ScoreBeamSource.ResolvedGroup group,
            Map<Integer, ScoreNoteEvent> changes) {
        var columns = group.columns();
        int count = columns.size();
        if (count < 3 || count > 4 || !group.source().hooks().isEmpty()
                || group.source().tupletMark() != null) return;
        int firstBridge = group.bridgeMask(0), lastBridge = group.bridgeMask(count - 2);
        boolean continuous = firstBridge == 3 && lastBridge == 3
                && (count == 3 || group.bridgeMask(1) == 3);
        boolean firstPair = count == 3 && firstBridge == 3 && lastBridge == 1;
        boolean lastPair = count == 3 && firstBridge == 1 && lastBridge == 3;
        if (!continuous && !firstPair && !lastPair) return;

        var notes = score.notes();
        var first = notes.get(columns.get(0).owners().get(0));
        if (first.stemDirection() == 0) return;
        var positions = new float[count];
        int missing = -1;
        for (int i = 0; i < count; i++) {
            var column = columns.get(i);
            if (!column.usable() || column.owners().size() != column.source().members().size()) return;
            var head = notes.get(column.owners().get(0));
            positions[i] = head.positionInMeasure();
            for (int id : column.owners()) {
                var note = notes.get(id);
                if (!ordinaryHead(note) || note.tupletDivisor() != 1
                        || (note.leadingRestBeats() != 0 && (i != 0 || head.beamCount() == 1))
                        || (note.followingRestBeats() != 0 && (i != count - 1 || head.beamCount() == 1))
                        || note.measureIndex() != first.measureIndex() || note.staffIndex() != first.staffIndex()
                        || note.stemDirection() != first.stemDirection() || note.beamCount() != head.beamCount()
                        || Math.abs(note.positionInMeasure() - positions[i]) > .012) return;
            }
            int expected = continuous || (firstPair ? i != 2 : i != 0) ? 2 : 1;
            if (head.beamCount() == expected) continue;
            if (missing >= 0 || expected != 2 || head.beamCount() != 1 || (!continuous && i != 1)) return;
            missing = i;
        }
        if (missing < 0) return;

        if (continuous) {
            // A falsely extended secondary beam is common at the ends of three attacks.
            if (count == 3 && (missing == 0 || missing == 2)) return;
            double step = (positions[count - 1] - positions[0]) / (count - 1);
            if (step < .025) return;
            for (int i = 1; i < count; i++)
                if (Math.abs(positions[i] - positions[i - 1] - step) > .18 * step) return;
        } else {
            float left = positions[1] - positions[0], right = positions[2] - positions[1];
            float shorter = firstPair ? left : right, longer = firstPair ? right : left;
            int heads = columns.get(1).owners().size();
            boolean matchingChords = heads > 1 && columns.get(0).owners().size() == heads
                    && columns.get(2).owners().size() == heads;
            if (shorter < .025 || longer < (matchingChords ? .9 : 1.2) * shorter
                    || longer > 3 * shorter) return;
        }
        for (int id : columns.get(missing).owners()) changes.put(id, notes.get(id).withBeamCount(2));
    }

    private static boolean ordinary(ScoreNoteEvent n) {
        return ordinaryHead(n) && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0;
    }

    private static boolean ordinaryHead(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !ScoreNoteTiming.grace(n) && !n.crossStaffBeam() && n.augmentationDots() == 0
                && n.unbeamedDurationBeats() == 0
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
        if (count == 2 && doubled == 0 && satellite < 0
                && repeatedPulse(notes, odd, latest < 0 ? -1 : span)) return;
        for (int id : cols.get(doubled).owners()) changes.put(id, notes.get(id).withBeamCount(1));
        if (satellite >= 0) changes.put(satellite, notes.get(satellite).withBeamCount(1));
    }


    // A short primary bridge may describe only the final two notes of a
    // repeated figure. A matching preceding pulse and intact clock outweigh
    // the default meter inferred from that incomplete bridge.
    private static boolean repeatedPulse(List<ScoreNoteEvent> notes, ScoreNoteEvent odd, int meter) {
        int count = 0;
        float last = -1;
        for (var n : notes) {
            if (n.measureIndex() != odd.measureIndex() || n.staffIndex() != odd.staffIndex()) continue;
            if (!ordinary(n) || n.tupletDivisor() != 1 || n.stemDirection() != odd.stemDirection()
                    || n.positionInMeasure() <= last || n.beamCount() != (count % 3 == 2 ? 1 : 2)) return false;
            last = n.positionInMeasure();
            count++;
        }
        return count >= 6 && count % 3 == 0 && (meter < 0 || count == 3*meter);
    }

    private static boolean owned(ScoreBeamSource source, int id) {
        var anchor = source.noteOrigins().get(id);
        if (anchor.isEmpty()) return true;
        for (var c : source.detachedColumns()) if (c.members().contains(anchor.get())) return true;
        for (var g : source.groups()) for (var c : g.columns()) if (c.members().contains(anchor.get())) return true;
        return false;
    }
}
