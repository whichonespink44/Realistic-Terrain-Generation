"""Exercise the client/server process owner without opening Minecraft."""
from pathlib import Path
import ctypes
import os
import shutil
import subprocess
import sys
import tempfile
import uuid
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[4]


def alive(pid):
    if os.name != 'nt':
        try:
            os.kill(pid, 0)
            return True
        except ProcessLookupError:
            return False
    kernel = ctypes.WinDLL('kernel32', use_last_error=True)
    kernel.OpenProcess.restype = ctypes.c_void_p
    kernel.WaitForSingleObject.argtypes = [ctypes.c_void_p, ctypes.c_ulong]
    kernel.CloseHandle.argtypes = [ctypes.c_void_p]
    handle = kernel.OpenProcess(0x100000, False, pid)
    if not handle:
        return False
    try:
        return kernel.WaitForSingleObject(handle, 0) == 258
    finally:
        kernel.CloseHandle(handle)


def escape(value):
    return str(value).encode('unicode_escape').decode('ascii').replace(':', '\\:').replace('=', '\\=')


def main():
    scratch = ROOT / 'tmp/client-server-regression'
    scratch.mkdir(parents=True, exist_ok=True)
    directory = Path(tempfile.mkdtemp(prefix='run-', dir=scratch))
    script = directory / 'child.py'
    script.write_text('''from pathlib import Path
import sys, time
root, token, mode, side = sys.argv[1:]
root = Path(root)
def signal(name, value=''):
    temporary = root / (name + '.tmp')
    temporary.write_text(token + '\\n' + value, newline='\\n')
    temporary.replace(root / name)
if side == 'server':
    if mode == 'server-fail':
        sys.exit(3)
    if mode == 'server-timeout':
        time.sleep(60)
    signal('ready', '12345')
    sys.stdin.readline()
    if mode != 'missing-stop':
        signal('server-stopped')
else:
    if mode == 'client-exit':
        sys.exit(0)
    if mode == 'client-timeout':
        time.sleep(60)
    if mode == 'stale-signal':
        token = 'old-invocation'
    for i in range(6):
        signal('client-' + str(i))
        time.sleep(.05)
    if mode == 'client-fail':
        sys.exit(5)
''', encoding='utf-8')
    java = Path(os.environ['JAVA_HOME']) / 'bin/java.exe' if os.name == 'nt' and 'JAVA_HOME' in os.environ else shutil.which('java')
    for mode in ['success', 'server-fail', 'server-timeout', 'client-exit', 'client-timeout',
                 'stale-signal', 'client-fail', 'missing-stop']:
        fixture = directory / mode
        fixture.mkdir()
        token = str(uuid.uuid4())
        for side in ['server', 'client']:
            (fixture / side).mkdir()
            command = [sys.executable, str(script), str(fixture), token, mode, side]
            lines = ['count=' + str(len(command))]
            lines += ['arg.' + str(i) + '=' + escape(value) for i, value in enumerate(command)]
            (fixture / (side + '.properties')).write_text('\n'.join(lines), encoding='ascii')
        with (fixture / 'runner.log').open('w') as log:
            result = subprocess.run([str(java), '-cp', str(ROOT / 'neoforge/build/classes/java/gameTest'),
                'com.whichonespink.rtg.test.ClientServerCheck', str(fixture), token,
                str(fixture / 'index.html'), str(fixture / 'result.xml'), '3'],
                stdout=log, stderr=subprocess.STDOUT, timeout=30)
        assert (result.returncode == 0) == (mode == 'success'), fixture
        expected = {
            'server-fail': 'Server exited before ready',
            'server-timeout': 'Timed out waiting for ready',
            'client-exit': 'Client exited before client-0',
            'client-timeout': 'Timed out waiting for client-0',
            'stale-signal': 'Invalid invocation in client-0',
            'client-fail': 'Client exited with 5',
            'missing-stop': 'server-stopped',
        }
        if mode != 'success':
            assert expected[mode] in (fixture / 'runner.log').read_text(), fixture
        report = ET.parse(fixture / 'result.xml')
        assert bool(report.findall('.//failure')) == (mode != 'success'), fixture
        for pid in fixture.glob('*.pid'):
            assert not alive(int(pid.read_text())), ('Child still running', pid)
        print('PASS', mode, flush=True)
    print('Logs:', directory)


if __name__ == '__main__':
    main()
