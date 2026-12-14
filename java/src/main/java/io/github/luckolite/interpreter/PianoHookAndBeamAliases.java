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
        var notes = score.notes();
        var changed = new HashMap<Integer, ScoreNoteEvent>();
        var added = new HashMap<Integer, ScoreNoteEvent>();
        var removed = new BitSet();
        var rests = new ArrayList<ScoreRestEvent>();
        var context = score.clockContextSource();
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
        if (removed.isEmpty()) return score;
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

}
