// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.FilledHeadContours.printedFilledOval;
import static io.github.luckolite.interpreter.GraceNoteOwnership.sameGraceVoice;
import static io.github.luckolite.interpreter.HollowChordRecovery.enclosedHollowInk;
import static io.github.luckolite.interpreter.RasterEvidence.grayInk;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.ScoreGeometry.containingMeasureForStaff;
import static io.github.luckolite.interpreter.StaffHeadAssignment.nearestHeadStaff;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.List;

final class LedgerSpaceOwnership {
    private LedgerSpaceOwnership() {}

    // A tie crossing a rule leaves a pale, closed pocket above the
    // receiving head. Dark paper can defeat a fixed brightness threshold.
    static boolean incomingTieCell(byte[] labels, byte[] ink, byte[] raw, int w, int h,
            int x, int y, float g) {
        if (x < 2*g || x >= w-g || y < g || y >= h-2*g || g < 8 || g > 26) return false;
        int owner = (y + Math.round(g))*w + x;
        if (labels[owner] != OmrMeasurePostProcessor.NOTEHEAD || (ink[owner]&255) >= 120) return false;
        int radius = Math.round(.22f*g);
        int white = 0, arc = 0, shaft = 0, line = 0;
        for (int j = -radius; j <= radius; j++) {
            int at = (y - Math.round(.12f*g))*w + x + j;
            if ((ink[at]&255) > 185 && (raw[at]&255) > (raw[owner]&255) + 62) white++;
        }
        if (white <= radius) return false;
        for (int i = 0; i < Math.round(g); i++) {
            int col = x - i;
            for (int dy = -radius; dy <= radius; dy++) {
                int at = (y + dy)*w + col;
                if (labels[at] == OmrMeasurePostProcessor.SYMBOL
                        && (ink[at]&255) < 160 && (raw[at]&255) < 165) { arc++; break; }
            }
            int rule = (y - Math.round(.4f*g))*w + col;
            for (int dy = -1; dy <= 1; dy++)
                if (labels[rule+dy*w] == OmrMeasurePostProcessor.STAFF && (ink[rule+dy*w]&255)<155) {
                    line++;
                    break;
                }
            int row = (y + i - Math.round(.65f*g))*w + x;
            for (int dx = Math.round(.38f*g); dx <= .82f*g; dx++)
                if (labels[row+dx] == OmrMeasurePostProcessor.STEM_OR_REST
                        && (ink[row+dx]&255) < 160) { shaft++; break; }
        }
        return arc >= .65f*g && line >= .72f*g && shaft >= .65f*g;
    }

    static void markOpeningGraceSlurs(byte[] gray, byte[] raw, int width, int height,
            List<DetectedNote> notes, List<ScoreNoteEvent> events, java.util.Set<Component> upstems) {
        if (!sameRaster(gray, raw) || gray == raw) return;
        for (int i = 0; i + 2 < notes.size(); i++) {
            var first = notes.get(i);
            var event = first.event();
            if (event.positionInMeasure() > .15f || event.kind() != ScoreNoteEvent.Kind.PITCHED
                    || event.beamCount() > 1 || event.tiedFromPrevious() || event.crossStaffBeam()
                    || event.tupletDivisor() != 1 || !smallGraceHead(first)
                    || GraceNoteOwnership.adjacentGraceVoiceIndex(notes, i, -1) >= 0) continue;
            float gap = first.staffGap();
            int unison = -1;
            boolean chord = false;
            float anchor = 0;
            for (int j = i + 1; j < notes.size(); j++) {
                var next = notes.get(j);
                if (next.event().measureIndex() != event.measureIndex()) break;
                if (!sameGraceVoice(first, next)) continue;
                float dx = next.head().centerX() - first.head().centerX();
                if (dx < gap * 1.35f || dx > gap * 2.5f || anchor > 0 && Math.abs(dx - anchor) > gap * .35f
                        || next.head().area() < first.head().area() * 1.8f
                        || next.event().kind() != ScoreNoteEvent.Kind.PITCHED || next.event().beamCount() != 0) break;
                if (anchor == 0) anchor = dx;
                if (next.event().staffStep() != event.staffStep()) chord = true;
                else if (next.event().tiedFromPrevious() && next.event().boundaryTies() == 0
                        && Math.abs(next.head().centerY() - first.head().centerY()) <= gap * .25f) {
                    if (unison >= 0) {
                        unison = -1;
                        break;
                    }
                    unison = j;
                }
            }
            if (!chord || unison < 0 || !SlashedGraceFlagInk.shortUnisonFlag(
                    gray, raw, width, height, first.head().centerX(), first.head().centerY(), gap)) continue;
            var grace = GraceNoteOwnership.asEngravedGrace(event, 1).withStemDirection(1);
            grace = grace.withArticulations(grace.articulations() | NoteOrnament.GRACE_SLASH);
            notes.set(i, new DetectedNote(grace, first.head(), gap));
            upstems.add(first.head());
            events.set(i, grace);
            var principal = notes.get(unison);
            var attack = principal.event().withoutIncomingTie();
            notes.set(unison, new DetectedNote(attack, principal.head(), principal.staffGap()));
            events.set(unison, attack);
        }
    }

    /** A small slashed unison before a dotted chord can otherwise be consumed as a rest hook. */
    static void markDottedChordPrefixes(byte[] gray, byte[] raw, int width, int height,
            List<DetectedNote> notes, List<ScoreNoteEvent> events) {
        if (!sameRaster(gray, raw) || gray == raw) return;
        for (int i = 0; i + 2 < notes.size(); i++) {
            var first = notes.get(i);
            var event = first.event();
            if (event.positionInMeasure() > .15f || event.kind() != ScoreNoteEvent.Kind.PITCHED
                    || event.beamCount() != 0 || event.unbeamedDurationBeats() != 1
                    || event.tiedFromPrevious() || event.crossStaffBeam() || !compactDetachedGraceHead(first)
                    || GraceNoteOwnership.adjacentGraceVoiceIndex(notes, i, -1) >= 0) continue;
            float gap = first.staffGap();
            boolean unison = false, chord = false;
            for (int j = i + 1; j < notes.size(); j++) {
                var next = notes.get(j);
                if (next.event().measureIndex() != event.measureIndex()) break;
                if (!sameGraceVoice(first, next)) continue;
                float dx = next.head().centerX() - first.head().centerX();
                if (dx < gap * 1.35f || dx > gap * 2.5f || next.head().area() < first.head().area() * 1.8f
                        || next.event().kind() != ScoreNoteEvent.Kind.PITCHED
                        || next.event().augmentationDots() != 1 || next.event().beamCount() != 0
                        || next.event().unbeamedDurationBeats() != ScoreNoteEvent.DURATION_HALF) break;
                if (next.event().staffStep() != event.staffStep()) chord = true;
                else if (Math.abs(next.head().centerY() - first.head().centerY()) <= gap * .25f) unison = true;
            }
            if (!unison || !chord || !ShortDownstemGrace.singleFlag(raw, gray, width, height,
                    first.head().centerX(), first.head().centerY(), gap, -1)) continue;
            var grace = GraceNoteOwnership.asEngravedGrace(event, 1).withStemDirection(1);
            grace = grace.withArticulations(grace.articulations() | NoteOrnament.GRACE_SLASH);
            notes.set(i, new DetectedNote(grace, first.head(), gap));
            events.set(i, grace);
        }
    }

    /** A dotted upper hold can overlap a moving lower beam or a second hollow voice. */
    // The right oval of a displaced half-note second can land inside
    // the left head's dot window. A single common downshaft owns both.
    private static void joinedHalfSecond(List<DetectedNote> printed, List<ScoreNoteEvent> notes,
            byte[] gray, byte[] raw, int width, int height) {
        for (int i = 0; i < notes.size(); i++) {
            var left = notes.get(i);
            if (!plainSecondHalf(left) || left.augmentationDots() != 1 || (left.staffStep() & 1) == 0
                    || left.stemDirection() != 0) continue;
            var a = printed.get(i);
            float gap = a.staffGap();
            if (gap < 9 || gap > 28) continue;
            for (int j = i + 1; j < notes.size() && j <= i + 5; j++) {
                var right = notes.get(j);
                if (!plainSecondHalf(right) || right.staffStep() - left.staffStep() != 1
                        || right.stemDirection() != -1 || right.augmentationDots() != 0) continue;
                var b = printed.get(j);
                if (!sameGraceVoice(a, b)) continue;
                float dx = b.head().centerX() - a.head().centerX(), dy = a.head().centerY() - b.head().centerY();
                if (dx < 1.02f * gap || dx > 1.55f * gap || dy < .32f * gap || dy > .68f * gap) continue;
                int seam = Math.round((a.head().centerX() + b.head().centerX()) * .5f);
                int row = Math.round(a.head().centerY());
                if (!secondDownshaft(gray, width, height, seam, row, gap)
                        || !secondDownshaft(raw, width, height, seam, row, gap)) continue;
                notes.set(i, left.withBeamDotsAndStem(0, 0, -1).withPositionInMeasure(right.positionInMeasure()));
                break;
            }
        }
    }

    private static boolean plainSecondHalf(ScoreNoteEvent n) {
        return n.staffCount() == 2 && n.kind() == ScoreNoteEvent.Kind.PITCHED
                && n.visualSize() == ScoreNoteEvent.VisualSize.FULL && n.beamCount() == 0
                && n.unbeamedDurationBeats() == 2 && n.tupletDivisor() == 1 && !n.crossStaffBeam()
                && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0;
    }

    static boolean secondDownshaft(byte[] plane, int w, int h, int x, int y, float gap) {
        int reach = Math.round(gap * 2.6f), flank = Math.round(.3f * gap);
        if (x - reach < 0 || x + reach >= w || y - reach < 0 || y + reach >= h) return false;
        // Space to the right of the shared stem must be clear at dot height.
        for (int yy = y - Math.round(.25f * gap); yy <= y + Math.round(.25f * gap); yy++)
            for (int xx = x + Math.round(1.45f * gap); xx <= x + reach; xx++)
                if ((plane[yy * w + xx] & 255) < 165) return false;
        int start = y + Math.round(.8f * gap);
        int d = Math.round(.15f * gap);
        // A separate stem at either outside edge would instead support two voices.
        for (int side = -1; side <= 1; side += 2) {
            for (int dx = Math.round(gap); dx <= 1.55f * gap; dx++) {
                int up = 0, down = 0;
                for (int dy = Math.round(gap); dy <= reach; dy++) {
                    int p = y * w + x + side * dx;
                    if ((plane[p - dy * w] & 255) < 195) up++;
                    if ((plane[p + dy * w] & 255) < 195) down++;
                }
                if (Math.max(up, down) > 1.2f * gap) return false;
            }
        }
        for (int xx = x - d; xx <= x + d; xx++) {
            int hits = 0;
            for (int yy = start; yy <= y + reach; yy++) {
                int p = yy * w + xx, ink = plane[p] & 255;
                if (ink < 208 && ink + 30 < Math.min(plane[p - flank] & 255, plane[p + flank] & 255)) hits++;
            }
            if (hits >= .83f * (y + reach - start + 1)) return true;
        }
        return false;
    }

    static List<Component> restoreOpposedHollowValues(List<DetectedNote> printed,
            List<ScoreNoteEvent> notes, byte[] gray, byte[] raw, int width, int height) {
        if (!sameRaster(gray, raw) || gray == raw) return List.of();
        joinedHalfSecond(printed, notes, gray, raw, width, height);
        var repaired = new ArrayList<Component>();
        for (int i = 0; i + 1 < notes.size(); i++) {
            int high = notes.get(i).staffStep() > notes.get(i + 1).staffStep() ? i : i + 1;
            int low = high == i ? i + 1 : i;
            var upper = notes.get(high);
            var lower = notes.get(low);
            if (upper.staffCount() != 2 || upper.staffIndex() != 0 || upper.stemDirection() != 1
                    || upper.beamCount() != 0 || upper.augmentationDots() != 1
                    || lower.stemDirection() != -1 || lower.beamCount() != 1 || lower.augmentationDots() != 0
                    || upper.kind() != ScoreNoteEvent.Kind.PITCHED || lower.kind() != ScoreNoteEvent.Kind.PITCHED
                    || ScoreNoteTiming.grace(upper) || ScoreNoteTiming.grace(lower)
                    || upper.crossStaffBeam() || lower.crossStaffBeam() || upper.tupletDivisor() != 1
                    || lower.tupletDivisor() != 1 || !sameGraceVoice(printed.get(high), printed.get(low))) continue;
            var a = printed.get(high).head();
            var b = printed.get(low).head();
            float gap = printed.get(high).staffGap();
            float separation = (b.centerY() - a.centerY()) / gap;
            if (gap < 12 || gap > 26 || Math.abs(a.centerX() - b.centerX()) > gap * .17f
                    || separation < .9f || separation > 3.1f
                    || Math.abs(separation * 2 - upper.staffStep() + lower.staffStep()) > .48f
                    || a.maxX() + gap >= width || b.minX() < gap || a.centerY() < 2.3f * gap
                    || b.centerY() + 2.4f * gap >= height) continue;
            int flank = Math.round(gap * .35f);
            if (!enclosedHollowInk(gray, width, a, true) || !enclosedHollowInk(raw, width, a, true)
                    || !BassDyadRecovery.bassShaftContrast(gray, raw, width, a.maxX(), Math.round(a.centerY() - gap * 2),
                            Math.round(a.centerY() - gap * .60f), flank, true, .83f, gap * .20f)
                    || !BassDyadRecovery.bassShaftContrast(gray, raw, width, b.minX(), Math.round(b.centerY() + gap * .63f),
                            Math.round(b.centerY() + gap * 2.2f), flank, false, .76f, gap * .25f)) continue;
            if (upper.unbeamedDurationBeats() == ScoreNoteEvent.DURATION_QUARTER
                    && !enclosedHollowInk(gray, width, b, true) && !enclosedHollowInk(raw, width, b, true)
                    && PrintedCadenceDurations.hollowPocket(gray, width, height, a.centerX(), a.centerY(), gap)) {
                notes.set(high, upper.withBeamAndStem(0, 1, ScoreNoteEvent.DURATION_HALF));
                repaired.add(a);
            } else if (upper.unbeamedDurationBeats() == ScoreNoteEvent.DURATION_HALF
                    && low == i + 1 && high > 0 && sameGraceVoice(printed.get(high - 1), printed.get(high))
                    && PrintedCadenceDurations.hollowPocket(gray, width, height, b.centerX(), b.centerY(), gap)
                    && PrintedCadenceDurations.hollowPocket(raw, width, height, b.centerX(), b.centerY(), gap)) {
                var prefix = printed.get(high - 1);
                var grace = notes.get(high - 1);
                float distance = a.centerX() - prefix.head().centerX();
                if (grace.staffStep() != upper.staffStep() || !compactDetachedGraceHead(prefix)
                        || grace.beamCount() != 1 || distance < gap * 1.35f || distance > gap * 2.5f
                        || !ShortDownstemGrace.singleFlag(raw, gray, width, height,
                                prefix.head().centerX(), prefix.head().centerY(), gap, -1)) continue;
                notes.set(high - 1, GraceNoteOwnership.asEngravedGrace(grace, 1).withStemDirection(1)
                        .withArticulations(grace.articulations() | NoteOrnament.GRACE | NoteOrnament.GRACE_SLASH));
                notes.set(low, lower.withBeamAndStem(0, -1, ScoreNoteEvent.DURATION_HALF));
                repaired.add(b);
            }
        }
        return repaired;
    }

    static boolean compactDetachedGraceHead(DetectedNote note) {
        return note.event().augmentationDots() == 0 && compactDetachedGraceBody(note);
    }

    static boolean compactDetachedGraceBody(DetectedNote note) {
        float gap = note.staffGap();
        var head = note.head();
        return head.maxX() - head.minX() + 1 <= Math.ceil(gap * .83f)
                && head.maxY() - head.minY() + 1 <= Math.ceil(gap * .94f)
                && head.area() <= gap * gap * .57f;
    }

    /** A clipped mask can be small even when a full chord head fills the printed footprint. */
    static boolean fullPrintedHead(DetectedNote note, byte[] gray, byte[] source,
            int width, int height) {
        return note.event().beamCount() == 1
                && fullGraceCandidateInk(gray, width, height, note.head().centerX(), note.head().centerY(), note.staffGap())
                && (source == null || fullGraceCandidateInk(source, width, height,
                        note.head().centerX(), note.head().centerY(), note.staffGap()));
    }

    static boolean fullGraceCandidateInk(byte[] ink, int width, int height, float x, float y, float gap) {
        return fullGraceCandidateInk(ink, width, height, x, y, gap, 138);
    }

    static boolean fullGraceCandidateInk(byte[] ink, int width, int height, float x, float y,
            float gap, int threshold) {
        if (ink == null || ink.length != (long) width * height || !(gap >= 5 && gap <= 14)) return false;
        int cx = Math.round(x), cy = Math.round(y), radius = Math.round(.61f * gap);
        if (cx < radius || cy < radius || cx + radius >= width || cy + radius >= height) return false;
        int area = 0, broad = 0;
        for (int row = cy - radius; row <= cy + radius; row++) {
            int center = row * width + cx;
            if ((ink[center] & 255) >= threshold) continue;
            int span = 1;
            for (int i = 1; i <= radius && (ink[center - i] & 255) < threshold; i++) span++;
            for (int i = 1; i <= radius && (ink[center + i] & 255) < threshold; i++) span++;
            if (span >= Math.round(.95f * gap)) broad++;
            area += span;
        }
        return broad >= .65f * gap && area >= .94f * gap * gap;
    }

    /** A clipped semantic head can put its centre off the printed ellipse.
     * Seek the full-size body only while the candidate is well inside it. */
    static boolean printedHeadNearby(DetectedNote note, byte[] gray, byte[] source,
            int width, int height) {
        float gap = note.staffGap(), x = note.head().centerX(), y = note.head().centerY();
        if (!(gap >= 5 && gap <= 10) || note.event().beamCount() != 1
                || note.head().area() > gap * gap * .5f) return false;
        int reach = Math.round(.25f * gap);
        for (int dx = -reach; dx <= reach; dx += reach)
            for (int dy = -reach; dy <= reach; dy += reach)
                if ((dx != 0 || dy != 0)
                        && fullGraceCandidateInk(gray, width, height, x + dx, y + dy, gap)
                        && (source == null || fullGraceCandidateInk(source, width, height, x + dx, y + dy, gap)))
                    return true;
        return false;
    }

    /** Opposite sides of one stem can split a second into large and clipped masks. */
    static boolean metricalSecond(List<DetectedNote> notes, int index) {
        int prior = GraceNoteOwnership.adjacentGraceVoiceIndex(notes, index, -1);
        if (prior < 0) return false;
        var a = notes.get(prior);
        var b = notes.get(index);
        float gap = b.staffGap();
        return a.event().positionInMeasure() == b.event().positionInMeasure()
                && a.event().beamCount() == b.event().beamCount()
                && Math.abs(a.event().staffStep() - b.event().staffStep()) == 1
                && Math.abs(a.head().centerX() - b.head().centerX()) >= .7f * gap
                && Math.abs(a.head().centerX() - b.head().centerX()) <= 1.5f * gap
                && Math.abs(a.head().centerY() - b.head().centerY()) <= .8f * gap
                && a.head().area() + b.head().area() >= 1.08f * gap * gap;
    }

    static boolean smallGraceHead(DetectedNote n) {
        // Raster rounding can add a boundary pixel to both dimensions of a small
        // ellipse. Round its envelope outward before checking the filled area;
        // the attached stem and substantially larger principal remain required.
        return n.head().maxX() - n.head().minX() + 1 <= Math.ceil(n.staffGap() * .95f)
                && n.head().maxY() - n.head().minY() + 1 <= Math.ceil(n.staffGap() * .78f)
                && n.head().area() <= Math.ceil(n.staffGap() * .95f) * Math.ceil(n.staffGap() * .78f) * .8f
                && n.event().augmentationDots() == 0
                && n.event().unbeamedDurationBeats() < ScoreNoteEvent.DURATION_HALF;
    }

    /**
     * Cross heads denote an unpitched attack. A partial semantic mask can keep only one corner, so
     * inspect the two converging diagonals in the raw ink. Hollow oval sides diverge toward their
     * centre, the opposite topology.
     */
    private static boolean isUnpitchedCrossHead(
            byte[] gray, int width, int height, Component head, Staff staff) {

        return unpitchedCrossHead(gray, width, height, head, staff) != null;
    }

    /**
     * Preserve a complete shaft-owned X even when only a small corner is labelled. Its measured raw
     * body, rather than the clipped semantic area, owns nearby dots.
     */
    // A thin slur-like label may be the core of a filled head. Require a separate
    // labelled shaft, an ink bridge to it and white space on either side of the body.
    static Component completeStemmedSeed(byte[] labels, byte[] gray, byte[] raw, int width,
            int height, Component head, Staff staff) {
        Component cross = completeRawCrossHead(gray, width, height, head, staff);
        return cross == head ? filledDownstemCore(labels, gray, raw, width, height, head, staff.gap) : cross;
    }

    private static Component filledDownstemCore(byte[] labels, byte[] gray, byte[] raw, int width,
            int height, Component head, float gap) {
        int w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        if (w <= h * 1.8f || w > 1.15f * gap || h < .3f * gap || h > .6f * gap
                || head.area() < .18f * gap * gap || head.area() > .48f * gap * gap
                || !(gap >= 10 && gap <= 30) || gray == raw || !sameRaster(gray, raw)
                || labels == null || labels.length != gray.length || labels.length != (long) width * height)
            return head;
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        if (x < gap * 2 || x + gap * 2 >= width || y < gap || y + 4 * gap >= height) return head;
        int first = y + Math.round(gap), last = y + Math.round(3.1f * gap);
        for (int left = x - Math.round(.94f * gap); left <= x - Math.round(.62f * gap); left++) {
            int stem = 0;
            for (int row = first; row <= last; row++) {
                int i = row * width + left;
                if (labels[i] == 1 && (gray[i] & 255) < 165 && (raw[i] & 255) < 165) stem++;
            }
            if (stem < .8f * (last - first + 1)) continue;
            int right = x + Math.round(.64f * gap), half = Math.round(.25f * gap);
            int area = (right - left + 1) * (2 * half + 1);
            if (boundedFilledCore(gray, width, left, right, y, half, first, area)
                    && boundedFilledCore(raw, width, left, right, y, half, first, area))
                return new Component(area, left, right, y - half, y + half, head.centerX(), head.centerY());
        }
        return head;
    }

    private static boolean boundedFilledCore(byte[] ink, int width, int left, int right, int y,
            int half, int first, int area) {
        int band = half / 2;
        return grayInk(ink, width, left, right, y - half, y + half, 165) >= .9f * area
                && grayInk(ink, width, left, left, y + half, first, 165) >= .9f * (first - y - half + 1)
                && grayInk(ink, width, left - half, left - 1, y - band, y + band, 165) <= half
                && grayInk(ink, width, right + 3, right + 2 + half, y - band, y + band, 165) <= half;
    }

    private static Component completeRawCrossHead(
            byte[] gray, int width, int height, Component head, Staff staff) {
        Component cross = unpitchedCrossHead(gray, width, height, head, staff);
        if (cross == null || unpitchedStem(gray, width, height, cross, staff.gap) == null)
            return head;
        int area = 0;
        for (int y = cross.minY(); y <= cross.maxY(); y++)
            for (int x = cross.minX(); x <= cross.maxX(); x++)
                if ((gray[y * width + x] & 255) < 165) area++;
        return new Component(
                area, cross.minX(), cross.maxX(), cross.minY(), cross.maxY(), cross.centerX(), cross.centerY());
    }

    static int[] unpitchedStem(
            byte[] gray, int width, int height, Component head, float gap) {
        // A cross shaft meets an outer corner instead of the horizontal centre of an oval.
        // The existing shaft proof still requires at least 2.3 staff gaps of printed ink.
        return StemAttachmentEvidence.attachedRawStem(
                gray, width, height, head, gap, Math.max(1, Math.round(gap * .4f)), 170, 9);
    }

    static Component unpitchedCrossHead(
            byte[] gray, int width, int height, Component head, Staff staff) {
        if (gray == null
                || staff.gap < 9
                || head.maxX() - head.minX() > staff.gap * 1.7f
                || head.maxY() - head.minY() > staff.gap * 1.2f) return null;
        float gap = staff.gap;
        int inner = Math.max(2, Math.round(gap * .22f)),
                outer = Math.max(inner + 2, Math.round(gap * .38f));
        int radius = Math.round(gap),
                searchX = Math.round(gap * .8f),
                searchY = Math.round(gap * .65f);
        Component best = null;
        int bestSymmetry = Integer.MAX_VALUE;
        for (int cy = Math.max(outer, Math.round(head.centerY()) - searchY);
                cy <= Math.min(height - outer - 1, Math.round(head.centerY()) + searchY);
                cy++) {
            boolean rule = false;
            int ruleLeft = Math.max(0, Math.round(head.centerX() - gap * 3)),
                    ruleRight = Math.min(width - 1, Math.round(head.centerX() + gap * 3));
            for (int dy : new int[] {-outer, -inner, inner, outer}) {
                int ink = 0;
                for (int x = ruleLeft; x <= ruleRight; x++)
                    if ((gray[(cy + dy) * width + x] & 255) < 165) ink++;
                if (ink > (ruleRight - ruleLeft + 1) * .8f) rule = true;
            }
            if (rule) continue;
            for (int cx = Math.max(radius, Math.round(head.centerX()) - searchX);
                    cx <= Math.min(width - radius - 1, Math.round(head.centerX()) + searchX);
                    cx++) {
                int[] upper = crossHeadSides(gray, width, cx, cy - outer, radius, gap);
                if (upper == null) continue;
                int[] lower = crossHeadSides(gray, width, cx, cy + outer, radius, gap);
                if (lower == null) continue;
                int[] upperInner = crossHeadSides(gray, width, cx, cy - inner, radius, gap);
                int[] lowerInner = crossHeadSides(gray, width, cx, cy + inner, radius, gap);
                if (upperInner == null || lowerInner == null) continue;
                boolean converges = true;
                for (int[] pair : new int[][] {upper, lower}) {
                    int[] near = pair == upper ? upperInner : lowerInner;
                    if (near[1] - pair[1] < gap * .1f
                            || pair[2] - near[2] < gap * .1f
                            || pair[2] - pair[1] < gap * .45f) converges = false;
                }
                if (!converges
                        || Math.abs(upper[1] - lower[1]) > gap * .25f
                        || Math.abs(upper[2] - lower[2]) > gap * .25f) continue;
                int cornerMargin = Math.max(1, Math.round(gap * .2f));
                if (head.centerX() < Math.min(upper[0], lower[0]) - cornerMargin
                        || head.centerX() > Math.max(upper[3], lower[3]) + cornerMargin
                        || Math.abs(head.centerY() - cy) > outer + 1) continue;

                int symmetry =
                        Math.abs(upper[1] - lower[1])
                                + Math.abs(upper[2] - lower[2])
                                + Math.abs(upper[0] + upper[3] - 2 * cx)
                                + Math.abs(lower[0] + lower[3] - 2 * cx);
                if (symmetry < bestSymmetry) {
                    bestSymmetry = symmetry;
                    best =
                            new Component(
                                    head.area(),
                                    Math.min(upper[0], lower[0]),
                                    Math.max(upper[3], lower[3]),
                                    cy - outer,
                                    cy + outer,
                                    cx,
                                    cy);
                }
            }
        }
        // Touching hollow heads form a small X at their join. Two enclosed
        // counters above and below that join belong to the ovals, not a cross.
        if (best != null && Math.abs(head.centerY() - best.centerY()) > .28f * gap
                && stackedCounters(gray, width, height, Math.round(best.centerX()), Math.round(best.centerY()), gap))
            return null;
        return best;
    }

    private static boolean stackedCounters(byte[] ink, int width, int height, int x, int y, float gap) {
        int reach = Math.round(1.18f * gap);
        if (x < reach || x + reach >= width || y < reach || y + reach >= height) return false;
        for (int side : new int[]{-1, 1}) {
            int rows = 0;
            for (int offset = Math.round(.32f * gap); offset <= Math.round(.65f * gap); offset++) {
                int base = (y + side * offset) * width + x;
                int left = 0, right = 0;
                while (left < reach && (ink[base - left] & 255) >= 170) left++;
                while (right < reach && (ink[base + right] & 255) >= 170) right++;
                if (left < reach && right < reach && left + right >= .48f * gap) rows++;
            }
            int cap = 0;
            for (int offset = Math.round(.71f * gap); offset <= reach; offset++)
                if ((ink[(y + side * offset) * width + x] & 255) < 160) cap++;
            if (rows < 2 || cap < 2) return false;
        }
        return true;
    }

    private static int[] crossHeadSides(
            byte[] gray, int width, int cx, int y, int radius, float gap) {
        if ((gray[y * width + cx] & 255) < 165) return null;
        int left = cx - 1, right = cx + 1;
        while (left >= cx - radius && (gray[y * width + left] & 255) >= 165) left--;
        while (right <= cx + radius && (gray[y * width + right] & 255) >= 165) right++;
        if (left < cx - radius || right > cx + radius) return null;
        int begin = left, end = right;
        while (begin > cx - radius && (gray[y * width + begin - 1] & 255) < 165) begin--;
        while (end < cx + radius && (gray[y * width + end + 1] & 255) < 165) end++;
        if (left - begin + 1 < 2
                || end - right + 1 < 2
                || left - begin + 1 > gap * .55f
                || end - right + 1 > gap * .55f
                || end - begin < gap * .45f
                || end - begin > gap * 1.9f) return null;
        return new int[] {begin, left, right, end};
    }

    /** Restore the measured body around a fragment only when its own detached slashed shaft survives. */
    static Component completeSmallSlashedHead(byte[] prepared, byte[] original,
            int width, int height, Component seed, Staff staff,
            List<Component> components, List<MeasureRegion> measures) {
        float gap = staff.pitchGap;
        if (!sameRaster(prepared, original) || prepared == original || staff.index != 0 || gap < 12
                || seed.maxX() - seed.minX() + 1 < gap * .17f
                || seed.maxX() - seed.minX() + 1 >= gap * .38f
                || seed.maxY() - seed.minY() + 1 < gap * .37f
                || seed.maxY() - seed.minY() + 1 > gap * .69f
                || seed.area() < gap * gap * .065f) return null;
        int bar = containingMeasureForStaff(measures, seed.centerX() / width, seed.centerY() / height, staff, height);
        if (bar < 0 || seed.centerX() - measures.get(bar).left() * width > gap * 1.1f) return null;

        Component principal = null;
        for (var other : components) {
            float distance = other.centerX() - seed.centerX();
            if (distance < gap * 1.35f || distance > gap * 2.5f
                    || seed.centerY() - other.centerY() < gap * .48f || seed.centerY() - other.centerY() > gap * 1.35f
                    || other.area() < seed.area() * 5 || !plausibleHead(other, gap)
                    || containingMeasureForStaff(measures, other.centerX() / width,
                            other.centerY() / height, staff, height) != bar) continue;
            if (principal != null) return null;
            principal = other;
        }
        if (principal == null) return null;

        int cx = Math.round(seed.centerX()), cy = Math.round(seed.centerY());
        int half = Math.round(gap * .17f), flank = Math.round(gap * .62f);
        if (cx - flank < 0 || cx + flank >= width || cy - half < 0 || cy + half >= height) return null;
        int core = 0, addedArea = 0;
        for (int y = cy - half; y <= cy + half; y++) {
            int row = y * width;
            int originalPaper = Math.min(original[row + cx - flank] & 255, original[row + cx + flank] & 255);
            int preparedPaper = Math.min(prepared[row + cx - flank] & 255, prepared[row + cx + flank] & 255);
            for (int x = cx - half; x <= cx + half; x++)
                if (originalPaper - (original[row + x] & 255) >= 34
                        && preparedPaper - (prepared[row + x] & 255) >= 34) {
                    core++;
                    if (x < seed.minX() || x > seed.maxX() || y < seed.minY() || y > seed.maxY()) addedArea++;
                }
        }
        int diameter = half * 2 + 1;
        if (core < diameter * diameter * .80f) return null;
        for (int shaft = seed.maxX() + 1; shaft <= seed.maxX() + Math.round(gap * .24f); shaft++) {
            if (!SlashedGraceFlagInk.detachedUpstemPrefix(prepared, original, width, height,
                    seed.centerX(), seed.centerY(), shaft, gap)
                    || !compactSlashWing(prepared, original, width, height, shaft, seed.centerY(), gap)) continue;
            return new Component(seed.area() + addedArea, Math.min(seed.minX(), cx - half), shaft,
                    seed.minY(), seed.maxY(), seed.centerX(), seed.centerY());
        }
        return null;
    }

    /** Require the flag and slash to extend into clear space past the stem in both rasters. */
    private static boolean compactSlashWing(byte[] prepared, byte[] original, int width, int height,
            int shaft, float headY, float gap) {
        int left = Math.round(shaft - gap * .52f), right = Math.round(shaft + gap * 1.16f);
        int from = Math.round(shaft + gap * .30f), to = Math.round(shaft + gap * .82f);
        int top = Math.round(headY - gap * 1.18f), bottom = Math.round(headY - gap * .75f);
        if (left < 0 || right >= width || top < 1 || bottom >= height) return false;
        int columns = 0;
        for (int x = from; x <= to; x++) {
            for (int y = top; y <= bottom; y++) {
                int row = y * width, above = row - width;
                if (!shortGraceInk(prepared, original, row, x, left, right, 33)
                        || !shortGraceInk(prepared, original, above, x, left, right, 26)) continue;
                columns++;
                break;
            }
        }
        return columns >= (to - from + 1) * .7f;
    }

    private static boolean shortGraceInk(byte[] prepared, byte[] original,
            int row, int x, int left, int right, int minimumContrast) {
        return Math.min(prepared[row + left] & 255, prepared[row + right] & 255)
                        - (prepared[row + x] & 255) >= minimumContrast
                && Math.min(original[row + left] & 255, original[row + right] & 255)
                        - (original[row + x] & 255) >= minimumContrast;
    }

    static boolean ensembleLedgerSpace(byte[] labels, byte[] raw, int w, int h,
            Component head, Staff staff, List<Component> heads) {
        if (staff == null || staff.count < 3) return false;
        float gap = staff.pitchGap;
        float phase = (staff.pitchBottom + staff.pitchSlope * (head.centerX() - w * .5f) - head.centerY()) * 2 / gap;
        if (!(phase > 10.5f && phase < 14.5f || phase < -4.5f && phase > -6.5f)) return false;
        int towardStaff = phase > 0 ? 1 : -1;
        if (!LedgerSpaceRails.supported(raw, labels, w, h, Math.round(head.centerX()),
                Math.round(head.centerY()), gap, towardStaff)) return false;
        for (var peer : heads) {
            float distance = towardStaff * (peer.centerY() - head.centerY());
            if (distance > .8f * gap && distance < 2.7f * gap
                    && Math.abs(peer.centerX() - head.centerX()) < .3f * gap) return true;
        }
        return false;
    }

    /** A down- or up-stemmed triple flag can leave a head-sized fragment at its return.
     * Two neighboring returns can also outline an apparent oval between their shafts. */
    static boolean tripleFlagFragment(Component fragment, List<Component> heads, List<Staff> staffs,
            byte[] labels, byte[] gray, byte[] raw, int width, int height) {
        if (gray == raw || !sameRaster(gray, raw) || !sameRaster(labels, gray)
                || gray.length != (long) width * height) return false;
        Staff staff = nearestHeadStaff(staffs, fragment.centerY());
        if (staff == null) return false;
        float gap = staff.pitchGap;
        if (gap < 6 || gap > 26 || fragment.area() > .61f * gap * gap
                || fragment.maxX() - fragment.minX() > 1.55f * gap || fragment.maxY() - fragment.minY() > 1.3f * gap)
            return false;
        int x = Math.round(fragment.centerX()), y = Math.round(fragment.centerY()), r = Math.round(.7f * gap);
        if (x < r || x + r >= width || y < r || y + r >= height) return false;
        int symbols = 0;
        for (int row = y - r; row <= y + r; row++)
            for (int col = x - r; col <= x + r; col++) {
                int at = row * width + col;
                if (labels[at] == OmrMeasurePostProcessor.SYMBOL
                        && Math.max(gray[at] & 255, raw[at] & 255) < 170) symbols++;
            }
        if (symbols < .14f * gap * gap) return false;
        int outside = 0, inside = 0;
        for (var head : heads) {
            int side = head.centerY() > fragment.centerY() ? 1 : -1;
            float distance = side * (head.centerY() - fragment.centerY());
            if (distance < 1.35f * gap || distance > 3.25f * gap
                    || Math.abs(head.centerX() - fragment.centerX()) > 1.65f * gap
                    || !printedFilledOval(gray, width, head, gap) || !printedFilledOval(raw, width, head, gap)) continue;
            var shaft = PairedTremoloInk.stem(gray, width, height, head.centerX(), head.centerY(), gap, side);
            if (shaft == null || side * (shaft.headY() - shaft.endY()) < 4f * gap
                    || side * (shaft.headY() - shaft.endY()) > 5f * gap) continue;
            float dx = (fragment.centerX() - shaft.x()) / gap;
            float dy = side * (fragment.centerY() - shaft.endY()) / gap;
            boolean center = dx > .2f && dx < .85f && dy > 1.3f && dy < 2.4f;
            boolean far = dx > 1f && dx < 1.5f && dy > 2 && dy < 3.2f;
            boolean near = dx < -.1f && dx > -.75f && dy > 1.3f && dy < 2.45f;
            if (!center && !far && !near) continue;
            var source = PairedTremoloInk.stem(raw, width, height, head.centerX(), head.centerY(), gap, side);
            if (source == null || Math.abs(source.x() - shaft.x()) > .15f * gap
                    || Math.abs(source.endY() - shaft.endY()) > .2f * gap
                    || !attachedTripleFlag(labels, gray, width, height, shaft, gap, side)
                    || !attachedTripleFlag(labels, raw, width, height, source, gap, side)) continue;
            if (center) return true;
            if (far) outside = side;
            if (near) inside = side;
            if (inside != 0 && inside == outside) return true;
        }
        return false;
    }

    private static boolean attachedTripleFlag(byte[] labels, byte[] ink, int width, int height,
            PairedTremoloInk.Stem stem, float gap, int side) {
        if (side * (stem.headY() - stem.endY()) < 3.7f * gap) return false;
        int minimum = Math.max(2, Math.round(.24f * gap));
        // An even-width stem can put its reported center just left of its darkest column.
        for (int x = stem.x(); x <= stem.x() + 1 && x + gap < width; x++) {
            int mask = 0, shaft = 0;
            for (int d = 1; d < 3.65f * gap; d++) {
                int at = (stem.endY() + side * d) * width + x;
                if ((ink[at] & 255) >= 190) continue;
                shaft++;
                if (labels[at] == OmrMeasurePostProcessor.SYMBOL) mask++;
            }
            if (shaft < 3f * gap || mask < .8f * gap) continue;
            var axis = new PairedTremoloInk.Stem(x, stem.headY(), stem.endY());
            if (PairedTremoloInk.flagRibbons(ink, width, height, axis, gap, side, minimum, true)) return true;
        }
        return false;
    }

    /** A staff rule can seal the gap between a flag and its shaft in either direction. */
    static boolean singleReturnPocket(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            int cx, int cy, float gap) {
        if (gray == raw || !sameRaster(gray, raw) || !sameRaster(labels, gray)
                || gray.length != (long) width * height || !(gap >= 6 && gap <= 30)
                || cx < gap || cx + gap >= width
                || cy < gap || cy + 3 * gap >= height) return false;
        return flagChannel(labels, gray, raw, width, height, cx, cy, gap, 1, false)
                || flagChannel(labels, gray, raw, width, height, cx, cy, gap, 1, true)
                || cy >= 3 * gap && flagChannel(labels, gray, raw, width, height, cx, cy, gap, -1, true);
    }

    // Both returns curl to the right. For a wider pocket, the staff can hide
    // the channel near its centre. Require an exact shared axis and evidence
    // of both the turn and the far arm beyond the proposed head.
    private static boolean flagChannel(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            int cx, int cy, float gap, int sign, boolean wide) {
        int first = cx - Math.round((wide ? .82f : .6f) * gap);
        int last = cx - Math.round((wide ? .6f : .15f) * gap);
        for (int x = first; x <= last; x++) {
            int separated = 0, near = 0, far = 0;
            for (int dy = -Math.round(.35f * gap); dy <= Math.round((wide ? 1.2f : .95f) * gap); dy++) {
                int at = (cy + sign * dy) * width + x;
                if (labels[at] != OmrMeasurePostProcessor.STEM_OR_REST) continue;
                int middle = at + Math.round(.4f * gap);
                if ((gray[middle] & 255) - (gray[at] & 255) < 65
                        || (raw[middle] & 255) - (raw[at] & 255) < 40) continue;
                for (int i = at + Math.round(.65f * gap); i <= at + Math.round((wide ? 1.25f : 1.1f) * gap); i++)
                    if (labels[i] == OmrMeasurePostProcessor.SYMBOL
                            && (gray[middle] & 255) - (gray[i] & 255) >= 65
                            && (raw[middle] & 255) - (raw[i] & 255) >= 40) {
                        separated++;
                        if (dy <= .2f * gap) near++;
                        if (dy >= .65f * gap) far++;
                        break;
                    }
            }
            if (separated < .65f * gap || wide && (near < 2 || far < .25f * gap)) continue;
            int offset = Math.round(.65f * gap);
            int left = sign > 0 ? x + 2 : x - offset;
            int right = sign > 0 ? x + offset : x - 2;
            int shaft = x;
            FadedNoteheadRecovery.StemOwner owner = (axis, row, direction) -> direction == sign
                    && Math.abs(axis - shaft) <= (wide ? 0 : 1);
            if (FadedNoteheadRecovery.flagPocketOnOwnedStem(labels, gray, width, height,
                    left, cy, right, cy, gap, owner)
                    && FadedNoteheadRecovery.flagPocketOnOwnedStem(labels, raw, width, height,
                            left, cy, right, cy, gap, owner)) return true;
        }
        return false;
    }

    /** A double flag may enclose a small white pocket. Keep that ink with its printed stem. */
    // The space below a staff rule and above a tie can look like a
    // pale filled oval when the tie ends against the next chord stem.
    static boolean tiePocket(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            int x, int y, float gap) {
        return tiePocket(labels, gray, raw, w, h, x, y, gap, false);
    }

    // At the outgoing end the stem is on the left of the bright wedge.
    // Its owning head is a staff space farther left, below the tie.
    static boolean tiePocket(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            int x, float centerY, float gap, boolean outgoing) {
        int y = (int)centerY;
        if (gap < 7 || gap > 25 || x < 2 * gap || x + 2 * gap >= w
                || y < gap || y + 2 * gap >= h) return false;
        int radius = Math.round(gap * .22f);
        int bright = 0, rule = 0, curve = 0, shaft = 0, head = 0;
        for (int dx = -radius; dx <= radius; dx++) {
            int p = y * w + x + dx;
            if ((gray[p] & 255) >= 210 && (raw[p] & 255) >= 174) bright++;
        }
        if (bright <= radius) return false;
        int side = outgoing ? -1 : 1;
        int ruleRow = outgoing ? Math.round(centerY - .35f*gap) : y - Math.round(.35f*gap);
        int ownerX = outgoing ? x - Math.round(gap) : x;
        int reach = Math.round(.6f * gap);
        for (int dx = -reach; dx <= radius; dx++) {
            int p = ruleRow * w + x + side * dx;
            if (labels[p] == OmrMeasurePostProcessor.STAFF && (gray[p] & 255) < 150 && (raw[p] & 255) < 145) rule++;
            int row = y + Math.round(.25f * gap + dx * .42f);
            for (int dy = -1; dy <= 1; dy++) {
                int q = (row + dy) * w + x + side * dx;
                if (labels[q] == OmrMeasurePostProcessor.SYMBOL && (gray[q] & 255) < 154 && (raw[q] & 255) < 145) {
                    curve++;
                    break;
                }
            }
        }
        for (int dy = -radius; dy <= reach; dy++) {
            int p = (y + dy) * w + x + side * reach;
            if (labels[p] == OmrMeasurePostProcessor.STEM_OR_REST) shaft++;
            if (labels[(y + dy + Math.round(1.25f * gap)) * w + ownerX] == OmrMeasurePostProcessor.NOTEHEAD) head++;
        }
        int n = reach + radius + 1;
        return rule >= n * .7f && curve >= n * .65f && shaft >= n * .7f && head >= n * .65f;
    }

    // A steep grace beam crosses staff lines beside the upper cue, creating
    // a closed pocket. Trace it back to the shaft of the lower cue.
    static boolean steepCueRail(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component left, Component right, float gap) {
        float dx = right.centerX() - left.centerX(), rise = left.centerY() - right.centerY();
        if (!(gap >= 7 && gap <= 30) || dx < .78f * gap || dx > 1.55f * gap
                || rise < 3.5f * gap || rise > 6 * gap || Math.max(left.area(), right.area()) > .78f * gap * gap
                || Math.min(left.area(), right.area()) < .3f * gap * gap
                || gray == raw || !sameRaster(gray, raw) || !sameRaster(labels, gray)
                || gray.length != (long) width * height || right.centerY() < 3 * gap
                || left.maxX() < gap || right.maxX() + gap >= width || left.centerY() >= height) return false;
        int covered = 0;
        int start = Math.round(right.centerY() - .75f * gap), end = Math.round(right.centerY() - 2.3f * gap);
        int radius = Math.round(.23f * gap);
        for (int y = start; y >= end; y--) {
            int x = Math.round(left.maxX() + (right.maxX() - left.maxX()) * (start - y) / (float) (start - end));
            int dark = 0;
            for (int p = y * width + x - radius; p <= y * width + x + radius; p++)
                if (labels[p] == OmrMeasurePostProcessor.SYMBOL && Math.max(gray[p] & 255, raw[p] & 255) < 170)
                    dark++;
            if (dark >= .18f * gap) covered++;
        }
        if (covered < .7f * (start - end + 1)) return false;
        var shaft = SingleShaftChords.directionalVoiceShaft(gray, width, height, left, gap, -1, 195, 3f);
        var witness = SingleShaftChords.directionalVoiceShaft(raw, width, height, left, gap, -1, 195, 3f);
        return shaft != null && witness != null && Math.max(shaft[1], witness[1]) < right.centerY() + .5f * gap;
    }

    static boolean recoveredHookPocket(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component pocket, List<Component> heads, float gap) {
        if (gray == raw || !sameRaster(gray, raw) || !sameRaster(labels, gray)
                || gray.length != (long) width * height || gap < 6 || gap > 30
                || pocket.minX() < 0 || pocket.maxX() >= width || pocket.minY() < 0 || pocket.maxY() >= height)
            return false;
        if (incomingTieCell(labels, gray, raw, width, height, Math.round(pocket.centerX()),
                Math.round(pocket.centerY()), gap)
                || tiePocket(labels, gray, raw, width, height, Math.round(pocket.centerX()),
                Math.round(pocket.centerY()), gap)
                || tiePocket(labels, gray, raw, width, height, (int)pocket.centerX(),
                        pocket.centerY(), gap, true)) return true;
        int symbols = 0, observed = 0;
        for (int y = pocket.minY(); y <= pocket.maxY(); y++)
            for (int x = pocket.minX(); x <= pocket.maxX(); x++) {
                int at = y * width + x;
                if (labels[at] == OmrMeasurePostProcessor.NOTEHEAD) observed++;
                if (labels[at] == OmrMeasurePostProcessor.SYMBOL
                        && Math.max(gray[at] & 255, raw[at] & 255) < 155) symbols++;
            }
        if (observed > .08f * gap * gap || symbols < .23f * gap * gap) return false;
        if (observed == 0) {
            for (var right : heads) {
                float dy = right.centerY() - pocket.centerY();
                if (dy < .72f * gap || dy > 1.35f * gap || Math.abs(right.centerX() - pocket.centerX()) > .5f * gap)
                    continue;
                for (var left : heads)
                    if (steepCueRail(labels, gray, raw, width, height, left, right, gap)) return true;
            }
        }
        if (observed == 0 && singleReturnPocket(labels, gray, raw, width, height,
                Math.round(pocket.centerX()), Math.round(pocket.centerY()), gap)) return true;
        for (var head : heads) {
            float distance = Math.abs(head.centerY() - pocket.centerY());
            if (distance < 1.45f * gap || distance > 3.5f * gap
                    || Math.abs(head.centerX() - pocket.centerX()) > 1.6f * gap
                    || !printedFilledOval(gray, width, head, gap)
                    || !printedFilledOval(raw, width, head, gap)) continue;
            int sign = head.centerY() > pocket.centerY() ? 1 : -1;
            var shaft = PairedTremoloInk.stem(gray, width, height, head.centerX(), head.centerY(), gap, sign);
            var source = PairedTremoloInk.stem(raw, width, height, head.centerX(), head.centerY(), gap, sign);
            if (shaft == null || source == null || Math.abs(shaft.x() - source.x()) > .18f * gap
                    || Math.abs(shaft.endY() - source.endY()) > .2f * gap) continue;
            float dx = pocket.centerX() - shaft.x(), dy = sign * (pocket.centerY() - shaft.endY());
            if (dx < .16f * gap || dx > .85f * gap || dy < .52f * gap || dy > 2.2f * gap) continue;
            // Only a printed third return can own a pocket beyond the second.
            boolean third = dy > 1.65f * gap;
            int minimum = Math.max(2, Math.round(.31f * gap));
            if (PairedTremoloInk.flagRibbons(gray, width, height, shaft, gap, sign, minimum, third)
                    && PairedTremoloInk.flagRibbons(raw, width, height, source, gap, sign, minimum, third)) return true;
            // At small print sizes the rounded flag tip may fall one row inside the first stroke.
            // Never override a segmented head or combine returns from different sampling phases.
            if (third && observed == 0 && gap <= 10
                    && PairedTremoloInk.adjacentThirdReturn(gray, raw, width, height,
                            shaft, source, gap, sign, minimum)) return true;
        }
        return false;
    }

    /** Parallel returns on a shared chord shaft can surround a false hollow head. */
    static boolean doubleFlagChordPocket(byte[] prepared, byte[] source, int width, int height,
            Component pocket, List<Component> heads, float gap) {
        if (prepared == source || !sameRaster(prepared, source) || prepared.length != (long) width * height
                || gap < 6.5f || gap > 13 || pocket.maxX() - pocket.minX() + 1 > 1.65f * gap
                || pocket.maxY() - pocket.minY() + 1 > 1.5f * gap) return false;
        int pad = Math.max(1, Math.round(.19f * gap));
        int first = Math.max(1, pocket.minX() - pad);
        int last = Math.min(width - 2, pocket.minX() + Math.round(.42f * gap));
        int earliest = Math.max(0, Math.round(pocket.centerY() - 1.73f * gap));
        int latest = Math.round(pocket.centerY() - .9f * gap);
        int minimum = Math.max(2, Math.round(.24f * gap));
        for (var owner : heads) {
            float distance = owner.centerY() - pocket.centerY();
            int extent = owner.maxX() - owner.minX() + 1;
            if (distance < 1.85f * gap || distance > 2.65f * gap || extent < 1.95f * gap
                    || extent > 2.65f * gap || owner.area() < 1.45f * gap * gap
                    || Math.abs(owner.centerX() - pocket.centerX()) > gap) continue;
            int body = Math.round(owner.centerY());
            for (int x = first; x <= last; x++) {
                if (x - owner.minX() < .40f * gap || owner.maxX() - x < .48f * gap
                        || pocket.maxX() - x > 1.44f * gap || pocket.centerX() - x < .17f * gap) continue;
                int dark = 0;
                for (int dx = -pad * 2; dx <= pad * 2; dx++)
                    if (Math.max(prepared[body * width + x + dx] & 255,
                            source[body * width + x + dx] & 255) < 140) dark++;
                if (dark < pad * 3) continue;
                int top = body;
                int breaks = 0;
                for (int y = body - 1; y >= earliest; y--) {
                    int at = y * width + x;
                    int shade = Math.max(prepared[at] & 255, source[at] & 255);
                    if (shade < 190) {
                        top = y;
                        breaks = 0;
                    } else if (++breaks > 1) break;
                }
                if (top > latest || top == earliest) continue;
                var stem = new PairedTremoloInk.Stem(x, body, top);
                if (PairedTremoloInk.doubleHook(prepared, width, height, stem, gap, 1, minimum)
                        && PairedTremoloInk.doubleHook(source, width, height, stem, gap, 1, minimum)) return true;
            }
        }
        return false;
    }

    // Several returns over a staff rule can enclose what looks like the counter of a whole head.
    // Verify the full attached flag in both planes and require the suspect body to fit its shaft.
    static boolean tripleFlagWholePocket(byte[] gray, byte[] raw, int width, int height,
            Component pocket, List<Component> heads, float gap) {
        if (gray == raw || !sameRaster(gray, raw) || gray.length != (long) width * height
                || gap < 6 || gap > 18 || pocket.maxX() - pocket.minX() + 1 > 1.65f * gap
                || pocket.maxY() - pocket.minY() + 1 > 1.5f * gap) return false;
        for (var head : heads) {
            float distance = head.centerY() - pocket.centerY();
            if (distance < 1.65f * gap || distance > 3.25f * gap
                    || Math.abs(head.centerX() - pocket.centerX()) > 1.6f * gap
                    || !printedFilledOval(gray, width, head, gap)
                    || !printedFilledOval(raw, width, head, gap)) continue;
            var shaft = PairedTremoloInk.stem(gray, width, height, head.centerX(), head.centerY(), gap, 1);
            var source = PairedTremoloInk.stem(raw, width, height, head.centerX(), head.centerY(), gap, 1);
            if (shaft == null || source == null || Math.abs(shaft.x() - source.x()) > .16f * gap
                    || Math.abs(shaft.endY() - source.endY()) > .2f * gap) continue;
            if (pocket.minX() < shaft.x() - .2f * gap || pocket.maxX() > shaft.x() + 1.4f * gap
                    || pocket.centerY() - shaft.endY() < 1.2f * gap
                    || pocket.centerY() - shaft.endY() > 2.1f * gap) continue;
            int evidence = Math.max(2, Math.round(.23f * gap));
            if (PairedTremoloInk.flagRibbons(gray, width, height, shaft, gap, 1, evidence, true)
                    && PairedTremoloInk.flagRibbons(raw, width, height, source, gap, 1, evidence, true)) return true;
        }
        return false;
    }

    static List<Component> sparseOvalFragments(List<Component> heads, Component oval, float gap,
            byte[] gray, byte[] original, int width, int height) {
        List<Component> fragments = null;
        boolean left = false, right = false, plausible = false;
        int area = 0;
        boolean broad = false;
        for (var h : heads) {
            if (Math.abs(h.centerX() - oval.centerX()) >= gap * .8f
                    || Math.abs(h.centerY() - oval.centerY()) >= gap * .65f) continue;
            if (h.minX() < oval.minX() - 1 || h.maxX() > oval.maxX() + 1
                    || h.minY() < oval.minY() - 1 || h.maxY() > oval.maxY() + 1
                    || h.maxX() - h.minX() + 1 > gap * 1.15f || h.maxY() - h.minY() + 1 > gap) return null;
            broad |= h.minX() < oval.minX() || h.maxX() > oval.maxX()
                    || h.minY() < oval.minY() || h.maxY() > oval.maxY()
                    || h.maxX() - h.minX() + 1 > gap * .55f || h.maxY() - h.minY() + 1 > gap * .55f;
            area += h.area();
            if (area > oval.area() * .6f) return null;
            plausible |= plausibleHead(h, gap);
            if (h.area() >= gap * gap * .05f) {
                left |= h.maxX() < oval.centerX() && h.centerX() < oval.centerX() - gap * .24f;
                right |= h.minX() > oval.centerX() && h.centerX() > oval.centerX() + gap * .24f;
            }
            if (fragments == null) fragments = new ArrayList<>(3);
            fragments.add(h);
        }
        if (fragments == null) return List.of();
        boolean needPocket = broad || area > oval.area() * .4f
                || (plausible || area > oval.area() * .25f) && !(left && right);
        if (needPocket && !dividedHalf(fragments, oval, gap, gray, original, width, height)) return null;
        return fragments;
    }

    // A staff rule may split the mask into a broad crescent and a narrow
    // remnant. Both flanks must fit the same slanted half-note pocket in
    // the original and prepared images before the shaft checks can run.
    private static boolean dividedHalf(List<Component> fragments, Component oval, float gap,
            byte[] gray, byte[] original, int width, int height) {
        if (original == null || gap < 12 || gap > 40 || fragments.size() < 2) return false;
        int first = oval.maxX(), last = oval.minX();
        for (var h : fragments) {
            if (h.area() > gap * gap * .21f || plausibleHead(h, gap)
                    && h.maxX() - h.minX() + 1 >= gap * .9f && h.maxY() - h.minY() + 1 >= gap * .8f)
                return false;
            first = Math.min(first, h.minX());
            last = Math.max(last, h.maxX());
        }
        if (oval.centerX() - first < gap * .44f || last - oval.centerX() < gap * .44f)
            return false;
        int x = Math.round(oval.centerX()), y = Math.round(oval.centerY());
        int rx = Math.round(gap * .64f), ry = Math.round(gap * .57f);
        return WholeHeadPocketEvidence.slantedHalf(gray, width, height, x - rx, y - ry, x + rx, y + ry, gap)
                && (gray == original || WholeHeadPocketEvidence.slantedHalf(
                        original, width, height, x - rx, y - ry, x + rx, y + ry, gap));
    }

    static boolean plausibleHead(Component head, float gap) {
        float width = head.maxX() - head.minX() + 1f, height = head.maxY() - head.minY() + 1f;
        return width >= Math.max(2f, gap * .38f)
                && height >= Math.max(2f, gap * .30f)
                && width <= gap * 3.2f
                && height <= gap * 3.2f
                && head.area() >= Math.max(4, Math.round(gap * gap * .11f));
    }

    /**
     * A reduced head with its own reduced sharp and a nearby principal is a grace note even when
     * its shaft merges with the following accidental. An augmentation dot has no local sharp of its
     * own.
     */
    static boolean reducedSharpGrace(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            List<Component> heads,
            List<Staff> staffs,
            List<MeasureRegion> measures,
            List<AccidentalCandidate> candidates) {
        Staff staff = nearestHeadStaff(staffs, head.centerY());
        if (gray == null || staff == null) return false;
        float gap = staff.gap;
        if (head.maxX() - head.minX() + 1 > gap * .82f
                || head.maxY() - head.minY() + 1 > gap * .82f
                || head.area() > gap * gap * .48f) return false;
        int measure =
                containingMeasureForStaff(
                        measures, head.centerX() / width, head.centerY() / height, staff, height);
        if (measure < 0) return false;
        Component principal = null;
        for (Component other : heads) {
            float dx = other.centerX() - head.centerX();
            if (other == head
                    || dx < gap * .65f
                    || dx > gap * 2.8f
                    || nearestHeadStaff(staffs, other.centerY()) != staff
                    || Math.abs(other.centerY() - head.centerY()) > gap * 2.5f
                    || containingMeasureForStaff(
                                    measures,
                                    other.centerX() / width,
                                    other.centerY() / height,
                                    staff,
                                    height)
                            != measure) continue;
            if (principal == null || other.centerX() < principal.centerX()) principal = other;
        }
        if (principal == null
                || principal.area() <= head.area() * 1.65f
                || principal.maxX() - principal.minX() + 1 <= gap * 1.05f
                || attachedRawStem(gray, width, height, principal, gap) == null) return false;
        float reduced = gap * .65f;
        int accidental = ChordAccidentalEvidence.detectWrittenAccidental(labels, width, height, candidates, head, reduced);
        return accidental == ScoreNoteEvent.ACCIDENTAL_SHARP
                || accidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        && DoubleSharpEvidence.rawSharpFromSeed(gray, width, height, candidates, head, reduced);
    }

    /** Recover the right lobe of a displaced second when only its tip entered the dot pass. */
    static Component completeDownstemSecondFragment(
            byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component tip, List<Component> heads, List<Staff> staffs) {
        if (gray == null || raw.length != gray.length) return null;
        Staff staff = nearestHeadStaff(staffs, tip.centerY());
        if (staff == null) return null;
        float gap = staff.gap;
        int tipWidth = tip.maxX() - tip.minX() + 1, tipHeight = tip.maxY() - tip.minY() + 1;
        if (tipWidth > gap * .8f || tipHeight > gap * .85f || tip.area() > gap * gap * .38f)
            return null;
        float[] phase = RegionalPitchFrames.localStaffPitch(labels, gray, width, height, staff, tip);
        float tipStep = (phase[0] - tip.centerY()) * 2 / phase[1];
        int step = Math.round(tipStep);
        if (step < 1 || step > 7 || (step & 1) == 0 || Math.abs(tipStep - step) > .33f)
            return null;
        float cy = phase[0] - step * phase[1] * .5f;
        Component lower = null, upper = null;
        for (Component peer : heads) {
            float dx = tip.centerX() - peer.centerX(), dy = peer.centerY() - cy;
            if (dx >= gap * .85f && dx <= gap * 1.55f
                    && Math.abs(dy - phase[1] * .5f) <= gap * .22f
                    && peer.maxX() >= tip.minX() - gap * .3f
                    && printedFilledOval(gray, width, peer, gap)
                    && printedFilledOval(raw, width, peer, gap)) {
                if (lower != null) return null;
                lower = peer;
            }
            if (dx >= gap * .16f && dx <= gap * .60f
                    && Math.abs(dy + phase[1]) <= gap * .22f
                    && Math.abs(tip.maxX() - peer.maxX()) <= gap * .2f
                    && printedFilledOval(gray, width, peer, gap)
                    && printedFilledOval(raw, width, peer, gap)) {
                if (upper != null) return null;
                upper = peer;
            }
        }
        if (lower == null || upper == null) return null;
        int[] preparedShaft = attachedRawStem(gray, width, height, upper, gap);
        int[] originalShaft = attachedRawStem(raw, width, height, upper, gap);
        if (preparedShaft == null || originalShaft == null
                || preparedShaft[2] != 1 || originalShaft[2] != 1
                || Math.abs(preparedShaft[0] - originalShaft[0]) > gap * .12f) return null;
        int left = preparedShaft[0], right = upper.maxX();
        int end = Math.min(preparedShaft[1], originalShaft[1]);
        if (left < lower.centerX() + gap * .25f || left > lower.maxX() - gap * .1f
                || tip.minX() - left < gap * .35f || right - left < gap * .90f
                || right - left > gap * 1.5f || end < lower.centerY() + gap * 1.5f
                || !SingleShaftChords.thinShaftRun(gray, width, height, lower, left, end, 1, gap, 165)
                || !SingleShaftChords.thinShaftRun(raw, width, height, lower, originalShaft[0], end, 1, gap, 165))
            return null;

        // Probe within the printed space so neither bounding staff rule can supply the body.
        int radius = Math.round(phase[1] * .34f);
        int top = Math.round(cy) - radius, bottom = Math.round(cy) + radius;
        int flank = Math.max(2, Math.round(gap * .24f));
        if (top < 0 || bottom >= height || right + flank >= width) return null;
        int area = 0, bodyRows = 0, paperRows = 0;
        for (int y = top; y <= bottom; y++) {
            int row = y * width, dark = 0, paper = 0;
            for (int x = left; x <= right; x++)
                if ((gray[row + x] & 255) < 165 && (raw[row + x] & 255) < 165) dark++;
            for (int x = right + 1; x <= right + flank; x++)
                if ((gray[row + x] & 255) >= 165 && (raw[row + x] & 255) >= 165) paper++;
            area += dark;
            if (dark >= (right - left + 1) * .78f) bodyRows++;
            if (paper >= flank * .75f) paperRows++;
        }
        int rows = bottom - top + 1;
        return bodyRows >= rows * .8f && paperRows >= rows * .8f
                ? new Component(area, left, right, top, bottom, (left + right) * .5f, cy)
                : null;
    }

    static List<Component> augmentationDotHeads(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<Component> heads,
            List<Staff> staffs) {
        List<Component> dots = new ArrayList<>();
        for (Component candidate : heads) {
            Staff staff = nearestHeadStaff(staffs, candidate.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            float candidateWidth = candidate.maxX() - candidate.minX() + 1f;
            float candidateHeight = candidate.maxY() - candidate.minY() + 1f;
            if (candidateWidth > gap * .82f
                    || candidateHeight > gap * .82f
                    || candidate.area() > gap * gap * .48f
                    || hasAttachedStem(labels, width, height, candidate, gap)
                    || attachedRawStem(gray, width, height, candidate, gap * .65f) != null)
                continue;
            for (Component main : heads) {
                if (main == candidate || nearestHeadStaff(staffs, main.centerY()) != staff) continue;
                float mainWidth = main.maxX() - main.minX() + 1f;
                float mainHeight = main.maxY() - main.minY() + 1f;
                float horizontal = candidate.minX() - main.maxX();
                if (horizontal < gap * .10f
                        || horizontal > gap * 2.20f
                        || Math.abs(candidate.centerY() - main.centerY()) > gap * .78f) continue;
                if (mainWidth < gap * .62f
                        || mainHeight < gap * .44f
                        || main.area() < candidate.area() * 1.55f) continue;
                dots.add(candidate);
                break;
            }
        }
        return dots;
    }

    static boolean hasAttachedStem(
            byte[] labels, int width, int height, Component head, float gap) {
        int left = Math.max(0, Math.round(head.minX() - gap * .36f));
        int right = Math.min(width - 1, Math.round(head.maxX() + gap * .36f));
        int top = Math.max(0, Math.round(head.minY() - gap * 2.8f));
        int bottom = Math.min(height - 1, Math.round(head.maxY() + gap * 2.8f));
        int rows = 0, above = 0, below = 0;
        for (int y = top; y <= bottom; y++) {
            boolean stem = false;
            for (int x = left; x <= right; x++)
                if (labels[y * width + x] == OmrMeasurePostProcessor.STEM_OR_REST) {
                    stem = true;
                    break;
                }
            if (!stem) continue;
            rows++;
            if (y < head.minY()) above++;
            if (y > head.maxY()) below++;
        }
        return rows >= Math.max(4, Math.round(gap * .72f))
                && Math.max(above, below) >= Math.max(3, Math.round(gap * .42f));
    }

    /**
     * A partial semantic island can flatten a round staccato dot. Require the complete, isolated
     * raw component before relaxing its semantic aspect ratio.
     */
    static boolean rawRoundArticulationDot(
            byte[] labels, byte[] gray, int width, int height, Component head, float gap) {
        if (gray == null) return false;
        int padding = Math.max(2, Math.round(gap * .30f));
        int left = Math.max(0, head.minX() - padding),
                right = Math.min(width - 1, head.maxX() + padding);
        int top = Math.max(0, head.minY() - padding),
                bottom = Math.min(height - 1, head.maxY() + padding);
        int w = right - left + 1, h = bottom - top + 1;
        boolean[] seen = new boolean[w * h];
        int[] queue = new int[w * h];
        for (int start = 0; start < w * h; start++) {
            if (seen[start] || (gray[(top + start / w) * width + left + start % w] & 255) >= 165)
                continue;
            int read = 0, count = 1;
            queue[0] = start;
            seen[start] = true;
            int minX = w, maxX = -1, minY = h, maxY = -1, overlap = 0;
            while (read < count) {
                int point = queue[read++], x = point % w, y = point / w;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
                int xx = left + x, yy = top + y;
                if (xx >= head.minX()
                        && xx <= head.maxX()
                        && yy >= head.minY()
                        && yy <= head.maxY()
                        && labels[yy * width + xx] == OmrMeasurePostProcessor.NOTEHEAD) overlap++;
                for (int dy = -1; dy <= 1; dy++)
                    for (int dx = -1; dx <= 1; dx++) {
                        int nx = x + dx, ny = y + dy;
                        if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue;
                        int next = ny * w + nx;
                        if (!seen[next] && (gray[(top + ny) * width + left + nx] & 255) < 165) {
                            seen[next] = true;
                            queue[count++] = next;
                        }
                    }
            }
            if (minX == 0
                    || maxX == w - 1
                    || minY == 0
                    || maxY == h - 1
                    || overlap < head.area() * .5f) continue;
            float rw = maxX - minX + 1, rh = maxY - minY + 1;
            if (Math.max(rw, rh) <= gap * .72f
                    && Math.max(rw, rh) <= Math.min(rw, rh) * 1.45f
                    && count >= Math.max(4, gap * gap * .04f)
                    && count >= rw * rh * .55f) return true;
        }
        return false;
    }

    /** Mirrored printed parentheses enclosing a note do not alter the next pitch. */
    static List<AccidentalCandidate> noteParentheses(
            byte[] gray,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            List<Component> heads,
            List<Staff> staffs) {
        List<AccidentalCandidate> result = new ArrayList<>();
        if (gray == null) return result;
        for (Component head : heads) {
            Staff staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (head.maxX() - head.minX() + 1 > gap * 2.2f || head.maxY() - head.minY() + 1 > gap * 1.35f)
                continue;
            for (AccidentalCandidate left : candidates) {
                Component a = left.component();
                if (a.maxX() >= head.minX()
                        || head.minX() - a.maxX() > gap
                        || a.minY() > head.minY()
                        || a.maxY() < head.maxY()
                        || Math.abs((a.minY() + a.maxY()) * .5f - head.centerY()) > gap * .35f
                        || !printedParenthesis(gray, width, height, a, gap, true)) continue;
                for (AccidentalCandidate right : candidates) {
                    Component b = right.component();
                    if (b.minX() <= head.maxX()
                            || b.minX() - head.maxX() > gap
                            || b.minY() > head.minY()
                            || b.maxY() < head.maxY()
                            || Math.abs(a.minY() - b.minY()) > gap * .3f
                            || Math.abs(a.maxY() - b.maxY()) > gap * .3f
                            || Math.abs((a.maxX() + b.minX()) * .5f - head.centerX()) > gap * .4f
                            || !printedParenthesis(gray, width, height, b, gap, false)) continue;
                    result.add(left);
                    result.add(right);
                }
            }
        }
        return result;
    }

    private static boolean printedParenthesis(
            byte[] gray, int width, int height, Component glyph, float gap, boolean opening) {
        int w = glyph.maxX() - glyph.minX() + 1, h = glyph.maxY() - glyph.minY() + 1;
        if (w < gap * .24f
                || w > gap * .8f
                || h < gap * 1.3f
                || h > gap * 2.8f
                || glyph.minX() < 0
                || glyph.maxX() >= width
                || glyph.minY() < 0
                || glyph.maxY() >= height) return false;
        float[] centers = new float[h];
        java.util.Arrays.fill(centers, Float.NaN);
        for (int y = glyph.minY(); y <= glyph.maxY(); y++) {
            int n = 0, sum = 0;
            for (int x = glyph.minX(); x <= glyph.maxX(); x++)
                if ((gray[y * width + x] & 255) < 170) {
                    sum += x - glyph.minX();
                    n++;
                }
            if (n > 0) centers[y - glyph.minY()] = sum / (float) n;
        }
        float top = parenthesisBand(centers, 0, .15f),
                middle = parenthesisBand(centers, .35f, .65f),
                bottom = parenthesisBand(centers, .85f, 1);
        if (!Float.isFinite(top) || !Float.isFinite(middle) || !Float.isFinite(bottom))
            return false;
        float bend = Math.max(1, w * .2f), sign = opening ? 1 : -1;
        return sign * (top - middle) >= bend
                && sign * (bottom - middle) >= bend
                && Math.abs(top - bottom) <= gap * .25f;
    }

    private static float parenthesisBand(float[] centers, float from, float to) {
        int first = Math.round(from * (centers.length - 1)),
                last = Math.round(to * (centers.length - 1)),
                n = 0;
        float sum = 0;
        for (int i = first; i <= last; i++)
            if (Float.isFinite(centers[i])) {
                sum += centers[i];
                n++;
            }
        return n >= Math.max(2, (last - first + 1) * .5f) ? sum / n : Float.NaN;
    }

    /**
     * A joined grace head and its descending flag is not a local accidental for the next regular
     * note. The reduced head is enclosed at the top.
     */
    static boolean joinedGraceTailAccidental(
            AccidentalCandidate candidate, List<Component> heads, List<Staff> staffs) {
        Component mark = candidate.component();
        Staff staff = nearestHeadStaff(staffs, mark.centerY());
        if (staff == null) return false;
        float gap = staff.gap;
        if (mark.maxX() - mark.minX() + 1 < gap * .75f
                || mark.maxX() - mark.minX() + 1 > gap * 1.35f
                || mark.maxY() - mark.minY() + 1 < gap * 1.8f
                || mark.maxY() - mark.minY() + 1 > gap * 2.55f
                || mark.area() > gap * gap * 1.1f) return false;
        for (Component head : heads)
            if (nearestHeadStaff(staffs, head.centerY()) == staff
                    && head.area() < gap * gap * .55f
                    && head.maxX() - head.minX() + 1 < gap * .9f
                    && head.centerX() >= mark.minX() - gap * .2f
                    && head.centerX() <= mark.maxX() + gap * .2f
                    && Math.abs(head.centerY() - mark.minY()) < gap * .4f
                    && mark.maxY() - head.centerY() > gap * 1.8f
                    && mark.maxY() - head.centerY() < gap * 2.5f) return true;
        return false;
    }

    /** A flag attached to an accepted grace head cannot flatten the next note. */
    static boolean attachedGraceFlag(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            AccidentalCandidate candidate,
            List<Component> heads,
            List<Staff> staffs) {
        if (gray == null) return false;
        Component glyph = candidate.component();
        Staff staff = nearestHeadStaff(staffs, glyph.centerY());
        if (staff == null) return false;
        float gap = staff.gap;
        if (!AccidentalPitchCenters.isFlatGlyph(labels, width, height, candidate, gap)) return false;
        int spine = glyph.minX(), strongest = 0;
        for (int x = glyph.minX(); x <= glyph.maxX(); x++) {
            int ink = 0;
            for (int y = glyph.minY(); y <= glyph.maxY(); y++)
                if (candidate.matches(labels[y * width + x])) ink++;
            if (ink > strongest) {
                strongest = ink;
                spine = x;
            }
        }
        for (int i = 0; i < heads.size(); i++) {
            Component original = heads.get(i), head = original;
            if (head.maxX() - head.minX() + 1 > gap * 1.25f
                    || head.maxY() - head.minY() + 1 > gap * .95f
                    || head.area() > gap * gap * .85f) {
                head = printedGraceCore(gray, width, height, original, glyph, spine, gap);
                if (head == null) continue;
            }
            if (head.maxX() - head.minX() + 1 > gap * 1.25f
                    || head.maxY() - head.minY() + 1 > gap * .95f
                    || head.area() > gap * gap * .85f
                    || nearestHeadStaff(staffs, head.centerY()) != staff
                    || head.centerY() - glyph.maxY() < gap * .35f
                    || head.centerY() - glyph.maxY() > gap * 1.1f
                    || Math.abs(head.maxX() - spine) > gap * .35f) continue;
            int[] stem = attachedRawStem(gray, width, height, head, gap * .65f);
            if (stem == null
                    || stem[2] != -1
                    || Math.abs(stem[0] - spine) > gap * .22f
                    || Math.abs(stem[1] - glyph.minY()) > gap * .65f) continue;
            if (head != original) heads.set(i, head);
            return true;
        }
        return false;
    }

    /**
     * A short grace slur can enlarge the semantic head. Recover only a compact printed core beneath
     * the flag, stable across three ink thresholds.
     */
    private static Component printedGraceCore(
            byte[] gray,
            int width,
            int height,
            Component source,
            Component glyph,
            int spine,
            float gap) {
        if (gap < 8
                || source.maxX() - source.minX() + 1 > gap * 2.4f
                || source.maxY() - source.minY() + 1 > gap * 1.8f
                || source.area() > gap * gap * 2f
                || source.minX() >= spine
                || source.maxX() < spine
                || source.centerY() - glyph.maxY() < 0
                || source.centerY() - glyph.maxY() > gap * 1.4f) return null;
        int pad = Math.max(2, Math.round(gap * .25f)),
                left = Math.max(0, source.minX() - pad),
                top = Math.max(0, source.minY() - pad);
        int w = Math.min(width, source.maxX() + pad + 1) - left,
                h = Math.min(height, source.maxY() + pad + 1) - top;
        int rx = Math.max(2, Math.round(gap * .2f)), ry = Math.max(2, Math.round(gap * .18f));
        List<int[]> kernel = new ArrayList<>();
        for (int y = -ry; y <= ry; y++)
            for (int x = -rx; x <= rx; x++)
                if (x * x / (float) (rx * rx) + y * y / (float) (ry * ry) <= 1)
                    kernel.add(new int[] {x, y});
        Component reference = null;
        for (int threshold : new int[] {60, 100, 140}) {
            byte[] opened = new byte[w * h];
            for (int y = ry; y < h - ry; y++)
                for (int x = rx; x < w - rx; x++) {
                    boolean solid = true;
                    for (int[] k : kernel)
                        if ((gray[(top + y + k[1]) * width + left + x + k[0]] & 255) >= threshold) {
                            solid = false;
                            break;
                        }
                    if (solid) for (int[] k : kernel) opened[(y + k[1]) * w + x + k[0]] = 1;
                }
            Component accepted = null;
            for (Component c : ComponentExtraction.findComponents(opened, w, h, (byte) 1)) {
                Component core =
                        new Component(
                                c.area(),
                                c.minX() + left,
                                c.maxX() + left,
                                c.minY() + top,
                                c.maxY() + top,
                                c.centerX() + left,
                                c.centerY() + top);
                if (core.area() < gap * gap * .25f
                        || core.area() > gap * gap * .85f
                        || core.maxX() - core.minX() + 1 < gap * .6f
                        || core.maxX() - core.minX() + 1 > gap * 1.25f
                        || core.maxY() - core.minY() + 1 < gap * .4f
                        || core.maxY() - core.minY() + 1 > Math.round(gap * .95f)
                        || Math.abs(core.maxX() - spine) > gap * .35f
                        || core.centerX() >= spine
                        || core.centerY() - glyph.maxY() < gap * .35f
                        || core.centerY() - glyph.maxY() > gap * 1.1f) continue;
                if (accepted != null) return null;
                accepted = core;
            }
            if (accepted == null) return null;
            if (reference == null) reference = accepted;
            else if (Math.abs(reference.centerX() - accepted.centerX()) > gap * .12f
                    || Math.abs(reference.centerY() - accepted.centerY()) > gap * .12f) return null;
        }
        return reference;
    }
}
