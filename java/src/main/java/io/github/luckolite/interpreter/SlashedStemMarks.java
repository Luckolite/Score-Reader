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
        score = dottedThirds(score, ink, gray, w, h, staffs, printed);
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

    // A full-measure held note has no shaft for a tremolo slash. A
    // displaced second may share the left note's logical x coordinate.
    static ScorePageInterpretation markedWholeTones(ScorePageInterpretation score,
            byte[] raw, byte[] gray, int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs == null || staffs.isEmpty() || raw == null || gray == null || raw == gray
                || raw.length != (long) w*h || gray.length != raw.length
                || !score.tremoloSource().pairs().isEmpty()) return score;
        var notes = score.notes();
        ArrayList<ScoreNoteEvent> edits = null;
        for (int start = 0, end; start < notes.size(); start = end) {
            int m = notes.get(start).measureIndex();
            end = start + 1;
            while (end < notes.size() && notes.get(end).measureIndex() == m) end++;
            if (m < 0 || m >= score.measures().size() || end - start > 64) continue;
            int upper = -1;
            boolean adjacent = false;
            for (int i = start; i < end; i++) {
                var n = notes.get(i);
                if (!heldWhole(n)) continue;
                if (upper < 0 || notes.get(upper).pageY() > n.pageY()) upper = i;
            }
            if (upper < 0) continue;
            var top = notes.get(upper);
            var bar = score.measures().get(m);
            float span = (bar.right()-bar.left())*w;
            float x = bar.left()*w + top.positionInMeasure()*span, y = top.pageY()*h;
            float g = 0;
            for (var staff : staffs)
                if (staff.count() == 1 && staff.top() >= bar.top()*h && staff.bottom() <= bar.bottom()*h) {
                    if (g != 0) { g = 0; break; }
                    g = staff.gap();
                }
            if (!(g >= 9 && g <= 28)) continue;
            boolean conflict = false;
            for (int i = start; i < end; i++) {
                var n = notes.get(i);
                if (i == upper || !heldWhole(n)) continue;
                float dx = Math.abs(n.positionInMeasure()-top.positionInMeasure())*span;
                if (dx > .4f*g || Math.abs((n.pageY()-top.pageY())*h
                        - .5f*g*(top.staffStep()-n.staffStep())) > .32f*g) conflict = true;
                if (n.staffStep()+1 == top.staffStep() && dx < .2f*g) adjacent = true;
            }
            if (conflict) continue;
            float center = adjacent ? x+1.92f*g : x;
            if (!singleWholeStroke(gray, raw, w, h, center, y, g)) continue;
            if (edits == null) edits = new ArrayList<>(notes);
            for (int i = start; i < end; i++) {
                var n = notes.get(i);
                if (heldWhole(n))
                    edits.set(i, n.withArticulations(NoteOrnament.withTremolo(n.articulations(), 1)));
            }
        }
        return edits == null ? score : score.withRestTiming(edits, score.rests());
    }

    private static boolean heldWhole(ScoreNoteEvent n) {
        return n.unbeamedDurationBeats() == ScoreNoteEvent.DURATION_WHOLE && n.augmentationDots() == 1
                && n.beamCount() == 0 && n.stemDirection() == 0 && n.articulations() == 0 && plainThird(n);
    }

    static boolean singleWholeStroke(byte[] gray, byte[] raw, int w, int h, float x, float y, float gap) {
        if (gray == raw || gray == null || raw == null || gray.length != (long)w*h
                || gray.length != raw.length || !(gap >= 9 && gap <= 28)) return false;
        var a = risingStroke(gray, w, h, x, y-2.5f*gap, gap);
        var b = a == null ? null : risingStroke(raw, w, h, x, y-2.5f*gap, gap);
        return b != null && Math.abs(a.left+a.right-b.left-b.right) <= .28f*gap
                && Math.abs(a.top+a.bottom-b.top-b.bottom) <= .28f*gap;
    }

    // A single dense diagonal must rise across both sides of its center.
    static PrintedTempoInk risingStroke(byte[] plane, int w, int h, float x, float y, float gap) {
        PrintedTempoInk found = null;
        for (var c : PrintedTempoInk.scanCompleteComponents(plane,w,h,Math.round(x-1.4f*gap),
                Math.round(x+1.4f*gap),Math.round(y-1.45f*gap),Math.round(y+1.45f*gap))) {
            if (c.width() < 1.08f*gap || c.width() > 1.77f*gap || c.height() < .6f*gap
                    || c.height() > 1.09f*gap || Math.abs((c.left+c.right)*.5f-x) > gap*.38f
                    || Math.abs((c.top+c.bottom)*.5f-y) > .69f*gap
                    || c.area < .52f*c.width()*c.height()) continue;
            if (found != null) return null;
            // Thresholding a blurred tip moves the box center. Fit the
            // direction about the actual ink centroid instead.
            double xx = 0, xy = 0, sx = 0, sy = 0;
            int count = 0;
            for (int i = c.left; i <= c.right; i++) {
                double dx = i - (c.left+c.right)*.5;
                for (int j = c.top; j <= c.bottom; j++) if ((plane[j*w+i]&255) < 155) {
                    double dy = j-(c.top+c.bottom)*.5;
                    count++;
                    sx += dx;
                    sy += dy;
                    xx += dx*dx;
                    xy += dx*dy;
                }
            }
            xx -= sx*sx/count;
            xy -= sx*sy/count;
            if (xy < -.19*xx && xy > -.56*xx) found = c;
        }
        return found;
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

    // A slash can consume a note ordinal while a blurred third shares one
    // bounding box. Resolve the complete printed column before timing it.
    private static ScorePageInterpretation dottedThirds(ScorePageInterpretation score, byte[] raw, byte[] gray,
            int w, int h, List<PlayingTechniqueDetector.Staff> staffs,
            java.util.function.Consumer<SourceLocalAccidental.ProvedMark> printed) {
        if (staffs == null || staffs.isEmpty() || raw == null || gray == null || raw == gray
                || raw.length != (long) w * h || gray.length != raw.length || score.meterChanges().size() != 1
                || !score.tremoloSource().pairs().isEmpty()) return score;
        var meter = score.meterChanges().get(0);
        if (meter.measureIndex() != 0 || meter.denominator() != 8 || meter.numerator() < 6
                || meter.numerator() % 3 != 0) return score;
        var notes = score.notes();
        var rests = new ArrayList<>(score.rests());
        var taken = new BitSet();
        ArrayList<ScoreNoteEvent> edits = null;
        for (int first = 0, end; first < notes.size(); first = end) {
            int m = notes.get(first).measureIndex();
            end = first + 1;
            while (end < notes.size() && notes.get(end).measureIndex() == m) end++;
            if (end - first > 32 || end == first + 1) continue;
            if (m < 0 || m >= score.measures().size()) return score;
            var bar = score.measures().get(m);
            float span = (bar.right() - bar.left()) * w;
            var staff = staffs.stream().filter(t -> t.count() == 1 && t.top() >= bar.top() * h
                    && t.bottom() <= bar.bottom() * h).findFirst().orElse(null);
            if (staff == null || staff.gap() < 10 || staff.gap() > 30) continue;
            float g = staff.gap();
            boolean changed = false;
            for (int i = first; i < end; i++) {
                var a = notes.get(i);
                int dir = a.stemDirection();
                if (dir == 0 || taken.get(i) || !plainThird(a)) continue;
                for (int j = first; j < end; j++) {
                    if (i == j || taken.get(j)) continue;
                    var b = notes.get(j);
                    boolean alias = b.stemDirection() == 0 && b.beamCount() > 0;
                    if (!plainThird(b) || a.clefBottomDiatonic() != b.clefBottomDiatonic()
                            || Math.abs(a.positionInMeasure() - b.positionInMeasure()) * span > (alias ? .9f : .3f) * g
                            || (alias ? dir * (a.pageY()-b.pageY()) * h < 1.7f*g
                                    : b.stemDirection() != dir || a.staffStep() - b.staffStep() != 2)) continue;
                    int x = Math.round(bar.left() * w + a.positionInMeasure() * span);
                    int top = a.staffStep();
                    int y = Math.round(staff.bottom() - top * .5f * g);
                    if (Math.abs(a.pageY() * h - y) > .39f * g) continue;
                    int stroke = dottedStroke(gray, raw, w, h, x, y, g, top, dir);
                    if (stroke < 0 && alias) {
                        top += 2;
                        y = Math.round(staff.bottom() - top * .5f * g);
                        stroke = dottedStroke(gray, raw, w, h, x, y, g, top, dir);
                    }
                    if (stroke < 0 || alias && (Math.abs(stroke - b.pageY() * h) > .36f*g
                            || Math.abs((b.positionInMeasure() - a.positionInMeasure()) * span - dir * .55f*g) > .35f*g))
                        continue;
                    if (edits == null) edits = new ArrayList<>(notes);
                    int hi = a.staffStep() == top ? i : j, low = hi == i ? j : i;
                    for (int k : new int[]{hi, low}) {
                        int step = k == hi ? top : top - 2;
                        int row = Math.round(staff.bottom() - step * .5f * g);
                        int accidental = notes.get(k).writtenAccidental();
                        var revised = new ScoreNoteEvent(m, a.positionInMeasure(), step, 0, 1, row / (float) h,
                                false, 1, 0, accidental, 2).withClef(a.clefBottomDiatonic()).withStemDirection(dir)
                                .withArticulations(NoteOrnament.withTremolo(0, 1));
                        if (alias && k == j && accidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                                && sharp(raw,w,h,x-Math.round(1.59f*g),row,g)
                                && sharp(gray,w,h,x-Math.round(1.59f*g),row,g)) {
                            revised = revised.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_SHARP);
                            printed.accept(new SourceLocalAccidental.ProvedMark(revised,false));
                        }
                        changed = true;
                        edits.set(k, revised);
                        taken.set(k);
                    }
                    break;
                }
            }
            if (changed && meter.numerator()==12) opposed(edits,first,end,rests,bar,staff,gray,raw,w,h);
        }
        if (edits==null) return score;
        var replaced = new java.util.HashSet<Integer>();
        for (int i=0; i<notes.size(); i++) if (notes.get(i) != edits.get(i)) replaced.add(i);
        var context = score.clockContextSource().withoutNoteObservations(replaced);
        var updated = score.withRestTiming(edits, score.rests()).withClockContextSource(context);
        return rests.size()==score.rests().size() ? updated : updated.withRests(rests)
                .withClockContextSource(context.withRestCount(rests.size()));
    }

    private static boolean plainThird(ScoreNoteEvent n) {
        return n.staffCount() == 1 && !n.tiedFromPrevious() && n.boundaryTies() == 0 && !n.crossStaffBeam()
                && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.augmentationDots() <= 1 && n.tupletDivisor() == 1 && n.octaveShift() == 0
                && NoteOrnament.withTremolo(n.articulations(), 0) == 0 && NoteOrnament.tremoloBeams(n.articulations()) <= 1;
    }

    static int dottedStroke(byte[] gray, byte[] raw, int w, int h, int x, int y, float g, int top, int dir) {
        if (gray == null || raw == null || gray == raw || gray.length != (long)w*h || raw.length != gray.length
                || !(g >= 10 && g <= 30) || Math.abs(dir) != 1
                || x < 3*g || x + 3*g >= w || y < 5*g || y + 6*g >= h) return -1;
        int dots = y - ((top & 1) == 0 ? Math.round(.5f*g) : 0);
        boolean pair = false;
        for (int dx = Math.round(.98f*g); dx <= 1.52f*g; dx++) {
            int pad = Math.round(.43f*g);
            int count = 0;
            for (int k = 0; k < 2; k++) {
                int p = (dots + Math.round(k*g)) * w + x + dx;
                if ((gray[p]&255) < 140 && (raw[p]&255) < 150
                        && (raw[p+pad]&255) > 160 && (raw[p+pad*w]&255) > 150 && (raw[p-pad*w]&255) > 150)
                    count++;
            }
            if (count == 2) pair = true;
        }
        if (!pair) return -1;
        for (int k = 0; k < 2; k++) {
            boolean open = false;
            int row = y + Math.round(k*g);
            for (int dx = -Math.round(.26f*g); dx <= .26f*g && !open; dx++)
                for (int dy = -Math.round(.21f*g); dy <= .21f*g; dy++)
                    if (DottedHalfDyads.openHalf(gray, w, h, x+dx, row+dy, g)
                            && DottedHalfDyads.openHalf(raw, w, h, x+dx, row+dy, g)) {
                        open = true;
                        break;
                    }
            if (!open) return -1;
        }
        int anchor = dir > 0 ? y : y + Math.round(g);
        int wing = Math.round(.45f*g), offset = Math.round(.23f*g);
        for (int d = Math.round(.36f*g); d <= .8f*g; d++) {
            int axis = x + dir*d, matched = 0;
            for (int i = Math.round(.5f*g); i < 2.15f*g; i++) {
                int p = (anchor-dir*i)*w + axis;
                if ((gray[p]&255) < 165 && (raw[p]&255) < 185) matched++;
            }
            if (matched < 1.25f*g) continue;
            for (int i = Math.round(2*g); i <= 3.45f*g; i++) {
                int row = anchor - dir*i;
                int a = (row+offset)*w + axis-wing, b = (row-offset)*w + axis+wing;
                if ((gray[a]&255) < 130 && (gray[b]&255) < 130 && (raw[a]&255) < 145 && (raw[b]&255) < 145
                        && (raw[a-2*offset*w]&255) > 160 && (raw[b+2*offset*w]&255) > 160) return row;
            }
        }
        return -1;
    }

    // If both voices agree on the next attack, a missing upper rest must
    // close both clocks and have its own printed body between the attacks.
    static boolean upperPause(List<ScoreNoteEvent> notes, List<Integer> ids, List<ScoreRestEvent> rests,
            MeasureRegion box, PlayingTechniqueDetector.Staff row, byte[] gray, byte[] raw, int w, int h, int bar) {
        int opening = -1;
        float next = 1;
        boolean hold = false;
        for (int i : ids) {
            var n = notes.get(i);
            if (n.followingRestBeats() != 0 || n.stemDirection() == 0) return false;
            if (n.stemDirection() < 0) continue;
            if (n.positionInMeasure() < .2f) {
                if (opening >= 0 || n.unbeamedDurationBeats() != 1 || n.augmentationDots() != 1
                        || n.beamCount() != 0) return false;
                opening = i;
            } else {
                next = Math.min(next,n.positionInMeasure());
                if (n.unbeamedDurationBeats() == 2 && n.augmentationDots() == 1) hold = true;
            }
        }
        if (opening < 0 || !hold || next > .75f) return false;
        var before = notes.get(opening);
        var revised = before.withFollowingRest(1.5f);
        var test = new ArrayList<ScoreNoteEvent>();
        for (int i : ids) test.add(i == opening ? revised : notes.get(i));
        if (opposedOnset(revised,test) != 0) return false;
        boolean aligned = false;
        for (var n : test) if (n.stemDirection() < 0 && Math.abs(n.positionInMeasure()-next)<.025f
                && opposedOnset(n,test)==3) aligned = true;
        if (!aligned) return false;
        var found = opposedRests(gray,raw,w,h,box,row,bar,false,true);
        if (found.size()!=1) return false;
        var rest = found.get(0);
        if (rest.durationBeats()!=1.5 || rest.positionInMeasure() <= before.positionInMeasure()+.05f
                || rest.positionInMeasure() >= next-.05f) return false;
        rests.add(rest);
        notes.set(opening,revised);
        return true;
    }

    // A quarter-rest beside a second lower attack may carry its own dot.
    // Resolve complete rests only, inside the local measure and voice.
    static List<ScoreRestEvent> opposedRests(byte[] gray, byte[] raw, int w, int h, MeasureRegion bar,
            PlayingTechniqueDetector.Staff staff, int m, boolean below) {
        return opposedRests(gray,raw,w,h,bar,staff,m,below,false);
    }

    private static List<ScoreRestEvent> opposedRests(byte[] gray, byte[] raw, int w, int h, MeasureRegion bar,
            PlayingTechniqueDetector.Staff staff, int m, boolean below, boolean elevated) {
        float g = staff.gap(), start = bar.left()*w, span = (bar.right()-bar.left())*w;
        int first = Math.round(start), last = Math.round(start+span);
        int top = Math.round(below ? staff.bottom()-.75f*g : staff.top()-(elevated ? .75f : .35f)*g);
        int end = top + Math.round(3.35f*g);
        var found = new ArrayList<ScoreRestEvent>();
        if (first < 0 || last > w || top < 0 || end >= h || span <= 0) return found;
        int left = first, lo = end, hi = top;
        for (int x = first; x <= last; x++) {
            boolean ink = false;
            if (x < last) for (int y = top; y <= end; y++) {
                if ((gray[y*w+x]&255) >= 144) continue;
                lo = Math.min(lo, y);
                hi = Math.max(hi, y);
                ink = true;
            }
            if (ink) continue;
            if (x-left >= .77f*g && x-left < 1.46f*g && hi-lo >= 2*g && hi-lo <= 3*g
                    && lo > top && hi < end && quarter(gray, raw, w, left, x, lo, hi, g)) {
                float center = (left+x-1)*.5f, middle = (lo+hi)*.5f;
                boolean dot = false;
                for (int dx = Math.round(.96f*g); dx <= 1.4f*g && center+dx+.4f*g < last; dx++) {
                    int i = Math.round(middle-(elevated ? .43f : .29f)*g)*w+Math.round(center)+dx;
                    int pad = Math.round((elevated ? .47f : .37f)*g);
                    if ((gray[i]&255) < 134 && (raw[i]&255) < 155
                            && (gray[i-pad*w]&255) > 156 && (gray[i+pad*w]&255) > 156
                            && (gray[i-pad]&255) > 156 && (gray[i+pad]&255) > 156) dot = true;
                }
                found.add(new ScoreRestEvent(m,(center-start)/span,middle/h,(hi-lo+1f)/h,0,1,dot ? 1.5 : 1));
            }
            left=x+1;
            lo=end;
            hi=top;
        }
        return found;
    }

    private static boolean quarter(byte[] gray, byte[] raw, int w, int left, int right, int lo, int hi, float g) {
        int supported = 0;
        for (int y=lo; y<=hi; y++)
            for (int x=left; x<right; x++)
                if ((gray[y*w+x]&255)<144 && (raw[y*w+x]&255)<155) { supported++; break; }
        if (supported < .75f*(hi-lo)) return false;
        double[] centers = new double[hi-lo+1];
        for (int cut : new int[]{144, 130, 140, 125, 150}) {
            int from = -1, to = -1;
            for (int y=lo; y<=hi; y++) {
                int count=0,sum=0;
                for (int x=left; x<right; x++) if ((gray[y*w+x]&255) < cut) {
                    sum += x-left;
                    count++;
                }
                if (count > 0) {
                    if (from < 0) from = y-lo;
                    to = y-lo;
                }
                centers[y-lo] = sum/(double)count;
            }
            if (to-from >= 1.95f*g && CompoundClosingVoices.quarterTurns(
                    java.util.Arrays.copyOfRange(centers,from,to+1),g)) return true;
        }
        return false;
    }

    private static void opposed(List<ScoreNoteEvent> notes, int first, int end, List<ScoreRestEvent> rests,
            MeasureRegion bar, PlayingTechniqueDetector.Staff staff, byte[] gray, byte[] raw, int w, int h) {
        int m = notes.get(first).measureIndex();
        float g = staff.gap(), span = (bar.right()-bar.left())*w;
        for (int direction : new int[]{1,-1}) {
            var moving = new ArrayList<Integer>();
            int sustained = 0;
            for (int i=first; i<end; i++) {
                var n = notes.get(i);
                if (n.stemDirection()==direction && n.unbeamedDurationBeats()==2 && n.augmentationDots()==1
                        && NoteOrnament.tremoloBeams(n.articulations())==1) sustained++;
                else if (n.stemDirection()!=direction) moving.add(i);
            }
            if (sustained<2 || moving.isEmpty()) continue;
            var found = opposedRests(gray,raw,w,h,bar,staff,m,direction>0);
            if (direction>0 && moving.size()==2 && sustained==4 && found.size()==4) {
                boolean valid=true;
                for (int k=0;k<2;k++) {
                    var n=notes.get(moving.get(k));
                    int x=Math.round(bar.left()*w+n.positionInMeasure()*span), y=Math.round(n.pageY()*h);
                    float next=k==0 ? notes.get(moving.get(1)).positionInMeasure() : 1;
                    if (n.stemDirection()!=-1 || !plainThird(n) || n.augmentationDots()!=0
                            || found.get(2*k).durationBeats()!=1 || found.get(2*k+1).durationBeats()!=1.5
                            || found.get(2*k).positionInMeasure()<=n.positionInMeasure()
                            || found.get(2*k+1).positionInMeasure()>=next || !loop(gray,raw,w,h,x,y,g)) valid=false;
                }
                if (!valid) continue;
                for (int i:moving) notes.set(i,notes.get(i).withBeamAndStem(1,-1,0).withFollowingRest(2.5f));
            } else if (direction<0 && moving.size()==2 && found.size()==1 && found.get(0).durationBeats()==1.5) {
                int i=moving.get(0);
                var a=notes.get(i);
                var b=notes.get(moving.get(1));
                if (!plainThird(a) || a.stemDirection()!=0 || a.positionInMeasure()>.2f
                        || b.positionInMeasure()<.7f || b.augmentationDots()!=1 || b.unbeamedDurationBeats()!=1
                        || found.get(0).positionInMeasure()>=b.positionInMeasure()) continue;
                int x=Math.round(bar.left()*w+a.positionInMeasure()*span), y=Math.round(a.pageY()*h);
                if (!upperHold(gray,raw,w,h,x,y,g)) continue;
                var shared = new ArrayList<Integer>();
                for (int k=first;k<end;k++) {
                    var n=notes.get(k);
                    if (n.stemDirection()==-1 && n.beamCount()==1 && n.augmentationDots()==1
                            && Math.abs(n.positionInMeasure()-a.positionInMeasure())*span<.55f*g) shared.add(k);
                }
                if (shared.size()<2) continue;
                for (int k:shared) notes.set(k,notes.get(k).withoutAugmentationDots());
                notes.set(i,a.withBeamDotsAndStem(0,1,1,2).withFollowingRest(1.5f));
            } else continue;
            for (var f:found)
                if (rests.stream().noneMatch(t -> t.measureIndex()==m
                        && Math.abs(t.positionInMeasure()-f.positionInMeasure())*span<.42f*g
                        && Math.abs(t.pageY()-f.pageY())*h<.6f*g)) rests.add(f);
        }
    }

    private static boolean loop(byte[] gray, byte[] raw, int w, int h, int x, int y, float g) {
        if (x<g || x+g>=w || y<0 || y+4*g>=h) return false;
        int clear=0;
        for (int dy=Math.round(1.2f*g);dy<=2.1f*g;dy++) {
            int mid=(y+dy)*w+x-1;
            if ((raw[mid]&255)<160) continue;
            int left=0,right=0;
            for (int k=Math.round(.24f*g);k<.9f*g;k++) {
                if ((gray[mid-k]&255)<159) left++;
                if ((gray[mid+k]&255)<159) right++;
            }
            if (left>1 && right>1) clear++;
        }
        return clear>.36f*g;
    }

    private static boolean upperHold(byte[] gray, byte[] raw, int w, int h, int x, int y, float g) {
        if (x<2*g || x+2*g>=w || y<4*g || y+2*g>=h) return false;
        boolean open=false;
        for (int dx=-3;dx<=3;dx++) for (int dy=-2;dy<=2;dy++)
            if (DottedHalfDyads.openHalf(gray,w,h,x+dx,y+dy,g)
                    && DottedHalfDyads.openHalf(raw,w,h,x+dx,y+dy,g)) open=true;
        if (!open) return false;
        for (int dx=Math.round(.45f*g);dx<g;dx++) {
            int count=0;
            for (int dy=Math.round(.5f*g);dy<=2.5f*g;dy++)
                if ((gray[(y-dy)*w+x+dx]&255)<164) count++;
            if (count>=1.6f*g) return true;
        }
        return false;
    }

    // Two complete opposed voices determine their own pulse. Spacing
    // across the sustained chord cannot stretch the other voice's eighths.
    static double opposedOnset(ScoreNoteEvent target, List<ScoreNoteEvent> bar) {
        if (bar.size() < 5 || bar.size() > 32) return Double.NaN;
        boolean slash = false, rest = false;
        for (var n : bar) {
            if (n.stemDirection() == 0 || n.beamCount() > 1 || n.leadingRestBeats() != 0
                    || !plainThird(n)) return Double.NaN;
            if (n.unbeamedDurationBeats() == 2 && n.augmentationDots() == 1
                    && NoteOrnament.tremoloBeams(n.articulations()) == 1) slash = true;
            if (n.followingRestBeats() > 0) rest = true;
        }
        if (!slash || !rest) return Double.NaN;
        double result = Double.NaN;
        for (int dir : new int[]{-1, 1}) {
            float pos = -1;
            double onset = 0, length = 0;
            for (var n : bar) {
                if (n.stemDirection() != dir) continue;
                double advance = ScoreNoteTiming.writtenDurationBeats(n) + n.followingRestBeats();
                if (Math.abs(n.positionInMeasure()-pos) < .025f) {
                    if (advance != length) return Double.NaN;
                } else {
                    if (n.positionInMeasure() < pos || pos < 0 && n.positionInMeasure() > .2f)
                        return Double.NaN;
                    onset += length;
                    length = advance;
                    pos = n.positionInMeasure();
                }
                if (n == target) result = onset;
            }
            if (onset + length != 6) return Double.NaN;
        }
        return result;
    }
}
