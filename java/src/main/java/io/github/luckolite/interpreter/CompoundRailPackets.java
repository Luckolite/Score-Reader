// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.BitSet;

/** Two repeated packets of six double-beamed attacks imply compound duple time. */
final class CompoundRailPackets {
    private CompoundRailPackets() {}

    private record Band(int start, int end) {}

    private record Ink(byte[] gray, int width, int height, float gap) {
        boolean doubleStroke(int x, int bottom) {
            int last = -1;
            int top = bottom-Math.round(9*gap), stop = bottom-Math.round(2.9f*gap);
            if (top < 0 || stop >= height || x < 0 || x >= width) return false;
            for (int y = top; y <= stop; y++) {
                int start = y;
                while (y <= stop && (gray[y*width+x]&255) < 137) y++;
                if (y-start < .20*gap || y-start > .78*gap) continue;
                if (last >= 0 && start-last >= .10*gap && start-last <= 1.26*gap) return true;
                last = y;
            }
            return false;
        }

        List<Band> spans(int left, int right, int bottom) {
            var bands = new ArrayList<Band>();
            int from = -1, last = -1, hits = 0;
            for (int x = left; x <= right; x++) {
                boolean strong = x < right && doubleStroke(x,bottom);
                if (hits > 0 && (x == right || x-last > 2.1*gap)) {
                    if (hits >= 6*gap && hits >= .64*(last-from+1)) bands.add(new Band(from,last));
                    hits = 0;
                }
                if (strong) {
                    if (hits++ == 0) from = x;
                    last = x;
                }
            }
            return bands;
        }
    }

    // A whole value already exceeds the bar. Keep it unless a second voice
    // is present and the apparent oval also lacks a lower rim in the ink.
    private static boolean openTail(ScorePageInterpretation score, ScoreNoteEvent n, Ink ink) {
        if (n.staffCount() < 3 || n.unbeamedDurationBeats() != 4 || n.stemDirection() != 0
                || n.positionInMeasure() < .3 || n.tiedFromPrevious() || n.boundaryTies() != 0
                || n.augmentationDots() != 0 || n.beamCount() > 0 || n.crossStaffBeam()
                || n.leadingRestBeats() > 0 || n.followingRestBeats() > 0 || n.tupletDivisor()!=1
                || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) return false;
        var bar = score.measures().get(n.measureIndex());
        int x = Math.round(ink.width*(bar.left()+(bar.right()-bar.left())*n.positionInMeasure()));
        int y = Math.round(ink.height*n.pageY()), half = Math.round(.4f*ink.gap);
        if (x-half < 0 || x+half >= ink.width || y < 0 || y+ink.gap >= ink.height) return false;
        for (int v = Math.round(.17f*ink.gap); v <= Math.round(.59f*ink.gap); v++) {
            int dark = 0;
            for (int u = -half; u <= half; u++) if ((ink.gray[(y+v)*ink.width+x+u]&255) < 140) dark++;
            if (dark >= .43*ink.gap && dark < 2*half+1) return false;
        }
        return true;
    }

    private record Proof(List<Integer> indices, boolean full) {}

    private static Proof prove(ScorePageInterpretation score, int measure, List<Integer> indices, Ink ink) {
        if (indices.size() < 10 || indices.size() > 24) return null;
        var bar = score.measures().get(measure);
        int left = Math.round(bar.left()*ink.width), right = Math.round(bar.right()*ink.width);
        int[] lows = new int[indices.size()];
        for (int i = 0; i < lows.length; i++) {
            var n = score.notes().get(indices.get(i));
            if (n.tupletDivisor() != 1 || n.crossStaffBeam() || n.tiedFromPrevious() || n.boundaryTies() != 0
                    || n.augmentationDots() > 0 || ScoreNoteTiming.grace(n) || n.unbeamedDurationBeats() > 2)
                return null;
            lows[i] = Math.round(n.pageY()*ink.height + n.staffStep()*.5f*ink.gap);
        }
        java.util.Arrays.sort(lows);
        if (lows[lows.length-1]-lows[0] > ink.gap) return null;
        var bands = ink.spans(left,right,lows[lows.length/2]);
        if (bands.size() != 2) return null;
        int[] attacks = new int[2];
        int prior = -1;
        for (int i : indices) {
            var n = score.notes().get(i);
            int x = left + Math.round(n.positionInMeasure()*(right-left));
            int packet = x < (bands.get(0).end+bands.get(1).start)/2 ? 0 : 1;
            var b = bands.get(packet);
            if (x < b.start-1.45*ink.gap || x > b.end+ink.gap) return null;
            if (prior < 0 || x-prior > .65*ink.gap) {
                attacks[packet]++;
                prior = x;
            }
        }
        if (attacks[0] < 5 || attacks[1] < 5 || attacks[0] > 6 || attacks[1] > 6) return null;
        return new Proof(indices,attacks[0] == 6 && attacks[1] == 6);
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score, ScoreMeterChange inherited,
            byte[] gray, int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        if (score == null || inherited != null && (inherited.numerator() != 4 || inherited.denominator() != 4) || !score.meterChanges().isEmpty() || score.openingPickup()
                || score.measures().size() < 3 || score.notes().size() < 30 || !score.multiRestGroups().isEmpty()
                || staffs == null || staffs.isEmpty() || width < 1 || height < 1 || gray == null
                || gray.length != (long)width*height) return score;
        double[] gaps = staffs.stream().mapToDouble(s -> s.gap()).sorted().toArray();
        float gap = (float)gaps[gaps.length/2];
        if (!(gap >= 9 && gap <= 32)) return score;
        var ink = new Ink(gray,width,height,gap);
        int count = score.notes().get(0).staffCount();
        if (count < 2) return score;
        var rows = new java.util.HashMap<Integer,Map<Integer,List<Integer>>>();
        var notes = score.notes();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex()<0 || n.measureIndex()>=score.measures().size() || n.staffCount() != count) return score;
            rows.computeIfAbsent(n.staffIndex(), k -> new java.util.HashMap<>())
                    .computeIfAbsent(n.measureIndex(), k -> new ArrayList<>()).add(i);
        }
        for (var row : rows.values()) {
            var proofs = new ArrayList<Proof>();
            for (var entry : row.entrySet()) {
                var proof = prove(score,entry.getKey(),entry.getValue(),ink);
                if (proof != null) proofs.add(proof);
            }
            if (proofs.size() < 3 || proofs.size()*4 < score.measures().size()*3
                    || proofs.stream().filter(Proof::full).count() < 2) continue;
            var edited = new ArrayList<>(notes);
            for (var proof : proofs) for (int i : proof.indices) {
                var n = notes.get(i);
                edited.set(i,n.withBeamAndStem(2,n.stemDirection(),0));
            }
            var facts = score.clockContextSource();
            var covered = new BitSet();
            for (var proof : proofs) covered.set(notes.get(proof.indices.get(0)).measureIndex());
            var drop = new BitSet();
            var owners = new ArrayList<Integer>();
            var kept = new ArrayList<ScoreNoteEvent>();
            for (int i=0; i<edited.size(); i++) {
                var n=edited.get(i);
                var peers=rows.get(n.staffIndex()).get(n.measureIndex());
                if (covered.get(n.measureIndex()) && facts.noteCount()==notes.size() && peers.size()>=5 && openTail(score,n,ink)
                        && !facts.ownsNote(i) && peers.stream().filter(j -> notes.get(j).beamCount()>0).count()>=2)
                    drop.set(i);
                else { owners.add(i); kept.add(n); }
            }
            return score.withNotes(kept,owners).withClockContextSource(facts.withoutUnownedNotes(drop))
                    .withMeterChanges(List.of(new ScoreMeterChange(0,6,8)));
        }
        return score;
    }

    static void place(List<ScoreNoteEvent> row, Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        if (row.size() < 12 || row.get(0).staffCount() < 2) return;
        var lanes = new java.util.HashMap<Integer,List<ScoreNoteEvent>>();
        for (var n : row) lanes.computeIfAbsent(n.staffIndex(), k -> new ArrayList<>()).add(n);
        for (var lane : lanes.values()) {
            if (lane.size() >= 10 && lane.size() <= 24 && lane.stream().allMatch(n -> n.beamCount() == 2
                    && n.tupletDivisor() == 1 && n.augmentationDots() == 0 && !n.crossStaffBeam()
                    && !n.tiedFromPrevious() && !ScoreNoteTiming.grace(n)))
                ensemble(lanes, lane.get(0).staffIndex(),out);
            if (lane.size() < 12 || lane.size() > 24) continue;
            lane.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            var plan = new java.util.IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            double x = -1;
            int slot = -1;
            for (var n : lane) {
                if (n.beamCount() != 2 || n.tupletDivisor() != 1 || n.crossStaffBeam() || n.tiedFromPrevious()
                        || n.leadingRestBeats() > 0 || n.followingRestBeats() > 0 || n.augmentationDots() > 0
                        || ScoreNoteTiming.grace(n)) break;
                if (n.positionInMeasure()-x > .015) {
                    slot++;
                    x = n.positionInMeasure();
                }
                plan.put(n,new GrandStaffPulseClock.Placement(slot*.25,.25,3));
            }
            if (slot == 11 && plan.size() == lane.size()) out.putAll(plan);
        }
    }
    /** Match independent singing parts to a complete double-beamed accompaniment. */
    private static void ensemble(Map<Integer,List<ScoreNoteEvent>> lanes, int guide,
                                 Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        if (guide < 2 || lanes.size() < 3) return;
        double lastGuide = -1;
        int guideColumns = 0;
        for (var n : lanes.get(guide)) if (n.positionInMeasure()-lastGuide > .015) {
            lastGuide = n.positionInMeasure();
            guideColumns++;
        }
        if (guideColumns < 10 || guideColumns > 12) return;
        int dotted = 0, paired = 0;
        var voices = new java.util.HashMap<Integer,List<List<ScoreNoteEvent>>>();
        for (var lane : lanes.entrySet()) {
            if (lane.getKey() >= guide) continue;
            var groups = new ArrayList<List<ScoreNoteEvent>>();
            double last = -1;
            for (var n : lane.getValue()) {
                if (n.unbeamedDurationBeats() > 1) { groups.clear(); break; }
                if (n.tupletDivisor() != 1 || n.crossStaffBeam() || n.tiedFromPrevious()
                        || (n.boundaryTies() & 3) != 0 || ScoreNoteTiming.grace(n) || n.leadingRestBeats() > 0
                        || n.followingRestBeats() > 0) { groups.clear(); break; }
                if (n.positionInMeasure()-last > .05) {
                    groups.add(new ArrayList<>());
                    last = n.positionInMeasure();
                }
                groups.get(groups.size()-1).add(n);
            }
            if (groups.size() < 3 || groups.size() > 6 || groups.stream().anyMatch(g -> g.size()>3)) continue;
            if (groups.get(0).stream().anyMatch(n -> n.augmentationDots() == 1)) dotted++;
            if (groups.stream().anyMatch(g -> g.size()>1)) paired++;
            voices.put(lane.getKey(),groups);
        }
        if (paired < 2) return;
        for (var groups : voices.values()) {
            int columns = groups.size();
            var first = groups.get(0);
            var last = groups.get(columns-1);
            if (first.get(0).positionInMeasure() > .20 || last.get(0).positionInMeasure() < .70) continue;
            // The two singers must agree on at least the opening, an
            // interior column and the end of the phrase.
            boolean supported = false;
            for (var other : voices.values()) {
                if (groups == other || Math.abs(other.get(0).get(0).positionInMeasure()-first.get(0).positionInMeasure()) > .07
                        || Math.abs(other.get(other.size()-1).get(0).positionInMeasure()-last.get(0).positionInMeasure()) > .08)
                    continue;
                for (int i=1; i<columns-1; i++) for (int j=1; j<other.size()-1; j++)
                    if (Math.abs(groups.get(i).get(0).positionInMeasure()-other.get(j).get(0).positionInMeasure()) < .06)
                        supported = true;
            }
            if (!supported) continue;
            boolean sustain = dotted >= 2 && first.stream().anyMatch(n -> n.augmentationDots() == 1);
            int change = -1;
            for (int i=1; i<columns-1; i++) {
                double x = groups.get(i).get(0).positionInMeasure();
                if (x >= (sustain ? .38 : .47) && x < .68) { change=i; break; }
            }
            if (!sustain && first.stream().anyMatch(n -> n.augmentationDots() > 0)) continue;
            if (change < 1 || change>3 || !sustain && change<2 || columns-change>3) continue;
            if (sustain && columns-change != 2) continue;
            for (int i=0; i<columns; i++) {
                int start = i < change ? 0 : change;
                int size = i < change ? change : columns-change;
                int step = i-start;
                var chord = groups.get(i);
                double at = start == 0 ? 0 : 1.5;
                if (step > 0) at += size == 2 ? 1 : .5*step;
                for (var n : chord) {
                    double duration = .5;
                    if (step == 0) {
                        if (start == 0 && sustain && (size == 1 || n.augmentationDots() > 0)) duration = 1.5;
                        else if (size == 2) {
                            boolean flagged = start != 0 && chord.stream().allMatch(j -> j.beamCount() > 0);
                            duration = sustain || flagged ? .5 : 1;
                        }
                        else if (size == 3 && chord.size() == 2 && groups.get(i+1).size() == 1) {
                            var extra = groups.get(i+1).get(0);
                            int sense = extra.stemDirection();
                            if (sense != 0 && sense*(n.staffStep()-chord.get(n == chord.get(0) ? 1 : 0).staffStep()) < 0)
                                duration = 1;
                        }
                    }
                    out.put(n, new GrandStaffPulseClock.Placement(at,duration,3));
                }
            }
        }
    }
}
