// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Reconcile repeated chord rhythms when literal rests separate and close the attacks. */
final class RestClosedPulses {
    private RestClosedPulses() {}

    private record Column(double x, double rest, List<ScoreNoteEvent> owners) {}
    private record Lane(int bar, int hand, List<Column> columns) {}

    // Repeated outer eighths enclose two literal rest slots. Require both
    // slots to survive together in a single hand before filling either gap.
    private static boolean enclosedRests(ScorePageInterpretation score,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> placements) {
        int bars = score.measures().size();
        if (bars < 3 || bars > 24 || score.rests().size() < 4 || score.notes().size() > 1024
                || score.openingPickup() || !score.multiRestGroups().isEmpty()
                || score.meterChanges().size() > 1
                || score.meterChanges().stream().anyMatch(m -> m.measureIndex() != 0 || m.numerator() != 2
                        || m.denominator() != 4)
                || !score.clockContextSource().meters().isEmpty()
                || score.measures().stream().anyMatch(m -> m.cadenceQuarterBeats() != 0)) return false;
        var rests = new ArrayList<List<ScoreRestEvent>>();
        for (int m = 0; m < bars; m++) rests.add(new ArrayList<>());
        for (var r : score.rests()) {
            if (r.staffCount() != 2 || r.staffIndex() < 0 || r.staffIndex() > 1
                    || r.isFullMeasure() || r.durationBeats() != .5) return false;
            rests.get(r.measureIndex()).add(r);
        }
        int firstSlot = 0, secondSlot = 0, repeated = 0;
        boolean complete = false;
        var plan = new java.util.IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        for (int m = 0; m < bars; m++) {
            boolean pickup = m == 0 && rests.get(m).isEmpty() && score.measures().get(0).right()
                    - score.measures().get(0).left() < .65 * (score.measures().get(1).right()
                    - score.measures().get(1).left());
            if (!pickup && rests.get(m).isEmpty()) continue;
            double first = -1, last = -1;
            int[] count = new int[4];
            for (var n : score.notes()) {
                if (n.measureIndex() != m) continue;
                if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1 || n.tupletDivisor() != 1
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || n.crossStaffBeam() || n.beamCount() != 1 || n.augmentationDots() != 0
                        || n.leadingRestBeats() != 0 || n.tiedFromPrevious() || ScoreNoteTiming.grace(n)) return false;
                double x = n.positionInMeasure();
                boolean late = !pickup && x > .73 && x < .93;
                if (pickup ? x < .55 : !late && x > .20) return false;
                if (n.followingRestBeats() > (late || pickup ? 0 : 1)) return false;
                if (late) {
                    if (last < 0) last = x;
                    if (Math.abs(x - last) > .055) return false;
                } else {
                    if (first < 0) first = x;
                    if (Math.abs(x - first) > .055) return false;
                }
                count[2 * n.staffIndex() + (late ? 1 : 0)]++;
                plan.put(n, new GrandStaffPulseClock.Placement(late ? 1.5 : 0, .5, 2));
            }
            if (count[0] < 2 || count[2] < 2 || !pickup && (count[1] < 2 || count[3] < 2)) return false;
            if (pickup) continue;
            int mask = 0;
            for (var rest : rests.get(m)) {
                double t = (rest.positionInMeasure() - first) * 3 / (last - first);
                int slot = (int) Math.round(t);
                if (slot < 1 || slot > 2 || Math.abs(t - slot) > .24) return false;
                int bit = slot << (2 * rest.staffIndex());
                if ((mask & bit) != 0) return false;
                mask |= bit;
            }
            if ((mask & 5) != 0) firstSlot++;
            if ((mask & 10) != 0) secondSlot++;
            if ((mask & 3) == 3 || (mask & 12) == 12) complete = true;
            repeated++;
        }
        if (!complete || firstSlot < 2 || secondSlot < 2 || repeated * 2 < bars) return false;
        if (placements != null) placements.putAll(plan);
        return true;
    }


    static int resolve(ScorePageInterpretation score,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> placements) {
        if (enclosedRests(score, placements)) return 2;
        if (placements != null) repeatedOpening(score, placements);
        int count = score.measures().size();
        if (count < 2 || count > 4 || score.rests().size() < 4 || score.notes().size() > 256
                || score.openingPickup() || !score.multiRestGroups().isEmpty()
                || !score.clockContextSource().meters().isEmpty()
                || score.meterChanges().size() > 1
                || score.meterChanges().stream().anyMatch(m -> m.measureIndex() != 0)
                || score.measures().stream().anyMatch(m -> m.cadenceQuarterBeats() != 0)) return 0;
        var lanes = new ArrayList<Lane>();
        for (int bar = 0; bar < count; bar++) for (int hand = 0; hand < 2; hand++) {
            var lane = lane(score, bar, hand);
            if (lane != null) lanes.add(lane);
        }
        int winner = 0;
        var clocks = new java.util.IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        for (var a : lanes) for (var b : lanes) {
            if (a.hand != b.hand || a.bar >= b.bar || a.columns.size() != b.columns.size()) continue;
            var ticks = new ArrayList<Integer>();
            int total = 0;
            for (int i = 0; i < a.columns.size(); i++) {
                var left = a.columns.get(i);
                var right = b.columns.get(i);
                if (Math.abs(left.x - right.x) > .04 || left.rest != right.rest) break;
                int length = left.rest == 0 ? vote(left, right) : (int) (left.rest * 4);
                if (length == 0) break;
                ticks.add(length);
                total += length;
            }
            if (ticks.size() != a.columns.size() || total % 4 != 0 || total < 8 || total > 24) continue;
            int beats = total / 4;
            if (beats == 4 || winner != 0 && winner != beats) return 0;
            winner = beats;
            for (var lane : List.of(a, b)) {
                double onset = 0;
                for (int i = 0; i < ticks.size(); i++) {
                    double duration = ticks.get(i) / 4.0;
                    for (var n : lane.columns.get(i).owners) {
                        var placement = new GrandStaffPulseClock.Placement(onset, duration, beats);
                        var old = clocks.put(n, placement);
                        if (old != null && !old.equals(placement)) return 0;
                    }
                    onset += duration;
                }
            }
        }
        if (placements != null && score.meterChanges().size() == 1) {
            var meter = score.meterChanges().get(0);
            if (4 * meter.numerator() == winner * meter.denominator())
                clocks.forEach(placements::putIfAbsent);
        }
        return winner;
    }

    private static int vote(Column a, Column b) {
        int[] votes = new int[9];
        int total = 0;
        for (var column : List.of(a, b)) for (var n : column.owners) {
            double ticks = ScoreNoteTiming.writtenDurationBeats(n) * 4;
            if (ticks >= 1 && ticks <= 8 && ticks == (int) ticks) votes[(int) ticks]++;
            total++;
        }
        for (int i = 1; i <= 8; i++) {
            if (votes[i] * 2 <= total) continue;
            final double duration = i / 4.0;
            for (var column : List.of(a, b))
                if (column.owners.stream().noneMatch(n -> ScoreNoteTiming.writtenDurationBeats(n) == duration))
                    return 0;
            return i;
        }
        return 0;
    }

    private static Lane lane(ScorePageInterpretation score, int bar, int hand) {
        var columns = new ArrayList<Column>();
        for (var r : score.rests()) if (r.measureIndex() == bar && r.staffIndex() == hand) {
            if (r.staffCount() != 2 || r.isFullMeasure() || r.durationBeats() < .25
                    || r.durationBeats() * 4 != Math.rint(r.durationBeats() * 4)) return null;
            columns.add(new Column(r.positionInMeasure(), r.durationBeats(), List.of()));
        }
        if (columns.size() < 2) return null;
        var notes = score.notes().stream().filter(n -> n.measureIndex() == bar)
                .filter(n -> n.staffIndex() == hand || !ScoreNoteTiming.grace(n))
                .sorted(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure)).toList();
        Column last = null;
        for (var n : notes) {
            if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.crossStaffBeam()
                    || n.tupletDivisor() != 1 || ScoreNoteTiming.grace(n)
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0) return null;
            if (n.staffIndex() != hand) continue;
            if (last == null || n.positionInMeasure() - last.x > .035) {
                last = new Column(n.positionInMeasure(), 0, new ArrayList<>());
                columns.add(last);
            }
            last.owners.add(n);
        }
        columns.sort(Comparator.comparingDouble(Column::x));
        var end = columns.get(columns.size() - 1);
        if (columns.get(0).x > .16 || columns.get(0).rest != 0 || end.rest == 0 || end.x < .8) return null;
        int paired = 0;
        double previous = -1;
        for (var c : columns) {
            if (c.x - previous < .06) return null;
            previous = c.x;
            if (c.owners.size() < 2) continue;
            int size = c.owners.size();
            for (var n : notes) if (n.staffIndex() != hand && Math.abs(n.positionInMeasure() - c.x) < .035)
                c.owners.add(n);
            if (c.owners.size() > size) paired++;
        }
        return paired >= 3 ? new Lane(bar, hand, columns) : null;
    }

    /** An opening rest and an independent bass attack bound two matching chord trains. */
    private static void parallelAfterRest(List<ScoreNoteEvent> notes, ScoreRestEvent rest, int beats,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        int pulses = beats * 2 - 1;
        if (beats < 3 || beats > 6 || rest.kind() != ScoreRestEvent.Kind.LITERAL
                || rest.staffCount() != 2 || rest.durationBeats() != .5 || rest.positionInMeasure() > .2
                || notes.size() < pulses * 4 + 1 || notes.size() > pulses * 12 + 1) return;
        var sorted = new ArrayList<>(notes);
        sorted.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        var opening = sorted.get(0);
        if (opening.staffIndex() == rest.staffIndex() || opening.beamCount() != 0
                || opening.unbeamedDurationBeats() < 1 || Math.abs(opening.positionInMeasure() - rest.positionInMeasure()) > .035)
            return;
        var columns = new ArrayList<Column>();
        double interval = 1.0 / (pulses + 1), previous = opening.positionInMeasure();
        for (var n : sorted) {
            if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.crossStaffBeam()
                    || n.tupletDivisor() != 1 || n.augmentationDots() != 0 || ScoreNoteTiming.grace(n)
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0 || out.containsKey(n)
                    || n.followingRestBeats() != 0) return;
            if (n == opening) continue;
            double x = n.positionInMeasure();
            if (columns.isEmpty() || x - previous > Math.min(.038, .28 * interval)) {
                if (x - previous < interval * .55 || x - previous > interval * 1.55) return;
                columns.add(new Column(x, 0, new ArrayList<>()));
                previous = x;
            }
            if (n.leadingRestBeats() != 0 && (columns.size() != 1 || n.staffIndex() != rest.staffIndex()
                    || n.leadingRestBeats() != .5)) return;
            columns.get(columns.size() - 1).owners.add(n);
        }
        if (columns.size() != pulses || previous < 1 - 1.45 * interval) return;
        for (int hand = 0; hand < 2; hand++) {
            var repeated = new java.util.HashSet<Integer>();
            int stem = 0;
            for (int i = 0; i < pulses; i++) {
                var steps = new java.util.HashSet<Integer>();
                int beamed = 0;
                for (var n : columns.get(i).owners) if (n.staffIndex() == hand) {
                    if (!steps.add(n.staffStep())) return;
                    if (n.beamCount() == 1) beamed++;
                    else if (n.beamCount() != 0 || n.unbeamedDurationBeats() != 1) return;
                    if (n.stemDirection() != 0) {
                        if (stem != 0 && stem != n.stemDirection()) return;
                        stem = n.stemDirection();
                    }
                }
                if (beamed == 0 || beamed < steps.size() - 1) return;
                if (i == 0) repeated.addAll(steps);
                else repeated.retainAll(steps);
                if (repeated.size() < 2) return;
            }
            if (stem == 0 || hand == opening.staffIndex() && stem == opening.stemDirection()) return;
        }
        for (int i = 0; i < pulses; i++) {
            var p = new GrandStaffPulseClock.Placement((i + 1) * .5, .5, beats);
            for (var n : columns.get(i).owners) out.put(n, p);
        }
    }

    // Simultaneous rests delimit the shared pulse. Independent dotted
    // voices may sustain through a shorter attack in the other voice.
    private static void pairedGaps(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests, int beats,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        if (beats < 3 || beats > 6 || rests.size() < 2 || rests.size() % 2 != 0
                || rests.size() >= 2 * beats || notes.size() > 12 * beats) return;
        var gaps = new ArrayList<>(rests);
        gaps.sort(Comparator.comparingDouble(ScoreRestEvent::positionInMeasure));
        for (int i = 0; i < gaps.size(); i += 2) {
            var a = gaps.get(i);
            var b = gaps.get(i + 1);
            if (a.kind() != ScoreRestEvent.Kind.LITERAL || b.kind() != ScoreRestEvent.Kind.LITERAL
                    || a.durationBeats() != .5 || b.durationBeats() != .5 || a.staffIndex() == b.staffIndex()
                    || b.positionInMeasure() - a.positionInMeasure() > .025) return;
        }
        var sorted = new ArrayList<>(notes);
        sorted.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        var chords = new ArrayList<Column>();
        for (var n : sorted) {
            if (ScoreNoteTiming.grace(n) && chords.isEmpty()) continue;
            if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam()
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.tupletDivisor() != 1
                    || n.leadingRestBeats() != 0 || ScoreNoteTiming.grace(n)
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0 || out.containsKey(n)) return;
            if (chords.isEmpty() || n.positionInMeasure() - chords.get(chords.size() - 1).x > .035)
                chords.add(new Column(n.positionInMeasure(), 0, new ArrayList<>()));
            chords.get(chords.size() - 1).owners.add(n);
        }
        if (chords.size() < beats + 1 || chords.size() + gaps.size() / 2 > 2 * beats) return;
        double clock = 0;
        int g = 0, shared = 0;
        var placements = new java.util.IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        for (int i = 0; i < chords.size(); i++) {
            var c = chords.get(i);
            double next = i + 1 == chords.size() ? 1 : chords.get(i + 1).x;
            boolean rest = g < gaps.size() && gaps.get(g).positionInMeasure() < next;
            if (rest) {
                double phase = (gaps.get(g).positionInMeasure() - c.x) / (next - c.x);
                if (phase < .25 || phase > .75 || i + 1 == chords.size()) return;
                g += 2;
            }
            int hands = 0, stray = 0, closed = 0;
            double advance = 1.5;
            for (var n : c.owners) {
                if (n.tiedFromPrevious() && !rest) return;
                if (n.followingRestBeats() != 0) {
                    if (!rest || n.followingRestBeats() != .5) return;
                    closed |= 1 << n.staffIndex();
                }
                hands |= 1 << n.staffIndex();
                double duration = .5;
                if (n.beamCount() == 0) {
                    if (i != 0 || n.unbeamedDurationBeats() != 1 || n.augmentationDots() > 1) return;
                    duration = n.augmentationDots() == 1 ? 1.5 : 1;
                } else if (n.augmentationDots() != 0 || n.beamCount() != 1
                        && (n.beamCount() != 2 || n.stemDirection() != 0 || ++stray > 1)) return;
                advance = Math.min(advance, duration);
                placements.put(n, new GrandStaffPulseClock.Placement(clock, duration, beats));
            }
            if (rest && closed != hands) return;
            if (hands == 3) shared++;
            if (stray > 0 && c.owners.size() < 3 || c.owners.size() < 2 && i + 1 != chords.size()) return;
            clock += advance + (rest ? .5 : 0);
        }
        if (shared >= 2 && clock == beats && g == gaps.size()) out.putAll(placements);
    }

    // Two interior eighth rests leave room for an eighth at either end.
    // A second voice can rise over the rests and sustain through the reply.
    private static void interiorRests(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests, int hand,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        var gaps = rests.stream().filter(r -> r.staffIndex() == hand)
                .sorted(Comparator.comparingDouble(ScoreRestEvent::positionInMeasure)).toList();
        if (gaps.size() < 2 || gaps.size() > 3 || gaps.get(0).durationBeats() != .5
                || gaps.get(gaps.size() - 1).durationBeats() != .5
                || gaps.stream().anyMatch(r -> r.staffCount() != 2 || r.isFullMeasure())) return;
        var row = notes.stream().filter(n -> n.staffIndex() == hand)
                .sorted(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure)).toList();
        if (row.size() < 4 || row.size() > 14) return;
        float left = row.get(0).positionInMeasure();
        float a = gaps.get(0).positionInMeasure(), b = gaps.get(gaps.size() - 1).positionInMeasure();
        if (left > .24 || a - left < .13 || b - a < .14 || b > .7) return;
        var opening = new ArrayList<ScoreNoteEvent>();
        var middle = new ArrayList<ScoreNoteEvent>();
        var closing = new ArrayList<ScoreNoteEvent>();
        for (var n : row) {
            if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.tupletDivisor() != 1
                    || n.augmentationDots() != 0 || n.tiedFromPrevious() || n.crossStaffBeam() || ScoreNoteTiming.grace(n)
                    || n.leadingRestBeats() != 0 || NoteOrnament.tremoloBeams(n.articulations()) != 0) return;
            if (n.positionInMeasure() - left <= .02) opening.add(n);
            else if (n.positionInMeasure() <= b + .02) middle.add(n);
            else closing.add(n);
        }
        if (opening.size() < 2 || closing.size() < 2 || closing.get(0).positionInMeasure() < b + .1
                || opening.stream().noneMatch(n -> n.beamCount() == 1)) return;
        if (middle.isEmpty()) {
            if (gaps.size() != 2 || opening.stream().anyMatch(n -> n.followingRestBeats() != 1 || n.beamCount() > 1
                    || n.beamCount() == 0 && n.unbeamedDurationBeats() != 1)
                    || closing.size() != 2 || closing.stream().anyMatch(n -> n.beamCount() != 2)
                    || closing.get(1).positionInMeasure() - closing.get(0).positionInMeasure() < .06) return;
        } else {
            if (middle.size() != 3 || Math.abs(middle.get(0).positionInMeasure() - a) > .02
                    || Math.abs(middle.get(2).positionInMeasure() - b) > .02
                    || Math.abs(middle.get(1).positionInMeasure() - .5 * (a + b)) > .15 * (b - a)
                    || middle.get(0).beamCount() != 2 || middle.get(1).beamCount() != 2
                    || gaps.size() == 3 && (gaps.get(1).durationBeats() != .25
                    || Math.abs(gaps.get(1).positionInMeasure() - middle.get(1).positionInMeasure()) > .02)) return;
            var held = middle.get(2);
            int stem = held.stemDirection();
            if (stem == 0 || held.beamCount() > 1 || held.beamCount() == 0 && held.unbeamedDurationBeats() != 1
                    || middle.stream().anyMatch(n -> n.stemDirection() != stem)
                    || opening.stream().anyMatch(n -> n.beamCount() != 1)
                    || opening.stream().filter(n -> n.followingRestBeats() == .5 && n.stemDirection() != stem).count() < 2
                    || closing.stream().anyMatch(n -> n.beamCount() != 1 || n.stemDirection() != -stem
                    || Math.abs(n.positionInMeasure() - closing.get(0).positionInMeasure()) > .02
                    || stem * (held.staffStep() - n.staffStep()) < 2)) return;
            out.putIfAbsent(held, new GrandStaffPulseClock.Placement(1, 1, 2));
        }
        for (var n : opening) out.putIfAbsent(n, new GrandStaffPulseClock.Placement(0, .5, 2));
    }

    // An aligned half and eighth rest anchor a pickup into three evenly
    // spaced attacks. One attack may cross the staff boundary while the
    // held bass continues. Preserve a separate dotted sustain at the entry.
    private static void afterDownbeat(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        if (notes.size() < 4 || notes.size() > 20 || rests.isEmpty() || rests.size() > 2) return;
        var sorted = new ArrayList<>(notes);
        sorted.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        float left = sorted.get(0).positionInMeasure();
        int hands = 0;
        for (var r : rests) {
            if (r.staffCount() != 2 || r.isFullMeasure() || r.durationBeats() != .5
                    || Math.abs(r.positionInMeasure() - left) > .03) return;
            hands |= 1 << r.staffIndex();
        }
        if ((hands & 1) == 0 || Integer.bitCount(hands) != rests.size()) return;
        float step = (sorted.get(sorted.size() - 1).positionInMeasure() - left) / 3;
        if (step < .19 || step > .3 || left > step) return;
        var plan = new java.util.IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        int pulses = 0, dotted = 0;
        boolean heldBass = false;
        for (var n : sorted) {
            if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.tupletDivisor() != 1
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.followingRestBeats() != 0
                    || n.crossStaffBeam() || ScoreNoteTiming.grace(n) || NoteOrnament.tremoloBeams(n.articulations()) != 0)
                return;
            int slot = Math.round((n.positionInMeasure() - left) / step);
            if (Math.abs(n.positionInMeasure() - left - slot * step) > .28 * step) return;
            if (slot == 0) {
                if (n.staffIndex() != 1 || n.beamCount() != 0 || n.unbeamedDurationBeats() != 2
                        || n.augmentationDots() != 0) return;
                continue;
            }
            double d = .5;
            if (n.beamCount() == 1 && n.augmentationDots() == 0) pulses |= 1 << slot;
            else if (slot == 1 && n.beamCount() == 0 && n.unbeamedDurationBeats() == 1) {
                if (n.augmentationDots() == 1 && hands == 3) {
                    if (n.stemDirection() == 0) return;
                    if (n.staffIndex() == 0) dotted |= n.stemDirection() > 0 ? 1 : 2;
                    if (n.stemDirection() > 0) {
                        d = 1.5;
                        heldBass |= n.staffIndex() == 1;
                    }
                } else if (n.augmentationDots() != 0 || n.staffIndex() != 0 || n.leadingRestBeats() != .5) return;
            } else return;
            plan.put(n, new GrandStaffPulseClock.Placement(slot * .5, d, 2));
        }
        boolean complete = pulses == 0b1110 && dotted == 0;
        boolean divided = pulses == 0b1100 && heldBass && dotted == 3;
        if (complete || divided) plan.forEach(out::putIfAbsent);
    }


    // The same intervening rests in both hands isolate each short chord.
    // Require a closing rest but do not use its length to set the meter.
    // A quarter chord followed by an eighth and its rest repeats every two
    // beats. A rest near the last stem may be assigned to the other staff.
    private static void alternatingChords(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests,
            int beats, int hand, Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        var lane = new ArrayList<ScoreNoteEvent>();
        for (var n : notes) {
            if (n.staffCount() != 2) return;
            if (n.staffIndex() != hand) continue;
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.crossStaffBeam() || n.tupletDivisor() != 1 || n.augmentationDots() != 0
                    || n.leadingRestBeats() != 0 || n.boundaryTies() != 0
                    || ScoreNoteTiming.grace(n) || NoteOrnament.tremoloBeams(n.articulations()) != 0
                    || out.containsKey(n)) return;
            lane.add(n);
        }
        if (lane.size() < beats * 3 / 2) return;
        lane.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        var silence = new ArrayList<>(rests);
        silence.sort(Comparator.comparingDouble(ScoreRestEvent::positionInMeasure));
        int i = 0, own = 0, votes = 0, previous = 0;
        var plan = new java.util.IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        for (int beat = 0; beat < beats; beat++) {
            if (i == lane.size()) return;
            float x = lane.get(i).positionInMeasure();
            if (Math.abs(x * beats - beat - .24f) > .22f) return;
            boolean shortBeat = (beat & 1) != 0;
            boolean hasRest = false;
            if (shortBeat) {
                var rest = silence.get(beat / 2);
                if (rest.staffCount() != 2 || rest.durationBeats() != .5
                        || Math.abs((rest.positionInMeasure() - x) * beats - .5) > .2) return;
                hasRest = rest.staffIndex() == hand;
                if (hasRest) own++;
            }
            int first = i, stem = 0, quarters = 0;
            while (i < lane.size() && lane.get(i).positionInMeasure() - x <= .035) {
                var n = lane.get(i++);
                if (n.tiedFromPrevious()) {
                    if (!shortBeat || !hasRest) return;
                    int matching = 0;
                    for (int k = previous; k < first; k++) {
                        var p = lane.get(k);
                        if (p.beamCount() == 0 && p.diatonicPitchIdentity() == n.diatonicPitchIdentity()
                                && p.writtenAccidental() == n.writtenAccidental()) matching++;
                    }
                    if (matching != 1) return;
                }
                if (n.followingRestBeats() != (hasRest ? .5 : 0) || stem * n.stemDirection() < 0) return;
                if (n.stemDirection() != 0) stem = n.stemDirection();
                if (!shortBeat && n.beamCount() == 0 && n.unbeamedDurationBeats() == 1) quarters++;
                else if (n.beamCount() != 1) return;
                plan.put(n, new GrandStaffPulseClock.Placement(beat, shortBeat ? .5 : 1, beats));
            }
            if (!shortBeat && (i - first < 2 || quarters * 2 < i - first)) return;
            previous = first;
            votes += quarters;
        }
        if (i == lane.size() && own > 0 && votes > beats / 2) out.putAll(plan);
    }

    static void separatedChords(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests, int beats,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        if ((beats == 4 || beats == 6) && rests.size() == beats / 2 && notes.size() <= 96)
            for (int hand = 0; hand < 2; hand++) alternatingChords(notes, rests, beats, hand, out);
        if (beats == 2 && rests.size() >= 2)
            for (int hand = 0; hand < 2; hand++) interiorRests(notes, rests, hand, out);
        if (beats == 2) afterDownbeat(notes, rests, out);
        pairedGaps(notes, rests, beats, out);
        if (rests.size() == 1) parallelAfterRest(notes, rests.get(0), beats, out);
        if (beats < 3 || beats > 6 || rests.size() < 2 * beats - 1 || rests.size() > 2 * beats
                || notes.size() < 3 * beats || notes.size() > 12 * beats) return;
        var sorted = new ArrayList<>(notes);
        sorted.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        var columns = new ArrayList<Column>();
        for (var n : sorted) {
            if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.crossStaffBeam()
                    || n.tupletDivisor() != 1 || n.augmentationDots() != 0 || ScoreNoteTiming.grace(n)
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0 || out.containsKey(n)
                    || n.beamCount() != 1 && (n.beamCount() != 2 || n.stemDirection() != 0)) return;
            if (columns.isEmpty() || n.positionInMeasure() - columns.get(columns.size() - 1).x > .035)
                columns.add(new Column(n.positionInMeasure(), 0, new ArrayList<>()));
            columns.get(columns.size() - 1).owners.add(n);
        }
        if (columns.size() != beats || columns.get(0).x > .18) return;
        for (int i = 0; i < beats; i++) {
            var c = columns.get(i);
            int hands = 0, stray = 0;
            for (var n : c.owners) {
                if (n.beamCount() == 1) hands |= 1 << n.staffIndex();
                else stray++;
            }
            if (hands != 3 || stray > 1 || c.owners.size() < 3) return;
            double next = i + 1 == beats ? 1 : columns.get(i + 1).x;
            int mask = 0;
            for (var r : rests) {
                if (r.staffCount() != 2 || r.isFullMeasure()) return;
                double fraction = (r.positionInMeasure() - c.x) / (next - c.x);
                if (fraction < 0 || fraction >= 1) continue;
                int bit = 1 << r.staffIndex();
                if ((mask & bit) != 0 || fraction < .25 || fraction > .75
                        || r.durationBeats() != .5 && (i + 1 < beats || r.durationBeats() != 1)) return;
                mask |= bit;
            }
            if (mask == 0 || i + 1 < beats && mask != 3) return;
        }
        for (int i = 0; i < beats; i++) {
            var pulse = new GrandStaffPulseClock.Placement(i, .5, beats);
            for (var n : columns.get(i).owners) out.put(n, pulse);
        }
    }

    private record Attack(double x, double duration, List<ScoreNoteEvent> owners) {}

    /** The same rest-led opening may lose a beam on the chord in one copy.
     * Require both pitches and the following attack to repeat, and the
     * remaining written values to close the bar with the recovered pair. */
    private static void repeatedOpening(ScorePageInterpretation score,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> result) {
        if (score.meterChanges().size() != 1 || score.rests().size() < 2 || score.openingPickup()) return;
        var meter = score.meterChanges().get(0);
        if (meter.measureIndex() != 0 || meter.denominator() != 4
                || score.rests().stream().filter(r -> !r.isFullMeasure() && r.durationBeats() == .5)
                        .limit(2).count() < 2) return;
        var parts = new java.util.HashMap<Integer, List<ScoreNoteEvent>>();
        for (var n : score.notes()) {
            if (n.staffCount() != 2) return;
            parts.computeIfAbsent(n.measureIndex() * 2 + n.staffIndex(), k -> new ArrayList<>()).add(n);
        }
        var starts = new java.util.HashMap<Integer, ScoreRestEvent>();
        var blocked = new java.util.BitSet();
        for (var r : score.rests()) {
            if (r.staffCount() != 2) return;
            int key = 2 * r.measureIndex() + r.staffIndex();
            if (r.isFullMeasure() || r.durationBeats() != .5 || starts.put(key, r) != null) blocked.set(key);
        }
        var copies = new java.util.HashSet<List<Integer>>();
        var damaged = new ArrayList<List<Attack>>();
        for (var entry : starts.entrySet()) {
            int key = entry.getKey();
            if (blocked.get(key) || !parts.containsKey(key) || key / 2 >= score.measures().size()
                    || score.measures().get(key / 2).cadenceQuarterBeats() != 0) continue;
            var row = parts.get(key);
            row.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            var columns = openingAttacks(row);
            if (columns == null || columns.get(0).x <= entry.getValue().positionInMeasure()) continue;
            double length = 1;
            for (int i = 2; i < columns.size(); i++) length += columns.get(i).duration;
            if (length != meter.numerator()) continue;
            var first = columns.get(0).owners;
            if (first.stream().allMatch(n -> n.beamCount() == 2)) copies.add(openingSteps(columns));
            else if (first.stream().allMatch(n -> n.beamCount() == 1)) damaged.add(columns);
        }
        for (var columns : damaged) {
            if (!copies.contains(openingSteps(columns))
                    || columns.stream().anyMatch(c -> c.owners.stream().anyMatch(result::containsKey))) continue;
            double t = .5;
            for (int i = 0; i < columns.size(); i++) {
                var c = columns.get(i);
                double d = i < 2 ? .25 : c.duration;
                for (var n : c.owners) result.put(n, new GrandStaffPulseClock.Placement(t, d, meter.numerator()));
                t += d;
            }
        }
    }

    private static List<Integer> openingSteps(List<Attack> columns) {
        var first = columns.get(0).owners;
        var steps = new ArrayList<Integer>();
        steps.add(first.get(0).staffIndex());
        steps.add(first.get(0).stemDirection());
        first.stream().map(ScoreNoteEvent::staffStep).sorted().forEach(steps::add);
        steps.add(columns.get(1).owners.get(0).staffStep());
        return steps;
    }

    private static List<Attack> openingAttacks(List<ScoreNoteEvent> row) {
        if (row.size() < 4 || row.get(0).stemDirection() == 0) return null;
        var columns = new ArrayList<Attack>();
        Attack last = null;
        for (var n : row) {
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.stemDirection() != row.get(0).stemDirection() || n.tupletDivisor() != 1
                    || n.crossStaffBeam() || n.tiedFromPrevious() || n.followingRestBeats() != 0
                    || n.augmentationDots() != 0 || ScoreNoteTiming.grace(n)
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0) return null;
            double d = ScoreNoteTiming.writtenDurationBeats(n);
            if (last == null || n.positionInMeasure() - last.x > .03) {
                last = new Attack(n.positionInMeasure(), d, new ArrayList<>());
                columns.add(last);
            }
            if (d <= 0 || last.duration != d || n.leadingRestBeats() != (columns.size() == 1 ? .5 : 0)) return null;
            last.owners.add(n);
        }
        if (columns.size() < 3 || columns.get(0).owners.size() < 2 || columns.get(1).owners.size() != 1
                || columns.get(1).owners.get(0).beamCount() != 2) return null;
        double gap = columns.get(1).x - columns.get(0).x;
        return Math.abs(columns.get(2).x - columns.get(1).x - gap) < .3 * gap ? columns : null;
    }
}
