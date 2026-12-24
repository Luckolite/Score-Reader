// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;

/** A column of repeated time signatures can be mistaken for a bar before a pickup. */
final class HeaderMeterBoundary {
    private HeaderMeterBoundary() {}

    static List<MeasureRegion> recover(List<MeasureRegion> bars, byte[] labels, byte[] gray, int w, int h) {
        if (bars.size() < 3 || w < 1 || h < 1 || labels == null || gray == null
                || labels.length != (long) w * h || gray.length != labels.length) return bars;
        var lead = bars.get(0);
        var pickup = bars.get(1);
        var next = bars.get(2);
        float span = next.right() - next.left();
        boolean longBar = pickup.right() - pickup.left() >= .65f * span;
        boolean clipped = lead.right() - lead.left() < .30f * span;
        if (span <= 0 || lead.cadenceQuarterBeats() != 0
                || lead.right() - lead.left() >= .65f * span
                || (longBar && lead.right() - lead.left() > .5f * span)
                || lead.right() > pickup.left() || pickup.right() > next.left()
                || Math.abs(lead.top() - next.top()) > .02f || Math.abs(lead.bottom() - next.bottom()) > .02f
                || Math.abs(lead.top() - pickup.top()) > .02f || Math.abs(lead.bottom() - pickup.bottom()) > .02f)
            return bars;
        int l = Math.round(lead.left() * w), r = Math.round(pickup.left() * w);
        int top = Math.round(lead.top() * h), bottom = Math.round(lead.bottom() * h);
        // A connected system may start inside a proposed bar of instrument names.
        if (longBar && printedStart(labels, gray, w, h, l, r, top, bottom))
            return List.copyOf(bars.subList(1, bars.size()));
        if (!clipped && longBar) return bars;
        // Some region proposals start after the clef and end inside the digits.
        // Inspect the adjacent clef as well, without crossing a stem or a note.
        boolean partial = !headerOnly(labels, w, h, l, r, top, bottom);
        if (partial && (!clipped || !clippedHeader(labels, w, h, l, r, top, bottom))) {
            if (longBar || !digitFragments(labels,w,h,l,r,top,bottom)) return bars;
            // Only the meter reader sees the alternative labels. Its independent
            // readings must agree across staves on the unchanged gray image.
            labels=labels.clone();
            for (int y=top;y<bottom;y++) for (int i=y*w+l;i<y*w+r;i++)
                if (labels[i]==OmrMeasurePostProcessor.NOTEHEAD) labels[i]=OmrMeasurePostProcessor.SYMBOL;
        }

        float seam = (lead.right() + pickup.left()) * w / 2;
        String meter = null;
        int first = -1;
        boolean repeated = false;
        for (var crop : MeterChangeDetector.candidates(labels, gray, w, h)) {
            float gap = crop.gap();
            if ((partial || longBar)
                    && (crop.left() > lead.right() * w || crop.right() < lead.right() * w)) continue;
            if (!(gap >= 6 && gap <= 48) || crop.top() < top || crop.bottom() > bottom
                    || Math.abs((crop.left() + crop.right()) / 2f - seam) > gap
                    || crop.left() < l + gap || crop.right() > pickup.right() * w - 2 * gap) continue;
            var reading = MeterFontMatcher.readCrop(gray, w, h, crop);
            if (reading.text().isBlank() || reading.topScore() < .84f || reading.bottomScore() < .84f) continue;
            if (meter == null) {
                meter = reading.text();
                first = crop.firstLine();
            } else if (!meter.equals(reading.text())) return bars;
            else if (Math.abs(first - crop.firstLine()) > 5 * gap) repeated = true;
        }
        // Rebuild source ownership from the remaining regions, before assigning indices.
        return repeated ? List.copyOf(bars.subList(1, bars.size())) : bars;
    }

    static boolean printedStart(byte[] labels, byte[] gray, int w, int h,
            int l, int r, int top, int bottom) {
        int height = bottom - top, span = r - l;
        if (height < 120 || top < 0 || bottom > h || span < 32 || span > height / 2
                || l < 0 || l > w / 4 || r > w - span / 3) return false;
        int start = l + span / 2, end = r - span / 8;
        int rule = 0, heads = 0, clef = 0;
        for (int y = top; y < bottom; y++) {
            int row = y * w;
            for (int x = l; x < start; x++) {
                byte v = labels[row + x];
                if (v == OmrMeasurePostProcessor.NOTEHEAD) heads++;
                if (v == OmrMeasurePostProcessor.STAFF) rule++;
            }
            for (int x = end; x < r + span / 3; x++)
                if (labels[row + x] == OmrMeasurePostProcessor.CLEF_OR_KEY) clef++;
        }
        if (heads > 0 || rule > height / 4 || clef < 3 * height) return false;
        int thick = 0;
        for (int x = start; x < end; x++) {
            int ink = 0, stems = 0;
            for (int i = top * w + x; i < bottom * w; i += w) {
                if ((gray[i] & 255) < 155) ink++;
                if (labels[i] == OmrMeasurePostProcessor.STEM_OR_REST) stems++;
            }
            if (ink * 5 >= height * 4 && stems * 2 >= height) {
                if (++thick >= 2) return true;
            } else thick = 0;
        }
        return false;
    }

    static boolean clippedHeader(byte[] labels, int w, int h, int l, int r, int top, int bottom) {
        int width = r - l;
        return width > 0 && headerOnly(labels, w, h, Math.max(0, l - width / 2), r, top, bottom);
    }

    static boolean headerOnly(byte[] labels, int w, int h, int l, int r, int top, int bottom) {
        if (l < 0 || r > w || top < 0 || bottom > h || r - l < 12 || bottom - top < 40) return false;
        int key = 0, symbols = 0, heads = 0, vertical = 0;
        for (int y = top; y < bottom; y++) {
            for (int i = y * w + l, end = y * w + r; i < end; i++) {
                switch (labels[i]) {
                    case OmrMeasurePostProcessor.CLEF_OR_KEY -> key++;
                    case OmrMeasurePostProcessor.SYMBOL -> symbols++;
                    case OmrMeasurePostProcessor.NOTEHEAD -> {
                        // Small fragments inside a digit may carry a head label.
                        if (i - y * w < r - (r - l) / 3) return false;
                        heads++;
                    }
                    case OmrMeasurePostProcessor.STEM_OR_REST -> vertical++;
                }
            }
        }
        int height = bottom - top;
        return key >= height && symbols >= height && heads <= height / 16 && vertical <= height / 16;
    }

    static boolean digitFragments(byte[] labels,int w,int h,int l,int r,int top,int bottom) {
        int span=r-l, height=bottom-top;
        if (l<0 || r>w || top<0 || bottom>h || span<32 || span>180 || height<3*span
                || l>w/3 || labels.length>5_000_000) return false;
        int keys=0, symbols=0, heads=0, stems=0, cluster=0, last=-1, groups=0;
        for (int y=top;y<bottom;y++) for (int x=l;x<r;x++) {
            byte value=labels[y*w+x];
            if (value==OmrMeasurePostProcessor.CLEF_OR_KEY) keys++;
            if (value==OmrMeasurePostProcessor.SYMBOL && x>=r-span/3) symbols++;
            if (value==OmrMeasurePostProcessor.STEM_OR_REST && ++stems>height/12) return false;
            if (value!=OmrMeasurePostProcessor.NOTEHEAD) continue;
            if (x<r-span/3) return false;
            if (last<0 || y-last>span/4) { cluster=0;groups++; }
            if (++cluster>span*span/90) return false;
            last=y;
            heads++;
        }
        return groups>=2 && keys>=height && symbols>=3*height && heads<height/3;
    }
}
