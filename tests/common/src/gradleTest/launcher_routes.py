"""Check retired NeoForge launch routes without starting Minecraft."""
from pathlib import Path
import os
import subprocess
import tempfile
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[4]
WRAPPER = ROOT / ('gradlew.bat' if os.name == 'nt' else 'gradlew')


def main():
    scratch = ROOT / 'tmp' / 'launcher-route-regression'
    scratch.mkdir(parents=True, exist_ok=True)
    directory = Path(tempfile.mkdtemp(prefix='run-', dir=scratch))

    def run(name, arguments, success=True):
        log = directory / (name + '.log')
        with log.open('w', encoding='utf-8') as output:
            result = subprocess.run([str(WRAPPER), '--offline', '--console=plain'] + arguments,
                                    cwd=ROOT, stdout=output, stderr=subprocess.STDOUT, timeout=180)
        text = log.read_text(encoding='utf-8')
        assert (result.returncode == 0) == success, log
        return text

    flags = ['neoforgeBopAudit', 'neoforgeSingleplayerAudit', 'neoforgeClientParityAudit',
             'neoforgeClimateAudit', 'workbenchInWorldAudit', 'workbenchAuditRun']
    for flag in flags:
        text = run(flag, ['help', '-P' + flag], False)
        assert '-P' + flag + ' has been retired. Use test-' in text, flag
        print('PASS retired flag', flag, flush=True)

    init = directory / 'routes.gradle'
    init.write_text("""gradle.projectsEvaluated {
        [':neoforge', ':workbench:neoforge'].each { path ->
            def module = gradle.rootProject.project(path)
            ['runSmokeServer', 'runSmokeClient'].each { name ->
                assert module.tasks.findByName(name) == null
            }
            assert module.tasks.findByName('runClient') != null
            assert module.tasks.findByName('runServer') != null
        }
    }
""", encoding='utf-8')
    tasks = ['test-neoforge-server', 'test-neoforge-client', 'test-neoforge-singleplayer',
             'test-neoforge-climate-sync', 'test-neoforge-bop-server', 'test-neoforge-bop-singleplayer',
             'test-workbench-neoforge-server', 'test-workbench-neoforge-client',
             'test-workbench-neoforge-inworld', 'test-workbench-neoforge-bop-inworld']
    run('replacements', tasks + ['--dry-run', '-I', str(init)])
    print('PASS replacement task graph and removed launchers', flush=True)
    for loader in ['Fabric', 'NeoForge', 'Forge']:
        for authoring in [False, True]:
            name = ('RTG + Workbench' if authoring else 'RTG') + ' (' + loader + ')'
            profile = ET.parse(ROOT / '.run' / (name + '.run.xml'))
            options = profile.findall('.//option[@name="taskNames"]/list/option')
            arguments = [option.attrib['value'] for option in options]
            parameters = profile.find('.//option[@name="scriptParameters"]').attrib['value']
            arguments += parameters.split() + ['--dry-run']
            run(loader + ('-workbench' if authoring else '-runtime'), arguments)
            print('PASS launch route', name, flush=True)
    print('Logs:', directory)


if __name__ == '__main__':
    main()
