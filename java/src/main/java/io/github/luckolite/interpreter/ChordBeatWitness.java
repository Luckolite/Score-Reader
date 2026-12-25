// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Read repeated subdivision figures in a single staff of stacked chords. */
final class ChordBeatWitness {
    private ChordBeatWitness() {}

    private static final class Column {
        final List<Integer> ids = new ArrayList<>();
        final int x;
        int top, bottom, dots;
        Column(int x, int y) { this.x = x; top = bottom = y; }

        void add(int i, int y, ScoreNoteEvent n) {
            ids.add(i);
            top = Math.min(top, y);
            bottom = Math.max(bottom, y);
            dots += n.augmentationDots();
        }

        void write(List<ScoreNoteEvent> notes, int beams, int dot, boolean triple) {
            for (int i : ids) {
                var n = notes.get(i).withBeamDotsAndStem(beams, dot, -1, beams == 0 ? 1 : 0);
                notes.set(i, triple ? n.withTupletRatio(3, 2) : n);
            }
        }
    }

    private record Figure(List<Column> columns, boolean triple) {}

    static ScorePageInterpretation apply(ScorePageInterpretation s, byte[] ink, int w, int h) {
        if (ink == null || w <= 0 || h <= 0 || ink.length != (long)w*h || s.notes().size() < 16
                || !s.meterChanges().equals(List.of(new ScoreMeterChange(0, 4, 4))) || s.openingPickup()
                || !s.beamSource().groups().isEmpty() || !s.rests().isEmpty()) return s;
        var rows = new ArrayList<List<Integer>>();
        for (var bar : s.measures()) rows.add(new ArrayList<>());
        for (int i = 0; i < s.notes().size(); i++) {
            var n = s.notes().get(i);
            if (n.staffCount() != 1 || n.measureIndex() < 0 || n.measureIndex() >= rows.size()) return s;
            rows.get(n.measureIndex()).add(i);
        }
        var notes = new ArrayList<>(s.notes());
        var figures = new ArrayList<Figure>();
        int dotted = 0;
        for (int m = 0; m < rows.size(); m++) {
            var bar = s.measures().get(m);
            var row = rows.get(m);
            float g = (bar.bottom()-bar.top()) * h / 8;
            if (row.size() < 9 || row.size() > 32 || !(g >= 10 && g <= 32)
                    || bar.cadenceQuarterBeats() != 0) continue;
            row.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var cols = new ArrayList<Column>();
            for (int i : row) {
                var n = notes.get(i);
                if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.tupletDivisor() != 1 || n.tiedFromPrevious()
                        || n.boundaryTies() != 0 || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || n.augmentationDots() > 1 || n.unbeamedDurationBeats() > 1
                        || n.crossStaffBeam() || ScoreNoteTiming.grace(n)) { cols.clear(); break; }
                int x = Math.round((bar.left() + (bar.right()-bar.left())*n.positionInMeasure())*w);
                int y = Math.round(n.pageY()*h);
                if (cols.isEmpty() || x-cols.get(cols.size()-1).x > .85f*g) cols.add(new Column(x, y));
                cols.get(cols.size()-1).add(i, y, n);
            }
            if (cols.size() < 5 || cols.size() > 7) continue;
            boolean separate = true;
            for (int i = 1; i < cols.size(); i++) if (cols.get(i).x-cols.get(i-1).x < 1.1f*g) separate = false;
            if (!separate) continue;
            var r = new Raster(ink, w, h, g);
            if (cols.size() == 6 && cols.stream().allMatch(c -> c.ids.size() >= 2 && c.dots == 0)
                    && r.beam(cols.get(0), cols.get(2), false)
                    && r.numeral(cols.get(0), cols.get(1), cols.get(2))) {
                figures.add(new Figure(cols, true));
            } else if ((cols.size() == 5 || cols.size() == 7) && cols.get(0).ids.size() >= 2
                    && cols.stream().allMatch(c -> c == cols.get(1) || c.dots == 0)
                    && cols.get(1).ids.size() >= 2 && cols.get(1).dots > 0 && cols.get(2).ids.size() == 1
                    && notes.get(cols.get(2).ids.get(0)).beamCount() >= 2 && cols.get(3).ids.size() >= 2
                    && cols.get(4).ids.size() >= 2 && r.beam(cols.get(1), cols.get(2), true)
                    && (cols.size() == 5 || r.beam(cols.get(4), cols.get(6), true))) {
                figures.add(new Figure(cols, false));
                dotted++;
            }
        }
        if (dotted == 0 || figures.size() < 2) return s;
        for (var figure : figures) {
            var cols = figure.columns;
            for (int i = 0; i < cols.size(); i++) {
                var c = cols.get(i);
                if (figure.triple && i < 3) c.write(notes, 1, 0, true);
                else if (!figure.triple && i == 1) c.write(notes, 1, 1, false);
                else if (!figure.triple && i == 2) c.write(notes, 2, 0, false);
                else if (!figure.triple && i >= 4 && cols.size() == 7) c.write(notes, i == 4 ? 1 : 2, 0, false);
                else c.write(notes, 0, 0, false);
            }
        }
        return s.withNotes(notes, java.util.stream.IntStream.range(0, notes.size()).boxed().toList());
    }

    static void place(List<ScoreNoteEvent> notes, java.util.Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        if (notes.size() < 9 || notes.size() > 32 || notes.get(0).staffCount() != 1) return;
        int columns = 0, chords = 0, owners = 0, divisions = 0;
        double span = 0, length = 0;
        float x = -1;
        var plan = new java.util.IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        var row = new ArrayList<>(notes);
        row.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        for (var n : row) {
            if (n.staffCount() != 1 || n.stemDirection() != -1 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.crossStaffBeam() || ScoreNoteTiming.grace(n)
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0) return;
            double d = ScoreNoteTiming.writtenDurationBeats(n);
            if (n.positionInMeasure()-x > .04f) {
                if (n.positionInMeasure()-x < .055f) return;
                if (owners >= 2) chords++;
                owners = 0;
                columns++;
                span += length;
                x = n.positionInMeasure();
                length = d;
                if (n.tupletDivisor() == 3 || n.augmentationDots() == 1 && n.beamCount() == 1) divisions++;
            }
            if (d != length || d > 1 || d < .25) return;
            owners++;
            plan.put(n, new GrandStaffPulseClock.Placement(span, d, 4));
        }
        if (owners >= 2) chords++;
        if (columns >= 5 && chords >= 3 && divisions > 0 && Math.abs(span+length-4) < .0001) out.putAll(plan);
    }

    private record Raster(byte[] ink, int w, int h, float g) {
        boolean dark(int x, int y) {
            return x >= 0 && x < w && y >= 0 && y < h && (ink[y*w+x]&255) < 118;
        }

        boolean numeral(Column first, Column mid, Column end) {
            // A small inked three may straddle a staff line under a slur.
            // Check its open upper bowl, right waist and curved lower return.
            int cx = (first.x + end.x)/2;
            if (Math.abs(mid.x-cx) > g) return false;
            int top = Math.min(first.top, end.top);
            for (int y = top-Math.round(1.7f*g); y < top-.45f*g; y++) {
                for (int x = cx-Math.round(.45f*g); x < cx+.45f*g; x++) {
                    if (!dark(x, y) || dark(x, y-2)) continue;
                    int upper = 0, right = 0, lower = 0, left = 0, opening = 0;
                    for (int k = -3; k <= 3; k++) {
                        if (dark(x+Math.round(.075f*g*k), y+Math.round(.09f*g))) upper++;
                        if (dark(x+Math.round(.18f*g), y+Math.round((.31f+.045f*k)*g))) right++;
                        if (dark(x+Math.round(.075f*g*k), y+Math.round(.8f*g))) lower++;
                        if (dark(x-Math.round(.18f*g), y+Math.round((.72f+.045f*k)*g))) left++;
                        if (!dark(x-Math.round(.16f*g), y+Math.round((.32f+.035f*k)*g))) opening++;
                    }
                    if (upper >= 5 && right >= 5 && lower >= 4 && left >= 4 && opening >= 5
                            && dark(x, y+Math.round(.93f*g)) && !dark(x, y+Math.round(1.15f*g))) return true;
                }
            }
            return false;
        }

        boolean beam(Column first, Column end, boolean hook) {
            int span = end.x-first.x;
            if (span < 2*g || span > 9*g) return false;
            int from = first.bottom + Math.round(.8f*g), to = first.bottom + Math.round(3.5f*g);
            for (int y = from; y <= to; y++) for (int slope = -9; slope <= 6; slope++) {
                int present = 0, secondary = 0;
                for (int i = 1; i <= 19; i++) {
                    int x = first.x + Math.round(span*i/20f);
                    int cy = y + Math.round(slope*span*i/400f);
                    if (cy <= end.bottom + .6f*g) continue;
                    if (thick(x, cy)) present++;
                    if (i >= 12) for (int dy = Math.round(.65f*g); dy <= 1.2f*g; dy++) {
                        if (thick(x, cy-dy) && !dark(x, cy-dy/2)) { secondary++; break; }
                    }
                }
                if (present >= 15 && (hook ? secondary >= 3 : secondary < 3)) return true;
            }
            return false;
        }

        boolean thick(int x, int y) {
            int d = Math.max(1, Math.round(.125f*g));
            return dark(x, y-d) && dark(x, y) && dark(x, y+d);
        }
    }
}
