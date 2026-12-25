// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Distinct patterns agreeing on the bar span, each backed by continuous ink. */
final class ManuscriptRailClock {
    private ManuscriptRailClock() {}

    static ScorePageInterpretation apply(ScorePageInterpretation s, byte[] ink, int w, int h) {
        if (ink == null || w <= 0 || h <= 0 || ink.length != (long)w*h || s.notes().size() < 15
                || !s.meterChanges().isEmpty() || !s.beamSource().groups().isEmpty()
                || s.openingPickup() || s.measures().size() < 2) return s;
        var rows = new ArrayList<List<Integer>>();
        for (var b : s.measures()) rows.add(new ArrayList<>());
        for (int i = 0; i < s.notes().size(); i++) {
            var n = s.notes().get(i);
            if (n.staffCount() != 1 || n.measureIndex() < 0 || n.measureIndex() >= rows.size()) return s;
            rows.get(n.measureIndex()).add(i);
        }
        var notes = new ArrayList<>(s.notes());
        boolean quarters = false, eighths = false;
        for (int m = 0; m < rows.size(); m++) {
            var row = rows.get(m);
            var b = s.measures().get(m);
            if (row.size() < 5 || row.size() > 13 || b.cadenceQuarterBeats() != 0) continue;
            float gap = (b.bottom() - b.top()) * h / 8;
            if (!(gap >= 10 && gap <= 30)) continue;
            int bar = m;
            if (s.rests().stream().anyMatch(r -> r.measureIndex() == bar)) continue;
            row.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var lane = row.stream().map(notes::get).toList();
            if (lane.stream().anyMatch(n -> n.kind() != ScoreNoteEvent.Kind.PITCHED || n.tupletDivisor() != 1
                    || n.augmentationDots() != 0 || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || n.tiedFromPrevious() || n.boundaryTies() != 0 || ScoreNoteTiming.grace(n))) continue;
            var proof = new Rails(ink,w,h,b,gap);
            int chord = row.size() - 8;
            if (chord >= 1 && lane.get(0).positionInMeasure() < .22f
                    && lane.get(chord).positionInMeasure() > .24f
                    && lane.get(row.size()-1).positionInMeasure() > .82f
                    && lane.subList(0,chord).stream().anyMatch(n -> n.unbeamedDurationBeats() == 1 && n.beamCount() == 0)
                    && lane.subList(0,chord).stream().allMatch(n -> n.positionInMeasure() - lane.get(0).positionInMeasure() < .04f
                            && n.unbeamedDurationBeats() <= 1)
                    && lane.subList(chord,row.size()).stream().filter(n -> n.beamCount() >= 2).count() >= 6
                    && proof.rails(lane.get(chord), lane.get(chord+3)) == 2
                    && proof.rails(lane.get(chord+4), lane.get(chord+7)) == 2) {
                for (int i = 0; i < row.size(); i++) {
                    var n = lane.get(i);
                    notes.set(row.get(i), n.withBeamAndStem(i < chord ? 0 : 2, n.stemDirection(), i < chord ? 1 : 0));
                }
                quarters = true;
            }
            if (row.size() == 6 && lane.get(0).positionInMeasure() < .20f && lane.get(5).positionInMeasure() > .80f
                    && lane.stream().filter(n -> n.beamCount() == 1).count() >= 4
                    && lane.stream().allMatch(n -> n.beamCount() == 1 || n.beamCount() == 2)
                    && proof.rails(lane.get(0), lane.get(5)) == 1) {
                for (int i : row) notes.set(i, notes.get(i).withBeamCount(1));
                eighths = true;
            }
        }
        if (!quarters || !eighths) return s;
        var paired = InkedTriplePhrases.apply(s.withNotes(notes, java.util.stream.IntStream.range(0,notes.size()).boxed().toList())
                .withMeterChanges(List.of(new ScoreMeterChange(0,3,4))), ink, w, h);
        return HangingChordInk.apply(paired, ink, w, h);
    }

    record Rails(byte[] ink, int w, int h, MeasureRegion b, float gap) {
        int x(ScoreNoteEvent n) {
            return Math.round((b.left() + n.positionInMeasure() * (b.right()-b.left())) * w);
        }

        int rails(ScoreNoteEvent start, ScoreNoteEvent end) {
            int from = x(start), to = x(end);
            if (from < 0 || to >= w || to - from < 1.7f*gap) return 0;
            int a = Math.round(start.pageY()*h), z = Math.round(end.pageY()*h);
            int best = 0;
            for (int side : new int[] {-1,1}) {
                int count = 0;
                float last = -10;
                for (int d = Math.round(1.2f*gap); d <= 4*gap; d++) {
                    boolean found = false;
                    for (int e = Math.round(1.2f*gap); e <= 4*gap; e++) {
                        if (Math.abs(z-a + side*(e-d)) > (to-from)*.45f) continue;
                        if (solid(from, to, a+side*d, z+side*e)) {
                            found = true;
                            break;
                        }
                    }
                    if (found) {
                        if (d-last > gap*.32f) count++;
                        last = d;
                    }
                }
                best = Math.max(best,count);
            }
            return best;
        }

        boolean solid(int from, int to, int a, int b) {
            int depth = Math.round(.21f*gap);
            if (Math.min(a,b) < depth || Math.max(a,b) + depth >= h) return false;
            int gaps = 0;
            for (int i = 1; i <= 21; i++) {
                int x = from + Math.round(i*(to-from)/22f);
                int y = a + Math.round(i*(b-a)/22f);
                int hits = 0;
                for (int dy = -depth; dy <= depth; dy++) if ((ink[(y+dy)*w+x] & 255) < 90) hits++;
                if (hits < 2*depth && ++gaps > 2) return false;
            }
            return true;
        }
    }
}
