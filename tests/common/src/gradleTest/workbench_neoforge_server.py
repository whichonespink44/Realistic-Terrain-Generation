"""Check the isolated Workbench NeoForge server runner, including deliberate failure and timeout cases."""
from pathlib import Path
import json
import os
import subprocess
import tempfile
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[4]
WRAPPER = ROOT / ('gradlew.bat' if os.name == 'nt' else 'gradlew')


def main():
    scratch = ROOT / 'tmp' / 'workbench-neoforge-server-regression'
    scratch.mkdir(parents=True, exist_ok=True)
    directory = Path(tempfile.mkdtemp(prefix='run-', dir=scratch))
    cases = {
        'assertion': '''
            task.doFirst {
                def properties = new File(gradle.rootProject.project(':workbench:neoforge').neoForge.runs.isolatedServerTest.gameDirectory.get().asFile, 'server.properties')
                properties.text = properties.text.replace('level-type=rtg:rtg', 'level-type=minecraft:normal')
            }
        ''',
        'pregeneration-error': """
            task.doFirst {
                def fixture = gradle.rootProject.project(':workbench:neoforge').neoForge.runs.isolatedServerTest.gameDirectory.get().asFile
                def journal = new File(fixture, 'world/rtg-workbench/pregeneration.json')
                journal.parentFile.mkdirs()
                journal.text = '{'
            }
        """,
        'missing-confirmation': '''
            gradle.rootProject.project(':workbench:neoforge').neoForge.runs.isolatedServerTest.systemProperty('rtg.test.invocation', 'wrong-invocation')
        ''',
        'timeout': 'task.timeout = java.time.Duration.ofSeconds(1)',
        'success': '',
    }
    for name, mutation in cases.items():
        init = directory / (name + '.gradle')
        init.write_text('''gradle.projectsEvaluated {
            def task = gradle.rootProject.project(':workbench:neoforge').tasks.getByName('runIsolatedServerTest')
        ''' + mutation + '\n}\n', encoding='utf-8')
        log = directory / (name + '.log')
        with log.open('w', encoding='utf-8') as output:
            result = subprocess.run([str(WRAPPER), 'test-workbench-neoforge-server', '--offline', '--console=plain',
                                     '-I', str(init)], cwd=ROOT, stdout=output, stderr=subprocess.STDOUT,
                                    timeout=420)
        text = log.read_text(encoding='utf-8')
        assert (result.returncode == 0) == (name == 'success'), (name, log)
        if name == 'assertion':
            assert 'AssertionError: RTG fixture world loaded' in text, log
            report = ET.parse(ROOT / 'workbench/neoforge/build/test-results/server-test/TEST-server.xml')
            assert report.findall('.//failure'), log
        elif name == 'pregeneration-error':
            assert 'Pregeneration failed: phase=0, state=Error' in text, log
            report = ET.parse(ROOT / 'workbench/neoforge/build/test-results/server-test/TEST-server.xml')
            failures = report.findall('.//failure')
            assert len(failures) == 1, log
            assert 'Cannot read saved job' in ET.tostring(failures[0], encoding='unicode'), log
        elif name == 'missing-confirmation':
            assert 'without completing its checks and shutdown' in text, log
        elif name == 'timeout':
            assert 'Timeout has been exceeded' in text, log
        else:
            assert 'Workbench NeoForge server: 9 groups passed' in text, log
        summaries = ROOT / 'build/reports/tests/runs'
        latest = max(summaries.glob('*/summary.json'), key=lambda path: path.stat().st_mtime_ns)
        summary = json.loads(latest.read_text())
        row = next(row for row in summary['rows'] if row['task'] == ':workbench:neoforge:runIsolatedServerTest')
        assert row['status'] == ('PASSED' if name == 'success' else 'FAILED'), row
        if name in ('success', 'assertion', 'pregeneration-error'):
            assert row['report'] and (latest.parent / row['report']).is_file(), row
        print('PASS', name, flush=True)
    print('Logs:', directory)


if __name__ == '__main__':
    main()
