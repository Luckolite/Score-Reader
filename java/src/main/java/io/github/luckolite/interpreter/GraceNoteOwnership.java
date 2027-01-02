// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.CurvedFlagEvidence.hasCurvedFlag;
import static io.github.luckolite.interpreter.LedgerSpaceOwnership.compactDetachedGraceHead;
import static io.github.luckolite.interpreter.LedgerSpaceOwnership.smallGraceHead;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.StackedHeadSplitting.darkColumn;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class GraceNoteOwnership {
    private GraceNoteOwnership() {}

    static void markGraceHeads(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<DetectedNote> detected,
            List<ScoreNoteEvent> events) {
        markGraceHeads(labels, gray, width, height, detected, events, null);
    }

    static void markGraceHeads(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<DetectedNote> detected,
            List<ScoreNoteEvent> events,
            byte[] source) {
        for (int i = 0; i < detected.size(); i++) {
            DetectedNote first = detected.get(i);
            if (!(smallGraceHead(first)
                            || ChordAccidentalEvidence.roundedBeamedGraceHead(first, gray, width, height)
                            || compactBeamedGraceHead(first, gray, width, height))
                    || (gray != null
                            ? attachedRawStem(
                                            gray, width, height, first.head(), first.staffGap() * .65f)
                                    == null
                            : !LedgerSpaceOwnership.hasAttachedStem(labels, width, height, first.head(), first.staffGap())))
                continue;
            List<Integer> prefix = new ArrayList<>();
            prefix.add(i);
            DetectedNote previous = first;
            for (int j = i + 1; j < detected.size(); j++) {
                DetectedNote next = detected.get(j);
                if (next.event().measureIndex() != first.event().measureIndex()) break;
                if (next.event().staffIndex() != first.event().staffIndex()
                        || next.event().staffCount() != first.event().staffCount()) continue;
                float dx = next.head().centerX() - previous.head().centerX();
                if (dx < first.staffGap() * .65f
                        || dx > first.staffGap() * 2.8f
                        || Math.abs(next.head().centerY() - previous.head().centerY())
                                > first.staffGap() * 2.5f) break;
                if (smallGraceHead(next)
                        || ChordAccidentalEvidence.roundedBeamedGraceHead(next, gray, width, height)
                        || compactBeamedGraceHead(next, gray, width, height)) {
                    if (gray != null
                            ? attachedRawStem(gray, width, height, next.head(), next.staffGap() * .65f)
                                    == null
                            : !LedgerSpaceOwnership.hasAttachedStem(labels, width, height, next.head(), next.staffGap()))
                        break;
                    prefix.add(j);
                    previous = next;
                    continue;
                }
                if (extendsMetricalBeam(labels, gray, width, height, detected, i)) break;
                boolean compactGroup =
                        StemSlashEvidence.compactGraceGroup(labels, gray, width, height, detected, prefix, next);
                if (prefix.size() == 1 && events.get(i).articulations() == 0) {
                    int direction = StemSlashEvidence.clippedMetricalFlag(first, gray, source, width, height);
                    if (direction != 0) {
                        events.set(i, events.get(i).withBeamDotsAndStem(2, 0, direction, 0));
                        break;
                    }
                }
                if (prefix.size() == 1 && (LedgerSpaceOwnership.fullPrintedHead(first, gray, source, width, height)
                        || LedgerSpaceOwnership.metricalSecond(detected, i) || LedgerSpaceOwnership.printedHeadNearby(first, gray, source, width, height))) break;
                if (compactGroup
                        || next.head().area() > first.head().area() * 1.65f
                                && next.head().maxX() - next.head().minX() + 1 > first.staffGap() * 1.05f
                                && (prefix.stream()
                                                .allMatch(
                                                        index ->
                                                                smallGraceHead(detected.get(index)))
                                        || prefix.size() >= 2
                                                && prefix.stream()
                                                        .allMatch(
                                                                index ->
                                                                        next.head().area()
                                                                                > detected.get(
                                                                                                        index)
                                                                                                .head()
                                                                                                .area()
                                                                                        * 1.65f)
                                        || prefix.size() == 1
                                                && StemSlashEvidence.isolatedCompactSixteenth(
                                                        labels, gray, source, width, height, first, next)))
                    for (int index : prefix)
                        events.set(
                                index,
                                events.get(index)
                                        .withArticulations(
                                                events.get(index).articulations()
                                                        | NoteOrnament.GRACE));
                break;
            }
        }
        markPairedGraces(labels, gray, width, height, detected, events, source);
        markBeamOwnedGracePrefixes(labels, gray, width, height, detected, events);
        markSlashedGracePrefixes(labels, gray, width, height, detected, events, source);
        StemSlashEvidence.markTriplyBeamedGracePairs(gray, source, width, height, detected, events);
    }

    static boolean tripleGraceRailColumn(byte[] ink, int width, int height, int x,
            float base, float gap, int radius) {
        int[] depth = new int[3], core = new int[3];
        for (int i = 0; i < 3; i++) {
            int y = Math.round(base + gap * (.14f + i * .377f));
            if (y - radius < 0 || y + radius >= height) return false;
            core[i] = 180;
            for (int row = y - radius; row <= y + radius; row++) {
                int pixel = ink[row * width + x] & 255;
                if (pixel < core[i]) {
                    core[i] = pixel;
                    depth[i] = row;
                }
            }
            if (core[i] >= 170) return false;
            if (i == 0) continue;
            if (depth[i] - depth[i - 1] < gap * .24f || depth[i] - depth[i - 1] > gap * .54f) return false;
            int valley = 0;
            for (int row = depth[i - 1] + 1; row < depth[i]; row++)
                valley = Math.max(valley, ink[row * width + x] & 255);
            if (valley - Math.max(core[i - 1], core[i]) < 13) return false;
        }
        return true;
    }

    /** A beamed descending grace run can need a longer third shaft to reach the same two rails. */
    static void markClosedGraceTriples(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            List<DetectedNote> notes, List<ScoreNoteEvent> events) {
        if (gray == null || source == null) return;
        for (int first = 0; first < notes.size(); first++) {
            var a = notes.get(first);
            if (a.event().beamCount() != 2) continue;
            int second = adjacentGraceVoiceIndex(notes, first, 1);
            if (second < 0) continue;
            int third = adjacentGraceVoiceIndex(notes, second, 1);
            if (third < 0) continue;
            int following = adjacentGraceVoiceIndex(notes, third, 1);
            if (following < 0) continue;
            var b = notes.get(second);
            var c = notes.get(third);
            var principal = notes.get(following);
            float gap = a.staffGap();
            if (b.event().beamCount() != 2 || c.event().beamCount() != 2
                    || c.event().augmentationDots() != 0 || c.event().unbeamedDurationBeats() >= 2
                    || c.head().maxX() - c.head().minX() + 1 > Math.ceil(gap * 1.08f)
                    || c.head().maxY() - c.head().minY() + 1 > Math.ceil(gap * 1.04f)
                    || c.head().area() > gap * gap * .90f
                    || principal.head().area() <= Math.max(a.head().area(), Math.max(b.head().area(), c.head().area())) * 1.45f
                    || principal.head().maxX() - principal.head().minX() + 1 <= gap * 1.18f
                    || !closeGraceTripletSpacing(a, b, gap) || !closeGraceTripletSpacing(b, c, gap)
                    || principal.head().centerX() - c.head().centerX() < gap * 1.25f
                    || principal.head().centerX() - c.head().centerX() > gap * 2.7f
                    || c.head().centerY() - b.head().centerY() < gap * .33f
                    || Math.abs(principal.head().centerY() - c.head().centerY()) > gap
                    || !compactBeamedGraceHead(a, gray, width, height)
                    || !compactBeamedGraceHead(b, gray, width, height)
                    || compactBeamedGraceHead(c, gray, width, height)
                    || extendsMetricalBeam(labels, gray, width, height, notes, first)
                    || !closedGraceTripletInk(labels, gray, width, height, a, b, c, principal, gap)
                    || (source != gray
                            && (extendsMetricalBeam(labels, source, width, height, notes, first)
                                    || !closedGraceTripletInk(labels, source, width, height, a, b, c, principal, gap))))
                continue;
            for (int index : new int[] {first, second, third}) {
                var event = events.get(index);
                if ((event.articulations() & NoteOrnament.GRACE) == 0)
                    events.set(index, asEngravedGrace(event, 2));
            }
        }
    }

    private static boolean closeGraceTripletSpacing(DetectedNote a, DetectedNote b, float gap) {
        float dx = b.head().centerX() - a.head().centerX();
        return dx >= gap * .95f && dx <= gap * 1.7f
                && Math.abs(b.head().centerY() - a.head().centerY()) <= gap;
    }

    private static boolean closedGraceTripletInk(byte[] labels, byte[] gray, int width, int height,
            DetectedNote a, DetectedNote b, DetectedNote c, DetectedNote principal, float gap) {
        int[] first = attachedRawStem(gray, width, height, a.head(), gap * .65f);
        int[] second = attachedRawStem(gray, width, height, b.head(), gap * .65f);
        int[] last = attachedRawStem(gray, width, height, c.head(), gap * .65f);
        int[] target = attachedRawStem(gray, width, height, principal.head(), gap * .65f);
        return first != null && second != null && last != null && target != null
                && first[2] == -1 && second[2] == -1 && last[2] == -1 && target[2] == 1
                && c.head().centerY() - last[1] <= gap * 3.7f
                && c.head().centerY() - last[1] - (b.head().centerY() - second[1]) >= gap * .27f
                && UpperLedgerEvidence.graceStemsShareBeam(labels, gray, width, height, a.head(), b.head(), gap, true)
                && UpperLedgerEvidence.graceStemsShareBeam(labels, gray, width, height, b.head(), c.head(), gap, true)
                && PairedGraceBeamInk.count(gray, width, height, second, last, gap) == 2
                && PairedGraceBeamInk.count(gray, width, height, first, last, gap) == 2;
    }

    /**
     * Complete short-beam ownership may join one head to an independently established grace tail.
     */
    private static void markBeamOwnedGracePrefixes(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<DetectedNote> detected,
            List<ScoreNoteEvent> events) {
        markAscendingGraceRuns(labels, gray, width, height, detected, events);
        if (gray == null) return;
        for (int i = 0; i < detected.size(); i++) {
            DetectedNote first = detected.get(i);
            if ((events.get(i).articulations() & NoteOrnament.GRACE) != 0
                    || !reducedPairedGrace(first, false)) continue;
            List<DetectedNote> chain = new ArrayList<>();
            chain.add(first);
            int nextIndex = adjacentGraceVoiceIndex(detected, i, 1);
            while (nextIndex >= 0
                    && (events.get(nextIndex).articulations() & NoteOrnament.GRACE) != 0) {
                DetectedNote next = detected.get(nextIndex), previous = chain.get(chain.size() - 1);
                float dx = next.head().centerX() - previous.head().centerX();
                if (!reducedPairedGrace(next, true)
                        || dx < first.staffGap() * .95f
                        || dx > first.staffGap() * 3
                        || Math.abs(next.head().centerY() - previous.head().centerY())
                                > first.staffGap() * 1.3f) break;
                chain.add(next);
                nextIndex = adjacentGraceVoiceIndex(detected, nextIndex, 1);
            }
            // Flags establish only the tail's prior classification, never ownership of the new
            // head.
            if (chain.size() < 3
                    || nextIndex < 0
                    || (events.get(nextIndex).articulations() & NoteOrnament.GRACE) != 0) continue;
            DetectedNote principal = detected.get(nextIndex), last = chain.get(chain.size() - 1);
            float dx = principal.head().centerX() - last.head().centerX();
            if (dx < first.staffGap() * .65f
                    || dx > first.staffGap() * 4
                    || principal.head().maxX() - principal.head().minX() + 1 <= first.staffGap() * 1.05f)
                continue;
            boolean owned = true;
            int[] previousStem = null, firstStem = null, secondStem = null;
            int firstBeams = 0;
            for (int j = 0; j < chain.size() && owned; j++) {
                DetectedNote member = chain.get(j);
                if (principal.head().area() <= member.head().area() * 1.65f) {
                    owned = false;
                    break;
                }
                // Exactly the existing paired-grace stem domains, including its pale-ink fallback.
                int threshold =
                        BeamInkThreshold.at(
                                        gray,
                                        width,
                                        height,
                                        Math.round(member.head().centerX()),
                                        Math.round(member.head().centerY() - member.staffGap() * 5),
                                        Math.round(member.head().centerY() + member.staffGap() * 5),
                                        member.staffGap())
                                + 5;
                int[] stem =
                        attachedRawStem(
                                gray,
                                width,
                                height,
                                member.head(),
                                member.staffGap() * .65f,
                                Math.max(1, Math.round(member.staffGap() * .16f)),
                                threshold);
                if (stem == null)
                    stem =
                            attachedRawStem(
                                    gray,
                                    width,
                                    height,
                                    member.head(),
                                    member.staffGap() * .65f,
                                    Math.max(1, Math.round(member.staffGap() * .16f)),
                                    185);
                if (stem == null
                        || Math.abs(stem[1] - member.head().centerY()) > member.staffGap() * 4.8f) {
                    owned = false;
                    break;
                }
                if (previousStem != null) {
                    int beams =
                            PairedGraceBeamInk.count(
                                    gray, width, height, previousStem, stem, first.staffGap());
                    if (beams < 2) {
                        owned = false;
                        break;
                    }
                    if (j == 1) {
                        firstBeams = beams;
                        secondStem = stem;
                    }
                } else firstStem = stem;
                previousStem = stem;
            }
            if (!owned || extendsMetricalBeam(labels, gray, width, height, detected, i)) continue;
            int[] endpoints =
                    GraceBeamEndpointInk.mixed(
                            gray, width, height, firstStem, secondStem, first.staffGap());
            events.set(
                    i,
                    asEngravedGrace(events.get(i), endpoints == null ? firstBeams : endpoints[0]));
        }
    }

    // Wide arpeggiated grace runs can have unusually long stems. Local
    // stem-length limits cannot establish the common beam on their own.
    private static void markAscendingGraceRuns(byte[] labels, byte[] gray, int w, int h,
            List<DetectedNote> heads, List<ScoreNoteEvent> notes) {
        if (!sameRaster(labels, gray)) return;
        for (int i = 0; i + 3 < heads.size(); i++) {
            var first = notes.get(i);
            if (first.staffCount() != 1 || first.positionInMeasure() > .1f
                    || i > 0 && notes.get(i-1).measureIndex() == first.measureIndex()) continue;
            float gap = heads.get(i).staffGap();
            if (!(gap >= 9 && gap <= 26)) continue;
            int end = i;
            while (end < heads.size() && end - i < 7) {
                var n = notes.get(end);
                var c = heads.get(end).head();
                if (n.measureIndex() != first.measureIndex() || n.staffCount() != 1
                        || n.tupletDivisor() != 1 || n.beamCount() < 1 || n.beamCount() > 2
                        || n.augmentationDots() != 0 || n.tiedFromPrevious() || n.crossStaffBeam()
                        || c.area() < .35f*gap*gap || c.area() > .78f*gap*gap) break;
                if (end > i) {
                    var prev = heads.get(end-1).head();
                    float dx = c.centerX() - prev.centerX(), rise = prev.centerY() - c.centerY();
                    if (dx < .8f*gap || dx > 1.45f*gap || rise < 1.4f*gap || rise > 4.5f*gap) break;
                }
                end++;
            }
            if (end-i < 3 || end == heads.size() || notes.get(end).measureIndex() != first.measureIndex()) continue;
            var principal = heads.get(end).head();
            var last = heads.get(end-1).head();
            if (principal.centerX() - last.centerX() < gap || principal.centerX() - last.centerX() > 3*gap
                    || principal.area() < .9f*gap*gap || Math.abs(principal.centerY()-last.centerY()) > 4*gap)
                continue;
            int[] sx = new int[end-i], sy = new int[end-i];
            boolean valid = true;
            for (int j = i; j < end; j++) {
                var c = heads.get(j).head();
                if (c.area() * 1.55f > principal.area()) valid = false;
                sx[j-i] = Math.round(c.centerX() + .38f*gap);
                sy[j-i] = Math.round(c.centerY());
            }
            if (!valid || !ascendingGraceRail(labels, gray, w, h, sx, sy, gap)) continue;
            for (int j = i; j < end; j++) {
                var n = notes.get(j);
                notes.set(j, n.withBeamAndStem(2, 1, 0)
                        .withArticulations(n.articulations() | NoteOrnament.GRACE));
            }
        }
    }

    static boolean ascendingGraceRail(byte[] labels, byte[] gray, int w, int h,
            int[] sx, int[] sy, float gap) {
        int last = sx.length - 1;
        int wing = Math.round(.26f*gap);
        for (int i = 0; i <= last; i++)
            if (sx[i] < 3 || sx[i] >= w - 3 || sy[i] < 2*gap || sy[i] >= h) return false;
        for (int slope = 3; slope <= 8; slope++) {
            for (int dy = Math.round(3*gap); dy < 6*gap; dy++) {
                int endY = sy[last] - dy, seams = 0;
                boolean valid = true;
                for (int i = 1; i <= last; i++) {
                    int x = (sx[i-1]+sx[i])/2;
                    int y = endY + Math.round((sx[last]-x)*slope*.1f);
                    if (y <= wing || y + wing >= h) { valid = false; break; }
                    int p = y*w+x;
                    int dark = Math.max(gray[p-wing*w]&255, gray[p+wing*w]&255);
                    if (dark > 133) { valid = false; break; }
                    if ((gray[p]&255) > dark+24) seams++;
                }
                if (!valid || seams < 2) continue;
                for (int i = 0; i <= last; i++) {
                    int top = endY + Math.round((sx[last]-sx[i])*slope*.1f + gap);
                    int bottom = sy[i] - Math.round(.6f*gap), hits = 0;
                    if (top < 0 || top >= bottom) { valid = false; break; }
                    for (int y = top; y < bottom; y++)
                        for (int dx = -2; dx <= 2; dx++) {
                            int p = y*w+sx[i]+dx;
                            if (labels[p] == OmrMeasurePostProcessor.STEM_OR_REST && (gray[p]&255) < 197) {
                                hits++;
                                break;
                            }
                        }
                    if (hits < .76f*(bottom-top)) { valid = false; break; }
                }
                if (valid) return true;
            }
        }
        return false;
    }

    /** Gray-only callers retain conservative ordinary-beam ownership. */
    private static void markPairedGraces(
            byte[] gray,
            int width,
            int height,
            List<DetectedNote> detected,
            List<ScoreNoteEvent> events) {
        markPairedGraces(null, gray, width, height, detected, events);
    }

    private static void markPairedGraces(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<DetectedNote> detected,
            List<ScoreNoteEvent> events) {
        markPairedGraces(labels, gray, width, height, detected, events, null);
    }

    private static void markPairedGraces(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<DetectedNote> detected,
            List<ScoreNoteEvent> events,
            byte[] source) {
        if (gray == null) return;
        for (int i = 0; i + 1 < detected.size(); i++) {
            DetectedNote a = detected.get(i);
            int bIndex = adjacentGraceVoiceIndex(detected, i, 1);
            if (bIndex < 0) continue;
            DetectedNote b = detected.get(bIndex);
            float gap = a.staffGap();
            // A rounded head needs either existing grace ownership or the double-rail proof below.
            boolean existingGracePair =
                    (events.get(i).articulations() & NoteOrnament.GRACE) != 0
                            && (events.get(bIndex).articulations() & NoteOrnament.GRACE) != 0;
            int nextIndex = adjacentGraceVoiceIndex(detected, bIndex, 1);
            if (!existingGracePair && nextIndex >= 0 && a.event().beamCount() == 1 && b.event().beamCount() <= 1
                    && a.event().augmentationDots() == 0 && b.event().augmentationDots() == 0
                    && !a.event().tiedFromPrevious() && !b.event().tiedFromPrevious()
                    && a.event().tupletDivisor() == 1 && b.event().tupletDivisor() == 1
                    && LedgerSpaceOwnership.steepCueRail(labels, gray, source, width, height, a.head(), b.head(), gap)) {
                var principal = detected.get(nextIndex).head();
                float dx = principal.centerX() - b.head().centerX();
                if (dx > .8f * gap && dx < 2.1f * gap && principal.area() > 1.5f * Math.max(a.head().area(), b.head().area())) {
                    events.set(i, asEngravedGrace(events.get(i), 1).withStemDirection(1));
                    events.set(bIndex, asEngravedGrace(events.get(bIndex), 1).withStemDirection(1));
                    continue;
                }
            }
            boolean principalOwnsTailDot = compactDoubleBeamedGraceHead(a)
                    && b.event().augmentationDots() == 1
                    && compactDoubleBeamedGraceBody(b)
                    && nextIndex >= 0
                    && (events.get(nextIndex).articulations() & NoteArticulation.STACCATO) != 0
                    && principalOwnsCompactGraceDot(gray, source, width, height, b, detected.get(nextIndex));
            boolean tight = b.head().centerX() - a.head().centerX() < gap * .95f;
            if (tight && (nextIndex < 0 || b.head().centerX() - a.head().centerX() < gap * .7f
                    || adjacentGraceVoiceIndex(detected, i, -1) >= 0
                    || a.head().area() > .45f * gap * gap || b.head().area() > .45f * gap * gap
                    || a.event().tupletDivisor() != 1 || b.event().tupletDivisor() != 1
                    || a.event().tiedFromPrevious() || b.event().tiedFromPrevious()
                    || b.event().beamCount() < 1 || a.event().crossStaffBeam() || b.event().crossStaffBeam()
                    || detected.get(nextIndex).event().unbeamedDurationBeats() < 1)) continue;
            boolean compactPair = compactDoubleBeamedGraceHead(a)
                    && (compactDoubleBeamedGraceHead(b) || principalOwnsTailDot);
            boolean roundedTail = !compactPair && !existingGracePair && nextIndex < 0
                    && source != null && source != gray && source.length == gray.length
                    && a.event().beamCount() >= 1 && b.event().beamCount() >= 1
                    && (!reducedPairedGrace(a, false) || !reducedPairedGrace(b, false));
            if (!sameGraceVoice(a, b)
                    || (!compactPair
                            && (!reducedPairedGrace(a, existingGracePair || roundedTail)
                                    || !reducedPairedGrace(b, existingGracePair || roundedTail)))
                    || b.head().centerX() - a.head().centerX() > gap * 3
                    || Math.abs(b.head().centerY() - a.head().centerY()) > gap * (compactPair ? 1.6f : 1.3f)) continue;
            int threshold =
                    BeamInkThreshold.at(
                                    gray,
                                    width,
                                    height,
                                    Math.round(a.head().centerX()),
                                    Math.round(a.head().centerY() - gap * 5),
                                    Math.round(a.head().centerY() + gap * 5),
                                    gap)
                            + 5;
            int[] first =
                    attachedRawStem(
                            gray,
                            width,
                            height,
                            a.head(),
                            gap * .65f,
                            Math.max(1, Math.round(gap * .16f)),
                            threshold);
            int[] last =
                    attachedRawStem(
                            gray,
                            width,
                            height,
                            b.head(),
                            gap * .65f,
                            Math.max(1, Math.round(gap * .16f)),
                            threshold);
            if (first == null)
                first =
                        attachedRawStem(
                                gray,
                                width,
                                height,
                                a.head(),
                                gap * .65f,
                                Math.max(1, Math.round(gap * .16f)),
                                185);
            if (last == null)
                last =
                        attachedRawStem(
                                gray,
                                width,
                                height,
                                b.head(),
                                gap * .65f,
                                Math.max(1, Math.round(gap * .16f)),
                                185);
            if (existingGracePair
                    && nextIndex >= 0 && !ScoreNoteTiming.grace(events.get(nextIndex))
                    && (events.get(i).beamCount() > 1 || events.get(bIndex).beamCount() > 1)
                    && a.event().augmentationDots() == 0 && b.event().augmentationDots() == 0
                    && a.event().tupletDivisor() == 1 && b.event().tupletDivisor() == 1
                    && !a.event().crossStaffBeam() && !b.event().crossStaffBeam()
                    && PairedGraceBeamInk.clearSingleUpstemRail(gray, width, height, first, last, gap)) {
                int previous = adjacentGraceVoiceIndex(detected, i, -1);
                int[] originalFirst = source == gray ? first :
                        attachedRawStem(source, width, height, a.head(), gap * .65f, 1, 185);
                int[] originalLast = source == gray ? last :
                        attachedRawStem(source, width, height, b.head(), gap * .65f, 1, 185);
                if ((previous < 0 || !ScoreNoteTiming.grace(events.get(previous)))
                        && PairedGraceBeamInk.clearSingleUpstemRail(source, width, height, originalFirst, originalLast, gap)
                        && !extendsMetricalBeam(labels, gray, width, height, detected, i)) {
                    events.set(i, events.get(i).withBeamCount(1));
                    events.set(bIndex, events.get(bIndex).withBeamCount(1));
                    continue;
                }
            }
            int provedBeams = PairedGraceBeamInk.count(gray, width, height, first, last, gap);
            // A short blank can join a reduced shaft to an unrelated outer beam.
            // Retry continuous shafts only after the original pair lacks beam proof.
            if (provedBeams < 2) {
                int[] compactFirst =
                        attachedRawStem(gray, width, height, a.head(), gap * .65f, 1, threshold);
                int[] compactLast =
                        attachedRawStem(gray, width, height, b.head(), gap * .65f, 1, threshold);
                int compactBeams =
                        PairedGraceBeamInk.count(
                                gray, width, height, compactFirst, compactLast, gap);
                if (compactBeams >= 2) {
                    first = compactFirst;
                    last = compactLast;
                    provedBeams = compactBeams;
                }
            }

            // A short low-contrast break in one shaft needs two independent beam cores.
            if (provedBeams < 2 && compactPair && (first == null || last == null)) {
                int blank = Math.max(2, Math.round(gap * .32f));
                int[] retryFirst =
                        first == null
                                ? attachedRawStem(gray, width, height, a.head(), gap * .65f, blank, 185)
                                : first;
                int[] retryLast =
                        last == null
                                ? attachedRawStem(gray, width, height, b.head(), gap * .65f, blank, 185)
                                : last;
                if (PairedGraceBeamInk.count(gray, width, height, retryFirst, retryLast, gap) == 2) {
                    first = retryFirst;
                    last = retryLast;
                    provedBeams = 2;
                }
            }
            // A very short prefix needs a previously recognized tail and both printed rails.
            if (provedBeams < 2 && first == null && last != null
                    && smallGraceHead(a) && smallGraceHead(b) && a.event().beamCount() == 2
                    && (events.get(i).articulations() & NoteOrnament.GRACE) == 0
                    && (events.get(bIndex).articulations() & NoteOrnament.GRACE) != 0) {
                int[] shortFirst = attachedRawStem(gray, width, height, a.head(), gap * .48f,
                        Math.max(1, Math.round(gap * .16f)), 185);
                if (PairedGraceBeamInk.count(gray, width, height, shortFirst, last, gap) == 2) {
                    first = shortFirst;
                    provedBeams = 2;
                }
            }
            if (provedBeams < 2 && (first == null || last == null)
                    && smallGraceHead(a) && smallGraceHead(b)) {
                int[][] pale = LedgerHeadRecovery.paleGraceShafts(gray, width, height, a.head(), b.head(), gap);
                if (pale != null) {
                    first = pale[0];
                    last = pale[1];
                    provedBeams = 2;
                }
            }
            // A pale shaft can stop at a rule rather than the two short
            // beams above it. Check the same endpoints in both rasters.
            if (nextIndex < 0 && (roundedTail || provedBeams < 2) && source != null
                    && source != gray && source.length == gray.length
                    && a.event().beamCount() >= 1 && b.event().beamCount() >= 1) {
                int blank = Math.max(1, Math.round(.16f*gap));
                int[] start = attachedRawStem(gray, width, height, a.head(), gap*.65f, blank, 195);
                int[] end = attachedRawStem(gray, width, height, b.head(), gap*.65f, blank, 195);
                if (start != null && end != null && start[2] == -1 && end[2] == -1
                        && PairedGraceBeamInk.count(gray,width,height,start,end,gap) == 2
                        && PairedGraceBeamInk.count(source,width,height,start,end,gap) == 2) {
                    first = start;
                    last = end;
                    provedBeams = 2;
                } else if (roundedTail) continue;
            }
            // A nearby barline can win the first stem search. For a miniature
            // prefix, verify two rails from the right edge of the first head
            // to the independently attached second upstem at the cue scale.
            if (tight) {
                if (last == null || last[2] != -1 || b.head().centerY() - last[1] > 3 * gap) continue;
                first = null;
                int y = Math.round(a.head().centerY());
                int reach = Math.round(.18f * gap);
                for (int x = Math.max(1, a.head().maxX() - reach); x <= Math.min(width - 2, a.head().maxX() + reach); x++) {
                    int end = y;
                    for (int row = y; row >= 0 && row < height && row > y - Math.round(3 * gap); row--) {
                        if ((gray[row * width + x] & 255) < threshold) end = row;
                        else if (end - row >= 2) break;
                    }
                    if (y - end < 1.45f * gap) continue;
                    int[] stem = {x, end, -1};
                    if (PairedGraceBeamInk.count(gray, width, height, stem, last, .72f * gap) == 2) {
                        first = stem;
                        provedBeams = 2;
                        break;
                    }
                }
            }
            if (first == null
                    || last == null
                    || Math.abs(first[1] - a.head().centerY()) > gap * 4.8f
                    || Math.abs(last[1] - b.head().centerY()) > gap * 4.8f
                    || provedBeams < 2) continue;
            DetectedNote principal = null;
            int priorIndex = adjacentGraceVoiceIndex(detected, i, -1);
            if (nextIndex >= 0) {
                DetectedNote next = detected.get(nextIndex);
                float dx = next.head().centerX() - b.head().centerX();
                if (dx >= gap * .65f && dx <= gap * 4) principal = next;
            } else if (priorIndex >= 0) {
                DetectedNote prior = detected.get(priorIndex);
                float dx = a.head().centerX() - prior.head().centerX();
                if (dx >= gap * .65f
                        && dx <= gap * 4.5f
                        && ScoreNoteTiming.writtenDurationBeats(prior.event()) >= 1)
                    principal = prior;
            }
            if (principal == null
                    || principal.head().maxX() - principal.head().minX() + 1 <= gap * (tight ? .9f : 1.05f)
                    || principal.head().area() <= a.head().area() * 1.65f
                    || principal.head().area() <= b.head().area() * 1.65f) continue;
            if (extendsMetricalBeam(labels, gray, width, height, detected, i)) continue;
            int[] endpointBeams = GraceBeamEndpointInk.mixed(gray, width, height, first, last, gap);
            int startBeams = endpointBeams == null ? provedBeams : endpointBeams[0];
            int endBeams = endpointBeams == null ? provedBeams : endpointBeams[1];
            var startGrace = asEngravedGrace(events.get(i), startBeams);
            if (tight) startGrace = startGrace.withStemDirection(1);
            if (startBeams >= 2 && endBeams >= 2
                    && SlashedGraceFlagInk.crossesFirstPairedUpstem(gray, source, width, height, first, last, gap))
                startGrace = startGrace.withArticulations(startGrace.articulations() | NoteOrnament.GRACE_SLASH);
            events.set(i, startGrace);
            events.set(
                    bIndex,
                    asEngravedGrace(
                            principalOwnsTailDot ? events.get(bIndex).withoutAugmentationDots()
                                    : events.get(bIndex),
                            endpointBeams == null ? provedBeams : endpointBeams[1]));
            if (tight) events.set(bIndex, events.get(bIndex).withStemDirection(1));
            if (bIndex == i + 1) i++;
        }
    }

    /** The following larger note can print staccato in a miniature head's dot search window. */
    private static boolean principalOwnsCompactGraceDot(byte[] prepared, byte[] original, int width,
            int height, DetectedNote tail, DetectedNote principal) {
        float gap = tail.staffGap();
        float advance = principal.head().centerX() - tail.head().centerX();
        float descent = principal.head().centerY() - tail.head().centerY();
        if (!sameRaster(prepared, original) || advance < gap * 1.6f || advance > gap * 2.18f
                || descent < gap * .34f || descent > gap * .68f
                || principal.head().area() < tail.head().area() * 2.15f
                || !DotRestOwnership.dotNeighborBody(prepared, width, height, principal.head(), gap)
                || !DotRestOwnership.dotNeighborBody(original, width, height, principal.head(), gap)) return false;
        var a = centeredPrincipalStaccato(prepared, width, height, tail.head(), principal.head(), gap);
        var b = centeredPrincipalStaccato(original, width, height, tail.head(), principal.head(), gap);
        return a != null && b != null
                && Math.abs(a.centerX() - b.centerX()) <= gap * .12f
                && Math.abs(a.centerY() - b.centerY()) <= gap * .12f;
    }

    private static Component centeredPrincipalStaccato(byte[] gray, int width, int height,
            Component tail, Component principal, float gap) {
        Component found = null;
        for (var dot : DetachedDotEvidence.findDarkDotComponents(gray, width, height, tail, gap)) {
            int w = dot.maxX() - dot.minX() + 1, h = dot.maxY() - dot.minY() + 1;
            if (Math.min(w, h) < gap * .20f || Math.max(w, h) > gap * .40f
                    || Math.max(w, h) > 1.45f * Math.min(w, h)
                    || dot.area() < w * h * .65f) continue;
            float rise = principal.centerY() - dot.centerY();
            if (found != null || Math.abs(dot.centerX() - principal.centerX()) > gap * .12f
                    || rise < gap * .93f || rise > gap * 1.28f) return null;
            found = dot;
        }
        return found;
    }

    /** A continuous beam from an ordinary attack keeps its smaller heads metrical. */
    static boolean extendsMetricalBeam(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<DetectedNote> detected,
            int index) {
        if (gray == null) return false;
        DetectedNote first = detected.get(index), next = first;
        int cursor = index;
        for (int count = 0; count < 8; count++) {
            int prior = adjacentGraceVoiceIndex(detected, cursor, -1);
            if (prior < 0) return false;
            DetectedNote previous = detected.get(prior);
            if (!UpperLedgerEvidence.graceStemsShareBeam(
                    labels, gray, width, height, previous.head(), next.head(), first.staffGap(), true))
                return false;
            int[] stem = attachedRawStem(gray, width, height, previous.head(), first.staffGap() * .65f);
            if (stem != null && Math.abs(stem[1] - previous.head().centerY()) > first.staffGap() * 4.8f)
                return true;
            if (previous.head().area() > first.head().area() * 1.65f
                    && previous.head().maxX() - previous.head().minX() + 1 > first.staffGap() * 1.05f)
                return true;
            next = previous;
            cursor = prior;
        }
        return false;
    }

    /** Accompaniment on another staff cannot split an ornamental pair. */
    static int adjacentGraceVoiceIndex(List<DetectedNote> notes, int index, int direction) {
        DetectedNote anchor = notes.get(index);
        for (int candidate = index + direction;
                candidate >= 0 && candidate < notes.size();
                candidate += direction) {
            DetectedNote next = notes.get(candidate);
            if (next.event().measureIndex() != anchor.event().measureIndex()) break;
            if (sameGraceVoice(anchor, next)) return candidate;
        }
        return -1;
    }

    /** Gray-only callers retain conservative ordinary-beam ownership. */
    private static void markSlashedGracePrefixes(
            byte[] gray,
            int width,
            int height,
            List<DetectedNote> detected,
            List<ScoreNoteEvent> events) {
        markSlashedGracePrefixes(null, gray, width, height, detected, events);
    }

    /** Prove an isolated printed flag on the short shaft before marking its head as grace. */
    private static void markSlashedGracePrefixes(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<DetectedNote> detected,
            List<ScoreNoteEvent> events) {
        markSlashedGracePrefixes(labels, gray, width, height, detected, events, null);
    }

    private static void markSlashedGracePrefixes(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<DetectedNote> detected,
            List<ScoreNoteEvent> events,
            byte[] source) {
        if (gray == null) return;
        for (int i = 0; i + 1 < detected.size(); i++) {
            int principalIndex = adjacentGraceVoiceIndex(detected, i, 1);
            if (principalIndex < 0) continue;
            DetectedNote a = detected.get(i), principal = detected.get(principalIndex);
            float gap = a.staffGap();

            // A detached miniature shaft can fail the ordinary attached-stem check.
            // Its upper stroke and both flag diagonals must each survive in both rasters.
            float prefixDistance = principal.head().centerX() - a.head().centerX();
            if ((events.get(i).articulations() & NoteOrnament.GRACE) == 0
                    && a.event().kind() == ScoreNoteEvent.Kind.PITCHED
                    && a.event().beamCount() == 0
                    && a.event().unbeamedDurationBeats() == 1 && a.event().stemDirection() >= 0
                    && sameGraceVoice(a, principal)
                    && (compactDetachedGraceHead(a) || detachedGraceWithLineDot(a, principal))
                    && principal.head().area() > a.head().area() * 1.8f
                    && prefixDistance >= gap * 1.35f && prefixDistance <= gap * 2.5f
                    && Math.abs(principal.head().centerY() - a.head().centerY()) <= gap
                    && SlashedGraceFlagInk.detachedUpstemPrefix(
                            gray, source, width, height, a.head().centerX(), a.head().centerY(), a.head().maxX(), gap)) {
                var grace = asEngravedGrace(events.get(i), 1).withBeamDotsAndStem(1, 0, 1, 0);
                events.set(i, grace.withArticulations(grace.articulations() | NoteOrnament.GRACE_SLASH));
                continue;
            }
            if ((events.get(i).articulations() & NoteOrnament.GRACE) == 0
                    && a.event().kind() == ScoreNoteEvent.Kind.PITCHED && a.event().beamCount() == 0
                    && a.event().augmentationDots() == 0 && a.event().unbeamedDurationBeats() == 1
                    && a.event().positionInMeasure() <= .13f && adjacentGraceVoiceIndex(detected, i, -1) < 0
                    && principal.event().kind() == ScoreNoteEvent.Kind.PITCHED && principal.event().beamCount() <= 1
                    && principal.event().augmentationDots() == 0 && principal.event().tupletDivisor() == 1
                    && a.head().area() < gap * gap * .44f
                    && principal.head().area() >= a.head().area() * 2.45f
                    && prefixDistance >= gap * 1.35f && prefixDistance <= gap * 2.5f
                    && principal.head().centerY() < a.head().centerY()
                    && a.head().centerY() - principal.head().centerY() <= gap * 1.35f
                    && separatedGraceAndUnflaggedPrincipal(gray, source, width, height, a.head(), principal.head(), gap)) {
                var grace = asEngravedGrace(events.get(i), 1).withStemDirection(1);
                events.set(i, grace.withArticulations(grace.articulations() | NoteOrnament.GRACE_SLASH));
                events.set(principalIndex, events.get(principalIndex).withBeamDotsAndStem(0, 0, 1, 1));
                continue;
            }

            // A rounded head also needs a larger principal and independent flag ink.
            boolean roundedPrefix =
                    a.head().maxX() - a.head().minX() + 1 <= Math.ceil(gap * 1.2f)
                            && a.head().maxY() - a.head().minY() + 1 <= Math.ceil(gap * 1.1f)
                            && a.head().area() <= gap * gap * .95f
                            && a.event().beamCount() == 1
                            && a.event().augmentationDots() == 0
                            && a.event().unbeamedDurationBeats() < ScoreNoteEvent.DURATION_HALF
                            && principal.head().maxX() - principal.head().minX() + 1
                                    > (a.head().maxX() - a.head().minX() + 1) * 1.2f
                            && !extendsMetricalBeam(labels, gray, width, height, detected, i);
            if ((events.get(i).articulations() & NoteOrnament.GRACE) != 0
                    || !(roundedPrefix
                            || smallGraceHead(a)
                            || ChordAccidentalEvidence.roundedBeamedGraceHead(a, gray, width, height)
                                    && !extendsMetricalBeam(
                                            labels, gray, width, height, detected, i))
                    || a.event().beamCount() > 1
                    || !sameGraceVoice(a, principal)
                    || smallGraceHead(principal)
                    || principal.head().area() <= a.head().area() * (roundedPrefix ? 1.4f : 1.65f)
                    || principal.head().maxX() - principal.head().minX() + 1 <= gap * 1.05f) continue;
            float dx = principal.head().centerX() - a.head().centerX();
            float verticalSpan = Math.abs(principal.head().centerY() - a.head().centerY());
            if (dx < gap * .65f
                    || dx > gap * (roundedPrefix ? 3.5f : 3.2f)
                    || verticalSpan > gap * 6) continue;
            if (i > 0) {
                DetectedNote previous = detected.get(i - 1);
                if (sameGraceVoice(a, previous)
                        && smallGraceHead(previous)
                        && a.head().centerX() - previous.head().centerX() < gap * 3) continue;
            }
            int[] stem = attachedRawStem(gray, width, height, a.head(), gap * .65f);
            if (stem == null)
                stem =
                        attachedRawStem(
                                gray,
                                width,
                                height,
                                a.head(),
                                gap * .65f,
                                Math.max(1, Math.round(gap * .16f)),
                                185);
            boolean detached = stem == null && roundedPrefix && SlashedGraceFlagInk.detachedUpstemPrefix(
                    gray, source, width, height, a.head().centerX(), a.head().centerY(), a.head().maxX(), gap);
            if (detached)
                stem = attachedRawStem(gray,width,height,a.head(),gap*.65f,Math.round(.16f*gap),205);
            if (stem == null || stem[2] != -1 || a.head().centerY() - stem[1] > gap * 3.3f)
                continue;
            int slash = SlashedGraceFlagInk.count(
                    gray, width, height, a.head().centerX(), a.head().centerY(), stem[0], gap);
            if (slash == 0 && roundedPrefix
                    && SlashedGraceFlagInk.pairedAtLeftShaftEdge(
                            gray, source, width, height, a.head().centerX(), a.head().centerY(), stem[0], stem[1], gap)
                    && hasCurvedFlag(null, gray, width, height, a.head(), gap, stem[0] - 1, stem[1], true)
                    && hasCurvedFlag(null, source, width, height, a.head(), gap, stem[0] - 1, stem[1], true))
                slash = 1;
            if (slash != 1) {
                // Across a wider interval, require the printed slash on the grace shaft.
                if (slash != 0 || labels == null || !roundedPrefix || verticalSpan > gap * 2.5f
                        || !hasCurvedFlag(labels, gray, width, height, a.head(), gap, stem[0], stem[1], true))
                    continue;
                int[] principalStem = attachedRawStem(gray, width, height, principal.head(), gap * .65f);
                if (principalStem == null || principalStem[2] != 1) continue;
            }
            if (LedgerSpaceOwnership.fullPrintedHead(a, gray, source, width, height) || LedgerSpaceOwnership.metricalSecond(detected, i)
                    || LedgerSpaceOwnership.printedHeadNearby(a, gray, source, width, height)) continue;
            var grace = asEngravedGrace(events.get(i), 1);
            if (detached) grace = grace.withStemDirection(1)
                    .withArticulations(grace.articulations() | NoteOrnament.GRACE_SLASH);
            events.set(i, grace);
        }
    }

    /** The slashed miniature and the separate, unflagged upright principal must each own their ink. */
    private static boolean separatedGraceAndUnflaggedPrincipal(byte[] prepared, byte[] original,
            int width, int height, Component grace, Component principal, float gap) {
        if (original == prepared || !sameRaster(prepared, original) || gap < 12 || gap > 26
                || grace.maxX() - grace.minX() + 1 > gap * .72f || grace.maxY() - grace.minY() + 1 > gap * .92f
                || !FilledSparseBeamHead.completeInterior(prepared, width, height, principal.centerX(), principal.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(original, width, height, principal.centerX(), principal.centerY(), gap))
            return false;
        int flank = Math.round(gap * .28f), reach = Math.round(gap * .17f);
        int first = Math.round(grace.centerY() - gap * 2.13f);
        int last = Math.round(grace.centerY() - gap * 1.61f);
        int principalTop = Math.round(principal.centerY() - gap * 2.92f);
        int top = Math.round(principal.centerY() - gap * 2.60f);
        int bottom = Math.round(principal.centerY() - gap * 1.09f);
        int right = principal.maxX() + Math.round(gap * 1.3f);
        if (principalTop < 0 || first < 0 || bottom >= height || last >= height
                || grace.maxX() - flank < 0 || right >= width || principal.maxX() - reach - flank < 0)
            return false;
        boolean miniature = false;
        for (int x = grace.maxX(); x <= grace.maxX() + reach; x++) {
            if (BassVoiceRecovery.pairedOpeningShaft(prepared, original, width, x, x, first, last, flank, true, .82f)
                    && SlashedGraceFlagInk.count(prepared, width, height, grace.centerX(), grace.centerY(), x, gap) == 1
                    && SlashedGraceFlagInk.count(original, width, height, grace.centerX(), grace.centerY(), x, gap) == 1) {
                miniature = true;
                break;
            }
        }
        if (!miniature) return false;
        for (int x = principal.maxX() - reach; x <= principal.maxX() + reach; x++) {
            if (!BassVoiceRecovery.pairedOpeningShaft(prepared, original, width, x, x, top, bottom, flank, true, .82f)) continue;
            if (hasCurvedFlag(null, prepared, width, height, principal, gap, x, principalTop, true)
                    || hasCurvedFlag(null, original, width, height, principal, gap, x, principalTop, true))
                return false;
            return true;
        }
        return false;
    }

    // A long downstem crossing the staff can lend a false shaft to a
    // tiny mark. Suppress only isolated fragments after both columns have
    // independently proved their hollow outlines and common downstems.
    static void separateLedgerFragments(List<DetectedNote> notes,
            byte[] gray, byte[] raw, int w, int h) {
        if (gray == raw || !sameRaster(gray, raw) || gray.length != (long) w * h) return;
        for (int last = notes.size(); last > 0;) {
            int end = last, bar = notes.get(--last).event().measureIndex();
            while (last > 0 && notes.get(last - 1).event().measureIndex() == bar) last--;
            int count = end - last;
            if (count < 4 || count > 6 || notes.get(last).event().staffCount() != 1) continue;
            int[] owners = new int[4];
            int size = 0;
            boolean flagged = false;
            for (int k = last; k < end; k++) {
                var d = notes.get(k);
                var n = d.event();
                if (n.staffCount() != 1 || n.tiedFromPrevious() || n.boundaryTies() != 0
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.tupletDivisor() != 1
                        || n.augmentationDots() != 0 || n.crossStaffBeam()) {
                    size = 0;
                    break;
                }
                if (n.staffStep() < 10 || d.head().area() < .65f * d.staffGap() * d.staffGap()) continue;
                if (size == 4) { size = 0; break; }
                if (n.beamCount() == 1 && !flagged && n.stemDirection() <= 0
                        && n.unbeamedDurationBeats() == 0 && !ScoreNoteTiming.grace(n)) flagged = true;
                else if (!ledgerChordMember(n)) { size = 0; break; }
                owners[size++] = k;
            }
            if (size != 4) continue;
            var a = notes.get(owners[0]);
            var b = notes.get(owners[1]);
            var c = notes.get(owners[2]);
            var d = notes.get(owners[3]);
            // Pitch correction may already have merged a split head before this pass.
            if (count == 4 && !flagged && a.event().unbeamedDurationBeats() == 2
                    && b.event().unbeamedDurationBeats() == 2 && c.event().unbeamedDurationBeats() == 2
                    && d.event().unbeamedDurationBeats() == 2) continue;
            if (c.event().positionInMeasure() - a.event().positionInMeasure() < .35f
                    || !sharedOpenShaft(gray, raw, w, h, a, b, true)
                    || !sharedOpenShaft(gray, raw, w, h, c, d, true)) continue;
            boolean verified = true;
            for (int k = last; k < end; k++) {
                if (k == owners[0] || k == owners[1] || k == owners[2] || k == owners[3]) continue;
                var extra = notes.get(k);
                var mark = extra.head();
                float gap = a.staffGap();
                float distance = (a.head().centerX() - mark.centerX()) / gap;
                boolean line = extra.event().staffStep() == 8 && extra.event().beamCount() == 1
                        && extra.event().stemDirection() == 0 && mark.area() < .65f * gap * gap
                        && distance > 1.1f && distance < 1.65f && mark.maxX() - mark.minX() < gap;
                boolean fleck = extra.event().staffStep() < 0 && extra.event().stemDirection() == 0
                        && mark.centerX() > a.head().centerX() && mark.centerX() < c.head().centerX()
                        && mark.area() < .4f * gap * gap && mark.maxX() - mark.minX() < .8f * gap;
                boolean split = extra.event().staffStep() >= 10 && Math.abs(distance) < .24f
                        && (mark.centerY() - a.head().centerY()) * (mark.centerY() - b.head().centerY()) < 0
                        && mark.maxY() - mark.minY() < .75f * gap && mark.area() < .55f * gap * gap
                        && Math.min(Math.abs(mark.centerY() - a.head().centerY()),
                                Math.abs(mark.centerY() - b.head().centerY())) < .72f * gap;
                if (extra.event().writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || !split && (!(line || fleck) || independentMark(gray, w, h, mark, gap))) verified = false;
            }
            if (!verified) continue;
            for (int k : owners) {
                var n = notes.get(k);
                notes.set(k, new DetectedNote(n.event().withBeamAndStem(0, -1, ScoreNoteEvent.DURATION_HALF),
                        n.head(), n.staffGap()));
            }
            for (int k = end - 1; k >= last; k--)
                if (k != owners[0] && k != owners[1] && k != owners[2] && k != owners[3]) notes.remove(k);
        }
    }

    // Use the normalized plane here. On shaded paper even untouched raw paper
    // can lie below the fixed stem threshold.
    private static boolean independentMark(byte[] ink, int w, int h, Component mark, float gap) {
        int x = Math.round(mark.centerX()), y = Math.round(mark.centerY());
        if (x < gap || x + gap >= w || y < 2 * gap || y + 2 * gap >= h) return true;
        int far = Math.round(1.65f * gap), near = Math.round(.5f * gap);
        for (int i = 0; i <= gap * .46f; i++) {
            if (darkColumn(ink, w, x + i, y - far, y - near, .78f)
                    || darkColumn(ink, w, x - i, y + near, y + far, .78f)) return true;
        }
        return false;
    }

    static void restoreDividedChordHeads(byte[] gray, byte[] raw, int w, int h,
            List<DetectedNote> detected, List<ScoreNoteEvent> notes) {
        if (raw == null || gray == null || raw == gray) return;
        for (int i = 1; i < notes.size(); i++) {
            var a = notes.get(i - 1);
            var b = notes.get(i);
            if (a.staffStep() < 10 || b.staffStep() < 10 || a.staffCount() != 1 || b.staffCount() != 1
                    || a.measureIndex() != b.measureIndex() || !ledgerChordMember(a) || !ledgerChordMember(b)) continue;
            // A lone pair cannot set the clock of a mixed or incomplete bar.
            // Demand independent support on both complete chord columns.
            if (i > 1 && notes.get(i - 2).measureIndex() == a.measureIndex()
                    || i + 2 >= notes.size() || notes.get(i + 2).measureIndex() != a.measureIndex()
                    || notes.get(i + 1).measureIndex() != a.measureIndex()
                    || i + 3 < notes.size() && notes.get(i + 3).measureIndex() == a.measureIndex()) continue;
            var c = notes.get(i + 1);
            var d = notes.get(i + 2);
            if (a.unbeamedDurationBeats() == 2 && b.unbeamedDurationBeats() == 2
                    && c.unbeamedDurationBeats() == 2 && d.unbeamedDurationBeats() == 2) continue;
            if (!ledgerChordMember(c) || !ledgerChordMember(d) || c.staffStep() < 10 || d.staffStep() < 10
                    || c.staffCount() != 1 || d.staffCount() != 1
                    || Math.abs(a.positionInMeasure() - c.positionInMeasure()) < .35f
                    || !sharedOpenShaft(gray, raw, w, h, detected.get(i - 1), detected.get(i))
                    || !sharedOpenShaft(gray, raw, w, h, detected.get(i + 1), detected.get(i + 2))) continue;
            for (int j = i - 1; j <= i + 2; j++)
                notes.set(j, notes.get(j).withBeamAndStem(0, -1, ScoreNoteEvent.DURATION_HALF));
            i += 2;
        }
    }

    private static boolean sharedOpenShaft(byte[] gray, byte[] raw, int w, int h,
            DetectedNote left, DetectedNote right) {
        return sharedOpenShaft(gray, raw, w, h, left, right, false);
    }

    private static boolean sharedOpenShaft(byte[] gray, byte[] raw, int w, int h,
            DetectedNote left, DetectedNote right, boolean shaded) {
        float gap = left.staffGap();
        var top = left.head().centerY() < right.head().centerY() ? left.head() : right.head();
        var low = top == left.head() ? right.head() : left.head();
        if (Math.abs(top.centerX() - low.centerX()) > gap * .23f || low.centerY() - top.centerY() < gap * 1.1f
                || low.centerY() - top.centerY() > gap * 3.7f) return false;
        boolean high = HollowLedgerCenter.slopedCounter(gray, w, h, top.centerX(), top.centerY(), gap)
                && HollowLedgerCenter.slopedCounter(raw, w, h, top.centerX(), top.centerY(), gap);
        boolean lower = HollowLedgerCenter.slopedCounter(gray, w, h, low.centerX(), low.centerY(), gap)
                && HollowLedgerCenter.slopedCounter(raw, w, h, low.centerX(), low.centerY(), gap);
        if (!high || !lower) {
            if (!shaded || !high && !lower) return false;
            var other = high ? low : top;
            if (!HollowLedgerCenter.slopedCounter(gray, w, h, other.centerX(), other.centerY(), gap, true)
                    || !HollowLedgerCenter.slopedCounter(raw, w, h, other.centerX(), other.centerY(), gap, true))
                return false;
        }
        int shaft = Math.round(low.centerX() - .9f * gap);
        int last = Math.round(low.centerY() + 1.8f * gap);
        if (last >= h) return false;
        for (; shaft <= low.centerX() - .4f * gap; shaft++) {
            if (!darkColumn(gray, w, shaft, Math.round(top.centerY()), last, .86f)
                    || !darkColumn(raw, w, shaft, Math.round(top.centerY()), last, .86f)) continue;
            return true;
        }
        if (shaded) {
            int first = Math.round(top.centerY());
            int drift = Math.max(1, Math.round((last - first) * .07f));
            for (int dx = -drift; dx <= drift; dx += 2 * drift) {
                for (int start = Math.round(top.centerX() - .85f * gap); start < top.centerX() - .4f * gap; start++) {
                    int hits = 0;
                    for (int y = first; y <= last; y++) {
                        int x = start + Math.round((float) dx * (y - first) / (last - first));
                        if (x < 0 || x >= w) return false;
                        int p = y*w + x;
                        if ((gray[p] & 255) < 170 && (raw[p] & 255) < 170) hits++;
                    }
                    if (hits >= .91f * (last - first + 1)) return true;
                }
            }
        }
        return false;
    }

    private static boolean ledgerChordMember(ScoreNoteEvent n) {
        return n.stemDirection() <= 0 && n.beamCount() == 0 && n.augmentationDots() == 0
                && n.tupletDivisor() == 1 && !n.crossStaffBeam() && !ScoreNoteTiming.grace(n)
                && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && (n.unbeamedDurationBeats() == 1 || n.unbeamedDurationBeats() == 2);
    }

    static void restoreHollowLedgerThirds(byte[] gray, byte[] annotationGray, int width, int height,
            List<DetectedNote> joined, List<ScoreNoteEvent> withRests) {
        for (int i = 0; i < withRests.size(); i++) {
            var low = withRests.get(i);
            if (low.staffStep() != -4 || low.tiedFromPrevious() || low.crossStaffBeam()
                    || low.kind() != ScoreNoteEvent.Kind.PITCHED || low.stemDirection() != 0 || low.beamCount() != 0
                    || low.unbeamedDurationBeats() != ScoreNoteEvent.DURATION_WHOLE) continue;
            var lower = joined.get(i);
            float gap = lower.staffGap();
            for (int j = 0; j < withRests.size(); j++) {
                var high = withRests.get(j);
                var upper = joined.get(j);
                if (high.kind() != ScoreNoteEvent.Kind.PITCHED || high.crossStaffBeam()
                        || high.staffStep() != -1 || high.beamCount() != 1 || high.stemDirection() < 0
                        || !sameGraceVoice(lower, upper) || low.augmentationDots() != 0 || high.augmentationDots() != 0
                        || ScoreNoteTiming.grace(high) || low.tupletDivisor() != 1 || high.tupletDivisor() != 1
                        || Math.abs(upper.head().centerX() - lower.head().centerX()) > .25f * gap) continue;
                float x = (upper.head().centerX() + lower.head().centerX()) / 2;
                float y = (upper.head().centerY() + lower.head().centerY()) / 2;
                if (!WholeHeadPocketEvidence.ledgerThird(gray, width, height, x, y, gap)
                        || !WholeHeadPocketEvidence.ledgerThird(annotationGray, width, height, x, y, gap)) continue;
                withRests.set(i, low.withStaffStep(-3).withBeamAndStem(0, 1, ScoreNoteEvent.DURATION_HALF));
                withRests.set(j, high.withBeamAndStem(0, 1, ScoreNoteEvent.DURATION_HALF));
                break;
            }
        }
    }

    static void retainPrintedGraceWrittenTypes(byte[] gray, byte[] source, int width, int height,
            List<DetectedNote> notes, List<ScoreNoteEvent> events) {
        if (source == null || source == gray || source.length != gray.length) return;
        for (int i = 0; i < notes.size(); i++) {
            var event = events.get(i);
            var painted = notes.get(i);
            if (event.kind() == ScoreNoteEvent.Kind.PITCHED
                    && (event.articulations() & NoteOrnament.GRACE) != 0
                    && event.beamCount() <= 1 && event.stemDirection() >= 0
                    && (smallGraceHead(painted) || compactDetachedGraceHead(painted))
                    && pairedUnslashedDoubleFlag(gray, source, width, height, painted)) {
                events.set(i, event.withArticulations(event.articulations() & ~NoteOrnament.GRACE_SLASH)
                        .withBeamAndStem(2, event.stemDirection(), 0));
                continue;
            }
            if ((event.articulations() & NoteOrnament.GRACE_SLASH) == 0 || event.beamCount() == 1
                    || event.beamCount() > 2 || event.crossStaffBeam() || event.augmentationDots() != 0) continue;
            int previous = adjacentGraceVoiceIndex(notes, i, -1);
            int next = adjacentGraceVoiceIndex(notes, i, 1);
            if (previous >= 0 && (events.get(previous).articulations() & NoteOrnament.GRACE) != 0) continue;
            var first = notes.get(i);
            float x = first.head().centerX(), y = first.head().centerY(), gap = first.staffGap();
            if (next >= 0 && (events.get(next).articulations() & NoteOrnament.GRACE) != 0) {
                var tail = events.get(next);
                int later = adjacentGraceVoiceIndex(notes, next, 1);
                if (event.beamCount() != 2 || tail.beamCount() != 2 || tail.augmentationDots() != 0
                        || event.stemDirection() > 0 || tail.stemDirection() > 0 || tail.crossStaffBeam()
                        || later >= 0 && (events.get(later).articulations() & NoteOrnament.GRACE) != 0) continue;
                var last = notes.get(next);
                if (SingleGracePairBeamInk.proves(source, gray, width, height,
                        x, y, last.head().centerX(), last.head().centerY(), gap)) {
                    events.set(i, event.withBeamAndStem(1, event.stemDirection(), 0));
                    events.set(next, tail.withBeamAndStem(1, tail.stemDirection(), 0));
                }
            } else {
                boolean down = event.stemDirection() <= 0
                        && ShortDownstemGrace.singleFlag(source, gray, width, height, x, y, gap, 1);
                boolean up = event.stemDirection() >= 0
                        && ShortDownstemGrace.singleFlag(source, gray, width, height, x, y, gap, -1);
                // Compact flags can land on a different pixel when the staff spacing rounds.
                // Only retry untyped, already-slashed graces with no assigned shaft direction.
                if (event.beamCount() == 0 && event.stemDirection() == 0 && !up && !down) {
                    for (float scale : new float[] {.96f, 1.04f}) {
                        down |= ShortDownstemGrace.singleFlag(source, gray, width, height, x, y, gap * scale, 1);
                        up |= ShortDownstemGrace.singleFlag(source, gray, width, height, x, y, gap * scale, -1);
                    }
                }
                if (down != up) events.set(i, event.withBeamAndStem(1, event.stemDirection(), 0));
                else if (!down && event.beamCount() == 0 && event.stemDirection() == 0
                        && smallGraceHead(first)
                        && ShortDownstemGrace.singleAtUpstemEdge(source, gray, width, height, x, y, gap))
                    events.set(i, event.withBeamAndStem(1, 1, 0));
            }
        }
    }

    private static boolean pairedUnslashedDoubleFlag(
            byte[] prepared, byte[] original, int width, int height, DetectedNote note) {
        float x = note.head().centerX(), y = note.head().centerY(), gap = note.staffGap();
        // A one-pixel rail rounding can split the two flag roots at this head size.
        for (float scale : new float[] {1f, 1.035f, .965f}) {
            if (ShortDownstemGrace.unslashedDoubleUpFlags(prepared, width, height, x, y, gap * scale)
                    && ShortDownstemGrace.unslashedDoubleUpFlags(original, width, height, x, y, gap * scale))
                return true;
        }
        return false;
    }

    /** Compact grace notes may round to the space beside a shortened ledger. */
    static void retainCompactGraceLedgerPitches(
            byte[] gray, byte[] raw, int width, int height, List<Staff> staffs,
            List<DetectedNote> notes, List<ScoreNoteEvent> events) {
        if (!sameRaster(gray, raw) || gray == raw) return;
        for (int i = 0; i < notes.size(); i++) {
            var event = events.get(i);
            int step = event.staffStep();
            if (event.kind() != ScoreNoteEvent.Kind.PITCHED || step < 11 || step > 19 || (step & 1) == 0
                    || event.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || (event.articulations() & NoteOrnament.GRACE) == 0) continue;
            var note = notes.get(i);
            if (!smallGraceHead(note)
                    && ((event.articulations() & NoteOrnament.GRACE_SLASH) == 0
                        || !compactDetachedGraceHead(note))) continue;
            var head = note.head();
            var staff = StaffHeadAssignment.nearestHeadStaff(staffs, head.centerY());
            if (staff == null || staff.index != event.staffIndex() || staff.count != event.staffCount()) continue;
            float gap = note.staffGap();
            if (step > 11) {
                if (!smallGraceHead(note) || event.beamCount() < 1 || gap < 10 || gap > 30) continue;
                int a = compactGraceLedgerRow(gray, width, height, head, gap);
                int b = compactGraceLedgerRow(raw, width, height, head, gap);
                if (a >= 0 && b >= 0 && Math.abs(a - b) <= gap * .12f
                        && highGraceLedger(gray, width, height, head.centerX(), staff.pitchBottom, gap, a, step)
                        && highGraceLedger(raw, width, height, head.centerX(), staff.pitchBottom, gap, b, step))
                    events.set(i, event.withStaffStep(step + 1));
            } else if (pairedCompactGraceLedger(gray, raw, width, height, head, staff.pitchBottom, gap))
                events.set(i, event.withStaffStep(10));
        }
    }

    // A high grace can round into the space below its crossing ledger. Count
    // every intervening short rule against the local five-line staff.
    static boolean highGraceLedger(byte[] ink, int width, int height,
            float x, float bottom, float gap, int ledger, int step) {
        if (ledger < 0 || gap < 10 || gap > 30 || step < 13 || step > 19 || (step & 1) == 0)
            return false;
        int count = (step + 1 - 8) / 2;
        var rules = PrintedDirectionStaff.printedRules(ink, width, height, x, bottom, gap);
        if (rules == null) return false;
        float spacing = (rules[0] - 4 * rules[1] - ledger) / count;
        if (Math.abs(spacing - rules[1]) > rules[1] * .10f) return false;
        int cx = Math.round(x), half = Math.round(gap * .41f), outer = Math.round(gap * .95f);
        int radius = Math.round(gap * .16f), flank = Math.round(gap * .3f);
        if (cx < outer || cx + outer >= width) return false;
        for (int i = 1; i < count; i++) {
            int row = Math.round(ledger + i * spacing);
            if (row - radius - flank < 0 || row + radius + flank >= height) return false;
            boolean found = false;
            for (int y = row - radius; y <= row + radius && !found; y++) {
                int at = y * width + cx;
                if ((ink[at - outer] & 255) < 180 || (ink[at + outer] & 255) < 180) continue;
                int thin = 0;
                for (int pos = at - half; pos <= at + half; pos++) {
                    int tone = ink[pos] & 255;
                    if (tone < 170 && Math.min(ink[pos - flank * width] & 255,
                            ink[pos + flank * width] & 255) - tone > 30) thin++;
                }
                found = thin >= (2 * half + 1) * .85f;
            }
            if (!found) return false;
        }
        return true;
    }

    private static boolean pairedCompactGraceLedger(
            byte[] gray, byte[] raw, int width, int height, Component head, float bottom, float gap) {
        float lift = (bottom - head.centerY()) / gap - 4;
        if (gap < 10 || lift < 1.12f || lift > 1.54f) return false;
        int preparedRow = compactGraceLedgerRow(gray, width, height, head, gap);
        int sourceRow = compactGraceLedgerRow(raw, width, height, head, gap);
        if (preparedRow < 0 || sourceRow < 0 || Math.abs(preparedRow - sourceRow) > gap * .12f) return false;
        return compactGraceFirstLedger(gray, width, height, head, bottom, gap, preparedRow)
                && compactGraceFirstLedger(raw, width, height, head, bottom, gap, sourceRow);
    }

    private static boolean compactGraceFirstLedger(
            byte[] ink, int width, int height, Component head, float bottom, float gap, int ledger) {
        float[] rules = PrintedDirectionStaff.printedRules(ink, width, height, head.centerX(), bottom, gap);
        if (rules == null) return false;
        float distance = (rules[0] - ledger) / rules[1] - 4;
        return distance >= .87f && distance <= 1.42f;
    }

    private static int compactGraceLedgerRow(byte[] ink, int width, int height, Component head, float gap) {
        int middle = Math.round(head.centerY()), outer = Math.max(2, Math.round(gap * .24f));
        int wing = Math.max(3, Math.round(gap * .22f)), radius = Math.max(1, Math.round(gap * .16f));
        int left = head.minX() - wing, right = head.maxX() + wing;
        if (left < 0 || right >= width || middle - radius - outer < 0 || middle + radius + outer >= height)
            return -1;
        int bestRow = -1, bestContrast = 0;
        for (int y = middle - radius; y <= middle + radius; y++) {
            int contrast = 0, row = y * width;
            for (int x = left; x <= right; x++) {
                int tone = ink[row + x] & 255;
                int verticalContrast = Math.min(ink[row + x - outer * width] & 255,
                        ink[row + x + outer * width] & 255) - tone;
                if (tone > 170 || (x < head.minX() || x > head.maxX()) && verticalContrast < 24) {
                    contrast = -1;
                    break;
                }
                if (x < head.minX() || x > head.maxX()) contrast += verticalContrast;
            }
            if (contrast > bestContrast) {
                bestRow = y;
                bestContrast = contrast;
            }
        }
        return bestRow;
    }

    static void retainPrintedGraceSlashes(byte[] gray, byte[] raw, int width, int height,
            List<DetectedNote> notes, List<ScoreNoteEvent> events) {
        if (raw == null || raw == gray) return;
        for (int i = 0; i < notes.size(); i++) {
            var event = events.get(i);
            if ((event.articulations() & NoteOrnament.GRACE) == 0) continue;
            var detected = notes.get(i);
            float x = detected.head().centerX();
            float y = detected.head().centerY();
            float gap = detected.staffGap();
            boolean down = event.stemDirection() <= 0
                    && ShortDownstemGrace.proves(raw, width, height, x, y, gap)
                    && ShortDownstemGrace.proves(gray, width, height, x, y, gap);
            boolean up = !down && event.stemDirection() >= 0
                    && (ShortDownstemGrace.provesUpstem(raw, width, height, x, y, gap)
                                && ShortDownstemGrace.provesUpstem(gray, width, height, x, y, gap)
                        || event.kind() == ScoreNoteEvent.Kind.PITCHED && event.beamCount() == 1
                                && (smallGraceHead(detected) || compactDetachedGraceHead(detected))
                                && SlashedGraceFlagInk.detachedUpstemPrefix(
                                        gray, raw, width, height, x, y, detected.head().maxX(), gap));
            if (up && event.beamCount() > 1) {
                int[] stem = attachedRawStem(gray, width, height, detected.head(), gap * .65f);
                up = stem != null && stem[2] < 0
                        && SlashedGraceFlagInk.crossesUpstem(raw, width, height, stem[0], stem[1], y, gap)
                        && SlashedGraceFlagInk.crossesUpstem(gray, width, height, stem[0], stem[1], y, gap);
            }
            if (down || up) events.set(i, event.withArticulations(
                    event.articulations() | NoteOrnament.GRACE_SLASH));
        }
    }

    static void markIsolatedDownstemGraces(byte[] gray, byte[] source, int width, int height,
            List<DetectedNote> notes, List<ScoreNoteEvent> events) {
        if (gray == null || source == null || gray == source) return;
        for (int i = 0; i + 1 < notes.size(); i++) {
            var grace = notes.get(i);
            var event = events.get(i);
            if ((event.articulations() & NoteOrnament.GRACE) != 0 || event.stemDirection() > 0) continue;
            int next = adjacentGraceVoiceIndex(notes, i, 1);
            if (next < 0) continue;
            var principal = notes.get(next);
            float gap = grace.staffGap();
            float dx = principal.head().centerX() - grace.head().centerX();
            int graceWidth = grace.head().maxX() - grace.head().minX() + 1;
            boolean untypedCompactHead = event.beamCount() == 0 && event.stemDirection() == 0
                    && event.unbeamedDurationBeats() == ScoreNoteEvent.DURATION_QUARTER;
            if (!sameGraceVoice(grace, principal) || event.beamCount() > 2
                    || event.beamCount() == 0 && !untypedCompactHead
                    || event.augmentationDots() != 0 || principal.event().beamCount() != 0
                    || principal.event().unbeamedDurationBeats() != ScoreNoteEvent.DURATION_QUARTER
                    || graceWidth > Math.ceil(gap) || grace.head().maxY() - grace.head().minY() + 1 > Math.ceil(gap * .87f)
                    || grace.head().area() > gap * gap * .65f || principal.head().area() < grace.head().area() * 1.65f
                    || principal.head().maxX() - principal.head().minX() + 1 < graceWidth * 1.30f
                    || dx < gap * 1.25f || dx > gap * 3
                    || Math.abs(grace.head().centerY() - principal.head().centerY()) > gap * 1.15f
                    || i > 0 && sameGraceVoice(grace, notes.get(i - 1))
                            && smallGraceHead(notes.get(i - 1))) continue;
            if (ShortDownstemGrace.proves(gray, width, height, grace.head().centerX(), grace.head().centerY(), gap)
                    && ShortDownstemGrace.proves(source, width, height, grace.head().centerX(), grace.head().centerY(), gap))
                events.set(i, asEngravedGrace(event, 1).withStemDirection(-1));
        }
    }

    static ScoreNoteEvent asEngravedGrace(ScoreNoteEvent e, int beams) {
        return new ScoreNoteEvent(
                        e.measureIndex(),
                        e.positionInMeasure(),
                        e.staffStep(),
                        e.staffIndex(),
                        e.staffCount(),
                        e.pageY(),
                        e.tiedFromPrevious(),
                        e.augmentationDots(),
                        beams,
                        e.writtenAccidental(),
                        0,
                        e.tupletDivisor(),
                        e.followingRestBeats(),
                        e.articulations() | NoteOrnament.GRACE,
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
    }

    static boolean sameGraceVoice(DetectedNote a, DetectedNote b) {
        return a.event().measureIndex() == b.event().measureIndex()
                && a.event().staffIndex() == b.event().staffIndex()
                && a.event().staffCount() == b.event().staffCount();
    }

    static boolean compactDoubleBeamedGraceHead(DetectedNote note) {
        return note.event().augmentationDots() == 0 && compactDoubleBeamedGraceBody(note);
    }

    private static boolean compactDoubleBeamedGraceBody(DetectedNote note) {
        float gap = note.staffGap();
        return note.head().maxX() - note.head().minX() + 1 <= gap * 1.2f
                && note.head().maxY() - note.head().minY() + 1 <= gap
                && note.head().area() <= gap * gap * .8f
                && note.event().beamCount() == 2
                && note.event().unbeamedDurationBeats() < ScoreNoteEvent.DURATION_HALF;
    }

    private static boolean reducedPairedGrace(DetectedNote n, boolean existingGracePair) {
        return n.head().maxX() - n.head().minX() + 1
                        <= (existingGracePair ? Math.ceil(n.staffGap() * 1.05f) : n.staffGap() * 1.05f)
                && n.head().maxY() - n.head().minY() + 1 <= n.staffGap() * 1.2f
                && n.head().area() <= n.staffGap() * n.staffGap() * .8f
                && n.event().unbeamedDurationBeats() < 2
                && n.event().augmentationDots() == 0;
    }

    /** Slightly enlarged masks still need a short, shared beam and a larger principal. */
    static boolean compactBeamedGraceHead(
            DetectedNote n, byte[] gray, int width, int height) {
        if (gray == null
                || n.head().maxX() - n.head().minX() + 1 > Math.ceil(n.staffGap() * 1.25f)
                || n.head().maxY() - n.head().minY() + 1 > Math.ceil(n.staffGap() * 1.10f)
                || n.head().area() > n.staffGap() * n.staffGap()
                || n.event().augmentationDots() != 0
                || n.event().beamCount() < 1
                || n.event().unbeamedDurationBeats() >= ScoreNoteEvent.DURATION_HALF) return false;
        int[] stem = attachedRawStem(gray, width, height, n.head(), n.staffGap() * .65f);
        return stem != null && Math.abs(stem[1] - n.head().centerY()) <= n.staffGap() * 3.1f;
    }

    /** A small opening unison can be slurred into one voice of a larger chord.
     * A confirmed slashed flag distinguishes the grace slur from a tie. */
    /** A small flagged lead-in can sit above the beam joining two full-size attacks.
     * Its own shaft and the slur into the high ledger note must survive both rasters. */
    static void retainSlurredLedgerLeads(List<DetectedNote> notes, List<Component> rawHeads,
            List<MeasureRegion> measures, byte[] gray, byte[] raw, int width, int height,
            java.util.Set<Component> upstems) {
        if (gray == raw || !sameRaster(gray, raw) || gray.length != (long) width * height) return;
        var added = new ArrayList<DetectedNote>();
        var removed = new java.util.HashSet<Component>();
        for (int i = 0; i < notes.size(); i++) {
            var top = notes.get(i);
            var attack = top.event();
            float gap = top.staffGap();
            if (attack.staffIndex() != 0 || attack.staffCount() != 2 || attack.staffStep() < 12
                    || attack.positionInMeasure() > .30f || attack.beamCount() > 1 || attack.tiedFromPrevious()
                    || attack.kind() != ScoreNoteEvent.Kind.PITCHED || attack.tupletDivisor() != 1
                    || attack.augmentationDots() != 0 || ScoreNoteTiming.grace(attack)
                    || gap < 11 || gap > 23 || attack.measureIndex() >= measures.size()) continue;
            Component anchor = top.head();
            int lead = -1, alias = -1, prior = -1;
            for (int j = i - 1; j >= 0; j--) {
                var n = notes.get(j);
                if (n.event().measureIndex() != attack.measureIndex()) break;
                if (!sameGraceVoice(n, top)) continue;
                float dx = anchor.centerX() - n.head().centerX();
                if (dx < .4f * gap) continue;
                if (dx > 5.5f * gap) break;
                if (dx >= 3.4f * gap) {
                    if (n.event().beamCount() == 1 && n.event().staffStep() <= attack.staffStep() - 5
                            && !ScoreNoteTiming.grace(n.event())) prior = j;
                    break;
                }
                if (dx >= gap * 1.8f && Math.abs(n.head().centerY() - anchor.centerY() - gap * .5f) < gap * .35f
                        && lead < 0) lead = j;
                else if (alias < 0 && dx <= gap * 1.45f && n.head().centerY() > anchor.centerY() + gap * 3f)
                    alias = j;
                else break;
            }
            if (prior < 0 || lead >= 0 && alias < 0 && ScoreNoteTiming.grace(notes.get(lead).event())) continue;
            Component prefix = lead < 0 ? null : notes.get(lead).head();
            if (prefix == null) {
                for (var h : rawHeads) {
                    float dx = anchor.centerX() - h.centerX();
                    if (dx < gap * 1.8f || dx > gap * 3.3f
                            || Math.abs(h.centerY() - anchor.centerY() - gap * .5f) >= gap * .35f
                            || h.area() < .23f * gap * gap) continue;
                    if (prefix != null) { prefix = null; break; }
                    prefix = h;
                }
            }
            if (prefix == null || prefix.area() < .23f * gap * gap || prefix.area() > .82f * gap * gap
                    || prefix.area() * 1.42f > anchor.area() || prefix.maxX() - prefix.minX() > gap * 1.21f
                    || prefix.maxY() - prefix.minY() > gap || prefix.centerX() - notes.get(prior).head().centerX() < gap
                    || !ledgerLeadInk(gray, width, height, prefix.centerX(), prefix.centerY(), anchor.centerX())
                    || !ledgerLeadInk(raw, width, height, prefix.centerX(), prefix.centerY(), anchor.centerX())) continue;
            if (alias >= 0) {
                var suspect = notes.get(alias);
                var left = notes.get(prior).head();
                if (suspect.head().area() > gap * gap * .85f || suspect.head().maxY() - suspect.head().minY() > gap * .85f
                        || suspect.event().augmentationDots() != 0 || suspect.event().tiedFromPrevious()
                        || suspect.event().beamCount() > 1 || suspect.event().tupletDivisor() != 1
                        || suspect.event().writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || !ledgerLeadBeam(gray, width, height, gap, left.centerX(), anchor.centerX(),
                                suspect.head().centerX(), suspect.head().centerY())
                        || !ledgerLeadBeam(raw, width, height, gap, left.centerX(), anchor.centerX(),
                                suspect.head().centerX(), suspect.head().centerY())) continue;
                removed.add(suspect.head());
                for (int j = prior + 1; j < notes.size(); j++) {
                    var peer = notes.get(j);
                    if (peer.event().measureIndex() != attack.measureIndex()
                            || peer.head().centerX() > anchor.centerX() + gap * .4f) break;
                    if (sameGraceVoice(peer, top) && Math.abs(peer.head().centerX() - anchor.centerX()) <= gap * .4f
                            && peer.event().beamCount() == 0 && peer.event().unbeamedDurationBeats() == 1)
                        notes.set(j, new DetectedNote(peer.event().withBeamAndStem(1, -1, 0), peer.head(), peer.staffGap()));
                }
            }
            var box = measures.get(attack.measureIndex());
            float position = (prefix.centerX() / width - box.left()) / (box.right() - box.left());
            int accidental = lead < 0 ? ScoreNoteEvent.ACCIDENTAL_FROM_KEY : notes.get(lead).event().writtenAccidental();
            var grace = new ScoreNoteEvent(attack.measureIndex(), position, attack.staffStep() - 1, 0, 2,
                    prefix.centerY() / height, false, 0, 1, accidental, 0, 1, 0, NoteOrnament.GRACE,
                    attack.clefBottomDiatonic(), false, 0, false, attack.octaveShift(), 0, 1, 1,
                    ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL, 0, null);
            var candidate = new DetectedNote(grace, prefix, gap);
            if (lead < 0) added.add(candidate);
            else notes.set(lead, candidate);
            upstems.add(prefix);
        }
        if (!removed.isEmpty()) notes.removeIf(n -> removed.contains(n.head()));
        if (!added.isEmpty()) {
            notes.addAll(added);
            notes.sort(Comparator.comparingInt((DetectedNote n) -> n.event().measureIndex())
                    .thenComparingDouble(n -> n.event().positionInMeasure())
                    .thenComparingInt(n -> n.event().staffIndex()).thenComparingInt(n -> n.event().staffStep()));
        }
    }

    static boolean ledgerLeadInk(byte[] ink, int width, int height, float x, float y, float principal) {
        float span = principal - x;
        if (span < 20 || x < 0 || principal >= width || y < span * 1.35f || y >= height) return false;
        int top = Math.round(y - span * .65f), bottom = Math.round(y - span * .15f);
        int shaft = 0;
        for (int col = Math.round(x + span * .07f); col <= Math.round(x + span * .26f); col++) {
            int hits = 0;
            for (int row = top; row <= bottom; row++) if ((ink[row * width + col] & 255) < 168) hits++;
            shaft = Math.max(shaft, hits);
        }
        if (shaft < (bottom - top + 1) * .56f) return false;
        int arc = 0;
        for (int col = Math.round(x + span * .32f); col <= Math.round(x + span * .75f); col++)
            for (int row = Math.round(y - span * 1.24f); row <= Math.round(y - span * .77f); row++)
                if ((ink[row * width + col] & 255) < 168) { arc++; break; }
        if (arc < span * .36f) return false;
        int bend = 0;
        for (int row = Math.round(y - span * .9f); row <= Math.round(y - span * .52f); row++)
            for (int col = Math.round(x + span * .73f); col <= Math.round(principal); col++)
                if ((ink[row * width + col] & 255) < 168) { bend++; break; }
        return bend >= span * .22f;
    }

    static boolean ledgerLeadBeam(byte[] ink, int width, int height, float gap, float left, float right,
            float x, float y) {
        int start = Math.round(left - gap * .3f), end = Math.round(right - gap * .75f);
        if (start < 0 || end >= width || end - start < 2.8f * gap || x < start || x > end) return false;
        int radius = Math.round(gap * .18f);
        for (float slope : new float[] {.2f, .25f, .3f}) {
            int dark = 0;
            for (int col = start; col <= end; col++) {
                int row = Math.round(y + (x - col) * slope);
                if (row - radius < 0 || row + radius >= height) return false;
                if ((ink[(row - radius) * width + col] & 255) < 172
                        && (ink[(row + radius) * width + col] & 255) < 172) dark++;
            }
            if (dark >= (end - start + 1) * .88f) return true;
        }
        return false;
    }

    // An engraved rule fleck can be attached as a dot to a small accidental prefix.
    // This exception is only used when both rasters prove the detached crossed flag.
    private static boolean detachedGraceWithLineDot(DetectedNote prefix, DetectedNote principal) {
        var event = prefix.event();
        return event.augmentationDots() == 1 && event.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && event.staffStep() >= 0 && event.staffStep() <= 8 && (event.staffStep() & 1) == 0
                && !event.tiedFromPrevious() && event.tupletDivisor() == 1 && !event.crossStaffBeam()
                && principal.event().unbeamedDurationBeats() == 1 && principal.event().beamCount() == 0
                && principal.head().area() > prefix.head().area() * 2 && LedgerSpaceOwnership.compactDetachedGraceBody(prefix);
    }
}
