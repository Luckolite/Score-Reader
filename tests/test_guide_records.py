# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Shared field ordering and row validation without a distribution-specific policy."""
import io
import struct
import unittest

from sheet_music_recognition import guide_records, guide_writer


class GuideRecordsTest(unittest.TestCase):
    def test_binary_change_order_and_courtesy_boundary(self):
        score = dict(keyChanges=[dict(measureIndex=1, fifths=-2)],
                     tempoChanges=[dict(measureIndex=0, positionInMeasure=.5, bpm=80, beatUnit=1)],
                     meterChanges=[dict(measureIndex=1, numerator=3, denominator=4)])
        with self.assertRaises(ValueError):
            guide_records.write_changes(io.BytesIO(), score, 1, 286)
        out = io.BytesIO()
        guide_records.write_changes(out, score, 1, 287)
        self.assertEqual(out.getvalue(), struct.pack(">iiiiifddiiii", 1, 1, -2, 1, 0, .5, 80, 1, 1, 1, 3, 4))
        self.assertIs(guide_writer._change_records, guide_records.write_changes)

    def test_invalid_rows(self):
        for rows in ([{}], [None], [{"x": float("nan")}], [{"x": 1}] * 2):
            with self.subTest(rows=rows), self.assertRaises(ValueError):
                guide_records.write_rows(io.BytesIO(), rows, (("x", "f"),), 1)

    def test_multi_field_rows_validate_before_writing_each_record(self):
        fields = (("x", "i"), ("y", "f"), ("visible", "?"))
        valid = dict(y=.25, visible=False, x=7)
        for invalid, error in (
            (dict(x=3, visible=True), "Missing guide field: y"),
            (dict(x=3, y=float("inf"), visible=True), "Non-finite guide value"),
            (dict(x=3, y=.5, visible=float("nan")), "Non-finite guide value"),
        ):
            stream = io.BytesIO()
            with self.subTest(row=invalid), self.assertRaisesRegex(ValueError, error):
                guide_records.write_rows(stream, [valid, invalid], fields, 2)
            self.assertEqual(stream.getvalue(), struct.pack(">iif?", 2, 7, .25, False))

    def test_fields_are_in_wire_order_at_each_revision(self):
        previous = guide_records.note_fields(260)
        for version, names in (
            (262, ["boundaryTies"]), (276, ["tupletNormalNotes"]), (281, ["stemDirection"]),
            (282, ["kind"]), (293, ["visualSize"]), (300, ["harmonicSemitones"]),
            (301, ["touchStep", "touchY", "touchAccidental"]),
        ):
            self.assertEqual(guide_records.note_fields(version - 1), previous)
            fields = guide_records.note_fields(version)
            self.assertEqual(previous, fields[:len(previous)])
            self.assertEqual(names, [name for name, _ in fields[len(previous):]])
            previous = fields

    def test_encoder_rejects_unsupported_versions_and_stray_tail_writers(self):
        score = dict(measures=[], notes=[], firstMeasureNumber=0, keyChanges=[], tempoChanges=[],
                     meterChanges=[], rests=[], techniqueChanges=[], dynamicChanges=[])
        policy = guide_writer.policy
        for v in (min(policy.SUPPORTED_GUIDE_VERSIONS) - 1, max(policy.SUPPORTED_GUIDE_VERSIONS) + 1):
            with self.subTest(version=v), self.assertRaisesRegex(ValueError, "Unsupported guide"):
                guide_writer.encode_for(score, v, policy=policy)
        with self.assertRaisesRegex(ValueError, "layout writer"):
            guide_writer.encode_for(score, policy.GUIDE_VERSION, policy=policy,
                                    write_tail=lambda *args: self.fail("stray layout was called"))

    def test_negotiated_guide_uses_the_supplied_policy_without_altering_defaults(self):
        from types import SimpleNamespace

        score = dict(measures=[dict(left=0, right=1, top=0, bottom=1, cadenceQuarterBeats=3)],
                     notes=[], firstMeasureNumber=1, keyChanges=[], tempoChanges=[],
                     meterChanges=[], rests=[], techniqueChanges=[], dynamicChanges=[])
        default = guide_writer.encode(score, 302)
        rules = vars(guide_writer.policy) | {"LIMITED_CADENCE_VERSIONS": (302, 303)}
        with self.assertRaisesRegex(ValueError, "guide304"):
            guide_writer.encode_for(score, 302, policy=SimpleNamespace(**rules))
        self.assertEqual(default, guide_writer.encode(score, 302))
