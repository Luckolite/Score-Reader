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
            if (n.staffCount() != 2 || n.staffIndex() != 1 || n.staffStep() > 4 || n.staffStep() < -4
                    || n.harmonicSemitones() != 0 || n.openStringTouch() != null
                    || n.beamCount() != 0 || n.stemDirection() < 0 || n.augmentationDots() != 0
                    || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.octaveShift() != 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.crossStaffBeam()
                    || n.tupletDivisor() != 1 || (n.unbeamedDurationBeats() != 1 && n.unbeamedDurationBeats() != 2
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
                if (lower >= 0 || p.staffCount() != 2 || p.kind() != ScoreNoteEvent.Kind.PITCHED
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
            int cy = detect(g, w, h, x, y, s, target, n.unbeamedDurationBeats() != 1);
            if (cy < 0) continue;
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
                        1, 2, (float)cy/h, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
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
            if (!rule(g, w, x, line, s)) continue;
            for (int u = x - Math.round(.15f*s); u <= x + .15f*s; u++) {
                if (shape(g, w, u, cy, s, open)) return cy;
            }
        }
        return -1;
    }

    private static boolean rule(byte[] g, int w, int x, int y, float s) {
        int hits = 0;
        for (int j = -9; j <= 9; j++) {
            int p = y*w + x + Math.round(j*.1f*s);
            if ((g[p]&255)<155 || (g[p-w]&255)<155 || (g[p+w]&255)<155) hits++;
        }
        return hits >= 17;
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
