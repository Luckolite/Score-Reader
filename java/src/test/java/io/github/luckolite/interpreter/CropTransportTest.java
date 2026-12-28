// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.zip.GZIPOutputStream;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public final class CropTransportTest {
    @Rule public TemporaryFolder files = new TemporaryFolder();

    @Test public void scaledCropProjectsEventsBackToPreviewPixels() throws Exception {
        var camera = CameraPerspective.distantSheet(new CameraPerspective.Point(.2, .1),
                new CameraPerspective.Point(.8, .1), new CameraPerspective.Point(.8, .9),
                new CameraPerspective.Point(.2, .9), 1400);
        var event = new java.util.LinkedHashMap<String, Object>(java.util.Map.of("x", 256, "y", 700));
        var result = new java.util.LinkedHashMap<String, Object>();
        result.put("events", java.util.List.of(event));
        result.put("measureGridCandidate", new MeasureGridReview.Evidence(2, 0, 0,
                java.util.List.of(new MeasureGridReview.Head(.25, .5))));
        CameraSourceProjection.restore(result, new ScorePageInterpretation(java.util.List.of(), java.util.List.of()),
                camera, 2048, 1600, 1024, 1400);
        assertEquals(2048, result.get("width"));
        assertEquals(1024, ((java.util.Map<?, ?>) result.get("cameraPerspective")).get("analysisWidth"));
        assertEquals(.35 * 2048, (double) event.get("x"), .001);
        assertEquals(800, (double) event.get("y"), .001);
        var omitted = ((MeasureGridReview.Evidence) result.get("measureGridCandidate")).omittedRules().get(0);
        assertEquals(.35, omitted.x(), .001);
        assertEquals(.5, omitted.y(), .001);
    }

    @Test public void validatesBothRastersAndRetainsOriginalWhenEnlargementIsEmpty() throws Exception {
        var root = files.getRoot().toPath();
        var page = root.resolve("page.gz");
        var score = root.resolve("score.json");
        var request = root.resolve("crop.gray");
        var response = root.resolve("crop.mask");
        int w = 768, h = 768;
        byte[] gray = new byte[w * h];
        Arrays.fill(gray, (byte) 70);
        for (int y = 128; y < 640; y++) {
            int row = y * w + 192;
            Arrays.fill(gray, row, row + 384, (byte) 255);
            int dy = (y - 128) % 120;
            if (dy >= 35 && dy <= 59 && (dy - 35) % 6 == 0)
                Arrays.fill(gray, row + 26, row + 358, (byte) 10);
        }
        try (var out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(page)))) {
            out.writeInt(0x52535031);
            out.writeInt(w);
            out.writeInt(h);
            out.write(new byte[w * h]);
            out.write(gray);
        }
        String[] args = {page.toString(), score.toString(), "4", "4", "0",
                "--page-index", "1", "--instrument", "violin", "--request-crop", request.toString()};
        Main.main(args);
        assertTrue(Files.readString(score).contains("\"cropRequest\""));
        byte[] crop = Files.readAllBytes(request);
        assertEquals(768 * 1024, crop.length);
        args[9] = "--supply-crop";
        args[10] = response.toString();
        Files.write(response, new byte[32]);
        assertThrows(IOException.class, () -> Main.main(args));
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(crop);
        Files.write(response, hash);
        assertThrows(IOException.class, () -> Main.main(args));
        try (var out = Files.newOutputStream(response)) {
            out.write(hash);
            out.write(new byte[crop.length]);
            out.write(crop);
        }
        Main.main(args);
        String result = Files.readString(score);
        assertTrue(result.contains("\"events\""));
        assertFalse(result.contains("\"cropAccepted\""));
        String[] cameraReview = Arrays.copyOf(args, args.length + 2);
        cameraReview[args.length] = "--review-raster";
        cameraReview[args.length + 1] = root.resolve("unused-review.bin").toString();
        Main.main(cameraReview);
        assertTrue(Files.readString(score).contains("\"events\""));
        cameraReview[args.length] = "--review-crop-raster";
        Main.main(cameraReview);
        assertFalse(Files.readString(score).contains("\"cropReviewAccepted\""));
        cameraReview[9] = "--request-crop";
        assertThrows(IOException.class, () -> Main.main(cameraReview));
        cameraReview[args.length] = "--review-raster";
        assertThrows(IOException.class, () -> Main.main(cameraReview));
        assertFalse(result.contains("\"cropRequest\""));
    }
}
