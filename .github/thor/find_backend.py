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
PUBLISHABLE = re.compile(rb"sb_publishable_[A-Za-z0-9_-]{10,}")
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
            if name.endswith((".dex", ".so", ".json", ".properties", ".xml", ".arsc", ".txt")) or name.startswith("assets/"):
                blobs.append(apk.read(name))
    keys, urls = {}, set()
    for blob in blobs:
        for token in JWT.findall(blob):
            data = payload(token)
            if isinstance(data, dict):
                print("JWT claims:", {k: data[k] for k in ("iss", "role", "ref") if k in data})
                if data.get("role") == "anon":
                    keys[token.decode()] = data
        for url in URL.findall(blob):
            urls.add(url.decode().rstrip("/"))
    publishable = sorted({m.decode() for b in blobs for m in PUBLISHABLE.findall(b)})
    hosts = sorted({u.split("/")[2] for u in urls if "supabase" in u or "nuvio" in u.lower()})
    print("Hosts:", ", ".join(hosts[:15]) or "none")
    print("Publishable keys:", len(publishable), "JWT keys:", len(keys))
    if not keys and publishable:
        ref_hosts = [h for h in hosts if h.endswith(".supabase.co")]
        key = publishable[0]
        url = f"https://{ref_hosts[0]}" if ref_hosts else ""
        print("Using publishable key with", url or "no project address found")
        print(f"::add-mask::{key}")
        env = os.environ.get("GITHUB_ENV")
        if env and url:
            with open(env, "a") as out:
                out.write(f"NUVIO_SUPABASE_URL={url}\n")
                out.write(f"NUVIO_SUPABASE_ANON_KEY={key}\n")
        return 0 if url else 1
    if not keys:
        print("No public app key found in the official APK.")
        return 1
    key, data = next(iter(keys.items()))
    ref = data.get("ref")
    hosts_seen = {u.split("/")[2] for u in urls}
    if ref:
        supabase = f"https://{ref}.supabase.co"
    elif "api.nuvio.tv" in hosts_seen:
        supabase = "https://api.nuvio.tv"
    else:
        print("Key found but no server address")
        return 1
    fallback = "https://api-two.nuvioapp.space" if "api-two.nuvioapp.space" in hosts_seen else ""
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
            if fallback:
                out.write(f"NUVIO_SUPABASE_FALLBACK_URL={fallback}\n")
    print("Fallback:", fallback or "none")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1]))
