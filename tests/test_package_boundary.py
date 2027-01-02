"""Public packaging must exclude local assistant instructions and session state."""

import importlib.util
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from zipfile import ZipFile


spec = importlib.util.spec_from_file_location(
    "verify_package", Path(__file__).resolve().parents[1] / "scripts/verify_package.py"
)
verification = importlib.util.module_from_spec(spec)
spec.loader.exec_module(verification)


class PackageBoundaryTests(unittest.TestCase):
    def test_only_optional_adapter_source_roots_admit_android_dependencies(self):
        for source_set in ("main", "androidTest"):
            path = ("android-adapters/src/" + source_set
                    + "/java/io/github/luckolite/interpreter/android/OwnedResource.java")
            with self.subTest(path=path):
                self.assertTrue(verification.is_optional_android_adapter(path))
                verification.require_java_dependency_boundary(path, "import android.graphics.Bitmap;")

    def test_standalone_and_boundary_lookalikes_still_reject_android(self):
        for path in (
            "java/src/main/java/io/github/luckolite/interpreter/Core.java",
            "java/src/test/java/io/github/luckolite/interpreter/CoreTest.java",
            "android-adapters-lookalike/src/main/java/io/github/luckolite/interpreter/android/X.java",
            "java/android-adapters/src/main/java/io/github/luckolite/interpreter/android/X.java",
            "android-adapters/src/test/java/io/github/luckolite/interpreter/android/X.java",
            "android-adapters/src/main/java/io/github/luckolite/interpreter/X.java",
            "android-adapters/src/main/java/io/github/luckolite/interpreter/android/../X.java",
        ):
            with self.subTest(path=path):
                self.assertFalse(verification.is_optional_android_adapter(path))
                with self.assertRaises(SystemExit):
                    verification.require_java_dependency_boundary(path, "import android.graphics.Bitmap;")

    def test_adapter_scope_does_not_exempt_private_artifacts(self):
        for path in (
            "android-adapters/src/main/java/io/github/luckolite/interpreter/android/AGENTS.md",
            "android-adapters/src/main/java/io/github/luckolite/interpreter/android/.codex/state.json",
        ):
            with self.subTest(path=path):
                self.assertTrue(verification.is_assistant_artifact(path))
                self.assertFalse(verification.is_optional_android_adapter(path))

    def test_local_instructions_are_not_public_artifacts(self):
        for path in (
            "AGENTS.md",
            "java/AGENTS.md",
            "CLAUDE.md",
            "skills/read/SKILL.md",
        ):
            with self.subTest(path=path):
                self.assertTrue(verification.is_assistant_artifact(path))

    def test_agent_state_and_scratch_are_not_public_artifacts(self):
        for path in (
            ".codex/state.json",
            "tmp/resume.json",
            "scratch/crop.png",
            "docs/resume-latest.json",
            ".claude/settings.json",
            r"java\.agents\notes.md",
            "MEMORY.md",
        ):
            with self.subTest(path=path):
                self.assertTrue(verification.is_assistant_artifact(path))

    def test_origin_records_and_real_developer_tools_remain_allowed(self):
        for path in (
            "docs/source-provenance.json",
            "models/MODEL_CARD.md",
            "training/audit_corpus.py",
            "docs/validation-v0.1.0.json",
            "java/src/ScoreNavigationPlan.java",
            "CONTRIBUTING.md",
        ):
            with self.subTest(path=path):
                self.assertFalse(verification.is_assistant_artifact(path))


class WheelBoundaryTests(unittest.TestCase):
    def setUp(self):
        folder = TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.root = Path(folder.name)
        self.wheel = self.root / "score_reader-1-py3-none-any.whl"
        package = "sheet_music_recognition/"
        self.tracked = ["src/" + package + "__init__.py", "src/" + package + "score-engraver.jar"]
        files = {path[4:]: path for path in self.tracked}
        files[package + "score-reader-core.jar"] = "src/" + package + "score-reader-core.jar"
        for name in ("score-reader-v4-segmentation-float16.tflite", "paper_field_v1.onnx", "printed-score-v11.onnx"):
            files[package + "data/" + name] = "models/" + name
        files[package + "data/LICENSE"] = "LICENSE"
        files[package + "data/NOTICE"] = "NOTICE"
        files[package + "data/scale.png"] = "examples/scale.png"
        self.contents = {
            "score_reader-1.dist-info/METADATA": b"metadata",
            "score_reader-1.dist-info/WHEEL": b"Root-Is-Purelib: true\nTag: py3-none-any\n",
        }
        for name, source in files.items():
            path = self.root / source
            path.parent.mkdir(parents=True, exist_ok=True)
            self.contents[name] = source.encode()
            path.write_bytes(self.contents[name])

    def check(self):
        with ZipFile(self.wheel, "w") as archive:
            for name, content in self.contents.items():
                archive.writestr(name, content)
        verification.verify_wheel(self.wheel, self.tracked, self.root)

    def test_reject_stale_artifacts_after_rebuild(self):
        for path in ("sheet_music_recognition/interpreter.jar",
                     "sheet_music_recognition/data/music_sheets_v4_float16.tflite"):
            with self.subTest(path=path):
                self.contents[path] = b"stale"
                with self.assertRaisesRegex(SystemExit, "Wheel runtime inventory mismatch"):
                    self.check()
                del self.contents[path]

    def test_complete_runtime(self):
        self.check()

    def test_reject_native_library_even_if_tracked_and_tagged_universal(self):
        for name in ("legacy.dll", "legacy.pyd", "liblegacy.so", "liblegacy.so.1", "liblegacy.dylib"):
            with self.subTest(name=name):
                path = "sheet_music_recognition/" + name
                with self.assertRaisesRegex(SystemExit, "Native binary"):
                    verification.require_portable_runtime([path])
        path = "sheet_music_recognition/legacy.dll"
        self.contents[path] = b"retired native library"
        self.tracked.append("src/" + path)
        (self.root / "src" / path).write_bytes(self.contents[path])
        with self.assertRaisesRegex(SystemExit, "Native binary"):
            self.check()

    def test_reject_platform_specific_wheel(self):
        self.wheel = self.root / "score_reader-1-py3-none-win_amd64.whl"
        with self.assertRaisesRegex(SystemExit, "universal"):
            self.check()

    def test_reject_platform_specific_tag_even_with_universal_filename(self):
        self.contents["score_reader-1.dist-info/WHEEL"] = (
            b"Root-Is-Purelib: true\nTag: py3-none-win_amd64\n"
        )
        with self.assertRaisesRegex(SystemExit, "universal wheel metadata"):
            self.check()
    def test_stale_build_or_untracked_weights(self):
        for extra in ("obsolete.py", "data/old.onnx", "data/extra.tflite"):
            with self.subTest(extra=extra):
                name = "sheet_music_recognition/" + extra
                self.contents[name] = b"stale"
                with self.assertRaisesRegex(SystemExit, "inventory mismatch"):
                    self.check()
                del self.contents[name]

    def test_optional_model_is_distributed(self):
        del self.contents["sheet_music_recognition/data/printed-score-v11.onnx"]
        with self.assertRaisesRegex(SystemExit, "inventory mismatch"):
            self.check()

    def test_modified_generated_copy(self):
        self.contents["sheet_music_recognition/data/score-reader-v4-segmentation-float16.tflite"] = b"changed"
        with self.assertRaisesRegex(SystemExit, "content mismatch"):
            self.check()


if __name__ == "__main__":
    unittest.main()
