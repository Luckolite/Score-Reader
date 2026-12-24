// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.stream.IntStream;

/** A narrow slur crossing a quarter stem can look like a flag or a tremolo.
 * Require an independently closed eighth-note line on opposite stems. */
final class OppositeStemSlur {
    private OppositeStemSlur() {}

    static ScorePageInterpretation apply(ScorePageInterpretation s, byte[] gray, int w, int h) {
        if (gray == null || gray.length != (long) w * h || s.notes().size() < 4 || s.notes().size() > 512
                || s.notes().get(0).staffCount() != 2) return s;
        var notes = s.notes();
        var rows = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != 2) return s;
            if (n.staffIndex() == 0) rows.computeIfAbsent(n.measureIndex(), k -> new ArrayList<>()).add(i);
        }
        for (var rest : s.rests()) if (rest.staffIndex() == 0) rows.remove(rest.measureIndex());
        var changed = new HashMap<Integer, ScoreNoteEvent>();
        boolean pickup = s.openingPickup();
        java.util.BitSet beamed = null;
        bars: for (var row : rows.values()) {
            if (row.size() % 3 != 0 || row.size() > 24) continue;
            int m = notes.get(row.get(0)).measureIndex();
            if (m < 0 || m >= s.measures().size()) continue;
            var bar = s.measures().get(m);
            var melody = new ArrayList<Integer>();
            var moving = new ArrayList<Integer>();
            int quarters = 0;
            for (int id : row) {
                var n = notes.get(id);
                if (n.stemDirection() == 0 || n.beamCount() > 1 || n.tupletDivisor() != 1 || n.augmentationDots() != 0
                        || n.crossStaffBeam() || n.leadingRestBeats() > 0 || n.followingRestBeats() > 0
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || ScoreNoteTiming.grace(n) || n.stemDirection() > 0 && n.boundaryTies() != 0) continue bars;
                if (n.stemDirection() > 0) {
                    if (n.beamCount() == 0) {
                        if (n.unbeamedDurationBeats() != 1) continue bars;
                        quarters++;
                    }
                    melody.add(id);
                } else if (n.beamCount() == 1) moving.add(id);
                else continue bars;
            }
            int count = melody.size();
            if (moving.size() != count * 2 || quarters == count) continue;
            if (count == 1) {
                if (m != 0 || s.measures().size() < 3 || s.firstMeasureNumber() > 1
                        || bar.right() - bar.left() > .50f * (s.measures().get(1).right() - s.measures().get(1).left())
                        || s.rests().stream().anyMatch(r -> r.measureIndex() == 0)
                        || !quarterInBass(notes, notes.get(melody.get(0)))) continue;
            } else if (count < 3 || quarters * 2 < count) continue;
            melody.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            moving.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            float gap = 0;
            for (int i = 0; i < count; i++) {
                var high = notes.get(melody.get(i));
                var low = notes.get(moving.get(i * 2));
                var next = notes.get(moving.get(i * 2 + 1));
                float dx = next.positionInMeasure() - low.positionInMeasure();
                int steps = high.staffStep() - low.staffStep();
                if (steps < 2 || Math.abs(high.positionInMeasure() - low.positionInMeasure()) > .015
                        || dx * count < .2 || dx * count > .75) continue bars;
                gap += (low.pageY() - high.pageY()) * h * 2 / steps;
            }
            gap /= count;
            if (gap < 9 || gap > 32) continue;
            if (count > 1) {
                ScoreMeterChange meter = null;
                for (var change : s.meterChanges())
                    if (change.measureIndex() <= m && (meter == null || change.measureIndex() > meter.measureIndex()))
                        meter = change;
                if (meter == null || meter.denominator() != 4 || meter.numerator() != count) continue;
            }
            if (beamed == null) {
                beamed = new java.util.BitSet();
                for (var group : s.beamSource().resolve().groups())
                    for (var col : group.columns()) for (var owner : col.owners()) beamed.set(owner);
            }
            for (int id : melody) {
                var n = notes.get(id);
                if (n.beamCount() != 1 || beamed.get(id) || s.clockContextSource().ownsNote(id)) continue;
                float x = (bar.left() + (bar.right() - bar.left()) * n.positionInMeasure()) * w;
                float y = n.pageY() * h;
                if (ribbon(gray, w, h, x, y, gap)) {
                    changed.put(id, n.withBeamAndStem(0, 1, 1).withArticulations(
                            NoteOrnament.withTremolo(n.articulations(), 0)));
                    if (count == 1) pickup = true;
                }
            }
        }
        if (changed.isEmpty()) return s;
        var revised = new ArrayList<>(notes);
        changed.forEach(revised::set);
        return s.withNotes(revised, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(s.clockContextSource()).withOpeningPickup(pickup);
    }

    private static boolean quarterInBass(List<ScoreNoteEvent> notes, ScoreNoteEvent upper) {
        int count = 0;
        for (var n : notes) if (n.measureIndex() == 0 && n.staffIndex() == 1) {
            if (Math.abs(n.positionInMeasure() - upper.positionInMeasure()) > .02
                    || ScoreNoteTiming.writtenDurationBeats(n) != 1 || n.followingRestBeats() != 0
                    || n.leadingRestBeats() != 0) return false;
            count++;
        }
        return count > 0;
    }

    static boolean ribbon(byte[] gray, int w, int h, float x, float y, float gap) {
        if (gap < 9 || gap > 32 || x < gap || x + 5 * gap >= w || y < 5 * gap || y + gap >= h) return false;
        int stem = DottedOpenChordInk.stem(gray, w, h, x, y - 2.6f * gap, y, gap, 1);
        if (stem < 0) return false;
        int end = Math.round(3.2f * gap);
        for (int rise : new int[]{-4, -3, -2, 2, 3, 4}) {
            double slope = rise * .09;
            for (int top = Math.round(y - gap * 3.2f); top <= y - gap; top++) {
                int cover = 0, narrow = 0;
                for (int d = 2; d <= end; d++) {
                    int row = (int) Math.round(top + slope * d);
                    int p = row * w + stem + d;
                    if ((gray[p] & 255) > 160) continue;
                    cover++;
                    int off = Math.round(gap * .22f) * w;
                    if ((gray[p - off] & 255) > 180 && (gray[p + off] & 255) > 180) narrow++;
                }
                if (cover > .88 * end && narrow > .55 * end) return true;
            }
        }
        return false;
    }
}
