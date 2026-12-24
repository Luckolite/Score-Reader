// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import static io.github.luckolite.interpreter.ScoreNoteEvent.ACCIDENTAL_FROM_KEY;

/** A sustained second repeated by an independent up-stem quarter voice. */
final class OverlappingWholeSeconds {
    private OverlappingWholeSeconds() {}
    private record Pair(int lower, int upper, int alias, float position) {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] gray, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs.size()!=2 || gray==null || gray.length!=(long)w*h || page.notes().size()>1024) return page;
        float gap=staffs.get(0).gap();
        if (!(gap>=12 && gap<=32) || staffs.get(0).count()!=2 || staffs.get(0).index()!=0) return page;
        page = sharedWall(page, gray, w, h, staffs);
        var notes=page.notes();
        var pairs=new ArrayList<Pair>();
        for (int i=0; i<notes.size(); i++) {
            var lower=notes.get(i);
            if (!plain(lower) || lower.stemDirection()!=1 || lower.unbeamedDurationBeats()!=1
                    || lower.writtenAccidental()!=ACCIDENTAL_FROM_KEY || lower.positionInMeasure()>.45f) continue;
            var bar=page.measures().get(lower.measureIndex());
            float span=(bar.right()-bar.left())*w;
            float lead=lower.positionInMeasure()*span;
            if (lead<2.8f*gap || lead>8*gap) continue;
            int x=Math.round(bar.left()*w+lead), y=Math.round(lower.pageY()*h);
            int upper=-1,alias=-1;
            boolean reject=false;
            for (int j=0; j<notes.size(); j++) {
                var peer=notes.get(j);
                if (i==j || peer.measureIndex()!=lower.measureIndex() || peer.staffIndex()!=0) continue;
                float dx=lead-peer.positionInMeasure()*span;
                if (dx<-.35f*gap) continue;
                float dy=y-peer.pageY()*h;
                if (!plain(peer) || peer.clefBottomDiatonic()!=lower.clefBottomDiatonic()
                        || peer.staffStep()!=lower.staffStep()+1) reject=true;
                else if (Math.abs(dx)<.22f*gap && dy>.35f*gap && dy<.65f*gap && upper<0
                        && peer.unbeamedDurationBeats()==1 && peer.stemDirection()==0) upper=j;
                else if (dy>0 && dy<.5f*gap && alias<0 && peer.unbeamedDurationBeats()==2
                        && peer.stemDirection()==0 && !page.clockContextSource().ownsNote(j)) alias=j;
                else reject=true;
                if (reject) break;
            }
            if (reject || upper<0 || lower.clefBottomDiatonic()==ScoreNoteEvent.CLEF_UNKNOWN) continue;
            if (page.meterChanges().stream().anyMatch(m -> m.quarterBeats()<4)) continue;
            int center=doubleOval(gray,w,h,x,y,gap);
            if (center<0 || center<bar.left()*w+.85f*gap) continue;
            if (alias>=0) {
                var old=notes.get(alias);
                if (Math.abs(old.positionInMeasure()*span+bar.left()*w-center)>.5f*gap
                        || old.writtenAccidental()!=notes.get(upper).writtenAccidental()
                        || page.clockContextSource().ownsNote(upper)
                        || !compatible(page, lower, old.writtenAccidental())) continue;
            } else if (notes.get(upper).writtenAccidental()!=ACCIDENTAL_FROM_KEY) continue;
            pairs.add(new Pair(i, upper, alias, (center-bar.left()*w)/span));
        }
        if (pairs.size()<2) return page;
        var additions=new Pair[notes.size()];
        var kept=new ArrayList<>(notes);
        for (var pair:pairs) {
            var lower=notes.get(pair.lower);
            // At least one occurrence must be free of inherited accidental evidence.
            if (pairs.stream().noneMatch(other -> (other.alias<0 || pair.alias<0)
                    && notes.get(other.lower).staffStep()==lower.staffStep()
                    && notes.get(other.lower).clefBottomDiatonic()==lower.clefBottomDiatonic()
                    && notes.get(other.lower).measureIndex()!=lower.measureIndex())) continue;
            if (pair.alias>=0) {
                kept.set(pair.alias,null);
                kept.set(pair.upper,notes.get(pair.upper).withWrittenAccidental(ACCIDENTAL_FROM_KEY));
            }
            additions[Math.min(pair.lower,pair.upper)]=pair;
        }
        var result=new ArrayList<ScoreNoteEvent>();
        var owners=new ArrayList<Integer>();
        for (int i=0; i<kept.size(); i++) {
            var pair=additions[i];
            if (pair!=null) {
                for (int j=0; j<2; j++) {
                    var source=notes.get(j==0 ? pair.lower : pair.upper);
                    int accidental=j==0 && pair.alias>=0 ? notes.get(pair.alias).writtenAccidental() : ACCIDENTAL_FROM_KEY;
                    result.add(new ScoreNoteEvent(source.measureIndex(),pair.position,source.staffStep(),0,2,
                            source.pageY(),false,0,0,accidental,4).withClef(source.clefBottomDiatonic()));
                    owners.add(-1);
                }
            }
            if (kept.get(i)!=null) {
                result.add(kept.get(i));
                owners.add(i);
            }
        }
        if (result.size()==notes.size()) return page;
        return page.withNotes(result, owners).withClockContextSource(page.clockContextSource().afterNoteInsertions(owners));
    }

    // Only move a sign down when it restates the lower pitch in this key.
    private static boolean compatible(ScorePageInterpretation page, ScoreNoteEvent lower, int accidental) {
        if (accidental==ACCIDENTAL_FROM_KEY) return true;
        int fifths=0;
        for (var key:page.keyChanges()) if (key.measureIndex()<=lower.measureIndex()) fifths=key.fifths();
        int step=lower.clefBottomDiatonic()+lower.staffStep();
        return fifths!=0 && ScoreTiePitchGuard.writtenMidi(step, accidental, fifths)
                ==ScoreTiePitchGuard.writtenMidi(step, ACCIDENTAL_FROM_KEY, fifths);
    }

    // A displaced whole-note second shares a dark wall. A dot inferred
    // inside that wall cannot lengthen only the lower note of the chord.
    private static ScorePageInterpretation sharedWall(ScorePageInterpretation page, byte[] gray,
            int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = page.notes();
        ArrayList<ScoreNoteEvent> edits = null;
        for (int i = 0; i < notes.size(); i++) {
            var low = notes.get(i);
            if (low.augmentationDots() != 1 || low.unbeamedDurationBeats() != 4 || low.stemDirection() != 0
                    || low.staffCount() != 2 || low.staffIndex() < 0 || low.staffIndex() >= 2
                    || low.tiedFromPrevious() || low.boundaryTies() != 0 || low.tupletDivisor() != 1
                    || low.positionInMeasure() > .25f || page.clockContextSource().ownsNote(i)) continue;
            var bar = page.measures().get(low.measureIndex());
            float gap = staffs.get(low.staffIndex()).gap(), span = (bar.right()-bar.left())*w;
            if (!(gap >= 12 && gap <= 32)) continue;
            int x = Math.round(bar.left()*w + low.positionInMeasure()*span), y = Math.round(low.pageY()*h);
            for (var high : notes) {
                if (high.measureIndex() != low.measureIndex() || high.staffIndex() != low.staffIndex()
                        || high.staffStep() != low.staffStep()+1 || high.unbeamedDurationBeats() != 4
                        || high.augmentationDots() != 0 || high.stemDirection() != 0 || high.tiedFromPrevious()
                        || high.boundaryTies() != 0 || high.tupletDivisor() != 1) continue;
                float dx = (high.positionInMeasure()-low.positionInMeasure())*span;
                float dy = y-high.pageY()*h;
                if (dx < .65f*gap || dx > 1.4f*gap || dy < .3f*gap || dy > .85f*gap) continue;
                int wall = doubleOval(gray, w, h, Math.round(x + dx/2 + 2.55f*gap), y, gap);
                if (wall <= x || wall >= x+dx) continue;
                // A real dot beyond the second head must survive, including in compound time.
                int left = Math.round(x+dx+1.1f*gap), right = Math.round(x+dx+2*gap);
                int radius = Math.round(.25f*gap);
                if (right >= w || y < radius || y+radius >= h) continue;
                int marks = 0;
                for (int v = y-radius; v <= y+radius; v++) for (int u = left; u <= right; u++)
                    if ((gray[v*w+u]&255) < 170) marks++;
                if (marks > 1) continue;
                if (edits == null) edits = new ArrayList<>(notes);
                edits.set(i, low.withBeamDotsAndStem(0, 0, 0, 4));
                break;
            }
        }
        return edits == null ? page : page.withNotes(edits,
                java.util.stream.IntStream.range(0, notes.size()).boxed().toList()).withClockContextSource(page.clockContextSource());
    }



    private static boolean plain(ScoreNoteEvent n) {
        return n.staffCount()==2 && n.staffIndex()==0 && n.beamCount()==0 && n.augmentationDots()==0
                && n.kind()==ScoreNoteEvent.Kind.PITCHED && n.visualSize()==ScoreNoteEvent.VisualSize.FULL
                && n.tupletDivisor()==1 && !n.tiedFromPrevious() && !n.crossStaffBeam()
                && n.octaveShift()==0 && n.boundaryTies()==0;
    }

    // Three dark walls with two white interiors in the overlap. The open sides
    // reverse above and below the overlap, distinguishing a staggered pair.
    private static int doubleOval(byte[] g,int w,int h,int x,int y,float gap) {
        if (x<5*gap || x>=w || y<2*gap || y+gap>=h) return -1;
        for(int c=Math.round(x-3.1f*gap); c<=x-2*gap; c++) {
            int hits=0;
            for(int j=-1; j<=1; j++) {
                int row=(y+Math.round((-.28f+j*.09f)*gap))*w+c;
                if ((g[row]&255)<145 && (g[row-Math.round(gap)]&255)<145 && (g[row+Math.round(gap)]&255)<145
                        && (g[row-Math.round(.5f*gap)]&255)>175 && (g[row+Math.round(.5f*gap)]&255)>175) hits++;
            }
            if (hits<3) continue;
            int left=(y+Math.round(.22f*gap))*w+c,right=(y-Math.round(.72f*gap))*w+c;
            if ((g[left-Math.round(.8f*gap)]&255)<155 && (g[right+Math.round(.8f*gap)]&255)<155
                    && (g[left-Math.round(.4f*gap)]&255)>170 && (g[right+Math.round(.4f*gap)]&255)>170
                    && (g[left+Math.round(.55f*gap)]&255)>170 && (g[right-Math.round(.55f*gap)]&255)>170) return c;
        }
        return -1;
    }
}
