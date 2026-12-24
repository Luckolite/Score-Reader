// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Resolve competing observations attached to the same stem. */
final class EnsembleBeamEnds {
    private EnsembleBeamEnds() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        int count = staffs.size();
        if (count < 3 || count > 8 || page.notes().size() > 1024 || page.measures().isEmpty()
                || g == null || w < 1 || h < 1 || g.length != (long) w*h) return page;
        for (int i = 0; i < count; i++) {
            var s = staffs.get(i);
            if (s.index() != i || s.count() != count || !(s.gap() >= 10 && s.gap() <= 26)) return page;
        }
        var remove = new BitSet();
        var fixed = new ArrayList<>(page.notes());
        var raster = new EnsembleRestInk.Raster(g,w,h);
        var notes = page.notes();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != count || n.tiedFromPrevious() || n.boundaryTies() != 0
                    || n.articulations() != 0 || n.augmentationDots() != 0 || page.clockContextSource().ownsNote(i)
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) continue;
            boolean hook = n.beamCount() == 2 && n.stemDirection() == 0;
            boolean split = n.stemDirection() == 1 && n.beamCount() == 0 && n.unbeamedDurationBeats() == 1;
            if (!hook && !split) continue;
            var bar = page.measures().get(n.measureIndex());
            float width = (bar.right()-bar.left())*w;
            int x = Math.round(bar.left()*w + n.positionInMeasure()*width);
            int y = Math.round(n.pageY()*h);
            float r = staffs.get(n.staffIndex()).gap();
            int anchor = -1;
            boolean dotted = false;
            float nearest = Float.MAX_VALUE;
            for (int j=0;j<notes.size();j++) {
                var p = notes.get(j);
                if (p.measureIndex()!=n.measureIndex() || p.staffIndex()!=n.staffIndex()
                        || p.stemDirection()!=1 || j==i) continue;
                float dx = (n.positionInMeasure()-p.positionInMeasure())*width;
                if (hook && dx>.3f*r && dx<nearest) {
                    nearest = dx;
                    dotted = p.beamCount()==1 && p.augmentationDots()==1 && dx>1.6f*r && dx<5*r;
                }
                if (Math.abs(dx)>.30f*r) continue;
                int step = n.staffStep()-p.staffStep();
                if (split && p.augmentationDots()==1 && p.unbeamedDurationBeats()==2 && step>=2)
                    dotted=true;
                if (page.clockContextSource().ownsNote(j) || p.tiedFromPrevious() || p.boundaryTies()!=0) continue;
                if (hook && step>=5 && step<=8 && p.beamCount()==1 && p.augmentationDots()==0) anchor=j;
                if (split && step==-2 && p.augmentationDots()==1 && p.unbeamedDurationBeats()==2
                        && p.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        && (n.pageY()-p.pageY())*h > .35f*r && (n.pageY()-p.pageY())*h < .82f*r) anchor=j;
            }
            if (anchor<0 || !dotted) continue;
            var p = notes.get(anchor);
            if (hook && thickBeam(raster,x,y,r)) {
                fixed.set(anchor,p.withBeamCount(2));
                remove.set(i);
            }
            if (split) {
                int mx = Math.round(bar.left()*w+(n.positionInMeasure()+p.positionInMeasure())*.5f*width);
                int my = Math.round((n.pageY()+p.pageY())*.5f*h);
                if (!counter(g,w,h,mx,my,r)) continue;
                fixed.set(anchor,p.withStaffStep(p.staffStep()-1));
                remove.set(i);
            }
        }
        if (remove.isEmpty()) return page;
        var owners = new ArrayList<Integer>();
        var result = new ArrayList<ScoreNoteEvent>();
        for (int i=0;i<notes.size();i++) if (!remove.get(i)) {
            result.add(fixed.get(i));
            owners.add(i);
        }
        return page.withNotes(result,owners).withClockContextSource(page.clockContextSource().withoutUnownedNotes(remove));
    }

    private static boolean counter(byte[] g, int w, int h, int x, int y, float gap) {
        int d = Math.round(gap*.17f);
        for (int v=y-d; v<=y+d; v++) {
            for (int u=x-d; u<=x+d; u++) {
                if (EnsembleMeterMargins.open(g,w,h,u,v,gap)) return true;
            }
        }
        return false;
    }

    private static boolean thickBeam(EnsembleRestInk.Raster a, int x, int y, float gap) {
        int left = Math.round(x-1.42f*gap), right = Math.round(x+.22f*gap);
        for (int v = Math.round(y-1.4f*gap); v<=y-.4f*gap; v++) {
            int hit = 0;
            for (int u=left;u<=right;u++) {
                if (a.ink(u,v) && a.ink(u,v+1) && a.ink(u,v+2) && a.ink(u,v+3)) hit++;
            }
            if (hit >= 1.54f*gap) return true;
        }
        return false;
    }
}
