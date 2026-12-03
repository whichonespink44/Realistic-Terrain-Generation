"""Validate isolated single-player failure, timeout and successful completion with real Minecraft launches."""
from pathlib import Path
import os
import subprocess
import tempfile
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[4]


def main():
    scratch = ROOT / 'tmp/singleplayer-regression'
    scratch.mkdir(parents=True, exist_ok=True)
    directory = Path(tempfile.mkdtemp(prefix='run-', dir=scratch))
    wrapper = ROOT / ('gradlew.bat' if os.name == 'nt' else 'gradlew')
    cases = {
        'screenshot-failure': '''
            module.tasks.named('prepareIsolatedSingleplayerTest') {
                doLast {
                    def location = module.neoForge.runs.isolatedSingleplayerTest.gameDirectory.get().asFile
                    new File(location, 'screenshots').text = 'Deliberate screenshot write failure'
                }
            }
        ''',
        'timeout': "module.tasks.named('runIsolatedSingleplayerTest') { timeout = java.time.Duration.ofSeconds(1) }",
        'success': '',
    }
    for name, mutation in cases.items():
        init = directory / (name + '.gradle')
        init.write_text("gradle.projectsEvaluated {\n def module = gradle.rootProject.project(':neoforge')\n" +
                        mutation + '\n}\n', encoding='utf-8')
        log = directory / (name + '.log')
        with log.open('w', encoding='utf-8') as output:
            result = subprocess.run([str(wrapper), 'test-neoforge-singleplayer', '--offline', '--console=plain',
                                     '-I', str(init)], cwd=ROOT, stdout=output, stderr=subprocess.STDOUT, timeout=360)
        text = log.read_text(encoding='utf-8')
        assert (result.returncode == 0) == (name == 'success'), log
        if name == 'screenshot-failure':
            report = ET.parse(ROOT / 'neoforge/build/test-results/singleplayer-test/TEST-singleplayer.xml')
            failed = [case for case in report.findall('.//testcase') if case.find('failure') is not None]
            assert len(failed) == 1 and failed[0].get('name') == 'Screenshot metadata', log
            assert 'PASS  Config editing' in text and 'PASS  Resource reload' in text, log
        elif name == 'timeout':
            assert 'Timeout has been exceeded' in text, log
        else:
            assert 'NeoForge single-player: 14 groups passed' in text, log
        print('PASS', name, flush=True)
    print('Logs:', directory)


if __name__ == '__main__':
    main()
