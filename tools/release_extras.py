"""Add the standalone relay and tracked source to a six-client Pocket release."""
import hashlib
import io
import json
from pathlib import Path
import re
import subprocess
import zipfile

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'build/release'
MOD = 'src/main/resources/fabric.mod.json'


def sources():
    # Read committed bytes, independent of checkout line endings and untracked files.
    def git(*args, data=None):
        return subprocess.check_output(['git', *args], cwd=ROOT, input=data)

    records = git('ls-tree', '-rz', 'HEAD').rstrip(b'\0').split(b'\0')
    files = {}
    for record in records:
        header, name = record.split(b'\t', 1)
        mode, kind, oid = header.split()
        if kind != b'blob' or mode not in (b'100644', b'100755'):
            raise ValueError(f'Expected a tracked regular file: {name!r}')
        files[name.decode('utf-8')] = oid
    stream = io.BytesIO(git('cat-file', '--batch', data=b'\n'.join(files.values()) + b'\n'))
    for name, oid in files.items():
        key, kind, size = stream.readline().split()
        if key != oid or kind != b'blob':
            raise ValueError(f'Unexpected Git object for {name}')
        files[name] = stream.read(int(size))
        if stream.read(1) != b'\n':
            raise ValueError(f'Incomplete Git object for {name}')
    return files


def archive(files):
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, 'w') as out:
        for name in sorted(files):
            entry = zipfile.ZipInfo(name)  # Fixed ZIP epoch
            entry.create_system = 0
            out.writestr(entry, files[name], zipfile.ZIP_DEFLATED, compresslevel=8)
    with zipfile.ZipFile(buf) as check:
        if check.namelist() != sorted(files) or any(check.read(k) != v for k, v in files.items()):
            raise ValueError('Archive verification failed')
    return buf.getvalue()


def relay(version):
    with zipfile.ZipFile(ROOT / 'build/relay.jar') as jar:
        files = {name: jar.read(name) for name in jar.namelist()}
        if len(files) != len(jar.namelist()) or 'dev/pocket/Relay.class' not in files or \
                b'Main-Class: dev.pocket.Relay' not in files['META-INF/MANIFEST.MF'].splitlines():
            raise ValueError('Invalid standalone relay')
    guide = f"""# Pocket {version} · Legacy private relay

Use this only when hosting a private server for Pocket. Pocket Cloud users can skip it.
The host can read messages and see call media.

Extract this archive outside your mods folder. Use Java 25. From the extracted folder,
run `java -jar relay.jar add Alice` for each player, replacing Alice with their Minecraft
username. Share each token privately with its owner. Run `java -jar relay.jar serve`
for connections from this computer. Stop the relay before backing up `pocket-relay`.

For connections from other computers, follow the [TLS setup guide](https://github.com/willhw09-max/Minecraft-Phone-mod/blob/v{version}/RELAY.md).
"""
    return archive({'README.md': guide.encode('utf-8'), 'relay.jar': archive(files)})


def main():
    source = sources()
    version = json.loads(source[MOD])['version']
    if not re.fullmatch(r'\d+\.\d+\.\d+', version):
        raise ValueError('Expected a stable Pocket version')
    stem = f'Pocket-{version}'
    clients = {f'{stem}-mc{game}{suffix}.jar': (game, suffix == '')
               for game in ('1.20.1', '1.21.11', '26.3') for suffix in ('', '-slim')}
    sums = OUT / 'SHA256SUMS.txt'
    lines = sums.read_text('ascii').splitlines()
    hashes = {name: sha for sha, name in (line.split() for line in lines)}
    if len(lines) != 6 or hashes.keys() != clients.keys() or \
            {p.name for p in OUT.iterdir()} != set(clients) | {sums.name}:
        raise ValueError('Expected six client JARs and their checksums')
    for name, (game, full) in clients.items():
        with (OUT / name).open('rb') as f:
            if hashlib.file_digest(f, 'sha256').hexdigest() != hashes[name]:
                raise ValueError(f'Checksum mismatch: {name}')
        with zipfile.ZipFile(OUT / name) as jar:
            mod = json.loads(jar.read('fabric.mod.json'))
            bundled = 'assets/pocket/models/bundled-models.properties' in jar.namelist()
            if (mod['id'], mod['version'], mod['depends']['minecraft'], bundled) != ('pocket', version, game, full):
                raise ValueError(f'Wrong client or edition: {name}')
    for kind, data in [('relay', relay(version)), ('source', archive(source))]:
        path = OUT / f'{stem}-{kind}.zip'
        with path.open('xb') as dest:
            dest.write(data)
        if path.read_bytes() != data:
            raise ValueError(f'Failed to write {path.name}')
        lines.append(f'{hashlib.sha256(data).hexdigest()}  {path.name}')
        print(lines[-1])
    sums.write_text('\n'.join(lines) + '\n', encoding='ascii', newline='\n')


if __name__ == '__main__':
    main()
