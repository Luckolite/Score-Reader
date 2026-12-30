// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashMap;
import java.util.Map;

/** Optional, per-attempt audit sink. Never creates files or changes a decoder response. */
final class StructuralReviewTrace implements AutoCloseable {
    private static final StructuralReviewTrace OFF = new StructuralReviewTrace(null);
    private final SeekableByteChannel channel;
    private int page, width, height, records;

    private StructuralReviewTrace(SeekableByteChannel channel) {
        this.channel = channel;
    }

    static StructuralReviewTrace open(String[] args) {
        if (args.length < 2 || args[1] == null || !args[1].endsWith("score.json")) return OFF;
        SeekableByteChannel file = null;
        try {
            var output = Paths.get(args[1]);
            if (!"score.json".equals(output.getFileName().toString())) return OFF;
            var marker = output.resolveSibling("score.structure.jsonl");
            if (!Files.isRegularFile(marker, LinkOption.NOFOLLOW_LINKS)) return OFF;
            for (var dir = marker.toAbsolutePath().getParent(); dir != null; dir = dir.getParent())
                if (Files.isSymbolicLink(dir)) return OFF;
            file = Files.newByteChannel(marker, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
            if (file.size() == 0) return new StructuralReviewTrace(file);
        } catch (Exception ignored) {
            // Some platforms do not support NOFOLLOW_LINKS on open.
        }
        close(file);
        return OFF;
    }

    void frame(int page, int width, int height) {
        if (channel == null) return;
        this.page = page;
        this.width = width;
        this.height = height;
    }

    MeasureGridReview.Observation comparison() {
        return channel == null ? null : new MeasureGridReview.Observation();
    }

    void decision(String route, boolean accepted, MeasureGridReview.Evidence primary,
            MeasureGridReview.Evidence alternative, MeasureGridReview.Observation check) {
        if (check == null) return;
        emit(route, accepted ? "accepted" : "rejected", accepted ? "strongerGrid" : check.reason,
                primary, alternative, check);
    }

    <T> T reject(String route, String reason) {
        event(route, "rejected", reason);
        return null;
    }

    void registered(String route, String disposition, String reason, Map<String, Object> result) {
        if (channel == null) return;
        var grid = result.get("measureGridCandidate");
        primary(route, disposition, reason, grid instanceof MeasureGridReview.Evidence e ? e : null);
    }

    <T> T reject(String route, String reason, Map<String, Object> result) {
        registered(route, "rejected", reason, result);
        return null;
    }

    void event(String route, String disposition, String reason) {
        emit(route, disposition, reason, null, null, null);
    }

    void primary(String route, String disposition, String reason, MeasureGridReview.Evidence evidence) {
        emit(route, disposition, reason, evidence, null, null);
    }

    private static Map<String, Object> evidence(MeasureGridReview.Evidence e) {
        return Map.of("supported", e.supported(), "unsupported", e.unsupported(), "empty", e.empty(),
                "omitted", e.omitted(), "hasMultiRest", e.hasMultiRest());
    }

    private void emit(String route, String disposition, String reason, MeasureGridReview.Evidence primary,
            MeasureGridReview.Evidence alternative, MeasureGridReview.Observation check) {
        if (channel == null || records >= 32) return;
        try {
            var fields = new LinkedHashMap<String, Object>();
            fields.put("page", page);
            fields.put("width", width);
            fields.put("height", height);
            fields.put("route", route);
            fields.put("disposition", disposition);
            fields.put("reason", reason);
            if (primary != null) fields.put("primary", evidence(primary));
            if (alternative != null) fields.put("alternative", evidence(alternative));
            if (check != null && check.required >= 0) fields.put("required", check.required);
            if (check != null && check.matched >= 0) fields.put("matched", check.matched);
            byte[] bytes = (Main.json(fields) + "\n").getBytes(StandardCharsets.UTF_8);
            if (bytes.length > 1024) return;
            records++;
            var buffer = ByteBuffer.wrap(bytes);
            while (buffer.hasRemaining()) {
                if (channel.write(buffer) <= 0) {
                    records = 32;
                    return;
                }
            }
        } catch (Exception ignored) {
            records = 32;
        }
    }

    private static void close(SeekableByteChannel file) {
        if (file != null) try { file.close(); } catch (Exception ignored) {}
    }

    @Override public void close() { close(channel); }
}
