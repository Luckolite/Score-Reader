// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Recheck short figures only inside a triple-time strip with independent beam evidence. */
final class InkedTriplePhrases {
    private InkedTriplePhrases() {}

    static ScorePageInterpretation apply(ScorePageInterpretation s, byte[] ink, int w, int h) {
        if (ink == null || w <= 0 || h <= 0 || ink.length != (long)w*h) return s;
        var rows = new ArrayList<List<Integer>>();
        for (var b : s.measures()) rows.add(new ArrayList<>());
        for (int i = 0; i < s.notes().size(); i++) {
            int bar = s.notes().get(i).measureIndex();
            if (bar < 0 || bar >= rows.size() || s.notes().get(i).staffCount() != 1) return s;
            rows.get(bar).add(i);
        }
        var notes = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        var rests = new ArrayList<>(s.rests());
        for (int m = 0; m < rows.size(); m++) {
            var row = rows.get(m);
            var b = s.measures().get(m);
            float gap = (b.bottom()-b.top()) * h/8;
            var lane = new ArrayList<ScoreNoteEvent>();
            for (int i : row) lane.add(s.notes().get(i));
            int bar = m;
            if (row.size() == 2 && gap >= 10 && gap <= 30 && ScoreNoteTiming.grace(lane.get(0))) {
                var local = rests.stream().filter(r -> r.measureIndex() == bar).toList();
                if (local.size() == 1) new Scan(new ManuscriptRailClock.Rails(ink, w, h, b, gap))
                        .terminalQuarters(lane, local.get(0));
            }
            if (gap >= 10 && gap <= 30 && row.size() >= 2 && row.size() <= 6
                    && s.rests().stream().noneMatch(r -> r.measureIndex() == bar)
                    && lane.stream().allMatch(n -> n.tupletDivisor() == 1 && n.kind() == ScoreNoteEvent.Kind.PITCHED
                    && !n.tiedFromPrevious() && n.boundaryTies() == 0 && !ScoreNoteTiming.grace(n))) {
                var scan = new Scan(new ManuscriptRailClock.Rails(ink, w, h, b, gap));
                scan.straightQuarters(lane);
                scan.flags(lane);
                scan.restPair(lane, row, rests);
                scan.ledgerTail(lane, row);
                scan.openHalf(lane, row);
            }
            notes.addAll(lane);
            owners.addAll(row);
        }
        return s.withNotes(notes, owners).withRests(rests);
    }

    // The held note can be centered on the bar. The opposite stems must
    // independently fill all three beats without any rest or overlapping chord.
    static void place(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests,
            java.util.Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        if (!rests.isEmpty() || row.size() < 4 || row.size() > 7 || row.get(0).staffCount() != 1) return;
        ScoreNoteEvent sustained = null;
        double total = 0;
        float left = 1, right = 0;
        for (var n : row) {
            if (n.staffCount() != 1 || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.tupletDivisor() != 1
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0 || n.tiedFromPrevious()
                    || n.boundaryTies() != 0 || ScoreNoteTiming.grace(n)) return;
            if (n.stemDirection() < 0 && n.unbeamedDurationBeats() == 2 && n.augmentationDots() == 1
                    && n.beamCount() == 0 && sustained == null && Math.abs(n.positionInMeasure()-.5f) < .1f) {
                sustained = n;
                continue;
            }
            if (n.stemDirection() != 1 || n.positionInMeasure() - right < .07f
                    || n.augmentationDots() != 0 || n.beamCount() > 1) return;
            total += ScoreNoteTiming.writtenDurationBeats(n);
            left = Math.min(left, n.positionInMeasure());
            right = n.positionInMeasure();
        }
        if (total != 3 || sustained == null || left > .2f || right < .75f) return;
        for (var n : row) if (n != sustained && n.staffStep() < sustained.staffStep()+4) return;
        double onset = 0;
        for (var n : row) {
            if (n == sustained) out.put(n, new GrandStaffPulseClock.Placement(0, 3, 3));
            else {
                double length = ScoreNoteTiming.writtenDurationBeats(n);
                out.put(n, new GrandStaffPulseClock.Placement(onset, length, 3));
                onset += length;
            }
        }
    }

    private record Scan(ManuscriptRailClock.Rails raster) {
        int x(ScoreNoteEvent n) { return raster.x(n); }
        int y(ScoreNoteEvent n) { return Math.round(raster.h()*n.pageY()); }
        boolean ink(int x, int y) {
            return x >= 0 && x < raster.w() && y >= 0 && y < raster.h()
                    && (raster.ink()[y*raster.w()+x]&255) < 135;
        }

        int vertical(int x, int y1, int y2, int radius) {
            int best = 0;
            for (int i = x-radius; i <= x+radius; i++) {
                int hits = 0;
                for (int y = y1; y < y2; y++) if (ink(i, y)) hits++;
                best = Math.max(best, hits);
            }
            return best;
        }

        boolean flag(ScoreNoteEvent n) {
            int g = Math.round(raster.gap());
            for (int start = y(n) - 3*g; start <= y(n) - 2*g; start++) {
                int hits = 0;
                for (int j = 0; j < g; j++) {
                    int px = x(n) - g/3 + j;
                    if (ink(px-1, start+j) && ink(px+1, start+j)) hits++;
                }
                if (hits >= .8f*g) return true;
            }
            return false;
        }

        void terminalQuarters(List<ScoreNoteEvent> lane, ScoreRestEvent end) {
            var first = lane.get(0);
            var second = lane.get(1);
            if (end.staffCount() != 1 || end.kind() != ScoreRestEvent.Kind.LITERAL
                    || end.durationBeats() != 1 || end.positionInMeasure() < .64f
                    || first.positionInMeasure() > .24f || second.positionInMeasure() < .3f
                    || second.positionInMeasure() > .57f || first.followingRestBeats() != 0
                    || second.followingRestBeats() != 1 || first.articulations() != NoteOrnament.GRACE
                    || ScoreNoteTiming.grace(second)) return;
            int g = Math.round(raster.gap());
            for (var n : lane) {
                if (n.staffCount() != 1 || n.augmentationDots() != 0 || n.beamCount() != 0
                        || n.unbeamedDurationBeats() != 1 || n.tupletDivisor() != 1 || n.leadingRestBeats() != 0
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.tiedFromPrevious() || n.boundaryTies() != 0
                        || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || vertical(x(n), y(n)+g/2, y(n)+5*g/2, g/3) < 1.75f*g) return;
                int mass = 0;
                for (int dx = -g/2; dx <= g/2; dx++) for (int dy = -g/3; dy <= g/3; dy++)
                    if (ink(x(n)+dx, y(n)+dy)) mass++;
                if (mass < .35f*g*g) return;
            }
            lane.set(0, first.withArticulations(0));
        }

        void straightQuarters(List<ScoreNoteEvent> lane) {
            if (lane.size() != 3 || lane.get(0).positionInMeasure() > .25f
                    || lane.get(2).positionInMeasure() < .69f || lane.get(2).beamCount() == 0) return;
            int g = Math.round(raster.gap());
            for (int i = 0; i < 3; i++) {
                var n = lane.get(i);
                if (n.stemDirection() < 0 || n.augmentationDots() != 0 || n.staffStep() >= 4
                        || i < 2 && (n.beamCount() != 0 || n.unbeamedDurationBeats() != 1)
                        || i > 0 && x(n)-x(lane.get(i-1)) < 1.5f*g || flag(n)
                        || vertical(x(n), y(n)-3*g, y(n)-g/2, g/3) < 1.55f*g) return;
            }
            for (int i = 0; i < lane.size(); i++) lane.set(i, lane.get(i).withBeamAndStem(0, 1, 1));
        }

        void flags(List<ScoreNoteEvent> lane) {
            if (lane.size() != 5) return;
            var held = lane.get(2);
            if (held.augmentationDots() != 1 || held.unbeamedDurationBeats() != 4
                    || held.beamCount() != 0 || held.staffStep() >= lane.get(0).staffStep()-3) return;
            for (int i : new int[]{0, 1, 3, 4}) {
                var n = lane.get(i);
                if (n.staffStep() != lane.get(0).staffStep() || n.augmentationDots() != 0
                        || n.beamCount() == 0 || n.beamCount() > 2 || flag(n) != (i == 0 || i == 4)) return;
            }
            for (int i : new int[]{0, 1, 3, 4}) {
                boolean flagged = i == 0 || i == 4;
                lane.set(i, lane.get(i).withBeamAndStem(flagged ? 1 : 0, 1, flagged ? 0 : 1));
            }
            // A below-staff oval without a ledger belongs in the adjacent space.
            int g = Math.round(raster.gap());
            int floor = Math.round((raster.b().top()+raster.b().bottom()) * raster.h()/2 + 2*g);
            int oval = x(held);
            if (held.staffStep() < -1) {
                for (int cy = floor+g; cy < floor+g+g/4; cy++) {
                    if (hollow(oval, cy, g) && !line(oval, cy, g)) {
                        held = held.withStaffStep(-1);
                        break;
                    }
                }
            }
            lane.set(2, held.withBeamAndStem(0, -1, 2));
        }

        // The upper tip of the final stem can register as another attack.
        // Require the beam and the rest shaft before dropping its alias.
        void restPair(List<ScoreNoteEvent> lane, List<Integer> owners, List<ScoreRestEvent> rests) {
            int k = lane.size()-3;
            if (k < 2 || lane.get(0).positionInMeasure() > .2f) return;
            var first = lane.get(k);
            var alias = lane.get(k+1);
            var last = lane.get(k+2);
            float g = raster.gap();
            if (first.positionInMeasure() < .6f || last.positionInMeasure() < .8f
                    || first.beamCount() < 1 || last.beamCount() < 1 || alias.beamCount() != 0
                    || alias.stemDirection() != 0 || Math.abs(x(alias)-x(last)) > .6f*g
                    || y(last)-y(alias) < 1.5f*g || raster.rails(first, last) != 1
                    || vertical(x(alias), y(alias), y(last), Math.round(.3f*g)) < .76f*(y(last)-y(alias))) return;
            for (int i = 0; i < k; i++) {
                var a = lane.get(i);
                if (Math.abs(x(a)-x(lane.get(0))) > .45f*g || a.augmentationDots() != 0) return;
            }
            int rx = (x(lane.get(0))+x(first))/2;
            int cy = Math.round((raster.b().top()+raster.b().bottom())*raster.h()/2);
            if (vertical(rx, cy-Math.round(.8f*g), cy+Math.round(g), Math.round(.45f*g)) < 1.4f*g) return;
            rests.add(new ScoreRestEvent(first.measureIndex(), (lane.get(0).positionInMeasure()
                    + first.positionInMeasure())/2, cy/(float)raster.h(), 2*g/raster.h(), 0, 1, 1));
            for (int i = 0; i < k; i++) lane.set(i, lane.get(i).withBeamAndStem(0, -1, 1).withFollowingRest(1));
            lane.set(k, first.withBeamAndStem(1, 1, 0));
            lane.set(k+2, last.withBeamAndStem(1, 1, 0));
            lane.remove(k+1);
            owners.remove(k+1);
        }

        boolean line(int x, int y, int g) {
            for (int dy = -g/3; dy <= g/3; dy++) {
                int hits = 0;
                for (int dx = -g; dx <= g; dx++) if (ink(x+dx, y+dy)) hits++;
                if (hits > 1.55f*g) return true;
            }
            return false;
        }

        boolean hollow(int x, int y, int g) {
            int above = 0, below = 0, white = 0;
            for (int dx = -g/2; dx <= g/2; dx++) {
                if (!ink(x+dx, y)) white++;
                if (vertical(x+dx, y-3*g/4, y-1, 0) >= g/4) above++;
                if (vertical(x+dx, y+2, y+3*g/4, 0) >= g/4) below++;
            }
            return vertical(x-g, y-g/4, y+g/4, g/3) >= g/4 && white > .72f*g && above > .60f*g && below > .60f*g
                    && vertical(x+g, y-2*g, y+1, g/3) >= 1.2f*g;
        }

        void openHalf(List<ScoreNoteEvent> lane, List<Integer> owners) {
            if (lane.size() != 2 || lane.get(0).positionInMeasure() > .22f
                    || lane.get(1).positionInMeasure() > .48f
                    || lane.stream().anyMatch(n -> n.beamCount() < 1 || n.augmentationDots() != 0)
                    || raster.rails(lane.get(0), lane.get(1)) != 1) return;
            int g = Math.round(raster.gap());
            int cy = Math.round((raster.b().top()+raster.b().bottom())*raster.h()/2);
            int right = Math.round(raster.b().right()*raster.w());
            ScoreNoteEvent head = null;
            for (int step = 1; step <= 7; step += 2) {
                int y = cy + Math.round((4-step)*g/2f);
                for (int x = x(lane.get(1))+2*g; x < right-2*g; x++) {
                    if (!hollow(x, y, g)) continue;
                    if (head != null) return;
                    float pos = (x/(float)raster.w()-raster.b().left())/(raster.b().right()-raster.b().left());
                    head = new ScoreNoteEvent(lane.get(0).measureIndex(), pos, step, 0, 1, y/(float)raster.h(),
                            false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2).withStemDirection(1);
                    break;
                }
            }
            if (head == null) return;
            for (int i = 0; i < 2; i++) lane.set(i, lane.get(i).withBeamAndStem(1, -1, 0));
            lane.add(head);
            owners.add(-1);
        }

        // A ledged head followed by a second ledged shaft can hide the terminal
        // note below that ledger. Check the extension and its head separately.
        void ledgerTail(List<ScoreNoteEvent> lane, List<Integer> owners) {
            if (lane.size() != 5 || lane.get(4).positionInMeasure() > .78f
                    || lane.stream().anyMatch(n -> n.beamCount() < 1 || n.beamCount() > 2 || n.augmentationDots() != 0)) return;
            var edge = lane.get(2);
            if (edge.staffStep() != 0 || lane.get(3).staffStep() != -2 || lane.get(4).staffStep() != -3) return;
            var prior = lane.get(4);
            float g = raster.gap();
            if (raster.rails(lane.get(0), prior) != 1) return;
            int ledger = y(prior);
            if (line(x(lane.get(3)), y(lane.get(3)), Math.round(g))
                    || !line(x(prior), ledger, Math.round(g)) || ledger < y(edge) + .8f*g
                    || ledger + 1.2f*g >= raster.h()) return;
            int found = 0;
            for (int px = x(prior)+Math.round(1.6f*g); px < raster.b().right()*raster.w()-.6f*g; px++) {
                int shaft = vertical(px, ledger-Math.round(1.6f*g), ledger+Math.round(.85f*g), 0);
                if (shaft >= 2.05f*g) {found=px;break;}
            }
            if (found == 0) return;
            int tail = 0;
            for (int dx = -Math.round(g); dx <= g; dx++)
                if (ink(found+dx, ledger) && ink(found+dx, ledger-2)) tail++;
            int mass = 0;
            for (int dy = Math.round(.5f*g); dy <= 1.2f*g; dy++)
                for (int dx = -Math.round(.5f*g); dx <= .8f*g; dx++) if (ink(found+dx, ledger+dy)) mass++;
            if (tail < 1.25f*g || mass < .32f*g*g) return;
            float pos = (found/(float)raster.w()-raster.b().left())/(raster.b().right()-raster.b().left());
            var end = new ScoreNoteEvent(prior.measureIndex(), pos, -3, 0, 1, (ledger+.8f*g)/raster.h(),
                    false, 0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1);
            if (raster.rails(prior, end) != 1) return;
            for (int i = 0; i < 5; i++) {
                var n = lane.get(i).withBeamAndStem(1, 1, 0);
                lane.set(i, i < 3 ? n : n.withStaffStep(n.staffStep()+1));
            }
            lane.add(end);
            owners.add(-1);
        }
    }
}
