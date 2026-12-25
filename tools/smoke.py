#!/usr/bin/env python3
"""Plays the end-to-end scenario with the packaged jars in real, unmodified clients.

    ./gradlew build -Psmoke                    # writes build/smoke-libs (release jars plus the test driver)
    python3 tools/smoke.py 1.21.1-fabric 1.20-forge 1.21-neoforge ...

A target is "<minecraft>-<loader>" for any supported Minecraft version, not only those Flint is compiled against.
Add ":together", ":duty", ":trust", ":life", ":wild" (seed in FLINT_SEED) or ":stress" for another scenario than the basic one.
Everything is downloaded into build/smoke. Linux only; without a display each client gets its own Xvfb.
JAVA17_HOME / JAVA21_HOME select the runtimes.
"""
import concurrent.futures as cf, hashlib, json, os, pathlib, shutil, signal, subprocess, sys, urllib.request

ROOT = pathlib.Path(__file__).resolve().parent.parent
WORK = ROOT / 'build/smoke'
TARGETS = json.loads((ROOT / 'gradle/targets.json').read_text())
PROPS = dict(l.split('=', 1) for l in (ROOT / 'gradle.properties').read_text().splitlines() if '=' in l)
# Loader versions for Minecraft versions that share a jar with a neighbour.
EXTRA = {
    '1.20': {'fabric': '0.83.0+1.20', 'forge': '1.20-46.0.14'},
    '1.20.3': {'fabric': '0.91.1+1.20.3', 'forge': '1.20.3-49.0.2', 'neoforge': '20.3.8-beta'},
    '1.20.5': {'fabric': '0.97.8+1.20.5', 'neoforge': '20.5.21-beta'},
    '1.21': {'fabric': '0.102.0+1.21', 'forge': '1.21-51.0.33', 'neoforge': '21.0.167'},
}


def key(v): return [int(x) for x in v.split('.')] + [0] * (3 - len(v.split('.')))


def fetch(url, path, sha1=None):
    path = pathlib.Path(path)
    if path.exists() and (not sha1 or hashlib.sha1(path.read_bytes()).hexdigest() == sha1): return path
    path.parent.mkdir(parents=True, exist_ok=True)
    for attempt in range(4):
        try:
            data = urllib.request.urlopen(urllib.request.Request(url, headers={'User-Agent': 'smoke-test/1.0'}), timeout=90).read()
            if sha1 and hashlib.sha1(data).hexdigest() != sha1: raise IOError('checksum mismatch ' + url)
            tmp = path.with_name(path.name + f'.{os.getpid()}.{id(data)}.tmp'); tmp.write_bytes(data); tmp.replace(path)
            return path
        except Exception:
            if attempt == 3: raise


def allowed(rules, features=()):
    ok = not rules
    for r in rules or ():
        if 'features' in r: continue
        if r.get('os', {}).get('name', 'linux') == 'linux' and 'arch' not in r.get('os', {}): ok = r['action'] == 'allow'
    return ok


def java(version):
    home = os.environ.get(f'JAVA{version}_HOME', f'/usr/lib/jvm/java-{version}-openjdk-amd64')
    return f'{home}/bin/java'


def install(mc, loader, version, java_major):
    """Returns the merged launcher profile, exactly as the vanilla launcher would combine it."""
    manifest = json.loads(fetch('https://piston-meta.mojang.com/mc/game/version_manifest_v2.json', WORK / 'manifest.json').read_text())
    url = next(v['url'] for v in manifest['versions'] if v['id'] == mc)
    home = WORK / 'installs' / f'{mc}-{loader}'
    vanilla = json.loads(fetch(url, home / f'versions/{mc}/{mc}.json').read_text())
    client = vanilla['downloads']['client']
    fetch(client['url'], home / f'versions/{mc}/{mc}.jar', client['sha1'])
    if loader == 'fabric':
        profile = json.loads(fetch(f'https://meta.fabricmc.net/v2/versions/loader/{mc}/{version}/profile/json', home / 'fabric.json').read_text())
    else:
        base = 'https://maven.minecraftforge.net/net/minecraftforge/forge' if loader == 'forge' else 'https://maven.neoforged.net/releases/net/neoforged/neoforge'
        found = [p for p in (home / 'versions').glob('*/*.json') if p.stem != mc]
        if not (home / 'installed').exists():
            name = 'forge' if loader == 'forge' else 'neoforge'
            jar = fetch(f'{base}/{version}/{name}-{version}-installer.jar', home / 'installer.jar')
            (home / 'launcher_profiles.json').write_text('{"profiles":{}}')
            for _ in range(3):  # downloads are occasionally refused; the installer resumes
                r = subprocess.run([java(java_major), '-jar', str(jar), '--installClient', str(home)], cwd=home, capture_output=True, text=True)
                if r.returncode == 0: break
            else: raise RuntimeError('installer failed: ' + (r.stdout + r.stderr)[-1500:])
            (home / 'installed').touch()
            found = [p for p in (home / 'versions').glob('*/*.json') if p.stem != mc]
        profile = json.loads(found[0].read_text())
    libraries, natives = {}, home / 'natives'
    natives.mkdir(exist_ok=True)
    for lib in vanilla['libraries'] + profile['libraries']:
        if not allowed(lib.get('rules')): continue
        parts = lib['name'].split('@')[0].split(':')
        art = lib.get('downloads', {}).get('artifact')
        if art is None:
            path = f"{parts[0].replace('.', '/')}/{parts[1]}/{parts[2]}/{parts[1]}-{parts[2]}.jar"
            art = {'path': path, 'url': lib.get('url', 'https://libraries.minecraft.net/') + path}
        libraries[(parts[0], parts[1], parts[3] if len(parts) > 3 else '')] = art
    with cf.ThreadPoolExecutor(12) as pool:
        jars = list(pool.map(lambda a: fetch(a['url'], home / 'libraries' / a['path'], a.get('sha1')) if a['url'] else home / 'libraries' / a['path'], libraries.values()))
    index = vanilla['assetIndex']
    objects = json.loads(fetch(index['url'], WORK / f"assets/indexes/{index['id']}.json", index['sha1']).read_text())['objects']
    wanted = {o['hash'] for n, o in objects.items() if not n.endswith('.ogg')}  # the test runs muted
    with cf.ThreadPoolExecutor(24) as pool:
        list(pool.map(lambda h: fetch(f'https://resources.download.minecraft.net/{h[:2]}/{h}', WORK / f'assets/objects/{h[:2]}/{h}'), wanted))
    version_name = profile['id']
    # Like the launcher, keep a copy of the game named after the profile: Forge recognizes it by that name.
    game = home / f'versions/{version_name}/{version_name}.jar'
    if not game.exists(): game.parent.mkdir(exist_ok=True); shutil.copy(home / f'versions/{mc}/{mc}.jar', game)
    return home, vanilla, profile, jars + [game], version_name


def flatten(args):
    for a in args or ():
        if isinstance(a, str): yield a
        elif not any('features' in r for r in a.get('rules', ())) and allowed(a.get('rules')):
            yield from [a['value']] if isinstance(a['value'], str) else a['value']


def run(name):
    name, _, scenario = name.partition(':')
    mc, loader = name.split('-')
    target = next(t for t in TARGETS if key(t['from']) <= key(mc) < key(t['before']))
    versions = target if mc == target['minecraft'] else EXTRA[mc]
    home, vanilla, profile, classpath, version_name = install(
        mc, loader, PROPS['fabric_loader'] if loader == 'fabric' else versions[loader], target['java'])
    game = WORK / 'runs' / (f'{name}-{scenario}' if scenario else name)
    shutil.rmtree(game, ignore_errors=True); (game / 'mods').mkdir(parents=True)
    (game / 'libraries').symlink_to(home / 'libraries')  # some Forge builds look for it next to the game
    shutil.copy(ROOT / f"build/smoke-libs/flint-companion-{loader}-{target['minecraft']}-{PROPS['mod_version']}.jar", game / 'mods')
    if loader == 'fabric':
        api = versions['fabric']
        shutil.copy(fetch(f'https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/{api}/fabric-api-{api}.jar', WORK / f'fabric-api-{api}.jar'), game / 'mods')
    (game / 'options.txt').write_text('onboardAccessibility:false\nmaxFps:30\ntutorialStep:none\nsoundCategory_master:0.0\nguiScale:2\nlang:ru_ru\n')
    values = {'natives_directory': home / 'natives', 'launcher_name': 'flint-smoke', 'launcher_version': '1', 'classpath_separator': ':',
              'classpath': ':'.join(map(str, classpath)), 'library_directory': home / 'libraries', 'version_name': version_name,
              'game_directory': game, 'assets_root': WORK / 'assets', 'assets_index_name': vanilla['assetIndex']['id'],
              'auth_player_name': 'Tester', 'auth_uuid': '0' * 32, 'auth_access_token': '0', 'clientid': '0', 'auth_xuid': '0',
              'user_type': 'legacy', 'version_type': 'release'}
    def fill(a):
        for k, v in values.items(): a = a.replace('${%s}' % k, str(v))
        return a
    jvm = [*flatten(vanilla['arguments']['jvm']), *flatten(profile['arguments'].get('jvm'))]
    args = [*flatten(vanilla['arguments']['game']), *flatten(profile['arguments'].get('game')), '--width', '854', '--height', '480']
    command = [java(target['java']), '-Xmx1500m', *map(fill, jvm), profile['mainClass'], *map(fill, args)]
    if not os.environ.get('DISPLAY'): command = ['xvfb-run', '-a', '-s', '-screen 0 1280x720x24', *command]
    with open(game / 'console.log', 'w') as log:
        process = subprocess.Popen(command, cwd=game, stdout=log, stderr=subprocess.STDOUT, start_new_session=True,
                                   env={**os.environ, 'FLINT_SCENARIO': scenario or os.environ.get('FLINT_SCENARIO', '')})
        try: process.wait(420)
        except subprocess.TimeoutExpired: os.killpg(process.pid, signal.SIGKILL)
    result = game / 'smoke-result.txt'
    lines = result.read_text().splitlines() if result.exists() else ['the game did not reach the test']
    return lines[-1]


def main():
    failed = False
    with cf.ThreadPoolExecutor(int(os.environ.get('SMOKE_JOBS', '3'))) as pool:
        jobs = {pool.submit(run, n): n for n in sys.argv[1:]}
        for job in cf.as_completed(jobs):
            try: outcome = job.result()
            except Exception as e: outcome = f'{type(e).__name__}: {e}'
            failed |= outcome != 'PASS'
            print(('PASS ' if outcome == 'PASS' else 'FAIL ') + jobs[job] + ('' if outcome == 'PASS' else f' — {outcome}'), flush=True)
    return failed


if __name__ == '__main__': sys.exit(main())
