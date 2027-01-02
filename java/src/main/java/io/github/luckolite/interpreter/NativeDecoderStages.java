// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0

package io.github.luckolite.interpreter;

import java.util.List;
import java.util.function.Consumer;

/** The same pure geometry stage runs locally or on the matching desktop build. */
public final class NativeDecoderStages {
    public record Geometry(
            byte[] labels, List<MeasureRegion> measures, CompactStaffRailRecovery.Pair compactPair,
            List<SelectedMeasureOrigins.PhysicalMember> sourceTracks, boolean localStaffResolution) {
        public Geometry(byte[] labels, List<MeasureRegion> measures, CompactStaffRailRecovery.Pair pair,
                List<SelectedMeasureOrigins.PhysicalMember> sourceTracks) {
            this(labels, measures, pair, sourceTracks, !sourceTracks.isEmpty());
        }
        public Geometry(byte[] labels, List<MeasureRegion> measures, CompactStaffRailRecovery.Pair pair) {
            this(labels, measures, pair, List.of());
        }
        public Geometry(byte[] labels, List<MeasureRegion> measures) {
            this(labels, measures, null);
        }
    }

    private NativeDecoderStages() {}

    public static Geometry geometry(byte[] labels, byte[] gray, int width, int height) {
        return geometry(labels, gray, width, height, null);
    }

    public static Geometry geometry(
            byte[] labels, byte[] gray, int width, int height, SelectedMeasureOrigins origins) {
        return geometry(labels, gray, width, height, origins, null);
    }

    /** Reports provisional bounds in reading order as the first geometry pass emits them. */
    public static Geometry geometry(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            SelectedMeasureOrigins origins,
            Consumer<MeasureRegion> onProvisionalMeasure) {
        return geometry(labels, gray, gray, width, height, origins, onProvisionalMeasure);
    }

    /** Selects the original geometry only for substantial, source-disproved whitening artifacts. */
    static byte[] geometryRaster(
            byte[] labels, byte[] prepared, byte[] original, int width, int height) {
        if (original == prepared || original == null || prepared == null || labels == null
                || width <= 0 || height <= 0 || original.length != (long) width * height
                || prepared.length != original.length || labels.length != original.length) return prepared;
        // Most whitening adjusts only paper tone. Sample cheaply before measuring both layouts.
        int stride = Math.max(1, Math.min(width, height) / 64);
        int changed = 0, samples = 0;
        for (int y = stride / 2; y < height; y += stride)
            for (int x = stride / 2; x < width; x += stride) {
                int i = y * width + x;
                int value = original[i] & 255;
                samples++;
                if (value >= 65 && value < 205 && (prepared[i] & 255) >= value + 45) changed++;
            }
        if (changed * 3 < samples) return prepared;
        return OmrMeasurePostProcessor.sourceGeometryBetter(labels, original, prepared, width, height)
                ? original : prepared;
    }

    public static Geometry geometry(byte[] labels, byte[] gray, byte[] source, int width, int height,
            SelectedMeasureOrigins origins, Consumer<MeasureRegion> onProvisionalMeasure) {
        gray = geometryRaster(labels, gray, source, width, height);
        var systems = OmrMeasurePostProcessor.detectSystems(labels, gray, source, width, height, origins);
        byte[] layoutGray = gray;
        var sourceSystems = OmrMeasurePostProcessor.sourceForDetachedTails(systems, labels, source, origins);
        if (sourceSystems != null) {
            layoutGray = source;
            systems = sourceSystems;
        }
        CompactStaffRailRecovery.Pair compactPair = null;
        if (gray != null && systems.canRecoverCompactPair()) {
            var evidence = CompactStaffRailRecovery.prove(labels, source, width, height);
            if (evidence != null) {
                byte[] strengthened = evidence.geometryRaster(gray, source, width);
                var candidate = OmrMeasurePostProcessor.detectSystems(labels, strengthened, source, width, height, null);
                if (candidate.ownsCompactPair(evidence)) {
                    layoutGray = strengthened;
                    compactPair = evidence;
                    systems = origins == null ? candidate : OmrMeasurePostProcessor.detectSystems(
                            labels, layoutGray, source, width, height, origins);
                }
            }
        }
        byte[] recovered = PageHeadConsensus.recover(labels, source, width, height, systems.typicalGap());
        recovered = PrintedChordGrids.suppress(recovered, source, width, height, systems);
        recovered = PhotographicSurround.suppress(recovered, source, width, height, systems);
        if (recovered != labels) {
            labels = recovered;
            systems = OmrMeasurePostProcessor.detectSystems(labels, layoutGray, source, width, height, origins);
        }
        boolean incompleteStaffs = origins != null && origins.incomplete();
        var raw = systems.measures(labels, origins, onProvisionalMeasure);
        byte[] prepared =
                HeaderSymbolCleanup.normalizeHeaderSymbols(labels, gray, width, height, raw);
        if (prepared != labels) {
            byte[] textGeometry = OrnamentHeadExclusions.normalizeTextGeometry(labels, gray, width, height, raw);
            if (textGeometry == labels) {
                if (origins != null) origins.reframeMeasures(incompleteStaffs);
                raw = systems.measures(prepared, origins);
            } else {
                systems = OmrMeasurePostProcessor.detectSystems(
                        textGeometry, layoutGray, source, width, height, origins);
                raw = systems.measures(prepared, origins);
            }
        }
        var sourceTracks = systems.sourceTracks(prepared, source);
        if (systems.pruneClosingAliases(sourceTracks, layoutGray, source)) {
            if (origins != null) origins.reframeMeasures(incompleteStaffs);
            raw = systems.measures(prepared, origins);
        }
        if (origins != null) origins.prepared(prepared);
        if (compactPair != null && !systems.ownsCompactPair(compactPair)) compactPair = null;
        if (compactPair == null) compactPair = systems.isolatedPair(labels, source, raw);
        return new Geometry(prepared, raw, compactPair, sourceTracks);
    }
}
