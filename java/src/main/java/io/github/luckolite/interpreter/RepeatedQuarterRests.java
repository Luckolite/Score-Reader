// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Recover repeated quarter rests between a released chord and a single attack. */
final class RepeatedQuarterRests {
    private RepeatedQuarterRests() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] labels, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = page.notes();
        if (staffs.size() < 3 || notes.size() > 1024 || g == null || labels == null
                || g.length != (long) w * h || labels.length != g.length) return page;
        for (int i = 0; i < notes.size(); i++) {
            var alias = notes.get(i);
            if (alias.staffCount() != staffs.size() || page.clockContextSource().ownsNote(i) || alias.beamCount() != 1 || alias.stemDirection() != 0
                    || alias.staffStep() < 3 || alias.staffStep() > 5 || alias.articulations() != 0
                    || alias.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || alias.tiedFromPrevious() || alias.boundaryTies() != 0 || alias.augmentationDots() != 0
                    || alias.tupletDivisor() != 1 || alias.kind() != ScoreNoteEvent.Kind.PITCHED
                    || alias.visualSize() != ScoreNoteEvent.VisualSize.FULL) continue;
            var staff = staffs.get(alias.staffIndex());
            var bar = page.measures().get(alias.measureIndex());
            float s = staff.gap(), left = bar.left() * w, width = (bar.right() - bar.left()) * w;
            if (!(s >= 12 && s <= 34 && width >= 20 * s)) continue;
            int x = Math.round(left + alias.positionInMeasure() * width);
            int y = Math.round((staff.top() + staff.bottom()) * .5f);
            int first = find(g, w, h, x, y, s);
            if (first < 0) continue;

            int high = -1, low = -1, last = -1;
            boolean conflict = false;
            for (int j = 0; j < notes.size(); j++) {
                var n = notes.get(j);
                if (i == j || n.staffIndex() != alias.staffIndex() || n.measureIndex() != alias.measureIndex()) continue;
                if (n.positionInMeasure() < alias.positionInMeasure() && n.beamCount() == 1
                        && n.stemDirection() != 0 && n.followingRestBeats() == .5f && n.augmentationDots() == 0
                        && n.tupletDivisor() == 1 && n.clefBottomDiatonic() == alias.clefBottomDiatonic()) {
                    if (n.staffStep() >= 6 && high < 0) high = j;
                    else if (n.staffStep() <= 2 && low < 0) low = j;
                    else conflict = true;
                } else if (last < 0 && n.positionInMeasure() > alias.positionInMeasure()
                        && n.unbeamedDurationBeats() == 1 && n.stemDirection() != 0) last = j;
                else conflict = true;
            }
            if (conflict || Math.min(Math.min(high, low), last) < 0) continue;
            var top = notes.get(high);
            var bottom = notes.get(low);
            if (top.stemDirection() != bottom.stemDirection()
                    || Math.abs(top.positionInMeasure() - bottom.positionInMeasure()) * width > .3f * s) continue;
            int start = Math.round(left + top.positionInMeasure() * width);
            int end = Math.round(left + notes.get(last).positionInMeasure() * width);
            if (first - start < 5 * s || Math.abs((first - start) * 3 - (end - start)) > 2 * s) continue;
            int second = find(g, w, h, (first + end) / 2, y, s);
            if (second < 0) continue;
            int half = 0;
            for (var r : page.rests()) {
                if (r.staffIndex() != alias.staffIndex() || r.measureIndex() != alias.measureIndex()) continue;
                if (r.durationBeats() == .5 && Math.abs(left + r.positionInMeasure() * width
                        - .5f * (start + first)) < s) half++;
                else conflict = true;
            }
            if (conflict || half != 1) continue;
            var rests = new ArrayList<>(page.rests());
            for (int u : new int[]{first, second})
                rests.add(new ScoreRestEvent(alias.measureIndex(), (u - left) / width, (float) y / h,
                        3.25f * s / h, alias.staffIndex(), alias.staffCount(), 1));
            var fixed = new ArrayList<ScoreNoteEvent>();
            var owners = new ArrayList<Integer>();
            int step = 0, middle = 0;
            for (int k = bottom.staffStep() + 3; k <= top.staffStep() - 3; k++) {
                int cy = Math.round(y + (4 - k) * .5f * s);
                if (head(labels, g, w, h, start, cy, s)) {
                    if (middle != 0) { middle = 0; break; }
                    middle = cy;
                    step = k;
                }
            }
            for (int j = 0; j < notes.size(); j++) if (j != i) {
                fixed.add(notes.get(j));
                owners.add(j);
                if (middle != 0 && j == Math.min(high, low)) {
                    fixed.add(new ScoreNoteEvent(top.measureIndex(), top.positionInMeasure(), step,
                            top.staffIndex(), top.staffCount(), (float) middle / h, false, 0, 1)
                            .withClef(top.clefBottomDiatonic()).withStemDirection(top.stemDirection())
                            .withFollowingRest(.5f));
                    owners.add(-1);
                }
            }
            return page.withNotes(fixed, owners).withRests(rests).withClockContextSource(
                    page.clockContextSource().afterNoteInsertions(owners).withRestCount(rests.size()));
        }
        return page;
    }

    static boolean head(byte[] labels, byte[] g, int w, int h, int x, int y, float s) {
        if (x < s || x + s >= w || y < s || y + s >= h) return false;
        int dark = 0, support = 0, total = 0;
        for (int v = -Math.round(.34f*s); v <= .34f*s; v++)
            for (int u = -Math.round(.49f*s); u <= .49f*s; u++) {
                int p = (y + v)*w + x + u;
                if ((g[p] & 255) < 150) dark++;
                if (labels[p] == OmrMeasurePostProcessor.NOTEHEAD) support++;
                total++;
            }
        return dark > .84f * total && support > .11f * total
                && !ink(g, w, x, y, s, 0, .75f) && !ink(g, w, x, y, s, 0, -.75f);
    }

    static int find(byte[] g, int w, int h, int x, int y, float s) {
        if (x < 2*s || x + 2*s >= w || y < 2*s || y + 2*s >= h) return -1;
        for (int u = x - Math.round(.45f*s); u <= x + .45f*s; u++) {
            if (ink(g, w, u, y, s, -.1f, -1.63f) && ink(g, w, u, y, s, .13f, -1.31f)
                    && ink(g, w, u, y, s, .26f, -.74f) && ink(g, w, u, y, s, -.2f, -.36f)
                    && ink(g, w, u, y, s, .05f, .29f) && ink(g, w, u, y, s, -.51f, .56f)
                    && ink(g, w, u, y, s, -.32f,1.31f) && !ink(g, w, u, y, s, .38f,1.31f)
                    && !ink(g, w, u, y, s, -.51f, -1.31f) && !ink(g, w, u, y, s, .52f, -.34f)
                    && !ink(g, w, u, y, s, -.79f, -.34f)) return u;
        }
        return -1;
    }

    private static boolean ink(byte[] g, int w, int u, int v, float s, float dx, float dy) {
        return (g[(v + Math.round(s * dy)) * w + u + Math.round(s * dx)] & 255) < 155;
    }
}
