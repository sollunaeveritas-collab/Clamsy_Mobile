#!/usr/bin/env bash
set -euo pipefail

VERSION="2.21.0"
REPO="heiher/hev-socks5-tunnel"
OUT="app/libs/hev-socks5-tunnel.aar"
mkdir -p "$(dirname "$OUT")"

python3 - "$VERSION" "$REPO" "$OUT" <<'PY'
import json
import pathlib
import sys
import urllib.request

version, repo, output = sys.argv[1:]
api = f"https://api.github.com/repos/{repo}/releases/tags/{version}"
request = urllib.request.Request(api, headers={"Accept": "application/vnd.github+json", "User-Agent": "Clumsy-Mobile-build"})
with urllib.request.urlopen(request, timeout=30) as response:
    release = json.load(response)
asset = next((item for item in release.get("assets", []) if item.get("name") == "hev-socks5-tunnel.aar"), None)
if asset is None:
    candidates = [item.get("name", "") for item in release.get("assets", []) if item.get("name", "").lower().endswith(".aar")]
    raise SystemExit(f"Could not find hev-socks5-tunnel.aar in {version}; AAR candidates: {candidates}")
download = urllib.request.Request(asset["browser_download_url"], headers={"User-Agent": "Clumsy-Mobile-build"})
with urllib.request.urlopen(download, timeout=60) as response:
    data = response.read()
pathlib.Path(output).write_bytes(data)
print(f"Downloaded {asset['name']} ({len(data)} bytes) from {asset['browser_download_url']}")
PY

python3 - <<'PY'
import zipfile
path = "app/libs/hev-socks5-tunnel.aar"
with zipfile.ZipFile(path) as archive:
    names = archive.namelist()
    assert "classes.jar" in names, "AAR is missing classes.jar"
    assert any(name.startswith("jni/") for name in names), "AAR is missing native libraries"
print("AAR structure verified.")
PY
