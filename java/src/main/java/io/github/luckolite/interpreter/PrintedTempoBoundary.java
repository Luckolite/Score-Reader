// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;

/** Proves a printed tempo direction belongs to a written measure boundary. */
record PrintedTempoBoundary(int measure, PlayingTechniqueDetector.Staff staff, float rank) {
    static PrintedTempoBoundary tempoBarline(
            ScorePageInterpretation score, List<PlayingTechniqueDetector.Staff> staffs,
            PlayingTechniqueDetector.Word word, byte[] gray, int width, int height, boolean sectional) {
        if (gray == null || width <= 0 || height <= 0 || gray.length != (long) width * height
                || !(word.left() >= 0 && word.right() <= 1 && word.right() > word.left()
                        && word.top() >= 0 && word.bottom() <= 1 && word.bottom() > word.top()))
            return null;
        float x = word.left() * width, top = word.top() * height, bottom = word.bottom() * height;
        float headerAllowance = sectional && ExpressiveDirectionText.tempoPartCaption(word.text()) ? 3.15f : 3;
        float middle = (top + bottom) * .5f;
        PrintedTempoBoundary best = null;
        boolean tied = false;
        var measures = score.measures();
        List<RawStaffLineDetector.StaffLines> rawRows = null;
        for (var staff : staffs) {
            float gap = staff.gap();
            if (!(gap >= 6) || staff.count() <= staff.index()) continue;
            float distance;
            if (middle < staff.top() && bottom <= staff.top() + gap * .3f)
                distance = Math.max(0, staff.top() - bottom);
            else if (middle > staff.bottom() && top >= staff.bottom() - gap * .3f)
                distance = Math.max(0, top - staff.bottom());
            else continue;
            if (distance > gap * 5.6f) continue;
            float center = (staff.top() + staff.bottom()) * .5f / height;
            for (int i = 0; i < measures.size(); i++) {
                var bar = measures.get(i);
                if (i > 0 && bar.equals(measures.get(i - 1))) continue;
                if (center < bar.top() || center > bar.bottom()) continue;
                // A below-staff word without a written onset must use the printed-rest proof.
                if (PrintedExpressionPolicy.REQUIRE_WRITTEN_TEMPO_ENTRY
                        && middle > staff.bottom() && !sectional
                        && !hasWrittenEntry(score, i)) continue;
                float left = bar.left() * width, right = bar.right() * width;
                float offset = x - left;
                boolean overHeader = offset < -gap * 1.6f;
                if (overHeader && !(i == 0 && sectional && offset >= -gap * 3.5f
                        && bottom <= staff.top() - gap * .7f && word.right() * width > left + gap * 3
                        && localOpening(score, staff, gray, width, height, left + gap, bottom))) continue;
                if (word.right() * width <= left
                        || offset > (right - left) * .24f) continue;
                if (offset > gap * headerAllowance
                        && (!sectional || offset > gap * 6 || !PrintedTempoExpressionEvidence.nearFirstWrittenColumn(score, i, x, width, gap)))
                    continue;
                float probe = Math.max(left + gap, Math.min(x, right - gap));
                var rails = PrintedDirectionStaff.printedRules(
                        gray, width, height, probe, staff.bottom(), gap);
                if (rails == null || Math.abs(rails[0] - staff.bottom()) > gap * .6f
                        || Math.abs(rails[1] - gap) > gap * .15f) {
                    if (rawRows == null) rawRows = RawStaffLineDetector.detect(gray, width, height);
                    if (!PrintedTempoExpressionEvidence.restorationRails(rawRows, staff, gray, width, height, probe)
                            && !(sectional && i == 0 && localOpening(score, staff, gray, width, height, probe, bottom))) continue;
                }
                float rank = (distance + Math.abs(offset) * .6f) / gap;
                // A sectional caption can sit closer to the previous system.
                // Prefer the header it spans if both its edge and its first attack align.
                if (sectional && staff.index() == 0 && bottom <= staff.top()
                        && Math.abs(offset) <= .5f * gap
                        && PrintedTempoExpressionEvidence.startsSystem(score, i)
                        && PrintedTempoExpressionEvidence.nearFirstWrittenColumn(
                                score, i, (word.left() + word.right()) * width * .5f, width, gap))
                    rank -= 1;

                if (best == null || rank < best.rank() - .15f) {
                    best = new PrintedTempoBoundary(i, staff, rank);
                    tied = false;
                } else if (Math.abs(rank - best.rank()) <= .15f && i != best.measure()) {
                    tied = true;
                }
            }
        }
        return tied ? null : best;
    }

    // Perspective can move the opening bar several spaces from the nominal
    // system level. Require the local five rules and the first attack to agree.
    private static boolean localOpening(ScorePageInterpretation score, PlayingTechniqueDetector.Staff staff,
            byte[] gray, int width, int height, float x, float bottom) {
        if (staff.index() != 0 || score.firstMeasureNumber() > 1) return false;
        var bar = score.measures().get(0);
        var local = PrintedDirectionStaff.local(staff, score.measures(), score.notes(), gray, width, height, x);
        if (local == null || bottom > local.top() || local.top() - bottom > local.gap() * 5.6f) return false;
        for (var note : score.notes()) {
            if (note.measureIndex() != 0 || note.staffIndex() != 0 || note.staffCount() != staff.count()
                    || note.crossStaffBeam() || note.kind() != ScoreNoteEvent.Kind.PITCHED) continue;
            float nx = (bar.left() + note.positionInMeasure() * (bar.right() - bar.left())) * width;
            if (Math.abs(nx - x) > local.gap() * 10) continue;
            float floor = note.pageY() * height + note.staffStep() * local.gap() * .5f;
            if (Math.abs(floor - local.bottom()) <= .45f * local.gap()) return true;
        }
        return false;
    }

    private static boolean hasWrittenEntry(ScorePageInterpretation score, int measure) {
        for (var note : score.notes()) if (note.measureIndex() == measure) return true;
        for (var rest : score.rests()) if (rest.measureIndex() == measure) return true;
        return false;
    }

    // A padded OCR box can start over the clef even when the first letter
    // aligns with the opening bar. Retry only with the observed ink bounds.
    static PrintedTempoBoundary paddedOpening(ScorePageInterpretation score,
            List<PlayingTechniqueDetector.Staff> staffs, PlayingTechniqueDetector.Word word,
            List<PlayingTechniqueDetector.Word> words, byte[] gray, int w, int h) {
        if (staffs.size() < 3 || staffs.size() > 8 || score.measures().isEmpty()
                || score.firstMeasureNumber() > 1 || gray == null || gray.length != (long)w*h
                || w <= 0 || h <= 0 || !word.text().strip().matches("[A-Z][a-z]{3,15}[.]")
                || score.tempoChanges().stream().anyMatch(change -> change.measureIndex() == 0)
                || score.expressiveEvents().stream().anyMatch(e -> e.kind() == ScoreExpressiveEvent.Kind.TEMPO_MARKING)
                || !(word.left() > 0 && word.right() < 1 && word.top() > 0 && word.bottom() < 1)) return null;
        var staff = staffs.get(0);
        float gap = staff.gap(), origin = score.measures().get(0).left()*w;
        int left = Math.round(word.left()*w), right = Math.round(word.right()*w);
        int top = Math.round(word.top()*h), bottom = Math.round(word.bottom()*h);
        if (staff.index() != 0 || staff.count() != staffs.size() || !(gap >= 8 && gap <= 32)
                || origin-left < 1.6f*gap || origin-left > 3*gap
                || right-origin < 3*gap || right-left > 18*gap
                || bottom < staff.top()-gap || bottom > staff.top()+.35f*gap
                || bottom-top < 2*gap || bottom-top > 5.5f*gap
                || score.notes().stream().noneMatch(n -> n.measureIndex() == 0)) return null;
        // A neighboring title fragment or metronome indication rules out
        // treating this as an isolated tempo label.
        for (var other : words) {
            if (other.equals(word) || other.bottom() <= word.top() || other.top() >= word.bottom()) continue;
            if (other.left()*w < right+5*gap && other.right()*w > left-3*gap) return null;
        }
        int first = right, last = left, runs = 0, bottomInk = top;
        boolean inside = false;
        int stop = Math.min(bottom, Math.round(staff.top()-.25f*gap));
        for (int x = left; x < right; x++) {
            int hits = 0;
            for (int y = top; y < stop; y++) if ((gray[y*w+x]&255) < 165) {
                hits++;
                bottomInk = Math.max(bottomInk,y);
            }
            boolean ink = hits >= .3f*gap;
            if (ink && !inside) runs++;
            if (ink) { first = Math.min(first,x); last = x; }
            inside = ink;
        }
        if (runs < 3 || bottomInk < staff.top()-1.2f*gap || first-left < .45f*gap || first-left > 1.6f*gap
                || last-first < .7f*(right-left)) return null;
        var tight = new PlayingTechniqueDetector.Word(word.text(), first/(float)w, word.top(),
                (last+1f)/w, (bottomInk+1f)/h, word.admission());
        var boundary = tempoBarline(score, staffs, tight, gray, w, h, true);
        return boundary != null && boundary.measure() == 0 && boundary.staff() == staff ? boundary : null;
    }

}
