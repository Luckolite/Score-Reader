// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import io.github.luckolite.interpreter.CameraPerspective.Point;
import io.github.luckolite.interpreter.CameraPerspective.Rasters;
import io.github.luckolite.interpreter.ScoreImageLayout.Region;

/** A single physical page can contain two logical pages in reading order. */
final class ScoreLayoutMapping {
    private final List<Region> regions;
    private final double boundary;
    final Rasters raster;

    private ScoreLayoutMapping(List<Region> regions, double boundary, Rasters raster) {
        this.regions = regions;
        this.boundary = boundary;
        this.raster = raster;
    }

    static List<Region> regions(String mode, byte[] gray, int width, int height) {
        var left = new Region(0, 0, .5, 1, 0);
        var right = new Region(.5, 0, 1, 1, 0);
        return switch (mode) {
            case "single" -> List.of();
            case "rotate-left" -> List.of(new Region(0, 0, 1, 1, 1));
            case "rotate-right" -> List.of(new Region(0, 0, 1, 1, 3));
            case "rotate-180" -> List.of(new Region(0, 0, 1, 1, 2));
            case "auto", "left", "right", "spread" -> {
                var found = ScoreImageLayout.detect(gray, width, height);
                if (mode.equals("auto")) yield found;
                var pair = found.size() == 2 ? found : List.of(left, right);
                yield mode.equals("spread") ? pair : List.of(pair.get(mode.equals("left") ? 0 : 1));
            }
            default -> throw new IllegalArgumentException("Unknown page layout");
        };
    }

    static boolean keepTabSource(List<TablatureDecoder.Staff> tabs) {
        // A single selected half can still have a two-page preview.
        return TablatureDecoder.hasPrintedAuthority(tabs);
    }

    static ScoreLayoutMapping prepare(List<Region> regions, byte[] gray, int width, int height,
            DistantSheet.Original source) {
        if (ScoreImageLayout.insetSystem(regions, width, height)
                && !ScoreImageLayout.sufficientDetail(regions.get(0), source, width, height)) return null;
        int target = BookSpread.analysisWidth(regions, Math.min(width, 2048));
        if (source != null) {
            if (source.width() <= width || Math.abs((double) source.height() * width / source.width() - height) > 1)
                throw new IllegalArgumentException("Original and preview dimensions disagree");
            gray = source.pixels();
            width = source.width();
            height = source.height();
        }
        var a = ScoreLayoutRaster.crop(regions.get(0), gray, width, height, target);
        if (a == null) return null;
        if (regions.size() == 1) return new ScoreLayoutMapping(regions, 1, a);
        var b = ScoreLayoutRaster.crop(regions.get(1), gray, width, height, target);
        if (b == null || a.gray().length + b.gray().length > 20_000_000) return null;
        int total = a.height() + b.height();
        var joined = Arrays.copyOf(a.gray(), target * total);
        System.arraycopy(b.gray(), 0, joined, a.gray().length, b.gray().length);
        return new ScoreLayoutMapping(regions, (double) a.height() / total,
                new Rasters(null, joined, joined, target, total));
    }

    // The review transport authenticates the full rectified raster. Keep its
    // normalized regions and division, but scale event pixels by the new dimensions.
    ScoreLayoutMapping reviewed(Rasters review) {
        if (review.width() != RecognitionReview.retryWidth(raster.width()) || review.height() <= 0
                || Math.abs((double) review.height() * raster.width() / review.width() - raster.height()) > 1.6)
            throw new IllegalArgumentException("Unexpected layout review dimensions");
        return new ScoreLayoutMapping(regions, boundary, review);
    }

    boolean supports(ScorePageInterpretation score) {
        if (regions.size() == 1) return true;
        int above = 0, below = 0;
        for (var m : score.measures()) {
            if (m.top() >= boundary) below++;
            else if (below == 0 && m.bottom() <= boundary) above++;
            else return false;
        }
        if (above == 0 || below == 0) return false;
        int first = 0, second = 0;
        for (var note : score.notes()) {
            if (note.measureIndex() < 0 || note.measureIndex() >= score.measures().size()) return false;
            boolean onFirst = note.measureIndex() < above;
            if ((note.pageY() < boundary) != onFirst) return false;
            if (onFirst) first++;
            else second++;
        }
        for (var rest : score.rests()) {
            if (rest.measureIndex() < 0 || rest.measureIndex() >= score.measures().size()) return false;
        }
        int minimum = regions.get(0).plane() == null ? 4 : 2;
        return first >= minimum && second >= minimum;
    }

    private Point source(double x, double y, boolean second) {
        Region r = regions.get(second ? 1 : 0);
        y = second ? (y - boundary) / (1 - boundary) : y / boundary;
        double u = switch (r.turns()) { case 1 -> 1-y; case 2 -> 1-x; case 3 -> y; default -> x; };
        double v = switch (r.turns()) { case 1 -> x; case 2 -> 1-y; case 3 -> 1-x; default -> y; };
        double px = r.left() + u * (r.right() - r.left());
        double py = r.sourceY(px, r.top() + v * (r.bottom() - r.top()));
        return new Point(r.sourceX(px, py), py);
    }

    Point source(double x, double y) {
        return source(x, y, regions.size() == 2 && y >= boundary);
    }

    MeasureRegion sourceRegion(MeasureRegion box) {
        boolean second = regions.size() == 2 && box.top() >= boundary;
        Point a = source(box.left(), box.top(), second), b = source(box.right(), box.bottom(), second);
        Point c = source(box.right(), box.top(), second), d = source(box.left(), box.bottom(), second);
        return new MeasureRegion(unit(Math.min(Math.min(a.x(), b.x()), Math.min(c.x(), d.x()))),
                unit(Math.max(Math.max(a.x(), b.x()), Math.max(c.x(), d.x()))),
                unit(Math.min(Math.min(a.y(), b.y()), Math.min(c.y(), d.y()))),
                unit(Math.max(Math.max(a.y(), b.y()), Math.max(c.y(), d.y()))), box.cadenceQuarterBeats());
    }

    private static float unit(double x) {
        return (float) Math.min(1, Math.max(0, x));
    }

    Map<String,Object> geometry(ScorePageInterpretation score) {
        return Map.of("regions", regions, "analysisWidth", raster.width(), "analysisHeight", raster.height(),
                "division", boundary, "analysisMeasureBoxes", score.measures());
    }

    SheetInterpreter.Annotations rectify(SheetInterpreter.Annotations input) {
        var numbers = new ArrayList<SheetInterpreter.NumberToken>();
        var tempos = new ArrayList<SheetInterpreter.NumberToken>();
        var rests = new ArrayList<SheetInterpreter.NumberToken>();
        var words = new ArrayList<SheetInterpreter.Word>();
        for (int i = 0; i < regions.size(); i++) {
            boolean second = i == 1;
            // Extend the inverse affine map over the whole stacked plane.
            var projection = CameraPerspective.layoutTransform(source(0,0,second), source(1,0,second),
                    source(1,1,second), source(0,1,second));
            var r = regions.get(i);
            var part = projection.rectify(new SheetInterpreter.Annotations(
                    input.measureNumbers().stream().filter(n -> inside(r,n.left(),n.right(),n.top(),n.bottom())).toList(),
                    input.tempoNumbers().stream().filter(n -> inside(r,n.left(),n.right(),n.top(),n.bottom())).toList(),
                    input.restCounts().stream().filter(n -> inside(r,n.left(),n.right(),n.top(),n.bottom())).toList(),
                    input.words().stream().filter(n -> inside(r,n.left(),n.right(),n.top(),n.bottom())).toList(),
                    input.meters(), List.of()));
            numbers.addAll(part.measureNumbers());
            tempos.addAll(part.tempoNumbers());
            rests.addAll(part.restCounts());
            words.addAll(part.words());
        }
        return new SheetInterpreter.Annotations(numbers, tempos, rests, words, input.meters(), List.of());
    }

    private static boolean inside(Region r, double l, double h, double t, double b) {
        double y = (t + b) / 2;
        double x = r.analysisX((l + h) / 2, y);
        y = r.analysisY(x, y);
        return x >= r.left() && x < r.right() && y >= r.top() && y < r.bottom();
    }
}
