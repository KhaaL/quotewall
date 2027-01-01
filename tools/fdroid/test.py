"""Runs publish.py in the container of the workflow, against a stand-in for GitHub and a throwaway key.

Needs Docker, and an image with the Debian packages that the workflow installs:
    python3 tools/fdroid/test.py IMAGE .build/quotewall-VERSION.apk
"""
import base64
import hashlib
import http.server
import json
import os
import re
import subprocess
import sys
import tempfile
import threading
import zipfile
from pathlib import Path

IMAGE = sys.argv[1]
APK = Path(sys.argv[2]).read_bytes()
PACKAGE = "app.quotewall"
HERE = Path(__file__).resolve().parent
state = {"releases": [], "leaked": False}


class GitHub(http.server.BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def do_GET(self):
        if self.path == "/storage":
            state["leaked"] |= self.headers.get("Authorization") is not None
            return self.reply(200, APK)
        if self.headers.get("Authorization") != "Bearer secret":
            return self.reply(401, b"{}")
        if self.path == "/asset":
            self.send_response(302)
            self.send_header("Location", f"http://localhost:{port}/storage")
            self.end_headers()
            return None
        return self.reply(200, json.dumps(state["releases"]).encode())

    def reply(self, code, body):
        self.send_response(code)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)


server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), GitHub)
port = server.server_address[1]
threading.Thread(target=server.serve_forever, daemon=True).start()


def docker(*args):
    # As the calling user, who must be able to delete the files afterwards.
    return subprocess.run(["docker", "run", "--rm", "--network", "host", "--user", f"{os.getuid()}:{os.getgid()}", "-e", "HOME=/tmp", *args], stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)


def check(name, good, log=""):
    print(("ok      " if good else "FAILED  ") + name)
    if not good:
        sys.exit(log)


def release(tag, **other):
    return {"tag_name": tag, "draft": False, "prerelease": False, "published_at": "2026-05-04T10:00:00Z", "body": "- First line\r\n- " + "x" * 600,
            "assets": [{"name": "app-unsigned.apk", "size": len(APK), "url": f"http://127.0.0.1:{port}/asset"}], **other}


with tempfile.TemporaryDirectory() as folder:
    data = Path(folder)
    docker("-v", f"{data}:/data", IMAGE, "keytool", "-genkeypair", "-storetype", "PKCS12", "-keystore", "/data/app.p12", "-storepass", "throwaway", "-alias", "trial",
           "-keyalg", "RSA", "-keysize", "3072", "-validity", "2", "-dname", "CN=Trial")
    listed = docker("-v", f"{data}:/data", IMAGE, "keytool", "-list", "-v", "-keystore", "/data/app.p12", "-storepass", "throwaway").stdout
    cert = re.search(r"SHA256: ([0-9A-F:]+)", listed)[1].replace(":", "").lower()
    key = base64.b64encode((data / "app.p12").read_bytes()).decode()

    def publish(out, **other):
        env = {"GITHUB_API_URL": f"http://127.0.0.1:{port}", "GITHUB_REPOSITORY": "me/app", "GH_TOKEN": "secret", "APP_PACKAGE": PACKAGE, "APP_CERT_SHA256": cert,
               "APP_KEY": key, "APP_KEY_PASSWORD": "throwaway", "SITE_URL": "https://me.github.io/app/", "OUT_DIR": f"/data/{out}", **other}
        return docker("-v", f"{data}:/data", "-v", f"{HERE}:/work:ro", "-w", "/work", *(x for k, v in env.items() for x in ("-e", f"{k}={v}")), IMAGE, "python3", "-B", "publish.py")

    done = publish("none")
    check("without a release nothing is published", done.returncode and "has no release" in done.stdout and not (data / "none").exists(), done.stdout)

    state["releases"] = [release("v9", draft=True), release("v8", prerelease=True), release("v7")]
    done = publish("site")
    check("the repo is built", done.returncode == 0, done.stdout)
    check("the address carries the fingerprint", f"https://me.github.io/app/repo?fingerprint={cert.upper()}" in done.stdout, done.stdout)
    site = data / "site"
    index = json.loads((site / "repo/index-v2.json").read_text())
    app = index["packages"][PACKAGE]
    version, = app["versions"].values()
    check("drafts and trial releases are left out", len(list((site / "repo").glob("*.apk"))) == 1)
    check("the index names the key of the app", version["manifest"]["signer"]["sha256"] == [cert])
    check("the APK is the one in the index", hashlib.sha256((site / "repo" / version["file"]["name"].lstrip("/")).read_bytes()).hexdigest() == version["file"]["sha256"])
    check("whole lines of the release notes are shown", version["whatsNew"]["en-US"].strip() == "- First line", str(version))
    check("the version is offered as stable", "releaseChannels" not in version)
    check("the app has an icon and screenshots", "icon" in app["metadata"] and len(app["metadata"]["screenshots"]["phone"]["en-US"]) == 2, str(app["metadata"]))
    check("the date is the one of the release", version["added"] // 86400000 == 20577, str(version["added"]))
    with zipfile.ZipFile(site / "repo/entry.jar") as jar:
        block, = [n for n in jar.namelist() if re.fullmatch(r"META-INF/.*\.(RSA|EC|DSA)", n)]
        (data / "block").write_bytes(jar.read(block))
    signer = docker("-v", f"{data}:/data", IMAGE, "keytool", "-printcert", "-file", "/data/block").stdout.replace(":", "").lower()
    check("the index is signed with the key in the address", cert in signer, signer)
    files = [f for f in site.rglob("*") if f.is_file()]
    secret = [b"throwaway", (data / "app.p12").read_bytes()[:64], key[:40].encode()]
    check("no published file holds the key or password", not any(s in f.read_bytes() for f in files for s in secret) and not any(f.suffix in (".p12", ".yml") for f in files))
    check("the download host never sees the token", not state["leaked"])

    state["releases"] = [release("v8"), release("v7")]
    done = publish("same")
    check("two releases with one version code are refused", done.returncode and "must rise" in done.stdout and not (data / "same").exists(), done.stdout)
    state["releases"] = [release("v7")]
    for name, other, text in [("another key", {"APP_CERT_SHA256": "00" * 32}, "is not the key"), ("another app", {"APP_PACKAGE": "org.other"}, "expected org.other"),
                              ("a missing key", {"APP_KEY": ""}, "needs the secrets"), ("a wrong password", {"APP_KEY_PASSWORD": "wrong-password"}, "failed")]:
        done = publish("bad", **other)
        check(f"{name} is refused", done.returncode and text in done.stdout and "wrong-password" not in done.stdout and not (data / "bad").exists(), done.stdout)
print("All checks passed")
