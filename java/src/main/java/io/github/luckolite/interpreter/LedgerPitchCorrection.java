// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.FilledHeadContours.printedFilledOval;
import static io.github.luckolite.interpreter.LedgerLineEvidence.ledgerLineInStaffFrame;
import static io.github.luckolite.interpreter.LedgerLineEvidence.printedLedgerLine;
import static io.github.luckolite.interpreter.LedgerSpaceOwnership.plausibleHead;
import static io.github.luckolite.interpreter.RasterEvidence.grayInk;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.StaffHeadAssignment.spreadUpperLedgers;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.rootedPaleFlag;
import static io.github.luckolite.interpreter.UpperLedgerChains.shortLedgerRule;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

final class LedgerPitchCorrection {
    private LedgerPitchCorrection() {}

    private static int firstShortRail(Staff staff, byte[] ink, int width, int height,
            Component head, float gap) {
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        if (gap < 8 || gap > 36 || x < gap * 2 || x + gap * 2 >= width
                || y < 2 * gap || y + gap * 2 >= height) return 0;
        float slope = StaffHeadAssignment.localIncline(staff.bowedPair, x, gap);
        int radius = Math.round(.88f * gap), flank = Math.round(.42f * gap);
        int lo = height, hi = -1;
        for (int dy = -Math.round(.37f * gap); dy <= Math.round(.86f * gap); dy++) {
            int count = 0, dark = 0;
            for (int dx = -radius; dx <= radius; dx++) {
                int at = (y + dy + Math.round(slope * dx)) * width + x + dx;
                int tone = ink[at] & 255;
                if (tone >= 120) continue;
                dark++;
                if (Math.abs(dx) >= radius - 2 && (ink[at - flank * width] & 255) > tone + 30
                        && (ink[at + flank * width] & 255) > tone + 30) count++;
            }
            if (count < 4 || dark < radius * 1.85f) continue;
            if (hi >= 0 && dy - hi > 2) return 0;
            lo = Math.min(lo, dy);
            hi = dy;
        }
        if (hi <= lo || hi - lo > .5f * gap) return 0;
        float offset = (hi + lo) * .5f / gap;
        return Math.abs(offset) < .16f ? 10 : Math.abs(offset - .5f) < .18f ? 11 : 0;
    }

    // A raised dotted eighth rest can share its x with a crossed bass chord.
    // Confirm the slanting tail and the isolated dot before delaying the last sixteenth.
    static List<ScoreRestEvent> restoreDottedRestBeforeSixteenth(List<ScoreNoteEvent> notes,
            List<Component> heads, List<ScoreRestEvent> rests, byte[] gray, byte[] raw, int width, int height) {
        if (gray == raw || !sameRaster(gray, raw) || heads.size() != notes.size()) return rests;
        List<ScoreRestEvent> result = null;
        for (int i = 0; i < notes.size(); i++) {
            var tail = notes.get(i);
            if (tail.staffCount() != 2 || tail.staffIndex() != 0 || tail.beamCount() != 2
                    || tail.positionInMeasure() < .83f || tail.augmentationDots() != 0 || tail.tupletDivisor() != 1
                    || tail.leadingRestBeats() != 0 || tail.tiedFromPrevious() || ScoreNoteTiming.grace(tail)
                    || tail.crossStaffBeam() || tail.kind() != ScoreNoteEvent.Kind.PITCHED) continue;
            int prior = -1, chord = -1, base = -1;
            for (int k = i - 1; k >= 0 && notes.get(k).measureIndex() == tail.measureIndex(); k--) {
                var n = notes.get(k);
                if (n.staffIndex() == 0) { prior = k; break; }
                if (n.clefBottomDiatonic() != ScoreNoteEvent.CLEF_BASS || n.beamCount() != 1
                        || n.stemDirection() != -1 || n.augmentationDots() != 0) continue;
                if (chord < 0) chord = k;
                else if (base < 0) base = k;
                else { prior = -1; break; }
            }
            if (prior < 0 || base < 0) continue;
            var lead = notes.get(prior);
            if (notes.get(base).staffStep() < notes.get(chord).staffStep()) {
                int swap = chord;
                chord = base;
                base = swap;
            }
            int interval = lead.clefBottomDiatonic() + lead.staffStep()
                    - notes.get(base).clefBottomDiatonic() - notes.get(base).staffStep();
            if (lead.unbeamedDurationBeats() != 1 || lead.augmentationDots() != 0 || lead.beamCount() != 0
                    || lead.followingRestBeats() != 0 || lead.tupletDivisor() != 1 || ScoreNoteTiming.grace(lead)
                    || interval < 4 || interval > 7 || notes.get(base).staffStep() - notes.get(chord).staffStep() != 2
                    || rests.stream().anyMatch(r -> r.measureIndex() == tail.measureIndex()
                            && r.staffIndex() == 0 && r.positionInMeasure() > lead.positionInMeasure())) continue;
            var a = heads.get(prior);
            var b = heads.get(base);
            var c = heads.get(chord);
            var end = heads.get(i);
            if (a == null || b == null || c == null || end == null) continue;
            float gap = (b.centerY() - a.centerY()) * 2 / interval;
            if (gap < 12 || gap > 26 || Math.abs(c.centerX() - b.centerX()) > .3f * gap
                    || c.centerY() - b.centerY() < .8f * gap || c.centerY() - b.centerY() > 1.45f * gap
                    || b.centerX() - a.centerX() < 3 * gap || end.centerX() - b.centerX() < 2.6f * gap
                    || end.centerX() - b.centerX() > 6.5f * gap) continue;
            int x = Math.round(b.centerX()), y = Math.round(a.centerY());
            if (!dottedRestInk(gray, width, height, x, y, gap)
                    || !dottedRestInk(raw, width, height, x, y, gap)) continue;
            if (result == null) result = new ArrayList<>(rests);
            result.add(new ScoreRestEvent(tail.measureIndex(), notes.get(base).positionInMeasure(),
                    (y + .55f * gap) / height, 2 * gap / height, 0, 2, .75));
            notes.set(prior, lead.withFollowingRest(.75f));
        }
        if (result == null) return rests;
        result.sort(Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return result;
    }

    /** A small note mask may be cut out of either lobe of a printed quarter rest. */
    static boolean opposedQuarterInk(byte[] gray, byte[] raw, int width, int height,
            float x, float y, float gap) {
        if (!(gap >= 12 && gap <= 26) || gray == null || raw == null || gray == raw
                || gray.length != (long) width * height || raw.length != gray.length
                || !(x >= 2 * gap && x < width - 2 * gap && y >= 2.5f * gap && y < height - 2 * gap))
            return false;
        int reach = Math.round(.52f * gap);
        for (int row = Math.round(y - 1.4f * gap); row <= y + .35f * gap; row++) {
            int axis = Math.round(x);
            int center = opposedLobeCenter(gray, width, axis, row, gap, reach);
            if (center < 0 || Math.abs(center - axis) > reach) continue;
            if (opposedRestContour(gray, width, center, row, gap, 160)
                    && (opposedRestContour(raw, width, center, row, gap, 160)
                        || opposedRestContour(raw, width, center, row, gap, 135))) return true;
        }
        return false;
    }

    private static int opposedLobeCenter(byte[] ink, int width, int x, int y, float gap, int reach) {
        int at = y * width + x;
        for (int i = 0; i <= reach; i++) {
            int d = (ink[at - i] & 255) < 160 ? -i : i;
            if ((ink[at + d] & 255) >= 160) continue;
            int lo = d, hi = d, bound = Math.round(1.3f * gap);
            while (lo > -bound && (ink[at + lo - 1] & 255) < 160) lo--;
            while (hi < bound && (ink[at + hi + 1] & 255) < 160) hi++;
            int span = hi - lo + 1;
            return span >= .62f * gap && span <= .98f * gap ? x + Math.round((lo + hi) * .5f) : -1;
        }
        return -1;
    }

    private static boolean opposedRestContour(byte[] ink, int width, int x, int y, float gap, int limit) {
        // From the pointed cap the thick stroke bends left, pinches and flares into a foot.
        int cap = 0, shoulder = 0, bend = 0, neck = 0, foot = 0;
        int radius = Math.round(.96f * gap);
        for (int dy = -Math.round(.95f * gap); dy <= 1.35f * gap; dy++) {
            int at = (y + dy) * width + x;
            int left = -radius, right = radius;
            while (left <= right && (ink[at + left] & 255) >= limit) left++;
            while (right >= left && (ink[at + right] & 255) >= limit) right--;
            if (left > right || left == -radius || right == radius) continue;
            int span = right - left + 1;
            float center = (left + right) * .5f;
            if (dy <= -.63f * gap && span <= .37f * gap && Math.abs(center) <= .3f * gap) cap++;
            if (dy >= -.24f * gap && dy <= .04f * gap && span >= .49f * gap && span <= gap
                    && Math.abs(center) <= .24f * gap) shoulder++;
            if (dy >= .12f * gap && dy <= .44f * gap && span >= .37f * gap && span <= .9f * gap
                    && center <= -.06f * gap && center >= -.34f * gap) bend++;
            if (dy >= .56f * gap && dy <= .94f * gap && span <= .48f * gap
                    && Math.abs(center) <= .29f * gap) neck++;
            if (dy >= .89f * gap && span >= .68f * gap && span <= 1.24f * gap
                    && left <= -.35f * gap && right >= .1f * gap) foot++;
        }
        return cap >= .12f * gap && shoulder >= .16f * gap && bend >= .15f * gap
                && neck >= 1 && foot >= .2f * gap;
    }

    static boolean dottedRestInk(byte[] ink, int width, int height, int x, int y, float gap) {
        if (x < gap || x + 2.2f * gap >= width || y < gap || y + 2 * gap >= height) return false;
        if (!BassLedgerEvidence.hookStripe(ink, width, x, y, gap, -.29f, .18f, -.02f, .22f)
                || !BassLedgerEvidence.hookStripe(ink, width, x, y, gap, -.21f, .47f, .22f, .14f)) return false;
        int tail = 0;
        for (int dy = Math.round(.65f * gap); dy <= 1.32f * gap; dy++) {
            int center = x + Math.round(.62f * gap - .46f * dy);
            int flank = Math.round(.31f * gap);
            int at = (y + dy) * width + center;
            if ((ink[at] & 255) < 175 && (ink[at - flank] & 255) > 175 && (ink[at + flank] & 255) > 175)
                tail++;
        }
        if (tail < .42f * gap) return false;
        int dots = 0;
        for (int dy = Math.round(-.18f * gap); dy <= .43f * gap; dy++) {
            int start = Math.round(1.13f * gap), end = Math.round(2 * gap);
            int count = 0;
            for (int dx = start; dx <= end; dx++) {
                if ((ink[(y + dy) * width + x + dx] & 255) >= 165) continue;
                if (dx == start || dx == end) return false;
                count++;
            }
            if (count >= .18f * gap && count <= .52f * gap) dots++;
        }
        return dots >= .25f * gap && dots <= .56f * gap;
    }

    /** The already proved natural beside the lower octave head can masquerade as a quarter rest. */
    static boolean openingLowerLedgerNaturalOwnsRest(ScoreRestEvent rest, List<DetectedNote> notes,
            java.util.Set<Component> naturalOwners, List<MeasureRegion> measures, int width, int height) {
        if (rest.staffCount() != 2 || rest.staffIndex() != 1 || rest.kind() != ScoreRestEvent.Kind.LITERAL
                || rest.durationBeats() != 1 || rest.measureIndex() >= measures.size()) return false;
        var measure = measures.get(rest.measureIndex());
        float x = (measure.left() + rest.positionInMeasure() * (measure.right() - measure.left())) * width;
        float y = rest.pageY() * height;
        for (var note : notes) {
            if (note.event().measureIndex() != rest.measureIndex() || !naturalOwners.contains(note.head())) continue;
            float gap = note.staffGap(), dx = note.head().centerX() - x;
            if (dx >= gap * .78f && dx <= gap * 1.41f && Math.abs(note.head().centerY() - y) <= gap * .35f)
                return true;
        }
        return false;
    }

    /** Recover a ledger-space octave whose shared downstem fades between the two heads. */
    static Component openingLedgerOctavePartner(
            byte[] labels, byte[] gray, byte[] raw, int width, int height, Component low,
            Staff staff, List<MeasureRegion> measures, List<Component> heads) {
        if (staff.count != 2 || staff.index != 1 || measures.isEmpty()
                || !sameRaster(gray, raw) || gray == raw) return null;
        var bar = measures.get(0);
        float[] phase = RegionalPitchFrames.localStaffPitch(labels, gray, width, height, staff, low);
        float gap = phase[1], depth = (low.centerY() - phase[0]) / gap;
        float inset = low.centerX() - bar.left() * width;
        if (gap < 14 || gap > 26 || inset < gap * 2.25f || inset > gap * 3.8f
                || (staff.top + staff.bottom) * .5f / height < bar.top()
                || (staff.top + staff.bottom) * .5f / height > bar.bottom()
                || depth < 2.48f || depth > 2.84f || !plausibleHead(low, gap)
                || !lowBassCore(gray, width, height, low, gap)
                || !lowBassCore(raw, width, height, low, gap)) return null;
        Component upper = null;
        int stack = 0;
        for (var head : heads) {
            float rise = (low.centerY() - head.centerY()) / gap;
            if (Math.abs(low.centerX() - head.centerX()) > gap * .30f
                    || rise < 3.2f || rise > 9.4f || !plausibleHead(head, gap)) continue;
            if (rise <= 3.7f) {
                if (upper != null) return null;
                upper = head;
            } else {
                stack++;
            }
        }
        if (upper == null || stack < 3) return null;
        int deep = pairedShortBassLedger(gray, raw, width, height, low, gap, .45f, .82f, .62f);
        int shallow = pairedShortBassLedger(gray, raw, width, height, low, gap, 1.47f, 1.85f, .49f);
        if (shallow < 0 || deep < 0 || deep - shallow < gap * .78f || deep - shallow > gap * 1.22f)
            return null;
        int left = low.minX() - Math.round(gap * .08f), right = low.minX() + Math.round(gap * .20f);
        int first = Math.round(low.centerY() + gap * 2.62f);
        int last = Math.round(low.centerY() + gap * 3.15f);
        for (int x = left; x <= right; x++) {
            if (!pairedFlagShaft(gray, raw, width, height, x,
                    Math.round(upper.centerY()), Math.round(low.centerY()), gap)) continue;
            for (int end = first; end <= last; end++) {
                if (pairedFlagShaft(gray, raw, width, height, x, Math.round(low.centerY()), end, gap)
                        && rootedPaleFlag(labels, gray, width, height, low, gap, x, end, false)
                        && rootedPaleFlag(labels, raw, width, height, low, gap, x, end, false)) return upper;
            }
        }
        return null;
    }

    static List<ScoreNoteEvent> finishOpeningLedgerOctave(
            List<ScoreNoteEvent> notes, List<Component> heads, Map<Component, Component> partners) {
        if (partners.isEmpty() || notes.size() != heads.size()) return notes;
        List<ScoreNoteEvent> result = null;
        for (int i = 0; i < notes.size(); i++) {
            var near = partners.get(heads.get(i));
            if (near == null) continue;
            int j = heads.indexOf(near);
            if (j < 0) continue;
            var low = notes.get(i);
            var upper = notes.get(j);
            if (low.measureIndex() != 0 || upper.measureIndex() != 0
                    || low.staffCount() != 2 || upper.staffCount() != 2
                    || low.staffIndex() != 1 || upper.staffIndex() != 1
                    || low.kind() != ScoreNoteEvent.Kind.PITCHED || upper.kind() != ScoreNoteEvent.Kind.PITCHED
                    || low.staffStep() + 7 != upper.staffStep()
                    || low.beamCount() != 1 || upper.beamCount() != 0
                    || upper.unbeamedDurationBeats() != 1 || upper.augmentationDots() != 0) continue;
            if (result == null) result = new ArrayList<>(notes);
            result.set(j, upper.withBeamAndStem(1, -1, 0));
        }
        return result == null ? notes : result;
    }

    /** Two short ledger rules and a separately rooted flag prove an isolated bass eighth. */
    static int paleOpeningBassFlagStep(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, Staff local, Staff owner, List<MeasureRegion> measures,
            List<Staff> staffs, List<Component> headComponents) {
        if (local == null || owner.count != 2 || owner.index != 1 || !sameRaster(gray, raw)
                || gray == raw || Math.abs(local.bottom - owner.bottom) > owner.gap * .45f) return 0;
        float[] phase = RegionalPitchFrames.localStaffPitch(labels, gray, width, height, owner, head);
        float gap = phase[1], depth = (head.centerY() - phase[0]) / gap;
        boolean onSecondLedger = Math.abs(depth - 2f) <= .18f;
        if (gap < 13 || gap > 26 || !onSecondLedger && (depth < 2.50f || depth > 2.91f)
                || head.maxX() - head.minX() + 1 < gap * .83f || head.maxX() - head.minX() + 1 > gap * 1.20f
                || head.maxY() - head.minY() + 1 < gap * .74f
                || head.maxY() - head.minY() + 1 > Math.ceil(gap * (onSecondLedger ? 1.22f : 1.12f)))
            return 0;
        // A ledger through the head darkens the side samples used by the isolated-core check.
        if (onSecondLedger
                ? !printedFilledOval(gray, width, head, gap) || !printedFilledOval(raw, width, head, gap)
                : !lowBassCore(gray, width, height, head, gap) || !lowBassCore(raw, width, height, head, gap))
            return 0;
        int index = ScoreGeometry.containingMeasureForStaff(measures, head.centerX() / width, head.centerY() / height,
                owner, height);
        // This head is below the measure's nominal staff bounds.
        if (index < 0)
            index = ScoreGeometry.containingMeasureForStaff(measures, head.centerX() / width, phase[0] / height,
                    owner, height);
        if (index < 0) return 0;
        float inset = head.centerX() - measures.get(index).left() * width;
        if (inset < gap * .5f || inset > gap * 2.75f
                || inset > gap * 1.6f && (onSecondLedger || !bassOpeningBesideSlashedGrace(
                        gray, raw, width, height, head, owner, measures.get(index), gap, staffs, headComponents)))
            return 0;

        int inner;
        if (onSecondLedger) {
            if (!LedgerHeadRecovery.pairedOpeningLedgerContrast(gray, raw, width, height, head, gap, phase[0] + 2 * gap, true))
                return 0;
            inner = pairedShortBassLedger(gray, raw, width, height, head, gap, .86f, 1.22f, .62f);
            if (inner < 0) return 0;
        } else {
            int outer = pairedShortBassLedger(gray, raw, width, height, head, gap, .48f, .79f, .62f);
            inner = pairedShortBassLedger(gray, raw, width, height, head, gap, 1.49f, 1.83f, .49f);
            if (outer < 0 || inner < 0 || outer - inner < gap * .79f || outer - inner > gap * 1.22f)
                return 0;
        }
        int from = Math.round(head.centerY() - gap * 3.93f), to = Math.round(head.centerY() - gap * 2.46f);
        for (int x = head.maxX() - Math.round(gap * .19f); x <= head.maxX() + Math.round(gap * .20f); x++) {
            for (int y = from; y <= to; y++) {
                if (pairedFlagShaft(gray, raw, width, height, x, y, inner, gap)
                        && rootedPaleFlag(labels, gray, width, height, head, gap, x, y, true)
                        && rootedPaleFlag(labels, raw, width, height, head, gap, x, y, true)) return onSecondLedger ? -4 : -5;
            }
        }
        return 0;
    }

    /** An independently printed upper grace can widen the lead-in to a shared opening attack. */
    private static boolean bassOpeningBesideSlashedGrace(
            byte[] gray, byte[] raw, int width, int height, Component bassHead, Staff bassStaff,
            MeasureRegion measure, float gap, List<Staff> staffs, List<Component> headComponents) {
        Staff upper = null;
        for (var staff : staffs) {
            float center = (staff.top + staff.bottom) * .5f / height;
            if (staff.count != 2 || staff.index != 0 || center < measure.top() || center > measure.bottom()
                    || Math.abs(staff.gap - gap) > gap * .10f) continue;
            if (upper != null) return false;
            upper = staff;
        }
        if (upper == null) return false;
        float edge = measure.left() * width;
        int upperLine = pairedOpeningStaffDivider(gray, raw, width, height, edge, upper);
        int lowerLine = pairedOpeningStaffDivider(gray, raw, width, height, edge, bassStaff);
        if (upperLine < 0 || lowerLine < 0 || Math.abs(lowerLine - upperLine) > gap * .30f
                || bassHead.centerX() - lowerLine > gap * 3.25f) return false;
        Component miniature = null, principal = null;
        for (var h : headComponents) {
            if (h.centerX() < upperLine + gap * .45f || h.centerX() > bassHead.centerX() + gap * .55f) continue;
            if (h != bassHead && h.centerX() < bassHead.centerX() - gap * .52f
                    && h.centerY() > bassStaff.top + gap * .25f
                    && h.centerY() < bassStaff.bottom + gap * 3.3f && plausibleHead(h, gap)) return false;
            if (h.centerY() < upper.bottom - gap * .49f || h.centerY() > upper.bottom + gap * 1.57f) continue;
            int w = h.maxX() - h.minX() + 1, d = h.maxY() - h.minY() + 1;
            boolean graceSize = w >= gap * .17f && w <= gap * .63f
                    && d >= gap * .37f && d <= gap * .72f && h.area() >= gap * gap * .064f;
            if (graceSize && bassHead.centerX() - h.centerX() >= gap * 1.22f
                    && h.centerX() - upperLine <= gap * 1.55f) {
                if (miniature != null) return false;
                miniature = h;
            } else if (Math.abs(h.centerX() - bassHead.centerX()) <= gap * .47f
                    && h.area() >= gap * gap * .52f && plausibleHead(h, gap)
                    && lowBassCore(gray, width, height, h, gap)
                    && lowBassCore(raw, width, height, h, gap)) {
                if (principal != null) return false;
                principal = h;
            }
        }
        if (miniature == null || principal == null
                || principal.centerX() - miniature.centerX() < gap * 1.38f
                || principal.centerX() - miniature.centerX() > gap * 2.53f
                || miniature.centerY() - principal.centerY() < gap * .48f
                || miniature.centerY() - principal.centerY() > gap * 1.23f) return false;
        float upperGap = upper.gap;
        for (int x = miniature.maxX() + 1; x <= miniature.maxX() + Math.round(upperGap * .25f); x++)
            if (SlashedGraceFlagInk.detachedUpstemPrefix(gray, raw, width, height,
                    miniature.centerX(), miniature.centerY(), x, upperGap)) return true;
        return false;
    }

    private static int pairedOpeningStaffDivider(
            byte[] gray, byte[] raw, int width, int height, float edge, Staff staff) {
        int first = Math.round(staff.top + staff.gap * .58f);
        int last = Math.round(staff.bottom - staff.gap * .16f);
        int left = Math.round(edge - staff.gap * .73f), right = Math.round(edge + staff.gap * .23f);
        if (first < 0 || first >= last || last >= height || left < 0 || right >= width) return -1;
        int winner = -1, best = 0;
        for (int x = left; x <= right; x++) {
            int hits = 0;
            for (int y = first; y <= last; y++) {
                int index = y * width + x;
                if ((gray[index] & 255) < 155 && (raw[index] & 255) < 170) hits++;
            }
            if (hits > best && hits >= (last - first + 1) * .88f) {
                winner = x;
                best = hits;
            }
        }
        return winner;
    }

    private static boolean lowBassCore(byte[] ink, int width, int height, Component head, float gap) {
        int x = Math.round(head.centerX()), y = Math.round(head.centerY() + gap * .10f);
        int radius = Math.round(gap * .16f), flank = Math.round(gap * .67f);
        if (x - flank < 0 || x + flank >= width || y - radius < 0 || y + radius >= height)
            return false;
        int support = 0, diameter = 2 * radius + 1;
        for (int row = y - radius; row <= y + radius; row++) {
            int i = row * width + x;
            int paper = Math.min(ink[i - flank] & 255, ink[i + flank] & 255);
            for (int dx = -radius; dx <= radius; dx++)
                if (paper - (ink[i + dx] & 255) >= 36) support++;
        }
        return support >= diameter * diameter * .88f;
    }

    private static int pairedShortBassLedger(byte[] gray, byte[] raw, int width, int height,
            Component head, float gap, float near, float far, float leftReach) {
        int x = Math.round(head.centerX()), radius = Math.round(gap * .24f);
        int left = x - Math.round(gap * leftReach), right = x + Math.round(gap * .76f);
        int first = Math.round(head.centerY() - gap * far), last = Math.round(head.centerY() - gap * near);
        if (left < 0 || right >= width || first - radius < 0 || last + radius >= height) return -1;
        int best = -1, count = 0;
        for (int y = first; y <= last; y++) {
            int hits = 0, leftHits = 0, rightHits = 0;
            for (int col = left; col <= right; col++) {
                int at = y * width + col, reach = radius * width;
                if (Math.min(gray[at - reach] & 255, gray[at + reach] & 255) - (gray[at] & 255) < 16
                        || Math.min(raw[at - reach] & 255, raw[at + reach] & 255) - (raw[at] & 255) < 16)
                    continue;
                hits++;
                if (col < x - gap * .22f) leftHits++;
                if (col > x + gap * .31f) rightHits++;
            }
            if (hits >= gap * .53f && leftHits >= 2 && rightHits >= 3 && hits > count) {
                best = y;
                count = hits;
            }
        }
        return best;
    }

    static boolean pairedFlagShaft(byte[] gray, byte[] raw, int width, int height,
            int x, int root, int ledger, float gap) {
        int flank = Math.round(gap * .22f);
        int first = root + Math.round(gap * .45f), last = ledger - Math.round(gap * .22f);
        if (root < 0 || last >= height || last - first < gap * .45f
                || x - flank < 0 || x + flank >= width) return false;
        int hits = 0;
        for (int y = first; y <= last; y++) {
            int p = y * width + x;
            int g = Math.min(gray[p] & 255, Math.min(gray[p - 1] & 255, gray[p + 1] & 255));
            int r = Math.min(raw[p] & 255, Math.min(raw[p - 1] & 255, raw[p + 1] & 255));
            if (Math.min(gray[p-flank] & 255, gray[p+flank] & 255) - g >= 9
                    && Math.min(raw[p-flank] & 255, raw[p+flank] & 255) - r >= 7) hits++;
        }
        return hits >= (last - first + 1) * .58f;
    }

    // A lower ledger note can be clipped by the text beneath it. Look for
    // its rising shaft between the two ledger bars and a secondary rail
    // that ends there, even when that rail touches a staff rule.
    static boolean lowerLedgerBeamEnd(byte[] ink, int w, int h, float x, float y, float gap) {
        if (ink == null || ink.length != (long)w*h || gap < 9 || gap > 22 || x < 3*gap
                || x+2*gap >= w || y < 6*gap || y+gap*.5f >= h) return false;
        int threshold = BeamInkThreshold.at(ink, w, h, Math.round(x),
                Math.round(y-5*gap), Math.round(y), gap);
        if (threshold < 165) threshold -= 14;
        int left = Math.round(x-.45f*gap), right = Math.round(x+.50f*gap);
        for (int index = 0; index < 2; index++) {
            float offset = index == 0 ? .65f : 1.58f;
            int rows = 0;
            for (int row = Math.round(y-(offset+.25f)*gap); row <= y-(offset-.25f)*gap; row++)
                if (grayInk(ink, w, left, right, row, row, threshold) >= .8f*(right-left+1)) rows++;
            if (rows == 0) return false;
        }
        int shaft = 0;
        for (int row = Math.round(y-4.2f*gap); row <= y-.25f*gap; row++)
            if (grayInk(ink,w,Math.round(x+.09f*gap),right,row,row,threshold)>0) shaft++;
        if (shaft < 3.55f*gap) return false;
        int a = Math.round(x-1.65f*gap), b = Math.round(x-.18f*gap);
        int c = Math.round(x+.65f*gap), d = Math.round(x+1.70f*gap);
        int primary = 0, branch = 0;
        boolean separated = false;
        for (int row = Math.round(y-5.2f*gap); row <= y-3.05f*gap; row++) {
            int before = grayInk(ink,w,a,b,row,row,threshold);
            int after = grayInk(ink,w,c,d,row,row,threshold);
            if (before >= .86f*(b-a+1)) {
                if (!separated && after >= .80f*(d-c+1)) primary++;
                if (separated && after <= .15f*(d-c+1)) branch++;
            } else if (primary >= gap*.30f && before <= .18f*(b-a+1)) separated = true;
        }
        return primary <= .85f*gap && branch >= gap*.24f;
    }

    static boolean lowerLedgerBeamEnd(byte[] gray, byte[] raw, int w, int h,
            Component head, float gap) {
        return raw != null && gray != null && gap >= 9 && gap <= 22 && printedFilledOval(gray, w, head, gap) && printedFilledOval(raw, w, head, gap)
                && lowerLedgerBeamEnd(gray, w, h, head.centerX(), head.centerY(), gap)
                && lowerLedgerBeamEnd(raw, w, h, head.centerX(), head.centerY(), gap);
    }

    static int[] fadedLowerLedgerRows(byte[] ink, int width, int height, int x,
            float bottom, float gap, int threshold) {
        int inner = fadedLedgerStripe(ink, width, height, x, bottom + .92f * gap,
                bottom + 1.34f * gap, gap, threshold, 2.34f);
        if (inner < 0) return null;
        int outer = fadedLedgerStripe(ink, width, height, x, inner + .87f * gap,
                inner + 1.44f * gap, gap, threshold, 1.94f);
        if (outer < 0 || fadedLedgerStripe(ink, width, height, x, outer + .84f * gap,
                outer + 1.33f * gap, gap, threshold, 1.94f) >= 0) return null;
        return new int[] {inner, outer};
    }

    /** Both sides must project from the oval, while the inner rule may touch its neighbor. */
    private static int fadedLedgerStripe(byte[] ink, int width, int height, int x,
            float from, float to, float gap, int threshold, float maximumWidth) {
        int top = Math.round(from), bottom = Math.round(to), radius = Math.round(1.5f * gap);
        int flank = Math.round(.24f * gap), core = Math.round(.56f * gap);
        if (x - radius - 1 < 0 || x + radius + 1 >= width || top - flank < 0 || bottom + flank >= height)
            return -1;
        int best = -1, bestTone = Integer.MAX_VALUE;
        for (int y = top; y <= bottom; y++) {
            int base = y * width;
            if ((ink[base + x] & 255) >= threshold) continue;
            int left = x, right = x;
            while (x - left < radius && (ink[base + left - 1] & 255) < threshold) left--;
            while (right - x < radius && (ink[base + right + 1] & 255) < threshold) right++;
            int length = right - left + 1;
            if (length < 1.21f * gap || length > maximumWidth * gap
                    || x - left < .47f * gap || right - x < .47f * gap) continue;
            int leftWing = 0, rightWing = 0, tone = 0;
            for (int col = left; col <= right; col++) {
                int at = base + col, dark = ink[at] & 255;
                if (Math.abs(col - x) <= core) tone += dark;
                int paper = Math.min(ink[at - width * flank] & 255, ink[at + width * flank] & 255);
                if (paper - dark < 24) continue;
                if (col <= x - .54f * gap) leftWing++;
                if (col >= x + .54f * gap) rightWing++;
            }
            if (leftWing > 0 && rightWing > 0 && leftWing + rightWing >= .29f * gap
                    && tone < bestTone) {
                bestTone = tone;
                best = y;
            }
        }
        return best;
    }

    /** Two bounded printed rules can be wider apart than the five staff rules in a scan. */
    static boolean expandedSecondLowerLedger(
            byte[] gray, byte[] raw, int width, int height, Component head, float bottom, float gap, int step) {
        // Rasterizing a filled oval can add the fractional edge pixel to the labelled height.
        float maxHeight = gray == raw ? gap * 1.40f : (float) Math.ceil(gap * 1.40f);
        if ((step != -5 && step != -6) || gray == null || raw == null || gray.length != raw.length
                || gap < 10 || gap > 32 || head.centerY() - bottom < gap * 2.28f
                || head.centerY() - bottom > gap * 2.78f || head.area() < gap * gap * .65f
                || head.maxX() - head.minX() + 1 < gap * .8f || head.maxX() - head.minX() + 1 > gap * 1.6f
                || head.maxY() - head.minY() + 1 < gap * .60f || head.maxY() - head.minY() + 1 > maxHeight)
            return false;
        float outer = expandedLowerLedgerCenter(gray, width, height, head, bottom, gap, Float.NaN);
        if (gray == raw) return Float.isFinite(outer);
        float original = expandedLowerLedgerCenter(raw, width, height, head, bottom, gap, Float.NaN);
        if (!Float.isFinite(original) || !Float.isFinite(outer)) {
            float prepared = expandedLowerLedgerAtBarline(gray, width, height, head, bottom, gap);
            float source = expandedLowerLedgerAtBarline(raw, width, height, head, bottom, gap);
            if (Math.abs(prepared - source) <= gap * .10f) return true;
        }
        if (!Float.isFinite(original)) {
            // The same broad semantic head can hide a short inner wing in both rasters.
            // Let each source independently prove its narrower rule against the same phase.
            float expected = bottom + gap * 1.2f;
            float rawInner = insetLowerLedgerRow(raw, width, height, head, expected, gap);
            float normalizedInner = insetLowerLedgerRow(gray, width, height, head, expected, gap);
            if (head.maxX() - head.minX() + 1 < gap || !(Math.abs(rawInner - normalizedInner) <= gap * .10f)
                    || !FilledSparseBeamHead.completeInterior(raw, width, height, head.centerX(), head.centerY(), gap)
                    || !FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap))
                return false;
            original = expandedLowerLedgerCenter(raw, width, height, head, bottom, gap, rawInner);
            outer = expandedLowerLedgerCenter(gray, width, height, head, bottom, gap, normalizedInner);
        }
        if (!Float.isFinite(original)) return false;
        if (!Float.isFinite(outer)) {
            float sourceInner = printedLedgerLine(raw, width, height, head, bottom + gap * 1.2f, gap, true);
            outer = expandedLowerLedgerCenter(gray, width, height, head, bottom, gap, sourceInner);
        }
        return Math.abs(original - outer) <= gap * .10f;
    }

    private static float expandedLowerLedgerCenter(byte[] gray, int width, int height, Component head,
            float bottom, float gap, float sourceInner) {
        return expandedLowerLedgerCenter(gray, width, height, head, bottom, gap, sourceInner, false);
    }

    private static float expandedLowerLedgerCenter(byte[] gray, int width, int height, Component head,
            float bottom, float gap, float sourceInner, boolean barline) {
        float outer = printedLedgerLine(gray, width, height, head, head.centerY(), gap, true);
        if (!Float.isFinite(outer) || Math.abs(outer - head.centerY()) > gap * .13f
                || !shortLedgerRule(gray, width, Math.round(outer), head, gap)) return Float.NaN;
        float inner = barline ? sourceInner
                : printedLedgerLine(gray, width, height, head, bottom + gap * 1.2f, gap, true);
        if (!Float.isFinite(inner) && Float.isFinite(sourceInner))
            inner = insetLowerLedgerRow(gray, width, height, head, sourceInner, gap);
        if (!Float.isFinite(inner) || inner - bottom < gap * .96f || inner - bottom > gap * 1.38f
                || outer - inner < gap * .91f || outer - inner > gap * 1.55f || inner >= head.minY()
                || !shortLedgerRule(gray, width, Math.round(inner), head, gap)) return Float.NaN;
        // A surviving intermediate rule gives a third ledger instead of a stretched second one.
        float between = printedLedgerLine(gray, width, height, head, (inner + outer) * .5f, gap, true);
        return Float.isFinite(between) && shortLedgerRule(gray, width, Math.round(between), head, gap)
                ? Float.NaN : outer;
    }

    /** The inner ledger may meet its neighbor at the edge of a measure. */
    private static float expandedLowerLedgerAtBarline(byte[] ink, int width, int height,
            Component head, float bottom, float gap) {
        int first = head.maxX() + 1, last = head.maxX() + Math.round(gap * .32f);
        int top = Math.round(bottom - gap), end = Math.round(head.centerY() + 1.25f * gap);
        if (last >= width || top < 0 || end >= height) return Float.NaN;
        for (int x = first; x <= last; x++) {
            int dark = 0;
            for (int y = top; y <= end; y++)
                if ((ink[y * width + x] & 255) < 165) dark++;
            if (dark >= (end - top + 1) * .86f) {
                float inner = printedLedgerLine(ink, width, height, head, bottom + gap * 1.2f, gap, false);
                return expandedLowerLedgerCenter(ink, width, height, head, bottom, gap, inner, true);
            }
        }
        return Float.NaN;
    }

    static float insetLowerLedgerRow(byte[] ink, int width, int height,
            Component head, float expected, float gap) {
        int reach = Math.round(.12f * gap);
        for (int inset = 1; inset <= reach; inset++) {
            int left = head.minX() + inset, right = head.maxX() - inset;

            var core = new Component(head.area(), left, right, head.minY(), head.maxY(), head.centerX(), head.centerY());
            float row = printedLedgerLine(ink, width, height, core, expected, gap, true);
            if (Math.abs(row - expected) <= .12f * gap
                    && shortLedgerRule(ink, width, Math.round(row), core, gap)) return row;
        }
        return Float.NaN;
    }

    /** Recover the space below two short rules when the oval nearly reaches the missing third rule. */
    /** A staff rule can clip the lower half of a filled semantic mask at a rounding boundary. */
    static boolean splitRuleBody(
            byte[] gray, int width, int height, int x, float expected, float gap) {
        int wing = Math.round(gap), y = Math.round(expected);
        if (x < wing || x + wing >= width || y < wing || y + wing >= height) return false;
        // Require a real staff line emerging on both sides and a dark core crossing it.
        boolean through = false;
        for (int row = y - 1; row <= y + 1; row++) {
            int dx = -wing;
            while (dx <= wing && (gray[row * width + x + dx] & 255) < 195) dx++;
            if (dx > wing) through = true;
        }
        if (!through) return false;
        int half = Math.round(gap * .5f), radius = Math.round(gap * .15f);
        int common = (1 << (2 * radius + 1)) - 1;
        for (int dy = -Math.round(gap * .6f); dy <= Math.round(gap * .6f); dy++) {
            int at = (y + dy) * width + x;
            int run = 0, widest = 0, core = 0;
            for (int dx = -half; dx <= half; dx++) {
                run = (gray[at + dx] & 255) < 125 ? run + 1 : 0;
                if (run > 0 && Math.abs(dx) <= radius) core |= 1 << (dx + radius);
                if (dx - run < radius && dx >= -radius) widest = Math.max(widest, run);
            }
            if (dy == -Math.round(gap * .6f) && widest > gap * .2f) return false;
            if (dy == Math.round(gap * .6f) && widest > gap * .4f) return false;
            if (dy >= -Math.round(gap * .3f) && dy <= Math.round(gap * .2f)) {
                common &= core;
                if (common == 0 || widest < gap * (dy <= 0 ? .5f : .36f)) return false;
            }
        }
        return true;
    }

    // Ledger spacing can be tighter than the staff, especially around
    // vertically aligned octave heads. Require each rung to cross the
    // column in both rasters with independent symbol-mask support.
    private static int ledgerStack(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            Component head, Staff staff, int step) {
        float g = staff.pitchGap;
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        int base = Math.round(staff.pitchBottom);
        boolean small = head.maxX()-head.minX()+1 <= 1.12f*g;
        if (staff.count != 2 || staff.index != 1 || !(g >= 12 && g <= 22) || step >= 0 || step < -10
                || y-base < .55f*g || y-base > 4.6f*g || x < 3*g || x + 3*g >= w
                || y+g >= h || base < g || head.area() < .44f*g*g
                || !small && (head.area() < 1.05f*g*g || head.maxX()-head.minX()+1 < 1.28f*g)
                || gray == raw || !sameRaster(gray, raw) || !sameRaster(gray, labels)) return step;
        int start = -1, last = -1, lines = 0, r = Math.round(g * (small ? .75f : .98f));
        float first = 0, prior = 0;
        for (int v = base + Math.round(.31f*g); v <= y + .32f*g; v++) {
            int dark = 0, marked = 0;
            for (int u = x-r; u <= x+r; u++) {
                int p = v*w + u;
                if ((gray[p]&255) >= 160 || (raw[p]&255) >= 160) continue;
                dark++;
                if (labels[p] == OmrMeasurePostProcessor.SYMBOL) marked++;
            }
            if (dark >= (small ? 1.14f : 1.62f)*g && marked >= (small ? .29f : .42f)*g) {
                if (start == -1) start = v;
                last = v;
            } else if (start >= 0 && (v-last > 1 || v > y+.25f*g)) {
                if (last > start) {
                    float center = (start+last)*.5f;
                    if (last-start > g*.4f || lines > 0 && (center-prior < g*.5f || center-prior > g*1.45f))
                        return step;
                    if (lines == 0) first = center;
                    prior = center;
                    lines++;
                }
                start = -1;
            }
        }
        if (lines < 1 || start >= 0 || y-prior < -.16f*g || y-prior > (small ? .78f : .9f)*g
                || y-prior > .23f*g && y-prior < .34f*g) return step;
        if (small) {
            if (first-base > .95f*g || lines > 1 && prior-first > (lines-1)*g*.97f) return step;
        } else if (first-base < .95f*g || y-prior < .38f*g || y-base < 1.8f*g
                || lines > 2 || prior-first < (lines-1)*g) return step;
        int pitch = -2*lines - (y-prior > .3f*g ? 1 : 0);
        return small ? (pitch < step && step-pitch <= (lines == 1 ? 1 : 2) ? pitch : step)
                : (pitch == step + 1 ? pitch : step);
    }

    // Some small plates leave extra paper between the staff and its
    // first ledger. Count the complete rule stack from the physical
    // bottom line instead of extending that wider gap to every rule.
    private static int expandedBassStep(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            Component head, Staff staff, int step) {
        float gap = staff.pitchGap;
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        int base = Math.round(staff.pitchBottom);
        if (staff.count != 2 || staff.index != 1 || !(gap >= 13 && gap < 22) || step > -4 || step < -10
                || y-base < 1.66f*gap || y-base > 5.3f*gap || head.area() < .48f*gap*gap
                || head.area() > 1.6f*gap*gap || head.maxX()-head.minX()+1 < .96f*gap
                || head.maxX()-head.minX()+1 > 1.43f*gap || x < gap || x + gap >= w || y + gap >= h || base < gap
                || !sameRaster(gray, labels) || !sameRaster(gray, raw)) return step;
        int radius = Math.round(.86f*gap), previous = 0, count = -1;
        int first = -1, last = -1;
        for (int row = base - Math.round(.35f*gap); row <= y + .45f*gap; row++) {
            int dark = 0, symbols = 0;
            for (int col = x-radius; col <= x+radius; col++) {
                int p = row*w + col;
                if ((raw[p]&255) >= 160 || (gray[p]&255) >= 160) continue;
                dark++;
                if (labels[p] == OmrMeasurePostProcessor.SYMBOL) symbols++;
            }
            boolean staffRule = row <= base + .35f*gap;
            if (dark >= 1.42f*gap && (staffRule || symbols >= gap * (Math.abs(row-y) < .3f*gap ? .41f : .66f))) {
                if (first < 0) first = row;
                last = row;
                continue;
            }
            if (first < 0 || row-last <= 1) continue;
            float center = (first + last) * .5f;
            if (last-first > .45f*gap || count < 0 && Math.abs(center-base) > .35f*gap
                    || count == 0 && (center-previous < 1.15f*gap || center-previous > 1.67f*gap)
                    || count > 0 && (center-previous < .7f*gap || center-previous > 1.23f*gap)) return step;
            previous = Math.round(center);
            count++;
            first = -1;
        }
        int offset = y - previous;
        if (first >= 0 || count < 1 || offset < -.2f*gap || offset > .77f*gap
                || offset > .24f*gap && offset < .34f*gap) return step;
        int observed = -2*count - (offset > .3f*gap ? 1 : 0);
        return observed == step + 1 ? observed : step;
    }

    // In compressed interline printing the ledger gaps may be much
    // narrower than the staff gap. Count dark, symbol-labelled rules,
    // including a rule passing through an oval only when its wings survive.
    static int compressedBassStep(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            Component head, Staff staff, int step) {
        float g = staff.pitchGap;
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        int stack = ledgerStack(labels, gray, raw, w, h, head, staff, step);
        if (stack != step) return stack;
        if (g < 22) return expandedBassStep(labels, gray, raw, w, h, head, staff, step);
        float distance = y - staff.pitchBottom;
        if (staff.count != 2 || staff.index != 1 || g < 22 || g > 40 || step > -2 || step < -10
                || distance < g || distance > 4.2f*g || head.area() < .35f*g*g || head.area() > g*g
                || head.maxX()-head.minX() > g*1.1f || x < g || x+g >= w || y+g >= h || staff.pitchBottom < g
                || !sameRaster(gray, labels) || !sameRaster(gray, raw)) return step;
        int r = Math.round(.58f*g), count = 0, last = 0;
        int first = Math.round(staff.pitchBottom + g*.36f);
        for (int v = first; v <= y + g*.15f; v++) {
            int dark = 0, symbolic = 0;
            for (int u = x-r; u <= x+r; u++) {
                int p = v*w+u;
                if ((raw[p]&255) >= 155 || (gray[p]&255) >= 155) continue;
                dark++;
                if (labels[p] == OmrMeasurePostProcessor.SYMBOL) symbolic++;
            }
            if (symbolic < g*.24f || dark < g*.87f || Math.abs(v-y) < .24f*g && dark < r*1.9f) continue;
            if (last > 0 && v-last < .47f*g) continue;
            if (last > 0 && v-last > 1.12f*g || last == 0 && v-staff.pitchBottom > g*1.18f) return step;
            count++;
            last = v;
        }
        if (count == 0 || y-last > g*.85f || last-staff.pitchBottom > count*g*.96f) return step;
        int observed = -2*count - (y-last > .31f*g ? 1 : 0);
        return Math.abs(observed-step) <= 2 ? observed : step;
    }

    // A first ledger may be printed farther from the staff than the rule spacing.
    // Search at the head itself, but only accept a short stroke through its centre
    // with matching left and right flanks on both raster planes.
    // A heavy shaft can pull the semantic center of a hollow oval off its
    // ledger. Locate the short rule on both images without moving the head.
    private static float hollowLedgerAxis(byte[] gray, byte[] raw, int width, int height,
            Component head, float gap) {
        if (gap < 10 || gap > 28 || gray == raw || !sameRaster(gray, raw)
                || head.minX() < gap || head.maxX() + gap >= width
                || head.minY() < gap || head.maxY() + gap >= height
                || head.maxX() - head.minX() + 1 < gap || head.maxX() - head.minX() + 1 > gap * 1.7f
                || head.maxY() - head.minY() + 1 < gap * .8f || head.maxY() - head.minY() + 1 > gap * 1.4f)
            return Float.NaN;
        float a = printedLedgerLine(gray, width, height, head, head.centerY(), gap, true);
        if (!Float.isFinite(a) || Math.abs(a - head.centerY()) > .20f * gap
                || !shortLedgerRule(gray, width, Math.round(a), head, gap)) return Float.NaN;
        float b = printedLedgerLine(raw, width, height, head, head.centerY(), gap, true);
        return Math.abs(a - b) <= .06f * gap && shortLedgerRule(raw, width, Math.round(b), head, gap)
                ? (a + b) * .5f : Float.NaN;
    }

    private static boolean secondLedgerAxis(byte[] gray, byte[] raw, int width, int height,
            Component head, float bottom, float gap) {
        float line = hollowLedgerAxis(gray, raw, width, height, head, gap);
        if (!Float.isFinite(line) || Math.abs(line - bottom - 2 * gap) > .22f * gap) return false;
        float a = printedLedgerLine(gray, width, height, head, bottom + gap, gap, true);
        float b = printedLedgerLine(raw, width, height, head, bottom + gap, gap, true);
        return Math.abs(a - b) <= .06f * gap && Math.abs(line - a - gap) <= .16f * gap
                && a < head.minY() && shortLedgerRule(gray, width, Math.round(a), head, gap)
                && shortLedgerRule(raw, width, Math.round(b), head, gap);
    }

    static Component lineDotAnchor(Component anchor, Component head, int step,
            byte[] gray, byte[] raw, int width, int height, float gap) {
        if (anchor != head || step != 10 && step != -2 && step != -4) return anchor;
        float line = hollowLedgerAxis(gray, raw, width, height, head, gap);
        if (!(Math.abs(line - head.centerY()) >= .06f * gap)) return anchor;
        return new Component(head.area(), head.minX(), head.maxX(), head.minY(), head.maxY(), head.centerX(), line);
    }

    // A compressed first ledger can sit less than a space from the bottom rule.
    // The printed ledger must span both sides above a filled head in both views.
    static boolean compressedFirstSpace(byte[] ink, int w, int h, float x, float y, float bottom, float gap) {
        int cx = Math.round(x), cy = Math.round(y), span = Math.round(.57f * gap);
        if (!(gap >= 10 && gap <= 28 && y - bottom >= 1.12f * gap && y - bottom <= 1.3f * gap)
                || x < 2 * gap || x + 2 * gap >= w || bottom < gap || y + gap >= h) return false;
        float floor = ledgerLineInStaffFrame(ink, w, h, x, cx-span, cx+span, bottom, gap, false, 170, 0);
        if (!(Math.abs(floor-bottom) < .15f * gap)
                || !FlagRootStaffRule.matches(ink, w, h, Math.round(floor), cx, gap, 180)) return false;
        float line = ledgerLineInStaffFrame(ink, w, h, x, cx-span, cx+span, y-.5f*gap, gap, true, 170, 0);
        if (!(line-floor >= .64f*gap && line-floor <= .88f*gap
                && y-line >= .38f*gap && y-line <= .62f*gap)) return false;
        int radius = Math.round(.18f*gap), wing = Math.round(.77f*gap);
        for (int sign : new int[]{-1, 1}) {
            for (int i = -radius; i <= radius; i++) {
                if ((ink[(cy+i)*w+cx+sign*radius]&255) > 155
                        || (ink[(cy+i)*w+cx+sign*wing]&255) < 155) return false;
            }
            if ((ink[Math.round(line)*w+cx+sign*wing]&255) > 150) return false;
        }
        return true;
    }

    // A tilted stem can place the short rails slightly off the head axis.
    // Require the entire stack and staff on one common axis in both planes.
    private static boolean offsetThirdLedger(byte[] gray, byte[] raw, int w, int h, int x, int y, float gap) {
        float inner = .92f * gap;
        for (int side = -1; side <= 1; side += 2) {
            int axis = x + side * Math.round(.12f * gap);
            if (spreadUpperLedgers(gray, w, h, axis, y, inner, 15)
                    && spreadUpperLedgers(raw, w, h, axis, y, inner, 15)) return true;
        }
        return false;
    }

    // The slur cap above a filled third can pull its upper centroid toward
    // the next line. Require both spaces to contain a broad uninterrupted
    // core, with a separate rising stroke and no matching left shoulder.
    static boolean slurredSpaceThird(byte[] ink, int w, int h, int x, int rule, float gap) {
        if (ink == null || ink.length != (long) w * h || !(gap >= 10 && gap <= 28)
                || x < 2 * gap || x >= w - 2 * gap || rule < gap || rule >= h - 2 * gap) return false;
        int core = Math.round(.32f * gap);
        for (int row = rule + Math.round(.32f * gap); row <= rule + 1.72f * gap; row++) {
            int dark = 0;
            for (int dx = -core; dx <= core; dx++)
                if ((ink[row * w + x + dx] & 255) < 115) dark++;
            if (dark < .75f * (2 * core + 1)) return false;
        }
        int rise = 0, clear = 0;
        int left = Math.round(.77f * gap), right = Math.round(1.38f * gap);
        for (int dx = left; dx <= right; dx++) {
            int dark = 0;
            for (int dy = Math.round(.34f * gap); dy <= .75f * gap; dy++) {
                int row = (rule - dy) * w + x;
                if ((ink[row - dx] & 255) < 115) return false;
                if ((ink[row + dx] & 255) < 115) dark++;
            }
            if (dark >= .14f * gap && dark <= .4f * gap) rise++;
            if ((ink[(rule - Math.round(.27f * gap)) * w + x + dx] & 255) >= 115) clear++;
        }
        return rise >= .75f * (right - left + 1) && clear >= .75f * (right - left + 1);
    }

    // A middle part can have extra clearance to its first ledger. Use the
    // observed staff edge and the short line, not a second extrapolated line.
    private static float expandedFirstLedger(byte[] ink, int width, int height,
            Component head, float bottom, float gap, boolean space) {
        if (!FilledSparseBeamHead.completeInterior(ink, width, height, head.centerX(), head.centerY(), gap))
            return Float.NaN;
        float centered = printedLedgerLine(ink, width, height, head, head.centerY(), gap, false);
        if (space && Float.isFinite(centered)) return Float.NaN;
        float row = space ? printedLedgerLine(ink, width, height, head, head.centerY() - .6f*gap, gap, false)
                          : centered;
        if (!Float.isFinite(row) || !shortLedgerRule(ink, width, Math.round(row), head, gap))
            return Float.NaN;
        float distance = (head.centerY() - row) / gap;
        if (space ? distance < .48f || distance > .76f : Math.abs(distance) > .12f) return Float.NaN;
        int x = Math.round(head.centerX()), inset = Math.round(.33f * gap);
        float edge = ledgerLineInStaffFrame(ink, width, height, head.centerX(), x - inset, x + inset,
                bottom, gap, false, 180, 0);
        float depth = (row - edge) / gap;
        return depth >= 1.12f && depth <= 1.48f ? row : Float.NaN;
    }

    // A small spacing error compounds far beyond the staff. Require the short rule
    // through the head and every intervening ledger back to the top staff line.
    static boolean distantUpperLine(byte[] plane, int width, int height, float x, float y,
            float bottom, float gap, int step) {
        int count = (step + 1 - 8) / 2;
        float spacing = (bottom - 4 * gap - y) / count;
        if (spacing < gap * .91f || spacing >= gap * .985f) return false;
        int cx = Math.round(x), cy = Math.round(y), reach = Math.round(gap * .75f);
        int limit = Math.round(gap * 1.2f), flank = Math.round(gap * .36f);
        if (cx < limit || cx + limit >= width || cy < gap || bottom >= height) return false;
        int band = Math.round(gap * .16f);
        boolean found = false;
        for (int row = cy - band; row <= cy + band; row++) {
            int mid = row * width + cx;
            if ((plane[mid - limit] & 255) < 180 || (plane[mid + limit] & 255) < 180) continue;
            if ((plane[mid - reach - flank * width] & 255) < 180
                    || (plane[mid + reach + flank * width] & 255) < 180) continue;
            int col = mid - reach;
            while (col <= mid + reach && (plane[col] & 255) < 180) col++;
            if (col > mid + reach) {
                found = true;
                break;
            }
        }
        if (!found) return false;
        int half = Math.round(gap * .55f);
        float previous = y;
        for (int i = 1; i < count; i++) {
            float line = ledgerLineInStaffFrame(plane, width, height, x, cx - half, cx + half,
                    y + spacing * i, gap, true, 180, 0);
            if (!Float.isFinite(line) || Math.abs(line - previous - spacing) > gap * .16f) return false;
            previous = line;
        }
        return true;
    }

    static int staffLedgerStep(Staff staff, byte[] gray, byte[] raw, int width, int height,
            Component head, float bottom, float gap) {
        int step = PrintedPitchSteps.printedPitchStep(gray, raw, width, height, head, bottom, gap);
        if ((step == -8 || step == 15) && staff.count == 2 && staff.index == 1) {
            int measured = LedgerSpaceRails.expandedThirdStep(gray, raw, width, height,
                    Math.round(head.centerX()), Math.round(head.centerY()), bottom, gap, step);
            if (measured != step) return measured;
        }
        if (step >= 17 && step <= 29 && (step & 1) != 0 && gap >= 10 && gap <= 26
                && staff.count == 1 && gray != raw && sameRaster(gray, raw)
                && (bottom - head.centerY()) * 2 / gap >= step + .15f
                && (bottom - head.centerY()) * 2 / gap < step + .5f
                && distantUpperLine(gray, width, height, head.centerX(), head.centerY(), bottom, gap, step)
                && distantUpperLine(raw, width, height, head.centerX(), head.centerY(), bottom, gap, step))
            return step + 1;
        if ((step == -3 || step == -4) && staff.index > 0 && staff.index + 1 < staff.count
                && gap >= 12 && gap <= 26 && gray != raw && sameRaster(gray, raw)
                && head.centerY() - bottom >= gap * 1.2f && head.centerY() - bottom <= gap * 2.15f
                && head.maxX() - head.minX() + 1 <= gap * 1.7f && head.maxY() - head.minY() + 1 <= gap * 1.45f) {
            float row = expandedFirstLedger(gray, width, height, head, bottom, gap, step == -4);
            if (Float.isFinite(row) && Math.abs(row - expandedFirstLedger(
                    raw, width, height, head, bottom, gap, step == -4)) <= gap * .12f) return step + 1;
        }
        if (step >= 4 && step <= 8 && (step & 1) == 0 && raw != gray
                && head.maxY() - head.minY() + 1 >= 1.12f * gap && head.maxY() - head.minY() + 1 <= 1.45f * gap
                && head.maxX() - head.minX() + 1 >= gap && head.maxX() - head.minX() + 1 <= 1.55f * gap) {
            float rule = bottom - .5f * step * gap;
            int x = Math.round(head.centerX());
            if (head.centerY() - rule >= .18f * gap && head.centerY() - rule <= .29f * gap
                    && slurredSpaceThird(gray, width, height, x, Math.round(rule), gap)
                    && slurredSpaceThird(raw, width, height, x, Math.round(rule), gap)) return step - 1;
        }
        if (step == -2 && staff.count == 1 && raw != gray && sameRaster(gray, raw)
                && compressedFirstSpace(gray, width, height, head.centerX(), head.centerY(), bottom, gap)
                && compressedFirstSpace(raw, width, height, head.centerX(), head.centerY(), bottom, gap)) return -3;
        if (step == 12 && staff.count == 2 && staff.index == 1 && raw != gray && sameRaster(raw, gray)
                && spreadUpperLedgers(gray, width, height, Math.round(head.centerX()), Math.round(head.centerY()), gap, step)
                && spreadUpperLedgers(raw, width, height, Math.round(head.centerX()), Math.round(head.centerY()), gap, step))
            return 11;
        if (staff.count == 1 && (step >= 11 && step <= 13 || step == 15) && raw != gray && sameRaster(gray, raw)
                && (step == 15 ? Math.abs((bottom - head.centerY()) * 2 / gap - step) <= .64f
                        : Math.abs((bottom - head.centerY()) * 2 / gap - step + .45f) <= .44f)
                && spreadUpperLedgers(gray, width, height, Math.round(head.centerX()), Math.round(head.centerY()), gap, step)
                && spreadUpperLedgers(raw, width, height, Math.round(head.centerX()), Math.round(head.centerY()), gap, step))
            return step - 1;
        if (step == 15 && staff.count == 1 && raw != gray && sameRaster(gray, raw)
                && Math.abs((bottom - head.centerY()) * 2 / gap - 14.75f) <= .25f
                && offsetThirdLedger(gray, raw, width, height, Math.round(head.centerX()), Math.round(head.centerY()), gap))
            return 14;
        if ((step == 11 || step == 12) && StaffHeadAssignment.curvedPairAt(staff, head.centerX())
                && raw != gray && sameRaster(raw, gray)) {
            int proof = firstShortRail(staff, gray, width, height, head, gap);
            if (proof == step - 1 && proof == firstShortRail(staff, raw, width, height, head, gap)) return proof;
        }
        if (step == -5 && secondLedgerAxis(gray, raw, width, height, head, bottom, gap)) return -4;
        if (step == -8 && raw != gray && (head.centerY() - bottom) <= 3.95f * gap
                && head.maxX() - head.minX() + 1 <= 1.65f * gap && head.maxY() - head.minY() + 1 <= 1.5f * gap
                && LedgerSpaceRails.belowThree(gray, width, height, Math.round(head.centerX()), Math.round(head.centerY()), gap)
                && LedgerSpaceRails.belowThree(raw, width, height, Math.round(head.centerX()), Math.round(head.centerY()), gap))
            return -7;
        if ((step != -3 && step != -1) || raw == null || gray == null || raw == gray || raw.length != gray.length
                || gap < 8 || gap > 32 || Math.abs((head.centerY() - bottom) / gap - 1) > .385f
                || head.maxX() - head.minX() + 1 > 1.65f * gap || head.maxY() - head.minY() + 1 > 1.4f * gap)
            return step;
        float slope = staff.pitchSlope;
        if (staff.pitchTrack != null && staff.pitchTrack.verifiedAt(head.centerX())) {
            float reach = 2 * gap;
            float a = staff.pitchTrack.at(head.centerX() - reach)[0];
            float b = staff.pitchTrack.at(head.centerX() + reach)[0];
            slope = (b - a) / (2 * reach);
        }
        if (!Float.isFinite(slope) || Math.abs(slope) > .2f) return step;
        for (int offset : new int[] {0, -1, 1}) {
            float tilt = slope + offset * StaffLocalRules.CURVED_TILT_STEP;
            float a = LedgerLineEvidence.ledgerLineInStaffFrame(gray, width, height, head.centerX(), head.minX(), head.maxX(),
                    head.centerY(), gap, true, 180, tilt, true);
            if (!Float.isFinite(a) || Math.abs(a - head.centerY()) > gap * .12f) continue;
            float b = LedgerLineEvidence.ledgerLineInStaffFrame(raw, width, height, head.centerX(), head.minX(), head.maxX(),
                    head.centerY(), gap, true, 180, tilt, true);
            // On the staff side of this boundary, require the printed staff edge
            // to place the short rail a full space below it in both rasters.
            if (step == -1) {
                float edge = ledgerLineInStaffFrame(gray, width, height, head.centerX(), head.minX(),
                        head.maxX(), bottom, gap, false, 180, tilt);
                float source = ledgerLineInStaffFrame(raw, width, height, head.centerX(), head.minX(),
                        head.maxX(), bottom, gap, false, 210, tilt);
                if (!Float.isFinite(edge) || !Float.isFinite(source) || Math.abs(edge-source) > .1f*gap
                        || Math.abs(a-edge-gap) > .12f*gap || Math.abs(b-source-gap) > .12f*gap) continue;
            }
            if (Float.isFinite(b) && Math.abs(b - head.centerY()) <= gap * .12f
                    && Math.abs(a - b) <= gap * .1f
                    && ledgerWings(gray, width, height, head, gap, tilt, a, 160)
                    && ledgerWings(raw, width, height, head, gap, tilt, b, step == -1 ? 180 : 160)) return -2;
        }
        return step;
    }

    private static boolean ledgerWings(byte[] plane, int width, int height, Component head,
            float gap, float tilt, float line, int threshold) {
        int x = Math.round(head.centerX()), reach = Math.round(.9f * gap);
        int margin = Math.round(1.7f * gap);
        if (x < margin || x + margin >= width || line < margin || line + margin >= height)
            return false;
        int continuing = 0;
        for (int direction : new int[] {-1, 1}) {
            int upper = 0;
            for (int distance = Math.round(.53f * gap); distance <= reach; distance++) {
                int column = x + direction * distance;
                int y = Math.round(line + direction * distance * tilt);
                int radius = Math.max(1, Math.round(.085f * gap));
                int darkest = 255;
                for (int i = -radius; i <= radius; i++)
                    darkest = Math.min(darkest, plane[(y + i) * width + column] & 255);
                if (darkest >= threshold) return false;
                if (distance < Math.round(.7f * gap)) continue;
                int peak = 0;
                for (int i = radius + 1; i <= Math.round(.52f * gap); i++) {
                    int ink = plane[(y - i) * width + column] & 255;
                    if (peak > ink + 25) {
                        upper++;
                        break;
                    }
                    peak = Math.max(peak, ink);
                }
            }
            if (upper >= Math.round(.12f * gap)) return false;
            // A shallow slur can pass through the centre then bend beyond the
            // ledger ends. Check both outside strips for a continuing stroke.
            int through = 0;
            for (int distance = Math.round(1.2f * gap); distance <= Math.round(1.55f * gap); distance++) {
                int column = x + direction * distance;
                int y = Math.round(line + direction * distance * tilt);
                int radius = Math.round(.58f * gap);
                int flank = Math.round(.25f * gap);
                for (int i = -radius; i <= radius; i++) {
                    int index = (y + i) * width + column;
                    int ink = plane[index] & 255;
                    if (ink < 165 && (plane[index - flank * width] & 255) > ink + 20
                            && (plane[index + flank * width] & 255) > ink + 20) {
                        through++;
                        break;
                    }
                }
            }
            if (through >= Math.round(.24f * gap)) continuing++;
        }
        return continuing < 2;
    }

    /** Even one faint wing reaching the oval preserves the nominal ledger. */
    static boolean hasOuterLowerLedgerWing(
            byte[] gray, byte[] other, int width, int height, Component head, float gap) {
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        int reach = Math.round(gap * 1.15f), start = Math.round(gap * .67f);
        int radius = Math.round(gap * .22f), flank = Math.round(gap * .30f);
        int attachmentLimit = start + Math.round(gap * .15f);
        int inner = Math.round(gap * .53f);
        if (x - reach < 0 || x + reach >= width || y - radius - flank < 0 || y + radius + flank >= height)
            return true;
        int threshold = Math.max(200, UpperLedgerEvidence.ledgerInkLimits(gray, width, height, head, gap)[0]);
        int minimum = Math.max(2, Math.round(gap * .14f));
        for (int row = y - radius; row <= y + radius; row++) {
            for (int side = -1; side <= 1; side += 2) {
                int run = 0;
                for (int offset = start; offset <= reach; offset++) {
                    if (offset > attachmentLimit && run == 0) break;
                    int column = x + side * offset;
                    int ink = gray[row * width + column] & 255;
                    if (ink < threshold
                            && (gray[(row - flank) * width + column] & 255) > ink + 20
                            && (gray[(row + flank) * width + column] & 255) > ink + 20) {
                        if (++run >= minimum) {
                            int wingStart = offset - run + 1;
                            boolean separated = false;
                            for (int d = inner; d < wingStart; d++) {
                                int between = x + side * d;
                                if (paperBetweenLedgerAndHead(gray, width, between, row, flank)
                                        && paperBetweenLedgerAndHead(other, width, between, row, flank)) {
                                    separated = true;
                                    break;
                                }
                            }
                            if (!separated) return true;
                        }
                    } else run = 0;
                }
            }
        }
        return false;
    }

    /** Only shared paper can separate a faint projection from a filled oval. */
    private static boolean paperBetweenLedgerAndHead(byte[] ink, int width, int x, int y, int flank) {
        int paper = Math.min(ink[(y - flank) * width + x] & 255, ink[(y + flank) * width + x] & 255);
        int threshold = Math.max(173, paper - 8);
        for (int row = y - 1; row <= y + 1; row++)
            if ((ink[row * width + x] & 255) < threshold) return false;
        return true;
    }
}
