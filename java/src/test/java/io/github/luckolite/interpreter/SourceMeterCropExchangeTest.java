// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.nio.file.Files;
import java.util.*;
import org.junit.Test;

public final class SourceMeterCropExchangeTest {
    private final byte[] original = new byte[64 * 64];
    private final byte[] selected = original.clone();

    private MeterEvidence read(SourceMeterCropExchange scope, byte[] frame) {
        return scope.readCells(new byte[frame.length], frame, 64, 64,
                List.of(new MeasureRegion(.25f, .95f, .05f, .95f)),
                List.of(new MeterChangeDetector.Crop(8, 8, 24, 56, 8, 12)));
    }

    private Map<?,?> request() {
        var output = new HashMap<String,Object>();
        SourceMeterCropExchange.expose(output, List.of());
        return (Map<?,?>) output.get("sourceMeterCrops");
    }

    private String id() {
        var crops = (List<?>) request().get("crops");
        return ((SourceMeterCropExchange.Candidate) crops.get(0)).id();
    }

    @Test public void discardedRetryKeepsPriorRequestAndAcceptedRetryBindsBothFrames() throws Exception {
        selected[0] = 1;
        try (var root = SourceMeterCropExchange.open("request")) {
            read(root, original);
            String first = id();
            try (var retry = SourceMeterCropExchange.cameraRetry(original)) {
                read(retry, selected);
                assertNotEquals(first, id());
            }
            assertEquals(first, id());
            try (var retry = SourceMeterCropExchange.cameraRetry(original)) {
                read(retry, selected);
                retry.acceptRetry();
            }
            assertNotEquals(first, id());
            assertEquals(ScoreClockContextCapture.digest(original), request().get("sha256"));
        }
        assertFalse(SourceMeterCropExchange.active());
    }

    @Test public void alteredCellCannotBeRequestedOrReplayed() throws Exception {
        String key;
        try (var root = SourceMeterCropExchange.open("request");
                var retry = SourceMeterCropExchange.cameraRetry(original)) {
            read(retry, selected);
            key = id();
            selected[55 * 64 + 23] = 1;
            read(retry, selected);
            assertNull(request());
        }
        var file = Files.createTempFile("meter-response", ".txt");
        try {
            Files.writeString(file, key + " 2/4\n");
            try (var root = SourceMeterCropExchange.open(file.toString());
                    var retry = SourceMeterCropExchange.cameraRetry(original)) {
                assertTrue(read(retry, selected).changes().isEmpty());
                selected[55 * 64 + 23] = 0;
                assertEquals(List.of(new ScoreMeterChange(0, 2, 4)), read(retry, selected).changes());
                selected[0] = 1;
                assertTrue(read(retry, selected).changes().isEmpty());
                selected[0] = 0;
                original[0] = 1;
                assertTrue(read(retry, selected).changes().isEmpty());
            }
        } finally {
            Files.deleteIfExists(file);
        }
    }
}
