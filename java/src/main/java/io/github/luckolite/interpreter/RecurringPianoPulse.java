// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Recover a damaged beam clock from repeated figures and independent attacks in both hands.
 * Placements are conditional on the final bar length, including inherited meter. */
final class RecurringPianoPulse {
    private RecurringPianoPulse() {}

    private static final class Column extends ArrayList<ScoreNoteEvent> {
        float x() { return get(0).positionInMeasure(); }
        int hand() { return get(0).staffIndex(); }
        boolean sameChord(Column other) {
            if (size() != other.size()) return false;
            for (var n : this)
                if (other.stream().noneMatch(o -> o.staffStep() == n.staffStep())) return false;
            return true;
        }
        boolean quarter() {
            return stream().anyMatch(n -> n.beamCount() == 0 && n.unbeamedDurationBeats() == 1);
        }
        boolean singles() { return stream().allMatch(n -> n.beamCount() == 1); }
    }

    private static List<Column> columns(List<ScoreNoteEvent> notes, int hand) {
        return columns(notes, hand, false);
    }

    private static List<Column> columns(List<ScoreNoteEvent> notes, int hand, boolean paired) {
        return columns(notes, hand, paired, false);
    }

    private static List<Column> columns(List<ScoreNoteEvent> notes, int hand, boolean paired, boolean pedal) {
        List<Column> cols = new ArrayList<>();
        for (var n : notes) {
            if (hand >= 0 && n.staffIndex() != hand) continue;
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || ScoreNoteTiming.grace(n)
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.tupletDivisor() != 1
                    || !pedal && NoteOrnament.tremoloBeams(n.articulations()) != 0
                    || n.unbeamedDurationBeats() > (paired ? 2 : 1)
                    || paired && (n.crossStaffBeam() || n.augmentationDots() > 1)
                    || !paired && n.augmentationDots() > 0 && n.beamCount() < 2
                    && !(hand < 0 && n == notes.get(notes.size() - 1) && n.augmentationDots() == 1)) return List.of();
            if (cols.isEmpty() || n.positionInMeasure() - cols.get(cols.size() - 1).x() > .024f)
                cols.add(new Column());
            cols.get(cols.size() - 1).add(n);
        }
        return cols;
    }

    // Each lower octave anchors two beats. The intervening rest, quarter chord
    // and flagged reply independently close the same span as the upper pair.
    static void octaveReplies(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests, int beats,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        if (beats < 4 || beats % 2 != 0 || rests.size() != beats / 2 || notes.size() < beats * 5) return;
        for (var n : notes) if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1
                || NoteOrnament.tremoloBeams(n.articulations()) != 0 && n.stemDirection() != -1
                || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.leadingRestBeats() != 0
                || n.followingRestBeats() != 0 && (n.staffIndex() == 0 || n.followingRestBeats() != .5f)
                || out.containsKey(n)) return;
        var row = new ArrayList<>(notes);
        row.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        var upper = columns(row, 0, true);
        var lower = columns(row, 1, true, true);
        if (upper.size() != beats || lower.size() != 3 * beats / 2) return;
        boolean dotted = false;
        for (int p = 0; p < beats / 2; p++) {
            var longChord = upper.get(2 * p);
            var shortChord = upper.get(2 * p + 1);
            var octave = lower.get(3 * p);
            var inner = lower.get(3 * p + 1);
            var reply = lower.get(3 * p + 2);
            if (longChord.size() < 2 || !longChord.sameChord(upper.get(0)) || shortChord.size() < 2
                    || longChord.stream().anyMatch(n -> n.beamCount() != 0 || n.unbeamedDurationBeats() != 1)
                    || shortChord.stream().anyMatch(n -> n.beamCount() < 1 || n.beamCount() > 2 || n.augmentationDots() != 0)
                    || octave.size() != 2 || Math.abs(octave.get(0).staffStep() - octave.get(1).staffStep()) != 7
                    || octave.stream().noneMatch(n -> n.unbeamedDurationBeats() == 2)
                    || octave.stream().anyMatch(n -> n.stemDirection() != -1 || n.beamCount() != 0
                            || n.augmentationDots() != 0 || n.followingRestBeats() != 0)
                    || inner.stream().filter(n -> n.stemDirection() > 0).count() * 2 < inner.size()
                    || inner.size() < 2 || inner.stream().filter(n -> n.unbeamedDurationBeats() == 1).count() * 2 <= inner.size()
                    || inner.stream().anyMatch(n -> n.unbeamedDurationBeats() > 1 || n.beamCount() > 1
                            || n.augmentationDots() != 0 || n.followingRestBeats() != 0)
                    || reply.stream().noneMatch(n -> n.stemDirection() > 0)
                    || reply.size() < 2 || !reply.singles() || reply.stream().anyMatch(n -> n.augmentationDots() != 0)
                    || Math.abs(longChord.x() - octave.x()) > .024f || Math.abs(shortChord.x() - reply.x()) > .024f)
                return;
            if (longChord.stream().filter(n -> n.augmentationDots() == 1).count() >= 2 && shortChord.singles())
                dotted = true;
            float start = octave.x(), span = reply.x() - start;
            if (span < .75f / beats || span > 1.85f / beats || inner.x() < start + .19f * span
                    || inner.x() > start + .56f * span || Math.abs(start - 2f * p / beats) > .55f / beats
                    || rests.stream().noneMatch(r -> r.staffIndex() == 1 && r.staffCount() == 2
                    && r.durationBeats() == .5 && !r.isFullMeasure() && Math.abs(r.positionInMeasure() - start) < .025))
                return;
        }
        if (!dotted) return;
        for (int p = 0; p < beats / 2; p++) {
            assign(upper.get(2 * p), 2 * p, 1.5, beats, out);
            assign(upper.get(2 * p + 1), 2 * p + 1.5, .5, beats, out);
            assign(lower.get(3 * p), 2 * p, 2, beats, out);
            assign(lower.get(3 * p + 1), 2 * p + .5, 1, beats, out);
            assign(lower.get(3 * p + 2), 2 * p + 1.5, .5, beats, out);
        }
    }


    private static boolean regular(List<Column> cols, int count) {
        if (cols.size() != count) return false;
        float width = cols.get(count - 1).x() - cols.get(0).x();
        if (width < .48f || cols.get(0).x() > .29f || cols.get(count - 1).x() < .65f) return false;
        for (int i = 1; i < count; i++) {
            float ratio = (cols.get(i).x() - cols.get(i - 1).x()) * (count - 1) / width;
            if (ratio < (count == 9 ? .42f : .60f) || ratio > 1.55f) return false;
        }
        return true;
    }

    private enum Figure { WALTZ, BROKEN, OSTINATO, MIXED, SPLIT }
    private record Plan(Figure figure, List<Column> cols, List<Column> chords) {}

    private static Plan identify(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests) {
        var bass = columns(row, 1);
        var upper = columns(row, 0);
        if (rests.stream().noneMatch(r -> r.staffIndex() == 1)) {
            if (regular(bass, 3) && bass.get(0).size() == 1 && bass.get(0).quarter()
                    && bass.get(1).size() >= 2 && bass.get(1).sameChord(bass.get(2))
                    && (bass.get(1).quarter() || bass.get(2).quarter()))
                return new Plan(Figure.WALTZ, bass, List.of());
            // A missing initial attack may leave just the three answering chords.
            // Require an identical complete neighbor before using their offset.
            if (bass.size() == 3 && bass.get(0).x() > .32f && bass.get(2).x() > .73f
                    && bass.get(0).size() >= 2 && bass.get(0).sameChord(bass.get(2))
                    && bass.get(1).x() - bass.get(0).x() > .11f && bass.get(2).x() - bass.get(1).x() > .11f
                    && bass.stream().anyMatch(Column::singles))
                return new Plan(Figure.BROKEN, bass, List.of());
            if (regular(bass, 4) && bass.get(0).size() == 1 && bass.get(1).size() >= 2
                    && bass.get(1).sameChord(bass.get(3)) && bass.get(2).size() == bass.get(1).size()
                    && bass.stream().anyMatch(Column::singles)) {
                boolean paired = regular(upper, 2) && upper.get(0).quarter() && upper.get(1).quarter()
                        && upper.get(0).size() >= 2 && upper.get(1).size() >= 2
                        && Math.abs(upper.get(0).x() - bass.get(0).x()) < .055f
                        && Math.abs(upper.get(1).x() - bass.get(2).x()) < .055f;
                return new Plan(Figure.BROKEN, bass, paired ? upper : List.of());
            }
            if (regular(bass, 8) && bass.stream().filter(c -> c.get(0).beamCount() >= 2).count() >= 3
                    && bass.get(0).sameChord(bass.get(2)) && bass.get(4).sameChord(bass.get(6))
                    && bass.get(1).size() == bass.get(5).size())
                return new Plan(Figure.OSTINATO, bass, List.of());
        }
        // Two groups of three between matching outer bass anchors. The
        // remaining quarter chord can precede or follow the moving voice.
        if (regular(upper, 7) && bass.size() == 2 && bass.get(0).quarter() && bass.get(1).quarter()
                && Math.abs(bass.get(0).x() - upper.get(0).x()) < .035f
                && rests.stream().noneMatch(r -> r.staffIndex() == 0)) {
            int chord = upper.get(0).quarter() ? 0 : 6;
            if (!upper.get(chord).quarter() || upper.get(chord).size() < 2
                    || Math.abs(bass.get(1).x() - upper.get(chord == 0 ? 4 : 6).x()) > .035f) return null;
            int eighths = 0;
            for (int i = 0; i < 7; i++) if (i != chord) {
                if (upper.get(i).size() != 1 || upper.get(i).quarter()) return null;
                if (upper.get(i).singles()) eighths++;
            }
            if (eighths >= 5) return new Plan(Figure.MIXED, upper, bass);
        }
        // Recurring groups of three eighth-note columns spread over two
        // staves. A doubled downbeat may carry an independent bass eighth.
        var all = columns(row, -1);
        if (all.size() == 10 && all.get(0).quarter() && all.get(0).size() == 1
                && all.get(0).hand() == 1 && all.get(1).size() == 2
                && all.get(1).x() - all.get(0).x() < .065f) all = all.subList(1, 10);
        if (regular(all, 9) && all.stream().allMatch(Column::singles)
                && Math.abs(all.get(6).x() - 2 * all.get(3).x() + all.get(0).x()) < .08f) {
            for (int i = 0; i < 9; i++) {
                var col = all.get(i);
                if (col.size() > 2 || i % 3 != 0 && (col.size() > 1 || col.hand() != 0)
                        || i < 6 && i % 3 == 0 && col.hand() != 1) return null;
            }
            return new Plan(Figure.SPLIT, all, List.of());
        }
        return null;
    }

    // A run of parallel dyads in triple meter alternates with a dotted
    // rearticulation. The other hand independently locates the downbeat.
    private enum Pattern { DOTTED, EIGHTHS, TRIPLET }
    private record Pair(Pattern pattern, List<Column> upper, List<Column> bass) {}

    private static Pair paired(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests) {
        if (row.size() < 11 || row.size() > 16 || rests.size() > 1) return null;
        var top = columns(row, 0, true);
        var low = columns(row, 1, true);
        if (top.size() == 4 && rests.isEmpty() && tripletAnswer(top, low))
            return new Pair(Pattern.TRIPLET, top, low);
        if (low.isEmpty() || top.size() < 4 || top.size() > 5) return null;
        for (var c : top) for (var n : c)
            if (n.followingRestBeats() > 0 || n.leadingRestBeats() > 0 && c != top.get(0)) return null;
        for (var c : top)
            if (c.size() != 2 || Math.abs(c.get(0).staffStep() - c.get(1).staffStep()) < 2
                    || c.stream().anyMatch(n -> n.unbeamedDurationBeats() > 1)) return null;
        var opening = low.get(0);
        if (top.size() == 4 && rests.isEmpty()) {
            if (Math.abs(opening.x() - top.get(0).x()) > .04f || !top.get(0).quarter()
                    || !top.get(0).sameChord(top.get(1)) || !top.get(1).sameChord(top.get(2))
                    || top.get(1).stream().anyMatch(n -> n.augmentationDots() != 1)
                    || top.get(1).stream().noneMatch(n -> n.beamCount() == 1)
                    || top.get(2).stream().anyMatch(n -> n.beamCount() < 2 || n.augmentationDots() > 0)
                    || !top.get(3).quarter() || top.get(3).x() < .7f
                    || top.get(2).x() - top.get(1).x() <= top.get(3).x() - top.get(2).x()) return null;
            return new Pair(Pattern.DOTTED, top, low);
        }
        if (top.size() != 5 || rests.size() != 1 || !regular(top, 5)) return null;
        var rest = rests.get(0);
        if (rest.staffIndex() != 0 || rest.durationBeats() != .5 || rest.isFullMeasure()
                || Math.abs(rest.positionInMeasure() - opening.x()) > .035f
                || rest.positionInMeasure() + .08f > top.get(0).x()
                || !top.get(0).sameChord(top.get(2))) return null;
        int clean = 0;
        for (var c : top) {
            if (c.stream().allMatch(n -> n.augmentationDots() > 0)) return null;
            if (c.singles()) clean++;
            else if (c.stream().noneMatch(n -> n.beamCount() == 1)
                    && c.stream().anyMatch(n -> n.beamCount() != 2)) return null;
        }
        return clean >= 2 ? new Pair(Pattern.EIGHTHS, top, low) : null;
    }

    // A quarter chord begins with the ascending triplet and ends on the
    // third of the four following sixteenths. Verify both anchors.
    private static boolean tripletAnswer(List<Column> top, List<Column> low) {
        if ((low.size() != 7 && low.size() != 8) || top.get(0).size() != 2 || top.get(1).size() != 1
                || top.get(2).size() != 2 || !top.get(2).quarter() || top.get(3).size() != 1
                || !top.get(3).singles()) return false;
        int start = low.size() - 7;
        if (Math.abs(low.get(start).x() - top.get(2).x()) > .05f
                || Math.abs(low.get(start + 5).x() - top.get(3).x()) > .04f
                || low.get(start).x() < .24f || low.get(start + 6).x() < .85f) return false;
        for (int i = start; i < low.size(); i++) {
            var n = low.get(i).get(0);
            if (low.get(i).size() != 1 || n.beamCount() < 1 || n.beamCount() > 2
                    || i >= start + 3 && n.beamCount() != 2) return false;
            if (i == start) continue;
            float gap = low.get(i).x() - low.get(i - 1).x();
            if (gap < .055f || gap > .15f || i < start + 5
                    && n.staffStep() - low.get(i - 1).get(0).staffStep() != 1) return false;
        }
        return true;
    }

    private static void assign(Column chord, double beat, double duration, int span,
                               Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        for (var n : chord) out.putIfAbsent(n, new GrandStaffPulseClock.Placement(beat, duration, span));
    }

    private static void placePair(Pair pair, Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        var top = pair.upper;
        var low = pair.bass;
        if (pair.pattern == Pattern.TRIPLET) {
            int start = low.size() - 7;
            for (int i = 0; i < 3; i++) assign(low.get(start + i), .5 + i / 6.0, 1.0 / 6, 2, out);
            for (int i = 0; i < 4; i++) assign(low.get(start + 3 + i), 1 + i * .25, .25, 2, out);
            return;
        }
        boolean dotted = pair.pattern == Pattern.DOTTED;
        if (dotted) {
            assign(top.get(0), 0, 1, 3, out);
            assign(top.get(1), 1, .75, 3, out);
            assign(top.get(2), 1.75, .25, 3, out);
            assign(top.get(3), 2, 1, 3, out);
        } else {
            for (int i = 0; i < 5; i++) assign(top.get(i), .5 + .5 * i, .5, 3, out);
        }
        // An octave bass followed by a held inner voice and a moving
        // quarter voice. Keep the two durations on coincident heads.
        var first = low.get(0);
        if (first.size() != 2 || Math.abs(first.get(0).staffStep() - first.get(1).staffStep()) != 7
                || low.size() < 3 || low.size() > 5) return;
        float second = top.get(1).x(), third = top.get(3).x();
        var last = low.get(low.size() - 1);
        if (Math.abs(last.x() - third) > .05f || last.size() != 1) return;
        int middle = 0;
        for (int i = 1; i < low.size() - 1; i++) {
            var c = low.get(i);
            if (Math.abs(c.x() - second) > .11f) return;
            middle += c.size();
        }
        if (middle < 2 || middle > 3) return;
        for (var c : low) for (var n : c)
            if (n.augmentationDots() > 0 || n.beamCount() > 1 || n.leadingRestBeats() != 0
                    || n.followingRestBeats() != 0) return;
        assign(first, 0, 1, 3, out);
        assign(last, 2, 1, 3, out);
        for (int i = 1; i < low.size() - 1; i++) {
            var chord = low.get(i);
            boolean held = chord.size() == 2 && chord.stream().anyMatch(n -> n.unbeamedDurationBeats() == 2);
            for (var n : chord) {
                boolean sustain = n.unbeamedDurationBeats() == 2 || held && n.stemDirection() == 0;
                out.putIfAbsent(n, new GrandStaffPulseClock.Placement(1, sustain ? 2 : 1, 3));
            }
        }
    }

    // A complete sixteenth-note hand can anchor the other hand up to
    // a crowded ending. Do not redistribute or discard the ambiguous heads.
    private static void alignedSixteenths(List<ScoreNoteEvent> row,
                                          Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        var a = new ArrayList<ScoreNoteEvent>();
        var b = new ArrayList<ScoreNoteEvent>();
        for (var n : row) {
            if (n.crossStaffBeam() || n.augmentationDots() > 0 || n.tupletDivisor() != 1
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || ScoreNoteTiming.grace(n)
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.beamCount() < 1 || n.beamCount() > 2
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0) return;
            (n.staffIndex() == 0 ? a : b).add(n);
        }
        var guide = a.size() == 8 ? a : b;
        var target = guide == a ? b : a;
        if (guide.size() != 8 || target.size() < 9 || target.size() > 11) return;
        int doubles = 0;
        for (int i = 0; i < 8; i++) {
            var anchor = guide.get(i);
            if (anchor.beamCount() != 2) return;
            if (i > 0) {
                float gap = anchor.positionInMeasure() - guide.get(i - 1).positionInMeasure();
                if (gap < .075f || gap > .16f) return;
            }
            if (i == 7) break;
            if (Math.abs(target.get(i).positionInMeasure() - anchor.positionInMeasure()) > .035f) return;
            if (target.get(i).beamCount() == 2) doubles++;
        }
        float ending = target.get(7).positionInMeasure();
        if (doubles < 5 || ending < .87f || ending - guide.get(6).positionInMeasure() < .05f) return;
        for (int i = 0; i < 7; i++)
            out.putIfAbsent(target.get(i), new GrandStaffPulseClock.Placement(i * .25, .25, 2));
    }

    private static boolean supports(Plan plan, Plan neighbor) {
        if (neighbor == null || neighbor.figure != plan.figure) return false;
        if (plan.figure != Figure.BROKEN) return true;
        if (neighbor.cols.size() != 4) return false;
        return plan.cols.size() == 4 || plan.cols.get(0).sameChord(neighbor.cols.get(1))
                && plan.cols.get(1).sameChord(neighbor.cols.get(2));
    }

    // A quarter pulse on one staff and a line displaced by an eighth on
    // the other fill the bar if the last offbeat closes with an eighth.
    private static List<Column> alternatingQuarters(List<ScoreNoteEvent> row) {
        var attacks = new ArrayList<Column>();
        for (var n : row) {
            if (ScoreNoteTiming.grace(n)) continue;
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.tupletDivisor() != 1 || n.crossStaffBeam() || n.augmentationDots() != 0
                    || n.beamCount() > 1 || NoteOrnament.tremoloBeams(n.articulations()) != 0) return List.of();
            if (attacks.isEmpty() || n.staffIndex() != attacks.get(attacks.size() - 1).hand()
                    || n.positionInMeasure() - attacks.get(attacks.size() - 1).x() > .05f)
                attacks.add(new Column());
            attacks.get(attacks.size() - 1).add(n);
        }
        int count = attacks.size();
        if (count < 6 || count > 12 || count % 2 != 0 || !attacks.get(count - 1).singles()
                || attacks.get(count - 1).x() < .8f || attacks.get(0).x() > .3f) return List.of();
        double step = (attacks.get(count - 1).x() - attacks.get(0).x()) / (count - 1);
        for (int i = 0; i < count; i++) {
            var col = attacks.get(i);
            if (i != count - 1 && !col.quarter()) return List.of();
            if (i > 0) {
                var previous = attacks.get(i - 1);
                double gap = col.x() - previous.x();
                if (previous.hand() == col.hand() || gap < .38 * step || gap > 1.85 * step) return List.of();
            }
        }
        return attacks;
    }

    private static void placeAlternating(List<List<Column>> figures,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        record Pattern(int span, int firstStaff) {}
        var counts = new HashMap<Pattern, Integer>();
        var held = new java.util.HashSet<Pattern>();
        for (var cols : figures) {
            int span = cols.size() / 2;
            var pattern = new Pattern(span, cols.get(0).hand());
            counts.merge(pattern, 1, Integer::sum);
            if (cols.get(0).stream().anyMatch(n -> n.stemDirection() == 0 && n.unbeamedDurationBeats() == span))
                held.add(pattern);
        }
        for (var cols : figures) {
            int span = cols.size() / 2;
            var pattern = new Pattern(span, cols.get(0).hand());
            if (counts.get(pattern) < 2) continue;
            for (int i = 0; i < cols.size(); i++) {
                for (var note : cols.get(i)) {
                    double duration = i == cols.size() - 1 ? .5 : 1;
                    if (i == 0 && note.stemDirection() == 0 && note.unbeamedDurationBeats() >= 2)
                        duration = held.contains(pattern) ? span : note.unbeamedDurationBeats();
                    out.putIfAbsent(note, new GrandStaffPulseClock.Placement(i * .5, duration, span));
                }
            }
        }
    }

    // A dense chord can split into two near-simultaneous columns. Require four
    // independent quarter anchors and eight regular beamed chords before merging.
    // A dense tied chord may split horizontally into several stem groups.
    // Reconcile its duration only when the last release and rest close the bar.
    private static void sustainedChords(List<ScoreNoteEvent> row, ScoreRestEvent rest,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        if (rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.durationBeats() != .5
                || rest.positionInMeasure() < .8) return;
        var chords = new ArrayList<Column>();
        for (var n : row) if (n.staffIndex() == rest.staffIndex()) {
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam() || n.augmentationDots() != 0
                    || n.tupletDivisor() != 1 || n.leadingRestBeats() != 0 || n.beamCount() > 2
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || ScoreNoteTiming.grace(n)
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0 || out.containsKey(n)) return;
            if (chords.isEmpty() || n.positionInMeasure() - chords.get(chords.size() - 1).x() > .045)
                chords.add(new Column());
            var chord = chords.get(chords.size() - 1);
            if (chord.stream().anyMatch(q -> q.staffStep() == n.staffStep())) return;
            chord.add(n);
        }
        if (chords.size() != 3 || chords.stream().anyMatch(c -> c.size() < 3)) return;
        var start = chords.get(0);
        var held = chords.get(1);
        var tail = chords.get(2);
        if (start.x() > .23 || held.x() < .3 || held.x() > .56 || tail.x() < .68
                || tail.x() + .06 > rest.positionInMeasure() || !start.quarter()
                || held.stream().filter(n -> n.unbeamedDurationBeats() == 2).count() < 2
                || tail.stream().filter(n -> n.beamCount() == 1).count() <= tail.size() / 2
                || tail.stream().anyMatch(n -> n.followingRestBeats() != .5)
                || tail.stream().filter(n -> n.tiedFromPrevious() && held.stream().anyMatch(
                        q -> n.staffStep() == q.staffStep())).count() < 2) return;
        assign(start, 0, 1, 4, out);
        assign(held, 1, 2, 4, out);
        assign(tail, 3, .5, 4, out);
    }

    // Each printed eighth rest delimits one offbeat chord. A displaced
    // chord member may own the leading rest while its siblings own the next.
    private static void alternatingRests(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests,
            int hand, Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        var starts = new ArrayList<Float>();
        for (var r : rests) if (r.staffIndex() == hand) {
            if (r.kind() != ScoreRestEvent.Kind.LITERAL || r.durationBeats() != .5) return;
            starts.add(r.positionInMeasure());
        }
        int beats = starts.size();
        if (beats < 3 || beats > 6) return;
        starts.sort(Float::compare);
        var chords = columns(row, hand);
        if (chords.size() != beats) return;
        for (int i = 0; i < beats; i++) {
            var chord = chords.get(i);
            if (chord.size() < 2 || !chord.singles() || starts.get(i) + .12 / beats >= chord.x()
                    || i > 0 && starts.get(i) - chords.get(i - 1).x() < .18 / beats) return;
            for (var n : chord) {
                if (n.tiedFromPrevious() || n.crossStaffBeam() || n.augmentationDots() != 0
                        || n.leadingRestBeats() != 0 && (i != 0 || n.leadingRestBeats() != .5)
                        || n.followingRestBeats() != 0 && (i == beats - 1 || n.followingRestBeats() != .5)
                        || chord.stream().anyMatch(q -> q != n && q.staffStep() == n.staffStep())) return;
                var old = out.get(n);
                if (old != null && (old.onset() != i + .5 || old.duration() != .5)) return;
            }
        }
        for (int i = 0; i < beats; i++) assign(chords.get(i), i + .5, .5, beats, out);
    }

    private static void eighthChords(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        if (rests.size() > 1) return;
        for (var n : row) if (n.crossStaffBeam() || n.augmentationDots() != 0 || n.tupletDivisor() != 1
                || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0 || n.tiedFromPrevious()
                || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                || ScoreNoteTiming.grace(n) || NoteOrnament.tremoloBeams(n.articulations()) != 0) return;
        var chords = new ArrayList<Column>();
        var anchors = new ArrayList<Column>();
        for (var n : row) {
            var cols = n.beamCount() == 1 ? chords : anchors;
            if (cols == anchors && (n.beamCount() != 0 || n.unbeamedDurationBeats() != 1)) return;
            if (cols.isEmpty() || n.positionInMeasure() - cols.get(cols.size() - 1).x() > .035)
                cols.add(new Column());
            var c = cols.get(cols.size() - 1);
            if (!c.isEmpty() && c.hand() != n.staffIndex() || c.stream().anyMatch(q -> q.staffStep() == n.staffStep())) return;
            c.add(n);
        }
        if (!regular(chords, 8) || !regular(anchors, 4)) return;
        int hand = chords.get(0).hand(), pairs = 0;
        for (var r : rests) if (r.staffIndex() != hand || r.kind() != ScoreRestEvent.Kind.LITERAL
                || Math.abs(r.positionInMeasure() - chords.get(0).x()) > .035) return;
        for (int i = 0; i < 4; i++) {
            var a = anchors.get(i);
            var c = chords.get(i * 2);
            var d = chords.get(i * 2 + 1);
            if (a.hand() == hand || c.hand() != hand || d.hand() != hand || c.size() < 2 || d.size() < 2
                    || Math.abs(a.x() - c.x()) > .025) return;
            if (c.sameChord(d)) pairs++;
        }
        if (pairs < 3) return;
        for (int i = 0; i < 8; i++) for (var n : chords.get(i)) {
            var old = out.get(n);
            if (old != null && (old.onset() != i * .5 || old.duration() != .5)) return;
        }
        for (int i = 0; i < 8; i++) {
            var placement = new GrandStaffPulseClock.Placement(i * .5, .5, 4);
            for (var n : chords.get(i)) out.put(n, placement);
        }
    }



    // Five mirrored dyads after each silent subdivision. A separate short
    // bass chord and its following eighth rest anchor every beat.
    private static void offbeatSixths(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        if (rests.size() < 2 || rests.size() > 12) return;
        int hand = -1;
        var midpoints = new ArrayList<Float>();
        for (var r : rests) {
            if (r.kind() != ScoreRestEvent.Kind.LITERAL) return;
            if (r.durationBeats() == .25) continue;
            if (hand < 0) hand = r.staffIndex();
            if (r.staffIndex() != hand || r.durationBeats() != .5) return;
            midpoints.add(r.positionInMeasure());
        }
        int beats = midpoints.size();
        if (beats < 2 || beats > 6) return;
        midpoints.sort(Float::compare);
        var bass = new ArrayList<Column>();
        var moving = new ArrayList<Column>();
        for (var n : row) {
            if (ScoreNoteTiming.grace(n)) continue;
            if (n.crossStaffBeam() || n.augmentationDots() != 0 || n.tiedFromPrevious()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0) return;
            if (n.beamCount() == 0) continue;
            var cols = n.staffIndex() == hand ? bass : moving;
            if (cols.isEmpty() || n.positionInMeasure() - cols.get(cols.size() - 1).x() > .005)
                cols.add(new Column());
            cols.get(cols.size() - 1).add(n);
        }
        moving.removeIf(c -> c.size() == 1 && c.get(0).tupletDivisor() == 1);
        if (bass.size() != beats || moving.size() != 5 * beats) return;
        // A rest in the moving hand can mark the omitted first subdivision.
        // It must coincide with an independent attack in the opposite hand.
        for (var r : rests) if (r.durationBeats() == .25 && (r.staffIndex() == hand
                || bass.stream().noneMatch(c -> Math.abs(c.x() - r.positionInMeasure()) < .025))) return;
        for (int beat = 0; beat < beats; beat++) {
            var anchor = bass.get(beat);
            var run = moving.subList(beat * 5, beat * 5 + 5);
            if (anchor.size() < 2 || !anchor.singles() || !anchor.sameChord(bass.get(0))
                    || anchor.x() >= run.get(0).x() || beat > 0 && anchor.x() <= moving.get(beat * 5 - 1).x()
                    || Math.abs(run.get(2).x() - midpoints.get(beat)) > .025
                    || !run.get(0).sameChord(run.get(4)) || !run.get(1).sameChord(run.get(3))) return;
            int triples = 0;
            for (int i = 0; i < 5; i++) {
                var c = run.get(i);
                if (c.size() != 2 || c.get(0).staffStep() == c.get(1).staffStep()) return;
                if (i > 0) {
                    double step = (c.x() - run.get(i - 1).x()) * beats;
                    if (step < .075 || step > .24) return;
                }
                for (var n : c) {
                    if (n.beamCount() == 2 && n.tupletDivisor() == 3) triples++;
                    else if (n.beamCount() != 1 || n.tupletDivisor() != 1 || i != 0 && i != 4) return;
                }
            }
            if (triples < 8) return;
        }
        for (int i = 0; i < moving.size(); i++) {
            var p = new GrandStaffPulseClock.Placement(i / 5 + (i % 5 + 1) / 6.0, 1.0 / 6, beats);
            for (var n : moving.get(i)) out.putIfAbsent(n, p);
        }
    }

    // A dotted quarter plus three sixteenth triplets fills two beats.
    // Require the complete pattern twice, with at least one intact tuplet.
    private static void dottedTripletReplies(List<ScoreNoteEvent> row, int hand,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        var cols = new ArrayList<Column>();
        for (var n : row) if (n.staffIndex() == hand) {
            if (n.crossStaffBeam() || n.tiedFromPrevious() || n.followingRestBeats() != 0 || n.leadingRestBeats() != 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || ScoreNoteTiming.grace(n) || NoteOrnament.tremoloBeams(n.articulations()) != 0) return;
            if (cols.isEmpty() || n.positionInMeasure() - cols.get(cols.size() - 1).x() > .025f) cols.add(new Column());
            cols.get(cols.size() - 1).add(n);
        }
        if (cols.size() != 8 || cols.get(0).x() > .2 || Math.abs(cols.get(4).x() - .5) > .12
                || cols.get(7).x() < .82) return;
        int intact = 0, missing = 0;
        for (int base : new int[]{0, 4}) {
            var dotted = cols.get(base);
            if (dotted.size() < 2 || dotted.stream().anyMatch(n -> n.augmentationDots() > 1
                    || n.tupletDivisor() != 1 || n.beamCount() == 0 && n.unbeamedDurationBeats() != 1)) return;
            for (var n : dotted) if (n.augmentationDots() == 0) {
                if (++missing > 1 || n.stemDirection() == 0 || n.beamCount() != 0
                        || dotted.stream().noneMatch(o -> o.staffStep() > n.staffStep())
                        || dotted.stream().noneMatch(o -> o.staffStep() < n.staffStep())
                        || dotted.stream().anyMatch(o -> o.stemDirection() * n.stemDirection() < 0)) return;
            }
            var first = cols.get(base + 1);
            if (first.x() - dotted.x() < .13 || !first.sameChord(cols.get(base + 3))
                    || !first.sameChord(cols.get(1))) return;
            boolean marked = first.get(0).tupletDivisor() == 3;
            if (marked) intact++;
            for (int j = 1; j <= 3; j++) {
                var c = cols.get(base + j);
                if (c.size() < 2 || c.size() > 5) return;
                if (j > 1) {
                    double dx = c.x() - cols.get(base + j - 1).x();
                    if (dx < .04 || dx > .13) return;
                }
                for (var n : c) if (n.beamCount() != 2 || n.augmentationDots() != 0
                        || n.tupletDivisor() != (marked ? 3 : 1)
                        || n.tupletNormalNotes() != (marked ? 2 : 1)) return;
            }
        }
        if (intact == 0) return;
        for (int i = 0; i < 8; i++) {
            int j = i % 4;
            double onset = 2 * (i / 4) + (j == 0 ? 0 : 1.5 + (j - 1) / 6.0);
            var slot = new GrandStaffPulseClock.Placement(onset, j == 0 ? 1.5 : 1.0 / 6, 4);
            for (var n : cols.get(i)) out.putIfAbsent(n, slot);
        }
    }

    // A terminal sixteenth rest in one hand anchors the dotted pair in the other.
    private static void dottedClose(List<ScoreNoteEvent> row, ScoreRestEvent rest,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        if (rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.durationBeats() != .25
                || rest.staffCount() != 2 || rest.positionInMeasure() < .70f) return;
        var anchor = columns(row, rest.staffIndex(), true);
        int span = anchor.size();
        if (span < 2 || span > 4) return;
        var reply = columns(row, 1 - rest.staffIndex(), true);
        if (reply.size() != span + 1) return;
        for (var n : row)
            if (n.tiedFromPrevious() || n.leadingRestBeats() != 0 || out.containsKey(n)) return;
        for (int i = 0; i < span; i++) {
            var a = anchor.get(i);
            var b = reply.get(i);
            if (Math.abs(a.x() - b.x()) > .024f) return;
            if (i == span - 1) break;
            for (var col : List.of(a, b))
                for (var n : col)
                    if (n.unbeamedDurationBeats() != 1 || n.beamCount() != 0
                            || n.augmentationDots() != 0 || n.followingRestBeats() != 0) return;
        }
        var dotted = anchor.get(span - 1);
        var start = reply.get(span - 1);
        var end = reply.get(span);
        if (Math.abs(end.x() - rest.positionInMeasure()) > .024f || end.x() - start.x() < .08f
                || dotted.size() < 2 || start.size() < 2 || end.size() < 2
                || !dotted.singles() || !start.singles() || !end.singles()) return;
        for (var n : dotted)
            if (n.augmentationDots() != 1 || n.followingRestBeats() != .25) return;
        for (var col : List.of(start, end))
            for (var n : col)
                if (n.augmentationDots() != 0 || n.followingRestBeats() != 0) return;
        assign(start, span - 1, .75, span, out);
        assign(end, span - .25, .25, span, out);
    }

    // Matched rests and chord positions give a duration witness from the
    // opposite hand. A missing beam or false dot may lengthen one hand,
    // but only borrow shorter values when they exactly close the other.
    private static void parallelChords(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        var a = rests.get(0);
        var b = rests.get(1);
        if (a.staffCount() != 2 || b.staffCount() != 2 || a.staffIndex() == b.staffIndex()
                || a.isFullMeasure() || b.isFullMeasure() || a.durationBeats() != b.durationBeats()
                || Math.abs(a.positionInMeasure() - b.positionInMeasure()) > .025f
                || row.stream().noneMatch(n -> n.beamCount() >= 3)) return;
        var upper = columns(row, 0, true);
        var lower = columns(row, 1, true);
        if (upper.size() < 3 || upper.size() != lower.size() || upper.get(0).x() > .25f) return;
        double[] span = {a.durationBeats(), a.durationBeats()};
        var parts = List.of(upper, lower);
        int longer = -1;
        for (int i = 0; i < upper.size(); i++) {
            if (Math.abs(upper.get(i).x() - lower.get(i).x()) > .025f) return;
            for (int hand = 0; hand < 2; hand++) {
                var chord = parts.get(hand).get(i);
                if (chord.size() < 2 || Math.abs(chord.x() - a.positionInMeasure()) < .04f) return;
                var first = chord.get(0);
                double length = ScoreNoteTiming.writtenDurationBeats(first);
                int stem = 0;
                for (var n : chord) {
                    if (ScoreNoteTiming.writtenDurationBeats(n) != length || n.tiedFromPrevious()
                            || n.leadingRestBeats() != 0 || out.containsKey(n)) return;
                    if (n.stemDirection() != 0) {
                        if (stem != 0 && stem != n.stemDirection()) return;
                        stem = n.stemDirection();
                    }
                    if (n.followingRestBeats() > 0 && (n.followingRestBeats() != a.durationBeats()
                            || a.positionInMeasure() < chord.x()
                            || i + 1 < upper.size() && upper.get(i + 1).x() < a.positionInMeasure())) return;
                }
                span[hand] += length;
            }
            double difference = ScoreNoteTiming.writtenDurationBeats(upper.get(i).get(0))
                    - ScoreNoteTiming.writtenDurationBeats(lower.get(i).get(0));
            if (difference == 0) continue;
            int hand = difference > 0 ? 0 : 1;
            if (longer >= 0 && longer != hand || Math.abs(difference) != .125) return;
            longer = hand;
        }
        if (longer < 0 || Math.min(span[0], span[1]) != 2) return;
        double beat = 0;
        boolean pending = true;
        for (int i = 0; i < upper.size(); i++) {
            var chord = parts.get(1 - longer).get(i);
            if (pending && a.positionInMeasure() < chord.x()) {
                beat += a.durationBeats();
                pending = false;
            }
            double duration = ScoreNoteTiming.writtenDurationBeats(chord.get(0));
            assign(parts.get(longer).get(i), beat, duration, 2, out);
            beat += duration;
        }
    }

    // A held voice can outlast the moving notes on its staff. Use the other
    // hand's complete eighths as anchors only when each stem direction forms
    // an uninterrupted voice from its entry through the end of the bar.
    private static void movingVoices(List<ScoreNoteEvent> row,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        if (row.stream().noneMatch(n -> n.beamCount() == 2)
                || row.stream().noneMatch(n -> n.beamCount() == 0)
                || row.stream().anyMatch(n -> n.crossStaffBeam() || n.augmentationDots() > 0
                || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0 || n.beamCount() > 2)) return;
        var a = columns(row, 0);
        var b = columns(row, 1);
        if (a.isEmpty() || b.isEmpty()) return;
        var guide = a.stream().allMatch(Column::singles) ? a : b;
        var voices = guide == a ? b : a;
        int beats = guide.size() / 2;
        if (beats < 2 || beats > 4 || !regular(guide, beats * 2)
                || !guide.stream().allMatch(Column::singles)) return;
        for (int j = 0; j < guide.size(); j++) for (var n : guide.get(j)) {
            var prior = out.get(n);
            if (prior != null && (prior.onset() != j * .5 || prior.duration() != .5 || prior.span() != beats)) return;
        }
        int[] next = {beats * 4, beats * 4};
        int previous = next[0];
        boolean divided = false, held = false;
        var plan = new java.util.IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        for (int i = voices.size() - 1; i >= 0; i--) {
            var col = voices.get(i);
            int tick = -1;
            for (int j = 0; j < guide.size(); j++) {
                float x = guide.get(j).x();
                if (Math.abs(col.x() - x) < .024f) {
                    tick = j * 2;
                    break;
                }
                if (j > 0 && Math.abs((x - col.x()) / (x - guide.get(j - 1).x()) - .5f) < .14f)
                    tick = j * 2 - 1;
            }
            if (tick < 0 || tick >= previous) return;
            int directions = 0;
            for (var n : col) {
                if (n.stemDirection() == 0 || out.containsKey(n)) return;
                int voice = n.stemDirection() > 0 ? 1 : 0;
                directions |= 1 << voice;
                int length = next[voice] - tick;
                if (n.beamCount() == 0) {
                    if (n.unbeamedDurationBeats() != 1 || length != 4 && length != 6) return;
                    if (next[voice] > previous) held = true;
                } else if (length != (n.beamCount() == 2 ? 1 : 2)) return;
                plan.put(n, new GrandStaffPulseClock.Placement(tick * .25, length * .25, beats));
            }
            if (directions == 3) divided = true;
            for (int v = 0; v < 2; v++) if ((directions & (1 << v)) != 0) next[v] = tick;
            previous = tick;
        }
        if (previous == 0 && held && divided) out.putAll(plan);
    }




    // The rests above an alternating accompaniment mark the attacks below
    // them. They distinguish an early chord from a genuine dotted rhythm.
    private static void onbeatChords(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        int hand = rests.get(0).staffIndex();
        for (var r : rests) if (r.staffIndex() != hand || r.durationBeats() != .5
                || r.kind() != ScoreRestEvent.Kind.LITERAL) return;
        var on = columns(row, 1 - hand, true);
        var off = columns(row, hand);
        int beats = on.size();
        if (beats < 3 || beats > 6 || off.size() != beats || rests.size() > beats
                || rests.size() < beats - 1) return;
        int missing = 0, shortBeat = -1, dotted = -1;
        for (int i = 0; i < beats; i++) {
            var a = on.get(i);
            var b = off.get(i);
            if (a.size() < 2 || b.size() < 2 || !b.singles()
                    || b.stream().anyMatch(ScoreNoteEvent::crossStaffBeam)
                    || b.stream().allMatch(ScoreNoteEvent::tiedFromPrevious)) return;
            float end = i + 1 == beats ? 1 : on.get(i + 1).x();
            float step = end - a.x();
            if (step * beats < .67 || step * beats > 1.35 || a.x() > (i + .55) / beats
                    || Math.abs(b.x() - a.x() - .5 * step) > .16 * step) return;
            if (rests.stream().noneMatch(r -> Math.abs(r.positionInMeasure() - a.x()) < .03f)) missing++;
            int dots = a.get(0).augmentationDots();
            if (a.stream().anyMatch(n -> n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || n.tiedFromPrevious() || n.augmentationDots() != dots || out.containsKey(n))) return;
            if (a.singles()) {
                if (shortBeat >= 0 || dots != 0) return;
                shortBeat = i;
            } else if (a.stream().anyMatch(n -> n.unbeamedDurationBeats() != 1 || n.beamCount() != 0)) return;
            else if (dots != 0) {
                if (dotted >= 0) return;
                dotted = i;
            }
        }
        if (shortBeat < 0 || beats - missing != rests.size() || dotted >= 0
                && (shortBeat != dotted + 1 || missing != 0)) return;
        for (int i = 0; i < beats; i++) assign(on.get(i), i, 1, beats, out);
    }



    // A voice can enter after the downbeat and pass between staves without
    // changing stem direction. Back-count from a final eighth only if a
    // sustained half note or a second interlocking voice confirms the clock.
    private record ClosingColumn(Column chord, double onset, double duration) {}

    private static List<ClosingColumn> closingLine(List<ScoreNoteEvent> row, int stem) {
        var active = new ArrayList<ScoreNoteEvent>();
        for (var n : row) {
            if (n.stemDirection() != stem || n.unbeamedDurationBeats() > 1) continue;
            if (n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || n.beamCount() == 0 && n.unbeamedDurationBeats() != 1) return List.of();
            active.add(n);
        }
        var line = columns(active, -1, true);
        if (line.size() < 3 || line.get(0).x() < .20f || line.get(line.size() - 1).x() < .75f)
            return List.of();
        var result = new ArrayList<ClosingColumn>();
        double t = 4;
        for (int i = line.size() - 1; i >= 0; i--) {
            var c = line.get(i);
            if (c.stream().anyMatch(n -> n.beamCount() != c.get(0).beamCount())) return List.of();
            double duration = c.singles() ? .5 : 1;
            if (i + 1 < line.size()) {
                double ratio = (line.get(i + 1).x() - c.x()) * 4 / duration;
                if (ratio < .50 || ratio > 1.45) return List.of();
            }
            t -= duration;
            result.add(new ClosingColumn(c, t, duration));
        }
        return t >= .5 && Math.abs(t / 4 - line.get(0).x()) <= .21 ? result : List.of();
    }

    private static void closingVoices(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        if (rests.size() > 1 || row.size() > 24 || row.get(row.size() - 1).positionInMeasure() < .82f
                || row.get(row.size() - 1).beamCount() != 1) return;
        for (var r : rests)
            if (r.kind() != ScoreRestEvent.Kind.LITERAL || r.positionInMeasure() >= .20f) return;
        for (var n : row)
            if (n.tiedFromPrevious() || n.boundaryTies() != 0 || n.crossStaffBeam() || n.beamCount() > 1
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.tupletDivisor() != 1 || ScoreNoteTiming.grace(n)
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || NoteOrnament.tremoloBeams(n.articulations()) != 0
                    || n.augmentationDots() != 0 && n.unbeamedDurationBeats() < 4) return;
        var up = closingLine(row, 1);
        var down = closingLine(row, -1);
        if (up.isEmpty() && down.isEmpty()) return;
        var attacks = new ArrayList<>(up);
        attacks.addAll(down);
        attacks.sort(Comparator.comparingDouble(a -> a.chord.x()));
        if (attacks.get(attacks.size() - 1).onset != 3.5) return;
        boolean interlocked = !up.isEmpty() && !down.isEmpty();
        var held = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < attacks.size(); i++) {
            var a = attacks.get(i);
            if (i > 0) {
                var b = attacks.get(i - 1);
                double gap = a.onset - b.onset;
                if (gap < 0 || gap == 0 && a.chord.x() - b.chord.x() > .025f) return;
                if (gap != .5 || a.chord.get(0).stemDirection() == b.chord.get(0).stemDirection())
                    interlocked = false;
            }
            if (a.onset == 2 && a.duration == 1)
                for (var n : row)
                    if (n.unbeamedDurationBeats() == 2 && n.beamCount() == 0 && n.followingRestBeats() == 0
                            && Math.abs(n.positionInMeasure() - a.chord.x()) < .04f && !held.contains(n)) held.add(n);
        }
        if (!interlocked && held.isEmpty()) return;
        for (var a : attacks) {
            if (a.duration == 1)
                for (var n : row)
                    if (n.stemDirection() == 0 && n.unbeamedDurationBeats() == 1 && n.beamCount() == 0
                            && n.staffIndex() == a.chord.hand() && Math.abs(n.positionInMeasure() - a.chord.x()) < .012f)
                        a.chord.add(n);
            assign(a.chord, a.onset, a.duration, 4, out);
        }
        for (var n : held) out.putIfAbsent(n, new GrandStaffPulseClock.Placement(2, 2, 4));
    }

    // Repeated offbeat replies can continue over a held unison. Use the
    // opposing stems to align the displaced heads with the second downbeat.
    private static void offbeatReplies(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        if (rests.size() != 2 || row.size() < 12 || row.size() > 24) return;
        var early = rests.get(0);
        var late = rests.get(1);
        if (early.staffIndex() != late.staffIndex() || early.kind() != ScoreRestEvent.Kind.LITERAL
                || late.kind() != ScoreRestEvent.Kind.LITERAL || early.durationBeats() != .5
                || late.durationBeats() < .25 || late.durationBeats() > 1) return;
        var answer = columns(row, 1 - early.staffIndex(), true);
        var bass = columns(row, early.staffIndex(), true);
        if (answer.size() != 4 || bass.size() != 4 || bass.get(0).x() > .15f || !bass.get(0).singles()
                || !bass.get(3).quarter() || bass.get(3).size() != 1
                || Math.abs(early.positionInMeasure() - answer.get(0).x()) > .02f
                || Math.abs(late.positionInMeasure() - answer.get(1).x()) > .02f
                || Math.abs(bass.get(3).x() - answer.get(3).x()) > .02f) return;
        if (bass.get(1).size() != 1 || bass.get(2).size() != 1) return;
        var held = bass.get(1).get(0);
        var shortNote = bass.get(2).get(0);
        if (held.diatonicPitchIdentity() != shortNote.diatonicPitchIdentity()
                || held.writtenAccidental() != shortNote.writtenAccidental()
                || held.stemDirection() * shortNote.stemDirection() >= 0
                || held.unbeamedDurationBeats() != 2 || shortNote.unbeamedDurationBeats() != 1
                || bass.get(2).x() - bass.get(1).x() > .1f || bass.get(1).x() < .40f
                || bass.get(2).x() >= answer.get(2).x() || held.tiedFromPrevious() || shortNote.tiedFromPrevious()) return;
        for (var n : row) if (n.augmentationDots() != 0 || n.leadingRestBeats() != 0 || out.containsKey(n)) return;
        for (int i = 0; i < 4; i++) {
            var chord = answer.get(i);
            double beat = 2 * (i / 2) + (i % 2 == 0 ? .5 : 1);
            if (chord.size() < 2 || Math.abs(chord.x() - beat / 4) > .13
                    || i > 0 && chord.x() - answer.get(i - 1).x() < .07f) return;
            for (var n : chord)
                if (n.followingRestBeats() != 0 || (i % 2 == 0 ? n.beamCount() != 1 : n.unbeamedDurationBeats() != 1))
                    return;
        }
        for (int i = 0; i < 4; i++) {
            assign(answer.get(i), 2 * (i / 2) + (i % 2 == 0 ? .5 : 1), i % 2 == 0 ? .5 : 1, 4, out);
            assign(bass.get(i), i == 0 ? 0 : i == 3 ? 3 : 2, i == 0 ? .5 : i == 1 ? 2 : 1, 4, out);
        }
    }

    // Opposed octave and recurring answering chord. One fully legible bar
    // must independently confirm all four written values before transfer.
    private static boolean octaveAnswer(List<Column> c) {
        if (c.size() != 4 || c.get(0).size() != 2 || c.get(1).size() < 2
                || c.get(2).size() != 1 || !c.get(1).sameChord(c.get(3))) return false;
        var start = c.get(0);
        if (Math.abs(start.get(0).staffStep() - start.get(1).staffStep()) != 7
                || start.stream().anyMatch(n -> n.stemDirection() != -1 || n.unbeamedDurationBeats() != 1)
                || start.x() > .22 || c.get(3).x() < .68) return false;
        double unit = (c.get(3).x() - start.x()) / 4;
        for (int i = 0; i < c.size(); i++) {
            var col = c.get(i);
            if (i > 0 && (Math.abs((col.x() - start.x()) / unit - (i + 1)) > .24
                    || col.stream().noneMatch(n -> n.stemDirection() > 0))) return false;
            for (var n : col) if (n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || n.augmentationDots() != 0 || n.beamCount() > 2 || n.unbeamedDurationBeats() > 1
                    || i > 0 && n.stemDirection() < 0) return false;
        }
        return true;
    }


    // A sustained bass can sound through a short ascending figure. Its notes
    // anticipate the next chord, rather than following the bass in one voice.
    private static void risingAnticipation(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        if (rests.isEmpty() || row.size() < 9) return;
        var cols = columns(row, 1);
        int runs = cols.size() - 3;
        if (runs < 2 || runs > 3 || cols.get(0).size() != 1) return;
        var bass = cols.get(0).get(0);
        var chord = cols.get(runs + 1);
        var echo = cols.get(runs + 2);
        if (bass.stemDirection() != -1 || bass.beamCount() > 1 || bass.positionInMeasure() > .18
                || chord.size() != 3 || !chord.sameChord(echo) || chord.x() < .37 || chord.x() > .58
                || echo.x() - chord.x() < .18 || echo.x() - chord.x() > .37) return;
        boolean eighth = false, shortRest = false;
        for (var rest : rests) {
            if (rest.staffIndex() != 1) continue;
            float x = rest.positionInMeasure();
            if (rest.durationBeats() == .5 && Math.abs(x - bass.positionInMeasure()) < .035 && !eighth)
                eighth = true;
            else if (rest.durationBeats() == .125 && x > bass.positionInMeasure() && x < cols.get(1).x()
                    && !shortRest) shortRest = true;
            else return;
        }
        if (!eighth || runs == 2 && !shortRest) return;
        int low = chord.stream().mapToInt(ScoreNoteEvent::staffStep).min().orElseThrow();
        if (low - bass.staffStep() < 7) return;
        for (var n : chord)
            if (n.beamCount() != 0 || n.unbeamedDurationBeats() != 1
                    || (n.staffStep() == low ? n.stemDirection() >= 0 : n.stemDirection() < 0)) return;
        for (var n : echo)
            if (n.staffStep() == low ? n.stemDirection() >= 0 || n.beamCount() != 0 || n.unbeamedDurationBeats() != 1
                    : n.stemDirection() < 0 || n.beamCount() != 1) return;
        int prev = bass.staffStep();
        for (int i = 1; i <= runs; i++) {
            var col = cols.get(i);
            var n = col.get(0);
            float space = cols.get(i + 1).x() - col.x();
            if (col.size() != 1 || n.beamCount() != 3 || n.stemDirection() <= 0 || n.staffStep() <= prev
                    || n.augmentationDots() != 0 || n.crossStaffBeam() || space < .035 || space > .19
                    || chord.stream().noneMatch(o -> o.staffStep() == n.staffStep())) return;
            prev = n.staffStep();
        }
        assign(cols.get(0), 0, 1, 3, out);
        for (int i = 1; i <= runs; i++) assign(cols.get(i), .5 + .125 * i, .125, 3, out);
        assign(chord, 1, 1, 3, out);
        for (var n : echo)
            out.put(n, new GrandStaffPulseClock.Placement(2, n.staffStep() == low ? 1 : .5, 3));
    }

    static void place(Map<Integer, List<ScoreNoteEvent>> rows, Map<Integer, List<ScoreRestEvent>> rests,
                      Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out, boolean pickup) {
        var plans = new HashMap<Integer, Plan>();
        var pairs = new HashMap<Integer, Pair>();
        var alternating = new ArrayList<List<Column>>();
        var answers = new ArrayList<List<Column>>();
        boolean writtenAnswer = false;
        int triplets = 0;
        for (var e : rows.entrySet()) {
            if (pickup && e.getKey() == 0) continue;
            if (e.getValue().size() < 6 || e.getValue().size() > 80) continue;
            var row = new ArrayList<>(e.getValue());
            if (row.stream().anyMatch(n -> n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1))
                continue;
            row.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            var silence = rests.getOrDefault(e.getKey(), List.of());
            if (silence.isEmpty()) {
                var answer = columns(row, 1, true);
                if (octaveAnswer(answer)) {
                    answers.add(answer);
                    if (answer.get(1).singles() && answer.get(2).singles()
                            && answer.get(3).stream().allMatch(n -> n.unbeamedDurationBeats() == 1))
                        writtenAnswer = true;
                }
            }
            risingAnticipation(row, silence, out);
            offbeatReplies(row, silence, out);
            subdividedPulse(row, silence, out);
            closingVoices(row, silence, out);
            if (silence.size() == 2) parallelChords(row, silence, out);
            if (silence.size() == 1) {
                sustainedChords(row, silence.get(0), out);
                dottedClose(row, silence.get(0), out);
            }
            if (silence.size() >= 3) {
                onbeatChords(row, silence, out);
                for (int hand = 0; hand < 2; hand++) alternatingRests(row, silence, hand, out);
            }
            if (silence.isEmpty()) {
                movingVoices(row, out);
                SharedSubdivisionGrid.alignedSixteenths(row, out);
            }
            if (silence.isEmpty() && row.size() >= 16 && row.stream().anyMatch(n -> n.tupletDivisor() == 3)) {
                dottedTripletReplies(row, 0, out);
                dottedTripletReplies(row, 1, out);
            }
            if (row.size() > 24) {
                if (silence.size() > 1) offbeatSixths(row, silence, out);
                else eighthChords(row, silence, out);
                continue;
            }
            if (silence.isEmpty()) {
                var figure = alternatingQuarters(row);
                if (!figure.isEmpty()) alternating.add(figure);
            }
            var plan = identify(row, silence);
            if (plan != null) plans.put(e.getKey(), plan);
            else {
                if (row.size() >= 17 && silence.isEmpty()) {
                    alignedSixteenths(row, out);
                    continue;
                }
                var pair = paired(row, silence);
                if (pair == null) continue;
                pairs.put(e.getKey(), pair);
                if (pair.pattern == Pattern.TRIPLET) triplets++;
            }
        }
        placeAlternating(alternating, out);
        for (var e : pairs.entrySet()) {
            int bar = e.getKey();
            var pair = e.getValue();
            if (pair.pattern == Pattern.TRIPLET) {
                if (triplets >= 2) placePair(pair, out);
                continue;
            }
            var prev = pairs.get(bar - 1);
            var next = pairs.get(bar + 1);
            if ((prev != null && prev.pattern != Pattern.TRIPLET) || (next != null && next.pattern != Pattern.TRIPLET))
                placePair(pair, out);
        }
        plans.forEach((bar, plan) -> {
            var prev = plans.get(bar - 1);
            var next = plans.get(bar + 1);
            if (!supports(plan, prev) && !supports(plan, next)) return;
            int span = plan.figure == Figure.BROKEN || plan.figure == Figure.OSTINATO ? 2 : 3;
            int tick = plan.figure == Figure.BROKEN && plan.cols.size() == 3 ? 6 : 0;
            for (var col : plan.cols) {
                int length = switch (plan.figure) {
                    case MIXED -> col.quarter() ? 12 : 4;
                    case BROKEN -> 6;
                    case WALTZ -> 12;
                    case OSTINATO -> 3;
                    case SPLIT -> 4;
                };
                for (var n : col) {
                    double duration = plan.figure == Figure.SPLIT && n.staffIndex() == 1 ? .5 : length / 12.0;
                    out.putIfAbsent(n, new GrandStaffPulseClock.Placement(tick / 12.0, duration, span));
                }
                tick += length;
            }
            int beat = 0;
            for (var col : plan.chords) {
                for (var n : col) out.putIfAbsent(n, new GrandStaffPulseClock.Placement(beat, 1, span));
                beat += span - 1;
            }
        });
        if (writtenAnswer && answers.size() >= 2) for (var c : answers) {
            if (c.stream().flatMap(List::stream).anyMatch(out::containsKey)) continue;
            assign(c.get(0), 0, 1, 3, out);
            assign(c.get(1), 1, .5, 3, out);
            assign(c.get(2), 1.5, .5, 3, out);
            assign(c.get(3), 2, 1, 3, out);
        }
    }
    // A beamed figure can return to a sustained melody above moving chords.
    // Require both staves to agree on the chord attacks and the final release.
    private static void subdividedPulse(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests,
                                        Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        if (rests.size() > 1 || row.size() < 14) return;
        boolean release = !rests.isEmpty();
        var bass = columns(row, 1, true);
        if (bass.size() != 3 || !bass.get(1).sameChord(bass.get(2))) return;
        var line = columns(row, 0, true);
        if (line.size() != (release ? 7 : 6) || line.get(0).size() < 2 || line.get(4).size() < 2) return;
        for (var n : row)
            if (n.tiedFromPrevious() || n.boundaryTies() != 0 || n.leadingRestBeats() != 0
                    || n.followingRestBeats() != 0 && !(release && bass.get(2).contains(n) && n.followingRestBeats() == .5)
                    || n.augmentationDots() != 0 || out.containsKey(n)) return;
        for (int i = 0; i < 3; i++) {
            var chord = bass.get(i);
            if (chord.size() < 2 || Math.abs(chord.x() - line.get(i == 0 ? 0 : i + 3).x()) > .03) return;
            double duration = release && i > 0 ? .5 : 1;
            for (var n : chord)
                if (ScoreNoteTiming.writtenDurationBeats(n) != duration) return;
        }
        if (release) {
            var r = rests.get(0);
            double beat = bass.get(2).x() - bass.get(1).x();
            if (beat < .1 || Math.abs(r.positionInMeasure() - bass.get(2).x() - beat * .5) > .22 * beat) return;
            var tail = line.get(6);
            if (r.kind() != ScoreRestEvent.Kind.LITERAL || r.staffIndex() != 1 || r.durationBeats() != .5
                    || Math.abs(r.positionInMeasure() - tail.x()) > .03 || tail.size() != 1
                    || !tail.singles() || tail.get(0).stemDirection() != 1) return;
        }
        var start = line.get(0).stream().max(Comparator.comparingInt(ScoreNoteEvent::staffStep)).get();
        var held = line.get(4).stream().max(Comparator.comparingInt(ScoreNoteEvent::staffStep)).get();
        if (start.stemDirection() != 1 || start.beamCount() != 2 || held.stemDirection() < 0
                || held.unbeamedDurationBeats() != 1 || held.beamCount() != 0 || held.staffStep() != start.staffStep()) return;
        for (int i : new int[]{0, 4, 5})
            for (var n : line.get(i))
                if (n != start && n != held && (n.stemDirection() > 0 || n.staffStep() >= held.staffStep()
                        || ScoreNoteTiming.writtenDurationBeats(n) != (release && i > 0 ? .5 : 1))) return;
        double step = (line.get(4).x() - line.get(0).x()) / 4;
        int strong = 0;
        for (int i = 1; i < 4; i++) {
            var col = line.get(i);
            var n = col.get(0);
            if (col.size() != 1 || n.stemDirection() < 0 || n.beamCount() > 2
                    || Math.abs(col.x() - line.get(0).x() - i * step) > .4 * step) return;
            if (n.beamCount() == 2) strong++;
        }
        if (strong < 2) return;
        for (int i = 1; i < 4; i++) assign(line.get(i), .25 * i, .25, 3, out);
        out.put(held, new GrandStaffPulseClock.Placement(1, release ? 1.5 : 2, 3));
        if (release) {
            assign(line.get(5), 2, .5, 3, out);
            assign(bass.get(2), 2, .5, 3, out);
            assign(line.get(6), 2.5, .5, 3, out);
        }
    }
}
