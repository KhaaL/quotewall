"""Builds the public F-Droid repo from the newest releases of QuoteWall.

Each run starts from nothing: it downloads the unsigned APKs of the last releases, checks them, signs them
and writes the signed index. A release that was deleted therefore also disappears from the repo.
"""
import base64
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import urllib.parse
import urllib.request
from datetime import datetime
from pathlib import Path

API = os.environ.get("GITHUB_API_URL", "https://api.github.com")
SOURCE = os.environ["GITHUB_REPOSITORY"]
TOKEN = os.environ["GH_TOKEN"]
PACKAGE = os.environ["APP_PACKAGE"]
CERT = os.environ["APP_CERT_SHA256"]
SITE = os.environ["SITE_URL"].rstrip("/")
OUT = Path(os.environ.get("OUT_DIR", "site"))
HERE = Path(__file__).resolve().parent
KEEP = 3
MAX_BYTES = 100_000_000


class DropToken(urllib.request.HTTPRedirectHandler):
    """GitHub sends downloads to another host, which must not see the token."""

    def redirect_request(self, *args):
        request = super().redirect_request(*args)
        if request:
            request.remove_header("Authorization")
        return request


opener = urllib.request.build_opener(DropToken)


def get(url, accept):
    headers = {"Authorization": f"Bearer {TOKEN}", "Accept": accept, "User-Agent": "fdroid-publisher"}
    return opener.open(urllib.request.Request(url, headers=headers), timeout=60)


def run(*command, cwd=None):
    done = subprocess.run(command, cwd=cwd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    if done.returncode:
        sys.exit(f"{command[0]} {command[1]} failed:\n{done.stdout[-3000:]}")
    return done.stdout


def newest():
    """The last releases, the newest first, each with its one unsigned APK."""
    with get(f"{API}/repos/{SOURCE}/releases?per_page=30", "application/vnd.github+json") as answer:
        found = [r for r in json.load(answer) if not r["draft"] and not r["prerelease"]]
    if not found:
        sys.exit(f"{SOURCE} has no release.")
    for release in found[:KEEP]:
        apks = [a for a in release["assets"] if a["name"].endswith("-unsigned.apk")]
        if len(apks) != 1 or apks[0]["size"] > MAX_BYTES:
            sys.exit(f"{release['tag_name']} must hold one file named *-unsigned.apk, of at most {MAX_BYTES} bytes.")
        release["apk"] = apks[0]
    return found[:KEEP]


def add(release, work, key):
    """Downloads, checks and signs the APK of one release. Answers its version."""
    from fdroidserver.common import get_apk_id

    tag, asset = release["tag_name"], release["apk"]
    raw, signed = work / "raw.apk", work / "signed.apk"
    with get(asset["url"], "application/octet-stream") as answer, raw.open("wb") as file:
        shutil.copyfileobj(answer, file)
    if raw.stat().st_size != asset["size"]:
        sys.exit(f"The download of {tag} is incomplete. Run the workflow again.")
    package, code, name = get_apk_id(str(raw))
    if package != PACKAGE:
        sys.exit(f"The APK of {tag} is {package}, expected {PACKAGE}.")
    run("apksigner", "sign", "--ks", str(key), "--ks-type", "PKCS12", "--ks-pass", "env:APP_KEY_PASSWORD", "--min-sdk-version", "29", "--out", str(signed), str(raw))
    proof = run("apksigner", "verify", "--min-sdk-version", "29", "--print-certs", str(signed)).lower()
    if set(re.findall(r"certificate sha-256 digest: ([0-9a-f]{64})", proof)) != {CERT}:
        sys.exit("APP_KEY is not the key with the fingerprint in APP_CERT_SHA256.")
    target = work / "repo" / f"{PACKAGE}_{code}.apk"
    shutil.copyfile(signed, target)
    # The option --use-date-from-apk reads this date. Without it every run would show all versions as new.
    when = datetime.fromisoformat(release["published_at"].replace("Z", "+00:00")).timestamp()
    os.utime(target, (when, when))
    return {"versionName": name, "versionCode": int(code), "notes": notes(release.get("body") or "")}


def notes(body):
    """Whole lines of the release notes, up to the 500 characters that F-Droid shows."""
    kept = ""
    for line in body.replace("\r", "").strip().split("\n"):
        if len(kept) + len(line) > 499:
            break
        kept += line + "\n"
    return kept


def describe(work, versions):
    """The texts in metadata/, with the versions and their release notes added."""
    shutil.copytree(HERE / "metadata", work / "metadata")
    about = work / "metadata" / f"{PACKAGE}.yml"
    # The newest version comes last. A JSON string is also a YAML string.
    builds = "".join(f"  - versionName: {json.dumps(v['versionName'])}\n    versionCode: {v['versionCode']}\n" for v in reversed(versions))
    current = f"CurrentVersion: {json.dumps(versions[0]['versionName'])}\nCurrentVersionCode: {versions[0]['versionCode']}\nAllowedAPKSigningKeys: {CERT}\n"
    about.write_text(f"{about.read_text()}\nBuilds:\n{builds}\n{current}", encoding="utf-8")
    logs = work / "metadata" / PACKAGE / "en-US" / "changelogs"
    logs.mkdir(parents=True)
    for v in versions:
        (logs / f"{v['versionCode']}.txt").write_text(v["notes"], encoding="utf-8")


def main():
    if not os.environ.get("APP_KEY") or not os.environ.get("APP_KEY_PASSWORD"):
        sys.exit("The environment `signing` needs the secrets APP_KEY and APP_KEY_PASSWORD.")
    with tempfile.TemporaryDirectory() as folder:
        work = Path(folder)
        (work / "repo").mkdir()
        key = work / "app.p12"
        key.touch(mode=0o600)
        key.write_bytes(base64.b64decode(os.environ["APP_KEY"]))
        alias = re.search(r"^(.+?), .*PrivateKeyEntry", run("keytool", "-list", "-keystore", str(key), "-storepass:env", "APP_KEY_PASSWORD"), re.M)
        if not alias:
            sys.exit("APP_KEY holds no private key.")
        versions = [add(release, work, key) for release in newest()]
        codes = [v["versionCode"] for v in versions]
        if codes != sorted(set(codes), reverse=True):
            sys.exit(f"Version codes must rise with each release. From the newest release back they are {codes}.")
        describe(work, versions)
        config = {"repo_url": f"{SITE}/repo", "repo_name": "QuoteWall", "repo_description": "QuoteWall for Android, built on GitHub.", "repo_keyalias": alias[1],
                  "keystore": str(key), "keystorepass": {"env": "APP_KEY_PASSWORD"}, "keypass": {"env": "APP_KEY_PASSWORD"}, "archive_older": 0}
        (work / "config.yml").touch(mode=0o600)
        (work / "config.yml").write_text("".join(f"{k}: {json.dumps(v)}\n" for k, v in config.items()))
        log = run("fdroid", "update", "--use-date-from-apk", cwd=work)
        # fdroid leaves out what it rejects and still reports success.
        packages = json.loads((work / "repo/index-v2.json").read_text())["packages"]
        listed = {v["manifest"]["versionCode"] for v in packages.get(PACKAGE, {"versions": {}})["versions"].values()}
        if listed != set(codes):
            sys.exit(f"The index holds the versions {sorted(listed)}, expected {sorted(codes)}:\n{log[-3000:]}")
        # Only the repo folder leaves this place. The key is beside it.
        shutil.copytree(work / "repo", OUT / "repo")
    (OUT / "index.html").write_text('<!doctype html><title>F-Droid repo</title><meta http-equiv="refresh" content="0; url=repo/"><a href="repo/">F-Droid repo</a>\n')
    lines = [f"F-Droid repo: {SITE}/repo?fingerprint={CERT.upper()}", ""] + [f"- {v['versionName']} ({v['versionCode']})" for v in versions]
    print("\n".join(lines))
    if os.environ.get("GITHUB_STEP_SUMMARY"):
        Path(os.environ["GITHUB_STEP_SUMMARY"]).write_text("\n".join(lines) + "\n")


if __name__ == "__main__":
    main()
