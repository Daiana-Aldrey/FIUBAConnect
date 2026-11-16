#!/usr/bin/env python3
"""Genera las seis plantas restantes a partir de las imágenes originales del PDF.

Los rótulos y sus regiones revisadas están en los JSON por piso. Reutiliza
el trazado sin simplificación del segundo piso y nunca escribe piso-2.svg.
--floor permite generar o comprobar una sola planta sin escribir las demás.
"""

import argparse
import hashlib
import json
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

import pymupdf

sys.dont_write_bytecode = True
from vectorizar_segundo_piso import trace
from configuracion import cargar_plantas, cargar_recetas
from fuente_y_mascaras import FLOORS, read_source, architecture_mask, region_mask, validate_data
from refinar_geometria import refine_mask
from generar_svg import generate_reviewed_floor, locally_measured_treads, clean_elevator_symbols, trace_reviewed_mask

ROOT = Path(__file__).resolve().parents[2]
DESTINATION = ROOT / "frontend/public/mapas"


def individual_main(floor_id: str, description: str) -> None:
    """CLI común; el módulo individual fija la única planta que puede escribir."""
    from vectorizar_subsuelo import in_repository
    parser = argparse.ArgumentParser(description=description)
    parser.add_argument("pdf", nargs="?", type=Path,
                        default=Path("/mnt/c/Users/solyo/Downloads/Plano facultad de ingenieria PC color.pdf"))
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--candidate", type=Path, help="Propuesta fuera del repositorio; no cambia el SVG activo.")
    mode.add_argument("--install", action="store_true", help="Instala únicamente el candidato inspeccionado de este piso.")
    mode.add_argument("--check", action="store_true", help="Comprueba sin escribir (predeterminado).")
    parser.add_argument("--preview", type=Path, help="Vista previa PNG 4× fuera del repositorio.")
    parser.add_argument("--report", type=Path, help="Mediciones JSON fuera del repositorio.")
    args = parser.parse_args()
    try:
        if floor_id not in FLOORS - {"subsuelo"}:
            raise ValueError("Planta no permitida en este procesador.")
        outputs = [p for p in (args.candidate, args.preview, args.report) if p]
        for p in outputs:
            if in_repository(p):
                raise ValueError("Las propuestas, informes y vistas previas deben quedar fuera del repositorio.")
            if p.resolve() == args.pdf.resolve() or (p.exists() and args.pdf.exists() and p.samefile(args.pdf)):
                raise ValueError("Una salida no puede sobrescribir el PDF original.")
        if len({str(p.resolve()) for p in outputs}) != len(outputs):
            raise ValueError("Las salidas deben usar destinos distintos.")
        manifest = cargar_plantas()
        recipes = cargar_recetas()
        pdf = args.pdf.read_bytes()
        if (hashlib.sha256(pdf).hexdigest() != manifest["sourcePdfSha256"]
                or recipes["sourcePdfSha256"] != manifest["sourcePdfSha256"]
                or recipes["version"] != 1 or recipes["lineWitnessPixels"] != 6):
            raise ValueError("PDF o receta distintos de la referencia revisada.")
        floor = next(f for f in manifest["floors"] if f["id"] == floor_id)
        with pymupdf.open(stream=pdf, filetype="pdf") as document:
            if len(document) != 7:
                raise ValueError("Correspondencia de páginas inesperada.")
            rgb = read_source(document, floor)
        content, report = generate_reviewed_floor(rgb, floor, recipes["floors"][floor_id],
                                                  recipes["lineWitnessPixels"], reviewed=not bool(args.candidate))
        preview = None
        if args.preview:
            import cairosvg
            preview = cairosvg.svg2png(bytestring=content, scale=4, background_color="white")
        destination = DESTINATION / f"{floor_id}.svg"
        if not args.candidate and not args.install and destination.read_bytes() != content:
            raise ValueError("El SVG activo difiere de la generación reproducible.")
        if args.candidate:
            args.candidate.write_bytes(content)
        if args.preview:
            args.preview.write_bytes(preview)
        if args.report:
            args.report.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n")
        if args.install:
            destination.write_bytes(content)
        print(f'{floor_id}: {sum(not r.get("preserved", False) for r in report["flights"])} tramos vectoriales, '
              f'{sum(len(r.get("lines", [])) for r in report["flights"])} segmentos; SHA-256 {report["svgSha256"]}.')
        print("Candidato generado; activo intacto." if args.candidate else "SVG instalado solo para esta planta." if args.install
              else "OK: SVG idéntico; sin escritura del plano.")
    except (OSError, ValueError, KeyError, StopIteration, ET.ParseError) as error:
        parser.exit(1, f"Error: {error}\n")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("pdf", type=Path)
    parser.add_argument("--floor", choices=sorted(FLOORS), help="Procesa únicamente esta planta.")
    parser.add_argument("--check", action="store_true", help="Comprueba sin escribir.")
    args = parser.parse_args()
    try:
        manifest = cargar_plantas()
        refinements = cargar_recetas()
        if (refinements["version"] != 1 or refinements["lineWitnessPixels"] != 6
                or refinements["sourcePdfSha256"] != manifest["sourcePdfSha256"]
                or set(refinements["floors"]) != FLOORS):
            raise ValueError("Receta de refinamiento incompatible con la fuente revisada.")
        pdf = args.pdf.read_bytes()
        if hashlib.sha256(pdf).hexdigest() != manifest["sourcePdfSha256"]:
            raise ValueError("El PDF es distinto de la fuente revisada; no se escribirá ningún SVG.")
        pending = []
        with pymupdf.open(stream=pdf, filetype="pdf") as document:
            if len(document) != 7 or [floor["id"] for floor in manifest["floors"]] != ["subsuelo", "planta-baja", "piso-1", "piso-3", "piso-4", "piso-5"]:
                raise ValueError("Correspondencia de páginas o pisos inesperada.")
            for floor in manifest["floors"]:
                if args.floor and floor["id"] != args.floor:
                    continue
                validate_data(floor)
                rgb = read_source(document, floor)
                if floor["id"] == "subsuelo":
                    # Un único procesador definitivo, incluso al usar esta CLI.
                    from vectorizar_subsuelo import generate_floor
                    content, report = generate_floor(rgb, floor, refinements["floors"]["subsuelo"],
                                                     refinements["lineWitnessPixels"])
                    count, changes = report["contours"], report["base"]
                elif "quality" in refinements["floors"][floor["id"]]:
                    content, report = generate_reviewed_floor(rgb, floor, refinements["floors"][floor["id"]],
                                                              refinements["lineWitnessPixels"])
                    count, changes = report["contours"], report["base"]
                else:
                    original, baseline = architecture_mask(rgb, floor)
                    cleaned, changes = refine_mask(rgb, floor, original, baseline,
                                                   refinements["floors"][floor["id"]],
                                                   refinements["lineWitnessPixels"])
                    path, count = trace(cleaned)
                    content = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {floor["sourceWidth"]} {floor["sourceHeight"]}">\n'
                               f'<path fill="#111" fill-rule="evenodd" d="{path}"/>\n</svg>\n').encode()
                    root = ET.fromstring(content)
                    if len(root) != 1 or root[0].tag != "{http://www.w3.org/2000/svg}path":
                        raise ValueError("El SVG debe contener solamente geometría.")
                destination = DESTINATION / f'{floor["id"]}.svg'
                if args.check and destination.read_bytes() != content:
                    raise ValueError(f"El SVG no coincide con la generación reproducible: {destination.name}")
                pending.append((destination, content))
                print(f'{floor["id"]}: página {floor["pdfPage"]}, {count} contornos, '
                      f'refinamiento -{changes["removed"]}/+{changes["restored"]} píxeles, '
                      f'{changes["noise"]} artefactos retirados, {len(floor["places"])} nombres conservados.')
        # Valida todas las plantas solicitadas antes de reemplazar sus salidas.
        if not args.check:
            for destination, content in pending:
                destination.write_bytes(content)
        print(f"OK: {len(pending)} SVG coinciden byte por byte." if args.check
              else f"OK: {len(pending)} SVG generados; plantas no solicitadas intactas.")
    except (OSError, ValueError, KeyError, ET.ParseError) as error:
        parser.exit(1, f"Error: {error}\n")


if __name__ == "__main__":
    main()
