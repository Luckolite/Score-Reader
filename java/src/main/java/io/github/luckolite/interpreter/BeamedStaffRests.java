// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;

/** A one-stem beam may terminate at a displaced eighth rest in a different staff space. */
final class BeamedStaffRests {
    private BeamedStaffRests() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, byte[] source,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        if (gray == null || source == null || gray.length != (long) width * height
                || source.length != gray.length || score.meterChanges().isEmpty()
                || !score.multiRestGroups().isEmpty() || score.notes().size() > 4096
                || score.rests().size() > 1024 || staffs.size() > 128) return score;
        var notes = score.notes();
        ArrayList<ScoreNoteEvent> edited = null;
        ArrayList<ScoreRestEvent> rests = null;
        int previous = -1;
        for (int start = 0, end; start < notes.size(); start = end) {
            var first = notes.get(start);
            int bar = first.measureIndex();
            if (bar <= previous || bar >= score.measures().size()) return score;
            previous = bar;
            end = start + 1;
            while (end < notes.size() && notes.get(end).measureIndex() == bar) end++;
            if (end - start < 5 || end - start > 64 || first.staffCount() < 2 || first.staffCount() > 3
                    || bar == 0 && score.openingPickup()) continue;
            var region = score.measures().get(bar);
            if (region.cadenceQuarterBeats() != 0) continue;
            ScoreMeterChange meter = null;
            for (var change : score.meterChanges())
                if (change.measureIndex() <= bar && (meter == null || change.measureIndex() > meter.measureIndex()))
                    meter = change;
            if (meter == null || meter.denominator() != 4 || meter.numerator() < 2 || meter.numerator() > 6) continue;
            var row = notes.subList(start, end);
            var silence = new ArrayList<ScoreRestEvent>();
            for (var r : score.rests()) if (r.measureIndex() == bar) silence.add(r);
            var interlocked = InterlockingBeamRests.closingBeat(row, silence, meter.numerator(), region,
                    gray, source, width, height, staffs);
            if (interlocked != null) {
                if (edited == null) {
                    edited = new ArrayList<>(notes);
                    rests = new ArrayList<>(score.rests());
                }
                for (int i = 0; i < row.size(); i++) edited.set(start + i, interlocked.notes().get(i));
                rests.removeAll(silence);
                rests.addAll(interlocked.rests());
                continue;
            }
            for (int hand = 0; hand < first.staffCount(); hand++) {
                var repair = recover(row, silence, meter.numerator(), hand, region, gray, source,
                        width, height, staffs);
                if (repair == null) continue;
                if (edited == null) {
                    edited = new ArrayList<>(notes);
                    rests = new ArrayList<>(score.rests());
                }
                if (repair.dot >= 0) clearDots(row, repair.dot, edited.subList(start, end));
                rests.add(repair.rest);
                break;
            }
        }
        if (edited == null) return score;
        rests.sort(Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return score.withRestTiming(edited, score.rests()).withRests(rests);
    }

    private record Repair(ScoreRestEvent rest, int dot) {}

    private static Repair recover(List<ScoreNoteEvent> row, List<ScoreRestEvent> silence,
            int beats, int hand, MeasureRegion region, byte[] gray, byte[] source,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        var ids = new ArrayList<Integer>();
        for (int i = 0; i < row.size(); i++) if (row.get(i).staffIndex() == hand) ids.add(i);
        if (ids.size() < 2) return null;
        ids.sort(Comparator.comparingDouble(i -> row.get(i).positionInMeasure()));
        double deficit = beats;
        for (var r : silence) if (r.staffIndex() == hand) deficit -= r.durationBeats();
        float last = -1;
        for (int id : ids) {
            var n = row.get(id);
            if (n.positionInMeasure() - last < .018f) continue;
            last = n.positionInMeasure();
            deficit -= ScoreNoteTiming.writtenDurationBeats(n);
        }
        if (deficit != .5 && deficit != .25) return null;

        PlayingTechniqueDetector.Staff staff = null;
        for (var s : staffs) {
            float y = (s.top() + s.bottom()) * .5f / height;
            if (s.index() != hand || s.count() != row.get(0).staffCount() || y < region.top() || y > region.bottom())
                continue;
            if (staff != null) return null;
            staff = s;
        }
        if (staff == null || !(staff.gap() >= 10 && staff.gap() <= 32)) return null;
        float gap = staff.gap(), mid = (staff.top() + staff.bottom()) * .5f;
        float left = region.left() * width, span = (region.right() - region.left()) * width;
        if (!(span >= gap * 4 && span <= gap * 64)) return null;
        var ink = new PrintedRestBeamEnd(gray, source, width, height, gap);
        Repair found = null;
        for (int id : ids) {
            var n = row.get(id);
            int sign = n.stemDirection();
            boolean dot = deficit == .25;
            if (n.beamCount() != 1 || sign == 0 || n.augmentationDots() != (dot ? 1 : 0)) continue;
            float head = left + span * n.positionInMeasure();
            boolean chord = false;
            float lo = Math.max(left, head - 10 * gap), hi = Math.min(left + span, head + (dot ? 4 : 10) * gap);
            for (int i : ids) {
                float other = left + span * row.get(i).positionInMeasure();
                if (id != i && Math.abs(other - head) < .018f * span) chord = true;
                if (other < head - .018f * span) lo = Math.max(lo, other);
                if (other > head + .018f * span) hi = Math.min(hi, other);
            }
            for (var r : silence) if (r.staffIndex() == hand) {
                float x = left + span * r.positionInMeasure();
                if (x < head) lo = Math.max(lo, x);
                else hi = Math.min(hi, x);
            }
            for (int step = 1; step <= 4; step++) {
                float cy = mid + sign * step * gap;
                if (dot && Math.abs(cy - .5f * gap - n.pageY() * height) > .8f * gap) continue;
                for (int x = Math.round(lo + gap); x < hi - gap; x++) {
                    if (Math.abs(head - x) < 1.8f * gap || dot && x < head || !ink.hook(x, cy, false)) continue;
                    float beamMid = mid + sign * Math.max(0, step - 2) * gap;
                    if (!ink.beamEnd(x, beamMid, head, sign, false)
                            && !(dot && chord && sign > 0 && ink.beamEnd(x, beamMid - gap, head, sign, false))) continue;
                    if (dot && separateDot(ink, head, x, cy, gap)) continue;
                    if (found != null && (Math.abs(found.rest.positionInMeasure() * span + left - x) > .45f * gap
                            || Math.abs(found.rest.pageY() * height - cy) > .35f * gap)) return null;
                    found = new Repair(new ScoreRestEvent(n.measureIndex(), (x-left)/span, cy/height,
                            1.75f*gap/height, hand, n.staffCount(), .5), dot ? id : -1);
                }
            }
        }
        if (found == null) return null;
        // A bulb can masquerade as the owner's augmentation dot. Require the
        // undotted reading and the recovered rest to close every printed part.
        var proposed = new ArrayList<>(row);
        if (found.dot >= 0 && !clearDots(row, found.dot, proposed)) return null;
        var trial = new ArrayList<>(silence);
        trial.add(found.rest);
        var plan = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        GrandStaffPulseClock.alignedRestColumns(proposed, trial, beats, plan);
        return plan.isEmpty() ? null : found;
    }

    // A dot on a shared shaft was propagated to the entire attack. Never
    // clear just one member, or merge different rhythms at the same x.
    private static boolean clearDots(List<ScoreNoteEvent> row, int owner, List<ScoreNoteEvent> out) {
        var n = row.get(owner);
        for (int i = 0; i < row.size(); i++) {
            var other = row.get(i);
            if (other.staffIndex() != n.staffIndex()
                    || Math.abs(other.positionInMeasure() - n.positionInMeasure()) >= .018f) continue;
            if (other.augmentationDots() != 1 || other.beamCount() != 1
                    || other.stemDirection() != n.stemDirection()) return false;
            out.set(i, other.withoutAugmentationDots());
        }
        return true;
    }

    // A separate printed dot between head and bulb rules out the alias.
    private static boolean separateDot(PrintedRestBeamEnd ink, float head, float rest, float cy, float gap) {
        for (int x = Math.round(head + .8f * gap); x < rest - .6f * gap; x++)
            if (ink.dark(x, cy - .5f * gap)) return true;
        return false;
    }
}
