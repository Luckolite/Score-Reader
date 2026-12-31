// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** A caption establishes the meaning of isolated crosses below a solo's lower voice. */
final class PrintedLeftHandPizzicato {
    private static final Pattern CAPTION = Pattern.compile("(?i)left[\\s-]+hand\\s+pizz(?:icato)?\\.?");
    private static final int INK = 175;
    private static final int THIN_SHAFT = 195;

    private PrintedLeftHandPizzicato() {}

    static ScorePageInterpretation capture(ScorePageInterpretation score,
            List<PlayingTechniqueDetector.Word> words, byte[] gray, byte[] source, int width, int height) {
        if (words.isEmpty() || score.notes().isEmpty() || score.notes().size() > 4096) return score;
        var captions = new ArrayList<PlayingTechniqueDetector.Word>();
        for (var word : words) {
            if (word.text() != null && CAPTION.matcher(word.text().trim()).matches()
                    && word.left() >= 0 && word.left() < word.right() && word.right() <= 1
                    && word.top() >= 0 && word.top() < word.bottom() && word.bottom() <= 1)
                captions.add(word);
        }
        if (captions.isEmpty() || width <= 0 || height <= 0 || gray == null || source == null
                || gray.length != (long) width * height || gray.length != source.length) return score;

        var marks = new ArrayList<Mark>();
        Mark first = null;
        for (var note : score.notes()) {
            if (note.staffCount() != 1) return score;
            if (note.staffIndex() != 0 || note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || note.visualSize() != ScoreNoteEvent.VisualSize.FULL || note.tiedFromPrevious()
                    || note.stemDirection() >= 0 || note.measureIndex() < 0
                    || note.measureIndex() >= score.measures().size()
                    || !(note.positionInMeasure() >= 0 && note.positionInMeasure() <= 1)
                    || !(note.pageY() > 0 && note.pageY() < 1)) continue;
            var bar = score.measures().get(note.measureIndex());
            float gap = (bar.bottom() - bar.top()) * height / 8.2f;
            if (!(gap >= 7 && gap <= 80)) continue;
            float x = (bar.left() + note.positionInMeasure() * (bar.right() - bar.left())) * width;
            float y = note.pageY() * height;
            if (!(x >= gap && x < width - gap && y + 5.4f * gap < height)) continue;
            var sign = cross(gray, width, height, x, y, gap);
            if (sign == null) continue;
            if (source != gray) {
                var raw = cross(source, width, height, x, y, gap);
                if (raw == null || Math.abs(raw.x - sign.x) > .2f * gap
                        || Math.abs(raw.y - sign.y) > .2f * gap) continue;
            }
            if (!unique(score, note, gap, bar, width, height)) continue;
            var mark = new Mark(note, sign.x / width);
            marks.add(mark);
            if (marks.size() > 128) return score;
            for (var caption : captions) {
                if (caption.left() * width <= sign.x && sign.x <= caption.right() * width
                        && Math.abs(caption.top() * height - sign.y) <= 1.2f * gap
                        && (first == null || first.after(mark))) first = mark;
            }
        }
        if (first == null) return score;
        var events = new ArrayList<>(score.expressiveEvents());
        for (var mark : marks) {
            if (first.after(mark)) continue;
            var event = ScoreLeftHandPizzicato.mark(mark.note, mark.visualX);
            if (!events.contains(event)) events.add(event);
        }
        return score.withExpressiveEvents(events);
    }

    private record Mark(ScoreNoteEvent note, float visualX) {
        boolean after(Mark other) {
            return note.measureIndex() > other.note.measureIndex()
                    || note.measureIndex() == other.note.measureIndex() && visualX > other.visualX;
        }
    }

    private static boolean unique(ScorePageInterpretation score, ScoreNoteEvent note,
            float gap, MeasureRegion bar, int width, int height) {
        int count = 0;
        for (var other : score.notes()) {
            if (other.measureIndex() == note.measureIndex() && other.kind() == ScoreNoteEvent.Kind.PITCHED
                    && Math.abs(other.positionInMeasure() - note.positionInMeasure())
                            * (bar.right() - bar.left()) * width < .6f * gap
                    && Math.abs(other.pageY() - note.pageY()) * height <= gap && ++count > 1)
                return false;
        }
        return count == 1;
    }

    private record Cross(float x, float y) {}

    private static Cross cross(byte[] gray, int width, int height, float x, float y, float gap) {
        // Require the actual shaft, not just a stem label from a nearby voice.
        int top = Math.round(y + .5f * gap), bottom = Math.round(y + 2.8f * gap);
        boolean stem = false;
        for (int col = Math.round(x - .85f * gap); col <= x - .35f * gap; col++) {
            int dark = 0;
            for (int row = top; row <= bottom; row++)
                if ((gray[row * width + col] & 255) < THIN_SHAFT) dark++;
            if (dark >= .8f * (bottom - top + 1)) {
                stem = true;
                break;
            }
        }
        if (!stem) return null;
        var area = RawNumeralComponents.captureWindow(gray, width, height,
                Math.round(x - gap), Math.round(y + 2.4f * gap),
                Math.round(x + gap), Math.round(y + 5.3f * gap), INK);
        if (area == null) return null;
        Cross found = null;
        for (var c : area.components()) {
            if (c.left <= area.left || c.right >= area.right || c.top <= area.top || c.bottom >= area.bottom) continue;
            int w = c.right - c.left + 1, h = c.bottom - c.top + 1;
            float cx = (c.left + c.right) * .5f, cy = (c.top + c.bottom) * .5f;
            if (Math.abs(cx - x) > .3f * gap || cy < y + 3.3f * gap || cy > y + 4.5f * gap
                    || Math.min(w, h) < .7f * gap || Math.max(w, h) > 1.4f * gap
                    || Math.min(w, h) < .76f * Math.max(w, h)
                    || c.size() < .29f * w * h || c.size() > .74f * w * h) continue;
            int[] rows = new int[h], cols = new int[w];
            int corners = 0;
            for (int i = 0; i < c.size(); i++) {
                int col = c.pixel(i) % width, row = c.pixel(i) / width;
                rows[row - c.top]++;
                cols[col - c.left]++;
                if (Math.abs(col - cx) > .3f * w && Math.abs(row - cy) > .3f * h) corners++;
            }
            if (corners > c.size() * .03f || !axis(rows, w) || !axis(cols, h)) continue;
            if (found != null) return null;
            found = new Cross(cx, cy);
        }
        return found;
    }

    private static boolean axis(int[] lines, int span) {
        int center = 0;
        for (int i = 0; i < lines.length; i++) {
            if (Math.abs(i - .5f * (lines.length - 1)) <= .2f * lines.length)
                center = Math.max(center, lines[i]);
            else if (lines[i] > .8f * span) return false;
        }
        return center >= .85f * span;
    }
}
