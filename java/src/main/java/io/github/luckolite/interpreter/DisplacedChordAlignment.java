// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.CompactLedgerSteps.darkAttackShaft;
import static io.github.luckolite.interpreter.SingleShaftChords.directionalVoiceShaft;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class DisplacedChordAlignment {
    private DisplacedChordAlignment() {}

    // In large print the semantic seam between two open heads may sit a pixel
    // outside the central stem. Demand a sustained two-column core on the ink.
    private static boolean insetHalfStem(DetectedNote a, DetectedNote b, byte[] gray,
            int width, int height, float gap) {
        if (gap < 18 || a.event().unbeamedDurationBeats() != ScoreNoteEvent.DURATION_HALF
                || b.event().unbeamedDurationBeats() != ScoreNoteEvent.DURATION_HALF
                || a.event().beamCount() != 0 || b.event().beamCount() != 0
                || a.event().stemDirection() * b.event().stemDirection() < 0) return false;
        int center = Math.round((a.head().centerX() + b.head().centerX()) * .5f);
        int length = Math.round(1.8f * gap), margin = Math.round(.12f * gap);
        for (int side : new int[] {-1, 1}) {
            int edge = side < 0 ? Math.min(a.head().minY(), b.head().minY()) : Math.max(a.head().maxY(), b.head().maxY());
            if (edge + side * length < 0 || edge + side * length >= height) continue;
            for (int x = Math.max(0, center - margin); x < Math.min(width - 1, center + margin); x++) {
                int misses = 0;
                for (int d = 1; d <= length; d++) {
                    int p = (edge + side * d) * width + x;
                    if (Math.max(gray[p] & 255, gray[p + 1] & 255) >= 115 && ++misses > .06f * length) break;
                }
                if (misses <= .06f * length) return true;
            }
        }
        return false;
    }

    // An isolated chip smaller than a full head cannot borrow a staff line as a beam.
    // Demand the complete paired attacks, and preserve any independent stem or grace.
    private static void excludeUnstemmedChips(List<DetectedNote> notes, byte[] gray, byte[] raw, int w, int h) {
        if (gray == null || raw == null || notes.size() < 4) return;
        Map<Integer, List<DetectedNote>> measures = new HashMap<>();
        for (var n : notes) if (n.event().staffCount() == 2)
            measures.computeIfAbsent(n.event().measureIndex(), k -> new ArrayList<>()).add(n);
        for (var group : measures.values()) {
            if (group.size() == 4) pairedHollowValues(notes, group, gray, raw, w, h);
            if (group.size() == 5 && BassDyadRecovery.sharedHalfShaft(notes, group, gray, raw, w, h)) continue;
            if (group.size() < 5 || group.size() > 8) continue;
            var upper = new ArrayList<DetectedNote>();
            var lower = new ArrayList<DetectedNote>();
            var chips = new ArrayList<DetectedNote>();
            for (var n : group) {
                var e = n.event();
                float g = n.staffGap();
                var c = n.head();
                if (e.kind() != ScoreNoteEvent.Kind.PITCHED || e.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || e.augmentationDots() != 0 || e.tupletDivisor() > 1 || e.crossStaffBeam()) break;
                if (e.unbeamedDurationBeats() == ScoreNoteEvent.DURATION_HALF && e.beamCount() == 0
                        && e.staffStep() > 8 && c.area() > .85f * g * g) {
                    (e.staffIndex() == 0 ? upper : lower).add(n);
                } else if (e.stemDirection() == 0 && e.unbeamedDurationBeats() <= 1 && e.staffIndex() == 0
                        && c.maxX() - c.minX() < g && c.maxY() - c.minY() < g && c.area() < .55f * g * g
                        && e.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
                    chips.add(n);
                } else break;
            }
            if (upper.size() != 2 || lower.size() != 2 || group.size() != 4 + chips.size()) continue;
            upper.sort(Comparator.comparingDouble(n -> n.head().centerX()));
            lower.sort(Comparator.comparingDouble(n -> n.head().centerX()));
            float gap = upper.get(0).staffGap();
            if (upper.get(1).head().centerX() - upper.get(0).head().centerX() < 4 * gap
                    || Math.abs(upper.get(0).head().centerX() - lower.get(0).head().centerX()) > gap
                    || Math.abs(upper.get(1).head().centerX() - lower.get(1).head().centerX()) > gap) continue;
            for (var n : chips) {
                if (attachedRawStem(gray, w, h, n.head(), n.staffGap()) == null
                        && attachedRawStem(raw, w, h, n.head(), n.staffGap()) == null)
                    notes.remove(n);
            }
        }
    }

    // The same two attacks on both staves can have different apparent values
    // when a rule or a slur fills a counter. Require each note to own its
    // hollow body and downstem before using the other staff as corroboration.
    private static void pairedHollowValues(List<DetectedNote> notes, List<DetectedNote> group,
            byte[] gray, byte[] raw, int width, int height) {
        if (gray == raw || !RasterEvidence.sameRaster(gray, raw) || gray.length != (long) width * height) return;
        int halves = 0;
        for (var n : group) {
            var e = n.event();
            if (e.kind() != ScoreNoteEvent.Kind.PITCHED || e.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || e.augmentationDots() != 0 || e.tupletDivisor() != 1 || e.crossStaffBeam()
                    || e.stemDirection() > 0 || e.beamCount() > 2 || e.unbeamedDurationBeats() > 2
                    || e.leadingRestBeats() > 0 || e.followingRestBeats() > 0) return;
            if (e.unbeamedDurationBeats() == 2 && e.beamCount() == 0) halves++;
        }
        if (halves == 0 || halves == 4) return;
        group.sort(Comparator.comparingDouble(n -> n.head().centerX()));
        float gap = group.get(0).staffGap();
        if (group.get(2).head().centerX() - group.get(1).head().centerX() < 4 * gap) return;
        for (int i = 0; i < 4; i += 2) {
            var a = group.get(i);
            var b = group.get(i + 1);
            if (a.event().staffIndex() == b.event().staffIndex() || b.head().centerX() - a.head().centerX() > gap)
                return;
        }
        for (var n : group) {
            var c = n.head();
            float g = n.staffGap();
            if (!(g >= 10 && g <= 30) || c.area() < g*g*.85f || c.area() > g*g*2.3f
                    || c.centerX() < 2*g || c.centerX() + 2*g >= width
                    || c.centerY() < 2*g || c.centerY() + 2*g >= height) return;
            var stem = attachedRawStem(gray, width, height, c, g);
            var other = attachedRawStem(raw, width, height, c, g);
            if (stem == null || other == null || stem[2] != 1 || other[2] != 1
                    || Math.abs(stem[0] - other[0]) > .25f*g
                    || Math.min(stem[1], other[1]) < c.centerY() + 2.9f*g
                    || Math.max(stem[1], other[1]) > c.centerY() + 6.5f*g) return;
            if (!BassDyadRecovery.pairedOpenCore(gray, raw, width, c.centerX(), c.centerY(), g, n.event().beamCount() != 0))
                return;
        }
        for (var n : group)
            if (n.event().unbeamedDurationBeats() != 2 || n.event().beamCount() != 0)
                notes.set(notes.indexOf(n), new DetectedNote(n.event().withBeamAndStem(0, -1, 2), n.head(), n.staffGap()));
    }

    /**
     * Adjacent chord pitches can occupy opposite sides of one shared stem even when segmentation
     * returns two separate components. Their horizontal offset is engraving, not an extra attack
     * between the surrounding eighth notes.
     */
    private static List<DetectedNote> alignDisplacedSeconds(
            List<DetectedNote> source, byte[] gray, int width, int height) {
        return alignDisplacedSeconds(source, gray, width, height, null, null, null);
    }

    static List<DetectedNote> alignDisplacedSeconds(
            List<DetectedNote> source, byte[] gray, int width, int height,
            IdentityHashMap<Component, Component> separateAttacks, byte[] labels, byte[] raw) {
        if (gray == null) return source;
        List<DetectedNote> result = new ArrayList<>(source);
        excludeUnstemmedChips(result, gray, raw, width, height);
        for (int i = 0; i < result.size(); i++)
            for (int j = i + 1; j < result.size(); j++) {
                DetectedNote a = result.get(i), b = result.get(j);
                if (a.event().measureIndex() != b.event().measureIndex()
                        || a.event().staffIndex() != b.event().staffIndex()
                        || a.event().staffCount() != b.event().staffCount()
                        || Math.abs(a.event().staffStep() - b.event().staffStep()) != 1) continue;
                float gap = (a.staffGap() + b.staffGap()) * .5f,
                        dx = Math.abs(a.head().centerX() - b.head().centerX());
                boolean whole =
                        a.event().unbeamedDurationBeats() == ScoreNoteEvent.DURATION_WHOLE
                                && b.event().unbeamedDurationBeats() == ScoreNoteEvent.DURATION_WHOLE;
                if (dx < gap * .9f
                        || dx > gap * (whole ? 2.2f : 1.8f)
                        || Math.abs(a.head().centerY() - b.head().centerY()) > gap * .75f) continue;
                // Opposite stems can meet between two heads without sharing
                // a rhythmic value. Preserve the two centres for voice ownership.
                if (a.event().staffCount() == 2 && a.event().staffIndex() == 0 && dx <= gap * 1.35f) {
                    var top = a.head().centerY() < b.head().centerY() ? a : b;
                    var bottom = top == a ? b : a;
                    if (top.event().beamCount() == 0 && bottom.event().beamCount() == 2
                            && darkAttackShaft(top.head(), gray, width, height, gap) == 1
                            && darkAttackShaft(bottom.head(), gray, width, height, gap) == 2) continue;
                }
                var parent = separateAttacks == null ? null : separateAttacks.get(a.head());
                if (parent != null && parent == separateAttacks.get(b.head())) continue;
                if (separateAttacks != null && !separateAttacks.isEmpty() && dx < 1.25f * gap
                        && a.event().beamCount() >= 1 && b.event().beamCount() >= 1
                        && (darkAttackShaft(a.head(), gray, width, height, gap)
                                & darkAttackShaft(b.head(), gray, width, height, gap)) != 0) continue;
                int left = Math.max(a.head().minX(), b.head().minX()) - 1,
                        right = Math.min(a.head().maxX(), b.head().maxX()) + 1;
                boolean singleEighths =
                        a.event().beamCount() == 1 && b.event().beamCount() == 1
                                && a.event().augmentationDots() == 0 && b.event().augmentationDots() == 0;
                boolean touching = left <= right;
                if (!touching && (!singleEighths || left - right > gap * .25f)) continue;
                boolean shared = whole && touching;
                for (int x = Math.max(0, left); x <= Math.min(width - 1, right); x++)
                    for (int direction : new int[] {-1, 1}) {
                        int edge =
                                direction < 0
                                        ? Math.min(a.head().minY(), b.head().minY())
                                        : Math.max(a.head().maxY(), b.head().maxY());
                        int count = 0, samples = 0;
                        // A component boundary can land on the pale edge of a shaft.
                        // Require the adjoining dark core on one consistent side.
                        boolean fringe = touching && !whole && x > 0 && x < width - 1
                                && (x == left || x == right);
                        int inward = x == left ? -1 : 1;
                        for (int k = 1; k <= Math.round(gap * 1.8f); k++) {
                            int y = edge + direction * k;
                            if (y < 0 || y >= height) break;
                            samples++;
                            int p = y * width + x;
                            int ink = gray[p] & 255;
                            // On a resampled edge, evaluate both pixels of the
                            // stroke together. A white seam still separates attacks.
                            if (ink < 165 || fringe && ink < 205
                                    && ink + (gray[p + inward] & 255) < 2 * 165) count++;
                        }
                        if (samples >= gap * 1.6f && count >= samples * .92f) shared = true;
                    }
                if (!shared && touching && dx <= 1.3f * gap)
                    shared = insetHalfStem(a, b, gray, width, height, gap);
                // Opposing voices can place their touching second on opposite sides
                // of two outer shafts. Their offset is also engraving, while the
                // independently printed beams/dots must remain different.
                if (!shared
                        && a.event().beamCount() > 0
                        && b.event().beamCount() > 0
                        && touching
                        && a.event().augmentationDots() != b.event().augmentationDots()) {
                    DetectedNote upper = a.head().centerY() < b.head().centerY() ? a : b;
                    DetectedNote lower = upper == a ? b : a;
                    shared =
                            directionalVoiceShaft(gray, width, height, upper.head(), gap, -1) != null
                                    && directionalVoiceShaft(
                                                    gray, width, height, lower.head(), gap, 1)
                                            != null;
                }
                if (!shared
                        && !(singleEighths
                                && parallelEighthSecond(source, a, b, gray, width, height, gap)))
                    continue;
                float position = Math.min(a.event().positionInMeasure(), b.event().positionInMeasure());
                // A displaced second may share its original column with further chord tones.
                // Move that whole attack together, preserving every tone's independent duration.
                List<Integer> chord = new ArrayList<>();
                for (int index = 0; index < result.size(); index++) {
                    DetectedNote n = result.get(index);
                    ScoreNoteEvent e = n.event();
                    if (e.measureIndex() != a.event().measureIndex()
                            || e.staffIndex() != a.event().staffIndex()
                            || e.staffCount() != a.event().staffCount()) continue;
                    if (index != i
                            && index != j
                            && Math.abs(n.head().centerX() - a.head().centerX()) > gap * .3f
                            && Math.abs(n.head().centerX() - b.head().centerX()) > gap * .3f
                            && !(shared && singleEighths && e.beamCount() == 1 && e.stemDirection() == 0
                                    && e.augmentationDots() == 0 && !e.crossStaffBeam()
                                    && e.staffStep() == Math.min(a.event().staffStep(), b.event().staffStep()) - 2
                                    && n.head().centerY() > Math.max(a.head().centerY(), b.head().centerY()) + gap * .65f
                                    && n.head().centerY() < Math.max(a.head().centerY(), b.head().centerY()) + gap * 1.35f
                                    && n.head().centerX() >= Math.min(a.head().centerX(), b.head().centerX())
                                    && n.head().centerX() <= Math.max(a.head().maxX(), b.head().maxX()))) continue;
                    chord.add(index);
                    position = Math.min(position, e.positionInMeasure());
                }
                var opposed = shared && chord.size() == 3
                        ? opposedChord(labels, gray, raw, width, height, result, chord, a, b, gap) : null;
                for (int index : chord) {
                    DetectedNote n = result.get(index);
                    ScoreNoteEvent e = opposed == null ? n.event() : opposed.assign(n.event(), n.head());
                    result.set(
                            index,
                            new DetectedNote(
                                    new ScoreNoteEvent(
                                                    e.measureIndex(),
                                                    position,
                                                    e.staffStep(),
                                                    e.staffIndex(),
                                                    e.staffCount(),
                                                    e.pageY(),
                                                    e.tiedFromPrevious(),
                                                    e.augmentationDots(),
                                                    e.beamCount(),
                                                    e.writtenAccidental(),
                                                    e.unbeamedDurationBeats(),
                                                    e.tupletDivisor(),
                                                    e.followingRestBeats(),
                                                    e.articulations(),
                                                    e.clefBottomDiatonic(),
                                                    e.crossStaffBeam(),
                                                    e.leadingRestBeats(),
                                                    e.compactOpening(),
                                                    e.octaveShift(),
                                                    e.boundaryTies(),
                                                    e.tupletNormalNotes())
                                            .withStemDirection(e.stemDirection())
                                            .withKind(e.kind())
                                            .withVisualSize(e.visualSize())
                                            .withHarmonicSemitones(e.harmonicSemitones())
                                            .withOpenStringTouch(e.openStringTouch()),
                                    n.head(),
                                    n.staffGap()));
                }
            }
        return result;
    }

    /**
     * Two even beamed voices may displace the lower head of a second to make room for
     * adjacent opposing stems. Confirm both beam rails through another aligned attack.
     */
    private static boolean parallelEighthSecond(
            List<DetectedNote> notes, DetectedNote a, DetectedNote b,
            byte[] gray, int width, int height, float gap) {
        DetectedNote upper = a.head().centerY() < b.head().centerY() ? a : b;
        DetectedNote lower = upper == a ? b : a;
        if (upper.head().centerX() >= lower.head().centerX()
                || upper.event().kind() != ScoreNoteEvent.Kind.PITCHED
                || lower.event().kind() != ScoreNoteEvent.Kind.PITCHED) return false;
        int[] up = directionalVoiceShaft(gray, width, height, upper.head(), gap, -1);
        int[] down = directionalVoiceShaft(gray, width, height, lower.head(), gap, 1);
        if (up == null || down == null || down[0] < up[0] || down[0] - up[0] > gap * .5f)
            return false;

        for (DetectedNote top : notes) {
            float distance = Math.abs(top.head().centerX() - upper.head().centerX());
            if (distance < gap * 2.5f || distance > gap * 7
                    || top.event().measureIndex() != upper.event().measureIndex()
                    || top.event().staffIndex() != upper.event().staffIndex()
                    || top.event().staffCount() != upper.event().staffCount()
                    || top.event().kind() != ScoreNoteEvent.Kind.PITCHED
                    || top.event().augmentationDots() != 0) continue;
            int[] topShaft = directionalVoiceShaft(gray, width, height, top.head(), gap, -1);
            if (!parallelEighthRail(gray, width, height, up, topShaft, gap)) continue;

            for (DetectedNote bottom : notes) {
                if (Math.abs(bottom.head().centerX() - top.head().centerX()) > gap * .3f
                        || bottom.head().centerY() - top.head().centerY() < gap * .4f
                        || bottom.event().measureIndex() != top.event().measureIndex()
                        || bottom.event().staffIndex() != top.event().staffIndex()
                        || bottom.event().staffCount() != top.event().staffCount()
                        || bottom.event().kind() != ScoreNoteEvent.Kind.PITCHED
                        || bottom.event().augmentationDots() != 0) continue;
                int[] bottomShaft = directionalVoiceShaft(gray, width, height, bottom.head(), gap, 1);
                if (parallelEighthRail(gray, width, height, down, bottomShaft, gap)) return true;
            }
        }
        return false;
    }

    static boolean parallelEighthRail(
            byte[] gray, int width, int height, int[] own, int[] other, float gap) {
        if (other == null || Math.abs(own[1] - other[1]) > gap) return false;
        int[] left = own[0] < other[0] ? own : other;
        int[] right = left == own ? other : own;
        int inset = Math.max(1, Math.round(gap * .13f)) * own[2];
        return BeamInkConnectivity.connected(
                gray, width, height, left[0], left[1] - inset, right[0], right[1] - inset, gap);
    }

    // Two independently segmented heads can straddle the same stem seam.
    // A third head intercepts the lower shaft. Verify the connecting ink and
    // require a labeled stem beyond the last filled head before changing time.
    private static OpposedSecond opposedChord(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, List<DetectedNote> notes, List<Integer> chord,
            DetectedNote a, DetectedNote b, float gap) {
        var upper = a.head().centerY() < b.head().centerY() ? a : b;
        var lower = upper == a ? b : a;
        if (upper.event().beamCount() != 1 || upper.event().stemDirection() < 0
                || !RasterEvidence.sameRaster(gray, raw) || !RasterEvidence.sameRaster(gray, labels)) return null;
        DetectedNote end = null;
        for (int index : chord) {
            var n = notes.get(index);
            var e = n.event();
            if (e.augmentationDots() != 0 || e.tupletDivisor() != 1 || e.crossStaffBeam()
                    || e.articulations() != 0) return null;
            if (n == upper) continue;
            if (e.beamCount() != 0 || e.unbeamedDurationBeats() != ScoreNoteEvent.DURATION_QUARTER
                    || e.stemDirection() > 0) return null;
            if (n != lower) end = n;
        }
        if (end == null || Math.abs(end.head().centerX() - lower.head().centerX()) > .25f * gap
                || end.head().centerY() - lower.head().centerY() < .8f * gap
                || end.head().centerY() - lower.head().centerY() > 2.2f * gap) return null;
        var proof = MergedHeadGroups.opposedSecond(labels, gray, raw, width, height, List.of(upper.head(), lower.head()),
                gap, end.head());
        return proof != null && proof.open() == upper.head() ? proof : null;
    }
}
