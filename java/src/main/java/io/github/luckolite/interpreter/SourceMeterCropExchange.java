// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.io.IOException;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class SourceMeterCropExchange implements AutoCloseable {
    private static final int LIMIT = 16;
    private static final ThreadLocal<SourceMeterCropExchange> CURRENT = new ThreadLocal<>();
    record Candidate(String id, int measure, int left, int top, int width,
            int upperHeight, int lowerHeight) {}
    private final Map<String,String> responses;
    private final SourceMeterCropExchange previous;
    private List<Candidate> requests = List.of();
    private String rawSha = "";
    private byte[] original;

    // A rejected geometry retry must not replace the first frame's pending OCR requests.
    static SourceMeterCropExchange cameraRetry(byte[] gray) {
        var parent = CURRENT.get();
        if (parent == null) return null;
        var scope = new SourceMeterCropExchange(parent.responses);
        scope.original = gray;
        return scope;
    }

    void acceptRetry() {
        previous.requests = requests;
        previous.rawSha = rawSha;
    }

    private static boolean sameCell(byte[] original, byte[] selected, int width, int left, int top, int size, int end) {
        if (original == selected) return true;
        if (original.length != selected.length) return false;
        for (int y = top; y < end; y++) {
            int start = y * width + left;
            for (int i = start; i < start + size; i++)
                if (original[i] != selected[i]) return false;
        }
        return true;
    }

    private SourceMeterCropExchange(Map<String,String> responses) {
        this.responses = responses;
        previous = CURRENT.get();
        CURRENT.set(this);
    }

    static SourceMeterCropExchange open(String mode) throws IOException {
        if (mode.equals("request")) return new SourceMeterCropExchange(null);
        Path path = Paths.get(mode);
        if (Files.size(path) > 2048) throw new IOException("Source meter response exceeds limits");
        var entries = Files.readAllLines(path,StandardCharsets.US_ASCII);
        if (entries.size() > LIMIT) throw new IOException("Too many source meter responses");
        Map<String,String> readings = new HashMap<>();
        for (String entry : entries) {
            if (!entry.matches("[0-9a-f]{64} (?:[1-9]|1[0-9]|2[0-4])/(?:2|4|8|16|32)"))
                throw new IOException("Invalid source meter response");
            if (readings.putIfAbsent(entry.substring(0,64), entry.substring(65)) != null)
                throw new IOException("Repeated source meter response");
        }
        return new SourceMeterCropExchange(Map.copyOf(readings));
    }

    static boolean active() {
        return CURRENT.get() != null;
    }

    static boolean hasResponses() {
        var exchange = CURRENT.get();
        return exchange != null && exchange.responses != null;
    }

    static MeterEvidence observe(SelectedMeasureOrigins origins, byte[] labels, byte[] raw, byte[] prepared,
            int width, int height, List<MeasureRegion> measures, List<ScoreNoteEvent> notes,
            List<ScoreRestEvent> rests, Set<Integer> occupied) {
        var exchange = CURRENT.get();
        if (exchange == null) return new MeterEvidence(List.of(), List.of());
        var candidates = SelectedMeterWindows.candidates(origins, labels, raw, prepared,
                width, height, measures, notes, rests, occupied);
        return exchange.readCells(labels, raw, width, height, measures, candidates);
    }

    MeterEvidence readCells(byte[] labels, byte[] raw, int width, int height,
            List<MeasureRegion> measures, List<MeterChangeDetector.Crop> candidates) {
        var empty = new MeterEvidence(List.of(), List.of());
        if (candidates.isEmpty()) {
            if (this.responses == null) this.requests = List.of();
            return empty;
        }
        var source = AcceptedMeterHeaderBounds.source(labels, raw, width, height, measures);
        var requests = new ArrayList<Candidate>();
        String inputSha = this.original == null ? source.rawSha
                : ScoreClockContextCapture.digest(this.original);
        var proposed = new TreeMap<Integer, ScoreMeterChange>();
        var conflicts = new HashSet<Integer>();
        var observations = new ArrayList<ScoreMeterProducerSource.Observation>();
        var bounds = new ArrayList<AcceptedMeterHeaderBounds.Header>();
        int ordinal = 0;
        var nominated = new HashSet<String>();
        for (var crop : candidates) {
            if (requests.size() == LIMIT) break;
            int measure = MeterChangeDetector.followingMeasure(crop, width, height, measures);
            int x = crop.left(), top = crop.firstLine(), stride = crop.right()-x;
            int seam = (int)Math.rint(top+2.0*crop.gap()), end = (int)Math.rint(top+4.0*crop.gap());
            if (measure < 0 || x < 0 || crop.right() > width || top < 0 || end > height
                    || stride < 5 || stride > 120 || seam-top < 10 || end-seam < 10
                    || seam-top > 80 || end-seam > 80) continue;
            if (this.original != null && !sameCell(this.original, raw, width, x, top, stride, end))
                continue;
            String binding = this.original == null ? source.rawSha : inputSha + ":" + source.rawSha;
            String id = ScoreClockContextCapture.digest((binding + ":" + source.labelSha + ":"
                    + width + ":" + height + ":" + measure + ":" + measures.get(measure) + ":" + crop)
                    .getBytes(StandardCharsets.US_ASCII));
            if (!nominated.add(id)) continue;
            requests.add(new Candidate(id, measure, x, top, stride, seam-top, end-seam));
            if (this.responses == null) continue;
            String value = this.responses.get(id);
            if (value == null) continue;
            String[] cells = value.split("/");
            var meter = new ScoreMeterChange(measure,Integer.parseInt(cells[0]),Integer.parseInt(cells[1]));
            var existing = proposed.putIfAbsent(measure,meter);
            if (existing != null && !existing.equals(meter)) conflicts.add(measure);
            bounds.add(AcceptedMeterHeaderBounds.bind(source,measures,meter,crop,
                    AcceptedMeterHeaderBounds.Producer.PORTABLE));
            observations.add(new ScoreMeterProducerSource.Observation(source,ordinal++,measure,crop,
                    value,2,"ORIGINAL_STAFF_CELL_OCR"));
        }
        if (this.responses == null) {
            this.rawSha = inputSha;
            this.requests = List.copyOf(requests);
            return empty;
        }
        conflicts.forEach(proposed::remove);
        var changes = List.copyOf(proposed.values());
        var selected = bounds.stream().filter(h -> changes.contains(h.value())).toList();
        return new MeterEvidence(changes, AcceptedMeterHeaderBounds.normalizeDistinct(source,selected),
                ScoreMeterProducerSource.capture(source,observations,changes));
    }

    static void expose(Map<String,Object> result, List<ScoreMeterChange> established) {
        var exchange = CURRENT.get();
        if (exchange == null || exchange.responses != null || exchange.requests.isEmpty()) return;
        var occupied = new HashSet<Integer>();
        established.forEach(meter -> occupied.add(meter.measureIndex()));
        var missing = exchange.requests.stream().filter(candidate -> !occupied.contains(candidate.measure())).toList();
        if (!missing.isEmpty()) result.put("sourceMeterCrops", Map.of("sha256", exchange.rawSha, "crops", missing));
    }

    @Override public void close() {
        if (previous == null) CURRENT.remove();
        else CURRENT.set(previous);
    }
}
