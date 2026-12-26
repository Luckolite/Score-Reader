# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import unittest

from sheet_music_recognition.audio import _pcm_blocks, SAMPLE_RATE


def render(initial, later=None, *, held=False, change_before_release=False):
    release = SAMPLE_RATE // 2
    end = release + (1000 if held else 0)
    events = [(0, bytes((224, initial % 128, initial // 128))), (0, bytes((144, 69, 80)))]
    if held:
        events.append((100, bytes((176, 64, 127))))
    events.append((release, bytes((128, 69, 0))))
    if held:
        events.append((end, bytes((176, 64, 0))))
    if later is not None:
        events.append((release // 2 if change_before_release else end,
                       bytes((224, later % 128, later // 128))))
    return b''.join(_pcm_blocks(sorted(events, key=lambda row: row[0]), end))


class AudioReleasePitchTest(unittest.TestCase):
    def test_released_voice_keeps_its_pitch_after_bend_reset_or_channel_reuse(self):
        for initial, later in ((8192, 12288), (12288, 8192)):
            for held in (False, True):
                with self.subTest(initial=initial, later=later, held=held):
                    self.assertTrue(render(initial, held=held) == render(initial, later, held=held))

    def test_a_live_note_still_follows_the_bend(self):
        self.assertFalse(render(8192) == render(8192, 12288, change_before_release=True))
