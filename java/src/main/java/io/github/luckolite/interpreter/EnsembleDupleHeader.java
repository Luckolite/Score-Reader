// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;

/** Require repeated, separately legible stacked sixes and eights after an opening divider alias. */
final class EnsembleDupleHeader {
    private EnsembleDupleHeader() {}

    static int end(byte[] labels, byte[] gray, int w, int h, List<MeasureRegion> bars,
            List<PlayingTechniqueDetector.Staff> lines) {
        return end(labels,gray,w,h,bars,lines,MeterFontMatcher::dupleVote);
    }

    interface Vote {
        String read(byte[] gray, int w, MeterChangeDetector.Crop crop);
    }

    static int end(byte[] labels, byte[] gray, int w, int h, List<MeasureRegion> bars,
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
        int copies = 0, lastBottom = -1;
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
        }
        return copies >= 2 ? center+Math.round(gap) : 0;
    }
}
