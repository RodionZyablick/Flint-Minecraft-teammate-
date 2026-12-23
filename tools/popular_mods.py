#!/usr/bin/env python3
"""Fetch popular Fabric mods from Modrinth for the compatibility run of tools/gametest.py.

Only for testing: the files stay in build/popular-mods and are never part of Flint.
"""
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from urllib.parse import quote
from urllib.request import Request, urlopen
import hashlib
import json

from build import MC, ROOT

API = 'https://api.modrinth.com/v2'
MODS = '''sodium iris lithium ferrite-core entityculling immediatelyfast modernfix moreculling badoptimizations krypton
dynamic-fps entitytexturefeatures entity-model-features 3dskinlayers not-enough-animations lambdynamiclights continuity
modmenu cloth-config yacl jei jade appleskin mouse-tweaks clumps xaeros-minimap xaeros-world-map veinminer geckolib
architectury-api'''.split()
FABRIC_API = 'P7dR8mSH'  # The build already pins its own copy.


def get(path):
    with urlopen(Request(API + path, headers={'User-Agent': 'flint-compat-test'}), timeout=60) as reply:
        return json.load(reply)


def newest(project):
    found = get(f'/project/{project}/version?loaders={quote(json.dumps(["fabric"]))}&game_versions={quote(json.dumps([MC]))}')
    found.sort(key=lambda v: (v['version_type'] == 'release', v['date_published']), reverse=True)
    return found[0] if found else None


def save(version, folder):
    file = next((f for f in version['files'] if f['primary']), version['files'][0])
    name = Path(file['filename']).name
    target = folder / name
    if not file['url'].startswith('https://cdn.modrinth.com/'):
        raise SystemExit(f'Unexpected download address for {name}')
    if not target.is_file():
        with urlopen(Request(file['url'], headers={'User-Agent': 'flint-compat-test'}), timeout=120) as reply:
            data = reply.read()
        if hashlib.sha512(data).hexdigest() != file['hashes']['sha512']:
            raise SystemExit(f'Checksum mismatch: {name}')
        target.write_bytes(data)
    return name


def fetch(mods=MODS, name='popular-mods'):
    folder = ROOT / 'build' / name
    folder.mkdir(parents=True, exist_ok=True)
    listing = folder / 'list.json'
    if listing.is_file():
        return [folder / name for name in json.loads(listing.read_text('utf-8'))]
    chosen, queue = {}, [(slug, None) for slug in mods]
    while queue:
        project, pinned = queue.pop(0)
        version = get(f'/version/{pinned}') if pinned else newest(project)
        if version is None:
            print(f'{project}: no Fabric {MC} version, skipped')
            continue
        # A version another mod asks for by id wins over the newest one.
        if version['project_id'] in chosen and not pinned:
            continue
        chosen[version['project_id']] = version
        for dep in version['dependencies']:
            if dep['dependency_type'] == 'required' and dep['project_id'] != FABRIC_API:
                if dep['version_id'] or dep['project_id'] not in chosen:
                    if not (dep['version_id'] and chosen.get(dep['project_id'], {}).get('id') == dep['version_id']):
                        queue.append((dep['project_id'], dep['version_id']))
    with ThreadPoolExecutor(8) as pool:
        names = list(pool.map(lambda version: save(version, folder), chosen.values()))
    listing.write_text(json.dumps(names, indent=1), 'utf-8')
    return [folder / name for name in names]


if __name__ == '__main__':
    files = fetch()
    print(*sorted(f'{f.stat().st_size // 1024:6} KB  {f.name}' for f in files), sep='\n')
    print(len(files), 'mods')
