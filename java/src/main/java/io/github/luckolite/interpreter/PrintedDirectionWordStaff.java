// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;

/** Bounded word-interior fallback; both positions must independently prove the same five rails. */
final class PrintedDirectionWordStaff {
    /** A raised opening character caption must align with the first attack of the top staff. */
    static ScoreNoteEvent openingCharacter(ScorePageInterpretation score,
            List<PlayingTechniqueDetector.Staff> staffs, byte[] gray, int width, int height,
            PlayingTechniqueDetector.Word word) {
        if (score.measures().isEmpty() || !ExpressiveDirectionText.openingCharacterCaption(word.text()))
            return null;
        var firstBar = score.measures().get(0);
        ScoreNoteEvent first = null;
        for (var note : score.notes()) {
            if (note.measureIndex() != 0 || note.staffIndex() != 0 || note.crossStaffBeam()
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED) continue;
            if (first == null || note.positionInMeasure() < first.positionInMeasure()) first = note;
        }
        if (first == null) return null;
        float x = (firstBar.left() + first.positionInMeasure() * (firstBar.right() - firstBar.left())) * width;
        float left = word.left() * width, right = word.right() * width;
        float top = word.top() * height, bottom = word.bottom() * height;
        if (!(0 <= left && left <= x && x <= right && right < width && 0 <= top && top < bottom))
            return null;
        for (var staff : staffs) {
            float gap = staff.gap();
            if (staff.index() != 0 || staff.count() != first.staffCount()
                    || staff.top() / height < firstBar.top() - gap / height
                    || staff.bottom() / height > firstBar.bottom() + gap / height
                    || bottom > staff.top() || staff.top() - bottom > gap * 5.5f
                    || right - left > gap * 10 || bottom - top > gap * 4) continue;
            var verified = PrintedDirectionStaff.local(staff, score.measures(), score.notes(),
                    gray, width, height, x);
            if (verified != null && Math.abs(verified.bottom() - staff.bottom()) < gap)
                return first;
        }
        return null;
    }

    static PlayingTechniqueDetector.Staff preferLedgerAttack(
            PlayingTechniqueDetector.Staff current, List<PlayingTechniqueDetector.Staff> staffs,
            List<MeasureRegion> measures, List<ScoreNoteEvent> notes, byte[] gray,
            int width, int height, PlayingTechniqueDetector.Word word) {
        float top = word.top() * height, bottom = word.bottom() * height;
        if (current.count() != 1 || top < current.bottom() || word.left() >= word.right()) return current;
        PlayingTechniqueDetector.Staff preferred = null;
        for (var staff : staffs) {
            float gap = staff.gap(), clearance = staff.top() - bottom;
            if (staff.count() != 1 || clearance < gap || clearance > gap * 4.5f) continue;
            float center = (staff.top() + staff.bottom()) * .5f / height;
            for (var note : notes) {
                if (note.staffCount() != 1 || note.crossStaffBeam()
                        || note.measureIndex() < 0 || note.measureIndex() >= measures.size()
                        || note.kind() != ScoreNoteEvent.Kind.PITCHED) continue;
                var bar = measures.get(note.measureIndex());
                if (center < bar.top() || center > bar.bottom()) continue;
                float y = note.pageY() * height;
                float x = (bar.left() + note.positionInMeasure() * (bar.right() - bar.left())) * width;
                if (x < word.left() * width || x > word.right() * width
                        || y - bottom < gap * .2f || y - bottom > gap * 2.1f
                        || y > staff.top() - gap * .7f) continue;
                var rails = PrintedDirectionStaff.local(staff, measures, notes, gray, width, height, x);
                if (rails == null || Math.abs(rails.bottom() - staff.bottom()) > gap * .7f) continue;
                if (preferred != null && Math.abs(preferred.bottom() - rails.bottom()) > gap * .7f)
                    return current;
                preferred = rails;
            }
        }
        return preferred == null ? current : preferred;
    }

    static PlayingTechniqueDetector.Staff find(
            List<PlayingTechniqueDetector.Staff> staffs,
            List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes,
            byte[] gray,
            int width,
            int height,
            PlayingTechniqueDetector.Word word) {
        float left = word.left() * width, right = word.right() * width;
        if (!Float.isFinite(left) || !Float.isFinite(right) || right <= left) return null;
        var center =
                PrintedDirectionStaff.at(
                        staffs,
                        measures,
                        notes,
                        gray,
                        width,
                        height,
                        (left + right) * .5f,
                        word.top() * height,
                        word.bottom() * height);
        if (center == null || right - left > center.gap() * 6 || right - left < center.gap() * .5f)
            return null;
        var edge =
                PrintedDirectionStaff.at(
                        staffs,
                        measures,
                        notes,
                        gray,
                        width,
                        height,
                        right,
                        word.top() * height,
                        word.bottom() * height);
        if (edge == null
                || center.index() != edge.index()
                || center.count() != edge.count()
                || Math.abs(center.bottom() - edge.bottom()) > center.gap() * .2f
                || Math.abs(center.gap() - edge.gap()) > center.gap() * .08f) return null;
        return center;
    }

    /** A high gradual tempo marking can share the baseline of a proved restoration. */
    static PlayingTechniqueDetector.Staff nearRestoration(
            List<PlayingTechniqueDetector.Word> words, List<PlayingTechniqueDetector.Staff> staffs,
            List<MeasureRegion> measures, List<ScoreNoteEvent> notes, byte[] gray,
            int width, int height, PlayingTechniqueDetector.Word word) {
        float left = word.left() * width, right = word.right() * width;
        float top = word.top() * height, bottom = word.bottom() * height;
        if (left >= right || top >= bottom) return null;
        PlayingTechniqueDetector.Staff result = null;
        PlayingTechniqueDetector.Word restoration = null;
        for (var next : words) {
            if (next.left() <= word.right() || next.left() - word.right() > .45f
                    || ExpressiveDirectionText.parse(next.text()).stream()
                            .noneMatch(direction -> direction.kind() == ScoreExpressiveEvent.Kind.A_TEMPO)) continue;
            var staff = PrintedDirectionStaff.at(staffs, measures, notes, gray, width, height,
                    next.left() * width, next.top() * height, next.bottom() * height);
            if (staff == null)
                staff = nearTempoWord(staffs, measures, notes, gray, width, height, next);
            if (staff == null || staff.count() != 1 || right - left > staff.gap() * 6
                    || Math.abs(next.bottom() * height - bottom) > staff.gap() * .45f
                    || Math.abs(next.top() * height - top) > staff.gap() * .75f
                    || staff.top() - bottom <= staff.gap() * 4.5f
                    || staff.top() - bottom > staff.gap() * 8f) continue;
            var first = PrintedDirectionStaff.local(staff, measures, notes, gray, width, height, left);
            var second = PrintedDirectionStaff.local(staff, measures, notes, gray, width, height,
                    left + (right - left) * .875f);
            if (first == null || second == null
                    || Math.abs(first.bottom() - second.bottom()) > staff.gap() * .4f) continue;
            if (restoration != null) {
                float overlap = Math.min(restoration.right(), next.right()) - Math.max(restoration.left(), next.left());
                float shorter = Math.min(restoration.right() - restoration.left(), next.right() - next.left());
                if (overlap < shorter * .6f || Math.abs(result.bottom() - first.bottom()) > staff.gap() * .4f)
                    return null;
            }
            restoration = next;
            result = first;
        }
        return result;
    }

    // Some OCR boxes include the top staff line. Require a horizontal band of
    // paper below the lettering, then re-run the same local staff proofs.
    private static int captionBottom(PlayingTechniqueDetector.Word word, byte[] gray, int width, int height) {
        int left = Math.round(word.left() * width), right = Math.round(word.right() * width);
        int top = Math.round(word.top() * height), bottom = Math.round(word.bottom() * height);
        int h = bottom - top, w = right - left;
        if (gray == null || gray.length != (long) width * height || left < 0 || right > width
                || top < 0 || bottom >= height || h < 10 || w < h || w > 5 * h) return -1;
        int blank = 0;
        boolean rail = false;
        for (int y = bottom; y >= bottom - h / 3; y--) {
            int count = 0;
            for (int x = left; x < right; x++)
                if ((gray[y * width + x] & 255) < 144) count++;
            if (count == 0) blank++;
            else if (blank >= 2 && rail) return y;
            else {
                if (blank != 0) return -1;
                if (count >= .35f * w) rail = true;
            }
        }
        return -1;
    }

    /** A short tempo instruction can straddle an interruption in the staff scan. */
    static PlayingTechniqueDetector.Staff nearTempoWord(
            List<PlayingTechniqueDetector.Staff> staffs,
            List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes,
            byte[] gray,
            int width,
            int height,
            PlayingTechniqueDetector.Word word) {
        var owner = tempoOwner(staffs, measures, notes, gray, width, height, word);
        if (owner != null) return owner;
        int bottom = captionBottom(word, gray, width, height);
        if (bottom < 0) return null;
        var tight = new PlayingTechniqueDetector.Word(word.text(), word.left(), word.top(),
                word.right(), bottom / (float) height, word.admission());
        var local = tempoOwner(staffs, measures, notes, gray, width, height, tight);
        return local != null && Math.abs(local.top() - word.bottom() * height) <= .25f * local.gap()
                ? local : null;
    }

    private static PlayingTechniqueDetector.Staff tempoOwner(
            List<PlayingTechniqueDetector.Staff> staffs, List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes, byte[] gray, int width, int height,
            PlayingTechniqueDetector.Word word) {
        float left = word.left() * width, span = (word.right() - word.left()) * width;
        if (!Float.isFinite(left) || !Float.isFinite(span) || span <= 0) return null;
        float top = word.top() * height, bottom = word.bottom() * height;
        PlayingTechniqueDetector.Staff proof = null;
        float firstX = 0;
        boolean corroborated = false;
        for (float offset : new float[] {.5f, .625f, .125f, .875f, 1, -.5f, -.75f}) {
            float x = left + span * offset;
            var owner = PrintedDirectionStaff.at(
                    staffs, measures, notes, gray, width, height, x, top, bottom);
            if (owner == null || span > owner.gap() * 8 || span < owner.gap() * .5f
                    || bottom > owner.top() - owner.gap() * .25f) continue;
            if (proof == null) {
                proof = owner;
                firstX = x;
                continue;
            }
            if (proof.index() != owner.index() || proof.count() != owner.count()
                    || Math.abs(proof.bottom() - owner.bottom()) > proof.gap() * .35f
                    || Math.abs(proof.gap() - owner.gap()) > proof.gap() * .08f) return null;
            if (Math.abs(x - firstX) >= proof.gap() * .5f) corroborated = true;
        }
        if (corroborated) return proof;
        var dense = denseTempoEntry(staffs, measures, notes, gray, width, height, word);
        if (dense != null && proof != null && (dense.index() != proof.index()
                || dense.count() != proof.count() || Math.abs(dense.bottom()-proof.bottom()) > proof.gap()*.35f
                || Math.abs(dense.gap()-proof.gap()) > proof.gap()*.08f)) return null;
        return dense;
    }

    /** A chord can cover the contrast on one side of a rule. A tempo word above
     * an attack can still own five continuous, independently spaced dark rules. */
    private static PlayingTechniqueDetector.Staff denseTempoEntry(
            List<PlayingTechniqueDetector.Staff> staffs, List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes, byte[] gray, int width, int height,
            PlayingTechniqueDetector.Word word) {
        float left = word.left()*width, right = word.right()*width;
        if (gray == null || gray.length != (long) width*height || left < 0 || right > width
                || word.top() < 0 || word.bottom() > 1 || word.top() >= word.bottom()
                || !ScoreDynamicsDetector.containsInk(word, gray, width, height)) return null;
        PlayingTechniqueDetector.Staff result = null;
        for (var staff : staffs) {
            float gap = staff.gap(), clearance = staff.top()-word.bottom()*height;
            if (staff.index() != 0 || !FaintDirectionRails.valid(gray, width, height, left, staff.bottom(), gap)
                    || clearance < gap*.25f || clearance > gap*4.5f
                    || right-left < gap || right-left > gap*Math.min(14, 1.6f*word.text().strip().length())) continue;
            boolean attack = false;
            for (var note : notes) {
                if (note.staffIndex() != staff.index() || note.staffCount() != staff.count()
                        || note.measureIndex() < 0 || note.measureIndex() >= measures.size()
                        || note.kind() != ScoreNoteEvent.Kind.PITCHED || note.crossStaffBeam()
                        || note.tiedFromPrevious() || ScoreNoteTiming.grace(note)) continue;
                var bar = measures.get(note.measureIndex());
                float x = (bar.left() + note.positionInMeasure()*(bar.right()-bar.left()))*width;
                float floor = note.pageY()*height + note.staffStep()*gap*.5f;
                if (x >= left-gap*.4f && x <= Math.min(right+gap*.4f, left+2*gap)
                        && Math.abs(floor-staff.bottom()) <= gap*.5f) {
                    attack = true;
                    break;
                }
            }
            if (!attack) continue;
            int center = Math.round(left), radius = Math.round(3.5f*gap);
            if (center < radius || center+radius >= width) continue;
            int[] columns = new int[2*radius+1];
            for (int i = 0; i < columns.length; i++) columns[i] = center-radius+i;
            var rails = StaffPitchRasterEvidence.broadStraightPitch(gray, columns.length, height,
                    staff.bottom(), gap, false, null, 169, 20, columns, width);
            if (rails == null || !continuous(gray, width, height, center, radius, rails)) continue;
            if (result != null) return null;
            result = new PlayingTechniqueDetector.Staff(
                    rails[0]-4*rails[1], rails[0], rails[1], staff.index(), staff.count());
        }
        return result;
    }

    private static boolean continuous(byte[] gray, int width, int height, int center, int radius,
            float[] rails) {
        int band = Math.max(1, Math.round(rails[1]*.08f)), flank = Math.round(rails[1]*.3f);
        for (int line = 0; line < 5; line++) {
            int y = Math.round(rails[0]-line*rails[1]);
            if (y-band < flank || y+band+flank >= height) return false;
            for (int side = -1; side <= 1; side += 2) {
                int dark = 0, contrast = 0;
                for (int dx = 1; dx <= radius; dx++) {
                    int best = 255, at = 0;
                    for (int dy = -band; dy <= band; dy++) {
                        int i = (y+dy)*width + center + side*dx;
                        if ((gray[i] & 255) < best) { best = gray[i] & 255; at = i; }
                    }
                    if (best >= 170) continue;
                    dark++;
                    if ((gray[at-flank*width] & 255) > best+20
                            && (gray[at+flank*width] & 255) > best+20) contrast++;
                }
                if (dark < radius*.94f || contrast < radius*.33f) return false;
            }
        }
        return true;
    }

    /** A word almost touching a rail can fall outside nominal staff ownership.
     * Require a local written head and all five staff lines before rebinding it. */
    static PlayingTechniqueDetector.Staff relativeCaptionStaff(
            ScorePageInterpretation score, List<PlayingTechniqueDetector.Staff> staffs,
            PlayingTechniqueDetector.Word word, byte[] gray, int width, int height) {
        PlayingTechniqueDetector.Staff best = null;
        float distance = Float.MAX_VALUE;
        boolean tied = false;
        for (var staff : staffs) {
            float top = word.top() * height, bottom = word.bottom() * height;
            if (top > staff.bottom() + staff.gap() * 4 || bottom < staff.top() - staff.gap() * 4) continue;
            var local = PrintedDirectionStaff.local(
                    staff, score.measures(), score.notes(), gray, width, height, word.left() * width);
            if (local == null) continue;
            float gap = local.gap();
            float space = Math.max(local.top() - bottom, top - local.bottom()) / gap;
            if (space < -.5f || space > 2.5f || bottom - top < gap * .55f) continue;
            float rank = Math.max(0, space);
            if (rank < distance - .25f) {
                best = local;
                distance = rank;
                tied = false;
            } else if (Math.abs(rank - distance) <= .25f
                    && (Math.abs(local.bottom() - best.bottom()) > gap || best.index() != local.index()
                            || best.count() != local.count())) tied = true;
        }
        return tied ? null : best;
    }
}
