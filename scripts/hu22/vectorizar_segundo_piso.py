#!/usr/bin/env python3
"""Limpia el SVG corregido de HU22 sin aproximar ni filtrar contornos pequeños.

Reutiliza marching squares de vectorizar_hu22_contornos.py. Antes de borrar
textos exige una conversión SVG -> máscara -> contornos idéntica a la fuente.
Los originales de Downloads son entradas de solo lectura.
"""

import argparse
import hashlib
import io
from pathlib import Path
import xml.etree.ElementTree as ET

import cairosvg
import numpy as np
from PIL import Image
from skimage import measure


SOURCE_SVG_SHA256 = "4c5ee1be81afe1721d7deb0d92da94ab1bef640550318c662fd5add7a2938dd1"
REFERENCE_SHA256 = "e2391d70ca4a716c584e905c7e344ee613c14c339210a4e796cfc5c090391072"
WIDTH, HEIGHT = 1526, 962
NS = "{http://www.w3.org/2000/svg}"

# (x inicial, y inicial, x final exclusivo, y final exclusivo).
# Regiones revisadas sobre Piso2.png y Piso_2_corregido.svg. No son habitaciones.
TEXT_REGIONS = {
    "calle-azopardo": (707, 8, 830, 35),
    "calle-independencia": (45, 330, 77, 570),
    "calle-estados-unidos": (1470, 342, 1505, 554),
    "calle-paseo-colon": (668, 925, 897, 958),
    "aula-201": (326, 362, 389, 381),
    "aula-237": (448, 403, 511, 423),
    "aula-221": (696, 337, 767, 357),
    "aula-222": (788, 337, 859, 357),
    "aula-211c": (1124, 208, 1159, 237),
    "aula-211b": (1124, 287, 1159, 317),
    "aula-211a": (1124, 374, 1159, 404),
    "departamento-fisica": (1012, 397, 1063, 432),
    "bano-damas": (552, 419, 606, 433),
    "bano-caballeros": (945, 405, 1005, 417),
    "laboratorio-i-fisica-ii": (287, 521, 353, 558),
    "laboratorio-ii-fisica-ii": (287, 649, 353, 685),
    "laboratorio-iii-fisica-ii": (288, 735, 354, 773),
    "laboratorio-i-fisica-iii": (426, 736, 485, 770),
    "laboratorio-ii-fisica-iii": (517, 736, 587, 773),
    "laboratorio-laser": (620, 577, 669, 615),
    "laboratorio-electrooptica": (881, 575, 936, 619),
    "ascensores": (738, 561, 817, 581),
    "laboratorio-ii-fisica-i": (1204, 366, 1270, 404),
    "laboratorio-i-fisica-i": (1201, 622, 1269, 662),
    "aula-203": (499, 670, 565, 690),
    "aula-200": (726, 726, 795, 748),
    "aula-202": (1042, 670, 1108, 691),
}

# Los textos de baños se superponen a tabiques: se conservan los píxeles
# originales de estos segmentos. No se rellena ni reconstruye ninguna pared.
PROTECTED_WALLS = ((581, 419, 584, 433), (969, 405, 973, 417))
# Margen de la imagen, lejos del edificio (su extremo superior está en y=62).
# Retira también un punto residual en y=35 del archivo corregido.
IMAGE_ARTIFACTS = ((0, 0, WIDTH, 40), (0, 0, 8, HEIGHT))


def verify_input(path: Path, expected_hash: str) -> bytes:
    content = path.read_bytes()
    if hashlib.sha256(content).hexdigest() != expected_hash:
        raise ValueError(f"Fuente distinta de la revisada: {path}. Revisar regiones antes de regenerar.")
    return content


def trace(mask: np.ndarray) -> tuple[str, int]:
    # Mismo método y conectividad que el script mejorado de Downloads.
    contours = measure.find_contours(np.pad(mask, 1), level=0.5, fully_connected="high")
    paths = []
    for contour in contours:
        if len(contour) < 3 or not np.array_equal(contour[0], contour[-1]):
            raise ValueError("Contorno abierto o degenerado; no se sobrescribirá el destino.")
        xy = contour[:, [1, 0]] - 1
        paths.append("M" + " L".join(f"{x:g},{y:g}" for x, y in xy) + " Z")
    return " ".join(paths), len(paths)


def read_architecture(svg: bytes) -> np.ndarray:
    root = ET.fromstring(svg)
    if root.attrib.get("viewBox") != f"0 0 {WIDTH} {HEIGHT}":
        raise ValueError("Sistema de coordenadas inesperado.")
    path = root.find(f"{NS}path")
    if path is None:
        raise ValueError("No se encontró el trazado arquitectónico.")

    # Marching squares coloca los centros de píxel en coordenadas enteras.
    # El desplazamiento de medio píxel evita desplazar o engrosar las paredes
    # durante esta conversión. El roundtrip posterior exige igualdad exacta.
    root.set("viewBox", f"-0.5 -0.5 {WIDTH} {HEIGHT}")
    raster = cairosvg.svg2png(bytestring=ET.tostring(root), output_width=WIDTH, output_height=HEIGHT)
    with Image.open(io.BytesIO(raster)) as image:
        mask = (np.asarray(image.convert("L")) < 128).astype(np.uint8)
    original_path, count = trace(mask)
    if original_path != path.attrib["d"]:
        raise ValueError("La conversión no conserva exactamente los contornos de la versión mejorada.")
    print(f"Fuente validada: {count} contornos reproducidos exactamente.")
    return mask


def clean(mask: np.ndarray) -> np.ndarray:
    removable = np.zeros_like(mask, dtype=bool)
    for x1, y1, x2, y2 in (*TEXT_REGIONS.values(), *IMAGE_ARTIFACTS):
        removable[y1:y2, x1:x2] = True
    for x1, y1, x2, y2 in PROTECTED_WALLS:
        removable[y1:y2, x1:x2] = False

    cleaned = mask.copy()
    cleaned[removable] = 0
    if not np.array_equal(cleaned[~removable], mask[~removable]):
        raise ValueError("Se alteró geometría fuera de las regiones autorizadas.")
    if np.any(cleaned > mask):
        raise ValueError("Se agregaron trazos que no existían en la fuente.")
    for x1, y1, x2, y2 in PROTECTED_WALLS:
        if not np.array_equal(cleaned[y1:y2, x1:x2], mask[y1:y2, x1:x2]):
            raise ValueError("Se alteró un tabique protegido.")
    removed = int(np.count_nonzero(mask) - np.count_nonzero(cleaned))
    if not 8000 < removed < 10000:
        raise ValueError(f"Cantidad de píxeles retirados inesperada: {removed}.")
    print(f"Limpieza: {len(TEXT_REGIONS)} regiones de texto; {removed} píxeles retirados.")
    return cleaned


def generate(source_svg: Path, reference_png: Path) -> bytes:
    source = verify_input(source_svg, SOURCE_SVG_SHA256)
    reference = verify_input(reference_png, REFERENCE_SHA256)
    with Image.open(io.BytesIO(reference)) as original:
        if original.size != (WIDTH, HEIGHT):
            raise ValueError("La referencia PNG tiene dimensiones inesperadas.")
    cleaned = clean(read_architecture(source))
    path, count = trace(cleaned)
    content = (
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {WIDTH} {HEIGHT}">\n'
        f'<path fill="#111" fill-rule="evenodd" d="{path}"/>\n'
        '</svg>\n'
    ).encode()
    root = ET.fromstring(content)
    if len(root) != 1 or root[0].tag != f"{NS}path":
        raise ValueError("El resultado debe contener únicamente el trazado limpio.")
    print(f"Resultado validado: {count} contornos; sin texto, imágenes, marcos ni máscaras SVG.")
    return content


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source_svg", type=Path)
    parser.add_argument("reference_png", type=Path)
    parser.add_argument("destination", type=Path)
    parser.add_argument("--check", action="store_true", help="Compara sin escribir archivos.")
    args = parser.parse_args()
    if args.destination.resolve() in (args.source_svg.resolve(), args.reference_png.resolve()):
        parser.error("El destino no puede sobrescribir un original.")
    try:
        content = generate(args.source_svg, args.reference_png)
        if args.check:
            if args.destination.read_bytes() != content:
                raise ValueError("El SVG del repositorio no coincide con la generación reproducible.")
            print("OK: el destino coincide byte por byte; no se escribió ningún archivo.")
        else:
            # Solo escribe tras validar entradas, roundtrip, máscara y XML completo.
            args.destination.write_bytes(content)
            print(f"SVG generado: {args.destination}")
    except (OSError, ValueError, ET.ParseError) as error:
        parser.exit(1, f"Error: {error}\n")


if __name__ == "__main__":
    main()
