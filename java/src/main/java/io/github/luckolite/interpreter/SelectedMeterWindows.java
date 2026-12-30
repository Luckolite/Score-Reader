// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import io.github.luckolite.interpreter.MeterChangeDetector.Crop;
import io.github.luckolite.interpreter.MeterSignatureGeometry.MeterWindow;
import io.github.luckolite.interpreter.MeterSignatureGeometry.SignatureStaff;

/** Search a bounded header only within an unchanged, selected physical staff. */
final class SelectedMeterWindows {
    private SelectedMeterWindows() {}

    record Owned(int measure, MeterWindow window) {}

    static List<Crop> candidates(SelectedMeasureOrigins origins, byte[] labels, byte[] source, byte[] prepared,
            int width, int height, List<MeasureRegion> measures, List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests,
            Set<Integer> alreadyRead) {
        if (origins == null || origins.incomplete() || source == null || source.length != (long) width * height)
            return List.of();
        var seen = new IdentityHashMap<Object, Boolean>();
        var owners = new ArrayList<Owned>();
        for (int i = 0; i < measures.size() && owners.size() < 48; i++) {
            var bar = measures.get(i);
            var origin = origins.origin(bar, labels, source, width, height);
            if (origin == null) origin = origins.origin(bar, labels, prepared, width, height);
            if (origin == null || seen.put(origin.system, true) != null || alreadyRead.contains(i)) continue;
            for (int staff = 0; staff < origin.members.size(); staff++) {
                var member = origin.members.get(staff);
                float firstAttack = Float.POSITIVE_INFINITY;
                for (var note : notes)
                    if (note.measureIndex() == i && note.staffIndex() == staff
                            && note.staffCount() == origin.members.size() && !note.crossStaffBeam())
                        firstAttack = Math.min(firstAttack,
                                width * (bar.left() + note.positionInMeasure() * (bar.right() - bar.left())));
                var window = atOpening(member, bar, firstAttack, width);
                if (window != null) owners.add(new Owned(i, window));
                if (owners.size() >= 48) break;
            }
        }
        if (owners.isEmpty()) return List.of();
        var windows = owners.stream().map(Owned::window).toList();
        java.util.function.Predicate<Crop> eligible = crop -> {
            int bar = MeterChangeDetector.followingMeasure(crop, width, height, measures);
            if (bar < 0 || alreadyRead.contains(bar)) return false;
            for (var owner : owners) {
                var window = owner.window();
                if (owner.measure() != bar || crop.left() < window.left() - 3 || crop.right() > window.right() + 3
                        || !hasPhase(crop, window.geometry(), width)) continue;
                return MeterChangeDetector.precedesNotes(crop, labels, source, width, height, bar, measures, notes)
                        && !MeterCandidateSourcePolicy.ownedByRest(crop, bar, measures, rests, source, width, height);
            }
            return false;
        };
        var crops = MeterCandidateSearch.candidates(labels, source, width, height, eligible,
                null, measures, null, windows);
        if (crops.size() >= 16) return List.copyOf(crops.subList(0, 16));
        // A projected opening can drift several pixels along a curved row.
        // Keep the original request and let the caller reject competing readings.
        for (var crop : crops) {
            if (MeterChangeDetector.followingMeasure(crop, width, height, measures) != 0) continue;
            var aligned = localPhase(crop, source, width, height);
            if (aligned != null && !crops.contains(aligned) && eligible.test(aligned)
                    && MeterChangeDetector.followingMeasure(aligned, width, height, measures) == 0) {
                var extended = new ArrayList<>(crops);
                extended.add(aligned);
                return List.copyOf(extended);
            }
        }
        return crops;
    }

    // Require independent proof from all five lines on both sides of a compact pair.
    static Crop localPhase(Crop crop, byte[] source, int width, int height) {
        float gap = crop.gap();
        int span = crop.right() - crop.left(), radius = Math.round(gap * .35f);
        if (gap < 8 || gap > 35 || span < gap || span > gap * 2.2f
                || crop.left() < 4 || crop.right() > width - 4
                || crop.firstLine() < radius || crop.firstLine() + Math.round(4 * gap) + radius >= height)
            return null;
        int[] offsets = new int[10];
        for (int i = 0; i < offsets.length; i++) {
            int x = i % 2 == 0 ? crop.left() - 4 : crop.right();
            int row = crop.firstLine() + Math.round((i / 2) * gap);
            int lowest = 1021, middle = 0;
            for (int d = -radius; d <= radius; d++) {
                int at = (row + d) * width + x;
                int ink = (source[at] & 255) + (source[at + 1] & 255)
                        + (source[at + 2] & 255) + (source[at + 3] & 255);
                if (d == 0) middle = ink;
                if (ink < lowest) {
                    lowest = ink;
                    offsets[i] = d;
                }
            }
            if (middle - lowest < 96 || (i % 2 == 1 && Math.abs(offsets[i] - offsets[i - 1]) > 1))
                return null;
        }
        java.util.Arrays.sort(offsets);
        int shift = offsets[5];
        if (Math.abs(shift) < 2 || offsets[0] < shift - 2 || offsets[9] > shift + 2
                || offsets[0] * offsets[9] <= 0 || crop.top() + shift < 0 || crop.bottom() + shift > height)
            return null;
        return new Crop(crop.left(), crop.top() + shift, crop.right(), crop.bottom() + shift,
                crop.firstLine() + shift, gap);
    }

    private static MeterWindow atOpening(SelectedMeasureOrigins.PhysicalMember member,
            MeasureRegion bar, float firstAttack, int width) {
        if (!Float.isFinite(firstAttack) || !(member.gap >= 8 && member.gap <= 35)) return null;
        int edge = Math.round(bar.left() * width);
        int anchor = Math.max(member.left + 4, Math.round(edge - member.gap));
        if (anchor >= firstAttack || anchor + 4 > member.right) return null;
        var rails = member.physicalRows(anchor, width);
        var before = member.physicalRows(anchor - 4, width);
        var after = member.physicalRows(anchor + 4, width);
        if (rails == null || before == null || after == null) return null;
        float gap = (rails[4] - rails[0]) / 4;
        float slope = (after[0] - before[0]) / 8;
        if (!(gap >= 8 && gap <= 35) || Math.abs(slope) > .30f) return null;
        int left = Math.max(Math.max(0, member.left), Math.round(edge - 8 * gap));
        int right = Math.min(Math.min(width, member.right),
                Math.round(Math.min(edge + 3 * gap, firstAttack - gap * .2f)));
        if (right - left < 1.0f * gap) return null;
        int[] rows = new int[5];
        for (int line = 0; line < rows.length; line++)
            rows[line] = Math.round(rails[line] - slope * (anchor - width * .5f));
        return new MeterWindow(new SignatureStaff(new RawStaffLineDetector.StaffLines(rows, gap), slope), left, right);
    }

    private static boolean hasPhase(Crop crop, SignatureStaff frame, int width) {
        float x = (crop.left() + crop.right()) * .5f;
        float y = frame.lines().top() + frame.slope() * (x - width * .5f);
        return Math.abs(y - crop.firstLine()) <= crop.gap() * .35f;
    }
}
