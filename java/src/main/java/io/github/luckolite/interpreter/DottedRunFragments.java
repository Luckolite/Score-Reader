// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;

/** Resolve false attacks on short down-stem hooks, broad rails and flagged rests. */
final class DottedRunFragments {
    private DottedRunFragments() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] labels, byte[] gray, byte[] raw,
            int width, int height) {
        if (labels == null || gray == null || raw == null || gray == raw || width < 1 || height < 1
                || labels.length != (long) width * height || gray.length != labels.length || raw.length != labels.length)
            return score;
        var notes = score.notes();
        var lanes = new HashMap<Integer, ArrayList<Integer>>();
        for (var n : notes)
            if (n.staffCount() == 2 && n.staffIndex() == 0 && n.augmentationDots() == 2 && n.beamCount() == 1
                    && n.positionInMeasure() < .1 && n.measureIndex() >= 0 && n.measureIndex() < score.measures().size())
                lanes.put(n.measureIndex(), new ArrayList<>());
        if (lanes.isEmpty()) return score;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            var lane = lanes.get(n.measureIndex());
            if (lane != null && n.staffIndex() == 0) lane.add(i);
        }
        var owners = new BitSet();
        for (var group : score.clockContextSource().voiceGroups())
            for (int i : group.noteIndices()) owners.set(i);
        var drop = new BitSet();
        var hooks = new BitSet();
        var rests = new ArrayList<>(score.rests());
        for (var entry : lanes.entrySet()) {
            var lane = entry.getValue();
            lane.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            int start = 0;
            while (start < lane.size() && notes.get(lane.get(start)).tupletDivisor() != 7) start++;
            if (start < 2 || start + 7 >= lane.size()) continue;
            var pickup = notes.get(lane.get(start - 1));
            boolean repeated = true;
            for (int i = start; i < start + 7; i++) {
                var n = notes.get(lane.get(i));
                if (n.tupletDivisor() != 7 || n.staffStep() != pickup.staffStep()) repeated = false;
            }
            if (!repeated) continue;
            var bar = score.measures().get(entry.getKey());
            float gap = (bar.bottom() - bar.top()) * height / 20;
            if (!(gap >= 12 && gap <= 32 && bar.right() > bar.left())) continue;
            var ink = new Ink(labels, gray, raw, width, gap);
            // The interior of a long tie sometimes receives scattered head
            // labels. Require an empty centre in the original and a small
            // mask between two real, matching pitches on the bass staff.
            for (int i = 0; i < notes.size(); i++) {
                var n = notes.get(i);
                if (n.measureIndex() != entry.getKey() || n.staffIndex() != 1 || n.staffCount() != 2
                        || owners.get(i) || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.stemDirection() != 0
                        || n.beamCount() != 0 || n.unbeamedDurationBeats() != 1 || n.tupletDivisor() != 1
                        || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.articulations() != 0
                        || n.tiedFromPrevious() || n.crossStaffBeam() || n.augmentationDots() != 0
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0) continue;
                int x = column(n, bar, width), y = Math.round(n.pageY() * height);
                if (x < gap || x + gap >= width || y < gap || y + gap >= height) continue;
                int dark = 0, head = 0;
                int r = Math.round(gap * .35f);
                for (int yy = y - r; yy <= y + r; yy++)
                    for (int xx = x - r; xx <= x + r; xx++) {
                        int at = yy * width + xx;
                        if ((raw[at] & 255) < 155) dark++;
                        if (labels[at] == OmrMeasurePostProcessor.NOTEHEAD) head++;
                    }
                if (dark > .07 * gap * gap || head > .15 * gap * gap) continue;
                int sides = 0;
                for (var other : notes) {
                    if (other.staffIndex() != 1 || other.measureIndex() != n.measureIndex()
                            || other.staffStep() <= n.staffStep() || other.kind() != ScoreNoteEvent.Kind.PITCHED) continue;
                    float dx = (column(other, bar, width) - x) / gap;
                    if (Math.abs(dx) > 10 || Math.abs(dx) < .5) continue;
                    int step = other.staffStep() - n.staffStep();
                    if (step > 12) continue;
                    int bit = 1 << (step - 1);
                    sides |= dx < 0 ? bit : bit << 12;
                }
                if ((sides & (sides >>> 12)) != 0) drop.set(i);
            }
            for (int i = 1; i + 1 < lane.size(); i++) {
                int index = lane.get(i);
                var n = notes.get(index);
                var next = notes.get(lane.get(i + 1));
                int x = column(n, bar, width), y = Math.round(n.pageY() * height);
                if (x < 4 * gap || x + 5 * gap >= width || y < 4 * gap || y + 6 * gap >= height) continue;
                // A continuous beam or an empty part of a slur can receive
                // a partial head mask opposite a full attack on the same stem.
                if (i >= start + 7 && !owners.get(index) && n.staffCount() == 2 && n.stemDirection() >= 0
                        && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                        && n.beamCount() >= 2 && n.tupletDivisor() == 1 && !n.crossStaffBeam()
                        && n.augmentationDots() == 0 && !n.tiedFromPrevious() && n.articulations() == 0
                        && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0) {
                    var prior = notes.get(lane.get(i - 1));
                    var anchor = Math.abs(column(prior, bar, width) - x) <= .25f * gap ? prior : next;
                    int xx = column(anchor, bar, width), yy = Math.round(anchor.pageY() * height);
                    if (Math.abs(xx - x) <= .25f * gap && anchor.beamCount() > 0 && anchor.stemDirection() < 0
                            && Math.abs(yy - y) > 2 * gap && Math.abs(yy - y) < 6 * gap
                            && yy > gap && yy + gap < height && ink.falseStack(x, y, xx, yy)) drop.set(index);
                }
                if (eligible(n) && !owners.get(index)) {
                    float dx = (column(next, bar, width) - x) / gap, dy = (y - next.pageY() * height) / gap;
                    if (i == start - 2 && dx > .7 && dx < 1.2 && dy > 1.35 && dy < 2
                            && pickup.beamCount() == 2 && !owners.get(lane.get(i + 1))
                            && notes.get(lane.get(i - 1)).augmentationDots() == 2 && ink.hooks(x, y)) {
                        drop.set(index);
                        hooks.set(lane.get(i + 1));
                    }
                    if (i >= start + 7 && dx < .2 && dy > 2 && dy < 4 && next.beamCount() >= 2
                            && ink.rail(x, y)) drop.set(index);
                }
                if (i < start + 7 || n.beamCount() < 1 || n.stemDirection() >= 0) continue;
                // Allow either an empty gap or a weak head mask on the top flag of a rest.
                int end = i + 1;
                if (column(next, bar, width) - x < 2 * gap && eligible(next)
                        && !owners.get(lane.get(end)) && end + 1 < lane.size()) end++;
                var after = notes.get(lane.get(end));
                float span = column(after, bar, width) - x;
                if (span < 2.75 * gap || span > 3.5 * gap || Math.abs(after.staffStep() - n.staffStep()) > 1)
                    continue;
                int rx = Math.round(x + span * .43f), ry = Math.round(y + 2 * gap);
                if (end == i + 2 && (Math.abs(column(next, bar, width) - rx) > .3 * gap
                        || Math.abs(next.pageY() * height - ry) > .4 * gap)) continue;
                if (!ink.flaggedRest(rx, ry)) continue;
                if (end == i + 2) drop.set(lane.get(i + 1));
                if (rests.stream().noneMatch(r -> r.measureIndex() == n.measureIndex() && r.staffIndex() == 0
                        && r.positionInMeasure() > n.positionInMeasure() && r.positionInMeasure() < after.positionInMeasure()))
                    rests.add(new ScoreRestEvent(n.measureIndex(), (rx / (float) width - bar.left()) / (bar.right() - bar.left()),
                            (ry + 1.15f * gap) / height, 2.8f * gap / height, 0, 2, .125));
            }
        }
        if (drop.isEmpty() && rests.size() == score.rests().size()) return score;
        var kept = new ArrayList<ScoreNoteEvent>();
        var source = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) if (!drop.get(i)) {
            kept.add(hooks.get(i) ? notes.get(i).withBeamCount(3) : notes.get(i));
            source.add(i);
        }
        var result = score.withNotes(kept, source);
        if (rests.size() != score.rests().size()) {
            // Append only, since rest owners are indexed in the source context.
            result = result.withRests(rests);
        }
        return result.withClockContextSource(score.clockContextSource().withoutUnownedNotes(drop).withRestCount(rests.size()));
    }

    private static boolean eligible(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.beamCount() == 2 && n.stemDirection() <= 0 && n.tupletDivisor() == 1
                && !n.crossStaffBeam() && n.augmentationDots() == 0 && !n.tiedFromPrevious()
                && n.articulations() == 0 && n.followingRestBeats() == 0 && n.leadingRestBeats() == 0;
    }

    private static int column(ScoreNoteEvent n, MeasureRegion bar, int width) {
        return Math.round(width * (bar.left() + n.positionInMeasure() * (bar.right() - bar.left())));
    }

    private record Ink(byte[] mask, byte[] gray, byte[] raw, int width, float gap) {
        boolean falseStack(int x, int y, int anchorX, int anchorY) {
            int r = Math.round(gap * .42f);
            int weak = 0, strong = 0, dark = 0;
            for (int j = -r; j <= r; j++)
                for (int i = -r; i <= r; i++) {
                    int p = (y + j) * width + x + i;
                    if (mask[p] == OmrMeasurePostProcessor.NOTEHEAD) weak++;
                    if (mask[(anchorY + j) * width + anchorX + i] == OmrMeasurePostProcessor.NOTEHEAD) strong++;
                    if ((raw[p] & 255) < 155) dark++;
                }
            int area = (2 * r + 1) * (2 * r + 1);
            if (weak > .6 * area || strong < .79 * area) return false;
            if (y < anchorY) return dark < .09 * area;
            int depth = 0, half = Math.round(gap);
            for (int row = y - r; row <= y + r; row++) {
                int ink = 0;
                for (int col = x - half; col <= x + half; col++) {
                    int p = row * width + col;
                    if ((raw[p] & 255) < 165 && (gray[p] & 255) < 165) ink++;
                }
                if (ink >= 1.94 * half) {
                    if (++depth >= .55f * gap) return true;
                } else depth = 0;
            }
            return false;
        }

        private boolean dark(int x, int y) {
            int p = y * width + x;
            return (gray[p] & 255) < 155 && (raw[p] & 255) < 180;
        }

        private int area(int x, int y, byte type, float top, float bottom) {
            int count = 0;
            for (int j = Math.round(top * gap); j <= bottom * gap; j++)
                for (int i = Math.round(-gap / 2); i <= gap / 2; i++)
                    if (mask[(y + j) * width + x + i] == type) count++;
            return count;
        }

        private boolean hooks(int x, int y) {
            if (area(x, y, OmrMeasurePostProcessor.NOTEHEAD, -.5f, .5f) > .65 * gap * gap
                    || area(x, y, OmrMeasurePostProcessor.SYMBOL, 0, 2.2f) < .75 * gap * gap) return false;
            int hits = 0;
            for (int j = 0; j < 1.15 * gap; j++)
                if (dark(x, y + j) && !dark(x + Math.round(.8f * gap), y + j)
                        && !dark(x - Math.round(.85f * gap), y + j)) hits++;
            if (hits < .75 * gap) return false;
            for (int i = 0; i < 2.2 * gap; i++)
                if (!dark(x - i, y + Math.round(1.8f * gap - .2f * i))) return false;
            return true;
        }

        private boolean rail(int x, int y) {
            if (area(x, y, OmrMeasurePostProcessor.NOTEHEAD, -.5f, .5f) > .25 * gap * gap
                    || area(x, y, OmrMeasurePostProcessor.SYMBOL, 0, 2) < gap * gap) return false;
            int hits = 0;
            for (int j = 0; j < 2 * gap; j++) {
                int i = Math.round(-gap);
                while (i <= gap && dark(x + i, y + j)) i++;
                if (i > gap) hits++;
            }
            return hits > 1.5 * gap;
        }

        private boolean flaggedRest(int x, int y) {
            if (area(x, y, OmrMeasurePostProcessor.STEM_OR_REST, 0, 2.2f) < .85 * gap * gap
                    || area(x, y, OmrMeasurePostProcessor.NOTEHEAD, -.5f, .5f) > .25 * gap * gap) return false;
            for (int i = 0; i < 3; i++) {
                int cx = x - Math.round(.21f * gap * i), cy = y + Math.round((.24f + .79f * i) * gap);
                if (!dark(cx, cy) || !dark(cx + Math.round(.48f * gap), cy)) return false;
            }
            return !dark(x - Math.round(.4f * gap), y + Math.round(.6f * gap))
                    && !dark(x - Math.round(.1f * gap), y + Math.round(1.4f * gap));
        }
    }
}
