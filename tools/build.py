#!/usr/bin/env python3
"""Fetch dependencies and build Flint on Windows, Linux or macOS.

Needs Python 3.9+ and Java 21 or newer: python tools/build.py
Uses the Java from JAVA_HOME when set, otherwise the one on PATH.
"""
from concurrent.futures import ThreadPoolExecutor
from hashlib import sha1
from pathlib import Path
from urllib.request import urlopen
from zipfile import ZIP_DEFLATED, ZipFile
import json
import os
import shutil
import subprocess

MC = '1.21.1'
ROOT = Path(__file__).resolve().parents[1]
T = ROOT / 'tools'
FABRIC = 'https://maven.fabricmc.net/net/fabricmc'
JARS = {
    'intermediary.jar': f'{FABRIC}/intermediary/{MC}/intermediary-{MC}-v2.jar',
    'yarn.jar': f'{FABRIC}/yarn/{MC}+build.3/yarn-{MC}+build.3-v2.jar',
    'tiny-remapper.jar': f'{FABRIC}/tiny-remapper/0.10.4/tiny-remapper-0.10.4-fat.jar',
    'fabric-loader.jar': f'{FABRIC}/fabric-loader/0.16.14/fabric-loader-0.16.14.jar',
    'sponge-mixin.jar': f'{FABRIC}/sponge-mixin/0.15.5+mixin.0.8.7/sponge-mixin-0.15.5+mixin.0.8.7.jar',
    'fabric-api.jar': f'{FABRIC}/fabric-api/fabric-api/0.116.7+{MC}/fabric-api-0.116.7+{MC}.jar',
    'ecj.jar': 'https://repo.maven.apache.org/maven2/org/eclipse/jdt/ecj/3.40.0/ecj-3.40.0.jar',
}
API_MODULES = ('rendering-v1', 'object-builder-api-v1', 'item-group-api-v1', 'api-base', 'resource-loader-v0',
               'events-interaction-v0', 'networking-api-v1', 'lifecycle-events-v1', 'message-api-v1', 'entity-events-v1')


def java(*args):
    home = os.environ.get('JAVA_HOME')
    exe = str(Path(home, 'bin', 'java')) if home else shutil.which('java')
    if not exe:
        raise SystemExit('Java 21+ not found. Install it or set JAVA_HOME.')
    subprocess.run([exe, '-Xmx1g', *map(str, args)], check=True, cwd=ROOT)


def download(url, path, digest=None):
    if not path.is_file():
        with urlopen(url, timeout=90) as response:
            data = response.read()
        tmp = path.with_name(path.name + '.tmp')
        tmp.write_bytes(data)
        tmp.replace(path)
    if digest and sha1(path.read_bytes()).hexdigest() != digest:
        path.unlink()
        raise SystemExit(f'Checksum mismatch: {path.name}. Run the build again.')


def extract(jar, prefix, target):
    """Copy files under prefix into one flat folder."""
    target.mkdir(parents=True, exist_ok=True)
    with ZipFile(jar) as z:
        for name in z.namelist():
            out = target / Path(name).name
            if name.startswith(prefix) and name.endswith('.jar') and not out.is_file():
                out.write_bytes(z.read(name))


def remap(source, target, mappings, frm, to, *classpath):
    """Write to a temporary name first, so an interrupted run is not mistaken for a finished one."""
    tmp = target.with_name('partial-' + target.name)
    tmp.unlink(missing_ok=True)
    java('-jar', T / 'tiny-remapper.jar', source, tmp, mappings, frm, to, *classpath)
    tmp.replace(target)


def fetch():
    manifest = T / 'versions.json'
    download('https://piston-meta.mojang.com/mc/game/version_manifest_v2.json', manifest)
    url = next(v['url'] for v in json.loads(manifest.read_text('utf-8'))['versions'] if v['id'] == MC)
    download(url, T / 'version.json')
    game = json.loads((T / 'version.json').read_text('utf-8'))['downloads']
    with ThreadPoolExecutor(6) as pool:
        jobs = [pool.submit(download, u, T / n) for n, u in JARS.items()]
        jobs += [pool.submit(download, game[k]['url'], T / f'mc-{k}.jar', game[k]['sha1']) for k in ('client', 'server')]
        for job in jobs:
            job.result()
    for name in ('intermediary', 'yarn'):
        with ZipFile(T / f'{name}.jar') as z:
            (T / f'{name}.tiny').write_bytes(z.read('mappings/mappings.tiny'))
    extract(T / 'mc-server.jar', 'META-INF/libraries/', T / 'libs')
    extract(T / 'fabric-api.jar', 'META-INF/jars/', T / 'api-intermediary')
    if not (T / 'mc-intermediary.jar').is_file():
        remap(T / 'mc-client.jar', T / 'mc-intermediary.jar', T / 'intermediary.tiny', 'official', 'intermediary')
    if not (T / 'mc-named.jar').is_file():
        remap(T / 'mc-intermediary.jar', T / 'mc-named.jar', T / 'yarn.tiny', 'intermediary', 'named')
    (T / 'api-named').mkdir(exist_ok=True)
    for module in API_MODULES:
        for jar in (T / 'api-intermediary').glob(f'fabric-{module}-*.jar'):
            if not (T / 'api-named' / jar.name).is_file():
                remap(jar, T / 'api-named' / jar.name, T / 'yarn.tiny', 'intermediary', 'named')


def compile_jar(sources, resources, out, extra=()):
    """Compile against named mappings, then remap to what Fabric Loader expects."""
    build = ROOT / 'build'
    classes = build / (out.stem + '-classes')
    shutil.rmtree(classes, ignore_errors=True)
    classes.mkdir(parents=True)
    out.parent.mkdir(parents=True, exist_ok=True)
    api = sorted((T / 'api-named').glob('*.jar'))
    cp = [T / 'mc-named.jar', T / 'fabric-loader.jar', T / 'sponge-mixin.jar', *sorted((T / 'libs').glob('*.jar')), *api, *extra]
    # An argument file avoids the Windows command-line length limit.
    args = build / (out.stem + '.args')
    lines = ['-21', '-nowarn', '-proc:none', '-encoding', 'UTF-8', '-cp', os.pathsep.join(map(str, cp)), '-d', str(classes),
             *map(str, sorted(sources.rglob('*.java')))]
    args.write_text('\n'.join('"' + x.replace('\\', '/') + '"' for x in lines), 'utf-8')
    java('-jar', T / 'ecj.jar', f'@{args}')
    named = build / (out.stem + '-named.jar')
    with ZipFile(named, 'w', ZIP_DEFLATED) as z:
        for root in filter(None, (classes, resources)):
            for p in sorted(root.rglob('*')):
                if p.is_file():
                    z.write(p, p.relative_to(root).as_posix())
    remap(named, out, T / 'yarn.tiny', 'named', 'intermediary', T / 'mc-named.jar', *api, *extra)
    return named


def main():
    fetch()
    resources = ROOT / 'src/main/resources'
    version = json.loads((resources / 'fabric.mod.json').read_text('utf-8'))['version']
    out = ROOT / 'build/libs' / f'flint-companion-{version}.jar'
    compile_jar(ROOT / 'src/main/java', resources, out)
    print(f'Built {out.relative_to(ROOT)}')


if __name__ == '__main__':
    main()
