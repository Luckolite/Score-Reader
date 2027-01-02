#!/usr/bin/env python3
# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Run generated-geometry regression tests, verifying downloaded test dependencies."""
import argparse
import concurrent.futures
import hashlib
import json
import os
import subprocess
import sys
import shutil
import urllib.error
import urllib.request
import time
from pathlib import Path
from build_java import CORE_JAR, ROOT, jdk_tool, write_java_arguments


def print_diagnostic(message):
    """Keep Unicode visible as escapes when the console cannot encode it."""
    encoding = getattr(sys.stdout, 'encoding', None) or 'utf-8'
    print(message.encode(encoding, errors='backslashreplace').decode(encoding))


def download_dependency(info):
    try:
        with urllib.request.urlopen(info['url'], timeout=60) as response:
            return response.read()
    except urllib.error.HTTPError as error:
        if error.code != 429:
            raise
    with urllib.request.urlopen(info['fallbackUrl'], timeout=60) as response:
        return response.read()


def parallel_batches(class_names, jobs):
    """Stable round-robin distribution; never deduplicate or omit a class."""
    if not 1 <= jobs <= 4:
        raise ValueError('jobs must be between 1 and 4')
    if len(class_names) != len(set(class_names)):
        raise ValueError('Duplicate test class names')
    batches = [class_names[index::jobs] for index in range(jobs)]
    return [batch for batch in batches if batch]


def run_parallel(java, class_path, class_names, root, jobs, heap_mb):
    batches = parallel_batches(class_names, jobs)
    if not batches:
        raise ValueError('No test classes found')
    run_root = root / 'build/test-parallel'
    run_root.mkdir(parents=True, exist_ok=True)
    plans = []
    for index, names in enumerate(batches, 1):
        batch_dir = run_root / ('batch-%02d' % index)
        batch_dir.mkdir(exist_ok=True)
        temporary = batch_dir / 'tmp'
        temporary.mkdir(exist_ok=True)
        arguments = ['-Xmx%dm' % heap_mb, '-XX:ActiveProcessorCount=2',
                     '-Djava.io.tmpdir=' + str(temporary.resolve()), '-cp', class_path,
                     'org.junit.runner.JUnitCore', *names]
        argument_file = batch_dir / 'args.txt'
        write_java_arguments(argument_file, arguments)
        plans.append({'batch': index, 'classes': names, 'argumentFile': str(argument_file),
                      'log': str(batch_dir / 'junit.log')})
    # Save planned coverage before any JVM starts, including failed-launch cases.
    manifest = {'jobs': jobs, 'heapMiBPerJvm': heap_mb,
                'maximumHeapMiB': jobs * heap_mb, 'classCount': len(class_names),
                'batches': plans}
    (run_root / 'manifest.json').write_text(json.dumps(manifest, indent=2) + '\n', encoding='utf-8')

    def execute(plan):
        start = time.monotonic()
        with Path(plan['log']).open('w', encoding='utf-8') as log:
            try:
                process = subprocess.run([java, '@' + plan['argumentFile']], cwd=root,
                                         stdin=subprocess.DEVNULL, stdout=log,
                                         stderr=subprocess.STDOUT, check=False)
                code = process.returncode
            except OSError as error:
                log.write('JVM launch failed: ' + str(error) + '\n')
                code = 127
        return {**plan, 'exitCode': code, 'seconds': round(time.monotonic() - start, 3)}

    # Finish every batch after failures: every discovered class remains scheduled once.
    with concurrent.futures.ThreadPoolExecutor(max_workers=jobs) as executor:
        results = list(executor.map(execute, plans))
    status = 0 if all(result['exitCode'] == 0 for result in results) else 1
    (run_root / 'results.json').write_text(
        json.dumps({**manifest, 'exitCode': status, 'batches': results}, indent=2) + '\n',
        encoding='utf-8')
    for result in results:
        print_diagnostic('Java batch %d: %d classes, exit %d; %s' %
              (result['batch'], len(result['classes']), result['exitCode'], result['log']))
        if result['exitCode']:
            # CI otherwise reports only the batch exit, losing the JUnit failure
            # once its ephemeral runner is gone. Keep the diagnostic bounded.
            tail = '\n'.join(Path(result['log']).read_text(encoding='utf-8', errors='replace').splitlines()[-80:])
            print_diagnostic('Failed Java batch %d JUnit tail:\n%s' % (result['batch'], tail[-12000:]))
    return status


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--jobs', type=int, choices=range(1, 5), default=1,
                        help='isolated JVM batches (default: unchanged serial runner)')
    parser.add_argument('--heap-mb', type=int, choices=(256, 384, 512, 768, 1024), default=512,
                        help='maximum heap per parallel JVM in MiB (default: 512)')
    parser.add_argument('--test', action='append', default=[], metavar='CLASS',
                        help='run this exact test class (repeatable, default: all classes)')
    options = parser.parse_args(argv)
    if not CORE_JAR.is_file():
        parser.error('Run scripts/build_java.py first')
    test_root = ROOT / 'java/src/test/java'
    sources = sorted(test_root.rglob('*.java'))
    test_names = [source.stem for source in sources if source.name.endswith('Test.java')]
    compiler_options = []
    if options.test:
        requested = set(options.test)
        unknown = requested.difference(test_names)
        if unknown:
            parser.error('unknown test class: ' + ', '.join(sorted(unknown)))
        test_names = [name for name in test_names if name in requested]
        sources = [source for source in sources
                   if not source.name.endswith('Test.java') or source.stem in requested]
        compiler_options = ['-sourcepath', str(test_root)]
    class_names = ['io.github.luckolite.interpreter.' + name for name in test_names]
    dependencies = json.loads((ROOT / 'scripts/test-dependencies.json').read_text())
    jars = []
    for name, info in dependencies.items():
        path = ROOT / 'build/test-deps' / (name + '.jar')
        path.parent.mkdir(parents=True, exist_ok=True)
        cached = path.exists()
        content = path.read_bytes() if cached else download_dependency(info)
        if hashlib.sha256(content).hexdigest() != info['sha256']:
            raise SystemExit('Test dependency checksum mismatch: ' + name)
        if not cached:
            path.write_bytes(content)
        jars.append(path)
    classes = ROOT / 'build/test-classes'
    # Old implicit production classes can shadow the newly built core because
    # the runner places test output first. Always compile into a fresh directory.
    if classes.exists():
        if classes.resolve().parent != (ROOT / 'build').resolve():
            raise SystemExit('Refusing to clear test classes outside the build directory')
        shutil.rmtree(classes)
    classes.mkdir(exist_ok=True)
    cp = os.pathsep.join(map(str, [CORE_JAR, *jars]))
    source_list = ROOT / 'build/test-sources.txt'
    write_java_arguments(source_list, (source.relative_to(ROOT).as_posix() for source in sources))
    subprocess.run([jdk_tool('javac'), '--release', '17', '-encoding', 'UTF-8', '-cp', cp,
                    *compiler_options,
                    '-d', str(classes), '@' + str(source_list)], cwd=ROOT, check=True)
    # Frozen rasters are ordinary resources inside ZIPs. Keep them off the
    # compiler path and let the JVM inflate only the scenes a test requests.
    fixtures = ROOT / 'java/src/test/fixtures'
    runtime = os.pathsep.join(map(str, [
        classes, cp, ROOT / 'java/src/test/resources',
        fixtures / 'source-beams.zip', fixtures / 'boxed-rehearsal-frames.zip',
    ]))
    if options.jobs > 1:
        return run_parallel(jdk_tool('java'), runtime, class_names,
                            ROOT, options.jobs, options.heap_mb)
    # The growing regression suite exceeds Windows' command-line limit. Java 17
    # reads the same arguments from a file without splitting or omitting tests.
    arguments = ['-cp', runtime,
                 'org.junit.runner.JUnitCore',
                 *class_names]
    runner_list = ROOT / 'build/test-runner-args.txt'
    write_java_arguments(runner_list, arguments)
    subprocess.run([jdk_tool('java'), '@' + str(runner_list)], check=True)


if __name__ == '__main__':
    raise SystemExit(main())
