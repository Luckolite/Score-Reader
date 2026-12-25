// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Classify short handwritten beam groups by their ink between adjacent stems.
 * Require independently closed measures before extending a later duple sign. */
final class PairedBeamPulses {
    private PairedBeamPulses() {}

    private static final class Attack {
        final List<Integer> owners = new ArrayList<>();
        final int x;
        int top, bottom;
        Attack(int x, int y) { this.x = x; top = bottom = y; }

        void add(int index, int y) {
            owners.add(index);
            top = Math.min(top, y);
            bottom = Math.max(bottom, y);
        }

        void update(List<ScoreNoteEvent> notes, int beams, int stem) {
            for (int i : owners) notes.set(i, notes.get(i).withBeamAndStem(beams, stem, beams == 0 ? 1 : 0));
        }
    }

    static ScorePageInterpretation apply(ScorePageInterpretation s, byte[] ink, int w, int h) {
        if (ink == null || w <= 0 || h <= 0 || ink.length != (long)w*h || s.notes().size() < 12
                || s.openingPickup() || s.meterChanges().size() != 1 || !s.beamSource().groups().isEmpty()) return s;
        var meter = s.meterChanges().get(0);
        if (meter.numerator() != 2 || meter.denominator() != 4) return s;
        var notes = new ArrayList<>(s.notes());
        var rows = new ArrayList<List<Integer>>();
        for (var bar : s.measures()) rows.add(new ArrayList<>());
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() < 0 || n.measureIndex() >= rows.size() || n.staffCount() != 1) return s;
            rows.get(n.measureIndex()).add(i);
        }
        int earlier = 0, duple = 0, split = 0, evidence = 0;
        for (int m = 0; m < rows.size(); m++) {
            int bar = m;
            var b = s.measures().get(m);
            var row = rows.get(m);
            float g = (b.bottom()-b.top())*h/8;
            if (row.size() < 4 || row.size() > 18 || !(g >= 10 && g <= 32) || b.cadenceQuarterBeats() != 0) continue;
            var rests = s.rests().stream().filter(r -> r.measureIndex() == bar).toList();
            row.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var cols = new ArrayList<Attack>();
            for (int i : row) {
                var n = notes.get(i);
                if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.tupletDivisor() != 1 || n.tiedFromPrevious()
                        || n.boundaryTies() != 0 || n.leadingRestBeats() != 0 || n.augmentationDots() != 0
                        || n.unbeamedDurationBeats() > 1 || n.crossStaffBeam() || ScoreNoteTiming.grace(n)) {
                    cols.clear();
                    break;
                }
                int x = Math.round((b.left() + n.positionInMeasure()*(b.right()-b.left()))*w);
                int y = Math.round(n.pageY()*h);
                if (cols.isEmpty() || x-cols.get(cols.size()-1).x > .55f*g) cols.add(new Attack(x, y));
                cols.get(cols.size()-1).add(i, y);
            }
            if (cols.size() < 3 || cols.size() > 6) continue;
            if (row.stream().anyMatch(i -> notes.get(i).followingRestBeats() != 0
                    && !(cols.size() == 3 && cols.get(2).owners.contains(i)
                    && notes.get(i).followingRestBeats() == .5))) continue;
            var raster = new Raster(ink, w, h, g);
            int[] links = new int[cols.size()-1];
            for (int i = 0; i < links.length; i++) links[i] = raster.link(cols.get(i), cols.get(i+1));
            if (cols.size() == 3 && rests.size() == 1 && rests.get(0).durationBeats() == .5
                    && rests.get(0).positionInMeasure() > .7f && links[0] == links[1] && Math.abs(links[0]) == 1) {
                for (var col : cols) col.update(notes, 1, links[0]);
                duple++;
            } else if (!rests.isEmpty()) continue;
            else if (cols.size() == 4 && Math.abs(links[0]) == 1 && links[1] == 0 && Math.abs(links[2]) == 1) {
                for (int i = 0; i < 4; i++) cols.get(i).update(notes, 1, links[i<2?0:2]);
                duple++;
            } else if (cols.size() == 4 && Math.abs(links[0]) == 2 && links[1] == 0 && links[2] == 0
                    && raster.downFlag(cols.get(3))) {
                cols.get(0).update(notes, 2, links[0]/2);
                cols.get(1).update(notes, 2, links[0]/2);
                cols.get(2).update(notes, 0, 0);
                cols.get(3).update(notes, 1, -1);
                split++;
            } else if (cols.size() == 6 && Math.abs(links[0]) == 1 && links[1] == 2*links[0]
                    && links[2] == 0 && links[3] == 2*links[4] && Math.abs(links[4]) == 1) {
                for (int i = 0; i < 6; i++) cols.get(i).update(notes, i == 0 || i == 5 ? 1 : 2, links[i<3?0:4]);
                split++;
            } else continue;
            if (m < meter.measureIndex()) {
                earlier++;
                evidence |= cols.size() == 3 || Math.abs(links[0]) == 1 && cols.size() == 4 ? 1 : 2;
            }
        }
        if (duple < 1 || split < 1 || meter.measureIndex() > 0 && (earlier < 3 || evidence != 3)) return s;
        var page = s.withNotes(notes, java.util.stream.IntStream.range(0, notes.size()).boxed().toList());
        return meter.measureIndex() == 0 ? page : page.withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4), meter));
    }

    // A beamed chord occupies one slot irrespective of how many heads share it.
    static void place(List<ScoreNoteEvent> notes, java.util.Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        if (notes.size() < 6 || notes.size() > 20 || notes.get(0).staffCount() != 1) return;
        var row = new ArrayList<>(notes);
        row.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        var plan = new java.util.IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        double onset = 0, length = 0;
        float x = -1;
        int chords = 0, members = 0, flags = 0;
        for (var n : row) {
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.staffCount() != 1 || n.tupletDivisor() != 1
                    || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.augmentationDots() != 0 || n.crossStaffBeam()
                    || n.beamCount() < 1 || n.beamCount() > 2 || n.stemDirection() != row.get(0).stemDirection()
                    || n.stemDirection() == 0 || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || ScoreNoteTiming.grace(n) || NoteOrnament.tremoloBeams(n.articulations()) != 0) return;
            double d = n.beamCount() == 1 ? .5 : .25;
            if (n.positionInMeasure()-x > .04f) {
                if (n.positionInMeasure()-x < .08f) return;
                x = n.positionInMeasure();
                if (members >= 2) chords++;
                members = 0;
                onset += length;
                length = d;
                flags |= n.beamCount();
            }
            if (length != d) return;
            members++;
            plan.put(n, new GrandStaffPulseClock.Placement(onset, d, 2));
        }
        if (members >= 2) chords++;
        if (flags == 3 && chords >= 2 && onset+length == 2) out.putAll(plan);
    }

    private record Raster(byte[] ink, int w, int h, float g) {
        boolean dark(int x, int y) {
            return x >= 0 && x < w && y >= 0 && y < h && (ink[y*w+x]&255) < 112;
        }

        boolean downFlag(Attack n) {
            for (int y = n.bottom+Math.round(.64f*g); y <= n.bottom+1.8f*g; y++) {
                int hits = 0;
                for (int k = 0; k < .75f*g; k++) {
                    if (dark(n.x+k, y-k) && dark(n.x+k, y-k-2)) hits++;
                }
                if (hits >= .54f*g) return true;
            }
            return false;
        }

        int link(Attack a, Attack b) {
            if (b.x-a.x < 1.25f*g || b.x-a.x > 4.2f*g) return 0;
            int best = 0;
            for (int stem : new int[]{-1, 1}) {
                int singles = 0, doubles = 0, last = 0, at = 0;
                for (int j = 2; j <= 8; j++) {
                    int x = Math.round(a.x+(b.x-a.x)*j/10f);
                    int edge = stem > 0 ? Math.min(a.top, b.top) : Math.max(a.bottom, b.bottom);
                    int runs = 0, start = -1, first = 0;
                    for (int k = Math.round(.22f*g); k < 3.5f*g; k++) {
                        int y = edge - stem*k;
                        if (dark(x, y) && (dark(x-1, y) || dark(x+1, y))) {
                            if (start == -1) start = k;
                        } else if (start != -1) {
                            if (k-start >= .3f*g && k-start < .8f*g) {
                                if (runs == 0) first = (k+start)/2;
                                runs++;
                            }
                            start = -1;
                        }
                    }
                    if (runs < 1 || runs > 2) continue;
                    if (at != 0 && Math.abs(first-last) > .72f*g*(j-at)) continue;
                    last = first;
                    at = j;
                    singles++;
                    if (runs == 2) doubles++;
                }
                if (singles >= 5) {
                    if (best != 0) return 0;
                    best = stem*(doubles >= 4 ? 2 : 1);
                }
            }
            return best;
        }
    }
}
