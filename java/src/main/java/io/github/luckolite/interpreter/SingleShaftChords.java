// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;

final class SingleShaftChords {
    private SingleShaftChords() {}

    private static boolean verifiedInclinedChord(List<DetectedNote> source, List<Integer> group,
            byte[] gray, int width, int height, float gap) {
        DetectedNote outer = source.get(group.get(0));
        for (int i : group)
            if (source.get(i).head().centerY() < outer.head().centerY()) outer = source.get(i);
        int[] owner = StemAttachmentEvidence.attachedRawStem(gray, width, height, outer.head(), gap, 2, 170);
        if (owner == null || owner[2] != -1) return false;
        int top = Math.round(outer.head().centerY()), bottom = top;
        for (int i : group) {
            Component head = source.get(i).head();
            if (Math.abs(head.maxX() - owner[0]) > gap * .28f) return false;
            bottom = Math.max(bottom, Math.round(head.centerY()));
        }
        int joined = 0;
        for (int y = top; y <= bottom; y++) {
            boolean dark = false;
            for (int x = owner[0] - 1; x <= owner[0] + 1; x++)
                if ((gray[y * width + x] & 255) < 170) dark = true;
            if (dark) joined++;
        }
        if (joined < (bottom - top + 1) * .88f) return false;
        for (DetectedNote neighbor : source) {
            var n = neighbor.event();
            float distance = Math.abs(outer.head().centerX() - neighbor.head().centerX());
            if (n.measureIndex() != outer.event().measureIndex() || n.staffIndex() != outer.event().staffIndex()
                    || n.staffCount() != outer.event().staffCount() || n.beamCount() != 1
                    || distance < gap * 1.85f || distance > gap * 5.25f) continue;
            var other = StemAttachmentEvidence.attachedRawStem(gray, width, height, neighbor.head(), gap, 2, 170);
            if (PrintedSingleBeamPath.thickChordBeam(gray, width, height, owner, other, gap)) return true;
        }
        return false;
    }

    // Perspective can move the lower head off a shared stem's vertical
    // projection. Only the outer attack sees the actual beam in this case.
    private static void shareSlopingDyads(List<DetectedNote> notes, int[] next, int first, byte[] labels,
            byte[] gray, byte[] raw, int width, int height) {
        for (int i = first; i >= 0; i = next[i]) {
            var upper = notes.get(i);
            var a = upper.event();
            float gap = upper.staffGap();
            if (a.staffCount() != 1 || a.stemDirection() < 0 || a.beamCount() < 1 || a.beamCount() > 2
                    || a.augmentationDots() != 0 || a.crossStaffBeam() || a.tupletDivisor() != 1
                    || a.kind() != ScoreNoteEvent.Kind.PITCHED || (a.articulations() & NoteOrnament.GRACE) != 0
                    || !(gap >= 8 && gap <= 32)) continue;
            int partner = -1, third = -1;
            for (int j = first; j >= 0; j = next[j]) {
                if (i == j || Math.abs(notes.get(j).head().centerX() - upper.head().centerX()) > gap * .72f) continue;
                if (partner < 0) partner = j;
                else if (third < 0) third = j;
                else {
                    partner = -1;
                    break;
                }
            }
            if (partner < 0) continue;
            if (third >= 0) {
                shareSlopingStack(notes, upper, partner, third, labels, gray, raw, width, height);
                continue;
            }
            var lower = notes.get(partner);
            var b = lower.event();
            int steps = a.staffStep() - b.staffStep();
            if (b.stemDirection() < 0 || b.beamCount() != 0 || b.unbeamedDurationBeats() != 1
                    || b.augmentationDots() != 0 || b.crossStaffBeam() || b.tupletDivisor() != 1
                    || b.kind() != a.kind() || b.articulations() != a.articulations() || steps < 2 || steps > 6
                    || Math.abs(upper.head().centerY() - lower.head().centerY() + steps * .5f * gap) > .36f * gap
                    || Math.abs(upper.head().centerX() - lower.head().centerX()) > .36f * gap
                    || HollowHeadEvidence.hasOpenCenter(labels, gray, width, height, lower.head(), gap)
                    || !StemAttachmentEvidence.sharedSlopingStem(raw, gray, width, height, upper.head().centerX(), upper.head().centerY(),
                            lower.head().centerX(), lower.head().centerY(), gap)
                        && !(a.beamCount() == 2 && sharedProjectedShaft(gray, raw, width, height,
                                upper.head(), lower.head(), gap, notes, next, first))) continue;
            var joined = b.withBeamAndStem(a.beamCount(), 1, 0).withPositionInMeasure(a.positionInMeasure());
            notes.set(partner, new DetectedNote(joined, lower.head(), lower.staffGap()));
        }
    }

    // A long stem can leave the horizontal grouping window. Require the two
    // lower heads to lie on one continuous, independently registered shaft.
    private static void shareSlopingStack(List<DetectedNote> notes, DetectedNote top, int i, int j,
            byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        if (!StemAttachmentEvidence.plainStemMember(top.event())) return;
        if (notes.get(i).head().centerY() > notes.get(j).head().centerY()) {
            int swap = i;
            i = j;
            j = swap;
        }
        var mid = notes.get(i);
        var low = notes.get(j);
        float gap = top.staffGap();
        for (int k = 0; k < 2; k++) {
            var note = k == 0 ? mid : low;
            var n = note.event();
            int steps = top.event().staffStep() - n.staffStep();
            if (!StemAttachmentEvidence.plainStemMember(n) || n.beamCount() != 0 || n.unbeamedDurationBeats() != 1
                    || n.articulations() != top.event().articulations() || steps < 2 || steps > 12
                    || Math.abs(note.head().centerY() - top.head().centerY() - steps * .5f * gap) > .46f * gap
                    || HollowHeadEvidence.hasOpenCenter(labels, gray, w, h, note.head(), gap)) return;
        }
        if (!StemAttachmentEvidence.slopingStackStem(raw, gray, w, h, top.head().centerX(), top.head().centerY(),
                mid.head().centerX(), mid.head().centerY(), low.head().centerX(), low.head().centerY(), gap)) return;
        for (int k = 0; k < 2; k++) {
            var note = k == 0 ? mid : low;
            var event = note.event().withBeamAndStem(top.event().beamCount(), 1, 0)
                    .withPositionInMeasure(top.event().positionInMeasure());
            notes.set(k == 0 ? i : j, new DetectedNote(event, note.head(), note.staffGap()));
        }
    }

    // A projected shaft can stop at an intervening oval on one plane. The upper
    // and lower detections must still end on the same printed double beam.
    private static boolean sharedProjectedShaft(byte[] gray, byte[] raw, int w, int h, Component upper,
            Component lower, float gap, List<DetectedNote> notes, int[] next, int first) {
        if (lower.centerY() - upper.centerY() < gap * 1.5f || gap < 9 || gap > 25
                || PrintedStemDirection.detect(gray, w, h, lower.centerX(), lower.centerY(), gap) != 1
                || PrintedStemDirection.detect(raw, w, h, lower.centerX(), lower.centerY(), gap) != 1) return false;
        float tilt = (upper.centerX() - lower.centerX()) / (lower.centerY() - upper.centerY());
        if (Math.abs(tilt) > .25f || StemAttachmentEvidence.lowerDyadShaft(raw, w, h, lower.centerX(), lower.centerY(), gap, tilt)
                || StemAttachmentEvidence.lowerDyadShaft(gray, w, h, lower.centerX(), lower.centerY(), gap, tilt)) return false;
        int[] a = StemAttachmentEvidence.attachedRawStem(gray, w, h, upper, gap, 1);
        int[] b = StemAttachmentEvidence.attachedRawStem(raw, w, h, lower, gap, 1);
        if (a == null || b == null || a[2] != -1 || b[2] != -1 || Math.abs(a[0] - b[0]) > gap * .18f
                || Math.abs(a[1] - b[1]) > gap * .18f || !StemAttachmentEvidence.shaftBetween(gray, w, h, upper, lower, a[0], gap)) return false;
        for (int j = first; j >= 0; j = next[j]) {
            var peer = notes.get(j);
            float dx = peer.head().centerX() - lower.centerX();
            if (dx >= 1.6f * gap && dx <= 2.4f * gap && peer.event().beamCount() == 2
                    && AugmentationDotCount.projectedDoubleBeam(gray, raw, w, h, lower, peer.head(), gap)) return true;
        }
        return false;
    }

    // A long slur can meet a dyad's downstem at its tip. The lower head
    // sees only the short tail of the stem, so verify both owners together.
    private static boolean downDyadArc(
            DetectedNote one, DetectedNote two, byte[] labels, byte[] prepared, byte[] raw, int w, int h) {
        if (raw == null || raw == prepared || !sameRaster(prepared, raw)) return false;
        for (var d : List.of(one, two)) {
            var n = d.event();
            if (n.staffCount() != 1 || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.stemDirection() > 0
                    || n.beamCount() > 1 || n.unbeamedDurationBeats() > 1 || n.augmentationDots() != 0
                    || n.articulations() != 0 || n.tupletDivisor() != 1 || n.crossStaffBeam()) return false;
        }
        float gap = one.staffGap();
        var upper = one.head().centerY() < two.head().centerY() ? one.head() : two.head();
        var lower = upper == one.head() ? two.head() : one.head();
        if (Math.abs(upper.centerX() - lower.centerX()) > .18f * gap
                || lower.centerY() - upper.centerY() < 1.35f * gap
                || lower.centerY() - upper.centerY() > 2.6f * gap) return false;
        int[] start = downDyadArc(labels, prepared, w, h, upper, lower, gap);
        if (start == null) return false;
        int[] other = downDyadArc(labels, raw, w, h, upper, lower, gap);
        return other != null && Math.abs(other[0] - start[0]) < .18f * gap
                && Math.abs(other[1] - start[1]) < .18f * gap;
    }

    private static int[] downDyadArc(byte[] labels, byte[] ink, int w, int h,
            Component upper, Component lower, float gap) {
        int[] a = StemAttachmentEvidence.attachedRawStem(ink, w, h, upper, gap, 1, 125, 5, null, 1.5f);
        int[] b = StemAttachmentEvidence.attachedRawStem(ink, w, h, lower, gap, 1, 125, 5, null, 1.5f);
        if (a == null || b == null || a[2] != 1 || b[2] != 1
                || Math.abs(a[0] - b[0]) > .16f * gap || Math.abs(a[1] - b[1]) > .16f * gap
                || a[1] - upper.centerY() < 3.5f * gap || a[1] - upper.centerY() > 4.6f * gap
                || CurvedFlagEvidence.hasCurvedFlag(labels, ink, w, h, lower, gap, b[0], b[1], false)) return null;
        // Follow the dark core to avoid counting the antialiased edge as beam thickness.
        return DetachedRisingSlur.bowedAcrossTip(ink, w, h, b[0], b[1], gap, 1, 120) ? b : null;
    }

    private static boolean inclinedDownChord(DetectedNote first, DetectedNote second, byte[] labels,
            byte[] gray, byte[] raw, int w, int h) {
        var upper = first.head().centerY() < second.head().centerY() ? first : second;
        var lower = upper == first ? second : first;
        float gap = upper.staffGap();
        float dx = Math.abs(upper.head().centerX() - lower.head().centerX());
        if (dx > .32f * gap || upper.event().beamCount() != 0 || lower.event().beamCount() != 1
                || upper.event().unbeamedDurationBeats() != 1 || upper.event().stemDirection() > 0
                || lower.event().stemDirection() > 0 || !BassDyadRecovery.regularDenseBeamHead(upper.event())
                || !BassDyadRecovery.regularDenseBeamHead(lower.event()) || upper.event().articulations() != 0
                || lower.event().articulations() != 0 || upper.event().boundaryTies() != 0
                || lower.event().boundaryTies() != 0 || UpperLedgerChains.attachedStemReach(labels,w,h,upper.head(),gap,true) > .5f*gap)
            return false;
        return slopingChordRail(labels, gray, raw, w, h, upper.head().minX(), Math.round(upper.head().centerY()),
                lower.head().minX(), Math.round(lower.head().centerY()), gap);
    }

    // A tilted downstem can leave every fixed column before it reaches its
    // beam. Follow the two left edges, then require a rail on both sides.
    static boolean slopingChordRail(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            int x, int y, int lowerX, int lowerY, float gap) {
        int span = lowerY - y;
        if (labels == null || labels.length != (long) w*h || gray == raw || !sameRaster(gray, raw)
                || gray.length != labels.length || !(gap >= 9 && gap <= 26)
                || span < 2.5f*gap || span > 4.5f*gap || Math.abs(x-lowerX) > .11f*span
                || x < 3*gap || x + 3*gap >= w || y < 0 || lowerY + 6*gap >= h) return false;
        int radius = Math.round(.2f*gap), reach = Math.round(1.25f*gap);
        int count = 0, marked = 0, band = 0, missing = 0, end = 0;
        int a = BeamInkThreshold.at(gray,w,h,x,y,lowerY+Math.round(4*gap),gap);
        int b = BeamInkThreshold.at(raw,w,h,x,y,lowerY+Math.round(4*gap),gap);
        for (int row = y; row <= lowerY + 5.6f*gap; row++) {
            int p = row*w + x + Math.round((float)(lowerX-x)*(row-y)/span);
            boolean stem = false;
            for (int i = p-radius; i <= p+radius; i++)
                if (labels[i] == OmrMeasurePostProcessor.STEM_OR_REST
                        && (gray[i]&255) <= a && (raw[i]&255) <= b) stem = true;
            if (row >= lowerY + 1.6f*gap) {
                int votes = 0;
                for (int i = p-reach; i <= p+reach; i++)
                    if (labels[i] == OmrMeasurePostProcessor.SYMBOL
                            && (gray[i]&255) < a && (raw[i]&255) < b) votes++;
                if (votes >= 1.6f*reach) {
                    if (end != 0 || ++band > .95f*gap) return false;
                    continue;
                }
            }
            if (band > 0) {
                if (band < .35f*gap || marked < .8f*count) return false;
                if (end == 0) end = row;
                if (row > end + gap) return true;
                continue;
            }
            if (row < y + .58f*gap || Math.abs(row-lowerY) < .58f*gap) continue;
            count++;
            if (stem) {
                marked++;
                missing = 0;
            } else if (++missing > .28f*gap) return false;
        }
        return false;
    }

    /**
     * A filled chord on one independently proved shaft has one beam count. Read the rhythm beside
     * its outer head, not by voting on interior heads whose ovals and ledger lines can obscure or
     * resemble extra beam bands.
     */
    static List<DetectedNote> reconcileSingleShaftChords(
            List<DetectedNote> source, byte[] labels, byte[] gray, int width, int height) {
        return reconcileSingleShaftChords(source, labels, gray, null, width, height);
    }

    static List<DetectedNote> reconcileSingleShaftChords(
            List<DetectedNote> source, byte[] labels, byte[] gray, byte[] raw, int width, int height) {
        if (gray == null) return source;
        List<DetectedNote> result = new ArrayList<>(source);
        int size = source.size();
        boolean[] visited = new boolean[size];
        // Link notes in the same measure and staff in their original encounter order.
        int[] nextInStaff = new int[size];
        var firstByStaff = new HashMap<ChordStaff, Integer>();
        for (int i = size - 1; i >= 0; i--) {
            var note = source.get(i).event();
            var key = new ChordStaff(note.measureIndex(), note.staffIndex(), note.staffCount());
            Integer next = firstByStaff.put(key, i);
            nextInStaff[i] = next == null ? -1 : next;
        }
        for (int i = 0; i < source.size(); i++) {
            if (visited[i]) continue;
            DetectedNote seed = source.get(i);
            float gap = seed.staffGap();
            if (nextInStaff[i] < 0) continue;
            List<Integer> group = new ArrayList<>();
            int inclinedPeer = -1, widePeer = -1;
            boolean rhythmDiffers = false;
            for (int j = i; j >= 0; j = nextInStaff[j]) {
                DetectedNote n = source.get(j);
                float offset = Math.abs(n.head().centerX() - seed.head().centerX());
                if (raw != null && j != i && offset > .12f*gap && offset <= .32f*gap)
                    inclinedPeer = inclinedPeer == -1 ? j : -2;
                else if (raw != null && offset > .32f*gap && offset <= .48f*gap)
                    widePeer = widePeer == -1 ? j : -2;
                if ((Math.abs(n.event().positionInMeasure() - seed.event().positionInMeasure()) < .002f
                                || offset <= gap * .12f)
                        && offset < gap * 1.8f) {
                    group.add(j);
                    rhythmDiffers |= n.event().beamCount() != seed.event().beamCount()
                            || n.event().augmentationDots() != seed.event().augmentationDots();
                }
            }
            // Opposing-voice filtering only removes notes, so uniform rhythms stay uniform.
            var seedEvent = seed.event();
            if (widePeer >= 0 && inclinedPeer == -1 && group.size() == 1 && !visited[widePeer]
                    && StemAttachmentEvidence.inclinedBeamStart(seed, source.get(widePeer), labels, gray, raw, width, height)) {
                var anchor = seed.event().beamCount() == 1 ? seed : source.get(widePeer);
                int other = anchor == seed ? widePeer : i;
                var n = source.get(other);
                visited[i] = visited[widePeer] = true;
                var event = n.event().withBeamAndStem(1, -1, 0).withPositionInMeasure(anchor.event().positionInMeasure());
                result.set(other, new DetectedNote(event, n.head(), n.staffGap()));
                continue;
            }
            if (inclinedPeer >= 0 && group.size() == 1 && !visited[inclinedPeer]
                    && inclinedDownChord(seed, source.get(inclinedPeer), labels, gray, raw, width, height)) {
                for (int member : new int[]{i, inclinedPeer}) {
                    var n = source.get(member);
                    visited[member] = true;
                    result.set(member, new DetectedNote(n.event().withBeamAndStem(1, -1, 0), n.head(), n.staffGap()));
                }
                continue;
            }
            if (group.size() == 2 && seedEvent.staffCount() == 1
                    && (seedEvent.beamCount() == 1 || source.get(group.get(1)).event().beamCount() == 1)
                    && downDyadArc(seed, source.get(group.get(1)), labels, gray, raw, width, height)) {
                for (int member : group) {
                    var n = source.get(member);
                    visited[member] = true;
                    result.set(member, new DetectedNote(n.event().withBeamAndStem(0, -1, 1), n.head(), n.staffGap()));
                }
                continue;
            }
            boolean uncounted = !rhythmDiffers && group.size() == 3 && seedEvent.staffCount() == 2
                    && seedEvent.staffIndex() == 0 && seedEvent.beamCount() == 0
                    && seedEvent.unbeamedDurationBeats() == 1 && seedEvent.augmentationDots() == 0;
            boolean recheckSingleDownstem = group.size() == 3 && seedEvent.staffCount() == 2
                    && seedEvent.staffIndex() == 1 && seedEvent.beamCount() <= 1;
            if ((!rhythmDiffers && !uncounted && !recheckSingleDownstem) || group.size() < 2)
                continue;
            int seedDirection =
                    PrintedStemDirection.detect(
                            gray, width, height, seed.head().centerX(), seed.head().centerY(), gap);
            // A middle head can touch neither shaft. It cannot decide which
            // rhythm to share when both outer stems continue independently.
            if (seedDirection == 0 && rhythmDiffers && group.size() >= 3
                    && provedOpposingChordVoices(group, source, gray, width, height, gap)) continue;
            boolean opposing = false;
            if (seedDirection != 0)
                for (int j : group) {
                    if (j == i) continue;
                    var n = source.get(j);
                    int d =
                            PrintedStemDirection.detect(
                                    gray, width, height, n.head().centerX(), n.head().centerY(), gap);
                    if (d != 0 && d != seedDirection) {
                        opposing = true;
                        break;
                    }
                }
            if (opposing)
                opposing = provedOpposingChordVoices(group, source, gray, width, height, gap);
            if (opposing)
                group.removeIf(
                        j -> {
                            var n = source.get(j);
                            int d =
                                    PrintedStemDirection.detect(
                                            gray,
                                            width,
                                            height,
                                            n.head().centerX(),
                                            n.head().centerY(),
                                            gap);
                            return d != 0 && d != seedDirection;
                        });
            if (group.size() < 2 || group.size() > 6) continue;
            boolean filled = true;
            int left = width, right = 0, top = height, bottom = 0;
            int[] counts = new int[4];
            int dots = 0;
            boolean dotsDiffer = false;
            boolean separateBeam = false;
            for (int j : group) {
                DetectedNote n = source.get(j);
                Component h = n.head();
                filled &=
                        n.event().unbeamedDurationBeats() < 2
                                && n.event().beamCount() <= 3
                                && !HollowHeadEvidence.hasOpenCenter(labels, gray, width, height, h, gap)
                                && (n.event().articulations() & NoteOrnament.GRACE) == 0;
                left = Math.min(left, h.minX());
                right = Math.max(right, h.maxX());
                top = Math.min(top, h.minY());
                bottom = Math.max(bottom, h.maxY());
                if (n.event().beamCount() <= 3) counts[n.event().beamCount()]++;
                dots = Math.max(dots, n.event().augmentationDots());
                dotsDiffer |= n.event().augmentationDots() != seed.event().augmentationDots();
                separateBeam |= n.event().crossStaffBeam() || n.event().tupletDivisor() != 1;
            }
            int common = 0;
            for (int b = 1; b < 4; b++) if (counts[b] > counts[common]) common = b;
            recheckSingleDownstem &= !opposing && !separateBeam && dots == 0 && counts[1] > 0
                    && counts[0] + counts[1] == group.size();
            if (!filled
                    || (!uncounted && !recheckSingleDownstem
                            && counts[common] == group.size() && !dotsDiffer)
                    || (bottom - top > gap * 6 && !boundedSixGapChordCenters(group, source, gap)))
                continue;
            boolean inclined = !opposing && dots == 0 && counts[0] > 0
                    && counts[0] + counts[1] == group.size() && group.size() == 3
                    && seedEvent.staffIndex() == 0 && seedEvent.staffCount() == 2
                    && verifiedInclinedChord(source, group, gray, width, height, gap);
            int directions = 0;
            int[] shaft = null;
            int shaftLength = 0;
            for (int x = Math.max(1, left); !inclined && x <= Math.min(width - 2, right); x++) {
                boolean edge = true;
                for (int j : group) {
                    Component h = source.get(j).head();
                    if (Math.min(Math.abs(x - h.minX()), Math.abs(x - h.maxX())) > gap * .25f) {
                        edge = false;
                        break;
                    }
                }
                if (!edge) continue;
                // A shaft meets an outer oval near its centre, not at the
                // oval's top/bottom tip. Those rounded tips are not gaps in
                // the common shaft between the chord's attacks.
                int shaftTop = top + Math.round(gap * .4f),
                        shaftBottom = bottom - Math.round(gap * .4f);
                int ink = 0;
                for (int y = shaftTop; y <= shaftBottom; y++)
                    if ((gray[y * width + x] & 255) < 170) ink++;
                if (ink < (shaftBottom - shaftTop + 1) * .88f) continue;
                if (bottom - top > gap * 6
                        && !connectedTallChordShaft(group, source, gray, width, height, x, gap))
                    continue;
                Component bounds =
                        new Component(
                                0,
                                left,
                                right,
                                top,
                                bottom,
                                (left + right) * .5f,
                                (top + bottom) * .5f);
                for (int direction : new int[] {-1, 1}) {
                    int start = direction < 0 ? top : bottom, end = start, blank = 0;
                    // Tall chord stems can reach beyond four gaps before their first beam.
                    for (int d = 1; d <= gap * 9; d++) {
                        int y = start + direction * d;
                        if (y < 0 || y >= height) break;
                        if ((gray[y * width + x] & 255) < 170) {
                            end = y;
                            blank = 0;
                        } else if (++blank > Math.max(1, Math.round(gap * .15f))) break;
                    }
                    if (Math.abs(end - start) >= gap * (opposing ? 1.35f : 1.5f)
                            && thinShaftRun(
                                    gray, width, height, bounds, x, end, direction, gap, 170)) {
                        directions |= direction < 0 ? 1 : 2;
                        if (Math.abs(end - start) > shaftLength) {
                            shaftLength = Math.abs(end - start);
                            shaft = new int[] {x, end, direction};
                        }
                    }
                }
            }
            if (inclined) {
                common = 1;
            } else {
                if ((directions != 1 && directions != 2) || shaft == null) continue;
                DetectedNote outer = seed;
                for (int j : group) {
                    DetectedNote n = source.get(j);
                    if ((n.head().centerY() - outer.head().centerY()) * shaft[2] > 0) outer = n;
                }
                float staffBottom = outer.event().pageY() * height + outer.event().staffStep() * gap * .5f;
                Staff printed = new Staff(staffBottom - gap * 4, staffBottom, gap);
                if (uncounted || counts[common] != group.size())
                    common =
                            BeamCountEvidence.detectBeamCount(
                                    labels,
                                    gray,
                                    width,
                                    height,
                                    outer.head(),
                                    printed,
                                    false,
                                    false,
                                    shaft);
                if (common == 0 && shaft[2] == 1 && !opposing && !separateBeam && dots == 0
                        && group.size() == 2 && counts[0] == 1 && counts[1] == 1
                        && seedEvent.staffCount() == 2 && seedEvent.staffIndex() == 0
                        && PairedTremoloInk.chordFlagReturn(labels, gray, raw, width, height,
                                shaft[0], outer.head().centerY(), shaft[1], gap)) common = 1;
                if (recheckSingleDownstem && common == 1
                        && detachedInkBesideBareChord(labels, gray, width, height, outer.head(), gap, shaft))
                    common = 0;
            }
            if (common < 0 || common > 3 || (uncounted && common != 1)) continue;
            for (int j : group) {
                visited[j] = true;
                DetectedNote n = source.get(j);
                ScoreNoteEvent e = n.event();
                if (e.beamCount() == common && e.augmentationDots() == dots) continue;
                var corrected =
                        new ScoreNoteEvent(
                                        e.measureIndex(),
                                        e.positionInMeasure(),
                                        e.staffStep(),
                                        e.staffIndex(),
                                        e.staffCount(),
                                        e.pageY(),
                                        e.tiedFromPrevious(),
                                        dots,
                                        common,
                                        e.writtenAccidental(),
                                        common > 0 ? 0 : 1,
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
                                .withOpenStringTouch(e.openStringTouch());
                result.set(j, new DetectedNote(corrected, n.head(), n.staffGap()));
            }
        }
        if (raw != null && raw != gray && raw.length == gray.length)
            for (int first : firstByStaff.values())
                if (nextInStaff[first] >= 0)
                    shareSlopingDyads(result, nextInStaff, first, labels, gray, raw, width, height);
        return result;
    }

    /** A separated tie or slur cannot supply a flag to the chord's continuous shaft. */
    private static boolean detachedInkBesideBareChord(
            byte[] labels, byte[] gray, int width, int height, Component outer, float gap, int[] shaft) {
        int x = shaft[0], tip = shaft[1];
        if (shaft[2] != 1 || tip - outer.centerY() > gap * 2.55f
                || CurvedFlagEvidence.hasCurvedFlag(labels, gray, width, height, outer, gap, x, tip, false))
            return false;
        int inner = Math.max(2, Math.round(gap * .24f));
        int seam = Math.round(gap * .50f);
        int left = x + Math.round(gap * .88f);
        int right = x + Math.round(gap * 1.55f);
        int first = Math.round(outer.centerY() + gap * .95f);
        if (x - seam < 0 || right >= width) return false;
        int clearRows = 0, detachedRows = 0;
        for (int y = first; y <= tip; y++) {
            if (StemStrokeEvidence.rawRuleBeyondFlag(gray, width, y, x, gap, 180)) continue;
            int row = y * width;
            for (int dx = inner; dx <= seam; dx++)
                if ((gray[row + x - dx] & 255) < 210 || (gray[row + x + dx] & 255) < 210)
                    return false;
            clearRows++;
            int ink = 0;
            for (int xx = left; xx <= right; xx++)
                if ((gray[row + xx] & 255) < 170) ink++;
            if (ink >= Math.max(2, Math.round(gap * .18f))) detachedRows++;
        }
        return clearRows >= Math.round(gap) && detachedRows >= Math.max(3, Math.round(gap * .24f));
    }

    private record ChordStaff(int measure, int staff, int staffCount) {}

    /**
     * Outer oval tips are not the musical span of a chord. Extend the existing six-gap window only
     * for ordinary bounded ovals whose centres remain on its twelve-step pitch grid within half a
     * diatonic row. Total centre span is capped at six gaps plus that quarter-gap residual. The
     * caller still proves one continuous common shaft, its single direction, and the external
     * printed beam.
     */
    private static boolean boundedSixGapChordCenters(
            List<Integer> group, List<DetectedNote> notes, float gap) {
        float top = Float.POSITIVE_INFINITY, bottom = Float.NEGATIVE_INFINITY;
        for (int index : group) {
            Component head = notes.get(index).head();
            float width = head.maxX() - head.minX() + 1;
            float height = head.maxY() - head.minY() + 1;
            if (width > gap * 1.8f || height > gap * 1.15f) return false;
            top = Math.min(top, head.centerY());
            bottom = Math.max(bottom, head.centerY());
        }
        if (bottom - top > gap * 6.25f) return false;
        DetectedNote upper = notes.get(group.get(0));
        int minStep = upper.event().staffStep(), maxStep = minStep;
        for (int index : group) {
            DetectedNote note = notes.get(index);
            minStep = Math.min(minStep, note.event().staffStep());
            maxStep = Math.max(maxStep, note.event().staffStep());
            if (note.head().centerY() < upper.head().centerY()) upper = note;
        }
        if (maxStep - minStep > 12) return false;
        for (int index : group) {
            DetectedNote note = notes.get(index);
            float expected =
                    upper.head().centerY()
                            + (upper.event().staffStep() - note.event().staffStep()) * gap * .5f;
            // Adjacent diatonic rows are half a gap apart. A quarter-gap
            // residual cannot borrow a head from the neighbouring pitch row.
            if (Math.abs(note.head().centerY() - expected) > gap * .25f) return false;
        }
        return true;
    }

    /**
     * A tall chord needs one raw connected shaft, not disconnected strokes separated by paper and a
     * horizontal rule. Confine the proof to a narrow tube at the already established common head
     * edge; a distant staff rail or oval cannot complete this path. Semantic mask gaps do not erase
     * ink.
     */
    private static boolean connectedTallChordShaft(
            List<Integer> group,
            List<DetectedNote> notes,
            byte[] gray,
            int width,
            int height,
            int shaftX,
            float gap) {
        int radius = Math.max(1, Math.round(gap * .12f));
        int left = Math.max(0, shaftX - radius), right = Math.min(width - 1, shaftX + radius);
        int top = height, bottom = -1;
        for (int index : group) {
            int y = Math.round(notes.get(index).head().centerY());
            top = Math.min(top, y);
            bottom = Math.max(bottom, y);
        }
        if (top < 0 || bottom >= height || bottom <= top) return false;
        int stride = right - left + 1, rows = bottom - top + 1;
        boolean[] seen = new boolean[stride * rows];
        int[] queue = new int[seen.length];
        Component first = notes.get(group.get(0)).head();
        int seedY = Math.round(first.centerY());
        for (int seedX = left; seedX <= right; seedX++) {
            int seed = (seedY - top) * stride + seedX - left;
            if (seen[seed]
                    || seedX < first.minX()
                    || seedX > first.maxX()
                    || (gray[seedY * width + seedX] & 255) >= 170) continue;
            int read = 0, count = 1;
            queue[0] = seed;
            seen[seed] = true;
            boolean[] attached = new boolean[group.size()];
            while (read < count) {
                int pixel = queue[read++], x = left + pixel % stride, y = top + pixel / stride;
                for (int i = 0; i < group.size(); i++) {
                    Component head = notes.get(group.get(i)).head();
                    if (y == Math.round(head.centerY()) && x >= head.minX() && x <= head.maxX())
                        attached[i] = true;
                }
                for (int dy = -1; dy <= 1; dy++)
                    for (int dx = -1; dx <= 1; dx++) {
                        int xx = x + dx, yy = y + dy;
                        if (xx < left || xx > right || yy < top || yy > bottom) continue;
                        int next = (yy - top) * stride + xx - left;
                        if (!seen[next] && (gray[yy * width + xx] & 255) < 170) {
                            seen[next] = true;
                            queue[count++] = next;
                        }
                    }
            }
            boolean complete = true;
            for (boolean hit : attached) complete &= hit;
            if (complete) return true;
        }
        return false;
    }

    /**
     * Opposite apparent directions inside one chord are not separate voices. Both thin shafts must
     * extend beyond all ovals on distinct sides.
     */
    private static boolean provedOpposingChordVoices(
            List<Integer> group,
            List<DetectedNote> source,
            byte[] gray,
            int width,
            int height,
            float gap) {
        int top = height, bottom = 0;
        int[] up = null, down = null;
        for (int j : group) {
            var h = source.get(j).head();
            top = Math.min(top, h.minY());
            bottom = Math.max(bottom, h.maxY());
        }
        for (int j : group) {
            var h = source.get(j).head();
            int[] a = directionalVoiceShaft(gray, width, height, h, gap, -1);
            int[] b = directionalVoiceShaft(gray, width, height, h, gap, 1);
            if (a != null && a[1] < top - gap * .9f) up = a;
            if (b != null && b[1] > bottom + gap * .9f) down = b;
        }
        return up != null && down != null && up[0] - down[0] > gap * .6f;
    }

    static int[] opposingVoiceStem(
            byte[] gray, int width, int height, Component head, float gap, List<Component> heads) {
        if (gray == null) return null;
        for (Component other : heads) {
            float dy = other.centerY() - head.centerY();
            if (other == head
                    || Math.abs(dy) < gap * .75f
                    || Math.abs(dy) > gap * 1.3f) continue;
            Component upper = dy > 0 ? head : other, lower = dy > 0 ? other : head;
            // The engraver may shift the downstem head a little left to clear the upstem voice.
            float offset = upper.centerX() - lower.centerX();
            if (offset < -gap * .3f || offset > gap * .5f) continue;
            int[] up = directionalVoiceShaft(gray, width, height, upper, gap, -1);
            int[] down = directionalVoiceShaft(gray, width, height, lower, gap, 1);
            if (up != null && down != null && up[0] - down[0] > gap * .7f)
                return dy > 0 ? up : down;
        }
        return null;
    }

    static void restoreBassCounterstems(List<DetectedNote> printed, List<ScoreNoteEvent> notes,
            List<Component> heads, byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        if (gray == raw || !sameRaster(gray, raw)) return;
        var shared = new IdentityHashMap<Component,Boolean>();
        for (int j = printed.size(); j < heads.size(); j++) shared.put(heads.get(j),true);
        for (int i = 0; i < printed.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() < 2 || n.staffIndex()+1 != n.staffCount()
                    || !BassDyadRecovery.regularDenseBeamHead(n) || n.tiedFromPrevious() || n.boundaryTies() != 0
                    || n.articulations() != 0 || n.beamCount() > 1
                    || n.beamCount() == 0 && n.unbeamedDurationBeats() != 1) continue;
            var head = heads.get(i);
            float g = printed.get(i).staffGap();
            if (shared.containsKey(head) || !opposedBassInk(labels,gray,raw,w,h,
                    Math.round(head.centerX()),Math.round(head.centerY()),g)) continue;
            boolean conflict = false;
            for (int side = -1; side <= 1; side += 2) {
                for (int j = i+side; j >= 0 && j < printed.size(); j += side) {
                    var other = notes.get(j);
                    if (other.measureIndex() != n.measureIndex()) break;
                    var z = heads.get(j);
                    if (Math.abs(z.centerX()-head.centerX()) > g) break;
                    if (other.staffIndex() == n.staffIndex()) conflict = true;
                }
            }
            if (conflict) continue;
            notes.set(i,n.withBeamAndStem(1,1,0));
            notes.add(n.withBeamAndStem(0,-1,1));
            heads.add(head);
        }
    }

    // A beamed bass eighth may carry a second, bare downstem. On shaded paper
    // a fixed threshold can join the faint stem to the page. Track both stems
    // in a narrow corridor, requiring local contrast and independent mask ink.
    static boolean opposedBassInk(byte[] labels, byte[] gray, byte[] raw, int w, int h, int x, int y, float g) {
        if (labels==null || labels.length!=(long)w*h || gray==raw || !sameRaster(gray,raw)
                || gray.length!=labels.length || !(g>=9 && g<=26 && x>=2*g && x+3*g<w && y>=8*g && y+5*g<h))
            return false;
        int reach=Math.round(.68f*g), axis=x-reach, radius=Math.round(.33f*g);
        int top=y-Math.round(7*g), end=y+Math.round(4.3f*g);
        int a=BeamInkThreshold.at(gray,w,h,x,top,end,g), b=BeamInkThreshold.at(raw,w,h,x,top,end,g);
        for (int dir=1;dir>=-1;dir-=2) {
            int count=0, last=0, marked=0, narrow=0, blank=0, branches=0, runLength=0, totalBranches=0;
            int limit=dir>0?end-y:y-top;
            for (int d=Math.round(.35f*g);d<=limit;d++) {
                int p=(y+d*dir)*w+axis;
                boolean dark=false, stem=false;
                for (int i=p-radius;i<=p+radius;i++) {
                    if ((gray[i]&255)>a || (raw[i]&255)>b) continue;
                    dark=true;
                    if (labels[i]==OmrMeasurePostProcessor.STEM_OR_REST) stem=true;
                }
                if (!dark) {
                    runLength=0;
                    if (++blank>.36f*g) break;
                    continue;
                }
                blank=0;
                last=d;
                count++;
                if (stem) marked++;
                int margin=Math.round(.48f*g);
                if ((gray[p-margin]&255)>a && (gray[p+margin]&255)>a
                        && (raw[p-margin]&255)>b && (raw[p+margin]&255)>b) narrow++;
                if (dir>0 && d>g*.8f && (labels[p+margin]==OmrMeasurePostProcessor.SYMBOL
                        || labels[p-margin]==OmrMeasurePostProcessor.SYMBOL)
                        && ((gray[p-2*margin]&255)>a || (gray[p+2*margin]&255)>a)) {
                    // Several thin rule crossings on a tilted staff are not one flag.
                    branches = Math.max(branches, ++runLength);
                    totalBranches++;
                } else runLength=0;
            }
            if (branches > .38f*g || totalBranches > .8f*g) return false;
            if (marked < .54f*count && (dir < 0 || marked < .48f*count || narrow < .5f*count)) return false;
            if (narrow < .15f*count && (dir > 0 || count < 2.35f*g
                    || !offsetUpperShaft(labels, gray, raw, w, axis, y, g, radius, last, count, a, b))) return false;
            if (dir>0) {
                if (count<1.8f*g || count>3.9f*g) return false;
                axis=x+reach;
            } else {
                if (count<2.35f*g) return false;
                int bands=0, run=0, offset=Math.round(.36f*g), stop=Math.round(1.65f*g);
                // A distant rail beyond the shaft tip can belong to the staff above.
                // Still include additional beam bands attached to the same shaft.
                int first = Math.max(top, y-count-Math.round(2.25f*g));
                for (int row=first;row<=y-2*g;row++) {
                    int votes=0;
                    for (int p=row*w+axis+offset;p<=row*w+axis+stop;p++)
                        if (labels[p]==OmrMeasurePostProcessor.SYMBOL && (gray[p]&255)<a && (raw[p]&255)<b) votes++;
                    if (votes>=.65f*(stop-offset+1)) run++;
                    else {
                        if (run>=.28f*g) {
                            if (run>.98f*g || Math.abs(y-row+run-count)>.94f*g) return false;
                            bands++;
                        }
                        run=0;
                    }
                }
                return bands==1;
            }
        }
        return false;
    }

    // The estimated head edge can put one flank on the stem itself. Require
    // a single marked column with independently clear sides in both images.
    private static boolean offsetUpperShaft(byte[] labels, byte[] gray, byte[] raw, int w,
            int axis, int y, float gap, int radius, int last, int count, int a, int b) {
        int margin = Math.round(.48f * gap);
        for (int x = axis - radius; x <= axis + radius; x++) {
            int marked = 0, narrow = 0;
            for (int d = Math.round(.35f * gap); d <= last; d++) {
                int p = (y - d) * w + x;
                if (labels[p] != OmrMeasurePostProcessor.STEM_OR_REST
                        || (gray[p]&255) > a || (raw[p]&255) > b) continue;
                marked++;
                if ((gray[p-margin]&255) > a && (gray[p+margin]&255) > a
                        && (raw[p-margin]&255) > b && (raw[p+margin]&255) > b) narrow++;
            }
            if (marked >= .54f * count && narrow >= .33f * count) return true;
        }
        return false;
    }

    static int[] directionalVoiceShaft(
            byte[] gray, int width, int height, Component head, float gap, int direction) {
        return directionalVoiceShaft(gray, width, height, head, gap, direction, 170, 2.3f);
    }

    static int[][] faintVoiceShaft(byte[] gray, byte[] raw, int width, int height,
            Component head, float gap, int direction) {
        int[] a = directionalVoiceShaft(gray, width, height, head, gap, direction, 220, 2f);
        if (a == null) return null;
        int[] b = directionalVoiceShaft(raw, width, height, head, gap, direction, 220, 2f);
        if (!FloatingTremoloPairs.corroboratesVoiceShaft(a, b, gap)) return null;
        return new int[][] {a, b};
    }

    static int[] directionalVoiceShaft(byte[] gray, int width, int height,
            Component head, float gap, int direction, int threshold, float minimum) {
        int edge = direction < 0 ? head.maxX() : head.minX(), best = 0;
        int[] result = null;
        for (int x = Math.max(1, edge - Math.round(gap * .2f));
                x <= Math.min(width - 2, edge + Math.round(gap * .2f));
                x++) {
            int end = Math.round(head.centerY()), blank = 0;
            for (int d = 0; d < Math.round(gap * 9); d++) {
                int y = Math.round(head.centerY()) + direction * d;
                if (y < 0 || y >= height) break;
                if ((gray[y * width + x] & 255) < threshold) {
                    end = y;
                    blank = 0;
                } else if (++blank > Math.max(1, Math.round(gap * .16f))) break;
            }
            int length = Math.abs(end - Math.round(head.centerY()));
            if (length > best
                    && length >= gap * minimum
                    && thinShaftRun(gray, width, height, head, x, end, direction, gap, threshold)) {
                best = length;
                result = new int[] {x, end, direction};
            }
        }
        return result;
    }

    /**
     * A chain through touching filled ovals is not a stem. Require a short genuinely narrow shaft
     * outside this head, allowing staff-rule crossings.
     */
    static boolean thinShaftRun(
            byte[] gray,
            int width,
            int height,
            Component head,
            int x,
            int end,
            int direction,
            float gap,
            int threshold) {
        int offset = Math.max(2, Math.round(gap * .35f));
        if (x - offset < 0 || x + offset >= width) return false;
        int first = (direction < 0 ? head.minY() : head.maxY()) + direction, run = 0, best = 0;
        for (int y = first; direction < 0 ? y >= end : y <= end; y += direction) {
            if (y < 0 || y >= height) break;
            boolean narrow =
                    (gray[y * width + x] & 255) < threshold
                            && (gray[y * width + x - offset] & 255) >= threshold
                            && (gray[y * width + x + offset] & 255) >= threshold;
            run = narrow ? run + 1 : 0;
            best = Math.max(best, run);
        }
        return best >= Math.max(2, Math.round(gap * .5f));
    }

    static int thickNonHeadBands(
            byte[] gray,
            byte[] labels,
            int width,
            int height,
            int x,
            int top,
            int bottom,
            Staff staff) {
        return thickNonHeadBands(gray, labels, width, height, x, top, bottom, staff, x);
    }

    static int thickNonHeadBands(
            byte[] gray,
            byte[] labels,
            int width,
            int height,
            int x,
            int top,
            int bottom,
            Staff staff,
            int stemwardX) {
        return thickNonHeadBands(
                gray, labels, width, height, x, top, bottom, staff, stemwardX, true);
    }

    static int thickNonHeadBands(
            byte[] gray,
            byte[] labels,
            int width,
            int height,
            int x,
            int top,
            int bottom,
            Staff staff,
            int stemwardX,
            boolean adaptive) {
        int threshold =
                adaptive
                        ? BeamInkThreshold.at(gray, width, height, x, top, bottom, staff.gap)
                        : 165;
        return thickNonHeadBandsWithThreshold(
                gray, labels, width, height, x, top, bottom, staff, stemwardX, threshold);
    }

    private static int thickNonHeadBandsWithThreshold(
            byte[] gray, byte[] labels, int width, int height, int x,
            int top, int bottom, Staff staff, int stemwardX, int threshold) {
        int normal =
                BeamBandEvidence.thickNonHeadBandsAtThreshold(
                        gray, labels, width, height, x, top, bottom, staff, threshold, stemwardX);
        if (normal != 1 || x < 1 || x >= width - 1) return normal;
        // A lighter antialiased staff rule can fill the gap between two dark beams.
        // Require two full-thickness dark cores before splitting that connected ink;
        // a single beam crossed by a rule still has only one core.
        int darkest = threshold;
        for (int y = top; y <= bottom; y++) darkest = Math.min(darkest, gray[y * width + x] & 255);
        int previousThreshold = threshold;
        for (int quarter = 3; quarter > 0; quarter--) {
            int coreThreshold = darkest + Math.round((threshold - darkest) * (quarter * .25f));
            if (coreThreshold == previousThreshold) continue;
            previousThreshold = coreThreshold;
            int cores =
                    BeamBandEvidence.thickNonHeadBandsAtThreshold(
                            gray,
                            labels,
                            width,
                            height,
                            x,
                            top,
                            bottom,
                            staff,
                            coreThreshold,
                            stemwardX);
            if (cores == 2
                    && separateBeamCores(gray, labels, width, x, top, bottom, staff, coreThreshold))
                return 2;
        }
        return normal;
    }

    private static boolean separateBeamCores(
            byte[] gray,
            byte[] labels,
            int width,
            int x,
            int top,
            int bottom,
            Staff staff,
            int threshold) {
        int start = -1, previousEnd = -1, previousStart = -1;
        int minimum = Math.max(3, (int) Math.ceil(staff.gap * .30f));
        for (int y = top; y <= bottom + 1; y++) {
            boolean ink =
                    y <= bottom
                            && (gray[y * width + x - 1] & 255) < threshold
                            && (gray[y * width + x] & 255) < threshold
                            && (gray[y * width + x + 1] & 255) < threshold
                            && labels[y * width + x] != OmrMeasurePostProcessor.NOTEHEAD;
            if (ink && start < 0) start = y;
            if (!ink && start >= 0) {
                if (y - start >= minimum) {
                    if (previousEnd >= 0) {
                        int first = previousEnd - previousStart + 1, second = y - start;
                        float separation = (start + y - 1 - previousStart - previousEnd) * .5f;
                        if (Math.max(first, second) <= Math.min(first, second) * 1.8f
                                && separation >= staff.gap * .4f
                                && separation <= staff.gap * 1.1f) return true;
                    }
                    previousEnd = y - 1;
                    previousStart = start;
                }
                start = -1;
            }
        }
        return false;
    }

    /**
     * Two dark bodies may meet a pale shaft through a locally faded junction. Keep the bodies' dark
     * threshold and require a continuous thick path to the shaft. A returning flag or an unattached
     * outer stroke cannot supply it.
     */
    static boolean fadedDoubleBeamJunction(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            int[] pale) {
        float gap = staff.gap;
        int strictThreshold =
                BeamInkThreshold.at(
                                gray,
                                width,
                                height,
                                Math.round(head.centerX()),
                                Math.round(head.centerY() - gap * 5),
                                Math.round(head.centerY() + gap * 5),
                                gap)
                        + 5;
        int[] strict = StemAttachmentEvidence.attachedRawStem(gray, width, height, head, gap, 1, strictThreshold);
        if (PaleBeamRecovery.crossesBlankCap(gray, width, height, strict, pale, gap))
            return false;
        if (BeamCountEvidence.singleBlankTerminalSlurCap(
                labels, gray, width, height, head, staff, pale, strictThreshold)) return false;
        if (DetachedMordentBeamCap.crosses(
                gray, width, height, head.centerY(), strict, pale, gap, strictThreshold))
            return false;
        if (DetachedSlurStemCap.crossesRecovery(
                gray, width, height, strict, pale, gap, strictThreshold)) return false;
        if (BeamCountEvidence.crossesPrintedRuleSlurCap(
                labels, gray, width, height, staff, strict, pale, gap, strictThreshold))
            return false;
        boolean up = pale[2] < 0;
        if (StemAttachmentEvidence.rootedPaleFlag(labels, gray, width, height, head, gap, pale[0], pale[1], up)
                || CurvedFlagEvidence.hasCurvedFlag(labels, gray, width, height, head, gap, pale[0], pale[1], up))
            return false;
        int top = Math.max(0, pale[1] - Math.round(gap * (up ? .2f : 1.85f)));
        int bottom = Math.min(height - 1, pale[1] + Math.round(gap * (up ? 1.85f : .2f)));
        for (int side : new int[] {-1, 1}) {
            int inner = pale[0] + side * Math.round(gap * .4f);
            int outer = pale[0] + side * Math.round(gap * .65f);
            int near = pale[0] + side * 2;
            int threshold = BeamInkThreshold.at(gray, width, height, inner, top, bottom, gap);
            int rootThreshold = threshold < 165 ? threshold + 16 : 205;
            if (thickNonHeadBandsWithThreshold(
                            gray, labels, width, height, inner, top, bottom, staff, inner, threshold) == 2
                    && thickNonHeadBands(
                                    gray, labels, width, height, outer, top, bottom, staff, inner)
                            == 2
                    && BeamBandEvidence.thickNonHeadBandsAtThreshold(
                                    gray,
                                    labels,
                                    width,
                                    height,
                                    inner,
                                    top,
                                    bottom,
                                    staff,
                                    threshold,
                                    near,
                                    rootThreshold)
                            == 2
                    && BeamBandEvidence.thickNonHeadBandsAtThreshold(
                                    gray,
                                    labels,
                                    width,
                                    height,
                                    outer,
                                    top,
                                    bottom,
                                    staff,
                                    threshold,
                                    near,
                                    rootThreshold)
                            == 2) return true;
        }
        return false;
    }
}
