// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Read repeated semibreve rests and aligned common time across an ensemble. */
final class EnsembleRestInk {
    private EnsembleRestInk() {}
    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] labels,
            byte[] gray, int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        if (gray == null || labels == null || gray.length != (long) w * h || labels.length != gray.length
                || staffs.size() < 4 || score.measures().isEmpty()) return score;
        var bar = score.measures().get(0);
        var lines = new ArrayList<PlayingTechniqueDetector.Staff>();
        for (var s : staffs)
            if (s.count() >= 4 && s.top() >= h * bar.top() && s.bottom() <= h * bar.bottom()
                    && s.gap() >= 10 && s.gap() <= 32) lines.add(s);
        if (lines.size() < 4) return score;
        int[] marks = new int[lines.size()];
        var image = new Raster(gray, w, h);
        int support = 0;
        int left = Math.round(bar.left() * w);
        for (int i = 0; i < lines.size(); i++) {
            var s = lines.get(i);
            marks[i] = image.header(left, Math.round((s.top()+s.bottom())*.5f), s.gap());
            if (marks[i] >= 0 && Math.abs(marks[i]-left) <= s.gap()) support++;
        }
        var rejects = new BitSet();
        var removedRests = new BitSet();
        var context = score.clockContextSource();
        for (int m = 0; m < score.measures().size(); m++) {
            var region = score.measures().get(m);
            if (region.left() < bar.left() || region.top() > bar.bottom() || region.bottom() < bar.top()) break;
            int[] blocks = new int[lines.size()];
            int repeated = 0;
            for (int i = 0; i < lines.size(); i++) {
                var s = lines.get(i);
                blocks[i] = image.whole(Math.round((region.left()+region.right())*.5f*w),
                        Math.round((s.top()+s.bottom())*.5f), s.gap());
                if (blocks[i] >= 0) repeated++;
            }
            if (repeated < 3) continue;
            for (int i = 0; i < lines.size(); i++) {
                var s = lines.get(i);
                float gap = s.gap(), middle = (s.top()+s.bottom())*.5f;
                int mark = marks[i], block = blocks[i];
                int peers = 0;
                for (int ref : blocks)
                    if (ref >= 0 && Math.abs(block-ref) <= 1.3f*gap) peers++;
                boolean header = m == 0 && support >= 4 && support * 2 >= lines.size()
                        && mark >= 0 && Math.abs(mark-left) <= gap;
                float origin = region.left()*w, span = (region.right()-region.left())*w;
                if (header) for (int j = 0; j < score.rests().size(); j++) {
                    var rest = score.rests().get(j);
                    if (rest.measureIndex() == 0 && rest.staffIndex() == s.index()
                            && rest.staffCount() == s.count() && rest.durationBeats() == .5
                            && Math.abs(origin + span*rest.positionInMeasure()-mark) <= 1.3f*gap
                            && Math.abs(rest.pageY()*h-middle) < 1.35f*gap
                            && !context.ownsRest(j, 0)) removedRests.set(j);
                }
                if (!header && (block < 0 || peers < 3)) continue;
                for (int j = 0; j < score.notes().size(); j++) {
                    var n = score.notes().get(j);
                    if (n.measureIndex() != m || n.staffIndex() != s.index() || n.staffCount() != s.count()
                            || n.beamCount() != 0 || n.tiedFromPrevious()) continue;
                    int x = Math.round(origin + span*n.positionInMeasure()), y = Math.round(n.pageY()*h);
                    boolean inSign = header && Math.abs(x-mark) < 1.3f*gap && n.staffStep() >= 2 && n.staffStep() <= 6;
                    boolean inRest = block >= 0 && peers >= 3 && n.stemDirection() == 0
                            && n.unbeamedDurationBeats() == 1 && Math.abs(x-block) < 4.5f*gap;
                    if (!inSign && !inRest) continue;
                    int area = 0, r = Math.round(gap*.65f);
                    for (int ty = Math.max(0,y-r); ty <= Math.min(h-1,y+r); ty++)
                        for (int tx = Math.max(0,x-r); tx <= Math.min(w-1,x+r); tx++)
                            if (labels[ty*w+tx] == OmrMeasurePostProcessor.NOTEHEAD) area++;
                    // For texture away from the block require very little semantic head support.
                    float threshold = inSign ? .95f : Math.abs(x-block) < 1.3f*gap ? .55f : .26f;
                    if (area < threshold*gap*gap && !context.ownsNote(j)) rejects.set(j);
                }
            }
        }
        if (rejects.isEmpty() && removedRests.isEmpty()) return score;
        if (!removedRests.isEmpty()) {
            var rests = new ArrayList<ScoreRestEvent>();
            for (int i = 0; i < score.rests().size(); i++)
                if (!removedRests.get(i)) rests.add(score.rests().get(i));
            score = score.withRests(rests);
        }
        if (!rejects.isEmpty()) {
            var notes = new ArrayList<ScoreNoteEvent>();
            var owners = new ArrayList<Integer>();
            for (int i = 0; i < score.notes().size(); i++) if (!rejects.get(i)) {
                notes.add(score.notes().get(i));
                owners.add(i);
            }
            score = score.withNotes(notes, owners);
        }
        return score.withClockContextSource(context.withoutUnownedNotes(rejects).withoutRestAliases(removedRests));
    }

    record Raster(byte[] g, int w, int h) {
        boolean ink(int x, int y) {
            return x >= 0 && x < w && y >= 0 && y < h && (g[y * w + x] & 255) < 165;
        }

        int header(int reference, int middle, float gap) {
            int r = Math.round(gap);
            if (reference < 2*r || reference+4*r >= w || middle < 3*r || middle+3*r >= h) return -1;
            for (int shift = -r; shift <= r; shift++) {
                int y = middle + shift;
                for (int x = reference - r/2; x <= reference + 2*r; x++) {
                    int u = y - r/2, l = y + r/2;
                    if (!ink(x-r/2,u) || !ink(x-r/2,l) || !ink(x+r/2,u)
                            || ink(x,l) || ink(x,u) || ink(x+r/2,l)) continue;
                    int hits = 0;
                    for (int i=-r/6; i<=r/6; i++)
                        if (ink(x-r/2,u+i) && ink(x-r/2,l+i)
                                && ink(x+r/2,u+i) && !ink(x,l+i) && !ink(x+r/2,l+i)) hits++;
                    if (hits >= .20f*r) return x;
                }
            }
            return -1;
        }

        int whole(int x0, int middle, float gap) {
            int r = Math.round(gap);
            if (x0 < 4*r || x0+4*r >= w || middle < 3*r || middle+3*r >= h) return -1;
            for (int y = middle - r - 3*r/4; y <= middle - r/4; y++) {
                for (int x = x0 - 2*r; x <= x0 + 2*r; x++) {
                    if (!ink(x,y+r/3) || !ink(x-r/2,y+r/3) || !ink(x+r/2,y+r/3)
                            || ink(x, y-r/2) || ink(x-r,y+r/3) || ink(x+r,y+r/3)) continue;
                    int solid = 0, empty = 0, line = 0;
                    for (int i = -r/2; i <= r/2; i++) {
                        if (ink(x+i,y+r/4) && ink(x+i,y+r/2)) solid++;
                        if (!ink(x+i,y-r/2) && !ink(x+i,y+3*r/4)) empty++;
                        if (ink(x+i-r,y) && ink(x+i+r,y)) line++;
                    }
                    if (solid >= .85f*r && empty >= .67f*r && line >= .65f*r) return x;
                }
            }
            return -1;
        }
    }
}
