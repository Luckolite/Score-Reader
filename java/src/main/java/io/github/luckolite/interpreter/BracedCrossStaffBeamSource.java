// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

/** Preserve the connected note owners in the existing printed-beam source. */
final class BracedCrossStaffBeamSource {
    private BracedCrossStaffBeamSource() {}

    static ScorePageInterpretation recover(ScorePageInterpretation score,
            List<MixedStaffBrace.SystemPair> braces, List<PlayingTechniqueDetector.Staff> staffs,
            byte[] original, byte[] prepared, int width, int height) {
        if (braces.stream().noneMatch(row -> row.staffCount() == 3)
                || score.beamSource().noteOrigins().stream().allMatch(java.util.Optional::isEmpty)) return score;
        var heads = new ArrayList<CrossStaffBeamDetector.Head>(
                java.util.Collections.nCopies(score.notes().size(), null));
        var uniqueStaffs = new HashMap<Integer, List<PlayingTechniqueDetector.Staff>>();
        for (int i = 0; i < score.notes().size(); i++) {
            var note = score.notes().get(i);
            int bar = note.measureIndex();
            if (bar < 0 || bar >= score.measures().size() || note.staffCount() != 3 || note.staffIndex() == 0
                    || !CrossStaffBeamDetector.eligibleOpposedNote(note)) continue;
            var box = score.measures().get(bar);
            var within = uniqueStaffs.computeIfAbsent(bar, ignored -> staffs.stream()
                    .filter(staff -> staff.count() == 3 && (staff.index() == 1 || staff.index() == 2)
                            && staff.top() >= box.top() * height - staff.gap() * .5f
                            && staff.bottom() <= box.bottom() * height + staff.gap() * .5f)
                    .toList());
            if (within.size() != 2 || within.get(0).index() == within.get(1).index()) continue;
            var staff = within.get(0).index() == note.staffIndex() ? within.get(0) : within.get(1);
            float x = (box.left() + note.positionInMeasure() * (box.right() - box.left())) * width;
            float y = note.pageY() * height;
            if (!Float.isFinite(x + y) || x < 0 || x >= width || y < 0 || y >= height) continue;
            heads.set(i, new CrossStaffBeamDetector.Head(x, y, staff.gap()));
        }
        var pairs = CrossStaffBeamDetector.bracedOpposedPairs(score.notes(), heads, original, prepared,
                width, height, score.measures(), braces);
        var source = append(score.beamSource(), pairs);
        return source == score.beamSource() ? score : score.withBeamSource(source);
    }

    static ScoreBeamSource append(ScoreBeamSource source, List<CrossStaffBeamDetector.OpposedPair> pairs) {
        if (pairs.isEmpty()) return source;
        var ownerCounts = new HashMap<ScoreBeamSource.Anchor, Integer>();
        for (var origin : source.noteOrigins()) origin.ifPresent(anchor -> ownerCounts.merge(anchor, 1, Integer::sum));
        var claimed = new HashSet<ScoreBeamSource.Anchor>();
        for (var group : source.groups())
            for (var column : group.columns()) claimed.addAll(column.members());
        for (var column : source.detachedColumns()) claimed.addAll(column.members());
        var groups = new ArrayList<>(source.groups());
        var ids = new HashSet<String>();
        long columns = source.detachedColumns().size();
        for (var group : groups) {
            ids.add(group.id());
            columns += group.columns().size();
        }
        var origins = source.noteOrigins();
        for (var pair : pairs) {
            if (pair.first() < 0 || pair.first() >= pair.second() || pair.second() >= origins.size()) continue;
            var first = origins.get(pair.first()).orElse(null);
            var second = origins.get(pair.second()).orElse(null);
            if (first == null || second == null || first.pageIndex() != second.pageIndex()
                    || ownerCounts.get(first) != 1 || ownerCounts.get(second) != 1
                    || claimed.contains(first) || claimed.contains(second)) continue;
            String id = "braced-pair-" + first.pageIndex() + "-" + first.noteIndex() + "-" + second.noteIndex();
            if (columns > ScoreBeamSource.MAX_COLUMNS - 2 || groups.size() >= ScoreBeamSource.MAX_COLUMNS)
                break;
            if (!ids.add(id)) continue;
            columns += 2;
            groups.add(new ScoreBeamSource.Group(id,
                    List.of(new ScoreBeamSource.Column(List.of(first)), new ScoreBeamSource.Column(List.of(second))),
                    List.of(1), List.of()));
            claimed.add(first);
            claimed.add(second);
        }
        return groups.size() == source.groups().size() ? source
                : new ScoreBeamSource(groups, source.detachedColumns(), origins);
    }
}

