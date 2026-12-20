# Score Reader | Fresh works, December 20, 2026

One scanned piano system per work from the OLiMPiC development split. Known previous works and matching input hashes were excluded before recognition. Training overlap and unrecorded use cannot be ruled out. The short excerpts differ from the older full-page suite in input size and population.

[Score Reader v0.2.5](https://github.com/Luckolite/Score-Reader/releases/tag/v0.2.5), source `2322994c395cdb2b04a3d33bf9329831a92320cf` using the published native Windows wheel. Five concurrent Windows workers, two threads per worker, one repeat. Timings describe this shared-host run. The warmup is unscored. Exact matches require the correct physical staff, measure, onset, pitch and duration. Lower notation error is better.

| Group | Systems | Notes | Matches | Missed | Extra | Pitch F1 | Rhythm F1 | Exact F1 | Mean notation error | Median read |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| All | 30 | 1507 | 886 | 621 | 589 | 63.92% | 68.28% | 59.42% | 42.21% | 18s |
| first system | 15 | 670 | 474 | 196 | 205 | 76.80% | 74.43% | 70.27% | 35.04% | 19s |
| interior system | 15 | 837 | 412 | 425 | 384 | 53.28% | 63.20% | 50.46% | 49.38% | 17s |

MusicXML exports and notation scores succeeded on 29/30 systems. The export of `holdout-6499366-p2-s2` failed because a note duration lay outside the page timeline; all 58 reference notes count as missed and its notation error is 100%. No cases were retried or dropped.

## Per-work first-pass results

Ordered by missed and extra notes combined. All selected works are permanently retired from future scored benchmarks.

| Work and system | Matched | Missed | Extra | Exact F1 | Notation error | Read time |
|---|---:|---:|---:|---:|---:|---:|
| `holdout-5079391-p5-s3` | 13 | 77 | 75 | 14.61% | 69.70% | 22s |
| `holdout-5100073-p1-s2` | 15 | 46 | 62 | 21.74% | 74.07% | 23s |
| `holdout-5069066-p1-s3` | 16 | 50 | 53 | 23.70% | 75.67% | 17s |
| `holdout-6151337-p1-s3` | 12 | 48 | 46 | 20.34% | 75.52% | 14s |
| `holdout-6472842-p4-s4` | 10 | 38 | 38 | 20.83% | 81.84% | 18s |
| `holdout-4985973-p1-s1` | 13 | 36 | 37 | 26.26% | 73.53% | 19s |
| `holdout-6177220-p1-s2` | 25 | 30 | 35 | 43.48% | 41.65% | 15s |
| `holdout-6499366-p2-s2` | 0 | 58 | 0 | 0.00% | 100.00% | failed |
| `holdout-6218737-p2-s2` | 15 | 29 | 29 | 34.09% | 72.89% | 15s |
| `holdout-6141796-p1-s1` | 22 | 28 | 27 | 44.44% | 59.33% | 22s |
| `holdout-6189628-p2-s2` | 27 | 23 | 23 | 54.00% | 58.70% | 16s |
| `holdout-6654137-p1-s1` | 7 | 18 | 21 | 26.42% | 56.82% | 17s |
| `holdout-6656152-p1-s1` | 14 | 17 | 20 | 43.08% | 57.82% | 21s |
| `holdout-5098715-p1-s1` | 26 | 19 | 15 | 60.47% | 35.00% | 14s |
| `holdout-6652787-p1-s1` | 25 | 14 | 14 | 64.10% | 24.62% | 31s |
| `holdout-6636042-p6-s2` | 29 | 15 | 12 | 68.24% | 45.36% | 16s |
| `holdout-6421815-p1-s1` | 20 | 14 | 12 | 60.61% | 33.22% | 16s |
| `holdout-6202660-p1-s1` | 43 | 12 | 14 | 76.79% | 32.46% | 17s |
| `holdout-5935864-p1-s1` | 8 | 10 | 13 | 41.03% | 62.75% | 20s |
| `holdout-5098728-p1-s1` | 42 | 8 | 11 | 81.55% | 15.94% | 23s |
| `holdout-6264558-p1-s1` | 32 | 6 | 11 | 79.01% | 36.71% | 17s |
| `holdout-5013969-p1-s1` | 64 | 6 | 6 | 91.43% | 10.56% | 20s |
| `holdout-6196782-p1-s1` | 32 | 6 | 3 | 87.67% | 17.79% | 18s |
| `holdout-5015499-p2-s1` | 61 | 5 | 4 | 93.13% | 8.33% | 14s |
| `holdout-4945954-p1-s3` | 71 | 2 | 6 | 94.67% | 11.97% | 34s |
| `holdout-6753337-p2-s1` | 35 | 3 | 0 | 95.89% | 10.49% | 17s |
| `holdout-6488630-p1-s1` | 42 | 2 | 1 | 96.55% | 7.19% | 15s |
| `holdout-6598624-p1-s3` | 27 | 1 | 1 | 96.43% | 9.57% | 24s |
| `holdout-5071629-p1-s1` | 84 | 0 | 0 | 100.00% | 1.80% | 29s |
| `holdout-6491377-p1-s5` | 56 | 0 | 0 | 100.00% | 4.96% | 19s |

[Selection and hashes](manifest.json) · [Note results](results.json) · [Notation results](notation.json)

[Reconstruction and protocol](../README.md#fresh-work-benchmark-protocol) · [Build receipt](receipt.json)

Source material by Mayer, Straka, Hajic and Pecina, OLiMPiC and OpenScore Lieder, CC BY-SA 4.0.
