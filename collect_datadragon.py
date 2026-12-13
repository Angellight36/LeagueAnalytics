#!/usr/bin/env python3
"""Archive official League of Legends static JSON for patches in the match archive."""
import argparse
from collections import Counter
import gzip
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import time
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen

DDRAGON = 'https://ddragon.leagueoflegends.com'
CONSTANTS = 'https://static.developer.riotgames.com/docs/lol'
VERSION_RE = re.compile(r'\d+\.\d+\.\d+')
DATASETS = ('item', 'champion', 'championFull', 'runesReforged', 'summoner', 'map', 'profileicon')
GAME_CONSTANTS = ('queues', 'maps', 'gameModes', 'gameTypes', 'seasons')
PS_REQUEST = r'''
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
try {
    $r = Invoke-WebRequest -UseBasicParsing -Uri $env:DDRAGON_URL -TimeoutSec 30
    $s = $r.RawContentStream
    if ($s.CanSeek) { $s.Position = 0 }
    $s.CopyTo([Console]::OpenStandardOutput())
} catch {
    if ($null -ne $_.Exception.Response) {
        [Console]::Error.WriteLine('HTTP ' + [int]$_.Exception.Response.StatusCode)
    } else {
        [Console]::Error.WriteLine($_.Exception.Message)
    }
    exit 1
}
'''


def fetch(url):
    # Public endpoints: no Riot key is needed or sent.
    for attempt in range(3):
        try:
            try:
                req = Request(url, headers={'Accept': 'application/json', 'User-Agent': 'LeagueAnalytics/1.0'})
                with urlopen(req, timeout=30) as response:
                    raw = response.read()
            except (URLError, OSError) as exc:
                if isinstance(exc, HTTPError) and exc.code == 404:
                    raise
                if os.name != 'nt':
                    raise
                env = os.environ.copy()
                env.pop('RIOT_API_KEY', None)
                env['DDRAGON_URL'] = url
                result = subprocess.run(['powershell.exe', '-NoProfile', '-NonInteractive', '-Command', PS_REQUEST],
                                        env=env, capture_output=True, timeout=45)
                if result.returncode:
                    raise RuntimeError(result.stderr.decode(errors='replace').strip()) from None
                raw = result.stdout
            json.loads(raw)
            return raw
        except (OSError, ValueError, RuntimeError, subprocess.SubprocessError) as exc:
            if attempt == 2 or (isinstance(exc, HTTPError) and exc.code == 404):
                raise RuntimeError(f'{url}: {exc}') from None
            time.sleep(2 ** attempt)


def read_raw(path):
    try:
        with gzip.open(path, 'rb') as stream:
            raw = stream.read()
        json.loads(raw)
        return raw
    except (OSError, EOFError, ValueError):
        return None


def write_raw(path, raw):
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_name(path.name + '.tmp')
    try:
        with gzip.open(tmp, 'wb', compresslevel=6) as stream:
            stream.write(raw)
        tmp.replace(path)
    finally:
        tmp.unlink(missing_ok=True)


def patch_of(version):
    match = re.fullmatch(r'(\d+)\.(\d+)(?:\.\d+)*', version or '')
    return tuple(map(int, match.groups())) if match else None


def is_confirmed_aborted(info):
    return (
        isinstance(info, dict)
        and info.get('endOfGameResult') == 'Abort_Unexpected'
        and info.get('gameVersion') == ''
        and info.get('gameDuration') == 0
        and info.get('participants') == []
    )


def match_patches(root):
    counts = Counter()
    failures = []
    aborted_matches = 0
    for path in sorted((root / 'matches').glob('*.json.gz')):
        try:
            with gzip.open(path, 'rb') as stream:
                match = json.load(stream)
            info = match['info']
            if is_confirmed_aborted(info):
                aborted_matches += 1
                continue
            version = info['gameVersion']
            if not isinstance(version, str) or patch_of(version) is None:
                raise ValueError(f'Invalid gameVersion: {version!r}')
            counts[version] += 1
        except (OSError, EOFError, ValueError, KeyError, TypeError) as exc:
            failures.append(f'{path.name}: {exc}')
    return counts, failures, aborted_matches


def parse_versions(values):
    # Preserve the original response on disk; use numeric builds for matching.
    # Riot also lists legacy aliases such as lolpatch_7.20.
    if not isinstance(values, list) or not values or not all(isinstance(v, str) for v in values):
        raise RuntimeError(f'Unexpected Data Dragon version list: {str(values)[:200]}')
    numeric = {v for v in values if VERSION_RE.fullmatch(v)}
    if not numeric:
        raise RuntimeError(f'No numeric Data Dragon versions found: {values[:5]!r}')
    return sorted(numeric, key=lambda v: tuple(map(int, v.split('.'))), reverse=True)


def select_versions(versions, game_versions):
    # Riot recommends the newest Data Dragon build of a given major.minor patch.
    available = {}
    for version in versions:
        patch = patch_of(version)
        old = available.get(patch)
        if old is None or tuple(map(int, version.split('.'))) > tuple(map(int, old.split('.'))):
            available[patch] = version
    return {v: available.get(patch_of(v)) for v in game_versions}


def sync_file(url, path, stats, refresh=False, expected=None):
    old = read_raw(path)
    if old is not None and not refresh:
        try:
            if expected is not None and not expected(json.loads(old)):
                old = None
        except (AttributeError, TypeError, KeyError):
            old = None
        if old is not None:
            stats['cached'] += 1
            return
    raw = fetch(url)
    if expected is not None and not expected(json.loads(raw)):
        raise RuntimeError(f'Unexpected JSON structure: {url}')
    if raw == old:
        stats['unchanged'] += 1
    else:
        write_raw(path, raw)
        stats['downloaded'] += 1


def run(root, refresh=False, all_versions=False):
    target = root / 'datadragon'
    stats = Counter()
    errors = []
    raw = fetch(f'{DDRAGON}/api/versions.json')
    versions = json.loads(raw)
    versions = parse_versions(versions)
    version_path = target / 'versions.json.gz'
    if read_raw(version_path) != raw:
        write_raw(version_path, raw)
    counts, bad_matches, aborted_matches = match_patches(root)
    errors.extend(bad_matches)
    mapping = select_versions(versions, counts)
    selected = {versions[0]} | {v for v in mapping.values() if v is not None}
    if all_versions:
        selected.update(versions)
    print(f'Data Dragon: {sum(counts.values())} matches, {len({patch_of(v) for v in counts})} historical patches; latest {versions[0]}', flush=True)
    print(f'Aborted matches skipped: {aborted_matches}', flush=True)
    for game_version, version in sorted(mapping.items()):
        if version is None:
            errors.append(f'No Data Dragon patch for {game_version} ({counts[game_version]} matches)')
    manifest = {'latest': versions[0], 'gameVersions': {v: {'dataDragonVersion': mapping[v], 'matchCount': n} for v, n in sorted(counts.items())}}
    manifest_raw = json.dumps(manifest, indent=2).encode('utf-8')
    manifest_path = target / 'patch_map.json.gz'
    if read_raw(manifest_path) != manifest_raw:
        write_raw(manifest_path, manifest_raw)
    # Refresh small unversioned constants; do not rewrite identical responses.
    for name in GAME_CONSTANTS:
        try:
            sync_file(f'{CONSTANTS}/{name}.json', target / 'constants' / f'{name}.json.gz', stats, True,
                      expected=lambda value: isinstance(value, list))
        except (OSError, RuntimeError) as exc:
            errors.append(str(exc))
    for version in sorted(selected, key=lambda v: tuple(map(int, v.split('.')))):
        before = stats.copy()
        for name in DATASETS:
            try:
                expected = (lambda value: isinstance(value, list)) if name == 'runesReforged' else (lambda value: isinstance(value, dict) and isinstance(value.get('data'), dict))
                sync_file(f'{DDRAGON}/cdn/{version}/data/en_US/{name}.json', target / version / 'en_US' / f'{name}.json.gz', stats, refresh, expected)
            except (OSError, RuntimeError) as exc:
                errors.append(str(exc))
        delta = stats - before
        print(f'  {version}: {delta["cached"]} cached, {delta["downloaded"]} downloaded, {delta["unchanged"]} unchanged', flush=True)
    size = sum(p.stat().st_size for p in target.rglob('*.json.gz'))
    print(f'Data Dragon summary: {stats["cached"]} cached, {stats["downloaded"]} downloaded/updated, {stats["unchanged"]} unchanged; {size / 1024**2:.2f} MiB compressed.')
    if errors:
        for error in errors:
            print(f'  Warning: {error}', file=sys.stderr)
        print(f'{len(errors)} issue(s); rerun to retry missing files. Existing metadata preserved.', file=sys.stderr)
        return 1
    return 0


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, default=Path(__file__).resolve().parent / 'riot_data', help='Existing Riot archive directory')
    parser.add_argument('--refresh', action='store_true', help='Recheck already cached versioned JSON for in-place corrections')
    parser.add_argument('--all-versions', action='store_true', help='Also archive every published numeric Data Dragon version (many more downloads)')
    args = parser.parse_args()
    try:
        return run(args.output, args.refresh, args.all_versions)
    except KeyboardInterrupt:
        print('\nStopped; completed files are saved.', file=sys.stderr)
        return 130
    except (OSError, RuntimeError, ValueError) as exc:
        print(f'Data Dragon stopped: {exc}', file=sys.stderr)
        return 1


if __name__ == '__main__':
    sys.exit(main())
