"""Build Pocket release archives from fresh compiler outputs and pinned model data."""
from datetime import datetime
from pathlib import Path
from urllib.request import urlopen
import argparse
import hashlib
import json
import re
import shutil
import struct
import sys
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
import bundle_models as models

PLAN = ROOT / 'tools/packaging'
VERSION = json.loads((ROOT / 'src/main/resources/fabric.mod.json').read_bytes())['version']
if not re.fullmatch(r'\d+\.\d+\.\d+', VERSION):
    raise ValueError('Expected a stable version')
GAMES = ('1.20.1', '1.21.11', '26.3')
LEGACY = VERSION == '1.11.0'
LOCK = dict(line.split()[::-1] for line in
            (PLAN / '1.11.0/SHA256SUMS.txt').read_text().splitlines())


def digest(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def check(path):
    result = digest(path)
    print(result, path.name, flush=True)
    if LEGACY and LOCK[path.name] != result:
        raise ValueError('Rebuilt bytes differ from the published release: ' + path.name)
    return result


def historical_text(name, style, content):
    # Preserve three original formatting conventions lost during Git normalization.
    if style == '-':
        return content
    data = content.replace(b'\r\n', b'\n')
    if name == 'assets/pocket/emoji/LICENSE':
        line = b'fonts, including any derivative works, can be bundled, embedded,'
        return data.replace(line + b'\n', line + b' \n')
    if name in ('assets/pocket/Pocket-Builder.html', 'assets/pocket/lang/en_us.json'):
        return data.removesuffix(b'\n') + b'\r\n'
    return data.replace(b'\n', b'\r\n') if style == 'CRLF' else data


class JavaEntry(zipfile.ZipInfo):
    """The original Java writer set the UTF-8 bit on compressed entries."""
    def _encodeFilenameFlags(self):
        return self.filename.encode('utf-8'), self.flag_bits | 0x800


def historical_zip(archive, out, game):
    # Only order, timestamp and newline metadata come from the packing list.
    # Every executable byte must come from the new compilation.
    entries = (PLAN / VERSION / (game + '.txt')).read_text().splitlines()
    remaining = set(archive.namelist())
    port = game != '26.3'
    for record in entries:
        stamp, *fields = record.split()
        style, name = fields[-2:]
        if name.endswith('/') and name not in remaining:
            data = b''
        else:
            remaining.remove(name)
            data = historical_text(name, style, archive.read(name))
        packed = port and not name.endswith('/')
        kind = JavaEntry if packed else zipfile.ZipInfo
        info = kind(name, datetime.strptime(stamp, '%Y%m%d%H%M%S').timetuple()[:6])
        info.create_system = 0
        if port:
            info.extra = struct.pack('<HHIHHQQQ', 10, 32, 0, 1, 24, *([int(fields[0])] * 3))
            if not packed:
                info.create_version = info.extract_version = 10
            # Non-seekable mode uses Java's trailing ZIP data descriptors.
            out._seekable = not packed
        elif name != 'META-INF/MANIFEST.MF':
            info.external_attr = 0o100666 << 16
        method = zipfile.ZIP_STORED if name.endswith('/') else zipfile.ZIP_DEFLATED
        out.writestr(info, data, compress_type=method, compresslevel=6 if port else 8)
        if port:
            info.external_attr = 0
    out._seekable = True
    if remaining:
        raise ValueError('Unaccounted compiler output: ' + repr(remaining))


def build_slim(src, dest, game):
    with zipfile.ZipFile(src) as archive, zipfile.ZipFile(dest, 'x') as out:
        names = archive.namelist()
        if len(names) != len(set(names)) or not any(n.endswith('.class') for n in names):
            raise ValueError('Unexpected compiler archive')
        mod = json.loads(archive.read('fabric.mod.json'))
        if (mod['id'], mod['version'], mod['depends']['minecraft']) != ('pocket', VERSION, game):
            raise ValueError('Wrong mod, version or game')
        if LEGACY:
            historical_zip(archive, out, game)
        else:
            for name in sorted(names):
                if name.endswith('/'):
                    continue
                info = zipfile.ZipInfo(name)
                info.create_system = 0
                out.writestr(info, archive.read(name), zipfile.ZIP_DEFLATED, compresslevel=8)


def fetch_models(folder, local_store):
    blobs = [(name, sha, size) for tag, name, sha, size in models.MODELS.values()]
    blobs.extend([('LICENSE-Qwen2.5.txt', *models.LICENSE),
                  ('upstream-template.txt', *models.TEMPLATE),
                  ('upstream-system.txt', *models.SYSTEM)])
    files = {}
    for name, sha, size in blobs:
        if local_store:
            target = models.verified(local_store, sha, size)
        else:
            target = folder / name
            print('Fetching pinned model data', name, flush=True)
            url = 'https://registry.ollama.ai/v2/library/qwen2.5/blobs/sha256:' + sha
            with urlopen(url, timeout=150) as response, target.open('xb') as file:
                shutil.copyfileobj(response, file, 1024 * 1024)
        if target.stat().st_size != size or digest(target) != sha:
            raise ValueError('Invalid model data: ' + name)
        files[name] = target
    for name in ('upstream-manifest-0.5b.json', 'upstream-manifest-1.5b.json',
                 'bundled-models.properties', 'MODEL-NOTICE.txt'):
        files[name] = PLAN / 'qwen2.5' / name
    return files


def build_full(slim, full, files):
    shutil.copyfile(slim, full)
    with zipfile.ZipFile(full, 'a') as out:
        for name, path in files.items():
            info = zipfile.ZipInfo(models.PREFIX + name)
            info.create_system = 0
            info.file_size = path.stat().st_size
            with path.open('rb') as src, out.open(info, 'w') as dest:
                shutil.copyfileobj(src, dest, 1024 * 1024)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--build', type=Path, default=ROOT / 'build')
    parser.add_argument('--out', type=Path, default=ROOT / 'build/release')
    parser.add_argument('--model-store', type=Path)
    parser.add_argument('--slim-only', action='store_true')
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    if any(args.out.iterdir()):
        raise ValueError('Use an empty release directory')
    results = {}
    pairs = []
    for game in GAMES:
        stem = 'Pocket-' + VERSION
        filename = stem + '-mc' + game
        src = args.build / ((stem if game == '26.3' else filename) + '.jar')
        slim = args.out / (filename + '-slim.jar')
        build_slim(src, slim, game)
        results[slim.name] = check(slim)
        pairs.append((slim, args.out / (filename + '.jar')))
    if not args.slim_only:
        with tempfile.TemporaryDirectory() as temp:
            files = fetch_models(Path(temp), args.model_store)
            for slim, full in pairs:
                build_full(slim, full, files)
                results[full.name] = check(full)
    (args.out / 'SHA256SUMS.txt').write_text(
        ''.join(f'{results[name]}  {name}\n' for name in sorted(results)),
        encoding='ascii', newline='\n')


if __name__ == '__main__':
    main()
