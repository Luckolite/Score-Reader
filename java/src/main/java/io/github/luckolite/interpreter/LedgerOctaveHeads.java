// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** A stem extending below the first head can lead to a second head on short ledger rules. */
final class LedgerOctaveHeads {
    private LedgerOctaveHeads() {}

    static boolean joinedLedger(byte[] gray, byte[] raw, int width, int height, float gap,
            int x, int y, int otherX, int otherY, int step) {
        if (gray == null || raw == null || raw == gray || gray.length != (long) width * height
                || gray.length != raw.length || !(gap >= 11 && gap <= 30)
                || Math.abs(x - otherX) > .25f * gap || step != 14 && step != -4
                || Math.abs((otherY - y) / gap - (step == 14 ? 3.5f : -3.5f)) > .25f
                || x < gap * 1.6f || x >= width - gap * 1.6f
                || Math.min(y, otherY) < gap || Math.max(y, otherY) >= height - gap) return false;
        for (byte[] ink : List.of(gray, raw)) {
            if (!FilledSparseBeamHead.matches(ink, width, height, x, y, gap)
                    || !FilledSparseBeamHead.matches(ink, width, height, otherX, otherY, gap)) return false;
            int count = step == 14 ? 2 : 1;
            for (int r = 1; r <= count; r++) {
                int target = Math.round(y + (step == 14 ? r : -r) * gap);
                if (!shortRule(ink, width, x, target, gap)) return false;
            }
        }
        int top = Math.min(y, otherY), bottom = Math.max(y, otherY);
        for (int offset = Math.round(.35f * gap); offset <= .72f * gap; offset++) {
            for (int side : new int[]{-1, 1}) {
                int shaft = x + side * offset;
                int interruptions = 0;
                for (int row = top; row <= bottom; row++) {
                    int p = row * width + shaft;
                    if ((gray[p] & 255) > 220 || (raw[p] & 255) > 220) interruptions++;
                }
                if (interruptions <= .18f * gap) return true;
            }
        }
        return false;
    }

    private static boolean shortRule(byte[] ink, int width, int x, int y, float gap) {
        int reach = Math.round(.6f * gap), radius = Math.round(.27f * gap);
        int outer = Math.round(1.24f * gap);
        for (int row = y - radius; row <= y + radius; row++) {
            int p = row * width + x;
            int left = 0, right = 0;
            for (int k = 1; k <= reach; k++) {
                if ((ink[p - k] & 255) <= 220) left++;
                if ((ink[p + k] & 255) <= 220) right++;
            }
            if (Math.min(left, right) >= .8f * reach
                    && (ink[p - outer] & 255) > 225 && (ink[p + outer] & 255) > 225) return true;
        }
        return false;
    }


    // A small isolated eight below a held bass note lowers its pitch.
    // A stemless fragment above it is removable only under a visible arch.
    private static ScorePageInterpretation bassFigure(ScorePageInterpretation page, byte[] g, int w, int h,
            float gap) {
        if (!(gap >= 12 && gap <= 30)) return page;
        var notes = page.notes();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != 2 || n.staffIndex() != 1 || n.staffStep() > -4 || n.octaveShift() != 0
                    || n.stemDirection() != 1 || n.beamCount() != 0 || n.unbeamedDurationBeats() != 2
                    || n.augmentationDots() != 0 || n.tupletDivisor() != 1 || n.crossStaffBeam()
                    || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.harmonicSemitones() != 0
                    || page.clockContextSource().ownsNote(i)) continue;
            var bar = page.measures().get(n.measureIndex());
            float span = (bar.right()-bar.left())*w;
            int x = Math.round(bar.left()*w+n.positionInMeasure()*span), y = Math.round(n.pageY()*h);
            int alias = -1, count = 0;
            for (int j = 0; j < notes.size(); j++) {
                var a = notes.get(j);
                if (j == i || a.measureIndex() != n.measureIndex() || a.staffIndex() != 1) continue;
                count++;
                if (a.stemDirection() == 0 && a.beamCount() >= 2 && !a.tiedFromPrevious()
                        && a.articulations() == 0 && !page.clockContextSource().ownsNote(j)
                        && Math.abs(a.positionInMeasure()-n.positionInMeasure())*span < .8f*gap
                        && arch(g, w, h, Math.round(bar.left()*w+a.positionInMeasure()*span),
                                Math.round(a.pageY()*h), gap)) alias = j;
            }
            if (count != 1 || alias < 0) continue;
            int[] digit = BassOctaveDigit.boundsAbove(g,w,h,Math.round(x-gap),Math.round(x+gap),y+2.4f*gap,gap);
            if (digit == null || Math.abs(digit[0]+digit[2]*.5f-x) > .4f*gap || digit[1]-y < gap) continue;
            var out = new ArrayList<>(notes);
            var owners = new ArrayList<Integer>();
            for (int k = 0; k < notes.size(); k++) if (k != alias) owners.add(k);
            out.set(i, n.withOctaveShift(-1));
            out.remove(alias);
            var drop = new java.util.BitSet();
            drop.set(alias);
            return page.withNotes(out, owners)
                    .withClockContextSource(page.clockContextSource().withoutUnownedNotes(drop));
        }
        return page;
    }

    private static boolean arch(byte[] g, int w, int h, int x, int y, float gap) {
        if (x < 2*gap || x+2*gap >= w || y < 2*gap || y >= h || (g[y*w+x]&255) > 155) return false;
        for (int side : new int[]{-1, 1}) {
            int hits = 0;
            for (int j = 0; j <= 10; j++) {
                double t = j*Math.PI/20;
                int u = Math.round(x+side*(float)Math.sin(t)*gap);
                int v = Math.round(y-(float)Math.cos(t)*gap);
                int d = Math.round((u-x)*.56f);
                if ((g[v*w+u]&255) < 160 && (g[Math.round(y+(v-y)*.56f)*w+x+d]&255) > 175) hits++;
            }
            if (hits < 7) return false;
        }
        return true;
    }

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = page.notes();
        if (staffs.size() != 2 || notes.size() > 512 || g == null || g.length != (long) w * h) return page;
        page = bassFigure(page, g, w, h, staffs.get(1).gap());
        page = lowEntry(page, g, w, h, staffs.get(1));
        page = sharedOctave(page, g, w, h, staffs.get(0).gap());
        notes = page.notes();
        float s = staffs.get(1).gap();
        if (!(s >= 12 && s <= 34)) return page;
        ArrayList<ScoreNoteEvent> fixed = null;
        ArrayList<Integer> owners = null;
        int offset = 0;
        var corrected = new java.util.HashSet<Integer>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            boolean signed = n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                    || n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL;
            boolean lowFlag = !signed && n.staffStep() <= -2 && n.beamCount() == 1
                    && n.stemDirection() == 1 && n.articulations() == 0 && n.unbeamedDurationBeats() == 0;
            if (signed && (n.staffStep() > 0 || n.stemDirection() != 1 || n.articulations() != 0
                    || page.clockContextSource().ownsNote(i))) continue;
            if (n.staffCount() != 2 || n.staffIndex() != 1 || n.staffStep() > 4 || n.staffStep() < -4
                    || n.harmonicSemitones() != 0 || n.openStringTouch() != null
                    || (n.beamCount() != 0 && !lowFlag && !(signed && n.beamCount() == 1))
                    || n.stemDirection() < 0 || n.augmentationDots() != 0
                    || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.octaveShift() != 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || (!signed && n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) || n.crossStaffBeam()
                    || n.tupletDivisor() != 1
                    || (n.beamCount() == 0 && n.unbeamedDurationBeats() != 1 && n.unbeamedDurationBeats() != 2
                        && n.unbeamedDurationBeats() != 4)) continue;
            var bar = page.measures().get(n.measureIndex());
            float span = (bar.right() - bar.left())*w;
            int x = Math.round(bar.left()*w + n.positionInMeasure()*span);
            int y = Math.round(n.pageY()*h);
            int lower = -1;
            boolean conflict = false;
            for (int j = 0; j < notes.size(); j++) {
                var p = notes.get(j);
                if (j == i || p.measureIndex() != n.measureIndex() || p.staffIndex() != 1
                        || Math.abs(n.positionInMeasure()-p.positionInMeasure())*span > .85f*s) continue;
                if (signed || lower >= 0 || p.staffCount() != 2 || p.kind() != ScoreNoteEvent.Kind.PITCHED
                        || p.visualSize() != ScoreNoteEvent.VisualSize.FULL || p.octaveShift() != 0
                        || p.tupletDivisor() != 1 || p.crossStaffBeam() || Math.abs(p.staffStep() - n.staffStep() + 7) != 1
                        || p.staffStep() % 2 == 0 || p.stemDirection() != 1 || p.tiedFromPrevious()
                        || p.boundaryTies() != 0 || p.beamCount() != 0 || p.unbeamedDurationBeats() != 2
                        || p.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || Math.abs((p.pageY()-n.pageY())*h/s - 3.5f) > .35f) {
                    conflict = true;
                    break;
                }
                lower = j;
            }
            if (conflict || (lower < 0 && (n.stemDirection() == 0 || n.unbeamedDurationBeats() == 4))) continue;
            int target = n.staffStep() - 7;
            if (lowFlag && (lower >= 0 || page.clockContextSource().ownsNote(i)
                    || !doubleFlag(g,w,h,x,y,s))) continue;
            int cy = lowFlag ? flaggedOctave(g, w, h, x, y, s, target)
                    : detect(g, w, h, x, y, s, target, n.beamCount() == 0 && n.unbeamedDurationBeats() != 1, signed);
            if (cy < 0 && lower < 0) {
                cy = upperHalf(notes, n, g, w, h, x, y, staffs.get(1));
                target = n.staffStep() + 7;
            }
            if (cy < 0) continue;
            if (signed) {
                if (x < 3*s || y < s) continue;
                boolean sharp = n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_SHARP;
                int a = sign(g, w, x, y, s, sharp), b = sign(g, w, x, cy, s, sharp);
                if (a < 0 || b < 0 || Math.abs(a-b) > .65f * s) continue;
            }
            if (lower >= 0 && Math.abs(notes.get(lower).pageY() * h - cy) > .2f * s) continue;
            if (fixed == null) {
                fixed = new ArrayList<>(notes);
                owners = new ArrayList<>(notes.size());
                for (int j = 0; j < notes.size(); j++) owners.add(j);
            }
            if (lower >= 0) {
                int index = owners.indexOf(lower);
                var partner = notes.get(lower);
                fixed.set(index, partner.withStaffStep(target));
                fixed.set(i + offset, n.withBeamDotsAndStem(0, partner.augmentationDots(), 1, 2));
            } else {
                var partner = new ScoreNoteEvent(n.measureIndex(), n.positionInMeasure(), target,
                        1, 2, (float)cy/h, false, 0, n.beamCount(), n.writtenAccidental(),
                        n.unbeamedDurationBeats()).withClef(n.clefBottomDiatonic()).withStemDirection(1);
                if (lowFlag) {
                    fixed.set(i+offset, n.withBeamAndStem(2,1));
                    partner = partner.withBeamAndStem(2,1);
                    corrected.add(i);
                }
                offset++;
                fixed.add(i + offset, partner);
                owners.add(i + offset, -1);
            }
        }
        if (fixed == null) return page;
        var source = page.clockContextSource();
        if (!corrected.isEmpty()) source = source.withoutNoteObservations(corrected);
        return page.withNotes(fixed, owners).withClockContextSource(source.afterNoteInsertions(owners));
    }

    // An octave crossing the midpoint can be split between the hands.
    // The lower head must terminate the upper shaft below three short rules.
    private static ScorePageInterpretation sharedOctave(ScorePageInterpretation page, byte[] g, int w, int h,
            float gap) {
        if (page.rests().isEmpty() || !(gap >= 12 && gap <= 32)) return page;
        var notes = page.notes();
        ArrayList<ScoreRestEvent> rests = null;
        ArrayList<ScoreNoteEvent> fixed = null;
        for (int i = 0; i < notes.size(); i++) {
            var low = notes.get(i);
            if (low.staffIndex() != 1 || low.staffStep() <= 8 || !quarter(low)
                    || low.measureIndex() < 0 || low.measureIndex() >= page.measures().size()
                    || page.clockContextSource().ownsNote(i)) continue;
            var bar = page.measures().get(low.measureIndex());
            float span = (bar.right() - bar.left()) * w;
            int owner = -1;
            boolean conflict = false;
            for (int j = 0; j < notes.size(); j++) {
                var n = notes.get(j);
                if (i == j || n.measureIndex() != low.measureIndex()
                        || Math.abs(n.positionInMeasure() - low.positionInMeasure()) * span > .7f * gap) continue;
                if (owner != -1 || !quarter(n) || n.staffIndex() != 0 || n.staffStep() != 0
                        || page.clockContextSource().ownsNote(j)) conflict = true;
                owner = j;
            }
            if (conflict || owner < 0) continue;
            var upper = notes.get(owner);
            float distance = (low.pageY() - upper.pageY()) * h;
            if (Math.abs(distance - gap * 3.5f) > .4f * gap) continue;
            int x = Math.round(bar.left() * w + low.positionInMeasure() * span);
            int y = Math.round(upper.pageY() * h);
            float spacing = distance / 3.5f;
            int cy = detect(g, w, h, x, y, spacing, -7, false, true);
            if (cy < 0 || Math.abs(cy - low.pageY() * h) > .25f * gap) continue;
            int rules = 0;
            for (int k = 1; k <= 3; k++) {
                int center = Math.round(y + k * spacing);
                for (int v = center - Math.round(.18f * gap); v <= center + .18f * gap; v++) {
                    if (rule(g, w, x, v, spacing, true)) {
                        rules++;
                        break;
                    }
                }
            }
            if (rules != 3) continue;
            // Moving the head exposes a gap in the other part. Require
            // the missing quarter rest to match one in the same bar.
            int prior = -1;
            for (int j = i - 1; j >= 0; j--) {
                var p = notes.get(j);
                if (p.measureIndex() != low.measureIndex()) break;
                if (p.staffIndex() == 1) {
                    if (quarter(p) && !page.clockContextSource().ownsNote(j)) prior = j;
                    break;
                }
            }
            if (prior < 0 || low.positionInMeasure() <= notes.get(prior).positionInMeasure()) continue;
            ScoreRestEvent rest = null;
            boolean duplicate = false;
            for (var r : page.rests()) {
                if (r.measureIndex() != low.measureIndex() || r.staffIndex() != 1) continue;
                if (Math.abs(r.positionInMeasure() - low.positionInMeasure()) * span < gap) duplicate = true;
                if (r.durationBeats() != 1) continue;
                int u = Math.round(bar.left() * w + r.positionInMeasure() * span);
                int v = Math.round(r.pageY() * h);
                if (RepeatedQuarterRests.restCopy(g, w, h, u, v, x, v, Math.round(.9f * gap)))
                    rest = new ScoreRestEvent(low.measureIndex(), low.positionInMeasure(), r.pageY(), r.pageHeight(), 1, 2, 1);
            }
            if (duplicate || rest == null) continue;
            if (rests == null) rests = new ArrayList<>(page.rests());
            rests.add(rest);
            if (fixed == null) fixed = new ArrayList<>(notes);
            fixed.set(prior, notes.get(prior).withFollowingRest(1));
            fixed.set(i, new ScoreNoteEvent(low.measureIndex(), low.positionInMeasure(), -7, 0, 2, low.pageY(),
                    false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1)
                    .withStemDirection(1).withClef(upper.clefBottomDiatonic()));
        }
        if (fixed == null) return page;
        var owners = new ArrayList<Integer>(fixed.size());
        for (int i = 0; i < fixed.size(); i++) owners.add(i);
        return page.withNotes(fixed, owners).withRests(rests)
                .withClockContextSource(page.clockContextSource().withRestCount(rests.size()));
    }

    private static boolean quarter(ScoreNoteEvent n) {
        return n.staffCount() == 2 && n.kind() == ScoreNoteEvent.Kind.PITCHED
                && n.visualSize() == ScoreNoteEvent.VisualSize.FULL && n.stemDirection() == 1
                && n.beamCount() == 0 && n.unbeamedDurationBeats() == 1 && n.augmentationDots() == 0
                && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY && n.tupletDivisor() == 1
                && n.boundaryTies() == 0 && !n.tiedFromPrevious() && !n.crossStaffBeam() && n.octaveShift() == 0
                && n.articulations() == 0 && n.harmonicSemitones() == 0 && n.openStringTouch() == null
                && (n.staffIndex() == 0 || n.leadingRestBeats() == 0 && n.followingRestBeats() == 0);
    }

    // Recover a low flagged entry before a printed eighth rest. Use
    // the upper voice for horizontal registration only. The lower staff
    // must supply the full ladder, shaft, flag, head and cancellation.
    private static ScorePageInterpretation lowEntry(ScorePageInterpretation page, byte[] g, int w, int h,
            PlayingTechniqueDetector.Staff staff) {
        float gap = staff.gap();
        if (!(gap >= 12 && gap <= 28 && staff.bottom() + 4*gap < h)) return page;
        var notes = page.notes();
        for (var rest : page.rests()) {
            int m = rest.measureIndex();
            if (rest.staffCount() != 2 || rest.staffIndex() != 1 || rest.durationBeats() != .5
                    || m < 0 || m >= page.measures().size()) continue;
            var bar = page.measures().get(m);
            float span = (bar.right() - bar.left()) * w;
            if (span < 8 * gap) continue;
            int first = -1, bass = -1;
            boolean conflict = false;
            for (int j = 0; j < notes.size(); j++) {
                var p = notes.get(j);
                if (p.measureIndex() != m) continue;
                if (p.staffIndex() == 1 && bass == -1) bass = j;
                if (p.positionInMeasure() >= rest.positionInMeasure() - gap / span) continue;
                if (first == -1) first = j;
                if (p.staffCount() != 2 || p.staffIndex() != 0 || p.beamCount() != 1 || p.augmentationDots() != 0
                        || p.tupletDivisor() != 1 || p.leadingRestBeats() != 0
                        || (p.positionInMeasure() - notes.get(first).positionInMeasure()) * span > .3f * gap)
                    conflict = true;
            }
            if (first < 0 || bass < 0 || conflict) continue;
            var entry = notes.get(first);
            var after = notes.get(bass);
            if (after.leadingRestBeats() != .5f || after.clefBottomDiatonic() < 0
                    || page.clockContextSource().ownsNote(bass)
                    || after.positionInMeasure() <= rest.positionInMeasure()) continue;
            int x = Math.round(bar.left() * w + entry.positionInMeasure() * span);
            if (x < 3*gap || x + 3*gap >= w || staff.bottom() < 3*gap) continue;
            for (int k = 1; k <= 6; k++) {
                float level = staff.bottom() + k * gap;
                if (level + 2*gap >= h) break;
                boolean found = false;
                for (int v = Math.round(level - .32f * gap); v <= level + .32f * gap; v++)
                    if (rule(g, w, x, v, gap, true)) found = true;
                if (!found) break;
                if (k < 3) continue;
                int center = Math.round(level + .5f*gap);
                for (int y = center - Math.round(.2f * gap); y <= center + .2f * gap; y++) {
                    if (sign(g, w, x, y, gap, false) < 0) continue;
                    if (!FilledSparseBeamHead.completeInterior(g, w, h, x, y, gap)
                            || ink(g, w, x, y, gap, 0, .8f) || ink(g, w, x, y, gap, -.8f, 0)
                            || !flagged(g, w, x, y, Math.round(staff.bottom()), gap)) continue;
                    var fixed = new ArrayList<>(notes);
                    fixed.set(bass, after.withLeadingRest(0));
                    int index = first;
                    while (index < notes.size() && notes.get(index).measureIndex() == m
                            && notes.get(index).positionInMeasure() <= entry.positionInMeasure()) index++;
                    fixed.add(index, new ScoreNoteEvent(m, entry.positionInMeasure(), -2*k-1, 1, 2, y/(float)h,
                            false, 0, 1, ScoreNoteEvent.ACCIDENTAL_NATURAL, 0)
                            .withStemDirection(1).withClef(after.clefBottomDiatonic()).withFollowingRest(.5f));
                    var owners = new ArrayList<Integer>();
                    for (int j = 0; j < notes.size(); j++) owners.add(j);
                    owners.add(index, -1);
                    return page.withNotes(fixed, owners)
                            .withClockContextSource(page.clockContextSource().afterNoteInsertions(owners));
                }
            }
        }
        return page;
    }

    private static boolean flagged(byte[] g, int w, int x, int y, int bottom, float gap) {
        int length = y - bottom;
        for (int u = x + Math.round(.35f * gap); u <= x + .8f * gap; u++) {
            int shaft = 0;
            for (int j = 0; j < length; j++) {
                int p = (bottom+j)*w + u;
                if ((g[p]&255)<155 || (g[p+1]&255)<155 || (g[p-1]&255)<155) shaft++;
            }
            if (shaft < .9f * length) continue;
            int curved = 0;
            for (int j = -7; j <= 7; j++) {
                int v = bottom + Math.round(.1f*j*gap);
                for (int a = u + Math.round(.5f*gap); a <= u + 1.15f*gap; a++)
                    if ((g[v*w+a]&255) < 155) { curved++; break; }
            }
            if (curved >= 12) return true;
        }
        return false;
    }

    // Two descending flag strokes rise from the same shaft at different
    // heights. Sample both diagonals and the paper between them so staff
    // rules, a single curved flag, and a solid beam cannot supply the vote.
    static boolean doubleFlag(byte[] g, int w, int h, int x, int y, float gap) {
        if (x < gap || x+2*gap >= w || y < 5*gap || y >= h) return false;
        for (int u = x + Math.round(.4f*gap); u <= x+.72f*gap; u++) {
            int first = y-Math.round(4*gap), end = y-Math.round(.3f*gap);
            int top = first;
            while (top < end && (g[top*w+u]&255) >= 155) top++;
            if (top > y-3*gap || top < first+2) continue;
            int shaft = 0;
            for (int v=top; v<end; v++) if ((g[v*w+u]&255)<155) shaft++;
            if (shaft < .93f*(end-top)) continue;
            int flags=0, paper=0;
            for (int i=3; i<=12; i++) {
                int xx = u+Math.round(.06f*i*gap);
                int yy = top+Math.round((.12f+.078f*i)*gap);
                if (inkColumn(g,w,xx,yy,2)>0 && inkColumn(g,w,xx,yy+Math.round(.9f*gap),2)>0)
                    flags++;
                if ((g[(yy+Math.round(.45f*gap))*w+xx]&255)>175) paper++;
            }
            if (flags>=8 && paper>=6) return true;
        }
        return false;
    }

    // Engraved ledger lines can be spaced farther apart than the staff.
    // Accept a flagged bass octave only with three distinct ruling strokes,
    // continuous shaft and a solid head below the last stroke.
    static int flaggedOctave(byte[] g, int w, int h, int x, int y, float s, int target) {
        if (x < 2*s || x+2*s >= w || y < 0 || y+5*s >= h) return -1;
        int first = target % 2 == 0 ? 1 : 2;
        for (int j = first; j <= 6; j += 2) {
            boolean found = false;
            int row = Math.round(y + .5f*j*s);
            for (int v = row-Math.round(.22f*s); v <= row+.22f*s; v++)
                if (rule(g,w,x,v,s,false)) {
                    found = true;
                    break;
                }
            if (!found) return -1;
        }
        for (int i = 0; i <= 4; i++) {
            int cy = detect(g,w,h,x,y,s*(1f+.03f*i),target,false);
            if (cy >= 0 && cy-y <= 3.92f*s) return cy;
        }
        return -1;
    }

    static int detect(byte[] g, int w, int h, int x, int y, float s, int step, boolean open) {
        return detect(g, w, h, x, y, s, step, open, false);
    }

    // Signs can shift sideways to clear a ledger rule. Require two
    // uprights separated by an open counter at both octave positions.
    private static int sign(byte[] g, int w, int x, int y, float s, boolean sharp) {
        int radius = Math.round(.84f * s);
        for (int u = x - Math.round(2.6f * s); u <= x - 1.5f * s; u++) {
            if (inkColumn(g, w, u, y, radius) < 1.3f * s) continue;
            for (int d = Math.round(.42f * s); d <= .62f * s; d++) {
                if (inkColumn(g, w, u + d, y, radius) < 1.3f * s) continue;
                int wing = Math.round(.15f * s);
                boolean crosses = inkColumn(g, w, u - wing, y, radius) > .34f * s
                        && inkColumn(g, w, u + d + wing, y, radius) > .34f * s;
                if (sharp != crosses) continue;
                int center = u + d / 2;
                int marks = inkColumn(g, w, center, y, radius);
                if (marks < .4f * s || marks > 1.23f * s) continue;
                if (inkColumn(g, w, center, y, Math.round(.18f * s)) < .18f * s) return center;
            }
        }
        return -1;
    }

    private static int inkColumn(byte[] g, int w, int x, int y, int radius) {
        int hits = 0;
        for (int v = y - radius; v <= y + radius; v++) if ((g[v*w+x]&255) < 155) hits++;
        return hits;
    }

    private static int detect(byte[] g, int w, int h, int x, int y, float s, int step, boolean open, boolean signed) {
        if (x < 2*s || x + 2*s >= w || y < 0 || y + 5*s >= h) return -1;
        // Require continuous shaft ink between the two heads, including in the spaces.
        int best = 0;
        for (int u = x + Math.round(.4f*s); u <= x + .8f*s; u++) {
            int ink = 0;
            for (int j = 5; j <= 30; j++) {
                int at = (y + Math.round(j*.1f*s))*w + u;
                if ((g[at]&255) < 155 || (g[at+1]&255) < 155) ink++;
            }
            best = Math.max(best, ink);
        }
        if (best < 22) return -1;
        for (int cy = Math.round(y+3.3f*s); cy <= y+3.8f*s; cy++) {
            int line = cy - (step % 2 == 0 ? 0 : Math.round(.5f*s));
            if (!rule(g, w, x, line, s, signed)) continue;
            for (int u = x - Math.round(.15f*s); u <= x + .15f*s; u++) {
                if (shape(g, w, u, cy, s, open)) return cy;
            }
        }
        return -1;
    }

    private static boolean rule(byte[] g, int w, int x, int y, float s, boolean signed) {
        int hits = 0;
        for (int j = -9; j <= 9; j++) {
            int p = y*w + x + Math.round(j*.1f*s);
            if ((g[p]&255)<155 || (g[p-w]&255)<155 || (g[p+w]&255)<155) hits++;
        }
        return hits >= (signed ? 15 : 17);
    }

    private static boolean shape(byte[] g, int w, int x, int y, float s, boolean open) {
        for (int sign = -1; sign <= 1; sign += 2) {
            float a = sign*s;
            if (!ink(g, w, x, y, a, open ? .38f : .28f, .24f) || !ink(g, w, x, y, a, .1f, .43f)
                    || ink(g, w, x, y, a, 0, .7f) || ink(g, w, x, y, a, -.84f, .25f)) return false;
            if (ink(g, w, x, y, a, -.18f, .23f) == open || ink(g, w, x, y, a, 0, .2f) == open) return false;
        }
        return true;
    }

    private static boolean ink(byte[] g, int w, int x, int y, float s, float dx, float dy) {
        return (g[(y + Math.round(dy*s))*w + x + Math.round(dx*s)] & 255) < 155;
    }

    // After a change to treble, a staff rule can cut an open upper head out of
    // the segmentation. Require a shared shaft and both sides of a slanted counter.
    private static int upperHalf(List<ScoreNoteEvent> notes, ScoreNoteEvent low, byte[] g, int w, int h,
            int x, int y, PlayingTechniqueDetector.Staff staff) {
        if (low.clefBottomDiatonic() != ScoreNoteEvent.CLEF_TREBLE || low.staffStep() >= 0
                || (low.staffStep() & 1) != 0 || low.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || low.unbeamedDurationBeats() != 2 || low.beamCount() != 0 || low.stemDirection() != 1) return -1;
        ScoreNoteEvent previous = null;
        for (var n : notes)
            if (n.staffIndex() == low.staffIndex() && n.measureIndex() == low.measureIndex()
                    && n.positionInMeasure() < low.positionInMeasure()
                    && (previous == null || n.positionInMeasure() > previous.positionInMeasure())) previous = n;
        if (previous == null || previous.clefBottomDiatonic() != ScoreNoteEvent.CLEF_BASS) return -1;
        float gap = staff.gap();
        int expected = Math.round(staff.bottom() - (low.staffStep() + 7) * .5f * gap);
        if (x < 2 * gap || x + 2 * gap >= w || expected < 2.5f * gap || y >= h
                || Math.abs(y - expected - 3.5f * gap) > .45f * gap) return -1;
        boolean shaft = false;
        for (int u = x + Math.round(.45f * gap); u <= x + .8f * gap; u++) {
            int holes = 0;
            for (int v = Math.round(expected - 2 * gap); v <= y - .3f * gap; v++)
                if ((g[v*w+u] & 255) >= 155 && ++holes > 2) break;
            if (holes <= 2) { shaft = true; break; }
        }
        if (!shaft) return -1;
        for (int delta = 0; delta <= .2f * gap; delta++) for (int sign : new int[] {1, -1}) {
            int cy = expected + sign * delta;
            int half = Math.round(.5f * gap);
            if (!rule(g, w, x, cy - half, gap, false) || !rule(g, w, x, cy + half, gap, false)) continue;
            boolean oval = true;
            for (int i = -2; i <= 2; i++) {
                float t = i * .12f;
                if (ink(g, w, x, cy, gap, -.05f - t, t) || ink(g, w, x, cy, gap, .05f - t, t)
                        || !ink(g, w, x, cy, gap, -.37f - t, t) || !ink(g, w, x, cy, gap, .37f - t, t)
                        || ink(g, w, x, cy, gap, -.9f, t) || ink(g, w, x, cy, gap, .9f, t)) {
                    oval = false;
                    break;
                }
            }
            if (oval) return cy;
        }
        return -1;
    }
}
