// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import io.github.luckolite.interpreter.GrandStaffPulseClock.Placement;

/** Keep an independently beamed eighth-note line on its own clock.
 * At least half of its attacks must line up with the other hand. */
final class AlignedEighthVoice {
    private AlignedEighthVoice() {}

    private static final class Column {
        final float x;
        final List<ScoreNoteEvent> owners = new ArrayList<>();
        int stem;
        Column(float x) { this.x = x; }
    }

    static void place(List<ScoreNoteEvent> row, float span, Map<ScoreNoteEvent, Placement> out) {
        if (span < 2 || span > 6 || span != (int) span || row.size() < 3 * span || row.size() > 72) return;
        int beamed = 0;
        for (var n : row) {
            if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam()
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || ScoreNoteTiming.grace(n)
                    || n.tupletDivisor() != 1 || n.augmentationDots() != 0
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0) return;
            if (n.beamCount() == 1) beamed++;
        }
        if (beamed < 3 * span) return;
        var order = new ArrayList<>(row);
        order.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        for (int hand = 0; hand < 2; hand++) placeHand(order, hand, span, out);
    }

    private static void placeHand(List<ScoreNoteEvent> row, int hand, float span,
            Map<ScoreNoteEvent, Placement> out) {
        var cols = new ArrayList<Column>();
        Column last = null;
        for (var n : row) {
            if (n.staffIndex() != hand || n.beamCount() != 1) continue;
            if (last == null || n.positionInMeasure() - last.x > .025) {
                last = new Column(n.positionInMeasure());
                cols.add(last);
            }
            if (out.containsKey(n)) return;
            if (n.stemDirection() != 0) {
                if (last.stem != 0 && n.stemDirection() != last.stem) return;
                last.stem = n.stemDirection();
            }
            last.owners.add(n);
        }
        int size = cols.size();
        if (size != 2 * span || cols.get(0).x > .23 || cols.get(size - 1).x < .75) return;
        int aligned = 0, stems = 0;
        for (int i = 0; i < size; i++) {
            var c = cols.get(i);
            if (i > 0 && Math.abs((c.x - cols.get(i - 1).x) * size - 1) > .55) return;
            if (c.stem != 0) stems++;
            for (var n : row) if (n.staffIndex() != hand && n.beamCount() == 1
                    && Math.abs(n.positionInMeasure() - c.x) < .03) {
                aligned++;
                break;
            }
        }
        if (3 * stems < 2 * size || aligned < Math.max(3, size / 2)) return;
        for (var n : row) {
            if (n.staffIndex() != hand || n.beamCount() <= 1) continue;
            if (n.stemDirection() != 0) return;
            if (n.positionInMeasure() < cols.get(0).x - .04 || n.positionInMeasure() > cols.get(size - 1).x + .04)
                continue;
            if (n.beamCount() != 2 || out.containsKey(n)) return;
            Column found = null;
            for (var c : cols) if (Math.abs(n.positionInMeasure() - c.x) < .014) found = c;
            if (found == null || found.stem == 0) return;
            found.owners.add(n);
        }
        for (int i = 0; i < size; i++) for (var n : cols.get(i).owners)
            out.put(n, new Placement(.5 * i, .5, span));
    }
}
