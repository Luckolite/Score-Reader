// Copyright 2027 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Candidate offsets refer to the original PDF text, before any label normalization. */
public final class PdfTextSource {
    private PdfTextSource() {}

    // BEGIN generated patterns (scripts/generate_pdf_grammar.py)
    public static final String RHYTHM = "QESWHT";
    public static final float WORD_GAP = 0.5f;
    public static final float SPACE_GAP = 0.25f;
    static final Pattern TAB =
            Pattern.compile("-(?:[12]|(?iu:full))|(?iu:full|whammy|w/bar|bar|upstroke|downstroke|strum up|strum down)|-?(?:1 1/2|1/4|1/2|3/4|1\\u00bd|[\\u00bc\\u00bd\\u00be])|[\\uE846\\uE847]|<[0-9]{1,2}>|\\([0-9]{1,2}\\)|(?<![0-9])[0-9]{1,2}[bB][0-9]{1,2}(?:[rR][0-9]{1,2})?~*|(?<![0-9])(?:[0-9]{1,2}|[xX])(?:[/\\\\hHpP][0-9]{1,2})+~*|(?<![0-9])[0-9]{1,3}(?![0-9])~*|(?<![\\p{L}\\p{N}\\p{M}])[QESWHT](?:\\.{1,2})?(?![\\p{L}\\p{N}\\p{M}]|\\.)|[xXP=]|[𝅝𝅗𝅥𝅘𝅥𝅘𝅥𝅮𝅘𝅥𝅯𝅘𝅥𝅰𝄻𝄼𝄽𝄾𝄿𝅀♩♪\\uE4E3-\\uE4E8](?:\\.{1,2})?|[\\uE1E7\\uE241\\uE243\\uE245\\uE4A2\\uEAB2\\uE080-\\uE089\\uECA3-\\uECA8\\uECB7]");
    static final Pattern DIRECTION =
            Pattern.compile("(?<![\\p{L}\\p{N}\\p{M}])(?:((?:(?iu:mp|mf)){1,4})((?iu:jet[eéÉ]|slap|port\\.|solo|tutti|pizz(?:icato)?\\.?|arco))?|(?:(?:ppp|pp|p|fff|ff|f))?((?iu:jet[eéÉ]|slap|port\\.|solo|tutti|pizz(?:icato)?\\.?|arco))|((?:ppp|pp|p|fff|ff|f)))(?![\\p{L}\\p{N}\\p{M}])");
    static final Pattern CHORD =
            Pattern.compile("(?<!(?:[\\p{L}\\p{N}\\p{M}]|[#♯♭/‹]))[A-G](?:‹|[#b♯♭]?(?:maj7|M7|m7|dim7|m7b5|sus2|sus4|add9|maj|min|dim|aug|sus|m|7|6|9|11|13)?(?:/[A-G][#b♯♭]?)?)(?!(?:[\\p{L}\\p{N}\\p{M}]|[#♯♭/‹]))");
    static final Pattern HEADING =
            Pattern.compile("[\\p{L}\\p{M}](?:[\\p{L}\\p{M}]|[ ,.'’–—-]){1,79}?\\s+[♩♪♫♬•●Jq√][.·]{0,2}\\s*=\\s*[0-9]{2,3}");
    static final Pattern STAFF =
            Pattern.compile("(?iu:(?:Solo )?(?:Violin|Viola|Violoncello|Cello|Double Bass|Bass|Flute|Piccolo|Clarinet|Oboe|Bassoon|Horn|Trumpet|Trombone|Tuba|Harp|Piano|Organ|Guitar|Percussion|Timpani|Voice|Soprano|Alto|Tenor|Baritone)(?: [1-9]| I{1,3})?(?: */ *(?:Solo )?(?:Violin|Viola|Violoncello|Cello|Double Bass|Bass|Flute|Piccolo|Clarinet|Oboe|Bassoon|Horn|Trumpet|Trombone|Tuba|Harp|Piano|Organ|Guitar|Percussion|Timpani|Voice|Soprano|Alto|Tenor|Baritone)(?: [1-9]| I{1,3})?)? */?)");
    static final Pattern LINE =
            Pattern.compile("(?m)^[^\\S\\r\\n]*(\\S(?:[^\\r\\n]*\\S)?)[^\\S\\r\\n]*\\r?$");
    // END generated patterns

    public record Candidates(Map<String, Set<Integer>> directions, Map<String, Set<Integer>> staff) {}

    public static Candidates candidates(String text) {
        var directions = new HashMap<String, Set<Integer>>();
        var staff = new HashMap<String, Set<Integer>>();
        var marks = DIRECTION.matcher(text);
        while (marks.find()) {
            for (int group = 1; group <= marks.groupCount(); group++) {
                int start = marks.start(group);
                if (start < 0) continue;
                int end = marks.end(group);
                int step = group == 1 ? 2 : end - start;
                for (int at = start; at < end; at += step)
                    register(directions, text.substring(at, at + step), at);
            }
        }
        var chords = CHORD.matcher(text);
        while (chords.find()) register(directions, chords.group(), chords.start());
        var lines = LINE.matcher(text);
        while (lines.find()) {
            String line = lines.group(1);
            if (HEADING.matcher(line).matches()) register(directions, line, lines.start(1));
            if (line.length() <= 32 && STAFF.matcher(line).matches())
                register(staff, line, lines.start(1));
        }
        return new Candidates(directions, staff);
    }

    private static void register(Map<String, Set<Integer>> found, String text, int start) {
        found.computeIfAbsent(text, ignored -> new HashSet<>()).add(start);
    }

    public static boolean isChord(String text) {
        return CHORD.matcher(text).matches();
    }

    public static String label(String text) {
        // Some music fonts encode the minor suffix as a left angle quote.
        return text.length() == 2 && text.charAt(0) >= 'A' && text.charAt(0) <= 'G'
                        && text.charAt(1) == '‹'
                ? text.charAt(0) + "m"
                : text;
    }
}
