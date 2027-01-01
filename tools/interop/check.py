"""Test Pocket calls and messages using two client JARs and disposable identities."""
from pathlib import Path
import argparse, json, os, shutil, subprocess, tempfile, zipfile

here = Path(__file__).resolve().parent
root = here.parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('host', type=Path)
parser.add_argument('guest', type=Path)

def version(path):
    with zipfile.ZipFile(path) as jar:
        mod = json.loads(jar.read('fabric.mod.json'))
        if mod['id'] != 'pocket' or mod['version'] != '1.11.4-allowance.2':
            raise ValueError('Expected Pocket 1.11.4-allowance.2')
        return mod['depends']['minecraft']

def tool(name):
    if os.getenv('JAVA_HOME'):
        return Path(os.environ['JAVA_HOME']) / 'bin' / (name + ('.exe' if os.name == 'nt' else ''))
    if resolved := shutil.which(name):
        return resolved
    raise FileNotFoundError(name)

if __name__ == '__main__':
    args = parser.parse_args()
    a, b = args.host.resolve(strict=True), args.guest.resolve(strict=True)
    va, vb = version(a), version(b)
    with tempfile.TemporaryDirectory(prefix='pocket-interop-') as temp:
        base = Path(temp)
        classes = base / 'classes'
        classes.mkdir()
        home = base / 'home'
        home.mkdir()
        env = os.environ.copy()
        env.pop('CLASSPATH', None)
        opts = ['-Djava.awt.headless=true', '-Djava.io.tmpdir='+str(base), '-Duser.home='+str(home)]
        def run(*cmd):
            subprocess.run(cmd, cwd=base, env=env, timeout=95, check=True)
        run(tool('javac'), '-encoding', 'UTF-8', '-proc:none', '-cp', a, '-d', classes,
            *sorted(here.glob('*.java')), root/'src/test/java/dev/pocket/CloudMediaTest.java')
        run(tool('java'), *opts, '-cp', classes, 'InteropRun', classes, a, b)
        run(tool('java'), *opts, '-cp', str(classes)+os.pathsep+str(a), 'dev.pocket.PortsRelayTest', va, b, vb)
