// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Use agreement between independent parts to reject meter and barline fragments. */
final class EnsembleMeterMargins {
    private EnsembleMeterMargins() {}

    // A key accidental can split the opening region, leaving its edge inside
    // the key. Use the first unstemmed column only to locate the printed marks.
    private static int displacedHeader(ScorePageInterpretation page, byte[] g, byte[] raw, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs, int left, float width, int[] anchors) {
        if (page.firstMeasureNumber() > 1 || page.openingPickup() || !page.meterChanges().isEmpty()
                || page.keyChanges().size() != 1 || page.keyChanges().get(0).measureIndex() != 0
                || page.keyChanges().get(0).fifths() != 3 || raw == null || raw.length != g.length) return -1;
        int count = staffs.size(), mask = 0;
        float gap = staffs.get(0).gap(), first = width;
        for (var note : page.notes())
            if (note.measureIndex() == 0) first = Math.min(first, note.positionInMeasure()*width);
        if (!(first >= 3*gap && first <= 7*gap)) return -1;
        for (int i=0; i<page.notes().size(); i++) {
            var n = page.notes().get(i);
            if (n.measureIndex() != 0 || n.positionInMeasure()*width > first+1.5f*gap) continue;
            if (n.staffCount() != count || n.stemDirection() != 0 || !safe(page,i)
                    || n.staffStep() < 2 || n.staffStep() > 6) return -1;
            mask |= 1 << n.staffIndex();
        }
        if (Integer.bitCount(mask) != count) return -1;
        var raster = new EnsembleRestInk.Raster(g,w,h);
        var source = new EnsembleRestInk.Raster(raw,w,h);
        int edge = left + Math.round(first - .6f*gap), center = 0;
        for (var st : staffs) {
            int y = Math.round((st.top()+st.bottom())*.5f);
            int x = raster.header(edge,y,st.gap());
            if (x <= 0 || Math.abs(x-source.header(edge,y,st.gap())) > .3f*gap) return -1;
            anchors[st.index()] = x;
            center += x;
        }
        if (!BracketedMeter.sharpTriplet(g,w,h,edge,staffs)) return -1;
        center = Math.round(center/(float)count);
        int signs = 0;
        for (var st : staffs) {
            if (Math.abs(anchors[st.index()]-center) > .5f*gap) return -1;
            if (EnsembleRestInk.meterSign(g,w,h,center,Math.round(st.top()),st.gap(),4)) signs++;
        }
        return signs >= count-1 ? center : -1;
    }


    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        return apply(page, null, g, null, w, h, staffs);
    }

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] labels, byte[] g, byte[] original, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        int count = staffs.size();
        if (count < 4 || count > 8 || page.notes().size() > 1024 || page.measures().isEmpty()
                || g == null || w < 1 || h < 1 || g.length != (long) w*h) return page;
        for (int i = 0; i < count; i++) {
            var s = staffs.get(i);
            if (s.index() != i || s.count() != count || !(s.gap() >= 10 && s.gap() <= 26)) return page;
        }
        var remove = new BitSet();
        var replace = new BitSet();
        var raster = new EnsembleRestInk.Raster(g,w,h);
        var notes = page.notes();
        var first = page.measures().get(0);
        int heads = 0, signs = 0, attacks = 0;
        int left = Math.round(first.left()*w);
        float width = (first.right()-first.left())*w;
        int[] anchors = new int[count];
        for (var staff : staffs) {
            float s = staff.gap();
            int y = Math.round((staff.top()+staff.bottom())*.5f);
            int x = raster.header(left,y,s);
            if (x > 0) { signs++; anchors[staff.index()] = x; }
        }
        int displaced = signs >= count-1 ? -1 : displacedHeader(page,g,original,w,h,staffs,left,width,anchors);
        if (displaced > 0) signs = count;
        if (signs >= count - 1 && !page.openingPickup() && page.meterChanges().isEmpty()) {
            for (int i = 0; i < notes.size(); i++) {
                var n = notes.get(i);
                if (n.staffCount() != count || n.measureIndex() != 0) continue;
                int hand = n.staffIndex();
                float s = staffs.get(hand).gap();
                int x = Math.round(left + n.positionInMeasure()*width);
                int origin = anchors[hand];
                if (x > origin + 1.5f*s) {
                    if (n.stemDirection() != 0) attacks |= 1 << hand;
                    continue;
                }
                if (n.stemDirection() != 0 || n.staffStep() < 2 || n.staffStep() > 6
                        || Math.abs(x-origin) > 1.2f*s || !safe(page,i)) continue;
                remove.set(i);
                heads |= 1 << hand;
            }
            if (Integer.bitCount(heads) < count - 1 || Integer.bitCount(attacks) < count - 1) remove.clear();
        }
        if (!remove.isEmpty()) {
            if (displaced > 0) page = page.withMeterChanges(List.of(new ScoreMeterChange(0,4,4)));
            else if (page.firstMeasureNumber() <= 1 && page.keyChanges().size() == 1
                    && page.keyChanges().get(0).measureIndex() == 0
                    && (page.keyChanges().get(0).fifths() == 2 || page.keyChanges().get(0).fifths() == 3)
                    && BracketedMeter.sharpTriplet(g,w,h,left,staffs)) {
                // Use all parts to register the common-time sign at the edge
                // of the first bar, including parts without an intact outline.
                float gap = staffs.get(0).gap();
                columns: for (int dx = Math.round(.75f*gap); dx <= 1.8f*gap; dx++) {
                    for (var line : staffs)
                        if (!EnsembleRestInk.meterSign(g,w,h,left+dx,Math.round(line.top()),line.gap(),4))
                            continue columns;
                    for (int i = 0; i < notes.size(); i++) {
                        var n = notes.get(i);
                        if (n.measureIndex() == 0 && n.staffCount() == count && n.stemDirection() == 0
                                && n.staffStep() >= 3 && n.staffStep() <= 5 && safe(page,i)
                                && Math.abs(n.positionInMeasure()*width-dx) < gap) remove.set(i);
                    }
                    page = page.withKeyChanges(List.of(new ScoreKeyChange(0,3)))
                            .withMeterChanges(List.of(new ScoreMeterChange(0,4,4)));
                    break;
                }
            }
            // Dotted open heads struck together can lose their counter when the printed
            // dynamic touches the lower end of a stem.
            for (int i = 0; i < notes.size(); i++) {
                var n = notes.get(i);
                if (page.clockContextSource().ownsNote(i) || n.boundaryTies() != 0 || n.staffCount() != count || n.measureIndex() != 0 || n.stemDirection() != -1
                        || n.augmentationDots() > 1 || n.beamCount() != 1 || n.tiedFromPrevious()) continue;
                float s = staffs.get(n.staffIndex()).gap();
                int peers = 0;
                for (var p : notes)
                    if (p.measureIndex() == 0 && p.staffIndex() != n.staffIndex() && p.augmentationDots() == 1
                            && p.unbeamedDurationBeats() == 2 && p.beamCount() == 0
                            && Math.abs(p.positionInMeasure()-n.positionInMeasure())*width < .5f*s)
                        peers |= 1 << p.staffIndex();
                int x = Math.round(left+n.positionInMeasure()*width), y = Math.round(n.pageY()*h);
                if (Integer.bitCount(peers) >= 2 && (open(g,w,h,x,y,s) || open(g,w,h,x,y,s+2)
                        || original != null && original.length == g.length && open(original,w,h,x,y,s))
                        && (n.augmentationDots() == 1 || EnsembleSilence.dot(g,w,h,x,
                                y - ((n.staffStep() & 1) == 0 ? .65f*s : 0),s))) replace.set(i);
            }
        }
        int last = page.measures().size()-1;
        var bar = page.measures().get(last);
        int right = Math.round(bar.right()*w);
        int top = Math.round(staffs.get(0).top()), bottom = Math.round(staffs.get(count-1).bottom());
        if (right >= 0 && right < w && top >= 0 && bottom < h && bottom-top > 16 * staffs.get(0).gap()) {
            int hits = 0;
            for (int v = top; v <= bottom; v++) if ((g[v*w+right] & 255) < 155) hits++;
            if (hits >= .83f*(bottom-top)) for (int i = 0; i < notes.size(); i++) {
                var n = notes.get(i);
                if (n.measureIndex() != last || n.staffCount() != count || n.beamCount() < 2
                        || n.staffStep() < 1 || n.staffStep() > 7 || !safe(page,i)) continue;
                float gap = staffs.get(n.staffIndex()).gap();
                if ((1 - n.positionInMeasure())*(bar.right()-bar.left())*w < .24f*gap) remove.set(i);
            }
        }
        if (labels != null && labels.length == g.length && top >= 0 && bottom < h
                && right >= 0 && right < w && bottom-top > 16*staffs.get(0).gap()) {
            int pillar = courtesyPillar(labels, g, w, right, top, bottom, staffs);
            if (pillar >= 0) for (int i=0; i<notes.size(); i++) {
                var n=notes.get(i);
                if (n.measureIndex()!=last || n.staffCount()!=count || !safe(page,i,true)) continue;
                float x=w*(bar.left()+n.positionInMeasure()*(bar.right()-bar.left()));
                float gap=staffs.get(n.staffIndex()).gap();
                if (x>=pillar && x<=pillar+3.5f*gap && (n.beamCount()>=2
                        || n.beamCount()==1 && n.positionInMeasure()>=.99f && n.staffStep()>=2 && n.staffStep()<=6
                        || x>=pillar+gap && n.beamCount()==0 && n.unbeamedDurationBeats()==1))
                    remove.set(i);
            }
        }
        if (!remove.isEmpty()) {
            var fixed = new ArrayList<ScoreNoteEvent>();
            var owners = new ArrayList<Integer>();
            for (int i = 0; i < notes.size(); i++) if (!remove.get(i)) {
                var n = notes.get(i);
                fixed.add(replace.get(i) ? n.withBeamDotsAndStem(0,1,-1,2) : n);
                owners.add(i);
            }
            page = page.withNotes(fixed,owners).withClockContextSource(page.clockContextSource().withoutUnownedNotes(remove));
        }
        return original != null && original.length == g.length ? sharedHalves(page, g, original, w, h, staffs) : page;
    }

    // A dynamic touching a downstem can resemble a flag. Require a
    // matching hollow head on both rasters and two independent parts
    // closing the same four-beat span at both attack positions.
    private static ScorePageInterpretation sharedHalves(ScorePageInterpretation page, byte[] g,
            byte[] original, int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        if (page.openingPickup() || page.meterChanges().isEmpty()
                || page.meterChanges().get(0).measureIndex() != 0
                || page.meterChanges().get(0).quarterBeats() != 4) return page;
        var bar = page.measures().get(0);
        if (bar.cadenceQuarterBeats() != 0) return page;
        float width = w * (bar.right() - bar.left());
        var notes = page.notes();
        ArrayList<ScoreNoteEvent> fixed = null;
        candidates: for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() != 0 || n.staffCount() != staffs.size() || n.stemDirection() != -1
                    || n.beamCount() != 1 || n.augmentationDots() > 1 || n.tupletDivisor() != 1
                    || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.crossStaffBeam()
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0 || ScoreNoteTiming.grace(n)
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || page.clockContextSource().ownsNote(i)) continue;
            float gap = staffs.get(n.staffIndex()).gap();
            ScoreNoteEvent release = null;
            for (var p : notes) {
                if (p == n || p.measureIndex() != 0 || p.staffIndex() != n.staffIndex()) continue;
                if (release != null || p.kind() != ScoreNoteEvent.Kind.PITCHED || p.crossStaffBeam()
                        || p.visualSize() != ScoreNoteEvent.VisualSize.FULL || p.beamCount() != 0 || p.augmentationDots() != 0
                        || p.leadingRestBeats() != 0 || p.followingRestBeats() != 0 || p.tupletDivisor() != 1
                        || p.tiedFromPrevious() || ScoreNoteTiming.grace(p)
                        || (p.positionInMeasure() - n.positionInMeasure()) * width < 2.5f * gap) continue candidates;
                release = p;
            }
            if (release == null || release.unbeamedDurationBeats() != 1 && release.unbeamedDurationBeats() != 2)
                continue;
            int dots = release.unbeamedDurationBeats() == 1 ? 1 : 0;
            int starts = 0, ends = 0, other = 0;
            for (var p : notes) {
                if (p.measureIndex() != 0 || p.staffIndex() == n.staffIndex()) continue;
                int bit = 1 << p.staffIndex();
                if (p.staffCount() != staffs.size() || p.kind() != ScoreNoteEvent.Kind.PITCHED
                        || p.visualSize() != ScoreNoteEvent.VisualSize.FULL || ScoreNoteTiming.grace(p)
                        || p.beamCount() != 0 || p.tupletDivisor() != 1
                        || p.leadingRestBeats() != 0 || p.followingRestBeats() != 0) other |= bit;
                else if (p.unbeamedDurationBeats() == 2 && p.augmentationDots() == dots
                        && Math.abs(p.positionInMeasure() - n.positionInMeasure()) * width <= .5f * gap) starts |= bit;
                else if (p.unbeamedDurationBeats() == release.unbeamedDurationBeats() && p.augmentationDots() == 0
                        && Math.abs(p.positionInMeasure() - release.positionInMeasure()) * width <= .5f * gap) ends |= bit;
                else other |= bit;
            }
            if (Integer.bitCount(starts & ends & ~other) < 2) continue;
            if (page.beamSource().noteOrigins().size() > i) {
                var anchor = page.beamSource().noteOrigins().get(i);
                if (anchor.isPresent()) for (var group : page.beamSource().groups())
                    for (var column : group.columns()) if (column.members().contains(anchor.get())) continue candidates;
            }
            int x = Math.round(w * bar.left() + width * n.positionInMeasure());
            int y = Math.round(n.pageY() * h);
            float row = y - ((n.staffStep() & 1) == 0 ? .65f * gap : 0);
            if (dots == 0 && n.augmentationDots() != 0
                    || EnsembleSilence.dot(g,w,h,x,row,gap) != (dots == 1)
                    || EnsembleSilence.dot(original,w,h,x,row,gap) != (dots == 1)) continue;
            int d = Math.round(.16f * gap), support = 0;
            for (int u = x-d; u <= x+d; u++) for (int v = y-d; v <= y+d; v++) {
                if (!open(g,w,h,u,v,gap) || !open(original,w,h,u,v,gap)) continue;
                if (++support < 3) continue;
                if (fixed == null) fixed = new ArrayList<>(notes);
                fixed.set(i,n.withBeamDotsAndStem(0,dots,-1,2));
                continue candidates;
            }
        }
        return fixed == null ? page : page.withNotes(fixed,
                java.util.stream.IntStream.range(0,notes.size()).boxed().toList())
                .withClockContextSource(page.clockContextSource());
    }

    private static boolean safe(ScorePageInterpretation page, int i) {
        return safe(page, i, false);
    }

    private static boolean safe(ScorePageInterpretation page, int i, boolean courtesy) {
        var n = page.notes().get(i);
        return !n.tiedFromPrevious() && n.boundaryTies() == 0 && (n.articulations() == 0
                || courtesy && n.articulations() == NoteOrnament.GRACE && n.beamCount() >= 2)
                && n.augmentationDots() == 0 && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && !page.clockContextSource().ownsNote(i);
    }

    static boolean open(byte[] g, int w, int h, int x, int y, float gap) {
        if (x < gap || x + gap >= w || y < gap || y + gap >= h) return false;
        for (int sign = -1; sign <= 1; sign += 2) {
            float s = sign * gap;
            int row = (y + Math.round(.25f*s))*w+x;
            if ((g[row - Math.round(.25f*s)] & 255) < 155 || (g[row + Math.round(.25f*s)] & 255) > 155) return false;
        }
        return true;
    }

    // The projected right edge can land on the courtesy digits just beyond a double rule.
    static int courtesyPillar(byte[] labels, byte[] gray, int w, int right, int top, int bottom,
            List<PlayingTechniqueDetector.Staff> staffs) {
        float gap = staffs.get(0).gap();
        int first=-1, previous=-1;
        for (int x=Math.max(0,right-Math.round(3*gap)); x<=Math.min(w-1,right+Math.round(gap)); x++) {
            int hits=0;
            for (int y=top; y<=bottom; y++) if ((gray[y*w+x]&255)<155) hits++;
            if (hits < .84f*(bottom-top)) continue;
            if (first<0 || x-first>gap) first=x;
            if (previous>=0 && x-previous>=2 && x-first>=.25f*gap && x-first<=gap) {
                int copies=0;
                for (var staff:staffs) {
                    int l=x+Math.round(.7f*staff.gap()), r=x+Math.round(2.7f*staff.gap());
                    int t=Math.round(staff.top()), b=Math.round(staff.bottom());
                    if (r>w || t<0 || b>=gray.length/w || t>=b) continue;
                    int above=0, below=0;
                    for (int row=t;row<=b;row++) for (int col=l;col<r;col++) {
                        if (labels[row*w+col]!=OmrMeasurePostProcessor.SYMBOL) continue;
                        if (row<(t+b)/2) above++; else below++;
                    }
                    if (Math.min(above,below)>=staff.gap()*staff.gap()) copies++;
                }
                if (copies>=3) return first;
            }
            previous=x;
        }
        return -1;
    }
}
