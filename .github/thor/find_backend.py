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
import urllib.error
import urllib.request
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


def probe(url: str, key: str):
    """Asks the server's sign-in service for its public settings with this key: (status, settings)."""
    request = urllib.request.Request(url.rstrip("/") + "/auth/v1/settings", headers={"apikey": key, "User-Agent": "NuvioThorBuild"})
    if key.startswith("eyJ"):
        request.add_header("Authorization", "Bearer " + key)
    try:
        with urllib.request.urlopen(request, timeout=15) as response:
            return response.status, json.loads(response.read() or b"{}")
    except urllib.error.HTTPError as error:
        return error.code, None
    except Exception as error:  # network trouble: unknown
        return str(type(error).__name__), None


def choose(candidates_urls, candidate_keys):
    """The first address and key the server accepts, with what it reports about sign-in."""
    for url in candidate_urls_ordered(candidates_urls):
        for index, key in enumerate(candidate_keys):
            status, settings = probe(url, key)
            print(f"Check {url} with key #{index + 1}: {status}")
            if status == 200:
                if isinstance(settings, dict):
                    external = settings.get("external") or {}
                    enabled = sorted(k for k, v in external.items() if v is True)
                    print("Sign-in methods enabled:", ", ".join(enabled) or "none listed",
                          "| signups disabled:", settings.get("disable_signup"))
                return url, key
    return None, None


def candidate_urls_ordered(urls):
    seen, ordered = set(), []
    for u in urls:
        if u and u not in seen:
            seen.add(u)
            ordered.append(u)
    return ordered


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
    # Several keys can ship in the app (other services too): keep the one the account server accepts.
    project_urls = [f"https://{h}" for h in sorted(hosts_seen) if h.endswith(".supabase.co")]
    for claims in keys.values():
        if claims.get("ref"):
            project_urls.append(f"https://{claims['ref']}.supabase.co")
    order = (["https://api.nuvio.tv"] if "api.nuvio.tv" in hosts_seen else []) + project_urls + \
        (["https://api-two.nuvioapp.space"] if "api-two.nuvioapp.space" in hosts_seen else [])
    chosen_url, chosen_key = choose(order, list(keys.keys()) + publishable)
    if chosen_key:
        print(f"::add-mask::{chosen_key}")
        env = os.environ.get("GITHUB_ENV")
        fallback = "https://api-two.nuvioapp.space" if ("api-two.nuvioapp.space" in hosts_seen and chosen_url != "https://api-two.nuvioapp.space") else ""
        if env:
            with open(env, "a") as out:
                out.write(f"NUVIO_SUPABASE_URL={chosen_url}\n")
                out.write(f"NUVIO_SUPABASE_ANON_KEY={chosen_key}\n")
                if fallback:
                    out.write(f"NUVIO_SUPABASE_FALLBACK_URL={fallback}\n")
        print("::notice::Account server:", chosen_url, "(key accepted)")
        return 0
    print("::warning::No key was accepted by the account server; using the first one found")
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
