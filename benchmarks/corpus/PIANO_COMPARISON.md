# Piano recognition comparison, December 2026

The development reader at `d74b6549` matched 144 more notes than v0.2.3 across
42 inputs. Most of the gain came from three piano excerpts and a dense historical
page. On a separate set of 12 excerpts, only one export changed. The small gain
there makes the development scores a poor estimate of general accuracy.

## Matched excerpts

All engines were scored on the same 12 first-system images and references.
These cases informed the fixes. Score Reader results use the same decoded
page inputs for both revisions. Other engines use frozen MusicXML exports.

| Reader | Exports | Strict F1 | F1 ignoring staff | Exact measures | Mean OMR-NED ↓ |
|---|---:|---:|---:|---:|---:|
| Score Reader v0.2.3 | 12 | 76.21% | 78.92% | 16/44 | 33.37% |
| Score Reader development | 12 | 90.89% | 90.89% | 22/43 | 24.26% |
| homr 1.0.0 | 12 | 83.05% | 83.05% | 31/43 | 15.01% |
| Sheetly | 12 | 81.76% | 81.76% | 26/43 | 23.84% |
| PlayableNotes | 12 | 59.55% | 95.78% | 23/43 | 36.63% |
| Audiveris | 9 | 52.06% | 52.06% | 7/43 | 50.05% |

The development reader matched 534 of 596 notes with 45 extras. Removing
timing from the comparison raises F1 to 96.85%. homr reached 99.66% on the
same diagnostic. PlayableNotes preserved many more notes than its strict
score suggests when the staff assignment was ignored.

## Broader coverage

The first 30 inputs are the [published regression panels](BASELINE.md).
The last two rows use 12 separate excerpts reserved during this batch. Both
Score Reader versions processed those images through the full pipeline.
They were available during earlier development and are not a blind industry test.

| Inputs | Reader | Strict F1 | F1 ignoring staff | Exact measures | Mean OMR-NED ↓ |
|---|---|---:|---:|---:|---:|
| 30 regression | v0.2.3 | 87.27% | 90.59% | 555/682 | 24.88% |
| 30 regression | Development | 88.28% | 91.88% | 558/682 | 24.54% |
| 30 regression | homr 1.0.0 | 82.01% | 86.26% | 514/682 | 15.90% |
| 42 combined | v0.2.3 | 86.33% | 89.59% | 571/726 | 27.30% |
| 42 combined | Development | 88.50% | 91.79% | 580/725 | 24.46% |
| 42 combined | homr 1.0.0 | 82.10% | 85.99% | 545/725 | 15.65% |
| 12 reserved | v0.2.3 | 51.08% | 51.08% | 18/57 | 47.71% |
| 12 reserved | Development | 51.89% | 51.89% | 18/57 | 47.12% |

Six of 42 exports improved on exact note count and none lost exact matches.
Two more changed only in notation. Their OMR-NED increased by 0.04 and
0.08 percentage points. Inspection confirmed printed dynamics on both pages,
including a pianissimo missing from one reference. The other 34 exports
were byte-identical. No reference corrections were applied.

## Remaining work

1. **Timing and voice assignment.** On the reserved excerpts F1 rises from
   51.89% to 83.78% when onset and duration are ignored. Check whole bars
   with competing rhythms, rests and ties before adding more pitch rules.
2. **Notation fidelity.** homr retains a substantial advantage in notation
   error. Audit ties, slurs, directions and written rhythm separately from
   playback. Equivalent durations can have different beam and tuplet spellings.
3. **Staff assignment.** On the 12 historical pages the development reader
   scores 83.23% strict and 88.59% ignoring staff. Compare cross-staff passages
   against the image before treating a reference's voice staff as a visual label.

## Scoring and reproduction

Strict F1 pools note matches across pages and requires measure, staff, onset,
pitch and duration. Exact measures compare multisets of these notes. The
denominator counts the larger written measure count per image, including
rest-only measures. A spurious trailing measure explains the higher v0.2.3
denominator. Exact measures do not check the spelling of rests or directions.
OMR-NED is the unweighted mean per image using musicdiff 5.2, music21 9.9.2
and converter21 4.0.1. A missing export receives no note matches and 100%
notation error. The scorer also reports the subset exported by every reader.

Use [compare_engines.py](compare_engines.py) with one manifest per panel,
the original note receipts, frozen exports and notation receipts. The script
checks hashes, scorer identity, case coverage and note counts. Reuse notation
results only for identical exports, references and scorer versions.

```sh
python benchmarks/corpus/compare_engines.py manifest.json comparison.json \
  --engine reader reader/results.json reader/exports reader/notation.json \
  --engine homr homr/results.json homr/exports homr/notation.json
```

The comparison requires separately obtained inputs and engine exports.
No score images, commercial files or third-party exports are included.
These measurements concern recognition quality only. They do not compare speed.
