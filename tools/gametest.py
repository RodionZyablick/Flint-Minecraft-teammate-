#!/usr/bin/env python3
"""Build Flint and play the scripted scenarios in a real Minecraft client.

python tools/gametest.py [--assets DIR] [--with-mods]
Opens small muted windows, two at a time, with throwaway worlds in build/gametest-N and closes them by itself.
--assets points at an existing Minecraft assets folder; without it the game runs without sounds.
"""
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import argparse
import json
import os
import platform
import shutil
import subprocess
import sys
import time

import build
from build import FABRIC, MC, ROOT, T

GROUPS = ('recovery,following,worlds', 'guarding,mining', 'talking,fishing,felling,looks', 'living')
# Popular mods want a newer loader than the oldest one Flint supports.
NEW_LOADER = '0.20.1'
SYSTEM = {'Windows': 'windows', 'Darwin': 'osx', 'Linux': 'linux'}[platform.system()]
ASM = '9.8'


def allowed(library):
    ok = 'rules' not in library
    for rule in library.get('rules', []):
        if rule.get('os', {}).get('name', SYSTEM) == SYSTEM:
            ok = rule['action'] == 'allow'
    return ok


def libraries():
    """Game libraries with natives, plus what Fabric Loader needs."""
    folder = T / 'client-libs'
    folder.mkdir(exist_ok=True)
    version = json.loads((T / 'version.json').read_text('utf-8'))
    wanted = {}
    for lib in filter(allowed, version['libraries']):
        art = lib['downloads']['artifact']
        if not lib['name'].startswith('org.ow2.asm:'):
            wanted[Path(art['path']).name] = (art['url'], art['sha1'])
    for name in ('asm', 'asm-analysis', 'asm-commons', 'asm-tree', 'asm-util'):
        wanted[f'{name}-{ASM}.jar'] = (f'{FABRIC.rsplit("/net/", 1)[0]}/org/ow2/asm/{name}/{ASM}/{name}-{ASM}.jar', None)
    with ThreadPoolExecutor(8) as pool:
        list(pool.map(lambda i: build.download(i[1][0], folder / i[0], i[1][1]), wanted.items()))
    return [folder / name for name in wanted], version['assetIndex']['id']


def loader(new):
    """Fabric Loader with the libraries it names."""
    if not new:
        return [T / 'fabric-loader.jar', T / 'sponge-mixin.jar', T / 'intermediary.jar']
    folder = T / f'loader-{NEW_LOADER}'
    folder.mkdir(exist_ok=True)
    maven = FABRIC.rsplit('/net/', 1)[0]
    build.download(f'https://meta.fabricmc.net/v2/versions/loader/{MC}/{NEW_LOADER}', folder / 'meta.json')
    wanted = {f'fabric-loader-{NEW_LOADER}.jar': (f'{FABRIC}/fabric-loader/{NEW_LOADER}/fabric-loader-{NEW_LOADER}.jar', None)}
    for lib in json.loads((folder / 'meta.json').read_text('utf-8'))['launcherMeta']['libraries']['common']:
        group, artifact, ver = lib['name'].split(':')
        jar = f'{artifact}-{ver}.jar'
        wanted[jar] = (f'{maven}/{group.replace(".", "/")}/{artifact}/{ver}/{jar}', lib.get('sha1'))
    with ThreadPoolExecutor(6) as pool:
        list(pool.map(lambda i: build.download(i[1][0], folder / i[0], i[1][1]), wanted.items()))
    return [*(folder / jar for jar in wanted), T / 'intermediary.jar']


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--assets', type=Path)
    parser.add_argument('--only', default='', help='comma-separated groups: recovery,following,worlds,guarding,mining,talking,fishing,felling,looks,living; or wild:SEED and stroll:SEED for a normal world')
    parser.add_argument('--with-mods', action='store_true', help='also load popular mods from Modrinth, see popular_mods.py')
    parser.add_argument('--pack', action='store_true', help='load exactly what tools/make_pack.py puts into the pack')
    parser.add_argument('--windows', type=int, default=2, help='how many games run at the same time')
    parser.add_argument('--timeout', type=int, default=240)
    opts = parser.parse_args()
    opts.with_mods |= opts.pack
    build.main()
    version = json.loads((ROOT / 'src/main/resources/fabric.mod.json').read_text('utf-8'))['version']
    name = f'flint-companion-{version}'
    test = ROOT / 'build/libs/flint-gametest.jar'
    build.compile_jar(ROOT / 'src/gametest/java', ROOT / 'src/gametest/resources', test, [ROOT / f'build/{name}-named.jar'])
    libs, index = libraries()
    if opts.with_mods:
        libs = [lib for lib in libs if not lib.name.startswith('asm')]
    libs += loader(opts.with_mods)
    mods = (ROOT / f'build/libs/{name}.jar', test, T / 'fabric-api.jar')
    if opts.pack:
        import make_pack
        mods = mods[:2] + tuple(make_pack.pack_mods())
    elif opts.with_mods:
        import popular_mods
        mods += tuple(popular_mods.fetch())
    groups = opts.only.split('/') if opts.only else GROUPS
    kind = 'compat' if opts.with_mods else 'gametest'
    with ThreadPoolExecutor(opts.windows) as pool:
        results = list(pool.map(lambda i: play(opts, mods, libs, index, groups[i], ROOT / f'build/{kind}-{i + 1}'), range(len(groups))))
    for text, _ in results:
        print(text)
    return 0 if all(ok for _, ok in results) else 1


def play(opts, mods, libs, index, only, run):
    shutil.rmtree(run, ignore_errors=True)
    (run / 'mods').mkdir(parents=True)
    for jar in mods:
        shutil.copy(jar, run / 'mods')
    (run / 'options.txt').write_text('\n'.join((
        'lang:ru_ru', 'pauseOnLostFocus:false', 'soundCategory_master:0.0', 'onboardAccessibility:false', 'narrator:0', 'maxFps:30',
        'renderDistance:5', 'simulationDistance:5', 'tutorialStep:none', 'skipMultiplayerWarning:true')) + '\n', 'utf-8')
    home = os.environ.get('JAVA_HOME')
    java = str(Path(home, 'bin', 'java')) if home else 'java'
    args = run / 'java.args'
    args.write_text('\n'.join('"' + str(x).replace('\\', '/') + '"' for x in (
        '-Xmx3g' if opts.with_mods else '-Xmx2g', f'-Dflint.test={only.split(":")[0]}', f'-Dflint.seed={only.partition(":")[2] or 1}', *(['-XstartOnFirstThread'] if SYSTEM == 'osx' else []), f'-Dfabric.gameJarPath={T / "mc-client.jar"}',
        '-cp', os.pathsep.join(map(str, libs)), 'net.fabricmc.loader.impl.launch.knot.KnotClient',
        '--username', 'FlintTester', '--version', MC, '--accessToken', '0', '--gameDir', run,
        '--assetsDir', opts.assets or run / 'assets', '--assetIndex', index, '--width', '640', '--height', '360')), 'utf-8')
    with open(run / 'game.log', 'w', encoding='utf-8') as log:
        game = subprocess.Popen([java, f'@{args}'], cwd=run, stdout=log, stderr=subprocess.STDOUT)
        end = time.monotonic() + opts.timeout
        while game.poll() is None:
            time.sleep(1)
            # The loader waits for a click on its error window; nobody is here to click.
            refused = 'Incompatible mods found' in (run / 'game.log').read_text('utf-8', 'replace')[:20000]
            if refused or time.monotonic() > end:
                print('Mods refused to load together' if refused else f'Timed out after {opts.timeout} s')
                game.kill()
                game.wait()
    report = run / 'flint-test-report.txt'
    if not report.is_file():
        return f'No report. See {run / "game.log"}', False
    text = report.read_text('utf-8')
    return text, 'RESULT PASS' in text


if __name__ == '__main__':
    sys.exit(main())
