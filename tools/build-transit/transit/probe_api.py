"""Maintenance: finds the smallest set of API stop IDs to query per station.

HAFAS returns a whole interchange for some IDs, so most stations with several embedded IDs need
one request. This probes each such station once and commits the answer to api_groups.json, which
the build reads. The build itself never calls the API. Run it after a feed change, in daytime.

Usage: uv run probe-api-groups
"""

import json
import sqlite3
import time
import urllib.error
import urllib.request
from collections import defaultdict

from .build import REPO, ROOT

URL = ("https://v6.vbb.transport.rest/stops/{}/departures?duration=180&results=600&remarks=false"
       "&suburban=true&subway=true&tram=true&bus=true&ferry=false&express=false&regional=false")
UA = "abfahrt-build-transit/1 (personal departures app)"


def stop_ids(api_id):
    for attempt in range(4):
        try:
            with urllib.request.urlopen(urllib.request.Request(URL.format(api_id), headers={"User-Agent": UA}), timeout=30) as r:
                return {d["stop"].get("stationDHID") or d["stop"]["id"] for d in json.load(r)["departures"]}
        except urllib.error.HTTPError as e:
            if e.code == 404:  # the API does not know this ID
                return set()
            print("  retry", api_id, e, flush=True)
            time.sleep(5 * 2**attempt)
        except Exception as e:
            print("  retry", api_id, e)
            time.sleep(5 * 2**attempt)
    return None


def main():
    con = sqlite3.connect(REPO / "data/src/main/assets/transit.db")
    path = ROOT / "transit/api_groups.json"
    groups = json.loads(path.read_text())
    members = defaultdict(set)
    for sid, gtfs in con.execute("select station_id, gtfs_id from stop"):
        members[sid].add(gtfs)
    todo = []
    for sid, name in con.execute("select id, name from station order by id").fetchall():
        ids = defaultdict(int)
        for g in members[sid]:
            if g.startswith("de:"):
                ids[g.split(":")[2]] += 1
        api = con.execute("select api from station where id=?", (sid,)).fetchone()[0].split(",")
        every = api + sorted(set(ids) - set(api))
        if len(every) > 1 and every[0] not in groups:
            todo.append((sid, name, every))
    print(len(todo), "stations to probe")
    for sid, name, every in todo:
        got, failed = {}, False
        for i in every:
            got[i] = stop_ids(i)
            failed |= got[i] is None
            time.sleep(0.7)
        if failed:
            print("skipped", name)
            continue
        want = set().union(*got.values()) & members[sid]
        chosen, have = [], set()
        for i in sorted(every, key=lambda i: (-len(got[i] & members[sid]), every.index(i))):
            if (got[i] & members[sid]) - have:
                chosen.append(i)
                have |= got[i]
        if want:
            groups[every[0]] = chosen
        print(name, every, "->", chosen if want else "no departures, keep all", flush=True)
        path.write_text(json.dumps(dict(sorted(groups.items())), indent=1) + "\n")


if __name__ == "__main__":
    main()
