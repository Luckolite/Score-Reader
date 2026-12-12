# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Exact source-note ownership for printed natural-harmonic notation."""
from . import _printed_note_marks

PREFIX = 'natural-harmonic-note-v1:'
SOURCE = 'printed-natural-harmonic'

MARK = _printed_note_marks.PrintedNoteMark('NATURAL_HARMONIC', PREFIX, SOURCE)
target = MARK.target
owner_index = MARK.owner_index


def retained(page):
    return _printed_note_marks.retained(page, MARK)
