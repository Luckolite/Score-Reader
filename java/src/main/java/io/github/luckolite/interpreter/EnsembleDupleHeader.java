// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;

/** Require repeated, separately legible stacked sixes and eights after an opening divider alias. */
final class EnsembleDupleHeader {
    private EnsembleDupleHeader() {}

    static int end(byte[] labels, byte[] gray, byte[] source, int w, int h, List<MeasureRegion> bars,
            List<PlayingTechniqueDetector.Staff> lines) {
        return end(labels, gray, source, w, h, bars, lines,MeterFontMatcher::dupleVote);
    }

    interface Vote {
        String read(byte[] gray, int w, MeterChangeDetector.Crop crop);
    }

    static int end(byte[] labels, byte[] gray, byte[] source, int w, int h, List<MeasureRegion> bars,
            List<PlayingTechniqueDetector.Staff> lines, Vote reader) {
        if (labels == null || gray == null || w <= 0 || h <= 0
                || labels.length != (long)w*h || gray.length != labels.length) return 0;
        if (bars.isEmpty() || lines.size() < 3 || lines.size() > 24) return 0;
        var first = bars.get(0);
        var top = lines.get(0);
        float gap = top.gap();
        int left = Math.round(first.left()*w);
        int right = Math.min(Math.round(first.right()*w-2*gap), Math.round(left+8*gap));
        int low = Math.round(first.top()*h), high = Math.round(first.bottom()*h);
        if (!(gap >= 8 && gap <= 40) || left < 0 || right > w || low < 0 || high > h
                || right-left < gap*3 || high-low < gap*14) return 0;
        int[] symbols = new int[right-left];
        int keys = 0;
        for (int y = low; y < high; y++) {
            for (int x = left; x < right; x++) {
                byte v = labels[y*w+x];
                if (v == OmrMeasurePostProcessor.SYMBOL) symbols[x-left]++;
                if (x-left < 3*gap && v == OmrMeasurePostProcessor.CLEF_OR_KEY) keys++;
            }
        }
        if (keys < high-low) return 0;
        int center = 0, strongest = Math.round(gap*5);
        int half = Math.round(.5f*gap);
        for (int x = Math.round(2*gap); x+half < symbols.length; x++) {
            int strength = Math.min(symbols[x-half], symbols[x+half]);
            if (strength > strongest) {
                center = x+left;
                strongest = strength;
            }
        }
        if (center == 0) return 0;
        int copies = 0, originalCopies = 0, lastBottom = -1;
        int partial = 0, originalPartial = 0;
        boolean alternate = source != null && source != gray && source.length == gray.length;
        for (var line : lines) {
            float g = line.gap();
            if (line.top() < low || line.bottom() > high || Math.abs(g-gap) > gap*.12f) continue;
            int y = Math.round(line.top()), dx = Math.round(g);
            int margin = Math.round(.22f*g);
            int bottom = Math.round(line.bottom()) + margin;
            if (y < margin || bottom > h || center < dx || center+dx > w) continue;
            if (y-margin <= lastBottom) return 0;
            lastBottom = bottom;
            var crop = new MeterChangeDetector.Crop(center-dx, y-margin, center+dx, bottom, y, g);
            var vote = reader.read(gray, w, crop);
            if ("2/4".equals(vote)) return 0;
            if ("6/8".equals(vote)) copies++;
            else if (MeterGlyphMatcher.PARTIAL_SIX_EIGHT.equals(vote)) partial++;
            // Require both copies on the same raster. A duplicate view of one staff cannot corroborate it.
            if (alternate) {
                var original = reader.read(source, w, crop);
                if ("2/4".equals(original)) return 0;
                if ("6/8".equals(original)) originalCopies++;
                else if (MeterGlyphMatcher.PARTIAL_SIX_EIGHT.equals(original)) originalPartial++;
            }
        }
        // Dark scan edges can narrow the margin between the six and the next
        // candidate. Require another independent staff on the same raster.
        boolean confirmed = copies >= 2 || originalCopies >= 2
                || copies + partial >= 3 || originalCopies + originalPartial >= 3;
        return confirmed ? center + Math.round(gap) : 0;
    }

    static ScorePageInterpretation suppressRests(ScorePageInterpretation page, int end, int width) {
        if (end <= 0 || width <= end || page.measures().isEmpty() || page.rests().isEmpty()) return page;
        var bar = page.measures().get(0);
        float span = bar.right() - bar.left();
        if (span <= 0 || page.meterChanges().isEmpty()) return page;
        var meter = page.meterChanges().get(0);
        if (meter.measureIndex() != 0 || meter.numerator() != 6 || meter.denominator() != 8) return page;
        float limit = (end / (float) width - bar.left()) / span;
        var clock = page.clockContextSource();
        var removed = new java.util.BitSet();
        var rests = new java.util.ArrayList<ScoreRestEvent>();
        var notes = new java.util.ArrayList<>(page.notes());
        for (int i = 0; i < page.rests().size(); i++) {
            var rest = page.rests().get(i);
            if (rest.measureIndex() != 0 || rest.positionInMeasure() >= limit || rest.isFullMeasure()
                    || clock.ownsRest(i, 0)) {
                rests.add(rest);
                continue;
            }
            removed.set(i);
            for (int j = 0; j < notes.size(); j++) {
                var n = notes.get(j);
                if (n.measureIndex() != 0 || n.staffIndex() != rest.staffIndex()
                        || n.staffCount() != rest.staffCount()) continue;
                if (n.leadingRestBeats() == rest.durationBeats() && !clock.ownsNote(j))
                    notes.set(j, n.withLeadingRest(0));
                break;
            }
        }
        if (removed.isEmpty()) return page;
        return page.withNotes(notes, java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                .withRests(rests).withClockContextSource(clock.withoutRestAliases(removed));
    }
}
