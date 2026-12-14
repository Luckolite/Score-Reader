# Score Reader benchmark results

## Latest regression results

December 14, 2026, decoder source `f880d377f7cf9f17ef2266d2d97420847cb47e54`.
**30/30 MusicXML exports.** Two camera pages failed to export on the first pass. Their scores include focused rechecks with the same decoder and the corrected [MusicXML writer](https://github.com/Luckolite/Score-Reader/commit/e29586d7b02ba826215366e98424ce92dc701567). Dashes mark the two untimed rechecks. This run covers 24 historical piano and paired phone-photo pages and six original fixtures. The historical piano set includes development cases. The synthetic sets are small, focused regression checks.

| Input | MusicXML exports | Exact notes | Exact-note F1 | Pitch F1 | Rhythm F1 | Recognition median / p90 | Through-export median / p90 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Historical piano, all full pages | 12/12 | 3,268/4,235 | 76% | 78% | 79% | 1m 44s / 2m 27s | 1m 44s / 2m 27s |
| Historical piano, light | 4/4 | 494/977 | 49% | 51% | 52% | 1m 40s / 2m 16s | 1m 40s / 2m 16s |
| Historical piano, medium | 4/4 | 1,100/1,388 | 79% | 80% | 81% | 1m 38s / 1m 59s | 1m 39s / 1m 59s |
| Historical piano, dense | 4/4 | 1,674/1,870 | 90% | 90% | 93% | 1m 51s / 4m 13s | 1m 51s / 4m 13s |
| Flat phone photos | 6/6 | 813/835 | 97% | 97% | 97% | 1m 46s / 2m 5s | 1m 46s / 2m 5s |
| Challenging phone photos | 6/6 | 830/835 | 99% | 99% | 100% | 1m 24s / 1m 30s | 1m 24s / 1m 30s |
| Tilted photos (subset) | 2/2 | 309/309 | 100% | 100% | 100% | 1m 23s / 1m 23s | 1m 23s / 1m 24s |

## Note counts and precision

| Input | Reference | Predicted | Exact | Missed | Extra | Exact precision | Exact recall | Page-average exact F1 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Historical piano full pages | 4,235 | 4,325 | 3,268 | 967 | 1,057 | 76% | 77% | 73% |
| Flat phone photos | 835 | 839 | 813 | 22 | 26 | 97% | 97% | 97% |
| Challenging phone photos | 835 | 834 | 830 | 5 | 4 | 100% | 99% | 100% |
| Original multi-system piano | 355 | 355 | 355 | 0 | 0 | 100% | 100% | 100% |
| Four-page smoke fixture | 49 | 49 | 49 | 0 | 0 | 100% | 100% | 100% |
| All measured pages | 6,309 | 6,402 | 5,315 | 994 | 1,087 | 83% | 84% | 89% |

## Historical piano by page

The 12 scans are full pages with four samples in each reference note-count band.

| Page | Density | Reference | Predicted | Exact | Missed | Extra | Exact F1 | Pitch F1 | Rhythm F1 | Recognition | Through export |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| polish-008 | light | 277 | 324 | 55 | 222 | 269 | 18% | 24% | 20% | 1m 46s | 1m 46s |
| polish-012 | light | 257 | 254 | 189 | 68 | 65 | 74% | 76% | 78% | 2m 29s | 2m 29s |
| polish-016 | dense | 535 | 535 | 505 | 30 | 30 | 94% | 94% | 96% | 5m 10s | 5m 10s |
| polish-024 | medium | 373 | 380 | 351 | 22 | 29 | 93% | 94% | 94% | 1m 33s | 1m 34s |
| polish-025 | dense | 403 | 403 | 392 | 11 | 11 | 97% | 97% | 97% | 1m 59s | 1m 59s |
| polish-041 | medium | 305 | 303 | 258 | 47 | 45 | 85% | 86% | 89% | 2m 6s | 2m 6s |
| polish-062 | light | 219 | 246 | 122 | 97 | 124 | 52% | 54% | 59% | 1m 34s | 1m 34s |
| polish-077 | medium | 334 | 343 | 163 | 171 | 180 | 48% | 52% | 49% | 1m 44s | 1m 44s |
| polish-090 | dense | 410 | 406 | 398 | 12 | 8 | 98% | 98% | 100% | 1m 35s | 1m 35s |
| polish-094 | dense | 522 | 520 | 379 | 143 | 141 | 73% | 74% | 81% | 1m 44s | 1m 44s |
| polish-105 | light | 224 | 234 | 128 | 96 | 106 | 56% | 57% | 58% | 1m 1s | 1m 1s |
| polish-110 | medium | 376 | 377 | 328 | 48 | 49 | 87% | 87% | 91% | 1m 24s | 1m 24s |

## Paired phone photos by page

The panel pairs one flat and one challenging capture of each of six printed pages. The angled captures also appear in the tilted summary row.

| Page | Capture | Reference | Predicted | Exact | Missed | Extra | Exact F1 | Pitch F1 | Rhythm F1 | Recognition | Through export |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| photo-i2-flat-01 | flat | 161 | 161 | 161 | 0 | 0 | 100% | 100% | 100% | 2m 13s | 2m 13s |
| photo-i2-angle-01 | angle | 161 | 161 | 161 | 0 | 0 | 100% | 100% | 100% | 1m 22s | 1m 22s |
| photo-k2-flat-01 | flat | 115 | 114 | 113 | 2 | 1 | 99% | 99% | 99% | 1m 53s | 1m 53s |
| photo-k2-curve-shadow-01 | curve-shadow | 115 | 114 | 114 | 1 | 0 | 100% | 100% | 100% | 1m 34s | 1m 34s |
| photo-l2-flat-01 | flat | 98 | 98 | 98 | 0 | 0 | 100% | 100% | 100% | — | — |
| photo-l2-shadow-01 | shadow | 98 | 98 | 98 | 0 | 0 | 100% | 100% | 100% | — | — |
| photo-n2-flat-01 | flat | 153 | 153 | 149 | 4 | 4 | 97% | 98% | 97% | 1m 46s | 1m 46s |
| photo-n2-stand-01 | stand | 153 | 153 | 153 | 0 | 0 | 100% | 100% | 100% | 1m 24s | 1m 24s |
| photo-o2-flat-01 | flat | 160 | 164 | 148 | 12 | 16 | 91% | 91% | 91% | 1m 39s | 1m 39s |
| photo-o2-curve-01 | curve | 160 | 160 | 156 | 4 | 4 | 98% | 98% | 100% | 1m 14s | 1m 14s |
| photo-r2-flat-01 | flat | 148 | 149 | 144 | 4 | 5 | 97% | 97% | 99% | 1m 32s | 1m 32s |
| photo-r2-angle-01 | angle | 148 | 148 | 148 | 0 | 0 | 100% | 100% | 100% | 1m 24s | 1m 24s |

## Original piano and smoke fixtures

The dense chord study and three-voice counterpoint each span three systems. The smoke set exercises tilted accidentals, mixed rhythms, faint ledger lines, and two-staff chords. Both sets use original compositions with reference MusicXML and reproducible image-generation recipes.

| Suite | Exports | Exact notes | Exact-note F1 | Pitch F1 | Rhythm F1 | Recognition median / p90 | Through-export median / p90 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| [Original multi-system piano](../complex/README.md) | 2/2 | 355/355 | 100% | 100% | 100% | 41s / 42s | 42s / 42s |
| [Four-page smoke fixture](../heldout/README.md) | 4/4 | 49/49 | 100% | 100% | 100% | 6s / 10s | 6s / 10s |

## Written notation accuracy

MusicDiff OMR-NED measures the edits needed to match the printed notation. Lower is better. The reported rate is the mean of the individual page rates and is rounded for display. All pages were scored with MusicDiff 5.2, Music21 9.9.2, and converter21 4.0.1.

| Suite | Pages | Mean OMR-NED | Symbol edits | Reference symbols |
| --- | ---: | ---: | ---: | ---: |
| Historical piano | 12 | 46% | 16857 | 15958 |
| Phone photos | 12 | 17% | 2601 | 7136 |
| Original multi-system piano | 2 | 8% | 158 | 865 |
| Synthetic smoke | 4 | 9% | 31 | 143 |
| All measured pages | 30 | 27% | 19647 | 24102 |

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

The measured host was a shared Windows i9-10900K CPU with 20 logical CPUs. The run used Python 3.10.5, OpenJDK 21.0.10, LiteRT 2.3.0, RapidOCR 3.9.2, and ONNX Runtime 1.23.2. Up to 5 jobs ran concurrently, with 2 inference threads and one unscored warmup per job. Each page had one initial read. The two rechecked exports are excluded from all timing statistics. Recognition includes image preparation, inference, OCR, and notation decoding. Through-export also includes MusicXML writing. Median and p90 summarize successful page reads and describe this shared-host schedule.

Percentages and durations are rounded for display. Note counts are exact.

| Artifact | SHA-256 |
| --- | --- |
| Java decoder source | `aa8af1154df7c0cad31d9cb900e79eeed917a97fb804ba4bccdf8be3dc45284f` |
| Interpreter JAR | `b6558886ba47556e2b187712d90afb05b65113a06616968b50aa6e33eb2dcd50` |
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
