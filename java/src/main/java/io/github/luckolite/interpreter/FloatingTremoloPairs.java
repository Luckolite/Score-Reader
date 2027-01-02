// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class FloatingTremoloPairs {
    private FloatingTremoloPairs() {}

    private record FloatingLane(int measure, int staff, int count) {}

    private record FloatingChord(List<Integer> members, Component head, float gap) {}

    private record FloatingPair(
            FloatingChord left, FloatingChord right, FloatingTremoloStrokes.Mark mark,
            List<Integer> rails, int dots, int otherStaff, Component missingHead) {}

    private record JoinedPair(int first, int second, int step, int opposite,
            ScoreTremoloSource.Evidence proof) {}

    private static void retainJoinedTremolos(byte[] gray, byte[] corrected, int width, int height,
            List<ScoreNoteEvent> notes, List<Component> heads, List<DetectedNote> joined,
            List<ScoreTremoloSource.Pair> retained, java.util.Set<Integer> used) {
        var linked = new ArrayList<JoinedPair>();
        int[] stemClaims = new int[notes.size()];
        var halves = new java.util.HashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size() && i < joined.size(); i++) {
            var n = notes.get(i);
            if (!used.contains(i) && JoinedTremoloStrokes.endpoint(n))
                halves.computeIfAbsent(n.measureIndex(), key -> new ArrayList<>()).add(i);
        }
        for (var candidates : halves.values()) {
            if (candidates.size() < 2) continue;
            for (int i : candidates) {
                var first = notes.get(i);
                var a = heads.get(i);
                float gap = joined.get(i).staffGap();
                for (int j : candidates) {
                    var second = notes.get(j);
                    if (first.stemDirection() != second.stemDirection()
                            || second.positionInMeasure() <= first.positionInMeasure()
                            || first.staffCount() != second.staffCount()) continue;
                    var b = heads.get(j);
                    var mark = JoinedTremoloStrokes.detect(corrected, gray, width, height, gap,
                            a.centerX(), a.centerY(), b.centerX(), b.centerY(), first.stemDirection());
                    if (mark == null || !floatingOpenHead(gray, width, a, gap)
                            || !floatingOpenHead(gray, width, b, gap)
                            || !floatingOpenHead(corrected, width, a, gap)
                            || !floatingOpenHead(corrected, width, b, gap)) continue;
                    int step = first.staffStep() - Math.round((b.centerY() - a.centerY()) * 2 / gap);
                    if (first.staffIndex() != second.staffIndex()
                            && !(first.staffCount() == 2 && Math.abs(second.staffStep() - 4) > 10
                                && Math.abs(step - 4) < Math.abs(second.staffStep() - 4)
                                && second.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY)) continue;
                    int merged = -1;
                    boolean safe = true;
                    for (int k = 0; k < notes.size(); k++) {
                        if (k == i || k == j) continue;
                        var n = notes.get(k);
                        if (n.measureIndex() != first.measureIndex() || n.staffIndex() != first.staffIndex()
                                || n.staffCount() != first.staffCount()) continue;
                        if (n.positionInMeasure() <= first.positionInMeasure() + .018f
                                || n.positionInMeasure() >= second.positionInMeasure() - .018f) continue;
                        if (JoinedTremoloStrokes.regular(n) && n.stemDirection() == -first.stemDirection()) continue;
                        var other = heads.get(k);
                        if (merged < 0 && !used.contains(k) && n.stemDirection() == 0
                                && JoinedTremoloStrokes.regular(n.withStemDirection(-first.stemDirection())) && n.unbeamedDurationBeats() == 2
                                && other.minX() <= a.centerX() && other.maxX() >= a.centerX()
                                && other.maxX() - other.minX() > 2 * gap) {
                            int dir = -first.stemDirection();
                            float x = dir == 1 ? other.maxX() - gap * .64f : other.minX() + gap * .64f;
                            float y = dir == 1 ? other.minY() + gap * .55f : other.maxY() - gap * .55f;
                            if (PairedTremoloInk.stem(gray, width, height, x, y, gap, dir) != null
                                    && PairedTremoloInk.stem(corrected, width, height, x, y, gap, dir) != null) {
                                merged = k;
                                continue;
                            }
                        }
                        safe = false;
                    }
                    if (!safe) continue;
                    linked.add(new JoinedPair(i, j, step, merged, mark));
                    stemClaims[i]++;
                    stemClaims[j]++;
                }
            }
        }
        for (var row : linked) {
            int i = row.first(), j = row.second();
            if (stemClaims[i] != 1 || stemClaims[j] != 1) continue;
            var first = notes.get(i);
            var second = notes.get(j);
            if (first.staffIndex() != second.staffIndex())
                notes.set(j, JoinedTremoloStrokes.onStaff(second, first, row.step()));
            if (row.opposite() >= 0)
                notes.set(row.opposite(), notes.get(row.opposite()).withStemDirection(-first.stemDirection()));
            retained.add(new ScoreTremoloSource.Pair("stem-tremolo:" + i + ":" + j,
                    List.of(new ScoreTremoloSource.Anchor(0, i)),
                    List.of(new ScoreTremoloSource.Anchor(0, j)), 2, List.of(row.proof()),
                    ScoreTremoloSource.ClockPolicy.SHARED_DURATION));
            used.add(i);
            used.add(j);
        }
    }

    static void retainFloatingTremolos(
            byte[] labels, byte[] gray, byte[] corrected, int width, int height,
            List<ScoreNoteEvent> notes, List<Component> heads, List<DetectedNote> joined,
            List<ScoreTremoloSource.Pair> retained) {
        if (gray == null || heads.size() != notes.size()) return;
        var used = new java.util.HashSet<Integer>();
        for (var pair : retained) {
            for (var anchor : pair.first()) used.add(anchor.noteIndex());
            for (var anchor : pair.second()) used.add(anchor.noteIndex());
        }
        retainJoinedTremolos(gray, corrected, width, height, notes, heads, joined, retained, used);
        var lanes = new java.util.LinkedHashMap<FloatingLane, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            ScoreNoteEvent n = notes.get(i);
            lanes.computeIfAbsent(new FloatingLane(n.measureIndex(), n.staffIndex(), n.staffCount()), key -> new ArrayList<>()).add(i);
        }
        var floating = new ArrayList<FloatingPair>();
        for (var lane : lanes.values()) {
            var chords = new ArrayList<FloatingChord>();
            lane.sort(java.util.Comparator.comparingDouble(i -> heads.get(i).centerX()));
            for (int id : lane) {
                var n = notes.get(id);
                var h = heads.get(id);
                if (id >= joined.size() || used.contains(id)) continue;
                float gap = joined.get(id).staffGap();
                if (gap <= 0) continue;
                if (floatingEndpoint(n)) {
                    if (!floatingOpenHead(gray, width, h, gap)) continue;
                } else {
                    if (lane.size() != 2) continue;
                    var mate = notes.get(lane.get(lane.get(0) == id ? 1 : 0));
                    if (!floatingEndpoint(mate) || mate.unbeamedDurationBeats() != 4
                            || mate.stemDirection() != 0 || mate.augmentationDots() != 0
                            || !obscuredFloatingWhole(n, h, gap, gray, corrected, width, height)) continue;
                }
                FloatingChord last = chords.isEmpty() ? null : chords.get(chords.size() - 1);
                if (last != null && Math.abs(last.head.centerX() - h.centerX()) <= gap * .4f
                        && notes.get(last.members.get(0)).unbeamedDurationBeats()
                                == n.unbeamedDurationBeats()) {
                    last.members.add(id);
                } else {
                    var members = new ArrayList<Integer>();
                    members.add(id);
                    chords.add(new FloatingChord(members, h, gap));
                }
            }
            for (int i = 0; i + 1 < chords.size(); i++) {
                var left = chords.get(i);
                var right = chords.get(i + 1);
                var a = notes.get(left.members.get(0));
                var b = notes.get(right.members.get(0));
                if (Math.abs(left.gap - right.gap) > left.gap * .2f
                        || a.unbeamedDurationBeats() != b.unbeamedDurationBeats()
                        && a.unbeamedDurationBeats() != 1 && b.unbeamedDurationBeats() != 1) continue;
                float gap = (left.gap + right.gap) * .5f;
                int ax = Math.round(left.head.centerX()), bx = Math.round(right.head.centerX());
                float ay = left.head.centerY(), by = right.head.centerY();
                var mark = FloatingTremoloStrokes.find(labels, gray, width, height, ax, bx,
                        Math.round(Math.min(ay, by) - gap * 4.25f),
                        Math.round(Math.max(ay, by) + gap * .5f), gap);
                if (mark == null) continue;
                var rails = new ArrayList<Integer>();
                boolean clear = true;
                for (int id : lane) {
                    var h = heads.get(id);
                    if (h.centerX() <= ax + gap * .42f || h.centerX() >= bx - gap * .42f) continue;
                    if (used.contains(id)
                            || !floatingRailHead(labels, gray, width, height, h, gap, mark, notes.get(id))) {
                        clear = false;
                        break;
                    }
                    rails.add(id);
                }
                if (!clear || left.members.stream().anyMatch(id -> notes.get(id).followingRestBeats() > 0)
                        || right.members.stream().anyMatch(id -> notes.get(id).leadingRestBeats() > 0)) continue;
                int firstDots = floatingChordDots(left, gray, width, height, notes);
                int secondDots = floatingChordDots(right, gray, width, height, notes);
                if (firstDots != secondDots) continue;
                int otherStaff = lowerFloatingWholeMember(left, notes, heads, gray, width, height);
                if (used.contains(otherStaff)) continue;
                Component missing = firstDots == 2
                        ? lowerFloatingHalfMember(left, notes, heads, labels, gray, width, height)
                        : null;
                floating.add(new FloatingPair(left, right, mark, rails, firstDots, otherStaff, missing));
            }
        }
        if (floating.isEmpty()) return;
        int[] claims = new int[notes.size()];
        for (var pair : floating) {
            for (int id : pair.left.members) claims[id]++;
            for (int id : pair.right.members) claims[id]++;
            for (int id : pair.rails) claims[id]++;
            if (pair.otherStaff >= 0) claims[pair.otherStaff]++;
        }
        var remove = new java.util.HashSet<Integer>();
        var insertAfter = new java.util.HashMap<Integer, Integer>();
        int originalCount = notes.size();
        var additions = new ArrayList<ScoreTremoloSource.Pair>();
        for (var pair : floating) {
            if (pair.left.members.stream().anyMatch(id -> claims[id] != 1)
                    || pair.right.members.stream().anyMatch(id -> claims[id] != 1)
                    || pair.rails.stream().anyMatch(id -> claims[id] != 1)
                    || pair.otherStaff >= 0 && claims[pair.otherStaff] != 1) continue;
            var a = floatingAnchors(pair.left, pair.dots, notes);
            var b = floatingAnchors(pair.right, pair.dots, notes);
            var upper = notes.get(pair.left.members.get(0));
            if (pair.otherStaff >= 0) {
                int id = pair.otherStaff;
                var lower = notes.get(id);
                int step = upper.staffStep() - Math.round(
                        (heads.get(id).centerY() - pair.left.head.centerY()) * 2 / pair.left.gap);
                notes.set(id, floatingNote(lower, upper, step, lower.pageY(), pair.dots));
                a.add(new ScoreTremoloSource.Anchor(0, id));
            }
            if (pair.missingHead != null) {
                var added = floatingNote(upper, upper, upper.staffStep() - 2,
                        pair.missingHead.centerY() / height, pair.dots)
                        .withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FROM_KEY);
                insertAfter.put(pair.left.members.get(0), notes.size());
                a.add(new ScoreTremoloSource.Anchor(0, notes.size()));
                notes.add(added);
                heads.add(pair.missingHead);
            }
            var m = pair.mark;
            var evidence = new ScoreTremoloSource.Evidence(0, m.left() / (float) width,
                    m.top() / (float) height, m.right() / (float) width, m.bottom() / (float) height);
            additions.add(new ScoreTremoloSource.Pair("floating-tremolo:" + a.get(0).noteIndex()
                    + ":" + b.get(0).noteIndex(), a, b, 3, List.of(evidence),
                    ScoreTremoloSource.ClockPolicy.SHARED_DURATION));
            remove.addAll(pair.rails);
        }
        if (additions.isEmpty()) return;
        retained.addAll(additions);
        if (remove.isEmpty() && insertAfter.isEmpty()) return;
        int[] reindex = new int[notes.size()];
        var retainedNotes = new ArrayList<ScoreNoteEvent>();
        var retainedHeads = new ArrayList<Component>();
        for (int i = 0; i < originalCount; i++) {
            if (remove.contains(i)) continue;
            reindex[i] = retainedNotes.size();
            retainedNotes.add(notes.get(i));
            retainedHeads.add(heads.get(i));
            Integer inserted = insertAfter.get(i);
            if (inserted != null) {
                reindex[inserted] = retainedNotes.size();
                retainedNotes.add(notes.get(inserted));
                retainedHeads.add(heads.get(inserted));
            }
        }
        notes.clear();
        notes.addAll(retainedNotes);
        heads.clear();
        heads.addAll(retainedHeads);
        for (int i = 0; i < retained.size(); i++) {
            var pair = retained.get(i);
            retained.set(i, new ScoreTremoloSource.Pair(pair.id(),
                    remapFloatingAnchors(pair.first(), reindex),
                    remapFloatingAnchors(pair.second(), reindex), pair.strokes(),
                    pair.evidence(), pair.clockPolicy()));
        }
    }

    private static List<ScoreTremoloSource.Anchor> remapFloatingAnchors(
            List<ScoreTremoloSource.Anchor> anchors, int[] reindex) {
        return anchors.stream().map(a -> new ScoreTremoloSource.Anchor(
                a.pageIndex(), reindex[a.noteIndex()])).toList();
    }

    /** A staff rule can obscure the opening of a whole tremolo endpoint. Require
     * the corrected oval and a light pocket between dark flanks on both planes. */
    static boolean pairedFloatingPocket(byte[] raw, byte[] corrected, int width, int height,
            int x, int y, float gap) {
        if (raw == corrected || !sameRaster(raw, corrected) || raw.length != (long) width * height
                || gap < 12 || gap > 30 || x < gap || x + gap >= width
                || y < gap || y + gap >= height) return false;
        int reach = Math.round(gap * .25f), flank = Math.round(gap * .50f);
        int rows = 0, hits = 0;
        for (int dy = -reach; dy <= reach; dy++) {
            int count = 0;
            for (int dx = -reach; dx <= reach; dx++) {
                int i = (y + dy) * width + x + dx;
                if ((raw[i] & 255) < 155 || (corrected[i] & 255) < 185) continue;
                if (Math.max(raw[i - flank] & 255, raw[i + flank] & 255) <= 120
                        && Math.max(corrected[i - flank] & 255, corrected[i + flank] & 255) <= 125) count++;
            }
            if (count >= 2) rows++;
            hits += count;
        }
        return rows >= 2 && hits >= Math.max(5, gap * gap * .02f);
    }

    private static boolean obscuredFloatingWhole(ScoreNoteEvent n, Component h, float gap,
            byte[] raw, byte[] corrected, int width, int height) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.unbeamedDurationBeats() == 1 && n.beamCount() == 0 && n.stemDirection() == 0
                && !n.tiedFromPrevious() && n.boundaryTies() == 0 && n.tupletDivisor() == 1
                && !n.crossStaffBeam() && n.augmentationDots() == 0 && n.articulations() == 0
                && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0
                && h.maxX() - h.minX() + 1 >= gap * 1.45f
                && pairedFloatingPocket(raw, corrected, width, height,
                        Math.round(h.centerX()), Math.round(h.centerY()), gap)
                && floatingOpenHead(corrected, width, h, gap)
                && attachedRawStem(raw, width, height, h, gap) == null
                && attachedRawStem(corrected, width, height, h, gap) == null;
    }

    private static boolean floatingEndpoint(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.beamCount() == 0
                && n.tupletDivisor() == 1 && !n.crossStaffBeam()
                && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && (n.unbeamedDurationBeats() == 2 || n.unbeamedDurationBeats() == 4);
    }

    private static boolean floatingOpenHead(byte[] gray, int width, Component h, float gap) {
        return h.maxX() - h.minX() + 1 >= .75f * gap && h.maxX() - h.minX() + 1 <= 2.2f * gap
                && h.maxY() - h.minY() + 1 >= .52f * gap && h.maxY() - h.minY() + 1 <= 1.4f * gap
                && HollowChordRecovery.enclosedHollowInk(gray, width, h, true);
    }

    private static boolean floatingRailHead(
            byte[] labels, byte[] gray, int width, int height, Component h, float gap,
            FloatingTremoloStrokes.Mark mark, ScoreNoteEvent n) {
        // An isolated mask at a detached stroke tip can borrow a default quarter value.
        boolean tip = n.beamCount() == 0;
        if (tip && (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.unbeamedDurationBeats() != 1
                || n.stemDirection() != 0 || n.tiedFromPrevious() || n.augmentationDots() != 0
                || n.articulations() != 0 || n.crossStaffBeam() || n.tupletDivisor() != 1
                || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || h.area() > .35f * gap * gap || h.maxX() - h.minX() + 1 > .70f * gap
                || h.maxY() - h.minY() + 1 > .70f * gap
                || Math.min(h.centerX() - mark.left(), mark.right() - h.centerX()) > .45f * gap)) return false;
        if (h.minX() < mark.left() - 2 || h.maxX() >= mark.right() + 2
                || h.minY() < mark.top() - 2 || h.maxY() >= mark.bottom() + 2
                || HollowChordRecovery.enclosedHollowInk(gray, width, h, true)
                || attachedRawStem(gray, width, height, h, gap) != null) return false;
        int overlap = 0, ink = 0;
        for (int y = h.minY(); y <= h.maxY(); y++)
            for (int x = h.minX(); x <= h.maxX(); x++) {
                if (labels[y * width + x] != 2) continue;
                ink++;
                if (mark.onStroke(x, y) && (gray[y * width + x] & 255) < 185) overlap++;
            }
        return overlap >= 5 && overlap >= ink * (tip ? .96f : .72f);
    }

    private static int floatingChordDots(
            FloatingChord chord, byte[] gray, int width, int height, List<ScoreNoteEvent> notes) {
        int known = 0;
        for (int i : chord.members) known = Math.max(known, notes.get(i).augmentationDots());
        if (known != 1) return known;
        var dots = DetachedDotEvidence.findDarkDotComponents(gray, width, height, chord.head, chord.gap);
        for (var a : dots)
            for (var b : dots) {
                float dx = b.centerX() - a.centerX(), dy = Math.abs(b.centerY() - a.centerY());
                if (dx >= .30f * chord.gap && dx <= .9f * chord.gap && dy <= .16f * chord.gap
                        && floatingSmallDot(a, chord.gap) && floatingSmallDot(b, chord.gap)) return 2;
            }
        return known;
    }

    static boolean floatingSmallDot(Component dot, float gap) {
        int w = dot.maxX() - dot.minX() + 1, h = dot.maxY() - dot.minY() + 1;
        return w >= gap * .20f && h >= gap * .20f && w <= gap * .52f && h <= gap * .52f
                && Math.max(w, h) <= Math.min(w, h) * 1.55f && dot.area() >= w * h * .55f;
    }

    private static List<ScoreTremoloSource.Anchor> floatingAnchors(
            FloatingChord chord, int dots, List<ScoreNoteEvent> notes) {
        var result = new ArrayList<ScoreTremoloSource.Anchor>();
        for (int id : chord.members) {
            var n = notes.get(id);
            // Only promote the provisional value after the three physical strokes
            // and exclusive ownership of both endpoints have been established.
            if (n.unbeamedDurationBeats() == 1) notes.set(id, n.withBeamAndStem(0, 0, 4));
            else if (n.augmentationDots() != dots)
                notes.set(id, floatingNote(n, n, n.staffStep(), n.pageY(), dots));
            result.add(new ScoreTremoloSource.Anchor(0, id));
        }
        return result;
    }

    static ScoreNoteEvent floatingNote(
            ScoreNoteEvent n, ScoreNoteEvent staff, int step, float pageY, int dots) {
        return new ScoreNoteEvent(n.measureIndex(), n.positionInMeasure(), step,
                staff.staffIndex(), staff.staffCount(), pageY, n.tiedFromPrevious(), dots,
                n.beamCount(), n.writtenAccidental(), n.unbeamedDurationBeats(), n.tupletDivisor(),
                n.followingRestBeats(), n.articulations(), staff.clefBottomDiatonic(),
                n.crossStaffBeam(), n.leadingRestBeats(), n.compactOpening(), staff.octaveShift(),
                n.boundaryTies(), n.tupletNormalNotes(), n.stemDirection(), n.kind(), n.visualSize(),
                n.harmonicSemitones(), n.openStringTouch());
    }

    private static int lowerFloatingWholeMember(
            FloatingChord chord, List<ScoreNoteEvent> notes, List<Component> heads,
            byte[] gray, int width, int height) {
        var lane = notes.get(chord.members.get(0));
        if (lane.unbeamedDurationBeats() != 4 || chord.members.size() != 1 || lane.staffStep() != 0)
            return -1;
        var h = heads.get(chord.members.get(0));
        float g = chord.gap;
        int best = -1;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            var other = heads.get(i);
            float dy = other.centerY() - h.centerY();
            if (n.measureIndex() != lane.measureIndex() || n.staffIndex() != lane.staffIndex() + 1
                    || n.staffCount() != lane.staffCount() || n.staffStep() < 9
                    || !floatingEndpoint(n) || n.unbeamedDurationBeats() != 4
                    || Math.abs(h.centerX() - other.centerX()) > g * .22f
                    || dy < g * 1.8f || dy > g * 2.8f
                    || !floatingOpenHead(gray, width, other, g)) continue;
            if (!floatingLedger(gray, width, height, h, g, 1)
                    || !floatingLedger(gray, width, height, h, g, 2)) continue;
            if (best >= 0) return -1;
            best = i;
        }
        return best;
    }

    private static boolean floatingLedger(
            byte[] gray, int width, int height, Component head, float gap, int distance) {
        int x = Math.round(head.centerX()), level = Math.round(head.centerY() + distance * gap);
        int extent = Math.round(gap);
        if (x < extent || x + extent >= width || level < 2 || level + 2 >= height) return false;
        for (int y = level - 2; y <= level + 2; y++) {
            int ink = 0;
            for (int xx = x - extent; xx <= x + extent; xx++)
                if ((gray[y * width + xx] & 255) < 165) ink++;
            if (ink >= (2 * extent + 1) * .72f) return true;
        }
        return false;
    }

    private static Component lowerFloatingHalfMember(
            FloatingChord chord, List<ScoreNoteEvent> notes, List<Component> heads,
            byte[] labels, byte[] gray, int width, int height) {
        int primary = chord.members.get(0);
        var n = notes.get(primary);
        var h = heads.get(primary);
        float g = chord.gap;
        if (chord.members.size() != 1 || n.unbeamedDurationBeats() != 2
                || n.stemDirection() != 1 || n.staffStep() > 0 || n.staffStep() < -4) return null;
        int x = Math.round(h.centerX()), y = Math.round(h.centerY() + g);
        int halfWidth = Math.round(g * .8f), halfHeight = Math.round(g * .54f);
        if (x < halfWidth || x + halfWidth >= width || y + halfHeight >= height) return null;
        var window = new Component(0, x - halfWidth, x + halfWidth,
                y - halfHeight, y + halfHeight, x, y);
        var lower = ComponentExtraction.componentSlice(labels, width, window, window.minY(), window.maxY());
        if (lower == null || !floatingOpenHead(gray, width, lower, g)
                || Math.abs(lower.centerX() - h.centerX()) > g * .22f
                || Math.abs(lower.centerY() - y) > g * .18f
                || !floatingLedger(gray, width, height, lower, g, 0)) return null;
        for (int i = 0; i < notes.size(); i++) {
            var peer = notes.get(i);
            if (peer.measureIndex() != n.measureIndex()) continue;
            if (Math.abs(heads.get(i).centerX() - lower.centerX()) <= g * .42f
                    && Math.abs(heads.get(i).centerY() - lower.centerY()) <= g * .4f) return null;
        }
        int[] first = attachedRawStem(gray, width, height, h, g);
        int[] second = attachedRawStem(gray, width, height, lower, g);
        if (first == null || second == null || first[2] != -1 || second[2] != -1
                || Math.abs(first[0] - second[0]) > g * .18f
                || Math.abs(first[1] - second[1]) > g * .45f) return null;
        return lower;
    }

    static boolean printedUpFlag(byte[] source, int width, int height, PairedTremoloInk.Stem stem, float gap) {
        return printedFlag(source, width, height, stem, gap, true);
    }

    static boolean printedFlag(byte[] source, int width, int height, PairedTremoloInk.Stem stem, float gap, boolean up) {
        int x = stem.x(), y = stem.headY();
        return CurvedFlagEvidence.hasCurvedFlag(null, source, width, height,
                new Component(0, x, x, y, y, x, y), gap, x, stem.endY(), up);
    }
}
