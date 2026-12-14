"""Draws the network map: a schematic of every line, computed from the feed.

Lines run in eight directions. Stations stay close to their true distance from each other, so that a position in the city
has a place on the map and "1 km" keeps its meaning. Nothing here is drawn by hand: a new feed gives a new map.

Steps: which station follows which (extract), directions (choose_octants), places (place), corners (bend), and the order of
the lines that run side by side (order_lines).

Coordinates are metres east and north of ORIGIN.
"""

import math
from collections import Counter, defaultdict
from dataclasses import dataclass, field

import numpy as np
import scipy.sparse as sp
from scipy.sparse.linalg import spsolve
from scipy.spatial import Delaunay

from .names import base_name

ORIGIN = (52.52, 13.4)  # latitude, longitude. NetworkMap in the data module uses the same point.
DEGREE = 111194.93  # metres
EAST = math.cos(math.radians(ORIGIN[0])) * DEGREE

# How strongly a mode insists on straight lines.
STIFFNESS = {"suburban": 10, "subway": 10, "tram": 4, "bus": 1}
# Metres from the route within which a vehicle passes a station without a stop.
PASSING = {"suburban": 60, "subway": 60, "tram": 30, "bus": 30}
# A section counts on a day when this many trips use it, and this share of the trips on the busiest section of the line.
# Runs to the depot stay out.
MIN_TRIPS, MIN_SHARE = 2, 0.03
# Straight lines against true distances, and how often the directions are chosen again.
STRAIGHT, KEEP, PASSES = 5, 5, 2
BUS = ("bus", "bus")  # All buses share one stroke.


def project(lat, lon):
    return np.stack([(np.asarray(lon, float) - ORIGIN[1]) * EAST, (np.asarray(lat, float) - ORIGIN[0]) * DEGREE], -1)


@dataclass
class Section:
    """The way between two neighbouring stations. a < b."""

    a: int
    b: int
    lines: dict = field(default_factory=dict)  # line -> bit set of days
    corners: list = field(default_factory=list)  # points between a and b
    order: list = field(default_factory=list)  # strokes from left to right, seen from a to b

    @property
    def ends(self):
        return self.a, self.b

    def other(self, n):
        return self.b if n == self.a else self.a


# --- which station follows which --------------------------------------------------------------


def locate(poly, points):
    """Distances along a route at which it passes the points, in order."""
    d = np.diff(poly, axis=0)
    length = np.hypot(*d.T)
    along = np.r_[0, np.cumsum(length)]
    out, low = [], 0.0
    for p in points:
        t = np.clip(((p - poly[:-1]) * d).sum(1) / np.maximum(length**2, 1e-9), 0, 1)
        off = np.hypot(*(p - poly[:-1] - d * t[:, None]).T)
        pos = along[:-1] + t * length
        # A route can pass the same place twice. The first pass wins when both are equally near.
        cost = np.where(pos >= low - 1, off + 0.002 * (pos - low), np.inf)
        if np.isfinite(cost).any():
            low = float(pos[cost.argmin()])
        out.append(low)
    return out, along


def passed(shape, start, end, stops, owner, skip, near):
    """Stations that the route from start to end passes without a stop, in order."""
    (p0, p1), along = locate(shape, [start, end])
    if p1 - p0 < 120:
        return []

    def point(p):
        return [np.interp(p, along, shape[:, 0]), np.interp(p, along, shape[:, 1])]

    way = np.vstack([point(p0), shape[(along > p0) & (along < p1)], point(p1)])
    d = np.diff(way, axis=0)
    square = np.maximum((d**2).sum(1), 1e-9)
    at = np.r_[0, np.cumsum(np.sqrt(square))]
    best = {}
    for j in np.where(((stops > way.min(0) - near) & (stops < way.max(0) + near)).all(1))[0]:
        if owner[j] in skip:
            continue
        t = np.clip(((stops[j] - way[:-1]) * d).sum(1) / square, 0, 1)
        off = np.hypot(*(stops[j] - way[:-1] - d * t[:, None]).T)
        i = int(off.argmin())
        pos = float(at[i] + t[i] * math.sqrt(square[i]))
        if off[i] < near and 60 < pos < at[-1] - 60 and (owner[j] not in best or off[i] < best[owner[j]][0]):
            best[owner[j]] = (float(off[i]), pos)
    return [s for s, _ in sorted(best.items(), key=lambda kv: (kv[1][1], kv[0]))]


def extract(db, stations, stop_station, routes, bits, days, zones):
    """Returns (sections, runs). runs maps (line, stations in order) to a number of trips."""
    where = {s: (n, la, lo, p, z in zones) for s, n, la, lo, p, z in db.execute(
        "select stop_id, stop_name, stop_lat::double, stop_lon::double, parent_station, left(zone_id, 4) from stops").fetchall()}
    by_parent, by_name = {}, defaultdict(list)
    for s in sorted(stop_station):
        by_parent.setdefault(where[s][3], stop_station[s])
    for i, st in enumerate(stations):
        by_name[st["name"]].append(i)
    centre = project([s["lat"] for s in stations], [s["lon"] for s in stations])
    found = {}

    def station(stop):
        """Also finds stops where vehicles only arrive. The timetable does not know them."""
        if stop not in found:
            name, lat, lon, parent, _ = where[stop]
            i = stop_station.get(stop, by_parent.get(parent) if parent else None)
            if i is None:
                near = [(float(np.hypot(*(centre[j] - project(lat, lon)))), j) for j in by_name.get(base_name(name), [])]
                i = min(near)[1] if near and min(near)[0] < 400 else None
            found[stop] = i
        return found[stop]

    patterns = defaultdict(Counter)
    for rid, service, shape, stops, n in db.execute("""
        select route_id, service_id, shape_id, stops, count(*) from (
            select t.trip_id, any_value(t.route_id) route_id, any_value(t.service_id) service_id, any_value(t.shape_id) shape_id,
                   list(st.stop_id order by st.stop_sequence::int) stops
            from stop_times st join trips t using (trip_id) join scope using (route_id) group by 1)
        group by all order by all""").fetchall():
        if bits.get(service):
            patterns[(routes[rid], tuple(stops), shape)][service] += n

    # Stops of each pattern inside the zones, without repeats. A pattern that leaves the zones falls into parts.
    parts, trips, first = {}, {}, {}
    stops_of = defaultdict(dict)
    for key, services in patterns.items():
        line, stops, _ = key
        runs, run = [], []
        for s in stops:
            i = station(s) if where[s][4] else None
            if i is None:
                if not where[s][4]:
                    runs.append(run)
                    run = []
            elif not run or run[-1][0] != i:
                run.append((i, s))
                stops_of[line[1]][s] = i
        parts[key] = [r for r in [*runs, run] if len(r) > 1]
        trips[key] = sum(n * bits[s].bit_count() for s, n in services.items())
    for key in sorted(patterns, key=lambda k: (-trips[k], k)):
        for run in parts[key]:
            for (a, s), (b, t) in zip(run, run[1:]):
                first.setdefault((key[0][1], a, b), (key[2], s, t))

    db.execute("create or replace temp table want(shape_id varchar)")
    db.executemany("insert into want values (?)", [(s,) for s in sorted({v[0] for v in first.values() if v[0]})])
    shapes = {i: project(la, lo) for i, la, lo in db.execute("""
        select shape_id, list(shape_pt_lat::double order by shape_pt_sequence::int), list(shape_pt_lon::double order by shape_pt_sequence::int)
        from shapes join want using (shape_id) group by 1""").fetchall()}
    place_of = {m: (project([where[s][1] for s in sorted(d)], [where[s][2] for s in sorted(d)]), [d[s] for s in sorted(d)]) for m, d in stops_of.items()}
    between = {}
    for (mode, a, b), (shape, s, t) in first.items():
        way = shapes.get(shape)
        between[(mode, a, b)] = [] if way is None or len(way) < 2 else passed(
            way, project(*where[s][1:3]), project(*where[t][1:3]), *place_of[mode], {a, b}, PASSING[mode])

    size = (days + 7) // 8
    counts, runs = {}, Counter()
    for key in sorted(patterns):
        line = key[0]
        per_day = sum(np.unpackbits(np.frombuffer(bits[s].to_bytes(size, "little"), np.uint8), bitorder="little").astype(np.int32) * n for s, n in patterns[key].items())
        seen = set()
        for part in parts[key]:
            chain = [part[0][0]]
            for (a, _), (b, _) in zip(part, part[1:]):
                chain += [*between[(line[1], a, b)], b]
            runs[(line, tuple(chain))] += trips[key]
            seen |= {(min(a, b), max(a, b)) for a, b in zip(chain, chain[1:]) if a != b}
        for pair in seen:
            if (line, pair) in counts:
                counts[(line, pair)] += per_day
            else:
                counts[(line, pair)] = per_day.copy()
    busiest = {}
    for (line, _), c in counts.items():
        busiest[line] = np.maximum(busiest.get(line, 0), c)
    sections = {}
    for (line, pair), c in sorted(counts.items(), key=lambda kv: (kv[0][1], kv[0][0])):
        on = (c >= MIN_TRIPS) & (c >= MIN_SHARE * busiest[line])
        if on.any():
            sections.setdefault(pair, Section(*pair)).lines[line] = int.from_bytes(np.packbits(on, bitorder="little").tobytes(), "little")
    return [sections[p] for p in sorted(sections)], dict(runs)


# --- layout ----------------------------------------------------------------------------------


def turn(a, b):
    """Eighths of a circle between two directions, 0 to 4."""
    return abs((a - b + 4) % 8 - 4)


class Layout:
    """Places the stations. places: true positions, one row per station."""

    BEND = (0, 1, 2.5, 6, 12)  # cost of a turn by 0, 45, 90, 135, 180 degrees

    def __init__(self, places, sections, runs, days):
        self.true = places
        self.sections = sections
        self.days = days
        at = {s.ends: i for i, s in enumerate(sections)}
        # A diversion of a few weeks does not bend the rest of the map.
        self.weight = np.array([max(STIFFNESS[l[1]] * (1 if v.bit_count() > days / 4 else 0.1) for l, v in s.lines.items()) for s in sections])
        self.around = defaultdict(list)
        for i, s in enumerate(sections):
            self.around[s.a].append(i)
            self.around[s.b].append(i)
        # Pairs of sections that a line runs through.
        self.through = defaultdict(Counter)
        for (line, chain), n in runs.items():
            for a, b, c in zip(chain, chain[1:], chain[2:]):
                e, f = at.get((min(a, b), max(a, b))), at.get((min(b, c), max(b, c)))
                if e is not None and f is not None and e != f:
                    self.through[(min(e, f), max(e, f), b)][line] += n
        self.next = defaultdict(list)
        for (e, f, n), lines in sorted(self.through.items()):
            w = max(STIFFNESS[l[1]] for l in lines)
            self.next[e].append((f, n, w))
            self.next[f].append((e, n, w))
        self.A = np.array([s.a for s in sections])
        self.B = np.array([s.b for s in sections])
        self.way = places[self.B] - places[self.A]
        self.length = np.hypot(*self.way.T)
        self.angle = np.degrees(np.arctan2(self.way[:, 1], self.way[:, 0])) / 45  # in eighths

    def leaving(self, e, octant, n):
        return octant if self.sections[e].a == n else (octant + 4) % 8

    def arrange(self):
        self.choose_octants()
        for _ in range(PASSES):
            # The other lines can make a direction impossible. The next choice starts from the place that came out.
            d = self.place() - self.true
            way = self.true[self.B] - self.true[self.A] + 0.7 * (d[self.B] - d[self.A])
            self.angle = np.degrees(np.arctan2(way[:, 1], way[:, 0])) / 45
            self.choose_octants()
        self.place()

    def choose_octants(self):
        """One of eight directions for each section: near the true one, straight along each line, and no two on top of each other."""
        self.octant = np.round(self.angle).astype(int) % 8
        for _ in range(20):
            changed = False
            for e in range(len(self.sections)):
                costs = []
                for k in sorted({math.floor(self.angle[e]) % 8, math.ceil(self.angle[e]) % 8}):
                    off = abs((self.angle[e] - k + 4) % 8 - 4)
                    cost = self.weight[e] * (2 * off) ** 2 * min(self.length[e], 1500) / 500
                    for f, n, w in self.next[e]:
                        cost += 0.55 * w * self.BEND[4 - turn(self.leaving(e, k, n), self.leaving(f, self.octant[f], n))]
                    for n in self.sections[e].ends:
                        for f in self.around[n]:
                            if f != e and self.leaving(f, self.octant[f], n) == self.leaving(e, k, n):
                                cost += 3 * min(self.weight[e], self.weight[f]) + 1
                    costs.append((round(cost, 9), k))
                k = min(costs)[1]
                changed |= k != self.octant[e]
                self.octant[e] = k
            if not changed:
                break

    CLEAR = 110  # metres between a line and a station that it does not serve

    def place(self, rounds=16):
        """Least squares: sections take their direction, neighbours keep their true distance, lines keep clear of other stations."""
        true, n, m = self.true, len(self.true), len(self.sections)
        k = self.octant * math.pi / 4
        along = np.stack([np.cos(k), np.sin(k)], -1)
        across = np.stack([-along[:, 1], along[:, 0]], -1)
        corners = Delaunay(true + np.arange(n)[:, None] * 1e-6).simplices
        near = sorted({(min(a, b), max(a, b)) for t in corners.tolist() for a, b in ((t[0], t[1]), (t[1], t[2]), (t[0], t[2]))})
        TA, TB = (np.array(x) for x in zip(*near))
        apart = np.hypot(*(true[TB] - true[TA]).T)
        TA, TB, apart = TA[apart < 1500], TB[apart < 1500], apart[apart < 1500]

        def rows(parts, count):
            """parts: (station per row, 2 factors per row)"""
            r = np.arange(count)
            data, i, j = [], [], []
            for s, v in parts:
                for c in (0, 1):
                    data.append(v[:, c])
                    i.append(r)
                    j.append(2 * s + c)
            return sp.csr_matrix((np.concatenate(data), (np.concatenate(i), np.concatenate(j))), (count, 2 * n))

        def column(w):
            return np.sqrt(w)[:, None]

        keep = np.sqrt(KEEP * (300 / np.maximum(apart, 60)) ** 2)[:, None]
        unit = [np.tile(u, (len(TA), 1)) for u in ((1.0, 0.0), (0.0, 1.0))]
        fixed = [sp.identity(2 * n) * math.sqrt(0.003)] + [rows([(TA, -u * keep), (TB, u * keep)], len(TA)) for u in unit]
        aim = [true.ravel() * math.sqrt(0.003)] + [((true[TB] - true[TA]) * u).sum(1) * keep[:, 0] for u in unit]
        wl = 0.15 * np.sqrt(self.weight)
        fixed.append(rows([(self.A, -along * column(wl)), (self.B, along * column(wl))], m))
        aim.append(np.maximum((self.way * along).sum(1), 110) * np.sqrt(wl))
        x = true.copy()
        for i in range(rounds):
            wp = STRAIGHT * self.weight
            extra, goal = [], []
            if i:
                d = x[self.B] - x[self.A]
                off = np.abs((d * across).sum(1))
                # A section that cannot reach its direction gets a corner instead, and stops pulling.
                wp = wp / (1 + (off / (25 + 5 * self.weight)) ** 2)
                if i >= rounds - 5:
                    lean = np.degrees(np.arctan2(off, np.maximum((d * along).sum(1), 1)))
                    wp = np.where(lean < 7, 4000.0, 0.0)
                e, s, t, side, gap = self.crowded(x)
                if len(e):
                    normal = self.normals(x)[e]
                    f = column(np.full(len(e), 12.0)) * np.sqrt(self.weight[e])[:, None]
                    extra = [rows([(s, normal * f), (self.A[e], -normal * f * (1 - t)[:, None]), (self.B[e], -normal * f * t[:, None])], len(e))]
                    goal = [side * self.CLEAR * f[:, 0]]
            turn_ = rows([(self.A, -across * column(wp)), (self.B, across * column(wp))], m)
            M = sp.vstack([*fixed, turn_, *extra]).tocsr()
            rhs = np.concatenate([*aim, np.zeros(m), *goal])
            x = spsolve((M.T @ M).tocsc(), M.T @ rhs).reshape(-1, 2)
        self.x = np.round(x)
        return self.x

    def normals(self, x):
        d = x[self.B] - x[self.A]
        return np.stack([-d[:, 1], d[:, 0]], -1) / np.maximum(np.hypot(*d.T), 1)[:, None]

    def crowded(self, x):
        """Stations too close to a section that does not end there: (section, station, share of the way, true side, distance)."""
        out = []
        served = defaultdict(set)
        for i, s in enumerate(self.sections):
            served[s.a].add(s.b)
            served[s.b].add(s.a)
        on = np.array(sorted(self.around))
        for i, s in enumerate(self.sections):
            if self.weight[i] < 1:
                continue
            a, d = x[s.a], x[s.b] - x[s.a]
            q = max(d @ d, 1)
            t = ((x[on] - a) @ d) / q
            h = (x[on] - a) @ np.array([-d[1], d[0]]) / math.sqrt(q)
            for j in np.where((np.abs(h) < self.CLEAR * 0.9) & (t > 0.05) & (t < 0.95))[0]:
                n = int(on[j])
                if n in s.ends:
                    continue
                # Buses in narrow streets do not push the railway around.
                if self.weight[i] < 4 and n in served[s.a] & served[s.b]:
                    continue
                g, u = self.true[n] - self.true[s.a], self.true[s.b] - self.true[s.a]
                out.append((i, n, float(t[j]), 1.0 if u[0] * g[1] - u[1] * g[0] >= 0 else -1.0, float(h[j])))
        return tuple(np.array(c) for c in zip(*out)) if out else ([], [], [], [], [])

    def bend(self):
        """Sections that are not in one of the eight directions get corners."""
        choices = []
        for i, s in enumerate(self.sections):
            v = self.x[s.b] - self.x[s.a]
            small, large = sorted(np.abs(v))
            lean = math.degrees(math.atan2(small, large))
            if min(lean, 45 - lean) < 3 or small < 8:
                choices.append([[]])
                continue
            diagonal = np.sign(v) * small
            straight = v - diagonal
            choices.append([[diagonal], [straight], [straight / 2, straight / 2 + diagonal], [diagonal / 2, diagonal / 2 + straight]])
        pick = [0] * len(self.sections)

        def octant_at(i, option, n):
            s = self.sections[i]
            pts = [np.zeros(2), *choices[i][option], self.x[s.b] - self.x[s.a]]
            d = pts[1] - pts[0] if n == s.a else pts[-2] - pts[-1]
            return round(math.degrees(math.atan2(d[1], d[0])) / 45, 3) % 8

        for _ in range(8):
            changed = False
            for i, options in enumerate(choices):
                if len(options) == 1:
                    continue
                costs = []
                for o in range(len(options)):
                    cost = 0.8 * (o > 1)
                    for f, n, w in self.next[i]:
                        cost += w * (4 - turn(octant_at(i, o, n), octant_at(f, pick[f], n)))
                    for n in self.sections[i].ends:
                        cost += sum(6 for f in self.around[n] if f != i and turn(octant_at(i, o, n), octant_at(f, pick[f], n)) < 0.3)
                    costs.append((round(cost, 6), o))
                o = min(costs)[1]
                changed |= o != pick[i]
                pick[i] = o
            if not changed:
                break
        for i, s in enumerate(self.sections):
            s.corners = [tuple(int(round(c)) for c in self.x[s.a] + p) for p in choices[i][pick[i]]]

    def order_lines(self):
        """Order of the strokes side by side, with as few crossings as possible."""
        stroke = lambda l: BUS if l[1] == "bus" else l
        rank = {m: i for i, m in enumerate(STIFFNESS)}
        for s in self.sections:
            s.order = sorted({stroke(l) for l in s.lines}, key=lambda l: (rank[l[1]], l))
        goes = defaultdict(set)  # (section, station, stroke) -> next sections
        for (e, f, n), lines in self.through.items():
            for k in {stroke(l) for l in lines}:
                if k in self.sections[e].order and k in self.sections[f].order:
                    goes[(e, n, k)].add(f)
                    goes[(f, n, k)].add(e)

        def heading(i, n):
            s = self.sections[i]
            pts = [self.x[s.a], *map(np.array, s.corners), self.x[s.b]]
            d = pts[1] - pts[0] if n == s.a else pts[-2] - pts[-1]
            return math.atan2(d[1], d[0])

        head = {(i, n): heading(i, n) for i, s in enumerate(self.sections) for n in s.ends}

        def spot(i, n, l):
            """Place of a stroke from the left, seen from station n into the section."""
            s = self.sections[i]
            p = s.order.index(l)
            return p if n == s.a else len(s.order) - 1 - p

        def crossings(i):
            s = self.sections[i]
            total = 0
            for n in s.ends:
                for x in range(len(s.order)):
                    for y in range(x + 1, len(s.order)):
                        l, k = s.order[x], s.order[y]
                        left = spot(i, n, l) < spot(i, n, k)
                        for f in goes.get((i, n, l), ()):
                            for g in goes.get((i, n, k), ()):
                                if f == g:
                                    total += left == (spot(f, n, l) < spot(f, n, k))
                                else:
                                    # Counter-clockwise from this section: the stroke on the left leaves first.
                                    a, b = ((head[(z, n)] - head[(i, n)]) % math.tau for z in (f, g))
                                    total += 0.9 * (left != (a < b))
            return total

        def shuffle():
            """Moves single strokes within one section."""
            changed = False
            for i, s in enumerate(self.sections):
                if len(s.order) < 2:
                    continue
                best = crossings(i)
                for x in range(len(s.order)):
                    for y in range(len(s.order)):
                        old = list(s.order)
                        s.order.insert(y, s.order.pop(x))
                        now = crossings(i)
                        if now < best - 1e-9:
                            best, changed = now, True
                        else:
                            s.order = old
            return changed

        shared = defaultdict(set)
        for i, s in enumerate(self.sections):
            for x in s.order:
                for y in s.order:
                    if x < y:
                        shared[(x, y)].add(i)

        def swap():
            """Two strokes that change sides somewhere change places on the whole way up to there."""
            changed = False
            for (l, k), where in sorted(shared.items()):
                left = set(where)
                while left:
                    # A stretch on which the two keep their sides.
                    stretch, todo = set(), [min(left)]
                    while todo:
                        i = todo.pop()
                        if i in stretch:
                            continue
                        stretch.add(i)
                        for n in self.sections[i].ends:
                            for f in goes.get((i, n, l), set()) & goes.get((i, n, k), set()):
                                if f in where and (spot(i, n, l) < spot(i, n, k)) != (spot(f, n, l) < spot(f, n, k)):
                                    todo.append(f)
                    left -= stretch
                    if len(stretch) == len(where) == 1:
                        continue
                    touched = sorted(stretch | {f for i in stretch for n in self.sections[i].ends for f in self.around[n]})
                    before = sum(crossings(i) for i in touched)
                    old = {i: list(self.sections[i].order) for i in stretch}
                    for i in stretch:
                        o = self.sections[i].order
                        x, y = o.index(l), o.index(k)
                        o[x], o[y] = k, l
                    if sum(crossings(i) for i in touched) < before - 1e-9:
                        changed = True
                    else:
                        for i, o in old.items():
                            self.sections[i].order = o
            return changed

        for _ in range(12):
            if not (shuffle() | swap()):
                break
        return sum(crossings(i) for i in range(len(self.sections))) / 2


def build_network(db, stations, stop_station, routes, bits, days, zones):
    sections, runs = extract(db, stations, stop_station, routes, bits, days, zones)
    places = project([s["lat"] for s in stations], [s["lon"] for s in stations])
    layout = Layout(places, sections, runs, days)
    layout.arrange()
    layout.bend()
    crossings = layout.order_lines()
    d = np.hypot(*(layout.x - places).T)
    before = np.hypot(*(places[layout.A] - places[layout.B]).T)
    after = np.hypot(*(layout.x[layout.A] - layout.x[layout.B]).T)
    rail = layout.weight >= 10
    report = {
        "rail_length_ratio": {f"p{p}": round(float(np.percentile((after / np.maximum(before, 1))[rail], p)), 2) for p in (0, 5, 50, 95)},
        "rail_corners": sum(bool(s.corners) for s, r in zip(layout.sections, rail) if r),
        "sections": len(sections), "corners": sum(bool(s.corners) for s in sections), "crossings": round(crossings),
        "moved_metres": {"median": int(np.median(d)), "max": int(d.max())},
        "length_ratio": {f"p{p}": round(float(np.percentile(after / np.maximum(before, 1), p)), 2) for p in (5, 50, 95)},
        "rail_too_close_to_a_station": sum(1 for i, *_, h in zip(*layout.crowded(layout.x)) if layout.weight[i] >= 10 and abs(h) < 60),
        "stations_without_section": len(stations) - len(layout.around),
    }
    return layout, report


# --- output ----------------------------------------------------------------------------------


def encode(layout, line_id, day_set, varint):
    """NetworkMap.decode in the data module reads this."""
    def signed(v):
        v = int(v)
        return varint(v << 1 if v >= 0 else -v * 2 - 1)

    out = bytearray(varint(len(layout.x)))
    x = y = 0
    for px, py in layout.x:
        out += signed(px - x) + signed(py - y)
        x, y = px, py
    out += varint(len(layout.sections))
    for s in layout.sections:
        out += varint(s.a + 1) + varint(s.b - s.a) + varint(len(s.corners))
        for cx, cy in s.corners:
            out += signed(cx - layout.x[s.a][0]) + signed(cy - layout.x[s.a][1])
        # Buses follow each other in the place of their common stroke.
        lines = [l for k in s.order for l in (sorted((l for l in s.lines if l[1] == "bus"), key=line_id.get) if k == BUS else [k])]
        out += varint(len(lines))
        for l in lines:
            out += varint(line_id[l]) + varint(day_set(s.lines[l]))
    return bytes(out)


def draw(layout, colors, path, day):
    """An SVG of the network on one day, to look at after a new feed. The app does not use it."""
    out, dots = [], []
    for s in layout.sections:
        strokes = [k for k in s.order if any(v >> day & 1 and (l[1] == "bus" if k == BUS else l == k) for l, v in s.lines.items())]
        if not strokes:
            continue
        pts = np.array([layout.x[s.a], *s.corners, layout.x[s.b]]) * (1, -1)
        d = np.diff(pts, axis=0)
        normal = np.stack([d[:, 1], -d[:, 0]], -1) / np.maximum(np.hypot(*d.T), 1)[:, None]  # to the left
        for i, k in enumerate(strokes):
            side = ((len(strokes) - 1) / 2 - i) * 45
            # Two offset sides meet in the bisector of a corner.
            at = [pts[0] + normal[0] * side]
            for j in range(1, len(d)):
                m = normal[j - 1] + normal[j]
                at.append(pts[j] + m * side * 2 / max(m @ m, 0.5))
            at.append(pts[-1] + normal[-1] * side)
            line = " ".join(f"{x:.0f},{y:.0f}" for x, y in at)
            out.append((k != BUS, f'<polyline points="{line}" stroke="{"#CDA3BE" if k == BUS else colors(k)}" stroke-width="{20 if k == BUS else 40}"/>'))
        dots += [s.a, s.b]
    low, high = layout.x.min(0) - 500, layout.x.max(0) + 500
    circles = "".join(f'<circle cx="{layout.x[i][0]:.0f}" cy="{-layout.x[i][1]:.0f}" r="22"/>' for i in sorted(set(dots)))
    path.write_text(
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{low[0]:.0f} {-high[1]:.0f} {high[0] - low[0]:.0f} {high[1] - low[1]:.0f}">'
        f'<g fill="none" stroke-linejoin="round" stroke-linecap="round">{"".join(x for _, x in sorted(out, key=lambda o: o[0]))}</g><g fill="#12161C">{circles}</g></svg>\n')
