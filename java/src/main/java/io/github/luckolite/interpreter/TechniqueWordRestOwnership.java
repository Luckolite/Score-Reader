// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import java.util.regex.Pattern;

/** Rejects eighth-rest proposals that reuse verified printed directions or bow marks. */
final class TechniqueWordRestOwnership {
    private static final Pattern TECHNIQUE = Pattern.compile(
            "(?:pizz\\.?|slap|jet[eé])(?:\\s+(?:pizz\\.?|slap|jet[eé]))*",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private TechniqueWordRestOwnership() {}

    static ScorePageInterpretation remove(
            ScorePageInterpretation score, List<PlayingTechniqueDetector.Word> words,
            byte[] gray, byte[] raw, int width, int height) {
        if (score.rests().isEmpty() || gray == null || raw == null
                || gray.length != (long) width * height || raw.length != gray.length) return score;
        var techniques = words.stream()
                .filter(word -> TECHNIQUE.matcher(word.text().strip()).matches()).toList();

        float forteLevel = ScoreDynamicsDetector.level("f");
        var fortes = score.dynamicChanges().stream()
                .filter(change -> change.direction() == 0 && change.decibels() == forteLevel).toList();
        var lowerBows = score.techniqueChanges().stream()
                .filter(change -> change.technique() == ScoreTechniqueChange.UP_BOW
                        && change.placement() == ScoreTechniqueChange.BowPlacement.BELOW).toList();
        if (techniques.isEmpty() && fortes.isEmpty() && lowerBows.isEmpty()) return score;
        var retained = score.rests().stream().filter(rest -> !owned(
                rest, score.measures(), techniques, gray, raw, width, height)
                && !ownedByForteOrLowerBow(rest, score, fortes, lowerBows, gray, raw, width, height)).toList();
        return retained.size() == score.rests().size() ? score
                : removeRestAliases(score, retained, gray, width, height);
    }

    private static boolean ownedByForteOrLowerBow(ScoreRestEvent rest, ScorePageInterpretation score,
            List<ScoreDynamicChange> fortes, List<ScoreTechniqueChange> lowerBows, byte[] gray, byte[] raw, int width, int height) {
        if (rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.durationBeats() != .5
                || rest.measureIndex() < 0 || rest.measureIndex() >= score.measures().size()
                || !Float.isFinite(rest.pageY()) || !Float.isFinite(rest.pageHeight())
                || rest.pageHeight() <= 0) return false;
        var bar = score.measures().get(rest.measureIndex());
        float barWidth = (bar.right() - bar.left()) * width;
        float position = rest.positionInMeasure();
        int x = Math.round(bar.left() * width + position * barWidth), y = Math.round(rest.pageY() * height);
        var bows = lowerBows.stream().filter(change ->
                change.measureIndex() == rest.measureIndex() && change.staffIndex() == rest.staffIndex()
                        && change.staffCount() == rest.staffCount()
                        && Math.abs(position - change.positionInMeasure()) * barWidth < 10).toList();
        boolean nearbyForte = fortes.stream().anyMatch(change ->
                change.measureIndex() == rest.measureIndex() && change.staffIndex() == rest.staffIndex()
                        && change.staffCount() == rest.staffCount()
                        && Math.abs(position - change.positionInMeasure()) * barWidth < 24);
        if (bows.isEmpty() && !nearbyForte) return false;
        var lane = score.notes().stream().filter(note -> note.kind() == ScoreNoteEvent.Kind.PITCHED
                && note.measureIndex() == rest.measureIndex() && note.staffIndex() == rest.staffIndex()
                && note.staffCount() == rest.staffCount()).toList();
        var nearest = lane.stream().min(java.util.Comparator.comparingDouble(
                note -> Math.abs(note.positionInMeasure() - position))).orElse(null);
        if (nearest == null) return false;
        float gap = localGap(nearest, lane, height);
        if (!(gap >= 9 && gap <= 28)) return false;
        if (nearbyForte && coversForte(gray, width, height, x, y, gap)
                && (gray == raw || coversForte(raw, width, height, x, y, gap))) return true;
        for (var bow : bows) {
            boolean lowerVoice = lane.stream().anyMatch(note ->
                    ScoreTechniqueChange.attackOf(note).equals(bow.attack()) && note.stemDirection() == -1
                            && Math.abs(position - note.positionInMeasure()) * barWidth < gap * .35f
                            && y - note.pageY() * height >= gap * 3.3f && y - note.pageY() * height <= gap * 5.2f);
            if (!lowerVoice) continue;
            int tip = y + Math.round(rest.pageHeight() * height * .35f);
            if (NoteArticulationDetector.upBowAtHead(gray, width, height, x - 2, tip - 1, x + 2, tip + 1, gap)
                    && (gray == raw || NoteArticulationDetector.upBowAtHead(
                    raw, width, height, x - 2, tip - 1, x + 2, tip + 1, gap))) return true;
        }
        return false;
    }

    private static boolean coversForte(byte[] ink, int width, int height, int x, int y, float gap) {
        int span = Math.round(2.8f * gap);
        int left = x - span, right = x + span, top = y - span, bottom = y + span;
        if (left < 0 || top < 0 || right >= width || bottom >= height) return false;
        for (var glyph : RawNumeralComponents.captureLongWindow(
                ink, width, height, left, top, right, bottom, 155).components()) {
            if (x < glyph.left || x > glyph.right || y < glyph.top || y > glyph.bottom
                    || glyph.left <= left || glyph.right >= right || glyph.top <= top || glyph.bottom >= bottom)
                continue;
            int w = glyph.right - glyph.left + 1, h = glyph.bottom - glyph.top + 1;
            if (w > 3f * gap || h > 3.8f * gap) continue;
            byte[] mask = new byte[w * h];
            for (int i = 0; i < glyph.size(); i++) {
                int pixel = glyph.pixel(i);
                mask[(pixel / width - glyph.top) * w + pixel % width - glyph.left] = 1;
            }
            if (ForteInkShape.matches(mask, w, 0, w - 1, 0, h - 1, Math.min(gap, w * .48f))) return true;
        }
        return false;
    }

    /** Remove a proved alias only when the original rest sum explains the saved rhythm hint. */
    private static ScorePageInterpretation removeRestAliases(ScorePageInterpretation score,
            List<ScoreRestEvent> retained, byte[] gray, int width, int height) {
        record Lane(int measure, int staff, int count) {}
        var dropped = new java.util.HashSet<>(score.rests());
        dropped.removeAll(retained);
        var affected = new java.util.HashSet<Lane>();
        for (var rest : dropped) affected.add(new Lane(rest.measureIndex(), rest.staffIndex(), rest.staffCount()));
        var byLane = new java.util.HashMap<Lane, List<ScoreRestEvent>>();
        for (var rest : score.rests()) {
            var lane = new Lane(rest.measureIndex(), rest.staffIndex(), rest.staffCount());
            if (affected.contains(lane)) byLane.computeIfAbsent(lane, unused -> new java.util.ArrayList<>()).add(rest);
        }
        var corrected = new java.util.ArrayList<>(score.notes());
        var changed = new java.util.HashSet<Integer>();
        for (int i = 0; i < corrected.size(); i++) {
            var note = score.notes().get(i);
            var lane = new Lane(note.measureIndex(), note.staffIndex(), note.staffCount());
            var rests = byLane.get(lane);
            if (rests == null || note.stemDirection() == 0
                    || note.leadingRestBeats() == 0 && note.followingRestBeats() == 0) continue;
            var local = score.notes().stream().filter(n -> n.measureIndex() == lane.measure()
                    && n.staffIndex() == lane.staff() && n.staffCount() == lane.count()).toList();
            float gap = localGap(note, local, height);
            if (gap == 0) continue;
            float pos = note.positionInMeasure();
            float middle = note.pageY() * height + gap * (note.staffStep() * .5f - 2);
            float next = 1.01f;
            boolean first = true;
            for (var other : local) {
                float x = other.positionInMeasure();
                if (x > pos + .018f) next = Math.min(next, x);
                else if (x < pos - .018f) first = false;
            }
            var bar = score.measures().get(lane.measure());
            double priorSum = 0, priorAliases = 0, afterSum = 0, afterAliases = 0;
            for (var rest : rests) {
                boolean earlier = first && rest.positionInMeasure() < pos;
                boolean later = rest.positionInMeasure() > pos && rest.positionInMeasure() < next;
                if (!earlier && !later) continue;
                boolean voice = WrittenRestAttackOwnership.restSharesStemVoice(
                        rest.pageY() * height, middle, gap, -note.stemDirection());
                if (!voice && !(later && BeamedRestVoice.owns(rest, note, local, bar, gray, width, height, gap)))
                    continue;
                if (!WrittenRestAttackOwnership.restIsSeparateAttack(rest, note, local, bar,
                        gray, width, height, gap)) continue;
                if (earlier) {
                    priorSum += rest.durationBeats();
                    if (dropped.contains(rest)) priorAliases += rest.durationBeats();
                } else {
                    afterSum += rest.durationBeats();
                    if (dropped.contains(rest)) afterAliases += rest.durationBeats();
                }
            }
            var replacement = note;
            if (priorAliases > 0 && Math.abs(priorSum - note.leadingRestBeats()) < .00001)
                replacement = replacement.withLeadingRest((float) (priorSum - priorAliases));
            if (afterAliases > 0 && Math.abs(afterSum - note.followingRestBeats()) < .00001)
                replacement = replacement.withFollowingRest((float) (afterSum - afterAliases));
            if (replacement != note) {
                corrected.set(i, replacement);
                changed.add(i);
            }
        }
        var without = score.withRests(retained);
        if (changed.isEmpty()) return without;
        return without.withNotes(corrected, java.util.stream.IntStream.range(0, corrected.size()).boxed().toList())
                .withClockContextSource(without.clockContextSource().withoutNoteObservations(changed));
    }

    private static float localGap(ScoreNoteEvent note, List<ScoreNoteEvent> lane, int height) {
        var nearby = new java.util.ArrayList<Float>();
        for (var other : lane) {
            int delta = other.staffStep() - note.staffStep();
            if (Math.abs(delta) < 2 || other.clefBottomDiatonic() != note.clefBottomDiatonic()) continue;
            float gap = 2 * height * (note.pageY() - other.pageY()) / delta;
            if (gap >= 7 && gap <= 38) nearby.add(gap);
        }
        if (nearby.size() < 2) return 0;
        java.util.Collections.sort(nearby);
        return nearby.get(nearby.size() / 2);
    }

    private static boolean owned(
            ScoreRestEvent rest, List<MeasureRegion> measures, List<PlayingTechniqueDetector.Word> words,
            byte[] gray, byte[] raw, int width, int height) {
        if (rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.durationBeats() != .5
                || rest.measureIndex() < 0 || rest.measureIndex() >= measures.size()
                || !Float.isFinite(rest.pageHeight()) || rest.pageHeight() <= 0) return false;
        var bar = measures.get(rest.measureIndex());
        float x = bar.left() + rest.positionInMeasure() * (bar.right() - bar.left());
        float y = rest.pageY(), half = rest.pageHeight() * .5f;
        for (var word : words) {
            if (!(x > word.left() && x < word.right()
                    && y - half >= word.top() && y + half <= word.bottom())) continue;
            int letters = (int) word.text().codePoints().filter(Character::isLetter).count();
            int left = Math.round(word.left() * width) - 1, right = Math.round(word.right() * width) + 1;
            int top = Math.round(word.top() * height) - 1, bottom = Math.round(word.bottom() * height) + 1;
            if (left < 0 || top < 0 || right >= width || bottom >= height || top >= bottom || left >= right)
                continue;
            if (letterBodies(gray, width, height, left, top, right, bottom, x * width, y * height, letters)
                    && (raw == gray || letterBodies(raw, width, height, left, top, right, bottom,
                            x * width, y * height, letters))) return true;
        }
        return false;
    }

    private static boolean letterBodies(byte[] ink, int width, int height, int left, int top,
            int right, int bottom, float x, float y, int letters) {
        int textHeight = bottom - top + 1;
        var components = RawNumeralComponents.capture(
                ink, width, height, left, top, right, bottom, () -> {}, () -> {}).components();
        int count = 0;
        boolean onLetter = false;
        for (var body : components) {
            int h = body.bottom - body.top + 1, w = body.right - body.left + 1;
            if (body.left <= left || body.top <= top || body.right >= right || body.bottom >= bottom
                    || h < Math.max(5, textHeight * .22f) || h > textHeight * .84f
                    || w < 3 || w > textHeight * .70f || body.size() < 12) continue;
            count++;
            onLetter |= x >= body.left && x <= body.right && y >= body.top && y <= body.bottom;
        }
        // A separate nearby rest adds another body and cannot borrow the OCR word's rectangle.
        return count == letters && onLetter;
    }
}
