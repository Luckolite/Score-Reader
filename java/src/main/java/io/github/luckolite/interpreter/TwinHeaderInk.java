// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Recover the opening attack when header ink overhangs the left edge of a measure. */
final class TwinHeaderInk {
    private TwinHeaderInk() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (score.measures().size() < 2 || score.notes().size() < 3
                || g == null || w < 2L * h || h < 100 || g.length != (long) w * h) return score;
        var bar = score.measures().get(0);
        staffs = staffs.stream().filter(s -> s.count() == 2 && s.top() >= bar.top() * h - s.gap()
                && s.bottom() <= bar.bottom() * h + s.gap()).toList();
        if (staffs.size() != 2 || staffs.get(0).index() != 0 || staffs.get(1).index() != 1) return score;
        float span = (bar.right() - bar.left()) * w, gap = staffs.get(0).gap();
        if (!(gap >= 11) || gap > 36 || Math.abs(staffs.get(1).gap() - gap) > .22f * gap
                || bar.left() * w < 4 * gap || bar.left() > .22f) return score;
        float first = Float.MAX_VALUE, next = Float.MAX_VALUE;
        var ids = new ArrayList<Integer>();
        int mask = 0;
        for (int i = 0; i < score.notes().size(); i++) {
            var n = score.notes().get(i);
            if (n.measureIndex() != 0) continue;
            if (n.staffCount() != 2 || ScoreNoteTiming.grace(n)) return score;
            float off = n.positionInMeasure() * span / gap;
            if (off > (ids.isEmpty() ? 1.65f : 1.95f) || n.positionInMeasure() > .125f || n.stemDirection() != 0) {
                next = Math.min(next, off);
                continue;
            }
            if (n.staffStep() < 3 || n.staffStep() > 6 || n.augmentationDots() > 1 || n.tiedFromPrevious()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.tupletDivisor() != 1 || n.articulations() != 0
                    || n.crossStaffBeam()
                    || ids.size() >= 3) return score;
            mask |= 1 << n.staffIndex();
            first = Math.min(first, off);
            ids.add(i);
        }
        if (ids.isEmpty() || next < first + 2.5f) return score;
        if (next > first + 8) {
            // A rest-led opening can leave the first sounding note much farther away.
            // Require both headers and a separate literal rest close to the signs.
            if (mask != 3 || score.openingPickup() || score.rests().stream().noneMatch(r ->
                    r.measureIndex() == 0 && r.staffCount() == 2 && r.kind() == ScoreRestEvent.Kind.LITERAL
                    && r.durationBeats() >= 1 && r.positionInMeasure() * span >= 4 * gap
                    && r.positionInMeasure() * span <= 8 * gap)) return score;
        }
        if (ids.stream().anyMatch(score.clockContextSource()::ownsNote)) return score;
        boolean sharp = !score.keyChanges().isEmpty() && score.keyChanges().get(0).measureIndex() == 0
                && score.keyChanges().get(0).fifths() >= 4;
        boolean metered = !score.meterChanges().isEmpty() && score.meterChanges().get(0).measureIndex() == 0;
        boolean common = !sharp && !metered && mask != 3;
        if (common && (ids.size() != 1 || score.openingPickup()
                || score.notes().get(ids.get(0)).unbeamedDurationBeats() != 2)) return score;
        // The recognizer can assign accidentals and ties to printed digits. Never
        // discard such evidence unless the other staff also contains a false head.
        // A pair read as whole notes exceeds the printed capacity in short
        // meters. Require matching ink on both staves and a separate later attack.
        boolean overfull = mask != 3 && metered && ids.size() == 2
                && score.meterChanges().get(0).quarterBeats() < 4
                && ids.stream().allMatch(i -> score.notes().get(i).unbeamedDurationBeats() == 4);
        if (mask != 3 && !overfull) for (int i : ids) {
            var n = score.notes().get(i);
            if (n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.boundaryTies() != 0
                    || n.augmentationDots() != 0 || ids.size() != 1) return score;
        }
        int x = Math.round(bar.left() * w + first * gap);
        for (int i : ids) if (Math.abs(score.notes().get(i).positionInMeasure() * span / gap - first) > .5f)
            return score;
        var recovered = score;
        if (common) {
            if (!pairedCommon(g, w, h, x, staffs)) return score;
            var changes = new ArrayList<>(score.meterChanges());
            changes.add(0, new ScoreMeterChange(0, 4, 4));
            recovered = score.withMeterChanges(changes);
        } else if (!twins(g, w, h, x, gap, staffs, sharp, overfull)) return score;
        var kept = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < score.notes().size(); i++) if (!ids.contains(i)) {
            kept.add(score.notes().get(i));
            owners.add(i);
        }
        if (overfull) {
            // The rest was attached to the discarded mark. Preserve it only
            // when both marks and a separately recognized literal rest agree.
            var previous = score.notes().get(ids.get(0));
            float duration = previous.followingRestBeats();
            if (duration <= 0 || duration != score.notes().get(ids.get(1)).followingRestBeats()) return score;
            for (int i = 0; i < kept.size(); i++) {
                var n = kept.get(i);
                if (n.measureIndex() != 0 || n.staffIndex() != previous.staffIndex()) continue;
                if (n.leadingRestBeats() != 0 || score.rests().stream().noneMatch(r ->
                        r.measureIndex() == 0 && r.staffIndex() == n.staffIndex()
                        && r.kind() == ScoreRestEvent.Kind.LITERAL && r.durationBeats() == duration
                        && r.positionInMeasure() > previous.positionInMeasure()
                        && r.positionInMeasure() < n.positionInMeasure())) return score;
                kept.set(i, n.withLeadingRest(duration));
                return recovered.withNotes(kept, owners)
                        .withClockContextSource(score.clockContextSource().afterNoteInsertions(owners));
            }
            return score;
        }
        return recovered.withNotes(kept, owners)
                .withClockContextSource(score.clockContextSource().afterNoteInsertions(owners));
    }

    // On a tilted scan the local rule positions at the clef can differ from
    // the staff estimate at page center. Require both independent C readings.
    static boolean pairedCommon(byte[] g, int w, int h, int x,
            List<PlayingTechniqueDetector.Staff> staffs) {
        int[] top = new int[2];
        float[] gap = new float[2];
        for (int i = 0; i < 2; i++) {
            var staff = staffs.get(i);
            float space = staff.gap();
            int radius = Math.round(2 * space);
            int center = Math.round((staff.top() + staff.bottom()) / 2);
            int reach = Math.round(3 * space);
            if (x < radius || x + radius >= w || center < reach || center + reach >= h) return false;
            int count = 0, first = -1, previous = -1;
            for (int y = center - reach; y <= center + reach; y++) {
                int ink = 0;
                for (int j = y * w + x - radius; j <= y * w + x + radius; j++)
                    if ((g[j] & 255) < 155) ink++;
                if (ink < radius * 1.4f) continue;
                if (previous < 0 || y - previous > .5f * space) {
                    if (count > 0 && (y - first < .72f * space || y - first > 1.3f * space)) return false;
                    first = y;
                    if (++count == 1) top[i] = y;
                }
                previous = y;
            }
            if (count != 5) return false;
            gap[i] = (first - top[i]) / 4f;
        }
        for (int shift = -3; shift <= 3; shift++) {
            int cx = x + Math.round(shift * gap[0] * .2f);
            boolean both = true;
            for (int i = 0; i < 2; i++) {
                int radius = Math.round(.8f * gap[i]);
                if (CommonTimeMeter.read(g, w, h, cx - radius, cx + radius, top[i] + 1, gap[i], 0) != 4) {
                    both = false;
                    break;
                }
            }
            if (both) return true;
        }
        return false;
    }

    private static boolean twins(byte[] g, int w, int h, int x, float gap,
            List<PlayingTechniqueDetector.Staff> staffs, boolean sharp, boolean overfull) {
        if (x < 2 * gap || x + 2 * gap >= w) return false;
        float y0 = staffs.get(0).top() + (sharp ? 1.5f : 2) * gap;
        float y1 = staffs.get(1).top() + (sharp ? 2.5f : 2) * staffs.get(1).gap();
        if (y0 < 3 * gap || y1 + 3 * gap >= h || y1 <= y0) return false;
        // Compare normalized ink between staff lines. A genuine duplicated whole
        // note is too short to have this much shared support across spaces.
        int[] top = sample(g, w, x, y0, gap), bottom = sample(g, w, x, y1, gap);
        int window = (1 << 21) - 1;
        float best = 0;
        for (int dx = 0; dx <= 10; dx++) for (int dy = -8; dy <= 8; dy++) {
            int count = 0, both = 0, rows = 0, first = 100, last = 0;
            for (int r = 8; r <= 48; r++) {
                int a = (top[r] >>> 5) & window;
                int b = (bottom[r + dy] >>> dx) & window;
                int ca = Integer.bitCount(a), cb = Integer.bitCount(b);
                if (ca >= 18 || cb >= 18) continue;
                count += ca + cb;
                int hit = Integer.bitCount(a & b);
                both += hit;
                if (hit >= 2) {
                    rows++;
                    first = Math.min(first, r);
                    last = r;
                }
            }
            if (rows >= 11 && last - first >= 15 && both >= 58)
                best = Math.max(best, 2f * both / count);
        }

        return best >= (overfull ? .8f : .66f);
    }

    private static int[] sample(byte[] g, int w, int x, float y, float gap) {
        int[] rows = new int[57];
        for (int r = 0; r < rows.length; r++) {
            int offset = Math.round(y + (r - 28) * gap / 10) * w + x;
            for (int j = -15; j <= 15; j++) {
                int i = offset + Math.round(j * gap / 10);
                if ((g[i] & 255) < 155) rows[r] |= 1 << (j + 15);
            }
        }
        return rows;
    }
}
