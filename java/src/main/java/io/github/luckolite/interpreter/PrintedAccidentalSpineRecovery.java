// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;

/** Retains literal naturals and sharps proved independently of their already decoded pitch. */
final class PrintedAccidentalSpineRecovery {
    private PrintedAccidentalSpineRecovery() {}

    /** A faint natural in the upper voice can outlast the lower voice's intervening attacks. */
    private static int tiedNaturalOwner(ScorePageInterpretation score, int end,
            byte[] raw, byte[] gray, int width, int height) {
        var notes = score.notes();
        var b = notes.get(end);
        if (raw == gray || !upperQuarter(b, false) || b.measureIndex() <= 0
                || b.measureIndex() >= score.measures().size() || b.positionInMeasure() > .2f) return -1;
        boolean intervening = false;
        for (int j = end - 1; j >= 0; j--) {
            var a = notes.get(j);
            if (a.measureIndex() < b.measureIndex() - 1) break;
            if (a.staffIndex() != 0) continue;
            // Sorting by x may put a simultaneous downstem just before the tie target.
            if (a.measureIndex() == b.measureIndex() && a.staffStep() < b.staffStep()
                    && a.stemDirection() == -1 && a.beamCount() > 0
                    && Math.abs(a.positionInMeasure() - b.positionInMeasure()) < .025f) continue;
            if (a.measureIndex() != b.measureIndex() - 1) break;
            if (a.staffStep() < b.staffStep() && a.stemDirection() <= 0 && a.beamCount() > 0) {
                intervening |= a.positionInMeasure() > .8f;
                continue;
            }
            if (!intervening || !upperQuarter(a, true) || a.positionInMeasure() < .4f
                    || a.positionInMeasure() > .92f || a.diatonicPitchIdentity() != b.diatonicPitchIdentity()
                    || a.staffStep() != b.staffStep()) break;
            var left = score.measures().get(a.measureIndex());
            var right = score.measures().get(b.measureIndex());
            float gap = (left.bottom() - left.top()) * height / 18;
            float x = headX(left, a, width), x2 = headX(right, b, width), y = a.pageY() * height;
            // A short return between two adjacent quarters has a shallower crown.
            boolean compact = a.positionInMeasure() > .7f;
            float arcY = compact ? y + .12f * gap : y;
            if (gap < 13 || gap > 25 || x < 2 * gap || x2 >= width || y < 2.5f * gap
                    || y + 2 * gap >= height || x2 - x < (compact ? 3.8f : 8) * gap
                    || x2 - x > (compact ? 7 : 15) * gap
                    || Math.abs(b.pageY() * height - y) > .22f * gap
                    || !naturalAcrossRule(raw, width, x, y, gap) || !naturalAcrossRule(gray, width, x, y, gap)
                    || !returningTie(raw, width, x, x2, arcY, gap) || !returningTie(gray, width, x, x2, arcY, gap))
                break;
            return j;
        }
        return -1;
    }

    private static boolean upperQuarter(ScoreNoteEvent n, boolean source) {
        return n.staffCount() == 2 && n.staffIndex() == 0 && n.stemDirection() == 1
                && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.beamCount() == 0 && n.unbeamedDurationBeats() == 1 && !n.tiedFromPrevious()
                && n.augmentationDots() == 0 && n.tupletDivisor() == 1 && !n.crossStaffBeam()
                && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0 && n.octaveShift() == 0
                && n.harmonicSemitones() == 0 && !ScoreNoteTiming.grace(n)
                && (n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || source && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL);
    }

    // Both crossbars and the opposed extensions are required. A sharp has two uprights at each end.
    private static boolean naturalAcrossRule(byte[] ink, int width, float x, float y, float gap) {
        int center = Math.round(x - 1.08f * gap);
        int wing = Math.round(.2f * gap);
        for (int side : new int[] {-1, 1}) {
            int axis = center + side * wing;
            int bars = 0, extension = 0;
            for (int i = -1; i <= 1; i++) {
                int row = Math.round(y + side * .41f * gap) + i;
                if ((ink[row * width + center] & 255) < 130 && (ink[row * width + axis - side] & 255) < 160)
                    bars++;
            }
            for (int i = 0; i < 7; i++) {
                int row = Math.round(y + side * (1.08f + .06f * i) * gap);
                int tone = ink[row * width + axis] & 255;
                int other = ink[row * width + center - side * wing] & 255;
                int flank = ink[row * width + axis + side * wing] & 255;
                if (tone + 10 < Math.min(other, flank)) extension++;
            }
            if (bars < 2 || extension < 4) return false;
        }
        return true;
    }

    private static boolean returningTie(byte[] ink, int width, float start, float end, float y, float gap) {
        int hits = 0;
        for (int i = -8; i <= 8; i++) {
            float t = i / 10f;
            int x = Math.round(start + (end - start) * (.56f + .4f * t));
            int row = Math.round(y - gap * (1.75f - .61f * t * t));
            int darkest = 255;
            for (int offset = -2; offset <= 2; offset++)
                darkest = Math.min(darkest, ink[(row + offset) * width + x] & 255);
            int below = ink[(row + Math.round(.28f * gap)) * width + x] & 255;
            if (darkest < 135 && darkest + 32 < below) hits++;
            else if (Math.abs(i) == 7) return false;
        }
        return hits >= 14;
    }

    // Opposing stems split the column into two voices. A faint upper natural can be
    // classified as a sharp, while the next ledger oval inherits the sharp below it.
    private static boolean splitHead(ScoreNoteEvent n) {
        return n.staffCount() == 2 && n.staffIndex() == 0 && n.beamCount() >= 1 && n.beamCount() <= 2
                && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !n.tiedFromPrevious() && !n.crossStaffBeam() && n.octaveShift() == 0 && n.boundaryTies() == 0
                && n.augmentationDots() == 0 && n.tupletDivisor() == 1 && (n.articulations() & NoteOrnament.GRACE) == 0;
    }

    private static boolean fadedNatural(byte[] plane, int width, int center, float y, float gap) {
        int wing = Math.round(.21f * gap);
        // Each connector rises to the right. Require a paper break in between.
        for (int side = -1; side <= 1; side += 2) {
            int base = Math.round(y + side * .42f * gap);
            int dark = 0;
            for (int dx = -wing + 1; dx < wing; dx++) {
                int row = base - Math.round(dx * .46f);
                if ((plane[row * width + center + dx] & 255) < 125) dark++;
            }
            if (dark < 2 * wing - 2 || (plane[Math.round(y + side * .16f * gap) * width + center] & 255) < 135)
                return false;
        }
        // The lower right foot survives below the staff rule. A sharp continues on both sides.
        int foot = 0, top = 0;
        for (int k = 0; k < 7; k++) {
            int delta = Math.round((1.14f + k * .05f) * gap) * width;
            int at = Math.round(y) * width + center + delta;
            int above = at - 2 * delta;
            if ((plane[above + wing] & 255) < 145) return false;
            if ((plane[above - wing] & 255) + 8 < Math.min(plane[above] & 255, plane[above - 2 * wing] & 255)) top++;
            int tone = plane[at + wing] & 255;
            if ((plane[at - wing] & 255) < 145) return false;
            if (tone < 150 && tone + 20 < Math.min(plane[at - wing] & 255, plane[at + 2 * wing] & 255)) foot++;
        }
        return foot >= 5 && top >= 3;
    }

    private static boolean firstLedger(byte[] plane, int width, float x, float y, float gap) {
        int wing = Math.round(.68f * gap), flank = Math.round(.31f * gap) * width;
        int center = Math.round(x), radius = Math.round(.14f * gap);
        for (int row = Math.round(y) - radius; row <= Math.round(y) + radius; row++) {
            int at = row * width + center;
            if ((plane[at] & 255) > 130) continue;
            int sides = 0;
            for (int side = -1; side <= 1; side += 2) {
                int p = at + side * wing;
                int tone = plane[p] & 255;
                if (tone < 140 && tone + 30 < Math.min(plane[p - flank] & 255, plane[p + flank] & 255)
                        && (plane[p + side * radius] & 255) > tone + 20) sides++;
            }
            if (sides == 2) return true;
        }
        return false;
    }

    private static boolean returningLedger(List<ScoreNoteEvent> notes, int i, MeasureRegion bar,
            byte[] raw, byte[] gray, int width, int height, float gap, ScoreNoteEvent low) {
        var n = notes.get(i);
        if (n.measureIndex() != low.measureIndex() || !splitHead(n) || n.staffStep() != -3
                || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP || n.stemDirection() != -1
                || n.clefBottomDiatonic() != low.clefBottomDiatonic() || low.staffStep() != 0) return false;
        float x = headX(bar, n, width), y = n.pageY() * height;
        float dx = x - headX(bar, low, width);
        if (dx < gap * 1.25f || dx > gap * 1.92f || Math.abs(y - low.pageY() * height - gap) > gap * .2f
                || x + 2 * gap >= width || y + gap >= height) return false;
        for (int k = i - 3; k >= 0; k--) {
            var prev = notes.get(k);
            if (prev.measureIndex() != n.measureIndex()) break;
            if (prev.staffIndex() != n.staffIndex() || prev.staffStep() != -2) continue;
            return prev.clefBottomDiatonic() == n.clefBottomDiatonic()
                    && prev.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && Math.abs(prev.pageY() * height - y) < .23f * gap
                    && firstLedger(raw, width, x, y, gap) && firstLedger(gray, width, x, y, gap);
        }
        return false;
    }

    /** In an opening bass chord both crossbars can merge with staff lines. Check
     * their opposite overhangs and the two thin shafts outside the staff lines. */
    private static boolean chordSpaceSharp(ScoreNoteEvent n, ScoreNoteEvent bass, MeasureRegion bar,
            byte[] raw, byte[] gray, int width, int height) {
        if (n.staffCount() != 2 || n.staffIndex() != 1 || n.staffStep() < 1 || n.staffStep() > 7
                || (n.staffStep() & 1) == 0 || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || n.tiedFromPrevious() || n.stemDirection() != -1 || n.beamCount() != 0
                || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.kind() != ScoreNoteEvent.Kind.PITCHED
                || n.crossStaffBeam() || n.positionInMeasure() > .22f || !bass.tiedFromPrevious()
                || bass.staffIndex() != 1 || bass.stemDirection() != -1 || bass.staffStep() >= n.staffStep()
                || Math.abs(bass.positionInMeasure() - n.positionInMeasure()) > .02f) return false;
        float gap = (bar.bottom() - bar.top()) * height / 18;
        float x = headX(bar, n, width), y = n.pageY() * height;
        if (!Float.isFinite(x + y + gap) || gap < 12 || gap > 26 || x < 2.5f * gap || x >= width
                || y < 1.6f * gap || y + 1.6f * gap >= height) return false;
        for (int center = Math.round(x - 1.55f * gap); center <= Math.round(x - 1.04f * gap); center++) {
            if (crossedRules(raw, width, center, Math.round(y), gap)
                    && crossedRules(gray, width, center, Math.round(y), gap)) return true;
        }
        return false;
    }

    static boolean crossedRules(byte[] ink, int width, int center, int y, float gap) {
        int wing = Math.round(.22f * gap), flank = Math.round(.18f * gap);
        for (int direction = -1; direction <= 1; direction += 2) {
            int row = (y + direction * Math.round(.46f * gap)) * width + center;
            int lift = Math.round(.19f * gap) * width;
            for (int side = -1; side <= 1; side += 2) {
                int p = row + side * wing;
                if ((ink[p - side * lift] & 255) > 122
                        || (ink[p + side * lift] & 255) - (ink[p - side * lift] & 255) < 30) return false;
                int contrast = 0;
                for (int k = 0; k < 5; k++) {
                    int at = (y + direction * Math.round((.94f + .05f * k) * gap)) * width + center + side * wing;
                    int paper = Math.min(ink[at - flank] & 255, ink[at + flank] & 255);
                    if (paper - (ink[at] & 255) >= 14) contrast++;
                }
                if (contrast < 4) return false;
            }
        }
        return true;
    }

    /** A low pedal can leave one system and resume under the next key signature. */
    private static int splitPedalOwner(ScorePageInterpretation score, int end, byte[] raw,
            byte[] gray, int width, int height) {
        var notes = score.notes();
        var b = notes.get(end);
        if (raw == gray || b.staffStep() != -5 || !pedalQuarter(b) || b.positionInMeasure() > .2f
                || b.measureIndex() < 1 || b.measureIndex() >= score.measures().size()) return -1;
        var before = score.measures().get(b.measureIndex() - 1);
        var after = score.measures().get(b.measureIndex());
        if (after.top() <= before.bottom() || after.left() >= before.left()) return -1;
        for (int i = end - 1; i >= 0; i--) {
            var a = notes.get(i);
            if (a.measureIndex() < b.measureIndex() - 1) break;
            if (a.staffIndex() != 1) continue;
            if (a.measureIndex() != b.measureIndex() - 1 || !pedalQuarter(a)
                    || a.clefBottomDiatonic() != b.clefBottomDiatonic() || a.staffStep() != -6
                    || a.positionInMeasure() < .4f) break;
            float gap = (before.bottom() - before.top()) * height / 18;
            float other = (after.bottom() - after.top()) * height / 18;
            float x = headX(before, a, width), y = a.pageY() * height;
            float nextX = headX(after, b, width), nextY = b.pageY() * height;
            float right = before.right() * width;
            if (gap < 12 || gap > 24 || Math.abs(other - gap) > .12f * gap
                    || right - x < 4 * gap || right - x > 10 * gap
                    || score.keyChanges().stream().anyMatch(k -> k.measureIndex() == b.measureIndex())
                    || score.rests().stream().anyMatch(r -> r.staffIndex() == 1
                            && (r.measureIndex() == a.measureIndex() && r.positionInMeasure() >= a.positionInMeasure()
                            || r.measureIndex() == b.measureIndex() && r.positionInMeasure() <= b.positionInMeasure())))
                break;
            for (byte[] ink : List.of(raw, gray)) {
                if (!LedgerSpacePhase.belowTwoLedgers(ink, width, height, x, y, gap)
                        || !pedalBowl(ink, width, height, x + .85f * gap, right - .9f * gap, y, gap)
                        || !pedalBowl(ink, width, height, nextX - 3.85f * other, nextX - .65f * other, nextY, other))
                    return -1;
            }
            return i;
        }
        return -1;
    }

    private static boolean pedalQuarter(ScoreNoteEvent n) {
        return n.staffCount() == 2 && n.staffIndex() == 1 && n.stemDirection() == 1
                && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.beamCount() == 0 && n.unbeamedDurationBeats() == 1 && !n.tiedFromPrevious()
                && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY && n.articulations() == 0
                && n.boundaryTies() == 0 && n.augmentationDots() == 0 && n.tupletDivisor() == 1
                && !n.crossStaffBeam() && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0
                && n.octaveShift() == 0;
    }

    /** Both shoulders must rise from a thin, continuous arc on bare paper below the staff. */
    private static boolean pedalBowl(byte[] ink, int width, int height, float left, float right, float y, float gap) {
        if (!Float.isFinite(left + right + y + gap) || left < 0 || right >= width - 1 || y < 0
                || y + 2.5f * gap >= height || gap < 10 || gap > 28 || right - left < 2 * gap) return false;
        int first = 0, middle = 0, last = 0;
        int flank = Math.round(.32f * gap) * width;
        for (int i = 0; i <= 16; i++) {
            int x = Math.round(left + (right - left) * i / 16);
            int darkest = 150, best = 0;
            for (int row = Math.round(y + .52f * gap); row <= y + 2.04f * gap; row++) {
                int at = row * width + x;
                int tone = ink[at] & 255;
                if (tone < darkest && tone + 28 < Math.min(ink[at - flank] & 255, ink[at + flank] & 255)) {
                    best = row;
                    darkest = tone;
                }
            }
            if (best == 0 || i > 0 && Math.abs(last - best) > .25f * gap) return false;
            if (i == 0) first = best;
            if (i == 8) middle = best;
            last = best;
        }
        return middle - Math.max(first, last) > .32f * gap && Math.abs(first - last) < .3f * gap;
    }

    /** A compact cross can touch the first ledger, displacing its head into the space below. */
    private static boolean crossedLedgerNeighbor(List<ScoreNoteEvent> notes, int index,
            MeasureRegion bar, byte[] raw, byte[] gray, int width, int height) {
        var n = notes.get(index);
        var left = notes.get(index - 1);
        if (n.staffCount() != 2 || n.staffIndex() != 0 || n.staffStep() != -3
                || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || n.stemDirection() != -1 || n.beamCount() != 2 || n.tiedFromPrevious()
                || n.crossStaffBeam() || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.octaveShift() != 0
                || n.boundaryTies() != 0 || left.staffIndex() != 0 || left.staffStep() != -1
                || left.beamCount() != 2 || left.stemDirection() != -1) return false;
        float gap = (bar.bottom() - bar.top()) * height / 18;
        float x = headX(bar, n, width), y = n.pageY() * height;
        float dx = x - headX(bar, left, width), dy = y - left.pageY() * height;
        if (!Float.isFinite(x + y + gap) || gap < 12 || gap > 26 || x < 2 * gap || x + gap >= width
                || y < gap || y + gap >= height || dx < 1.85f * gap || dx > 3 * gap
                || dy < .33f * gap || dy > .73f * gap) return false;
        for (int j = index + 1; j < notes.size(); j++) {
            var right = notes.get(j);
            if (right.measureIndex() != n.measureIndex()) break;
            if (right.staffIndex() != 0 || right.stemDirection() == 1) continue;
            float run = headX(bar, right, width) - x;
            if (right.staffStep() != -1 || right.stemDirection() != -1 || right.beamCount() != 2
                    || run < 1.05f * gap || run > 2.2f * gap
                    || Math.abs(left.pageY() - right.pageY()) * height > .23f * gap) break;
            int cy = Math.round(y), radius = Math.round(.4f * gap);
            for (byte[] ink : List.of(raw, gray)) {
                int wing = Math.round(.73f * gap), offset = Math.round(.27f * gap) * width;
                boolean ledger = false;
                for (int row = cy - Math.round(.15f * gap); row <= cy + Math.round(.15f * gap); row++) {
                    int a = row * width + Math.round(x) - wing, b = a + 2 * wing;
                    if ((ink[a] & 255) + 46 < Math.min(ink[a - offset] & 255, ink[a + offset] & 255)
                            && (ink[b] & 255) + 46 < Math.min(ink[b - offset] & 255, ink[b + offset] & 255)) {
                        ledger = true;
                        break;
                    }
                }
                if (!ledger) return false;
            }
            for (int cx = Math.round(x - 1.29f * gap); cx <= Math.round(x - 1.05f * gap); cx++) {
                if (DoubleSharpGlyph.matchesRaw(raw, width, height, cx - radius, cy - radius,
                        cx + radius, cy + radius, gap)
                        && DoubleSharpGlyph.matchesRaw(gray, width, height, cx - radius, cy - radius,
                                cx + radius, cy + radius, gap)) return true;
            }
            break;
        }
        return false;
    }

    /** The final sharp of a key signature can project onto the lower tied chord tone. */
    private static boolean openingSignatureSpill(ScorePageInterpretation score, ScoreNoteEvent n,
            ScoreNoteEvent above, byte[] raw, byte[] gray, int width, int height) {
        if (n.measureIndex() != 0 || n.staffCount() != 2 || n.staffIndex() != 1 || n.staffStep() < 0 || n.staffStep() > 5
                || n.clefBottomDiatonic() != 18 || n.stemDirection() != -1 || n.beamCount() != 0
                || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP || n.boundaryTies() != 2
                || n.tiedFromPrevious() || n.crossStaffBeam() || n.positionInMeasure() > .2f
                || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.kind() != ScoreNoteEvent.Kind.PITCHED
                || above.staffIndex() != 1 || above.staffStep() <= n.staffStep()
                || Math.abs(above.positionInMeasure() - n.positionInMeasure()) > .018f) return false;
        // Bass-clef sharps in engraving order, measured from the bottom rule.
        int fifths = score.keyChanges().stream().filter(k -> k.measureIndex() == 0)
                .mapToInt(ScoreKeyChange::fifths).findFirst().orElse(0);
        if (fifths <= 0 || new int[]{6, 3, 7, 4, 1, 5, 2}[fifths - 1] != n.staffStep() + 2) return false;
        var bar = score.measures().get(0);
        float g = (bar.bottom() - bar.top()) * height / 18;
        float x = headX(bar, n, width), y = n.pageY() * height;
        if (!Float.isFinite(g + x + y) || g < 12 || g > 26 || x < 4 * g || x >= width
                || y < 2 * g || y + g >= height || x - bar.left() * width > 1.9f * g) return false;
        for (byte[] ink : List.of(raw, gray)) {
            // The space to the left of this head is clear above and below the staff line.
            for (int side = -1; side <= 1; side += 2)
                for (int dy = Math.round(.27f * g); dy <= .7f * g; dy++)
                    for (int col = Math.round(x - 2 * g); col <= x - .79f * g; col++)
                        if ((ink[(Math.round(y) + side * dy) * width + col] & 255) < 145) return false;
        }
        for (int col = Math.round(x - 3 * g); col <= x - 2.5f * g; col++) {
            int cy = Math.round(y - g);
            if (signatureSharp(raw, width, col, cy, g) && signatureSharp(gray, width, col, cy, g))
                return true;
        }
        return false;
    }

    private static boolean signatureSharp(byte[] ink, int width, int cx, int cy, float g) {
        int wing = Math.round(.22f * g), lift = Math.round(.13f * g);
        for (int dir = -1; dir <= 1; dir += 2) {
            int y = cy + dir * Math.round(.45f * g);
            for (int side = -1; side <= 1; side += 2) {
                int p = (y - side * lift) * width + cx + side * wing;
                if ((ink[p] & 255) >= 125 || (ink[p + 2 * side * lift * width] & 255) < (ink[p] & 255) + 38) return false;
            }
        }
        return true;
    }

    /** Reconcile literal signs and their unprinted carries in single-note ledger runs. */
    static ScorePageInterpretation reconcileLedgerSigns(
            ScorePageInterpretation score, byte[] raw, byte[] normalized, int width, int height,
            java.util.function.Consumer<SourceLocalAccidental.ProvedMark> printed) {
        if (raw == null || normalized == null || raw.length != (long) width * height
                || normalized.length != raw.length) return score;
        score = PianoHookAndBeamAliases.apply(score, raw, normalized, width, height);
        var notes = score.notes();
        ArrayList<ScoreNoteEvent> edited = null;
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.get(i);
            if (note.measureIndex() >= 0 && note.measureIndex() < score.measures().size()
                    && (edited == null || edited.get(i) == note)
                    && LedgerSpacePhase.oneStepInward(note, score.measures().get(note.measureIndex()),
                            raw, normalized, width, height)) {
                if (edited == null) edited = new ArrayList<>(notes);
                edited.set(i, note.withStaffStep(note.staffStep() + (note.staffStep() < 0 ? 1 : -1)));
                continue;
            }
            if (i == 0) continue;
            var prior = notes.get(i - 1);
            if (raw != normalized && note.measureIndex() == prior.measureIndex()
                    && note.measureIndex() >= 0 && note.measureIndex() < score.measures().size()) {
                if (openingSignatureSpill(score, note, prior, raw, normalized, width, height)) {
                    if (edited == null) edited = new ArrayList<>(notes);
                    edited.set(i, note.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FROM_KEY));
                    continue;
                }
                if (crossedLedgerNeighbor(notes, i, score.measures().get(note.measureIndex()), raw, normalized, width, height)) {
                    if (edited == null) edited = new ArrayList<>(notes);
                    var fixed = note.withStaffStep(-2).withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_DOUBLE_SHARP);
                    edited.set(i, fixed);
                    printed.accept(new SourceLocalAccidental.ProvedMark(fixed, fixed.writtenAccidental(), false));
                    continue;
                }
            }
            if (raw != normalized && note.measureIndex() == prior.measureIndex() && note.measureIndex() >= 0
                    && note.measureIndex() < score.measures().size()
                    && chordSpaceSharp(note, prior, score.measures().get(note.measureIndex()), raw, normalized, width, height)) {
                if (edited == null) edited = new ArrayList<>(notes);
                var sharp = note.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_SHARP);
                edited.set(i, sharp);
                printed.accept(new SourceLocalAccidental.ProvedMark(sharp, sharp.writtenAccidental(), false));
                continue;
            }
            if (raw != normalized && note.stemDirection() * prior.stemDirection() == -1
                    && note.measureIndex() == prior.measureIndex() && note.measureIndex() >= 0
                    && note.measureIndex() < score.measures().size() && splitHead(note) && splitHead(prior)
                    && prior.clefBottomDiatonic() == note.clefBottomDiatonic()) {
                int upper = note.stemDirection() == 1 ? i : i - 1;
                var high = notes.get(upper);
                var low = upper == i ? prior : note;
                var bar = score.measures().get(note.measureIndex());
                float gap = (bar.bottom() - bar.top()) * height / 18;
                float x = headX(bar, high, width), y = high.pageY() * height;
                if (high.staffStep() - low.staffStep() == 2 && high.beamCount() == 1
                        && gap >= 13 && gap <= 25 && x >= gap * 2 && x < width && y >= 2 * gap && y + gap * 2 < height
                        && Math.abs(headX(bar, low, width) - x) < .2f * gap
                        && Math.abs(low.pageY() * height - y - gap) < .2f * gap) {
                    if (high.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_SHARP) {
                        for (int c = Math.round(x - 1.3f * gap); c <= Math.round(x - gap); c++) {
                            if (!fadedNatural(raw, width, c, y, gap) || !fadedNatural(normalized, width, c, y, gap))
                                continue;
                            if (edited == null) edited = new ArrayList<>(notes);
                            var fixed = high.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL);
                            edited.set(upper, fixed);
                            printed.accept(new SourceLocalAccidental.ProvedMark(fixed, fixed.writtenAccidental(), false));
                            break;
                        }
                    }
                    if (i + 1 < notes.size() && returningLedger(notes, i + 1, bar, raw, normalized, width, height, gap, low)) {
                        if (edited == null) edited = new ArrayList<>(notes);
                        edited.set(i + 1, notes.get(i + 1).withStaffStep(-2)
                                .withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FROM_KEY));
                    }
                }
            }
            if (note.staffIndex() == 0 && note.beamCount() == 0) {
                int owner = tiedNaturalOwner(score, i, raw, normalized, width, height);
                if (owner >= 0 && (edited == null || edited.get(owner) == notes.get(owner))) {
                    if (edited == null) edited = new ArrayList<>(notes);
                    var natural = notes.get(owner).withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL);
                    edited.set(owner, natural);
                    edited.set(i, note.withIncomingTie(ScoreNoteEvent.ACCIDENTAL_NATURAL));
                    printed.accept(new SourceLocalAccidental.ProvedMark(natural, natural.writtenAccidental(), false));
                    continue;
                }
            }
            if (note.staffIndex() == 1 && note.staffStep() == -5) {
                int owner = splitPedalOwner(score, i, raw, normalized, width, height);
                if (owner >= 0 && (edited == null || edited.get(owner) == notes.get(owner))) {
                    if (edited == null) edited = new ArrayList<>(notes);
                    edited.set(owner, notes.get(owner).withStaffStep(-5));
                    edited.set(i, note.withIncomingTie(note.writtenAccidental()));
                    continue;
                }
            }

            if (note.staffStep() == -6 && note.staffIndex() == 1 && note.staffCount() == 2
                    && prior.measureIndex() == note.measureIndex() && prior.staffIndex() == 1
                    && note.stemDirection() >= 0 && note.beamCount() == 2 && !note.crossStaffBeam()
                    && note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                    && !note.tiedFromPrevious() && note.boundaryTies() == 0 && raw != normalized
                    && note.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && note.measureIndex() >= 0 && note.measureIndex() < score.measures().size()) {
                var region = score.measures().get(note.measureIndex());
                float gap = (region.bottom() - region.top()) * height / 18;
                float x = headX(region, note, width), y = note.pageY() * height;
                if (LedgerSpacePhase.belowTwoLedgers(raw, width, height, x, y, gap)
                        && LedgerSpacePhase.belowTwoLedgers(normalized, width, height, x, y, gap)) {
                    if (edited == null) edited = new ArrayList<>(notes);
                    edited.set(i, note.withStaffStep(-5));
                    continue;
                }
            }
            if (prior.tiedFromPrevious() && note.staffCount() == 2 && i + 1 < notes.size()
                    && sharpOnReturningNeighbor(score, prior, note, notes.get(i + 1), raw, normalized, width, height)) {
                if (edited == null) edited = new ArrayList<>(notes);
                var corrected = note.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_SHARP);
                edited.set(i, corrected);
                printed.accept(new SourceLocalAccidental.ProvedMark(corrected, corrected.writtenAccidental(), false));
                continue;
            }
            if (!ledgerHead(note) || !ledgerHead(prior) || note.measureIndex() != prior.measureIndex()) continue;
            var bar = score.measures().get(note.measureIndex());
            float gap = (bar.bottom() - bar.top()) * height / 8.2f;
            float x = headX(bar, note, width), previousX = headX(bar, prior, width);
            float y = note.pageY() * height;
            if (gap < 10 || gap > 24 || y > bar.top() * height + (note.octaveShift() == 1 ? .86f : .45f) * gap
                    || x - previousX < 1.8f * gap || x - previousX > 4.15f * gap) continue;

            int current = note.writtenAccidental();
            int accidental = current;
            boolean literal = false;
            if (current == ScoreNoteEvent.ACCIDENTAL_SHARP && note.octaveShift() == 0
                    && agreedSign(raw, normalized, width, previousX, x, y, gap, ScoreNoteEvent.ACCIDENTAL_NATURAL)) {
                accidental = ScoreNoteEvent.ACCIDENTAL_NATURAL;
                literal = true;
            } else if (current == ScoreNoteEvent.ACCIDENTAL_FROM_KEY && note.octaveShift() == 0
                    && prior.octaveShift() == 0 && prior.beamCount() == 2
                    && agreedSharp(raw, normalized, width, previousX, x, y, gap)) {
                accidental = ScoreNoteEvent.ACCIDENTAL_SHARP;
                literal = true;
            } else if (current == ScoreNoteEvent.ACCIDENTAL_FROM_KEY && note.octaveShift() == 1
                    && prior.octaveShift() == 0 && coveredOpeningQuartet(notes, i)) {
                if (sharpAtSoundingEntry(notes, i, bar, raw, normalized, width, height, gap))
                    accidental = ScoreNoteEvent.ACCIDENTAL_SHARP;
            }
            if (accidental == current) continue;
            if (edited == null) edited = new ArrayList<>(notes);
            var corrected = note.withWrittenAccidental(accidental);
            edited.set(i, corrected);
            if (literal) printed.accept(new SourceLocalAccidental.ProvedMark(corrected, accidental, false));

            if (literal && accidental == ScoreNoteEvent.ACCIDENTAL_NATURAL) {
                for (int j = i + 1; j < notes.size(); j++) {
                    var repeated = notes.get(j);
                    if (repeated.measureIndex() != note.measureIndex()) break;
                    if (repeated.kind() != ScoreNoteEvent.Kind.PITCHED) continue;
                    if (repeated.diatonicPitchIdentity() != note.diatonicPitchIdentity()) continue;
                    if (!ledgerHead(repeated) || repeated.octaveShift() != note.octaveShift()
                            || repeated.writtenAccidental() != current) break;
                    float repeatX = headX(bar, repeated, width);
                    float prevX = headX(bar, notes.get(j - 1), width);
                    float repeatY = repeated.pageY() * height;
                    if (anySharp(raw, normalized, width, prevX, repeatX, repeatY, gap)) break;
                    edited.set(j, repeated.withWrittenAccidental(accidental));
                }
            }
        }
        return edited == null ? score : score.withNotes(edited,
                java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    /** Distinguish an owned flat from a sharp before a head with a corroborated double rail. */
    static ScorePageInterpretation reconcileBeamedFlats(
            ScorePageInterpretation score, byte[] labels, byte[] raw, byte[] normalized,
            int width, int height, java.util.function.Consumer<SourceLocalAccidental.ProvedMark> printed) {
        if (raw == null || normalized == null || labels == null || raw.length != (long) width * height
                || raw.length != normalized.length || raw.length != labels.length) return score;
        var notes = score.notes();
        var candidates = new java.util.TreeSet<Integer>();
        for (var group : score.beamSource().resolve().groups())
            for (int i = 1; i < group.columns().size(); i++) {
                var current = group.columns().get(i);
                var previous = group.columns().get(i - 1);
                if (group.bridgeMask(i - 1) != 3 || current.owners().size() != 1
                        || previous.owners().size() != 1
                        || previous.owners().get(0) + 1 != current.owners().get(0)) continue;
                candidates.add(current.owners().get(0));
            }
        ArrayList<ScoreNoteEvent> edits = null;
        for (int owner : candidates) {
            var note = notes.get(owner);
            var previous = notes.get(owner - 1);
            if (note.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED || note.staffCount() != 1
                    || (note.stemDirection() != -1 && (note.stemDirection() != 1 || previous.stemDirection() != 1))
                    || note.tiedFromPrevious() || note.boundaryTies() != 0
                    || note.crossStaffBeam() || note.octaveShift() != 0
                    || note.measureIndex() != previous.measureIndex()
                    || note.visualSize() != ScoreNoteEvent.VisualSize.FULL) continue;
            var bar = score.measures().get(note.measureIndex());
            float gap = (bar.bottom() - bar.top()) * height / 8.2f;
            float left = bar.left() * width, span = (bar.right() - bar.left()) * width;
            float x = left + note.positionInMeasure() * span;
            float px = left + previous.positionInMeasure() * span;
            float y = note.pageY() * height;
            if (gap < 10 || gap > 24 || x - px < 2.25f * gap || x - px > 4.4f * gap) continue;
            boolean rawFlat = PrintedFlatGlyph.matchesOwnedInk(labels, raw, width, height, x, y, gap);
            boolean normFlat = PrintedFlatGlyph.matchesOwnedInk(labels, normalized, width, height, x, y, gap);
            boolean sharp = !AccidentalSlurSpines.proveInterruptedSharp(raw, width, px, x, y, gap).isEmpty()
                    || !AccidentalSlurSpines.proveInterruptedSharp(normalized, width, px, x, y, gap).isEmpty();
            if (!rawFlat || !normFlat || sharp) continue;
            // This proof owns only the visible sign. A later occurrence may carry it.
            if (repeatedLater(notes, owner, note)) continue;
            if (edits == null) edits = new ArrayList<>(notes);
            var flat = note.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FLAT);
            edits.set(owner, flat);
            printed.accept(new SourceLocalAccidental.ProvedMark(flat, ScoreNoteEvent.ACCIDENTAL_FLAT, false));
        }
        return edits == null ? score : score.withNotes(edits,
                java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    /** A narrow printed 1 above the preceding head can be misread as a flat on the next head. */
    static ScorePageInterpretation rejectPriorFingeringFlats(ScorePageInterpretation score,
            byte[] labels, byte[] raw, byte[] gray, int width, int height) {
        if (labels == null || raw == null || gray == null || raw.length != (long) width * height
                || raw.length != labels.length || raw.length != gray.length) return score;
        var notes = score.notes();
        ArrayList<ScoreNoteEvent> edited = null;
        for (int i = 1; i < notes.size(); i++) {
            var note = notes.get(i);
            var prior = notes.get(i - 1);
            int index = note.measureIndex();
            if (note.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FLAT || index != prior.measureIndex()
                    || index < 0 || index >= score.measures().size()
                    || !fingeringFlatHead(note) || !fingeringFlatHead(prior)
                    || prior.staffStep() < 9 || note.staffStep() != prior.staffStep() + 1
                    || prior.clefBottomDiatonic() != note.clefBottomDiatonic()) continue;
            var bar = score.measures().get(index);
            float gap = (bar.bottom() - bar.top()) * height / 8.2f;
            float x = headX(bar, note, width), px = headX(bar, prior, width);
            float y = note.pageY() * height, py = prior.pageY() * height;
            if (gap < 11 || gap > 24 || x - px < gap * 1.85f || x - px > gap * 2.8f
                    || py - y < gap * .38f || py - y > gap * .65f
                    || !priorFingeringOne(raw, labels, width, height, px, py, x, y, gap)
                    || !priorFingeringOne(gray, labels, width, height, px, py, x, y, gap)) continue;
            if (edited == null) edited = new ArrayList<>(notes);
            edited.set(i, note.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FROM_KEY));
        }
        return edited == null ? score : score.withNotes(edited,
                java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    private static boolean fingeringFlatHead(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.staffIndex() == 0 && n.staffCount() == 1
                && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.beamCount() == 1 && n.unbeamedDurationBeats() == 0 && n.stemDirection() == -1
                && n.octaveShift() == 0 && n.augmentationDots() == 0 && n.tupletDivisor() == 1
                && n.harmonicSemitones() == 0 && n.openStringTouch() == null && !n.crossStaffBeam()
                && (n.articulations() & NoteOrnament.GRACE) == 0 && !n.tiedFromPrevious()
                && n.boundaryTies() == 0 && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0;
    }

    private static boolean priorFingeringOne(byte[] ink, byte[] labels, int width, int height,
            float px, float py, float x, float y, float gap) {
        int left = Math.round(px - .57f * gap), right = Math.round(px + .57f * gap);
        int top = Math.round(py - 2.38f * gap), bottom = Math.round(py - .69f * gap);
        if (left < 0 || right >= width || top < 0 || bottom >= height) return false;
        if (PrintedFlatGlyph.matchesOwnedInk(labels, ink, width, height, x, y, gap)
                || PrintedFlatGlyph.matches(ink, width, height, Math.round(x - 1.85f * gap),
                        Math.round(y - 1.8f * gap), Math.round(x - .72f * gap),
                        Math.round(y + .85f * gap), gap)) return false;

        var digits = RawNumeralComponents.capture(ink, width, height, left, top, right, bottom,
                () -> {}, () -> {}).components();
        if (digits.size() != 1) return false;
        var one = digits.get(0);
        int w = one.right - one.left + 1, h = one.bottom - one.top + 1;
        if (one.left <= left || one.right >= right || one.top <= top || one.bottom >= bottom
                || w < .48f * gap || w > .84f * gap || h < .95f * gap || h > 1.36f * gap
                || Math.abs((one.left + one.right) * .5f - px) > .22f * gap
                || Math.abs(y - one.bottom) > .51f * gap
                || py - one.bottom < .76f * gap || py - one.bottom > 1.40f * gap
                || !TripletRhythmDetector.fingerOne(ink, width, one)) return false;
        // Unlike a flat bowl, the lower middle of the numeral stays narrow.
        for (int row = one.top + Math.round(h * .47f); row <= one.top + Math.round(h * .72f); row++) {
            int black = 0;
            for (int col = one.left; col <= one.right; col++)
                if ((ink[row * width + col] & 255) <= 165) black++;
            if (black > .67f * w) return false;
        }

        var budget = new PrintedBeamShafts.Budget(28_000);
        var first = PrintedBeamShafts.at(ink, width, height, px, py, gap, budget);
        var second = PrintedBeamShafts.at(ink, width, height, x, y, gap, budget);
        if (budget.refused() || first.size() != 1 || second.size() != 1
                || first.get(0).direction() != 1 || second.get(0).direction() != 1) return false;
        var a = first.get(0);
        var b = second.get(0);
        if (!(WrappedEighthTriplets.matchesBeamRails(ink, width, height, a, b, gap, 1)
                || WrappedEighthTriplets.matchesBeamRails(ink, width, height, a, b, gap, 2))) return false;
        // The joined shafts must carry a thick beam, even when nearby staff ink mimics a second rail.
        int start = a.right() + Math.round(.43f * gap), end = b.left() - Math.round(.43f * gap);
        int thick = 0, depth = Math.round(.50f * gap);
        for (int col = start; col <= end; col++) {
            float t = (col - a.right()) / (float)(b.left() - a.right());
            int tip = Math.round(a.endY() + t * (b.endY() - a.endY()));
            if (tip < depth || tip >= height - 2) return false;
            int count = 0;
            for (int row = tip - depth; row <= tip + 2; row++)
                if ((ink[row * width + col] & 255) <= 155) count++;
            if (count >= .31f * gap) thick++;
        }
        return end > start && thick >= .85f * (end - start + 1);
    }

    /** Recover the owned accidental on a shortened repeat in a beamed pair. */
    static ScorePageInterpretation reconcileRepeatedMonophonicSigns(
            ScorePageInterpretation score, byte[] labels, byte[] raw, byte[] normalized,
            int width, int height, java.util.function.Consumer<SourceLocalAccidental.ProvedMark> printed) {
        if (labels == null || raw == null || normalized == null || raw.length != (long) width * height
                || normalized.length != raw.length || labels.length != raw.length) return score;
        var notes = score.notes();
        ArrayList<ScoreNoteEvent> edited = null;
        for (int i = 1; i < notes.size(); i++) {
            var note = notes.get(i);
            var past = notes.get(i - 1);
            int measure = note.measureIndex();
            int accidental;
            boolean dottedFlat;
            if (PrintedAccidentalSpinePolicy.RECOVERS_DOTTED_REPEATS) {
                accidental = note.writtenAccidental();
                dottedFlat = (accidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                                || accidental == ScoreNoteEvent.ACCIDENTAL_FLAT)
                        && ClosedMonophonicSixteenths.regularBeamHead(note, 3) && regularDottedLead(past)
                        && note.stemDirection() == -1 && note.augmentationDots() == 0
                        && note.tupletDivisor() == 1 && !note.tiedFromPrevious();
                if (measure != past.measureIndex() || measure < 0 || measure >= score.measures().size()
                        || (!dottedFlat && (accidental != ScoreNoteEvent.ACCIDENTAL_NATURAL
                                || !regularDyadHead(note) || !regularDyadHead(past)))
                        || note.diatonicPitchIdentity() != past.diatonicPitchIdentity()
                        || note.octaveShift() != past.octaveShift()
                        || past.tiedFromPrevious()) continue;
            } else {
                if (measure != past.measureIndex() || measure < 0 || measure >= score.measures().size()
                        || note.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_NATURAL
                        || !regularDyadHead(note) || !regularDyadHead(past)
                        || note.diatonicPitchIdentity() != past.diatonicPitchIdentity()
                        || note.octaveShift() != past.octaveShift()
                        || past.tiedFromPrevious()) continue;
            }
            var bar = score.measures().get(measure);
            float gap = (bar.bottom() - bar.top()) * height / 8.2f;
            float x = headX(bar, note, width), previous = headX(bar, past, width);
            float y = note.pageY() * height;
            if (gap < 10 || gap > 24 || x - previous < 1.85f * gap
                    || x - previous > (PrintedAccidentalSpinePolicy.RECOVERS_DOTTED_REPEATS
                            ? (dottedFlat ? 3.65f : 3.3f) : 3.3f) * gap) continue;
            if (i + 1 < notes.size() && notes.get(i + 1).measureIndex() == measure
                    && headX(bar, notes.get(i + 1), width) - x < gap * 1.65f) continue;
            if (!AccidentalSlurSpines.prove(raw, width, previous, x, y, gap, ScoreNoteEvent.ACCIDENTAL_NATURAL).isEmpty()
                    || !AccidentalSlurSpines.prove(normalized, width, previous, x, y, gap,
                            ScoreNoteEvent.ACCIDENTAL_NATURAL).isEmpty()) continue;
            boolean sharp = agreedSign(raw, normalized, width, previous, x, y, gap, ScoreNoteEvent.ACCIDENTAL_SHARP);
            boolean flat = PrintedFlatGlyph.matchesOwnedInk(labels, raw, width, height, x, y, gap)
                    && PrintedFlatGlyph.matchesOwnedInk(labels, normalized, width, height, x, y, gap);
            if (PrintedAccidentalSpinePolicy.RECOVERS_DOTTED_REPEATS) {
                if (sharp == flat || dottedFlat && (!flat || anySharp(raw, normalized, width, previous, x, y, gap)))
                    continue;
            } else {
                if (sharp == flat) continue;
            }
            int sign = sharp ? ScoreNoteEvent.ACCIDENTAL_SHARP : ScoreNoteEvent.ACCIDENTAL_FLAT;
            ScoreNoteEvent corrected;
            if (PrintedAccidentalSpinePolicy.RECOVERS_DOTTED_REPEATS) {
                corrected = note.withWrittenAccidental(sign);
                if (sign != accidental) {
                    if (dottedFlat && repeatedLater(notes, i, note)) continue;
                    if (edited == null) edited = new ArrayList<>(notes);
                    edited.set(i, corrected);
                }
            } else {
                if (edited == null) edited = new ArrayList<>(notes);
                corrected = note.withWrittenAccidental(sign);
                edited.set(i, corrected);
            }
            printed.accept(new SourceLocalAccidental.ProvedMark(corrected, sign, false));
        }
        return edited == null ? score : score.withNotes(edited,
                java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    private static boolean regularDottedLead(ScoreNoteEvent note) {
        return ClosedMonophonicSixteenths.regularQuartetHead(note) && note.stemDirection() == -1
                && note.augmentationDots() == 1 && note.tupletDivisor() == 1;
    }

    private static boolean repeatedLater(List<ScoreNoteEvent> notes, int owner, ScoreNoteEvent current) {
        for (int i = owner + 1; i < notes.size(); i++) {
            var later = notes.get(i);
            if (later.measureIndex() != current.measureIndex()) return false;
            if (later.kind() == ScoreNoteEvent.Kind.PITCHED
                    && later.diatonicPitchIdentity() == current.diatonicPitchIdentity()) return true;
        }
        return false;
    }

    /** Recover printed signs whose two spines belong to a head in a beamed sixth. */
    static ScorePageInterpretation reconcileDyadSigns(
            ScorePageInterpretation score, byte[] labels, byte[] raw, byte[] normalized, int width, int height,
            java.util.function.Consumer<SourceLocalAccidental.ProvedMark> printed) {
        if (raw == null || normalized == null || raw.length != (long) width * height
                || normalized.length != raw.length) return score;
        var notes = score.notes();
        ArrayList<ScoreNoteEvent> edited = null;
        for (int i = 2; i + 1 < notes.size(); i++) {
            var first = notes.get(i);
            var second = notes.get(i + 1);
            int measure = first.measureIndex();
            if (measure < 0 || measure >= score.measures().size()) continue;
            var bar = score.measures().get(measure);
            float gap = (bar.bottom() - bar.top()) * height / 8.2f;
            if (PrintedAccidentalSpinePolicy.PROVES_DOTTED_SIXTH_SHARPS) {
                if (gap < 10 || gap > 24) continue;
                if (provedRepeatedDottedSixthSharps(notes.get(i - 2), notes.get(i - 1),
                        first, second, bar, raw, normalized, width, height, gap)) {
                    if (edited == null) edited = new ArrayList<>(notes);
                    for (int owner = i; owner <= i + 1; owner++) {
                        var corrected = notes.get(owner).withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_SHARP);
                        edited.set(owner, corrected);
                        printed.accept(new SourceLocalAccidental.ProvedMark(corrected,
                                ScoreNoteEvent.ACCIDENTAL_SHARP, false));
                    }
                    i++;
                    continue;
                }
                if (!beamedSixth(first, second, bar, width, gap)) continue;
            } else {
                if (gap < 10 || gap > 24 || !beamedSixth(first, second, bar, width, gap)) continue;
            }
            int start = i++;
            var previous = notes.get(start - 2);
            var previousPartner = notes.get(start - 1);
            if (previous.measureIndex() != measure
                    || !beamedSixth(previous, previousPartner, bar, width, gap)) continue;
            float previousX = Math.max(headX(bar, previous, width), headX(bar, previousPartner, width));
            for (int owner = start; owner <= i; owner++) {
                var note = notes.get(owner);
                float x = headX(bar, note, width);
                float y = note.pageY() * height;
                float spacing = x - previousX;
                if (spacing < 1.8f * gap || spacing > 3.35f * gap) continue;
                int current = note.writtenAccidental();
                if (current != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        && current != ScoreNoteEvent.ACCIDENTAL_NATURAL) continue;
                boolean sharp = agreedSharp(raw, normalized, width, previousX, x, y, gap);
                boolean shiftedUpper = false;
                if (!sharp) {
                    var partner = notes.get(owner == start ? i : start);
                    float partnerX = headX(bar, partner, width), partnerY = partner.pageY() * height;
                    boolean continuousPartner = agreedSign(raw, normalized, width, previousX, partnerX, partnerY,
                            gap, ScoreNoteEvent.ACCIDENTAL_SHARP);
                    sharp = continuousPartner && agreedSign(raw, normalized, width, previousX, x, y,
                            gap, ScoreNoteEvent.ACCIDENTAL_SHARP);
                    if (!sharp && continuousPartner
                            && agreedSharp(raw, normalized, width, previousX, partnerX, partnerY, gap)) {
                        sharp = sharpWithStaffRulesRemoved(raw, width, height, previousX, x, y, gap)
                                && sharpWithStaffRulesRemoved(normalized, width, height, previousX, x, y, gap);
                        shiftedUpper = !sharp && y + 2.2f * gap < partnerY
                                && agreedSign(raw, normalized, width, previousX, x, y - .20f * gap,
                                        gap, ScoreNoteEvent.ACCIDENTAL_SHARP)
                                && agreedSign(raw, normalized, width, previousX, x, y - .25f * gap,
                                        gap, ScoreNoteEvent.ACCIDENTAL_SHARP);
                        sharp |= shiftedUpper;
                    }
                }
                var partner = notes.get(owner == start ? i : start);
                var cancellation = current == ScoreNoteEvent.ACCIDENTAL_NATURAL && y > partner.pageY() * height
                        ? followingDyadCancellation(notes, i, note, bar, raw, normalized, width, height, gap, x)
                        : null;
                boolean naturalPrefix = cancellation != null
                        && stackedCancellationSharp(raw, normalized, width, previousX, x, y, gap);
                boolean natural = !naturalPrefix && agreedSign(raw, normalized, width, previousX, x, y, gap,
                        ScoreNoteEvent.ACCIDENTAL_NATURAL);
                sharp |= naturalPrefix;
                if (sharp == natural || natural && current == ScoreNoteEvent.ACCIDENTAL_NATURAL) continue;
                int accidental = sharp ? ScoreNoteEvent.ACCIDENTAL_SHARP : ScoreNoteEvent.ACCIDENTAL_NATURAL;
                if (edited == null) edited = new ArrayList<>(notes);
                var corrected = note.withWrittenAccidental(accidental);
                edited.set(owner, corrected);
                printed.accept(new SourceLocalAccidental.ProvedMark(corrected, accidental, naturalPrefix));
                if (naturalPrefix)
                    printed.accept(new SourceLocalAccidental.ProvedMark(cancellation,
                            ScoreNoteEvent.ACCIDENTAL_NATURAL, false));
                if (shiftedUpper && current == ScoreNoteEvent.ACCIDENTAL_NATURAL) {
                    retainRepeatedSharp(notes, edited, owner, bar, labels, raw, normalized, width, height, gap);
                }
            }
        }
        return edited == null ? score : score.withNotes(edited,
                java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    /** At a system entry, a courtesy flat can be much fainter above the ledger lines.
     * Require separate ink for both signs and an unchanged sounding octave. */
    private static boolean courtesyOctave(ScorePageInterpretation score, ScoreNoteEvent high,
            ScoreNoteEvent low, byte[] labels, byte[] raw, byte[] gray, int width, int height) {
        if (raw == gray || high.measureIndex() != low.measureIndex()
                || high.measureIndex() < 0 || high.measureIndex() >= score.measures().size()
                || high.staffStep() - low.staffStep() != 7 || high.staffStep() < 10
                || high.clefBottomDiatonic() != low.clefBottomDiatonic()
                || high.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || low.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FLAT) return false;
        for (var n : List.of(high, low))
            if (n.staffIndex() != 0 || n.staffCount() != 2 || n.positionInMeasure() > .15f
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.stemDirection() != -1 || n.beamCount() != 0 || n.unbeamedDurationBeats() != 1
                    || n.augmentationDots() != 1 || n.tupletDivisor() != 1 || n.tiedFromPrevious()
                    || n.crossStaffBeam() || ScoreNoteTiming.grace(n)) return false;
        int pitch = ScoreTiePitchGuard.midi(low, score.keyChanges());
        if (pitch < 0 || ScoreTiePitchGuard.midi(high, score.keyChanges()) != pitch + 12) return false;
        var bar = score.measures().get(high.measureIndex());
        float x = headX(bar, high, width), y = high.pageY() * height;
        float lx = headX(bar, low, width), ly = low.pageY() * height;
        float gap = (ly - y) / 3.5f;
        if (gap < 10 || gap > 26 || Math.abs(lx - x) > gap * .2f
                || !PrintedFlatGlyph.matchesOwnedInk(labels, raw, width, height, lx, ly, gap)
                || !PrintedFlatGlyph.matchesOwnedInk(labels, gray, width, height, lx, ly, gap)) return false;
        int left = Math.round(x - gap * 1.55f), right = Math.round(x - gap * .72f);
        int top = Math.round(y - gap * 1.8f), bottom = Math.round(y + gap * .85f);
        for (var ink : List.of(raw, gray))
            if (!PrintedFlatGlyph.matchesOwnedInk(labels, ink, width, height, x, y, gap)
                    && !PrintedFlatGlyph.matchesPaleInlineFlat(ink, width, height, left, top, right, bottom, gap))
                return false;
        return true;
    }

    /** Two flats a third apart can touch on a staff line and form one semantic component.
     * The lower sign sits one column farther left. Require both bowls, two independently
     * labelled spines and a cancellation on the following attack of the same voice. */
    private static boolean cancelledFlatPair(List<ScoreNoteEvent> notes, int index, MeasureRegion bar,
            byte[] labels, byte[] raw, byte[] gray, int width, int height) {
        var a = notes.get(index);
        var b = notes.get(index + 1);
        if (a.beamCount() == 0 || b.beamCount() != a.beamCount()
                || a.stemDirection() * b.stemDirection() < 0
                || a.stemDirection() + b.stemDirection() == 0 || a.measureIndex() != b.measureIndex()
                || a.staffIndex() != b.staffIndex() || a.staffCount() != b.staffCount()
                || a.clefBottomDiatonic() != b.clefBottomDiatonic()
                || a.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || b.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || a.tiedFromPrevious() || b.tiedFromPrevious() || a.crossStaffBeam() || b.crossStaffBeam()
                || ScoreNoteTiming.grace(a) || ScoreNoteTiming.grace(b)
                || Math.abs(a.staffStep() - b.staffStep()) != 2) return false;
        var high = a.staffStep() > b.staffStep() ? a : b;
        var low = high == a ? b : a;
        float gap = (low.pageY() - high.pageY()) * height;
        float x = headX(bar, high, width);
        if (gap < 9 || gap > 27 || Math.abs(x - headX(bar, low, width)) > gap * .15f
                || x - bar.left() * width < 3.25f * gap) return false;
        float next = Float.NaN;
        for (int j = index + 2; j < notes.size() && j < index + 12; j++) {
            var n = notes.get(j);
            if (n.measureIndex() != a.measureIndex()) break;
            if (n.staffIndex() != a.staffIndex()) continue;
            float distance = headX(bar, n, width) - x;
            if (distance < .3f * gap) continue;
            if (Float.isNaN(next)) next = distance;
            if (distance > next + .3f * gap || distance > 6 * gap) break;
            if (n.staffStep() == high.staffStep() && n.clefBottomDiatonic() == high.clefBottomDiatonic()
                    && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL) {
                return flatColumn(labels, raw, gray, width, height, x - 2.15f * gap, high.pageY() * height, gap)
                        && flatColumn(labels, raw, gray, width, height, x - 3.15f * gap, low.pageY() * height, gap);
            }
        }
        return false;
    }

    private static boolean flatColumn(byte[] labels, byte[] raw, byte[] gray, int width, int height,
            float start, float y, float gap) {
        if (labels == null || raw == null || gray == null || raw.length != (long) width * height
                || labels.length != raw.length || gray.length != raw.length) return false;
        int left = Math.round(start), right = Math.round(start + .94f * gap);
        int top = Math.round(y - 1.65f * gap), bottom = Math.round(y + .67f * gap);
        if (left < 0 || right >= width || top < 0 || bottom >= height) return false;
        for (int x = left; x <= left + .45f * gap; x++) {
            int count = 0;
            for (int row = top; row <= bottom; row++)
                if (labels[row * width + x] == OmrMeasurePostProcessor.CLEF_OR_KEY) count++;
            if (count >= gap * 1.2f)
                return PrintedFlatGlyph.matches(raw, width, height, left, top, right, bottom, gap)
                        && PrintedFlatGlyph.matches(gray, width, height, left, top, right, bottom, gap);
        }
        return false;
    }

    /** Recover label-supported flats in aligned, shared-stem sixths. */
    static ScorePageInterpretation reconcileDyadFlats(
            ScorePageInterpretation score, byte[] labels, byte[] raw, byte[] normalized, int width, int height,
            java.util.function.Consumer<SourceLocalAccidental.ProvedMark> printed) {
        var notes = score.notes();
        ArrayList<ScoreNoteEvent> edited = null;
        for (int i = 0; i + 1 < notes.size(); i++) {
            var first = notes.get(i);
            var second = notes.get(i + 1);
            int measure = first.measureIndex();
            if (measure >= 0 && measure < score.measures().size() && first.beamCount() > 0
                    && cancelledFlatPair(notes, i, score.measures().get(measure), labels, raw, normalized, width, height)) {
                if (edited == null) edited = new ArrayList<>(notes);
                for (int owner = i; owner <= i + 1; owner++) {
                    var changed = notes.get(owner).withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FLAT);
                    edited.set(owner, changed);
                    printed.accept(new SourceLocalAccidental.ProvedMark(changed, changed.writtenAccidental(), false));
                }
                i++;
                continue;
            }
            if (first.staffCount() == 2 && first.staffIndex() == 0 && first.augmentationDots() == 1) {
                var high = first.staffStep() > second.staffStep() ? first : second;
                var low = high == first ? second : first;
                if (courtesyOctave(score, high, low, labels, raw, normalized, width, height)) {
                    if (edited == null) edited = new ArrayList<>(notes);
                    var explicit = high.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FLAT);
                    edited.set(high == first ? i : i + 1, explicit);
                    printed.accept(new SourceLocalAccidental.ProvedMark(explicit, explicit.writtenAccidental(), false));
                    printed.accept(new SourceLocalAccidental.ProvedMark(low, low.writtenAccidental(), false));
                    i++;
                }
                continue;
            }
            if (measure < 0 || measure >= score.measures().size() || second.measureIndex() != measure
                    || first.octaveShift() != second.octaveShift()
                    || first.stemDirection() != second.stemDirection()
                    || !ClosedMonophonicSixteenths.regularQuartetHead(first)
                    || !ClosedMonophonicSixteenths.regularQuartetHead(second)) continue;
            int interval = Math.abs(first.diatonicPitchIdentity() - second.diatonicPitchIdentity());
            if (interval != 5 && interval != 7) continue;
            boolean matchedDottedOctave = interval == 7
                    && first.augmentationDots() == second.augmentationDots()
                    && first.augmentationDots() >= 1 && first.augmentationDots() <= 2
                    && first.beamCount() == 2 && second.beamCount() == 2
                    && first.stemDirection() == -1
                    && first.tupletDivisor() == 1 && second.tupletDivisor() == 1;
            if (!matchedDottedOctave && (!regularDyadHead(first) || !regularDyadHead(second))) continue;
            var bar = score.measures().get(measure);
            float gap = (bar.bottom() - bar.top()) * height / 8.2f;
            if (gap < 10 || gap > 24
                    || Math.abs(headX(bar, first, width) - headX(bar, second, width)) > .20f * gap) continue;
            int start = i++;
            for (int owner = start; owner <= i; owner++) {
                var note = notes.get(owner);
                int current = note.writtenAccidental();
                float x = headX(bar, note, width), y = note.pageY() * height;
                if (interval == 7) {
                    var upper = notes.get(owner == start ? i : start);
                    float highY = upper.pageY() * height;
                    if (current != ScoreNoteEvent.ACCIDENTAL_SHARP
                            || upper.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FLAT
                            || Math.abs(y - highY - 3.5f * gap) > .30f * gap) continue;
                    float highX = headX(bar, upper, width);
                    float previous = previousAttack(notes, start, bar, width, gap, matchedDottedOctave);
                    if (!Float.isFinite(previous) || x - previous < 2.35f * gap
                            || agreedSharp(raw, normalized, width, previous, x, y, gap)
                            || !PrintedFlatGlyph.matchesOwnedInk(labels, raw, width, height, highX, highY, gap)
                            || !PrintedFlatGlyph.matchesOwnedInk(labels, normalized, width, height, highX, highY, gap))
                        continue;
                } else if (current != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        && current != ScoreNoteEvent.ACCIDENTAL_NATURAL) continue;
                if (!PrintedFlatGlyph.matchesOwnedInk(labels, raw, width, height, x, y, gap)
                        || !PrintedFlatGlyph.matchesOwnedInk(labels, normalized, width, height, x, y, gap)) continue;
                if (edited == null) edited = new ArrayList<>(notes);
                var corrected = note.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FLAT);
                edited.set(owner, corrected);
                printed.accept(new SourceLocalAccidental.ProvedMark(corrected, ScoreNoteEvent.ACCIDENTAL_FLAT, false));
            }
        }
        return edited == null ? score : score.withNotes(edited,
                java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    private static ScoreNoteEvent followingDyadCancellation(List<ScoreNoteEvent> notes, int columnEnd,
            ScoreNoteEvent head, MeasureRegion bar, byte[] raw, byte[] normalized,
            int width, int height, float gap, float x) {
        if (columnEnd + 2 >= notes.size()) return null;
        var a = notes.get(columnEnd + 1);
        var b = notes.get(columnEnd + 2);
        if (a.measureIndex() != head.measureIndex() || !beamedSixth(a, b, bar, width, gap)) return null;
        var next = a.pageY() > b.pageY() ? a : b;
        if (next.staffIndex() != head.staffIndex() || next.octaveShift() != head.octaveShift()
                || next.diatonicPitchIdentity() != head.diatonicPitchIdentity()
                || next.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_NATURAL) return null;
        float nextX = headX(bar, next, width);
        return nextX - x >= gap * 1.8f && nextX - x <= gap * 2.85f
                && agreedSign(raw, normalized, width, x, nextX, next.pageY() * height,
                        gap, ScoreNoteEvent.ACCIDENTAL_NATURAL) ? next : null;
    }

    private static boolean stackedCancellationSharp(byte[] raw, byte[] normalized, int width,
            float previous, float x, float y, float gap) {
        int sharp = ScoreNoteEvent.ACCIDENTAL_SHARP, natural = ScoreNoteEvent.ACCIDENTAL_NATURAL;
        float center = y + .14f * gap;
        var spines = AccidentalSlurSpines.prove(raw, width, previous, x, center, gap, sharp);
        if (spines.size() != 2 || !spines.equals(
                AccidentalSlurSpines.prove(normalized, width, previous, x, center, gap, sharp))) return false;
        for (int step = 0; step < 3; step++) {
            float naturalX = x - (1.17f + .065f * step) * gap;
            float naturalY = y - .37f * gap;
            float size = gap * (1 - .0625f * step);
            var prefix = AccidentalSlurSpines.prove(raw, width, previous, naturalX, naturalY, size, natural);
            if (prefix.size() != 2 || !prefix.equals(AccidentalSlurSpines.prove(
                    normalized, width, previous, naturalX, naturalY, size, natural))) continue;
            if (sameSpine(prefix.get(1), spines.get(0)) && prefix.get(0).right() < spines.get(0).left()) return true;
        }
        return false;
    }

    private static void retainRepeatedSharp(List<ScoreNoteEvent> notes, List<ScoreNoteEvent> edited,
            int owner, MeasureRegion bar, byte[] labels, byte[] raw, byte[] normalized,
            int width, int height, float gap) {
        var start = notes.get(owner);
        for (int i = owner + 1; i < notes.size(); i++) {
            var note = notes.get(i);
            if (note.measureIndex() != start.measureIndex()) return;
            if (note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || note.staffIndex() != start.staffIndex() || note.octaveShift() != start.octaveShift()
                    || note.diatonicPitchIdentity() != start.diatonicPitchIdentity()) continue;
            if (!dyadHead(note) || note.writtenAccidental() != start.writtenAccidental()) return;
            float x = headX(bar, note, width), y = note.pageY() * height;
            float previous = x;
            for (int j = i - 1; j >= owner; j--) {
                float earlier = headX(bar, notes.get(j), width);
                if (x - earlier < .7f * gap) continue;
                previous = earlier;
                break;
            }
            if (x - previous < 1.8f * gap || x - previous > 3.35f * gap
                    || !unmarkedRepeat(labels, raw, normalized, width, height, previous, x, y, gap)) return;
            edited.set(i, note.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_SHARP));
        }
    }

    static boolean unmarkedRepeat(byte[] labels, byte[] raw, byte[] normalized,
            int width, int height, float previous, float x, float y, float gap) {
        int left = Math.round(Math.max(previous + .62f * gap, x - 2.4f * gap));
        int right = Math.round(x - .65f * gap);
        int top = Math.round(y - 1.55f * gap), bottom = Math.round(y + 1.35f * gap);
        if (labels == null || labels.length != raw.length || left < 0 || right >= width
                || top < 0 || bottom >= height || left >= right) return false;
        int marked = 0;
        for (int column = left; column <= right; column++) {
            int continuous = 0;
            for (int row = top; row <= bottom; row++) {
                int pos = row * width + column;
                if (labels[pos] == OmrMeasurePostProcessor.CLEF_OR_KEY
                        && ((raw[pos] & 255) < 180 || (normalized[pos] & 255) < 180)) {
                    if (++marked > .16f * gap * gap || ++continuous > .4f * gap) return false;
                } else {
                    continuous = 0;
                }
            }
        }
        return !anySharp(raw, normalized, width, previous, x, y, gap)
                && !agreedSign(raw, normalized, width, previous, x, y, gap, ScoreNoteEvent.ACCIDENTAL_NATURAL)
                && !PrintedFlatGlyph.matchesOwnedInk(labels, raw, width, height, x, y, gap)
                && !PrintedFlatGlyph.matchesOwnedInk(labels, normalized, width, height, x, y, gap);
    }

    /** Resolve naturals when staff ink interrupts a spine or joins its crossbars. */
    static ScorePageInterpretation reconcileLedgerNaturals(ScorePageInterpretation score, byte[] labels,
            byte[] raw, byte[] normalized, int width, int height,
            java.util.function.Consumer<SourceLocalAccidental.ProvedMark> printed) {
        if (labels == null || raw == null || normalized == null || labels.length != (long) width * height
                || labels.length != raw.length || labels.length != normalized.length) return score;
        score = chordNaturals(score, labels, raw, normalized, width, height, printed);
        score = reconcileSharpLikeEighthNaturals(score, labels, raw, normalized, width, height, printed);
        score = reconcileOpeningNaturalStacks(score, labels, raw, normalized, width, height, printed);
        var notes = score.notes();
        ArrayList<ScoreNoteEvent> edited = null;
        for (int i = 1; i < notes.size(); i++) {
            var note = notes.get(i);
            int current = note.writtenAccidental();
            if (current == ScoreNoteEvent.ACCIDENTAL_NATURAL) {
                if (provesRetainedLedgerNatural(notes, i, score.measures(), raw, normalized, width, height))
                    printed.accept(new SourceLocalAccidental.ProvedMark(note, current, false));
                continue;
            }
            if (current != ScoreNoteEvent.ACCIDENTAL_FROM_KEY && current != ScoreNoteEvent.ACCIDENTAL_SHARP
                    && current != ScoreNoteEvent.ACCIDENTAL_FLAT) continue;
            int measure = note.measureIndex();
            if (measure < 0 || measure >= score.measures().size() || note.octaveShift() != 0) continue;
            var bar = score.measures().get(measure);
            float gap = (bar.bottom() - bar.top()) * height / 8.2f;
            if (gap < 10 || gap > 24 || !beamedNaturalHead(notes, i, bar, width, gap)) continue;
            float x = headX(bar, note, width), y = note.pageY() * height;
            float previousX = previousAttack(notes, i, bar, width, gap);
            float spacing = x - previousX;
            if (spacing < 1.8f * gap || spacing > 3.35f * gap || !Float.isFinite(spacing)
                    || agreedSharp(raw, normalized, width, previousX, x, y, gap)) continue;
            boolean proved = naturalWithLocalMask(labels, raw, normalized, width, height, previousX,
                    x, y, gap, y, gap, gap * 1.125f, false);
            float top = bar.top() * height;
            if (!proved && current == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && note.staffStep() >= 17 && y < top - 1.2f * gap
                    && followsSamePitchFlat(notes, i, bar, width, gap, previousX)) {
                proved = naturalWithLocalMask(labels, raw, normalized, width, height, previousX,
                        x, y, gap, y - .56f * gap, gap * .9375f, gap * .9375f, false);
            }
            if (!proved && note.stemDirection() <= 0 && y < top - gap * .35f) {
                if (y < top - gap * 1.2f) {
                    float center = current == ScoreNoteEvent.ACCIDENTAL_FLAT ? y - gap * .50f : y;
                    float size = current == ScoreNoteEvent.ACCIDENTAL_FLAT ? gap : gap * .875f;
                    proved = naturalWithLocalMask(labels, raw, normalized, width, height, previousX,
                            x, y, gap, center, size, size, true);
                } else {
                    float center = y + gap * .56f;
                    proved = naturalWithLocalMask(labels, raw, normalized, width, height, previousX,
                            x, y, gap, center, gap * .875f, gap * .875f, false);
                }
            }
            if (!proved) continue;
            if (edited == null) edited = new ArrayList<>(notes);
            var corrected = note.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL);
            edited.set(i, corrected);
            printed.accept(new SourceLocalAccidental.ProvedMark(corrected, ScoreNoteEvent.ACCIDENTAL_NATURAL, false));
        }
        return edited == null ? score : score.withNotes(edited,
                java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    /** Restore glyph provenance for an already-resolved natural without changing the note. */
    private static boolean provesRetainedLedgerNatural(List<ScoreNoteEvent> notes, int index,
            List<MeasureRegion> measures, byte[] raw, byte[] normalized, int width, int height) {
        var note = notes.get(index);
        int measure = note.measureIndex();
        if (raw == normalized || measure < 0 || measure >= measures.size()
                || note.kind() != ScoreNoteEvent.Kind.PITCHED || note.staffCount() != 1
                || note.visualSize() != ScoreNoteEvent.VisualSize.FULL || note.stemDirection() != -1
                || note.beamCount() < 1 || note.beamCount() > 2 || note.tiedFromPrevious()
                || note.boundaryTies() != 0 || note.crossStaffBeam() || note.octaveShift() != 0
                || (note.articulations() & NoteOrnament.GRACE) != 0) return false;
        var bar = measures.get(measure);
        float gap = (bar.bottom() - bar.top()) * height / 8.2f;
        float x = headX(bar, note, width), y = note.pageY() * height;
        float depth = (bar.top() * height - y) / gap;
        if (gap < 10 || gap > 24 || depth < .45f || depth > 2.7f) return false;
        var prior = notes.get(index - 1);
        if (prior.measureIndex() != measure || prior.staffIndex() != note.staffIndex()
                || prior.staffCount() != 1) return false;
        float previousX = headX(bar, prior, width);
        if (x - previousX < gap * 2.1f || x - previousX > gap * 8f
                || index + 1 < notes.size() && notes.get(index + 1).measureIndex() == measure
                        && headX(bar, notes.get(index + 1), width) - x < gap * .65f) return false;
        return PrintedLocalAccidentalInk.provesCloseNatural(
                raw, normalized, width, height, x, y, gap, previousX + gap * .32f);
    }

    /** Read the opposed ends of a natural before staff rules can supply sharp-like crossbars. */
    private static ScorePageInterpretation reconcileSharpLikeEighthNaturals(ScorePageInterpretation score,
            byte[] labels, byte[] raw, byte[] prepared, int width, int height,
            java.util.function.Consumer<SourceLocalAccidental.ProvedMark> printed) {
        var notes = score.notes();
        List<ScoreNoteEvent> edited = null;
        for (int i = 1; i < notes.size(); i++) {
            var first = notes.get(i - 1);
            var second = notes.get(i);
            int measure = first.measureIndex();
            if (measure != second.measureIndex() || measure < 0 || measure >= score.measures().size()
                    || first.staffIndex() != second.staffIndex() || first.clefBottomDiatonic() != second.clefBottomDiatonic()
                    || !plainEighthSixthHead(first) || !plainEighthSixthHead(second)
                    || Math.abs(first.positionInMeasure() - second.positionInMeasure()) > .013f
                    || Math.abs(first.staffStep() - second.staffStep()) != 5
                    || (i > 1 && anotherOpeningHead(notes.get(i - 2), first))
                    || (i + 1 < notes.size() && anotherOpeningHead(notes.get(i + 1), second))) continue;
            var region = score.measures().get(measure);
            float gap = Math.abs(first.pageY() - second.pageY()) * height * .4f;
            for (int owner = i - 1; owner <= i; owner++) {
                var note = notes.get(owner);
                if (note.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP || note.stemDirection() != -1
                        || !StackedNaturalColumn.naturalBesideSixth(labels, raw, prepared, width, height,
                                headX(region, note, width), note.pageY() * height, gap)) continue;
                if (edited == null) edited = new ArrayList<>(notes);
                var corrected = note.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL);
                edited.set(owner, corrected);
                printed.accept(new SourceLocalAccidental.ProvedMark(corrected, ScoreNoteEvent.ACCIDENTAL_NATURAL, false));
            }
        }
        return edited == null ? score : score.withNotes(edited,
                java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    private static boolean plainEighthSixthHead(ScoreNoteEvent note) {
        return note.staffCount() == 2 && note.kind() == ScoreNoteEvent.Kind.PITCHED
                && note.visualSize() == ScoreNoteEvent.VisualSize.FULL && note.beamCount() == 1
                && note.stemDirection() <= 0 && note.augmentationDots() == 0
                && note.tupletDivisor() == 1 && note.octaveShift() == 0 && !note.crossStaffBeam()
                && !note.tiedFromPrevious() && (note.articulations() & NoteOrnament.GRACE) == 0;
    }

    private static ScorePageInterpretation reconcileOpeningNaturalStacks(ScorePageInterpretation score,
            byte[] labels, byte[] raw, byte[] prepared, int width, int height,
            java.util.function.Consumer<SourceLocalAccidental.ProvedMark> printed) {
        var notes = score.notes();
        List<ScoreNoteEvent> edited = null;
        for (int i = 1; i < notes.size(); i++) {
            var a = notes.get(i - 1);
            var b = notes.get(i);
            int measure = a.measureIndex();
            if (measure <= 0 || measure != b.measureIndex() || measure >= score.measures().size()
                    || !beamedOpeningNaturalHead(a) || !beamedOpeningNaturalHead(b)
                    || Math.abs(a.positionInMeasure() - b.positionInMeasure()) > .013f
                    || Math.abs(a.staffStep() - b.staffStep()) != 5
                    || (i > 1 && anotherOpeningHead(notes.get(i - 2), a))
                    || (i + 1 < notes.size() && anotherOpeningHead(notes.get(i + 1), b))) continue;
            var region = score.measures().get(measure);
            float x = (headX(region, a, width) + headX(region, b, width)) * .5f;
            float upper = Math.min(a.pageY(), b.pageY()) * height;
            float lower = Math.max(a.pageY(), b.pageY()) * height;
            float gap = (lower - upper) * .4f;
            if (!StackedNaturalColumn.atOpeningDyad(labels, raw, prepared, width, height,
                    region.left() * width, x, upper, lower, gap)) continue;
            if (edited == null) edited = new ArrayList<>(notes);
            for (int owner = i - 1; owner <= i; owner++) {
                var corrected = notes.get(owner).withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL);
                edited.set(owner, corrected);
                printed.accept(new SourceLocalAccidental.ProvedMark(corrected, ScoreNoteEvent.ACCIDENTAL_NATURAL, false));
                carryNatural(notes, edited, owner, region, labels, raw, width, height, gap, true);
            }
        }
        return edited == null ? score : score.withNotes(edited,
                java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    /**
     * These naturals are proved after the ordinary accidental-state pass. Carry
     * the value through the same written voice, without creating a new mark.
     */
    private static void carryNatural(List<ScoreNoteEvent> original, List<ScoreNoteEvent> edited, int owner,
            MeasureRegion region, byte[] labels, byte[] raw, int width, int height, float gap, boolean opening) {
        var seed = original.get(owner);
        for (int i = owner + 1; i < original.size(); i++) {
            var note = original.get(i);
            if (note.measureIndex() != seed.measureIndex()) break;
            if (note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || note.staffIndex() != seed.staffIndex() || note.staffCount() != seed.staffCount()
                    || note.diatonicPitchIdentity() != seed.diatonicPitchIdentity() || note.octaveShift() != seed.octaveShift()
                    || note.positionInMeasure() <= seed.positionInMeasure() + .022f) continue;
            if (note.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || possibleCarryOverride(note, region, labels, raw, width, height, gap)) break;
            if (note.clefBottomDiatonic() != seed.clefBottomDiatonic()) continue;
            if (opening ? plainDownstemEighth(note)
                    : note.stemDirection() == seed.stemDirection() && note.stemDirection() != 0
                    && !note.tiedFromPrevious() && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                    && !note.crossStaffBeam()
                    && !ScoreNoteTiming.grace(note))
                edited.set(i, note.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL));
        }
    }

    private static boolean possibleCarryOverride(ScoreNoteEvent note, MeasureRegion region,
            byte[] labels, byte[] raw, int width, int height, float gap) {
        float x = headX(region, note, width), y = note.pageY() * height;
        int left = Math.round(x - gap * 1.57f), right = Math.round(x - gap * .52f);
        int top = Math.round(y - gap * 1.35f), bottom = Math.round(y + gap * 1.23f);
        if (left < 0 || right >= width || top < 0 || bottom >= height) return true;
        int supported = 0;
        for (int row = top; row <= bottom; row++)
            for (int column = left; column <= right; column++) {
                int pixel = row * width + column;
                if ((labels[pixel] == 3 || labels[pixel] == 5) && (raw[pixel] & 255) < 172
                        && ++supported >= gap * gap * .075f) return true;
            }
        return false;
    }

    private static boolean beamedOpeningNaturalHead(ScoreNoteEvent note) {
        return plainDownstemEighth(note) && note.positionInMeasure() >= .045f && note.positionInMeasure() <= .17f
                && note.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
    }

    private static boolean plainDownstemEighth(ScoreNoteEvent note) {
        return note.staffCount() == 2 && note.staffIndex() == 0 && note.kind() == ScoreNoteEvent.Kind.PITCHED
                && note.visualSize() == ScoreNoteEvent.VisualSize.FULL && note.beamCount() == 1
                && note.stemDirection() == -1 && note.augmentationDots() == 0
                && note.tupletDivisor() == 1 && note.octaveShift() == 0 && !note.crossStaffBeam()
                && !note.tiedFromPrevious() && (note.articulations() & NoteOrnament.GRACE) == 0;
    }

    private static boolean anotherOpeningHead(ScoreNoteEvent other, ScoreNoteEvent note) {
        return other.measureIndex() == note.measureIndex() && other.staffIndex() == note.staffIndex()
                && Math.abs(other.positionInMeasure() - note.positionInMeasure()) <= .022f;
    }

    private static boolean followsSamePitchFlat(List<ScoreNoteEvent> notes, int index, MeasureRegion bar,
            int width, float gap, float previousX) {
        var note = notes.get(index);
        for (int i = index - 1; i >= 0; i--) {
            var prior = notes.get(i);
            if (prior.measureIndex() != note.measureIndex() || headX(bar, prior, width) < previousX - .24f * gap)
                return false;
            if (Math.abs(headX(bar, prior, width) - previousX) <= .24f * gap
                    && prior.staffIndex() == note.staffIndex() && prior.octaveShift() == note.octaveShift()
                    && prior.kind() == ScoreNoteEvent.Kind.PITCHED
                    && prior.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FLAT
                    && prior.diatonicPitchIdentity() == note.diatonicPitchIdentity()) return true;
        }
        return false;
    }

    private static boolean beamedNaturalHead(List<ScoreNoteEvent> notes, int i, MeasureRegion bar,
            int width, float gap) {
        var head = notes.get(i);
        if (regularDyadHead(head)) return true;
        if (head.stemDirection() != 0 || !regularDyadHead(head.withStemDirection(-1))) return false;
        return i > 0 && beamedSixth(head, notes.get(i - 1), bar, width, gap)
                || i + 1 < notes.size() && beamedSixth(head, notes.get(i + 1), bar, width, gap);
    }

    private static float previousAttack(List<ScoreNoteEvent> notes, int index, MeasureRegion bar,
            int width, float gap) {
        return previousAttack(notes, index, bar, width, gap, false);
    }

    private static float previousAttack(List<ScoreNoteEvent> notes, int index, MeasureRegion bar,
            int width, float gap, boolean allowThirtySecond) {
        var note = notes.get(index);
        float x = headX(bar, note, width);
        for (int i = index - 1; i >= 0; i--) {
            var previous = notes.get(i);
            if (previous.measureIndex() != note.measureIndex()) return Float.NaN;
            float previousX = headX(bar, previous, width);
            if (x - previousX < .7f * gap) continue;
            if (regularDyadHead(previous)) return previousX;
            if (allowThirtySecond && previous.beamCount() == 3 && previous.augmentationDots() == 0
                    && previous.kind() == ScoreNoteEvent.Kind.PITCHED
                    && previous.staffIndex() == note.staffIndex()
                    && previous.stemDirection() == note.stemDirection()
                    && previous.tupletDivisor() == 1 && !previous.crossStaffBeam()
                    && previous.unbeamedDurationBeats() == 0) return previousX;
            return Float.NaN;
        }
        return Float.NaN;
    }

    private static boolean naturalWithLocalMask(byte[] labels, byte[] raw, byte[] normalized, int width,
            int height, float previousX, float x, float y, float gap, float center,
            float maskGap, float rawGap, boolean filterRules) {
        int left = (int) (x - 4 * gap), right = (int) (x + gap);
        int top = (int) (y - 3 * gap), bottom = (int) (y + 3 * gap);
        if (left < 0 || right >= width || top < 0 || bottom >= height) return false;
        var first = naturalMask(raw, labels, width, height, left, top, right, bottom, gap, filterRules);
        var second = naturalMask(normalized, labels, width, height, left, top, right, bottom, gap, filterRules);
        if (first == null || second == null) return false;
        int stride = right - left + 1, natural = ScoreNoteEvent.ACCIDENTAL_NATURAL;
        var spines = AccidentalSlurSpines.prove(first, stride, previousX - left, x - left, center - top, maskGap,
                natural);
        if (spines.size() != 2 || !spines.equals(AccidentalSlurSpines.prove(second, stride, previousX - left,
                x - left, center - top, maskGap, natural))) return false;
        if (!filterRules) {
            var original = AccidentalSlurSpines.prove(raw, width, previousX, x, center, rawGap, natural);
            if (original.size() != 2 || !original.equals(
                    AccidentalSlurSpines.prove(normalized, width, previousX, x, center, rawGap, natural))) return false;
            for (int i = 0; i < spines.size(); i++)
                if (Math.abs((spines.get(i).left() + left) - original.get(i).left()) > .2f * gap) return false;
        }
        for (var spine : spines) {
            int supported = 0;
            for (int row = spine.top(); row <= spine.bottom(); row++)
                for (int column = spine.left(); column <= spine.right(); column++) {
                    int at = (row + top) * width + column + left;
                    if (labels[at] == OmrMeasurePostProcessor.CLEF_OR_KEY
                            && (raw[at] & 255) < 190 && (normalized[at] & 255) < 190) supported++;
                }
            if (supported < gap * 2.5f) return false;
        }
        return true;
    }

    private static byte[] naturalMask(byte[] ink, byte[] labels, int width, int height,
            int left, int top, int right, int bottom, float gap, boolean filterRules) {
        if (filterRules) {
            var mask = FaintSharpInk.cropPairedCrossbars(ink, width, height, left, top, right, bottom, gap);
            if (mask != null) for (int i = 0; i < mask.length; i++) mask[i] = mask[i] == 0 ? (byte) 255 : 0;
            return mask;
        }
        byte[] mask = new byte[(right - left + 1) * (bottom - top + 1)];
        for (int row = top, i = 0; row <= bottom; row++)
            for (int column = left; column <= right; column++, i++) {
                int at = row * width + column;
                mask[i] = labels[at] == OmrMeasurePostProcessor.CLEF_OR_KEY ? ink[at] : (byte) 255;
            }
        return mask;
    }

    /** Read staggered accidentals where two beamed heads are only a third apart. */
    static ScorePageInterpretation reconcileSpacedThirds(ScorePageInterpretation score, byte[] labels,
            byte[] raw, byte[] normalized, int width, int height,
            java.util.function.Consumer<SourceLocalAccidental.ProvedMark> printed) {
        if (labels == null || raw == null || normalized == null || labels.length != (long) width * height
                || labels.length != raw.length || labels.length != normalized.length) return score;
        score = restoreInlineTrebleChord(score, labels, raw, normalized, width, height, printed);
        score = PianoSharpCarry.apply(score, labels, raw, normalized, width, height, printed);
        score = PairedSignatureTies.apply(score, normalized, raw, width, height);
        score = MixedQuartetTriplets.apply(score, normalized, raw, width, height);
        var notes = score.notes();
        ArrayList<ScoreNoteEvent> edited = null;
        for (int i = 1; i + 1 < notes.size(); i++) {
            var first = notes.get(i);
            var second = notes.get(i + 1);
            int measure = first.measureIndex();
            if (measure < 0 || measure >= score.measures().size() || second.measureIndex() != measure
                    || first.octaveShift() != 0 || second.octaveShift() != 0
                    || first.stemDirection() != second.stemDirection()
                    || !regularDyadHead(first) || !regularDyadHead(second)
                    || Math.abs(first.diatonicPitchIdentity() - second.diatonicPitchIdentity()) != 2) continue;
            var bar = score.measures().get(measure);
            float gap = (bar.bottom() - bar.top()) * height / 8.2f;
            float aX = headX(bar, first, width), bX = headX(bar, second, width);
            if (gap < 10 || gap > 24 || Math.abs(aX - bX) > .20f * gap) continue;
            int leftOwner = i++;
            int upper = first.pageY() < second.pageY() ? leftOwner : i;
            int lower = upper == leftOwner ? i : leftOwner;
            var high = notes.get(upper);
            var low = notes.get(lower);
            float x = headX(bar, high, width), y = high.pageY() * height;
            float lowX = headX(bar, low, width), lowY = low.pageY() * height;
            if (lowY - y < .8f * gap || lowY - y > 1.27f * gap) continue;
            float previous = previousAttack(notes, leftOwner, bar, width, gap);
            float spacing = x - previous;
            if (!(spacing >= 3.12f * gap && spacing <= 5.45f * gap)) continue;
            int highSign = high.writtenAccidental();
            boolean upperNatural = naturalWithLocalMask(labels, raw, normalized, width, height, previous,
                    x, y, gap, y, gap, gap, false)
                    || naturalWithLocalMask(labels, raw, normalized, width, height, previous,
                            x, y, gap, y, gap, gap * 1.125f, false);
            boolean upperSharp = agreeingThirdSharp(raw, normalized, width, previous, x, y, gap);
            if (highSign == ScoreNoteEvent.ACCIDENTAL_FROM_KEY || highSign == ScoreNoteEvent.ACCIDENTAL_NATURAL
                    || highSign == ScoreNoteEvent.ACCIDENTAL_SHARP) {
                int corrected = upperNatural && !upperSharp ? ScoreNoteEvent.ACCIDENTAL_NATURAL
                        : upperSharp && !upperNatural ? ScoreNoteEvent.ACCIDENTAL_SHARP : highSign;
                if (corrected != highSign) {
                    if (edited == null) edited = new ArrayList<>(notes);
                    var changed = high.withWrittenAccidental(corrected);
                    edited.set(upper, changed);
                    printed.accept(new SourceLocalAccidental.ProvedMark(changed, corrected, false));
                }
            }
            boolean upperFlat = highSign == ScoreNoteEvent.ACCIDENTAL_FLAT
                    && PrintedFlatGlyph.matchesOwnedInk(labels, raw, width, height, x, y, gap)
                    && PrintedFlatGlyph.matchesOwnedInk(labels, normalized, width, height, x, y, gap);
            int lowSign = low.writtenAccidental();
            if (lowSign == ScoreNoteEvent.ACCIDENTAL_NATURAL && low.staffStep() >= 12
                    && (low.staffStep() & 1) == 0 && low.stemDirection() == -1
                    && highSign == ScoreNoteEvent.ACCIDENTAL_FROM_KEY && !upperSharp && !upperNatural
                    && naturalWithLocalMask(labels, raw, normalized, width, height, previous,
                            lowX, lowY, gap, lowY, gap, gap, false)) {
                printed.accept(new SourceLocalAccidental.ProvedMark(low, ScoreNoteEvent.ACCIDENTAL_NATURAL, false));
            }
            if (upperNatural == upperFlat || !(lowSign == ScoreNoteEvent.ACCIDENTAL_NATURAL
                    || lowSign == ScoreNoteEvent.ACCIDENTAL_SHARP || lowSign == ScoreNoteEvent.ACCIDENTAL_FROM_KEY))
                continue;
            float staggeredX = lowX - 1.23f * gap;
            boolean flat = upperNatural
                    ? PrintedFlatGlyph.matchesOwnedInk(labels, raw, width, height, staggeredX, lowY, gap)
                        && PrintedFlatGlyph.matchesOwnedInk(labels, normalized, width, height, staggeredX, lowY, gap)
                    : staggeredFlat(raw, width, height, staggeredX, lowY, gap)
                        && staggeredFlat(normalized, width, height, staggeredX, lowY, gap);
            if (!flat) continue;
            if (edited == null) edited = new ArrayList<>(notes);
            var changed = low.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FLAT);
            edited.set(lower, changed);
            printed.accept(new SourceLocalAccidental.ProvedMark(changed, ScoreNoteEvent.ACCIDENTAL_FLAT, false));
        }
        return edited == null ? score : score.withNotes(edited,
                java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    private static boolean agreeingThirdSharp(byte[] raw, byte[] normalized, int width,
            float previous, float x, float y, float gap) {
        var source = AccidentalSlurSpines.prove(raw, width, previous, x, y, gap,
                ScoreNoteEvent.ACCIDENTAL_SHARP);
        if (source.size() != 2 || !source.equals(AccidentalSlurSpines.prove(normalized, width,
                previous, x, y, gap, ScoreNoteEvent.ACCIDENTAL_SHARP))) return false;
        for (var ink : List.of(raw, normalized)) {
            var interrupted = AccidentalSlurSpines.proveInterruptedSharp(ink, width, previous, x, y, gap);
            if (interrupted.size() != 2 || !sameSpine(source.get(0), interrupted.get(0))
                    || !sameSpine(source.get(1), interrupted.get(1))) return false;
        }
        return true;
    }

    private static boolean staggeredFlat(byte[] ink, int width, int height, float x, float y, float gap) {
        return PrintedFlatGlyph.matches(ink, width, height, Math.round(x - 1.85f * gap),
                Math.round(y - 1.8f * gap), Math.round(x - .72f * gap), Math.round(y + .85f * gap), gap);
    }

    private static boolean regularDyadHead(ScoreNoteEvent note) {
        return ClosedMonophonicSixteenths.regularQuartetHead(note)
                && note.augmentationDots() == 0 && note.tupletDivisor() == 1;
    }

    private static boolean dyadHead(ScoreNoteEvent note) {
        return note.stemDirection() == -1 && regularDyadHead(note);
    }

    // A dotted sixth can repeat the previous attack's written pitches under two new sharps.
    // Requiring both complete glyphs avoids extending the search window for ordinary single signs.
    private static boolean provedRepeatedDottedSixthSharps(
            ScoreNoteEvent previous, ScoreNoteEvent previousPartner, ScoreNoteEvent first, ScoreNoteEvent second,
            MeasureRegion bar, byte[] raw, byte[] normalized, int width, int height, float gap) {
        if (!dottedSixthSharpHead(first) || !dottedSixthSharpHead(second)
                || first.measureIndex() != second.measureIndex()
                || Math.abs(first.diatonicPitchIdentity() - second.diatonicPitchIdentity()) != 5) return false;
        var upper = first.pageY() < second.pageY() ? first : second;
        var lower = upper == first ? second : first;
        var priorUpper = previous.pageY() < previousPartner.pageY() ? previous : previousPartner;
        var priorLower = priorUpper == previous ? previousPartner : previous;
        if (!undottedSixthPredecessor(priorUpper, upper) || !undottedSixthPredecessor(priorLower, lower))
            return false;

        float x = headX(bar, upper, width), y = upper.pageY() * height;
        float lowerX = headX(bar, lower, width), lowerY = lower.pageY() * height;
        float priorX = headX(bar, priorUpper, width), priorLowerX = headX(bar, priorLower, width);
        float previousX = Math.max(priorX, priorLowerX);
        if (Math.abs(x - lowerX) > .20f * gap || Math.abs(priorX - priorLowerX) > .20f * gap
                || lowerY - y < 2.25f * gap || lowerY - y > 2.75f * gap
                || Math.abs(priorUpper.pageY() * height - y) > .20f * gap
                || Math.abs(priorLower.pageY() * height - lowerY) > .20f * gap
                || Math.min(x, lowerX) - previousX < 2.7f * gap
                || Math.max(x, lowerX) - previousX > 4.2f * gap) return false;

        return agreedSharp(raw, normalized, width, previousX, x, y, gap)
                && agreedSharp(raw, normalized, width, previousX, lowerX, lowerY, gap)
                && !agreedSign(raw, normalized, width, previousX, x, y, gap, ScoreNoteEvent.ACCIDENTAL_NATURAL)
                && !agreedSign(raw, normalized, width, previousX, lowerX, lowerY, gap, ScoreNoteEvent.ACCIDENTAL_NATURAL);
    }

    private static boolean dottedSixthSharpHead(ScoreNoteEvent note) {
        int sign = note.writtenAccidental();
        return ClosedMonophonicSixteenths.regularQuartetHead(note) && note.stemDirection() == -1
                && !note.tiedFromPrevious() && note.augmentationDots() == 1 && note.tupletDivisor() == 1
                && (sign == ScoreNoteEvent.ACCIDENTAL_FROM_KEY || sign == ScoreNoteEvent.ACCIDENTAL_NATURAL);
    }

    private static boolean undottedSixthPredecessor(ScoreNoteEvent previous, ScoreNoteEvent note) {
        return previous.measureIndex() == note.measureIndex()
                && ClosedMonophonicSixteenths.regularBeamHead(previous, 3)
                && previous.diatonicPitchIdentity() == note.diatonicPitchIdentity()
                && previous.octaveShift() == note.octaveShift()
                && previous.stemDirection() == -1 && !previous.tiedFromPrevious()
                && previous.augmentationDots() == 0 && previous.tupletDivisor() == 1;
    }

    private static boolean beamedSixth(ScoreNoteEvent a, ScoreNoteEvent b, MeasureRegion bar, int width, float gap) {
        if (a.kind() != ScoreNoteEvent.Kind.PITCHED || b.kind() != ScoreNoteEvent.Kind.PITCHED
                || a.measureIndex() != b.measureIndex() || a.octaveShift() != b.octaveShift()
                || Math.abs(a.diatonicPitchIdentity() - b.diatonicPitchIdentity()) != 5
                || Math.abs(headX(bar, a, width) - headX(bar, b, width)) > .20f * gap) return false;
        var upper = a.pageY() < b.pageY() ? a : b;
        var lower = upper == a ? b : a;
        return dyadHead(lower) && (dyadHead(upper) || upper.stemDirection() == 0
                && dyadHead(upper.withStemDirection(-1)));
    }

    // A staff rule can break the two thin uprights. A widened attack after a tied
    // head isolates the sign, whose shape and pitch must agree in both rasters.
    private static boolean sharpOnReturningNeighbor(ScorePageInterpretation score,
            ScoreNoteEvent prior, ScoreNoteEvent note, ScoreNoteEvent next,
            byte[] raw, byte[] normalized, int width, int height) {
        if (raw == normalized || note.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || note.tiedFromPrevious() || next.tiedFromPrevious()
                || note.measureIndex() < 0 || note.measureIndex() >= score.measures().size()
                || prior.staffStep() != note.staffStep() + 1 || next.staffStep() != prior.staffStep())
            return false;
        for (var head : List.of(prior, note, next)) {
            if (head.measureIndex() != note.measureIndex() || head.staffIndex() != note.staffIndex()
                    || head.staffCount() != 2 || head.clefBottomDiatonic() != note.clefBottomDiatonic()
                    || head.kind() != ScoreNoteEvent.Kind.PITCHED || head.crossStaffBeam()
                    || head.visualSize() != ScoreNoteEvent.VisualSize.FULL || head.augmentationDots() != 0
                    || head.beamCount() != 2 || head.stemDirection() != -1 || head.tupletDivisor() != 1
                    || (head.articulations() & NoteOrnament.GRACE) != 0) return false;
        }
        var bar = score.measures().get(note.measureIndex());
        float gap = (bar.bottom() - bar.top()) * height / 18;
        float x = headX(bar, note, width), y = note.pageY() * height;
        float lead = x - headX(bar, prior, width), tail = headX(bar, next, width) - x;
        if (gap < 10 || gap > 26 || lead < 2.7f * gap || lead > 3.6f * gap
                || tail < 1.25f * gap || tail > 2.3f * gap || lead < 1.3f * tail
                || Math.abs(y - prior.pageY() * height - .5f * gap) > .2f * gap
                || Math.abs(y - next.pageY() * height - .5f * gap) > .2f * gap) return false;
        int left = Math.round(x - 2.15f * gap), right = Math.round(x - .84f * gap);
        return OmrScoreInterpreter.provesBoundedSharpInk(normalized, width, height, x, y, gap, left, right)
                && OmrScoreInterpreter.provesBoundedSharpInk(raw, width, height, x, y, gap, left, right);
    }

    private static boolean ledgerHead(ScoreNoteEvent n) {
        return ClosedMonophonicSixteenths.regularQuartetHead(n) && n.stemDirection() == -1
                && n.augmentationDots() == 0 && n.tupletDivisor() == 1 && !n.tiedFromPrevious();
    }

    private static boolean agreedSign(byte[] a, byte[] b, int width, float previous, float x, float y,
            float gap, int accidental) {
        var first = AccidentalSlurSpines.prove(a, width, previous, x, y, gap, accidental);
        return first.size() == 2 && first.equals(AccidentalSlurSpines.prove(b, width, previous, x, y, gap, accidental));
    }

    private static boolean agreedSharp(byte[] a, byte[] b, int width, float previous, float x, float y, float gap) {
        var first = AccidentalSlurSpines.proveInterruptedSharp(a, width, previous, x, y, gap);
        return first.size() == 2 && first.equals(AccidentalSlurSpines.proveInterruptedSharp(b, width, previous, x, y, gap));
    }

    private static boolean sharpWithStaffRulesRemoved(byte[] ink, int width, int height,
            float previousX, float x, float y, float gap) {
        int left = (int) (x - 4 * gap), right = (int) (x + gap);
        int top = (int) (y - 3 * gap), bottom = (int) (y + 3 * gap);
        byte[] crop = FaintSharpInk.cropPairedCrossbars(ink, width, height, left, top, right, bottom, gap);
        if (crop == null) return false;
        for (int i = 0; i < crop.length; i++) crop[i] = crop[i] == 0 ? (byte) 255 : 0;
        int stride = right - left + 1;
        return !AccidentalSlurSpines.prove(crop, stride, previousX - left, x - left, y - top, gap,
                ScoreNoteEvent.ACCIDENTAL_SHARP).isEmpty();
    }

    private static boolean anySharp(byte[] a, byte[] b, int width, float previous, float x, float y, float gap) {
        return !AccidentalSlurSpines.proveInterruptedSharp(a, width, previous, x, y, gap).isEmpty()
                || !AccidentalSlurSpines.proveInterruptedSharp(b, width, previous, x, y, gap).isEmpty();
    }

    private static boolean coveredOpeningQuartet(List<ScoreNoteEvent> notes, int first) {
        if (first + 3 >= notes.size()) return false;
        var start = notes.get(first);
        for (int i = first + 1; i < first + 4; i++) {
            var n = notes.get(i);
            if (n.measureIndex() != start.measureIndex() || n.octaveShift() != 1 || !ledgerHead(n)) return false;
        }
        return true;
    }

    private static boolean sharpAtSoundingEntry(List<ScoreNoteEvent> notes, int owner, MeasureRegion bar,
            byte[] raw, byte[] normalized, int width, int height, float gap) {
        var n = notes.get(owner);
        int natural = n.diatonicPitchIdentity();
        for (int i = owner - 1; i >= Math.max(1, owner - 3); i--) {
            var earlier = notes.get(i);
            if (earlier.measureIndex() != n.measureIndex() || earlier.octaveShift() != 0 || !ledgerHead(earlier))
                return false;
            if (earlier.diatonicPitchIdentity() != natural + 7) continue;
            var previous = notes.get(i - 1);
            return earlier.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                    && previous.measureIndex() == n.measureIndex()
                    && agreedSign(raw, normalized, width, headX(bar, previous, width),
                            headX(bar, earlier, width), earlier.pageY() * height, gap,
                            ScoreNoteEvent.ACCIDENTAL_SHARP);
        }
        return false;
    }

    private static float headX(MeasureRegion bar, ScoreNoteEvent n, int width) {
        return (bar.left() + (bar.right() - bar.left()) * n.positionInMeasure()) * width;
    }

    static List<SourceLocalAccidental.PrintedMark> retain(
            List<SourceLocalAccidental.PrintedMark> original, ScorePageInterpretation score,
            byte[] labels, byte[] source, byte[] normalized, int width, int height) {
        long area = (long) width * height;
        if (width <= 0 || height <= 0 || labels == null || source == null || normalized == null
                || labels.length != area || source.length != area || normalized.length != area
                || score.notes().size() > 2048) return original;
        original = retainTripletSharps(original, score, source, normalized, width, height);
        if (PrintedAccidentalSpinePolicy.RETAINS_BEAMED_SIGN_OWNERS) {
            original = retainBeamedFlatAndNaturalMarks(original, score, labels, source, normalized, width, height);
        }
        var notes = score.notes();
        var marked = new HashSet<Integer>();
        for (var mark : original) marked.add(mark.noteIndex());
        boolean pending = false;
        for (int i = 0; i < notes.size(); i++) {
            if (!marked.contains(i) && eligible(notes.get(i))) {
                pending = true;
                break;
            }
        }
        if (!pending) return original;

        var measures = score.measures();
        var staffs = ScoreDynamicsDetector.alignStaffs(
                OmrScoreInterpreter.techniqueStaffs(labels, normalized, width, height, measures), notes, height);
        if (staffs.isEmpty() || staffs.size() > 128) return original;
        var heads = PrintedSlurContext.geometryHeads(notes, measures, width, height);
        var ordinary = PrintedSlurFrames.prepare(normalized, width, height, staffs, notes, heads);
        var supplemental = PrintedSlurFrames.prepareSupplemental(
                normalized, width, height, staffs, notes, heads, ordinary, measures);
        var frames = new ArrayList<>(ordinary.frames());
        frames.addAll(supplemental.frames());
        var proved = new ArrayList<SourceLocalAccidental.ProvedMark>();
        int remaining = 512;
        for (var frame : frames) {
            var ordered = frame.heads().stream()
                    .sorted(Comparator.comparingDouble(PrintedSlurOwners.Location::x)).toList();
            for (int i = 1; i < ordered.size(); i++) {
                var head = ordered.get(i);
                if (marked.contains(head.owner()) || head.grace()) continue;
                var note = notes.get(head.owner());
                if (!eligible(note) || !frame.track().verifiedAt(head.x())) continue;
                var prior = ordered.get(i - 1);
                var previousNote = notes.get(prior.owner());
                float gap = frame.track().at(head.x())[1];
                float separation = head.x() - prior.x();
                if (previousNote.measureIndex() != note.measureIndex()
                        || prior.staffIndex() != head.staffIndex()
                        || gap < 10 || gap > 24
                        || separation < gap * 2.5f || separation > gap * 4.1f
                        || i + 1 < ordered.size() && ordered.get(i + 1).x() - head.x() < gap * .65f)
                    continue;
                if (--remaining < 0) return original;
                int accidental = note.writtenAccidental();
                var first = AccidentalSlurSpines.prove(
                        source, width, prior.x(), head.x(), head.y(), gap, accidental);
                if (first.size() != 2) continue;
                var second = AccidentalSlurSpines.prove(
                        normalized, width, prior.x(), head.x(), head.y(), gap, accidental);
                if (second.size() != 2 || !sameSpine(first.get(0), second.get(0))
                        || !sameSpine(first.get(1), second.get(1))) continue;
                proved.add(new SourceLocalAccidental.ProvedMark(note, accidental, false));
            }
        }
        return SourceLocalAccidental.includeProvedLocalMarks(original, proved, notes);
    }

    /** Attach a literal sign to an already decoded single-note beam without changing its pitch. */
    private static List<SourceLocalAccidental.PrintedMark> retainBeamedFlatAndNaturalMarks(
            List<SourceLocalAccidental.PrintedMark> known, ScorePageInterpretation score,
            byte[] labels, byte[] raw, byte[] normalized, int width, int height) {
        var notes = score.notes();
        var owners = new HashSet<Integer>();
        for (var mark : known) owners.add(mark.noteIndex());
        var proved = new ArrayList<SourceLocalAccidental.ProvedMark>();
        for (int i = 1; i < notes.size(); i++) {
            var note = notes.get(i);
            var prior = notes.get(i - 1);
            int sign = note.writtenAccidental();
            if (owners.contains(i) || (sign != ScoreNoteEvent.ACCIDENTAL_FLAT
                        && sign != ScoreNoteEvent.ACCIDENTAL_NATURAL)
                    || !eligiblePitched(note) || !eligiblePitched(prior)
                    || note.measureIndex() != prior.measureIndex()
                    || note.stemDirection() != -1 || prior.stemDirection() != -1
                    || note.beamCount() < 2 || prior.beamCount() < 2
                    || note.tupletDivisor() != 1 || prior.tupletDivisor() != 1
                    || note.boundaryTies() != 0 || note.tiedFromPrevious()
                    || note.crossStaffBeam() || prior.crossStaffBeam()
                    || ((note.articulations() | prior.articulations()) & NoteOrnament.GRACE) != 0)
                continue;
            var bar = score.measures().get(note.measureIndex());
            float gap = (bar.bottom() - bar.top()) * height / 8.2f;
            float x = headX(bar, note, width), previous = headX(bar, prior, width), y = note.pageY() * height;
            if (gap < 10 || gap > 24 || x - previous < 2.45f * gap || x - previous > 4.15f * gap)
                continue;
            boolean glyph = sign == ScoreNoteEvent.ACCIDENTAL_FLAT
                    ? PrintedFlatGlyph.matchesOwnedInk(labels, raw, width, height, x, y, gap)
                            && PrintedFlatGlyph.matchesOwnedInk(labels, normalized, width, height, x, y, gap)
                    : agreedSign(raw, normalized, width, previous, x, y, gap, sign);
            if (glyph) proved.add(new SourceLocalAccidental.ProvedMark(note, sign, false));
        }
        return proved.isEmpty() ? known : SourceLocalAccidental.includeProvedLocalMarks(known, proved, notes);
    }

    private static List<SourceLocalAccidental.PrintedMark> retainTripletSharps(
            List<SourceLocalAccidental.PrintedMark> known, ScorePageInterpretation score,
            byte[] source, byte[] normalized, int width, int height) {
        var notes = score.notes();
        var marks = new java.util.TreeMap<Integer, SourceLocalAccidental.PrintedMark>();
        for (var mark : known) marks.put(mark.noteIndex(), mark);
        for (var group : score.beamSource().resolve().groups()) {
            var printed = group.source();
            if (printed.tupletMark() != ScoreBeamSource.TupletMark.UNNUMBERED
                    || !printed.bridges().equals(List.of(1, 1)) || !printed.hooks().isEmpty()
                    || group.columns().stream().anyMatch(c -> !c.usable() || c.owners().size() != 1
                            || c.source().members().size() != 1)) continue;
            var owners = group.columns().stream().map(c -> c.owners().get(0)).toList();
            int measure = notes.get(owners.get(0)).measureIndex();
            if (owners.stream().map(notes::get).anyMatch(n -> n.measureIndex() != measure
                    || !eligiblePitched(n) || n.beamCount() != 1 || n.tupletDivisor() != 3
                    || n.tupletNormalNotes() != 2 || n.crossStaffBeam() || n.tiedFromPrevious()
                    || n.augmentationDots() != 0 || (n.articulations() & NoteOrnament.GRACE) != 0)) continue;
            var bar = score.measures().get(measure);
            float gap = (bar.bottom() - bar.top()) * height / 8.2f;
            if (gap < 10 || gap > 25) continue;
            float left = bar.left() * width, span = (bar.right() - bar.left()) * width;
            for (int i = 1; i < owners.size(); i++) {
                int owner = owners.get(i);
                var note = notes.get(owner);
                if (marks.containsKey(owner) || note.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP)
                    continue;
                var previous = notes.get(owners.get(i - 1));
                float spacing = (note.positionInMeasure() - previous.positionInMeasure()) * span;
                if (spacing < gap * 2.5f || spacing > gap * 3.9f) continue;
                float x = left + span * note.positionInMeasure(), y = note.pageY() * height;
                if (OmrScoreInterpreter.printedStoppedHarmonicSharp(source, width, height, x, y, gap)
                        && OmrScoreInterpreter.printedStoppedHarmonicSharp(normalized, width, height, x, y, gap))
                    marks.put(owner, new SourceLocalAccidental.PrintedMark(owner, ScoreNoteEvent.ACCIDENTAL_SHARP));
            }
        }
        return marks.size() == known.size() ? known : List.copyOf(marks.values());
    }

    private static boolean eligiblePitched(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED
                && note.staffCount() == 1 && note.visualSize() == ScoreNoteEvent.VisualSize.FULL;
    }

    private static boolean eligible(ScoreNoteEvent note) {
        return eligiblePitched(note)
                && (note.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL
                        || note.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_SHARP);
    }

    private static boolean sameSpine(AccidentalSlurSpines.Spine a, AccidentalSlurSpines.Spine b) {
        return Math.abs(a.left() - b.left()) <= 2 && Math.abs(a.right() - b.right()) <= 2
                && Math.abs(a.top() - b.top()) <= 2 && Math.abs(a.bottom() - b.bottom()) <= 2;
    }

    /** A treble interruption can cover just one arpeggiated column before a bass return. */
    private static ScorePageInterpretation restoreInlineTrebleChord(ScorePageInterpretation score,
            byte[] labels, byte[] raw, byte[] gray, int width, int height,
            java.util.function.Consumer<SourceLocalAccidental.ProvedMark> printed) {
        if (raw == gray) return score;
        var notes = score.notes();
        ArrayList<ScoreNoteEvent> changed = null;
        for (int i = 0; i + 3 < notes.size(); i++) {
            var first = notes.get(i);
            if (!inlineBassChordTone(first) || first.measureIndex() < 0
                    || first.measureIndex() >= score.measures().size()) continue;
            var bar = score.measures().get(first.measureIndex());
            float gap = (bar.bottom() - bar.top()) * height / 18;
            float x = headX(bar, first, width);
            if (!Float.isFinite(gap + x) || gap < 12 || gap > 26 || x < 7 * gap || x + gap >= width) continue;
            int upperSharp = -1, lowerSharp = -1, last = i;
            for (; last < notes.size(); last++) {
                var n = notes.get(last);
                if (n.measureIndex() != first.measureIndex() || !inlineBassChordTone(n)
                        || Math.abs(headX(bar, n, width) - x) > gap * .18f) break;
                if (n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_SHARP) upperSharp = last;
            }
            if (last - i < 3 || last - i > 6 || upperSharp < 0) continue;
            int before = i - 1;
            while (before >= 0 && notes.get(before).measureIndex() == first.measureIndex()
                    && notes.get(before).staffIndex() == 0) before--;
            if (before < 0 || notes.get(before).measureIndex() != first.measureIndex()
                    || x - headX(bar, notes.get(before), width) < 5.6f * gap) continue;
            int after = last;
            while (after < notes.size() && notes.get(after).measureIndex() == first.measureIndex()
                    && notes.get(after).staffIndex() == 0) after++;
            if (after == notes.size() || notes.get(after).measureIndex() != first.measureIndex()
                    || notes.get(after).clefBottomDiatonic() != ScoreNoteEvent.CLEF_BASS
                    || headX(bar, notes.get(after), width) - x < 3.5f * gap) continue;
            var upper = notes.get(upperSharp);
            for (int j = i; j < last; j++) {
                var n = notes.get(j);
                if (n.staffStep() == upper.staffStep() - 2
                        && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY) lowerSharp = j;
            }
            if (lowerSharp < 0) continue;
            float y = upper.pageY() * height;
            float lowerY = notes.get(lowerSharp).pageY() * height;
            if (Math.abs(lowerY - y - gap) > gap * .2f || y < 3 * gap || lowerY + 3 * gap >= height) continue;
            gap = lowerY - y;
            float hint = y + upper.staffStep() * gap * .5f;
            boolean proved = true;
            for (var ink : List.of(raw, gray)) {
                var rules = PrintedDirectionStaff.printedRules(ink, width, height, x, hint, gap);
                if (rules == null || Math.abs(rules[0] - hint) > .24f * gap || Math.abs(rules[1] - gap) > .14f * gap
                        || !CompactTrebleClef.beforeArpeggio(labels, ink, width, height, x, rules[0], rules[1])
                        || !OmrScoreInterpreter.provesBoundedSharpInk(ink, width, height, x, y, gap,
                                Math.round(x - 1.85f * gap), Math.round(x - .6f * gap))
                        || !OmrScoreInterpreter.provesBoundedSharpInk(ink, width, height, x - gap, lowerY, gap,
                                Math.round(x - 2.85f * gap), Math.round(x - 1.6f * gap))) {
                    proved = false;
                    break;
                }
            }
            if (!proved) continue;
            if (changed == null) changed = new ArrayList<>(notes);
            for (int j = i; j < last; j++) {
                var n = notes.get(j).withClef(ScoreNoteEvent.CLEF_TREBLE);
                if (j == lowerSharp) n = n.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_SHARP);
                if (j == lowerSharp || j == upperSharp)
                    printed.accept(new SourceLocalAccidental.ProvedMark(n, n.writtenAccidental(), false));
                changed.set(j, n);
            }
            i = last - 1;
        }
        return changed == null ? score : score.withNotes(changed,
                java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    private static boolean inlineBassChordTone(ScoreNoteEvent n) {
        return n.staffCount() == 2 && n.staffIndex() == 1 && n.stemDirection() == 1
                && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && (n.clefBottomDiatonic() == ScoreNoteEvent.CLEF_UNKNOWN
                        || n.clefBottomDiatonic() == ScoreNoteEvent.CLEF_BASS) && n.beamCount() == 0
                && n.unbeamedDurationBeats() == 1 && !n.tiedFromPrevious() && !n.crossStaffBeam()
                && n.augmentationDots() == 0 && n.tupletDivisor() == 1 && n.octaveShift() == 0;
    }

    // A nearby clef can close a natural's open sides in the
    // symbol mask. Check the ink in both rasters at the spacing measured
    // from the other chord head, allowing a pixel of centroid jitter.
    private static ScorePageInterpretation chordNaturals(ScorePageInterpretation score, byte[] labels,
            byte[] raw, byte[] prepared, int width, int height,
            java.util.function.Consumer<SourceLocalAccidental.ProvedMark> printed) {
        var notes = score.notes();
        List<ScoreNoteEvent> edited = null;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP
                    && n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.tiedFromPrevious()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.crossStaffBeam() || ScoreNoteTiming.grace(n)
                    || n.measureIndex() < 0 || n.measureIndex() >= score.measures().size()) continue;
            int before = i - 1;
            while (before >= 0 && notes.get(before).measureIndex() == n.measureIndex()
                    && (notes.get(before).staffIndex() != n.staffIndex()
                    || n.positionInMeasure() - notes.get(before).positionInMeasure() < .02f)) before--;
            if (before < 0 || notes.get(before).measureIndex() != n.measureIndex()
                    || notes.get(before).clefBottomDiatonic() == n.clefBottomDiatonic()) continue;
            var bar = score.measures().get(n.measureIndex());
            float x = headX(bar, n, width), y = n.pageY() * height;
            for (int j = Math.max(0, i - 4); j <= Math.min(notes.size() - 1, i + 4); j++) {
                var q = notes.get(j);
                int steps = Math.abs(q.staffStep() - n.staffStep());
                if (steps < 2 || q.staffIndex() != n.staffIndex() || q.measureIndex() != n.measureIndex()
                        || q.clefBottomDiatonic() != n.clefBottomDiatonic() || q.kind() != ScoreNoteEvent.Kind.PITCHED
                        || q.visualSize() != ScoreNoteEvent.VisualSize.FULL || ScoreNoteTiming.grace(q)
                        || Math.abs(headX(bar, q, width) - x) > 2) continue;
                float gap = Math.abs(n.pageY() - q.pageY()) * height * 2 / steps;
                if (gap < 12 || gap > 26 || !PrintedLocalAccidentalInk.provesCloseNatural(
                        raw, prepared, width, height, x, y, gap, x - 2 * gap)) continue;
                boolean spines = false;
                for (int dx = -1; dx <= 1 && !spines; dx++)
                    spines = StackedNaturalColumn.naturalBesideSixth(labels, raw, prepared, width, height, x + dx, y, gap);
                if (!spines) continue;
                if (edited == null) edited = new ArrayList<>(notes);
                var corrected = n.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL);
                edited.set(i, corrected);
                carryNatural(notes, edited, i, bar, labels, raw, width, height, gap, false);
                printed.accept(new SourceLocalAccidental.ProvedMark(corrected, ScoreNoteEvent.ACCIDENTAL_NATURAL, false));
                break;
            }
        }
        return edited == null ? score : score.withNotes(edited,
                java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

}
