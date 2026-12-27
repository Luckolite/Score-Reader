// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Internal document-adapter proof for one exact prepared successor raster. */
record InheritedMeterProof(
        int predecessor, int successor, int pageCount, int width, int height,
        int numerator, int denominator, String document, String original, String labels, String corrected) {

    static InheritedMeterProof read(Path path) throws IOException {
        if (Files.size(path) > 512) throw new IOException("Inherited meter proof exceeds expected size");
        var fields = new String(Files.readAllBytes(path), java.nio.charset.StandardCharsets.UTF_8).trim().split("\\s+");
        if (fields.length != 12 || !fields[0].equals("meter-evidence-1"))
            throw new IOException("Invalid inherited meter proof");
        try {
            var proof = new InheritedMeterProof(
                    Integer.parseInt(fields[1]), Integer.parseInt(fields[2]), Integer.parseInt(fields[3]),
                    Integer.parseInt(fields[4]), Integer.parseInt(fields[5]),
                    Integer.parseInt(fields[6]), Integer.parseInt(fields[7]),
                    fields[8], fields[9], fields[10], fields[11]);
            for (String hash : new String[]{proof.document, proof.original, proof.labels, proof.corrected})
                if (!hash.matches("[0-9a-f]{64}")) throw new IOException("Invalid raster or document digest");
            return proof;
        } catch (NumberFormatException error) {
            throw new IOException("Invalid inherited meter proof value", error);
        }
    }

    boolean applies(
            int page, int pageWidth, int pageHeight, ScoreMeterChange meter,
            byte[] originalPixels, byte[] pageLabels, byte[] decoderPixels) {
        return predecessor >= 0 && successor == page && predecessor == page - 1 && page < pageCount
                && pageWidth == width && pageHeight == height && meter != null
                && numerator == meter.numerator() && denominator == meter.denominator()
                && original.equals(ScoreClockContextCapture.digest(originalPixels))
                && labels.equals(ScoreClockContextCapture.digest(pageLabels))
                && corrected.equals(ScoreClockContextCapture.digest(decoderPixels));
    }
}
