// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** A skewed oval may sit toward a nonexistent outer ledger, while two inner rules prove a space. */
final class LedgerSpacePhase {
    private LedgerSpacePhase() {}

    static int resolve(
            float position, float headY, float gap, float outer, float inner, float second) {
        int original = Math.round(position);
        if (!Float.isFinite(position)
                || !Float.isFinite(headY)
                || !Float.isFinite(gap)
                || gap < 8
                || Float.isFinite(outer)
                || !Float.isFinite(inner)
                || !Float.isFinite(second)
                || original % 2 != 0
                || original > -2 && original < 10) return original;
        int inward = original < 0 ? 1 : -1;
        float toward = (position - original) * inward;
        if (toward < .2f || toward > .5f || Math.abs(Math.abs(inner - second) - gap) > gap * .12f)
            return original;
        if ((inner - second) * inward <= 0) return original;
        float distance = (headY - inner) * inward / gap;
        if (distance < .55f || distance > .95f) return original;
        return original + inward;
    }

    /** Widely spaced ledger lines can put a head half a step farther from the staff
     * than the five-rule estimate. Count back to the staff from the printed head. */
    static boolean oneStepInward(ScoreNoteEvent n, MeasureRegion bar, byte[] raw, byte[] gray,
            int width, int height) {
        int step = n.staffStep();
        boolean lower = n.staffIndex() == 1 && step == -4;
        boolean raisedQuarter = n.staffIndex() == 0 && step == 14 && n.stemDirection() == 1
                && n.octaveShift() == 1 && n.beamCount() == 0 && n.unbeamedDurationBeats() == 1
                && n.augmentationDots() == 0 && n.tupletDivisor() == 1
                && (n.articulations() & ~(NoteArticulation.STACCATO | NoteArticulation.TENUTO)) == 0;
        if (!lower && (n.staffIndex() != 0 || step < 11 || step > 14)
                || n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                || !raisedQuarter && (n.beamCount() < 1 || n.beamCount() > 2
                        || n.octaveShift() != 0 || n.articulations() != 0)
                || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.crossStaffBeam()
                || n.stemDirection() == 0
                || n.harmonicSemitones() != 0 || n.openStringTouch() != null || raw == gray
                || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        && n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_NATURAL) return false;
        float gap = (bar.bottom() - bar.top()) * height / 18;
        float x = (bar.left() + n.positionInMeasure() * (bar.right() - bar.left())) * width;
        float y = n.pageY() * height;
        if (!Float.isFinite(gap + x + y) || gap < 12 || gap > 24 || x < 2 * gap || x + 2 * gap >= width
                || y < gap || y + gap >= height) return false;
        // Near the final divider, sample the long rules slightly inside the system.
        int anchor = Math.round(Math.min(x, bar.right() * width - 4.1f * gap));
        if (x - anchor > 4 * gap || anchor < 0) return false;
        // A high upstem tips the oval left of the ledger centre. Allow a small shift
        // toward the shaft, but still require two complete ledgers and the long staff rules.
        if (raisedQuarter) {
            float pitchGap = (bar.bottom() - bar.top()) * height / 20;
            float centre = x + Math.round(pitchGap * .11f);
            return ledgerStack(raw, width, height, centre, y, pitchGap, false, anchor, 2, true)
                    && ledgerStack(gray, width, height, centre, y, pitchGap, false, anchor, 2, true);
        }
        int levels = lower ? 1 : (step - 9) / 2;
        return ledgerStack(raw, width, height, x, y, gap, lower, anchor, levels, (step & 1) == 0)
                && ledgerStack(gray, width, height, x, y, gap, lower, anchor, levels, (step & 1) == 0);
    }

    private static boolean ledgerStack(byte[] ink, int width, int height, float x, float y, float gap,
            boolean lower, int anchor, int levels, boolean space) {
        int center = Math.round(x), radius = Math.round(1.4f * gap), inward = lower ? -1 : 1;
        int crossing = shortLedger(ink, width, height, center, radius, y, gap, lower);
        if (space != (crossing < 0)) return false;
        if (space) {
            // A broken outer line may still have a single visible end.
            int wing = Math.round(.75f * gap), flank = Math.round(.27f * gap) * width;
            for (int row = Math.round(y - .14f * gap); row <= y + .14f * gap; row++) {
                for (int side = -1; side <= 1; side += 2) {
                    int at = row * width + center + side * wing;
                    if ((ink[at] & 255) + 42 < Math.min(ink[at - flank] & 255, ink[at + flank] & 255))
                        return false;
                }
            }
        }
        int line = space ? shortLedger(ink, width, height, center, radius, y + inward * .58f * gap, gap, lower)
                : crossing;
        if (line < 0 || !FilledSparseBeamHead.completeInterior(ink, width, height, x, y, gap)) return false;
        float delta = (line - y) * inward;
        if (space ? delta < .42f * gap || delta > .84f * gap : Math.abs(delta) > .23f * gap) return false;
        for (int i = 1; i < levels; i++) {
            int next = shortLedger(ink, width, height, center, radius, line + inward * 1.12f * gap, gap, lower);
            int spacing = inward * (next - line);
            if (next < 0 || spacing < .85f * gap || spacing > 1.38f * gap) return false;
            line = next;
        }
        for (int offset = Math.round(.85f * gap); offset <= Math.round(1.42f * gap); offset++) {
            int edge = line + inward * offset;
            if (FlagRootStaffRule.matches(ink, width, height, edge, anchor, gap, 155)
                    && FlagRootStaffRule.matches(ink, width, height, Math.round(edge + inward * gap), anchor, gap, 155)
                    && FlagRootStaffRule.matches(ink, width, height, Math.round(edge + inward * 2 * gap), anchor, gap, 155))
                return true;
        }
        return false;
    }

    /** Three short rules above the top staff rule establish the space before a fourth ledger. */
    static boolean provesSpaceAboveThreeLedgers(byte[] gray, int width, int height,
            float x, float headY, float topRuleY, float gap) {
        if (gray == null || width < 1 || height < 1 || gray.length != (long) width * height
                || !Float.isFinite(x + headY + topRuleY + gap)) return false;
        int center = Math.round(x), radius = Math.round(1.4f * gap);
        if (!(gap >= 12 && gap <= 24) || center - radius < 0 || center + radius >= width
                || headY < gap || topRuleY + gap >= height
                || !FlagRootStaffRule.matches(gray, width, height, Math.round(topRuleY), center, gap, 180)
                || !FilledSparseBeamHead.completeInterior(gray, width, height, x, headY, gap)) return false;
        float previous = topRuleY;
        for (int i = 1; i <= 3; i++) {
            int ledger = shortLedger(gray, width, height, center, radius, topRuleY - i * gap, gap);
            float spacing = previous - ledger;
            if (ledger < 0 || spacing < .72f * gap || spacing > 1.28f * gap) return false;
            previous = ledger;
        }
        float above = previous - headY;
        return above >= .41f * gap && above <= .83f * gap
                && shortLedger(gray, width, height, center, radius, headY, gap) < 0
                && shortLedger(gray, width, height, center, radius, previous - gap, gap) < 0;
    }

    private static int shortLedger(byte[] ink, int width, int height, int x, int radius, float y, float gap) {
        return shortLedger(ink, width, height, x, radius, y, gap, false);
    }

    /** A compressed lower oval can sit at the projected third line with only two rules above it. */
    static boolean belowTwoLedgers(byte[] ink, int width, int height, float x, float y, float estimated) {
        if (estimated < 12 || estimated > 24 || !Float.isFinite(x + y + estimated)) return false;
        var staff = PrintedDirectionStaff.printedRules(ink, width, height, x, y - 3 * estimated, estimated);
        if (staff == null) return false;
        float gap = staff[1];
        int cx = Math.round(x), cy = Math.round(y), radius = Math.round(1.4f * gap);
        if (cx < radius || cx + radius >= width || cy < gap || cy + gap >= height
                || Math.abs(y - staff[0] - 3 * gap) > .2f * gap
                || !FilledSparseBeamHead.completeInterior(ink, width, height, x, y, gap)) return false;
        int first = shortLedger(ink, width, height, cx, radius, staff[0] + gap, gap, true);
        if (first < 0) return false;
        int second = shortLedger(ink, width, height, cx, radius, first + gap, gap, true);
        if (second - first < .9f * gap || second - first > 1.24f * gap
                || y - second < .48f * gap || y - second > .83f * gap) return false;
        // Retain the line pitch even when just one faint ledger wing survives.
        int wing = Math.round(.72f * gap), band = Math.round(.24f * gap);
        for (int row = cy - band; row <= cy + band; row++) {
            for (int side = -1; side <= 1; side += 2) {
                int at = row * width + cx + side * wing;
                int tone = ink[at] & 255;
                int paper = Math.min(ink[at - 2 * band * width] & 255, ink[at + 2 * band * width] & 255);
                if (tone < 155 || tone + 20 < paper) return false;
            }
        }
        return true;
    }

    private static int shortLedger(byte[] ink, int width, int height, int x, int radius, float y,
            float gap, boolean lower) {
        int tolerance = Math.round(.29f * gap), center = Math.round(y), run = 0;
        for (int row = Math.max(0, center - tolerance); row <= Math.min(height - 1, center + tolerance); row++) {
            int offset = row * width;
            int left = x, right = x;
            while (left > x - radius && (ink[offset + left - 1] & 255) < 155) left--;
            while (right < x + radius && (ink[offset + right + 1] & 255) < 155) right++;
            boolean bilateral = (ink[offset + x] & 255) < 155 && left > x - radius && right < x + radius
                    && x - left >= (lower ? .37f : .76f) * gap && right - x >= (lower ? .76f : .37f) * gap
                    && right - left + 1 >= 1.36f * gap;
            run = bilateral ? run + 1 : 0;
            if (run == 2) return row;
        }
        return -1;
    }
}
