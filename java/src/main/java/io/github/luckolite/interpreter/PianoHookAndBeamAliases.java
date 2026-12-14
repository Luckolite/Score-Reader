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
        return repairAliases(recoverInteriorSixteenthRest(score, raw, gray, width, height), raw, gray, width, height);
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
        for (var ids : bass.values())
            if (ids.size() == 10) sharedClosingQuarter(score, ids, raw, gray, width, height, changed, added);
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
        if (removed.isEmpty() && added.isEmpty()) return score;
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
            if (indices.size() == 8 || !plain(note) || note.staffCount() != 2
                    || note.leadingRestBeats() != 0 || note.followingRestBeats() != 0
                    || note.clefBottomDiatonic() != n.clefBottomDiatonic()) return false;
            indices.add(i);
        }
        if (indices.size() != 8) return false;
        indices.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
        var lane = indices.stream().map(notes::get).toList();
        var first = lane.get(0);
        var next = lane.get(4);
        var last = lane.get(7);
        if (next.stemDirection() != 1 || next.beamCount() != 0 || next.unbeamedDurationBeats() != 1
                || first.positionInMeasure() > .16f || next.positionInMeasure() < .4f
                || next.positionInMeasure() > .62f || last.positionInMeasure() < .7f
                || next.staffStep() - first.staffStep() != 7
                || n.positionInMeasure() <= lane.get(6).positionInMeasure()
                || n.positionInMeasure() >= last.positionInMeasure()) return false;
        for (int k = 0; k < 4; k++) {
            if (lane.get(k).beamCount() != 2 || lane.get(k).stemDirection() < 0) return false;
            if (k > 0 && (lane.get(k + 4).beamCount() < 1 || lane.get(k + 4).beamCount() > 2
                    || lane.get(k + 4).stemDirection() != -1)) return false;
        }
        float x = width * (bar.left() + n.positionInMeasure() * (bar.right() - bar.left()));
        float y = n.pageY() * height;
        for (var ink : List.of(raw, gray)) {
            if (ShortSixteenthMeasure.sourceUpThenDownQuartets(lane, bar, ink, width, height) <= 0
                    || OpposedSixteenthVoice.sourceStem(first, bar, ink, width, height, gap, -1) == null
                    || OpposedSixteenthVoice.sourceStem(next, bar, ink, width, height, gap, 1) == null) return false;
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

    private static boolean restHook(byte[] ink, int width, int x, int y, float gap) {
        int at = y * width + x, wing = Math.round(.33f * gap), r = Math.round(.11f * gap);
        if ((ink[at] & 255) > 120 || (ink[at - wing] & 255) < 165 || (ink[at + wing] & 255) < 165
                || (ink[at - wing * width] & 255) < 165) return false;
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

}
