#!/usr/bin/env python3
"""Builds the app's bundled catalogs and textures from open data.

Usage (from the repository root):
    python tools/data/build_assets.py <download-dir>

<download-dir> must contain (see docs/DATA.md for the sources and licences):
    hyg.csv                 HYG database v4.1 (stars)                  CC BY-SA 4.0
    modern.json             Stellarium "modern" sky culture             GPL-2.0+ / CC BY-SA
    NGC.csv, MW.csv         OpenNGC (NGC.csv + addendum.csv)            CC BY-SA 4.0
    active.tle, visual.tle  CelesTrak GP sets                           public
    eso0932a.jpg            ESO Milky Way panorama (galactic coords)    CC BY 4.0
    tex/*                   Solar System Scope textures                 CC BY 4.0

Outputs (app/src/main/assets):
    catalog/stars.bin       little-endian: int count, then per star
                            float raRad, float decRad, float vmag, float bv, int hip,
                            float pmRA* (mas/yr, includes cos dec), float pmDec (mas/yr); positions at J2000
    catalog/star_names.tsv  hip \t proper name \t bayer/flamsteed \t constellation
    catalog/constellations.json
    catalog/dso.json
    tle/active.tle, tle/visual.tle (offline fallback, refreshed at run time)
    textures/*.jpg|png
"""
from __future__ import annotations

import csv
import json
import math
import shutil
import struct
import sys
from pathlib import Path

from PIL import Image, ImageFilter

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "app/src/main/assets"
MAG_LIMIT = 6.6

GREEK = {
    "Alp": "α", "Bet": "β", "Gam": "γ", "Del": "δ", "Eps": "ε", "Zet": "ζ", "Eta": "η", "The": "θ",
    "Iot": "ι", "Kap": "κ", "Lam": "λ", "Mu": "μ", "Nu": "ν", "Xi": "ξ", "Omi": "ο", "Pi": "π",
    "Rho": "ρ", "Sig": "σ", "Tau": "τ", "Ups": "υ", "Phi": "φ", "Chi": "χ", "Psi": "ψ", "Ome": "ω",
}


def greek(bayer: str) -> str:
    if not bayer:
        return ""
    base = bayer.rstrip("0123456789-")
    suffix = bayer[len(base):].lstrip("-")
    return GREEK.get(base, base) + (suffix if suffix else "")


def build_stars(src: Path, line_hips: set[int]) -> dict[int, tuple[float, float]]:
    out = []
    names = []
    positions: dict[int, tuple[float, float]] = {}
    with open(src / "hyg.csv", encoding="utf-8") as f:
        for r in csv.DictReader(f):
            if r["proper"] == "Sol":
                continue
            try:
                mag = float(r["mag"])
            except ValueError:
                continue
            hip = int(r["hip"]) if r["hip"] else 0
            if mag > MAG_LIMIT and hip not in line_hips:
                continue
            ra = float(r["rarad"])
            dec = float(r["decrad"])
            bv = float(r["ci"]) if r["ci"] else 0.6
            pmra = float(r["pmra"]) if r["pmra"] else 0.0
            pmdec = float(r["pmdec"]) if r["pmdec"] else 0.0
            out.append((ra, dec, mag, bv, hip, pmra, pmdec))
            if hip:
                positions[hip] = (ra, dec)
            designation = ""
            if r["bayer"]:
                designation = f"{greek(r['bayer'])} {r['con']}"
            elif r["flam"]:
                designation = f"{r['flam']} {r['con']}"
            if hip and (r["proper"] or designation):
                names.append(f"{hip}\t{r['proper']}\t{designation}\t{r['con']}")
    out.sort(key=lambda s: s[2])  # brightest first: the renderer can stop early for a magnitude limit
    (ASSETS / "catalog").mkdir(parents=True, exist_ok=True)
    with open(ASSETS / "catalog/stars.bin", "wb") as f:
        f.write(struct.pack("<i", len(out)))
        for s in out:
            f.write(struct.pack("<ffffiff", *s))
    (ASSETS / "catalog/star_names.tsv").write_text("\n".join(names) + "\n", encoding="utf-8")
    print(f"stars: {len(out)}, named: {len(names)}")
    return positions


def build_constellations(src: Path) -> set[int]:
    data = json.loads((src / "modern.json").read_text(encoding="utf-8"))
    result = []
    hips: set[int] = set()
    for c in data["constellations"]:
        abbr = c["id"].split()[-1]
        segments = []
        for poly in c["lines"]:
            ids = [h for h in poly if isinstance(h, int)]
            for a, b in zip(ids, ids[1:]):
                segments.append([a, b])
                hips.update((a, b))
        name = c.get("common_name", {})
        result.append({
            "abbr": abbr,
            "name": name.get("native", abbr),
            "english": name.get("english", ""),
            "lines": segments,
        })
    (ASSETS / "catalog").mkdir(parents=True, exist_ok=True)
    (ASSETS / "catalog/constellations.json").write_text(json.dumps(result, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    print(f"constellations: {len(result)}, line stars: {len(hips)}")
    return hips


TYPE_NAMES = {
    "G": "Galaxy", "GPair": "Galaxy pair", "GTrpl": "Galaxy triplet", "GGroup": "Galaxy group",
    "OCl": "Open cluster", "GCl": "Globular cluster", "PN": "Planetary nebula", "Neb": "Nebula",
    "HII": "Emission nebula", "EmN": "Emission nebula", "RfN": "Reflection nebula", "Cl+N": "Cluster with nebula",
    "SNR": "Supernova remnant", "*Ass": "Star cloud", "DrkN": "Dark nebula", "**": "Double star", "*": "Star",
    "Other": "Object", "Nova": "Nova",
}


def hms(text: str) -> float:
    h, m, s = (float(x) for x in text.split(":"))
    return math.radians((h + m / 60 + s / 3600) * 15)


def dms(text: str) -> float:
    sign = -1 if text.startswith("-") else 1
    d, m, s = (float(x) for x in text.lstrip("+-").split(":"))
    return sign * math.radians(d + m / 60 + s / 3600)


def build_dso(src: Path) -> None:
    rows = []
    for name in ("NGC.csv", "MW.csv"):
        with open(src / name, encoding="utf-8") as f:
            rows += list(csv.DictReader(f, delimiter=";"))
    out = []
    seen_m = set()
    for r in rows:
        if r["Type"] in ("Dup", "NonEx") or not r["RA"]:
            continue
        mag_text = r["V-Mag"] or r["B-Mag"]
        mag = float(mag_text) if mag_text else None
        messier = int(r["M"]) if r["M"] else None
        if messier is None and (mag is None or mag > 8.5 or r["Type"] in ("*", "**", "Other", "Nova", "*Ass")):
            continue
        if messier is not None:
            if messier in seen_m:
                continue
            seen_m.add(messier)
        ident = f"M{messier}" if messier else r["Name"].replace("NGC0", "NGC ").replace("NGC", "NGC ").replace("IC0", "IC ").replace("  ", " ")
        catalog_name = r["Name"]
        if catalog_name.startswith("NGC"):
            catalog_name = "NGC " + catalog_name[3:].lstrip("0")
        elif catalog_name.startswith("IC"):
            catalog_name = "IC " + catalog_name[2:].lstrip("0")
        if ident.startswith("ESO"):
            ident = (r["Common names"] or ident).split(",")[0].strip()
        out.append({
            "id": ident,
            "catalog": catalog_name,
            "name": (r["Common names"] or "").split(",")[0].strip(),
            "type": TYPE_NAMES.get(r["Type"], "Object"),
            "ra": round(hms(r["RA"]), 6),
            "dec": round(dms(r["Dec"]), 6),
            "mag": mag if mag is not None else 9.0,
            "size": float(r["MajAx"]) if r["MajAx"] else 1.0,
            "con": r["Const"],
        })
    out.sort(key=lambda d: d["mag"])
    (ASSETS / "catalog/dso.json").write_text(json.dumps(out, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    print(f"deep-sky objects: {len(out)} ({len(seen_m)} Messier)")


def build_textures(src: Path) -> None:
    tex = src / "tex"
    out = ASSETS / "textures"
    out.mkdir(parents=True, exist_ok=True)
    Image.MAX_IMAGE_PIXELS = None

    def save(img: Image.Image, name: str, size: tuple[int, int] | None, quality: int = 88, gray: bool = False) -> None:
        if size and img.size != size:
            img = img.resize(size, Image.LANCZOS)
        img = img.convert("L" if gray else "RGB")
        img.save(out / name, "JPEG", quality=quality, optimize=True, progressive=False)

    save(Image.open(tex / "8k_earth_daymap.jpg"), "earth_day.jpg", (4096, 2048), 90)
    save(Image.open(tex / "8k_earth_nightmap.jpg"), "earth_night.jpg", (4096, 2048), 86)
    save(Image.open(tex / "8k_earth_clouds.jpg"), "earth_clouds.jpg", (4096, 2048), 86, gray=True)
    spec = Image.open(tex / "2k_earth_specular_map.tif").convert("L")
    save(spec, "earth_ocean.jpg", (2048, 1024), 85, gray=True)
    for body, file in [
        ("sun", "2k_sun.x"), ("mercury", "2k_mercury.x"), ("venus", "2k_venus_atmosphere.x"),
        ("moon", "2k_moon.x"), ("mars", "2k_mars.x"), ("jupiter", "2k_jupiter.x"),
        ("saturn", "2k_saturn.x"), ("uranus", "2k_uranus.x"), ("neptune", "2k_neptune.x"),
    ]:
        save(Image.open(tex / file), f"{body}.jpg", (2048, 1024), 86)
    ring = Image.open(tex / "8k_saturn_ring_alpha.png").convert("RGBA").resize((2048, 64), Image.LANCZOS)
    ring.save(out / "saturn_ring.png", optimize=True)
    # A slight blur keeps the diffuse band and loses the speckle of faint stars (the app draws its own).
    milky = Image.open(src / "eso0932a.jpg").resize((4096, 2048), Image.LANCZOS).filter(ImageFilter.GaussianBlur(2.2))
    save(milky, "milky_way.jpg", None, 86)
    for p in sorted(out.iterdir()):
        print(f"  {p.name}: {p.stat().st_size // 1024} KB")


def copy_tle(src: Path) -> None:
    out = ASSETS / "tle"
    out.mkdir(parents=True, exist_ok=True)
    for name in ("active.tle", "visual.tle"):
        shutil.copy(src / name, out / name)
    print("tle copied")


def main() -> int:
    src = Path(sys.argv[1])
    hips = build_constellations(src)
    build_stars(src, hips)
    build_dso(src)
    copy_tle(src)
    build_textures(src)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
