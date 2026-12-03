"""Check the isolated NeoForge server runner, including deliberate failure and timeout cases."""
from pathlib import Path
import json
import os
import subprocess
import tempfile
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[4]
WRAPPER = ROOT / ('gradlew.bat' if os.name == 'nt' else 'gradlew')


def main():
    scratch = ROOT / 'tmp' / 'neoforge-server-regression'
    scratch.mkdir(parents=True, exist_ok=True)
    directory = Path(tempfile.mkdtemp(prefix='run-', dir=scratch))
    cases = {
        'assertion': '''
            task.doFirst {
                def properties = new File(gradle.rootProject.project(':neoforge').neoForge.runs.isolatedServerTest.gameDirectory.get().asFile, 'server.properties')
                properties.text = properties.text.replace('level-type=rtg:rtg', 'level-type=minecraft:normal')
            }
        ''',
        'missing-confirmation': '''
            gradle.rootProject.project(':neoforge').neoForge.runs.isolatedServerTest.systemProperty('rtg.test.invocation', 'wrong-invocation')
        ''',
        'timeout': 'task.timeout = java.time.Duration.ofSeconds(1)',
        'success': '',
    }
    for name, mutation in cases.items():
        init = directory / (name + '.gradle')
        init.write_text('''gradle.projectsEvaluated {
            def task = gradle.rootProject.project(':neoforge').tasks.getByName('runIsolatedServerTest')
        ''' + mutation + '\n}\n', encoding='utf-8')
        log = directory / (name + '.log')
        with log.open('w', encoding='utf-8') as output:
            result = subprocess.run([str(WRAPPER), 'test-neoforge-server', '--offline', '--console=plain',
                                     '-I', str(init)], cwd=ROOT, stdout=output, stderr=subprocess.STDOUT,
                                    timeout=420)
        text = log.read_text(encoding='utf-8')
        assert (result.returncode == 0) == (name == 'success'), (name, log)
        if name == 'assertion':
            assert 'AssertionError: RTG generator loaded' in text, log
            report = ET.parse(ROOT / 'neoforge/build/test-results/server-test/TEST-server.xml')
            assert report.findall('.//failure'), log
        elif name == 'missing-confirmation':
            assert 'without completing its checks and shutdown' in text, log
        elif name == 'timeout':
            assert 'Timeout has been exceeded' in text, log
        else:
            assert 'NeoForge dedicated server: 8 groups passed' in text, log
        summaries = ROOT / 'build/reports/tests/runs'
        latest = max(summaries.glob('*/summary.json'), key=lambda path: path.stat().st_mtime_ns)
        summary = json.loads(latest.read_text())
        row = next(row for row in summary['rows'] if row['task'] == ':neoforge:runIsolatedServerTest')
        assert row['status'] == ('PASSED' if name == 'success' else 'FAILED'), row
        if name in ('success', 'assertion'):
            assert row['report'] and (latest.parent / row['report']).is_file(), row
        print('PASS', name, flush=True)
    print('Logs:', directory)


if __name__ == '__main__':
    main()
