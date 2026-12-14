// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Associates lines of sung text with written attacks before playback repeats are expanded. */
public final class PrintedLyrics {
    private PrintedLyrics() {}

    /** Page-relative bounds. Symbol boxes, when available, use the same coordinates as the word. */
    public record Word(
            String text, float left, float top, float right, float bottom, List<Word> symbols) {
        public Word {
            symbols = List.copyOf(symbols);
        }

        public Word(String text, float left, float top, float right, float bottom) {
            this(text, left, top, right, bottom, List.of());
        }

        float center() {
            return (left + right) * .5f;
        }

        float baseline() {
            return bottom - .22f * (bottom - top);
        }

        boolean valid() {
            return text != null
                    && !text.isBlank()
                    && left >= 0
                    && right <= 1
                    && right > left
                    && top >= 0
                    && bottom <= 1
                    && bottom > top;
        }
    }

    public record Anchor(
            int index,
            int staff,
            float x,
            float y,
            float staffBottom,
            float spacing,
            boolean tied) {
        public Anchor(int index, int staff, float x, float y, float staffBottom, float spacing) {
            this(index, staff, x, y, staffBottom, spacing, false);
        }
    }

    /** Verse numbers start at one. Empty text extends a vowel. A final hyphen joins syllables. */
    public record Match(int index, int verse, String text) {}

    public static List<Word> fromOcr(OcrText text, int width, int height) {
        if (text == null || width < 1 || height < 1) return List.of();
        var words = new ArrayList<Word>();
        for (var block : text.blocks())
            for (var line : block.lines())
                for (var element : line.elements()) {
                    if (element.box() == null) continue;
                    var symbols = new ArrayList<Word>();
                    for (var symbol : element.symbols()) {
                        if (symbol.box() == null) continue;
                        var glyph = word(symbol.text(), symbol.box(), width, height, List.of());
                        if (glyph.valid()) symbols.add(glyph);
                    }
                    var token = word(element.text(), element.box(), width, height, symbols);
                    if (token.valid()) words.add(token);
                }
        return List.copyOf(words);
    }

    private static Word word(String text, OcrText.Box box, float w, float h, List<Word> symbols) {
        return new Word(
                text,
                Math.max(0f, box.left / w),
                Math.max(0f, box.top / h),
                Math.min(1f, box.right / w),
                Math.min(1f, box.bottom / h),
                symbols);
    }

    /** Derive one vertical staff space from pitch changes on a common measured staff. */
    public static List<Anchor> anchors(
            List<MeasureRegion> measures, List<ScoreNoteEvent> notes, int firstIndex) {
        record Lane(int measure, int staff) {}
        Map<Lane, ScoreNoteEvent> previous = new HashMap<>();
        List<Float> gaps = new ArrayList<>(), estimates = new ArrayList<>();
        for (var n : notes) {
            if (n.measureIndex() < 0 || n.measureIndex() >= measures.size()) continue;
            var prior = previous.put(new Lane(n.measureIndex(), n.staffIndex()), n);
            if (prior == null) {
                var bar = measures.get(n.measureIndex());
                float estimate = (bar.bottom() - bar.top()) / Math.max(9, n.staffCount() * 10);
                if (estimate > .0005f && estimate < .05f) estimates.add(estimate);
            } else if (prior.staffStep() != n.staffStep()) {
                float gap = 2 * (prior.pageY() - n.pageY()) / (n.staffStep() - prior.staffStep());
                if (gap > .0005f && gap < .05f) gaps.add(gap);
            }
        }
        var sample = gaps.isEmpty() ? estimates : gaps;
        if (sample.isEmpty()) return List.of();
        sample.sort(Float::compare);
        float spacing = sample.get(sample.size() / 2);
        var result = new ArrayList<Anchor>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() < 0
                    || n.measureIndex() >= measures.size()
                    || (n.articulations() & NoteOrnament.GRACE) != 0) continue;
            var bar = measures.get(n.measureIndex());
            float x = bar.left() + n.positionInMeasure() * (bar.right() - bar.left());
            result.add(
                    new Anchor(
                            firstIndex + i,
                            n.staffIndex(),
                            x,
                            n.pageY(),
                            n.pageY() + n.staffStep() * spacing * .5f,
                            spacing,
                            n.tiedFromPrevious()));
        }
        return List.copyOf(result);
    }

    public static List<Match> align(List<Word> words, List<Anchor> anchors) {
        return align(words, anchors, word -> false);
    }

    public static List<Match> align(
            List<Word> words, List<Anchor> anchors, Predicate<String> knownWord) {
        if (words.isEmpty() || anchors.isEmpty()) return List.of();
        var rows = staffRows(anchors);
        if (rows.isEmpty()) return List.of();
        var text = new ArrayList<Word>();
        for (var w : words) if (w != null && w.valid()) text.add(w);
        text.sort(Comparator.comparingDouble(Word::baseline).thenComparingDouble(Word::left));
        // The closest staff above the text owns it. A pitch stave below never steals verse two.
        int cursor = -1;
        for (var word : text) {
            while (cursor + 1 < rows.size() && rows.get(cursor + 1).bottom < word.baseline())
                cursor++;
            if (cursor < 0) continue;
            var row = rows.get(cursor);
            float distance = (word.baseline() - row.bottom) / row.gap;
            if (distance < .55f || distance > 13 || word.bottom() - word.top() > 3.4f * row.gap)
                continue;
            row.add(word);
        }
        List<Match> out = new ArrayList<>();
        for (var row : rows) row.assign(out, knownWord);
        return finish(out, rows);
    }

    /**
     * Repair one physical page without OCR. Both lists must use the same note index origin.
     * Drops isolated dynamic abbreviations. Other words, including manual edits, stay intact.
     */
    public static List<Match> repair(List<Match> matches, List<Anchor> anchors) {
        if (matches.isEmpty() || anchors.isEmpty()) return List.copyOf(matches);
        return finish(matches, staffRows(anchors));
    }

    private static List<Row> staffRows(List<Anchor> anchors) {
        var sorted = new ArrayList<>(anchors);
        sorted.sort(
                Comparator.comparingDouble(Anchor::staffBottom).thenComparingInt(Anchor::staff));
        var rows = new ArrayList<Row>();
        var last = new HashMap<Integer, Row>();
        for (var a : sorted) {
            if (!(a.x() >= 0
                    && a.x() <= 1
                    && a.spacing() > 0
                    && Float.isFinite(a.spacing())
                    && Float.isFinite(a.staffBottom()))) continue;
            var row = last.get(a.staff());
            if (row == null || a.staffBottom() > row.bottom + 1.8f * row.gap) {
                row = new Row(a.staffBottom(), a.spacing());
                rows.add(row);
                last.put(a.staff(), row);
            }
            row.notes.add(a);
        }
        for (var row : rows) row.collapseChords();
        return rows;
    }

    private static List<Match> finish(List<Match> matches, List<Row> rows) {
        if (matches.isEmpty()) return List.of();
        var byNote = new HashMap<Integer, List<Match>>();
        for (var match : matches)
            byNote.computeIfAbsent(match.index(), k -> new ArrayList<>()).add(match);
        var result = new LinkedHashSet<>(matches);
        for (var row : rows) row.repair(byNote, result);
        var sorted = new ArrayList<>(result);
        sorted.sort(Comparator.comparingInt(Match::index).thenComparingInt(Match::verse));
        return List.copyOf(sorted);
    }

    private static final class Line {
        final ArrayList<Word> words = new ArrayList<>();
        float baseline;

        void add(Word w) {
            words.add(w);
            baseline += (w.baseline() - baseline) / words.size();
        }
    }

    // These abbreviations can occur on the same OCR baseline as genuine sung text.
    // Keep ordinary words such as "fine", "solo" and "voice" in mixed lines.
    private static final Pattern DYNAMIC =
            Pattern.compile(
                    "(?:p{1,4}|f{1,4}|m[pf]|s?fz?p?|rfz|cresc|decresc|ritardando|rall[ae]ntando)\\.?",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern MARKING =
            Pattern.compile(
                    "(?:p{1,4}|f{1,4}|mp|mf|s?fz?p?|sfz|rfz|fp|cresc|decresc|dim|rit|rall|accel|rubato|"
                            + "pizz|arco|legato|staccato|dolce|cantabile|andante|allegro|adagio|largo|moderato|"
                            + "fine|coda|segno|tempo|piano|violin|viola|cello|guitar|soprano|alto|tenor|bass|voice|"
                            + "ped|simile|solo|tutti|unis|div|unisone|tacet|crescend[o]?|copyright|©|d\\.s|d\\.c)\\.?",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern CHORD =
            Pattern.compile("[A-G](?:b|#|♭|♯)?(?:m|maj|min|sus|dim|aug)?[0-9]*(?:/[A-G][b#♭♯]?)?");
    private static final Pattern TOKEN = Pattern.compile("['\\p{L}]+|-+|_+");
    private static final Pattern NUMBER = Pattern.compile("^([1-9])[.)]");
    private static final Pattern DIRECTIONS =
            Pattern.compile(
                    "(?:con (?:brio|moto|fuoco|espressione|anima)|a tempo|da capo|dal segno|al (?:fine|coda)|"
                            + "d\\.?[cs]\\.? al (?:fine|coda)|poco (?:a poco|rit|rall)|ritardando|molto (?:rit|rall)|senza pedale|sotto voce|"
                            + "simile|all rights reserved|do not (?:copy|distribute)).*",
                    Pattern.CASE_INSENSITIVE);

    private static final class Row {
        final float bottom, gap;
        final ArrayList<Anchor> notes = new ArrayList<>();
        final ArrayList<Line> lines = new ArrayList<>();

        Row(float bottom, float gap) {
            this.bottom = bottom;
            this.gap = gap;
        }

        void collapseChords() {
            notes.sort(Comparator.comparingDouble(Anchor::x).thenComparingDouble(Anchor::y));
            int size = 0;
            for (var a : notes) {
                if (size == 0 || a.x() - notes.get(size - 1).x() > .45f * gap) notes.set(size++, a);
                else if (a.y() < notes.get(size - 1).y()) notes.set(size - 1, a);
            }
            notes.subList(size, notes.size()).clear();
        }

        void add(Word word) {
            if (lines.isEmpty()
                    || word.baseline() - lines.get(lines.size() - 1).baseline > .72f * gap)
                lines.add(new Line());
            lines.get(lines.size() - 1).add(word);
        }

        void assign(List<Match> out, Predicate<String> dictionary) {
            int nextVerse = 1;
            float previous = bottom;
            for (var line : lines) {
                if (line.baseline - previous > (nextVerse == 1 ? 6.2f : 3.1f) * gap) break;
                line.words.sort(Comparator.comparingDouble(Word::left));
                int verse = nextVerse;
                Matcher number = NUMBER.matcher(line.words.get(0).text());
                if (number.find()) verse = Math.max(verse, Integer.parseInt(number.group(1)));
                var syllables = new ArrayList<Syllable>();
                boolean lexical = false;
                StringBuilder phrase = new StringBuilder();
                for (var w : line.words) {
                    String value =
                            w.text()
                                    .strip()
                                    .replace('’', '\'')
                                    .replace('‘', '\'')
                                    .replace('‐', '-')
                                    .replace('‑', '-')
                                    .replace('–', '-');
                    if (value.length() > 120
                            || value.contains("www.")
                            || value.contains("@")
                            || value.contains("://")
                            || DYNAMIC.matcher(value).matches()) continue;
                    if (phrase.length() > 0) phrase.append(' ');
                    phrase.append(value);
                    if (!CHORD.matcher(value).matches()
                            && !MARKING.matcher(value).matches()
                            && value.chars().anyMatch(Character::isLetter)) lexical = true;
                    tokens(w, value, syllables, dictionary);
                }
                if (!lexical || syllables.isEmpty() || DIRECTIONS.matcher(phrase).matches())
                    continue;
                if (syllables.size() == 1
                        && (syllables.get(0).text.length() < 2
                                || MARKING.matcher(syllables.get(0).text).matches())) continue;
                int before = out.size();
                assignLine(syllables, verse, out, dictionary);
                if (out.size() > before) {
                    previous = line.baseline;
                    nextVerse = verse + 1;
                }
            }
        }

        void tokens(Word w, String value, List<Syllable> result, Predicate<String> dictionary) {
            Matcher matcher = TOKEN.matcher(value);
            while (matcher.find()) {
                String token = matcher.group();
                if (token.startsWith("-") || token.startsWith("_")) {
                    if (result.isEmpty()) continue;
                    var previous = result.get(result.size() - 1);
                    if (token.startsWith("-")) previous.join = true;
                    else previous.extend = Math.max(previous.extend, w.right());
                    continue;
                }
                if (!token.chars().anyMatch(Character::isLetter)) continue;
                float[] edges = new float[token.length() + 1];
                for (int j = 0; j <= token.length(); j++) {
                    int p = matcher.start() + j;
                    if (w.symbols().size() == value.length()) {
                        if (p == 0) edges[j] = w.left();
                        else if (p == value.length()) edges[j] = w.right();
                        else
                            edges[j] =
                                    (w.symbols().get(p - 1).right() + w.symbols().get(p).left())
                                            * .5f;
                    } else edges[j] = w.left() + (w.right() - w.left()) * p / value.length();
                }
                if (!splitRun(token, edges, result, dictionary))
                    result.add(new Syllable(token, edges[0], edges[token.length()]));
            }
        }

        // OCR sometimes fuses neighbours. Require two distinct onsets inside the printed run
        // and choose seams by their distance to the midway points between sung attacks.
        boolean splitRun(
                String text, float[] edges, List<Syllable> result, Predicate<String> dictionary) {
            int len = text.length();
            if (len < 4
                    || len > 64
                    || edges[len] - edges[0] < 2.9f * gap
                    || dictionary.test(text.toLowerCase(Locale.ROOT))) return false;
            int first = 0;
            while (first < notes.size() && notes.get(first).x() < edges[0] - .25f * gap) first++;
            int end = first;
            while (end < notes.size() && notes.get(end).x() < edges[len] + .25f * gap) end++;
            int count = end - first;
            if (count < 2 || count > 12 || count > len) return false;
            if (count == 2 && notes.get(first + 1).tied()) return false;
            int[] splits =
                    PrintedLyricsSeams.divide(text, edges, notes.subList(first, end), dictionary);
            if (splits == null) return false;
            for (int i = 0; i < count; i++) {
                int start = splits[i];
                if (start == splits[i + 1]) continue;
                // Two consecutive tie hints inside a single OCR word often belong to
                // the same vowel. Keep that word intact when the lexicon confirms it.
                if (i + 1 < count
                        && notes.get(first + i).tied()
                        && notes.get(first + i + 1).tied()
                        && dictionary.test(
                                text.substring(start, splits[i + 2]).toLowerCase(Locale.ROOT))) i++;
                result.add(
                        new Syllable(
                                text.substring(start, splits[i + 1]),
                                edges[start],
                                edges[splits[i + 1]]));
            }
            return true;
        }

        void repair(Map<Integer, List<Match>> byNote, Set<Match> result) {
            var previous = new HashMap<Integer, Integer>();
            var afterMarking = new LinkedHashSet<Integer>();
            for (int j = 0; j < notes.size(); j++) {
                var entries = byNote.get(notes.get(j).index());
                if (entries == null) continue;
                for (var match : entries) {
                    int verse = match.verse();
                    if (DYNAMIC.matcher(match.text()).matches()) {
                        result.remove(match);
                        afterMarking.add(verse);
                        continue;
                    }
                    Integer start = previous.get(verse);
                    if (match.text().isEmpty()) {
                        if (afterMarking.contains(verse)) result.remove(match);
                        continue;
                    }
                    afterMarking.remove(verse);
                    previous.put(verse, j);
                    if (start == null || j - start < 2 || j - start > 5) continue;
                    boolean ornament = compressedApproach(start, j);
                    if (!ornament && !stepwiseRun(start, j)) continue;
                    for (int k = start + 1; k < j; k++) {
                        var note = notes.get(k);
                        var extension = new Match(note.index(), verse, "");
                        if (!ornament) result.add(extension);
                        else if (!note.tied()) result.remove(extension);
                    }
                }
            }
        }

        // A tiny, leaping pickup immediately before a printed syllable belongs to that
        // attack. Do not stretch the preceding vowel through the pickup cluster.
        boolean compressedApproach(int start, int end) {
            var before = notes.get(end - 1);
            var next = notes.get(end);
            return end - start <= 3
                    && next.x() - notes.get(start + 1).x() < 3.5f * gap
                    && !before.tied()
                    && !next.tied()
                    && next.x() - before.x() < 1.5f * gap
                    && Math.abs(next.y() - before.y()) > 1.5f * gap;
        }

        // Wide engraving can spread a short melisma across several measures. A moving
        // stepwise cluster surrounded by two lyrics is stronger evidence than width alone.
        boolean stepwiseRun(int start, int end) {
            if (end - start < 3) return false;
            int steps = 0;
            boolean clustered = false;
            for (int k = start + 1; k <= end; k++) {
                var prev = notes.get(k - 1);
                var note = notes.get(k);
                float distance = note.x() - prev.x();
                if (distance > 17 * gap) return false;
                if (k == end) break;
                float move = Math.abs(note.y() - prev.y());
                if (move > .85f * gap) return false;
                if (move > .25f * gap) steps++;
                if (k > start + 1 && distance < 4.5f * gap) clustered = true;
            }
            return clustered && steps >= 2;
        }

        void assignLine(
                List<Syllable> syllables,
                int verse,
                List<Match> out,
                Predicate<String> dictionary) {
            // A monotone minimum-cost path prevents one stray OCR box from shifting all later
            // words.
            int m = syllables.size(), n = notes.size();
            if ((long) m * n > 1_000_000) return;
            byte[][] path = new byte[m + 1][n + 1];
            float[] last = new float[n + 1], now = new float[n + 1];
            for (int i = 1; i <= m; i++) {
                Syllable s = syllables.get(i - 1);
                now[0] = i;
                for (int j = 1; j <= n; j++) {
                    var a = notes.get(j - 1);
                    float dx = Math.abs(a.x() - s.center()) / gap;
                    float limit = Math.min(3.0f, 1.2f + (s.right - s.left) / gap * .45f);
                    float cost = last[j - 1] + dx * dx / (limit * limit) + (a.tied() ? .07f : 0f);
                    if (dx < limit && cost < now[j - 1] && cost < last[j] + 1) {
                        now[j] = cost;
                        path[i][j] = 1;
                    } else if (now[j - 1] < last[j] + 1) {
                        now[j] = now[j - 1];
                        path[i][j] = 2;
                    } else now[j] = last[j] + 1;
                }
                float[] temp = last;
                last = now;
                now = temp;
            }
            Syllable[] matched = new Syllable[n];
            int total = 0;
            for (int i = m, j = n; i > 0 && j > 0; ) {
                if (path[i][j] == 1) {
                    matched[--j] = syllables.get(--i);
                    total++;
                } else if (path[i][j] == 2) j--;
                else i--;
            }
            if (total * 2 < m) return;
            int prior = -1;
            for (int j = 0; j < n; j++) {
                var current = matched[j];
                if (current == null) continue;
                if (prior >= 0 && !matched[prior].join) {
                    var p = matched[prior];
                    if (current.left - p.right <= 1.5f * gap
                            && dictionary.test((p.text + current.text).toLowerCase(Locale.ROOT))
                            && (!dictionary.test(p.text.toLowerCase(Locale.ROOT))
                                    || !dictionary.test(current.text.toLowerCase(Locale.ROOT))))
                        p.join = true;
                }
                prior = j;
            }
            int next = n;
            for (int j = n - 1; j >= 0; j--) {
                if (matched[j] != null) {
                    var s = matched[j];
                    out.add(new Match(notes.get(j).index(), verse, s.text + (s.join ? "-" : "")));
                    // Explicitly marked ties and extenders may end a line. Otherwise only
                    // bridge nearby internal gaps, never a distant instrumental passage.
                    for (int k = j + 1; k < next; k++) {
                        var a = notes.get(k);
                        boolean close =
                                next < n
                                        && next - j <= 5
                                        && notes.get(next).x() - notes.get(j).x() < gap * 14;
                        if (k - j <= 3
                                && notes.get(j + 1).tied()
                                && a.x() - notes.get(k - 1).x() < 4 * gap) close = true;
                        if (!a.tied() && a.x() > s.extend && !close) break;
                        out.add(new Match(a.index(), verse, ""));
                    }
                    next = j;
                }
            }
        }
    }

    private static final class Syllable {
        final String text;
        final float left, right;
        float extend = -1;
        boolean join;

        Syllable(String text, float left, float right) {
            this.text = text;
            this.left = left;
            this.right = right;
        }

        float center() {
            return (left + right) * .5f;
        }
    }
}
