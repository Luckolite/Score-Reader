// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** In old engravings the two turns of a quarter rest can each be labelled as a small head. */
final class RepeatedQuarterRestTurns {
    private RepeatedQuarterRestTurns() {}

    record Turn(int index, ScoreNoteEvent note, float x, float y, float gap) {}
    record Pair(Turn lower, Turn upper, ScoreRestEvent rest) {}

    static boolean possible(ScoreNoteEvent note, int area, float gap, boolean carried) {
        return (note.staffStep() == 3 || note.staffStep() == 5)
                && gap >= 8 && gap <= 64 && area <= .45f * gap * gap
                && note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && note.stemDirection() == 0 && !note.crossStaffBeam() && !note.tiedFromPrevious()
                && note.boundaryTies() == 0
                && (carried || note.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY)
                && note.augmentationDots() == 0 && note.articulations() == 0 && note.tupletDivisor() == 1;
    }

    static List<Pair> find(List<Turn> turns, List<ScoreRestEvent> rests,
            byte[] gray, byte[] raw, int width, int height) {
        if (turns.size() < 4 || turns.size() > 128 || gray == null || raw == null || gray.length != (long) width * height
                || raw.length != gray.length) return List.of();
        var pairs = new ArrayList<Pair>();
        for (var lower : turns) {
            var note = lower.note();
            if (note.staffStep() != 3) continue;
            float gap = lower.gap();
            for (var upper : turns) {
                var other = upper.note();
                if (other.staffStep() != 5 || other.measureIndex() != note.measureIndex()
                        || other.staffIndex() != note.staffIndex() || other.staffCount() != note.staffCount()) continue;
                float dx = upper.x() - lower.x(), dy = lower.y() - upper.y();
                if (dx < .2f * gap || dx > .6f * gap || dy < .7f * gap || dy > 1.2f * gap) continue;
                float x = (lower.x() + upper.x()) / 2, y = (lower.y() + upper.y()) / 2;
                float position = (note.positionInMeasure() + other.positionInMeasure()) / 2;
                if (!body(raw, width, height, x, y, gap) || !body(gray, width, height, x, y, gap)) continue;
                if (rests.stream().anyMatch(rest -> rest.measureIndex() == note.measureIndex()
                        && rest.staffIndex() == note.staffIndex() && (rest.isFullMeasure()
                        || Math.abs(rest.positionInMeasure() - position) < .04f))) continue;
                pairs.add(new Pair(lower, upper, new ScoreRestEvent(note.measureIndex(), position,
                        y / height, 1.5f * gap / height, note.staffIndex(), note.staffCount(), 1)));
                break;
            }
        }
        // Independent repetitions in different measures on the same staff.
        return pairs.stream().filter(p -> pairs.stream().anyMatch(q ->
                q.rest().measureIndex() != p.rest().measureIndex()
                        && q.rest().staffIndex() == p.rest().staffIndex()
                        && Math.abs(q.lower().y() - p.lower().y()) <= .5f * p.lower().gap()
                        && Math.abs(q.lower().x() - p.lower().x()) >= 2 * p.lower().gap())).toList();
    }

    private static boolean body(byte[] raster, int w, int h, float x, float y, float gap) {
        int cx = Math.round(x), cy = Math.round(y), radius = Math.round(.91f * gap);
        int extent = Math.round(1.65f * gap);
        if (cx < radius || cx + radius >= w || cy < extent || cy + extent >= h) return false;
        int dark = 255, light = 0;
        for (int dy = -radius; dy <= radius; dy++)
            for (int dx = -radius; dx <= radius; dx++) {
                int value = raster[(cy + dy) * w + cx + dx] & 255;
                dark = Math.min(dark, value);
                light = Math.max(light, value);
            }
        if (light - dark < 55) return false;
        int threshold = (dark + light) / 2;
        int top = 0, bottom = 0, above = 0, below = 0, side = 0, topX = 0, bottomX = 0;
        // Skip rule crossings. A note stem or accidental continues beyond the short paired turns.
        for (int dy = -extent; dy <= extent; dy++) {
            float offset = Math.abs(dy) / gap;
            if (offset < .19f || Math.abs(offset - 1) < .25f) continue;
            for (int dx = -radius; dx <= radius; dx++) {
                if ((raster[(cy + dy) * w + cx + dx] & 255) > threshold) continue;
                if (offset > 1) {
                    if (dy < 0) above++; else below++;
                    break;
                } else if (Math.abs(dx) > .61f * gap) side++;
                else if (dy < 0) { top++; topX += dx; }
                else { bottom++; bottomX += dx; }
            }
        }
        float area = gap * gap;
        return above < .18f * gap && below < .18f * gap && side < .025f * area
                && top > .12f * area && bottom > .12f * area && top < .43f * area && bottom < .43f * area
                && topX / (float) top - bottomX / (float) bottom > .14f * gap;
    }
}
