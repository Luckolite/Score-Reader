// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import io.github.luckolite.interpreter.PlayingTechniqueDetector.Staff;

/** Two uninterrupted opposing beams across the interstaff space can write a
 * free-time extension even in the absence of OCR or an explicit time sign. */
final class PairedCadenza {
    private final byte[] labels, gray;
    private final int w, h, bar;
    private final Staff top, bass;
    private final float g, left, width;

    private PairedCadenza(byte[] labels, byte[] gray, int w, int h, int bar, MeasureRegion region, Staff top, Staff bass) {
        this.labels = labels;
        this.gray = gray;
        this.w = w;
        this.h = h;
        this.bar = bar;
        this.top = top;
        this.bass = bass;
        this.g = top.gap();
        left = region.left() * w;
        width = (region.right() - region.left()) * w;
    }

    static ScorePageInterpretation read(ScorePageInterpretation score, List<Staff> staffs,
            byte[] labels, byte[] gray, int w, int h) {
        if (score.notes().size() < 40 || gray == null || labels == null || gray.length != (long) w * h
                || labels.length != gray.length) return score;
        int[] counts = new int[score.measures().size()];
        for (var note : score.notes())
            if (note.staffCount() == 2 && note.measureIndex() >= 0 && note.measureIndex() < counts.length)
                counts[note.measureIndex()]++;
        for (int m = 0; m < counts.length; m++) {
            if (counts[m] < 40) continue;
            var r = score.measures().get(m);
            for (int i = 1; i < staffs.size(); i++) {
                var upper = staffs.get(i - 1);
                var lower = staffs.get(i);
                if (upper.count() != 2 || lower.count() != 2 || upper.index() != 0 || lower.index() != 1
                        || upper.top() < r.top() * h || lower.bottom() > r.bottom() * h
                        || upper.gap() < 6 || (r.right() - r.left()) * w < 45 * upper.gap()) continue;
                score = new PairedCadenza(labels, gray, w, h, m, r, upper, lower).repair(score);
            }
        }
        return score;
    }

    private boolean ink(int x, int y) {
        return x >= 0 && x < w && y >= 0 && y < h && (gray[y*w+x] & 255) < 150;
    }

    private int x(ScoreNoteEvent n) { return Math.round(left + n.positionInMeasure() * width); }
    private int y(ScoreNoteEvent n) { return Math.round(n.pageY() * h); }
    private float position(int x) { return (x - left) / width; }

    private record Line(int start, int end, int y) {}

    private Line beam() {
        Line best = null;
        for (int y = Math.round(top.top() - 5*g); y < top.top() - g; y++) {
            int start = Math.round(left);
            for (int x = start; x <= left + width; x++) {
                if (ink(x,y) && ink(x, y + Math.round(.32f*g))) continue;
                if (x - start > Math.max(28*g, width*.42f) && (best == null || x-start > best.end-best.start))
                    best = new Line(start, x, y);
                start = x + 1;
            }
        }
        return best;
    }

    // The lower rail can slope through the last staff line. Require continuous
    // thickness along the interpolated chord, including between the hands.
    private boolean counterBeam(Line beam) {
        int start = Math.round(beam.start - .35f*g), end = Math.round(beam.end - 1.4f*g);
        int depth = Math.round(.30f*g);
        for (int a = Math.round(bass.bottom() - g); a <= bass.bottom() + 3*g; a++) {
            if (!ink(start,a) || !ink(start,a+depth)) continue;
            for (int b = Math.round(bass.bottom() - g); b <= bass.bottom() + 3*g; b++) {
                if (!ink(end,b) || !ink(end,b+depth)) continue;
                int hits = 0;
                for (int i = 1; i < 64; i++) {
                    int y = Math.round(a + (b-a)*i/64f), x = start + (end-start)*i/64;
                    if (ink(x,y) && ink(x,y+depth)) hits++;
                }
                if (hits >= 59) return true;
            }
        }
        return false;
    }

    // Dotted octave extender. Require the larger numeral at the left and
    // its downward terminal hook. Dots alone may be staccato or a dashed slur.
    private Line octave(Line beam) {
        for (int y = Math.round(beam.y - 2*g); y < beam.y - .55f*g; y++) {
            int start = 0, last = 0, count = 0;
            for (int x = beam.start; x < beam.end; x++) {
                if (!ink(x,y)) continue;
                int from = x;
                while (x < beam.end && ink(x,y)) x++;
                int center = (x+from)/2;
                if (x - from > .67f*g) {
                    start = from;
                    last = center;
                    count = 0;
                } else if (start > 0 && x-from > .22f*g && center-last >= .63f*g && center-last < 1.34f*g) {
                    last = center;
                    if (++count >= 6 && ink(center,y+Math.round(.8f*g)) && ink(start+3,y+Math.round(.4f*g)))
                        return new Line(start,center,y);
                }
            }
        }
        return null;
    }

    private ScoreNoteEvent head(int x, int from, int end) {
        int strongest = 0, cy = 0;
        int r = Math.round(.32f*g);
        for (int y = Math.max(r,from); y <= Math.min(h-r-1,end); y++) {
            int dark = 0;
            for (int yy = y-r; yy <= y+r; yy++)
                for (int xx = x-r; xx <= x+r; xx++)
                    if (ink(xx,yy) && labels[yy*w+xx] == 2) dark++;
            if (dark > strongest) {
                strongest = dark;
                cy = y;
            }
        }
        if (strongest < .25*g*g) return null;
        int step = Math.round(2*(top.bottom()-cy)/g);
        return new ScoreNoteEvent(bar,position(x),step,0,2,cy/(float)h,false,0,1,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY,0).withClef(ScoreNoteEvent.CLEF_TREBLE);
    }

    private static ScoreNoteEvent written(ScoreNoteEvent note, float position, int beams, int dots, int stem) {
        return note.withBeamDotsAndStem(beams,dots,stem,beams == 0 ? 1 : 0)
                .withPositionInMeasure(position).withLeadingRest(0).withFollowingRest(0)
                .withArticulations(NoteOrnament.withTremolo(note.articulations(),0)
                        & ~(NoteOrnament.GRACE | NoteOrnament.GRACE_SLASH));
    }

    private ScorePageInterpretation repair(ScorePageInterpretation score) {
        var beam = beam();
        if (beam == null || !counterBeam(beam)) return score;
        var ribbon = octave(beam);
        var input = score.notes().stream().filter(n -> n.measureIndex() == bar)
                .sorted(Comparator.comparingInt(this::x)).toList();
        var before = new ArrayList<ScoreNoteEvent>();
        var after = new ArrayList<ScoreNoteEvent>();
        var clusters = new ArrayList<List<ScoreNoteEvent>>();
        for (var note : input) {
            if (note.staffCount() != 2) return score;
            if (x(note) < beam.start - g) before.add(note);
            else if (x(note) > beam.end) after.add(note);
            else {
                if (clusters.isEmpty() || x(note)-x(clusters.get(clusters.size()-1).get(0)) > .52f*g)
                    clusters.add(new ArrayList<>());
                clusters.get(clusters.size()-1).add(note);
            }
        }
        var edits = new IdentityHashMap<ScoreNoteEvent,ScoreNoteEvent>();
        var additions = new ArrayList<ScoreNoteEvent>();
        var upperLine = new ArrayList<ScoreNoteEvent>();
        int pairs = 0, crosses = 0;
        for (var cluster : clusters) {
            if (cluster.size() > 2) return score;
            cluster.sort(Comparator.comparingInt(this::y));
            var a = cluster.get(0);
            int px = x(a);
            var b = cluster.size() == 2 ? cluster.get(1) : null;
            if (b == null) {
                b = head(px,Math.round(y(a)+.94f*g),Math.round(top.bottom()+3*g));
                if (b == null) {
                    var upper = head(px,Math.round(beam.y+g),Math.round(y(a)-.94f*g));
                    if (upper == null) {
                        if (a.staffIndex() != 0 || y(a) > top.bottom() || a.stemDirection() < 0) return score;
                        var grace = written(a,a.positionInMeasure(),1,0,1);
                        grace = grace.withArticulations(grace.articulations() | NoteOrnament.GRACE);
                        if (ribbon != null && px >= ribbon.start && px <= ribbon.end) grace = grace.withOctaveShift(1);
                        edits.put(a,grace);
                        upperLine.add(grace);
                        continue;
                    }
                    b = a;
                    a = upper;
                }
            }
            if (a.staffIndex() != 0 || y(b)-y(a) < .7f*g) return score;
            float position = position(px);
            var up = written(a,position,1,0,1);
            var down = written(b,position,1,0,-1);
            if (b.staffIndex() == 0) {
                down = down.withCrossStaffBeam();
                crosses++;
            }
            if (ribbon != null && px >= ribbon.start && px <= ribbon.end) up = up.withOctaveShift(1);
            if (cluster.contains(a)) edits.put(a,up); else additions.add(up);
            if (cluster.contains(b)) edits.put(b,down); else additions.add(down);
            upperLine.add(up);
            pairs++;
        }
        if (pairs < 16 || crosses < 5 || crosses == pairs || additions.size() > pairs/5) return score;
        repeatedGraces(upperLine, additions);
        var rests = new ArrayList<>(score.rests().stream().filter(r -> r.measureIndex()!=bar).toList());
        if (!opening(before,edits,additions) || !close(after,edits,rests)) return score;
        var owners = new IdentityHashMap<ScoreNoteEvent,Integer>();
        var out = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < score.notes().size(); i++) {
            var n = score.notes().get(i);
            var replacement = n.measureIndex()==bar ? edits.get(n) : n;
            if (replacement == null) continue;
            owners.put(replacement,i);
            out.add(replacement);
        }
        out.addAll(additions);
        out.sort(Comparator.comparingInt(ScoreNoteEvent::measureIndex)
                .thenComparingDouble(n -> n.measureIndex() == bar ? n.positionInMeasure() : 0));
        var result = score.withNotes(out,out.stream().map(n -> owners.getOrDefault(n,-1)).toList()).withRests(rests);
        var spans = new HashMap<Integer,Double>();
        clocks(result,spans,null);
        return spans.containsKey(bar) ? result : score;
    }

    // A small flag can lose its semantic head at a staff line. Only recover
    // it from another matching grace at the same pitch, an independently
    // repeated step into the principal, and a detached flag in a wide gap.
    private void repeatedGraces(List<ScoreNoteEvent> line, List<ScoreNoteEvent> additions) {
        var templates = new HashMap<Integer,ScoreNoteEvent>();
        int count = 0;
        for (int i=1;i<line.size();i++) {
            var grace = line.get(i-1);
            var principal = line.get(i);
            if (!ScoreNoteTiming.grace(grace) || grace.staffStep() != principal.staffStep()+1) continue;
            templates.put(principal.staffStep(),grace);
            count++;
        }
        if (count<3) return;
        int r = Math.round(.30f*g);
        for (int i=1;i<line.size();i++) {
            var prior = line.get(i-1);
            var n = line.get(i);
            var sample = templates.get(n.staffStep());
            if (sample == null || ScoreNoteTiming.grace(prior) || ScoreNoteTiming.grace(n)
                    || x(n)-x(prior)<2.45f*g) continue;
            int cy=y(sample), best=0, similarity=0;
            for (int px=Math.round(x(prior)+.83f*g); px<x(n)-.95f*g; px++) {
                int body=0, match=0;
                for (int dy=-5*r;dy<=r;dy++) for (int dx=-r;dx<3*r;dx++) {
                    boolean dark = ink(px+dx,cy+dy);
                    if (dark==ink(x(sample)+dx,cy+dy)) match++;
                    if (dark && dy>=-r && dx<=r) body++;
                }
                if (body > 3*r*r && match>similarity && match > .76*(6*r+1)*4*r) {
                    best=px;
                    similarity=match;
                }
            }
            if (best!=0) additions.add(new ScoreNoteEvent(bar,position(best),sample.staffStep(),0,2,
                    sample.pageY(),false,0,1,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,0)
                    .withClef(n.clefBottomDiatonic()).withStemDirection(1).withOctaveShift(n.octaveShift())
                    .withArticulations(NoteOrnament.GRACE));
        }
    }

    private boolean shaft(int px, int y, int end) {
        if (end <= y) return false;
        for (int x = Math.round(px-.72f*g); x <= px-.2f*g; x++) {
            int n = 0;
            for (int j = y; j < end; j++) if (ink(x,j)) n++;
            if (n >= .9f*(end-y)) return true;
        }
        return false;
    }

    // Fused opposing sixteenth rails. A vertical shaft into each lower
    // rail owns one pulse. Upper notes can sustain across multiple pulses.
    private boolean opening(List<ScoreNoteEvent> before, Map<ScoreNoteEvent,ScoreNoteEvent> edits,
            List<ScoreNoteEvent> additions) {
        var held = before.stream().filter(n -> n.augmentationDots()==1).toList();
        if (held.stream().noneMatch(n -> n.staffIndex()==0) || held.stream().noneMatch(n -> n.staffIndex()==1))
            return false;
        int pivot = x(held.get(0));
        for (var note : held) {
            if (Math.abs(x(note)-pivot) > .55f*g) return false;
            edits.put(note,written(note,position(pivot),0,1,note.staffIndex()==0 ? 1 : -1));
        }
        var pulses = before.stream().filter(n -> n.staffIndex()==1 && x(n)<pivot-g
                && shaft(x(n),y(n),Math.round(bass.bottom()+1.9f*g))).toList();
        if (pulses.size()<4 || pulses.size()%2!=0) return false;
        var melody = new TreeMap<Integer,ScoreNoteEvent>();
        for (int i = 0; i < pulses.size(); i++) {
            var pulse = pulses.get(i);
            int px = x(pulse);
            if (i>0 && px-x(pulses.get(i-1)) < 1.4f*g) return false;
            float pos = position(px);
            edits.put(pulse,written(pulse,pos,2,0,-1));
            ScoreNoteEvent down = null;
            for (var n : before) {
                if (n.staffIndex()!=0 || Math.abs(px-x(n))>.6f*g || y(n) < top.top()) continue;
                if (n.stemDirection()>0) melody.put(i,n);
                if (n.stemDirection()<0) down=n;
            }
            if (down == null) {
                if (!shaft(px,Math.round(top.bottom()+1.3f*g),Math.round(top.bottom()+3.8f*g))) return false;
                down=head(px,Math.round(top.bottom()-.3f*g),Math.round(top.bottom()+1.6f*g));
                if (down == null) return false;
                additions.add(written(down,pos,2,0,-1));
            } else edits.put(down,written(down,pos,2,0,-1));
        }
        if (melody.isEmpty() || melody.firstKey()!=0) return false;
        for (var entry : melody.entrySet()) {
            int i = entry.getKey();
            Integer next = melody.higherKey(i);
            int units = (next == null ? pulses.size() : next)-i;
            if (units>2) return false;
            var note = entry.getValue();
            edits.put(note,written(note,position(x(pulses.get(i))),units==1 ? 2 : 1,0,1));
        }
        return true;
    }

    private boolean close(List<ScoreNoteEvent> after, Map<ScoreNoteEvent,ScoreNoteEvent> edits,
            List<ScoreRestEvent> rests) {
        var high = after.stream().filter(n -> n.staffIndex()==0).toList();
        var low = after.stream().filter(n -> n.staffIndex()==1).toList();
        if (high.size()<4 || low.size()!=2 || low.get(0).augmentationDots()!=1
                || Math.abs(x(low.get(0))-x(high.get(0))) > .55f*g) return false;
        int last = x(low.get(1));
        if (Math.abs(last-x(high.get(high.size()-1)))>.6f*g || low.get(1).stemDirection()!=0) return false;
        // Thin tail below the flag, with no semantic notehead body.
        int cy = Math.round(bass.top()+1.4f*g);
        if (head(last,cy-Math.round(.5f*g),cy+Math.round(.5f*g))!=null
                || !ink(last,cy) || !ink(last,cy+Math.round(.75f*g))) return false;
        int center = x(high.get(2));
        int hits = 0;
        for (int j = Math.round(bass.top()+1.5f*g); j < bass.top()+3.2f*g; j++) {
            int count=0;
            for (int x = center-Math.round(.47f*g); x <= center+.47f*g; x++) if (ink(x,j)) count++;
            if (count>.16f*g) hits++;
        }
        if (hits < 1.3f*g) return false;
        for (int i=0;i<high.size();i++) {
            var n = high.get(i);
            if (i>1 && n.beamCount()==0) return false;
            edits.put(n,written(n,n.positionInMeasure(),i==1 ? 0 : 1,0,1));
        }
        var first = low.get(0);
        edits.put(first,written(first,high.get(0).positionInMeasure(),0,1,-1));
        rests.add(new ScoreRestEvent(bar,position(center),(bass.top()+2*g)/h,2*g/h,1,2,1));
        rests.add(new ScoreRestEvent(bar,position(last),cy/(float)h,1.5f*g/h,1,2,.5));
        return true;
    }

    static void clocks(ScorePageInterpretation score, Map<Integer,Double> spans,
            Map<ScoreNoteEvent,GrandStaffPulseClock.Placement> placements) {
        if (score.notes().size()<40) return;
        var bars = new HashSet<Integer>();
        for (var n : score.notes()) if (n.crossStaffBeam() && n.staffIndex()==0 && n.stemDirection()<0)
            bars.add(n.measureIndex());
        for (int bar : bars) {
            var columns = new TreeMap<Float,List<ScoreNoteEvent>>();
            for (var n : score.notes()) if (n.measureIndex()==bar && !ScoreNoteTiming.grace(n))
                columns.computeIfAbsent(n.positionInMeasure(), p -> new ArrayList<>()).add(n);
            if (columns.size()<20) continue;
            double total=0;
            int paired=0, crossed=0, longest=0;
            boolean held=false;
            var onset = new IdentityHashMap<ScoreNoteEvent,Double>();
            for (var column : columns.values()) {
                double step = Double.MAX_VALUE;
                boolean up=false, down=false;
                for (var n : column) {
                    onset.put(n,total);
                    if (n.staffCount()!=2 || n.tupletDivisor()!=1 || n.beamCount()>2) { step=0; break; }
                    step=Math.min(step,duration(n));
                    if (n.beamCount()==1 && n.augmentationDots()==0) {
                        if (n.stemDirection()>0 && n.staffIndex()==0) up=true;
                        if (n.stemDirection()<0 && (n.staffIndex()==1 || n.crossStaffBeam())) down=true;
                        if (n.crossStaffBeam()) crossed++;
                    }
                }
                if (step<=0) { total=0; break; }
                if (column.size()>=2 && step==1.5) held=true;
                paired=up && down && column.size()==2 ? paired+1 : 0;
                longest=Math.max(longest,paired);
                total+=step;
            }
            if (!held || longest<16 || crossed<5 || total<=8) continue;
            if (spans!=null) spans.put(bar,total);
            if (placements!=null) for (var e : onset.entrySet())
                placements.put(e.getKey(),new GrandStaffPulseClock.Placement(e.getValue(),duration(e.getKey()),(float)total));
        }
    }

    private static double duration(ScoreNoteEvent n) {
        return (n.beamCount()==0 ? n.unbeamedDurationBeats() : 1.0/(1<<n.beamCount()))
                * (n.augmentationDots()==1 ? 1.5 : 1);
    }
}
