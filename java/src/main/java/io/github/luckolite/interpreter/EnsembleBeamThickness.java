// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;

/** Check thick, partly merged double beams against the complete row of attacks. */
final class EnsembleBeamThickness {
    private EnsembleBeamThickness() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = page.notes();
        if (staffs.size() < 3 || staffs.size() > 8 || notes.size() > 1024 || page.meterChanges().isEmpty()
                || g == null || g.length != (long) w * h) return page;
        var rows = new TreeMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() == staffs.size())
                rows.computeIfAbsent(n.measureIndex()*8+n.staffIndex(), unused -> new ArrayList<>()).add(i);
        }
        var removed = new BitSet();
        var corrected = new BitSet();
        for (var row : rows.values()) {
            if (row.size() < 4 || row.size() > 17) continue;
            row.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var first = notes.get(row.get(0));
            int m = first.measureIndex();
            var bar = page.measures().get(m);
            float s = staffs.get(first.staffIndex()).gap(), width = (bar.right() - bar.left()) * w;
            if (!(s >= 11 && s <= 30) || bar.cadenceQuarterBeats() != 0
                    || page.rests().stream().anyMatch(r -> r.measureIndex() == m
                        && r.staffIndex() == first.staffIndex())) continue;
            int units = 0;
            for (var change : page.meterChanges())
                if (change.measureIndex() <= m) units = Math.round(4 * change.quarterBeats());
            if (units < 8 || units > 16) continue;
            int sum = 0, ghost = -1;
            boolean valid = true;
            for (int i : row) {
                var p = notes.get(i);
                if (p.beamCount() < 1 || p.beamCount() > 2 || p.augmentationDots() != 0
                        || p.tupletDivisor() != 1 || p.followingRestBeats() != 0 || p.leadingRestBeats() != 0
                        || p.crossStaffBeam() || p.kind() != ScoreNoteEvent.Kind.PITCHED
                        || p.visualSize() != ScoreNoteEvent.VisualSize.FULL || ScoreNoteTiming.grace(p)) {
                    valid = false;
                    break;
                }
                if (p.stemDirection() == 0) {
                    if (ghost >= 0 || p.beamCount() != 2 || p.tiedFromPrevious() || p.boundaryTies() != 0
                            || p.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                            || p.articulations() != 0 || page.clockContextSource().ownsNote(i)) valid = false;
                    ghost = i;
                }
                sum += 3 - p.beamCount();
            }
            if (!valid || sum != units + 1) continue;
            // Either one head is inside the beam or one shared beam was overlooked.
            // Require a single melody after excluding the possible alias.
            int prev = -1;
            for (int index : row) {
                if (index == ghost) continue;
                if (prev >= 0 && (notes.get(index).positionInMeasure() - notes.get(prev).positionInMeasure())
                        * width < .9f * s) valid = false;
                prev = index;
            }
            if (!valid) continue;
            if (ghost >= 0) {
                var p = notes.get(ghost);
                row.remove(Integer.valueOf(ghost));
                for (int j = 0; j+1 < row.size(); j++) {
                    var a = notes.get(row.get(j));
                    var b = notes.get(row.get(j+1));
                    if (a.beamCount() != 2 || b.beamCount() != 2 || a.stemDirection() != b.stemDirection()
                            || Math.abs(p.positionInMeasure()-a.positionInMeasure())*width > .24f*s
                            || (p.staffStep()-a.staffStep())*a.stemDirection() != 7) continue;
                    float distance = (a.pageY()-p.pageY())*h*a.stemDirection()/s;
                    if (distance < 3 || distance > 4) continue;
                    int x = Math.round(bar.left()*w+a.positionInMeasure()*width);
                    int end = Math.round(bar.left()*w+b.positionInMeasure()*width);
                    if (doubleBeam(g, w, h, x, end, Math.round(a.pageY()*h), s, a.stemDirection())) removed.set(ghost);
                }
            } else {
                for (int j = 1; j+1 < row.size(); j++) {
                    var a = notes.get(row.get(j-1));
                    var b = notes.get(row.get(j));
                    var c = notes.get(row.get(j+1));
                    if (a.beamCount() != 2 || b.beamCount() != 1 || c.beamCount() != 1
                            || a.stemDirection() != b.stemDirection() || b.stemDirection() != c.stemDirection()
                            || a.staffStep() != b.staffStep() || page.clockContextSource().ownsNote(row.get(j))) continue;
                    int x = Math.round(bar.left()*w+a.positionInMeasure()*width);
                    int mid = Math.round(bar.left()*w+b.positionInMeasure()*width);
                    int end = Math.round(bar.left()*w+c.positionInMeasure()*width);
                    int y = Math.round(b.pageY()*h);
                    if (Math.abs((mid-x)-(end-mid)) > .4f*s) continue;
                    if (doubleBeam(g, w, h, x, mid, y, s, b.stemDirection())
                            && !doubleBeam(g, w, h, mid, end, y, s, b.stemDirection())) {
                        corrected.set(row.get(j));
                        break;
                    }
                }
            }
        }
        if (removed.isEmpty() && corrected.isEmpty()) return page;
        var fixed = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) if (!removed.get(i)) {
            var n = notes.get(i);
            fixed.add(corrected.get(i) ? n.withBeamCount(2) : n);
            owners.add(i);
        }
        return page.withNotes(fixed, owners).withClockContextSource(page.clockContextSource().withoutUnownedNotes(removed));
    }

    private static boolean shaft(byte[] g, int w, int x, int y, float gap, int dir) {
        for (int offset = Math.round(.32f * gap); offset <= .75f * gap; offset++) {
            int ink = 0;
            for (int j = 6; j <= 25; j++) {
                int p = (y - dir * Math.round(j * .1f * gap)) * w + x + dir * offset;
                if ((g[p] & 255) < 155 || (g[p+1] & 255) < 155) ink++;
            }
            if (ink >= 17) return true;
        }
        return false;
    }

    static boolean doubleBeam(byte[] g, int w, int h, int x, int end, int y, float gap, int dir) {
        if (x < gap || end + gap >= w || y < 6*gap || y + 6*gap >= h
                || end-x < 1.4f*gap || end-x > 3.4f*gap) return false;
        if (!shaft(g, w, x, y, gap, dir) || !shaft(g, w, end, y, gap, dir)) return false;
        int radius = Math.round(.76f*gap);
        for (int i = 1; i <= 5; i++) {
            int u = Math.round(x + i*(end-x)/6f + dir*.52f*gap);
            boolean covered = false;
            for (int j = 28; j <= 43; j++) {
                int v = y - dir*Math.round(.1f*j*gap);
                int hits = 0;
                for (int k = -radius; k <= radius; k++) if ((g[(v+k)*w+u] & 255) < 155) hits++;
                if (hits >= 2*radius - 1) { covered = true; break; }
            }
            if (!covered) return false;
        }
        return true;
    }
}
