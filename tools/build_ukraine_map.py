"""
Підготовка офлайн-карти України для застосунку EmergencySupport.

Вхід:  ukraine-latest.osm.pbf (OpenStreetMap, https://download.geofabrik.de/europe/ukraine.html)
Вихід: ukraine.graph — компактний бінарний граф пішохідних доріг + укриття, розбитий на клітинки,
       щоб телефон читав лише район навколо користувача.

Запуск:  python build_ukraine_map.py <input.osm.pbf> <output.graph> [location-index-file]

Формат файлу (little-endian):
  header:  magic 'UAGR'(4) version:int32 cellDeg*1e6:int32 minLat*1e6:int32 minLon*1e6:int32 rows:int32 cols:int32
           nodeCount:int32 edgeCount:int32 shelterCount:int32
  cells:   rows*cols записів по 6 int32: nodeStart nodeCount edgeStart edgeCount shelterStart shelterCount
  nodes:   nodeCount × (lat*1e6:int32, lon*1e6:int32)            — відсортовані за клітинками
  edges:   edgeCount × (from:int32, to:int32, meters:uint16, flags:uint8) — у клітинці вузла from
           flags: bit0 = доступно для візка, bits1-2 = клас ризику (0 немає, 1 середній, 2 високий)
  shelters: shelterCount × (lat:int32, lon:int32, capacity:int32, kind:uint8, wheelchair:uint8, nameLen:uint16, name utf-8)
"""
import math
import struct
import sys
import time
from array import array

import numpy as np
import osmium

CELL_DEG = 0.05
MIN_LAT, MAX_LAT = 44.0, 52.6
MIN_LON, MAX_LON = 22.0, 40.4
DP_TOLERANCE_M = 12.0
MIN_COMPONENT = 30

WALKABLE = {
    "footway", "pedestrian", "path", "steps", "living_street", "residential", "service", "unclassified",
    "tertiary", "tertiary_link", "secondary", "secondary_link", "primary", "primary_link",
    "trunk", "trunk_link", "track", "cycleway", "road", "bridleway", "crossing",
}
HIGH_RISK = {"trunk", "trunk_link", "primary", "primary_link"}
MID_RISK = {"secondary", "secondary_link"}

KIND_SHELTER, KIND_INVINCIBILITY, KIND_EVACUATION, KIND_SIMPLE = 0, 1, 2, 3

SHELTER_TYPES = {"bomb_shelter", "nuclear", "civil_defence", "air_raid", "public_shelter", "basement"}
BUNKER_TYPES = {"civil_shelter", "bomb_shelter", "personnel_shelter"}


def _layer(tags):
    try:
        return int(tags.get("layer", "0"))
    except ValueError:
        return 0


def shelter_kind(tags):
    """
    Укриття за даними OpenStreetMap. В Україні сховища позначені нечасто, тому, крім явних
    бомбосховищ, беремо станції метро (офіційні укриття) і окремою категорією «найпростіші
    укриття» — підземні паркінги та підземні переходи.
    """
    if "highway" in tags and not (tags.get("tunnel") == "yes" and _layer(tags) < 0):
        return None  # назви вулиць («Захисників України») — не укриття
    name = (tags.get("name:uk") or tags.get("name") or "").lower()
    if "незламн" in name:
        return KIND_INVINCIBILITY
    if tags.get("amenity") == "shelter" and (tags.get("shelter_type") in SHELTER_TYPES or "укритт" in name or "сховищ" in name):
        return KIND_SHELTER
    if tags.get("bunker_type") in BUNKER_TYPES or tags.get("building") in ("bomb_shelters", "bomb_shelter"):
        return KIND_SHELTER
    if tags.get("emergency") in ("shelter", "emergency_shelter", "bomb_shelter", "civil_defence_shelter") or tags.get("air_raid_shelter") == "yes":
        return KIND_SHELTER
    if tags.get("building") == "bunker" and "military" not in tags and tags.get("bunker_type") not in ("pillbox", "mg_nest", "gun_emplacement", "munitions"):
        return KIND_SHELTER
    if ("укритт" in name or "бомбосховищ" in name) and ("amenity" in tags or "building" in tags):
        return KIND_SHELTER
    if tags.get("railway") == "station" and (tags.get("station") == "subway" or tags.get("subway") == "yes"):
        return KIND_SHELTER
    if tags.get("emergency") == "assembly_point":
        return KIND_SHELTER if "укритт" in name or "сховищ" in name else KIND_EVACUATION
    if tags.get("amenity") == "parking" and tags.get("parking") == "underground":
        return KIND_SIMPLE
    if tags.get("highway") in ("footway", "pedestrian") and tags.get("tunnel") == "yes" and _layer(tags) < 0:
        return KIND_SIMPLE
    return None


def shelter_name(tags, kind):
    name = tags.get("name:uk") or tags.get("name") or ""
    if tags.get("railway") == "station" and name and "метро" not in name.lower():
        name = f"Станція метро «{name}»"
    if not name:
        if tags.get("amenity") == "parking":
            name = "Підземний паркінг"
        elif tags.get("highway"):
            name = "Підземний перехід"
        else:
            name = {KIND_SHELTER: "Укриття", KIND_INVINCIBILITY: "Пункт незламності",
                    KIND_EVACUATION: "Пункт збору / евакуації", KIND_SIMPLE: "Найпростіше укриття"}[kind]
    addr = " ".join(x for x in (tags.get("addr:street", ""), tags.get("addr:housenumber", "")) if x)
    if addr and addr not in name:
        name = f"{name}, {addr}"
    return name[:120]


def collect_shelters(pbf, index_spec):
    """Окремий прохід лише для укриттів (вузли, лінії, полігони)."""
    shelters = []
    t0 = time.time()
    fp = (osmium.FileProcessor(pbf)
          .with_locations(index_spec)
          .with_areas()
          .with_filter(osmium.filter.KeyFilter("amenity", "building", "bunker_type", "emergency", "railway",
                                               "air_raid_shelter", "name", "highway")))
    for obj in fp:
        tags = obj.tags
        kind = shelter_kind(tags)
        if kind is None:
            continue
        t = dict(tags)
        if obj.is_node():
            if obj.location.valid():
                shelters.append((obj.location.lat, obj.location.lon, t, kind))
        elif obj.is_way():
            if obj.is_closed() and "highway" not in tags:
                continue  # замкнені лінії прийдуть як полігони
            pts = [n.location for n in obj.nodes if n.location.valid()]
            if pts:
                m = pts[len(pts) // 2]
                shelters.append((m.lat, m.lon, t, kind))
        elif obj.is_area():
            for ring in obj.outer_rings():
                xs = [n.lon for n in ring if n.location.valid()]
                ys = [n.lat for n in ring if n.location.valid()]
                if xs:
                    shelters.append((sum(ys) / len(ys), sum(xs) / len(xs), t, kind))
                break
    print(f"Укриттів-кандидатів {len(shelters):,} за {time.time() - t0:.0f} c", flush=True)
    return shelters


def collect(pbf, index_spec):
    refs = array("q")
    lats = array("i")
    lons = array("i")
    way_start = array("q")
    way_flag = array("B")
    shelters = []
    n_ways = 0
    t0 = time.time()
    fp = (osmium.FileProcessor(pbf)
          .with_locations(index_spec)
          .with_areas()
          .with_filter(osmium.filter.EmptyTagFilter()))
    for obj in fp:
        tags = obj.tags
        if obj.is_way():
            ok, flags = way_flags(tags)
            if ok:
                pts = []
                for n in obj.nodes:
                    if not n.location.valid():
                        continue
                    pts.append((n.ref, n.location.y // 10, n.location.x // 10))  # 1e-7 → 1e-6
                if len(pts) >= 2:
                    way_start.append(len(refs))
                    way_flag.append(flags)
                    for r, la, lo in pts:
                        refs.append(r); lats.append(la); lons.append(lo)
                    n_ways += 1
                    if n_ways % 500000 == 0:
                        print(f"  ліній {n_ways:,}, точок {len(refs):,}, {time.time() - t0:.0f} c", flush=True)
            continue
        continue
        kind = None
        if obj.is_node():
            loc = obj.location
            if loc.valid():
                shelters.append((loc.lat, loc.lon, dict(tags), kind))
        elif obj.is_area():
            try:
                ring = next(iter(obj.outer_rings()))
                xs = [n.lon for n in ring if n.location.valid()]
                ys = [n.lat for n in ring if n.location.valid()]
                if xs:
                    shelters.append((sum(ys) / len(ys), sum(xs) / len(xs), dict(tags), kind))
            except StopIteration:
                pass
    way_start.append(len(refs))
    print(f"Зібрано ліній {n_ways:,}, точок {len(refs):,}, кандидатів-укриттів {len(shelters):,} за {time.time() - t0:.0f} c", flush=True)
    return (np.frombuffer(refs, dtype=np.int64), np.frombuffer(lats, dtype=np.int32), np.frombuffer(lons, dtype=np.int32),
            np.frombuffer(way_start, dtype=np.int64), np.frombuffer(way_flag, dtype=np.uint8), shelters)


def seg_dist(lat, lon):
    """Відстані (м) між сусідніми точками масиву (наближення для малих відстаней)."""
    la = lat.astype(np.float64) * 1e-6
    lo = lon.astype(np.float64) * 1e-6
    dlat = np.diff(la) * 111_195.0
    dlon = np.diff(lo) * 111_195.0 * np.cos(np.radians((la[1:] + la[:-1]) / 2))
    return np.sqrt(dlat * dlat + dlon * dlon)


def douglas_peucker(xs, ys, tol):
    """Повертає маску точок, які треба лишити (xs/ys у метрах)."""
    n = len(xs)
    keep = np.zeros(n, dtype=bool)
    keep[0] = keep[-1] = True
    stack = [(0, n - 1)]
    while stack:
        a, b = stack.pop()
        if b - a < 2:
            continue
        x0, y0, x1, y1 = xs[a], ys[a], xs[b], ys[b]
        dx, dy = x1 - x0, y1 - y0
        L = math.hypot(dx, dy)
        px, py = xs[a + 1:b], ys[a + 1:b]
        if L < 1e-9:
            d = np.hypot(px - x0, py - y0)
        else:
            d = np.abs(dy * (px - x0) - dx * (py - y0)) / L
        i = int(np.argmax(d))
        if d[i] > tol:
            m = a + 1 + i
            keep[m] = True
            stack.append((a, m)); stack.append((m, b))
    return keep


def build_graph(refs, lats, lons, way_start, way_flag):
    t0 = time.time()
    uniq, counts = np.unique(refs, return_counts=True)
    cnt = counts[np.searchsorted(uniq, refs)]
    keep = cnt >= 2  # перехрестя
    starts = way_start[:-1]
    ends = way_start[1:] - 1
    keep[starts] = True
    keep[ends] = True
    # Спрощення форми (Дуглас-Пекер) лише між обов'язковими вершинами.
    cos_lat = np.cos(np.radians(lats.astype(np.float64) * 1e-6))
    xs_all = lons.astype(np.float64) * 1e-6 * 111_195.0 * cos_lat
    ys_all = lats.astype(np.float64) * 1e-6 * 111_195.0
    forced_idx = np.flatnonzero(keep)
    way_of_forced = np.searchsorted(way_start, forced_idx, side="right") - 1
    for k in range(len(forced_idx) - 1):
        a, b = forced_idx[k], forced_idx[k + 1]
        if b - a >= 2 and way_of_forced[k] == way_of_forced[k + 1]:
            m = douglas_peucker(xs_all[a:b + 1], ys_all[a:b + 1], DP_TOLERANCE_M)
            keep[a:b + 1] |= m
    print(f"  вершин після спрощення: {int(keep.sum()):,} ({time.time() - t0:.0f} c)", flush=True)

    # Кумулятивна довжина по кожній лінії.
    d = np.zeros(len(refs), dtype=np.float64)
    d[1:] = seg_dist(lats, lons)
    d[starts] = 0.0
    cum = np.cumsum(d)

    kept_idx = np.flatnonzero(keep)
    way_of_kept = np.searchsorted(way_start, kept_idx, side="right") - 1
    same_way = way_of_kept[:-1] == way_of_kept[1:]
    a_idx = kept_idx[:-1][same_way]
    b_idx = kept_idx[1:][same_way]
    length = cum[b_idx] - cum[a_idx]
    flags = way_flag[way_of_kept[:-1][same_way]]

    vert_ids, vert_first = np.unique(refs[kept_idx], return_index=True)
    vlat = lats[kept_idx][vert_first]
    vlon = lons[kept_idx][vert_first]
    ea = np.searchsorted(vert_ids, refs[a_idx]).astype(np.int64)
    eb = np.searchsorted(vert_ids, refs[b_idx]).astype(np.int64)
    ok = ea != eb
    ea, eb, length, flags = ea[ok], eb[ok], length[ok], flags[ok]
    # Дублікати ребер: лишаємо найкоротше.
    lo_ = np.minimum(ea, eb); hi_ = np.maximum(ea, eb)
    key = lo_ * (len(vert_ids) + 1) + hi_
    order = np.lexsort((length, key))
    key_s = key[order]
    first = np.ones(len(order), dtype=bool)
    first[1:] = key_s[1:] != key_s[:-1]
    sel = order[first]
    ea, eb, length, flags = lo_[sel], hi_[sel], length[sel], flags[sel]
    print(f"  вузлів {len(vert_ids):,}, ребер {len(ea):,} ({time.time() - t0:.0f} c)", flush=True)

    # Компоненти зв'язності (union-find) — прибираємо дрібні острівці.
    parent = np.arange(len(vert_ids), dtype=np.int64)

    def find_all(p):
        while True:
            pp = p[p]
            if np.array_equal(pp, p):
                return p
            p = pp

    # Ітеративне поширення мінімальної мітки.
    label = parent.copy()
    for it in range(200):
        m = np.minimum(label[ea], label[eb])
        new = label.copy()
        np.minimum.at(new, ea, m)
        np.minimum.at(new, eb, m)
        new = new[new]
        new = new[new]
        if np.array_equal(new, label):
            break
        label = new
    label = find_all(label)
    comp, comp_size = np.unique(label, return_counts=True)
    big = np.isin(label, comp[comp_size >= MIN_COMPONENT])
    print(f"  компонент {len(comp):,}, лишаємо вузлів {int(big.sum()):,} ({time.time() - t0:.0f} c)", flush=True)
    e_ok = big[ea] & big[eb]
    ea, eb, length, flags = ea[e_ok], eb[e_ok], length[e_ok], flags[e_ok]
    remap = np.full(len(vert_ids), -1, dtype=np.int64)
    remap[big] = np.arange(int(big.sum()))
    return vlat[big], vlon[big], remap[ea], remap[eb], length, flags


def cell_of(lat_e6, lon_e6, cols):
    r = np.floor((lat_e6 * 1e-6 - MIN_LAT) / CELL_DEG).astype(np.int64)
    c = np.floor((lon_e6 * 1e-6 - MIN_LON) / CELL_DEG).astype(np.int64)
    return r * cols + c


def write(out, vlat, vlon, ea, eb, length, flags, shelters):
    rows = int(math.ceil((MAX_LAT - MIN_LAT) / CELL_DEG))
    cols = int(math.ceil((MAX_LON - MIN_LON) / CELL_DEG))
    inside = (vlat * 1e-6 >= MIN_LAT) & (vlat * 1e-6 < MAX_LAT) & (vlon * 1e-6 >= MIN_LON) & (vlon * 1e-6 < MAX_LON)
    if not inside.all():
        keep_e = inside[ea] & inside[eb]
        remap = np.full(len(vlat), -1, dtype=np.int64)
        remap[inside] = np.arange(int(inside.sum()))
        ea, eb, length, flags = remap[ea[keep_e]], remap[eb[keep_e]], length[keep_e], flags[keep_e]
        vlat, vlon = vlat[inside], vlon[inside]
        print(f"  відкинуто вузлів поза сіткою: {int((~inside).sum()):,}", flush=True)
    ncell = cell_of(vlat, vlon, cols)
    order = np.lexsort((vlon, vlat, ncell))
    new_id = np.empty_like(order); new_id[order] = np.arange(len(order))
    vlat, vlon, ncell = vlat[order], vlon[order], ncell[order]
    ea, eb = new_id[ea], new_id[eb]
    ecell = ncell[ea]
    eorder = np.lexsort((ea, ecell))
    ea, eb, length, flags, ecell = ea[eorder], eb[eorder], length[eorder], flags[eorder], ecell[eorder]
    meters = np.clip(np.ceil(length), 1, 65535).astype(np.uint16)

    sh = []
    for lat, lon, tags, kind in shelters:
        if not (MIN_LAT <= lat < MAX_LAT and MIN_LON <= lon < MAX_LON):
            continue
        cap = tags.get("capacity", "")
        cap = int(cap) if cap.isdigit() else 0
        wheel = 0 if tags.get("wheelchair") == "no" else 1
        sh.append((int(round(lat * 1e6)), int(round(lon * 1e6)), cap, kind, wheel, shelter_name(tags, kind)))
    # Дублікати (вузол і контур того самого укриття) — в межах ~15 м.
    sh.sort(key=lambda s: (s[0] // 150, s[1] // 200))
    dedup = []
    seen = set()
    for s in sh:
        k = (s[0] // 150, s[1] // 200, s[3])
        if k in seen:
            continue
        seen.add(k); dedup.append(s)
    sh = dedup
    sh_cell = np.array([cell_of(np.array([s[0]]), np.array([s[1]]), cols)[0] for s in sh], dtype=np.int64)
    sorder = np.argsort(sh_cell, kind="stable")
    sh = [sh[i] for i in sorder]
    sh_cell = sh_cell[sorder]

    ncells = rows * cols
    def ranges(cells_sorted):
        starts = np.searchsorted(cells_sorted, np.arange(ncells), side="left")
        stops = np.searchsorted(cells_sorted, np.arange(ncells), side="right")
        return starts, stops - starts
    ns, nc = ranges(ncell)
    es, ec = ranges(ecell)
    ss, sc = ranges(sh_cell)
    with open(out, "wb") as f:
        f.write(b"UAGR")
        f.write(struct.pack("<9i", 1, int(CELL_DEG * 1e6), int(MIN_LAT * 1e6), int(MIN_LON * 1e6), rows, cols,
                            len(vlat), len(ea), len(sh)))
        cells = np.stack([ns, nc, es, ec, ss, sc], axis=1).astype("<i4")
        f.write(cells.tobytes())
        f.write(np.stack([vlat, vlon], axis=1).astype("<i4").tobytes())
        rec = np.zeros(len(ea), dtype=[("a", "<i4"), ("b", "<i4"), ("m", "<u2"), ("f", "u1")])
        rec["a"] = ea; rec["b"] = eb; rec["m"] = meters; rec["f"] = flags
        f.write(rec.tobytes())
        for lat, lon, cap, kind, wheel, name in sh:
            nb = name.encode("utf-8")
            f.write(struct.pack("<iiiBBH", lat, lon, cap, kind, wheel, len(nb)))
            f.write(nb)
    kinds = np.bincount(np.array([s[3] for s in sh], dtype=np.int64), minlength=4) if sh else [0, 0, 0, 0]
    print(f"Записано {out}: вузлів {len(vlat):,}, ребер {len(ea):,}, укриттів {kinds[0]:,}, "
          f"пунктів незламності {kinds[1]:,}, пунктів евакуації {kinds[2]:,}, найпростіших укриттів {kinds[3]:,}", flush=True)


def main():
    pbf, out = sys.argv[1], sys.argv[2]
    index = sys.argv[3] if len(sys.argv) > 3 else "flex_mem"
    import os, pickle
    cache = out + ".cache.npz"
    if os.path.exists(cache):
        z = np.load(cache)
        refs, lats, lons, way_start, way_flag = z["refs"], z["lats"], z["lons"], z["way_start"], z["way_flag"]
        if np.abs(lats).max() < 10_000_000:  # старий кеш у одиницях 1e-5
            lats = lats * 10; lons = lons * 10
        print("Дороги взято з кешу", flush=True)
    else:
        refs, lats, lons, way_start, way_flag, shelters = collect(pbf, index)
        np.savez(cache, refs=refs, lats=lats, lons=lons, way_start=way_start, way_flag=way_flag)
    shelters_cache = out + ".shelters2.pkl"
    if os.path.exists(shelters_cache):
        with open(shelters_cache, "rb") as f:
            shelters = pickle.load(f)
    else:
        shelters = collect_shelters(pbf, index)
        with open(shelters_cache, "wb") as f:
            pickle.dump(shelters, f)
    vlat, vlon, ea, eb, length, flags = build_graph(refs, lats, lons, way_start, way_flag)
    del refs, lats, lons
    write(out, vlat, vlon, ea, eb, length, flags, shelters)


if __name__ == "__main__":
    main()
