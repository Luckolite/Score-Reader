// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.EnsembleKeySignatures.headerPrintedFrame;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.SignatureCancellationInk.fullStaffRule;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;

final class BassClefHeaders {
    private BassClefHeaders() {}

    /** Both F-clef dots can be labeled as a stemless chord. Require the complete clef on each exposure. */
    static void removeBassClefDots(List<Component> heads, List<Staff> staffs, List<MeasureRegion> measures,
            byte[] gray, byte[] raw, int width, int height) {
        if (heads.size() < 2 || measures.isEmpty() || gray == raw || !sameRaster(gray, raw)
                || gray.length != (long) width * height) return;
        float start = measures.get(0).left() * width;
        for (int i = heads.size() - 1; i >= 0; i--) {
            Component upper = heads.get(i);
            if (upper.centerX() > start + 2 * 36 || upper.maxX() - upper.minX() >= 24) continue;
            Staff staff = StaffHeadAssignment.nearestHeadStaff(staffs, upper.centerY());
            if (staff == null) continue;
            float gap = staff.pitchGap;
            float top = staff.pitchBottom + staff.pitchSlope * (upper.centerX() - width * .5f) - 4 * gap;
            if (gap < 9 || gap > 36 || upper.centerX() > start + 2 * gap
                    || !clefDot(upper, top + .5f * gap, gap)) continue;
            for (int j = heads.size() - 1; j >= 0; j--) {
                Component lower = heads.get(j);
                if (Math.abs(lower.centerX() - upper.centerX()) > .16f * gap
                        || !clefDot(lower, top + 1.5f * gap, gap)) continue;
                float x = (upper.centerX() + lower.centerX()) * .5f;
                if (!OpeningBassInk.joinedCurl(gray, width, height, x, top, gap)
                        || !OpeningBassInk.joinedCurl(raw, width, height, x, top, gap)) continue;
                heads.remove(Math.max(i, j));
                heads.remove(Math.min(i, j));
                if (j < i) i--;
                break;
            }
        }
    }

    private static boolean clefDot(Component c, float y, float gap) {
        int w = c.maxX() - c.minX() + 1, h = c.maxY() - c.minY() + 1;
        return Math.abs(c.centerY() - y) <= gap * .15f && w >= gap * .22f && h >= gap * .22f
                && w <= gap * .66f && h <= gap * .66f && c.area() >= .38f * w * h;
    }

    static boolean bassClefBulbHead(byte[] labels, byte[] gray, byte[] source, int width, int height,
            Component head, List<Staff> staffs, List<Component> glyphs) {
        if (gray == null || source == null || gray == source || source.length != gray.length) return false;
        Staff nearest = StaffHeadAssignment.nearestHeadStaff(staffs, head.centerY());
        if (nearest == null || nearest.count != 1) return false;
        float gap = nearest.gap;
        int headWidth = head.maxX() - head.minX() + 1, headHeight = head.maxY() - head.minY() + 1;
        if (gap < 9 || gap > 32 || headWidth < gap * .50f || headWidth > gap * 1.05f
                || headHeight > gap * .87f || head.area() > gap * gap * .60f) return false;
        for (var glyph : glyphs) {
            float start = glyph.minX() - head.centerX(), end = glyph.maxX() - head.centerX();
            if (start < -gap * .65f || start > gap * .62f || end < gap || end > gap * 1.95f
                    || glyph.minY() > head.minY() - gap * .37f || glyph.minY() < head.minY() - gap * 1.65f
                    || glyph.maxY() < head.maxY() + gap * 1.0f || glyph.maxY() > head.maxY() + gap * 2.65f
                    || glyph.maxY() - glyph.minY() > gap * 3.7f) continue;
            float probe = glyph.maxX() + gap * 1.6f;
            float hint = glyph.minY() + 4 * gap;
            float[] frame = PrintedDirectionStaff.printedRules(gray, width, height, probe, hint, gap);
            float[] original = PrintedDirectionStaff.printedRules(source, width, height, probe, hint, gap);
            // A repeated clef can occupy the entire left end of the staff.
            // Move the sampling window past the glyph only when neither
            // exposure produced a fit. Never overrule conflicting lines.
            if (frame == null && original == null) {
                float inside = glyph.maxX() + 4 * gap;
                frame = PrintedDirectionStaff.printedRules(gray, width, height, inside, hint, gap);
                original = PrintedDirectionStaff.printedRules(source, width, height, inside, hint, gap);
            }
            if (frame == null || original == null || Math.abs(frame[0] - original[0]) > gap * .16f
                    || Math.abs(frame[1] - original[1]) > gap * .12f) continue;
            float top = frame[0] - 4 * frame[1];
            float bulbLine = (head.centerY() - top) / frame[1];
            if (bulbLine < .75f || bulbLine > 1.35f) continue;
            var staff = new Staff(top, frame[0], frame[1]);
            var body = new Component(glyph.area() + head.area(), Math.min(glyph.minX(), head.minX()), glyph.maxX(),
                    glyph.minY(), glyph.maxY(), glyph.centerX(), glyph.centerY());
            var box = new OpeningTrebleInk.Box(head.minX(), head.minY(), head.maxX(), head.maxY());
            for (int darkness : new int[] {130, 115, 145}) {
                if (rawBassClef(body, gray, width, height, staff, true, darkness)
                        && rawBassClef(body, source, width, height, staff, true, darkness)
                        && OpeningBassInk.linkedBulb(labels, gray, width, height, box, glyph.maxX(), gap, darkness)
                        && OpeningBassInk.linkedBulb(labels, source, width, height, box, glyph.maxX(), gap, darkness))
                    return true;
            }
        }
        return false;
    }

    static boolean sharpSlot(float last, float x, float dy, float gap) {
        return Math.abs(dy) <= .45f * gap && (last < 0 || x - last >= gap * .7f && x - last <= gap * 1.45f);
    }

    static int pairedLeftOpeningSharps(byte[] gray, byte[] source, int width, int height,
            MeasureRegion opening, List<Staff> staffs, List<AccidentalCandidate> candidates,
            boolean partialOpeningSharpVotes) {
        if (gray == null || source == null || staffs.size() < 2
                || (!partialOpeningSharpVotes && staffs.size() != 2)) return 0;
        Staff upper = staffs.get(0), lower = staffs.get(1);
        if (upper.count != 2 || lower.count != 2 || upper.index != 0 || lower.index != 1
                || (upper.top + upper.bottom) * .5f < opening.top() * height
                || (lower.top + lower.bottom) * .5f > opening.bottom() * height) return 0;
        float gap = Math.min(upper.gap, lower.gap);
        if (gap < 8 || gap > 32 || Math.abs(upper.gap - lower.gap) > gap * .15f) return 0;
        if (partialOpeningSharpVotes) {
            // A cropped continuation can already have valid printed pitch tracks.
            if (gray != source) {
                int nativeFrame = pairedLeftOpeningSharps(
                        gray, source, width, height, opening, upper, lower, candidates, true, false);
                if (nativeFrame > 0) return nativeFrame;
            }
            // Compare the margin symbols with the physical rule bands. The note
            // pitch track can be displaced where it extrapolates into the header.
            upper = new Staff(upper.top, upper.bottom, upper.gap);
            lower = new Staff(lower.top, lower.bottom, lower.gap);
        }
        return pairedLeftOpeningSharps(gray, source, width, height, opening, upper, lower,
                candidates, partialOpeningSharpVotes, partialOpeningSharpVotes);
    }

    private static int pairedLeftOpeningSharps(byte[] gray, byte[] source, int width, int height,
            MeasureRegion opening, Staff upper, Staff lower, List<AccidentalCandidate> candidates,
            boolean allowUnprintedMeter, boolean refitted) {
        float gap = Math.min(upper.gap, lower.gap);
        Component treble = null, bass = null;
        for (var candidate : candidates) {
            var body = candidate.component();
            if (body.maxX() >= opening.left() * width || body.maxX() > width * .20f
                    || candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY) continue;
            if (EnsembleKeySignatures.completeHeaderTreble(body, upper) && (treble == null || body.minX() < treble.minX()))
                treble = body;
            var frame = headerPrintedFrame(lower, body.centerX());
            if (Math.abs(body.minY() - frame.top) < gap * .65f
                    && (bass == null || body.minX() < bass.minX())
                    && (pairedOpeningBassBody(gray, width, height, body, frame, refitted)
                            && (source == gray || pairedOpeningBassBody(
                                    source, width, height, body, frame, refitted))))
                bass = body;
        }
        if (treble == null || bass == null || Math.abs(treble.minX() - bass.minX()) > gap * .6f)
            return 0;
        int[] trebleSteps = {8, 5, 9, 6, 3, 7, 4}, bassSteps = {6, 3, 7, 4, 1, 5, 2};
        int upperX = treble.maxX(), lowerX = bass.maxX();
        float offset = 0;
        for (int i = 0; i < trebleSteps.length; i++) {
            float lead = i == 0 ? (refitted ? .55f : .25f) : .65f;
            int a = openingSharpCenter(gray, source, width, height, upper, trebleSteps[i],
                    upperX + gap * lead, upperX + gap * 1.38f);
            if (i == 0 && a < 0) return 0;
            float lowerExpected = a < 0 ? lowerX + gap : a + offset;
            int b = openingSharpCenter(gray, source, width, height, lower, bassSteps[i],
                    i == 0 ? Math.max(bass.maxX() + gap * .25f, a - gap * .55f)
                            : Math.max(lowerX + gap * .65f, lowerExpected - gap * .33f),
                    i == 0 ? a + gap * .55f
                            : Math.min(lowerX + gap * 1.38f, lowerExpected + gap * .33f));
            if (a < 0 || b < 0) {
                // An extra sharp on either lane is ambiguous; do not accept a partial run.
                if (i < 3 || a >= 0 || b >= 0) return 0;
                if (allowUnprintedMeter) {
                    // A continuation page need not reprint its meter. Require four complete
                    // pairs followed by clear room for the playable rectangle on both staves.
                    float boundary = opening.left() * width;
                    return i == 4 && boundary - Math.max(upperX, lowerX) >= gap * .95f
                            && boundary - Math.min(upperX, lowerX) <= gap * 1.75f ? i : 0;
                }
                return pairedMeterAfterSharps(gray, source, width, height, upper, lower,
                        upperX, lowerX) ? i : 0;
            }
            if (i == 0) offset = b - a;
            upperX = a;
            lowerX = b;
        }
        return !allowUnprintedMeter
                && pairedMeterAfterSharps(gray, source, width, height, upper, lower, upperX, lowerX)
                ? trebleSteps.length : 0;
    }

    private static boolean pairedOpeningBassBody(
            byte[] gray, int width, int height, Component body, Staff frame, boolean allowDarkCore) {
        return rawBassClef(body, gray, width, height, frame, true)
                // In a mottled scan, isolate the darker printed dots and curl from the paper grain.
                || allowDarkCore && rawBassClef(body, gray, width, height, frame, true, 110);
    }

    static int openingSharpCenter(byte[] gray, byte[] source, int width, int height,
            Staff staff, int step, float left, float right) {
        int first = -1, last = -1;
        for (int x = Math.round(left); x <= Math.round(right); x++) {
            Staff frame = headerPrintedFrame(staff, x);
            float gap = frame.gap;
            int y = Math.round(frame.bottom - step * gap * .5f);
            int radius = Math.round(gap * .53f);
            int top = y - Math.round(gap * 1.25f), bottom = y + Math.round(gap * 1.15f);
            if (x - radius < 0 || x + radius >= width || top < 0 || bottom >= height) continue;
            var owner = WrittenAccidentalSelection.accidentalReferenceHead(x, y, gap);
            if (!DoubleSharpEvidence.rawSharpInBounds(gray, width, height, owner, gap, x - radius, x + radius,
                            top, bottom, false)
                    || source != gray && !DoubleSharpEvidence.rawSharpInBounds(source, width, height, owner, gap,
                            x - radius, x + radius, top, bottom, false)) continue;
            if (first < 0) first = x;
            last = x;
        }
        return first >= 0 && last - first <= staff.gap * .70f ? (first + last + 1) / 2 : -1;
    }

    // Staff removal can classify a filled head between two rules as a symbol.
    // A neighboring complete chord supplies the interval, never the ink itself.
    // A short false head can sit at the crossing of a shaft and ledger.
    // Keep the two full heads and check that the intervening candidate
    // contains a stripe of paper where an oval would be solid.
    private static void removeLedgerCrossings(List<DetectedNote> notes, byte[] gray, byte[] raw, int w, int h) {
        for (int i = notes.size()-1; i >= 0; i--) {
            var n = notes.get(i);
            float g = n.staffGap();
            int x = Math.round(n.head().centerX()), y = Math.round(n.head().centerY());
            if (n.event().staffIndex() != 1 || n.event().staffCount() != 2 || !(g >= 12 && g <= 22)
                    || n.event().staffStep() > -1 || n.head().area() > .38f*g*g
                    || n.head().maxY()-n.head().minY() > .7f*g || x < g || x+g >= w || y < g || y+g >= h)
                continue;
            boolean upper = false, lower = false;
            for (var p : notes) {
                if (p == n || p.event().measureIndex() != n.event().measureIndex() || p.event().staffIndex() != 1
                        || p.head().area() < .5f*g*g || Math.abs(p.head().centerX()-x) > .24f*g) continue;
                upper |= p.head().centerY() < y - .7f*g && p.head().centerY() > y - 1.3f*g;
                lower |= p.head().centerY() > y + 1.25f*g && p.head().centerY() < y + 2.4f*g;
            }
            if (!upper || !lower) continue;
            int bands = 0, clear = 0;
            for (int row = y - Math.round(.45f*g); row <= y + .58f*g; row++) {
                int dark = 0, light = 0;
                for (int col = x - Math.round(.6f*g); col <= x + .6f*g; col++) {
                    int p = row*w + col;
                    if ((gray[p]&255) < 160 && (raw[p]&255) < 160) dark++;
                    if (Math.abs(col-x) < .28f*g && (gray[p]&255) > 180 && (raw[p]&255) > 180) light++;
                }
                if (dark >= 1.04f*g) bands |= row < y ? 1 : 2;
                if (Math.abs(row-y) <= .2f*g && light >= .4f*g) clear++;
            }
            if (bands == 3 && clear >= 3) notes.remove(i);
        }
    }

    static void recoverMaskedOctaveBase(List<DetectedNote> detected, byte[] labels,
            byte[] gray, byte[] raw, int width, int height) {
        if (!sameRaster(gray, raw) || gray == raw || labels == null || labels.length != gray.length) return;
        removeLedgerCrossings(detected, gray, raw, width, height);
        var lanes = new HashMap<Integer, List<DetectedNote>>();
        for (var n : detected)
            if (n.event().staffCount() == 2 && n.event().staffIndex() == 0)
                lanes.computeIfAbsent(n.event().measureIndex(), key -> new ArrayList<>()).add(n);
        for (var lane : lanes.values()) {
            if (lane.size() < 5 || lane.size() > 96) continue;
            lane.sort(Comparator.comparingDouble(n -> n.head().centerX()));
            for (var top : lane) {
                var e = top.event();
                float gap = top.staffGap();
                int step = e.staffStep() - 7;
                if (gap < 12 || gap > 28 || step < 1 || step > 7 || step % 2 == 0
                        || e.beamCount() != 1 || e.stemDirection() > 0 || e.augmentationDots() != 0
                        || e.tiedFromPrevious() || e.tupletDivisor() != 1 || e.crossStaffBeam()
                        || e.kind() != ScoreNoteEvent.Kind.PITCHED || e.articulations() != 0
                        || e.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || e.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) continue;
                float x = top.head().centerX(), y = top.head().centerY() + gap * 3.5f;
                if (!maskedSpaceInk(labels, gray, raw, width, height, Math.round(x), Math.round(y), gap))
                    continue;
                int middle = -1;
                boolean occupied = false;
                for (var member : lane) {
                    if (member == top || Math.abs(member.head().centerX() - x) > gap * .65f) continue;
                    int interval = member.event().staffStep() - step;
                    if (middle >= 0 || interval < 2 || interval > 5 || member.event().beamCount() != 1
                            || member.event().stemDirection() > 0) { occupied = true; break; }
                    middle = member.event().staffStep();
                }
                if (occupied || middle < 0) continue;
                for (var peer : lane) {
                    float distance = Math.abs(peer.head().centerX() - x);
                    if (distance < gap * 2 || distance > gap * 8 || peer.event().staffStep() != step
                            || peer.event().beamCount() != 1 || peer.event().stemDirection() > 0) continue;
                    boolean upper = false, inner = false;
                    for (var n : lane) {
                        if (Math.abs(n.head().centerX() - peer.head().centerX()) > gap * .3f
                                || n.event().beamCount() != 1 || n.event().stemDirection() > 0) continue;
                        upper |= n.event().staffStep() == e.staffStep();
                        inner |= n.event().staffStep() == middle;
                    }
                    if (!upper || !inner) continue;
                    int rx = Math.round(gap * .6f), ry = Math.round(gap * .44f);
                    var head = new Component(Math.round(gap * gap * .85f), Math.round(x) - rx,
                            Math.round(x) + rx, Math.round(y) - ry, Math.round(y) + ry, x, y);
                    detected.add(new DetectedNote(FloatingTremoloPairs.floatingNote(e, e, step, y / height, 0), head, gap));
                    break;
                }
            }
        }
    }

    static boolean maskedSpaceInk(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            int x, int y, float gap) {
        int flank = Math.round(.92f * gap), core = Math.round(.37f * gap);
        if (x < flank || x + flank >= width || y < gap || y + gap >= height
                || labels[y * width + x] != OmrMeasurePostProcessor.SYMBOL) return false;
        int radius = Math.round(.21f * gap);
        for (int dy = -radius; dy <= radius; dy++) {
            int center = (y + dy) * width + x;
            if ((gray[center - flank] & 255) < 150 || (gray[center + flank] & 255) < 150
                    || (raw[center - flank] & 255) < 135 || (raw[center + flank] & 255) < 135) return false;
            int symbols = 0;
            for (int dx = -core; dx <= core; dx++) {
                if ((gray[center + dx] & 255) >= 120 || (raw[center + dx] & 255) >= 125) return false;
                if (labels[center + dx] == OmrMeasurePostProcessor.SYMBOL) symbols++;
            }
            if (symbols < core) return false;
        }
        int stem = 0;
        for (int dy = Math.round(.68f * gap); dy <= gap; dy++) {
            int center = (y + dy) * width + x;
            if ((gray[center] & 255) < 175 || (raw[center] & 255) < 155) return false;
            for (int dx = Math.round(.42f * gap); dx <= Math.round(.78f * gap); dx++)
                if (labels[center - dx] == OmrMeasurePostProcessor.STEM_OR_REST
                        && (gray[center - dx] & 255) < 160) { stem++; break; }
        }
        return stem >= gap * .2f;
    }

    // A clipped bar can start inside a stacked meter. Its two digits can
    // merge into a quarter-rest mask, including the middle staff line.
    static boolean pairedMeterOwnsOpeningRest(ScoreRestEvent rest, List<MeasureRegion> bars,
            List<Staff> staffs, byte[] labels, byte[] gray, byte[] raw, int width, int height) {
        if (rest.measureIndex() != 0 || rest.staffCount() != 2 || rest.staffIndex() != 0
                || rest.durationBeats() != 1 || rest.kind() != ScoreRestEvent.Kind.LITERAL
                || rest.positionInMeasure() > .06f || bars.isEmpty() || staffs.size() < 2
                || staffs.get(0).index != 0 || staffs.get(1).index != 1
                || staffs.get(0).count != 2 || staffs.get(1).count != 2
                || !sameRaster(gray, raw) || labels == null || labels.length != gray.length) return false;
        var bar = bars.get(0);
        float x = (bar.left() + rest.positionInMeasure() * (bar.right() - bar.left())) * width;
        Staff upper = headerPrintedFrame(staffs.get(0), x), lower = headerPrintedFrame(staffs.get(1), x);
        float gap = (upper.gap + lower.gap) * .5f;
        if (gap < 10 || gap > 30 || Math.abs(upper.gap - lower.gap) > .15f * gap
                || rest.pageHeight() * height < 3.1f * gap || rest.pageHeight() * height > 4.5f * gap
                || Math.abs(rest.pageY() * height - upper.top - 2 * upper.gap) > .48f * gap
                || lower.top + 2 * lower.gap > bar.bottom() * height) return false;
        int first = Math.round(x - 2.2f * gap), last = Math.round(x - 1.35f * gap);
        for (int sx = first; sx <= last; sx++)
            if (pairedSharpMeterAt(labels, gray, raw, width, height, upper, lower, gap, sx)) return true;
        return false;
    }

    static boolean pairedSharpMeterAt(byte[] labels, byte[] gray, byte[] source, int width, int height,
            Staff upper, Staff lower, float gap, int x) {
        int y = Math.round(upper.top), b = Math.round(lower.top + lower.gap);
        int margin = Math.round(.44f * gap);
        if (x < gap * 1.4f || x + gap * 4 >= width || y < gap * 2 || b + gap * 4 >= height
                || b - y < gap * 5) return false;
        for (int t = y - margin; t <= y + margin; t++) {
            if (!sharpBarInk(labels, gray, source, width, x, t, gap)) continue;
            Staff a = new Staff(t, t + 4 * upper.gap, upper.gap);
            for (int dx = -Math.round(gap * .22f); dx <= Math.round(gap * .22f); dx++) {
                int bottomX = x + dx;
                for (int u = b - margin; u <= b + margin; u++) {
                    if (!sharpBarInk(labels, gray, source, width, bottomX, u, gap)) continue;
                    Staff z = new Staff(u - lower.gap, u + 3 * lower.gap, lower.gap);
                    if (pairedMeterAfterSharps(gray, source, width, height, a, z, x, bottomX)) return true;
                }
            }
        }
        return false;
    }

    // At a system boundary, both crossbars of a bass sharp can be labeled
    // as noteheads. Require the paired clefs and the treble signature above it.
    static boolean pairedSignatureFragment(Component head, MeasureRegion bar,
            List<Staff> staffs, List<Component> clefs, byte[] labels, byte[] gray, byte[] raw,
            int width, int height) {
        if (head.centerX() > bar.left() * width || head.centerX() > width * .22f
                || !sameRaster(gray, raw) || gray == raw) return false;
        for (int i = 1; i < staffs.size(); i++) {
            Staff upper = staffs.get(i - 1), lower = staffs.get(i);
            if (lower.index != 1 || upper.index != 0 || lower.count != 2 || upper.count != 2) continue;
            Staff a = headerPrintedFrame(upper, head.centerX());
            Staff b = headerPrintedFrame(lower, head.centerX());
            float gap = b.gap;
            if (gap < 10 || gap > 30 || Math.abs(a.gap - gap) > gap * .15f
                    || Math.abs(head.centerY() - b.top - gap) > gap * .95f
                    || head.maxY() - head.minY() > gap * 1.2f || head.maxX() - head.minX() > gap * 1.55f
                    || bar.left() * width - head.centerX() > gap * 4) continue;
            for (var clef : clefs) {
                float distance = head.centerX() - clef.maxX();
                if (distance < gap * .65f || distance > gap * 1.85f || !EnsembleKeySignatures.completeHeaderTreble(clef, upper))
                    continue;
                for (var mate : clefs) {
                    if (Math.abs(mate.minX() - clef.minX()) > .55f * gap || mate.maxX() >= head.minX()
                            || Math.abs(mate.minY() - b.top) > .7f * gap
                            || mate.maxY() - mate.minY() < 2.6f * gap || mate.maxY() - mate.minY() > 4.1f * gap
                            || mate.maxX() - mate.minX() < 1.8f * gap || mate.maxX() - mate.minX() > 3.1f * gap)
                        continue;
                    return matchingSharpBars(labels, gray, raw, width, height, a, b, head.centerX());
                }
            }
        }
        return false;
    }

    static boolean matchingSharpBars(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Staff upper, Staff lower, float x) {
        float gap = lower.gap;
        if (x < 2 * gap || x >= width - 2 * gap || upper.top < 2 * gap || lower.bottom >= height)
            return false;
        int radius = Math.round(.42f * gap);
        for (int col = Math.round(x) - radius; col <= Math.round(x) + radius; col++) {
            for (int dy = -radius; dy <= radius; dy++) {
                if (!sharpBarInk(labels, gray, raw, width, col, Math.round(upper.top) + dy, upper.gap))
                    continue;
                for (int offset = -radius; offset <= radius; offset++)
                    if (sharpBarInk(null, gray, raw, width, col,
                            Math.round(lower.top + gap) + offset, gap)) return true;
                break;
            }
        }
        return false;
    }

    static boolean sharpBarInk(byte[] labels, byte[] gray, byte[] raw, int width, int x, int y, float gap) {
        int mask = 0;
        int reach = Math.round(.32f * gap);
        for (int side : new int[]{-1, 1}) {
            int hits = 0, contrast = 0;
            for (int dx = -reach; dx <= reach; dx++) {
                int p = (y + Math.round(side * gap * .5f - dx * .45f)) * width + x + dx;
                if (labels != null && labels[p] == OmrMeasurePostProcessor.CLEF_OR_KEY) mask++;
                int dark = Math.max(gray[p] & 255, raw[p] & 255);
                if (dark < 121) hits++;
                int flank = p + side * Math.round(.47f * gap) * width;
                contrast += Math.min(gray[flank] & 255, raw[flank] & 255) - dark;
            }
            if (hits < (2 * reach + 1) * .8f || contrast < (2 * reach + 1) * 17) return false;
        }
        return labels == null || mask >= reach;
    }

    /** Two matching stacked numeral silhouettes end the signature on both staves. */
    static boolean pairedMeterAfterSharps(byte[] gray, byte[] source, int width, int height,
            Staff upper, Staff lower, int upperSharp, int lowerSharp) {
        Staff a = headerPrintedFrame(upper, upperSharp), b = headerPrintedFrame(lower, lowerSharp);
        if (upperSharp + a.gap * 3 >= width || lowerSharp + b.gap * 3.25f >= width
                || a.top < 0 || b.top < 0 || a.bottom >= height || b.bottom >= height) return false;
        for (int shift = -3; shift <= 3; shift++)
            if (pairedMeterInk(gray, width, a, b, upperSharp, lowerSharp, shift)
                    && (source == gray || pairedMeterInk(source, width, a, b, upperSharp,
                            lowerSharp, shift))) return true;
        return false;
    }

    private static boolean pairedMeterInk(byte[] gray, int width, Staff upper, Staff lower,
            int upperSharp, int lowerSharp, int shift) {
        final int samplesPerGap = 12;
        for (int digit = 0; digit < 2; digit++) {
            int shared = 0, ink = 0;
            for (int row = 0; row < samplesPerGap * 2; row++) {
                int fromRule = row % samplesPerGap;
                if (fromRule <= 2 || fromRule >= samplesPerGap - 2) continue;
                float y = digit * 2 + row / (float) samplesPerGap;
                int upperRow = Math.round(upper.top + y * upper.gap) * width;
                int lowerRow = Math.round(lower.top + y * lower.gap) * width;
                for (int col = 9; col <= 33; col++) {
                    int x = upperSharp + Math.round(col * upper.gap / samplesPerGap);
                    int otherX = lowerSharp + Math.round((col + shift) * lower.gap / samplesPerGap);
                    boolean a = (gray[upperRow + x] & 255) < 145;
                    boolean b = (gray[lowerRow + otherX] & 255) < 145;
                    if (a || b) ink++;
                    if (a && b) shared++;
                }
            }
            if (shared < 70 || shared < ink * .72f) return false;
        }
        return true;
    }

    // A mask can split every sharp into spines and head-sized crossbar ends.
    // Both staves must show the complete ordered columns after a printed bar.
    static int pairedSharpChange(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            MeasureRegion bar, List<Staff> staffs, List<Component> heads, List<Component> aliases,
            List<AccidentalCandidate> candidates, List<Component> registered, int prior) {
        if (prior != 0 && prior != 2 && prior != 3) return 0;
        // A clean page can reuse its source array. Require both physical
        // staves and the semantic mask regardless of raster storage.
        if (staffs.size() != 2 || !sameRaster(gray, raw)
                || gray.length != (long) width * height || labels == null || labels.length != gray.length) return 0;
        Staff a = staffs.get(0), b = staffs.get(1);
        float gap = b.gap, edge = bar.left() * width;
        if (a.count != 2 || b.count != 2 || a.index != 0 || b.index != 1
                || !(gap >= 9 && gap <= 32 && Math.abs(a.gap - gap) < .05f * gap)
                || !(a.top >= 3 * gap && b.top > a.bottom + 2 * gap && b.bottom + 2 * gap < height)
                || !(edge > 2 * gap && edge + 7 * gap < width)) return 0;
        if (!possibleSharpColumn(labels, width, edge, a.top, gap)) return 0;
        int first = sharpColumn(labels, gray, raw, width, a, b, 0, edge + .2f * gap, edge + 1.45f * gap);
        if (first < 0) return 0;
        int second = sharpColumn(labels, gray, raw, width, a, b, 1.5f, first + .85f * gap, first + 1.95f * gap);
        if (second < 0) return 0;
        boolean ruled = false;
        for (int col = Math.round(edge - gap); col <= edge; col++)
            if (fullStaffRule(gray, width, height, col, a) && fullStaffRule(gray, width, height, col, b)
                    && fullStaffRule(raw, width, height, col, a) && fullStaffRule(raw, width, height, col, b)) {
                ruled = true;
                break;
            }
        if (!ruled) return 0;
        int third = sharpColumn(labels, gray, raw, width, a, b, -.5f, second + .85f * gap, second + 1.95f * gap);
        if (third >= 0 && Math.abs((third - second) - (second - first)) > gap * .25f) return 0;
        // A reprinted key can own the same fragmented crossbars as a change.
        // A conflicting prior key must not let this fallback discard any heads.
        if (prior != 0 && prior != (third >= 0 ? 3 : 2)) return 0;
        int last = third >= 0 ? third : second;
        if (last + gap * 2 >= bar.right() * width
                || !clearSignatureEdge(gray, raw, width, last, 1, a, b)) return 0;
        var discard = new ArrayList<Component>();
        for (var head : heads) {
            if (head.centerX() < edge || head.centerX() > last + gap * 1.65f
                    || head.area() < gap * gap * .035f) continue;
            Staff staff = Math.abs(head.centerY() - a.top - 2 * a.gap)
                    < Math.abs(head.centerY() - b.top - 2 * b.gap) ? a : b;
            if (head.area() > gap * gap * .4f || head.maxX() - head.minX() > .8f * gap
                    || head.maxY() - head.minY() > .8f * gap) return 0;
            float y = staff == a ? a.top : b.top + gap;
            if (!sharpWing(head, first, y, staff.gap)
                    && !sharpWing(head, second, y + 1.5f * staff.gap, staff.gap)
                    && !(third >= 0 && sharpWing(head, third, y - .5f * staff.gap, staff.gap))) return 0;
            discard.add(head);
        }
        if (aliases != null) aliases.addAll(discard);
        if (registered != null) {
            for (var candidate : candidates) {
                Component body = candidate.component();
                if (body.minX() < first - gap || body.maxX() > last + gap) continue;
                float y = body.centerY() < (a.bottom + b.top) * .5f ? a.top : b.top + gap;
                if (sharpMember(body, first, y, gap)
                        || sharpMember(body, second, y + gap * 1.5f, gap)
                        || third >= 0 && sharpMember(body, third, y - gap * .5f, gap)) registered.add(body);
            }
        }
        return third >= 0 ? 3 : 2;
    }

    private static boolean possibleSharpColumn(byte[] labels, int width, float edge, float top, float gap) {
        int left = Math.round(edge - gap * .2f), right = Math.round(edge + gap * 1.9f);
        int end = Math.round(top + 1.5f * gap), count = 0;
        for (int y = Math.round(top - gap * 1.5f); y <= end; y++)
            for (int i = y * width + left, last = y * width + right; i <= last; i++)
                if (labels[i] == OmrMeasurePostProcessor.CLEF_OR_KEY && ++count >= .10f * gap * gap)
                    return true;
        return false;
    }

    private static int sharpColumn(byte[] labels, byte[] gray, byte[] raw, int width,
            Staff a, Staff b, float offset, float left, float right) {
        int start = -1, end = -1;
        for (int x = Math.round(left); x <= right; x++) {
            if (!wideSharp(labels, gray, raw, width, x, a.top + offset * a.gap, a.gap)
                    || !wideSharp(labels, gray, raw, width, x, b.top + (1 + offset) * b.gap, b.gap)) continue;
            if (start < 0) start = x;
            end = x;
        }
        return start < 0 || end - start > .35f * b.gap ? -1 : (start + end + 1) / 2;
    }

    private static boolean sharpMember(Component body, int x, float y, float gap) {
        return body.minX() >= x - gap && body.maxX() <= x + gap
                && body.minY() >= y - gap * 1.9f && body.maxY() <= y + gap * 1.9f;
    }

    static boolean sharpWing(Component head, int x, float y, float gap) {
        float dx = head.centerX() - x, dy = head.centerY() - y;
        return Math.abs(dx) < .78f * gap && Math.abs(Math.abs(dy + dx * .4f) - gap * .5f) < gap * .34f;
    }

    static boolean tallThreeFour(byte[] plane, int width, int height, Staff staff, float x) {
        float gap = staff.gap;
        if (x < 2 * gap || x + 2 * gap >= width - 1 || staff.top < 2 * gap
                || staff.top + 6 * gap >= height - 1) return false;
        // Away from staff rules, count ink in twelfths of a space. The cap,
        // slant, waist and lower bowl of the 3 must sit over an open 4.
        return digitRun(plane, width, staff, x, -10, -10, 10) >= 19
                && digitRun(plane, width, staff, x, -5, -10, 2) == 0
                && digitRun(plane, width, staff, x, -5, 4, 11) >= 3
                && digitRun(plane, width, staff, x, 5, -3, 10) >= 11
                && digitRun(plane, width, staff, x, 16, -12, -6) >= 2
                && digitRun(plane, width, staff, x, 16, -3, 3) == 0
                && digitRun(plane, width, staff, x, 16, 5, 12) >= 3
                && digitRun(plane, width, staff, x, 20, -8, 7) >= 14
                && digitRun(plane, width, staff, x, 30, -3, 3) >= 2
                && digitRun(plane, width, staff, x, 41, -10, -3) >= 3
                && digitRun(plane, width, staff, x, 41, -2, 4) == 0
                && digitRun(plane, width, staff, x, 41, 5, 10) >= 2
                && digitRun(plane, width, staff, x, 51, -11, 11) >= 21
                && digitRun(plane, width, staff, x, 63, 5, 10) >= 2;
    }

    private static int digitRun(byte[] plane, int width, Staff staff, float x, int y, int start, int end) {
        int row = Math.round(staff.top + y * staff.gap / 12) * width;
        int count = 0;
        for (int col = start; col <= end; col++)
            if ((plane[row + Math.round(x + col * staff.gap / 12)] & 255) < 145) count++;
        return count;
    }

    static boolean tallMeter(byte[] gray, byte[] raw, int width, int height,
            Staff upper, Staff lower, int anchor) {
        if (upper.top < 2 * upper.gap || lower.top + 6 * lower.gap >= height
                || lower.top < upper.top + 8 * upper.gap || anchor < 0
                || anchor + 3 * Math.max(upper.gap, lower.gap) >= width - 1) return false;
        // Twelfths of a staff space. Allow one sample of vertical rounding
        // between the two digits. Use the same spacing in both source planes.
        for (int spacing = 47; spacing <= 49; spacing++)
            if (tallMeterCopies(gray, width, upper, lower, anchor, spacing)
                    && tallMeterCopies(raw, width, upper, lower, anchor, spacing)) return true;
        return false;
    }

    private static boolean tallMeterCopies(byte[] gray, int width,
            Staff upper, Staff lower, int anchor, int spacing) {
        int shared = 0, ink = 0, above = 0;
        boolean crossbar = false;
        for (int row = -24; row < 24; row++) {
            int phase = (row + 24) % 12;
            if (phase < 3 || phase > 9) continue;
            int run = 0;
            int a = Math.round(upper.top + row * upper.gap / 12) * width;
            int b = Math.round(lower.top + row * lower.gap / 12) * width;
            int c = Math.round(upper.top + (row + spacing) * upper.gap / 12) * width;
            int d = Math.round(lower.top + (row + spacing) * lower.gap / 12) * width;
            for (int col = 6; col <= 36; col++) {
                int x = anchor + Math.round(col * upper.gap / 12);
                int other = anchor + Math.round(col * lower.gap / 12);
                boolean u = (gray[a + x] & 255) < 145, v = (gray[b + other] & 255) < 145;
                boolean p = (gray[c + x] & 255) < 145, q = (gray[d + other] & 255) < 145;
                if (u || v || p || q) ink++;
                if (u && v && p && q) {
                    shared++;
                    if (row < 0) above++;
                    run++;
                    if (col == 30 && row >= 3 && row <= 6 && run >= 18) crossbar = true;
                } else run = 0;
            }
            // Half of the 28 by 31 samples filled would be a block, not a numeral.
            if (ink > 434 || row == -3 && above < 35 || row == 6 && !crossbar) return false;
        }
        return shared >= 140 && shared - above >= 35 && shared >= .72f * ink;
    }

    static boolean wideSharp(byte[] labels, byte[] gray, byte[] raw, int width, int x, float y, float gap) {
        int half = Math.round(gap * .35f), first = -1, last = -1, labelled = 0;
        int top = Math.round(y - 1.4f * gap), bottom = Math.round(y + 1.4f * gap);
        for (int col = x - half; col <= x + half; col++) {
            int count = 0;
            for (int row = top; row <= bottom; row++) {
                int p = row * width + col;
                if (labels[p] == OmrMeasurePostProcessor.CLEF_OR_KEY) labelled++;
                if ((gray[p] & 255) < 165 && (raw[p] & 255) < 165) count++;
            }
            if (count >= gap * 2.3f) {
                if (first < 0) first = col;
                last = col;
            }
        }
        if (labelled < .13f * gap * gap || first < 0 || last - first < gap * .24f
                || Math.abs(first + last - 2 * x) > gap * .20f) return false;
        for (int i = Math.round(y - gap * .18f); i <= y + .18f * gap; i++)
            if (sharpBarInk(null, gray, raw, width, x, i, gap)) return true;
        return false;
    }

    static boolean clearSignatureEdge(byte[] gray, byte[] raw, int width, int x, int side,
            Staff upper, Staff lower) {
        float gap = lower.gap;
        for (Staff staff : List.of(upper, lower)) {
            for (int i = Math.round(gap); i <= 1.78f * gap; i++) {
                int col = x + side * i;
                int count = 0;
                for (int y = Math.round(staff.top - gap); y <= staff.bottom + gap; y++) {
                    int p = y * width + col;
                    if ((gray[p] & 255) < 165 || (raw[p] & 255) < 165) count++;
                }
                if (count > gap * 1.25f) return false;
            }
        }
        return true;
    }

    static BassHeaderSharps bassSharpPair(
            byte[] gray, int width, int height, float left, float right, Staff staff,
            Staff printed, Component clef) {
        var symbols = new ArrayList<>(OpeningSignatureRuns.printedHeaderSymbols(gray, width, height, left, right, staff));
        symbols.sort(Comparator.comparingDouble(SignatureGlyph::x));
        if (symbols.size() != 2) return null;
        var first = symbols.get(0);
        var second = symbols.get(1);
        float gap = printed.gap;
        if (first.accidental() != ScoreNoteEvent.ACCIDENTAL_SHARP
                || second.accidental() != ScoreNoteEvent.ACCIDENTAL_SHARP
                || first.printedBody() == null || second.printedBody() == null
                || first.x() - clef.maxX() < gap * 1.25f || first.x() - clef.maxX() > gap * 2.5f
                || second.x() - first.x() < gap * .75f || second.x() - first.x() > gap * 1.5f
                || right - second.x() < gap
                || Math.abs(first.printedBody().centerY() - (printed.top + gap)) > gap * .35f
                || Math.abs(second.printedBody().centerY() - (printed.top + gap * 2.5f)) > gap * .35f
                || first.printedBody().maxX() > second.printedBody().minX() + gap * .16f) return null;
        return new BassHeaderSharps(clef.centerX(), first.x(), second.x(), gap);
    }

    static boolean rawBassClef(
            Component body, byte[] labels, byte[] gray, int width, int height, Staff staff) {
        // A key accidental beside rounded meter terminals can mimic a bass clef.
        // Preserve a sharp's crossbars or a flat's left spine and lower bowl.
        AccidentalCandidate candidate =
                new AccidentalCandidate(body, OmrMeasurePostProcessor.CLEF_OR_KEY);
        return !AccidentalPitchCenters.isSharpGlyph(labels, width, height, candidate, staff.gap)
                && !AccidentalPitchCenters.isFlatGlyph(labels, width, height, candidate, staff.gap)
                && rawBassClef(body, gray, width, height, staff);
    }

    static float bassTailCenter(byte[] gray, int width, int height, int left, int right,
                                        float top, float gap, float first, float last) {
        return bassTailCenter(gray, width, height, left, right, top, gap, first, last, 165);
    }

    static float bassTailCenter(byte[] gray, int width, int height, int left, int right,
            float top, float gap, float first, float last, int inkLimit) {
        int area = 0, sumX = 0;
        for (int y = Math.max(0, Math.round(top + gap * first));
                y <= Math.min(height - 1, Math.round(top + gap * last)); y++) {
            if (!HeaderMeterInk.offHeaderStaffLine(y, top, gap)) continue;
            int row = y * width;
            for (int x = left; x <= right; x++)
                if ((gray[row + x] & 255) < inkLimit) {
                    area++;
                    sumX += x;
                }
        }
        return area >= gap * gap * .055f ? sumX / (float) area : Float.NaN;
    }

    /**
     * A small bass-clef tail and one dot may be painted as generic symbols. Confirm its two round
     * dots and descending body in the printed pixels.
     */
    static boolean rawBassClef(
            Component body, byte[] gray, int width, int height, Staff staff) {
        return rawBassClef(body, gray, width, height, staff, false);
    }

    static boolean rawBassClef(
            Component body, byte[] gray, int width, int height, Staff staff,
            boolean verifyDotPair) {
        return rawBassClef(body, gray, width, height, staff, verifyDotPair, 165);
    }

    static boolean rawBassClef(
            Component body, byte[] gray, int width, int height, Staff staff,
            boolean verifyDotPair, int inkLimit) {
        return rawBassClef(body, gray, width, height, staff, verifyDotPair, inkLimit, 3.7f);
    }

    static boolean rawBassClef(
            Component body, byte[] gray, int width, int height, Staff staff,
            boolean verifyDotPair, int inkLimit, float maximumBodyHeight) {
        if (gray == null
                || body.minX() <= 0
                || body.minY() <= 0
                || body.maxX() >= width - 1
                || body.maxY() >= height - 1) return false;
        float gap = staff.pitchGap, top = staff.pitchBottom - gap * 4;
        float gh = body.maxY() - body.minY() + 1, gw = body.maxX() - body.minX() + 1;
        // Segmentation may lose the left curl of a small bass clef. A narrower
        // seed still needs both printed dots and the descending tail below them.
        // The inclusive component box can round up by a fraction of a pixel.
        // Require the stricter dot check for that last row.
        float limit = gap * maximumBodyHeight;
        if (gh > limit && maximumBodyHeight == 3.7f) {
            limit = (float) Math.ceil(limit);
            verifyDotPair = true;
        }
        if (gh < gap * 1.3f
                || gh > limit
                || gw < gap * 1.0f
                || gw > gap * 2.8f
                || body.area() < gap * gap * .5f
                || Math.abs(body.minY() - top) > gap * .65f) return false;
        int dotLeft = Math.round(body.maxX() + gap * .10f);
        int dotRight = Math.round(body.maxX() + gap * 1.15f);
        int padding = verifyDotPair ? Math.round(gap * .4f) : 0;
        int left = Math.max(0, dotLeft - padding);
        int right = Math.min(width - 1, dotRight + padding);
        int first = Math.max(0, Math.round(top + gap * .1f)),
                last = Math.min(height - 1, Math.round(top + gap * 1.95f));
        int w = right - left + 1, h = last - first + 1;
        if (w < 1 || h < 1) return false;
        byte[] ink = new byte[w * h];
        float ruleMargin = gap * (verifyDotPair ? .18f : .12f);
        for (int y = first; y <= last; y++) {
            float distance = Math.abs((y - top) / gap - Math.round((y - top) / gap)) * gap;
            if (distance < ruleMargin) continue;
            for (int x = left; x <= right; x++)
                if ((gray[y * width + x] & 255) < inkLimit) ink[(y - first) * w + x - left] = 1;
        }
        List<Component> dots = new ArrayList<>();
        for (Component dot : ComponentExtraction.findComponents(ink, w, h, (byte) 1)) {
            int dw = dot.maxX() - dot.minX() + 1, dh = dot.maxY() - dot.minY() + 1;
            if (verifyDotPair && (dot.maxX() == w - 1
                    || dot.maxX() + left < dotLeft || dot.minX() + left > dotRight)) continue;
            if (dw >= gap * .18f
                    && dw <= gap * .7f
                    && dh >= gap * .18f
                    && dh <= gap * .7f
                    && dot.area() >= dw * dh * .45f) dots.add(dot);
        }
        boolean paired = false;
        // A dot can touch the bass body in a scan. The other must stand alone
        // so two clipped pieces of a clef bowl cannot pass as a pair.
        for (Component a : dots)
            for (Component b : dots)
                if (b.centerY() > a.centerY()
                        && (!verifyDotPair || a.minX() > 0 || b.minX() > 0)
                        && Math.abs(a.centerX() - b.centerX()) < gap * .25f
                        && b.centerY() - a.centerY() >= gap * .55f
                        && b.centerY() - a.centerY() <= gap * 1.4f
                        && Math.abs((a.centerY() + b.centerY()) * .5f + first - (top + gap))
                                < gap * .3f) paired = true;
        if (!paired) return false;
        // A two-dot punctuation mark beside another glyph is insufficient: the
        // clef must also have a printed tail reaching below its lower dot.
        for (int y = Math.max(0, Math.round(top + gap * 2.35f));
                y <= Math.min(height - 1, Math.round(top + gap * 3.4f));
                y++) {
            float distance = Math.abs((y - top) / gap - Math.round((y - top) / gap)) * gap;
            if (distance < gap * .15f) continue;
            int count = 0;
            for (int x = Math.max(0, body.minX()); x <= Math.min(width - 1, body.maxX()); x++)
                if ((gray[y * width + x] & 255) < inkLimit) count++;
            if (count >= gap * .25f && count < gw * .8f) return true;
        }
        return false;
    }

    static Component joinSmallTrebleFragments(
            Component body, List<Component> glyphs, Staff staff) {
        float gap = staff.gap;
        if (body.maxY() - body.minY() < gap * 3
                || body.maxY() - body.minY() > gap * 4.8f
                || body.maxX() - body.minX() < gap * 1.3f
                || body.maxX() - body.minX() > gap * 2.5f
                || body.minY() > staff.top + gap * .3f
                || body.minY() < staff.top - gap
                || body.maxY() < staff.bottom - gap
                || body.maxY() > staff.bottom + gap * .2f) return body;
        Component joined = body;
        for (Component part : glyphs)
            if (part != body
                    && part.minX() >= body.minX() - gap * .4f
                    && part.maxX() <= body.maxX() + gap * .4f
                    && part.minY() >= staff.top - gap
                    && part.maxY() <= staff.bottom + gap * 1.4f) {
                int area = joined.area() + part.area();
                joined =
                        new Component(
                                area,
                                Math.min(joined.minX(), part.minX()),
                                Math.max(joined.maxX(), part.maxX()),
                                Math.min(joined.minY(), part.minY()),
                                Math.max(joined.maxY(), part.maxY()),
                                (joined.centerX() * joined.area() + part.centerX() * part.area()) / area,
                                (joined.centerY() * joined.area() + part.centerY() * part.area()) / area);
            }
        return joined;
    }

    /** Staff-line predictions can sever the bottom curl from an otherwise complete treble clef. */
    static Component joinTrebleCurl(Component body, List<Component> glyphs, Staff staff) {
        float gap = staff.gap;
        float gh = body.maxY() - body.minY() + 1, gw = body.maxX() - body.minX() + 1;
        // Require the large, wide, above-staff body first: never construct a clef from accidentals,
        // bass-clef dots, a bracket, or arbitrary small symbols near the bottom of a stave.
        if (gh < gap * 4.8f
                || gh > gap * 8.8f
                || gw < gap * 1.25f
                || gw > gap * 3.4f
                || body.area() < gap * gap * 1.65f
                || body.minY() >= staff.top - gap * .35f
                || body.maxY() < staff.bottom - gap
                || body.maxY() > staff.bottom + gap * .20f
                || Math.abs(body.centerY() - (staff.top + staff.bottom) * .5f) >= gap * 1.1f)
            return body;
        Component joined = body;
        // Compare integer row coordinates with a distance rounded to the same raster grid.
        for (Component tail : glyphs) {
            if (tail == body
                    || tail.minX() < body.minX() - gap * .2f
                    || tail.maxX() > body.maxX() + gap * .2f
                    || tail.minY() < staff.bottom - gap
                    || tail.minY() > body.maxY() + Math.round(gap * .45f)
                    || tail.maxY() <= staff.bottom + gap * .2f
                    || tail.maxY() > staff.bottom + gap * 2.2f
                    || tail.area() < gap * gap * .15f
                    || tail.area() > body.area() * .75f) continue;
            int area = joined.area() + tail.area();
            joined =
                    new Component(
                            area,
                            Math.min(joined.minX(), tail.minX()),
                            Math.max(joined.maxX(), tail.maxX()),
                            Math.min(joined.minY(), tail.minY()),
                            Math.max(joined.maxY(), tail.maxY()),
                            (joined.centerX() * joined.area() + tail.centerX() * tail.area()) / area,
                            (joined.centerY() * joined.area() + tail.centerY() * tail.area()) / area);
        }
        return joined;
    }

    /** Count separated flag attachments close to the stem, only beside a proven short rest. */
    static int rawDetachedFlags(
            byte[] gray, byte[] labels, int width, int height, Component head, float gap) {
        if (gray == null) return 0;
        int[] attached = StemAttachmentEvidence.attachedRawStem(gray, width, height, head, gap);
        // This local flag window must not reinterpret another chord head as
        // a flag when the actual beam lies beyond its search limit.
        if (attached != null && Math.abs(attached[1] - head.centerY()) > gap * 4.8f) return 0;
        int stemX = head.maxX(), best = 0, direction = -1;
        int top = Math.max(0, Math.round(head.centerY() - gap * 4.8f));
        int bottom = Math.max(0, Math.round(head.centerY() - gap * .65f));
        int belowTop = Math.min(height - 1, Math.round(head.centerY() + gap * .65f));
        int belowBottom = Math.min(height - 1, Math.round(head.centerY() + gap * 4.8f));
        for (int x = Math.max(0, head.minX() - 3); x <= Math.min(width - 1, head.maxX() + 4); x++) {
            int count = RasterEvidence.countVertical(labels, width, x, top, bottom);
            if (count > best) {
                best = count;
                stemX = x;
                direction = -1;
            }
            count = RasterEvidence.countVertical(labels, width, x, belowTop, belowBottom);
            if (count > best) {
                best = count;
                stemX = x;
                direction = 1;
            }
        }
        // A staff crossing can fragment the semantic stem below one gap. A continuously
        // attached raw shaft independently proves its direction and endpoint; do not discard
        // it and then measure flags from a short semantic island inside that shaft.
        if (attached == null && best < gap) return 0;
        if (attached != null) {
            stemX = attached[0];
            direction = attached[2];
        }
        int limit = direction < 0 ? top : belowBottom;
        bottom = direction < 0 ? bottom : belowTop;
        int end =
                attached != null
                        ? attached[1]
                        : StemStrokeEvidence.findStemEnd(
                                labels,
                                width,
                                stemX,
                                direction < 0,
                                direction < 0 ? top : belowTop,
                                direction < 0 ? bottom : belowBottom);
        // A staff crossing can hide the first flag's stem segment in the semantic mask.
        // Follow the attached raw stem outward from the head, allowing only tiny ink gaps.
        int blank = 0, rawEnd = Math.round(head.centerY());
        for (int y = Math.round(head.centerY() + direction * gap * .3f);
                direction < 0 ? y >= limit : y <= limit;
                y += direction) {
            boolean dark = false;
            for (int x = Math.max(0, stemX - 1); x <= Math.min(width - 1, stemX + 1); x++)
                if ((gray[y * width + x] & 255) < 170) dark = true;
            if (dark) {
                rawEnd = y;
                blank = 0;
            } else if (++blank > Math.max(2, Math.round(gap * .2f))) break;
        }
        if (Math.abs(rawEnd - head.centerY()) > gap * 1.5f && Math.abs(rawEnd - end) < gap * 1.8f)
            end = rawEnd;
        int left = Math.min(width - 1, Math.round(stemX + gap * .3f));
        int right = Math.min(width - 1, Math.round(stemX + gap * .55f));
        int groups = 0, run = 0, first = -1, last = -1;
        int span = Math.abs(bottom - end);
        for (int offset = 0; offset <= span + 1; offset++) {
            int y = end - direction * offset;
            int rowLeft = Math.max(0, stemX - Math.round(gap * 2));
            int rowRight = Math.min(width - 1, stemX + Math.round(gap * 2));
            int rowInk = 0;
            if (offset <= span)
                for (int x = rowLeft; x <= rowRight; x++)
                    if ((gray[y * width + x] & 255) < 170) rowInk++;
            if (rowInk > (rowRight - rowLeft + 1) * .85f) continue;
            int leftInk = 0, rightInk = 0;
            if (offset <= span) {
                for (int x = Math.max(0, stemX - Math.round(gap)); x < stemX - gap * .2f; x++)
                    if ((gray[y * width + x] & 255) < 170) leftInk++;
                for (int x = stemX + 1; x <= Math.min(width - 1, stemX + Math.round(gap)); x++)
                    if ((gray[y * width + x] & 255) < 170) rightInk++;
            }
            if (leftInk > gap * .55f && rightInk > gap * .45f) continue;
            int ink = 0;
            if (offset <= span)
                for (int x = left; x <= right; x++) if ((gray[y * width + x] & 255) < 170) ink++;
            // A sloped staff rule can occupy only the near flag band on this row.
            // Corroborate its continuation before adding those pixels to the flag.
            if (ink >= 2 && FlagRootStaffRule.matches(gray, width, height, y, stemX, gap, 170))
                continue;
            if (ink >= 2) run++;
            else {
                if (run >= Math.max(2, gap * .12f)) {
                    groups++;
                    if (first < 0) first = offset;
                    last = offset;
                }
                run = 0;
            }
        }
        return groups == 2 && last - first >= gap * .75f && last - first <= gap * 2f
                ? 2
                : groups == 1 && first <= gap * 1.8f ? 1 : 0;
    }

    static boolean uniqueHeaderStaff(List<Staff> staffs, Staff owner, float x, float y) {
        var local = new ArrayList<Staff>();
        Staff owned = null;
        for (var staff : staffs) {
            Staff frame = headerPrintedFrame(staff, x);
            local.add(frame);
            if (staff == owner) owned = frame;
        }
        if (owned == null || StaffHeadAssignment.nearestHeadStaff(local, y) != owned) return false;
        float distance = y < owned.top ? owned.top - y : y > owned.bottom ? y - owned.bottom : 0;
        for (var frame : local) {
            if (frame == owned) continue;
            float other = y < frame.top ? frame.top - y : y > frame.bottom ? y - frame.bottom : 0;
            if (Float.compare(distance, other) == 0) return false;
        }
        return true;
    }
}
