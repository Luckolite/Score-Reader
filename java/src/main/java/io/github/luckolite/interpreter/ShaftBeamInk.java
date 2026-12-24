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
        page = chordValues(page, gray, w, h, staffs);
        page = displaced(page, labels, gray, w, h, staffs);
        notes = page.notes();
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

    // The outer head of a widely spaced chord may miss a flag or borrow
    // stray ink. Require two agreeing neighbors and a continuous common shaft.
    private static ScorePageInterpretation chordValues(ScorePageInterpretation page, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> lines) {
        var notes = page.notes();
        ArrayList<ScoreNoteEvent> fixed = null;
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (!down(n) || n.staffIndex() < 0 || n.staffIndex() >= lines.size()
                    || n.measureIndex() < 0 || n.measureIndex() >= page.measures().size()
                    || n.beamCount() != 3 && (n.beamCount() != 0 || n.unbeamedDurationBeats() != 1)
                    || page.clockContextSource().ownsNote(i)) continue;
            var bar = page.measures().get(n.measureIndex());
            float gap = lines.get(n.staffIndex()).gap(), span = (bar.right()-bar.left())*w;
            if (!(gap >= 12 && gap <= 30)) continue;
            int x = Math.round(bar.left()*w+n.positionInMeasure()*span), y = Math.round(n.pageY()*h);
            int tipMark = -1;
            int top = y, bottom = y, count = 0, flags = n.beamCount() == 0 ? 1 : 0;
            for (var a : notes) {
                if (a == n || a.measureIndex() != n.measureIndex() || a.staffIndex() != n.staffIndex()
                        || Math.abs(a.positionInMeasure()-n.positionInMeasure())*span > .35f*gap) continue;
                // A detector can also center a stemless eighth on the beam itself.
                // It neither votes for the chord value nor overrides an ink veto.
                if (flags == 1 && tipMark < 0 && a.stemDirection() == 0 && a.beamCount() == 1
                        && plain(a) && a.staffStep() < n.staffStep()) {
                    tipMark = Math.round(a.pageY()*h);
                    continue;
                }
                if (!down(a) || a.beamCount() != flags || flags == 0 && a.unbeamedDurationBeats() != 1
                        || (flags == 0) != (a.staffStep() > n.staffStep())) { count = 0; break; }
                count++;
                top = Math.min(top, Math.round(a.pageY()*h));
                bottom = Math.max(bottom, Math.round(a.pageY()*h));
            }
            if (count < 2 || bottom-top < 2*gap || bottom-top > 7*gap) continue;
            var tip = shaft(g,w,h,x-.52f*gap,top/(float)h,Math.round(bottom+2.6f*gap),gap,-1);
            if (tip == null || tipMark >= 0 && (tipMark-bottom < 1.5f*gap || Math.abs(tipMark-tip.y) > .8f*gap)
                    || !confirmed(g,w,h,tip,bottom,gap,flags)) continue;
            if (fixed == null) {
                fixed = new ArrayList<>(notes);
                for (int j = 0; j < notes.size(); j++) owners.add(j);
            }
            fixed.set(i, n.withBeamAndStem(flags, -1, flags == 0 ? 1 : 0));
        }
        return fixed == null ? page : page.withNotes(fixed, owners).withClockContextSource(page.clockContextSource());
    }

    private static boolean down(ScoreNoteEvent n) {
        return n.stemDirection() < 0 && plain(n);
    }

    private static boolean plain(ScoreNoteEvent n) {
        return n.augmentationDots() == 0 && n.tupletDivisor() == 1
                && !n.crossStaffBeam() && !n.tiedFromPrevious() && n.boundaryTies() == 0 && n.articulations() == 0
                && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL;
    }

    private static boolean confirmed(byte[] g, int w, int h, Tip tip, int bottom, float gap, int flags) {
        if (tip.x < gap || tip.x + 1.6f*gap >= w || tip.y >= h || tip.y-bottom < 1.6f*gap) return false;
        int rail = 0, clear = 0;
        for (int i = 0; i < .8f*gap; i++) {
            int at = (tip.y-i)*w+tip.x;
            if ((g[at+Math.round(.45f*gap)]&255) < 160 && (g[at+Math.round(1.4f*gap)]&255) < 160) rail++;
            if ((g[at+Math.round(.45f*gap)]&255) > 180 && (g[at-Math.round(.45f*gap)]&255) > 180) clear++;
        }
        return flags == 0 ? clear >= .65f*gap : rail >= .45f*gap;
    }

    // In a descending chord the lower note of a second can lie across
    // the shaft. Require both model pixels and a full-size, filled body.
    private static ScorePageInterpretation displaced(ScorePageInterpretation page, byte[] labels,
            byte[] g, int w, int h, List<PlayingTechniqueDetector.Staff> lines) {
        var notes = page.notes();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (!down(n) || n.beamCount() != 0 || n.unbeamedDurationBeats() != 1 || n.staffIndex() < 0
                    || n.staffIndex() >= lines.size() || n.measureIndex() < 0 || n.measureIndex() >= page.measures().size()
                    || page.clockContextSource().ownsNote(i) || n.octaveShift() != 0) continue;
            float gap = lines.get(n.staffIndex()).gap();
            var bar = page.measures().get(n.measureIndex());
            float span = (bar.right()-bar.left())*w;
            if (!(gap >= 12 && gap <= 30)) continue;
            int x = Math.round(bar.left()*w + n.positionInMeasure()*span);
            int y = Math.round(n.pageY()*h + gap*.5f);
            if (x < 2*gap || x+gap >= w || y < gap || y+gap >= h) continue;
            int u = x-Math.round(gap);
            int body = 0, head = 0, area = 0;
            int r = Math.round(.32f*gap);
            for (int a = y-r; a <= y+r; a++) for (int b = u-r; b <= u+r; b++) {
                if ((g[a*w+b]&255) < 160) body++;
                if (labels[a*w+b] == OmrMeasurePostProcessor.NOTEHEAD) head++;
                area++;
            }
            if (body < .85f*area || head < .15f*area) continue;
            int shaft = 0;
            for (int dx = Math.round(.4f*gap); dx <= .7f*gap; dx++) {
                int hits = 0;
                for (int v = y-r; v <= y+r; v++) if ((g[v*w+x-dx]&255) < 160) hits++;
                shaft = Math.max(shaft, hits);
            }
            if (shaft < 2*r) continue;
            int above = 0, below = 0;
            boolean conflict = false;
            for (var a : notes) {
                if (a == n || a.staffIndex() != n.staffIndex() || n.measureIndex() != a.measureIndex()) continue;
                float dx = (a.positionInMeasure()-n.positionInMeasure())*span;
                if (dx < -1.8f*gap || dx > .45f*gap) continue;
                if (dx < -.45f*gap || !down(a) || a.beamCount() != 0 || a.unbeamedDurationBeats() != 1
                        || a.clefBottomDiatonic() != n.clefBottomDiatonic()) conflict = true;
                float distance = (a.pageY()-n.pageY())*h;
                if (Math.abs(distance - .5f*gap*(n.staffStep()-a.staffStep())) > .42f*gap) conflict = true;
                if (a.staffStep() >= n.staffStep()+2) above++;
                else if (a.staffStep() <= n.staffStep()-3) below++;
                else conflict = true;
            }
            if (conflict || above == 0 || below == 0) continue;
            var fixed = new ArrayList<>(notes);
            var owners = new ArrayList<Integer>();
            for (int k = 0; k < notes.size(); k++) owners.add(k);
            fixed.add(i+1, new ScoreNoteEvent(n.measureIndex(), n.positionInMeasure(), n.staffStep()-1,
                    n.staffIndex(), n.staffCount(), y/(float)h, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                    1).withClef(n.clefBottomDiatonic()).withStemDirection(-1));
            owners.add(i+1,-1);
            return page.withNotes(fixed, owners)
                    .withClockContextSource(page.clockContextSource().afterNoteInsertions(owners));
        }
        return page;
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
            int tipMark = -1;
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
