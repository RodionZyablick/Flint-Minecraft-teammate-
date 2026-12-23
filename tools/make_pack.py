#!/usr/bin/env python3
"""Make one file that Prism Launcher and Modrinth App can import: Fabric, Flint and tested mods.

python tools/make_pack.py [--name NAME]
The pack only lists where to get the other mods on Modrinth; Flint itself is inside.
"""
from urllib.request import Request, urlopen
from zipfile import ZIP_DEFLATED, ZipFile
import argparse
import hashlib
import json

import popular_mods
from build import MC, ROOT, T
from gametest import NEW_LOADER

# Things a new player simply enjoys: speed, a map, recipes, hints. Nothing that changes the rules of the game.
WANTED = '''sodium iris lithium ferrite-core entityculling immediatelyfast modernfix modmenu cloth-config
jei jade appleskin mouse-tweaks clumps xaeros-minimap xaeros-world-map 3dskinlayers not-enough-animations
lambdynamiclights'''.split()


def pack_mods():
    """Local copies of the pack's mods and their libraries, Fabric API included."""
    return [*popular_mods.fetch(WANTED, 'pack-mods'), T / 'fabric-api.jar']


def entries(files):
    local = {hashlib.sha512(f.read_bytes()).hexdigest(): f for f in files}
    body = json.dumps({'hashes': list(local), 'algorithm': 'sha512'}).encode()
    request = Request(popular_mods.API + '/version_files', body,
                      {'User-Agent': 'flint-compat-test', 'Content-Type': 'application/json'})
    with urlopen(request, timeout=60) as reply:
        known = json.load(reply)
    for digest, file in local.items():
        if digest not in known:
            raise SystemExit(f'{file.name} is not on Modrinth')
        remote = next(f for f in known[digest]['files'] if f['hashes']['sha512'] == digest)
        yield {'path': 'mods/' + remote['filename'], 'hashes': {k: remote['hashes'][k] for k in ('sha1', 'sha512')},
               'env': {'client': 'required', 'server': 'unsupported'},
               'downloads': [remote['url']], 'fileSize': remote['size']}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--name', default='Flint')
    opts = parser.parse_args()
    version = json.loads((ROOT / 'src/main/resources/fabric.mod.json').read_text('utf-8'))['version']
    jar = ROOT / f'dist/flint-companion-{version}.jar'
    index = {'formatVersion': 1, 'game': 'minecraft', 'versionId': version, 'name': opts.name,
             'summary': 'Flint, a cat companion, with a map, recipes and smooth graphics.',
             'files': sorted(entries(pack_mods()), key=lambda f: f['path']),
             'dependencies': {'minecraft': MC, 'fabric-loader': NEW_LOADER}}
    out = ROOT / f'dist/Flint-{version}.mrpack'
    with ZipFile(out, 'w', ZIP_DEFLATED) as z:
        z.writestr('modrinth.index.json', json.dumps(index, ensure_ascii=False, indent=1))
        z.write(jar, 'overrides/mods/' + jar.name)
        # Used only on the first start; the player can change everything later.
        z.writestr('overrides/options.txt', 'lang:ru_ru\ntutorialStep:none\nonboardAccessibility:false\n')
    print(f'{out.relative_to(ROOT)}: {len(index["files"])} mods + Flint')


if __name__ == '__main__':
    main()
