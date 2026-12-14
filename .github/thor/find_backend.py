"""Finds Nuvio's account-server address and public app key inside the official Nuvio APK.

The official app ships both; the open-source code doesn't. They are written to GITHUB_ENV for
the build (the key is masked in logs). Only the server address and the key's role are printed.
Usage: python3 -I find_backend.py official.apk
"""
import base64
import json
import os
import re
import sys
import zipfile

JWT = re.compile(rb"eyJ[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{20,}\.[A-Za-z0-9_-]{20,}")
URL = re.compile(rb"https://[A-Za-z0-9.-]+(?:/[A-Za-z0-9._/-]*)?")


def payload(token: bytes):
    try:
        part = token.split(b".")[1]
        part += b"=" * (-len(part) % 4)
        return json.loads(base64.urlsafe_b64decode(part))
    except Exception:
        return None


def main(path: str) -> int:
    blobs = []
    with zipfile.ZipFile(path) as apk:
        for name in apk.namelist():
            if re.fullmatch(r"classes\d*\.dex", name):
                blobs.append(apk.read(name))
    keys, urls = {}, set()
    for blob in blobs:
        for token in JWT.findall(blob):
            data = payload(token)
            if isinstance(data, dict) and data.get("role") == "anon" and data.get("ref"):
                keys[token.decode()] = data
        for url in URL.findall(blob):
            urls.add(url.decode().rstrip("/"))
    if not keys:
        print("No public app key found in the official APK.")
        return 1
    key, data = next(iter(keys.items()))
    ref = data["ref"]
    supabase = f"https://{ref}.supabase.co"
    # Prefer a custom domain the app pairs with the project, else the project's own address.
    custom = sorted(
        u for u in urls
        if ("nuvio" in u.lower() and re.fullmatch(r"https://[A-Za-z0-9.-]+", u)
            and "supabase" not in u and "github" not in u)
    )
    print(f"Found {len(keys)} public app key(s); role=anon, project={ref}")
    print("Project address:", supabase, "(seen in app)" if supabase in urls else "(derived)")
    print("Nuvio domains seen in app:", ", ".join(custom[:12]) or "none")
    env = os.environ.get("GITHUB_ENV")
    print(f"::add-mask::{key}")
    if env:
        with open(env, "a") as out:
            out.write(f"NUVIO_SUPABASE_URL={supabase}\n")
            out.write(f"NUVIO_SUPABASE_ANON_KEY={key}\n")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1]))
