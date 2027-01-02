// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

final class SignatureCancellationInk {
    private SignatureCancellationInk() {}

    static int countHeaderFlatSpines(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            float boundary,
            float right,
            Staff staff,
            boolean doubleBar,
            boolean endpoints) {
        return countHeaderFlatSpines(labels, gray, width, height, boundary, right, staff,
                doubleBar, endpoints, null);
    }

    static int countHeaderFlatSpines(
            byte[] labels, byte[] gray, int width, int height, float boundary, float right,
            Staff staff, boolean doubleBar, boolean endpoints, byte[] source) {
        var strict = flatSpines(labels, gray, width, height, boundary, right, staff, doubleBar, false, endpoints);
        var recovered = flatSpines(labels, gray, width, height, boundary, right, staff, doubleBar, true, endpoints);
        // A recovered bowl can join the two stems of a local natural. Once either
        // pass verifies both connectors, the same ink ends both signature runs.
        float stop = Math.min(naturalBoundary(labels, gray, source, width, strict, staff.gap),
                naturalBoundary(labels, gray, source, width, recovered, staff.gap));
        return Math.max(signatureSpines(strict, staff, endpoints, stop),
                signatureSpines(recovered, staff, endpoints, stop));
    }

    private static List<float[]> flatSpines(byte[] labels, byte[] gray, int width, int height,
            float boundary, float right, Staff staff, boolean doubleBar, boolean recover, boolean endpoints) {
        int leftX = Math.max(0, Math.round(boundary + (doubleBar ? staff.gap * .42f : 0f)));
        int rightX = Math.min(width - 1, Math.round(right));
        int top = Math.max(0, Math.round(staff.top - staff.gap * 2.25f));
        int bottom = Math.min(height - 1, Math.round(staff.bottom + staff.gap * 2.25f));
        int threshold = Math.max(3, Math.round(staff.gap * 1.55f));
        int inkLimit =
                ShadedInkWindow.flatSpineLimit(
                        gray, width, height, leftX, top, rightX, bottom, 205);
        int recoverLimit = Math.min(165, inkLimit);
        List<float[]> spines = new ArrayList<>();
        float[] active = null;
        for (int x = leftX; x <= rightX; x++) {
            int pixels = 0,
                    run = 0,
                    longest = 0,
                    blanks = 0,
                    start = top,
                    bestTop = top,
                    bestBottom = top;
            for (int y = top; y <= bottom; y++) {
                byte label = labels[y * width + x];
                boolean symbol =
                        label == OmrMeasurePostProcessor.CLEF_OR_KEY
                                || label == OmrMeasurePostProcessor.SYMBOL;
                if (symbol) pixels++;
                boolean ink = gray == null ? symbol : (gray[y * width + x] & 255) <= inkLimit;
                if (ink) {
                    if (run == 0) start = y;
                    run++;
                    blanks = 0;
                    if (run > longest) {
                        longest = run;
                        bestTop = start;
                        bestBottom = y;
                    }
                } else if (++blanks > 1) run = 0;
            }
            boolean strong =
                    pixels >= threshold
                            && longest >= threshold
                            && !fullStaffRule(gray, width, height, x, staff, inkLimit);
            if (recover
                    && !strong
                    && gray != null
                    && !fullStaffRule(gray, width, height, x, staff, inkLimit)) {
                int length = 0, blank = 0, first = top;
                for (int y = top; y <= bottom; y++) {
                    if ((gray[y * width + x] & 255) <= recoverLimit) {
                        if (length == 0) {
                            // A staff-rule pixel alone cannot start a recovered vertical shaft.
                            if (y + 2 >= height
                                    || (gray[(y + 1) * width + x] & 255) > recoverLimit
                                    || (gray[(y + 2) * width + x] & 255) > recoverLimit) continue;
                            first = y;
                        }
                        length++;
                        blank = 0;
                        if (length >= threshold
                                && y - first >= staff.gap * 1.5f
                                && y - first <= staff.gap * 3.5f
                                && PrintedFlatGlyph.matches(
                                        gray,
                                        width,
                                        height,
                                        Math.max(0, x - 1),
                                        first,
                                        Math.min(width - 1, x + Math.round(staff.gap * .9f)),
                                        y,
                                        staff.gap)) {
                            strong = true;
                            bestTop = first;
                            bestBottom = y;
                            longest = length;
                        }
                    } else if (++blank > Math.max(1, Math.round(staff.gap * .6f))) length = 0;
                }
            }
            if (strong) {
                if (active == null)
                    active =
                            new float[] {
                                x, (bestTop + bestBottom) * .5f, longest, bestBottom, x, bestTop
                            };
                else if (longest > active[2]) {
                    active[0] = x;
                    active[1] = (bestTop + bestBottom) * .5f;
                    active[2] = longest;
                    active[3] = bestBottom;
                    active[5] = bestTop;
                }
            } else if (active != null) {
                spines.add(active);
                active = null;
            }
        }
        if (active != null) spines.add(active);
        if (!spines.isEmpty() && gray != null) {
            float[] edge = spines.get(0);
            if ((endpoints || edge[1] < staff.top)
                    && edge[2] < staff.gap * 2.4f
                    && edge[4] - leftX < staff.gap * .25f
                    && !PrintedFlatGlyph.matches(
                            gray,
                            width,
                            height,
                            Math.max(0, Math.round(edge[0]) - 1),
                            Math.round(edge[5]),
                            Math.min(width - 1, Math.round(edge[0] + staff.gap * .9f)),
                            Math.round(edge[3]),
                            staff.gap)) spines.remove(0);
        }
        return spines;
    }

    private static float naturalBoundary(byte[] labels, byte[] gray, byte[] source, int width,
            List<float[]> spines, float gap) {
        for (int i = 0; i + 1 < spines.size(); i++)
            if (headerNaturalOwnsSpines(labels, gray, source, width, spines.get(i), spines.get(i + 1), gap))
                return spines.get(i)[4];
        // A heavy natural may leave both shafts in one uninterrupted
        // projection. Re-measure the two labelled posts without the rules,
        // then require the same offset ends and two connectors as above.
        if (labels != null && source != gray && sameRaster(gray, source) && sameRaster(labels,gray)
                && gap >= 8 && gap <= 32) {
            for (int i=1; i<spines.size(); i++) {
                var part=spines.get(i);
                if (part[2]<1.95f*gap || part[2]>3.5f*gap) continue;
                int x=Math.round(part[0]), start=Math.max(1,Math.round(part[5]-.3f*gap));
                int end=Math.min(labels.length/width-2,Math.round(part[3]+1.3f*gap));
                if (x<gap || x+gap>=width) continue;
                for (int dx=0; dx<=.16f*gap; dx++) {
                    float[] a=naturalPost(labels,gray,source,width,x+dx,start,end,gap);
                    if (a==null) continue;
                    for (int d=Math.round(.42f*gap); d<=.70f*gap; d++) {
                        float[] b=naturalPost(labels,gray,source,width,x+dx+d,start,end,gap);
                        if (b!=null && headerNaturalOwnsSpines(labels,gray,source,width,a,b,gap)) return part[4];
                    }
                }
            }
        }
        return Float.POSITIVE_INFINITY;
    }

    private static float[] naturalPost(byte[] labels, byte[] gray, byte[] raw, int w,
            int x, int from, int to, float gap) {
        int top=-1, bottom=-1, hits=0;
        for (int row=from; row<=to; row++) {
            int p=row*w+x;
            if (labels[p]!=OmrMeasurePostProcessor.CLEF_OR_KEY || (gray[p]&255)>=155 || (raw[p]&255)>=155)
                continue;
            if (top<0) top=row;
            bottom=row;
            hits++;
        }
        int length=bottom-top+1;
        if (top<0 || length<1.7f*gap || length>3.08f*gap || hits<.92f*length) return null;
        return new float[]{x,(top+bottom)*.5f,length,bottom,x,top};
    }

    private static int signatureSpines(List<float[]> spines, Staff staff, boolean endpoints, float stop) {
        if (Float.isFinite(stop)) spines.removeIf(p -> p[0] >= stop);
        if (spines.isEmpty()) return 0;
        // Full flat shafts may pick up an extra rule at their upper end. Their lower
        // endpoints retain the signature pattern; shorter clef/meter strokes do not.
        var full =
                spines.stream()
                        .filter(p -> p[2] >= staff.gap * 2.4f && p[2] <= staff.gap * 3.5f)
                        .collect(java.util.stream.Collectors.toList());
        return Math.max(
                orderedFlatSpines(spines, staff.gap, 1),
                endpoints && full.size() >= 3 ? orderedFlatSpines(full, staff.gap, 3) : 0);
    }

    private static boolean headerNaturalOwnsSpines(byte[] labels, byte[] gray, byte[] source, int width,
            float[] left, float[] right, float gap) {
        float span = right[0] - left[0];
        if (!sameRaster(gray, source) || span < gap * .30f || span > gap * .70f
                || right[5] - left[5] < gap * .45f || right[5] - left[5] > gap * 1.25f
                || right[3] - left[3] < gap * .45f || right[3] - left[3] > gap * 1.05f) return false;
        int lx = Math.round(left[0]), rx = Math.round(right[0]);
        int from = Math.round(right[5]), to = Math.round(left[3]);
        int inside = (lx + rx + 1) / 2;
        // Only connectors owned by accidental labels participate. Staff-rule
        // pixels can lengthen a shaft but cannot close the natural's counter.
        int upper = 0, opening = 0, lower = 0;
        for (int y = from; y <= to; y++) {
            int at = y * width + inside;
            boolean bridge = labels[at] == OmrMeasurePostProcessor.CLEF_OR_KEY
                    && (gray[at] & 255) < 155 && (source[at] & 255) < 155;
            if (bridge) {
                if (opening >= Math.max(2, Math.round(gap * .11f))) lower++;
                else {
                    upper++;
                    opening = 0;
                }
            } else if (upper >= gap * .22f && lower == 0) {
                opening++;
            }
        }
        return upper >= gap * .22f && lower >= gap * .22f;
    }

    private static int orderedFlatSpines(List<float[]> spines, float gap, int ordinate) {
        int groups = 1;
        float[] previous = spines.get(0);
        float spacing = 0;
        for (int i = 1; i < spines.size(); i++) {
            float[] next = spines.get(i);
            float dx = next[0] - previous[0];
            // A bowl edge is not another accidental. Keys have separate, closely
            // spaced spines, alternating a fourth up or a fifth down on the page.
            if (dx < gap * .5f) continue;
            // The wider space before a meter must end a well-established flat run.
            if (dx > gap * 1.85f || (groups >= 4 && dx > spacing / (groups - 1) * 1.6f)) break;
            float dy = next[ordinate] - previous[ordinate];
            if (Math.abs(dy + gap * 1.5f) > gap * .55f && Math.abs(dy - gap * 2f) > gap * .55f)
                continue;
            spacing += dx;
            groups++;
            previous = next;
        }
        return groups;
    }

    static boolean fullStaffRule(byte[] gray, int width, int height, int x, Staff staff) {
        return fullStaffRule(gray, width, height, x, staff, 205);
    }

    static boolean fullStaffRule(
            byte[] gray, int width, int height, int x, Staff staff, int threshold) {
        if (gray == null) return false;
        int covered = 0, sampled = 0;
        int margin = Math.max(1, Math.round(staff.gap * .14f));
        for (int line = 0; line < 4; line++) {
            int first = Math.max(0, Math.round(staff.top + line * staff.gap) + margin + 1);
            int last =
                    Math.min(
                            height - 1,
                            Math.round(staff.top + (line + 1) * staff.gap) - margin - 1);
            int space = 0;
            for (int y = first; y <= last; y++)
                if ((gray[y * width + x] & 255) <= threshold) space++;
            int count = Math.max(0, last - first + 1);
            if (space < count * .55f) return false;
            covered += space;
            sampled += count;
        }
        return sampled > 0 && covered >= sampled * .90f;
    }

    // Fragmented semantic islands can still cover two complete printed
    // cancellations. Require matching physical columns before changing key.
    static List<SignatureGlyph> printedCancellation(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Staff staff, float boundary, float firstHead, int prior,
            List<AccidentalCandidate> candidates, RawCourtesyBudget budget) {
        float gap = staff.gap;
        int count = Math.abs(prior);
        float span = (firstHead - boundary) / gap;
        if (!(gap >= 8 && gap <= 24 && span >= count + .55f && span <= count + 2f)
                || !sameRaster(gray, raw) || firstHead >= width || budget == null || budget.exhausted
                || !cancellationBar(gray, width, height, staff, boundary)
                || gray != raw && !cancellationBar(raw, width, height, staff, boundary)) return List.of();
        int left = Math.round(boundary - .3f * gap), right = Math.round(firstHead - .1f * gap);
        int top = Math.round(staff.top - 2.6f * gap), bottom = Math.round(staff.bottom + 2.6f * gap);
        int w = right - left, h = bottom - top;
        if (left < 0 || right >= width || top < 0 || bottom >= height || w <= 0 || h <= 0
                || h > 10 * gap || !CourtesyCancellation.prepayRawNaturalAttempt(budget, w, h, 0, gap)) return List.of();
        byte[] ink = new byte[w*h];
        int reach = Math.round(gap * .24f) * width;
        for (int y = top; y < bottom; y++) {
            float line = (y - staff.top) / gap;
            boolean onRule = line > -.2f && line < 4.2f && Math.abs(line - Math.round(line)) <= .2f;
            if (onRule) {
                int dark = 0;
                for (int x = left; x < right; x++) if ((gray[y*width+x] & 255) <= 178) dark++;
                onRule = dark >= .6f * w;
            }
            for (int x = left; x < right; x++) {
                int p = y * width + x;
                if ((gray[p] & 255) <= 178 && (!onRule
                        || (gray[p-reach] & 255) <= 178 && (gray[p+reach] & 255) <= 178))
                    ink[(y-top)*w+x-left] = OmrMeasurePostProcessor.SYMBOL;
            }
        }
        List<SignatureGlyph> run = new ArrayList<>();
        for (var part : ComponentExtraction.findComponents(ink, w, h, OmrMeasurePostProcessor.SYMBOL)) {
            if (part.area() < .1f * gap * gap) continue;
            int dx = part.maxX() - part.minX() + 1, dy = part.maxY() - part.minY() + 1;
            if (run.size() >= count || dx < .34f * gap || dx > 1.35f * gap
                    || dy < 1.8f * gap || dy > 3.7f * gap) return List.of();
            var seed = new Component(part.area(), left+part.minX(), left+part.maxX(),
                    top+part.minY(), top+part.maxY(), left+(part.minX()+part.maxX())*.5f,
                    top+(part.minY()+part.maxY())*.5f);
            var body = CourtesyCancellation.rawCourtesyNaturalBody(gray, width, height, seed, gap, budget);
            if (body == null) return List.of();
            if (gray != raw) {
                var other = CourtesyCancellation.rawCourtesyNaturalBody(raw, width, height, seed, gap, budget);
                if (other == null || Math.abs(body.pitchY() - other.pitchY()) > .2f * gap) return List.of();
            }
            run.add(new SignatureGlyph(body.component().centerX(), ScoreNoteEvent.ACCIDENTAL_NATURAL,
                    body.pitchY(), body.component()));
        }
        if (run.size() != count) return List.of();
        run.sort(Comparator.comparingDouble(SignatureGlyph::x));
        if (Math.abs(run.get(0).printedBody().minX() - boundary) > .45f * gap
                || firstHead - run.get(count-1).printedBody().maxX() < 1.2f * gap) return List.of();
        // A following key or local accidental has its own ink between
        // the cancellation and the first head. Never discard that context.
        int tail = Math.round(run.get(count-1).printedBody().maxX() + .2f * gap);
        for (int y = top; y < bottom; y++) {
            float line = (y - staff.top) / gap;
            if (line > -.2f && line < 4.2f && Math.abs(line - Math.round(line)) <= .2f) continue;
            for (int x = tail; x < right; x++)
                if ((gray[y*width+x] & 255) < 170 || (raw[y*width+x] & 255) < 170) return List.of();
        }
        var proof = CourtesyCancellation.cancellationEvidence(labels, gray, width, height, run, staff, candidates);
        if (!proof.cancels(prior)) return List.of();
        int[] order = prior > 0 ? TieKeyOrder.SHARPS : TieKeyOrder.FLATS;
        for (int i = 0; i < count; i++) if (proof.pitchClasses().get(i) != order[i]) return List.of();
        return run;
    }

    static boolean cancellationBar(byte[] gray, int width, int height,
            Staff staff, float boundary) {
        for (int x = Math.max(0, Math.round(boundary - staff.gap * .6f));
                x <= Math.min(width - 1, Math.round(boundary + staff.gap * .6f));
                x++) if (fullStaffRule(gray, width, height, x, staff, 205)) return true;
        return false;
    }

    /**
     * A mixed cancellation run can follow a single printed measure bar. Its two glyph families must
     * retain their musical fourth/fifth order.
     */
    static List<SignatureGlyph> singleBarCancellationRun(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<SignatureGlyph> glyphs,
            Map<AccidentalCandidate, Float> recognized,
            Staff staff,
            float boundary,
            float firstHead) {
        if (glyphs.size() < 2 || glyphs.size() > 14 || gray == null) return List.of();
        int split = 0;
        while (split < glyphs.size()
                && glyphs.get(split).accidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL) split++;
        if (split == 0 || split > 7 || split == glyphs.size() || glyphs.size() - split > 7)
            return List.of();
        int family = glyphs.get(split).accidental();
        if (family != ScoreNoteEvent.ACCIDENTAL_FLAT && family != ScoreNoteEvent.ACCIDENTAL_SHARP)
            return List.of();
        if (glyphs.get(0).x() - boundary < -staff.gap * .12f
                || glyphs.get(0).x() - boundary > staff.gap * 2
                || firstHead - glyphs.get(glyphs.size() - 1).x() < staff.gap) return List.of();
        if (!cancellationBar(gray, width, height, staff, boundary)) return List.of();
        float first = Float.NaN, previous = Float.NaN;
        for (int i = 0; i < glyphs.size(); i++) {
            var glyph = glyphs.get(i);
            if (i >= split && glyph.accidental() != family) return List.of();
            if (i > 0) {
                float dx = glyph.x() - glyphs.get(i - 1).x();
                if (dx < staff.gap * .5f || dx > staff.gap * (i == split ? 2.6f : 1.85f))
                    return List.of();
            }
            AccidentalCandidate owner = null;
            for (var entry : recognized.entrySet())
                if (Math.abs(entry.getValue() - glyph.x()) < staff.gap * .1f) {
                    owner = entry.getKey();
                    break;
                }
            if (owner == null) return List.of();
            // A proved cancellation run can use compact engraving, but its final
            // glyph must leave clear ink separation before the first sounding head.
            if (i + 1 == glyphs.size() && firstHead - owner.component().maxX() < staff.gap * .75f)
                return List.of();
            float y =
                    i < split
                            ? owner.component().centerY()
                            : family == ScoreNoteEvent.ACCIDENTAL_FLAT
                                    ? AccidentalPitchCenters.flatPitchCenter(labels, width, owner, staff.pitchGap)
                                    : AccidentalPitchCenters.sharpPitchCenter(
                                            labels, width, height, owner, staff.pitchGap);
            if (!Float.isFinite(y)) return List.of();
            if (i == 0) first = y;
            else {
                float steps = ((i == split ? first : previous) - y) * 2 / staff.pitchGap;
                int rounded = Math.round(steps);
                int expected =
                        i < split
                                ? (family == ScoreNoteEvent.ACCIDENTAL_FLAT ? 4 : 3)
                                : i == split
                                        ? (family == ScoreNoteEvent.ACCIDENTAL_FLAT ? 3 : 4)
                                        : (family == ScoreNoteEvent.ACCIDENTAL_FLAT ? 3 : 4);
                if (Math.abs(steps - rounded) > .55f || Math.floorMod(rounded, 7) != expected)
                    return List.of();
            }
            previous = y;
        }
        return glyphs;
    }

    static boolean separatedReplacement(List<SignatureGlyph> glyphs, List<SignatureGlyph> run,
            int prior, float gap, float firstHead) {
        int count = run.size(), naturals = Math.abs(prior);
        if (naturals < 1 || naturals > 7 || count < naturals + (naturals == 1 ? 1 : 2) || count - naturals > 7
                || count >= glyphs.size() || !Float.isFinite(firstHead)
                || glyphs.get(count).x() - run.get(count - 1).x() <= gap * 1.85f
                || firstHead - glyphs.get(glyphs.size() - 1).x() >= gap
                || firstHead - glyphs.get(count).x() > gap * 2.25f) return false;
        for (int i = 0; i < count; i++) {
            if (run.get(i) != glyphs.get(i)) return false;
            if (i < naturals && run.get(i).accidental() != ScoreNoteEvent.ACCIDENTAL_NATURAL) return false;
        }
        return run.get(naturals).accidental() == (prior < 0
                ? ScoreNoteEvent.ACCIDENTAL_SHARP : ScoreNoteEvent.ACCIDENTAL_FLAT);
    }

    static boolean hasDoubleBar(
            byte[] labels, byte[] gray, int width, int height, float boundaryX, Staff staff) {
        return doubleBarRightRail(labels, gray, width, height, boundaryX, staff) >= 0;
    }

    static int doubleBarRightRail(
            byte[] labels, byte[] gray, int width, int height, float boundaryX, Staff staff) {
        int left = Math.max(0, Math.round(boundaryX - staff.gap * 1.1f));
        int right = Math.min(width - 1, Math.round(boundaryX + staff.gap * 1.1f));
        int top = Math.max(0, Math.round(staff.top - staff.gap * .3f));
        int bottom = Math.min(height - 1, Math.round(staff.bottom + staff.gap * .3f));
        int groups = 0;
        boolean previous = false;
        // Two unrelated shafts spanning the search window are not a double bar.
        int lastStrong = -10000;
        for (int x = left; x <= right; x++) {
            int ink = 0;
            for (int y = top; y <= bottom; y++)
                if (labels[y * width + x] == OmrMeasurePostProcessor.STEM_OR_REST
                        || gray != null && (gray[y * width + x] & 0xff) < 180) ink++;
            boolean strong = ink >= (bottom - top + 1) * .72f;
            if (strong && !previous) groups = x - lastStrong <= staff.gap * .6f ? groups + 1 : 1;
            if (strong) lastStrong = x;
            if (groups >= 2) return x;
            previous = strong;
        }
        // Thin faded bars can lose their semantic stem labels. Require two
        // separate raw columns crossing every staff space, not just the rules
        // or the shorter parallel spines of a sharp.
        for (int threshold : new int[] {205, 225}) {
            groups = 0;
            previous = false;
            lastStrong = -10000;
            for (int x = left; x <= right; x++) {
                boolean strong = fullStaffRule(gray, width, height, x, staff, threshold);
                if (strong && !previous)
                    groups = x - lastStrong <= staff.gap * .6f ? groups + 1 : 1;
                if (strong) lastStrong = x;
                if (groups >= 2) return x;
                previous = strong;
            }
        }
        return -1;
    }
}
