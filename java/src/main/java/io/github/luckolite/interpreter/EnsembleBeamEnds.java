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
        if (count < 2 || count > 8 || page.notes().size() > 1024 || page.measures().isEmpty()
                || g == null || w < 1 || h < 1 || g.length != (long) w*h) return page;
        for (int i = 0; i < count; i++) {
            var s = staffs.get(i);
            if (s.index() != i || s.count() != count || !(s.gap() >= 10 && s.gap() <= 26)) return page;
        }
        if (count == 2) {
            page = RepeatedPhraseAliases.apply(page, g, w, h, staffs);
            return reverseStem(page, g, w, h, staffs);
        }
        page = ruleHook(page, g, w, h, staffs);
        page = accidentalHook(page, g, w, h, staffs);
        page = isolated(page,g,w,h,staffs);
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
            if (split && reverseFoot(notes,n,g,w,h,width,x,y,r)) {
                remove.set(i);
                continue;
            }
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

    // A rising primary beam can touch the top staff rule near its left end.
    // Reject a suspected hook only if the rule continues through the shaft
    // at both sides and the voice lacks exactly one sixteenth.
    private static ScorePageInterpretation ruleHook(ScorePageInterpretation page, byte[] g,
            int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        var source = page.beamSource();
        if (source.groups().stream().noneMatch(group -> !group.hooks().isEmpty())) return page;
        var corrected = new java.util.HashSet<Integer>();
        var groups = new ArrayList<>(source.groups());
        var notes = new ArrayList<>(page.notes());
        int at = -1;
        for (var group : source.resolve().groups()) {
            at++;
            var beam = group.source();
            if (group.columns().size() != 2 || group.bridgeMask(0) != 1 || beam.hooks().size() != 1
                    || !beam.hooks().get(0).equals(new ScoreBeamSource.Hook(0, 2, ScoreBeamSource.Direction.FORWARD))
                    || group.columns().get(0).source().members().size() != 1
                    || group.columns().get(1).source().members().size() != 1) continue;
            int i = group.columns().get(0).owners().get(0);
            var a = notes.get(i);
            var b = notes.get(group.columns().get(1).owners().get(0));
            int m = a.measureIndex();
            if (m < 0 || m >= page.measures().size() || b.measureIndex() != m || m == 0 && page.openingPickup()
                    || page.measures().get(m).cadenceQuarterBeats() != 0 || a.staffCount() != staffs.size()
                    || b.staffCount() != staffs.size() || a.staffIndex() != b.staffIndex()
                    || a.beamCount() != 2 || b.beamCount() != 1 || a.stemDirection() != 1 || b.stemDirection() != 1
                    || a.augmentationDots() != 0 || b.augmentationDots() != 0 || page.clockContextSource().ownsNote(i))
                continue;
            double remaining = 0;
            for (var change : page.meterChanges()) if (change.measureIndex() <= m) remaining = change.quarterBeats();
            float prior = -1;
            for (var n : notes) {
                if (n.measureIndex() != m || n.staffIndex() != a.staffIndex()) continue;
                if (n.positionInMeasure() - prior < .02f || n.kind() != ScoreNoteEvent.Kind.PITCHED
                        || n.crossStaffBeam() || n.tupletDivisor() != 1 || n.tiedFromPrevious()
                        || n.boundaryTies() != 0 || ScoreNoteTiming.grace(n)
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0) {
                    remaining = 0;
                    break;
                }
                remaining -= ScoreNoteTiming.writtenDurationBeats(n);
                prior = n.positionInMeasure();
            }
            if (remaining != .25 || page.rests().stream().anyMatch(r ->
                    r.measureIndex() == m && r.staffIndex() == a.staffIndex())) continue;
            var bar = page.measures().get(m);
            float x = (bar.left() + a.positionInMeasure() * (bar.right() - bar.left())) * w;
            var staff = staffs.get(a.staffIndex());
            if ((b.positionInMeasure() - a.positionInMeasure()) * (bar.right() - bar.left()) * w < 2.5f * staff.gap()
                    || !ruleBelow(g, w, h, x, a.pageY() * h, staff)) continue;
            corrected.add(i);
            notes.set(i, a.withBeamCount(1));
            groups.set(at, new ScoreBeamSource.Group(beam.id(), beam.columns(), beam.bridges(), List.of()));
        }
        return corrected.isEmpty() ? page
                : page.withNotes(notes, java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                        .withBeamSource(new ScoreBeamSource(groups, source.detachedColumns(), source.noteOrigins()))
                        .withClockContextSource(page.clockContextSource().withoutNoteObservations(corrected));
    }

    static boolean ruleBelow(byte[] g, int w, int h, float x, float y, PlayingTechniqueDetector.Staff staff) {
        float gap = staff.gap();
        var stem = PairedTremoloInk.stem(g, w, h, x, y, gap, 1);
        if (stem == null || stem.x() < 1.3f * gap || stem.x() + 2 * gap >= w) return false;
        int top = Math.round(staff.top());
        if (top - stem.endY() < .85f * gap || top - stem.endY() > 1.22f * gap
                || top < 2 * gap || top + .6f * gap >= h) return false;
        int rules = 0, body = 0;
        for (int v = top - Math.round(1.25f * gap); v <= top + .56f * gap; v++) {
            int dark = 0;
            for (int dx = Math.round(.26f * gap); dx <= .85f * gap; dx++)
                if ((g[v*w + stem.x() + dx] & 255) < 155) dark++;
            if (dark < .28f * gap) continue;
            if (Math.abs(v - top) <= .2f * gap && dark < .5f * gap) continue;
            if (Math.abs(v - top) <= .15f * gap
                    && (g[v*w + stem.x() - Math.round(1.2f * gap)] & 255) < 155
                    && (g[v*w + stem.x() + Math.round(1.8f * gap)] & 255) < 155) rules++;
            else if (v > top) return false;
            else body++;
        }
        return rules >= 2 && rules <= .3f * gap && body >= .45f * gap && body <= .9f * gap;
    }

    // An accidental between two upstems can look like a second beam.
    // Only accept a proved single bridge with clear ink below its right end.
    private static ScorePageInterpretation accidentalHook(ScorePageInterpretation page, byte[] gray,
            int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = page.notes();
        if (page.beamSource().noteOrigins().size() != notes.size() || notes.stream().noneMatch(n -> n.beamCount() == 2 && n.stemDirection() == 1
                && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FLAT)) return page;
        ArrayList<ScoreNoteEvent> fixed = null;
        for (var group : page.beamSource().resolve().groups()) {
            var columns = group.columns();
            if (columns.size() != 2 || columns.get(0).source().members().size() != 1
                    || columns.get(1).source().members().size() != 1 || group.bridgeMask(0) != 1 || !group.source().hooks().isEmpty()
                    || group.source().tupletMark() != null || columns.get(0).owners().size() != 1
                    || columns.get(1).owners().size() != 1) continue;
            int i = columns.get(0).owners().get(0), j = columns.get(1).owners().get(0);
            var a = notes.get(i);
            var b = notes.get(j);
            if (a.beamCount() != 1 || b.beamCount() != 2 || a.stemDirection() != 1 || b.stemDirection() != 1
                    || a.measureIndex() != b.measureIndex() || a.staffIndex() != b.staffIndex()
                    || b.staffCount() != staffs.size() || a.staffCount() != staffs.size()
                    || a.augmentationDots() != 0 || b.augmentationDots() != 0 || a.tupletDivisor() != 1
                    || b.tupletDivisor() != 1 || b.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FLAT
                    || a.crossStaffBeam() || b.crossStaffBeam() || ScoreNoteTiming.grace(a) || ScoreNoteTiming.grace(b)
                    || page.clockContextSource().ownsNote(j)) continue;
            float gap = staffs.get(b.staffIndex()).gap();
            var bar = page.measures().get(b.measureIndex());
            float span = w * (bar.right() - bar.left());
            float spacing = (b.positionInMeasure() - a.positionInMeasure()) * span;
            if (spacing < 2 * gap || spacing > 5 * gap) continue;
            int x = Math.round(w * bar.left() + span * b.positionInMeasure()), y = Math.round(h * b.pageY());
            if (!singleEnd(gray, w, h, x, y, gap)) continue;
            if (fixed == null) fixed = new ArrayList<>(notes);
            fixed.set(j, b.withBeamCount(1));
        }
        return fixed == null ? page : page.withNotes(fixed,
                java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(page.clockContextSource());
    }

    static boolean singleEnd(byte[] gray, int w, int h, int x, int y, float s) {
        if (x < s || x + s >= w || y < 5*s || y >= h) return false;
        int left = x - Math.round(.55f*s), right = x + Math.round(.12f*s);
        int run = 0, primary = 0;
        for (int v = y - Math.round(4.6f*s); v <= y - 1.3f*s; v++) {
            int ink = 0;
            for (int u = left; u <= right; u++) if ((gray[v*w+u]&255) < 150) ink++;
            if (ink >= .8f*(right-left+1)) {
                run++;
                if (run > .83f*s) return false;
                if (run >= .35f*s) {
                    if (primary > 0 && primary != v-1) return false;
                    primary = v;
                }
            } else run = 0;
        }
        return primary != 0 && y - primary >= 2.3f*s && y - primary <= 3.5f*s;
    }

    // At the foot of a downstem, a double beam or short backward hook can
    // resemble an upstem quarter. Reject only isolated, unowned candidates.
    // A tie merged with a staff rule can look like a head midway between two
    // printings of a chord. Confirm matching shafts and an unusually flat ridge.
    private static boolean tieFragment(List<ScoreNoteEvent> notes, ScoreNoteEvent n, float span, float gap) {
        long left = 0, right = 0;
        float l = 0, r = 0;
        for (var p : notes) {
            if (p == n || p.measureIndex() != n.measureIndex() || p.staffIndex() != n.staffIndex()) continue;
            float dx = (p.positionInMeasure()-n.positionInMeasure())*span/gap;
            if (Math.abs(dx) > 2.6f) continue;
            if (Math.abs(dx) < 1.3f || p.stemDirection() != 1 || p.staffStep() < -16 || p.staffStep() > 31
                    || p.clefBottomDiatonic() != n.clefBottomDiatonic() || ScoreNoteTiming.grace(p)) return false;
            long bit = 1L << (p.staffStep()+16);
            if (dx < 0) {
                if (l != 0 && Math.abs(dx-l) > .22f) return false;
                l = dx;
                left |= bit;
            } else {
                if (r != 0 && Math.abs(dx-r) > .22f) return false;
                r = dx;
                right |= bit;
            }
        }
        return left == right && Long.bitCount(left) >= 2 && Math.abs(l+r) < .55f;
    }

    static boolean flatRidge(byte[] g, int w, int h, int x, int y, float gap) {
        int r = Math.round(.7f*gap);
        if (x < r || x+r >= w || y < r || y+r >= h) return false;
        int rows = 0, longRows = 0, run = 0, broad = 0;
        for (int v = y-r; v <= y+r; v++) {
            int hits = 0;
            for (int u = x-r; u <= x+r; u++) if ((g[v*w+u]&255) < 155) hits++;
            if (hits < .55f*gap) {
                run = broad = 0;
                continue;
            }
            run++;
            if (hits >= 1.3f*gap) broad++;
            if (run > rows) {
                rows = run;
                longRows = broad;
            }
        }
        return rows >= .4f*gap && rows <= .82f*gap && 2*longRows >= rows;
    }

    // A slanted three above a triplet may borrow its middle note's beam.
    // Ledger-line heads cannot form isolated, vertically elongated components.
    private static boolean raisedDigit(List<ScoreNoteEvent> notes, ScoreNoteEvent n, float span, float gap) {
        float left = 0, right = 0;
        boolean below = false;
        for (var p : notes) {
            if (p == n || p.measureIndex() != n.measureIndex() || p.staffIndex() != n.staffIndex()) continue;
            float dx = (p.positionInMeasure()-n.positionInMeasure())*span/gap;
            if (Math.abs(dx) > 2.8f) continue;
            if (p.stemDirection() != -1 || p.beamCount() != 1 || p.tupletDivisor() != 3
                    || p.staffStep() >= n.staffStep() || p.staffStep() > 8 || ScoreNoteTiming.grace(p)) return false;
            if (Math.abs(dx) < .35f && !below && p.staffStep() <= n.staffStep()-3) below = true;
            else if (dx < -1.2f && left == 0) left = dx;
            else if (dx > 1.2f && right == 0) right = dx;
            else return false;
        }
        return below && left != 0 && right != 0 && Math.abs(left+right) < .55f;
    }

    static boolean slantedDigit(byte[] g, int w, int h, int x, int y, float gap) {
        int l = Math.round(x-1.5f*gap), r = Math.round(x+1.5f*gap);
        int t = Math.round(y-1.6f*gap), b = Math.round(y+.75f*gap);
        if (l < 0 || t < 0 || r >= w || b >= h) return false;
        for (var c : RawNumeralComponents.captureLongWindow(g,w,h,l,t,r,b).components()) {
            int width = c.right-c.left+1, height = c.bottom-c.top+1;
            if (c.left <= l || c.right >= r || c.top <= t || c.bottom >= b
                    || c.left > x || c.right < x || c.bottom < y || c.top > y
                    || height < 1.25f*gap || height > 1.8f*gap || width > 1.65f*gap
                    || width < .8f*gap || height < .90f*width) continue;
            int upper = 0, lower = 0, nu = 0, nl = 0;
            for (int i = 0; i < c.size(); i++) {
                int p = c.pixel(i);
                if (p/w < c.top + height/3) { upper += p%w-x; nu++; }
                if (p/w > c.bottom - height/3) { lower += p%w-x; nl++; }
            }
            return nu > 0 && nl > 0 && (float)upper/nu - (float)lower/nl > .22f*gap;
        }
        return false;
    }

    // A short returning flag crossing a rule can be read as a second head.
    // Resolve the dotted-quarter/eighth pair only with the printed diagonal tail.
    private static int flagOwner(ScorePageInterpretation page, int id, byte[] g, int w, int h, float gap) {
        var notes = page.notes();
        var n = notes.get(id);
        var bar = page.measures().get(n.measureIndex());
        float span = (bar.right()-bar.left())*w;
        int owner = -1, before = -1;
        for (int j = 0; j < notes.size(); j++) {
            var a = notes.get(j);
            if (j == id || a.measureIndex() != n.measureIndex() || a.staffIndex() != n.staffIndex()) continue;
            float dx = (a.positionInMeasure()-n.positionInMeasure())*span/gap;
            if (dx < -1) {
                if (before < 0 || a.positionInMeasure() > notes.get(before).positionInMeasure()) before = j;
                continue;
            }
            if (owner >= 0 || Math.abs(dx) > .25f || a.stemDirection() != -1 || a.beamCount() != 0
                    || a.unbeamedDurationBeats() != 1 || a.augmentationDots() != 0 || a.tupletDivisor() != 1
                    || a.crossStaffBeam() || a.articulations() != 0 || a.tiedFromPrevious()
                    || a.staffStep()-n.staffStep() != 4 || page.clockContextSource().ownsNote(j)) return -1;
            owner = j;
        }
        if (before < 0 || owner < 0) return -1;
        var prev = notes.get(before);
        var head = notes.get(owner);
        if (prev.augmentationDots() != 1 || prev.unbeamedDurationBeats() != 1 || prev.beamCount() != 0
                || prev.stemDirection() != -1 || prev.tupletDivisor() != 1 || prev.staffStep() != head.staffStep())
            return -1;
        int x = Math.round(bar.left()*w+head.positionInMeasure()*span);
        return returningTail(g,w,h,x,Math.round(head.pageY()*h),gap) ? owner : -1;
    }

    static boolean returningTail(byte[] g, int w, int h, int x, int y, float gap) {
        if (x < gap || x+gap >= w || y < 0 || y+3*gap >= h) return false;
        int stem = 0, top = 0, end = 0;
        for (int i = Math.round(.5f*gap); i <= 2.4f*gap; i++) {
            int p = (y+i)*w+x;
            boolean shaft = false;
            for (int k = Math.round(.27f*gap); k <= .63f*gap; k++)
                if ((g[p-k]&255) < 150) shaft = true;
            if (shaft) stem++;
            if (i < 1.35f*gap) continue;
            int right = 0, left = 0;
            for (int k = 1; k <= .65f*gap; k++) {
                if ((g[p+k]&255) < 150) right++;
                if ((g[p-k]&255) < 150) left++;
            }
            if (i < 1.8f*gap && right >= .22f*gap && left <= .33f*gap) top++;
            if (i > 2.05f*gap && right == 0 && left >= .18f*gap) end++;
        }
        return stem >= 1.75f*gap && top >= .18f*gap && end >= .18f*gap;
    }

    private static ScorePageInterpretation reverseStem(ScorePageInterpretation page, byte[] gray,
            int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = page.notes();
        if (notes.size() > 512) return page;
        var remove = new BitSet();
        var flagged = new BitSet();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != 2 || n.stemDirection() < 0 || n.augmentationDots() != 0
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.tiedFromPrevious()
                    || n.boundaryTies() != 0 || n.articulations() != 0 || n.crossStaffBeam() || n.octaveShift() != 0
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || page.clockContextSource().ownsNote(i)) continue;
            var bar = page.measures().get(n.measureIndex());
            float gap = staffs.get(n.staffIndex()).gap(), span = (bar.right()-bar.left()) * w;
            if (n.stemDirection() == 0 && n.beamCount() == 2 && n.tupletDivisor() == 1) {
                int owner = flagOwner(page,i,gray,w,h,gap);
                if (owner >= 0) {
                    remove.set(i);
                    flagged.set(owner);
                }
                continue;
            }
            if (n.staffStep() >= 10 && (n.staffStep() & 1) == 0
                    && n.stemDirection() == 0 && n.beamCount() == 1 && n.tupletDivisor() == 3) {
                if (raisedDigit(notes,n,span,gap) && slantedDigit(gray,w,h,
                        Math.round(bar.left()*w+n.positionInMeasure()*span),Math.round(n.pageY()*h),gap))
                    remove.set(i);
                continue;
            }
            if (n.beamCount() != 0 || n.unbeamedDurationBeats() != 1 || n.tupletDivisor() != 1) continue;
            if (n.stemDirection() == 0) {
                if (tieFragment(notes,n,span,gap) && flatRidge(gray,w,h,
                        Math.round(bar.left()*w+n.positionInMeasure()*span),Math.round(n.pageY()*h),gap))
                    remove.set(i);
                continue;
            }
            int owner = -1;
            for (int j = 0; j < notes.size(); j++) {
                var p = notes.get(j);
                if (i == j || p.measureIndex() != n.measureIndex() || p.staffIndex() != n.staffIndex()) continue;
                float dx = (p.positionInMeasure()-n.positionInMeasure()) * span;
                if (Math.abs(dx) > 1.55f*gap) continue;
                if (owner >= 0 || dx < .3f*gap || p.beamCount() < 1 || p.beamCount() > 2 || p.stemDirection() != -1
                        || p.staffStep() < n.staffStep()+5 || p.crossStaffBeam() || p.staffCount() != 2) {
                    owner = -1;
                    break;
                }
                owner = j;
            }
            if (owner < 0) continue;
            var upper = notes.get(owner);
            int x = Math.round(bar.left()*w + upper.positionInMeasure()*span);
            int y = Math.round(n.pageY()*h);
            if (beamFoot(gray, w, h, x, Math.round(upper.pageY()*h), y, gap)) remove.set(i);
        }
        if (remove.isEmpty()) return page;
        var fixed = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) if (!remove.get(i)) {
            fixed.add(flagged.get(i) ? notes.get(i).withBeamAndStem(1,-1,0) : notes.get(i));
            owners.add(i);
        }
        return page.withNotes(fixed, owners).withClockContextSource(
                page.clockContextSource().withoutUnownedNotes(remove));
    }

    // A beam can acquire a spurious reverse stem at a downstem junction.
    // Require downstems bracketing the candidate and a solid foot ending there.
    private static boolean reverseFoot(List<ScoreNoteEvent> notes, ScoreNoteEvent n, byte[] g,
            int w, int h, float width, int x, int y, float gap) {
        if (n.crossStaffBeam() || n.tupletDivisor()!=1 || n.leadingRestBeats()!=0 || n.followingRestBeats()!=0
                || n.kind()!=ScoreNoteEvent.Kind.PITCHED || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL
                || n.harmonicSemitones()!=0 || n.openStringTouch()!=null) return false;
        ScoreNoteEvent left=null, right=null;
        for (var other:notes) {
            if (other==n || other.measureIndex()!=n.measureIndex() || other.staffIndex()!=n.staffIndex()) continue;
            float dx=(other.positionInMeasure()-n.positionInMeasure())*width;
            if (dx < -3.5f*gap || dx > 1.55f*gap) continue;
            if (other.staffCount()!=n.staffCount() || other.stemDirection()!=-1 || other.beamCount()!=1
                    || other.crossStaffBeam() || other.staffStep()<n.staffStep()+5
                    || other.tupletDivisor()!=1 || Math.abs(dx)<.45f*gap) return false;
            if (dx<0 && left==null) left=other;
            else if (dx>0 && right==null) right=other;
            else return false;
        }
        if (left==null || right==null || Math.abs(left.staffStep()-right.staffStep())>2) return false;
        int target=x+Math.round((right.positionInMeasure()-n.positionInMeasure())*width);
        if (!beamFoot(g,w,h,target,Math.round(right.pageY()*h),y,gap)
                || x < 0 || x >= w || y < 0 || y >= h || (g[y*w+x]&255)>=155) return false;
        return !counter(g,w,h,x,y,gap);
    }



    static boolean beamFoot(byte[] gray, int w, int h, int x, int top, int y, float s) {
        if (x < 4*s || x >= w || top < 0 || y - top < 2.3f*s || y - top > 8*s || y + 3*s >= h) return false;
        int stem = -1, best = 0;
        int start = Math.round(top+.5f*s), end = Math.round(y-.5f*s);
        for (int u = x-Math.round(.85f*s); u <= x-.3f*s; u++) {
            int run = 0;
            for (int v = start; v <= end; v++) {
                int p = v*w+u;
                if ((gray[p]&255)<155 || (gray[p+1]&255)<155) run++;
            }
            if (run > best) { best = run; stem = u; }
        }
        if (best < .8f*(end-start+1)) return false;
        int thick = 0;
        for (int step = 0; step <= 12; step++) {
            int u = stem - Math.round((.5f+step*.15f)*s);
            int ink = 0, peak = 0;
            for (int v = y-Math.round(.85f*s); v <= y+1.6f*s; v++) {
                if ((gray[v*w+u]&255)<155) peak = Math.max(peak, ++ink);
                else ink = 0;
            }
            if (peak >= .42f*s) thick++;
        }
        if (thick < 12) return false;
        // The apparent stem must stop at the beam, never continue below it.
        for (int u = stem-Math.round(.2f*s); u <= stem+.2f*s; u++) {
            int ink = 0;
            for (int v = y+Math.round(1.4f*s); v <= y+2.5f*s; v++)
                if ((gray[v*w+u]&255)<155) ink++;
            if (ink >= .55f*s) return false;
        }
        return true;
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
    // Validate a detached beam or flag by closing the printed bar, allowing
    // only one change and requiring direct support on the isolated stem.
    private static ScorePageInterpretation isolated(ScorePageInterpretation page, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (page.meterChanges().size() != 1 || page.meterChanges().get(0).measureIndex() != 0
                || page.meterChanges().get(0).quarterBeats() != 3 || page.rests().size() > 1024) return page;
        var notes = page.notes();
        List<ScoreNoteEvent> fixed = null;
        List<ScoreRestEvent> rests = null;
        var clock = page.clockContextSource();
        var revised = new java.util.HashSet<Integer>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != staffs.size() || n.measureIndex() < 0 || n.measureIndex() >= page.measures().size()
                    || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.articulations() != 0
                    || n.crossStaffBeam() || page.clockContextSource().ownsNote(i) || n.leadingRestBeats() != 0)
                continue;
            boolean high = n.staffStep() > 8 && n.stemDirection() == -1 && n.beamCount() > 0
                    && n.augmentationDots() <= 1 && n.positionInMeasure() < .25f;
            boolean late = n.stemDirection() == 1 && n.beamCount() == 0 && n.unbeamedDurationBeats() == 1
                    && n.augmentationDots() == 0 && n.positionInMeasure() > .7f;
            if (!high && !late) continue;
            var bar = page.measures().get(n.measureIndex());
            if (bar.cadenceQuarterBeats() != 0) continue;
            float gap = staffs.get(n.staffIndex()).gap(), span = w*(bar.right() - bar.left());
            int x = Math.round(w*bar.left() + span*n.positionInMeasure()), y = Math.round(h*n.pageY());
            double other = 0;
            boolean valid = true;
            float last = -1;
            for (var p : notes) {
                if (p.measureIndex() != n.measureIndex() || p.staffIndex() != n.staffIndex()) continue;
                if (p.visualSize() != ScoreNoteEvent.VisualSize.FULL || p.kind() != ScoreNoteEvent.Kind.PITCHED
                        || p.tupletDivisor() != 1 || p.crossStaffBeam() || ScoreNoteTiming.grace(p)
                        || (p.positionInMeasure()-last)*span < gap) valid = false;
                last = p.positionInMeasure();
                if (p == n) continue;
                if ((p.positionInMeasure()-n.positionInMeasure())*span*(high ? 1 : -1) < 2.7f*gap) valid = false;
                other += ScoreNoteTiming.writtenDurationBeats(p);
            }
            if (!valid) continue;
            int one = -1, two = -1;
            for (int j = 0; j < page.rests().size(); j++) {
                var r = page.rests().get(j);
                if (r.measureIndex()!=n.measureIndex() || r.staffIndex()!=n.staffIndex()) continue;
                if (one < 0) one = j;
                else if (two < 0) two = j;
                else valid = false;
            }
            if (!valid) continue;
            var replacement = n;
            if (one >= 0) {
                if (!high || other != 0 || two < 0 || n.augmentationDots() != 0) continue;
                var a = page.rests().get(one);
                var b = page.rests().get(two);
                int ax = Math.round(w*bar.left()+a.positionInMeasure()*span);
                int bx = Math.round(w*bar.left()+b.positionInMeasure()*span);
                if (a.durationBeats()!=1 || b.durationBeats()>=1 || a.pageHeight()*h < gap*2.5f
                        || b.pageHeight()*h < gap*2.5f || Math.abs((ax-x)-(bx-ax)) > .9f*gap
                        || ax-x < 3*gap || !matchingRests(g,w,h,ax,bx,Math.round(a.pageY()*h),gap)
                        || !straight(g,w,h,x,y,gap)) continue;
                // A matching silhouette cannot overrule a recorded rest or a voice assignment.
                int changedRest = two;
                if (clock.ownsRest(two, b.measureIndex())
                        || clock.restValues().stream().anyMatch(value -> value.restIndex() == changedRest)) continue;
                if (rests == null) rests = new ArrayList<>(page.rests());
                rests.set(two, new ScoreRestEvent(b.measureIndex(),b.positionInMeasure(),b.pageY(),b.pageHeight(),
                        b.staffIndex(),b.staffCount(),1));
                replacement = n.withBeamAndStem(0,-1,1).withFollowingRest(2);
            } else if (high && n.followingRestBeats()==0 && other + (n.augmentationDots()==0 ? 1 : 1.5) == 3
                    && straight(g,w,h,x,y,gap)) replacement = n.withBeamAndStem(0,-1,1);
            else if (late && n.followingRestBeats()==0 && other==2.5 && flag(g,w,h,x,y,gap))
                replacement = n.withBeamAndStem(1,1,0);
            if (replacement == n) continue;
            if (fixed == null) fixed = new ArrayList<>(notes);
            fixed.set(i,replacement);
            revised.add(i);
        }
        if (fixed == null) return page;
        if (rests != null) page = page.withRests(rests);
        return page.withNotes(fixed,java.util.stream.IntStream.range(0,notes.size()).boxed().toList())
                .withClockContextSource(clock.withoutNoteObservations(revised));
    }

    static boolean matchingRests(byte[] g,int w,int h,int a,int b,int y,float gap) {
        int x = Math.round(.65f*gap), r = Math.round(1.5f*gap);
        if (a < x || b+x >= w || y < r || y+r >= h || b-a < 2*gap) return false;
        int all = 0, both = 0;
        for (int j=y-r; j<=y+r; j++) for (int i=-x; i<=x; i++) {
            boolean left = (g[j*w+a+i]&255)<165, right = (g[j*w+b+i]&255)<165;
            if (left || right) all++;
            if (left && right) both++;
        }
        return both >= gap*gap && both >= .6f*all;
    }

    static boolean straight(byte[] g,int w,int h,int x,int y,float gap) {
        if (x < 2*gap || x+2*gap >= w || y < 0 || y+4*gap >= h) return false;
        int rows = 0, stray = 0;
        for (int j=Math.round(gap); j<=gap*3.25f; j++) {
            int at = (y+j)*w+x;
            if ((g[at-Math.round(.91f*gap)]&255)<165 && (g[at+Math.round(.43f*gap)]&255)<165) continue;
            int shaft = 0, flag = 0;
            for (int dx=-Math.round(.85f*gap); dx<=gap; dx++)
                if ((g[at+dx]&255)<165) {
                    if (dx < -.33f*gap) shaft++;
                    else flag++;
                }
            if (shaft > 0 && shaft < .37f*gap && flag == 0) rows++;
            if (flag >= .35f*gap && ++stray > .14f*gap) return false;
        }
        return rows >= 1.3f*gap;
    }

    static boolean flag(byte[] g,int w,int h,int x,int y,float gap) {
        if (x < gap || x+2*gap >= w || y < 4*gap || y >= h) return false;
        int root = 0, bend = 0;
        for (int j=Math.round(gap); j<=3*gap; j++) {
            int at = (y-j)*w+x;
            if ((g[at-Math.round(.3f*gap)]&255)<165) continue;
            int dark = 0, first = -1;
            for (int dx=Math.round(.83f*gap); dx<=gap*1.85f; dx++)
                if ((g[at+dx]&255)<165) {
                    if (first < 0) first = dx;
                    dark++;
                }
            if (first >= 1.17f*gap && dark <= gap*.42f) bend++;
            if (first >= 0 && first < gap && dark >= .14f*gap && j>2*gap) root++;
        }
        return root >= .25f*gap && bend >= .5f*gap;
    }

}
