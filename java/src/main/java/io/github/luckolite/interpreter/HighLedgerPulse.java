// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Confirm sixteenths by the pair of continuous bands across four long stems.
 * Detached ledger lines can otherwise add or subtract flags or suggest tremolo. */
final class HighLedgerPulse {
    private HighLedgerPulse() {}

    static ScorePageInterpretation apply(ScorePageInterpretation s, byte[] ink, int w, int h) {
        if (ink == null || w <= 0 || h <= 0 || ink.length != (long)w*h || s.notes().size() < 13
                || !s.meterChanges().isEmpty() || s.openingPickup() || !s.beamSource().groups().isEmpty()
                || s.notes().stream().filter(n -> n.staffStep() >= 11).limit(3).count() < 3) return s;
        var rows = new ArrayList<List<Integer>>();
        for (var b : s.measures()) rows.add(new ArrayList<>());
        for (int i = 0; i < s.notes().size(); i++) {
            var n = s.notes().get(i);
            if (n.staffCount() != 1 || n.measureIndex() < 0 || n.measureIndex() >= rows.size()) return s;
            rows.get(n.measureIndex()).add(i);
        }
        var notes = new ArrayList<>(s.notes());
        boolean full = false, partial = false;
        for (int m = 0; m < rows.size(); m++) {
            var row = rows.get(m);
            if (row.size() < 3 || row.size() > 16) continue;
            var b = s.measures().get(m);
            float g = (b.bottom() - b.top()) * h / 8;
            if (!(g >= 10 && g <= 30) || b.cadenceQuarterBeats() != 0) continue;
            row.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var members = row.stream().map(notes::get).toList();
            if (members.stream().anyMatch(n -> n.kind() != ScoreNoteEvent.Kind.PITCHED || n.augmentationDots() != 0
                    || n.tupletDivisor() != 1 || n.boundaryTies() != 0 || n.tiedFromPrevious()
                    || n.crossStaffBeam() || ScoreNoteTiming.grace(n) || n.leadingRestBeats() != 0
                    || n.unbeamedDurationBeats() > 1 || n.beamCount() > 3)) continue;
            if (members.stream().skip(1).anyMatch(n -> n.followingRestBeats() != 0)) continue;
            int bar = m;
            var rests = s.rests().stream().filter(r -> r.measureIndex() == bar).toList();
            var scan = new Raster(ink, w, h, b, g);
            // Several owners may share a single shaft. Count each column once.
            var lane = new ArrayList<ScoreNoteEvent>();
            for (var n : members) {
                if (lane.isEmpty() || scan.x(n) - scan.x(lane.get(lane.size()-1)) > .6f*g) lane.add(n);
            }
            if (lane.size() == 3 || lane.size() == 4) {
                if (rests.isEmpty() && lane.get(0).followingRestBeats() == 0 && lane.get(0).positionInMeasure() > .35f
                        && lane.get(0).staffStep() >= 10)
                    scan.croppedTail(lane, members, row, notes);
                continue;
            }
            if (lane.size() != 5 && lane.size() != 8) continue;
            var first = lane.get(0);
            if (first.positionInMeasure() > .21f || lane.get(lane.size()-1).positionInMeasure() < .76f
                    || !scan.doubleRail(lane.subList(lane.size()-4, lane.size()))) continue;
            if (lane.size() == 8) {
                if (first.followingRestBeats() != 0 || !rests.isEmpty() || !scan.doubleRail(lane.subList(0, 4))) continue;
                full = true;
            } else {
                if (first.staffStep() < 10 || lane.get(1) != members.get(1) || !scan.shaft(first)
                        || lane.get(1).positionInMeasure() - first.positionInMeasure() < .23f) continue;
                if (rests.isEmpty()) {
                    if (first.followingRestBeats() != 0 || first.leadingRestBeats() != 0
                            || first.beamCount() > 1 || first.unbeamedDurationBeats() > 1) continue;
                } else if (rests.size() != 1 || rests.get(0).durationBeats() != .5
                        || first.followingRestBeats() != .5 || first.beamCount() != 1
                        || rests.get(0).positionInMeasure() <= first.positionInMeasure()
                        || rests.get(0).positionInMeasure() >= lane.get(1).positionInMeasure()) continue;
                partial = true;
            }
            for (int i = 0; i < members.size(); i++) {
                var n = members.get(i);
                int flags = lane.size() == 5 && i == 0 ? (rests.isEmpty() ? 0 : 1) : 2;
                if (n.staffStep() >= 11 && NoteOrnament.tremoloBeams(n.articulations()) > 0
                        && scan.ledgerMarks(n)) n = n.withArticulations(NoteOrnament.withTremolo(n.articulations(), 0));
                notes.set(row.get(i), n.withBeamAndStem(flags, -1, flags == 0 ? 1 : 0));
            }
        }
        if (!full || !partial) return s;
        return s.withNotes(notes, java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)));
    }

    private record Raster(byte[] ink, int w, int h, MeasureRegion bar, float g) {
        int x(ScoreNoteEvent n) {
            return Math.round((bar.left() + n.positionInMeasure() * (bar.right()-bar.left())) * w);
        }

        boolean shaft(ScoreNoteEvent n) {
            int y = Math.round(h*n.pageY()), end = y + Math.round(3.6f*g);
            if (y < 0 || end >= h) return false;
            int center = x(n);
            for (int i = Math.max(0, center-Math.round(g*.55f)); i < Math.min(w, center+.55f*g); i++) {
                int hits = 0;
                for (int j = y; j < end; j++) if ((ink[j*w+i]&255) < 143) hits++;
                if (hits >= 2.65f*g) return true;
            }
            return false;
        }

        boolean ledgerMarks(ScoreNoteEvent n) {
            int start = Math.round(h*n.pageY()+.8f*g);
            if (start < 0) return false;
            int bands = 0, previous = -h;
            for (int y = start; y < Math.min(h, start+2.8f*g); y++) {
                int mass = 0;
                for (int i = Math.max(0, x(n)-Math.round(g)); i < Math.min(w, x(n)+g); i++)
                    if ((ink[y*w+i]&255) < 132) mass++;
                if (mass < 1.08f*g) continue;
                if (y-previous > .35f*g) bands++;
                previous = y;
            }
            return bands >= NoteOrnament.tremoloBeams(n.articulations());
        }

        // Preserve vacant slots under a cropped downstroke and a separate
        // four-stem beam. Neither an unseen pitch nor a literal rest is added.
        void croppedTail(List<ScoreNoteEvent> lane, List<ScoreNoteEvent> members,
                List<Integer> row, List<ScoreNoteEvent> notes) {
            int from = x(lane.get(0)), to = x(lane.get(lane.size()-1));
            if (to-from < 6*g || to-from > 16*g || !doubleRail(from, to)) return;
            int top = Math.round(bar.top()*h + 2*g);
            if (top < 3*g || top > h) return;
            int starts = 0, last = -w;
            for (int i = Math.max(0, Math.round(bar.left()*w)); i < from-3*g; i++) {
                if (!highStem(i, top)) continue;
                if (i-last > g) starts++;
                last = i;
            }
            if (starts != 1) return;
            for (int i = 0; i < 4; i++) {
                int center = from + Math.round(i*(to-from)/3f);
                int dx = Math.round(.65f*g);
                boolean seen = false;
                for (int j = Math.max(0, center-dx); j < Math.min(w, center+dx); j++)
                    if (highStem(j, top)) seen = true;
                if (!seen) return;
            }
            int prev = -1;
            for (var n : lane) {
                float slot = 3f*(x(n)-from)/(to-from);
                if (Math.abs(slot-Math.round(slot)) > .2f || Math.round(slot) <= prev) return;
                prev = Math.round(slot);
            }
            int previous = -1;
            for (int i = 0; i < members.size(); i++) {
                var n = members.get(i);
                int slot = Math.round(3f*(x(n)-from)/(to-from));
                var placed = n.withBeamAndStem(2, -1, 0).withLeadingRest(slot == 0 ? 1 : 0);
                notes.set(row.get(i), placed);
                if (slot > 0 && previous+1 < slot) {
                    int j = i-1;
                    while (j >= 0 && Math.round(3f*(x(members.get(j))-from)/(to-from)) == previous) {
                        int id = row.get(j--);
                        notes.set(id, notes.get(id).withFollowingRest(.25f*(slot-previous-1)));
                    }
                }
                previous = slot;
            }
        }

        boolean highStem(int i, int top) {
            int hits = 0;
            for (int y = 0; y < top; y++) if ((ink[y*w+i]&255) < 168) hits++;
            return hits > .65f*top;
        }

        boolean doubleRail(List<ScoreNoteEvent> row) {
            int from = x(row.get(0)), to = x(row.get(3));
            if (from < 0 || to >= w || to - from < 5*g || to - from > 16*g) return false;
            for (int i = 1; i <= 3; i++) {
                int step = x(row.get(i)) - x(row.get(i-1));
                if (step < .18f*(to-from) || step > .49f*(to-from)) return false;
            }
            return doubleRail(from, to);
        }

        boolean doubleRail(int from, int to) {
            if (from < 0 || to >= w || to <= from) return false;
            int lower = Math.round((bar.top()+bar.bottom()) * h/2 - g);
            int upper = Math.min(h-1, Math.round(bar.bottom()*h));
            if (lower < 0 || lower >= upper) return false;
            int hits = 0;
            double sumX = 0, sumY = 0, sumXX = 0, sumXY = 0, sumYY = 0;
            for (int i = 1; i <= 27; i++) {
                int px = from + Math.round((to-from)*i/28f);
                float center = pairedBand(px, lower, upper);
                if (center < 0) continue;
                hits++;
                sumX += i;
                sumY += center;
                sumXX += i*i;
                sumXY += i*center;
                sumYY += center*center;
            }
            if (hits < 18) return false;
            double slope = (sumXY - sumX*sumY/hits)/(sumXX - sumX*sumX/hits);
            double residual = sumYY - sumY*sumY/hits - slope*(sumXY - sumX*sumY/hits);
            return Math.abs(slope * 28) < .45*(to-from) && residual < hits*.04*g*g;
        }

        float pairedBand(int x, int from, int to) {
            int start = -1;
            float prior = -1, pair = -1;
            for (int y = from; y <= to; y++) {
                if ((ink[y*w+x]&255) < 110) {
                    if (start < 0) start = y;
                } else if (start >= 0) {
                    if (y-start >= .28f*g && y-start < .68f*g) {
                        float center = (start+y-1)*.5f;
                        if (prior >= 0 && center-prior >= .53f*g && center-prior <= 1.18f*g) {
                            if (pair >= 0) return -1;
                            pair = (center+prior)*.5f;
                        }
                        prior = center;
                    }
                    start = -1;
                }
            }
            return pair;
        }
    }
}
