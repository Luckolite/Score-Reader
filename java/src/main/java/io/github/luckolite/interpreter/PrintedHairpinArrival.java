// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;

/** A printed level immediately following a proved wedge supplies its semantic arrival column. */
final class PrintedHairpinArrival {
    private PrintedHairpinArrival() {}

    record Level(
            PlayingTechniqueDetector.Word word,
            PlayingTechniqueDetector.Staff owner,
            int measure,
            float position,
            boolean actualColumn) {}

    record Point(int measure, float position) {}

    record Arrival(Optional<Point> column, boolean observed) {}

    /** A shared level displaced to the left by the closing tip still belongs to
     * the next simultaneous attack. Do not move an already bound mark. */
    static void bindSharedArrivals(List<ScoreDynamicChange> changes, List<Level> levels,
            List<MeasureRegion> bars, List<ScoreNoteEvent> notes, int width) {
        if (levels.isEmpty() || changes.size() < 2) return;
        for (var mark : levels) {
            var staff = mark.owner();
            var word = mark.word();
            if (mark.actualColumn() || staff.count() != 2 || staff.index() != 0
                    || !word.text().equals("p") && !word.text().equals("f")) continue;
            int m = mark.measure();
            float pos = mark.position(), gap = staff.gap();
            var bar = bars.get(m);
            float scale = (bar.right() - bar.left()) * width;
            if (!(gap >= 4 && scale > gap * 5)) continue;
            var old = new ScoreDynamicChange(m, pos, 0, 2, m, pos,
                    ScoreDynamicsDetector.level(word.text()), 0, true);
            int index = changes.indexOf(old);
            if (index < 0) continue;
            int closing = 0;
            for (var wedge : changes)
                if (wedge.endMeasureIndex() == m && wedge.sharedStaffs() && wedge.staffCount() == 2
                        && wedge.direction() == (word.text().equals("p") ? -1 : 1)
                        && wedge.endPosition() <= pos && (pos - wedge.endPosition()) * scale < 2 * gap)
                    closing++;
            if (closing != 1) continue;
            float upper = Float.NaN, lower = Float.NaN;
            boolean ambiguous = false;
            for (var n : notes) {
                if (n.measureIndex() != m) continue;
                float p = n.positionInMeasure(), dx = (p - pos) * scale;
                if (dx < 0 || dx > 3.5f * gap) continue;
                if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                        || n.tiedFromPrevious() || ScoreNoteTiming.grace(n) || dx < gap) {
                    ambiguous = true;
                    break;
                }
                if (n.staffIndex() == 0) {
                    if (Float.isFinite(upper) && upper != p) ambiguous = true;
                    upper = p;
                } else if (n.staffIndex() == 1) {
                    if (Float.isFinite(lower) && lower != p) ambiguous = true;
                    lower = p;
                }
            }
            if (ambiguous || !(Math.abs(upper - lower) * scale <= .2f * gap)
                    || (bar.left() - word.right()) * width + upper * scale > gap * 1.35f) continue;
            float target = upper;
            if (changes.stream().anyMatch(c -> c.direction() == 0 && c.measureIndex() == m
                    && c.positionInMeasure() > pos && c.positionInMeasure() <= target)) continue;
            changes.set(index, new ScoreDynamicChange(m, target, 0, 2, m, target,
                    old.decibels(), 0, true));
        }
    }


    static Arrival resolve(
            List<Level> levels,
            PlayingTechniqueDetector.Staff owner,
            float right,
            int endMeasure,
            float endPosition,
            List<MeasureRegion> measures,
            int width,
            int height, int direction) {
        if (levels == null
                || owner == null
                || measures == null
                || width < 1
                || height < 1
                || !Float.isFinite(right + owner.gap() + owner.top() + owner.bottom() + endPosition)
                || owner.gap() < 3
                || owner.bottom() <= owner.top()
                || endMeasure < 0
                || endMeasure >= measures.size()) return new Arrival(Optional.empty(), false);
        // A pointed closing tip well inside its bar cannot borrow the next bar’s level.
        boolean nearDivider = measures.get(endMeasure).right() * width - right <= owner.gap() * 1.2f;
        Level first = null;
        float firstLeft = Float.POSITIVE_INFINITY;
        boolean ambiguous = false;
        boolean observed = false, overlapping = false;
        for (var level : levels) {
            if (level == null
                    || level.word == null
                    || level.owner == null
                    || !Float.isFinite(level.owner.top() + level.owner.bottom() + level.owner.gap())
                    || level.owner.index() != owner.index()
                    || level.owner.count() != owner.count()
                    || Math.abs(
                                    (level.owner.top()
                                                    + level.owner.bottom()
                                                    - owner.top()
                                                    - owner.bottom())
                                            * .5f)
                            > owner.gap() * 1.5f
                    || level.measure < endMeasure
                    || level.measure > endMeasure + 1
                    || direction < 0 && level.measure > endMeasure && !nearDivider
                    || level.measure >= measures.size()
                    || level.position < 0
                    || level.position > 1
                    || level.measure == endMeasure && level.position < endPosition) continue;
            var word = level.word;
            var region = measures.get(level.measure);
            float left = word.left() * width,
                    centerY = (owner.top() + owner.bottom()) * .5f / height;
            if (!Float.isFinite(left + word.right() + word.top() + word.bottom() + level.position)
                    || word.right() <= word.left()
                    || word.bottom() <= word.top()
                    || centerY < region.top()
                    || centerY > region.bottom()
                    || word.right() * width < right
                    || left - right > owner.gap() * 4
                    || (region.left() + level.position * (region.right() - region.left())) * width
                            < right) continue;
            observed = true;
            if (left < right - owner.gap() * .35f) {
                overlapping = true;
                continue;
            }
            if (left < firstLeft) {
                first = level;
                firstLeft = left;
                ambiguous = false;
            } else if (left == firstLeft
                    && first != null
                    && (first.measure != level.measure || first.position != level.position))
                ambiguous = true;
        }
        // A level already assigned to the next bar's opening supplies a written clock
        // when the open jaws reach the divider, even if the glyph misses the first head.
        boolean openingLevel = first != null && direction > 0 && nearDivider
                && first.measure == endMeasure + 1 && first.position == 0;
        return new Arrival(
                first == null || ambiguous || overlapping || !(first.actualColumn || openingLevel)
                        ? Optional.empty()
                        : Optional.of(new Point(first.measure, first.position)),
                observed);
    }
}
