// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** A stem extending below the first head can lead to a second head on short ledger rules. */
final class LedgerOctaveHeads {
    private LedgerOctaveHeads() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = page.notes();
        if (staffs.size() != 2 || notes.size() > 512 || g == null || g.length != (long) w * h) return page;
        float s = staffs.get(1).gap();
        if (!(s >= 12 && s <= 34)) return page;
        ArrayList<ScoreNoteEvent> fixed = null;
        ArrayList<Integer> owners = null;
        int offset = 0;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            boolean signed = n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                    || n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL;
            if (signed && (n.staffStep() > 0 || n.stemDirection() != 1 || n.articulations() != 0
                    || page.clockContextSource().ownsNote(i))) continue;
            if (n.staffCount() != 2 || n.staffIndex() != 1 || n.staffStep() > 4 || n.staffStep() < -4
                    || n.harmonicSemitones() != 0 || n.openStringTouch() != null
                    || (n.beamCount() != 0 && !(signed && n.beamCount() == 1))
                    || n.stemDirection() < 0 || n.augmentationDots() != 0
                    || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.octaveShift() != 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || (!signed && n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) || n.crossStaffBeam()
                    || n.tupletDivisor() != 1
                    || (n.beamCount() == 0 && n.unbeamedDurationBeats() != 1 && n.unbeamedDurationBeats() != 2
                        && n.unbeamedDurationBeats() != 4)) continue;
            var bar = page.measures().get(n.measureIndex());
            float span = (bar.right() - bar.left())*w;
            int x = Math.round(bar.left()*w + n.positionInMeasure()*span);
            int y = Math.round(n.pageY()*h);
            int lower = -1;
            boolean conflict = false;
            for (int j = 0; j < notes.size(); j++) {
                var p = notes.get(j);
                if (j == i || p.measureIndex() != n.measureIndex() || p.staffIndex() != 1
                        || Math.abs(n.positionInMeasure()-p.positionInMeasure())*span > .85f*s) continue;
                if (signed || lower >= 0 || p.staffCount() != 2 || p.kind() != ScoreNoteEvent.Kind.PITCHED
                        || p.visualSize() != ScoreNoteEvent.VisualSize.FULL || p.octaveShift() != 0
                        || p.tupletDivisor() != 1 || p.crossStaffBeam() || Math.abs(p.staffStep() - n.staffStep() + 7) != 1
                        || p.staffStep() % 2 == 0 || p.stemDirection() != 1 || p.tiedFromPrevious()
                        || p.boundaryTies() != 0 || p.beamCount() != 0 || p.unbeamedDurationBeats() != 2
                        || p.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || Math.abs((p.pageY()-n.pageY())*h/s - 3.5f) > .35f) {
                    conflict = true;
                    break;
                }
                lower = j;
            }
            if (conflict || (lower < 0 && (n.stemDirection() == 0 || n.unbeamedDurationBeats() == 4))) continue;
            int target = n.staffStep() - 7;
            int cy = detect(g, w, h, x, y, s, target, n.beamCount() == 0 && n.unbeamedDurationBeats() != 1, signed);
            if (cy < 0) continue;
            if (signed) {
                if (x < 3*s || y < s) continue;
                boolean sharp = n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_SHARP;
                int a = sign(g, w, x, y, s, sharp), b = sign(g, w, x, cy, s, sharp);
                if (a < 0 || b < 0 || Math.abs(a-b) > .65f * s) continue;
            }
            if (lower >= 0 && Math.abs(notes.get(lower).pageY() * h - cy) > .2f * s) continue;
            if (fixed == null) {
                fixed = new ArrayList<>(notes);
                owners = new ArrayList<>(notes.size());
                for (int j = 0; j < notes.size(); j++) owners.add(j);
            }
            if (lower >= 0) {
                int index = owners.indexOf(lower);
                var partner = notes.get(lower);
                fixed.set(index, partner.withStaffStep(target));
                fixed.set(i + offset, n.withBeamDotsAndStem(0, partner.augmentationDots(), 1, 2));
            } else {
                var partner = new ScoreNoteEvent(n.measureIndex(), n.positionInMeasure(), target,
                        1, 2, (float)cy/h, false, 0, n.beamCount(), n.writtenAccidental(),
                        n.unbeamedDurationBeats()).withClef(n.clefBottomDiatonic()).withStemDirection(1);
                offset++;
                fixed.add(i + offset, partner);
                owners.add(i + offset, -1);
            }
        }
        return fixed == null ? page : page.withNotes(fixed, owners)
                .withClockContextSource(page.clockContextSource().afterNoteInsertions(owners));
    }

    static int detect(byte[] g, int w, int h, int x, int y, float s, int step, boolean open) {
        return detect(g, w, h, x, y, s, step, open, false);
    }

    // Signs can shift sideways to clear a ledger rule. Require two
    // uprights separated by an open counter at both octave positions.
    private static int sign(byte[] g, int w, int x, int y, float s, boolean sharp) {
        int radius = Math.round(.84f * s);
        for (int u = x - Math.round(2.6f * s); u <= x - 1.5f * s; u++) {
            if (inkColumn(g, w, u, y, radius) < 1.3f * s) continue;
            for (int d = Math.round(.42f * s); d <= .62f * s; d++) {
                if (inkColumn(g, w, u + d, y, radius) < 1.3f * s) continue;
                int wing = Math.round(.15f * s);
                boolean crosses = inkColumn(g, w, u - wing, y, radius) > .34f * s
                        && inkColumn(g, w, u + d + wing, y, radius) > .34f * s;
                if (sharp != crosses) continue;
                int center = u + d / 2;
                int marks = inkColumn(g, w, center, y, radius);
                if (marks < .4f * s || marks > 1.23f * s) continue;
                if (inkColumn(g, w, center, y, Math.round(.18f * s)) < .18f * s) return center;
            }
        }
        return -1;
    }

    private static int inkColumn(byte[] g, int w, int x, int y, int radius) {
        int hits = 0;
        for (int v = y - radius; v <= y + radius; v++) if ((g[v*w+x]&255) < 155) hits++;
        return hits;
    }

    private static int detect(byte[] g, int w, int h, int x, int y, float s, int step, boolean open, boolean signed) {
        if (x < 2*s || x + 2*s >= w || y < 0 || y + 5*s >= h) return -1;
        // Require continuous shaft ink between the two heads, including in the spaces.
        int best = 0;
        for (int u = x + Math.round(.4f*s); u <= x + .8f*s; u++) {
            int ink = 0;
            for (int j = 5; j <= 30; j++) {
                int at = (y + Math.round(j*.1f*s))*w + u;
                if ((g[at]&255) < 155 || (g[at+1]&255) < 155) ink++;
            }
            best = Math.max(best, ink);
        }
        if (best < 22) return -1;
        for (int cy = Math.round(y+3.3f*s); cy <= y+3.8f*s; cy++) {
            int line = cy - (step % 2 == 0 ? 0 : Math.round(.5f*s));
            if (!rule(g, w, x, line, s, signed)) continue;
            for (int u = x - Math.round(.15f*s); u <= x + .15f*s; u++) {
                if (shape(g, w, u, cy, s, open)) return cy;
            }
        }
        return -1;
    }

    private static boolean rule(byte[] g, int w, int x, int y, float s, boolean signed) {
        int hits = 0;
        for (int j = -9; j <= 9; j++) {
            int p = y*w + x + Math.round(j*.1f*s);
            if ((g[p]&255)<155 || (g[p-w]&255)<155 || (g[p+w]&255)<155) hits++;
        }
        return hits >= (signed ? 15 : 17);
    }

    private static boolean shape(byte[] g, int w, int x, int y, float s, boolean open) {
        for (int sign = -1; sign <= 1; sign += 2) {
            float a = sign*s;
            if (!ink(g, w, x, y, a, open ? .38f : .28f, .24f) || !ink(g, w, x, y, a, .1f, .43f)
                    || ink(g, w, x, y, a, 0, .7f) || ink(g, w, x, y, a, -.84f, .25f)) return false;
            if (ink(g, w, x, y, a, -.18f, .23f) == open || ink(g, w, x, y, a, 0, .2f) == open) return false;
        }
        return true;
    }

    private static boolean ink(byte[] g, int w, int x, int y, float s, float dx, float dy) {
        return (g[(y + Math.round(dy*s))*w + x + Math.round(dx*s)] & 255) < 155;
    }
}
