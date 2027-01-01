// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.*;

/** A photograph's book edge or textured surround can be mistaken for another bar.
 * Require an existing shared cut at the end of supported rails, a clear gap in
 * every staff, and no staff resuming between that gap and the outer boundary. */
final class MarginStaffEvidence {
    private MarginStaffEvidence() {}

    static void trim(List<SystemRun> systems, byte[] labels, byte[] prepared, byte[] source,
            int width, int height) {
        if (source == null || prepared == null || source == prepared || labels == null
                || source.length != (long) width * height || prepared.length != source.length
                || labels.length != source.length) return;
        for (var system : systems) {
            if (system.members.size() < 2 || system.members.size() > 4 || system.boundaries.size() < 4)
                continue;
            for (int side : new int[]{1, -1}) {
                var cuts = system.boundaries;
                int end = side > 0 ? cuts.size() - 1 : 0;
                int edge = cuts.get(end);
                if (edge < 0 || edge >= width || (side > 0 ? width - edge : edge) > width * .10f) continue;
                for (int count = 1; count <= 2 && cuts.size() - count >= 3; count++) {
                    int at = end - side * count;
                    int cut = cuts.get(at);
                    float span = (edge - cut) * side;
                    if (span < system.gap * 5 || span > width * .20f
                            || side * (cut - cuts.get(at - side)) < system.gap * 4) continue;
                    int supported = 0;
                    for (var staff : system.members) {
                        int proof = stops(staff, labels, prepared, source, width, height, cut, edge, side);
                        if (proof == 0) {
                            supported = 0;
                            break;
                        }
                        if (proof == 2) supported++;
                    }
                    if (supported >= system.members.size() - 1) {
                        if (side > 0) {
                            system.boundaries = List.copyOf(cuts.subList(0, at + 1));
                        } else if (system.untimedHeaderCut < 0) {
                            // Keep the next playable interval in place. Moving it to index zero
                            // would re-run clef trimming and could crop an early bass attack.
                            system.boundaries = List.copyOf(cuts.subList(at - 1, cuts.size()));
                            system.untimedHeaderCut = cut;
                        }
                        break;
                    }
                }
            }
        }
    }

    // At a curved edge one staff can lose its semantic labels, but it still needs real ink.
    private static int stops(StaffRun staff, byte[] labels, byte[] prepared, byte[] source,
            int width, int height, int cut, int edge, int side) {
        float gap = staff.gap();
        if (gap < 8 || gap > 28 || Math.abs(staff.slope()) > .1f) return 0;
        int stride = Math.max(2, Math.round(.24f * gap));
        int inset = Math.round(gap * .36f);
        int inside = 0, ink = 0, resumption = 0, clear = 0, longest = 0;
        int sourceRun = 0, preparedRun = 0;
        for (int d = -Math.round(gap * 3.5f); d < Math.abs(edge - cut); d += stride) {
            if (d > -gap * .8f && d < gap * 1.35f) continue;
            int x = cut + side * d;
            int top = Math.round(staff.top() + staff.slope() * (x - width * .5f) - gap * 2);
            int bottom = top + Math.round(gap * 8);
            if (x < 0 || x >= width || top < inset || bottom + inset >= height) return 0;
            int marked = 0, rails = 0, last = top - stride * 4;
            for (int y = top; y <= bottom; y++) {
                int p = y * width + x;
                if (!contrast(source, p, inset * width) || !contrast(prepared, p, inset * width)) continue;
                if (labels[p] == STAFF) marked++;
                if (y - last > .62f * gap) {
                    last = y;
                    rails++;
                }
            }
            if (d < 0) {
                if (rails >= 4) ink++;
                if (marked >= 4 && rails >= 4) inside++;
            } else {
                if (d < gap * 3.5f) {
                    clear = marked < 2 && rails < 3 ? clear + stride : 0;
                    longest = Math.max(longest, clear);
                }
                resumption = rails >= 4 && marked >= 3 ? resumption + stride : 0;
                if (resumption >= .8f * gap) return 0;
                // A faint continuation may survive on only one raster without semantic labels.
                sourceRun = aligned(source, width, x, top, gap, inset) ? sourceRun + stride : 0;
                preparedRun = aligned(prepared, width, x, top, gap, inset) ? preparedRun + stride : 0;
                if (Math.max(sourceRun, preparedRun) >= gap * 2.4f) return 0;
            }
        }
        if (longest < gap || ink * stride < gap * 1.1f) return 0;
        return inside * stride >= gap * 1.1f ? 2 : 1;
    }

    private static boolean aligned(byte[] ink, int width, int x, int top, float gap, int inset) {
        int radius = Math.round(gap * .22f), step = inset * width;
        int lines = 0;
        for (int i = 2; i <= 6; i++) {
            int center = top + Math.round(i * gap);
            for (int y = center - radius; y <= center + radius; y++) {
                int p = y * width + x;
                int value = (ink[p] & 255) + 12;
                if ((ink[p - step] & 255) >= value && (ink[p + step] & 255) >= value) {
                    if (++lines == 4) return true;
                    break;
                }
            }
        }
        return false;
    }

    private static boolean contrast(byte[] ink, int p, int step) {
        return (ink[p - step] & 255) + (ink[p + step] & 255) - 2 * (ink[p] & 255) > 55;
    }
}
