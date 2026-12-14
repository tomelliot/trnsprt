"""Builds the bundled transit database: VBB GTFS in, one compact SQLite file out.

Usage: uv run build-transit [--gtfs FILE] [--refresh] [--out FILE] [--svg FILE]
"""

import argparse
import datetime as dt
import hashlib
import json
import math
import sqlite3
import sys
import tempfile
import urllib.request
import zipfile
from collections import Counter, defaultdict
from pathlib import Path

import duckdb

from . import network
from .names import base_name, direction_name, is_rail
from .normalize import normalize, normalize_direction, search_keys

FEED_URL = "https://www.vbb.de/vbbgtfs"
ROOT = Path(__file__).resolve().parent.parent
REPO = ROOT.parent.parent
SCHEMA_VERSION = 4

# Fare zones as the first four characters of stops.zone_id: 5555 is Berlin A, 5656 is Berlin B.
ZONES_AB = ("5555", "5656")

MODES = {"suburban": 0, "subway": 1, "tram": 2, "bus": 3}
ROUTE_TYPE_MODE = {"109": "suburban", "400": "subway", "900": "tram", "0": "tram", "1": "subway",
                   "3": "bus", "700": "bus"}
SBAHN_AGENCY = "S-Bahn Berlin GmbH"
MERGE_METRES = 400


def log(*a):
    print(*a, file=sys.stderr, flush=True)


def metres(a, b):
    x = math.radians(b[1] - a[1]) * math.cos(math.radians((a[0] + b[0]) / 2))
    return math.hypot(math.radians(b[0] - a[0]), x) * 6371000


def cell(lat, lon):
    """Grid cell of about 550 m, wider than the 500 m nearby radius, so a query reads 3 x 3 cells.

    Grid.cell in the data module uses the same formula."""
    return math.floor(lat * 200) * 10000 + math.floor(lon * 125)


def varint(n: int) -> bytes:
    assert n >= 0, n
    out = bytearray()
    while n > 0x7F:
        out.append(n & 0x7F | 0x80)
        n >>= 7
    out.append(n)
    return bytes(out)


# --- input -----------------------------------------------------------------------------------


def download(path: Path):
    log(f"Downloading {FEED_URL}")
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_suffix(".part")
    req = urllib.request.Request(FEED_URL, headers={"User-Agent": "abfahrt-build-transit/1"})
    with urllib.request.urlopen(req, timeout=120) as r, tmp.open("wb") as f:
        while chunk := r.read(1 << 20):
            f.write(chunk)
    tmp.replace(path)


def load(db, zip_path: Path, workdir: str):
    tables = "agency routes stops trips stop_times calendar calendar_dates frequencies shapes".split()
    with zipfile.ZipFile(zip_path) as z:
        feed_date = max(i.date_time for i in z.infolist())
        for t in tables:
            z.extract(f"{t}.txt", workdir)
            db.execute(f"create table {t} as select * from read_csv('{workdir}/{t}.txt', header=true, all_varchar=true)")
            Path(workdir, f"{t}.txt").unlink()
    if db.execute("select count(*) from frequencies").fetchone()[0]:
        sys.exit("The feed now uses frequencies.txt, which this pipeline does not expand.")
    return dt.date(*feed_date[:3])


def in_scope_routes(db):
    """route_id -> (line short name, mode). Drops rail replacement for regional trains and ferries."""
    out, dropped = {}, Counter()
    for rid, name, rtype, agency in db.execute(
        "select route_id, trim(route_short_name), route_type, agency_name from routes join agency using (agency_id) order by 1"
    ).fetchall():
        mode = ROUTE_TYPE_MODE.get(rtype)
        regional = name.startswith(("RE", "RB", "FEX", "IC", "RS"))
        other_sbahn = mode == "suburban" and agency != SBAHN_AGENCY
        if mode is None or regional or other_sbahn:
            dropped[(rtype, agency)] += 1
            continue
        out[rid] = (name, mode)
    return out, dropped


# --- stations --------------------------------------------------------------------------------


def build_stations(db, used):
    """Groups stops into stations. Returns (stations, stop_id -> station index)."""
    stops = {}
    parents = {}
    for sid, name, lat, lon, lt, parent, pf in db.execute(
        "select stop_id, stop_name, stop_lat::double, stop_lon::double, location_type, parent_station, platform_code "
        f"from stops where left(zone_id, 4) in {ZONES_AB} order by stop_id"
    ).fetchall():
        if lt == "1":
            parents[sid] = name
        elif lt in ("0", "", None) and sid in used:
            stops[sid] = dict(id=sid, name=name, pos=(lat, lon), parent=parent or None, platform=pf or "")

    for s in stops.values():
        ref = s["parent"] or s["id"]
        s["api"] = ref.split(":")[2] if ref.startswith("de:") else None
        s["base"] = base_name(s["name"])

    uf = {sid: sid for sid in stops}

    def find(x):
        while uf[x] != x:
            uf[x] = uf[uf[x]]
            x = uf[x]
        return x

    def union(a, b):
        a, b = find(a), find(b)
        if a != b:
            uf[max(a, b)] = min(a, b)

    # "Alexanderplatz/Memhardstr." belongs to the rail station "Alexanderplatz" when close to it.
    rail = defaultdict(list)
    for s in stops.values():
        if is_rail(s["name"]) and "/" not in s["base"]:
            rail[s["base"]].append(s)
    for s in stops.values():
        head = s["base"].split("/")[0]
        if "/" in s["base"] and any(metres(s["pos"], r["pos"]) < MERGE_METRES for r in rail.get(head, [])):
            s["base"] = head

    by_base, by_parent = defaultdict(list), defaultdict(list)
    for s in stops.values():
        by_base[normalize_direction(s["base"])].append(s)
        if s["parent"]:
            by_parent[s["parent"]].append(s)
    for group in by_parent.values():
        for s in group[1:]:
            union(group[0]["id"], s["id"])
    for group in by_base.values():
        for i, a in enumerate(group):
            for b in group[i + 1:]:
                if a["api"] == b["api"] and a["api"] or metres(a["pos"], b["pos"]) < MERGE_METRES:
                    union(a["id"], b["id"])

    clusters = defaultdict(list)
    for sid in stops:
        clusters[find(sid)].append(stops[sid])

    stations = []
    for members in clusters.values():
        weight = Counter()
        for s in members:
            weight[(s["base"])] += used[s["id"]] + (10**9 if is_rail(s["name"]) else 0)
        name = max(sorted(weight), key=lambda n: weight[n])
        rail_pos = [s["pos"] for s in members if is_rail(s["name"]) and s["parent"]] or [s["pos"] for s in members]
        api = Counter()
        for s in members:
            if s["api"]:
                api[s["api"]] += used[s["id"]] + (10**9 if s["parent"] and is_rail(s["name"]) else 0)
        stations.append(dict(
            name=name,
            lat=sum(p[0] for p in rail_pos) / len(rail_pos),
            lon=sum(p[1] for p in rail_pos) / len(rail_pos),
            api=[a for a, _ in sorted(api.items(), key=lambda kv: (-kv[1], kv[0]))],
            stops=sorted(members, key=lambda s: s["id"]),
        ))
    # Ids follow the map, so the rows of neighbouring stations share database pages.
    stations.sort(key=lambda s: (cell(s["lat"], s["lon"]), normalize(s["name"]), round(s["lat"], 5), round(s["lon"], 5)))
    index = {}
    for i, st in enumerate(stations):
        for s in st["stops"]:
            index[s["id"]] = i
    return stations, index


# --- directions ------------------------------------------------------------------------------


def orient(line_patterns, rank=lambda station: station):
    """Splits the patterns of one line into at most two sides by the order they visit stations.

    The feed's direction_id is unreliable for some lines (S2, 37, M10), so it only breaks ties.
    line_patterns: list of (station sequence, direction_id, trip count). Returns a side per item.
    rank orders patterns with equal trip counts, so that the result does not depend on station numbers.
    """
    order = sorted(range(len(line_patterns)), key=lambda i: (-line_patterns[i][2], [rank(s) for s in line_patterns[i][0]], line_patterns[i][1]))
    edges = [Counter(), Counter()]
    votes = [Counter(), Counter()]
    side = [0] * len(line_patterns)

    def pairs(seq):
        return {(seq[i], seq[j]) for i in range(len(seq)) for j in range(i + 1, min(i + 5, len(seq))) if seq[i] != seq[j]}

    pending = order
    while pending:
        deferred = []
        for i in pending:
            seq, did, n = line_patterns[i]
            ps = pairs(seq)
            score = [sum(1 for p in ps if p in e) - sum(1 for a, b in ps if (b, a) in e) for e in edges]
            if score[0] == score[1]:
                if len(deferred) + 1 < len(pending) and any(edges) and pending is order:
                    deferred.append(i)
                    continue
                s = 0 if votes[0][did] - votes[1][did] >= 0 else 1
                if not any(edges):
                    s = 0
                elif votes[0][did] == votes[1][did]:
                    s = int(did or 0)
            else:
                s = 0 if score[0] > score[1] else 1
            side[i] = s
            votes[s][did] += n
            for p in ps:
                edges[s][p] += n
        pending = deferred
    return side


# --- calls -----------------------------------------------------------------------------------

REPEAT_MINUTES = 5


def single_calls(calls, preferred):
    """Positions to keep when one trip calls at several stops of one station within a few minutes.

    A bus that serves both ends of an interchange is one departure to the rider. The stops that the real-time source
    reports win, then the last one. A loop that comes back later counts again.
    calls: list of (station, minute, stop) in trip order."""
    groups, latest = [], {}
    for i, (station, minute, _) in enumerate(calls):
        group = latest.get(station)
        if group and minute - calls[group[-1]][1] <= REPEAT_MINUTES:
            group.append(i)
        else:
            latest[station] = [i]
            groups.append(latest[station])
    return sorted(max(g, key=lambda i: (calls[i][2] in preferred, i)) for g in groups)


# --- output ----------------------------------------------------------------------------------


def service_days(db, start: dt.date, end: dt.date):
    """service_id -> integer bitset, bit n set when the service runs on start + n days."""
    days = (end - start).days + 1
    weekday = [0] * 7
    for n in range(days):
        weekday[(start + dt.timedelta(n)).weekday()] |= 1 << n
    bits = {}
    for row in db.execute("select * from calendar order by service_id").fetchall():
        sid, *wd, a, b = row
        lo = max(0, (dt.datetime.strptime(a, "%Y%m%d").date() - start).days)
        hi = min(days - 1, (dt.datetime.strptime(b, "%Y%m%d").date() - start).days)
        mask = ((1 << (hi + 1)) - 1) & ~((1 << lo) - 1) if hi >= lo else 0
        v = 0
        for i, on in enumerate(wd):
            if on == "1":
                v |= weekday[i]
        bits[sid] = v & mask
    for sid, date, kind in db.execute("select service_id, date, exception_type from calendar_dates order by 1, 2").fetchall():
        n = (dt.datetime.strptime(date, "%Y%m%d").date() - start).days
        if 0 <= n < days:
            if kind == "1":
                bits[sid] = bits.get(sid, 0) | 1 << n
            else:
                bits[sid] = bits.get(sid, 0) & ~(1 << n)
    return bits, days


SCHEMA = """
CREATE TABLE meta(key TEXT PRIMARY KEY, value) WITHOUT ROWID;
CREATE TABLE line(id INTEGER PRIMARY KEY, name TEXT NOT NULL, mode INTEGER NOT NULL, color INTEGER NOT NULL, text_color INTEGER NOT NULL, sort INTEGER NOT NULL);
CREATE TABLE headsign(id INTEGER PRIMARY KEY, name TEXT NOT NULL, norm TEXT NOT NULL);
CREATE TABLE direction(id INTEGER PRIMARY KEY, line_id INTEGER NOT NULL, side INTEGER NOT NULL);
CREATE TABLE station(id INTEGER PRIMARY KEY, name TEXT NOT NULL, norm TEXT NOT NULL, keys TEXT NOT NULL, lat REAL NOT NULL, lon REAL NOT NULL, modes INTEGER NOT NULL, lines INTEGER NOT NULL, api TEXT NOT NULL);
CREATE TABLE timetable(station_id INTEGER PRIMARY KEY, visits BLOB NOT NULL);
CREATE TABLE stop(station_id INTEGER NOT NULL, idx INTEGER NOT NULL, gtfs_id TEXT NOT NULL, platform TEXT NOT NULL, lat REAL NOT NULL, lon REAL NOT NULL, cell INTEGER NOT NULL, PRIMARY KEY(station_id, idx)) WITHOUT ROWID;
CREATE INDEX stop_cell ON stop(cell, station_id, lat, lon);
CREATE TABLE station_direction(station_id INTEGER NOT NULL, direction_id INTEGER NOT NULL, headsign_id INTEGER NOT NULL, trips INTEGER NOT NULL, termini TEXT NOT NULL, PRIMARY KEY(station_id, direction_id)) WITHOUT ROWID;
CREATE TABLE pattern(id INTEGER PRIMARY KEY, direction_id INTEGER NOT NULL, headsign_id INTEGER NOT NULL, trips BLOB NOT NULL);
CREATE TABLE network(data BLOB NOT NULL);
"""


def line_sort(name, mode):
    digits = "".join(c for c in name if c.isdigit())
    prefix = "".join(c for c in name if c.isalpha())
    rank = {"S": 0, "U": 0, "M": 0, "X": 1, "": 2, "N": 4}.get(prefix, 3)
    return MODES[mode] * 1_000_000 + rank * 100_000 + int(digits or 0) * 10


def build(gtfs: Path, out: Path, svg: Path | None = None):
    db = duckdb.connect()
    with tempfile.TemporaryDirectory() as wd:
        feed_date = load(db, gtfs, wd)
    feed_hash = hashlib.sha256(gtfs.read_bytes()).hexdigest()
    # The app matches favourites again when this changes. A new schema can number the stations differently.
    version = hashlib.sha256(f"{feed_hash} {SCHEMA_VERSION}".encode()).hexdigest()[:8]

    routes, dropped = in_scope_routes(db)
    db.execute("create table scope(route_id varchar)")
    db.executemany("insert into scope values (?)", [(r,) for r in routes])

    log("Reading trips")
    trips = db.execute(f"""
        with ends as (select trip_id, max(stop_sequence::int) as final_seq from stop_times group by 1)
        select t.trip_id, any_value(t.route_id), any_value(t.direction_id), any_value(t.trip_headsign), any_value(t.service_id),
               list(st.stop_id order by st.stop_sequence::int),
               list((split_part(departure_time,':',1)::int*3600 + split_part(departure_time,':',2)::int*60 + split_part(departure_time,':',3)::int)//60 order by st.stop_sequence::int)
        from stop_times st join trips t using (trip_id) join scope using (route_id) join ends using (trip_id) join stops s using (stop_id)
        where left(s.zone_id, 4) in {ZONES_AB} and st.stop_sequence::int < final_seq and coalesce(st.pickup_type, '0') <> '1'
        group by 1 order by 1""").fetchall()

    start, end = (dt.datetime.strptime(x, "%Y%m%d").date() for x in db.execute("select min(start_date), max(end_date) from calendar").fetchone())
    bits, days = service_days(db, start, end)
    trips = [t for t in trips if bits.get(t[4])]
    used = Counter(s for t in trips for s in t[5])
    stations, stop_station = build_stations(db, used)
    log(f"{len(trips)} trips, {len(used)} stops, {len(stations)} stations")

    # Colours: feed first, then the hand-maintained table, then the mode default.
    table = json.loads((ROOT / "transit/colors.json").read_text())
    feed_colors = {}
    for rid, bg, fg in db.execute("select route_id, route_color, route_text_color from routes where route_color <> '' order by 1").fetchall():
        if rid in routes:
            feed_colors.setdefault(routes[rid], (bg.upper(), (fg or "FFFFFF").upper()))
    missing_colors = []

    def color(name, mode):
        if mode == "bus":  # rail replacement buses take the colour of the line they replace, whatever the feed says
            for m in ("subway", "suburban", "tram"):
                if (name, m) in all_lines:
                    return color(name, m)
        if (name, mode) in feed_colors:
            return feed_colors[(name, mode)]
        hit = table[mode].get(name)
        if hit:
            return hit["bg"], hit["fg"]
        if mode != "bus":
            missing_colors.append(f"{name} ({mode})")
        d = table["mode_default"][mode]
        return d["bg"], d["fg"]

    all_lines = sorted({routes[t[1]] for t in trips}, key=lambda l: (line_sort(*l), l[0]))
    line_id = {l: i + 1 for i, l in enumerate(all_lines)}

    # Orientation per line over geometric patterns.
    log("Orienting directions")
    geo = defaultdict(Counter)
    for t in trips:
        seq = tuple(stop_station[s] for s in t[5])
        geo[routes[t[1]]][(seq, t[2])] += 1
    by_name = sorted(range(len(stations)), key=lambda i: (normalize(stations[i]["name"]), round(stations[i]["lat"], 5), round(stations[i]["lon"], 5)))
    rank = {i: r for r, i in enumerate(by_name)}
    side_of = {}
    for line, pats in geo.items():
        items = [(seq, did, n) for (seq, did), n in sorted(pats.items())]
        for (seq, did, _), s in zip(items, orient(items, rank.__getitem__)):
            side_of[(line, seq, did)] = s

    direction_id, dirs = {}, []
    for line in all_lines:
        for s in (0, 1):
            if any(side_of[(line, seq, did)] == s for seq, did in geo[line]):
                direction_id[(line, s)] = len(dirs) + 1
                dirs.append((len(dirs) + 1, line_id[line], s))

    # Headsigns merge when their display name is equal.
    raw_heads = sorted({t[3] for t in trips})
    display = sorted({direction_name(h) for h in raw_heads})
    head_id = {d: i + 1 for i, d in enumerate(display)}

    # Patterns: same direction, headsign, stops and offsets. Trips become (start, day set).
    log("Encoding patterns")
    patterns = defaultdict(lambda: defaultdict(int))
    for _, rid, did, hs, sid, sts, mins in trips:
        line = routes[rid]
        seq = tuple(stop_station[s] for s in sts)
        d = direction_id[(line, side_of[(line, seq, did)])]
        key = (d, head_id[direction_name(hs)], tuple(sts), tuple(m - mins[0] for m in mins))
        patterns[key][mins[0]] |= bits[sid]
    keys = sorted(patterns)

    dayset_id, daysets = {}, []

    def dayset(v):
        if v not in dayset_id:
            dayset_id[v] = len(daysets)
            daysets.append(v)
        return dayset_id[v]

    # Stops that the app asks the real-time source for.
    groups = json.loads((ROOT / "transit/api_groups.json").read_text())
    queried = set()
    for st in stations:
        st["query"] = groups.get(st["api"][0], st["api"]) if st["api"] else []
        queried |= {s["id"] for s in st["stops"] if s["api"] in st["query"]}

    pattern_rows = []
    visits = defaultdict(list)
    st_dir = defaultdict(Counter)
    for pid, key in enumerate(keys, 1):
        d, h, sts, offs = key
        blob, prev, union_days, weight = bytearray(), 0, 0, 0
        starts = sorted(patterns[key].items())
        for m, v in starts:
            blob += varint(m - prev) + varint(dayset(v))
            prev = m
            union_days |= v
            weight += v.bit_count()
        pattern_rows.append((pid, d, h, bytes(blob)))
        u = dayset(union_days)
        calls = [(stop_station[s], o, s) for s, o in zip(sts, offs)]
        for i in single_calls(calls, queried):
            _, o, s = calls[i]
            visits[stop_station[s]].append((pid, o, s, starts[0][0], starts[-1][0] - starts[0][0], u))
            st_dir[(stop_station[s], d)][h] += weight

    dir_line = {d: all_lines[l - 1] for d, l, _ in dirs}

    out.parent.mkdir(parents=True, exist_ok=True)
    out.unlink(missing_ok=True)
    con = sqlite3.connect(out, isolation_level=None)
    con.executescript("PRAGMA page_size=4096; PRAGMA journal_mode=OFF; PRAGMA synchronous=OFF;" + SCHEMA + "BEGIN;")
    for l in all_lines:
        bg, fg = color(*l)
        con.execute("insert into line values (?,?,?,?,?,?)", (line_id[l], l[0], MODES[l[1]], int(bg, 16), int(fg, 16), line_sort(*l)))
    con.executemany("insert into headsign values (?,?,?)", [(i, d, normalize_direction(d)) for d, i in head_id.items()])
    con.executemany("insert into direction values (?,?,?)", dirs)
    con.executemany("insert into pattern values (?,?,?,?)", pattern_rows)
    for i, st in enumerate(stations):
        idx = {s["id"]: n for n, s in enumerate(st["stops"])}
        blob, prev = bytearray(), 0
        for pid, o, s, first, span, u in sorted(visits[i]):
            blob += varint(pid - prev) + varint(o) + varint(idx[s]) + varint(first) + varint(span) + varint(u)
            prev = pid
        ds = sorted(d for (si, d) in st_dir if si == i)
        lines = {dir_line[d] for d in ds}
        modes = sum(1 << m for m in sorted({MODES[m] for _, m in lines}))
        con.execute("insert into timetable values (?,?)", (i + 1, bytes(blob)))
        con.execute("insert into station values (?,?,?,?,?,?,?,?,?)", (
            i + 1, st["name"], normalize(st["name"]), "|".join(search_keys(st["name"])), round(st["lat"], 6), round(st["lon"], 6),
            modes, len(lines), ",".join(st["query"])))
        con.executemany("insert into stop values (?,?,?,?,?,?,?)", [
            (i + 1, idx[s["id"]], s["id"], s["platform"], round(s["pos"][0], 6), round(s["pos"][1], 6), cell(*s["pos"])) for s in st["stops"]])
        for d in ds:
            heads = st_dir[(i, d)]
            ranked = sorted(heads, key=lambda h: (-heads[h], h))
            con.execute("insert into station_direction values (?,?,?,?,?)", (i + 1, d, ranked[0], sum(heads.values()), ",".join(map(str, ranked))))
    log("Drawing the network map")
    layout, map_report = network.build_network(db, stations, stop_station, routes, bits, days, ZONES_AB)
    day_set_count = len(daysets)
    blob = network.encode(layout, line_id, dayset, varint)
    map_report |= {"bytes": len(blob), "extra_day_sets": len(daysets) - day_set_count}
    con.execute("insert into network values (?)", (blob,))
    if svg:
        network.draw(layout, lambda l: "#" + color(*l)[0], svg, max(0, (feed_date - start).days))
    day_bytes = (days + 7) // 8
    # The feed covers future dates thinly near its end. Validity ends where service drops below half of normal.
    per_day = [0] * days
    for key in keys:
        for v in patterns[key].values():
            while v:
                low = v & -v
                per_day[low.bit_length() - 1] += 1
                v ^= low
    median = sorted(per_day)[days // 2]
    valid = [n for n in range(days) if per_day[n] >= median * 0.4]
    valid_from, valid_to = start + dt.timedelta(valid[0]), start + dt.timedelta(valid[-1])
    meta = dict(
        schema_version=SCHEMA_VERSION, feed_url=FEED_URL, feed_version=f"{feed_date:%Y-%m-%d}-{version}", feed_date=feed_date.isoformat(),
        base_date=start.isoformat(), days=days, valid_from=valid_from.isoformat(), valid_to=valid_to.isoformat(),
        license="CC BY 4.0", attribution="Verkehrsverbund Berlin-Brandenburg GmbH (VBB)",
        day_sets=b"".join(v.to_bytes(day_bytes, "little") for v in daysets), day_set_bytes=day_bytes,
    )
    con.executemany("insert into meta values (?,?)", sorted(meta.items()))
    con.execute("COMMIT")
    con.execute("VACUUM")
    con.close()

    digest = hashlib.sha256(out.read_bytes()).hexdigest()
    out.with_suffix(".json").write_text(json.dumps({"build_date": dt.date.today().isoformat(), "sha256": digest}) + "\n")

    names = Counter(normalize(s["name"]) for s in stations)
    by_mode = defaultdict(list)
    for n, m in all_lines:
        by_mode[m].append(n)
    report = {
        "feed": meta["feed_version"], "db_sha256": digest, "db_bytes": out.stat().st_size,
        "calendar": [start.isoformat(), end.isoformat()], "validity": [meta["valid_from"], meta["valid_to"]],
        "trips_per_day": {"min": min(per_day), "median": median, "max": max(per_day)},
        "stations": len(stations), "stops": len(used), "stations_without_api_id": sum(not s["api"] for s in stations),
        "stations_with_several_api_queries": sum(len(s["query"]) > 1 for s in stations),
        "duplicate_station_names": sum(1 for v in names.values() if v > 1),
        "lines": {m: len(v) for m, v in by_mode.items()}, "line_names": dict(by_mode),
        "trips": len(trips), "patterns": len(keys), "day_sets": len(daysets),
        "map": map_report,
        "lines_missing_official_colour": sorted(missing_colors),
        "dropped_routes": {f"{a} type {t}": n for (t, a), n in sorted(dropped.items())},
    }
    (ROOT / "report.json").write_text(json.dumps(report, ensure_ascii=False, indent=1) + "\n")
    return report


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--gtfs", type=Path, default=ROOT / "cache/gtfs.zip")
    p.add_argument("--refresh", action="store_true", help="download the feed even if a cached copy exists")
    p.add_argument("--out", type=Path, default=REPO / "data/src/main/assets/transit.db")
    p.add_argument("--svg", type=Path, help="also write the network map as a picture")
    a = p.parse_args()
    if a.refresh or not a.gtfs.exists():
        download(a.gtfs)
    r = build(a.gtfs, a.out, a.svg)
    print(json.dumps({k: v for k, v in r.items() if k not in ("dropped_routes", "line_names")}, ensure_ascii=False, indent=1))


if __name__ == "__main__":
    main()
