// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;

final class PairedPulseEvidence {
    private PairedPulseEvidence() {}

    /** A very small "grace" before a full head may be the top crossbar of
     * the accidental. Check the tall key mask and the two dark bands separately. */
    static boolean smallSharp(byte[] labels,byte[] gray,byte[] raw,int w,int h,int x,int y,float gap) {
        if (gap<9 || gap>16 || x<gap || x+gap>=w || y<2*gap || y+2*gap>=h) return false;
        int r=Math.round(.5f*gap),halo=Math.round(1.3f*gap);
        int key=0,above=0,below=0,a=255,b=255,c=0;
        int half=Math.round(.33f*gap);
        for (int j=-halo;j<=halo;j++) {
            int sum=0;
            for (int i=-r;i<=r;i++) {
                int at=(y+j)*w+x+i;
                if (labels[at]==OmrMeasurePostProcessor.CLEF_OR_KEY) key++;
                int shade=Math.max(gray[at]&255,raw[at]&255);
                if (Math.abs(i)<=half) sum+=shade;
                if (shade<166 && j<-.69f*gap) above++;
                if (shade<166 && j>.69f*gap) below++;
            }
            sum/=2*half+1;
            if (j>=-.75f*gap && j<=-.25f*gap) a=Math.min(a,sum);
            if (j>=.25f*gap && j<=.75f*gap) b=Math.min(b,sum);
            if (Math.abs(j)<.24f*gap) c=Math.max(c,sum);
        }
        return key>.61f*gap*gap && Math.max(a,b)<121 && c-Math.max(a,b)>26
                && above>=gap && below>=gap;
    }

    private static void ledgerAccidentalHeads(List<DetectedNote> notes,List<DetectedNote> row,
            MeasureRegion bar,byte[] labels,byte[] gray,byte[] raw,int w,int h) {
        for (var d:row) {
            var head=d.head();
            float gap=d.staffGap();
            if (head.area()>.47f*gap*gap || head.maxX()-head.minX()>.85f*gap || head.maxY()-head.minY()>.83f*gap
                    || d.event().writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY) continue;
            if (head.maxX()<=Math.round(bar.left()*w) && d.event().positionInMeasure()==0
                    && row.stream().anyMatch(n->n.event().staffIndex()==d.event().staffIndex()
                    && n.head().centerX()-head.centerX()>1.9f*gap && n.head().centerX()-head.centerX()<3.2f*gap
                    && Math.abs(n.head().centerY()-head.centerY())<.25f*gap && n.head().area()>.7f*gap*gap)) {
                notes.remove(d);
                continue;
            }
            DetectedNote owner=null;
            for (var n:row) {
                if (n.event().staffIndex()!=d.event().staffIndex()) continue;
                float dx=n.head().centerX()-head.centerX(),dy=n.head().centerY()-head.centerY();
                if (dx<1.15f*gap || dx>1.85f*gap || dy<.21f*gap || dy>.76f*gap || n.head().area()<.74f*gap*gap
                        || n.event().writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY) continue;
                if (owner!=null) { owner=null; break; }
                owner=n;
            }
            if (owner==null || !smallSharp(labels,gray,raw,w,h,Math.round(head.centerX()),
                    Math.round(owner.head().centerY()),gap)) continue;
            int index=notes.indexOf(owner);
            if (index<0) continue;
            notes.set(index,new DetectedNote(owner.event().withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_SHARP),
                    owner.head(),owner.staffGap()));
            notes.remove(d);
        }
    }

    private static void restoreOpeningBass(List<DetectedNote> notes,List<DetectedNote> upper,
            List<DetectedNote> lower,List<Staff> staffs,MeasureRegion bar,byte[] labels,byte[] gray,byte[] raw,int w,int h) {
        if (upper.size()<7 || lower.size()!=3 || upper.get(0).event().positionInMeasure()<.25f
                || lower.get(0).event().positionInMeasure()<.4f || lower.stream().anyMatch(d->d.event().beamCount()!=1)) return;
        var staff=StaffHeadAssignment.nearestHeadStaff(staffs,lower.get(0).head().centerY());
        if (staff==null || staff.index!=1 || staff.count!=2) return;
        float gap=staff.gap;
        int first=Math.round(bar.left()*w),end=Math.round(first+gap*3);
        int y0=Math.round(staff.bottom+gap),y1=Math.round(staff.bottom+gap*3);
        if (first<gap || end+gap>=w || y0<gap*5 || y1+gap>=h) return;
        int count=0,sx=0,sy=0;
        for (int j=y0;j<=y1;j++) for (int i=first;i<=end;i++)
            if (labels[j*w+i]==OmrMeasurePostProcessor.NOTEHEAD) {count++;sx+=i;sy+=j;}
        if (count<.75f*gap*gap || count>1.55f*gap*gap) return;
        int x=Math.round(sx/(float)count),y=Math.round(sy/(float)count);
        if (x-first<.7f*gap || !PrintedReleaseRecovery.filledGrip(gray,raw,w,h,x,y,gap)) return;
        int stem=0;
        for (int i=x+Math.round(gap*.33f);i<=x+gap*.72f;i++) {
            int ink=0;
            for (int j=y-Math.round(4*gap);j<y-gap*.55f;j++)
                if (labels[j*w+i]==OmrMeasurePostProcessor.STEM_OR_REST) ink++;
            stem=Math.max(stem,ink);
        }
        if (stem<2.4f*gap) return;
        int step=Math.round((staff.bottom-y)*2/gap);
        addPrintedAttack(notes,lower.get(0).event().measureIndex(),bar,w,h,step,1,gap,x,y,1,0,1);
    }

    /** Explicit ledger bowls can be filtered before the staff range is known.
     * Search for a compact, labelled oval an octave from a real chord anchor. */
    private static void distantOctave(List<DetectedNote> notes,List<DetectedNote> hand,MeasureRegion bar,
            byte[] labels,byte[] gray,byte[] raw,int w,int h) {
        if (hand.size()<4 || hand.size()>12) return;
        for (var n:hand) {
            int sign=n.event().staffIndex()==0?1:-1;
            int step=n.event().staffStep()+sign*7;
            float g=n.staffGap();
            if ((sign>0 ? step<15 || step>19 : step> -6 || step< -10) || g<9 || g>14) continue;
            int x=Math.round(n.head().centerX());
            int y=Math.round(n.head().centerY()-sign*3.5f*g);
            if (x<g || x+g>=w || y<g || y+g>=h || hand.stream().anyMatch(d->d!=n
                    && Math.abs(d.head().centerX()-x)<g*.89f && Math.abs(d.head().centerY()-y)<g*.8f)) continue;
            var other=hand.stream().filter(d->d!=n && Math.abs(d.head().centerX()-x)<.34f*g).toList();
            if (sign<0 && !hand.stream().anyMatch(d->d.event().staffStep()==step && Math.abs(d.head().centerY()-y)<.55f*g)
                    || sign>0 && other.size()!=2) continue;
            int count=0,dark=0,sx=0,sy=0;
            for (int j=y-Math.round(.76f*g);j<=y+.76f*g;j++) for (int i=x-Math.round(.74f*g);i<=x+.74f*g;i++) {
                int at=j*w+i;
                if (labels[at]!=OmrMeasurePostProcessor.NOTEHEAD) continue;
                sx+=i;sy+=j;count++;
                if ((gray[at]&255)<132 && (raw[at]&255)<132) dark++;
            }
            if (count<g*g*.72f || count>g*g*1.56f || dark<.65f*count) continue;
            int cx=Math.round(sx/(float)count),cy=Math.round(sy/(float)count);
            if (Math.abs(cx-x)>.24f*g || Math.abs(cy-y)>.5f*g) continue;
            if (sign>0) {
                for (var t:other) {
                    int offset=Math.round(2*(n.head().centerY()-t.head().centerY())/g);
                    if (offset!=4 || t.event().staffStep()!=n.event().staffStep()+3
                            || t.event().writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY) continue;
                    int index=notes.indexOf(t);
                    if (index<0) continue;
                    var adjusted=t.event().withStaffStep(n.event().staffStep()+offset);
                    if (PrintedReleaseRecovery.compactFlat(labels,gray,raw,w,h,x,Math.round(t.head().centerY()),g))
                        adjusted=adjusted.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FLAT);
                    notes.set(index,new DetectedNote(adjusted,t.head(),t.staffGap()));
                }
            }
            addPrintedAttack(notes,n.event().measureIndex(),bar,w,h,step,n.event().staffIndex(),g,cx,cy,1,0,n.event().stemDirection());
        }
    }

    /** Keep opposing stems in an independent column on their own written values.
     * Both rhythms must close before the next attack common to the two hands. */
    private static void voiceMember(List<ScoreNoteEvent> notes,PulseColumn c,boolean high,
            int beams,int dots,int duration) {
        int owner=-1;
        for (int i:c.indices) if (owner<0 || (high ? notes.get(i).staffStep()>notes.get(owner).staffStep()
                : notes.get(i).staffStep()<notes.get(owner).staffStep())) owner=i;
        var n=notes.get(owner);
        notes.set(owner,n.withBeamDotsAndStem(beams,dots,high?1:-1,duration).withLeadingRest(0).withFollowingRest(0));
    }

    private static void regularChordBodies(List<DetectedNote> notes,List<DetectedNote> a,List<DetectedNote> b,
            MeasureRegion bar,byte[] labels,byte[] gray,byte[] raw,int w,int h,float gap) {
        for (var d:a) {
            var head=d.head();
            if (head.area()>.36f*gap*gap || d.event().beamCount()!=1 || d.event().writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY)
                continue;
            if (a.stream().noneMatch(t->t.event().beamCount()==0 && t.head().centerX()-head.centerX()>.42f*gap
                    && t.head().centerX()-head.centerX()<.83f*gap && t.head().centerY()<head.centerY()-2.5f*gap
                    && t.head().centerY()>head.centerY()-4*gap)) continue;
            int dark=0;
            for (int y=head.minY();y<=head.maxY();y++) for (int x=head.minX();x<=head.maxX();x++)
                if ((gray[y*w+x]&255)<100 && (raw[y*w+x]&255)<100) dark++;
            if (dark<gap*gap*.08f) notes.remove(d);
        }
        if (a.size()==3 && a.get(0).event().unbeamedDurationBeats()==2 && b.size()>=4
                && Math.abs(a.get(1).head().centerX()-a.get(2).head().centerX())<.3f*gap
                && Math.abs(a.get(1).event().staffStep()-a.get(2).event().staffStep())==2) {
            var opening=a.get(0);
            int step=opening.event().staffStep();
            if (Math.min(a.get(1).event().staffStep(),a.get(2).event().staffStep())==step) {
                int x=Math.round(opening.head().centerX()),y=Math.round(opening.head().centerY());
                int other=Math.round(y-gap);
                if (diagonalBowl(gray,w,h,x,y,gap,false) && diagonalBowl(raw,w,h,x,y,gap,false)
                        && diagonalBowl(gray,w,h,x,other,gap,false) && diagonalBowl(raw,w,h,x,other,gap,false))
                    addPrintedAttack(notes,opening.event().measureIndex(),bar,w,h,step+2,0,gap,x,other,2,0,-1);
            }
        }
        if (a.size()<9) return;
        for (var d:a) {
            if (d.event().beamCount()<2 || d.head().maxY()-d.head().minY()<gap*1.18f
                    || a.stream().anyMatch(n->n!=d && Math.abs(n.head().centerX()-d.head().centerX())<gap)) continue;
            int x=Math.round(d.head().centerX()),y=Math.round(d.head().centerY()-gap);
            if (a.stream().anyMatch(n->Math.abs(n.head().centerX()-x)<gap*5 && n.event().staffStep()==d.event().staffStep()+2)
                    && PrintedReleaseRecovery.filledGrip(gray,raw,w,h,x,y,gap)) addPrintedAttack(notes,d.event().measureIndex(),bar,w,h,
                            d.event().staffStep()+2,0,gap,x,y,0,d.event().beamCount(),d.event().stemDirection());
        }
    }

    /** Lost attacks in reduced-resolution keyboard parts. A neighbouring column may
     * nominate a grip but every note must also have its own printed bowl. */
    static void compactChordInk(List<DetectedNote> notes, List<MeasureRegion> bars,
            List<Staff> staffs, List<PrintedRelease> releases, byte[] labels, byte[] gray, byte[] raw,
            int w, int h) {
        PrintedReleaseRecovery.restoreStainedHolds(notes, staffs, gray, raw, w, h);
        if (releases.isEmpty() || notes.size() > 8000) return;
        var byBar = new HashMap<Integer,List<DetectedNote>>();
        for (var d : notes)
            if (d.event().staffCount()==2)
                byBar.computeIfAbsent(d.event().measureIndex(), k -> new ArrayList<>()).add(d);
        PrintedReleaseRecovery.completePrintedGrips(notes,byBar,bars,gray,raw,w,h);
        int meter = 0;
        for (int m=0;m<bars.size();m++) {
            var row=byBar.get(m);
            if (row==null || row.size()>28) continue;
            int index=m;
            var release=releases.stream().filter(p -> p.bar()==index).findFirst().orElse(null);
            if (release!=null) { meter=2+(int)release.rests().get(1).durationBeats(); continue; }
            var bar=bars.get(m);
            float gap=row.get(0).staffGap();
            float left=bar.left()*w, span=(bar.right()-bar.left())*w;
            if (meter==0 || gap<8 || gap>16 || span<6*gap || span>24*gap || left<gap
                    || left+span+gap>w) continue;
            ledgerAccidentalHeads(notes,row,bar,labels,gray,raw,w,h);
            var upper = row.stream().filter(d -> d.event().staffIndex()==0)
                    .sorted(Comparator.comparingDouble(d -> d.head().centerX())).toList();
            var lower = row.stream().filter(d -> d.event().staffIndex()==1)
                    .sorted(Comparator.comparingDouble(d -> d.head().centerX())).toList();
            if (upper.isEmpty() || lower.isEmpty() || row.stream().anyMatch(d -> d.event().crossStaffBeam()
                    || d.event().tupletDivisor()!=1 || d.event().kind()!=ScoreNoteEvent.Kind.PITCHED
                    || ScoreNoteTiming.grace(d.event()))) continue;
            restoreOpeningBass(notes,upper,lower,staffs,bar,labels,gray,raw,w,h);
            if (upper.size()==7 && lower.size()>=4)
                bridgePrintedEighth(notes,upper,staffs,bar,labels,gray,raw,w,h);
            if (meter==4) continue;
            distantOctave(notes,upper,bar,labels,gray,raw,w,h);
            distantOctave(notes,lower,bar,labels,gray,raw,w,h);
            PrintedReleaseRecovery.pairedHollowStacks(notes,upper,lower,bar,staffs,labels,gray,raw,w,h,gap);
            PrintedReleaseRecovery.restoreShortHolds(notes,upper,lower,bar,staffs,labels,gray,raw,w,h,gap);
            regularChordBodies(notes,upper,lower,bar,labels,gray,raw,w,h,gap);
            for (var n:lower) {
                var head=n.head();
                if (head.minX()>left+span && m+1<bars.size() && bars.get(m+1).left()>bar.right()
                        && releases.stream().anyMatch(p -> p.bar()==index+1 && p.rests().get(1).durationBeats()==2)
                        && n.event().staffStep()>=2 && n.event().staffStep()<=6) notes.remove(n);
                else if (head.area()<.24f*gap*gap && n.event().beamCount()>0 && n.event().staffStep()>=8
                        && lower.stream().anyMatch(d -> d.event().beamCount()>=2
                                && d.head().centerX()<head.centerX() && head.centerX()-d.head().centerX()<gap
                                && d.head().centerY()-head.centerY()>2.5f*gap && d.head().centerY()-head.centerY()<5*gap)
                        && beamCorner(gray,w,h,head,gap) && beamCorner(raw,w,h,head,gap)) notes.remove(n);
            }
            float first=upper.get(0).head().centerX();
            if (first-left>span*.28f || first-left<gap*.75f) continue;
            joinHollowLedger(notes,upper,lower,bar,gray,raw,w,h,gap);
            if (upper.size()>=6 && lower.size()<=6 && m+1<bars.size()) {
                // A repeated lower-hand chord can lose its ledger members in both
                // successive bars. Read the full chord only from two matching bowls.
                var next=byBar.get(m+1);
                if (next==null || next.isEmpty() || bars.get(m+1).left()<=bar.right()) continue;
                var chord=next.stream().filter(d -> d.event().staffIndex()==1)
                        .sorted(Comparator.comparingDouble(d -> d.head().centerY())).toList();
                if (chord.size()!=3 || chord.stream().anyMatch(d -> d.event().positionInMeasure()<.62f
                        || Math.abs(d.head().centerX()-chord.get(0).head().centerX())>.45f*gap
                        || d.event().writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY)) continue;
                var start=lower.stream().filter(d -> Math.abs(d.head().centerX()-first)<.95f*gap).toList();
                if (start.size()<2 || start.size()>3 || start.stream().noneMatch(d -> d.event().unbeamedDurationBeats()==2)
                        || start.stream().anyMatch(d -> d.event().writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY))
                    continue;
                float other=next.stream().filter(d -> d.event().staffIndex()==0)
                        .map(d -> d.head().centerX()).min(Float::compare).orElse(-1f);
                if (other<0 || other-bars.get(m+1).left()*w > 3*gap) continue;
                if (Math.abs(chord.get(0).head().centerY()-start.get(0).head().centerY())>6*gap) continue;
                int x1=heldStack(gray,raw,w,h,first,chord), x2=heldStack(gray,raw,w,h,other,chord);
                if (x1<0 || x2<0) continue;
                notes.removeAll(start);
                for (var d:chord) {
                    addPrintedAttack(notes,m,bar,w,h,d.event().staffStep(),1,d.staffGap(),x1,
                            Math.round(d.head().centerY()),2,0,1);
                    addPrintedAttack(notes,m+1,bars.get(m+1),w,h,d.event().staffStep(),1,d.staffGap(),x2,
                            Math.round(d.head().centerY()),2,0,1);
                }
            } else if (upper.size()==3 && lower.size()>=3 && upper.get(0).event().unbeamedDurationBeats()==4
                    && upper.get(0).head().area()<gap*gap*.38f && upper.get(1).event().positionInMeasure()>.60f
                    && Math.abs(upper.get(1).head().centerX()-upper.get(2).head().centerX())<gap*.4f) {
                // A stemmed hollow dyad with one bowl classified as a tiny whole note.
                int step=upper.get(0).event().staffStep();
                int delta=Math.abs(upper.get(1).event().staffStep()-upper.get(2).event().staffStep());
                if (delta<3 || delta>7) continue;
                int x=Math.round(lower.get(0).head().centerX());
                int y=Math.round(upper.get(0).head().centerY()), high=Math.round(y-delta*gap*.5f);
                if (Math.abs(x-first)>.55f*gap || !diagonalBowl(gray,w,h,x,y,gap,true)
                        || !diagonalBowl(raw,w,h,x,y,gap,true) || !diagonalBowl(gray,w,h,x,high,gap,false)
                        || !diagonalBowl(raw,w,h,x,high,gap,false)) continue;
                notes.remove(upper.get(0));
                addPrintedAttack(notes,m,bar,w,h,step,0,gap,x,y,2,0,-1);
                addPrintedAttack(notes,m,bar,w,h,step+delta,0,gap,x,high,2,0,-1);
            }
        }
    }

    private static boolean beamCorner(byte[] ink,int w,int h,Component head,float gap) {
        int x=Math.round(head.centerX()), y=Math.round(head.centerY());
        if (x<3*gap || y<gap || x+gap>=w || y+3*gap>=h) return false;
        int thick=0;
        for (int j=y;j<y+gap;j++) {
            int dark=0;
            for (int i=x-Math.round(2.6f*gap);i<x;i++) if ((ink[j*w+i]&255)<142) dark++;
            if (dark>gap*2.1f) thick++;
        }
        if (thick<.28f*gap) return false;
        for (int i=x-2;i<=x+2;i++) {
            int dark=0;
            for (int j=y;j<y+2.8f*gap;j++) if ((ink[j*w+i]&255)<175) dark++;
            if (dark>=gap*2.25f) return true;
        }
        return false;
    }

    private static int heldStack(byte[] gray,byte[] raw,int w,int h,float center,List<DetectedNote> chord) {
        float gap=chord.get(0).staffGap();
        for (int shift : new int[]{0,1,-1,2,-2}) {
            int x=Math.round(center)+shift;
            boolean valid=true;
            for (int i=0;i<chord.size();i++) {
                int y=Math.round(chord.get(i).head().centerY());
                if (i>0 && y-chord.get(i-1).head().centerY()<1.12f*gap
                        || !diagonalBowl(gray,w,h,x,y,gap,i==0)
                        || !diagonalBowl(raw,w,h,x,y,gap,i==0)) valid=false;
            }
            if (valid) return x;
        }
        return -1;
    }

    static boolean diagonalBowl(byte[] ink,int w,int h,int x,int y,float gap,boolean clear) {
        if (x<gap || y<gap || x+gap>=w || y+gap>=h || gap<8 || gap>16) return false;
        int a=255,b=255,c=0,d=0,dark=0;
        for (int j=-2;j<=2;j++) for (int i=-2;i<=2;i++) {
            int at=Math.round(y+j*gap*.2f)*w+Math.round(x+i*gap*.25f);
            int shade=0;
            for (int v=-w;v<=w;v+=w) for (int u=-1;u<=1;u++) shade+=ink[at+v+u]&255;
            shade/=9;
            if (shade<120) dark++;
            if (i<0 && j<0) a=Math.min(a,shade);
            if (i>0 && j>0) b=Math.min(b,shade);
            if (i>=0 && i<=1 && j>=-1 && j<=0) c=Math.max(c,shade);
            if (i>=-1 && i<=0 && j>=0 && j<=1) d=Math.max(d,shade);
        }
        return dark>=8 && Math.max(a,b)<92 && Math.max(c,d)>=125
                && (clear ? Math.min(c,d)>=155 : Math.min(c,d)>=61)
                && c+d-a-b>=106;
    }

    static void addPrintedAttack(List<DetectedNote> notes,int m,MeasureRegion bar,int w,int h,
            int step,int staff,float gap,int x,int y,int duration,int beams,int direction) {
        int dx=Math.round(.6f*gap),dy=Math.round(.45f*gap);
        var head=new Component(Math.round(gap*gap),x-dx,x+dx,y-dy,y+dy,x,y);
        var note=new ScoreNoteEvent(m,(x/(float)w-bar.left())/(bar.right()-bar.left()),step,staff,2,
                y/(float)h,false,0,beams,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,duration,1,0,0,
                ScoreNoteEvent.CLEF_UNKNOWN,false,0,false,0,0,1,direction,ScoreNoteEvent.Kind.PITCHED);
        notes.add(new DetectedNote(note,head,gap));
    }

    private static void bridgePrintedEighth(List<DetectedNote> notes,List<DetectedNote> run,List<Staff> staffs,
            MeasureRegion bar,byte[] labels,byte[] gray,byte[] raw,int w,int h) {
        if (run.size()!=7 || run.stream().anyMatch(d -> d.event().beamCount()!=1 || d.event().staffStep()>3)) return;
        float gap=run.get(0).staffGap(), first=run.get(0).head().centerX();
        float unit=(run.get(6).head().centerX()-first)/7f;
        if (unit<1.6f*gap || unit>3.2f*gap) return;
        int hole=0;
        for (int i=1;i<7;i++) {
            float delta=run.get(i).head().centerX()-run.get(i-1).head().centerX();
            if (Math.abs(delta-unit)<.45f*gap) continue;
            if (hole!=0 || Math.abs(delta-2*unit)>.48f*gap) return;
            hole=i;
        }
        if (hole==0) return;
        var staff=StaffHeadAssignment.nearestHeadStaff(staffs,run.get(hole-1).head().centerY());
        if (staff==null || staff.index!=0 || staff.count!=2) return;
        int x=Math.round(first+unit*hole),y=Math.round(staff.bottom);
        int left=Math.round(x-.81f*gap),right=Math.round(x+.81f*gap),bottom=Math.round(y+4*gap);
        if (left<0 || right>=w || y<2*gap || bottom>=h) return;
        int count=0,dark=0,sx=0,sy=0;
        for (int j=y;j<=bottom;j++) for (int i=left;i<=right;i++) {
            int at=j*w+i;
            if (labels[at]!=OmrMeasurePostProcessor.NOTEHEAD) continue;
            sx+=i;sy+=j;count++;
            if ((gray[at]&255)<125 && (raw[at]&255)<125) dark++;
        }
        if (count<gap*gap*.55f || count>gap*gap*1.45f || dark<count*.58f) return;
        x=Math.round(sx/(float)count);
        y=Math.round(sy/(float)count);
        int shaft=0;
        for (int i=x+Math.round(.27f*gap);i<=right;i++)
            for (int j=y-Math.round(4*gap);j<y-gap*.55f;j++)
                if (j>=0 && labels[j*w+i]==OmrMeasurePostProcessor.STEM_OR_REST) shaft++;
        int step=Math.round((staff.bottom-y)*2/gap);
        if (shaft<gap*1.5f || step>=-1 || step< -7) return;
        addPrintedAttack(notes,run.get(0).event().measureIndex(),bar,w,h,step,0,gap,x,y,0,1,1);
    }

    /** Adjacent fragments between ledger rules sometimes produce two small heads
     * for a single hollow bowl. The low head and the other staff must separately
     * show the same hollow attack, and every rebuilt step must have a counter. */
    private static void joinHollowLedger(List<DetectedNote> notes,List<DetectedNote> upper,
            List<DetectedNote> lower,MeasureRegion bar,byte[] gray,byte[] raw,int w,int h,float gap) {
        if (upper.size()<5 || lower.size()<3) return;
        float first=upper.get(0).head().centerX();
        if (lower.stream().filter(d -> Math.abs(d.head().centerX()-first)<gap*.68f
                && d.event().unbeamedDurationBeats()==2).count()<2) return;
        var heads=upper.stream().filter(d->d.head().centerX()-first<gap*.68f)
                .sorted(Comparator.comparingDouble(d->d.head().centerY())).toList();
        if (heads.size()!=4 || heads.stream().anyMatch(d->d.event().beamCount()!=0
                || d.head().area()>gap*gap*.83f || d.event().staffStep()<9)) return;
        int step=heads.get(0).event().staffStep();
        int x=Math.round(heads.get(0).head().centerX());
        int y=Math.round(heads.get(3).head().centerY()-2.5f*gap);
        if (heads.get(1).event().staffStep()!=step-1 || heads.get(2).event().staffStep()!=step-3
                || heads.get(3).event().staffStep()!=step-5 || heads.get(1).event().writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || heads.get(2).event().writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY || Math.abs(y-heads.get(0).head().centerY())>.3f*gap
                || Math.abs(heads.get(1).head().centerY()+heads.get(2).head().centerY()-2*(y+gap))>.35f*gap) return;
        for (int delta : new int[]{0,2,5}) {
            int row=Math.round(y+delta*gap*.5f);
            if (!diagonalBowl(gray,w,h,x,row,gap,delta==5) || !diagonalBowl(raw,w,h,x,row,gap,delta==5))
                return;
        }
        notes.remove(heads.get(1));
        notes.remove(heads.get(2));
        addPrintedAttack(notes,heads.get(0).event().measureIndex(),bar,w,h,step-2,0,gap,x,Math.round(y+gap),2,0,-1);
    }

    /** The same two islands may appear as a flat just before the next head. */
    static boolean pairedDots(byte[] ink,int w,int h,int x,int y,float gap) {
        if (gap<8 || gap>16 || x<0 || y<gap || y+gap>=h || x+3*gap>=w) return false;
        int r=Math.round(.16f*gap);
        int count=(2*r+1)*(2*r+1);
        int a=0,b=0,c=0;
        for (int i=-r;i<=r;i++) for (int j=-r;j<=r;j++) {
            int p=(y+j)*w+x+i;
            a+=ink[p+Math.round(1.22f*gap)]&255;
            b+=ink[p+Math.round(2.06f*gap)]&255;
            c+=ink[p+Math.round(1.64f*gap)]&255;
        }
        return Math.max(a,b)<144*count && c-Math.max(a,b)>29*count;
    }

    private static boolean doubleDotColumn(List<ScoreNoteEvent> notes,PulseColumn first,
            byte[] gray,byte[] raw,int w,int h,float left,float span,float gap) {
        int x=Math.round(left+first.x*span);
        for (int i:first.indices) {
            var n=notes.get(i);
            int y=Math.round(n.pageY()*h-((n.staffStep()&1)==0?.5f*gap:0));
            if (pairedDots(gray,w,h,x,y,gap) && pairedDots(raw,w,h,x,y,gap)) return true;
        }
        return false;
    }

    static boolean shortRestInk(byte[] labels,byte[] gray,byte[] raw,int w,int h,int x,int y,float gap,boolean two) {
        if (x<gap || y<2*gap || x+gap>=w || y+2*gap>=h || gap<8 || gap>16) return false;
        int heads=0,top=0,bottom=0;
        for (int j=-Math.round(gap);j<=gap*1.3f;j++) for (int i=-Math.round(.65f*gap);i<=gap*.5f;i++) {
            int at=(y+j)*w+x+i;
            if (labels[at]==OmrMeasurePostProcessor.NOTEHEAD) heads++;
            if ((gray[at]&255)>=130 || (raw[at]&255)>=130) continue;
            if (j>=-.55f*gap && j<.25f*gap && i>=-.5f*gap && i<.33f*gap) top++;
            if (j>=.30f*gap && j<=1.05f*gap) bottom++;
        }
        return heads<gap*gap*.036f && top>gap*gap*.19f
                && (two ? bottom>.36f*gap*gap : bottom<.26f*gap*gap);
    }

    private static void setGap(List<ScoreNoteEvent> notes,PulseColumn col,float before,float after) {
        for (int i:col.indices)
            notes.set(i,notes.get(i).withLeadingRest(before).withFollowingRest(after));
    }

    private static ScoreRestEvent shortRest(int m,float left,float span,SixteenthRestDetector.Staff staff,
            int h,float x,double beats) {
        return new ScoreRestEvent(m,(x-left)/span,(staff.top()+staff.bottom())*.5f/h,
                staff.gap()*(beats==1?2.8f:2.2f)/h,staff.index(),2,beats);
    }

    private static int confirmedQuarter(byte[] gray,byte[] raw,int w,int h,
            SixteenthRestDetector.Staff staff,float at) {
        float mid=(staff.top()+staff.bottom())*.5f;
        int a=PrintedReleaseRecovery.releaseCenter(gray,w,h,mid,staff.gap(),at,false);
        int b=PrintedReleaseRecovery.releaseCenter(raw,w,h,mid,staff.gap(),at,false);
        return a>=0 && b>=0 && Math.abs(a-b)<.33f*staff.gap() ? a : -1;
    }

    /** In compact print the two hands independently preserve different parts of
     * the pulse. Register rests and complete interlocking columns. */
    static RestLead pairedTriplePulses(RestLead voices,List<MeasureRegion> bars,
            List<PrintedRelease> releases,List<SixteenthRestDetector.Staff> staffs,byte[] labels,byte[] gray,byte[] raw,int w,int h) {
        if (releases.isEmpty()) return voices;
        var notes=new ArrayList<>(voices.notes());
        var lanes=new HashMap<Integer,List<Integer>>();
        for (int i=0;i<notes.size();i++) {
            var n=notes.get(i);
            if (n.staffCount()==2) lanes.computeIfAbsent(n.measureIndex()*2+n.staffIndex(),k->new ArrayList<>()).add(i);
        }
        var remade=new ArrayList<>(voices.rests());
        boolean triple=false;
        for (int m=0;m<bars.size();m++) {
            int index=m;
            var release=releases.stream().filter(p->p.bar()==index).findFirst().orElse(null);
            if (release!=null) { triple=release.rests().get(1).durationBeats()==1; continue; }
            if (!triple || !lanes.containsKey(2*m) || !lanes.containsKey(2*m+1)) continue;
            var bar=bars.get(m);
            var staff=pulseStaff(staffs,bar,0,h);
            if (staff==null || staff.gap()<8 || staff.gap()>16 || bar.cadenceQuarterBeats()!=0) continue;
            float gap=staff.gap()/((bar.right()-bar.left())*w);
            if (gap<1/24f || gap>1/6f) continue;
            var a=pulseColumns(notes,lanes.get(2*m),gap);
            var b=pulseColumns(notes,lanes.get(2*m+1),gap);
            float left=bar.left()*w,span=(bar.right()-bar.left())*w;
            var bass=pulseStaff(staffs,bar,1,h);
            if (bass==null || Math.abs(bass.gap()-staff.gap())>.2f*staff.gap()) continue;
            parallelOctaves(notes, b, h, bass.gap());
            var prior=voices.rests().stream().filter(r->r.measureIndex()==index).toList();
            if (prior.stream().anyMatch(r->r.isFullMeasure() || r.staffCount()!=2)) continue;
            int y=Math.round((staff.top()+staff.bottom())*.5f);
            int yb=Math.round((bass.top()+bass.bottom())*.5f);
            float g=staff.gap();
            if (a.size()==2 && b.size()==2 && prior.stream().allMatch(r->r.durationBeats()==.5) && a.get(0).matches(b.get(0),gap)
                    && a.get(1).matches(b.get(1),gap) && a.get(0).beams>0 && b.get(0).beams>0
                    && a.get(1).held && b.get(1).held && a.get(1).size()>=2 && b.get(1).size()>=2
                    && a.get(1).x-a.get(0).x>4.7f*gap) {
                int x=Math.round(left+span*a.get(0).x+2.32f*g);
                if (shortRestInk(labels,gray,raw,w,h,x,y,g,false) && (shortRestInk(labels,gray,raw,w,h,x,yb,bass.gap(),false)
                        || shortRestInk(labels,gray,raw,w,h,x,yb-1,bass.gap(),false))) {
                    remade.removeIf(r->r.measureIndex()==index);
                    for (var hand:List.of(staff,bass)) remade.add(shortRest(m,left,span,hand,h,x,.5));
                    for (var hand:List.of(a,b)) {
                        setPulse(notes,hand,4,16);
                        setGap(notes,hand.get(0),0,.5f);
                    }
                    continue;
                }
            }
            if (a.size()==3 && b.size()==3 && a.get(0).matches(b.get(0),gap)
                    && a.get(1).matches(b.get(1),gap) && a.get(2).matches(b.get(2),gap)
                    && a.get(2).held && b.get(2).held && a.get(0).beams>0 && b.get(0).beams>0
                    && a.get(1).beams>0 && b.get(1).beams>0 && a.get(1).x-a.get(0).x>4.2f*gap
                    && a.get(2).x-a.get(1).x>1.7f*gap && prior.stream().allMatch(r->r.durationBeats()<=.5)) {
                int x=Math.round(left+(a.get(0).x+a.get(1).x)*.5f*span);
                if (PrintedReleaseRecovery.compactFlagPair(labels,gray,raw,w,h,x,y,g) && PrintedReleaseRecovery.compactFlagPair(labels,gray,raw,w,h,x,yb,bass.gap())) {
                    remade.removeIf(r->r.measureIndex()==index);
                    for (var hand:List.of(staff,bass)) remade.add(shortRest(m,left,span,hand,h,x,.25));
                    for (var hand:List.of(a,b)) {
                        setPulse(notes,hand,4,2,16);
                        setGap(notes,hand.get(0),0,.25f);
                    }
                    continue;
                }
            }
            if (a.size()==5 && b.size()==3 && a.get(0).matches(b.get(0),gap) && a.get(0).size()==2
                    && a.get(1).size()==2 && a.get(1).matches(b.get(1),gap) && (a.get(1).dots==1 || a.get(2).dots==1)
                    && a.get(1).quarter && a.get(3).matches(b.get(2),gap) && a.get(4).size()==2
                    && a.get(4).beams>0 && b.stream().allMatch(c->c.size()==2)
                    && a.get(1).x-a.get(0).x>3.7f*gap && prior.isEmpty()) {
                int rest=Math.round(left+(a.get(0).x+a.get(1).x)*.5f*span);
                if (shortRestInk(labels,gray,raw,w,h,rest,y,g,false)) {
                    remade.add(shortRest(m,left,span,staff,h,rest,.5));
                    setPulse(notes,b,8,8,8);
                    setPulse(notes,a,4,4,4,4,4);
                    setGap(notes,a.get(0),0,.5f);
                    voiceMember(notes,a.get(1),true,0,1,1);
                    voiceMember(notes,a.get(1),false,1,0,0);
                    voiceMember(notes,a.get(2),false,1,0,0);
                    voiceMember(notes,a.get(3),false,1,0,0);
                    voiceMember(notes,a.get(4),true,1,0,0);
                    voiceMember(notes,a.get(4),false,1,0,0);
                    continue;
                }
            }
            // A dotted lower chord can carry the three upper eighths before a
            // shared gap. The two printed rests in each hand are independent.
            if (a.size()==3 && b.size()==1 && a.get(0).matches(b.get(0),gap)
                    && a.get(0).size()==2 && a.get(1).size()==1 && a.get(2).size()==2
                    && a.stream().allMatch(c->c.beams>0) && b.get(0).size()==2 && b.get(0).dots==1
                    && prior.stream().anyMatch(r->r.durationBeats()==.5 && r.staffIndex()==0)) {
                int x=Math.round(left+span*prior.stream().filter(r->r.durationBeats()==.5 && r.staffIndex()==0)
                        .findFirst().get().positionInMeasure());
                int q=confirmedQuarter(gray,raw,w,h,staff,x+g*2.25f);
                int p=confirmedQuarter(gray,raw,w,h,bass,x+g*2.25f);
                if (q>=0 && p>=0 && Math.abs(q-p)<.5f*g && x>left+span*a.get(2).x+g
                        && shortRestInk(labels,gray,raw,w,h,x,y,g,false)
                        && (shortRestInk(labels,gray,raw,w,h,x,yb,bass.gap(),false)
                        || shortRestInk(labels,gray,raw,w,h,x,yb-1,bass.gap(),false))) {
                    remade.removeIf(r->r.measureIndex()==index);
                    for (var hand:List.of(staff,bass)) {
                        remade.add(shortRest(m,left,span,hand,h,x,.5));
                        remade.add(shortRest(m,left,span,hand,h,hand==staff?q:p,1));
                    }
                    setPulse(notes,a,4,4,4);
                    setPulse(notes,b,12);
                    voiceMember(notes,a.get(0),true,0,0,1);
                    voiceMember(notes,a.get(0),false,1,0,0);
                    setGap(notes,a.get(2),0,1.5f);
                    setGap(notes,b.get(0),0,1.5f);
                    continue;
                }
            }
            // A concluding sixteenth run is registered by the other hand's three
            // eighths. Require written rests before the beam, including both flags.
            if ((a.size()==7 || a.size()==8) && b.size()==4 && prior.isEmpty() && b.get(0).x<.15f
                    && b.subList(1,4).stream().allMatch(c->c.beams==1 && c.size()==1)) {
                int start=a.size()-7;
                var run=a.subList(start,a.size());
                boolean aligned=run.stream().allMatch(c->c.size()==1 && c.beams>=1 && c.beams<=2)
                        && run.stream().filter(c->c.beams==2).count()>=3 && run.get(6).x>.86f;
                for (int j=0;j<3;j++) aligned&=run.get(1+2*j).matches(b.get(1+j),gap);
                for (int j=2;j<7;j++) {
                    float delta=run.get(j).x-run.get(j-1).x;
                    if (delta<gap*1.3f || delta>gap*2.2f) aligned=false;
                }
                float first=left+run.get(0).x*span;
                int flag=Math.round(first-1.92f*g);
                int lead=start==0 ? confirmedQuarter(gray,raw,w,h,staff,left+b.get(0).x*span)
                        : Math.round(first-3.82f*g);
                if (aligned && lead>left && flag-lead>g*1.4f
                        && shortRestInk(labels,gray,raw,w,h,flag,y,g,true)
                        && (start==0 || a.get(0).matches(b.get(0),gap) && a.get(0).beams==1
                        && shortRestInk(labels,gray,raw,w,h,lead,y,g,false))) {
                    remade.add(shortRest(m,left,span,staff,h,lead,start==0?1:.5));
                    remade.add(shortRest(m,left,span,staff,h,flag,.25));
                    setPulse(notes,run,2,2,2,2,2,2,2);
                    setPulse(notes,b,12,4,4,4);
                    if (start==0) setGap(notes,run.get(0),1.25f,0);
                    else {
                        setPulse(notes,a.subList(0,1),4);
                        setGap(notes,a.get(0),0,.75f);
                    }
                    continue;
                }
            }
            if (a.size()<2 || b.size()<2 || !a.get(0).matches(b.get(0),gap)) continue;
            // The eighth and quarter rests after the opening chord have to be
            // present at the same location on both staves.
            if (a.size()==2 && b.size()==2 && a.get(1).matches(b.get(1),gap) && a.get(1).x>.69f
                    && a.get(0).beams==1 && b.get(0).beams==1 && a.get(1).quarter && b.get(1).quarter
                    && prior.stream().anyMatch(r->r.durationBeats()==.5)) {
                int x=Math.round(left+span*(a.get(0).x+(a.get(1).x-a.get(0).x)*.31f));
                int q=confirmedQuarter(gray,raw,w,h,staff,x+g*2.15f);
                int p=confirmedQuarter(gray,raw,w,h,bass,x+g*2.15f);
                if (q>=0 && p>=0 && Math.abs(q-p)<.5f*g && shortRestInk(labels,gray,raw,w,h,x,y,g,false)
                        && (shortRestInk(labels,gray,raw,w,h,x,yb,bass.gap(),false)
                        || shortRestInk(labels,gray,raw,w,h,x,yb-1,bass.gap(),false))) {
                    remade.removeIf(r->r.measureIndex()==index);
                    for (var hand:List.of(staff,bass)) {
                        remade.add(shortRest(m,left,span,hand,h,x,.5));
                        remade.add(shortRest(m,left,span,hand,h,hand==staff?q:p,1));
                    }
                    for (var hand:List.of(a,b)) {
                        setPulse(notes,hand,4,8);
                        setGap(notes,hand.get(0),0,1.5f);
                    }
                    continue;
                }
            }
            // Matching dotted chordal figures. A cross-staff dot is not a
            // separate rest when it lies within the printed chord's dot field.
            if (a.size()==b.size() && (a.size()==3 || a.size()==4) && a.get(0).x<.23f
                    && a.stream().allMatch(c->c.size()>=2 && !c.held) && b.stream().allMatch(c->c.size()>=2 && !c.held)) {
                int j=a.size()-2;
                boolean aligned=true;
                for (int i=1;i<a.size();i++) aligned&=a.get(i).matches(b.get(i),gap);
                if (aligned && b.get(j).dots==1 && a.get(j).quarter && a.get(j+1).beams==1 && b.get(j+1).beams==1
                        && a.get(j+1).x-a.get(j).x>3.35f*gap
                        && prior.stream().allMatch(r->r.staffIndex()==1 && r.durationBeats()==.5
                        && Math.abs(r.positionInMeasure()-b.get(j).x-gap*1.5f)<gap*.45f)
                        && (j==1 && a.get(0).quarter && b.get(0).quarter
                        || j==2 && a.get(0).dots>0 && b.get(0).dots>0 && a.get(1).beams>=2)) {
                    remade.removeIf(r->r.measureIndex()==index);
                    for (var hand:List.of(a,b)) {
                        if (j==1) setPulse(notes,hand,8,12,4);
                        else setPulse(notes,hand,7,1,12,4);
                    }
                    continue;
                }
            }
            if (!prior.isEmpty()) continue;
            if (a.size()==3 && b.size()==2 && a.get(0).beams==1 && a.get(0).dots>0 && a.get(1).beams>=2
                    && a.get(2).quarter && b.get(0).size()==1 && b.get(1).x-a.get(2).x>2.35f*gap) {
                int x=Math.round(left+b.get(0).x*span);
                int by=Math.round(notes.get(b.get(0).indices.get(0)).pageY()*h);
                int q=confirmedQuarter(gray,raw,w,h,staff,left+b.get(1).x*span);
                if (q>0 && diagonalBowl(gray,w,h,x,by,bass.gap(),false) && diagonalBowl(raw,w,h,x,by,bass.gap(),false)) {
                    remade.add(shortRest(m,left,span,staff,h,q,1));
                    boolean twice=doubleDotColumn(notes,a.get(0),gray,raw,w,h,left,span,g);
                    if (twice) {
                        for (int i:a.get(1).indices) {
                            var n=notes.get(i);
                            if (n.writtenAccidental()==ScoreNoteEvent.ACCIDENTAL_FLAT)
                                notes.set(i,n.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FROM_KEY));
                        }
                    }
                    setPulse(notes,a,twice?7:6,twice?1:2,8);
                    setPulse(notes,b,16,8);
                    setGap(notes,a.get(2),0,1);
                    continue;
                }
            }
            if (a.size()<2 || b.size()<2 || !a.get(0).matches(b.get(0),gap)
                    || a.get(0).x>.27f || a.get(a.size()-1).x<.65f || b.get(b.size()-1).x<.65f
                    && !(a.size()==6 && b.size()==3 && b.get(2).x>.48f && a.get(2).matches(b.get(2),gap)
                    && a.get(0).size()==2 && a.get(2).size()==2 && a.get(2).quarter
                    && b.stream().allMatch(c->c.size()>=2))) continue;
            for (int i=0;i<2;i++) {
                var sustained=i==0?a:b;
                var moving=i==0?b:a;
                if (sustained.size()!=2 || !sustained.get(1).matches(moving.get(moving.size()-1),gap)
                        || !sustained.get(0).held || sustained.get(0).size()<2 || sustained.get(1).size()<2) continue;
                if (moving.size()==3 && Math.abs(2*moving.get(1).x-moving.get(0).x-moving.get(2).x)<.6f*gap
                        && moving.stream().noneMatch(c->c.held) && moving.stream().anyMatch(c->c.beams==0 || c.quarter)) {
                    setPulse(notes,sustained,16,8);
                    setPulse(notes,moving,8,8,8);
                } else if (moving.size()==4 && moving.get(0).dots==2 && moving.get(0).beams==1
                        && moving.get(1).beams>=2 && moving.get(3).quarter && moving.get(0).size()>1) {
                    setPulse(notes,sustained,16,8);
                    setPulse(notes,moving,7,1,8,8);
                }
            }
            if (a.size()==3 && b.size()==3 && a.get(1).matches(b.get(1),gap) && a.get(2).matches(b.get(2),gap)
                    && a.get(0).beams==0 && b.get(0).beams==0 && (a.get(0).held || b.get(0).held)
                    && a.get(1).dots>0 && b.get(1).dots>0 && a.get(2).beams>=2 && b.get(2).beams>=2) {
                setPulse(notes,a,16,6,2);
                setPulse(notes,b,16,6,2);
            }
            // A held line and a moving dotted figure. The intervening attack
            // belongs to the opposite stem and must not shorten the chord.
            if (a.size()==2 && b.size()==4 && a.get(1).matches(b.get(2),gap)
                    && a.get(0).held && a.get(0).size()==2 && a.get(1).size()==2 && a.get(1).quarter
                    && b.get(0).held && b.get(0).dots==1 && b.get(0).size()==2 && b.get(2).size()==2
                    && b.get(1).size()==1 && b.get(1).beams==1 && b.get(3).size()==1 && b.get(3).beams==1) {
                setPulse(notes,a,16,8);
                setPulse(notes,b,12,4,4,4);
                voiceMember(notes,b.get(0),false,0,0,2);
                voiceMember(notes,b.get(2),false,0,0,1);
                continue;
            }
            if (a.size()==4 && b.size()==3 && a.get(0).size()==2 && a.get(0).held && a.get(0).dots==1
                    && a.get(1).matches(b.get(1),gap) && a.get(3).matches(b.get(2),gap)
                    && a.get(1).size()==1 && a.get(1).dots>0 && a.get(2).size()==1 && a.get(2).beams>=1
                    && a.get(3).size()==2 && b.get(0).size()==2 && b.get(2).beams==1) {
                setPulse(notes,a,8,12,4,4);
                setPulse(notes,b,8,12,4);
                voiceMember(notes,a.get(0),false,0,0,2);
                voiceMember(notes,a.get(0),true,0,0,1);
                voiceMember(notes,a.get(3),true,1,0,0);
                voiceMember(notes,a.get(3),false,1,0,0);
                continue;
            }
            // Shared regular beams can be recovered from complementary hands,
            // even if a stem touches one of the staff rules.
            if ((a.size()==4 || a.size()==5) && a.size()==b.size() && a.get(0).x<.2f
                    && a.get(a.size()-1).x>.8f && a.stream().noneMatch(c->c.held) && b.stream().noneMatch(c->c.held)) {
                boolean valid=true;
                for (int j=1;j<a.size();j++) {
                    float delta=a.get(j).x-a.get(j-1).x;
                    if (!a.get(j).matches(b.get(j),gap) || a.get(j).beams==0 || b.get(j).beams==0
                            || delta<1.52f*gap || delta>(j==1?4.3f:3.4f)*gap) valid=false;
                }
                if (valid && a.get(0).dots>0 && (b.get(0).dots>0 || a.size()==4 && a.get(0).dots==2)
                        && (a.size()==4 && a.get(0).size()==2 && b.get(0).size()==2
                        || a.size()==5 && a.get(0).quarter && b.stream().allMatch(c->c.size()==2))) {
                    for (var hand:List.of(a,b)) {
                        if (a.size()==4) setPulse(notes,hand,12,4,4,4);
                        else setPulse(notes,hand,8,4,4,4,4);
                    }
                    continue;
                }
            }
            if (a.size()==6 && (b.size()==6 || b.size()==7 || b.size()==3)
                    && a.get(0).quarter && a.get(1).quarter && a.get(0).matches(b.get(0),gap)
                    && Math.abs(a.get(1).x-b.get(1).x)<.6f*gap
                    && Math.abs(a.get(2).x-b.get(b.size()==7?3:2).x)<(b.size()==6 && b.get(2).size()==2?1.13f:.5f)*gap
                    && a.get(1).x-a.get(0).x>2.6f*gap && a.get(2).x-a.get(1).x>2.4f*gap) {
                boolean valid=true;
                for (int j=3;j<6;j++) {
                    float delta=a.get(j).x-a.get(j-1).x;
                    if (a.get(j).beams==0 || delta<1.48f*gap || delta>2.38f*gap
                            || b.size()>3 && !a.get(j).matches(b.get(j+b.size()-6),gap)) valid=false;
                }
                if (valid && a.subList(2,6).stream().filter(c->c.beams==2).count()>=2) {
                    setPulse(notes,a,8,8,2,2,2,2);
                    if (b.size()==3 && a.get(0).size()==2 && a.get(2).size()==2 && a.get(2).quarter) {
                        voiceMember(notes,a.get(0),true,0,0,1);
                        voiceMember(notes,a.get(0),false,0,0,2);
                        voiceMember(notes,a.get(2),false,0,0,1);
                        voiceMember(notes,a.get(2),true,2,0,0);
                    }
                    if (b.size()==3) setPulse(notes,b,8,8,8);
                    else if (b.size()==6) setPulse(notes,b,8,8,2,2,2,2);
                    else setPulse(notes,b,8,4,4,2,2,2,2);
                    continue;
                }
            }
            // Three independently aligned, evenly spaced attacks in each hand.
            // Reject sustained values, dots across both hands and a closing flag.
            if (a.size()==3 && b.size()==3 && a.get(1).matches(b.get(1),gap) && a.get(2).matches(b.get(2),gap)
                    && Math.abs(2*a.get(1).x-a.get(0).x-a.get(2).x)<.95f*gap
                    && a.get(1).x-a.get(0).x>2.35f*gap && a.get(2).x-a.get(1).x>2.35f*gap
                    && a.stream().noneMatch(c->c.held || c.dots>1) && b.stream().noneMatch(c->c.held || c.dots>1)
                    && !((a.get(1).dots>0 || b.get(1).dots>0) && a.get(2).beams>0 && b.get(2).beams>0
                    && a.get(1).x-a.get(0).x<a.get(2).x-a.get(1).x-.5f*gap)
                    && (a.stream().anyMatch(c->c.quarter) || b.stream().anyMatch(c->c.quarter))) {
                setPulse(notes,a,8,8,8);
                setPulse(notes,b,8,8,8);
            }

            if (a.size()==4 && b.size()==7 && a.get(1).matches(b.get(3),gap) && a.get(2).matches(b.get(5),gap)
                    && a.get(0).quarter && a.get(1).quarter && a.get(2).dots==1 && a.get(3).beams>0
                    && b.stream().allMatch(c->c.size()==1 && c.beams>0) && b.get(1).beams==2 && b.get(1).dots>0
                    && a.get(3).x>b.get(6).x+.8f*gap) {
                setPulse(notes,a,8,8,6,2);
                setPulse(notes,b,4,3,1,4,4,4,4);
            }
            if (a.size()==5 && b.size()==4 && a.get(1).matches(b.get(1),gap) && a.get(2).matches(b.get(2),gap)
                    && a.get(4).matches(b.get(3),gap) && a.get(0).dots==1 && a.get(0).beams==1
                    && b.get(1).beams==2 && b.get(2).dots==1 && a.get(2).quarter && a.get(3).direction<0
                    && a.get(2).direction>0 && a.get(4).size()==2 && a.get(4).direction==0) {
                boolean twice=doubleDotColumn(notes,a.get(0),gray,raw,w,h,left,span,g)
                        && doubleDotColumn(notes,b.get(0),gray,raw,w,h,left,span,g);
                setPulse(notes,a,twice?7:6,twice?1:2,12,4,4);
                setPulse(notes,b,twice?7:6,twice?1:2,12,4);
            }
        }
        remade.sort(Comparator.comparingInt(ScoreRestEvent::measureIndex).thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return new RestLead(notes,remade);
    }

    // Two parallel octave shapes can be compressed against the staff.
    // Require both heads to move together and the following chord to
    // repeat the disputed head at the same height.
    private static void parallelOctaves(List<ScoreNoteEvent> notes, List<PulseColumn> row, int h, float gap) {
        for (int i = 1; i + 1 < row.size(); i++) {
            var first = row.get(i - 1);
            var next = row.get(i);
            if (first.size() != 2 || next.size() != 2 || first.direction < 1 || next.direction < 1) continue;
            var high = notes.get(first.indices.get(0));
            var low = notes.get(first.indices.get(1));
            int at = next.indices.get(0);
            var top = notes.get(at);
            var bottom = notes.get(next.indices.get(1));
            if (high.stemDirection() != 1 || top.stemDirection() != 1 || high.staffStep() - low.staffStep() != 7 || bottom.staffStep() >= -4
                    || top.staffStep() != high.staffStep() || top.tiedFromPrevious()) continue;
            for (int k : row.get(i + 1).indices) {
                var witness = notes.get(k);
                if (parallelOctaveStep(high, low, top, bottom, witness, h, gap))
                    notes.set(at, top.withStaffStep(witness.staffStep()));
            }
        }
    }

    static boolean parallelOctaveStep(ScoreNoteEvent high, ScoreNoteEvent low,
            ScoreNoteEvent top, ScoreNoteEvent bottom, ScoreNoteEvent witness, int h, float gap) {
        int step = bottom.staffStep() + 7;
        if (step != witness.staffStep() || step == top.staffStep()
                || Math.abs(witness.pageY() - top.pageY()) * h > .22f * gap) return false;
        float change = (low.staffStep() - bottom.staffStep()) * gap * .5f;
        float span = (low.pageY() - high.pageY()) * h;
        return Math.abs(change) >= .5f * gap && Math.abs(span - 3.5f * gap) < .48f * gap
                && Math.abs((bottom.pageY() - low.pageY()) * h - change) < .28f * gap
                && Math.abs((top.pageY() - high.pageY()) * h - change) < .28f * gap
                && Math.abs((bottom.pageY() - top.pageY()) * h - span) < .25f * gap;
    }

    private static final class PulseColumn {
        final List<Integer> indices=new ArrayList<>();
        final float x;
        int beams,dots,direction;
        boolean held,quarter;
        PulseColumn(float x) { this.x=x; }
        boolean matches(PulseColumn other,float gap) { return Math.abs(x-other.x)<.5f*gap; }
        int size() { return indices.size(); }
    }

    private static List<PulseColumn> pulseColumns(List<ScoreNoteEvent> notes,List<Integer> indices,float gap) {
        if (indices.size()>16) return List.of();
        var columns=new ArrayList<PulseColumn>();
        PulseColumn c=null;
        for (int i:indices) {
            var n=notes.get(i);
            if (!PrintedReleaseRecovery.plainPulse(n.withoutIncomingTie()) || n.beamCount()>3) return List.of();
            if (c==null || n.positionInMeasure()-c.x>gap*1.3f) {
                c=new PulseColumn(n.positionInMeasure());
                columns.add(c);
            }
            if (Math.abs(n.positionInMeasure()-c.x)>(c.size()==1 && c.quarter && n.beamCount()==0?.81f:.65f)*gap || c.size()>=4) return List.of();
            c.indices.add(i);
            c.direction+=Integer.signum(n.stemDirection());
            c.beams=Math.max(c.beams,n.beamCount());
            c.dots=Math.max(c.dots,n.augmentationDots());
            c.held|=n.unbeamedDurationBeats()==2;
            c.quarter|=n.unbeamedDurationBeats()==1;
        }
        return columns;
    }

    // Durations in thirty-seconds. Keep opposing voices in a split final chord.
    private static void setPulse(List<ScoreNoteEvent> notes,List<PulseColumn> columns,int... lengths) {
        for (int j=0;j<columns.size();j++) {
            var column=columns.get(j);
            int duration=lengths[j];
            int beams=duration>=8 ? 0 : duration>=4 ? 1 : duration>=2 ? 2 : 3;
            int dots=duration==7 ? 2 : duration==3 || duration==6 || duration==12 ? 1 : 0;
            for (int i:column.indices) {
                var n=notes.get(i);
                int direction=column.direction==0 ? n.stemDirection() : Integer.signum(column.direction);
                notes.set(i,n.withPositionInMeasure(column.x).withBeamDotsAndStem(beams,dots,direction,
                        duration>=16?2:duration>=8?1:0).withLeadingRest(0).withFollowingRest(0));
            }
        }
    }

    // A single down-flag can break at the printed rules while its open
    // shoulder and returning hook remain visible in both exposures.
    static RestLead terminalBassReturns(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests,
            List<MeasureRegion> bars, List<SixteenthRestDetector.Staff> staffs,
            byte[] gray, byte[] raw, int w, int h) {
        if (gray == raw || !RasterEvidence.sameRaster(gray, raw) || gray.length != (long) w * h)
            return new RestLead(notes, rests);
        List<ScoreNoteEvent> edits = null;
        List<ScoreRestEvent> added = null;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            int m = n.measureIndex();
            if (m < 0 || m >= bars.size() || n.staffCount() < 3 || n.staffIndex() != n.staffCount() - 1
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.tiedFromPrevious() || n.crossStaffBeam() || n.tupletDivisor() != 1
                    || n.stemDirection() > 0 || n.augmentationDots() != 0 || n.articulations() != 0
                    || !(n.beamCount() == 0 && n.unbeamedDurationBeats() == 1
                            || n.beamCount() == 2 && n.unbeamedDurationBeats() == 0)
                    || n.followingRestBeats() > .5 || n.positionInMeasure() < .55f) continue;
            var bar = bars.get(m);
            float span = (bar.right() - bar.left()) * w;
            int x = Math.round(bar.left() * w + span * n.positionInMeasure()), y = Math.round(n.pageY() * h);
            float gap = 0;
            for (var staff : staffs) {
                if (staff.index() != n.staffIndex() || staff.count() != n.staffCount()
                        || staff.bottom() < bar.top() * h || staff.top() > bar.bottom() * h) continue;
                float[] at = staff.pitchTrack() == null ? new float[]{staff.bottom(), staff.gap()}
                        : staff.pitchTrack().at(x);
                if (Math.abs(at[0] - y - n.staffStep() * .5f * at[1]) <= .40f * at[1]) {
                    if (gap != 0) { gap = 0; break; }
                    gap = at[1];
                }
            }
            if (!(gap >= 9 && gap <= 25 && bar.right() * w - x >= 6 * gap && bar.right() * w - x < 16 * gap))
                continue;
            if (!DownFlagBranchOwnership.singleDownFlag(gray, w, h, x, y, gap)
                    || !DownFlagBranchOwnership.singleDownFlag(raw, w, h, x, y, gap)) continue;
            ScoreNoteEvent prior = null;
            boolean conflict = false;
            for (var a : notes) {
                if (a == n || a.measureIndex() != m || a.staffIndex() != n.staffIndex()) continue;
                if (a.staffCount() != n.staffCount() || (n.positionInMeasure()-a.positionInMeasure())*span < 2*gap) {
                    conflict = true;
                    break;
                }
                if (prior == null || a.positionInMeasure() > prior.positionInMeasure()) prior = a;
            }
            if (conflict || prior == null || prior.beamCount() != 1 || prior.augmentationDots() != 0) continue;
            float distance = (n.positionInMeasure() - prior.positionInMeasure()) * span;
            if (distance < gap * 3 || distance > gap * 8) continue;
            ScoreRestEvent terminal = null;
            for (var r : rests) {
                if (r.measureIndex() != m || r.staffIndex() != n.staffIndex()
                        || r.positionInMeasure() < prior.positionInMeasure()) continue;
                if (r.staffCount() != n.staffCount() || terminal != null || r.durationBeats() != .5
                        || Math.abs((r.positionInMeasure() - n.positionInMeasure()) * span - distance) > gap) {
                    conflict = true;
                    break;
                }
                terminal = r;
            }
            if (conflict) continue;
            if (terminal == null) {
                // A broken returning flag can be counted as two bands. Only
                // override that reading beside a confirmed printed eighth rest.
                if (n.beamCount() != 0 || n.followingRestBeats() != 0) continue;
                terminal = closingEighthCrop(gray, raw, w, h, bar, n, x + Math.round(distance),
                        y + gap * n.staffStep() * .5f, gap);
                if (terminal == null) continue;
                if (added == null) added = new ArrayList<>(rests);
                added.add(terminal);
            }
            if (edits == null) edits = new ArrayList<>(notes);
            edits.set(i, n.withBeamAndStem(1, -1, 0).withFollowingRest(.5f));
        }
        if (added != null) added.sort(Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return new RestLead(edits == null ? notes : edits, added == null ? rests : added);
    }

    private static ScoreRestEvent closingEighthCrop(byte[] gray, byte[] raw, int w, int h,
            MeasureRegion bar, ScoreNoteEvent n, int x, float floor, float g) {
        var fit = PrintedDirectionStaff.printedRules(gray, w, h, x, floor, g);
        if (fit == null || Math.abs(fit[0] - floor) > .5f * g
                || !StaffHeadAssignment.confirmsPairEdge(raw, w, h, x, fit)) return null;
        float gap = fit[1];
        int size = Math.round(gap * 6), left = x - size / 2, top = Math.round(fit[0] - gap * 5);
        if (left < 0 || left < bar.left() * w || left + size > bar.right() * w
                || left + size > w || top < 0 || top + size > h) return null;
        var staff = new SixteenthRestDetector.Staff(fit[0] - top - 4 * gap, fit[0] - top, gap,
                n.staffIndex(), n.staffCount());
        float cx = 0, cy = 0, extent = 0;
        for (var plane : new byte[][]{gray, raw}) {
            byte[] cut = new byte[size * size];
            for (int y = 0; y < size; y++)
                System.arraycopy(plane, (top+y) * w + left, cut, y * size, size);
            var found = SixteenthRestDetector.detect(cut, size, size,
                    List.of(new MeasureRegion(0, 1, 0, 1)), List.of(staff), List.of());
            if (found.size()!=1) return null;
            var r = found.get(0);
            float u = left + r.positionInMeasure()*size, v = top + r.pageY()*size;
            if (r.durationBeats()!=.5 || Math.abs(x-u) > gap*.7f
                    || plane == raw && (Math.abs(cx-u) > gap*.2f || Math.abs(cy-v) > gap*.2f)) return null;
            cx = u;
            cy = v;
            extent = r.pageHeight()*size;
        }
        return new ScoreRestEvent(n.measureIndex(), (cx/w-bar.left())/(bar.right()-bar.left()),
                cy/h, extent/h, n.staffIndex(), n.staffCount(), .5);
    }

    static RestLead closeStaffVoices(List<ScoreNoteEvent> voicedNotes, List<Component> clockFinalHeads,
            List<ScoreRestEvent> rests, List<MeasureRegion> measures, List<SixteenthRestDetector.Staff> restStaffs,
            byte[] labels, byte[] gray, byte[] annotationGray, int width, int height) {
        var endings = terminalBassReturns(voicedNotes, rests, measures, restStaffs, gray, annotationGray, width, height);
        voicedNotes = EnsembleRestRecovery.closeDottedBassOctaves(endings.notes(), endings.rests());
        rests = endings.rests();
        voicedNotes = EnsembleRestRecovery.closeOctaveBeams(voicedNotes, measures, gray, annotationGray, width, height);
        voicedNotes = EnsembleRestRecovery.closeIsolatedBassSubdivision(voicedNotes, rests);
        voicedNotes = DownFlagBranchOwnership.restoreTerminalDyads(
                voicedNotes, rests, measures, gray, annotationGray, width, height);
        var quarterColumns = BassVoiceRecovery.recoverQuarterColumns(voicedNotes, rests, measures, restStaffs,
                labels, gray, annotationGray, width, height);
        voicedNotes = quarterColumns.notes();
        rests = quarterColumns.rests();
        voicedNotes = RepeatedStaffBeams.restore(voicedNotes, rests);
        voicedNotes = UnisonPhraseInk.opposedBeamValues(voicedNotes, clockFinalHeads, rests, measures,
                restStaffs, gray, annotationGray, width, height);
        return pulseValues(voicedNotes, rests, measures, restStaffs, labels, gray, annotationGray, width, height);
    }

    /** A complete regularly spaced moving voice can locate the other hand's attacks.
     * Use only a fully matched lane, requiring independent ink for rests and dots. */
    static RestLead pulseValues(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests,
            List<MeasureRegion> bars, List<SixteenthRestDetector.Staff> staffs,
            byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        if (labels == null || !RasterEvidence.sameRaster(gray, raw) || labels.length != gray.length || notes.size() < 10)
            return new RestLead(notes, rests);
        var lanes = new HashMap<Integer, List<Integer>>();
        for (int i=0; i<notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount()==2)
                lanes.computeIfAbsent(n.measureIndex()*2+n.staffIndex(), ignored -> new ArrayList<>()).add(i);
        }
        List<ScoreNoteEvent> changed = null;
        List<ScoreRestEvent> recovered = null;
        for (int key=0; key<2*bars.size(); key++) {
            var run = lanes.get(key);
            var voice = lanes.get(key^1);
            if (run==null || voice==null || run.size()<8 || run.size()>16
                    || voice.size()<2 || voice.size()>16) continue;
            int m=key/2, index=1-key%2;
            var bar = bars.get(m);
            if (bar.cadenceQuarterBeats()!=0) continue;
            var staff = pulseStaff(staffs,bar,index,h);
            if (staff==null) continue;
            float gap=staff.gap(), left=bar.left()*w, span=(bar.right()-bar.left())*w;
            if (gap<10 || gap>28 || span<14*gap) continue;
            if (voice.size()==2 && wholePulseDyad(voice,run,notes,rests,gray,raw,
                    left,span,gap,w,h)) {
                if (changed==null) changed=new ArrayList<>(notes);
                for (int id:voice) changed.set(id,notes.get(id).withBeamAndStem(0,0,4));
                continue;
            }
            float[] pulse = movingPulse(run, notes, left, span, gap);
            if (pulse==null) continue;
            ScoreRestEvent rest = null;
            boolean valid = true;
            for (var r : rests) {
                if (r.measureIndex()!=m) continue;
                if (r.staffIndex()!=index || rest!=null || r.positionInMeasure()<.68f || r.durationBeats()!=1)
                    valid=false;
                rest=r;
            }
            if (!valid) continue;
            voice.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            int[] tick = new int[voice.size()+1];
            for (int k=0; k<voice.size(); k++) {
                var n=notes.get(voice.get(k));
                if (n.kind()!=ScoreNoteEvent.Kind.PITCHED || n.tupletDivisor()!=1 || n.tiedFromPrevious()
                        || n.boundaryTies()!=0 || n.leadingRestBeats()!=0 || n.crossStaffBeam()
                        || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL || ScoreNoteTiming.grace(n)
                        || n.stemDirection()==0 || k<voice.size()-1 && n.followingRestBeats()!=0) valid=false;
                float x=left+n.positionInMeasure()*span;
                int match=-1;
                for (int t=0; t<16; t++) if (Math.abs(pulse[t]-x)<.53f*gap) {
                    if (match!=-1) valid=false;
                    match=t;
                }
                if (match<0 || k==0 && match!=0 || k>0 && match<=tick[k-1]) valid=false;
                tick[k]=match;
            }
            if (!valid) continue;
            int last=tick[voice.size()-1];
            if (last==8 && rest==null) {
                float cx=pulse[12];
                var body=BassVoiceRecovery.terminalQuarterRestBody(labels,gray,w,h,staff,
                        Math.round(cx-1.6f*gap),Math.round(cx+1.6f*gap));
                if (body!=null && Math.abs(body.centerX()-cx)<.65f*gap
                        && BassVoiceRecovery.compactQuarterBody(labels,gray,raw,w,body,gap))
                    rest = new ScoreRestEvent(m,(body.centerX()-left)/span,body.centerY()/h,
                            (body.maxY()-body.minY()+1f)/h,index,2,1);
            } else if (last==4 && rest==null) {
                rest=sittingPulseRest(labels,gray,raw,w,h,staff,m,pulse[8],left,span);
            }
            tick[voice.size()]=16-(rest==null ? 0 : (int)rest.durationBeats()*4);
            if (last<12 && rest==null) continue;
            // Avoid inferring a missing duration from spacing by itself. Require a
            // printed rest, a conflicting dot, or a second complete held voice.
            boolean confirmed=rest!=null || run.size()==10;
            var edits=new HashMap<Integer,ScoreNoteEvent>();
            for (int k=0; k<voice.size(); k++) {
                int i=voice.get(k), length=tick[k+1]-tick[k];
                var n=notes.get(i);
                int beams=switch(length) { case 1 -> 2; case 2,3 -> 1; case 4,6,8 -> 0; default -> -1; };
                int dots=length==3 || length==6 ? 1 : 0;
                int x=Math.round(left+n.positionInMeasure()*span), y=Math.round(n.pageY()*h);
                if (beams<0 || n.augmentationDots()>1 || n.unbeamedDurationBeats()>2
                        || length==8 && (k!=0 || voice.size()!=3 || n.staffStep()<9)
                        || (n.augmentationDots()!=dots && (pulseDot(raw,w,h,x,y,gap)!= (dots==1)
                                || pulseDot(gray,w,h,x,y,gap)!= (dots==1)))) {
                    valid=false;
                    break;
                }
                if (dots!=n.augmentationDots()) {
                    if (dots==0 && (voice.size()!=16 || length!=1 || n.beamCount()!=2)) {
                        valid=false;
                        break;
                    }
                    confirmed=true;
                }
                float release=k==voice.size()-1 && rest!=null ? (float)rest.durationBeats() : 0;
                float duration=beams>0 ? 0 : length==8 ? 2 : 1;
                if (beams!=n.beamCount() || dots!=n.augmentationDots() || n.unbeamedDurationBeats()!=duration
                        || release!=n.followingRestBeats())
                    edits.put(i,n.withBeamDotsAndStem(beams,dots,n.stemDirection(),duration).withFollowingRest(release));
            }
            if (!valid || !confirmed || edits.size()>3) continue;
            if (!edits.isEmpty()) {
                if (changed==null) changed=new ArrayList<>(notes);
                edits.forEach(changed::set);
            }
            if (rest!=null && !rests.contains(rest)) {
                if (recovered==null) recovered=new ArrayList<>(rests);
                recovered.add(rest);
            }
        }
        if (recovered!=null) recovered.sort(Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return new RestLead(changed==null ? notes : changed,recovered==null ? rests : recovered);
    }

    static SixteenthRestDetector.Staff pulseStaff(List<SixteenthRestDetector.Staff> staffs,
            MeasureRegion bar, int index, int h) {
        SixteenthRestDetector.Staff result=null;
        for (var s:staffs) if (s.count()==2 && s.index()==index
                && s.bottom()>=bar.top()*h && s.top()<=bar.bottom()*h) {
            if (result!=null) return null;
            result=s;
        }
        return result;
    }

    private static float[] movingPulse(List<Integer> run, List<ScoreNoteEvent> notes,
            float left, float span, float gap) {
        int size=run.size()==16 ? 16 : 8;
        float[] pulse=new float[16];
        int count=0, extra=0, lastStep=Integer.MIN_VALUE;
        run.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
        for (int i:run) {
            var n=notes.get(i);
            if (n.kind()!=ScoreNoteEvent.Kind.PITCHED || n.tupletDivisor()!=1 || n.tiedFromPrevious()
                    || n.boundaryTies()!=0 || n.leadingRestBeats()!=0 || n.followingRestBeats()!=0
                    || n.augmentationDots()!=0 || n.crossStaffBeam() || ScoreNoteTiming.grace(n)) return null;
            float x=left+n.positionInMeasure()*span;
            if (count>0 && size==8 && n.stemDirection()==-1 && n.unbeamedDurationBeats()==2
                    && Math.abs(x-pulse[2*(count-1)])<.2f*gap) {
                if (n.staffStep()!=lastStep) return null;
                lastStep=Integer.MIN_VALUE;
                continue;
            }
            if (count>=size || n.beamCount()<1 || n.beamCount()>2) return null;
            if (n.beamCount()!=(size==8 ? 1 : 2)) extra++;
            lastStep=n.staffStep();
            pulse[16*count++/size]=x;
        }
        if (count!=size || extra>size/4 || pulse[0]-left>.16f*span) return null;
        int stride=16/size;
        float mean=(pulse[16-stride]-pulse[0])/(size-1);
        if (mean<gap*1.35f || pulse[16-stride]-left<.81f*span) return null;
        for (int t=stride; t<16; t+=stride) {
            float delta=pulse[t]-pulse[t-stride];
            if (delta<mean*.62f || delta>mean*1.53f) return null;
            if (stride==2) pulse[t-1]=pulse[t]-delta*.5f;
        }
        if (stride==2) pulse[15]=pulse[14]+mean*.5f;
        return pulse;
    }

    static boolean pulseDot(byte[] ink,int w,int h,int x,int y,float gap) {
        int left=Math.round(x+gap*.69f), right=Math.round(x+gap*1.96f);
        int top=Math.round(y-gap), bottom=Math.round(y+gap*.86f);
        if (left<0 || right>=w || top<0 || bottom>=h) return false;
        int rw=right-left+1, rh=bottom-top+1;
        byte[] core=new byte[rw*rh];
        for (int v=0;v<rh;v++) for (int u=0;u<rw;u++)
            core[v*rw+u]=(byte)(((ink[(top+v)*w+left+u]&255)<110) ? 0 : 255);
        for (var c:PrintedTempoInk.scanCompleteComponents(core,rw,rh,0,rw-1,0,rh-1))
            if (c.width()>.19f*gap && c.height()>.19f*gap && c.width()<.5f*gap && c.height()<.5f*gap
                    && c.area>.52f*c.width()*c.height()) return true;
        return false;
    }

    static ScoreRestEvent sittingPulseRest(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            SixteenthRestDetector.Staff staff,int m,float x,float left,float span) {
        var frame=PrintedRestFrameEvidence.restFrame(staff,x);
        float gap=frame[1];
        int cx=Math.round(x), cy=Math.round(frame[0]-2*gap), reach=Math.round(1.7f*gap);
        if (cx<reach || cx+reach>=w || cy<gap || cy+gap>=h) return null;
        int symbols=0,rows=0;
        boolean rule=false;
        float center=0;
        for (int v=cy-Math.round(gap*.71f);v<=cy;v++) {
            int start=-1,end=-1,dark=0;
            for (int u=cx-reach;u<=cx+reach;u++) {
                int p=v*w+u;
                if ((gray[p]&255)>=155 || (raw[p]&255)>=155) continue;
                if (labels[p]==OmrMeasurePostProcessor.SYMBOL) symbols++;
                dark++;
                if (start<0) start=u;
                end=u;
            }
            if (rows>0 && dark>2.75f*gap) rule=true;
            if (end-start<gap || dark < .85f*(end-start+1) || end-start>1.85f*gap || Math.abs((start+end)*.5f-cx)>.65f*gap) continue;
            rows++;
            center+=(start+end)*.5f;
        }
        if (!rule || rows<.18f*gap || symbols<.42f*gap*gap) return null;
        return new ScoreRestEvent(m,(center/rows-left)/span,(cy-.23f*gap)/h,.5f*gap/h,staff.index(),2,2);
    }

    /** A staff rule can fill one pocket of a stemless chord and turn it into a
     * short note. Both broad rims must still enclose light in each scan. */
    private static boolean wholePulseDyad(List<Integer> voice,List<Integer> run,List<ScoreNoteEvent> notes,
            List<ScoreRestEvent> rests,byte[] gray,byte[] raw,float left,float span,float gap,int w,int h) {
        var a=notes.get(voice.get(0));
        var b=notes.get(voice.get(1));
        if (Math.abs(a.staffStep()-b.staffStep())!=2
                || Math.abs(a.positionInMeasure()-b.positionInMeasure())*span>.38f*gap
                || a.positionInMeasure()>.15f || Math.abs(a.pageY()-b.pageY())*h>1.23f*gap
                || Math.abs(a.pageY()-b.pageY())*h<.77f*gap
                || rests.stream().anyMatch(r -> r.measureIndex()==a.measureIndex())) return false;
        int ticks=0;
        float previous=-1;
        run.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
        for (int id:run) {
            var n=notes.get(id);
            if (n.kind()!=ScoreNoteEvent.Kind.PITCHED || n.tupletDivisor()!=1
                    || n.leadingRestBeats()!=0 || n.followingRestBeats()!=0 || n.augmentationDots()!=0
                    || n.beamCount()<1 || n.beamCount()>2 || ScoreNoteTiming.grace(n)) return false;
            if (previous>=0 && (n.positionInMeasure()-previous)*span<gap) return false;
            previous=n.positionInMeasure();
            ticks+=n.beamCount()==1 ? 2 : 1;
        }
        if (ticks!=16 || previous<.8f || notes.get(run.get(0)).positionInMeasure()>.15f) return false;
        for (var n:List.of(a,b)) {
            if (n.stemDirection()!=0 || n.kind()!=ScoreNoteEvent.Kind.PITCHED || n.tupletDivisor()!=1
                    || n.augmentationDots()!=0 || n.followingRestBeats()!=0
                    || n.leadingRestBeats()!=0 || n.crossStaffBeam() || ScoreNoteTiming.grace(n)) return false;
            // The semantic split of touching ovals can push their centers apart.
            int x=Math.round(left+span*(a.positionInMeasure()+b.positionInMeasure())*.5f);
            int y=Math.round(n.pageY()*h);
            if (!wideOpenRim(gray,w,h,x,y,gap) || !wideOpenRim(raw,w,h,x,y,gap)) return false;
        }
        return true;
    }

    static boolean wideOpenRim(byte[] ink,int w,int h,int x,int y,float gap) {
        int outer=Math.round(.89f*gap), inner=Math.round(.34f*gap);
        if (x<outer || x+outer>=w || y<outer || y+outer>=h) return false;
        int seen=0;
        for (int v=y-inner;v<=y+inner;v++) {
            int l=0,r=0,light=0;
            for (int dx=inner;dx<=outer;dx++) {
                if ((ink[v*w+x-dx]&255)<145) l++;
                if ((ink[v*w+x+dx]&255)<145) r++;
            }
            for (int dx=-inner;dx<=inner;dx++) if ((ink[v*w+x+dx]&255)>=155) light++;
            if (Math.min(l,r)>.22f*gap && light>.18f*gap) seen++;
        }
        return seen>=2;
    }
}
