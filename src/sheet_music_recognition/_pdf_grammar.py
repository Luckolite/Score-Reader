# Copyright 2027 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Native PDF candidates. Regenerate the Java patterns with scripts/generate_pdf_grammar.py.

Only the candidate language belongs here. The PDF adapters verify physical bounds,
and a match never assigns a rate, a voice or a staff by itself.
"""
import re

RHYTHM = "QESWHT"
# Distances are fractions of the taller glyph. Even a literal space needs a gap:
# a PDF extractor can insert spaces between adjacent characters of a word.
WORD_GAP = 0.5
SPACE_GAP = 0.25
TAB = (
    r"-(?:[12]|(?i:full))|(?i:full|whammy|w/bar|bar|upstroke|downstroke|strum up|strum down)"
    r"|-?(?:1 1/2|1/4|1/2|3/4|1\u00bd|[\u00bc\u00bd\u00be])|[\uE846\uE847]"
    r"|<[0-9]{1,2}>|\([0-9]{1,2}\)"
    r"|(?<![0-9])[0-9]{1,2}[bB][0-9]{1,2}(?:[rR][0-9]{1,2})?~*"
    r"|(?<![0-9])(?:[0-9]{1,2}|[xX])(?:[/\\hHpP][0-9]{1,2})+~*"
    r"|(?<![0-9])[0-9]{1,3}(?![0-9])~*"
    rf"|(?<!@WORD@)[{RHYTHM}](?:\.{{1,2}})?(?!@WORD@|\.)"
    r"|[xXP=]|[𝅝𝅗𝅥𝅘𝅥𝅘𝅥𝅮𝅘𝅥𝅯𝅘𝅥𝅰𝄻𝄼𝄽𝄾𝄿𝅀♩♪\uE4E3-\uE4E8](?:\.{1,2})?"
    r"|[\uE1E7\uE241\uE243\uE245\uE4A2\uEAB2\uE080-\uE089\uECA3-\uECA8\uECB7]"
)
# Capture spans separately when PDF generators concatenate adjacent marks.
_CAPTION = r"(?i:jet[eéÉ]|slap|port\.|solo|tutti|pizz(?:icato)?\.?|arco)"
_DYNAMIC = r"(?:ppp|pp|p|fff|ff|f)"
DIRECTION = (
    r"(?<!@WORD@)(?:((?:(?i:mp|mf)){1,4})(" + _CAPTION + r")?"
    r"|(?:" + _DYNAMIC + r")?(" + _CAPTION + r")|(" + _DYNAMIC + r"))(?!@WORD@)"
)
_EDGE = r"(?:@WORD@|[#♯♭/‹])"
CHORD = (
    rf"(?<!{_EDGE})[A-G](?:‹|[#b♯♭]?(?:maj7|M7|m7|dim7|m7b5|sus2|sus4|add9|maj|min|dim|aug|sus|m|7|6|9|11|13)?"
    rf"(?:/[A-G][#b♯♭]?)?)(?!{_EDGE})"
)
HEADING = (r"@LETTER@(?:@LETTER@|[ ,.'’–—-]){1,79}?\s+[♩♪♫♬•●Jq√][.·]{0,2}\s*=\s*[0-9]{2,3}")
_INSTRUMENT = (
    r"(?:Solo )?(?:Violin|Viola|Violoncello|Cello|Double Bass|Bass|Flute|Piccolo|Clarinet|Oboe|Bassoon"
    r"|Horn|Trumpet|Trombone|Tuba|Harp|Piano|Organ|Guitar|Percussion|Timpani|Voice|Soprano|Alto|Tenor|Baritone)"
    r"(?: [1-9]| I{1,3})?"
)
STAFF = rf"(?i:{_INSTRUMENT}(?: */ *{_INSTRUMENT})? */?)"
LINE = r"(?m)^[^\S\r\n]*(\S(?:[^\r\n]*\S)?)[^\S\r\n]*\r?$"
PATTERNS = dict(TAB=TAB, DIRECTION=DIRECTION, CHORD=CHORD, HEADING=HEADING, STAFF=STAFF, LINE=LINE)


def pattern(name):
    # Python's Unicode word class includes underscore, but not combining accents.
    return re.compile(PATTERNS[name].replace("@WORD@", r"(?:[^\W_]|[\u0300-\u036f])")
                      .replace("@LETTER@", r"(?:[^\W\d_]|[\u0300-\u036f])"))
