// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

import static org.junit.Assert.*;

public final class ProjectedSystemBraceTest {
    private static final List<MeasureRegion> BARS = List.of(
            new MeasureRegion(.1f, .4f, .1f, .35f),
            new MeasureRegion(.45f, .9f, .1f, .35f),
            new MeasureRegion(.1f, .9f, .55f, .85f));
    private static final List<MixedStaffBrace.SystemPair> BRACES = List.of(
            new MixedStaffBrace.SystemPair(0, 2, 2, bounds(BARS.get(0)), bounds(BARS.get(1))),
            new MixedStaffBrace.SystemPair(2, 1, 3, bounds(BARS.get(2)), bounds(BARS.get(2))));
    private static final CameraPerspective CROP = camera(.1, .9, .1, .85);

    private static CameraPerspective camera(double l, double r, double t, double b) {
        return CameraPerspective.layoutTransform(new CameraPerspective.Point(l, t),
                new CameraPerspective.Point(r, t), new CameraPerspective.Point(r, b),
                new CameraPerspective.Point(l, b));
    }

    private static List<Float> bounds(MeasureRegion b) {
        return List.of(b.left(), b.right(), b.top(), b.bottom());
    }

    private static Map<String, Object> restore(CameraPerspective crop, List<?> braces) throws Exception {
        var score = new ScorePageInterpretation(BARS, List.of());
        var result = new LinkedHashMap<String, Object>();
        result.put("events", List.of());
        result.put("printedSystemBraces", braces);
        CameraSourceProjection.restore(result, score, crop, 1000, 1200, 800, 900);
        return result;
    }

    @Test public void projectingOmittedRulesPreservesTheMultiRestVeto() throws Exception {
        var score = new ScorePageInterpretation(BARS, List.of());
        var point = new MeasureGridReview.Head(.25, .25);
        for (boolean protectedRest : new boolean[]{false, true}) {
            var result = new LinkedHashMap<String, Object>();
            result.put("events", List.of());
            result.put("measureGridCandidate",
                    new MeasureGridReview.Evidence(4, 2, 1, List.of(point), protectedRest));
            CameraSourceProjection.restore(result, score, CROP, 1000, 1200, 800, 900);
            var grid = (MeasureGridReview.Evidence) result.get("measureGridCandidate");
            assertEquals(protectedRest, grid.hasMultiRest());
            assertEquals(4, grid.supported());
            assertEquals(2, grid.unsupported());
            assertEquals(1, grid.empty());
            assertEquals(1, grid.omitted());
            var mapped = CROP.source(point.x(), point.y());
            assertEquals(mapped.x(), grid.omittedRules().get(0).x(), 1e-6);
            assertEquals(mapped.y(), grid.omittedRules().get(0).y(), 1e-6);
        }
    }

    @Test public void cropKeepsSystemOwnersAndOriginalAnalysisEvidence() throws Exception {
        var page = restore(CROP, BRACES);
        var boxes = (List<?>) ((Map<?, ?>) page.get("score")).get("measures");
        var pairs = (List<?>) page.get("printedSystemBraces");
        assertEquals(2, pairs.size());
        for (int i = 0; i < pairs.size(); i++) {
            var pair = (MixedStaffBrace.SystemPair) pairs.get(i);
            int start = pair.firstMeasureIndex(), end = start + pair.measureCount() - 1;
            assertEquals(BRACES.get(i).staffCount(), pair.staffCount());
            assertEquals(bounds((MeasureRegion) boxes.get(start)), pair.openingBounds());
            assertEquals(bounds((MeasureRegion) boxes.get(end)), pair.closingBounds());
        }
        assertEquals(BARS, ((Map<?, ?>) page.get("cameraPerspective")).get("analysisMeasureBoxes"));
        assertNotEquals(BARS, boxes);
        assertEquals(BRACES, MixedStaffBrace.retain(BRACES, BARS));
    }

    @Test public void doNotRepairStaleOrPartiallyOwnedBounds() throws Exception {
        var stale = new MixedStaffBrace.SystemPair(0, 2, 2, bounds(BARS.get(1)), bounds(BARS.get(1)));
        assertFalse(restore(CROP, List.of(stale, BRACES.get(1))).containsKey("printedSystemBraces"));
        assertFalse(restore(CROP, List.of(BRACES.get(0))).containsKey("printedSystemBraces"));
        assertFalse(restore(CROP, List.of("unknown")).containsKey("printedSystemBraces"));
    }

    @Test public void rejectCrossedSystemOrderAndCollapsedCrops() throws Exception {
        assertFalse(restore(camera(.1, .9, .95, .05), BRACES).containsKey("printedSystemBraces"));
        assertFalse(restore(camera(.9, .1, .05, .95), BRACES).containsKey("printedSystemBraces"));
        assertFalse(restore(camera(-.6, .4, 0, 1), BRACES).containsKey("printedSystemBraces"));
        var turned = CameraPerspective.layoutTransform(new CameraPerspective.Point(1, 0),
                new CameraPerspective.Point(1, 1), new CameraPerspective.Point(0, 1),
                new CameraPerspective.Point(0, 0));
        assertFalse(restore(turned, BRACES).containsKey("printedSystemBraces"));
    }

    @Test public void onlyARegisteredSpreadRestoresAnOverlappingSystemBoundary() throws Exception {
        var gray = new byte[1200 * 850];
        java.util.Arrays.fill(gray, (byte) 255);
        var regions = List.of(new ScoreImageLayout.Region(0, 0, .5, 1, 0),
                new ScoreImageLayout.Region(.5, 0, 1, 1, 0));
        var layout = ScoreLayoutMapping.prepare(regions, gray, 1200, 850, null);
        var result = new LinkedHashMap<String, Object>();
        result.put("events", List.of());
        result.put("printedSystemBraces", BRACES);
        CameraSourceProjection.restoreLayout(result, new ScorePageInterpretation(BARS, List.of()), layout, 1200, 850);
        var pairs = (List<?>) result.get("printedSystemBraces");
        assertEquals(2, pairs.size());
        var boxes = (List<?>) ((Map<?, ?>) result.get("score")).get("measures");
        assertEquals(bounds((MeasureRegion) boxes.get(2)), ((MixedStaffBrace.SystemPair) pairs.get(1)).openingBounds());
        assertTrue(((MeasureRegion) boxes.get(1)).bottom() >= ((MeasureRegion) boxes.get(2)).top());
    }
}
