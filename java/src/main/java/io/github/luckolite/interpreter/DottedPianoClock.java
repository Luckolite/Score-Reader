// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.Map;

/** Independent common-time attacks anchored by dotted figures on a grand staff. */
final class DottedPianoClock {
    private DottedPianoClock() {}

    record Slot(double onset, double duration) {}

    static Map<ScoreNoteEvent, Slot> clock(ScorePageInterpretation score) {
        Map<ScoreNoteEvent, Slot> result = brokenChords(score, sustainedVoice(score));
        for (var first : score.notes()) {
            if (first.staffCount() != 2 || first.augmentationDots() != 2 || first.beamCount() != 1
                    || first.positionInMeasure() > .1f || first.tupletDivisor() != 1
                    || first.leadingRestBeats() != 0 || first.followingRestBeats() != 0) continue;
            if (result != null && result.containsKey(first)) continue;
            var lane = new ArrayList<ScoreNoteEvent>();
            for (var n : score.notes())
                if (n.measureIndex() == first.measureIndex() && n.staffIndex() == first.staffIndex())
                    lane.add(n);
            lane.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            if (lane.get(0) != first) continue;
            int start = 1;
            while (start < lane.size() && lane.get(start).tupletDivisor() == 1) start++;
            if (start < 2 || start + 7 >= lane.size()) continue;
            var pickup = lane.get(start - 1);
            var lead = lane.get(start);
            double dx = (lane.get(start + 6).positionInMeasure() - lead.positionInMeasure()) / 6.;
            if (dx <= 0 || lead.positionInMeasure() - pickup.positionInMeasure() < .65 * dx
                    || lead.positionInMeasure() - pickup.positionInMeasure() > 1.6 * dx
                    || pickup.positionInMeasure() - first.positionInMeasure() < 2 * dx
                    || pickup.beamCount() < 2 || pickup.beamCount() > 3 || pickup.augmentationDots() != 0
                    || pickup.staffStep() != lead.staffStep() || lane.get(start + 7).tupletDivisor() == 7) continue;
            boolean valid = true;
            for (int i = 0; i < start + 7; i++) {
                var n = lane.get(i);
                if (n.crossStaffBeam() || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || (n.articulations() & NoteOrnament.GRACE) != 0) valid = false;
                if (i < start - 1 && n.positionInMeasure() - first.positionInMeasure() < .25 * dx) {
                    if (n.beamCount() != 1 || n.augmentationDots() != 2) valid = false;
                } else if (i < start - 1 && (i != start - 2 || pickup.positionInMeasure() - n.positionInMeasure() > .8 * dx
                        || n.staffStep() == pickup.staffStep())) valid = false;
                if (i >= start && (n.tupletDivisor() != 7 || n.tupletNormalNotes() != 4 || n.beamCount() != 2
                        || n.staffStep() != lead.staffStep() || n.augmentationDots() != 0
                        || Math.abs(n.positionInMeasure() - lead.positionInMeasure() - (i - start) * dx) > .35 * dx))
                    valid = false;
            }
            if (!valid) continue;
            if (result == null) result = new IdentityHashMap<>();
            for (int i = 0; i < start - 1; i++)
                if (lane.get(i).positionInMeasure() - first.positionInMeasure() < .25 * dx)
                    result.put(lane.get(i), new Slot(0, .875));
            result.put(pickup, new Slot(.875, .125));
            for (int i = 0; i < 7; i++) result.put(lane.get(start + i), new Slot(1 + i / 7., 1 / 7.));
            closeRun(score, lane, start + 7, dx, result);
        }
        result = OctaveChordClock.complete(score, result);
        result = PairedRunClock.addSlots(score, result);
        return descendingTurns(score, result);
    }

    // The septuplet closes beat two. Do not let an independent whole-bar
    // spacing estimate start the following beam inside the septuplet.
    private static void closeRun(ScorePageInterpretation score, java.util.List<ScoreNoteEvent> lane,
            int at, double dx, Map<ScoreNoteEvent, Slot> result) {
        var lead = lane.get(at - 1);
        var next = lane.get(at);
        if (next.staffStep() != lead.staffStep() || next.tupletDivisor() != 1 || next.crossStaffBeam()) return;
        for (int i = at; i < lane.size(); i++) {
            var n = lane.get(i);
            if (n.tupletDivisor() != 1 || n.crossStaffBeam() || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || ScoreNoteTiming.grace(n)
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0) return;
        }
        if (next.beamCount() == 1 && next.augmentationDots() == 0) {
            result.put(next, new Slot(2, .5));
            // A half-beat of alternating neighbours before a denser beam.
            int turn = at + 1;
            if (turn + 4 < lane.size()) {
                int neighbour = lane.get(turn + 1).staffStep();
                boolean even = Math.abs(neighbour - lead.staffStep()) == 1;
                for (int i = 0; i < 4; i++) {
                    var n = lane.get(turn + i);
                    double advance = n.positionInMeasure() - lane.get(turn + i - 1).positionInMeasure();
                    if (n.staffStep() != (i % 2 == 0 ? lead.staffStep() : neighbour)
                            || n.beamCount() < 2 || n.beamCount() > 3 || n.augmentationDots() != 0
                            || n.tupletDivisor() != 1 || n.crossStaffBeam() || n.followingRestBeats() > 0
                            || n.leadingRestBeats() > 0 || advance < .55 * dx
                            || advance > (i == 0 ? 3.2 : 1.4) * dx) even = false;
                }
                if (even && lane.get(turn + 4).staffStep() != lead.staffStep()) {
                    distribute(lane, turn, 4, 2.5, .5, result);
                    denseEnding(lane, turn + 4, dx, result);
                    return;
                }
            }
        }
        // A dotted sixteenth and short pickup leave half a beat. Two
        // neighbouring groups share it when the bass stack marks beat four.
        int remaining = lane.size() - at;
        if (remaining < 12 || remaining > 24 || next.beamCount() < 1 || next.beamCount() > 2) return;
        int stack = 0;
        for (var bass : score.notes()) {
            if (bass.measureIndex() == lead.measureIndex() && bass.staffIndex() == 1
                    && bass.kind() == ScoreNoteEvent.Kind.PITCHED && !ScoreNoteTiming.grace(bass)
                    && Math.abs(bass.positionInMeasure() - lane.get(at + 10).positionInMeasure()) < .012) stack++;
        }
        int strong = 0;
        for (int i = at + 1; i < lane.size(); i++) {
            var n = lane.get(i);
            double advance = (n.positionInMeasure() - lane.get(i - 1).positionInMeasure()) / dx;
            if (n.augmentationDots() != 0 || advance < .55 || advance > 2.7) return;
            if (n.beamCount() >= 2) strong++;
        }
        if (stack < 3 || strong < remaining / 3) return;
        var turn = lane.get(at + 2);
        if (next.augmentationDots() == 1 && lane.get(at + 1).beamCount() >= 2
                && lane.get(at + 1).staffStep() == turn.staffStep()
                && Math.abs(lane.get(at + 3).staffStep() - turn.staffStep()) == 1
                && lane.get(at + 4).staffStep() == turn.staffStep()
                && lane.get(at + 5).positionInMeasure() - lane.get(at + 4).positionInMeasure() > dx * 1.25
                && rising(lane, at + 5, 5)) {
            result.put(next, new Slot(2, .375));
            result.put(lane.get(at + 1), new Slot(2.375, .125));
            distribute(lane, at + 2, 3, 2.5, .25, result);
            distribute(lane, at + 5, 5, 2.75, .25, result);
        } else {
            result.put(next, new Slot(2, .5));
            distribute(lane, at + 1, 9, 2.5, .5, result);
        }
        resolveBass(score, lane, at, result);
        int last = at + 10;
        if (remaining == 19 && lane.get(last).beamCount() == 1
                && lane.get(last).staffStep() == lane.get(last + 1).staffStep()
                && lane.get(last + 1).positionInMeasure() - lane.get(last).positionInMeasure() > dx * 1.4) {
            result.put(lane.get(last), new Slot(3, 1 / 3.));
            distribute(lane, last + 1, 8, 3 + 1 / 3., 2 / 3., result);
        } else distribute(lane, last, remaining - 10, 3, 1, result);
    }

    // Two rising bass figures resolve into stacks at the same columns as
    // the upper beats. Keep missing attacks empty instead of filling gaps.
    private static void resolveBass(ScorePageInterpretation score, java.util.List<ScoreNoteEvent> upper,
            int at, Map<ScoreNoteEvent, Slot> result) {
        int bar = upper.get(at).measureIndex();
        for (var r : score.rests()) if (r.measureIndex() == bar && r.staffIndex() == 1) return;
        double[] x = {upper.get(0).positionInMeasure(), upper.get(at - 7).positionInMeasure(),
                upper.get(at).positionInMeasure(), upper.get(at + 10).positionInMeasure()};
        var bass = new ArrayList<ScoreNoteEvent>();
        for (var n : score.notes()) {
            if (n.measureIndex() != bar || n.staffIndex() != 1) continue;
            if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam()
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || ScoreNoteTiming.grace(n)
                    || n.tupletDivisor() != 1 || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || result.containsKey(n)) return;
            bass.add(n);
        }
        bass.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        int i = 0;
        var slots = new IdentityHashMap<ScoreNoteEvent, Slot>();
        for (int beat = 0; beat <= 2; beat += 2) {
            int first = i, beamed = 0;
            if (i >= bass.size() || Math.abs(bass.get(i).positionInMeasure() - x[beat]) > .015) return;
            while (i < bass.size() && bass.get(i).positionInMeasure() < x[beat + 1] - .015) {
                var n = bass.get(i);
                if (i > first && (n.staffStep() <= bass.get(i - 1).staffStep()
                        || n.positionInMeasure() - bass.get(i - 1).positionInMeasure() < .018)) return;
                if (n.beamCount() >= 2) beamed++;
                slots.put(n, new Slot(beat + (i - first) * .25, .25));
                i++;
            }
            int chord = i, shared = 0;
            if (chord - first < 3 || chord - first > 4 || beamed == 0) return;
            while (i < bass.size() && Math.abs(bass.get(i).positionInMeasure() - x[beat + 1]) <= .015) {
                var n = bass.get(i++);
                for (int j = first; j < chord; j++) if (bass.get(j).staffStep() == n.staffStep()) shared++;
                slots.put(n, new Slot(beat + 1, 1));
            }
            if (shared < 2 || shared != i - chord) return;
        }
        if (i == bass.size()) result.putAll(slots);
    }

    private static boolean rising(java.util.List<ScoreNoteEvent> lane, int first, int count) {
        for (int i = first + 1; i < first + count; i++)
            if (lane.get(i).staffStep() != lane.get(i - 1).staffStep() + 1) return false;
        return true;
    }

    private static void denseEnding(java.util.List<ScoreNoteEvent> lane, int start, double dx,
            Map<ScoreNoteEvent, Slot> result) {
        int count = lane.size() - start;
        if (count < 12 || count > 32 || lane.get(lane.size() - 1).positionInMeasure() < .92) return;
        int pause = -1;
        for (int i = start + 1; i < lane.size(); i++) {
            var n = lane.get(i);
            double advance = (n.positionInMeasure() - lane.get(i - 1).positionInMeasure()) / dx;
            if (n.augmentationDots() != 0 || advance < .5 || advance > 2.4) return;
            // A missing column following a leap with a stepwise return.
            if (advance > 1.75 && i >= start + 2
                    && lane.get(i - 1).staffStep() - lane.get(i - 2).staffStep() >= 5
                    && lane.get(i - 1).staffStep() - n.staffStep() == 1) pause = i;
        }
        int slots = count + (pause < 0 ? 0 : 1);
        for (int i = start; i < lane.size(); i++) {
            int slot = i - start + (pause >= 0 && i >= pause ? 1 : 0);
            result.put(lane.get(i), new Slot(3 + slot / (double) slots, 1. / slots));
        }
    }

    private static void distribute(java.util.List<ScoreNoteEvent> lane, int first, int count, double onset,
            double span, Map<ScoreNoteEvent, Slot> result) {
        for (int i = 0; i < count; i++) result.put(lane.get(first + i), new Slot(onset + i * span / count, span / count));
    }

    // A quarter held into the next beam separates two rapid stepwise descents.
    // Require matching lead-in attacks, two distinct beam groups, and either
    // a read septuplet or quarter rests on the other staff at both entries.
    private static Map<ScoreNoteEvent, Slot> descendingTurns(ScorePageInterpretation score,
            Map<ScoreNoteEvent, Slot> result) {
        var candidates = new java.util.HashMap<Integer, ArrayList<ScoreNoteEvent>>();
        for (var n : score.notes())
            if (n.staffCount() == 2 && n.staffIndex() == 0 && n.tiedFromPrevious()
                    && n.positionInMeasure() >= .65 && n.positionInMeasure() <= .8 && n.beamCount() == 2)
                candidates.putIfAbsent(n.measureIndex(), new ArrayList<>());
        if (candidates.isEmpty()) return result == null ? Map.of() : result;
        for (var n : score.notes()) {
            var lane = candidates.get(n.measureIndex());
            if (lane != null && n.staffIndex() == 0) lane.add(n);
        }
        for (var lane : candidates.values()) {
            if (lane.size() != 16) continue;
            lane.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            var hold = lane.get(8);
            var end = lane.get(9);
            if (lane.get(0).positionInMeasure() > .1 || lane.get(15).positionInMeasure() < .9
                    || lane.get(1).staffStep() != lane.get(2).staffStep() || lane.get(1).beamCount() != 1
                    || hold.positionInMeasure() < .45 || hold.positionInMeasure() > .6 || hold.beamCount() != 0
                    || end.positionInMeasure() - hold.positionInMeasure() < .13
                    || !end.tiedFromPrevious() || end.staffStep() != hold.staffStep()
                    || !descent(lane, 2, 6) || !descent(lane, 9, 7)) continue;
            if (lane.stream().anyMatch(n -> n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.crossStaffBeam()
                    || (n.articulations() & NoteOrnament.GRACE) != 0
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0)) continue;
            boolean middle = false, closing = false;
            for (var r : score.rests()) {
                if (r.measureIndex() != hold.measureIndex() || r.staffIndex() != 1
                        || r.kind() != ScoreRestEvent.Kind.LITERAL || r.durationBeats() != 1) continue;
                middle |= Math.abs(r.positionInMeasure() - lane.get(2).positionInMeasure()) < .04;
                closing |= Math.abs(r.positionInMeasure() - end.positionInMeasure()) < .04;
            }
            if (end.tupletDivisor() != 7 && !(middle && closing)) continue;
            if (result == null) result = new IdentityHashMap<>();
            for (int i = 0; i < 2; i++) result.put(lane.get(i), new Slot(i * .5, .5));
            for (int i = 0; i < 6; i++) result.put(lane.get(i + 2), new Slot(1 + i / 6., 1 / 6.));
            result.put(hold, new Slot(2, 1));
            for (int i = 0; i < 7; i++) result.put(lane.get(i + 9), new Slot(3 + i / 7., 1 / 7.));
        }
        return result == null ? Map.of() : result;
    }

    private static boolean descent(java.util.List<ScoreNoteEvent> lane, int start, int length) {
        int strong = 0, changes = 0;
        for (int i = start; i < start + length; i++) {
            var n = lane.get(i);
            if (n.beamCount() < 1 || n.beamCount() > 3 || n.augmentationDots() > 1
                    || n.tupletDivisor() != lane.get(start).tupletDivisor()
                    || n.tupletDivisor() != 1 && n.tupletDivisor() != length) return false;
            if (n.beamCount() >= 2) strong++;
            if (i == start) continue;
            var prev = lane.get(i - 1);
            double dx = n.positionInMeasure() - prev.positionInMeasure();
            int drop = prev.staffStep() - n.staffStep();
            if (dx < .024 || dx > .08 || drop < 0 || drop > 1) return false;
            changes += drop;
        }
        return strong >= 3 && changes >= 2;
    }

    // A held dotted half sounding under three quarter attacks fixes the second beat.
    // Require simultaneous attacks on the other staff and the printed quarter pulse.
    private static Map<ScoreNoteEvent, Slot> sustainedVoice(ScorePageInterpretation score) {
        Map<ScoreNoteEvent, Slot> result = null;
        for (var hold : score.notes()) {
            if (hold.staffCount() != 2 || hold.staffIndex() != 1 || hold.augmentationDots() != 1
                    || hold.beamCount() != 0 || hold.unbeamedDurationBeats() != 2
                    || hold.positionInMeasure() < .16 || hold.positionInMeasure() > .55
                    || hold.crossStaffBeam() || hold.tupletDivisor() != 1) continue;
            var bar = new ArrayList<ScoreNoteEvent>();
            for (var n : score.notes()) if (n.measureIndex() == hold.measureIndex()) bar.add(n);
            bar.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            if (bar.stream().anyMatch(n -> n.staffCount() != 2 || n.crossStaffBeam() || n.tupletDivisor() != 1
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || (n.articulations() & NoteOrnament.GRACE) != 0)) continue;
            double anchor = hold.positionInMeasure();
            double step = (bar.get(bar.size() - 1).positionInMeasure() - anchor) / 2;
            if (step < .13 || step > .33) continue;
            var local = new IdentityHashMap<ScoreNoteEvent, Slot>();
            int[] hands = new int[4];
            int quarters = 0;
            boolean conflict = false;
            for (var n : bar) {
                double x = n.positionInMeasure();
                int beat = (int) Math.round((x - anchor) / step) + 1;
                if (x < anchor - .5 * step) {
                    if (n.staffIndex() == 0) continue;
                    if (x > .18 || n.unbeamedDurationBeats() != 1 || n.augmentationDots() != 0
                            || n.beamCount() != 0) conflict = true;
                    beat = 0;
                } else if (beat < 1 || beat > 3 || Math.abs(x - anchor - (beat - 1) * step) > .32 * step) {
                    conflict = true;
                    break;
                }
                hands[beat] |= 1 << n.staffIndex();
                if (n == hold) local.put(n, new Slot(1, 3));
                else if (n.beamCount() == 0 && n.augmentationDots() == 0 && n.unbeamedDurationBeats() == 1) {
                    quarters++;
                    local.put(n, new Slot(beat, 1));
                } else if (n.beamCount() == 0 && n.augmentationDots() == 0
                        && n.unbeamedDurationBeats() == 2 && beat == 1) local.put(n, new Slot(beat, 2));
                else if (beat != 3 || n.augmentationDots() != 0) conflict = true;
            }
            if (conflict || quarters < 5 || hands[0] != 2 || hands[1] != 3 || hands[2] != 3 || hands[3] != 3)
                continue;
            if (result == null) result = new IdentityHashMap<>();
            result.putAll(local);
        }
        return result;
    }

    // Match two successive broken chords resolving to stacks. An octave leap
    // and a repeated chord tone corroborate a lost beam in either arpeggio.
    private static Map<ScoreNoteEvent, Slot> brokenChords(ScorePageInterpretation score,
            Map<ScoreNoteEvent, Slot> result) {
        var bars = new java.util.HashMap<Integer, ArrayList<ScoreNoteEvent>>();
        for (var n : score.notes()) {
            if (n.staffCount() == 2 && n.staffIndex() == 1)
                bars.computeIfAbsent(n.measureIndex(), unused -> new ArrayList<>()).add(n);
        }
        for (var lane : bars.values()) {
            if (lane.size() < 10 || lane.size() > 18) continue;
            lane.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            var attacks = new ArrayList<ArrayList<ScoreNoteEvent>>();
            boolean conflict = false;
            for (var n : lane) {
                if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.tupletDivisor() != 1
                        || n.crossStaffBeam() || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || (n.articulations() & NoteOrnament.GRACE) != 0
                        || n.leadingRestBeats() > 0) {
                    conflict = true;
                    break;
                }
                if (attacks.isEmpty() || n.positionInMeasure() - attacks.get(attacks.size() - 1).get(0).positionInMeasure() > .012)
                    attacks.add(new ArrayList<>());
                attacks.get(attacks.size() - 1).add(n);
            }
            if (conflict || attacks.size() < 8 || attacks.size() > 10) continue;
            var local = new IdentityHashMap<ScoreNoteEvent, Slot>();
            int begin = 0;
            for (int half = 0; half < 2; half++) {
                int end = begin;
                while (end < attacks.size() && attacks.get(end).size() == 1) end++;
                if (end == attacks.size() || end - begin < 3 || end - begin > 4) break;
                var chord = attacks.get(end);
                var first = attacks.get(begin).get(0);
                var second = attacks.get(begin + 1).get(0);
                int third = attacks.get(begin + 2).get(0).staffStep();
                double x = first.positionInMeasure();
                double dx = (chord.get(0).positionInMeasure() - x) / 4;
                if (Math.abs(x - half * .5) > .17 || dx < .029 || dx > .12
                        || second.staffStep() - first.staffStep() != 7
                        || chord.stream().noneMatch(n -> n.staffStep() == third)
                        || chord.stream().noneMatch(n -> n.beamCount() == 0)) break;
                int beamed = 0, prior = first.staffStep() - 1;
                for (int i = begin; i < end; i++) {
                    var n = attacks.get(i).get(0);
                    if (n.tiedFromPrevious() || n.followingRestBeats() > 0 || n.staffStep() <= prior || n.staffStep() - prior > 8
                            || Math.abs(n.positionInMeasure() - x - (i - begin) * dx) > .52 * dx) break;
                    if (n.beamCount() >= 2) beamed++;
                    prior = n.staffStep();
                    local.put(n, new Slot(half * 2 + (i - begin) * .25, .25));
                }
                if (beamed < 1) break;
                for (var n : chord) local.put(n, new Slot(half * 2 + 1, 1));
                begin = end + 1;
            }
            if (begin != attacks.size() || local.size() != lane.size()) continue;
            if (result == null) result = new IdentityHashMap<>();
            var row = new ArrayList<ScoreNoteEvent>();
            int measure = lane.get(0).measureIndex();
            for (var n : score.notes()) if (n.measureIndex() == measure) row.add(n);
            var moving = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            GrandStaffPulseClock.sharedBeatAnchors(row, 4, moving, local);
            for (var entry : moving.entrySet())
                if (entry.getKey().staffIndex() == 0) local.put(entry.getKey(),
                        new Slot(entry.getValue().onset(), entry.getValue().duration()));
            result.putAll(local);
        }
        return result;
    }
}
