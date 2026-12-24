// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Two opposing stems form independent lines only if every printed attack and
 * rest belongs to exactly one line, with both lines ending at the barline. */
final class IndependentStemLines {
    private IndependentStemLines() {}

    private record Mark(float x, int stem, int ticks, ScoreNoteEvent note) {}

    static void place(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests, float span,
                      Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        if (span < 2 || span > 6 || row.size() < 7 || row.size() > 64 || rests.size() > 12) return;
        for (int hand = 0; hand < 2; hand++) {
            int up = 0, down = 0;
            for (var n : row) if (n.staffIndex() == hand) {
                if (n.stemDirection() > 0) up++;
                if (n.stemDirection() < 0) down++;
            }
            if (up >= 3 && down >= 3) resolve(row, rests, span, hand, out);
        }
    }

    // At a simultaneous attack an opposing sixteenth beam can be attributed
    // to a repeated note. Repair only a unique deficit in the line. The
    // full two-voice assignment below must still close without a gap.
    private static void repeatedPulse(List<Mark> marks, float span) {
        int ticks = 0;
        for (var m : marks) ticks += m.ticks();
        boolean openingQuarter = ticks + 18 == 48 * span;
        if (!openingQuarter && ticks + 6 != 48 * span) return;
        int candidate = -1;
        lanes: for (int stem : new int[]{1, -1}) {
            int count = 0, shortIndex = -1;
            for (int i = 0; i < marks.size(); i++) {
                var m = marks.get(i);
                if (m.stem() != stem) continue;
                if (m.note().tiedFromPrevious() || m.note().tupletDivisor() != 1) continue lanes;
                if (m.ticks() == 6 && shortIndex < 0) shortIndex = i;
                else if (m.ticks() != 12) continue lanes;
                count++;
            }
            if (shortIndex < 0 || count < 4) continue;
            var shortMark = marks.get(shortIndex);
            if (openingQuarter) {
                // A repeated pitch opens a continuous eighth line. The first
                // attack must occupy two spaces in that same line.
                if (shortIndex > 1 || Math.abs(marks.get(0).x() - shortMark.x()) > .012f) continue;
                var line = marks.stream().filter(m -> m.stem() == stem).toList();
                if (line.get(0) != shortMark || shortMark.note().staffStep() != line.get(1).note().staffStep())
                    continue;
                double step = (line.get(count - 1).x() - line.get(1).x()) / (count - 2);
                if (step < .04 || Math.abs(line.get(1).x() - shortMark.x() - 2 * step) > .45 * step) continue;
                for (int i = 2; i < count; i++)
                    if (Math.abs(line.get(i).x() - line.get(i - 1).x() - step) > .25 * step) continue lanes;
            }
            boolean shared = false;
            for (var m : marks) {
                if (!openingQuarter && m.stem() == stem && m.note().staffStep() != shortMark.note().staffStep()) continue lanes;
                if (m.stem() == -stem && m.ticks() == 6 && Math.abs(m.x() - shortMark.x()) < .012f) shared = true;
            }
            if (!shared) continue;
            if (candidate >= 0) return;
            candidate = shortIndex;
        }
        if (candidate < 0) return;
        var m = marks.get(candidate);
        marks.set(candidate, new Mark(m.x(), m.stem(), openingQuarter ? 24 : 12, m.note()));
    }

    private static void resolve(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests, float span,
                                int hand, Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        var marks = new ArrayList<Mark>();
        for (var n : row) {
            if (n.staffIndex() != hand) continue;
            if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam()
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || ScoreNoteTiming.grace(n)
                    || Math.abs(n.stemDirection()) != 1 || NoteOrnament.tremoloBeams(n.articulations()) != 0
                    || n.augmentationDots() > 1 || n.beamCount() > 2 || out.containsKey(n)) return;
            double duration = n.beamCount() == 0 ? n.unbeamedDurationBeats() : n.beamCount() == 1 ? .5 : .25;
            if (n.augmentationDots() == 1) duration *= 1.5;
            if (n.tupletDivisor() != 1) {
                if (n.tupletDivisor() != 3 || n.tupletNormalNotes() != 2) return;
                duration *= 2.0 / 3;
            }
            if (duration <= 0 || duration * 24 != Math.rint(duration * 24)) return;
            marks.add(new Mark(n.positionInMeasure(), n.stemDirection(), (int) (duration * 24), n));
        }
        int notes = marks.size();
        for (var r : rests) if (r.staffIndex() == hand) {
            if (r.kind() != ScoreRestEvent.Kind.LITERAL || r.durationBeats() * 24 != Math.rint(r.durationBeats() * 24)) return;
            marks.add(new Mark(r.positionInMeasure(), 0, (int) (24 * r.durationBeats()), null));
        }
        if (marks.size() == notes) return;
        marks.sort(Comparator.comparingDouble(Mark::x));
        repeatedPulse(marks, span);
        int[] starts = new int[marks.size()];
        int up = 0, down = 0, anchors = 0;
        for (int i = 0; i < marks.size();) {
            int j = i + 1;
            while (j < marks.size() && marks.get(j).x() - marks.get(i).x() <= .012f) j++;
            int onset = Math.min(up, down);
            if (j - i != (up == down ? 2 : 1)) return;
            if (j == i + 2) {
                var first = marks.get(i);
                var second = marks.get(i + 1);
                if (first.stem() == 0) {
                    if (second.stem() == 0) {
                        if (j >= marks.size() || first.ticks() == second.ticks() || marks.get(j).stem() == 0) return;
                        // The next sounding voice owns the shorter of the two rests.
                        if ((first.ticks() < second.ticks()) != (marks.get(j).stem() > 0)) {
                            marks.set(i, second);
                            marks.set(i + 1, first);
                        }
                    } else {
                        marks.set(i, second);
                        marks.set(i + 1, first);
                    }
                }
                else if (second.stem() != 0) {
                    if (first.stem() == second.stem() || first.stem() * (first.note().staffStep() - second.note().staffStep()) < 2) return;
                    anchors++;
                }
            }
            for (; i < j; i++) {
                var m = marks.get(i);
                starts[i] = onset;
                if (m.stem() >= 0 && up == onset) up += m.ticks();
                else if (m.stem() <= 0 && down == onset) down += m.ticks();
                else return;
            }
        }
        if (up != down || up != 24 * span || anchors < 2) return;
        if (anchors == 2 && !crossHandAnchors(row, marks, starts, hand, span)) return;
        for (int i = 0; i < marks.size(); i++) {
            var m = marks.get(i);
            if (m.note() != null) out.put(m.note(), new GrandStaffPulseClock.Placement(
                    starts[i] / 24.0, m.ticks() / 24.0, span));
        }
    }

    // Two stem crossings can suffice when a complete line in the opposite hand
    // independently confirms multiple shared attacks beside rests.
    private static boolean crossHandAnchors(List<ScoreNoteEvent> row, List<Mark> marks,
            int[] starts, int hand, float span) {
        int end = 0, shared = 0;
        float last = -1;
        for (var n : row) {
            if (n.staffIndex() == hand) continue;
            if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.positionInMeasure() - last <= .012f || n.tupletDivisor() != 1
                    || n.crossStaffBeam() || n.tiedFromPrevious() || ScoreNoteTiming.grace(n)
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0) return false;
            double duration = ScoreNoteTiming.writtenDurationBeats(n) * 24;
            if (duration != 12 && duration != 24) return false;
            last = n.positionInMeasure();
            boolean attack = false, rest = false;
            for (int i = 0; i < marks.size(); i++) {
                var m = marks.get(i);
                if (starts[i] != end || Math.abs(m.x() - last) > .012f) continue;
                if (m.note() == null) rest = true;
                else if (m.ticks() == duration) attack = true;
            }
            if (attack && rest) shared++;
            end += (int) duration;
        }
        return end == 24 * span && shared >= 2;
    }
}
