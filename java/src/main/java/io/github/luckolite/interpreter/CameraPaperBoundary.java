// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/** Blanks a dark surround only when all four edges of a nearly front-on bright sheet are visible. */
final class CameraPaperBoundary {
    private static final int GRID = 128;
    private static final int LAST = GRID - 1;
    private static final int FIRST_SAMPLE = 35;
    private static final int SAMPLE_COUNT = 29;
    private static final int PEAKS = 3;
    private static final int MAX_DEPTH = 35;
    private static final double MAX_SLOPE = .115;
    private static final double MARGIN = 2.25;
    private static final double WHOLE_MEASURE_MARGIN = .75;
    private static final double POSITION_TOLERANCE = .003;
    private static final double STAFF_BAND_HEIGHT = .025;
    private static final double ALTERNATE_FRAME_ANGLE = Math.toRadians(16);
    private static final double COMPLETE_EDGE_FRAME_ANGLE = Math.toRadians(24);
    private static final double STRONG_SOURCE_ROLL = .52;
    private static final double MAX_ROLL_DISAGREEMENT = .42;

    // Reject rectification when too little notation survived the transform.
    static final int MIN_RECTIFIED_NOTES = 12;
    static final int MIN_RECTIFIED_MEASURES = 2;

    static boolean acceptsRectified(ScorePageInterpretation score) {
        return score != null && score.notes().size() >= MIN_RECTIFIED_NOTES
                && score.measures().size() >= MIN_RECTIFIED_MEASURES;
    }

    private final Edge[] edges;
    private final int tightSide;
    private final boolean geometryRetry;

    private CameraPaperBoundary(Edge[] edges) {
        this(edges, -1);
    }

    private CameraPaperBoundary(Edge[] edges, int tightSide) {
        this(edges, tightSide, false);
    }

    private CameraPaperBoundary(Edge[] edges, int tightSide, boolean geometryRetry) {
        this.edges = edges;
        this.tightSide = tightSide;
        this.geometryRetry = geometryRetry;
    }

    static CameraPaperBoundary detect(byte[] gray, int width, int height) {
        if (width < 512 || height < 512 || gray.length != (long) width * height) return null;
        int[][] grid = sample(gray, width, height);
        Edge[] edges = new Edge[4];
        int present = 0;
        for (int side = 0; side < 4; side++) {
            var edge = findEdge(grid, side);
            if (edge == null) continue;
            if (Math.abs(edge.slope()) > MAX_SLOPE || edge.at(0) < -1 || edge.at(LAST) < -1
                    || edge.at(0) > MAX_DEPTH || edge.at(LAST) > MAX_DEPTH) return null;
            edges[side] = edge;
            present++;
        }
        if (present == 4) {
            if (edges[0].at(64) + edges[1].at(64) > 48 || edges[2].at(64) + edges[3].at(64) > 48)
                return null;
            return new CameraPaperBoundary(edges);
        }
        return present == 2 && corroboratesClippedCorner(grid, edges) ? new CameraPaperBoundary(edges) : null;
    }

    /** Confirm two perpendicular visible edges without inventing boundaries at clipped image sides. */
    private static boolean corroboratesClippedCorner(int[][] grid, Edge[] edges) {
        int horizontal = edges[0] == null ? 1 : 0;
        int vertical = edges[2] == null ? 3 : 2;
        if (edges[horizontal] == null || edges[vertical] == null) return false;
        for (int side : new int[] {horizontal, vertical}) {
            var alternate = smoothPaperEdge(grid, side);
            if (alternate == null || Math.abs(alternate.at(FIRST_SAMPLE) - edges[side].at(FIRST_SAMPLE)) > 1.8
                    || Math.abs(alternate.at(FIRST_SAMPLE + 2 * (SAMPLE_COUNT - 1))
                            - edges[side].at(FIRST_SAMPLE + 2 * (SAMPLE_COUNT - 1))) > 1.8) return false;
        }
        Edge across = edges[horizontal], upright = edges[vertical];
        if (horizontal == 1) across = new Edge(-across.slope(), LAST - across.intercept());
        if (vertical == 3) upright = new Edge(-upright.slope(), LAST - upright.intercept());
        var corner = intersection(across, upright);
        int x = (int) Math.round(corner.x() * GRID - .5), y = (int) Math.round(corner.y() * GRID - .5);
        if (x < 4 || x > LAST - 4 || y < 4 || y > LAST - 4) return false;
        int inwardX = vertical == 2 ? 1 : -1, inwardY = horizontal == 0 ? 1 : -1;
        for (int distance : new int[] {5, 9}) {
            int xx = x + inwardX * distance, yy = y + inwardY * distance;
            int inside = grid[yy][xx];
            if (inside < 145 || inside - grid[y - inwardY * 3][xx] < 28
                    || inside - grid[yy][x - inwardX * 3] < 28) return false;
        }
        // The page is still visible at the opposite image edges. A missing transition
        // in textured background is weaker evidence than a bright cropped paper edge.
        int farX = vertical == 2 ? LAST - 1 : 1;
        int farY = horizontal == 0 ? LAST - 1 : 1;
        for (int at : new int[] {42, 58, 74})
            if (grid[at][farX] < 145 || grid[farY][at] < 145) return false;
        return true;
    }

    private boolean isClippedFrame() {
        return edges[0] == null || edges[1] == null || edges[2] == null || edges[3] == null;
    }

    /** A patterned surround can generate both staff and head labels. For a nearly
     * frontal sheet, require those labels outside four independently fitted
     * paper edges as well as real printed notation inside them. */
    static CameraPerspective clutteredFrame(byte[] labels, byte[] gray, int width, int height) {
        if (width < 512 || height < width * 1.15 || height > width * 1.7) return null;
        int heads = 0, rules = 0, sides = 0;
        for (int y = 0; y < 256; y++) {
            int row = (int) ((y + .5) * height / 256) * width;
            for (int x = 0; x < 192; x++) {
                if (y >= 5 && y < 251 && x == 4) x = 188;
                byte label = labels[row + (int) ((x + .5) * width / 192)];
                if (label == OmrMeasurePostProcessor.STAFF) rules++;
                if (label == OmrMeasurePostProcessor.NOTEHEAD) {
                    heads++;
                    sides |= y < 5 ? 1 : y >= 251 ? 2 : x < 4 ? 4 : 8;
                }
            }
        }
        if (heads < 60 || rules < 80 || Integer.bitCount(sides) < 3) return null;
        int[][] grid = sample(gray, width, height);
        Edge[] edges = new Edge[4];
        for (int side = 0; side < 4; side++) {
            var edge = smoothPaperEdge(grid, side);
            if (edge == null || Math.abs(edge.slope()) > .135
                    || Math.min(edge.at(0), edge.at(LAST)) < .25
                    || Math.max(edge.at(0), edge.at(LAST)) > 26) return null;
            edges[side] = edge;
        }
        var corners = paperCorners(edges[0], edges[1], edges[2], edges[3]);
        var frame = CameraPerspective.checkedCorners(corners[0], corners[1], corners[2], corners[3]);
        if (frame == null) return null;
        int interiorHeads = 0, interiorRules = 0, exteriorHeads = 0, exteriorRules = 0;
        for (int y = 0; y < 256; y++) {
            int row = (int) ((y + .5) * height / 256) * width;
            double gy = (y + .5) * GRID / 256 - .5;
            for (int x = 0; x < 192; x++) {
                int pos = row + (int) ((x + .5) * width / 192);
                byte label = labels[pos];
                if (label != OmrMeasurePostProcessor.STAFF && label != OmrMeasurePostProcessor.NOTEHEAD)
                    continue;
                double gx = (x + .5) * GRID / 192 - .5;
                double margin = Math.min(Math.min(gy - edges[0].at(gx), LAST - gy - edges[1].at(gx)),
                        Math.min(gx - edges[2].at(gy), LAST - gx - edges[3].at(gy)));
                if (margin < -1) {
                    if (label == OmrMeasurePostProcessor.STAFF) exteriorRules++;
                    else exteriorHeads++;
                } else if (margin > 5 && (gray[pos] & 255) < 180) {
                    if (label == OmrMeasurePostProcessor.STAFF) interiorRules++;
                    else interiorHeads++;
                }
            }
        }
        if (interiorHeads < 200 || interiorRules < 500 || exteriorHeads < 90 || exteriorRules < 100)
            return null;
        // Keep the paper edge itself out of the resampled label plane.
        double pad = 1.25 / GRID;
        return CameraPerspective.checkedCorners(frame.source(pad, pad), frame.source(1-pad, pad),
                frame.source(1-pad, 1-pad), frame.source(pad, 1-pad));
    }

    /** Average along the edge to suppress fabric texture. A shadowed margin
     * can still show a strong step followed by a smooth paper plateau. */
    private static Edge smoothPaperEdge(int[][] grid, int side) {
        final int first = 24, count = 41;
        int[][] depths = new int[count][PEAKS], strengths = new int[count][PEAKS];
        int[] tone = new int[34];
        int textured = 0;
        for (int i = 0; i < count; i++) {
            int along = first + i * 2;
            for (int depth = 0; depth < tone.length; depth++) {
                int sum = 0;
                for (int dx = -3; dx <= 3; dx++) sum += gridPixel(grid, side, along + dx, depth);
                tone[depth] = (sum + 3) / 7;
            }
            int minimum = 255, maximum = 0;
            for (int dx = -3; dx <= 3; dx++) {
                int value = gridPixel(grid, side, along + dx, 0);
                minimum = Math.min(minimum, value);
                maximum = Math.max(maximum, value);
            }
            if (maximum - minimum >= 6) textured++;
            for (int depth = 2; depth <= 28; depth++) {
                int step = tone[depth + 1] - tone[depth - 1];
                if (step < 17) continue;
                int lo = 255, hi = 0, paper = 0, background = 0;
                for (int d = 1; d <= 5; d++) {
                    int value = tone[depth + d];
                    lo = Math.min(lo, value);
                    hi = Math.max(hi, value);
                    paper += value;
                    if (d <= depth && d <= 4) background += tone[depth - d];
                }
                int outside = background / Math.min(depth, 4);
                int contrast = paper / 5 - outside;
                // Prefer the outer transition over a stronger illumination step
                // further inside the same sheet.
                if (depths[i][0] != 0 && depth > depths[i][0] + 2) break;
                if (lo < 109 || hi - lo > 20 || contrast < 29 || step + contrast <= strengths[i][0])
                    continue;
                depths[i][0] = depth;
                strengths[i][0] = step + contrast;
            }
        }
        return textured < 10 ? null : fitEdge(new EdgeTransitions(depths, strengths), .15, first, 0, 33, 68);
    }

    static CameraPerspective perspective(byte[] gray, int width, int height) {
        return perspective(gray, width, height, null);
    }

    static CameraPerspective perspective(byte[] gray, int width, int height, DistantSheet.Probe probe) {
        if (width < 512 || height < 512 || gray.length != (long) width * height) return null;
        var portrait = height >= 1.15 * width ? portraitPerspective(gray, width, height) : null;
        return portrait != null ? portrait : DistantPaperOutline.detect(gray, width, height, probe);
    }

    private static CameraPerspective portraitPerspective(byte[] gray, int width, int height) {
        int[][] grid = sample(gray, width, height);
        Edge top = findEdge(grid, 0);
        Edge bottom = findEdge(grid, 1);
        Edge left = findEdge(grid, 2);
        Edge right = findEdge(grid, 3);
        CameraPerspective standard = perspective(top, bottom, left, right, width, height);
        if (standard != null) return standard;
        var croppedFlat = openShortEdgeCrop(grid, width, height, top, bottom, left, right);
        if (croppedFlat != null) return croppedFlat;
        int known = 0;
        boolean steep = false;
        for (Edge edge : new Edge[]{top, bottom, left, right}) {
            if (edge == null) continue;
            known++;
            steep |= Math.abs(edge.slope()) >= .42;
        }
        if (known < 2 || known == 4 && !steep) return rolledPaper(grid, gray, width, height);
        // A strongly rolled view can push a real border past the ordinary
        // depth or slope window. Retry only after finding other paper edges.
        top = findEdge(grid, 0, 47, .70);
        bottom = findEdge(grid, 1, 47, .70);
        left = findEdge(grid, 2, 47, .70);
        right = findEdge(grid, 3, 47, .70);
        // In a compound view, a short diagonal border may occupy mostly one
        // side of the photo. Only widen sampling when its other three edges
        // already anchor the sheet.
        if (left != null && right != null) {
            if (top == null && bottom != null) top = findEdge(grid, 0, 52, .84, 19, 45);
            else if (bottom == null && top != null) bottom = findEdge(grid, 1, 52, .84, 19, 45);
        }
        CameraPerspective expanded = perspective(top, bottom, left, right, width, height);
        return expanded != null ? expanded : rolledPaper(grid, gray, width, height);
    }

    /** A substantially framed, nearly flat sheet can run all the way to one short image edge. */
    private static CameraPerspective openShortEdgeCrop(int[][] grid, int width, int height,
            Edge top, Edge bottom, Edge left, Edge right) {
        if ((top == null) == (bottom == null) || left == null || right == null) return null;
        boolean croppedTop = top == null;
        Edge far = croppedTop ? bottom : top;
        if (Math.abs(far.slope()) > .09 || Math.abs(left.slope()) > .09 || Math.abs(right.slope()) > .09
                || far.at(GRID / 2) < 4 || far.at(GRID / 2) > 27) return null;
        for (int sample : new int[]{2, 6, 10}) {
            int y = croppedTop ? sample : LAST - sample;
            int l = (int) Math.ceil(left.at(y)), r = (int) Math.floor(LAST - right.at(y));
            if (l < 7 || r > LAST - 7 || r - l < GRID * .60 || r - l > GRID * .88) return null;
            int inside = Math.min(grid[y][(2 * l + r) / 3], grid[y][(l + 2 * r) / 3]);
            int outside = Math.max(grid[y][l - 4], grid[y][r + 4]);
            if (inside < 155 || inside - outside < 48) return null;
        }
        var boundary = new Edge(0, -.5);
        var corners = paperCorners(croppedTop ? boundary : top, croppedTop ? bottom : boundary, left, right);
        var frame = CameraPerspective.checkedCorners(corners[0], corners[1], corners[2], corners[3]);
        if (frame == null) return null;
        double pad = 1.25 / GRID;
        double y0 = croppedTop ? 0 : pad, y1 = croppedTop ? 1 - pad : 1;
        int outputHeight = Math.max(1, (int) Math.round(height * (1 - far.at(GRID * .5) / GRID)));
        return CameraPerspective.distantSheet(frame.source(pad, y0), frame.source(1 - pad, y0),
                frame.source(1 - pad, y1), frame.source(pad, y1), outputHeight);
    }

    /** Prove a bright paper interior and four edges before widening the search for strong roll. */
    private static CameraPerspective rolledPaper(int[][] grid, byte[] gray, int width, int height) {
        // Printed ink can occupy the center cell even on clearly bright paper.
        int[] interiorTones = new int[9];
        int sample = 0;
        for (int y = 63; y <= 65; y++)
            for (int x = 63; x <= 65; x++) interiorTones[sample++] = grid[y][x];
        Arrays.sort(interiorTones);
        int interior = interiorTones[4];
        if (interior < 145
                || interior - grid[8][8] < 28 || interior - grid[8][119] < 28
                || interior - grid[119][8] < 28 || interior - grid[119][119] < 28) return null;
        var directProposal = new PaperProposal(true);
        CameraPerspective direct = rolledEdges(grid, width, height, directProposal);
        if (direct != null) return direct;

        // The original frame can show a complete edge on too few scan rows or
        // columns when the page rolls far enough. Refit in both bounded orientations.
        var positiveProposal = new PaperProposal(false);
        var negativeProposal = new PaperProposal(false);
        CameraPerspective positive = rotatedPaper(
                grid, width, height, ALTERNATE_FRAME_ANGLE, 4, positiveProposal);
        CameraPerspective negative = rotatedPaper(
                grid, width, height, -ALTERNATE_FRAME_ANGLE, 4, negativeProposal);
        PaperProposal widerPositive = null;
        PaperProposal widerNegative = null;
        if (positive == null && negative == null) {
            widerPositive = new PaperProposal(false, true);
            widerNegative = new PaperProposal(false, true);
            // A steep pitch can leave the short paper edges difficult to sample after
            // the first reorientation. A wider turn requires every source witness.
            positive = rotatedPaper(grid, width, height, COMPLETE_EDGE_FRAME_ANGLE, 5, widerPositive);
            negative = rotatedPaper(grid, width, height, -COMPLETE_EDGE_FRAME_ANGLE, 5, widerNegative);
        }
        if (positive == null && negative == null) {
            // A complete proposal can miss a physical size floor by a fraction of
            // one grid sample. Refit the original pixels before applying that same gate.
            positive = refineRotatedPaper(grid, gray, width, height, ALTERNATE_FRAME_ANGLE, positiveProposal);
            negative = refineRotatedPaper(grid, gray, width, height, -ALTERNATE_FRAME_ANGLE, negativeProposal);
        }
        if (positive != null || negative != null)
            return positive == null ? negative : negative == null ? positive : null;
        if (directProposal.corners != null && !directProposal.ambiguous) {
            var sheared = refinePaperCorners(gray, width, height, grid,
                    RotatedFrame.of(0, height / (double) width), directProposal.corners);
            if (sheared != null) return sheared;
        }
        if (directProposal.unordered != null && !directProposal.unorderedAmbiguous) {
            var oriented = orientPaperOutline(gray, width, height, grid, directProposal.unordered,
                    0, directProposal.unorderedRequiresCompleteBorder, false);
            if (oriented != null) return oriented;
        }
        var foreshortened = directProposal.foreshortened;
        if (foreshortened != null && !directProposal.foreshortenedAmbiguous) {
            int railGap = foreshortened.railGap();
            var oriented = orientPaperOutline(
                    gray, width, height, grid, foreshortened.corners(), railGap, railGap == 3, false);
            if (oriented != null) return oriented;
        }
        var oriented = orientRotatedOutline(gray, width, height, grid, positiveProposal, negativeProposal);
        return oriented != null || widerPositive == null ? oriented
                : orientRotatedOutline(gray, width, height, grid, widerPositive, widerNegative);
    }

    private static CameraPerspective rolledEdges(int[][] grid, int width, int height, PaperProposal proposal) {
        Edge top = findEdge(grid, 0, 61, 1.05, 17, 47);
        Edge bottom = findEdge(grid, 1, 61, 1.05, 17, 47);
        Edge left = findEdge(grid, 2, 61, 1.05, 17, 47);
        Edge right = findEdge(grid, 3, 61, 1.05, 17, 47);
        if (top != null && bottom != null && left != null && right != null) {
            double rollX = (top.slope() - bottom.slope()) * height / (2.0 * width);
            double rollY = (left.slope() - right.slope()) * width / (2.0 * height);
            if (rollX * rollY < 0 && Math.min(Math.abs(rollX), Math.abs(rollY)) >= .23
                    && Math.abs(rollX + rollY) <= .15) {
                CameraPerspective ordinaryRoll = perspective(top, bottom, left, right, width, height);
                if (ordinaryRoll != null) return ordinaryRoll;
            }
        }
        return steepPaper(grid, width, height, proposal);
    }

    private record ForeshortenedOutline(CameraPerspective.Point[] corners, int railGap) {}

    private enum OutlineProof { SHORT_FLANK, TRANSPOSED, LEVEL_BORDER_REFIT, NEARLY_LEVEL, STANDARD, SIGNED }

    private static final class PaperProposal {
        private final boolean sourceFrame;
        private final boolean widerFrame;
        private CameraPerspective.Point[] corners;
        private CameraPerspective.Point[] unordered;
        private ForeshortenedOutline foreshortened;
        private boolean ambiguous;
        private OutlineProof outlineProof;
        private boolean unorderedRequiresCompleteBorder;
        private boolean unorderedAmbiguous;
        private boolean foreshortenedAmbiguous;

        PaperProposal(boolean sourceFrame) {
            this(sourceFrame, false);
        }

        PaperProposal(boolean sourceFrame, boolean widerFrame) {
            this.sourceFrame = sourceFrame;
            this.widerFrame = widerFrame;
        }

        void record(CameraPerspective.Point[] candidate, OutlineProof proof) {
            if (corners == null) {
                corners = candidate;
                outlineProof = proof;
            } else if (!sourceFrame && Arrays.equals(corners, candidate)) {
                if (proof.compareTo(outlineProof) > 0) outlineProof = proof;
            } else {
                ambiguous = true;
            }
        }

        void recordUnordered(CameraPerspective.Point[] candidate, boolean requireCompleteBorder) {
            if (unordered == null) {
                unordered = candidate;
                unorderedRequiresCompleteBorder = requireCompleteBorder;
            } else {
                unorderedAmbiguous = true;
            }
        }

        void recordForeshortened(CameraPerspective.Point[] candidate, int railGap) {
            if (foreshortened == null) foreshortened = new ForeshortenedOutline(candidate, railGap);
            else foreshortenedAmbiguous = true;
        }
    }

    private static CameraPerspective steepPaper(int[][] grid, int width, int height, PaperProposal proposal) {
        // At strong roll the geometric sides occupy disjoint sections of the scan.
        // The neighboring side can otherwise win an independent scan with longer support.
        Edge[][] edges = new Edge[2][4];
        EdgeTransitions[] transitionsBySide = new EdgeTransitions[4];
        for (int side = 0; side < 4; side++) {
            var transitions = edgeTransitions(grid, side, 70, 9, 55);
            transitionsBySide[side] = transitions;
            int sign = side == 0 || side == 3 ? 1 : -1;
            edges[0][side] = fitEdge(transitions, 1.30, 9, sign, 15, 30);
            edges[1][side] = fitEdge(transitions, 1.30, 9, -sign, 15, 30);
        }
        PaperProposal wider = proposal != null && proposal.widerFrame ? proposal : null;
        if (wider != null) proposal = null;
        PaperProposal sourceOnly = proposal != null && proposal.sourceFrame ? proposal : null;
        CameraPerspective positive = provedSteepPaper(grid, edges[0], width, height, false, false, proposal);
        CameraPerspective negative = provedSteepPaper(grid, edges[1], width, height, false, false, proposal);
        if (positive == null && negative == null) {
            positive = steepPaperWithLevelEdge(grid, transitionsBySide, edges[0], width, height, proposal);
            negative = steepPaperWithLevelEdge(grid, transitionsBySide, edges[1], width, height, proposal);
        }
        if (positive == null && negative == null) {
            positive = steepPaperWithTransposedEdge(grid, transitionsBySide, edges[0], true, width, height, proposal);
            negative = steepPaperWithTransposedEdge(grid, transitionsBySide, edges[1], false, width, height, proposal);
        }
        if (positive == null && negative == null && proposal != null && !proposal.sourceFrame
                && proposal.corners == null) {
            recordOutlineWithReversedShortEdge(grid, transitionsBySide, edges[0], edges[1], width, height, proposal);
            recordOutlineWithReversedShortEdge(grid, transitionsBySide, edges[1], edges[0], width, height, proposal);
            if (proposal.corners == null) {
                recordOutlineWithShortFlank(grid, transitionsBySide, edges[0], width, height, proposal);
                recordOutlineWithShortFlank(grid, transitionsBySide, edges[1], width, height, proposal);
            }
        }
        if (positive == null && negative == null && sourceOnly != null) {
            recordForeshortenedOutline(grid, transitionsBySide, edges[0], width, height, sourceOnly);
            recordForeshortenedOutline(grid, transitionsBySide, edges[1], width, height, sourceOnly);
            if (sourceOnly.corners == null && sourceOnly.unordered == null && sourceOnly.foreshortened == null) {
                recordOutlineWithVerticalFlank(grid, transitionsBySide, edges[0], width, height, sourceOnly);
                recordOutlineWithVerticalFlank(grid, transitionsBySide, edges[1], width, height, sourceOnly);
                if (sourceOnly.unordered == null) {
                    recordOutlineWithConvergingFlanks(grid, transitionsBySide, edges[0], edges[1],
                            width, height, sourceOnly);
                    recordOutlineWithConvergingFlanks(grid, transitionsBySide, edges[1], edges[0],
                            width, height, sourceOnly);
                }
            }
        }
        if (positive == null && negative == null && wider != null) {
            recordWiderOutline(grid, transitionsBySide, edges[0], edges[1], width, height, wider);
            recordWiderOutline(grid, transitionsBySide, edges[1], edges[0], width, height, wider);
        }
        return positive == null ? negative : negative == null ? positive : null;
    }

    private static void recordWiderOutline(int[][] grid, EdgeTransitions[] transitions, Edge[] edges,
            Edge[] alternate, int width, int height, PaperProposal proposal) {
        if (edges[0] != null || edges[1] != null || edges[2] == null || edges[3] == null
                || Math.min(Math.abs(edges[2].slope()), Math.abs(edges[3].slope())) < .55
                || alternate[0] == null || alternate[1] == null) return;
        int levelSide = Math.abs(alternate[0].slope()) < Math.abs(alternate[1].slope()) ? 0 : 1;
        var weak = alternate[levelSide];
        var steep = alternate[1 - levelSide];
        if (Math.abs(steep.slope()) < .16 || Math.abs(steep.slope()) > .32
                || Math.abs(weak.slope()) < .04 || Math.abs(weak.slope()) > .08) return;
        var level = fitEdge(transitions[levelSide], .08, 9, 0, 15, 30);
        if (level == null || Math.abs(level.slope()) < .04 || Math.abs(level.slope()) > .08
                || level.slope() * steep.slope() >= 0 || Math.abs(level.slope() - weak.slope()) > .025) return;
        var candidate = edges.clone();
        candidate[levelSide] = level;
        candidate[1 - levelSide] = steep;
        if (!projectiveConvergence(candidate[0], candidate[1], candidate[2], candidate[3], width, height)) return;
        var outline = paperCorners(candidate[0], candidate[1], candidate[2], candidate[3]);
        if (minimumSideWitnesses(grid, outline) == 5) proposal.record(outline, OutlineProof.STANDARD);
    }

    /** In the alternate frame, strong convergence can reverse the pitch of one short edge. */
    private static void recordOutlineWithReversedShortEdge(int[][] grid, EdgeTransitions[] transitions,
            Edge[] edges, Edge[] reversed, int width, int height, PaperProposal proposal) {
        if (edges[2] == null || edges[3] == null
                || Math.min(Math.abs(edges[2].slope()), Math.abs(edges[3].slope())) < .55
                || edges[0] != null || edges[1] != null) return;
        int levelSide = reversed[0] == null || Math.abs(reversed[0].slope()) <= .08 ? 0 : 1;
        var slanted = reversed[1 - levelSide];
        var weak = reversed[levelSide];
        if (slanted == null || Math.abs(slanted.slope()) < .16 || Math.abs(slanted.slope()) > .32
                || weak != null && Math.abs(weak.slope()) > .08) return;
        var level = fitEdge(transitions[levelSide], .08, 9, 0, 15, 30);
        if (level == null || Math.abs(level.slope()) > .08) return;
        // A shallow edge can switch signs under sampling. Only defer it with
        // a second signed observation and an independent near-zero refit.
        boolean needsBorderRefit = slanted.slope() * level.slope() <= 0;
        if (needsBorderRefit && (weak == null || Math.abs(level.slope()) > .03)
                || !needsBorderRefit && weak != null) return;
        var candidate = edges.clone();
        candidate[levelSide] = level;
        candidate[1 - levelSide] = slanted;
        if (!projectiveConvergence(candidate[0], candidate[1], candidate[2], candidate[3], width, height)) return;
        var outline = paperCorners(candidate[0], candidate[1], candidate[2], candidate[3]);
        if (minimumSideWitnesses(grid, outline) == 5)
            proposal.record(outline, needsBorderRefit ? OutlineProof.LEVEL_BORDER_REFIT : OutlineProof.NEARLY_LEVEL);
    }

    /** Severe compound tilt can steepen a flank while leaving an adjacent short edge almost level. */
    private static void recordOutlineWithShortFlank(int[][] grid, EdgeTransitions[] transitions,
            Edge[] edges, int width, int height, PaperProposal proposal) {
        if ((edges[0] == null) == (edges[1] == null) || (edges[2] == null) == (edges[3] == null)) return;
        int shortEdge = edges[0] == null ? 0 : 1;
        int flank = edges[2] == null ? 2 : 3;
        var oppositeShort = edges[1 - shortEdge];
        var oppositeFlank = edges[5 - flank];
        if (Math.abs(oppositeShort.slope()) < .11 || Math.abs(oppositeShort.slope()) > .26
                || Math.abs(oppositeFlank.slope()) < .85 || Math.abs(oppositeFlank.slope()) > 1.15) return;
        var steep = fitEdge(transitions[flank], 1.55, 9, oppositeFlank.slope() > 0 ? -1 : 1, 15, 30);
        if (steep == null || Math.abs(steep.slope()) <= 1.30 || Math.abs(steep.slope()) > 1.55) return;
        var level = fitEdge(transitions[shortEdge], .08, 9, 0, 15, 30);
        if (level == null || Math.abs(level.slope()) > .08 || level.slope() * oppositeShort.slope() <= 0) return;
        var candidate = edges.clone();
        candidate[flank] = steep;
        candidate[shortEdge] = level;
        if (!projectiveConvergence(candidate[0], candidate[1], candidate[2], candidate[3], width, height)) return;
        var outline = paperCorners(candidate[0], candidate[1], candidate[2], candidate[3]);
        if (minimumSideWitnesses(grid, outline) == 5) proposal.record(outline, OutlineProof.SHORT_FLANK);
    }

    /** Strong compound roll can leave one flank almost vertical despite the other three leaning. */
    private static void recordOutlineWithVerticalFlank(int[][] grid, EdgeTransitions[] transitions,
            Edge[] edges, int width, int height, PaperProposal proposal) {
        if (edges[0] == null || edges[1] == null
                || Math.min(Math.abs(edges[0].slope()), Math.abs(edges[1].slope())) < .40) return;
        for (int side = 2; side < 4; side++) {
            var opposite = edges[5 - side];
            if (opposite == null || Math.abs(opposite.slope()) < .30) continue;
            // The signed scan can follow a nearby contrast segment instead of the border
            // when the flank's small slope has the other sign. Fit its own source transitions.
            var vertical = fitEdge(transitions[side], .08, 9, 0, 15, 30);
            if (vertical == null || Math.abs(vertical.slope()) > .08
                    || edges[side] != null && vertical.slope() * edges[side].slope() >= 0) continue;
            var candidate = edges.clone();
            candidate[side] = vertical;
            if (!projectiveConvergence(candidate[0], candidate[1], candidate[2], candidate[3], width, height))
                continue;
            var outline = paperCorners(candidate[0], candidate[1], candidate[2], candidate[3]);
            if (minimumSideWitnesses(grid, outline) == 5) proposal.recordUnordered(outline, true);
        }
    }

    /** Perspective can make the two inward flank slopes share a sign even under strong roll. */
    private static void recordOutlineWithConvergingFlanks(int[][] grid, EdgeTransitions[] transitions,
            Edge[] edges, Edge[] alternate, int width, int height, PaperProposal proposal) {
        if (edges[0] == null || edges[1] == null
                || Math.min(Math.abs(edges[0].slope()), Math.abs(edges[1].slope())) < .30) return;
        if (edges[2] == null && edges[3] == null && alternate[2] != null && alternate[3] != null) {
            var left = alternate[2];
            var right = alternate[3];
            double weaker = Math.min(Math.abs(left.slope()), Math.abs(right.slope()));
            double stronger = Math.max(Math.abs(left.slope()), Math.abs(right.slope()));
            // The short and long borders can belong to separate signed scans.
            // Require two different flank slopes and convergence on both axes.
            double shortRoll = edges[0].slope() - edges[1].slope();
            double longRoll = left.slope() - right.slope();
            if (weaker >= .04 && weaker <= .09 && stronger >= .34 && stronger <= .48
                    && Math.abs(edges[0].slope() + edges[1].slope()) >= .12
                    && left.slope() * right.slope() < 0 && shortRoll * longRoll > 0
                    && projectiveConvergence(edges[0], edges[1], left, right, width, height)) {
                var outline = paperCorners(edges[0], edges[1], left, right);
                if (minimumSideWitnesses(grid, outline) == 5) {
                    proposal.recordUnordered(outline, true);
                    return;
                }
            }
        }
        for (int side = 2; side < 4; side++) {
            var slanted = alternate[side];
            if (edges[side] != null || slanted == null
                    || Math.abs(slanted.slope()) < .24 || Math.abs(slanted.slope()) > .40) continue;
            int nearSide = 5 - side;
            var vertical = edges[nearSide];
            if (vertical == null) {
                if (alternate[nearSide] == null || Math.abs(alternate[nearSide].slope()) > .10) continue;
                vertical = fitEdge(transitions[nearSide], .08, 9, 0, 15, 30);
                if (vertical == null || Math.abs(vertical.slope()) > .08) continue;
            } else if (Math.abs(vertical.slope()) < .10 || Math.abs(vertical.slope()) > .20) {
                continue;
            }
            if (vertical.slope() * slanted.slope() <= 0) continue;
            var candidate = edges.clone();
            candidate[side] = slanted;
            candidate[nearSide] = vertical;
            if (!projectiveConvergence(candidate[0], candidate[1], candidate[2], candidate[3], width, height))
                continue;
            var outline = paperCorners(candidate[0], candidate[1], candidate[2], candidate[3]);
            if (minimumSideWitnesses(grid, outline) == 5) proposal.recordUnordered(outline, true);
        }
    }

    /** Compound tilt can exceed the flank scan's slope even when three sides remain measurable. */
    private static void recordForeshortenedOutline(int[][] grid, EdgeTransitions[] transitions,
            Edge[] edges, int width, int height, PaperProposal proposal) {
        if (edges[0] == null || edges[1] == null || (edges[2] == null) == (edges[3] == null)) return;
        int missing = edges[2] == null ? 2 : 3;
        double opposite = edges[5 - missing].slope();
        double oppositeSlope = Math.abs(opposite);
        if (oppositeSlope < 1.0) return;
        var flank = fitEdge(transitions[missing], 1.80, 9, opposite > 0 ? -1 : 1, 15, 30);
        if (flank == null || Math.abs(flank.slope()) <= 1.30 || Math.abs(flank.slope()) > 1.80) return;
        edges = edges.clone();
        edges[missing] = flank;
        if (!projectiveConvergence(edges[0], edges[1], edges[2], edges[3], width, height)) return;
        var outline = paperCorners(edges[0], edges[1], edges[2], edges[3]);
        // Allow the third empty rail sample only in the near-unit flank range.
        if (minimumSideWitnesses(grid, outline) == 5)
            proposal.recordForeshortened(outline, oppositeSlope < 1.15 ? 3 : 2);
    }

    private static CameraPerspective steepPaperWithLevelEdge(int[][] grid, EdgeTransitions[] transitions,
            Edge[] edges, int width, int height, PaperProposal proposal) {
        // Compound tilt can cancel the roll on one short edge. Refit that edge only after
        // the opposite edge and both flanks provide independent signed transitions.
        if (edges[2] == null || edges[3] == null) return null;
        int levelSide = edges[0] == null || Math.abs(edges[0].slope()) <= .10 ? 0 : 1;
        Edge level = edges[levelSide], opposite = edges[1 - levelSide];
        boolean rotated = proposal != null && !proposal.sourceFrame;
        if (level != null && Math.abs(level.slope()) > .10
                || opposite == null || Math.abs(opposite.slope()) < (rotated ? .18 : .20)) return null;
        edges = edges.clone();
        edges[levelSide] = fitEdge(transitions[levelSide], .10, 9, 0, 15, 30);
        return provedSteepPaper(grid, edges, width, height, true, false, proposal);
    }

    private static CameraPerspective steepPaperWithTransposedEdge(int[][] grid, EdgeTransitions[] transitions,
            Edge[] edges, boolean positiveRoll, int width, int height, PaperProposal proposal) {
        if (edges[2] == null || edges[3] == null || (edges[0] == null) == (edges[1] == null)) return null;
        int missing = edges[0] == null ? 0 : 1;
        if (Math.abs(edges[1 - missing].slope()) < .45) return null;

        // The short horizontal projection may still give a long, signed edge in row scans.
        // The two edges on that flank have opposite signed slopes.
        boolean scanFromRight = positiveRoll == (missing == 0);
        Edge transposed = fitEdge(transitions[scanFromRight ? 3 : 2], .77, 9,
                missing == 0 ? -1 : 1, 19, 40);
        if (transposed == null || Math.abs(transposed.slope()) < .45
                || Math.abs(transposed.slope()) > .77) return null;
        double inward = scanFromRight ? -1 : 1;
        double slope = inward / transposed.slope();
        double intercept = ((scanFromRight ? LAST : 0) - transposed.intercept())
                / transposed.slope();
        edges = edges.clone();
        edges[missing] = missing == 0 ? new Edge(slope, intercept) : new Edge(-slope, LAST - intercept);
        return provedSteepPaper(grid, edges, width, height, false, true, proposal);
    }

    private static CameraPerspective provedSteepPaper(int[][] grid, Edge[] edges, int width, int height,
            boolean levelEdge, boolean transposedEdge, PaperProposal proposal) {
        for (var edge : edges) if (edge == null) return null;
        double signedX = (edges[0].slope() - edges[1].slope()) * height / (2.0 * width);
        double signedY = (edges[2].slope() - edges[3].slope()) * width / (2.0 * height);
        double rollX = Math.abs(signedX), rollY = Math.abs(signedY);
        boolean weakAxis = rollX < (levelEdge ? .12 : .23) || rollY < (levelEdge ? .40 : .23);
        double xAngle = Math.atan(rollX), yAngle = Math.atan(rollY);
        boolean unequalRotation = Math.abs(xAngle - yAngle) > MAX_ROLL_DISAGREEMENT;
        // Pitch and yaw can nearly level a short edge while the two flanks still lean
        // strongly in the same direction. Defer this source-only proposal until its
        // four original edges can be checked at pixel resolution.
        if (weakAxis || unequalRotation && (proposal == null || !proposal.sourceFrame || !levelEdge
                || signedX * signedY >= 0 || yAngle < STRONG_SOURCE_ROLL)) {
            // A row-scanned short edge can complete a real outline whose corner
            // falls inside the alternate frame but too near its synthetic boundary.
            if (proposal != null && !proposal.sourceFrame && transposedEdge && unequalRotation
                    && !weakAxis && signedX * signedY < 0 && xAngle > yAngle
                    && projectiveConvergence(edges[0], edges[1], edges[2], edges[3], width, height)) {
                var outline = paperCorners(edges[0], edges[1], edges[2], edges[3]);
                double margin = paperCornerMargin(outline);
                if (margin >= 0 && margin < 4.5 / GRID) proposal.record(outline, OutlineProof.TRANSPOSED);
            }
            // A nearly level short edge can make one roll axis weak in the alternate
            // frame. Defer to full source-border profiles and the printed orientation.
            if (proposal != null && !proposal.sourceFrame && levelEdge && weakAxis
                    && signedX * signedY < 0 && rollX >= .07 && yAngle >= STRONG_SOURCE_ROLL
                    && projectiveConvergence(edges[0], edges[1], edges[2], edges[3], width, height)) {
                var outline = paperCorners(edges[0], edges[1], edges[2], edges[3]);
                if (minimumSideWitnesses(grid, outline) == 5) proposal.record(outline, OutlineProof.NEARLY_LEVEL);
            }
            if (proposal != null && proposal.sourceFrame && !levelEdge && !transposedEdge
                    && Math.max(xAngle, yAngle) >= STRONG_SOURCE_ROLL
                    && projectiveConvergence(edges[0], edges[1], edges[2], edges[3], width, height)) {
                var outline = paperCorners(edges[0], edges[1], edges[2], edges[3]);
                if (minimumSideWitnesses(grid, outline) == 5) proposal.recordUnordered(outline, false);
            }
            return null;
        }
        if (!projectiveConvergence(edges[0], edges[1], edges[2], edges[3], width, height)) return null;
        var corners = paperCorners(edges[0], edges[1], edges[2], edges[3]);
        int sideProof = minimumSideWitnesses(grid, corners);
        if (sideProof < 4) return null;
        boolean completeSideProof = sideProof == 5;
        if (unequalRotation) {
            if (completeSideProof) proposal.record(corners, OutlineProof.STANDARD);
            return null;
        }
        if (levelEdge && rollX < .14 && !completeSideProof) return null;
        // A strong signed roll can shorten the horizontal projection even when all four
        // borders are directly visible. Require every side sample before using the edge-length gate.
        double frameAspect = height / (double) width;
        var projection = CameraPerspective.fromObliqueCorners(
                corners[0], corners[1], corners[2], corners[3], frameAspect, .42, transposedEdge);
        if (projection == null && !transposedEdge && completeSideProof && Math.min(rollX, rollY) >= .40)
            projection = CameraPerspective.fromObliqueCorners(
                    corners[0], corners[1], corners[2], corners[3], frameAspect, .42, true);
        if (projection == null && proposal != null && !proposal.sourceFrame && completeSideProof && !transposedEdge)
            proposal.record(corners, levelEdge ? OutlineProof.STANDARD : OutlineProof.SIGNED);
        return projection;
    }

    private static CameraPerspective rotatedPaper(int[][] grid, int width, int height, double angle,
            int requiredSourceWitnesses, PaperProposal proposal) {
        var frame = RotatedFrame.of(angle, height / (double) width);
        var fitted = rolledEdges(frame.samples(grid), width, height, proposal);
        return rotatedProjection(grid, width, height, angle, requiredSourceWitnesses, frame, fitted);
    }

    private static CameraPerspective refineRotatedPaper(int[][] grid, byte[] gray, int width, int height,
            double angle, PaperProposal proposal) {
        if (proposal.corners == null || proposal.ambiguous || proposal.outlineProof == OutlineProof.NEARLY_LEVEL
                || proposal.outlineProof == OutlineProof.TRANSPOSED
                || proposal.outlineProof == OutlineProof.SHORT_FLANK
                || proposal.outlineProof == OutlineProof.LEVEL_BORDER_REFIT) return null;
        var frame = RotatedFrame.of(angle, height / (double) width);
        var fitted = refinePaperCorners(gray, width, height, grid, frame, proposal.corners);
        return rotatedProjection(grid, width, height, angle, 5, frame, fitted);
    }

    private static CameraPerspective rotatedProjection(int[][] grid, int width, int height, double angle,
            int requiredSourceWitnesses, RotatedFrame frame, CameraPerspective fitted) {
        if (fitted == null) return null;

        var tl = frame.source(fitted.source(0, 0));
        var tr = frame.source(fitted.source(1, 0));
        var br = frame.source(fitted.source(1, 1));
        var bl = frame.source(fitted.source(0, 1));
        // Both axes must confirm the direction of strong roll in the source.
        double across = Math.atan2((tr.y() - tl.y() + br.y() - bl.y()) * height,
                (tr.x() - tl.x() + br.x() - bl.x()) * width);
        double down = Math.atan2((tl.x() - bl.x() + tr.x() - br.x()) * width,
                (bl.y() - tl.y() + br.y() - tr.y()) * height);
        double sign = Math.signum(angle);
        across *= sign;
        down *= sign;
        double weakerAxis = Math.min(across, down);
        boolean strongAcrossBothAxes = weakerAxis >= STRONG_SOURCE_ROLL;
        if (!strongAcrossBothAxes && (weakerAxis <= 0 || (across + down) * .5 < STRONG_SOURCE_ROLL
                || Math.abs(across - down) > MAX_ROLL_DISAGREEMENT)) return null;

        // Interpolation and out-of-frame padding can propose a line, but cannot
        // establish a new paper edge. Check the original samples before rectifying.
        int witnesses = minimumSideWitnesses(grid, new CameraPerspective.Point[] {tl, tr, br, bl});
        if (strongAcrossBothAxes) {
            return witnesses < requiredSourceWitnesses ? null : CameraPerspective.checkedCorners(tl, tr, br, bl);
        }

        // Compound convergence can counteract rotation more on one axis. The combined
        // estimate needs every source witness and must still meet the oblique size checks.
        return witnesses == 5 ? CameraPerspective.fromObliqueCorners(tl, tr, br, bl, height / (double) width, .42) : null;
    }

    private static CameraPerspective refinePaperCorners(byte[] gray, int width, int height,
            int[][] grid, RotatedFrame frame, CameraPerspective.Point[] coarse) {
        var source = Arrays.stream(coarse).map(frame::source).toArray(CameraPerspective.Point[]::new);
        var refined = refinePaperOutline(gray, width, height, grid, source, false);
        if (refined == null) return null;
        double aspect = height / (double) width;
        if (CameraPerspective.fromObliqueCorners(
                refined[0], refined[1], refined[2], refined[3], aspect, .42) == null) return null;
        var fitted = Arrays.stream(refined).map(frame::analysis).toArray(CameraPerspective.Point[]::new);
        return CameraPerspective.fromObliqueCorners(fitted[0], fitted[1], fitted[2], fitted[3], aspect, .42);
    }

    private static CameraPerspective.Point[] refinePaperOutline(byte[] gray, int width, int height,
            int[][] grid, CameraPerspective.Point[] source, boolean requireCompleteBorder) {
        return refinePaperOutline(gray, width, height, grid, source, requireCompleteBorder, false);
    }

    private static CameraPerspective.Point[] refinePaperOutline(byte[] gray, int width, int height,
            int[][] grid, CameraPerspective.Point[] source, boolean requireCompleteBorder,
            boolean allowOneShallowCorner) {
        if (minimumSideWitnesses(grid, source) != 5) return null;
        var sides = new PixelLine[4];
        for (int i = 0; i < sides.length; i++) {
            sides[i] = refinePaperSide(
                    gray, width, height, source[i], source[(i + 1) % 4], requireCompleteBorder);
            if (sides[i] == null) return null;
        }
        var refined = new CameraPerspective.Point[4];
        for (int i = 0; i < refined.length; i++) {
            refined[i] = intersect(sides[(i + 3) % 4], sides[i], width, height);
            if (refined[i] == null) return null;
            double displacement = Math.hypot(refined[i].x() - source[i].x(), refined[i].y() - source[i].y());
            if (displacement > 1.75 / GRID) {
                if (!allowOneShallowCorner || displacement > 2.75 / GRID) return null;
                allowOneShallowCorner = false;
            }
        }
        return minimumSideWitnesses(grid, refined) == 5 ? refined : null;
    }

    /** A complete outline alone cannot determine which edge starts a heavily rolled score. */
    private static CameraPerspective orientPaperOutline(byte[] gray, int width, int height,
            int[][] grid, CameraPerspective.Point[] outline, int railGap, boolean completeBorder,
            boolean allowShorterEdges) {
        var corners = refinePaperOutline(gray, width, height, grid, outline, completeBorder);
        if (corners == null) return null;
        // Four pixel-refined source borders and the printed opening must prove this narrower view.
        boolean foreshortened = railGap > 0;
        double minimumWidth = foreshortened ? .39 : .40;
        double minimumHeight = foreshortened ? .408 : .42;
        var oriented = orientRefinedOutline(gray, width, height, corners, minimumWidth, minimumHeight, 0, completeBorder);
        return oriented == null && foreshortened
                ? orientRefinedOutline(gray, width, height, corners,
                        allowShorterEdges ? .375 : .38, allowShorterEdges ? .39 : .40, railGap, completeBorder)
                : oriented;
    }

    /** A bounded rotated frame may expose all four edges of a shorter compound view. */
    private static CameraPerspective orientRotatedOutline(byte[] gray, int width, int height, int[][] grid,
            PaperProposal positive, PaperProposal negative) {
        boolean positiveReady = positive.corners != null && !positive.ambiguous;
        boolean negativeReady = negative.corners != null && !negative.ambiguous;
        if (positiveReady == negativeReady) return null;
        var proposal = positiveReady ? positive : negative;
        double angle = proposal.widerFrame ? COMPLETE_EDGE_FRAME_ANGLE : ALTERNATE_FRAME_ANGLE;
        var frame = RotatedFrame.of(positiveReady ? angle : -angle, height / (double) width);
        var source = Arrays.stream(proposal.corners).map(frame::source).toArray(CameraPerspective.Point[]::new);
        // The rotated grid only proposes the outline. Require every original border profile
        // and a printed opening before accepting the shorter physical edges.
        if (proposal.widerFrame) {
            var original = refinePaperOutline(gray, width, height, grid, source, true);
            return original == null ? null
                    : orientRefinedOutline(gray, width, height, original, .37, .365, 2, true, true);
        }
        if (proposal.outlineProof == OutlineProof.LEVEL_BORDER_REFIT) {
            var original = refinePaperOutline(gray, width, height, grid, source, true, true);
            return original == null ? null : orientRefinedOutline(gray, width, height, original, .375, .39, 2, true);
        }
        if (proposal.outlineProof == OutlineProof.SHORT_FLANK) {
            var original = refinePaperOutline(gray, width, height, grid, source, true);
            return original == null ? null : orientRefinedOutline(gray, width, height, original, .375, .365, 2, true);
        }
        if (proposal.outlineProof == OutlineProof.TRANSPOSED)
            return orientPaperOutline(gray, width, height, grid, source, 0, true, false);
        return orientPaperOutline(gray, width, height, grid, source, 2, true,
                proposal.outlineProof != OutlineProof.STANDARD);
    }

    private static CameraPerspective orientRefinedOutline(byte[] gray, int width, int height,
            CameraPerspective.Point[] corners, double minimumWidth, double minimumHeight, int railGap,
            boolean completeBorder) {
        return orientRefinedOutline(gray, width, height, corners, minimumWidth, minimumHeight, railGap,
                completeBorder, false);
    }

    private static CameraPerspective orientRefinedOutline(byte[] gray, int width, int height,
            CameraPerspective.Point[] corners, double minimumWidth, double minimumHeight, int railGap,
            boolean completeBorder, boolean widerRailWindows) {
        CameraPerspective best = null;
        for (int i = 0; i < corners.length; i++) {
            var tl = corners[i];
            var tr = corners[(i + 1) % 4];
            var br = corners[(i + 2) % 4];
            var bl = corners[(i + 3) % 4];
            double acrossX = (tr.x() - tl.x() + br.x() - bl.x()) * width;
            double acrossY = (tr.y() - tl.y() + br.y() - bl.y()) * height;
            double downX = (bl.x() - tl.x() + br.x() - tr.x()) * width;
            double downY = (bl.y() - tl.y() + br.y() - tr.y()) * height;
            // Measure the existing oblique limits in the frame of the proposed page axes.
            // The rotation preserves the true visible lengths of all four edges.
            double angle = Math.atan2(acrossY - downX, acrossX + downY);
            double aspect = height / (double) width;
            var aligned = RotatedFrame.of(angle, aspect);
            if (CameraPerspective.fromObliqueCorners(aligned.analysis(tl), aligned.analysis(tr),
                    aligned.analysis(br), aligned.analysis(bl), aspect, minimumWidth, minimumHeight, false) == null)
                continue;
            var candidate = CameraPerspective.checkedCorners(tl, tr, br, bl);
            if (candidate == null || !hasPrintedOpening(candidate, gray, width, height, railGap,
                    completeBorder, widerRailWindows))
                continue;
            if (best != null) return null;
            best = candidate;
        }
        return best;
    }

    private static boolean hasPrintedOpening(
            CameraPerspective candidate, byte[] gray, int width, int height, int railGap,
            boolean completeBorder, boolean widerRailWindows) {
        int probeWidth = 768, probeHeight = 994;
        var raster = new byte[probeWidth * probeHeight];
        for (int y = 0; y < probeHeight; y++)
            for (int x = 0; x < probeWidth; x++) {
                var point = candidate.source((x + .5) / probeWidth, (y + .5) / probeHeight);
                raster[y * probeWidth + x] = (byte) Math.round(
                        sourceTone(gray, width, height, point.x() * width, point.y() * height));
            }
        byte[] ink = orientationInk(raster, probeWidth, probeHeight);
        byte[] staffInk = railGap > 0 ? joinStaffSamples(ink, probeWidth, probeHeight, railGap) : ink;
        var staffs = RawStaffLineDetector.detectDeskewed(staffInk, probeWidth, probeHeight);
        boolean projectedStaffs = completeBorder && staffs.isEmpty();
        if (projectedStaffs) {
            // Foreshortening can fragment the thin rules enough to fail the page-wide
            // staff check. A projection proposes their rows for local ink checks.
            int[] strength = new int[probeHeight];
            for (int y = 0; y < strength.length; y++)
                strength[y] = RawStaffLineDetector.countDarkRow(staffInk, y * probeWidth, probeWidth);
            staffs = RawStaffLineDetector.detectFromStrength(strength, probeWidth / 5, probeHeight);
            // A dense page can project several real staffs while the full detector sees none.
            // Only the compact opening path independently verifies all ten original starter rails.
            if (staffs.size() > 2)
                return hasCompactGrandStaffOpening(raster, ink, probeWidth, probeHeight, staffs.get(0), staffs.get(1));
        }
        if (completeBorder && staffs.size() == 1) {
            var upper = staffs.get(0);
            return hasOpeningTrebleClef(ink, staffInk, probeWidth, probeHeight, upper, widerRailWindows)
                    || !projectedStaffs
                        && hasCompactGrandStaffOpening(raster, ink, probeWidth, probeHeight, upper, null);
        }
        for (int i = 0; i + 1 < staffs.size(); i++) {
            var upper = staffs.get(i);
            var lower = staffs.get(i + 1);
            float gap = (upper.gap() + lower.gap()) * .5f;
            int span = lower.bottom() - upper.top();
            if (upper.top() <= 0 || lower.bottom() >= probeHeight - 1 || gap < 6 || gap > 36
                    || lower.top() - upper.bottom() < gap
                    || Math.abs(upper.gap() - lower.gap()) > gap * .20f
                    || span < gap * 8 || span > gap * 27) continue;
            int right = Math.min(Math.round(probeWidth * .65f),
                    probeWidth - Math.round((projectedStaffs ? 13 : 12) * gap));
            for (int x = Math.round(4 * gap); x < right; x++) {
                if (!joinsStaffPair(ink, probeWidth, upper.top(), lower.bottom(), x)
                        || staffColumnSupport(staffInk, probeWidth, upper, lower, x - Math.round(2 * gap)) > 3)
                    continue;
                boolean staffToRight = true;
                for (int step = 3; step <= 11 && staffToRight; step += 4) {
                    int column = x + Math.round(step * gap);
                    if (projectedStaffs) {
                        // Three disjoint windows must each contain all ten original
                        // rules. One resampled column can fall between rule fragments.
                        int window = Math.round(3 * gap);
                        int start = column - window / 2;
                        staffToRight = railWindowSupport(ink, probeWidth, upper, start, window) == 5
                                && railWindowSupport(ink, probeWidth, lower, start, window) == 5;
                    } else {
                        staffToRight = staffColumnSupport(staffInk, probeWidth, upper, lower, column) >= 8;
                    }
                }
                if (staffToRight && GrandStaffDynamics.hasBrace(ink, probeWidth, probeHeight,
                        x + Math.round(1.4f * gap), upper.top(), lower.bottom(), gap)) return true;
            }
        }
        return completeBorder && !projectedStaffs && staffs.size() >= 2
                && hasCompactGrandStaffOpening(raster, ink, probeWidth, probeHeight, staffs.get(0), staffs.get(1));
    }

    /**
     * The full border and the first ten printed rules are already resolved. For a very compact
     * opening, use the original treble silhouette and four repeated time-signature digits
     * on the right of the joined rule to orient the page.
     */
    private static boolean hasCompactGrandStaffOpening(byte[] gray, byte[] ink, int width, int height,
            RawStaffLineDetector.StaffLines upper, RawStaffLineDetector.StaffLines lower) {
        float gap = lower == null ? upper.gap() : (upper.gap() + lower.gap()) * .5f;
        if (gap < 4.2f || gap >= 6 || upper.top() < gap * 2 || upper.top() > height * .42f
                || lower != null && !compactStaffPair(upper, lower, gap, height))
            return false;
        int window = Math.round(3 * gap), right = Math.min(width / 2, width - Math.round(26 * gap));
        for (int x = Math.round(4 * gap); x < right; x++) {
            var below = lower == null ? localCompactStaff(ink, width, height, upper, x, gap, window) : lower;
            if (below == null || !joinsStaffPair(ink, width, upper.top(), below.bottom(), x)
                    || staffColumnSupport(ink, width, upper, below, x - Math.round(2 * gap)) > 3) continue;
            boolean continues = true;
            for (int offset = 8; offset <= 22 && continues; offset += 7) {
                int start = x + Math.round(offset * gap);
                continues = railWindowSupport(ink, width, upper, start, window) == 5
                        && railWindowSupport(ink, width, below, start, window) == 5;
            }
            if (!continues) continue;
            for (int center = Math.round(x + gap * 4.55f); center <= Math.round(x + gap * 6f); center++)
                if (compactPairedFours(gray, width, upper, below, center, gap)
                        && compactOpeningTreble(gray, ink, width, height, upper, center, gap)) return true;
        }
        return false;
    }

    private static boolean compactStaffPair(RawStaffLineDetector.StaffLines upper,
            RawStaffLineDetector.StaffLines lower, float gap, int height) {
        return lower.bottom() < height - 1 && Math.abs(upper.gap() - lower.gap()) <= gap * .15f
                && lower.top() - upper.bottom() >= gap * 3 && lower.top() - upper.bottom() <= gap * 8;
    }

    /**
     * Page-wide averaging can erase a pale lower staff. Require each of its five original
     * rows in the same three separated windows, behind a visible opening rule.
     */
    private static RawStaffLineDetector.StaffLines localCompactStaff(byte[] ink, int width, int height,
            RawStaffLineDetector.StaffLines upper, int x, float gap, int window) {
        int first = upper.bottom() + Math.round(3 * gap), last = upper.bottom() + Math.round(12 * gap);
        if (last >= height - 1 || !joinsStaffPair(ink, width, upper.top(), first, x)
                || railWindowSupport(ink, width, upper, x - Math.round(2 * gap), Math.round(gap)) > 2)
            return null;
        int[] strengths = new int[height];
        for (int y = first; y <= last; y++) {
            int support = window;
            for (int at = 8; at <= 22; at += 7) {
                int start = y * width + x + Math.round(at * gap);
                support = Math.min(support, RawStaffLineDetector.countDarkRow(ink, start, window));
            }
            strengths[y] = support;
        }
        var possible = RawStaffLineDetector.detectFromStrength(strengths, (int) Math.ceil(.64f * window), height);
        if (possible.size() != 1 || !compactStaffPair(upper, possible.get(0), gap, height)) return null;
        return possible.get(0);
    }

    private static boolean compactPairedFours(byte[] gray, int width, RawStaffLineDetector.StaffLines upper,
            RawStaffLineDetector.StaffLines lower, int x, float gap) {
        int[] first = compactMeterDigit(gray, width, x, upper.top(), upper.gap(), gap, 0);
        return compactFour(first)
                && matchesCompactFour(first, gray, width, x, upper.rows()[2], upper.gap(), gap)
                && matchesCompactFour(first, gray, width, x, lower.top(), lower.gap(), gap)
                && matchesCompactFour(first, gray, width, x, lower.rows()[2], lower.gap(), gap);
    }

    private static boolean matchesCompactFour(int[] first, byte[] gray, int width, int x,
            int top, float staffGap, float gap) {
        int[] nominal = compactMeterDigit(gray, width, x, top, staffGap, gap, 0);
        // A compact rail can land one sample off the glyph's phase after projection.
        // The nominal glyph must already show a four before matching its adjacent rows.
        return compactFour(nominal) && (sameCompactFour(first, nominal)
                || sameCompactFour(first, compactMeterDigit(gray, width, x, top, staffGap, gap, -1))
                || sameCompactFour(first, compactMeterDigit(gray, width, x, top, staffGap, gap, 1)));
    }

    private static int[] compactMeterDigit(byte[] gray, int width, int x, int top, float staffGap, float gap,
            int offset) {
        int shoulder = Math.round(gap * 1.5f), outside = Math.round(gap * 2.5f);
        int paper = 0;
        for (int y = top; y <= Math.min(gray.length / width - 1, top + Math.round(2 * staffGap)); y++) {
            int at = y * width + x;
            for (int d = shoulder; d <= outside; d++) {
                paper = Math.max(paper, gray[at - d] & 255);
                paper = Math.max(paper, gray[at + d] & 255);
            }
        }
        int threshold = Math.min(153, Math.round(paper * .61f));
        int[] rows = new int[10];
        for (int row = 0; row < rows.length; row++) {
            int at = (top + offset + (int) ((row + .5f) * staffGap * .2f)) * width;
            for (int col = 0; col < 10; col++)
                if ((gray[at + Math.round(x + (col - 4.5f) * gap * .23f)] & 255) < threshold)
                    rows[row] |= 1 << col;
        }
        return rows;
    }

    private static boolean sameCompactFour(int[] first, int[] other) {
        if (!compactFour(other)) return false;
        int difference = 0;
        for (int i = 0; i < first.length; i++) difference += Integer.bitCount(first[i] ^ other[i]);
        return difference <= 16;
    }

    private static boolean compactFour(int[] rows) {
        int size = 0, crossbar = 0, spine = 0;
        for (int y = 0; y < rows.length; y++) {
            int n = Integer.bitCount(rows[y]);
            size += n;
            if ((rows[y] & 0b0011100000) != 0) spine++;
            if (y >= 4 && y <= 7 && n >= 5 && (rows[y] & 0b0000001110) != 0) crossbar++;
            if ((rows[y] & 0b1000000001) != 0) return false;
        }
        return size >= 30 && size <= 66 && crossbar >= 2 && spine >= 8
                && Integer.bitCount(rows[8] | rows[9]) <= 5
                && ((rows[8] | rows[9]) & 0b0011000000) != 0;
    }

    private static boolean compactOpeningTreble(byte[] gray, byte[] ink, int width, int height,
            RawStaffLineDetector.StaffLines staff, int meter, float gap) {
        int right = Math.round(meter - gap * .95f), left = Math.round(right - gap * 3.35f);
        int top = staff.top() - Math.round(gap * 2), bottom = staff.bottom() + Math.round(gap * 2) + 1;
        if (left < 0 || right > width || top < 0 || bottom > height) return false;
        double crown = compactClefLobe(gray, width, left, right, staff.top(), -1, gap);
        double curl = compactClefLobe(gray, width, left, right, staff.bottom(), 1, gap);
        if (!(crown >= curl + gap * .20f && crown <= curl + gap * 1.1f)) return false;
        return !new PrintedInkComponents().scan(ink, width, left, top, right, bottom, 0,
                (minX, first, maxX, last, count) -> first > staff.top() - gap
                        || last < staff.bottom() + gap * .9f || count < gap * gap * 2.4f);
    }

    private static double compactClefLobe(byte[] gray, int width, int left, int right, int rail,
            int direction, float gap) {
        int count = 0, sum = 0;
        for (int d = Math.round(gap * .58f); d <= Math.round(gap * 1.65f); d++) {
            int at = (rail + direction * d) * width;
            for (int x = left; x < right; x++) {
                if ((gray[at + x] & 255) >= 153) continue;
                count++;
                sum += x;
            }
        }
        return count >= gap * gap * .36f ? (double) sum / count : Double.NaN;
    }

    private static boolean hasOpeningTrebleClef(byte[] ink, byte[] rails, int width, int height,
            RawStaffLineDetector.StaffLines staff, boolean widerRailWindows) {
        int gap = Math.round(staff.gap());
        if (gap < 8 || gap > 28 || staff.top() < gap * 2 || staff.bottom() + gap * 2 >= height) return false;
        // With stronger foreshortening, two disjoint raw windows can preserve
        // all five rules even when their individual resampled columns are uneven.
        byte[] continuation = widerRailWindows ? ink : rails;
        int window = (widerRailWindows ? 3 : 1) * gap;
        int offset = (widerRailWindows ? 1 : 2) * gap;
        int entry = gap * 4;
        while (entry < width / 3 && !(railWindowSupport(rails, width, staff, entry, gap) >= 4
                && railWindowSupport(continuation, width, staff, entry + offset, window) == 5
                && railWindowSupport(continuation, width, staff, entry + offset + 3 * gap, window) == 5
                && railWindowSupport(rails, width, staff, entry - 2 * gap, gap) <= 1)) entry++;
        if (entry >= width / 3) return false;
        int left = entry - gap / 2, right = entry + 4 * gap;
        // The opening G clef has ink both above and below the staff. Its crown
        // sits right of the lower curl, and original ink connects the two.
        double crown = outerClefCenter(ink, width, left, right, staff.top(), -1, gap);
        double curl = outerClefCenter(ink, width, left, right, staff.bottom(), 1, gap);
        if (!(crown >= curl + gap * .10 && crown <= curl + gap)) return false;
        return !new PrintedInkComponents().scan(ink, width, left, staff.top() - 2 * gap,
                right, staff.bottom() + 2 * gap + 1, 0,
                (minX, top, maxX, bottom, count) -> top > staff.top() - gap || bottom <= staff.bottom() + gap);
    }

    private static int railWindowSupport(byte[] rails, int width, RawStaffLineDetector.StaffLines staff,
            int left, int columns) {
        int supported = 0;
        for (int y : staff.rows()) {
            int hits = 0;
            for (int x = left; x < left + columns; x++) {
                int at = y * width + x;
                if (rails[at - width] == 0 || rails[at] == 0 || rails[at + width] == 0) hits++;
            }
            if (hits >= (columns + 1) / 2) supported++;
        }
        return supported;
    }

    private static double outerClefCenter(
            byte[] ink, int width, int left, int right, int rail, int direction, int gap) {
        int minX = right, maxX = left, depth = 0, sum = 0, count = 0;
        for (int distance = Math.round(gap * .55f); distance <= Math.round(gap * 1.85f); distance++) {
            int row = (rail + direction * distance) * width;
            for (int x = left; x < right; x++) {
                if (ink[row + x] != 0) continue;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                depth = distance;
                sum += x;
                count++;
            }
        }
        int span = maxX - minX + 1;
        return minX > left && maxX < right - 1 && span >= gap * .65 && span <= gap * 2.25
                && count >= gap * gap * .50 && depth >= gap * 1.1 ? sum / (double) count : Double.NaN;
    }

    /** Join only short holes bounded by two original horizontal ink samples. */
    private static byte[] joinStaffSamples(byte[] ink, int width, int height, int maximumGap) {
        byte[] rails = ink.clone();
        for (int row = 0; row < height; row++) {
            int start = row * width, end = start + width;
            int previous = -1;
            for (int pixel = start; pixel < end; pixel++) {
                if (ink[pixel] != 0) continue;
                int gap = pixel - previous - 1;
                if (previous >= start && gap > 0 && gap <= maximumGap)
                    Arrays.fill(rails, previous + 1, pixel, (byte) 0);
                previous = pixel;
            }
        }
        return rails;
    }

    private static byte[] orientationInk(byte[] gray, int width, int height) {
        // Compare to nearby paper so a camera lighting gradient cannot erase thin rules.
        int radius = 8;
        byte[] ink = new byte[gray.length];
        Arrays.fill(ink, (byte) 255);
        int a = radius * (width + 1), b = radius * (width - 1);
        for (int y = radius; y < height - radius; y++)
            for (int x = radius; x < width - radius; x++) {
                int i = y * width + x;
                int paper = Math.max(Math.max(gray[i - a] & 255, gray[i - b] & 255),
                        Math.max(gray[i + a] & 255, gray[i + b] & 255));
                if (paper - (gray[i] & 255) >= 22) ink[i] = 0;
            }
        return ink;
    }

    private static boolean joinsStaffPair(byte[] ink, int width, int top, int bottom, int x) {
        int hits = 0;
        for (int y = top; y <= bottom; y++) {
            int i = y * width + x;
            if (ink[i - 1] == 0 || ink[i] == 0 || ink[i + 1] == 0) hits++;
        }
        return hits >= .92 * (bottom - top + 1);
    }

    private static int staffColumnSupport(byte[] ink, int width, RawStaffLineDetector.StaffLines upper,
            RawStaffLineDetector.StaffLines lower, int x) {
        int hits = 0;
        for (var staff : List.of(upper, lower))
            for (int y : staff.rows()) {
                int i = y * width + x;
                if (ink[i - width] == 0 || ink[i] == 0 || ink[i + width] == 0) hits++;
            }
        return hits;
    }

    record PixelLine(double x, double y, double dx, double dy) {}

    private static PixelLine refinePaperSide(byte[] gray, int width, int height,
            CameraPerspective.Point a, CameraPerspective.Point b, boolean requireCompleteBorder) {
        double x = a.x() * width, y = a.y() * height;
        double dx = (b.x() - a.x()) * width, dy = (b.y() - a.y()) * height;
        double length = Math.hypot(dx, dy);
        if (length <= 0) return null;
        double nx = -dy / length, ny = dx / length;
        int radius = (int) Math.ceil(1.5 * Math.max(width, height) / GRID);
        var profile = new double[2 * radius + 7];
        var offsets = new double[11];
        int steps = offsets.length + 1;
        int count = 0, first = steps, last = 0;
        double sumT = 0, sumU = 0, sumTT = 0, sumTU = 0;
        for (int i = 1; i <= offsets.length; i++) {
            double t = i / (double) steps;
            for (int p = 0; p < profile.length; p++) {
                int normal = p - radius - 3;
                profile[p] = sourceTone(gray, width, height,
                        x + t * dx + normal * nx, y + t * dy + normal * ny);
            }
            double offset = paperTransition(profile, radius);
            offsets[i - 1] = offset;
            if (!Double.isFinite(offset)) continue;
            count++;
            first = Math.min(first, i);
            last = i;
            sumT += t;
            sumU += offset;
            sumTT += t * t;
            sumTU += t * offset;
        }
        // A line must have corroboration near both ends as well as through the middle.
        if (count < (requireCompleteBorder ? offsets.length : 8) || first > 3 || last < 9) return null;
        double slope = (count * sumTU - sumT * sumU) / (count * sumTT - sumT * sumT);
        double intercept = (sumU - slope * sumT) / count;
        double tolerance = Math.max(1.25, radius * .10);
        for (int i = 0; i < offsets.length; i++)
            if (Math.abs(offsets[i] - (intercept + slope * (i + 1) / steps)) > tolerance) return null;
        return new PixelLine(x + intercept * nx, y + intercept * ny, dx + slope * nx, dy + slope * ny);
    }

    private static double paperTransition(double[] profile, int radius) {
        int end = profile.length - 1;
        double outside = middleTone(profile[0], profile[1], profile[2]);
        double inside = middleTone(profile[end - 2], profile[end - 1], profile[end]);
        if (!(inside >= 145 && inside - outside >= 28)) return Double.NaN;
        double middle = (inside + outside) * .5;
        double crossing = Double.NaN;
        for (int i = 4; i <= end - 3; i++) {
            double before = profile[i - 1], after = profile[i];
            if (!(before <= middle && after > middle
                    && profile[i - 3] < middle && profile[i + 3] > middle)) continue;
            if (Double.isFinite(crossing)) return Double.NaN;
            crossing = i - radius - 4 + (middle - before) / (after - before);
        }
        return crossing;
    }

    private static double middleTone(double a, double b, double c) {
        return a + b + c - Math.min(a, Math.min(b, c)) - Math.max(a, Math.max(b, c));
    }

    private static double sourceTone(byte[] gray, int width, int height, double x, double y) {
        x -= .5;
        y -= .5;
        int left = (int) Math.floor(x), top = (int) Math.floor(y);
        if (left < 0 || left >= width - 1 || top < 0 || top >= height - 1) return Double.NaN;
        int at = top * width + left;
        double fx = x - left, fy = y - top;
        return (1 - fy) * ((1 - fx) * (gray[at] & 255) + fx * (gray[at + 1] & 255))
                + fy * ((1 - fx) * (gray[at + width] & 255) + fx * (gray[at + width + 1] & 255));
    }

    static CameraPerspective.Point intersect(PixelLine a, PixelLine b, int width, int height) {
        double divisor = a.dx() * b.dy() - a.dy() * b.dx();
        if (Math.abs(divisor) < 1) return null;
        double t = ((b.x() - a.x()) * b.dy() - (b.y() - a.y()) * b.dx()) / divisor;
        return new CameraPerspective.Point((a.x() + t * a.dx()) / width, (a.y() + t * a.dy()) / height);
    }

    private record RotatedFrame(double cos, double sinByAspect, double sinOverAspect) {
        static RotatedFrame of(double angle, double aspect) {
            double sin = Math.sin(angle);
            return new RotatedFrame(Math.cos(angle), sin * aspect, sin / aspect);
        }

        private CameraPerspective.Point source(CameraPerspective.Point point) {
            double x = point.x() - .5, y = point.y() - .5;
            return new CameraPerspective.Point(.5 + cos * x - sinByAspect * y,
                    .5 + sinOverAspect * x + cos * y);
        }

        private CameraPerspective.Point analysis(CameraPerspective.Point point) {
            double x = point.x() - .5, y = point.y() - .5;
            return new CameraPerspective.Point(.5 + cos * x + sinByAspect * y,
                    .5 - sinOverAspect * x + cos * y);
        }

        private int[][] samples(int[][] grid) {
            int[][] rotated = new int[GRID][GRID];
            for (int y = 0; y < GRID; y++) {
                for (int x = 0; x < GRID; x++) {
                    var point = source(new CameraPerspective.Point((x + .5) / GRID, (y + .5) / GRID));
                    double px = point.x() * GRID - .5, py = point.y() * GRID - .5;
                    int left = (int) Math.floor(px), top = (int) Math.floor(py);
                    if (left < 0 || left >= LAST || top < 0 || top >= LAST) continue;
                    double fx = px - left, fy = py - top;
                    rotated[y][x] = (int) Math.round((grid[top][left] * (1 - fx) + grid[top][left + 1] * fx)
                            * (1 - fy) + (grid[top + 1][left] * (1 - fx) + grid[top + 1][left + 1] * fx) * fy);
                }
            }
            return rotated;
        }
    }

    private static double paperCornerMargin(CameraPerspective.Point[] corners) {
        double margin = 1;
        for (var corner : corners) {
            margin = Math.min(margin, Math.min(corner.x(), 1 - corner.x()));
            margin = Math.min(margin, Math.min(corner.y(), 1 - corner.y()));
        }
        return margin;
    }

    private static int minimumSideWitnesses(int[][] grid, CameraPerspective.Point[] corners) {
        if (!(paperCornerMargin(corners) >= 4.5 / GRID)) return 0;
        int minimumWitnesses = 5;
        for (int i = 0; i < corners.length; i++) {
            var first = corners[i];
            var last = corners[(i + 1) % corners.length];
            double x = first.x() * GRID - .5, y = first.y() * GRID - .5;
            double dx = (last.x() - first.x()) * GRID, dy = (last.y() - first.y()) * GRID;
            double length = Math.hypot(dx, dy);
            if (length < 30) return 0;
            double normal = 3 / length;
            int witnesses = 0;
            for (int step = 1; step <= 5; step++) {
                double alongX = x + dx * step / 6, alongY = y + dy * step / 6;
                int inside = grid[(int) Math.round(alongY + dx * normal)]
                        [(int) Math.round(alongX - dy * normal)];
                int outside = grid[(int) Math.round(alongY - dx * normal)]
                        [(int) Math.round(alongX + dy * normal)];
                if (inside >= 145 && inside - outside >= 28) witnesses++;
            }
            if (witnesses < 4) return 0;
            minimumWitnesses = Math.min(minimumWitnesses, witnesses);
        }
        return minimumWitnesses;
    }

    private static CameraPerspective perspective(Edge top, Edge bottom, Edge left, Edge right,
            int width, int height) {
        if (top == null || bottom == null || left == null || right == null) return null;
        boolean sideTilt = converges(top, bottom) && nearlyLevel(left, right);
        boolean forwardTilt = converges(left, right) && nearlyLevel(top, bottom);
        if (!sideTilt && !forwardTilt
                && !projectiveConvergence(top, bottom, left, right, width, height)) return null;

        var corners = paperCorners(top, bottom, left, right);
        return sideTilt || forwardTilt
                ? CameraPerspective.fromCorners(corners[0], corners[1], corners[2], corners[3], sideTilt)
                : CameraPerspective.fromObliqueCorners(
                        corners[0], corners[1], corners[2], corners[3], height / (double) width);
    }

    private static CameraPerspective.Point[] paperCorners(Edge top, Edge bottom, Edge left, Edge right) {
        Edge bottomLine = new Edge(-bottom.slope(), LAST - bottom.intercept());
        Edge rightLine = new Edge(-right.slope(), LAST - right.intercept());
        return new CameraPerspective.Point[]{intersection(top, left), intersection(top, rightLine),
                intersection(bottomLine, rightLine), intersection(bottomLine, left)};
    }

    private static boolean nearlyLevel(Edge a, Edge b) {
        return Math.abs(a.slope()) <= .085 && Math.abs(b.slope()) <= .085;
    }

    private static boolean projectiveConvergence(Edge top, Edge bottom, Edge left, Edge right,
            int width, int height) {
        // Each slope describes inward motion, so their sum cancels the common
        // rotation of two parallel edges. Two positive spreads are a compound tilt.
        double horizontal = Math.abs(top.slope() + bottom.slope());
        double vertical = Math.abs(left.slope() + right.slope());
        if (Math.max(horizontal, vertical) < .16) return false;
        if (Math.min(horizontal, vertical) >= .045) return true;

        boolean sideways = horizontal > vertical;
        Edge first = sideways ? top : left;
        Edge second = sideways ? bottom : right;
        if (first.slope() * second.slope() > 0
                && Math.min(Math.abs(first.slope()), Math.abs(second.slope())) >= .044) return true;
        // A rotated sheet can put one converging edge near level. Require the
        // perpendicular pair to independently show the matching paper rotation.
        double rollX = (top.slope() - bottom.slope()) * height / (2.0 * width);
        double rollY = (left.slope() - right.slope()) * width / (2.0 * height);
        return rollX * rollY < 0 && Math.min(Math.abs(rollX), Math.abs(rollY)) >= .055
                && Math.abs(rollX + rollY) <= .075;
    }

    // The slopes measure inward depths. Both ends converge towards the same edge
    // in a perspective photograph. Flat rotation makes their inward slopes oppose.
    private static boolean converges(Edge first, Edge second) {
        return Math.abs(first.slope()) >= .044 && first.slope() * second.slope() >= .020
                && Math.abs(first.slope() + second.slope()) >= .32;
    }

    private static CameraPerspective.Point intersection(Edge horizontal, Edge vertical) {
        double x = (vertical.intercept() + vertical.slope() * horizontal.intercept())
                / (1 - vertical.slope() * horizontal.slope());
        return new CameraPerspective.Point((x + .5) / GRID, (horizontal.at(x) + .5) / GRID);
    }

    boolean hasExteriorNotes(ScorePageInterpretation page) {
        int exterior = outsideCount(page);
        return exterior >= 8 && exterior * 10 >= page.notes().size();
    }

    CameraPaperBoundary recoveryBoundary(ScorePageInterpretation page) {
        if (isClippedFrame()) return clippedMarginRegions(page).isEmpty() ? null : this;
        if (hasExteriorNotes(page)) return this;
        for (int side = 0; side < edges.length; side++)
            if (hasWholeExteriorMeasure(page, side))
                return hasRepeatedMarginRegions(page, side) ? this : new CameraPaperBoundary(edges, side);
        return marginGeometry(page).needsRetry() ? new CameraPaperBoundary(edges, -1, true) : null;
    }

    /** Require several off-paper heads on one proved side, even if the phantom overlaps title ink. */
    private java.util.BitSet clippedMarginRegions(ScorePageInterpretation page) {
        int measures = page.measures().size();
        int[][] exterior = new int[4][measures];
        int[] securelyInside = new int[measures];
        for (var note : page.notes()) {
            var head = center(page, note);
            double x = head.x() * GRID - .5, y = head.y() * GRID - .5;
            boolean nearEdge = false;
            for (int side = 0; side < edges.length; side++) {
                if (outsideSide(side, x, y, MARGIN)) exterior[side][head.measure()]++;
                nearEdge |= outsideSide(side, x, y, -MARGIN);
            }
            if (!nearEdge) securelyInside[head.measure()]++;
        }
        var marked = new java.util.BitSet();
        for (int side = 0; side < edges.length; side++)
            for (int m = 0; m < measures; m++)
                if (exterior[side][m] >= 4 && securelyInside[m] <= exterior[side][m] / 4) marked.set(m);
        return marked;
    }

    private record MarginGeometry(java.util.BitSet regions, boolean repeated, boolean splitFrameBand) {
        boolean needsRetry() { return repeated || splitFrameBand; }
    }

    /** A frame-spanning impostor and a separate margin strip can distort grouping even
     * when segmentation contributes almost no exterior note centers. */
    private MarginGeometry marginGeometry(ScorePageInterpretation page) {
        var measures = page.measures();
        boolean[] hasPaperHeads = new boolean[measures.size()];
        for (var note : page.notes()) {
            var head = center(page, note);
            double x = head.x() * GRID - .5, y = head.y() * GRID - .5;
            if (!outsideSide(2, x, y, -MARGIN) && !outsideSide(3, x, y, -MARGIN))
                hasPaperHeads[head.measure()] = true;
        }
        var regions = new java.util.BitSet();
        float first = Float.POSITIVE_INFINITY, last = Float.NEGATIVE_INFINITY;
        boolean spansFrame = false;
        var leftFragments = new ArrayList<MeasureRegion>();
        var rightFragments = new ArrayList<MeasureRegion>();
        for (int i = 0; i < measures.size(); i++) {
            if (hasPaperHeads[i]) continue;
            var region = measures.get(i);
            float middle = (region.top() + region.bottom()) * .5f;
            double y = middle * GRID - .5;
            if (!sampledSide(2, 0, y)) continue;
            double left = region.left() * GRID - .5, right = region.right() * GRID - .5;
            boolean crossesLeft = outsideSide(2, left, y, MARGIN)
                    && !outsideSide(2, right, y, -WHOLE_MEASURE_MARGIN);
            boolean crossesRight = outsideSide(3, right, y, MARGIN)
                    && !outsideSide(3, left, y, -WHOLE_MEASURE_MARGIN);
            if (!crossesLeft && !crossesRight) continue;
            // Empty protrusions on both ends of one thin band can survive exterior head filtering.
            // Each must be a bounded fragment, independently across a sampled side of the paper.
            if (right - left < GRID * .30) {
                if (crossesLeft) leftFragments.add(region);
                if (crossesRight && sampledSide(3, 0, y)) rightFragments.add(region);
            }
            if (left > GRID * .04 && right < LAST - GRID * .04) continue;
            regions.set(i);
            spansFrame |= crossesLeft && crossesRight;
            first = Math.min(first, middle);
            last = Math.max(last, middle);
        }
        return new MarginGeometry(regions, spansFrame && last - first >= STAFF_BAND_HEIGHT * 2,
                splitsPopulatedBand(measures, hasPaperHeads, leftFragments, rightFragments));
    }

    private static boolean splitsPopulatedBand(List<MeasureRegion> measures, boolean[] hasPaperHeads,
            List<MeasureRegion> leftFragments, List<MeasureRegion> rightFragments) {
        for (var left : leftFragments) {
            for (var right : rightFragments) {
                float fragmentHeight = Math.min(left.bottom() - left.top(), right.bottom() - right.top());
                if (left.left() > .04f && right.right() < .96f) continue;
                if (right.left() <= left.right() || verticalOverlap(left, right) < fragmentHeight * .75f)
                    continue;
                for (int index = 0; index < measures.size(); index++) {
                    if (!hasPaperHeads[index]) continue;
                    var body = measures.get(index);
                    if (body.bottom() - body.top() >= fragmentHeight * 2
                            && body.left() < right.left() && body.right() > left.right()
                            && Math.min(verticalOverlap(body, left), verticalOverlap(body, right))
                                    >= fragmentHeight * .30f) return true;
                }
            }
        }
        return false;
    }

    private static float verticalOverlap(MeasureRegion first, MeasureRegion second) {
        return Math.min(first.bottom(), second.bottom()) - Math.max(first.top(), second.top());
    }

    private boolean hasRepeatedMarginRegions(ScorePageInterpretation page, int side) {
        if (side < 2) return false;
        var regions = page.measures();
        boolean[] containsInterior = new boolean[regions.size()];
        for (var note : page.notes()) {
            var center = center(page, note);
            if (!outsideSide(side, center.x() * GRID - .5, center.y() * GRID - .5, MARGIN))
                containsInterior[note.measureIndex()] = true;
        }
        float first = Float.POSITIVE_INFINITY, last = Float.NEGATIVE_INFINITY;
        for (int index = 0; index < regions.size(); index++) {
            var region = regions.get(index);
            float middle = (region.top() + region.bottom()) * .5f;
            double y = middle * GRID - .5;
            double edge = edges[side].at(y);
            double near = (side == 2 ? region.left() : 1 - region.right()) * GRID - .5;
            double far = (side == 2 ? region.right() : 1 - region.left()) * GRID - .5;
            // A phantom from a table margin can straddle the paper with its empty inner tail.
            // Require two distinct staff rows, with no assigned head in their retained paper.
            if (containsInterior[index] || !sampledSide(side, 0, y) || near > 1 || far <= edge
                    || edge - near < (far - near) * .4) continue;
            first = Math.min(first, middle);
            last = Math.max(last, middle);
        }
        return last - first >= STAFF_BAND_HEIGHT * 2;
    }

    private boolean hasWholeExteriorMeasure(ScorePageInterpretation page, int side) {
        int measures = page.measures().size();
        int[] exterior = new int[measures];
        int[] wellOutside = new int[measures];
        boolean[] containsOtherNotes = new boolean[measures];
        for (var note : page.notes()) {
            int owner = note.measureIndex();
            var center = center(page, note);
            double x = center.x() * GRID - .5, y = center.y() * GRID - .5;
            if (sampledSide(side, x, y) && outsideSide(side, x, y, WHOLE_MEASURE_MARGIN)) {
                exterior[owner]++;
                if (outsideSide(side, x, y, MARGIN)) wellOutside[owner]++;
            } else containsOtherNotes[owner] = true;
        }
        // One complete measure can be spurious even when its notes account for little of the page.
        for (int owner = 0; owner < measures; owner++)
            if (exterior[owner] >= 4 && wellOutside[owner] >= 2 && !containsOtherNotes[owner]) return true;
        return false;
    }

    interface Recovery {
        ScorePageInterpretation score();
    }

    @FunctionalInterface
    interface RecoveryDecoder<T, E extends Exception> {
        T decode(MaskedRasters rasters) throws E;
    }

    record MaskedRasters(byte[] labels, byte[] gray, byte[] companion) {}

    /** Runs the retry for a caller that has already confirmed exterior notes. */
    <T extends Recovery, E extends Exception> T retry(
            ScorePageInterpretation original,
            byte[] labels, byte[] gray, byte[] companion, byte[] sourceGray, int width, int height,
            RecoveryDecoder<T, E> decoder) throws E {
        byte[] cleanLabels = labels.clone();
        byte[] cleanGray = gray.clone();
        byte[] cleanCompanion = companion == gray ? cleanGray :
                companion == null ? null : companion.clone();
        maskOutside(cleanLabels, cleanGray, cleanCompanion == cleanGray ? null : cleanCompanion,
                width, height);
        if (sourceGray != null && sourceGray.length == gray.length && contaminatedFlanks(original))
            refineFlanks(cleanLabels, cleanGray, cleanCompanion == cleanGray ? null : cleanCompanion,
                    sourceGray, width, height);
        try {
            T recovered = decoder.decode(new MaskedRasters(cleanLabels, cleanGray, cleanCompanion));
            return recovered != null
                    && preservesInterior(original, recovered.score(), labels, sourceGray, width, height)
                    ? recovered : null;
        } catch (IllegalArgumentException unusableGeometry) {
            return null;
        }
    }

    boolean preservesInterior(ScorePageInterpretation baseline, ScorePageInterpretation candidate) {
        return preservesInterior(baseline, candidate, null, null, 0, 0);
    }

    boolean preservesInterior(ScorePageInterpretation baseline, ScorePageInterpretation candidate,
            byte[] sourceLabels, byte[] sourceGray, int width, int height) {
        // Reject no-op retries and retries that merely traded exterior notes for interior losses.
        int exteriorBefore = outsideCount(baseline);
        int exteriorAfter = outsideCount(candidate);
        if (exteriorAfter * 4 > exteriorBefore) return false;
        List<Center> before = interiorCenters(baseline);
        List<Center> after = interiorCenters(candidate);
        boolean canRecoverSystems = exteriorAfter == 0 && exteriorBefore * 4 >= baseline.notes().size()
                && exteriorBefore >= 20 && sourceLabels != null && sourceGray != null
                && sourceLabels.length == (long) width * height && sourceGray.length == sourceLabels.length
                && candidate.measures().size() < baseline.measures().size();
        var discovered = canRecoverSystems ? new ArrayList<Center>() : null;
        before.sort(Comparator.comparingDouble(Center::y));
        boolean[] used = new boolean[before.size()];
        int retained = 0;
        for (Center next : after) {
            int closest = -1;
            double bestDistance = POSITION_TOLERANCE * POSITION_TOLERANCE;
            for (int i = firstNearbyCenter(before, next.y()); i < before.size(); i++) {
                Center source = before.get(i);
                double y = source.y() - next.y();
                if (y > POSITION_TOLERANCE) break;
                if (used[i]) continue;
                double x = source.x() - next.x();
                double distance = x * x + y * y;
                if (distance < bestDistance) {
                    closest = i;
                    bestDistance = distance;
                }
            }
            if (closest >= 0) {
                used[closest] = true;
                retained++;
            } else if (discovered != null) discovered.add(next);
        }
        if (isClippedFrame()) {
            if (exteriorAfter != 0 || retained != after.size() || retained * 10 < before.size() * 9
                    || before.isEmpty() || candidate.measures().size() >= baseline.measures().size()) return false;
            var exteriorRegions = clippedMarginRegions(baseline);
            int replacements = 0, meterHeads = 0;
            for (int i = 0; i < before.size(); i++) {
                var head = before.get(i);
                if (used[i] || exteriorRegions.get(head.measure())) continue;
                if (meterHeads < 2 && PairedStaffHeader.ownsOpeningCenter(candidate, sourceLabels, sourceGray,
                        width, height, (float) head.x() * width, (float) head.y() * height)) {
                    meterHeads++;
                    continue;
                }
                if (++replacements > 2 || !sourceRestReplacesHead(head, candidate, sourceGray, width, height))
                    return false;
            }
            return !exteriorRegions.isEmpty();
        }
        if (geometryRetry) {
            if (exteriorAfter != 0 || retained != after.size() || retained * 5 < before.size() * 4
                    || before.isEmpty() || candidate.measures().size() >= baseline.measures().size()
                    || marginGeometry(candidate).needsRetry()) return false;
            var margin = marginGeometry(baseline);
            if (!margin.repeated() && retained != before.size()) return false;
            var marginRegions = margin.regions();
            for (int i = 0; i < before.size(); i++)
                if (!used[i] && !marginRegions.get(before.get(i).measure())) return false;
            return true;
        }
        if (before.isEmpty() || retained * 10 < before.size() * 7) return false;
        if (!retainsPopulatedBands(before, used)
                && (tightSide >= 0 || exteriorAfter != 0 || !hasExteriorNotes(baseline)
                        || retained != after.size() || retained * 5 < before.size() * 4
                        || !losesOnlyProvedExteriorApron(before, used, sourceGray, width, height)))
            return false;
        if (tightSide >= 0 && retained != before.size()) return false;
        if (retained * 20 >= after.size() * 19) return true;

        // Exterior marks can merge genuine rows and keep their existing head pixels out of the
        // first score. Allow that specific recovery only with strong bidirectional coverage.
        return discovered != null && retained * 5 >= Math.max(before.size(), after.size()) * 4
                && provesRecoveredSystems(baseline.measures(), candidate.measures(), discovered,
                        sourceLabels, sourceGray, width, height);
    }

    /** An interior center may be retired when the new literal rest also reads in original ink. */
    private static boolean sourceRestReplacesHead(Center head, ScorePageInterpretation page,
            byte[] source, int width, int height) {
        if (source == null || source.length != (long) width * height) return false;
        for (var rest : page.rests()) {
            if (rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.durationBeats() != .5) continue;
            var bar = page.measures().get(rest.measureIndex());
            float x = (bar.left() + (bar.right() - bar.left()) * rest.positionInMeasure()) * width;
            float y = rest.pageY() * height;
            float extent = rest.pageHeight() * height;
            if (extent < 9 || extent > 55 || Math.abs(x - head.x() * width) > extent * .4
                    || Math.abs(y - head.y() * height) > extent * .55) continue;
            if (originalEighthRest(source, width, height, x, y, extent)) return true;
        }
        return false;
    }

    private static boolean originalEighthRest(byte[] source, int width, int height, float x, float y, float extent) {
        int left = Math.round(x - 2.1f * extent), right = Math.round(x + 2.1f * extent);
        int top = Math.round(y - 2.2f * extent), bottom = Math.round(y + 2.4f * extent);
        if (left < 0 || top < 0 || right >= width || bottom >= height) return false;
        int w = right - left, h = bottom - top;
        byte[] crop = new byte[w * h];
        for (int row = 0; row < h; row++)
            System.arraycopy(source, (top + row) * width + left, crop, row * w, w);
        var region = new MeasureRegion(0, 1, 0, 1);
        for (float estimate : new float[] {.57f, .63f}) {
            float gap = extent * estimate;
            for (float offset : new float[] {1.15f, 1.45f, 1.75f, 2.05f}) {
                float floor = y - top + gap * offset;
                var staff = new SixteenthRestDetector.Staff(floor - gap * 4, floor, gap, 0, 1);
                for (var rest : SixteenthRestDetector.detect(crop, w, h, List.of(region), List.of(staff), List.of()))
                    if (rest.kind() == ScoreRestEvent.Kind.LITERAL && rest.durationBeats() == .5
                            && Math.abs(left + rest.positionInMeasure() * w - x) <= gap * .35f
                            && Math.abs(top + rest.pageY() * h - y) <= gap * .35f) return true;
            }
        }
        return false;
    }

    private static boolean provesRecoveredSystems(List<MeasureRegion> before, List<MeasureRegion> after,
            List<Center> discovered, byte[] labels, byte[] gray, int width, int height) {
        if (discovered.size() < 8) return false;
        var perMeasure = new java.util.HashMap<Integer, Integer>();
        for (var center : discovered) {
            if (!originalHead(center, labels, gray, width, height)) return false;
            perMeasure.merge(center.measure(), 1, Integer::sum);
        }
        var populated = perMeasure.entrySet().stream().filter(entry -> entry.getValue() >= 4)
                .map(entry -> after.get(entry.getKey())).toList();
        for (var upper : populated)
            for (var lower : populated) {
                float commonLeft = Math.max(upper.left(), lower.left());
                float commonRight = Math.min(upper.right(), lower.right());
                if (lower.top() - upper.bottom() < STAFF_BAND_HEIGHT * .5 || commonRight <= commonLeft)
                    continue;
                float upperBand = (upper.top() + upper.bottom()) * .5f;
                float lowerBand = (lower.top() + lower.bottom()) * .5f;
                float x = (commonLeft + commonRight) * .5f;
                for (var merged : before)
                    if (merged.left() < x && merged.right() > x
                            && merged.top() < upperBand && merged.bottom() > lowerBand)
                        return true;
            }
        return false;
    }

    private static boolean originalHead(Center center, byte[] labels, byte[] gray, int width, int height) {
        int x = (int) Math.round(center.x() * width), y = (int) Math.round(center.y() * height);
        int radius = Math.max(2, width / 320);
        if (x < radius || y < radius || x >= width - radius || y >= height - radius) return false;
        int at = y * width + x;
        if (labels[at] != OmrMeasurePostProcessor.NOTEHEAD || (gray[at] & 255) >= 155) return false;
        int side = 2 * radius + 1;
        int minimum = (side * side + 3) / 4;
        for (int row = y - radius; row <= y + radius; row++)
            for (int col = x - radius; col <= x + radius; col++) {
                at = row * width + col;
                if (labels[at] == OmrMeasurePostProcessor.NOTEHEAD && (gray[at] & 255) < 155
                        && --minimum == 0) return true;
            }
        return false;
    }

    /**
     * A run of table marks in the safety apron can look like an entire staff band.
     * Every removed center must still lie beyond the same fitted paper side and
     * on the dark side of a local transition measured on the original photo.
     */
    private boolean losesOnlyProvedExteriorApron(
            List<Center> before, boolean[] used, byte[] gray, int width, int height) {
        if (gray == null || width < 512 || height < 512 || gray.length != (long) width * height)
            return false;
        int provedSide = -1;
        for (int i = 0; i < before.size(); i++) {
            if (used[i]) continue;
            Center center = before.get(i);
            double x = center.x() * GRID - .5, y = center.y() * GRID - .5;
            int side = outsideSide(2, x, y, .45) ? 2 : outsideSide(3, x, y, .45) ? 3 : -1;
            if (side < 0 || provedSide >= 0 && side != provedSide
                    || !locallyOutsidePaper(gray, width, height, center, side)) return false;
            provedSide = side;
        }
        return provedSide >= 0;
    }

    private boolean locallyOutsidePaper(byte[] gray, int width, int height, Center center, int side) {
        double cell = width / (double) GRID;
        int inward = side == 2 ? 1 : -1;
        int witnesses = 0;
        for (int row = -1; row <= 1; row++) {
            int py = (int) Math.round(center.y() * height + row * height / (2.0 * GRID));
            double depth = edges[side].at(gridCoordinate(py, height));
            double edge = (side == 2 ? depth + .5 : LAST - depth + .5) * cell;
            int paper = patchBrightness(gray, width, height, edge + inward * .65 * cell, py);
            int near = patchBrightness(gray, width, height, center.x() * width + inward * .15 * cell, py);
            int far = patchBrightness(gray, width, height, center.x() * width - inward * .45 * cell, py);
            if (paper >= 150 && near >= 0 && far >= 0 && paper - Math.max(near, far) >= 26)
                witnesses++;
        }
        return witnesses >= 2;
    }

    private static int patchBrightness(byte[] gray, int width, int height, double x, int y) {
        int radius = Math.max(1, width / (GRID * 8));
        int center = (int) Math.round(x);
        if (center - radius < 0 || center + radius >= width || y - radius < 0 || y + radius >= height)
            return -1;
        int sum = 0;
        for (int row = y - radius; row <= y + radius; row++)
            for (int col = center - radius; col <= center + radius; col++)
                sum += gray[row * width + col] & 255;
        int diameter = 2 * radius + 1;
        return sum / (diameter * diameter);
    }

    private static int firstNearbyCenter(List<Center> sorted, double y) {
        int lo = 0, hi = sorted.size();
        while (lo < hi) {
            int mid = lo + (hi - lo) / 2;
            if (sorted.get(mid).y() - y < -POSITION_TOLERANCE) lo = mid + 1;
            else hi = mid;
        }
        return lo;
    }

    private static boolean retainsPopulatedBands(List<Center> before, boolean[] used) {
        int end = 0, matched = 0;
        for (int start = 0; start < before.size(); start++) {
            double limit = before.get(start).y() + STAFF_BAND_HEIGHT;
            while (end < before.size() && before.get(end).y() <= limit) {
                if (used[end]) matched++;
                end++;
            }
            int notes = end - start;
            // Coarse vertical coverage catches a missing staff even when global counts look safe.
            if (notes >= 8 && matched * 3 < notes) return false;
            if (used[start]) matched--;
        }
        return true;
    }

    private int outsideCount(ScorePageInterpretation page) {
        int count = 0;
        for (ScoreNoteEvent note : page.notes()) {
            if (isOutside(center(page, note))) count++;
        }
        return count;
    }

    private List<Center> interiorCenters(ScorePageInterpretation page) {
        var inside = new ArrayList<Center>();
        // Opposing voices can share a single printed oval. Compare that physical
        // position once even when only the corrected frame exposes both stems.
        var shafts = new java.util.HashMap<Center, Integer>();
        for (ScoreNoteEvent note : page.notes()) {
            Center center = center(page, note);
            if (isOutside(center)) continue;
            int direction = note.stemDirection();
            if (direction != 0) {
                Integer first = shafts.putIfAbsent(center, direction);
                if (first != null && first == -direction) continue;
            }
            inside.add(center);
        }
        return inside;
    }

    private record Center(double x, double y, int measure) {}

    private static Center center(ScorePageInterpretation page, ScoreNoteEvent note) {
        var measure = page.measures().get(note.measureIndex());
        return new Center(measure.left() + (measure.right() - measure.left()) * note.positionInMeasure(),
                note.pageY(), note.measureIndex());
    }

    private boolean isOutside(Center center) {
        return outside(center.x() * GRID - .5, center.y() * GRID - .5);
    }

    /** A heavily textured surround can produce symbols inside the conservative margin.
     * Refine only the sampled flanks of a fully visible sheet during an existing retry. */
    private boolean contaminatedFlanks(ScorePageInterpretation page) {
        if (tightSide >= 0 || geometryRetry || isClippedFrame() || !hasExteriorNotes(page)) return false;
        int left = 0, right = 0;
        for (var note : page.notes()) {
            var point = center(page, note);
            double x = point.x() * GRID - .5, y = point.y() * GRID - .5;
            if (!sampledSide(2, x, y)) continue;
            if (outsideSide(2, x, y, MARGIN)) left++;
            if (outsideSide(3, x, y, MARGIN)) right++;
            if (left >= 2 && right >= 2) return true;
        }
        return false;
    }

    private void refineFlanks(byte[] labels, byte[] gray, byte[] companion, byte[] original,
            int width, int height) {
        int radius = width / 80;
        for (int y = 0; y < height; y++) {
            double along = gridCoordinate(y, height);
            if (!sampledSide(2, 0, along)) continue;
            for (int side = 2; side <= 3; side++) {
                int offset = y * width;
                int step = side == 2 ? 1 : -1;
                int start = side == 2 ? offset : offset + width - 1;
                int margin = (int) Math.ceil((edges[side].at(along) - MARGIN + .5) * width / GRID - .5);
                if (margin < radius || margin >= width / 3) continue;
                int cut = verifiedPaperStart(original, start, step, margin + width / 40, radius);
                if (cut < margin + width / GRID) continue;
                int first = side == 2 ? offset + margin : offset + width - cut;
                whiten(labels, gray, companion, first, first + cut - margin);
            }
        }
    }

    private static int verifiedPaperStart(byte[] gray, int offset, int step, int limit, int radius) {
        int dark = 0, bright = 0;
        for (int i = 0; i < radius * 2; i++) {
            int v = gray[offset + i * step] & 255;
            if (i < radius) dark += v;
            else bright += v;
        }
        int best = 0, cutoff = 0;
        for (int i = radius; i <= limit; i++) {
            if (bright >= 190 * radius && dark <= 125 * radius && bright - dark > best) {
                best = bright - dark;
                cutoff = i;
            }
            int next = gray[offset + step * i] & 255;
            dark += next - (gray[offset + step * (i - radius)] & 255);
            bright += (gray[offset + step * (i + radius)] & 255) - next;
        }
        return cutoff;
    }

    void maskOutside(byte[] labels, byte[] gray, byte[] corrected, int width, int height) {
        for (int y = 0; y < height; y++) {
            double gridY = gridCoordinate(y, height);
            int left = 0;
            int right = width - 1;
            while (left <= right && outside(gridCoordinate(left, width), gridY)) left++;
            while (right >= left && outside(gridCoordinate(right, width), gridY)) right--;
            int offset = y * width;
            whiten(labels, gray, corrected, offset, offset + left);
            whiten(labels, gray, corrected, offset + right + 1, offset + width);
        }
    }

    private boolean outside(double x, double y) {
        return outsideSide(0, x, y, MARGIN)
                || outsideSide(1, x, y, MARGIN)
                || outsideSide(2, x, y, MARGIN)
                || outsideSide(3, x, y, MARGIN)
                || tightSide >= 0 && sampledSide(tightSide, x, y)
                        && outsideSide(tightSide, x, y, WHOLE_MEASURE_MARGIN);
    }

    private static boolean sampledSide(int side, double x, double y) {
        double along = side < 2 ? x : y;
        return along >= FIRST_SAMPLE - 2 && along <= FIRST_SAMPLE + 2 * SAMPLE_COUNT;
    }

    private boolean outsideSide(int side, double x, double y, double margin) {
        double depth = switch (side) {
            case 0 -> y;
            case 1 -> LAST - y;
            case 2 -> x;
            default -> LAST - x;
        };
        return edges[side] != null && depth + margin < edges[side].at(side < 2 ? x : y);
    }

    private static void whiten(byte[] labels, byte[] gray, byte[] corrected, int start, int end) {
        Arrays.fill(labels, start, end, (byte) 0);
        Arrays.fill(gray, start, end, (byte) 255);
        if (corrected != null) Arrays.fill(corrected, start, end, (byte) 255);
    }

    private static double gridCoordinate(int position, int length) {
        return (position + .5) * GRID / length - .5;
    }

    private static int[][] sample(byte[] gray, int width, int height) {
        int[][] grid = new int[GRID][GRID];
        int[] columns = new int[GRID * 4];
        int[] rows = new int[GRID * 4];
        for (int sample = 0; sample < columns.length; sample++) {
            columns[sample] = (int) ((2L * sample + 1) * width / (2 * columns.length));
            rows[sample] = (int) ((2L * sample + 1) * height / (2 * rows.length));
        }
        for (int y = 0; y < GRID; y++) {
            for (int x = 0; x < GRID; x++) {
                int sum = 0;
                for (int dy = 0; dy < 4; dy++) {
                    int row = rows[4 * y + dy] * width;
                    for (int dx = 0; dx < 4; dx++) sum += gray[row + columns[4 * x + dx]] & 255;
                }
                grid[y][x] = (sum + 8) / 16;
            }
        }
        return grid;
    }

    private record Edge(double slope, double intercept) {
        double at(double coordinate) {
            return slope * coordinate + intercept;
        }
    }

    // Trace the three strongest separated dark-to-light transitions at each cross-section.
    private static Edge findEdge(int[][] grid, int side) {
        return findEdge(grid, side, MAX_DEPTH, .45);
    }

    private static Edge findEdge(int[][] grid, int side, int maxDepth, double maxSlope) {
        return findEdge(grid, side, maxDepth, maxSlope, FIRST_SAMPLE, SAMPLE_COUNT);
    }

    private static Edge findEdge(int[][] grid, int side, int maxDepth, double maxSlope,
            int firstSample, int sampleCount) {
        return fitEdge(edgeTransitions(grid, side, maxDepth, firstSample, sampleCount),
                maxSlope, firstSample, 0, 19, 44);
    }

    private record EdgeTransitions(int[][] depths, int[][] strengths) {}

    private static EdgeTransitions edgeTransitions(int[][] grid, int side, int maxDepth,
            int firstSample, int sampleCount) {
        int[][] depths = new int[sampleCount][PEAKS];
        int[][] strengths = new int[sampleCount][PEAKS];
        int[] contrast = new int[maxDepth + 1];
        int[] window = new int[5];
        for (int i = 0; i < sampleCount; i++) {
            int along = firstSample + 2 * i;
            for (int depth = 2; depth <= maxDepth; depth++) {
                int dark = median(grid, side, along, Math.max(0, depth - 5), depth - 1, window);
                int light = median(grid, side, along, depth + 1, depth + 6, window);
                int edgeStep = gridPixel(grid, side, along, depth + 1)
                        - gridPixel(grid, side, along, depth - 1);
                // The wider windows prove a bright interior and dark surround. Local slope
                // locates the transition within that plateau instead of choosing the deepest cell.
                contrast[depth] = light >= 135 && light - dark >= 19 && edgeStep > 6
                        ? Math.min(64, light - dark) + edgeStep : 0;
            }
            for (int peak = 0; peak < PEAKS; peak++) {
                int best = 0;
                for (int depth = 2; depth <= maxDepth; depth++)
                    if (contrast[depth] >= contrast[best]) best = depth;
                if (contrast[best] == 0) break;
                depths[i][peak] = best;
                strengths[i][peak] = contrast[best];
                Arrays.fill(contrast, Math.max(2, best - 3), Math.min(maxDepth + 1, best + 4), 0);
            }
        }
        return new EdgeTransitions(depths, strengths);
    }

    private static int median(int[][] grid, int side, int along, int first, int last, int[] window) {
        for (int depth = first; depth < last; depth++) {
            window[depth - first] = gridPixel(grid, side, along, depth);
        }
        int count = last - first;
        Arrays.sort(window, 0, count);
        return (window[(count - 1) / 2] + window[count / 2]) / 2;
    }

    private static int gridPixel(int[][] grid, int side, int along, int depth) {
        return switch (side) {
            case 0 -> grid[depth][along];
            case 1 -> grid[LAST - depth][along];
            case 2 -> grid[along][depth];
            default -> grid[along][LAST - depth];
        };
    }

    private static Edge fitEdge(EdgeTransitions transitions, double maxSlope, int firstSample,
            int sign, int minSupport, int minSpan) {
        int[][] depths = transitions.depths(), strengths = transitions.strengths();
        int bestSupport = 0;
        int bestStrength = 0;
        Edge result = null;
        for (int first = 0; first < depths.length; first++) {
            for (int last = first + 11; last < depths.length; last++) {
                for (int a : depths[first]) {
                    if (a == 0) continue;
                    for (int b : depths[last]) {
                        if (b == 0) continue;
                        // Fit without preferring frontal lines. A strongly angled winner is rejected.
                        double slope = (b - a) / (2.0 * (last - first));
                        if (Math.abs(slope) > maxSlope || sign != 0 && sign * slope < .04) continue;
                        double intercept = a - slope * (firstSample + 2 * first);
                        int support = 0, strength = 0, start = -1, end = -1;
                        double x = 0, y = 0, xx = 0, xy = 0;
                        for (int i = 0; i < depths.length; i++) {
                            int along = firstSample + 2 * i;
                            double predicted = slope * along + intercept;
                            int p = 0;
                            while (p < PEAKS && depths[i][p] > 0 && Math.abs(depths[i][p] - predicted) > 2)
                                p++;
                            if (p == PEAKS || depths[i][p] == 0) continue;
                            if (start < 0) start = along;
                            end = along;
                            int depth = depths[i][p];
                            support++;
                            strength += Math.min(strengths[i][p], 96);
                            x += along;
                            y += depth;
                            xx += along * along;
                            xy += along * depth;
                        }
                        if (support < minSupport || end - start < minSpan || support < bestSupport
                                || (support == bestSupport && strength <= bestStrength))
                            continue;
                        double fittedSlope = (support * xy - x * y) / (support * xx - x * x);
                        if (sign != 0 && sign * fittedSlope < .04) continue;
                        bestSupport = support;
                        bestStrength = strength;
                        result = new Edge(fittedSlope, (y - fittedSlope * x) / support);
                    }
                }
            }
        }
        return result;
    }
}
