// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.LedgerLineEvidence.printedLedgerLine;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.List;
import java.util.Map;

final class AccidentalPitchCenters {
    private AccidentalPitchCenters() {}

    static int displacedPairAccidental(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            Component merged,
            Component part,
            List<Component> seconds,
            float gap,
            List<Component> heads, byte[] original, Map<Object, List<Object>> fragments) {
        int result = displacedSecondAccidental(labels, gray, width, height, candidates,
                merged, part, seconds, gap, heads);
        if (result == ScoreNoteEvent.ACCIDENTAL_FROM_KEY && seconds.size() == 2) {
            var other = seconds.get(0) == part ? seconds.get(1) : seconds.get(0);
            for (var sign : candidates) {
                if (merged.minX() - sign.component().maxX() < gap * 1.35f
                        || !NaturalSignEvidence.assembledSharp(labels, gray, original, width, height, gap,
                                merged, part, sign, null, fragments)) continue;
                for (var peer : candidates) {
                    if (peer.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                            || peer.component().minX() <= sign.component().maxX()
                            || peer.component().maxX() >= merged.minX()) continue;
                    float y = sharpPitchCenter(labels, width, height, peer, gap);
                    if (Math.abs(y - other.centerY()) < gap * .18f
                            && Math.abs(y - part.centerY()) > gap * .30f)
                        return ScoreNoteEvent.ACCIDENTAL_SHARP;
                }
            }
        }
        return result;
    }

    /**
     * Recover the glyph against the intact merged head, then assign it to one tone. A displaced
     * right-hand head is too far from the glyph for ordinary crop recovery.
     */
    private static int displacedSecondAccidental(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            Component merged,
            Component part,
            List<Component> seconds,
            float gap,
            List<Component> heads) {
        int result = ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        float best = Float.POSITIVE_INFINITY;
        for (AccidentalCandidate candidate : candidates) {
            List<AccidentalCandidate> single = List.of(candidate);
            int accidental =
                    ChordAccidentalEvidence.detectWrittenAccidental(
                            labels, width, height, single, merged, gap, heads, gray);
            if (accidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && DoubleSharpEvidence.rawSharpFromSeed(gray, width, height, single, merged, gap))
                accidental = ScoreNoteEvent.ACCIDENTAL_SHARP;
            if (accidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && ChordAccidentalEvidence.rawFlatFromBowl(gray, width, height, single, merged, gap))
                accidental = ScoreNoteEvent.ACCIDENTAL_FLAT;
            if ((accidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                            || accidental == ScoreNoteEvent.ACCIDENTAL_FLAT)
                    && AccidentalRailEvidence.rawNaturalFromCrossbars(gray, width, height, single, merged, gap))
                accidental = ScoreNoteEvent.ACCIDENTAL_NATURAL;
            if (accidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY) continue;
            float pitch =
                    accidental == ScoreNoteEvent.ACCIDENTAL_FLAT
                            ? flatPitchCenter(labels, width, candidate, gap)
                            : accidental == ScoreNoteEvent.ACCIDENTAL_SHARP
                                    ? sharpPitchCenter(labels, width, height, candidate, gap)
                                    : candidate.component().centerY();
            float raw =
                    displacedAccidentalPitch(
                            gray, width, height, candidate, merged, gap, accidental);
            // A clipped mask can read as a natural at the stem midpoint, while a
            // fuller mask of the same flat assigns its bowl to the adjacent head.
            if (accidental == ScoreNoteEvent.ACCIDENTAL_NATURAL && !Float.isFinite(raw)
                    && candidate.component().maxY() - candidate.component().minY() + 1 >= gap * 1.85f
                    && candidate.component().area() >= gap * gap * .30f) {
                float bowl = displacedAccidentalPitch(
                        gray, width, height, candidate, merged, gap, ScoreNoteEvent.ACCIDENTAL_FLAT);
                if (Float.isFinite(bowl) && bowl - pitch > gap * .20f
                        && Math.abs(part.centerY() - bowl) > Math.abs(part.centerY() - pitch)
                        && seconds.stream().anyMatch(other ->
                                Math.abs(other.centerY() - bowl) < Math.abs(part.centerY() - bowl))) continue;
            }
            if (Float.isFinite(raw)) pitch = raw;
            if (!Float.isFinite(pitch)) continue;
            float distance = Math.abs(part.centerY() - pitch);
            Component owner = seconds.get(0);
            for (Component other : seconds)
                if (Math.abs(other.centerY() - pitch) < Math.abs(owner.centerY() - pitch))
                    owner = other;
            if (owner == part && distance <= gap * .6f && distance < best) {
                best = distance;
                result = accidental;
            }
        }
        return result;
    }

    static float displacedAccidentalPitch(
            byte[] gray,
            int width,
            int height,
            AccidentalCandidate candidate,
            Component merged,
            float gap,
            int accidental) {
        if (gray == null) return Float.NaN;
        Component seed = candidate.component();
        int margin = Math.max(1, Math.round(gap * .16f));
        int left = Math.max(0, seed.minX() - margin),
                right = Math.min(width - 1, Math.min(seed.maxX() + margin, merged.minX() - 2));
        int top = Math.max(0, Math.round(merged.centerY() - gap * 3)),
                bottom = Math.min(height - 1, Math.round(merged.centerY() + gap * 3));
        int w = right - left + 1, h = bottom - top + 1;
        if (w <= 0 || h <= 0) return Float.NaN;
        byte[] ink = ChordAccidentalEvidence.flatInkAtThreshold(gray, width, height, left, right, top, bottom, gap, 180);
        Component glyph = AccidentalRailEvidence.retainSeedConnectedInk(ink, w, h, seed, left, top);
        if (glyph == null || ChordAccidentalEvidence.rawStrokeLeavesCrop(gray, width, height, ink, w, h, left, top, gap))
            return Float.NaN;
        AccidentalCandidate isolated =
                new AccidentalCandidate(glyph, OmrMeasurePostProcessor.SYMBOL);
        if (accidental == ScoreNoteEvent.ACCIDENTAL_NATURAL
                && isNaturalGlyph(ink, w, h, isolated, gap))
            return top + (glyph.minY() + glyph.maxY()) * .5f;
        if (accidental == ScoreNoteEvent.ACCIDENTAL_FLAT && isFlatGlyph(ink, w, h, isolated, gap))
            return top + flatPitchCenter(ink, w, isolated, gap);
        if (accidental == ScoreNoteEvent.ACCIDENTAL_SHARP)
            return top + sharpPitchCenter(ink, w, h, isolated, gap);
        return Float.NaN;
    }

    static boolean sharedAccidentalChordShaft(
            byte[] labels, int width, int height, Component a, Component b, float gap) {
        if (a == b
                || Math.abs(a.centerX() - b.centerX()) > gap * 1.6f
                || Math.abs(a.centerY() - b.centerY()) > gap * 3.5f) return false;
        int top = Math.round(Math.min(a.centerY(), b.centerY())),
                bottom = Math.round(Math.max(a.centerY(), b.centerY()));
        for (int x = Math.max(0, Math.max(a.minX(), b.minX()) - Math.round(gap * .2f));
                x <= Math.min(width - 1, Math.min(a.maxX(), b.maxX()) + Math.round(gap * .2f));
                x++) {
            if (Math.min(Math.abs(x - a.minX()), Math.abs(x - a.maxX())) > gap * .2f
                    || Math.min(Math.abs(x - b.minX()), Math.abs(x - b.maxX())) > gap * .2f) continue;
            int ink = 0;
            for (int y = Math.max(0, top); y <= Math.min(height - 1, bottom); y++)
                if (labels[y * width + x] == OmrMeasurePostProcessor.STEM_OR_REST
                        || labels[y * width + x] == OmrMeasurePostProcessor.NOTEHEAD) ink++;
            if (ink < (bottom - top + 1) * .75f) continue;
            for (int direction : new int[] {-1, 1}) {
                int start = direction < 0 ? Math.min(a.minY(), b.minY()) : Math.max(a.maxY(), b.maxY()),
                        stem = 0,
                        total = 0;
                for (int d = 1; d <= Math.round(gap * 1.8f); d++) {
                    int y = start + direction * d;
                    if (y < 0 || y >= height) break;
                    total++;
                    if (labels[y * width + x] == OmrMeasurePostProcessor.STEM_OR_REST) stem++;
                }
                if (total >= gap * 1.6f && stem >= total * .7f) return true;
            }
        }
        return false;
    }

    /** Two detached flats on one pitch can arrive as two separate semantic components. */
    static boolean adjacentFlatBelongsToSameHead(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, List<AccidentalCandidate> candidates, Component right,
            Component head, List<Component> heads, float gap) {
        if (gray == null || raw == null || raw.length != gray.length || gap < 9 || gap > 26
                || head.minX() - right.maxX() < -.13f * gap || head.minX() - right.maxX() > .5f * gap
                || !DoubleSharpEvidence.hasSingleUpperFlatSpine(gray, width, right, gap)
                || !DoubleSharpEvidence.hasSingleUpperFlatSpine(raw, width, right, gap)) return false;
        var rightCandidate = new AccidentalCandidate(right, OmrMeasurePostProcessor.CLEF_OR_KEY);
        if (!isFlatGlyph(labels, width, height, rightCandidate, gap)) return false;
        float rightPitch = flatPitchCenter(labels, width, rightCandidate, gap);
        if (Math.abs(rightPitch - head.centerY()) > .42f * gap) return false;
        for (AccidentalCandidate candidate : candidates) {
            Component left = candidate.component();
            float spacing = right.minX() - left.minX();
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                    || spacing < .86f * gap || spacing > 1.28f * gap
                    || left.maxX() >= right.minX() || right.minX() - left.maxX() > .32f * gap
                    || Math.abs(left.minY() - right.minY()) > .44f * gap
                    || Math.abs(left.maxY() - right.maxY()) > .22f * gap
                    || !isFlatGlyph(labels, width, height, candidate, gap)
                    || Math.abs(flatPitchCenter(labels, width, candidate, gap) - rightPitch) > .28f * gap
                    || !PrintedFlatGlyph.matches(gray, width, height, left.minX(), left.minY(), left.maxX(), left.maxY(), gap)
                    || !PrintedFlatGlyph.matches(raw, width, height, left.minX(), left.minY(), left.maxX(), left.maxY(), gap))
                continue;
            return heads.stream().noneMatch(other -> other != head
                    && other.centerX() >= left.minX() - .14f * gap && other.centerX() <= head.centerX() + .58f * gap
                    && Math.abs(other.centerY() - rightPitch) < .77f * gap);
        }
        return false;
    }

    /**
     * Two adjacent complete flats must have aligned bowls and independent tall spines. Splitting a
     * sharp/natural into strips cannot satisfy both bowls.
     */
    static float doubleFlatPitchCenter(
            byte[] labels, int width, int height, AccidentalCandidate candidate, float gap) {
        Component g = candidate.component();
        if (g.maxX() - g.minX() < gap * .85f || g.maxX() - g.minX() > gap * 2.1f) return Float.NaN;
        for (int cut = g.minX() + Math.round(gap * .35f);
                cut <= g.maxX() - Math.round(gap * .35f);
                cut++) {
            AccidentalCandidate[] parts = new AccidentalCandidate[2];
            for (int side = 0; side < 2; side++) {
                int l = side == 0 ? g.minX() : cut + 1, r = side == 0 ? cut : g.maxX();
                int minX = r + 1, maxX = l - 1, minY = g.maxY() + 1, maxY = g.minY() - 1, area = 0;
                long sx = 0, sy = 0;
                for (int y = Math.max(0, g.minY()); y <= Math.min(height - 1, g.maxY()); y++)
                    for (int x = Math.max(0, l); x <= Math.min(width - 1, r); x++)
                        if (candidate.matches(labels[y * width + x])) {
                            minX = Math.min(minX, x);
                            maxX = Math.max(maxX, x);
                            minY = Math.min(minY, y);
                            maxY = Math.max(maxY, y);
                            area++;
                            sx += x;
                            sy += y;
                        }
                if (area > 0)
                    parts[side] =
                            new AccidentalCandidate(
                                    new Component(
                                            area,
                                            minX,
                                            maxX,
                                            minY,
                                            maxY,
                                            sx / (float) area,
                                            sy / (float) area),
                                    candidate.label());
            }
            if (parts[0] == null
                    || parts[1] == null
                    || !isFlatGlyph(labels, width, height, parts[0], gap)
                    || !isFlatGlyph(labels, width, height, parts[1], gap)) continue;
            Component a = parts[0].component(), b = parts[1].component();
            boolean clearUpperBowls = true;
            for (AccidentalCandidate part : parts) {
                Component c = part.component();
                int upperRight = 0;
                for (int y = c.minY(); y < c.minY() + (c.maxY() - c.minY() + 1) * .45f; y++)
                    for (int x = c.minX() + Math.max(2, Math.round(gap * .25f)); x <= c.maxX(); x++)
                        if (part.matches(labels[y * width + x])) upperRight++;
                if (upperRight > Math.max(2, c.area() * .04f)) clearUpperBowls = false;
            }
            if (!clearUpperBowls) continue;
            float ac = flatPitchCenter(labels, width, parts[0], gap),
                    bc = flatPitchCenter(labels, width, parts[1], gap);
            if (Math.abs(a.minY() - b.minY()) <= gap * .25f
                    && Math.abs(a.maxY() - b.maxY()) <= gap * .25f
                    && Math.abs(ac - bc) <= gap * .2f) return (ac + bc) * .5f;
        }
        return Float.NaN;
    }

    /**
     * A flat has one tall left spine and a lower-right bowl. Naturals have a second upper-right
     * stem, while sharps are much wider; comparing the glyph's own semantic pixels avoids staff
     * lines and artwork texture in the grayscale page.
     */
    static boolean isFlatGlyph(
            byte[] labels, int width, int height, AccidentalCandidate candidate, float gap) {
        AccidentalInk isolated = isolatedAccidentalInk(labels, width, height, candidate, gap);
        return isolated == null
                ? isFlatGlyphCore(labels, width, height, candidate, gap)
                : isFlatGlyphCore(
                        isolated.labels(), isolated.width(), isolated.height(), isolated.candidate(), gap);
    }

    static boolean isFlatGlyphCore(
            byte[] labels, int width, int height, AccidentalCandidate candidate, float gap) {
        Component glyph = candidate.component();
        int glyphWidth = glyph.maxX() - glyph.minX() + 1;
        int glyphHeight = glyph.maxY() - glyph.minY() + 1;
        if (glyphHeight < gap * 1.20f
                || glyphHeight > gap * 3.35f
                || glyphWidth < gap * .24f
                || glyphWidth > gap * 1.75f
                || glyphHeight < glyphWidth * 1.28f
                || glyph.area() < gap * gap * .16f
                || glyph.area() > gap * gap * 1.65f) return false;
        int[] columns = new int[glyphWidth];
        int spine = 0;
        for (int y = Math.max(0, glyph.minY()); y <= Math.min(height - 1, glyph.maxY()); y++)
            for (int x = Math.max(0, glyph.minX()); x <= Math.min(width - 1, glyph.maxX()); x++)
                if (candidate.matches(labels[y * width + x])) columns[x - glyph.minX()]++;
        for (int column = 1; column < columns.length; column++)
            if (columns[column] > columns[spine]) spine = column;
        // A slur tail or grace flag bends rightward without a sustained left spine.
        if (spine > Math.round((glyphWidth - 1) * .48f) || columns[spine] < glyphHeight * .68f)
            return false;
        int splitY = glyph.minY() + Math.round(glyphHeight * .45f);
        int upperEnd = glyph.minY() + Math.max(1, Math.round(glyphHeight * .25f));
        int[] upperReach = new int[upperEnd - glyph.minY()];
        for (int y = glyph.minY(); y < upperEnd; y++)
            for (int x = glyph.minX() + spine; x <= glyph.maxX(); x++)
                if (candidate.matches(labels[y * width + x])) upperReach[y - glyph.minY()] = x;
        java.util.Arrays.sort(upperReach);
        int upperEdge = upperReach[upperReach.length / 2], expandedRows = 0;
        for (int y = splitY; y <= glyph.maxY(); y++)
            for (int x = Math.max(glyph.minX(), upperEdge + Math.max(2, Math.round(gap * .2f)));
                    x <= glyph.maxX();
                    x++)
                if (candidate.matches(labels[y * width + x])) {
                    expandedRows++;
                    break;
                }
        // A cut note stem can widen by a pixel at a staff crossing. A flat has
        // a distinct bowl projecting beyond the width of its upper stem.
        if (expandedRows < Math.max(2, Math.round(glyphHeight * .1f))) return false;
        int rightStart = glyph.minX() + spine + Math.max(1, Math.round(glyphWidth * .16f));
        int upperRight = 0, lowerRight = 0, wideLowerRows = 0, bowlRows = 0;
        for (int y = glyph.minY(); y <= glyph.maxY(); y++) {
            int rowMin = glyph.maxX() + 1, rowMax = glyph.minX() - 1;
            for (int x = Math.max(glyph.minX(), rightStart); x <= glyph.maxX(); x++) {
                if (x < 0
                        || x >= width
                        || y < 0
                        || y >= height
                        || !candidate.matches(labels[y * width + x])) continue;
                if (y < splitY) upperRight++;
                else lowerRight++;
                rowMin = Math.min(rowMin, x);
                rowMax = Math.max(rowMax, x);
            }
            if (y >= splitY && rowMax >= rowMin && rowMax - rowMin + 1 >= glyphWidth * .42f)
                wideLowerRows++;
            // Narrow engraved flats have a hollow bowl: its curved outer edge can be just
            // one pixel wide on a row. Measure its reach from the spine as well as its ink.
            if (y >= splitY
                    && rowMax - (glyph.minX() + spine) >= Math.max(gap * .30f, glyphWidth * .55f))
                bowlRows++;
        }
        return lowerRight >= upperRight + Math.max(2, Math.round(gap * .16f))
                && lowerRight >= glyph.area() * .13f
                && (wideLowerRows >= Math.max(2, Math.round(glyphHeight * .10f))
                        || bowlRows >= Math.max(3, Math.round(glyphHeight * .16f)));
    }

    /** A flat changes the note beside its bowl, not the note beside its tall spine. */
    static float flatPitchCenter(
            byte[] labels, int width, AccidentalCandidate candidate, float gap) {
        AccidentalInk isolated =
                isolatedAccidentalInk(labels, width, labels.length / width, candidate, gap);
        return isolated == null
                ? flatPitchCenterCore(labels, width, candidate, gap)
                : candidate.component().minY()
                        + flatPitchCenterCore(
                                isolated.labels(), isolated.width(), isolated.candidate(), gap);
    }

    static float flatPitchCenterCore(
            byte[] labels, int width, AccidentalCandidate candidate, float gap) {
        Component glyph = candidate.component();
        int glyphWidth = glyph.maxX() - glyph.minX() + 1, glyphHeight = glyph.maxY() - glyph.minY() + 1;
        int[] columns = new int[glyphWidth];
        for (int y = glyph.minY(); y <= glyph.maxY(); y++)
            for (int x = glyph.minX(); x <= glyph.maxX(); x++)
                if (candidate.matches(labels[y * width + x])) columns[x - glyph.minX()]++;
        int spine = 0;
        for (int x = 1; x < glyphWidth; x++) if (columns[x] > columns[spine]) spine = x;
        int start = glyph.minX() + spine + (int) Math.ceil(Math.max(gap * .30f, glyphWidth * .55f));
        int first = -1, last = -1;
        for (int y = glyph.minY() + Math.round(glyphHeight * .45f); y <= glyph.maxY(); y++)
            for (int x = start; x <= glyph.maxX(); x++)
                if (candidate.matches(labels[y * width + x])) {
                    if (first < 0) first = y;
                    last = y;
                    break;
                }
        return first < 0 ? glyph.minY() + glyphHeight * .75f : (first + last) * .5f;
    }

    /**
     * A natural has two offset vertical spines: the left one extends above the right, while the
     * right one extends below the left. Two separated connectors join them. Checking those
     * asymmetric endpoints before flat/sharp classification keeps a natural from looking like a
     * flat's lower bowl or a sharp with unusually thin crossbars.
     */
    static boolean isNaturalGlyph(
            byte[] labels, int width, int height, AccidentalCandidate candidate, float gap) {
        AccidentalInk isolated = isolatedAccidentalInk(labels, width, height, candidate, gap);
        return isolated == null
                ? isNaturalGlyphCore(labels, width, height, candidate, gap)
                : isNaturalGlyphCore(
                        isolated.labels(), isolated.width(), isolated.height(), isolated.candidate(), gap);
    }

    static AccidentalInk isolatedAccidentalInk(
            byte[] labels, int width, int height, AccidentalCandidate candidate, float gap) {
        Component glyph = candidate.component();
        int w = glyph.maxX() - glyph.minX() + 1, h = glyph.maxY() - glyph.minY() + 1;
        if (candidate.label() != 0
                && w > 0
                && h > 0
                && w <= gap * 1.80f
                && h <= gap * 3.70f
                && glyph.minX() >= 0
                && glyph.minY() >= 0
                && glyph.maxX() < width
                && glyph.maxY() < height) {
            byte[] local = new byte[w * h];
            int count = 0;
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++)
                    if (candidate.matches(labels[(glyph.minY() + y) * width + glyph.minX() + x])) {
                        local[y * w + x] = candidate.label();
                        count++;
                    }
            // Staggered naturals can have overlapping boxes while remaining separate
            // connected components. Do not let the neighbor extend either spine.
            if (count > glyph.area())
                for (Component original : ComponentExtraction.findComponents(local, w, h, candidate.label())) {
                    if (original.area() != glyph.area()
                            || original.minX() != 0
                            || original.maxX() != w - 1
                            || original.minY() != 0
                            || original.maxY() != h - 1) continue;
                    byte[] isolated = retainExactComponent(local, w, h, original, candidate.label());
                    return new AccidentalInk(
                            isolated, w, h, new AccidentalCandidate(original, candidate.label()));
                }
        }
        return null;
    }

    static byte[] retainExactComponent(
            byte[] labels, int width, int height, Component target, byte label) {
        byte[] result = new byte[labels.length];
        boolean[] seen = new boolean[labels.length];
        int[] queue = new int[labels.length];
        for (int seed = 0; seed < labels.length; seed++) {
            if (seen[seed] || labels[seed] != label) continue;
            int start = 0, end = 1;
            queue[0] = seed;
            seen[seed] = true;
            int minX = width, maxX = -1, minY = height, maxY = -1;
            while (start < end) {
                int at = queue[start++], x = at % width, y = at / width;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
                for (int dy = -1; dy <= 1; dy++)
                    for (int dx = -1; dx <= 1; dx++) {
                        int nx = x + dx, ny = y + dy;
                        if (nx < 0 || nx >= width || ny < 0 || ny >= height) continue;
                        int next = ny * width + nx;
                        if (!seen[next] && labels[next] == label) {
                            seen[next] = true;
                            queue[end++] = next;
                        }
                    }
            }
            if (end == target.area()
                    && minX == target.minX()
                    && maxX == target.maxX()
                    && minY == target.minY()
                    && maxY == target.maxY()) {
                for (int i = 0; i < end; i++) result[queue[i]] = label;
                return result;
            }
        }
        return labels;
    }

    /** Reuses natural-sign topology to distinguish note accidentals from stacked meter digits. */
    static boolean provesNaturalMeterInk(
            byte[] gray,
            int width,
            int height,
            int left,
            int right,
            float noteY,
            float gap,
            int firstLine) {
        if (gray == null
                || gray.length != width * height
                || gap < 6
                || !Float.isFinite(gap)
                || right < left
                || right - left > gap * 1.8f) return false;
        left = Math.max(0, left);
        right = Math.min(width - 1, right);
        int top = Math.max(0, Math.round(noteY - gap * 1.9f));
        int bottom = Math.min(height - 1, Math.round(noteY + gap * 1.9f));
        int w = right - left + 1, h = bottom - top + 1;
        if (w <= 0 || h <= 0) return false;
        // Staff suppression leaves spine endpoints and the two separated connectors.
        // Retain antialiased glyph edges as a second independent raw-ink reading.
        for (int threshold : new int[] {155, 200}) {
            byte[] ink = new byte[w * h];
            int area = 0, minX = w, maxX = -1, minY = h, maxY = -1;
            long sx = 0, sy = 0;
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++) {
                    boolean rule = false;
                    for (int row = 0; row < 5; row++)
                        if (Math.abs(top + y - (firstLine + row * gap))
                                <= Math.max(1, Math.round(gap * .12f))) rule = true;
                    if (rule || (gray[(top + y) * width + left + x] & 255) >= threshold) continue;
                    ink[y * w + x] = OmrMeasurePostProcessor.SYMBOL;
                    area++;
                    sx += x;
                    sy += y;
                    minX = Math.min(minX, x);
                    maxX = Math.max(maxX, x);
                    minY = Math.min(minY, y);
                    maxY = Math.max(maxY, y);
                }
            if (area == 0) continue;
            var glyph =
                    new Component(
                            area, minX, maxX, minY, maxY, sx / (float) area, sy / (float) area);
            if (isNaturalGlyphCore(
                    ink, w, h, new AccidentalCandidate(glyph, OmrMeasurePostProcessor.SYMBOL), gap))
                return true;
        }
        return false;
    }

    static boolean isNaturalGlyphCore(
            byte[] labels, int width, int height, AccidentalCandidate candidate, float gap) {
        return Float.isFinite(naturalGlyphPitchCore(labels, width, height, candidate, gap, false));
    }

    static float naturalGlyphPitch(
            byte[] labels, int width, int height, AccidentalCandidate candidate, float gap) {
        AccidentalInk isolated = isolatedAccidentalInk(labels, width, height, candidate, gap);
        if (isolated == null)
            return naturalGlyphPitchCore(labels, width, height, candidate, gap, true);
        float local =
                naturalGlyphPitchCore(
                        isolated.labels(),
                        isolated.width(),
                        isolated.height(),
                        isolated.candidate(),
                        gap,
                        true);
        return Float.isFinite(local) ? candidate.component().minY() + local : Float.NaN;
    }

    /** The tall contour must be complete beside the first head after the barline. */
    static Component tallOpeningStaffNatural(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, List<AccidentalCandidate> candidates, Component head,
            List<Component> heads, float gap, float barLeft) {
        if (!RasterEvidence.sameRaster(gray, raw) || gray == raw || gap < 14 || gap > 24
                || head.centerX() - barLeft > gap * 2.25f) return null;
        Component owner = null;
        for (var candidate : candidates) {
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY) continue;
            var glyph = candidate.component();
            int glyphHeight = glyph.maxY() - glyph.minY() + 1, span = glyph.maxX() - glyph.minX() + 1;
            float clearance = head.minX() - glyph.maxX();
            if (glyph.minX() < barLeft || glyphHeight <= span * 4.5f
                    || glyphHeight < gap * 3.0f || glyphHeight > gap * 3.85f
                    || span < gap * .55f || span > gap * .83f
                    || clearance < gap * .27f || clearance > gap * .66f
                    || Math.abs(glyph.centerY() - head.centerY()) > gap * .24f) continue;
            float pitch = naturalGlyphPitchCore(labels, width, height, candidate, gap, true, 5.65f, 3.90f);
            if (!Float.isFinite(pitch) || Math.abs(pitch - head.centerY()) > gap * .24f) continue;
            // Use the printed body's scale for the contour window; ownership stays in staff units.
            float glyphGap = Math.max(gap, glyphHeight / 3.2f);
            int margin = Math.round(glyphGap * .16f);
            if (!AccidentalRailEvidence.rawNaturalAtSeed(gray, width, height, glyph, head, glyphGap, margin)
                    || !AccidentalRailEvidence.rawNaturalAtSeed(raw, width, height, glyph, head, glyphGap, margin)) continue;
            if (owner != null || heads.stream().anyMatch(peer -> peer != head
                    && peer.centerX() > barLeft && peer.minX() <= head.minX() + gap * .28f
                    && Math.abs(peer.centerY() - pitch) <= gap * .35f)) return null;
            owner = glyph;
        }
        return owner;
    }

    /** A tall engraved natural can use unusually close spines before a bass ledger head. */
    static Component narrowBassLedgerNatural(byte[] labels, byte[] prepared, byte[] original,
            int width, int height, List<AccidentalCandidate> candidates, Component head,
            List<Component> heads, float gap) {
        if (prepared == null || original == null || prepared == original || original.length != prepared.length
                || gap < 12 || gap > 24) return null;
        Component found = null;
        for (var candidate : candidates) {
            var seed = candidate.component();
            int span = seed.maxX() - seed.minX() + 1, depth = seed.maxY() - seed.minY() + 1;
            float clearance = head.minX() - seed.maxX();
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY || depth <= span * 4.50f
                    || depth < gap * 2.95f || (clearance < gap * .26f || clearance > gap * .85f)
                    || Math.abs(seed.centerY() - head.centerY()) > gap * .40f) continue;
            float pitch = naturalGlyphPitchCore(labels, width, height, candidate, gap, true, 5.65f, 3.90f);
            if (!Float.isFinite(pitch) || Math.abs(pitch - head.centerY()) > gap * .30f
                    || !provedNarrowNaturalContour(prepared, width, height, seed, pitch, gap)
                    || !provedNarrowNaturalContour(original, width, height, seed, pitch, gap)) continue;
            for (var other : heads)
                if (other != head && other.minX() > seed.maxX()
                        && Math.abs(other.centerX() - head.centerX()) <= gap * 1.4f
                        && Math.abs(other.centerY() - pitch) <= gap * .30f) return null;
            if (found != null) return null;
            found = seed;
        }
        return found;
    }

    private static boolean provedNarrowNaturalContour(
            byte[] gray, int width, int height, Component seed, float pitch, float gap) {
        int border = Math.max(2, Math.round(gap * .12f));
        int left = seed.minX() - border, right = seed.maxX() + border;
        int top = seed.minY() - border, bottom = seed.maxY() + border;
        if (left < 0 || right >= width || top < 0 || bottom >= height) return false;
        int w = right - left + 1, h = bottom - top + 1;
        byte[] mask = new byte[w * h];
        for (int threshold : new int[] {130, 150, 172, 193}) {
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++)
                    mask[y * w + x] = (gray[(top + y) * width + left + x] & 255) < threshold
                            ? OmrMeasurePostProcessor.SYMBOL : 0;
            for (var part : ComponentExtraction.findComponents(mask, w, h, OmrMeasurePostProcessor.SYMBOL)) {
                if (part.area() < seed.area() * .55f
                        || Math.abs(part.minY() + top - seed.minY()) > gap * .22f
                        || Math.abs(part.maxY() + top - seed.maxY()) > gap * .22f
                        || Math.abs(part.minX() + left - seed.minX()) > border
                        || Math.abs(part.maxX() + left - seed.maxX()) > border) continue;
                var exact = retainExactComponent(mask, w, h, part, OmrMeasurePostProcessor.SYMBOL);
                float owner = naturalGlyphPitchCore(exact, w, h,
                        new AccidentalCandidate(part, OmrMeasurePostProcessor.SYMBOL), gap, true, 5.65f, 3.90f);
                if (Float.isFinite(owner) && Math.abs(top + owner - pitch) <= gap * .22f) return true;
            }
        }
        return false;
    }

    static float naturalGlyphPitchCore(
            byte[] labels,
            int width,
            int height,
            AccidentalCandidate candidate,
            float gap,
            boolean computePitch) {
        return naturalGlyphPitchCore(labels, width, height, candidate, gap, computePitch, 4.50f, 3.70f);
    }

    static float naturalGlyphPitchCore(
            byte[] labels,
            int width,
            int height,
            AccidentalCandidate candidate,
            float gap,
            boolean computePitch, float maxAspect, float maxHeightInGaps) {
        Component glyph = candidate.component();
        int glyphWidth = glyph.maxX() - glyph.minX() + 1;
        int glyphHeight = glyph.maxY() - glyph.minY() + 1;
        if (glyphHeight < Math.floor(gap * 1.40f)
                || glyphHeight > gap * maxHeightInGaps
                || glyphWidth < gap * .48f
                || glyphWidth > gap * 1.55f
                || glyphHeight < glyphWidth * 1.45f
                || glyphHeight > glyphWidth * maxAspect
                || glyph.area() < gap * gap * .30f
                || glyph.area() > gap * gap * 2.30f) return Float.NaN;

        int[] columns = new int[glyphWidth];
        for (int y = Math.max(0, glyph.minY()); y <= Math.min(height - 1, glyph.maxY()); y++)
            for (int x = Math.max(0, glyph.minX()); x <= Math.min(width - 1, glyph.maxX()); x++)
                if (candidate.matches(labels[y * width + x])) {
                    int localX = x - glyph.minX();
                    columns[localX]++;
                }

        int leftSpine = 0;
        int rightSpine = Math.max(0, glyphWidth / 2);
        for (int column = 0; column < Math.max(1, glyphWidth / 2); column++)
            if (columns[column] > columns[leftSpine]) leftSpine = column;
        for (int column = Math.max(0, glyphWidth / 2); column < glyphWidth; column++)
            if (columns[column] > columns[rightSpine]) rightSpine = column;
        if (rightSpine - leftSpine < glyphWidth * .28f
                || columns[leftSpine] < glyphHeight * .38f
                || columns[rightSpine] < glyphHeight * .38f) return Float.NaN;

        int radius = Math.max(0, Math.round(glyphWidth * .09f));
        // Natural connectors stay between the spines. A glyph whose ink
        // protrudes beyond both vertical sides is not proved natural merely
        // because one sharp spine has a short extension.
        boolean overhangs = leftSpine > radius && glyphWidth - 1 - rightSpine > radius;
        int leftTop = glyphHeight, leftBottom = -1, rightTop = glyphHeight, rightBottom = -1;
        int leftRows = 0, rightRows = 0;
        for (int row = 0; row < glyphHeight; row++) {
            boolean leftInk = false, rightInk = false;
            for (int column = Math.max(0, leftSpine - radius);
                    column <= Math.min(glyphWidth - 1, leftSpine + radius);
                    column++)
                if (candidate.matches(labels[(glyph.minY() + row) * width + glyph.minX() + column])) {
                    leftInk = true;
                    leftTop = Math.min(leftTop, row);
                    leftBottom = Math.max(leftBottom, row);
                }
            for (int column = Math.max(0, rightSpine - radius);
                    column <= Math.min(glyphWidth - 1, rightSpine + radius);
                    column++)
                if (candidate.matches(labels[(glyph.minY() + row) * width + glyph.minX() + column])) {
                    rightInk = true;
                    rightTop = Math.min(rightTop, row);
                    rightBottom = Math.max(rightBottom, row);
                }
            if (leftInk) leftRows++;
            if (rightInk) rightRows++;
        }
        // Separate fragments cannot lengthen a spine across mostly empty space.
        // Allow short scan breaks while requiring ink along each offset stem.
        if (leftRows < (leftBottom - leftTop + 1) * .65f
                || rightRows < (rightBottom - rightTop + 1) * .65f) return Float.NaN;
        if (overhangs
                && ((leftSpine > radius + 1 || glyphWidth - 1 - rightSpine > radius + 1)
                                && !compactNaturalFringe(
                                        labels,
                                        width,
                                        candidate,
                                        gap,
                                        leftSpine,
                                        rightSpine,
                                        radius)
                        || Math.min(rightTop - leftTop, rightBottom - leftBottom)
                                        < Math.floor(gap * .45f)))
            return Float.NaN;
        int endpointOffset = Math.max(1, Math.round(glyphHeight * .05f));
        if (rightTop - leftTop < endpointOffset || rightBottom - leftBottom < endpointOffset)
            return Float.NaN;

        // A flag can have two offset sides, but only one diagonal connector.
        // Require two actual ink bridges separated by an open counter.
        int innerLeft = leftSpine + radius + 1, innerRight = rightSpine - radius - 1;
        if (innerLeft > innerRight) return Float.NaN;
        int span = innerRight - innerLeft + 1;
        for (float slope : new float[] {0, -.3f, -.6f, .3f, .6f}) {
            int firstConnector = -1, openRows = 0;
            for (int row = 0; row < glyphHeight; row++) {
                int bridge = 0;
                for (int col = innerLeft; col <= innerRight; col++) {
                    int y = row + Math.round((col - leftSpine) * slope);
                    if (y >= 0
                            && y < glyphHeight
                            && candidate.matches(
                                    labels[(glyph.minY() + y) * width + glyph.minX() + col])) bridge++;
                }
                boolean connected = bridge >= Math.max(1, (int) Math.ceil(span * .75f));
                if (connected) {
                    if (firstConnector < 0) firstConnector = row;
                    if (openRows >= Math.max(2, Math.round(gap * .15f))
                            && row - firstConnector >= gap * .45f) {
                        // Small endpoint offsets also occur on printed sharps. A natural
                        // must have a spine ending near a connector; two spines extending
                        // well beyond both bridges still describe a sharp.
                        int junctionTolerance = Math.max(2, Math.round(gap * .3f));
                        int upperAtRight =
                                firstConnector + Math.round((rightSpine - leftSpine) * slope);
                        if (upperAtRight - rightTop <= junctionTolerance
                                || leftBottom - row <= junctionTolerance) {
                            if (!computePitch) return 0;
                            int upperEnd =
                                    naturalConnectorBandEnd(
                                            labels,
                                            width,
                                            candidate,
                                            innerLeft,
                                            innerRight,
                                            leftSpine,
                                            slope,
                                            firstConnector);
                            int lowerEnd =
                                    naturalConnectorBandEnd(
                                            labels,
                                            width,
                                            candidate,
                                            innerLeft,
                                            innerRight,
                                            leftSpine,
                                            slope,
                                            row);
                            return glyph.minY()
                                    + (firstConnector + upperEnd + row + lowerEnd) * .25f
                                    + (rightSpine - leftSpine) * slope * .5f;
                        }
                    }
                    openRows = 0;
                } else if (firstConnector >= 0) openRows++;
            }
        }
        return Float.NaN;
    }

    /**
     * A small scan bulge is confined to one short band on each outer edge. Two separated sharp
     * crossbars or a long side stroke are not fringe.
     */
    /** Center the two proved connector bands, not the first row that triggered acceptance. */
    private static int naturalConnectorBandEnd(
            byte[] labels,
            int width,
            AccidentalCandidate candidate,
            int innerLeft,
            int innerRight,
            int leftSpine,
            float slope,
            int first) {
        Component glyph = candidate.component();
        int last = first, span = innerRight - innerLeft + 1;
        for (int row = first + 1; row <= glyph.maxY() - glyph.minY(); row++) {
            int bridge = 0;
            for (int col = innerLeft; col <= innerRight; col++) {
                int y = row + Math.round((col - leftSpine) * slope);
                if (y >= 0
                        && y <= glyph.maxY() - glyph.minY()
                        && candidate.matches(labels[(glyph.minY() + y) * width + glyph.minX() + col]))
                    bridge++;
            }
            if (bridge < Math.max(1, (int) Math.ceil(span * .75f))) break;
            last = row;
        }
        return last;
    }

    private static boolean compactNaturalFringe(
            byte[] labels,
            int width,
            AccidentalCandidate candidate,
            float gap,
            int leftSpine,
            int rightSpine,
            int radius) {
        Component glyph = candidate.component();
        for (boolean left : new boolean[] {true, false}) {
            int first = -1, last = -1;
            int from = left ? glyph.minX() : glyph.minX() + rightSpine + radius + 2;
            int to = left ? glyph.minX() + leftSpine - radius - 2 : glyph.maxX();
            for (int y = glyph.minY(); y <= glyph.maxY(); y++)
                for (int x = from; x <= to; x++)
                    if (candidate.matches(labels[y * width + x])) {
                        if (first < 0) first = y;
                        last = y;
                    }
            if (first >= 0 && last - first + 1 > Math.max(2, Math.round(gap * .35f))) return false;
        }
        return true;
    }

    /** A sharp has two full-height vertical spines crossed by two separated wide strokes. */
    static boolean isSharpGlyph(
            byte[] labels, int width, int height, AccidentalCandidate candidate, float gap) {
        return Float.isFinite(sharpPitchCenter(labels, width, height, candidate, gap));
    }

    static float uprightSharpPitchCenter(
            byte[] labels, int width, int height, AccidentalCandidate candidate, float gap) {
        return uprightSharpPitchCenter(labels, width, height, candidate, gap, null);
    }

    static float uprightSharpPitchCenter(
            byte[] labels,
            int width,
            int height,
            AccidentalCandidate candidate,
            float gap,
            byte[] crossbarInk) {
        return uprightSharpPitchCenter(labels, width, height, candidate, gap, crossbarInk, false);
    }

    static float uprightSharpPitchCenter(byte[] labels, int width, int height,
            AccidentalCandidate candidate, float gap, byte[] crossbarInk, boolean splitFromRule) {
        Component glyph = candidate.component();
        int glyphWidth = glyph.maxX() - glyph.minX() + 1;
        int glyphHeight = glyph.maxY() - glyph.minY() + 1;
        if (glyphHeight < gap * 1.55f
                || glyphHeight > gap * 3.65f
                || glyphWidth < Math.round(gap * .65f)
                || glyphWidth > gap * 1.80f
                || glyphHeight < glyphWidth * 1.45f
                || glyphHeight > glyphWidth * 4.50f
                || glyph.area() < gap * gap * .42f
                || glyph.area() > gap * gap * 2.45f) return Float.NaN;

        int[] columns = new int[glyphWidth];
        int[] rows = new int[glyphHeight];
        int scanTop = Math.max(0, glyph.minY()), scanBottom = Math.min(height - 1, glyph.maxY());
        int left = Math.max(0, glyph.minX()), right = Math.min(width - 1, glyph.maxX());
        int firstUntalliedColumn = left;
        // Each byte lane counts one column without carrying into its neighbor.
        if (scanBottom - scanTop < 255 && right - left >= Long.BYTES - 1
                && (crossbarInk == null || crossbarInk.length >= labels.length)) {
            byte primary = candidate.label() == 0 ? OmrMeasurePostProcessor.SYMBOL : candidate.label();
            byte secondary = candidate.label() == 0 ? OmrMeasurePostProcessor.CLEF_OR_KEY : candidate.label();
            long primaryWord = (primary & 255) * 0x0101010101010101L;
            long secondaryWord = (secondary & 255) * 0x0101010101010101L;
            for (; firstUntalliedColumn <= right - (Long.BYTES - 1); firstUntalliedColumn += Long.BYTES) {
                long totals = 0;
                for (int y = scanTop, at = scanTop * width + firstUntalliedColumn;
                        y <= scanBottom; y++, at += width) {
                    long ink = PackedGrayInk.matchingLabelLanes(labels, at, primaryWord, secondaryWord);
                    totals += ink;
                    if (crossbarInk != null && ink != 0)
                        ink &= PackedGrayInk.matchingLabelLanes(crossbarInk, at, primaryWord, secondaryWord);
                    rows[y - glyph.minY()] += Long.bitCount(ink);
                }
                int column = firstUntalliedColumn - glyph.minX();
                for (int byteIndex = 0; byteIndex < Long.BYTES; byteIndex++)
                    columns[column + byteIndex] = (int) (totals >>> (byteIndex * Byte.SIZE)) & 255;
            }
        }
        for (int y = scanTop; y <= scanBottom; y++) {
            int at = y * width + firstUntalliedColumn;
            for (int x = firstUntalliedColumn; x <= right; x++, at++)
                if (candidate.matches(labels[at])) {
                    columns[x - glyph.minX()]++;
                    if (crossbarInk == null || candidate.matches(crossbarInk[at]))
                        rows[y - glyph.minY()]++;
                }
        }

        int leftSpine = 0;
        int rightSpine = Math.max(0, glyphWidth / 2);
        for (int column = 0; column < Math.max(1, glyphWidth / 2); column++)
            if (columns[column] > columns[leftSpine]) leftSpine = column;
        for (int column = Math.max(0, glyphWidth / 2); column < glyphWidth; column++)
            if (columns[column] > columns[rightSpine]) rightSpine = column;
        int coreLeft = 0, coreRight = glyphWidth - 1;
        while (coreLeft < coreRight && columns[coreLeft] < glyphHeight * .30f) coreLeft++;
        while (coreRight > coreLeft && columns[coreRight] < glyphHeight * .30f) coreRight--;
        if (rightSpine - leftSpine < (coreRight - coreLeft + 1) * .28f
                || columns[leftSpine] < glyphHeight * .46f
                || columns[rightSpine] < glyphHeight * .46f) return Float.NaN;

        // Two shaft peaks must have a lower-ink column between them. A sheared
        // flat upright cannot provide both shafts from the same broad peak.
        float valleyThreshold = Math.min(columns[leftSpine], columns[rightSpine]) * .85f;
        boolean separatedSpines = false;
        for (int column = leftSpine + 1; column < rightSpine; column++)
            if (columns[column] < valleyThreshold) {
                separatedSpines = true;
                break;
            }
        if (!separatedSpines) return Float.NaN;

        // Two thick but disconnected spines are not a crossbar.
        // Require ink to bridge their inner gap before considering row width.
        int wideThreshold = Math.max(2, Math.round((rightSpine - leftSpine + 1) * 1.15f));
        int terminalMargin = Math.max(2, Math.round(glyphHeight * .10f));
        float bridgeThreshold = (rightSpine - leftSpine + 1) * .70f;
        byte[] bridgeInk = crossbarInk == null ? labels : crossbarInk;
        // Compact bridged bands into the row-count array after reading their final row.
        int bands = 0, bandStart = -1;
        int minimumBandHeight = Math.max(2, Math.round(gap * .12f));
        int end = glyphHeight - terminalMargin;
        for (int row = terminalMargin; row <= end; row++) {
            if (row < end && rows[row] >= wideThreshold) {
                int bridge = 0;
                int at = (glyph.minY() + row) * width + glyph.minX() + leftSpine;
                for (int col = leftSpine; col <= rightSpine; col++)
                    if (candidate.matches(bridgeInk[at++]) && ++bridge >= bridgeThreshold) break;
                if (bridge >= bridgeThreshold) {
                    if (bandStart < 0) bandStart = row;
                    continue;
                }
            }
            if (bandStart >= 0 && row - bandStart >= minimumBandHeight) {
                rows[bands++] = bandStart;
                rows[bands++] = row - 1;
            }
            bandStart = -1;
        }
        if (bands < 4) return Float.NaN;

        // Each spine must have enough rows above and below the selected bands.
        // Measure the last required row at each end once for all pairs.
        int upperExtension = -1, lowerExtension = glyphHeight;
        int radius = Math.max(1, Math.round(glyphWidth * .09f));
        int required = Math.max(1, Math.round(glyphHeight * .05f));
        int maximumBlank = Math.max(2, Math.round(gap * .22f));
        int firstTop = -1, firstBottom = -1;
        for (int side = 0; side < 2; side++) {
            int spine = side == 0 ? leftSpine : rightSpine;
            int low = Math.max(0, spine - radius), high = Math.min(glyphWidth - 1, spine + radius);
            int top = -1, bottom = -1, rowsWithInk = 0;
            for (int row = 0, source = glyph.minY() * width + glyph.minX();
                    row < glyphHeight; row++, source += width) {
                for (int col = low; col <= high; col++) {
                    if (!candidate.matches(labels[source + col])) continue;
                    if (top < 0) top = row;
                    else if (row - bottom - 1 > maximumBlank
                            && (!splitFromRule || !PrintedAccidentalSpinePolicy.interruptedByStaff(labels, candidate.label(),
                                    width, source, spine, glyphWidth, row - bottom - 1, gap))) return Float.NaN;
                    bottom = row;
                    if (++rowsWithInk == required) upperExtension = Math.max(upperExtension, row);
                    break;
                }
            }
            if (rowsWithInk < 2 * required) return Float.NaN;
            int remaining = required;
            int rowBase = glyph.minY() * width + glyph.minX();
            lower:
            for (int row = bottom, source = rowBase + bottom * width;
                    row >= top; row--, source -= width) {
                for (int col = low; col <= high; col++) {
                    if (!candidate.matches(labels[source + col])) continue;
                    if (--remaining == 0) {
                        lowerExtension = Math.min(lowerExtension, row);
                        break lower;
                    }
                    break;
                }
            }
            if (side == 0) {
                firstTop = top;
                firstBottom = bottom;
            } else if (Math.abs(top - firstTop) > glyphHeight * .22f
                    || Math.abs(bottom - firstBottom) > glyphHeight * .22f) return Float.NaN;
        }
        float bestCenter = Float.NaN;
        int bestSupport = -1;
        for (int i = 0; i < bands; i += 2) {
            int firstCrossbar = rows[i];
            if (firstCrossbar <= upperExtension) continue;
            int firstSize = rows[i + 1] - firstCrossbar + 1;
            for (int j = i + 2; j < bands; j += 2) {
                int lastCrossbar = rows[j + 1];
                if (lastCrossbar >= lowerExtension) break;
                if (lastCrossbar - firstCrossbar < glyphHeight * .18f) continue;
                // Prefer substantial crossbars with support on both spines.
                int lastSize = lastCrossbar - rows[j] + 1;
                int support = Math.min(firstSize, lastSize) * 100 + firstSize + lastSize;
                if (support > bestSupport) {
                    bestSupport = support;
                    bestCenter = glyph.minY() + (firstCrossbar + lastCrossbar) * .5f;
                }
            }
        }
        return bestCenter;
    }

    static float printedSignatureSharpInCrop(
            byte[] gray,
            int width,
            int height,
            AccidentalCandidate candidate,
            float gap,
            boolean pitch,
            float cropMargin) {
        return printedSignatureSharpInCrop(
                gray, width, height, candidate, gap, pitch, cropMargin, null);
    }

    static float printedSignatureSharpInCrop(
            byte[] gray,
            int width,
            int height,
            AccidentalCandidate candidate,
            float gap,
            boolean pitch,
            float cropMargin,
            SignatureGlyph[] observed) {
        if (gray == null || gap < 3) return Float.NaN;
        Component seed = candidate.component();
        if (seed.maxX() - seed.minX() + 1 > gap * 1.6f || seed.maxY() - seed.minY() + 1 > gap * 3.65f)
            return Float.NaN;
        int margin = Math.max(1, Math.round(gap * cropMargin));
        int left = Math.max(0, seed.minX() - margin), right = Math.min(width - 1, seed.maxX() + margin);
        int top = Math.max(0, Math.round(seed.centerY() - gap * 2.5f));
        int bottom = Math.min(height - 1, Math.round(seed.centerY() + gap * 2.5f));
        int w = right - left + 1, h = bottom - top + 1, reach = Math.max(3, Math.round(gap * .7f));
        int probe = Math.max(2, Math.round(gap * .2f));
        int firstFlank = Math.max(0, left - reach), lastFlank = Math.min(width - 1, right + reach);
        int outside = left - firstFlank + lastFlank - right;
        float minimumFlank = outside * .8f;
        int verticalProbe = probe * width;
        for (int threshold = 180; threshold <= 205; threshold += 25) {
            byte[] ink = null;
            for (int y = top; y <= bottom; y++) {
                int row = y * width;
                int possible = outside, dark = 0;
                for (int at = row + firstFlank; at < row + left
                        && possible >= minimumFlank && dark < minimumFlank; at++) {
                    if ((gray[at] & 255) > threshold) possible--;
                    else dark++;
                }
                for (int at = row + right + 1; at <= row + lastFlank
                        && possible >= minimumFlank && dark < minimumFlank; at++) {
                    if ((gray[at] & 255) > threshold) possible--;
                    else dark++;
                }
                boolean rule = outside > 0 && dark >= minimumFlank;
                if (rule && (y < probe || y + probe >= height)) continue;
                int source = row + left, dest = (y - top) * w;
                for (int x = 0; x < w; x++) {
                    int at = source + x;
                    if ((gray[at] & 255) > threshold) continue;
                    if (rule && ((gray[at - verticalProbe] & 255) > threshold
                            || (gray[at + verticalProbe] & 255) > threshold)) continue;
                    if (ink == null) ink = new byte[w * h];
                    ink[dest + x] = OmrMeasurePostProcessor.SYMBOL;
                }
            }
            if (ink == null) continue;
            Component glyph = AccidentalRailEvidence.retainSeedConnectedInk(ink, w, h, seed, left, top);
            if (glyph == null
                    || glyph.minX() == 0
                    || glyph.maxX() == w - 1
                    || ChordAccidentalEvidence.rawStrokeLeavesCrop(gray, width, height, ink, w, h, left, top, gap))
                continue;
            var sharp = new AccidentalCandidate(glyph, OmrMeasurePostProcessor.SYMBOL);
            float sharpCenter = sharpPitchCenter(ink, w, h, sharp, gap);
            if (Float.isFinite(sharpCenter)) {
                float center = top + sharpCenter;
                if (observed != null)
                    observed[0] =
                            new SignatureGlyph(
                                    left + glyph.centerX(),
                                    ScoreNoteEvent.ACCIDENTAL_SHARP,
                                    center,
                                    new Component(
                                            glyph.area(),
                                            left + glyph.minX(),
                                            left + glyph.maxX(),
                                            top + glyph.minY(),
                                            top + glyph.maxY(),
                                            left + glyph.centerX(),
                                            top + glyph.centerY()));
                return pitch ? center : left + glyph.centerX();
            }
        }
        byte[] faint = FaintSharpInk.crop(gray, width, height, left, top, right, bottom, gap);
        if (faint != null) {
            Component glyph = AccidentalRailEvidence.retainSeedConnectedInk(faint, w, h, seed, left, top);
            if (glyph != null
                    && glyph.minX() > 0
                    && glyph.maxX() < w - 1
                    && !ChordAccidentalEvidence.rawStrokeLeavesCrop(gray, width, height, faint, w, h, left, top, gap)) {
                float center =
                        sharpPitchCenter(
                                faint,
                                w,
                                h,
                                new AccidentalCandidate(glyph, OmrMeasurePostProcessor.CLEF_OR_KEY),
                                gap);
                if (Float.isFinite(center)) {
                    if (observed != null)
                        observed[0] =
                                new SignatureGlyph(
                                        left + glyph.centerX(),
                                        ScoreNoteEvent.ACCIDENTAL_SHARP,
                                        top + center,
                                        new Component(
                                                glyph.area(),
                                                left + glyph.minX(),
                                                left + glyph.maxX(),
                                                top + glyph.minY(),
                                                top + glyph.maxY(),
                                                left + glyph.centerX(),
                                                top + glyph.centerY()));
                    return pitch ? top + center : left + glyph.centerX();
                }
            }
        }
        return Float.NaN;
    }

    static float sharpPitchCenter(
            byte[] labels, int width, int height, AccidentalCandidate candidate, float gap) {
        return sharpPitchCenter(labels, width, height, candidate, gap, null);
    }

    static float sharpPitchCenter(
            byte[] labels,
            int width,
            int height,
            AccidentalCandidate candidate,
            float gap,
            byte[] crossbarInk) {
        float upright = uprightSharpPitchCenter(labels, width, height, candidate, gap, crossbarInk);
        if (Float.isFinite(upright)) return upright;
        Component glyph = candidate.component();
        int gw = glyph.maxX() - glyph.minX() + 1, gh = glyph.maxY() - glyph.minY() + 1;
        if (!Float.isFinite(gap)
                || gap < 3
                || gh < gap * 1.55f
                || gh > gap * 3.65f
                || gw < gap * .65f
                || gw > gap * 2.8f
                || glyph.area() < gap * gap * .42f
                || glyph.area() > gap * gap * 2.45f
                || glyph.minX() <= 0
                || glyph.maxX() >= width - 1
                || glyph.minY() <= 0
                || glyph.maxY() >= height - 1) return Float.NaN;
        int pad = Math.round(gh * .3f) + 2, w = gw + 2 * pad;
        int[] columns = new int[glyph.area()];
        int[] rowEnds = new int[gh];
        boolean[] barPixels = crossbarInk == null ? null : new boolean[glyph.area()];
        int area = 0, minY = gh, maxY = -1;
        long sourceSumX = 0, sumY = 0;
        for (int y = 0; y < gh; y++) {
            int row = (glyph.minY() + y) * width + glyph.minX();
            for (int x = 0; x < gw; x++) {
                if (!candidate.matches(labels[row + x])) continue;
                if (area == columns.length) return Float.NaN;
                columns[area] = x;
                if (barPixels != null) barPixels[area] = candidate.matches(crossbarInk[row + x]);
                area++;
                sourceSumX += x;
                sumY += y;
                minY = Math.min(minY, y);
                maxY = y;
            }
            rowEnds[y] = area;
        }
        if (area != glyph.area()) return Float.NaN;

        byte[] projected = new byte[w * gh];
        byte[] projectedBars = barPixels == null ? null : new byte[projected.length];
        float pitchSum = 0, firstPitch = Float.NaN;
        float middleRow = (gh - 1) * .5f;
        int accepted = 0;
        // The same source ink is shifted into each trial without dropping any pixels.
        for (int step = -6; step <= 6; step++) {
            if (step >= -1 && step <= 1) continue;
            if (step != -6) {
                java.util.Arrays.fill(projected, (byte) 0);
                if (projectedBars != null) java.util.Arrays.fill(projectedBars, (byte) 0);
            }
            float lean = step * .05f;
            int minX = w, maxX = -1;
            long sumX = sourceSumX;
            for (int y = minY, first = 0; y <= maxY; y++) {
                int end = rowEnds[y];
                if (first == end) continue;
                int shift = pad - Math.round((y - middleRow) * lean);
                int row = y * w + shift;
                minX = Math.min(minX, columns[first] + shift);
                maxX = Math.max(maxX, columns[end - 1] + shift);
                sumX += (long) shift * (end - first);
                for (; first < end; first++) {
                    int at = row + columns[first];
                    projected[at] = OmrMeasurePostProcessor.SYMBOL;
                    if (barPixels != null && barPixels[first])
                        projectedBars[at] = OmrMeasurePostProcessor.SYMBOL;
                }
            }
            Component shifted =
                    new Component(
                            area, minX, maxX, minY, maxY, sumX / (float) area, sumY / (float) area);
            float pitch =
                    uprightSharpPitchCenter(
                            projected,
                            w,
                            gh,
                            new AccidentalCandidate(shifted, OmrMeasurePostProcessor.SYMBOL),
                            gap,
                            projectedBars);
            if (!Float.isFinite(pitch)) continue;
            if (Float.isFinite(firstPitch) && Math.abs(pitch - firstPitch) > gap * .12f)
                return Float.NaN;
            if (!Float.isFinite(firstPitch)) firstPitch = pitch;
            pitchSum += pitch;
            accepted++;
        }
        return accepted >= 2 ? glyph.minY() + pitchSum / accepted : Float.NaN;
    }

    /** Uses the staff line beside the note instead of the page-wide average on skewed scans. */
    /** Two neighboring printed lines can correct subpixel error accumulated above/below a staff. */
    /** Both lower ledgers can meet a filled head even when its outline covers one flank. */
    static boolean asymmetricSecondLowerLedger(
            byte[] gray, int width, int height, Component head, float bottom, float gap) {
        if (gap < 10 || gap > 24 || !OpposedBeamEvidence.filledBeamEndpointCore(gray, width, height, head, gap)) return false;
        float inner = printedLedgerLine(gray, width, height, head, bottom + gap, gap, true);
        if (!Float.isFinite(inner) || !UpperLedgerChains.shortLedgerRule(gray, width, Math.round(inner), head, gap)
                || Math.abs(inner - bottom - gap) > gap * .12f) return false;
        int xRadius = Math.round(gap * .23f);
        int shaftTop = Math.round(bottom - gap * .09f);
        int shaftBottom = Math.round(inner + gap * .46f);
        if (head.maxX() - xRadius < 0 || head.maxX() + xRadius >= width
                || shaftTop < 1 || shaftBottom >= height) return false;
        int sustained = 0;
        for (int x = head.maxX() - xRadius; x <= head.maxX() + xRadius; x++) {
            int dark = 0;
            for (int y = shaftTop; y <= shaftBottom; y++) {
                if ((gray[y * width + x] & 255) < 170) dark++;
            }
            if (dark >= (shaftBottom - shaftTop + 1) * .94f) sustained++;
        }
        if (sustained < 2) return false;
        int end = head.maxX() + Math.round(gap * .31f);
        int limit = head.maxX() + Math.round(gap * .70f);
        if (limit >= width) return false;
        float outer = inner + gap;
        int first = Math.round(outer - gap * .14f);
        int last = Math.round(outer + gap * .14f);
        for (int y = first; y <= last; y++) {
            if (Math.abs(y - head.centerY()) > gap * .24f || y < 1 || y + 1 >= height
                    || !UpperLedgerChains.shortLedgerRule(gray, width, y, head, gap)) continue;
            boolean thinProjection = true;
            for (int x = head.maxX() + 1; x <= end; x++) {
                if ((gray[y * width + x] & 255) >= 165
                        || !ShadedLedgerRule.thin(gray, width, height, x, y, gap)) {
                    thinProjection = false;
                    break;
                }
            }
            if (thinProjection && (gray[y * width + limit] & 255) >= 205) return true;
        }
        return false;
    }

    /** Three bounded ledgers attached to this head can disprove an overcounted staff phase. */
    static boolean thirdLedgerOnPrintedStaff(
            byte[] gray, byte[] original, int width, int height, Component head, float hint, float gap) {
        if (gray == null || original == null || gray == original || gap < 10 || gap > 26
                || head.maxX() - head.minX() + 1 < gap * 1.1f || head.maxY() - head.minY() + 1 < gap * .84f
                || head.area() < gap * gap * .74f) return false;
        float[] prepared = thirdLedgerStaffFrame(gray, width, height, head.centerX(), hint, gap);
        float[] raw = thirdLedgerStaffFrame(original, width, height, head.centerX(), hint, gap);
        if (prepared == null || raw == null || Math.abs(prepared[0] - raw[0]) > gap * .12f
                || Math.abs(prepared[1] - raw[1]) > gap * .055f) return false;
        return completeUpperLedgers(gray, width, height, head, prepared, 7)
                && completeUpperLedgers(original, width, height, head, raw, 7);
    }

    /** A verified longer ladder prevents a shifted staff frame from dropping its lowest ledger. */
    static boolean higherLedgerOnPrintedStaff(
            byte[] gray, byte[] original, int width, int height, Component head, float bottom, float gap, int step) {
        var prepared = thirdLedgerStaffFrame(gray, width, height, head.centerX(), bottom, gap);
        var raw = thirdLedgerStaffFrame(original, width, height, head.centerX(), bottom, gap);
        if (prepared == null || raw == null
                || Math.abs(prepared[0] - bottom) > gap * .24f
                || Math.abs(raw[0] - prepared[0]) > gap * .12f
                || Math.abs(raw[1] - prepared[1]) > gap * .055f) return false;
        int outer = step / 2;
        return completeUpperLedgers(gray, width, height, head, prepared, outer)
                && completeUpperLedgers(original, width, height, head, raw, outer);
    }

    private static float[] thirdLedgerStaffFrame(
            byte[] gray, int width, int height, float x, float hint, float gap) {
        var direct = PrintedDirectionStaff.printedRules(gray, width, height, x, hint, gap);
        if (direct != null) return direct;
        // A beam at the head's column can cover a rule. Confirm the same five rules on both sides.
        int offset = Math.round(gap * 2.65f);
        var left = PrintedDirectionStaff.printedRules(gray, width, height, x - offset, hint, gap);
        var right = PrintedDirectionStaff.printedRules(gray, width, height, x + offset, hint, gap);
        if (left == null || right == null || Math.abs(left[0] - right[0]) > gap * .19f
                || Math.abs(left[1] - right[1]) > gap * .055f) return null;
        return new float[] {(left[0] + right[0]) * .5f, (left[1] + right[1]) * .5f};
    }

    private static boolean completeUpperLedgers(
            byte[] gray, int width, int height, Component head, float[] frame, int outer) {
        float bottom = frame[0], gap = frame[1];
        if (Math.abs(head.centerY() - (bottom - outer * gap)) > gap * .18f) return false;
        float previous = Float.NaN;
        for (int line = 5; line <= outer; line++) {
            float rail = printedLedgerLine(gray, width, height, head, bottom - line * gap, gap, true);
            if (!Float.isFinite(rail) || (line > 5 && Math.abs(previous - rail - gap) > gap * .13f)
                    || (line == outer && Math.abs(rail - head.centerY()) > gap * .14f)) return false;
            previous = rail;
        }
        return true;
    }

    /** A first ledger can be stretched below the staff and visible on one side of a filled oval. */
    static boolean pairedCenteredFirstLowerLedger(byte[] gray, byte[] raw, int width, int height,
            Component head, float bottom, float gap) {
        if (!RasterEvidence.sameRaster(gray, raw) || gray == raw || gap < 12 || gap > 24
                || head.centerY() - bottom < 1.22f * gap || head.centerY() - bottom > 1.61f * gap
                || !OpposedBeamEvidence.filledBeamEndpointCore(gray, width, height, head, gap)
                || !OpposedBeamEvidence.filledBeamEndpointCore(raw, width, height, head, gap)) return false;
        float a = centeredFirstLowerLedger(gray, width, height, head, bottom, gap);
        float b = centeredFirstLowerLedger(raw, width, height, head, bottom, gap);
        return Math.abs(a - b) <= gap * .12f;
    }

    private static float centeredFirstLowerLedger(byte[] ink, int width, int height,
            Component head, float bottom, float gap) {
        var rules = PrintedDirectionStaff.printedRules(ink, width, height, head.centerX(), bottom, gap);
        if (rules == null || Math.abs(rules[0] - bottom) > .22f * gap
                || Math.abs(rules[1] - gap) > .09f * gap) return Float.NaN;
        float row = RemoteLedgerEvidence.ledgerLineWithSingleWing(ink, width, height, head, head.centerY(), rules[1]);
        if (Math.abs(row - head.centerY()) > .17f * rules[1]) return Float.NaN;
        float below = (row - rules[0]) / rules[1];
        return below >= 1.20f && below <= 1.55f ? row : Float.NaN;
    }

    static float printedLedgerBottom(
            byte[] gray, int width, int height, Component head, float bottom, float gap) {
        if (gray == null || gap < 8) return bottom;
        float step = (bottom - head.centerY()) / (gap * .5f);
        if (step < 9.5f && step > -1.5f) return bottom;
        int ledger = Math.round(step * .5f) * 2;
        if (ledger > 0 && ledger < 10 || ledger < 0 && ledger > -2) return bottom;
        int adjacent = ledger + (ledger > 0 ? -2 : 2);
        float first =
                printedLedgerLine(
                        gray, width, height, head, bottom - ledger * gap * .5f, gap, true);
        float second =
                printedLedgerLine(
                        gray,
                        width,
                        height,
                        head,
                        bottom - adjacent * gap * .5f,
                        gap,
                        adjacent > 8 || adjacent < 0);
        if (!Float.isFinite(first)
                || !Float.isFinite(second)
                || Math.abs(Math.abs(first - second) - gap) > gap * .12f) return bottom;
        float a = first + ledger * gap * .5f, b = second + adjacent * gap * .5f;
        if (Math.abs(a - bottom) > gap * .2f || Math.abs(b - bottom) > gap * .2f) return bottom;
        return (a + b) * .5f;
    }

    record AccidentalInk(
            byte[] labels, int width, int height, AccidentalCandidate candidate) {}
}
