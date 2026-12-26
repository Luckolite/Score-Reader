# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""System joins cannot discard printed repeat sides."""
import unittest
from test_musicxml_detail import export, page, printed


def sample():
    result = page({}, beats=(2, 2), regions=(.1, .4))
    result['printedMeasureContinuations'] = [1]
    return result


class RepeatContinuationTest(unittest.TestCase):
    def test_printed_boundary_requires_review_before_joining(self):
        for side in (4, 5):
            value = sample()
            value['score']['playbackDirections'] = [printed(side, 1)]
            with self.assertRaisesRegex(ValueError, 'continuation'):
                export(value)

    def test_unresolved_printed_boundary_still_owns_its_position(self):
        for side in ('start', 'end'):
            value = sample()
            owner = 'unresolved-printed-repeat:0:1:' + side
            value['score']['expressiveEvents'] = [dict(
                eventId=owner, kind='UNRESOLVED_DIRECTION', scope='UNRESOLVED',
                start=dict(measureIndex=1, quarterBeatOffset=0),
                evidence=[dict(sourceId=f'printed-repeat-{side}:v1:{owner}')])]
            with self.assertRaisesRegex(ValueError, 'continuation'):
                export(value)

    def test_outer_sides_survive_without_inventing_an_inner_repeat(self):
        value = sample()
        unsupported = printed(4, 1)
        unsupported['details']['evidence'] = []
        value['score']['playbackDirections'] = [printed(4, 0), unsupported, printed(5, 2)]
        bars = export(value).findall('part/measure')
        self.assertEqual(1, len(bars))
        self.assertEqual(['forward', 'backward'], [e.get('direction') for e in bars[0].iter('repeat')])
