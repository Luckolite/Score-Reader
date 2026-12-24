// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Refit a narrow final half-note chord against local line spacing and a terminal double rule. */
final class ClosedHalfStack {
    private ClosedHalfStack() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        int m = score.measures().size() - 1;
        if (m < 1 || staffs.size() != 2 || w < 2L * h || h < 100 || g == null || g.length != (long) w * h
                || score.meterChanges().size() != 1 || score.meterChanges().get(0).measureIndex() != 0
                || score.meterChanges().get(0).quarterBeats() != 3 || score.rests().stream().anyMatch(r -> r.measureIndex() == m))
            return score;
        var region = score.measures().get(m);
        var staff = staffs.get(0);
        float gap = staff.gap(), span = (region.right() - region.left()) * w;
        if (region.cadenceQuarterBeats() != 0 || gap < 12 || gap > 32 || span > 10 * gap
                || !WrittenThreeBeatSpans.sameRow(score.measures().get(m - 1), region)) return score;
        var notes = new ArrayList<>(score.notes());
        int low = -1, high = -1, lower = -1;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() != m) continue;
            if (n.staffCount() != 2 || n.stemDirection() != 1 || n.beamCount() != 0 || n.augmentationDots() != 0
                    || n.unbeamedDurationBeats() != 2 || n.articulations() != 0 || n.crossStaffBeam()
                    || n.tupletDivisor() != 1 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.tiedFromPrevious()
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0 || n.boundaryTies() != 0
                    || n.positionInMeasure() > .4f) return score;
            if (n.staffIndex() == 1) {
                if (lower >= 0) return score;
                lower = i;
            } else if (low < 0) low = i;
            else if (high < 0) high = i;
            else return score;
        }
        if (low < 0 || high < 0 || lower < 0) return score;
        float pos = notes.get(lower).positionInMeasure();
        int x = Math.round(region.left() * w + pos * span);
        if (x < 5 * gap || x + 5 * gap >= w || !closed(g, w, h, x, region, gap)) return score;
        var grid = HollowStemPairs.locate(g, w, h, x, staff, 1.8f);
        if (grid == null) return score;
        gap = grid.gap();
        int delta = 0;
        for (int i : new int[]{low, high}) {
            var n = notes.get(i);
            if (Math.abs(n.positionInMeasure() - pos) * span > .6f * gap) return score;
            int step = n.staffStep(), best = 0;
            float observed = (grid.bottom() - n.pageY() * h) * 2 / gap;
            for (int candidate = n.staffStep() - 1; candidate <= n.staffStep() + 1; candidate++) {
                int y = Math.round(grid.bottom() - candidate * gap / 2);
                if (y < 2 * gap || y + 2 * gap >= h || Math.abs(candidate - observed) > .75f) continue;
                int ink = Math.max(HollowStemPairs.open(g, w, x, y, gap),
                        HollowStemPairs.open(g, w, x, y, 1.27f * gap));
                if (ink > best) {
                    best = ink;
                    step = candidate;
                } else if (ink == best) step = n.staffStep();
            }
            if (step == n.staffStep() || delta != 0 && delta != step - n.staffStep()) return score;
            delta = step - n.staffStep();
            notes.set(i, n.withPositionInMeasure(pos).withStaffStep(step));
        }
        int top = Math.round(Math.min(notes.get(low).pageY(), notes.get(high).pageY()) * h);
        int bottom = Math.round(Math.max(notes.get(low).pageY(), notes.get(high).pageY()) * h);
        if (!HollowStemPairs.shaft(g, w, x, gap, 1, top, bottom)) return score;
        var bars = new ArrayList<>(score.measures());
        bars.set(m, new MeasureRegion(region.left(), region.right(), region.top(), region.bottom(), 2));
        return new ScorePageInterpretation(bars, notes, score.firstMeasureNumber(), score.keyChanges(),
                score.tempoChanges(), score.meterChanges(), score.rests(), score.techniqueChanges(),
                score.dynamicChanges(), score.playbackDirections(), score.expressiveEvents(), score.slurSource(),
                score.openingPickup(), score.tremoloSource(), score.multiRestGroups(), score.beamSource(),
                score.clockContextSource());
    }

    private static boolean closed(byte[] g, int w, int h, int x, MeasureRegion region, float gap) {
        int start = Math.round((region.top() * .85f + region.bottom() * .15f) * h);
        int end = Math.round((region.top() * .15f + region.bottom() * .85f) * h);
        int run = 0, firstEnd = -1;
        for (int i = Math.round(x + 1.4f * gap); i < region.right() * w; i++) {
            int ink = 0;
            for (int y = start; y < end; y++) if ((g[y * w + i] & 255) < 155) ink++;
            if (ink > .8f * (end - start)) {
                run++;
                if (firstEnd > 0 && run >= .36f * gap && i - firstEnd < 1.4f * gap) return true;
            } else {
                if (run >= 2 && run <= .3f * gap) firstEnd = i;
                run = 0;
            }
        }
        return false;
    }
}
