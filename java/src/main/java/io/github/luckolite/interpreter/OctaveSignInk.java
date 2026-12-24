// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.stream.IntStream;

/** Check inconsistent accidentals against each printed sign independently. */
final class OctaveSignInk {
    private OctaveSignInk() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] g, int w, int h) {
        if (g == null || w < 2L*h || h < 100 || g.length != (long) w*h || score.notes().size() > 1024)
            return score;
        var notes = score.notes();
        ArrayList<ScoreNoteEvent> fixed = null;
        for (int i = 0; i < notes.size(); i++) {
            var upper = notes.get(i);
            if (!plain(upper)) continue;
            for (int j = Math.max(0, i-10); j < Math.min(i+11, notes.size()); j++) {
                var lower = notes.get(j);
                if (upper.staffStep()-lower.staffStep() != 7 || upper.staffIndex() != lower.staffIndex()
                        || upper.measureIndex() != lower.measureIndex() || !plain(lower)
                        || upper.clefBottomDiatonic() != lower.clefBottomDiatonic()
                        || upper.writtenAccidental() == lower.writtenAccidental()) continue;
                var bar = score.measures().get(upper.measureIndex());
                float span = (bar.right()-bar.left())*w;
                float gap = (lower.pageY()-upper.pageY())*h/3.5f;
                if (!(gap >= 12 && gap <= 32)
                        || Math.abs(upper.positionInMeasure()-lower.positionInMeasure())*span > .52f*gap) continue;
                int x = Math.round(bar.left()*w+upper.positionInMeasure()*span);
                int y = Math.round(upper.pageY()*h), z = Math.round(lower.pageY()*h);
                if (x < 3*gap || x+2*gap >= w || y < 2*gap || z+2*gap >= h) continue;
                int target, value;
                if (upper.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL
                        && lower.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FLAT
                        && paired(g,w,x,y,z,gap,false)) {
                    target = j;
                    value = ScoreNoteEvent.ACCIDENTAL_NATURAL;
                } else if (upper.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        && lower.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FLAT
                        && paired(g,w,x,y,z,gap,true)) {
                    target = i;
                    value = ScoreNoteEvent.ACCIDENTAL_FLAT;
                } else if (upper.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        && lower.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                        && upper.stemDirection() == 1 && lower.stemDirection() == 1
                        && upper.beamCount() == lower.beamCount() && upper.beamCount() > 0
                        && isolatedStem(g,w,x,z,gap)
                        && notes.stream().anyMatch(n -> n.measureIndex() == upper.measureIndex()
                            && n.staffIndex() == upper.staffIndex() && n.stemDirection() == -1
                            && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL
                            && n.staffStep() > lower.staffStep() && n.staffStep() < upper.staffStep()
                            && Math.abs(n.positionInMeasure()-upper.positionInMeasure())*span < gap)) {
                    target = j;
                    value = ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
                } else continue;
                if (fixed == null) fixed = new ArrayList<>(notes);
                fixed.set(target, notes.get(target).withWrittenAccidental(value));
            }
        }
        return fixed == null ? score : score.withNotes(fixed, IntStream.range(0, notes.size()).boxed().toList());
    }

    private static boolean plain(ScoreNoteEvent n) {
        return n.staffCount() == 2 && n.kind() == ScoreNoteEvent.Kind.PITCHED
                && n.visualSize() == ScoreNoteEvent.VisualSize.FULL && !n.tiedFromPrevious()
                && n.boundaryTies() == 0 && !n.crossStaffBeam() && n.octaveShift() == 0
                && !ScoreNoteTiming.grace(n);
    }

    private static boolean isolatedStem(byte[] g, int w, int x, int y, float gap) {
        // A single descending shaft has no sharp crossbars.
        int shortRows = 0;
        for (int j = -4; j <= 8; j++) {
            int row = Math.round(y+j*gap/10)*w;
            int count = 0;
            for (int i = -28; i <= -8; i++) if ((g[row+x+Math.round(i*gap/10)]&255) < 155) count++;
            if (count <= 3) shortRows++;
        }
        if (shortRows < 11) return false;
        for (int i = -24; i <= -9; i++)
            if (column(g,w,x+Math.round(i*gap/10),y,gap,-4,8,155) >= 11) return true;
        return false;
    }

    static boolean paired(byte[] g, int w, int x, int y, int z, float gap, boolean flat) {
        // The lower tip of a natural is often faint on a scan. Require one
        // complete glyph and a matching pair of transverse bars on the other.
        for (int a = Math.round(x-2.65f*gap); a < x-1.15f*gap; a++) {
            for (int i = -3; i <= 3; i++) {
                if (!mark(g,w,a,y+i,gap,flat,true)) continue;
                int reach = Math.round(gap*.33f);
                for (int b = a-reach; b <= a+reach; b++) for (int j = -3; j <= 3; j++)
                    if (mark(g,w,b,z+j,gap,flat,false)) return true;
            }
        }
        return false;
    }

    private static boolean mark(byte[] g, int w, int x, int y, float gap, boolean flat, boolean complete) {
        int a = Math.round(.4f*gap);
        if (flat) {
            int b = Math.round(.7f*gap);
            return column(g,w,x,y,gap,-11,6,160) >= 13 && column(g,w,x+b,y,gap,-4,1,170) >= 3
                    && column(g,w,x+a,y,gap,4,7,165) >= 1
                    && column(g,w,x+Math.round(.3f*gap),y,gap,-2,2,160) <= 3
                    && column(g,w,x+b,y,gap,5,10,160) <= 3
                    && column(g,w,x+Math.round(.6f*gap),y,gap,-12,-9,160) <= 2;
        }
        return column(g,w,x,y,gap,-12,-4,203) >= 6 && column(g,w,x+a,y,gap,-12,-8,190) <= 2
                && column(g,w,x+Math.round(.2f*gap),y,gap,-2,2,160) <= 3
                && (!complete || column(g,w,x+a,y,gap,8,12,205) >= 4)
                && bar(g,w,x,y,gap,-6) && bar(g,w,x,y,gap,4);
    }

    private static int column(byte[] g, int w, int x, int y, float gap, int from, int to, int threshold) {
        int count = 0;
        for (int i = from; i <= to; i++) if ((g[Math.round(y+i*gap/10)*w+x]&255) < threshold) count++;
        return count;
    }

    private static boolean bar(byte[] g, int w, int x, int y, float gap, int start) {
        for (int j = start; j <= start+2; j++) {
            int row = Math.round(y+j*gap/10)*w, count = 0;
            for (int i = 0; i <= 5; i++) if ((g[row+x+Math.round(i*gap/10)]&255) < 185) count++;
            if (count >= 5) return true;
        }
        return false;
    }
}
