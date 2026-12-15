// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;

/** Optical pedal columns, before inherited meter or playback is resolved. */
final class PrintedPedalColumns {
    record Located(
            PrintedPedalGlyphs.OwnedMark source,
            Optional<PedalBracketAnchors.Hook> hook,
            String reason) {}

    static Located locate(
            PrintedPedalGlyphs.OwnedMark owned,
            ScorePageInterpretation score,
            byte[] gray,
            int width,
            int height) {
        var result = locateSingle(owned, score, gray, width, height);
        if (owned.partner() == null || result.hook().isEmpty()) return result;
        // Avoid starting a sustain that would spill into the next pair without a proved release.
        var other = locateSingle(new PrintedPedalGlyphs.OwnedMark(owned.partner(), owned.staff(), owned.mark()),
                score, gray, width, height);
        if (other.hook().isEmpty()) return new Located(owned, Optional.empty(), "unresolved-partner");
        var start = (owned.mark().kind() == 1 ? result : other).hook().get();
        var end = (owned.mark().kind() == 2 ? result : other).hook().get();
        if (end.measure() < start.measure() || end.measure() == start.measure() && end.position() <= start.position())
            return new Located(owned, Optional.empty(), "unordered-pair");
        return result;
    }

    private static Located locateSingle(PrintedPedalGlyphs.OwnedMark owned, ScorePageInterpretation score,
            byte[] gray, int width, int height) {
        var mark = owned.mark();
        var staff = owned.staff();
        float gap = staff.gap(), cy = (staff.top() + staff.bottom()) * .5f / height;
        var candidates = new ArrayList<PedalBracketAnchors.Hook>();
        boolean split = owned.partner() != null && mark.kind() == 2 && splitRosette(mark, gray, width, height, gap);
        for (int i = 0; i < score.measures().size(); i++) {
            var m = score.measures().get(i);
            if (cy < m.top() || cy > m.bottom()) continue;
            float l = m.left() * width, r = m.right() * width;
            boolean pairedWord = mark.kind() == 1 && owned.partner() != null;
            if (mark.left() < l - gap * (pairedWord ? 1.5f : 1) || mark.right() > r + gap) continue;
            if (mark.kind() == 2) {
                float padding = r - mark.right();
                boolean terminal = split && padding > gap * .95f && padding <= gap * 1.35f
                        && clearBassTail(score, i, staff.index(), l, r, mark.left() - .25f * gap);
                if ((terminal || Math.abs(padding) <= gap * (split ? .95f : .65f))
                        && barline(gray, width, height, r, staff, split))
                    candidates.add(new PedalBracketAnchors.Hook(i + 1, 0, 0, 0));
                else if (split || PrintedPedalGlyphs.isPedalRosette(gray, width,
                        mark.left(), mark.top(), mark.right(), mark.bottom())) {
                    float x = (mark.left() + mark.right() - 1) * .5f;
                    int before = candidates.size();
                    float columnWidth = split ? Math.min(gap * .2f, 4) : Math.min(gap * .06f, 1.5f);
                    float tolerance = Math.max(.000001f, columnWidth / (r - l));
                    for (var n : score.notes())
                        if (n.measureIndex() == i && n.staffIndex() == staff.index()
                                && n.staffCount() == staff.count() && !n.tiedFromPrevious()
                                && n.kind() == ScoreNoteEvent.Kind.PITCHED
                                && (n.articulations() & NoteOrnament.GRACE) == 0
                                && Math.abs(l + n.positionInMeasure() * (r - l) - x) <= gap * (split ? .72f : .4f))
                            candidates.add(new PedalBracketAnchors.Hook(i, 1, n.positionInMeasure(), tolerance));
                    if (split && candidates.size() == before && padding > 2 * gap) {
                        // A very low bass chord displaces a star sideways to clear the
                        // bottom oval. Its leading edge must still meet the chord column.
                        var shifted = besideLowChord(score, i, staff, mark, height, l, r, tolerance);
                        if (shifted != null) candidates.add(shifted);
                    }
                }
            } else {
                float tolerance = Math.max(.000001f, Math.min(gap * .06f, 1.5f) / (r - l));
                boolean capital = owned.partner() != null && mark.bottom() - mark.top() >= 1.7f * gap
                        && mark.right() - mark.left() > 3 * gap;
                // On a wide script word the capital sits under the attack and the
                // trailing letters can extend under the following sixteenth.
                float start = mark.left() + (mark.right() - mark.left()) * .32f;
                if (capital) tolerance = Math.min(.1f, gap * .2f / (r - l));
                int first = candidates.size();
                ScoreNoteEvent head = null;
                boolean sameStem = true;
                for (var n : score.notes())
                    if (n.measureIndex() == i
                            && n.staffIndex() == staff.index()
                            && n.staffCount() == staff.count()
                            && (n.articulations() & NoteOrnament.GRACE) == 0) {
                        float x = l + n.positionInMeasure() * (r - l);
                        if (x >= mark.left() && x <= mark.right()
                                && (!capital || Math.abs(x - start) <= gap * .72f)) {
                            if (head == null) head = n;
                            else if (head.stemDirection() == 0 || head.stemDirection() != n.stemDirection()
                                    || head.beamCount() != n.beamCount() || head.staffStep() == n.staffStep()
                                    || Math.abs(head.positionInMeasure() - n.positionInMeasure()) * (r - l)
                                            > gap * .15f) sameStem = false;
                            candidates.add(
                                    new PedalBracketAnchors.Hook(
                                            i, 1, n.positionInMeasure(), tolerance));
                        }
                    }
                // Keep every chord member inside the hook so the final clock must
                // confirm one common onset. Rest and release tolerances stay unchanged.
                if (!capital && sameStem && candidates.size() > first + 1) {
                    float spread = Math.min(.1f, gap * .15f / (r - l));
                    var hook = candidates.get(first);
                    candidates.set(first, new PedalBracketAnchors.Hook(i, 1, hook.position(), spread));
                }
                for (var rest : score.rests())
                    if (rest.measureIndex() == i
                            && rest.staffIndex() == staff.index()
                            && rest.staffCount() == staff.count()) {
                        float x = l + rest.positionInMeasure() * (r - l);
                        float margin = rest.isFullMeasure() ? gap * .65f : 0;
                        if (x >= mark.left() - margin && x <= mark.right() + margin
                                && (!capital || rest.isFullMeasure() || Math.abs(x - start) <= gap * .64f))
                            candidates.add(
                                    new PedalBracketAnchors.Hook(
                                            i, 2, rest.positionInMeasure(), tolerance));
                    }
            }
        }
        // Chord heads may have subpixel optical offsets but must identify one printed column.
        var unique = new ArrayList<PedalBracketAnchors.Hook>();
        for (var c : candidates)
            if (unique.stream()
                    .noneMatch(
                            x ->
                                    x.measure() == c.measure()
                                            && x.kind() == c.kind()
                                            && Math.abs(x.position() - c.position())
                                                    <= Math.max(x.tolerance(), c.tolerance())))
                unique.add(c);
        return new Located(
                owned,
                unique.size() == 1 ? Optional.of(unique.get(0)) : Optional.empty(),
                unique.size() == 1
                        ? "proved-column"
                        : unique.isEmpty() ? "no-column" : "ambiguous-columns");
    }

    private static PedalBracketAnchors.Hook besideLowChord(ScorePageInterpretation score, int measure,
            PlayingTechniqueDetector.Staff staff, PrintedPedalGlyphs.Mark mark, int height,
            float left, float right, float tolerance) {
        float gap = staff.gap();
        ScoreNoteEvent low = null;
        int count = 0;
        for (var n : score.notes()) {
            if (n.measureIndex() != measure || n.staffIndex() != staff.index()) continue;
            float dx = mark.left() - (left + n.positionInMeasure() * (right - left));
            if (dx > .45f * gap) continue;
            if (dx < 0 || n.staffCount() != staff.count() || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.tiedFromPrevious() || n.crossStaffBeam() || n.stemDirection() != 1
                    || ScoreNoteTiming.grace(n)) return null;
            if (low != null && Math.abs(low.positionInMeasure() - n.positionInMeasure()) > tolerance) return null;
            if (low == null || n.pageY() > low.pageY()) low = n;
            count++;
        }
        if (count < 2 || low == null || low.staffStep() > -4) return null;
        float clearance = mark.top() - low.pageY() * height;
        if (!(clearance >= 0 && clearance < gap * .55f)) return null;
        for (var rest : score.rests())
            if (rest.measureIndex() == measure && rest.staffIndex() == staff.index()
                    && Math.abs(left + rest.positionInMeasure() * (right - left) - mark.left()) < 2 * gap)
                return null;
        return new PedalBracketAnchors.Hook(measure, 1, low.positionInMeasure(), tolerance);
    }

    /** Only a clear gap after the last bass attack can extend a release to a nearby divider. */
    private static boolean clearBassTail(ScorePageInterpretation score, int measure, int staff,
            float left, float right, float limit) {
        boolean present = false;
        for (var note : score.notes()) {
            if (note.measureIndex() != measure || note.staffIndex() != staff) continue;
            if (left + note.positionInMeasure() * (right - left) >= limit) return false;
            present = true;
        }
        for (var rest : score.rests())
            if (rest.measureIndex() == measure && rest.staffIndex() == staff
                    && left + rest.positionInMeasure() * (right - left) >= limit) return false;
        return present;
    }

    private static boolean splitRosette(PrintedPedalGlyphs.Mark mark, byte[] ink, int width, int height, float gap) {
        int side = mark.right() - mark.left();
        if (side != mark.bottom() - mark.top() || side < 1.4f * gap || side > 2.25f * gap
                || mark.left() < 0 || mark.top() < 0 || mark.right() > width || mark.bottom() > height)
            return false;
        int radius = Math.round((side - 1) / 2.52f);
        if (radius < 5) return false;
        for (int phase = -2; phase <= 2; phase++)
            if (PrintedPedalGlyphs.eightPetals(ink, width, mark.left() + side / 2,
                    mark.top() + side / 2, radius, phase)) return true;
        return false;
    }

    private static boolean barline(
            byte[] g, int w, int h, float x, PlayingTechniqueDetector.Staff s, boolean split) {
        int top = Math.max(0, Math.round(s.top())),
                bottom = Math.min(h - 1, Math.round(s.bottom()));
        for (int xx = Math.max(0, Math.round(x - s.gap() * .8f));
                xx <= Math.min(w - 1, Math.round(x + s.gap() * .8f));
                xx++) {
            // In a slanted system the whole barline may be displaced from the nominal staff.
            int hits = 0, run = 0;
            if (split) {
                int margin = Math.round(s.gap());
                for (int y = Math.max(0, top - margin); y <= Math.min(h - 1, bottom + margin); y++) {
                    run = (g[y * w + xx] & 255) < 175 ? run + 1 : 0;
                    if (run >= (bottom - top + 1) * .95f) return true;
                }
            }
            for (int y = top; y <= bottom; y++) if ((g[y * w + xx] & 255) < 175) hits++;
            if (hits >= (bottom - top + 1) * .9f) return true;
        }
        return false;
    }
}
