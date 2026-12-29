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
        var crops = MeterCandidateSearch.candidates(labels, source, width, height, crop -> {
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
        }, null, measures, null, windows);
        return crops.size() <= 16 ? crops : List.copyOf(crops.subList(0, 16));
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
