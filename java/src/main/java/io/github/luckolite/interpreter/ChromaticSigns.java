// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import io.github.luckolite.interpreter.PlayingTechniqueDetector.Staff;

/** In heavily inked chromatic runs the center of a natural can fill in.
 * Its upper left and lower right tails survive outside the two bridges. */
final class ChromaticSigns {
    private ChromaticSigns() {}
    private static final int KEY = ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
    private record Lane(int staff, int pitch) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, List<Staff> staffs,
            byte[] labels, byte[] gray, byte[] raw, int w, int h, Consumer<SourceLocalAccidental.ProvedMark> proof) {
        if (labels == null || gray == null || raw == null || labels.length != (long)w*h
                || gray.length != labels.length || raw.length != labels.length) return score;
        if (gray!=raw) score = chordSigns(score,staffs,labels,gray,raw,w,h,proof);
        int[] naturals = new int[score.measures().size()], sharps = new int[naturals.length];
        int passages=0;
        int[] crossings = new int[naturals.length];
        for (var n : score.notes()) {
            int m=n.measureIndex();
            if (n.staffCount()!=2 || n.kind()!=ScoreNoteEvent.Kind.PITCHED || m<0 || m>=naturals.length) continue;
            if (n.crossStaffBeam()) crossings[m]++;
            if (n.beamCount()!=2) continue;
            if (n.writtenAccidental()==0) naturals[m]++;
            if (n.writtenAccidental()==1) sharps[m]++;
        }
        for (int i=0;i<naturals.length;i++) if (naturals[i]>=2 && sharps[i]>=2) passages++;
        if (passages < 2) return score;
        var out = new ArrayList<>(score.notes());
        var omitted = new java.util.BitSet();
        var proved = new java.util.BitSet();
        var occupied = new java.util.BitSet();
        float[] gaps = new float[out.size()];
        for (int i=0;i<out.size();i++) {
            var n=out.get(i);
            int m=n.measureIndex();
            if (n.staffCount()!=2 || n.kind()!=ScoreNoteEvent.Kind.PITCHED || m<0 || m>=naturals.length) continue;
            var region=score.measures().get(m);
            int x=Math.round(w*(region.left()+n.positionInMeasure()*(region.right()-region.left())));
            int y=Math.round(h*n.pageY());
            float gap=0;
            for (var staff : staffs) if (staff.count()==2 && staff.index()==n.staffIndex()
                    && staff.top()>=region.top()*h && staff.bottom()<=region.bottom()*h) gap=staff.gap();
            // The tail tests need two separate two-pixel strokes and a clear central slit.
            if (gap<13 || x<3*gap || x+gap>=w || y<2*gap || y+3*gap>=h) continue;
            gaps[i]=gap;
            int area=0, sum=0, below=0;
            for (int row=-Math.round(gap);row<=gap;row++) {
                for (int col=-Math.round(2.06f*gap);col<=-.55f*gap;col++) {
                    if (labels[(row+y)*w+x+col]!=OmrMeasurePostProcessor.CLEF_OR_KEY) continue;
                    area++;
                    sum+=col;
                    if (row>0) below++;
                }
            }
            if (area >= .40*gap*gap && below > .03*gap*gap && area-below > .03*gap*gap) occupied.set(i);
            if (ScoreNoteTiming.grace(n)) continue;
            if (crossings[m]>=5 && n.beamCount()==1 && n.writtenAccidental()==KEY) {
                int mark=compact(gray,w,x,y,gap);
                // An opposing hand can restate the same sign an octave
                // higher on its very next attack. Verify a compact mark
                // independently of the neighboring notehead or stem.
                if (mark==KEY && repeatedSharp(out,proved,i,region,w,gap)
                        && compactBody(gray,w,x,y,gap) && compactBody(raw,w,x,y,gap)) {
                    out.set(i,n.withWrittenAccidental(1));
                    proved.set(i);
                }
                if (mark!=KEY && mark==compact(raw,w,x,y,gap)
                        && (area >= .5*gap*gap || octaveWitness(out,i,mark))) {
                    out.set(i,n.withWrittenAccidental(mark));
                    proved.set(i);
                }
            }
            if (proved.get(i)) continue;
            int old=n.writtenAccidental();
            if (old==ScoreNoteEvent.ACCIDENTAL_FLAT && area>.45*gap*gap && below<.08*gap*gap
                    && shadowedSharp(out,i) && bareBelow(gray,w,x,y,gap) && bareBelow(raw,w,x,y,gap)) {
                out.set(i,n.withWrittenAccidental(1));
                continue;
            }
            if (area < .5*gap*gap) continue;
            int center=x+Math.round(sum/(float)area);
            if (center > x-.9*gap || center < x-1.85*gap) continue;
            if (n.stemDirection()==-1 && n.beamCount()==2 && center < x-1.55f*gap
                    && old==KEY && i+1<out.size() && second(n,out.get(i+1))
                    && touching(gray,w,h,x,y,gap) && touching(raw,w,h,x,y,gap)) {
                out.set(i,n.withWrittenAccidental(1));
                out.set(i+1,out.get(i+1).withWrittenAccidental(0));
                proved.set(i,i+2);
                continue;
            }
            int sign=classify(gray,w,h,x,y,center,gap);
            if (sign==KEY || sign!=classify(raw,w,h,x,y,center,gap)) continue;
            if (crossings[m]>=5 && sign==old) proved.set(i);
            if (sign!=old && (old==KEY || old==ScoreNoteEvent.ACCIDENTAL_FLAT)
                    || n.tiedFromPrevious() && old==sign && n.positionInMeasure()>.035f) {
                out.set(i,n.withWrittenAccidental(sign).withoutIncomingTie());
                proved.set(i);
            }
        }
        for (int i=0;i<out.size();i++) {
            var n=out.get(i);
            float gap=gaps[i];
            if (gap!=0 && n.beamCount()==1 && n.stemDirection()==1 && n.writtenAccidental()==KEY
                    && octaveBelow(out,i)) {
                var m=score.measures().get(n.measureIndex());
                int x=Math.round(w*(m.left()+n.positionInMeasure()*(m.right()-m.left())));
                int y=Math.round(h*n.pageY());
                if (filledNatural(gray,w,x,y,gap) && filledNatural(raw,w,x,y,gap)) {
                    out.set(i,n.withWrittenAccidental(0));
                    proved.set(i);
                }
            }
            if (gap==0 || ScoreNoteTiming.grace(n) || n.beamCount()!=2 || n.stemDirection()!=-1 || n.writtenAccidental()!=KEY) continue;
            var region=score.measures().get(n.measureIndex());
            int x=Math.round(w*(region.left()+n.positionInMeasure()*(region.right()-region.left())));
            int y=Math.round(h*n.pageY());
            if (n.staffStep()>=8 && octaveWitness(out,i,0)
                    && filledNatural(gray,w,x,y,gap) && filledNatural(raw,w,x,y,gap)
                    || n.staffStep() < -3 && nextOctave(out,i)
                    && brokenLedger(gray,w,x,y,gap) && brokenLedger(raw,w,x,y,gap)) {
                out.set(i,n.withWrittenAccidental(0));
                proved.set(i);
            }
            if (i<2 || score.clockContextSource().ownsNote(i)) continue;
            var lower=out.get(i-2);
            var upper=out.get(i-1);
            if (lower.measureIndex()!=n.measureIndex() || upper.measureIndex()!=n.measureIndex()
                    || lower.staffIndex()!=n.staffIndex() || upper.staffIndex()!=n.staffIndex()
                    || lower.stemDirection()!=-1 || upper.stemDirection()!=-1
                    || lower.positionInMeasure()!=upper.positionInMeasure()
                    || upper.staffStep()!=n.staffStep()-1 || lower.staffStep()!=upper.staffStep()-2
                    || lower.writtenAccidental()!=KEY || upper.writtenAccidental()!=KEY) continue;
            float offset=(upper.positionInMeasure()-n.positionInMeasure())*(region.right()-region.left())*w;
            if (offset<.9f*gap || offset>1.5f*gap || !stacked(labels,gray,w,x,y,gap)
                    || !stacked(labels,raw,w,x,y,gap)) continue;
            // The isolated "head" is the upper crossbar of the sharp.
            omitted.set(i);
            out.set(i-2,lower.withWrittenAccidental(0));
            out.set(i-1,upper.withWrittenAccidental(1));
            proved.set(i-2,i);
        }
        var carry = new HashMap<Lane,Integer>();
        int prior=-1;
        for (int i=0;i<out.size();i++) {
            if (omitted.get(i) || gaps[i]==0) continue;
            var n=out.get(i);
            if (n.measureIndex()!=prior) carry.clear();
            prior=n.measureIndex();
            var lane=new Lane(n.staffIndex(),pitch(n));
            if (proved.get(i)) proof.accept(new SourceLocalAccidental.ProvedMark(n,false));
            if (proved.get(i) || n!=score.notes().get(i)) carry.put(lane,n.writtenAccidental());
            else if (occupied.get(i)) carry.remove(lane);
            else if (carry.containsKey(lane)) out.set(i,n.withWrittenAccidental(carry.get(lane)));
            else if (n.crossStaffBeam() && n.writtenAccidental()==KEY && crossings[prior]>=5) {
                var origin=carry.get(new Lane(1-n.staffIndex(),pitch(n)));
                if (origin!=null) out.set(i,n.withWrittenAccidental(origin));
            }
        }
        if (out.equals(score.notes())) return score;
        var ids=IntStream.range(0,out.size()).filter(i -> !omitted.get(i)).boxed().toList();
        return score.withNotes(ids.stream().map(out::get).toList(),ids)
                .withClockContextSource(score.clockContextSource().withoutUnownedNotes(omitted));
    }

    private static boolean repeatedSharp(List<ScoreNoteEvent> notes, java.util.BitSet proved, int i,
            MeasureRegion m,int w,float gap) {
        var n=notes.get(i);
        if (n.staffIndex()!=0 || n.stemDirection()!=1) return false;
        for (int j=i-1;j>=0 && notes.get(j).measureIndex()==n.measureIndex();j--) {
            var other=notes.get(j);
            float dx=(n.positionInMeasure()-other.positionInMeasure())*(m.right()-m.left())*w;
            if (dx>2.5f*gap) break;
            if (dx>1.3f*gap && proved.get(j) && other.staffIndex()==1 && other.writtenAccidental()==1
                    && pitch(n)-pitch(other)==7) return true;
        }
        return false;
    }

    private static boolean compactBody(byte[] ink,int w,int x,int y,float g) {
        int rows=0;
        for (int j=-Math.round(.48f*g);j<=.48f*g;j++) {
            int dark=0;
            for (int dx=Math.round(.63f*g);dx<=1.25f*g;dx++)
                if ((ink[(y+j)*w+x-dx]&255)<150) dark++;
            if (dark>=.5f*g) rows++;
        }
        return rows>=.8f*g;
    }

    // Grace-sized signs in long paired runs can be less than one gap wide.
    // Require a dense double bar plus an exposed right tail for a natural
    // or the inverse diagonal for a sharp. A weak mask also needs a marked
    // octave elsewhere in the same measure.
    private static int compact(byte[] ink,int w,int x,int y,float gap) {
        int body=0, upper=0, lower=0, right=0;
        int r=Math.round(gap);
        for (int dy=-r;dy<=r;dy++) {
            int a=0,b=0;
            for (int dx=Math.round(.625f*gap);dx<=1.25f*gap;dx++) {
                if ((ink[(y+dy)*w+x-dx]&255)>=155) continue;
                if (dx>=gap) a++;
                else b++;
            }
            if (Math.abs(dy)<.5f*gap && a+b>=.43f*gap) body++;
            if (dy<-.4f*gap && a<=.1f*gap && b>=.18f*gap) upper++;
            if (dy>=.5f*gap && a<=.1f*gap && b>=.18f*gap) right++;
            if (dy>=.5f*gap && a>=.23f*gap && b<=.2f*gap) lower++;
        }
        if (body<.78f*gap) return KEY;
        if (right>=.18f*gap && lower==0) return 0;
        if (right==0 && (upper>=.25f*gap && lower>0 || upper>=.12f*gap && lower>=.18f*gap)) return 1;
        return KEY;
    }

    private static boolean octaveBelow(List<ScoreNoteEvent> notes,int i) {
        var n=notes.get(i);
        for (int j=Math.max(0,i-3);j<=Math.min(i+3,notes.size()-1);j++) {
            var other=notes.get(j);
            if (other.measureIndex()==n.measureIndex() && other.staffIndex()==n.staffIndex()
                    && other.staffStep()==n.staffStep()-7 && other.writtenAccidental()==0
                    && Math.abs(n.positionInMeasure()-other.positionInMeasure())<.006f) return true;
        }
        return false;
    }

    // A closed natural in an octave repeats the sign of the opposite voice.
    private static boolean filledNatural(byte[] ink,int w,int x,int y,float gap) {
        for (int c=x-Math.round(1.42f*gap);c<x-.85f*gap;c++) {
            int solid=0,tail=0;
            for (int j=-Math.round(.7f*gap);j<=1.46f*gap;j++) {
                int at=(y+j)*w+c;
                if (j<=.7f*gap) {
                    int black=0;
                    for (int k=-Math.round(.27f*gap);k<=.27f*gap;k++) if ((ink[at+k]&255)<150) black++;
                    if (black>=.45f*gap) solid++;
                } else if ((ink[at+Math.round(.21f*gap)]&255)<150
                        && (ink[at-Math.round(.21f*gap)]&255)>165) tail++;
            }
            if (solid>1.08f*gap && tail>.18f*gap) return true;
        }
        return false;
    }

    private static int pitch(ScoreNoteEvent n) {
        // Match the decoder's default clef for ordinary paired staves.
        if (n.clefBottomDiatonic()!=ScoreNoteEvent.CLEF_UNKNOWN) return n.diatonicPitchIdentity();
        return n.staffStep()+(n.staffIndex()==0 ? ScoreNoteEvent.CLEF_TREBLE : ScoreNoteEvent.CLEF_BASS);
    }

    private static boolean octaveWitness(List<ScoreNoteEvent> notes,int i,int mark) {
        var n=notes.get(i);
        for (int j=i-1;j>=0 && notes.get(j).measureIndex()==n.measureIndex();j--) {
            var other=notes.get(j);
            if (other.kind()!=ScoreNoteEvent.Kind.PITCHED) continue;
            int delta=pitch(n)-pitch(other);
            if (delta%7==0 && other.writtenAccidental()!=KEY) return other.writtenAccidental()==mark;
        }
        return false;
    }

    // A sharp's lower tines can be assigned to a flat on the lower member
    // of the chord. Require two prior statements and no actual flat bowl.
    private static boolean shadowedSharp(List<ScoreNoteEvent> notes,int i) {
        var n=notes.get(i);
        int count=0;
        boolean upper=false;
        for (int j=Math.min(notes.size()-1,i+1);j>=0;j--) {
            var other=notes.get(j);
            if (other.measureIndex()!=n.measureIndex()) {
                if (j<i) break;
                continue;
            }
            if (other.staffIndex()!=n.staffIndex()) continue;
            if (other.staffStep()==n.staffStep()+3 && other.writtenAccidental()==1
                    && Math.abs(other.positionInMeasure()-n.positionInMeasure())<.005f) upper=true;
            if (j<i && other.staffStep()==n.staffStep()) {
                if (other.writtenAccidental()!=1) return false;
                if (++count>=2) return upper;
            }
        }
        return false;
    }

    private static boolean bareBelow(byte[] g,int w,int x,int y,float gap) {
        int dark=0;
        for (int j=Math.round(.17f*gap); j<.5f*gap; j++)
            for (int i=Math.round(.86f*gap);i<1.71f*gap;i++)
                if ((g[(y+j)*w+x-i]&255)<145) dark++;
        return dark<.06*gap*gap;
    }

    private static boolean second(ScoreNoteEvent lo,ScoreNoteEvent hi) {
        return lo.measureIndex()==hi.measureIndex() && lo.staffIndex()==hi.staffIndex()
                && lo.positionInMeasure()==hi.positionInMeasure() && hi.staffStep()==lo.staffStep()+1
                && hi.stemDirection()==-1 && hi.beamCount()==2 && hi.writtenAccidental()==KEY;
    }

    private static boolean touching(byte[] ink,int w,int h,int x,int y,float g) {
        if (!displacedSharp(ink,w,h,x,y,g)) return false;
        // An extra natural in a displaced second projects above and to
        // the right of the sharp. Require both spines and the open slot.
        int left=x-Math.round(1.93f*g), right=x-Math.round(1.47f*g), extra=x-Math.round(2.23f*g);
        int top=0,bottom=0,tail=0,slot=0;
        for (int j=0;j<2*g;j++) {
            if ((ink[(y-Math.round(1.88f*g)+j)*w+left]&255)<160) top++;
            if ((ink[(y-Math.round(1.12f*g)+j)*w+right]&255)<160) bottom++;
            if ((ink[(y+j)*w+extra]&255)<160) tail++;
            if (j<.5f*g && (ink[(y-j-Math.round(.27f*g))*w+(left+right)/2]&255)>175) slot++;
        }
        return top>1.7*g && bottom>1.7*g && tail>1.45*g && slot>.18*g;
    }

    private static boolean displacedSharp(byte[] ink,int w,int h,int x,int y,float g) {
        int hits=0;
        for (float a=1.56f;a<=2.1f;a+=.125f) for (float b=.44f;b<=.84f;b+=.125f)
            if (OmrScoreInterpreter.provesBoundedSharpInk(ink,w,h,x,y,g,x-Math.round(a*g),x-Math.round(b*g))
                    && ++hits>=2) return true;
        return false;
    }

    private static boolean nextOctave(List<ScoreNoteEvent> notes,int i) {
        var n=notes.get(i);
        for (int j=i+1;j<notes.size();j++) {
            var p=notes.get(j);
            if (p.measureIndex()!=n.measureIndex()) break;
            if (p.staffIndex()==n.staffIndex()) return p.writtenAccidental()==0
                    && p.staffStep()==n.staffStep()+7 && p.beamCount()==n.beamCount();
        }
        return false;
    }

    private static boolean brokenLedger(byte[] g,int w,int x,int y,float gap) {
        int c=x-Math.round(1.06f*gap);
        for (int dir : new int[]{-1,1}) {
            int tails=0,bars=0;
            for (int j=Math.round(.23f*gap);j<1.37f*gap;j++) {
                int base=(y+dir*j)*w+c;
                if (j<.7f*gap) {
                    int filled=0;
                    for (int dx=-Math.round(.24f*gap);dx<=.24f*gap;dx++)
                        if ((g[base+dx]&255)<150) filled++;
                    if (filled>=.33f*gap) bars++;
                } else if ((g[base+dir*Math.round(.23f*gap)]&255)<155
                        && (g[base-dir*Math.round(.23f*gap)]&255)>180) tails++;
            }
            if (bars<.18f*gap || tails<.15f*gap) return false;
        }
        return true;
    }

    private static boolean stacked(byte[] labels,byte[] g,int w,int x,int y,float gap) {
        // Require the second crossbar below the alias, a separate natural
        // to its left, and an open channel before the first real head.
        int bars=0,tail=0,clear=0,signs=0;
        for (int dy=0;dy<=3*gap;dy++) {
            int at=(y+dy)*w+x;
            int filled=0;
            for (int dx=-Math.round(.42f*gap);dx<=.42f*gap;dx++)
                if ((g[at+dx]&255)<155) filled++;
            if (dy>.65f*gap && dy<1.34f*gap && filled>.66f*gap) bars++;
            if (dy<.48f*gap && (g[at+Math.round(.56f*gap)]&255)>170) clear++;
            if (dy>1.85f*gap && (g[at-Math.round(.94f*gap)]&255)<155) tail++;
            if (dy>.6f*gap && dy<2*gap)
                for (int dx=Math.round(.82f*gap);dx<=1.55f*gap;dx++)
                    if (labels[at-dx]==OmrMeasurePostProcessor.CLEF_OR_KEY) signs++;
        }
        return bars>.26f*gap && tail>.45f*gap && clear>.14f*gap && signs>.33f*gap*gap;
    }

    private static int classify(byte[] ink, int w, int h, int x, int y, int c, float gap) {
        int natural=0, sharp=0, both=0;
        int r=Math.round(.64f*gap);
        for (int direction : new int[]{-1,1}) {
            int bars=0, left=0, right=0;
            for (int j=Math.round(.20f*gap); j<1.5f*gap; j++) {
                int middle=w*(y+direction*j)+c;
                if (j<.84f*gap) {
                    if ((ink[middle-r]&255)<155 && (ink[middle+r]&255)<155) continue;
                    int filled=0;
                    for (int dx=-Math.round(.25f*gap);dx<=.25f*gap;dx++)
                        if ((ink[middle+dx]&255)<155) filled++;
                    if (filled>=.35f*gap) bars++;
                } else {
                    int a=0,b=0;
                    for (int dx=Math.round(.16f*gap);dx<=.45f*gap;dx++) {
                        if ((ink[middle+direction*dx]&255)<155) a++;
                        if ((ink[middle-direction*dx]&255)<155) b++;
                    }
                    if (a>=2 && b<2) left++;
                    if (b>=2 && a<2) right++;
                    if (a>=2 && b>=2) both++;
                }
            }
            if (bars < .18f*gap) return KEY;
            natural+=left;
            sharp+=right;
        }
        if (sharp==0 && natural>=.43f*gap)
            return ScoreNoteEvent.ACCIDENTAL_NATURAL;
        if (sharp>=.18f*gap && natural<=.14f*gap && both>=.17f*gap
                || OmrScoreInterpreter.provesBoundedSharpInk(ink,w,h,x,y,gap,c-r,c+r))
            return ScoreNoteEvent.ACCIDENTAL_SHARP;
        return KEY;
    }

    // A staff rule can separate a natural's foot from its body, or join the
    // sign to its neighbor. Look for both bridges and opposite tails in the
    // two rasters, then assign the sign to the aligned pitch, not the stem.
    private static ScorePageInterpretation chordSigns(ScorePageInterpretation score,List<Staff> staffs,
            byte[] labels,byte[] gray,byte[] raw,int w,int h,Consumer<SourceLocalAccidental.ProvedMark> proof) {
        var notes = score.notes();
        ArrayList<ScoreNoteEvent> out = null;
        for (int end=0;end<notes.size();) {
            int start=end, m=notes.get(start).measureIndex();
            while (end<notes.size() && notes.get(end).measureIndex()==m) end++;
            if (m<0 || m>=score.measures().size() || end-start<2 || end-start>96
                    || notes.get(start).staffCount()!=1) continue;
            var bar = score.measures().get(m);
            float g=0;
            for (var staff:staffs) if (staff.count()==1
                    && staff.top()>=bar.top()*h && staff.bottom()<=bar.bottom()*h) {
                g=staff.gap();
                break;
            }
            if (!(g>=13 && g<=28)) continue;
            float span=(bar.right()-bar.left())*w;
            for (int i=start;i<end;i++) {
                var n=notes.get(i);
                if (n.staffStep()<0 || n.staffStep()>8 || (n.staffStep()&1)!=0 || !chordTone(n)
                        || n.writtenAccidental()==ScoreNoteEvent.ACCIDENTAL_NATURAL) continue;
                int x=Math.round(w*bar.left()+span*n.positionInMeasure()), y=Math.round(h*n.pageY());
                if (x<4*g || x>=w || y<2*g || y+2*g>=h) continue;
                int adjacent=-1;
                boolean chord=false;
                for (int j=start;j<end;j++) {
                    var other=notes.get(j);
                    if (i==j || Math.abs(other.positionInMeasure()-n.positionInMeasure())*span>.42f*g
                            || !chordTone(other)) continue;
                    int delta=other.staffStep()-n.staffStep();
                    if (Math.abs((n.pageY()-other.pageY())*h-delta*g*.5f)>.27f*g) continue;
                    if (delta==-1) adjacent=j;
                    if (delta!=0) chord=true;
                }
                if (!chord) continue;
                int first=Math.max(Math.round(bar.left()*w+.5f*g),x-Math.round(2.2f*g));
                int sign=-1;
                for (int u=first;u<=x-g;u++) {
                    if (!splitNatural(raw,w,u,y,g) || !splitNatural(gray,w,u,y,g)) continue;
                    if (sign>=0 && u-sign>.48f*g) { sign=-1; break; }
                    if (sign<0) sign=u;
                }
                if (sign<0 || !signInk(labels,w,sign,y,g)) continue;
                if (out==null) out=new ArrayList<>(notes);
                state(out,i,end,ScoreNoteEvent.ACCIDENTAL_NATURAL,labels,w,h,bar,g,proof);
                if (adjacent<0 || notes.get(adjacent).writtenAccidental()!=KEY) continue;
                int yy=Math.round(h*notes.get(adjacent).pageY());
                if (yy+1.5f*g>=h || yy<2.3f*g) continue;
                for (int u=sign-Math.round(1.32f*g);u<=sign-.82f*g;u++) {
                    if (u<.5f*g || u<bar.left()*w+.3f*g || !flatBesideNatural(raw,w,u,yy,g)
                            || !flatBesideNatural(gray,w,u,yy,g) || !signInk(labels,w,u,yy,g)) continue;
                    state(out,adjacent,end,ScoreNoteEvent.ACCIDENTAL_FLAT,labels,w,h,bar,g,proof);
                    break;
                }
            }
        }
        return out==null ? score : score.withRestTiming(out,score.rests());
    }

    private static boolean chordTone(ScoreNoteEvent n) {
        return n.staffCount()==1 && n.kind()==ScoreNoteEvent.Kind.PITCHED && !n.crossStaffBeam()
                && n.visualSize()==ScoreNoteEvent.VisualSize.FULL && !n.tiedFromPrevious()
                && n.harmonicSemitones()==0 && !ScoreNoteTiming.grace(n);
    }

    private static boolean signInk(byte[] labels,int w,int x,int y,float g) {
        int key=0,symbol=0,r=Math.round(.35f*g);
        for (int dy=-Math.round(1.25f*g);dy<=1.25f*g;dy++)
            for (int dx=-r;dx<=r;dx++) {
                byte label=labels[(y+dy)*w+x+dx];
                if (label==OmrMeasurePostProcessor.CLEF_OR_KEY) key++;
                if (label==OmrMeasurePostProcessor.SYMBOL) symbol++;
            }
        return key>.04f*g*g && key+symbol>.46f*g*g;
    }

    private static boolean splitNatural(byte[] ink,int w,int x,int y,float g) {
        int side=Math.round(.31f*g), end=Math.round(1.12f*g), bar=Math.round(.62f*g);
        int near=Math.round(.19f*g), r=Math.round(.12f*g);
        for (int s=-1;s<=1;s+=2) {
            int bridge=tone(ink,w,x,y+s*bar,r);
            if (bridge>100 || tone(ink,w,x,y+s*near,r)-bridge<53) return false;
            int tail=tone(ink,w,x+s*side,y+s*end,r), blank=tone(ink,w,x-s*side,y+s*end,r);
            if (tail>165 || blank<172 || blank-tail<46) return false;
        }
        return true;
    }

    private static boolean flatBesideNatural(byte[] ink,int w,int x,int y,float g) {
        int r=Math.max(1,Math.round(g*.075f)), bowl=x+Math.round(.57f*g);
        for (int dy=-Math.round(1.55f*g);dy<=.3f*g;dy+=r*2)
            if (tone(ink,w,x,y+dy,r)>163) return false;
        int high=y-Math.round(.96f*g), mid=y-Math.round(.19f*g);
        return tone(ink,w,bowl,high,r)>195 && tone(ink,w,bowl,mid,r)<122
                && tone(ink,w,x+Math.round(.29f*g),mid,r)-tone(ink,w,bowl,mid,r)>32
                && tone(ink,w,x,y+Math.round(.32f*g),r)<150
                && tone(ink,w,bowl,y+Math.round(.4f*g),r)>155;
    }

    private static int tone(byte[] ink,int w,int x,int y,int r) {
        int sum=0;
        for (int v=y-r;v<=y+r;v++) for (int u=x-r;u<=x+r;u++) sum+=ink[v*w+u]&255;
        return sum/((2*r+1)*(2*r+1));
    }

    // Carry only to unmarked notes on this pitch in the same measure.
    private static void state(ArrayList<ScoreNoteEvent> out,int index,int end,int sign,byte[] labels,
            int w,int h,MeasureRegion bar,float g,Consumer<SourceLocalAccidental.ProvedMark> proof) {
        var owner=out.get(index);
        var stated=owner.withWrittenAccidental(sign);
        out.set(index,stated);
        proof.accept(new SourceLocalAccidental.ProvedMark(stated,false));
        for (int j=index+1;j<end;j++) {
            var n=out.get(j);
            if (pitch(n)!=pitch(owner) || n.staffIndex()!=owner.staffIndex()) continue;
            if (!chordTone(n) || n.writtenAccidental()!=KEY && n.writtenAccidental()!=owner.writtenAccidental()) break;
            int x=Math.round(w*(bar.left()+n.positionInMeasure()*(bar.right()-bar.left()))),y=Math.round(n.pageY()*h);
            if (x<3*g || x>=w || y<2*g || y+2*g>=h) break;
            boolean marked=false;
            for (int u=x-Math.round(2.1f*g);u<=x-g;u+=Math.round(.35f*g))
                if (signInk(labels,w,u,y,g)) { marked=true; break; }
            if (marked) break;
            out.set(j,n.withWrittenAccidental(sign));
        }
    }
}
