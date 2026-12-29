# Developer commands

Run these commands from the repository root. The [contributor guide](../CONTRIBUTING.md)
covers setup, verification, and source sharing across platforms.

| Task | Entry points |
| --- | --- |
| Build the Java core and verify package contents | [build_java.py](build_java.py), [verify_package.py](verify_package.py) |
| Run decoder tests, export smoke tests, and port checks | [test_java.py](test_java.py), [smoke_test.py](smoke_test.py), [check_app_drift.py](check_app_drift.py), [check_pickup_ingress.py](check_pickup_ingress.py), [android_native_layout.py](android_native_layout.py) |
| Build optional OCR and segmentation runtimes | [build_portable_ocr.py](build_portable_ocr.py), [build_portable_segmentation.py](build_portable_segmentation.py), [native LiteRT](native_litert/) |
| Reproduce decoder layouts and model recipes | [Compact decoder](generate_compact_decoder.py), [tile decoder](generate_tile_decoder.py), [ONNX CPU core](generate_onnx_cpu_core_recipe.py), [ONNX CPU resize](generate_onnx_cpu_nearest_recipe.py), [DirectML guard](build_directml_guard.py), [DirectML phase](build_directml_phase.py) |
| Reproduce glyphs and synthetic working examples | [Clef numerals](clef-numerals/), [tuplet numerals and crossing fixtures](joined-numerals/), [octave templates](generate_octave_templates.py), [expression glyphs](build_expression_glyphs.py), [pedal glyphs](build_pedal_glyphs.py), [scale example](generate_example.py) |
| Work on OCR assets and checks | [export_ocr_dictionary.py](export_ocr_dictionary.py), [test_portable_ocr.py](test_portable_ocr.py), [portable OCR guide](../docs/runtime/portable-ocr.md) |

Java tools and tests use the built interpreter JAR as their classpath. The build compiles into a fresh temporary directory and replaces the packaged JAR after compilation succeeds.
