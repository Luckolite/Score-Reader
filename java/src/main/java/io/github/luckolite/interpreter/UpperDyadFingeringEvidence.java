// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.PrintedFingeringDigits.Head;
import io.github.luckolite.interpreter.PrintedFingeringDigits.Mark;
import io.github.luckolite.interpreter.PrintedFingeringDigits.Placement;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashSet;
import java.util.List;

/** Keeps a detached upper digit when both rasters establish its beamed chord and glyph. */
final class UpperDyadFingeringEvidence {
    private UpperDyadFingeringEvidence() {}

    private record Glyph(RawNumeralComponents.Component bounds, BitSet pixels) {}
    private record Sample(int digit, Glyph original, Glyph prepared) {}
    private record Offer(Head owner, Glyph original, Glyph prepared, int direct) {}

    static void include(List<Mark> marks, List<Head> heads, List<PrintedFingeringDigits.WordBox> boxes,
            ScorePageInterpretation score,
            byte[] raw, byte[] gray, int width, int height) {
        if (raw == null || gray == null || raw.length != (long) width * height || gray.length != raw.length) return;
        var byIndex = new Head[score.notes().size()];
        for (var head : heads) byIndex[head.index()] = head;
        var occupied = new HashSet<Integer>();
        var examples = new ArrayList<Sample>();
        for (var mark : marks) {
            if (mark.placement() != Placement.ABOVE) continue;
            occupied.add(mark.noteIndex());
            var head = byIndex[mark.noteIndex()];
            if (head == null || mark.digit() < 0 || mark.digit() > 4) continue;
            float gap = (float) (head.gap() * 8 / 8.2);
            var a = glyph(raw, width, height, head, gap, head.y() - .45 * gap, 3.5);
            var b = glyph(gray, width, height, head, gap, head.y() - .45 * gap, 3.5);
            if (agree(a,b,.73f)) examples.add(new Sample(mark.digit(),a,b));
        }
        var phrases = new HashSet<Integer>();
        for (var slur : score.slurSource().resolve().resolved()) {
            if (slur.placement() == ScoreSlurSpan.Placement.ABOVE) {
                phrases.add(slur.startOwner()); phrases.add(slur.endOwner());
            }
        }
        var offers = new ArrayList<Offer>();
        for (var upper : heads) {
            var note = upper.note();
            if (occupied.contains(upper.index()) || !beamed(upper)) continue;
            float gap = (float) (upper.gap() * 8 / 8.2);
            if (gap < 10 || gap > 24) continue;
            var partner = companion(upper, byIndex, gap);
            if (partner == null) continue;
            var original = sharedStem(raw,width,height,upper,partner,gap);
            var prepared = sharedStem(gray,width,height,upper,partner,gap);
            if (original == null || prepared == null || Math.abs(original.endY()-prepared.endY())>2) continue;
            double lowest = upper.y() - .49 * gap, maxReach = phrases.contains(upper.index()) ? 3.5 : 2.5;
            if (note.stemDirection() == 1) {
                if (!PrintedFingeringWordEvidence.hasHorizontalBeamAtTip(raw,width,height,original.x(),original.endY(),gap)
                        || !PrintedFingeringWordEvidence.hasHorizontalBeamAtTip(gray,width,height,prepared.x(),prepared.endY(),gap))
                    continue;
                lowest=Math.min(original.endY(),prepared.endY()) - .13 * gap;
                maxReach=(upper.y()-lowest)/gap + .62;
            }
            var a = glyph(raw,width,height,upper,gap,lowest,maxReach);
            var b = glyph(gray,width,height,upper,gap,lowest,maxReach);
            if (!agree(a,b,.76f)) continue;
            // The paired-third pass already adjudicated boxed digits against
            // the slur and both rails. Only recover unboxed ink in that lane.
            if (note.staffStep() - partner.note().staffStep() == 2) {
                var glyph = a.bounds();
                if (boxes.stream().anyMatch(box -> box.digit() >= 0 && box.digit() <= 4
                        && box.left() <= glyph.right && box.right() >= glyph.left
                        && box.top() <= glyph.bottom && box.bottom() >= glyph.top)) continue;
            }
            int digit = read(raw,gray,width,height,a,b,List.of());
            if (digit>=0) examples.add(new Sample(digit,a,b));
            offers.add(new Offer(upper,a,b,digit));
        }
        for (var offer:offers) {
            int digit=offer.direct()>=0?offer.direct():read(raw,gray,width,height,offer.original(),offer.prepared(),examples);
            if (digit >= 0) marks.add(new Mark(offer.owner().index(),digit,Placement.ABOVE));
        }
    }

    private static boolean beamed(Head head) {
        var n=head.note();
        return !head.harmonic() && n.kind()==ScoreNoteEvent.Kind.PITCHED && n.staffCount()==1
                && n.visualSize()==ScoreNoteEvent.VisualSize.FULL && n.stemDirection()!=0
                && n.tupletDivisor()==1 && (n.beamCount()==2 || n.beamCount()==3)
                && n.unbeamedDurationBeats()==0 && !n.tiedFromPrevious() && n.boundaryTies()==0
                && (n.articulations() & NoteOrnament.GRACE)==0;
    }

    private static Head companion(Head upper, Head[] byIndex, float gap) {
        Head companion=null;
        var note=upper.note();
        for (int i=Math.max(0,upper.index()-2); i<Math.min(byIndex.length,upper.index()+3); i++) {
            var head=byIndex[i];
            if (head==null || i==upper.index() || head.note().measureIndex()!=note.measureIndex()
                    || Math.abs(head.x()-upper.x())>.23*gap) continue;
            int interval=note.staffStep()-head.note().staffStep();
            if (companion!=null || (interval!=2 && interval!=5) || !beamed(head)
                    || head.note().beamCount()!=note.beamCount() || head.note().augmentationDots()!=note.augmentationDots()
                    || head.note().clefBottomDiatonic()!=note.clefBottomDiatonic()
                    || head.note().stemDirection()!=note.stemDirection()) return null;
            companion=head;
        }
        return companion;
    }

    private static PairedTremoloInk.Stem sharedStem(byte[] ink, int w, int h, Head a, Head b, float gap) {
        int dir=a.note().stemDirection();
        var first=PairedTremoloInk.stem(ink,w,h,(float)a.x(),(float)a.y(),gap,dir);
        var second=PairedTremoloInk.stem(ink,w,h,(float)b.x(),(float)b.y(),gap,dir);
        return first!=null && second!=null && Math.abs(first.x()-second.x())<=2
                && Math.abs(first.endY()-second.endY())<=2 ? first:null;
    }

    private static Glyph glyph(byte[] ink, int w, int h, Head head, float g, double lowest, double maxReach) {
        if (g < 10 || g > 24) return null;
        int l=(int)Math.round(head.x()-.87*g), r=(int)Math.round(head.x()+.87*g);
        int t=(int)Math.round(head.y()-(maxReach+1.43)*g), b=(int)Math.round(lowest);
        if (l<0 || r>=w || t<0 || b>=h || t>=b) return null;
        Glyph found=null;
        for (var c:RawNumeralComponents.capture(ink,w,h,l,t,r,b,165,()->{},()->{}).components()) {
            int ww=c.right-c.left+1, hh=c.bottom-c.top+1;
            if (c.left<=l || c.right>=r || c.top<=t || c.bottom>=b
                    || ww<.40*g || ww>1.17*g || hh<.8*g || hh>1.5*g
                    || Math.abs((c.left+c.right)*.5-head.x())>.38*g || head.y()-c.bottom>maxReach*g) continue;
            if (found!=null) return null;
            var bits=new BitSet(640);
            for (int y=0;y<32;y++) {
                int row=(c.top+(2*y+1)*hh/64)*w;
                for(int x=0;x<20;x++) if ((ink[row+c.left+(2*x+1)*ww/40]&255)<=165) bits.set(y*20+x);
            }
            found=new Glyph(c,bits);
        }
        return found;
    }

    private static boolean agree(Glyph a, Glyph b, float threshold) {
        return a!=null && b!=null && Math.abs(a.bounds().left-b.bounds().left)<=1
                && Math.abs(a.bounds().right-b.bounds().right)<=1 && Math.abs(a.bounds().top-b.bounds().top)<=1
                && Math.abs(a.bounds().bottom-b.bounds().bottom)<=1 && overlap(a,b)>=threshold;
    }

    private static float overlap(Glyph a,Glyph b) {
        var shared=(BitSet)a.pixels().clone();
        shared.and(b.pixels());
        int size=shared.cardinality();
        int union=a.pixels().cardinality()+b.pixels().cardinality()-size;
        return union==0?0:(float)size/union;
    }

    private static int read(byte[] raw, byte[] gray, int w, int h, Glyph a, Glyph b, List<Sample> examples) {
        var p=a.bounds(); var q=b.bounds();
        var first=JoinedDigitTemplates.inspect(raw,w,h,new BitSet(),p.left,p.top,p.right,p.bottom,()->{},true);
        var second=JoinedDigitTemplates.inspect(gray,w,h,new BitSet(),q.left,q.top,q.right,q.bottom,()->{},true);
        if(first==null || second==null) return -1;
        if(first.digit()>=1 && first.digit()<=4 && first.digit()==second.digit()
                && Math.min(first.best(),second.best())>=.65f
                && Math.min(first.best()-first.runner(),second.best()-second.runner())>=.085f) return first.digit();
        var fits=new float[5];
        for(var sample:examples) {
            int digit=sample.digit();
            fits[digit]=Math.max(fits[digit],Math.min(overlap(a,sample.original()),overlap(b,sample.prepared())));
        }
        int best=1;
        for(int i=2;i<5;i++) if(fits[i]>fits[best]) best=i;
        float rival=0;
        for(int i=0;i<5;i++) if(i!=best) rival=Math.max(rival,fits[i]);
        return fits[best]>=.74f && fits[best]-rival>=.13f
                && first.scores()[best]>=first.best()-.07f && second.scores()[best]>=second.best()-.07f ? best:-1;
    }
}
