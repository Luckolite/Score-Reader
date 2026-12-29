# Score Reader | Fresh original scores, December 29, 2026

Source `68415f20df7e0be3dd4e283d4351891a98f53283`. The default standalone V4 reader ran from a clean source build on Windows. One worker used two inference threads and exported each input once.

24 original rendered scores with one clean and one degraded view per work. The panel includes melody, chords, and polyphony in two engraving fonts. The views are paired within each work. This synthetic set differs from the scanned-piano benchmark in the main benchmark index.
The complete panel, random seed, work IDs, and input and reference hashes were frozen before recognition. The selection excluded recorded prior benchmark material.

| Views | MusicXML exports | Exact matches | Exact-note F1 | Pitch F1 | Rhythm F1 | Median through export |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| All 48 views | 48/48 | 2,178/2,264 | 95.97% | 96.63% | 96.72% | 12.0s |
| 24 clean | 24/24 | 1,090/1,132 | 96.12% | 97.00% | 96.56% | 12.1s |
| 24 degraded | 24/24 | 1,088/1,132 | 95.82% | 96.26% | 96.87% | 11.8s |

On these same 48 views, the published v0.2.5 Windows wheel scored 94.50% exact-note F1. Source 68415f20 scored 95.97%, a change of +1.47 percentage points. This paired comparison uses the same files and scoring rules.

Exact matches require the correct physical staff, measure, onset, pitch, and duration. Reported scores pool note counts. Failed exports remain in the denominator. Timing includes MusicXML export and reflects this shared-host run. The results measure these synthetic scores.

## By degradation and texture

| Group | MusicXML exports | Exact matches | Exact-note F1 | Pitch F1 | Rhythm F1 | Median through export |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Faded | 8/8 | 446/449 | 99.33% | 99.78% | 99.33% | 10.7s |
| Shadow | 8/8 | 281/291 | 95.74% | 96.08% | 97.44% | 19.0s |
| Skew | 8/8 | 361/392 | 91.86% | 92.37% | 93.64% | 13.0s |
| Chords | 16/16 | 955/958 | 99.69% | 99.90% | 99.69% | 12.8s |
| Melody | 16/16 | 465/474 | 97.59% | 97.59% | 98.64% | 11.1s |
| Polyphony | 16/16 | 758/832 | 90.78% | 92.34% | 92.22% | 11.2s |

All 48 views exported.

[Frozen manifest](manifest.json) Â· [Selection plan](plan.json) Â· [Per-view results](results.json) Â· [Build and runtime receipt](receipt.json)

[v0.2.5 per-view results](baseline-results.json) and [build receipt](baseline-receipt.json).
