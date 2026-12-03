"""Check the isolated Workbench NeoForge client runner, including deliberate failure and timeout cases."""
from pathlib import Path
import json
import os
import subprocess
import tempfile
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[4]
WRAPPER = ROOT / ('gradlew.bat' if os.name == 'nt' else 'gradlew')


def main():
    scratch = ROOT / 'tmp' / 'workbench-neoforge-client-regression'
    scratch.mkdir(parents=True, exist_ok=True)
    directory = Path(tempfile.mkdtemp(prefix='run-', dir=scratch))
    cases = {
        'assertion': '''
            task.doFirst {
                def options = new File(gradle.rootProject.project(':workbench:neoforge').neoForge.runs.isolatedClientTest.gameDirectory.get().asFile, 'options.txt')
                options.append('version:4903\\nkey_key.rtg.workbench:key.keyboard.w\\n', 'UTF-8')
            }
        ''',
        'missing-confirmation': '''
            gradle.rootProject.project(':workbench:neoforge').neoForge.runs.isolatedClientTest.systemProperty('rtg.test.invocation', 'wrong-invocation')
        ''',
        'timeout': 'task.timeout = java.time.Duration.ofSeconds(1)',
        'success': '',
    }
    for name, mutation in cases.items():
        init = directory / (name + '.gradle')
        init.write_text('''gradle.projectsEvaluated {
            def task = gradle.rootProject.project(':workbench:neoforge').tasks.getByName('runIsolatedClientTest')
        ''' + mutation + '\n}\n', encoding='utf-8')
        log = directory / (name + '.log')
        with log.open('w', encoding='utf-8') as output:
            result = subprocess.run([str(WRAPPER), 'test-workbench-neoforge-client', '--offline', '--console=plain',
                                     '-I', str(init)], cwd=ROOT, stdout=output, stderr=subprocess.STDOUT,
                                    timeout=420)
        text = log.read_text(encoding='utf-8')
        assert (result.returncode == 0) == (name == 'success'), (name, log)
        if name == 'assertion':
            assert 'AssertionError: Fresh fixture uses the default panel key' in text, log
            report = ET.parse(ROOT / 'workbench/neoforge/build/test-results/client-test/TEST-client.xml')
            assert report.findall('.//failure'), log
        elif name == 'missing-confirmation':
            assert 'without completing its checks and shutdown' in text, log
        elif name == 'timeout':
            assert 'Timeout has been exceeded' in text, log
        else:
            assert 'Workbench NeoForge client: 9 groups passed' in text, log
        summaries = ROOT / 'build/reports/tests/runs'
        latest = max(summaries.glob('*/summary.json'), key=lambda path: path.stat().st_mtime_ns)
        summary = json.loads(latest.read_text())
        row = next(row for row in summary['rows'] if row['task'] == ':workbench:neoforge:runIsolatedClientTest')
        assert row['status'] == ('PASSED' if name == 'success' else 'FAILED'), row
        if name in ('success', 'assertion'):
            assert row['report'] and (latest.parent / row['report']).is_file(), row
        print('PASS', name, flush=True)
    print('Logs:', directory)


if __name__ == '__main__':
    main()
