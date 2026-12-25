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
        boolean changed = false;
        var aliases = new java.util.BitSet();
        for (int m = 0; m < rows.size(); m++) {
            var row = rows.get(m);
            if (row.size() < 3 || row.size() > 128 || score.measures().get(m).cadenceQuarterBeats() != 0) continue;
            var bar = score.measures().get(m);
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

        boolean dot(int x, int y, float g, int edge) {
            int r = Math.max(1, Math.round(.12f*g)), outer = Math.round(.32f*g);
            for (int i=x+Math.round(.96f*g); i<Math.min(edge-outer, x+2.64f*g); i++) {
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
