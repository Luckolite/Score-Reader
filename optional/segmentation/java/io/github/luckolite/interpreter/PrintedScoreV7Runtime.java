// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import ai.onnxruntime.OnnxJavaType;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Map;

/** Runs both printed-score V7 inference modes with one checksum-pinned session. */
public final class PrintedScoreV7Runtime implements AutoCloseable {
    public static final int TILE_SIZE = 320;
    public static final int CLASS_COUNT = 6;
    public static final String MODEL_SHA256 =
            "139e8aed756dcafecd5d8871ccaa5887e8a6247d2905803f6974b356ee5e7640";

    private final OrtEnvironment environment;
    private final OrtSession session;
    private final float[] unusedTile = new float[TILE_SIZE * TILE_SIZE];

    public PrintedScoreV7Runtime(byte[] model) throws OrtException {
        verifyChecksum(model);
        environment = OrtEnvironment.getEnvironment();
        try (OrtSession.SessionOptions options = new OrtSession.SessionOptions()) {
            options.setIntraOpNumThreads(Math.min(3, Runtime.getRuntime().availableProcessors()));
            options.setInterOpNumThreads(1);
            options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.EXTENDED_OPT);
            session = environment.createSession(model, options);
        }
    }

    /**
     * Accepts 1 to 8 grayscale tiles, in raw 0 to 255 intensity order.
     * Returns six planes of scores for each tile.
     */
    public float[] segment(float[] tiles, int batch) throws OrtException {
        if (batch < 1 || batch > 8 || tiles.length != batch * TILE_SIZE * TILE_SIZE) {
            throw new IllegalArgumentException("Expected one to eight 320×320 grayscale tiles");
        }
        return run(false, tiles, batch, new float[2], new float[CLASS_COUNT],
                1, 1, batch * CLASS_COUNT * TILE_SIZE * TILE_SIZE);
    }

    /**
     * Maps a grayscale raster onto the existing 320/192 tile grid. Equal edge distances
     * use the original traversal order. Pixels outside a small raster are white.
     */
    public byte[] segmentPage(byte[] gray, int width, int height) throws OrtException {
        if (width < 1 || height < 1 || gray.length != (long) width * height) {
            throw new IllegalArgumentException("Invalid grayscale page dimensions");
        }
        var rows = SegmentationTileGeometry.tileStarts(height);
        var columns = SegmentationTileGeometry.tileStarts(width);
        int tileCount = Math.multiplyExact(rows.size(), columns.size());
        int area = TILE_SIZE * TILE_SIZE;
        byte[] labels = new byte[gray.length];
        byte[] confidence = new byte[gray.length];
        long[] tileLabels = new long[area];
        for (int start = 0; start < tileCount; start += 8) {
            int batch = Math.min(8, tileCount - start);
            float[] inputs = new float[batch * area];
            java.util.Arrays.fill(inputs, 255);
            for (int index = 0; index < batch; index++) {
                int top = rows.get((start + index) / columns.size());
                int left = columns.get((start + index) % columns.size());
                int copyWidth = Math.min(TILE_SIZE, width - left);
                int copyHeight = Math.min(TILE_SIZE, height - top);
                for (int y = 0; y < copyHeight; y++) {
                    int source = (top + y) * width + left;
                    int destination = index * area + y * TILE_SIZE;
                    for (int x = 0; x < copyWidth; x++) {
                        inputs[destination + x] = gray[source + x] & 0xff;
                    }
                }
            }
            float[] scores = segment(inputs, batch);
            for (int index = 0; index < batch; index++) {
                int offset = index * CLASS_COUNT * area;
                for (int pixel = 0; pixel < area; pixel++) {
                    int best = 0;
                    for (int label = 1; label < CLASS_COUNT; label++) {
                        if (scores[offset + label * area + pixel] > scores[offset + best * area + pixel]) {
                            best = label;
                        }
                    }
                    tileLabels[pixel] = best;
                }
                int top = rows.get((start + index) / columns.size());
                int left = columns.get((start + index) % columns.size());
                SegmentationTiles.stitch(tileLabels, labels, confidence, width, height, left, top);
            }
        }
        return labels;
    }


    /** Returns the paper and contrast planes, in that order. */
    public float[] shade(float[] features, float[] classes, int width, int height)
            throws OrtException {
        if (width < 1 || height < 1 || width > 960 || height > 960) {
            throw new IllegalArgumentException("Invalid paper field dimensions");
        }
        int area = width * height;
        if (features.length != 2 * area || classes.length != CLASS_COUNT * area) {
            throw new IllegalArgumentException("Missing paper features or class planes");
        }
        return run(true, unusedTile, 1, features, classes, width, height, 2 * area);
    }

    private float[] run(boolean shade, float[] tiles, int batch, float[] features,
            float[] classes, int width, int height, int outputSize) throws OrtException {
        try (var tile = tensor(tiles, batch, 1, TILE_SIZE, TILE_SIZE);
             var field = tensor(features, 1, 2, height, width);
             var classTensor = tensor(classes, 1, CLASS_COUNT, height, width);
             var mode = OnnxTensor.createTensor(environment,
                     ByteBuffer.wrap(new byte[]{(byte) (shade ? 1 : 0)}),
                     new long[0], OnnxJavaType.BOOL);
             var result = session.run(Map.of("tile", tile, "features", field,
                     "classes", classTensor, "shade", mode))) {
            FloatBuffer values = ((OnnxTensor) result.get(0)).getFloatBuffer();
            if (values == null || values.remaining() != outputSize) {
                throw new OrtException("V7 inference returned unexpected dimensions");
            }
            float[] output = new float[outputSize];
            values.get(output);
            return output;
        }
    }

    private OnnxTensor tensor(float[] data, long... shape) throws OrtException {
        return OnnxTensor.createTensor(environment, FloatBuffer.wrap(data), shape);
    }

    private static void verifyChecksum(byte[] model) {
        try {
            byte[] actual = MessageDigest.getInstance("SHA-256").digest(model);
            for (int i = 0; i < actual.length; i++) {
                int expected = Integer.parseInt(MODEL_SHA256.substring(2 * i, 2 * i + 2), 16);
                if ((actual[i] & 0xff) != expected) {
                    throw new IllegalArgumentException("Unexpected printed-score V7 model checksum");
                }
            }
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    @Override
    public void close() throws OrtException {
        session.close();
    }
}
