// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** A thick sharp can be classified as two stemless heads beside a half-note chord. */
final class SharpChordAlias {
    private SharpChordAlias() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = score.notes();
        if (notes.size() > 1024 || staffs.size() != 2 || g == null || g.length != (long) w*h
                || w < 2L*h || h < 100) return score;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (!alias(n)) continue;
            int hand = n.staffIndex();
            float gap = staffs.get(hand).gap();
            if (!(gap >= 12 && gap <= 32)) continue;
            var bar = score.measures().get(n.measureIndex());
            float span = (bar.right() - bar.left())*w;
            int twin = -1, primary = -1, previous = 0;
            boolean ambiguous = false;
            for (int j = 0; j < notes.size(); j++) {
                var o = notes.get(j);
                if (i == j || o.measureIndex() != n.measureIndex() || o.staffIndex() != hand) continue;
                float distance = (o.positionInMeasure() - n.positionInMeasure()) * span / gap;
                // An unresolved prior attack would change the second voice's cursor.
                if (distance < -.4f) {
                    if (o.unbeamedDurationBeats() != 2 || o.beamCount() != 0 || o.augmentationDots() != 0
                            || o.octaveShift() != 0) ambiguous = true;
                    previous++;
                } else if (Math.abs(distance) < .4f) {
                    if (twin >= 0 || !alias(o) || o.staffStep() != n.staffStep() - 2) ambiguous = true;
                    twin = j;
                } else if (distance > 1.1f && distance < 2.3f && o.stemDirection() == 1
                        && o.staffStep() == n.staffStep()-1 && plain(o)) {
                    if (primary >= 0) ambiguous = true;
                    primary = j;
                } else if (o.octaveShift() != 0) ambiguous = true;
            }
            if (previous < 2 || ambiguous || twin < 0 || primary < 0) continue;
            var middle = notes.get(primary);
            int x = Math.round(bar.left()*w + n.positionInMeasure()*span);
            int y = Math.round((n.pageY()+notes.get(twin).pageY())*h/2);
            if (!fork(g,w,h,x,y,gap)) continue;
            int cx = Math.round(bar.left()*w + middle.positionInMeasure()*span);
            if (Math.abs(middle.pageY()*h - y) > .45f*gap || cx+2*gap >= w || y < 5*gap
                    || !HollowStemPairs.shaft(g,w,cx,gap,1,Math.round(y-2.5f*gap),y)) continue;
            int best = 0, fit = y;
            for (int dy = -Math.round(.2f*gap); dy <= .2f*gap; dy++) {
                int lower = open(g,w,cx,y+dy,gap);
                int upper = open(g,w,cx,Math.round(y+dy-gap),gap);
                if (lower >= 3 && upper >= 3 && lower+upper > best) {
                    best = lower+upper;
                    fit = y+dy;
                }
            }
            if (best < 8) continue;
            y = fit;
            var owners = new ArrayList<Integer>();
            var fixed = new ArrayList<ScoreNoteEvent>();
            for (int k = 0; k < notes.size(); k++) {
                if (k == i || k == twin) continue;
                if (k != primary) {
                    fixed.add(notes.get(k));
                    owners.add(k);
                    continue;
                }
                for (int j=0;j<2;j++) {
                    fixed.add(new ScoreNoteEvent(middle.measureIndex(), middle.positionInMeasure(),
                            middle.staffStep()+2*j, hand, 2, (y-gap*j)/h, false, 0, 0,
                            j==0 ? ScoreNoteEvent.ACCIDENTAL_SHARP : ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2)
                            .withStemDirection(1).withClef(middle.clefBottomDiatonic()));
                    owners.add(j==0 ? k : -1);
                }
            }
            return score.withNotes(fixed,owners).withClockContextSource(
                    score.clockContextSource().afterNoteInsertions(owners));
        }
        return score;
    }

    private static boolean alias(ScoreNoteEvent n) {
        return n.stemDirection()==0 && n.octaveShift()==0 && plain(n);
    }

    private static boolean plain(ScoreNoteEvent n) {
        return n.staffCount()==2 && n.beamCount()==0 && n.unbeamedDurationBeats()==1
                && n.augmentationDots()==0 && !n.tiedFromPrevious() && n.boundaryTies()==0
                && n.articulations()==0 && n.kind()==ScoreNoteEvent.Kind.PITCHED
                && n.visualSize()==ScoreNoteEvent.VisualSize.FULL && n.tupletDivisor()==1
                && n.writtenAccidental()==ScoreNoteEvent.ACCIDENTAL_FROM_KEY && !n.crossStaffBeam()
                && n.leadingRestBeats()==0 && n.followingRestBeats()==0;
    }

    private static int open(byte[] g, int w, int x, int y, float gap) {
        int holes = 0;
        for (int j=-6;j<=6;j++) {
            int cx = Math.round(x + gap*(j*.07f+.1f));
            int cy = Math.round(y - gap*j*.06f);
            int radius = Math.round(.38f*gap);
            if ((g[cy*w+cx]&255)>=155 && (g[(cy-radius)*w+cx]&255)<155
                    && (g[(cy+radius)*w+cx]&255)<155) holes++;
        }
        return holes;
    }

    static boolean fork(byte[] g, int w, int h, int x, int y, float gap) {
        if (x<gap || x+gap>=w || y<2*gap || y+2*gap>=h) return false;
        for (int sign : new int[]{1,-1}) {
            int tips = 0, bars = 0;
            for (int j=3;j<=16;j++) {
                int off = Math.round(y+sign*j*gap/10)*w+x;
                int a=0,b=0,runs=0;
                boolean prev=false;
                for (int i=-7;i<=7;i++) {
                    boolean dark = (g[off+Math.round(i*gap/10)]&255)<155;
                    if (dark && !prev) runs++;
                    if (dark && i<0) a++;
                    if (dark && i>0) b++;
                    prev=dark;
                }
                if (j>=10 && runs==2 && a>=2 && b>=2 && a+b<=9) tips++;
                if (j<9 && runs==1 && a+b>=7 && a+b<=12) bars++;
            }
            if (tips<2 || bars<2) return false;
        }
        return true;
    }
}
