// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class CurvedFlagEvidence {
    private CurvedFlagEvidence() {}

    // A separate slur above the tip can coexist with a flag lower on the shaft.
    // Require a solid shoulder followed by a detached, narrow wall between rules.
    private static boolean hasShoulderBelowArc(byte[] gray, int width, int height, int x, int tip,
            float gap, int threshold) {
        if (gap < 10 || x < 0 || tip < 0 || x + Math.round(gap * 1.25f) >= width
                || tip + Math.round(gap * 2.25f) >= height) return false;
        int shoulder = 0, wall = 0;
        for (int dy = Math.round(gap * .40f); dy <= Math.round(gap * 2.25f); dy++) {
            int row = (tip + dy) * width + x;
            if (StemStrokeEvidence.rawRuleBeyondFlag(gray, width, tip + dy, x, gap, threshold)) continue;
            if (dy <= gap * 1.15f) {
                int dx = 0;
                while (dx <= gap * .25f && (gray[row + dx] & 255) <= threshold) dx++;
                if (dx > gap * .25f) shoulder++;
            } else {
                if (shoulder < Math.round(gap * .18f)) return false;
                int dx = Math.round(gap * .26f);
                while (dx < gap * 1.25f && (gray[row + dx] & 255) > threshold) dx++;
                if (dx < gap * .54f || dx > gap * .95f) continue;
                int edge = dx;
                while (edge < gap * 1.25f && (gray[row + edge] & 255) <= threshold) edge++;
                if (edge < gap * 1.25f && edge - dx >= gap * .07f && edge - dx <= gap * .28f) wall++;
            }
        }
        return wall >= Math.round(gap * .4f);
    }

    /** A single flag is a narrow curved hook, not a horizontal beam-width run. */
    static boolean hasCurvedFlag(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            float gap,
            int stemX,
            int end,
            boolean upward) {
        return hasCurvedFlag(labels, gray, width, height, head, gap, stemX, end, upward, false);
    }

    static boolean hasCurvedFlag(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            float gap,
            int stemX,
            int end,
            boolean upward,
            boolean pale) {
        int left = Math.max(0, (int) Math.floor(stemX + gap * .25f));
        int right = Math.min(width - 1, Math.round(stemX + gap * 1.5f));
        int top = Math.max(0, Math.round(upward ? end : end - gap * 2.3f));
        int bottom = Math.min(height - 1, Math.round(upward ? end + gap * 2.3f : end));
        int flagThreshold = BeamInkThreshold.at(gray, width, height, stemX, top, bottom, gap);
        if (pale && flagThreshold == 165) flagThreshold = 205;
        // A slur can return beside the shaft but continues around its free
        // endpoint to the other side. A flag is rooted at that endpoint.
        if (StemStrokeEvidence.curvePastStemEnd(gray, width, height, stemX, end, gap, upward, flagThreshold)
                && !(upward && hasShoulderBelowArc(gray, width, height, stemX, end, gap, flagThreshold)))
            return false;
        // A staff band can hide the hook's root; compensate only for that narrow occlusion.
        float rootDistance = gap * 1.15f;
        int coveredRows = 0;
        for (int step = 0; step <= Math.round(rootDistance); step++) {
            int y = end + (upward ? step : -step);
            if (y >= 0
                    && y < height
                    && StemStrokeEvidence.rawRuleBeyondFlag(gray, width, y, stemX, gap, flagThreshold)) coveredRows++;
        }
        rootDistance += Math.min(coveredRows, Math.round(gap * .30f));
        int rows = 0, nearEnd = 0, bulge = 0, exterior = 0, rootRows = 0, separate = 0;
        for (int y = top; y <= bottom; y++) {
            if (Math.abs(y - head.centerY()) < gap * .65f) continue;
            // Do not count staff/ledger strokes as the hook's side wall.
            if (labels != null && StemStrokeEvidence.rowLabelCount(
                            labels,
                            width,
                            y,
                            Math.max(0, stemX - Math.round(gap)),
                            Math.min(width - 1, stemX + Math.round(gap * 3)),
                            OmrMeasurePostProcessor.STAFF)
                    > gap) continue;
            // A staff rule can be painted as a generic symbol where a flag crosses
            // it. Its long continuation on both sides is still printed evidence.
            if (StemStrokeEvidence.rawRuleBeyondFlag(gray, width, y, stemX, gap, flagThreshold)) continue;
            int minX = right + 1, maxX = left - 1;
            for (int x = left; x <= right; x++) {
                if ((gray[y * width + x] & 0xff) > flagThreshold
                        || labels != null && labels[y * width + x] == OmrMeasurePostProcessor.NOTEHEAD) continue;
                // A nearby rest can enter this window beyond the curved hook.
                // Measure the nearest ink run, not the disconnected rest beside it.
                if (maxX >= left && x - maxX > 2) break;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
            }
            if (maxX < minX) continue;
            // The dot of a neighbouring eighth rest may occupy the window before
            // the hook leaves its stem. It cannot be the root of this flag.
            if (Math.abs(y - end) < gap * .5f && minX - stemX > gap * .6f) {
                continue;
            }
            // A rule fringe at the tip is not independent evidence of a flag root.
            if (Math.abs(y - end) <= rootDistance
                    && minX - stemX <= gap * .5f
                    && (Math.abs(y - end) > gap * .1f
                            || !FlagRootStaffRule.matches(
                                    gray, width, height, y, stemX, gap, flagThreshold))) rootRows++;
            rows++;
            if (Math.abs(y - end) <= rootDistance) nearEnd++;
            if (maxX - stemX >= gap * .55f) {
                bulge++;
                if (minX - stemX > gap * .35f) separate++;
            }
            if (maxX >= right - 1) exterior++;
        }
        // At a long downstem crossing staff ink, a swollen shaft can itself
        // reach the bulge window. Require a side wall clear of the shaft.
        if (!upward && end - head.centerY() >= gap * 4 && coveredRows >= gap * .25f
                && separate == 0) return false;
        // Every hook needs a root beside the shaft, even when nearby slur ink
        // enters only after the narrow detached-ink exclusion window.
        return rootRows >= Math.max(2, Math.round(gap * .16f))
                && rows >= Math.max(4, Math.round(gap * .65f))
                && nearEnd >= Math.max(2, Math.round(gap * .16f))
                && bulge >= Math.max(3, Math.round(gap * .30f))
                && exterior <= Math.max(1, Math.round(rows * .15f));
    }

    /**
     * A small, stemmed prefix may precede the first full-sized attack used by the measure detector.
     * Never bridge an internal barline or another row.
     */
    static int openingGraceMeasure(
            List<MeasureRegion> measures, float x, Staff staff, int width, int height) {
        float cy = (staff.top + staff.bottom) * .5f / height;
        int first = -1;
        for (int i = 0; i < measures.size(); i++) {
            MeasureRegion m = measures.get(i);
            if (cy < m.top() || cy > m.bottom()) continue;
            if (first < 0 || m.left() < measures.get(first).left()) first = i;
        }
        if (first < 0) return -1;
        float distance = measures.get(first).left() * width - x;
        return distance > 0 && distance <= staff.pitchGap * 3 ? first : -1;
    }

    static boolean openingGraceFlag(
            byte[] gray, int width, int height, Component head, float gap) {
        int[] stem = StemAttachmentEvidence.attachedRawStem(gray, width, height, head, gap * .65f);
        return stem != null
                && stem[2] < 0
                && head.centerY() - stem[1] < gap * 3.5f
                && SlashedGraceFlagInk.count(
                                gray, width, height, head.centerX(), head.centerY(), stem[0], gap)
                        > 0;
    }

    /** An opening signature sharp cannot belong to a note on the far side of the printed meter. */
    static void detachPreMeterOpeningSharps(
            List<DetectedNote> notes, Map<?, WrittenAccidentalChoice> choices,
            List<MeasureRegion> measures, List<AccidentalCandidate> candidates, byte[] labels, byte[] gray, byte[] raw, int width, int height) {
        if (measures.isEmpty() || !RasterEvidence.sameRaster(gray, raw) || gray == raw) return;
        float edge = measures.get(0).left() * width;
        var aliases = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.event().measureIndex() != 0 || n.event().staffCount() != 2
                    || n.event().writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP) continue;
            var choice = choices.get(n.head());
            if (choice == null || !(choice.glyph() instanceof Component glyph)
                    || glyph.maxX() >= edge - n.staffGap() * .24f
                    || n.head().minX() - glyph.maxX() < n.staffGap() * 2.2f) continue;
            aliases.add(i);
        }
        if (aliases.isEmpty()) return;
        var meter = MeterChangeDetector.pairedOpeningDetachedDupleInk(
                labels, gray, raw, width, height, measures, notes.stream().map(DetectedNote::event).toList());
        if (meter == null
                || !MeterChangeDetector.samePrintedMeterPair(gray, width, height, meter.upper(), meter.lower())
                || !MeterChangeDetector.samePrintedMeterPair(raw, width, height, meter.upper(), meter.lower())) return;
        for (int i : aliases) {
            var n = notes.get(i);
            var glyph = (Component) choices.get(n.head()).glyph();
            var crop = n.event().staffIndex() == 0 ? meter.upper() : meter.lower();
            if (glyph.maxX() > crop.left() - crop.gap() * .36f
                    || n.head().minX() < crop.right() + crop.gap() * .65f
                    || candidates.stream().anyMatch(candidate -> {
                        var inline = candidate.component();
                        return inline.minX() >= crop.right() - crop.gap() * .1f
                                && inline.maxX() <= n.head().minX() + crop.gap() * .25f
                                && inline.maxY() - inline.minY() >= crop.gap() * 1.05f
                                && Math.abs(inline.centerY() - n.head().centerY()) < crop.gap() * .8f;
                    })) continue;
            notes.set(i, new DetectedNote(n.event().withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FROM_KEY),
                    n.head(), n.staffGap()));
            choices.remove(n.head());
        }
    }

    static void resolveDisplacedSigns(List<DetectedNote> notes,
            IdentityHashMap<Object, WrittenAccidentalChoice> choices,
            IdentityHashMap<Component, Component> proved, byte[] labels, byte[] gray, byte[] raw,
            int width, int height, IdentityHashMap<Component, Component> partners) {
        AccidentalState.resolveSignsOnDisplacedHalves(notes,choices,proved,labels,gray,raw,width,height);
        AccidentalState.resolveBrokenNaturals(notes,choices,proved,labels,gray,raw,width,height);
        if (RasterEvidence.sameRaster(gray,raw) && gray.length == (long) width*height
                && labels != null && labels.length == gray.length)
            AccidentalState.resolveSecondSigns(notes,choices,proved,labels,gray,raw,width,height,partners);
    }

    static Component cancellingSecond(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            int left, int right, float y, float gap) {
        if (gap < 11 || right-left < 1.1f*gap || right-left > 2.3f*gap || y < 2*gap || y+2*gap >= h
                || left < gap || right+gap >= w) return null;
        int x = (left+right)/2, area = 0, top = h, bottom = -1;
        int min = x-Math.round(.5f*gap), max = x+Math.round(.5f*gap);
        for (int row = Math.round(y-1.6f*gap); row <= y+1.6f*gap; row++)
            for (int col = min; col <= max; col++)
                if (labels[row*w+col] == OmrMeasurePostProcessor.CLEF_OR_KEY) {
                    top = Math.min(top,row);
                    bottom = Math.max(bottom,row);
                    area++;
                }
        if (area < gap*gap*.34f || bottom-top < 2.2f*gap || Math.abs((top+bottom)*.5f-y) > .23f*gap
                || !AccidentalState.splitNatural(gray,raw,w,x,y,gap) || AccidentalState.secondPostEnds(gray,raw,w,x,y,gap)) return null;
        return new Component(area,min,max,top,bottom,x,y);
    }
}
