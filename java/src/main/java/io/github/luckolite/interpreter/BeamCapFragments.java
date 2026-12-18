// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;

/** Distinguish small fragments on beam ends and numerals from full-sized attacks. */
final class BeamCapFragments {
    private BeamCapFragments() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] labels, byte[] raw, int width, int height) {
        if (raw == null || labels == null || raw.length != (long) width * height || labels.length != raw.length)
            return score;
        var notes = score.notes();
        var drop = new java.util.BitSet();
        var protectedNotes = new java.util.BitSet();
        for (var group : score.clockContextSource().voiceGroups())
            for (int index : group.noteIndices()) protectedNotes.set(index);
        var shortHooks = new java.util.BitSet();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != 2 || n.staffIndex() != 0 || n.measureIndex() < 0
                    || n.measureIndex() >= score.measures().size() || protectedNotes.get(i) || !eligible(n)
                    || n.tiedFromPrevious() || n.augmentationDots() != 0 || n.crossStaffBeam()) continue;
            var bar = score.measures().get(n.measureIndex());
            float gap = (bar.bottom() - bar.top()) * height / 20;
            if (gap < 10 || gap > 36) continue;
            int x = column(n, bar, width), y = Math.round(n.pageY() * height);
            if (x < 5 * gap || x + 5 * gap >= width || y < gap || y + 7 * gap >= height) continue;
            int size = area(labels, width, x, y, gap);
            if (n.positionInMeasure() < .12 && n.beamCount() == 1 && n.stemDirection() == -1
                    && size > gap * gap * .62 && rail(labels, raw, width, x, Math.round(y + 3 * gap), gap, 1)) {
                // Two short, stacked beam hooks can each receive a small head
                // mask. Require the single long beam into a dotted neighbour.
                int upper = -1, lower = -1;
                boolean dotted = false;
                for (int k = 0; k < notes.size(); k++) {
                    var other = notes.get(k);
                    if (other.measureIndex() != n.measureIndex() || other.staffIndex() != 0 || !eligible(other)) continue;
                    int xx = column(other, bar, width), yy = Math.round(other.pageY() * height);
                    if (xx - x > gap * 1.4 && xx - x < gap * 3 && Math.abs(yy - y) < gap
                            && other.beamCount() == 1 && other.augmentationDots() > 0) dotted = true;
                    if (Math.abs(xx - x) > gap * .2 || protectedNotes.get(k) || other.tiedFromPrevious()
                            || other.crossStaffBeam() || other.augmentationDots() != 0 || other.beamCount() != 0
                            || other.stemDirection() > 0 || other.tupletDivisor() != 1
                            || yy - y < 1.55 * gap || yy - y > 3.2 * gap
                            || area(labels, width, xx, yy, gap) > gap * gap * .48) continue;
                    if (Math.abs(yy - y - 2 * gap) < .25 * gap) upper = k;
                    if (Math.abs(yy - y - 3 * gap) < .25 * gap) lower = k;
                }
                if (upper >= 0 && lower >= 0 && dotted) {
                    shortHooks.set(i);
                    drop.set(upper);
                    drop.set(lower);
                }
            }
            if (n.staffStep() < 6) continue;
            if (size < 1 || size > gap * gap * .29f) continue;
            for (int sign : new int[]{-1, 1}) {
                if (!rail(labels, raw, width, x, y, gap, sign)) continue;
                if (size > gap * gap * .22f && !rail(labels, raw, width, x, y, gap, -sign)) continue;
                int count = 0, near = 0;
                int last = -width;
                for (var other : notes) {
                    if (other.measureIndex() != n.measureIndex() || other.staffIndex() != 0 || !eligible(other)) continue;
                    int xx = column(other, bar, width), yy = Math.round(other.pageY() * height);
                    int delta = (xx - x) * sign;
                    if (delta < -.95f * gap || delta > 4 * gap || yy - y < 2 * gap || yy - y > 6.3f * gap
                            || Math.abs(xx - last) < gap * .65f || area(labels, width, xx, yy, gap) < gap * gap * .43f)
                        continue;
                    if (Math.abs(delta) < gap) near++;
                    count++;
                    last = xx;
                }
                if (count >= 3 && near > 0) drop.set(i);
            }
        }
        if (drop.isEmpty()) return score;
        var kept = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) if (!drop.get(i)) {
            kept.add(shortHooks.get(i) ? notes.get(i).withBeamCount(3) : notes.get(i));
            owners.add(i);
        }
        for (int i = shortHooks.nextSetBit(0); i >= 0; i = shortHooks.nextSetBit(i + 1)) {
            int measure = notes.get(i).measureIndex();
            if (protectedNotes.stream().noneMatch(k -> k < notes.size()
                    && notes.get(k).measureIndex() == measure && notes.get(k).staffIndex() == 0))
                restoreEnding(kept, score.measures().get(measure), measure, labels, raw, width, height);
        }
        return score.withNotes(kept, owners).withClockContextSource(score.clockContextSource().withoutUnownedNotes(drop));
    }

    // A tied, free-standing stem followed by a flagged attack must not borrow
    // the next beam. Require the entire two-rail group and both bass anchors.
    private static void restoreEnding(ArrayList<ScoreNoteEvent> notes, MeasureRegion bar, int measure,
            byte[] labels, byte[] raw, int width, int height) {
        var lane = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() == measure && n.staffIndex() == 0) lane.add(i);
        }
        if (lane.size() < 6) return;
        lane.sort(java.util.Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
        var ids = lane.subList(lane.size() - 6, lane.size());
        var a = notes.get(ids.get(0));
        var b = notes.get(ids.get(1));
        var c = notes.get(ids.get(2));
        var end = notes.get(ids.get(5));
        if (!a.tiedFromPrevious() || !c.tiedFromPrevious() || a.stemDirection() != -1
                || a.beamCount() != 1 || b.beamCount() != 1 || c.beamCount() != 2 || end.beamCount() != 2
                || Math.abs((b.positionInMeasure() - a.positionInMeasure())
                        / (c.positionInMeasure() - a.positionInMeasure()) - .667) > .12) return;
        float gap = (bar.bottom() - bar.top()) * height / 20;
        int x = column(c, bar, width), y = Math.round(height * c.pageY());
        int from = column(a, bar, width), to = column(end, bar, width);
        if (from < 1 || x - from < gap * 4 || to - x < gap * 4 || to >= width
                || y < gap || y + 6 * gap >= height) return;
        for (int i = 0; i < 6; i++) {
            var n = notes.get(ids.get(i));
            if (!eligible(n) || n.staffStep() != a.staffStep() || n.crossStaffBeam()
                    || n.stemDirection() > 0 || n.augmentationDots() != 0 || n.tupletDivisor() != 1
                    || n.beamCount() < 1 || n.beamCount() > 2 || n.staffCount() != 2) return;
            if (i > 2 && Math.abs(column(n, bar, width) - x - (i - 2) * (to - x) / 3.) > .4 * gap) return;
        }
        boolean first = false, last = false;
        for (var n : notes) if (n.measureIndex() == measure && n.staffIndex() == 1 && eligible(n)) {
            int xx = column(n, bar, width);
            first |= Math.abs(xx - from) < .45 * gap;
            last |= Math.abs(xx - x) < .45 * gap;
        }
        if (!first || !last || rail(labels, raw, width, from, Math.round(y + 2 * gap), gap, 1)) return;
        int depth = 0, bands = 0;
        int stop = Math.round(to - .65f * gap);
        for (int row = Math.round(y + 1.4f * gap); row < y + 4.7f * gap; row++) {
            int ink = 0;
            for (int j = x; j < stop; j++) {
                int index = row * width + j;
                if ((raw[index] & 255) < 155 && labels[index] == OmrMeasurePostProcessor.SYMBOL) ink++;
            }
            if (ink > .70 * (stop - x)) {
                if (++depth == Math.round(.32f * gap)) bands++;
            } else depth = 0;
        }
        if (bands != 2) return;
        notes.set(ids.get(0), a.withBeamAndStem(0, -1, 1));
        for (int i = 3; i <= 4; i++) notes.set(ids.get(i), notes.get(ids.get(i)).withBeamCount(2));
    }

    private static boolean eligible(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && (n.articulations() & NoteOrnament.GRACE) == 0;
    }

    private static int column(ScoreNoteEvent n, MeasureRegion bar, int width) {
        return Math.round(width * (bar.left() + (bar.right() - bar.left()) * n.positionInMeasure()));
    }

    private static int area(byte[] labels, int width, int x, int y, float gap) {
        int count = 0, r = Math.round(.55f * gap);
        for (int yy = y - r; yy <= y + r; yy++)
            for (int xx = x - r; xx <= x + r; xx++)
                if (labels[yy * width + xx] == OmrMeasurePostProcessor.NOTEHEAD) count++;
        return count;
    }

    private static boolean rail(byte[] labels, byte[] gray, int width, int x, int y, float gap, int sign) {
        int depth = 0;
        for (int row = Math.round(y - .35f * gap); row < y + gap * 2.45f; row++) {
            int ink = 0, symbol = 0;
            int span = Math.round(gap * 2.1f);
            for (int j = 0; j < span; j++) {
                int index = row * width + x + sign * j;
                if ((gray[index] & 255) < 155) ink++;
                if (labels[index] == OmrMeasurePostProcessor.SYMBOL) symbol++;
            }
            if (ink >= .85f * span && symbol > .45f * span) {
                if (++depth >= .32f * gap) return true;
            } else depth = 0;
        }
        return false;
    }
}
