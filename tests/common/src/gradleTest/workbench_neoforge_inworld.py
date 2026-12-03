"""Check the isolated Workbench NeoForge in-world runner, including deliberate failure and timeout cases."""
from pathlib import Path
import argparse
import json
import os
import subprocess
import tempfile
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[4]
WRAPPER = ROOT / ('gradlew.bat' if os.name == 'nt' else 'gradlew')


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--bop', action='store_true')
    parser.add_argument('--bop-jars', type=Path)
    args = parser.parse_args()
    suffix = '-bop' if args.bop else ''
    entrypoint = 'test-workbench-neoforge' + suffix + '-inworld'
    run_name = 'runIsolatedBopInWorldTest' if args.bop else 'runIsolatedInWorldTest'
    report_name = 'bop-inworld-test' if args.bop else 'inworld-test'
    suite = 'Workbench NeoForge BOP in-world' if args.bop else 'Workbench NeoForge in-world'
    scratch = ROOT / 'tmp' / ('workbench-neoforge' + suffix + '-inworld-regression')
    scratch.mkdir(parents=True, exist_ok=True)
    directory = Path(tempfile.mkdtemp(prefix='run-', dir=scratch))
    cases = {
        'assertion': """
            gradle.rootProject.project(':workbench:neoforge').neoForge.runs.isolatedInWorldTest.systemProperty('rtg.test.fixture', gradle.rootProject.projectDir.absolutePath)
        """,
        'missing-confirmation': '''
            gradle.rootProject.project(':workbench:neoforge').neoForge.runs.isolatedInWorldTest.systemProperty('rtg.test.invocation', 'wrong-invocation')
        ''',
        'timeout': 'task.timeout = java.time.Duration.ofSeconds(1)',
        'success': '',
    }
    for name, mutation in cases.items():
        init = directory / (name + '.gradle')
        script = '''gradle.projectsEvaluated {
            def task = gradle.rootProject.project(':workbench:neoforge').tasks.getByName('runIsolatedInWorldTest')
        ''' + mutation + '\n}\n'
        if args.bop:
            script = script.replace('runIsolatedInWorldTest', run_name).replace('isolatedInWorldTest', 'isolatedBopInWorldTest')
        init.write_text(script, encoding='utf-8')
        log = directory / (name + '.log')
        extra = []
        if args.bop_jars:
            extra.append('-PbopTestJarsDir=' + str(args.bop_jars.resolve()))
        with log.open('w', encoding='utf-8') as output:
            result = subprocess.run([str(WRAPPER), entrypoint, '--offline', '--console=plain',
                                     '-I', str(init)] + extra, cwd=ROOT, stdout=output, stderr=subprocess.STDOUT,
                                    timeout=1320)
        text = log.read_text(encoding='utf-8')
        assert (result.returncode == 0) == (name == 'success'), (name, log)
        if name == 'assertion':
            assert 'AssertionError: Isolated game directory' in text, log
            report = ET.parse(ROOT / 'workbench/neoforge/build/test-results' / report_name / 'TEST-inworld.xml')
            assert report.findall('.//failure'), log
        elif name == 'missing-confirmation':
            assert 'without completing its checks and shutdown' in text, log
        elif name == 'timeout':
            assert 'Timeout has been exceeded' in text, log
        else:
            assert suite + ': 15 groups passed' in text, log
        summaries = ROOT / 'build/reports/tests/runs'
        latest = max(summaries.glob('*/summary.json'), key=lambda path: path.stat().st_mtime_ns)
        summary = json.loads(latest.read_text())
        row = next(row for row in summary['rows'] if row['task'] == ':workbench:neoforge:' + run_name)
        assert row['status'] == ('PASSED' if name == 'success' else 'FAILED'), row
        if name in ('success', 'assertion'):
            assert row['report'] and (latest.parent / row['report']).is_file(), row
        print('PASS', name, flush=True)
    print('Logs:', directory)


if __name__ == '__main__':
    main()
