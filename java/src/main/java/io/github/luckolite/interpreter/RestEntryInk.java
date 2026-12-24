// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Compare independently printed copies before restoring a rest on a sparse or imitative row. */
final class RestEntryInk {
    private RestEntryInk() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        int count = staffs.size();
        var notes = page.notes();
        if (count < 3 || count > 8 || notes.size() > 512 || page.rests().isEmpty() || page.rests().size() > 512
                || g == null || g.length != (long) w * h) return page;
        for (int i = 0; i < count; i++) {
            var s = staffs.get(i);
            if (s.index() != i || s.count() != count || !(s.gap() >= 10 && s.gap() <= 30)) return page;
        }
        var removed = new BitSet();
        var rests = new ArrayList<>(page.rests());
        var fixed = new ArrayList<>(notes);
        var context = page.clockContextSource();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != count || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.tupletDivisor() != 1
                    || n.augmentationDots() != 0 || n.leadingRestBeats() != 0 || n.crossStaffBeam()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || ScoreNoteTiming.grace(n) || context.ownsNote(i)) continue;
            boolean silent = n.stemDirection() == 0 && n.beamCount() == 0 && n.unbeamedDurationBeats() == 1
                    && n.staffStep() == 5 && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && n.articulations() == 0;
            if (!silent && (n.stemDirection() == 0 || n.beamCount() != 2 || n.positionInMeasure() > .31f)) continue;
            int m = n.measureIndex();
            var bar = page.measures().get(m);
            var staff = staffs.get(n.staffIndex());
            float gap = staff.gap(), width = (bar.right() - bar.left()) * w, left = bar.left() * w;
            int x = Math.round(left + width * n.positionInMeasure()), y = Math.round(n.pageY() * h);
            if (bar.cadenceQuarterBeats() != 0 || staff.top() < bar.top() * h || staff.bottom() > bar.bottom() * h
                    || rests.stream().anyMatch(r -> r.measureIndex() == m && r.staffIndex() == n.staffIndex())) continue;
            if (silent) {
                if (notes.stream().anyMatch(p -> p != n && p.measureIndex() == m && p.staffIndex() == n.staffIndex()))
                    continue;
                int aligned = 0;
                for (var r : page.rests())
                    if (r.measureIndex() == m && r.staffCount() == count && r.durationBeats() == 4
                            && Math.abs(r.positionInMeasure() - n.positionInMeasure()) * width < .55f * gap)
                        aligned |= 1 << r.staffIndex();
                if (Integer.bitCount(aligned) < 2 || !block(g, w, h, x, y, gap)) continue;
                removed.set(i);
                rests.add(ScoreRestEvent.fullMeasure(m, n.positionInMeasure(), n.pageY(), .6f * gap / h,
                        n.staffIndex(), count));
                continue;
            }

            float beats = 0;
            for (var change : page.meterChanges()) if (change.measureIndex() <= m) beats = change.quarterBeats();
            if (beats < 2 || beats > 4) continue;
            int expected = Math.round(4 * beats) - 1;
            float stride = 1f / (expected + 1);
            int seen = 0;
            boolean regular = true;
            for (var p : notes) {
                if (p.measureIndex() != m || p.staffIndex() != n.staffIndex()) continue;
                if (Math.abs(p.positionInMeasure() - n.positionInMeasure() - seen * stride) > .25f * stride
                        || p.beamCount() != 2 || p.stemDirection() == 0 || p.augmentationDots() != 0
                        || p.tupletDivisor() != 1 || p.followingRestBeats() != 0 || p.leadingRestBeats() != 0
                        || ScoreNoteTiming.grace(p)) { regular = false; break; }
                seen++;
            }
            if (!regular || seen != expected) continue;
            int u = Math.round(x - width * stride);
            int v = Math.round((staff.top() + staff.bottom() + gap) / 2);
            if (u < left + .65f*gap || !sixteenth(page, staffs, g, w, h, u, v, gap)) continue;
            rests.add(new ScoreRestEvent(m, (u - left) / width, (float)v / h, 2.6f * gap / h,
                    n.staffIndex(), count, .25));
            fixed.set(i, n.withLeadingRest(.25f));
        }
        if (rests.size() == page.rests().size()) return page;
        var kept = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (int j = 0; j < fixed.size(); j++) if (!removed.get(j)) {
            kept.add(fixed.get(j));
            owners.add(j);
        }
        return page.withNotes(kept, owners).withRests(rests).withClockContextSource(
                context.withoutUnownedNotes(removed).withRestCount(rests.size()));
    }

    static boolean block(byte[] g, int w, int h, int x, int y, float gap) {
        if (x < 2*gap || x + 2*gap >= w || y < gap || y + gap >= h) return false;
        int filled = 0, empty = 0;
        for (int j = -5; j <= 5; j++) {
            int col = x + Math.round(j * .1f * gap);
            if (ink(g, w, col, y, gap, -.12f) && ink(g, w, col, y, gap, .17f)) filled++;
            if (!ink(g, w, col, y, gap, -.59f) && !ink(g, w, col, y, gap, .48f)) empty++;
        }
        return filled >= 10 && empty >= 8 && !ink(g, w, x-Math.round(gap), y, gap, 0)
                && !ink(g, w, x+Math.round(gap), y, gap, 0);
    }

    private static boolean ink(byte[] g, int w, int x, int y, float gap, float dy) {
        return (g[(y + Math.round(dy*gap))*w + x] & 255) < 155;
    }

    private static boolean sixteenth(ScorePageInterpretation page, List<PlayingTechniqueDetector.Staff> staffs,
            byte[] g, int w, int h, int x, int y, float gap) {
        if (x < 2*gap || x + 2*gap >= w || y < 2*gap || y + 2*gap >= h) return false;
        for (var r : page.rests()) {
            if (r.durationBeats() != .25 || r.staffCount() != staffs.size() || r.positionInMeasure() > .23f
                    || Math.abs(staffs.get(r.staffIndex()).gap()-gap) > .08f * gap
                    || r.pageHeight()*h < 2.1f*gap || r.pageHeight()*h > 3*gap) continue;
            var bar = page.measures().get(r.measureIndex());
            int u = Math.round((bar.left() + (bar.right() - bar.left()) * r.positionInMeasure()) * w);
            int v = Math.round(r.pageY() * h);
            if (u < gap || u + gap >= w || v < 2*gap || v + 2*gap >= h) continue;
            for (int dx = -3; dx <= 3; dx++) for (int dy = -4; dy <= 4; dy++)
                if (match(g, w, x+dx, y+dy, u, v, gap)) return true;
        }
        return false;
    }

    static boolean match(byte[] g, int w, int x, int y, int u, int v, float gap) {
        int rx = Math.round(.72f*gap), ry = Math.round(1.35f*gap);
        int size = (2*rx+1)*(2*ry+1), dark = 0, difference = 0;
        for (int dy = -ry; dy <= ry; dy++) for (int dx = -rx; dx <= rx; dx++) {
            boolean on = (g[(y+dy)*w+x+dx] & 255) < 155;
            if (on) dark++;
            if (on != ((g[(v+dy)*w+u+dx] & 255) < 155) && ++difference > .16f * size) return false;
        }
        return dark > .3f*size && dark < .7f*size;
    }
}
