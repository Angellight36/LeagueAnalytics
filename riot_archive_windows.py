#!/usr/bin/env python3
"""Archive all discoverable League matches and timelines using Riot's API.
Python 3.9+, standard library only. No API key is stored on disk.
"""
import argparse
import base64
import io
import gzip
import json
import os
import re
import sys
import subprocess
import time
from datetime import datetime, timezone
from getpass import getpass
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.parse import quote, urlencode
from urllib.request import Request, urlopen


# Windows PowerShell 5.1 uses the same HTTP stack as the successful manual test.
# Keep the key out of command-line arguments; pass it only in the child environment.
POWERSHELL_REQUEST = r'''
$ErrorActionPreference = "Stop"
$ProgressPreference = "SilentlyContinue"
try {
    $response = Invoke-WebRequest -UseBasicParsing -Uri $env:RIOT_ARCHIVE_URL -Headers @{ "X-Riot-Token" = $env:RIOT_ARCHIVE_TOKEN; "Accept" = "application/json" } -TimeoutSec 60
    $stream = $response.RawContentStream
    if ($stream.CanSeek) { $stream.Position = 0 }
    $stream.CopyTo([Console]::OpenStandardOutput())
    exit 0
} catch {
    $response = $_.Exception.Response
    if ($null -ne $response) {
        $status = [int]$response.StatusCode
        $retry = $response.Headers["Retry-After"]
        [Console]::Error.WriteLine("RIOT_HTTP:$status`:$retry")
        try {
            $stream = $response.GetResponseStream()
            if ($null -ne $stream) { $stream.CopyTo([Console]::OpenStandardOutput()) }
        } catch {}
        exit 2
    }
    [Console]::Error.WriteLine("RIOT_TRANSPORT:" + $_.Exception.GetType().Name)
    exit 3
}
'''
PS_ENCODED = base64.b64encode(POWERSHELL_REQUEST.encode("utf-16le")).decode("ascii")


class ApiError(RuntimeError):
    def __init__(self, status, message):
        super().__init__(message)
        self.status = status


class RiotAPI:
    def __init__(self, key):
        self.key = key
        self.last_request = None
        self.transport = "Windows PowerShell" if os.name == "nt" else "urllib"

    def request(self, url):
        if self.transport == "Windows PowerShell":
            env = os.environ.copy()
            env.update(RIOT_ARCHIVE_URL=url, RIOT_ARCHIVE_TOKEN=self.key)
            try:
                result = subprocess.run(
                    ["powershell.exe", "-NoLogo", "-NoProfile", "-NonInteractive", "-EncodedCommand", PS_ENCODED],
                    env=env, stdin=subprocess.DEVNULL, capture_output=True, timeout=85,
                )
            except (OSError, subprocess.TimeoutExpired) as exc:
                raise URLError(type(exc).__name__) from None
            if result.returncode == 0:
                return result.stdout
            diagnostic = result.stderr.decode("utf-8", errors="replace")
            match = re.search(r"RIOT_HTTP:(\d{3}):([^\r\n]*)", diagnostic)
            if match:
                status = int(match.group(1))
                retry = match.group(2).strip()
                raise HTTPError(url, status, "Riot API error", {"Retry-After": retry}, io.BytesIO(result.stdout))
            raise URLError("Windows PowerShell HTTP request failed")
        request = Request(url, headers={"X-Riot-Token": self.key, "Accept": "application/json"})
        with urlopen(request, timeout=60) as response:
            return response.read()

    def get(self, host, path, **params):
        url = f"https://{host}.api.riotgames.com{path}"
        if params:
            url += "?" + urlencode(params)
        for attempt in range(8):
            # Conservative pacing: under 100 requests per 120 seconds.
            if self.last_request is not None:
                time.sleep(max(0, 1.25 - (time.monotonic() - self.last_request)))
            self.last_request = time.monotonic()
            try:
                raw = self.request(url)
                json.loads(raw)  # Do not archive invalid responses as successful data.
                return raw
            except HTTPError as exc:
                status = exc.code
                retry_after = exc.headers.get("Retry-After", "")
                if status in (401, 403):
                    try:
                        error_body = json.loads(exc.read(8192))
                        detail = str(error_body.get("status", {}).get("message", ""))[:300]
                        detail = detail.replace(self.key, "[redacted]")
                    except (ValueError, OSError, AttributeError, TypeError):
                        detail = ""
                    finally:
                        exc.close()
                    raise ApiError(status, f"HTTP {status} from {host}.api.riotgames.com{path}. Riot response: {detail or 'No readable error message'}. A 403 can indicate invalid credentials or an unauthorized endpoint.") from None
                exc.close()
                if status != 429 and status not in (408, 500, 502, 503, 504):
                    raise ApiError(status, f"HTTP {status}: {path}") from None
                try:
                    delay = max(1, float(retry_after) + 1)
                except ValueError:
                    delay = 120 if status == 429 else min(60, 2 ** (attempt + 1))
                reason = f"HTTP {status}"
            except (URLError, TimeoutError, OSError, ValueError) as exc:
                delay = min(60, 2 ** (attempt + 1))
                reason = type(exc).__name__
            if attempt == 7:
                raise ApiError(None, f"Retries exhausted ({reason}): {path}")
            print(f"  {reason}; retrying in {delay:.0f}s", flush=True)
            time.sleep(delay)


def save_raw(path, raw):
    """Write lossless gzip atomically; interrupted writes never look complete."""
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_name(path.name + ".tmp")
    with gzip.open(tmp, "wb", compresslevel=6) as f:
        f.write(raw)
    tmp.replace(path)


def save_json(path, obj):
    save_raw(path, json.dumps(obj, ensure_ascii=False, indent=2).encode("utf-8"))


def load_json(path):
    with gzip.open(path, "rb") as f:
        return json.load(f)


def valid_match_file(path, match_id):
    if not path.is_file():
        return False
    try:
        data = load_json(path)
        return data.get("metadata", {}).get("matchId") == match_id and isinstance(data.get("info"), dict)
    except (OSError, ValueError, EOFError, AttributeError, TypeError):
        return False


def discover(api, region, puuid, account_dir):
    index = account_dir / "match_ids.json.gz"
    known = set(load_json(index)) if index.exists() else set()
    fresh = []
    seen = set()
    cutoff = int(time.time())
    start = 0
    while True:
        raw = api.get(region, f"/lol/match/v5/matches/by-puuid/{quote(puuid, safe='')}/ids",
                      start=start, count=100, endTime=cutoff)
        page = json.loads(raw)
        if not isinstance(page, list) or any(not isinstance(x, str) or not re.fullmatch(r"[A-Za-z0-9]+_[0-9]+", x) for x in page):
            raise RuntimeError("Unexpected match-list response; refusing to write it.")
        # Keep original match-list response as well as the merged index.
        save_raw(account_dir / "history_pages" / str(cutoff) / f"{start}.json.gz", raw)
        if not page:
            break
        if not set(page) - seen:
            raise RuntimeError("Riot repeated a match-list page; stopping to avoid an endless loop.")
        fresh.extend(x for x in page if x not in seen)
        seen.update(page)
        known.update(page)
        save_json(index, sorted(known))
        print(f"Discovered {len(seen)} matches ({len(known)} including earlier runs)", flush=True)
        start += len(page)
        if len(page) < 100:
            break
    save_json(index, sorted(known))
    # Match history is newest-first. Prioritize older timelines before they expire.
    # Previously discovered IDs remain eligible even if Riot no longer lists them.
    return sorted(known - seen) + list(reversed(fresh))


def download_match(api, region, root, match_id, kind):
    path = root / kind / f"{match_id}.json.gz"
    if valid_match_file(path, match_id):
        return "cached"
    suffix = "/timeline" if kind == "timelines" else ""
    try:
        raw = api.get(region, f"/lol/match/v5/matches/{quote(match_id, safe='')}{suffix}")
    except ApiError as exc:
        if exc.status == 404:
            return "unavailable"
        raise
    data = json.loads(raw)
    if not isinstance(data, dict) or data.get("metadata", {}).get("matchId") != match_id or not isinstance(data.get("info"), dict):
        raise RuntimeError(f"Unexpected {kind} response for {match_id}")
    save_raw(path, raw)
    return "downloaded"


def snapshot(api, platform, puuid, snapshot_dir):
    escaped = quote(puuid, safe='')
    for name, path in (
        ("summoner", f"/lol/summoner/v4/summoners/by-puuid/{escaped}"),
        ("ranked", f"/lol/league/v4/entries/by-puuid/{escaped}"),
        ("mastery", f"/lol/champion-mastery/v4/champion-masteries/by-puuid/{escaped}"),
    ):
        try:
            save_raw(snapshot_dir / f"{name}.json.gz", api.get(platform, path))
            print(f"Saved {name} snapshot", flush=True)
        except ApiError as exc:
            # Snapshots are optional; their availability must not block match collection.
            print(f"Snapshot {name} skipped: {exc}", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--riot-id", help='Riot ID, for example "Name#TAG"')
    parser.add_argument("--region", default="americas", choices=["americas", "europe", "asia", "sea"])
    parser.add_argument("--platform", default="na1", help="Platform for account snapshots (default: na1)")
    parser.add_argument("--output", type=Path, default=Path("riot_data"))
    parser.add_argument("--key-clipboard", action="store_true", help="Read the API key from the Windows clipboard instead of the hidden prompt")
    parser.add_argument("--no-snapshots", action="store_true", help="Skip optional rank, mastery and summoner snapshots")
    args = parser.parse_args()
    riot_id = (args.riot_id or input("Riot ID (Name#TAG): ")).strip()
    name, sep, tag = riot_id.rpartition("#")
    if not sep or not name or not tag:
        parser.error("Riot ID must have the form Name#TAG")
    if not re.fullmatch(r"[a-zA-Z0-9]+", args.platform):
        parser.error("Invalid platform")
    if args.key_clipboard:
        if os.name != "nt":
            parser.error("--key-clipboard requires Windows")
        try:
            key = subprocess.check_output(
                ["powershell.exe", "-NoProfile", "-NonInteractive", "-Command", "Get-Clipboard -Raw"],
                text=True, stderr=subprocess.DEVNULL, timeout=15
            ).strip()
        except (OSError, subprocess.SubprocessError):
            parser.error("Unable to read the Windows clipboard")
        source = "clipboard"
    elif os.environ.get("RIOT_API_KEY"):
        key = os.environ["RIOT_API_KEY"].strip()
        source = "environment variable"
    else:
        key = getpass("Riot API key: ").strip()
        source = "hidden prompt"
    if not re.fullmatch(r"RGAPI-[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}", key):
        parser.error(f"The key from {source} does not match the expected Riot development key format (received {len(key)} characters; expected 42 starting with RGAPI-). Copy the key using the portal Copy button and try --key-clipboard on Windows.")
    print(f"API key format OK (42 characters, source: {source}). Testing Riot account lookup...", flush=True)
    api = RiotAPI(key)
    print(f"HTTP transport: {api.transport}", flush=True)
    raw = api.get(args.region, f"/riot/account/v1/accounts/by-riot-id/{quote(name, safe='')}/{quote(tag, safe='')}")
    account = json.loads(raw)
    puuid = account["puuid"]
    if not re.fullmatch(r"[A-Za-z0-9_-]+", puuid):
        raise RuntimeError("Unexpected PUUID format")
    root = args.output
    account_dir = root / "accounts" / puuid / args.region
    stamp = datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%S%fZ")
    snapshot_dir = account_dir / "snapshots" / stamp
    save_raw(snapshot_dir / "account.json.gz", raw)
    print(f"Found {account.get('gameName', name)}#{account.get('tagLine', tag)}", flush=True)
    ids = discover(api, args.region, puuid, account_dir)
    counts = {k: {s: 0 for s in ("cached", "downloaded", "unavailable")} for k in ("matches", "timelines")}
    missing = {"matches": [], "timelines": []}
    # Retrieve all timelines first because they may have a shorter retention window.
    for kind in ("timelines", "matches"):
        for i, match_id in enumerate(ids, 1):
            result = download_match(api, args.region, root, match_id, kind)
            counts[kind][result] += 1
            if result == "unavailable":
                missing[kind].append(match_id)
            if result != "cached" or i % 100 == 0 or i == len(ids):
                print(f"{kind} {i}/{len(ids)}: {match_id} — {result}", flush=True)
    save_json(account_dir / "last_run.json.gz", {"timestamp": stamp, "total_ids": len(ids), "counts": counts, "unavailable": missing})
    if not args.no_snapshots:
        snapshot(api, args.platform, puuid, snapshot_dir)
    print("\nArchive summary:")
    print(json.dumps(counts, indent=2))
    size = sum(p.stat().st_size for p in root.rglob("*.json.gz"))
    print(f"Archive directory: {root.resolve()} ({size / 1_000_000:.2f} MB compressed)")
    print("Unavailable files will be retried next time. Existing valid match files are reused.")


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        print("\nStopped. Completed files are saved; rerun to resume.", file=sys.stderr)
        sys.exit(130)
    except (ApiError, RuntimeError, OSError, ValueError) as exc:
        print(f"\nStopped: {exc}\nCompleted files are saved; rerun to resume.", file=sys.stderr)
        sys.exit(1)
