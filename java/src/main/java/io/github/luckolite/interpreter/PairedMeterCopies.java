// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Compare the two printed meter signs before rejecting stemless opening heads. */
final class PairedMeterCopies {
    private PairedMeterCopies() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = page.notes();
        if (staffs.size() != 2 || notes.size() < 4 || notes.size() > 512 || page.openingPickup()
                || g == null || g.length != (long) w * h) return page;
        float s = staffs.get(0).gap();
        if (!(s >= 12 && s <= 32) || Math.abs(s-staffs.get(1).gap()) > .1f*s) return page;
        var bar = page.measures().get(0);
        float width = (bar.right()-bar.left())*w, left = bar.left()*w;
        var a = notes.get(0);
        if (a.unbeamedDurationBeats() == 4)
            return singleCounter(page, g, w, h, staffs, left, width, s);
        var b = notes.get(1);
        if (!candidate(a) || !candidate(b) || a.staffIndex() == b.staffIndex()
                || a.staffStep() != b.staffStep() || Math.abs(a.positionInMeasure()-b.positionInMeasure())*width > .4f*s
                || Math.max(a.positionInMeasure(), b.positionInMeasure())*width > 3.4f*s
                || page.clockContextSource().ownsNote(0) || page.clockContextSource().ownsNote(1)) return page;
        boolean common = a.staffStep() == 4;
        if (common && (!page.meterChanges().isEmpty() || a.boundaryTies() != 0 || b.boundaryTies() != 0))
            return page;
        if (!common && (a.augmentationDots() != 0 || b.augmentationDots() != 0)) return page;
        if (!common && (a.staffStep() != 1 || page.meterChanges().stream().noneMatch(m ->
                m.measureIndex() == 0 && m.denominator() == 4))) return page;
        int x = Math.round(left + a.positionInMeasure()*width);
        int y = Math.round(a.pageY()*h);
        int u = Math.round(left + b.positionInMeasure()*width);
        int v = Math.round(b.pageY()*h);
        // Compare the whole staff height, not only the blob classified as a head.
        int shift = common ? 0 : Math.round(1.5f*s);
        if (!copies(g, w, h, x, y-shift, u, v-shift, s, common)) return page;
        int hands = 0;
        for (int i = 2; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() != 0) continue;
            if (n.staffCount() != 2 || left + n.positionInMeasure()*width < Math.max(x,u)+2.5f*s) return page;
            if (n.stemDirection() != 0) hands |= 1 << n.staffIndex();
        }
        if (hands != 3) return page;
        var fixed = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (int i = 2; i < notes.size(); i++) {
            var n = notes.get(i);
            fixed.add(n);
            owners.add(i);
            // Faint scans can also lose two touching filled heads under the same downstem.
            if (!common || n.measureIndex() != 0 || n.staffIndex() != 0 || n.stemDirection() != -1
                    || n.beamCount() != 0 || n.unbeamedDurationBeats() != 1 || n.augmentationDots() != 0
                    || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.tupletDivisor() != 1
                    || n.octaveShift() != 0 || n.crossStaffBeam() || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.staffStep() <= 3 || n.positionInMeasure() > notes.get(2).positionInMeasure() + .4f*s/width)
                continue;
            int cx = Math.round(left + n.positionInMeasure()*width), cy = Math.round(n.pageY()*h);
            if (notes.stream().anyMatch(p -> p != n && p.staffIndex() == 0 && p.measureIndex() == 0
                    && Math.abs(p.positionInMeasure() - n.positionInMeasure())*width < .7f*s
                    && p.staffStep() <= n.staffStep())) continue;
            if (!stack(g, w, h, cx, cy, s)) continue;
            for (int j = 1; j <= 2; j++) {
                fixed.add(new ScoreNoteEvent(0, n.positionInMeasure(), n.staffStep()-2*j, 0, 2,
                        (cy+j*s)/h, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1)
                        .withClef(n.clefBottomDiatonic()).withStemDirection(-1));
                owners.add(-1);
            }
        }
        return page.withNotes(fixed, owners).withClockContextSource(page.clockContextSource().afterNoteInsertions(owners));
    }

    // An eight can contribute one hollow counter even when its copy on
    // the other staff is classified correctly. A long note by itself is
    // never enough: require a second complete sign and a clear entrance.
    private static ScorePageInterpretation singleCounter(ScorePageInterpretation page, byte[] gray,
            int w, int h, List<PlayingTechniqueDetector.Staff> lines, float left, float width, float gap) {
        var notes = page.notes();
        var n = notes.get(0);
        if (n.measureIndex() != 0 || n.staffCount() != 2 || n.staffStep() != 1 || n.stemDirection() != 0
                || n.augmentationDots() != 0 || n.tiedFromPrevious() || n.articulations() != 0
                || n.octaveShift() != 0 || n.boundaryTies() != 0 || n.beamCount() != 0
                || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || n.positionInMeasure() * width > 3 * gap || page.clockContextSource().ownsNote(0)
                || page.meterChanges().isEmpty()) return page;
        var meter = page.meterChanges().get(0);
        if (meter.measureIndex() != 0 || meter.denominator() != 8
                || n.unbeamedDurationBeats() <= meter.quarterBeats()) return page;
        int hands = 0;
        for (int i = 1; i < notes.size(); i++) {
            var other = notes.get(i);
            if (other.measureIndex() != 0) continue;
            if (other.staffCount() != 2 || (other.positionInMeasure() - n.positionInMeasure()) * width < 2 * gap)
                return page;
            if (other.stemDirection() != 0) hands |= 1 << other.staffIndex();
        }
        if (hands != 3) return page;
        int x = Math.round(left + n.positionInMeasure() * width);
        int y = Math.round(lines.get(0).bottom() - 2 * gap);
        int v = Math.round(lines.get(1).bottom() - 2 * lines.get(1).gap());
        float center = n.staffIndex() == 0 ? y : v;
        if (Math.abs(n.pageY() * h - center - 1.5f * gap) > .3f * gap
                || !copies(gray, w, h, x, y, x, v, gap, false)) return page;
        var keep = java.util.stream.IntStream.range(1, notes.size()).boxed().toList();
        return page.withNotes(notes.subList(1, notes.size()), keep)
                .withClockContextSource(page.clockContextSource().afterNoteInsertions(keep));
    }


    private static boolean candidate(ScoreNoteEvent n) {
        return n.measureIndex() == 0 && n.staffCount() == 2 && n.stemDirection() == 0 && n.beamCount() == 0
                && n.unbeamedDurationBeats() == 1 && n.augmentationDots() <= 1 && !n.tiedFromPrevious()
                && n.articulations() == 0 && n.octaveShift() == 0
                && (n.boundaryTies() & 12) == 0
                && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL;
    }

    static boolean copies(byte[] g, int w, int h, int x, int y, int u, int v, float gap, boolean common) {
        int r = Math.round(gap);
        if (Math.min(x,u) < 2*r || Math.max(x,u)+2*r >= w || Math.min(y,v) < 3*r || Math.max(y,v)+3*r >= h)
            return false;
        int size = (2*r+1)*(4*r+1);
        for (int dx = -r/3; dx <= r/3; dx++) for (int dy = -r/4; dy <= r/4; dy++) {
            int ink = 0, diff = 0;
            for (int j = -2*r; j <= 2*r && diff <= size*.135f; j++)
                for (int i = -r; i <= r; i++) {
                    boolean a = (g[(y+j)*w+x+i]&255) < 155;
                    boolean b = (g[(v+j+dy)*w+u+i+dx]&255) < 155;
                    if (a) ink++;
                    if (a != b) diff++;
                }
            if (diff <= size*.135f && ink >= size*(common ? .23f : .39f)
                    && ink < size*(common ? .42f : .7f)) return true;
        }
        return false;
    }

    static boolean stack(byte[] g, int w, int h, int x, int y, float s) {
        if (x < 2*s || x+2*s >= w || y < 0 || y+4*s >= h) return false;
        for (int j = 1; j <= 2; j++) {
            int ink = 0;
            for (int dy = -3; dy <= 3; dy++) for (int dx = -4; dx <= 4; dx++) {
                int row = y + Math.round((j + .1f*dy)*s);
                if ((g[row*w + x + Math.round(.1f*dx*s)]&255) < 155) ink++;
            }
            if (ink < 52) return false;
        }
        for (int offset = Math.round(.36f*s); offset <= .8f*s; offset++) {
            int ink = 0;
            for (int j = 0; j < 35; j++) {
                int p = (y+Math.round(j*.1f*s))*w+x-offset;
                if ((g[p]&255)<155 || (g[p+1]&255)<155) ink++;
            }
            if (ink >= 31) return true;
        }
        return false;
    }
}
