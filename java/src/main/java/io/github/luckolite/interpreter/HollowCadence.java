// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Restore a stemmed open head on an otherwise incomplete ensemble row. */
final class HollowCadence {
    private HollowCadence() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] labels, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = page.notes();
        if (staffs.size() < 3 || staffs.size() > 8 || notes.size() > 512 || page.measures().size() > 32
                || !page.multiRestGroups().isEmpty()
                || page.meterChanges().stream().anyMatch(meter -> meter.quarterBeats() != 4)
                || g == null || labels == null || g.length != (long) w * h || labels.length != g.length) return page;
        ArrayList<ScoreNoteEvent> fixed = null;
        ArrayList<Integer> owners = null;
        for (int m = page.openingPickup() ? 1 : 0; m < page.measures().size(); m++) {
            var bar = page.measures().get(m);
            if (bar.cadenceQuarterBeats() != 0) continue;
            float span = (bar.right() - bar.left())*w, left = bar.left()*w;
            for (var staff : staffs) {
                float s = staff.gap();
                if (!(s >= 11 && s <= 28 && span >= 9*s)) continue;
                int clef = -1, count = 0, aligned = 0;
                float first = 1, last = 0, center = 0;
                boolean reject = false;
                for (var n : notes) {
                    if (n.staffCount() != staffs.size()) { reject = true; break; }
                    if (n.staffIndex() == staff.index()) {
                        if (n.measureIndex() <= m && n.measureIndex() >= m - 1 && n.clefBottomDiatonic() >= 0)
                            clef = n.clefBottomDiatonic();
                        if (n.measureIndex() != m) continue;
                        count++;
                        first = Math.min(first, n.positionInMeasure());
                        last = Math.max(last, n.positionInMeasure());
                        if (n.unbeamedDurationBeats() != 1 || n.beamCount() != 0 || n.augmentationDots() != 0
                                || n.tupletDivisor() != 1 || n.followingRestBeats() != 0 || n.leadingRestBeats() != 0
                                || n.stemDirection() == 0 || n.kind() != ScoreNoteEvent.Kind.PITCHED) reject = true;
                    } else if (n.measureIndex() == m && n.unbeamedDurationBeats() == 2 && n.leadingRestBeats() == 2) {
                        center += n.positionInMeasure();
                        aligned++;
                    }
                }
                if (reject || clef < 0 || !(count == 0 || count == 2)) continue;
                for (var rest : page.rests())
                    if (rest.measureIndex() == m && rest.staffIndex() == staff.index()) reject = true;
                if (reject) continue;
                if (count == 0) {
                    // The empty row must carry a printed half rest under parallel entries.
                    if (aligned < 2 || !halfRest(g, w, h, Math.round(left),Math.round(staff.top()+2*s),s)) continue;
                    center /= aligned;
                } else {
                    // Two preceding quarter heads predict the horizontal beat spacing.
                    if (first > .26f || (last-first)*span < 2*s || last > .53f) continue;
                    center = last + (last - first);
                }
                if (center < .38f || center > .84f) continue;
                int x = Math.round(left + center*span);
                int radius = Math.round((count == 0 ? .72f : 1.35f)*s);
                if (x < 4*s || x+4*s >= w || staff.top() < 4*s || staff.bottom()+4*s >= h) continue;
                ScoreNoteEvent found = null;
                for (int step = 1; step <= 7; step += 2) {
                    int y = Math.round(staff.bottom() - step*.5f*s);
                    int direction = step < 4 ? 1 : -1;
                    for (int u = x - radius; u <= x + radius; u++) {
                        if (!open(g, w, u, y, s, direction)) continue;
                        if (found != null && found.staffStep() != step) reject = true;
                        int alt = BowlAccidental.brokenSharp(labels, g,  w, h, u,y,s)
                                ? ScoreNoteEvent.ACCIDENTAL_SHARP : ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
                        found = new ScoreNoteEvent(m, (u-left)/span, step, staff.index(), staffs.size(),
                                (float)y/h,false,0, 0,alt,2).withStemDirection(direction)
                                .withClef(clef).withLeadingRest(count == 0 ? 2 : 0);
                        break;
                    }
                }
                if (found == null || reject) continue;
                if (fixed == null) {
                    fixed = new ArrayList<>(notes);
                    owners = new ArrayList<>(notes.size());
                    for (int i = 0; i < notes.size(); i++) owners.add(i);
                }
                int at = 0;
                while (at < fixed.size() && (fixed.get(at).measureIndex() < m
                        || (fixed.get(at).measureIndex() == m
                            && fixed.get(at).positionInMeasure() <= found.positionInMeasure()))) at++;
                fixed.add(at, found);
                owners.add(at, -1);
            }
        }
        if (fixed == null) return page;
        return page.withNotes(fixed, owners).withClockContextSource(page.clockContextSource().afterNoteInsertions(owners));
    }

    static boolean halfRest(byte[] g, int w, int h, int left, int y, float s) {
        if (left < 0 || left + 5*s >= w || y < 2*s || y+2*s >= h) return false;
        for (int x = left + Math.round(1.05f*s); x <= left + 3*s; x++) {
            if (halfRestAt(g, w, x, y, s)) return true;
        }
        return false;
    }

    static boolean boundedHalfRest(byte[] g, int w, int h, int x, int y, float s) {
        if (x < s || x + s >= w || y < s || y + s >= h) return false;
        // A half rest sits on a rule and ends on both sides, unlike a beam fragment.
        return ink(g, w, x, y, s, -.8f, 0) && ink(g, w, x, y, s, .8f, 0)
                && !ink(g, w, x, y, s, -.8f, -.3f) && !ink(g, w, x, y, s, .8f, -.3f)
                && halfRestAt(g, w, x, y, s);
    }

    private static boolean halfRestAt(byte[] g, int w, int x, int y, float s) {
        int votes = 0;
        for (int i = -5; i <= 5; i++)
            if (ink(g, w, x, y, s, i * .1f, -.3f) && ink(g, w, x, y, s, i * .1f, -.48f)
                    && !ink(g, w, x, y, s, i * .1f, -.77f) && !ink(g, w, x, y, s, i * .1f, .27f)) votes++;
        return votes >= 10;
    }

    static boolean open(byte[] g, int w, int x, int y, float s, int direction) {
        if (ink(g, w, x, y, s, 0, 0) || !ink(g, w, x, y, s, -.52f, 0) || !ink(g, w, x, y, s, .52f, 0)) return false;
        for (int sign = -1; sign <= 1; sign += 2) {
            float a = sign * s;
            if (ink(g, w, x, y, a, -.17f, .17f) || !ink(g, w, x, y, a, .27f, .23f)
                    || ink(g, w, x, y, a, .89f, 0)) return false;
        }
        int offset = direction * Math.round(.6f*s);
        for (int u = x+offset-Math.round(.15f*s); u <= x+offset+.15f*s; u++) {
            int hits = 0;
            for (int j = 1; j <= 28; j++)
                if (ink(g, w, u, y, s, 0, -.1f*j*direction)) hits++;
            if (hits >= 26 && !ink(g, w, u, y, s, 0, direction*.94f)) return true;
        }
        return false;
    }

    private static boolean ink(byte[] g, int w, int x, int y, float s, float dx, float dy) {
        return (g[(y + Math.round(dy*s))*w + x + Math.round(dx*s)] & 255) < 155;
    }
}
