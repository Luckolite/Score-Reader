// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import io.github.luckolite.interpreter.MeterChangeDetector.Crop;

/** A filled area inside an inline numerator may be interpreted as a short stemmed note.
 * Require a readable second copy and matching digit ink away from staff rules. */
final class PairedNumeratorAlias {
    private PairedNumeratorAlias() {}

    static boolean candidate(ScoreNoteEvent n) {
        return n.measureIndex() > 0 && n.staffCount() == 2 && n.staffIndex() == 0
                && n.positionInMeasure() <= .05 && n.staffStep() >= 5 && n.staffStep() <= 7
                && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.beamCount() == 0
                && n.unbeamedDurationBeats() == 1 && n.augmentationDots() == 0
                && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && n.tupletDivisor() == 1 && n.articulations() == 0 && !n.tiedFromPrevious()
                && n.boundaryTies() == 0 && !n.crossStaffBeam() && n.leadingRestBeats() == 0;
    }

    static ScoreMeterChange recover(ScoreNoteEvent n, List<ScoreNoteEvent> notes,
            List<MeasureRegion> measures, List<Crop> crops, byte[] gray, int w, int h) {
        int bar = n.measureIndex();
        var region = measures.get(bar);
        if (region.top() >= measures.get(bar-1).bottom()) return null;
        float span = (region.right()-region.left())*w;
        float x = region.left()*w + span*n.positionInMeasure();
        float next = Float.MAX_VALUE;
        int hands = 0;
        for (var other : notes) {
            if (other == n || other.measureIndex() != bar) continue;
            if (other.staffCount() != 2) return null;
            hands |= 1 << other.staffIndex();
            next = Math.min(next, region.left()*w + span*other.positionInMeasure());
        }
        if (hands != 3) return null;
        for (var a : crops) {
            float gap = a.gap();
            float cx = (a.left()+a.right())*.5f;
            if (gap < 8 || gap > 32 || Math.abs(cx-x) > .85f*gap
                    || Math.abs(a.firstLine()+gap-n.pageY()*h) > .8f*gap
                    || a.right()-a.left() < 1.3f*gap || a.right()-a.left() > 2.3f*gap
                    || next-a.right() < gap || MeterChangeDetector.followingMeasure(a,w,h,measures) != bar)
                continue;
            for (var b : crops) {
                float dy = b.firstLine()-a.firstLine();
                if (dy < 6*gap || dy > 15*gap || Math.abs(b.gap()-gap) > .1f*gap
                        || b.left() > cx-.45f*gap || b.right() < cx+.45f*gap
                        || MeterChangeDetector.followingMeasure(b,w,h,measures) != bar) continue;
                int radius = Math.round(b.gap()*.88f);
                // A double bar can be joined to the lower digit. Trim from its outside edge.
                int center = Math.min(Math.round(cx), b.right()-radius);
                if (Math.abs(center-cx) > .4f*gap || center-radius < 0) continue;
                var bounded = new Crop(center-radius, b.top(), center+radius, b.bottom(), b.firstLine(), b.gap());
                var reading = MeterFontMatcher.readCrop(gray,w,h,bounded);
                if (!"6/4".equals(reading.text()) || Math.min(reading.topScore(),reading.bottomScore()) < .84f)
                    continue;
                if (sameDigits(gray,w,h,Math.round(cx),a.firstLine(),center,b.firstLine(),Math.round(gap)))
                    return new ScoreMeterChange(bar,6,4);
            }
        }
        return null;
    }

    static boolean sameDigits(byte[] gray,int w,int h,int x,int y,int bx,int by,int gap) {
        int radius = Math.round(gap*.75f);
        int shift = Math.round(gap*.18f);
        if (gap < 8 || x-radius < 0 || x+radius >= w || bx-radius-shift < 0 || bx+radius+shift >= w
                || y < 0 || y+4*gap >= h || by-shift < 0 || by+4*gap+shift >= h) return false;
        for (int digit=0;digit<2;digit++) {
            boolean match = false;
            for (int dx=-shift;dx<=shift && !match;dx++) for (int dy=-shift;dy<=shift;dy++) {
                int overlap=0, ink=0, total=0;
                for (int j=2*digit*gap;j<(2*digit+2)*gap;j++) {
                    if (j%gap < gap*.18f || j%gap > gap*.78f) continue;
                    for (int i=-radius;i<=radius;i++) {
                        boolean a=(gray[(y+j)*w+x+i]&255)<155;
                        boolean b=(gray[(by+j+dy)*w+bx+i+dx]&255)<155;
                        if (a && b) overlap++;
                        if (a) ink++;
                        if (b) ink++;
                        total++;
                    }
                }
                if (ink > total*.25 && ink < total*1.65 && overlap*2 >= ink*.86) {
                    match=true;
                    break;
                }
            }
            if (!match) return false;
        }
        return true;
    }
}
