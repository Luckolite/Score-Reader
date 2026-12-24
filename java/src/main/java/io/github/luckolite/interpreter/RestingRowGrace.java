// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/** A tiny double flag above a high note may be assigned to the resting staff above. */
final class RestingRowGrace {
    private RestingRowGrace() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = page.notes();
        if (staffs.size() < 3 || notes.size() > 512 || g == null || g.length != (long) w * h) return page;
        ArrayList<ScoreNoteEvent> fixed = null;
        var replaced = new java.util.HashSet<Integer>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != staffs.size() || n.staffIndex() + 1 >= staffs.size()
                    || n.staffStep() > -4 || n.stemDirection() != 1 || n.beamCount() < 1 || n.beamCount() > 2
                    || n.followingRestBeats() != 4 || n.tiedFromPrevious() || n.boundaryTies() != 0
                    || n.augmentationDots() != 0 || n.tupletDivisor() != 1 || n.octaveShift() != 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.crossStaffBeam() || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || page.clockContextSource().ownsNote(i)) continue;
            if (page.rests().stream().noneMatch(r -> r.measureIndex() == n.measureIndex()
                    && r.staffIndex() == n.staffIndex() && r.durationBeats() == 4)) continue;
            if (notes.stream().anyMatch(p -> p != n && p.measureIndex() == n.measureIndex()
                    && p.staffIndex() == n.staffIndex())) continue;
            var lower = staffs.get(n.staffIndex() + 1);
            float s = lower.gap();
            var bar = page.measures().get(n.measureIndex());
            float width = (bar.right() - bar.left()) * w;
            int x = Math.round(bar.left() * w + n.positionInMeasure() * width);
            int y = Math.round(n.pageY() * h);
            if (!(s >= 11 && s <= 28) || !doubleFlag(g, w, h, x, y, s)) continue;
            ScoreNoteEvent anchor = null;
            for (var p : notes) {
                if (p.staffIndex() != lower.index() || p.measureIndex() != n.measureIndex()
                        || p.staffCount() != n.staffCount()) continue;
                float dx = (p.positionInMeasure() - n.positionInMeasure()) * width;
                if (dx < -.5f * s || dx > 2.5f * s) continue;
                if (anchor != null || dx < s || p.stemDirection() != -1 || p.staffStep() < 9
                        || p.clefBottomDiatonic() < 0 || ScoreNoteTiming.grace(p)) {
                    anchor = null;
                    break;
                }
                anchor = p;
            }
            if (anchor == null) continue;
            float delta = 2 * (anchor.pageY() * h - y) / s;
            if (Math.abs(delta - 1) > .35f || anchor.staffStep() >= 35) continue;
            if (fixed == null) fixed = new ArrayList<>(notes);
            replaced.add(i);
            fixed.set(i, new ScoreNoteEvent(n.measureIndex(), n.positionInMeasure(), anchor.staffStep() + 1,
                    lower.index(), n.staffCount(), n.pageY(), false, 0, 2)
                    .withClef(anchor.clefBottomDiatonic()).withStemDirection(1)
                    .withArticulations(NoteOrnament.GRACE));
        }
        return fixed == null ? page : page.withNotes(fixed, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(page.clockContextSource().withoutNoteObservations(replaced));
    }

    static boolean doubleFlag(byte[] g, int w, int h, int x, int y, float s) {
        if (x < 2*s || x + 2*s >= w || y < 4*s || y + s >= h) return false;
        for (int u = x + Math.round(.2f*s); u <= x + .55f*s; u++) {
            int ink = 0;
            for (int i = 0; i <= 25; i++) if ((g[(y - Math.round(i*.1f*s))*w+u] & 255) < 155) ink++;
            if (ink < 24 || (g[(y - Math.round(3.5f*s))*w+u] & 255) < 155) continue;
            int runs = 0;
            boolean on = false;
            for (int i = 7; i <= 26; i++) {
                boolean dark = (g[(y - Math.round(i*.1f*s))*w+u+Math.round(.34f*s)] & 255) < 155;
                if (dark && !on) runs++;
                on = dark;
            }
            if (runs == 2) return true;
        }
        return false;
    }
}
