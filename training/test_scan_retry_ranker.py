# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""CPU-only controls for synthetic retry ranking. No production or held-out pixels."""
import unittest
from unittest.mock import patch

import numpy as np
import scan_retry_ranker as trial


class RetryRankerTest(unittest.TestCase):
    def test_seed_ranges_do_not_overlap(self):
        visited = set()
        for start, length in trial.PARTITIONS.values():
            seeds = set(range(start, start + length))
            self.assertFalse(visited & seeds)
            visited.update(seeds)

    def test_deterministic_pair_and_interior_truth(self):
        for seed in range(64):
            page, view, boxes, kind = trial.render(seed)
            repeat = trial.render(seed)
            self.assertTrue(np.array_equal(view, repeat[1]))
            self.assertEqual(boxes, repeat[2])
            self.assertEqual(kind == 'clean', np.array_equal(page, view))
            for x, y, right, bottom in boxes:
                self.assertTrue(0 < x < right < trial.SIZE)
                self.assertTrue(0 < y < bottom < trial.SIZE)

    def test_duplicate_pixels_abort_before_inference(self):
        with patch.dict(trial.PARTITIONS, {'tiny': (16, 1)}):
            seen = set()
            def blanks(*images):
                return [np.zeros_like(im) for im in images]
            rows = trial.collect('tiny', blanks, seen)
            self.assertEqual(0, rows[0]['gain'])
            self.assertTrue(np.isfinite(rows[0]['x']).all())
            with self.assertRaisesRegex(ValueError, 'Reused pixels'):
                trial.collect('tiny', self.fail, seen)

    def test_ranker_uses_first_view_and_counts_harm(self):
        def example(x, gain):
            return dict(x=[x] * len(trial.FEATURES), kind='blur', gain=gain,
                        counts=[dict(tp=1, fp=1, fn=0), dict(tp=1, fp=1-gain, fn=0)])
        train = [example(i, int(i >= 2)) for i in range(4)]
        model = trial.fit(train)
        holdout = [example(3, -1), example(1, 0), example(2, 0), example(0, 1)]
        result = trial.evaluate(holdout, model)
        self.assertEqual(1, result['learned']['selected'])
        self.assertEqual(1, result['learned']['harmed'])
        self.assertEqual(5, result['learned']['errors'])
        self.assertEqual(3, result['sharpness']['errors'])
        self.assertEqual(model, trial.fit(train))


if __name__ == '__main__':
    unittest.main()
