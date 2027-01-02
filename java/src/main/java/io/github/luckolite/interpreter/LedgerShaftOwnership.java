// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.FilledHeadContours.printedFilledOval;
import static io.github.luckolite.interpreter.LedgerLineEvidence.printedLedgerLine;
import static io.github.luckolite.interpreter.LedgerPitchCorrection.hasOuterLowerLedgerWing;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.RegionalPitchFrames.localStaffPitch;
import static io.github.luckolite.interpreter.RemoteLedgerEvidence.ledgerLineWithSingleWing;
import static io.github.luckolite.interpreter.ScoreGeometry.containingMeasureForStaff;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;
import static io.github.luckolite.interpreter.UpperLedgerChains.shortLedgerRule;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class LedgerShaftOwnership {
    private LedgerShaftOwnership() {}

    private static UpperLedgerTie upperLedgerTie(byte[] labels, byte[] gray, byte[] raw, int width,
            int height, Component first, Component last, Staff owner, List<Component> heads, float gap) {
        var left = upperLedgerTieMate(gray, raw, width, height, first, heads, gap);
        var right = upperLedgerTieMate(gray, raw, width, height, last, heads, gap);
        if (left == null || right == null || Math.abs(right.centerY() - left.centerY()) > .19f * gap) return null;
        float[] before = localStaffPitch(labels, gray, width, height, owner, left);
        float[] after = localStaffPitch(labels, gray, width, height, owner, right);
        if (!pairedCenteredFirstLedger(gray, raw, width, height, left, before[0], before[1])
                || !pairedCenteredFirstLedger(gray, raw, width, height, right, after[0], after[1])
                || !returningUpperLedgerArc(gray, raw, width, height, left, right, before[0], after[0], gap))
            return null;
        return new UpperLedgerTie(left, right);
    }

    private static Component upperLedgerTieMate(byte[] gray, byte[] raw, int width, int height,
            Component low, List<Component> heads, float gap) {
        Component found = null;
        for (var high : heads) {
            float dy = low.centerY() - high.centerY();
            if (Math.abs(high.centerX() - low.centerX()) > .20f * gap || dy < 2.45f * gap || dy > 3.05f * gap
                    || !lowerLedgerCommonShaft(gray, width, height, low, high, gap)
                    || !lowerLedgerCommonShaft(raw, width, height, low, high, gap)) continue;
            if (found != null) return null;
            found = high;
        }
        return found;
    }

    private static boolean pairedCenteredFirstLedger(byte[] gray, byte[] raw, int width, int height,
            Component head, float bottom, float gap) {
        float original = centeredFirstLedger(raw, width, height, head, bottom, gap);
        float prepared = centeredFirstLedger(gray, width, height, head, bottom, gap);
        return Math.abs(original - prepared) <= .13f * gap;
    }

    private static float centeredFirstLedger(byte[] ink, int width, int height,
            Component head, float bottom, float gap) {
        if (gap < 12 || gap > 24 || !printedFilledOval(ink, width, head, gap)) return Float.NaN;
        float staff = printedLedgerLine(ink, width, height, head, bottom, gap, false);
        float center = printedLedgerLine(ink, width, height, head, head.centerY(), gap, true);
        return center - staff >= .91f * gap && center - staff <= 1.34f * gap
                && Math.abs(center - head.centerY()) <= .16f * gap
                && shortLedgerRule(ink, width, Math.round(center), head, gap)
                && FlagRootStaffRule.matches(ink, width, height, Math.round(staff),
                        Math.round(head.centerX()), gap, 180) ? center : Float.NaN;
    }

    private static boolean returningUpperLedgerArc(byte[] gray, byte[] raw, int width, int height,
            Component first, Component last, float firstBottom, float lastBottom, float gap) {
        int radius = Math.max(2, Math.round(.20f * gap)), flank = Math.max(2, Math.round(.18f * gap));
        if (first.centerX() < 0 || last.centerX() >= width || first.centerY() - 2.3f * gap - radius - flank < 0
                || last.centerY() + radius + flank >= height) return false;
        int hits = 0, left = -1, right = -1, crest = height, previous = -1;
        for (int sample = 4; sample <= 17; sample++) {
            float t = sample / 20f;
            int x = Math.round(first.centerX() + (last.centerX() - first.centerX()) * t);
            float anchor = first.centerY() + (last.centerY() - first.centerY()) * t;
            float bottom = firstBottom + (lastBottom - firstBottom) * t;
            int expected = Math.round(anchor - gap * (.48f + .24f * t + 5.60f * t * (1 - t)));
            int limit = Math.min(expected + radius, Math.round(bottom - .18f * gap));
            int y = CrossedChordRecovery.contrastedTieRidgeRow(gray, raw, width, x, expected - radius, limit, flank);
            if (y < 0) continue;
            if (previous > 0 && Math.abs(y - previous) > .32f * gap) return false;
            previous = y;
            hits++;
            if (sample <= 6) left = Math.max(left, y);
            if (sample >= 15) right = Math.max(right, y);
            if (sample >= 8 && sample <= 13) crest = Math.min(crest, y);
        }
        return hits >= 11 && left >= 0 && right >= 0 && Math.min(left, right) - crest >= .23f * gap;
    }

    /** A broad open head can hide both wings of its own ledger. Count the two
     * short rules below it, then distinguish a bisected hole from an open space. */
    static int openLedgerStep(byte[] ink, int w, int h, int x, int y, float gap) {
        return openLedgerStep(ink, w, h, x, y, gap, false);
    }

    private static int openLedgerStep(byte[] ink, int w, int h, int x, int y, float gap, boolean first) {
        if (ink == null || ink.length != (long) w * h || !Float.isFinite(gap) || gap < 9 || gap > 32 || x < 2 * gap || x + 2 * gap >= w
                || y < gap || y + 3 * gap >= h) return 0;
        int light = 0, dark = 255;
        for (int dy = Math.round(-gap); dy < 2 * gap; dy += 2)
            for (int dx = Math.round(-gap); dx < gap; dx += 2) {
                int tone = ink[(y + dy) * w + x + dx] & 255;
                light = Math.max(light, tone);
                dark = Math.min(dark, tone);
            }
        if (light - dark < 60) return 0;
        int limit = Math.min(140, dark + Math.round((light - dark) * .55f));
        int radius = Math.round(.62f * gap);
        // Reject two parallel stems, a broken oval and unbounded lyric fragments.
        for (int side : new int[]{-1, 1}) {
            int cap = 0;
            for (int dx = -radius / 2; dx <= radius / 2; dx++) {
                for (int dy = Math.round(.27f * gap); dy <= .75f * gap; dy++) {
                    if ((ink[(y + side * dy) * w + x + dx] & 255) < limit + 22) {
                        cap++;
                        break;
                    }
                }
            }
            if (cap < radius * .53f) return 0;
        }
        int open = 0, closed = 0, through = 0;
        for (int dy = Math.round(-.48f * gap); dy <= .52f * gap; dy++) {
            int at = (y + dy) * w + x;
            if ((ink[at - radius] & 255) >= limit || (ink[at + radius] & 255) >= limit) continue;
            int paper = 0;
            for (int dx = -radius; dx <= radius; dx++)
                if ((ink[at + dx] & 255) >= limit + 5) paper++;
            if (paper > .18f * gap) {
                open++;
                if (closed > 0) through++;
            } else if (paper == 0 && open > 0 && Math.abs(dy) < .3f * gap) closed++;
        }
        if (open < .18f * gap) return 0;
        boolean line = through > 0 && closed >= .1f * gap;
        if (first) {
            if (line) return 0;
            // Two voices can put the shaft on either side of the oval.
            for (int direction = -1; direction <= 1; direction += 2) {
                int reach = Math.min(Math.round(1.6f * gap), direction > 0 ? h - 1 - y : y);
                if (reach < 1.5f * gap) return 0;
                for (int column = x - Math.round(1.25f * gap); column <= x + 1.25f * gap; column++) {
                    int blanks = 0;
                    for (int dy = 0; dy <= reach; dy++) {
                        if ((ink[(y + dy * direction) * w + column] & 255) < limit) blanks = 0;
                        else if (++blanks > 1) break;
                        if (dy == reach && blanks == 0) return 0;
                    }
                }
            }
        }
        if (!line && (closed != 0 || open < .35f * gap)) return 0;
        for (float tilt : new float[]{0, -.1f, .1f, -.21f, .21f}) {
            if (first) {
                if (shortUnderRule(ink, w, x, y, gap, limit, tilt, .65f, true, .95f)) return 11;
                continue;
            }
            if (shortUnderRule(ink, w, x, y, gap, limit, tilt, line ? 1 : .65f, true, .68f)
                    && shortUnderRule(ink, w, x, y, gap, limit, tilt, line ? 2 : 1.6f, false, .68f))
                return line ? 14 : 13;
        }
        return 0;
    }

    private static boolean shortUnderRule(byte[] ink, int w, int x, int y, float gap,
            int limit, float tilt, float depth, boolean adjacent, float halfSpan) {
        int span = Math.round(halfSpan * gap), end = Math.round(1.75f * gap);
        int flank = w * Math.round(.36f * gap);
        for (int dy = Math.round((depth - .22f) * gap); dy <= (depth + .25f) * gap; dy++) {
            int at = (y + dy) * w + x;
            int offset = w * Math.round(tilt * end) + end;
            boolean extended = false;
            for (int row = 0; row <= Math.round(.16f * gap); row++)
                if ((ink[at - offset + row * w] & 255) < limit || (ink[at + offset + row * w] & 255) < limit
                        || (ink[at - offset - row * w] & 255) < limit || (ink[at + offset - row * w] & 255) < limit) {
                    extended = true;
                    break;
                }
            if (extended) continue;
            int dark = 0, clear = 0;
            for (int dx = -span; dx <= span; dx++) {
                int p = at + dx + w * Math.round(tilt * dx);
                if ((ink[p] & 255) >= limit) continue;
                dark++;
                if ((ink[p + flank] & 255) > limit && (adjacent || (ink[p - flank] & 255) > limit)) clear++;
            }
            if (dark >= span * 1.85f && clear >= span * 1.25f) return true;
        }
        return false;
    }

    /** A wide whole can hide the ends of the first ledger, leaving its lower rim
     * attached to the rule. Require its space, the rule and all five staff lines. */
    static boolean firstSpaceWhole(byte[] gray, byte[] raw, int w, int h, Component head, Staff staff) {
        if (staff == null || staff.count != 1 || staff.ledgerStepOffset != 0 || gray == raw
                || !sameRaster(gray, raw)) return false;
        float gap = staff.pitchGap, depth = (staff.top - head.centerY()) / gap;
        int width = head.maxX() - head.minX() + 1, height = head.maxY() - head.minY() + 1;
        if (gap < 9 || gap > 32 || depth < 1.25f || depth > 2.15f || width < 1.4f * gap
                || width > 2.65f * gap || height < .8f * gap || height > 1.55f * gap
                || width < height * 1.1f) return false;
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        if (openLedgerStep(gray, w, h, x, y, gap, true) != 11
                || openLedgerStep(raw, w, h, x, y, gap, true) != 11) return false;
        return PrintedDirectionStaff.ledgerFrame(gray, raw, w, h, x, y, 11, gap);
    }

    // On a ledger a pen stroke can fill the lower aperture. Require the
    // notched upper rim of a wide oval, its crossing rule, two finite ledgers
    // below it and a separate rising arc. A dark mask alone is not a whole.
    private static boolean coveredLedgerOval(byte[] ink, int w, int h, int x, int y, float gap) {
        if (!(gap >= 9 && gap <= 32) || x < 2 * gap || x + 4 * gap >= w
                || y < 2 * gap || y + 3 * gap >= h) return false;
        int light = 0, dark = 255, g = Math.round(gap);
        for (int dy = -g; dy <= g; dy++)
            for (int dx = -g; dx <= g; dx++) {
                int tone = ink[(y + dy) * w + x + dx] & 255;
                light = Math.max(light, tone);
                dark = Math.min(dark, tone);
            }
        if (light - dark < 80) return false;
        int limit = (dark + light) / 2;
        if (!shortUnderRule(ink, w, x, y, gap, limit, 0, 1, true, .68f)
                || !shortUnderRule(ink, w, x, y, gap, limit, 0, 2, false, .68f)) return false;
        int span = Math.round(1.06f * gap);
        boolean crossed = false;
        for (int dy = Math.round(-.3f * gap); dy <= .12f * gap; dy++) {
            int row = (y + dy) * w + x, dx = -span;
            while (dx <= span && (ink[row + dx] & 255) < limit) dx++;
            if (dx > span) crossed = true;
        }
        if (!crossed) return false;
        int notch = 0;
        for (int dy = Math.round(.35f * gap); dy <= .69f * gap; dy++) {
            int at = (y - dy) * w + x;
            int wall = 0, paper = 0;
            for (int dx = -g; dx <= g; dx++) {
                if ((ink[at + dx] & 255) >= limit) {
                    if (wall >= .2f * gap && dx >= -.5f * gap && dx <= .5f * gap) paper++;
                    else wall = paper = 0;
                } else if (paper > 0) {
                    int right = dx;
                    while (right <= g && (ink[at + right] & 255) < limit) right++;
                    if (right - dx >= .2f * gap && paper >= .11f * gap && paper <= .5f * gap) notch++;
                    break;
                } else wall++;
            }
        }
        if (notch < 2) return false;
        int first = 0, prev = 0, start = Math.round(1.8f * gap);
        for (int dx = start; dx <= 4 * gap; dx++) {
            int high = 0, low = 0, count = 0;
            for (int dy = -Math.round(1.4f * gap); dy <= .4f * gap; dy++) {
                if ((ink[(y + dy) * w + x + dx] & 255) >= limit) continue;
                if (count++ == 0) high = dy;
                low = dy;
            }
            if (count == 0 || low - high + 1 != count || count > .55f * gap) return false;
            int mid = (high + low) / 2;
            if (dx == start) {
                if (Math.abs(mid) > .4f * gap) return false;
                first = mid;
            } else if (Math.abs(mid - prev) > .15f * gap) return false;
            prev = mid;
        }
        return first - prev >= .35f * gap;
    }

    static int distantOpenHead(byte[] gray, byte[] raw, int w, int h, Component head, Staff local) {
        if (local == null || local.index != 0 || local.ledgerStepOffset != 0
                || raw == gray || !sameRaster(gray, raw)) return 0;
        float gap = local.pitchGap;
        float depth = (local.top - head.centerY()) / gap;
        int width = head.maxX() - head.minX() + 1, height = head.maxY() - head.minY() + 1;
        if (depth < 2.25f || depth > 3.55f || width < 1.25f * gap || width > 2.65f * gap
                || height < .8f * gap || height > 1.8f * gap || width < height * 1.10f) return 0;
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        int step = openLedgerStep(gray, w, h, x, y, gap);
        // A neighboring label can truncate one side of a hollow mask. Accept
        // a single displaced aperture only when the same offset fits both planes.
        if (step == 0 && width < 1.55f * gap) {
            int dx = Math.round(.24f * gap);
            boolean left = openLedgerStep(gray, w, h, x - dx, y, gap) == 13;
            boolean right = openLedgerStep(gray, w, h, x + dx, y, gap) == 13;
            if (left == right) return 0;
            x += left ? -dx : dx;
            step = 13;
        }
        if (step == 0 && depth >= 2.7f && depth <= 3.35f && width >= 1.85f * gap
                && head.area() >= 1.75f * gap * gap
                && coveredLedgerOval(gray, w, h, x, y, gap)
                && coveredLedgerOval(raw, w, h, x, y, gap))
            return attachedRawStem(gray, w, h, head, gap) == null
                    && attachedRawStem(raw, w, h, head, gap) == null ? 14 : 0;
        if (step == 0 || step == 14 && depth < 2.7f || step == 13 && depth > 3.35f
                || step != openLedgerStep(raw, w, h, x, y, gap)
                || attachedRawStem(gray, w, h, head, gap, 1, 125, 5, null, 1.5f) != null
                || attachedRawStem(raw, w, h, head, gap, 1, 125, 5, null, 1.5f) != null) return 0;
        return step;
    }

    static boolean fusedLedgerHalf(byte[] prepared, byte[] raw, int width, int height,
            Component head, Staff frame) {
        if (prepared == null || raw == null || prepared == raw || frame == null) return false;
        float gap = frame.pitchGap;
        if (!(gap >= 9 && gap <= 30) || head.maxX() - head.minX() < 1.76f * gap
                || head.maxX() - head.minX() > 2.55f * gap || head.maxY() - head.minY() < 1.55f * gap
                || head.maxY() - head.minY() > 2.36f * gap) return false;
        int[] shaft = attachedRawStem(raw, width, height, head, gap);
        if (shaft == null || shaft[1] <= head.centerY() + 3.3f * gap) return false;
        float x = head.centerX();
        boolean displaced = x - shaft[0] > 1.2f * gap;
        if (displaced) {
            // A fused lower ledger can pull the segmented centre away from
            // the shaft. Re-anchor only when both images prove the two rails.
            if (x - shaft[0] > 1.35f * gap || Math.abs(shaft[0] - head.minX()) > .2f * gap) return false;
            x = shaft[0] + gap;
            if (!fusedSecondLedger(prepared, width, height, x, head.centerY(), gap, shaft[0])) return false;
        }
        if (!fusedSecondLedger(raw, width, height, x, head.centerY(), gap, shaft[0])) return false;
        int[] second = attachedRawStem(prepared, width, height, head, gap);
        return second != null && Math.abs(shaft[0] - second[0]) <= .22f * gap
                && Math.abs(shaft[1] - second[1]) <= .24f * gap
                && ledgerAperture(prepared, raw, width, x, head.centerY(), gap,
                        displaced ? (int) Math.ceil(.53f * gap) : Math.round(.53f * gap));
    }

    // The staff-side half of the hole can survive a dark crossing rule. A paper
    // pocket must be enclosed on all four sides in the original and prepared planes.
    static boolean ledgerAperture(byte[] a, byte[] b, int w, float x, float y, float gap) {
        return ledgerAperture(a, b, w, x, y, gap, Math.round(.53f * gap));
    }

    private static boolean ledgerAperture(byte[] a, byte[] b, int w, float x, float y, float gap, int radius) {
        int count = 0;
        int[] strides = {-1, 1, -w, w};
        for (int j = Math.round(y - .23f * gap); j < y + .3f * gap; j++) {
            point: for (int i = Math.round(x - .68f * gap); i < x + .27f * gap; i++) {
                int at = j * w + i;
                if ((a[at] & 255) < 112 || (b[at] & 255) < 82) continue;
                for (int stride : strides) {
                    int ink = 0;
                    for (int d = 1; d <= radius; d++) {
                        int k = at + d * stride;
                        if ((a[k] & 255) < 70 && (b[k] & 255) < 66) ink++;
                    }
                    if (ink < 2) continue point;
                }
                if (++count >= .022f * gap * gap) return true;
            }
        }
        return false;
    }

    static ScoreNoteEvent resolveOpenLedger(ScoreNoteEvent event, Staff physicalStaff, Component head,
            byte[] gray, byte[] annotationGray, int width, int height) {
        if (event.kind() == ScoreNoteEvent.Kind.PITCHED && event.staffStep() == 10
                && event.beamCount() == 0 && event.stemDirection() == 0
                && event.unbeamedDurationBeats() == ScoreNoteEvent.DURATION_WHOLE
                && physicalStaff != null && physicalStaff.ledgerStepOffset == 0 && gray != annotationGray) {
            int x = Math.round(head.centerX()), y = Math.round(head.centerY());
            float gap = physicalStaff.pitchGap, top = physicalStaff.top;
            if (HollowLedgerCenter.restsOnTopRule(gray, width, height, x, y, top, gap)
                    && HollowLedgerCenter.restsOnTopRule(annotationGray, width, height, x, y, top, gap))
                return event.withStaffStep(9);
        }
        if (event.kind() == ScoreNoteEvent.Kind.PITCHED && event.staffStep() == 12 && event.staffIndex() == 0
                && event.staffCount() == 2 && event.beamCount() == 0 && event.stemDirection() <= 0
                && event.unbeamedDurationBeats() == ScoreNoteEvent.DURATION_QUARTER
                && fusedLedgerHalf(gray, annotationGray, width, height, head, physicalStaff))
            return event.withBeamAndStem(0, -1, ScoreNoteEvent.DURATION_HALF);
        if (event.kind() == ScoreNoteEvent.Kind.PITCHED && Math.abs(event.staffStep() - 11) == 1
                && event.beamCount() == 0 && event.stemDirection() == 0 && event.staffCount() == 1
                && firstSpaceWhole(gray, annotationGray, width, height, head, physicalStaff))
            return event.withStaffStep(11).withBeamAndStem(0, 0, ScoreNoteEvent.DURATION_WHOLE);
        if (event.kind() == ScoreNoteEvent.Kind.PITCHED && event.staffStep() >= 12
                && event.beamCount() <= 1 && event.stemDirection() == 0) {
            int proved = distantOpenHead(gray, annotationGray, width, height, head, physicalStaff);
            if (proved != 0 && Math.abs(proved - event.staffStep()) <= 1)
                return event.withStaffStep(proved).withBeamAndStem(0, 0, ScoreNoteEvent.DURATION_WHOLE);
        }
        if (event.staffStep() >= 13 && (event.staffStep() & 1) != 0
                && event.kind() == ScoreNoteEvent.Kind.PITCHED && event.stemDirection() == 0
                && event.unbeamedDurationBeats() == ScoreNoteEvent.DURATION_WHOLE
                && physicalStaff != null && physicalStaff.ledgerStepOffset == 0
                && gray != null && annotationGray != null) {
            var frame = EnsembleKeySignatures.headerPrintedFrame(physicalStaff, head.centerX());
            int printedStep = upperWholeLedgerStep(gray, width, height,
                    head.centerX(), head.centerY(), frame.top, frame.gap);
            if (Math.abs(printedStep - event.staffStep()) == 1
                    && printedStep == upperWholeLedgerStep(annotationGray, width, height,
                            head.centerX(), head.centerY(), frame.top, frame.gap))
                event = event.withStaffStep(printedStep);
        }
        return event;
    }

    /** Whole heads can sit on slightly expanded ledger spacing. Count the short, separated
     * rules back to the staff instead of projecting its gap over several lines. */
    static int upperWholeLedgerStep(byte[] ink, int width, int height, float x, float y,
            float staffTop, float gap) {
        if (ink == null || gap < 9 || gap > 32 || y < gap || staffTop >= height
                || x < 1.7f * gap || x >= width - 1.7f * gap
                || staffTop - y < 2.6f * gap || staffTop - y > 6.6f * gap) return 0;
        int radius = Math.round(1.02f * gap);
        int outer = Math.round(1.55f * gap), center = Math.round(x);
        int start = -1, count = 0;
        float last = y - gap;
        for (int row = Math.round(y - .4f * gap); row < staffTop - .28f * gap; row++) {
            int at = row * width + center;
            boolean line = (ink[at - radius] & 255) < 170 && (ink[at + radius] & 255) < 170
                    && (ink[at - outer] & 255) >= 170 && (ink[at + outer] & 255) >= 170;
            if (line) {
                int paper = 0;
                for (int k = -radius; k <= radius; k++) if ((ink[at + k] & 255) >= 170) paper++;
                line = paper <= .15f * gap;
            }
            if (line) {
                if (start < 0) start = row;
            } else if (start >= 0) {
                float mid = (start + row - 1) * .5f;
                if (row - start > gap * .38f || Math.abs(mid - last - gap) > .24f * gap) return 0;
                count++;
                last = mid;
                start = -1;
            }
        }
        return start < 0 && count >= 3 && Math.abs(staffTop - last - gap) <= gap * .26f
                ? 8 + 2 * count : 0;
    }

    static List<DetectedNote> restoreUpperLedgerTiePitches(List<DetectedNote> notes,
            Map<Component, Component> proved, Map<Component, Component> tieWitnesses) {
        if (proved.isEmpty()) return notes;
        var owners = new IdentityHashMap<Component, ScoreNoteEvent>();
        notes.forEach(n -> owners.put(n.head(), n.event()));
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            var first = proved.get(n.head());
            if (first == null) continue;
            var before = owners.get(first);
            var after = n.event();
            if (before == null || before.staffStep() != -2 || after.staffStep() != -3 && after.staffStep() != -2
                    || before.staffIndex() != after.staffIndex() || before.staffCount() != after.staffCount()
                    || before.measureIndex() != after.measureIndex() || before.kind() != ScoreNoteEvent.Kind.PITCHED
                    || after.kind() != ScoreNoteEvent.Kind.PITCHED
                    || before.clefBottomDiatonic() != after.clefBottomDiatonic()
                    || before.writtenAccidental() != after.writtenAccidental()) continue;
            notes.set(i, new DetectedNote(after.withStaffStep(-2), n.head(), n.staffGap()));
            tieWitnesses.put(n.head(), first);
        }
        return notes;
    }

    /** A returning arc links two filled low chord members with their own three ledgers. */
    static LongLowerLedgerTie longLowerLedgerTie(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, Staff owner, List<Component> heads,
            List<MeasureRegion> measures) {
        float gap = owner.pitchGap;
        float phase = (head.centerY() - owner.pitchBottom) / gap;
        if (owner.count != 2 || owner.index != 0 || gap < 12 || gap > 24 || !sameRaster(gray, raw)
                || phase < 3.55f || phase > 4.45f) return null;
        int measure = containingMeasureForStaff(measures, head.centerX() / width, head.centerY() / height, owner, height);
        if (measure < 0) return null;
        var bar = measures.get(measure);
        float[] frame = localStaffPitch(labels, gray, width, height, owner, head);
        if (!tripleLowerLedgerSpace(gray, raw, width, height, head, frame[0], frame[1])
                || !lowerLedgerChordShaft(gray, raw, width, height, head, heads, frame[1])) return null;
        LongLowerLedgerTie answer = null;
        for (var peer : heads) {
            float dx = peer.centerX() - head.centerX();
            if (Math.abs(dx) < 8 * gap || Math.abs(dx) > 13 * gap
                    || Math.abs(peer.centerY() - head.centerY()) > .18f * gap) continue;
            var first = dx > 0 ? head : peer;
            var second = dx > 0 ? peer : head;
            float firstX = (first.centerX() / width - bar.left()) / (bar.right() - bar.left());
            float secondX = (second.centerX() / width - bar.left()) / (bar.right() - bar.left());
            if (firstX < 0 || firstX > .12f || secondX < .22f || secondX > .48f) continue;
            float[] other = localStaffPitch(labels, gray, width, height, owner, peer);
            if (!tripleLowerLedgerSpace(gray, raw, width, height, peer, other[0], other[1])
                    || !lowerLedgerChordShaft(gray, raw, width, height, peer, heads, other[1])
                    || !longReturningLowerTie(gray, raw, width, height, first, second, gap)) continue;
            if (answer != null) return null;
            answer = first == head ? new LongLowerLedgerTie(null, null)
                    : new LongLowerLedgerTie(first,
                            upperLedgerTie(labels, gray, raw, width, height, first, second, owner, heads, gap));
        }
        return answer;
    }

    /** Preserve both heads of a displaced bass unison sharing the space over the first ledger. */
    static boolean pairedOpposedLedgerSpace(byte[] gray, byte[] raw, int width, int height,
            Component hollow, List<Component> heads, float bottom, float gap) {
        float phase = (bottom - hollow.centerY()) * 2 / gap;
        if (!sameRaster(gray, raw) || gap < 12 || gap > 26 || phase < 11.45f || phase > 11.85f
                || hollow.maxX() - hollow.minX() + 1 > gap * 1.35f
                || hollow.maxY() - hollow.minY() + 1 > gap * 1.25f) return false;
        int inset = Math.round(gap * .17f);
        if (hollow.minX() < inset || hollow.maxX() + inset >= width
                || hollow.minY() < inset || hollow.maxY() + inset >= height) return false;
        // Semantic oval bounds can clip a pale flank of the printed rim.
        var rim = new Component(hollow.area(), hollow.minX() - inset, hollow.maxX() + inset,
                hollow.minY() - inset, hollow.maxY() + inset, hollow.centerX(), hollow.centerY());
        if (!HollowChordRecovery.enclosedHollowInk(gray, width, rim, true) || !HollowChordRecovery.enclosedHollowInk(raw, width, rim, true))
            return false;

        for (var filled : heads) {
            float dx = hollow.centerX() - filled.centerX(), dy = filled.centerY() - hollow.centerY();
            if (dx < .8f * gap || dx > 1.65f * gap || Math.abs(dy) > .25f * gap
                    || hollow.minX() - filled.maxX() < .03f * gap
                    || Math.round((bottom - filled.centerY()) * 2 / gap) != 11
                    || !printedFilledOval(gray, width, filled, gap)
                    || !printedFilledOval(raw, width, filled, gap)) continue;

            float preparedLedger = opposedUnisonLedger(gray, width, height, hollow, filled, bottom, gap);
            float originalLedger = opposedUnisonLedger(raw, width, height, hollow, filled, bottom, gap);
            if (Math.abs(preparedLedger - originalLedger) <= .13f * gap
                    && opposedLedgerShafts(gray, width, height, hollow, filled, gap)
                    && opposedLedgerShafts(raw, width, height, hollow, filled, gap)) return true;
        }
        return false;
    }

    private static boolean opposedLedgerShafts(byte[] ink, int width, int height,
            Component hollow, Component filled, float gap) {
        int holes = Math.max(2, Math.round(.19f * gap));
        var up = attachedRawStem(ink, width, height, filled, gap, holes, 184, 5, null, 1.8f);
        var down = attachedRawStem(ink, width, height, hollow, gap, holes, 184, 6, null, 2.3f);
        return up != null && up[2] == -1 && down != null && down[2] == 1
                && up[0] != down[0] && Math.abs(up[0] - filled.maxX()) <= .24f * gap
                && Math.abs(down[0] - hollow.minX()) <= .26f * gap;
    }

    static float opposedUnisonLedger(byte[] ink, int width, int height, Component hollow,
            Component filled, float bottom, float gap) {
        int y = Math.round(bottom - 5 * gap);
        int radius = Math.round(.17f * gap), flank = Math.round(.27f * gap);
        int left = filled.minX() - Math.round(.12f * gap);
        int right = hollow.maxX() + Math.round(.21f * gap);
        int outerRight = hollow.maxX() + Math.round(.60f * gap);
        if (left < 0 || outerRight >= width || y - gap - radius - flank < 0 || y + radius + flank >= height)
            return Float.NaN;
        int outer = Math.round(bottom - 6 * gap);
        for (int row = outer - radius; row <= outer + radius; row++) {
            int wing = 0;
            for (int x = hollow.maxX() + 1; x <= outerRight; x++) {
                int tone = ink[row * width + x] & 255;
                int paper = Math.min(ink[(row - flank) * width + x] & 255, ink[(row + flank) * width + x] & 255);
                if (tone < 198 && paper - tone >= 17) wing++;
            }
            if (wing >= gap * .27f) return Float.NaN;
        }
        for (int row = y - radius; row <= y + radius; row++) {
            float hollowOffset = row - hollow.centerY(), filledOffset = row - filled.centerY();
            if (hollowOffset < .48f * gap || hollowOffset > .80f * gap
                    || filledOffset < .38f * gap || filledOffset > .72f * gap) continue;
            int hits = 0;
            for (int x = left; x <= right; x++) {
                if ((ink[row * width + x] & 255) < 170) hits++;
            }
            int staff = Math.round(row + gap);
            if (staff < height && hits >= (right - left + 1) * .96f
                    && FlagRootStaffRule.matches(ink, width, height, staff, Math.round(hollow.centerX()), gap, 188))
                return row;
        }
        return Float.NaN;
    }

    /** The outside head of a dotted eighth/sixteenth pair can sit above a stretched first ledger. */
    static boolean pairedDottedFirstLedgerSpace(byte[] gray, byte[] raw, int width, int height,
            Component head, Staff physical, Staff owner, List<Component> heads, List<MeasureRegion> measures) {
        if (!sameRaster(gray, raw) || owner.count != 2 || owner.index != 0) return false;
        float gap = physical.pitchGap;
        float position = (physical.pitchBottom - head.centerY()) * 2 / gap;
        if (gap < 12 || gap > 26 || position < 11.55f || position > 12.30f
                || !printedFilledOval(gray, width, head, gap)
                || !printedFilledOval(raw, width, head, gap)) return false;
        int measure = containingMeasureForStaff(measures, head.centerX() / width, head.centerY() / height,
                owner, height);
        if (measure < 0) return false;
        var bar = measures.get(measure);
        var dot = WrappedTripletDotInk.singleAugmentationCore(gray, width, height,
                head.centerX(), head.centerY(), bar.right() * width, gap);
        if (dot == null || !shadedDottedLedgerCore(raw, width, dot, gap)) return false;
        float a = dottedFirstLedgerRow(gray, width, height, head, physical.pitchBottom, gap);
        float b = dottedFirstLedgerRow(raw, width, height, head, physical.pitchBottom, gap);
        if (!(Math.abs(a - b) <= .14f * gap)) return false;

        var clean = dottedLedgerShaft(gray, width, height, head, gap, 215);
        var original = dottedLedgerShaft(raw, width, height, head, gap, 198);
        if (clean == null || original == null || Math.abs(clean.left() - original.left()) > .16f * gap
                || Math.abs(clean.endY() - original.endY()) > .23f * gap) return false;
        Component peer = null;
        for (var next : heads) {
            float dx = next.centerX() - head.centerX(), dy = next.centerY() - head.centerY();
            if (dx < 2.8f * gap || dx > 6.6f * gap || dy < .26f * gap || dy > .95f * gap
                    || next.centerX() >= bar.right() * width
                    || !printedFilledOval(gray, width, next, gap)
                    || !printedFilledOval(raw, width, next, gap)) continue;
            if (peer == null || next.centerX() < peer.centerX()) peer = next;
        }
        if (peer == null) return false;
        float cleanPeer = printedLedgerLine(gray, width, height, peer, peer.centerY(), gap, true);
        float rawPeer = printedLedgerLine(raw, width, height, peer, peer.centerY(), gap, true);
        if (!(Math.abs(cleanPeer - a) <= .38f * gap && Math.abs(rawPeer - b) <= .38f * gap
                && Math.abs(cleanPeer - rawPeer) <= .14f * gap)) return false;
        var cleanPeerShaft = dottedLedgerShaft(gray, width, height, peer, gap, 215);
        var rawPeerShaft = dottedLedgerShaft(raw, width, height, peer, gap, 198);
        return cleanPeerShaft != null && rawPeerShaft != null
                && Math.abs(cleanPeerShaft.left() - rawPeerShaft.left()) <= .16f * gap
                && Math.abs(cleanPeerShaft.endY() - rawPeerShaft.endY()) <= .23f * gap
                && WrappedEighthTriplets.matchesBeamRails(gray, width, height, clean, cleanPeerShaft, gap, 1)
                && WrappedEighthTriplets.matchesBeamRails(raw, width, height, original, rawPeerShaft, gap, 1);
    }

    private static float dottedFirstLedgerRow(byte[] ink, int width, int height,
            Component head, float bottom, float gap) {
        var rules = PrintedDirectionStaff.printedRules(ink, width, height, head.centerX(), bottom, gap);
        if (rules == null) return Float.NaN;
        float top = rules[0] - 4 * rules[1];
        float row = printedLedgerLine(ink, width, height, head, head.centerY() + .52f * gap, gap, true);
        float spacing = top - row, offset = row - head.centerY();
        return spacing >= gap * 1.16f && spacing <= gap * 1.68f
                && offset >= gap * .37f && offset <= gap * .73f
                && shortLedgerRule(ink, width, Math.round(row), head, gap)
                && !Float.isFinite(printedLedgerLine(ink, width, height, head, head.centerY(), gap, true))
                && !Float.isFinite(printedLedgerLine(ink, width, height, head, (row + top) * .5f, gap, true))
                ? row : Float.NaN;
    }

    private static PrintedBeamShafts.Shaft dottedLedgerShaft(byte[] ink, int width, int height,
            Component head, float gap, int threshold) {
        var shaft = attachedRawStem(ink, width, height, head, gap, Math.round(.38f * gap), threshold,
                6, null, 2.1f);
        return shaft != null && shaft[2] == -1 && Math.abs(shaft[0] - head.maxX()) <= .26f * gap
                ? new PrintedBeamShafts.Shaft(shaft[0], shaft[0], Math.round(head.centerY()), shaft[1],
                        -1, List.of()) : null;
    }

    /** The prepared dot fixes the source window. Confirm its dark core and surrounding paper. */
    private static boolean shadedDottedLedgerCore(byte[] raw, int width, WrappedTripletDotInk.Center dot, float gap) {
        int inner = Math.round(.18f * gap), outer = Math.round(.42f * gap);
        int dark = 0, ringInk = 0;
        for (int dy = -outer; dy <= outer; dy++) {
            for (int dx = -outer; dx <= outer; dx++) {
                int radial = Math.max(Math.abs(dx), Math.abs(dy));
                int value = raw[(dot.y() + dy) * width + dot.x() + dx] & 255;
                if (radial <= inner && value < 150) dark++;
                if (radial == outer && value < 181) ringInk++;
            }
        }
        return dark >= gap * gap * .067f && ringInk <= outer * .45f;
    }

    /** A printed space above the first upper ledger can sit near a nonexistent second ledger. */
    static boolean pairedSpaceAboveFirstLedger(byte[] gray, byte[] raw, int width, int height,
            Component head, float bottom, float gap) {
        if (!sameRaster(gray, raw) || gap < 12 || gap > 24) return false;
        float original = upperFirstLedgerSpace(raw, width, height, head, bottom, gap);
        float prepared = upperFirstLedgerSpace(gray, width, height, head, bottom, gap);
        return Math.abs(original - prepared) <= .14f * gap;
    }

    /** The observed staff and first ledger can place a filled bass head above one short rule. */
    static boolean measuredFirstLedgerBassSpace(byte[] gray, byte[] raw, int width, int height,
            Component head, float bottom, float gap) {
        if (!sameRaster(gray, raw) || gray == raw || gap < 12 || gap > 24) return false;
        var prepared = measuredFirstLedgerBassRows(gray, width, height, head, bottom, gap);
        if (prepared == null) return false;
        var original = measuredFirstLedgerBassRows(raw, width, height, head, bottom, gap);
        if (original == null || Math.abs(prepared[0] - original[0]) > .13f * gap
                || Math.abs(prepared[1] - original[1]) > .13f * gap) return false;

        var a = attachedRawStem(gray, width, height, head, gap);
        var b = attachedRawStem(raw, width, height, head, gap);
        return a != null && b != null && a[2] == 1 && b[2] == 1
                && Math.abs(a[0] - b[0]) <= .17f * gap && Math.abs(b[0] - head.minX()) <= .24f * gap
                && Math.min(a[1], b[1]) >= prepared[0] + 1.25f * gap;
    }

    private static float[] measuredFirstLedgerBassRows(byte[] ink, int width, int height,
            Component head, float bottom, float gap) {
        if (!printedFilledOval(ink, width, head, gap)) return null;
        float top = printedLedgerLine(ink, width, height, head, bottom - 4 * gap, gap, false);
        if (!Float.isFinite(top) || !FlagRootStaffRule.matches(ink, width, height, Math.round(top),
                Math.round(head.centerX()), gap, 185)) return null;
        float ledger = ledgerLineWithSingleWing(ink, width, height, head, top - gap, gap);
        float interval = top - ledger, space = ledger - head.centerY();
        if (!Float.isFinite(interval) || interval < .87f * gap || interval > 1.22f * gap
                || space < .47f * gap || space > .88f * gap
                || Float.isFinite(ledgerLineWithSingleWing(ink, width, height, head, head.centerY(), gap))
                || Float.isFinite(ledgerLineWithSingleWing(ink, width, height, head, ledger - interval, gap))) return null;
        return new float[] {top, ledger};
    }

    /** The original ledger locates a prepared wing when the other side fades at the downstem. */
    static boolean pairedFilledBassLedgerSpace(byte[] gray, byte[] raw, int width, int height,
            Component head, float bottom, float gap) {
        if (!sameRaster(gray, raw) || gray == raw || gap < 12 || gap > 24) return false;
        float original = upperFirstLedgerSpace(raw, width, height, head, bottom, gap);
        if (!Float.isFinite(original)) return false;
        float prepared = upperFirstLedgerSpace(gray, width, height, head, bottom, gap, true);
        if (Math.abs(original - prepared) > .14f * gap || !Float.isFinite(prepared)
                || Float.isFinite(ledgerLineWithSingleWing(gray, width, height, head, head.centerY(), gap))
                || Float.isFinite(ledgerLineWithSingleWing(raw, width, height, head, head.centerY(), gap))) return false;
        var a = SingleShaftChords.directionalVoiceShaft(gray, width, height, head, gap, 1);
        var b = SingleShaftChords.directionalVoiceShaft(raw, width, height, head, gap, 1);
        return FloatingTremoloPairs.corroboratesVoiceShaft(a, b, gap) && Math.abs(b[0] - head.minX()) <= .24f * gap
                && Math.min(a[1], b[1]) >= bottom - 2.8f * gap;
    }

    /** The short first ledger can sit farther above the staff when its right wing is faint. */
    static boolean pairedStretchedUpperLedgerSpace(byte[] gray, byte[] raw, int width, int height,
            Component head, float bottom, float gap) {
        if (!sameRaster(gray, raw) || gray == raw || gap < 12 || gap > 24) return false;
        float depth = (bottom - head.centerY()) / gap - 4;
        if (depth < 1.80f || depth > 2.10f) return false;
        int inset = Math.max(1, Math.round(gap * .22f));
        if (head.maxX() - head.minX() - 2 * inset < gap * .69f) return false;
        var core = new Component(head.area(), head.minX() + inset, head.maxX() - inset,
                head.minY(), head.maxY(), head.centerX(), head.centerY());
        float a = stretchedUpperLedgerSpace(gray, width, height, head, core, bottom, gap);
        float b = stretchedUpperLedgerSpace(raw, width, height, head, core, bottom, gap);
        return Math.abs(a - b) <= gap * .13f;
    }

    private static float stretchedUpperLedgerSpace(byte[] ink, int width, int height,
            Component head, Component core, float bottom, float gap) {
        if (!FilledSparseBeamHead.completeInterior(ink, width, height, head.centerX(), head.centerY(), gap)
                || PairedTremoloInk.stem(ink, width, height, head.centerX(), head.centerY(), gap, 1) == null)
            return Float.NaN;
        var staff = PrintedDirectionStaff.printedRules(ink, width, height, head.centerX(), bottom, gap);
        if (staff == null || Math.abs(staff[0] - bottom) > .25f * gap
                || Math.abs(staff[1] - gap) > .12f * gap) return Float.NaN;
        float row = printedLedgerLine(ink, width, height, core, head.centerY() + .62f * gap, gap, true);
        float top = staff[0] - 4 * staff[1];
        float rise = (top - row) / staff[1];
        float below = (row - head.centerY()) / staff[1];
        if (!Float.isFinite(row) || rise < 1.10f || rise > 1.53f || below < .43f || below > .80f
                || Float.isFinite(printedLedgerLine(ink, width, height, head, head.centerY(), gap, true)))
            return Float.NaN;
        return row;
    }

    private static float upperFirstLedgerSpace(byte[] ink, int width, int height,
            Component head, float bottom, float gap) {
        return upperFirstLedgerSpace(ink, width, height, head, bottom, gap, false);
    }

    private static float upperFirstLedgerSpace(byte[] ink, int width, int height,
            Component head, float bottom, float gap, boolean allowOneWing) {
        float top = bottom - 4 * gap;
        if ((top - head.centerY()) < 1.38f * gap || (top - head.centerY()) > 1.93f * gap
                || !printedFilledOval(ink, width, head, gap)) return Float.NaN;
        float staff = printedLedgerLine(ink, width, height, head, top, gap, false);
        if (!Float.isFinite(staff)) return Float.NaN;
        float expected = staff - 1.06f * gap;
        float ledger = printedLedgerLine(ink, width, height, head, expected, gap, true);
        if (!Float.isFinite(ledger) && allowOneWing)
            ledger = ledgerLineWithSingleWing(ink, width, height, head, expected, gap);
        return staff - ledger >= .89f * gap && staff - ledger <= 1.25f * gap
                && ledger - head.centerY() >= .47f * gap && ledger - head.centerY() <= .77f * gap
                && shortLedgerRule(ink, width, Math.round(ledger), head, gap)
                && !Float.isFinite(printedLedgerLine(ink, width, height, head, head.centerY(), gap, true))
                && FlagRootStaffRule.matches(ink, width, height, Math.round(staff),
                        Math.round(head.centerX()), gap, 185) ? ledger : Float.NaN;
    }

    /** Re-read a clipped natural candidate as a flat only when both planes own its bowl. */
    static boolean pairedUpperLedgerFlatAtNatural(byte[] gray, byte[] raw, int width, int height,
            Component glyph, Component head, float gap) {
        if (!sameRaster(gray, raw) || gray == raw || gap < 12 || gap > 24) return false;
        float dx = head.minX() - glyph.maxX(), tail = glyph.maxY() - head.centerY();
        int wide = glyph.maxX() - glyph.minX() + 1, tall = glyph.maxY() - glyph.minY() + 1;
        return dx >= .15f * gap && dx <= .62f * gap && tail >= .22f * gap && tail <= .64f * gap
                && wide >= .50f * gap && wide <= 1.10f * gap
                && tall >= 2.0f * gap && tall <= 2.65f * gap
                && !AccidentalRailEvidence.rawNaturalAtSeed(raw, width, height, glyph, head, gap)
                && WrittenAccidentalSelection.splitFlatAtPitch(gray, width, height, glyph.minX(), glyph.minY(), glyph.maxX(), glyph.maxY(), head, gap)
                && WrittenAccidentalSelection.splitFlatAtPitch(raw, width, height, glyph.minX(), glyph.minY(), glyph.maxX(), glyph.maxY(), head, gap);
    }

    /** Reads the enclosed flat bowl and stem below the rail that touches its top. */
    static boolean pairedLedgerFlat(byte[] gray, byte[] raw, int width, int height,
            Component head, float gap) {
        int a = beamedLedgerFlatAxis(gray, width, height, head, gap);
        int b = beamedLedgerFlatAxis(raw, width, height, head, gap);
        return a >= 0 && b >= 0 && Math.abs(a - b) <= .13f * gap;
    }

    private static int beamedLedgerFlatAxis(byte[] ink, int width, int height, Component head, float gap) {
        int y = Math.round(head.centerY());
        int min = Math.round(head.centerX() - 2.24f * gap), max = Math.round(head.centerX() - 1.65f * gap);
        if (min < 2 || max + Math.round(1.2f * gap) >= width || y - 2 * gap < 0 || y + gap >= height) return -1;
        for (int axis = min; axis <= max; axis++) {
            int stem = 0, blank = 0;
            for (int yy = Math.round(y - .92f * gap); yy <= y + .56f * gap; yy++) {
                boolean black = false;
                for (int x = axis - 1; x <= axis + 1; x++)
                    if ((ink[yy * width + x] & 255) < 155) black = true;
                if (black) { stem++; blank = 0; }
                else if (++blank > 2) break;
            }
            if (stem < 1.32f * gap) continue;
            int first = flatWing(ink, width, axis, y - .85f * gap, gap, 1.04f);
            int middle = flatWing(ink, width, axis, y - .19f * gap, gap, 1.04f);
            int last = flatWing(ink, width, axis, y + .47f * gap, gap, .75f);
            int hole = ink[Math.round(y - .30f * gap) * width + axis + Math.round(.28f * gap)] & 255;
            if (first <= .22f * gap && middle >= .57f * gap && middle <= .83f * gap
                    && last >= .1f * gap && last <= .48f * gap && hole >= 165) return axis;
        }
        return -1;
    }

    private static int flatWing(byte[] ink, int width, int axis, float at, float gap, float reach) {
        int right = 0;
        for (int y = Math.round(at) - 1; y <= Math.round(at) + 1; y++)
            for (int x = 1; x <= Math.round(gap * reach); x++)
                if ((ink[y * width + axis + x] & 255) < 155) right = Math.max(right, x);
        return right;
    }

    private static boolean tripleLowerLedgerSpace(byte[] gray, byte[] raw, int width, int height,
            Component head, float bottom, float gap) {
        return pairedLowerLedgerSpace(gray, raw, width, height, head, bottom, gap, 3);
    }

    // The same ledger that admits a distant ensemble head also owns its
    // pitch when the projected staff rounds it onto a nonexistent second line.
    static boolean firstLedgerSpace(int count, byte[] gray, byte[] raw, int w, int h,
            float x, float y, float bottom, float gap) {
        if (count == 1) return attachedFirstLedger(gray, raw, w, h, x, y, bottom, gap);
        return count >= 3 && gray != raw && sameRaster(gray, raw)
                && y >= bottom + 1.65f * gap && y <= bottom + 2.05f * gap
                && stretchedEnsembleLedger(gray, w, h, x, y, gap)
                && stretchedEnsembleLedger(raw, w, h, x, y, gap);
    }

    /** Keep a first-ledger space when the gap below the short rule is stretched. */
    /** A stretched first ledger may be closer to the next printed staff.
     * Confirm the local bottom rule and the isolated short rule above a filled head. */
    static boolean stretchedEnsembleLedger(byte[] gray, int w, int h, float x, float y, float gap) {
        if (gray == null || !(gap >= 10 && gap <= 26) || x < 3 * gap || x + 3 * gap >= w
                || y < 7 * gap || y + gap >= h || !FilledSparseBeamHead.completeInterior(gray, w, h, x, y, gap))
            return false;
        float[] lines = PrintedDirectionStaff.printedRules(gray, w, h, x, y - 1.5f * gap, gap);
        if (lines == null || Math.abs(lines[1] - gap) > .08f * gap) return false;
        gap = lines[1];
        float depth = (y - lines[0]) / gap;
        if (depth < 1.65f || depth > 1.98f
                || DottedOpenChordInk.stem(gray, w, h, x, y - 3.5f * gap, y, gap, 1) < 0) return false;
        int reach = Math.round(.88f * gap), flank = Math.round(1.45f * gap), rows = 0;
        for (int dy = 0; dy <= .86f * gap; dy++) {
            int at = (Math.round(y) - dy) * w + Math.round(x), dark = 0;
            for (int dx = -reach; dx <= reach; dx++)
                if ((gray[at + dx] & 255) < 165) dark++;
            if (dark < (2 * reach + 1) * .90f) continue;
            if (dy < .4f * gap) return false;
            if ((gray[at - flank] & 255) >= 170 && (gray[at + flank] & 255) >= 170) rows++;
        }
        return rows >= 2;
    }

    // A first ledger touching the top of an oval can pull its estimated pitch
    // toward the next ledger. Require the short stripe beyond an upstem, with
    // clear paper on both sides of the body where a second rule would cross.
    static boolean attachedFirstLedger(byte[] gray, byte[] raw, int w, int h,
            float cx, float cy, float bottom, float gap) {
        float depth = (cy - bottom) / gap;
        if (!sameRaster(gray, raw) || gray == raw || gap < 8 || gap > 24
                || !(depth >= 1.5f && depth <= 1.92f)) return false;
        int x = Math.round(cx), y = Math.round(cy);
        if (x < gap || x + gap >= w || y < 2 * gap || y + gap >= h) return false;
        int wing = Math.round(.84f * gap), radius = Math.round(.23f * gap);
        for (int dy = -radius; dy <= radius; dy++) {
            int at = (y + dy) * w + x;
            if ((gray[at] & 255) >= 160 || (raw[at] & 255) >= 130
                    || (gray[at - wing] & 255) <= 170 || (gray[at + wing] & 255) <= 170
                    || (raw[at - wing] & 255) <= 110 || (raw[at + wing] & 255) <= 110) return false;
        }
        int left = x - Math.round(.40f * gap), right = x + Math.round(.76f * gap);
        boolean stripe = false;
        for (int row = y - Math.round(.79f * gap); row <= y - Math.round(.44f * gap); row++) {
            if (Math.abs(row - bottom - gap) > .30f * gap) continue;
            int above = (row - Math.round(.34f * gap)) * w + left;
            int below = (row + Math.round(.35f * gap)) * w + x + Math.round(.82f * gap);
            if ((gray[above] & 255) <= 170 || (raw[above] & 255) <= 110
                    || (gray[below] & 255) <= 170 || (raw[below] & 255) <= 110) continue;
            int col = left;
            while (col <= right && (gray[row * w + col] & 255) < 160 && (raw[row * w + col] & 255) < 130) col++;
            if (col > right) {
                stripe = true;
                break;
            }
        }
        if (!stripe) return false;
        for (int col = x + Math.round(.31f * gap); col <= right; col++) {
            int ink = 0;
            for (int row = y - Math.round(1.70f * gap); row <= y - Math.round(.79f * gap); row++)
                if ((gray[row * w + col] & 255) < 160 && (raw[row * w + col] & 255) < 130) ink++;
            if (ink >= .80f * gap) return true;
        }
        return false;
    }

    static boolean firstLowerLedgerSpace(byte[] gray, byte[] raw, int width, int height,
            Component head, float bottom, float gap) {
        return sameRaster(gray, raw)
                && pairedLowerLedgerSpace(gray, raw, width, height, head, bottom, gap, 1)
                && !hasOuterLowerLedgerWing(gray, raw, width, height, head, gap)
                && !hasOuterLowerLedgerWing(raw, gray, width, height, head, gap);
    }

    /** Two full downstem heads repeat the space below independently printed first ledgers. */
    static boolean pairedDownstemFirstLedgerSpace(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component head, Staff physical, Staff owner, List<Component> heads, List<MeasureRegion> measures) {
        float gap = physical.gap;
        float depth = (head.centerY() - physical.bottom) / gap;
        if (owner.count != 2 || owner.index != 0 || gap < 12 || gap > 24
                || depth < 1.78f || depth > 2.35f || !sameRaster(gray, raw) || gray == raw) return false;
        DownstemLedgerSpace own = downstemFirstLedgerProof(gray, raw, width, height, head, physical.bottom, gap);
        if (own == null) return false;
        int measure = containingMeasureForStaff(measures, head.centerX() / width, head.centerY() / height, owner, height);
        if (measure < 0) return false;
        for (var peer : heads) {
            float separation = Math.abs(peer.centerX() - head.centerX()) / gap;
            if (separation < 2.7f || separation > 5.25f
                    || Math.abs(peer.centerY() - head.centerY()) > .22f * gap
                    || containingMeasureForStaff(measures, peer.centerX() / width, peer.centerY() / height, owner, height)
                            != measure) continue;
            float[] peerFrame = localStaffPitch(labels, gray, width, height, owner, peer);
            DownstemLedgerSpace other = downstemFirstLedgerProof(gray, raw, width, height, peer,
                    peerFrame[0], peerFrame[1]);
            if (other != null && Math.abs(own.staffRow - other.staffRow) < .22f * gap
                    && Math.abs(own.ledgerRow - other.ledgerRow) < .22f * gap) return true;
        }
        return false;
    }

    private static DownstemLedgerSpace downstemFirstLedgerProof(byte[] gray, byte[] raw, int width, int height,
            Component head, float bottom, float gap) {
        var a = downstemFirstLedgerProof(gray, width, height, head, bottom, gap);
        var b = downstemFirstLedgerProof(raw, width, height, head, bottom, gap);
        boolean outer = hasOuterLowerLedgerWing(gray, raw, width, height, head, gap)
                || hasOuterLowerLedgerWing(raw, gray, width, height, head, gap);
        return a != null && b != null && Math.abs(a.staffRow - b.staffRow) <= .12f * gap
                && Math.abs(a.ledgerRow - b.ledgerRow) <= .12f * gap && Math.abs(a.shaftX - b.shaftX) <= .17f * gap
                && !outer ? a : null;
    }

    private static DownstemLedgerSpace downstemFirstLedgerProof(byte[] ink, int width, int height,
            Component head, float bottom, float gap) {
        if (!printedFilledOval(ink, width, head, gap)) return null;
        int x = Math.round(head.centerX());
        float rule = printedLedgerLine(ink, width, height, head, bottom, gap, false);
        if (!Float.isFinite(rule) || !locallyInterruptedStaffRule(ink, width, height, x, Math.round(rule), gap))
            return null;
        float ledger = printedLedgerLine(ink, width, height, head, rule + 1.17f * gap, gap, true);
        if (!(ledger - rule >= .99f * gap && ledger - rule <= 1.32f * gap
                && ledger < head.minY() && head.centerY() - ledger >= .62f * gap && head.centerY() - ledger <= 1.02f * gap
                && shortLedgerRule(ink, width, Math.round(ledger), head, gap))) return null;
        int stem = firstLedgerDownstem(ink, width, height, head, gap);
        return stem < 0 ? null : new DownstemLedgerSpace(rule, ledger, stem);
    }

    private record DownstemLedgerSpace(float staffRow, float ledgerRow, int shaftX) {}

    /** A crossing chord can interrupt the long rule between its near and far witnesses. */
    private static boolean locallyInterruptedStaffRule(byte[] ink, int width, int height,
            int center, int y, float gap) {
        int reach = Math.round(3.55f * gap), radius = Math.round(.11f * gap);
        if (center < reach || center + reach >= width || y < radius || y + radius >= height)
            return false;
        for (int side : new int[] {-1, 1}) {
            for (float start : new float[] {.90f, 2.70f}) {
                int first = Math.round(start * gap);
                int last = Math.round((start < 1 ? 1.23f : 3.55f) * gap);
                int hits = 0;
                for (int offset = first; offset <= last; offset++) {
                    int x = center + side * offset;
                    if (RasterEvidence.grayInk(ink, width, x, x, y - radius, y + radius, 180) > 0) hits++;
                }
                if (hits < .8f * (last - first + 1)) return false;
            }
        }
        return true;
    }

    private static int firstLedgerDownstem(byte[] ink, int width, int height, Component head, float gap) {
        int y = Math.round(head.centerY()), search = Math.round(.17f * gap), flank = Math.round(.28f * gap);
        int limit = StemAttachmentEvidence.rawStemRows(height, y, 1, Math.round(3.7f * gap));
        int bestEnd = y, axis = -1;
        for (int x = head.minX() - search; x <= head.minX() + search; x++) {
            if (x < flank || x + flank >= width || (ink[y * width + x] & 255) >= 170) continue;
            int end = StemAttachmentEvidence.rawStemEnd(ink, width, x, y, 1, limit, Math.round(.46f * gap), 200);
            if (end - y < 1.8f * gap || end - y > 3.4f * gap || end <= bestEnd) continue;
            int first = end - Math.round(.95f * gap), last = end - Math.round(.22f * gap), hits = 0;
            for (int row = first; row <= last; row++) {
                int at = row * width + x, value = ink[at] & 255;
                if (value < 195 && (ink[at - flank] & 255) >= value + 22
                        && (ink[at + flank] & 255) >= value + 22) hits++;
            }
            if (hits < .80f * (last - first + 1)) continue;
            bestEnd = end;
            axis = x;
        }
        return axis;
    }

    /** Opposed voices can leave the first ledger between their heads and no second ledger on the lower oval. */
    static boolean opposedFirstLedgerSpace(byte[] gray, byte[] raw, int width, int height,
            Component low, List<Component> heads, float bottom, float gap) {
        if (!sameRaster(gray, raw) || gray == raw || gap < 12 || gap > 24
                || low.centerY() - bottom < 1.64f * gap || low.centerY() - bottom > 1.90f * gap
                || hasOuterLowerLedgerWing(gray, raw, width, height, low, gap)
                || hasOuterLowerLedgerWing(raw, gray, width, height, low, gap)) return false;
        float a = opposedFirstLedgerRow(gray, width, height, low, bottom, gap);
        float b = opposedFirstLedgerRow(raw, width, height, low, bottom, gap);
        if (!(Math.abs(a - b) <= gap * .12f)) return false;
        for (var upper : heads) {
            float rise = (low.centerY() - upper.centerY()) / gap;
            if (rise < 1.07f || rise > 1.35f || Math.abs(upper.centerX() - low.centerX()) > gap * .18f
                    || (a - upper.centerY()) / gap < .43f || (a - upper.centerY()) / gap > .66f
                    || !printedFilledOval(gray, width, upper, gap)
                    || !printedFilledOval(raw, width, upper, gap)) continue;
            var up = attachedRawStem(gray, width, height, upper, gap);
            var originalUp = attachedRawStem(raw, width, height, upper, gap);
            if (up != null && originalUp != null && up[2] < 0 && originalUp[2] < 0
                    && Math.abs(up[0] - originalUp[0]) <= .16f * gap) return true;
        }
        return false;
    }

    private static float opposedFirstLedgerRow(byte[] ink, int width, int height,
            Component low, float bottom, float gap) {
        if (!printedFilledOval(ink, width, low, gap)) return Float.NaN;
        var rules = PrintedDirectionStaff.printedRules(ink, width, height, low.centerX(), bottom, gap);
        if (rules == null || Math.abs(rules[0] - bottom) > gap * .20f
                || Math.abs(rules[1] - gap) > gap * .09f) return Float.NaN;
        float ledger = printedLedgerLine(ink, width, height, low, rules[0] + 1.09f * rules[1], rules[1], false);
        float depth = (ledger - rules[0]) / rules[1], clearance = (low.centerY() - ledger) / rules[1];
        return depth >= 1.00f && depth <= 1.23f && clearance >= .57f && clearance <= .77f
                && ledger < low.minY() && shortLedgerRule(ink, width, Math.round(ledger), low, rules[1])
                ? ledger : Float.NaN;
    }

    /** A stretched first-ledger space can be mistaken for an absent second ledger. */
    static boolean stretchedFirstLedgerChordSpace(byte[] gray, byte[] raw, int width, int height,
            Component head, List<Component> heads, float bottom, float gap) {
        if (!sameRaster(gray, raw) || raw == gray || gap < 12 || gap > 24
                || hasOuterLowerLedgerWing(gray, raw, width, height, head, gap)
                || hasOuterLowerLedgerWing(raw, gray, width, height, head, gap)) return false;
        float prepared = stretchedFirstLedgerRow(gray, width, height, head, bottom, gap);
        float original = stretchedFirstLedgerRow(raw, width, height, head, bottom, gap);
        if (!(Math.abs(prepared - original) <= .14f * gap)) return false;
        for (var peer : heads) {
            float vertical = head.centerY() - peer.centerY();
            if (vertical < 3.3f * gap || vertical > 3.9f * gap
                    || Math.abs(peer.centerX() - head.centerX()) > .20f * gap) continue;
            if (FilledSparseBeamHead.completeInterior(gray, width, height, peer.centerX(), peer.centerY(), gap)
                    && FilledSparseBeamHead.completeInterior(raw, width, height, peer.centerX(), peer.centerY(), gap)
                    && lowerLedgerShaftTrace(gray, width, height, head, peer, gap)
                    && lowerLedgerShaftTrace(raw, width, height, head, peer, gap)) return true;
        }
        return false;
    }

    /** Two close heads can share the first ledger, while only the lower head owns the second. */
    static boolean pairedFirstLedgerSpace(byte[] gray, byte[] raw, int width, int height,
            Component head, List<Component> heads, float bottom, float gap, float measureRight) {
        if (!sameRaster(gray, raw) || raw == gray || gap < 12 || gap > 24
                || hasOuterLowerLedgerWing(gray, raw, width, height, head, gap)
                || hasOuterLowerLedgerWing(raw, gray, width, height, head, gap)) return false;
        boolean found = false;
        for (var peer : heads) {
            float dx = peer.centerX() - head.centerX(), dy = peer.centerY() - head.centerY();
            if (dx < 1.35f * gap || dx > 1.85f * gap || dy < .82f * gap || dy > 1.08f * gap
                    || peer.centerX() >= measureRight || peer.minX() - head.maxX() < .30f * gap) continue;
            var prepared = pairedFirstLedgerRows(gray, width, height, head, peer, bottom, gap);
            if (prepared == null) continue;
            var original = pairedFirstLedgerRows(raw, width, height, head, peer, bottom, gap);
            if (original == null || Math.abs(prepared[0] - original[0]) > .14f * gap
                    || Math.abs(prepared[1] - original[1]) > .14f * gap) continue;
            if (found) return false;
            found = true;
        }
        return found;
    }

    private static float[] pairedFirstLedgerRows(byte[] plane, int width, int height, Component head,
            Component peer, float bottom, float gap) {
        if (!printedFilledOval(plane, width, head, gap)
                || !printedFilledOval(plane, width, peer, gap)) return null;
        float rule = printedLedgerLine(plane, width, height, head, bottom, gap, false);
        if (!Float.isFinite(rule) || !FlagRootStaffRule.matches(plane, width, height, Math.round(rule),
                Math.round(head.centerX()), gap, 180)) return null;
        float first = printedLedgerLine(plane, width, height, head, rule + 1.05f * gap, gap, false);
        if (!(first - rule >= 1.11f * gap && first - rule <= 1.38f * gap
                && head.centerY() - first >= .62f * gap && head.centerY() - first <= .82f * gap
                && first < head.minY())) return null;
        float shared = printedLedgerLine(plane, width, height, peer, first, gap, false);
        if (!(Math.abs(first - shared) <= .14f * gap)) return null;
        float second = LedgerPitchCorrection.insetLowerLedgerRow(plane, width, height, peer, shared + 1.05f * gap, gap);
        if (!(second - shared >= .87f * gap && second - shared <= 1.16f * gap
                && second < peer.minY() && peer.centerY() - second >= .51f * gap
                && peer.centerY() - second <= .82f * gap)) return null;
        int open = 0;
        for (int x = Math.round(head.centerX()); x <= Math.round(peer.centerX()); x++) {
            int y = Math.round(first + (shared - first) * (x - head.centerX()) / (peer.centerX() - head.centerX()));
            open = RasterEvidence.grayInk(plane, width, x, x, y - 1, y + 1, 155) == 0 ? open + 1 : 0;
            if (open > 2) return null;
        }
        // Ink on the outer ledger ends before reaching the higher head across the white gap.
        int row = Math.round(second);
        open = 0;
        for (int x = head.maxX() + 1; x < peer.minX(); x++) {
            open = RasterEvidence.grayInk(plane, width, x, x, row - 1, row + 1, 155) == 0 ? open + 1 : 0;
            if (open >= 2) return new float[] {first, second};
        }
        return null;
    }

    private static float stretchedFirstLedgerRow(byte[] ink, int width, int height,
            Component head, float bottom, float gap) {
        if (!printedFilledOval(ink, width, head, gap)) return Float.NaN;
        float rule = printedLedgerLine(ink, width, height, head, bottom, gap, false);
        if (!Float.isFinite(rule) || !FlagRootStaffRule.matches(ink, width, height, Math.round(rule),
                Math.round(head.centerX()), gap, 180)) return Float.NaN;
        // An approaching tie can enter the outer search window. Require the short horizontal
        // run through the oval's column to close before it reaches that detached arc.
        float ledger = printedLedgerLine(ink, width, height, head, rule + 1.05f * gap, gap, false);
        if (!(ledger - rule >= 1.16f * gap && ledger - rule <= 1.38f * gap
                && head.centerY() - ledger >= .65f * gap && head.centerY() - ledger <= 1.04f * gap
                && ledger < head.minY())) return Float.NaN;
        int x = Math.round(head.centerX()), row = Math.round(ledger) * width;
        int limit = Math.round(1.55f * gap), left = x, right = x;
        if (x - limit < 0 || x + limit >= width || (ink[row + x] & 255) >= 165) return Float.NaN;
        while (left > x - limit && (ink[row + left - 1] & 255) < 165) left--;
        while (right < x + limit && (ink[row + right + 1] & 255) < 165) right++;
        return left > x - limit && right < x + limit && x - left >= .55f * gap
                && right - x >= .55f * gap && right - left >= 1.40f * gap ? ledger : Float.NaN;
    }

    static boolean pairedLowerLedgerSpace(byte[] gray, byte[] raw, int width, int height,
            Component head, float bottom, float gap, int ledgers) {
        return pairedLowerLedgerSpace(gray, raw, width, height, head, bottom, gap, ledgers, false);
    }

    // A stretched octave can round the bottom head onto a nonexistent third ledger.
    // Require the upper head on the second staff line and two short ledger rules.
    static boolean octaveLedgerSpace(byte[] gray, byte[] raw, int width, int height,
            Component head, List<Component> heads, float bottom, float gap) {
        if (!(gap >= 10 && gap <= 24) || head.centerY()-bottom > 3.05f*gap) return false;
        for (var peer : heads) {
            float span = head.centerY()-peer.centerY();
            if (span < 3.48f*gap || span > 3.95f*gap || Math.abs(peer.centerX()-head.centerX()) > .24f*gap
                    || Math.abs(peer.centerY()+gap-bottom) > .38f*gap
                    || !FilledSparseBeamHead.completeInterior(gray, width, height, peer.centerX(), peer.centerY(), gap)
                    || !FilledSparseBeamHead.completeInterior(raw, width, height, peer.centerX(), peer.centerY(), gap)) continue;
            int shaft = Math.round(head.centerX()+.5f*gap);
            if (!StemAttachmentEvidence.shaftBetween(gray, width, height, peer, head, shaft, gap)
                    || !StemAttachmentEvidence.shaftBetween(raw, width, height, peer, head, shaft, gap)) continue;
            return pairedLowerLedgerSpace(gray, raw, width, height, head, peer.centerY()+gap, gap, 2, true);
        }
        return false;
    }

    private static boolean pairedLowerLedgerSpace(byte[] gray, byte[] raw, int width, int height,
            Component head, float bottom, float gap, int ledgers, boolean octave) {
        var first = lowerLedgerSpaceRows(gray, width, height, head, bottom, gap, ledgers, octave);
        if (first == null) return false;
        var second = lowerLedgerSpaceRows(raw, width, height, head, bottom, gap, ledgers, octave);
        if (second == null) return false;
        for (int i = 0; i < first.length; i++)
            if (Math.abs(first[i] - second[i]) > .14f * gap) return false;
        return true;
    }

    private static float[] lowerLedgerSpaceRows(byte[] ink, int width, int height,
            Component head, float bottom, float gap, int ledgers, boolean octave) {
        if (gap < (octave ? 10 : 12) || gap > 24 || !printedFilledOval(ink, width, head, gap)) return null;
        float[] rows = new float[ledgers + 1];
        rows[0] = printedLedgerLine(ink, width, height, head, bottom, gap, false);
        if (!Float.isFinite(rows[0]) || !FlagRootStaffRule.matches(ink, width, height, Math.round(rows[0]),
                Math.round(head.centerX()), gap, 180)) return null;
        for (int i = 1; i < rows.length; i++) {
            float prev = rows[i - 1];
            float expected = prev + 1.05f * gap;
            rows[i] = printedLedgerLine(ink, width, height, head, expected, gap, true);
            // A short lower ledger can end just beyond a broad oval's envelope.
            if (ledgers == 2 && !Float.isFinite(rows[i])) {
                int inset = Math.round(.14f * gap);
                var flank = new Component(head.area(), head.minX() + inset, head.maxX() - inset,
                        head.minY(), head.maxY(), head.centerX(), head.centerY());
                rows[i] = printedLedgerLine(ink, width, height, flank, expected, gap, true);
            }
            if (!(rows[i] - prev >= .86f * gap && rows[i] - prev <= 1.31f * gap)
                    || !shortLedgerRule(ink, width, Math.round(rows[i]), head, gap)) return null;
        }
        float offset = head.centerY() - rows[ledgers];
        return offset >= .58f * gap && offset <= (octave ? .76f : .91f) * gap
                && !Float.isFinite(printedLedgerLine(ink, width, height, head, head.centerY(), gap, true))
                ? rows : null;
    }

    private static boolean lowerLedgerChordShaft(byte[] gray, byte[] raw, int width, int height,
            Component head, List<Component> heads, float gap) {
        for (var upper : heads) {
            float difference = head.centerY() - upper.centerY();
            if (Math.abs(upper.centerX() - head.centerX()) > .20f * gap
                    || difference < 2.45f * gap || difference > 3.05f * gap) continue;
            if (lowerLedgerCommonShaft(gray, width, height, head, upper, gap)
                    && lowerLedgerCommonShaft(raw, width, height, head, upper, gap)) return true;
        }
        return false;
    }

    private static boolean lowerLedgerCommonShaft(byte[] ink, int width, int height,
            Component head, Component upper, float gap) {
        return printedFilledOval(ink, width, upper, gap)
                && lowerLedgerShaftTrace(ink, width, height, head, upper, gap);
    }

    private static boolean lowerLedgerShaftTrace(byte[] ink, int width, int height,
            Component head, Component upper, float gap) {
        var low = RepeatedTripleRailBass.traceInterruptedShaft(ink, width, height,
                head.centerX(), head.centerY(), gap, 1, 2.1f, 13f);
        var high = RepeatedTripleRailBass.traceInterruptedShaft(ink, width, height,
                upper.centerX(), upper.centerY(), gap, 1, 2.1f, 13f);
        return low != null && high != null && Math.abs(low.x() - high.x()) <= .25f * gap
                && low.endY() <= high.headY() - .65f * gap;
    }

    private static boolean longReturningLowerTie(byte[] gray, byte[] raw, int width, int height,
            Component first, Component last, float gap) {
        int radius = Math.max(2, Math.round(.23f * gap)), flank = Math.max(2, Math.round(.18f * gap));
        if (first.centerX() < 0 || last.centerX() >= width || first.centerY() < radius + flank
                || last.centerY() + 2.2f * gap + radius + flank >= height) return false;
        int hits = 0, left = height, right = height, crest = -1;
        int previous = -1, previousSample = -1;
        for (int sample = 2; sample <= 18; sample++) {
            float t = sample / 20f;
            int x = Math.round(first.centerX() + (last.centerX() - first.centerX()) * t);
            float anchor = first.centerY() + (last.centerY() - first.centerY()) * t;
            int expected = Math.round(anchor + gap * (.30f + .42f * t + 4.88f * t * (1 - t)));
            int y = CrossedChordRecovery.contrastedTieRidgeRow(gray, raw, width, x, expected - radius, expected + radius, flank);
            if (y < 0) continue;
            if (previous >= 0 && (sample - previousSample > 2 || Math.abs(y - previous) > .5f * gap))
                return false;
            previous = y;
            previousSample = sample;
            hits++;
            if (sample <= 5) left = Math.min(left, y);
            if (sample >= 16) right = Math.min(right, y);
            if (sample >= 8 && sample <= 13) crest = Math.max(crest, y);
        }
        return hits >= 14 && crest - Math.max(left, right) >= .46f * gap;
    }

    // A shared miniature shaft may span an octave entirely below the staff.
    // Both semantic heads, the slash and the principal attack must agree before
    // admitting either remote head as a grace note.
    static LedgerGrace slashedLedgerOctave(Component head, Staff owner, List<Component> heads,
            byte[] gray, byte[] raw, int w, int h) {
        if (owner == null || !sameRaster(gray, raw)) return null;
        float gap = owner.pitchGap;
        if (gap < 8 || gap > 26 || head.centerY() < owner.pitchBottom + 1.4f * gap
                || head.centerY() > owner.pitchBottom + 7 * gap || !miniatureOctaveHead(head, gap)) return null;
        Component partner = null;
        for (var peer : heads) {
            if (Math.abs(head.centerX() - peer.centerX()) > .18f * gap
                    || Math.abs(Math.abs(head.centerY() - peer.centerY()) / gap - 3.5f) > .2f
                    || !miniatureOctaveHead(peer, gap)) continue;
            if (partner != null) return null;
            partner = peer;
        }
        if (partner == null) return null;
        var upper = head.centerY() < partner.centerY() ? head : partner;
        var lower = upper == head ? partner : head;
        if (upper.centerY() < owner.pitchBottom + 1.4f * gap || lower.centerY() > owner.pitchBottom + 7 * gap)
            return null;
        for (var attack : heads) {
            float dx = (attack.centerX() - upper.centerX()) / gap;
            if (dx < 1.3f || dx > 3.3f || attack.area() < gap * gap
                    || Math.abs(attack.centerY() - owner.pitchBottom) > .65f * gap) continue;
            int flags = SlashedGraceFlagInk.octaveFlags(gray, raw, w, h, upper.centerX(),
                    upper.centerY(), lower.centerY(), gap);
            if (flags > 0) return new LedgerGrace(upper.centerX(), flags);
        }
        return null;
    }

    private static boolean miniatureOctaveHead(Component head, float gap) {
        return head.area() >= .25f * gap * gap && head.area() <= .78f * gap * gap
                && head.maxX() - head.minX() <= 1.06f * gap && head.maxY() - head.minY() <= .88f * gap;
    }

    /** A thick second ledger can merge into the head mask. Require both actual rules
     * across the detected downstem and open paper between the lower rule and staff. */
    static boolean fusedSecondLedger(byte[] raw, int width, int height,
            float x, float y, float gap, int shaft) {
        int left = Math.round(x - 1.5f * gap), right = Math.round(x + 1.5f * gap);
        if (gap < 9 || gap > 30 || left < 0 || right >= width || y < gap || y + 2 * gap >= height
                || shaft < x - 1.2f * gap || shaft > x - .45f * gap) return false;
        for (int rule = 0; rule <= 1; rule++) {
            boolean found = false;
            for (int j = Math.round(y + (rule - .37f) * gap); j <= y + (rule + .12f) * gap; j++) {
                int run = 0;
                for (int i = left; i <= right; i++) {
                    run = (raw[j * width + i] & 255) < 120 ? run + 1 : 0;
                    if (run >= 2 * gap && i >= x + .61f * gap && i - run + 1 < shaft - .19f * gap) {
                        found = true;
                        break;
                    }
                }
                if (found) break;
            }
            if (!found) return false;
        }
        // A solid ink block does not show two separate strokes on the shaft side.
        int split = 0;
        for (int j = Math.round(y + .18f * gap); j <= y + .58f * gap; j++)
            if ((raw[j * width + shaft - Math.round(.3f * gap)] & 255) >= 120) split++;
        if (split < .22f * gap) return false;
        int clear = 0;
        for (int j = Math.round(y + gap * 1.28f); j < y + gap * 1.65f; j++) {
            int paper = 0;
            for (int i = left; i <= right; i++)
                if ((raw[j * width + i] & 255) >= 120) paper++;
            if (paper > 2.2f * gap) clear++;
        }
        return clear >= .15f * gap;
    }
}
