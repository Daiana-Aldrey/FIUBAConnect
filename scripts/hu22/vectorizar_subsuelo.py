#!/usr/bin/env python3
"""Procesador definitivo del subsuelo: base validada y trazos medidos en el PDF.

Sin opciones comprueba el SVG activo. --candidate escribe una propuesta fuera
del repositorio; --install solo admite la salida cuya huella fue revisada.
"""

import argparse
import hashlib
import json
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

sys.dont_write_bytecode = True

import numpy as np
import pymupdf
from scipy import ndimage, signal

from vectorizar_pisos import architecture_mask, read_source, refine_mask, region_mask, validate_data
from vectorizar_segundo_piso import trace

ROOT = Path(__file__).resolve().parents[2]
MANIFEST = ROOT / "frontend/src/data/campusFloorPlans.json"
REFINEMENTS = ROOT / "scripts/hu22/refinamientos.json"
DESTINATION = ROOT / "frontend/public/mapas/subsuelo.svg"
PDF = Path("/mnt/c/Users/solyo/Downloads/Plano facultad de ingenieria PC color.pdf")
NS = "{http://www.w3.org/2000/svg}"


def digest(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def in_repository(path: Path) -> bool:
    # WSL permite acceder al mismo repositorio con distintas mayúsculas.
    target = path.resolve()
    return any(parent.exists() and parent.samefile(ROOT) for parent in (target, *target.parents))


def tread_lines(value: np.ndarray, bounds: list, axis: int, settings: dict) -> tuple[list, float, list]:
    """Mide crestas, espesores y extremos; no genera un paso ni una cantidad fija."""
    a, b, c, d = bounds
    crop = value[b:d, a:c]
    profile = np.median(crop, axis=0 if axis == 1 else 1)
    paper = max(220.0, float(profile.max()))
    padded = np.pad(profile, 1, constant_values=paper)
    peaks, _ = signal.find_peaks(-padded, prominence=settings["prominence"])
    widths = signal.peak_widths(-padded, peaks, rel_height=.5)[0]
    lines, measured_widths, broad_bands = [], [], []
    for peak, width in zip(peaks, widths):
        index = int(peak - 1)
        if not 0 <= index < len(profile) or profile[index] >= settings["inkMax"]:
            continue
        # Crestas excesivamente anchas no se interpretan como un peldaño.
        if width > settings["maxWidth"]:
            first = max(0, int(np.floor(index - width / 2)))
            last = min(len(profile), int(np.ceil(index + width / 2)) + 1)
            broad_bands.append([a + first, b, a + last, d] if axis == 1 else [a, b + first, c, b + last])
            continue
        if width < settings["minWidth"]:
            continue
        left, center, right = padded[peak - 1:peak + 2]
        curvature = left - 2 * center + right
        offset = float(np.clip(.5 * (left - right) / curvature, -.5, .5)) if curvature > 0 else 0.0
        position = index + offset + (a if axis == 1 else b)
        along = np.arange(b, d, dtype=float) if axis == 1 else np.arange(a, c, dtype=float)
        coordinates = [along, np.full_like(along, position)] if axis == 1 else [np.full_like(along, position), along]
        samples = ndimage.map_coordinates(value, coordinates, order=1, mode="nearest")
        supported = samples < settings["supportMax"]
        if float(supported.mean()) < settings["minSupport"]:
            continue
        edges = np.diff(np.pad(supported.astype(np.int8), 1))
        for start, end in zip(np.flatnonzero(edges == 1), np.flatnonzero(edges == -1)):
            if end - start < settings["minLength"]:
                continue
            first, last = float(along[start]), float(along[end - 1])
            if start:
                ratio = (settings["supportMax"] - samples[start]) / (samples[start - 1] - samples[start])
                first -= float(ratio)
            if end < len(samples):
                ratio = (settings["supportMax"] - samples[end - 1]) / (samples[end] - samples[end - 1])
                last += float(ratio)
            if axis == 1:
                line = [position, max(b, first), position, min(d, last)]
            else:
                line = [max(a, first), position, min(c, last), position]
            lines.append([round(x, 3) for x in line])
            measured_widths.append(float(width))
    if not lines:
        return [], 0.0, broad_bands
    # Una misma pluma para cada tramo: mediana de los espesores observados.
    return lines, round(float(np.median(measured_widths)), 3), broad_bands


def generate_floor(rgb: np.ndarray, floor: dict, recipe: dict, witness: int,
                   *, reviewed: bool = True) -> tuple[bytes, dict]:
    if floor["id"] != "subsuelo":
        raise ValueError("Este procesador solo puede generar el subsuelo.")
    validate_data(floor)
    original, baseline = architecture_mask(rgb, floor)
    received, stats = refine_mask(rgb, floor, original, baseline, recipe, witness)
    quality = recipe.get("quality")
    if not quality or digest(received.tobytes()) != quality["inputMaskSha256"]:
        raise ValueError("Falta la receta específica o cambió la base revisada del subsuelo.")
    settings = quality["treads"]
    if (not 0 < settings["prominence"] <= 100
            or not 0 < settings["inkMax"] <= settings["supportMax"] <= 220
            or not 0 < settings["minWidth"] <= settings["maxWidth"] <= 3
            or not .5 <= settings["minSupport"] <= 1 or settings["minLength"] < 2):
        raise ValueError("Parámetros de medición de peldaños fuera del rango revisado.")
    mask = received.copy()
    value = rgb.max(axis=2).astype(float)
    layers, reports = [], []
    allowed = np.zeros_like(mask, dtype=bool)
    for group in recipe["stairs"]["regions"]:
        a, b, c, d = group["bounds"]
        if digest(rgb[b:d, a:c].astype(np.uint8).tobytes()) != group["sourceRgbSha256"]:
            raise ValueError(f"Cambió la fuente de {group['id']}.")
        protected = region_mask(mask.shape, group["preserveRegions"])
        for index, flight in enumerate(group["flights"]):
            x1, y1, x2, y2, axis = flight
            if f'{group["id"]}:{index}' in quality.get("preserveFlights", []):
                reports.append({"id": group["id"], "flight": index, "preserved": True})
                continue
            from vectorizar_pisos import locally_measured_treads
            measure = locally_measured_treads if "widthWindow" in settings else tread_lines
            if "widthWindow" in settings and settings["widthWindow"] not in (3, 5, 7):
                raise ValueError("Ventana de medición local inválida.")
            lines, width, broad_bands = measure(value, flight[:4], axis, settings)
            if len(lines) < 2:
                reports.append({"id": group["id"], "flight": index, "preserved": True})
                continue
            # Los marcos y descansos tienen protección explícita. Las crestas
            # anchas conservan su geometría, sin convertirlas en peldaños finos.
            window = region_mask(mask.shape, [flight[:4]]) & ~protected
            window &= ~region_mask(mask.shape, broad_bands)
            mask[window] = 0
            allowed |= window
            commands = " ".join(f'M{x1:g},{y1:g} L{x2:g},{y2:g}' for x1, y1, x2, y2 in lines)
            layers.append(f'<path fill="none" stroke="#111" stroke-width="{width:g}" stroke-linecap="butt" d="{commands}"/>')
            reports.append({"id": group["id"], "flight": index, "lines": lines, "width": width})
    for item in quality.get("clearRegions", []):
        window = region_mask(mask.shape, [item["bounds"]])
        a, b, c, d = item["bounds"]
        if digest(rgb[b:d, a:c].astype(np.uint8).tobytes()) != item["sourceRgbSha256"]:
            raise ValueError("Cambió una región de texto revisada.")
        mask[window] = 0
        allowed |= window
    for item in quality.get("wallRegions", []):
        a, b, c, d = item["bounds"]
        window = region_mask(mask.shape, [[a, b, c, d]])
        if digest(rgb[b:d, a:c].astype(np.uint8).tobytes()) != item["sourceRgbSha256"]:
            raise ValueError("Cambió una pared revisada.")
        if not 0 < item["inkMax"] <= 190:
            raise ValueError("Umbral de recuperación de pared fuera del rango revisado.")
        # Solo recupera tinta original; no rellena huecos ni prolonga paredes.
        patch = (value[b:d, a:c] < item["inkMax"]).astype(np.uint8)
        mask[b:d, a:c] |= patch
        allowed |= window
    if not np.array_equal(mask[~allowed], received[~allowed]):
        raise ValueError("Se alteró geometría fuera de las correcciones revisadas.")
    from vectorizar_pisos import clean_elevator_symbols, trace_reviewed_mask
    mask, symbols, _ = clean_elevator_symbols(rgb, mask, quality.get("elevators", []))
    layers.extend(symbols)
    path, count = (trace_reviewed_mask(mask, quality["contourTolerance"])
                   if "contourTolerance" in quality else trace(mask))
    content = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {floor["sourceWidth"]} {floor["sourceHeight"]}">\n'
               f'<path fill="#111" fill-rule="evenodd" d="{path}"/>\n' + "\n".join(layers) + '\n</svg>\n').encode()
    root = ET.fromstring(content)
    if not len(root) or any(child.tag != NS + "path" for child in root):
        raise ValueError("El resultado solo puede contener geometría vectorial.")
    if reviewed and digest(content) != quality.get("svgSha256"):
        raise ValueError("La salida no coincide con la propuesta inspeccionada de la receta.")
    return content, {"contours": count, "flights": reports, "elevators": len(symbols), "base": stats,
                     "maskSha256": digest(mask.tobytes()), "svgSha256": digest(content)}


def load_floor(pdf: Path) -> tuple[np.ndarray, dict, dict, int]:
    manifest = json.loads(MANIFEST.read_text())
    recipes = json.loads(REFINEMENTS.read_text())
    if recipes["version"] != 1 or recipes["lineWitnessPixels"] != 6:
        raise ValueError("Versión de receta incompatible con la base revisada.")
    data = pdf.read_bytes()
    if digest(data) != manifest["sourcePdfSha256"] or recipes["sourcePdfSha256"] != manifest["sourcePdfSha256"]:
        raise ValueError("El PDF no coincide con la fuente revisada.")
    floor = next(floor for floor in manifest["floors"] if floor["id"] == "subsuelo")
    with pymupdf.open(stream=data, filetype="pdf") as document:
        if len(document) != 7 or floor["pdfPage"] != 1:
            raise ValueError("Correspondencia de páginas inesperada.")
        rgb = read_source(document, floor)
    return rgb, floor, recipes["floors"]["subsuelo"], recipes["lineWitnessPixels"]


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("pdf", nargs="?", type=Path, default=PDF)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--candidate", type=Path, help="Escribe una propuesta fuera del repositorio.")
    mode.add_argument("--install", action="store_true", help="Reemplaza únicamente el SVG activo, tras verificar la propuesta inspeccionada.")
    mode.add_argument("--check", action="store_true", help="Comprueba el SVG activo sin escribir (predeterminado).")
    parser.add_argument("--report", type=Path, help="Guarda las mediciones de revisión fuera del repositorio.")
    args = parser.parse_args()
    try:
        for path in (args.candidate, args.report):
            if path and in_repository(path):
                raise ValueError("Los candidatos e informes de medición deben quedar fuera del repositorio.")
            if path and (path.resolve() == args.pdf.resolve() or
                         (path.exists() and args.pdf.exists() and path.samefile(args.pdf))):
                raise ValueError("Una salida no puede sobrescribir el PDF original.")
        if args.candidate and args.report and args.candidate.resolve() == args.report.resolve():
            raise ValueError("El candidato y su informe deben usar destinos distintos.")
        rgb, floor, recipe, witness = load_floor(args.pdf)
        content, report = generate_floor(rgb, floor, recipe, witness, reviewed=not bool(args.candidate))
        if args.candidate:
            args.candidate.write_bytes(content)
        elif args.install:
            DESTINATION.write_bytes(content)
        elif DESTINATION.read_bytes() != content:
            raise ValueError("El SVG activo no coincide con la generación reproducible.")
        if args.report:
            args.report.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n")
        print(f'Subsuelo: {len([r for r in report["flights"] if not r.get("preserved")])} tramos vectoriales, '
              f'{sum(len(r.get("lines", [])) for r in report["flights"])} segmentos medidos; SHA-256 {report["svgSha256"]}.')
        print("Candidato generado; activo intacto." if args.candidate else "SVG activo reemplazado." if args.install else "OK: SVG activo idéntico; sin escritura.")
    except (OSError, ValueError, KeyError, StopIteration, ET.ParseError) as error:
        parser.exit(1, f"Error: {error}\n")


if __name__ == "__main__":
    main()
