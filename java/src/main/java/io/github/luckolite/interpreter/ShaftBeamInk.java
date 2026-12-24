// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Reject a head on a beam only when the raster connects both of its supporting stems. */
final class ShaftBeamInk {
    private ShaftBeamInk() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] labels, byte[] gray,
            int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = page.notes();
        if (notes.size() < 3 || notes.size() > 512 || gray == null || labels == null || w < 1 || h < 1
                || gray.length != (long) w * h || labels.length != gray.length) return page;
        var drop = new BitSet();
        int probes = 0;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffIndex() < 0 || n.staffIndex() >= staffs.size()
                    || n.measureIndex() < 0 || n.measureIndex() >= page.measures().size()
                    || n.crossStaffBeam() || n.octaveShift() != 0 || n.leadingRestBeats() > 0 || n.followingRestBeats() > 0
                    || n.staffCount() != staffs.size() || n.tiedFromPrevious() || n.boundaryTies() != 0
                    || n.augmentationDots() != 0 || n.articulations() != 0 || n.tupletDivisor() != 1
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.beamCount() > 0 && n.stemDirection() != 0
                    || n.beamCount() == 0 && n.unbeamedDurationBeats() != 1
                    || page.clockContextSource().ownsNote(i)) continue;
            float gap = staffs.get(n.staffIndex()).gap();
            var measure = page.measures().get(n.measureIndex());
            float width = (measure.right() - measure.left()) * w;
            int x = Math.round(measure.left() * w + n.positionInMeasure() * width), y = Math.round(n.pageY() * h);
            if (!(gap >= 10 && gap <= 32) || x < gap || x + gap >= w || y < gap || y + gap >= h) continue;
            for (var a : notes) {
                int dir = a.stemDirection();
                if (dir == 0 || dir == n.stemDirection() || !anchor(n, a, dir, gap, h)) continue;
                float dx = (a.positionInMeasure() - n.positionInMeasure()) * width + dir * .52f * gap;
                if (Math.abs(dx) > 2.8f * gap) continue;
                if (++probes > 4 * notes.size()) return page;
                var start = shaft(gray, w, h, x + dx, a.pageY(), y, gap, dir);
                if (start == null) continue;
                for (var b : notes) {
                    if (b == a || !anchor(n, b, dir, gap, h)) continue;
                    float span = (b.positionInMeasure() - a.positionInMeasure()) * width;
                    if (Math.abs(span) < 1.85f * gap || Math.abs(span) > 7 * gap
                            || Math.min(dx, dx + span) > .12f * gap || Math.max(dx, dx + span) < -.12f * gap) continue;
                    if (++probes > 4 * notes.size()) return page;
                    var end = shaft(gray, w, h, x + dx + span, b.pageY(), y, gap, dir);
                    if (end != null && beam(gray, labels, w, h, x, y, gap, dir, start, end)) {
                        drop.set(i);
                        break;
                    }
                }
                if (drop.get(i)) break;
            }
        }
        if (drop.isEmpty()) return page;
        var fixed = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) if (!drop.get(i)) {
            fixed.add(notes.get(i));
            owners.add(i);
        }
        return page.withNotes(fixed, owners).withClockContextSource(page.clockContextSource().withoutUnownedNotes(drop));
    }

    private static boolean anchor(ScoreNoteEvent n, ScoreNoteEvent p, int dir, float gap, int h) {
        float rise = (p.pageY() - n.pageY()) * h * dir;
        return p != n && p.measureIndex() == n.measureIndex() && p.staffIndex() == n.staffIndex()
                && p.beamCount() == 1 && (p.stemDirection() == dir || p.stemDirection() == 0)
                && p.kind() == ScoreNoteEvent.Kind.PITCHED && p.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && rise > gap && rise < 8 * gap;
    }

    private record Tip(int x, int y) {}

    private static Tip shaft(byte[] g, int w, int h, float cx, float pageY, int y, float gap, int dir) {
        int start = Math.round(pageY * h), best = 0, bx = -1;
        for (int x = Math.max(0, Math.round(cx - .22f * gap)); x <= Math.min(w - 1, Math.round(cx + .22f * gap)); x++) {
            int blanks = 0, length = 0;
            for (int v = start; v >= 0 && v < h && Math.abs(v - start) < 10 * gap; v -= dir) {
                if ((g[v * w + x] & 255) < 165) length = Math.abs(v - start);
                else if (++blanks > .35f * gap) break;
            }
            if (length > best && Math.abs(start - length * dir - y) < 2.4f * gap) {
                best = length;
                bx = x;
            }
        }
        return best < 1.65f * gap ? null : new Tip(bx, start - best * dir);
    }

    // Staff lines or a thin stem tip can extend past the outer beam edge.
    private static Tip edge(byte[] g, int w, int h, float gap, Tip tip, int inward, int dir) {
        int x = tip.x + Math.round(.32f * gap) * inward;
        int run = 0, need = Math.round(.45f * gap);
        for (int i = 0; i <= 2 * gap; i++) {
            int y = tip.y + dir * (i - 2);
            if (y < 0 || y >= h || (g[y * w + x] & 255) >= 165) run = 0;
            else if (++run >= need) return new Tip(tip.x, y - dir * (run - 1));
        }
        return tip;
    }

    private static boolean beam(byte[] g, byte[] labels, int w, int h, int x, int y, float gap, int dir, Tip a, Tip b) {
        if (a.x > b.x) return beam(g, labels, w, h, x, y, gap, dir, b, a);
        a = edge(g,w,h,gap,a,1,dir);
        b = edge(g,w,h,gap,b,-1,dir);
        if (x < a.x || x > b.x || Math.abs(a.y - b.y) > .42f * (b.x - a.x)) return false;
        float slope = (float) (b.y - a.y) / (b.x - a.x);
        int inner = Math.round(.17f * gap), outer = Math.round(.58f * gap), pad = Math.round(.18f * gap);
        for (int offset = 2; offset <= 6; offset++) {
            float line = a.y + dir * gap * offset * .1f;
            if (Math.abs(line + slope * (x - a.x) - y) > .42f * gap) continue;
            int dark = 0, sides = 0, symbols = 0, count = 0;
            for (int u = a.x + pad; u <= b.x - pad; u++) {
                int v = Math.round(line + slope * (u - a.x));
                if (v < outer || v + outer >= h) return false;
                int p = v * w + u;
                if ((g[p] & 255) < 165 && (g[p - w * inner] & 255) < 165 && (g[p + w * inner] & 255) < 165) dark++;
                if ((g[p - w * outer] & 255) < 165 && labels[p - w * outer] != OmrMeasurePostProcessor.STAFF) sides++;
                if ((g[p + w * outer] & 255) < 165 && labels[p + w * outer] != OmrMeasurePostProcessor.STAFF) sides++;
                if (labels[p] == OmrMeasurePostProcessor.SYMBOL) symbols++;
                count++;
            }
            if (count > gap && dark >= .94f * count && symbols > .22f * count && sides < .65f * count)
                return !bulge(g, w, h, gap, x, a.x, b.x, line, slope);
        }
        return false;
    }

    private static boolean rule(byte[] g, int w, int x, int y, float gap) {
        int radius = Math.round(2.2f * gap);
        if (x < radius || x + radius >= w) return false;
        int blanks = 0;
        for (int u = x - radius; u <= x + radius; u++)
            if ((g[y * w + u] & 255) >= 165 && ++blanks > .18f * gap) return false;
        return true;
    }

    // A real overlapping head widens the ink locally, even when the connecting beam is solid.
    private static boolean bulge(byte[] g, int w, int h, float gap, int x, int start, int end, float line, float slope) {
        int pad = Math.round(.18f * gap), near = 0, far = 0, n = 0, m = 0;
        for (int u = start + pad; u <= end - pad; u++) {
            int y = Math.round(line + slope * (u - start));
            int top = y, bottom = y;
            while (top > 0 && y - top < gap && (g[(top - 1) * w + u] & 255) < 165) top--;
            while (bottom + 1 < h && bottom - y < gap && (g[(bottom + 1) * w + u] & 255) < 165) bottom++;
            if (Math.abs(u - x) <= .25f * gap) {
                while (top < y && rule(g, w, x, top, gap)) top++;
                while (bottom > y && rule(g, w, x, bottom, gap)) bottom--;
                near += bottom - top + 1;
                n++;
            } else if (Math.abs(u - x) > .75f * gap) {
                far += bottom - top + 1;
                m++;
            }
        }
        return n == 0 || m == 0 || near * m > 1.20f * far * n;
    }
}
