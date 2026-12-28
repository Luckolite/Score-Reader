// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/** Projects visual output back to the supplied page after the written clocks have been resolved. */
final class CameraSourceProjection {
    private CameraSourceProjection() {}

    static void restore(Map<String, Object> result, ScorePageInterpretation score, CameraPerspective camera,
            int width, int sourceHeight, int analysisHeight) throws ReflectiveOperationException {
        restore(result, score, camera, width, sourceHeight, width, analysisHeight);
    }

    static void restore(Map<String, Object> result, ScorePageInterpretation score, CameraPerspective camera,
            int width, int sourceHeight, int analysisWidth, int analysisHeight) throws ReflectiveOperationException {
        var geometry = new LinkedHashMap<String, Object>();
        geometry.put("analysisWidth", analysisWidth);
        geometry.put("analysisHeight", analysisHeight);
        geometry.put("sourceCorners", List.of(camera.source(0, 0), camera.source(1, 0),
                camera.source(1, 1), camera.source(0, 1)));
        geometry.put("analysisMeasureBoxes", score.measures());
        result.put("cameraPerspective", geometry);
        restoreCoordinates(result, score, camera::source, box -> region(camera, box), width, sourceHeight, analysisWidth, analysisHeight);
    }

    static void restoreLayout(Map<String, Object> result, ScorePageInterpretation score,
            ScoreLayoutMapping layout, int width, int height) throws ReflectiveOperationException {
        result.put("pageLayout", layout.geometry(score));
        restoreCoordinates(result, score, layout::source, layout::sourceRegion, width, height,
                layout.raster.width(), layout.raster.height());
    }

    static void restoreCurved(Map<String, Object> result, ScorePageInterpretation score, CameraCurvedPaper camera,
            int width, int height) throws ReflectiveOperationException {
        var geometry = new LinkedHashMap<String, Object>();
        geometry.put("analysisWidth", width);
        geometry.put("analysisHeight", height);
        geometry.put("verticalLimits", camera.verticalCurves());
        geometry.put("analysisMeasureBoxes", score.measures());
        result.put("cameraCurvature", geometry);
        restoreCoordinates(result, score, camera::source, camera::sourceRegion, width, height, width, height);
    }

    @FunctionalInterface private interface SourcePoint {
        CameraPerspective.Point apply(double x, double y);
    }

    private static void restoreCoordinates(Map<String, Object> result, ScorePageInterpretation score, SourcePoint project,
            UnaryOperator<MeasureRegion> projectRegion, int width, int sourceHeight, int analysisWidth, int analysisHeight)
            throws ReflectiveOperationException {
        result.put("width", width);
        result.put("height", sourceHeight);
        if (result.get("measureGridCandidate") instanceof MeasureGridReview.Evidence grid && grid.omitted() > 0) {
            var omitted = grid.omittedRules().stream().map(point -> {
                var source = project.apply(point.x(), point.y());
                return new MeasureGridReview.Head(unit(source.x()), unit(source.y()));
            }).toList();
            result.put("measureGridCandidate",
                    new MeasureGridReview.Evidence(grid.supported(), grid.unsupported(), grid.empty(), omitted));
        }
        var scoreData = fields(score);
        scoreData.put("measures", score.measures().stream().map(projectRegion).toList());
        var notes = new ArrayList<Map<String, Object>>(score.notes().size());
        for (var note : score.notes()) {
            var map = fields(note);
            double x = abscissa(score, note.measureIndex(), note.positionInMeasure());
            var point = project.apply(x, note.pageY());
            map.put("sourceX", unit(point.x()));
            map.put("pageY", unit(point.y()));
            if (note.openStringTouch() != null) {
                var touch = fields(note.openStringTouch());
                var location = project.apply(x, note.openStringTouch().pageY());
                touch.put("pageY", unit(location.y()));
                map.put("openStringTouch", touch);
            }
            notes.add(map);
        }
        scoreData.put("notes", notes);
        var rests = new ArrayList<Map<String, Object>>(score.rests().size());
        for (var rest : score.rests()) {
            var map = fields(rest);
            double x = abscissa(score, rest.measureIndex(), rest.positionInMeasure());
            var point = project.apply(x, rest.pageY());
            var top = project.apply(x, rest.pageY() - rest.pageHeight() / 2);
            var bottom = project.apply(x, rest.pageY() + rest.pageHeight() / 2);
            map.put("sourceX", unit(point.x()));
            map.put("pageY", unit(point.y()));
            double span = Math.abs(unit(bottom.y()) - unit(top.y()));
            // In a quarter turn the vertical extent lies along the source x axis.
            if (span == 0) span = Math.abs(unit(bottom.x()) - unit(top.x())) * width / sourceHeight;
            map.put("pageHeight", span);
            rests.add(map);
        }
        scoreData.put("rests", rests);
        result.put("score", scoreData);
        // The event maps are created by Main and never shared with the source-only fallback.
        @SuppressWarnings("unchecked") List<Map<String, Object>> events =
                (List<Map<String, Object>>) result.get("events");
        for (var event : events) {
            var source = project.apply(((Number) event.get("x")).doubleValue() / analysisWidth,
                    ((Number) event.get("y")).doubleValue() / analysisHeight);
            event.put("x", unit(source.x()) * width);
            event.put("y", unit(source.y()) * sourceHeight);
        }
    }

    private static MeasureRegion region(CameraPerspective camera, MeasureRegion box) {
        var tl = camera.source(box.left(), box.top());
        var tr = camera.source(box.right(), box.top());
        var bl = camera.source(box.left(), box.bottom());
        var br = camera.source(box.right(), box.bottom());
        return new MeasureRegion(
                (float) unit(Math.min(Math.min(tl.x(), tr.x()), Math.min(bl.x(), br.x()))),
                (float) unit(Math.max(Math.max(tl.x(), tr.x()), Math.max(bl.x(), br.x()))),
                (float) unit(Math.min(Math.min(tl.y(), tr.y()), Math.min(bl.y(), br.y()))),
                (float) unit(Math.max(Math.max(tl.y(), tr.y()), Math.max(bl.y(), br.y()))),
                box.cadenceQuarterBeats());
    }

    private static double abscissa(ScorePageInterpretation score, int index, float position) {
        MeasureRegion region = score.measures().get(index);
        return region.left() + (region.right() - region.left()) * position;
    }

    private static double unit(double value) {
        return Math.max(0, Math.min(1, value));
    }

    private static Map<String, Object> fields(Object record) throws ReflectiveOperationException {
        var fields = new LinkedHashMap<String, Object>();
        for (var component : record.getClass().getRecordComponents()) {
            fields.put(component.getName(), component.getAccessor().invoke(record));
        }
        return fields;
    }
}
