// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;

/** Uses exact asymmetric coordinates for the three 2× nearest-neighbor CPU resizes. */
final class OnnxCpuNearestRecipe {
    private OnnxCpuNearestRecipe() {}

    private static final int MAGIC = 0x4f4e5831;
    private static final int DIGEST_SIZE = 32;
    private static final int EDITS = 4;
    private static final int MODEL_DELTA = 30;
    private static final int MAX_RECIPE_BYTES = 512;

    static byte[] stock(byte[] stock) throws IOException {
        return load(stock, "asymmetric-stock.recipe",
                "42a486a8bcc2cf5feb7ac815f1432fbd30145d8add862ad02a2ef72341c8d9bb");
    }

    static byte[] core(byte[] stock) throws IOException {
        return load(stock, "asymmetric-core.recipe",
                "a12ee947d3f32ddb01fa179f14ea03bfe99697ef5b86f67363e8c9873b9f6229");
    }

    private static byte[] load(byte[] stock, String name, String sha) throws IOException {
        try (var resource = OnnxCpuNearestRecipe.class.getResourceAsStream(name)) {
            if (resource == null) throw new IOException("Nearest-neighbor recipe is missing: " + name);
            return materialize(stock, resource.readNBytes(MAX_RECIPE_BYTES + 1), sha);
        }
    }

    private static byte[] materialize(byte[] stock, byte[] recipe, String recipeSha) throws IOException {
        if (recipe.length < 72 + EDITS * 8 || recipe.length > MAX_RECIPE_BYTES
                || !HexFormat.of().formatHex(sha256(recipe)).equals(recipeSha)) {
            throw new IOException("Invalid nearest-neighbor recipe");
        }
        var input = ByteBuffer.wrap(recipe);
        if (input.getInt() != MAGIC) throw new IOException("Unknown nearest-neighbor recipe");
        byte[] expectedStock = new byte[DIGEST_SIZE], expectedModel = new byte[DIGEST_SIZE];
        input.get(expectedStock).get(expectedModel);
        if (stock.length <= MODEL_DELTA || input.getInt() != EDITS
                || !Arrays.equals(sha256(stock), expectedStock)) {
            throw new IOException("Segmentation model checksum mismatch");
        }

        byte[] output = new byte[stock.length - MODEL_DELTA];
        int from = 0, to = 0;
        for (int edit = 0; edit < EDITS; edit++) {
            if (input.remaining() < 8) throw new IOException("Incomplete nearest-neighbor edit");
            int offset = input.getInt();
            int replaced = Short.toUnsignedInt(input.getShort());
            int inserted = Short.toUnsignedInt(input.getShort());
            if (offset < from || offset > stock.length - replaced || inserted > input.remaining()
                    || offset - from > output.length - to - inserted) {
                throw new IOException("Invalid nearest-neighbor edit");
            }
            int span = offset - from;
            System.arraycopy(stock, from, output, to, span);
            to += span;
            input.get(output, to, inserted);
            to += inserted;
            from = offset + replaced;
        }
        if (input.hasRemaining() || stock.length - from != output.length - to) {
            throw new IOException("Incorrect nearest-neighbor model length");
        }
        System.arraycopy(stock, from, output, to, stock.length - from);
        if (!Arrays.equals(sha256(output), expectedModel)) {
            throw new IOException("Nearest-neighbor graph checksum mismatch");
        }
        return output;
    }

    private static byte[] sha256(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

}
