// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;

final class BassVoiceRecovery {
    private BassVoiceRecovery() {}

    /** Two independently printed matching rest bodies can fill the two interior
     * beats of a sparse accompaniment or release both hands on the last beat. */
    static RestLead recoverQuarterColumns(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests,
            List<MeasureRegion> bars, List<SixteenthRestDetector.Staff> staffs,
            byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        if (labels == null || !sameRaster(gray, raw) || labels.length != gray.length || bars.isEmpty())
            return new RestLead(notes, rests);
        if (notes.isEmpty() || staffs.isEmpty()) return new RestLead(notes, rests);
        var lanes = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() == 2)
                lanes.computeIfAbsent(n.measureIndex()*2+n.staffIndex(), ignored -> new ArrayList<>()).add(i);
        }
        List<ScoreNoteEvent> adjusted = null;
        List<ScoreRestEvent> corrected = null;
        for (int m = 0; m < bars.size(); m++) {
            var bar = bars.get(m);
            var upper = lanes.get(m*2);
            var lower = lanes.get(m*2+1);
            if (upper == null || lower == null || lower.size() < 2 || lower.size() > 6
                    || bar.cadenceQuarterBeats() != 0) continue;
            boolean parallel = upper.size() <= 6;
            var targets = new ArrayList<>(lower);
            if (parallel) targets.addAll(upper);
            int[] mask = new int[2];
            float[] columns = {-1,-1,-1,-1};
            boolean ok = true;
            float first = 1, last = 0;
            for (int i : targets) {
                var n = notes.get(i);
                if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.stemDirection() == 0
                        || n.tupletDivisor() > 1 || n.tiedFromPrevious() || n.boundaryTies() != 0
                        || n.unbeamedDurationBeats() > 1 || n.augmentationDots() != 0
                        || n.crossStaffBeam() || ScoreNoteTiming.grace(n) || n.leadingRestBeats() > 0)
                    ok = false;
                int column = Math.round((n.positionInMeasure()-.06f)*4);
                if (column < 0 || column > 3 || Math.abs(n.positionInMeasure()-.06f-column*.25f) > .085f)
                    ok = false;
                if (!ok) break;
                if (columns[column] >= 0 && Math.abs(columns[column]-n.positionInMeasure()) > .035f) {
                    ok = false;
                    break;
                }
                columns[column] = n.positionInMeasure();
                mask[n.staffIndex()] |= 1 << column;
                first = Math.min(first, n.positionInMeasure());
                last = Math.max(last, n.positionInMeasure());
            }
            if (!ok || (parallel ? mask[0]!=7 || mask[1]!=7 : mask[1]!=9)) continue;
            for (var r : rests) {
                if (r.measureIndex() != m || !parallel && r.staffIndex() == 0) continue;
                if (r.isFullMeasure() || r.durationBeats() > 1
                        || (parallel ? r.positionInMeasure() < .68f
                                : r.positionInMeasure() < .17f || r.positionInMeasure() > .65f)) ok = false;
            }
            if (!ok) continue;
            float left = bar.left()*w, span = (bar.right()-bar.left())*w;
            float unit = (last-first)/(parallel ? 2 : 3);
            float gap = 0;
            var pair = new Component[2];
            for (var staff : staffs) {
                if (staff.count()!=2 || staff.bottom() < h*bar.top() || staff.top() > h*bar.bottom()
                        || !parallel && staff.index()!=1 || staff.gap()<10 || staff.gap()>28) continue;
                gap = staff.gap();
                if (unit*span < 3*gap) continue;
                for (int i = 0; i < 2; i++) {
                    if (parallel && i!=staff.index()) continue;
                    float x = left + (first + unit*(parallel ? 3 : i+1))*span;
                    var body = terminalQuarterRestBody(labels, gray, w, h, staff,
                            Math.round(x-1.55f*gap), Math.round(x+1.55f*gap));
                    if (body != null && compactQuarterBody(labels, gray, raw, w, body, gap)) pair[i] = body;
                }
            }
            var a=pair[0];
            var b=pair[1];
            if (a==null || b==null || (parallel ? Math.abs(a.centerX()-b.centerX()) > gap*.38f
                    : Math.abs(a.centerY()-b.centerY())>gap*.45f)
                    || !repeatedRestContour(labels, gray, raw, w, h, Math.round(a.centerX()),
                            Math.round(a.centerY()), Math.round(b.centerX()), Math.round(b.centerY()), gap, 1.8f, .73f))
                continue;
            if (!parallel) {
                // The other part must actually print an attack at both rests.
                boolean atFirst = false, atSecond = false;
                for (int i : upper) {
                    float x = left + span*notes.get(i).positionInMeasure();
                    atFirst |= Math.abs(x-a.centerX()) < .56f*gap;
                    atSecond |= Math.abs(x-b.centerX()) < .56f*gap;
                }
                if (!atFirst || !atSecond) continue;
            }
            if (adjusted == null) {
                adjusted = new ArrayList<>(notes);
                corrected = new ArrayList<>(rests);
            }
            for (int i : targets) {
                var n = notes.get(i);
                float release = parallel ? n.positionInMeasure() > .44f ? 1 : 0
                        : n.positionInMeasure()<.2f ? 2 : 0;
                adjusted.set(i, n.withBeamAndStem(0,n.stemDirection(),1).withFollowingRest(release));
            }
            int index = m;
            corrected.removeIf(r -> r.measureIndex()==index && (parallel || r.staffIndex()==1));
            for (int i=0;i<2;i++) {
                var glyph = pair[i];
                corrected.add(new ScoreRestEvent(m, (glyph.centerX()-left)/span, glyph.centerY()/h,
                        (glyph.maxY()-glyph.minY()+1f)/h, parallel ? i : 1, 2, 1));
            }
        }
        if (adjusted == null) return new RestLead(notes,rests);
        corrected.sort(Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return new RestLead(adjusted,corrected);
    }

    static boolean compactQuarterBody(byte[] labels, byte[] gray, byte[] raw, int w,
            Component body, float gap) {
        int width=body.maxX()-body.minX()+1, height=body.maxY()-body.minY()+1;
        if (width<.68f*gap || width>1.3f*gap || height<2.1f*gap || height>3.35f*gap
                || body.area()<width*height*.34f || body.area()>width*height*.8f) return false;
        int top=0, bottom=0, waist=width;
        for (int y=body.minY(); y<=body.maxY(); y++) {
            int hits=0;
            for (int x=body.minX(); x<=body.maxX(); x++) {
                int p=y*w+x;
                if (labels[p]==OmrMeasurePostProcessor.STEM_OR_REST
                        && (gray[p]&255)<171 && (raw[p]&255)<171) hits++;
            }
            float fraction=(y-body.minY()+.5f)/height;
            if (fraction<.4f) top=Math.max(top,hits);
            else if (fraction>.6f) bottom=Math.max(bottom,hits);
            else waist=Math.min(waist,hits);
        }
        return Math.min(top,bottom)>.54f*gap && waist < Math.min(top,bottom)-.10f*gap;
    }

    static Component terminalQuarterRestBody(byte[] labels, byte[] prepared, int width, int height,
            SixteenthRestDetector.Staff staff, int left, int right) {
        float[] frame = PrintedRestFrameEvidence.restFrame(staff, (left + right) * .5f);
        int top = Math.round(frame[0] - frame[1] * 4.12f);
        int bottom = Math.round(frame[0] + frame[1] * .12f);
        if (left < 0 || right >= width || right <= left || top < 0 || bottom >= height) return null;
        int minX = right, maxX = left, minY = bottom, maxY = top, area = 0, sumX = 0, sumY = 0;
        for (int y = top; y <= bottom; y++) {
            int row = y * width;
            for (int x = left; x <= right; x++) {
                if (labels[row + x] != OmrMeasurePostProcessor.STEM_OR_REST
                        || (prepared[row + x] & 255) >= 171) continue;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
                area++;
                sumX += x;
                sumY += y;
            }
        }
        if (area == 0 || minX <= left || maxX >= right || minY <= top || maxY >= bottom
                || sumY / (float) area < frame[0] - frame[1] * 2.8f
                || sumY / (float) area > frame[0] - frame[1] * .7f) return null;
        return new Component(area, minX, maxX, minY, maxY, sumX / (float) area, sumY / (float) area);
    }

    static int restGlyphX(ScoreRestEvent rest, MeasureRegion bar, int width) {
        return Math.round((bar.left() + rest.positionInMeasure() * (bar.right() - bar.left())) * width);
    }

    static boolean repeatedRestContour(byte[] labels, byte[] prepared, byte[] original,
            int width, int height, int x, int y, int sourceX, int sourceY,
            float gap, float heightInSpaces, float match) {
        return repeatedRestContour(labels, prepared, original, width, height, x, y, sourceX, sourceY,
                gap, heightInSpaces, match, false);
    }

    private static boolean repeatedRestContour(byte[] labels, byte[] prepared, byte[] original,
            int width, int height, int x, int y, int sourceX, int sourceY,
            float gap, float heightInSpaces, float match, boolean split) {
        int halfWidth = Math.round(gap * .95f), halfHeight = Math.round(gap * heightInSpaces);
        int shiftX = Math.round(gap * .39f), shiftY = Math.round(gap * .55f);
        if (Math.min(x, sourceX) < halfWidth + shiftX || Math.max(x, sourceX) + halfWidth + shiftX >= width
                || Math.min(y, sourceY) < halfHeight + shiftY
                || Math.max(y, sourceY) + halfHeight + shiftY >= height) return false;
        int stride = 2 * (halfWidth + shiftX) + 1;
        int center = (halfHeight + shiftY) * stride + halfWidth + shiftX;
        int size = stride * (2 * (halfHeight + shiftY) + 1);
        var target = new byte[size];
        var sample = new byte[size];
        int targetPrepared = 0, targetOriginal = 0, samplePrepared = 0, sampleOriginal = 0;
        for (int dy = -halfHeight; dy <= halfHeight; dy++) {
            for (int dx = -halfWidth; dx <= halfWidth; dx++) {
                int at = center + dy * stride + dx;
                int targetIndex = (y + dy) * width + x + dx;
                int sampleIndex = (sourceY + dy) * width + sourceX + dx;
                target[at] = restContourPixel(labels, prepared, original, targetIndex, split);
                targetPrepared += target[at] & 1;
                targetOriginal += target[at] >>> 1;
                sample[at] = restContourPixel(labels, prepared, original, sampleIndex, split);
                samplePrepared += sample[at] & 1;
                sampleOriginal += sample[at] >>> 1;
            }
        }
        int minimum = Math.round(gap * gap * .45f);
        if (Math.min(Math.min(targetPrepared, targetOriginal), Math.min(samplePrepared, sampleOriginal)) < minimum)
            return false;
        for (int dy = -shiftY; dy <= shiftY; dy++) {
            for (int dx = -shiftX; dx <= shiftX; dx++) {
                int commonPrepared = 0, commonOriginal = 0;
                int translated = dy * stride + dx;
                for (int row = -halfHeight; row <= halfHeight; row++) {
                    int at = center + row * stride - halfWidth;
                    for (int i = at; i <= at + 2 * halfWidth; i++) {
                        int common = target[i] & sample[i + translated];
                        commonPrepared += common & 1;
                        commonOriginal += common >>> 1;
                    }
                }
                if (2 * commonPrepared >= (targetPrepared + samplePrepared) * match
                        && 2 * commonOriginal >= (targetOriginal + sampleOriginal) * match) return true;
            }
        }
        return false;
    }

    private static byte restContourPixel(byte[] labels, byte[] prepared, byte[] original, int index, boolean split) {
        if (labels[index] != OmrMeasurePostProcessor.STEM_OR_REST && !(split
                && (labels[index] == OmrMeasurePostProcessor.NOTEHEAD || labels[index] == OmrMeasurePostProcessor.SYMBOL)))
            return 0;
        return (byte) (((prepared[index] & 255) < 171 ? 1 : 0) | ((original[index] & 255) < 171 ? 2 : 0));
    }

    /** A matching eighth-rest body still needs its own detached dot in both source planes. */
    static List<ScoreRestEvent> restoreRepeatedDottedBassRests(
            List<ScoreRestEvent> rests, List<ScoreNoteEvent> notes, List<MeasureRegion> measures,
            List<SixteenthRestDetector.Staff> staffs, List<Component> symbols,
            byte[] labels, byte[] prepared, byte[] original, int width, int height) {
        if (original == null || original == prepared || original.length != labels.length || rests.size() < 2)
            return rests;
        List<ScoreRestEvent> repaired = null;
        int trials = 24;
        for (var leading : rests) {
            if (leading.staffCount() != 2 || leading.staffIndex() != 1 || leading.durationBeats() != 1
                    || leading.kind() != ScoreRestEvent.Kind.LITERAL || leading.positionInMeasure() > .40f)
                continue;
            int measure = leading.measureIndex();
            var bar = measures.get(measure);
            if (rests.stream().anyMatch(r -> r.measureIndex() == measure && r.staffIndex() == 1 && r != leading))
                continue;
            float attack = firstDownstemBassSixteenthDyad(notes, measure);
            if (attack > .85f || attack < leading.positionInMeasure() + .12f) continue;
            int leadX = restGlyphX(leading, bar, width), leadY = Math.round(leading.pageY() * height);
            int attackX = Math.round((bar.left() + attack * (bar.right() - bar.left())) * width);
            for (var staff : staffs) {
                float gap = staff.gap();
                if (staff.index() != 1 || staff.count() != 2 || gap < 12 || gap > 25
                        || leadY < staff.top() - .6f * gap || leadY > staff.bottom() + .3f * gap) continue;
                for (var exemplar : rests) {
                    if (exemplar.staffCount() != 2 || exemplar.staffIndex() != 1 || exemplar.durationBeats() != .75
                            || exemplar.kind() != ScoreRestEvent.Kind.LITERAL || exemplar.measureIndex() == measure)
                        continue;
                    var sourceBar = measures.get(exemplar.measureIndex());
                    int sourceY = Math.round(exemplar.pageY() * height);
                    if (sourceBar.top() >= staff.bottom() / height || sourceBar.bottom() <= staff.top() / height
                            || sourceY < staff.top() || sourceY > staff.bottom() + .3f * gap) continue;
                    int left = Math.round(leadX + 1.35f * gap), right = Math.round(attackX - .85f * gap);
                    int top = Math.round(sourceY - 1.8f * gap), bottom = Math.round(sourceY + 1.5f * gap);
                    if (left >= right || right - left > 10 * gap || left < 0 || right >= width
                            || top < 0 || bottom >= height) continue;
                    int span = right - left + 1, depth = bottom - top + 1;
                    var crop = new byte[span * depth];
                    for (int row = 0; row < depth; row++)
                        System.arraycopy(labels, (row + top) * width + left, crop, row * span, span);
                    ScoreRestEvent recovered = null;
                    for (var body : ComponentExtraction.findComponents(crop, span, depth, OmrMeasurePostProcessor.STEM_OR_REST)) {
                        int bodyWidth = body.maxX() - body.minX() + 1, bodyHeight = body.maxY() - body.minY() + 1;
                        if (bodyWidth < .65f * gap || bodyWidth > 1.18f * gap
                                || bodyHeight < 1.45f * gap || bodyHeight > 1.98f * gap
                                || body.minX() == 0 || body.maxX() == span - 1
                                || body.minY() == 0 || body.maxY() == depth - 1) continue;
                        float x = left + (body.minX() + body.maxX()) * .5f;
                        float y = top + (body.minY() + body.maxY()) * .5f;
                        if (!provedDetachedBassRestDot(symbols, labels, prepared, original, width, gap,
                                x, y, body.maxX() + left, attackX)) continue;
                        if (--trials < 0) return repaired == null ? rests : repaired;
                        if (!repeatedRestContour(labels, prepared, original, width, height, Math.round(x),
                                Math.round(y), restGlyphX(exemplar, sourceBar, width), sourceY, gap, 1.3f, .82f))
                            continue;
                        if (recovered != null) { recovered = null; break; }
                        float position = ((x / width) - bar.left()) / (bar.right() - bar.left());
                        recovered = new ScoreRestEvent(measure, position, y / height, (float) bodyHeight / height,
                                1, 2, .75);
                    }
                    if (recovered != null) {
                        if (repaired == null) repaired = new ArrayList<>(rests);
                        repaired.add(recovered);
                        break;
                    }
                }
            }
        }
        return repaired == null ? rests : repaired;
    }

    private static float firstDownstemBassSixteenthDyad(List<ScoreNoteEvent> notes, int measure) {
        float first = Float.POSITIVE_INFINITY;
        for (var a : notes) {
            if (!downstemBassSixteenth(a, measure) || a.positionInMeasure() >= first) continue;
            for (var b : notes)
                if (downstemBassSixteenth(b, measure) && a.staffStep() != b.staffStep()
                        && Math.abs(a.positionInMeasure() - b.positionInMeasure()) < .012f) {
                    first = a.positionInMeasure();
                    break;
                }
        }
        return first;
    }

    private static boolean downstemBassSixteenth(ScoreNoteEvent note, int measure) {
        return note.measureIndex() == measure && note.staffCount() == 2 && note.staffIndex() == 1
                && note.kind() == ScoreNoteEvent.Kind.PITCHED && note.stemDirection() < 0
                && note.beamCount() == 2 && note.augmentationDots() == 0 && note.tupletDivisor() == 1
                && note.visualSize() == ScoreNoteEvent.VisualSize.FULL;
    }

    private static boolean provedDetachedBassRestDot(List<Component> symbols, byte[] labels, byte[] prepared,
            byte[] original, int width, float gap, float x, float y, int bodyRight, int attackX) {
        boolean found = false;
        for (var dot : symbols) {
            int dx = dot.maxX() - dot.minX() + 1, dy = dot.maxY() - dot.minY() + 1;
            if (dot.minX() - bodyRight < .3f * gap || dot.centerX() - x > 1.85f * gap
                    || dot.maxX() > attackX - .65f * gap || y - dot.centerY() < .3f * gap || y - dot.centerY() > .9f * gap
                    || dx < .24f * gap || dy < .24f * gap || dx > .6f * gap || dy > .6f * gap
                    || dot.area() < dx * dy * .52f) continue;
            int owned = 0;
            for (int row = dot.minY(); row <= dot.maxY(); row++) {
                for (int col = dot.minX(); col <= dot.maxX(); col++) {
                    int i = row * width + col;
                    if (labels[i] == OmrMeasurePostProcessor.SYMBOL
                            && (prepared[i] & 255) < 157 && (original[i] & 255) < 157) owned++;
                }
            }
            if (owned < .66f * dot.area()) continue;
            if (found) return false;
            found = true;
        }
        return found;
    }

    /** Only propose the missing opening when both rests can be read independently on this system. */
    private static List<ScoreRestEvent> missingBassRestPair(List<ScoreNoteEvent> notes, List<Component> heads,
            List<ScoreRestEvent> rests, List<MeasureRegion> measures, List<SixteenthRestDetector.Staff> staffs,
            List<Component> symbols, int measure, float gap, byte[] labels, byte[] prepared, byte[] original,
            int width, int height) {
        float first = Float.POSITIVE_INFINITY;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() == measure && n.staffIndex() == 0 && n.stemDirection() > 0
                    && n.beamCount() == 1 && n.augmentationDots() == 1)
                first = Math.min(first, heads.get(i).centerX());
        }
        var bar = measures.get(measure);
        if (!Float.isFinite(first) || first > width * (bar.left() + .35f * (bar.right() - bar.left())))
            return List.of();
        int trials = 8;
        for (var staff : staffs) {
            if (staff.index() != 1 || staff.count() != 2 || staff.top() < bar.top() * height
                    || staff.bottom() > bar.bottom() * height + gap || Math.abs(staff.gap() - gap) > .15f * gap)
                continue;
            var body = terminalQuarterRestBody(labels, prepared, width, height, staff,
                    Math.max(Math.round(bar.left() * width), Math.round(first - 1.55f * gap)),
                    Math.round(first + 1.15f * gap));
            if (body == null || Math.abs(body.centerX() - first) > .75f * gap
                    || body.maxY() - body.minY() < 2.45f * gap || body.maxY() - body.minY() > 3.5f * gap
                    || body.maxX() - body.minX() > 1.4f * gap) continue;
            boolean matched = false;
            var candidates = new ArrayList<ScoreRestEvent>();
            for (var r : rests) {
                if (r.staffIndex() != 1 || r.staffCount() != 2 || r.kind() != ScoreRestEvent.Kind.LITERAL
                        || r.measureIndex() == measure || r.pageY() * height < staff.top() - gap
                        || r.pageY() * height > staff.bottom() + gap) continue;
                if (r.durationBeats() == .75) candidates.add(r);
                if (!matched && r.durationBeats() == 1 && trials-- > 0)
                    matched = repeatedRestContour(labels, prepared, original, width, height,
                            Math.round(body.centerX()), Math.round(body.centerY()),
                            restGlyphX(r, measures.get(r.measureIndex()), width), Math.round(r.pageY() * height),
                            gap, 1.83f, .89f);
            }
            if (!matched || candidates.isEmpty()) continue;
            var quarter = new ScoreRestEvent(measure, (body.centerX() / width - bar.left()) / (bar.right() - bar.left()),
                    body.centerY() / height, (body.maxY() - body.minY() + 1f) / height, 1, 2, 1);
            candidates.add(quarter);
            var result = restoreRepeatedDottedBassRests(candidates, notes, measures, staffs, symbols,
                    labels, prepared, original, width, height);
            if (result.size() == candidates.size() + 1) return List.of(quarter, result.get(candidates.size()));
        }
        return List.of();
    }

    /** Two small lobes of the same terminal rest can be labelled as a chord above the shared beam. */
    private static void recoverSplitQuarterRest(List<ScoreNoteEvent> notes, List<Component> heads,
            List<ScoreRestEvent> rests, List<MeasureRegion> measures, CrossStaffBeamDetector.AlignedBassTail tail,
            byte[] labels, byte[] prepared, byte[] original, int width, int height) {
        int measure = tail.measure();
        if (rests.stream().anyMatch(r -> r.measureIndex() == measure && r.staffIndex() == 0)) return;
        float gap = tail.first().gap();
        int first = -1, second = -1;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() != measure || n.staffIndex() != 0 || heads.get(i).centerX() < tail.first().x()) continue;
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.beamCount() != 1 || n.augmentationDots() != 0
                    || n.stemDirection() < 0 || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || n.articulations() != 0 || n.tupletDivisor() != 1 || n.tiedFromPrevious()
                    || n.boundaryTies() != 0 || n.crossStaffBeam() || n.visualSize() != ScoreNoteEvent.VisualSize.FULL)
                return;
            if (first < 0) first = i;
            else if (second < 0) second = i;
            else return;
        }
        if (second < 0) return;
        var a = heads.get(first);
        var b = heads.get(second);
        float x = (a.centerX() + b.centerX()) * .5f, y = (a.centerY() + b.centerY()) * .5f;
        if (Math.abs(a.centerX() - b.centerX()) > gap * .38f || Math.abs(a.centerY() - b.centerY()) < .8f * gap
                || Math.abs(a.centerY() - b.centerY()) > 1.4f * gap || tail.last().x() - x < gap
                || Math.abs(notes.get(first).staffStep() - notes.get(second).staffStep()) != 2) return;
        int trials = 6;
        for (var r : rests) {
            if (r.staffIndex() != 0 || r.staffCount() != 2 || r.kind() != ScoreRestEvent.Kind.LITERAL
                    || r.durationBeats() != 1 || r.pageHeight() * height < gap * 2.5f
                    || r.pageHeight() * height > gap * 3.5f || Math.abs(r.pageY() * height - y) > gap) continue;
            if (--trials < 0) return;
            if (!repeatedRestContour(labels, prepared, original, width, height, Math.round(x), Math.round(y),
                    restGlyphX(r, measures.get(r.measureIndex()), width), Math.round(r.pageY() * height),
                    gap, 1.83f, .85f, true)) continue;
            var bar = measures.get(measure);
            notes.remove(second);
            heads.remove(second);
            notes.remove(first);
            heads.remove(first);
            rests.add(new ScoreRestEvent(measure, (x / width - bar.left()) / (bar.right() - bar.left()),
                    y / height, r.pageHeight(), 0, 2, 1));
            CrossStaffBeamDetector.closeDottedTrebleDyads(notes, measure, gap / (width * (bar.right() - bar.left())));
            return;
        }
    }

    /** A complete printed bass voice can reject the detached classifier fragments that shift its attacks. */
    static void restoreClosedBassTailClock(List<ScoreNoteEvent> notes, List<Component> heads,
            List<ScoreRestEvent> rests, List<MeasureRegion> measures, List<SixteenthRestDetector.Staff> staffs,
            List<RecoveredBassTail> tails, List<Component> symbols, byte[] labels, byte[] prepared, byte[] original,
            int width, int height) {
        if (tails.isEmpty() || heads.size() != notes.size()) return;
        for (var tail : tails) {
            var optical = tail.optical();
            int measure = optical.measure();
            var bar = measures.get(measure);
            if (bar.cadenceQuarterBeats() != 0 && bar.cadenceQuarterBeats() != 3) continue;
            var lowerRests = rests.stream().filter(r -> r.measureIndex() == measure && r.staffIndex() == 1
                    && r.staffCount() == 2).sorted(Comparator.comparingDouble(ScoreRestEvent::positionInMeasure)).toList();
            boolean missing = lowerRests.isEmpty();
            if (missing) lowerRests = missingBassRestPair(notes, heads, rests, measures, staffs, symbols,
                    measure, optical.first().gap(), labels, prepared, original, width, height);
            if (lowerRests.size() == 1) {
                restoreRaisedOpeningBassChord(notes, heads, tail, lowerRests.get(0), bar,
                        prepared, original, width, height);
                continue;
            }
            if (lowerRests.size() != 2 || lowerRests.get(0).durationBeats() != 1
                    || lowerRests.get(1).durationBeats() != .75 || lowerRests.get(0).isFullMeasure()
                    || lowerRests.get(1).isFullMeasure()) continue;
            int quarterX = restGlyphX(lowerRests.get(0), bar, width);
            int dottedX = restGlyphX(lowerRests.get(1), bar, width);
            float gap = optical.first().gap();
            if (dottedX - quarterX < gap * 2 || optical.first().x() - dottedX < gap * 1.3f
                    || optical.first().x() - dottedX > gap * 4.5f
                    || bar.right() * width - optical.last().x() > gap * 3.0f) continue;
            List<Integer> owned = new ArrayList<>(6), aliases = new ArrayList<>(3);
            boolean conflict = false;
            for (int j = 0; j < notes.size(); j++) {
                var note = notes.get(j);
                if (note.measureIndex() != measure || note.staffIndex() != 1) continue;
                var head = heads.get(j);
                if (tail.ownedHeads().stream().anyMatch(h -> h == head)) {
                    owned.add(j);
                } else if (provedBassTailAlias(head, note, optical, staffs,
                        labels, prepared, original, width, height, quarterX, dottedX)) {
                    aliases.add(j);
                } else {
                    conflict = true;
                    break;
                }
            }
            if (conflict || owned.size() != 6 || aliases.isEmpty()) continue;
            if (missing) rests.addAll(lowerRests);
            float first = 1;
            for (int j : owned) first = Math.min(first, notes.get(j).positionInMeasure());
            float leading = (float) (lowerRests.get(0).durationBeats() + lowerRests.get(1).durationBeats());
            for (int j : owned) {
                var n = notes.get(j);
                if (Math.abs(n.positionInMeasure() - first) < .01f) notes.set(j, n.withLeadingRest(leading));
            }
            for (int i = aliases.size() - 1; i >= 0; i--) {
                int index = aliases.get(i);
                notes.remove(index);
                heads.remove(index);
            }
            recoverSplitQuarterRest(notes, heads, rests, measures, optical, labels, prepared, original, width, height);
        }
    }

    /** An opposite-stem opening chord can belong to the lower voice even when printed in treble. */
    private static void restoreRaisedOpeningBassChord(List<ScoreNoteEvent> notes, List<Component> heads,
            RecoveredBassTail tail, ScoreRestEvent rest, MeasureRegion bar, byte[] prepared, byte[] original,
            int width, int height) {
        var optical = tail.optical();
        int measure = optical.measure();
        int restX = restGlyphX(rest, bar, width);
        float gap = optical.first().gap();
        if (rest.durationBeats() != .75 || rest.kind() != ScoreRestEvent.Kind.LITERAL
                || optical.first().x() - restX < 1.55f * gap || optical.first().x() - restX > 4.4f * gap
                || bar.right() * width - optical.last().x() > gap * 3) return;
        var quarters = new ArrayList<Integer>(2);
        var uppers = new ArrayList<Integer>(2);
        ScoreNoteEvent bass = null;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() != measure || n.staffCount() != 2) continue;
            var head = heads.get(i);
            if (n.staffIndex() == 1) {
                if (tail.ownedHeads().stream().noneMatch(h -> h == head)) return;
                bass = n;
            } else if (n.positionInMeasure() < .24f && n.kind() == ScoreNoteEvent.Kind.PITCHED
                    && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                    && n.clefBottomDiatonic() == ScoreNoteEvent.CLEF_TREBLE
                    && n.tupletDivisor() == 1 && !n.tiedFromPrevious() && n.boundaryTies() == 0) {
                if (n.staffStep() >= -1 && n.staffStep() <= 3 && n.beamCount() == 0
                        && n.augmentationDots() == 0 && n.unbeamedDurationBeats() == 1
                        && n.stemDirection() <= 0) quarters.add(i);
                else if (n.staffStep() >= 5 && n.stemDirection() == 1
                        && n.beamCount() == 1 && n.augmentationDots() == 1) uppers.add(i);
                else return;
            }
        }
        if (bass == null || quarters.size() != 2 || uppers.size() != 2) return;
        // The shared downstem can be assigned to just one head. Verify its ink below.
        if (quarters.stream().noneMatch(i -> notes.get(i).stemDirection() == -1)) return;
        quarters.sort(Comparator.comparingDouble(i -> heads.get(i).centerY()));
        uppers.sort(Comparator.comparingDouble(i -> heads.get(i).centerY()));
        var a = heads.get(quarters.get(0));
        var b = heads.get(quarters.get(1));
        var c = heads.get(uppers.get(0));
        var d = heads.get(uppers.get(1));
        if (Math.abs(a.centerX() - b.centerX()) > gap * .34f || Math.abs(c.centerX() - d.centerX()) > gap * .34f
                || Math.abs(a.centerX() - c.centerX()) > gap * .34f || b.centerY() - a.centerY() < .75f * gap
                || b.centerY() - a.centerY() > 1.55f * gap || d.centerY() - c.centerY() < .75f * gap
                || d.centerY() - c.centerY() > 1.55f * gap || a.centerY() - d.centerY() < 1.65f * gap
                || restX - a.centerX() < 4.5f * gap || restX - a.centerX() > 8.6f * gap
                || !provedOppositeOpeningShafts(prepared, original, width, height, a, b, c, gap)) return;
        for (int i : quarters) {
            var n = notes.get(i);
            notes.set(i, n.withCrossedBassDyad(bass)
                    .withBeamDotsAndStem(0, 0, -1, 1).withFollowingRest((float) rest.durationBeats()));
        }
    }

    private static boolean provedOppositeOpeningShafts(byte[] prepared, byte[] original, int width, int height,
            Component higherQuarter, Component lowerQuarter, Component highestUpper, float gap) {
        int topX = Math.round(highestUpper.centerX()), topY = Math.round(highestUpper.centerY());
        int downX = Math.round(lowerQuarter.centerX()), downY = Math.round(lowerQuarter.centerY());
        int betweenY = Math.round((higherQuarter.centerY() + lowerQuarter.centerY()) * .5f);
        int nearest = Math.round(gap * .34f), farthest = Math.round(gap * .72f);
        int shortReach = Math.round(gap * .68f), longReach = Math.round(gap * 2.44f);
        int flank = Math.max(3, Math.round(gap * .28f));
        if (Math.min(topX, downX) - farthest - flank < 0 || Math.max(topX, downX) + farthest + flank >= width
                || topY - longReach < 0 || downY + longReach >= height) return false;
        return pairedOpeningShaft(prepared, original, width, topX + nearest, topX + farthest,
                        topY - longReach, topY - shortReach, flank, false, .82f)
                && pairedOpeningShaft(prepared, original, width, downX - farthest, downX - nearest,
                        downY + shortReach, downY + longReach, flank, true, .82f)
                && pairedOpeningShaft(prepared, original, width, downX - farthest, downX - nearest,
                        betweenY - 3, betweenY + 2, flank, true, .66f);
    }

    static boolean pairedOpeningShaft(byte[] prepared, byte[] original, int width,
            int left, int right, int top, int bottom, int flank, boolean faint, float requiredCoverage) {
        int length = bottom - top + 1;
        for (int x = left; x <= right; x++) {
            int rows = 0, currentGap = 0, longestGap = 0;
            for (int y = top; y <= bottom; y++) {
                int at = y * width + x;
                if (openingShaftShade(prepared, at, flank, faint ? 19 : 24)
                        && openingShaftShade(original, at, flank, faint ? 12 : 24)) {
                    rows++;
                    currentGap = 0;
                } else {
                    longestGap = Math.max(longestGap, ++currentGap);
                }
            }
            if (rows >= length * requiredCoverage && longestGap <= 4) return true;
        }
        return false;
    }

    private static boolean openingShaftShade(byte[] ink, int at, int flank, int contrast) {
        int core = ink[at] & 255;
        int paper = ((ink[at - flank] & 255) + (ink[at + flank] & 255)) / 2;
        return paper - core >= contrast && (core < 221 || (contrast == 19 && paper - core >= 26));
    }

    /** Recover the first independent eighth of two opposed bass pairs before a quarter rest. */
    static List<ScoreNoteEvent> restoreLeadingOpposedBassFlag(
            List<ScoreNoteEvent> notes, List<Component> heads, List<ScoreRestEvent> rests,
            byte[] labels, byte[] gray, byte[] raw, int width, int height) {
        if (notes.size() != heads.size() || !sameRaster(gray, raw) || gray == raw
                || gray.length != (long) width * height) return notes;
        var bass = new java.util.HashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.get(i);
            if (note.staffCount() == 2 && note.staffIndex() == 1)
                bass.computeIfAbsent(note.measureIndex(), key -> new ArrayList<>(4)).add(i);
        }
        List<ScoreNoteEvent> repaired = null;
        for (var rest : rests) {
            if (!closingQuarterOnStaff(rest, 1)) continue;
            var owners = bass.get(rest.measureIndex());
            if (owners == null || owners.size() != 4) continue;
            int leading = -1, answering = -1;
            for (int index : owners) {
                var note = notes.get(index);
                if (note.stemDirection() != -1 || !plainOpposedFlagHead(note)) continue;
                if (note.beamCount() == 0 && note.unbeamedDurationBeats() == 1
                        && note.positionInMeasure() < .20f) leading = index;
                if (note.beamCount() == 1 && note.positionInMeasure() > .25f
                        && note.positionInMeasure() < rest.positionInMeasure() - .10f) answering = index;
            }
            if (leading < 0 || answering < 0) continue;
            var first = heads.get(leading);
            var second = heads.get(answering);
            var firstLead = bassOppositeHead(notes, heads, owners, leading);
            var secondLead = bassOppositeHead(notes, heads, owners, answering);
            if (firstLead == null || secondLead == null) continue;
            float gap = rest.pageHeight() * height / 2.8f;
            if (gap < 13 || gap > 26 || second.centerX() - first.centerX() < gap * 3
                    || second.centerX() - first.centerX() > gap * 8
                    || Math.abs(firstLead.centerX() - first.centerX()) > gap * .20f
                    || Math.abs(secondLead.centerX() - second.centerX()) > gap * .20f
                    || first.centerY() - firstLead.centerY() < gap * .70f
                    || first.centerY() - firstLead.centerY() > gap * 1.33f
                    || second.centerY() - secondLead.centerY() < gap * .70f
                    || second.centerY() - secondLead.centerY() > gap * 1.33f) continue;
            if (!DownFlagBranchOwnership.provesPairedTracedDownFlag(gray, raw, width, height,
                        new NoteSlideDetector.Head(first.centerX(), first.centerY(), gap, 1, rest.measureIndex()))
                    || !DownFlagBranchOwnership.provesPairedTracedDownFlag(gray, raw, width, height,
                        new NoteSlideDetector.Head(second.centerX(), second.centerY(), gap, 1, rest.measureIndex()))
                    || BassClefHeaders.rawDetachedFlags(gray, labels, width, height, first, gap) != 1
                    || BassClefHeaders.rawDetachedFlags(raw, labels, width, height, first, gap) != 1) continue;
            if (repaired == null) repaired = new ArrayList<>(notes);
            repaired.set(leading, notes.get(leading).withBeamAndStem(1, -1, 0));
        }
        return repaired == null ? notes : repaired;
    }

    private static Component bassOppositeHead(List<ScoreNoteEvent> notes, List<Component> heads,
            List<Integer> owners, int index) {
        var target = notes.get(index);
        for (int peer : owners) {
            var note = notes.get(peer);
            if (note.stemDirection() == 1 && note.beamCount() == 1 && plainOpposedFlagHead(note)
                    && note.staffStep() == target.staffStep() + 2
                    && Math.abs(note.positionInMeasure() - target.positionInMeasure()) <= .02f)
                return heads.get(peer);
        }
        return null;
    }

    private static boolean plainOpposedFlagHead(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && note.augmentationDots() == 0 && note.leadingRestBeats() == 0
                && (note.articulations() & NoteOrnament.GRACE) == 0;
    }

    /** Opposed shafts can place two printed bass quarter chords entirely beside the treble staff. */
    /** Recover unflagged bass quarters whose distant shared stem or nearby slur looks like a flag. */
    static List<ScoreNoteEvent> restoreBareBassQuarterValues(List<ScoreNoteEvent> notes, List<MeasureRegion> measures,
            byte[] gray, byte[] raw, int width, int height) {
        if (gray == raw || !sameRaster(gray, raw) || gray.length != (long) width * height) return notes;
        List<ScoreNoteEvent> result = null;
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.get(i);
            int measure = note.measureIndex();
            if (measure < 0 || measure >= measures.size() || note.staffIndex() != 1 || note.staffCount() != 2
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || note.clefBottomDiatonic() != ScoreNoteEvent.CLEF_BASS || note.stemDirection() != 1
                    || note.beamCount() != 1 || note.augmentationDots() > 1 || note.tupletDivisor() != 1
                    || note.crossStaffBeam() || note.leadingRestBeats() != 0 || note.followingRestBeats() != 0
                    || NoteOrnament.tremoloBeams(note.articulations()) != 0
                    || (note.articulations() & NoteOrnament.GRACE) != 0) continue;
            var bar = measures.get(measure);
            float gap = (bar.bottom() - bar.top()) * height / 18f;
            if (!(gap >= 12 && gap <= 25)) continue;
            float x = bassValueX(note, bar, width), y = note.pageY() * height;
            if (!FilledSparseBeamHead.completeInterior(gray, width, height, x, y, gap)
                    || !FilledSparseBeamHead.completeInterior(raw, width, height, x, y, gap)) continue;
            boolean bare = note.augmentationDots() == 1
                    ? dottedBassPulse(notes, note, gray, raw, width, height, x, y, gap)
                    : note.positionInMeasure() <= .20f && note.staffStep() < 0
                    ? bareBassOctave(notes, note, bar, gray, raw, width, height, x, y, gap)
                    : bareOpposedBassQuarter(notes, note, bar, gray, raw, width, height, x, y, gap);
            if (!bare) continue;
            if (result == null) result = new ArrayList<>(notes);
            result.set(i, note.withBeamAndStem(0, 1, 1));
        }
        return result == null ? notes : result;
    }

    /** Opposed dotted pulses can carry a slur into a bare upstem. A real flag
     * extends to the right, even when a curve meets the stem from the left. */
    static boolean dottedBassPulse(List<ScoreNoteEvent> notes, ScoreNoteEvent target,
            byte[] gray, byte[] raw, int width, int height, float x, float y, float gap) {
        ScoreNoteEvent other = null, first = null, last = null;
        for (var n : notes) {
            if (n == target || n.measureIndex() != target.measureIndex()
                    || n.staffIndex() != target.staffIndex()) continue;
            if (n.augmentationDots() != 1 || n.beamCount() != 0 || n.tupletDivisor() != 1
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam()
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || (n.articulations() & NoteOrnament.GRACE) != 0) return false;
            float dx = Math.abs(n.positionInMeasure() - target.positionInMeasure());
            if (n.stemDirection() == 1 && other == null && n.unbeamedDurationBeats() == 1
                    && dx >= .32f && dx <= .62f) other = n;
            else if (n.stemDirection() != -1) return false;
            else if (n.positionInMeasure() <= .2f && first == null) first = n;
            else if (n.positionInMeasure() > .2f && last == null) last = n;
            else return false;
        }
        if (first == null || other == null || x < gap || x + 2 * gap >= width
                || y < 4 * gap || y >= height) return false;
        float earlier = Math.min(target.positionInMeasure(), other.positionInMeasure());
        float later = Math.max(target.positionInMeasure(), other.positionInMeasure());
        if (Math.abs(first.positionInMeasure() - earlier) > .025f) return false;
        if (last == null) {
            if (first.unbeamedDurationBeats() != 2) return false;
        } else if (first.unbeamedDurationBeats() != 1 || last.unbeamedDurationBeats() != 1
                || Math.abs(last.positionInMeasure() - later) > .025f) return false;
        for (int axis = Math.round(x + .4f * gap); axis <= x + .78f * gap; axis++)
            if (unflaggedRightEdge(gray, width, axis, y, gap)
                    && unflaggedRightEdge(raw, width, axis, y, gap)) return true;
        return false;
    }

    private static boolean unflaggedRightEdge(byte[] pixels, int width, int axis, float head, float gap) {
        if (!ShadedLedgerRule.shaftBetween(pixels, width, axis, head - 3 * gap,
                head - .62f * gap, gap, .78f)) return false;
        int reach = Math.round(.55f * gap);
        int run = 0;
        for (int y = Math.round(head - 3.85f * gap); y <= head - .75f * gap; y++) {
            int i = y * width + axis;
            int right = Math.min(pixels[i + reach] & 255, pixels[i + reach - 1] & 255);
            if ((pixels[i - reach] & 255) - right > 48) {
                if (++run >= gap * .2f) return false;
            } else run = 0;
        }
        return true;
    }

    private static boolean bareBassOctave(List<ScoreNoteEvent> notes, ScoreNoteEvent low, MeasureRegion bar,
            byte[] gray, byte[] raw, int width, int height, float x, float y, float gap) {
        ScoreNoteEvent upper = null;
        for (var peer : notes) {
            if (peer.measureIndex() != low.measureIndex() || !literalBassValue(peer, 1)
                    || peer.staffStep() - low.staffStep() != 7 || peer.stemDirection() != 1
                    || Math.abs(bassValueX(peer, bar, width) - x) > gap * .22f) continue;
            if (upper != null) return false;
            upper = peer;
        }
        if (upper == null) return false;
        float highY = upper.pageY() * height, highX = bassValueX(upper, bar, width);
        if (y - highY < gap * 3.23f || y - highY > gap * 3.79f
                || !FilledSparseBeamHead.completeInterior(gray, width, height, highX, highY, gap)
                || !FilledSparseBeamHead.completeInterior(raw, width, height, highX, highY, gap)) return false;
        int from = Math.round(highX + gap * .29f), to = Math.round(highX + gap * .61f);
        for (int xStem = from; xStem <= to; xStem++)
            if (pairedFreeBassUpstem(gray, raw, width, height, xStem, highY, gap)
                    && ShadedLedgerRule.shaftBetween(gray, width, xStem, highY + .58f * gap, y - .60f * gap, gap, .58f)
                    && ShadedLedgerRule.shaftBetween(raw, width, xStem, highY + .58f * gap, y - .60f * gap, gap, .58f))
                return true;
        return false;
    }

    private static boolean bareOpposedBassQuarter(List<ScoreNoteEvent> notes, ScoreNoteEvent quarter, MeasureRegion bar,
            byte[] gray, byte[] raw, int width, int height, float x, float y, float gap) {
        if (quarter.positionInMeasure() < .23f || quarter.positionInMeasure() > .58f) return false;
        ScoreNoteEvent alias = null, lower = null;
        for (var note : notes) {
            if (note.measureIndex() != quarter.measureIndex() || !literalBassValue(note, 2)) continue;
            float dx = bassValueX(note, bar, width) - x;
            if (note.staffStep() == quarter.staffStep() && note.stemDirection() <= 0
                    && Math.abs(dx) <= gap * .12f && Math.abs(note.pageY() * height - y) <= gap * .12f) {
                if (alias != null) return false;
                alias = note;
            } else if (note.staffStep() == quarter.staffStep() - 2 && note.stemDirection() == -1
                    && dx >= gap * .45f && dx <= gap * .95f) {
                if (lower != null) return false;
                lower = note;
            }
        }
        if (alias == null || lower == null) return false;
        float lx = bassValueX(lower, bar, width), ly = lower.pageY() * height;
        if (ly - y < gap * .85f || ly - y > gap * 1.27f
                || !PrintedCadenceDurations.hollowPocket(gray, width, height, lx, ly, gap)
                || !PrintedCadenceDurations.hollowPocket(raw, width, height, lx, ly, gap)
                || !PrintedCadenceDurations.hollowPocket(gray, width, height, lx, y, gap)
                || !PrintedCadenceDurations.hollowPocket(raw, width, height, lx, y, gap)) return false;
        int from = Math.round(x), to = Math.round(x + gap * .36f);
        for (int axis = from; axis <= to; axis++)
            if (pairedFreeBassUpstem(gray, raw, width, height, axis, y, gap)
                    && ShadedLedgerRule.shaftBetween(gray, width, axis + Math.round(gap * .16f),
                            ly + gap * .48f, ly + gap * 2.45f, gap, .50f)
                    && ShadedLedgerRule.shaftBetween(raw, width, axis + Math.round(gap * .16f),
                            ly + gap * .48f, ly + gap * 2.45f, gap, .50f))
                return true;
        return false;
    }

    static boolean pairedFreeBassUpstem(byte[] gray, byte[] raw, int width, int height, int x, float head, float gap) {
        if (x < 2 * gap || x + 2 * gap >= width || head < 4 * gap || head >= height || gray == raw
                || !sameRaster(gray, raw) || gray.length != (long) width * height) return false;
        int a = freeBassUpstemTip(gray, width, x, head, gap);
        int b = freeBassUpstemTip(raw, width, x, head, gap);
        return a >= 0 && b >= 0 && Math.abs(a - b) <= gap * .22f;
    }

    private static int freeBassUpstemTip(byte[] ink, int width, int x, float head, float gap) {
        int start = Math.round(head - 3.36f * gap), finish = Math.round(head - 2.10f * gap);
        int flank = Math.round(gap * .32f), reach = Math.round(gap * .85f);
        int room = Math.round(gap * .49f), tip = -1;
        for (int row = start; row <= finish; row++) {
            int at = row * width + x;
            int shade = Math.min(ink[at] & 255, Math.min(ink[at - 1] & 255, ink[at + 1] & 255));
            if (shade <= Math.min(ink[at - flank] & 255, ink[at + flank] & 255) - 23) {
                tip = row;
                break;
            }
        }
        if (tip < 0 || !ShadedLedgerRule.shaftBetween(ink, width, x, tip, head - .62f * gap, gap, .53f))
            return -1;
        int narrow = 0;
        for (int row = tip; row <= tip + room; row++) {
            int at = row * width + x, dark = 0;
            int reference = Math.max(ink[at - reach] & 255, ink[at + reach] & 255);
            for (int dx = flank; dx <= reach; dx++) {
                if ((ink[at - dx] & 255) < reference - 28) dark++;
                if ((ink[at + dx] & 255) < reference - 28) dark++;
            }
            if (dark <= 1) narrow++;
        }
        return narrow >= (room + 1) * .78f ? tip : -1;
    }

    /** Keep a stem-neutral hollow head on the downstem of its already recognized half-note partner. */
    static List<ScoreNoteEvent> restoreSharedBassHalfValue(List<ScoreNoteEvent> notes,
            List<MeasureRegion> measures, byte[] prepared, byte[] original, int width, int height) {
        if (prepared == original || !sameRaster(prepared, original)
                || prepared.length != (long) width * height) return notes;
        List<ScoreNoteEvent> result = null;
        for (int index = 0; index < notes.size(); index++) {
            var upper = notes.get(index);
            int measure = upper.measureIndex();
            if (measure < 0 || measure >= measures.size() || !literalBassValue(upper, 4)
                    || upper.stemDirection() != 0 || upper.staffStep() < 9) continue;
            var bar = measures.get(measure);
            float gap = (bar.bottom() - bar.top()) * height / 18f;
            if (!(gap >= 12 && gap <= 25)) continue;
            float ux = bassValueX(upper, bar, width), uy = upper.pageY() * height;
            ScoreNoteEvent lower = null, opposed = null;
            boolean ambiguous = false;
            for (var neighbor : notes) {
                if (neighbor.measureIndex() != measure || neighbor.staffIndex() != 1) continue;
                float x = bassValueX(neighbor, bar, width), y = neighbor.pageY() * height;
                if (neighbor.staffStep() == upper.staffStep() - 2 && literalBassValue(neighbor, 2)
                        && neighbor.stemDirection() == -1 && Math.abs(ux - x) <= gap * .24f
                        && y - uy >= gap * .94f && y - uy <= gap * 1.48f) {
                    if (lower != null) ambiguous = true;
                    lower = neighbor;
                }
                if (neighbor.staffStep() == upper.staffStep() && literalBassValue(neighbor, 1)
                        && neighbor.stemDirection() == 1 && ux - x >= gap * 1.05f
                        && ux - x <= gap * 1.57f && Math.abs(y - uy) <= gap * .34f) {
                    if (opposed != null) ambiguous = true;
                    opposed = neighbor;
                }
            }
            if (ambiguous || lower == null || opposed == null) continue;
            float lx = bassValueX(lower, bar, width), ly = lower.pageY() * height;
            float qx = bassValueX(opposed, bar, width), qy = opposed.pageY() * height;
            if (!pairedHalfChordShaft(prepared, original, width, height, ux, uy, lx, ly, qx, qy, gap)) continue;
            if (result == null) result = new ArrayList<>(notes);
            result.set(index, upper.withBeamAndStem(0, -1, 2));
        }
        return result == null ? notes : result;
    }

    private static boolean literalBassValue(ScoreNoteEvent note, float beats) {
        return note.staffIndex() == 1 && note.staffCount() == 2
                && note.clefBottomDiatonic() == ScoreNoteEvent.CLEF_BASS
                && note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !note.crossStaffBeam() && note.unbeamedDurationBeats() == beats
                && note.beamCount() == 0 && note.augmentationDots() == 0 && note.tupletDivisor() == 1
                && note.leadingRestBeats() == 0 && note.followingRestBeats() == 0
                && NoteOrnament.tremoloBeams(note.articulations()) == 0
                && (note.articulations() & NoteOrnament.GRACE) == 0;
    }

    private static float bassValueX(ScoreNoteEvent note, MeasureRegion bar, int width) {
        return (bar.left() + (bar.right() - bar.left()) * note.positionInMeasure()) * width;
    }

    private static boolean pairedHalfChordShaft(byte[] gray, byte[] raw, int width, int height,
            float ux, float uy, float lx, float ly, float qx, float qy, float gap) {
        if (qx < 2 * gap || ux + 2 * gap >= width || qy < 3 * gap || ly + 4.2f * gap >= height
                || !PrintedCadenceDurations.hollowPocket(gray, width, height, ux, uy, gap)
                || !PrintedCadenceDurations.hollowPocket(raw, width, height, ux, uy, gap)
                || !PrintedCadenceDurations.hollowPocket(raw, width, height, lx, ly, gap)
                || !PrintedCadenceDurations.hollowPocket(gray, width, height, lx, ly, gap)
                        && !halfValueClearCenter(gray, width, lx, ly, gap)
                || !FilledSparseBeamHead.completeInterior(gray, width, height, qx, qy, gap)
                || !FilledSparseBeamHead.completeInterior(raw, width, height, qx, qy, gap)) return false;
        var top = PairedTremoloInk.stem(gray, width, height, ux, uy, gap, -1, 195);
        var bottom = PairedTremoloInk.stem(gray, width, height, lx, ly, gap, -1, 195);
        var rawTop = PairedTremoloInk.stem(raw, width, height, ux, uy, gap, -1, 195);
        var rawBottom = PairedTremoloInk.stem(raw, width, height, lx, ly, gap, -1, 195);
        if (!sameHalfChordShaft(top, bottom, gap) || !sameHalfChordShaft(rawTop, rawBottom, gap)
                || !sameHalfChordShaft(bottom, rawBottom, gap) || lx - bottom.x() < gap * .36f
                || lx - bottom.x() > gap * .72f || bottom.endY() - ly < gap * 2.75f
                || bottom.endY() - ly > gap * 3.9f) return false;
        int from = Math.round(qx + gap * .34f), to = Math.round(qx + gap * .68f);
        for (int x = from; x <= to; x++)
            if (ShadedLedgerRule.shaftBetween(gray, width, x, qy - 2.45f * gap, qy - .60f * gap, gap, .48f)
                    && ShadedLedgerRule.shaftBetween(raw, width, x, qy - 2.45f * gap, qy - .60f * gap, gap, .48f))
                return true;
        return false;
    }

    static boolean sameHalfChordShaft(PairedTremoloInk.Stem a, PairedTremoloInk.Stem b, float gap) {
        return a != null && b != null && Math.abs(a.x() - b.x()) <= gap * .20f
                && Math.abs(a.endY() - b.endY()) <= gap * .24f;
    }

    /** A rule can open a pocket while the two walls still enclose the center across several rows. */
    private static boolean halfValueClearCenter(byte[] ink, int width, float x, float y, float gap) {
        int center = Math.round(x), middle = Math.round(y), half = Math.round(gap * .23f);
        int near = Math.round(gap * .23f), far = Math.round(gap * .62f);
        int rows = 0;
        for (int row = middle - half; row <= middle + half; row++) {
            int at = row * width + center, left = 255, right = 255;
            for (int dx = near; dx <= far; dx++) {
                left = Math.min(left, ink[at - dx] & 255);
                right = Math.min(right, ink[at + dx] & 255);
            }
            int inside = Math.min(ink[at] & 255, Math.min(ink[at - 1] & 255, ink[at + 1] & 255));
            if (inside >= 177 && inside - Math.max(left, right) >= 35) rows++;
        }
        return rows >= gap * .24f;
    }

    static List<ScoreNoteEvent> restoreOpposedBassQuarterChords(
            List<ScoreNoteEvent> notes, List<Component> heads, List<Component> physicalHeads,
            List<ScoreRestEvent> rests, List<MeasureRegion> bars,
            byte[] prepared, byte[] original, int width, int height) {
        if (notes.size() != heads.size() || original == prepared || !sameRaster(prepared, original)) return notes;
        List<ScoreNoteEvent> repaired = null;
        for (int measure = 0; measure < bars.size(); measure++) {
            int index = measure;
            var closing = rests.stream().filter(rest -> rest.measureIndex() == index).toList();
            if (closing.size() != 2) continue;
            var upper = closing.get(0);
            var lower = closing.get(1);
            if (upper.staffIndex() == 1) {
                var swap = upper;
                upper = lower;
                lower = swap;
            }
            if (!closingQuarterOnStaff(upper, 0) || !closingQuarterOnStaff(lower, 1)) continue;
            var bar = bars.get(measure);
            int restX = restGlyphX(lower, bar, width);
            float gap = (upper.pageHeight() + lower.pageHeight()) * height / 6f;
            if (gap < 12 || gap > 25 || Math.abs(restGlyphX(upper, bar, width) - restX) > gap * .35f)
                continue;
            var left = new ArrayList<Integer>(5);
            var right = new ArrayList<Integer>(5);
            float split = (lower.positionInMeasure() + .05f) * .5f;
            boolean eligible = true;
            for (int i = 0; i < notes.size(); i++) {
                var note = notes.get(i);
                if (note.measureIndex() != measure) continue;
                if (note.staffCount() != 2 || note.staffIndex() != 0
                        || note.kind() != ScoreNoteEvent.Kind.PITCHED
                        || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || note.clefBottomDiatonic() != ScoreNoteEvent.CLEF_TREBLE
                        || note.tupletDivisor() != 1 || note.boundaryTies() != 0 || note.tiedFromPrevious()
                        || note.positionInMeasure() >= lower.positionInMeasure()) {
                    eligible = false;
                    break;
                }
                (note.positionInMeasure() < split ? left : right).add(i);
            }
            if (!eligible || !notes.stream().anyMatch(n -> n.staffIndex() == 1
                    && n.clefBottomDiatonic() == ScoreNoteEvent.CLEF_BASS
                    && Math.abs(n.measureIndex() - index) == 1)) continue;
            var a = opposedQuarterChordOwners(notes, heads, physicalHeads, left, gap, prepared, original, width, height);
            var b = opposedQuarterChordOwners(notes, heads, physicalHeads, right, gap, prepared, original, width, height);
            if (a.isEmpty() || b.isEmpty() || a.size() + b.size() < 3) continue;
            float firstX = heads.get(a.get(0)).centerX(), secondX = heads.get(b.get(0)).centerX();
            if (secondX - firstX < gap * 2.3f || secondX - firstX > gap * 6
                    || restX - secondX < gap * 2.2f || restX - secondX > gap * 5.8f) continue;
            if (repaired == null) repaired = new ArrayList<>(notes);
            for (int i : right.subList(0, 3)) repaired.set(i, notes.get(i).withFollowingRest(1));
            for (var chord : List.of(left, right)) {
                int top = chord.get(0), middle = chord.get(1), bottom = chord.get(2);
                var n = repaired.get(top);
                if (n.staffStep() == 10 && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
                    var h = heads.get(top);
                    // Both lower heads must independently place the top in the space, not on the ledger.
                    float fromMiddle = notes.get(middle).staffStep() + 2 * (heads.get(middle).centerY() - h.centerY()) / gap;
                    float fromBottom = notes.get(bottom).staffStep() + 2 * (heads.get(bottom).centerY() - h.centerY()) / gap;
                    if (Math.abs(fromMiddle - 9) < .46f && Math.abs(fromBottom - 9) < .46f
                            && clearLedgerShoulder(prepared, width, height, h.centerX(), h.centerY(), gap)
                            && clearLedgerShoulder(original, width, height, h.centerX(), h.centerY(), gap))
                        repaired.set(top, n.withStaffStep(9));
                }
            }
            for (int i : a) repaired.set(i, notes.get(i).withCrossedBassQuarter()
                    .withBeamDotsAndStem(0, 0, -1, 1).withFollowingRest(0));
            for (int i : b) repaired.set(i, notes.get(i).withCrossedBassQuarter()
                    .withBeamDotsAndStem(0, 0, -1, 1).withFollowingRest(1));
        }
        return repaired == null ? notes : repaired;
    }

    // The first space above a treble staff has no ledger extending left of the filled head.
    static boolean clearLedgerShoulder(byte[] ink, int width, int height, float x, float y, float gap) {
        int left = Math.round(x - 1.08f * gap), right = Math.round(x - .7f * gap);
        int top = Math.round(y - .52f * gap), bottom = Math.round(y + .36f * gap);
        if (left < 0 || right >= width || top < 0 || bottom >= height) return false;
        for (int row = top; row <= bottom; row++) {
            int dark = 0;
            for (int col = left; col <= right; col++)
                if ((ink[row * width + col] & 255) < 180) dark++;
            if (dark * 3 >= right - left + 1) return false;
        }
        return true;
    }

    private static boolean closingQuarterOnStaff(ScoreRestEvent rest, int staff) {
        return rest.staffCount() == 2 && rest.staffIndex() == staff
                && rest.kind() == ScoreRestEvent.Kind.LITERAL
                && rest.durationBeats() == 1 && rest.positionInMeasure() >= .65f;
    }

    private static List<Integer> opposedQuarterChordOwners(List<ScoreNoteEvent> notes, List<Component> heads,
            List<Component> physical, List<Integer> group, float gap,
            byte[] prepared, byte[] original, int width, int height) {
        if (group.size() < 4 || group.size() > 5) return List.of();
        group.sort(Comparator.comparingDouble(i -> heads.get(i).centerY()));
        var top = heads.get(group.get(0));
        for (int i : group)
            if (Math.abs(heads.get(i).centerX() - top.centerX()) > gap * .43f) return List.of();
        for (int i = 0; i < 3; i++) {
            var n = notes.get(group.get(i));
            if (n.staffStep() < 4 || n.beamCount() != 0 || n.augmentationDots() != 0
                    || n.unbeamedDurationBeats() != 1 || n.stemDirection() != 1) return List.of();
        }
        int qIndex = group.get(3);
        var q = notes.get(qIndex);
        var high = heads.get(qIndex);
        if (q.staffStep() < 0 || q.staffStep() > 3 || q.stemDirection() > 0
                || q.augmentationDots() != 0 || q.beamCount() > 2
                || q.beamCount() == 2 && (q.stemDirection() != 0 || group.size() != 5)
                || q.beamCount() == 0 && q.unbeamedDurationBeats() != 1) return List.of();
        boolean recognizedLow = group.size() == 5;
        if (recognizedLow && notes.get(group.get(4)).staffStep() > -2) return List.of();
        var low = recognizedLow ? heads.get(group.get(4)) : physical.stream()
                .filter(h -> Math.abs(h.centerX() - high.centerX()) <= gap * .36f
                        && h.centerY() - high.centerY() >= gap * 2.35f && h.centerY() - high.centerY() <= gap * 3.35f)
                .min(Comparator.comparingDouble(h -> Math.abs(h.centerX() - high.centerX()))).orElse(null);
        if (low == null || low.centerY() - high.centerY() < gap * 2.35f || low.centerY() - high.centerY() > gap * 3.35f
                || !FilledSparseBeamHead.completeInterior(prepared, width, height, low.centerX(), low.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(original, width, height, low.centerX(), low.centerY(), gap)
                || !separateOpposedQuarterShafts(prepared, original, width, height, top, high, low, gap))
            return List.of();
        return recognizedLow ? List.of(qIndex, group.get(4)) : List.of(qIndex);
    }

    private static boolean separateOpposedQuarterShafts(byte[] prepared, byte[] original, int width, int height,
            Component top, Component high, Component low, float gap) {
        int topX = Math.round(top.centerX()), highX = Math.round(high.centerX()), lowX = Math.round(low.centerX());
        int near = Math.round(gap * .34f), far = Math.round(gap * .74f), flank = Math.round(gap * .27f);
        int upStart = Math.round(top.centerY() - gap * 2.08f), upEnd = Math.round(top.centerY() - gap * .71f);
        int middleStart = Math.round(high.centerY() + gap * .62f), middleEnd = low.minY() - Math.round(gap * .39f);
        int downStart = low.maxY() + Math.round(gap * .27f), downEnd = low.maxY() + Math.round(gap * 1.74f);
        if (Math.min(lowX, highX) - far - flank < 0 || topX + far + flank >= width
                || upStart < 0 || downEnd + 2 >= height || middleEnd - middleStart < gap * .52f) return false;
        if (!pairedOpeningShaft(prepared, original, width, topX + near, topX + far,
                        upStart, upEnd, flank, true, .72f)
                || !pairedOpeningShaft(prepared, original, width, highX - far, highX - near,
                        middleStart, middleEnd, flank, true, .78f)) return false;
        for (int x = lowX - far; x <= lowX - near; x++) {
            if (pairedOpeningShaft(prepared, original, width, x, x, downStart, downEnd, flank, true, .80f)
                    && clearQuarterShaftFoot(prepared, original, width, x, downEnd, gap)) return true;
        }
        return false;
    }

    private static boolean clearQuarterShaftFoot(byte[] prepared, byte[] original, int width, int x, int end, float gap) {
        int near = Math.round(gap * .27f), far = Math.round(gap * .92f);
        if (x - far < 0 || x + far >= width) return false;
        int occupied = 0;
        for (int y = end - Math.round(gap * .54f); y <= end + 2; y++)
            for (int dx = -far; dx <= far; dx++) {
                if (Math.abs(dx) < near) continue;
                int at = y * width + x + dx;
                if ((prepared[at] & 255) < 177 && (original[at] & 255) < 177) occupied++;
            }
        return occupied <= gap * .8f;
    }

    private static boolean provedBassTailAlias(Component head, ScoreNoteEvent note,
            CrossStaffBeamDetector.AlignedBassTail optical, List<SixteenthRestDetector.Staff> staffs,
            byte[] labels, byte[] prepared, byte[] original, int width, int height, int quarterX, int dottedX) {
        if (note.staffCount() != 2 || note.kind() != ScoreNoteEvent.Kind.PITCHED || note.stemDirection() != 0
                || note.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || note.tiedFromPrevious()
                || note.boundaryTies() != 0 || note.articulations() != 0 || note.augmentationDots() != 0
                || note.harmonicSemitones() != 0 || note.tupletDivisor() != 1
                || note.visualSize() != ScoreNoteEvent.VisualSize.FULL) return false;
        float gap = optical.first().gap();
        int w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        if (head.centerX() > quarterX + gap && head.centerX() < dottedX - gap * .8f
                && head.area() < gap * gap * .17f && w < .55f * gap && h < .55f * gap) {
            for (var staff : staffs) {
                if (staff.index() != 1 || staff.count() != 2
                        || Math.abs(head.centerY() - staff.bottom()) > gap * .8f) continue;
                var a = PrintedDirectionStaff.printedRules(prepared, width, height,
                        head.centerX(), head.centerY(), gap);
                var b = PrintedDirectionStaff.printedRules(original, width, height,
                        head.centerX(), head.centerY(), gap);
                if (a != null && b != null && Math.abs(a[0] - b[0]) < .22f * gap
                        && Math.abs(head.centerY() - a[0]) < .4f * gap
                        && Math.abs(head.centerY() - b[0]) < .4f * gap) return true;
            }
        }
        if (note.beamCount() != 0 || note.unbeamedDurationBeats() != 1 || w > 1.2f * gap
                || h > .85f * gap || !optical.ownsHook(head.centerX(), head.centerY())) return false;
        int a = 0, b = 0, aRail = 0, bRail = 0;
        for (int y = head.minY(); y <= head.maxY(); y++) {
            for (int x = head.minX(); x <= head.maxX(); x++) {
                int at = y * width + x;
                if (labels[at] != OmrMeasurePostProcessor.NOTEHEAD) continue;
                boolean hook = optical.ownsHook(x, y);
                if ((prepared[at] & 255) < 171) { a++; if (hook) aRail++; }
                if ((original[at] & 255) < 171) { b++; if (hook) bRail++; }
            }
        }
        return Math.min(a, b) >= head.area() * .72f && aRail >= a * .74f && bRail >= b * .74f;
    }

    /**
     * Spacious treble writing can carry two whole beamed voices on one staff. Require the
     * silent opening of the lower voice and two physically separate beams before moving notes.
     */
    static List<ScoreRestEvent> restoreRaisedBeamedBassVoice(List<ScoreNoteEvent> notes, List<Component> heads,
            List<ScoreRestEvent> rests, List<MeasureRegion> bars, List<SixteenthRestDetector.Staff> staffs,
            byte[] labels, byte[] prepared, byte[] original, int width, int height) {
        if (notes.size() != heads.size() || original == null || original == prepared
                || original.length != prepared.length || prepared.length != (long) width * height) return List.of();
        var recovered = new ArrayList<ScoreRestEvent>();
        var byBar = new java.util.HashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++)
            byBar.computeIfAbsent(notes.get(i).measureIndex(), key -> new ArrayList<>()).add(i);
        for (var entry : byBar.entrySet()) {
            int measure = entry.getKey();
            var candidates = entry.getValue();
            if (candidates.size() != 11 || rests.stream().anyMatch(r -> r.measureIndex() == measure)
                    || candidates.stream().anyMatch(i -> !ordinaryRaisedBeamedHead(notes.get(i)))) continue;
            var bar = bars.get(measure);
            float span = (bar.right() - bar.left()) * width;
            candidates.sort(Comparator.comparingDouble(i -> heads.get(i).centerX()));
            var opening = heads.get(candidates.get(0));
            float openingPos = notes.get(candidates.get(0)).positionInMeasure();
            if (openingPos < .04f || openingPos > .18f) continue;
            for (var staff : staffs) {
                float gap = staff.gap();
                if (staff.index() != 0 || staff.count() != 2 || gap < 12 || gap > 27
                        || opening.centerY() < staff.top() || opening.centerY() > staff.bottom()
                        || span < gap * 14 || span > gap * 22) continue;
                var treble = new ArrayList<Integer>(6);
                var bass = new ArrayList<Integer>(5);
                treble.add(candidates.get(0));
                float lastX = opening.centerX();
                for (int i = 1; i < candidates.size(); i += 2) {
                    int first = candidates.get(i), next = candidates.get(i + 1);
                    var a = heads.get(first);
                    var b = heads.get(next);
                    float x = (a.centerX() + b.centerX()) * .5f;
                    float dy = Math.abs(a.centerY() - b.centerY());
                    if (Math.abs(a.centerX() - b.centerX()) > gap * .25f || dy < gap * .72f
                            || dy > gap * 5.2f || x - lastX < gap * 2 || x - lastX > gap * 3.9f) break;
                    int high = a.centerY() < b.centerY() ? first : next;
                    int low = high == first ? next : first;
                    if (notes.get(low).stemDirection() != -1) break;
                    treble.add(high);
                    bass.add(low);
                    lastX = x;
                }
                if (bass.size() != 5 || bar.right() * width - lastX > gap * 2.5f) continue;
                ScoreNoteEvent bassClef = null;
                for (var note : notes) {
                    if (note.staffIndex() != 1 || note.staffCount() != 2 || note.tupletDivisor() != 1
                            || note.clefBottomDiatonic() != ScoreNoteEvent.CLEF_BASS) continue;
                    var witnessBar = bars.get(note.measureIndex());
                    if (witnessBar.top() < staff.bottom() / height && witnessBar.bottom() > staff.top() / height) {
                        bassClef = note;
                        break;
                    }
                }
                if (bassClef == null) continue;
                var rest = raisedBeamedPickupRest(labels, prepared, original, width, height, measure,
                        opening, openingPos, gap);
                if (rest == null || !CrossStaffBeamDetector.pairedOppositeVoiceRails(
                        voiceHeads(treble, heads, gap), voiceHeads(bass, heads, gap),
                        prepared, original, width, height)) continue;
                for (int i : treble) notes.set(i, notes.get(i).withBeamDotsAndStem(1, 0, 1, 0));
                for (int i : bass) {
                    var note = notes.get(i).withCrossedBassDyad(bassClef).withBeamDotsAndStem(1, 0, -1, 0);
                    notes.set(i, note.withLeadingRest(i == bass.get(0) ? .5f : 0));
                }
                recovered.add(rest);
                break;
            }
        }
        return recovered;
    }

    private static boolean ordinaryRaisedBeamedHead(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.staffCount() == 2 && n.staffIndex() == 0
                && n.clefBottomDiatonic() == ScoreNoteEvent.CLEF_TREBLE
                && n.beamCount() == 1 && n.augmentationDots() == 0 && n.tupletDivisor() == 1
                && n.articulations() == 0 && !n.crossStaffBeam() && !n.tiedFromPrevious()
                && n.boundaryTies() == 0 && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0;
    }

    private static List<CrossStaffBeamDetector.Head> voiceHeads(List<Integer> ids, List<Component> heads, float gap) {
        return ids.stream().map(i -> new CrossStaffBeamDetector.Head(heads.get(i).centerX(), heads.get(i).centerY(),
                gap)).toList();
    }

    /** Require the broad rest bulb and separated descending tail under the upper opening head. */
    private static ScoreRestEvent raisedBeamedPickupRest(byte[] labels, byte[] prepared, byte[] original,
            int width, int height, int measure, Component opening, float openingPos, float gap) {
        int left = Math.round(opening.centerX() - 1.05f * gap);
        int right = Math.round(opening.centerX() + .88f * gap);
        int top = Math.round(opening.centerY() + .86f * gap);
        int bottom = Math.round(opening.centerY() + 3.3f * gap);
        if (left < 0 || right >= width || top < 0 || bottom >= height) return null;
        int span = right - left + 1, depth = bottom - top + 1;
        var crop = new byte[span * depth];
        for (int row = 0; row < depth; row++)
            System.arraycopy(labels, (row + top) * width + left, crop, row * span, span);
        ScoreRestEvent match = null;
        for (var rest : ComponentExtraction.findComponents(crop, span, depth, OmrMeasurePostProcessor.STEM_OR_REST)) {
            int w = rest.maxX() - rest.minX() + 1, h = rest.maxY() - rest.minY() + 1;
            if (rest.minX() == 0 || rest.maxX() >= span - 1 || rest.minY() == 0 || rest.maxY() >= depth - 1
                    || w < .64f * gap || w > 1.3f * gap || h < 1.5f * gap || h > 2.25f * gap
                    || Math.abs(left + rest.centerX() - opening.centerX()) > gap * .55f) continue;
            int bodyInk = 0, tailRows = 0, firstTailX = Integer.MIN_VALUE, lastTailX = 0;
            int tail = rest.minY() + Math.round(h * .52f);
            for (int y = rest.minY(); y <= rest.maxY(); y++) {
                int pixels = 0, sumX = 0;
                for (int x = rest.minX(); x <= rest.maxX(); x++) {
                    int at = (y + top) * width + x + left;
                    if (crop[y * span + x] == OmrMeasurePostProcessor.STEM_OR_REST
                            && (prepared[at] & 255) < 174 && (original[at] & 255) < 174) {
                        pixels++;
                        sumX += x;
                    }
                }
                if (y < tail && pixels >= .49f * gap) bodyInk++;
                if (y >= tail && pixels >= 2 && pixels <= gap * .49f) {
                    int center = sumX / pixels;
                    if (firstTailX == Integer.MIN_VALUE) firstTailX = center;
                    lastTailX = center;
                    tailRows++;
                }
            }
            if (bodyInk < gap * .35f || tailRows < (rest.maxY() - tail + 1) * .75f
                    || firstTailX - lastTailX < gap * .27f) continue;
            if (match != null) return null;
            match = new ScoreRestEvent(measure, openingPos, (top + (rest.minY() + rest.maxY()) * .5f) / height,
                    (float) h / height, 1, 2, .5);
        }
        return match;
    }

    // A sloping run can lose its middle head to the symbol class where the beam ends.
    static int compactInk(byte[] gray, int w, int x, int y, float gap,
            float dx, float dy, float radius) {
        int px = x + Math.round(dx * gap), py = y + Math.round(dy * gap);
        int r = Math.round(radius * gap), n = 0;
        for (int j = py - r; j <= py + r; j++)
            for (int i = px - r; i <= px + r; i++)
                if ((gray[j * w + i] & 255) < 145) n++;
        return 100 * n / ((r + r + 1) * (r + r + 1));
    }

    /** A clipped note mask can leave its round cap inside the generic
     * symbol channel. Require a shaft rooted at the rim, clear paper
     * on both sides and another head in the same run. */
    private static void compactSymbolCaps(List < Component> heads, List < Component> marks,
            List < Staff> staffs, byte[] labels, byte[] gray, int w, int h) {
        if (gray == null || gray.length != labels.length || (long) heads.size() * marks.size() > 500000) return;
        next: for (var mark : marks) {
            var staff = StaffHeadAssignment.nearestHeadStaff(staffs, mark.centerY());
            if (staff == null || staff.count != 2) continue;
            float g = staff.pitchGap;
            int cx = Math.round(mark.centerX()), cy = Math.round(mark.centerY());
            if (g < 12 || g > 26 || mark.area() < .38f * g * g || mark.area() > g * g * 1.2f
                    || mark.maxY() - mark.minY() > 1.42f * g || mark.maxY() - mark.minY() < .78f * g
                    || mark.maxX() - mark.minX() > 1.72f * g || cx < g * 2 || cx + 2 * g >= w
                    || cy < 3 * g || cy + 3 * g >= h) continue;
            boolean peer = false;
            for (var head : heads) {
                float dx = Math.abs(head.centerX() - cx), dy = Math.abs(head.centerY() - cy);
                if (dx < g * 1.15f && dy < .85f * g && head.area() >= .34f * g * g) continue next;
                if (head.area() >= .45f * g * g && (dx > g && dx < g * 3.4f && dy < g * 2.4f
                        || dx < g * .35f && dy < g * 3.5f && dy > 2 * g)) peer = true;
            }
            if (!peer) continue;
            for (int dir : new int[]{1, -1}) {
                for (int sx = mark.minX(); sx <= mark.maxX(); sx++) {
                    int count = 0;
                    for (int i = Math.round(.65f * g); i <= 2.35f * g; i++) {
                        int p = (cy + dir * i) * w + sx;
                        if (labels[p] == OmrMeasurePostProcessor.STEM_OR_REST && (gray[p]&255) < 155) count++;
                    }
                    if (count < 1.38f * g) continue;
                    int x = sx + dir * Math.round(.28f * g);
                    for (int y = cy- Math.round(.28f * g); y <= cy + .26f * g; y++) {
                        if (compactInk(gray, w, x, y, g, 0, 0, .23f) < 89
                                || compactInk(gray, w, x, y, g, 0, -.54f * dir, .06f) > 45
                                || compactInk(gray, w, x, y, g, .55f, .02f, .09f) > 15
                                || compactInk(gray, w, x, y, g, -.47f, .02f, .06f) > 48
                                || compactInk(gray, w, x, y, g, .23f * dir, .82f * dir, .09f) > 40) continue;
                        int r = Math.round(.38f * g);
                        heads.add(new Component((int)(g * g * .55f), x - r, x + r, y - r, y + r, x, y));
                        continue next;
                    }
                }
            }
        }
    }

    static void recoverRunHeads(List<Component> heads, List<Component> symbols,
            List<Staff> staffs, byte[] labels, byte[] gray, int width, int height) {
        if (gray == null || gray.length != labels.length || heads.size() < 2
                || (long) heads.size() * symbols.size() > 500000) return;
        compactSymbolCaps(heads, symbols, staffs, labels, gray, width, height);
        int original = heads.size();
        for (var mark : symbols) {
            int w = mark.maxX() - mark.minX() + 1, h = mark.maxY() - mark.minY() + 1;
            if (w < 6 || h < 6 || mark.area() < .55f * w * h) continue;
            var staff = StaffHeadAssignment.nearestHeadStaff(staffs, mark.centerY());
            if (staff == null) continue;
            float gap = staff.pitchGap, x = mark.centerX(), y = mark.centerY();
            if (gap < 6 || gap > 48 || w < .85f * gap || w > 1.55f * gap
                    || h < .75f * gap || h > 1.4f * gap) continue;
            Component left = null, right = null;
            boolean conflict = false;
            for (int j = 0; j < original; j++) {
                var other = heads.get(j);
                float dx = (other.centerX() - x) / gap, dy = (other.centerY() - y) / gap;
                if (Math.abs(dx) > 2.6f || Math.abs(dy) > 1.25f) continue;
                if (Math.abs(dx) < 1.2f || Math.abs(dy) < .25f || Math.abs(dy) > .75f
                        || other.area() < mark.area() * .65f || other.area() > mark.area() * 1.6f
                        || (dx < 0 ? left : right) != null) {
                    conflict = true;
                    break;
                }
                if (dx < 0) left = other;
                else right = other;
            }
            if (conflict || left == null || right == null
                    || Math.abs(left.centerX() + right.centerX() - 2*x) > .45f * gap
                    || Math.abs(left.centerY() + right.centerY() - 2*y) > .25f * gap
                    || Math.abs(Math.abs(left.centerY() - right.centerY()) - gap) > .26f * gap) continue;
            if (filledRunStem(labels, gray, width, height, Math.round(x), Math.round(y), gap))
                heads.add(mark);
        }
    }

    static boolean filledRunStem(byte[] labels, byte[] gray, int width, int height, int x, int y, float gap) {
        if (x < gap || y < 2*gap || x + gap >= width || y + 2*gap >= height) return false;
        int r = Math.round(.28f * gap), dark = 0;
        for (int j = y-r; j <= y+r; j++)
            for (int i = x-r; i <= x+r; i++)
                if ((gray[j*width+i] & 255) < 160) dark++;
        if (dark < .80f * (2*r+1) * (2*r+1)) return false;
        int stems = 0;
        for (int sign = -1; sign <= 1; sign += 2) {
            int stemX = x - Math.round(sign*.5f*gap), found = 0;
            int from = Math.round(.68f*gap), to = Math.round(1.50f*gap);
            for (int j = from; j <= to; j++) {
                int row = (y + sign*j)*width;
                for (int i = stemX-r; i <= stemX+r; i++) {
                    if (labels[row+i] == OmrMeasurePostProcessor.STEM_OR_REST && (gray[row+i] & 255) < 160) {
                        found++;
                        break;
                    }
                }
            }
            if (found >= .7f * (to-from+1)) stems++;
        }
        return stems == 1;
    }
}
