// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.List;

final class ScoreGeometry {
    private ScoreGeometry() {}

    /**
     * Keeps a ledger-line note with the measure row that owns its staff. A high violin head can sit
     * outside the measure rectangle and inside the preceding row's padded rectangle; choosing by
     * page Y alone then turns an upper-register note into a low note on the row above. The staff
     * center is unambiguous even when the head itself is not.
     */
    static int containingMeasureForStaff(
            List<MeasureRegion> measures, float x, float y, Staff staff, int pageHeight) {
        float staffCenter = (staff.top + staff.bottom) * .5f / pageHeight;
        float outside =
                y * pageHeight < staff.top
                        ? staff.top - y * pageHeight
                        : y * pageHeight > staff.bottom ? y * pageHeight - staff.bottom : 0f;
        float verticalTolerance =
                Math.max(staff.gap * 3.5f, outside + staff.gap * .75f) / pageHeight;
        int result = -1;
        float smallest = Float.MAX_VALUE;
        for (int index = 0; index < measures.size(); index++) {
            MeasureRegion measure = measures.get(index);
            if (x < measure.left() - .004f
                    || x > measure.right() + .004f
                    || staffCenter < measure.top() - staff.gap / pageHeight
                    || staffCenter > measure.bottom() + staff.gap / pageHeight
                    || y < measure.top() - verticalTolerance
                    || y > measure.bottom() + verticalTolerance) continue;
            float area = (measure.right() - measure.left()) * (measure.bottom() - measure.top());
            if (area < smallest) {
                smallest = area;
                result = index;
            }
        }

        var owned=staff.producedRegions;
        if(owned==null || owned.isEmpty() || result>=0 && owned.containsKey(measures.get(result)))
            return result;
        int selected=-1;
        float margin=staff.gap*.44f/pageHeight;
        for(int i=0;i<measures.size();i++) {
            var bar=measures.get(i);
            if (!owned.containsKey(bar) || x<bar.left()-.004f || x>bar.right()+.004f
                    || y<bar.top()-margin || y>bar.bottom()+margin) continue;
            if(selected>=0)return result;
            selected=i;
        }
        return selected>=0?selected:result;

    }

    static float median(float[] values) {
        float[] sorted = values.clone();
        java.util.Arrays.sort(sorted);
        return (sorted[(sorted.length - 1) / 2] + sorted[sorted.length / 2]) * .5f;
    }

    static float clamp(float value) {
        return Math.max(0f, Math.min(1f, value));
    }
}
