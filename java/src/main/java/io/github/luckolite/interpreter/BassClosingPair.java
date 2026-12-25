// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/** Corroborate a repeated quarter and two eighths by their unequal gaps and a single closing rail. */
final class BassClosingPair {
    private BassClosingPair() {}

    private static int column(ScoreNoteEvent n) {
        double x = n.positionInMeasure();
        if (x <= .25) return 0;
        if (x >= .45 && x < .67) return 1;
        return x >= .70 && x <= .95 ? 2 : -1;
    }

    private static boolean eligible(ScoreNoteEvent n) {
        return n.staffCount() == 2 && !n.crossStaffBeam() && n.tupletDivisor() == 1
                && !n.tiedFromPrevious() && n.boundaryTies() == 0 && n.unbeamedDurationBeats() <= 1
                && n.augmentationDots() == 0 && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0
                && n.kind() == ScoreNoteEvent.Kind.PITCHED && !ScoreNoteTiming.grace(n);
    }

    private static boolean supported(ScorePageInterpretation score, int m, List<Integer> row, TripleBassWitness.Ink ink) {
        if (row.size() < 4 || row.size() > 15) return false;
        int[] xs = new int[3], directions = new int[3];
        var bar = score.measures().get(m);
        int mid = -1;
        for (int i : row) {
            var n = score.notes().get(i);
            int j = column(n);
            if (j < 0 || !eligible(n) || directions[j]*n.stemDirection() < 0) return false;
            if (n.stemDirection() != 0) directions[j] = n.stemDirection();
            int x = Math.round(ink.w()*(bar.left()+(bar.right()-bar.left())*n.positionInMeasure()));
            int y = Math.round(ink.h()*n.pageY()+(.5f*n.staffStep()-1)*ink.gap());
            if (mid < 0) mid = y;
            if (Math.abs(mid-y) > .65*ink.gap()) return false;
            if (xs[j] == 0) xs[j] = x;
            if (Math.abs(x-xs[j]) > 1.05*ink.gap()) return false;
        }
        int longGap = xs[1]-xs[0], shortGap = xs[2]-xs[1];
        if (xs[0] == 0 || shortGap < 1.6*ink.gap() || shortGap > 6*ink.gap()
                || longGap < 1.55*shortGap || longGap > 2.65*shortGap) return false;
        return ink.rails(xs[1],xs[2],mid) == 1 && ink.rails(xs[0],xs[1],mid) == 0;
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, int w, int h,
                                         List<PlayingTechniqueDetector.Staff> staffs) {
        if (score == null || gray == null || w < 1 || h < 1 || gray.length != (long)w*h
                || staffs == null || staffs.size() < 2 || !score.tremoloSource().pairs().isEmpty()
                || score.meterChanges().stream().noneMatch(t -> t.numerator()==2 && t.denominator()==4))
            return score;
        double[] gaps = staffs.stream().mapToDouble(s -> s.gap()).sorted().toArray();
        float gap = (float)gaps[gaps.length/2];
        if (!(gap >= 10 && gap <= 32)) return score;
        var ink = new TripleBassWitness.Ink(gray,w,h,gap);
        int count = score.measures().size();
        var notes = score.notes();
        var bars = new ArrayList<List<Integer>>();
        for (int m=0; m<count; m++) bars.add(new ArrayList<>());
        for (int i=0; i<notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() < 0 || n.measureIndex() >= count || n.staffCount() != 2) return score;
            if (n.staffIndex() == 1) bars.get(n.measureIndex()).add(i);
        }
        var blocked = new BitSet();
        for (var r : score.rests()) if (r.staffIndex()==1) blocked.set(r.measureIndex());
        for (var group : score.beamSource().resolve().groups())
            for (var col : group.columns()) for (int i : col.owners()) {
                var n = notes.get(i);
                if (n.staffIndex() == 1) blocked.set(n.measureIndex());
            }
        boolean duple = false;
        var accepted = new BitSet();
        for (int m=0; m<count; m++) {
            for (var t : score.meterChanges()) if (t.measureIndex()==m) duple=t.numerator()==2 && t.denominator()==4;
            if (duple && !blocked.get(m) && (m>0 || !score.openingPickup())
                    && score.measures().get(m).cadenceQuarterBeats() == 0 && supported(score,m,bars.get(m),ink))
                accepted.set(m);
        }
        if (accepted.cardinality() < 2) return score;
        var edited = new ArrayList<>(notes);
        for (int m = accepted.nextSetBit(0); m>=0; m=accepted.nextSetBit(m+1)) {
            if (!(m>0 && accepted.get(m-1)) && !accepted.get(m+1)) continue;
            for (int i : bars.get(m)) {
                var n = notes.get(i);
                boolean first = column(n)==0;
                edited.set(i,n.withBeamAndStem(first ? 0 : 1,n.stemDirection(),first ? 1 : 0));
            }
        }
        return edited.equals(notes) ? score : score.withNotes(edited,IntStream.range(0,notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    static void place(List<ScoreNoteEvent> row, Map<ScoreNoteEvent,GrandStaffPulseClock.Placement> out) {
        int mask=0, count=0;
        float[] x=new float[3];
        for (var n:row) {
            if (n.staffIndex()!=1) continue;
            int k=column(n);
            if (k<0 || !eligible(n) || n.beamCount()!=(k==0 ? 0 : 1)) return;
            if ((mask & (1<<k))==0) x[k]=n.positionInMeasure();
            if (Math.abs(n.positionInMeasure()-x[k])>.07) return;
            mask|=1<<k;
            count++;
        }
        if (mask!=7 || count<4 || count>15 || x[1]-x[0] < 1.55*(x[2]-x[1])
                || x[1]-x[0] > 2.65*(x[2]-x[1])) return;
        for (var n:row) if (n.staffIndex()==1) {
            int k=column(n);
            out.put(n,new GrandStaffPulseClock.Placement(k==0 ? 0 : .5*(1+k),k==0 ? 1 : .5,2));
        }
    }
}
