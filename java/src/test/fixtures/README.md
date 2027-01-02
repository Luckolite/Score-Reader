# Frozen test rasters

[The Java test runner](../../../../scripts/test_java.py) puts these ZIPs
directly on the runtime classpath alongside [the manifests and notices](../resources/).
A test opens each plane by its original resource name. The wheel and the
decoder JAR do not include these archives.

| Archive | Classpath prefix | Format |
| --- | --- | --- |
| `source-beams.zip` | `source-beams/` | 209 binary masks and carriers (`.bin`) |
| `boxed-rehearsal-frames.zip` | `boxed_rehearsal_f_originals/` | 153 grayscale planes (`.gray`) |

To repack an archive, keep only the listed raster format, use relative names
with forward slashes and omit directory entries. Sort by member name, set
the ZIP timestamp to 1980-01-01 00:00:00 and use DEFLATE level 9 for
reproducible builds. Keep the original manifests and licensing files in
the resources directory.

Run the following from the repository root to check the member names,
uncompressed bytes and manifest references.

```sh
python -m unittest discover -s tests -p test_source_beam_manifest_paths.py
```
