// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.BassDyadRecovery.regularDenseBeamHead;
import static io.github.luckolite.interpreter.FlaggedDyadRails.dyadRuleGap;
import static io.github.luckolite.interpreter.FlaggedDyadRails.fittedDyadShaft;
import static io.github.luckolite.interpreter.PrintedReleaseRecovery.releaseCenter;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class FlaggedDyadRests {
    private FlaggedDyadRests() {}

    // A shared stem can leave one head with one fewer flag. Use the staff
    // scale for the shafts, then require both printed rests before changing it.
    private static int splitDyadLevel(List<DetectedNote> printed, List<ScoreNoteEvent> notes, int start, int end,
            byte[] gray, byte[] raw, int w, int h) {
        int level = end - start == 4 ? 1 : 2;
        // The detached eighth can precede or follow a pair of sixteenths.
        boolean closing = level == 2 && notes.get(start).beamCount() == 1
                && notes.get(start + 1).beamCount() == 1;
        if (closing) start += 2;
        int split = -1;
        for (int i = start; i < start + 4; i++) {
            var n = notes.get(i);
            if (n.beamCount() == level) continue;
            if (split != -1 || n.beamCount() != level - 1 || n.stemDirection() != 1
                    || n.unbeamedDurationBeats() != (level == 1 ? 1 : 0)) return -1;
            split = i;
        }
        if (split < 0) return -1;
        int a = notes.get(start).staffStep() > notes.get(start + 1).staffStep() ? start : start + 1;
        int b = notes.get(start + 2).staffStep() > notes.get(start + 3).staffStep() ? start + 2 : start + 3;
        int c = start + start + 1 - a, d = start + start + 5 - b;
        float gap = printed.get(a).staffGap();
        if (!(gap >= 9 && gap <= 24) || notes.get(a).staffStep() != notes.get(b).staffStep()
                || notes.get(c).staffStep() != notes.get(d).staffStep()) return -1;
        if (closing) {
            int steps = notes.get(a).staffStep() - notes.get(c).staffStep();
            if (steps < 2 || steps > 6) return -1;
            float measured = (printed.get(c).head().centerY() - printed.get(a).head().centerY()
                    + printed.get(d).head().centerY() - printed.get(b).head().centerY()) / steps;
            if (!(measured >= 9 && measured <= 24 && Math.abs(measured - gap) <= gap * .24f)) return -1;
            gap = measured;
            if (FlaggedDyadRails.sharedDyadLevel(gray, raw, w, h, printed.get(a).head(), printed.get(b).head(),
                    printed.get(c).head(), printed.get(d).head(), gap, false, 32, 104) == 2) return split;
        }
        return FlaggedDyadRails.sharedDyadLevel(gray, raw, w, h, printed.get(a).head(), printed.get(b).head(),
                printed.get(c).head(), printed.get(d).head(), gap, level == 1, 32) == level ? split : -1;
    }

    private record ChordRestFrame(float middle, float gap, float slope) {}

    private static ChordRestFrame chordRestFrame(byte[] gray, byte[] raw, int w, int h,
            float x, float bottom, float gap, float left, float right) {
        var a = PrintedDirectionStaff.printedRules(gray, w, h, x, bottom, gap);
        var b = PrintedDirectionStaff.printedRules(raw, w, h, x, bottom, gap);
        if (a == null || b == null || Math.abs(a[0] - b[0]) > .18f * gap
                || Math.abs(a[1] - b[1]) > .07f * gap || Math.abs(a[1] - gap) > .15f * gap) return null;
        float g = a[1], middle = a[0] - 2 * g;
        float tilt = 0;
        int sides = 0;
        for (int side = -1; side <= 1; side += 2) {
            float dx = side * 3 * g;
            if (x + dx < left || x + dx > right) continue;
            var c = PrintedDirectionStaff.printedRules(gray, w, h, x + dx, a[0], g);
            var d = PrintedDirectionStaff.printedRules(raw, w, h, x + dx, a[0], g);
            if (c == null || d == null) continue;
            float y = c[0] - 2 * c[1], z = d[0] - 2 * d[1];
            if (Math.abs(y - z) > .18f * g || Math.abs(c[1] - g) > .08f * g
                    || Math.abs(d[1] - g) > .08f * g) return null;
            float slope = ((y + z) * .5f - middle) / dx;
            if (Math.abs(slope) > .20f || sides > 0 && Math.abs(slope - tilt) > .10f) return null;
            tilt += slope;
            sides++;
        }
        return sides == 0 ? null : new ChordRestFrame(middle, g, tilt / sides);
    }

    private static List<ScoreRestEvent> restsAroundFlaggedDyads(List<ScoreRestEvent> rests,
            List<ScoreNoteEvent> notes, List<DetectedNote> joined, List<Component> heads,
            CompactRestArbitration ownership, Map<Component, Component> carries,
            List<MeasureRegion> bars, byte[] gray, byte[] raw, int w, int h,
            Map<Component, DyadRestPlacement> dyadRestFrames) {
        if (gray == raw || !sameRaster(gray, raw) || gray.length != (long) w * h || joined.size() != notes.size())
            return rests;
        List<ScoreRestEvent> changed = null;
        for (int end = notes.size(), start; end > 0; end = start) {
            int m = notes.get(end - 1).measureIndex();
            start = end - 1;
            while (start > 0 && notes.get(start - 1).measureIndex() == m) start--;
            if (m < 0 || m >= bars.size() || end - start < 2 || end - start > 3) continue;
            int a = notes.get(start).staffStep() > notes.get(start + 1).staffStep() ? start : start + 1;
            int b = a == start ? a + 1 : start;
            var u = notes.get(a); var l = notes.get(b);
            var top = joined.get(a).head(); var low = joined.get(b).head();
            // An opening rest interrupts both apparent continuations. Only reconsider the complete stack with an existing
            // closing rest and independent visual proof of both rests below.
            boolean tied = u.tiedFromPrevious() || l.tiedFromPrevious();
            if (tied && (end - start != 2 || !u.tiedFromPrevious() || !l.tiedFromPrevious()
                    || u.beamCount() != 1)) continue;
            int steps = u.staffStep() - l.staffStep();
            if (steps < 2 || steps > 6 || u.positionInMeasure() < .29f || u.positionInMeasure() > .60f
                    // Final stem directions may still be unknown here. The
                    // fitted shared upstem below must be visible on both planes.
                    || u.stemDirection() < 0 || l.beamCount() != 1
                    || u.beamCount() > 1 || u.unbeamedDurationBeats() != (u.beamCount() == 0 ? 1 : 0)
                    || !FlaggedDyadRails.unopposedDyadMember(u.withoutIncomingTie().withBeamAndStem(1, 1, 0)) || !FlaggedDyadRails.unopposedDyadMember(l.withoutIncomingTie())
                    || u.followingRestBeats() > 1 || l.followingRestBeats() > 1
                    || u.leadingRestBeats() > .5 || l.leadingRestBeats() > .5) continue;
            float gap = 2 * (low.centerY() - top.centerY()) / steps;
            var bar = bars.get(m);
            float left = bar.left() * w, right = bar.right() * w;
            if (!(gap >= 9 && gap <= 24 && right - left >= 6 * gap && right - left <= 13 * gap)
                    || Math.abs(low.centerX() - top.centerX()) > .35f * gap) continue;
            var alias = end - start == 3 ? joined.get(end - 1) : null;
            if (alias != null && (alias.event() != notes.get(end - 1) || alias.event().beamCount() != 0
                    || alias.event().stemDirection() != 0 || alias.event().unbeamedDurationBeats() != 1
                    || !FlaggedDyadRails.unopposedDyadMember(alias.event().withBeamAndStem(1, 0, 0))
                    || alias.event().articulations() != 0 || alias.head().area() > .52f * gap * gap
                    || alias.head().centerX() - top.centerX() < 2.5f * gap || !ownership.mayRemove(alias.head())
                    || alias.event().writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || carries.containsKey(alias.head())
                    || attachedRawStem(gray, w, h, alias.head(), gap) != null
                    || attachedRawStem(raw, w, h, alias.head(), gap) != null)) continue;
            ScoreRestEvent prior = null;
            boolean valid = true;
            for (var r : rests) if (r.measureIndex() == m) {
                if (prior != null || r.staffCount() != 1 || r.kind() != ScoreRestEvent.Kind.LITERAL
                        || r.durationBeats() != .25 && r.durationBeats() !=
                                (r.positionInMeasure() < u.positionInMeasure() ? .5 : 1)) valid = false;
                prior = r;
            }
            if (!valid || tied && (prior == null || prior.durationBeats() != 1)) continue;
            float[] scales = {1, .96f, .92f, .88f};
            for (int attempt = 0; attempt <= scales.length; attempt++) {
                float g;
                float middle, slope;
                if (attempt < scales.length) {
                    g = gap * scales[attempt];
                    var shaft = fittedDyadShaft(gray, raw, w, h, top, low, g, 32, 2.65f);
                    if (shaft == null) continue;
                    slope = -shaft.lean();
                    middle = top.centerY() + (u.staffStep() * .5f - 2) * g;
                } else {
                    // Stem lean is not necessarily staff slope on a warped page.
                    // Keep both note values fixed when using a shorter shaft.
                    if (alias != null || u.beamCount() != 1) continue;
                    var frame = chordRestFrame(gray, raw, w, h, top.centerX(),
                            top.centerY() + u.staffStep() * .5f * gap, gap, left, right);
                    if (frame == null) continue;
                    g = frame.gap;
                    middle = frame.middle;
                    slope = frame.slope;
                    if (fittedDyadShaft(gray, raw, w, h, top, low, g, 32, 2.15f) == null) continue;
                }
                var open = registeredDyadRest(gray, raw, w, h, g, left, top.centerX(), top.centerX(),
                        middle, slope, m, bar);
                if (open == null || prior != null && prior.positionInMeasure() < u.positionInMeasure()
                        && Math.abs(open.positionInMeasure() - prior.positionInMeasure())
                        * (right - left) > .6f * g) continue;
                float center = right - 1.55f * g;
                float row = middle + slope * (center - top.centerX());
                float x = StaffRestSilhouette.tiltedQuarter(gray, raw, w, h, center, row, g, slope);
                // A stem can lean slightly relative to the rules. Require
                // the quarter to survive the same two-plane test after tilt.
                for (int sign = -1; !Float.isFinite(x) && sign <= 1; sign += 2) {
                    float tilt = slope + sign * .05f;
                    row = middle + tilt * (center - top.centerX());
                    x = StaffRestSilhouette.tiltedQuarter(gray, raw, w, h, center, row, g, tilt);
                }
                if (!Float.isFinite(x) || x - top.centerX() < 2.5f * g || prior != null
                        && prior.positionInMeasure() >= u.positionInMeasure()
                        && Math.abs(left + prior.positionInMeasure() * (right - left) - x) > .6f * g
                        || alias != null && (Math.abs(x - alias.head().centerX()) > .5f * g
                        || Math.abs(row - alias.head().centerY()) > 1.35f * g)) continue;
                if (changed == null) changed = new ArrayList<>(rests);
                if (prior != null) changed.remove(prior);
                var opening = prior != null && prior.durationBeats() == .5 ? prior : open;
                var ending = prior != null && prior.durationBeats() == 1 ? prior
                        : new ScoreRestEvent(m, (x - left) / (right - left), row / h, 2.8f * g / h, 0, 1, 1);
                changed.add(opening);
                changed.add(ending);
                var placement = new DyadRestPlacement(opening, ending, top.centerX(), middle, slope,
                        g, left, right - left);
                dyadRestFrames.put(top, placement);
                dyadRestFrames.put(low, placement);
                if (alias != null) {
                    heads.remove(alias.head());
                    notes.remove(end - 1);
                    joined.remove(end - 1);
                }
                if (tied) {
                    notes.set(a, u.withoutIncomingTie());
                    notes.set(b, l.withoutIncomingTie());
                    joined.set(a, new DetectedNote(notes.get(a), top, joined.get(a).staffGap()));
                    joined.set(b, new DetectedNote(notes.get(b), low, joined.get(b).staffGap()));
                } else if (u.beamCount() == 0) {
                    var event = u.withBeamAndStem(1, 1, 0);
                    notes.set(a, event);
                    joined.set(a, new DetectedNote(event, top, joined.get(a).staffGap()));
                }
                break;
            }
        }
        if (changed == null) return rests;
        changed.sort(Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return changed;
    }

    // Test a continuous double beam before the opening-rest check sums the bar.
    // Ledger ink can pull one low head down and inflate a two-column average.
    private static void confirmDyadRails(List<DetectedNote> joined, List<ScoreNoteEvent> notes,
            byte[] labels, byte[] ink, byte[] raw, int w, int h) {
        if (!sameRaster(labels,ink) || ink==raw || !sameRaster(ink,raw) || ink.length!=(long)w*h || joined.size()!=notes.size()) return;
        for (int i=0; i+3<notes.size(); i++) {
            var a=notes.get(i); var b=notes.get(i+1); var c=notes.get(i+2); var d=notes.get(i+3);
            boolean split = c.beamCount()==2 && d.beamCount()==2
                    && (a.beamCount()==1 && b.beamCount()==2 || a.beamCount()==2 && b.beamCount()==1);
            if (a.measureIndex()!=d.measureIndex() || a.staffCount()!=1
                    || !split && (a.beamCount()!=2 || b.beamCount()!=2 || c.beamCount()!=1 || d.beamCount()!=1)
                    || Math.max(a.staffStep(),b.staffStep())!=Math.max(c.staffStep(),d.staffStep())
                    || Math.min(a.staffStep(),b.staffStep())!=Math.min(c.staffStep(),d.staffStep())) continue;
            int steps=Math.abs(a.staffStep()-b.staffStep());
            if (steps<2 || steps>6) continue;
            boolean plain=true;
            for (int j=i; j<i+4; j++) {
                var n=notes.get(j);
                if (joined.get(j).event()!=n || !regularDenseBeamHead(n) || n.staffCount()!=1
                        || n.stemDirection()<0 || NoteOrnament.tremoloBeams(n.articulations())!=0) plain=false;
            }
            if (!plain) continue;
            int p=a.staffStep()>b.staffStep()?0:1, q=c.staffStep()>d.staffStep()?0:1;
            var u=joined.get(i+p).head(); var l=joined.get(i+1-p).head();
            var v=joined.get(i+2+q).head(); var r=joined.get(i+3-q).head();
            float g=2*(l.centerY()-u.centerY())/steps, last=2*(r.centerY()-v.centerY())/steps;
            // A tilted shaft may end at a staff crossing when traced from the lower
            // head. Verify both shafts and both continuous rails before rest ownership.
            if (split) {
                if (steps<3 || !(g>=9 && g<=24 && last>=.88f*g && last<=1.16f*g)
                        || !FlaggedDyadRails.pairedDyadRails(ink,raw,w,h,u,v,l,r,(g+last)*.5f)) continue;
            } else if (!(g>=9 && g<=24 && last>=.88f*g && last<=1.16f*g
                    && Math.abs(g-joined.get(i).staffGap())<.18f*g)
                    || v.centerX()<g || v.centerY()<g || v.centerX()>=w-g || v.centerY()>=h-g
                    || !FragmentedHeadRecovery.symbolOval(labels,ink,raw,w,Math.round(v.centerX()),Math.round(v.centerY()),
                            Math.round(.55f*g),Math.round(.4f*g))
                    || FlaggedDyadRails.sharedDyadLevel(ink,raw,w,h,u,v,l,r,g,false,48)!=2) continue;
            // A second split may precede the rest. Reuse the ordinary hook
            // proof on this pair before the rest check validates both attacks.
            if (split && i>=4 && notes.get(i-4).measureIndex()==a.measureIndex()
                    && (i==4 || notes.get(i-5).measureIndex()!=a.measureIndex())
                    && (i+4==notes.size() || notes.get(i+4).measureIndex()!=a.measureIndex())) {
                var repairs = new IdentityHashMap<Component, Integer>();
                FlaggedDyadRails.alignBeamedDyadPairs(joined.subList(i-4,i), notes.subList(i-4,i), ink, raw, w, h, repairs);
                for (int j=i-4; j<i; j++) {
                    var part=joined.get(j);
                    if (repairs.containsKey(part.head()))
                        joined.set(j,new DetectedNote(notes.get(j),part.head(),part.staffGap()));
                }
            }
            for (int j=split ? i : i+2; j<i+4; j++) {
                var n=joined.get(j);
                var fixed=n.event().withBeamAndStem(2,1,0);
                joined.set(j,new DetectedNote(fixed,n.head(),n.staffGap()));
                notes.set(j,fixed);
            }
        }
    }

    // A flagged eighth followed by three sixteenths can leave two different rests in
    // the same measure. Check both ink bodies before changing either slot.
    static List<ScoreRestEvent> mixedDyadRests(List<ScoreRestEvent> rests, List<ScoreNoteEvent> notes,
            List<MeasureRegion> bars, byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        return mixedDyadRests(rests, notes, bars, labels, gray, raw, w, h, null, null);
    }

    private static List<ScoreRestEvent> mixedDyadRests(List<ScoreRestEvent> rests, List<ScoreNoteEvent> notes,
            List<MeasureRegion> bars, byte[] labels, byte[] gray, byte[] raw, int w, int h,
            List<DetectedNote> joined, Map<Component, DyadRestPlacement> frames) {
        if (notes.size() < 8 || gray == raw || !sameRaster(gray, raw) || gray.length != (long) w * h
                || labels == null || labels.length != gray.length) return rests;
        List<ScoreRestEvent> result = null;
        for (int start = 0, end; start < notes.size(); start = end) {
            var a = notes.get(start);
            int m = a.measureIndex();
            end = start + 1;
            while (end < notes.size() && notes.get(end).measureIndex() == m) end++;
            if (end < notes.size() && notes.get(end).measureIndex() < m) return rests;
            if (end - start != 8 || m < 0 || m >= bars.size() || a.beamCount() != 1) continue;
            var bar = bars.get(m);
            float left = bar.left() * w, span = (bar.right() - bar.left()) * w;
            var b = notes.get(start + 1);
            int steps = b.staffStep() - a.staffStep();
            if (Math.abs(steps) < 2 || Math.abs(steps) > 6) continue;
            float gap = 2 * (a.pageY() - b.pageY()) * h / steps;
            float x = a.positionInMeasure() * span;
            if (!(gap >= 8 && gap <= 28 && x >= 2 * gap && x <= 4 * gap)) continue;
            float floor = a.pageY() * h + .5f * a.staffStep() * gap;
            var last = notes.get(end - 1);
            float slope = (last.pageY() * h + .5f * last.staffStep() * gap - floor)
                    / (last.positionInMeasure() * span - x);
            if (!(Math.abs(slope) <= .14f)) continue;
            boolean consistent = true;
            for (int i = start; i < end; i++) {
                var n = notes.get(i);
                float dx = (n.positionInMeasure() - notes.get(Math.max(start, i - 1)).positionInMeasure()) * span;
                boolean paired = (i - start) % 2 == 1;
                if (n.staffCount() != 1 || n.staffIndex() != 0 || n.crossStaffBeam() || n.stemDirection() < 0
                        || n.beamCount() != (i < start + 2 ? 1 : 2) || n.augmentationDots() != 0
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || n.boundaryTies() != 0 || n.tiedFromPrevious() && ((i - start) / 2) % 2 == 0
                        || n.tupletDivisor() != 1 || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || (n.articulations() & NoteOrnament.GRACE) != 0
                        || Math.abs(n.pageY() * h + .5f * n.staffStep() * gap - floor
                                - slope * (n.positionInMeasure() * span - x)) > .32f * gap
                        || paired && (Math.abs(dx) > .30f * gap || n.staffStep() == notes.get(i - 1).staffStep())
                        || !paired && i > start && (dx < 1.35f * gap || dx > 5.5f * gap)) {
                    consistent = false;
                    break;
                }
            }
            if (!consistent) continue;
            float p = notes.get(start + 3).positionInMeasure(), q = notes.get(start + 4).positionInMeasure();
            if ((q - p) * span < 3 * gap) continue;
            var glyph = RawBeamedTwoBulbRests.dyadPrefixInk(labels, gray, raw, w, h, left, x, floor, gap, true);
            if (glyph == null) continue;
            float opening = ((glyph.left() + glyph.right()) * .5f - left) / span;
            var inner = registeredDyadRest(gray, raw, w, h, gap, left + p * span, left + q * span,
                    left + x, floor - 2 * gap, slope, m, bar);
            if (inner == null || opening <= 0 || opening >= a.positionInMeasure()) continue;
            ScoreRestEvent first = null, second = null;
            for (var rest : rests) {
                if (rest.measureIndex() != m) continue;
                if (rest.staffCount() != 1 || rest.staffIndex() != 0 || rest.kind() != ScoreRestEvent.Kind.LITERAL) {
                    consistent = false;
                    break;
                }
                if (first == null && Math.abs(rest.positionInMeasure() - opening) * span <= .5f * gap
                        && (rest.durationBeats() == .25 || rest.durationBeats() == .5)) first = rest;
                else if (second == null && Math.abs(rest.positionInMeasure() - inner.positionInMeasure()) * span <= .5f * gap
                        && rest.durationBeats() == .5) second = rest;
                else {
                    consistent = false;
                    break;
                }
            }
            if (!consistent) continue;
            boolean complete = first != null && first.durationBeats() == .25 && second != null;
            if (!complete && result == null) result = new ArrayList<>(rests);
            if (first == null || first.durationBeats() != .25) {
                if (first != null) result.remove(first);
                first = new ScoreRestEvent(m, opening, (glyph.top() + glyph.bottom()) * .5f / h,
                        (glyph.bottom() - glyph.top() + 1f) / h, 0, 1, .25);
                result.add(first);
            }
            if (second == null) result.add(inner);
            if (frames != null && joined.size() == notes.size()) {
                var placement = new DyadRestPlacement(first, second == null ? inner : second,
                        left + x, floor - 2 * gap, slope, gap, left, span);
                for (int i = start; i < start + 4; i++)
                    if (joined.get(i).event() == notes.get(i)) frames.put(joined.get(i).head(), placement);
            }
        }
        if (result == null) return rests;
        result.sort(Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return result;
    }

    // A segmented rest bulb can borrow a beam from two surrounding dyads. Prove both
    // rest strokes, their staff and both stems before releasing any head ownership.
    private static List<ScoreRestEvent> releaseDyadRestBulbs(List<ScoreRestEvent> rests,
            List<ScoreNoteEvent> notes, List<DetectedNote> joined, List<Component> heads,
            CompactRestArbitration ownership, Map<Component, Component> carries, List<MeasureRegion> bars,
            byte[] gray, byte[] raw, int w, int h, Map<Component, DyadRestPlacement> frames) {
        if (notes.size() < 5 || joined.size() != notes.size() || gray == raw
                || !sameRaster(gray, raw) || gray.length != (long) w * h) return rests;
        List<ScoreRestEvent> edited = null;
        for (int end = notes.size(), start; end > 0; end = start) {
            start = end - 1;
            int m = notes.get(start).measureIndex();
            while (start > 0 && notes.get(start - 1).measureIndex() == m) start--;
            int count = end - start;
            if (m < 0 || m >= bars.size() || count != 5 && count != 6) continue;
            int b = end - 2, a = start + 1;
            float g = joined.get(a).staffGap();
            if (!(g >= 8 && g <= 24)) continue;
            var bar = bars.get(m);
            float left = bar.left() * w, span = (bar.right() - bar.left()) * w;
            if (span < 6 * g || span > 14 * g) continue;
            boolean valid = true;
            for (int i = start; i < end; i++) {
                var d = joined.get(i);
                var n = notes.get(i);
                var c = d.head();
                boolean bulb = i == start || count == 6 && i == b - 1;
                if (n != d.event() || n.staffCount() != 1 || n.staffIndex() != 0 || n.crossStaffBeam()
                        || n.stemDirection() < 0 || n.augmentationDots() != 0 || n.boundaryTies() != 0
                        || n.tiedFromPrevious() || n.tupletDivisor() != 1 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                        || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0 || (n.articulations() & NoteOrnament.GRACE) != 0
                        || carries.containsKey(c) || (bulb ? !ownership.mayRemove(c) || n.stemDirection() != 0
                            || c.area() > .75f * g * g || c.maxX() - c.minX() > g || c.maxY() - c.minY() > 1.55f * g
                            : n.beamCount() < 1 || n.beamCount() > 3 || n.unbeamedDurationBeats() != 0)) {
                    valid = false;
                    break;
                }
            }
            if (!valid) continue;
            if (joined.get(a).head().centerY() > joined.get(a+1).head().centerY()) a++;
            if (joined.get(b).head().centerY() > joined.get(b+1).head().centerY()) b++;
            var u = joined.get(a).head();
            var l = joined.get(2 * start + 3 - a).head();
            var v = joined.get(b).head();
            var r = joined.get(2 * end - 3 - b).head();
            float dx = v.centerX() - u.centerX();
            if (dx < 3 * g || dx > 6 * g || u.centerX() - left < 2.2f * g || left + span - v.centerX() < g
                    || Math.abs(u.centerX() - l.centerX()) > .25f * g || Math.abs(v.centerX() - r.centerX()) > .25f * g
                    || Math.abs(v.centerY() - u.centerY()) > .18f * dx
                    || Math.abs(l.centerY() - u.centerY() - g) > .2f * g || Math.abs(r.centerY() - v.centerY() - g) > .2f * g)
                continue;
            for (var rest : rests) if (rest.measureIndex() == m) valid = false;
            if (!valid) continue;
            float hint = .5f * (l.centerY() - u.centerY() + r.centerY() - v.centerY());
            var fit = PrintedDirectionStaff.printedRules(gray, w, h, u.centerX(), u.centerY(), hint);
            var original = PrintedDirectionStaff.printedRules(raw, w, h, u.centerX(), u.centerY(), hint);
            if (fit == null || original == null || Math.abs(fit[0] - original[0]) > .16f * g
                    || Math.abs(fit[1] - original[1]) > .07f * g || Math.abs(fit[0] - u.centerY()) > .18f * g
                    || Math.abs(fit[1] - hint) > .15f * g) continue;
            float gap = fit[1], slope = (v.centerY() - u.centerY()) / dx, middle = fit[0] - 2 * gap;
            if (!continuesDyadStaff(gray, raw, w, h, v.centerX(), v.centerY(), gap, (v.centerY() - fit[0]) / dx))
                continue;
            var first = fittedDyadShaft(gray, raw, w, h, u, l, gap, 32, 2.65f);
            var last = fittedDyadShaft(gray, raw, w, h, v, r, gap, 32, 2.65f);
            if (first == null || last == null || Math.abs(first.lean() - last.lean()) > .10f
                    || Math.abs(last.x() - first.x() - dx) > .32f * gap
                    || !FlaggedDyadRails.singleBeamCore(gray, w, h, first.x(), last.x(), u.centerY(), v.centerY(), gap, 3f)
                    || !FlaggedDyadRails.singleBeamCore(raw, w, h, first.x(), last.x(), u.centerY(), v.centerY(), gap, 3f)) continue;
            var opening = registeredDyadRest(gray, raw, w, h, gap, left, u.centerX(), u.centerX(), middle, slope, m, bar);
            var inner = registeredDyadRest(gray, raw, w, h, gap, u.centerX() + .85f * gap, v.centerX(),
                    u.centerX(), middle, slope, m, bar);
            if (opening == null || inner == null || !ownsDyadBulb(joined.get(start).head(), opening, left, span, h, gap)
                    || count == 6 && !ownsDyadBulb(joined.get(end-3).head(), inner, left, span, h, gap)) continue;
            if (edited == null) edited = new ArrayList<>(rests);
            edited.add(opening);
            edited.add(inner);
            var placement = new DyadRestPlacement(opening, inner, u.centerX(), middle, slope, gap, left, span);
            for (int i = end-1; i >= start; i--) {
                var c = joined.get(i).head();
                if (i == start || count == 6 && i == end-3) {
                    heads.remove(c);
                    notes.remove(i);
                    joined.remove(i);
                } else {
                    var event = notes.get(i).withStaffStep(i == a || i == b ? 0 : -2)
                            .withBeamAndStem(1, 1, 0);
                    notes.set(i, event);
                    joined.set(i, new DetectedNote(event, c, gap));
                    frames.put(c, placement);
                }
            }
        }
        if (edited == null) return rests;
        edited.sort(Comparator.comparingInt(ScoreRestEvent::measureIndex).thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return edited;
    }

    // Near a system end the full-width rule fitter can run off the paper.
    // Reject a change of pitch masquerading as tilt: every predicted rule
    // must continue through the second stem on both source planes.
    static boolean continuesDyadStaff(byte[] gray, byte[] raw, int w, int h,
            float x, float floor, float gap, float slope) {
        int left = Math.round(x - 1.75f * gap), right = Math.round(x + .78f * gap);
        if (left < 0 || right >= w || floor < 5 * gap || floor + gap >= h || Math.abs(slope) > .24f) return false;
        int spread = Math.round(.13f * gap);
        for (int line = 0; line < 5; line++) {
            boolean found = false;
            for (int offset = -spread; offset <= spread && !found; offset++) {
                int count = 0;
                for (int col = left; col <= right; col++) {
                    int row = Math.round(floor - line * gap + (col - x) * slope) + offset;
                    int at = row * w + col;
                    if ((gray[at] & 255) < 165 && (raw[at] & 255) < 175) count++;
                }
                found = count >= .85f * (right - left + 1);
            }
            if (!found) return false;
        }
        return true;
    }

    private static boolean ownsDyadBulb(Component c, ScoreRestEvent rest, float left, float span, int h, float gap) {
        return Math.abs(c.centerX() - left - rest.positionInMeasure() * span) <= .48f * gap
                && Math.abs(c.centerY() - rest.pageY() * h) <= .90f * gap;
    }

    // A beamlet which overlaps a staff line can resemble a tremolo crossing.
    // Resolve the entire pair of stems before assigning the written clock.
    private static List<ScoreRestEvent> verifyHookedDyads(List<DetectedNote> joined, List<ScoreNoteEvent> notes,
            List<ScoreRestEvent> rests, byte[] gray, byte[] raw, int w, int h, List<MeasureRegion> measures, byte[] labels) {
        if (joined.size() != notes.size() || gray == raw
                || !sameRaster(gray, raw) || gray.length != (long) w * h) return rests;
        List<ScoreRestEvent> recovered = null;
        outer: for (int first = 0, end; first < notes.size(); first = end) {
            int m = notes.get(first).measureIndex();
            end = first + 1;
            while (end < notes.size() && notes.get(end).measureIndex() == m) end++;
            if (end - first != 6) continue;
            // The final stem owns its cuts independently. Never borrow either
            // stroke to explain the first beam or rewrite a second voice.
            for (int i = first + 4; i < end; i++) {
                var tail = notes.get(i);
                if (tail.staffCount() != 1 || !StemAttachmentEvidence.plainStemMember(tail) || tail.stemDirection() != 1
                        || tail.beamCount() != 0 || NoteOrnament.tremoloBeams(tail.articulations()) != 2)
                    continue outer;
            }
            boolean disputed = false;
            for (int i = first; i < first + 4; i++) {
                var note = notes.get(i);
                int strokes = NoteOrnament.tremoloBeams(note.articulations());
                if (note != joined.get(i).event() || note.staffCount() != 1 || !StemAttachmentEvidence.plainStemMember(note)
                        || (i < first+2 && note.tiedFromPrevious()) || note.boundaryTies() != 0 || note.augmentationDots() != 0
                        || note.beamCount() < 1 || note.beamCount() > 2
                        || strokes != 0 && strokes != note.beamCount() + 1) continue outer;
                disputed |= strokes != 0;
            }
            boolean uncertainBeam = notes.get(first).beamCount() == notes.get(first+1).beamCount()
                    && (notes.get(first).beamCount() == 1 || notes.get(first+2).beamCount() == 2
                        || notes.get(first+3).beamCount() == 2);
            if (!disputed && !uncertainBeam) continue;
            boolean lead = false;
            for (var rest : rests) {
                if (rest.measureIndex() != m) continue;
                if (rest.positionInMeasure() > notes.get(first+3).positionInMeasure()) continue;
                if (lead || rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.durationBeats() != .25
                        || rest.staffCount() != 1 || rest.positionInMeasure() >= notes.get(first).positionInMeasure())
                    continue outer;
                lead = true;
            }
            if (!lead && (!uncertainBeam || m < 0 || m >= measures.size())) continue;
            int a = joined.get(first).head().centerY() < joined.get(first+1).head().centerY() ? first : first+1;
            int b = joined.get(first+2).head().centerY() < joined.get(first+3).head().centerY() ? first+2 : first+3;
            var u = joined.get(a).head();
            var l = joined.get(first*2+1-a).head();
            var v = joined.get(b).head();
            var r = joined.get(first*2+5-b).head();
            float g = joined.get(a).staffGap();
            // Two independently measured chord intervals can agree even when
            // curvature has compressed the fitted staff. Check both head widths
            // before using that scale for the beam and rest ink tests.
            int steps = Math.abs(notes.get(first).staffStep() - notes.get(first+1).staffStep());
            float measured = steps == 0 ? 0 : 2 * (l.centerY() - u.centerY()) / steps;
            if (uncertainBeam && measured > 1.14f*g && measured <= 1.6f*g
                    && steps == Math.abs(notes.get(first+2).staffStep() - notes.get(first+3).staffStep())
                    && Math.abs((r.centerY() - v.centerY()) - (l.centerY() - u.centerY())) <= .1f*measured
                    && Math.abs(u.maxX()-u.minX()+1 - 1.35f*measured) <= .2f*measured
                    && Math.abs(v.maxX()-v.minX()+1 - 1.35f*measured) <= .2f*measured) g = measured;
            float span = v.centerX() - u.centerX();
            if (!(g >= 8 && g <= 28 && span >= 1.85f*g && span <= 4*g)
                    || !parallelDyadRise(v.centerY()-u.centerY(), r.centerY()-l.centerY(), span)
                    || l.centerY()-u.centerY() < .8f*g || l.centerY()-u.centerY() > 3*g
                    || Math.abs((l.centerY()-u.centerY()) - (r.centerY()-v.centerY())) > .24f*g
                    || joined.get(first+4).head().centerX() - v.centerX() < 1.5f*g
                    || Math.abs(joined.get(first+4).head().centerX() - joined.get(first+5).head().centerX()) > .35f*g) continue;
            if (!hookedDyadPair(gray, raw, w, h, u, v, l, r, g)
                    && !hookedDyadPair(gray, raw, w, h, u, v, l, r, g*.95f)
                    && !hookedDyadPair(gray, raw, w, h, u, v, l, r, g*1.05f)
                    && !(uncertainBeam && measured >= .86f*g && measured <= 1.14f*g
                        && hookedDyadPair(gray, raw, w, h, u, v, l, r, measured*.95f))) continue;
            if (!lead) {
                var rest = RawBeamedTwoBulbRests.verifiedDyadLead(notes.subList(first, end), measures.get(m),
                        labels, gray, raw, w, h, measured);
                if (rest == null) continue;
                if (recovered == null) recovered = new ArrayList<>(rests);
                recovered.add(rest);
            }
            for (int i = first; i < first + 4; i++) {
                var n = notes.get(i);
                var written = n.withBeamAndStem(i < first+2 ? 2 : 1, 1, 0)
                        .withArticulations(NoteOrnament.withTremolo(n.articulations(), 0));
                var d = joined.get(i);
                joined.set(i, new DetectedNote(written, d.head(), d.staffGap()));
                notes.set(i, written);
            }
        }
        if (recovered == null) return rests;
        recovered.sort(Comparator.comparingInt(ScoreRestEvent::measureIndex).thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return recovered;
    }

    // Pool the two measurements only when the same incline is visible
    // across both heads. A subpixel mask offset can tilt one edge alone.
    static boolean parallelDyadRise(float top, float bottom, float span) {
        float limit = .14f * span;
        return Math.abs(top) <= limit && Math.abs(bottom) <= limit
                || Math.abs(top-bottom) <= .5f && Math.abs(top+bottom) <= 2*limit;
    }

    private static boolean hookedDyadPair(byte[] gray, byte[] raw, int w, int h, Component u, Component v,
            Component l, Component r, float gap) {
        if (!RawBeamedTwoBulbRests.ruledOpeningHook(gray, raw, w, h, u.centerX(), v.centerX(), u.centerY(), gap, true))
            return false;
        var a = fittedDyadShaft(gray, raw, w, h, u, l, gap, 32, 2.6f);
        var b = fittedDyadShaft(gray, raw, w, h, v, r, gap, 32, 2.6f);
        if (a == null || b == null || Math.abs(a.lean() - b.lean()) > .12f
                || Math.abs((b.x()-a.x()) - (v.centerX()-u.centerX())) > .33f*gap) return false;
        return cleanBeamShoulder(gray, raw, w, h, a.x(), a.lean(), u.centerY(), gap, false)
                && cleanBeamShoulder(gray, raw, w, h, b.x(), b.lean(), v.centerY(), gap, true);
    }

    static boolean cleanBeamShoulder(byte[] gray, byte[] raw, int w, int h, int shaft, float lean,
            float head, float gap, boolean ending) {
        if (!(gap >= 8 && gap <= 28 && Math.abs(lean) <= .18f && shaft >= 2*gap
                && shaft + 2*gap < w && head >= 4*gap && head + gap < h)
                || gray == raw || !sameRaster(gray, raw) || gray.length != (long) w*h) return false;
        int top = Math.round(head - 2.6f*gap), wing = Math.round(.43f*gap);
        int radius = Math.max(1, Math.round(.10f*gap));
        int run = 0;
        for (int y = top; y <= head - .8f*gap; y++) {
            int axis = shaft - Math.round((y-top)*lean);
            for (int slope = 3; slope <= 9; slope++)
                if (StemSlashEvidence.finiteCut(gray, raw, w, axis, y, gap, wing, radius, slope)
                        && StemSlashEvidence.cutCorner(gray, raw, w, axis, y, wing, 1)
                        && StemSlashEvidence.cutCorner(gray, raw, w, axis, y, wing, -1)) return false;
            int at = y*w + axis - wing;
            run = (gray[at]&255) < 140 && (raw[at]&255) < 140 ? run+1 : 0;
            if (ending && run >= .4f*gap) return false;
        }
        return true;
    }

    static List<ScoreRestEvent> openingDyadRests(List<ScoreRestEvent> rests,
            List<ScoreNoteEvent> result, List<DetectedNote> joined, List<Component> heads,
            CompactRestArbitration ownership, Map<Component, Component> carries,
            List<MeasureRegion> measures, byte[] labels, byte[] gray, byte[] annotationGray, int width, int height,
            Map<Component, DyadRestPlacement> dyadRestFrames) {
        rests = releaseDyadRestBulbs(rests, result, joined, heads, ownership, carries,
                measures, gray, annotationGray, width, height, dyadRestFrames);
        rests = restsAroundFlaggedDyads(rests, result, joined, heads, ownership, carries,
                measures, gray, annotationGray, width, height, dyadRestFrames);
        confirmDyadRails(joined,result,labels,gray,annotationGray,width,height);
        rests = mixedDyadRests(rests, result, measures, labels, gray, annotationGray, width, height,
                joined, dyadRestFrames);
        var hookedAttacks = new IdentityHashMap<ScoreNoteEvent, ScoreNoteEvent>();
        rests = RawBeamedTwoBulbRests.recoverOpeningDyadRests(
                rests, result, measures, labels, gray, annotationGray, width, height, hookedAttacks,
                (alias, gap) -> {
                    for (int i=0; i<joined.size(); i++) {
                        var d=joined.get(i);
                        if (d.event() != alias) continue;
                        var head=d.head();
                        if (i>=result.size() || result.get(i)!=alias || !ownership.mayRemove(head)
                                || carries.containsKey(head) || head.area()>.56f*gap*gap
                                || head.maxX()-head.minX()>gap || head.maxY()-head.minY()>.85f*gap) return false;
                        joined.remove(i);
                        result.remove(i);
                        heads.remove(head);
                        return true;
                    }
                    return false;
                });
        if (!hookedAttacks.isEmpty()) {
            for (int i = 0; i < joined.size(); i++) {
                var n = joined.get(i);
                var replacement = hookedAttacks.get(n.event());
                if (replacement == null) continue;
                joined.set(i, new DetectedNote(replacement, n.head(), n.staffGap()));
            }
            result.replaceAll(n -> hookedAttacks.getOrDefault(n, n));
        }
        return verifyHookedDyads(joined, result, rests, gray, annotationGray, width, height, measures, labels);
    }

    // A single bulb under the beam may inherit its ink as a second flag.
    // Replace only a lone interior rest corroborated by both registered slots.
    static List<ScoreRestEvent> reconcileDyadRestValues(List<DetectedNote> notes,
            List<MeasureRegion> bars, List<ScoreRestEvent> existing, byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        if (gray == raw || !sameRaster(gray, raw) || gray.length != (long) w * h) return existing;
        List<ScoreRestEvent> result = null;
        int start = 0;
        for (var rest : existing) {
            int m = rest.measureIndex();
            if (rest.staffCount() != 1 || rest.kind() != ScoreRestEvent.Kind.LITERAL
                    || rest.durationBeats() != .25 || m < 0 || m >= bars.size()) continue;
            if (start > 0 && notes.get(start - 1).event().measureIndex() >= m) start = 0;
            while (start < notes.size() && notes.get(start).event().measureIndex() < m) start++;
            int end = start;
            while (end < notes.size() && notes.get(end).event().measureIndex() == m) end++;
            if (end - start != 4 || notes.get(start + 1).event().positionInMeasure() >= rest.positionInMeasure()
                    || notes.get(start + 2).event().positionInMeasure() <= rest.positionInMeasure()) continue;
            var pair = pairedRestBulbs(notes.subList(start, end), bars.get(m), existing, labels, gray, raw, w, h);
            if (pair == null) continue;
            if (result == null) result = new ArrayList<>(existing);
            result.remove(rest);
            result.addAll(pair);
        }
        // A rest can separate two chords without a matching leading rest. Use
        // both stems as local staff anchors and demand the literal printed body.
        // Reserve bare two-chord measures for the paired-rest proof above.
        for (int i = 1; i + 3 < notes.size(); i++) {
            var a = notes.get(i);
            int m = a.event().measureIndex();
            var previous = notes.get(i - 1);
            if (previous.event().measureIndex() != m || previous.event().beamCount() < 1
                    || previous.event().staffCount() != 1 || previous.event().stemDirection() < 0
                    || m < 0 || m >= bars.size() || notes.get(i + 3).event().measureIndex() != m
                    || a.event().staffCount() != 1 || a.event().beamCount() != 1) continue;
            // A leading rest plus a short beamed run needs a joint reading of
            // both silences. Do not commit the inner one in isolation.
            if (previous.event().positionInMeasure() * (bars.get(m).right() - bars.get(m).left()) * w
                    > 1.65f * a.staffGap()) continue;
            var b = notes.get(i + 1);
            var c = notes.get(i + 2);
            var d = notes.get(i + 3);
            float g = a.staffGap(), x = a.head().centerX(), right = c.head().centerX();
            if (!(g >= 8 && g <= 24 && right - x >= 3 * g && right - x <= 6 * g)
                    || Math.abs(b.head().centerX() - x) > .27f * g || Math.abs(d.head().centerX() - right) > .27f * g
                    || x - previous.head().centerX() < g
                    || i + 4 < notes.size() && notes.get(i + 4).event().measureIndex() == m
                            && notes.get(i + 4).head().centerX() - right < g) continue;
            boolean supported = true;
            for (int j = i; j <= i + 3; j++) {
                var n = notes.get(j).event();
                if (n.staffCount() != 1 || !regularDenseBeamHead(n) || n.stemDirection() < 0
                        || n.beamCount() != 1 || n.tiedFromPrevious() || n.boundaryTies() != 0) supported = false;
            }
            if (!supported) continue;
            float leftMiddle = a.head().centerY() + (.5f * a.event().staffStep() - 2) * g;
            float rightMiddle = c.head().centerY() + (.5f * c.event().staffStep() - 2) * g;
            float slope = (rightMiddle - leftMiddle) / (right - x);
            if (Math.abs(slope) > .21f || Math.abs(a.event().staffStep() - b.event().staffStep()) < 2
                    || Math.abs(c.event().staffStep() - d.event().staffStep()) < 2
                    || Math.abs(b.head().centerY() + (.5f * b.event().staffStep() - 2) * g - leftMiddle) > .24f * g
                    || Math.abs(d.head().centerY() + (.5f * d.event().staffStep() - 2) * g - rightMiddle) > .24f * g)
                continue;
            var bar = bars.get(m);
            ScoreRestEvent prior = null;
            for (var r : result == null ? existing : result) {
                if (r.measureIndex() != m || r.positionInMeasure() <= a.event().positionInMeasure()
                        || r.positionInMeasure() >= c.event().positionInMeasure()) continue;
                if (prior != null || r.kind() != ScoreRestEvent.Kind.LITERAL
                        || r.durationBeats() != .25 || r.staffCount() != 1) supported = false;
                prior = r;
            }
            if (!supported) continue;
            var rest = registeredDyadRest(gray, raw, w, h, g, x, right, x, leftMiddle, slope, m, bar);
            if (rest == null || prior != null && Math.abs(prior.positionInMeasure() - rest.positionInMeasure())
                    * (bar.right() - bar.left()) * w > .5f * g) continue;
            if (result == null) result = new ArrayList<>(existing);
            if (prior != null) result.remove(prior);
            result.add(rest);
        }
        // Sparse chord measures can lose their only silence when there is
        // no second rest to validate against. Register from intact shafts.
        for (int i = 0, end; i < notes.size(); i = end) {
            int m = notes.get(i).event().measureIndex();
            end = i + 1;
            while (end < notes.size() && notes.get(end).event().measureIndex() == m) end++;
            if (m < 0 || m >= bars.size() || end - i < 2 || end - i > 5) continue;
            var current = result == null ? existing : result;
            var group = notes.subList(i, end);
            var found = end - i == 2 || end - i == 4
                    ? sparseChordRests(group, bars.get(m), current, gray, raw, w, h)
                    : List.<ScoreRestEvent>of();
            if (found.isEmpty())
                found = restsAroundChord(group, bars.get(m), current, gray, raw, w, h);
            if (found.isEmpty()) continue;
            if (result == null) result = new ArrayList<>(existing);
            result.removeIf(r -> r.measureIndex() == m);
            result.addAll(found);
        }
        if (result == null) return existing;
        result.sort(Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return result;
    }

    // An isolated short chord can have a printed silence on either side.
    // Require both silhouettes at the same staff scale, independent of the meter.
    private static List<ScoreRestEvent> restsAroundChord(List<DetectedNote> notes, MeasureRegion bar,
            List<ScoreRestEvent> rests, byte[] gray, byte[] raw, int w, int h) {
        var first = notes.get(0);
        int m = first.event().measureIndex();
        float g = first.staffGap(), x = first.head().centerX(), left = bar.left() * w, right = bar.right() * w;
        if (g < 8 || g > 24 || x - left < 2.9f*g || x - left > 4.5f*g
                || right - x < 3.4f*g || right - x > 6*g) return List.of();
        float mid = 0;
        for (var a : notes) {
            var n = a.event();
            if (n.staffCount() != 1 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.beamCount() != 2 || n.stemDirection() > 0 || n.augmentationDots() != 0
                    || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.tupletDivisor() != 1
                    || Math.abs(a.head().centerX() - x) > .32f*g || Math.abs(a.staffGap() - g) > .12f*g)
                return List.of();
            mid += a.head().centerY() + (.5f*n.staffStep() - 2)*g;
        }
        mid /= notes.size();
        for (var r : rests) if (r.measureIndex() == m) return List.of();
        float at = left + 1.45f*g;
        int q = releaseCenter(gray,w,h,mid,g,at,false,.86f);
        int other = releaseCenter(raw,w,h,mid,g,at,false,.86f);
        if (q < 0 || other < 0 || Math.abs(q-other) > .2f*g || x-q < 1.65f*g) return List.of();
        var tail = registeredDyadRest(gray,raw,w,h,g,x+.65f*g,right-.45f*g,x,mid,0,m,bar,1f,true,true);
        if (tail == null) return List.of();
        return List.of(new ScoreRestEvent(m,(q-left)/(right-left),mid/h,3*g/h,0,1,1),tail);
    }

    private static List<ScoreRestEvent> sparseChordRests(List<DetectedNote> notes, MeasureRegion bar,
            List<ScoreRestEvent> rests, byte[] gray, byte[] raw, int w, int h) {
        var first = notes.get(0);
        float g = first.staffGap(), x = first.head().centerX();
        int m = first.event().measureIndex();
        boolean leading = notes.size() == 4;
        float left = bar.left()*w, width = (bar.right()-bar.left())*w;
        if (!(g >= 8 && g <= 24 && (leading ? x-left >= 2*g && x-left <= 4*g : x-left < 2*g)))
            return List.of();
        ScoreRestEvent prior = null;
        for (var r : rests) {
            if (r.measureIndex() != m) continue;
            if (leading || prior != null || r.staffCount() != 1 || r.kind() != ScoreRestEvent.Kind.LITERAL
                    || r.durationBeats() != .125 || r.positionInMeasure() < .7f
                    || r.pageHeight()*h < 2.5f*g) return List.of();
            prior = r;
        }
        if (!leading && prior == null) return List.of();
        float mid = 0, slope = 0;
        for (int i = 0; i < notes.size(); i += 2) {
            var a = notes.get(i);
            var b = notes.get(i+1);
            if (a.head().centerY() > b.head().centerY()) { var temp = a; a = b; b = temp; }
            int steps = a.event().staffStep()-b.event().staffStep();
            if (steps < 2 || Math.abs(a.head().centerX()-b.head().centerX()) > .28f*g
                    || Math.abs(b.head().centerY()-a.head().centerY()-.5f*steps*g) > .48f*g) return List.of();
            for (int j = i; j <= i+1; j++) {
                var n = notes.get(j).event();
                if (!regularDenseBeamHead(n) || n.staffCount() != 1 || n.stemDirection() < 0
                        || n.tiedFromPrevious() && (!leading || i != 0) || n.boundaryTies() != 0
                        || n.beamCount() != (leading && i == 0 ? 0 : 1)) return List.of();
            }
            int shaft = Math.round(.5f*(a.head().centerX()+b.head().centerX())+.6f*g);
            if (!StemAttachmentEvidence.shaftBetween(gray,w,h,a.head(),b.head(),shaft,g))
                return List.of();
            float y = a.head().centerY() + (.5f*a.event().staffStep()-2)*g;
            if (i == 0) mid = y;
            else {
                float dx = a.head().centerX()-x;
                slope = (y-mid)/dx;
                if (dx < 1.7f*g || dx > 3.5f*g || Math.abs(slope) > .16f) return List.of();
            }
        }
        if (leading) {
            var rest = registeredDyadRest(gray,raw,w,h,g,left,x,x,mid,slope,m,bar);
            return rest == null ? List.of() : List.of(rest);
        }
        // Keep the terminal barline outside the quarter's shoulder profile.
        float at = left + width*prior.positionInMeasure();
        if (at-x < 4*g || Math.abs(prior.pageY()*h-mid) > .7f*g) return List.of();
        int center = releaseCenter(gray,w,h,mid,g,at,false,.74f);
        int original = releaseCenter(raw,w,h,mid,g,at,false,.74f);
        if (center < 0 || original < 0 || Math.abs(center-original) > .2f*g) return List.of();
        var rest = registeredDyadRest(gray,raw,w,h,g,x+g,at,x,mid,0,m,bar);
        if (rest == null) return List.of();
        return List.of(rest,new ScoreRestEvent(m,prior.positionInMeasure(),prior.pageY(),prior.pageHeight(),0,1,1));
    }

    // Two rest bulbs can each look like a stemless head. Considering either
    // alone leaves the other in the chord list and invalidates both dyads.
    // Resolve only the complete alternating figure before committing either.
    // On sloping lines a lowered eighth can be split into a bulb and a second
    // apparent head. Search both spaces from the two projected staff anchors.
    static List<ScoreRestEvent> registeredColumnRests(byte[] gray, byte[] raw, int w, int h, float gap,
            float x, float y, float other, float slope, int m, MeasureRegion bar, boolean beamed) {
        float middle = y - 2 * gap;
        var inner = registeredDyadRest(gray, raw, w, h, gap, x, other,
                x, middle, slope, m, bar);
        if (inner == null) return List.of();
        var outer = registeredDyadRest(gray, raw, w, h, gap, beamed ? bar.left() * w : other,
                beamed ? x : bar.right() * w + 1.06f * gap, x, middle, slope, m, bar);
        if (outer == null || outer.positionInMeasure() > 1) return List.of();
        return beamed ? List.of(outer, inner) : List.of(inner, outer);
    }

    // A level system can have two intact chords and no false heads to
    // discard. Verify the shafts and both rests without rewriting the chords.
    private static boolean uprightRestColumns(List<DetectedNote> notes, List<ScoreNoteEvent> result,
            MeasureRegion bar, List<ScoreRestEvent> existing, List<ScoreRestEvent> recovered,
            byte[] gray, byte[] raw, int w, int h) {
        var first = notes.get(0);
        float gap = first.staffGap();
        if (!(gap >= 8 && gap <= 24)) return false;
        int split = -1;
        for (int i = 0; i < notes.size(); i++) {
            var current = notes.get(i);
            var n = current.event();
            if (n != result.get(i) || n.staffCount() != 1 || !regularDenseBeamHead(n)
                    || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.beamCount() != 1
                    || n.stemDirection() < 0 || Math.abs(current.staffGap()-gap) > .10f*gap) return false;
            if (i == 0) continue;
            var previous = notes.get(i-1);
            float dx = current.head().centerX() - previous.head().centerX();
            if (dx > 3*gap && dx < 8*gap && split < 0) {
                split = i;
                continue;
            }
            int steps = n.staffStep() - previous.event().staffStep();
            if (steps < 2 || Math.abs(dx) > .24f*gap
                    || Math.abs(previous.head().centerY()-current.head().centerY()-.5f*steps*gap) > .24f*gap)
                return false;
            int x = Math.round((current.head().centerX()+previous.head().centerX())*.5f+.60f*gap);
            if (!StemAttachmentEvidence.shaftBetween(gray,w,h,current.head(),previous.head(),x,gap)
                    || !StemAttachmentEvidence.shaftBetween(raw,w,h,current.head(),previous.head(),x,gap)) return false;
        }
        if (split < 2 || notes.size()-split < 2) return false;
        var second = notes.get(split);
        float y = first.head().centerY() + .5f*gap*first.event().staffStep();
        float other = second.head().centerY() + .5f*gap*second.event().staffStep();
        float slope = (other-y)/(second.head().centerX()-first.head().centerX());
        if (!(Math.abs(slope) < .05f)) return false;
        int m = first.event().measureIndex();
        for (var rest : existing) if (rest.measureIndex() == m) return false;
        var pair = registeredColumnRests(gray,raw,w,h,gap,first.head().centerX(),y,second.head().centerX(),slope,m,bar,false);
        if (pair.isEmpty()) return false;
        recovered.addAll(pair);
        return true;
    }

    // A single rail joins the dyads across a rest. With detached flags the
    // outer rest follows the second column. Require both rests before changing any head.
    private static boolean tiltedRestColumns(List<DetectedNote> notes, List<ScoreNoteEvent> result,
            MeasureRegion bar, List<ScoreRestEvent> existing, CompactRestArbitration ownership,
            Map<Component, Component> carried, List<DetectedNote> aliases, List<ScoreRestEvent> recovered,
            byte[] gray, byte[] raw, int w, int h) {
        if (uprightRestColumns(notes,result,bar,existing,recovered,gray,raw,w,h)) return true;
        int first = -1, last = -1;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i).event();
            if (n.staffCount() != 1 || !regularDenseBeamHead(n) || n.tiedFromPrevious() || n.boundaryTies() != 0
                    || result.get(i) != n) return false;
            if (n.staffStep() != 0) continue;
            if (i == 0 || last >= 0) return false;
            if (first < 0) first = i;
            else last = i;
        }
        if (last < first + 2 || first < 1) return false;
        int low = notes.get(first - 1).event().staffStep();
        if ((low != -2 && low != -5) || notes.get(last - 1).event().staffStep() != low) return false;
        var a = notes.get(first).head();
        var b = notes.get(last).head();
        var c = notes.get(first - 1).head();
        var d = notes.get(last - 1).head();
        float gap = (c.centerY() - a.centerY() + d.centerY() - b.centerY()) / -low;
        float dx = b.centerX() - a.centerX(), slope = (b.centerY() - a.centerY()) / dx;
        float nominal = (notes.get(first).staffGap() + notes.get(last).staffGap()) * .5f;
        if (Math.abs(gap - nominal) > gap * .16f) {
            if (nominal >= gap || !(gap >= 8 && gap <= 24 && slope >= .05f && slope <= .23f)) return false;
            float local = dyadRuleGap(gray, raw, w, h, a.centerX(), a.centerY(), b.centerX(), gap, slope, 0);
            if (Math.abs(gap - local) > .12f * gap) return false;
            gap = local;
        } else gap = (gap + nominal) * .5f;
        if (!(gap >= 8 && gap <= 24 && dx > 3 * gap && dx < 8 * gap && slope >= .05f && slope <= .23f)
                || Math.abs(c.centerY() - a.centerY() - d.centerY() + b.centerY()) > gap * .23f
                || !PrintedPitchSteps.tiltedColumnInk(raw, gray, w, h, a, c, gap)
                || !PrintedPitchSteps.tiltedColumnInk(raw, gray, w, h, b, d, gap)) return false;
        int m = notes.get(first).event().measureIndex();
        for (var rest : existing) if (rest.measureIndex() == m) return false;
        boolean beamed = low == -2;
        if (beamed) {
            int x = Math.round(a.centerX() + gap), end = Math.round(b.centerX() + gap);
            if (!FlaggedDyadRails.singleBeamCore(gray, w, h, x, end, a.centerY(), b.centerY(), gap)
                    || !FlaggedDyadRails.singleBeamCore(raw, w, h, x, end, a.centerY(), b.centerY(), gap)) return false;
        } else {
            if (last + 1 >= notes.size() || notes.get(last + 1).event().staffStep() != 5
                    || notes.get(first).event().beamCount() != 1 || notes.get(last + 1).event().beamCount() != 1) return false;
            var top = notes.get(last + 1).head();
            if (Math.abs(b.centerY() - top.centerY() - 2.5f * gap) > gap * .24f
                    || !PrintedPitchSteps.tiltedColumnInk(raw, gray, w, h, top, d, gap)) return false;
        }
        var pair = registeredColumnRests(gray, raw, w, h, gap, a.centerX(), a.centerY(), b.centerX(), slope, m, bar, beamed);
        if (pair.isEmpty()) return false;
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.get(i);
            if (i == first || i == first - 1 || i == last || i == last - 1 || !beamed && i == last + 1) continue;
            var n = note.event();
            var rest = pair.get((i < first || i > last) == beamed ? 0 : 1);
            if (Math.abs(n.positionInMeasure() - rest.positionInMeasure()) * w * (bar.right() - bar.left()) > .58f * gap
                    || Math.abs(note.head().centerY() - rest.pageY() * h) > gap || note.head().area() > .75f * gap * gap
                    || !ownership.mayRemove(note.head()) || carried.containsKey(note.head())
                    || n.articulations() != 0 || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) return false;
        }
        recovered.addAll(pair);
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.get(i);
            if (i == first || i == first - 1 || i == last || i == last - 1 || !beamed && i == last + 1) {
                float pos = result.get(i <= first ? first : last).positionInMeasure();
                var n = note.event().withBeamCount(1).withStemDirection(1).withPositionInMeasure(pos);
                result.set(i, n);
                notes.set(i, new DetectedNote(n, note.head(), note.staffGap()));
            } else aliases.add(note);
        }
        return true;
    }

    // A measured repeat can leave a head mask on the single slash. Confirm the
    // shared shaft, paired staccatos and intervening rest before claiming any mask.
    private static boolean repeatedDyad(List<DetectedNote> notes, List<ScoreNoteEvent> result,
            MeasureRegion bar, List<ScoreRestEvent> existing, CompactRestArbitration ownership,
            Map<Component, Component> carried, List<DetectedNote> aliases, List<ScoreRestEvent> recovered,
            byte[] gray, byte[] raw, int w, int h) {
        int j = notes.size() - 2;
        var a = notes.get(0);
        var b = notes.get(1);
        var c = notes.get(j);
        var d = notes.get(j + 1);
        if (a.head().centerY() < b.head().centerY()) { var t = a; a = b; b = t; }
        if (c.head().centerY() < d.head().centerY()) { var t = c; c = d; d = t; }
        int span = b.event().staffStep() - a.event().staffStep();
        int end = d.event().staffStep() - c.event().staffStep();
        if (span < 3 || span > 7 || end < 3 || end > 7 || c.event().beamCount() != 1 || d.event().beamCount() != 1)
            return false;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i).event();
            if (n.staffCount() != 1 || !regularDenseBeamHead(n) || n.boundaryTies() != 0
                    || n.tiedFromPrevious() || n.stemDirection() < 0 || n != result.get(i)) return false;
        }
        float g = 2 * (a.head().centerY() - b.head().centerY()) / span;
        float x = b.head().centerX(), y = b.head().centerY(), dx = d.head().centerX() - x;
        if (!(g >= 8 && g <= 24 && dx > 3.2f * g && dx < 9 * g)
                || Math.abs(g - 2 * (c.head().centerY() - d.head().centerY()) / end) > .12f * g
                || Math.abs(a.head().centerX() - x) > .26f * g || Math.abs(c.head().centerX() - d.head().centerX()) > .26f * g)
            return false;
        if (!twinStaccatos(gray, w, h, a.head().centerX(), a.head().centerY(), g)
                || !twinStaccatos(raw, w, h, a.head().centerX(), a.head().centerY(), g)) return false;
        var stem = attachedRawStem(gray, w, h, b.head(), g);
        var lower = attachedRawStem(raw, w, h, a.head(), g);
        if (stem == null || lower == null || stem[2] != -1 || lower[2] != -1
                || Math.abs(stem[0] - lower[0]) > .3f * g || Math.abs(stem[1] - lower[1]) > .32f * g
                || !repeatShaftRise(y, stem[1], lower[1], g)) return false;
        int strike = -1;
        for (int u = Math.min(stem[0], lower[0]) - 1; u <= Math.max(stem[0], lower[0]) + 1; u++) {
            if (slashedRepeat(gray, w, h, u, y, g) && slashedRepeat(raw, w, h, u, y, g)) {
                strike = u;
                break;
            }
        }
        if (strike < 0) return false;
        if (j == 3) {
            var mask = notes.get(2);
            if (!ownership.mayRemove(mask.head()) || carried.containsKey(mask.head())
                    || mask.event().writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || Math.abs(mask.head().centerX() - strike) > .35f * g
                    || Math.abs(mask.head().centerY() - y + 1.85f * g) > .5f * g
                    || mask.head().area() > g * g || attachedRawStem(gray, w, h, mask.head(), g) != null) return false;
        }
        float middle = y + (.5f * b.event().staffStep() - 2) * g;
        float slope = (d.head().centerY() + (.5f * d.event().staffStep() - 2) * g - middle) / dx;
        if (Math.abs(slope) > .20f) return false;
        int m = a.event().measureIndex();
        var rest = registeredDyadRest(gray, raw, w, h, g, x + .85f * g, d.head().centerX(),
                x, middle, slope, m, bar);
        if (rest == null) return false;
        boolean found = false;
        for (var r : existing) if (r.measureIndex() == m) {
            if (found || r.durationBeats() != .5 || r.staffCount() != 1
                    || Math.abs(r.positionInMeasure() - rest.positionInMeasure()) * (bar.right() - bar.left()) * w > .5f * g)
                return false;
            found = true;
        }
        if (!found) recovered.add(rest);
        if (j == 3) aliases.add(notes.get(2));
        for (int i = 0; i < 2; i++) {
            var note = notes.get(i);
            var n = note.event().withBeamAndStem(0, 1, ScoreNoteEvent.DURATION_QUARTER)
                    .withArticulations(NoteOrnament.withTremolo(note.event().articulations(), 1))
                    .withFollowingRest(.5f);
            result.set(i, n);
            notes.set(i, new DetectedNote(n, note.head(), note.staffGap()));
        }
        return true;
    }

    static boolean repeatShaftRise(float y, int tip, int observed, float gap) {
        // A threshold crossing is quantized to a pixel row. Only admit
        // the half-pixel margin when the original reaches full height.
        float rise = y-tip;
        return rise <= 4.5f*gap && (rise >= 2.7f*gap
                || rise+.5f >= 2.7f*gap && y-observed >= 2.7f*gap);
    }

    static boolean twinStaccatos(byte[] ink, int w, int h, float x, float y, float g) {
        var dots = PrintedTempoInk.scanCompleteComponents(ink, w, h, Math.round(x - 1.2f * g),
                Math.round(x + 1.2f * g), Math.round(y + .48f * g), Math.round(y + 1.72f * g));
        PrintedTempoInk first = null, second = null;
        for (var dot : dots) {
            if (dot.area < .045f * g * g || dot.area > .39f * g * g
                    || dot.height() > .72f * g || dot.width() > .72f * g
                    || Math.abs((dot.top + dot.bottom) * .5f - y - g) > g * .28f) continue;
            if (first == null) first = dot;
            else if (second == null) second = dot;
            else return false;
        }
        if (second == null) return false;
        float u = (first.left + first.right) * .5f, v = (second.left + second.right) * .5f;
        return Math.abs(u - v) >= g * .50f && Math.abs(u - v) <= g * .95f
                && Math.abs((u + v) * .5f - x) < .25f * g
                && Math.abs(first.top + first.bottom - second.top - second.bottom) <= .42f * g;
    }

    static boolean slashedRepeat(byte[] ink, int w, int h, int x, float y, float g) {
        int start = Math.round(y - 2.85f * g), end = Math.round(y - .75f * g);
        if (start < 0 || end >= h || x < g + 1 || x + g + 1 >= w) return false;
        int wing = Math.round(.33f * g), edge = Math.round(.78f * g);
        float left = 0;
        for (int side = -1; side <= 1; side += 2) {
            int n = 0, sum = 0;
            for (int j = start; j < end; j++) {
                int at = j * w + x;
                int paper = 0;
                for (int i = edge; i <= Math.round(g); i++) paper = Math.max(paper, ink[at + side * i] & 255);
                if (paper - (ink[at + side * wing] & 255) < 54) continue;
                sum += j;
                n++;
            }
            if (n < .30f * g || n > Math.round(.94f * g)) return false;
            float center = (float) sum / n;
            if (Math.abs(center - y + 1.85f * g) > .49f * g) return false;
            if (side < 0) left = center;
            else return left - center > .14f * g && left - center < .68f * g;
        }
        return false;
    }

    static void pairedRestBulbs(List<DetectedNote> printed, List<ScoreNoteEvent> result, List<MeasureRegion> bars,
            List<ScoreRestEvent> existing, CompactRestArbitration ownership, Map<Component, Component> carried,
            List<DetectedNote> aliases, List<ScoreRestEvent> recovered, byte[] gray, byte[] raw, int w, int h) {
        if (gray == raw || !sameRaster(gray, raw) || gray.length != (long) w * h) return;
        for (int start = 0, end; start < printed.size(); start = end) {
            int m = printed.get(start).event().measureIndex();
            end = start + 1;
            while (end < printed.size() && printed.get(end).event().measureIndex() == m) end++;
            if (end - start >= 4 && end - start <= 8 && m >= 0 && m < bars.size()
                    && result.size() == printed.size() && tiltedRestColumns(printed.subList(start, end),
                            result.subList(start, end), bars.get(m), existing, ownership, carried,
                            aliases, recovered, gray, raw, w, h)) continue;
            if ((end - start == 4 || end - start == 5) && m >= 0 && m < bars.size()
                    && result.size() == printed.size() && repeatedDyad(printed.subList(start, end),
                            result.subList(start, end), bars.get(m), existing, ownership, carried,
                            aliases, recovered, gray, raw, w, h)) continue;
            if (end - start != 6 || m < 0 || m >= bars.size()) continue;
            var first = printed.get(start);
            var second = printed.get(start + 3);
            if (first.event().stemDirection() != 0 || second.event().stemDirection() != 0
                    || !ownership.mayRemove(first.head()) || !ownership.mayRemove(second.head())
                    || carried.containsKey(first.head()) || carried.containsKey(second.head())) continue;
            var pair = pairedRestBulbs(printed.subList(start, end), bars.get(m), existing, gray, raw, w, h);
            if (pair == null) continue;
            aliases.add(first);
            aliases.add(second);
            recovered.addAll(pair);
        }
    }

    private static List<ScoreRestEvent> pairedRestBulbs(List<DetectedNote> group, MeasureRegion bar,
            List<ScoreRestEvent> existing, byte[] gray, byte[] raw, int w, int h) {
        return pairedRestBulbs(group, bar, existing, null, gray, raw, w, h);
    }

    private static List<ScoreRestEvent> pairedRestBulbs(List<DetectedNote> group, MeasureRegion bar,
            List<ScoreRestEvent> existing, byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        boolean aliases = group.size() == 6;
        int m = group.get(0).event().measureIndex();
        for (int i = 0; i < group.size(); i++) {
            var n = group.get(i).event();
            if (n.staffCount() != 1 || !regularDenseBeamHead(n) || n.tiedFromPrevious() && (aliases || i < 2)
                    || n.boundaryTies() != 0) return null;
            if (aliases && (i == 0 || i == 3)) {
                if (n.stemDirection() != 0 || n.beamCount() > 1 || n.articulations() != 0
                        || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || n.unbeamedDurationBeats() != (n.beamCount() == 0 ? 1 : 0)) return null;
            } else {
                if (n.stemDirection() < 0 || n.beamCount() != 1 || n.unbeamedDurationBeats() != 0) return null;
                // The final stem metadata is assigned only after rest ownership.
                var note = group.get(i);
                float x = note.head().centerX(), y = note.head().centerY();
                if (n.stemDirection() == 0 && PrintedStemDirection.detect(gray, w, h, x, y, note.staffGap()) != 1
                        || PrintedStemDirection.detect(raw, w, h, x, y, note.staffGap()) < 0) return null;
            }
        }
        ScoreRestEvent claimed = null;
        for (var rest : existing) if (rest.measureIndex() == m) {
            if (aliases || claimed != null || rest.staffCount() != 1 || rest.durationBeats() != .25) return null;
            claimed = rest;
        }
        int i = aliases ? 1 : 0, j = group.size() - 2;
        int a = group.get(i).head().centerY() < group.get(i + 1).head().centerY() ? i : i + 1;
        int b = group.get(j).head().centerY() < group.get(j + 1).head().centerY() ? j : j + 1;
        var first = group.get(a);
        var last = group.get(b);
        var low = group.get(2 * i + 1 - a);
        var end = group.get(2 * j + 1 - b);
        int high = first.event().staffStep(), interval = high - low.event().staffStep();
        if (interval < 2 || interval > 6 || high != last.event().staffStep()
                || low.event().staffStep() != end.event().staffStep()) return null;
        float gap = (low.head().centerY() - first.head().centerY() + end.head().centerY() - last.head().centerY()) / interval;
        float x = first.head().centerX(), dx = last.head().centerX() - x;
        if (!(gap >= 8 && gap <= 24 && dx > 3 * gap && dx < 10 * gap)
                || Math.abs(x - low.head().centerX()) > gap * .53f
                || Math.abs(last.head().centerX() - end.head().centerX()) > gap * .53f
                || Math.abs(first.head().centerY() - last.head().centerY()) > dx * .35f) return null;
        float slope = (last.head().centerY() - first.head().centerY()) / dx;
        float middle = first.head().centerY() + (high * .5f - 2) * gap;
        var lead = registeredDyadRest(gray, raw, w, h, gap, bar.left() * w, x, x, middle, slope, m, bar);
        // A tilted chord or displaced lower head can overstate line spacing.
        // At the measured scale require the labelled entrance and the complete
        // inner contour. Never use a scale retry to claim a pitched component.
        if (lead == null && !aliases && labels != null && labels.length == gray.length) {
            float local = dyadRuleGap(gray, raw, w, h, x, first.head().centerY(), last.head().centerX(), gap, slope, high);
            if (local >= 8 && local <= 24 && local != gap) {
                gap = local;
                middle = first.head().centerY() + (high * .5f - 2) * gap;
                lead = dyadRest(labels, gray, raw, w, h, gap, bar.left() * w, x, x, middle, slope, m, bar, false);
            }
        }
        if (lead == null || aliases && !ownsRestBulb(group.get(0), lead, bar, gap, gray, raw, w, h)) return null;
        var inner = registeredDyadRest(gray, raw, w, h, gap, x + .85f * gap, last.head().centerX(), x, middle, slope, m, bar);
        if (inner == null) return null;
        if (aliases) {
            if (!ownsRestBulb(group.get(3), inner, bar, gap, gray, raw, w, h)) return null;
        } else if (claimed == null || Math.abs(inner.positionInMeasure() - claimed.positionInMeasure())
                * w * (bar.right() - bar.left()) > .6f * gap
                || Math.abs(inner.pageY() - claimed.pageY()) * h > gap) return null;
        return List.of(lead, inner);
    }

    private static boolean ownsRestBulb(DetectedNote note, ScoreRestEvent rest, MeasureRegion bar,
            float gap, byte[] gray, byte[] raw, int w, int h) {
        var head = note.head();
        float x = w * (bar.left() + (bar.right() - bar.left()) * rest.positionInMeasure());
        return Math.abs(head.centerX() - x) <= gap * .60f
                && Math.abs(rest.pageY() * h - head.centerY() - gap * .5f) <= gap * .4f
                && head.area() < gap * gap && head.maxX() - head.minX() < gap * 1.3f
                && head.maxY() - head.minY() < gap * 1.15f
                && attachedRawStem(gray, w, h, head, gap) == null
                && attachedRawStem(raw, w, h, head, gap) == null;
    }

    // A bulb touching a staff rule may be proposed as the only stemless
    // member among complete dyads. Exchange it only for an isolated
    // rest at the same point, independently registered on both rasters.
    static List<ScoreRestEvent> dyadBulbRest(DetectedNote alias, List<DetectedNote> notes,
            List<MeasureRegion> bars, List<ScoreRestEvent> rests, byte[] gray, byte[] raw, int w, int h) {
        var n = alias.event();
        int m = n.measureIndex();
        float gap = alias.staffGap();
        boolean extended = n.staffStep() == 6 || n.beamCount() > 1;
        if (n.staffCount() != 1 || n.stemDirection() != 0 || n.beamCount() > 2
                || n.staffStep() < 3 || n.staffStep() > 6 || !regularDenseBeamHead(n)
                || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || n.articulations() != 0 || n.tiedFromPrevious() || n.boundaryTies() != 0
                || m < 0 || m >= bars.size() || !(gap >= 8 && gap <= 24)
                || gray == raw || !sameRaster(gray, raw) || gray.length != (long) w * h) return null;
        var bar = bars.get(m);
        float x = alias.head().centerX(), y = alias.head().centerY();
        float span = (bar.right() - bar.left()) * w;
        if (span < 5 * gap || x < 3 * gap || x + 3 * gap >= w) return null;
        ScoreRestEvent anchor = null;
        for (var rest : rests) {
            if (rest.measureIndex() != m) continue;
            if (anchor != null || rest.staffCount() != 1 || rest.durationBeats() != .5
                    && (rest.durationBeats() != .25 || rest.kind() != ScoreRestEvent.Kind.LITERAL)
                    || Math.abs(rest.positionInMeasure() - n.positionInMeasure()) * span < gap) return null;
            anchor = rest;
        }
        DetectedNote previous = null, first = null, last = null, prior = null;
        boolean mixed = anchor != null && anchor.durationBeats() == .25;
        DetectedNote beforeHead = null, afterHead = null;
        int columns = 0;
        float sum = 0;
        for (var peer : notes) {
            if (peer == alias || peer.event().measureIndex() != m) continue;
            var e = peer.event();
            if (e.staffCount() != 1 || e.stemDirection() < 0 || !regularDenseBeamHead(e)
                    || !mixed && (extended || n.staffStep() == 4) && e.beamCount() != 1
                    || mixed && (e.beamCount() < 1 || e.beamCount() > 2 || e.tiedFromPrevious())
                    || Math.abs(peer.head().centerX() - x) < 1.05f * gap) return null;
            if (previous == null) {
                previous = peer;
                continue;
            }
            int distance = Math.abs(previous.event().staffStep() - e.staffStep());
            if (distance < 2 || distance > 6
                    || Math.abs(previous.head().centerX() - peer.head().centerX()) > .60f * gap) return null;
            float local = 2 * Math.abs(previous.head().centerY() - peer.head().centerY()) / distance;
            if (!(local >= .72f * gap && local <= 1.35f * gap)) return null;
            prior = last;
            last = previous.head().centerY() < peer.head().centerY() ? previous : peer;
            if (mixed) {
                if (previous.event().beamCount() != e.beamCount()) return null;
                if (last.head().centerX() < x) beforeHead = last;
                else if (afterHead == null) afterHead = last;
            }
            if (first == null) first = last;
            sum += local;
            columns++;
            previous = null;
        }
        // A printed opening sixteenth may precede another rest between
        // beamed chords. Use the nearest columns, even when the pitch changes.
        if (mixed) {
            if (previous != null || columns < 2 || columns > 4 || beforeHead == null || afterHead == null
                    || anchor.positionInMeasure() >= first.event().positionInMeasure()
                    || alias.head().area() > .4f*gap*gap) return null;
            float left = beforeHead.head().centerX(), right = afterHead.head().centerX();
            float mid = beforeHead.head().centerY() + (.5f*beforeHead.event().staffStep()-2)*gap;
            float end = afterHead.head().centerY() + (.5f*afterHead.event().staffStep()-2)*gap;
            float slope = (end-mid)/(right-left);
            if (right-left < 3*gap || right-left > 6*gap || Math.abs(slope) > .18f) return null;
            var rest = registeredDyadRest(gray, raw, w, h, gap, left+.85f*gap, right, left, mid, slope, m, bar);
            return rest != null && ownsRestBulb(alias,rest,bar,gap,gray,raw,w,h) ? List.of(rest) : null;
        }
        if (previous != null || columns < 2 || columns > 3) return null;
        float start = first.head().centerX(), end = last.head().centerX();
        boolean lead = x < start;
        if (end - start < 3 * gap || !lead && (x <= prior.head().centerX() || x >= end)) return null;
        // A small bulb touching the middle line can be centred on the line.
        // Require matching dyads and both rests at the measured rule spacing.
        // Only claim a higher bulb or extra flag when both printed rests are present.
        if (extended) {
            if (!lead || columns != 2 || anchor != null || first.event().staffStep() != last.event().staffStep()) return null;
            float slope = (last.head().centerY() - first.head().centerY()) / (end - start);
            if (Math.abs(slope) > .25f) return null;
            float local = sum / columns;
            float axis = first.head().centerY() + (first.event().staffStep() * .5f - 2) * local;
            var before = registeredDyadRest(gray, raw, w, h, local, bar.left() * w, start,
                    start, axis, slope, m, bar);
            if (before == null || !ownsRestBulb(alias, before, bar, local, gray, raw, w, h)) return null;
            var inner = registeredDyadRest(gray, raw, w, h, local, start + .85f * local, end,
                    start, axis, slope, m, bar);
            return inner == null ? null : List.of(before, inner);
        }
        if (n.staffStep() == 4) {
            if (lead || columns != 2 || anchor != null || n.beamCount() != 0
                    || n.unbeamedDurationBeats() != 1 || alias.head().area() > gap * gap * .45f
                    || first.event().staffStep() != last.event().staffStep()) return null;
            float slope = (last.head().centerY() - first.head().centerY()) / (end - start);
            if (Math.abs(slope) > .25f) return null;
            float local = dyadRuleGap(gray, raw, w, h, start, first.head().centerY(), end, sum / columns,
                    slope, first.event().staffStep());
            if (local < 7 || local > 24) return null;
            float axis = first.head().centerY() + (first.event().staffStep() * .5f - 2) * local;
            var inner = registeredDyadRest(gray, raw, w, h, local, start + .85f * local, end,
                    start, axis, slope, m, bar);
            if (inner == null || !ownsRestBulb(alias, inner, bar, local, gray, raw, w, h)) return null;
            var before = registeredDyadRest(gray, raw, w, h, local, bar.left() * w, start,
                    start, axis, slope, m, bar);
            return before == null ? null : List.of(before, inner);
        }
        var rest = registeredDyadRest(gray, raw, w, h, gap, x - .92f * gap, x + 1.85f * gap,
                x, y + .5f * gap, 0, m, bar);
        if (rest == null || Math.abs(rest.pageY() * h - y - gap * .5f) > .4f * gap) return null;
        // Confirm a complementary printed rest in the other gap, keeping any
        // previously recognised rest and its original coordinates.
        float local = sum / columns;
        float left = lead ? prior.head().centerX() + .85f * local : bar.left() * w;
        float right = lead ? end : start;
        if (anchor != null) {
            float at = bar.left() * w + span * anchor.positionInMeasure();
            return left < at && at < right ? List.of(rest) : null;
        }
        float middle = first.head().centerY() + (first.event().staffStep() * .5f - 2) * local;
        float finish = last.head().centerY() + (last.event().staffStep() * .5f - 2) * local;
        float slope = (finish - middle) / (end - start);
        if (Math.abs(slope) > .4f || local < 7 || local > 24) return null;
        var partner = registeredDyadRest(gray, raw, w, h, local, left, right, start, middle, slope, m, bar);
        if (partner == null) return null;
        return lead ? List.of(rest, partner) : List.of(partner, rest);
    }

    static void dyadRestPair(List<DetectedNote> printed, List<ScoreNoteEvent> notes, int start, int end,
            MeasureRegion bar, List<ScoreRestEvent> existing, List<ScoreRestEvent> recovered,
            byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        int m = notes.get(start).measureIndex();
        int high = Math.max(notes.get(start).staffStep(), notes.get(start + 1).staffStep());
        int low = Math.min(notes.get(start).staffStep(), notes.get(start + 1).staffStep());
        if (high - low < 2 || high - low > 6) return;
        ScoreRestEvent anchor = null;
        for (var rest : existing) {
            if (rest.measureIndex() != m) continue;
            if (anchor != null || rest.staffCount() != 1 || rest.durationBeats() != .5) return;
            anchor = rest;
        }
        boolean hasLead = anchor != null && anchor.positionInMeasure() < notes.get(start).positionInMeasure();
        boolean hasInner = anchor != null && !hasLead;
        int offset = 0, ticks = 0;
        int split = splitDyadLevel(printed, notes, start, end, gray, raw, w, h);
        boolean coarseMismatch = false;
        float span = 0;
        int upperShift = 0;
        Component firstFoot = null, lastFoot = null;
        Component first = null, last = null, left = null, right = null;
        for (int i = start; i < end; i += 2) {
            int top = notes.get(i).staffStep() > notes.get(i + 1).staffStep() ? i : i + 1;
            int bottom = top == i ? i + 1 : i;
            var a = notes.get(top);
            var b = notes.get(bottom);
            if (split == top) a = a.withBeamAndStem(b.beamCount(), 1, 0);
            if (split == bottom) b = b.withBeamAndStem(a.beamCount(), 1, 0);
            // A literal rest already attached to both heads fixes one side of the pair.
            // Skip its search and keep the existing source position unchanged.
            if (i == start && hasLead) {
                // A rest recovered from a false head may precede both attacks
                // without a clock attachment. Still require the second glyph
                // and four ticks of matching beamed chords before attaching it.
                boolean unassigned = end - start == 4 && anchor.kind() == ScoreRestEvent.Kind.LITERAL
                        && a.leadingRestBeats() == 0 && b.leadingRestBeats() == 0
                        && a.beamCount() == 1 && b.beamCount() == 1 && anchor.positionInMeasure() < .30f;
                if (!unassigned && (a.leadingRestBeats() != .5 || b.leadingRestBeats() != .5)
                        || b.positionInMeasure() <= anchor.positionInMeasure()) return;
                a = a.withLeadingRest(0);
                b = b.withLeadingRest(0);
            }
            if (hasInner && ticks + (a.beamCount() == 1 ? 2 : 1) == 2) {
                // An offset dyad can leave the intervening literal rest
                // attached to only one head. Still require both rest slots.
                boolean partial = end - start == 6 && i == start && split >= start + 2
                        && anchor.kind() == ScoreRestEvent.Kind.LITERAL
                        && (a.followingRestBeats() == .5 && b.followingRestBeats() == 0
                            || b.followingRestBeats() == .5 && a.followingRestBeats() == 0);
                if (i + 2 >= end || !partial && (a.followingRestBeats() != .5 || b.followingRestBeats() != .5)
                        || Math.max(a.positionInMeasure(), b.positionInMeasure()) >= anchor.positionInMeasure()
                        || notes.get(i + 2).positionInMeasure() <= anchor.positionInMeasure()) return;
                a = a.withFollowingRest(0);
                b = b.withFollowingRest(0);
            }
            upperShift = a.staffStep() - high;
            if (upperShift != 0 && (end - start != 4 || Math.abs(upperShift) != 1
                    || a.staffStep() - low < 2 || a.staffStep() - low > 6)) return;
            if (b.staffStep() != low || !regularDenseBeamHead(a) || !regularDenseBeamHead(b)
                    || a.staffCount() != 1 || b.staffCount() != 1 || a.beamCount() != b.beamCount()
                    || a.stemDirection() < 0 || b.stemDirection() < 0
                    || a.unbeamedDurationBeats() != 0 || b.unbeamedDurationBeats() != 0
                    || a.beamCount() < 1 || a.beamCount() > 2) return;
            var head = printed.get(top).head();
            var foot = printed.get(bottom).head();
            if (firstFoot == null) firstFoot = foot;
            lastFoot = foot;
            float gap = (foot.centerY() - head.centerY()) * 2 / (a.staffStep() - low);
            if (!Float.isFinite(gap) || gap < 7 || gap > 24 || Math.abs(head.centerX() - foot.centerX()) > .53f * gap
                    || last != null && head.centerX() - last.centerX() < 1.55f * gap) return;
            if (ticks == 2) {
                offset = i;
                left = last;
                right = head;
            }
            if (first == null) first = head;
            last = head;
            coarseMismatch |= gap < .72f * printed.get(top).staffGap() || gap > 1.29f * printed.get(top).staffGap();
            span += gap;
            ticks += a.beamCount() == 1 ? 2 : 1;
        }
        if (ticks != 4 || left == null) return;
        float gap = 2 * span / (end - start);
        float slope = (last.centerY() - first.centerY()) / (last.centerX() - first.centerX());
        // Measure the slant from the stationary member when the upper voice
        // moves one step. Require the corresponding displacement and local rules.
        if (upperShift != 0) {
            float dx = lastFoot.centerX() - firstFoot.centerX();
            if (dx < 2 * gap) return;
            slope = (lastFoot.centerY() - firstFoot.centerY()) / dx;
            float dy = last.centerY() - first.centerY() - slope * (last.centerX() - first.centerX());
            if (Math.abs(dy + upperShift * gap * .5f) > .20f * gap) return;
            coarseMismatch = true;
        }
        if (Math.abs(slope) > .4f || first.centerX() - bar.left() * w > 9 * gap
                || right.centerX() - left.centerX() > 12 * gap) return;
        if (coarseMismatch) {
            gap = dyadRuleGap(gray, raw, w, h, first.centerX(), first.centerY(), last.centerX(), gap, slope, high);
            if (gap < 7 || gap > 24) return;
        }
        float middle = first.centerY() + (high * .5f - 2) * gap;
        var before = hasLead ? anchor : dyadRest(labels, gray, raw, w, h, gap, bar.left() * w, first.centerX(),
                first.centerX(), middle, slope, m, bar, false);
        var after = hasInner ? anchor : dyadRest(labels, gray, raw, w, h, gap, left.centerX() + .85f * gap, right.centerX(),
                first.centerX(), middle, slope, m, bar, false);
        if (after == null) after = registeredDyadRest(gray, raw, w, h, gap,
                left.centerX() + .85f * gap, right.centerX(), first.centerX(), middle, slope, m, bar);

        if (before == null) before = dyadRest(labels, gray, raw, w, h, gap, bar.left() * w, first.centerX(),
                first.centerX(), middle, slope, m, bar, true);
        if (before == null) before = registeredDyadRest(gray, raw, w, h, gap,
                bar.left() * w, first.centerX(), first.centerX(), middle, slope, m, bar);
        if (!coarseMismatch && (before == null || after == null)) {
            float local = dyadRuleGap(gray, raw, w, h, first.centerX(), first.centerY(), last.centerX(), gap, slope, high);
            if (local >= 7 && local <= 24 && local != gap) {
                middle = first.centerY() + (high * .5f - 2) * local;
                if (after == null) after = registeredDyadRest(gray, raw, w, h, local,
                        left.centerX() + .85f * local, right.centerX(), first.centerX(), middle, slope, m, bar);
                if (before == null) before = registeredDyadRest(gray, raw, w, h, local,
                        bar.left() * w, first.centerX(), first.centerX(), middle, slope, m, bar);
                // The label-backed rest can lie under text or against a flag.
                // Recheck its tail at the measured scale without dropping labels.
                if (after == null) after = dyadRest(labels, gray, raw, w, h, local,
                        left.centerX() + .85f * local, right.centerX(), first.centerX(), middle, slope, m, bar, false);
                if (before == null) before = dyadRest(labels, gray, raw, w, h, local,
                        bar.left() * w, first.centerX(), first.centerX(), middle, slope, m, bar, false);
            }
        }
        if (before == null || after == null) return;
        if (split >= 0) notes.set(split, notes.get(split).withBeamAndStem(end - start == 4 ? 1 : 2, 1, 0));
        if (!hasLead) recovered.add(before);
        if (!hasInner) recovered.add(after);
        for (int j = 0; j < 2; j++) {
            notes.set(start + j, notes.get(start + j).withLeadingRest(.5f));
            notes.set(offset - 2 + j, notes.get(offset - 2 + j).withFollowingRest(.5f));
        }
    }

    // The label mask can lose a sloped tail under a beam. Accept a separate
    // optical reading only when both planes show a complete, isolated glyph
    // crossing three consecutive local staff rules in the expected spaces.
    static ScoreRestEvent registeredDyadRest(byte[] gray, byte[] raw, int w, int h, float gap,
            float left, float right, float x0, float middle, float slope, int m, MeasureRegion bar) {
        return registeredDyadRest(gray, raw, w, h, gap, left, right, x0, middle, slope, m, bar, 1, false);
    }

    private static ScoreRestEvent registeredDyadRest(byte[] gray, byte[] raw, int w, int h, float gap,
            float left, float right, float x0, float middle, float slope, int m, MeasureRegion bar, float paper, boolean edge) {
        return registeredDyadRest(gray, raw, w, h, gap, left, right, x0, middle, slope, m, bar, paper, edge, false);
    }

    static ScoreRestEvent registeredDyadRest(byte[] gray, byte[] raw, int w, int h, float gap,
            float left, float right, float x0, float middle, float slope, int m, MeasureRegion bar,
            float paper, boolean edge, boolean besideSign) {
        float edgeSlope = edge ? slope : Float.NaN;
        int first = -1, last = -1, row = 0;
        int spread = Math.round(.4f * gap);
        for (int x = Math.round(left + .72f * gap); x <= right - 1.06f * gap; x++) {
            if (x < gap + 2 || x + gap + 2 >= w) continue;
            for (int line = 0; line <= 1; line++) {
                int expected = Math.round(middle + (x - x0) * slope + line * gap);
                for (int y = expected - spread; y <= expected + spread; y++) {
                    if (y < 2 * gap + 1 || y + 2 * gap + 1 >= h
                            || !OmrMeasurePostProcessor.isolatedEighthInk(gray, w, x, y, gap, 1, edgeSlope, edge ? raw : null, besideSign)
                            || !OmrMeasurePostProcessor.isolatedEighthInk(raw, w, x, y, gap, paper, edgeSlope, null, besideSign)
                            || !threeRestRules(gray, raw, w, x, y, gap, slope, paper)) continue;
                    if (first < 0) {
                        first = x;
                        row = y;
                    }
                    if (x - first > .55f * gap || Math.abs(y - row) > .55f * gap) return null;
                    last = x;
                }
            }
        }
        // Preserve the strict reading and its original position. Only a complete
        // absence of candidates permits a second look at a shadowed raw scan.
        if (first < 0 && !edge && paper == 1) {
            float local = FlaggedDyadRails.restPaper(raw, w, h, left, right, middle, gap);
            if (local < 1)
                return registeredDyadRest(gray, raw, w, h, gap, left, right, x0, middle, slope, m, bar, local, false);
        }
        if (first < 0 && !edge)
            return registeredDyadRest(gray, raw, w, h, gap, left, right, x0, middle, slope, m, bar, paper, true);
        if (first < 0) return null;
        float x = (first + last) * .5f;
        return new ScoreRestEvent(m, (x / w - bar.left()) / (bar.right() - bar.left()),
                row / (float) h, 1.7f * gap / h, 0, 1, .5);
    }

    static boolean threeRestRules(byte[] gray, byte[] raw, int w, int x, int y, float gap, float slope, float paper) {
        int radius = Math.round(gap), spread = Math.round(.18f * gap);
        for (int line = -1; line <= 1; line++) {
            boolean seen = false;
            for (int delta = -spread; delta <= spread && !seen; delta++) {
                int ink = 0;
                for (int dx = -radius; dx <= radius; dx++) {
                    int at = Math.round(y + line * gap + delta + dx * slope) * w + x + dx;
                    if ((gray[at] & 255) < 165 && (raw[at] & 255) < 220 * paper) ink++;
                }
                seen = ink >= .85f * (2 * radius + 1);
            }
            if (!seen) return false;
        }
        return true;
    }

    // A low beam can displace the rest one space below its normal position.
    static ScoreRestEvent dyadRest(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            float gap, float left, float right, float x0, float middle, float slope, int m, MeasureRegion bar,
            boolean optical) {
        var centered = inclinedEighth(labels, gray, raw, w, h, gap, left, right, x0, middle, slope, m, bar, optical);
        var lower = inclinedEighth(labels, gray, raw, w, h, gap, left, right, x0, middle + gap, slope, m, bar, optical);
        return centered == null ? lower : lower == null ? centered : null;
    }

    private static ScoreRestEvent inclinedEighth(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            float gap, float left, float right, float x0, float middle, float slope, int measure, MeasureRegion bar, boolean optical) {
        int best = -1, first = -1, pad = Math.round(.48f * gap);
        for (int x = Math.round(left + .72f * gap); x <= right - 1.06f * gap; x++) {
            float axis = middle + slope * (x - x0);
            if (x < gap + 2 || x + gap >= w || axis < gap + 2 || axis + 1.5f * gap >= h) continue;
            int spread = Math.round(.24f * gap);
            for (int delta = -spread; delta <= spread; delta++) {
                int cy = Math.round(axis) + delta;
                int bulb = 0, tail = 0;
                for (int dy = -Math.round(.65f * gap); dy <= Math.round(.72f * gap); dy++) {
                    int at = (cy + dy) * w + x;
                    if (dy <= -.18f * gap) {
                        if ((gray[at] & 255) < 100 && (raw[at] & 255) < 100
                                && (gray[at - pad] & 255) < 115 && (raw[at - pad] & 255) < 115) bulb++;
                    } else if (dy >= .2f * gap) {
                        int t = at - Math.round(dy * .7f);
                        if ((optical || labels[t] == OmrMeasurePostProcessor.STEM_OR_REST)
                                && (gray[t] & 255) < 120 && (raw[t] & 255) < 120
                                && (gray[t - pad] & 255) > 150 && (gray[t + pad] & 255) > 150
                                && (raw[t - pad] & 255) > 120 && (raw[t + pad] & 255) > 120) tail++;
                    }
                }
                if (bulb < (optical ? .40f : .25f) * gap || tail < (optical ? .42f : .28f) * gap) continue;
                if (first < 0) first = x;
                if (x - first > gap * .55f) return null;
                best = x;
                break;
            }
        }
        if (best < 0) return null;
        float x = (first + best) / 2f;
        return new ScoreRestEvent(measure, (x / w - bar.left()) / (bar.right() - bar.left()),
                (middle + slope * (x - x0)) / h, 1.7f * gap / h, 0, 1, .5);
    }
}
