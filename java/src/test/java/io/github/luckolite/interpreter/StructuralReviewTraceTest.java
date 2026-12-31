// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.io.DataOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public final class StructuralReviewTraceTest {
    @Rule public final TemporaryFolder directory = new TemporaryFolder();

    private Path file(String name) { return directory.getRoot().toPath().resolve(name); }

    @Test public void partialRawWinRequestsDetailOnceAndKeepsUnresolvedBoundariesVisible() {
        var camera = new MeasureGridReview.Evidence(6, 4);
        var raw = new MeasureGridReview.Evidence(6, 2);
        assertTrue(MeasureGridReview.stronger(camera, raw, List.of()));
        var preview = new HashMap<String, Object>();
        assertTrue(Main.retainGridReview(preview, raw, true));
        assertEquals(Map.of("measureGridUncertain", true, "reviewRequest", true,
                "structureReviewRequested", true), preview);
        var response = new HashMap<String, Object>();
        assertTrue(Main.retainGridReview(response, raw, false));
        assertEquals(Map.of("measureGridUncertain", true), response);
    }

    @Test public void recoveredGridDoesNotInheritTheRejectedFramesWarning() {
        var response = new HashMap<String, Object>();
        assertFalse(Main.retainGridReview(response, new MeasureGridReview.Evidence(8, 0), true));
        assertTrue(response.isEmpty());
    }

    @Test public void omittedRuleUsesAcceptedCropOnlyOnTheInitialRequest() {
        var grid = new MeasureGridReview.Evidence(4, 0, 0, List.of(new MeasureGridReview.Head(.4, .6)));
        var preview = new HashMap<String, Object>();
        preview.put("cropAccepted", true);
        assertTrue(Main.retainGridReview(preview, grid, true));
        assertEquals(true, preview.get("cropStructureReviewRequested"));
        var response = new HashMap<String, Object>();
        response.put("cropAccepted", true);
        assertTrue(Main.retainGridReview(response, grid, false));
        assertEquals(Map.of("cropAccepted", true, "measureGridUncertain", true), response);
    }

    private String[] args() {
        return new String[]{file("blank.gz").toString(), file("score.json").toString(), "4", "4", "0",
                "--page-index", "2"};
    }

    @Test public void sameWorkerWritesOnlyForAnEmptyMarkerAndLeavesScoreBytesIntact() throws Exception {
        var marker = file("score.structure.jsonl");
        var output = file("score.json");
        try (var out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(file("blank.gz"))))) {
            out.writeInt(0x52535031);
            out.writeInt(128);
            out.writeInt(96);
            out.write(new byte[128 * 96]);
            for (int i = 0; i < 128 * 96; i++) out.writeByte(255);
        }
        var worker = new Main.ReviewSession();
        Main.decode(args(), worker);
        assertFalse(Files.exists(marker));
        var baseline = Files.readAllBytes(output);
        Files.createFile(marker);
        Main.decode(args(), worker);
        assertArrayEquals(baseline, Files.readAllBytes(output));
        var records = Files.readAllLines(marker);
        assertTrue(records.stream().allMatch(line -> line.contains("\"page\":2") && !line.contains("score.json")));
        assertTrue(records.stream().anyMatch(line -> line.contains("\"route\":\"camera\"")));
        assertTrue(records.stream().anyMatch(line -> line.contains("\"route\":\"raw\"")));
        Main.decode(args(), worker);
        assertEquals(records, Files.readAllLines(marker));
        Files.delete(marker);
        Main.decode(args(), worker);
        assertFalse(Files.exists(marker));
        assertArrayEquals(baseline, Files.readAllBytes(output));
    }

    @Test public void onlySemanticCountsAreWrittenAndTheSinkIsBounded() throws Exception {
        var marker = Files.createFile(file("score.structure.jsonl"));
        try (var trace = StructuralReviewTrace.open(args())) {
            trace.frame(2, 128, 96);
            var check = trace.comparison();
            assertNotNull(check);
            check.required = 18;
            check.matched = 17;
            check.reason = "headOverlap";
            trace.event("grid", "rejected", "x".repeat(1025));
            for (int i = 0; i < 64; i++)
                trace.decision("grid", false, new MeasureGridReview.Evidence(10, 2),
                        new MeasureGridReview.Evidence(12, 0), check);
        }
        var records = Files.readAllLines(marker);
        assertEquals(32, records.size());
        for (var line : records) {
            assertTrue(line.contains("\"matched\":17"));
            assertTrue(line.contains("\"required\":18"));
            assertTrue(line.contains("\"reason\":\"headOverlap\""));
            assertTrue(line.contains("\"supported\":10"));
        }
    }

    @Test public void aSymbolicLinkCannotEnableTracing() throws Exception {
        var target = Files.createFile(file("target"));
        try {
            Files.createSymbolicLink(file("score.structure.jsonl"), target);
        } catch (java.io.IOException | UnsupportedOperationException | SecurityException unavailable) {
            org.junit.Assume.assumeNoException(unavailable);
        }
        try (var trace = StructuralReviewTrace.open(args())) {
            assertNull(trace.comparison());
            trace.event("raw", "accepted", "geometry");
        }
        assertEquals(0L, Files.size(target));
    }

    @Test public void directoryIsNotAFileMarker() throws Exception {
        var marker = Files.createDirectory(file("score.structure.jsonl"));
        try (var trace = StructuralReviewTrace.open(args())) {
            assertNull(trace.comparison());
            trace.event("layout", "accepted", "geometry");
        }
        assertTrue(Files.isDirectory(marker));
    }
}
