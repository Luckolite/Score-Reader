// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** A grid retry may not discard a source-observed, typed head. */
final class GridFrameWitnesses {
    record Coverage(String parent, int width, int height, int left, int top, int right, int bottom) {
        Coverage {
            if (parent == null || parent.trim().isEmpty() || left < 0 || top < 0 || right > width
                    || bottom > height || right <= left || bottom <= top)
                throw new IllegalArgumentException("Invalid source support bounds");
        }
        boolean contains(float x, float y) {
            return x * width >= left && x * width < right && y * height >= top && y * height < bottom;
        }
        boolean sameParent(Coverage other) {
            return parent.equals(other.parent) && width == other.width && height == other.height;
        }
    }

    static boolean preserves(ScorePageInterpretation primary, Coverage before,
            ScorePageInterpretation retry, Coverage after) {
        if (!before.sameParent(after)) return false;
        var required = new java.util.ArrayList<MeasureGridReview.Head>();
        for (var note : primary.notes()) {
            if (note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || note.clefBottomDiatonic() == ScoreNoteEvent.CLEF_UNKNOWN) continue;
            float x = sourceX(primary, note), y = note.pageY();
            if (!before.contains(x, y)) continue;
            if (!after.contains(x, y)) return false;
            required.add(new MeasureGridReview.Head(x, y, note));
        }
        if (required.isEmpty()) return true;
        var observed = new java.util.ArrayList<MeasureGridReview.Head>();
        for (var note : retry.notes()) {
            if (note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || note.clefBottomDiatonic() == ScoreNoteEvent.CLEF_UNKNOWN) continue;
            float x = sourceX(retry, note), y = note.pageY();
            if (after.contains(x, y)) observed.add(new MeasureGridReview.Head(x, y, note));
        }
        return MeasureGridReview.matches(required, observed, required.size());
    }

    private static float sourceX(ScorePageInterpretation score, ScoreNoteEvent note) {
        if (note.measureIndex() < 0 || note.measureIndex() >= score.measures().size()) return Float.NaN;
        var bar = score.measures().get(note.measureIndex());
        return bar.left() + note.positionInMeasure() * (bar.right() - bar.left());
    }
}
