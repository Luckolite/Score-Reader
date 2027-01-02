// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.FilledHeadContours.printedFilledOval;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.SingleShaftChords.directionalVoiceShaft;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import io.github.luckolite.interpreter.PrintedNoteValues.PrintedValueDecision;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class BassDyadRecovery {
    private BassDyadRecovery() {}

    /** A long ledger downstem can run into all three rails despite a faint lower segment. */
    static List<Component> recoverInclinedTripleBeamHeads(
            List<DetectedNote> printed, List<ScoreNoteEvent> voiced,
            byte[] gray, byte[] original, int w, int h) {
        if (!sameRaster(gray, original) || gray == original) return List.of();
        var recovered = new ArrayList<Component>();
        for (int i = 0; i < voiced.size(); i++) {
            var note = voiced.get(i);
            if (note.staffIndex() != 1 || note.staffCount() != 2 || note.staffStep() < 11
                    || note.beamCount() != 0 || note.stemDirection() != -1
                    || note.unbeamedDurationBeats() != ScoreNoteEvent.DURATION_QUARTER
                    || !regularDenseBeamHead(note)) continue;
            var head = printed.get(i);
            float gap = head.staffGap();
            if (gap < 10 || gap > 28) continue;
            int left = adjacentTripleBeamHead(printed, voiced, i, -1, gap);
            int right = adjacentTripleBeamHead(printed, voiced, i, 1, gap);
            if (left < 0 || right < 0) continue;
            var a = printed.get(left).head();
            var b = printed.get(right).head();
            if (!ownsInclinedTripleBeam(gray, w, h, a, head.head(), b, gap)
                    || !ownsInclinedTripleBeam(original, w, h, a, head.head(), b, gap)) continue;
            voiced.set(i, note.withBeamAndStem(3, -1, 0));
            recovered.add(head.head());
        }
        return recovered;
    }

    /** The small backward hook can merge with its shaft and leave just two counted rails. */
    static void recoverDottedUpperBeamHook(
            List<DetectedNote> printed, List<ScoreNoteEvent> notes, byte[] prepared, byte[] raw,
            int width, int height, Map<Component, List<String>> admissions,
            Map<Component, PrintedValueDecision> routes) {
        if (prepared == raw || !sameRaster(prepared, raw)) return;
        for (int i = 0; i < notes.size(); i++) {
            var dotted = notes.get(i);
            var left = printed.get(i);
            float gap = left.staffGap();
            if (!plainUpperHookNote(dotted) || dotted.augmentationDots() != 1
                    || dotted.beamCount() != 1 || gap < 13 || gap > 26) continue;
            for (int j = i + 1; j < notes.size(); j++) {
                var shortNote = notes.get(j);
                var right = printed.get(j);
                float dx = right.head().centerX() - left.head().centerX();
                if (shortNote.measureIndex() != dotted.measureIndex() || dx > gap * 3.5f) break;
                if (shortNote.staffIndex() != dotted.staffIndex() || dx < gap * .32f) continue;
                if (dx >= gap * 1.8f && plainUpperHookNote(shortNote) && shortNote.beamCount() == 2
                        && shortNote.stemDirection() == 1 && shortNote.augmentationDots() == 0
                        && shortNote.clefBottomDiatonic() == dotted.clefBottomDiatonic()
                        && right.head().centerY() - left.head().centerY() >= gap * .32f
                        && right.head().centerY() - left.head().centerY() <= gap * .81f
                        && compactBackwardThirdRail(prepared, width, height, left.head(), right.head(), gap)
                        && compactBackwardThirdRail(raw, width, height, left.head(), right.head(), gap)) {
                    notes.set(i, dotted.withBeamAndStem(2, 1, 0));
                    notes.set(j, shortNote.withBeamAndStem(3, 1, 0));
                    recordUpperHookRhythm(left.head(), 2, admissions, routes);
                    recordUpperHookRhythm(right.head(), 3, admissions, routes);
                }
                break;
            }
        }
    }

    private static boolean plainUpperHookNote(ScoreNoteEvent note) {
        return note.staffIndex() == 0 && note.staffCount() == 2 && note.staffStep() >= 5
                && note.kind() == ScoreNoteEvent.Kind.PITCHED && note.unbeamedDurationBeats() == 0
                && note.stemDirection() >= 0 && !note.crossStaffBeam() && !note.tiedFromPrevious()
                && note.visualSize() == ScoreNoteEvent.VisualSize.FULL && note.tupletDivisor() == 1
                && note.followingRestBeats() == 0 && note.leadingRestBeats() == 0
                && (note.articulations() & NoteOrnament.GRACE) == 0;
    }

    private static void recordUpperHookRhythm(Component head, int beams,
            Map<Component, List<String>> admissions, Map<Component, PrintedValueDecision> routes) {
        var facts = new ArrayList<>(admissions.getOrDefault(head, List.of()));
        facts.add("OWNED_UPPER_BACKWARD_THIRD_HOOK");
        admissions.put(head, List.copyOf(facts));
        routes.computeIfPresent(head, (owner, route) -> route.withCallerState(0, beams, facts));
    }

    private static boolean compactBackwardThirdRail(
            byte[] ink, int width, int height, Component dotted, Component end, float gap) {
        var axis = PairedTremoloInk.stem(ink, width, height, end.centerX(), end.centerY(), gap, 1);
        if (axis == null) return false;
        int x = axis.x(), tip = axis.endY();
        int before = Math.round(dotted.centerX() - gap * .45f);
        int bridge = x - Math.round(gap * 1.65f), hook = x - Math.round(gap * .36f);
        if (before < 1 || x + Math.round(gap * .43f) + 1 >= width || bridge <= before
                || tip < 0 || tip + Math.round(gap * 2.33f) + 1 >= height) return false;
        // Two connected rails join the dotted head and the endpoint. The third
        // exists only near the endpoint, with a pale seam above it.
        for (int xTest : new int[] {bridge, hook}) {
            if (!darkRailSample(ink, width, xTest, Math.round(tip + gap * .43f))
                    || !darkRailSample(ink, width, xTest, Math.round(tip + gap * 1.38f))) return false;
        }
        int shortY = Math.round(tip + gap * 2.33f);
        return darkRailSample(ink, width, before, Math.round(tip + gap * .43f))
                && !darkRailSample(ink, width, before, Math.round(tip + gap * 1.38f))
                && !darkRailSample(ink, width, bridge, shortY)
                && !darkRailSample(ink, width, x + Math.round(gap * .43f), shortY)
                && !darkRailSample(ink, width, hook, Math.round(tip + gap * 1.91f))
                && darkRailSample(ink, width, hook, shortY)
                && darkRailSample(ink, width, hook - Math.round(gap * .19f), shortY);
    }

    private static boolean darkRailSample(byte[] ink, int width, int x, int y) {
        return RasterEvidence.grayInk(ink, width, x - 1, x + 1, y - 1, y + 1, 153) >= 7;
    }

    /** The dotted upstem and the three-note eighth chord occupy one printed column. */
    static void recoverCounterVoiceEighthChords(
            List<DetectedNote> printed, List<ScoreNoteEvent> notes, byte[] prepared, byte[] raw,
            int width, int height, Map<Component, List<String>> admissions,
            Map<Component, PrintedValueDecision> routes) {
        if (prepared == raw || !sameRaster(prepared, raw)) return;
        for (int i = 0; i < notes.size(); i++) {
            var melody = notes.get(i);
            var dotted = printed.get(i);
            float gap = dotted.staffGap();
            if (!plainUpperHookNote(melody) || melody.beamCount() != 2
                    || melody.stemDirection() != 1 || melody.augmentationDots() != 1
                    || gap < 13 || gap > 26) continue;
            var chord = new ArrayList<Integer>(3);
            var left = new ArrayList<Integer>(2);
            float leftColumn = Float.NEGATIVE_INFINITY;
            float x = dotted.head().centerX(), y = dotted.head().centerY();
            for (int j = Math.max(0, i - 9); j < Math.min(notes.size(), i + 8); j++) {
                var note = notes.get(j);
                var other = printed.get(j).head();
                if (note.measureIndex() != melody.measureIndex() || note.staffIndex() != 0
                        || !plainCounterEighth(note) || other.centerY() - y < gap * 2.4f) continue;
                float dx = x - other.centerX();
                if (Math.abs(dx) <= gap * .2f) chord.add(j);
                else if (dx >= gap * 2.2f && dx <= gap * 4.2f && note.beamCount() == 1) {
                    if (other.centerX() - leftColumn > gap * .2f) {
                        left.clear();
                        leftColumn = other.centerX();
                    }
                    if (Math.abs(other.centerX() - leftColumn) <= gap * .2f) left.add(j);
                }
            }
            if (chord.size() != 3 || left.size() != 2) continue;
            chord.sort(Comparator.comparingDouble(j -> printed.get(j).head().centerY()));
            left.sort(Comparator.comparingDouble(j -> printed.get(j).head().centerY()));
            var high = printed.get(chord.get(0)).head();
            var middle = printed.get(chord.get(1)).head();
            var low = printed.get(chord.get(2)).head();
            var precedingLow = printed.get(left.get(1)).head();
            if (middle.centerY() - high.centerY() < gap * 1.1f || middle.centerY() - high.centerY() > gap * 2.4f
                    || low.centerY() - middle.centerY() < gap || low.centerY() - middle.centerY() > gap * 1.9f
                    || Math.abs(precedingLow.centerY() - middle.centerY()) > gap * .8f) continue;
            var ready = counterEighthRail(prepared, width, height, precedingLow, high, middle, low, gap);
            var source = counterEighthRail(raw, width, height, precedingLow, high, middle, low, gap);
            if (ready == null || source == null || Math.abs(ready.x() - source.x()) > gap * .18f
                    || Math.abs(ready.endY() - source.endY()) > gap * .25f) continue;
            for (int j : chord) {
                var note = notes.get(j);
                if (note.beamCount() == 1 && note.stemDirection() == -1) continue;
                notes.set(j, note.withBeamAndStem(1, -1, 0));
                var head = printed.get(j).head();
                var facts = new ArrayList<>(admissions.getOrDefault(head, List.of()));
                facts.add("OWNED_OPPOSED_SINGLE_BEAM_CHORD");
                admissions.put(head, List.copyOf(facts));
                routes.computeIfPresent(head, (owner, route) -> route.withCallerState(0, 1, facts));
            }
        }
    }

    private static boolean plainCounterEighth(ScoreNoteEvent note) {
        return note.staffCount() == 2 && note.kind() == ScoreNoteEvent.Kind.PITCHED
                && note.visualSize() == ScoreNoteEvent.VisualSize.FULL && note.stemDirection() <= 0
                && note.augmentationDots() == 0 && note.beamCount() >= 1 && note.beamCount() <= 2
                && note.unbeamedDurationBeats() == 0 && note.tupletDivisor() == 1
                && !note.crossStaffBeam() && !note.tiedFromPrevious()
                && note.leadingRestBeats() == 0 && note.followingRestBeats() == 0
                && (note.articulations() & NoteOrnament.GRACE) == 0;
    }

    private static PairedTremoloInk.Stem counterEighthRail(
            byte[] ink, int width, int height, Component preceding, Component high,
            Component middle, Component low, float gap) {
        var shaft = PairedTremoloInk.stem(ink, width, height, middle.centerX(), middle.centerY(), gap, -1);
        if (shaft == null || shaft.endY() - low.centerY() < gap * 1.45f
                || shaft.endY() - low.centerY() > gap * 2.65f
                || Math.abs(shaft.x() - high.minX()) > gap * .38f
                || Math.abs(shaft.x() - low.minX()) > gap * .32f) return null;

        int xLeft = Math.round(preceding.centerX() - gap * .55f);
        int xRight = shaft.x(), end = shaft.endY();
        int top = Math.round(high.centerY()), bottom = Math.round(low.centerY());
        int reach = Math.round(gap * .28f), clearance = Math.round(gap * .32f);
        if (xLeft - reach < 0 || xRight + reach >= width || top < 0 || end + 2 >= height) return null;
        int support = 0, center = 0;
        for (int y = top; y <= bottom; y++) {
            for (int x = xRight - reach; x <= xRight + reach; x++) {
                if ((ink[y * width + x] & 255) < 170) {
                    support++;
                    if (Math.abs(y - middle.centerY()) < gap * .35f) center++;
                    break;
                }
            }
        }
        if (support < (bottom - top + 1) * .68f || center < gap * .45f) return null;

        int from = xLeft + clearance, to = xRight - clearance;
        if (to - from < gap * 1.9f) return null;
        for (float slope : new float[] {.16f, .23f, .30f, .37f}) {
            int covered = 0, extra = 0, tail = 0;
            for (int x = from; x <= to; x++) {
                int y = Math.round(end - gap * .35f - slope * (xRight - x));
                if (darkRailSample(ink, width, x, y)) covered++;
                if (darkRailSample(ink, width, x, y - Math.round(gap * .86f))) extra++;
                if (x > (from + to) / 2 && darkRailSample(ink, width, x, y - Math.round(gap * .68f))) tail++;
            }
            int columns = to - from + 1;
            if (covered >= columns * .9f && extra <= columns * .10f && tail <= columns * .13f) return shaft;
        }
        return null;
    }

    /** Read a single shallow beam under three equally spaced bass dyads. */
    static List<Component> recoverBeamBoundBassDyadEighths(List<DetectedNote> printed,
            List<ScoreNoteEvent> voiced, byte[] gray, byte[] raw, int width, int height) {
        if (!sameRaster(gray, raw) || gray == raw) return List.of();
        var measures = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < voiced.size(); i++) {
            var n = voiced.get(i);
            if (n.staffIndex() == 1 && n.staffCount() == 2)
                measures.computeIfAbsent(n.measureIndex(), ignored -> new ArrayList<>()).add(i);
        }
        var repaired = new ArrayList<Component>();
        for (var owners : measures.values()) {
            if (owners.size() != 7 || owners.stream().anyMatch(i -> {
                var note = voiced.get(i);
                if (note.articulations() == NoteOrnament.GRACE) note = note.withArticulations(0);
                if (note.augmentationDots() == 1)
                    note = note.withBeamDotsAndStem(note.beamCount(), 0, note.stemDirection());
                return !regularDenseBeamHead(note)
                        || note.beamCount() > 2;
            })) continue;
            owners.sort(Comparator.comparingDouble(i -> printed.get(i).head().centerX()));
            int opening = owners.get(0);
            var first = printed.get(opening);
            float gap = first.staffGap();
            if (gap < 15 || gap > 26 || voiced.get(opening).beamCount() != 1 || voiced.get(opening).augmentationDots() != 0
                    || (voiced.get(opening).articulations() & NoteOrnament.GRACE) != 0) continue;
            var attacks = new ArrayList<List<Component>>(3);
            float lastX = first.head().centerX();
            boolean pattern = true, widerSpacing = false;
            Component restoredUpper = null;
            for (int i = 1; i < owners.size(); i += 2) {
                var one = printed.get(owners.get(i)).head();
                var two = printed.get(owners.get(i + 1)).head();
                boolean oneLower = one.centerY() > two.centerY();
                var lower = oneLower ? one : two;
                var upper = oneLower ? two : one;
                var lowerNote = voiced.get(owners.get(oneLower ? i : i + 1));
                var upperNote = voiced.get(owners.get(oneLower ? i + 1 : i));
                float dx = lower.centerX() - lastX, dy = lower.centerY() - upper.centerY();
                // Accidental clearance can spread the shorter values without breaking their beam.
                float maxAdvance = i == 3 ? 6.25f : i == 5 ? 4.25f : 3.65f;
                widerSpacing |= dx > gap * 3.65f;
                if (dx < gap * 1.85f || dx > gap * maxAdvance || dy < gap * 1.35f || dy > gap * 3.05f
                        || Math.abs(lower.centerX() - upper.centerX()) > gap * .20f
                        || lower.centerY() > first.head().centerY() - gap * 2.35f) {
                    pattern = false;
                    break;
                }
                if (upperNote.augmentationDots() != 0 || lowerNote.augmentationDots() != 0
                        && (i != 1 || lowerNote.beamCount() != 1 || lowerNote.stemDirection() != -1
                                || !unsupportedFirstDyadDot(gray, raw, width, height, lower,
                                        printed.get(owners.get(i + 2)).head(), lowerNote, gap))) {
                    pattern = false;
                    break;
                }
                if ((lowerNote.articulations() & NoteOrnament.GRACE) != 0) {
                    pattern = false;
                    break;
                }
                if ((upperNote.articulations() & NoteOrnament.GRACE) != 0) {
                    if (restoredUpper != null || upperNote.articulations() != NoteOrnament.GRACE
                            || !fullBassDyadHead(gray, raw, width, height, upper, gap)) {
                        pattern = false;
                        break;
                    }
                    restoredUpper = upper;
                }
                attacks.add(List.of(upper, lower));
                lastX = lower.centerX();
            }
            if (!pattern || widerSpacing && (restoredUpper != null || owners.subList(1, owners.size()).stream()
                    .anyMatch(i -> voiced.get(i).augmentationDots() != 0
                            || !fullBassDyadHead(gray, raw, width, height, printed.get(i).head(), gap)))
                    || !shallowBassDyadBeam(gray, raw, width, height, attacks, gap, widerSpacing, 0b111)) continue;
            for (int i : owners.subList(1, owners.size())) {
                var note = voiced.get(i);
                if (printed.get(i).head() == restoredUpper) note = note.withArticulations(0);
                else if (note.beamCount() == 1 && note.stemDirection() == -1 && note.augmentationDots() == 0) continue;
                voiced.set(i, note.withBeamDotsAndStem(1, 0, -1, 0));
                repaired.add(printed.get(i).head());
            }
        }
        return repaired;
    }

    /** A prepared-paper fleck can imitate a dot on a staff rule beside the first beamed dyad. */
    private static boolean unsupportedFirstDyadDot(byte[] prepared, byte[] original, int width, int height,
            Component head, Component next, ScoreNoteEvent event, float gap) {
        var proposed = DetachedDotEvidence.fadedAugmentationDots(prepared, width, height, head, gap);
        if (proposed.size() != 1 || !DetachedDotEvidence.fadedAugmentationDots(original, width, height, head, gap).isEmpty()
                || WrappedTripletDotInk.singleAugmentationCore(original, width, height,
                        head.centerX(), head.centerY(), next.centerX(), gap) != null) return false;
        var dot = proposed.get(0);
        if (dot.centerX() >= next.minX() - gap * .42f) return false;
        float hint = head.centerY() + event.staffStep() * gap * .5f;
        var raw = PrintedDirectionStaff.printedRules(original, width, height, dot.centerX(), hint, gap);
        var ready = PrintedDirectionStaff.printedRules(prepared, width, height, dot.centerX(), hint, gap);
        if (raw == null || ready == null || Math.abs(raw[0] - ready[0]) > gap * .14f) return false;
        int line = Math.round((raw[0] - dot.centerY()) / raw[1]);
        if (line < 0 || line >= 5
                || Math.abs(dot.centerY() - raw[0] + line * raw[1]) > gap * .16f
                || Math.abs(dot.centerY() - ready[0] + line * ready[1]) > gap * .16f) return false;
        int left = dot.minX() - 2, right = dot.maxX() + 2, top = dot.minY() - 2, bottom = dot.maxY() + 2;
        int flank = Math.round(gap * .30f);
        if (left - flank < 0 || right + flank >= width || top < 0 || bottom >= height) return false;
        int contrast = 0;
        for (int y = top; y <= bottom; y++)
            for (int x = left; x <= right; x++) {
                int at = y * width + x;
                int paper = Math.min(original[at - flank] & 255, original[at + flank] & 255);
                if (paper - (original[at] & 255) >= 30) contrast++;
            }
        return contrast <= 2;
    }

    /** Below the bottom rule a shaded chord head can split between symbol and key labels. */
    static void recoverMixedMaskLowerThirds(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, List<Staff> staffs, List<Component> heads, List<Component> filled) {
        if (!sameRaster(gray, raw) || gray == raw) return;
        int count = heads.size();
        for (int i = 0; i < count; i++) {
            Component upper = heads.get(i);
            var staff = StaffHeadAssignment.nearestHeadStaff(staffs, upper.centerY());
            if (staff == null || staff.count != 2 || staff.index != 0) continue;
            float gap = staff.gap;
            float bottom = staff.pitchBottom + staff.pitchSlope * (upper.centerX() - width * .5f);
            if (gap < 12 || gap > 26 || Math.abs(bottom - upper.centerY() - gap * .5f) > gap * .23f
                    || upper.area() < gap * gap * .6f) continue;
            int x = Math.round(upper.centerX()), y = Math.round(upper.centerY() + gap * 1.06f);
            int radius = Math.round(gap * .54f);
            if (x < radius || y < radius || x + radius >= width || y + radius >= height) continue;
            int symbol = 0, key = 0, ink = 0;
            for (int row = y - radius; row <= y + radius; row++) {
                for (int col = x - radius; col <= x + radius; col++) {
                    int at = row * width + col;
                    if ((gray[at] & 255) >= 185 || (raw[at] & 255) >= 195) continue;
                    ink++;
                    if (labels[at] == OmrMeasurePostProcessor.SYMBOL) symbol++;
                    if (labels[at] == OmrMeasurePostProcessor.CLEF_OR_KEY) key++;
                }
            }
            if (Math.min(symbol, key) < gap * gap * .14f || symbol + key < ink * .62f
                    || heads.stream().anyMatch(h -> Math.abs(h.centerX() - x) < gap * .75f
                            && Math.abs(h.centerY() - y) < gap * .62f)) continue;
            var lower = new Component(ink, x - radius, x + radius, y - radius, y + radius, x, y);
            if (!fullBassDyadHead(gray, raw, width, height, upper, gap)
                    || !fullBassDyadHead(gray, raw, width, height, lower, gap)
                    || !StackedAccidentalEvidence.sameAccidentalDyadShaft(gray, width, height, lower, upper, gap)
                    || !StackedAccidentalEvidence.sameAccidentalDyadShaft(raw, width, height, lower, upper, gap)) continue;
            heads.add(lower);
            filled.add(lower);
        }
    }

    /** Recover a filled bass chord member whose mask was classified as a symbol. */
    static List<Component> recoverSymbolBassChordMembers(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, List<Staff> staffs, List<Component> heads) {
        if (!sameRaster(gray, raw) || gray == raw) return List.of();
        var recovered = new ArrayList<Component>();
        for (var middle : heads) {
            var staff = StaffHeadAssignment.nearestHeadStaff(staffs, middle.centerY());
            if (staff == null || staff.count != 2 || staff.index != 1 || staff.gap < 12 || staff.gap > 26)
                continue;
            float gap = staff.gap;
            float bottom = staff.pitchBottom + staff.pitchSlope * (middle.centerX() - width * .5f);
            float depth = (bottom - middle.centerY()) / gap;
            if (depth < 2.4f || depth > 3.65f) continue;

            Component upper = null;
            boolean hasLower = false;
            for (var peer : heads) {
                if (Math.abs(peer.centerX() - middle.centerX()) > gap * .24f) continue;
                float interval = (middle.centerY() - peer.centerY()) / gap;
                if (interval >= -1.69f && interval <= -1.15f) {
                    hasLower = true;
                    break;
                }
                if (interval >= .89f && interval <= 1.30f && Math.abs(peer.minX() - middle.minX()) <= gap * .22f)
                    upper = peer;
            }
            if (upper == null || hasLower || !fullBassDyadHead(gray, raw, width, height, upper, gap)
                    || !fullBassDyadHead(gray, raw, width, height, middle, gap)) continue;
            var lower = filledBassSymbolHead(labels, gray, raw, width, height, middle, gap);
            if (lower != null && symbolBassChordReachesRail(gray, raw, width, height, upper, middle, lower, gap))
                recovered.add(lower);
        }
        return recovered;
    }

    private static Component filledBassSymbolHead(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component middle, float gap) {
        int radius = Math.round(gap * .17f), rx = Math.round(gap * .54f), ry = Math.round(gap * .54f);
        int cx = Math.round(middle.centerX()), cy = Math.round(middle.centerY() + gap * 1.43f);
        if (cx - rx - radius < 1 || cx + rx + radius >= width
                || cy - ry - radius < 1 || cy + ry + radius >= height) return null;
        Component winner = null;
        int strongest = Math.round(gap * gap * .28f);
        for (int y = cy - radius; y <= cy + radius; y++) {
            for (int x = cx - radius; x <= cx + radius; x++) {
                if (labels[y * width + x] != OmrMeasurePostProcessor.SYMBOL
                        || !FilledSparseBeamHead.matches(gray, width, height, x, y, gap)
                        || !FilledSparseBeamHead.matches(raw, width, height, x, y, gap)) continue;
                int support = 0, headInk = 0;
                for (int dy = -ry; dy <= ry; dy++) {
                    for (int dx = -rx; dx <= rx; dx++) {
                        if ((float)dx * dx / (rx * rx) + (float)dy * dy / (ry * ry) > 1) continue;
                        int at = (y + dy) * width + x + dx;
                        if ((gray[at] & 255) > 173 || (raw[at] & 255) > 190) continue;
                        if (labels[at] == OmrMeasurePostProcessor.SYMBOL) support++;
                        if (labels[at] == OmrMeasurePostProcessor.NOTEHEAD) headInk++;
                    }
                }
                if (support <= strongest || headInk > support * .25f) continue;
                var candidate = new Component(support + headInk, x - rx, x + rx, y - ry, y + ry, x, y);
                if (!fullBassDyadHead(gray, raw, width, height, candidate, gap)) continue;
                strongest = support;
                winner = candidate;
            }
        }
        return winner;
    }

    private static boolean symbolBassChordReachesRail(byte[] gray, byte[] raw, int width, int height,
            Component upper, Component middle, Component lower, float gap) {
        int from = Math.round(lower.centerY() + gap * 2.7f), to = Math.round(lower.centerY() + gap * 4.3f);
        int rim = middle.minX(), radius = Math.round(gap * .19f), reach = Math.round(gap * .76f);
        int flank = Math.round(gap * .24f);
        var chord = List.of(upper, middle, lower);
        for (int x = rim - radius; x <= rim + radius; x++) {
            for (int y = from; y <= to; y++) {
                var left = BassRailContinuity.pairedBassBeamStrip(gray, raw, width, height, x - reach, y, gap);
                var right = BassRailContinuity.pairedBassBeamStrip(gray, raw, width, height, x + reach, y, gap);
                if (left == null || right == null || Math.abs(left.top() - right.top()) > gap * .39f
                        || Math.abs(left.bottom() - right.bottom()) > gap * .39f) continue;
                int end = Math.round((left.top() + right.top()) * .5f);
                if (bassChordShaft(gray, raw, width, x, chord, end, flank, gap)
                        && BassRailContinuity.continuousBassBeamStrip(gray, raw, width, height, x - reach, x + reach, y, gap, true))
                    return true;
            }
        }
        return false;
    }

    /** A damaged class mask can cover just the middle of a full printed head. */
    private static boolean fullBassDyadHead(byte[] gray, byte[] raw, int width, int height,
            Component head, float gap) {
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        int rx = Math.round(gap * .54f), ry = Math.round(gap * .54f);
        if (x - rx < 0 || x + rx >= width || y - ry < 0 || y + ry >= height) return false;
        var oval = new Component(head.area(), x - rx, x + rx, y - ry, y + ry, head.centerX(), head.centerY());
        return printedFilledOval(gray, width, oval, gap) && printedFilledOval(raw, width, oval, gap)
                && FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap)
                && FilledSparseBeamHead.completeInterior(raw, width, height, head.centerX(), head.centerY(), gap);
    }

    private static boolean shallowBassDyadBeam(byte[] gray, byte[] raw, int width, int height,
            List<List<Component>> attacks, float gap, boolean widerSpacing, int pairedShafts) {
        return shallowBassDyadBeam(gray, raw, width, height, attacks, gap, widerSpacing, pairedShafts, false);
    }

    private static boolean shallowBassDyadBeam(byte[] gray, byte[] raw, int width, int height,
            List<List<Component>> attacks, float gap, boolean widerSpacing, int pairedShafts, boolean adaptive) {
        float lowest = (float) attacks.stream().mapToDouble(chord -> chord.get(1).centerY()).max().orElseThrow();
        int top = Math.round(lowest + gap * 1.44f), bottom = Math.round(lowest + gap * 4.1f);
        if (top < 0 || bottom >= height) return false;
        float maximumThickness = widerSpacing ? 1.13f : 1.04f;
        var samples = new ArrayList<InclinedRailPoint>(6);
        float[] fractions = widerSpacing ? new float[] {.15f, .30f, .50f, .70f, .85f}
                : new float[] {.25f, .50f, .75f};
        for (int i = 1; i < attacks.size(); i++) {
            float from = attacks.get(i - 1).get(1).minX(), to = attacks.get(i).get(1).minX();
            for (float position : fractions) {
                int x = Math.round(from + (to - from) * position);
                float prepared = singleBassRailAt(gray, width, x, top, bottom, gap, maximumThickness);
                float original = singleBassRailAt(raw, width, x, top, bottom, gap, maximumThickness);
                if (adaptive && Float.isFinite(prepared) && !Float.isFinite(original)) {
                    int paper = 0;
                    for (int y = top; y <= bottom; y++) paper = Math.max(paper, raw[y * width + x] & 255);
                    if (paper >= 80 && paper < 175) original = singleBassRailAt(raw, width, x, top, bottom, gap,
                            maximumThickness, (int) (.7f * paper));
                }
                if (!Float.isFinite(prepared) || !Float.isFinite(original)
                        || Math.abs(prepared - original) > gap * .15f) return false;
                samples.add(new InclinedRailPoint(x, (prepared + original) * .5f));
            }
        }
        var first = samples.get(0);
        var last = samples.get(samples.size() - 1);
        float slope = (last.y() - first.y()) / (last.x() - first.x());
        if (Math.abs(slope) > .16f) return false;
        for (var point : samples)
            if (Math.abs(point.y() - first.y() - slope * (point.x() - first.x())) > gap * .13f) return false;
        for (int i = 0; i < attacks.size(); i++) {
            var chord = attacks.get(i);
            // An established dyad needs rail contact even if its upper shaft faded.
            var shaftOwners = (pairedShafts & (1 << i)) != 0 ? chord : List.of(chord.get(1));
            int anchor = chord.get(1).minX(), radius = Math.round(gap * .20f), flank = Math.round(gap * .29f);
            boolean attached = false;
            for (int x = anchor - radius; x <= anchor + radius; x++) {
                int end = Math.round(first.y() + slope * (x - first.x()) - gap * .48f);
                if (x - flank >= 0 && x + flank < width && end < height
                        && bassChordShaft(gray, raw, width, x, shaftOwners, end, flank, gap, adaptive ? .42f : .32f)) {
                    attached = true;
                    break;
                }
            }
            if (!attached && shaftOwners.size() == 1) {
                // A clipped lower mask may start to the right of its printed stem.
                // Use the upper edge only if the shaft connects both printed heads.
                int upperEdge = chord.get(0).minX();
                for (int x = upperEdge - radius; x <= upperEdge + radius; x++) {
                    int end = Math.round(first.y() + slope * (x - first.x()) - gap * .48f);
                    if (x - flank >= 0 && x + flank < width && end < height
                            && bassChordShaft(gray, raw, width, x, chord, end, flank, gap)) {
                        attached = true;
                        break;
                    }
                }
            }
            if (!attached) return false;
        }
        return true;
    }

    // One whole dyad can miss the beam. Require two independent split readings, then
    // verify both tips of every shaft and the complete rail in both rasters.
    private static boolean splitBassRail(List<Integer> owners, List<DetectedNote> printed,
            List<ScoreNoteEvent> voiced, byte[] gray, byte[] raw, int width, int height) {
        if (owners.size() <= 7) return false;
        var end = owners.subList(owners.size() - 6, owners.size());
        if (voiced.get(end.get(0)).positionInMeasure() < .25f
                || voiced.get(end.get(5)).positionInMeasure() < .72f) return false;
        float gap = printed.get(end.get(0)).staffGap();
        if (!(gap >= 15 && gap <= 26)) return false;
        int split = 0;
        var attacks = new ArrayList<List<Component>>(3);
        float depthSum = 0;
        int steps = 0;
        float previous = Float.NaN;
        for (int i = 0; i < 6; i += 2) {
            int a = end.get(i), b = end.get(i + 1);
            var x = voiced.get(a);
            var y = voiced.get(b);
            int beams = x.beamCount() + y.beamCount();
            if (beams > 1 || x.stemDirection() != -1 || y.stemDirection() != -1
                    || !regularDenseBeamHead(x) || !regularDenseBeamHead(y)
                    || x.beamCount() == 0 && x.unbeamedDurationBeats() != ScoreNoteEvent.DURATION_QUARTER
                    || y.beamCount() == 0 && y.unbeamedDurationBeats() != ScoreNoteEvent.DURATION_QUARTER)
                return false;
            split += beams;
            var first = printed.get(a).head();
            var second = printed.get(b).head();
            var upper = first.centerY() < second.centerY() ? first : second;
            var lower = upper == first ? second : first;
            float depth = (lower.centerY() - upper.centerY()) / gap;
            float dx = (lower.centerX() - previous) / gap;
            if (depth < 1.6f || depth > 4.5f || Math.abs(upper.centerX() - lower.centerX()) > gap * .25f
                    || (i > 0 && (dx < 2 || dx > 6.6f))) return false;
            depthSum += lower.centerY() - upper.centerY();
            steps += Math.abs(x.staffStep() - y.staffStep());
            previous = lower.centerX();
            attacks.add(List.of(upper, lower));
        }
        if (split < 2) return false;
        float scale = 2 * depthSum / steps;
        if (!(scale >= .90f * gap && scale <= 1.22f * gap)) return false;
        return shallowBassDyadBeam(gray, raw, width, height, attacks, scale, true, 0b111, true);
    }

    /** Reuse a fully attached terminal rail when adjacent bass dyads disagree on its depth. */
    static List<Component> recoverClosingBassDyadEighths(List<DetectedNote> printed,
            List<ScoreNoteEvent> voiced, byte[] gray, byte[] raw, int width, int height) {
        if (!sameRaster(gray, raw) || gray == raw) return List.of();
        var bars = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < voiced.size(); i++) {
            var note = voiced.get(i);
            if (note.staffCount() == 2 && note.staffIndex() == 1)
                bars.computeIfAbsent(note.measureIndex(), unused -> new ArrayList<>()).add(i);
        }
        var recovered = new ArrayList<Component>();
        for (var owners : bars.values()) {
            if (owners.size() < 6 || owners.size() > 12) continue;
            owners.sort(Comparator.comparingDouble(i -> printed.get(i).head().centerX()));
            if (splitBassRail(owners, printed, voiced, gray, raw, width, height)) {
                for (int i : owners.subList(owners.size() - 6, owners.size())) {
                    if (voiced.get(i).beamCount() != 0) continue;
                    voiced.set(i, voiced.get(i).withBeamAndStem(1, -1, 0));
                    recovered.add(printed.get(i).head());
                }
                continue;
            }
            boolean stackedOpening = owners.size() >= 10 && stackedOpeningBeforeBassDyads(owners, printed, voiced);
            if (owners.size() != 6 && owners.size() != 7 && !stackedOpening) continue;
            var closing = owners.subList(owners.size() - 6, owners.size());
            var first = printed.get(closing.get(0));
            float gap = first.staffGap();
            if (gap < 15 || gap > 26 || first.event().positionInMeasure() < .24f
                    || first.event().positionInMeasure() > (stackedOpening ? .57f : .47f) || voiced.get(closing.get(5)).positionInMeasure() < .72f)
                continue;
            boolean restoreQuarters = closing.stream().anyMatch(i -> voiced.get(i).beamCount() == 0);
            boolean mixedBeams = closing.stream().anyMatch(i -> voiced.get(i).beamCount() == 2);
            if (!restoreQuarters && !mixedBeams) continue;
            if (owners.size() == 7) {
                var entrance = voiced.get(owners.get(0));
                var openingHead = printed.get(owners.get(0)).head();
                if (entrance.positionInMeasure() > .16f || openingHead.centerY() - first.head().centerY() < gap * 2.3f
                        || !restoreQuarters && (entrance.beamCount() != 1
                                || entrance.augmentationDots() != 0 || entrance.stemDirection() != 1)) continue;
            }
            if (closing.stream().anyMatch(i -> {
                var note = voiced.get(i);
                return !regularDenseBeamHead(note) || note.beamCount() > 2 || note.stemDirection() > 0
                        || !restoreQuarters && !fullBassDyadHead(gray, raw, width, height, printed.get(i).head(), gap);
            })) continue;
            var attacks = new ArrayList<List<Component>>(3);
            float previous = Float.NaN;
            boolean paired = true, widerSpacing = false;
            int pairedShafts = restoreQuarters && !stackedOpening ? 0 : 0b111;
            for (int i = 0; i < 6; i += 2) {
                var a = printed.get(closing.get(i)).head();
                var b = printed.get(closing.get(i + 1)).head();
                boolean upperFirst = a.centerY() < b.centerY();
                var upper = upperFirst ? a : b;
                var lower = upperFirst ? b : a;
                var upperNote = voiced.get(closing.get(upperFirst ? i : i + 1));
                var lowerNote = voiced.get(closing.get(upperFirst ? i + 1 : i));
                boolean quarter = upperNote.beamCount() == 0;
                if (lowerNote.beamCount() == 0 || quarter
                        && (upperNote.unbeamedDurationBeats() != ScoreNoteEvent.DURATION_QUARTER
                                || !fullBassDyadHead(gray, raw, width, height, upper, gap))) {
                    paired = false;
                    break;
                }
                float heightGaps = (lower.centerY() - upper.centerY()) / gap;
                float advance = (lower.centerX() - previous) / gap;
                if (Math.abs(lower.centerX() - upper.centerX()) > gap * .20f || heightGaps < 1.65f
                        || heightGaps > 2.95f
                        || i > 0 && (advance < 1.85f || advance > (restoreQuarters ? 4.30f : 3.75f))) {
                    paired = false;
                    break;
                }
                if (quarter) pairedShafts |= 1 << (i / 2);
                widerSpacing |= restoreQuarters && advance > 3.75f;
                attacks.add(List.of(upper, lower));
                previous = lower.centerX();
            }
            if (!paired || !shallowBassDyadBeam(
                    gray, raw, width, height, attacks, gap, widerSpacing, pairedShafts)) continue;
            for (int head = 0; head < closing.size(); head++) {
                int i = closing.get(head);
                var note = voiced.get(i);
                // Repair the lower half of a split value only on the same proven dyad.
                if (restoreQuarters && !stackedOpening && note.beamCount() != 0
                        && (note.beamCount() != 2 || (pairedShafts & (1 << (head / 2))) == 0)) continue;
                if (note.beamCount() == 1 && note.stemDirection() == -1) continue;
                voiced.set(i, note.withBeamAndStem(1, -1, 0));
                recovered.add(printed.get(i).head());
            }
        }
        return recovered;
    }

    /** An independently flagged stacked opening may precede the terminal single bass beam. */
    private static boolean stackedOpeningBeforeBassDyads(
            List<Integer> owners, List<DetectedNote> printed, List<ScoreNoteEvent> voiced) {
        int count = owners.size() - 6;
        if (count < 4 || count > 6) return false;
        var lead = printed.get(owners.get(0));
        if (lead.event().measureIndex() != 0 || lead.event().positionInMeasure() < .13f
                || lead.event().positionInMeasure() > .35f) return false;
        int flaggedDown = 0;
        for (int i = 0; i < count; i++) {
            int index = owners.get(i);
            var opening = voiced.get(index);
            if (!regularDenseBeamHead(opening) || Math.abs(printed.get(index).head().centerX() - lead.head().centerX())
                    > lead.staffGap() * .35f) return false;
            if (opening.stemDirection() == -1 && opening.beamCount() == 1) flaggedDown++;
        }
        return flaggedDown >= 1;
    }

    /** The lower head can sit too far from the opening octave's shared flag for a local read. */
    static List<Component> recoverOpeningBassOctaveFlags(List<DetectedNote> printed,
            List<ScoreNoteEvent> voiced, byte[] labels, byte[] gray, byte[] raw, int width, int height) {
        if (!sameRaster(gray, raw) || gray == raw) return List.of();
        var repaired = new ArrayList<Component>();
        for (int i = 0; i < voiced.size(); i++) {
            var lower = voiced.get(i);
            if (lower.staffIndex() != 1 || lower.staffCount() != 2 || lower.positionInMeasure() > .17f
                    || lower.staffStep() >= 0 || lower.beamCount() != 0 || lower.unbeamedDurationBeats() != 1
                    || lower.stemDirection() != 1 || !isolatedOpeningBassFlagHead(lower)) continue;
            var low = printed.get(i).head();
            float gap = printed.get(i).staffGap();
            if (gap < 13 || gap > 27) continue;
            for (int j = Math.max(0, i - 5); j < Math.min(voiced.size(), i + 6); j++) {
                var higher = voiced.get(j);
                if (higher.measureIndex() != lower.measureIndex() || higher.staffIndex() != 1
                        || higher.clefBottomDiatonic() != lower.clefBottomDiatonic()
                        || higher.staffStep() != lower.staffStep() + 7 || higher.stemDirection() != 1
                        || higher.beamCount() != 1 || !isolatedOpeningBassFlagHead(higher)) continue;
                var high = printed.get(j).head();
                if (Math.abs(high.centerX() - low.centerX()) > gap * .16f
                        || Math.abs((low.centerY() - high.centerY()) / gap - 3.5f) > .32f
                        || !pairedOpeningOctaveFlag(labels, gray, raw, width, height, high, low, gap)) continue;
                voiced.set(i, lower.withBeamAndStem(1, 1, 0));
                repaired.add(low);
                break;
            }
        }
        return repaired;
    }

    private static boolean isolatedOpeningBassFlagHead(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !note.crossStaffBeam() && note.tupletDivisor() == 1 && note.augmentationDots() == 0
                && note.leadingRestBeats() == 0 && note.followingRestBeats() >= .5f
                && (note.articulations() & NoteOrnament.GRACE) == 0
                && NoteOrnament.tremoloBeams(note.articulations()) == 0;
    }

    private static boolean pairedOpeningOctaveFlag(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component high, Component low, float gap) {
        if (high.centerY() < gap * 3 || high.maxX() < gap * 2 || high.maxX() + gap * 3 >= width
                || !printedFilledOval(gray, width, high, gap) || !printedFilledOval(raw, width, high, gap)
                || !printedFilledOval(gray, width, low, gap) || !printedFilledOval(raw, width, low, gap)) return false;
        int flank = Math.round(gap * .27f);
        int from = Math.round(high.centerY() + gap * .63f);
        int to = Math.round(low.centerY() - gap * .65f);
        for (int axis = high.maxX() - Math.round(gap * .22f); axis <= high.maxX() + 1; axis++) {
            if (Math.abs(axis - low.maxX()) > gap * .24f
                    || !bassShaftContrast(gray, raw, width, axis, from, to, flank, true, .62f, gap * .63f))
                continue;
            for (int end = Math.round(high.centerY() - gap * 2.70f);
                    end <= Math.round(high.centerY() - gap * 2.16f); end++) {
                int hookEnd = Math.min(Math.round(high.centerY() - gap * .70f), end + Math.round(gap * 1.48f));
                if (LedgerPitchCorrection.pairedFlagShaft(gray, raw, width, height, axis, end, Math.round(high.centerY()), gap)
                        && StemAttachmentEvidence.rootedPaleFlag(labels, gray, width, height, high, gap, axis, end, true)
                        && StemAttachmentEvidence.rootedPaleFlag(null, raw, width, height, high, gap, axis, end, true)
                        && oneTerminalFlagRoot(gray, width, axis, end, hookEnd, gap)
                        && oneTerminalFlagRoot(raw, width, axis, end, hookEnd, gap))
                    return true;
            }
        }
        return false;
    }

    /** A second tall bass triad may retain its pitches while splitting one terminal flag across heads. */
    static List<Component> recoverTerminalFlaggedBassTriads(
            List<DetectedNote> printed, List<ScoreNoteEvent> voiced,
            byte[] labels, byte[] gray, byte[] raw, int width, int height) {
        if (!sameRaster(gray, raw) || gray == raw) return List.of();
        var measures = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < voiced.size(); i++) {
            var note = voiced.get(i);
            if (note.staffIndex() == 1 && note.staffCount() == 2 && (note.articulations() & NoteOrnament.GRACE) == 0)
                measures.computeIfAbsent(note.measureIndex(), ignored -> new ArrayList<>()).add(i);
        }
        var repaired = new ArrayList<Component>();
        for (var indexes : measures.values()) {
            if (indexes.size() < 6) continue;
            indexes.sort(Comparator.comparingDouble(i -> printed.get(i).head().centerX()));
            int last = indexes.size();
            var finalColumn = new ArrayList<>(indexes.subList(last - 3, last));
            var priorColumn = new ArrayList<>(indexes.subList(last - 6, last - 3));
            var end = printed.get(finalColumn.get(2));
            float gap = end.staffGap();
            if (gap < 15 || gap > 27 || end.event().positionInMeasure() < .8f
                    || finalColumn.stream().noneMatch(i -> voiced.get(i).beamCount() == 1)
                    || finalColumn.stream().allMatch(i -> voiced.get(i).beamCount() == 1)) continue;
            if (last > 6 && printed.get(priorColumn.get(0)).head().centerX()
                    - printed.get(indexes.get(last - 7)).head().centerX() < gap * .70f) continue;

            var pitch = Comparator.comparingDouble((Integer i) -> printed.get(i).head().centerY());
            finalColumn.sort(pitch);
            priorColumn.sort(pitch);
            var heads = new ArrayList<Component>(3);
            boolean paired = true;
            for (int j = 0; j < 3; j++) {
                int now = finalColumn.get(j), before = priorColumn.get(j);
                var note = voiced.get(now);
                var prior = voiced.get(before);
                var head = printed.get(now).head();
                var priorHead = printed.get(before).head();
                float advance = head.centerX() - priorHead.centerX();
                paired &= regularDenseBeamHead(note) && note.beamCount() <= 2 && note.stemDirection() <= 0
                        && regularDenseBeamHead(prior) && prior.beamCount() == 0
                        && prior.unbeamedDurationBeats() == 1 && prior.stemDirection() <= 0
                        && Math.abs(head.centerX() - end.head().centerX()) <= gap * .14f
                        && Math.abs(priorHead.centerX() - printed.get(priorColumn.get(0)).head().centerX()) <= gap * .14f
                        && note.staffStep() == prior.staffStep() && Math.abs(head.centerY() - priorHead.centerY()) <= gap * .20f
                        && advance >= gap * 2.25f && advance <= gap * 4.2f
                        && (j == 0 || head.centerY() - heads.get(j - 1).centerY() >= gap * 1.55f
                                && head.centerY() - heads.get(j - 1).centerY() <= gap * 2.75f);
                heads.add(head);
            }
            if (!paired || !terminalBassSharedFlag(labels, gray, raw, width, height, heads, gap)) continue;
            for (int index : finalColumn) {
                var n = voiced.get(index);
                if (n.beamCount() == 1 && n.stemDirection() == -1) continue;
                voiced.set(index, n.withBeamAndStem(1, -1, 0));
                repaired.add(printed.get(index).head());
            }
        }
        return repaired;
    }

    private static boolean terminalBassSharedFlag(
            byte[] labels, byte[] gray, byte[] raw, int width, int height, List<Component> heads, float gap) {
        var lower = heads.get(2);
        int shaftStart = Math.round(lower.centerY() + gap * .41f);
        int shaftEnd = Math.round(lower.centerY() + gap * 2.70f);
        int tip = Math.round(lower.centerY() + gap * 3.40f);
        int flank = Math.round(gap * .27f);
        if (tip + gap >= height || heads.get(0).centerY() < gap) return false;
        int first = Math.round(lower.centerX() - gap * .52f), last = Math.round(lower.centerX() - gap * .27f);
        for (int x = first; x <= last; x++) {
            if (x - flank < 0 || x + gap * 3 >= width
                    || !bassShaftContrast(gray, raw, width, x, shaftStart, shaftEnd, flank, true, .40f, gap * .92f))
                continue;
            boolean joined = true;
            for (int i = 1; i < 3 && joined; i++) {
                var upper = heads.get(i - 1);
                var next = heads.get(i);
                joined = Math.abs(upper.minX() - x) <= gap * .30f && Math.abs(next.minX() - x) <= gap * .30f
                        && bassShaftContrast(gray, raw, width, x,
                                Math.round(upper.centerY() + gap * .40f), Math.round(next.centerY() - gap * .32f),
                                flank, false, i == 1 ? .42f : .52f, gap * .92f);
            }
            if (!joined || !CurvedFlagEvidence.hasCurvedFlag(labels, gray, width, height, lower, gap, x, tip, false, true)
                    || !CurvedFlagEvidence.hasCurvedFlag(null, raw, width, height, lower, gap, x, tip, false, true)) continue;
            int top = Math.round(lower.centerY() + gap * .70f);
            if (oneTerminalFlagRoot(gray, width, x, top, tip, gap)
                    && oneTerminalFlagRoot(raw, width, x, top, tip, gap)) return true;
        }
        return false;
    }

    /** Count rooted hook bands, excluding the disconnected arc above a true terminal flag. */
    static boolean oneTerminalFlagRoot(byte[] ink, int width, int x, int top, int tip, float gap) {
        int near = Math.max(2, Math.round(gap * .14f)), reach = Math.round(gap * .30f);
        int wall = Math.round(gap * .45f), minimum = Math.max(2, Math.round(gap * .14f));
        int runs = 0, run = 0, start = 0, acceptedStart = -1;
        for (int y = top; y <= tip + 1; y++) {
            boolean close = false, body = false;
            if (y <= tip && !StemStrokeEvidence.rawRuleBeyondFlag(ink, width, y, x, gap, 190)) {
                int row = width * y + x;
                for (int dx = near; dx <= reach; dx++) close |= (ink[row + dx] & 255) < 190;
                for (int dx = reach + 1; dx <= wall; dx++) body |= (ink[row + dx] & 255) < 190;
            }
            if (close && body) {
                if (run == 0) start = y;
                run++;
            } else {
                if (run >= minimum) {
                    runs++;
                    acceptedStart = start;
                }
                run = 0;
            }
        }
        return runs == 1 && acceptedStart >= tip - gap * 1.12f;
    }

    /** A common inclined eighth beam carries a bass attack and three complete downstem chords. */
    static List<Component> recoverInclinedBassChordEighths(List<DetectedNote> printed,
            List<ScoreNoteEvent> voiced, byte[] gray, byte[] raw, int width, int height) {
        if (!sameRaster(gray, raw) || gray == raw) return List.of();
        var measures = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < voiced.size(); i++) {
            var n = voiced.get(i);
            if (n.staffIndex() == 1 && n.staffCount() == 2)
                measures.computeIfAbsent(n.measureIndex(), ignored -> new ArrayList<>()).add(i);
        }
        var repaired = new ArrayList<Component>();
        for (var owners : measures.values()) {
            if (owners.size() != 10 || owners.stream().anyMatch(i -> {
                var note = voiced.get(i);
                return !regularDenseBeamHead(note) || note.stemDirection() > 0 || note.beamCount() > 2;
            })) continue;
            owners.sort(Comparator.comparingDouble(i -> printed.get(i).head().centerX()));
            var first = printed.get(owners.get(0));
            float gap = first.staffGap();
            if (gap < 15 || gap > 26 || voiced.get(owners.get(0)).beamCount() != 1) continue;

            var attacks = new ArrayList<List<Component>>();
            attacks.add(List.of(first.head()));
            for (int from = 1; from < 10; from += 3) {
                var chord = new ArrayList<Component>();
                for (int i = from; i < from + 3; i++) chord.add(printed.get(owners.get(i)).head());
                chord.sort(Comparator.comparingDouble(h -> h.centerY()));
                attacks.add(chord);
            }
            if (!inclinedBassChordBeam(gray, raw, width, height, attacks, gap)) continue;
            for (int index : owners) {
                var note = voiced.get(index);
                if (note.beamCount() == 1 && note.stemDirection() == -1) continue;
                voiced.set(index, note.withBeamAndStem(1, -1, 0));
                repaired.add(printed.get(index).head());
            }
        }
        return repaired;
    }

    private static boolean inclinedBassChordBeam(byte[] gray, byte[] raw, int width, int height,
            List<List<Component>> attacks, float gap) {
        float firstY = attacks.get(0).get(0).centerY();
        int top = Math.round(firstY + gap * .87f), bottom = Math.round(firstY + gap * 3.9f);
        if (top < 0 || bottom >= height) return false;
        var samples = new ArrayList<InclinedRailPoint>(9);
        float previous = attacks.get(0).get(0).centerX();
        for (int i = 1; i < attacks.size(); i++) {
            var chord = attacks.get(i);
            var a = chord.get(0);
            var b = chord.get(1);
            var c = chord.get(2);
            float dx = c.centerX() - previous;
            if (dx < gap * 1.85f || dx > gap * 2.8f
                    || chord.stream().anyMatch(h -> Math.abs(h.centerX() - c.centerX()) > gap * .2f)
                    || b.centerY() - a.centerY() < gap * .76f || b.centerY() - a.centerY() > gap * 1.65f
                    || c.centerY() - b.centerY() < gap * .76f || c.centerY() - b.centerY() > gap * 1.65f)
                return false;
            for (float fraction : new float[] {.25f, .5f, .75f}) {
                int x = Math.round(previous - gap * .50f + dx * fraction);
                float raised = singleBassRailAt(gray, width, x, top, bottom, gap);
                float original = singleBassRailAt(raw, width, x, top, bottom, gap);
                if (!Float.isFinite(raised) || !Float.isFinite(original) || Math.abs(raised - original) > gap * .15f)
                    return false;
                samples.add(new InclinedRailPoint(x, (raised + original) * .5f));
            }
            previous = c.centerX();
        }
        var first = samples.get(0);
        var last = samples.get(samples.size() - 1);
        float slope = (last.y() - first.y()) / (last.x() - first.x());
        if (slope < -.42f || slope > -.13f) return false;
        for (var p : samples)
            if (Math.abs(p.y() - first.y() - slope * (p.x() - first.x())) > gap * .18f) return false;
        for (var attack : attacks) {
            var lower = attack.get(attack.size() - 1);
            int expected = Math.round(lower.centerX() - gap * .50f);
            int radius = Math.max(2, Math.round(gap * .20f));
            int flank = Math.max(4, Math.round(gap * .29f));
            boolean proved = false;
            for (int x = expected - radius; x <= expected + radius; x++) {
                int end = Math.round(first.y() + slope * (x - first.x()) - gap * .46f);
                if (x - flank < 0 || x + flank >= width || end >= height
                        || !bassChordShaft(gray, raw, width, x, attack, end, flank, gap)) continue;
                proved = true;
                break;
            }
            if (!proved) return false;
        }
        return true;
    }

    static float singleBassRailAt(byte[] ink, int width, int x, int top, int bottom, float gap) {
        return singleBassRailAt(ink, width, x, top, bottom, gap, 1.04f);
    }

    private static float singleBassRailAt(
            byte[] ink, int width, int x, int top, int bottom, float gap, float maximumThickness) {
        return singleBassRailAt(ink, width, x, top, bottom, gap, maximumThickness, 155);
    }

    private static float singleBassRailAt(
            byte[] ink, int width, int x, int top, int bottom, float gap, float maximumThickness, int threshold) {
        if (x < 0 || x >= width) return Float.NaN;
        float center = Float.NaN;
        for (int y = top; y <= bottom;) {
            if ((ink[y * width + x] & 255) >= threshold) {
                y++;
                continue;
            }
            int start = y++;
            while (y <= bottom && (ink[y * width + x] & 255) < threshold) y++;
            int thickness = y - start;
            if (thickness < gap * .33f) continue;
            if (Float.isFinite(center) || thickness > gap * maximumThickness || start == top || y > bottom)
                return Float.NaN;
            center = (start + y - 1) * .5f;
        }
        return center;
    }

    static boolean bassChordShaft(byte[] gray, byte[] raw, int width, int x, List<Component> attack,
            int end, int flank, float gap) {
        return bassChordShaft(gray, raw, width, x, attack, end, flank, gap, .32f);
    }

    static boolean bassChordShaft(byte[] gray, byte[] raw, int width, int x, List<Component> attack,
            int end, int flank, float gap, float headInset) {
        Component lower = attack.get(attack.size() - 1);
        int start = Math.round(lower.centerY() + gap * .40f);
        if (end - start < gap * 1.30f || end - start > gap * 5f
                || !bassShaftContrast(gray, raw, width, x, start, end, flank, true, .51f, gap * 1.55f)) return false;
        for (int i = 1; i < attack.size(); i++) {
            var above = attack.get(i - 1);
            var below = attack.get(i);
            if (Math.abs(x - above.minX()) > gap * .32f || Math.abs(x - below.minX()) > gap * .32f
                    || !bassShaftContrast(gray, raw, width, x, Math.round(above.centerY() + gap * headInset),
                            Math.round(below.centerY() - gap * headInset), flank, false, .53f, gap * .36f)) return false;
        }
        return true;
    }

    static boolean bassShaftContrast(byte[] gray, byte[] raw, int width, int x, int first, int last,
            int flank, boolean bothSides, float required, float interruption) {
        int hits = 0, hole = 0;
        for (int y = first; y <= last; y++) {
            int at = y * width + x;
            if (bassShaftContrast(gray, at, flank, bothSides) && bassShaftContrast(raw, at, flank, bothSides)) {
                hits++;
                hole = 0;
            } else if (++hole > interruption) return false;
        }
        return hits >= (last - first + 1) * required;
    }

    static boolean bassShaftContrast(byte[] ink, int pixel, int flank, boolean bothSides) {
        int core = Math.min(ink[pixel] & 255, Math.min(ink[pixel - 1] & 255, ink[pixel + 1] & 255));
        int paper = ink[pixel - flank] & 255;
        if (bothSides) paper = Math.min(paper, ink[pixel + flank] & 255);
        return core < 225 && paper - core >= 7;
    }

    static boolean regularDenseBeamHead(ScoreNoteEvent note) {
        return note.augmentationDots() == 0 && ordinaryBeamHead(note);
    }

    static boolean ordinaryBeamHead(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !note.crossStaffBeam() && note.tupletDivisor() == 1
                && note.leadingRestBeats() == 0 && note.followingRestBeats() == 0
                && (note.articulations() & NoteOrnament.GRACE) == 0;
    }

    private static int adjacentTripleBeamHead(
            List<DetectedNote> printed, List<ScoreNoteEvent> voiced, int index, int side, float gap) {
        var owner = voiced.get(index);
        var head = printed.get(index).head();
        for (int i = index + side; i >= 0 && i < voiced.size() && Math.abs(i - index) <= 7; i += side) {
            var note = voiced.get(i);
            if (note.measureIndex() != owner.measureIndex() || note.staffIndex() != owner.staffIndex()
                    || note.staffCount() != owner.staffCount()) continue;
            var other = printed.get(i).head();
            float advance = (other.centerX() - head.centerX()) * side;
            if (advance < gap * .25f) continue;
            return advance >= gap * 1.1f && advance <= gap * 2.7f && other.centerY() - head.centerY() >= gap
                    && regularDenseBeamHead(note) && note.unbeamedDurationBeats() == 0
                    && note.beamCount() == 3 && note.stemDirection() == -1 ? i : -1;
        }
        return -1;
    }

    private static boolean ownsInclinedTripleBeam(
            byte[] ink, int w, int h, Component left, Component head, Component right, float gap) {
        int[] a = directionalVoiceShaft(ink, w, h, left, gap, 1);
        int[] b = directionalVoiceShaft(ink, w, h, right, gap, 1);
        int[] own = directionalVoiceShaft(ink, w, h, head, gap, 1);
        if (a == null || b == null || own == null || b[0] <= a[0] || own[0] <= a[0] || own[0] >= b[0]
                || own[1] - head.centerY() < gap * 4
                || !WideTripleBeamInk.provesInclinedDownstemTriple(ink, w, h, a, b, gap)) return false;
        int flank = Math.round(gap * .28f), start = Math.round(head.centerY() + gap * .4f);
        for (int x = own[0] - 1; x <= own[0] + 1; x++) {
            float tip = a[1] + (b[1] - a[1]) * (x - a[0]) / (float) (b[0] - a[0]);
            int neck = Math.round(tip - gap * 2.4f);
            int end = Math.round(tip - gap * .07f);
            if (x - flank < 0 || x + flank >= w || start < 0 || end >= h
                    || tip - head.centerY() < gap * 7.5f || tip - head.centerY() > gap * 10.5f) continue;
            int inkRows = 0, thinRows = 0, blankRun = 0;
            for (int y = start; y <= neck; y++) {
                int row = y * w;
                if ((ink[row + x] & 255) < 170) {
                    inkRows++;
                    if ((ink[row + x - flank] & 255) >= 170 && (ink[row + x + flank] & 255) >= 170)
                        thinRows++;
                    blankRun = 0;
                } else if (++blankRun > Math.round(gap * .26f)) {
                    break;
                }
            }
            int samples = neck - start + 1;
            if (inkRows < samples * .90f || thinRows < samples * .5f
                    || blankRun > Math.round(gap * .26f)) continue;
            int tail = 0;
            for (int y = Math.round(tip - gap * .25f); y <= end; y++)
                if ((ink[y * w + x] & 255) < 170) tail++;
            int[] terminal = {x, Math.round(tip), 1};
            if (tail >= 3 && !WideTripleBeamInk.hasInclinedFourthRail(ink, w, h, a, terminal, gap)
                    && !WideTripleBeamInk.hasInclinedFourthRail(ink, w, h, terminal, b, gap)) return true;
        }
        return false;
    }

    // Independent sustains can share the same x column. Only reconcile the
    // pair on a proved common shaft with a dot beside each filled head.
    private static void recoverSpaceChordDots(List<DetectedNote> notes, byte[] labels,
            byte[] gray, byte[] raw, int w, int h) {
        for (int i = 0; i < notes.size(); i++) {
            var upper = notes.get(i);
            var a = upper.event();
            if (!spaceQuarterMember(a) || a.beamCount() != 0 || a.unbeamedDurationBeats() != 1) continue;
            float gap = upper.staffGap();
            for (int j = Math.max(0,i-6); j < Math.min(notes.size(),i+7); j++) {
                var lower = notes.get(j);
                var b = lower.event();
                if (b.staffStep() >= a.staffStep() || !spaceQuarterMember(b)
                        || a.measureIndex() != b.measureIndex() || a.staffIndex() != b.staffIndex()
                        || a.staffCount() != b.staffCount() || b.beamCount() > 2
                        || b.beamCount() == 0 && (b.unbeamedDurationBeats() != 1
                                || a.augmentationDots() == 1 && b.augmentationDots() == 1)
                        || Math.abs(lower.head().centerX()-upper.head().centerX()) > .48f*gap) continue;
                float g = 2*(lower.head().centerY()-upper.head().centerY())/(a.staffStep()-b.staffStep());
                if (Math.abs(g-gap) > .15f*gap || !DottedOpenChordInk.pairedSpaceDots(labels,gray,raw,w,h,
                        (upper.head().centerX()+lower.head().centerX())*.5f,upper.head().centerY(),lower.head().centerY(),g))
                    continue;
                notes.set(i, new DetectedNote(a.withBeamDotsAndStem(0,1,-1,1),upper.head(),upper.staffGap()));
                notes.set(j, new DetectedNote(b.withBeamDotsAndStem(0,1,-1,1),lower.head(),lower.staffGap()));
                break;
            }
        }
    }

    private static boolean spaceQuarterMember(ScoreNoteEvent event) {
        return (event.staffStep() & 1) != 0 && event.stemDirection() <= 0 && event.augmentationDots() <= 1
                && event.kind() == ScoreNoteEvent.Kind.PITCHED && event.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !event.crossStaffBeam() && event.tupletDivisor() == 1 && !ScoreNoteTiming.grace(event);
    }

    /** Retain a line-note dot whose lower edge joins the staff rule beside a proved chord. */
    static void recoverRuleTouchingChordDots(
            List<DetectedNote> notes, byte[] labels, byte[] gray, byte[] original, int w, int h) {
        if (gray == null || original == null || original.length != gray.length || original == gray) return;
        recoverSpaceChordDots(notes,labels,gray,original,w,h);
        for (int i = 0; i < notes.size(); i++) {
            var upper = notes.get(i);
            if (!singleBeamChordDotMember(upper.event(), 0)) continue;
            float gap = upper.staffGap();
            for (int j = Math.max(0, i - 6); j < Math.min(notes.size(), i + 7); j++) {
                var lower = notes.get(j);
                var a = upper.event();
                var b = lower.event();
                float separation = lower.head().centerY() - upper.head().centerY();
                if (separation < gap * 1.15f || separation > gap * 4.3f
                        || Math.abs(lower.head().centerX() - upper.head().centerX()) > gap * .18f
                        || a.measureIndex() != b.measureIndex() || a.staffIndex() != b.staffIndex()
                        || a.staffCount() != b.staffCount() || !singleBeamChordDotMember(b, 1)) continue;
                float decoded = ruleTouchingChordDot(gray, w, h, upper.head(), lower.head(), gap);
                float printed = ruleTouchingChordDot(original, w, h, upper.head(), lower.head(), gap);
                if (decoded < 0 || printed < 0 || Math.abs(decoded - printed) > gap * .2f) continue;
                notes.set(i, new DetectedNote(a.withBeamDotsAndStem(1, 1, a.stemDirection()), upper.head(), upper.staffGap()));
                break;
            }
        }
    }

    /** Resolve a displaced lower dot independently of an adjacent upper flag. */
    static void recoverDisplacedLowerVoiceDots(
            List<DetectedNote> heads, List<ScoreNoteEvent> notes, byte[] prepared, byte[] original, int width, int height) {
        if (original == prepared || !sameRaster(prepared, original)) return;
        for (int i = 0; i < notes.size(); i++) {
            var lower = heads.get(i);
            var note = notes.get(i);
            float gap = lower.staffGap();
            if (gap < 9 || gap > 28 || note.staffCount() != 1 || note.stemDirection() != 1
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED || note.augmentationDots() != 0
                    || note.visualSize() != ScoreNoteEvent.VisualSize.FULL || note.tupletDivisor() != 1
                    || note.beamCount() > 1 || note.beamCount() == 0 && note.unbeamedDurationBeats() != 1
                    || NoteOrnament.tremoloBeams(note.articulations()) != 0
                    || (note.articulations() & NoteOrnament.GRACE) != 0) continue;
            for (int j = Math.max(0, i - 4); j < Math.min(notes.size(), i + 5); j++) {
                var upper = heads.get(j);
                var peer = notes.get(j);
                float dx = upper.head().centerX() - lower.head().centerX();
                float dy = lower.head().centerY() - upper.head().centerY();
                if (peer.measureIndex() != note.measureIndex() || peer.staffCount() != 1
                        || peer.stemDirection() != -1 || peer.beamCount() != 1 || peer.augmentationDots() != 1
                        || dx < gap * 1.25f || dx > gap * 1.95f
                        || dy < gap * 2.0f || dy > gap * 5.0f) continue;
                if (note.beamCount() == 0) {
                    if (directionalVoiceShaft(prepared, width, height, lower.head(), gap, -1) == null
                            || directionalVoiceShaft(original, width, height, lower.head(), gap, -1) == null)
                        continue;
                } else if (!unflaggedDisplacedUpstem(prepared, width, height, lower.head(), upper.head(), gap)
                        || !unflaggedDisplacedUpstem(original, width, height, lower.head(), upper.head(), gap)) {
                    continue;
                }
                var cleaned = sharedDisplacedDotColumn(prepared, width, height, upper.head(), lower.head(), gap);
                var printed = sharedDisplacedDotColumn(original, width, height, upper.head(), lower.head(), gap);
                if (cleaned == null || printed == null
                        || Math.abs(cleaned.centerX() - printed.centerX()) > gap * .17f
                        || Math.abs(cleaned.centerY() - printed.centerY()) > gap * .17f) continue;
                notes.set(i, note.withBeamDotsAndStem(0, 1, 1, 1));
                break;
            }
        }
    }

    private static boolean unflaggedDisplacedUpstem(byte[] ink, int width, int height,
            Component lower, Component upper, float gap) {
        var up = directionalVoiceShaft(ink, width, height, lower, gap, -1);
        var down = directionalVoiceShaft(ink, width, height, upper, gap, 1);
        if (up == null || down == null || up[1] < 1 || up[1] + gap * 1.25f >= height
                || lower.centerY() - up[1] < gap * 2.7f
                || lower.centerY() - up[1] > gap * 4.0f) return false;
        int left = up[0] + Math.max(2, Math.round(gap * .17f));
        int right = Math.min(down[0] - Math.max(2, Math.round(gap * .12f)),
                up[0] + Math.round(gap * .45f));
        if (left < 0 || right >= width || right <= left) return false;
        int bridges = 0;
        for (int y = up[1]; y <= up[1] + Math.round(gap * 1.25f); y++) {
            int blocked = 0;
            for (int x = left; x <= right; x++) {
                if ((ink[y * width + x] & 255) < 145) blocked++;
            }
            if (blocked >= Math.max(2, right - left)
                    && !FlagRootStaffRule.matches(ink, width, height, y, up[0], gap, 145)
                    && ++bridges >= 2) return false;
        }
        return true;
    }

    private static Component sharedDisplacedDotColumn(
            byte[] ink, int width, int height, Component upper, Component lower, float gap) {
        for (var topDot : DetachedDotEvidence.findDarkDotComponents(ink, width, height, upper, gap)) {
            if (!FloatingTremoloPairs.floatingSmallDot(topDot, gap) || Math.abs(topDot.centerY() - upper.centerY()) > gap * .67f
                    || topDot.centerX() - upper.centerX() > gap * 1.62f) continue;
            int left = Math.max(0, Math.round(topDot.centerX() - gap * .55f));
            int right = Math.min(width - 1, Math.round(topDot.centerX() + gap * .55f));
            int top = Math.max(0, Math.round(lower.centerY() - gap));
            int bottom = Math.min(height - 1, Math.round(lower.centerY() + gap));
            for (var dot : DetachedDotEvidence.darkDotComponentsInBox(ink, width, left, right, top, bottom, gap, 145)) {
                if (FloatingTremoloPairs.floatingSmallDot(dot, gap) && Math.abs(dot.centerX() - topDot.centerX()) <= gap * .19f
                        && Math.abs(dot.centerY() - lower.centerY()) <= gap * .66f) return dot;
            }
        }
        return null;
    }

    private static boolean singleBeamChordDotMember(ScoreNoteEvent note, int dots) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && !note.crossStaffBeam()
                && note.beamCount() == 1 && note.stemDirection() >= 0 && note.augmentationDots() == dots
                && (note.articulations() & NoteOrnament.GRACE) == 0;
    }

    private static float ruleTouchingChordDot(
            byte[] ink, int w, int h, Component upper, Component lower, float gap) {
        var topShaft = directionalVoiceShaft(ink, w, h, upper, gap, -1);
        var bottomShaft = directionalVoiceShaft(ink, w, h, lower, gap, -1);
        if (topShaft == null || bottomShaft == null || Math.abs(topShaft[0] - bottomShaft[0]) > gap * .22f
                || Math.abs(topShaft[1] - bottomShaft[1]) > gap * .22f) return -1;
        Component lowerDot = null;
        for (var dot : DetachedDotEvidence.findDarkDotComponents(ink, w, h, lower, gap)) {
            if (!FloatingTremoloPairs.floatingSmallDot(dot, gap) || dot.centerX() - lower.maxX() > gap * 1.55f
                    || Math.abs(dot.centerY() - lower.centerY()) > gap * .65f) continue;
            if (lowerDot != null) return -1;
            lowerDot = dot;
        }
        if (lowerDot == null) return -1;
        int x = Math.round(lowerDot.centerX()), y = Math.round(upper.centerY());
        int leftRule = Math.round(x - gap * .95f), rightRule = Math.round(x + gap * 1.65f);
        int flank = Math.round(gap * .42f);
        if (leftRule < 0 || rightRule >= w || y < gap * 1.6f || y + gap >= h) return -1;
        int rule = -1;
        for (int row = Math.round(y - gap * .25f); row <= Math.round(y + gap * .16f); row++) {
            if (staffRuleFlank(ink, w, row, leftRule, x - flank)
                    && staffRuleFlank(ink, w, row, x + flank, rightRule)) {
                rule = row;
                break;
            }
        }
        if (rule < 0) return -1;
        int nearRows = 0, centerRows = 0, widest = 0;
        int coreWidth = Math.round(gap * .24f);
        for (int row = rule - 1; row >= Math.round(rule - gap * .64f); row--) {
            if ((ink[row * w + x] & 255) >= 135) break;
            int left = x, right = x;
            while (left > x - flank && (ink[row * w + left - 1] & 255) < 135) left--;
            while (right < x + flank && (ink[row * w + right + 1] & 255) < 135) right++;
            int span = right - left + 1;
            if (left == x - flank || right == x + flank || span > gap * .52f) return -1;
            widest = Math.max(widest, span);
            nearRows++;
            if (span >= coreWidth) centerRows++;
        }
        return nearRows >= gap * .29f && centerRows >= gap * .2f && widest >= gap * .28f
                ? lowerDot.centerX() : -1;
    }

    private static boolean staffRuleFlank(byte[] ink, int width, int row, int first, int last) {
        int dark = 0;
        for (int x = first; x <= last; x++)
            if ((ink[row * width + x] & 255) < 160) dark++;
        return dark >= (last - first + 1) * .78f;
    }

    // A crossing line can extend the apparent shaft on one exposure.
    // Require both columns to reach the fragment and one to end inside it.
    static boolean crossedHalfTip(int[] stem, int[] original, float x, float y, float gap) {
        float shortEnd = Math.min(stem[1], original[1]);
        float longEnd = Math.max(stem[1], original[1]);
        return Math.abs(x - stem[0]) < .35f * gap && Math.abs(x - original[0]) < .35f * gap
                && Math.abs(shortEnd - y) < .4f * gap && longEnd - y < gap;
    }

    // Compare the two diagonal light pockets to their immediate rims. A
    // single pale spot where a beam meets a shaft cannot establish a half.
    static boolean pairedOpenCore(byte[] gray, byte[] raw, int w, float x, float y, float g, boolean beamed) {
        if (!beamed && LedgerShaftOwnership.ledgerAperture(gray, raw, w, x, y, g)) return true;
        int radius = Math.round(.46f*g), required = Math.max(3, Math.round(.025f*g*g));
        for (int side = -1; side <= 1; side += 2) {
            int count = 0;
            for (int dy = Math.round(.12f*g); dy <= radius && count < required; dy++)
                for (int dx = Math.round(.1f*g); dx <= Math.round(.48f*g); dx++) {
                    int at = (Math.round(y) - side*dy)*w + Math.round(x) + side*dx;
                    int a = gray[at] & 255, b = raw[at] & 255;
                    if (a < 70 || b < 50) continue;
                    int edges = 0;
                    for (int i = 0; i < 4; i++) {
                        int stride = i == 0 ? -1 : i == 1 ? 1 : i == 2 ? -w : w;
                        for (int d = 1; d <= radius; d++) {
                            int k = at + d*stride;
                            if ((gray[k] & 255) + 42 <= a && (raw[k] & 255) + 28 <= b) {
                                edges++;
                                break;
                            }
                        }
                    }
                    if (edges == 4) count++;
                }
            if (count < required) return false;
        }
        return true;
    }

    // A rule crossing at the tip of a hollow note's shaft may look like
    // a flagged attack. The opposite staff must corroborate both columns.
    static boolean sharedHalfShaft(List<DetectedNote> notes, List<DetectedNote> group,
            byte[] gray, byte[] raw, int w, int h) {
        DetectedNote chip = null;
        int halves = 0;
        for (var n : group) {
            var e = n.event();
            if (e.kind() != ScoreNoteEvent.Kind.PITCHED || e.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || e.augmentationDots() != 0 || e.tupletDivisor() != 1 || e.crossStaffBeam()
                    || e.leadingRestBeats() != 0 || e.followingRestBeats() != 0) return false;
            if (e.unbeamedDurationBeats() == 2 && e.beamCount() == 0) halves++;
            if (e.beamCount() >= 2 && e.stemDirection() == 0 && n.head().area() < .5f*n.staffGap()*n.staffGap()
                    && !e.tiedFromPrevious() && e.boundaryTies() == 0 && e.articulations() == 0
                    && e.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY) chip = n;
        }
        if (chip == null || halves < 2 || !sameRaster(gray, raw) || gray == raw) return false;
        var upper = new ArrayList<DetectedNote>();
        var lower = new ArrayList<DetectedNote>();
        boolean tip = false;
        for (var n : group) {
            if (n == chip) continue;
            float g = n.staffGap();
            var c = n.head();
            if (g < 10 || g > 32 || c.area() < .85f*g*g || n.event().beamCount() > 1
                    || n.event().stemDirection() > 0 || n.event().staffStep() < 4) return false;
            (n.event().staffIndex() == 0 ? upper : lower).add(n);
            if (n.event().unbeamedDurationBeats() == 2) continue;
            if (c.centerX() < 2*g || c.centerX() + 2*g >= w || c.centerY() < 2*g || c.centerY() + 2*g >= h
                    || !LedgerShaftOwnership.ledgerAperture(gray, raw, w, c.centerX(), c.centerY(), g)) return false;
            var stem = attachedRawStem(gray,w,h,c,g);
            var second = attachedRawStem(raw,w,h,c,g);
            if (stem == null || second == null || Math.min(stem[1], second[1]) < c.centerY() + 3*g
                    || Math.abs(stem[0] - second[0]) > g*.2f) return false;
            if (n.event().beamCount() == 0) {
                if (Math.abs(stem[1] - second[1]) > .3f*g) return false;
            } else if (n.event().staffIndex() == chip.event().staffIndex()
                    && crossedHalfTip(stem, second, chip.head().centerX(), chip.head().centerY(), g)) {
                tip = true;
            } else return false;
        }
        if (!tip || upper.size() != 2 || lower.size() != 2) return false;
        float g = chip.staffGap();
        if (upper.get(1).head().centerX() - upper.get(0).head().centerX() < 4*g
                || Math.abs(upper.get(0).head().centerX() - lower.get(0).head().centerX()) > g
                || Math.abs(upper.get(1).head().centerX() - lower.get(1).head().centerX()) > g) return false;
        notes.remove(chip);
        for (var n : group) if (n != chip && n.event().unbeamedDurationBeats() != 2)
            notes.set(notes.indexOf(n),new DetectedNote(n.event().withBeamAndStem(0,-1,2),n.head(),n.staffGap()));
        return true;
    }

    // A displaced second can survive as a single component when a staff or
    // ledger line divides one counter. Read its value from both ovals and
    // their shared shaft, never from the dark centre of the combined box.
    static boolean sharedHalfShaft(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, List<Component> pair, float gap) {
        if (pair.size() != 2 || gray == raw || !sameRaster(gray, raw) || gap < 9) return false;
        Component left = pair.get(0), right = pair.get(1);
        if (Math.abs(left.centerY() - right.centerY()) > .68f * gap
                || right.centerX() - left.centerX() < .86f * gap
                || right.centerX() - left.centerX() > 1.43f * gap) return false;
        for (var part : pair)
            if (!FilledHeadContours.printedOpenOval(labels, raw, width, height, part, gap)
                    || !HollowChordRecovery.enclosedHollowInk(raw, width, part, true)
                    || !HollowChordRecovery.enclosedHollowInk(gray, width, part, true)) return false;
        int joint = (left.maxX() + right.minX()) / 2;
        for (var part : pair) {
            int[] a = attachedRawStem(raw, width, height, part, gap);
            int[] b = attachedRawStem(gray, width, height, part, gap);
            int direction = part == left ? -1 : 1;
            if (a == null || b == null || a[2] != direction || b[2] != direction
                    || Math.abs(a[0] - joint) > gap * .18f || Math.abs(b[0] - joint) > gap * .18f
                    || Math.abs(a[1] - b[1]) > gap * .20f || (a[1] - part.centerY()) * direction < gap * 2.45f)
                continue;
            Component peer = part == left ? right : left;
            if (attachedRawStem(raw, width, height, peer, gap) == null
                    && attachedRawStem(gray, width, height, peer, gap) == null) return true;
        }
        return false;
    }
}
