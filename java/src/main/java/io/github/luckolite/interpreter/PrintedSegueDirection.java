// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Keeps a printed segue beside an independently owned up-bow on its final attack. */
final class PrintedSegueDirection {
    private PrintedSegueDirection() {}

    static ScorePageInterpretation retain(
            ScorePageInterpretation score, List<PlayingTechniqueDetector.Word> words,
            byte[] source, byte[] prepared, int width, int height, int page, float openingBeats) {
        if (source == null || prepared == null || source == prepared
                || source.length != (long) width * height || prepared.length != source.length) return score;
        var bows = ScoreTechniqueChange.bowMap(score.techniqueChanges());
        var events = new ArrayList<>(score.expressiveEvents());
        boolean changed = false;
        for (var word : words) {
            String literal = word.text().strip().toLowerCase(Locale.ROOT);
            if (!literal.equals("segue") && !literal.equals("ysegue") && !literal.equals("vsegue")) continue;
            ScoreNoteEvent owner = null;
            int textLeft = -1;
            for (var note : score.notes()) {
                if (note.staffCount() != 1 || note.crossStaffBeam() || note.tiedFromPrevious()
                        || (note.articulations() & NoteOrnament.GRACE) != 0
                        || bows.getOrDefault(ScoreTechniqueChange.attackOf(note), -1) != ScoreTechniqueChange.UP_BOW)
                    continue;
                var region = score.measures().get(note.measureIndex());
                float gap = (region.bottom() - region.top()) * height / 8.2f;
                float x = (region.left() + note.positionInMeasure() * (region.right() - region.left())) * width;
                float y = note.pageY() * height;
                if (gap < 10 || gap > 24 || word.right() * width - x < gap * 5
                        || word.right() * width - x > gap * 8.5f
                        || word.left() * width - x < -1.7f * gap || word.left() * width - x > 1.4f * gap
                        || y - word.top() * height < 1.4f * gap || y - word.top() * height > 4.0f * gap
                        || y - word.bottom() * height < -gap * (literal.equals("segue") ? .15f : .65f) || y - word.bottom() * height > gap * 1.55f
                        || !bow(source, width, height, x, y, gap) || !bow(prepared, width, height, x, y, gap))
                    continue;
                int a = letters(source, width, height, word, x, y, gap);
                int b = letters(prepared, width, height, word, x, y, gap);
                if (a < 0 || b < 0 || Math.abs(a - b) > 1) continue;
                if (owner != null) {
                    owner = null;
                    break;
                }
                owner = note;
                textLeft = a;
            }
            if (owner == null) continue;
            var binding = ExpressionColumns.target(owner.measureIndex(), owner.staffIndex(), owner.staffCount(),
                    owner.positionInMeasure(), false);
            var candidate = new ScoreExpressiveEvent("printed-bow-segue:" + binding,
                    ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION, Optional.empty(), Optional.empty(),
                    ScoreExpressiveEvent.Scope.UNRESOLVED, owner.staffIndex(), owner.staffCount(),
                    Optional.of(binding), ScoreExpressiveEvent.Strength.UNSPECIFIED, "",
                    List.of(new ScoreExpressiveEvent.Evidence("printed-expression-word", Math.max(0, page),
                            textLeft / (float) width, owner.staffIndex(), owner.staffCount(), "segue")));
            var resolved = ScoreExpressionDetector.resolve(
                    score.withExpressiveEvents(List.of(candidate)).withClockContextSource(score.clockContextSource()),
                    openingBeats).expressiveEvents().get(0);
            if (resolved.start().isEmpty() || events.contains(resolved)) continue;
            int bar = owner.measureIndex();
            int staff = owner.staffIndex();
            events.removeIf(e -> e.kind() == ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION
                    && e.staffIndex() == staff && ExpressionColumns.measureOf(e).orElse(-1) == bar
                    && e.evidence().stream().anyMatch(value -> value.printedText().equalsIgnoreCase("segue")
                            && Math.abs(value.visualX() - word.left()) * width <= 2.7f
                                    * (score.measures().get(bar).bottom() - score.measures().get(bar).top())
                                    * height / 8.2f));
            events.add(resolved);
            changed = true;
        }
        return changed ? score.withExpressiveEvents(events).withClockContextSource(score.clockContextSource()) : score;
    }

    private static boolean bow(byte[] ink, int width, int height, float x, float y, float gap) {
        return NoteArticulationDetector.upBowAtHead(ink, width, height,
                Math.round(x - .22f * gap), Math.round(y - 1.20f * gap),
                Math.round(x + .22f * gap), Math.round(y - .80f * gap), gap);
    }

    private static int letters(byte[] ink, int width, int height, PlayingTechniqueDetector.Word word,
            float x, float y, float gap) {
        int left = Math.round(x + .75f * gap), right = Math.round(word.right() * width + 2);
        int top = Math.round(word.top() * height - gap * .15f);
        int bottom = Math.round(Math.min(y - gap * .46f, word.bottom() * height + gap * .3f));
        if (left < 0 || right >= width || top < 0 || bottom >= height || top >= bottom) return -1;
        int count = 0, first = Integer.MAX_VALUE, last = -1, descenders = 0;
        for (var glyph : RawNumeralComponents.captureLongWindow(ink, width, height, left, top, right, bottom, 135)
                .components()) {
            int w = glyph.right - glyph.left + 1, h = glyph.bottom - glyph.top + 1;
            if (glyph.size() < gap * gap * .13f) continue;
            if (glyph.left == left || glyph.right == right || glyph.top == top || glyph.bottom == bottom
                    || h < gap * .62f || h > gap * 1.85f || w < gap * .45f || w > gap * 1.9f) return -1;
            if (h >= gap * 1.3f) descenders++;
            first = Math.min(first, glyph.left);
            last = Math.max(last, glyph.right);
            count++;
        }
        return count >= 5 && count <= 6 && descenders == 1 && first - x <= gap * 1.25f
                && last - first >= 4.6f * gap ? first : -1;
    }
}
