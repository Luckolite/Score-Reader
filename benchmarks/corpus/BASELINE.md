# Score Reader benchmark results

## Latest regression results

December 14, 2026, decoder source `60072c4e77c111c0a0687ce33b82a5a77f277c1d`.
**30/30 MusicXML exports.** This run covers 24 historical piano and paired phone-photo pages and six original fixtures. The historical piano set includes development cases. The synthetic sets are small, focused regression checks.

| Input | MusicXML exports | Exact notes | Exact-note F1 | Pitch F1 | Rhythm F1 | Recognition median / p90 | Through-export median / p90 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Historical piano, all full pages | 12/12 | 3,348/4,235 | 78% | 79% | 81% | 3m 1s / 3m 58s | 3m 1s / 3m 59s |
| Historical piano, light | 4/4 | 550/977 | 54% | 56% | 57% | 2m 41s / 3m 17s | 2m 41s / 3m 17s |
| Historical piano, medium | 4/4 | 1,100/1,388 | 79% | 80% | 81% | 3m 15s / 3m 51s | 3m 15s / 3m 52s |
| Historical piano, dense | 4/4 | 1,698/1,870 | 91% | 91% | 94% | 3m 19s / 5m 41s | 3m 20s / 5m 41s |
| Flat phone photos | 6/6 | 813/835 | 97% | 97% | 97% | 3m 12s / 3m 35s | 3m 12s / 3m 35s |
| Challenging phone photos | 6/6 | 830/835 | 99% | 99% | 100% | 2m 34s / 3m 13s | 2m 34s / 3m 13s |
| Tilted photos (subset) | 2/2 | 309/309 | 100% | 100% | 100% | 2m 15s / 2m 27s | 2m 16s / 2m 27s |

## Note counts and precision

| Input | Reference | Predicted | Exact | Missed | Extra | Exact precision | Exact recall | Page-average exact F1 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Historical piano full pages | 4,235 | 4,314 | 3,348 | 887 | 966 | 78% | 79% | 75% |
| Flat phone photos | 835 | 839 | 813 | 22 | 26 | 97% | 97% | 97% |
| Challenging phone photos | 835 | 834 | 830 | 5 | 4 | 100% | 99% | 100% |
| Original multi-system piano | 355 | 355 | 355 | 0 | 0 | 100% | 100% | 100% |
| Four-page smoke fixture | 49 | 49 | 49 | 0 | 0 | 100% | 100% | 100% |
| All measured pages | 6,309 | 6,391 | 5,395 | 914 | 996 | 84% | 86% | 90% |

## Historical piano by page

The 12 scans are full pages with four samples in each reference note-count band.

| Page | Density | Reference | Predicted | Exact | Missed | Extra | Exact F1 | Pitch F1 | Rhythm F1 | Recognition | Through export |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| polish-008 | light | 277 | 324 | 55 | 222 | 269 | 18% | 24% | 20% | 2m 28s | 2m 29s |
| polish-012 | light | 257 | 253 | 210 | 47 | 43 | 82% | 82% | 84% | 3m 27s | 3m 27s |
| polish-016 | dense | 535 | 535 | 505 | 30 | 30 | 94% | 94% | 96% | 6m 33s | 6m 33s |
| polish-024 | medium | 373 | 380 | 351 | 22 | 29 | 93% | 94% | 94% | 3m 30s | 3m 30s |
| polish-025 | dense | 403 | 403 | 392 | 11 | 11 | 97% | 97% | 97% | 3m 0s | 3m 0s |
| polish-041 | medium | 305 | 303 | 258 | 47 | 45 | 85% | 86% | 89% | 4m 0s | 4m 1s |
| polish-062 | light | 219 | 246 | 123 | 96 | 123 | 53% | 55% | 59% | 2m 16s | 2m 16s |
| polish-077 | medium | 334 | 343 | 163 | 171 | 180 | 48% | 52% | 49% | 2m 39s | 2m 40s |
| polish-090 | dense | 410 | 406 | 398 | 12 | 8 | 98% | 98% | 100% | 2m 41s | 2m 42s |
| polish-094 | dense | 522 | 520 | 403 | 119 | 117 | 77% | 78% | 85% | 3m 39s | 3m 39s |
| polish-105 | light | 224 | 224 | 162 | 62 | 62 | 72% | 72% | 72% | 2m 53s | 2m 53s |
| polish-110 | medium | 376 | 377 | 328 | 48 | 49 | 87% | 87% | 91% | 3m 1s | 3m 1s |

## Paired phone photos by page

The panel pairs one flat and one challenging capture of each of six printed pages. The angled captures also appear in the tilted summary row.

| Page | Capture | Reference | Predicted | Exact | Missed | Extra | Exact F1 | Pitch F1 | Rhythm F1 | Recognition | Through export |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| photo-i2-flat-01 | flat | 161 | 161 | 161 | 0 | 0 | 100% | 100% | 100% | 2m 59s | 2m 59s |
| photo-i2-angle-01 | angle | 161 | 161 | 161 | 0 | 0 | 100% | 100% | 100% | 2m 30s | 2m 30s |
| photo-k2-flat-01 | flat | 115 | 114 | 113 | 2 | 1 | 99% | 99% | 99% | 3m 44s | 3m 44s |
| photo-k2-curve-shadow-01 | curve-shadow | 115 | 114 | 114 | 1 | 0 | 100% | 100% | 100% | 3m 7s | 3m 7s |
| photo-l2-flat-01 | flat | 98 | 98 | 98 | 0 | 0 | 100% | 100% | 100% | 3m 26s | 3m 26s |
| photo-l2-shadow-01 | shadow | 98 | 98 | 98 | 0 | 0 | 100% | 100% | 100% | 3m 19s | 3m 19s |
| photo-n2-flat-01 | flat | 153 | 153 | 149 | 4 | 4 | 97% | 98% | 97% | 3m 8s | 3m 8s |
| photo-n2-stand-01 | stand | 153 | 153 | 153 | 0 | 0 | 100% | 100% | 100% | 1m 59s | 1m 59s |
| photo-o2-flat-01 | flat | 160 | 164 | 148 | 12 | 16 | 91% | 91% | 91% | 3m 15s | 3m 15s |
| photo-o2-curve-01 | curve | 160 | 160 | 156 | 4 | 4 | 98% | 98% | 100% | 2m 37s | 2m 37s |
| photo-r2-flat-01 | flat | 148 | 149 | 144 | 4 | 5 | 97% | 97% | 99% | 3m 10s | 3m 10s |
| photo-r2-angle-01 | angle | 148 | 148 | 148 | 0 | 0 | 100% | 100% | 100% | 2m 1s | 2m 1s |

## Original piano and smoke fixtures

The dense chord study and three-voice counterpoint each span three systems. The smoke set exercises tilted accidentals, mixed rhythms, faint ledger lines, and two-staff chords. Both sets use original compositions with reference MusicXML and reproducible image-generation recipes.

| Suite | Exports | Exact notes | Exact-note F1 | Pitch F1 | Rhythm F1 | Recognition median / p90 | Through-export median / p90 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| [Original multi-system piano](../complex/README.md) | 2/2 | 355/355 | 100% | 100% | 100% | 1m 11s / 1m 12s | 1m 11s / 1m 12s |
| [Four-page smoke fixture](../heldout/README.md) | 4/4 | 49/49 | 100% | 100% | 100% | 17s / 22s | 17s / 22s |

## Written notation accuracy

MusicDiff OMR-NED measures the edits needed to match the printed notation. Lower is better. The reported rate is the mean of the individual page rates and is rounded for display. All pages were scored with MusicDiff 5.2, Music21 9.9.2, and converter21 4.0.1.

| Suite | Pages | Mean OMR-NED | Symbol edits | Reference symbols |
| --- | ---: | ---: | ---: | ---: |
| Historical piano | 12 | 44% | 16345 | 15958 |
| Phone photos | 12 | 17% | 2601 | 7136 |
| Original multi-system piano | 2 | 8% | 158 | 865 |
| Synthetic smoke | 4 | 9% | 31 | 143 |
| All measured pages | 30 | 26% | 19135 | 24102 |

The [notation scorer instructions](README.md) explain how to reproduce the comparison from saved MusicXML exports.

## How to read the numbers

Exact matching requires the same physical staff, measure ordinal, written onset,
pitch, and written duration. Pitch F1 omits duration. Rhythm F1 omits pitch.
The scorer counts a substitution as a missed reference note and an extra
prediction. Precision uses predicted notes as its denominator and recall uses
reference notes. The summary F1 pools notes within each suite. Page-average
exact F1 gives every page equal weight. Failed exports leave the reference
notes in the denominator and contribute zero matches.

The tables describe the written notes in these samples. Notation
marks and playback have separate evaluation methods. See the
[scoring guide](README.md#reading-the-scores).

## Timing and runtime

The measured host was a shared Windows i9-10900K CPU with 20 logical CPUs. The run used Python 3.10.5, OpenJDK 21.0.10, LiteRT 2.3.0, RapidOCR 3.9.2, and ONNX Runtime 1.23.2. Up to 5 jobs ran concurrently, with 2 inference threads and one unscored warmup per job. Each page was read once. Other builds and tests ran on the same machine, so these times describe this run only. Recognition includes image preparation, inference, OCR, and notation decoding. Through-export also includes MusicXML writing. Median and p90 summarize successful page reads and describe this shared-host schedule.

Percentages and durations are rounded for display. Note counts are exact.

| Artifact | SHA-256 |
| --- | --- |
| Java decoder source | `6808a7be2887619ec3d4d94f456ee6614f336f0e6b2d84551001d1e07398b468` |
| Interpreter JAR | `0b427f586d30dabb35e501e7129e9e0a544e5191f59592fb36177ad961d288e6` |
| Recognition model | `92ab7c34c27cb704d95f0cde247b3611d1563fdf1c114b9f9817abb18a7b6a93` |
| Note scorer | `2c458097f0f4073e8387c82c55df2654f73672e3007e25f963031c10594dbdb4` |

## Reproduce the measured suites

The corpus runner validates input and reference hashes, writes MusicXML and
per-page metrics, then records environment and artifact hashes in its receipt.
Use the pinned standalone source above to reproduce the tested reader.

- [Prepare and run all 12 historical piano pages](README.md#historical-piano-full-pages).
- [Prepare the paired photo corpus](README.md#reproduce-the-corpus-and-run-it).
  To select this run's photo panel, pass one `--case ID` option for each capture
  listed in the paired table.
- [Render and run the two original piano pages](../complex/README.md#reproduce).
- [Run or rescore the four original smoke pages](../heldout/README.md#run-or-verify-the-benchmark).
