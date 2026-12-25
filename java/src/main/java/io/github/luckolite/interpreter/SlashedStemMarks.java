// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Short strokes anchored to a single stem may be segmented as a second head.
 * Resolve them only with repeated independent examples and a complete bar. */
final class SlashedStemMarks {
    private SlashedStemMarks() {}
    private record Mark(int x, int y, int end, int direction, int strokes) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] ink, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        return apply(score,ink,w,h,staffs,null,null,mark -> {});
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] ink, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs, byte[] labels, byte[] gray,
            java.util.function.Consumer<SourceLocalAccidental.ProvedMark> printed) {
        var src = score.clockContextSource();
        var ns = score.notes();
        if (staffs == null || staffs.size() != 1 || staffs.get(0).count() != 1 || ink == null
                || src.noteCount() != ns.size() || !score.tremoloSource().pairs().isEmpty()
                || ns.size() < 4 || ns.size() > 128 || score.meterChanges().size() != 1
                || score.meterChanges().get(0).measureIndex() != 0
                || score.meterChanges().get(0).quarterBeats() != 2) return score;
        float g = staffs.get(0).gap();
        if (g < 10 || h > 22*g) return score;
        var pinned = new BitSet();
        var beams = score.beamSource().resolve();
        for (var group : beams.groups())
            for (var column : group.columns()) column.owners().forEach(pinned::set);
        for (var column : beams.detachedColumns()) column.owners().forEach(pinned::set);
        var edits = new ArrayList<>(ns);
        var hidden = new BitSet();
        int[] xs = new int[ns.size()], ys = new int[ns.size()];
        var marks = new Mark[ns.size()];
        var signs = new BitSet();
        for (int i = 0; i < ns.size(); i++) {
            var n = ns.get(i);
            if (n.measureIndex() < 0 || n.measureIndex() >= score.measures().size()) return score;
            var b = score.measures().get(n.measureIndex());
            int x = xs[i] = Math.round((b.left() + n.positionInMeasure() * (b.right() - b.left())) * w);
            int y = ys[i] = Math.round(n.pageY() * h);
            if (n.staffCount() != 1 || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam()
                    || n.tupletDivisor() != 1 || n.augmentationDots() != 0 || n.leadingRestBeats() != 0
                    || n.followingRestBeats() != 0 || n.tiedFromPrevious() || n.boundaryTies() != 0
                    || n.articulations() != NoteOrnament.withTremolo(0,NoteOrnament.tremoloBeams(n.articulations()))
                    || src.ownsNote(i) || score.slurSource().noteOrigins().get(i).isPresent()) pinned.set(i);
            if (pinned.get(i) || x < 2*g || x+2*g >= w || y < g || y+g >= h) continue;
            marks[i] = read(ink,w,h,x,y,g,n.unbeamedDurationBeats() == 2);
        }
        // A small head on an altered pitch can instead be the two crossbars
        // of a sharp. Require a second printed witness and both vertical spines.
        var targets = new int[ns.size()];
        for (int i=0; i+1<ns.size(); i++) {
            var n = ns.get(i);
            if (pinned.get(i) || marks[i] != null || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || n.articulations() != 0 || xs[i] < g || xs[i]+g >= w
                    || !sharp(ink,w,h,xs[i],ys[i],g)) continue;
            int j = i+1;
            if (j+1 < ns.size() && marks[j+1] != null && touches(marks[j+1],xs[j],ys[j],g)) j++;
            var target = ns.get(j);
            if (!src.ownsNote(j) && target.measureIndex() == n.measureIndex() && target.staffStep() == n.staffStep()
                    && target.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && xs[j]-xs[i] >= 1.4f*g && xs[j]-xs[i] <= 2.5f*g
                    && Math.abs(ys[j]-ys[i]) <= .31f*g) {
                signs.set(i);
                targets[i] = j;
            }
        }
        if (signs.cardinality() >= 2)
            for (int i = signs.nextSetBit(0); i >= 0; i = signs.nextSetBit(i+1)) {
                hidden.set(i);
                edits.set(targets[i],ns.get(targets[i]).withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_SHARP));
            }
        int done = 0;
        var remove = new BitSet();
        for (int a = 0, b; a < ns.size(); a = b) {
            int m = ns.get(a).measureIndex();
            b = a+1;
            while (b < ns.size() && ns.get(b).measureIndex() == m) b++;
            if (b-a < 2 || b-a > 7 || score.rests().stream().anyMatch(r -> r.measureIndex() == m)) continue;
            int span = 0;
            var aliases = new BitSet();
            for (int i = a; i < b; i++) {
                if (hidden.get(i)) continue;
                if (marks[i] != null) {
                    span += marks[i].strokes == 1 ? 2 : 1;
                } else if (!pinned.get(i) && ns.get(i).articulations() == 0
                        && ns.get(i).unbeamedDurationBeats() < 2
                        && ns.get(i).writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
                    for (int j = a; j < b; j++)
                        if (marks[j] != null && touches(marks[j],xs[i],ys[i],g)) aliases.set(i);
                    if (!aliases.get(i)) { span = -100; break; }
                } else { span = -100; break; }
            }
            if (span != 2 || aliases.isEmpty()) continue;
            done++;
            remove.or(aliases);
            for (int i = a; i < b; i++) {
                var mark = marks[i];
                if (mark == null) continue;
                var n = edits.get(i);
                edits.set(i,n.withBeamAndStem(0,mark.direction,mark.strokes == 1 ? 2 : 1)
                        .withArticulations(NoteOrnament.withTremolo(n.articulations(),mark.strokes)));
            }
        }
        if (done < 2) return score;
        // The source owns just the first accidental. Carry its pitch only
        // through later unmarked attacks on that line within the same bar.
        for (int i = hidden.nextSetBit(0); i >= 0; i = hidden.nextSetBit(i+1)) {
            int owner = targets[i];
            var n = edits.get(owner);
            printed.accept(new SourceLocalAccidental.ProvedMark(n,false));
            if (labels == null || gray == null) continue;
            int previous = xs[owner];
            for (int j = owner + 1; j < ns.size(); j++) {
                if (remove.get(j) || hidden.get(j)) continue;
                var next = edits.get(j);
                if (next.measureIndex() != n.measureIndex() || next.staffCount() != 1
                        || next.clefBottomDiatonic() != n.clefBottomDiatonic() || xs[j] <= previous) break;
                if (next.staffStep() == n.staffStep()) {
                    if (next.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                            || Math.abs(ys[j]-ys[owner]) > .35f*g || src.ownsNote(j)
                            || !PrintedAccidentalSpineRecovery.unmarkedRepeat(labels,ink,gray,w,h,
                                    previous,xs[j],ys[j],g)) break;
                    edits.set(j,next.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_SHARP));
                }
                previous = xs[j];
            }
        }
        hidden.or(remove);
        var owners = new ArrayList<Integer>();
        var changed = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < ns.size(); i++) if (!hidden.get(i)) {
            owners.add(i);
            changed.add(edits.get(i));
        }
        return score.withNotes(changed,owners).withClockContextSource(src.withoutUnownedNotes(hidden));
    }

    private static boolean touches(Mark mark, int x, int y, float g) {
        if (Math.abs(x-mark.x) > 1.14f*g) return false;
        float projected = y + .42f*(x-mark.x);
        return Math.min(Math.abs(projected-mark.y),Math.abs(projected-mark.end)) < .48f*g;
    }

    // The head selects a side of the stem. Test oblique bands across that
    // shaft, requiring an independent hollow counter for a longer value.
    private static Mark read(byte[] ink, int w, int h, int x, int y, float g, boolean open) {
        int d = Math.round(.19f*g), dark = 0;
        for (int j = y-d; j <= y+d; j++)
            for (int k = x-d; k <= x+d; k++) if ((ink[j*w+k]&255) < 135) dark++;
        float solid = dark / (float)((2*d+1)*(2*d+1));
        if (open ? solid > .15f : solid < .83f) return null;
        if (open) {
            for (int side : new int[]{-1,1}) {
                int wall = 0;
                for (int j = -2*d; j <= 2*d; j++)
                    for (int k = 2*d; k <= 4*d; k++)
                        if ((ink[(y+j)*w+x+side*k]&255)<130) wall++;
                if (wall < .1f*g*g) return null;
            }
        }
        Mark found = null;
        for (int direction : new int[]{-1,1}) {
            int axis = x + Math.round((open ? .6f : -.48f)*g*direction);
            int first=0, second=0, start=0;
            for (int i=Math.round(g); i<=3.3f*g; i++) {
                if (i < 3.15f*g && stripe(ink,w,h,axis,y+direction*i,Math.round(.75f*g))) {
                    if (start == 0) start=i;
                } else if (start > 0) {
                    if (i-start > .6f*g || second != 0) return null;
                    if (i-start > .20f*g) {
                        if (first == 0) first=(i+start)/2;
                        else second=(i+start)/2;
                    }
                    start=0;
                }
            }
            if (first < 1.2f*g || first > 2.55f*g || open != (second == 0)
                    || !open && (second-first < .53f*g || second-first > 1.03f*g)) continue;
            int hits=0;
            for (int j=0; j<first; j++) {
                int row = y+direction*j;
                if (row < 0 || row >= h) return null;
                for (int k=axis-d; k<=axis+d; k++)
                    if ((ink[row*w+k]&255)<170) { hits++; break; }
            }
            if (hits < .9f*first || !isolated(ink,w,h,axis,y+direction*first,g,open)) continue;
            if (found != null) return null;
            found = new Mark(axis,y+direction*first,y+direction*(open?first:second),-direction,open?1:2);
        }
        return found;
    }

    // Reject a bridge continuing toward the next stem, even if interrupted by a staff line.
    private static boolean isolated(byte[] ink, int w, int h, int x, int y, float g, boolean open) {
        int start = Math.round((open ? 1.55f : 1.1f)*g);
        int end = start+Math.round(.31f*g), pad = Math.round(.21f*g);
        if (x < end || x+end >= w || y < g+pad || y+g+pad >= h) return false;
        for (int side : new int[]{-1,1}) {
            int full = 0;
            for (int i=start; i<=end; i++) {
                int mid = y-Math.round(.42f*side*i), inked=0;
                for (int j=mid-pad; j<=mid+pad; j++) if ((ink[j*w+x+i*side]&255)<136) inked++;
                if (inked > pad) full++;
            }
            if (full > (end-start+1)/3) return false;
        }
        return true;
    }

    private static boolean stripe(byte[] ink, int w, int h, int x, int y, int pad) {
        if (y < pad || y+pad >= h) return false;
        int count=0;
        for (int j=-pad; j<=pad; j++)
            if ((ink[(y-Math.round(.42f*j))*w+x+j]&255)<136) count++;
        return count > .8f*(2*pad+1);
    }

    private static boolean sharp(byte[] ink, int w, int h, int x, int y, float g) {
        if (y < 1.3f*g || y+1.3f*g >= h) return false;
        int bands=0, length=0;
        for (int i=-Math.round(.81f*g); i<=.85f*g; i++) {
            if (stripe(ink,w,h,x,y+i,Math.round(.43f*g))) length++;
            else {
                if (length > .18f*g) bands++;
                length=0;
            }
        }
        if (bands != 2) return false;
        for (int sign : new int[]{-1,1}) {
            int witnessed=0;
            for (int dy=Math.round(.73f*g); dy<=1.2f*g; dy++) {
                int start = -1, last = -1;
                for (int j=-Math.round(.6f*g); j<=.6f*g; j++)
                    if ((ink[(y+sign*dy)*w+x+j]&255)<170) {
                        if (start < 0) start=x+j;
                        last=x+j;
                    }
                if (last-start > .32f*g && last-start < .85f*g) witnessed++;
            }
            if (witnessed < .22f*g) return false;
        }
        return true;
    }
}
