# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Exact source-note ownership for printed fall-off notation."""
from . import _printed_note_marks

PREFIX = 'fall-off-note-v1:'
SOURCE = 'printed-fall-off'
CURVED = 'falloff-v1:curved'

MARK = _printed_note_marks.PrintedNoteMark('FALL_OFF', PREFIX, SOURCE, qualifier=CURVED, strength='UNSPECIFIED')
target = MARK.target
owner_index = MARK.owner_index


def retained(page):
    return _printed_note_marks.retained(page, MARK)
