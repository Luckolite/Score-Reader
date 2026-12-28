// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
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
        var source = append(score.beamSource(), pairs, score.notes());
        return source == score.beamSource() ? score : score.withBeamSource(source);
    }

    /** Keep each physical hand's printed rails available to the independent duration proofs. */
    static List<ScoreBeamSource.ResolvedGroup> physicalBeamRuns(
            ScoreBeamSource.Resolution source, List<ScoreNoteEvent> notes) {
        var runs = new ArrayList<ScoreBeamSource.ResolvedGroup>();
        for (var group : source.groups()) {
            var cuts = primaryCrossings(group, notes);
            if (cuts.isEmpty()) {
                runs.add(group);
                continue;
            }
            int from = 0;
            for (int index = 0; index <= cuts.size(); index++) {
                int until = index < cuts.size() ? cuts.get(index) : group.columns().size();
                if (until - from >= 2) runs.add(localRun(group, from, until));
                from = until;
            }
        }
        return runs;
    }

    private static List<Integer> primaryCrossings(ScoreBeamSource.ResolvedGroup group, List<ScoreNoteEvent> notes) {
        if (group.columns().size() < 3 || group.source().tupletMark() != null) return List.of();
        var cuts = new ArrayList<Integer>();
        int prior = -1;
        int bar = -1;
        for (int index = 0; index < group.columns().size(); index++) {
            var column = group.columns().get(index);
            if (!column.usable() || column.owners().size() != column.source().members().size()) return List.of();
            var head = notes.get(column.owners().get(0));
            if (index == 0) bar = head.measureIndex();
            final int measure = bar;
            int staff = head.staffIndex();
            if (column.owners().stream().map(notes::get)
                    .anyMatch(n -> !inPiano(n, measure) || n.staffIndex() != staff)) return List.of();
            if (prior >= 0 && staff != prior) {
                if (group.bridgeMask(index - 1) != 1) return List.of();
                cuts.add(index);
            }
            prior = staff;
        }
        return cuts;
    }

    private static ScoreBeamSource.ResolvedGroup localRun(ScoreBeamSource.ResolvedGroup group, int from, int until) {
        var source = group.source();
        var hooks = source.hooks().stream().filter(h -> h.columnIndex() >= from && h.columnIndex() < until)
                .map(h -> new ScoreBeamSource.Hook(h.columnIndex() - from, h.level(), h.direction())).toList();
        var run = new ScoreBeamSource.Group(source.id(), source.columns().subList(from, until),
                source.bridges().subList(from, until - 1), hooks);
        return new ScoreBeamSource.ResolvedGroup(run, group.columns().subList(from, until));
    }

    private static final int MAX_CHAIN_COLUMNS = 32;

    static ScoreBeamSource append(ScoreBeamSource source, List<CrossStaffBeamDetector.OpposedPair> pairs,
            List<ScoreNoteEvent> notes) {
        if (pairs.isEmpty() || notes.size() != source.noteOrigins().size()) return source;
        var ownerSlots = new HashMap<ScoreBeamSource.Anchor, Integer>();
        var origins = source.noteOrigins();
        for (int index = 0; index < origins.size(); index++) {
            var anchor = origins.get(index).orElse(null);
            if (anchor != null && ownerSlots.putIfAbsent(anchor, index) != null) ownerSlots.put(anchor, -1);
        }
        var members = new HashMap<ScoreBeamSource.Anchor, ScoreBeamSource.Group>();
        var detached = new HashSet<ScoreBeamSource.Anchor>();
        var groups = new LinkedHashMap<String, ScoreBeamSource.Group>();
        long retainedColumns = source.detachedColumns().size();
        for (var column : source.detachedColumns()) detached.addAll(column.members());
        for (var group : source.groups()) {
            put(group, groups, members);
            retainedColumns += group.columns().size();
        }
        boolean updated = false;
        for (var pair : pairs) {
            if (pair.first() < 0 || pair.first() >= pair.second() || pair.second() >= origins.size()) continue;
            var first = origins.get(pair.first()).orElse(null);
            var second = origins.get(pair.second()).orElse(null);
            var before = notes.get(pair.first());
            var after = notes.get(pair.second());
            int bar = before.measureIndex();
            if (first == null || second == null || first.pageIndex() != second.pageIndex()
                    || ownerSlots.get(first) != pair.first() || ownerSlots.get(second) != pair.second()
                    || detached.contains(first) || detached.contains(second)
                    || !inPiano(before, bar) || !inPiano(after, bar)
                    || before.staffIndex() == after.staffIndex()
                    || !(before.positionInMeasure() < after.positionInMeasure())) continue;
            var left = members.get(first);
            var right = members.get(second);
            if (left != null && left == right
                    || !validArm(left, first, true, bar, notes, ownerSlots)
                    || !validArm(right, second, false, bar, notes, ownerSlots)) continue;
            int additional = (left == null ? 1 : 0) + (right == null ? 1 : 0);
            if (retainedColumns + additional > ScoreBeamSource.MAX_COLUMNS
                    || armSize(left) + armSize(right) > MAX_CHAIN_COLUMNS) continue;
            String id = left != null ? left.id() : right != null ? right.id()
                    : "braced-pair-" + first.pageIndex() + "-" + first.noteIndex() + "-" + second.noteIndex();
            if (left == null && right == null && groups.containsKey(id)) continue;
            var merged = join(id, left, first, right, second);
            if (left != null && right != null) groups.remove(right.id());
            put(merged, groups, members);
            retainedColumns += additional;
            updated = true;
        }
        return updated ? new ScoreBeamSource(List.copyOf(groups.values()), source.detachedColumns(), origins) : source;
    }

    private static void put(ScoreBeamSource.Group group, Map<String, ScoreBeamSource.Group> groups,
            Map<ScoreBeamSource.Anchor, ScoreBeamSource.Group> members) {
        groups.put(group.id(), group);
        for (var column : group.columns())
            for (var owner : column.members()) members.put(owner, group);
    }

    private static int armSize(ScoreBeamSource.Group group) {
        return group == null ? 1 : group.columns().size();
    }

    private static boolean validArm(ScoreBeamSource.Group group, ScoreBeamSource.Anchor endpoint,
            boolean tail, int bar, List<ScoreNoteEvent> notes, Map<ScoreBeamSource.Anchor, Integer> owners) {
        if (group == null) return true;
        var columns = group.columns();
        if (group.tupletMark() != null || columns.size() >= MAX_CHAIN_COLUMNS
                || !columns.get(tail ? columns.size() - 1 : 0).members().equals(List.of(endpoint))) return false;
        float previous = -1;
        for (var column : columns) {
            float left = Float.POSITIVE_INFINITY;
            float right = -1;
            int staff = -1;
            for (var anchor : column.members()) {
                int index = owners.getOrDefault(anchor, -1);
                if (index < 0) return false;
                var note = notes.get(index);
                if (!inPiano(note, bar) || staff >= 0 && staff != note.staffIndex()
                        || !Float.isFinite(note.positionInMeasure())) return false;
                staff = note.staffIndex();
                left = Math.min(left, note.positionInMeasure());
                right = Math.max(right, note.positionInMeasure());
            }
            if (left <= previous) return false;
            previous = right;
        }
        return true;
    }

    private static boolean inPiano(ScoreNoteEvent note, int bar) {
        return note.measureIndex() == bar && note.kind() == ScoreNoteEvent.Kind.PITCHED
                && note.staffCount() == 3 && (note.staffIndex() == 1 || note.staffIndex() == 2);
    }

    private static ScoreBeamSource.Group join(String id, ScoreBeamSource.Group left, ScoreBeamSource.Anchor first,
            ScoreBeamSource.Group right, ScoreBeamSource.Anchor second) {
        var columns = new ArrayList<ScoreBeamSource.Column>();
        var bridges = new ArrayList<Integer>();
        var hooks = new ArrayList<ScoreBeamSource.Hook>();
        appendArm(columns, bridges, hooks, left, first);
        bridges.add(1);
        appendArm(columns, bridges, hooks, right, second);
        return new ScoreBeamSource.Group(id, columns, bridges, hooks);
    }

    private static void appendArm(List<ScoreBeamSource.Column> columns, List<Integer> bridges,
            List<ScoreBeamSource.Hook> hooks, ScoreBeamSource.Group group, ScoreBeamSource.Anchor endpoint) {
        if (group == null) {
            columns.add(new ScoreBeamSource.Column(List.of(endpoint)));
            return;
        }
        int shift = columns.size();
        columns.addAll(group.columns());
        bridges.addAll(group.bridges());
        for (var hook : group.hooks())
            hooks.add(new ScoreBeamSource.Hook(shift + hook.columnIndex(), hook.level(), hook.direction()));
    }
}
