// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.io.DataInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;

/** Verified trailer limited to whole-page, direct resampling of the exact primary preview. */
final class ReviewFrameObservation {
    private static final int MAGIC = 0x47535231; // GSR1
    private static final int PREVIEW_BILINEAR = 1;

    record Pair(GridFrameWitnesses.Coverage before, GridFrameWitnesses.Coverage after) {}

    /** The caller already checked the legacy prefix against the exact preview bytes. */
    static Pair readOptional(DataInputStream input, byte[] parentDigest, int page,
            int previewWidth, int previewHeight, int width, int height, byte[] raw,
            byte[] labels, byte[] corrected) throws IOException, NoSuchAlgorithmException {
        int first = input.read();
        if (first < 0) return null; // Legacy response conveys no source observation.
        int magic = first << 24 | input.readUnsignedByte() << 16
                | input.readUnsignedByte() << 8 | input.readUnsignedByte();
        if (magic != MAGIC || page < 0 || page > 100_000 || input.readInt() != page
                || input.readInt() != PREVIEW_BILINEAR || input.readInt() != previewWidth
                || input.readInt() != previewHeight || input.readInt() != width || input.readInt() != height
                || previewWidth < 1 || previewHeight < 1 || width < 1 || height < 1
                || (long) previewWidth * previewHeight > 20_000_000 || (long) width * height > 20_000_000
                || height != Math.max(1, (int) Math.rint((double) previewHeight * width / previewWidth)))
            throw new IOException("Review support is not registered to this physical preview");

        String source = token(parentDigest, page);
        var before = readCoverage(input, source, previewWidth, previewHeight);
        var local = readCoverage(input, source, width, height);
        byte[] packetDigest = new byte[32];
        input.readFully(packetDigest);
        var digest = MessageDigest.getInstance("SHA-256");
        digest.update(parentDigest);
        digest.update(java.nio.ByteBuffer.allocate(60).putInt(MAGIC).putInt(page).putInt(PREVIEW_BILINEAR)
                .putInt(previewWidth).putInt(previewHeight).putInt(width).putInt(height)
                .putInt(before.left()).putInt(before.top()).putInt(before.right()).putInt(before.bottom())
                .putInt(local.left()).putInt(local.top()).putInt(local.right()).putInt(local.bottom()).array());
        digest.update(raw);
        digest.update(labels);
        digest.update(corrected);
        if (!Arrays.equals(packetDigest, digest.digest()) || input.read() != -1)
            throw new IOException("Review support is not bound to these three raster planes");

        int left = ceilProject(local.left(), previewWidth, width);
        int top = ceilProject(local.top(), previewHeight, height);
        int right = floorProject(local.right(), previewWidth, width);
        int bottom = floorProject(local.bottom(), previewHeight, height);
        if (right <= left || bottom <= top) return null;
        return new Pair(before, new GridFrameWitnesses.Coverage(source, previewWidth, previewHeight,
                left, top, right, bottom));
    }

    private static GridFrameWitnesses.Coverage readCoverage(DataInputStream input, String source,
            int width, int height) throws IOException {
        try {
            return new GridFrameWitnesses.Coverage(source, width, height, input.readInt(),
                    input.readInt(), input.readInt(), input.readInt());
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid observed raster support", invalid);
        }
    }

    private static int ceilProject(int edge, int source, int local) {
        return (int) (((long) edge * source + local - 1) / local);
    }

    private static int floorProject(int edge, int source, int local) {
        return (int) ((long) edge * source / local);
    }

    private static String token(byte[] digest, int physicalPage) throws IOException {
        if (digest.length != 32) throw new IOException("Invalid primary raster digest");
        // Android 8 lacks HexFormat and supports basic Base64 through the Java API.
        return java.util.Base64.getEncoder().encodeToString(digest) + ':' + physicalPage;
    }

    private ReviewFrameObservation() {}
}
