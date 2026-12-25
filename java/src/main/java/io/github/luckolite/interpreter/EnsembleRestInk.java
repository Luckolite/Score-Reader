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
        score = parallelFlat(score, new Raster(gray, w, h), lines);
        score = dividedCommon(score, gray, w, h, lines);
        score = commonColumn(score, gray, w, h, lines);
        score = ledgerFlags(score, gray, w, h, lines);
        score = cutTime(score, gray, w, h, lines);
        score = RecurringEnsembleRhythm.apply(score, gray, w, h, lines);
        score = ParallelRestFigures.recover(score, labels, w, h, lines);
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
        boolean pickup = support == lines.size() && commonPickup(score, marks, lines, w, h, rejects);
        var removedRests = new BitSet();
        var context = score.clockContextSource();
        var quarters = new ArrayList<ScoreRestEvent>();
        var beforeQuarter = new BitSet();
        int[] opening = new int[3];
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
            if (m < opening.length) opening[m] = blocks[0];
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
        if (opening[0] > 0 && opening[1] > 0 && opening[2] > 0)
            silentOpening(score, labels, image, lines.get(0), opening, rejects);
        for (int i = 0; i < score.notes().size(); i++) {
            var n = score.notes().get(i);
            if (n.staffCount() != lines.size() || n.staffIndex() < 0 || n.staffIndex() >= lines.size()
                    || n.measureIndex() < 0 || n.measureIndex() >= score.measures().size()
                    || n.stemDirection() != 0
                    || n.tiedFromPrevious() || n.boundaryTies() != 0 || context.ownsNote(i)) continue;
            var staff = lines.get(n.staffIndex());
            if (n.beamCount() == 0) {
                if (repeatedWholeRest(score, i, staff, image)) {
                    rejects.set(i);
                    if (n.measureIndex() == 0 || n.measureIndex()+1 == score.measures().size())
                        quarters.add(ScoreRestEvent.fullMeasure(n.measureIndex(),n.positionInMeasure(),n.pageY(),
                                .5f*staff.gap()/h,n.staffIndex(),n.staffCount()));
                }
                else if (closingQuarter(score, n, labels, image, staff.gap())) {
                    rejects.set(i);
                    for (int j = i-1; j >= 0; j--) {
                        var prev = score.notes().get(j);
                        if (prev.measureIndex() == n.measureIndex() && prev.staffIndex() == n.staffIndex()) {
                            beforeQuarter.set(j);
                            break;
                        }
                    }
                    quarters.add(new ScoreRestEvent(n.measureIndex(), n.positionInMeasure(),
                            n.pageY() - staff.gap()/h, 3*staff.gap()/h, n.staffIndex(), n.staffCount(), 1));
                }
                continue;
            }
            if (n.staffStep() > -2) continue;
            var region = score.measures().get(n.measureIndex());
            int x = Math.round((region.left() + n.positionInMeasure() * (region.right() - region.left())) * w);
            int y = Math.round(n.pageY() * h);
            if (image.wordEnding(x, y, staff.gap())) rejects.set(i);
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
                var n = score.notes().get(i);
                notes.add(beforeQuarter.get(i) ? n.withFollowingRest(1) : n);
                owners.add(i);
            }
            score = score.withNotes(notes, owners);
        }
        if (!quarters.isEmpty()) {
            var rests = new ArrayList<>(score.rests());
            rests.addAll(quarters);
            score = score.withRests(rests);
        }
        if (pickup) score = score.withOpeningPickup(true);
        return score.withClockContextSource(context.withoutUnownedNotes(rejects).withoutRestAliases(removedRests)
                .withRestCount(score.rests().size()));
    }

    // The short lower hook of a quarter rest can be segmented as a hollow
    // head, leaving an impossible final half. Require both lobes and their
    // narrow waist before replacing the excess value with a rest.
    private static boolean closingQuarter(ScorePageInterpretation page, ScoreNoteEvent n,
            byte[] labels, Raster image, float gap) {
        if (n.unbeamedDurationBeats() != 2 || n.staffStep() < 1 || n.staffStep() > 4
                || n.augmentationDots() != 0 || n.articulations() != 0 || n.tupletDivisor() != 1
                || n.crossStaffBeam() || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                || n.kind() != ScoreNoteEvent.Kind.PITCHED || page.meterChanges().size() != 1) return false;
        var meter = page.meterChanges().get(0);
        if (meter.measureIndex() != 0 || meter.numerator() != 4 || meter.denominator() != 4) return false;
        var region = page.measures().get(n.measureIndex());
        float span = (region.right() - region.left()) * image.w;
        float total = 0, last = -1;
        for (var p : page.notes()) {
            if (p == n || p.measureIndex() != n.measureIndex() || p.staffIndex() != n.staffIndex()) continue;
            if (p.tupletDivisor() != 1 || p.augmentationDots() != 0 || p.leadingRestBeats() != 0
                    || p.followingRestBeats() != 0 || p.beamCount() > 2 || p.stemDirection() == 0
                    || (p.positionInMeasure()-last)*span < gap || (n.positionInMeasure()-p.positionInMeasure())*span < 2*gap)
                return false;
            last = p.positionInMeasure();
            total += p.beamCount() == 0 ? p.unbeamedDurationBeats() : 1f/(1 << p.beamCount());
        }
        if (total != 3) return false;
        for (var r : page.rests())
            if (r.measureIndex() == n.measureIndex() && r.staffIndex() == n.staffIndex()) return false;
        return image.quarterHook(labels, Math.round(region.left()*image.w + n.positionInMeasure()*span),
                Math.round(n.pageY()*image.h), Math.round(gap));
    }

    // A short, centered fragment between two empty bars can be another
    // hanging rest. Require all three blocks on this staff's second rule.
    private static boolean repeatedWholeRest(ScorePageInterpretation page, int index,
            PlayingTechniqueDetector.Staff staff, Raster image) {
        var n = page.notes().get(index);
        int m = n.measureIndex();
        if (m < 0 || m >= page.measures().size() || page.measures().size() < 2 || n.staffStep() < 5 || n.staffStep() > 6
                || n.beamCount() != 0 || n.augmentationDots() != 0 || n.unbeamedDurationBeats() != 1
                || n.tupletDivisor() != 1 || n.articulations() != 0 || n.crossStaffBeam()
                || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.kind() != ScoreNoteEvent.Kind.PITCHED
                || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) return false;
        var bar = page.measures().get(m);
        // At the edge there is only one adjacent bar. Require the hanging
        // rectangle itself and, at a closing edge, a silent preceding bar.
        if (m == 0 || m + 1 == page.measures().size()) {
            if (m > 0 && (page.rests().stream().noneMatch(r -> r.measureIndex() == m-1
                    && r.staffIndex() == n.staffIndex() && (r.durationBeats() == 4 || r.isFullMeasure())
                    && Math.abs(r.positionInMeasure() - .5f) <= .12f)
                    || page.notes().stream().anyMatch(p -> p.staffIndex() == n.staffIndex()
                    && p.measureIndex() == m-1))) return false;
            if (page.openingPickup() || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || Math.abs(n.positionInMeasure()-.5f) > .1f || bar.cadenceQuarterBeats() != 0) return false;
            for (var p : page.notes())
                if (p != n && p.measureIndex() == m && p.staffIndex() == n.staffIndex()) return false;
            for (var z : page.rests())
                if (z.measureIndex() == m && z.staffIndex() == n.staffIndex()) return false;
            float span = (bar.right()-bar.left()) * image.w;
            int x = Math.round(bar.left()*image.w+n.positionInMeasure()*span);
            int middle = Math.round((staff.top()+staff.bottom())*.5f);
            int y = Math.round(n.pageY()*image.h);
            return span > 8*staff.gap() && (image.hanging(x,y,middle,staff.gap())
                    || m > 0 && image.hanging(x,y-Math.round(.1f*staff.gap()),middle,staff.gap()));
        }
        var before = page.measures().get(m - 1);
        var after = page.measures().get(m + 1);
        float gap = staff.gap();
        float at = (bar.left() + n.positionInMeasure() * (bar.right()-bar.left())) * image.w;
        if (Math.abs(before.right() - bar.left()) * image.w > 2 * gap
                || Math.abs(bar.right() - after.left()) * image.w > 2 * gap
                || Math.abs(at - (bar.left() + bar.right()) * image.w * .5f) > gap) return false;
        for (var p : page.notes())
            if (p != n && p.staffIndex() == n.staffIndex() && Math.abs(p.measureIndex() - m) <= 1) return false;
        int sides = 0;
        for (var r : page.rests()) {
            if (r.staffIndex() != n.staffIndex() || Math.abs(r.measureIndex() - m) > 1) continue;
            if (r.measureIndex() == m || (!r.isFullMeasure() && r.durationBeats() != 4)
                    || Math.abs(r.positionInMeasure() - .5f) > .15f) return false;
            sides |= r.measureIndex() < m ? 1 : 2;
        }
        if (sides != 3) return false;
        int middle = Math.round((staff.top() + staff.bottom()) * .5f);
        return image.centeredRests(before, bar, after, at, middle, gap);
    }

    // Long ledger stems can be broken at each rule, turning one isolated
    // return into two flags. Require a full measure after the correction.
    private static ScorePageInterpretation ledgerFlags(ScorePageInterpretation page, byte[] ink,
            int w, int h, List<PlayingTechniqueDetector.Staff> lines) {
        if (page.meterChanges().size() != 1 || page.notes().size() > 1024) return page;
        var meter = page.meterChanges().get(0);
        if (meter.measureIndex() != 0 || meter.numerator() != 4 || meter.denominator() != 4) return page;
        List<ScoreNoteEvent> changes = null;
        for (int i = 0; i < page.notes().size(); i++) {
            var n = page.notes().get(i);
            if (n.staffCount() != lines.size() || n.staffIndex() < 0 || n.staffIndex() >= lines.size()
                    || n.staffStep() < 13 || n.beamCount() != 2 || n.stemDirection() != 0
                    || n.measureIndex() < 0 || n.measureIndex() >= page.measures().size()
                    || n.augmentationDots() != 0 || page.clockContextSource().ownsNote(i)) continue;
            var bar = page.measures().get(n.measureIndex());
            float gap = lines.get(n.staffIndex()).gap();
            float span = (bar.right() - bar.left()) * w;
            int x = Math.round(bar.left() * w + n.positionInMeasure()*span);
            int y = Math.round(n.pageY() * h);
            if (!isolatedClosing(page, n, gap, span) || !new Raster(ink, w, h).ledgerFlag(x, y, gap)) continue;
            if (changes == null) changes = new ArrayList<>(page.notes());
            changes.set(i, n.withBeamAndStem(1, -1, 0));
        }
        return changes == null ? page : page.withNotes(changes,
                java.util.stream.IntStream.range(0, changes.size()).boxed().toList())
                .withClockContextSource(page.clockContextSource());
    }

    private static boolean isolatedClosing(ScorePageInterpretation page, ScoreNoteEvent n, float gap, float span) {
        float beats = 0, last = -1;
        boolean aligned = false;
        for (var p : page.notes()) {
            if (p.measureIndex() != n.measureIndex()) continue;
            if (p.staffIndex() != n.staffIndex()) {
                if (p.beamCount() == 1 && p.stemDirection() != 0
                        && Math.abs(p.positionInMeasure() - n.positionInMeasure())*span < gap*.45f) aligned = true;
                continue;
            }
            if (p.tupletDivisor() != 1 || p.augmentationDots() > 1 || p.leadingRestBeats() != 0
                    || p.followingRestBeats() != 0 || p.beamCount() > 2 || p.crossStaffBeam()
                    || p.kind() != ScoreNoteEvent.Kind.PITCHED || p.visualSize() != ScoreNoteEvent.VisualSize.FULL)
                return false;
            if (p == n) continue;
            if ((n.positionInMeasure()-p.positionInMeasure())*span < 3*gap
                    || (p.positionInMeasure()-last)*span < gap || p.stemDirection() == 0) return false;
            last = p.positionInMeasure();
            float value = p.beamCount() == 0 ? p.unbeamedDurationBeats() : 1f/(1 << p.beamCount());
            beats += p.augmentationDots() == 1 ? value*1.5f : value;
        }
        for (var r : page.rests())
            if (r.measureIndex() == n.measureIndex() && r.staffIndex() == n.staffIndex()) return false;
        return aligned && beats == 3.5f;
    }

    // The open edge of a common-time sign may look like a short rest,
    // while the heavy left edge in another part can resemble a whole note.
    private static ScorePageInterpretation dividedCommon(ScorePageInterpretation page, byte[] gray,
            int w, int h, List<PlayingTechniqueDetector.Staff> lines) {
        if (page.firstMeasureNumber() > 1 || !page.meterChanges().isEmpty() || page.openingPickup()) return page;
        var bar = page.measures().get(0);
        float left = w * bar.left(), span = w * (bar.right() - bar.left()), gap = lines.get(0).gap();
        var context = page.clockContextSource();
        int head = -1, mark = -1, flat = -1;
        for (int i = 0; i < page.notes().size(); i++) {
            var n = page.notes().get(i);
            if (n.measureIndex() != 0 || n.positionInMeasure()*span > 4*gap) continue;
            if (head >= 0 || n.staffCount() != lines.size() || n.stemDirection() != 0 || n.beamCount() != 0
                    || n.unbeamedDurationBeats() != 4 || n.staffStep() < 3 || n.staffStep() > 5
                    || n.tiedFromPrevious() || n.boundaryTies() != 0 || context.ownsNote(i)) return page;
            head = i;
        }
        if (head < 0) return page;
        var alias = page.notes().get(head);
        for (int i = 0; i < page.rests().size(); i++) {
            var r = page.rests().get(i);
            if (r.measureIndex() != 0 || r.positionInMeasure()*span > 4*gap) continue;
            if (flat < 0 && r.staffCount() == lines.size() && r.staffIndex() >= 0 && r.staffIndex() < lines.size()
                    && r.durationBeats() == 1 && !context.ownsRest(i, 0)
                    && (alias.positionInMeasure() - r.positionInMeasure()) * span > 1.3f * gap
                    && page.keyChanges().stream().anyMatch(k -> k.measureIndex() == 0 && k.fifths() < 0)
                    && new Raster(gray, w, h).flat(Math.round(left + r.positionInMeasure() * span),
                            Math.round(r.pageY() * h), lines.get(r.staffIndex()).gap())) {
                flat = i;
                continue;
            }
            if (mark >= 0 || r.staffCount() != lines.size() || r.staffIndex() == alias.staffIndex()
                    || r.durationBeats() != .5f || r.pageHeight()*h < 1.7f*gap || context.ownsRest(i, 0)
                    || Math.abs(r.positionInMeasure()-alias.positionInMeasure())*span > gap) return page;
            mark = i;
        }
        if (mark < 0) return page;
        var rest = page.rests().get(mark);
        if (flat >= 0 && page.rests().get(flat).staffIndex() != rest.staffIndex()) return page;
        int center = Math.round(left + (alias.positionInMeasure()+rest.positionInMeasure())*.5f*span);
        for (var line : lines)
            if (!meterSign(gray, w, h, center, Math.round(line.top()), line.gap(), 4)) return page;
        var notes = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        boolean first = true;
        for (int i = 0; i < page.notes().size(); i++) {
            if (i == head) continue;
            var n = page.notes().get(i);
            if (first && n.measureIndex() == 0 && n.staffIndex() == rest.staffIndex()) {
                if (flat >= 0 && context.ownsNote(i)) return page;
                if (n.leadingRestBeats() == (flat < 0 ? .5f : 1.5f)) n = n.withLeadingRest(0);
                else if (flat >= 0) return page;
                if (n.leadingRestBeats() == 0 && matchingHalf(page.notes(), page.notes().get(i), gap, span)
                        && OpenChordHeads.splitPocket(gray, w, h, Math.round(left + n.positionInMeasure()*span),
                                Math.round(n.pageY()*h), gap))
                    n = n.withBeamAndStem(0, n.stemDirection(), 2);
                first = false;
            }
            notes.add(n);
            owners.add(i);
        }
        if (flat >= 0 && first) return page;
        var rests = new ArrayList<ScoreRestEvent>();
        for (int i = 0; i < page.rests().size(); i++)
            if (i != mark && i != flat) rests.add(page.rests().get(i));
        var removedHead = new BitSet();
        var removedRest = new BitSet();
        removedHead.set(head);
        removedRest.set(mark);
        if (flat >= 0) removedRest.set(flat);
        return page.withNotes(notes, owners).withRests(rests).withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4)))
                .withClockContextSource(context.withoutUnownedNotes(removedHead).withoutRestAliases(removedRest));
    }

    // When the clef and key remain inside the first region, a printed common
    // time column may split into only rest ink or only head fragments. Confirm
    // the symbol on every staff before discarding either kind of observation.
    private static ScorePageInterpretation commonColumn(ScorePageInterpretation page, byte[] gray,
            int w, int h, List<PlayingTechniqueDetector.Staff> lines) {
        if (page.firstMeasureNumber() > 1 || !page.meterChanges().isEmpty() || page.openingPickup()
                || page.measures().size() < 2 || page.notes().size() > 1024 || lines.size() > 12) return page;
        var bar = page.measures().get(0);
        float span = (bar.right()-bar.left())*w, gap = lines.get(0).gap();
        if (!(gap >= 10 && gap <= 28)) return page;
        var context = page.clockContextSource();
        var fragments = new BitSet();
        var parts = new BitSet();
        float sum = 0;
        for (int i = 0; i < page.notes().size(); i++) {
            var n = page.notes().get(i);
            if (n.measureIndex() != 0 || n.positionInMeasure()*span > 4*gap) continue;
            // Incoming optical shoulders can be part of the C itself.
            if (n.staffCount() != lines.size() || n.staffIndex() < 0 || n.staffIndex() >= lines.size()
                    || n.stemDirection() != 0 || n.beamCount() != 0
                    || n.staffStep() < 3 || n.staffStep() > 5 || n.tiedFromPrevious() || (n.boundaryTies() & 12) != 0
                    || n.articulations() != 0 || context.ownsNote(i)) return page;
            sum += n.positionInMeasure()*span;
            fragments.set(i);
            parts.set(n.staffIndex());
        }
        int mark = -1;
        for (int i = 0; i < page.rests().size(); i++) {
            var r = page.rests().get(i);
            if (r.measureIndex() != 0 || r.positionInMeasure()*span > 4*gap) continue;
            if (!fragments.isEmpty() || mark >= 0 || r.staffCount() != lines.size() || r.durationBeats() != .5
                    || r.pageHeight()*h < 1.7f*gap || context.ownsRest(i,0)) return page;
            mark = i;
            sum = r.positionInMeasure()*span;
        }
        if (mark < 0 && parts.cardinality() < 3) return page;
        float offset = sum/Math.max(1,fragments.cardinality());
        if (offset < 2*gap) return page;
        for (int i = fragments.nextSetBit(0); i >= 0; i = fragments.nextSetBit(i+1))
            if (Math.abs(page.notes().get(i).positionInMeasure()*span-offset) > .6f*gap) return page;
        int center = Math.round(bar.left()*w+offset);
        boolean confirmed = false;
        columns: for (int dx = -Math.round(.25f*gap); dx <= .25f*gap; dx++) {
            for (var line : lines)
                if (!meterSign(gray,w,h,center+dx,Math.round(line.top()),line.gap(),4)) continue columns;
            confirmed = true;
            break;
        }
        if (!confirmed) return page;
        var notes = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        var rests = new ArrayList<>(page.rests());
        var removed = new BitSet();
        int lead = -1;
        if (mark >= 0) {
            lead = rests.remove(mark).staffIndex();
            removed.set(mark);
        }
        for (int i = 0; i < page.notes().size(); i++) {
            if (fragments.get(i)) continue;
            var n = page.notes().get(i);
            if (n.measureIndex() == 0) {
                if (n.positionInMeasure()*span-offset < 1.7f*gap) return page;
                if (n.staffIndex() == lead) {
                    if (n.leadingRestBeats() != .5 || context.ownsNote(i)) return page;
                    n = n.withLeadingRest(0);
                    lead = -1;
                } else if (parts.get(n.staffIndex())) {
                    for (var r : rests) if (r.measureIndex() == 0 && r.staffIndex() == n.staffIndex()
                            && r.durationBeats() == .5 && r.positionInMeasure() < n.positionInMeasure())
                        n = n.withLeadingRest(.5f);
                    parts.clear(n.staffIndex());
                }
            }
            notes.add(n);
            owners.add(i);
        }
        if (lead >= 0) return page;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() != 0 || n.positionInMeasure()*span-offset > 5*gap
                    || n.leadingRestBeats() != 0 || context.ownsNote(owners.get(i))) continue;
            if (matchingHalf(notes,n,gap,span)
                    && OpenChordHeads.splitPocket(gray,w,h,Math.round(bar.left()*w+n.positionInMeasure()*span),
                            Math.round(n.pageY()*h),gap)) notes.set(i,n.withBeamAndStem(0,n.stemDirection(),2));
        }
        return page.withNotes(notes,owners).withRests(rests).withMeterChanges(List.of(new ScoreMeterChange(0,4,4)))
                .withClockContextSource(context.withoutUnownedNotes(fragments).withoutRestAliases(removed));
    }

    private static boolean matchingHalf(List<ScoreNoteEvent> notes, ScoreNoteEvent n, float gap, float span) {
        if (n.stemDirection() == 0 || n.beamCount() != 0 || n.unbeamedDurationBeats() != 1
                || n.augmentationDots() != 0 || n.tupletDivisor() != 1 || n.tiedFromPrevious()
                || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam()) return false;
        boolean half = false;
        float beats = 0;
        for (var p : notes) {
            if (p.measureIndex() != 0) continue;
            if (p.staffIndex() != n.staffIndex()) {
                if (Math.abs(n.positionInMeasure()-p.positionInMeasure())*span < gap*.45f
                        && p.beamCount() == 0 && p.unbeamedDurationBeats() == 2
                        && p.stemDirection() == -n.stemDirection() && p.augmentationDots() == 0) half = true;
            } else if (p != n) {
                if (p.tupletDivisor() != 1 || p.augmentationDots() > 1 || p.leadingRestBeats() != 0
                        || p.followingRestBeats() != 0 || p.beamCount() > 2) return false;
                float value = p.beamCount() == 0 ? p.unbeamedDurationBeats() : 1f/(1 << p.beamCount());
                beats += p.augmentationDots() == 1 ? value*1.5f : value;
            }
        }
        return half && beats == 2;
    }

    // The vertical stroke in cut time can split a C into a false head and
    // quarter rests. Use the repeated rest columns only to locate the signs.
    private static ScorePageInterpretation cutTime(ScorePageInterpretation page, byte[] gray,
            int w, int h, List<PlayingTechniqueDetector.Staff> lines) {
        var initial = cutTime(page,gray,w,h,lines,false);
        return initial == page ? cutTime(page,gray,w,h,lines,true) : initial;
    }

    private static ScorePageInterpretation cutTime(ScorePageInterpretation page, byte[] gray,
            int w, int h, List<PlayingTechniqueDetector.Staff> lines, boolean inset) {
        if (page.firstMeasureNumber() > 1 || page.measures().size() < 2
                || !page.meterChanges().isEmpty() && page.meterChanges().get(0).measureIndex() == 0) return page;
        var bar = page.measures().get(0);
        float left = w * bar.left(), span = w * (bar.right() - bar.left());
        var candidates = new BitSet();
        var staffIds = new BitSet();
        float sum = 0, drift = 0;
        for (int i = 0; i < page.rests().size(); i++) {
            var r = page.rests().get(i);
            if (r.measureIndex() != 0 || r.staffCount() != lines.size() || r.durationBeats() != 1
                    || r.staffIndex() < 0 || r.staffIndex() >= lines.size()) continue;
            var line = lines.get(r.staffIndex());
            float gap = line.gap();
            if (span * r.positionInMeasure() > (inset ? 7.5f : 1.6f) * gap || r.pageHeight() * h < 2.4f * gap
                    || Math.abs(r.pageY() * h - (line.top() + line.bottom()) * .5f) > .92f * gap) continue;
            candidates.set(i);
            staffIds.set(r.staffIndex());
            drift += r.pageY() * h - (line.top() + line.bottom()) * .5f;
            sum += left + span * r.positionInMeasure();
        }
        if (staffIds.cardinality() < 3 || staffIds.cardinality() != candidates.cardinality()) return page;
        float cx = sum / candidates.cardinality();
        if (inset) {
            // The measured region can still include a key signature. Verify
            // a single compact column before the first sounding attack.
            float gap = lines.get(0).gap();
            if (!(cx-left > 1.6f*gap)) return page;
            for (int i = candidates.nextSetBit(0); i >= 0; i = candidates.nextSetBit(i+1))
                if (Math.abs(left + span * page.rests().get(i).positionInMeasure() - cx) > .6f*gap) return page;
            for (var n : page.notes())
                if (n.measureIndex() == 0 && left + span * n.positionInMeasure() < cx - gap) return page;
        }
        for (var line : lines) {
            int top = Math.round(line.top() + drift / candidates.cardinality());
            if (!cutSign(gray, w, h, Math.round(cx), top, line.gap())) return page;
        }
        var context = page.clockContextSource();
        var rests = new ArrayList<ScoreRestEvent>();
        for (int i = 0; i < page.rests().size(); i++) {
            var r = page.rests().get(i);
            if (!candidates.get(i)) rests.add(r);
            else if (context.ownsRest(i, 0)) return page;
        }
        var rejects = new BitSet();
        var first = new BitSet();
        var notes = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < page.notes().size(); i++) {
            var n = page.notes().get(i);
            if (n.measureIndex() == 0 && n.staffCount() == lines.size() && n.stemDirection() == 0
                    && n.beamCount() == 0 && n.unbeamedDurationBeats() == 1 && !n.tiedFromPrevious()
                    && n.staffStep() >= 2 && n.staffStep() <= 6 && !context.ownsNote(i)
                    && Math.abs(left + span * n.positionInMeasure() - cx) <= .95f * lines.get(0).gap()) {
                rejects.set(i);
            } else {
                int staff = n.staffIndex();
                if (n.measureIndex() == 0 && staff >= 0 && staff < lines.size() && !first.get(staff)) {
                    if (staffIds.get(staff) && n.leadingRestBeats() >= 1)
                        n = n.withLeadingRest(n.leadingRestBeats() - 1);
                    else if (!staffIds.get(staff) && n.leadingRestBeats() == 0)
                        for (var r : rests)
                            if (r.measureIndex() == 0 && r.staffIndex() == staff && r.durationBeats() == .5
                                    && r.positionInMeasure() < n.positionInMeasure())
                                n = n.withLeadingRest(.5f);
                    first.set(staff);
                }
                notes.add(n);
                owners.add(i);
            }
        }
        var meters = new ArrayList<>(page.meterChanges());
        meters.add(0, new ScoreMeterChange(0, 2, 2));
        return page.withNotes(notes, owners).withRests(rests).withMeterChanges(meters)
                .withClockContextSource(context.withoutUnownedNotes(rejects).withoutRestAliases(candidates));
    }

    static boolean cutSign(byte[] gray, int w, int h, int x, int top, float gap) {
        return meterSign(gray, w, h, x, top, gap, 2);
    }

    static boolean meterSign(byte[] gray, int w, int h, int x, int top, float gap, int meter) {
        int pad = Math.round(gap * .45f), stride = Math.max(1, Math.round(gap / 14));
        if (x < 2 * gap || x + 2 * gap >= w || top < gap || top + 5 * gap >= h) return false;
        if (meter == 4) {
            // A vertically shifted crop of bare rules must not count as a C.
            int radius = Math.round(gap), strong = 0;
            for (int px = x - radius; px <= x + radius; px++) {
                int dark = 0;
                for (int y = top + radius; y < top + 3*radius; y++)
                    if ((gray[y*w + px] & 255) < 165) dark++;
                if (dark >= .95f*gap) strong++;
            }
            if (strong < gap*.18f) return false;
        }
        for (int dy = -pad; dy <= pad; dy += stride)
            for (int left = x - Math.round(1.68f * gap); left <= x - .55f * gap; left += stride)
                for (int right = x + Math.round(.12f * gap); right <= x + gap; right += stride)
                    if (CommonTimeMeter.read(gray, w, h, left, right, top + dy, gap, 0) == meter) return true;
        return false;
    }

    // Repeated centered whole rests on the upper part isolate the heading above
    // them. Any possible sounding note, including a grace or cue, vetoes removal.
    // Repeated common time may be read as a chord before a one-note
    // pickup. Require every part to agree on a separate eighth slot.
    private static boolean commonPickup(ScorePageInterpretation score, int[] marks,
            List<PlayingTechniqueDetector.Staff> lines, int width, int height, BitSet rejects) {
        if (score.firstMeasureNumber() > 1 || score.measures().size() < 2) return false;
        var bar = score.measures().get(0);
        float span = (bar.right() - bar.left()) * width, left = bar.left() * width;
        float gap = lines.get(0).gap();
        if (span < 4 * gap || span > 10 * gap || bar.cadenceQuarterBeats() != 0) return false;
        for (var meter : score.meterChanges())
            if (meter.measureIndex() == 0 && (meter.numerator() != 4 || meter.denominator() != 4)) return false;
        int count = marks.length;
        var aliases = new BitSet();
        var slots = new BitSet();
        var rows = new BitSet();
        int attacks = 0;
        float low = Float.POSITIVE_INFINITY, high = 0;
        for (int i = 0; i < count; i++)
            if (lines.get(i).index() != i || lines.get(i).count() != count
                    || Math.abs(marks[i] - left) > .6f * gap) return false;
        for (int i = 0; i < score.notes().size(); i++) {
            var n = score.notes().get(i);
            if (n.measureIndex() != 0) continue;
            int s = n.staffIndex();
            if (n.staffCount() != count || s < 0 || s >= count || n.tiedFromPrevious()
                    || n.boundaryTies() != 0 || n.augmentationDots() != 0 || n.tupletDivisor() != 1
                    || ScoreNoteTiming.grace(n) || n.crossStaffBeam()) return false;
            float x = left + n.positionInMeasure() * span;
            if (n.stemDirection() == 0 && n.beamCount() == 0 && n.unbeamedDurationBeats() == 1
                    && Math.abs(x - marks[s]) < .65f * gap && n.staffStep() >= 3 && n.staffStep() <= 5
                    && Math.abs(n.pageY() * height - (lines.get(s).top() + lines.get(s).bottom()) * .5f) < gap
                    && !score.clockContextSource().ownsNote(i)) {
                aliases.set(i);
                rows.set(s);
                continue;
            }
            if (n.beamCount() != 1 || n.stemDirection() == 0 || n.leadingRestBeats() != 0
                    || n.followingRestBeats() != 0 || slots.get(s)) return false;
            attacks++;
            slots.set(s);
            low = Math.min(low, x);
            high = Math.max(high, x);
        }
        if (rows.cardinality() < 2 || attacks == 0 || attacks == count) return false;
        for (var r : score.rests()) {
            if (r.measureIndex() != 0) continue;
            int s = r.staffIndex();
            if (r.staffCount() != count || s < 0 || s >= count || slots.get(s) || r.durationBeats() != .5)
                return false;
            slots.set(s);
            float x = left + r.positionInMeasure() * span;
            low = Math.min(low, x);
            high = Math.max(high, x);
        }
        if (slots.cardinality() != count || low - left < 2 * gap || high - low > gap) return false;
        rejects.or(aliases);
        return true;
    }


    private static void silentOpening(ScorePageInterpretation page, byte[] labels, Raster image,
            PlayingTechniqueDetector.Staff upper, int[] marks, BitSet rejects) {
        if (upper.index() != 0) return;
        float gap = upper.gap();
        for (int m = 0; m < marks.length; m++) {
            var bar = page.measures().get(m);
            if (Math.abs((bar.left()+bar.right())*.5f*image.w-marks[m]) > gap) return;
        }
        var found = new BitSet();
        var heading = new BitSet();
        for (int i = 0; i < page.notes().size(); i++) {
            var n = page.notes().get(i);
            int m = n.measureIndex();
            if (m >= marks.length || n.staffIndex() != 0) continue;
            if (n.staffCount() != upper.count() || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.tiedFromPrevious()
                    || n.boundaryTies() != 0 || n.crossStaffBeam() || n.tupletDivisor() != 1
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || page.clockContextSource().ownsNote(i)) return;
            var bar = page.measures().get(m);
            int x = Math.round((bar.left()+n.positionInMeasure()*(bar.right()-bar.left()))*image.w);
            int y = Math.round(n.pageY()*image.h);
            boolean rest = Math.abs(x-marks[m]) < .65f*gap && n.staffStep() >= 5 && n.staffStep() <= 6
                    && n.stemDirection() == 0 && n.beamCount() == 0;
            if (!rest) {
                if (n.staffStep() < 12 || n.pageY()*image.h > upper.top()-1.5f*gap) return;
                int symbols = 0, stems = 0, r = Math.round(gap);
                if (x < r || y < r || x+r >= image.w || y+r >= image.h) return;
                for (int row = y-r; row <= y+r; row++) for (int col = x-r; col <= x+r; col++) {
                    int label = labels[row*image.w+col];
                    if (label == OmrMeasurePostProcessor.SYMBOL) symbols++;
                    if (label == OmrMeasurePostProcessor.STEM_OR_REST) stems++;
                }
                if (symbols < .5f*gap*gap || stems > .25f*gap*gap) return;
                heading.set(m);
            }
            found.set(i);
        }
        if (heading.cardinality() >= 2) rejects.or(found);
    }

    // A flat can be labelled twice, once as the next note's accidental and
    // once as a rest. Require its bowl and an independent simultaneous run.
    static ScorePageInterpretation parallelFlat(ScorePageInterpretation page, Raster ink,
            List<PlayingTechniqueDetector.Staff> lines) {
        var notes = page.notes();
        if (lines.size() > 16 || notes.size() > 1024 || page.rests().size() > 256) return page;
        var context = page.clockContextSource();
        var removed = new BitSet();
        ArrayList<ScoreNoteEvent> edited = null;
        for (int ri = 0; ri < page.rests().size(); ri++) {
            var r = page.rests().get(ri);
            if (r.durationBeats() != .25 || r.kind() != ScoreRestEvent.Kind.LITERAL
                    || r.staffCount() != lines.size() || r.staffIndex() < 0 || r.staffIndex() >= lines.size()
                    || r.measureIndex() < 0 || r.measureIndex() >= page.measures().size() || context.ownsRest(ri, r.measureIndex())) continue;
            var bar = page.measures().get(r.measureIndex());
            float gap = lines.get(r.staffIndex()).gap(), span = (bar.right()-bar.left()) * ink.w();
            if (span < 8 * gap) continue;
            var row = new ArrayList<Integer>();
            for (int i = 0; i < notes.size(); i++) {
                var n = notes.get(i);
                if (n.measureIndex() == r.measureIndex() && n.staffCount() == r.staffCount()
                        && n.staffIndex() == r.staffIndex()) row.add(i);
            }
            row.sort(java.util.Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            for (int j = 3; j < row.size(); j++) {
                var last = notes.get(row.get(j));
                var before = notes.get(row.get(j-1));
                float distance = (last.positionInMeasure()-r.positionInMeasure()) * span;
                if (last.beamCount() != 1 || last.stemDirection() == 0 || (last.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FLAT
                        && last.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY)
                        || before.followingRestBeats() != .25f || before.positionInMeasure() >= r.positionInMeasure()
                        || distance < .65f*gap || distance > 1.7f*gap
                        || Math.abs(last.pageY()-r.pageY())*ink.h() > gap) continue;
                int x = Math.round(bar.left()*ink.w()+r.positionInMeasure()*span);
                int y = Math.round(last.pageY()*ink.h());
                if (!ink.flat(x, y, gap) && !ink.flat(x, y+Math.round(.15f*gap), gap)) continue;
                int peers = (1 << lines.size()) - 1;
                int[] offsets = new int[lines.size()];
                for (int k = j-3; k <= j; k++) {
                    var n = notes.get(row.get(k));
                    float step = k == j ? 0 : (notes.get(row.get(k+1)).positionInMeasure()-n.positionInMeasure()) * span;
                    if (context.ownsNote(row.get(k)) || !plainBeam(n) || n.stemDirection() != last.stemDirection()
                            || (k < j && (step < 1.5f*gap || step > 4*gap)) || (k == j-3 && n.beamCount() != 1)
                            || (k < j-1 && n.followingRestBeats() != 0)) { peers = 0; break; }
                    int matches = 0, conflicts = 0;
                    for (var a : notes) {
                        if (a.measureIndex() != n.measureIndex() || a.staffCount() != n.staffCount()
                                || a.staffIndex() == n.staffIndex() || a.staffIndex() < 0 || a.staffIndex() >= lines.size()
                                || Math.abs(a.positionInMeasure()-n.positionInMeasure())*span > .35f*gap) continue;
                        int bit = 1 << a.staffIndex();
                        int offset = a.staffStep() - n.staffStep();
                        if (k == j-3) offsets[a.staffIndex()] = offset;
                        if (offsets[a.staffIndex()] == offset && (matches & bit) == 0
                                && plainBeam(a) && a.beamCount() == 1 && (k == j || a.followingRestBeats() == 0)
                                && (k != j || last.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FLAT
                                || a.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FLAT))
                            matches |= bit;
                        else conflicts |= bit;
                    }
                    peers &= matches & ~conflicts;
                }
                if (peers == 0) continue;
                if (edited == null) edited = new ArrayList<>(notes);
                edited.set(row.get(j-2), notes.get(row.get(j-2)).withBeamCount(1));
                edited.set(row.get(j-1), before.withBeamCount(1).withFollowingRest(0));
                edited.set(row.get(j), last.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FLAT));
                removed.set(ri);
                break;
            }
        }
        if (edited == null) return page;
        var rests = new ArrayList<ScoreRestEvent>();
        for (int i = 0; i < page.rests().size(); i++) if (!removed.get(i)) rests.add(page.rests().get(i));
        return page.withNotes(edited, java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                .withRests(rests).withClockContextSource(context.withoutRestAliases(removed));
    }

    private static boolean plainBeam(ScoreNoteEvent n) {
        return n.beamCount() >= 1 && n.beamCount() <= 2 && n.tupletDivisor() == 1
                && n.leadingRestBeats() == 0 && n.augmentationDots() == 0 && !n.crossStaffBeam()
                && (n.articulations() & NoteOrnament.GRACE) == 0 && n.visualSize() == ScoreNoteEvent.VisualSize.FULL;
    }


    record Raster(byte[] g, int w, int h) {
        boolean ink(int x, int y) {
            return x >= 0 && x < w && y >= 0 && y < h && (g[y * w + x] & 255) < 165;
        }

        // A flat preceding common time has a long left shaft and an open
        // pocket against the lower bowl, unlike a quarter rest.
        boolean flat(int x, int y, float gap) {
            int radius = Math.round(.5f * gap);
            for (int u = x - radius; u <= x; u++) {
                int shaft = 0;
                for (int j = Math.round(-1.2f * gap); j <= .7f * gap; j++)
                    if (ink(u, y + j)) shaft++;
                if (shaft < 1.6f * gap) continue;
                for (int v = y - radius / 2; v <= y + radius / 2; v++)
                    if (!ink(u + radius / 2, v) && ink(u + radius, v)
                            && ink(u + radius / 2, v - radius / 2) && ink(u + radius / 2, v + radius)
                            && !ink(u + radius, v - 2 * radius)) return true;
            }
            return false;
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

        // The curve of a final lowercase letter and its period can resemble
        // a dotted note. Look for the word's shared baseline and blank edges.
        boolean wordEnding(int x, int y, float gap) {
            int left = x - Math.round(5.4f * gap), right = x + Math.round(2 * gap);
            int top = y - Math.round(1.45f * gap), bottom = y + Math.round(.75f * gap);
            if (left < 0 || right >= w || top < 0 || bottom >= h) return false;
            int[] counts = new int[3];
            new PrintedInkComponents().scan(g, w, left, top, right, bottom, 165, (l, t, r, b, area) -> {
                if (b >= bottom || t <= top || b < y || b > y + .46f * gap) return true;
                int width = r - l, height = b - t;
                if (width >= .65f * gap && width <= 1.5f * gap && height >= .85f * gap
                        && height <= 1.5f * gap && area > .32f * gap * gap) {
                    if (x >= l && x < r && y >= t && y < b) counts[0]++;
                    else if (r < x) counts[1]++;
                } else if (l > x + .65f * gap && width > .2f * gap && width < .6f * gap
                        && height > .2f * gap && height < .6f * gap) counts[2]++;
                return true;
            });
            return counts[0] == 1 && counts[1] >= 3 && counts[2] == 1;
        }

        boolean centeredRests(MeasureRegion before, MeasureRegion bar, MeasureRegion after,
                float at, int middle, float gap) {
            for (var b : List.of(before, bar, after)) {
                int center = Math.round((b.left() + b.right()) * .5f * w);
                int block = whole(center, middle, gap);
                if (block < 0 || Math.abs(block-center) > gap || (b == bar && Math.abs(block-at) > .65f*gap))
                    return false;
            }
            return true;
        }

        boolean ledgerFlag(int x, int y, float gap) {
            int r = Math.round(gap);
            if (x < 2*r || x + 2*r >= w || y < 0 || y + 8*r >= h) return false;
            for (int sx = x-3*r/4; sx <= x-r/3; sx++) {
                int from = y+r, end = from, hits = 0;
                for (int j = from; j < y+8*r; j++) {
                    if (!ink(sx,j)) continue;
                    if (j-end > .45f*r) break;
                    end = j;
                    hits++;
                }
                if (hits < 4*r || hits < .85f*(end-from)) continue;
                int open = 0, root = 0;
                for (int j = end-3*r; j < end-r/2; j++) {
                    if (ink(sx-r/3,j) && ink(sx+3*r/2,j)) continue;
                    int dark = 0;
                    for (int i = sx+r/3; i <= sx+3*r/2; i++) if (ink(i,j)) dark++;
                    if (j >= end-3*r/2) {
                        if (ink(sx+r/3,j) && dark >= .25f*r) root++;
                    } else if (dark > .4f*r || ink(sx+r/2,j)) {
                        open = 0;
                        break;
                    } else if (dark > 0) open++;
                }
                if (open >= .85f*r && root >= .25f*r) return true;
            }
            return false;
        }

        boolean quarterHook(byte[] labels, int x, int y, int r) {
            if (x < r || x+r >= w || y < 3*r || y+r >= h) return false;
            int heads = 0, upper = 0, waist = 0, lower = 0, hook = 0;
            for (int j = -2*r; j <= r/2; j++) {
                int body = 0;
                for (int i = -3*r/4; i <= 3*r/4; i++) {
                    int label = labels[(y+j)*w+x+i];
                    if (label == OmrMeasurePostProcessor.NOTEHEAD) heads++;
                    if (label == OmrMeasurePostProcessor.STEM_OR_REST) body++;
                }
                if (j < -r && body >= .55f*r) upper++;
                if (j >= -r && j <= -3*r/4 && body <= .38f*r) waist++;
                if (j > -3*r/4 && j < 0 && body >= .5f*r) lower++;
                if (j >= -r/3 && j <= r/3 && ink(x-r/3,y+j) && !ink(x,y+j)
                        && !ink(x+r/4,y+j) && ink(x+r/2,y+j)) hook++;
            }
            return heads > 0 && heads < .42f*r*r && upper >= .28f*r && waist >= .15f*r
                    && lower >= .24f*r && hook >= .12f*r;
        }

        boolean hanging(int x, int y, int middle, float gap) {
            if (Math.abs(y-middle+.75f*gap) > .65f*gap) return false;
            int block = whole(x,middle,gap);
            if (block < 0 || Math.abs(x-block) > .7f*gap) return false;
            int r = Math.round(gap), solid = 0, clear = 0;
            for (int v = y-r/2; v <= y+r/2; v++) {
                int hits = 0;
                for (int u = block-r/2; u <= block+r/2; u++) if (ink(u,v)) hits++;
                if (hits >= .9f*r && !ink(block-r,v) && !ink(block+r,v)) solid++;
                if (hits == 0 && v < y) clear++;
            }
            return solid >= .2f*r && clear > 0;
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
