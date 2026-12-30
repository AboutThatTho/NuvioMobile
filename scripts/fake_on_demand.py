#!/usr/bin/env python3
"""A made-up Xtream provider, for checking On Demand without a real one. Nothing here goes into the app.

    python scripts/fake_on_demand.py            # listens on this computer only, port 8899
    python scripts/fake_on_demand.py --log      # also prints what the app asks for

In the app add an Xtream playlist: server http://10.0.2.2:8899 (an emulator's name for this computer),
username "fake", password "fake". It has 26 movie groups and 23 series groups, one of each empty,
one with 400 titles, some with long names. Every title and poster is generated; nothing plays.

It is also a small add-on (install http://10.0.2.2:8899/manifest.json) that knows its three daily shows, so they
can be put in the Library and opened like any show:
    Morning Teacup Daily     http://127.0.0.1:8899/add-episode gives it one more episode while the app runs
    Evening Teacup Daily     the provider sends "episodes" as a list instead of by season number
    Weekend Teacup Daily     the provider numbers its one season by year: found by the episode number alone
/hide-newest makes the provider (not the add-on) lag one episode behind, as a real one does; /show-newest undoes it.

For a re-import that fails, open one of these, then use Update Now on the playlist in the app:
    /lists/error      every movie and series list answers HTTP 500
    /lists/expired    they answer with an expired login's object instead of a list
    /lists/cut        the whole list breaks off half-way, and asking by group fails
    /lists/one-group  the whole list breaks off, and by group only the first group fails
    /lists/fewer      complete lists, without the first group's titles (so those must go)
    /lists/ok         back to normal
"""
import argparse
import json
import struct
import time
import zlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

THEMES = [
    "Harbour Nights", "Paper Planets", "Quiet Engines", "Copper Valley", "Lantern Street", "Glass Orchards",
    "The Long Name Collection of Restored and Remastered Evening Features", "Winter Radio", "Tin Rivers",
    "Marble Coast", "Second Moon", "Hollow Hills", "Velvet Static", "Empty Shelf", "Northern Kites", "Saffron Road",
    "Sleeping Giants", "Weekend Stories for the Whole Family, Dubbed and Subtitled", "Cobalt Garden", "Iron Tides",
    "Little Comets", "Thunder Library", "Salt and Cedar", "Amber Station", "Wandering Clocks", "Last Lighthouse",
]
FIRST = ["Crimson", "Silent", "Borrowed", "Hidden", "Golden", "Restless", "Distant", "Broken", "Velvet", "Frozen"]
SECOND = ["Compass", "Orchard", "Signal", "Harvest", "Mirror", "Passage", "Carousel", "Meadow", "Beacon", "Engine"]
EMPTY = "Empty Shelf"
BIG = "Harbour Nights"
KINDS = {"movie": (26, 1000), "series": (23, 5000)}


# The daily shows: series id at the provider (the add-on's id is "teacup" and this number) -> name.
DAILY = {"9001": "Morning Teacup Daily", "9002": "Evening Teacup Daily", "9003": "Weekend Teacup Daily"}
episode_count = 5
provider_behind = 0
LISTS = ("ok", "error", "expired", "cut", "one-group", "fewer")
lists = "ok"


def groups(kind):
    count, base = KINDS[kind]
    label = "Films" if kind == "movie" else "Shows"
    return [(str(base + i), f"{i + 1:02d} {THEMES[i]} {label}", THEMES[i]) for i in range(count)]


def titles(kind, only=None):
    now = int(time.time())
    out = []
    for g, (cat, _, theme) in enumerate(groups(kind)):
        if only and only != cat:
            continue
        count = 0 if theme == EMPTY else 400 if theme == BIG else 12 + g
        for i in range(count):
            number = int(cat) * 1000 + i
            name = f"{FIRST[i % 10]} {SECOND[(i // 10 + g) % 10]} {cat}-{i + 1}"
            item = {
                "num": len(out) + 1, "name": name, "category_id": cat, "rating": f"{5 + i % 5}.{g % 10}",
                "year": str(1990 + (i + g) % 35), "genre": "Drama",
            }
            poster = f"/poster/{(g * 37 + i * 11) % 256}.png"
            if kind == "movie":
                item.update(stream_id=number, stream_type="movie", stream_icon=poster, container_extension="mp4", added=str(now - number))
            else:
                item.update(series_id=number, cover=poster, plot=f"A made-up show from {theme}.", last_modified=str(now - number))
            out.append(item)
        if kind == "series" and g == 0:
            out += [{"num": 0, "name": name, "series_id": int(show), "category_id": cat, "cover": f"/poster/{show[-1]}.png",
                     "year": "2024", "last_modified": str(now)} for show, name in DAILY.items()]
    return out


def daily_episodes(show):
    """A daily show's "episodes" as the provider sends them."""
    season = 2024 if show == "9003" else 1
    rows = [{"id": f"{show}{e}", "episode_num": e, "season": season, "title": f"Day {e}", "container_extension": "mp4"}
            for e in range(1, episode_count - provider_behind + 1)]
    return [[], rows] if show == "9002" else {str(season): rows}


def addon(path, base):
    """The add-on's answer for [path], or None."""
    def preview(show):
        return {"id": f"teacup{show}", "type": "series", "name": DAILY[show], "poster": f"{base}/poster/{show[-1]}.png",
                "releaseInfo": "2024-", "description": "A made-up daily show."}
    if path == "/manifest.json":
        return {"id": "fake.on.demand", "version": "1.0.0", "name": "Fake Daily Shows", "description": "Made-up shows for testing.",
                "resources": ["catalog", "meta"], "types": ["series"], "idPrefixes": ["teacup"],
                "catalogs": [{"type": "series", "id": "teacups", "name": "Fake Daily Shows"}]}
    if path.startswith("/catalog/series/teacups"):
        return {"metas": [preview(show) for show in DAILY]}
    show = path.removeprefix("/meta/series/teacup").removesuffix(".json")
    if path.startswith("/meta/series/teacup") and show in DAILY:
        today = time.time()
        return {"meta": {**preview(show), "videos": [
            {"id": f"teacup{show}:1:{e}", "season": 1, "episode": e, "title": f"Day {e}",
             "released": time.strftime("%Y-%m-%dT00:00:00.000Z", time.gmtime(today - (episode_count - e) * 86400))}
            for e in range(1, episode_count + 1)]}}
    return None


def png(seed, width=120, height=180):
    """A plain two-colour poster."""
    top = (40 + seed * 5 % 180, 40 + seed * 11 % 180, 60 + seed * 17 % 180)
    rows = b"".join(b"\0" + bytes(c * (height * 2 - y) // (height * 2) for c in top) * width for y in range(height))

    def chunk(kind, data):
        body = kind + data
        return struct.pack(">I", len(data)) + body + struct.pack(">I", zlib.crc32(body))

    header = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(rows)) + chunk(b"IEND", b"")


def answer(query, base):
    """What player_api.php sends for [query]; [base] is this server's address as the app wrote it."""
    action = query.get("action")
    now = int(time.time())
    if not action:
        return {
            "user_info": {"username": "fake", "auth": 1, "status": "Active", "exp_date": str(now + 31536000),
                          "active_cons": "0", "max_connections": "2", "allowed_output_formats": ["ts", "m3u8"]},
            "server_info": {"url": base, "timezone": "UTC", "timestamp_now": now, "time_now": time.strftime("%Y-%m-%d %H:%M:%S", time.gmtime(now))},
        }
    if action == "get_live_categories":
        return [{"category_id": "1", "category_name": "Test Channels", "parent_id": 0}]
    if action == "get_live_streams":
        return [{"num": n, "name": f"Test Channel {n}", "stream_id": n, "category_id": "1", "stream_type": "live"} for n in (1, 2)]
    if action in ("get_vod_categories", "get_series_categories"):
        kind = "movie" if action == "get_vod_categories" else "series"
        return [{"category_id": cat, "category_name": name, "parent_id": 0} for cat, name, _ in groups(kind)]
    if action in ("get_vod_streams", "get_series"):
        kind, picture = ("movie", "stream_icon") if action == "get_vod_streams" else ("series", "cover")
        return [{**t, picture: base + t[picture]} for t in titles(kind, query.get("category_id"))]
    if action == "get_vod_info":
        return {"info": {"plot": "A made-up film.", "genre": "Drama", "duration": "01:30:00", "duration_secs": 5400,
                         "movie_image": f"{base}/poster/7.png"},
                "movie_data": {"stream_id": query.get("vod_id"), "container_extension": "mp4"}}
    if action == "get_series_info":
        show = query.get("series_id", "0")
        if show in DAILY:
            return {"info": {"plot": "A made-up daily show.", "genre": "Drama"}, "episodes": daily_episodes(show)}
        return {"info": {"plot": "A made-up show.", "genre": "Drama", "cover": f"{base}/poster/9.png"},
                "episodes": {str(s): [{"id": f"{show}{s}{e}", "episode_num": e, "season": s, "title": f"Part {e}",
                                       "container_extension": "mp4", "info": {"plot": "Made up."}} for e in range(1, 5)] for s in (1, 2)}}
    return []


def list_reply(query, base):
    """A movie or series list as [lists] says: (HTTP status, body)."""
    kind = "movie" if query["action"] in ("get_vod_categories", "get_vod_streams") else "series"
    first, only = groups(kind)[0][0], query.get("category_id")
    if lists == "error" or (lists == "cut" and only) or (lists == "one-group" and only == first):
        return 500, b"[]"
    if lists == "expired":
        return 200, json.dumps({"user_info": {"auth": 0, "status": "Expired"}}).encode()
    rows = answer(query, base)
    if lists == "fewer" and not query["action"].endswith("categories"):
        rows = [row for row in rows if row["category_id"] != first]
    body = json.dumps(rows).encode()
    whole = query["action"] in ("get_vod_streams", "get_series") and not only
    return 200, body[:len(body) // 2] if whole and lists in ("cut", "one-group") else body


class Handler(BaseHTTPRequestHandler):
    log = False

    def do_GET(self):
        global episode_count, provider_behind, lists
        url = urlparse(self.path)
        query = {k: v[0] for k, v in parse_qs(url.query).items()}
        if self.log:
            print(url.path, query.get("action", ""), query.get("category_id", ""), flush=True)
        if url.path in ("/add-episode", "/hide-newest", "/show-newest"):
            if url.path == "/add-episode":
                episode_count += 1
            else:
                provider_behind = int(url.path == "/hide-newest")
            text = f"The add-on lists {episode_count} episodes, the provider {episode_count - provider_behind}\n"
            return self.reply(text.encode(), "text/plain")
        if url.path.startswith("/lists/") and url.path[7:] in LISTS:
            lists = url.path[7:]
            return self.reply(f"The provider's lists: {lists}\n".encode(), "text/plain")
        known = addon(url.path, "http://" + self.headers.get("Host", "127.0.0.1"))
        if known is not None:
            return self.reply(json.dumps(known).encode(), "application/json")
        if url.path == "/player_api.php":
            if (query.get("username"), query.get("password")) != ("fake", "fake"):
                return self.reply(json.dumps({"user_info": {"auth": 0}}).encode(), "application/json")
            base = "http://" + self.headers.get("Host", "127.0.0.1")
            if query.get("action") in ("get_vod_categories", "get_series_categories", "get_vod_streams", "get_series"):
                status, body = list_reply(query, base)
                return self.reply(body, "application/json", status)
            return self.reply(json.dumps(answer(query, base)).encode(), "application/json")
        if url.path == "/xmltv.php":
            return self.reply(b'<?xml version="1.0" encoding="UTF-8"?><tv></tv>', "application/xml")
        if url.path.startswith("/poster/"):
            seed = url.path.rsplit("/", 1)[1].split(".")[0]
            return self.reply(png(int(seed) if seed.isdigit() else 0), "image/png")
        self.send_error(404)

    def reply(self, body, kind, status=200):
        self.send_response(status)
        self.send_header("Content-Type", kind)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, *args):
        pass


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--port", type=int, default=8899)
    parser.add_argument("--log", action="store_true", help="print each request")
    options = parser.parse_args()
    Handler.log = options.log
    print(f"Fake On Demand on http://127.0.0.1:{options.port} (emulator: http://10.0.2.2:{options.port}), fake / fake", flush=True)
    ThreadingHTTPServer(("127.0.0.1", options.port), Handler).serve_forever()
