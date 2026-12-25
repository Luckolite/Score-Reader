// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Confirm partially merged augmentation dots from independent aligned parts. */
final class AlignedAugmentations {
    private AlignedAugmentations() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] ink, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (ink == null || w <= 0 || h <= 0 || ink.length != (long)w*h || staffs == null || staffs.size() < 3
                || score.meterChanges().size() != 1 || score.meterChanges().get(0).measureIndex() != 0
                || score.notes().stream().noneMatch(n -> n.augmentationDots() == 1
                        || n.beamCount() == 1 && n.stemDirection() == -1)) return score;
        var meter = score.meterChanges().get(0);
        double span = 4.0*meter.numerator()/meter.denominator();
        var raster = new Raster(ink, w, h);
        var rows = new ArrayList<List<Integer>>();
        for (var b : score.measures()) rows.add(new ArrayList<>());
        var notes = new ArrayList<>(score.notes());
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() < 0 || n.measureIndex() >= rows.size()) return score;
            rows.get(n.measureIndex()).add(i);
        }
        boolean changed = alternating(score, notes, staffs, raster, span);
        var aliases = new java.util.BitSet();
        for (int m = 0; m < rows.size(); m++) {
            var row = rows.get(m);
            if (row.size() < 3 || row.size() > 128 || score.measures().get(m).cadenceQuarterBeats() != 0) continue;
            var bar = score.measures().get(m);
            if (score.beamSource().groups().isEmpty() && score.rests().stream().noneMatch(
                    r -> r.measureIndex() == notes.get(row.get(0)).measureIndex()))
                changed |= reduction(row, notes, bar, staffs, raster, span);
            if (span == 3 && score.beamSource().groups().isEmpty())
                changed |= closeRepeatedPitch(row, notes, score.rests(), aliases, staffs, bar, raster);
            for (int i : row) {
                var n = score.notes().get(i);
                if (n.augmentationDots() != 0 || n.crossStaffBeam() || !eligible(n) || n.staffIndex() < 0 || n.staffIndex() >= staffs.size()
                        || n.staffCount() != staffs.size() || n.positionInMeasure() > .45f) continue;
                float gap = staffs.get(n.staffIndex()).gap();
                if (!(gap >= 10 && gap <= 34)) continue;
                double expected = n.unbeamedDurationBeats() * .5;
                int dotted = 0;
                var peers = new java.util.BitSet();
                int px = raster.x(n, bar);
                for (int j : row) {
                    var p = score.notes().get(j);
                    if (n.staffIndex() == p.staffIndex()) {
                        if (p.tupletDivisor() != 1 || p.leadingRestBeats() != 0 || p.followingRestBeats() != 0
                                || i != j && raster.x(p, bar) - px < 3.1f*gap || ScoreNoteTiming.grace(p)) {
                            expected = -1;
                            break;
                        }
                        expected += ScoreNoteTiming.writtenDurationBeats(p);
                    } else if (eligible(p) && Math.abs(px-raster.x(p, bar)) < 1.2f*gap
                            && p.unbeamedDurationBeats() == n.unbeamedDurationBeats()
                            && p.staffIndex() >= 0 && p.staffIndex() < staffs.size()) {
                        peers.set(p.staffIndex());
                        dotted += p.augmentationDots();
                    }
                }
                if (dotted == 0 || peers.cardinality() < 2 || expected != span
                        || score.rests().stream().anyMatch(r -> r.staffIndex() == n.staffIndex()
                        && r.measureIndex() == n.measureIndex())) continue;
                if (!raster.dot(px, Math.round(h*n.pageY()), gap, Math.round(w*bar.right()))) continue;
                notes.set(i, n.withBeamDotsAndStem(0, 1, n.stemDirection()));
                changed = true;
            }
        }
        if (!changed) return score;
        var updated = score.withNotes(notes, java.util.stream.IntStream.range(0, notes.size()).boxed().toList());
        if (aliases.isEmpty()) return updated.withClockContextSource(score.clockContextSource());
        var rests = new ArrayList<>(score.rests());
        for (int i = aliases.length()-1; i >= 0; i--) if (aliases.get(i)) rests.remove(i);
        return updated.withRests(rests)
                .withClockContextSource(score.clockContextSource().withoutRestAliases(aliases));
    }

    // Several independent half-plus-quarter parts can identify a false flag,
    // and a spurious rest under a closed voice in the line of text below it.
    private static boolean closeRepeatedPitch(List<Integer> row, List<ScoreNoteEvent> notes,
            List<ScoreRestEvent> rests, java.util.BitSet aliases, List<PlayingTechniqueDetector.Staff> staffs,
            MeasureRegion bar, Raster raster) {
        if (row.size() < 6 || row.size()%2 != 0) return false;
        var byStaff = new java.util.HashMap<Integer, List<Integer>>();
        for (int i : row) byStaff.computeIfAbsent(notes.get(i).staffIndex(), k -> new ArrayList<>()).add(i);
        int flagged = -1, rest = -1, last = -1;
        float early = -1, late = -1;
        for (var entry : byStaff.entrySet()) {
            int staff = entry.getKey();
            if (entry.getValue().size() != 2 || staff < 0 || staff >= staffs.size()) return false;
            var a = notes.get(entry.getValue().get(0));
            int id = entry.getValue().get(1);
            var b = notes.get(id);
            if (a.staffCount() != staffs.size() || b.staffCount() != staffs.size()
                    || !eligible(a) || a.unbeamedDurationBeats() != 2 || a.augmentationDots() != 0
                    || a.staffStep() != b.staffStep() || a.stemDirection() != -1 || b.stemDirection() != -1
                    || b.augmentationDots() != 0 || b.tupletDivisor() != 1 || b.tiedFromPrevious()
                    || b.kind() != ScoreNoteEvent.Kind.PITCHED || ScoreNoteTiming.grace(b)
                    || a.tiedFromPrevious() || a.crossStaffBeam() || b.crossStaffBeam() || b.boundaryTies() != 0
                    || a.leadingRestBeats() != 0 || a.followingRestBeats() != 0 || b.leadingRestBeats() != 0
                    || a.positionInMeasure() > .3f || b.positionInMeasure() < .53f) return false;
            if (early < 0) {
                early = a.positionInMeasure();
                late = b.positionInMeasure();
            } else if (Math.abs(early-a.positionInMeasure()) > .13f || Math.abs(late-b.positionInMeasure()) > .13f)
                return false;
            var line = staffs.get(staff);
            if (b.beamCount() == 1 && flagged < 0 && b.followingRestBeats() == 0
                    && raster.plainStem(raster.x(b, bar), Math.round(raster.h*b.pageY()), line.gap())) flagged = id;
            else if (b.beamCount() != 0 || b.unbeamedDurationBeats() != 1) return false;
            for (int i = 0; i < rests.size(); i++) {
                var r = rests.get(i);
                if (r.measureIndex() != b.measureIndex() || r.staffIndex() != staff) continue;
                if (rest >= 0 || r.durationBeats() != .5 || b.followingRestBeats() != .5
                        || r.pageY()*raster.h < line.bottom()+2.5f*line.gap()
                        || Math.abs(b.positionInMeasure()-r.positionInMeasure()) > .11f) return false;
                rest = i;
                last = id;
            }
        }
        if (flagged < 0) return false;
        notes.set(flagged, notes.get(flagged).withBeamAndStem(0, -1, 1));
        if (rest >= 0) {
            aliases.set(rest);
            notes.set(last, notes.get(last).withFollowingRest(0));
        }
        return true;
    }

    // Independently stemmed syllables can exchange parts between bars.
    // Require each dotted onset and each corrected flag in the image itself.
    private static boolean alternating(ScorePageInterpretation score, List<ScoreNoteEvent> notes,
            List<PlayingTechniqueDetector.Staff> staves, Raster image, double span) {
        if (notes.size() > 512 || !score.beamSource().groups().isEmpty()
                || notes.stream().noneMatch(n -> n.beamCount() == 2)) return false;
        record Phrase(int bar, int staff, int direction, List<Integer> row, List<Integer> flags) {}
        var phrases = new ArrayList<Phrase>();
        var voices = new java.util.HashMap<Long,List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != staves.size() || n.staffIndex() < 0 || n.staffIndex() >= staves.size()) return false;
            long key = ((long)n.measureIndex()<<32) | n.staffIndex();
            voices.computeIfAbsent(key,k -> new ArrayList<>()).add(i);
        }
        for (var row : voices.values()) {
            if (row.size() < 4 || row.size() > 12) continue;
            var first = notes.get(row.get(0));
            if (!eligible(first) || first.unbeamedDurationBeats() != 1 || first.positionInMeasure() > .25f) continue;
            var bar = score.measures().get(first.measureIndex());
            float g = staves.get(first.staffIndex()).gap();
            if (!(g >= 10 && g <= 32) || bar.cadenceQuarterBeats() != 0
                    || score.rests().stream().anyMatch(r -> r.measureIndex() == first.measureIndex()
                    && r.staffIndex() == first.staffIndex())) continue;
            int previous = image.x(first,bar);
            int next = image.x(notes.get(row.get(1)),bar);
            if (!image.dot(previous, Math.round(first.pageY()*image.h), g, next-Math.round(g), 3.4f)) continue;
            var flags = new ArrayList<Integer>();
            double duration = 1.5;
            for (int i = 0; i < row.size(); i++) {
                var n = notes.get(row.get(i));
                if (n.staffStep() != first.staffStep() || n.tupletDivisor() != 1 || n.tiedFromPrevious()
                        || n.stemDirection() != first.stemDirection() || n.boundaryTies() != 0 || n.crossStaffBeam()
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0 || ScoreNoteTiming.grace(n)
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || NoteOrnament.tremoloBeams(n.articulations()) != 0) break;
                if (i == 0) { flags.add(0); continue; }
                int x = image.x(n, bar);
                if (x-previous < 2.35*g || n.augmentationDots() != 0 || n.beamCount() < 1) break;
                int observed = image.flags(x, Math.round(n.pageY()*image.h), g, n.stemDirection());
                if (observed == 0 || observed != n.beamCount() && n.beamCount() < 3) break;
                previous = x;
                duration += observed == 1 ? .5 : .25;
                flags.add(observed);
            }
            if (flags.size() == row.size() && duration == span && flags.contains(1) && flags.contains(2))
                phrases.add(new Phrase(first.measureIndex(),first.staffIndex(),first.stemDirection(),row,flags));
        }
        boolean changed = false;
        for (var phrase : phrases) {
            if (phrases.stream().noneMatch(p -> p.staff != phrase.staff && p.bar != phrase.bar
                    && p.direction == -phrase.direction && p.flags.equals(phrase.flags))) continue;
            for (int i = 0; i < phrase.row.size(); i++) {
                int id = phrase.row.get(i);
                var n = notes.get(id);
                int beams = phrase.flags.get(i);
                if (n.beamCount() == beams && (i != 0 || n.augmentationDots() == 1)) continue;
                notes.set(id,n.withBeamDotsAndStem(beams,i == 0 ? 1 : 0,n.stemDirection()));
                changed = true;
            }
        }
        return changed;
    }

    // In a choral reduction, opposite stems can reproduce two independent
    // parts. Confirm both melodic lines and the number of printed rails.
    private static boolean reduction(List<Integer> row, List<ScoreNoteEvent> notes, MeasureRegion bar,
            List<PlayingTechniqueDetector.Staff> staffs, Raster raster, double span) {
        if (staffs.size() < 4 || row.size() < 12) return false;
        var parts = new ArrayList<List<Integer>>();
        for (var s : staffs) parts.add(new ArrayList<>());
        for (int i : row) {
            var n = notes.get(i);
            if (n.staffCount() != parts.size() || n.staffIndex() < 0 || n.staffIndex() >= parts.size()
                    || n.tupletDivisor() != 1 || n.augmentationDots() != 0 || n.stemDirection() == 0
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0 || n.crossStaffBeam()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.boundaryTies() != 0 || ScoreNoteTiming.grace(n)
                    || n.beamCount() == 0 && n.unbeamedDurationBeats() != 1
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0) return false;
            parts.get(n.staffIndex()).add(i);
        }
        boolean changed = false;
        for (int s = 0; s < parts.size(); s++) {
            var pair = parts.get(s);
            if (pair.size() < 6 || pair.size()%2 != 0) continue;
            float gap = staffs.get(s).gap();
            if (!(gap >= 10 && gap <= 32)) continue;
            var up = new ArrayList<Integer>();
            var down = new ArrayList<Integer>();
            for (int i : pair) (notes.get(i).stemDirection() > 0 ? up : down).add(i);
            if (up.size() != down.size()) continue;
            var high = witness(up,parts,notes,raster,bar,gap,span);
            var low = witness(down,parts,notes,raster,bar,gap,span);
            if (high == null || low == null || high == low) continue;
            for (int j = 0; j < up.size(); j++) {
                var a = notes.get(up.get(j));
                var b = notes.get(down.get(j));
                var p = notes.get(high.get(j));
                var q = notes.get(low.get(j));
                if (p.beamCount() != q.beamCount() || Math.abs(raster.x(a,bar)-raster.x(b,bar)) > .45*gap) continue;
                for (var line : List.of(up,down)) {
                    int id = line.get(j);
                    var n = notes.get(id);
                    if (n.beamCount() <= p.beamCount() || n.tiedFromPrevious()) continue;
                    int x = raster.x(n,bar), y = Math.round(n.pageY()*raster.h);
                    if (p.beamCount() == 0) {
                        if (n.beamCount() != 1 || n.stemDirection() != -1 || !raster.clearTail(x,y,gap)) continue;
                        notes.set(id,n.withBeamAndStem(0,-1,1));
                    } else {
                        if (j == 0 || notes.get(line.get(j-1)).beamCount() != 1
                                || !raster.singleRail(raster.x(notes.get(line.get(j-1)),bar),x,y,n.stemDirection(),gap)) continue;
                        notes.set(id,n.withBeamAndStem(1,n.stemDirection(),0));
                    }
                    changed = true;
                }
            }
        }
        return changed;
    }

    private static List<Integer> witness(List<Integer> line, List<List<Integer>> parts, List<ScoreNoteEvent> notes,
            Raster raster, MeasureRegion bar, float gap, double span) {
        outer: for (var part : parts) {
            if (part.size() != line.size()) continue;
            int offset = 0, prev = -1;
            double time = 0;
            for (int j=0;j<line.size();j++) {
                var a = notes.get(line.get(j));
                var b = notes.get(part.get(j));
                int delta = a.staffStep()+a.clefBottomDiatonic()-b.staffStep()-b.clefBottomDiatonic();
                if (j == 0) offset = delta;
                int x = raster.x(b,bar);
                if (delta != offset || delta%7 != 0 || b.beamCount() > 1
                        || Math.abs(raster.x(a,bar)-x) > .85*gap || x-prev < 1.5*gap) continue outer;
                prev = x;
                time += b.beamCount() == 1 ? .5 : 1;
            }
            if (time == span) return part;
        }
        return null;
    }

    private static boolean eligible(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.beamCount() == 0 && n.stemDirection() != 0
                && n.tupletDivisor() == 1 && !n.tiedFromPrevious() && n.augmentationDots() <= 1
                && (n.unbeamedDurationBeats() == 1 || n.unbeamedDurationBeats() == 2)
                && !ScoreNoteTiming.grace(n);
    }

    private record Raster(byte[] ink, int w, int h) {
        int x(ScoreNoteEvent n, MeasureRegion bar) {
            return Math.round(w*(bar.left()+n.positionInMeasure()*(bar.right()-bar.left())));
        }

        boolean dark(int x, int y) {
            return x >= 0 && y >= 0 && x < w && y < h && (ink[y*w+x]&255) < 115;
        }

        boolean plainStem(int x, int y, float g) {
            if (!(g >= 10 && g <= 34) || y+3.8f*g >= h || x+g >= w) return false;
            for (int i = x-Math.round(.75f*g); i <= x; i++) {
                int height = 0;
                for (int j = y; j < y+3*g; j++) if (dark(i, j)) height++;
                if (height < 2.5f*g) continue;
                int flag = 0;
                for (int j = y+Math.round(1.75f*g); j < y+3.6f*g; j++) {
                    int mass = 0;
                    for (int k = i+Math.round(.25f*g); k < i+g; k++) if (dark(k, j)) mass++;
                    if (mass >= .10f*g && mass < .63f*g) flag++;
                }
                if (flag < .4f*g) return true;
            }
            return false;
        }

        boolean clearTail(int x, int y, float gap) {
            for (int i=x-Math.round(.65f*gap); i<x-.2*gap; i++) {
                int height=0, side=0;
                for (int v=y+Math.round(.65f*gap); v<y+2.6*gap; v++) {
                    if (dark(i,v) || dark(i+1,v)) height++;
                    for (int u=i+Math.round(.25f*gap); u<=i+gap; u++) if (dark(u,v)) side++;
                }
                if (height > gap && side < .065*gap*gap) return true;
            }
            return false;
        }

        boolean singleRail(int start, int end, int y, int stem, float gap) {
            if (end-start < 2.8*gap || end-start > 8*gap) return false;
            int evidence=0;
            for (int j=0;j<5;j++) {
                int x=start+(end-start)*(j+3)/10;
                int run=0, rails=0;
                for (int d=Math.round(.85f*gap);d<=3.45*gap;d++) {
                    if (dark(x,y-d*stem)) { run++; continue; }
                    if (run > .65*gap) return false;
                    if (run > .24*gap) rails++;
                    run=0;
                }
                if (run > .24*gap) rails++;
                if (rails > 1) return false;
                if (rails == 1) evidence++;
            }
            return evidence >= 4;
        }


        int flags(int x, int y, float g, int stem) {
            int one = 0, two = 0;
            int base = x + Math.round((stem > 0 ? .8f : -.16f)*g);
            for (int u = base; u <= base+.28*g; u++) {
                int runs = 0, start = -1;
                for (int i = Math.round(1.1f*g); i <= 4.25*g; i++) {
                    if (dark(u,y-stem*i)) { if (start < 0) start = i; continue; }
                    if (start < 0) continue;
                    if (i-start >= .32*g && i-start <= 1.1*g) runs++;
                    start = -1;
                }
                if (runs == 1) one++;
                if (runs == 2) two++;
            }
            return one >= .2*g ? 1 : two >= .2*g ? 2 : 0;
        }

        boolean dot(int x, int y, float g, int edge) {
            return dot(x,y,g,edge,2.64f);
        }

        boolean dot(int x, int y, float g, int edge, float reach) {
            int r = Math.max(1, Math.round(.12f*g)), outer = Math.round(.32f*g);
            for (int i=x+Math.round(.96f*g); i<Math.min(edge-outer, x+reach*g); i++) {
                for (int j=y-Math.round(.84f*g); j<y+.84f*g; j++) {
                    if (!dark(i, j)) continue;
                    int core = 0, border = 0;
                    for (int k=-r; k<=r; k++) {
                        for (int q=-r; q<=r; q++) if (dark(i+k, j+q)) core++;
                        if (dark(i+k, j-outer)) border++;
                        if (dark(i+k, j+outer)) border++;
                        if (dark(i+outer, j+k)) border++;
                        if (dark(i-outer, j+k)) border++;
                    }
                    if (core >= .92f*(2*r+1)*(2*r+1) && border <= 2*r+2) return true;
                }
            }
            return false;
        }
    }
}
