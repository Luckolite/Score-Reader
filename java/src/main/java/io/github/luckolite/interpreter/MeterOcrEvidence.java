// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.regex.Pattern;

/** Conservative evidence from OCR of a verified, horizontally reflowed signature crop. */
public final class MeterOcrEvidence {
    private static final Pattern FRACTION_TOKEN = Pattern.compile("[0-9/|]+");
    private static final Pattern COMPLETE_FRACTION = Pattern.compile("[0-9]{1,2}[/|][0-9]{1,2}");
    private static final Pattern PUNCTUATION_TOKEN = Pattern.compile("[/|.,:]+");
    private static final Pattern ATTACHED_DENOMINATOR = Pattern.compile("[/|][0-9]{1,2}");
    private static final Pattern DIGITS = Pattern.compile("[0-9]{1,2}");
    private static final Pattern FRACTION_SEPARATOR = Pattern.compile("[/|]");

    private MeterOcrEvidence() {}

    public record Token(String text, int left, int top, int right, int bottom) {}

    /** Match the staff cleaner's ink decision before adding reconstructed black strokes. */
    public static boolean ink(int luminance) {
        return luminance >= 0 && luminance < 135;
    }

    public static String horizontalFraction(List<Token> input) {
        var tokens = new ArrayList<Token>();
        for (Token token : input)
            if (token != null
                    && token.text() != null
                    && token.right() > token.left()
                    && token.bottom() > token.top()
                    && FRACTION_TOKEN.matcher(token.text().trim()).matches()) tokens.add(token);
        tokens.sort(Comparator.comparingInt(Token::left));
        if (tokens.size() > 3) return tokens.size() == input.size() ? splitFraction(tokens) : "";
        var choices = new HashSet<String>();
        for (int i = 0; i < tokens.size(); i++) {
            Token previous = tokens.get(i);
            String text = previous.text().trim();
            addFraction(choices, text);
            // OCR can split a printed fraction into '3', '/8' or '3', '/', '8'.
            for (int j = i + 1; j < Math.min(tokens.size(), i + 3); j++) {
                Token next = tokens.get(j);
                int overlap =
                        Math.min(previous.bottom(), next.bottom())
                                - Math.max(previous.top(), next.top());
                int height =
                        Math.min(previous.bottom() - previous.top(), next.bottom() - next.top());
                int gap = next.left() - previous.right();
                if (gap < 0 || gap > height * 1.5f || overlap < height * .65f) break;
                text += next.text().trim();
                addFraction(choices, text);
                previous = next;
            }
        }
        return choices.size() == 1 ? choices.iterator().next() : "";
    }

    private static void addFraction(HashSet<String> choices, String text) {
        // Never guess a slash from a '1', or turn arbitrary letters into digits.
        if (!COMPLETE_FRACTION.matcher(text).matches()) return;
        String[] parts = FRACTION_SEPARATOR.split(text, 0);
        int numerator = Integer.parseInt(parts[0]), denominator = Integer.parseInt(parts[1]);
        if (numerator >= 1
                && numerator <= 32
                && denominator >= 1
                && denominator <= 32
                && (denominator & (denominator - 1)) == 0)
            choices.add(numerator + "/" + denominator);
    }

    // The same digit may be detected twice. Only two separate, aligned
    // boxes can represent a new two-digit number; never use just its suffix.
    private static String slotValue(List<Token> row) {
        if (row.size() == 1) return row.get(0).text().trim();
        if (row.size() != 2) return "";
        Token first = row.get(0), last = row.get(1);
        if (first.left() > last.left()) {
            Token previous = first;
            first = last;
            last = previous;
        }
        String a = first.text().trim(), b = last.text().trim();
        int ah = first.bottom() - first.top(), bh = last.bottom() - last.top();
        int aw = first.right() - first.left(), bw = last.right() - last.left();
        int overlap = Math.min(first.bottom(), last.bottom()) - Math.max(first.top(), last.top());
        if (overlap < Math.max(ah, bh) * .78f) return "";
        int separation = last.left() - first.right();
        if (separation < 0) {
            int common = Math.min(first.right(), last.right()) - last.left();
            return a.equals(b) && common >= Math.max(aw, bw) * .8f ? a : "";
        }
        if (a.length() != 1 || b.length() != 1 || aw > ah || bw > bh
                || separation > Math.min(ah, bh) * .55f) return "";
        return a + b;
    }

    // Android's horizontal OCR can put one box around every figure and
    // separator. A partial match must not silently shorten either number.
    private static String splitFraction(List<Token> tokens) {
        if (tokens.size() > 5) return "";
        int separator = -1;
        for (int i = 0; i < tokens.size(); i++) {
            var token = tokens.get(i);
            String text = token.text().trim();
            if (FRACTION_SEPARATOR.matcher(text).matches() && separator < 0) separator = i;
            else if (!DIGITS.matcher(text).matches()) return "";
            if (i == 0) continue;
            var previous = tokens.get(i - 1);
            int gap = token.left() - previous.right();
            int overlap = Math.min(previous.bottom(), token.bottom()) - Math.max(previous.top(), token.top());
            int height = Math.min(previous.bottom() - previous.top(), token.bottom() - token.top());
            if (gap < 0 || gap > height * 1.5f || overlap < height * .65f) return "";
        }
        if (separator < 1 || separator >= tokens.size() - 1) return "";
        String upper = slotValue(tokens.subList(0, separator));
        String lower = slotValue(tokens.subList(separator + 1, tokens.size()));
        return singleReading(List.of(upper + "/" + lower));
    }

    /** Read digits from known numerator/denominator slots in a generated horizontal crop. */
    public static String reflowedFraction(
            List<Token> tokens, int numeratorEnd, int denominatorStart) {
        if (tokens == null || numeratorEnd <= 0 || denominatorStart <= numeratorEnd) return "";
        var upper = new ArrayList<Token>(2);
        var lower = new ArrayList<Token>(2);
        boolean upperPunctuation = false, lowerPunctuation = false;
        for (var token : tokens) {
            if (token == null
                    || token.text() == null
                    || token.right() <= token.left()
                    || token.bottom() <= token.top()) continue;
            String text = token.text().trim();
            float center = token.left() * .5f + token.right() * .5f;
            if (PUNCTUATION_TOKEN.matcher(text).matches()) {
                upperPunctuation |= center < numeratorEnd;
                lowerPunctuation |= center > denominatorStart;
                continue;
            }
            // OCR may attach the drawn separator to the denominator, e.g. '/8'.
            if (center > denominatorStart && ATTACHED_DENOMINATOR.matcher(text).matches())
                text = text.substring(1);
            if (!DIGITS.matcher(text).matches()) return "";
            if (center < numeratorEnd) upper.add(token);
            else if (center > denominatorStart)
                lower.add(text.equals(token.text()) ? token
                        : new Token(text, token.left(), token.top(), token.right(), token.bottom()));
            else return "";
            if (upper.size() > 2 || lower.size() > 2) return "";
        }
        if (upper.isEmpty() || lower.isEmpty()) return "";
        if (upperPunctuation && upper.size() > 1 || lowerPunctuation && lower.size() > 1) return "";
        for (var a : upper)
            for (var b : lower) {
                int overlap = Math.min(a.bottom(), b.bottom()) - Math.max(a.top(), b.top());
                if (overlap < Math.min(a.bottom() - a.top(), b.bottom() - b.top()) * .65f) return "";
            }
        return singleReading(List.of(slotValue(upper) + "/" + slotValue(lower)));
    }

    /** One scale may be corroborated by another staff, but must still be a valid meter. */
    public static String singleReading(List<String> readings) {
        if (readings == null || readings.size() != 1 || readings.get(0) == null) return "";
        var valid = new HashSet<String>();
        addFraction(valid, readings.get(0));
        return valid.size() == 1 ? valid.iterator().next() : "";
    }

    /** Require two agreeing renderings and reject any competing valid reading. */
    public static String consensus(List<String> readings) {
        String result = "";
        int votes = 0;
        for (String reading : readings) {
            if (reading == null || reading.isBlank()) continue;
            var valid = new HashSet<String>();
            addFraction(valid, reading);
            if (valid.size() != 1) continue;
            String meter = valid.iterator().next();
            if (!result.isEmpty() && !result.equals(meter)) return "";
            result = meter;
            votes++;
        }
        return votes >= 2 ? result : "";
    }

    /** Three matching renderings are decisive; remaining scale variants cannot improve confidence. */
    public static String decisiveConsensus(List<String> readings) {
        String result = "";
        int votes = 0;
        for (String reading : readings) {
            if (reading == null || reading.isBlank()) continue;
            var valid = new HashSet<String>();
            addFraction(valid, reading);
            if (valid.size() != 1) continue;
            String meter = valid.iterator().next();
            if (!result.isEmpty() && !result.equals(meter)) return "";
            result = meter;
            votes++;
        }
        return votes >= 3 ? result : "";
    }
}
