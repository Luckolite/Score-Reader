// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Distinguish sharp crossbars from small heads by matching another printed sharp on the page. */
final class EnsembleSharpInk {
    private EnsembleSharpInk() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] labels, byte[] gray,
            int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = page.notes();
        if (w < 1 || h < 1 || staffs.size() < 2 || notes.size() > 512 || gray == null || labels == null
                || gray.length != (long) w * h || labels.length != gray.length) return page;
        if (staffs.size() == 2) return octave(page, labels, gray, w, h, staffs);
        var rejected = new BitSet();
        var marks = new BitSet();
        var context = page.clockContextSource();
        for (int i = 0; i < notes.size(); i++) {
            if (flatAtBar(page,i,labels,gray,w,h,staffs)) {
                rejected.set(i);
                continue;
            }
            var target = notes.get(i);
            if (!plain(target, staffs.size()) || target.beamCount() == 0 || target.stemDirection() == 0
                    || ScoreNoteTiming.grace(target) || target.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) continue;
            float gap = staffs.get(target.staffIndex()).gap();
            if (!(gap >= 11 && gap <= 32)) continue;
            var bar = page.measures().get(target.measureIndex());
            float width = (bar.right() - bar.left()) * w;
            if (leavingTie(notes,target,width,gap) && forkedSharp(labels,gray,w,h,
                    Math.round(bar.left()*w+target.positionInMeasure()*width),Math.round(target.pageY()*h),gap)) {
                marks.set(i);
                continue;
            }
            int top = -1, bottom = -1;
            boolean conflict = false;
            for (int j = 0; j < notes.size(); j++) {
                var alias = notes.get(j);
                if (i == j || alias.staffIndex() != target.staffIndex()
                        || alias.measureIndex() != target.measureIndex()) continue;
                float dx = (target.positionInMeasure() - alias.positionInMeasure()) * width / gap;
                if (dx < -.6f || dx > 1.95f) continue;
                int delta = alias.staffStep() - target.staffStep();
                boolean grace = ScoreNoteTiming.grace(alias) && alias.beamCount() >= 2
                        && alias.articulations() == (NoteOrnament.GRACE | NoteOrnament.GRACE_SLASH);
                if (dx < 1.05f || !plain(alias, staffs.size()) || Math.abs(delta) != 1
                        || alias.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || (alias.articulations() != 0 && !grace) || context.ownsNote(j) || marks.get(j)
                        || Math.abs((target.pageY() - alias.pageY()) * h / gap - delta * .5f) > .25f) {
                    conflict = true;
                    break;
                }
                if (delta == 1 && top < 0) top = j;
                else if (delta == -1 && bottom < 0) bottom = j;
                else conflict = true;
            }
            if (conflict || top < 0 || rejected.get(i)) continue;
            var upper = notes.get(top);
            if (bottom < 0 && upper.stemDirection() != 0 && !ScoreNoteTiming.grace(upper)) continue;
            if (bottom >= 0 && Math.abs(upper.positionInMeasure() - notes.get(bottom).positionInMeasure())
                    * width > .25f * gap) continue;
            int x = Math.round(bar.left() * w + upper.positionInMeasure() * width);
            int y = Math.round(target.pageY() * h);
            if (ScoreNoteTiming.grace(upper)) {
                int support = 0;
                if (x < gap || x + gap >= w || y < 2 * gap || y + 2 * gap >= h) continue;
                for (int v = y - Math.round(gap); v <= y + gap; v++)
                    for (int u = x - Math.round(.6f*gap); u <= x + .6f*gap; u++)
                        if (labels[v*w+u] == OmrMeasurePostProcessor.CLEF_OR_KEY) support++;
                if (support < .4f * gap * gap) continue;
            }
            if (!confirmed(page, labels, gray, w, h, staffs, target, x, y, gap)) continue;
            rejected.set(top);
            if (bottom >= 0) rejected.set(bottom);
            marks.set(i);
            // Carry only across a clear interval with no intervening cancellation.
            for (int j = i + 1; j < notes.size(); j++) {
                var next = notes.get(j);
                if (next.measureIndex() != target.measureIndex() || next.staffIndex() != target.staffIndex()
                        || next.staffStep() != target.staffStep()) continue;
                if (!plain(next, staffs.size()) || next.clefBottomDiatonic() != target.clefBottomDiatonic()
                        || next.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || next.stemDirection() == 0 || next.positionInMeasure() <= target.positionInMeasure()) break;
                int u = Math.round(bar.left() * w + next.positionInMeasure() * width);
                int v = Math.round(next.pageY() * h);
                if (!clear(labels, gray, w, h, u, v, gap)) break;
                marks.set(j);
            }
        }
        if (rejected.isEmpty() && marks.isEmpty()) return page;
        var fixed = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) if (!rejected.get(i)) {
            var n = notes.get(i);
            fixed.add(marks.get(i) ? n.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_SHARP) : n);
            owners.add(i);
        }
        return page.withNotes(fixed, owners).withClockContextSource(context.withoutUnownedNotes(rejected));
    }

    // A barline touching a flat can be mistaken for a downstem, giving a
    // duplicate half on the same step before the actual hollow head.
    private static boolean flatAtBar(ScorePageInterpretation page, int index, byte[] labels, byte[] gray,
            int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        var n = page.notes().get(index);
        if (n.positionInMeasure() != 0 || n.measureIndex() < 1 || n.measureIndex() >= page.measures().size()
                || !plain(n, staffs.size()) || n.stemDirection() != -1 || n.beamCount() != 0
                || n.unbeamedDurationBeats() != 2 || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || n.articulations() != 0 || page.clockContextSource().ownsNote(index)) return false;
        var bar = page.measures().get(n.measureIndex());
        float gap = staffs.get(n.staffIndex()).gap(), span = (bar.right()-bar.left())*w;
        if (!(gap >= 10 && gap <= 26)) return false;
        for (var p : page.notes()) {
            if (p.measureIndex() != n.measureIndex() || p.staffIndex() != n.staffIndex() || p == n) continue;
            if (!plain(p, staffs.size()) || p.staffStep() != n.staffStep() || p.stemDirection() != 1
                    || p.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FLAT || p.beamCount() != 0
                    || p.unbeamedDurationBeats() != 2 || Math.abs(n.pageY()-p.pageY())*h > .23f*gap
                    || p.positionInMeasure()*span < 1.2f*gap || p.positionInMeasure()*span > 2.2f*gap) continue;
            int x = Math.round(bar.left()*w), y = Math.round(p.pageY()*h);
            return flatFragment(labels,gray,w,h,x,y,gap);
        }
        return false;
    }

    static boolean flatFragment(byte[] labels, byte[] gray, int w, int h, int x, int y, float gap) {
        int left = x-Math.round(.35f*gap), right = x+Math.round(.78f*gap);
        int top = y-Math.round(2*gap), bottom = y+Math.round(.7f*gap);
        if (left < 0 || right >= w || top < 0 || bottom >= h) return false;
        int heads = 0;
        for (int v = top; v <= bottom; v++)
            for (int u = left; u <= right; u++)
                if (labels[v*w+u] == OmrMeasurePostProcessor.NOTEHEAD) heads++;
        return heads < gap*gap*.12f && PrintedFlatGlyph.matches(gray,w,h,left,top,right,bottom,gap);
    }

    private static boolean clear(byte[] labels, byte[] g, int w, int h, int x, int y, float gap) {
        if (x < 2 * gap || x >= w || y < gap || y + gap >= h) return false;
        int dark = 0, count = 0;
        for (int v = y - Math.round(.95f * gap); v <= y + .95f * gap; v++)
            for (int u = x - Math.round(1.8f * gap); u <= x - .8f * gap; u++) {
                int p = v*w + u;
                if (labels[p] == OmrMeasurePostProcessor.CLEF_OR_KEY) return false;
                if ((g[p] & 255) < 155) dark++;
                count++;
            }
        return dark < .32f * count;
    }

    private static boolean plain(ScoreNoteEvent n, int count) {
        return n.staffCount() == count && n.kind() == ScoreNoteEvent.Kind.PITCHED
                && n.visualSize() == ScoreNoteEvent.VisualSize.FULL && n.tupletDivisor() == 1
                && n.augmentationDots() == 0 && n.octaveShift() == 0 && !n.crossStaffBeam()
                && !n.tiedFromPrevious() && n.boundaryTies() == 0;
    }

    // An octave written with two aligned sharps can leave a small head
    // on a crossbar and the same sharp assigned to a displaced second.
    private static ScorePageInterpretation octave(ScorePageInterpretation page, byte[] labels, byte[] g,
            int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = page.notes();
        for (int i = 0; i < notes.size(); i++) {
            var top = notes.get(i);
            if (!plain(top, 2) || top.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP
                    || top.beamCount() == 0 || top.stemDirection() == 0 || top.staffIndex() < 0 || top.staffIndex() > 1
                    || top.measureIndex() < 0 || top.measureIndex() >= page.measures().size()) continue;
            var bar = page.measures().get(top.measureIndex());
            float width = (bar.right() - bar.left()) * w, gap = staffs.get(top.staffIndex()).gap();
            if (!(gap >= 12 && gap <= 32 && width >= 6 * gap)) continue;
            int second = -1, bottom = -1, alias = -1;
            for (int j = 0; j < notes.size(); j++) {
                var n = notes.get(j);
                if (!plain(n, 2) || n.staffIndex() != top.staffIndex() || n.measureIndex() != top.measureIndex()
                        || n.clefBottomDiatonic() != top.clefBottomDiatonic()) continue;
                float dx = (top.positionInMeasure() - n.positionInMeasure()) * width / gap;
                int delta = top.staffStep() - n.staffStep();
                if (Math.abs(dx) < .25f && n.beamCount() == top.beamCount()
                        && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_SHARP) {
                    if (delta == 1) second = j;
                    if (delta == 7) bottom = j;
                }
                if (dx >= 1.1f && dx <= 2 && delta == -1 && n.stemDirection() == 0 && n.beamCount() == 0
                        && n.articulations() == 0 && n.unbeamedDurationBeats() == 1
                        && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0
                        && !page.clockContextSource().ownsNote(j)) alias = j;
            }
            if (second < 0 || bottom < 0 || alias < 0) continue;
            int center = Math.round(bar.left() * w + notes.get(alias).positionInMeasure() * width + .30f * gap);
            int y = Math.round(top.pageY() * h), by = Math.round(notes.get(bottom).pageY() * h);
            if (Math.abs(y - notes.get(alias).pageY() * h - .5f * gap) > .25f * gap
                    || Math.abs(notes.get(second).pageY() * h - y - .5f * gap) > .25f * gap
                    || center < 3 * gap || center + gap >= w || y < 2 * gap || by + 2 * gap >= h
                    || Math.abs(by - y - 3.5f * gap) > .3f * gap
                    || !crossbars(labels, g, w, center, y, gap)
                    || !crossbars(labels, g, w, center, by, gap)) continue;
            int count = 0;
            for (int v = y - Math.round(gap); v <= y + 1.5f * gap; v++)
                for (int u = center - Math.round(2 * gap); u < center - .75f * gap; u++)
                    if (labels[v*w+u] == OmrMeasurePostProcessor.CLEF_OR_KEY) count++;
            if (count > .05f * gap * gap) continue;
            var lower = notes.get(second);
            int prior = ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
            for (int j = 0; j < second; j++) {
                var n = notes.get(j);
                if (n.measureIndex() == lower.measureIndex() && n.staffIndex() == lower.staffIndex()
                        && n.staffStep() == lower.staffStep()) prior = n.writtenAccidental();
            }
            if (prior != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) continue;
            var fixed = new ArrayList<>(notes);
            fixed.set(second, lower.withWrittenAccidental(prior));
            for (int j = second + 1; j < notes.size(); j++) {
                var n = notes.get(j);
                if (n.staffIndex() != lower.staffIndex() || n.staffStep() != lower.staffStep()) continue;
                int x = Math.round(bar.left() * w + n.positionInMeasure() * width);
                if (n.measureIndex() != lower.measureIndex() || n.clefBottomDiatonic() != lower.clefBottomDiatonic()
                        || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP || !plain(n, 2)
                        || !clear(labels, g, w, h, x, Math.round(n.pageY()*h), gap)) break;
                fixed.set(j, n.withWrittenAccidental(prior));
            }
            fixed.remove(alias);
            var owners = new ArrayList<Integer>();
            for (int j = 0; j < notes.size(); j++) if (j != alias) owners.add(j);
            var drop = new BitSet();
            drop.set(alias);
            return page.withNotes(fixed, owners).withClockContextSource(page.clockContextSource().withoutUnownedNotes(drop));
        }
        return page;
    }

    // The upper crossbar can blend into the bottom staff rule. Require both
    // prongs above and below the sign to distinguish a sharp from a natural.
    static boolean forkedSharp(byte[] labels, byte[] g, int w, int h, int x, int y, float gap) {
        if (x < 3*gap || x >= w || y < 2*gap || y+2*gap >= h) return false;
        for (int cx = x-Math.round(1.25f*gap); cx >= x-1.9f*gap; cx--) {
            if (!crossbars(labels,g,w,cx,y,gap)) continue;
            int spines = 0;
            for (int side : new int[]{-1,1}) {
                for (int u = Math.round(.2f*gap); u <= .48f*gap; u++) {
                    int col = cx+side*u, dark = 0;
                    for (int v = Math.round(.85f*gap); v <= 1.35f*gap; v++) {
                        if ((g[(y-v)*w+col]&255) < 165 && (g[(y+v)*w+col]&255) < 165) dark++;
                    }
                    if (dark >= .30f*gap) { spines++; break; }
                }
            }
            if (spines == 2) return true;
        }
        return false;
    }

    private static boolean leavingTie(List<ScoreNoteEvent> notes, ScoreNoteEvent n, float span, float gap) {
        if (n.beamCount() != 1 || n.stemDirection() != 1 || n.positionInMeasure() < .7f) return false;
        ScoreNoteEvent previous = null;
        for (var p : notes) {
            if (p == n || p.measureIndex() != n.measureIndex() || p.staffIndex() != n.staffIndex()) continue;
            if ((n.positionInMeasure()-p.positionInMeasure())*span < 3*gap) return false;
            if (previous == null || p.positionInMeasure() > previous.positionInMeasure()) previous = p;
        }
        return previous != null && previous.tiedFromPrevious() && previous.staffStep() == n.staffStep()+1
                && previous.clefBottomDiatonic() == n.clefBottomDiatonic();
    }

    private static boolean crossbars(byte[] labels, byte[] g, int w, int x, int y, float gap) {
        int r = Math.round(.35f * gap), half = Math.round(.45f * gap);
        for (int side : new int[]{-1, 1}) {
            int peak = 0, shaft = 0;
            for (int v = half - r/2; v <= half + r/2; v++) {
                int hits = 0;
                for (int u = -r; u <= r; u++) {
                    int k = (y + side*v)*w + x + u;
                    if (labels[k] == OmrMeasurePostProcessor.CLEF_OR_KEY && (g[k]&255)<165) hits++;
                }
                peak = Math.max(peak, hits);
            }
            for (int u = r/2; u <= r; u++) {
                int dark = 0;
                for (int v = -Math.round(gap); v <= gap; v++) if ((g[(y+v)*w + x + side*u]&255)<165) dark++;
                shaft = Math.max(shaft, dark);
            }
            if (peak < .48f*gap || shaft < 1.28f*gap) return false;
        }
        int light = 0;
        for (int v = -r/2; v <= r/2; v++) if ((g[(y+v)*w+x]&255)>=165) light++;
        return light >= .15f * gap;
    }
    private static boolean confirmed(ScorePageInterpretation page, byte[] labels, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs, ScoreNoteEvent target, int x, int y, float gap) {
        if (x < gap || x + gap >= w || y < 2*gap || y + 2*gap >= h) return false;
        for (var example : page.notes()) {
            if (example.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP
                    || ScoreNoteTiming.grace(example) || (example.staffStep() - target.staffStep()) % 2 != 0
                    || example.stemDirection() == 0
                    || !plain(example, staffs.size())
                    || Math.abs(staffs.get(example.staffIndex()).gap() - gap) > .08f * gap) continue;
            var bar = page.measures().get(example.measureIndex());
            int ex = Math.round((bar.left() + example.positionInMeasure() * (bar.right() - bar.left())) * w);
            int ey = Math.round(example.pageY() * h);
            if (ex < 3*gap || ex >= w || ey < 2*gap || ey + 2*gap >= h
                    || (Math.abs(ex-x) < 3*gap && Math.abs(ey-y) < 2*gap)) continue;
            for (int cx = ex - Math.round(1.2f * gap); cx >= ex - 1.8f * gap; cx--)
                if (similar(labels, g, w, x, y, cx, ey, gap)) return true;
        }
        return false;
    }

    static boolean similar(byte[] labels, byte[] g, int w, int x, int y, int cx, int cy, float gap) {
        int rx = Math.round(.65f*gap), ry = Math.round(1.45f*gap);
        int size = (2*rx+1)*(2*ry+1);
        int labeled = 0, ink = 0, mismatch = 0, above = 0, below = 0;
        for (int v = -ry; v <= ry; v++) for (int u = -rx; u <= rx; u++) {
            int p = (cy+v)*w + cx+u;
            if (labels[p] == OmrMeasurePostProcessor.CLEF_OR_KEY) labeled++;
            boolean model = (g[p]&255) < 155;
            if (model) ink++;
            boolean sample = (g[(y+v)*w+x+u]&255) < 155;
            if (sample != model && ++mismatch > .18f * size) return false;
            if (sample && v < -.9f*gap) above++;
            if (sample && v > .9f*gap) below++;
        }
        return labeled >= .08f*gap*gap && ink > .28f*size && ink < .79f*size
                && above > .12f*gap*gap && below > .12f*gap*gap;
    }
}
