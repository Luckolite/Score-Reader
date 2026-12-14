// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;

/** Reattaches a printed mark only when its local optical proof agrees with the retained pitch. */
final class PrintedLocalAccidentalInk {
    private PrintedLocalAccidentalInk() {}

    /** A proved flag on the previous shaft can supply a natural-shaped slice of ink. */
    static boolean flagAlias(ScorePageInterpretation score, int owner,
            byte[] raw, byte[] gray, int width, int height) {
        var notes = score.notes();
        var note = notes.get(owner);
        if (note.staffCount() < 2 || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                || (note.articulations() & NoteOrnament.GRACE) != 0) return false;
        var bar = score.measures().get(note.measureIndex());
        float x = headX(bar, note, width), y = note.pageY() * height;
        float nearest = Float.NEGATIVE_INFINITY;
        ScoreNoteEvent previous = null;
        for (int i = Math.max(0, owner - 8); i < owner; i++) {
            var other = notes.get(i);
            if (other.staffIndex() != note.staffIndex() || other.staffCount() != note.staffCount()
                    || other.measureIndex() != note.measureIndex() || other.kind() != ScoreNoteEvent.Kind.PITCHED)
                continue;
            float otherX = headX(bar, other, width);
            if (otherX < x - 4 && otherX > nearest) {
                previous = other;
                nearest = otherX;
            }
        }
        if (previous == null || previous.stemDirection() != 1 || previous.beamCount() != 2
                || previous.crossStaffBeam() || (previous.articulations() & NoteOrnament.GRACE) != 0) return false;
        int steps = note.staffStep() - previous.staffStep();
        if (steps < 3 || steps > 7 || previous.clefBottomDiatonic() != note.clefBottomDiatonic()) return false;
        float previousY = previous.pageY() * height, gap = 2 * (previousY - y) / steps;
        if (gap < 10 || gap > 25 || x - nearest < gap * 2.65f || x - nearest > gap * 3.45f) return false;
        return onlyPreviousFlag(gray, width, height, nearest, previousY, x, y, gap)
                && (gray == raw || onlyPreviousFlag(raw, width, height, nearest, previousY, x, y, gap));
    }

    private static boolean onlyPreviousFlag(byte[] ink, int width, int height, float headX, float headY,
            float noteX, float noteY, float gap) {
        var shaft = PairedTremoloInk.stem(ink, width, height, headX, headY, gap, 1);
        if (shaft == null || ShortDownstemGrace.upFlag(ink, width, height, headX, headY, shaft.x(), gap) == 0)
            return false;
        int left = Math.round(shaft.x() + gap * 1.12f), right = Math.round(noteX - gap * .62f);
        int top = Math.round(noteY - gap * 1.55f), bottom = Math.round(noteY + gap * 1.55f);
        if (left < 0 || right >= width || right - left < gap * .65f || top < 0 || bottom >= height)
            return false;
        // The open space to the right of the curved flag has no independent natural spine.
        for (int x = left; x <= right; x++) {
            int run = 0;
            for (int y = top; y <= bottom; y++) {
                if ((ink[y * width + x] & 255) >= 155) run = 0;
                else if (++run >= gap * .85f) return false;
            }
        }
        return true;
    }

    static List<SourceLocalAccidental.ProvedMark> find(ScorePageInterpretation score,
            IntPredicate alreadyPrinted, byte[] raw, byte[] gray, int width, int height) {
        if (width <= 0 || height <= 0 || raw == null || gray == null
                || raw.length != (long) width * height || gray.length != raw.length
                || score.notes().size() > 4096) return List.of();
        var notes = score.notes();
        var proved = new ArrayList<SourceLocalAccidental.ProvedMark>();
        for (int owner = 0; owner < notes.size(); owner++) {
            var note = notes.get(owner);
            if (alreadyPrinted.test(owner)) continue;
            if (note.staffCount() > 1) {
                if (pairedOctaveSharp(score, owner, alreadyPrinted, raw, gray, width, height))
                    proved.add(new SourceLocalAccidental.ProvedMark(note, ScoreNoteEvent.ACCIDENTAL_SHARP, false));
                else if (printedOctaveNatural(score, owner, raw, gray, width, height))
                    proved.add(new SourceLocalAccidental.ProvedMark(note, ScoreNoteEvent.ACCIDENTAL_NATURAL, false));
                continue;
            }
            if (!eligible(note)) continue;
            var bar = score.measures().get(note.measureIndex());
            float gap = (bar.bottom() - bar.top()) * height / 8.2f;
            if (gap < 9 || gap > 27) continue;
            float x = headX(bar, note, width);
            float y = note.pageY() * height;
            float clearance = Float.NEGATIVE_INFINITY;
            if (owner > 0 && notes.get(owner - 1).measureIndex() == note.measureIndex())
                clearance = headX(bar, notes.get(owner - 1), width) + gap * .32f;
            if (clearance >= x - gap
                    || owner + 1 < notes.size() && notes.get(owner + 1).measureIndex() == note.measureIndex()
                            && headX(bar, notes.get(owner + 1), width) - x < gap * .65f) continue;
            int sign = note.writtenAccidental();
            if ((note.articulations() & NoteOrnament.GRACE) != 0) {
                if (sign == ScoreNoteEvent.ACCIDENTAL_SHARP
                        && (note.articulations() & NoteOrnament.GRACE_SLASH) != 0
                        && owner + 1 < notes.size() && samePitchLane(note, notes.get(owner + 1))
                        && compactSharp(gray, width, height, x, y, gap, clearance)
                        && (gray == raw || compactSharp(raw, width, height, x, y, gap, clearance)))
                    proved.add(new SourceLocalAccidental.ProvedMark(note, sign, false));
                continue;
            }
            boolean afterGrace = owner > 0 && samePitchLane(note, notes.get(owner - 1))
                    && (notes.get(owner - 1).articulations() & NoteOrnament.GRACE) != 0;
            if (switch (sign) {
                case ScoreNoteEvent.ACCIDENTAL_SHARP ->
                        agree(raw, gray, width, height, x, y, gap, clearance, 1.95f, .86f, sign)
                        || agree(raw, gray, width, height, x, y, gap, clearance, 2.25f, 1.05f, sign)
                        || note.tiedFromPrevious() && agree(raw, gray, width, height, x, y, gap,
                                clearance, 1.65f, .95f, sign)
                        || afterGrace && agree(raw, gray, width, height, x, y, gap * .85f, clearance,
                                2.05f, .70f, sign);
                case ScoreNoteEvent.ACCIDENTAL_NATURAL ->
                        agree(raw, gray, width, height, x, y, gap, clearance, 1.95f, 1.05f, sign)
                        || agree(raw, gray, width, height, x, y, gap, clearance, 2.55f, .86f, sign)
                        || agree(raw, gray, width, height, x, y, gap, clearance, 1.75f, 1.08f, sign);
                case ScoreNoteEvent.ACCIDENTAL_FLAT ->
                        agree(raw, gray, width, height, x, y, gap, clearance, 2.65f, .70f, sign)
                        || agree(raw, gray, width, height, x, y, gap, clearance, 1.95f, .70f, sign);
                default -> false;
            }) proved.add(new SourceLocalAccidental.ProvedMark(note, sign, false));
        }
        return proved;
    }

    /** A lower natural can cancel a different alteration from the note an octave above. */
    private static boolean printedOctaveNatural(ScorePageInterpretation score, int owner,
            byte[] raw, byte[] gray, int width, int height) {
        var notes = score.notes();
        var lower = notes.get(owner);
        if (lower.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_NATURAL
                || raw == gray || !octaveBeamHead(lower)) return false;
        var bar = score.measures().get(lower.measureIndex());
        float x = headX(bar, lower, width), y = lower.pageY() * height;
        for (int i = Math.max(0, owner - 1); i <= Math.min(owner + 1, notes.size() - 1); i++) {
            var upper = notes.get(i);
            if (upper.measureIndex() != lower.measureIndex() || upper.staffIndex() != lower.staffIndex()
                    || upper.staffCount() != lower.staffCount() || !octaveBeamHead(upper)
                    || upper.clefBottomDiatonic() != lower.clefBottomDiatonic()
                    || upper.staffStep() - lower.staffStep() != 7) continue;
            float gap = (y - upper.pageY() * height) / 3.5f;
            if (gap < 10 || gap > 26 || Math.abs(headX(bar, upper, width) - x) > gap * .18f) continue;
            float clearance = bar.left() * width;
            for (int j = Math.min(owner, i) - 1; j >= 0; j--) {
                var prior = notes.get(j);
                if (prior.measureIndex() != lower.measureIndex()) break;
                if (prior.staffIndex() != lower.staffIndex()) continue;
                clearance = headX(bar, prior, width) + gap * .6f;
                break;
            }
            return provesCloseNatural(raw, gray, width, height, x, y, gap, clearance);
        }
        return false;
    }

    private static boolean octaveBeamHead(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && note.beamCount() == 1 && note.stemDirection() == -1 && !note.crossStaffBeam()
                && !note.tiedFromPrevious() && !ScoreNoteTiming.grace(note);
    }

    private static boolean pairedOctaveSharp(ScorePageInterpretation score, int owner,
            IntPredicate alreadyPrinted, byte[] raw, byte[] gray, int width, int height) {
        var note = score.notes().get(owner);
        if (note.kind() != ScoreNoteEvent.Kind.PITCHED || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                || note.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP
                || (note.articulations() & NoteOrnament.GRACE) != 0) return false;
        var bar = score.measures().get(note.measureIndex());
        float x = headX(bar, note, width), y = note.pageY() * height;
        for (int i = Math.max(0, owner - 8); i < Math.min(score.notes().size(), owner + 9); i++) {
            var other = score.notes().get(i);
            if (!alreadyPrinted.test(i) || other.measureIndex() != note.measureIndex()
                    || other.staffIndex() != note.staffIndex() || other.staffCount() != note.staffCount()
                    || other.kind() != ScoreNoteEvent.Kind.PITCHED
                    || other.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP
                    || Math.abs(other.diatonicPitchIdentity() - note.diatonicPitchIdentity()) != 7
                    || (other.articulations() & NoteOrnament.GRACE) != 0) continue;
            float otherX = headX(bar, other, width), otherY = other.pageY() * height;
            float gap = Math.abs(otherY - y) / 3.5f;
            if (gap < 9 || gap > 27 || Math.abs(x - otherX) > gap * .15f) continue;
            int sharp = ScoreNoteEvent.ACCIDENTAL_SHARP;
            if (agree(raw, gray, width, height, x, y, gap, Float.NEGATIVE_INFINITY, 2.1f, 1.05f, sharp)
                    && agree(raw, gray, width, height, otherX, otherY, gap, Float.NEGATIVE_INFINITY,
                            2.1f, 1.05f, sharp)) return true;
        }
        return false;
    }

    /** A ledger head can sit close to the natural's lower right spine. */
    static boolean provesCloseNatural(byte[] raw, byte[] gray, int width, int height,
            float x, float y, float gap, float clearance) {
        return agree(raw, gray, width, height, x, y, gap, clearance, 1.95f, .80f,
                ScoreNoteEvent.ACCIDENTAL_NATURAL);
    }

    private static boolean eligible(ScoreNoteEvent note) {
        int sign = note.writtenAccidental();
        return note.staffCount() == 1 && note.kind() == ScoreNoteEvent.Kind.PITCHED
                && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && (sign == ScoreNoteEvent.ACCIDENTAL_FLAT || sign == ScoreNoteEvent.ACCIDENTAL_NATURAL
                        || sign == ScoreNoteEvent.ACCIDENTAL_SHARP);
    }

    private static boolean samePitchLane(ScoreNoteEvent a, ScoreNoteEvent b) {
        return a.measureIndex() == b.measureIndex() && a.staffIndex() == b.staffIndex()
                && a.staffCount() == b.staffCount() && a.diatonicPitchIdentity() == b.diatonicPitchIdentity();
    }

    /** Tiny crossed sharps can have their clear center struck through by the staff. */
    private static boolean compactSharp(byte[] gray, int width, int height, float x, float y,
            float gap, float clearance) {
        int start = Math.max(Math.round(x - gap * 1.42f), (int) Math.ceil(clearance));
        int end = Math.round(x - gap * .36f);
        if (start < 2 || end + 2 >= width || y - gap < 2 || y + gap >= height - 2) return false;
        boolean[] stems = new boolean[Math.max(0, end - start + 1)];
        for (int c = start; c <= end; c++)
            stems[c - start] = shaftInk(gray, width, c, y, gap, -.86f, -.55f)
                    && shaftInk(gray, width, c, y, gap, .46f, .69f);
        for (int left = start; left < end; left++) {
            if (!stems[left - start]) continue;
            for (int right = left + Math.round(gap * .26f);
                    right <= Math.min(end, left + Math.round(gap * .53f)); right++) {
                if (stems[right - start] && pairedMiniatureBars(gray, width, height, left, right, y, gap))
                    return true;
            }
        }
        return false;
    }

    private static boolean shaftInk(byte[] gray, int width, int x, float y,
            float gap, float from, float to) {
        int support = 0;
        for (int row = Math.round(y + from * gap); row <= Math.round(y + to * gap); row++) {
            int pixel = row * width + x;
            if ((gray[pixel - 1] & 255) < 172 || (gray[pixel] & 255) < 172
                    || (gray[pixel + 1] & 255) < 172) support++;
        }
        return support >= 3;
    }

    private static boolean pairedMiniatureBars(byte[] gray, int width, int height, int left, int right,
            float y, float gap) {
        for (float slope : new float[] {.30f, .42f, .55f}) {
            for (int upper = Math.round(y - gap * .63f); upper <= y - gap * .24f; upper++) {
                if (!miniatureBar(gray, width, left, right, upper, slope)) continue;
                int start = Math.max(Math.round(y + gap * .10f), upper + Math.round(gap * .51f));
                int end = Math.min(Math.round(y + gap * .54f), upper + Math.round(gap * .93f));
                for (int lower = start; lower <= end; lower++) {
                    if (!miniatureBar(gray, width, left, right, lower, slope)) continue;
                    int middle = (upper + lower) / 2;
                    int x = (left + right) / 2;
                    if ((gray[middle * width + x] & 255) >= 171
                            || FlagRootStaffRule.matches(gray, width, height, middle, x, gap, 155))
                        return true;
                }
            }
        }
        return false;
    }

    private static boolean miniatureBar(byte[] gray, int width, int left, int right,
            int center, float slope) {
        int misses = 0;
        for (int x = left - 1; x <= right + 1; x++) {
            int y = Math.round(center - slope * (x - (left + right) * .5f));
            int i = y * width + x;
            if ((gray[i - width] & 255) < 160 || (gray[i] & 255) < 160
                    || (gray[i + width] & 255) < 160) continue;
            if (x == left - 1 || x == right + 1 || ++misses > 1) return false;
        }
        return true;
    }

    private static float headX(MeasureRegion bar, ScoreNoteEvent note, int width) {
        return (bar.left() + (bar.right() - bar.left()) * note.positionInMeasure()) * width;
    }

    private static boolean agree(byte[] raw, byte[] gray, int width, int height,
            float x, float y, float gap, float clearance, float leftGaps, float rightGaps, int sign) {
        int left = Math.max(Math.round(x - leftGaps * gap), (int) Math.ceil(clearance));
        int right = Math.round(x - rightGaps * gap);
        if (left < 0 || right >= width || right - left < gap * .65f) return false;
        return proves(gray, width, height, x, y, gap, left, right, sign)
                && (raw == gray || proves(raw, width, height, x, y, gap, left, right, sign));
    }

    private static boolean proves(byte[] gray, int width, int height, float x, float y, float gap,
            int left, int right, int sign) {
        return switch (sign) {
            case ScoreNoteEvent.ACCIDENTAL_SHARP ->
                    OmrScoreInterpreter.provesBoundedSharpInk(gray, width, height, x, y, gap, left, right);
            case ScoreNoteEvent.ACCIDENTAL_NATURAL ->
                    OmrScoreInterpreter.provesBoundedNaturalInk(gray, width, height, x, y, gap, left, right);
            case ScoreNoteEvent.ACCIDENTAL_FLAT ->
                    OmrScoreInterpreter.provesBoundedFlatInk(gray, width, height, y, gap, left, right);
            default -> false;
        };
    }
}
