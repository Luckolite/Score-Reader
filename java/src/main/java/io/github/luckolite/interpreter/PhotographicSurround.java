// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.*;

/** Reject segmentation on a photographed surround only with independent evidence from the original ink. */
final class PhotographicSurround {
    private PhotographicSurround() {}

    static byte[] suppress(byte[] labels, byte[] source, int w, int h, StaffSystems layout) {
        if (source == null
                || labels == null
                || labels.length != (long) w * h
                || source.length != labels.length
                || w < 240
                || h < 240
                || layout.systems().size() < 4) return labels;
        int symbols = 0, heads = 0, rails = 0, dark = 0, samples = 0;
        int step = Math.max(1, Math.min(w, h) / 96);
        // Stagger both axes so a regular staff or beam pattern cannot dominate the sample.
        for (int y = 0, row = 0; y <= h - step; y += step, row++) {
            for (int x = 0, col = 0; x <= w - step; x += step, col++) {
                int p = (y + col % step) * w + x + row % step;
                if (labels[p] == SYMBOL) symbols++;
                if (labels[p] == NOTEHEAD) heads++;
                if (labels[p] == STAFF) rails++;
                if ((source[p] & 255) < 128) dark++;
                samples++;
            }
        }
        // Cheap veto for normal scores. Photographic texture creates dense symbol and head masks.
        if (10 * symbols < samples || 80 * heads < samples || 8 * dark < samples) return labels;
        int printed = 0;
        boolean unsupported = heads > 2 * rails && rails > 0;
        for (var system : layout.systems())
            for (var row : system.members) {
                var rules = rules(row, w);
                var evidence =
                        PrintedStaffAdmission.evidence(
                                source, w, h, row.left(), row.right(), row.gap(), rules);
                if (evidence.printed()) printed++;
                if (unsupported
                        && (row.track() != null
                                || evidence.admitted()
                                || evidence.alignedColumns() * 20 >= evidence.columns()
                                || layout.gray() != source
                                        && PrintedStaffAdmission.railEvidence(
                                                        layout.gray(),
                                                        w,
                                                        h,
                                                        row.left(),
                                                        row.right(),
                                                        row.gap(),
                                                        rules)
                                                .printed())) unsupported = false;
            }
        // No physical support anywhere in a dark, heavily over-segmented image.
        // Withdraw the staff hypothesis; the normal raw-line detector may still recover real rows.
        if (unsupported) {
            byte[] result = labels.clone();
            for (int i = 0; i < result.length; i++) if (result[i] == STAFF) result[i] = 0;
            return result;
        }
        int gap = Math.round(layout.typicalGap());
        if (printed < 3 || gap < 5 || gap > w / 32) return labels;
        byte[] result = labels;
        int band = gap * 2;
        int[] profile = new int[w / 5 + band + 1];
        for (int side : new int[] {1, -1}) {
            int[] limits = new int[h];
            int previous = -1, current = -1;
            for (int y = 0; y + band <= h; y += band) {
                int next = edge(source, w, y, side, band, profile);
                if (next > 0
                        && previous > 0
                        && current > 0
                        && Math.abs(next - current) <= gap
                        && Math.abs(previous - current) <= gap) {
                    Arrays.fill(
                            limits, y - band, y, Math.min(current, Math.min(previous, next)) - gap);
                }
                previous = current;
                current = next;
            }
            // A shadow can look like a paper edge. Veto any cut crossing printed rails,
            // including their ledger range, even if the rest of the page has clear edges.
            for (var system : layout.systems())
                for (var row : system.members) {
                    int reach = Math.round(row.gap() * MAX_HEAD_LEDGER_GAPS);
                    int top = Math.max(0, row.top() - reach),
                            bottom = Math.min(h, row.bottom() + reach + 1);
                    int limit = 0;
                    for (int y = top; y < bottom; y++) limit = Math.max(limit, limits[y]);
                    if (limit == 0) continue;
                    int left = side > 0 ? 0 : w - limit, right = left + limit - 1;
                    if (PrintedStaffAdmission.railEvidence(
                                    source, w, h, left, right, row.gap(), rules(row, w))
                            .printed()) Arrays.fill(limits, top, bottom, 0);
                }
            for (int y = 0; y < h; y++) {
                int start = y * w + (side > 0 ? 0 : w - 1);
                for (int x = 0; x < limits[y]; x++) {
                    int p = start + side * x;
                    if (labels[p] != NOTEHEAD) continue;
                    if (result == labels) result = labels.clone();
                    result[p] = 0;
                }
            }
        }
        return result;
    }

    private static PrintedStaffAdmission.Rules rules(StaffRun row, int w) {
        return (line, x) -> {
            if (row.track() != null) {
                var at = row.track().at(x);
                return at[0] - (4 - line) * at[1];
            }
            return row.top() + line * row.gap() + row.slope() * (x - w * .5f);
        };
    }

    // Two adjacent, staff-scaled bands of dark surround and lighter paper.
    private static int edge(byte[] source, int w, int y, int side, int band, int[] profile) {
        Arrays.fill(profile, 0);
        for (int row = y; row < y + band; row += 2) {
            int start = row * w + (side > 0 ? 0 : w - 1);
            for (int i = 1; i < profile.length; i++)
                profile[i] += source[start + side * (i - 1)] & 255;
        }
        for (int i = 1; i < profile.length; i++) profile[i] += profile[i - 1];
        int area = band * band / 2, best = 50 * area, edge = -1;
        for (int x = 2 * band; x <= w / 5; x++) {
            int outside = profile[x] - profile[x - band], paper = profile[x + band] - profile[x];
            if (outside < 150 * area && paper > 140 * area && paper - outside > best) {
                edge = x;
                best = paper - outside;
            }
        }
        return edge;
    }
}
