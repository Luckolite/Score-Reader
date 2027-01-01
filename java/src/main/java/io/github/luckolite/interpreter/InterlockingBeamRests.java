// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;

/** Resolve rests on interlocking or alternating double beams. */
final class InterlockingBeamRests {
    private InterlockingBeamRests() {}

    record Plan(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests) {}

    static Plan resolve(List<ScoreNoteEvent> row, List<ScoreRestEvent> silence, int beats,
            MeasureRegion bar, byte[] gray, byte[] source, int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        if (silence.isEmpty() || silence.size() > 24) return null;
        var plan = closingBeat(row, silence, beats, bar, gray, source, w, h, staffs);
        return plan != null ? plan : alternating(row, silence, beats, bar, gray, source, w, h, staffs);
    }

    private static Plan closingBeat(List<ScoreNoteEvent> row, List<ScoreRestEvent> silence, int beats,
            MeasureRegion bar, byte[] gray, byte[] source, int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        if (silence.size() < 2) return null;
        int count = row.get(0).staffCount();
        // Use actual heads in the other parts to locate every subdivision.
        var shortNotes = new ArrayList<ScoreNoteEvent>();
        for (var n : row)
            if (n.beamCount() == 2 && n.positionInMeasure() >= .5f) shortNotes.add(n);
        if (shortNotes.size() < 4) return null;
        shortNotes.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure).reversed());
        float[] columns = new float[4];
        int slots = 0;
        for (var n : shortNotes) {
            float x = n.positionInMeasure();
            if (slots > 0 && columns[4 - slots] - x < .018f) continue;
            columns[3 - slots] = x;
            if (++slots == 4) break;
        }
        if (slots < 4) return null;
        float step = (columns[3] - columns[0]) / 3;
        if (1 - columns[3] > 1.5f * step) return null;
        for (int i = 1; i < 4; i++) if (Math.abs(columns[i] - columns[i-1] - step) > .12f * step) return null;
        float span = (bar.right() - bar.left()) * w;
        var proposed = new ArrayList<>(row);
        var rests = new ArrayList<>(silence);
        int covered = 0, parts = 0;
        boolean displaced = false;
        for (int hand = 0; hand < count; hand++) {
            int[] owner = {-1, -1, -1, -1};
            int heads = 0, direction = 0;
            for (int i = 0; i < row.size(); i++) {
                var n = row.get(i);
                float slot = (n.positionInMeasure() - columns[0]) / step;
                if (n.staffIndex() != hand || slot < -.25f) continue;
                int k = Math.round(slot);
                if (k < 0 || k >= 4 || Math.abs(k - slot) > .15 || owner[k] >= 0
                        || n.beamCount() != 2 || n.stemDirection() == 0
                        || direction != 0 && n.stemDirection() != direction) {
                    heads = 0;
                    break;
                }
                direction = n.stemDirection();
                owner[k] = i;
                heads++;
            }
            if (heads < 2 || heads == 4) continue;
            float gap = staffGap(staffs, bar, hand, count, h);
            if (!(gap >= 10 && gap <= 32 && step * span >= 1.7f * gap && step * span <= 4 * gap)) return null;
            var found = glyphs(row, owner, columns, direction, hand, bar.left() * w, span, gap, gray, source, w, h, false);
            if (found == null) return null;
            for (var r : found) {
                // The same displaced glyph can have a short lower contour
                // on its own staff and a quarter-rest proposal on the next.
                float radius = .7f * gap;
                boolean existing = false;
                for (var old : silence) {
                    if (old.kind() != ScoreRestEvent.Kind.LITERAL
                            || Math.abs(old.positionInMeasure() - r.positionInMeasure()) * span >= radius
                            || Math.abs(old.pageY() - r.pageY()) * h >= radius) continue;
                    if (old.durationBeats() == .25 && old.staffIndex() == hand) existing = true;
                    else {
                        displaced |= old.staffIndex() != hand;
                        rests.remove(old);
                    }
                }
                if (!existing) rests.add(r);
            }
            for (int k = 0; k < 4; k++) {
                if (owner[k] < 0) continue;
                covered |= 1 << k;
                var n = row.get(owner[k]);
                if (k < 3 && owner[k+1] < 0) {
                    if (n.augmentationDots() > 1) return null;
                    proposed.set(owner[k], n.withoutAugmentationDots().withFollowingRest(.25f));
                }
            }
            parts++;
        }
        if (!displaced || parts < 2 || covered != 15) return null;
        // A neighboring rest can also leave a silent interval on the wrong
        // part. Release only a duplicate hint at an actual printed attack.
        for (int i = 0; i < row.size(); i++) {
            var n = proposed.get(i);
            if (n.followingRestBeats() == 0 || n.positionInMeasure() >= columns[0]) continue;
            float next = 1;
            for (var other : row)
                if (n.staffIndex() == other.staffIndex() && other.positionInMeasure() > n.positionInMeasure() + .018f)
                    next = Math.min(next, other.positionInMeasure());
            if (next == 1) continue;
            boolean duplicate = false, owned = false;
            for (var r : rests) {
                if (r.staffIndex() == n.staffIndex() && r.positionInMeasure() > n.positionInMeasure()
                        && r.positionInMeasure() < next) owned = true;
                if (r.staffIndex() != n.staffIndex() && r.durationBeats() == n.followingRestBeats()
                        && Math.abs(r.positionInMeasure() - next) < .018f) duplicate = true;
            }
            if (duplicate && !owned) proposed.set(i, n.withFollowingRest(0));
        }
        return aligned(proposed, rests, beats);
    }

    private static Plan aligned(List<ScoreNoteEvent> proposed, List<ScoreRestEvent> rests, int beats) {
        var plan = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        GrandStaffPulseClock.alignedRestColumns(proposed, rests, beats, plan);
        return plan.isEmpty() ? null : new Plan(proposed, rests);
    }

    private static float staffGap(List<PlayingTechniqueDetector.Staff> staffs, MeasureRegion bar,
            int hand, int count, int h) {
        float gap = 0;
        for (var s : staffs) {
            float mid = (s.top() + s.bottom()) * .5f / h;
            if (s.index() != hand || s.count() != count || mid <= bar.top() || mid >= bar.bottom()) continue;
            if (gap != 0) return 0;
            gap = s.gap();
        }
        return gap;
    }

    // A rest between two stems and its twin at the end of the same double
    // beam may be classified differently, or the second bulb read as a dot.
    private static Plan alternating(List<ScoreNoteEvent> row, List<ScoreRestEvent> silence, int beats,
            MeasureRegion bar, byte[] gray, byte[] source, int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        float span = (bar.right() - bar.left()) * w, left = bar.left() * w;
        for (int i = 0; i < row.size(); i++) {
            var a = row.get(i);
            if (a.beamCount() != 2 || a.stemDirection() != -1 || a.augmentationDots() != 0
                    || a.followingRestBeats() != .25 && a.followingRestBeats() != .5) continue;
            int hand = a.staffIndex(), j = i + 1;
            while (j < row.size() && row.get(j).staffIndex() != hand) j++;
            if (j == row.size()) continue;
            var b = row.get(j);
            if (b.beamCount() != 2 || b.stemDirection() != -1 || b.augmentationDots() > 1
                    || b.followingRestBeats() != 0 && b.followingRestBeats() != .5 && b.followingRestBeats() != 1)
                continue;
            int k = j + 1;
            while (k < row.size() && row.get(k).staffIndex() != hand) k++;
            if (k == row.size()) continue;
            float next = row.get(k).positionInMeasure();
            float step = (b.positionInMeasure() - a.positionInMeasure()) * .5f;
            if (!(step > 0 && Math.abs(next - b.positionInMeasure() - 2 * step) < .20f * step)) continue;
            float gap = staffGap(staffs, bar, hand, a.staffCount(), h);
            if (!(gap >= 10 && gap <= 32 && step * span >= 1.65f * gap && step * span <= 4 * gap)) continue;
            float[] columns = {a.positionInMeasure(), a.positionInMeasure() + step,
                    b.positionInMeasure(), b.positionInMeasure() + step};
            var pair = glyphs(row, new int[]{i, -1, j, -1}, columns, -1, hand,
                    left, span, gap, gray, source, w, h, true);
            if (pair == null || Math.abs(pair.get(0).pageY() - pair.get(1).pageY()) * h > .25f * gap) continue;
            var rests = new ArrayList<>(silence);
            for (int slot = 0; slot < 2; slot++) {
                var glyph = pair.get(slot);
                var owner = slot == 0 ? a : b;
                float end = slot == 0 ? b.positionInMeasure() : next;
                float x = left + glyph.positionInMeasure() * span;
                int center = Math.round(glyph.pageY() * h + .3f * gap);
                int limit = (int) Math.floor(Math.min(x + 1.1f * gap, left + end * span - .7f * gap));
                if (!RawBeamedTwoBulbRests.undottedPost(gray, source, w, h, x, center, gap, limit)
                        || !replaceRest(rests, glyph, owner, end, span, h, gap)) return null;
                if (owner.augmentationDots() != 0 && !bulbDot(new PrintedRestBeamEnd(gray, source, w, h, gap),
                        left + owner.positionInMeasure() * span, owner.pageY() * h, x, center, gap)) return null;
            }
            var proposed = new ArrayList<>(row);
            proposed.set(i, a.withFollowingRest(.25f));
            proposed.set(j, b.withoutAugmentationDots().withFollowingRest(.25f));
            return aligned(proposed, rests, beats);
        }
        return null;
    }

    // Preserve an accurate literal and require agreement with any note-level rest hint.
    private static boolean replaceRest(List<ScoreRestEvent> rests, ScoreRestEvent glyph, ScoreNoteEvent owner,
            float end, float span, int h, float gap) {
        ScoreRestEvent old = null;
        for (var r : rests) {
            if (r.staffIndex() != owner.staffIndex() || r.positionInMeasure() <= owner.positionInMeasure()
                    || r.positionInMeasure() >= end) continue;
            if (old != null || r.kind() != ScoreRestEvent.Kind.LITERAL
                    || Math.abs(r.positionInMeasure() - glyph.positionInMeasure()) * span > .35f * gap
                    || Math.abs(r.pageY() - glyph.pageY()) * h > .55f * gap) return false;
            old = r;
        }
        if ((old == null ? 0 : old.durationBeats()) != owner.followingRestBeats()) return false;
        if (old != null && old.durationBeats() == .25) return true;
        if (old != null) rests.remove(old);
        rests.add(glyph);
        return true;
    }

    // Only release a dot on the lower bulb line, with clear paper between head and bulb.
    private static boolean bulbDot(PrintedRestBeamEnd ink, float head, float y, float x, int center, float gap) {
        if (Math.abs(y - center + .5f * gap) > .25f * gap) return false;
        int bulb = Math.round(x - .4f * gap);
        if (!ink.dark(bulb, y)) return false;
        while (bulb >= x - .83f * gap && ink.dark(bulb - 1, y)) bulb--;
        if (bulb < x - .83f * gap) return false;
        for (int col = Math.round(head + .8f * gap); col < bulb; col++) if (ink.dark(col, y)) return false;
        return true;
    }

    private static List<ScoreRestEvent> glyphs(List<ScoreNoteEvent> row, int[] owner, float[] columns,
            int direction, int hand, float left, float span, float gap,
            byte[] gray, byte[] source, int w, int h, boolean paired) {
        var stems = new PairedTremoloInk.Stem[4];
        int n = 0;
        for (int id : owner) if (id >= 0) {
            var note = row.get(id);
            stems[n++] = PairedTremoloInk.stem(source, w, h, left + note.positionInMeasure() * span,
                    note.pageY() * h, gap, direction, paired ? 180 : 165);
        }
        if (!OpposedSixteenthVoice.doubleRails(source, w, h, gap, direction, stems, 0, n-1, 1.7f, .65f, 150)) return null;
        var first = stems[0];
        var last = stems[n-1];
        float slope = (last.endY() - first.endY()) / (float)(last.x() - first.x());
        var result = new ArrayList<ScoreRestEvent>();
        for (int i = 0; i < 4; i++) {
            if (owner[i] >= 0) continue;
            float x = left + columns[i] * span;
            float edge = first.endY() + slope * (x - first.x());
            int center = Math.round(edge + direction * 1.5f * gap);
            // A matched pair allows fainter source ink, but both contours
            // must still be visible at normal contrast on the prepared page.
            while (Math.abs(center - edge) <= 5.5f * gap) {
                if (FlaggedRestContourEvidence.doublePost(gray, w, x, center, gap, .54f)
                        && (FlaggedRestContourEvidence.doublePost(source, w, x, center, gap, .54f)
                        || paired && FlaggedRestContourEvidence.doublePost(source, w, x, center, gap, .54f, 175))) break;
                center += direction;
            }
            if (Math.abs(center - edge) > 5.5f * gap) return null;
            if (x < first.x() || x > last.x()) {
                int tip = Math.round(x + (x < first.x() ? -.45f : .45f) * gap);
                var end = new PairedTremoloInk.Stem(tip, center, Math.round(edge + slope * (tip-x)));
                var pair = x < first.x() ? new PairedTremoloInk.Stem[]{end, first}
                        : new PairedTremoloInk.Stem[]{last, end};
                if (!OpposedSixteenthVoice.doubleRails(source, w, h, gap, direction, pair, 0, 1, 1.7f, .65f, 150))
                    return null;
            }
            result.add(new ScoreRestEvent(row.get(0).measureIndex(), columns[i], (center - .3f * gap) / h,
                    2.6f * gap / h, hand, row.get(0).staffCount(), .25));
        }
        return result;
    }
}
