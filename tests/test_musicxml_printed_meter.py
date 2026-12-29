# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest import TestCase
from xml.etree import ElementTree

from sheet_music_recognition.clock_context import unavailable
from sheet_music_recognition.musicxml import write_musicxml


class PrintedMeterMusicXmlTest(TestCase):
    def test_repeated_meter_requires_an_unambiguous_bounded_reading(self):
        digest = "a" * 64
        bars = [dict(left=.1 + i*.2, top=.1, right=.3 + i*.2, bottom=.2) for i in range(3)]
        changes = [dict(measureIndex=bar, numerator=2, denominator=4) for bar in (0, 2)]
        context = unavailable(0, 3, 0)
        context["origin"].update(width=160, height=120, rasterSha256=digest, labelsSha256=digest)
        witness = dict(ordinal=0, measure=2, text="2/4", numerator=2, denominator=4,
                       bounds=dict(left=90, top=12, right=100, bottom=34), firstLine=13,
                       gap=5, votes=1, sampledMembers=30, sampledSha256=digest,
                       route="READER_BOUNDED", originalProducerAccepted=True, status="OBSERVATION")
        score = dict(measures=bars, meterChanges=changes, clockContextSource=context)
        page = dict(score=score, measureBeats=[2, 2, 2], events=[
            dict(startBeat=i*2, durationBeats=2, midi=60+i) for i in range(3)])
        cases = [
            ([witness], [0, 2]),
            ([], [0]),
            ([dict(witness, status="CONTRARY")], [0]),
            ([witness, dict(witness, ordinal=1, text="3/4", numerator=3)], [0]),
        ]
        with TemporaryDirectory() as scratch:
            for rows, expected in cases:
                with self.subTest(rows=rows):
                    context["meters"] = rows
                    path = Path(scratch) / "meter.musicxml"
                    write_musicxml(dict(pages=[page]), path)
                    measures = ElementTree.parse(path).findall("part/measure")
                    self.assertEqual(3, len(measures))
                    self.assertEqual(expected, [i for i, bar in enumerate(measures)
                                                if bar.find("attributes/time") is not None])
