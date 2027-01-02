// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.AccidentalOwnership.signCut;
import static io.github.luckolite.interpreter.BassLedgerEvidence.hookStripe;
import static io.github.luckolite.interpreter.ComponentExtraction.findComponents;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.plainStemMember;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class WrittenAccidentalSelection {
    private WrittenAccidentalSelection() {}

    static Map<ScoreNoteEvent, Integer> harmonicTouchAccidentals(
            byte[] labels, byte[] gray, int width, int height, ScorePageInterpretation score,
            List<ArtificialHarmonics.TouchHead> touches) {
        return harmonicTouchAccidentals(labels, gray, null, width, height, score, touches);
    }

    static Map<ScoreNoteEvent, Integer> harmonicTouchAccidentals(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            ScorePageInterpretation score, List<ArtificialHarmonics.TouchHead> touches) {
        return harmonicTouchAccidentals(labels, gray, source, width, height, score, touches, false);
    }

    static Map<ScoreNoteEvent, Integer> harmonicTouchAccidentalsInMeasures(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            ScorePageInterpretation score, List<ArtificialHarmonics.TouchHead> touches) {
        return harmonicTouchAccidentals(labels, gray, source, width, height, score, touches, true);
    }

    private static Map<ScoreNoteEvent, Integer> harmonicTouchAccidentals(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            ScorePageInterpretation score, List<ArtificialHarmonics.TouchHead> touches,
            boolean boundToMeasure) {
        if (touches.isEmpty()) return Map.of();
        var glyphs = findComponents(labels, width, height, OmrMeasurePostProcessor.CLEF_OR_KEY);
        var candidates = new ArrayList<AccidentalCandidate>();
        for (var component : glyphs)
            candidates.add(new AccidentalCandidate(component, OmrMeasurePostProcessor.CLEF_OR_KEY));
        for (var component : findComponents(labels, width, height, OmrMeasurePostProcessor.SYMBOL))
            candidates.add(new AccidentalCandidate(component, OmrMeasurePostProcessor.SYMBOL));
        List<Component> stops = null;
        var result = new java.util.IdentityHashMap<ScoreNoteEvent, Integer>();
        for (var touch : touches) {
            var stop = touch.stop();
            var bar = score.measures().get(stop.measureIndex());
            var head = accidentalReferenceHead(touch.x(), touch.y(), touch.gap());
            var heads = new ArrayList<Component>();
            heads.add(head);
            for (var n : score.notes()) {
                if (n.measureIndex() != stop.measureIndex() || n.staffIndex() != stop.staffIndex())
                    continue;
                float x = (bar.left() + n.positionInMeasure() * (bar.right() - bar.left())) * width;
                if (Math.abs(x - touch.x()) <= touch.gap() * 4.5f)
                    heads.add(accidentalReferenceHead(x, n.pageY() * height, touch.gap()));
            }
            var local = boundToMeasure
                    ? candidates.stream().filter(c -> c.component().centerX() >= bar.left() * width
                            && !touches.stream().anyMatch(other ->
                                    other.stop().measureIndex() == stop.measureIndex()
                                            && other.stop().staffIndex() == stop.staffIndex()
                                            && Math.abs(c.component().centerX() - other.x()) <= .35f * other.gap()
                                            && Math.abs(c.component().centerY() - other.y()) <= .35f * other.gap()))
                            .toList()
                    : candidates;
            var choice = AccidentalOwnership.chooseWrittenAccidental(
                    labels, width, height, local, head, touch.gap(), heads, gray);
            if (choice.ambiguous()) continue;
            int accidental = choice.accidental();
            if (source != null) {
                var rawChoice = AccidentalOwnership.chooseWrittenAccidental(
                        labels, width, height, local, head, touch.gap(), heads, source);
                if (rawChoice.ambiguous() || rawChoice.accidental() != accidental) continue;
                if (accidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        && stop.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL) {
                    if (stops == null)
                        stops = findComponents(labels, width, height, OmrMeasurePostProcessor.NOTEHEAD);
                    float y = stop.pageY() * height;
                    for (var candidate : stops) {
                        if (Math.abs(candidate.centerX() - touch.x()) > touch.gap() * .25f
                                || Math.abs(candidate.centerY() - y) > touch.gap() * .25f) continue;
                        if (naturalBelowJoinedHarmonicTouch(
                                labels, gray, source, width, height, candidate, touch.gap(), glyphs) != null)
                            accidental = ScoreNoteEvent.ACCIDENTAL_NATURAL;
                    }
                }
            }
            result.put(stop, accidental);
        }
        return result;
    }

    static java.util.Set<ScoreNoteEvent> harmonicNaturalPairs(
            byte[] labels, byte[] gray, byte[] raw, int width, int height,
            MeasureRegion bar, List<ArtificialHarmonics.TouchHead> touches) {
        var result = java.util.Collections.newSetFromMap(
                new java.util.IdentityHashMap<ScoreNoteEvent, Boolean>());
        var glyphs = findComponents(labels, width, height, OmrMeasurePostProcessor.CLEF_OR_KEY);
        float previousX = bar.left() * width;
        for (var touch : touches) {
            float gap = touch.gap(), stopY = touch.stop().pageY() * height;
            if (touch.stop().writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || touch.stop().writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL) {
                Component match = null;
                for (var glyph : glyphs) {
                    if (glyph.minX() <= previousX || touch.x() - glyph.maxX() < .5f * gap
                            || touch.x() - glyph.maxX() > 1.5f * gap
                            || glyph.maxX() - glyph.minX() + 1 < 1.2f * gap
                            || glyph.maxX() - glyph.minX() + 1 > 2.25f * gap
                            || glyph.maxY() - glyph.minY() + 1 < 3.7f * gap
                            || glyph.maxY() - glyph.minY() + 1 > 5.3f * gap
                            || Math.abs(glyph.centerY() - (stopY + touch.y()) * .5f) > .65f * gap
                            || !harmonicNaturalColumn(labels, gray, width, glyph, gap, touch.y(), stopY)
                            || !harmonicNaturalColumn(labels, raw, width, glyph, gap, touch.y(), stopY))
                        continue;
                    if (match != null) {
                        match = null;
                        break;
                    }
                    match = glyph;
                }
                if (match != null) result.add(touch.stop());
            }
            previousX = touch.x();
        }
        return result;
    }

    private static boolean harmonicNaturalColumn(byte[] labels, byte[] ink, int width,
            Component glyph, float gap, float touchY, float stopY) {
        byte label = OmrMeasurePostProcessor.CLEF_OR_KEY;
        int w = glyph.maxX() - glyph.minX() + 1, h = glyph.maxY() - glyph.minY() + 1;
        var mask = new byte[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int offset = (glyph.minY() + y) * width + glyph.minX() + x;
            if (labels[offset] == label && (ink[offset] & 255) < 180) mask[y * w + x] = label;
        }
        float[] centers = StackedNaturalColumn.centers(mask, w, h, 0, 0, w - 1, h - 1, label, gap);
        return centers.length == 2 && Math.abs(glyph.minY() + centers[0] - touchY) <= .32f * gap
                && Math.abs(glyph.minY() + centers[1] - stopY) <= .32f * gap;
    }

    static Component accidentalReferenceHead(float x, float y, float gap) {
        return new Component(Math.round(gap * gap * .35f),
                Math.round(x - gap * .6f), Math.round(x + gap * .6f),
                Math.round(y - gap * .4f), Math.round(y + gap * .4f), x, y);
    }

    /** A sharp already owned by a separate note can leave a stemless mask island on its spines. */
    static void removeOwnedSharpFragments(
            List<DetectedNote> notes,
            java.util.IdentityHashMap<Object, WrittenAccidentalChoice> choices,
            byte[] labels,
            byte[] gray,
            int width) {
        if (gray == null) return;
        var rejected = new java.util.HashSet<Component>();
        for (var note : notes) {
            var choice = choices.get(note.head());
            if (choice == null || choice.ambiguous()
                    || choice.accidental() != ScoreNoteEvent.ACCIDENTAL_SHARP
                    || note.event().writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP
                    || !(choice.glyph() instanceof Component sharp)) continue;
            for (var candidate : notes) {
                var head = candidate.head();
                float gap = candidate.staffGap();
                var event = candidate.event();
                boolean halfProposal = event.unbeamedDurationBeats() == ScoreNoteEvent.DURATION_HALF
                        && event.stemDirection() == 0;
                if (head == note.head()
                        || event.kind() != ScoreNoteEvent.Kind.PITCHED
                        || event.measureIndex() != note.event().measureIndex()
                        || event.staffIndex() != note.event().staffIndex()
                        || event.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || event.beamCount() != 0
                        || (!halfProposal
                                && event.unbeamedDurationBeats() != ScoreNoteEvent.DURATION_WHOLE)
                        || head.area() > gap * gap * (halfProposal ? .65f : .55f)
                        || head.maxX() >= note.head().minX() + (halfProposal ? gap * .125f : 0)
                        || head.centerX() < sharp.minX() || head.centerX() > sharp.maxX()
                        || head.centerY() < sharp.minY() || head.centerY() > sharp.maxY()
                        || head.minX() < sharp.minX() - gap * .65f
                        || head.maxX() > sharp.maxX() + gap * (halfProposal ? .4f : .2f)
                        || head.minY() < sharp.minY() - gap * .2f
                        || head.maxY() > sharp.maxY() + gap * .2f
                        || sharpFragmentHasOutsideBody(gray, width, head, sharp, gap)
                        || (halfProposal && !hasOnlyAccidentalHeadMask(labels, width, head)))
                    continue;
                rejected.add(head);
            }
        }
        notes.removeIf(note -> rejected.contains(note.head()));
    }

    /** A short crossbar of a complete printed sharp can be mistaken for a beamed note. */
    /** A short second beam touching a rule can look like a small independent head.
     * Require its owner's shaft, the continuing rail and a free end on both planes. */
    // One member of a downstem chord can lose its eighth beam when
    // skew separates its attack from the lower head. Require a complete
    // shared shaft on both chords and a single rail visible in both images.
    private static void downstemDyadBand(List<DetectedNote> notes, int i, byte[] gray, byte[] raw,
            int w, int h) {
        var a = notes.get(i);
        var b = notes.get(i+1);
        var c = notes.get(i+2);
        var d = notes.get(i+3);
        var u = a.head().centerY() < b.head().centerY() ? a : b;
        var l = u == a ? b : a;
        var v = c.head().centerY() < d.head().centerY() ? c : d;
        var r = v == c ? d : c;
        float gap = u.staffGap();
        int measure = u.event().measureIndex();
        if (gap < 10 || gap > 30 || u.event().staffCount() != 1 || u.event().beamCount() != 0
                || u.event().unbeamedDurationBeats() != 1 || l.event().beamCount() != 1
                || v.event().beamCount() != 1 || r.event().beamCount() != 1
                || u.event().staffStep() != v.event().staffStep()
                || Math.abs(u.head().centerY()-v.head().centerY()) > .32f*gap
                || Math.abs(l.head().centerY()-r.head().centerY()) > .75f*gap
                || Math.abs(v.head().centerX()-r.head().centerX()) < .12f*gap
                || i > 0 && notes.get(i-1).event().measureIndex()==measure
                   && Math.abs(notes.get(i-1).head().centerX()-u.head().centerX())<gap
                || i+4<notes.size() && notes.get(i+4).event().measureIndex()==measure
                   && Math.abs(notes.get(i+4).head().centerX()-v.head().centerX())<gap) return;
        for (int j=i; j<i+4; j++) {
            var e = notes.get(j).event();
            if (e.measureIndex() != measure || e.staffCount() != 1 || e.stemDirection() > 0
                    || e.augmentationDots() != 0 || e.crossStaffBeam() || e.tupletDivisor() != 1
                    || e.kind() != ScoreNoteEvent.Kind.PITCHED || e.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || (e.articulations() & NoteOrnament.GRACE) != 0) return;
        }
        float floor=(l.head().centerY()+r.head().centerY())*.5f;
        int x1 = u.head().minX()+Math.round(.16f*gap), x2 = v.head().minX()+Math.round(.16f*gap);
        if (x2-x1 < gap*1.9f || x2-x1 > gap*3.8f || x1 < 2*gap || x2 >= w-2*gap
                || floor+4.2f*gap >= h || floor < 4*gap) return;
        float band=StemAttachmentEvidence.oneRail(gray,w,x1,x2,floor,floor,gap,true);
        if (band == 0 || Math.abs(band-StemAttachmentEvidence.oneRail(raw,w,x1,x2,floor,floor,gap,true)) > .2f*gap) return;
        int end=Math.round(floor+band-.42f*gap);
        if (!downstemPair(gray,raw,w,u.head(),l.head(),end,gap)
                || !downstemPair(gray,raw,w,v.head(),r.head(),end,gap)) return;
        for (int j=i; j<i+4; j+=2) {
            float pos=(notes.get(j).event().positionInMeasure()+notes.get(j+1).event().positionInMeasure())*.5f;
            for (int k=j; k<=j+1; k++) {
                var old=notes.get(k);
                var value=old.event().withPositionInMeasure(pos).withBeamAndStem(1,-1,0);
                notes.set(k,new DetectedNote(value,old.head(),old.staffGap()));
            }
        }
    }

    private static boolean downstemPair(byte[] gray, byte[] raw, int w, Component up, Component lo,
            int end, float gap) {
        if (Math.abs(up.centerX()-lo.centerX()) > .34f*gap || lo.centerY()-up.centerY() < 1.15f*gap
                || lo.centerY()-up.centerY() > 2.45f*gap || up.minX() < gap || up.minX() >= w-gap) return false;
        var pair=List.of(up,lo);
        int flank=Math.round(.29f*gap);
        for (int x=up.minX(); x<=up.minX()+.32f*gap; x++)
            if (BassDyadRecovery.bassChordShaft(gray,raw,w,x,pair,end,flank,gap,.28f)) return true;
        return false;
    }

    // A tapered downstem ending can be labelled as a small, beamed attack.
    // Reject it only when two full heads share this same shaft in both images.
    private static boolean sharedShaftTip(List<DetectedNote> notes, int index,
            byte[] gray, byte[] raw, int w, int h) {
        var n = notes.get(index);
        var e = n.event();
        var tip = n.head();
        float g = n.staffGap();
        if (e.staffCount() != 1 || e.beamCount() < 2 || e.stemDirection() != 0
                || e.kind() != ScoreNoteEvent.Kind.PITCHED || e.visualSize() != ScoreNoteEvent.VisualSize.FULL
                || e.augmentationDots() != 0 || e.articulations() != 0 || e.tiedFromPrevious()
                || e.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || e.tupletDivisor() != 1
                || g < 9 || g > 32 || tip.area() > .36f*g*g
                || tip.maxX()-tip.minX()+1 > .82f*g || tip.maxY()-tip.minY()+1 > .82f*g) return false;
        int x = Math.round(tip.centerX()), y = Math.round(tip.centerY());
        if (!taperedShaftEnd(gray,w,h,x,y,g) || !taperedShaftEnd(raw,w,h,x,y,g)) return false;
        int[] first = null;
        float ownerY = 0;
        for (int j = Math.max(0,index-6); j < Math.min(notes.size(), index+7); j++) {
            var candidate = notes.get(j);
            var head = candidate.head();
            float dy = tip.centerY()-head.centerY();
            if (candidate.event().measureIndex() != e.measureIndex() || candidate.event().staffCount() != 1
                    || candidate.event().beamCount() != 0 || candidate.event().stemDirection() > 0
                    || head.area() < .65f*g*g || dy < 2.4f*g || dy > 6.8f*g
                    || Math.abs(tip.centerX()-head.centerX()) > .85f*g) continue;
            int[] a = attachedRawStem(gray,w,h,head,g);
            if (!ownsTaper(a,x,y,g)) continue;
            int[] b = attachedRawStem(raw,w,h,head,g);
            if (!ownsTaper(b,x,y,g) || Math.abs(a[0]-b[0]) > .2f*g
                    || Math.abs(a[1]-b[1]) > .24f*g) continue;
            if (first == null) {
                first = a;
                ownerY = head.centerY();
            } else if (Math.abs(a[0]-first[0]) <= .14f*g && Math.abs(a[1]-first[1]) <= .18f*g
                    && Math.abs(ownerY-head.centerY()) > .9f*g) return true;
        }
        return false;
    }

    private static boolean ownsTaper(int[] shaft, int x, int y, float g) {
        return shaft != null && shaft[2] == 1 && Math.abs(shaft[0]-x) <= .58f*g
                && shaft[1] >= y && shaft[1]-y <= .96f*g;
    }

    static boolean taperedShaftEnd(byte[] ink, int w, int h, int x, int y, float g) {
        int rx = Math.round(.94f*g), ry = Math.round(.2f*g);
        if (x < rx || x+rx >= w || y < ry || y+ry >= h || ry < 1) return false;
        int top = 0, middle = 0, bottom = 0;
        for (int i = x-rx; i <= x+rx; i++) {
            if ((ink[(y-ry)*w+i] & 255) < 130) top++;
            if ((ink[y*w+i] & 255) < 130) middle++;
            if ((ink[(y+ry)*w+i] & 255) < 130) bottom++;
        }
        return top >= .35f*g && top <= .84f*g && middle >= .24f*g && middle <= .68f*g
                && bottom <= .47f*g && top-bottom >= .1f*g && middle <= top+1;
    }

    // A skewed shared shaft can make the beam counter see different
    // tips on the two heads. Check the shaft and rail before tying.
    private static void linkedThird(List<DetectedNote> notes, int i,
            byte[] gray, byte[] raw, int w, int h) {
        int high = notes.get(i).head().centerY() < notes.get(i+1).head().centerY() ? i : i+1;
        int low = high==i ? i+1 : i;
        var a = notes.get(high);
        var b = notes.get(low);
        float g = a.staffGap();
        var u = a.event();
        var l = b.event();
        if (g < 9 || g > 24 || u.staffCount()!=1 || l.staffCount()!=1
                || u.measureIndex()!=l.measureIndex() || !plainStemMember(u) || !plainStemMember(l)
                || u.articulations()!=0 || l.articulations()!=0
                || Math.abs(a.head().centerX()-b.head().centerX()) > .3f*g
                || b.head().centerY()-a.head().centerY() < .78f*g || b.head().centerY()-a.head().centerY() > 1.16f*g) return;
        int interval = u.staffStep()-l.staffStep();
        boolean displaced = interval==1 && u.beamCount()==2 && l.beamCount()==2;
        boolean split = interval==2 && u.beamCount()+l.beamCount()==3 && Math.min(u.beamCount(),l.beamCount())==1;
        boolean hook = interval==2 && u.beamCount()==0 && l.beamCount()==0
                && u.unbeamedDurationBeats()==1 && l.unbeamedDurationBeats()==1;
        if (!displaced && !split && !hook) return;
        if (i>0 && notes.get(i-1).event().measureIndex()==u.measureIndex()
                        && b.head().centerX()-notes.get(i-1).head().centerX()<g
                || i+2<notes.size() && notes.get(i+2).event().measureIndex()==u.measureIndex()
                        && notes.get(i+2).head().centerX()-b.head().centerX()<g) return;
        int left = neighborThird(notes,i-2,b,g), right = neighborThird(notes,i+2,b,g);
        if (displaced ? left!=2 || right!=2 : hook ? left!=1 : left!=2 && right!=2) return;
        var shaft = FlaggedDyadRails.fittedDyadShaft(gray,raw,w,h,a.head(),b.head(),g,24,2.4f,165);
        var tip = attachedRawStem(raw,w,h,a.head(),g);
        if (tip==null || tip[2]!=-1 || a.head().centerY()-tip[1]<2.6f*g || a.head().centerY()-tip[1]>3.55f*g) return;
        if (shaft==null || Math.abs(shaft.x()-tip[0])>.28f*g) return;
        if (displaced) {
            notes.set(high,new DetectedNote(u.withStaffStep(l.staffStep()+2),a.head(),g));
            return;
        }
        if (!(((hook || left==2) && doubleRailTip(gray,raw,w,h,tip[0],tip[1],-1,g,hook))
                || (!hook && right==2 && doubleRailTip(gray,raw,w,h,tip[0],tip[1],1,g,false)))) return;
        notes.set(high,new DetectedNote(u.withBeamAndStem(2,1,0),a.head(),g));
        notes.set(low,new DetectedNote(l.withBeamAndStem(2,1,0).withPositionInMeasure(u.positionInMeasure()),b.head(),g));
    }

    private static int neighborThird(List<DetectedNote> notes, int i, DetectedNote ref, float g) {
        if (i<0 || i+1>=notes.size()) return 0;
        var a=notes.get(i);
        var b=notes.get(i+1);
        if (a.head().centerY()>b.head().centerY()) { var t=a; a=b; b=t; }
        float dx=Math.abs(b.head().centerX()-ref.head().centerX());
        if (dx<1.55f*g || dx>3.6f*g || Math.abs(a.head().centerX()-b.head().centerX())>.32f*g
                || a.event().measureIndex()!=ref.event().measureIndex() || b.event().measureIndex()!=ref.event().measureIndex()
                || !plainStemMember(a.event()) || !plainStemMember(b.event())
                || b.event().staffStep()!=ref.event().staffStep() || a.event().staffStep()!=b.event().staffStep()+2
                || Math.abs(b.head().centerY()-ref.head().centerY())>.32f*g
                || Math.abs(a.head().centerY()-ref.head().centerY()+g)>.36f*g
                || a.event().beamCount()!=b.event().beamCount()) return 0;
        return b.event().beamCount();
    }

    static boolean doubleRailTip(byte[] ink, byte[] raw, int w, int h,
            int x, int y, int dir, float g, boolean hook) {
        if (x<2*g || x>=w-2*g || y<0 || y>=h-2*g) return false;
        int strong=0, clear=0, primary=0;
        for (int j=Math.round((hook ? .22f : .3f)*g); j<=1.6f*g; j++) {
            int p=y*w+x+dir*j;
            int a=0,b=0;
            boolean seam=false;
            for (int k=Math.round(.12f*g); k<=1.28f*g; k++) {
                int at=p+k*w;
                if ((ink[at]&255)<138 && (raw[at]&255)<145) {
                    if (k<=.60f*g) a++;
                    if (k>=.88f*g) b++;
                } else if (k>=.58f*g && k<=.93f*g && (ink[at]&255)>=150 && (raw[at]&255)>=130) seam=true;
            }
            if (a<.32f*g) continue;
            primary++;
            if (hook && j>=1.1f*g && b<=.13f*g) clear++;
            if ((!hook || j<=.88f*g) && b>=.27f*g && seam) strong++;
        }
        return primary>=1.1f*g && (hook ? strong>=.24f*g && clear>=.27f*g : strong>=.52f*g);
    }

    // A spur at a stem/rule crossing can either pull one mask upward or
    // split into a second component. Adjacent voicings nominate an interval,
    // but the displaced head and isolated returning flag must both be visible.
    private static void checkRepeatedDyad(List<DetectedNote> notes, int index,
            byte[] gray, byte[] raw, int w, int h) {
        var top = notes.get(index);
        var e = top.event();
        float gap = top.staffGap();
        if (e.beamCount() < 1 || e.beamCount() > 2 || !plainDyadHead(e)
                || e.stemDirection() > 0 || gap < 10 || gap > 26) return;
        int near = -1, lower = -1;
        int from = Math.max(0, index-12), to = Math.min(notes.size(), index+13);
        float x = top.head().centerX(), y = top.head().centerY();
        for (int i = from; i < to; i++) {
            var n = notes.get(i);
            var b = n.event();
            if (b.measureIndex()!=e.measureIndex() || b.staffIndex()!=e.staffIndex()
                    || b.staffCount()!=e.staffCount() || n.head().centerY() <= y) continue;
            float dx = (n.head().centerX()-x)/gap, dy = (n.head().centerY()-y)/gap;
            if (dx < -1.1f || dx > .34f || dy > 2.85f) continue;
            if (!plainDyadHead(b) || b.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || b.articulations()!=0 || b.beamCount()>2) return;
            if (dx < -.48f && dy >= .95f && dy <= 1.65f && n.head().area() < .82f*gap*gap) {
                if (near >= 0) return;
                near = i;
            } else if (Math.abs(dx) <= .32f && dy >= 1.6f) {
                if (lower >= 0) return;
                lower = i;
            } else return;
        }
        if (lower < 0) return;
        var low = notes.get(lower);
        int span = Math.round((low.head().centerY()-y)*2/gap);
        if (span < 3 || span > 5 || low.event().stemDirection()>0) return;
        int target = e.staffStep()-span;
        if (near < 0 && (low.event().staffStep()!=target+1 || low.head().maxY()-low.head().minY() < 1.25f*gap)) return;
        if (near >= 0 && (low.event().staffStep()!=target || notes.get(near).event().beamCount()!=1
                || attachedRawStem(gray,w,h,notes.get(near).head(),gap)!=null)) return;
        // Sparse bars can stretch beyond a fixed number of staff spaces.
        // Bound the search by musical column width within this measure.
        int support = 0;
        float left = 0, right = 0;
        for (int i = from; i < to; i++) {
            var n = notes.get(i);
            var b = n.event();
            if (b.measureIndex()!=e.measureIndex() || b.staffIndex()!=e.staffIndex()
                    || b.staffCount()!=e.staffCount() || b.stemDirection()>0) continue;
            float dx = (n.head().centerX()-x)/gap;
            if (Math.abs(dx) < 2 || Math.abs(b.positionInMeasure()-e.positionInMeasure()) > .33f) continue;
            int bit = b.staffStep()==target ? 1 : b.staffStep()==e.staffStep() ? 2 : 0;
            if (bit == 0) continue;
            if (dx < 0) {
                if (left == 0) left = dx;
                if (Math.abs(dx-left) <= .35f) support |= bit;
            } else {
                if (right == 0) right = dx;
                if (Math.abs(dx-right) <= .35f) support |= bit << 2;
            }
        }
        if (support != 15) return;
        int[] shaft = attachedRawStem(gray,w,h,top.head(),gap);
        if (shaft==null || shaft[2]!=1 || shaft[1]-y < 4*gap || shaft[1]-y > 5.3f*gap) return;
        if (!repeatedDyadInk(gray,w,h,x,y+span*.5f*gap,gap)
                || !repeatedDyadInk(raw,w,h,x,y+span*.5f*gap,gap)) return;
        notes.set(index,new DetectedNote(e.withBeamAndStem(1,-1,0),top.head(),gap));
        notes.set(lower,new DetectedNote(low.event().withStaffStep(target).withBeamAndStem(1,-1,0),
                low.head(),low.staffGap()));
        if (near>=0) notes.remove(near);
    }

    private static boolean plainDyadHead(ScoreNoteEvent n) {
        return n.kind()==ScoreNoteEvent.Kind.PITCHED && n.visualSize()==ScoreNoteEvent.VisualSize.FULL
                && !n.crossStaffBeam() && n.tupletDivisor()==1 && n.augmentationDots()==0
                && !n.tiedFromPrevious() && !ScoreNoteTiming.grace(n);
    }

    static boolean repeatedDyadInk(byte[] ink,int w,int h,float x,float y,float g) {
        if (x < 2*g || x+2*g >= w || y < 2*g || y+3*g >= h) return false;
        return dyadDensity(ink,w,x,y,g,-.25f,.25f,-.16f,.25f) >= .9f
                && dyadDensity(ink,w,x,y,g,-1.7f,-1.18f,-1,-.63f) < .35f
                && dyadDensity(ink,w,x,y,g,-1.75f,-1.28f,-.75f,-.15f) < .70f
                && dyadDensity(ink,w,x,y,g,.1f,.52f,1.2f,1.8f) >= .28f
                && dyadDensity(ink,w,x,y,g,-.55f,.15f,2.1f,2.46f) >= .18f
                && dyadDensity(ink,w,x,y,g,-1.2f,-.88f,1.2f,1.8f) < .18f
                && dyadDensity(ink,w,x,y,g,.7f,1.2f,1.2f,2.5f) < .12f;
    }

    private static float dyadDensity(byte[] ink,int w,float x,float y,float g,
            float l,float r,float t,float b) {
        int left=Math.round(x+l*g), right=Math.round(x+r*g);
        int top=Math.round(y+t*g), bottom=Math.round(y+b*g), count=0;
        for (int row=top;row<=bottom;row++)
            for (int i=row*w+left;i<=row*w+right;i++) if ((ink[i]&255)<135) count++;
        return (float)count/((right-left+1)*(bottom-top+1));
    }

    static void confirmLevelBeams(List<DetectedNote> notes, byte[] gray, byte[] raw,
            int width, int height) {
        if (gray == raw || !sameRaster(gray,raw)) return;
        for (int i=0; i+1<notes.size(); i++) linkedThird(notes,i,gray,raw,width,height);
        for (int i = notes.size()-1; i >= 0; i--) checkRepeatedDyad(notes,i,gray,raw,width,height);
        for (int i = notes.size()-1; i >= 0; i--)
            if (sharedShaftTip(notes, i, gray, raw, width, height)) notes.remove(i);
        for (int i=0; i+3<notes.size(); i++)
            if (notes.get(i).event().beamCount()==0 || notes.get(i+1).event().beamCount()==0)
                downstemDyadBand(notes, i, gray, raw, width, height);
        for (int i=1; i<notes.size(); i++) {
            var left=notes.get(i-1);
            var right=notes.get(i);
            var a=left.event();
            var b=right.event();
            if (a.beamCount()!=1 || b.beamCount()!=2 || a.stemDirection()>0 || b.stemDirection()>0
                    || a.measureIndex()!=b.measureIndex() || a.staffIndex()!=b.staffIndex()
                    || a.staffStep()!=b.staffStep() || a.kind()!=ScoreNoteEvent.Kind.PITCHED
                    || b.kind()!=a.kind() || a.crossStaffBeam() || b.crossStaffBeam()
                    || a.visualSize()!=ScoreNoteEvent.VisualSize.FULL || b.visualSize()!=a.visualSize()) continue;
            int l=left.head().minX(), r=right.head().minX();
            float w=(left.head().maxX()-l+right.head().maxX()-r+2)*.5f;
            if (w<11 || w>38 || r-l<1.20f*w || r-l>1.85f*w
                    || Math.abs(left.head().centerY()-right.head().centerY())>.18f*w) continue;
            int y=Math.round((left.head().centerY()+right.head().centerY())*.5f);
            if (levelBeams(gray,width,height,l,r,y,w) && levelBeams(raw,width,height,l,r,y,w)) {
                notes.set(i-1,new DetectedNote(a.withBeamAndStem(2,-1,0),left.head(),left.staffGap()));
            }
        }
    }

    // Thin separation between thick rails can be darker than a conventional
    // foreground threshold in shaded photos. Verify contrast to both cores.
    static boolean levelBeams(byte[] ink,int width,int height,int left,int right,int y,float w) {
        if (ink==null || ink.length!=(long)width*height || w<11 || w>38 || left<w || right>=width-w
                || right-left<1.2f*w || y<0 || y+3.5f*w>=height) return false;
        for (int side=0;side<2;side++) {
            int stem=side==0?left:right, end=y+Math.round(1.95f*w);
            boolean found=false;
            for(int x=stem-2;x<=stem+Math.round(.19f*w);x++) {
                int dark=0;
                for (int row=y;row<end;row++) if ((ink[row*width+x]&255)<150) dark++;
                if (dark>=(end-y)*.92f) { found=true; break; }
            }
            if (!found) return false;
        }
        int l=left+Math.round(.24f*w), r=right-Math.round(.20f*w);
        for(int row=y+Math.round(1.9f*w);row<=y+2.85f*w;row++) {
            int split=0, joined=0;
            for(int x=l;x<=r;x++) {
                int i=row*width+x;
                int seam=Math.max(ink[i]&255,ink[i+width]&255);
                int core=0;
                for(int dy=Math.round(.23f*w);dy<=Math.round(.40f*w);dy++)
                    core=Math.max(core,Math.max(ink[i-dy*width]&255, ink[i+dy*width]&255));
                if(core<125 && seam>=core+35 && (ink[i-Math.round(.68f*w)*width]&255)>=core+35) {
                    split++;
                    joined|=1<<((x-l)*3/(r-l+1));
                }
            }
            if(split>=(r-l+1)*.80f && joined==7) return true;
        }
        return false;
    }

    static void reclaimPartialBeams(List<DetectedNote> notes, byte[] gray, byte[] raw,
            int width, int height) {
        if (gray == raw || !sameRaster(gray, raw)) return;
        for (int i = notes.size() - 1; i >= 0; i--) {
            var fragment = notes.get(i);
            var n = fragment.event();
            float g = fragment.staffGap();
            if (g < 12 || g > 26 || n.staffCount() != 2 || n.staffIndex() != 0
                    || n.stemDirection() != 0 || n.beamCount() > 1 || n.articulations() != 0
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.tiedFromPrevious()
                    || fragment.head().area() > .65f * g * g || fragment.head().maxY() - fragment.head().minY() > .85f * g)
                continue;
            boolean forward = n.beamCount() == 0;
            for (int j = 0; j < notes.size(); j++) {
                var owner = notes.get(j);
                var e = owner.event();
                if (e.measureIndex() != n.measureIndex() || e.staffIndex() != n.staffIndex()
                        || e.beamCount() != (forward ? 1 : 2) || e.kind() != n.kind()
                        || e.crossStaffBeam() || e.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || owner.head().area() < .8f * g * g || Math.abs(owner.staffGap() - g) > .1f * g) continue;
                float x = owner.head().centerX(), y = fragment.head().centerY();
                float dx = (fragment.head().centerX() - x) / g, dy = (owner.head().centerY() - y) / g;
                if (Math.abs(dx - (forward ? 1.2f : -.5f)) > .25f || dy < 2.35f || dy > 4.15f) continue;
                if (!partialBeamInk(gray, width, height, x, owner.head().centerY(), y, g, forward)
                        || !partialBeamInk(raw, width, height, x, owner.head().centerY(), y, g, forward)) continue;
                if (forward) notes.set(j, new DetectedNote(e.withBeamAndStem(2, 1), owner.head(), owner.staffGap()));
                notes.remove(i);
                break;
            }
        }
    }

    static boolean partialBeamInk(byte[] ink, int width, int height, float x, float headY,
            float y, float g, boolean forward) {
        if (x < 3 * g || x + 4 * g >= width || y < 2 * g || headY + g >= height) return false;
        int start = Math.round(y + g * .4f), end = Math.round(headY - g * .25f);
        for (int shaft = Math.round(x + .43f * g); shaft <= x + .75f * g; shaft++) {
            int dark = 0;
            for (int row = start; row <= end; row++) if ((ink[row * width + shaft] & 255) < 155) dark++;
            if (dark < (end - start + 1) * .91f) continue;
            float rail = forward ? -.86f : -.12f, hook = forward ? .03f : .59f;
            float a = forward ? .18f : -1.04f, b = forward ? .92f : -.25f;
            float c = forward ? 1.42f : -1.94f, d = forward ? 1.94f : -1.42f;
            if (hookStripe(ink, width, shaft, y, g, a, b, rail, .33f)
                    && hookStripe(ink, width, shaft, y, g, c, d, rail, .33f)
                    && hookStripe(ink, width, shaft, y, g, a, b, hook, .29f)
                    && !hookStripe(ink, width, shaft, y, g, c, d, hook, .24f)) return true;
        }
        return false;
    }

    /** The counter and a crossbar of a sharp can be segmented as a small
     * beamed note. Require the two actual sharped chord tones and clef/key
     * ink on both sides of the fragment in the same sign. */
    private static DetectedNote sharpInsideDyad(List<DetectedNote> notes, DetectedNote fragment, byte[] labels,
            byte[] gray, byte[] raw, int width, int height) {
        var event = fragment.event();
        var chip = fragment.head();
        float gap = fragment.staffGap();
        if (event.kind() != ScoreNoteEvent.Kind.PITCHED || event.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP
                || event.beamCount() < 1 || chip.area() > gap * gap * .47f
                || chip.maxX() - chip.minX() > gap || chip.maxY() - chip.minY() > gap * .7f
                || labels == null || gray.length != labels.length || labels.length != (long) width * height
                || chip.centerX() < gap || chip.centerX() + gap >= width || chip.centerY() < 2 * gap
                || chip.centerY() + 2 * gap >= height || gap < 10) return null;
        int leftInk = 0, topInk = 0, rightInk = 0;
        for (int y = Math.round(chip.centerY() - gap * 1.3f); y <= chip.maxY(); y++) {
            for (int x = Math.round(chip.centerX() - gap * .62f); x <= chip.centerX() + gap * .62f; x++) {
                int p = y * width + x;
                if (labels[p] != OmrMeasurePostProcessor.CLEF_OR_KEY
                        || (gray[p] & 255) > 128 || (raw[p] & 255) > 128) continue;
                if (y < chip.minY()) topInk++;
                if (x < chip.minX()) leftInk++;
                if (x > chip.maxX()) rightInk++;
            }
        }
        if (topInk < gap * gap * .28f || leftInk < gap * .25f || rightInk < gap * .25f) return null;
        DetectedNote above = null, below = null;
        for (var note : notes) {
            float dx = note.head().centerX() - chip.centerX(), dy = note.head().centerY() - chip.centerY();
            if (dx < gap || dx > gap * 1.9f || note.head().minX() <= chip.maxX()
                    || note.head().area() < gap * gap * .65f || Math.abs(dy) > gap * .9f
                    || note.event().measureIndex() != event.measureIndex()
                    || note.event().staffIndex() != event.staffIndex()
                    || note.event().beamCount() < event.beamCount()
                    || note.event().writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP
                            && note.event().writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) continue;
            if (dy < -gap * .2f) above = note;
            if (dy > gap * .2f) below = note;
        }
        return above != null && below != null
                && below.event().writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                && Math.abs(above.head().centerX() - below.head().centerX()) <= gap * .25f ? above : null;
    }

    /** Give a previous beamed note its own shaft and detached fingering before
     * interpreting the next sign. Faint sharp spines still need two labelled bars. */
    private static boolean repeatedSlash(DetectedNote n, List<DetectedNote> notes, byte[] labels,
            byte[] raw, int w, int h) {
        var a = n.event();
        float g = n.staffGap();
        int x = Math.round(n.head().centerX()), y = Math.round(n.head().centerY());
        if (g < 12 || g > 26 || a.staffCount() != 2 || a.staffIndex() != 0 || a.stemDirection() > 0
                || a.beamCount() > 1 || n.head().area() < .30f*g*g || n.head().area() > .58f*g*g
                || n.head().maxX()-n.head().minX() > g || n.head().maxY()-n.head().minY() > g*.85f
                || x < 2*g || x+2*g >= w || y < g || y+3*g >= h) return false;
        int stem = 0, slash = 0, hook = 0;
        for (int u = x-Math.round(.5f*g); u < x; u++) {
            int votes = 0;
            for (int v = y+Math.round(.4f*g); v <= y+2.4f*g; v++)
                if ((raw[v*w+u]&255) < 155) votes++;
            stem = Math.max(stem, votes);
        }
        if (stem < 1.85f*g) return false;
        for (int v = y+Math.round(.75f*g); v < y+2*g; v++)
            for (int u = x-Math.round(.95f*g); u < x+.55f*g; u++) {
                int p = v*w+u;
                if (labels[p] != OmrMeasurePostProcessor.SYMBOL || (raw[p]&255) > 160) continue;
                if (u < x-.45f*g && v < y+1.32f*g) slash++;
                if (u > x-.18f*g && v > y+1.3f*g) hook++;
            }
        if (slash < .075f*g*g || hook < .08f*g*g) return false;
        for (var other : notes) {
            float dx = (x-other.head().centerX())/g;
            if (dx > 1.25f && dx < 2.8f && other.event().measureIndex() == a.measureIndex()
                    && other.event().staffIndex() == a.staffIndex() && Math.abs(other.head().centerY() - y) < g * .2f
                    && other.head().area() >= .68f*g*g) return true;
        }
        return false;
    }

    // Tiny, independently stemmed grace dyads can lose one of their
    // masks to the staff rule. Require both dark cores and semantic
    // fragments, and a full-size destination on the same staff.
    private static void smallGraceDyads(List<DetectedNote> notes, byte[] labels, byte[] raw, int w, int h) {
        int count = notes.size();
        for (int i = 0; i < count; i++) {
            var n = notes.get(i);
            var a = n.event();
            var c = n.head();
            if (repeatedSlash(n, notes, labels, raw, w, h)) {
                var small = GraceNoteOwnership.asEngravedGrace(a, 1).withVisualSize(ScoreNoteEvent.VisualSize.CUE);
                notes.set(i, new DetectedNote(small.withArticulations(
                        small.articulations() | NoteOrnament.GRACE_SLASH), c, n.staffGap()));
                continue;
            }
            float g = n.staffGap();
            if (g < 12 || g > 25 || a.staffCount() != 2 || a.staffIndex() != 0
                    || a.kind() != ScoreNoteEvent.Kind.PITCHED || a.tupletDivisor() != 1
                    || c.area() < .17f*g*g || c.area() > .42f*g*g || a.augmentationDots() > 0
                    || c.maxX()-c.minX() > .8f*g || c.maxY()-c.minY() > .72f*g || a.stemDirection() < 0
                    || a.staffStep() < 0 || a.staffStep() > 6) continue;
            int x = Math.round(c.centerX()), y = Math.round(c.centerY());
            if (x < 2*g || x+2*g >= w || y < 4*g || y+g >= h || (raw[y*w+x]&255) > 120) continue;
            int area = 0, sumX = 0, sumY = 0;
            for (int v = y - Math.round(1.3f*g); v <= y - .7f*g; v++)
                for (int u = x - Math.round(.35f*g); u <= x+.45f*g; u++) {
                    int p = v*w+u;
                    if (labels[p] == OmrMeasurePostProcessor.NOTEHEAD && (raw[p]&255) < 145) {
                        area++;
                        sumX += u;
                        sumY += v;
                    }
                }
            if (area < .07f*g*g || area > .38f*g*g) continue;
            int xx = Math.round((float)sumX/area), yy = Math.round((float)sumY/area);
            if (Math.abs(xx-x) > .3f*g || Math.abs(y-yy-g) > .2f*g
                    || (raw[(y+yy)/2*w+x]&255) < 160) continue;
            int shaft = 0;
            for (int u = x + 1; u <= x + .52f*g; u++) {
                int dark = 0;
                for (int v = y - Math.round(2.5f*g); v < y; v++)
                    if ((raw[v*w+u]&255) < 155) dark++;
                shaft = Math.max(shaft, dark);
            }
            if (shaft < 1.85f*g && (area < .10f*g*g || c.area() > .3f*g*g)) continue;
            boolean full = false, overlap = false;
            for (int k = 0; k < count; k++) {
                var p = notes.get(k);
                if (k == i || p.event().measureIndex() != a.measureIndex() || p.event().staffIndex() != 0) continue;
                float dx = (p.head().centerX() - x) / g;
                if (Math.abs(dx) < .72f && Math.abs(p.head().centerY() - yy) < .75f*g) overlap = true;
                if (dx > 1 && dx < 2.65f && p.head().area() > .65f*g*g && p.head().centerY() < yy - .8f*g) full = true;
            }
            if (!full || overlap) continue;
            var grace = GraceNoteOwnership.asEngravedGrace(a, 1).withVisualSize(ScoreNoteEvent.VisualSize.CUE).withStemDirection(1);
            notes.set(i, new DetectedNote(grace, c, g));
            var top = new ScoreNoteEvent(a.measureIndex(), a.positionInMeasure(), a.staffStep()+2, 0, 2,
                    (float) yy/h, false, 0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0, 1, 0,
                    NoteOrnament.GRACE, a.clefBottomDiatonic(), false, 0, false, a.octaveShift(), 0, 1, 1,
                    ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.CUE);
            int r = Math.round(.26f*g);
            notes.add(new DetectedNote(top, new Component(area, xx-r, xx+r, yy-r, yy+r, xx, yy), g));
        }
    }

    static void resolveNeighborAccidentals(List<DetectedNote> notes,
            IdentityHashMap<Object, WrittenAccidentalChoice> choices,
            byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        if (!sameRaster(gray,raw) || labels==null) return;
        smallGraceDyads(notes, labels, raw, w, h);
        for (int i=0;i<notes.size();i++) {
            var n=notes.get(i);
            var event=n.event();
            float gap=n.staffGap();
            var choice=choices.get(n.head());
            boolean flat=event.writtenAccidental()==ScoreNoteEvent.ACCIDENTAL_FLAT;
            if (gap<10 || gap>28 || event.kind()!=ScoreNoteEvent.Kind.PITCHED || event.beamCount()<1
                    || event.staffCount()!=2 || choice==null || ScoreNoteTiming.grace(event)
                    || (flat ? !(choice.glyph() instanceof Component) : event.beamCount()<2
                        || event.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || (event.staffStep()&1)==0)) continue;
            int x=Math.round(n.head().centerX()),y=Math.round(n.head().centerY());
            if (x<4*gap || x>=w || y<3*gap || y+3*gap>=h) continue;
            if (!flat) {
                int support=0;
                for (int u=Math.round(x-1.85f*gap);u<x-.85f*gap;u++)
                    if (labels[Math.round(y-.5f*gap)*w+u]==OmrMeasurePostProcessor.CLEF_OR_KEY) support++;
                if (support<gap*.6f) continue;
            }
            DetectedNote prior=null;
            for (var other:notes) {
                if (other.event().measureIndex()!=event.measureIndex() || other.event().staffIndex()!=event.staffIndex()
                        || other.head().centerX()>=n.head().centerX()-.25f*gap) continue;
                if (prior==null || prior.head().centerX()<other.head().centerX()) prior=other;
            }
            if (prior==null || Math.abs(event.staffStep()-prior.event().staffStep())!=1
                    || prior.event().beamCount()<1 || prior.head().centerX()<x-3.6f*gap
                    || prior.head().centerX()>x-1.8f*gap || prior.head().area()<.65f*gap*gap) continue;
            if (flat) {
                var sign=(Component)choice.glyph();
                if (sign.minX()<0 || sign.minY()<0 || sign.maxX()>=w || sign.maxY()>=h
                        || sign.maxX()>=n.head().minX() || sign.maxY()>y+.3f*gap) continue;
                int key=0;
                for (int v=sign.minY();v<=sign.maxY();v++)
                    for (int u=sign.minX();u<=sign.maxX();u++)
                        if (labels[v*w+u]==OmrMeasurePostProcessor.CLEF_OR_KEY) key++;
                if (key>.05f*gap*gap || !priorVerticalInk(gray,raw,w,h,sign,prior.head(),gap)) continue;
            } else {
                boolean sharp=false;
                for (int u=Math.round(x-1.64f*gap);u<x-1.12f*gap;u++) {
                    if (u<prior.head().maxX()+.52f*gap) continue;
                    if (crossbarInk(labels,gray,raw,w,h,u,y,gap,true)) {
                        sharp=true;
                        break;
                    }
                }
                if (!sharp) continue;
            }
            choices.remove(n.head());
            notes.set(i,new DetectedNote(event.withWrittenAccidental(flat
                    ? ScoreNoteEvent.ACCIDENTAL_FROM_KEY : ScoreNoteEvent.ACCIDENTAL_SHARP),n.head(),gap));
        }
    }

    private static boolean priorVerticalInk(byte[] gray,byte[] raw,int w,int h,
            Component sign,Component prior,float gap) {
        int x=Math.round(sign.centerX()), y=Math.round(sign.centerY());
        if (Math.abs(x-prior.maxX())<.26f*gap && sign.maxX()-sign.minX()<.58f*gap
                && sign.maxY()-sign.minY()>1.8f*gap && Math.abs(sign.maxY()-prior.minY())<.45f*gap) {
            int[] a=attachedRawStem(gray,w,h,prior,gap),b=attachedRawStem(raw,w,h,prior,gap);
            return a!=null && b!=null && a[2]<0 && b[2]<0 && Math.abs(a[0]-x)<.25f*gap
                    && Math.abs(b[0]-x)<.25f*gap && Math.max(a[1],b[1])<=sign.minY()+.2f*gap;
        }
        return Math.abs(x-prior.centerX())<.23f*gap && sign.maxY()-sign.minY()<1.7f*gap
                && prior.centerY()-y>gap*1.3f && prior.centerY()-y<gap*2.2f
                && narrowFingerInk(gray,w,h,x,y,gap) && narrowFingerInk(raw,w,h,x,y,gap);
    }

    static boolean narrowFingerInk(byte[] ink,int w,int h,int x,int y,float gap) {
        int r=Math.round(gap*.77f);
        if (x<r || x+r>=w || y<r || y+r>=h) return false;
        int top=h,bottom=-1,left=w,right=-1,dark=0;
        for (int v=y-r;v<=y+.38f*gap;v++) for (int u=x-r;u<=x+r;u++) {
            if ((ink[v*w+u]&255)>=115) continue;
            top=Math.min(top,v);
            bottom=Math.max(bottom,v);
            left=Math.min(left,u);
            right=Math.max(right,u);
            dark++;
        }
        return top>y-r && bottom<y+.38f*gap && left>=x-gap*.42f && right<=x+gap*.42f
                && right-left<gap*.6f && bottom-top>.62f*gap && dark>.18f*gap*gap;
    }

    /** Two short horizontal islands on the same pair of spines are a sharp, even
     * if the remaining accidental mask gives the following head a flat. */
    static void resolveSharpCrossbars(List<DetectedNote> notes, byte[] labels,
            byte[] gray, byte[] raw, int w, int h) {
        if (!sameRaster(gray, raw) || labels == null) return;
        var rejected = new java.util.HashSet<Component>();
        for (var upper : notes) {
            float gap = upper.staffGap();
            var a = upper.head();
            if (gap < 10 || gap > 30 || !possibleSharpBar(upper, gap)) continue;
            int owner = -1;
            DetectedNote lower = null;
            for (int i = 0; i < notes.size(); i++) {
                var n = notes.get(i);
                if (n.event().staffIndex() != upper.event().staffIndex()
                        || n.event().measureIndex() != upper.event().measureIndex()) continue;
                float dx = n.head().centerX() - a.centerX(), dy = n.head().centerY() - a.centerY();
                if (Math.abs(dx) < gap * .24f && dy > gap * .64f && dy < gap * 1.36f
                        && possibleSharpBar(n, gap)) lower = n;
                if (dx < gap || dx > gap * 1.8f || dy < gap * .21f || dy > gap * .75f
                        || n.head().area() < gap * gap * .65f || n.head().minX() <= a.maxX()) continue;
                if (owner >= 0) {
                    owner = -1;
                    break;
                }
                owner = i;
            }
            if (owner < 0) continue;
            var note = notes.get(owner);
            boolean sharp = note.event().writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_SHARP;
            if (!sharp && (lower == null || note.event().writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FLAT))
                continue;
            if (lower != null && Math.abs((a.centerY() + lower.head().centerY())*.5f - note.head().centerY())
                    > gap * .22f) continue;
            if (!crossbarInk(labels, gray, raw, w, h, Math.round(a.centerX()),
                    Math.round(note.head().centerY()), gap)) continue;
            rejected.add(a);
            if (lower != null) rejected.add(lower.head());
            if (!sharp) notes.set(owner, new DetectedNote(
                    note.event().withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_SHARP), note.head(), note.staffGap()));
        }
        if (!rejected.isEmpty()) notes.removeIf(n -> rejected.contains(n.head()));
    }

    private static boolean possibleSharpBar(DetectedNote n, float gap) {
        return n.event().kind() == ScoreNoteEvent.Kind.PITCHED
                && n.event().writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && n.head().area() <= .4f * gap * gap && n.head().maxX() - n.head().minX() < gap * .85f
                && n.head().maxY() - n.head().minY() < gap * .7f;
    }

    static boolean crossbarInk(byte[] labels, byte[] gray, byte[] raw, int w, int h, int x, int y, float gap) {
        return crossbarInk(labels, gray, raw, w, h, x, y, gap, false);
    }

    private static boolean crossbarInk(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            int x, int y, float gap, boolean faint) {
        int spine = faint ? 200 : 165;
        int half = Math.round(gap * .47f), reach = Math.round(gap * 1.18f);
        if (x < half || x + half >= w || y < reach || y + reach >= h) return false;
        int symbols = 0, left = -1, right = -1;
        boolean valley = false;
        for (int u = x-half; u <= x+half; u++) {
            int dark = 0;
            for (int v = y-reach; v <= y+reach; v++) {
                int p = v*w+u;
                if (labels[p] == OmrMeasurePostProcessor.CLEF_OR_KEY) symbols++;
                if ((gray[p]&255)<spine && (raw[p]&255)<spine) dark++;
            }
            if (dark >= .91f*(2*reach+1)) {
                if (left == -1) left = u;
                if (valley) right = u;
            } else if (left >= 0 && dark <= .87f*(2*reach+1)) valley = true;
        }
        if (symbols < gap*gap*.45f || left < 0 || right-left < gap*.42f) return false;
        for (int sign = -1; sign <= 1; sign += 2) {
            int rows = 0;
            for (int dy = Math.round(gap*.27f); dy <= gap*.78f; dy++) {
                int dark = 0;
                for (int u = x-half; u < x+half; u++) {
                    int p = (y + sign*dy)*w+u;
                    if ((gray[p]&255)<145 && (raw[p]&255)<145
                            && (!faint || labels[p]==OmrMeasurePostProcessor.CLEF_OR_KEY)) dark++;
                }
                if (dark >= .72f*(2*half)) rows++;
            }
            if (rows < gap*.24f) return false;
        }
        return true;
    }

    static void removePrintedSharpFragments(
            List<DetectedNote> notes, byte[] labels, byte[] gray, byte[] raw, int width, int height) {
        if (gray == raw || !sameRaster(gray, raw)) return;
        var rejected = new java.util.HashSet<Component>();
        for (var fragment : notes) {
            var tone = sharpInsideDyad(notes, fragment, labels, gray, raw, width, height);
            if (tone != null) {
                if (tone.event().writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY)
                    notes.set(notes.indexOf(tone), new DetectedNote(tone.event().withWrittenAccidental(
                            ScoreNoteEvent.ACCIDENTAL_SHARP), tone.head(), tone.staffGap()));
                rejected.add(fragment.head());
                continue;
            }
            var event = fragment.event();
            var head = fragment.head();
            float gap = fragment.staffGap();
            if (event.kind() == ScoreNoteEvent.Kind.PITCHED && event.beamCount() == 0
                    && event.unbeamedDurationBeats() == ScoreNoteEvent.DURATION_HALF
                    && event.positionInMeasure() == 0 && event.stemDirection() == 0
                    && event.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && gap >= 12 && gap <= 26 && head.area() <= gap * gap * .65f) {
                for (var peer : notes) {
                    float dx = peer.head().centerX() - head.centerX(), dy = peer.head().centerY() - head.centerY();
                    if (peer.event().measureIndex() == event.measureIndex()
                            && peer.event().staffIndex() == event.staffIndex()
                            && peer.event().writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                            && dx >= gap * 1.3f && dx <= gap * 1.9f && dy >= gap * .3f && dy <= gap * .8f
                            && barlineSharpCounter(labels, gray, raw, width, height, head, peer.head(), gap)) {
                        rejected.add(head);
                        break;
                    }
                }
                continue;
            }
            if (event.kind() != ScoreNoteEvent.Kind.PITCHED || event.beamCount() < 2
                    || event.stemDirection() != 0 || event.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || head.area() > gap * gap * .22f || head.maxX() - head.minX() + 1 > gap * .70f
                    || head.maxY() - head.minY() + 1 > gap * .55f) continue;
            DetectedNote owner = null;
            for (var note : notes) {
                float dx = note.head().centerX() - head.centerX(), dy = head.centerY() - note.head().centerY();
                if (note.event().measureIndex() != event.measureIndex() || note.event().staffIndex() != event.staffIndex()
                        || note.event().kind() != ScoreNoteEvent.Kind.PITCHED
                        || note.event().writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP
                        || note.event().beamCount() != 1 || dx < gap || dx > gap * 1.55f
                        || dy < gap * .28f || dy > gap * .68f
                        || note.head().minX() - head.maxX() < gap * .22f) continue;
                if (owner != null) {
                    owner = null;
                    break;
                }
                owner = note;
            }
            if (owner != null && provesSharpCrossbarFragment(gray, width, height, head, owner.head(), gap)
                    && provesSharpCrossbarFragment(raw, width, height, head, owner.head(), gap))
                rejected.add(head);
        }
        notes.removeIf(note -> rejected.contains(note.head()));
    }

    /** A half proposal at the measure edge can borrow its shaft from the barline
     * and its counter from the upper crossbar of the following sharp. */
    private static boolean barlineSharpCounter(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, Component owner, float gap) {
        int left = Math.round(owner.centerX() - gap * 2), right = Math.round(owner.centerX() - gap * .72f);
        int top = Math.round(owner.centerY() - gap * 1.75f), bottom = Math.round(owner.centerY() + gap * 1.75f);
        if (left < 0 || right >= width || top < 0 || bottom >= height || right >= owner.minX()
                || head.minX() >= left || head.maxX() > right || head.minY() < top || head.maxY() > bottom)
            return false;
        int symbols = 0;
        for (int y = head.minY(); y <= head.maxY(); y++)
            for (int x = head.minX(); x <= head.maxX(); x++) {
                byte label = labels[y * width + x];
                if (label == OmrMeasurePostProcessor.NOTEHEAD) return false;
                if (label == OmrMeasurePostProcessor.CLEF_OR_KEY) symbols++;
            }
        if (symbols < gap * gap * .22f) return false;
        for (byte[] plane : new byte[][] {gray, raw}) {
            int[] axis = SingleShaftChords.directionalVoiceShaft(plane, width, height, head, gap, 1);
            if (axis == null || axis[0] >= left || axis[1] - head.centerY() < gap * 5
                    || !DoubleSharpEvidence.rawSharpInBounds(plane, width, height, owner, gap, left, right, top, bottom, true, true))
                return false;
        }
        return true;
    }

    private static boolean provesSharpCrossbarFragment(byte[] ink, int width, int height,
            Component fragment, Component owner, float gap) {
        int left = Math.round(owner.centerX() - 2.3f * gap), right = Math.round(owner.centerX() - .85f * gap);
        int top = Math.round(owner.centerY() - 1.78f * gap), bottom = Math.round(owner.centerY() + 1.85f * gap);
        return left >= 0 && right < width && top >= 0 && bottom < height
                && fragment.minX() >= left && fragment.maxX() <= right
                && DoubleSharpEvidence.rawSharpInBounds(ink, width, height, owner, gap, left, right, top, bottom, true, true)
                && SingleShaftChords.directionalVoiceShaft(ink, width, height, fragment, gap, 1) == null
                && SingleShaftChords.directionalVoiceShaft(ink, width, height, fragment, gap, -1) == null;
    }

    private static boolean hasOnlyAccidentalHeadMask(byte[] labels, int width, Component fragment) {
        // A recovered half can include adjacent shaft or staff pixels in its proposal.
        // Require the accidental mask to account for the component area without any notehead.
        int accidental = 0;
        for (int y = fragment.minY(); y <= fragment.maxY(); y++) {
            for (int x = fragment.minX(); x <= fragment.maxX(); x++) {
                byte label = labels[y * width + x];
                if (label == OmrMeasurePostProcessor.NOTEHEAD) return false;
                if (label == OmrMeasurePostProcessor.CLEF_OR_KEY) accidental++;
            }
        }
        return accidental >= fragment.area();
    }

    private static boolean sharpFragmentHasOutsideBody(
            byte[] gray, int width, Component head, Component sharp, float gap) {
        int broadRows = 0;
        int reach = Math.round(gap);
        for (int y = head.minY(); y <= head.maxY(); y++) {
            int left = Math.max(0, head.minX() - reach);
            int right = Math.min(width - 1, head.maxX() + reach);
            int rule = 0;
            for (int x = left; x <= right; x++)
                if ((gray[y * width + x] & 255) < 165) rule++;
            if (rule >= (right - left + 1) * .85f) continue;
            int outside = 0;
            for (int x = head.minX(); x <= head.maxX(); x++)
                if ((x < sharp.minX() || x > sharp.maxX() || y < sharp.minY() || y > sharp.maxY())
                        && (gray[y * width + x] & 255) < 165) outside++;
            if (outside >= gap * .3f && ++broadRows >= Math.max(2, Math.round(gap * .15f)))
                return true;
        }
        return false;
    }

    static boolean naturalOwnedByDisplacedHead(
            byte[] labels, byte[] source, int width, int height,
            List<AccidentalCandidate> candidates, Component head, List<Component> heads, float gap) {
        for (AccidentalCandidate candidate : candidates) {
            Component glyph = candidate.component();
            float clearance = head.minX() - glyph.maxX();
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                    || clearance < 0 || clearance > gap * .8f
                    || Math.abs(glyph.centerY() - head.centerY()) > gap * .7f) continue;
            float pitch = AccidentalPitchCenters.naturalGlyphPitch(labels, width, height, candidate, gap);
            if (!Float.isFinite(pitch) || Math.abs(pitch - head.centerY()) < gap * .35f) continue;
            for (Component other : heads) {
                float across = other.centerX() - head.centerX();
                if (across < gap * .7f || across > gap * 1.55f
                        || other.minX() - glyph.maxX() > gap * 1.8f
                        || Math.abs(other.centerY() - head.centerY()) > gap * .68f
                        || Math.abs(other.centerY() - pitch) > gap * .20f
                        || !AccidentalPitchCenters.sharedAccidentalChordShaft(labels, width, height, head, other, gap)) continue;
                if (NaturalSignEvidence.naturalInOriginalInk(labels, source, width, candidate, gap)) return true;
            }
        }
        return false;
    }

    static float enclosedNaturalPitch(
            byte[] labels, byte[] gray, int width, AccidentalCandidate candidate, float gap) {
        Component box = candidate.component();
        int w = box.maxX() - box.minX() + 1, h = box.maxY() - box.minY() + 1;
        if (gray == null || candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY && candidate.label() != 0
                || w < gap * 1.40f || w > gap * 2.15f || h < gap * 2.6f || h > gap * 3.55f)
            return Float.NaN;
        int[] ink = new int[w];
        for (int y = box.minY(); y <= box.maxY(); y++) {
            int row = y * width + box.minX();
            for (int x = 0; x < w; x++)
                if (candidate.matches(labels[row + x]) && (gray[row + x] & 255) < 180) ink[x]++;
        }
        int left = 0, right = w - 1;
        while (left < w && ink[left] < h * .66f) left++;
        while (right >= 0 && ink[right] < h * .66f) right--;
        if (left < gap * .19f || w - 1 - right < gap * .19f
                || right - left + 1 < gap * .55f || right - left + 1 > gap * 1.1f)
            return Float.NaN;
        int bothSides = 0;
        for (int y = box.minY() + Math.round(gap * .45f); y <= box.maxY() - Math.round(gap * .45f); y++) {
            int row = y * width + box.minX();
            for (int x = 0; x < left - 1; x++)
                if (candidate.matches(labels[row + x]) && (gray[row + x] & 255) < 180) {
                    bothSides |= y < box.centerY() ? 1 : 2;
                    break;
                }
            for (int x = right + 2; x < w; x++)
                if (candidate.matches(labels[row + x]) && (gray[row + x] & 255) < 180) {
                    bothSides |= y < box.centerY() ? 4 : 8;
                    break;
                }
        }
        if (bothSides != 15) return Float.NaN;
        int centralWidth = right - left + 1;
        byte[] isolated = new byte[centralWidth * h];
        int count = 0;
        for (int y = 0; y < h; y++) {
            int row = (box.minY() + y) * width + box.minX() + left;
            for (int x = 0; x < centralWidth; x++)
                if (candidate.matches(labels[row + x]) && (gray[row + x] & 255) < 180) {
                    isolated[y * centralWidth + x] = OmrMeasurePostProcessor.CLEF_OR_KEY;
                    count++;
                }
        }
        var central = new AccidentalCandidate(new Component(
                count, 0, centralWidth - 1, 0, h - 1, (centralWidth - 1) * .5f, (h - 1) * .5f),
                OmrMeasurePostProcessor.CLEF_OR_KEY);
        float pitch = AccidentalPitchCenters.naturalGlyphPitchCore(isolated, centralWidth, h, central, gap, true);
        return Float.isFinite(pitch) ? box.minY() + pitch : Float.NaN;
    }

    static int splitFlatSharpAtDisplacedChord(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            List<AccidentalCandidate> candidates, List<Component> heads, Component head, float gap) {
        if (gray == null || source == null) return ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        for (var seed : candidates) {
            Component glyph = seed.component();
            int span = glyph.maxX() - glyph.minX() + 1, depth = glyph.maxY() - glyph.minY() + 1;
            if (seed.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                    || span < gap * 1.65f || span > gap * 2.25f
                    || depth < gap * 2.35f || depth > gap * 3.05f
                    || head.minX() - glyph.maxX() < gap * .10f || head.minX() - glyph.maxX() > gap * 1.8f
                    || Math.abs(glyph.centerY() - head.centerY()) > gap * .55f) continue;
            Component partner = null;
            for (var other : heads) {
                float dx = other.centerX() - head.centerX(), dy = other.centerY() - head.centerY();
                if (dx * dy >= 0 || Math.abs(dx) < gap * .75f || Math.abs(dx) > gap * 1.55f
                        || Math.abs(dy) < gap * .37f || Math.abs(dy) > gap * .68f
                        || !AccidentalPitchCenters.sharedAccidentalChordShaft(labels, width, height, head, other, gap))
                    continue;
                if (partner != null) return ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
                partner = other;
            }
            if (partner == null) continue;
            Component lower = head.centerY() > partner.centerY() ? head : partner;
            Component upper = lower == head ? partner : head;
            if (lower.minX() - glyph.maxX() < gap * .10f || lower.minX() - glyph.maxX() > gap * .48f)
                continue;
            int top = Math.max(0, glyph.minY() - 1), bottom = Math.min(height - 1, glyph.maxY() + 1);
            for (int cut = glyph.minX() + Math.round(gap * .66f);
                    cut <= glyph.minX() + Math.round(gap * 1.12f); cut++) {
                if (glyph.maxX() - cut < gap * .75f || glyph.maxX() - cut > gap * 1.38f
                        || !DoubleSharpEvidence.rawSharpInBounds(gray, width, height, upper, gap, cut + 1, glyph.maxX(),
                                top, bottom, true)
                        || !DoubleSharpEvidence.rawSharpInBounds(source, width, height, upper, gap, cut + 1, glyph.maxX(),
                                top, bottom, true)) continue;
                if (splitFlatAtPitch(gray, width, height, glyph.minX(), glyph.minY(), cut, glyph.maxY(), lower, gap)
                        && splitFlatAtPitch(source, width, height, glyph.minX(), glyph.minY(), cut, glyph.maxY(), lower, gap))
                    return lower == head ? ScoreNoteEvent.ACCIDENTAL_FLAT : ScoreNoteEvent.ACCIDENTAL_SHARP;
            }
        }
        return ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
    }

    static boolean splitFlatAtPitch(
            byte[] gray, int width, int height, int left, int top, int right, int bottom,
            Component lower, float gap) {
        int w = right - left + 1, h = bottom - top + 1;
        byte type = OmrMeasurePostProcessor.SYMBOL;
        byte[] ink = ChordAccidentalEvidence.flatInkAtThreshold(gray, width, height, left, right, top, bottom, gap, 180);
        for (Component shape : findComponents(ink, w, h, type)) {
            var flat = new AccidentalCandidate(shape, type);
            if (AccidentalPitchCenters.isFlatGlyph(ink, w, h, flat, gap) && !AccidentalPitchCenters.isNaturalGlyph(ink, w, h, flat, gap)
                    && !AccidentalPitchCenters.isSharpGlyph(ink, w, h, flat, gap)
                    && Math.abs(top + AccidentalPitchCenters.flatPitchCenter(ink, w, flat, gap) - lower.centerY()) <= gap * .30f)
                return true;
        }
        return false;
    }

    /** Rechecks a nearby ledger sharp whose crossbars meet an independently labelled curve. */
    static Component nearLedgerSharpAtCurve(byte[] labels, byte[] prepared, byte[] original,
            int width, int height, List<Object> candidates, Component head,
            List<Component> heads, float gap) {
        if (!sameRaster(prepared, original) || labels.length != prepared.length || gap < 12 || gap > 24)
            return null;
        Component owner = null;
        for (var component : candidates) {
            if (!(component instanceof Component glyph)) continue;
            float clearance = head.minX() - glyph.maxX();
            int w = glyph.maxX() - glyph.minX() + 1, h = glyph.maxY() - glyph.minY() + 1;
            if (clearance < 0 || clearance > .55f * gap || w < .72f * gap || w > 1.35f * gap
                    || h < 2.2f * gap || h > 3.2f * gap
                    || Math.abs(glyph.centerY() - head.centerY()) > .68f * gap) continue;
            var candidate = new AccidentalCandidate(glyph, OmrMeasurePostProcessor.CLEF_OR_KEY);
            float center = AccidentalPitchCenters.sharpPitchCenter(labels, width, height, candidate, gap);
            if (!Float.isFinite(center) || Math.abs(center - head.centerY()) <= .42f * gap
                    || Math.abs(center - head.centerY()) > .58f * gap
                    || heads.stream().anyMatch(other -> other != head
                            && other.centerX() > glyph.maxX() && other.centerX() <= head.centerX() + .83f * gap
                            && Math.abs(other.centerY() - center) <= .72f * gap)) continue;

            var local = new Component(glyph.area(), 0, w - 1, 0, h - 1,
                    glyph.centerX() - glyph.minX(), glyph.centerY() - glyph.minY());
            var isolated = new AccidentalCandidate(local, OmrMeasurePostProcessor.CLEF_OR_KEY);
            var sourceInk = new byte[w * h];
            var preparedInk = new byte[w * h];
            int curve = 0;
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                int at = (glyph.minY() + y) * width + glyph.minX() + x;
                if (labels[at] == OmrMeasurePostProcessor.CLEF_OR_KEY) {
                    if ((original[at] & 255) < 160) sourceInk[y * w + x] = labels[at];
                    if ((prepared[at] & 255) < 160) preparedInk[y * w + x] = labels[at];
                } else if (labels[at] == OmrMeasurePostProcessor.SYMBOL
                        && (original[at] & 255) < 160 && (prepared[at] & 255) < 160) {
                    curve++;
                }
            }
            if (curve < Math.max(3, Math.round(.25f * gap))) continue;
            float originalCenter = AccidentalPitchCenters.sharpPitchCenter(sourceInk, w, h, isolated, gap) + glyph.minY();
            float preparedCenter = AccidentalPitchCenters.sharpPitchCenter(preparedInk, w, h, isolated, gap) + glyph.minY();
            if (!Float.isFinite(originalCenter) || !Float.isFinite(preparedCenter)
                    || Math.abs(originalCenter - center) > .15f * gap
                    || Math.abs(preparedCenter - center) > .15f * gap) continue;
            if (owner != null) return null;
            owner = glyph;
        }
        return owner;
    }

    /** Re-read only the interior ink of a rejected sign. Both source planes must support
     * the same staff-relative pitch and sign at multiple shared deskew angles. */
    static RegisteredSign registeredSign(byte[] labels, byte[] gray, byte[] original,
            int width, int height, AccidentalCandidate candidate, Component head, float gap) {
        if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY || gray == original
                || !sameRaster(gray, original) || gray.length != (long) width * height
                || labels == null || labels.length != gray.length || gap < 7 || gap > 30 || !Float.isFinite(gap)) return null;
        Component glyph = candidate.component();
        int w = glyph.maxX() - glyph.minX() + 1, h = glyph.maxY() - glyph.minY() + 1;
        // A filled crossbar can split one sharp into two sign fragments.
        // Check the aligned upper fragment before rejecting a short body.
        if (h > 1.4f*gap && h < 2.1f*gap && w >= .85f*gap && w <= 1.42f*gap
                && head.minX() > glyph.maxX() && head.minX()-glyph.maxX() <= .72f*gap
                && Math.abs(glyph.maxY()-head.centerY()-1.5f*gap) < .23f*gap
                && glyph.minX() >= 2 && glyph.maxX() < width-2 && glyph.maxY() < height-2) {
            int first = -1, hits = 0;
            for (int y=Math.max(2,Math.round(head.centerY()-1.6f*gap)); y<head.centerY()-.76f*gap; y++) {
                for (int x=glyph.minX(); x<=glyph.maxX(); x++) {
                    if (labels[y*width+x] != OmrMeasurePostProcessor.CLEF_OR_KEY) continue;
                    if (first < 0) first = y;
                    hits++;
                }
            }
            if (first >= 0 && hits >= .16f*gap*gap) {
                float center = AccidentalOwnership.dividedSharp(labels,gray,original,width,height,glyph.minX(),glyph.maxX(),
                        first,glyph.maxY(),gap,head.centerY(),true);
                if (Float.isFinite(center)) return new RegisteredSign(ScoreNoteEvent.ACCIDENTAL_SHARP,center,false);
            }
        }
        if (w < gap * .65f || w > gap * 1.75f || h < gap * 2.5f || h > gap * 3.55f
                || glyph.area() < gap * gap * .95f || glyph.area() > gap * gap * 3.1f
                || glyph.minX() < 2 || glyph.maxX() >= width - 2 || glyph.minY() < 2 || glyph.maxY() >= height - 2
                || Math.abs(head.centerY() - glyph.centerY()) > gap * .48f
                || head.centerX() - glyph.maxX() < gap * .35f || head.centerX() - glyph.maxX() > gap * 1.6f)
            return null;
        // A broad head can have ordinary ink clearance but a distant centroid.
        // Accept the extra reach only with a close edge and a stable two-plane sharp.
        boolean wide = head.centerX() - glyph.maxX() > gap * 1.35f;
        if (wide && (head.minX() - glyph.maxX() > Math.round(gap * .85f) || head.minX() <= glyph.maxX()
                || Math.abs(head.centerY() - glyph.centerY()) > gap * .25f)) return null;
        int cut = AccidentalOwnership.signCut(gray, width, glyph), rawCut = AccidentalOwnership.signCut(original, width, glyph);
        if (cut < 0 || rawCut < 0) return null;
        int pad = Math.round(h * .12f) + 2, stride = w + 2 * pad, depth = h + 4;
        byte[] ink = new byte[stride * depth];
        int count = 0, sign = ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        int counters = 0;
        float pitch = 0, counterPitch = 0;
        for (int shear = -12; shear <= 12; shear++) {
            RegisteredSign prepared = AccidentalOwnership.registeredPlane(labels, gray, width, glyph, gap, cut,
                    ink, stride, depth, pad, shear, head.centerY(), false);
            if (prepared == null) continue;
            RegisteredSign source = AccidentalOwnership.registeredPlane(labels, original, width, glyph, gap, rawCut,
                    ink, stride, depth, pad, shear, head.centerY(), false);
            if (source == null || Math.abs(source.pitch() - prepared.pitch()) > gap * .12f) continue;
            // The thick-ink fallback cannot contradict or inflate a normal reading.
            if (prepared.counter() || source.counter()) {
                if (prepared.counter() && source.counter()) {
                    counterPitch += (source.pitch() + prepared.pitch()) * .5f;
                    counters++;
                }
                continue;
            }
            if (source.accidental() != prepared.accidental() || count > 0 && sign != source.accidental())
                return null;
            sign = source.accidental();
            pitch += (source.pitch() + prepared.pitch()) * .5f;
            count++;
        }
        if (!wide && count == 0 && counters == 0 && head.minX() > glyph.maxX()) {
            float center = AccidentalOwnership.dividedSharp(labels,gray,original,width,height,glyph.minX(),glyph.maxX(),
                    glyph.minY(),glyph.maxY(),gap,head.centerY());
            if (Float.isFinite(center)) return new RegisteredSign(ScoreNoteEvent.ACCIDENTAL_SHARP,center,false);
            if (gap>=10 && gap<=25 && head.minX()-glyph.maxX()<=.48f*gap
                    && Math.abs((glyph.minY()+glyph.maxY())*.5f-head.centerY())<.17f*gap) {
                int a = brokenSpineSign(labels,gray,width,glyph.minX(),glyph.minY(),w,h,gap,
                        signCut(gray,width,glyph,.5f),signCut(gray,width,glyph,.65f));
                if (a!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY && a==brokenSpineSign(labels,original,width,
                        glyph.minX(),glyph.minY(),w,h,gap,signCut(original,width,glyph,.5f),signCut(original,width,glyph,.65f)))
                    return new RegisteredSign(a,(glyph.minY()+glyph.maxY())*.5f,false);
            }
        }
        if (wide && (sign != ScoreNoteEvent.ACCIDENTAL_SHARP || count < 12 || counters != 0)) return null;
        if (count == 0 && counters >= 2)
            return new RegisteredSign(ScoreNoteEvent.ACCIDENTAL_NATURAL, counterPitch / counters, true);
        return count >= 2 ? new RegisteredSign(sign, pitch / count, false) : null;
    }

    // Blur or a staff rule can break a spine between its tip and bar.
    // Keep the sign mask and check the two crossbars and projecting
    // ends independently on each image. A natural extends the other way.
    static int brokenSpineSign(byte[] labels, byte[] ink, int width,
            int x, int y, int w, int h, float gap, int barCut, int tipCut) {
        int none = ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        if (w < .72f*gap || w > 1.36f*gap || h < 2.65f*gap || h > 3.2f*gap
                || gap < 10 || gap > 25 || barCut < 0 || tipCut < barCut) return none;
        int edge = Math.round(.18f*h);
        int tl=0, tr=0, bl=0, br=0, top=0, bottom=0, clear=0;
        int[] columns = new int[w];
        for (int j=0; j<h; j++) {
            int count=0;
            for (int i=0, p=(y+j)*width+x; i<w; i++,p++) {
                if (labels[p]!=OmrMeasurePostProcessor.CLEF_OR_KEY || (ink[p]&255)>tipCut) continue;
                columns[i]++;
                if ((ink[p]&255)<=barCut) count++;
                if (j<edge) { if (i<w/2) tl++; else tr++; }
                if (j>=h-edge) { if (i<w/2) bl++; else br++; }
            }
            if (count>=.65f*w) {
                if (j>=.18f*h && j<=.42f*h) top++;
                if (j>=.58f*h && j<=.82f*h) bottom++;
            }
            if (j>=.43f*h && j<=.57f*h && count<.47f*w) clear++;
        }
        if (Math.min(top,bottom)<.20f*gap || clear<.13f*gap) return none;
        int left=0, right=w/2;
        for (int i=1; i<w/2; i++) if (columns[i]>columns[left]) left=i;
        for (int i=w/2+1; i<w; i++) if (columns[i]>columns[right]) right=i;
        if (right-left<.25f*gap || right-left>.72f*gap
                || Math.min(columns[left],columns[right])<.46f*h) return none;
        if (w>=gap && Math.min(tr,bl)>=.05f*gap*gap && tl>=.04f*gap*gap
                && bl>=2*br && tr+bl>tl+br) return ScoreNoteEvent.ACCIDENTAL_SHARP;
        if (w<gap && Math.min(tl,br)>=.10f*gap*gap && Math.max(tr,bl)<=.015f*gap*gap)
            return ScoreNoteEvent.ACCIDENTAL_NATURAL;
        return none;
    }

    static float pairedCornerPitch(NaturalCorners a, NaturalCorners b,
            NaturalCorners paper, NaturalCorners source, float gap, float noteY) {
        if (b == null || Math.abs(a.left() - b.left()) > 1 || Math.abs(a.right() - b.right()) > 1) return Float.NaN;
        if (Math.abs(a.top() - b.top()) > 1 || Math.abs(a.bottom() - b.bottom()) > 1) {
            // Soft tips can be truncated on the source raster alone. Keep the
            // original interior bridges and require both spines to reappear.
            if (Math.abs(a.top()-b.top()) > gap*.5f || Math.abs(a.bottom()-b.bottom()) > gap*.5f) return Float.NaN;
            if (paper == null || source == null || Math.abs(paper.left()-source.left())>1
                    || Math.abs(paper.right()-source.right())>1 || Math.abs(paper.top()-source.top())>1
                    || Math.abs(paper.bottom()-source.bottom())>1 || Math.abs(paper.left()-a.left())>1
                    || Math.abs(paper.right()-a.right())>1 || Math.abs(paper.top()-a.top())>1
                    || Math.abs(paper.bottom()-a.bottom())>1) return Float.NaN;
            a = paper;
            b = source;
        }
        float pitch = (a.top() + a.bottom() + b.top() + b.bottom()) * .25f;
        return Math.abs(pitch - noteY) <= gap * .30f ? pitch : Float.NaN;
    }

    /** A downstem can join two staggered naturals to an artificial harmonic's touch. */
    static Component naturalBelowJoinedHarmonicTouch(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            Component head, float gap, List<Component> glyphs) {
        if (source == null || source.length != gray.length || gap < 10 || gap > 26) return null;
        float ty = head.centerY() - gap * 1.5f;
        Component touch = new Component(1, head.minX(), head.maxX(),
                Math.round(ty - gap * .5f), Math.round(ty + gap * .5f), head.centerX(), ty);
        Component result = null;
        for (var glyph : glyphs) {
            int span = glyph.maxX() - glyph.minX() + 1, depth = glyph.maxY() - glyph.minY() + 1;
            if (span < gap * 1.8f || span > gap * 2.45f || depth < gap * 4f || depth > gap * 4.95f
                    || head.minX() - glyph.minX() < gap * 1.60f || head.minX() - glyph.minX() > gap * 2.25f
                    || head.minX() - glyph.maxX() < -gap * .40f || head.minX() - glyph.maxX() > gap * .18f
                    || ty - glyph.minY() < gap * 1.2f || ty - glyph.minY() > gap * 1.8f
                    || glyph.maxY() - head.centerY() < gap * 1.05f || glyph.maxY() - head.centerY() > gap * 1.75f)
                continue;
            if (!ArtificialHarmonics.symbolDiamond(labels, gray, width, height, head.centerX(), ty, gap)
                    || !ArtificialHarmonics.symbolDiamond(labels, source, width, height, head.centerX(), ty, gap)
                    || !ArtificialHarmonics.joinedQuarterStem(
                            gray, width, height, head.centerX(), head.centerY(), gap, -1)
                    || !ArtificialHarmonics.joinedQuarterStem(
                            source, width, height, head.centerX(), head.centerY(), gap, -1)) return null;
            if (!staggeredHarmonicNaturalSpines(glyph, head, touch, gap, gray, source, width, height))
                continue;
            if (result != null) return null;
            result = glyph;
        }
        return result;
    }

    private static boolean staggeredHarmonicNaturalSpines(Component glyph, Component stop, Component touch,
            float gap, byte[] gray, byte[] source, int width, int height) {
        // Separate horizontal crops must each contain a complete natural, rather than
        // borrowing a spine from the adjacent sign or the common note shaft.
        for (int split = glyph.minX() + Math.round(gap * .74f);
                split <= glyph.minX() + Math.round(gap * .99f); split++) {
            var lower = new Component(1, glyph.minX(), split, glyph.minY(), glyph.maxY(),
                    (glyph.minX() + split) * .5f, stop.centerY());
            if (!StackedAccidentalEvidence.lowerNaturalInJoinedSigns(gray, width, height, lower, stop, touch, gap)
                    || !StackedAccidentalEvidence.lowerNaturalInJoinedSigns(source, width, height, lower, stop, touch, gap))
                continue;
            int right = Math.min(glyph.maxX(), touch.minX() - Math.round(gap * .12f));
            for (int left = split + 1; left <= split + Math.round(gap * .26f); left++) {
                if (right - left < gap * .65f || right - left > gap * 1.05f) continue;
                var upper = new Component(1, left, right, glyph.minY(), glyph.maxY(),
                        (left + right) * .5f, touch.centerY());
                if (AccidentalRailEvidence.rawNaturalAtSeed(gray, width, height, upper, touch, gap, 0, 180)
                        && AccidentalRailEvidence.rawNaturalAtSeed(source, width, height, upper, touch, gap, 0, 180)) return true;
            }
        }
        return false;
    }
}
