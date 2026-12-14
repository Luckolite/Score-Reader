// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/** Find likely boundaries in a run for which OCR supplied no spaces. */
final class PrintedLyricsSeams {
    private PrintedLyricsSeams() {}

    static int[] divide(
            String text, float[] edges, List<PrintedLyrics.Anchor> notes, Predicate<String> known) {
        String lower = text.toLowerCase(Locale.ROOT);
        int n = notes.size(), len = text.length();
        if (lower.length() != len) return null;
        int[][] from = new int[n + 1][len + 1];
        double[] previous = new double[len + 1], next = new double[len + 1];
        Arrays.fill(previous, Double.POSITIVE_INFINITY);
        previous[0] = 0;
        for (int i = 1; i <= n; i++) {
            var note = notes.get(i - 1);
            float gap = note.spacing(), x = note.x();
            // A verse may leave some heads unvoiced, particularly ties in another verse.
            for (int j = 0; j <= len; j++) {
                next[j] = previous[j] + (note.tied() ? 1.3 : 3.6);
                from[i][j] = j;
            }
            for (int start = 0; start < len; start++) {
                if (!Double.isFinite(previous[start]) || edges[start] > x + gap * .7f) continue;
                for (int end = start + 1; end <= len; end++) {
                    if (edges[end] < x - gap * .7f) continue;
                    double offset = (.5 * (edges[start] + edges[end]) - x) / gap;
                    if (offset > 2.4) break;
                    if (offset < -2.4) continue;
                    String part = lower.substring(start, end);
                    // Dictionaries often include all alphabet letters as acronyms.
                    if (part.length() == 1 && !part.equals("a") && !part.equals("i")) continue;
                    if (!hasVowel(part) || part.indexOf('\'') != part.lastIndexOf('\'')) continue;
                    boolean found =
                            known.test(part)
                                    || part.startsWith("'") && known.test(part.substring(1));
                    double score = previous[start] + offset * offset + (found ? 0 : 2.7);
                    if (part.endsWith("'") && !part.endsWith("in'")) score += 1;
                    if (score < next[end]) {
                        next[end] = score;
                        from[i][end] = start;
                    }
                }
            }
            double[] temp = previous;
            previous = next;
            next = temp;
        }
        if (!Double.isFinite(previous[len])) return null;
        int[] boundaries = new int[n + 1];
        boundaries[n] = len;
        for (int i = n; i > 0; i--) boundaries[i - 1] = from[i][boundaries[i]];
        return boundaries;
    }

    private static boolean hasVowel(String word) {
        for (int i = 0; i < word.length(); i++)
            if ("aeiouy".indexOf(word.charAt(i)) >= 0) return true;
        return false;
    }
}
