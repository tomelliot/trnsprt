"""The map of a small made-up network: a subway line with a small wobble, a second one across it, and a tram along the first."""

import numpy as np

from transit.build import varint
from transit.network import Layout, Section, encode, project

U1, U2, TRAM = ("U1", "subway"), ("U2", "subway"), ("M1", "tram")
DAYS = 10
ALL = (1 << DAYS) - 1
# 0 to 4 from west to east, 5 and 6 north and south of 2.
PLACES = np.array([(0, 0), (900, 90), (2000, -60), (3100, 80), (4000, 0), (2080, 1000), (1930, -1000)], float)
RUNS = {(U1, (0, 1, 2, 3, 4)): 100, (U2, (5, 2, 6)): 100, (TRAM, (1, 2, 3)): 50}


def layout():
    lines = {}
    for line, chain in RUNS:
        for a, b in zip(chain, chain[1:]):
            lines.setdefault((min(a, b), max(a, b)), {})[line] = ALL
    out = Layout(PLACES.copy(), [Section(a, b, dict(l)) for (a, b), l in sorted(lines.items())], RUNS, DAYS)
    out.arrange()
    out.bend()
    out.order_lines()
    return out


def legs(l):
    for s in l.sections:
        points = [l.x[s.a], *s.corners, l.x[s.b]]
        yield from ((s, np.subtract(q, p)) for p, q in zip(points, points[1:]))


def test_lines_run_in_eight_directions():
    for s, (dx, dy) in legs(layout()):
        lean = np.degrees(np.arctan2(dy, dx)) % 45
        assert min(lean, 45 - lean) < 3, (s.ends, dx, dy)


def test_a_wobble_becomes_a_straight_line():
    y = layout().x[:5, 1]
    assert np.ptp(y) < 30


def test_stations_stay_near_their_place():
    assert np.hypot(*(layout().x - PLACES).T).max() < 250


def test_parallel_lines_keep_their_side():
    l = layout()
    orders = [s.order for s in l.sections if TRAM in s.lines]
    assert len(orders) == 2 and orders[0] == orders[1] and set(orders[0]) == {U1, TRAM}


def test_same_input_same_bytes():
    ids = {U1: 1, U2: 2, TRAM: 3}
    a, b = (encode(layout(), ids, lambda days: 0, varint) for _ in range(2))
    assert a == b and a[0] == len(PLACES)


def test_north_is_up_and_metres_are_metres():
    (x0, y0), (x1, y1) = project([52.52, 52.53], [13.4, 13.4])
    assert x0 == x1 and 1100 < y1 - y0 < 1125
