// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import java.util.Locale;
import static io.github.luckolite.interpreter.ScoreExpressiveEvent.*;

/** Evidence for local tempo text, attacks, and restoration rails. */
final class PrintedTempoExpressionEvidence {
    private PrintedTempoExpressionEvidence() {}

    static PlayingTechniqueDetector.Word localizedRehearsalTempo(
            PlayingTechniqueDetector.Word line, byte[] gray, int width, int height) {
        if (gray == null || gray.length != (long) width * height) return null;
        int left = Math.round(line.left() * width), right = Math.round(line.right() * width);
        int top = Math.round(line.top() * height), bottom = Math.round(line.bottom() * height);
        if (left < 0 || right > width || top < 0 || bottom > height || right <= left || bottom <= top)
            return null;
        int glyphHeight = bottom - top;
        int requiredGap = Math.max(5, (int) Math.ceil(glyphHeight * .08));
        int rightOfInitial = -1, emptyFrom = -1;
        boolean hasInk = false;
        for (int x = left; x < right && x - left <= glyphHeight * 4; x++) {
            boolean ink = false;
            for (int y = top; y < bottom && !ink; y++) ink = (gray[y * width + x] & 255) < 160;
            if (!ink) {
                if (hasInk && emptyFrom < 0) emptyFrom = x;
                continue;
            }
            if (emptyFrom >= 0 && x - emptyFrom >= requiredGap) {
                if (rightOfInitial < 0) {
                    if (emptyFrom - left > glyphHeight * 1.1f || x - emptyFrom < requiredGap * 2)
                        return null;
                    rightOfInitial = x;
                } else {
                    if (emptyFrom - rightOfInitial < glyphHeight * .65f) return null;
                    return new PlayingTechniqueDetector.Word(line.text(), rightOfInitial / (float) width,
                            line.top(), emptyFrom / (float) width, line.bottom(), line.admission());
                }
            }
            hasInk = true;
            emptyFrom = -1;
        }
        return null;
    }

    /** Only optical callers supply both source planes. Keep independent PDF text APIs intact. */
    static List<PlayingTechniqueDetector.Word> supportedTempoWords(
            List<PlayingTechniqueDetector.Word> words, ScorePageInterpretation score,
            List<PlayingTechniqueDetector.Staff> staffs, byte[] prepared, byte[] source, int width, int height) {
        if (words.isEmpty() || prepared == null || width <= 0 || height <= 0
                || prepared.length != (long) width * height) return words;
        List<PlayingTechniqueDetector.Word> kept = null;
        for (int i = 0; i < words.size(); i++) {
            var word = words.get(i);
            if (!validCaptionBox(word)) {
                if (kept != null) kept.add(word);
                continue;
            }
            boolean visible = visible(word, prepared, source, width, height);
            var row = visible && words.size() >= 4 ? lyricStaff(word, staffs, height) : null;
            if ((!visible || row != null)
                    && ExpressiveDirectionText.parse(word.text()).stream()
                            .anyMatch(d -> ScoreExpressionDetector.tempoDirection(d.kind()))
                    && (!visible || lyricSequence(word, words, row, score, prepared, source, width, height))) {
                if (kept == null) kept = new java.util.ArrayList<>(words.subList(0, i));
            } else if (kept != null) kept.add(word);
        }
        return kept == null ? words : kept;
    }

    private static boolean visible(PlayingTechniqueDetector.Word word, byte[] prepared, byte[] source,
            int width, int height) {
        int x0 = Math.max(0, (int) (word.left() * width) - 1);
        int x1 = Math.min(width, (int) Math.ceil(word.right() * width) + 1);
        int y0 = Math.max(0, (int) (word.top() * height) - 1);
        int y1 = Math.min(height, (int) Math.ceil(word.bottom() * height) + 1);
        boolean raw = source != null && source != prepared && source.length == prepared.length;
        int count = 0;
        for (int y = y0; y < y1; y++) {
            for (int i = y*width+x0, end = y*width+x1; i < end; i++) {
                if (((prepared[i] & 255) < 233 || raw && (source[i] & 255) < 233) && ++count >= 4)
                    return true;
            }
        }
        return false;
    }

    private static PlayingTechniqueDetector.Staff lyricStaff(PlayingTechniqueDetector.Word word,
            List<PlayingTechniqueDetector.Staff> staffs, int height) {
        PlayingTechniqueDetector.Staff nearest = null;
        for (var staff : staffs) {
            float distance = word.top()*height - staff.bottom();
            if (distance < 0 || distance > 6*staff.gap() || staff.gap() <= 0) continue;
            if (nearest == null || staff.bottom() > nearest.bottom()) nearest = staff;
        }
        return nearest;
    }

    private static final java.util.regex.Pattern SYLLABLE =
            java.util.regex.Pattern.compile("[\\p{L}]{2,12}[-'\u2019]?");

    /** Repeated syllables must line up with different noteheads, not just share a text baseline. */
    private static boolean lyricSequence(PlayingTechniqueDetector.Word candidate,
            List<PlayingTechniqueDetector.Word> words, PlayingTechniqueDetector.Staff row,
            ScorePageInterpretation score, byte[] prepared, byte[] source, int width, int height) {
        float gap = row.gap();
        float anchor = lyricAnchor(candidate, row, score, width, height);
        if (anchor < 0) return false;
        float[] peers = new float[3];
        int count = 0;
        boolean adjacent = false;
        for (var word : words) {
            if (word == candidate || !validCaptionBox(word)
                    || word.left() < candidate.right() && word.right() > candidate.left()
                    || Math.abs(word.bottom()-candidate.bottom()) * height > .65f*gap
                    || Math.abs(word.left()-candidate.left()) * width > 25*gap
                    || (word.right()-word.left()) * width > 5*gap) continue;
            String text = word.text().strip();
            if (!SYLLABLE.matcher(text).matches() || !ExpressiveDirectionText.parse(text).isEmpty()
                    || Float.isFinite(ScoreDynamicsDetector.level(text))
                    || !visible(word, prepared, source, width, height)) continue;
            float x = lyricAnchor(word, row, score, width, height);
            if (x < 0 || Math.abs(x-anchor) < 1.5f*gap) continue;
            boolean separate = true;
            for (int i = 0; i < count; i++)
                if (Math.abs(x-peers[i]) < 1.5f*gap) separate = false;
            if (!separate) continue;
            if (count < peers.length) peers[count++] = x;
            if (Math.abs(x-anchor) < 9*gap) adjacent = true;
            if (count == peers.length && adjacent) return true;
        }
        return false;
    }

    private static float lyricAnchor(PlayingTechniqueDetector.Word word, PlayingTechniqueDetector.Staff row,
            ScorePageInterpretation score, int width, int height) {
        float gap = row.gap(), left = word.left()*width;
        float center = left + Math.min((word.right()*width-left)*.5f, 1.25f*gap);
        float nearest = -1, distance = 1.6f*gap;
        for (var note : score.notes()) {
            if (note.staffIndex() != row.index() || note.staffCount() != row.count()
                    || note.measureIndex() < 0 || note.measureIndex() >= score.measures().size()
                    || note.pageY()*height < row.top()-4*gap || note.pageY()*height > row.bottom()+4*gap
                    || ScoreNoteTiming.grace(note) || note.tiedFromPrevious()) continue;
            var bar = score.measures().get(note.measureIndex());
            float x = (bar.left()+(bar.right()-bar.left())*note.positionInMeasure())*width;
            if (x >= left-.25f*gap && x <= word.right()*width+.25f*gap && Math.abs(center-x) < distance) {
                nearest = x;
                distance = Math.abs(center-x);
            }
        }
        return nearest;
    }

    static boolean clippedLentoInVerse(
            PlayingTechniqueDetector.Word word, List<PlayingTechniqueDetector.Word> words) {
        if (!word.text().strip().equalsIgnoreCase("lento")) return false;
        for (var line : words) {
            if (line.left() + .006f >= word.left() || line.right() <= word.right()
                    || ExpressiveDirectionText.sectionalTempoCaption(line.text()) != null) continue;
            float overlap = Math.min(line.bottom(), word.bottom()) - Math.max(line.top(), word.top());
            if (overlap < (word.bottom() - word.top()) * .6f) continue;
            // A second crop can read the leading V in a verse's "vento" as an L or I.
            if (line.text().strip().toLowerCase(Locale.ROOT).matches(
                    ".*[ ](?:lento|iento|vento)[ ].*")) return true;
        }
        return false;
    }

    static boolean startsSystem(ScorePageInterpretation score, int index) {
        if (index == 0) return true;
        var bar = score.measures().get(index);
        var previous = score.measures().get(index - 1);
        return bar.top() > (previous.top() + previous.bottom()) * .5f;
    }

    static boolean nearFirstWrittenColumn(
            ScorePageInterpretation score, int measure, float x, int width, float gap) {
        var bar = score.measures().get(measure);
        float position = Float.POSITIVE_INFINITY;
        for (var note : score.notes())
            if (note.measureIndex() == measure) position = Math.min(position, note.positionInMeasure());
        for (var rest : score.rests())
            if (rest.measureIndex() == measure) position = Math.min(position, rest.positionInMeasure());
        float first = (bar.left() + position * (bar.right() - bar.left())) * width;
        return Math.abs(x - first) <= gap * 1.25f;
    }

    /** Associate OCR readings only when the shorter action is the trailing part of one line. */
    static boolean contextualTempoCrop(
            PlayingTechniqueDetector.Word word, List<PlayingTechniqueDetector.Word> words,
            int width, int height) {
        if (width <= 0 || height <= 0 || !validCaptionBox(word)) return false;
        String action = ExpressiveDirectionText.bareTempoAction(word.text());
        if (action.isEmpty()) return false;
        float rowHeight = (word.bottom() - word.top()) * height;
        for (var line : words) {
            if (line == word || !validCaptionBox(line) || line.left() >= word.left()) continue;
            float lineHeight = (line.bottom() - line.top()) * height;
            float overlap = (Math.min(line.bottom(), word.bottom()) - Math.max(line.top(), word.top())) * height;
            if (overlap < .75f * Math.max(rowHeight, lineHeight)
                    || Math.abs(line.right() - word.right()) * width > .35f * rowHeight) continue;
            var context = ExpressiveDirectionText.tempoCropContext(action, line.text());
            if (context == ExpressiveDirectionText.TempoCropContext.NEGATED) return true;
            // A qualified reading can replace its crop only at the same alignment column.
            if (context == ExpressiveDirectionText.TempoCropContext.QUALIFIED
                    && (word.left() - line.left()) * width <= .5f * rowHeight) return true;
        }
        return false;
    }

    private static boolean validCaptionBox(PlayingTechniqueDetector.Word word) {
        return word.left() >= 0 && word.top() >= 0 && word.right() <= 1 && word.bottom() <= 1
                && word.left() < word.right() && word.top() < word.bottom();
    }


    /** A bare slow tempo crop must not replace a qualified instruction on the same line. */
    static PlayingTechniqueDetector.Word relativeWords(PlayingTechniqueDetector.Word word,
            List<PlayingTechniqueDetector.Word> words, int width, int height) {
        String text = word.text().strip();
        if (text.length() > 12 || !validCaptionBox(word)) return word;
        String suffix = text.toLowerCase(Locale.ROOT);
        if (suffix.endsWith(".") || suffix.endsWith("!")) suffix = suffix.substring(0, suffix.length()-1);
        if (!suffix.equals("meno") && !suffix.equals("lento") && !suffix.equals("mosso")
                && !suffix.equals("piu lento") && !suffix.equals("più lento")) return word;
        PlayingTechniqueDetector.Word joined = null;
        float size = (word.bottom()-word.top()) * height;
        for (var line : words) {
            if (line.left() >= word.left() || !validCaptionBox(line)) continue;
            float overlap = Math.min(line.bottom(),word.bottom()) - Math.max(line.top(),word.top());
            if (overlap < .70f * Math.max(line.bottom()-line.top(), word.bottom()-word.top())) continue;
            if (Math.abs(line.right()-word.right()) * width <= .35f * size) {
                var full = ExpressiveDirectionText.sectionalTempoCaption(line.text());
                if (full != null && ExpressiveDirectionText.relativeCaption(full)
                        && full.qualifierText().endsWith(" " + suffix.replace('ù','u'))) return null;
            }
            float space = (word.left()-line.right()) * width;
            if (space < -.65f * size || space > .8f * size || !EnglishCharacterOcrContext.admitted(line)) continue;
            String first = line.text().strip();
            if (first.equalsIgnoreCase("pocoapoco")) first = "poco a poco";
            String both = first + " " + text;
            var label = ExpressiveDirectionText.sectionalTempoCaption(both);
            if (label == null || !ExpressiveDirectionText.relativeCaption(label)) continue;
            if (joined != null) return null;
            joined = new PlayingTechniqueDetector.Word(both, line.left(), Math.min(line.top(), word.top()),
                    word.right(), Math.max(line.bottom(), word.bottom()), word.admission());
        }
        return joined == null ? word : joined;
    }

    static boolean coveredTempoWord(
            PlayingTechniqueDetector.Word word, List<PlayingTechniqueDetector.Word> words) {
        String qualified = switch (word.text().strip().toLowerCase(Locale.ROOT)) {
            case "slower" -> "slightly slower";
            case "adagio" -> "molto adagio";
            default -> "";
        };
        if (qualified.isEmpty()) return false;
        for (var other : words) {
            if (!other.text().strip().replaceFirst("[.!]$", "").equalsIgnoreCase(qualified)
                    || other.left() >= word.left() || other.right() + .002f < word.right()) continue;
            float overlap = Math.min(word.bottom(), other.bottom()) - Math.max(word.top(), other.top());
            if (overlap >= (word.bottom() - word.top()) * .6f) return true;
        }
        return false;
    }

    /** A uniquely aligned sounding column can realize the tempo shared with a silent staff. */
    static ScoreNoteEvent alignedTempoAttack(ScorePageInterpretation score, ScoreRestEvent rest) {
        if (rest.staffCount() < 2 || rest.isFullMeasure()) return null;
        ScoreNoteEvent selected = null;
        for (var note : score.notes()) {
            if (note.measureIndex() != rest.measureIndex() || note.staffCount() != rest.staffCount()
                    || note.staffIndex() == rest.staffIndex() || note.crossStaffBeam()
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || Math.abs(note.positionInMeasure() - rest.positionInMeasure()) > .008f) continue;
            if (selected != null && (selected.staffIndex() != note.staffIndex()
                    || Math.abs(selected.positionInMeasure() - note.positionInMeasure()) > .003f)) return null;
            selected = note;
        }
        return selected;
    }

    static boolean localTempoNote(
            ScorePageInterpretation score, ScoreNoteEvent note, PlayingTechniqueDetector.Staff staff,
            PlayingTechniqueDetector.Word word, int width, int height) {
        if (note == null || staff == null) return false;
        var measure = score.measures().get(note.measureIndex());
        float column = measure.left() + note.positionInMeasure() * (measure.right() - measure.left());
        float vertical = staff.top() - word.bottom() * height;
        return vertical >= -staff.gap() * .3f && vertical <= staff.gap() * 2.5f
                && Math.abs(column - word.left()) * width <= staff.gap() * .85f;
    }

    static boolean restorationRails(
            List<RawStaffLineDetector.StaffLines> rows, PlayingTechniqueDetector.Staff staff,
            byte[] gray, int width, int height, float x) {
        float gap = staff.gap();
        int left = Math.max(0, Math.round(x - gap)), right = Math.min(width - 1, Math.round(x + gap));
        if (right - left < 4) return false;
        for (var row : rows) {
            if (Math.abs(row.bottom() - staff.bottom()) > gap * .6f
                    || Math.abs(row.gap() - gap) > gap * .15f) continue;
            int supported = 0;
            for (int y : row.rows()) {
                if (y <= 0 || y + 1 >= height) continue;
                int ink = 0;
                for (int col = left; col <= right; col++)
                    if ((gray[(y - 1) * width + col] & 255) <= 175
                            || (gray[y * width + col] & 255) <= 175
                            || (gray[(y + 1) * width + col] & 255) <= 175) ink++;
                if (ink * 2 >= right - left + 1) supported++;
            }
            if (supported >= 4) return true;
        }
        return false;
    }
}
