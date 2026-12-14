import hashlib
import json
from pathlib import Path

import pytest

from transit.build import ROOT, build, metres, orient, single_calls, varint
from transit.names import base_name, direction_name
from transit.normalize import normalize, normalize_direction, search_keys

VECTORS = json.loads((ROOT / "shared/normalize-vectors.json").read_text())


@pytest.mark.parametrize("v", VECTORS["normalize"], ids=lambda v: v["in"])
def test_normalize(v):
    assert normalize(v["in"]) == v["out"]
    assert normalize(v["in"], long_umlauts=True) == v["long"]


@pytest.mark.parametrize("v", VECTORS["direction"], ids=lambda v: v["in"])
def test_normalize_direction(v):
    assert normalize_direction(v["in"]) == v["out"]


def test_search_keys():
    assert search_keys("Schönhauser Str.") == ["schonhauser str", "schonhauser strasse", "schoenhauser str", "schoenhauser strasse"]
    assert search_keys("Hauptbahnhof") == ["hauptbahnhof", "hbf"]


def test_names():
    assert base_name("S+U Alexanderplatz Bhf/Memhardstr. (Berlin)") == "Alexanderplatz/Memhardstr."
    assert base_name("S+U Berlin Hauptbahnhof") == "Hauptbahnhof"
    assert direction_name("S+U Zoologischer Garten/Jebensstr. (Berlin)") == "Zoologischer Garten"
    assert direction_name("Landsberger Allee/Petersburger Str. (Berlin)") == "Landsberger Allee/Petersburger Str."
    assert direction_name("Ringbahn S 41") == "Ringbahn"


def test_orient_ignores_wrong_direction_ids():
    # The third pattern runs like the first but the feed labels it as the other direction.
    sides = orient([((1, 2, 3, 4), "0", 100), ((4, 3, 2, 1), "1", 100), ((2, 3, 4), "1", 5)])
    assert sides[0] == sides[2] != sides[1]


def test_one_departure_for_two_stops_of_a_station():
    # The bus calls at stops a and b of station 1, and comes back to a after half an hour.
    calls = [(1, 0, "a"), (1, 1, "b"), (2, 3, "c"), (1, 30, "a")]
    assert single_calls(calls, {"a"}) == [0, 2, 3]
    assert single_calls(calls, {"a", "b"}) == [1, 2, 3]
    # Another stop in between does not make a second departure.
    assert single_calls([(1, 0, "a"), (2, 1, "c"), (1, 3, "b")], set()) == [1, 2]


def test_varint():
    assert varint(0) == b"\0" and varint(300) == b"\xac\x02"


def test_metres():
    assert 1100 < metres((52.5, 13.4), (52.51, 13.4)) < 1125


@pytest.mark.skipif(not (ROOT / "cache/gtfs.zip").exists(), reason="feed not downloaded")
def test_same_feed_gives_same_database(tmp_path: Path):
    digests = set()
    for n in ("a", "b"):
        out = tmp_path / f"{n}.db"
        build(ROOT / "cache/gtfs.zip", out)
        digests.add(hashlib.sha256(out.read_bytes()).hexdigest())
    assert len(digests) == 1
