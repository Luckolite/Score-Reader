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
                    if (second.stem() == 0) return;
                    marks.set(i, second);
                    marks.set(i + 1, first);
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
        if (anchors < 3 || up != down || up != 24 * span) return;
        for (int i = 0; i < marks.size(); i++) {
            var m = marks.get(i);
            if (m.note() != null) out.put(m.note(), new GrandStaffPulseClock.Placement(
                    starts[i] / 24.0, m.ticks() / 24.0, span));
        }
    }
}
