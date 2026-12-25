// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Short detached down-flags cut as straight rising strokes, sometimes stacked. */
final class ReturningDownFlags {
    private ReturningDownFlags() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = score.notes();
        if (!score.meterChanges().isEmpty() || !score.clockContextSource().meters().isEmpty()
                || score.openingPickup() || !score.multiRestGroups().isEmpty()
                || gray == null || gray.length != (long) w*h || staffs.size() != 1
                || score.measures().size() > 24 || score.measures().stream().anyMatch(m ->
                        m.cadenceQuarterBeats() != 0 || !(m.left() >= 0 && m.right() <= 1))
                || notes.size() < 3 || notes.size() > 512 || w < 2L*h
                || notes.stream().anyMatch(n -> n.staffCount() != 1 || n.tupletDivisor() != 1)) return score;
        float gap = staffs.get(0).gap();
        if (!(gap >= 10 && gap <= 40)) return score;
        var protectedNotes = new BitSet();
        for (var group : score.beamSource().resolve().groups())
            for (var col : group.columns()) for (int id : col.owners()) protectedNotes.set(id);
        var edited = new ArrayList<>(notes);
        var bars = new BitSet();
        int confirmed = 0;
        int[] flags = new int[notes.size()];
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (protectedNotes.get(i) || n.stemDirection() != -1 || score.clockContextSource().ownsNote(i)
                    || n.augmentationDots() != 0 || n.unbeamedDurationBeats() > 1
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.crossStaffBeam()) continue;
            var bar = score.measures().get(n.measureIndex());
            int x = Math.round(w * (bar.left() + (bar.right()-bar.left())*n.positionInMeasure()));
            int y = Math.round(h * n.pageY());
            int count = count(gray, w, h, x, y, gap);
            if (count == 0) continue;
            bars.set(n.measureIndex());
            confirmed++;
            flags[i]=count;
            if (count != n.beamCount()) edited.set(i, n.withBeamAndStem(count, -1, 0));
        }
        if (confirmed < 3 || bars.cardinality() < 2) return score;
        return repair(score, new Ink(gray,w,h,gap), Math.round(staffs.get(0).top()+2*gap), edited, flags, protectedNotes);
    }

    static int count(byte[] g, int w, int h, int x, int y, float gap) {
        if (x < gap || x+2*gap >= w || y < 0 || y+4*gap >= h) return 0;
        int shaft = 0, best = 0, depth = Math.round(2*gap);
        for (int u = x-Math.round(.7f*gap); u <= x-.23f*gap; u++) {
            int hits = 0;
            for (int v = y; v < y+depth; v++) if ((g[v*w+u]&255) < 120) hits++;
            if (hits > best) { best = hits; shaft = u; }
        }
        if (best < .80*depth) return 0;
        int left = Math.round(.15f*gap), right = Math.round(.92f*gap);
        int r = Math.round(.15f*gap), area = (right-left+1)*(2*r+1);
        int first = 0, last = 0, bands = 0, peak = 0;
        for (int v = y + Math.round(.9f*gap); v <= y + 3.35*gap; v++) {
            int mass = 0;
            for (int j = left; j <= right; j++) {
                int yy = v - Math.round(.75f*j);
                for (int k = yy-r; k <= yy+r; k++)
                    if ((g[k*w+shaft+j]&255) < 120) mass++;
            }
            if (mass > .76*area) {
                if (v-last > .25*gap) {
                    if (bands > 0 && (v-first < .75*gap || v-first > 1.24*gap || peak < .86*area)) return 0;
                    peak = 0;
                    first = v;
                    bands++;
                }
                last = v;
                peak = Math.max(peak, mass);
            }
        }
        if (bands < 1 || bands > 2 || first < y+1.72*gap || peak < .86*area) return 0;
        int blank = 0;
        for (int u = shaft+right+1; u <= shaft+1.4*gap; u++) {
            int hits = 0;
            for (int v = first-Math.round(.7f*gap); v <= first; v++) if ((g[v*w+u]&255)<120) hits++;
            if (hits <= .26*gap) blank++;
        }
        return blank >= .18*gap ? bands : 0;
    }
    record Ink(byte[] g, int w, int h, float gap) {
        double density(int x, int y, float l, float t, float r, float b) {
            int left=x+Math.round(l*gap), right=x+Math.round(r*gap);
            int top=y+Math.round(t*gap), bottom=y+Math.round(b*gap);
            int hits=0;
            for (int j=top; j<bottom; j++)
                for (int i=left; i<right; i++) if ((g[j*w+i]&255)<120) hits++;
            return (double) hits/((bottom-top)*(right-left));
        }

        // Parallel strokes spanning both shafts are a pair of beams, not
        // separate flags. The white channel halfway between them must be open.
        boolean pair(int x, int y, int x2, int y2) {
            if (x<gap || x2>=w || Math.min(y,y2)<gap || Math.max(y,y2)+5*gap>=h
                    || x2-x<gap || x2-x>1.65*gap) return false;
            int dist=x2-x, tilt=Math.round((y2-y)*.5f);
            if (Math.abs(tilt)>dist*.7f) return false;
            int stride=Math.round(gap), r=Math.round(gap*.12f);
            for (int base=Math.round(1.1f*gap); base<2.45*gap; base++) {
                int a=0,b=0,c=0,total=0;
                for (int j=3; j<dist-2; j++) {
                    int mid=y+base+Math.round((float)tilt*j/dist);
                    for (int k=mid-r; k<=mid+r; k++) {
                        int u=x-Math.round(.5f*gap)+j;
                        if ((g[k*w+u]&255)<120) a++;
                        if ((g[(k+stride)*w+u]&255)<120) b++;
                        if ((g[(k+stride/2)*w+u]&255)<120) c++;
                        total++;
                    }
                }
                if (a>.88*total && b>.88*total && c<.15*total) return true;
            }
            return false;
        }

        // An old quarter rest has a horizontal upper curl, one short
        // descending left leg and white paper below the right tip.
        int find(MeasureRegion bar, int center) {
            if (center < 2*gap || center+2*gap >= h) return -1;
            int first=-1,last=-1;
            int left=Math.round(bar.left()*w+1.2f*gap);
            int right=Math.round(bar.right()*w-1.2f*gap);
            for (int x=left; x<right; x++) {
                for (int y=center-Math.round(.30f*gap); y<=center+.30f*gap; y++) {
                    if ((g[(y-Math.round(.4f*gap))*w+x]&255)>=120
                            || density(x,y,-.4f,-.55f,.55f,-.30f)<.67
                            || density(x,y,-.65f,.2f,-.3f,.5f)<.38
                            || density(x,y,-.15f,.2f,.6f,.5f)>.05
                            || density(x,y,-.6f,-.25f,-.35f,.05f)<.44
                            || density(x,y,0,-.4f,.5f,-.2f)<.65
                            || density(x,y,-.7f,.6f,.65f,.8f)>.09
                            || density(x,y,-1,-.5f,-.7f,.5f)>.24
                            || density(x,y,.7f,-.5f,1,.5f)>.24) continue;
                    if (first<0) first=x;
                    last=x;
                    break;
                }
            }
            return first<0 || last-first>.5*gap ? -1 : (first+last)/2;
        }
    }

    // Two opposite rest placements must agree, and every additional
    // uninterrupted bar must independently close on the same pulse.
    private static ScorePageInterpretation repair(ScorePageInterpretation score, Ink ink, int center,
            ArrayList<ScoreNoteEvent> edited, int[] flags, BitSet protectedNotes) {
        var rests = new ArrayList<>(score.rests());
        var drop = new BitSet();
        int before=0, after=0;
        for (int m=0; m<score.measures().size(); m++) {
            var bar=score.measures().get(m);
            float width=(bar.right()-bar.left())*ink.w;
            int x=ink.find(bar,center);
            boolean occupied=false;
            for (var r:rests) if (r.measureIndex()==m) occupied=true;
            if (occupied) {
                for (int id=0; id<edited.size(); id++) if (edited.get(id).measureIndex()==m) {
                    var n=edited.get(id);
                    if (n.stemDirection()!=0 || n.beamCount()!=0) return score;
                    edited.set(id,score.notes().get(id));
                }
                continue;
            }
            int first=-1,last=-1;
            var attacks = new ArrayList<Integer>();
            for (int i=0; i<edited.size(); i++) {
                var n=edited.get(i);
                if (n.measureIndex()!=m) continue;
                float delta=bar.left()*ink.w+width*n.positionInMeasure()-x;
                boolean plain = !protectedNotes.get(i) && !score.clockContextSource().ownsNote(i)
                        && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        && n.articulations() == 0 && !n.tiedFromPrevious() && n.boundaryTies() == 0
                        && n.augmentationDots() == 0 && n.unbeamedDurationBeats() <= 1
                        && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0;
                if (plain && x>=0 && Math.abs(delta)<.6*ink.gap && n.stemDirection()==0
                        && Math.abs(center-n.pageY()*ink.h) < ink.gap) {
                    drop.set(i);
                    continue;
                }
                int cx = Math.round(delta+x), cy = Math.round(n.pageY()*ink.h);
                if (plain && !n.crossStaffBeam() && n.visualSize()==ScoreNoteEvent.VisualSize.FULL
                        && n.stemDirection()>=0 && cx>ink.gap && cx+ink.gap<ink.w
                        && cy>ink.gap && cy+ink.gap<ink.h
                        && ink.density(cx,cy,-.37f,-.18f,.42f,.2f)<.86) {
                    for (int j=Math.max(0,i-1); j<=Math.min(i+1,edited.size()-1); j++) {
                        var prior=edited.get(j);
                        if (flags[j]==0 || prior.measureIndex()!=m) continue;
                        float dy=(n.pageY()-prior.pageY())*ink.h/ink.gap;
                        if (Math.abs(prior.positionInMeasure()-n.positionInMeasure())*width<.32*ink.gap
                                && dy>(flags[j]==1 ? 1.65 : .6) && dy<2.95) drop.set(i);
                    }
                    if (drop.get(i)) continue;
                }
                if (x>=0 && last>=0 && n.stemDirection()==-1 && !protectedNotes.get(i)
                        && !protectedNotes.get(last) && n.beamCount()>0 && n.beamCount()<=3
                        && !score.clockContextSource().ownsNote(i) && !score.clockContextSource().ownsNote(last)) {
                    var prior=edited.get(last);
                    if (prior.stemDirection()==-1 && prior.beamCount()>0 && prior.beamCount()<=3
                            && n.beamCount()+prior.beamCount()==4 && n.beamCount()!=2
                            && ink.pair(Math.round(bar.left()*ink.w+width*prior.positionInMeasure()),
                                    Math.round(prior.pageY()*ink.h), Math.round(delta+x), Math.round(n.pageY()*ink.h))) {
                        edited.set(last,prior.withBeamCount(2));
                        n=n.withBeamCount(2);
                        edited.set(i,n);
                    }
                }
                last=i;
                if (first<0) first=i;
                if ((n.articulations() & NoteOrnament.GRACE)==0) attacks.add(i);
            }
            if (first<0) continue;
            if (attacks.isEmpty()) return score;
            int slots=0;
            float prev=-1;
            for (int id:attacks) {
                var n=edited.get(id);
                if (n.augmentationDots()!=0 || n.stemDirection()!=-1 || n.beamCount()<1 || n.beamCount()>2
                        || n.leadingRestBeats()!=0 || n.followingRestBeats()!=0
                        || (n.positionInMeasure()-prev)*width < .65*ink.gap) return score;
                slots += n.beamCount()==2 ? 1 : 2;
                prev=n.positionInMeasure();
            }
            if (x<0) {
                if (slots!=8) return score;
                continue;
            }
            if (slots!=4) return score;
            float pos=(x-bar.left()*ink.w)/width;
            boolean lead=pos<edited.get(first).positionInMeasure();
            if (!lead && pos<edited.get(last).positionInMeasure()) return score;
            if (lead) before++; else after++;
            if (lead) edited.set(first,edited.get(first).withLeadingRest(1));
            else edited.set(last,edited.get(last).withFollowingRest(1));
            rests.add(new ScoreRestEvent(m,pos,(float)center/ink.h,1.4f*ink.gap/ink.h,0,1,1));
        }
        if (before==0 || after==0) return score;
        var keep = new ArrayList<Integer>();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i=0; i<edited.size(); i++) if (!drop.get(i)) {
            keep.add(i);
            notes.add(edited.get(i));
        }
        return score.withNotes(notes,keep).withRests(rests).withClockContextSource(
                score.clockContextSource().afterNoteInsertions(keep).withRestCount(rests.size()))
                .withMeterChanges(List.of(new ScoreMeterChange(0,2,4)));
    }
}
