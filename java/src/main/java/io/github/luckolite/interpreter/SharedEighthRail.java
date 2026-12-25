// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/** Corroborate four eighth columns with the other hand and a continuous primary beam. */
final class SharedEighthRail {
    private SharedEighthRail() {}

    private record Witness(boolean upper, boolean lower, boolean dottedOverRail) {}

    // A cue or a slash is affirmative grace evidence. For full-sized unslashed
    // marks require both a solid head and an independent full-length shaft.
    private static boolean fullShaft(TripleBassWitness.Ink ink, int x, int y, ScoreNoteEvent n) {
        if (n.visualSize()!=ScoreNoteEvent.VisualSize.FULL || n.stemDirection()!=-1
                || (n.articulations() & NoteOrnament.GRACE_SLASH)!=0) return false;
        int dx=Math.round(.37f*ink.gap()), dy=Math.round(.28f*ink.gap());
        int depth=Math.round(2.2f*ink.gap()), reach=Math.round(.68f*ink.gap());
        if (x-reach<0 || x+reach>=ink.w() || y-dy<0 || y+depth>=ink.h()) return false;
        int marks=0;
        for (int u=x-dx;u<=x+dx;u++) for (int v=y-dy;v<=y+dy;v++)
            if ((ink.gray()[v*ink.w()+u]&255)<150) marks++;
        if (marks < .65*(2*dx+1)*(2*dy+1)) return false;
        for (int u=x-reach;u<x;u++) {
            int dark=0;
            for (int v=y+dy;v<=y+depth;v++) if ((ink.gray()[v*ink.w()+u]&255)<173) dark++;
            if (dark >= .86*(depth-dy+1)) return true;
        }
        return false;
    }

    static int slot(ScoreNoteEvent n) {
        return Math.min(3, (int)(n.positionInMeasure()*4));
    }

    private static boolean plain(ScoreNoteEvent n) {
        return n.staffCount()==2 && n.tupletDivisor()==1 && n.augmentationDots()==0
                && !n.crossStaffBeam() && !n.tiedFromPrevious() && n.boundaryTies()==0
                && !ScoreNoteTiming.grace(n) && n.unbeamedDurationBeats()<=1
                && n.kind()==ScoreNoteEvent.Kind.PITCHED;
    }

    private static Witness read(ScorePageInterpretation score, int m, List<Integer> row, TripleBassWitness.Ink ink) {
        if (row.size()<7 || row.size()>24) return null;
        var bar=score.measures().get(m);
        int left=Math.round(bar.left()*ink.w()), span=Math.round((bar.right()-bar.left())*ink.w());
        if (span<8*ink.gap() || span>30*ink.gap()) return null;
        int[] x=new int[8], size=new int[8], mid=new int[2], seen=new int[2];
        int[] minimum=new int[8], maximum=new int[8];
        boolean[] dotted=new boolean[2];
        int graceMask=0;
        for (int i:row) {
            var n=score.notes().get(i);
            int hand=n.staffIndex();
            if (n.staffCount()!=2 || n.tupletDivisor()!=1 || n.crossStaffBeam() || n.tiedFromPrevious()
                    || n.boundaryTies()!=0 || n.unbeamedDurationBeats()>1
                    || n.leadingRestBeats()>0) return null;
            if (n.augmentationDots()!=0) dotted[hand]=true;
            int k=4*hand+slot(n);
            int at=left+Math.round(n.positionInMeasure()*span);
            if (ScoreNoteTiming.grace(n)) {
                if (hand!=1 || !fullShaft(ink,at,Math.round(ink.h()*n.pageY()),n)) return null;
                graceMask |= 1<<slot(n);
            }
            if (size[k]++==0) {
                minimum[k]=maximum[k]=at;
                seen[hand]++;
            }
            minimum[k]=Math.min(minimum[k],at);
            maximum[k]=Math.max(maximum[k],at);
            if (maximum[k]-minimum[k]>.8*ink.gap()) return null;
            x[k]+=at;
            mid[hand]=Math.round(n.pageY()*ink.h()+(.5f*n.staffStep()-2)*ink.gap());
        }
        if (seen[0]+seen[1]<6 || Math.max(seen[0],seen[1])<4) return null;
        int[] spans=new int[2];
        for (int hand=0; hand<2; hand++) {
            if (dotted[hand]) continue;
            int base=4*hand;
            for (int j=0;j<4;j++) {
                int k=base+j;
                x[k]=size[k]==0 ? left+Math.round((j+.5f)*span/4) : x[k]/size[k];
                if (j==0) continue;
                int count=ink.rails(x[k-1],x[k],mid[hand]);
                if (count<0 || count>1) return null;
                spans[hand]+=count;
            }
        }
        if (spans[0]+spans[1]!=3 || Math.max(spans[0],spans[1])!=3) return null;
        if (!dotted[0] && !dotted[1]) for (int i=0;i<4;i++)
            if (size[i]>0 && size[i+4]>0 && Math.abs(x[i]-x[i+4])>1.95*ink.gap()) return null;
        if (graceMask!=0) {
            if (graceMask!=6 || spans[1]!=3 || seen[0]!=2 || size[0]==0 || size[3]==0) return null;
            for (int i:row) {
                var n=score.notes().get(i);
                if (n.staffIndex()==0 && (n.augmentationDots()!=(slot(n)==0 ? 1 : 0)
                        || slot(n)==0 && n.beamCount()!=0)) return null;
            }
        }
        return new Witness(!dotted[0],!dotted[1],graceMask!=0);
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, int w, int h,
                                          List<PlayingTechniqueDetector.Staff> staffs) {
        if (score==null || gray==null || w<1 || h<1 || gray.length!=(long)w*h || staffs==null || staffs.size()<2
                || score.meterChanges().stream().noneMatch(t -> t.numerator()==2 && t.denominator()==4)
                || !score.tremoloSource().pairs().isEmpty() || !score.multiRestGroups().isEmpty()) return score;
        var gaps=staffs.stream().mapToDouble(s -> s.gap()).sorted().toArray();
        float gap=(float)gaps[gaps.length/2];
        if (!(gap>=10 && gap<=32)) return score;
        var ink=new TripleBassWitness.Ink(gray,w,h,gap);
        var notes=score.notes();
        int count=score.measures().size();
        var bars=new ArrayList<List<Integer>>();
        for (int m=0;m<count;m++) bars.add(new ArrayList<>());
        for (int i=0;i<notes.size();i++) {
            int m=notes.get(i).measureIndex();
            if (m<0 || m>=count) return score;
            bars.get(m).add(i);
        }
        var blocked=new BitSet();
        var beams=score.beamSource().resolve();
        for (var group:beams.groups()) for (var col:group.columns())
            for (int i:col.owners()) blocked.set(notes.get(i).measureIndex());
        for (var col:beams.detachedColumns()) for (int i:col.owners())
            if (!col.usable() || notes.get(i).beamCount()!=1) blocked.set(notes.get(i).measureIndex());
        Witness[] patterns=new Witness[count];
        boolean duple=false;
        for (int m=0;m<count;m++) {
            for (var t:score.meterChanges()) if (t.measureIndex()==m) duple=t.numerator()==2 && t.denominator()==4;
            if (duple && !blocked.get(m) && (m>0 || !score.openingPickup())
                    && score.measures().get(m).cadenceQuarterBeats()==0)
                patterns[m]=read(score,m,bars.get(m),ink);
        }
        var edited=new ArrayList<>(notes);
        for (int m=0;m<count;m++) {
            var p=patterns[m];
            if (p==null) continue;
            boolean near=false;
            for (int j=Math.max(0,m-2);j<=Math.min(m+2,count-1);j++)
                if (j!=m && patterns[j]!=null) near=true;
            if (!near) continue;
            for (int i:bars.get(m)) {
                var n=notes.get(i);
                if (p.dottedOverRail) {
                    if (n.staffIndex()==0 && slot(n)==0) continue;
                    if (ScoreNoteTiming.grace(n)) n=n.withArticulations(n.articulations() & ~NoteOrnament.GRACE);
                } else if (!(n.staffIndex()==0 ? p.upper : p.lower)) continue;
                edited.set(i,n.withBeamAndStem(1,n.stemDirection(),0));
            }
        }
        return edited.equals(notes) ? score : score.withNotes(edited,IntStream.range(0,notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    static void place(List<ScoreNoteEvent> row, Map<ScoreNoteEvent,GrandStaffPulseClock.Placement> out) {
        if (row.size()<7 || row.size()>24) return;
        if (dotted(row,out)) return;
        int[] mask=new int[2];
        float[] start=new float[8];
        for (var n:row) {
            if (!plain(n) || n.beamCount()!=1 || n.leadingRestBeats()>0) return;
            int j=slot(n), k=4*n.staffIndex()+j;
            int bit=1<<j;
            if ((mask[n.staffIndex()]&bit)!=0) {
                if (Math.abs(start[k]-n.positionInMeasure())>.066) return;
            } else start[k]=n.positionInMeasure();
            mask[n.staffIndex()] |= bit;
        }
        if (Integer.bitCount(mask[0])+Integer.bitCount(mask[1])<7) return;
        for (var n:row) out.put(n,new GrandStaffPulseClock.Placement(slot(n)*.5,.5,2));
    }

    private static boolean dotted(List<ScoreNoteEvent> row, Map<ScoreNoteEvent,GrandStaffPulseClock.Placement> out) {
        int upper=0,lower=0;
        for (var n:row) {
            int j=slot(n);
            if (n.staffIndex()==0 && j==0) {
                if (n.staffCount()!=2 || n.augmentationDots()!=1 || n.beamCount()!=0 || n.tupletDivisor()!=1
                        || n.tiedFromPrevious() || n.crossStaffBeam() || ScoreNoteTiming.grace(n)
                        || n.unbeamedDurationBeats()!=1 || n.leadingRestBeats()>0 || n.followingRestBeats()>0) return false;
            } else if (!plain(n) || n.beamCount()!=1 || n.leadingRestBeats()>0 || n.followingRestBeats()>0) return false;
            if (n.staffIndex()==0) upper|=1<<j;
            else lower|=1<<j;
        }
        if (upper!=9 || lower!=15) return false;
        for (var n:row) out.put(n,new GrandStaffPulseClock.Placement(slot(n)*.5,
                n.staffIndex()==0 && slot(n)==0 ? 1.5 : .5,2));
        return true;
    }
}
