"""Validate the local BOP override in disposable Gradle builds without launching Minecraft."""
from pathlib import Path
import os
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[4]


def main():
    source = Path(sys.argv[1]).resolve()
    scratch = ROOT / 'tmp/bop-dependency-regression'
    scratch.mkdir(parents=True, exist_ok=True)
    fixture = Path(tempfile.mkdtemp(dir=scratch))
    jars = fixture / 'jars'
    jars.mkdir()
    for jar in source.glob('*.jar'):
        shutil.copy2(jar, jars / jar.name)
    (fixture / 'settings.gradle').write_text("rootProject.name = 'bop-dependency-check'\n")
    script = (ROOT / 'gradle/bop-test-dependencies.gradle').as_posix()
    (fixture / 'build.gradle').write_text("apply from: '" + script + "'\n")

    def run(name, task, expected, success):
        command = [str(ROOT / ('gradlew.bat' if os.name == 'nt' else 'gradlew')), '-p', str(fixture), task,
                   '-PbopTestJarsDir=' + str(jars), '--console=plain']
        result = subprocess.run(command, capture_output=True, text=True, timeout=120)
        output = result.stdout + result.stderr
        (fixture / (name + '.log')).write_text(output)
        assert (result.returncode == 0) == success, (name, output)
        assert expected in output, (name, output)
        print('PASS', name, flush=True)

    run('valid', 'validateBopTestDependencies', 'BOP test dependency:', True)
    first = next(jars.glob('*.jar'))
    original = first.read_bytes()
    first.unlink()
    run('missing', 'validateBopTestDependencies', 'require exactly', False)
    first.write_bytes(original)
    extra = jars / 'extra.jar'
    extra.write_bytes(original)
    run('extra', 'validateBopTestDependencies', 'require exactly', False)
    extra.unlink()
    first.write_bytes(original + b'changed')
    run('changed', 'validateBopTestDependencies', 'checksum mismatch', False)
    run('lazy', 'help', 'BUILD SUCCESSFUL', True)
    print('Logs:', fixture)


if __name__ == '__main__':
    main()
