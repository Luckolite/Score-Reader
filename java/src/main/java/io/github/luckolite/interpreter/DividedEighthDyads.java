// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import io.github.luckolite.interpreter.GrandStaffPulseClock.Placement;

/** Separate a repeated dyad from a moving voice inside a three-eighth bar. */
final class DividedEighthDyads {
    private DividedEighthDyads() {}

    private record Pedal(int step, int first, int last) {}
    private record Figure(ScoreNoteEvent held, ScoreNoteEvent first, ScoreNoteEvent last,
                          List<ScoreNoteEvent> chord, List<ScoreNoteEvent> release) {
        Pedal key() { return new Pedal(held.staffStep(), first.staffStep(), last.staffStep()); }
    }

    // An opening rest and two beamed eighths can sound over a held bass.
    // Require a separate intact occurrence before repairing a missing dot
    // or transferring the rhythm of the same pair of chords.
    static void repeated(ScorePageInterpretation score, Map<Integer, List<ScoreNoteEvent>> rows,
                         Map<Integer, List<ScoreRestEvent>> rests, Map<ScoreNoteEvent, Placement> out) {
        if (score.meterChanges().size() != 1 || score.openingPickup()) return;
        var meter = score.meterChanges().get(0);
        if (meter.measureIndex()!=0) return;
        boolean duple=meter.numerator()==2 && meter.denominator()==4;
        if (duple && score.beamSource().groups().isEmpty()) return;
        if (!duple && (rests.size()<3 || meter.numerator()!=3 || meter.denominator()!=8)) return;
        var pairs = new java.util.IdentityHashMap<ScoreNoteEvent, ScoreNoteEvent>();
        for (var g : score.beamSource().resolve().groups()) {
            if (g.columns().size() != 2 || g.bridgeMask(0) != 1 || !g.source().hooks().isEmpty()) continue;
            var a = g.columns().get(0);
            var b = g.columns().get(1);
            if (a.usable() && b.usable() && a.owners().size() == 1 && b.owners().size() == 1)
                pairs.put(score.notes().get(a.owners().get(0)), score.notes().get(b.owners().get(0)));
        }
        if (duple) {
            pairs.forEach((first,last) -> {
                int m=first.measureIndex();
                if (m==last.measureIndex() && m>=0 && m<score.measures().size()
                        && score.measures().get(m).cadenceQuarterBeats()==0 && !rests.containsKey(m))
                    closingSecond(rows.get(m),first,last,out);
            });
            return;
        }
        var clean = new ArrayList<Figure>();
        var damaged = new ArrayList<Figure>();
        bars: for (var e : rows.entrySet()) {
            int m = e.getKey();
            var r = rests.get(m);
            if (m < 0 || m >= score.measures().size() || score.measures().get(m).cadenceQuarterBeats() != 0
                    || r == null || r.size() != 1 || r.get(0).staffIndex() != 1
                    || r.get(0).kind() != ScoreRestEvent.Kind.LITERAL
                    || r.get(0).durationBeats() != .5 && r.get(0).durationBeats() != .75) continue;
            var bass = new ArrayList<ScoreNoteEvent>();
            var top = new ArrayList<ScoreNoteEvent>();
            int stray = 0;
            for (var n : e.getValue()) {
                if (n.staffCount() != 2 || n.tupletDivisor() != 1 || n.crossStaffBeam() || n.tiedFromPrevious()
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || ScoreNoteTiming.grace(n)) continue bars;
                if (n.stemDirection() == 0) stray++;
                else (n.staffIndex() == 1 ? bass : top).add(n);
            }
            if (stray > 1 || bass.size() != 3) continue;
            bass.sort(java.util.Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            var held = bass.get(0);
            var a = bass.get(1);
            var b = bass.get(2);
            if (held.stemDirection() != -1 || held.beamCount() != 0 || held.unbeamedDurationBeats() != 1
                    || held.augmentationDots() > 1 || pairs.get(a) != b || a.stemDirection() != 1 || b.stemDirection() != 1
                    || a.beamCount() != 1 || b.beamCount() != 1 || a.augmentationDots() != 0 || b.augmentationDots() != 0
                    || Math.abs(r.get(0).positionInMeasure() - held.positionInMeasure()) > .03
                    || Math.abs(a.positionInMeasure() * 2 - held.positionInMeasure() - b.positionInMeasure()) > .16
                    || b.positionInMeasure() < .7) continue;
            var chord = new ArrayList<ScoreNoteEvent>();
            var release = new ArrayList<ScoreNoteEvent>();
            for (var n : top) {
                if (Math.abs(n.positionInMeasure() - held.positionInMeasure()) < .03) chord.add(n);
                else if (Math.abs(n.positionInMeasure() - b.positionInMeasure()) < .03) release.add(n);
            }
            boolean intact = held.augmentationDots() == 1 && r.get(0).durationBeats() == .5 && stray == 0;
            if (chord.size() + release.size() != top.size()) chord.clear();
            (intact ? clean : damaged).add(new Figure(held, a, b, chord, release));
        }
        if (clean.size() < 2) return;
        for (var f : damaged) for (var ref : clean) {
            if (!f.key().equals(ref.key())) continue;
            out.putIfAbsent(f.held, new Placement(0, 1.5, 1.5f));
            out.putIfAbsent(f.first, new Placement(.5, .5, 1.5f));
            out.putIfAbsent(f.last, new Placement(1, .5, 1.5f));
            if (!sameChord(f.chord, ref.chord, 1) || !sameChord(f.release, ref.release, .5)) continue;
            for (var n : f.chord) out.putIfAbsent(n, new Placement(0, 1, 1.5f));
        }
    }

    private static boolean sameChord(List<ScoreNoteEvent> a, List<ScoreNoteEvent> b, double duration) {
        if (a.size() < 2 || a.size() != b.size()) return false;
        for (var n : a)
            if (n.beamCount() != 1 || n.augmentationDots() != 0 || b.stream().noneMatch(m ->
                    m.staffStep() == n.staffStep() && m.stemDirection() == n.stemDirection()
                            && ScoreNoteTiming.writtenDurationBeats(m) == duration)) return false;
        return true;
    }


    static void place(List<ScoreNoteEvent> row, Map<ScoreNoteEvent, Placement> result) {
        for (int hand = 0; hand < 2; hand++) {
            var bass = new ArrayList<ScoreNoteEvent>();
            var line = new ArrayList<ScoreNoteEvent>();
            for (var n : row) {
                if (n.staffIndex() != hand) continue;
                if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                        || n.stemDirection() == 0 || n.tupletDivisor() != 1 || n.crossStaffBeam() && n.stemDirection() < 0
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || n.tiedFromPrevious() || ScoreNoteTiming.grace(n)
                        || NoteOrnament.tremoloBeams(n.articulations()) != 0 || result.containsKey(n)) {
                    bass.clear();
                    break;
                }
                (n.stemDirection() < 0 ? bass : line).add(n);
            }
            if (bass.size() != 4) continue;
            if (line.size() == 5 && line.stream().noneMatch(ScoreNoteEvent::crossStaffBeam))
                close(bass, line, result);
            else if (hand == 1 && line.size() == 2 && row.size() == 7) {
                for (var n : row) if (n.staffIndex() == 0) line.add(0, n);
                if (line.size() == 3) close(bass, line, result);
            }
        }
    }

    private static void close(List<ScoreNoteEvent> bass, List<ScoreNoteEvent> line,
            Map<ScoreNoteEvent, Placement> result) {
        float start = bass.get(0).positionInMeasure(), change = bass.get(2).positionInMeasure();
        if (start > .22f || change - start < .18f) return;
        int bottom = Math.min(bass.get(0).staffStep(), bass.get(1).staffStep());
        int top = Math.max(bass.get(0).staffStep(), bass.get(1).staffStep());
        if (bottom == top || bottom != Math.min(bass.get(2).staffStep(), bass.get(3).staffStep())
                || top != Math.max(bass.get(2).staffStep(), bass.get(3).staffStep())) return;
        for (int i = 0; i < 4; i++) {
            var n = bass.get(i);
            if (Math.abs(n.positionInMeasure() - (i < 2 ? start : change)) > .025f
                    || n.augmentationDots() != 0 || n.beamCount() > 1
                    || n.beamCount() == 0 && n.unbeamedDurationBeats() != 1) return;
        }
        // An eighth crossing staves can begin a complete dotted melody.
        // Keep its clock intact. The repeated dyad changes beneath its dot.
        if (line.size() == 3) {
            var a = line.get(0);
            var b = line.get(1);
            var c = line.get(2);
            if (a.staffIndex() == b.staffIndex() || b.staffIndex() != c.staffIndex()
                    || !a.crossStaffBeam() || !b.crossStaffBeam() || c.crossStaffBeam()
                    || a.stemDirection() != 1 || a.tupletDivisor() != 1 || a.tiedFromPrevious()
                    || a.kind() != ScoreNoteEvent.Kind.PITCHED || ScoreNoteTiming.grace(a)
                    || a.beamCount() != 1 || a.augmentationDots() != 0
                    || b.beamCount() != 1 || b.augmentationDots() != 1
                    || c.beamCount() != 2 || c.augmentationDots() != 0
                    || Math.abs(a.positionInMeasure() - start) > .025f
                    || b.positionInMeasure() < start + .15f || b.positionInMeasure() > change - .12f
                    || change < .55f || change > .78f || c.positionInMeasure() < change + .08f
                    || Math.min(b.staffStep(), c.staffStep()) <= top
                    || bass.get(0).beamCount() + bass.get(1).beamCount() != 0
                    || bass.get(2).beamCount() + bass.get(3).beamCount() != 1) return;
            for (int i = 0; i < 4; i++)
                result.put(bass.get(i), i < 2 ? new Placement(0, 1, 1.5f) : new Placement(1, .5, 1.5f));
            return;
        }
        // A sixteenth run starting on the repeated chord leaves one eighth
        // for the first attack. Both voices close independently at the bar.
        if (change > .5f || Math.abs(line.get(0).positionInMeasure() - start) > .025f
                || Math.abs(line.get(1).positionInMeasure() - change) > .025f
                || bass.get(2).beamCount() != 0 || bass.get(3).beamCount() != 0) return;
        float step = (line.get(4).positionInMeasure() - change) / 3;
        if (step < .10f || step > .20f || line.get(4).positionInMeasure() < .75f
                || change - start < 1.25f * step || change - start > 2.75f * step) return;
        for (int i = 0; i < line.size(); i++) {
            var n = line.get(i);
            if (n.staffStep() <= top || n.augmentationDots() != 0) return;
            if (i == 0) {
                double duration = ScoreNoteTiming.writtenDurationBeats(n);
                if (duration != 1 && duration != .5) return;
            } else if (n.beamCount() != 2
                    || Math.abs(n.positionInMeasure() - change - step * (i - 1)) > .25f * step) return;
        }
        for (int i = 0; i < bass.size(); i++)
            result.put(bass.get(i), i < 2 ? new Placement(0, .5, 1.5f) : new Placement(.5, 1, 1.5f));
        result.put(line.get(0), new Placement(0, .5, 1.5f));
        for (int i = 1; i < line.size(); i++)
            result.put(line.get(i), new Placement(.5 + (i - 1) * .25, .25, 1.5f));
    }
    // Two beamed eighths must fit the final quarter, even when the first
    // is moved sideways to clear a second in an opposing chord. Prove
    // both quarter attacks in both hands and the printed two-head beam.
    private static void closingSecond(List<ScoreNoteEvent> row, ScoreNoteEvent first,
            ScoreNoteEvent last, Map<ScoreNoteEvent, Placement> out) {
        if (row==null || row.size()<7 || row.size()>32 || first.staffIndex()!=last.staffIndex()
                || first.beamCount()!=1 || last.beamCount()!=1 || first.stemDirection()==0
                || first.stemDirection()!=last.stemDirection() || first.positionInMeasure()<.5f
                || last.positionInMeasure()<.75f || last.positionInMeasure()-first.positionInMeasure()<.1f
                || out.containsKey(first) || out.containsKey(last)) return;
        int opening=0, closing=0;
        boolean adjacent=false;
        float left=Float.NaN, right=Float.NaN;
        for (var n:row) {
            if (n.staffCount()!=2 || n.staffIndex()<0 || n.staffIndex()>1 || n.tupletDivisor()!=1
                    || n.augmentationDots()!=0 || n.crossStaffBeam() || n.kind()!=ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL || ScoreNoteTiming.grace(n)
                    || NoteOrnament.tremoloBeams(n.articulations())!=0 || n.leadingRestBeats()!=0
                    || n.followingRestBeats()!=0) return;
            if (n==first || n==last) continue;
            if (n.beamCount()!=0 || n.unbeamedDurationBeats()!=1) return;
            float x=n.positionInMeasure();
            if (x<.25f) {
                if (Float.isNaN(left)) left=x;
                if (Math.abs(x-left)>.04f) return;
                opening |= 1<<n.staffIndex();
            } else {
                if (Float.isNaN(right)) right=x;
                float delta=first.positionInMeasure()-x;
                if (Math.abs(x-right)>.04f || delta<.03f || delta>.19f) return;
                closing |= 1<<n.staffIndex();
                if (n.staffIndex()==first.staffIndex() && n.stemDirection()==-first.stemDirection()
                        && Math.abs(n.staffStep()-first.staffStep())==1) adjacent=true;
            }
        }
        if (opening!=3 || closing!=3 || !adjacent || right-left<.31f || right-left>.6f) return;
        out.put(first,new Placement(1,.5,2));
        out.put(last,new Placement(1.5,.5,2));
    }
}
