# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Regenerate the checked asymmetric nearest-neighbor CPU model recipes."""

import argparse
from hashlib import sha256
from pathlib import Path
import struct

import onnx
from onnx import helper, numpy_helper


ROOT = Path(__file__).resolve().parents[1]
OPTIONAL_RESOURCES = ROOT / "optional/segmentation/resources/io/github/luckolite/interpreter"
STOCK_SHA = "e436efe12ddc598add9540378d6772622a2ad9d7bdb1f9d4c0ab87e3144402a7"
CORE_SHA = "baeb76d81d3a7f30594d0f4f1760281b62a60ef8bfe9dd6950297ecc869c8b1e"


def _varint(value):
    result = bytearray()
    while value > 127:
        result.append((value & 127) | 128)
        value >>= 7
    return bytes(result) + bytes([value])


def _replacement(offset, before, after):
    start = 0
    while start < min(len(before), len(after)) and before[start] == after[start]:
        start += 1
    end = 0
    while end < min(len(before), len(after)) - start and before[-1 - end] == after[-1 - end]:
        end += 1
    return offset + start, len(before) - start - end, after[start:len(after) - end]


def _recipe(raw):
    model = onnx.load_from_string(raw)
    original_graph = model.graph.SerializeToString()
    graph_start = raw.index(original_graph)
    old_graph_size = _varint(len(original_graph))
    graph_size_offset = graph_start - len(old_graph_size)
    assert raw[graph_size_offset - 1:graph_start] == b"\x3a" + old_graph_size
    initializers = {item.name: item for item in model.graph.initializer}
    edits = []
    for node in model.graph.node:
        if node.op_type != "Resize":
            continue
        attributes = {attr.name: helper.get_attribute_value(attr) for attr in node.attribute}
        assert attributes["mode"] == b"nearest" and attributes["nearest_mode"] == b"floor"
        assert attributes["coordinate_transformation_mode"] == b"tf_half_pixel_for_nn"
        assert numpy_helper.to_array(initializers[node.input[2]]).tolist() == [1, 1, 2, 2]
        old = node.SerializeToString()
        old_field = _varint(len(old)) + old
        at = raw.index(b"\x0a" + old_field, graph_start, graph_start + len(original_graph)) + 1
        coordinate = next(attr for attr in node.attribute if attr.name == "coordinate_transformation_mode")
        coordinate.s = b"asymmetric"
        new = node.SerializeToString()
        edits.append(_replacement(at, old_field, _varint(len(new)) + new))
    assert len(edits) == 3
    new_graph_size = _varint(len(model.graph.SerializeToString()))
    edits.insert(0, _replacement(graph_size_offset, old_graph_size, new_graph_size))
    onnx.checker.check_model(model, full_check=True)
    output = model.SerializeToString()
    assert len(raw) - len(output) == 30

    reconstructed = bytearray()
    previous = 0
    recipe = bytearray(struct.pack(">4s32s32sI", b"ONX1", sha256(raw).digest(), sha256(output).digest(), len(edits)))
    for offset, removed, inserted in sorted(edits):
        assert offset >= previous
        reconstructed.extend(raw[previous:offset])
        reconstructed.extend(inserted)
        previous = offset + removed
        recipe.extend(struct.pack(">IHH", offset, removed, len(inserted)))
        recipe.extend(inserted)
    reconstructed.extend(raw[previous:])
    assert reconstructed == output
    return recipe


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("stock", type=Path, help="Pinned v3 ONNX model")
    parser.add_argument("output", type=Path, help="Directory for the two recipe files")
    args = parser.parse_args()
    stock = args.stock.read_bytes()
    if sha256(stock).hexdigest() != STOCK_SHA:
        parser.error("Stock model checksum mismatch")
    core_recipe = (OPTIONAL_RESOURCES / "core-192.recipe").read_bytes()
    magic, offset, count, prefix = struct.unpack_from(">4sIII", core_recipe)
    assert magic == b"OCG1"
    core = core_recipe[16:16 + prefix] + stock[offset:offset + count] + core_recipe[16 + prefix:]
    assert sha256(core).hexdigest() == CORE_SHA
    args.output.mkdir(parents=True, exist_ok=True)
    for name, raw in (("stock", stock), ("core", core)):
        data = _recipe(raw)
        (args.output / f"asymmetric-{name}.recipe").write_bytes(data)
        print(name, sha256(data).hexdigest())


if __name__ == "__main__":
    main()
