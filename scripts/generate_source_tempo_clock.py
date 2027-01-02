#!/usr/bin/env python3
# Copyright 2027 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Copy the scalar source-tempo decisions into the Java clock without a runtime bridge."""
import argparse
import ast
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / 'src/sheet_music_recognition/source_tempo_clock.py'
TARGET = ROOT / 'java/src/main/java/io/github/luckolite/interpreter/SourceTempoClock.java'
BEGIN = '    // BEGIN generated timing rules (scripts/generate_source_tempo_clock.py)\n'
END = '    // END generated timing rules\n'
RULES = ('_visual_x', '_tolerance', '_same_column', '_at_anchor', '_owner_agrees', '_project')
TYPES = {'float': 'double', 'float | None': 'Double', 'bool': 'boolean'}
CALLS = {'math.isfinite': 'Double.isFinite', 'abs': 'Math.abs',
         '_f32': '(float) ', '_ulp32': 'Math.ulp((float) '}
OPS = {ast.Add: '+', ast.Sub: '-', ast.Mult: '*', ast.Div: '/', ast.Is: '==',
       ast.Eq: '==', ast.Lt: '<', ast.LtE: '<=', ast.GtE: '>=', ast.And: '&&', ast.Or: '||'}


def expression(node):
    """Only arithmetic, comparisons, and explicit float operations are portable."""
    if isinstance(node, ast.Name):
        return node.id
    if isinstance(node, ast.Constant):
        if node.value is None:
            return 'null'
        if type(node.value) in (int, float):
            return repr(node.value)
    if isinstance(node, ast.Call) and len(node.args) == 1 and not node.keywords:
        call = CALLS[ast.unparse(node.func)]
        arg = expression(node.args[0])
        if call.startswith('Math.ulp'):
            return f'{call}{arg})'
        return f'{call}({arg})'
    if isinstance(node, ast.BinOp):
        def operand(child):
            value = expression(child)
            return f'({value})' if isinstance(child, ast.BinOp) else value
        return f'{operand(node.left)} {OPS[type(node.op)]} {operand(node.right)}'
    if isinstance(node, ast.Compare) and len(node.ops) == 1:
        return f'{expression(node.left)} {OPS[type(node.ops[0])]} {expression(node.comparators[0])}'
    if isinstance(node, ast.BoolOp):
        op = OPS[type(node.op)]
        terms = [f'({expression(child)})' if isinstance(child, ast.BoolOp) else expression(child)
                 for child in node.values]
        separator = f'\n                {op} ' if len(terms) > 2 else f' {op} '
        return separator.join(terms)
    raise ValueError('Unsupported timing expression: ' + ast.unparse(node))


def method(fn):
    if len(fn.body) != 1 or not isinstance(fn.body[0], ast.Return):
        raise ValueError(f'{fn.name} must be a single pure expression')
    first, *rest = fn.name[1:].split('_')
    name = first + ''.join(word.title() for word in rest)
    signature = ', '.join(f'{TYPES[ast.unparse(a.annotation)]} {a.arg}' for a in fn.args.args)
    result = expression(fn.body[0].value)
    return (f'    private static {TYPES[ast.unparse(fn.returns)]} {name}({signature}) {{\n'
            f'        return {result};\n    }}\n')


def render():
    functions = {fn.name: fn for fn in ast.parse(SOURCE.read_text(encoding='utf-8')).body
                 if isinstance(fn, ast.FunctionDef)}
    prefix, rest = TARGET.read_text(encoding='utf-8').split(BEGIN)
    _, suffix = rest.split(END)
    return prefix + BEGIN + '\n'.join(method(functions[name]) for name in RULES) + '\n' + END + suffix


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true')
    output = render()
    if parser.parse_args().check:
        if output != TARGET.read_text(encoding='utf-8'):
            raise SystemExit('Stale source tempo rules. Run scripts/generate_source_tempo_clock.py')
    else:
        TARGET.write_text(output, encoding='utf-8', newline='\n')
