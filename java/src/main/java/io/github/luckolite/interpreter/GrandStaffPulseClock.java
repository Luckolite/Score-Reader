// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Resolve grand-staff pulses from complementary voices and independent chord attacks. */
final class GrandStaffPulseClock {
    private GrandStaffPulseClock() {}

    // Count simultaneous chord members once. Retain the owner indices so a
    // decision can be applied without rebuilding beam, tie or slur ownership.
    // An eighth rest followed by five simultaneous attacks above a
    // sustained lower voice establishes a complete three-beat grid.
    private static boolean pairedOverPedal(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests,
            Map<ScoreNoteEvent, Placement> out) {
        if (row.size() < 11 || row.size() > 48 || rests.size() != 1 || rests.get(0).durationBeats() != .5
                || rests.get(0).staffIndex() != 0 || rests.get(0).positionInMeasure() > .18f) return false;
        var sorted = new ArrayList<>(row);
        sorted.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        var bass = sorted.get(0);
        if (bass.staffIndex() != 1 || bass.stemDirection() != -1 || bass.beamCount() != 0
                || bass.unbeamedDurationBeats() != 2 || bass.augmentationDots() != 1
                || bass.leadingRestBeats() != 0 || bass.positionInMeasure() > .18f) return false;
        double start = -1;
        int slot = 0, aligned = 0;
        var plan = new IdentityHashMap<ScoreNoteEvent, Placement>();
        for (var n : sorted) {
            if (n.staffCount() != 2 || n.tupletDivisor() != 1 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.followingRestBeats() != 0 || n.crossStaffBeam() || ScoreNoteTiming.grace(n)) return false;
            if (n == bass) continue;
            if (n.positionInMeasure() - start > .045f) {
                if (slot != 0 && (aligned != 3 || n.positionInMeasure() - start < .08f)) return false;
                aligned = 0;
                start = n.positionInMeasure();
                slot++;
            }
            if (slot > 5 || n.augmentationDots() > 0 || n.stemDirection() < 0
                    || n.leadingRestBeats() != (slot == 1 && n.staffIndex() == 0 ? .5 : 0)
                    || n.beamCount() != 1 && !(slot == 5 && n.beamCount() == 0
                    && n.unbeamedDurationBeats() == 1)) return false;
            if (n.beamCount() == 1) aligned |= 1 << n.staffIndex();
            plan.put(n, new Placement(slot * .5, .5, 3));
        }
        if (slot != 5 || aligned != 3) return false;
        out.putAll(plan);
        out.put(bass, new Placement(0, 3, 3));
        return true;
    }

    private static final class Attack {
        final float x;
        final List<Integer> owners = new ArrayList<>();
        int rest = -1;
        double length;

        Attack(float x, double length) {
            this.x = x;
            this.length = length;
        }
    }

    private static final class Lane {
        final List<Attack> attacks = new ArrayList<>();
        boolean valid = true;
        double span;

        void add(float x, double length, int note, int rest) {
            if (!valid) return;
            if (!attacks.isEmpty()) {
                var last = attacks.get(attacks.size() - 1);
                if (x - last.x < .018f) {
                    if (rest >= 0 || last.rest >= 0 || length != last.length) valid = false;
                    else last.owners.add(note);
                    return;
                }
            }
            var a = new Attack(x, length);
            if (note >= 0) a.owners.add(note);
            a.rest = rest;
            attacks.add(a);
            span += length;
        }

        boolean fills(int beats) {
            return valid && span == beats && attacks.size() >= 2;
        }

        boolean eighthGrid(int beats) {
            if (!valid || attacks.size() != beats * 3) return false;
            return regular(.5);
        }

        boolean regular(double duration) {
            float first = attacks.get(0).x;
            float step = (attacks.get(attacks.size() - 1).x - first) / (attacks.size() - 1);
            if (step < .75f / attacks.size() || first > 2 * step) return false;
            for (int i = 0; i < attacks.size(); i++) {
                var a = attacks.get(i);
                if (a.length != duration || Math.abs(a.x - first - step * i) > .85f * step) return false;
                if (i > 0 && a.x - attacks.get(i - 1).x < .46f * step) return false;
            }
            return true;
        }
    }

    /** Resolve missing bar length and recurring triplet subdivisions across a system. */
    static ScorePageInterpretation reconcile(ScorePageInterpretation score,
            int page, ScoreMeterChange initial) {
        return reconcile(score, page, initial, null);
    }

    // An inferred three-quarter span is provisional. Only the same fallback
    // object may yield to compound beaming, never a printed or inherited meter.
    static ScorePageInterpretation reconcile(ScorePageInterpretation score,
            int page, ScoreMeterChange initial, ScoreMeterChange cropped) {
        // Only the first page has a default clock rather than inherited context.
        if (page != 0 || (initial != null && (initial.numerator() != 4 || initial.denominator() != 4)))
            return score;
        var metered = SharedSubdivisionGrid.apply(resolveMeter(score, cropped));
        metered = MirroredQuarterRests.apply(metered);
        return AlignedStaffDurations.apply(openingBalance(completeRestTriplets(openingRun(metered))));
    }

    private static ScorePageInterpretation resolveMeter(ScorePageInterpretation score, ScoreMeterChange cropped) {
        int count = score.measures().size();
        if (count < 2 || score.notes().size() < 12 || score.openingPickup()
                || score.firstMeasureNumber() != 0 || score.meterChanges().size() > 1) return score;
        var printed = score.meterChanges().isEmpty() ? null : score.meterChanges().get(0);
        if (printed != null && (printed.measureIndex() != 0 || printed.denominator() != 4
                || printed.numerator() < 2)) return score;
        boolean singleSystem = true;
        var first = score.measures().get(0);
        float mid = (first.top() + first.bottom()) * .5f;
        float previous = -1;
        for (var bar : score.measures()) {
            if (bar.left() <= previous || bar.top() >= mid || bar.bottom() <= mid
                    || bar.cadenceQuarterBeats() != 0) {
                if (printed != null || count < 4 || score.notes().size() < count * 6L) return score;
                singleSystem = false;
                break;
            }
            previous = bar.left();
        }
        var notes = score.notes();
        var rests = score.rests();
        var lanes = new Lane[count * 2];
        for (int i = 0; i < lanes.length; i++) lanes[i] = new Lane();
        var order = new ArrayList<Integer>(notes.size() + rests.size());
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() < 0 || n.staffIndex() < 0 || n.staffIndex() > 1
                    || n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.measureIndex() >= count) return score;
            int lane = 2 * n.measureIndex() + n.staffIndex();
            if (n.crossStaffBeam() || n.tupletDivisor() != 1 || ScoreNoteTiming.grace(n)
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0) lanes[lane].valid = false;
            order.add(i);
        }
        for (int i = 0; i < rests.size(); i++) {
            var r = rests.get(i);
            if (r.measureIndex() < 0 || r.staffIndex() < 0 || r.staffIndex() > 1
                    || r.staffCount() != 2 || r.measureIndex() >= count) return score;
            order.add(~i);
        }
        order.sort(Comparator.comparingDouble(i -> i < 0 ? rests.get(~i).positionInMeasure()
                : notes.get(i).positionInMeasure()));
        for (int i : order) {
            if (i < 0) {
                var r = rests.get(~i);
                lanes[2 * r.measureIndex() + r.staffIndex()].add(r.positionInMeasure(), r.durationBeats(), -1, ~i);
            } else {
                var n = notes.get(i);
                lanes[2 * n.measureIndex() + n.staffIndex()].add(n.positionInMeasure(),
                        ScoreNoteTiming.writtenDurationBeats(n), i, -1);
            }
        }
        if (!singleSystem) return recurringShortMeter(score, lanes);
        if (printed != null && printed == cropped && printed.numerator() == 3
                && consensus(lanes) == 3 && compoundPair(score, lanes))
            return score.withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8)));
        if (printed != null) return meteredThirds(score, lanes, printed.numerator());
        var held = sustainedClock(score, lanes);
        if (held != score) return held;
        int beats = consensus(lanes);
        if (beats == 3 && compoundPair(score, lanes))
            return score.withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8)));
        if (beats != 4) return score.withMeterChanges(List.of(new ScoreMeterChange(0, beats, 4)));
        var inferred = recurringGrid(score, order, lanes);
        if (inferred != score) return inferred;
        return recurrentTriplets(score, lanes, beats);
    }

    // An unmarked page may start mid-piece. A single system cannot establish
    // the clock for later systems. Require a full, recurring subdivision grid
    // across several systems, confirmed independently by the other hand.
    private static ScorePageInterpretation recurringShortMeter(ScorePageInterpretation score, Lane[] lanes) {
        var bars = score.measures();
        int full = bars.size();
        if (bars.get(full - 1).cadenceQuarterBeats() != 0) full--;
        int support = 0, confirmed = 0;
        double span = 0;
        MeasureRegion first = null, last = null;
        for (int m = 0; m < full; m++) {
            if (bars.get(m).cadenceQuarterBeats() != 0) return score;
            boolean voted = false, paired = false;
            for (int hand = 0; hand < 2; hand++) {
                int i = 2 * m + hand;
                var grid = lanes[i];
                if (!grid.valid || grid.attacks.size() < 6) continue;
                double unit = grid.attacks.get(0).length;
                if (unit != .125 && unit != .25 && unit != .5 || !grid.regular(unit)
                        || grid.attacks.stream().anyMatch(a -> a.rest >= 0)) continue;
                if (span != 0 && span != grid.span) return score;
                span = grid.span;
                // Leave integral quarter spans to the existing grouping rules.
                if (span < 1.25 || span > 6 || span == Math.rint(span)) return score;
                voted = true;
                var other = lanes[i ^ 1];
                if (corroborates(grid, other, unit, score.rests()) || dividedRun(score, grid, other)) paired = true;
            }
            if (!voted) continue;
            if (first == null) first = bars.get(m);
            last = bars.get(m);
            support++;
            if (paired) confirmed++;
        }
        if (support < 4 || support * 3 < full * 2 || confirmed < 2 || first.bottom() >= last.top())
            return score;
        int denominator = span * 2 == Math.rint(span * 2) ? 8 : 16;
        return score.withMeterChanges(List.of(new ScoreMeterChange(0, (int) (span * denominator / 4), denominator)));
    }

    // A printed rest can bracket a run twice as fast as the recurring
    // eighths. Validate the occupied slots against the other hand even
    // when the inner rail breaks on some of the stems.
    private static boolean dividedRun(ScorePageInterpretation score, Lane grid, Lane other) {
        if (!other.valid || grid.attacks.get(0).length != .5 || other.attacks.size() < 4) return false;
        int leading = 0, trailing = 0, count = 0, doubles = 0;
        float first = -1;
        for (var attack : other.attacks) {
            if (attack.rest >= 0) {
                var rest = score.rests().get(attack.rest);
                if (rest.kind() != ScoreRestEvent.Kind.LITERAL || attack.length * 4 != Math.rint(attack.length * 4))
                    return false;
                if (first < 0) leading += (int) (4 * attack.length);
                else trailing += (int) (4 * attack.length);
            } else {
                if (trailing != 0) return false;
                if (first < 0) first = attack.x;
                boolean two = false;
                for (int owner : attack.owners) {
                    var n = score.notes().get(owner);
                    if (n.crossStaffBeam() || n.tupletDivisor() != 1 || ScoreNoteTiming.grace(n)
                            || n.beamCount() < 1 || n.beamCount() > 2 || n.augmentationDots() != 0) return false;
                    if (n.beamCount() == 2) two = true;
                }
                if (two) doubles++;
                count++;
            }
        }
        int slots = grid.attacks.size() * 2;
        int start = slots - trailing - count;
        if (leading == 0 || leading > start || count < 3 || doubles * 3 < count * 2
                || start != leading && (start - leading) % 4 != 0) return false;
        int slot = start;
        for (var attack : other.attacks) {
            if (attack.rest >= 0) continue;
            float anchor = grid.attacks.get(slot / 2).x;
            if ((slot & 1) != 0) anchor = (anchor + (slot + 1 == slots ? 1 : grid.attacks.get(slot / 2 + 1).x)) * .5f;
            if (Math.abs(attack.x - anchor) * slots > 1.35f) return false;
            slot++;
        }
        return true;
    }

    private static void oddEighthRuns(ScorePageInterpretation score, Map<Integer, List<ScoreNoteEvent>> rows,
            Map<Integer, List<ScoreRestEvent>> rests, Map<ScoreNoteEvent, Placement> result) {
        if (score.meterChanges().size() != 1 || score.clockContextSource().voiceGroups().stream()
                .anyMatch(g -> g.kind() != ScoreClockContextSource.GroupKind.ATTACK_CHORD)
                || !score.clockContextSource().syncAnchors().isEmpty() || score.openingPickup()) return;
        var meter = score.meterChanges().get(0);
        int beats = meter.numerator();
        if (meter.measureIndex() != 0 || meter.denominator() != 8 || beats < 5 || beats > 11 || beats % 2 == 0) return;
        // Require several complete and entirely beamed eighth-note bars.
        // A lone grouping in a compound meter does not establish this pulse.
        if (rows.size() < 4 || !score.tremoloSource().pairs().isEmpty()) return;
        int regular = 0;
        for (var row : rows.values()) {
            var pulses = new Lane();
            row.stream().filter(n -> n.staffIndex() == 1)
                    .sorted(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure))
                    .forEach(n -> pulses.add(n.positionInMeasure(), ScoreNoteTiming.writtenDurationBeats(n), 0, -1));
            if (pulses.valid && pulses.attacks.size() == beats && pulses.regular(.5)) regular++;
        }
        if (regular < 4 || regular * 3 < score.measures().size() * 2) return;
        for (var entry : rows.entrySet()) {
            int m = entry.getKey();
            var notes = entry.getValue();
            if (m < 0 || m >= score.measures().size() || score.measures().get(m).cadenceQuarterBeats() != 0
                    || notes.size() > 80 || notes.size() < beats || notes.stream().anyMatch(n -> n.staffCount() != 2
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.crossStaffBeam() || n.tupletDivisor() != 1 || n.beamCount() > 2 || result.containsKey(n)))
                continue;
            var row = new ArrayList<>(notes);
            row.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            var lower = new ArrayList<Attack>();
            var upper = new ArrayList<Attack>();
            for (int i = 0; i < row.size(); i++) {
                var n = row.get(i);
                var lane = n.staffIndex() == 0 ? upper : lower;
                float x = n.positionInMeasure();
                if (lane.isEmpty() || x - lane.get(lane.size() - 1).x > (n.staffIndex() == 0 ? .036f : .023f))
                    lane.add(new Attack(x, 0));
                var attack = lane.get(lane.size() - 1);
                attack.length = Math.max(attack.length, n.beamCount());
                attack.owners.add(i);
            }
            if (lower.size() < beats || lower.size() >= 2 * beats || lower.get(0).x > 1.5f / beats
                    || lower.get(lower.size() - 1).x < 1 - 1.2f / beats
                    || rests.getOrDefault(m, List.of()).stream().anyMatch(r -> r.staffIndex() == 1)) continue;
            boolean[] divided = new boolean[lower.size()];
            int pairs = 0;
            for (int i = lower.size() - 1; i > 0; i--) {
                if (lower.get(i).length != 2) continue;
                divided[i] = divided[i - 1] = true;
                pairs++;
                i--;
            }
            // A parallel short pair may have lost its inner beam. Require
            // matching spacing and an isolated second stem between chords.
            if (pairs > 0 && pairs + beats + 1 == lower.size()) {
                for (int i = 3; i < lower.size(); i++) {
                    var a = lower.get(i);
                    var b = lower.get(i - 1);
                    if (!divided[i - 2] || !divided[i - 3] || divided[i] || divided[i - 1]
                            || a.owners.size() != 1 || b.owners.size() < 2
                            || row.get(a.owners.get(0)).stemDirection() != row.get(lower.get(i - 2).owners.get(0)).stemDirection()
                            || Math.abs((a.x - b.x) - (lower.get(i - 2).x - lower.get(i - 3).x)) > .03f) continue;
                    divided[i] = divided[i - 1] = true;
                    pairs++;
                    break;
                }
            }
            if (pairs + beats != lower.size() || lower.get(0).length == 2 && !divided[0]) continue;
            float span = beats * .5f;
            double time = 0;
            boolean valid = true;
            for (int i = 0; i < lower.size(); i++) {
                var attack = lower.get(i);
                if (Math.abs(attack.x * span - time) > .68f || attack.length == 0 && !divided[i]) valid = false;
                time += divided[i] ? .25 : .5;
            }
            if (!valid) continue;
            time = 0;
            for (int i = 0; i < lower.size(); i++) {
                double length = divided[i] ? .25 : .5;
                for (int owner : lower.get(i).owners) result.put(row.get(owner), new Placement(time, length, span));
                time += length;
            }
            // A dotted upbeat followed by an undivided beat fixes the
            // phase of a separate, rest-delimited closing run.
            if (upper.size() >= 5 && upper.get(0).owners.size() == 1 && upper.get(1).owners.size() == 1
                    && upper.get(0).length == 1 && upper.get(1).length == 0
                    && upper.get(0).x * span > .15 && upper.get(0).x * span < .4
                    && Math.abs(upper.get(1).x * span - 1) < .2) {
                var upbeat = row.get(upper.get(0).owners.get(0));
                var beat = row.get(upper.get(1).owners.get(0));
                var pause = rests.getOrDefault(m, List.of());
                double gap = span - (upper.size() - 2) * .25 - 2;
                if (upbeat.augmentationDots() == 1 && beat.unbeamedDurationBeats() == 1
                        && beat.augmentationDots() == 0 && gap >= .25 && pause.size() == 1
                        && pause.get(0).kind() == ScoreRestEvent.Kind.LITERAL
                        && Math.abs(pause.get(0).positionInMeasure() * span - 2) < .18
                        && pause.get(0).positionInMeasure() < upper.get(2).x) {
                    result.put(upbeat, new Placement(.25, .75, span));
                    result.put(beat, new Placement(1, 1, span));
                    upper.subList(0, 2).clear();
                }
            }
            if (upper.size() < 2 || upper.stream().anyMatch(a -> a.length < 1)
                    || upper.stream().filter(a -> a.length == 2).count() * 2 < upper.size()) continue;
            double leading = 0, trailing = 0;
            for (var rest : rests.getOrDefault(m, List.of())) {
                if (rest.positionInMeasure() < upper.get(0).x) leading += rest.durationBeats();
                else if (rest.positionInMeasure() > upper.get(upper.size() - 1).x) trailing += rest.durationBeats();
                else valid = false;
            }
            double start = span - upper.size() * .25 - trailing;
            if (upper.get(0).x < .12f && leading == 0) start = 0;
            if (!valid || start < leading || start + upper.size() * .25 > span) continue;
            time = start;
            for (var a : upper) {
                if (lower.size() == beats) {
                    int index = (int) (time * 2);
                    float anchor = lower.get(index).x;
                    if (time * 2 != index)
                        anchor = (anchor + (index + 1 == beats ? 1 : lower.get(index + 1).x)) * .5f;
                    if (Math.abs(a.x - anchor) * span > .32f) valid = false;
                } else if (Math.abs(a.x * span - time) > .44f) valid = false;
                time += .25;
            }
            if (!valid) continue;
            time = start;
            for (var a : upper) {
                for (int owner : a.owners) result.put(row.get(owner), new Placement(time, .25, span));
                time += .25;
            }
        }
    }

    private static boolean corroborates(Lane grid, Lane other, double unit, List<ScoreRestEvent> rests) {
        if (!other.valid || other.span != grid.span) return false;
        double time = 0;
        int anchors = 0;
        for (var attack : other.attacks) {
            if (attack.rest >= 0) {
                if (rests.get(attack.rest).kind() != ScoreRestEvent.Kind.LITERAL) return false;
            } else {
                int slot = (int) (time / unit);
                if (time != slot * unit || slot >= grid.attacks.size()
                        || Math.abs(attack.x - grid.attacks.get(slot).x) * grid.attacks.size() > .55f)
                    return false;
                anchors++;
            }
            time += attack.length;
        }
        return anchors >= 2;
    }

    // A complete, regular three-way division on one staff, corroborated
    // independently at each beat by the other hand. Reject alternate beam
    // levels when the actual printed topology supports them.
    private static boolean alignedThirds(Lane moving, Lane pulse, int beats) {
        if (!moving.valid || !pulse.valid || moving.attacks.size() != 3 * beats
                || pulse.attacks.size() != beats || moving.span <= beats || pulse.span > beats) return false;
        float step = (moving.attacks.get(3 * beats - 1).x - moving.attacks.get(0).x) / (3 * beats - 1);
        if (step < .8f / (3 * beats) || moving.attacks.get(0).x > 1.6f * step) return false;
        int eighths = 0;
        for (int i = 0; i < moving.attacks.size(); i++) {
            var a = moving.attacks.get(i);
            if ((a.length != .5 && a.length != .25) || a.rest >= 0) return false;
            if (a.length == .5) eighths++;
            if (i % 3 == 0) {
                var p = pulse.attacks.get(i / 3);
                if (p.rest >= 0 || Math.abs(p.x - a.x) > .35f * step
                        || p.length != 1 && p.length != .5 && p.length != .25) return false;
            }
            if (i > 0 && Math.abs((a.x - moving.attacks.get(i - 1).x) / step - 1) > .45f) return false;
        }
        return eighths >= 2 * beats;
    }

    private static ScorePageInterpretation meteredThirds(ScorePageInterpretation score, Lane[] lanes, int beats) {
        var matches = new ArrayList<Integer>();
        for (int i = 0; i < lanes.length; i++)
            if (alignedThirds(lanes[i], lanes[i ^ 1], beats)) matches.add(i);
        if (matches.size() < 2) return score;
        var notes = new ArrayList<>(score.notes());
        // A marked subdivision or a surviving cross-beat beam has priority over spacing.
        var protectedNotes = new java.util.BitSet();
        var beamed = new java.util.BitSet();
        for (var group : score.beamSource().resolve().groups()) {
            boolean secondary = !group.source().hooks().isEmpty()
                    || group.source().bridges().stream().anyMatch(mask -> mask != 1);
            for (var column : group.columns())
                for (int owner : column.owners()) {
                    beamed.set(owner);
                    if (secondary || !column.usable()) protectedNotes.set(owner);
                }
        }
        matches.removeIf(i -> {
            for (var a : lanes[i].attacks) for (int n : a.owners)
                if (protectedNotes.get(n) || silentGap(notes.get(n))) return true;
            for (var a : lanes[i ^ 1].attacks) for (int n : a.owners)
                if (beamed.get(n) || silentGap(notes.get(n))) return true;
            return false;
        });
        // Require recurrence in the same hand. Allow an intervening damaged bar.
        var agreed = new java.util.BitSet();
        for (int i : matches) agreed.set(i);
        matches.removeIf(i -> !(i >= 2 && agreed.get(i - 2)) && !agreed.get(i + 2)
                && !(i >= 4 && agreed.get(i - 4)) && !agreed.get(i + 4));
        if (matches.isEmpty()) return score;
        for (int i : matches) {
            for (var a : lanes[i].attacks) for (int owner : a.owners) {
                var n = notes.get(owner);
                notes.set(owner, n.withBeamCount(1).withTupletRatio(3, 2));
            }
            for (var a : lanes[i ^ 1].attacks) for (int owner : a.owners) {
                var n = notes.get(owner);
                if (n.beamCount() != 0) notes.set(owner, n.withBeamAndStem(0, n.stemDirection(), 1));
            }
        }
        return replaceNotes(score, notes);
    }

    private static ScorePageInterpretation replaceNotes(ScorePageInterpretation score, List<ScoreNoteEvent> notes) {
        var owners = new ArrayList<Integer>(notes.size());
        for (int i = 0; i < notes.size(); i++) owners.add(i);
        return score.withNotes(notes, owners).withClockContextSource(score.clockContextSource());
    }

    private static boolean silentGap(ScoreNoteEvent note) {
        return note.leadingRestBeats() > 0 || note.followingRestBeats() > 0;
    }


    // One voice can sustain the whole bar while the other enters on a later
    // subdivision. Learn the span from intact repetitions in either hand.
    private record Sustain(int staff, int stem, int divisions, double step) {
        double span() { return step * divisions; }
    }

    // A displaced head in a held chord can fall outside the normal column
    // tolerance on a short bar. Compare its offset to the next full pulse.
    private static Lane heldColumns(Lane lane) {
        if (!lane.valid || lane.attacks.size() < 4) return lane;
        var a = lane.attacks.get(0);
        var b = lane.attacks.get(1);
        if (a.rest >= 0 || b.rest >= 0 || a.length < 1.5 || a.length != b.length
                || b.x - a.x > .18f * (lane.attacks.get(2).x - b.x)) return lane;
        var merged = new Lane();
        var chord = new Attack((a.x + b.x) * .5f, a.length);
        chord.owners.addAll(a.owners);
        chord.owners.addAll(b.owners);
        merged.attacks.add(chord);
        merged.attacks.addAll(lane.attacks.subList(2, lane.attacks.size()));
        merged.span = lane.span - b.length;
        return merged;
    }

    private static Sustain heldPattern(Lane lane, List<ScoreNoteEvent> notes) {
        int count = lane.attacks.size();
        if (!lane.valid || count < 3 || count > 8) return null;
        var first = lane.attacks.get(0);
        var last = lane.attacks.get(count - 1);
        float spacing = (last.x - first.x) / (count - 1);
        if (first.x > 1.7 * spacing || last.x < .70f || spacing < .65 / count
                || first.rest >= 0 || last.length != .5 && last.length != 1) return null;
        var anchor = notes.get(first.owners.get(0));
        int stem = anchor.stemDirection();
        if (stem == 0) return null;
        for (int i = 0; i < count; i++) {
            var a = lane.attacks.get(i);
            if (a.rest >= 0 || Math.abs(a.x - first.x - spacing * i) > .4 * spacing) return null;
            for (int owner : a.owners) {
                var n = notes.get(owner);
                if (silentGap(n) || n.stemDirection() != (i == 0 ? stem : -stem)) return null;
            }
        }
        return new Sustain(anchor.staffIndex(), stem, count, last.length);
    }

    private static ScorePageInterpretation sustainedClock(ScorePageInterpretation score, Lane[] lanes) {
        if (lanes.length < 6) return score;
        int possible = 0;
        for (var lane : lanes)
            if (lane.valid && lane.attacks.size() >= 3 && lane.attacks.get(0).length >= 1.5) possible++;
        if (possible < 3) return score;
        var notes = score.notes();
        var support = new HashMap<Sustain, List<Integer>>();
        for (int i = 0; i < lanes.length; i++) {
            var lane = heldColumns(lanes[i]);
            var shape = heldPattern(lane, notes);
            if (shape == null) continue;
            var attacks = lane.attacks;
            if (attacks.get(0).length != shape.span()) continue;
            boolean intact = true;
            for (int j = 1; j < attacks.size(); j++) if (attacks.get(j).length != shape.step) intact = false;
            if (intact) support.computeIfAbsent(shape, k -> new ArrayList<>()).add(i);
        }
        Sustain pattern = null;
        for (var entry : support.entrySet()) {
            var shape = entry.getKey();
            double span = shape.span();
            if (span != 1.5 && span != 2 && span != 3 || entry.getValue().size() < 3
                    || entry.getValue().size() * 4 < lanes.length) continue;
            int witnesses = 0;
            for (int i : entry.getValue()) {
                var other = lanes[i ^ 1];
                if (other.valid && other.span == span && other.attacks.size() >= 2
                        && Math.abs(other.attacks.get(0).x - lanes[i].attacks.get(0).x) < .07f) witnesses++;
            }
            if (witnesses < 2 || pattern != null) return score;
            pattern = shape;
        }
        if (pattern == null) return score;
        // Never override a full bar independently filled by both hands.
        for (int i = 0; i < lanes.length; i += 2)
            if (lanes[i].fills(4) && lanes[i + 1].fills(4)) return score;
        var linked = new java.util.HashMap<Integer, ScoreBeamSource.ResolvedGroup>();
        var beamed = new java.util.BitSet();
        for (var group : score.beamSource().resolve().groups()) {
            for (var column : group.columns()) for (int owner : column.owners()) beamed.set(owner);
            if (!group.source().hooks().isEmpty() || group.source().bridges().stream().anyMatch(m -> m != 1)
                    || group.columns().size() != pattern.divisions - 1
                    || group.columns().stream().anyMatch(c -> !c.usable())) continue;
            for (var column : group.columns()) for (int owner : column.owners()) linked.put(owner, group);
        }
        var fixed = new ArrayList<>(notes);
        for (var original : lanes) {
            var lane = heldColumns(original);
            if (!pattern.equals(heldPattern(lane, notes))) continue;
            var first = lane.attacks.get(0);
            var tail = lane.attacks.subList(1, pattern.divisions);
            var group = linked.get(tail.get(0).owners.get(0));
            if (pattern.step != .5 || group == null) continue;
            boolean matched = true;
            for (int i = 0; i < tail.size(); i++)
                if (!tail.get(i).owners.containsAll(group.columns().get(i).owners())
                        || !group.columns().get(i).owners().containsAll(tail.get(i).owners)) matched = false;
            if (!matched) continue;
            // A single rail between the moving stems rules out an additional
            // flag on the held note. Preserve its printed dots and notehead.
            for (int owner : first.owners) {
                var n = notes.get(owner);
                if (pattern.span() != 1.5 || n.beamCount() == 0 || beamed.get(owner)) continue;
                var held = n.withBeamAndStem(0, n.stemDirection(), 1);
                if (ScoreNoteTiming.writtenDurationBeats(held) == pattern.span()) fixed.set(owner, held);
            }
            for (var a : tail) for (int owner : a.owners) {
                var n = notes.get(owner);
                if (n.beamCount() > 1 && n.augmentationDots() == 0) fixed.set(owner, n.withBeamCount(1));
            }
        }
        int eighths = (int) (2 * pattern.span());
        var meter = eighths % 2 == 0 ? new ScoreMeterChange(0, eighths / 2, 4)
                : new ScoreMeterChange(0, eighths, 8);
        if (!notes.equals(fixed)) score = replaceNotes(score, fixed);
        return score.withMeterChanges(List.of(meter));
    }

    private static void placeHeldVoice(List<ScoreNoteEvent> row, ScoreMeterChange meter, List<ScoreRestEvent> rests,
            Map<ScoreNoteEvent, Placement> result) {
        float span = 4f * meter.numerator() / meter.denominator();
        if (span != 1.5f && span != 2 && span != 3) return;
        if (row.size() < 3 || row.get(0).staffCount() != 2) return;
        // Skip the common case of one stem direction per hand before sorting
        // or allocating any attack lists.
        int up = 0, down = 0;
        for (var n : row) {
            if (n.staffIndex() < 0 || n.staffIndex() > 1) return;
            if (n.stemDirection() > 0) up |= 1 << n.staffIndex();
            if (n.stemDirection() < 0) down |= 1 << n.staffIndex();
        }
        // An aligned rest may belong to the moving voice while the
        // opposing stem sustains the full bar. Check it against that pulse.
        int checked = 0;
        for (var rest : rests) {
            if (rest.staffCount() != 2 || rest.staffIndex() < 0 || rest.staffIndex() > 1) return;
            int bit = 1 << rest.staffIndex();
            if (span != 1.5f || (checked & bit) != 0 || rest.kind() != ScoreRestEvent.Kind.LITERAL) up &= ~bit;
            checked |= bit;
        }
        if ((up & down) == 0) return;
        row.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        for (int staff = 0; staff < 2; staff++) {
            if ((up & down & (1 << staff)) == 0) continue;
            var lane = new Lane();
            for (int i = 0; i < row.size(); i++) {
                var n = row.get(i);
                if (n.staffIndex() != staff) continue;
                if (n.staffCount() != 2 || n.tupletDivisor() != 1 || n.crossStaffBeam()
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || ScoreNoteTiming.grace(n)
                        || NoteOrnament.tremoloBeams(n.articulations()) != 0) {
                    lane.valid = false;
                    break;
                }
                lane.add(n.positionInMeasure(), ScoreNoteTiming.writtenDurationBeats(n), i, -1);
            }
            lane = heldColumns(lane);
            var shape = heldPattern(lane, row);
            if (shape == null || shape.span() != span || lane.attacks.get(0).length != span
                    || lane.attacks.subList(1, shape.divisions).stream().anyMatch(a -> a.length != shape.step)) continue;
            if ((checked & (1 << staff)) != 0) {
                var first = lane.attacks.get(0);
                float tolerance = .16f * (lane.attacks.get(1).x - first.x);
                boolean aligned = false;
                for (var rest : rests)
                    if (rest.staffIndex() == staff && rest.durationBeats() == shape.step
                            && Math.abs(rest.positionInMeasure() - first.x) <= tolerance) aligned = true;
                if (!aligned) continue;
            }
            for (int i = 0; i < shape.divisions; i++) {
                var a = lane.attacks.get(i);
                for (int owner : a.owners) result.put(row.get(owner), new Placement(i * shape.step, a.length, span));
            }
        }
    }


    // Both 3/4 and 6/8 fill three quarter beats. Distinguish them only
    // when the printed beams and both hands repeatedly divide the bar in two.
    private static boolean compoundPair(ScorePageInterpretation score, Lane[] lanes) {
        if (score.beamSource().groups().isEmpty()) return false;
        var groups = new HashMap<Integer, ScoreBeamSource.ResolvedGroup>();
        for (var group : score.beamSource().resolve().groups())
            for (var column : group.columns())
                if (column.usable())
                    for (int owner : column.owners())
                        if (groups.put(owner, group) != null) return false;

        int supported = 0, beamed = 0;
        for (int i = 0; i < lanes.length; i += 2) {
            var a = lanes[i];
            var b = lanes[i + 1];
            if (!a.fills(3) || !b.fills(3)) continue;
            int x = halfBar(a), y = halfBar(b);
            if (x < 0 || y < 0 || crossesHalf(a, x, groups) || crossesHalf(b, y, groups)) return false;
            if (Math.abs(a.attacks.get(0).x - b.attacks.get(0).x) > .06f
                    || Math.abs(a.attacks.get(x).x - b.attacks.get(y).x) > .06f) continue;
            boolean printed = pairedBeams(a, x, groups) || pairedBeams(b, y, groups);
            if (printed) beamed++;
            if (printed || repeatedRestPulse(a, x) || repeatedRestPulse(b, y)) supported++;
        }
        return supported >= 2 && beamed > 0;
    }

    private static boolean crossesHalf(Lane lane, int split,
            Map<Integer, ScoreBeamSource.ResolvedGroup> groups) {
        for (int left : lane.attacks.get(split - 1).owners) {
            var group = groups.get(left);
            if (group == null) continue;
            for (int right : lane.attacks.get(split).owners)
                if (groups.get(right) == group) return true;
        }
        return false;
    }

    private static boolean repeatedRestPulse(Lane lane, int split) {
        if (split != 2 || lane.attacks.size() != 4) return false;
        var a = lane.attacks;
        return a.get(0).length == a.get(2).length && a.get(1).length == a.get(3).length
                && a.get(0).rest < 0 && a.get(2).rest < 0 && a.get(1).rest >= 0 && a.get(3).rest >= 0;
    }

    private static int halfBar(Lane lane) {
        double time = 0;
        for (int i = 0; i < lane.attacks.size(); i++) {
            if (time == 1.5) return i;
            time += lane.attacks.get(i).length;
        }
        return -1;
    }

    private static boolean pairedBeams(Lane lane, int split,
            Map<Integer, ScoreBeamSource.ResolvedGroup> groups) {
        for (int side = 0; side < 2; side++) {
            int from = side == 0 ? 0 : split;
            int to = side == 0 ? split : lane.attacks.size();
            if (lane.attacks.get(from).rest >= 0) from++;
            if (to - from < 3) return false;
            var first = lane.attacks.get(from);
            if (first.owners.isEmpty()) return false;
            var group = groups.get(first.owners.get(0));
            if (group == null || group.columns().size() != to - from) return false;
            for (int j = from; j < to; j++) {
                var column = group.columns().get(j - from);
                if (!column.usable() || !lane.attacks.get(j).owners.containsAll(column.owners())
                        || j > from && (group.bridgeMask(j - from - 1) & 1) == 0) return false;
            }
        }
        return true;
    }


    private static int consensus(Lane[] lanes) {
        int usable = 0;
        int[] votes = new int[5], pairs = new int[5], dense = new int[5];
        for (int i = 0; i < lanes.length; i++) {
            var lane = lanes[i];
            if (lane.valid) usable++;
            for (int beat = 2; beat <= 4; beat++) {
                if (!lane.fills(beat)) continue;
                votes[beat]++;
                if (lane.attacks.size() >= 4) dense[beat]++;
                if (i % 2 == 1 && lanes[i - 1].fills(beat)) pairs[beat]++;
            }
        }
        // One short voice can mean silence, a pickup or missing ink. Require
        // repeated agreement in both hands and independent subdivisions.
        if (pairs[4] != 0) return 4;
        for (int b : new int[] {2, 3}) {
            if (pairs[b] >= 2 && dense[b] >= 2 && votes[b] * 2 >= usable
                    && votes[b] * 3 >= lanes.length
                    && votes[b] > 2 * votes[5 - b] && votes[b] > 2 * votes[4]) return b;
        }
        return 4;
    }

    private static ScorePageInterpretation recurrentTriplets(ScorePageInterpretation score, Lane[] lanes, int beats) {
        var grids = new ArrayList<Lane>();
        boolean anchored = false;
        for (int i = 0; i < lanes.length; i++) {
            if (!lanes[i].eighthGrid(beats)) continue;
            grids.add(lanes[i]);
            if (lanes[i ^ 1].fills(beats)) anchored = true;
        }
        if (grids.size() < 2 || !anchored || score.beamSource().groups().isEmpty()) return score;
        var starts = new HashMap<Integer, ScoreBeamSource.ResolvedGroup>();
        for (var group : score.beamSource().resolve().groups()) {
            if (group.columns().size() != 3 || group.columns().stream().anyMatch(c -> !c.usable())
                    || group.source().bridges().stream().anyMatch(mask -> mask != 1)) continue;
            for (int owner : group.columns().get(0).owners()) starts.put(owner, group);
        }
        int triples = 0;
        var supported = new ArrayList<Lane>();
        for (var lane : grids) {
            int groups = 0;
            for (int i = 0; i < lane.attacks.size(); i += 3) {
                for (int owner : lane.attacks.get(i).owners) {
                    var group = starts.get(owner);
                    if (group != null
                            && lane.attacks.get(i + 1).owners.containsAll(group.columns().get(1).owners())
                            && lane.attacks.get(i + 2).owners.containsAll(group.columns().get(2).owners())) {
                        groups++;
                        break;
                    }
                }
            }
            if (groups > 0) {
                supported.add(lane);
                triples += groups;
            }
        }
        if (supported.size() < 2 || triples < beats) return score;
        var notes = new ArrayList<>(score.notes());
        var rests = new ArrayList<>(score.rests());
        for (var lane : supported) {
            for (var a : lane.attacks) {
                for (int owner : a.owners) {
                    var n = notes.get(owner).withTupletRatio(3, 2);
                    if (n.leadingRestBeats() == .5f) n = n.withLeadingRest(1f / 3);
                    if (n.followingRestBeats() == .5f) n = n.withFollowingRest(1f / 3);
                    notes.set(owner, n);
                }
                if (a.rest >= 0) {
                    var r = rests.get(a.rest);
                    rests.set(a.rest, new ScoreRestEvent(r.measureIndex(), r.positionInMeasure(), r.pageY(),
                            r.pageHeight(), r.staffIndex(), r.staffCount(), 1.0 / 3));
                }
            }
        }
        var owners = new ArrayList<Integer>(notes.size());
        for (int i = 0; i < notes.size(); i++) owners.add(i);
        return score.withNotes(notes, owners)
                .withRests(rests);
    }



    // Under a full-bar chord, a tie into the next bar anchors the end of the
    // second voice. Count back through the short approach after a printed rest.
    private static void tiedApproach(ScorePageInterpretation score, List<ScoreNoteEvent> row,
            List<ScoreRestEvent> rests, List<Integer> ids, float span, Map<ScoreNoteEvent, Placement> out) {
        if (rests.size() != 1 || ids.size() < 4 || span < 2) return;
        var r = rests.get(0);
        var a = row.get(ids.get(ids.size() - 2));
        var b = row.get(ids.get(ids.size() - 1));
        if (r.kind() != ScoreRestEvent.Kind.LITERAL || r.staffIndex() != a.staffIndex()
                || a.stemDirection() == 0 || a.stemDirection() != b.stemDirection()
                || a.tiedFromPrevious() || b.tiedFromPrevious() || a.beamCount() != 2
                || a.augmentationDots() != 0 || a.followingRestBeats() != 0
                || a.leadingRestBeats() != r.durationBeats() || b.beamCount() != 0
                || b.unbeamedDurationBeats() < 1 || silentGap(b) || a.positionInMeasure() + .05f > b.positionInMeasure())
            return;
        double duration = ScoreNoteTiming.writtenDurationBeats(b);
        double start = span - duration - .25;
        if (start != r.durationBeats() + .25 || r.positionInMeasure() + .1f > a.positionInMeasure()) return;
        for (int i = 0; i < ids.size() - 2; i++) {
            var n = row.get(ids.get(i));
            if (n.stemDirection() != -a.stemDirection() || ScoreNoteTiming.writtenDurationBeats(n) != span
                    || silentGap(n) || Math.abs(n.positionInMeasure() - r.positionInMeasure()) > .035f) return;
        }
        for (var n : score.notes()) {
            if (n.measureIndex() == b.measureIndex() + 1 && n.staffIndex() == b.staffIndex()
                    && n.staffStep() == b.staffStep() && n.tiedFromPrevious() && n.positionInMeasure() < .2f) {
                out.put(a, new Placement(start, .25, span));
                out.put(b, new Placement(start + .25, duration, span));
                return;
            }
        }
    }

    // A slur can resemble a flag above a sustained note. The independently
    // held bar, rightmost attack, and written dot must agree on the repair.
    private static void dottedReentry(ScorePageInterpretation score, List<ScoreNoteEvent> row,
            List<Integer> ids, List<ScoreRestEvent> rests, float span, Map<ScoreNoteEvent, Placement> out) {
        var a = row.get(ids.get(0));
        var b = row.get(ids.get(1));
        var held = ScoreNoteTiming.writtenDurationBeats(a) == span ? a : b;
        var first = a == held ? b : a;
        var next = row.get(ids.get(2));
        var last = row.get(ids.get(3));
        if (span < 2.5 || span > 4 || held.stemDirection() != -first.stemDirection()
                || first.stemDirection() == 0 || next.stemDirection() != first.stemDirection()
                || last.stemDirection() != first.stemDirection()
                || ScoreNoteTiming.writtenDurationBeats(held) != span
                || first.beamCount() != 1 || first.augmentationDots() != 1
                || next.beamCount() != 1 || next.augmentationDots() != 0
                || ScoreNoteTiming.writtenDurationBeats(last) != span - 2
                || first.positionInMeasure() > .18f || Math.abs(held.positionInMeasure() - first.positionInMeasure()) > .02f
                || Math.abs(next.positionInMeasure() * span - 1.5) > .23
                || Math.abs(last.positionInMeasure() * span - 2) > .23
                || (last.positionInMeasure() - next.positionInMeasure()) * span < .28f
                || next.positionInMeasure() - first.positionInMeasure()
                        < 1.7 * (last.positionInMeasure() - next.positionInMeasure())) return;
        for (var r : rests) if (r.staffIndex() == first.staffIndex()) return;
        for (int i : ids) {
            var n = row.get(i);
            if (n.tiedFromPrevious() || n.boundaryTies() != 0 || silentGap(n)
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0 || out.containsKey(n)) return;
        }
        for (var group : score.beamSource().resolve().groups())
            for (var col : group.columns()) for (int owner : col.owners())
                if (score.notes().get(owner) == first) return;
        out.put(first, new Placement(0, 1.5, span));
        out.put(next, new Placement(1.5, .5, span));
        out.put(last, new Placement(2, span - 2, span));
        out.put(held, new Placement(0, span, span));
    }


    /** A chord and rest can precede the split into opposing stems. Close both
     * voices independently and check their common end before placing either. */
    private static boolean sharedVoicePickup(List<ScoreNoteEvent> row,List<ScoreRestEvent> rests,int staff,
            Lane moving,Lane sustained,float span,Map<ScoreNoteEvent,Placement> out) {
        if (!moving.valid || !sustained.valid || moving.attacks.size()<4 || sustained.attacks.size()<2
                || moving.span+.5!=span || sustained.span+1!=span || rests.size()!=1) return false;
        var pickup=moving.attacks.get(0);
        var rest=rests.get(0);
        if (pickup.owners.size()<2 || pickup.length!=.5 || rest.staffIndex()!=staff
                || rest.kind()!=ScoreRestEvent.Kind.LITERAL || rest.durationBeats()!=.5
                || rest.positionInMeasure()<pickup.x+.035f || rest.positionInMeasure()>moving.attacks.get(1).x-.035f
                || Math.abs(moving.attacks.get(1).x-sustained.attacks.get(0).x)>.022f) return false;
        for (int id:pickup.owners) if (row.get(id).followingRestBeats()!=.5f) return false;
        var a=moving.attacks.get(moving.attacks.size()-1);
        var b=sustained.attacks.get(sustained.attacks.size()-1);
        if (Math.abs(a.x-b.x)>.022f || a.length!=b.length) return false;
        for (var lane:List.of(moving,sustained)) {
            double beat=0;
            for (var attack:lane.attacks) {
                if (attack!=pickup && beat<1) beat=1;
                for (int i:attack.owners) out.put(row.get(i),new Placement(beat,attack.length,span));
                beat+=attack.length;
            }
        }
        return true;
    }

    // A voice that fills the bar can keep its own clock when another
    // voice reattacks during a sustain. Reject unexplained horizontal gaps.
    private static void independentVoices(ScorePageInterpretation score, List<ScoreNoteEvent> row,
            List<ScoreRestEvent> rests, float span,
            Map<ScoreNoteEvent, Placement> result) {
        int count = row.get(0).staffCount();
        if (count < 2 || count > 12 || count > 2 && span != 4) return;
        int up = 0, down = 0, sustained = 0;
        for (var n : row) {
            if (n.staffCount() != count || n.staffIndex() < 0 || n.staffIndex() >= count) return;
            if (n.stemDirection() > 0) up |= 1 << n.staffIndex();
            if (n.stemDirection() < 0) down |= 1 << n.staffIndex();
            if (n.stemDirection() == 0 && n.unbeamedDurationBeats() >= 4
                    && ScoreNoteTiming.writtenDurationBeats(n) == span)
                sustained |= 1 << n.staffIndex();
        }
        // A full-bar stemless note supplies the second voice only when all
        // stems in the moving line agree. Preserve the two-stem path.
        int moving = (up ^ down) & sustained;
        // Larger ensembles can confirm a held downbeat, but the two-stem
        // routines below assume exactly two staves.
        int voices = count == 2 ? (up & down) | moving : moving;
        if (voices == 0) return;
        for (int staff = 0; staff < count; staff++) {
            if ((voices & (1 << staff)) == 0) continue;
            var ids = new ArrayList<Integer>();
            boolean safe = true, divided = false;
            for (int i = 0; i < row.size(); i++) {
                var n = row.get(i);
                if (n.staffIndex() != staff) continue;
                divided |= n.tupletDivisor() != 1;
                if (n.crossStaffBeam() || n.kind() != ScoreNoteEvent.Kind.PITCHED
                        || ScoreNoteTiming.grace(n)
                        || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || result.containsKey(n)) safe = false;
                ids.add(i);
            }
            boolean held = (moving & (1 << staff)) != 0;
            if (!safe || ids.size() < (held ? 3 : 4)) continue;
            ids.sort(Comparator.comparingDouble(i -> row.get(i).positionInMeasure()));
            if (!held && !divided) tiedApproach(score, row, rests, ids, span, result);
            if (!held && !divided && ids.size() == 4) dottedReentry(score, row, ids, rests, span, result);
            if (!held && ids.size() < 5) continue;
            var upper = new Lane();
            var lower = new Lane();
            for (int i : ids) {
                var n = row.get(i);
                if (n.stemDirection() == 0) continue;
                var lane = n.stemDirection() > 0 ? upper : lower;
                if (NoteOrnament.tremoloBeams(n.articulations()) != 0) lane.valid = false;
                lane.add(n.positionInMeasure(), ScoreNoteTiming.writtenDurationBeats(n), i, -1);
            }
            if (divided) {
                // A complete melody keeps its own clock when the opposite
                // voice starts after a marked triplet rest.
                if (!held && span == (int) span && upper.fills((int) span) && upper.attacks.size() >= 2
                        && lower.valid && lower.attacks.size() >= 2
                        && Math.abs(lower.span + 1.0 / 3 - span) < .001
                        && row.get(lower.attacks.get(0).owners.get(0)).tupletDivisor() == 3) {
                    for (var r : rests) {
                        if (r.staffIndex() == staff && Math.abs(r.durationBeats() - 1.0 / 3) < .001
                                && r.positionInMeasure() < lower.attacks.get(0).x) {
                            placeClosed(row, upper, span, result, true);
                            break;
                        }
                    }
                }
                continue;
            }
            if (held) {
                var lane = upper.attacks.isEmpty() ? lower : upper;
                placeAgainstSustain(row, ids, rests, lane, span, result);
                continue;
            }
            if (sharedVoicePickup(row,rests,staff,lower,upper,span,result)
                    || sharedVoicePickup(row,rests,staff,upper,lower,span,result)) continue;
            // A reversal between consecutive beam groups can just follow the
            // melody across the staff. Do not close one part of a single run
            // against the whole bar unless the two voices actually overlap.
            // Require a run on each side. A short opposing pickup can coexist with a complete voice.
            if (upper.attacks.size() >= 3 && lower.attacks.size() >= 3
                    && (upper.attacks.get(0).x > lower.attacks.get(lower.attacks.size() - 1).x + .018f
                    || lower.attacks.get(0).x > upper.attacks.get(upper.attacks.size() - 1).x + .018f)) continue;
            if (!placeClosed(row, upper, span, result, false) && rests.isEmpty())
                parallelVoice(score, row, upper, staff, 1, span, result);
            if (!placeClosed(row, lower, span, result, false) && rests.isEmpty())
                parallelVoice(score, row, lower, staff, -1, span, result);
            alignedDottedPulses(row, upper, lower, span, result);
            alignedDottedPulses(row, lower, upper, span, result);
            alignedPulses(score, row, upper, lower, span, result);
            alignedPulses(score, row, lower, upper, span, result);
            displacedUnison(score, row, ids, span, result);
        }
    }

    // Opposing voices can share a pitch while one is printed a head-width to
    // the right. Merge only when that removes exactly the surplus in the bar.
    private static void displacedUnison(ScorePageInterpretation score, List<ScoreNoteEvent> row,
            List<Integer> ids, float span, Map<ScoreNoteEvent, Placement> out) {
        var first = row.get(ids.get(0));
        if (first.positionInMeasure() > .18f || score.rests().stream().anyMatch(r ->
                r.measureIndex() == first.measureIndex() && r.staffIndex() == first.staffIndex())) return;
        var columns = new ArrayList<Attack>();
        for (int id : ids) {
            var n = row.get(id);
            if (out.containsKey(n) || n.stemDirection() == 0 || n.articulations() != 0
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0) return;
            double duration = ScoreNoteTiming.writtenDurationBeats(n);
            if (columns.isEmpty() || n.positionInMeasure() - columns.get(columns.size() - 1).x >= .018f)
                columns.add(new Attack(n.positionInMeasure(), duration));
            var attack = columns.get(columns.size() - 1);
            attack.owners.add(id);
            attack.length = Math.min(attack.length, duration);
        }
        double total = 0;
        for (var column : columns) total += column.length;
        if (total <= span || columns.size() < 4) return;
        int split = -1;
        for (int k = 1; k < columns.size(); k++) {
            var a = columns.get(k - 1);
            var b = columns.get(k);
            if (b.x - a.x > .12f || b.owners.size() < 2 || a.length >= b.length
                    || total - b.length != span) continue;
            for (int i : a.owners) for (int j : b.owners) {
                var x = row.get(i);
                var y = row.get(j);
                if (x.diatonicPitchIdentity() != y.diatonicPitchIdentity()
                        || x.writtenAccidental() != y.writtenAccidental()
                        || x.octaveShift() != y.octaveShift()
                        || ScoreNoteTiming.writtenDurationBeats(x) != a.length
                        || ScoreNoteTiming.writtenDurationBeats(y) != b.length) continue;
                if (split != -1) return;
                split = k;
            }
        }
        if (split < 0) return;
        columns.get(split - 1).owners.addAll(columns.remove(split).owners);
        var last = columns.get(columns.size() - 1);
        if (last.x < .65f) return;
        double scale = (last.x - columns.get(0).x) / (span - last.length);
        double beat = 0;
        for (int k = 0; k < columns.size(); k++) {
            var a = columns.get(k);
            if (k + 1 < columns.size()) {
                double ratio = (columns.get(k + 1).x - a.x) / (a.length * scale);
                if (!(ratio >= .49 && ratio <= 1.56)) return;
            }
            for (int id : a.owners)
                if (beat + ScoreNoteTiming.writtenDurationBeats(row.get(id)) > span) return;
            beat += a.length;
        }
        beat = 0;
        for (var a : columns) {
            for (int id : a.owners) {
                var n = row.get(id);
                out.put(n, new Placement(beat, ScoreNoteTiming.writtenDurationBeats(n), span));
            }
            beat += a.length;
        }
    }

    // If one voice subdivides the bar, its confirmed onsets also locate
    // the beats of an independent voice. A printed beam overrides spacing.
    // In parallel octaves a false flag can shorten one voice and displace
    // every following beat. Trust the other hand only for a complete match
    // in pitch intervals, horizontal positions and all but one duration.
    private static void parallelVoice(ScorePageInterpretation score, List<ScoreNoteEvent> row,
            Lane moving, int staff, int direction, float span, Map<ScoreNoteEvent, Placement> out) {
        if (!moving.valid || moving.attacks.size() <= span || moving.span + .5 != span) return;
        var peers = new ArrayList<Integer>();
        for (int i = 0; i < row.size(); i++) {
            var n = row.get(i);
            if (n.staffIndex() != staff && n.stemDirection() == direction) peers.add(i);
        }
        if (peers.size() != moving.attacks.size()) return;
        peers.sort(Comparator.comparingDouble(i -> row.get(i).positionInMeasure()));
        int shift = 0;
        Attack shortNote = null;
        for (int i = 0; i < peers.size(); i++) {
            var a = moving.attacks.get(i);
            if (a.owners.size() != 1) return;
            var first = row.get(a.owners.get(0));
            var other = row.get(peers.get(i));
            if (other.kind() != ScoreNoteEvent.Kind.PITCHED) return;
            int delta = first.diatonicPitchIdentity() - other.diatonicPitchIdentity();
            if (i == 0) shift = delta;
            if (out.containsKey(first) || shift == 0 || shift % 7 != 0 || delta != shift || Math.abs(a.x - other.positionInMeasure()) > .02f
                    || silentGap(first) || silentGap(other) || first.tiedFromPrevious() || other.tiedFromPrevious()
                    || first.augmentationDots() != 0 || other.augmentationDots() != 0
                    || other.tupletDivisor() != 1 || other.crossStaffBeam() || ScoreNoteTiming.grace(other)
                    || other.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || NoteOrnament.tremoloBeams(other.articulations()) != 0) return;
            double length = ScoreNoteTiming.writtenDurationBeats(other);
            if (length != a.length) {
                if (shortNote != null || length != 1 || a.length != .5 || first.beamCount() != 1) return;
                shortNote = a;
            }
        }
        if (shortNote == null) return;
        var candidate = row.get(shortNote.owners.get(0));
        for (var group : score.beamSource().resolve().groups())
            for (var column : group.columns()) for (int id : column.owners())
                if (score.notes().get(id) == candidate) return;
        shortNote.length = 1;
        moving.span += .5;
        if (!placeClosed(row, moving, span, out, false)) {
            shortNote.length = .5;
            moving.span -= .5;
        }
    }

    private static void alignedPulses(ScorePageInterpretation score, List<ScoreNoteEvent> row,
            Lane pulse, Lane moving, float span, Map<ScoreNoteEvent, Placement> out) {
        if (!pulse.valid || pulse.attacks.size() != span || span < 3 || moving.attacks.size() <= span) return;
        var predicted = new IdentityHashMap<ScoreNoteEvent, Placement>();
        // Allow displaced seconds up to a small fraction of the beat.
        float tolerance = Math.max(.025f, Math.min(.04f, .14f / span));
        boolean quarter = false, flagged = false;
        int j = 0;
        for (int beat = 0; beat < pulse.attacks.size(); beat++) {
            var a = pulse.attacks.get(beat);
            while (j < moving.attacks.size() && moving.attacks.get(j).x < a.x - tolerance) j++;
            if (j == moving.attacks.size()) return;
            var b = moving.attacks.get(j);
            var reference = out.get(row.get(b.owners.get(0)));
            if (reference == null || reference.onset() != beat || Math.abs(b.x - a.x) > tolerance) return;
            if (a.length == 1) quarter = true;
            else if (a.length == .5) flagged = true;
            else return;
            for (int i : a.owners) {
                var n = row.get(i);
                if (n.leadingRestBeats() != 0 || n.followingRestBeats() != 0 || n.augmentationDots() != 0) return;
                predicted.put(n, new Placement(beat, 1, span));
            }
        }
        if (!flagged) return;
        if (!quarter) {
            // A slur crossing several shafts can suggest flags on every beat.
            // Require repeated chords against a complete faster line. A rest
            // or a real beam can instead account for the short durations.
            var first = row.get(pulse.attacks.get(0).owners.get(0));
            if (moving.attacks.size() < 3 * span
                    || pulse.attacks.stream().filter(a -> a.owners.size() > 1).count() < 2
                    || score.rests().stream().anyMatch(r -> r.measureIndex() == first.measureIndex()
                            && r.staffIndex() == first.staffIndex())) return;
            for (var n : predicted.keySet())
                if (n.tiedFromPrevious() || n.articulations() != 0) return;
        }
        for (var group : score.beamSource().resolve().groups())
            for (var column : group.columns()) for (int index : column.owners())
                if (index >= 0 && index < score.notes().size() && predicted.containsKey(score.notes().get(index))) return;
        out.putAll(predicted);
    }

    // A stemless whole note can sit beside the opening attack instead of
    // directly above it. Require the moving voice to fill the same bar on
    // its own. A later entrance or a printed rest must keep its own clock.
    private static void placeAgainstSustain(List<ScoreNoteEvent> row, List<Integer> ids,
            List<ScoreRestEvent> rests, Lane lane, float span, Map<ScoreNoteEvent, Placement> out) {
        if (!lane.valid || lane.span != span || lane.attacks.size() < 2) return;
        int staff = row.get(ids.get(0)).staffIndex();
        for (var rest : rests) if (rest.staffIndex() == staff) return;
        var first = lane.attacks.get(0);
        float limit = Math.min(.08f, .35f * (lane.attacks.get(1).x - first.x));
        if (first.x > .30f) return;
        boolean displaced = false;
        for (int id : ids) {
            var n = row.get(id);
            if (silentGap(n) || NoteOrnament.tremoloBeams(n.articulations()) != 0) return;
            if (n.stemDirection() != 0) continue;
            float offset = Math.abs(n.positionInMeasure() - first.x);
            if (n.unbeamedDurationBeats() < 4
                    || ScoreNoteTiming.writtenDurationBeats(n) != span
                    || (offset > limit || n.staffCount() > 2)
                            && !confirmedHeldOpening(row, n, lane, span)) return;
            if (offset >= .018f) displaced = true;
        }
        if (!displaced || !placeClosed(row, lane, span, out, true)) return;
        for (int id : ids) {
            var n = row.get(id);
            if (n.stemDirection() == 0) out.put(n, new Placement(0, span, span));
        }
    }


    // A displaced whole note can leave a full head width before the first
    // stem. Require another staff at that downbeat and a complete chord line.
    private static boolean confirmedHeldOpening(List<ScoreNoteEvent> row, ScoreNoteEvent hold,
            Lane lane, float span) {
        var first = lane.attacks.get(0);
        float offset = first.x - hold.positionInMeasure();
        if (span != 4 || offset <= 0 || offset > .15f || hold.positionInMeasure() > .20f
                || lane.attacks.size() < 3 || offset >= lane.attacks.get(1).x - first.x) return false;
        for (var a : lane.attacks) if (a.owners.size() < 2) return false;
        for (var n : row) {
            if (n.staffIndex() != hold.staffIndex() && n.stemDirection() == 0
                    && Math.abs(n.positionInMeasure() - hold.positionInMeasure()) <= .025f
                    && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                    && !n.crossStaffBeam() && !silentGap(n) && n.beamCount() == 0
                    && n.tupletDivisor() == 1 && n.unbeamedDurationBeats() == span
                    && ScoreNoteTiming.writtenDurationBeats(n) == span) return true;
        }
        return false;
    }

    // A slower compound voice has fewer attacks than quarter beats. Only
    // synchronize it when every dotted pulse shares an independently timed attack.
    private static void alignedDottedPulses(List<ScoreNoteEvent> row, Lane pulse, Lane moving,
            float span, Map<ScoreNoteEvent, Placement> out) {
        if (!pulse.valid || !moving.valid || pulse.span != span || moving.span != span
                || pulse.attacks.size() < 2 || pulse.attacks.size() * 1.5 != span
                || moving.attacks.size() <= pulse.attacks.size()) return;
        int next = 0;
        for (int i = 0; i < pulse.attacks.size(); i++) {
            var a = pulse.attacks.get(i);
            if (a.length != 1.5) return;
            for (int index : a.owners) {
                var n = row.get(index);
                if (n.augmentationDots() != 1 || n.beamCount() != 0 || silentGap(n) || out.containsKey(n)) return;
            }
            while (next < moving.attacks.size() && moving.attacks.get(next).x < a.x - .018f) next++;
            if (next == moving.attacks.size()) return;
            var aligned = moving.attacks.get(next++);
            var clock = out.get(row.get(aligned.owners.get(0)));
            if (Math.abs(aligned.x - a.x) > .018f || clock == null || clock.onset() != 1.5 * i) return;
        }
        for (int i = 0; i < pulse.attacks.size(); i++)
            for (int index : pulse.attacks.get(i).owners) out.put(row.get(index), new Placement(1.5 * i, 1.5, span));
    }

    private static boolean placeClosed(List<ScoreNoteEvent> row, Lane lane, float span,
            Map<ScoreNoteEvent, Placement> out, boolean held) {
        var attacks = lane.attacks;
        // Undivided quarter chords have separate cross-staff and rest checks.
        if (!lane.valid || !held && (attacks.size() < 4 || attacks.size() <= span)) return false;
        var first = attacks.get(0);
        var last = attacks.get(attacks.size() - 1);
        double time = row.get(first.owners.get(0)).leadingRestBeats();
        double end = row.get(last.owners.get(0)).followingRestBeats();
        if (Math.abs(lane.span + time + end - span) > .001 || last.x - first.x < .5) return false;
        for (var a : attacks) for (int id : a.owners) {
            var n = row.get(id);
            if (a != first && n.leadingRestBeats() != 0 || a != last && n.followingRestBeats() != 0) return false;
        }
        double scale = (last.x - first.x) / (lane.span - last.length);
        for (int k = 0; k + 1 < attacks.size(); k++) {
            var a = attacks.get(k);
            double ratio = (attacks.get(k + 1).x - a.x) / (scale * a.length);
            if (!(ratio >= .49 && ratio <= 1.56)) return false;
        }
        for (var a : attacks) {
            for (int i : a.owners) out.put(row.get(i), new Placement(time, a.length, span));
            time += a.length;
        }
        return true;
    }


    record Placement(double onset, double duration, float span, boolean confirmsPeerOnset) {
        Placement(double onset, double duration, float span) {
            this(onset, duration, span, false);
        }
    }

    // A hand can move to the other staff without leaving its own beam.
    // Prove two simultaneous voices by their opposing stems and a complete
    // sequence of paired attacks. The timing session checks the implied span.
    private static void pairedBeamVoices(List<ScoreNoteEvent> row, float meterSpan,
            Map<ScoreNoteEvent, Placement> result) {
        if (row.size() < 8 || row.size() % 2 != 0) return;
        int beams = row.get(0).beamCount();
        if (beams < 1 || beams > 3) return;
        boolean crossed = false;
        for (var note : row) {
            if (note.staffCount() != 2 || note.beamCount() != beams || note.stemDirection() == 0
                    || note.tupletDivisor() != 1 || note.augmentationDots() != 0
                    || note.leadingRestBeats() > 0 || note.followingRestBeats() > 0
                    || ScoreNoteTiming.grace(note) || result.containsKey(note)) return;
            crossed |= note.crossStaffBeam();
        }
        if (!crossed) return;
        var sorted = new ArrayList<>(row);
        sorted.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        int count = sorted.size() / 2;
        float step = (sorted.get(sorted.size() - 2).positionInMeasure()
                - sorted.get(0).positionInMeasure()) / (count - 1);
        if (step * count < .72f) return;
        for (int i = 0; i < sorted.size(); i += 2) {
            var a = sorted.get(i);
            var b = sorted.get(i + 1);
            if (a.stemDirection() == b.stemDirection()
                    || b.positionInMeasure() - a.positionInMeasure() > .35f * step) return;
            for (int j = i; j < i + 2; j++) {
                var n = sorted.get(j);
                int hand = n.stemDirection() > 0 ? 0 : 1;
                if (n.crossStaffBeam() != (hand != n.staffIndex())) return;
            }
            if (i > 0 && Math.abs(a.positionInMeasure() - sorted.get(i - 2).positionInMeasure() - step)
                    > .35f * step) return;
        }
        float duration = 1f / (1 << beams);
        if (meterSpan > 0 && count * duration != meterSpan) return;
        for (int i = 0; i < sorted.size(); i++) {
            result.put(sorted.get(i), new Placement((i / 2) * duration, duration, count * duration));
        }
    }


    // A regularly repeated chord can still carry isolated false flags. Require
    // agreement across the whole staff, including both ends of the pulse train.
    private static void repeatedChordLane(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests,
            int hand, float meterSpan, Map<ScoreNoteEvent, Placement> result) {
        int size = 0, quarters = 0, eighths = 0;
        for (var n : row) {
            if (n.staffIndex() != hand) continue;
            if (n.staffCount() != 2 || n.crossStaffBeam() || n.tupletDivisor() != 1
                    || n.augmentationDots() != 0 || n.followingRestBeats() > 0 || n.tiedFromPrevious()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || ScoreNoteTiming.grace(n) || result.containsKey(n)) return;
            if (n.beamCount() == 0) {
                if (n.unbeamedDurationBeats() != 1) return;
                quarters++;
            }
            if (n.beamCount() == 1) eighths++;
            size++;
        }
        if (size < 8 || Math.max(quarters, eighths) * 2 < size
                || Math.max(quarters, eighths) == size) return;
        var notes = new ArrayList<ScoreNoteEvent>(size);
        for (var n : row) if (n.staffIndex() == hand) notes.add(n);
        notes.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        var starts = new ArrayList<Integer>();
        float x = -1;
        for (int i = 0; i < size; i++) {
            var n = notes.get(i);
            if (n.positionInMeasure() - x > .035f) {
                x = n.positionInMeasure();
                starts.add(i);
            }
        }
        int count = starts.size();
        if (count < 4 || size < count * 2) return;
        float first = notes.get(0).positionInMeasure();
        float spacing = (x - first) / (count - 1);
        if (spacing * count < .7f || first > 1.6f * spacing || 1 - x > spacing * 2) return;
        if (1 - x > spacing * 1.2f) {
            // The other hand can divide the final pulse. Require the printed
            // meter and both the shared attack and a trailing shorter note.
            if (quarters <= eighths || meterSpan != count) return;
            boolean simultaneous = false, divided = false;
            for (var n : row) {
                if (n.staffIndex() == hand) continue;
                float offset = (n.positionInMeasure() - x) / spacing;
                if (Math.abs(offset) < .16f) simultaneous = true;
                if (offset > .3f && offset <= 1.2f && n.beamCount() > 0) divided = true;
            }
            if (!simultaneous || !divided) return;
        }
        if (quarters == eighths) return;
        // Disregard an opening header fragment only when it precedes the
        // first chord and the printed attacks alone account for the bar.
        boolean header = false;
        for (var rest : rests) {
            if (rest.staffIndex() != hand) continue;
            if (rest.measureIndex() != 0 || rest.positionInMeasure() >= first - .8f * spacing) return;
            header = true;
        }
        if (!rests.isEmpty() && !header) return;
        float duration = quarters > eighths ? 1f : .5f;
        if (meterSpan > 0 && count * duration != meterSpan) return;
        int supported = 0;
        starts.add(size);
        for (int i = 0; i < count; i++) {
            int from = starts.get(i), to = starts.get(i + 1);
            float at = notes.get(from).positionInMeasure();
            if (to - from < 2 || Math.abs(at - first - spacing * i) > spacing * .26f
                    || notes.get(to - 1).positionInMeasure() - at > spacing * .16f) return;
            boolean anchor = false;
            for (int j = from; j < to; j++) {
                var n = notes.get(j);
                if (n.leadingRestBeats() > 0 && (i != 0 || !header)) return;
                if (n.beamCount() == (duration == 1 ? 0 : 1)) anchor = true;
            }
            if (anchor) supported++;
        }
        if (supported < count - 1) return;
        for (int i = 0; i < count; i++)
            for (int j = starts.get(i); j < starts.get(i + 1); j++)
                result.put(notes.get(j), new Placement(i * duration, duration, count * duration));
    }


    // When one hand states every beat, solve the other hand one beat at a
    // time. A spacing error must not displace a later, complete subdivision.
    private static void sharedBeatAnchors(List<ScoreNoteEvent> row, float span,
            Map<ScoreNoteEvent, Placement> result) {
        sharedBeatAnchors(row, span, result, null);
    }

    static void sharedBeatAnchors(List<ScoreNoteEvent> row, float span,
            Map<ScoreNoteEvent, Placement> result, Map<ScoreNoteEvent, DottedPianoClock.Slot> verifiedBass) {
        if (span < 2 || span > 6 || span != (int) span || row.size() < 2 * span + 1) return;
        boolean tied = false;
        for (var n : row) {
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.crossStaffBeam() || n.tupletDivisor() != 1 || ScoreNoteTiming.grace(n)
                    || n.leadingRestBeats() != 0 || (verifiedBass == null || n.staffIndex() == 0) && n.followingRestBeats() != 0
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0 || result.containsKey(n)) return;
            tied |= n.tiedFromPrevious();
        }
        if (!tied) return;
        var order = new ArrayList<Integer>(row.size());
        for (int i = 0; i < row.size(); i++) order.add(i);
        order.sort(Comparator.comparingDouble(i -> row.get(i).positionInMeasure()));
        var lanes = new Lane[] {new Lane(), new Lane()};
        for (int i : order) {
            var n = row.get(i);
            if (verifiedBass != null && n.staffIndex() == 1) {
                var slot = verifiedBass.get(n);
                if (slot == null) return;
                if (slot.onset() == Math.floor(slot.onset())) lanes[1].add(n.positionInMeasure(), 1, i, -1);
            } else lanes[n.staffIndex()].add(n.positionInMeasure(), ScoreNoteTiming.writtenDurationBeats(n), i, -1);
        }
        if (!lanes[0].valid || !lanes[1].valid || (lanes[0].span == span) == (lanes[1].span == span)) return;
        int ref = lanes[0].span == span ? 0 : 1;
        var moving = lanes[1 - ref].attacks;
        if (moving.size() <= span) return;
        int[] starts = new int[(int) span + 1];
        double time = 0;
        int next = 0, cursor = 0;
        for (var a : lanes[ref].attacks) {
            if (time == next) {
                while (cursor < moving.size() && moving.get(cursor).x < a.x - .018f) cursor++;
                if (cursor >= moving.size() || moving.get(cursor).x > a.x + .018f
                        || cursor + 1 < moving.size() && moving.get(cursor + 1).x <= a.x + .018f) return;
                starts[next++] = cursor++;
            }
            time += a.length;
        }
        if (next != span || starts[0] != 0) return;
        starts[next] = moving.size();
        var scales = new double[next];
        for (int beat = 0; beat < next; beat++) {
            int begin = starts[beat], end = starts[beat + 1];
            double written = 0;
            for (int i = begin; i < end; i++) written += moving.get(i).length;
            double scale = 1;
            if (written != 1) {
                if (end == moving.size() || end - begin != 2) return;
                var a = moving.get(begin);
                var b = moving.get(begin + 1);
                var c = moving.get(end);
                if (a.owners.size() != 1 || b.owners.size() != 1 || c.owners.size() != 1) return;
                var first = row.get(a.owners.get(0));
                var last = row.get(b.owners.get(0));
                var tiedTo = row.get(c.owners.get(0));
                if (!tiedTo.tiedFromPrevious() || last.diatonicPitchIdentity() != tiedTo.diatonicPitchIdentity()
                        || first.stemDirection() == 0 || first.stemDirection() != last.stemDirection()) return;
                double ratio = (b.x - a.x) / (c.x - a.x);
                if (written < 1 && 1 - written <= .125 && last.augmentationDots() > 0
                        && Math.abs(ratio - a.length) <= .15) {
                    // The tie continues to the next beat. Keep the short pickup.
                    b.length = 1 - a.length;
                } else if (written == 1.5 && first.tiedFromPrevious()
                        && first.augmentationDots() == 0 && last.augmentationDots() == 0
                        && Math.abs(ratio - a.length / written) <= .12) {
                    // A tied quarter and eighth between consecutive beats divide that beat 2:1.
                    scale = 2.0 / 3;
                } else return;
            }
            scales[beat] = scale;
        }
        // Nothing is published until every interval has a consistent reading.
        for (int beat = 0; beat < next; beat++) {
            time = beat;
            for (int i = starts[beat]; i < starts[beat + 1]; i++) {
                var a = moving.get(i);
                double duration = a.length * scales[beat];
                for (int id : a.owners) result.put(row.get(id), new Placement(time, duration, span));
                time += duration;
            }
        }
    }


    // In a three-part score a terminal beat of silence may not have
    // survived on one staff. Its last attack must finish exactly where
    // another complete part begins a full beat of printed rests. Keep
    // every written duration and require independent attacks throughout.
    private static boolean endsAtRest(Lane shortPart, Lane[] lanes, int beats) {
        int size = shortPart.attacks.size();
        if (!shortPart.valid || size < 5 || shortPart.span != beats - 1
                || shortPart.attacks.get(size - 1).rest >= 0
                || shortPart.attacks.get(size - 1).length != 1) return false;
        for (var other : lanes) {
            if (!other.fills(beats)) continue;
            double time = 0, at = 0;
            int matches = 0, index = 0;
            boolean rest = false;
            for (var attack : other.attacks) {
                if (time >= shortPart.span) {
                    if (attack.rest < 0) {
                        rest = false;
                        break;
                    }
                    if (time == shortPart.span) rest = true;
                } else if (attack.rest < 0) {
                    while (index < size && at < time) at += shortPart.attacks.get(index++).length;
                    if (at == time && index < size) {
                        var a = shortPart.attacks.get(index);
                        if (a.rest < 0 && Math.abs(a.x - attack.x) <= .018f) matches++;
                    }
                }
                time += attack.length;
            }
            if (rest && matches >= 4) return true;
        }
        return false;
    }

    // With the bar accounted for, keep engraved spacing from
    // stretching a short rest. Require independently aligned time columns.
    static void alignedRestColumns(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests,
            int beats, Map<ScoreNoteEvent, Placement> out) {
        if (beats < 2 || beats > 6 || row.size() < 5 || row.size() > 64 || rests.size() > 24) return;
        int count = row.get(0).staffCount();
        if (count < 2 || count > 3) return;
        boolean shortRest = false;
        for (var r : rests) {
            if (r.staffCount() != count || r.staffIndex() < 0 || r.staffIndex() >= count
                    || r.kind() != ScoreRestEvent.Kind.LITERAL) return;
            shortRest |= r.durationBeats() == .5 || r.durationBeats() == .25;
        }
        if (!shortRest) return;
        for (var n : row)
            if (n.staffCount() != count || n.staffIndex() < 0 || n.staffIndex() >= count
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.tupletDivisor() != 1 || n.crossStaffBeam() || n.tiedFromPrevious()
                    || n.stemDirection() == 0 || n.beamCount() == 0 && n.unbeamedDurationBeats() <= 0
                    || ScoreNoteTiming.grace(n) || NoteOrnament.tremoloBeams(n.articulations()) != 0
                    || out.containsKey(n)) return;
        Lane[] lanes = new Lane[count];
        for (int i = 0; i < count; i++) lanes[i] = new Lane();
        var order = new ArrayList<Integer>(row.size() + rests.size());
        for (int i = 0; i < row.size(); i++) order.add(i);
        for (int i = 0; i < rests.size(); i++) order.add(~i);
        order.sort(Comparator.comparingDouble(i -> i < 0 ? rests.get(~i).positionInMeasure()
                : row.get(i).positionInMeasure()));
        for (int i : order) {
            if (i < 0) {
                var r = rests.get(~i);
                lanes[r.staffIndex()].add(r.positionInMeasure(), r.durationBeats(), -1, ~i);
            } else {
                var n = row.get(i);
                lanes[n.staffIndex()].add(n.positionInMeasure(), ScoreNoteTiming.writtenDurationBeats(n), i, -1);
            }
        }
        float[] left = new float[4 * beats], right = new float[4 * beats];
        int[] hands = new int[left.length];
        int sustained = 0;
        boolean trailingSilence = false;
        boolean openingRest = false;
        for (int hand = 0; hand < count; hand++) {
            var lane = lanes[hand];
            // A full-bar hold has no later onset. Only the other two
            // parts can supply the second independent time column.
            if (count == 3 && !trailingSilence && endsAtRest(lane, lanes, beats)) {
                trailingSilence = true;
            } else if (!lane.fills(beats)) {
                if (count != 3 || sustained != 0 || !lane.valid || lane.span != beats
                        || lane.attacks.size() != 1 || lane.attacks.get(0).rest >= 0) return;
                sustained = 1 << hand;
            }
            if (lane.attacks.get(0).x > .2f) return;
            openingRest |= lane.attacks.get(0).rest >= 0 && lane.attacks.get(0).length <= .5;
            int tick = 0;
            double silence = 0, following = 0;
            for (var a : lane.attacks) {
                if (a.length < .25 || a.length * 4 != Math.rint(a.length * 4)) return;
                // Note-level rest hints describe the same printed silence.
                // Do not count it twice or discard a contradictory hint.
                if (a.rest >= 0) silence += a.length;
                else {
                    if (following > silence) return;
                    following = 0;
                    int stem = row.get(a.owners.get(0)).stemDirection();
                    for (int id : a.owners) {
                        var n = row.get(id);
                        if (n.stemDirection() != stem || n.leadingRestBeats() > silence) return;
                        following = Math.max(following, n.followingRestBeats());
                    }
                    silence = 0;
                }
                // Compare the full column envelope. Three pairwise-close
                // neighbors can otherwise drift farther than one chord.
                float end = a.owners.isEmpty() ? a.x : row.get(a.owners.get(a.owners.size() - 1)).positionInMeasure();
                left[tick] = hands[tick] == 0 ? a.x : Math.min(left[tick], a.x);
                right[tick] = Math.max(right[tick], end);
                if (tick != 0 && right[tick] - left[tick] > .018f) return;
                hands[tick] |= 1 << hand;
                tick += (int) (4 * a.length);
            }
            if (following > silence || silence == beats) return;
        }
        // Only a leading rest opposite a held part gets extra clearance.
        // Check after visiting every part so staff order cannot decide it.
        boolean heldPair = count == 2 && (underHold(lanes[0], lanes[1]) || underHold(lanes[1], lanes[0]));
        float openingLimit = .018f;
        if (heldPair || openingRest && sustained != 0) openingLimit = .020f;
        // On angled pages the rest and outer noteheads may straddle the
        // first column. Only four later shared attacks justify the extra drift.
        if (openingRest && trailingSilence && sustained == 0) openingLimit = .025f;
        if (right[0] - left[0] > openingLimit) return;
        // Every moving part needs a shared column beyond the opening downbeat.
        int all = (1 << count) - 1, anchored = sustained;
        float previous = -1;
        for (int i = 0; i < left.length; i++) {
            if (hands[i] == 0) continue;
            if (left[i] - previous < .018f) return;
            previous = right[i];
            if (i > 0 && Integer.bitCount(hands[i]) > 1) anchored |= hands[i];
        }
        if (anchored != all && !heldPair) return;
        for (var lane : lanes) {
            double time = 0;
            for (var a : lane.attacks) {
                for (int i : a.owners) out.put(row.get(i), new Placement(time, a.length, beats));
                time += a.length;
            }
        }
    }

    // With no second shared onset, require a complete beamed line between
    // rests under a held chord. The chord change must fall inside the final
    // silence, and the column checks above must agree with that order.
    private static boolean underHold(Lane moving, Lane held) {
        if (held.attacks.size() != 2 || moving.attacks.size() < 5) return false;
        var first = held.attacks.get(0);
        var last = moving.attacks.get(moving.attacks.size() - 1);
        if (first.owners.size() < 2 || held.attacks.get(1).owners.size() < 2
                || first.length < 2 || moving.attacks.get(0).rest < 0
                || moving.attacks.get(0).length != .25 || last.rest < 0
                || last.length < 1 || moving.span - last.length >= first.length) return false;
        for (int i = 1; i < moving.attacks.size() - 1; i++) {
            var a = moving.attacks.get(i);
            if (a.rest >= 0 || a.length != .25 && a.length != .5) return false;
        }
        return true;
    }

    // When the staves interlock, a missing rest must not pull the next
    // attack backwards. Require every subdivision to be visible in at
    // least one hand and confirm the pulse against printed rests.
    private static void interlockingSixteenths(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests,
            int beats, Map<ScoreNoteEvent, Placement> out) {
        int count = beats * 4;
        if (beats < 2 || beats > 4 || rests.size() < 2 || row.size() < count || row.size() > count * 4) return;
        int shortNotes = 0;
        float first = 1, last = 0;
        for (var n : row) {
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.tupletDivisor() != 1 || n.augmentationDots() != 0
                    || n.beamCount() < 1 || n.beamCount() > 2
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0 || ScoreNoteTiming.grace(n)
                    || n.leadingRestBeats() > .25 || n.followingRestBeats() > .25 || out.containsKey(n)) return;
            first = Math.min(first, n.positionInMeasure());
            last = Math.max(last, n.positionInMeasure());
            if (n.beamCount() == 2) shortNotes++;
        }
        float step = (last - first) / (count - 1);
        if (shortNotes < count - 2 || step * count < .84f || first > step || 1 - last > 1.4f * step) return;
        int[] hands = new int[count];
        for (var n : row) {
            float tick = (n.positionInMeasure() - first) / step;
            int slot = Math.round(tick);
            if (Math.abs(tick - slot) > .32 || slot + 2 - n.beamCount() >= count) return;
            hands[slot] |= 1 << n.staffIndex();
        }
        int upper = 0, lower = 0;
        for (int mask : hands) {
            if (mask == 0) return;
            if (mask == 1) upper++;
            if (mask == 2) lower++;
        }
        if (upper < beats || lower < beats) return;
        int supported = 0;
        for (var r : rests) {
            if (r.staffCount() != 2 || r.staffIndex() < 0 || r.staffIndex() > 1 || r.durationBeats() != .25) return;
            float tick = (r.positionInMeasure() - first) / step;
            int slot = Math.round(tick);
            if (slot >= 0 && slot < count && Math.abs(tick - slot) <= .32
                    && hands[slot] == (1 << (1 - r.staffIndex()))) supported |= 1 << slot;
        }
        if (Integer.bitCount(supported) < beats) return;
        for (var n : row) {
            int slot = Math.round((n.positionInMeasure() - first) / step);
            out.put(n, new Placement(slot * .25, n.beamCount() == 1 ? .5 : .25, beats));
        }
    }

    // Two matching chord releases can leave a final quarter of silence.
    // Keep the attacks together instead of spreading them across the bar.
    private static void compactChords(List<ScoreNoteEvent> row, float span, boolean last,
            Map<ScoreNoteEvent, Placement> out) {
        if (row.size() < 4 || row.size() > 16 || span < 2 || span > 4 || span != Math.rint(span)) return;
        var active = new ArrayList<ScoreNoteEvent>();
        ScoreNoteEvent whole = null;
        for (var n : row) {
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1 || n.beamCount() != 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.tupletDivisor() != 1 || silentGap(n) || n.tiedFromPrevious() || n.crossStaffBeam()
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0 || ScoreNoteTiming.grace(n)
                    || out.containsKey(n)) return;
            if (n.unbeamedDurationBeats() == 4 && n.augmentationDots() == 0 && n.stemDirection() == 0 && whole == null) whole = n;
            else if (n.boundaryTies() == 0 && n.unbeamedDurationBeats() <= 2) active.add(n);
            else return;
        }
        if (whole == null && !last) return;
        active.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        float start = active.get(0).positionInMeasure();
        double[] end = {0, 0}, duration = {0, 0};
        int[] count = {0, 0};
        float[] x = {-1, -1};
        var plan = new IdentityHashMap<ScoreNoteEvent, Placement>();
        boolean dotted = false;
        for (var n : active) {
            int hand = n.staffIndex();
            double d = ScoreNoteTiming.writtenDurationBeats(n);
            if (count[hand] == 0 && n.positionInMeasure() - start > .035f) return;
            if (d != 1 && d != 2 && d != 3) return;
            if (n.positionInMeasure() - x[hand] > .035f) {
                if (x[hand] >= 0 && n.positionInMeasure() - x[hand] < .18f) return;
                x[hand] = n.positionInMeasure();
                end[hand] += d;
                duration[hand] = d;
            }
            if (d != duration[hand]) return;
            count[hand]++;
            if (whole != null && d == 3 && whole.staffIndex() == hand
                    && Math.abs(whole.positionInMeasure() - x[hand]) <= .025f) dotted = true;
            plan.put(n, new Placement(end[hand] - d, d, span));
        }
        if (dotted) count[whole.staffIndex()]++;
        if (count[0] < 2 || count[1] < 2 || end[0] != end[1]) return;
        if (last && end[0] == span - 1 && start < .34f && Math.max(x[0], x[1]) < .62f) {
            if (whole != null) {
                if (!dotted || whole.boundaryTies() != 0) return;
                plan.put(whole, new Placement(0, 3, span));
            }
            out.putAll(plan);
        } else if (whole != null && span == 2 && end[0] == 2 && Math.abs(x[0] - x[1]) < .035f
                && Math.max(x[0], x[1]) - start < .04f && whole.positionInMeasure() < start
                && start - whole.positionInMeasure() < .08f) {
            // An extra stemless detection cannot delay a whole bar of half notes.
            for (var n : active) out.put(n, new Placement(0, 2, 2));
        }
    }

    // A system can end mid-bar. When a single held note closes exactly
    // with a separately stemmed beam run, preserve the printed durations
    // even if the current meter has time left over.
    static void partialEnding(List<ScoreNoteEvent> row, float span, Map<ScoreNoteEvent, Placement> out) {
        partialEnding(row,span,out,List.of());
    }

    static void partialEnding(List<ScoreNoteEvent> row, float span,
            Map<ScoreNoteEvent, Placement> out, List<ScoreRestEvent> rests) {
        if (rests.size()>1) return;
        if (span <= 2 || row.size() < 6 || row.size() > 16) return;
        ScoreNoteEvent anchor = null;
        for (var n : row) {
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam()
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || ScoreNoteTiming.grace(n)
                    || n.tupletDivisor() != 1 || n.augmentationDots() != 0 || n.beamCount() > 2
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0 || out.containsKey(n)) return;
            if (n.beamCount() == 0 && n.unbeamedDurationBeats() == 2) {
                if (anchor != null) return;
                anchor = n;
            }
        }
        if (anchor == null || anchor.positionInMeasure() > .2f) return;
        var moving = new ArrayList<ScoreNoteEvent>();
        ScoreNoteEvent held = null;
        for (var n : row) {
            if (n == anchor) continue;
            if (n.staffIndex() == anchor.staffIndex()) return;
            if (n.beamCount() == 0) {
                if (held != null || n.unbeamedDurationBeats() != 1 || n.stemDirection() == 0
                        || Math.abs(n.positionInMeasure() - anchor.positionInMeasure()) > .04f) return;
                held = n;
            } else if (n.stemDirection() != 0) moving.add(n);
        }
        if (held == null || moving.size() < 4) return;
        moving.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        if (Math.abs(moving.get(0).positionInMeasure() - held.positionInMeasure()) > .025f
                || moving.get(moving.size() - 1).positionInMeasure() < .75f) return;
        double onset = 0;
        float start = moving.get(0).positionInMeasure();
        float previous = -1;
        var plan = new IdentityHashMap<ScoreNoteEvent, Placement>();
        for (var n : moving) {
            if (n.positionInMeasure() - previous < .05f || n.stemDirection() == held.stemDirection()
                    || Math.abs(n.positionInMeasure() - start - onset * (1 - start) / 2) > .09) return;
            double length = ScoreNoteTiming.writtenDurationBeats(n);
            plan.put(n, new Placement(onset, length, span));
            previous = n.positionInMeasure();
            onset += length;
        }
        if (onset != 2) return;
        // A quarter rest may complete the held voice while the other
        // continues. Require its own staff, vertical side and release beat.
        if (!rests.isEmpty()) {
            var rest=rests.get(0);
            if (rest.staffCount()!=2 || rest.staffIndex()!=held.staffIndex() || rest.durationBeats()!=1
                    || (held.pageY()-rest.pageY())*held.stemDirection()<=0) return;
            boolean aligned=false;
            for (var n:moving) if (plan.get(n).onset()==1 && n.stemDirection()==-held.stemDirection()
                    && Math.abs(n.positionInMeasure()-rest.positionInMeasure())<.035f) aligned=true;
            if (!aligned) return;
        }
        // A separate stemless mark must align unambiguously with an attack.
        for (var n : row) {
            if (n == anchor || n.stemDirection() != 0) continue;
            Placement aligned = null;
            for (var m : moving) if (Math.abs(m.positionInMeasure() - n.positionInMeasure()) < .035f) {
                if (aligned != null) return;
                aligned = plan.get(m);
            }
            if (aligned == null) return;
            plan.put(n, new Placement(aligned.onset(), ScoreNoteTiming.writtenDurationBeats(n), span));
        }
        out.putAll(plan);
    }


    /** Independent parts close on a shared quarter, with repeated dyads witnessing both attacks. */
    static boolean quarterLanding(List<ScoreNoteEvent> notes, Map<ScoreNoteEvent, Placement> result) {
        if (notes.size() < 10 || notes.size() > 192) return false;
        int count = notes.get(0).staffCount();
        if (count < 4 || count > 24) return false;
        var parts = new HashMap<Integer, List<ScoreNoteEvent>>();
        for (var n : notes) {
            if (n.staffCount() != count || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.crossStaffBeam() || n.followingRestBeats() > 0 || result.containsKey(n)) return false;
            parts.computeIfAbsent(n.staffIndex(), ignored -> new ArrayList<>()).add(n);
        }
        if (parts.size() < 4) return false;
        var landings = new ArrayList<ScoreNoteEvent>();
        var lead = new ArrayList<ScoreNoteEvent>();
        float left = 1, right = 0, early = 1, late = 0;
        int pairs = 0;
        boolean dyads = false;
        for (var part : parts.values()) {
            part.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure).reversed());
            float last = part.get(0).positionInMeasure();
            if (last < .72f || last > .96f) return false;
            left = Math.min(left, last);
            right = Math.max(right, last);
            int i = 0;
            while (i < part.size() && last-part.get(i).positionInMeasure() <= .025f) {
                if (!unflaggedQuarter(part.get(i))) return false;
                i++;
            }
            if (i == part.size() || last-part.get(i).positionInMeasure() < .12f) return false;
            float prior = part.get(i).positionInMeasure();
            if (last-prior > .32f || !unflaggedQuarter(part.get(i))) continue;
            int j = i;
            while (j < part.size() && prior-part.get(j).positionInMeasure() <= .025f) {
                if (!unflaggedQuarter(part.get(j))) return false;
                lead.add(part.get(j++));
            }
            // Do not change the closing onset of a part whose previous duration is uncertain.
            landings.addAll(part.subList(0, i));
            if (i > 1 && j-i > 1) dyads = true;
            early = Math.min(early, prior);
            late = Math.max(late, prior);
            pairs++;
        }
        if (!dyads || pairs < 2 || right-left > .10f || late-early > .10f || left-late < .10f) return false;
        for (var n : landings) result.put(n, new Placement(3, 1, 4));
        for (var n : lead) result.put(n, new Placement(2, 1, 4));
        return true;
    }

    private static boolean unflaggedQuarter(ScoreNoteEvent n) {
        return n.beamCount() == 0 && n.unbeamedDurationBeats() == 1 && n.augmentationDots() == 0
                && n.tupletDivisor() == 1 && !n.tiedFromPrevious() && n.boundaryTies() == 0
                && !ScoreNoteTiming.grace(n) && n.visualSize() == ScoreNoteEvent.VisualSize.FULL;
    }


    /** Resolve an overfull line only between reciprocal printed attacks.
     * The other line must independently fill the measure. */
    // When several complete bars establish a sixteenth-note accompaniment,
    // successive short beams may move between staves. Retain physical staff
    // ownership, and place simultaneous melody notes against that same grid.
    private static void movingPianoGrid(ScorePageInterpretation score, Map<Integer, List<ScoreNoteEvent>> rows,
            Map<ScoreNoteEvent, Placement> result) {
        if (rows.size() < 4 || score.openingPickup() || !score.tremoloSource().pairs().isEmpty()
                || !score.clockContextSource().syncAnchors().isEmpty()
                || score.meterChanges().size() > 1 || score.meterChanges().stream().anyMatch(m ->
                        m.measureIndex() != 0 || m.numerator() != 4 || m.denominator() != 4)) return;
        int complete = 0, crossed = 0;
        for (var row : rows.values()) {
            var bass = new Lane();
            row.stream().filter(n -> n.staffIndex() == 1 && n.staffCount() == 2 && !ScoreNoteTiming.grace(n))
                    .sorted(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure))
                    .forEach(n -> bass.add(n.positionInMeasure(), ScoreNoteTiming.writtenDurationBeats(n), 0, -1));
            if (bass.valid && bass.attacks.size() == 16 && bass.regular(.25)) complete++;
            if (row.size() >= 15 && row.size() <= 20 && bass.attacks.size() >= 5 && bass.attacks.size() <= 12
                    && row.stream().filter(n -> n.beamCount() == 2).count() >= 12) crossed++;
        }
        if (complete < 3 || crossed < 2) return;
        for (var entry : rows.entrySet()) {
            int m = entry.getKey();
            if (m < 0 || m >= score.measures().size() || score.measures().get(m).cadenceQuarterBeats() != 0
                    || entry.getValue().size() > 50 || entry.getValue().size() < 15) continue;
            var row = new ArrayList<>(entry.getValue());
            row.removeIf(ScoreNoteTiming::grace);
            if (row.stream().anyMatch(n -> n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.tupletDivisor() != 1 || result.containsKey(n) || n.beamCount() > 2
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0)) continue;
            row.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            var bass = new ArrayList<ScoreNoteEvent>();
            for (var n : row) if (n.staffIndex() == 1) bass.add(n);
            if (bass.size() > 16) dividedOctaveBass(row, result);
            if (bass.size() < 5 || bass.size() > 16) continue;
            if (bass.size() == 16 && bass.stream().allMatch(n -> n.beamCount() == 2 && n.augmentationDots() == 0)) {
                fitPianoMelody(row, bass, result);
            } else if (row.size() == 16 && row.stream().allMatch(n -> n.beamCount() > 0 && n.augmentationDots() == 0)
                    && row.stream().filter(n -> n.beamCount() == 2).count() >= 14) {
                // In a continuous run the up-stem of a lower note lies
                // to the right, the down-stem of the preceding note to
                // the left. Their head centres may arrive in reverse order.
                for (int i = 1; i < row.size(); i++) {
                    var prev = row.get(i-1);
                    var next = row.get(i);
                    if (prev.staffIndex() == 1 && next.staffIndex() == 0 && prev.stemDirection() == 1
                            && next.stemDirection() == -1 && next.positionInMeasure()-prev.positionInMeasure() < .022f)
                        java.util.Collections.swap(row, i-1, i);
                }
                boolean regular = true;
                int transitions = 0;
                for (int i = 0; i < 16; i++) {
                    var n = row.get(i);
                    if (Math.abs(n.positionInMeasure()*16 - i) > 1.95) regular = false;
                    if (i > 0 && n.staffIndex() != row.get(i-1).staffIndex()) transitions++;
                }
                if (regular && transitions >= 3)
                    for (int i = 0; i < 16; i++) result.put(row.get(i), new Placement(i*.25, .25, 4));
            } else {
                mixedPianoGrid(row, result);
            }
        }
    }

    // A sustained inner half may be displaced to clear the opening
    // octave. The beamed octave pairs establish the eighths above the
    // sixteenth run. Later, independently aligned quarter chords bound
    // two groups of three bass attacks.
    private static void dividedOctaveBass(List<ScoreNoteEvent> row, Map<ScoreNoteEvent, Placement> result) {
        var bass = new ArrayList<List<ScoreNoteEvent>>();
        var upper = new ArrayList<List<ScoreNoteEvent>>();
        ScoreNoteEvent hold = null;
        for (var n : row) {
            if (n.staffIndex() == 0 && n.beamCount() == 0 && n.unbeamedDurationBeats() == 2) {
                if (hold != null || n.augmentationDots() != 0) return;
                hold = n;
                continue;
            }
            var line = n.staffIndex() == 0 ? upper : bass;
            if (line.isEmpty() || n.positionInMeasure() - line.get(line.size()-1).get(0).positionInMeasure() > .023f)
                line.add(new ArrayList<>());
            line.get(line.size()-1).add(n);
        }
        if (hold == null || bass.size() != 14 || upper.size() != 6) return;
        var plan = new IdentityHashMap<ScoreNoteEvent, Placement>();
        for (int i = 0; i < 8; i++) {
            var group = bass.get(i);
            var b = group.get(0);
            if (group.size() != 1 || b.beamCount() != 2 || b.augmentationDots() != 0) return;
            plan.put(b, new Placement(.25*i, .25, 4));
            if (i % 2 != 0) continue;
            var pair = upper.get(i/2);
            if (pair.size() != 2 || Math.abs(pair.get(0).staffStep()-pair.get(1).staffStep()) != 7
                    || pair.stream().noneMatch(n -> n.beamCount() == 1)) return;
            for (var n : pair) {
                if (Math.abs(n.positionInMeasure() - b.positionInMeasure()) > .019f
                        || n.augmentationDots() != 0 || n.beamCount() == 0) return;
                plan.put(n, new Placement(.25*i, .5, 4));
            }
        }
        if (hold.positionInMeasure() <= upper.get(0).get(0).positionInMeasure()
                || hold.positionInMeasure() >= upper.get(1).get(0).positionInMeasure()
                || (hold.staffStep() - upper.get(0).get(0).staffStep())
                        * (hold.staffStep() - upper.get(0).get(1).staffStep()) >= 0) return;
        plan.put(hold, new Placement(0, 2, 4));
        for (int beat = 2; beat < 4; beat++) {
            int start = 8 + 3*(beat-2);
            float x = bass.get(start).get(0).positionInMeasure();
            var chord = upper.get(beat+2);
            if (chord.size() < 2 || chord.stream().noneMatch(n -> n.beamCount() == 0
                    && n.unbeamedDurationBeats() == 1)) return;
            for (var n : chord) {
                if (Math.abs(x - n.positionInMeasure()) > .025f) return;
                plan.put(n, new Placement(beat, 1, 4));
            }
            float dx = (bass.get(start+2).get(0).positionInMeasure()-x)*.5f;
            if (dx < .035f || dx > .12f || Math.abs(bass.get(start+1).get(0).positionInMeasure()-x-dx) > .25f*dx)
                return;
            for (int i = 0; i < 3; i++) {
                var group = bass.get(start+i);
                if (group.size() > 2 || group.stream().noneMatch(n -> n.beamCount() == 1)
                        || group.size() == 2 && Math.abs(group.get(0).staffStep()-group.get(1).staffStep()) != 7)
                    return;
                for (var n : group) plan.put(n, new Placement(beat + i/3.0, 1/3.0, 4));
            }
        }
        result.putAll(plan);
    }

    private static void fitPianoMelody(List<ScoreNoteEvent> row, List<ScoreNoteEvent> bass,
            Map<ScoreNoteEvent, Placement> result) {
        var plan = new IdentityHashMap<ScoreNoteEvent, Placement>();
        for (int i = 0; i < bass.size(); i++) {
            var n = bass.get(i);
            if (i > 0 && n.positionInMeasure()-bass.get(i-1).positionInMeasure() < .023f
                    || Math.abs(16*n.positionInMeasure()-i) > 1.5f) return;
            plan.put(n, new Placement(i*.25, .25, 4));
        }
        for (var n : row) {
            if (n.staffIndex() == 1) continue;
            int slot = 0;
            float best = 1;
            for (int i = 0; i < 16; i++) {
                float distance = Math.abs(n.positionInMeasure()-bass.get(i).positionInMeasure());
                if (distance < best) {
                    slot = i;
                    best = distance;
                }
            }
            if (best > .026f || n.augmentationDots() != 0) return;
            double length = n.beamCount() == 0 ? 1 : n.beamCount() == 2 ? .25 : .5;
            // A sustained chord owns the same shaft even when one of its
            // heads inherited a beam from the accompaniment below it.
            if (n.stemDirection() > 0 && n.beamCount() == 1 && slot % 4 == 0
                    && row.stream().anyMatch(p -> p.staffIndex() == 0 && p.stemDirection() > 0
                            && p.beamCount() == 0 && p.unbeamedDurationBeats() >= 1
                            && p.staffStep() > n.staffStep()
                            && Math.abs(n.positionInMeasure() - p.positionInMeasure()) < .006f))
                length = 1;
            plan.put(n, new Placement(slot*.25, Math.min(length, (16-slot)*.25), 4));
        }
        result.putAll(plan);
    }

    private static void mixedPianoGrid(List<ScoreNoteEvent> row, Map<ScoreNoteEvent, Placement> result) {
        var groups = new ArrayList<List<ScoreNoteEvent>>();
        for (var n : row) {
            var prev = groups.isEmpty() ? null : groups.get(groups.size()-1).get(0);
            float dx = prev == null ? 1 : n.positionInMeasure() - prev.positionInMeasure();
            boolean opposite = dx <= .04f && n.staffIndex() == 0 && prev.staffIndex() == 0
                    && n.stemDirection() < 0 && n.beamCount() == 2 && prev.stemDirection() > 0
                    && prev.beamCount() == 0 && prev.staffStep() == n.staffStep() + 1;
            if (dx > .018f && !opposite && !(dx < .026f && n.staffIndex() == prev.staffIndex()
                    && Math.abs(n.staffStep() - prev.staffStep()) == 1)) groups.add(new ArrayList<>());
            groups.get(groups.size()-1).add(n);
        }
        int count = groups.size();
        if (count < 15) {
            pairedPianoHalves(groups, result);
            return;
        }
        if (count > 16) return;
        int doubles = 0, bass = 0, held = 0;
        for (var group : groups) {
            if (group.stream().anyMatch(n -> n.beamCount() == 2)) doubles++;
            if (group.stream().anyMatch(n -> n.staffIndex() == 1)) bass++;
            if (group.stream().anyMatch(n -> n.staffIndex() == 1 && n.augmentationDots() == 2)) held++;
        }
        if (count == 15 && (held < 1 || bass < 8 || doubles < 7)
                || count == 16 && (bass < 10 || doubles < 13 || held > 0)) return;
        float first = row.get(0).positionInMeasure(), last = row.get(row.size()-1).positionInMeasure();
        if (last-first < .60f || last < .86f || first > .31f) return;
        // A quarter over a running sixteenth and a later pair of eighths
        // can share their attacks with the lower beamed voice. The latter
        // crosses to the upper staff on both sides of each shared attack.
        boolean opposed = count == 15 && upperPair(groups.get(3)) && upperPair(groups.get(9))
                && groups.get(11).size() == 1 && groups.get(11).get(0).staffIndex() == 0
                && groups.get(11).get(0).staffStep() > groups.get(9).get(0).staffStep()
                && groups.get(14).stream().filter(n -> n.staffIndex() == 0 && n.beamCount() > 0).count() == 2
                && groups.get(14).stream().anyMatch(n -> n.staffIndex() == 1)
                && groups.get(10).get(0).beamCount() == 2 && groups.get(12).get(0).beamCount() == 2;
        var plan = new IdentityHashMap<ScoreNoteEvent, Placement>();
        for (int i = 0; i < count; i++) {
            var group = groups.get(i);
            int slot = i == 0 ? 0 : i+16-count;
            if (Math.abs((group.get(0).positionInMeasure()-first)/(last-first)*15-slot) > 1.48f) return;
            for (var n : group) {
                double length = slot == 0 && count == 15 ? .5 : .25;
                if (count == 15 && n.staffIndex() == 1 && (slot == 0 || slot == 8)
                        && (n.augmentationDots() == 2 || n.augmentationDots() == 1 || n.stemDirection() < 0))
                    length = 1.75;
                if (count == 15 && slot == 4 && group.size() == 2 && n.staffIndex() == 0) length = 1;
                if (n.staffIndex() == 0 && n.beamCount() == 0 && n.unbeamedDurationBeats() == 1
                        && slot % 4 == 0) length = 1;
                if (n.staffIndex() == 0 && n.beamCount() == 1 && slot % 2 == 0
                        && (group.size() > 1 || group.get(0).stemDirection() == 1)) length = .5;
                if (opposed && (slot == 4 || slot == 10))
                    length = n.staffStep() > group.get(n == group.get(0) ? 1 : 0).staffStep()
                            ? (slot == 4 ? 1 : .5) : .25;
                if (opposed && slot == 12) length = .5;
                plan.put(n, new Placement(slot*.25, length, 4));
            }
        }
        result.putAll(plan);
    }

    private static boolean upperPair(List<ScoreNoteEvent> group) {
        return group.size() == 2 && group.get(0).staffIndex() == 0 && group.get(1).staffIndex() == 0
                && group.get(0).staffStep() != group.get(1).staffStep();
    }

    // A recurring change of staff can interrupt a continuous sixteenth
    // grid with an opening eighth or an eighth and a printed rest. Both
    // halves must close on independent bass downbeats before committing.
    private static boolean pianoHalf(List<List<ScoreNoteEvent>> groups, int start, int end, double pulse,
            Map<ScoreNoteEvent, Placement> plan) {
        int count = end - start;
        var first = groups.get(start);
        if (count < 5 || count > 8 || first.stream().noneMatch(n -> n.staffIndex() == 1)) return false;
        long shortColumns = groups.subList(start,end).stream()
                .filter(g -> g.stream().anyMatch(n -> n.beamCount() == 2)).count();
        // An eighth broken into the lower staff can leave only the
        // final three sixteenth columns with intact beam counts. The
        // upper second must bridge the two short bass groups.
        boolean bridged = count == 7 && shortColumns == 3 && upperPair(groups.get(start + 3))
                && Math.abs(groups.get(start + 3).get(0).staffStep()
                        - groups.get(start + 3).get(1).staffStep()) == 1
                && groups.subList(start, start + 3).stream().allMatch(c -> c.size() == 1
                        && c.get(0).staffIndex() == 1 && c.get(0).beamCount() == 1)
                && groups.subList(start + 4, end).stream().allMatch(c -> c.size() == 1
                        && c.get(0).beamCount() == 2);
        boolean endingEighths = count == 6 && pulse == 2 && shortColumns == 4
                && groups.subList(start + 2, start + 4).stream().allMatch(c -> c.size() >= 2
                        && c.stream().anyMatch(n -> n.staffIndex() == 0 && n.beamCount() == 2)
                        && c.stream().anyMatch(n -> n.staffIndex() == 1))
                && groups.subList(end - 2, end).stream().allMatch(c -> c.size() == 1
                        && c.get(0).beamCount() == 1 && c.get(0).augmentationDots() == 0)
                && groups.get(end - 2).get(0).staffIndex() != groups.get(end - 1).get(0).staffIndex();
        if (count == 8 && shortColumns < 6 || count == 7 && shortColumns < 4 && !bridged
                || count == 6 && !endingEighths && (shortColumns < 3 || groups.get(end-1).stream().noneMatch(n -> n.beamCount() == 2)
                    || groups.get(end-2).stream().noneMatch(n -> n.staffIndex() == 0 && n.beamCount() == 1))
                || count == 5 && (first.stream().noneMatch(n -> n.augmentationDots() == 2)
                    || groups.get(end-1).stream().noneMatch(n -> n.beamCount() == 2))) return false;
        for (int i = 0; i < count; i++) {
            int slot = i;
            double duration = .25;
            if (count == 7) {
                if (i == 0) duration = .5;
                else slot++;
            } else if (count == 6) {
                if (i == 4 || endingEighths && i == 5) duration = .5;
                if (i == 5) slot = endingEighths ? 6 : 7;
            } else if (count == 5) {
                slot = i == 0 ? 0 : i == 4 ? 7 : i+1;
                if (i == 0) duration = 1.75;
                if (i == 1 || i == 3) duration = .5;
            }
            var column = groups.get(start+i);
            double time = pulse + slot*.25;
            if (Math.abs(column.get(0).positionInMeasure()*4 - time) > .47) return false;
            for (var n : column) {
                double length = duration;
                if (n.staffIndex() == 0) {
                    if (count == 6 && i == 4 && n.augmentationDots() == 1) length = .75;
                    if (slot % 4 == 0 && n.beamCount() == 0 && n.unbeamedDurationBeats() == 1) length = 1;
                    if (slot % 4 == 0 && column.size() > 1 && n.stemDirection() >= 0 && n.beamCount() == 1
                            && !bridged && !endingEighths && (n.stemDirection() > 0
                                || column.stream().noneMatch(p -> p.staffIndex() == 0 && p.beamCount() == 2
                                        && p.stemDirection() < 0)))
                        length = count == 7 ? 1 : .5;
                    if (count == 6 && !endingEighths && slot == 2 && n.stemDirection() >= 0
                            && groups.get(start+3).stream().anyMatch(p -> p.staffIndex() == 0
                                    && p.stemDirection() < 0 && p.beamCount() == 2)
                            && groups.get(start+4).stream().anyMatch(p -> p.staffIndex() == 0
                                    && p.stemDirection() > 0 && p.beamCount() == 1))
                        length = .5;
                    if (slot == 2 && n.stemDirection() == 1 && column.size() > 1 && !endingEighths)
                        length = .5;
                }
                plan.put(n, new Placement(time, length, 4));
            }
        }
        return true;
    }

    private static void pairedPianoHalves(List<List<ScoreNoteEvent>> groups, Map<ScoreNoteEvent, Placement> result) {
        int count = groups.size();
        if (count < 12 || count > 15) return;
        int split = -1;
        for (int i = 5; i <= Math.min(8, count-5); i++) {
            var bass = groups.get(i).stream().filter(n -> n.staffIndex() == 1).findFirst().orElse(null);
            if (bass == null || bass.positionInMeasure() < .485f || bass.positionInMeasure() > .61f
                    || bass.staffStep() > 2) continue;
            if (split != -1) break;
            split = i;
        }
        var plan = new IdentityHashMap<ScoreNoteEvent, Placement>();
        if (split >= 0 && pianoHalf(groups,0,split,0,plan) && pianoHalf(groups,split,count,2,plan)) result.putAll(plan);
    }


    private static void anchoredDivisions(ScorePageInterpretation score,
            Map<Integer, List<ScoreNoteEvent>> rows, Map<Integer, List<ScoreRestEvent>> rests,
            Map<ScoreNoteEvent, Placement> result) {
        if (score.meterChanges().size() != 1
                || !score.clockContextSource().voiceGroups().isEmpty()
                || !score.clockContextSource().syncAnchors().isEmpty()) return;
        var meter = score.meterChanges().get(0);
        int span = meter.numerator();
        if (meter.measureIndex() != 0 || meter.denominator() != 4 || span < 2 || span > 6) return;
        if (score.clockContextSource().printedValues().stream().anyMatch(v -> v.selectedMembers() != 0
                || v.status() == ScoreClockContextSource.Status.SOURCE_PREMISE)) return;
        // Tremolo ownership protects its own measures. A tremolo elsewhere
        // on the page must not change the clock of an unrelated passage.
        var paired = new java.util.HashSet<Integer>();
        if (!score.tremoloSource().pairs().isEmpty()) {
            var ownership = score.tremoloSource().resolve();
            if (!ownership.unresolved().isEmpty()) return;
            for (var pair : ownership.resolved()) {
                for (int i : pair.first()) paired.add(score.notes().get(i).measureIndex());
                for (int i : pair.second()) paired.add(score.notes().get(i).measureIndex());
            }
        }
        for (var entry : rows.entrySet()) {
            int m = entry.getKey();
            var notes = entry.getValue();
            if (m < 0 || m >= score.measures().size() || m == 0 && score.openingPickup()
                    || score.measures().get(m).cadenceQuarterBeats() != 0 || rests.containsKey(m) || paired.contains(m)
                    || notes.size() < 6 || notes.size() > 80 || notes.get(0).staffCount() != 2
                    || notes.stream().noneMatch(n -> n.beamCount() >= 2)) continue;
            var top = new Lane();
            var bottom = new Lane();
            for (int i = 0; i < notes.size(); i++) {
                var n = notes.get(i);
                if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                        || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.articulations() != 0
                        || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.crossStaffBeam()
                        || n.tupletDivisor() != 1 || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || n.beamCount() > 3 || n.augmentationDots() > 1 || result.containsKey(n)) {
                    top.valid = false;
                    break;
                }
                var lane = n.staffIndex() == 0 ? top : bottom;
                if (!lane.attacks.isEmpty()) {
                    var last = lane.attacks.get(lane.attacks.size() - 1);
                    float dx = n.positionInMeasure() - last.x;
                    if (dx < ScoreNoteTiming.SAME_ONSET_POSITION && (Math.abs(dx) > .005f
                            || n.stemDirection() * notes.get(last.owners.get(0)).stemDirection() < 0)) {
                        lane.valid = false;
                        break;
                    }
                }
                lane.add(n.positionInMeasure(), ScoreNoteTiming.writtenDurationBeats(n), i, -1);
            }
            if (!top.valid || !bottom.valid) continue;
            if (top.fills(span) && bottom.span > span) anchorIntervals(notes, top, bottom, span, result);
            if (bottom.fills(span) && top.span > span) anchorIntervals(notes, bottom, top, span, result);
        }
    }

    private static void anchorIntervals(List<ScoreNoteEvent> notes, Lane clock, Lane target, int span,
            Map<ScoreNoteEvent, Placement> result) {
        var slots = target.attacks;
        int count = slots.size();
        if (count < 4 || Math.abs(slots.get(0).x - clock.attacks.get(0).x) > .005f) return;
        var anchors = new ArrayList<Integer>();
        var beats = new ArrayList<Double>();
        int at = 0;
        double time = 0;
        for (var pulse : clock.attacks) {
            while (at < count && slots.get(at).x < pulse.x - .005f) at++;
            if (at < count && Math.abs(slots.get(at).x - pulse.x) < .005f) {
                anchors.add(at++);
                beats.add(time);
            }
            time += pulse.length;
        }
        if (anchors.size() < 2 || anchors.get(0) != 0) return;
        anchors.add(count);
        beats.add(time);
        var plan = new IdentityHashMap<ScoreNoteEvent, Placement>();
        for (int k = 0; k + 1 < anchors.size(); k++) {
            int a = anchors.get(k), b = anchors.get(k + 1);
            double start = beats.get(k), budget = beats.get(k + 1) - start;
            double written = 0;
            for (int j = a; j < b; j++) written += slots.get(j).length;
            int shorten = -1;
            if (written != budget) {
                double excess = written - budget;
                if (excess <= 0) return;
                for (int j = a; j < b; j++) {
                    var attack = slots.get(j);
                    double value = attack.length - excess;
                    // Only one missing flag, two missing flags or an apparent
                    // augmentation dot may account for the entire excess.
                    if (value < .125 || value * 2 != attack.length && value * 4 != attack.length
                            && !(value * 1.5 == attack.length
                                && notes.get(attack.owners.get(0)).augmentationDots() == 1)) continue;
                    if (shorten >= 0) return;
                    shorten = j;
                }
                if (shorten < 0) return;
            }
            for (int j = a; j < b; j++) {
                var slot = slots.get(j);
                double length = j == shorten ? slot.length - (written - budget) : slot.length;
                for (int i : slot.owners) plan.put(notes.get(i), new Placement(start, length, span));
                start += length;
            }
        }
        result.putAll(plan);
    }

    // Use the written tuplet ratio when both staves independently close the same
    // pulse grid. Sustained notes in a separate voice do not divide this grid.
    // In 6/8 a dotted upper voice can span a group of six downstem
    // sixteenths. Require the other hand to independently fill both beats.
    private static boolean dividedCompound(List<ScoreNoteEvent> row, Map<ScoreNoteEvent, Placement> result) {
        if (row.size() < 26 || row.size() > 56) return false;
        var upper = new ArrayList<ScoreNoteEvent>();
        var bass = new ArrayList<ScoreNoteEvent>();
        for (var n : row) {
            if (n.staffCount() != 2 || n.crossStaffBeam() || n.tupletDivisor() != 1
                    || ScoreNoteTiming.grace(n) || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0)
                return false;
            (n.staffIndex() == 0 ? upper : bass).add(n);
        }
        var plan = new IdentityHashMap<ScoreNoteEvent, Placement>();
        bass.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        int tick = 0;
        float x = -1;
        int span = 0;
        for (var n : bass) {
            if (n.stemDirection() != -1 || n.augmentationDots() != 0) return false;
            int length = n.beamCount() == 2 ? 1 : n.beamCount() == 1 ? 2 : 0;
            if (length == 0) return false;
            if (n.positionInMeasure() - x > .025f) {
                tick += span;
                span = length;
                x = n.positionInMeasure();
            }
            if (span != length || length == 2 && tick % 6 != 4) return false;
            plan.put(n, new Placement(.25 * tick, .25 * length, 3));
        }
        if (tick + span != 12) return false;
        upper.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        int slot = -1, melody = 0, sixteenths = 0;
        x = -1;
        for (var n : upper) {
            if (n.positionInMeasure() - x > .042f) {
                x = n.positionInMeasure();
                if (++slot >= 12) return false;
            }
            int length;
            if (n.stemDirection() == 1) {
                if (n.beamCount() == 1 && n.augmentationDots() == 0) length = 2;
                else if (n.beamCount() == 0 && n.augmentationDots() == 1 && n.unbeamedDurationBeats() == 1)
                    length = 6;
                else return false;
                if (slot != melody || slot % length != 0) return false;
                melody += length;
            } else {
                if (n.stemDirection() != -1 || n.beamCount() != 2 || n.augmentationDots() != 0) return false;
                length = 1;
                sixteenths |= 1 << slot;
            }
            plan.put(n, new Placement(slot * .25, length * .25, 3));
        }
        if (slot != 11 || melody != 12 || Integer.bitCount(sixteenths) < 11) return false;
        result.putAll(plan);
        return true;
    }

    private static boolean parallelTuplets(List<ScoreNoteEvent> row, ScoreMeterChange meter,
            Map<ScoreNoteEvent, Placement> result) {
        float span = meter == null ? 4 : meter.quarterBeats();
        if (span < 2 || span > 6 || span != (int) span || row.size() < 6 * span
                || meter != null && meter.denominator() != 2 && meter.denominator() != 4) return false;
        int count = (int) span * 3;
        var pulses = new ArrayList<ScoreNoteEvent>();
        for (var n : row) {
            if (n.staffCount() != 2 || n.crossStaffBeam()) return false;
            if (n.tupletDivisor() == 1) continue;
            if (ScoreNoteTiming.grace(n) || n.tupletDivisor() != 3 || n.tupletNormalNotes() != 2 || n.beamCount() != 1
                    || n.augmentationDots() != 0 || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || result.containsKey(n)) return false;
            pulses.add(n);
        }
        if (pulses.size() < count * 2) return false;
        pulses.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        boolean paired = pulses.size() == count * 2 && pulses.size() == row.size();
        int column = 0, mask = 0, size = 0;
        float first = -1;
        var plan = new IdentityHashMap<ScoreNoteEvent, Placement>();
        for (var n : pulses) {
            if (n.positionInMeasure() - first > .08f / span) {
                if (column != 0 && (paired ? size != 2 : mask != 3)) return false;
                if (++column > count) return false;
                first = n.positionInMeasure();
                size = 0;
                mask = 0;
            }
            size++;
            mask |= 1 << n.staffIndex();
            plan.put(n, new Placement((column - 1) / 3.0, 1.0 / 3, span));
        }
        if (paired ? size != 2 : mask != 3) return false;
        if (column == count - 3 && !paired) {
            int[] members = new int[2];
            float last = -1;
            for (var n : row) {
                if (n.positionInMeasure() <= first + .08f / span) continue;
                if (last < 0) last = n.positionInMeasure();
                if (Math.abs(n.positionInMeasure() - last) > .08f / span || n.beamCount() != 0
                        || n.unbeamedDurationBeats() != 1 || n.tupletDivisor() != 1
                        || result.containsKey(n)) return false;
                members[n.staffIndex()]++;
                plan.put(n, new Placement(span - 1, 1, span));
            }
            if (members[0] < 3 || members[1] < 3) return false;
        } else if (column != count) return false;
        if (!paired) {
            for (var n : row) {
                if (n.stemDirection() != -1 || n.tupletDivisor() != 1 || n.beamCount() != 0
                        || n.unbeamedDurationBeats() != 1 && n.unbeamedDurationBeats() != 2
                        || result.containsKey(n)) continue;
                boolean mirrored = false;
                for (var other : row) {
                    if (other.staffIndex() != n.staffIndex() && other.stemDirection() == -1
                            && other.tupletDivisor() == 1 && other.beamCount() == 0
                            && other.unbeamedDurationBeats() == n.unbeamedDurationBeats()
                            && Math.abs(other.positionInMeasure() - n.positionInMeasure()) < .08f / span) {
                        mirrored = true;
                        break;
                    }
                }
                if (!mirrored) continue;
                for (var onset : pulses) {
                    var slot = plan.get(onset);
                    float lead = (onset.positionInMeasure() - n.positionInMeasure()) * span;
                    if (slot.onset() % 1 == 0 && lead > 0 && lead < .27f
                            && slot.onset() + n.unbeamedDurationBeats() <= span) {
                        plan.put(n, new Placement(slot.onset(), n.unbeamedDurationBeats(), span));
                        break;
                    }
                }
            }
        }
        result.putAll(plan);
        return true;
    }

    // A full-bar chord and a moving voice can share the same staff. An
    // eighth rest before the chord belongs to the moving voice only when
    // another staff independently fixes every pulse and the held entrance.
    private static void sustainedInterval(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests,
            Map<ScoreNoteEvent, Placement> result) {
        if (rests.size() > 1 || row.size() < 12) return;
        var notes = new ArrayList<>(row);
        notes.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        Lane bass = new Lane(), moving = new Lane(), held = new Lane();
        ScoreNoteEvent doubled = null;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != 3 || n.crossStaffBeam() || n.tupletDivisor() != 1
                    || n.augmentationDots() != 0 || n.followingRestBeats() != 0 || n.tiedFromPrevious()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || ScoreNoteTiming.grace(n) || result.containsKey(n)) return;
            float x = n.positionInMeasure();
            if (n.leadingRestBeats() != 0 && (n.staffIndex() != 1 || n.beamCount() != 0
                    || rests.isEmpty() || n.leadingRestBeats() != .5f)) return;
            if (n.staffIndex() == 2 && n.beamCount() == 1) bass.add(x, .5, i, -1);
            else if (n.staffIndex() == 1 && n.stemDirection() == -1 && n.beamCount() > 0)
                moving.add(x, ScoreNoteTiming.writtenDurationBeats(n), i, -1);
            else if (n.beamCount() == 0 && n.unbeamedDurationBeats() == 2) {
                if (n.staffIndex() == 1 && n.stemDirection() == 1) held.add(x, 2, i, -1);
                else if (n.staffIndex() == 0 && doubled == null) doubled = n;
                else return;
            } else return;
        }
        if (doubled == null || !bass.fills(2) || !held.valid || held.attacks.size() != 1
                || !moving.valid || moving.attacks.size() < 3 || moving.attacks.size() > 6
                || rests.isEmpty() && moving.span != 1.5) return;
        var start = held.attacks.get(0);
        if (start.owners.size() < 2 || Math.abs(start.x - doubled.positionInMeasure()) > .025f
                || Math.abs(start.x - bass.attacks.get(0).x) > .025f) return;
        if (!rests.isEmpty()) {
            var r = rests.get(0);
            if (r.staffCount() != 3 || r.staffIndex() != 1 || r.kind() != ScoreRestEvent.Kind.LITERAL
                    || r.durationBeats() != .5 || !(start.x - r.positionInMeasure() >= -.02f
                    && start.x - r.positionInMeasure() < .11f)) return;
        }
        var plan = new IdentityHashMap<ScoreNoteEvent, Placement>();
        int next = 0;
        boolean divided = false;
        for (int pulse = 1; pulse < 4; pulse++) {
            float x = bass.attacks.get(pulse).x;
            if (x - bass.attacks.get(pulse - 1).x < .09f || next == moving.attacks.size()) return;
            var a = moving.attacks.get(next++);
            if (Math.abs(x - a.x) > .025f || a.owners.size() < 2) return;
            float end = pulse == 3 ? 1 : bass.attacks.get(pulse + 1).x;
            boolean split = next < moving.attacks.size() && moving.attacks.get(next).x < end - .025f;
            if (split) {
                divided = true;
                var b = moving.attacks.get(next++);
                float phase = (b.x - x) / (end - x);
                if (pulse == 3 || phase < .35f || phase > .65f || b.owners.size() < 2
                        || !(a.length == .25 && (b.length == .25 || b.length == .125)
                        || b.length == .25 && a.length == .125)) return;
                for (int i : b.owners) plan.put(notes.get(i), new Placement(pulse * .5 + .25, .25, 2));
            } else if (a.length != .5 && !(divided && pulse == 3 && a.length == .25 && !rests.isEmpty())) return;
            for (int i : a.owners) plan.put(notes.get(i), new Placement(pulse * .5, split ? .25 : .5, 2));
        }
        if (next != moving.attacks.size()) return;
        for (int i : start.owners) plan.put(notes.get(i), new Placement(0, 2, 2));
        result.putAll(plan);
    }


    // An independently doubled sustain can cover a shorter run on the same
    // staff. Require a printed rest to establish where that run begins.
    private static void nestedAttacks(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests,
            float span, Map<ScoreNoteEvent, Placement> result) {
        if (row.size() < 5 || rests.isEmpty() || !Float.isFinite(span)) return;
        for (var start : row) {
            if (start.staffCount() < 2 || start.augmentationDots() != 1 || start.beamCount() != 0
                    || start.positionInMeasure() > .2f || start.stemDirection() == 0) continue;
            double held = ScoreNoteTiming.writtenDurationBeats(start);
            if (!Double.isFinite(held) || held >= span) continue;
            int staff = start.staffIndex();
            var notes = new ArrayList<ScoreNoteEvent>();
            for (var n : row) if (n.staffIndex() == staff) notes.add(n);
            if (notes.size() < 4) continue;
            notes.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            var end = notes.get(notes.size() - 1);
            if (notes.get(0) != start || end.stemDirection() != start.stemDirection()
                    || held + ScoreNoteTiming.writtenDurationBeats(end) != span) continue;
            if (notes.stream().anyMatch(n -> result.containsKey(n) || n.staffCount() != start.staffCount()
                    || n.crossStaffBeam() || n.tupletDivisor() != 1 || n.leadingRestBeats() != 0
                    || n.followingRestBeats() != 0 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || ScoreNoteTiming.grace(n))) continue;
            var run = new Lane();
            for (int i = 1; i < notes.size() - 1; i++) {
                var n = notes.get(i);
                if (n.beamCount() < 1) {
                    run.valid = false;
                    break;
                }
                run.add(n.positionInMeasure(), ScoreNoteTiming.writtenDurationBeats(n), i, -1);
            }
            double offset = held - run.span;
            if (!run.valid || !Double.isFinite(offset) || offset <= 0 || run.attacks.size() < 2
                    || run.attacks.get(0).x - start.positionInMeasure() < .05f
                    || end.positionInMeasure() - run.attacks.get(run.attacks.size() - 1).x < .05f
                    || run.attacks.stream().anyMatch(a -> a.owners.stream().noneMatch(
                            i -> notes.get(i).stemDirection() == -start.stemDirection()))) continue;
            if (!confirmedOverlap(row, rests, start, end, offset, run.attacks.get(0).x, held, span)) continue;
            result.put(start, new Placement(0, held, span));
            for (var a : run.attacks) {
                for (int i : a.owners) result.put(notes.get(i), new Placement(offset, a.length, span));
                offset += a.length;
            }
            result.put(end, new Placement(held, span - held, span));
        }
    }

    private static boolean confirmedOverlap(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests,
            ScoreNoteEvent start, ScoreNoteEvent end, double offset, float entry, double held, float span) {
        boolean anchored = false;
        for (var r : rests) {
            if (r.staffCount() != start.staffCount()) return false;
            if (r.staffIndex() != start.staffIndex()) continue;
            if (anchored || r.kind() != ScoreRestEvent.Kind.LITERAL || r.durationBeats() != offset
                    || Math.abs(r.positionInMeasure() - start.positionInMeasure()) > .025f) return false;
            anchored = true;
        }
        boolean doubled = false;
        for (int staff = 0; staff < start.staffCount(); staff++) {
            if (staff == start.staffIndex()) continue;
            int count = 0;
            boolean sameStart = false, sameEnd = false, rest = false;
            boolean beforeEntry = false, pulse = true;
            double following = 0;
            for (var n : row) {
                if (n.staffIndex() != staff) continue;
                if (n.staffCount() != start.staffCount() || n.crossStaffBeam() || n.tupletDivisor() != 1
                        || ScoreNoteTiming.grace(n) || n.leadingRestBeats() != 0) return false;
                count++;
                double length = ScoreNoteTiming.writtenDurationBeats(n);
                if (Math.abs(n.positionInMeasure() - start.positionInMeasure()) <= .025f) {
                    sameStart |= length == held;
                } else if (Math.abs(n.positionInMeasure() - end.positionInMeasure()) <= .025f) {
                    sameEnd |= length == span - held;
                }
                if (n.positionInMeasure() <= entry + .025f) {
                    if (beforeEntry && following != n.followingRestBeats()) pulse = false;
                    following = n.followingRestBeats();
                    beforeEntry = true;
                    pulse &= Math.abs(n.positionInMeasure() - start.positionInMeasure()) <= .03f
                            && length == offset && n.followingRestBeats() > 0;
                }
            }
            int silence = 0;
            for (var r : rests) {
                if (r.staffIndex() != staff) continue;
                if (r.kind() != ScoreRestEvent.Kind.LITERAL) return false;
                silence++;
                if (Math.abs(r.positionInMeasure() - entry) <= .025f && beforeEntry && pulse
                        && following == r.durationBeats()) anchored = true;
                rest |= r.durationBeats() == span - held
                        && Math.abs(r.positionInMeasure() - end.positionInMeasure()) <= .03f;
            }
            doubled |= sameStart && (count == 2 && sameEnd && silence == 0
                    || count == 1 && rest && silence == 1);
        }
        return anchored && doubled;
    }

    // A crop may preserve only the opening beat pair. Require the
    // preceding complete four-voice clock and a mirrored, dotted entrance.
    private static boolean croppedOuterEntrance(ScorePageInterpretation score, int m,
            Map<Integer, List<ScoreNoteEvent>> rows, Map<ScoreNoteEvent, Placement> result) {
        if (m < 1 || m+1 != score.measures().size() || rows.get(m).size() != 12 && rows.get(m).size() != 14
                || !rows.containsKey(m-1)) return false;
        var current = score.measures().get(m);
        var prior = score.measures().get(m-1);
        if (current.right() < .975f || current.left() < prior.right()
                || current.right()-current.left() > .65f*(prior.right()-prior.left())
                || current.top() > prior.bottom() || current.bottom() < prior.top()
                || !pairedOuterVoices(rows.get(m-1), new IdentityHashMap<>())) return false;
        var plan = new IdentityHashMap<ScoreNoteEvent, Placement>();
        float[] anchors = new float[6];
        for (int hand = 0; hand < 2; hand++) {
            var outer = new ArrayList<ScoreNoteEvent>();
            var inner = new ArrayList<ScoreNoteEvent>();
            for (var n : rows.get(m)) {
                if (n.staffCount() != 2 || n.tupletDivisor() != 1 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                        || n.crossStaffBeam() || n.stemDirection() == 0 || ScoreNoteTiming.grace(n)
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0 || result.containsKey(n))
                    return false;
                if (rows.get(m).size() == 14 && n.positionInMeasure() == 1 && n.stemDirection() == -1
                        && n.beamCount() == 2 && n.augmentationDots() == 0) {
                    if (n.staffIndex() == hand) plan.put(n, new Placement(1.5, .25, 4));
                    continue;
                }
                if (n.staffIndex() == hand)
                    (n.stemDirection() == (hand == 0 ? 1 : -1) ? outer : inner).add(n);
            }
            var order = Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure);
            outer.sort(order);
            inner.sort(order);
            if (inner.size() != 3 || outer.size() != 3
                    || outer.get(0).beamCount() != 2 || outer.get(0).augmentationDots() != 0
                    || outer.get(1).beamCount() < 1 || outer.get(1).augmentationDots() != 1
                    || outer.get(2).augmentationDots() != 0 || outer.get(2).beamCount() > 1
                    || hand == 0 && (outer.get(2).beamCount() != 0 || outer.get(2).unbeamedDurationBeats() != 1)
                    || inner.stream().anyMatch(n -> n.augmentationDots() != 0 || n.beamCount() != 1)) return false;
            float start = outer.get(0).positionInMeasure(), end = outer.get(2).positionInMeasure();
            float width = end-start;
            if (start > .2f || width < .5f || Math.abs(start-inner.get(0).positionInMeasure()) > .04f
                    || Math.abs(end-inner.get(2).positionInMeasure()) > .15f
                    || Math.abs(outer.get(1).positionInMeasure()-start-width*.25f) > .1f
                    || Math.abs(inner.get(1).positionInMeasure()-start-width*.5f) > .11f) return false;
            for (int i = 0; i < 3; i++) {
                if (hand == 1 && (Math.abs(outer.get(i).positionInMeasure()-anchors[i]) > .05f
                        || Math.abs(inner.get(i).positionInMeasure()-anchors[i+3]) > .12f)) return false;
                anchors[i] = outer.get(i).positionInMeasure();
                anchors[i+3] = inner.get(i).positionInMeasure();
                plan.put(inner.get(i), new Placement(i*.5, .5, 4));
            }
            plan.put(outer.get(0), new Placement(0, .25, 4));
            plan.put(outer.get(1), new Placement(.25, .75, 4));
            plan.put(outer.get(2), new Placement(1, 1, 4));
        }
        if (plan.size() != rows.get(m).size()) return false;
        result.putAll(plan);
        return true;
    }

    // A cropped page can leave an intact stem and enough of its head inside
    // the right margin, outside the inset used to own notes at a barline.
    static ScorePageInterpretation clippedPair(ScorePageInterpretation score, byte[] labels, byte[] ink,
            int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        int last = score.measures().size() - 1;
        if (last < 1 || score.measures().get(last).right() < .975f || labels == null || ink == null
                || labels.length != (long) w * h || labels.length != ink.length
                || croppedAttacks(score).size() != 12) return score;
        var m = score.measures().get(last);
        var extra = new ScoreNoteEvent[2];
        for (var staff : staffs) {
            float mid = (staff.top() + staff.bottom()) / (2 * h);
            if (staff.count() != 2 || mid < m.top() || mid > m.bottom()) continue;
            float g = staff.gap();
            if (g < 10 || w < 6 * g || h < 10 * g || (1 - m.right()) * w > g) return score;
            int left = w - Math.round(g);
            int lo = Math.max(0, Math.round(staff.top() - 3 * g));
            int hi = Math.min(h, Math.round(staff.bottom() + g));
            long sx = 0, sy = 0;
            int area = 0, top = hi, bottom = lo;
            for (int y = lo; y < hi; y++) {
                int hits = 0, sum = 0;
                for (int x = left; x < w; x++) {
                    if (labels[y * w + x] != OmrMeasurePostProcessor.NOTEHEAD) continue;
                    hits++;
                    sum += x;
                }
                if (hits < .23f * g) continue;
                sx += sum;
                sy += (long) y * hits;
                area += hits;
                top = Math.min(top, y);
                bottom = y;
            }
            if (area < .32f * g * g || area > 1.1f * g * g || bottom - top > 1.3f * g) return score;
            int x = Math.round((float) sx / area), y = Math.round((float) sy / area);
            if (x < w * m.right() || y < 2 * g || y + 5.5f * g >= h) return score;
            int stem = 0;
            for (int col = left; col < x; col++) {
                int votes = 0;
                for (int j = y + Math.round(.7f * g); j < y + 3.6f * g; j++) {
                    int p = j * w + col;
                    if (labels[p] == OmrMeasurePostProcessor.STEM_OR_REST && (ink[p] & 255) < 150) votes++;
                }
                stem = Math.max(stem, votes);
            }
            if (stem < 2.1f * g || !twoEdgeBeams(ink, w, y, g) || !edgeFlat(ink, w, x, y, g)) return score;
            int step = Math.round(2 * (staff.bottom() - y) / g);
            if (step > 8) {
                // Count the ledger lines rather than extrapolating through a
                // stack compressed to fit the interstaff gap.
                int lines = 0;
                boolean on = false;
                for (int j = y - Math.round(.4f * g); j < staff.top() - .30f * g; j++) {
                    int dark = 0;
                    for (int col = w - Math.round(1.19f * g); col < w; col++)
                        if ((ink[j * w + col] & 255) < 155) dark++;
                    boolean filled = dark > .94f * g;
                    if (filled && !on) {
                        if (lines == 0 && Math.abs(j - y) > .35f * g) return score;
                        lines++;
                    }
                    on = filled;
                }
                if (lines < 2 || lines > 4) return score;
                step = 8 + lines * 2;
            }
            int hand = staff.index();
            if (hand < 0 || hand >= extra.length || extra[hand] != null) return score;
            extra[hand] = new ScoreNoteEvent(last, 1, step, hand, 2, y / (float) h,
                    false, 0, 2, ScoreNoteEvent.ACCIDENTAL_FLAT, 0, 1, 0, 0, -1).withStemDirection(-1);
        }
        if (extra[0] == null || extra[1] == null) return score;
        var notes = new ArrayList<>(score.notes());
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) owners.add(i);
        for (var n : extra) {
            notes.add(n);
            owners.add(-1);
        }
        return score.withNotes(notes, owners).withClockContextSource(score.clockContextSource().withNoteCount(notes.size()));
    }

    private static boolean edgeFlat(byte[] ink, int w, int x, int y, float g) {
        for (int i = x - Math.round(1.6f * g); i < x - g; i++) {
            int stem = 0, bowl = 0;
            for (int j = y - Math.round(1.4f * g); j < y + .38f * g; j++)
                if ((ink[j * w + i] & 255) < 145) stem++;
            if (stem < 1.30f * g) continue;
            for (int j = y - Math.round(.7f * g); j < y + .20f * g; j++)
                if ((ink[j * w + i + Math.round(.35f * g)] & 255) < 145) bowl++;
            if (bowl > .24f * g) return true;
        }
        return false;
    }


    private static boolean twoEdgeBeams(byte[] ink, int w, int y, float g) {
        int votes = 0;
        for (int x = w - Math.round(1.2f * g); x < w; x++) {
            int run = 0, previous = -1;
            for (int j = y + Math.round(2.5f * g); j < y + 5.35f * g; j++) {
                if ((ink[j * w + x] & 255) < 150) {
                    run++;
                    continue;
                }
                if (run >= .29f * g && run < .72f * g) {
                    if (previous >= 0 && j - previous < g && j - previous > .39f * g) {
                        votes++;
                        break;
                    }
                    previous = j;
                }
                run = 0;
            }
        }
        return votes >= .14f * g;
    }

    static Map<ScoreNoteEvent, Placement> croppedAttacks(ScorePageInterpretation score) {
        int m = score.measures().size() - 1;
        if (m < 1 || score.measures().get(m).right() < .975f
                || score.measures().get(m).cadenceQuarterBeats() != 0
                || score.rests().stream().anyMatch(r -> r.measureIndex() == m)) return Map.of();
        var rows = new HashMap<Integer, List<ScoreNoteEvent>>();
        for (var n : score.notes())
            if (n.measureIndex() >= m - 1)
                rows.computeIfAbsent(n.measureIndex(), k -> new ArrayList<>()).add(n);
        var result = new IdentityHashMap<ScoreNoteEvent, Placement>();
        if (rows.containsKey(m)) croppedOuterEntrance(score, m, rows, result);
        return result;
    }

    /** The outer voices can supply an exact clock even when the inner stems cross.
     * Match the written values first, then require a complete, aligned pair of
     * inner voices with two well-separated spacing classes. */
    private static boolean pairedOuterVoices(List<ScoreNoteEvent> row, Map<ScoreNoteEvent, Placement> out) {
        if (row.size() < 20 || row.size() > 48 || row.size() % 2 != 0) return false;
        var melody = new ArrayList<ScoreNoteEvent>();
        var inner = new ArrayList<ScoreNoteEvent>();
        var bass = new ArrayList<ScoreNoteEvent>();
        int lowestMelody = Integer.MAX_VALUE, highestInner = Integer.MIN_VALUE, dotted = 0;
        for (var note : row) {
            if (note.staffCount() != 2 || note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || note.tupletDivisor() != 1 || note.crossStaffBeam() || ScoreNoteTiming.grace(note)
                    || note.leadingRestBeats() != 0 || note.followingRestBeats() != 0) return false;
            if (note.staffIndex() == 1) bass.add(note);
            else if (note.stemDirection() > 0) {
                melody.add(note);
                if (note.augmentationDots() > 0) dotted++;
                lowestMelody = Math.min(lowestMelody, note.staffStep());
            } else {
                inner.add(note);
                highestInner = Math.max(highestInner, note.staffStep());
            }
        }
        if (dotted < 2 || lowestMelody - highestInner < 2 || melody.size() < 4
                || bass.size() != row.size() / 2 || inner.size() <= 8 || inner.size() >= 16) return false;
        var order = Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure);
        melody.sort(order);
        inner.sort(order);
        bass.sort(order);
        var plan = new IdentityHashMap<ScoreNoteEvent, Placement>();
        double beat = 0;
        for (var note : melody) {
            double duration = ScoreNoteTiming.writtenDurationBeats(note);
            if (duration < .25 || duration * 4 != Math.rint(duration * 4)) return false;
            int matched = -1;
            for (int i = 0; i < bass.size(); i++) {
                var peer = bass.get(i);
                if (Math.abs(note.positionInMeasure() - peer.positionInMeasure()) > .04f
                        || ScoreNoteTiming.writtenDurationBeats(peer) != duration) continue;
                if (matched >= 0) return false;
                matched = i;
            }
            if (matched < 0) return false;
            var placement = new Placement(beat, duration, 4);
            plan.put(note, placement);
            plan.put(bass.remove(matched), placement);
            beat += duration;
        }
        if (beat != 4) return false;
        int count = inner.size();
        float[] positions = new float[count + 1];
        positions[count] = 1;
        for (int i = 0; i < count; i++) {
            var upper = inner.get(i);
            var lower = bass.get(i);
            if (Math.abs(upper.positionInMeasure() - lower.positionInMeasure()) > .035f
                    || upper.augmentationDots() != 0 || lower.augmentationDots() != 0
                    || upper.beamCount() == 0 && lower.beamCount() == 0) return false;
            positions[i] = (upper.positionInMeasure() + lower.positionInMeasure()) * .5f;
        }
        if (positions[0] > .07f) return false;
        float[] widths = new float[count];
        for (int i = 0; i < count; i++) widths[i] = positions[i + 1] - positions[i];
        java.util.Arrays.sort(widths);
        int shorts = count * 2 - 16;
        float cutoff = widths[shorts - 1];
        if (widths[0] < .025f || widths[shorts] < cutoff * 1.23f
                || widths[count - 1] > widths[shorts] * 1.65f) return false;
        beat = 0;
        int confirmed = 0;
        for (int i = 0; i < count; i++) {
            double duration = positions[i + 1] - positions[i] <= cutoff ? .25 : .5;
            for (var anchor : melody) {
                double at = plan.get(anchor).onset();
                float dx = anchor.positionInMeasure() - positions[i];
                if (beat == at && Math.abs(dx) > .04f || beat < at && dx <= 0 || beat > at && dx >= 0)
                    return false;
            }
            int beams = duration == .25 ? 2 : 1;
            if (inner.get(i).beamCount() == beams || bass.get(i).beamCount() == beams) confirmed++;
            var placement = new Placement(beat, duration, 4);
            plan.put(inner.get(i), placement);
            plan.put(bass.get(i), placement);
            beat += duration;
        }
        if (confirmed < count * .7 || beat != 4) return false;
        out.putAll(plan);
        return true;
    }


    /** Two outer voices agree on all attacks and fill the bar. A short inner
     * pickup under the penultimate sustain leads into the split last chord. */
    static boolean innerPickup(List<ScoreNoteEvent> row, int span, Map<ScoreNoteEvent, Placement> out) {
        if (row.size()<8 || row.size()>22) return false;
        var ordered=new ArrayList<>(row);
        ordered.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        var plan=new IdentityHashMap<ScoreNoteEvent,Placement>();
        var outer=new Lane();
        ScoreNoteEvent pickup=null;
        for (int i=0;i<ordered.size();i++) {
            var n=ordered.get(i);
            if (n.staffCount()!=2 || n.kind()!=ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam()
                    || n.leadingRestBeats()!=0 || n.followingRestBeats()!=0 || n.tupletDivisor()!=1
                    || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL || ScoreNoteTiming.grace(n)
                    || out.containsKey(n)) return false;
            if (n.staffIndex()==1)
                outer.add(n.positionInMeasure(),ScoreNoteTiming.writtenDurationBeats(n),i,-1);
        }
        int count=outer.attacks.size();
        if (!outer.fills(span) || count<3 || count>8) return false;
        var end=outer.attacks.get(count-1);
        var held=outer.attacks.get(count-2);
        if (end.length!=.5 || held.length<1.5 || end.x-held.x<.16f || end.x<.70f) return false;
        int split=0;
        double beat=0;
        for (var a:outer.attacks) {
            boolean aligned=false;
            var p=new Placement(beat,a.length,span);
            for (int i:a.owners) plan.put(ordered.get(i),p);
            for (var n:ordered) {
                if (n.staffIndex()!=0 || Math.abs(n.positionInMeasure()-a.x)>.022f) continue;
                if (ScoreNoteTiming.writtenDurationBeats(n)!=a.length || plan.containsKey(n)) return false;
                if (a==held && n.stemDirection()!=1) return false;
                if (a==end) split |= n.stemDirection()==1 ? 1 : n.stemDirection()==-1 ? 2 : 0;
                aligned=true;
                plan.put(n,p);
            }
            if (!aligned) return false;
            beat+=a.length;
        }
        if (split!=3 || plan.size()!=ordered.size()-1) return false;
        for (var n:ordered) if (!plan.containsKey(n)) pickup=n;
        if (pickup==null || pickup.staffIndex()!=0 || pickup.stemDirection()!=-1 || pickup.beamCount()!=1
                || pickup.augmentationDots()!=0 || pickup.positionInMeasure()<held.x+.065f
                || pickup.positionInMeasure()>end.x-.065f) return false;
        plan.put(pickup,new Placement(span-1,.5,span));
        out.putAll(plan);
        return true;
    }


    static Map<ScoreNoteEvent, Placement> resolve(ScorePageInterpretation score) {
        if (score.notes().size() < 5) return Map.of();
        var rows = new HashMap<Integer, List<ScoreNoteEvent>>();
        for (var n : score.notes()) rows.computeIfAbsent(n.measureIndex(), k -> new ArrayList<>()).add(n);
        var rests = new HashMap<Integer, List<ScoreRestEvent>>();
        for (var r : score.rests()) rests.computeIfAbsent(r.measureIndex(), k -> new ArrayList<>()).add(r);
        var result = new IdentityHashMap<ScoreNoteEvent, Placement>();
        if (score.meterChanges().size() == 1) RestClosedPulses.resolve(score, result);
        InterleavedDivisions.place(score, result);
        OpposedDuplePhrases.place(score, result);
        SharedDottedDuples.pickup(score, result);
        ShallowLedgerRun.place(score, result);
        PencilBeamFigures.place(score, result);
        SlopedBeamRow.place(score, result);
        ScriptRailGroups.place(score, result);
        CurvedHalfPhrases.place(score, result);
        ClosedManuscriptLane.place(score, result);
        ParallelManuscriptLanes.place(score, result);
        IdentityHashMap<ScoreNoteEvent, Integer> indices = null;
        for (var entry : rows.entrySet()) {
            int bar = entry.getKey();
            if (bar == 0 && score.openingPickup()) continue;
            ScoreMeterChange meter = null;
            for (var change : score.meterChanges())
                if (change.measureIndex() <= bar && (meter == null || change.measureIndex() > meter.measureIndex()))
                    meter = change;
            if (bar >= 0 && bar < score.measures().size() && score.measures().get(bar).cadenceQuarterBeats() == 0
                    && parallelTuplets(entry.getValue(), meter, result)) continue;
            if (meter != null) {
                if (meter.denominator() == 4 && rests.containsKey(bar)
                        && score.measures().get(bar).cadenceQuarterBeats() == 0
                        && RestSeparatedAttacks.place(entry.getValue(), rests.get(bar), meter.numerator(), result))
                    continue;
                if (meter.numerator() == 6 && meter.denominator() == 8 && !rests.containsKey(bar)
                        && score.measures().get(bar).cadenceQuarterBeats() == 0
                        && dividedCompound(entry.getValue(), result)) continue;
                if (meter.numerator() == 3 && meter.denominator() == 4 && !rests.containsKey(bar)
                        && score.measures().get(bar).cadenceQuarterBeats() == 0
                        && TripleBassWitness.place(entry.getValue(), result)) continue;
                if (meter.numerator() == 2 && meter.denominator() == 4) SharedEighthRail.place(entry.getValue(), result);
                if (meter.numerator() == 2 && meter.denominator() == 4) BassClosingPair.place(entry.getValue(), result);
                if (meter.numerator() == 3 && meter.denominator() == 4) RisingTransfer.place(entry.getValue(), result);
                if (meter.numerator() == 2 && meter.denominator() == 4 && bar == score.measures().size()-1 && !rests.containsKey(bar)) TerminalRuleTail.place(entry.getValue(), result);
                placeHeldVoice(entry.getValue(), meter, rests.getOrDefault(bar, List.of()), result);
                if (bar >= 0 && bar < score.measures().size() && score.measures().get(bar).cadenceQuarterBeats() == 0)
                    nestedAttacks(entry.getValue(), rests.getOrDefault(bar, List.of()),
                            4f * meter.numerator() / meter.denominator(), result);
                if (meter.numerator() == 2 && meter.denominator() == 4 && !rests.containsKey(bar))
                    PairedBeamPulses.place(entry.getValue(), result);
                if (meter.numerator() == 4 && meter.denominator() == 4 && !rests.containsKey(bar))
                    ChordBeatWitness.place(entry.getValue(),result);
                if (meter.numerator() == 3 && meter.denominator() == 4)
                    InkedTriplePhrases.place(entry.getValue(), rests.getOrDefault(bar, List.of()), result);
            }
            float span = meter == null ? 4f : 4f * meter.numerator() / meter.denominator();
            if (meter != null && rests.containsKey(bar) && bar >= 0 && bar < score.measures().size()
                    && score.measures().get(bar).cadenceQuarterBeats() == 0
                    && delayedOverHold(entry.getValue(), rests.get(bar), span, result)) continue;
            if (meter != null && span == 4 && bar >= 0 && bar < score.measures().size()
                    && score.measures().get(bar).cadenceQuarterBeats() == 0
                    && (AlignedStaffDurations.opposedMelody(entry.getValue(), rests.getOrDefault(bar, List.of()), result)
                        || OffbeatChordPulse.simple(entry.getValue(), rests.getOrDefault(bar, List.of()), result))) continue;
            if ((meter == null || meter.numerator() == 4 && meter.denominator() == 4)
                    && !rests.containsKey(bar) && bar >= 0 && bar < score.measures().size()
                    && score.measures().get(bar).cadenceQuarterBeats() == 0
                    && (pairedOuterVoices(entry.getValue(), result)
                            || croppedOuterEntrance(score, bar, rows, result)
                            || quarterLanding(entry.getValue(), result))) continue;
            if (span == 3 && bar >= 0 && bar < score.measures().size()
                    && score.measures().get(bar).cadenceQuarterBeats() == 0
                    && pairedOverPedal(entry.getValue(), rests.getOrDefault(bar, List.of()), result)) continue;
            if ((span==3 || span==4) && meter!=null && meter.denominator()==4 && !rests.containsKey(bar)
                    && bar>=0 && bar<score.measures().size() && score.measures().get(bar).cadenceQuarterBeats()==0
                    && innerPickup(entry.getValue(),(int)span,result)) continue;
            if (span == 4 && (meter == null || meter.denominator() == 4) && bar >= 0
                    && bar < score.measures().size() && score.measures().get(bar).cadenceQuarterBeats() == 0)
                EnsemblePhrasePulse.place(entry.getValue(), rests.getOrDefault(bar, List.of()), result, score);
            if (meter != null && meter.denominator() == 8 && meter.numerator() % 3 == 0
                    && bar >= 0 && bar < score.measures().size() && score.measures().get(bar).cadenceQuarterBeats() == 0)
                EnsemblePhrasePulse.compound(entry.getValue(), rests.getOrDefault(bar, List.of()), meter.numerator() / 3, result);
            if (bar >= 0 && bar < score.measures().size() && score.measures().get(bar).cadenceQuarterBeats() == 0) {
                if ((meter == null || meter.denominator() == 4) && score.beamSource().groups().isEmpty())
                    LayeredChordPulse.place(entry.getValue(), rests.getOrDefault(bar, List.of()), (int) span, result);
                else if (span == 4 && entry.getValue().size() >= 8 && entry.getValue().get(0).staffCount() >= 3)
                    LayeredChordPulse.place(entry.getValue(), rests.getOrDefault(bar, List.of()), 4, result, score);
            }
            if (meter != null && rests.containsKey(bar) && bar >= 0 && bar < score.measures().size()
                    && score.measures().get(bar).cadenceQuarterBeats() == 0)
                IndependentStemLines.place(entry.getValue(), rests.get(bar), span, result);
            if (meter != null && meter.denominator() == 4 && (span == 3 || span == 4)
                    && bar >= 0 && bar < score.measures().size() && score.measures().get(bar).cadenceQuarterBeats() == 0)
                EnsemblePhrasePulse.quarterColumns(entry.getValue(), rests.getOrDefault(bar, List.of()), (int) span, result);
            if (bar > 0 && bar == score.measures().size() - 1
                    && score.measures().get(bar).cadenceQuarterBeats() == 0)
                partialEnding(entry.getValue(), span, result, rests.getOrDefault(bar,List.of()));
            // Older interpretations retain beam owners without the inferred ratio.
            // Use the same proof as recognition, including all four bass pulses.
            if (entry.getValue().size() == 18 && !rests.containsKey(bar)
                    && (meter == null || meter.numerator() == 4 && meter.denominator() == 4)
                    && bar >= 0 && bar < score.measures().size() && score.measures().get(bar).cadenceQuarterBeats() == 0
                    && score.beamSource().groups().size() >= 3
                    && score.beamSource().noteOrigins().size() == score.notes().size()) {
                if (indices == null) {
                    indices = new IdentityHashMap<>();
                    for (int i = 0; i < score.notes().size(); i++) indices.put(score.notes().get(i), i);
                }
                var tail = RepeatedBeamedTriplets.tripletsOverStraightBass(entry.getValue(), indices, score);
                if (tail.size() == 9) {
                    for (int i = 0; i < tail.size(); i++)
                        result.put(score.notes().get(tail.get(i)), new Placement(1 + i / 3.0, 1.0 / 3, span));
                }
            }
            if (meter != null && meter.denominator() == 4 && rests.containsKey(bar)
                    && bar >= 0 && bar < score.measures().size() && score.measures().get(bar).cadenceQuarterBeats() == 0) {
                RestClosedPulses.separatedChords(entry.getValue(), rests.get(bar), meter.numerator(), result);
                interlockingSixteenths(entry.getValue(), rests.get(bar), meter.numerator(), result);
            }
            if ((span == 4 || meter != null && meter.denominator() == 4) && !rests.containsKey(bar) && bar >= 0 && bar < score.measures().size()
                    && score.measures().get(bar).cadenceQuarterBeats() == 0)
                PairedChordSequence.place(entry.getValue(), result, (int) span);
            if (meter != null && meter.denominator() == 4 && rests.containsKey(bar))
                CrossStaffTupletRun.place(score, entry.getValue(), rests.get(bar), span, result);
            if (!rests.containsKey(bar) && bar >= 0 && bar < score.measures().size()
                    && score.measures().get(bar).cadenceQuarterBeats() == 0 && !(bar == 0 && score.openingPickup()))
                compactChords(entry.getValue(), span, bar == score.measures().size() - 1, result);
            if (meter != null && meter.denominator() == 4 && !rests.containsKey(bar))
                CrossStaffTupletRun.continuedSixths(entry.getValue(), meter.numerator(), result);
            if (span == 4)
                CrossStaffTupletRun.unisonSixteenths(entry.getValue(), rests.getOrDefault(bar, List.of()), result);
            independentVoices(score, entry.getValue(), rests.getOrDefault(bar, List.of()), span, result);
            if (meter != null && meter.denominator() == 4 && rests.containsKey(bar)
                    && bar >= 0 && bar < score.measures().size() && score.measures().get(bar).cadenceQuarterBeats() == 0)
                SplitEighthBeat.place(entry.getValue(), rests.get(bar), span, result);
            if ((meter == null || meter.numerator() == 4 && meter.denominator() == 4)
                    && bar >= 0 && bar < score.measures().size() && score.measures().get(bar).cadenceQuarterBeats() == 0)
                BridgedSixteenthRun.place(entry.getValue(), result);
            for (int hand = 0; hand < 2; hand++)
                repeatedChordLane(entry.getValue(), rests.getOrDefault(bar, List.of()),
                        hand, meter == null ? 0 : span, result);
            if (meter != null && rests.containsKey(bar) && bar >= 0 && bar < score.measures().size()
                    && score.measures().get(bar).cadenceQuarterBeats() == 0) {
                // The rest clock uses whole quarter beats. Never round a bar such as 9/8.
                if (meter.denominator() == 4)
                    alignedRestColumns(entry.getValue(), rests.get(bar), meter.numerator(), result);
                else if (meter.denominator() == 8 && meter.numerator() % 2 == 0)
                    alignedRestColumns(entry.getValue(), rests.get(bar), meter.numerator() / 2, result);
            }
            if (!rests.containsKey(bar)) {
                if ((meter == null || meter.numerator() == 3 && meter.denominator() == 8)
                        && bar >= 0 && bar < score.measures().size()
                        && score.measures().get(bar).cadenceQuarterBeats() == 0)
                    DividedEighthDyads.place(entry.getValue(), result);
                pairedBeamVoices(entry.getValue(), meter == null ? 0 : span, result);
                sharedBeatAnchors(entry.getValue(), span, result);
                if ((meter == null || meter.denominator() == 4) && bar >= 0 && bar < score.measures().size()
                        && score.measures().get(bar).cadenceQuarterBeats() == 0)
                    AlignedEighthVoice.place(entry.getValue(), span, result);
            }
            if ((meter == null || meter.numerator() == 2 && meter.denominator() == 4)
                    && bar >= 0 && bar < score.measures().size() && score.measures().get(bar).cadenceQuarterBeats() == 0)
                sustainedInterval(entry.getValue(), rests.getOrDefault(bar, List.of()), result);
            if (meter == null || !compound(meter)) {
                if (!rests.containsKey(bar) && (meter == null || meter.numerator() == meter.denominator() && meter.numerator() <= 4)) {
                    if (score.beamSource().groups().isEmpty()) quarterChords(entry.getValue(), result);
                    if (meter != null && bar < score.measures().size() && bar >= 0
                            && score.measures().get(bar).cadenceQuarterBeats() == 0)
                        eighthsToHalf(entry.getValue(), result);
                    halfChords(rows.getOrDefault(bar + 1, List.of()), entry.getValue(), result);
                }
                continue;
            }
            var placements = compoundVoiceGrid(entry.getValue(), rests.getOrDefault(bar, List.of()), meter.numerator() / 3);
            if (placements == null) placements = measure(entry.getValue(), rests.getOrDefault(bar, List.of()), meter.numerator() / 3);
            if (placements == null) placements = compoundAccompaniment(
                    score, entry.getValue(), rests.getOrDefault(bar, List.of()), meter.numerator() / 3);
            if (placements == null && bar >= 0 && bar < score.measures().size()
                    && score.measures().get(bar).cadenceQuarterBeats() == 0)
                placements = repeatedOffbeats(entry.getValue(), rests.getOrDefault(bar, List.of()), meter.numerator() / 3);
            if (placements == null && meter.numerator() == 6 && bar >= 0 && bar < score.measures().size()
                    && score.measures().get(bar).cadenceQuarterBeats() == 0)
                placements = OffbeatChordPulse.resolve(entry.getValue(), rests.getOrDefault(bar, List.of()));
            if (bar >= 0 && bar < score.measures().size()
                    && score.measures().get(bar).cadenceQuarterBeats() == 0) {
                var lines = CompoundStemClock.resolve(entry.getValue(), rests.getOrDefault(bar, List.of()), meter.numerator() / 3);
                if (lines != null) placements = lines;
            }
            if (placements != null) result.putAll(placements);
            if (meter.numerator() == 6 && meter.denominator() == 8) CompoundRailPackets.place(entry.getValue(), result);
        }
        DividedEighthDyads.repeated(score, rows, rests, result);
        SplitOffbeatChords.place(score, rows, rests, result);
        SharedSubdivisionGrid.place(score, result);
        RecurringPianoPulse.place(rows, rests, result, score.openingPickup());
        AlignedTupletPulses.placements(score).forEach(result::putIfAbsent);
        ParallelSubdivisionClock.place(score, result);
        ClippedBassRun.place(score, rows, result);
        CompoundEighthLanes.place(score, result);
        OpposedCompoundAttacks.place(score, result);
        anchoredDivisions(score, rows, rests, result);
        movingPianoGrid(score, rows, result);
        oddEighthRuns(score, rows, rests, result);
        PairedCadenza.clocks(score, null, result);
        return result;
    }

    // Four regularly spaced chords, with independent quarter anchors in both hands.
    // A missing anchor, extra attack, rest or recorded beam makes the clock ambiguous.
    // Adjacent seconds are engraved to either side of a stem. When both staves
    // independently fill the bar with two half-note attacks, keep them together.
    // Four synchronized eighths resolving to half notes. The open heads
    // fix the remaining span even if a chord member inherited a stray beam.
    private static void eighthsToHalf(List<ScoreNoteEvent> row, Map<ScoreNoteEvent, Placement> result) {
        if (row.size() < 10 || row.size() > 40) return;
        int held = 0;
        for (var n : row) {
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1 || n.crossStaffBeam()
                    || n.tupletDivisor() != 1 || n.augmentationDots() != 0 || n.tiedFromPrevious()
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0 || result.containsKey(n)
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || ScoreNoteTiming.grace(n) || NoteOrnament.tremoloBeams(n.articulations()) != 0) return;
            if (n.beamCount() == 0 && n.unbeamedDurationBeats() == 2) held |= 1 << n.staffIndex();
        }
        if (held != 3) return;
        var sorted = new ArrayList<>(row);
        sorted.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        float first = sorted.get(0).positionInMeasure();
        float step = (sorted.get(sorted.size() - 1).positionInMeasure() - first) / 4;
        if (step < .14f || step > .21f || first > step) return;
        int[] hands = new int[5], stems = new int[2];
        int eighths = 0;
        for (var n : sorted) {
            float offset = (n.positionInMeasure() - first) / step;
            int slot = Math.round(offset), hand = n.staffIndex();
            if (Math.abs(offset - slot) > .17f) return;
            hands[slot] |= 1 << hand;
            if (slot == 4) {
                if (n.beamCount() != 1 && !(n.beamCount() == 0 && n.unbeamedDurationBeats() == 2)) return;
            } else {
                if (n.beamCount() == 0) return;
                if (n.beamCount() == 1) eighths |= 1 << slot;
                if (n.stemDirection() != 0)
                    stems[hand] |= 1 << (slot + (n.stemDirection() > 0 ? 4 : 0));
            }
        }
        for (int mask : hands) if (mask != 3) return;
        if (eighths != 15) return;
        for (var n : sorted) {
            int slot = Math.round((n.positionInMeasure() - first) / step);
            int mask = stems[n.staffIndex()];
            // Opposing stems sounding on alternate attacks sustain quarters.
            boolean quarter = slot % 2 == 0 && (mask == 0x5f && n.stemDirection() > 0
                    || mask == 0xf5 && n.stemDirection() < 0);
            result.put(n, new Placement(slot * .5, slot == 4 ? 2 : quarter ? 1 : .5, 4));
        }
    }

    private static void halfChords(List<ScoreNoteEvent> following, List<ScoreNoteEvent> notes, Map<ScoreNoteEvent, Placement> result) {
        if (notes.size() < 5 || notes.size() > 16) return;
        int occupied = 0;
        float first = 1, second = 1, endFirst = 0, endSecond = 0;
        for (var n : notes) {
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1
                    || n.beamCount() != 0 || n.augmentationDots() != 0 || n.unbeamedDurationBeats() != 2
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || n.crossStaffBeam() || n.tupletDivisor() != 1 || n.articulations() != 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL) return;
            float x = n.positionInMeasure();
            if (x < .4f) {
                first = Math.min(first, x);
                endFirst = Math.max(endFirst, x);
                occupied |= 1 << n.staffIndex();
            } else {
                second = Math.min(second, x);
                endSecond = Math.max(endSecond, x);
                occupied |= 4 << n.staffIndex();
            }
        }
        // A chord tied across the barline occupies the remainder of the
        // measure. Both hands must agree on a single half-note attack.
        if (occupied == 12 && second >= .45f && endSecond <= .72f && endSecond - second < .04f) {
            int continued = 0;
            for (var next : following) {
                if (!next.tiedFromPrevious() || next.staffCount() != 2 || next.positionInMeasure() > .3f
                        || next.kind() != ScoreNoteEvent.Kind.PITCHED) continue;
                for (var n : notes) if (n.staffIndex() == next.staffIndex()
                        && n.diatonicPitchIdentity() == next.diatonicPitchIdentity()) continued |= 1 << n.staffIndex();
            }
            if (continued == 3) for (var n : notes) result.put(n, new Placement(2, 2, 4));
            return;
        }
        if (occupied != 15 || endFirst > .38f || second < .48f || endSecond > .84f
                || second - endFirst < .30f || endFirst - first > .12f || endSecond - second > .12f) return;
        for (var n : notes) result.put(n, new Placement(n.positionInMeasure() < .4f ? 0 : 2, 2, 4));
    }

    private static void quarterChords(List<ScoreNoteEvent> notes, Map<ScoreNoteEvent, Placement> result) {
        if (notes.size() < 12 || notes.size() > 32) return;
        notes.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        float first = notes.get(0).positionInMeasure();
        float spacing = (notes.get(notes.size() - 1).positionInMeasure() - first) / 3;
        if (first > .3f || spacing < .17f || spacing > .29f || 1 - first - 3 * spacing > spacing) return;
        int start = 0, opposed = 0, upper = 0;
        for (int beat = 0; beat < 4; beat++) {
            if (start == notes.size()) return;
            float x = notes.get(start).positionInMeasure();
            if (Math.abs(x - first - spacing * beat) > spacing * .16f) return;
            int up = 0, down = 0, treble = 0;
            boolean quarter = false, flagged = false;
            while (start < notes.size() && notes.get(start).positionInMeasure() - x <= .022f) {
                var n = notes.get(start++);
                if (n.staffCount() != 2 || n.stemDirection() == 0 || n.augmentationDots() != 0
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || n.crossStaffBeam() || n.tupletDivisor() != 1 || n.beamCount() > 3
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || (n.articulations() & NoteOrnament.GRACE) != 0
                        || NoteOrnament.tremoloBeams(n.articulations()) != 0) return;
                if (n.beamCount() == 0) {
                    if (ScoreNoteTiming.writtenDurationBeats(n) != 1) return;
                    quarter = true;
                } else {
                    if (n.staffIndex() == 0) return;
                    flagged = true;
                }
                if (n.staffIndex() == 0) treble++;
                else if (n.stemDirection() > 0) up++;
                else down++;
            }
            if (!quarter || up + down < 2 || up == 1 || down == 1) return;
            if (up > 0 && down > 0) opposed++;
            else if (flagged) return;
            if (treble > 0) upper++;
        }
        if (start != notes.size() || opposed < 2 || upper < 3) return;
        for (var n : notes)
            result.put(n, new Placement(Math.round((n.positionInMeasure() - first) / spacing), 1, 4));
    }

    private static boolean compound(ScoreMeterChange m) {
        return m.denominator() == 8 && m.numerator() >= 6 && m.numerator() <= 12 && m.numerator() % 3 == 0;
    }

    private static Map<ScoreNoteEvent, Placement> measure(
            List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests, int pulses) {
        if (notes.size() < 5 * pulses || notes.size() > 16 * pulses || rests.size() > pulses) return null;
        var columns = new ArrayList<List<ScoreNoteEvent>>();
        notes.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        for (var n : notes) {
            if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.tupletDivisor() != 1
                    || n.crossStaffBeam() || n.beamCount() > 2 || n.augmentationDots() > 1
                    || n.leadingRestBeats() != 0
                    || (n.articulations() & NoteOrnament.GRACE) != 0
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0) return null;
            if (columns.isEmpty() || n.positionInMeasure() - x(columns.get(columns.size() - 1)) > .018f)
                columns.add(new ArrayList<>());
            columns.get(columns.size() - 1).add(n);
        }
        int count = columns.size();
        if (count != 3 * pulses || x(columns.get(0)) > .20f || x(columns.get(count - 1)) < .76f)
            return null;
        float span = pulses * 1.5f;
        var result = new IdentityHashMap<ScoreNoteEvent, Placement>();
        int used = 0;
        for (int i = 0; i < count; i += 3) {
            var start = columns.get(i);
            var inner = columns.get(i + 1);
            var end = columns.get(i + 2);
            float next = i + 3 == count ? 1 : x(columns.get(i + 3));
            float size = next - x(start);
            if (size * pulses < .60f || size * pulses > 1.30f
                    || x(inner) - x(start) < .23f * size || x(end) - x(inner) < .12f * size
                    || next - x(end) < .14f * size) return null;
            boolean gap = false;
            for (var r : rests) {
                if (r.positionInMeasure() <= x(start) || r.positionInMeasure() >= x(inner)) continue;
                if (gap || r.staffIndex() != 0 || r.staffCount() != 2 || r.durationBeats() != .25) return null;
                gap = true;
                used++;
            }
            double beat = i * .5;
            // An eighth and a printed sixteenth rest occupy the same time as a dotted eighth.
            // The next attack divides the last eighth of the bass quarter in half.
            boolean melody = false, bass = false, bassQuarter = false, held = false;
            boolean bassUp = false, bassDown = false;
            for (var n : start) {
                if (n.followingRestBeats() != 0 && !(gap && n.staffIndex() == 0 && n.beamCount() == 1
                        && n.followingRestBeats() == .25f)) return null;
                double length = ScoreNoteTiming.writtenDurationBeats(n);
                if (n.staffIndex() == 1) {
                    if (length == 1) {
                        bassQuarter = true;
                        bassUp |= n.stemDirection() == 1;
                        bassDown |= n.stemDirection() == -1;
                    }
                    else if (length == 1.5 && n.stemDirection() == -1) held = true;
                    else if (length != .25 || n.stemDirection() == 0) return null;
                } else if (length == (gap ? .5 : .75)) melody = true;
                else if (length != 1 && length != 1.5) return null;
            }
            if (!melody || !bassQuarter || held && !bassUp) return null;
            for (var n : start) {
                double d = ScoreNoteTiming.writtenDurationBeats(n);
                if (n.staffIndex() == 1 && d == .25) {
                    // An isolated short value cannot own a second clock on the same shaft.
                    if (n.stemDirection() == 1 ? !bassUp : !bassDown) return null;
                    d = 1;
                }
                result.put(n, new Placement(beat, d, span));
            }
            for (var n : inner) {
                if (n.followingRestBeats() != 0 || n.staffIndex() != 0
                        || n.augmentationDots() != 0
                        || n.beamCount() != 2 && !(gap && n.beamCount() == 1)) return null;
                result.put(n, new Placement(beat + .75, .25, span));
            }
            boolean treble = false;
            for (var n : end) {
                if (n.staffIndex() == 1) {
                    if (held && n.stemDirection() != 1) return null;
                    bass = true;
                } else treble = true;
                if (n.followingRestBeats() != 0) return null;
                double length = ScoreNoteTiming.writtenDurationBeats(n);
                // A same-direction bass reattack on the next pulse bounds a missing flag.
                if (length != .5 && !(length == 1 && n.staffIndex() == 1 && !held
                        && i + 3 < count && n.stemDirection() != 0
                        && columns.get(i + 3).stream().anyMatch(nextNote -> nextNote.staffIndex() == 1
                                && nextNote.stemDirection() == n.stemDirection()))) return null;
                result.put(n, new Placement(beat + 1, .5, span));
            }
            if (!treble || !bass) return null;
        }
        return used == rests.size() ? result : null;
    }

    private static float x(List<ScoreNoteEvent> column) {
        return column.get(0).positionInMeasure();
    }

    // Repeated offbeat figures can have an incomplete rest reading. Use
    // independent dotted pulses to segment the moving voice, then compare
    // the full sequence of attacks inside each pulse before assigning time.
    private static Map<ScoreNoteEvent, Placement> repeatedOffbeats(
            List<ScoreNoteEvent> row, List<ScoreRestEvent> rests, int pulses) {
        if (rests.size() < 2 || rests.size() > pulses || row.size() < 3 * pulses) return null;
        int moving = rests.get(0).staffIndex();
        if (moving < 0 || moving > 1) return null;
        var anchors = new ArrayList<List<ScoreNoteEvent>>();
        var attacks = new ArrayList<List<ScoreNoteEvent>>();
        // compoundAccompaniment sorts the row before this fallback runs.
        for (var n : row) {
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1 || n.crossStaffBeam()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.tupletDivisor() != 1 || ScoreNoteTiming.grace(n)
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0) return null;
            boolean active = n.staffIndex() == moving;
            if (active ? n.augmentationDots() != 0 : (n.beamCount() != 0
                    || n.unbeamedDurationBeats() != 1 || n.augmentationDots() > 1)) return null;
            var columns = active ? attacks : anchors;
            if (columns.isEmpty() || n.positionInMeasure() - x(columns.get(columns.size() - 1)) > .014f)
                columns.add(new ArrayList<>());
            columns.get(columns.size() - 1).add(n);
        }
        if (anchors.size() != pulses || attacks.size() % pulses != 0) return null;
        int perBeat = attacks.size() / pulses;
        if (perBeat != 2 && perBeat != 5) return null;
        int depth = perBeat == 2 ? 1 : 2;
        double duration = 1.5 / (perBeat + 1);
        float span = pulses * 1.5f;
        var result = new IdentityHashMap<ScoreNoteEvent, Placement>();
        int dotted = 0, reliable = 0;
        for (int beat = 0; beat < pulses; beat++) {
            var anchor = anchors.get(beat);
            float start = x(anchor), end = beat + 1 < pulses ? x(anchors.get(beat + 1)) : 1;
            if (start * pulses > beat + .5 || (end - start) * pulses < .60 || (end - start) * pulses > 1.4)
                return null;
            if (anchor.stream().allMatch(n -> n.augmentationDots() == 1)) dotted++;
            for (var n : anchor) result.put(n, new Placement(beat * 1.5, 1.5, span));
            double spacing = (x(attacks.get(beat * perBeat + perBeat - 1)) - x(attacks.get(beat * perBeat)))
                    / (perBeat - 1);
            if (spacing < .45 * (end - start) / (perBeat + 1) || spacing > 1.6 * (end - start) / (perBeat + 1))
                return null;
            int supported = 0;
            for (int j = 0; j < perBeat; j++) {
                var column = attacks.get(beat * perBeat + j);
                double pos = x(column);
                if (pos <= start || pos >= end || j > 0 && Math.abs(pos - x(attacks.get(beat * perBeat + j - 1))
                        - spacing) > .60 * spacing) return null;
                if (column.stream().filter(n -> n.beamCount() == depth).count() * 2 > column.size()) supported++;
                for (var n : column) result.put(n, new Placement(beat * 1.5 + (j + 1) * duration, duration, span));
            }
            if (supported * 2 <= perBeat) return null;
            reliable += supported;
        }
        if (dotted < Math.max(2, pulses - 1) || reliable * 5 < 4 * attacks.size()) return null;
        int confirmed = 0;
        for (var rest : rests) {
            if (rest.staffCount() != 2 || rest.staffIndex() != moving || rest.isFullMeasure()
                    || rest.durationBeats() != duration && rest.durationBeats() != .5) return null;
            for (int i = 0; i < pulses; i++)
                if (Math.abs(rest.positionInMeasure() - x(anchors.get(i))) * pulses < .12f) confirmed |= 1 << i;
        }
        return Integer.bitCount(confirmed) == rests.size() ? result : null;
    }

    // In compound meter a printed rest can belong to a different voice
    // from the note beneath it. Use the complete other staff as the clock.
    private static Map<ScoreNoteEvent, Placement> compoundVoiceGrid(
            List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests, int pulses) {
        if (pulses < 2 || pulses > 4 || rests.isEmpty() || rests.size() > 4 * pulses || notes.size() < 6 || notes.size() > 12 * pulses)
            return null;
        for (var r : rests)
            if (r.staffCount() != 2 || r.kind() != ScoreRestEvent.Kind.LITERAL) return null;
        for (var n : notes)
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1 || n.beamCount() > 1
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.tupletDivisor() != 1 || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.crossStaffBeam()
                    || ScoreNoteTiming.grace(n) || NoteOrnament.tremoloBeams(n.articulations()) != 0) return null;
        record Tick(float x, double length) {}
        float span = pulses * 1.5f;
        hands: for (int hand = 0; hand < 2; hand++) {
            var guide = new ArrayList<Tick>();
            var active = new ArrayList<ScoreNoteEvent>();
            int stems = 0;
            for (var n : notes) {
                if (n.staffIndex() == hand) guide.add(new Tick(n.positionInMeasure(), ScoreNoteTiming.writtenDurationBeats(n)));
                else {
                    if (n.stemDirection() == 0) continue hands;
                    stems |= n.stemDirection() > 0 ? 1 : 2;
                    active.add(n);
                }
            }
            if (stems != 3) continue;
            for (var r : rests)
                if (r.staffIndex() == hand) guide.add(new Tick(r.positionInMeasure(), r.durationBeats()));
            if (guide.size() < 4) continue;
            guide.sort(Comparator.comparingDouble(Tick::x));
            active.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            double onset = 0;
            float previous = -1;
            for (var tick : guide) {
                if (tick.x - previous < .04f || tick.length != .5 && tick.length != 1 && tick.length != 1.5)
                    continue hands;
                previous = tick.x;
                onset += tick.length;
            }
            if (onset != span) continue;
            var plan = new IdentityHashMap<ScoreNoteEvent, Placement>();
            boolean overlap = false;
            int index = guide.size();
            double up = span, down = span;
            for (int i = active.size() - 1; i >= 0; i--) {
                var n = active.get(i);
                while (index > 0 && (index == guide.size() || guide.get(index).x > n.positionInMeasure() + .018f))
                    onset -= guide.get(--index).length;
                if (Math.abs(guide.get(index).x - n.positionInMeasure()) > .018f) continue hands;
                double limit = n.stemDirection() > 0 ? up : down;
                double length = ScoreNoteTiming.writtenDurationBeats(n);
                for (var r : rests) {
                    if (r.staffIndex() == hand || Math.abs(n.positionInMeasure() - r.positionInMeasure()) > .018f)
                        continue;
                    overlap = true;
                    if (r.durationBeats() == 1.5 && length == .75 && limit - onset == 1.5) length = 1.5;
                }
                if (length != .5 && length != 1 && length != 1.5 || onset + length > limit) continue hands;
                plan.put(n, new Placement(onset, length, span));
                if (n.stemDirection() > 0) up = onset;
                else down = onset;
            }
            if (overlap) return plan;
        }
        return null;
    }

    // A slow dotted pulse supports either three moving eighths or a leading
    // rest and a beamed pair. Each hand independently confirms the beat.
    private static Map<ScoreNoteEvent, Placement> compoundAccompaniment(ScorePageInterpretation score,
            List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests, int pulses) {
        if (notes.size() < pulses * 3 || rests.size() > pulses) return null;
        notes.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        int moving = -1;
        var anchors = new ArrayList<Float>();
        int dotted = 0;
        for (var n : notes) {
            if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.tupletDivisor() != 1
                    || n.crossStaffBeam() || ScoreNoteTiming.grace(n)
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0) return null;
            if (n.beamCount() == 1 && n.augmentationDots() == 0) {
                if (moving >= 0 && n.staffIndex() != moving) return null;
                moving = n.staffIndex();
            }
        }
        if (moving < 0) return null;
        for (var n : notes) {
            if (n.staffIndex() == moving) {
                if (n.beamCount() != 1 || n.augmentationDots() != 0) return null;
                continue;
            }
            double d = ScoreNoteTiming.writtenDurationBeats(n);
            if (d != 1 && d != 1.5 && d != 3 && !(d == .75 && n.beamCount() == 1)) return null;
            float x = n.positionInMeasure();
            if (anchors.isEmpty() || (x - anchors.get(anchors.size() - 1)) * pulses > .22f) {
                if (anchors.size() >= pulses) return null;
                anchors.add(x);
            }
            if (n.augmentationDots() == 1 && d <= 1.5) dotted |= 1 << (anchors.size() - 1);
        }
        if (anchors.size() != pulses || Integer.bitCount(dotted) < Math.max(2, pulses - 1)
                || anchors.get(0) * pulses > .5f) return null;
        float span = 1.5f * pulses;
        var result = new IdentityHashMap<ScoreNoteEvent, Placement>();
        int silent = 0;
        for (int i = 0; i < pulses; i++) {
            float start = anchors.get(i);
            // A barline can follow the final note closely. Estimate its beat
            // from the preceding pulses rather than the trailing margin.
            float step = i + 1 == pulses ? (start - anchors.get(0)) / i : anchors.get(i + 1) - start;
            if (step * pulses < .65f || step * pulses > 1.35f) return null;
            int occupied = 0;
            for (var n : notes) {
                float phase = (n.positionInMeasure() - start) / step;
                if (phase < -.10f || phase >= .90f) continue;
                if (n.staffIndex() == moving) {
                    int slot = Math.round(phase * 3);
                    if (slot > 2 || Math.abs(phase * 3 - slot) > .36f) return null;
                    occupied |= 1 << slot;
                    result.put(n, new Placement(1.5 * i + .5 * slot, .5, span));
                } else {
                    if (phase > .22f) return null;
                    double duration = ScoreNoteTiming.writtenDurationBeats(n) == 3 ? 3 : 1.5;
                    if (duration == 3 && i + 1 == pulses) return null;
                    result.put(n, new Placement(1.5 * i, duration, span));
                }
            }
            if (occupied == 6) silent |= 1 << i;
            else if (occupied != 7) return null;
        }
        if (result.size() != notes.size()) return null;
        int confirmed = 0;
        for (var r : rests) {
            if (r.staffIndex() != moving || (r.durationBeats() != .5 && r.durationBeats() != .75)) return null;
            for (int i = 0; i < pulses; i++)
                if (Math.abs(r.positionInMeasure() - anchors.get(i)) * pulses < .12f) confirmed |= 1 << i;
        }
        if (Integer.bitCount(confirmed) != rests.size() || (confirmed & silent) != confirmed
                || silent != 0 && (confirmed == 0 || Integer.bitCount(silent ^ confirmed) > 1)) return null;
        int linked = 0;
        for (var group : score.beamSource().resolve().groups()) {
            int pulse = -1;
            for (var column : group.columns()) for (int owner : column.owners()) {
                var n = score.notes().get(owner);
                var p = result.get(n);
                if (p == null) continue;
                int beat = (int) (p.onset() / 1.5);
                if (n.staffIndex() != moving || !column.usable() || pulse >= 0 && beat != pulse
                        || !group.source().hooks().isEmpty()
                        || group.source().bridges().stream().anyMatch(mask -> mask != 1)) return null;
                pulse = beat;
            }
            if (pulse >= 0) linked |= 1 << pulse;
        }
        return Integer.bitCount(linked) == pulses ? result : null;
    }


    // Where a system starts without a signature, test the combined attack grid.
    // Mixed voices can invalidate either staff's duration sum even when their
    // shared subdivision and the slower hand's pulse repeat across bars.
    private static ScorePageInterpretation recurringGrid(ScorePageInterpretation score, List<Integer> order, Lane[] lanes) {
        int count = score.measures().size();
        if (count < 3) return score;
        for (int i = 0; i < lanes.length; i += 2)
            if (lanes[i].fills(4) && lanes[i + 1].fills(4)) return score;
        var bars = new ArrayList<List<ScoreNoteEvent>>(count);
        for (int i = 0; i < count; i++) bars.add(new ArrayList<>());
        for (int index : order) {
            if (index < 0) continue;
            var n = score.notes().get(index);
            if (n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.tupletDivisor() != 1
                    || ScoreNoteTiming.grace(n) || n.crossStaffBeam()
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0) return score;
            bars.get(n.measureIndex()).add(n);
        }
        int divisions = 0, matches = 0, pulse = 0;
        for (var bar : bars) {
            float start = -1, last = -1;
            int size = 0, eighths = 0, dotted = 0, longNotes = 0;
            for (var n : bar) {
                float x = n.positionInMeasure();
                if (size == 0 || x - last > .03f) {
                    if (size++ == 0) start = x;
                    if (size > 12) break;
                    last = x;
                }
                double length = ScoreNoteTiming.writtenDurationBeats(n);
                if (length == .5) eighths |= 1 << (size - 1);
                if (length == 1.5) dotted |= 1 << (size - 1);
                if (length == 1) longNotes |= 1 << (size - 1);
            }
            if (size < 6 || size > 12 || Integer.bitCount(eighths) < size - 1) continue;
            float step = (last - start) / (size - 1);
            if (step * size < .8f || start > 1.6f * step || 1 - last > 1.4f * step) continue;
            int column = -1;
            last = -1;
            boolean regular = true;
            for (var n : bar) {
                float x = n.positionInMeasure();
                if (x - last > .03f) {
                    last = x;
                    column++;
                }
                if (Math.abs(x - start - step * column) > step * .34f) regular = false;
            }
            if (!regular) continue;
            if (divisions != 0 && size != divisions) return score;
            divisions = size;
            matches++;
            int stride = dotted != 0 ? 3 : 2;
            int corroboration = dotted != 0 ? dotted : longNotes;
            int aligned = 0;
            for (int i = 0; i < size; i += stride)
                if ((corroboration & (1 << i)) != 0) aligned++;
            if (aligned < 2 || aligned != Integer.bitCount(corroboration)) return score;
            pulse += stride == 3 ? 1 : -1;
        }
        if (matches < 2 || 2 * matches < count || Math.abs(pulse) != matches) return score;
        // Secondary rails contradict an evenly divided eighth-note grid.
        for (var group : score.beamSource().groups())
            if (!group.hooks().isEmpty() || group.bridges().stream().anyMatch(mask -> mask != 1)) return score;
        if (pulse > 0 && divisions % 3 == 0)
            return score.withMeterChanges(List.of(new ScoreMeterChange(0, divisions, 8)));
        if (pulse < 0 && divisions == 6)
            return score.withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)));
        return score;
    }

    // A rest and two marked eighths establish the triplet subdivision.
    // Only extend it through a whole missing beat when the other staff
    // independently accounts for the bar and both edges are anchored.
    private static ScorePageInterpretation completeRestTriplets(ScorePageInterpretation score) {
        if (score.openingPickup() || score.rests().isEmpty()) return score;
        for (var rest : score.rests()) {
            if (rest.staffCount() != 2 || rest.positionInMeasure() > .20f || rest.isFullMeasure()
                    || Math.abs(rest.durationBeats() - 1.0 / 3) > .0001) continue;
            score = completeTripletRow(score, rest);
        }
        return score;
    }

    private static ScorePageInterpretation completeTripletRow(ScorePageInterpretation score, ScoreRestEvent rest) {
        int bar = rest.measureIndex();
        var notes = score.notes();
        var line = new ArrayList<Integer>();
        var other = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() != bar) continue;
            if (n.staffCount() != 2 || n.crossStaffBeam() || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || ScoreNoteTiming.grace(n)
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0) return score;
            (n.staffIndex() == rest.staffIndex() ? line : other).add(i);
        }
        if (line.size() < 5 || line.size() > 17 || other.size() < 2) return score;
        var byX = Comparator.comparingDouble((Integer i) -> notes.get(i).positionInMeasure());
        line.sort(byX);
        other.sort(byX);
        var first = notes.get(line.get(0));
        var last = notes.get(line.get(line.size() - 1));
        if (first.positionInMeasure() <= rest.positionInMeasure()
                || Math.abs(first.leadingRestBeats() - 1.0 / 3) > .0001) return score;
        int tick = 1, missing = -1, count = 0;
        float prev = rest.positionInMeasure(), unit = first.positionInMeasure() - prev;
        int prevUnits = 1;
        for (int i = 0; i < line.size(); i++) {
            var n = notes.get(line.get(i));
            boolean marked = n.tupletDivisor() == 3 && n.tupletNormalNotes() == 2;
            int units = n.beamCount() == 1 ? 1 : n.beamCount() == 0 && n.unbeamedDurationBeats() == 1 ? 2 : 0;
            if (units == 0 || n.augmentationDots() != 0 || tick % 3 + units > 3
                    || (i > 0 && n.leadingRestBeats() != 0)
                    || (n != last && n.followingRestBeats() != 0)) return score;
            if (!marked) {
                if (i < 2 || n.tupletDivisor() != 1 || (missing >= 0 && missing != tick / 3)) return score;
                missing = tick / 3;
                count += units;
            }
            float dx = n.positionInMeasure() - prev;
            if (dx < .52f * unit || dx > 1.65f * unit * prevUnits) return score;
            prevUnits = units;
            prev = n.positionInMeasure();
            tick += units;
        }
        if (count != 3 || tick % 3 != 0 || last.followingRestBeats() != (int) last.followingRestBeats()
                || missing == tick / 3 - 1 && last.followingRestBeats() == 0) return score;
        int span = tick / 3 + (int) last.followingRestBeats();
        if (span < 2 || span > 6) return score;
        for (var r : score.rests()) {
            if (r.measureIndex() == bar && r.staffIndex() == rest.staffIndex() && r != rest
                    && (r.positionInMeasure() <= prev || r.durationBeats() != last.followingRestBeats())) return score;
        }
        ScoreMeterChange current = null;
        boolean returns = false;
        for (var m : score.meterChanges()) {
            if (m.measureIndex() <= bar) current = m;
            else if (m.numerator() == span && m.denominator() == 4) returns = true;
        }
        boolean restoreMeter = current == null && span != 4;
        if (restoreMeter && (bar != 0 || !returns)
                || current != null && (current.denominator() != 4 || current.numerator() != span)) return score;
        var updated = new ArrayList<>(notes);
        if (last.followingRestBeats() > 0) {
            var firstOther = notes.get(other.get(0));
            if (firstOther.leadingRestBeats() != tick / 3 || firstOther.positionInMeasure() <= prev) return score;
            var lane = new Lane();
            for (int id : other) {
                var n = notes.get(id);
                lane.add(n.positionInMeasure(), ScoreNoteTiming.writtenDurationBeats(n), id, -1);
            }
            if (!lane.fills((int) last.followingRestBeats())) return score;
        } else {
            var melody = new Lane();
            var inner = new Lane();
            for (int id : other) {
                var n = notes.get(id);
                if (n.stemDirection() == 0 || n.tupletDivisor() != 1 || silentGap(n)) return score;
                var lane = n.stemDirection() > 0 ? melody : inner;
                lane.add(n.positionInMeasure(), ScoreNoteTiming.writtenDurationBeats(n), id, -1);
            }
            if (!melody.fills(span) || !inner.fills(span) || inner.attacks.size() < 2
                    || inner.attacks.get(0).length != 1
                    || Math.abs(inner.attacks.get(0).x - first.positionInMeasure()) > .02f
                    || Math.abs(inner.attacks.get(1).x - notes.get(line.get(2)).positionInMeasure()) > .02f) return score;
            var rests = new ArrayList<>(score.rests());
            int found = -1;
            for (int i = 0; i < rests.size(); i++) {
                var r = rests.get(i);
                if (r.measureIndex() != bar || r.staffIndex() == rest.staffIndex()) continue;
                if (found >= 0 || r.durationBeats() != .5
                        || Math.abs(r.positionInMeasure() - rest.positionInMeasure()) > .02f) return score;
                found = i;
            }
            if (found < 0) return score;
            var r = rests.get(found);
            rests.set(found, new ScoreRestEvent(bar, r.positionInMeasure(), r.pageY(), r.pageHeight(),
                    r.staffIndex(), 2, 1.0 / 3));
            for (int id : inner.attacks.get(0).owners) updated.set(id, notes.get(id).withTupletRatio(3, 2));
            score = score.withRests(rests).withClockContextSource(score.clockContextSource());
        }
        for (int id : line) updated.set(id, notes.get(id).withTupletRatio(3, 2));
        if (restoreMeter) {
            var changes = new ArrayList<>(score.meterChanges());
            changes.add(0, new ScoreMeterChange(0, span, 4));
            score = score.withMeterChanges(changes);
        }
        return replaceNotes(score, updated);
    }

    // An opening rest is often confused with part of the header. Confirm
    // its length against a complete rhythm, never by the horizontal gap alone.
    // A stemless whole-note candidate inside the space of an opening
    // rest cannot fit a short bar. Require a complete, uniformly spaced
    // sixteenth run, independent full-bar silence and no owned ink.
    private static ScorePageInterpretation openingRun(ScorePageInterpretation score) {
        if (score.openingPickup() || score.measures().isEmpty() || score.measures().get(0).cadenceQuarterBeats() != 0
                || score.meterChanges().isEmpty() || score.rests().size() < 2) return score;
        var meter = score.meterChanges().get(0);
        if (meter.measureIndex() != 0 || meter.denominator() != 4 || meter.numerator() < 2
                || meter.numerator() > 3) return score;
        int rest = -1, silent = -1;
        var context = score.clockContextSource();
        for (int i = 0; i < score.rests().size(); i++) {
            var r = score.rests().get(i);
            if (r.measureIndex() != 0) continue;
            if (r.staffCount() != 2 || r.staffIndex() < 0 || r.staffIndex() > 1) return score;
            if (r.isFullMeasure() && silent < 0) silent = r.staffIndex();
            else if (rest < 0 && r.durationBeats() == 1 && !context.ownsRest(i, 0)) rest = i;
            else return score;
        }
        if (rest < 0 || silent < 0) return score;
        var r = score.rests().get(rest);
        if (r.staffIndex() == silent) return score;
        var notes = score.notes();
        var ids = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) if (notes.get(i).measureIndex() == 0) ids.add(i);
        if (ids.size() != meter.numerator() * 4) return score;
        ids.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
        int candidate = ids.get(0);
        var alias = notes.get(candidate);
        if (alias.beamCount() != 0 || alias.stemDirection() != 0 || alias.unbeamedDurationBeats() != 4
                || alias.leadingRestBeats() != 1 || alias.articulations() != 0 || alias.boundaryTies() != 0
                || alias.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || context.voiceGroups().stream().anyMatch(g -> g.noteIndices().contains(candidate))
                || context.printedValues().stream().anyMatch(v -> v.noteIndex() == candidate
                    && (v.selectedMembers() != 0 || v.status() == ScoreClockContextSource.Status.SOURCE_PREMISE)))
            return score;
        float step = (notes.get(ids.get(ids.size() - 1)).positionInMeasure() - r.positionInMeasure()) / (ids.size() - 1);
        float offset = alias.positionInMeasure() - r.positionInMeasure();
        if (step * ids.size() < .82f || offset < step * .25f || offset > step * .8f
                || r.positionInMeasure() > step * 1.3f) return score;
        for (int j = 0; j < ids.size(); j++) {
            var n = notes.get(ids.get(j));
            if (n.staffCount() != 2 || n.staffIndex() != r.staffIndex() || n.crossStaffBeam() || n.tiedFromPrevious()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.tupletDivisor() != 1 || n.augmentationDots() != 0 || n.followingRestBeats() != 0
                    || ScoreNoteTiming.grace(n) || j > 0 && (n.beamCount() != 2 || n.leadingRestBeats() != 0
                    || Math.abs(n.positionInMeasure() - r.positionInMeasure() - j * step) > step * .16f)) return score;
        }
        var updated = new ArrayList<>(notes);
        updated.set(ids.get(1), notes.get(ids.get(1)).withLeadingRest(.25f));
        updated.remove(candidate);
        var owners = java.util.stream.IntStream.range(0, notes.size()).filter(i -> i != candidate).boxed().toList();
        var removed = new java.util.BitSet();
        removed.set(candidate);
        var rests = new ArrayList<>(score.rests());
        rests.set(rest, new ScoreRestEvent(0, r.positionInMeasure(), r.pageY(), r.pageHeight(), r.staffIndex(), 2, .25));
        return score.withNotes(updated, owners).withRests(rests)
                .withClockContextSource(context.withoutUnownedNotes(removed));
    }

    private static ScorePageInterpretation openingBalance(ScorePageInterpretation score) {
        if (score.openingPickup() || score.measures().size() < 2 || score.rests().isEmpty()) return score;
        int at = -1;
        for (int i = 0; i < score.rests().size(); i++) {
            var r = score.rests().get(i);
            if (r.measureIndex() != 0) continue;
            if (at >= 0 || r.isFullMeasure() || r.durationBeats() > .5) return score;
            at = i;
        }
        if (at < 0 || score.clockContextSource().ownsRest(at, 0)) return score;
        var rest = score.rests().get(at);
        var notes = score.notes();
        var ids = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() != 0) continue;
            if (n.staffCount() != rest.staffCount() || n.staffIndex() < 0 || n.staffIndex() >= n.staffCount()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.followingRestBeats() != 0 || n.crossStaffBeam()
                    || ScoreNoteTiming.grace(n) || n.tupletDivisor() != 1 || n.augmentationDots() != 0
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0) return score;
            ids.add(i);
        }
        if (ids.size() < 4 || ids.size() > 32 || rest.staffCount() < 1 || rest.staffCount() > 2) return score;
        ids.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
        var first = notes.get(ids.get(0));
        if (first.tiedFromPrevious() || rest.positionInMeasure() >= first.positionInMeasure()) return score;
        var lane = new Lane();
        var partner = new Lane();
        for (int id : ids) {
            var n = notes.get(id);
            if (n.staffCount() == 1 && (n.stemDirection() != first.stemDirection() || n.stemDirection() == 0))
                return score;
            var current = n.staffIndex() == rest.staffIndex() ? lane : partner;
            current.add(n.positionInMeasure(), ScoreNoteTiming.writtenDurationBeats(n), id, -1);
            if (n.leadingRestBeats() != 0 && (current != lane || current.attacks.size() != 1
                    || n.leadingRestBeats() != rest.durationBeats())) return score;
        }
        if (!lane.valid || lane.attacks.isEmpty() || !partner.valid) return score;
        var start = lane.attacks.get(0);
        if (notes.get(start.owners.get(0)).leadingRestBeats() != rest.durationBeats()) return score;
        double beats = 4;
        for (var m : score.meterChanges()) if (m.measureIndex() == 0) beats = 4.0 * m.numerator() / m.denominator();
        double silence = beats - lane.span;
        if (rest.staffCount() == 2) {
            if (silence != 0 || partner.span != beats || lane.attacks.size() != partner.attacks.size()
                    || lane.attacks.size() < 2 || rest.positionInMeasure() > .18f || start.x > .38f) return score;
            for (int j = 0; j < lane.attacks.size(); j++) {
                var a = lane.attacks.get(j);
                var b = partner.attacks.get(j);
                if (Math.abs(a.x - b.x) > .04f || a.length != b.length || a.length < 1) return score;
            }
        } else {
            var columns = lane.attacks;
            var last = columns.get(columns.size() - 1);
            if (columns.size() < 4 || !(silence > rest.durationBeats() && silence <= 1)
                    || silence != 1 && silence != .5 || last.length != silence || last.x < .75f) return score;
            double step = (last.x - start.x) / (lane.span - last.length);
            if (start.x - rest.positionInMeasure() < .4 * step * silence) return score;
            for (int i = 1; i < columns.size(); i++) {
                var a = columns.get(i - 1);
                double ratio = (columns.get(i).x - a.x) / (a.length * step);
                if (!(ratio >= .7 && ratio <= 1.3)) return score;
            }
        }
        var updated = new ArrayList<>(notes);
        for (int i : start.owners) updated.set(i, notes.get(i).withLeadingRest((float) silence));
        var rests = new ArrayList<>(score.rests());
        var aliases = new java.util.BitSet();
        if (silence == 0) {
            rests.remove(at);
            aliases.set(at);
        } else rests.set(at, new ScoreRestEvent(0, rest.positionInMeasure(), rest.pageY(), rest.pageHeight(),
                rest.staffIndex(), rest.staffCount(), silence));
        return replaceNotes(score, updated).withRests(rests)
                .withClockContextSource(score.clockContextSource().withoutRestAliases(aliases));
    }

    // A full-bar hold and a later moving voice share one staff. A literal
    // rest in the other staff can confirm the entrance when both moving
    // parts independently fill the remaining span and agree at each pulse.
    private static boolean delayedOverHold(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests,
            float span, Map<ScoreNoteEvent, Placement> out) {
        if (span != 4 || rests.size() != 1 || row.size() < 7) return false;
        var rest = rests.get(0);
        if (rest.staffCount() != 2 || rest.staffIndex() < 0 || rest.staffIndex() > 1
                || rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.durationBeats() != 1
                || rest.positionInMeasure() > .20f) return false;
        ScoreNoteEvent hold = null;
        for (var n : row) {
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1 || n.crossStaffBeam()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.tupletDivisor() != 1
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.followingRestBeats() > 0
                    || ScoreNoteTiming.grace(n) || NoteOrnament.tremoloBeams(n.articulations()) != 0
                    || out.containsKey(n)) return false;
            if (n.unbeamedDurationBeats() != span) continue;
            if (hold != null || n.leadingRestBeats() != 0 || n.stemDirection() != 0 || n.staffIndex() == rest.staffIndex()
                    || ScoreNoteTiming.writtenDurationBeats(n) != span
                    || Math.abs(n.positionInMeasure() - rest.positionInMeasure()) > .055f) return false;
            hold = n;
        }
        if (hold == null) return false;
        Lane pulse = new Lane(), melody = new Lane();
        var sorted = new ArrayList<>(row);
        sorted.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        int direction = 0;
        for (int i = 0; i < sorted.size(); i++) {
            var n = sorted.get(i);
            if (n == hold) continue;
            var lane = n.staffIndex() == rest.staffIndex() ? pulse : melody;
            if (n.leadingRestBeats() != 0 && (lane != pulse || !pulse.attacks.isEmpty()
                    || n.leadingRestBeats() != rest.durationBeats())) return false;
            if (lane == melody && n.stemDirection() != 0) {
                if (direction != 0 && direction != n.stemDirection()) return false;
                direction = n.stemDirection();
            }
            lane.add(n.positionInMeasure(), ScoreNoteTiming.writtenDurationBeats(n), i, -1);
        }
        if (direction == 0 || !pulse.fills(3) || !melody.fills(3) || pulse.attacks.size() != 3
                || melody.attacks.size() <= pulse.attacks.size()
                || melody.attacks.get(0).x - hold.positionInMeasure() < .08f) return false;
        float stride = (pulse.attacks.get(2).x - pulse.attacks.get(0).x) * .5f;
        if (stride < .16f || Math.abs(pulse.attacks.get(1).x - pulse.attacks.get(0).x - stride) > .30f * stride)
            return false;
        for (var beat : pulse.attacks) if (beat.length != 1) return false;
        double time = 0;
        int matched = 0;
        for (var a : melody.attacks) {
            if (time == matched) {
                if (Math.abs(pulse.attacks.get(matched).x - a.x) > Math.min(.115f, .5f * stride)) return false;
                matched++;
            }
            if (a.length != .5 && a.length != 1) return false;
            time += a.length;
        }
        if (matched != pulse.attacks.size()) return false;
        out.put(hold, new Placement(0, span, span));
        for (Lane lane : List.of(pulse, melody)) {
            time = rest.durationBeats();
            for (var a : lane.attacks) {
                for (int index : a.owners)
                    out.put(sorted.get(index), new Placement(time, a.length, span));
                time += a.length;
            }
        }
        return true;
    }
}
