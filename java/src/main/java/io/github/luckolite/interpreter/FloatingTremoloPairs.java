// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.BeamCountEvidence.detectBeamCount;
import static io.github.luckolite.interpreter.LedgerLineEvidence.printedLedgerLine;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.SingleShaftChords.directionalVoiceShaft;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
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

    /** One printed oval can carry a sixteenth beam and an independently dotted eighth flag. */
    static boolean sharedDottedFlagAndDoubleBeam(ScoreNoteEvent note, DetectedNote printed,
            byte[] labels, byte[] gray, byte[] raw, int width, int height, List<Staff> staffs) {
        if (!sameRaster(gray, raw) || gray == raw || note.staffCount() != 2 || note.staffIndex() != 0
                || note.staffStep() < -5 || note.staffStep() > -3 || note.augmentationDots() != 1
                || note.beamCount() > 2 || note.kind() != ScoreNoteEvent.Kind.PITCHED
                || note.visualSize() != ScoreNoteEvent.VisualSize.FULL || note.tupletDivisor() != 1
                || note.tiedFromPrevious() || note.boundaryTies() != 0 || note.articulations() != 0
                || note.crossStaffBeam() || note.leadingRestBeats() != 0 || note.followingRestBeats() != 0) return false;
        var head = printed.head();
        var frame = StaffHeadAssignment.staffForHead(labels, gray, width, height, staffs, head);
        return pairedSharedFlagAndDoubleBeam(labels, gray, raw, width, height, head, printed.staffGap(), frame);
    }

    /** Preserve an opening unison when an upflag and a down-beamed voice share one head. */
    static boolean sharedOpeningFlagAndDoubleBeam(ScoreNoteEvent note, DetectedNote printed,
            List<DetectedNote> notes, byte[] gray, byte[] raw, int width, int height) {
        if (!sameRaster(gray, raw) || gray == raw || note.staffCount() != 2 || note.staffIndex() != 0
                || note.positionInMeasure() > .19f || note.staffStep() < -4 || note.staffStep() > 2
                || note.visualSize() != ScoreNoteEvent.VisualSize.FULL || note.beamCount() > 2
                || note.leadingRestBeats() != 0 || note.followingRestBeats() != 0) return false;
        var head = printed.head();
        float gap = printed.staffGap();
        if (gap < 13 || gap > 24
                || !FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(raw, width, height, head.centerX(), head.centerY(), gap))
            return false;
        var up = directionalVoiceShaft(gray, width, height, head, gap, -1);
        var down = directionalVoiceShaft(gray, width, height, head, gap, 1);
        var rawUp = directionalVoiceShaft(raw, width, height, head, gap, -1);
        var rawDown = directionalVoiceShaft(raw, width, height, head, gap, 1);
        if (!pairedOpeningVoiceShaft(up, rawUp, gap) || !pairedOpeningVoiceShaft(down, rawDown, gap)
                || up[0] - down[0] < gap * .78f || rawUp[0] - rawDown[0] < gap * .73f
                || head.centerY() - rawUp[1] < gap * 3.3f || head.centerY() - rawUp[1] > gap * 4.8f
                || rawDown[1] - head.centerY() < gap * 3.1f || rawDown[1] - head.centerY() > gap * 5f
                || anotherHeadOwnsVoiceShaft(notes, printed, gap, rawUp, false)
                || anotherHeadOwnsVoiceShaft(notes, printed, gap, rawDown, true)
                || !sharedOpeningUpFlag(gray, width, height, head, up, gap)
                || !sharedOpeningUpFlag(raw, width, height, head, rawUp, gap)) return false;

        DetectedNote peer = null;
        for (var other : notes) {
            if (other == printed || other.event().measureIndex() != note.measureIndex()
                    || other.event().staffIndex() != note.staffIndex()) continue;
            float dx = other.head().centerX() - head.centerX();
            if (dx <= .3f * gap) return false;
            if (dx < .95f * gap || dx > 2.4f * gap
                    || other.head().centerY() < head.centerY() + .27f * gap
                    || other.head().centerY() > head.centerY() + 1.2f * gap
                    || other.event().kind() != ScoreNoteEvent.Kind.PITCHED) continue;
            if (peer == null || other.head().centerX() < peer.head().centerX()) peer = other;
        }
        if (peer == null) return false;
        var peerDown = directionalVoiceShaft(gray, width, height, peer.head(), gap, 1);
        var rawPeerDown = directionalVoiceShaft(raw, width, height, peer.head(), gap, 1);
        if (peerDown == null && rawPeerDown != null)
            peerDown = fadedOpeningPeerShaft(gray, width, height, peer.head(), rawPeerDown, gap);
        return pairedOpeningVoiceShaft(peerDown, rawPeerDown, gap)
                && WrappedEighthTriplets.matchesBeamRails(gray, width, height,
                        openingDownShaft(head, down), openingDownShaft(peer.head(), peerDown), gap, 2)
                && WrappedEighthTriplets.matchesBeamRails(raw, width, height,
                        openingDownShaft(head, rawDown), openingDownShaft(peer.head(), rawPeerDown), gap, 2);
    }

    private static int[] fadedOpeningPeerShaft(
            byte[] gray, int width, int height, Component head, int[] raw, float gap) {
        // The prepared shaft can fade just before reaching the beam. Corroborate the upper
        // shaft independently and use the raw endpoint only for the subsequent prepared rail test.
        var stems = ClosedOctaveTripletBars.contrastShaft(gray, width, height, head.centerX(),
                head.centerY(), gap, new PrintedBeamShafts.Budget(65_000));
        if (stems.size() != 1) return null;
        var stem = stems.get(0);
        int x = (stem.left() + stem.right()) / 2;
        return stem.direction() == 1 && Math.abs(x - raw[0]) <= .15f * gap
                && stem.endY() - head.centerY() >= 2.35f * gap
                && raw[1] - stem.endY() >= 0 && raw[1] - stem.endY() <= .86f * gap
                ? new int[] {x, raw[1], 1} : null;
    }

    private static boolean pairedOpeningVoiceShaft(int[] prepared, int[] raw, float gap) {
        return prepared != null && raw != null && Math.abs(prepared[0] - raw[0]) <= .17f * gap
                && Math.abs(prepared[1] - raw[1]) <= .59f * gap;
    }

    private static boolean sharedOpeningUpFlag(
            byte[] ink, int width, int height, Component head, int[] stem, float gap) {
        // A nearby staff rule can lengthen the measured tip by a small fraction of the gap.
        int y = Math.round(head.centerY());
        return printedUpFlag(ink, width, height, new PairedTremoloInk.Stem(stem[0], y, stem[1]), gap)
                || printedUpFlag(ink, width, height,
                        new PairedTremoloInk.Stem(stem[0], y, stem[1] + Math.round(.23f * gap)), gap);
    }

    static PrintedBeamShafts.Shaft openingDownShaft(Component head, int[] stem) {
        return new PrintedBeamShafts.Shaft(stem[0], stem[0], Math.round(head.centerY()), stem[1], 1, List.of());
    }

    /** An opposing stem extending into the next staff is not evidence of lower-staff ownership. */
    static Staff sharedFlaggedUpperLedgerOwner(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, Staff lower, List<Staff> staffs) {
        if (lower == null || lower.count != 2 || lower.index != 1 || head.centerY() >= lower.top
                || gray == raw || !sameRaster(gray, raw)) return null;
        int index = staffs.indexOf(lower);
        if (index <= 0) return null;
        Staff upper = staffs.get(index - 1);
        if (upper.count != 2 || upper.index != 0 || head.centerY() <= upper.bottom + upper.gap * 1.8f
                || head.centerY() >= upper.bottom + upper.gap * 3f) return null;
        float[] pitch = RegionalPitchFrames.localStaffPitch(labels, gray, width, height, upper, head);
        float gap = pitch[1];
        float bottom = AccidentalPitchCenters.printedLedgerBottom(gray, width, height, head, pitch[0], gap);
        int step = PrintedPitchSteps.printedPitchStep(gray, width, height, head, bottom, gap);
        return LedgerPitchCorrection.expandedSecondLowerLedger(gray, raw, width, height, head, bottom, gap, step)
                && pairedSharedFlagAndDoubleBeam(labels, gray, raw, width, height, head, gap, upper)
                ? upper : null;
    }

    /** An attached flag and three finite ledgers keep the low note on its own treble staff. */
    static int flaggedThirdLedgerCount(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, Staff staff) {
        if (staff.count != 2 || staff.index != 0 || gray == raw || !sameRaster(gray, raw)) return 0;
        float[] frame = RegionalPitchFrames.localStaffPitch(labels, gray, width, height, staff, head);
        float bottom = frame[0], gap = frame[1], depth = (head.centerY() - bottom) / gap;
        if (gap < 12 || gap > 25 || depth < 3.30f || depth > 3.82f) return 0;
        return flaggedThirdLedgerInkCount(labels, gray, raw, width, height,
                new int[]{head.minX(), head.maxX(), head.minY(), head.maxY()}, head.centerX(), head.centerY(), bottom, gap);
    }

    static int flaggedThirdLedgerInkCount(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            int[] box, float x, float y, float bottom, float gap) {
        if (gray == raw || !sameRaster(gray, raw) || labels == null || labels.length != gray.length
                || gray.length != (long) width * height || !(gap >= 12 && gap <= 25)
                || x < 3 * gap || x + 3 * gap >= width || y < 7 * gap || y + 2 * gap >= height)
            return 0;
        var head = new Component(0, box[0], box[1], box[2], box[3], x, y);
        if (!FilledSparseBeamHead.completeInterior(gray, width, height, x, y, gap)
                || !FilledSparseBeamHead.completeInterior(raw, width, height, x, y, gap)) return 0;
        float deepest = Float.NaN;
        for (int line = 1; line <= 3; line++) {
            float expected = bottom + line * gap;
            float a = printedLedgerLine(gray, width, height, head, expected, gap, true);
            float b = printedLedgerLine(raw, width, height, head, expected, gap, true);
            if (!(Math.abs(a - b) <= gap * .15f)) return 0;
            deepest = (a + b) * .5f;
        }
        if (y - deepest < gap * .32f || y - deepest > gap * .76f
                || Float.isFinite(printedLedgerLine(gray, width, height, head, bottom + 4 * gap, gap, true))
                || Float.isFinite(printedLedgerLine(raw, width, height, head, bottom + 4 * gap, gap, true)))
            return 0;
        int blank = Math.round(.20f * gap);
        var prepared = StemAttachmentEvidence.attachedRawStem(gray, width, height, head, gap, blank, 195, 6, null, 2.5f);
        var source = StemAttachmentEvidence.attachedRawStem(raw, width, height, head, gap, blank, 195, 6, null, 2.5f);
        if (!FadedBeamEvidence.sameUpstem(prepared, source, gap)
                || y - source[1] < gap * 5.20f || y - source[1] > gap * 6.22f
                || source[0] - x < gap * .27f || source[0] - x > gap * .62f
                || !CurvedFlagEvidence.hasCurvedFlag(labels, gray, width, height, head, gap, prepared[0], prepared[1], true)
                || !CurvedFlagEvidence.hasCurvedFlag(labels, raw, width, height, head, gap, source[0], source[1], true)) return 0;
        // Staff ownership has no implication for the number of attached flag roots.
        // An independently visible pair on both planes may retain its shorter value.
        var staff = new Staff(bottom - 4 * gap, bottom, gap);
        return adjacentUpFlagRoots(gray, labels, width, height, prepared, staff)
                        && adjacentUpFlagRoots(raw, labels, width, height, source, staff) ? 2 : 1;
    }

    private static boolean adjacentUpFlagRoots(
            byte[] gray, byte[] labels, int width, int height, int[] shaft, Staff staff) {
        int near = Math.max(0, shaft[1] - Math.round(staff.gap * .2f));
        int far = Math.min(height - 1, shaft[1] + Math.round(staff.gap * 2.1f));
        return OpposedStemTips.adjacentFlagRoots(gray, labels, width, height, shaft[0], near, far, staff, true);
    }

    static boolean sharedFlaggedLedgerFlat(byte[] gray, byte[] raw, int width, int height,
            Component head, float gap) {
        int left = Math.round(head.centerX() - 2 * gap), right = Math.round(head.centerX() - 1.04f * gap);
        int top = Math.round(head.centerY() - 1.66f * gap), bottom = Math.round(head.centerY() + .76f * gap);
        return PrintedFlatGlyph.matches(gray, width, height, left, top, right, bottom, gap)
                && PrintedFlatGlyph.matches(raw, width, height, left, top, right, bottom, gap);
    }

    private static boolean pairedSharedFlagAndDoubleBeam(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, float gap, Staff frame) {
        if (frame == null || gap < 13 || gap > 24
                || !FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(raw, width, height, head.centerX(), head.centerY(), gap)
                || !pairedSharedFlagDot(gray, raw, width, height, head, gap)) return false;
        var up = directionalVoiceShaft(gray, width, height, head, gap, -1);
        var rawUp = directionalVoiceShaft(raw, width, height, head, gap, -1);
        var down = directionalVoiceShaft(gray, width, height, head, gap, 1);
        var rawDown = directionalVoiceShaft(raw, width, height, head, gap, 1);
        if (up == null || rawUp == null || down == null || rawDown == null
                || up[0] - down[0] < gap * .86f
                || Math.abs(up[0] - rawUp[0]) > gap * .17f || Math.abs(down[0] - rawDown[0]) > gap * .17f
                || Math.abs(down[1] - rawDown[1]) > gap * .94f
                || head.centerY() - rawUp[1] < gap * 4.7f || head.centerY() - rawUp[1] > gap * 6.25f
                || down[1] - head.centerY() < gap * 2.65f || down[1] - head.centerY() > gap * 3.9f
                || !CurvedFlagEvidence.hasCurvedFlag(labels, gray, width, height, head, gap, down[0], down[1], false, true)
                || !CurvedFlagEvidence.hasCurvedFlag(null, raw, width, height, head, gap, rawDown[0], rawDown[1], false, true))
            return false;
        if (detectBeamCount(labels, raw, width, height, head, frame, false, false, rawUp) != 2
                || detectBeamCount(labels, gray, width, height, head, frame, false, false, down) != 1
                || detectBeamCount(labels, raw, width, height, head, frame, false, false, rawDown) != 1)
            return false;
        if (corroboratesVoiceShaft(up, rawUp, gap))
            return detectBeamCount(labels, gray, width, height, head, frame, false, false, up) == 2;

        // The prepared stem may fade briefly at a rule while its raw stem reaches the beam.
        if (up[1] - rawUp[1] < gap * 1.45f || up[1] - rawUp[1] > gap * 2.4f
                || detectBeamCount(labels, gray, width, height, head, frame, false, false, rawUp) != 2)
            return false;
        int flank = Math.round(gap * .33f), x = rawUp[0];
        int first = rawUp[1] + Math.round(gap * 1.75f), last = head.minY() - Math.round(gap * .13f);
        return x - flank >= 0 && x + flank < width && first < last
                && BassDyadRecovery.bassShaftContrast(gray, raw, width, x, first, last, flank, true, .72f, gap * .55f);
    }

    private static boolean pairedSharedFlagDot(byte[] gray, byte[] raw, int width, int height,
            Component head, float gap) {
        float reach = head.centerX() + gap * 2.4f;
        if (WrappedTripletDotInk.hasIndependentCore(gray, width, height, head.centerX(), head.centerY(), reach, gap)
                && WrappedTripletDotInk.hasIndependentCore(raw, width, height, head.centerX(), head.centerY(), reach, gap))
            return true;
        var prepared = WrappedTripletDotInk.offsetSharedFlagCore(
                gray, width, height, head.centerX(), head.centerY(), reach, gap);
        var original = WrappedTripletDotInk.offsetSharedFlagCore(
                raw, width, height, head.centerX(), head.centerY(), reach, gap);
        return prepared != null && original != null && Math.abs(prepared.x() - original.x()) <= gap * .14f
                && Math.abs(prepared.y() - original.y()) <= gap * .14f;
    }

    // Two voices may meet on a single quarter head at the edge of a chord.
    // Check the free tips from the outer heads, not through the whole chord.
    static boolean sharedChordQuarter(List<ScoreNoteEvent> notes, List<DetectedNote> printed, int i,
            byte[] gray, byte[] raw, int width, int height) {
        var n = notes.get(i);
        if (gray == raw || n.stemDirection() != 0 || n.staffCount() != 2 || n.unbeamedDurationBeats() != 1
                || n.leadingRestBeats() > 0 || n.followingRestBeats() > 0) return false;
        var h = printed.get(i).head();
        float gap = printed.get(i).staffGap();
        int[] up = directionalVoiceShaft(gray, width, height, h, gap, -1);
        int[] down = directionalVoiceShaft(gray, width, height, h, gap, 1);
        if (up == null || down == null || up[0] - down[0] < .7f * gap) return false;
        int[] a = directionalVoiceShaft(raw, width, height, h, gap, -1);
        int[] b = directionalVoiceShaft(raw, width, height, h, gap, 1);
        if (!corroboratesVoiceShaft(up, a, gap) || !corroboratesVoiceShaft(down, b, gap)) return false;
        var top = h;
        var bottom = h;
        int higher = 0, lower = 0;
        for (int j = 0; j < printed.size(); j++) {
            if (i == j) continue;
            var peer = notes.get(j);
            if (peer.measureIndex() != n.measureIndex() || peer.staffIndex() != n.staffIndex()) continue;
            var other = printed.get(j).head();
            if (Math.abs(other.centerX() - h.centerX()) > gap * .75f) {
                if (peer.stemDirection() > 0) higher++;
                if (peer.stemDirection() < 0) lower++;
                continue;
            }
            boolean above = other.centerY() < h.centerY();
            if (Math.abs(other.centerX() - h.centerX()) > .18f * gap || peer.beamCount() != 0
                    || peer.stemDirection() != (above ? 1 : -1) || peer.unbeamedDurationBeats() != 1
                    || Math.abs((above ? other.maxX() - up[0] : other.minX() - down[0])) > .3f * gap) return false;
            if (other.centerY() < top.centerY()) top = other;
            if (other.centerY() > bottom.centerY()) bottom = other;
        }
        return higher >= 2 && lower >= 2 && (top != h || bottom != h)
                && top.centerY() - up[1] > 2 * gap && down[1] - bottom.centerY() > 2 * gap
                && bareVoiceTip(gray, width, height, top, gap, up)
                && bareVoiceTip(raw, width, height, top, gap, a)
                && bareVoiceTip(gray, width, height, bottom, gap, down)
                && bareVoiceTip(raw, width, height, bottom, gap, b);
    }

    static boolean corroboratesVoiceShaft(int[] prepared, int[] original, float gap) {
        return prepared != null && original != null && prepared[2] == original[2]
                && Math.abs(prepared[0] - original[0]) <= gap * .16f
                && Math.abs(prepared[1] - original[1]) <= gap * .24f;
    }

    /** An intersecting slur may dirty a bare shaft below its independently clear tip. */
    static boolean bareVoiceTip(
            byte[] gray, int width, int height, Component head, float gap, int[] stem) {
        if (Math.abs(stem[1] - head.centerY()) > gap * 5) return false;
        if (sharedBareStemClear(gray, width, height, head, gap, stem)) return true;
        int x = stem[0], y = stem[1], direction = stem[2];
        int flank = Math.max(2, Math.round(gap * .24f)), reach = Math.round(gap * .8f);
        int length = Math.round(gap * .75f), cap = Math.round(gap * .22f);
        if (x - reach < 0 || x + reach >= width || y + direction * cap < 0
                || y + direction * cap >= height || y - direction * length < 0
                || y - direction * length >= height) return false;
        int narrow = 0;
        for (int i = 0; i < length; i++) {
            int at = (y - direction * i) * width + x;
            if ((gray[at] & 255) >= 170) continue;
            boolean branch = false;
            for (int dx = flank; dx <= reach; dx++)
                if ((gray[at - dx] & 255) < 175 || (gray[at + dx] & 255) < 175) branch = true;
            if (!branch) narrow++;
        }
        if (narrow < length - 1) return false;
        for (int i = 1; i <= cap; i++)
            if ((gray[(y + direction * i) * width + x] & 255) < 175) return false;
        return true;
    }

    /** A long upstem may move across columns before reaching the beam in prepared ink. */
    static boolean sharedUpstemReachesBeam(byte[] gray, int width, int height,
            Component head, Staff staff, float gap, int[] near, int[] attached) {
        if (near == null || attached == null || gap < 12 || gap > 28
                || near[2] != -1 || attached[2] != -1 || near[1] - attached[1] < gap * 1.4f
                || head.centerY() - attached[1] < gap * 4.6f || head.centerY() - attached[1] > gap * 7.3f
                || Math.abs(near[0] - attached[0]) > gap * .23f
                || !sharedBeamTouchesHead(gray, width, height, head, staff, gap, near))
            return false;
        int start = head.minY(), end = attached[1];
        if (start >= height || end < 0 || start <= end) return false;
        int blanks = 0, resolved = 0;
        for (int y = end; y <= start; y++) {
            float fraction = (start - y) / (float) (start - end);
            int x = Math.round(near[0] + fraction * (attached[0] - near[0]));
            if (x < 2 || x + 2 >= width) return false;
            int at = y * width + x;
            boolean ink = OpposedBeamEvidence.inclinedShaftPixel(gray, at)
                    || (gray[at - 2] & 255) < 155 || (gray[at + 2] & 255) < 155;
            if (!ink) {
                if (++blanks > 2) return false;
            } else {
                blanks = 0;
                resolved++;
            }
        }
        return resolved >= (start - end + 1) * .96f;
    }

    /** A bare stem can end just under an inclined bottom rule that obscures its taper. */
    static boolean bareVoiceTipBelowRule(byte[] gray, int width, int height,
            Staff staff, float gap, int[] shaft) {
        int x = shaft[0], tip = shaft[1];
        var rules = PrintedDirectionStaff.printedRules(gray, width, height, x, staff.bottom, gap);
        if (rules == null || tip - rules[0] < gap * .22f || tip - rules[0] > gap * .59f) return false;
        int first = Math.round(rules[0] + gap * .20f);
        int end = tip + Math.round(gap * .38f);
        int reach = Math.round(gap * .75f), outside = Math.max(3, Math.round(gap * .31f));
        if (first < 0 || end >= height || x - reach < 0 || x + reach >= width) return false;
        int narrow = 0, last = -1;
        for (int y = first; y <= end; y++) {
            int at = y * width + x;
            for (int dx = outside; dx <= reach; dx++)
                if ((gray[at - dx] & 255) < 150 || (gray[at + dx] & 255) < 150) return false;
            if (OpposedBeamEvidence.inclinedShaftPixel(gray, at)) {
                narrow++;
                last = y;
            }
        }
        return narrow >= Math.max(3, Math.round(gap * .18f)) && last >= tip - Math.round(gap * .13f)
                && last <= tip + Math.round(gap * .10f);
    }

    /** Prove a tapered free downstem where a staff rule or pale pixels obscure its last rows. */
    static boolean narrowFadingVoiceTip(
            byte[] ink, int width, int height, Component head, float gap, int[] shaft) {
        int x = shaft[0], tip = shaft[1];
        float length = tip - head.centerY();
        int reach = Math.round(gap * .86f), shoulder = Math.max(3, Math.round(gap * .33f));
        int top = tip - Math.round(gap * .90f), bottom = tip + Math.round(gap * .42f);
        if (shaft[2] != 1 || length < gap * 2.7f || length > gap * 4.25f
                || x - reach < 0 || x + reach >= width || top < 0 || bottom >= height) return false;
        int support = 0, last = -1;
        for (int y = top; y <= bottom; y++) {
            if (StemStrokeEvidence.rawRuleBeyondFlag(ink, width, y, x, gap, 160)) {
                if (y > tip) return false;
                continue;
            }
            int pixel = y * width + x;
            int core = Math.min(ink[pixel - 1] & 255, Math.min(ink[pixel] & 255, ink[pixel + 1] & 255));
            int left = 255, right = 255;
            for (int side = shoulder; side <= reach; side++) {
                left = Math.min(left, ink[pixel - side] & 255);
                right = Math.min(right, ink[pixel + side] & 255);
            }
            // A flag or smudged beam can carry dark ink to either flank of a stem.
            if (Math.min(left, right) < 150 && Math.max(left, right) - Math.min(left, right) > 25)
                return false;
            if (core < 155 && Math.min(left, right) - core >= 22) {
                if (y > tip + Math.round(gap * .14f)) return false;
                support++;
                last = y;
            }
        }
        return support >= Math.round(gap * .48f) && last >= tip - Math.round(gap * .29f);
    }

    /** Prove the near-side head shoulder touches this shaft away from staff rules. */
    static boolean sharedBeamTouchesHead(byte[] gray, int width, int height,
            Component head, Staff staff, float gap, int[] stem) {
        int direction = stem[2], x = stem[0];
        int inner = x + direction * Math.max(2, Math.round(gap * .35f));
        if (inner < 0 || inner >= width || head.minY() < 0 || head.maxY() >= height) return false;
        int first = Math.round(head.centerY() + direction * gap * .25f);
        int last = direction < 0 ? head.minY() : head.maxY();
        int contacts = 0;
        for (int y = first; direction < 0 ? y >= last : y <= last; y += direction) {
            float rule = (staff.pitchBottom - y) / staff.pitchGap;
            int line = Math.round(rule);
            if (line >= 0 && line <= 4 && Math.abs(rule - line) < .22f) continue;
            boolean touching = true;
            for (int col = Math.min(inner, x); col <= Math.max(inner, x); col++)
                if ((gray[y * width + col] & 255) >= 170) {
                    touching = false;
                    break;
                }
            if (touching && ++contacts >= 2) return true;
        }
        return false;
    }

    static boolean anotherHeadOwnsVoiceShaft(
            List<DetectedNote> notes, DetectedNote owner, float gap, int[] shaft, boolean limitToEndpoint) {
        for (var other : notes) {
            if (other == owner || Math.abs(other.head().centerX() - shaft[0]) >= gap * .9f) continue;
            float dy = (other.head().centerY() - owner.head().centerY()) * shaft[2];
            if (dy > gap * .4f && dy < Math.abs(shaft[1] - owner.head().centerY()) + gap * .5f
                    && (!limitToEndpoint || (shaft[1] - other.head().centerY()) * shaft[2] < gap * .9f)) return true;
        }
        return false;
    }

    /** A quarter shaft has no flag or beam branches outside staff crossings. */
    static boolean sharedBareStemClear(
            byte[] gray, int width, int height, Component head, float gap, int[] stem) {
        int dirty = 0, clear = 0;
        for (int distance = Math.round(gap * .95f);
                distance <= Math.abs(stem[1] - head.centerY());
                distance++) {
            int y = Math.round(head.centerY()) + stem[2] * distance;
            if (y < 0 || y >= height) return false;
            if (StemStrokeEvidence.rawRuleBeyondFlag(gray, width, y, stem[0], gap, 180)) continue;
            boolean ink = false;
            for (int side : new int[] {-1, 1}) {
                for (int dx = Math.max(3, Math.round(gap * .35f)); dx <= gap * .85f; dx++) {
                    int x = stem[0] + side * dx;
                    if (x < 0 || x >= width) return false;
                    if ((gray[y * width + x] & 255) < 180) ink = true;
                }
            }
            if (ink) dirty++;
            else clear++;
        }
        return dirty <= Math.max(1, Math.round(gap * .12f)) && clear >= gap;
    }

    /**
     * Pixel-derived temporary ownership notes; leaves original events and legacy inference
     * unchanged.
     */
    static List<ScoreRestEvent> detectOwnedRests(byte[] labels, byte[] prepared, byte[] source,
            int width, int height, List<MeasureRegion> measures, List<Staff> staffs,
            List<SixteenthRestDetector.Staff> restStaffs, List<ScoreNoteEvent> notes,
            List<DetectedNote> joined, IdentityHashMap<Component, RestFigureOrigins.HeadOrigin> origins) {
        var detected = SixteenthRestDetector.detect(prepared, width, height, measures, restStaffs,
                restOriginNotes(notes, joined, origins),
                rawWholeRestDirections(notes, joined, staffs, restStaffs, measures, labels, prepared, width, height));
        if (!sameRaster(source, prepared) || source == prepared) return detected;
        List<ScoreRestEvent> recovered = new ArrayList<>(detected.size());
        for (var rest : detected) {
            if (rest.durationBeats() == .125 && rest.kind() == ScoreRestEvent.Kind.LITERAL
                    && rest.measureIndex() >= 0 && rest.measureIndex() < measures.size()) {
                var bar = measures.get(rest.measureIndex());
                float edge = bar.right()*width;
                float x = edge-(1-rest.positionInMeasure())*(bar.right()-bar.left())*width;
                float y = rest.pageY()*height, span = rest.pageHeight()*height;
                if (SixteenthRestDetector.closingRuleStack(prepared,width,height,edge,x,y,span)
                        && SixteenthRestDetector.closingRuleStack(source,width,height,edge,x,y,span)) continue;
            }
            if (rest.kind() == ScoreRestEvent.Kind.LITERAL
                    && (rest.durationBeats() == 1 || rest.durationBeats() == .25 || rest.durationBeats() == .5)
                    && rest.staffCount() == 1 && rest.measureIndex() >= 0 && rest.measureIndex() < measures.size()) {
                var bar = measures.get(rest.measureIndex());
                float x = (bar.left() + rest.positionInMeasure() * (bar.right() - bar.left())) * width;
                float y = rest.pageY() * height;
                var staff = StaffHeadAssignment.nearestHeadStaff(staffs, y);
                if (staff != null && staff.count == 1) {
                    var frame = EnsembleKeySignatures.headerPrintedFrame(staff, x);
                    float span = rest.pageHeight() * height;
                    if (rest.durationBeats() == .5 && FlaggedRestContourEvidence.annotationEighth(
                            labels, prepared, source, width, height, x, y, span, frame.pitchBottom,
                            frame.gap, notes, bar, rest.measureIndex())) continue;
                    if (rest.durationBeats() != .5 && CaptionedRepeatEdge.ownsQuarterRest(prepared, source, width, height,
                            bar.left() * width, x, y, span, frame.gap)) continue;
                    if (rest.durationBeats() == 1 && RepeatBarlineNoteAliases.ownsWingRest(
                            prepared, source, width, height, bar.right() * width,
                            frame.pitchBottom - 2 * frame.pitchGap, frame.gap, x, y, span)) continue;
                }
            }
            recovered.add(RepeatedQuarterRestTurns.printedDuration(
                    rest, measures, restStaffs, prepared, source, width, height));
        }
        for (var staff : staffs) {
            addCurvedQuarters(recovered, staff, measures, width, height);
            var frame = staff.provedContinuation;
            if (staff.count != 1 || frame == null || frame.track == null) continue;
            for (int index = 0; index < measures.size(); index++) {
                var bar = measures.get(index);
                if (!frame.resolvedRegions.containsKey(bar) || bar.left() * width < frame.continuationStart
                        || bar.left() * width > frame.continuationEnd) continue;
                projectedOpeningQuarter(recovered, labels, prepared, source, width, height, frame.track,
                        bar, index, notes);
                if (frame.continuationSuffixOnly && frame.verifiedSuffix != null)
                    addPrintedTailRests(recovered, prepared, source, width, height, staff, frame, bar, index, notes);
            }
        }
        int count = recovered.size();
        StaffRestSilhouette.lowerEntrances(recovered, notes, measures, restStaffs,
                labels, prepared, source, width, height);
        if (count == recovered.size() && count == detected.size()) return recovered;
        recovered.sort(Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return recovered;
    }

    // The nominal staff can miss a strongly curled continuation by several
    // spaces. Anchor the rest on the same projected rules as the chord.
    private static void projectedOpeningQuarter(List<ScoreRestEvent> rests, byte[] labels,
            byte[] prepared, byte[] source, int width, int height, StaffPitchTrack track,
            MeasureRegion bar, int index, List<ScoreNoteEvent> notes) {
        float left = bar.left() * width, span = (bar.right() - bar.left()) * width;
        var seed = track.at(left);
        if (seed == null || !(seed[1] >= 8 && seed[1] <= 24 && span >= 5 * seed[1])) return;
        int x = Math.round(left + 1.5f * seed[1]);
        float[] phase = track.at(x);
        float gap = phase[1];
        float slope = (track.at(x + gap)[0] - track.at(x - gap)[0]) / (2 * gap);
        if (!(Math.abs(slope) >= .16f && Math.abs(slope) <= .45f)) return;
        for (var r : rests)
            if (r.measureIndex() == index && r.positionInMeasure() * span < 3 * gap) return;
        float first = Float.MAX_VALUE;
        for (var n : notes)
            if (n.measureIndex() == index) first = Math.min(first, n.positionInMeasure() * span);
        if (!(first >= 3 * gap && first <= 5.5f * gap)) return;
        int attacks = 0;
        for (var n : notes) {
            if (n.measureIndex() != index || n.positionInMeasure() * span - first > .4f * gap) continue;
            if (n.staffCount() != 1 || n.staffIndex() != 0 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.leadingRestBeats() > 0
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.tiedFromPrevious()) return;
            attacks++;
        }
        if (attacks < 2) return;
        float[] fit = projectedQuarterFrame(labels, prepared, source, width, height, x, phase[0], gap, slope);
        if (fit != null) rests.add(new ScoreRestEvent(index, (x - left) / span, fit[0] / height,
                3 * fit[1] / height, 0, 1, 1));
    }

    static float[] projectedQuarterFrame(byte[] labels, byte[] prepared, byte[] source, int w, int h,
            int x, float floor, float gap, float slope) {
        if (prepared == null || source == null || prepared == source || labels == null
                || labels.length != (long) w * h || prepared.length != labels.length || source.length != labels.length
                || !(gap >= 8 && gap <= 24 && x > 4 * gap && x + 4 * gap < w
                && floor > 7 * gap && floor + 3 * gap < h && Math.abs(slope) >= .16f && Math.abs(slope) <= .45f))
            return null;
        int radius = Math.round(.45f * gap);
        var a = StaffPitchTrack.localRulesWithSlope(labels, prepared, w, h, x, x - radius, x + radius, floor, gap, slope);
        var b = StaffPitchTrack.localRulesWithSlope(labels, source, w, h, x, x - radius, x + radius, floor, gap, slope);
        if (a == null || b == null || Math.abs(a[0] - b[0]) > .15f * gap
                || Math.abs(a[1] - b[1]) > .08f * gap || Math.abs(a[0] - floor) > .35f * gap
                || Math.abs(a[1] - gap) > .12f * gap) return null;
        float center = (a[0] + b[0]) * .5f - (a[1] + b[1]);
        float local = (a[1] + b[1]) * .5f;
        // Register the two exposures at twice the original sampling density.
        // In a camera view vertical strokes may remain upright even as the
        // staff tilts, or share some of its rotation.
        int r = (int) Math.ceil(5.4f * local), size = 2 * r + 1;
        byte[] flat = new byte[size * size], raw = new byte[flat.length];
        for (int pass = 0; pass < 2; pass++) {
            for (int j = -r; j <= r; j++)
                for (int i = -r; i <= r; i++) {
                    int sy = Math.round(center + .5f * (j + slope * i));
                    int sx = x + Math.round(.5f * (i - pass * slope * j / 3));
                    if (sx < 0 || sx >= w || sy < 0 || sy >= h) return null;
                    int target = (j + r) * size + i + r;
                    flat[target] = prepared[sy * w + sx];
                    raw[target] = source[sy * w + sx];
                }
            if (StaffHeadAssignment.printedQuarterTurn(flat, raw, size, size, r, r, 2 * local)) return new float[]{center, local};
        }
        return null;
    }

    static void addPrintedTailRests(List<ScoreRestEvent> rests, byte[] prepared, byte[] source,
            int width, int height, Staff staff, SelectedMeasureOrigins.PhysicalMember frame,
            MeasureRegion bar, int index, List<ScoreNoteEvent> notes) {
        float left = bar.left() * width, right = bar.right() * width;
        var middle = frame.verifiedSuffix.at((left + right) * .5f);
        if (middle == null) return;
        int gap = Math.round(middle[1]), localFloor = Math.round(5.8f * gap);
        if (gap < 8 || gap > 27 || right - left > 30 * gap) return;
        int x0 = Math.max(0, Math.round(left - gap * 3)), x1 = Math.min(width, Math.round(right + gap * 3));
        int w = x1 - x0, h = gap * 8;
        if (w <= gap * 7 || w * h > 100000) return;
        byte[] rawCrop = new byte[w * h], preparedCrop = new byte[w * h];
        for (int x = 0; x < w; x++) {
            float[] phase = frame.track.at(x + x0);
            if (phase[0] - localFloor * phase[1] / gap < 0
                    || phase[0] + (h - localFloor) * phase[1] / gap >= height - 1) return;
            for (int y = 0; y < h; y++) {
                int sy = Math.round(phase[0] + (y - localFloor) * phase[1] / gap);
                rawCrop[y * w + x] = source[sy * width + x + x0];
                preparedCrop[y * w + x] = prepared[sy * width + x + x0];
            }
        }
        var local = new MeasureRegion((left - x0) / w, (right - x0) / w, 0, 1);
        var localStaff = new SixteenthRestDetector.Staff(localFloor - 4 * gap, localFloor, gap, 0, 1);
        for (var rest : SixteenthRestDetector.detect(rawCrop, w, h, List.of(local), List.of(localStaff), List.of())) {
            if (rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.durationBeats() != .5f) continue;
            float x = left + rest.positionInMeasure() * (right - left);
            float[] phase = frame.verifiedSuffix.at(x);
            if (phase == null || x - left < gap * .75f || right - x < gap * .75f) continue;
            float localY = rest.pageY() * h;
            float y = phase[0] + (localY - localFloor) * phase[1] / gap;
            int cx = Math.round(x - x0), cy = Math.round(localY);
            if (!sharedRectifiedRestInk(rawCrop, preparedCrop, w, h, cx, cy, localFloor, gap)) continue;
            if (notes.stream().anyMatch(n -> n.measureIndex() == index && n.staffIndex() == staff.index
                    && Math.abs(n.positionInMeasure() - rest.positionInMeasure()) * (right - left) <= gap
                    && Math.abs(n.pageY() * height - y) <= gap * 1.75f)
                    || rests.stream().anyMatch(n -> n.measureIndex() == index && n.staffIndex() == staff.index
                    && Math.abs(n.positionInMeasure() - rest.positionInMeasure()) * (right - left) <= gap))
                continue;
            rests.add(new ScoreRestEvent(index, rest.positionInMeasure(), y / height,
                    rest.pageHeight() * h * phase[1] / (height * gap), staff.index, staff.count,
                    rest.durationBeats(), rest.kind()));
        }
    }

    private static boolean sharedRectifiedRestInk(byte[] source, byte[] prepared, int width, int height,
            int x, int y, int floor, int gap) {
        int halfWidth = Math.round(gap * .67f), halfHeight = gap;
        if (x - halfWidth < 0 || x + halfWidth >= width || y - halfHeight - 4 < 0
                || y + halfHeight + 4 >= height) return false;
        int rawMarks = 0, matchingMarks = 0;
        for (int line = y - halfHeight; line <= y + halfHeight; line++) {
            int railPhase = Math.floorMod(line - floor, gap);
            if (Math.min(railPhase, gap - railPhase) <= 1) continue;
            for (int column = x - halfWidth; column <= x + halfWidth; column++) {
                int at = line * width + column, tone = source[at] & 255;
                int flank = Math.max(source[at - 4 * width] & 255, source[at + 4 * width] & 255);
                if (tone >= 160 || flank - tone < 20) continue;
                rawMarks++;
                if ((prepared[at] & 255) < 175) matchingMarks++;
            }
        }
        return rawMarks >= gap * gap * .35f && matchingMarks >= rawMarks * .72f;
    }

    static List<ScoreNoteEvent> rawWholeRestDirections(
            List<ScoreNoteEvent> owners,
            List<DetectedNote> joined,
            List<Staff> staffs,
            List<SixteenthRestDetector.Staff> restStaffs,
            List<MeasureRegion> measures,
            byte[] labels,
            byte[] gray,
            int width,
            int height) {
        var proofHeads = new ArrayList<RawWholeRestVoiceEvidence.Head>();
        for (var owner : owners) {
            DetectedNote printed = null;
            for (var item : joined)
                if (item.event() == owner) {
                    printed = item;
                    break;
                }
            if (printed == null) {
                proofHeads.add(null);
                continue;
            }
            Staff frame = StaffHeadAssignment.staffForHead(labels, gray, width, height, staffs, printed.head());
            float localGap = printed.staffGap(), slope = 0;
            if (frame != null && frame.pitchTrack != null) {
                float[] local = frame.pitchTrack.at(printed.head().centerX());
                localGap = local[1];
                slope =
                        (frame.pitchTrack.at(printed.head().centerX() + localGap)[0] - local[0])
                                / localGap;
            }
            if ((owner.articulations() & 32768) != 0) localGap *= .65f;
            proofHeads.add(
                    new RawWholeRestVoiceEvidence.Head(
                            printed.head().minX(),
                            printed.head().maxX(),
                            printed.head().minY(),
                            printed.head().maxY(),
                            printed.head().centerX(),
                            printed.head().centerY(),
                            printed.staffGap(),
                            localGap,
                            slope));
        }
        var directions =
                RawWholeRestVoiceEvidence.directions(gray, width, height, owners, proofHeads);
        return directions;
    }

    /**
     * Keep both page-edge shoulders as evidence; assembly must still match pitch and continuity.
     */
    static List<ScoreNoteEvent> markBoundaryTieEvidence(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<DetectedNote> detected,
            List<ScoreNoteEvent> notes,
            int measureCount) {
        if (gray == null || gray.length != (long) width * height) return notes;
        var arcs = new ArrayList<BoundaryArc>();
        var result = new ArrayList<>(notes);
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.get(i);
            if (note.kind() == ScoreNoteEvent.Kind.UNPITCHED) continue;
            int evidence = 0;
            if (note.measureIndex() != 0 && note.measureIndex() != measureCount - 1) continue;
            boolean first = true, last = true, chord = false;
            for (var other : notes)
                if (other.measureIndex() == note.measureIndex()
                        && other.staffIndex() == note.staffIndex()
                        && other.staffCount() == note.staffCount()) {
                    if (other.positionInMeasure() < note.positionInMeasure() - .018f) first = false;
                    else if (other.positionInMeasure() > note.positionInMeasure() + .018f) last = false;
                    else if (other.staffStep() != note.staffStep()
                            && Math.abs(other.positionInMeasure() - note.positionInMeasure()) <= .018f)
                        chord = true;
                }
            for (int end = 0; end < 2; end++) {
                boolean outgoing = end == 1;
                boolean atEdge = outgoing
                        ? note.measureIndex() == measureCount - 1 && last && note.followingRestBeats() == 0
                        : note.measureIndex() == 0 && first && note.leadingRestBeats() == 0;
                if (!atEdge) continue;
                var d = detected.get(i);
                for (int side : new int[] {-1, 1}) {
                    var ink = chord && note.kind() == ScoreNoteEvent.Kind.PITCHED
                            ? new SystemTieInk() : null;
                    var shoulder = new BoundaryShoulder(labels, gray, width, height, d, detected, outgoing, ink);
                    if (!TieArcEvidence.hasSystemEndTieArc(labels, gray, width, height, d, outgoing, side, shoulder))
                        continue;
                    int bit = (side < 0 ? 1 : 2) << (2 * end);
                    evidence |= bit;
                    if (ink != null) arcs.add(new BoundaryArc(i, bit, d, ink));
                }
            }
            if (evidence != 0) result.set(i, note.withBoundaryTies(evidence));
        }
        for (var arc : arcs)
            for (var owner : arcs)
                if (owner.ownsSharedInk(arc)) {
                    var event = result.get(arc.index());
                    result.set(arc.index(), event.withBoundaryTies(event.boundaryTies() & ~arc.bit()));
                    break;
                }
        return result;
    }

    static List<ScoreNoteEvent> restOriginNotes(
            List<ScoreNoteEvent> notes,
            List<DetectedNote> joined,
            java.util.IdentityHashMap<Component, RestFigureOrigins.HeadOrigin> origins) {
        var byEvent = new java.util.IdentityHashMap<ScoreNoteEvent, RestFigureOrigins.HeadOrigin>();
        for (DetectedNote joinedNote : joined) {
            RestFigureOrigins.HeadOrigin origin = origins.get(joinedNote.head());
            if (origin != null) byEvent.put(joinedNote.event(), origin);
        }
        return RestFigureOrigins.bind(notes, byEvent);
    }

    private static void addCurvedQuarters(List<ScoreRestEvent> rests, Staff staff,
            List<MeasureRegion> measures, int width, int height) {
        if (staff.curvedQuarters == null) return;
        for (var turn : staff.curvedQuarters) {
            float x = turn[0] / width, y = turn[1] / height;
            for (int i = 0; i < measures.size(); i++) {
                var bar = measures.get(i);
                if (x < bar.left() || x >= bar.right() || y < bar.top() || y > bar.bottom()) continue;
                float pos = (x - bar.left()) / (bar.right() - bar.left());
                boolean occupied = false;
                for (var rest : rests)
                    if (rest.measureIndex() == i && rest.staffIndex() == staff.index
                            && Math.abs(rest.positionInMeasure() - pos) * (bar.right() - bar.left()) * width < turn[2]) {
                        occupied = true;
                        break;
                    }
                if (!occupied) rests.add(new ScoreRestEvent(i, pos, y, 3 * turn[2] / height, staff.index, staff.count, 1));
                break;
            }
        }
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
