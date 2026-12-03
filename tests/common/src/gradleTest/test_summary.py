"""Exercise the combined summary against disposable Gradle builds, without starting Minecraft."""
from pathlib import Path
import json
import os
import subprocess
import tempfile
import time

ROOT = Path(__file__).resolve().parents[4]
WRAPPER = ROOT / ('gradlew.bat' if os.name == 'nt' else 'gradlew')


def main():
    scratch = ROOT / 'tmp' / 'test-summary-regression'
    scratch.mkdir(parents=True, exist_ok=True)
    fixture = Path(tempfile.mkdtemp(prefix='run-', dir=scratch))
    (fixture / 'neoforge').mkdir()
    (fixture / 'settings.gradle').write_text("rootProject.name = 'summary-fixture'\ninclude 'fabric', 'neoforge'\n")
    (fixture / 'build.gradle').write_text(r'''
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property

@CacheableTask
abstract class FixtureCheck extends DefaultTask {
    @Input abstract Property<String> getValue()
    @OutputFile abstract RegularFileProperty getOutput()
    @TaskAction void checkFixture() { output.get().asFile.text = value.get() }
}
project(':fabric') {
    apply plugin: 'java'
    tasks.register('verifyConfigFoundation', JavaExec) {
        dependsOn 'classes'
        classpath = sourceSets.main.runtimeClasspath
        mainClass = 'Fixture'
        systemProperty 'fixture.report', layout.buildDirectory.file('reports/config-foundation/index.html').get().asFile.absolutePath
        systemProperty 'fixture.release', rootProject.file('release').absolutePath
        args rootProject.findProperty('fixtureFail') ?: 'false', rootProject.findProperty('fixturePause') ?: 'false'
        onlyIf { !rootProject.hasProperty('fixtureSkip') }
    }
    tasks.register('verifyApprovedDefaults', FixtureCheck) {
        value = 'stable'
        output = layout.buildDirectory.file('cached.txt')
    }
}
project(':neoforge') {
    apply plugin: 'java'
    tasks.register('compileGameTestJava', JavaCompile) {
        source fileTree('absent')
        classpath = files()
        destinationDirectory = layout.buildDirectory.dir('empty-classes')
    }
}
tasks.register('test-config') { dependsOn ':fabric:verifyConfigFoundation' }
tasks.register('test-also-config') { dependsOn ':fabric:verifyConfigFoundation' }
apply from: file(providers.gradleProperty('rtgRoot').get() + '/gradle/test-summary.gradle')
''')
    source = fixture / 'fabric/src/main/java/Fixture.java'
    source.parent.mkdir(parents=True)
    java = r'''
import java.nio.file.Files;
import java.nio.file.Path;
public class Fixture {
    public static void main(String[] args) throws Exception {
        Path report = Path.of(System.getProperty("fixture.report"));
        Files.createDirectories(report.getParent());
        Files.writeString(report, "<meta name='rtg-test-run' content='" + System.getProperty("rtg.tests.runId") + "'>fixture");
        System.out.println("FIXTURE_EXECUTED");
        if (Boolean.parseBoolean(args[1])) {
            Path release = Path.of(System.getProperty("fixture.release"));
            while (!Files.exists(release)) Thread.sleep(50);
        }
        if (Boolean.parseBoolean(args[0])) throw new AssertionError("Expected fixture failure <&>");
    }
}
'''
    source.write_text(java)
    counter = 0

    def command(*args):
        return [str(WRAPPER), '-p', str(fixture), '--offline', '--console=plain',
                '-PrtgRoot=' + str(ROOT), *args]

    def snapshot():
        runs = fixture / 'build/reports/tests/runs'
        paths = list(runs.glob('*/summary.json'))
        assert paths, 'No run snapshot'
        return json.loads(max(paths, key=lambda p: p.stat().st_mtime_ns).read_text())

    def row(data, task):
        return next(item for item in data['rows'] if item['task'] == task)

    def run(*args, failure=False):
        nonlocal counter
        counter += 1
        result = subprocess.run(command(*args), cwd=ROOT, text=True, stdout=subprocess.PIPE,
                                stderr=subprocess.STDOUT, timeout=120)
        (fixture / f'run-{counter}.log').write_text(result.stdout)
        assert (result.returncode != 0) == failure, result.stdout
        return snapshot(), result.stdout

    selected = ':fabric:verifyConfigFoundation'
    data, output = run('test-config', 'test-also-config', ':neoforge:compileGameTestJava')
    assert data['status'] == 'COMPLETE'
    assert output.count('FIXTURE_EXECUTED') == 1
    assert row(data, selected)['status'] == 'PASSED' and row(data, selected)['report']
    assert row(data, ':fabric:runClientGameTest')['status'] == 'NOT SELECTED'
    assert row(data, ':neoforge:compileGameTestJava')['status'] == 'NO SOURCE'
    copied = fixture / 'build/reports/tests/runs' / data['runId'] / row(data, selected)['report']
    assert data['runId'] in copied.read_text()

    data, _ = run('test-config', '-PfixtureFail=true', failure=True)
    assert data['status'] == 'FAILED' and row(data, selected)['status'] == 'FAILED'
    assert row(data, selected)['report'], 'Current failure report should be available'

    source.write_text(java + '\ninvalid java\n')
    data, _ = run('test-config', failure=True)
    assert data['status'] == 'FAILED' and row(data, selected)['status'] == 'NOT REACHED'
    assert not row(data, selected)['report'], 'Old detailed report must not be linked'
    assert any(item['task'] == ':fabric:compileJava' for item in data['failures'])
    source.write_text(java)

    data, _ = run('test-config', '-PfixtureSkip=true')
    assert row(data, selected)['status'] == 'SKIPPED' and not row(data, selected)['report']

    run(':fabric:verifyApprovedDefaults', '--build-cache')
    data, _ = run(':fabric:verifyApprovedDefaults', '--build-cache')
    assert row(data, ':fabric:verifyApprovedDefaults')['status'] == 'UP-TO-DATE'
    (fixture / 'fabric/build/cached.txt').unlink()
    data, _ = run(':fabric:verifyApprovedDefaults', '--build-cache')
    assert row(data, ':fabric:verifyApprovedDefaults')['status'] == 'FROM CACHE'

    previous = (fixture / 'build/reports/tests/index.html').read_bytes()
    run('test-config', '--dry-run')
    assert (fixture / 'build/reports/tests/index.html').read_bytes() == previous

    latest = fixture / 'build/reports/tests/index.html'
    latest.unlink()
    latest.mkdir()
    (latest / 'blocked').write_text('report-write fixture')
    data, output = run('test-config', failure=True)
    assert data['reportingErrors'] and row(data, selected)['status'] == 'PASSED'
    data, output = run('test-config', '-PfixtureFail=true', failure=True)
    assert row(data, selected)['status'] == 'FAILED' and data['reportingErrors']
    assert 'Expected fixture failure' in output
    assert "Failed to stop service 'rtgTestSummary'" not in output
    (latest / 'blocked').unlink()
    latest.rmdir()

    previous_id = snapshot()['runId']
    with (fixture / 'paused.log').open('w') as log:
        process = subprocess.Popen(command('test-config', '-PfixturePause=true'), cwd=ROOT,
                                   stdout=log, stderr=subprocess.STDOUT)
        try:
            deadline = time.monotonic() + 60
            while time.monotonic() < deadline:
                data = snapshot()
                if data['runId'] != previous_id:
                    assert data['status'] == 'INCOMPLETE'
                    assert row(data, selected)['status'] == 'PENDING'
                    break
                time.sleep(.1)
            else:
                raise AssertionError('No initial incomplete snapshot')
        finally:
            (fixture / 'release').write_text('continue')
            assert process.wait(timeout=90) == 0
    assert snapshot()['status'] == 'COMPLETE'
    print('Summary regressions passed: selection, overlap, failure, prerequisites, stale reports, skips, cache, dry run, reporting errors and incomplete snapshots.')
    print('Fixtures and logs: ' + str(fixture))


if __name__ == '__main__':
    main()
