# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Positioned native PDF text for annotations that the decoder checks against the page."""
import ctypes
import re
from contextlib import closing, nullcontext
from functools import lru_cache

from ._pdf_grammar import RHYTHM, SPACE_GAP, WORD_GAP, pattern

_TOKEN = pattern("TAB")
_DIRECTION_TOKENS = pattern("DIRECTION")
_CHORD = pattern("CHORD")
_HEADING = pattern("HEADING")
_STAFF = pattern("STAFF")
_LINE = pattern("LINE")

_TUNING_HEADER = re.compile(r"^[^\S\r\n]*tuning\b[^\r\n]+", re.IGNORECASE | re.MULTILINE)
_FONT_SUBSET_PREFIX = re.compile(rb"^[A-Z]{6}\+")


def _tuning_header(text):
    return "\n".join(match.group().strip() for match in _TUNING_HEADER.finditer(text))


def tuning_header(page):
    textpage = page.get_textpage()
    try:
        return _tuning_header(textpage.get_text_range())
    finally:
        textpage.close()

def tuning_words(header):
    """Document tuning is metadata, independent of transformed page coordinates."""
    return [dict(text=header, left=.01, top=.001, right=.9, bottom=.009)] if header else []


def _navigation_words(textpage, text, width, height):
    # MuseJazz's legacy code points are unrelated to the same slots in SMuFL.
    # An old MuseScore export can carry them in a substituted Segoe UI Symbol font.
    markers = {"\ue177": "𝄋", "\ue178": "𝄌"}
    if not any(char in text for char in markers):
        return []
    from pypdfium2 import raw

    def font_name(index):
        buffer = ctypes.create_string_buffer(128)
        raw.FPDFText_GetFontInfo(textpage.raw, index, buffer, len(buffer), None)
        return _FONT_SUBSET_PREFIX.sub(b"", buffer.value).replace(b" ", b"")

    def positions(char):
        search = textpage.search(char)
        try:
            while (match := search.get_next()) is not None:
                yield match[0]
        finally:
            search.close()

    # Require the legacy engraving font before trusting a substituted text font.
    legacy = None
    words = []
    for char, symbol in markers.items():
        if char not in text:
            continue
        for index in positions(char):
            font = font_name(index)
            if font == b"SegoeUISymbol" and legacy is None:
                legacy = any(font_name(i) == b"MScore" for i in positions("\ue050"))
            if font != b"MuseJazz" and not (font == b"SegoeUISymbol" and legacy):
                continue
            left, bottom, right, top = textpage.get_charbox(index)
            if 0 <= left < right <= width and 0 <= bottom < top <= height:
                words.append(dict(text=symbol, left=left / width, top=1 - top / height,
                                  right=right / width, bottom=1 - bottom / height))
    return words


def _borrow_text(page, existing):
    return closing(page.get_textpage()) if existing is None else nullcontext(existing)


def page_words(page, header):
    """Parse the PDF text layer once. Direction indices still use raw glyph order."""
    with closing(page.get_textpage()) as textpage:
        text = textpage.get_text_range()
        if header is None:
            header = _tuning_header(text)
        indexed = _indexed_text(textpage)
        tabs = tab_words(page, header, _textpage=textpage, _text=text, _indexed=indexed)
        directions = direction_words(page, _textpage=textpage, _indexed=indexed)
        return tabs, directions, header


def _indexed_text(textpage):
    # Search offsets refer to the original glyphs, even for substituted or missing Unicode.
    from pypdfium2 import raw
    count = textpage.count_chars()
    if not count:
        return ""
    # Use the explicit character range, not get_text_bounded(), whose reading order
    # can differ. A shortened or substituted stream cannot safely index glyph boxes.
    text = textpage.get_text_range(index=0, count=count)
    if (len(text) == count and "\ufffd" not in text and "\x00" not in text
            and max(text, default="") <= "\uffff"):
        return text
    return "".join(chr(value) if 0 < value <= 0x10ffff else "\ufffd"
                   for value in (raw.FPDFText_GetUnicode(textpage.raw, i) for i in range(count)))


def _direction_spans(text):
    for match in _DIRECTION_TOKENS.finditer(text):
        for group in range(1, len(match.groups()) + 1):
            start, end = match.span(group)
            if start < 0:
                continue
            step = 2 if group == 1 else end - start
            for at in range(start, end, step):
                yield at, at + step, "mark"
    for match in _CHORD.finditer(text):
        yield match.start(), match.end(), "chord"
    for match in _LINE.finditer(text):
        line = match[1]
        if "=" in line and _HEADING.fullmatch(line):
            yield match.start(1), match.end(1), "heading"
        if 3 <= len(line) <= 32 and line[0].isalpha() and _STAFF.fullmatch(line):
            yield match.start(1), match.end(1), "staff"


def direction_words(page, *, _textpage=None, _indexed=None):
    """Preserve case for chord and tempo labels. Never infer a tempo from text alone."""
    with _borrow_text(page, _textpage) as textpage:
        width, height = page.get_width(), page.get_height()
        text = _indexed_text(textpage) if _indexed is None else _indexed
        result = []
        for start, end, kind in _direction_spans(text):
            shown = text[start:end]
            boxes = [textpage.get_charbox(i) for i in range(start, end) if not text[i].isspace()]
            left, bottom = min(b[0] for b in boxes), min(b[1] for b in boxes)
            right, top = max(b[2] for b in boxes), max(b[3] for b in boxes)
            if not 0 <= left < right <= width or not 0 <= bottom < top <= height:
                continue
            if kind == "staff" and right > .28 * width:
                continue
            letters = [box for char, box in zip((c for c in shown if not c.isspace()), boxes) if char.isalpha()]
            if not letters:
                continue
            min_height = min(b[3] - b[1] for b in letters)
            centers = [(b[1] + b[3]) / 2 for b in letters]
            if min_height <= 0 or max(centers) - min(centers) > min_height:
                continue
            if kind == "mark":
                if right - left > 6 * (top - bottom):
                    continue
                shown = shown.lower()
            elif kind == "chord" and shown.endswith("‹"):
                shown = shown[0] + "m"
            result.append(dict(text=shown, left=left / width, top=1 - top / height,
                               right=right / width, bottom=1 - bottom / height))
        result.sort(key=lambda item: (item["top"], item["left"]))
        return _supported_labels(result)


def _supported_labels(words):
    # Single chord roots also label rehearsal sections. In particular a capital
    # F must not be sent to a case-insensitive forte reader without a chord row.
    roots = [w for w in words if _CHORD.fullmatch(w["text"])]
    def supported(word):
        if len(word["text"]) != 1 or word["text"] not in "ABCDEFG":
            return True
        return any((other["right"] <= word["left"] or other["left"] >= word["right"])
                   and other["bottom"] > word["top"] and other["top"] < word["bottom"]
                   for other in roots)
    return [w for w in words if supported(w)]


def prefer_direction_words(optical, literal):
    """Prefer positioned directions while retaining OCR evidence for rest ownership."""
    rest_captions = {"jeté", "jete", "slap", "pizz"}
    def same_ink(exact, other):
        if exact["text"].rstrip(".").casefold() != other["text"].rstrip(".").casefold():
            return False
        width = exact["right"] - exact["left"]
        height = exact["bottom"] - exact["top"]
        return (min(exact["right"], other["right"]) - max(exact["left"], other["left"]) >= width * .25
                and min(exact["bottom"], other["bottom"]) - max(exact["top"], other["top"]) >= height * .25
                and abs(exact["left"] - other["left"]) <= width * .85
                and abs(exact["bottom"] - other["bottom"]) <= height)

    if not literal:
        return optical
    replaceable = [word for word in literal if word["text"].rstrip(".") not in rest_captions]
    return literal + [word for word in optical if not any(same_ink(exact, word) for exact in replaceable)]


def _rhythm_words(text, get_box, width, height):
    """PDF search is case insensitive and may split a dotted duration into many objects."""
    from bisect import bisect_left
    from unicodedata import category

    @lru_cache(maxsize=4096)
    def box(i):
        x, y, r, t = get_box(i)
        if 0 <= x < r <= width and 0 <= y < t <= height:
            return x, y, r, t

    def boundary(i, step, base):
        gap = WORD_GAP
        while 0 <= i < len(text):
            char = text[i]
            if char.isspace():
                gap = SPACE_GAP
            if char == "." and box(i) is None:
                return False
            if char != "." and not char.isspace():
                if not char.isalnum() and not category(char).startswith("M"):
                    return True
                other = box(i)
                if other is None:
                    return False
                x, y, r, t = other
                h = base[3] - base[1]
                return (max(y - base[3], base[1] - t) >= min(h, t - y) * .5
                        or max(x - base[2], base[0] - r) >= max(h, t - y) * gap)
            i += step
        return True

    dots = sorted(box(i) for i, c in enumerate(text) if c == "." and box(i))
    for i, char in enumerate(text):
        if char not in RHYTHM:
            continue
        base = box(i)
        if not base or not boundary(i - 1, -1, base) or not boundary(i + 1, 1, base):
            continue
        left, bottom, right, top = base
        count = 0
        for index in range(bisect_left(dots, (right,)), len(dots)):
            x, y, r, t = dots[index]
            if x - right > base[3] - base[1]:
                break
            if not base[1] <= (y + t) / 2 <= base[3]:
                continue
            count += 1
            if x < right or count > 2:
                count = 3
                break
            bottom, top, right = min(bottom, y), max(top, t), r
        if count <= 2:
            yield dict(text=char + "." * count, left=left / width, top=1 - top / height,
                       right=right / width, bottom=1 - bottom / height)


def tab_words(page, header="", *, _textpage=None, _text=None, _indexed=None):
    """Extract native annotations. A None header reads tuning from this page."""
    words = []
    with _borrow_text(page, _textpage) as textpage:
        width, height = page.get_width(), page.get_height()
        text = textpage.get_text_range() if _text is None else _text
        if header is None:
            header = _tuning_header(text)
        words.extend(_navigation_words(textpage, text, width, height))
        tokens = {v for v in _TOKEN.findall(text) if v.rstrip(".") not in RHYTHM}
        tokens.update(c for c in text if c in "0123456789")
        if any(letter in text for letter in RHYTHM):
            indexed = _indexed_text(textpage) if _indexed is None else _indexed
            words.extend(_rhythm_words(indexed, textpage.get_charbox, width, height))
        if not tokens:
            return words + tuning_words(header)
        # Compound tokens and individual digits can refer to the same PDF character.
        charbox = lru_cache(maxsize=4096)(textpage.get_charbox)
        for token in sorted(tokens, key=lambda t: (-len(t), t)):
            compound_number = len(token) > 1 and token.isdigit()
            search = textpage.search(token)
            try:
                while (match := search.get_next()) is not None:
                    index, count = match
                    if count == 1:
                        left, bottom, right, top = charbox(index)
                    else:
                        boxes = [charbox(i) for i in range(index, index + count)]
                        if compound_number:
                            # Keep separate fret digits when PDF search joins different strings.
                            visible = [b for b in boxes if b[2] > b[0] and b[3] > b[1]]
                            centers = [(b[1] + b[3]) / 2 for b in visible]
                            if centers and max(centers) - min(centers) > max(b[3] - b[1] for b in visible):
                                continue
                        left = min(b[0] for b in boxes)
                        bottom = min(b[1] for b in boxes)
                        right = max(b[2] for b in boxes)
                        top = max(b[3] for b in boxes)
                    left, right = left / width, right / width
                    top, bottom = 1 - top / height, 1 - bottom / height
                    if 0 <= left < right <= 1 and 0 <= top < bottom <= 1:
                        words.append(dict(text=token, left=left, top=top, right=right, bottom=bottom))
            finally:
                search.close()
    words.extend(tuning_words(header))
    return words
