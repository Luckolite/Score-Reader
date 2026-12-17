// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;

/** Thin isolated hooks and the end of a double beam can both be mistaken for a flagged head. */
final class PianoHookAndBeamAliases {
    private PianoHookAndBeamAliases() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] raw, byte[] gray,
            int width, int height) {
        if (raw == null || gray == null || raw == gray || width <= 0 || height <= 0
                || raw.length != (long) width * height || gray.length != raw.length) return score;
        score = recoverInteriorSixteenthRest(score, raw, gray, width, height);
        score = repairAliases(score, raw, gray, width, height);
        score = openingSixteenths(score, raw, gray, width, height);
        score = restoreOctaveRests(score, raw, gray, width, height);
        return PianoVoiceHandoffs.apply(score, raw, gray, width, height);
    }

    private static ScorePageInterpretation repairAliases(ScorePageInterpretation score, byte[] raw, byte[] gray,
            int width, int height) {
        var notes = score.notes();
        var changed = new HashMap<Integer, ScoreNoteEvent>();
        var added = new HashMap<Integer, ScoreNoteEvent>();
        var removed = new BitSet();
        var rests = new ArrayList<ScoreRestEvent>();
        var context = score.clockContextSource();
        var bass = new HashMap<Integer, ArrayList<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffIndex() == 1)
                bass.computeIfAbsent(n.measureIndex(), ignored -> new ArrayList<>(10)).add(i);
        }
        for (var rest : score.rests()) if (rest.staffIndex() == 1) bass.remove(rest.measureIndex());
        for (var ids : bass.values()) {
            if (ids.size() == 10) sharedClosingQuarter(score, ids, raw, gray, width, height, changed, added);
            if (ids.size() != 8 || ids.stream().anyMatch(context::ownsNote)) continue;
            int m = notes.get(ids.get(0)).measureIndex();
            if (m < 0 || m >= score.measures().size()) continue;
            var bar = score.measures().get(m);
            float gap = height * (bar.bottom() - bar.top()) / 18;
            if (gap >= 13 && gap <= 26 && width * (bar.right() - bar.left()) >= 9 * gap)
                opposingRuns(notes, ids, null, bar, raw, gray, width, height, gap, changed, added);
        }
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != 2 || n.staffIndex() != 1 || n.staffStep() != 3 || n.stemDirection() != 1
                    || n.beamCount() != 1 || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() > .25 || !plain(n)
                    || n.positionInMeasure() < 0 || n.positionInMeasure() > .95f
                    || n.measureIndex() < 0 || n.measureIndex() >= score.measures().size()
                    || context.ownsNote(i)) continue;
            var bar = score.measures().get(n.measureIndex());
            float gap = height * (bar.bottom() - bar.top()) / 18;
            float span = width * (bar.right() - bar.left());
            float x = width * bar.left() + span * n.positionInMeasure(), y = height * n.pageY();
            if (!Float.isFinite(gap + x + y) || gap < 13 || gap > 26 || span < 9 * gap
                    || x < 2 * gap || x + 2 * gap >= width || y < 2.4f * gap || y + gap >= height) continue;
            if (quarterHook(raw, width, Math.round(x), Math.round(y), gap)
                    && quarterHook(gray, width, Math.round(x), Math.round(y), gap)) {
                if (n.followingRestBeats() > 0 && score.rests().stream().noneMatch(r ->
                        r.measureIndex() == n.measureIndex() && r.staffIndex() == n.staffIndex()
                        && r.positionInMeasure() > n.positionInMeasure()
                        && r.durationBeats() == n.followingRestBeats())) continue;
                if (notes.stream().anyMatch(o -> o != n && o.staffIndex() == n.staffIndex()
                        && o.measureIndex() == n.measureIndex()
                        && Math.abs(o.positionInMeasure() - n.positionInMeasure()) * span < 1.45f * gap)
                        || score.rests().stream().anyMatch(r -> r.staffIndex() == n.staffIndex()
                        && r.measureIndex() == n.measureIndex()
                        && Math.abs(r.positionInMeasure() - n.positionInMeasure()) * span < gap)) continue;
                rests.add(new ScoreRestEvent(n.measureIndex(), n.positionInMeasure() + .31f * gap / span,
                        (y - .75f * gap) / height, 2.36f * gap / height, 1, 2, 1));
                removed.set(i);
            } else if (n.followingRestBeats() == 0 && n.positionInMeasure() > .6f
                    && beamCorner(notes, i, bar, raw, gray, width, height, gap, changed, added)) {
                removed.set(i);
            }
        }
        trebleAliases(score, raw, gray, width, height, changed, removed, rests);
        if (removed.isEmpty() && added.isEmpty() && changed.isEmpty()) return score;
        var result = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) {
            if (removed.get(i)) continue;
            result.add(changed.getOrDefault(i, notes.get(i)));
            owners.add(i);
            if (added.containsKey(i)) {
                result.add(added.get(i));
                owners.add(-1);
            }
        }
        var edited = score.withNotes(result, owners);
        if (!rests.isEmpty()) {
            var all = new ArrayList<>(score.rests());
            all.addAll(rests);
            edited = edited.withRests(all);
            context = context.withRestCount(all.size());
        }
        return resolveHookNeighbors(edited.withClockContextSource(context.withoutNoteObservations(changed.keySet())
                .afterNoteInsertions(owners)), rests, raw, gray, width, height);
    }

    /** A descending beamed voice can start on the last sustained head of a quarter line. */
    private static void sharedClosingQuarter(ScorePageInterpretation score, List<Integer> ids, byte[] raw,
            byte[] gray, int width, int height, HashMap<Integer, ScoreNoteEvent> changed,
            HashMap<Integer, ScoreNoteEvent> added) {
        var notes = score.notes();
        ids.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
        int index = ids.get(6);
        var head = notes.get(index);
        if (head.staffCount() != 2 || head.staffIndex() != 1 || head.stemDirection() != 0
                || head.beamCount() != 2 || head.positionInMeasure() < .60f || !plain(head)
                || head.measureIndex() < 0 || head.measureIndex() >= score.measures().size()
                || score.clockContextSource().ownsNote(index)) return;
        var bar = score.measures().get(head.measureIndex());
        float gap = height * (bar.bottom() - bar.top()) / 19;
        float span = width * (bar.right() - bar.left());
        if (!(gap >= 13 && gap <= 26 && span > 10 * gap)) return;
        for (int i : ids) {
            var n = notes.get(i);
            if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.tupletDivisor() != 1
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0 || n.crossStaffBeam()
                    || (n.articulations() & NoteOrnament.GRACE) != 0
                    || n.clefBottomDiatonic() != head.clefBottomDiatonic()) return;
        }
        var lane = ids.stream().map(notes::get).toList();
        for (int k = 0; k < 10; k++) {
            var n = lane.get(k);
            if (k > 0 && (n.positionInMeasure() - lane.get(k - 1).positionInMeasure()) * span < .7f * gap) return;
            if (k != 3 && n.augmentationDots() != 0) return;
            if (k == 4 || k == 5) {
                if (n.beamCount() != 0 || n.unbeamedDurationBeats() != 1) return;
            } else if (n.beamCount() != 2 || (k < 4 ? n.stemDirection() < 0 : n.stemDirection() > 0)) return;
        }
        var end = lane.get(3);
        var next = lane.get(4);
        // The first stroke of a close double sharp can be classified as an augmentation dot.
        if (end.augmentationDots() != 0 && (end.augmentationDots() != 1
                || Math.abs(next.staffStep() - end.staffStep()) != 1
                || (next.positionInMeasure() - end.positionInMeasure()) * span > 2.4f * gap
                || score.clockContextSource().ownsNote(ids.get(3)))) return;
        // At this stage the accidental reader may still be resolving the pitch of the next head.
        if (end.augmentationDots() != 0 && next.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_DOUBLE_SHARP) {
            if (next.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) return;
            float left = width * bar.left();
            var target = new ClosedSixteenthDyads.Head(ids.get(4), next,
                    left + span * next.positionInMeasure(), next.pageY() * height);
            if (ClosedDoubleSharpBeams.uniqueCross(gray, raw, width, height,
                    left + span * end.positionInMeasure(), target, gap) == null) return;
        }
        for (var ink : List.of(raw, gray)) {
            var up = OpposedSixteenthVoice.sourceStem(head, bar, ink, width, height, gap, 1);
            if (up == null || up.headY() - up.endY() > 4.1f * gap) return;
            var down = new PairedTremoloInk.Stem[4];
            for (int i = 0; i < 4; i++) {
                down[i] = OpposedSixteenthVoice.sourceStem(lane.get(6 + i), bar, ink, width, height, gap, -1);
                if (down[i] == null) return;
            }
            if (up.x() - down[0].x() < .64f * gap || up.x() - down[0].x() > 1.25f * gap) return;
            // A pedal release touching the last shaft can extend its tip beyond the outer beam.
            var a = down[0];
            var b = down[2];
            var c = down[3];
            if (b.x() <= a.x() || c.x() <= b.x()) return;
            int predicted = a.endY() + Math.round((b.endY() - a.endY()) * (c.x() - a.x()) / (float) (b.x() - a.x()));
            if (c.endY() - predicted > gap || predicted - c.endY() > .35f * gap) return;
            if (c.endY() - predicted > .35f * gap)
                down[3] = new PairedTremoloInk.Stem(c.x(), c.headY(), predicted);
            if (!OpposedSixteenthVoice.doubleRails(ink, width, height, gap, -1, down, 0, 3, 2.8f, .45f, 110)) return;
        }
        if (end.augmentationDots() != 0) changed.put(ids.get(3), end.withoutAugmentationDots());
        changed.put(index, head.withStemDirection(-1));
        added.put(index, head.withBeamAndStem(0, 1, 1));
    }

    private static boolean plain(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !n.tiedFromPrevious() && !n.crossStaffBeam() && n.tupletDivisor() == 1
                && n.boundaryTies() == 0 && n.articulations() == 0 && n.octaveShift() == 0
                && n.augmentationDots() == 0 && n.harmonicSemitones() == 0 && n.openStringTouch() == null;
    }

    // The broad upper stroke narrows to a waist, then opens into two feet with air between.
    private static boolean quarterHook(byte[] ink, int width, int x, int y, float gap) {
        int mid = x + Math.round(.34f * gap);
        int radius = Math.round(.6f * gap);
        int tip = band(ink, width, mid, y - Math.round(1.75f * gap), radius);
        int body = band(ink, width, mid, y - Math.round(1.10f * gap), radius);
        int waist = band(ink, width, mid, y - Math.round(.42f * gap), radius);
        int base = band(ink, width, mid, y, radius);
        if (tip == 0 || tip > .28f * gap || body < .43f * gap || body > .74f * gap
                || waist == 0 || waist > .20f * gap || base < .66f * gap || base > .99f * gap
                || band(ink, width, mid, y + Math.round(.49f * gap), radius) > .10f * gap) return false;
        int fork = (y + Math.round(.105f * gap)) * width + x;
        return (ink[fork - Math.round(.15f * gap)] & 255) < 125
                && (ink[fork + Math.round(.53f * gap)] & 255) < 145
                && (ink[fork + Math.round(.22f * gap)] & 255) > 145;
    }

    private static int band(byte[] ink, int width, int x, int y, int radius) {
        int count = 0;
        for (int i = y * width + x - radius; i <= y * width + x + radius; i++)
            if ((ink[i] & 255) < 135) count++;
        return count;
    }

    /** Complete opposing runs share their opening head with an unbeamed quarter. */
    private static boolean beamCorner(List<ScoreNoteEvent> notes, int alias, MeasureRegion bar, byte[] raw,
            byte[] gray, int width, int height, float gap, HashMap<Integer, ScoreNoteEvent> changed,
            HashMap<Integer, ScoreNoteEvent> added) {
        var n = notes.get(alias);
        var indices = new ArrayList<Integer>(8);
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.get(i);
            if (i == alias || note.measureIndex() != n.measureIndex() || note.staffIndex() != 1) continue;
            if (indices.size() == 8) return false;
            indices.add(i);
        }
        return opposingRuns(notes, indices, n, bar, raw, gray, width, height, gap, changed, added);
    }

    // The shared quarters are printed on opposed stems. Detect them even
    // when the end of the second beam was already excluded as a note.
    private static boolean opposingRuns(List<ScoreNoteEvent> notes, List<Integer> indices,
            ScoreNoteEvent corner, MeasureRegion bar, byte[] raw, byte[] gray, int width, int height,
            float gap, HashMap<Integer, ScoreNoteEvent> changed, HashMap<Integer, ScoreNoteEvent> added) {
        if (indices.size() != 8) return false;
        int clef = (corner == null ? notes.get(indices.get(0)) : corner).clefBottomDiatonic();
        for (int i : indices) {
            var note = notes.get(i);
            if (!plain(note) || note.staffCount() != 2 || note.leadingRestBeats() != 0
                    || note.followingRestBeats() != 0 || note.clefBottomDiatonic() != clef) return false;
        }
        indices.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
        var lane = indices.stream().map(notes::get).toList();
        var first = lane.get(0);
        var next = lane.get(4);
        var last = lane.get(7);
        if (next.stemDirection() != 1 || next.beamCount() != 0 || next.unbeamedDurationBeats() != 1
                || first.positionInMeasure() > .16f || next.positionInMeasure() < .4f
                || next.positionInMeasure() > .62f || last.positionInMeasure() < .7f
                || next.staffStep() - first.staffStep() != 7
                || corner != null && (corner.positionInMeasure() <= lane.get(6).positionInMeasure()
                        || corner.positionInMeasure() >= last.positionInMeasure())) return false;
        for (int k = 0; k < 4; k++) {
            if (lane.get(k).beamCount() != 2 || lane.get(k).stemDirection() < 0) return false;
            if (k > 0 && (lane.get(k + 4).beamCount() < 1 || lane.get(k + 4).beamCount() > 2
                    || lane.get(k + 4).stemDirection() != -1)) return false;
        }
        for (var ink : List.of(raw, gray)) {
            if (ShortSixteenthMeasure.sourceUpThenDownQuartets(lane, bar, ink, width, height) <= 0
                    || OpposedSixteenthVoice.sourceStem(first, bar, ink, width, height, gap, -1) == null
                    || OpposedSixteenthVoice.sourceStem(next, bar, ink, width, height, gap, 1) == null) return false;
            if (corner == null) continue;
            float x = width * (bar.left() + corner.positionInMeasure() * (bar.right() - bar.left()));
            float y = corner.pageY() * height;
            var shaft = OpposedSixteenthVoice.sourceStem(last, bar, ink, width, height, gap, -1);
            if (shaft == null || shaft.x() - x < .1f * gap || shaft.x() - x > .52f * gap
                    || shaft.endY() - y < .70f * gap || shaft.endY() - y > 1.25f * gap) return false;
            // The beam enters the alias from the left and stops at the shaft.
            for (int offset = -1; offset <= 1; offset++) {
                int at = (Math.round(y) + offset) * width + shaft.x();
                if ((ink[at - Math.round(1.25f * gap)] & 255) > 145
                        || (ink[at + Math.round(.4f * gap)] & 255) < 150) return false;
            }
        }
        for (int k = 0; k < 8; k++) {
            var note = lane.get(k);
            if (k != 4 && (note.beamCount() != 2 || note.stemDirection() != (k < 4 ? 1 : -1)))
                changed.put(indices.get(k), note.withBeamAndStem(2, k < 4 ? 1 : -1, 0));
        }
        added.put(indices.get(0), first.withBeamAndStem(0, -1, 1));
        added.put(indices.get(4), next.withBeamAndStem(2, -1, 0));
        return true;
    }
    /** Re-evaluate neighbouring rests only in lanes where a false quarter hook was removed. */
    private static ScorePageInterpretation resolveHookNeighbors(ScorePageInterpretation score,
            List<ScoreRestEvent> hooks, byte[] raw, byte[] gray, int width, int height) {
        if (hooks.isEmpty()) return score;
        var notes = score.notes();
        var context = score.clockContextSource();
        var changed = new HashMap<Integer, ScoreNoteEvent>();
        var removed = new BitSet();
        var extra = new ArrayList<ScoreRestEvent>();
        for (var hook : hooks) {
            if (hook.staffIndex() != 1) continue;
            int measure = hook.measureIndex();
            var bar = score.measures().get(measure);
            float gap = height * (bar.bottom() - bar.top()) / 18;
            float span = width * (bar.right() - bar.left());
            float left = bar.left() * width;
            var lane = new ArrayList<Integer>();
            for (int i = 0; i < notes.size(); i++) {
                var n = notes.get(i);
                if (n.measureIndex() == measure && n.staffIndex() == 1) lane.add(i);
            }
            lane.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            if (lane.size() == 8 && hook.positionInMeasure() > .70f
                    && lane.stream().allMatch(i -> notes.get(i).beamCount() == (i.equals(lane.get(7)) ? 1 : 2))) {
                var before = notes.get(lane.get(2));
                var after = notes.get(lane.get(3));
                if (before.followingRestBeats() != .25f || before.beamCount() != 2 || after.beamCount() != 2
                        || after.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP
                        || after.tiedFromPrevious() || after.crossStaffBeam()
                        || after.staffStep() != notes.get(lane.get(4)).staffStep()) continue;
                float x = left + after.positionInMeasure() * span, y = height * after.pageY();
                for (int i = 0; i < score.rests().size(); i++) {
                    var r = score.rests().get(i);
                    if (r.measureIndex() != measure || r.staffIndex() != 1 || r.durationBeats() != .25
                            || r.positionInMeasure() <= before.positionInMeasure()
                            || Math.abs(r.pageY() * height - y) > .18f * gap
                            || context.ownsRest(i, measure)) continue;
                    float distance = (after.positionInMeasure() - r.positionInMeasure()) * span;
                    if (distance < .82f * gap || distance > 1.38f * gap) continue;
                    for (int g = Math.round(.8f * gap); g <= gap; g++) {
                        int a = Math.round(x - 1.65f * g), b = Math.round(x - .5f * g);
                        if (!OmrScoreInterpreter.provesBoundedSharpInk(gray, width, height, x, y, g, a, b)
                                || !OmrScoreInterpreter.provesBoundedSharpInk(raw, width, height, x, y, g, a, b)) continue;
                        removed.set(i);
                        changed.put(lane.get(2), before.withFollowingRest(0));
                        break;
                    }
                }
            } else if (lane.size() == 7 && hook.positionInMeasure() < .15f) {
                var first = notes.get(lane.get(0));
                var middle = notes.get(lane.get(3));
                var last = notes.get(lane.get(4));
                if (first.leadingRestBeats() != 0 || middle.followingRestBeats() != 1
                        || first.clefBottomDiatonic() != middle.clefBottomDiatonic()
                        || last.clefBottomDiatonic() == middle.clefBottomDiatonic()
                        || lane.stream().anyMatch(i -> !plain(notes.get(i)) || notes.get(i).leadingRestBeats() != 0
                                || !i.equals(lane.get(3)) && notes.get(i).followingRestBeats() != 0
                                || notes.get(i).beamCount() != (i.equals(lane.get(3)) ? 1 : 2))) continue;
                int head = -1, tail = -1;
                for (int i = 0; i < score.rests().size(); i++) {
                    var r = score.rests().get(i);
                    if (r.measureIndex() != measure || r.staffIndex() != 1 || r == hook) continue;
                    if (head < 0 && r.durationBeats() == .25 && r.positionInMeasure() > hook.positionInMeasure()
                            && r.positionInMeasure() < first.positionInMeasure()) head = i;
                    else if (tail < 0 && r.durationBeats() == 1 && r.positionInMeasure() > middle.positionInMeasure()
                            && r.positionInMeasure() < last.positionInMeasure()) tail = i;
                    else { head = tail = -1; break; }
                }
                if (head < 0 || tail < 0 || context.ownsRest(tail, measure)) continue;
                var model = score.rests().get(head);
                var merged = score.rests().get(tail);
                float x = left + merged.positionInMeasure() * span;
                float y = height * model.pageY();
                int earlier = separateFlags(raw, width, height, x, y, gap);
                int prepared = separateFlags(gray, width, height, x, y, gap);
                if (earlier < 0 || Math.abs(earlier - prepared) > .18f * gap
                        || earlier < left + middle.positionInMeasure() * span + gap) continue;
                removed.set(tail);
                extra.add(new ScoreRestEvent(measure, (earlier - left) / span, (y - .45f * gap) / height,
                        1.55f * gap / height, 1, 2, .5));
                extra.add(new ScoreRestEvent(measure, merged.positionInMeasure(), model.pageY(),
                        model.pageHeight(), 1, 2, .25));
                changed.put(lane.get(0), first.withLeadingRest(1.25f));
                changed.put(lane.get(3), middle.withFollowingRest(.75f));
            }
        }
        if (removed.isEmpty()) return score;
        var revised = new ArrayList<>(notes);
        changed.forEach(revised::set);
        var rests = new ArrayList<ScoreRestEvent>();
        for (int i = 0; i < score.rests().size(); i++) if (!removed.get(i)) rests.add(score.rests().get(i));
        rests.addAll(extra);
        return score.withNotes(revised, java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                .withRests(rests).withClockContextSource(context.withoutNoteObservations(changed.keySet())
                        .withoutRestAliases(removed).withRestCount(rests.size()));
    }

    /** Two stacked flags on the right and one isolated upper flag to the left of the clef. */
    private static int separateFlags(byte[] ink, int width, int height, float x, float y, float gap) {
        if (!Float.isFinite(x + y + gap) || gap < 12 || gap > 26 || x < gap * 4 || x + gap >= width
                || y < 2 * gap || y + gap >= height) return -1;
        int upper = Math.round(y - 1.08f * gap), lower = Math.round(y - .12f * gap);
        int axis = Math.round(x - .15f * gap), radius = Math.round(.17f * gap);
        if (band(ink, width, axis, upper, radius) < 2 * radius
                || band(ink, width, axis, lower, radius) < 2 * radius
                || band(ink, width, axis, upper + Math.round(.38f * gap), radius) > radius) return -1;
        int best = -1, count = 0;
        for (int col = Math.round(x - 3.25f * gap); col <= x - 2.3f * gap; col++) {
            if (band(ink, width, col, upper, radius) < 2 * radius
                    || band(ink, width, col, lower, radius) > 1
                    || band(ink, width, col, upper - Math.round(.30f * gap), radius) > radius + 1
                    || band(ink, width, col, upper + Math.round(.36f * gap), radius) > radius + 1) continue;
            if (best >= 0 && col - best > 1) return -1;
            best = col;
            count++;
        }
        return best < 0 || count > .5f * gap ? -1 : best - count / 2;
    }

    /** A quarter chord followed by seven sixteenths and a closing quarter can lose
     * its intervening rest when the first upstem is very close to the two hooks. */
    private static ScorePageInterpretation recoverInteriorSixteenthRest(ScorePageInterpretation score,
            byte[] raw, byte[] gray, int width, int height) {
        var notes = score.notes();
        var lanes = new java.util.LinkedHashMap<Integer, ArrayList<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() == 2 && n.staffIndex() == 0)
                lanes.computeIfAbsent(n.measureIndex(), ignored -> new ArrayList<>()).add(i);
        }
        for (var rest : score.rests()) if (rest.staffIndex() == 0) lanes.remove(rest.measureIndex());
        var additions = new ArrayList<ScoreRestEvent>();
        var changed = new BitSet();
        for (var entry : lanes.entrySet()) {
            int m = entry.getKey();
            var ids = entry.getValue();
            if (m < 0 || m >= score.measures().size() || ids.size() < 10 || ids.size() > 15) continue;
            ids.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var lane = ids.stream().map(notes::get).toList();
            var bar = score.measures().get(m);
            float span = (bar.right() - bar.left()) * width;
            float estimate = (bar.bottom() - bar.top()) * height / 18;
            if (!Float.isFinite(span + estimate) || estimate < 12 || estimate > 26 || span < 11 * estimate
                    || lane.stream().anyMatch(n -> !plain(n) || n.leadingRestBeats() != 0
                            || n.followingRestBeats() != 0)) continue;
            int start = 0;
            while (start < lane.size() && lane.get(start).beamCount() == 0) start++;
            if (start < 2 || start + 7 >= lane.size()) continue;
            var first = lane.get(start);
            var last = lane.get(start + 7);
            if (first.positionInMeasure() < .20f || first.positionInMeasure() > .42f
                    || last.positionInMeasure() < .72f || lane.get(0).positionInMeasure() > .12f) continue;
            boolean complete = true;
            float gap = 0;
            int widest = 3;
            for (int j = 0; j < lane.size(); j++) {
                var n = lane.get(j);
                if (j < start || j >= start + 7) {
                    var anchor = j < start ? lane.get(0) : last;
                    if (n.beamCount() != 0 || n.unbeamedDurationBeats() != 1
                            || n.positionInMeasure() - anchor.positionInMeasure() > .025f) complete = false;
                } else {
                    float dx = (lane.get(j + 1).positionInMeasure() - n.positionInMeasure()) * span;
                    if (n.beamCount() != 2 || n.stemDirection() < 0 || dx < .74f * estimate || dx > 2.5f * estimate)
                        complete = false;
                    int steps = n.staffStep() - first.staffStep();
                    if (Math.abs(steps) > widest) {
                        widest = Math.abs(steps);
                        gap = 2 * (first.pageY() - n.pageY()) * height / steps;
                    }
                }
            }
            if (!complete || !Float.isFinite(gap) || gap < .82f * estimate || gap > 1.16f * estimate) continue;
            float x = width * bar.left() + span * first.positionInMeasure();
            float y = first.pageY() * height + (first.staffStep() - 4) * gap * .5f;
            if (!Float.isFinite(x + y) || x < 3 * gap || x + gap >= width || y < 2 * gap || y + 2 * gap >= height)
                continue;
            float position = pairedRestPosition(raw, gray, width, x, y, gap);
            if (position < 0 || position - (width * bar.left() + span * lane.get(start - 1).positionInMeasure()) < 2 * gap)
                continue;
            additions.add(new ScoreRestEvent(m, (position - width * bar.left()) / span, y / height,
                    2.4f * gap / height, 0, 2, .25));
            for (int j = 0; j < start; j++) changed.set(ids.get(j));
        }
        if (additions.isEmpty()) return score;
        var updated = new ArrayList<>(notes);
        for (int i = changed.nextSetBit(0); i >= 0; i = changed.nextSetBit(i + 1))
            updated.set(i, notes.get(i).withFollowingRest(.25f));
        var rests = new ArrayList<>(score.rests());
        rests.addAll(additions);
        return score.withNotes(updated, java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                .withRests(rests).withClockContextSource(score.clockContextSource().withRestCount(rests.size()));
    }

    private static float pairedRestPosition(byte[] raw, byte[] gray, int width, float x, float y, float gap) {
        int rise = Math.round(.5f * gap);
        for (int cx = Math.round(x - 1.55f * gap); cx <= x - .65f * gap; cx++) {
            for (int cy = Math.round(y - .16f * gap); cy <= y + .16f * gap; cy++) {
                if (!restHook(raw, width, cx, cy - rise, gap) || !restHook(gray, width, cx, cy - rise, gap)) continue;
                for (int offset = 0; offset <= .24f * gap; offset++) {
                    if (restHook(raw, width, cx - offset, cy + rise, gap)
                            && restHook(gray, width, cx - offset, cy + rise, gap)) return cx + .25f * gap;
                }
            }
        }
        return -1;
    }

    /** A missed upper hook and a faint inner beam can lengthen the same opening beat twice. */
    private static ScorePageInterpretation openingSixteenths(ScorePageInterpretation score, byte[] raw,
            byte[] gray, int width, int height) {
        var notes = score.notes();
        var candidates = new HashMap<Integer, ArrayList<Integer>>();
        for (var r : score.rests()) {
            if (r.staffCount() == 2 && r.staffIndex() == 1 && r.kind() == ScoreRestEvent.Kind.LITERAL
                    && r.durationBeats() == .5 && r.positionInMeasure() < .15f
                    && r.measureIndex() >= 0 && r.measureIndex() < score.measures().size())
                candidates.put(r.measureIndex(), new ArrayList<>());
        }
        if (candidates.isEmpty()) return score;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            var ids = candidates.get(n.measureIndex());
            if (ids != null && n.staffIndex() == 1) ids.add(i);
        }
        var context = score.clockContextSource();
        ArrayList<ScoreNoteEvent> edited = null;
        ArrayList<ScoreRestEvent> rests = null;
        var changed = new java.util.HashSet<Integer>();
        for (int r = 0; r < score.rests().size(); r++) {
            var rest = score.rests().get(r);
            int m = rest.measureIndex();
            var ids = candidates.get(m);
            if (ids == null || ids.size() < 7 || ids.size() > 15 || rest.staffIndex() != 1
                    || rest.durationBeats() != .5 || rest.positionInMeasure() >= .15f
                    || rest.kind() != ScoreRestEvent.Kind.LITERAL || context.ownsRest(r, m)) continue;
            var bar = score.measures().get(m);
            float gap = height * (bar.bottom() - bar.top()) / 20;
            float span = width * (bar.right() - bar.left());
            if (!(gap >= 13 && gap <= 25 && span > 12 * gap)) continue;
            ids.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var first = notes.get(ids.get(0));
            var third = notes.get(ids.get(2));
            if (first.leadingRestBeats() != .5f || context.ownsNote(ids.get(0)) || context.ownsNote(ids.get(2))
                    || (first.positionInMeasure() - rest.positionInMeasure()) * span < gap
                    || (first.positionInMeasure() - rest.positionInMeasure()) * span > 3.5f * gap) continue;
            int slots = 1;
            boolean complete = true;
            for (int k = 0; k < ids.size(); k++) {
                var n = notes.get(ids.get(k));
                if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam()
                        || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.tupletDivisor() != 1
                        || n.augmentationDots() != 0 || (n.articulations() & NoteOrnament.GRACE) != 0
                        || n.beamCount() != 2 && !(k == 2 && n.beamCount() == 1)
                        || k < 3 && n.stemDirection() != 1 || k > 0 && n.leadingRestBeats() != 0
                        || k > 0 && (n.positionInMeasure() - notes.get(ids.get(k - 1)).positionInMeasure()) * span < .7f * gap
                        || n.followingRestBeats() != 0 && (n.followingRestBeats() != .25f || k < 3)) {
                    complete = false;
                    break;
                }
                slots += n.followingRestBeats() == 0 ? 1 : 2;
            }
            if (!complete || slots != 16) continue;
            int printed = 0;
            for (var other : score.rests()) {
                if (other.staffIndex() != 1 || other.measureIndex() != m) continue;
                if (other != rest && (other.durationBeats() != .25 || other.positionInMeasure() < first.positionInMeasure()))
                    complete = false;
                printed++;
            }
            if (!complete || printed + ids.size() != 16) continue;
            float x = width * bar.left() + rest.positionInMeasure() * span;
            float y = height * rest.pageY();
            if (!(x >= gap && x + 2 * gap < width && y >= 3 * gap && y + 2 * gap < height)
                    || !openingHooks(raw, gray, width, x, y, gap)) continue;
            for (var ink : List.of(raw, gray)) {
                var stems = new PairedTremoloInk.Stem[3];
                for (int k = 0; k < 3; k++) stems[k] = OpposedSixteenthVoice.sourceStem(
                        notes.get(ids.get(k)), bar, ink, width, height, gap, 1);
                if (!OpposedSixteenthVoice.doubleRails(ink, width, height, gap, 1, stems, 0, 2, 2.8f, .4f, 120))
                    complete = false;
            }
            if (!complete) continue;
            if (edited == null) {
                edited = new ArrayList<>(notes);
                rests = new ArrayList<>(score.rests());
            }
            edited.set(ids.get(0), first.withLeadingRest(.25f));
            edited.set(ids.get(2), third.withBeamCount(2));
            changed.add(ids.get(0));
            changed.add(ids.get(2));
            rests.set(r, new ScoreRestEvent(m, rest.positionInMeasure(), (y - .5f * gap) / height,
                    rest.pageHeight() + gap / height, 1, 2, .25));
        }
        return edited == null ? score : score.withNotes(edited,
                java.util.stream.IntStream.range(0, notes.size()).boxed().toList()).withRests(rests)
                .withClockContextSource(context.withoutNoteObservations(changed));
    }

    private static boolean openingHooks(byte[] raw, byte[] gray, int width, float x, float y, float gap) {
        for (int cx = Math.round(x - .55f * gap); cx <= x + .12f * gap; cx++)
            for (int cy = Math.round(y - .75f * gap); cy <= y - .22f * gap; cy++) {
                if (!restHook(raw, width, cx, cy, gap) || !restHook(gray, width, cx, cy, gap)) continue;
                for (int dx = 0; dx <= .35f * gap; dx++)
                    for (int dy = Math.round(.86f * gap); dy <= 1.12f * gap; dy++) {
                        // The upper flag can touch the staff line directly above it.
                        if (restHook(raw, width, cx + dx, cy - dy, gap, 135)
                                && restHook(gray, width, cx + dx, cy - dy, gap, 135)) return true;
                    }
            }
        return false;
    }

    private static boolean restHook(byte[] ink, int width, int x, int y, float gap) {
        return restHook(ink, width, x, y, gap, 165);
    }

    private static boolean restHook(byte[] ink, int width, int x, int y, float gap, int clearance) {
        int at = y * width + x, wing = Math.round(.33f * gap), r = Math.round(.11f * gap);
        if ((ink[at] & 255) > 120 || (ink[at - wing] & 255) < 165 || (ink[at + wing] & 255) < 165
                || (ink[at - wing * width] & 255) < clearance) return false;
        for (int dy = -r; dy <= r; dy++)
            if (band(ink, width, x, y + dy, r) < 2 * r) return false;
        int stem = at + Math.round(.70f * gap);
        if ((ink[stem] & 255) > 142 || (ink[stem + r * width] & 255) > 145
                || (ink[stem + wing] & 255) < 155) return false;
        // The lower lip of the hook bends back up toward the shaft.
        for (int dx = r; dx < Math.round(.68f * gap); dx++) {
            int row = y + Math.round(.27f * gap - .22f * dx);
            int p = row * width + x + dx;
            if (Math.min(ink[p] & 255, ink[p - width] & 255) > 158) return false;
        }
        return true;
    }

    /** A sustained octave can share its opening with a flagged voice followed by two high rests.
     * The quarter's feet look like a head, the grace slash and closing flag like extra rests. */
    static ScorePageInterpretation restoreOctaveRests(ScorePageInterpretation score,
            byte[] raw, byte[] gray, int width, int height) {
        var notes = score.notes();
        var bars = new HashMap<Integer, ArrayList<Integer>>();
        for (var r : score.rests())
            if (r.staffIndex() == 0 && r.staffCount() == 2 && r.durationBeats() == 1)
                bars.computeIfAbsent(r.measureIndex(), ignored -> new ArrayList<>());
        if (bars.isEmpty()) return score;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            var lane = bars.get(n.measureIndex());
            if (lane != null && n.staffIndex() == 0) lane.add(i);
        }
        var changed = new HashMap<Integer, ScoreNoteEvent>();
        var removed = new BitSet();
        var dropped = new BitSet();
        var added = new ArrayList<ScoreRestEvent>();
        var context = score.clockContextSource();
        for (var ids : bars.values()) {
            if (ids.size() != 8) continue;
            int m = notes.get(ids.get(0)).measureIndex();
            if (m < 1 || m >= score.measures().size()) continue;
            var bar = score.measures().get(m);
            float g = (bar.bottom() - bar.top()) * height / 18;
            float left = bar.left() * width, span = (bar.right() - bar.left()) * width;
            if (!(g >= 12 && g <= 40 && span > 14 * g && left > 2 * g)) continue;
            ids.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            ids.subList(0, 3).sort(Comparator.comparingInt(i -> notes.get(i).staffStep()));
            ids.subList(6, 8).sort(Comparator.comparingInt(i -> notes.get(i).staffStep()));
            var low = notes.get(ids.get(0));
            var high = notes.get(ids.get(1));
            var flag = notes.get(ids.get(2));
            var hook = notes.get(ids.get(3));
            var grace = notes.get(ids.get(4));
            var main = notes.get(ids.get(5));
            var bottom = notes.get(ids.get(6));
            var top = notes.get(ids.get(7));
            if (high.staffStep() - low.staffStep() != 7 || flag.staffStep() <= high.staffStep()
                    || Math.abs(low.positionInMeasure() - high.positionInMeasure()) > .02f
                    || Math.abs(flag.positionInMeasure() - high.positionInMeasure()) > .02f
                    || high.positionInMeasure() > .12f || high.unbeamedDurationBeats() != 2
                    || low.unbeamedDurationBeats() != 2 || low.stemDirection() != -1 || high.stemDirection() != -1
                    || flag.beamCount() != 1 || flag.stemDirection() != 1 || hook.beamCount() != 1 || !plain(hook)
                    || grace.beamCount() != 1 || !plain(grace) || grace.stemDirection() != 1
                    || grace.staffStep() != low.staffStep() || main.staffStep() != high.staffStep()
                    || main.augmentationDots() != 1 || main.beamCount() != 0
                    || top.staffStep() != main.staffStep() || bottom.staffStep() != grace.staffStep()
                    || top.beamCount() != 1 || bottom.beamCount() != 1
                    || Math.abs(top.positionInMeasure() - bottom.positionInMeasure()) > .02f
                    || ids.stream().anyMatch(i -> context.ownsNote(i) || notes.get(i).staffCount() != 2
                            || notes.get(i).crossStaffBeam() || notes.get(i).tupletDivisor() != 1)
                    || anchoredHook(score, ids.get(3))) continue;
            int accidental = main.writtenAccidental();
            if (accidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || !priorWhole(notes, low, accidental) || !priorWhole(notes, high, accidental)) continue;
            int x = Math.round(left + hook.positionInMeasure() * span), y = Math.round(hook.pageY() * height);
            int gx = Math.round(left + grace.positionInMeasure() * span), gy = Math.round(grace.pageY() * height);
            int hy = Math.round(high.pageY() * height), ly = Math.round(low.pageY() * height);
            if (x < left + 6 * g || gx < x + 2 * g || gx + 2 * g >= width
                    || y < 3 * g || y + 2 * g >= height || gy < 4 * g || gy + g >= height
                    || hy < g || ly < g || hy + 2 * g >= height || ly + 2 * g >= height) continue;
            int eighth = eighthBeforeQuarter(raw, gray, width, x, y, g);
            if (eighth < left + flag.positionInMeasure() * span + g) continue;
            int fx = Math.round(left + top.positionInMeasure() * span), fy = Math.round(top.pageY() * height);
            if (fx < g || fx + 2 * g >= width || fy < 3 * g || fy >= height) continue;
            boolean witnessed = true;
            for (byte[] ink : List.of(raw, gray)) {
                if (!quarterHook(ink, width, x, y, g)
                        || !closingFlag(ink, width, fx, fy, g)
                        || !incomingArc(ink, width, Math.round(left), hy, g)
                        || !incomingArc(ink, width, Math.round(left), ly, g)
                        || band(ink, width, gx, gy, Math.round(.45f * g)) < .55f * g
                        || band(ink, width, gx, gy + Math.round(.25f * g), Math.round(.45f * g)) > .15f * g
                        || band(ink, width, gx + Math.round(.25f * g), gy - Math.round(3.2f * g),
                                Math.round(.45f * g)) < .33f * g) witnessed = false;
            }
            if (!witnessed) continue;
            var aliases = new BitSet();
            for (int i = 0; i < score.rests().size(); i++) {
                var rest = score.rests().get(i);
                if (rest.measureIndex() != m || rest.staffIndex() != 0) continue;
                float dx = (rest.positionInMeasure() - top.positionInMeasure()) * span;
                if (context.ownsRest(i, m) || rest.durationBeats() != 1
                        || !(Math.abs(rest.positionInMeasure() - grace.positionInMeasure()) * span < .7f * g
                        && Math.abs(rest.pageY() - main.pageY()) * height < g
                        || dx > .5f * g && dx < 2 * g && Math.abs(rest.pageY() - top.pageY()) * height < 2 * g))
                    witnessed = false;
                aliases.set(i);
            }
            if (!witnessed || aliases.cardinality() != 2) continue;
            dropped.or(aliases);
            removed.set(ids.get(3));
            changed.put(ids.get(0), low.withIncomingTie(accidental));
            changed.put(ids.get(1), high.withIncomingTie(accidental));
            changed.put(ids.get(2), flag.withFollowingRest(1.5f));
            changed.put(ids.get(4), grace.withArticulations(NoteOrnament.GRACE | NoteOrnament.GRACE_SLASH));
            changed.put(ids.get(6), bottom.withFollowingRest(0));
            changed.put(ids.get(7), top.withFollowingRest(0));
            added.add(new ScoreRestEvent(m, (eighth - left) / span, (y - .48f * g) / height,
                    1.5f * g / height, 0, 2, .5));
            added.add(new ScoreRestEvent(m, hook.positionInMeasure(), (y - .72f * g) / height,
                    2.1f * g / height, 0, 2, 1));
        }
        if (removed.isEmpty()) return score;
        var owners = new ArrayList<Integer>();
        var result = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < notes.size(); i++) if (!removed.get(i)) {
            result.add(changed.getOrDefault(i, notes.get(i)));
            owners.add(i);
        }
        var rests = new ArrayList<ScoreRestEvent>();
        for (int i = 0; i < score.rests().size(); i++) if (!dropped.get(i)) rests.add(score.rests().get(i));
        rests.addAll(added);
        return score.withNotes(result, owners).withRests(rests).withClockContextSource(
                context.withoutNoteObservations(changed.keySet()).withoutUnownedNotes(removed)
                        .withoutRestAliases(dropped).withRestCount(rests.size()));
    }

    private static boolean closingFlag(byte[] ink, int width, int x, int y, float g) {
        // Two separate strokes above the head, returning to one shaft at its right edge.
        int row = y - Math.round(1.08f * g);
        int radius = Math.round(.22f * g);
        return band(ink, width, x + Math.round(.45f * g), row, radius) > 0
                && band(ink, width, x + Math.round(.84f * g), row, radius) == 0
                && band(ink, width, x + Math.round(1.22f * g), row, radius) > 0;
    }

    static boolean anchoredHook(ScorePageInterpretation score, int index) {
        var beams = score.beamSource();
        var b = beams.noteOrigins().get(index).orElse(null);
        if (b != null && (beams.groups().stream().flatMap(g -> g.columns().stream())
                .anyMatch(c -> c.members().contains(b))
                || beams.detachedColumns().stream().anyMatch(c -> c.members().contains(b)))) return true;
        var slurs = score.slurSource();
        var a = slurs.noteOrigins().get(index).orElse(null);
        return score.tremoloSource().noteOrigins().get(index).isPresent()
                || a != null && java.util.stream.Stream.concat(slurs.spans().stream(), slurs.candidates().stream())
                        .anyMatch(s -> a.equals(s.start()) || a.equals(s.end()));
    }

    private static boolean priorWhole(List<ScoreNoteEvent> notes, ScoreNoteEvent n, int accidental) {
        return (n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.writtenAccidental() == accidental)
                && notes.stream().anyMatch(p -> p.measureIndex() == n.measureIndex() - 1 && p.staffIndex() == 0
                        && p.unbeamedDurationBeats() == 4 && p.beamCount() == 0
                        && p.diatonicPitchIdentity() == n.diatonicPitchIdentity() && p.writtenAccidental() == accidental);
    }

    private static boolean incomingArc(byte[] ink, int width, int left, int y, float gap) {
        int prev = Math.round(2 * gap), first = -1;
        for (float dx : new float[]{-1.7f, -1.2f, -.85f, -.26f}) {
            int x = left + Math.round(dx * gap);
            int hit = -1;
            for (int j = Math.round(.25f * gap); j < 1.65f * gap; j++) {
                if ((ink[(y + j) * width + x] & 255) >= 178) continue;
                hit = j;
            }
            if (hit < 0 || hit > prev + 1) return false;
            if (first < 0) first = hit;
            prev = hit;
        }
        return first - prev > .18f * gap;
    }

    private static int eighthBeforeQuarter(byte[] raw, byte[] gray, int width, int x, int y, float gap) {
        int radius = Math.round(.55f * gap);
        for (int mid = x - Math.round(4.9f * gap); mid < x - 1.8f * gap; mid++)
            for (int row = y - Math.round(1.3f * gap); row < y - .72f * gap; row++) {
                boolean match = true;
                for (byte[] ink : List.of(raw, gray)) {
                    int head = band(ink, width, mid, row, radius);
                    int foot = band(ink, width, mid, row + Math.round(.72f * gap), radius);
                    if (head < .48f * gap || head > .72f * gap || foot < .05f * gap || foot > .25f * gap
                            || band(ink, width, mid - Math.round(.22f * gap), row, Math.round(.1f * gap)) < .17f * gap
                            || band(ink, width, mid + Math.round(.4f * gap), row, Math.round(.14f * gap)) == 0
                            || band(ink, width, mid, row - Math.round(.5f * gap), radius) != 0) match = false;
                }
                if (match) return mid;
            }
        return -1;
    }

    /** A raised quarter-rest foot can acquire an upstem. Both its fork and the following two
     * hooks must be printed before joining the three rests to the opening eighth. */
    private static void trebleAliases(ScorePageInterpretation score, byte[] raw, byte[] gray, int width, int height,
            HashMap<Integer, ScoreNoteEvent> changed, BitSet removed, ArrayList<ScoreRestEvent> rests) {
        var notes = score.notes();
        var lines = new HashMap<Integer, ArrayList<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() == 2 && n.staffIndex() == 0)
                lines.computeIfAbsent(n.measureIndex(), ignored -> new ArrayList<>()).add(i);
        }
        for (var entry : lines.entrySet()) {
            var ids = entry.getValue();
            int m = entry.getKey();
            if (m < 0 || m >= score.measures().size() || ids.size() < 3) continue;
            var bar = score.measures().get(m);
            float g = height * (bar.bottom() - bar.top()) / 18.5f, span = width * (bar.right() - bar.left());
            float left = width * bar.left();
            if (!Float.isFinite(g + span + left) || g < 12 || g > 27 || span < 13 * g) continue;
            ids.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var first = notes.get(ids.get(0));
            var hook = notes.get(ids.get(1));
            var next = notes.get(ids.get(2));
            if (first.positionInMeasure() < .13f && first.staffStep() >= 12 && first.staffStep() % 2 == 0
                    && first.staffStep() == hook.staffStep() + 1 && hook.staffStep() == next.staffStep() + 2
                    && first.stemDirection() == -1 && hook.stemDirection() == -1 && next.stemDirection() == -1
                    && first.beamCount() == 2 && hook.beamCount() == 2 && next.beamCount() >= 2
                    && plain(first) && plain(hook) && plain(next)
                    && first.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && first.clefBottomDiatonic() == ScoreNoteEvent.CLEF_TREBLE
                    && first.clefBottomDiatonic() == hook.clefBottomDiatonic()
                    && !score.clockContextSource().ownsNote(ids.get(0))) {
                int x = Math.round(left + first.positionInMeasure() * span);
                int y = Math.round(first.pageY() * height);
                int bx = Math.round(left + hook.positionInMeasure() * span);
                if (bx - x > g && bx - x < 2 * g && x > 2 * g && bx + 2 * g < width
                        && y > 2 * g && y + 3 * g < height
                        && Math.abs(first.pageY() - hook.pageY()) * height < .15f * g
                        && Math.abs((next.pageY() - hook.pageY()) * height - g) < .2f * g
                        && sharedLedger(raw, width, x, bx, y, g) && sharedLedger(gray, width, x, bx, y, g))
                    changed.put(ids.get(0), first.withStaffStep(hook.staffStep()));
            }
            if (ids.size() >= 5) rejectSharpStem(score, ids.subList(ids.size() - 5, ids.size()),
                    raw, gray, width, height, left, span, g, removed);
            if (ids.size() != 9) continue;
            if (first.positionInMeasure() > .12f || first.beamCount() != 1 || first.stemDirection() != -1
                    || first.followingRestBeats() != .5f || first.leadingRestBeats() != 0 || !plain(first)
                    || hook.beamCount() != 1 || hook.stemDirection() != 1 || hook.staffStep() != 3 || !plain(hook)
                    || hook.leadingRestBeats() != 0 || hook.followingRestBeats() != 0
                    || hook.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || hook.positionInMeasure() < .16f || hook.positionInMeasure() > .37f
                    || next.positionInMeasure() < .45f || next.positionInMeasure() > .70f
                    || score.clockContextSource().ownsNote(ids.get(0)) || score.clockContextSource().ownsNote(ids.get(1))
                    || anchoredHook(score, ids.get(1))) continue;
            var printed = score.rests().stream().filter(r -> r.measureIndex() == m && r.staffIndex() == 0).toList();
            if (printed.size() != 1 || printed.get(0).durationBeats() != .5
                    || printed.get(0).positionInMeasure() <= first.positionInMeasure()
                    || printed.get(0).positionInMeasure() >= hook.positionInMeasure()) continue;
            boolean complete = true;
            for (int i = 2; i < ids.size(); i++) {
                var n = notes.get(ids.get(i));
                if (!plain(n) || n.beamCount() != 2 || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || i > 2 && span * (n.positionInMeasure() - notes.get(ids.get(i - 1)).positionInMeasure()) < .8f * g)
                    complete = false;
            }
            int x = Math.round(left + hook.positionInMeasure() * span), y = Math.round(hook.pageY() * height);
            float rx = left + next.positionInMeasure() * span - 1.45f * g;
            float ry = next.pageY() * height + (next.staffStep() - 2) * .5f * g;
            if (!complete || x < 2 * g || rx < x + 3 * g || rx + 2 * g >= width
                    || y < 3 * g || y + g >= height || ry < 3 * g || ry + g >= height
                    || !quarterHook(raw, width, x, y, g) || !quarterHook(gray, width, x, y, g)
                    || !openingHooks(raw, gray, width, rx, ry, g)) continue;
            changed.put(ids.get(0), first.withFollowingRest(1.75f));
            removed.set(ids.get(1));
            rests.add(new ScoreRestEvent(m, hook.positionInMeasure() + .31f * g / span,
                    (y - .75f * g) / height, 2.36f * g / height, 0, 2, 1));
            rests.add(new ScoreRestEvent(m, (rx - left) / span, ry / height, 2.6f * g / height, 0, 2, .25));
        }
    }

    private static boolean sharedLedger(byte[] ink, int w, int x, int bx, int y, float gap) {
        int radius = Math.round(.45f * gap);
        for (int center : new int[]{x, bx}) {
            if (band(ink, w, center, y, radius) < .66f * gap
                    || band(ink, w, center, y - Math.round(.65f * gap), radius) > .20f * gap
                    || band(ink, w, center, y + Math.round(.92f * gap), radius) > .33f * gap) return false;
            for (int rail = 0; rail < 2; rail++) {
                int row = y + Math.round((.5f + rail) * gap);
                int best = 0;
                for (int j = -3; j <= 3; j++) best = Math.max(best, band(ink, w, center, row + j, radius));
                if (best < .64f * gap) return false;
            }
        }
        return true;
    }

    // The left upright of a sharp can be mistaken for an opposed stem on the preceding head.
    private static void rejectSharpStem(ScorePageInterpretation score, List<Integer> ids, byte[] raw, byte[] gray,
            int width, int height, float left, float span, float g, BitSet removed) {
        var notes = score.notes();
        int a = ids.get(2), b = ids.get(3);
        int up = notes.get(a).stemDirection() > 0 ? a : b;
        var alias = notes.get(up);
        var last = notes.get(ids.get(4));
        if (!plain(last) || !plain(alias) || alias.beamCount() != 2 || alias.stemDirection() != 1
                || !alias.withStemDirection(-1).equals(notes.get(up == a ? b : a))
                || last.stemDirection() != -1 || last.writtenAccidental() != 1 || last.beamCount() != 2
                || last.staffStep() - alias.staffStep() != 3 || score.clockContextSource().ownsNote(up)
                || anchoredHook(score, up)) return;
        float dx = span * (last.positionInMeasure() - alias.positionInMeasure());
        int x = Math.round(left + alias.positionInMeasure() * span), y = Math.round(last.pageY() * height);
        if (dx < 1.55f * g || dx > 2.5f * g || x < g || x + 2 * g >= width
                || y < 3 * g || y + 2 * g >= height) return;
        for (int i = 0; i < 2; i++) {
            var n = notes.get(ids.get(i));
            if (n.stemDirection() != -1 || n.beamCount() != 2 || !plain(n)) return;
        }
        if (sharpBars(raw, width, x, y, g) && sharpBars(gray, width, x, y, g)) removed.set(up);
    }

    private static boolean sharpBars(byte[] ink, int w, int x, int y, float gap) {
        int mid = x + Math.round(.88f * gap), r = Math.round(.37f * gap);
        for (int side : new int[]{-1, 1}) {
            int at = y + side * Math.round(.5f * gap), best = 0;
            for (int j = -2; j <= 2; j++) best = Math.max(best, band(ink, w, mid, at + j, r));
            if (best < .52f * gap) return false;
        }
        return band(ink, w, mid, y, r) < .31f * gap
                && band(ink, w, mid, y - Math.round(1.6f * gap), r) < .12f * gap;
    }

    /** Four interleaved sixteenth groups with two independent bass quarters on the same heads.
     * The sustained voices do not consume a slot in the upper staff's first group. */
    static double alternatingOnset(ScoreNoteEvent target, List<ScoreNoteEvent> bar) {
        if (bar.size() != 18) return Double.NaN;
        int anchors = 0;
        for (var note : bar)
            if (note.staffIndex() == 1 && note.beamCount() == 0 && note.unbeamedDurationBeats() == 1) anchors++;
        if (anchors != 2) return Double.NaN;
        var ordered = new ArrayList<>(bar);
        ordered.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure)
                .thenComparingInt(ScoreNoteEvent::beamCount));
        double onset = Double.NaN;
        float previous = -1;
        for (int i = 0, slot = 0; slot < 16; slot++) {
            var n = ordered.get(i++);
            int direction = slot < 8 ? 1 : -1;
            if (slot == 0 || slot == 8) {
                var quarter = n;
                n = ordered.get(i++);
                if (!plain(quarter) || quarter.staffIndex() != 1 || quarter.beamCount() != 0
                        || quarter.unbeamedDurationBeats() != 1 || quarter.stemDirection() != -direction
                        || quarter.leadingRestBeats() != 0 || quarter.followingRestBeats() != 0
                        || quarter.positionInMeasure() != n.positionInMeasure() || quarter.pageY() != n.pageY()
                        || quarter.staffStep() != n.staffStep() || quarter.writtenAccidental() != n.writtenAccidental())
                    return Double.NaN;
            }
            float dx = n.positionInMeasure() - previous;
            if (!plain(n) || n.staffIndex() != (slot / 4 % 2 == 0 ? 1 : 0) || n.beamCount() != 2
                    || n.stemDirection() != direction || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || (slot == 0 ? n.positionInMeasure() > .11f : dx < .026f || dx > .12f)) return Double.NaN;
            if (n == target) onset = slot * .25;
            previous = n.positionInMeasure();
        }
        return previous >= .89f ? onset : Double.NaN;
    }
}
