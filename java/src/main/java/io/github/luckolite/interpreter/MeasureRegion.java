// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;

/** Normalized page geometry and optional proved short-cadence length. */
public record MeasureRegion(float left, float right, float top, float bottom, int cadenceQuarterBeats) {
    /** On a tilted sheet the left end of a new system may be higher than
     * the right end of the previous one. Require a complete horizontal
     * return and a downward shift of both edges beyond small box jitter. */
    boolean startsSystemAfter(MeasureRegion previous) {
        if (top > previous.bottom) return true;
        return 0 <= left && left < right && right < previous.left
                && previous.left < previous.right && previous.right <= 1
                && 0 <= previous.top && previous.top < previous.bottom && previous.bottom < bottom
                && previous.top < top && top < bottom && bottom <= 1
                && (top - previous.top) + (bottom - previous.bottom)
                        > .1f * ((bottom - top) + (previous.bottom - previous.top));
    }

    static final int MAX_CADENCE_QUARTER_BEATS = 3;

    public MeasureRegion(float left, float right, float top, float bottom) {
        this(left, right, top, bottom, 0);
    }

    public MeasureRegion {
        if (cadenceQuarterBeats < 0 || cadenceQuarterBeats > MAX_CADENCE_QUARTER_BEATS)
            throw new IllegalArgumentException("Invalid printed cadence duration");
    }

    /** Joins disjoint original neighbor pairs and preserves the input list when none match. */
    static List<MeasureRegion> joinAdjacentPairs(
            List<MeasureRegion> measures, BiPredicate<MeasureRegion, MeasureRegion> matches) {
        List<MeasureRegion> result = null;
        for (int i = 0; i < measures.size(); i++) {
            var left = measures.get(i);
            if (i + 1 < measures.size()) {
                var right = measures.get(i + 1);
                if (matches.test(left, right)) {
                    if (result == null) result = new ArrayList<>(measures.subList(0, i));
                    result.add(new MeasureRegion(left.left(), right.right(),
                            Math.min(left.top(), right.top()), Math.max(left.bottom(), right.bottom())));
                    i++;
                    continue;
                }
            }
            if (result != null) result.add(left);
        }
        return result == null ? measures : List.copyOf(result);
    }
}
