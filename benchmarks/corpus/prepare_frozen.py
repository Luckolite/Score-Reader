"""Reconstruct an OLiMPiC benchmark from its frozen manifest without selecting new works."""

import argparse
import json
from pathlib import Path
import tarfile

from prepare import digest, verify_archive


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("manifest", type=Path)
    parser.add_argument("archive", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()

    frozen = args.manifest.read_bytes()
    manifest = json.loads(frozen)
    if manifest["schema"] != 1 or any(
        case["source"] != "olimpic" for case in manifest["cases"]
    ):
        raise ValueError("Expected a frozen OLiMPiC manifest")
    verify_archive(args.archive)

    entries = [
        case[role]
        for case in manifest["cases"]
        for role in ("image", "reference")
    ]
    files = {entry["file"] for entry in entries}
    if len(files) != len(entries) or any(Path(name).name != name for name in files):
        raise ValueError("Duplicate or invalid output filename")

    args.output.mkdir(parents=True, exist_ok=False)
    with tarfile.open(args.archive) as archive:
        index = {member.name: member for member in archive.getmembers()}
        for entry in sorted(entries, key=lambda row: index[row["source"]].offset_data):
            data = archive.extractfile(index[entry["source"]]).read()
            if digest(data) != entry["sha256"]:
                raise ValueError(f"Input checksum mismatch: {entry['source']}")
            (args.output / entry["file"]).write_bytes(data)
    (args.output / "manifest.json").write_bytes(frozen)


if __name__ == "__main__":
    main()
